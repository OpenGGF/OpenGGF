# Make a game or menu that fills the screen

A **scene** is a screen you draw and control. The engine gives you a canvas,
buttons and 60 updates a second. You decide what a button does and what to
draw next. You can use the player's ROM for pictures and sound.

## Play a scene first

From the [creator kit](../getting-started.md) folder, run Hello Scene with
your own locked-on Sonic 3 & Knuckles ROM. On macOS or Linux, use

```sh
python3 tools/build_project.py examples/hello-scene
sh ./ggfmod run examples/hello-scene/target/classes
```

On Windows, use PowerShell.

```powershell
py -3 tools/build_project.py examples/hello-scene
.\ggfmod.ps1 run examples/hello-scene/target/classes
```

Choose **Sonic 3 & Knuckles** if the game list appears. Look for Sonic collecting rings against the
Angel Island background. Open `examples/hello-scene/src/main/java/hello/`.
`HelloSceneMod.java` tells the engine when to show the scene. `HelloScene.java`
handles input, moves Sonic and draws the result.

| What to try | Where to look |
| --- | --- |
| Put a scene in a game | [Register it](#1-register-a-startup-scene) and [handle input and updates](#2-the-scene-lifecycle) |
| Show a score or character | [Draw to the canvas](#3-drawing) and [borrow pictures from the player's ROM](#4-art-from-the-players-rom) |
| Play a sound or save a high score | [Audio and storage](#5-audio-and-storage) |
| Show dialogue or start a level | [Play a cutscene](#playing-a-stageplay-cutscene) or [visit an act](#visiting-a-real-act-from-a-scene) |
| Check a change | [Test a scene](#6-testing-a-scene) and [fix common problems](#7-troubleshooting) |

## Learn from a bigger project

- [hello-scene](../../../examples/hello-scene/README.md) is the place to start: two classes
  and a manifest, in which Sonic runs and jumps over Angel Island's background collecting
  rings. Copy it to begin your own scene.
- [Slay the Robotnik](../../../examples/slay-the-robotnik/README.md) is a complete
  deck-building roguelike on Sonic 3 & Knuckles, and shows how a whole game is organised
  around one scene.
- [Flappy Tails](../../../examples/flappy-tails/README.md) is built step by step by the
  [Flappy Tails tutorial](flappy-tails/README.md): a scene from an empty class to a polished
  game, with a checkpoint you can build at each stage.
- [Sitar Hero](../../../examples/sitar-hero/README.md) combines supplied Sonic 1,
  Sonic 2 and S3K content in a rhythm game, with timestamped physical input, bounded
  ROM-synthesized music, performers standing on real ROM stages and a README that
  walks through its source in reading order.

In an engine checkout, run `python3 examples/build_example.py <name> --run`
with Java 25, Maven and the required games set up. Both native and Java
packages can load installed scene mods. Use `com.openggf.mods.code` to
register the mod and `com.openggf.mods.scene` for the scene itself.

## 1. Register a startup scene

A **patch** mod registers a startup scene. While the mod is on, it has its own card on
the games shelf, and Start on that card opens the scene. The original game keeps its card.

```yaml
# src/main/resources/META-INF/openggf-mod.yaml
formatVersion: 1
id: hello-scene
name: Hello Scene
version: 0.1.0
authors:
  - Your Name
description: What the mod does, in a sentence or two.
engineApiRange: ">=0.8.0 <0.9.0"
type: patch
baseGame: s3k
entrypoint: hello.HelloSceneMod
dependencies: []
audioOverrides: {}
artOverrides: {}
```

```java
package hello;

import com.openggf.mods.code.GgfMod;
import com.openggf.mods.code.ModContext;

public final class HelloSceneMod implements GgfMod {
    @Override
    public void register(ModContext context) {
        context.registerStartupScene(HelloScene::new);
    }
}
```

A mod registers at most one startup scene (a second call fails registration). Several
enabled mods can register one for the same game: each card opens its own mod's scene.

Use `baseGame: any` for a game-independent ROM-backed startup scene or a mod that
plays in several stock games. It registers the same scene on each installed stock
game; `ggfmod run` chooses an available configured game. An `any` mod may also
register objects, object art, service bundles and game patches: each patch names
its own game (`s1`, `s2`, `s3k` or `scd`) and applies only when that game launches, so one
jar can carry a patch per game while sharing its code and its save folder. A startup
scene, title entry or at least one per-game patch gives the package a code role
that may publish those shared objects, art and services. A typed mutator catalogue
can stand alone, but needs a code role to add shared runtime content. Mixed code
and mutator packages keep both capabilities; patches alone need no scene.
An `any` patch can also register playable characters on their own.
Mod zones, ROM art intake, zone policies, decoded level patches,
stock override tables and insertion declarations
need a single base game and are rejected. It does not create a no-ROM standalone
game or imply that a missing ROM is available.

A startup scene can hand off to the running game's real levels and get the player
back. `ctx.startStockAct(zone, act)` fades out, closes the scene and starts that act
(the running game's zone registry indices, as a title screen's start zone uses) with
your patches active; it returns false for indices out of range. When your patch's
frame controller later reports `consumeTitleRequest()`, the host reopens this startup
scene instead of the stock title. `ctx.currentLaunch()` reports the running game and
team as a `SceneLaunch`; `ctx.relaunch(new SceneLaunch("s3k", "sonic", List.of("tails")))`
returns through the master title into another supplied game, or the same game with
the team a mode needs, for this session only, and reopens your scene there. Remember
why you left in `ctx.storage()`: a reopened scene starts fresh. Typing of the Hedgehog
uses all three to run one story across every supplied ROM.

## 2. The scene lifecycle

The smallest useful scene counts button presses (hello-scene's `HelloScene` does more with
the same four calls):

```java
public final class PressCounter implements ModScene {
    private int presses;

    @Override public void enter(SceneContext ctx) {
        ctx.audio().playMusic(0x01);                  // S3K: Angel Island Act 1
    }

    @Override public void update(SceneContext ctx) {
        if (ctx.buttonPressed(SceneButtons.A | SceneButtons.C)) {
            presses++;
            ctx.audio().playSfx(0x33);                // the ring sound
        }
        if (ctx.buttonPressed(SceneButtons.B)) {      // B goes back, as on the Genesis
            ctx.exitToGameTitle();                    // fade to the stock title screen
        }
    }

    @Override public void draw(SceneContext ctx, SceneCanvas canvas) {
        canvas.clear(0x102040);
        canvas.text("PRESSES " + presses, 16, 16, 0xFFFFFFFF);
    }

    @Override public void exit(SceneContext ctx) {
        ctx.storage().write("presses.txt", Integer.toString(presses));
    }
}
```

- `enter` runs once when the scene opens, `update` 60 times a second, `draw` once per
  presented frame (it may be skipped or repeated, so it must not change state), and `exit`
  when the scene closes for any reason: it asked to leave, the player held Escape (always
  back to the master title), or the engine shut down.
- Audio effects belong to the current visit, including its retained native act.
  Ended, replaced or exiting contexts cannot issue them. `SceneAudio` argument
  validation still runs. Title-exit commands require the current active scene.
  Finite `SceneMusic` preparation and start requests reject suspended or inactive
  visits with `IllegalStateException`; retained player controls cannot change playback.
  Resuming the same suspended visit restores those scene commands.
- Every call runs inside the **fault boundary**. An exception disables the mod and returns
  the player to the master title with a finding in the Mod Manager instead of crashing.
- **No mutable static state.** Keep gameplay state on the scene or its owned
  objects. Literal constants and verified immutable enums with primitive/String
  fields are accepted, as are javac assertion flags and enum-switch tables.
  Authored static collections, arbitrary initializers and mutable enum payloads
  are rejected. Sitar Hero's `Role` and `Roster` demonstrate immutable enums.

`SceneContext` also gives the screen size (`width()`, `height()`): 224 rows, and a width
the player's display aspect decides (320 for 4:3, 352, 400 for 16:9, 528 or 800) unless your
mod requires an aspect, so lay out from `width()`;
`ticks()` since the scene opened, and `mouse()` in game pixels (position, left and right button down/pressed/released edges,
`wheel()` notches, `over(x, y, w, h)`, and `lastInputWasMouse()` for showing hover highlights
only to mouse players).

Input comes as named buttons and keys, never raw numbers:

- `buttonDown(b)`, `buttonPressed(b)` and `buttonRepeated(b)` read player 1's pad (and the
  keyboard keys the player mapped to it) with `SceneButtons` (`UP`, `DOWN`, `LEFT`, `RIGHT`,
  `A`, `B`, `C`, `X`, `Y`, `Z` and `START`). Combine buttons with `|` to match any of them.
  `SceneButtons.ACTIONS` still matches A, B or C. Use `EXTRA_ACTIONS` for X, Y or Z and
  `ALL_ACTIONS` for any of the six. `buttonRepeated` fires on press and then every 4 ticks
  after the player has held the button for 24 ticks.
- `keyDown(k)` and `keyPressed(k)` read the keyboard with `SceneKeys` (`ENTER`, `ESCAPE`,
  `A`..`Z`, `DIGIT_0`..`DIGIT_9`, `F1`..`F12`, ...).
- `typedText()` is the text typed since the previous tick: characters after the player's
  keyboard layout is applied, plus text an input method (IME) has committed, so names and chat
  can be written in any script. Use it for text fields instead of turning key codes into
  letters, and read Enter, Escape and Backspace with `keyPressed`. Draw such text with
  `com.openggf.mods.ui.NameFont`; the scene font covers ASCII only.
- By Genesis convention **A or C (or Start) confirms and B goes back**; scenes follow it, so
  `input().menuAccept()` is A, C or Start and `input().menuBack()` is B. `input()` also has
  both players' raw state. X, Y and Z have no built-in menu or jump action.
- Name those buttons as the player presses them with `ctx.buttonLabel(button, controller)`
  (`ButtonPrompts.Button.A`, `B`, `C`, `X`, `Y`, `Z`, `START`): `false` gives player 1's bound key ("Space" for
  A by default, remaps followed), `true` the physical button on player 1's assigned pad in that
  pad's family. Genesis A is the west button ("X" on Xbox, "Square" on PlayStation, "West"
  otherwise) and B the south one ("A", "Cross", "South"), so a fixed "A" cap points an Xbox player
  at the button that goes back. Your scene decides which device to name, for example from the
  last press in `physicalInput()`; an empty result (unbound, no pad, or a headless or test context
  without live input) means name the Genesis button. The label never changes what a press does.
  If you also read Enter or Escape yourself, compare a binding with `ButtonPrompts.keyName(key)`
  so a key the player bound to the opposite button does one thing; Time Attack and Act Practice do.

For example, use `ctx.buttonPressed(SceneButtons.X)` to follow the player's binding,
left trigger or X on the touch pad. `ctx.keyPressed(SceneKeys.X)` asks for the X key
itself. For player two, use `ctx.input().player2().actionPressed(PlayerInputState.Action.X)`.
Both players can use `actionHeld` for a continuous action. The
[controls guide](../../guide/playing/controls.md#gamepads) lists the physical mappings.

Slay the Robotnik's `ui/Controls` turns all of this into the few verbs its screens use.

For anything the player spells (names, typed answers, typing games) read
`ctx.typedText()`: the tick's characters from the operating system's text input,
honouring the player's keyboard layout and Shift, without control characters. Key
codes are physical positions and cannot tell an AZERTY `A` from a QWERTY `Q`. While
the player types, call `ctx.captureKeyboardText()` every tick: host shortcuts bound to
printable or editing keys (display filters, recording chords) then read those keys as
up, and the claim lapses on its own one tick after you stop renewing it. Escape,
function keys, modifiers and gamepads stay with the host; your own `keyDown`,
`keyPressed` and `physicalInput()` still see the claimed keys.

To draw an on-screen keyboard or choose practice keys that match the player's own
keyboard, ask what each key types. `ctx.keyCharacter(SceneKeys.A)` is the Unicode code
point the A-position key types without Shift in the player's current operating-system
layout: `'a'` on QWERTY, `'q'` on AZERTY, `'ф'` on Russian. It is 0 for a key that types
no single character and whenever `ctx.keyboardLayoutAvailable()` is false: headless and
test contexts, hosts that cannot read the layout, and platforms that name no keys. Plan
for that case with a layout the player picks. Tell a non-Latin layout apart with
`Character.UnicodeScript.of(ctx.keyCharacter(SceneKeys.A))`. The host rereads the layout
at most every half second while you keep asking, and at once when the window regains
focus, so a layout switch shows up quickly; every call in one tick sees the same layout.
This is guidance only: keep scoring `typedText()`. Typing of the Hedgehog's
`core/KeyLayout` builds Tails' keyboard and its row drills this way.

For a scene with focused text fields, override `capturesTextInput()` to return
true while a field is active. The host establishes that scene's capture before
global shortcuts or keyboard mappings run, including on the first typed frame;
you do not need a separate `captureKeyboardText()` call for that declaration.
Playback shortcuts are held back too. Return false when the field closes so
ordinary shortcuts resume after the final input claim expires.

For five-button instruments or other device-specific controls, use
`ctx.physicalInput()`: an immutable snapshot of keys, standard GLFW gamepads and
ordered `PhysicalInputEvent` transitions. Press/release events include sequence and
monotonic observation timestamps, so a short tap between updates survives. The
bounded queue reports `droppedEvents()` instead of silently claiming complete
input. Keyboard repeat is excluded; gamepad baselines carry held state without
inventing presses, and disconnect releases held inputs. Raw pads remain available
when the Genesis gamepad mapper is disabled. Persist your own remaps in scene
storage, and reset held baselines after pause/retry.

These canonical values are `com.openggf.control.PhysicalInput`,
`PhysicalInputEvent` and `PhysicalGamepad`, shared by input capture and the scene
host.

Use `ctx.clipboard().writeText(text)` for an explicit Copy action during your
scene's update. It returns a `SceneClipboard.Write`; poll `result()` on later
updates for `PENDING`, `SUCCESS`, `UNAVAILABLE` or `DENIED`. This is write-only
access, bounded to 4096 UTF-16 units. Empty, NUL or malformed Unicode text is
denied. Headless contexts report unavailable.

A physical keyboard, gamepad or mouse press grants one copy for less than five
monotonic seconds. This allows an asynchronous invite lookup after the Copy
press. New presses replace the allowance; they do not accumulate copies.
Focus changes, suspension and close retire the allowance and pending work.
The engine checks foreground ownership again before writing. Keep copied
credentials out of notices, logs and storage.

Implement `ModScene.focusLost(SceneContext)` to hide revealed credentials and
cancel pending copy/reveal intent. The callback runs through the scene owner's
fault boundary even while ordinary updates pause. `focusLossGeneration()` is
the context's monotonically increasing loss counter. Focus handling discards
retained scene drawings, so a suspended scene cannot redisplay an old revealed
value without drawing again. If the last presented frame contains a scene or
scene overlay, focus loss or minimization replaces it with a neutral frame.
That withdrawal does not run scene updates, redraw creator content or capture
another gameplay frame. Normal rendering resumes when the window is active.

During the [return fade from a run](gameplay-runs.md), the scene receives
no callbacks until `resumed`. A focus loss still advances the counter and
withdraws the picture immediately. The host delivers `focusLost` once on
resumption, before the next update or draw. Only the completed act's
uncovered HUD can reappear during the fade. Mark menus that reveal private
information with `RunHandle.setLevelCovered(true)`.

Gamepad timestamps describe polling observation, not hardware delivery. The live
window polls during its frame wait, but rendering/OS scheduling can still delay
observations. Choose one menu convention: ordinary raw pad A/B must not also be
interpreted through their mapped Genesis aliases in the same update.

## Continuous ROM music

For exploration or other scenes that need the song's native intro, loops and ending,
use `ctx.audio().playMusic("s1", 0x84)`. It starts Star Light directly from the supplied
Sonic 1 ROM, without synthesizing a finite performance first. The boolean result is
false on hosts without this capability or without that ROM; malformed IDs or ROM
loading errors can throw. Request a track once per music-context change, not every
update: the host deliberately allows an explicit repeat request to restart a song.

The host routes the song through the shared ROM driver and scopes borrowed donor
registrations to the scene. The ROM sequencer owns note timing and loop commands,
while base-game sound effects remain audible. `stopMusic()`, `fadeOutMusic()` and
a subsequent song request operate on that driver; final scene close restores its
borrowed registrations. Retained native-act visits keep the scene's tempo setting.
Finite `ctx.music()` playback has its own PCM clock and masks the driver while active;
stop that player before returning to ordinary driver music.

## Timing-sensitive ROM music

`ctx.music()` prepares finite ROM-synthesized playback with semantic note attacks:

```java
ScenePreparedMusic song = ctx.music().prepare("s1", 0x81, 3168);
SceneMusicPlayer player = ctx.music().start(song,
        List.of(new SceneMusicPart(0, 1, 0, false)), song.sampleRate() * 3);
long audibleSample = player.samplePosition();
long inputSample = player.samplePositionAt(event.timestampNanos());
```

Preparation is bounded to ten minutes at the native 60 Hz driver cadence. Full
and selected-part stereo PCM together have a 256 MiB budget; high output rates
can therefore limit the accepted duration. Note metadata is bounded to 200,000
completed events. Preparation reads only the requested supplied ROM, with no ambient
music/SFX restore side effects. `SceneNoteEvent` identifies FM/PSG/DAC attacks,
channel, pitch/sample id, source offset, onset and duration in samples. Ties and
rests do not become fabricated attacks; equal-pitch and duration-only retriggers
remain separate. Events provide timing evidence, rather than automatic playable
charts: curate musical parts, density, lanes, chords and difficulty in your mod.

Use `prepareAsync(game, id, frames)` for long performances. Keep its
`SceneMusicPreparation` handle and poll `state()` and `progressPercent()` in
`update`; call `prepared()` only when READY. FAILED exposes a bounded `error()`.
ROM loading stays on the scene thread; independent synthesis uses one host worker
with one queued job. A different request cancels the old job. Call `cancel()`
when leaving a loading screen; scene exit also cancels and stops the worker.
Do not spin or wait for completion in your scene.

After authoring the chart's channel sections, call
`preparePartAsync(song, parts)` and poll that second job. Its READY `prepared()`
publishes the selected mix without starting audio. A subsequent `start` with the
same sections reuses it, so rendering does not interrupt the count-in. Legacy
scene hosts can complete these defaults synchronously and render the part during
`start`; the production engine supplies background preparation.

One scene retains one prepared song and one selected arrangement. Repeating the
same request reuses it; preparing a different song retires the old preparation
and stops its player. Retired metadata remains readable, but call `prepare`
again before starting that song. Stopped players and retired preparations release
their old PCM, even when a mod keeps their handles.

The part masks select the channels to subtract when `setPartAudible(false)` is
called. A sorted `SceneMusicPart` list can change that selection by section; its
first onset must be zero. FM/PSG indices are zero-based; logical PSG3 includes its
noise output. DAC remains a separate flag. The host synthesizes full and masked
mixes separately to preserve chip interactions and backing progression.
`setWhammy(amount)` applies a 5 Hz vibrato, up to 24 samples deep at 1.0, to the
selected part only: the difference between the full and masked mixes. The backing
stays on its clock. It is a presentation effect, not an emulated guitar-controller
DSP contract. Scope it to roles that use it.

`player.cuePart(sourceSample, durationSamples, startRate, endRate, gain, pan)`
mixes a short fragment of the selected part into the same performance. Use a real
song sample coordinate, or `SceneMusicPlayer.PLAYHEAD` to continue the part at the
next render cursor. The host adds a short attack, exponential decay and zero tail,
with a linear pitch-rate glide. Duration is at most a quarter-second; rates are
0.5–2, gain is 0–1, and stereo balance is -1–1. All values must be finite. Balance
attenuates one side and preserves the ROM's stereo; it does not repan a mono copy.

```java
// Continue and bend the selected ROM part down; no creator-owned PCM or extra asset.
boolean accepted = player.cuePart(SceneMusicPlayer.PLAYHEAD,
        prepared.sampleRate() * 90 / 1000, 1.0, 0.90, 0.60, 0.0);
```

Six cue voices are available. A paused/stopped player, exhausted playhead, PLAYHEAD
before song start or full cue bus returns false; supporting hosts throw for malformed
arguments. Unsupported hosts return false without argument validation. Pause freezes accepted voices,
and stop releases them. Source exhaustion fades rather than wrapping; the finite
song tail also fades and discards remaining cues. Cues ignore whammy and never advance the song coordinate.
The current host smooths part-audibility changes over four milliseconds. The
fragment is the full-minus-masked presentation residual, like whammy, rather than
a separately exposed emulated channel. `sitarhero.audio.PerformanceAudio` owns
instrument presets, cooldowns, source selection and co-op mixing; none of those
rhythm-game decisions belong to the engine. Legacy hosts may decline cues while
still supporting the original part-muting contract.

`player.setPartEcho(delaySamples, feedback, send)` gives the selected part a
big-venue echo: a stereo feedback delay whose repeats alternate sides and grow
darker and quieter, while the backing stays dry. The delay is 1 sample to one
second, feedback 0–0.75 and send 0–1. Choose the delay from your song's tempo.
The host swells the send in over about a third of a second and releases it in
under a tenth, so neither edge clicks. Send 0 stops feeding the echo and lets
the repeats already ringing fade out. The echo hears the audible part: a whammied
note repeats with its bend, and a muted part feeds nothing. A new delay applies
once the echo is silent. Pause freezes the repeats, stop discards them, and the
song clock, cues and `finished()` are unaffected. A player implementation that
does not support the echo inherits a default that ignores the call, but an
older engine without the method throws `NoSuchMethodError`, so a mod that calls
it needs an engine that has it.

```java
// Star Power: dotted-eighth repeats at full send; release lets them ring out.
int delay = (int) Math.min(prepared.sampleRate(), chart.samplesPerBeat() * 3 / 4);
player.setPartEcho(delay, 0.5, starActive ? 1.0 : 0.0);
```

**One source is audible at a time.** While a `SceneMusicPlayer` exists (playing,
paused or waiting in its lead-in), its PCM replaces the base game's sound driver
output. Music and sound effects started with `ctx.audio()` keep running in the
driver but cannot be heard, and pausing the player pauses all scene audio. The
exception is your own declared clips: `playSfx(String)` mixes a clip over the
song at the player's SFX volume without moving its clock. Up to eight clips
play at once (`playSfx` returns `false` when all are busy or the player is
paused). Clips freeze with the player and end when it stops, finishes or the
scene closes. When
the player stops, the driver is audible again from wherever it has reached.
So stop or fade any `ctx.audio()` music before `start`; `stopMusic` stops sound
effects too, so a short cue still ringing is cut. Drop menu cues while a player
exists, and ask for menu music again after `stop`. Sitar Hero's
`HouseAudio` shows the pattern.

The clock follows consumed final PCM on a live device, with optional OpenAL Soft
backend latency correction; a no-device capture follows PCM actually rendered.
Negative positions cover the supplied lead-in. Pause/resume and host focus pauses
freeze the coordinate, and `underrunCount()` exposes interruptions. Stop the
player on retry/exit; the host also releases playback when the scene closes.
Speaker failure freezes the scoped player and increments its interruption count.
That player cannot resume: restore output and start a fresh player. An explicitly
device-free capture still uses its rendered PCM clock.
Persist user calibration for device/display/input delays. Queued PCM still
delays a newly requested mute or whammy, so calibration does not make feedback
instantaneous. Render ticks and diagnostic/trace rows must not judge rhythm input.

To lay out for one width, call `context.requireDisplayWidth(400)` in `register` (320, 352,
400, 528 or 800): the engine switches the session to that display aspect before the scene
opens and refits the window, and the player's own setting comes back at the master title.
Slay the Robotnik asks for 400.

## Direct peer messaging

`ctx.network()` is a scene-owned text transport for explicit user Host/Connect
actions. Obtaining it opens no socket. Keep the returned `ScenePeer` on your scene:

```java
// Choose on the user's Host/Connect action:
ScenePeer peer = hosting ? ctx.network().host(24807)
        : ctx.network().connect("192.168.1.20", 24807);
// In update:
if (peer.state() == ScenePeer.State.CONNECTED) {
    for (ScenePeer.Message message : peer.poll()) {
        // Validate your own protocol and update local state from message.text().
    }
}
// On the user's Ready action, once connected:
boolean queued = peer.send("READY 1");
// Show peer.state() and, for FAILED, peer.error(); close before hosting again.
```

The host listens on all local interfaces for one peer; after that acceptance the
listener closes. A scene may have only one listening, connecting or connected
endpoint. Ports must be 1..65535. Connect accepts IPv4/IPv6 literals without
brackets or scope ids, and `localhost`; DNS names are unsupported. Invalid
arguments throw `IllegalArgumentException`; an active endpoint or closed scene
throws `IllegalStateException`. Bind and connection failures are asynchronous:
check `state()` (`LISTENING`, `CONNECTING`, `CONNECTED`, `CLOSED`, `FAILED`) and
`error()` (a bounded reason for `FAILED`, otherwise null). `LISTENING` includes
the asynchronous bind phase, so a connection attempted immediately on another
thread may need a user retry.

`send` returns true when queued, without guaranteeing delivery. Null, malformed
UTF-16, more than 4096 Java characters, disconnected peers and full queues return
false. Empty text is valid. Incoming and outgoing messages share 256 pending
slots, including a write in progress; incoming overflow fails the connection
explicitly. `poll` drains an immutable list in receive order. Each
`Message(text, receivedNanos)` uses the local monotonic observation clock shared
with physical input. It includes network/scheduling delay, is not the remote
clock and does not synchronize song clocks or gameplay automatically.

All I/O belongs to one lazy engine worker per scene; tick calls never wait for
sockets, DNS or worker termination. Listening times out after 60 seconds,
connecting after five, and an incomplete read or stalled write after five.
Established idle peers may remain connected. `close` cancels every phase,
discards pending messages and is idempotent; failed handles retain their error.
A clean remote EOF becomes `CLOSED` while retaining complete received messages
until polled or explicitly closed. Scene exit requests, replacement, shutdown
and callback faults close the transport permanently, including accept/connect
waits; stale contexts cannot reopen it.

The wire format is a four-byte big-endian UTF-8 byte length followed by strict
UTF-8 text, with a 16384-byte frame ceiling and the 4096-character limit checked
after decoding. Truncated/invalid frames fail the connection. This is plaintext,
unauthenticated direct TCP; it supplies no discovery, relay, NAT traversal or
automatic reconnect. Validate version, session and every application field.
Send gameplay/control text only: never encode ROM or content assets into
messages. Creators receive no sockets, threads or filesystem handles through
this facade. Existing fixtures may leave `SceneContext.network()` unsupported.

### Personal multiplayer chat preferences

`SceneContext.censorMultiplayerProfanity()` and `multiplayerChatDisabled()` expose
the player's read-only global chat preferences, defaulting to `true` and `false`.
Read them when updating player-chat presentation; they take effect after saving
Engine Settings. Keep gameplay/control messages separate from human chat: these
preferences do not filter or suppress the generic `ScenePeer` transport.

The shared racing `ClientRaceSession` accepts preference snapshots and owns its
bounded, cached player-message history. Room hosts enforce Full Chat, Quick Chat
or Off independently of those personal display choices. Full Chat includes Quick
Chat; quick requests transmit semantic phrase IDs and hosts attach the current
track context. Racing protocol 8 supports these features along with broker-bound listed joins, explicit listener
admission, complete `DirectRoomRegistration` ownership, owner-acknowledged route
retirement and host-frozen round launches. Start a listed listener with
`JdkRaceHostServer.startTlsBrokerPending`, then await
`DirectRoomRegistration.register` before sharing its room ID. Close the
registration when leaving, together with the caller-owned listener and master
socket. A listed host joining its own room uses
`DirectRoomRegistration.joinOwner` with its prepared broker grant; the handle
connects through the local listener even when the published address is remote.
When a hosted level loads, submit its `TrackValidationProfile` with
`JdkRaceHostServer.applyTrackValidationProfile`. The host coalesces updates on
a reserved room control slot, so a full data mailbox cannot discard the bounds.
Rebuild client mods with the matching SDK. Older peers reject the protocol
version during admission.

## 3. Drawing

`SceneCanvas` draws in order, later on top, in game pixels:

- `clear(rgb)`, `fill(x, y, w, h, argb)` (alpha blends), `clip(...)`/`unclip()`;
- `draw(image, x, y)` and `drawRegion(...)` for `SceneImage`s;
- `draw(sprite, x, y, style)` for `SceneSprite`s, which carry an origin like a hardware
  sprite (scaling and mirroring happen around it);
- `text(...)`/`textWidth(...)` with the engine's menu font.

`SceneDraw` styles a draw: `SceneDraw.plain().withScale(2).withFlipX(true)`,
`withTint(argb)` multiplies (its alpha fades), `withFlash(argb)` mixes towards a solid
colour (hit flashes, silhouettes), `withAlpha(a)`.

Images come from `ctx.art()`:

```java
SceneImage logo = ctx.art().png(pngBytes);                  // a PNG from your mod's files
SceneImage dot = new SceneImage(2, 2, new int[] {            // pixels made in code
        0xFFFFFFFF, 0xFFFF0000, 0xFFFF0000, 0xFFFFFFFF});
```

The engine uploads an image to the GPU the first time it is drawn and deletes that copy once
the image has gone about two seconds without being drawn (or when the scene closes), so build
images once and reuse them; an image built every frame is uploaded every frame.

Mod files can only be read during `register`, so read them there
(`context.modAssets().readBounded(path, limit)`) and pass the bytes to the scene.
Slay the Robotnik keeps its font, icons and card pictures as editable text this way.

## 4. Art from the player's ROM

`ctx.art().rom()` is a `SceneRomArt` for the running game (null only when the engine could
not prepare ROM art, which it logs). Call it only from the scene's own calls, never from
another thread.
It decodes ROM sprites on the CPU into RGBA images, so every sprite keeps its own colours
and there are no palette-line conflicts.

```java
SceneRomArt rom = ctx.art().rom();
int[] palette = new int[64];                                   // four lines of 16 colours
System.arraycopy(rom.palette(0x0A8A3C, 16), 0, palette, 0, 16); // Pal_SonicTails -> line 0
System.arraycopy(rom.palette(0x0A8B7C, 48), 0, palette, 16, 48); // Pal_AIZ -> lines 1-3

SceneSpriteSet rhinobot = rom.sprites(RomSpriteRequest.streamed(
        0x36732A, 0xAA0,               // ArtUnc_AIZRhinobot (uncompressed, size in bytes)
        0x3615A8, 0x36156E,            // Map_Rhinobot, DPLC_Rhinobot
        RomSpriteRequest.DplcLayout.OBJECT, 1), palette);   // art_tile palette line 1
canvas.draw(rhinobot.frame(0), 200, 120, SceneDraw.plain());
```

- `RomSpriteRequest.of(art, compression, mappings, paletteLine)` covers Nemesis, Kosinski
  and Kosinski Moduled art; `streamed(...)` covers uncompressed art with a DPLC, in the
  object (`Perform_DPLC`) or player layout. `withTileOffset(n)` corrects sprites whose
  `art_tile` starts part-way into their art.
- Find addresses by label in the disassembly's listing (`ArtKosM_…`, `ArtNem_…`,
  `ArtUnc_…`, `Map_…`, `DPLC_…`, `Pal_…`) and the palette line from the object's
  `make_art_tile`. Slay the Robotnik's `art/RomSprites.java` lists dozens with their labels.
- `rom.tiles(address, compression, firstTile, widthTiles, heightTiles, columnMajor, palette)`
  decodes raw 8x8 tiles that have no mappings (reel faces, HUD digits, menu art) into one
  image; Slay the Robotnik's `Art.slotFace` reads the Slot Machine's faces this way.
- `rom.character("sonic")` returns a playable character's frames with the ROM's animation
  scripts (`animationFrames(id)`, `animationDelay(id)`); `characterAccessory("tails")` is
  Tails' tails.
- Bigger enemies are built from several frames at the offsets the original object uses
  for its children. Slay the Robotnik's `scene/EnemyVisuals.java` does this for every
  boss it shows, citing the disassembly tables.

For a moving exploration view, retain `rom.levelBackground(zone, act)` and call
`background.draw(canvas, cameraX, cameraY, ticks)` before your foreground. This creates an
independent instance of the engine's stock scanline scroll handler, including ROM ripple
tables and native vertical scrolling. Pass stock camera pixels without additional speed
multipliers. It draws the complete 224-line canvas at native scale, wraps inside populated
art, and shares the native Death Egg 1 widescreen wall extension. A repeated draw with the
same inputs does not advance scroll state. Create a separate view for each independently
moving scene; no background reads or changes the running level's camera, events or shake.

Supported profiles are Sonic 1 Spring Yard and Star Light (all acts), Sonic 2 Emerald Hill,
Chemical Plant and Mystic Cave (all acts), and S3K Angel Island, Hydrocity, Launch Base and
Death Egg act 1. Unsupported acts return `null`; `SceneBackdrop` remains available for
static postcard/window compositions. These are detached initial-art presentations, not
live level simulations: gameplay-triggered art/palette changes and background tile
animation remain outside this view. S3K Hydrocity uses its existing below-waterline art
profile. AIZ uses its main-level art and its native `$1300` horizontal origin.

For Sonic 3 & Knuckles, `rom.zoneBackdrop(zone, act)` returns a zone's background as a
`SceneBackdrop`: one picture cut into horizontal bands with the stock parallax speeds, drawn
with `canvas.drawBackdrop(backdrop, top, scrollX, ticks)` (or into a window with the
`x, y, width, height` overload), and `rom.levelOverview(zone, act, maxHeight)` returns a
zoomed-out picture of the act's whole level. To put characters in the level itself,
`rom.levelStages(zone, act, width, headroom, maxRise)` lists runs of the act's floor with room
above them, read from its collision, each with the floor row of every column, and
`rom.levelForeground(zone, act, x, y, width, height)` renders that part of the level at full
size with transparent sky, to draw over the backdrop. All of these are built from the level
data without starting a level. Ask `rom.hasZonePictures(zone, act)` first: today it is true for
five acts (zone ids 0 Angel Island, 1 Hydrocity, 6 Launch Base, 10 Sky Sanctuary; act 0 is act
1), each shown in one state chosen for presentation:

| Zone, act | Pictured as |
|---|---|
| 0, 0 (Angel Island 1) | the main level after the intro (never the intro beach) |
| 0, 1 (Angel Island 2) | the burnt jungle a fresh act 2 load shows |
| 1, 0 (Hydrocity 1) | from below the waterline |
| 6, 0 (Launch Base 1) | as it loads |
| 10, 0 (Sky Sanctuary 1) | backdrop: the cloud sea; overview and foreground as it loads |

Sonic 1 provides detached static pictures for Green Hill act 1 (`0, 0`), and
Sonic 2 for Chemical Plant act 1 (`1, 0`). Those pictures use
ROM art, palettes, layouts and collision without publishing graphics or changing
the running level; they do not run level animation/events/parallax. Unsupported
requests return null or no stages, so query support before composing a scene.

`ctx.art().availableGames()` lists available stock sources. Ask for art by
game ID with `ctx.art().rom(gameId)`. A master-title entry can open `s1`,
`s2`, `s3k` and `scd` from the supplied games even though its active-game
`rom()` is null. Additional readers close with the scene. The active
session's borrowed ROM remains open. Missing games return null.

### Level kits: build terrain of your own

`rom.levelKit(zone, act)` returns a `SceneLevelKit`: an act's building blocks rather than a
picture. The foreground layout is a grid of **layout blocks** (128 pixels square, 256 in Sonic 1);
`block(column, row)` names the block in a cell, `blockImage(id)` draws one block on its own with
transparent sky (cached), and `blockSolidity(id)` returns its collision as one byte per pixel
(`EMPTY`, `TOP_SOLID` or `SOLID`, read from the primary path as a floor sensor sees it).
`playableArea()`, `backdrop()` and `palette()` complete the set. Blocks that sit side by side in
the stock layout join seamlessly, so a scene can remix an act into new terrain that still looks
like the zone, and walk or fly over it using the masks. Kits exist for every act of the Sonic 1
and Sonic 2 zone registries the engine can decode on its own (not Sonic 2's Hill Top or Wing
Fortress), and for Sonic 3 & Knuckles zones 0-12 and Hidden Palace (`22`, act 1); ask
`rom.hasLevelKit(zone, act)` first. Building one takes up to a few hundred milliseconds; the
few most recent are cached.

### Images you render yourself

`SceneImage.streaming(width, height)` makes an image whose pixels you replace every frame with
`update(int[])` from `update` (never `draw`): software 3D, warp tunnels, a turning planet. The
renderer refreshes the same GPU texture after each change instead of uploading a new image, so
keep one streaming image per effect and reuse it.

`rom.titleCard(zone, act)` returns an act's stock title card as four sprites (the red banner,
the zone's name, "ZONE" and the act number) whose origins are the ROM's object positions; its
javadoc lists where each slides from and to, at what speed, and when each leaves, so a scene
can play the card. `rom.hasTitleCard(zone, act)` says which acts have one (Sonic 3 & Knuckles
zones 0-12, 22 and 23 today). Slay the Robotnik stages its fights, Starposts and capsules on the level
(`scene/LevelStages`, standing each character on the floor under it) and draws its act maps
over the overview (`scene/MapView`).

`ggfmod sprites` draws every frame of a sprite into one numbered PNG, with each frame's origin
marked. Run these from the unpacked kit. Replace `/path/to/s3k.gen` with your
own combined image path.

```bash
sh ./ggfmod sprites /path/to/s3k.gen s3k rhinobot.png art=0x36732A comp=UNCOMPRESSED size=0xAA0 map=0x3615A8 \
  dplc=0x36156E layout=OBJECT line=1 pal=0x0A8A3C:16:0 pal=0x0A8B7C:48:1
sh ./ggfmod sprites /path/to/s3k.gen s3k knuckles.png char=knuckles   # a playable character, plus its animation scripts
```

## 5. Audio and storage

For short sounds you synthesise in code, call
`ctx.audio().playGeneratedSfx(sampleRate, mono)` on the engine thread.
Pass a non-empty `short[]` of signed mono samples at 8,000–48,000 Hz,
up to half a second per cue. The scene copies the samples and mixes them
over the current music at the configured sound-effect volume.
A missing audio service, inactive scene or full
voice pool can return false. Suspension, gameplay handoffs and closing
the scene retire its cues. For recorded sounds use the scene owner's
audio manifest and `playSfx(localName)`.

`ctx.audio()` plays the base game's music and sound effects by driver ID (`playMusic`,
`playSfx`, `fadeOutMusic`, `stopMusic`). "Base game" means the running game: in a
`baseGame: any` scene, the ROM the player launched with, even when your art or
`ctx.music()` songs come from another installed ROM. Pick IDs per game
(`ctx.art().rom().gameId()`). Stock fades take the game's own time (S1 and S2
about two seconds, S3K about four). Sonic 1's fade also stops any sound effect still
playing, so let a cue finish before you fade (Sitar Hero waits 48 ticks after its start
cue). Fade or stop your music when the scene leaves, so
none of it plays on into the next screen. See the note above on `ctx.music()`
replacing this output while a song player exists.

`ctx.audio().playMusic(game, id)` plays a song from any supplied ROM as the current
music, so an S3K scene can play Sonic 1's Green Hill and still hear its own rings and
springs over it:

```java
// Green Hill when Sonic 1 is installed, otherwise the base game's own Angel Island.
if (!ctx.audio().playMusic("s1", 0x81)) {
    ctx.audio().playMusic("s3k", 0x01);
}
ctx.audio().playSfx(0x33);   // the S3K ring, heard over Green Hill
ctx.audio().fadeOutMusic();  // fades whichever song is playing
```

`ctx.audio().setMusicTempoPercent(65)` gives a quieter game's ROM soundtrack a
slower pace. The range is 25–100, with 100 restoring the original pace. It holds
music note-duration ticks while the normal sound-driver walk, envelopes, modulation,
DAC sample clock and fades continue; SFX and gameplay stay on their own clocks.
The percentage follows song changes, cross-game donor music and native acts entered
by the retained scene, including the level-entry audio-source rebuild. The host
restores normal pacing when the scene finally closes. Creator WAV/OGG playback and
finite `ctx.music()` preparations keep their original timing. Unsupported hosts
validate the range but may retain the silent default.

Game ids are `"s1"`, `"s2"` and `"s3k"`, and music ids are that game's own driver IDs.
The running game's songs take their normal route. Another game's song plays through the
same sound driver by its own game's rules. This is the cross-game donor route that plays
S3K Super music in Sonic 2, so the song loops at its own loop point for as long as the
scene runs and needs no second sound chip. It is simply the current music: `playMusic`,
`stopMusic` and `fadeOutMusic` replace, stop or fade it. A stock jingle such as the S3K
1-up interrupts it and then hands it back, as for a stock song. The call returns false,
changing nothing, when that game's ROM was not supplied or has no such song, so the
fallback above needs no ROM check. An unknown game id throws.

The driver route has limits. Starting or changing a song stops any sound effect still
playing, as every stock song change does. Fades take the base game's own time. While an effect plays it takes over a music channel, as on
the console. Leaving the scene stops another game's song that is still playing and hands
the donor route back to cross-game donation; the base game's own music is left as it was.
A `ctx.music()` song player still replaces all of this output while it exists.

A scene opened from the title menu has no running game, so give a game id for effects
too: `ctx.audio().playSfx("s2", 0xB5)` plays Sonic 2's ring by that game's rules, and
returns false when its ROM was not supplied.

`ctx.audio().setMusicVolumePercent(60)` turns this scene's songs down, from 0 to 100
percent of the player's own music volume. The player's setting never changes, and the
scene's level ends with the scene.

**Bring your own song.** `ctx.audio().playMusic(files)` plays a song your scene made or
loaded while it runs. It uses the same driver and chips as a ROM's songs and follows the
same rules as `playMusic(game, id)`. `files` maps names to bytes, holding what an
[SMPS package](../formats/smps-package.md) folder would: `manifest.json`, `track.bin` and
every voice, envelope and sample the manifest lists. Stock references and retail patch
banks are refused, because the song has to be complete without a ROM. An invalid package
throws `IllegalArgumentException` with the reason. Reading a full bank takes some
milliseconds, so start songs where a short pause won't show.
[Will It Run?](../../../examples/will-it-run/README.md) arranges Doom's songs this way.

**Move a sound while it plays.** `playSample` takes up to ten seconds of mono samples, a
volume and a stereo position, and returns a `SceneVoice`:

```java
// A lift hums on the left, then passes the player.
SceneVoice hum = ctx.audio().playSample(11025, samples, 0.8f, -1f).orElse(null);
// Later updates:
if (hum != null && hum.playing()) hum.set(0.6f, 0.5f);
```

Changes glide over one sixtieth of a second, so they don't click. A scene can have 32
of these sounding at once; the call returns empty when all are busy or there is no
audio. They play at the player's sound-effect volume and end with the scene.

`ctx.storage()` keeps small files for your mod under the save root
(`saves/mods/<mod-id>/`): `read`, `write`, `delete`, `list` for text up to 1 MiB, and
`readBytes`/`writeBytes` for binary data up to 4 MiB. Slay the Robotnik saves the
run in progress, the player's records and the compendium there.

Patch scenes may also declare bounded WAV/Ogg one-shots in
[`audio/audio-manifest.yaml`](../formats/audio-manifest.md) and call
`ctx.audio().playSfx("local-id")`. The host supplies the scene's owner namespace;
cross-owner keys and invalid path segments are rejected. The boolean result reports
whether playback was admitted; missing assets, unavailable headless audio and rewind
suppression return false. Launch preparation validates and decodes the clips through
the same owner-atomic asset pipeline as standalone audio. No numeric mod IDs or runtime
file/network access are needed. These clips accompany the existing driver effects;
they do not replace base-game SFX IDs. Queue/cooldown policy belongs to the scene.

### Add a page to Settings

You can offer controls and preferences before the player starts your mod.
Add `META-INF/openggf-settings.json` to the packaged resources. The hub shows
**Settings → Mods** when at least one enabled mod with a valid page has
registered successfully. It uses the mod's display name and own save folder.
Opening the page never calls your code. An invalid resource leaves the mod
playable and reports `MOD_SETTINGS_INVALID` in its findings.

For simple switches, sliders and choices, you can use the
[YAML format](../settings.md) instead. Use one format per mod.
Shipping both files disables the page with `MOD_SETTINGS_CONFLICT`.

For example, this page controls the colour, brightness and input for a lamp.

```json
{
  "formatVersion": 1,
  "files": [{
    "name": "settings.txt",
    "groups": [{
      "label": "Lamp",
      "rows": [
        {"type": "toggle", "key": "lit", "label": "Light up", "default": true},
        {"type": "slider", "key": "brightness", "label": "Brightness", "default": 80,
         "min": 0, "max": 100, "step": 5, "unit": "%"},
        {"type": "choice", "key": "colour", "label": "Colour", "default": "gold",
         "options": ["gold", "green"]},
        {"type": "binding", "key": "flashKey", "label": "Flash", "default": "K,-1,32,1",
         "padKey": "flashPad", "padDefault": "B,0,0,1"}
      ]
    }]
  }]
}
```

Read `ctx.storage().read("settings.txt")` on entry. Use your defaults if
there is no file or a key is absent. Saving a group writes the whole file
as UTF-8 text. With the example above, changing the colour to green gives

```text
formatVersion=1
lit=true
brightness=80
colour=green
flashKey=K,-1,32,1
flashPad=B,0,0,1
```

- A file can be `settings.txt` or `settings-<id>.txt`. Use 1–48 lower-case
  letters, digits, underscores or hyphens for the ID. An optional `header`
  such as `"lamp=1"` replaces the first line. Keep that version check in
  your own reader. The hub preserves unknown keys and refuses to overwrite
  a different version, invalid value or file changed since editing began.
- Use a distinct key for each value, including the header and each pad
  alternative. Keys and choice tokens take 1–64 ASCII letters, digits,
  dots, underscores or hyphens. Each choice has up to 32 distinct tokens.
  Sliders use integer bounds and a positive step. Optional `unit` text
  follows the number. Every row can have a `help` string.
- Use literal captions or a message ID starting with `@` in `label`,
  `help` and `unit`. Choice tokens use `settings.choice.<key>.<token>`
  in your [translation catalog](../../guide/contributing/translations.md#translate-a-mod)
  when present. Only the token goes into the save.
- Each binding has a keyboard key and a pad alternative. Use
  `com.openggf.control.PhysicalBinding.decode` for both. The four fields
  are kind (`K` key, `B` button, `A` axis), device (−1 for the keyboard,
  0–15 for pads), code (−1 to clear) and direction (1 or −1 for opposite
  stick directions). Triggers use 1. The example binds Space and pad 1's
  south button. Listen through `ctx.physicalInput()` to honour both.
- The resource is limited to 128 KiB, eight files, 16 groups per file,
  64 rows per group and 127 keys per file in addition to the header.
  A save can contain up to 65,536 characters, 128 lines including the
  header and 512 characters per line. Keep progress in separate files.

[Sitar Hero's page](../../../examples/sitar-hero/src/main/resources/META-INF/openggf-settings.json)
shows how to group two players' bindings and keep a mod's existing save format.
Its tap calibration runs in the scene because it needs the song and its timing.

## 6. Testing a scene

Scenes can run in tests without a graphics window. Start with the
[Hello Scene test](../../../examples/hello-scene/src/test/java/hello/HelloSceneIntegrationTest.java)
and [run it from the kit](../testing.md#portable-integration-test). It sends
input to the scene and checks the drawing commands. `TestModSceneHost` in
the engine checkout shows how the host handles errors.

1. Build and validate the package. Test the rules independently of the art.
2. Open the scene, play a few ticks, then check the draw calls and any faults.
   Play the same sequence in the game to check the pictures and sound.
3. For a long game, implement `DebuggableScene`. Its `debugJump(String command)`
   method lets you jump to a particular screen. Return `false` for unknown
   commands. See `SlayScene.debugJump` for an example.

Two engine test-tree tools work with any example mod under `examples/` that registers a
startup scene. `ExampleModHarness` builds the mod from source, packages and validates it,
registers it and opens its scene, for your own tests. `ExampleModCapture` boots the base
game headless with GL and plays a script of inputs (`tick:key`, `+ticks:click=x,y`,
`wheel=n`, `jump=<debug command>`...). It saves PNG frames, and can also record the scene's
music and sound effects to a WAV and encode an MP4 with ffmpeg:

```bash
java --enable-native-access=ALL-UNNAMED -cp target/test-classes:target/classes:$(cat target/test-classpath.txt) \
  com.openggf.mods.code.ExampleModCapture --rom s3k.gen --mod examples/slay-the-robotnik \
  --out target/scene-capture --jump "sonic:42:fight:hcz:big_shaker" --script "150:enter +30:enter" \
  --every 30 --video target/scene-capture/fight.mp4 --audio target/scene-capture/fight.wav
```

The class's Javadoc lists every option and script step. To get the classpath file, run
`mvn dependency:build-classpath -Dmdep.outputFile=target/test-classpath.txt -Dmdep.includeScope=test`.

## 7. Troubleshooting

| What you see | Why, and what to do |
|---|---|
| The stock title screen opens instead of your scene | You started the original game's card instead of the mod's; the mod is not enabled (or not trusted) in the Mod Manager, so it has no card; or test mode is on (`debug.testMode.enabled`), which skips startup scenes. |
| `ggfmod package` fails with `STATIC_STATE_UNSUPPORTED` | A mod class has mutable static state, an unsupported enum payload, a static collection or array, or arbitrary initialization. Move the state onto your scene or an object it owns; use `static final` numbers and strings for kinds. |
| The mod is disabled and the Mod Manager shows a finding | One of your scene calls threw an exception. The finding and the engine log say which. |
| Reading a mod file from the scene fails | Mod files can only be read during `register`. Read them there and pass the bytes to the scene. |
| A ROM sprite has the wrong colours or is scrambled | The palette line, palette address, compression or DPLC layout does not match the object. Check the request with `ggfmod sprites`, which draws every frame with your settings. |
| Animations stand still in captures, or run fast | State changes in `draw`. The engine may skip or repeat `draw`; advance timers in `update` only. |
| `zoneBackdrop`, `levelStages` or `titleCard` return null | The game has no such picture for that act yet. Ask `hasZonePictures` and `hasTitleCard` first and draw something of your own otherwise. |

## Playing a Stageplay cutscene

A scene can hand the screen to a [Stageplay](../../guide/creating/stageplay.md) scene and take it back. Compile the
screenplay (`StageplayTool compile --script stageplay/intro.screenplay.json --out
stageplay/intro.stageplay`), ship the `.stageplay` with the decor, portraits and voices it
names (paths relative to its folder), and load it while registering:

```java
StageplayCutscene intro = StageplayCutscene.load(context, "stageplay/intro.stageplay");
context.registerStartupScene(() -> new StoryScene(intro));
```

From any scene callback, `ctx.playStageplay(intro, true)` starts it after the callback returns.
The scene gets no `update` or `draw` while it plays; afterwards the same scene and context
receive `stageplayEnded(ctx, result)` once. `result.outcome()` is `COMPLETED`, `SKIPPED` (player
1 pressed Start, allowed when `skippable`) or `FAILED` (the player has not supplied a ROM the
cutscene's set, cast or music needs; read `result.failure()`), so always continue the story from it. Input is reset at both ends and
the driver music that was playing is restored; restart `ctx.music()` players there. Another
mod's cutscene is rejected, as is a cutscene while a `launchBehind` run still plays behind the
scene, and actors are detached performers: bind the native player in a
level with `StageplayPlayback` instead.

### Updating a Java dialogue skin pattern

If `javac` reports `incorrect number of nested patterns` when you rebuild a
mod, check for a nine-component `StageplayDocument.DialogueSkin` pattern.
The tenth component is now `font`. Previously compiled patterns still run,
and the nine-argument constructor still selects the scene font. Your
screenplays and compiled scenes need no edits.

To support both versions, use a type pattern and accessors. This case in a
`switch` over an `Object` reads the pointer flag and ID.

```java
case DialogueSkin skin -> skin.pointer() ? skin.id() : "";
```

If you keep a record pattern in a `case` or `instanceof`, add `, _` after
the pointer in the pattern to ignore the font, or `, var font` to read it.
When copying a skin with the new kit, pass `skin.font()` as the last
constructor argument to keep its lettering.

## Visiting a real act from a scene

Register a mod zone normally, then call `ctx.startAct` from `enter`, `update` or a
fault-bounded debug callback. Acts are zero-based and the `ZoneKey.Mod` must belong
to the scene's owner. Launching retains the scene instance, its context, storage and
ROM library. The scene stops ticking during the act and fades; its images are
uploaded again when it resumes. Gameplay owns native movement, collision, objects,
HUD and rewind. The launch state map is creator bookkeeping, not engine physics.

```java
ctx.startAct(new ActLaunch(new ZoneKey.Mod(ctx.ownerModId(), "valley"), 0,
    CharacterKey.SONIC, List.of(), OptionalInt.of(190), OptionalInt.of(173),
    5, Map.of("visit", "town")));
```

Optional positions are **player centre coordinates**, applied after the native
start-position provider and before normal camera/team/object initialization. Empty
coordinates preserve that axis's native start; supplied centres accept signed or
unsigned 16-bit word representations (−32768 through 65535). Rings are native health (0–999),
separate from any saved mod wallet. The engine retains the selected team only for
the visit and restores the previous configuration on return or title exit.

A level object imports `com.openggf.game.ActExit` and calls its injected services
to hand back:

```java
services().requestActExit(ActExit.LEFT, Map.of("door", "inn"));
```

The first request wins; its immutable payload participates in rewind until the
engine consumes it at a frame boundary. Requests outside a scene-launched act do
nothing. Exit fades freeze gameplay. The engine re-prepares base ROM audio and
calls `resume` once on the same suspended scene/context, inside its fault boundary:

```java
@Override public void resume(SceneContext ctx, ActResult result) {
    // Open the requested menu; when it closes, startAct can visit the same door again.
    ctx.audio().playMusic(0x81);
}
```

Spawn values accept signed or unsigned 16-bit centre words, including values
returned by native sprite getters.

`ActResult` carries destination, reason, remaining health rings, executed level
frames and the exit state map. `com.openggf.game.ActExit` values are `COMPLETED`, `LEFT`, `FAINTED`,
`TIME_UP`, `ABORTED`. Objects/controllers decide when these semantic exits apply;
ordinary native progression/death is not automatically remapped. Entry is a normal
level-load boundary; scene return clears the level rewind timeline. Holding Escape
still closes the retained visit and returns to the master title. A creator fault
also closes it safely rather than delivering a result to a disabled scene.

Starpost Valley uses a blank, flat native-collision placeholder until its encoded
terrain is integrated. Its farm gate launches `starpost-valley:valley`; doors open
existing scene menus and relaunch at the returned centre when they close. The
`town scene` debug command keeps its earlier scene valley reachable; `town act`
restores act launches and `town enter` directly exercises the bridge from play.

## Shared menu appearance and derived gameplay visuals

Use `com.openggf.mods.ui.SceneMenuChrome` for native-grid page headers, focus frames,
notices and footer keycaps. `MenuTheme` supplies the colours and layout dimensions also
used by host menus. Text remains measured by the face that draws it. Act Practice is
the maintained example; private host menu classes are unnecessary.

For presentation objects drawn inside a retained native level, use
`com.openggf.mods.objects.AuxiliaryObjectCollection<T>`. Keep your visual model in session
state, call `synchronize(services, desired, factory)` at presentation boundaries (including
while held), and close the collection at teardown. The factory constructs an object;
the helper injects construction services, registers it as auxiliary, and retires only its
own objects through their original managers. Checkpoint disappearance, destruction and
manager replacement trigger reconciliation automatically. Desired values use object
identity and must be distinct; this helper does not capture or restore your visual model.
Checkpoint restore may discard auxiliaries without an unload callback, so keep
external art/resources on the session owner and make the derived objects disposable.
See Typing of the Hedgehog's `Stagehand`.
