# Blocktime

A client-only phone for Minecraft Java 1.21.11 with a separate BLOVOIP voice relay.
No Minecraft server mod, resource pack or plugin is needed. The phone is an
orange, rounded iPhone 17 Pro-inspired HUD overlay on your offhand side. It
doesn't replace the item, occupy a slot or change right-click behavior.

## Install

Use Java 21, Fabric Loader 0.18.4 or newer and Fabric API 0.141.3 for 1.21.11.
Put Fabric API and the built blocktime-1.0.0.jar in your instance's mods folder.
To build from source run `gradle build` with Gradle 9.2.1 and JDK 21. The
remapped JAR is in build/libs. GitHub Actions also builds the mod on push.

| Default | Action |
| --- | --- |
| B | Show or hide the phone |
| Arrows | Move between apps or rows |
| Left | Return from contacts, rooms or camera |
| Left Alt / left Option | Select the highlighted action |

Rebind in Options → Controls → Key Binds → Blocktime. Navigation is ignored
when hidden. Camera and Selfie open a full-window viewfinder. Aim with the mouse
and confirm Take photo. Flip lens switches views. Photos go into the instance's
screenshots folder before the HUD is drawn. Nothing is uploaded. The camera
works even without BLOVOIP.

## BLOVOIP

Each player needs their own token on the same relay. A token authenticates a
configured username independently of Minecraft's server authentication.
Use the exact case of the Java account name. Keep the token private.

From blovoip/ on a machine with Python 3.12, create the initial roster once.
Replace Alice and Bob first. The command refuses to overwrite an existing roster.

```sh
python3 -m venv .venv
. .venv/bin/activate
pip install -r requirements.txt
umask 077
python - <<'PY'
import json, secrets
with open("users.json", "x") as f:
    json.dump({name: secrets.token_urlsafe(32) for name in ["Alice", "Bob"]}, f, indent=2)
PY
python server.py
```

Edit users.json and restart to add users or rotate tokens. Give each player
only their token. Defaults are HOST=127.0.0.1 and PORT=8080. Check
`curl http://127.0.0.1:8080/health`. Run one process per directory of callers.
For Docker, from blovoip/ with users.json already created, run

```sh
docker build -t blovoip .
docker run -d --restart unless-stopped --name blovoip --user "$(id -u):$(id -g)" \
  -p 127.0.0.1:8080:8080 -v "$PWD/users.json:/app/users.json:ro" blovoip
```

For Cloudflare Tunnel, point a public hostname such as voice.example.com
at `http://127.0.0.1:8080` from cloudflared on the same host. Allow WebSocket
upgrades on /ws. No UDP port is needed. Don't put an interactive browser
login in front of this endpoint.

Join a world once to create config/blocktime.properties. Set the following
values in each player's file. The client retries every ten seconds while in a
world. Rejoin to reconnect immediately after a config change.

```properties
url=wss://voice.example.com/ws
token=PASTE_YOUR_OWN_TOKEN_HERE
```

For local testing use ws://127.0.0.1:8080/ws. Remote connections require WSS.

## Calls

Calls lists available players across all Minecraft servers using this relay.
Select a name to ring them for up to 30 seconds. They open the phone and
choose Answer or Decline. Groups lists four shared rooms and occupancy.
Anyone on the roster can join a room. Choose Mute or Hang up during a call.
Hiding the phone keeps the call active with a status indicator. Leaving the
world or losing the connection ends it. There is no automatic call resumption.

Use headphones and allow Java or your launcher microphone access. Audio uses
the default Java Sound devices at 16 kHz, mono, signed 16-bit PCM, 20 ms per
frame, roughly 256 kbit/s per direction plus overhead. Mute stops transmission.
WSS protects transport. The relay can hear audio and mixes it in memory without
recording. There is no end-to-end encryption or echo cancellation.

## Checks

Run `python -m unittest discover -s blovoip -v` after installing the Python
dependencies. For a playtest, connect two clients on different Minecraft
servers to the same relay. Check both main-arm settings with a shield equipped,
take a rear photo and selfie, then test answer, mute, hang up and group audio.
