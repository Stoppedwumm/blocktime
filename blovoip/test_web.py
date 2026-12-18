import asyncio
import unittest
from unittest.mock import patch

from aiohttp import WSMsgType
from aiohttp.test_utils import TestClient, TestServer
from server import application, WEB_LIMITS


class WebCalls(unittest.IsolatedAsyncioTestCase):
    async def asyncSetUp(self):
        self.client = TestClient(TestServer(application(public=True)))
        await self.client.start_server()
        self.addAsyncCleanup(self.client.close)
        self.assertEqual(WEB_LIMITS, {"direct": 600, "room": 1800})
        limits = patch.dict(WEB_LIMITS, direct=.15, room=.15)
        limits.start()
        self.addCleanup(limits.stop)

    async def read(self, ws, prefix):
        async with asyncio.timeout(2):
            while True:
                data = await ws.receive_str()
                if data.startswith(prefix):
                    return data.split("|")

    async def login(self, name, browser=False):
        if browser:
            ws = await self.client.ws_connect("/websocket")
            await ws.send_json(dict(name=name, token="", key=name.lower()*64))
            await self.read(ws, "welcome|")
        else:
            ws = await self.client.ws_connect("/", headers={
                "X-Player": name, "X-Blocktime-Calls": "2", "X-Blocktime-Key": name.lower()*64})
        await self.read(ws, "idle|")
        return ws

    async def test_site_and_auth(self):
        async with TestClient(TestServer(application({"A":"x"*24}))) as client:
            for path in ("/", "/style.css", "/app.js", "/audio.js"):
                response = await client.get(path)
                self.assertEqual(response.status, 200)
                self.assertTrue(await response.read())
            self.assertEqual((await client.get("/server.py")).status, 404)
            for token in ("bad", "x"*24):
                ws = await client.ws_connect("/websocket")
                await ws.send_json(dict(name="A", token=token, key="a"*64))
                if token == "bad":
                    self.assertEqual((await ws.receive()).type, WSMsgType.CLOSE)
                else:
                    await self.read(ws, "welcome|A")
                await ws.close()

    async def test_room_rejoin_and_native_stays(self):
        a, b = await self.login("A"), await self.login("B", True)
        await a.send_str("create public Garden")
        room = (await self.read(b, "idle|||Garden"))[3].split(":")[4]
        for _ in range(2):
            await b.send_str(f"join {room} Garden")
            await self.read(b, "timer|")
            await self.read(b, "room|Garden")
            await self.read(a, "room|Garden||Garden:2")
            await self.read(b, "expired|room")
            await self.read(b, "idle|")
            await self.read(a, "room|Garden|B|Garden:1")

    async def connect_pair(self, a, b):
        await a.send_str("call B")
        nonce = (await self.read(b, "card|"))[1]
        await b.send_str("accept " + nonce)
        await self.read(a, "confirming|")
        await asyncio.sleep(.2)
        await a.send_str("confirm " + nonce)
        await self.read(a, "direct|")
        await self.read(b, "direct|")

    async def test_web_recipient_expires_after_confirmation(self):
        a, b = await self.login("A"), await self.login("B", True)
        await self.connect_pair(a, b)
        await self.read(b, "expired|direct")
        await self.read(a, "idle|")
        await self.read(b, "idle|")

    async def test_native_pair_has_no_limit(self):
        a, b = await self.login("A"), await self.login("B")
        await self.connect_pair(a, b)
        await asyncio.sleep(.35)
        await a.send_bytes(b"x"*640)
        self.assertEqual(await b.receive_bytes(timeout=1), b"x"*640)
