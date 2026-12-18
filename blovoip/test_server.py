import asyncio
import unittest

from aiohttp import WSServerHandshakeError
from aiohttp.test_utils import TestClient, TestServer
from server import application

USERS = {name: name * 24 for name in "ABCD"}
FRAME = b"\x80\x01" * 320


class Calls(unittest.IsolatedAsyncioTestCase):
    async def asyncSetUp(self):
        self.client = TestClient(TestServer(application(USERS)))
        await self.client.start_server()
        self.addAsyncCleanup(self.client.close)
        self.a, self.b, self.c, self.d = [await self.login(n) for n in USERS]

    async def login(self, name):
        return await self.client.ws_connect("/ws", headers={
            "X-Player": name, "Authorization": "Bearer " + USERS[name], "X-Blocktime-Calls":"2"})

    async def state(self, ws, prefix):
        async with asyncio.timeout(2):
            while True:
                data = await ws.receive_str()
                if data.startswith(prefix):
                    return data

    async def test_access(self):
        for login in (self.login("A"), self.client.ws_connect("/ws")):
            with self.assertRaises(WSServerHandshakeError):
                await login

    async def test_direct(self):
        await self.a.send_str("call B")
        await self.state(self.b, "ringringmf")
        nonce = (await self.state(self.b, "card|")).split("|")[1]
        await self.state(self.b, "incoming|A|")
        await self.a.send_bytes(FRAME)
        await asyncio.sleep(.06)
        await self.c.send_str("call B")
        await self.state(self.c, "error|")
        await self.b.send_str("accept "+nonce)
        await self.state(self.a, "reply|"+nonce+"|accepted")
        await self.state(self.a, "confirming|B|")
        await self.state(self.b, "waiting|A|")
        await self.b.send_str("confirm "+nonce)
        await self.state(self.b, "notice|Expired")
        await self.a.send_bytes(FRAME)
        await self.b.send_bytes(FRAME)
        await asyncio.sleep(.06)
        await self.a.send_str("confirm "+nonce)
        await self.state(self.b, "direct|A|")
        await self.state(self.a, "direct|B|")
        with self.assertRaises(TimeoutError):
            await self.b.receive_bytes(timeout=.07)
        await self.a.send_bytes(FRAME)
        self.assertEqual(await self.b.receive_bytes(timeout=1), FRAME)
        await self.b.close()
        await self.state(self.a, "idle||")

    async def test_groups(self):
        await self.d.close()
        await self.a.close()
        for name in ("A", "D"):
            ws = await self.client.ws_connect("/ws", headers={"X-Player":name,
                "Authorization":"Bearer "+USERS[name], "X-Blocktime-Key":name.lower()*64})
            setattr(self, name.lower(), ws)
        await self.d.send_str("create public Adventure")
        await self.state(self.d, "room|Adventure|")
        for ws in (self.a, self.b, self.c):
            await ws.send_str("create public Lounge" if ws is self.a else "join Lounge")
            await self.state(ws, "room|Lounge|")
        await self.a.send_bytes(FRAME)
        for ws in (self.b, self.c):
            async with asyncio.timeout(1):
                while (msg := await ws.receive()).type.name == "TEXT":
                    pass
                self.assertEqual(msg.data, FRAME)
        for ws in (self.d, self.a):
            with self.assertRaises(TimeoutError):
                while True:
                    await ws.receive_str(timeout=.08)
        await self.a.send_str("leave")
        await self.state(self.a, "idle||")


class PublicCalls(unittest.IsolatedAsyncioTestCase):
    async def test_open_node(self):
        from unittest.mock import patch
        from server import configured_app
        with patch.dict("os.environ", PUBLIC_MODE="true", FRIENDS_DB=":memory:", USERS_FILE="/missing/users.json"):
            app = configured_app()
        async with TestClient(TestServer(app)) as client:
            alice = await client.ws_connect("/ws", headers={"X-Player": "Alice","X-Blocktime-Calls":"2"})
            bob = await client.ws_connect("/ws", headers={"X-Player": "Bob","X-Blocktime-Calls":"2"})
            self.assertEqual(await alice.receive_str(),"calls|2|everyone")
            self.assertEqual(await bob.receive_str(),"calls|2|everyone")
            self.assertTrue((await alice.receive_str()).startswith("idle||"))
            self.assertIn("|Bob|", await alice.receive_str())
            self.assertIn("|Alice|", await bob.receive_str())
            await alice.send_str("call bob")
            self.assertEqual(await bob.receive_str(),"ringringmf")
            nonce=(await bob.receive_str()).split("|")[1]
            self.assertTrue((await bob.receive_str()).startswith("incoming|Alice|"))
            await bob.send_str("accept "+nonce)
            self.assertTrue((await bob.receive_str()).startswith("waiting|Alice|"))
            while not (await alice.receive_str()).startswith("confirming|"):
                pass
            await alice.send_str("confirm "+nonce)
            self.assertTrue((await bob.receive_str()).startswith("direct|Alice|"))
            await alice.send_bytes(FRAME)
            self.assertEqual(await bob.receive_bytes(timeout=1), FRAME)
            for name in ("", "ALICE", "bad|name"):
                guest = await client.ws_connect("/ws", headers={"X-Player": name})
                self.assertTrue((await guest.receive_str()).startswith("idle||"))
                self.assertRegex(await bob.receive_str(),
                                 r"^direct\|Alice\|Guest_[a-f0-9]{10}")

    async def test_private_default(self):
        from unittest.mock import patch
        from server import configured_app
        with patch.dict("os.environ", {"USERS_FILE": "/missing/users.json"}, clear=True):
            with self.assertRaises(FileNotFoundError):
                configured_app()
        with patch.dict("os.environ", PUBLIC_MODE="typo"):
            with self.assertRaises(ValueError):
                configured_app()


class FriendTests(unittest.IsolatedAsyncioTestCase):
    async def login(self, client, name, key, path="/ws"):
        ws = await client.ws_connect(path, headers={"X-Player": name, "X-Blocktime-Key": key*64,"X-Blocktime-Calls":"2"})
        return ws, await self.read(ws, "social")

    async def read(self, ws, prefix):
        async with asyncio.timeout(2):
            while True:
                data = (await ws.receive_str()).split("|")
                if data[0] == prefix:
                    return data

    async def test_persistence(self):
        import tempfile
        with tempfile.TemporaryDirectory() as tmp:
            db = tmp + "/test.sqlite3"
            async with TestClient(TestServer(application(public=True, database=db))) as c:
                a, alice = await self.login(c, "Alice", "a", "/")
                b, bob = await self.login(c, "Bob", "b")
                await a.send_str("request " + bob[1])
                self.assertIn(bob[1], (await self.read(a, "social"))[4])
                self.assertIn(alice[1], (await self.read(b, "social"))[3])
                await self.read(a, "notice")
                await a.send_str("approve " + bob[1])
                self.assertEqual((await self.read(a, "notice"))[1], "No request")
                await b.send_str("approve " + alice[1])
                self.assertIn(bob[1], (await self.read(a, "social"))[2])
                self.assertIn(alice[1], (await self.read(b, "social"))[2])
            async with TestClient(TestServer(application(public=True, database=db))) as c:
                a, restored = await self.login(c, "Alice", "a")
                self.assertEqual(restored[1], alice[1])
                self.assertIn("Bob:offline", restored[2])
                fake, other = await self.login(c, "Bob", "c")
                self.assertNotEqual(other[1], bob[1])
                self.assertEqual(other[2], "")
                await a.send_str("dial " + bob[1] + " Bob")
                self.assertEqual((await self.read(a, "error"))[1], "Unavailable")
                await fake.close()
                b, restored_b = await self.login(c, "Bob", "b")
                self.assertEqual(restored_b[1], bob[1])
                await a.send_str("dial " + bob[1] + " Bob")
                self.assertEqual((await self.read(b, "incoming"))[1], "Alice")
                await a.send_str("leave")
                await self.read(b, "idle")
                await b.send_str("remove " + alice[1])
                self.assertEqual((await self.read(b, "notice"))[1], "Removed")
                await a.send_str("request " + bob[1])
                self.assertEqual((await self.read(a, "notice"))[1], "Request sent")

    async def test_nearby_decline_and_cancel(self):
        async with TestClient(TestServer(application(public=True))) as c:
            a, alice = await self.login(c, "Alice", "a")
            b, bob = await self.login(c, "Bob", "b")
            for sender, code in ((b, alice[1]), (a, bob[1])):
                await a.send_str("nearby Bob")
                self.assertEqual((await self.read(a, "notice"))[1], "Request sent")
                self.assertIn(alice[1], (await self.read(b, "social"))[3])
                await sender.send_str("remove " + code)
                self.assertEqual((await self.read(sender, "notice"))[1], "Removed")
                if sender == a:
                    self.assertEqual((await self.read(b, "social"))[3], "")
            await a.send_str("request " + alice[1])
            self.assertEqual((await self.read(a, "notice"))[1], "Invalid code")

    async def test_privacy_and_confirmation(self):
        async with TestClient(TestServer(application(public=True))) as client:
            a, alice = await self.login(client,"Alice","a")
            b, bob = await self.login(client,"Bob","b")
            await b.send_str("privacy friends")
            self.assertEqual((await self.read(b,"calls"))[2],"friends")
            await b.close()
            b = await client.ws_connect("/ws",headers={"X-Player":"Bob","X-Blocktime-Key":"b"*64,"X-Blocktime-Calls":"2"})
            self.assertEqual(await b.receive_str(),"calls|2|friends")
            for cmd in ("call Bob","dial "+bob[1]+" Bob"):
                await a.send_str(cmd)
                await self.read(a,"error")
            await a.send_str("request "+bob[1])
            await self.read(a,"notice")
            await a.send_str("call Bob")
            await self.read(a,"error")
            await b.send_str("approve "+alice[1])
            await self.read(b,"notice")
            await a.send_str("avatar p"+"f"*256)
            await a.send_str("call Bob")
            await self.read(b,"ringringmf")
            card=await self.read(b,"card")
            self.assertEqual(card[2:],["Alice","p"+"f"*256])
            await b.send_str("accept wrong")
            await self.read(b,"notice")
            await b.send_str("accept "+card[1])
            await self.read(a,"confirming")
            await a.send_str("confirm wrong")
            await self.read(a,"notice")
            await b.send_str("remove "+alice[1])
            await self.read(b,"notice")
            await a.send_str("confirm "+card[1])
            await self.read(a,"idle")
            await self.read(b,"idle")

    async def test_decline_and_disconnect(self):
        async with TestClient(TestServer(application(public=True))) as client:
            a,_=await self.login(client,"A","a")
            b,_=await self.login(client,"B","b")
            await a.send_str("call B")
            nonce=(await self.read(b,"card"))[1]
            await b.send_str("decline "+nonce)
            self.assertEqual((await self.read(a,"reply"))[2],"Declined")
            await self.read(a,"idle")
            await b.send_str("call A")
            nonce=(await self.read(a,"card"))[1]
            await a.send_str("accept "+nonce)
            await self.read(b,"confirming")
            await b.close()
            await self.read(a,"idle")

    async def test_unanswered_and_unconfirmed_timeout(self):
        from unittest.mock import patch
        async with TestClient(TestServer(application(public=True))) as client:
            a,_=await self.login(client,"A","a")
            b,_=await self.login(client,"B","b")
            with patch("server.RING_SECONDS",0.15):
                await a.send_str("call B")
                await self.read(b,"incoming")
                self.assertEqual((await self.read(a,"notice"))[1],"Timed out")
                await self.read(b,"idle")
            with patch("server.CONFIRM_SECONDS",0.15):
                await b.send_str("call A")
                nonce=(await self.read(a,"card"))[1]
                await a.send_str("accept "+nonce)
                await self.read(b,"confirming")
                self.assertEqual((await self.read(b,"notice"))[1],"Timed out")
                await self.read(a,"idle")
                await b.send_str("confirm "+nonce)
                self.assertEqual((await self.read(b,"notice"))[1],"Expired call")
