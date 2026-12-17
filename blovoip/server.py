"""One asyncio process owns presence, pending calls and voice rooms."""
import asyncio
import hmac
import json
import os
import re
import secrets
from collections import deque
from pathlib import Path

import numpy as np
from aiohttp import web, WSMsgType

ROOMS = ("Lounge", "Builders", "Adventure", "Afterhours")
SAMPLES = 320  # 20 ms at 16 kHz


class Peer:
    def __init__(self, name, ws):
        self.name = name
        self.ws = ws
        self.frames = deque(maxlen=4)
        self.out = asyncio.Queue(16)
        self.reset()

    def reset(self):
        self.state = "idle"
        self.target = ""
        self.frames.clear()
        self.deadline = 0

    def send(self, message):
        if self.out.full():
            asyncio.create_task(self.ws.close(code=1013))
        else:
            self.out.put_nowait(message)

    async def writer(self):
        while True:
            msg = await self.out.get()
            if isinstance(msg, bytes):
                await self.ws.send_bytes(msg)
            else:
                await self.ws.send_str(msg)


class Relay:
    def __init__(self, users, public):
        self.public = public
        self.users = users
        self.online = {}

    def broadcast(self):
        peers = list(self.online.values())
        for p in peers:
            names = sorted(q.name for q in peers if q != p and q.state == "idle")
            rooms = [f"{r}:{sum(q.state == 'room' and q.target == r for q in peers)}"
                     for r in ROOMS]
            p.send("|".join((p.state, p.target, ",".join(names), ",".join(rooms))))

    def leave(self, p):
        if p.state in ("incoming", "outgoing", "direct"):
            self.online[p.target].reset()
        p.reset()

    def command(self, p, msg):
        op, _, arg = msg.partition(" ")
        other = self.online.get(arg)
        if op == "leave":
            self.leave(p)
        elif op == "accept" and p.state == "incoming" and p.target == arg:
            p.state = other.state = "direct"
        elif op == "call" and p.state == "idle" and other and other != p and other.state == "idle":
            p.state, p.target = "outgoing", arg
            other.state, other.target = "incoming", p.name
            p.deadline = asyncio.get_running_loop().time() + 30
        elif op == "join" and p.state == "idle" and arg in ROOMS:
            p.state, p.target = "room", arg
        else:
            p.send("error|Unavailable")
            return
        self.broadcast()

    async def audio(self, app):
        task = asyncio.create_task(self.mix())
        yield
        task.cancel()
        await asyncio.gather(task, return_exceptions=True)

    async def mix(self):
        loop = asyncio.get_running_loop()
        tick = loop.time()
        while True:
            groups = {}
            for p in self.online.values():
                if p.state == "outgoing" and p.deadline <= loop.time():
                    self.leave(p)
                    self.broadcast()
                if p.state in ("direct", "room"):
                    key = (p.state, p.target if p.state == "room" else min(p.name, p.target))
                    groups.setdefault(key, []).append(p)
            for members in groups.values():
                streams = {p: np.frombuffer(p.frames.popleft(), "<i2").astype(np.int32)
                           for p in members if p.frames}
                if not streams:
                    continue
                total = sum(streams.values())
                for p in members:
                    if len(streams) > int(p in streams):
                        mixed = total - streams.get(p, 0)
                        p.send(mixed.clip(-32768, 32767).astype("<i2").tobytes())
            tick = max(tick + .02, loop.time())
            await asyncio.sleep(tick - loop.time())

    async def connect(self, req):
        name = req.headers.get("X-Player", "")
        if not self.public:
            expected = self.users.get(name)
            auth = req.headers.get("Authorization", "")
            if not expected or not hmac.compare_digest(auth.encode(), ("Bearer " + expected).encode()):
                raise web.HTTPUnauthorized()
            if name in self.online:
                raise web.HTTPConflict()
        ws = web.WebSocketResponse(heartbeat=15, max_msg_size=1024, compress=False)
        await ws.prepare(req)
        if self.public:
            # Allocate after prepare, with no await before registration.
            taken = {n.lower() for n in self.online}
            while not re.fullmatch(r"[a-zA-Z0-9_]{1,16}", name) or name.lower() in taken:
                name = "Guest_" + secrets.token_hex(5)
        elif name in self.online:
            await ws.close()
            return ws
        p = self.online[name] = Peer(name, ws)
        writer = asyncio.create_task(p.writer())
        self.broadcast()
        try:
            loop = asyncio.get_running_loop()
            start = loop.time()
            commands = frames = 0
            async for msg in ws:
                if loop.time() - start >= 1:
                    start, commands, frames = loop.time(), 0, 0
                if msg.type == WSMsgType.TEXT:
                    commands += 1
                    if commands > 12:
                        break
                    self.command(p, msg.data)
                elif msg.type == WSMsgType.BINARY:
                    frames += 1
                    if frames > 100 or len(msg.data) != SAMPLES * 2:
                        break
                    if p.state in ("room", "direct"):
                        p.frames.append(msg.data)
        finally:
            self.leave(p)
            del self.online[name]
            writer.cancel()
            self.broadcast()
            await asyncio.gather(writer, return_exceptions=True)
        return ws


async def health(req):
    return web.Response(text="BLOVOIP ready")


def application(users=None, *, public=False):
    if not public and (not users or any(not re.fullmatch(r"[a-zA-Z0-9_]{1,16}", name)
                        or not re.fullmatch(r"[a-zA-Z0-9_-]{24,128}", token)
                        for name, token in users.items()) or len(set(users.values())) != len(users)):
        raise ValueError("Provide unique tokens (24-128 URL-safe characters) in users.json")
    relay = Relay(users, public)
    app = web.Application()
    app.cleanup_ctx.append(relay.audio)
    app.router.add_get("/ws", relay.connect)
    app.router.add_get("/health", health)
    return app


def configured_app():
    mode = os.getenv("PUBLIC_MODE", "false").strip().lower()
    if mode in ("true", "1", "yes", "on"):
        print("Public mode enabled. Player names are unverified.", flush=True)
        return application(public=True)
    if mode not in ("false", "0", "no", "off"):
        raise ValueError("Set PUBLIC_MODE to true or false")
    return application(json.loads(Path(os.getenv("USERS_FILE", "users.json")).read_text()))


if __name__ == "__main__":
    web.run_app(configured_app(),
                host=os.getenv("HOST", "127.0.0.1"), port=int(os.getenv("PORT", "8080")))
