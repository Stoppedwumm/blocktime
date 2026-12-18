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

ROOM_MODES = {"public", "friends", "server", "private"}
WEB_LIMITS = {"direct": 600, "room": 1800}
RING_SECONDS = 30
CONFIRM_SECONDS = 15
SAMPLES = 320  # 20 ms at 16 kHz


class Peer:
    def __init__(self, name, ws):
        self.browser = False
        self.gains = {}
        self.server = ""
        self.room_protocol = False
        self.calls_v2 = self.friends_only = False
        self.avatar = ""
        self.next_call = 0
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
        self.call_id = ""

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
            CREATE TABLE IF NOT EXISTS rooms (
                realm INTEGER, name TEXT, owner TEXT, mode TEXT, server TEXT, id TEXT, guests TEXT,
                PRIMARY KEY(realm, name)
            );
            CREATE TABLE IF NOT EXISTS gains (
                listener TEXT, speaker TEXT, percent INTEGER, PRIMARY KEY(listener, speaker)
            );
            CREATE TABLE IF NOT EXISTS call_preferences (
                code TEXT PRIMARY KEY, friends_only INTEGER NOT NULL
            );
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
        p.gains = dict(self.db.execute("SELECT speaker,percent FROM gains WHERE listener=?", (p.code,)))
        row = self.db.execute("SELECT friends_only FROM call_preferences WHERE code=?", (p.code,)).fetchone()
        p.friends_only = bool(row and row[0])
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


class Room:
    def __init__(self, owner, mode, server, uid=None, guests="[]"):
        self.owner = owner
        self.mode = mode
        self.server = server
        self.id = uid or secrets.token_hex(6)
        self.guests = set(json.loads(guests))

    def allows(self, peer, directory):
        if self.mode == "server":
            return bool(peer.server and peer.server == self.server)
        if self.owner == peer.code or self.mode == "public":
            return True
        if not peer.code:
            return False
        if self.mode == "private":
            return peer.code in self.guests
        pair = (self.owner, peer.code)
        return directory.db.execute(
            "SELECT 1 FROM edges WHERE accepted=1 AND "
            "((sender=? AND recipient=?) OR (recipient=? AND sender=?))", pair + pair
        ).fetchone() is not None


class Relay:
    def __init__(self, users, public, database):
        self.directory = Directory(database)
        self.public = public
        self.users = users
        self.online = {}
        self.rooms = {name: Room(*fields) for name, *fields in self.directory.db.execute(
            "SELECT name,owner,mode,server,id,guests FROM rooms WHERE realm=?", (public,))}

    def save(self, name):
        room = self.rooms.get(name)
        with self.directory.db as db:
            if not room or room.mode == "friends":
                db.execute("DELETE FROM rooms WHERE realm=? AND name=?", (self.public, name))
            else:
                db.execute("INSERT OR REPLACE INTO rooms VALUES(?,?,?,?,?,?,?)",
                           (self.public, name, room.owner, room.mode, room.server, room.id,
                            json.dumps(sorted(room.guests))))

    def profile_name(self, code):
        return self.directory.db.execute("SELECT name FROM profiles WHERE code=?", (code,)).fetchone()[0]

    def mix_settings(self, p, peers):
        members, invites, candidates = [], [], []
        if p.state == "room":
            room = self.rooms[p.target]
            members = [q for q in peers if q != p and q.state == "room" and q.target == p.target]
            if room.owner == p.code and room.mode == "private":
                invites = [f"{code}:{self.profile_name(code)}" for code in sorted(room.guests)]
                candidates = [q.name for q in peers if q != p and q.code and q.code not in room.guests]
        elif p.state == "direct":
            members = [self.online[p.target]]
        volumes = [f"{q.name}:{p.gains.get(q.code or q.name, 100)}" for q in members]
        p.send("|".join(("mix", ",".join(volumes), ",".join(invites), ",".join(candidates))))

    def broadcast(self):
        peers = list(self.online.values())
        counts = dict.fromkeys(self.rooms, 0)
        owners = {r.owner for r in self.rooms.values()}
        owner_names = {code:self.profile_name(code) for code in owners}
        for p in peers:
            if p.state == "room":
                room = self.rooms[p.target]
                if not room.allows(p, self.directory):
                    p.reset()
                    p.send("notice|Access changed")
                else:
                    counts[p.target] += 1
        for p in peers:
            if p.browser and p.state in WEB_LIMITS and not p.deadline:
                seconds = WEB_LIMITS[p.state]
                p.deadline = asyncio.get_running_loop().time() + seconds
                p.send(f"timer|{seconds}")
            names = sorted(q.name for q in peers if q != p and q.state == "idle")
            rooms = []
            for name, room in self.rooms.items():
                if room.allows(p, self.directory):
                    entry = f"{name}:{counts[name]}"
                    if p.room_protocol:
                        entry += f":{room.mode}:{owner_names[room.owner]}:{room.id}:{int(room.owner == p.code)}"
                    rooms.append(entry)
            p.send("|".join((p.state, p.target, ",".join(names), ",".join(rooms))))
            self.directory.snapshot(p)
            if p.room_protocol and p.state in ("room", "direct"):
                self.mix_settings(p, peers)

    @staticmethod
    def valid_mode(p, mode):
        return (mode in ROOM_MODES and (mode != "server" or bool(p.server))
                and (mode != "friends" or bool(p.code)))

    def allows_call(self, caller, recipient):
        if not recipient.friends_only:
            return True
        if not caller.code or not recipient.code:
            return False
        pair = (caller.code, recipient.code)
        return bool(self.directory.db.execute(
            "SELECT 1 FROM edges WHERE accepted=1 AND "
            "((sender=? AND recipient=?) OR (recipient=? AND sender=?))", pair + pair
        ).fetchone())

    def start_call(self, caller, recipient):
        now = asyncio.get_running_loop().time()
        if not caller.calls_v2 or (recipient and not recipient.calls_v2):
            caller.send("error|Update clients")
            return
        if (not recipient or recipient is caller or caller.state != "idle"
                or recipient.state != "idle" or not self.allows_call(caller, recipient)):
            caller.send("error|Unavailable")
            return
        if caller.next_call > now:
            caller.send("error|Try again soon")
            return
        caller.next_call = now + 3
        caller.call_id = recipient.call_id = secrets.token_hex(12)
        caller.state, caller.target = "outgoing", recipient.name
        recipient.state, recipient.target = "incoming", caller.name
        caller.deadline = now + RING_SECONDS
        recipient.send("ringringmf")
        for peer, other in ((caller,recipient),(recipient,caller)):
            peer.send(f"card|{peer.call_id}|{other.name}|{other.avatar}")
        self.broadcast()

    def answer(self, peer, op, call_id):
        other = self.online.get(peer.target)
        caller, recipient = (peer, other) if op == "confirm" else (other, peer)
        states = ("confirming", "waiting") if op == "confirm" else ("outgoing", "incoming")
        if (not other or not call_id or peer.call_id != call_id or other.call_id != call_id
                or other.target != peer.name or (caller.state, recipient.state) != states):
            peer.send("notice|Expired call")
            return
        now = asyncio.get_running_loop().time()
        if now >= caller.deadline or not self.allows_call(caller, recipient):
            self.leave(caller, "Unavailable")
        elif op == "decline":
            self.leave(recipient, "Declined")
        elif op == "accept":
            caller.state, recipient.state = "confirming", "waiting"
            caller.deadline = now + CONFIRM_SECONDS
            caller.send(f"reply|{call_id}|accepted")
        else:
            caller.state = recipient.state = "direct"
            caller.deadline = 0
            caller.frames.clear()
            recipient.frames.clear()
        self.broadcast()

    def leave(self, p, reason="Cancelled"):
        if (p.state == "room" and self.rooms[p.target].owner == p.code
                and self.rooms[p.target].mode == "friends"):
            self.delete_room(p.target)
        if p.state in ("incoming", "outgoing", "confirming", "waiting", "direct"):
            other = self.online[p.target]
            if p.state != "direct":
                other.send(f"reply|{p.call_id}|{reason}")
            other.reset()
        p.reset()

    def delete_room(self, name):
        del self.rooms[name]
        self.save(name)
        for member in self.online.values():
            if member.state == "room" and member.target == name:
                member.reset()
                member.send("notice|Room closed")

    def command(self, p, msg):
        op, _, arg = msg.partition(" ")
        if p.browser and op not in ("call", "accept", "decline", "confirm", "join", "leave", "privacy", "request", "approve"):
            p.send("error|Unavailable")
            return
        if op in ("request", "nearby", "approve", "remove"):
            if op == "nearby":
                target = self.online.get(arg)
                if not target or not target.code:
                    p.send("notice|Unavailable")
                    return
                op, arg = "request", target.code
            result = self.directory.update(p, op, arg)
            p.send("notice|" + result)
            if result in ("Friend added", "Removed") and self.rooms:
                self.broadcast()
            return
        if op == "gain":
            name, _, raw = arg.partition(" ")
            q = self.online.get(name)
            if not q or q == p or not re.fullmatch("[0-9]{1,3}", raw) or int(raw) > 200 or not (
                (p.state == "direct" and p.target == name) or
                (p.state == q.state == "room" and p.target == q.target)
            ):
                p.send("error|Unavailable")
                return
            p.gains[q.code or q.name] = int(raw)
            if p.code and q.code:
                with self.directory.db as db:
                    db.execute("INSERT OR REPLACE INTO gains VALUES(?,?,?)", (p.code,q.code,int(raw)))
            self.mix_settings(p, list(self.online.values()))
            return
        if op == "avatar" and p.calls_v2:
            if re.fullmatch(r"(s[0-9a-f]{384}|p[0-9a-f]{256})", arg):
                p.avatar = arg
            return
        if op == "privacy" and p.calls_v2:
            if not p.code or arg not in ("everyone", "friends"):
                p.send("notice|No profile")
                return
            p.friends_only = arg == "friends"
            with self.directory.db as db:
                db.execute("INSERT OR REPLACE INTO call_preferences VALUES(?,?)", (p.code,p.friends_only))
            p.send("calls|2|" + arg)
            if p.state in ("incoming","waiting") and not self.allows_call(self.online[p.target],p):
                self.leave(p,"Unavailable")
                self.broadcast()
            return
        if op in ("accept","decline","confirm"):
            self.answer(p,op,arg)
            return
        if op == "call":
            target = self.online.get(arg)
            if not target and re.fullmatch(r"[a-zA-Z0-9_]{1,16}",arg):
                matches = [q for q in self.online.values() if q.name.lower() == arg.lower()]
                target = matches[0] if len(matches)==1 else None
            self.start_call(p,target)
            return
        if op == "dial":
            code, _, name = arg.partition(" ")
            target = self.directory.sessions.get(code)
            if not target or target.name != name:
                p.send("error|Unavailable")
                return
            self.start_call(p,target)
            return
        other = self.online.get(arg)
        if op == "leave":
            self.leave(p)
        elif op == "create" and p.state == "idle":
            mode, _, name = arg.partition(" ")
            if not p.code or not self.valid_mode(p, mode):
                p.send("error|Mode unavailable")
                return
            if (not re.fullmatch(r"[a-zA-Z0-9][a-zA-Z0-9 _-]{0,13}", name)
                    or name != name.strip()):
                p.send("error|Invalid name")
                return
            if any(name.lower() == old.lower() for old in self.rooms):
                p.send("error|Name in use")
                return
            if sum(r.owner == p.code for r in self.rooms.values()) >= 32:
                p.send("error|Room limit")
                return
            self.rooms[name] = Room(p.code, mode, p.server if mode == "server" else "")
            self.save(name)
            p.state, p.target = "room", name
        elif op in ("mode", "invite", "invitecode", "revoke", "delete") and p.state == "room":
            room = self.rooms[p.target]
            if room.owner != p.code:
                p.send("error|Owner only")
                return
            if op == "delete":
                self.delete_room(p.target)
                self.broadcast()
                return
            if op == "mode":
                if not self.valid_mode(p, arg):
                    p.send("error|Mode unavailable")
                    return
                room.mode = arg
                room.server = p.server if arg == "server" else ""
                if arg != "private":
                    room.guests.clear()
            elif room.mode != "private":
                p.send("error|Private only")
                return
            elif op == "revoke":
                room.guests.discard(arg)
            else:
                code = (other.code if other else "") if op == "invite" else arg
                exists = self.directory.db.execute(
                    "SELECT 1 FROM profiles WHERE code=? AND id LIKE ?",
                    (code, "public:%" if self.public else "private:%")).fetchone()
                if not exists or code == p.code or len(room.guests) >= 200:
                    p.send("error|Unavailable")
                    return
                room.guests.add(code)
                guest = self.directory.sessions.get(code)
                if guest:
                    guest.send("notice|Room invite")
                p.send("notice|Invited")
            self.save(p.target)
        elif op == "join" and p.state == "idle":
            nonce, _, name = arg.partition(" ") if p.room_protocol else ("", "", arg)
            room = self.rooms.get(name)
            if not room or not room.allows(p, self.directory) or (p.room_protocol and nonce != room.id):
                p.send("error|Unavailable")
                return
            p.state, p.target = "room", name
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
            expired = False
            for p in self.online.values():
                if p.browser and p.state in WEB_LIMITS and loop.time() >= p.deadline:
                    p.send("expired|" + p.state)
                    if p.state == "direct":
                        self.online[p.target].send("notice|Web time limit")
                    self.leave(p)
                    expired = True
            if expired:
                self.broadcast()
            groups = {}
            for p in self.online.values():
                if p.state in ("outgoing","confirming") and p.deadline <= loop.time():
                    p.send("notice|Timed out")
                    self.leave(p, "Timed out")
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
                        if p.gains:
                            for q, frame in streams.items():
                                gain = p.gains.get(q.code or q.name, 100)
                                if q is not p and gain != 100:
                                    mixed = mixed + (frame * (gain - 100)) // 100
                        p.send(mixed.clip(-32768, 32767).astype("<i2").tobytes())
            tick = max(tick + .02, loop.time())
            await asyncio.sleep(tick - loop.time())

    async def connect(self, req):
        browser = req.path == "/websocket"
        ws = web.WebSocketResponse(heartbeat=15, max_msg_size=1024, compress=False)
        if browser:
            await ws.prepare(req)
            try:
                hello = json.loads(await ws.receive_str(timeout=10))
                if not isinstance(hello, dict) or not all(isinstance(hello.get(k), str)
                                                        for k in ("name", "token", "key")):
                    raise ValueError
                name, key = hello["name"], hello["key"]
                if not re.fullmatch(r"[a-zA-Z0-9_]{1,16}", name) or not re.fullmatch("[0-9a-f]{64}", key):
                    raise ValueError
                if not self.public and (name not in self.users or not hmac.compare_digest(
                        hello["token"].encode(), self.users[name].encode())):
                    raise ValueError
            except (asyncio.TimeoutError, TypeError, ValueError, RecursionError):
                await ws.close(code=1008, message=b"Check username and token")
                return ws
        else:
            if req.headers.get("Upgrade", "").lower() != "websocket" and req.path == "/":
                return await asset(req)
            name = req.headers.get("X-Player", "")
            key = req.headers.get("X-Blocktime-Key", "")
            if not self.public:
                expected = self.users.get(name)
                auth = req.headers.get("Authorization", "")
                if not expected or not hmac.compare_digest(auth.encode(), ("Bearer " + expected).encode()):
                    raise web.HTTPUnauthorized()
                if name in self.online:
                    raise web.HTTPConflict()
            if "X-Player" not in req.headers and "Origin" in req.headers:
                raise web.HTTPForbidden()
            await ws.prepare(req)
        if self.public:
            # Allocate after prepare, with no await before registration.
            taken = {n.lower() for n in self.online}
            while not re.fullmatch(r"[a-zA-Z0-9_]{1,16}", name) or name.lower() in taken:
                name = "Guest_" + secrets.token_hex(5)
        elif name in self.online:
            await ws.close(code=1008, message=b"Name already online")
            return ws
        p = Peer(name, ws)
        p.browser = browser
        p.room_protocol = browser or req.headers.get("X-Blocktime-Rooms") == "1"
        server = req.headers.get("X-Blocktime-Server", "")
        if not browser and re.fullmatch("[0-9a-f]{64}", server):
            p.server = server
        if re.fullmatch("[0-9a-f]{64}", key):
            identity = "public:" + hashlib.sha256(key.encode()).hexdigest() if self.public else "private:" + name
            if not self.directory.attach(p, identity):
                await ws.close(code=1008, message=b"Identity already connected")
                return ws
        if browser:
            p.send("welcome|" + name)
        p.calls_v2 = browser or req.headers.get("X-Blocktime-Calls") == "2"
        if p.calls_v2:
            p.send("calls|2|" + ("friends" if p.friends_only else "everyone"))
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


async def asset(req):
    # Only explicit routes below can serve files.
    name = req.path[1:] or "index.html"
    return web.FileResponse(Path(__file__).parent / "site" / name, headers={
        "Cache-Control": "no-cache",
        "Content-Security-Policy": "default-src 'self'; frame-ancestors 'none'; base-uri 'none'; form-action 'none'",
        "X-Content-Type-Options": "nosniff",
    })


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
    app.router.add_get("/websocket", relay.connect)
    for path in ("/app.js", "/audio.js", "/style.css"):
        app.router.add_get(path, asset)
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
