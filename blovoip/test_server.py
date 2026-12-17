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
            "X-Player": name, "Authorization": "Bearer " + USERS[name]})

    async def state(self, ws, prefix):
        async with asyncio.timeout(2):
            while not (await ws.receive_str()).startswith(prefix):
                pass

    async def test_access(self):
        for login in (self.login("A"), self.client.ws_connect("/ws")):
            with self.assertRaises(WSServerHandshakeError):
                await login

    async def test_direct(self):
        await self.a.send_str("call B")
        await self.state(self.b, "incoming|A|")
        await self.a.send_bytes(FRAME)
        await asyncio.sleep(.06)
        await self.c.send_str("call B")
        await self.state(self.c, "error|")
        await self.b.send_str("accept A")
        await self.state(self.b, "direct|A|")
        await self.state(self.a, "direct|B|")
        with self.assertRaises(TimeoutError):
            await self.b.receive_bytes(timeout=.07)
        await self.a.send_bytes(FRAME)
        self.assertEqual(await self.b.receive_bytes(timeout=1), FRAME)
        await self.b.close()
        await self.state(self.a, "idle||")

    async def test_groups(self):
        await self.d.send_str("join Adventure")
        await self.state(self.d, "room|Adventure|")
        for ws in (self.a, self.b, self.c):
            await ws.send_str("join Lounge")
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
