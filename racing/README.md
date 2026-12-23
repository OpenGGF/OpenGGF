# Racing: the Time Attack mod and the racing server

Time Attack is a mod; reusable networking stays in the engine:

```
src/main/java/com/openggf/net/   shared protocol, room services, clients, identity,
                               JDK room host and ghost codec
racing/time-attack/             Time Attack rules, menus, settings, ghosts and race flow
                               (openggf.timeattack)
racing/server/                  master server, Netty dedicated host, attempt verifier,
                               load-test and track-profile tools (openggf.racing.server)
```

The networking contracts marked `@ModApi` are available to any mod without installing
Time Attack. Internal handshake and WebSocket parsers remain implementation details.
The core dependency fence prevents networking from calling gameplay owners or mod code.
For component, lifecycle and integration diagrams, see the
[multiplayer Time Attack architecture reference](../docs/architecture/research/multiplayer-time-attack.md).
For custom messages and rules, scene mods can use the existing owner-scoped `SceneNetwork`
API (used by Sitar Hero). Putt Putt Paradise's existing direct TCP implementation is
unchanged; it can adopt shared transport separately from Time Attack's racing protocol.

The mod reaches the engine only through the public Mod API: a master-title entry, scene-launched
gameplay runs and the run host (see
[Title entries and gameplay runs](../docs/modding/guides/gameplay-runs.md)). Each run is a stock,
non-saving session with no mod content, so ghost times stay comparable across players.

## Playing and existing data

Open **Mods** on the game shelf, select **Time Attack** under **Included**,
choose **Play** or **Try once**, grant the cartridge you want to race,
then choose **Open game menu** and open **Extras > Time Attack**. Launching a mod
session requires a matching [isolation runtime](../tools/mod-isolation/README.md),
with no in-process fallback. Inside the isolated worker, Time Attack provides
**Solo** only, keeps its progress in the session's own save profile, and has no
network access or access to host configuration, identity or ghosts. See
[Installing mods](../docs/modding/installing-mods.md) and the
[configuration guide](../CONFIGURATION.md#time-attack-bundled-mod).

The multiplayer room modes, master-server browser, LAN hosting, chat and
existing-config migration described below apply only in an unsandboxed
development launch for trusted local source (such as `ggfmod run` or the server
tools). Never use a development launch to run a downloaded package. In that
environment, Time Attack also exposes Host LAN, Join LAN and Browse, with
short-code joining through the configured master. Room creation offers Public or
password-protected Private access. Private rooms are unlisted, and an invite
never bypasses their password.

**Host LAN** tries to register with the configured master. Choose **Settings >
Master server > Off (LAN only)** for manual LAN only. DIRECT joins share
the host address with the joining player. For a public room without
direct peer connections, choose RELAY in Browse.

The browser lists the master's **official rooms** first, tagged OFFICIAL. The server runs
them itself: they stay open when empty, and nobody hosts them, so no player can start a
round, change the ready rule or chat mode, or invite. A round starts as soon as everyone
present is ready, or 30 seconds after the first player readies; the lobby shows which. After
the results the room moves to its next track, by rotation or by the usual vote. Joining,
readying, racing, leaving and rejoining work as in a player's room, and a NEW player may join
one. Operators configure them as described in [official rooms](deploy/README.md#official-rooms).

Room members see one another's names and finish times. Rooms label this
**Times shared in this room · Unverified** (compactly **SHARED TIMES · UNVERIFIED**):
the times stay in the room and the server has not verified them.
A relay with an available matching verifier can request an input recording
for a spot check. See the [service assessment](../docs/architecture/audits/2026-12-16-multiplayer-security-08.md)
for operator controls.

**R** retries an act by default; **Settings > Retry key** captures another keyboard key.
There are no lives: after a death the animation plays (press jump after half a second to skip
the rest), the act reloads straight from its start without a title card, and once the level is
visible a 3-2-1 countdown holds control before the fresh attempt. Solo and room runs behave the
same; neither the fade-in nor the countdown is part of the attempt's time. In Sonic 3 & Knuckles
this countdown and a room's round-start countdown use Death Egg Zone's tunnel-launcher sounds: a
ready beep as each of 3, 2 and 1 appears and the launch sound on GO. Acts start without
their intro cutscene (Angel Island 1 begins on the beach), so the clock measures the race.
The game's own HUD shows that clock: its TIME counts the attempt (first input to finish), to the
hundredth (`0:00.00`), in each game's own HUD digits. Time Attack lays the native HUD out for
racing (`RunHandle.setHudProfile`): TIME on the top row and RINGS beneath it, with no score or
lives, and its own panel with the best time and the latest split sits directly under them, lined
up with their labels (`LevelOverlayCanvas.hudOriginX`). In a room, the room panel takes the
top-right corner, and a progress bar spans the bottom of the screen: every racer is a segment in
their name colour at their true place, and racers at the same place stack upwards, so a column's
height counts them; yours is outlined in white at the bottom of its column. A column draws at
most five segments (you, then anyone hurt, then by slot) under the number of racers there, so a
big room's pack stays short. A racer's segment
flashes red and shakes while they are hurt and briefly after; other players' hurt state travels
in their ghost frames.
In isolated solo play the scene saves each best together with its inputs in the
session profile. Each profile holds up to 24 bests or 2 MiB of ghost data.
If either limit is reached, the previous best remains intact. The session
cannot import host ghosts, settings or identity. Use **Save and exit** to
commit the latest best. **Try once** discards new records.

In an author run, best and imported ghosts remain in `ghosts/`, and player identity remains in `identity/`.

A best save validates the ghost and its input recording before publication. The
atomic `.ggfghost` file selects an immutable input sidecar by its recorded hash;
the familiar `.ggfinputs` filename remains a legacy copy. The HUD distinguishes
an unconfirmed save, a preserved rejected primary, and a saved record whose legacy
copy still needs maintenance. This is one atomic publication authority, not a
two-file crash-atomic rename. Existing primary/history pairs remain available
while a new record is staged, and previous valid ghosts can be used for playback
without permitting an overwrite of a corrupt or future primary.

Per-route hash sidecars retain the best and two previous records. Legacy sidecar
lookup visits paths lazily, skips corrupt/oversized files, and limits depth to six,
entries to 4096, legacy sidecars to 512 plus one hash-matching sidecar, and each
input recording to 36,000 frames plus
4096 bytes of metadata. A checked search failure means a requested upload is
unavailable; it does not fault the scene. Ghost clocks and splits must be ordered
within the 36,000-frame recording budget; partial pose streams remain valid.

On first opening, if the mod has no settings file, it imports the old engine's retry,
network and minimap preferences from `config.yaml` or `config.json` and their `.bak` or
numbered backups. Live configuration values take precedence over backup values. It writes
`settings.txt` in the mod's owner storage without changing the source files or replacing
existing mod settings. Configuration files are limited to 1 MiB for this import.

A new player (no saved name and no `identity/player-identity.key`) chooses a display name
before any mode starts; Escape returns to the master title instead of skipping. Names may use
any left-to-right script, typed through the platform's keyboard layout or input method, and are
stored canonical (`DisplayNames`: NFC, single spaces, at most 20 code points and 64 UTF-8
bytes). Profiles that already have an identity but no name keep the identity-prefix name. The
settings page and the lobby's PROFILE action rename the player and edit their look without a
new identity; the lobby announces the change with `UpdateProfile` while the room is in its
lobby phase. Addresses, ports and URLs stay ASCII; chat accepts visible text in any script.

### Communication

Rooms have three communication modes. **Full Chat** allows typed messages and
**Quick Chat**. **Quick Chat** allows only the canned-message chooser. **Off**
disables both. A player's new rooms request Full Chat by default; change **Settings >
Room chat** before creating one, or use the owner's **CHAT** rule in the lobby.
The browser and lobby show the effective mode. Public master-hosted relay rooms
default to a Quick Chat maximum; their owners can restrict further. Player-hosted
direct rooms follow their owner's choice. The master does not announce its limit,
so the browser's Create row offers a relay room at most Quick Chat; the lobby
shows the mode the room received.

Choose **QUICK CHAT** in the lobby, or press **Q** during a race and then **1–8**
to send a phrase. Press Q again to close the race chooser. If Q is the retry key,
the shortcut is **P**; the HUD shows the active key. Choosing a phrase does not
pause the race or use the same key press to retry. Typed entry remains available
in Full Chat lobbies. Both message kinds share the two-second sender cooldown and
the public relay's existing new-player trust mute.

In the lobby, select **QUICK CHAT** with the normal menu controls. Keyboard
activation opens the numbered list; controller activation opens an eight-way
radial menu. During a race, **click the right stick** to open or close the wheel,
**aim that stick** at a phrase, and press the **right trigger** to send. The wheel
uses the same aiming and send controls in the lobby; Back also closes it there.
The center selects nothing, and squeezing the trigger there sends nothing.
Each wedge has a short caption; the full selected phrase appears below the wheel.
Keyboard Q/P activation keeps the numbered list. The left stick, D-pad, face
buttons and Start keep their gameplay duties; the race continues with the chooser
open. The first connected pad owns the race chooser. Connecting with controls
held does not act, and disconnecting that pad closes its chooser. Disabling
controllers in the hub's Settings also disables these race controls.

Personal settings are in the hub's **Settings > Gameplay**: **Censor Profanity**
defaults on, and **Disable Multiplayer Chat** defaults off. Censorship runs only
on the receiving client and masks matching words in message bodies and sender
labels. Disabling chat clears local history and discards subsequent typed and
quick player messages; connection and race notices, rosters, votes and LAN invites
remain visible. Sending remains governed by the room's mode.

The small dictionary contains conservative starter entries for English, French,
German, Spanish, Italian, Portuguese, Polish, Russian, Turkish, Japanese, Korean
and Chinese. Matching normalizes whole Unicode tokens, so Scunthorpe and other
benign containing words remain unchanged. It does not provide comprehensive
language coverage, segmentation of unspaced sentences, or detection of disguised
spellings. The dictionary is an original project selection, loaded once, with 39
keys in 1,446 UTF-8 bytes; history rendering is cached instead of filtering every
frame. Quick Chat wording is English for this MVP. Messages carry stable phrase
IDs and host-supplied track context so a future community translation can render
the recipient's language without changing the wire meaning.

The racing wire protocol is version **10**. Upgrade clients, room hosts and the
master together; older or incomplete message schemas are rejected.

`settings.txt` keys for the look: `lookBase` is the base colour (three hex digits `BGR`, the
Mega Drive colour word; empty for the stock "Classic" look) used for the player's name and
ghost. `lookPalette.<game>:<character>` (for example `lookPalette.s3k:tails=2EEE.900E`) holds a
custom palette as `.`-separated `IBGR` entries of that character's 16-colour line; without one
the body ramp follows the base colour. Unreadable look values fall back to the stock look or
the preset ramp. The canonical look sent on join comes from
`TimeAttackSettings.appearanceFor(game, character)`.

Solo picks a **Zone** and then a track within it: every act `TimeAttackTrackCatalog.eligibleFor`
accepts (17 acts in Sonic 1 and Sonic 2, 28 in Sonic 3 & Knuckles) and, for Sonic 3 & Knuckles,
an **Arenas** group with the five Competition arenas at their native size. A solo arena adds
**Laps** (1 to 9, default 5) and **Items** (off by default). Items off runs the native
`TIME_ATTACK` arena mode with monitors off; items on runs solo `MATCH_RACE` with the
Competition item monitors. The clock starts at the native GO and the HUD shows the lap,
the best lap and the record. Bests and ghosts are kept per arena, character, lap total and
items setting (`arena-<n>-<laps>laps-<items|noitems>-<character>.ggfghost`); Competition
rooms never write solo bests. Start or Escape offers Restart race and Leave race, and a
finished race returns to the menu after three seconds.

Round-end votes offer three acts from the room's vote pool. Each game's default pool is
every act of the room's mode that ends in a results tally; a Sonic 3 & Knuckles
Competition room's default pool adds the five arenas. Acts that finish at their own exit
(Sky Chase, Hidden Palace and the others) race in solo Time Attack only. With **Host LAN** or **Browse**, the menu's **Vote pool** row
chooses the default pool or a custom pool with Left/Right; Enter opens the pool editor.
The editor shows the menu's game only, so only games whose ROM is available. NEW POOL and
the default row start from the default pool's acts. Any act that ends in a results tally
can be added: signpost acts and boss/capsule acts, never special or bonus stages (see
`TimeAttackTrackCatalog.eligibleFor`). A pool holds 3-32 acts of one game; 32 is the room
protocol's vote-pool limit, and three leave a choice after any race. `settings.txt` keeps up
to eight pools per game as `votePool.<game>.<n>=<zone>:<act>,...|<name>`, for example
`votePool.s2.1=0:1,1:1,7:2|Boss acts`. The acts are the engine zone/act ints, `n` counts from
1 in creation order, and the name is display text of at most 20 code points after the first
`|`. `votePoolChoice.<game>=<name>` records the chosen pool; if it is absent or names no saved
pool, rooms use the default pool. Unreadable pool lines are dropped. Before creating a room,
the chosen pool is checked against the eligible catalog, including the locked character's
acts. The master checks it again, and either one rejects a bad act with the reason. In S3K the
Lava Reef boss act, Sky Sanctuary and Death Egg 1 are Sonic/Tails acts. When a vote picks an
act the player's character cannot race, that round uses the act's first permitted character.

### The lobby level

In a room, the lobby menu draws over a short level of the room's own game that every player
spawns into (`LobbyAreas`): the Hidden Palace arena where Knuckles fights Sonic for S3K (engine
zone 22 act 1, fenced left of the fight trigger so the fight never starts), the start of Green
Hill 1 for S1 and of Emerald Hill 1 for S2. The fence is a `RunArea`: every load (launch, act
restart, death reload) places the character at its spawn and the engine holds the camera inside
it each frame, after the act's own level events. The lobby run is `GameplayRunPolicy.isolatedAct().withFastRestarts()`
and restarts its act on completion; a death reloads at once at the fence spawn with no lives
counter, game over or countdown. A
room's lobby that cannot load or faults falls back to the menu on its own for that room.

The menu owns the controller while it is shown (`RunHandle.holdControls`).
`RaceLobbyScreen` uses cards in the multiplayer HUD's panel style. The header
shows the room, the next track and the timing label. Each player has a ready
box, a HOST or NEW badge where applicable, and a character. Between rounds in
verified rooms the track vote or last round's podium can replace chat. The menu
shows the ready rule, a status such as "Waiting for 3 players", "Everyone is
ready" or "Ready is optional", and any notices. Ready boxes identify the
players still to respond. Cards size to their content so the level stays
in view. While the menu covers the level (`RunHandle.setLevelCovered`), the
stock HUD and ghost nameplates stay hidden and the timer keeps running. Each
player's identity tag, which tells two players with one name apart, is on the chat and invite
page. **Ready up** marks the player ready (`SetReady`; their ready box fills). Once ready, Start or Enter
on the lobby's own page hides the menu and hands the controller to the character; pressing it
again brings the menu back, like a pause menu. While ready, A (Space) confirms menu actions,
because Start/Enter is the toggle; text editors keep Enter. On the focused chat card,
Tab opens Room details on a keyboard, before and after readying; its cap names Tab. The run plays behind the still-active
Time Attack scene (`SceneGameplay.launchBehind`), so Start and the pause key never pause it.

The room owner's **Ready rule** is `REQUIRED` (the owner's Start round is refused until every
present player is ready), `AUTO` (everyone counts as ready on joining) or the default
`DEFAULT_BY_SIZE` (required with five or fewer players present, `AUTO` with six or more,
re-evaluated as players join and leave; an auto-readied player keeps it unless they unready).
Nothing auto-starts. Ready clears at each round start and in `AUTO` is re-applied at once. The
owner's last choice is `readyRule` in `settings.txt` and is re-sent when they open a room.

Other players appear as named ghosts in their looks. Each client streams its lobby pose between
rounds (`TYPE_LOBBY_FRAMES`, three frames a packet) and the host relays nearby poses every tick
(`TYPE_LOBBY_AGGREGATE`; relay rooms send each recipient its eight nearest senders). Hosts accept
lobby frames only in the lobby, results and vote phases, keep streams forward-only, cap their
rate and per-frame movement, skip congested recipients and close a member after repeated
violations. Ghosts also draw in sprite-masking zones such as Hidden Palace.

Settings edits keep their accepted values when storage refuses or throws on publication.
The settings page reports a pending save, retries every 60 scene ticks, and flushes
pending settings on resume or exit. Imported legacy preferences follow the same retry
path, with complete join addresses discarded. Invites and passwords are never saved
or automatically logged; existing user-authored invite files remain untouched. A
failed exit flush remains unconfirmed; reverting to confirmed values cancels an
obsolete retry.

Finished attempts retain at most 128 input recordings and 2 MiB of encoded bodies in memory.
Each body has the existing 36,000-frame/4096-byte metadata limit. Unstamped records remain until
explicit round end, then receive the ten-minute upload grace period. Duplicate bodies preserve
that expiry; conflicting bodies or exhausted capacity are explicitly refused before copying.
The uploader admits eight jobs including its active request, deduplicates pending requests and
its last sixteen successful URLs, and rejects conflicting bodies for the same URL. Each uploader
keeps its original session token. Closing resolves all accepted callbacks once and prevents queued
work from sending or retrying; duplicate/rejected admissions own no callback.

## Build and test

Use a Java 25 JDK for the engine, mod and server. Set `JAVA_HOME` to that JDK
when another Java version is on `PATH`. The generated server launcher uses the
selected JVM and declares native access for SQLite and engine verification.

Both projects compile and run their tests with the engine's test classpath, so the ordinary
suite covers them along with the shared networking tests:

```bash
python3 tools/testing/maven_queue.py -Dmse=off "-Dtest=com/openggf/net/**/Test*,openggf/racing/**/Test*,openggf/timeattack/**/Test*" test
```

`python3 tools/testing/maven_queue.py -Dmse=off package` packages `racing/time-attack` as the bundled mod (`openggf.bundled.mods` in
`pom.xml`) through `ggfmod package` with warnings as errors; `TestTimeAttackModPackage` checks the
same thing in the suite. Native and JVM distributions carry the same build-pinned
Time Attack JAR. Native archives keep it in `bundled/` beside the executable,
and universal JARs embed it under `openggf-bundled/`. Ordinary players on both
JVM and native builds launch it in a separate restricted worker from **Mods**
using a matching [isolation runtime](../tools/mod-isolation/README.md), with no
in-process fallback. A native executable alone refuses to launch mod sessions.
Native author qualification checks live in the separate developer build
described in the [native recipe](../tools/native-image/README.md) and execute
trusted local source unsandboxed.

Native distribution targets are Linux x64, Windows x64 and Apple Silicon.
The [final-recipe qualification record](../docs/architecture/research/2026-10-08-graalvm-native-mod-feasibility.md#final-platform-recipe-and-updated-branch-qualification-2026-10-27)
contains bounded local Linux evidence; final-recipe Windows/macOS runtime,
gameplay and memory qualification remain unverified there. Earlier Windows
PE/Wine checks are source/recipe-specific. A build or normal-boot Time Attack
check does not establish hosted races, arbitrary code-mod compatibility or
platform-wide gameplay support. Qualify the actual package and services before
advertising those outcomes. The Mod API remains an unpublished candidate.

## Running the server tools

```bash
python3 racing/server/build.py
target/racing-server/racing-server master --config master.yaml
target/racing-server/racing-server verifier --master https://host:27900 --registration-token-file /path/to/verifier-token --rom s3k.gen --data ./verifier-data
target/racing-server/racing-server load-test --n 256 --duration 30 --mix adversarial
target/racing-server/racing-server socket-stress --transport relay --players 4 --duration 1 --mix mixed
target/racing-server/racing-server fingerprint s1.gen s2.gen s3k.gen
```

`fingerprint` prints the determinism fingerprint players report for each ROM with this build
(`--version <engine version>` names another build), for an official room's
`determinismFingerprint`.

The verifier embeds the engine to replay attempts, so build it from the same engine commit as the
clients it verifies. Master settings are documented in
[CONFIGURATION.md](../CONFIGURATION.md#racing-server-master-verifier-settings).

For Linux servers, [Docker deployment](deploy/README.md) provides separate
master/relay and verifier images, standalone `docker run` commands and an optional
single-host Compose setup. It also describes the 0.8 launch mode (relay rooms,
Quick Chat, no workers) and how an operator admits the first host on a fresh master. Both deployment styles use the same images, TLS and
file-backed secrets. Verifiers can move to separate machines without changing the
service protocol. Source and packaging remain here because verification shares the
client engine build identity.

Anonymous creation-proof reconnect stamps share the configured new-identity cache
size and TTL limits (`newIdentityCacheSize`, `newIdentityCacheTtlMinutes`). Reconnects
refresh LRU order but cannot extend the proof's expiry. Pending room attachments
retain at most five room grants per master connection for 30 seconds after each
successful join, including the relay creator's initial grant. Attach consumes the
grant once; an expired or evicted grant requires a fresh rate-limited join.

## Adversarial and capacity testing

The ordinary tests combine decoder fuzzing with stateful room/broker attacks and
real transport lifecycle tests. `TestRoomHostAdversarial` applies a reproducible
corpus at connection, challenge, lobby, countdown, active/reset/finished attempt,
round-end, vote and disconnected boundaries, retaining a healthy witness.
`TestRoomBrokerAdversarial` covers master admission, proof, credential and tunnel
authority. `TestMasterTransportLifecycle` holds executor boundaries to reproduce
disconnect/handoff races and checks actual socket admission and shutdown.
Failure context identifies the seed, state and operation. Existing TLS binding,
HTTP admission, slow-consumer, client-timeout and parser-fuzz tests complement these
cases; this is bounded coverage, not proof against every possible attack.

`TestGuestTunnelBounds` covers fallback text and binary in both directions against
the receiver's reported outbound queue: above 1 MiB, the affected guest closes and
its tunnel is removed with one host notification; exactly 1 MiB still forwards.
The host's shared master link and room registrations survive, including unrelated
tunnels and replacement admission after the queue drains. This telemetry check
does not bound cross-event-loop tasks, lifecycle notices or global socket scale;
see the [network contract](../docs/architecture/next-line-subsystems.md).

`socket-stress` runs production clients and servers on owned local endpoints. It
checks simultaneous room admission, a rejected extra player, identity/slot isolation,
ghost delivery, accepted finishes and standings, reconnection and server shutdown.
`--mix mixed` varies idle starts and burst delivery; the report distinguishes expected
rejections from unexpected failures. Inputs are synthetic cosmetic ghost poses,
not engine gameplay or verified input recordings.

The supported maximum is **256 players in a relay room** and **8 in a direct room**.
Select `--transport relay`, `jdk` or `netty`. The real four-connections-per-IP rule
stays enabled: an owned byte-transparent proxy binds separate `127/8` source
addresses. This requires OS support for those loopback addresses and fails explicitly
when unavailable. There is no external target option. Relay capacity identities are
established before measurement, because new identities intentionally face a stricter
high-occupancy admission gate. This measures one room, not an unlimited number of
master connections or rooms.

Build before running a measurement. On Linux, the existing isolated measurement
runner excludes linked-worktree tests and wrapped builds:

```bash
JAVA_HOME=/usr/lib/jvm/java-25-openjdk python3 racing/server/build.py
python3 tools/performance/run_isolated.py --estimate-seconds 180 \
  --audit-report target/racing-stress-audit.json -- \
  target/racing-server/racing-server socket-stress \
  --transport relay --players 256 --duration 10 --cycles 1 --seed 4675398 \
  --mix mixed --report target/racing-stress.json
```

Use `--transport jdk --players 8` and `--transport netty --players 8` for direct
capacity. `--cycles` repeats complete setup, traffic, recovery and teardown for
lifecycle soak coverage. `--timeout` bounds individual network waits; it is separate
from `--duration`, which controls the paced traffic. Unknown/duplicate options and
out-of-range configurations fail. A failed contract returns a nonzero CLI exit and
includes bounded failure details in the report.

Read the work and error counts before interpreting timing. Ping percentiles are
end-to-end through the local source proxy, using a bounded sample reservoir.
CPU, sampled used heap and GC belong to the **whole colocated JVM**, including clients,
proxy and server. Control-only warmup does not establish steady-state ghost throughput;
startup/JIT and the load generator can affect the measured interval. Compare repeated
equivalent runs and report variation before claiming a performance change. Normal
correctness tests do not use absolute latency thresholds. Socket and helper cleanup
is observed; JDK-managed HTTP-client selector/executor reclamation is not a separate
thread-leak certification.

The older `load-test` remains an in-process diagnostic: it times only hub ticks and
reports the largest emitted packet, not transport queue depth. It cannot establish
socket throughput. The [design and delivery record](../docs/architecture/plans/2026-10-21-racing-stress-system.md)
records the architecture, validation and remaining coverage limits.

### Rehearsing a master

`racing-server rehearse OUTPUT REPOSITORY_ROOT ROLE SCENARIO SIGNAL_DIR [MASTER]` runs one
real display-free client through the shipped Time Attack menus. It is the launch
rehearsal for a [production master](deploy/README.md#production-master-amp). Start two
processes, `host` and `guest`, with the same `SCENARIO` and `SIGNAL_DIR` (`official` and
`down` need only the guest). They wait
for each other through marker files in that directory. The scenarios are:

- `relay`: the guest's room creation is refused while its identity is NEW. The host
  creates a public relay room and shares its ID through the signal directory.
  The guest selects that ID in the browser on both visits, even when official
  rooms or rooms with the same name appear above it.
  Both ready up and race S1 GHZ1 from the maintained controller movie to a natural
  finish, and both standings must arrive. Then the guest leaves and rejoins.
- `private`: the host creates a password room and passes its invite code. The guest
  checks that the room is not listed, joins by code, is refused with a wrong
  password and is admitted with the right one.
- `official` (role `guest`): the master must list an official room first, with S1 GHZ1 as
  its first track and this build's [fingerprint](#running-the-server-tools). A NEW guest
  joins it, readies, and the round starts with nobody hosting. The guest races to a natural
  finish, waits for the results, leaves, and finds the room still listed to rejoin.
- `down` (role `guest`): browsing a master that is not running must end in an error.
- `lan`: with the master Off, Host LAN and Join LAN by invite.
- `solo`: with the master Off, a solo run to the finish (role `solo`).

`MASTER` is `wss://host:port/master` or a bare name. Each `OUTPUT` becomes that
client's working directory, holding its `identity/`, settings, `events.jsonl` and
PNG stills. The tool paces itself at 60 Hz, because room presence and countdowns
use wall-clock time. It never prepares trust. A client creates its identity when it
first connects, so after its first browse the host writes its fingerprint (the
SHA-256 of `identity/player-identity.pub`) to `SIGNAL_DIR/host.identity` and waits.
The operator then [admits](deploy/README.md#admit-the-first-host) that fingerprint,
or confirms an earlier admission, and creates `SIGNAL_DIR/operator.admitted`. The launch rules match the lobby
recording below: build the bundled mod, set `-Dopenggf.installDir` to `target`,
leave `DISPLAY` and `WAYLAND_DISPLAY` unset, and use a fresh directory outside
the repository.

### Recording a lobby demonstration

`racing-server capture-lobby OUTPUT REPOSITORY_ROOT GAME` (GAME `s1`, `s2` or `s3k`) drives the
display-free Engine through Extras > Time Attack with the setup guide skipped, hosts a LAN room for GAME, and records its
lobby level: three loopback protocol peers with international names and looks join, ready up and
walk beside the player (replaying the player's own recent poses at an offset, so their animation
is the game's own); the player readies, hides the menu, runs both ways, brings the menu back and
starts the round. Same launch rules as below (fresh owned directory, `DISPLAY`/`WAYLAND_DISPLAY`
unset, bundled mod built). Outputs PNG stills, `lobby.mp4` (with FFmpeg) and `state.csv`
(mode, position, menu state and the received lobby ghosts' positions). The peers' poses are
synthetic.

### Recording a capacity demonstration

`racing-server capture-video OUTPUT REPOSITORY_ROOT 256 [WINDOW_SECONDS] [ROUTE_OR_DIR]` skips
the setup guide and records the legal screen, master title, Extras, Time Attack,
browser, full relay lobby, countdown and natural Green Hill Act 1 finish. Build
the engine and its bundled Time Attack mod before the server CLI; set
`-Dopenggf.installDir` to the engine install directory containing `bundled/` when
running from class directories. FFmpeg and Linux surfaceless EGL are required.
Launch from a fresh owned directory outside the repository, with `DISPLAY` and
`WAYLAND_DISPLAY` unset. The supplied repository root provides the original S1
World REV01 ROM and maintained `ghz1_fullrun.bk2` controller input (offset 840).

The visible player always drives the maintained movie. By default the 255
authenticated clients replay a separate recording of that movie. Passing one
route file replaces the recording. Both use paired faster and slower timelines
with smooth surges. The tool checks for a middle finish and for ghosts entering,
leaving and returning to the viewport.

For distinct runs, invoke `openggf.racing.server.tools.TimeAttackRouteTool` with
`REPOSITORY_ROOT OUTPUT_DIR --batch MOVIE_DIR` on the server classpath. Each
BK2 must match the maintained movie through frame 839. Start with an empty
output directory and pass it as `ROUTE_OR_DIR` once recording succeeds. Bots
cycle through the ghost files in filename order, one start per frame, at
recorded speed. Choose a round window long enough for the last start and
slowest run. The placing and visibility changes depend on the recordings.

Both modes use unverified protocol clients. Only the camera player runs the
engine during capture. The route recorder uses no-device audio and supplies
no gameplay state. The demonstration seeds established identities and a
low-cost creation proof for loopback use. The usual address, room and live
ghost limits apply. The tool requires natural player completion and every
standings row, then checks socket and proxy shutdown.

Outputs are `gameplay-silent.mp4` (30 fps), stereo `audio.pcm`, `chapters.csv`,
`state.csv` (including rendered and viewport-eligible ghost transitions), stills
and `result.txt` (including the audio rate, final rank and churn totals). Mux the PCM as
signed 16-bit little-endian stereo at that rate with the MP4 using FFmpeg. The
capture includes rendering, encoding and client work, and is not a benchmark.

## Competition rooms (protocol 10)

All peers and the master use protocol 10. `TrackKey` parses act keys (`s2:0:0`)
and arena keys (`s3k:arena:0` through `s3k:arena:4`). In rooms, arenas are Competition-only;
S1 is Time Attack-only. S2 and S3K acts support both modes.

A Competition room whose tracks include an arena shows a **Laps** row (1 to 9, default 5).
The total travels in every `RoundConfig` (`laps`), reaches the hosted arena as
`ArenaOptions(MATCH_RACE, laps)` and is part of the hashed attempt start descriptor
(input recording format 4). The host rejects arena finishes whose lap list does not have
the room's length, scales the arena profile's swap budget with `maxSwapSourcesFor(laps)`,
and the verifier replays the arena at the recorded lap total, failing a recording whose
total differs from the room's. The lobby's next-track line and badges name the lap count.

Competition schedules GO after a 10-second load countdown. Each participant has
one attempt; starts later than GO plus two seconds are DNS. Leaving, forfeiting,
game over and time over are DNF. Finish frames determine placement and equal
frames tie. Arena laps must partition the total; split frames strictly increase.
The first accepted finish broadcasts `RaceCutoff`; both winner frames plus the
configured cutoff and the hub wall-clock cutoff apply. Finish messages retain
the two-second transit grace. The hard window adds 30 seconds to the track limit.
Rejected or expired verified Competition claims become DNF.
DNF rows precede DNS rows after all finishers. `BEST_LAP` pages accompany totals.

Unverified rooms publish rows labelled UNVERIFIED. The host's single Time Attack
publication switch defaults on; Competition publication is always on. Trust and
verification admission remain separate from publication.

Swap-capable Competition rounds freeze `RaceLaunch.swapEnabled`. The room picks
the nearest eligible rival ahead by progress, otherwise behind, with lower-slot
ties. Only fresh validated streams supply targets; the host waits up to 250 ms for
the requester frame, including its first batch. The host serialises requests,
requires outcomes within 180 stream frames, enforces 64-frame cooldown and the
profile source cap, and retains decision/target/outcome logs for verifier jobs.
Arena numeric profiles are conservative placeholders pending the A3 ROM export;
they are not arena certification.

Host integrations using the legacy `RoomHostConfig` constructors call
`RoomHost.configureTrackIdentity(kind, mode)` before the first round (and before
advertising or accepting joins) to initialise an arena or Competition room.
Playback integrations call `RemoteGhostRegistry.configureGeometry(width, height)`
from the local run's geometry; use zero for each non-wrapping axis.

Partner eligibility reserves the recording format's 64-event budget for each
recipient's remaining pickup requests, so repeated incoming swaps cannot exhaust
an honest player's recording before its own pickups.

## Translations

Time Attack reads player-visible menus, HUD labels, records, settings, help and
room UI from `racing/time-attack/src/main/resources/i18n/` (`source/time-attack.arb`
in English and `locales/<tag>.arb` for all 19 OpenGGF languages), following the
player's Settings language live. Validate or inspect the catalog with:

```bash
python3 tools/i18n/catalogs.py --root racing/time-attack/src/main/resources/i18n check --runtime
python3 tools/i18n/catalogs.py --root racing/time-attack/src/main/resources/i18n warn-gaps
```

See the [translation guide](../docs/guide/contributing/translations.md#translate-a-mod)
for the catalog format and stamping workflow.
