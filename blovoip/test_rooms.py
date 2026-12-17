import asyncio
import tempfile
import unittest

from aiohttp.test_utils import TestClient, TestServer
from aiohttp import WSMsgType
from server import application


class Rooms(unittest.IsolatedAsyncioTestCase):
    async def asyncSetUp(self):
        tmp = tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        self.database = tmp.name + "/rooms.sqlite3"
        await self.start()
        self.assertEqual(self.b.initial[3], "")

    async def start(self):
        self.client = TestClient(TestServer(application(public=True, database=self.database)))
        await self.client.start_server()
        self.addAsyncCleanup(self.client.close)
        self.a, self.b, self.c = [await self.login(n) for n in "ABC"]

    async def login(self, name):
        ws = await self.client.ws_connect("/ws", headers={
            "X-Player": name, "X-Blocktime-Key": name.lower()*64,
            "X-Blocktime-Rooms": "1", "X-Blocktime-Server": ("a" if name in "AB" else "b")*64})
        ws.initial = await self.read(ws, "idle")
        ws.code = (await self.read(ws, "social"))[1]
        return ws

    async def read(self, ws, prefix, contains=""):
        async with asyncio.timeout(2):
            while True:
                data = await ws.receive_str()
                if data.startswith(prefix+"|") and contains in data:
                    return data.split("|")

    async def send(self, ws, command, prefix, contains=""):
        await ws.send_str(command)
        return await self.read(ws, prefix, contains)

    async def create(self, mode):
        reply = await self.send(self.a, "create "+mode+" Test 1", "room", ":1:"+mode+":")
        self.join = "join " + reply[3].split(":")[4] + " Test 1"

    async def test_server_access(self):
        await self.create("server")
        hidden = await self.read(self.c, "idle")
        self.assertEqual(hidden[3], "")
        await self.send(self.c, self.join, "error")
        await self.send(self.b, self.join, "room", ":2:server:")
        await self.send(self.b, "mode public", "error", "Owner only")
        await self.send(self.a, "leave", "idle", ":1:server:")
        await self.send(self.b, "leave", "idle", ":0:server:")
        await self.client.close()
        await self.start()
        self.assertIn("Test 1:0:server", self.b.initial[3])
        self.assertEqual(self.c.initial[3], "")

    async def test_private_invite_revoke_reopen_delete(self):
        await self.create("private")
        await self.send(self.b, self.join, "error")
        await self.send(self.a, "invite B", "notice", "Invited")
        await self.send(self.b, self.join, "room", ":2:private:")
        await self.send(self.b, "invite C", "error")
        await self.send(self.a, "revoke "+self.b.code, "mix", "||")
        await self.read(self.b, "notice", "Access changed")
        await self.send(self.b, self.join, "error")
        await self.send(self.a, "invitecode "+self.c.code, "notice", "Invited")
        await self.a.close()
        await self.client.close()
        await self.start()
        self.assertEqual(self.b.initial[3], "")
        self.assertIn("Test 1", self.c.initial[3])
        await self.send(self.c, self.join, "room", ":1:private:")
        await self.send(self.a, self.join, "room", ":2:private:")
        await self.send(self.a, "delete", "idle")
        await self.read(self.c, "notice", "Room closed")
        await self.send(self.c, self.join, "error")

    async def test_friends(self):
        await self.send(self.a, "request "+self.b.code, "notice")
        await self.create("friends")
        await self.send(self.b, self.join, "error")
        await self.send(self.b, "approve "+self.a.code, "notice")
        await self.send(self.b, self.join, "room", ":2:friends:")
        await self.send(self.a, "remove "+self.b.code, "notice")
        await self.read(self.b, "notice", "Access changed")
        await self.send(self.a, "leave", "idle")
        await self.send(self.b, self.join, "error")
        await self.send(self.b, "create public Test 1", "room", ":1:public:")

    async def test_personal_mix(self):
        await self.create("public")
        await self.send(self.b, self.join, "room", ":2:public:")
        await self.send(self.c, self.join, "room", ":3:public:")
        await self.send(self.b, "gain A 50", "mix", "A:50")
        await self.a.send_bytes(b"\x00\x40"*320)
        for ws, expected in ((self.b, 8192), (self.c, 16384)):
            async with asyncio.timeout(2):
                while (msg := await ws.receive()).type == WSMsgType.TEXT:
                    pass
                self.assertEqual(msg.data, expected.to_bytes(2, "little")*320)
        await self.send(self.a, "mode private", "room", ":1:private:")
        await self.read(self.c, "notice", "Access changed")
        await self.send(self.a, "mode public", "room", ":1:public:")
        await self.client.close()
        await self.start()
        await self.send(self.a, self.join, "room", ":1:public:")
        await self.send(self.b, self.join, "room", ":2:public:")
        await self.read(self.b, "mix", "A:50")
