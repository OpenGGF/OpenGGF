---
name: gameplay-capture
description: Take a picture or a movie of any section of OpenGGF gameplay (any game, zone, act, position, width, donor or team) driven by a BizHawk input log, with a per-frame state CSV that says which frame to look at.
---

# Gameplay capture

For ROM/BizHawk image comparisons, enable `DISPLAY_SPRITE_SCANLINE_LIMIT`
(`display.spriteScanlineLimit: true`) and force `DISPLAY_COLOR_PROFILE`
(`display.colorProfile: RAW_RGB`) and `DISPLAY_COLOR_EXPANSION`
(`display.colorExpansion: LIMITED`): normal play defaults scanline limits to
`false`, defaults color expansion to `FULL`, and may have a saved non-raw
color profile (`MD_ANALOG`/`NTSC_SOFT`). `RAW_RGB` + `LIMITED` matches
BizHawk/GPGX digital RGB channel levels. `TraceCaptureTool` enables scanline
limits for its capture scope and restores the caller's preference on completion
or failure, but does not override saved color settings; for any engine capture
or probe compared against BizHawk, force `display.colorProfile: RAW_RGB` and
`display.colorExpansion: LIMITED` (and `display.spriteScanlineLimit: true`
outside `TraceCaptureTool`) via an isolated capture configuration or pre-boot
session override and restore caller preferences afterward. Physics/aux
comparisons do not require these presentation settings.

Use [headless-rendering](../headless-rendering/SKILL.md) for GL backend selection,
display isolation, prerequisites and rendering lifecycle checks.

`com.openggf.tools.GameplayCaptureTool` boots a zone/act on the production path
(`HeadlessGameBoot` + `GameLoop.step()`), optionally teleports the leader, drives it
frame by frame from a BizHawk input log, and writes PNG frames, `state.csv`, and an
MP4 when `ffmpeg` is on `PATH`. Use it to show a user what happens at a location, to
check a visual change, or to reproduce a route failure with real rendering.

For choreographed dialogue, directed performances or staged promo scenes, use
[stageplay-authoring](../stageplay-authoring/SKILL.md). Its timeline JSONL describes
authored presentation; `simulate` JSONL adds native Live-player motion against detached
terrain, without world objects/events. This capture's state CSV describes executed
gameplay. Use
this workflow when the actual gameplay behavior is the subject of the footage.

Use `--interactive-pacing` for title menus, gameplay observers and presentation-timed
effects such as Chaos Mode. It uses the production `GameLoop.stepPresentationFrame`
owner: each input row represents one presentation, which may admit zero or several
native ticks. P1 controller input is mapped to the capture's owned input handler;
P2 and debug inputs are rejected. The default remains one canonical native tick
per input row. Neither mode sends keyboard events to the desktop.

Title captures share Engine's native data-select launch owner: No Save and slot
confirmation retain the selected team and native save/progression behavior.
An explicitly loaded mod gets fresh registrations for that exact launch team;
the capture keeps its physical input handler and follows the new player.
Headless Return to hub remains unsupported.

Sonic CD: `--game scd` with `-Dsoniccd.disc.path=<the USA .cue or .chd>` or `-Dsoniccd.media.root=<dir holding USA/<disc>.cue>`
on the JVM; `--zone R11B` names a stage program, or `--zone ppz --act N` with
N 1–10 in the zone's stage order. This path plays stock Sonic CD BK2 input
from the selected stage. To follow a recorded V5 stage's exact BK2 offset,
lag cadence and native observations, use [TraceCaptureTool](../trace-capture/SKILL.md)
with a catalog name, index or directory path. Use
`SonicCdEndingCaptureTool --ending good|bad` to film an ending.

It is not parity evidence and does not read traces. For rendering an existing trace
replay use `trace-capture`; for authoring the input log use `bk2-input-authoring`.

For a multi-capture work compilation or an updated reel, use
[gameplay-highlights](../gameplay-highlights/SKILL.md) for provenance, editorial
selection, act ordering and final video verification.

## Run

Author the input first (or use a recorded `.bk2`):

```bash
python3 tools/testing/maven_queue.py exec:java "-Dexec.mainClass=com.openggf.tools.InputLogAuthorTool" \
  "-Dexec.args=--inline '60 R; 1 D+R; 40 D+R; 60 -' --out target/capture/run.txt"
python3 tools/testing/maven_queue.py exec:java "-Dexec.mainClass=com.openggf.tools.GameplayCaptureTool" \
  "-Dexec.args=--game s3k --zone fbz --act 2 --x 0x1CF0 --y 0x76C \
    --input target/capture/run.txt --out-dir target/capture/fbz2-squeeze"
```

`exec:java` does not recompile; add `compile` after editing engine code.
On Linux, add `-Dopenggf.headless.gl=surfaceless-egl` to the JVM and unset `DISPLAY`/`WAYLAND_DISPLAY`
to render with no display connection at all (Mesa surfaceless EGL pbuffer); it fails closed if
surfaceless EGL is unavailable. Never point a capture at the user's shared desktop session.
On macOS GLFW must own the first thread, which `exec:java` cannot give it: run the tool with
`java -XstartOnFirstThread -cp "target/classes:<dependency classpath>" com.openggf.tools.GameplayCaptureTool ...`
(the dependency classpath from `mvn dependency:build-classpath`).
Use a task directory outside the repository for captures the user should keep.

| Flag | Default | Meaning |
| --- | --- | --- |
| `--game s1\|s2\|s3k` | `s3k` | Host game; ROM from configuration unless `--rom <path>` |
| `--mod <jar>` | none | Apply a packaged patch mod (as an enabled, trusted mod would be) before boot, to film mod gameplay |
| `--mutator <id>[:opt=val,...]` | none | Repeatable, needs `--mod`: enable one of that package's mutators for this capture with the given options, unsaved, admitted at launch like the mutator title's Start. Fails if the id/option/value is invalid or the launch did not admit it. Mutator Lab ids: `start-rings:rings=85,delay=0`, `start-time:seconds=270` (4:30), `start-score:score=25000`, `start-lives:lives=7`, `hungry-for-rings:grace=30,loss=1,period=1,threshold=0,starve=5` |
| `--switch FRAME:fwd\|back` | none | Repeatable: press the Heroes-mode switch (forward or back) before capture frame `FRAME`, and turn Heroes mode on for this capture. Needs a team (`--sidekick`). The press commits at that frame boundary or waits up to 18 frames, then drops with the refusal sound. |
| `--zone <name\|n>` | required | Zone constant name (`aiz`, `fbz`, `ghz`, `ehz`) or number |
| `--act <n>` | required | One-based act |
| `--x`, `--y` | level start | Teleport the leader (ROM `x_pos`/`y_pos`, hex `0x`/`$` ok) |
| `--star-post` | off | Save a checkpoint at `--x/--y` and restart from it, instead of teleporting. Required wherever the act's `ScreenInit` runs a scripted intro that overrides `--x/--y` outright (S3K SSZ act 1) |
| `--width <px>` | `320` | 320, 352, 400, 528 or 800; height is always 224 |
| `--draw-mode edge\|native` | `edge` | Widescreen draw mode, pinned so the user's `display.widescreenDrawMode` never changes a capture. `native` keeps gameplay at 320 and draws frozen dormant objects in the extra width |
| `--dormant-style` | `greyscale` | With `--draw-mode native`: `greyscale`, `normal` or `hidden` |
| `--main`, `--sidekick` | `sonic`, `none` | Characters; `--sidekick tails` for a team |
| `--donor off\|s1\|s2\|s3k` | `off` | Cross-game donation; ROM from configuration unless `--donor-rom` |
| `--input <file>` | none | `Input Log.txt` or `.bk2`; neutral input after it ends |
| `--settle <n>` | `0` | Neutral frames before the input log starts |
| `--input-start <n>` | `0` | First movie frame to play (e.g. a level start late in a complete-run `.bk2`) |
| `--emeralds <6-7 digits>` | unchanged | `Collected_emeralds_array` setup applied after boot: seven S3K values (0 none, 1 Chaos, 2 grey Super, 3 Super), or six for S1/S2 (1 collected) |
| `--rewind FRAME:LENGTH[:SPEED]` | off | Hold the live rewind key for `LENGTH` frames from capture frame `FRAME`: production held-key rewind with its VHS picture, reverse audio and transport plate, in levels, supported bonus stages and special stages. Repeat the flag for several non-overlapping windows; `SPEED` `half`, `normal` (default) or `double` also holds the configured `liveRewindHalfSpeedKey`/`liveRewindDoubleSpeedKey` modifier through the same key path. Play then resumes from the restored state with the movie's later input; not with `--interactive-pacing` |
| `--rewind-scope`, `--rewind-seconds` | configuration | Pin this capture's budget: scope `off`, `checkpoint`, `act`, `zone` or `never` (spent once, no refills); seconds a positive count or `unlimited`. Any rewind budget flag records history even without a `--rewind` window, so a refill can be filmed. Unset values read the configuration, which may be the user's own (often Unlimited): pin both for footage about the budget |
| `--rewind-refill-on-life-loss`, `--rewind-bonus-stages`, `--rewind-special-stages` | configuration | `true` or `false` for this capture's session |
| `--timer FRAMES` | unset | Declared level timer in frames, written after boot (3600 per minute). A positioned start deep in an act otherwise shows TIME 0:00; take the value from the trace row the position came from. Not with `--title-screen` |
| `--vint-run-count <n>` | fresh | Declared inherited `V_int_run_count` (objects gating on its low bits, e.g. DDZ turret aim) |
| `--end-of-level` | off | Direct-level only: seed declared inherited `End_of_level_flag` once after declared setup; does not prove boss or route completion |
| `--rings <n>` | unchanged | Declared ring count the route carried in; a boss filmed from a positioned start otherwise begins on 0 rings, where the first touch is fatal |
| `--camera-x-sub <n>` | fresh | Declared inherited `Camera_X_pos` low word; only zones that keep a camera fraction (S3K DDZ) accept it |
| `--title-screen` | off | Initialize the production title before first assembly; first zone/act only, no positioned/checkpoint/clock seeds; `--donor` is allowed (boot activates it before the title, so `--donor s3k` on S1/S2 reaches the donated Data Select) |
| `--save-slots <file.json>` | none | Declared Data Select setup (`--title-screen` only): a JSON object mapping slot numbers to save payloads, written through the production `SaveManager` before boot. Refuses to run without an explicit `-Dopenggf.saveRoot`, so it never touches the user's saves |
| `--extra-teams <combos>` | config | Session override of `DATA_SELECT_EXTRA_PLAYER_COMBOS` (`--title-screen` only), e.g. `sonic,knuckles;knuckles,tails` |
| `--interactive-pacing` | off | Use production presentation/input pacing, including menus and gameplay observer callbacks; P1 controller input only, fps 60, no debug stage completion |
| `--audio` | off | Write `audio.wav` from one final SMPS PCM packet per outer frame; every=1, capture-from=0, matching 60-Hz presentation. Video remains silent until muxed. Music and SFX are one mix at full volume, whatever the saved `audio.musicVolume`/`audio.sfxVolume` |
| `--no-music` | off | With `--audio`: silence music and keep the sound effects, including those that borrow music channels (`audio.musicVolume` 0 for this run). `--native-pcm` stays the unscaled native-compatible stage |
| `--title-card` | off | Keep and draw title-card presentations instead of omitting them. Additive mod zones skip their card by default (`mods.skipModZoneTitleCards`); custom zone-name cards are unsupported |
| `--complete-special-stage` | off | Request the debug special-stage completion while a special stage runs (awards its emerald with 50 rings; no key binding is involved), so the capture continues into the results screen; results frames render as `Engine` draws them, including the S3K Super Emerald sanctuary backdrop. Special-stage frames do too: the level during the entry fade-to-white, then the stage's own provider draw |
| `--frames <n>` | settle + log length | Total frames to step |
| `--capture-from`, `--every` | `0`, `1` | First captured frame and PNG stride |
| `--stills a,b` | none | Extra `still-<frame>.png` copies at those frames |
| `--stop-on-death`, `--death-grace` | `true`, `60` | Stop after the leader dies plus grace frames |
| `--no-video`, `--scale`, `--fps` | video on, `3`, `60` | MP4 encoding (nearest-neighbour upscale) |
| `--pictures-per-frame <n>` | `1` | Write n pictures (1-16) of every captured logic frame as `frames/<frame>-<phase>.png`, list them in `pictures.csv`, and encode the video at fps × n (4 gives 240 fps). Alone, the exact picture is repeated n times. Not with `--interactive-pacing` |
| `--interpolation` | off | With `--pictures-per-frame` 2 or more: draw picture k through the production `display.interpolation` path at phase k/n of the logic frame. Render-only; `state.csv` is identical to the exact capture. Not with `--rewind` |
| `--out-dir <dir>` | required | Output root |

## Film live rewind

Hold windows and budget flags drive the production live rewind, so the REW plate shows
what a player would see: seconds and a meter for a finite budget, the infinity mark for
Unlimited, and the refill animation after a new checkpoint, act, zone or lost life. This
Sonic 2 shot spends half of a five-second checkpoint budget, then walks back through the
Emerald Hill star post, which refills it on screen:

```bash
python3 tools/testing/maven_queue.py exec:java "-Dexec.mainClass=com.openggf.tools.InputLogAuthorTool" \
  "-Dexec.args=--inline '360 -; 60 L; 200 -' --out target/capture/refill.txt"
python3 tools/testing/maven_queue.py exec:java "-Dexec.mainClass=com.openggf.tools.GameplayCaptureTool" \
  "-Dexec.args=--game s2 --zone ehz --act 1 --x 3660 --y 172 --input target/capture/refill.txt \
    --frames 600 --capture-from 150 --rewind 200:150 --rewind-scope checkpoint --rewind-seconds 5 \
    --out-dir target/capture/s2-checkpoint-refill"
```

Read the plate's seconds to check a speed: from a fresh budget, 60 held frames leave
`9.0s` at normal speed, `9.5s` at half and `8.0s` at double. `state.csv` carries the level
player's columns, which do not move during a special stage; judge special-stage rewinds
from the pictures. To reach a special or bonus stage from a positioned start, stand at a
star post with enough rings (`--rings`) or beside a giant ring, as a player would: a
long recorded run replayed from a fresh boot can drift from its trace.

## Film mutator starting values

To start a demo with realistic counters, build Mutator Lab
(`python3 examples/example-mutators/build.py`) and pass its jar with `--mutator`
flags; the seeds land on the first active frame, so frame 0 already shows them:

```bash
... GameplayCaptureTool --game s3k --zone aiz --act 1 \
    --mod target/example-mutators/example-mutators.jar \
    --mutator start-rings:rings=85 --mutator start-time:seconds=270 \
    --mutator start-score:score=25000 --mutator start-lives:lives=7 \
    --input <task>/walk.txt --out-dir <task>/seeded
```

Start with Rings adds to rings already held, so do not combine it with `--rings`;
use `--timer` instead of Start with Time only when the clock must match a trace row.
`MutatorGameplayCaptureTool` takes the same flags and adds `lives`, `timer_frames`,
`hunger_phase` and `hunger_sixteenths` to `observe.csv`; find the grace, drain and
starving frames there before choosing stills.

## Film display interpolation

`display.interpolation` only changes pictures drawn between logic frames, so a
60 fps capture cannot show it. Capture the same input twice at the same picture rate
and compare:

```bash
... --pictures-per-frame 4 --out-dir <task>/off
... --pictures-per-frame 4 --interpolation --out-dir <task>/on
```

Picture k of a frame is drawn at phase k/n after the newest logic frame: the phase the
live window measures on host time, here taken from the picture index so the capture
is repeatable. As in live play the blended view trails the exact one by up to one
logic frame (phase 0 shows the previous frame's positions with the newest art).
Read `pictures.csv` before trusting a comparison: `outcome` is what the renderer
did with each phase. `BLENDED` is an interpolated picture; `SNAPPED` (a cut, or a
camera jump beyond the native scroll cap), `PRIMING` (first frame), `UNSUPPORTED_SCENE`
(special stages, Stageplay, mod-contributed zones) and `EXACT` are exact pictures.
Blending is whole-pixel, so motion slower than n pixels per logic frame repeats some
pictures; pick motion of at least n pixels per frame. Play the result back slowed n
times (each picture for one 60 fps frame) to show the difference on a 60 Hz video.

## Read the result

Read `state.csv` before opening any image. Columns: frame, x, y, xvel, yvel, gspeed,
air, rolling, spindash, hurt, dead, rings, mapping_frame, cam_x, cam_y,
sk_present, sk_x, sk_y, high_priority, mode, input. Title-first capture appends
host_paused, mutator_revision and a mod scene's cutscene columns (stageplay asset,
dialogue_line, dialogue_ready, dialogue_end; empty/-1/0/0 when none plays, so dialogue
holds can be measured); direct-level route callers retain the input-last
schema. Do not extend their rows silently: authoring comparators remove only the
final input column.
Find the frame of interest (first `dead=1`, a stall where `x` stops rising, the frame
`rolling` flips) and view only `frames/<frame>.png` or the matching still. Send the
user the MP4 plus one or two stills, with the frame numbers and what they show.

For title/configuration captures, use a fresh owned preference root and maintained
input script. Configuration PCM continues through its modal play hold; window/user
pause still uses the existing audio pause owner. The capture host does not install
the interactive Engine hub-return callback; use the real JVM engine to certify
exit/relaunch. Never label a black end frame as observed hub recovery.

## Pitfalls

- A black frame or a frame with tiles but no player is a broken capture, not a
  gameplay fact. `TestGameplayCaptureSmoke` guards both; if it fails, do not trust
  the PNGs. The test-fixture render path (`LevelFrameTestStep` +
  `drawWithSpritePriority`) never draws the playable sprite; this tool avoids it.
- Donation: the boot resets the cross-game provider, so the session re-initialises it
  after boot and refuses to continue if it does not report active. If a donor run
  shows native behaviour (spindash with `--donor s1`), the donor ROM path is wrong.
- Donor re-registration after boot does not reapply the zone start location: an S2-donor
  Tails capture of S3K Doomsday started at (69,656) while the production fixture starts at the
  ROM's (0,$100). Do not use donor captures as start-position or route evidence.
- Teleporting with `--x/--y` skips plane switchers and level events between the act
  start and that point; priority, water and camera bounds reflect a fresh load.
- `--x/--y` is not always the leader's start. `SSZ1_ScreenInit` runs a scripted arrival that
  overrides it and `Obj_57C1E` then pins Player 1 to `Camera_Y + $65`, so a Sky Sanctuary act 1
  capture aimed at the arena floor drops through it and settles at `($100,$C4C)`. `--star-post`
  is the flag for that: it saves a checkpoint at the requested position and restarts from it,
  the way `TestS3kSszGhzArenaHeadless.bootAtCheckpoint` does. Read the tool's own arguments
  before concluding a zone's collision is broken.
- One capture per JVM is the supported shape. A second `GameplayCaptureSession` in
  the same process works only because `close()` releases the graphics singleton.
- The input log is held state per frame; a jump is one frame of `A` then release.
  Scripted timing is fixed, so anything keyed to object phases (elevators, polarity
  cycles) needs the `--settle` count tuned from `state.csv`, not guessed.
- A byte-identical before/after capture is not evidence that the change is inert: the
  affected plane may not be visible at that position. A Lava Reef Act 2 background change
  produced zero differing frames over 420 frames at two positions, then differed at two of
  eight positions swept across the act, because the foreground is opaque almost everywhere.
  Sweep several positions before concluding either way, and confirm the plane is on screen
  at the one you film.

Stageplay shots use the Stageplay offline world host and native priority
renderer. Use its simulate world events to corroborate contact, rings, hurt and
abilities; a detached Live-player capture does not demonstrate placed-world interaction.
See [stageplay-authoring](../stageplay-authoring/SKILL.md).
