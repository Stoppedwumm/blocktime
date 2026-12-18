# Blocktime

A client phone for Minecraft Java 1.21.11 with a separate BLOVOIP voice relay.
The phone works on its own. An optional Minecraft server mod lets players see each other’s phones.

Press B to hold the phone. The client renders a three-dimensional handset in
the first-person hand pass and attaches it to your player's offhand in third
person. The illuminated screen, buttons, frame and rear cameras move with
the model. The real offhand item stays equipped and usable. B restores its
usual appearance. On servers without the optional add-on, the phone stays local.

The front lens shows your avatar reaching toward the camera. Incoming calls raise the phone automatically. Press B to silence and hide it. Call status stays in the action bar.

## Install

Use Java 21 and install **one** build in the Minecraft 1.21.11 instance's mods folder.

| Loader | JAR | Additional dependency |
| --- | --- | --- |
| NeoForge 21.11.48 | `blocktime-neoforge-1.8.2.jar` | None |
| Fabric Loader 0.18.4 or newer | `blocktime-1.8.2.jar` | Fabric API 0.141.3 for 1.21.11 |

Fresh installs connect to **wss://blovoip.stoppedwumm.net/ws** with an empty
token when you join a world. Existing relay URLs are preserved. To switch an
older installation, set the URL in NeoForge settings or edit
`config/blocktime.properties` and leave `token=` blank. Pasting
`https://blovoip.stoppedwumm.net/` also works.

Both clients use the same `config/blocktime.properties` settings and can
call each other on the same public or private BLOVOIP node. Direct calls require both clients and the BLOVOIP relay to use 1.7.0 or later. The optional Minecraft server add-on stays at 1.6.0.

### Optional phone sharing on dedicated servers

Put **one** matching server JAR in the Minecraft server's mods folder and restart.
Players can join without Blocktime. The server still needs its usual loader
and any requirements imposed by the rest of the modpack.

| Dedicated server | File | Additional dependency |
| --- | --- | --- |
| Fabric 1.21.11 | `blocktime-server-fabric-1.6.0.jar` | Fabric API for 1.21.11 |
| NeoForge 21.11.48 | `blocktime-server-neoforge-1.6.0.jar` | None |

Use the regular client JAR on players' computers. When both sides support the
optional channel, nearby Blocktime users (up to 64 blocks away in the same
dimension) see a 3D phone in the offhand and a public activity screen. Try
opening Messages, typing, starting a game or switching to the selfie lens.
The sender's real offhand item stays equipped. Users without the client mod
continue to see the normal offhand item.

Sharing is automatic on participating servers. The server assigns the sender's
entity ID and forwards a predefined activity code. The code can reveal that
someone is typing, searching, calling, using a specific app or playing a game.
No phone screen pixels, typed text, search terms, contact names, track titles,
pictures or pairing codes are sent through this feature. Putting away the
phone clears the activity. Clients expire stale entries after about six seconds.

### Build from source

From the repository root with Gradle 9.2.1 and JDK 21, run
`gradle -p neoforge build` for NeoForge or `gradle build` for Fabric.
The outputs are in `neoforge/build/libs` and `build/libs` respectively.
Run `gradle -p neoforge runClient` to launch a NeoForge development client.
The NeoForge project uses the shared networking, contact menu, phone renderer, language assets and mixin
configuration from the root source tree. Check out the entire repository.
Build the optional dedicated server JARs with `gradle -p server/fabric build`
and `gradle -p server/neoforge build`. Each outputs to its own `build/libs`.
GitHub Actions builds all four JARs separately.

### Controls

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

### Typing and Messages

Selecting a text field transfers keyboard input to the phone. Edit with the
usual cursor, deletion and clipboard shortcuts. Enter confirms and Esc cancels
without submitting. The editor appears on the 3D screen. This applies to
search, room names, friend codes, player names and whispers.

Open **Messages** in the bottom right. Select a saved conversation, an online
player or **New message** to enter a username. Confirm in a thread to write,
then press Enter to send. Up and Down scroll history. Left returns to the
inbox. An unread badge counts conversations since joining.

Messages sends only Minecraft `/msg <player> <text>` on the current server.
The recipient can use vanilla chat. No phone-sharing add-on, BLOVOIP account
or relay connection is needed. The server must support whispers and the
recipient normally needs to be online. Server operators and plugins can read
whispers. There is no cross-server delivery, offline queue or read receipt.

The client records both incoming and outgoing vanilla whisper chat events,
including messages sent through regular chat while the phone is hidden.
The sender's copy appears when Minecraft echoes it. Servers that suppress or
replace the standard whisper events with custom text may not show history.
The server may reject a message even when it is typed successfully.
Plaintext history stays under `blocktime-messages/<account UUID>/` inside
the Minecraft instance. Each server address or single-player world has a
separate file. To clear it, close Minecraft and remove the desired file.

### Selfie pose

Open Selfie or flip the camera to the front lens. Your character raises the
offhand and looks towards the phone. The preview and saved shot show the
extended arm. The handset itself stays outside its own lens view. Use F5
while in Selfie to see the phone in your hand from behind or in front.
Taking a photo in this view captures the third-person pose. Cycle back to
first person for the lens view. Left or B restores the original perspective.
The pose is local and follows the selected main hand.

## Phone apps

Gallery, Recipes and Calc work without a relay connection.
Use arrows to move and the configured confirm key (Left Alt or Option) to select.

- **Gallery** reads local PNGs from the screenshots folder, newest first, six at
  a time. Use Up/Down to browse and confirm to switch between thumbnails and a
  fitted photo. Press Left in the grid to go home. Reopen to refresh.
- **Recipes** searches unlocked recipe outputs in the current world's recipe
  book. Select **Type search** and press Enter to browse matches. An empty query lists everything. Confirm a result to see
  its station, output count and numbered ingredient layout. Up/Down selects
  an occupied slot and Right cycles alternatives. Left goes back. Choose Out
  to exit. Search runs locally. Reopen after unlocking more recipes. Custom
  displays and grids larger than 3×3 are skipped.
- **Calc** evaluates decimal arithmetic from left to right. Select +/- to
  change sign, % to divide by 100, DEL to erase a digit, or AC to reset.
  Press Left at the left edge of the keypad to return home.

## YouTube and YouTube Music

The last row opens **YouTube** and **Music**. Both use the optional Blocktime
Media Link extension in desktop Chrome 116+ on the same computer. Audio plays
in your normal browser tab. The phone mirrors a small video preview or shows
YouTube Music track details. No BLOVOIP connection or API key is needed.

1. Unzip the companion archive and keep the extracted folder. Alternatively
   use the repository's `media-link` folder. Open `chrome://extensions`,
   turn on Developer mode, click **Load unpacked** and select the folder
   containing `manifest.json`. Pin **Blocktime Media Link**.
2. Upgrade the extension and the mod together. If you already installed Media
   Link, replace the contents of its original folder and click Reload on
   `chrome://extensions`. Accept the new storage and alarm permissions.
3. Open either phone media app in a world. Enter its eight-digit code in the
   extension and click **Pair this browser** once. The pairing covers both
   apps and survives world changes and restarts. On later visits, the extension
   reuses the site's tab, preferring one playing audio, or opens a background
   tab. Closing it deliberately keeps it closed until you reopen the phone app.
   If the extension doesn't answer within five seconds, Minecraft opens the
   site once in your default browser. Set your paired Chrome profile as the
   default for automatic startup when Chrome is closed.

   YouTube controls and Music reconnect automatically. Chrome requires user
   activation to capture a new tab. For live frames, select the YouTube tab,
   click the extension and choose **Share video**. No new code is needed.
   Playback may still require pressing Play.
4. Return to Minecraft. Up/Down cycles actions. Alt/Option or Right activates
   play/pause, next, previous, 10-second seeks, volume, search or results.
   Left goes back. Search uses your keyboard and Enter to submit. Choose a result to load it in the paired tab. Searching navigates
   that tab, so it can interrupt playback. Results lists up to 15 visible links.
5. Opening another phone app or putting the phone away stops frame delivery.
   The browser can keep playing. Leaving the world closes the bridge and
   stops capture. To revoke access, choose **Forget pairing** in the extension
   while the media app is open. If Minecraft was offline when you removed the
   pairing, press Right on the phone's reconnect screen to clear its key.

The eight-digit code is exchanged for a random key in the local Chrome profile
and `config/blocktime-media.key`. Keep that file private. The extension checks
the local bridge for the selected app while paired. It only creates tabs when
the phone requests them. A new pairing replaces the previous browser's key.

The bridge listens only on 127.0.0.1 port 38761 after opening a media app.
Don't share the pairing code. Chrome captures the selected YouTube tab and
crops to the visible video area before sending 108×61 previews locally at
up to about 11 fps. Anything over that area may appear in the preview.
Music sends metadata only. Names, results and playback state are exchanged
locally. No YouTube credentials, video files or songs are saved by the mod.

Keep the player fully visible in its tab. If playback is blocked, interact
with the tab first and handle consent or sign-in there. Protected content
may appear black. Site layout changes, ad breaks, browser permissions or
unavailable player buttons may limit controls. Previous restarts the current
track if the player has no previous button. The mod does not unlock Premium
features. Navigating away stops sharing that tab.

## NeoForge settings

Open **Mods → Blocktime → Config** to edit the relay URL, masked token,
microphone gain and playback volume. Leave the token blank for public nodes.
Changing the URL or token reconnects the client and ends any active call.
For a different relay, clear the previous token first.

During a call on either loader, open **Volume** on the phone. Choose Mic,
Playback or a participant. Adjust with Up and Down and confirm to save.
Left cancels. Values run from 0% to 200% in steps of 10%. At 100% the signal
is unchanged. Boosting loud audio may cause clipping. Mic and playback
levels are stored locally. The relay remembers your personal levels for
other Blocktime profiles and applies them before mixing. These levels affect
only what you hear.

## Arcade

The phone includes five offline games. Choose **Arcade** and select a game.

- **Sky Relay** is a 3D flight course. Tap the arrows to line up the red
  marker with the mint gate on the little grid. Fly through the gate to
  score and speed up. Three misses end the run.
- **Glow Stack** is a 3D tower game. Press Down to drop the sliding slab.
  Overhangs fall away, perfect drops preserve the footprint and each new
  slab moves along the other axis. Missing the tower ends the run.
- **Orchard** uses the arrows to steer. Eat the fruit and avoid the walls and tail.
- **Night Drive** uses Left and Right to dodge traffic as it speeds up.
- **Pairs** uses the arrows to select tiles and confirm to reveal them.
  Match all eight pairs in as few turns as possible.

Confirm pauses either 3D game, Orchard and Night Drive. In Pairs, move past the bottom row and
choose Pause. The pause menu returns to Arcade. Best scores last for the
current game client session. Friend requests are under Friends → Requests.

### GitHub releases

On pushes to `main`, the build workflow compares the root Gradle version
with the first parent. Change it together with the NeoForge Gradle version
and both mod descriptors. After successful builds and tests, a version
change publishes both client JARs with generated notes under `v<version>`.
Pull requests, unchanged versions and existing releases skip publication.

## Voice rooms

The room directory starts empty. Open **Groups → Create room**. Type a name
of up to 14 characters and press Enter. Select an access mode
to create and join the room. Selecting an existing room shows its owner
and access mode before you join.

| Mode | Who can see and join | When the owner leaves |
| --- | --- | --- |
| Public | Anyone connected to this relay | Stays open |
| Only this server | Players reporting the same Minecraft server address | Stays open |
| Friends | The owner and their accepted friends | Closes for everyone |
| Private | The owner and individually invited profiles | Stays open |

Public, server-only and private rooms remain available even when empty
and after relay restarts. An owner can rejoin and choose **Manage room**
to change access or explicitly delete the room. Changing access immediately
removes participants who no longer qualify. Leaving private mode clears
the guest list. Switching to Friends makes the room temporary.

In **Manage room** for a private room, use **Invite online** for an individual
connected user or **Invite friend** for a friend, including offline friends.
An invitation gives access without automatically joining a voice chat.
Invitees open Groups to join. **Revoke invite** removes access immediately.
Public node names are unverified. For sensitive conversations, use friend
profiles whose codes you have confirmed or use an authenticated node.

Only this server is available in multiplayer when a server address is known.
Clients send a SHA-256 hash of the lowercased address with the default
port removed. Different aliases can separate players on the same server.
A modified client can spoof the hash and a relay can guess common addresses.
Use Private for restricted conversations.

## Friends

Press B, select Friends and press left Alt or Option. Your eight-digit code
appears below the menu. Both people must use the same BLOVOIP node.

- **This server** matches available relay names against Minecraft's local tab
  list. Select a player, then Send request. Only the selected name is sent from the tab list. Public names are unverified, so confirm the code with your friend when
  identity matters. Minecraft server membership is a local filter.
- **Add by code** works across servers and with offline contacts. Type the
  eight-digit code and press Enter to send a request. Esc cancels.
- **Requests** shows pending invitations. Select a person to accept or decline.
  **Sent** lets you cancel an outgoing request.
- **My friends** lists available (+), busy (*) and offline (-) contacts. Select a
  friend to call or remove them. Removal requires confirmation.

Public profiles use a private random key in `config/blocktime-keys/` per account
name and relay URL. Keep these files private and back them up when moving
instances. Losing the key creates a new public profile. On private nodes
profiles follow the authenticated name. Friend codes are for sharing, never
the key file or token.

### Upgrade an existing Linux relay

From the repository root, update the service while retaining its current
public or private setting.

```sh
git pull --ff-only
sudo sh blovoip/systemd/install.sh
```

The service persists profiles, requests, friendships, rooms, guest lists and personal mix levels in
`/var/lib/blovoip/friends.sqlite3`. Manual runs use `friends.sqlite3` in the
current directory. Set `FRIENDS_DB` to change the database path. Back up
the database with the service stopped.

## BLOVOIP

All players use the same relay URL. The node defaults to private mode.

### Browser calls

Open the relay root (for example https://blovoip.stoppedwumm.net/) in a
modern browser. Forward the entire hostname through your tunnel, including
the WebSocket routes. The website runs in the same process and uses the
same port as the mod. HTTPS or localhost is required for microphone access.
For a local test, open http://localhost:8080/ on the relay machine.

Enter a username and leave the token blank on public nodes. On private
nodes use the name and token from the roster. Public usernames are unverified.
The browser stores a random profile key in site storage. Keep it private.
Public browser profiles have their own friend code, separate from the mod.
On private nodes only one connection per account is allowed.

Call a username, pick an available player, or join an existing room.
The recipient answers. The caller’s client automatically acknowledges the answer before voice starts.
Allow microphone access when prompted. Use **Friends and privacy** to
exchange codes or restrict incoming calls. The browser has no Minecraft
server identity, so server-only rooms stay hidden.

During a call, choose **Microphone** to switch browser inputs. The choice is saved in site storage.
The browser uses the device sample rate and converts to and from 16 kHz.
During a call, **Mic** shows outgoing signal and **Incoming** shows audio
arriving from the relay. If Mic stays flat when you speak, check microphone
permission and the selected input. If Incoming moves but you hear nothing,
check tab muting and the system output. Use **Restart audio** after changing
devices or permissions. It keeps your call and remaining time intact.

The Minecraft client handles capture and playback independently. If one
device fails, the call stays connected and the phone identifies the failed
direction. Check Java microphone permission, call volume and the system
default devices, then rejoin. A playback failure does not mute your mic.

| Session | Time available |
| --- | --- |
| Direct call involving a browser | 10 minutes from confirmation |
| Group call in a browser | 30 minutes per browser participant from joining |
| Minecraft direct calls without a browser | Unlimited |
| Minecraft group participants | Unlimited |

The relay ends an expired direct call for both sides. In groups it removes
only the expired web participant. Call again or press **Join** for a fresh
session. No automatic rejoin occurs. The web limits apply to the browser
protocol. The native protocol remains open to compatible third-party clients.

To update an existing Linux installation, run `sudo sh blovoip/systemd/install.sh`
from the updated repository root. This restarts the relay and disconnects
active calls. For Docker, rebuild and recreate the container. Manual installs
must include the `site/` directory next to `server.py`. Older 1.7.0 mods remain compatible but still prompt the caller manually.

### Native Linux service

For Debian or Ubuntu with systemd and Python 3.10 or later, run from the
repository root to install an open node without Docker.

```sh
sudo apt update
sudo apt install -y python3 python3-venv
sudo sh blovoip/systemd/install.sh --public
curl http://127.0.0.1:8080/health
```

The installer creates a dedicated blovoip account, installs the relay and a
virtual environment in /opt/blovoip, and enables and starts blovoip.service.
Edit HOST, PORT and PUBLIC_MODE in /etc/blovoip/blovoip.env. The default
127.0.0.1 listener works with cloudflared on the same host. For remote
clients expose the WebSocket endpoint over WSS as described below.

```sh
sudo systemctl restart blovoip
sudo systemctl status blovoip
sudo journalctl -u blovoip -f
```

Run the installer again without flags after updating the repository to keep
existing settings. To switch to private mode, first prepare blovoip/users.json
as below, then run `sudo sh blovoip/systemd/install.sh --private`. The installer
copies the roster only if /etc/blovoip/users.json does not exist. Update that
installed file for future roster changes and restart the service.

### Public mode

Set `PUBLIC_MODE=true` to accept everyone without a token or users.json.
For a manual launch with dependencies installed, run
`PUBLIC_MODE=true python server.py` from blovoip/. With Docker use
`docker run -d --restart unless-stopped --name blovoip -p 127.0.0.1:8080:8080 -v blovoip-data:/data -e PUBLIC_MODE=true blovoip`
after building the image.

Public names are unverified. Anyone with the URL can see available players,
ring them and join public rooms. Missing, invalid and duplicate names receive
temporary Guest_ aliases. The recipient still chooses whether to answer.
Use Blocktime 1.0.1 or later and leave the token empty in config/blocktime.properties.
Clear any old private token before changing to a public URL.

```properties
url=wss://voice.example.com/ws
token=
```

### Private mode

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
mkdir -p data
docker run -d --restart unless-stopped --name blovoip --user "$(id -u):$(id -g)" \
  -p 127.0.0.1:8080:8080 -v "$PWD/data:/data" -v "$PWD/users.json:/app/users.json:ro" blovoip
```

For Cloudflare Tunnel, point a public hostname such as voice.example.com
at `http://127.0.0.1:8080` from cloudflared on the same host. Allow WebSocket
upgrades on /ws. No UDP port is needed. Don't put an interactive browser
login in front of this endpoint.

### Client setup

Join a world once to create config/blocktime.properties. For private nodes set the following
values in each player's file. The client retries every ten seconds while in a
world. Rejoin to reconnect immediately after a config change.

```properties
url=wss://voice.example.com/ws
token=PASTE_YOUR_OWN_TOKEN_HERE
mic=100
playback=100
```

Blocktime 1.1.0 and later append /ws to a bare hostname such as wss://voice.example.com.
Explicit paths stay unchanged. Older clients need /ws in the URL.
For local testing use ws://127.0.0.1:8080/ws. Remote connections require WSS.

## Calls

Open **Calls → Call username**, type the player's current BLOVOIP username
and press Enter. You can also choose **Online users** or call an accepted
friend from Friends. Players can be on different Minecraft servers if they
use the same BLOVOIP node. Public usernames can change or be impersonated.
Use trusted friend codes when identity matters.

The last Calls menu row shows who can ring you. Select **Everyone** to
switch to **Friends only**, or select it again to reverse the setting.
The relay remembers this per profile, including after reconnects. Only
accepted friendships qualify. The same check applies to username, directory
and friend-code calls. Everyone is the default.

### Answering and connecting

1. The server checks both endpoints, call availability, a three-second
   caller cooldown and the recipient's privacy setting.
2. On approval it sends `ringringmf` to the recipient and exchanges caller
   cards. The recipient has 30 seconds to answer or decline.
3. After the recipient answers, the caller’s client automatically sends
   an acknowledgment for the pending call ID. The relay waits up to 15
   seconds for this response. No second button press is needed on the
   updated website or in Blocktime 1.7.2 and later.
4. Only after a valid confirmation does the server connect voice. Until then
   clients keep microphones closed and the server drops audio. Each attempt
   has a new call ID. Decline, cancellation, timeout or disconnect ends it.

Use the arrows to select an action and Alt or Option to activate it. B hides
the phone without hanging up. During a live call, choose Mute, Volume or
Hang up. Leaving the world or losing the connection ends the call.

### Caller pictures and sounds

- **Calls → My profile** lets you choose your Minecraft skin face including
  its hat layer or a 16×16 pixel drawing. Select **Edit pixel art** to draw
  with the arrows and confirm key. Move below the canvas to pick one of
  16 colors. The last row has Undo, Save and Cancel. Save activates the art.
  Switching back to your skin preserves the saved drawing.
- **Calls → Ringtones** offers Bell, Aurora, Arcade, Harp and Silent.
  Move to preview a sound and confirm to save. Minecraft's master volume
  applies. Silent also disables outgoing ringback.
- Preferences and artwork are stored in the instance's
  `config/blocktime-phone-<UUID>.properties`. The client sends the selected
  8×8 RGB face or 16×16 palette image to the voice relay, which keeps it in
  memory for the session and shares it with the other party when ringing
  begins. Only an initial appears when no picture is available. The optional
  Minecraft server add-on does not receive profile images.

### Minecraft microphone

Choose **Calls → Microphone** before calling or **Microphone** in a live
call or group. Use Up/Down to select a device and Alt/Option to apply it.
Left cancels. An asterisk marks the saved choice. Reopen the picker to
refresh the list or reselect a device to retry. Switching preserves mute
and playback. The choice is stored locally as `micDevice` in
`config/blocktime.properties`. An unavailable selection requires choosing
another mic or **System default**.

The phone's Mic bar shows input after gain while unmuted. If it stays flat,
check **Volume → Mic**, the chosen device and the microphone permissions
for Java or your launcher. If the bar moves, compare it with the browser's
**Incoming** meter and check tab and output volume.

Use headphones. Capture supports 16, 44.1 and 48 kHz mono or stereo Java
Sound inputs. Transport uses 16 kHz, mono, signed 16-bit PCM, 20 ms per
frame, roughly 256 kbit/s per direction plus overhead. Mute stops transmission.
WSS protects transport. The relay can hear audio and mixes it in memory without
recording. There is no end-to-end encryption or echo cancellation.

## Checks

Run `python -m unittest discover -s blovoip -v` after installing the Python
dependencies. For a playtest, connect two clients on different Minecraft
servers to the same relay. Check both main-arm settings with a shield equipped,
take a rear photo and selfie, then test answer, mute, hang up and group audio.
