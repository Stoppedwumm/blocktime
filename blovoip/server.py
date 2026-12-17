"""One asyncio process owns presence, pending calls and voice rooms."""
import asyncio
import hashlib
import sqlite3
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
        self.code = self.snapshot = ""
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


class Directory:
    """Only opt-in clients receive the extended protocol. Never publish identity keys."""
    def __init__(self, path):
        self.db = sqlite3.connect(path)
        self.db.executescript("""
            CREATE TABLE IF NOT EXISTS profiles (
                id TEXT PRIMARY KEY, code TEXT UNIQUE NOT NULL, name TEXT NOT NULL
            );
            CREATE TABLE IF NOT EXISTS edges (
                sender TEXT, recipient TEXT, accepted INTEGER DEFAULT 0,
                PRIMARY KEY(sender, recipient)
            );
            CREATE INDEX IF NOT EXISTS inbox ON edges(recipient);
        """)
        self.sessions = {}

    def attach(self, p, identity):
        with self.db:
            row = self.db.execute("SELECT code FROM profiles WHERE id=?", (identity,)).fetchone()
            if row:
                p.code = row[0]
                if p.code in self.sessions:
                    return False
                self.db.execute("UPDATE profiles SET name=? WHERE id=?", (p.name, identity))
            else:
                while True:
                    p.code = f"{secrets.randbelow(100_000_000):08}"
                    if self.db.execute("INSERT OR IGNORE INTO profiles VALUES(?,?,?)",
                                       (identity, p.code, p.name)).rowcount:
                        break
        self.sessions[p.code] = p
        return True

    def snapshot(self, p):
        if not p.code:
            return
        rows = self.db.execute("""
            SELECT code,name,accepted,sender FROM edges JOIN profiles
            ON code=CASE WHEN sender=? THEN recipient ELSE sender END
            WHERE sender=? OR recipient=? ORDER BY name COLLATE NOCASE, code
        """, (p.code,) * 3)
        lists = [[], [], []]
        for code, name, accepted, sender in rows:
            peer = self.sessions.get(code)
            status = peer.state if peer else "offline"
            group = 0 if accepted else 1 if sender != p.code else 2
            lists[group].append(f"{code}:{name}:{status}")
        payload = "|".join(["social", p.code] + [",".join(group) for group in lists])
        if p.snapshot != payload:
            p.snapshot = payload
            p.send(payload)

    def update(self, p, op, code):
        if not p.code or not re.fullmatch("[0-9]{8}", code) or p.code == code:
            return "Invalid code"
        pair = (p.code, code, code, p.code)
        both = "(sender=? AND recipient=?) OR (sender=? AND recipient=?)"
        with self.db:
            if op == "request":
                if not self.db.execute("""SELECT 1 FROM profiles a JOIN profiles b
                                       ON substr(a.id,1,7)=substr(b.id,1,7)
                                       WHERE a.code=? AND b.code=?""", (code,p.code)).fetchone():
                    return "Unknown code"
                if self.db.execute("SELECT 1 FROM edges WHERE " + both, pair).fetchone():
                    return "Already listed"
                for member in pair[:2]:
                    if self.db.execute("SELECT count(*) FROM edges WHERE sender=? OR recipient=?",
                                       (member, member)).fetchone()[0] >= 200:
                        return "List full"
                self.db.execute("INSERT INTO edges(sender,recipient) VALUES(?,?)", pair[:2])
                result = "Request sent"
            elif op == "approve":
                if not self.db.execute("UPDATE edges SET accepted=1 WHERE sender=? AND recipient=? AND accepted=0",
                                       pair[2:]).rowcount:
                    return "No request"
                result = "Friend added"
            else:
                if not self.db.execute("DELETE FROM edges WHERE " + both, pair).rowcount:
                    return "Already gone"
                result = "Removed"
        self.snapshot(p)
        if code in self.sessions:
            self.snapshot(self.sessions[code])
        return result


class Relay:
    def __init__(self, users, public, database):
        self.directory = Directory(database)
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

            self.directory.snapshot(p)

    def leave(self, p):
        if p.state in ("incoming", "outgoing", "direct"):
            self.online[p.target].reset()
        p.reset()

    def command(self, p, msg):
        op, _, arg = msg.partition(" ")
        if op in ("request", "nearby", "approve", "remove"):
            if op == "nearby":
                target = self.online.get(arg)
                if not target or not target.code:
                    p.send("notice|Unavailable")
                    return
                op, arg = "request", target.code
            p.send("notice|" + self.directory.update(p, op, arg))
            return
        if op == "dial":
            code, _, name = arg.partition(" ")
            target = self.directory.sessions.get(code)
            if not target or target.name != name:
                p.send("error|Unavailable")
                return
            op, arg = "call", name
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
        self.directory.db.close()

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
        p = Peer(name, ws)
        key = req.headers.get("X-Blocktime-Key", "")
        if re.fullmatch("[0-9a-f]{64}", key):
            identity = "public:" + hashlib.sha256(key.encode()).hexdigest() if self.public else "private:" + name
            if not self.directory.attach(p, identity):
                await ws.close(code=1008, message=b"Identity already connected")
                return ws
        self.online[name] = p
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
            self.directory.sessions.pop(p.code, None)
            writer.cancel()
            self.broadcast()
            await asyncio.gather(writer, return_exceptions=True)
        return ws


async def health(req):
    return web.Response(text="BLOVOIP ready")


def application(users=None, *, public=False, database=":memory:"):
    if not public and (not users or any(not re.fullmatch(r"[a-zA-Z0-9_]{1,16}", name)
                        or not re.fullmatch(r"[a-zA-Z0-9_-]{24,128}", token)
                        for name, token in users.items()) or len(set(users.values())) != len(users)):
        raise ValueError("Provide unique tokens (24-128 URL-safe characters) in users.json")
    relay = Relay(users, public, database)
    app = web.Application()
    app.cleanup_ctx.append(relay.audio)
    app.router.add_get("/", relay.connect)
    app.router.add_get("/ws", relay.connect)
    app.router.add_get("/health", health)
    return app


def configured_app():
    mode = os.getenv("PUBLIC_MODE", "false").strip().lower()
    database = os.getenv("FRIENDS_DB", "friends.sqlite3")
    if mode in ("true", "1", "yes", "on"):
        print("Public mode enabled. Player names are unverified.", flush=True)
        return application(public=True, database=database)
    if mode not in ("false", "0", "no", "off"):
        raise ValueError("Set PUBLIC_MODE to true or false")
    return application(json.loads(Path(os.getenv("USERS_FILE", "users.json")).read_text()), database=database)


if __name__ == "__main__":
    web.run_app(configured_app(),
                host=os.getenv("HOST", "127.0.0.1"), port=int(os.getenv("PORT", "8080")))
