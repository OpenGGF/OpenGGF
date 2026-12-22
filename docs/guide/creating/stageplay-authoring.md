# Stageplay from the terminal

`tools/stageplay/stageplay.py` runs Stageplay without opening an editor. It
compiles screenplays into scenes and back, checks and simulates them, finds
floors and routes, and renders films. People use it to script films; agents
use it to direct without menus or a desktop.

This page is the command reference and the technical detail behind it. The
[reference](stageplay-reference.md) documents the screenplay format, and the
[directing guide](stageplay-directing.md) explains the ideas. The tools target
the **0.9.prerelease development line**.

- [Set up](#set-up)
- [A typical session](#a-typical-session)
- [Commands](#commands)
- [Level placements](#level-placements)
- [Simulate](#simulate)
- [Find floors](#find-floors)
- [Route helper](#route-helper)
- [Render](#render)
- [Round trips between scene and screenplay](#round-trips-between-scene-and-screenplay)
- [Object coverage](#object-coverage)
- [How preview, simulation and export work](#how-preview-simulation-and-export-work)

## Set up

You need Java 25 (the launcher uses `$JAVA_HOME/bin/java`, or `java` on your
`PATH`, and does not check the version), Python 3, and FFmpeg for films. Build
the engine once:

```bash
python3 tools/stageplay/stageplay.py --build help
```

`--build` packages the current sources with tests skipped (through the Maven
queue); it is not a test run. Leave it out afterwards until the engine sources
change: the launcher otherwise uses the last packaged jar in `target/`, and an
older jar does not reflect newer sources. `--jar PATH` uses a jar you supply.
Launcher options go before the command.

The launcher runs the engine with `-Xmx4g`. On Linux it removes `DISPLAY` and
`WAYLAND_DISPLAY` and renders with surfaceless EGL, so it never opens a window;
on macOS it adds `-XstartOnFirstThread` and uses a hidden window. Audio is
synthesized offline and never plays through a speaker.

### Output and errors

- Each command prints one JSON object on stdout: `{"ok":true,"result":…}` or
  `{"ok":false,"error":"…"}`. Engine logs go to stderr.
- Exit code 0 means success, 2 means invalid input or failure, and 130 means
  cancelled (Ctrl-C).
- No command overwrites a file. Outputs are written to a temporary file and
  then linked into place, so a failure never leaves a partial file. The output
  folder must already exist (`render` creates it).
- Path options are resolved from your current directory: `--scene`,
  `--script`, `--out`, `--rom`, `--s1-rom`, `--s2-rom`, `--s3k-rom`,
  `--staging-dir`, `--observations` and `--queries`.
- Flags are `--name value` pairs. Unknown, repeated or missing flags are
  errors.

## A typical session

Set the ROM path and a films folder outside the repository, then run the steps
in order. `floors.json` is a query file you write first; its format is under
[Find floors](#find-floors).

```bash
S2_ROM=/path/to/sonic2.gen
FILMS=/your/films
mkdir -p "$FILMS"

python3 tools/stageplay/stageplay.py init --out "$FILMS/take1.screenplay.json"
python3 tools/stageplay/stageplay.py catalog --game s2 --rom "$S2_ROM" --character tails --zone 0 --act 0
python3 tools/stageplay/stageplay.py ground --set s2/0/0 --queries "$FILMS/floors.json" --s2-rom "$S2_ROM"
python3 tools/stageplay/stageplay.py compile --script "$FILMS/take1.screenplay.json" --out "$FILMS/take1.stageplay"
python3 tools/stageplay/stageplay.py simulate --scene "$FILMS/take1.stageplay" --out "$FILMS/take1.jsonl" --s2-rom "$S2_ROM"
python3 tools/stageplay/stageplay.py render --scene "$FILMS/take1.stageplay" --out "$FILMS/take1.mkv" --s2-rom "$S2_ROM" --scale 2
```

1. `init` writes a starter screenplay (Tails in Emerald Hill).
2. `catalog` and `ground` find the set, its music and its floors.
3. `compile` turns the screenplay into a scene.
4. `simulate` plays it under the game's physics. Read the positions and
   statuses before you render.
5. `render` exports the film. Watch it at full speed.

Revise the screenplay and repeat with a new output name for each take. Keep
films and simulation output outside the repository.

## Commands

| Command | Purpose | ROM |
| --- | --- | --- |
| `help` | List commands, format versions and rules. | no |
| `init --out PATH` | Write a starter screenplay. | no |
| `catalog --game G --rom PATH [--character C] [--zone N --act N]` | Zones, start positions, music, character abilities and animations. | yes |
| `level --game G --rom PATH --zone N --act N` | Every placed object and ring in a level. | yes |
| `compile --script PATH --out PATH` | Screenplay to scene. | no |
| `decompile --scene PATH --out PATH` | Scene to screenplay. | no |
| `validate --scene PATH [--frame N]`, `inspect …` | Check a scene's structure and summarize it; with `--frame`, sample that frame. Same command, two names. | no |
| `timeline --scene PATH --out PATH [--every N]` | The authored timeline as JSON lines, without physics. | no |
| `simulate --scene PATH --out PATH [--every N] --s1-rom/--s2-rom/--s3k-rom` | Play the scene under the game's physics and write each frame as JSON lines. | yes |
| `ground (--set G/Z/A \| --scene PATH [--frame N]) --queries PATH` | Find floors for many columns. | yes |
| `route --scene PATH --actor ID --x X --y Y --out PATH …` | Plan a route and write the routed scene. | yes |
| `render --scene PATH --out PATH.mkv …` | Export a lossless film. | yes |
| `object-coverage --out PATH [--game all\|s1\|s2\|s3k] [--format json\|markdown]` | Inventory every object type and what Stageplay can do with it. | no |

`--game` takes `s1`, `s2` or `s3k`. Zone and act numbers start at zero.

### catalog

`catalog` checks that the ROM matches the game and reports its SHA-1, every zone
and act with its name, start position and `musicId`, the game's `music` list
(each song's `name`, `title` and native `soundId`), the character's available
actions (`intents`) and its animations and sprite frames. Sound numbers are the
game's own request IDs: Sonic 2's Emerald Hill is 130 (`$82`). With
`--zone` and `--act` it also decodes that level and reports its playable area.
`--character` defaults to `sonic`. `gestures` lists the names a `GESTURE` action
accepts for that character, each with its mode, ROM animation, script entries,
mapping frames and a short description; see
[Poses and gestures](#poses-and-gestures).

### Poses and gestures

Two switches stop a Live player looking bored while it delivers lines.

- `"idle": false` on a cast member holds the standing frame whenever the player
  stands still. Each game's wait and boredom stages are later entries of one ROM
  animation script; the switch keeps that script on its first entry. Physics,
  input and the other animations are unchanged. Sonic CD's separate three-minute
  give-up timer is gameplay and still runs.
- `{"frame":120,"kind":"GESTURE","gesture":"point","holdFrames":90}` shows a
  catalogued pose or animation for 90 frames, then hands the picture back to the
  game. During the hold the player gets no buttons, so put it where the player
  stands. A gesture and `"idle": false` combine: afterwards the player returns to
  its held standing frame.

Every gesture selects entries of the character's own ROM animation scripts;
nothing is drawn by hand. A pose holds one entry, `LOOP` repeats a run of
entries at the script's own speed, `ONCE` plays them once and holds the last,
and `PLAY` runs the whole ROM script with its own ending.

| Game | Character | Gestures |
| --- | --- | --- |
| `s3k` | `sonic` | `point`, `thumbs-up`, `look-back`, `foot-tap`, `face-camera`, `victory` (finger wag) |
| `s3k` | `tails` | `face-camera`, `yawn`, `victory` |
| `s3k` | `knuckles` | `face-camera`, `foot-tap`, `shadowbox`, `punch`, `victory` |
| `s2` | `sonic` | `look-back`, `face-camera`, `foot-tap`, `lie-down` |
| `s2` | `tails` | `face-camera`, `yawn` |
| `s1` | `sonic` | `face-camera`, `foot-tap` |

Knuckles' laughing and arms-crossed cutscene frames are not on his playable
sprite sheet; they belong to the separate cutscene-Knuckles object with its own
art, so they are not gestures. A Posed key's `animation` and `pose` fields still
choose any script or mapping frame for hand-keyed choreography; a gesture is the
Live-player equivalent that needs no position keys and no hand-back.
The compiled scene stores both switches in the Live keys' `animation` and
`pose` pair (`5`, `0` holds the idle script; a gesture's script and first entry
select it), so the scene format is unchanged and `decompile` restores the
screenplay form. Write new gestures in the screenplay; the editors do not set
them.

### validate, inspect and timeline

`validate` checks the scene's structure and limits without ROMs. It does not
check that art, sounds or levels exist; `simulate` and `render` do that.

`timeline` writes one line per frame (or every `--every N` frames) with the
time, the active set, the camera, keys, transitions, cues and `speech` (the
voice blips, with the frame each character appears). Live players are listed as
`UNRESOLVED` there, because their positions come from physics; use `simulate`
for them.

## Level placements

```bash
python3 tools/stageplay/stageplay.py level --game s3k --rom /path/to/s3k.gen --zone 11 --act 1
```

`level` prints the ROM's SHA-1 and every object and ring placement in the
level. An object placement is identified by its `layoutIndex`, `objectId` and
`subtype`. Use these for action targets, `REMOVE_OBJECT` and taking over a
placed object. Runtime slot numbers are not stable and are never used.

## Simulate

`simulate` runs the scene in a fresh, windowless copy of the game, frame by
frame, and writes JSON lines of `{frame, seconds, sample, cues}`. It needs a
ROM flag for every game the scene uses. `--every N` only thins the output; the
simulation still runs every frame.

For each Live player, `sample.puppets` gives its status, velocity, ground speed,
whether it is airborne, and the active action's ID. Statuses are `IDLE`,
`MOVING`, `STOPPING`, `ARRIVED` and `BLOCKED` (no progress; the action is not
cancelled). A cast member hidden for the whole shot is `INACTIVE`, and a Live
player inside a Posed interval is `POSED`: its position is the authored key's,
and its velocity reads zero.

`sample.world` adds the game's frame counters, ring placements and which have
been collected, placed objects and their positions, and for each player:
rings, ring changes, hurt, the object it is standing on, ability (only one the
character has in its own game, so Sonic 1 Sonic reports no insta-shield and Sonic
2 Tails no flight), ability state and timer, and the actual animation and sprite frame. Events report boarding and
leaving objects, ring pickups and losses, hurt and recovery, ability changes
and wait outcomes (including `WAIT_TIMED_OUT`).

Props are listed among the objects as `Stageplay:<id>:PROP` at the position
where they were drawn, so simulate shows where a held prop went
([props and holds](stageplay-reference.md#props-and-holds)).

Read actual results before rendering. A picture of a platform, a counter or a
successful compile does not show that a character landed, rode or collected
anything. Shot boundaries place the cast afresh, which is not movement.

## Find floors

`ground` finds where an actor or object can stand in many columns at once,
in one engine run:

```bash
python3 tools/stageplay/stageplay.py ground --set s1/0/0 --queries floors.json --s1-rom /path/to/sonic1.gen
python3 tools/stageplay/stageplay.py ground --scene film.stageplay --frame 240 --queries floors.json --s1-rom /path/to/sonic1.gen
```

```json
{"maxMillis": 20000, "queries": [
  {"id": "prop", "x": 512, "top": 400, "bottom": 900,
   "object": {"halfWidth": 8, "height": 28, "footOffset": 14, "path": 0}},
  {"id": "player", "x": 600, "top": 400, "bottom": 900,
   "player": {"game": "s1", "character": "sonic", "path": 0}},
  {"id": "selected", "cast": "hero", "x": 700, "top": 400, "bottom": 900}
]}
```

Each query searches column `x` between `top` and `bottom`. Describe the
performer with `player` (game, character and collision path) or `object` (a
clearance box: half width, height above the feet, and the feet's offset below
the object's anchor). With `--scene`, `cast` names a cast member instead; an
object cast member still needs its `object` box. A returned `y` is the value to
use directly: the centre for a player, the anchor for an object.

Each answer's `outcome` is `FOUND` (with up to 16 `placements`, nearest
first, and refusals), `NONE_IN_BAND` (the whole band was searched), or
`INCOMPLETE` (stopped by a budget or cancelled; it proves nothing).
`CONTEXT_UNAVAILABLE` means the level could not be prepared, for example when no
ROM was given; the command still exits 0. `UNSUPPORTED` means the performer
cannot be described this way. `truncated` means more results existed.

The basis is `ENTRY_LAYOUT` for `--set` (the level as decoded, before any level
events) or `SCENE_FRAME` for `--scene` (the prepared scene at that frame, as the
scene was before any change you make based on the answer). Both are terrain
only: platforms and other objects are not included. Surfaces that need wall or
ceiling running, background-layer collision, reversed gravity or special loop
layers are refused with a reason.

Player answers are proposals from the game's own floor sensors; object answers
prove the clearance box fits. Apply them, then confirm the landing in
`simulate`. The reported `angle` is the game's raw angle byte.

Limits: 1–128 distinct query IDs per file (at most 256 KiB), bands of at most
1024 rows, `maxMillis` 1–60,000 (default 20,000), `maxScans` up to 10,000,000
(default 4,000,000) and `maxPreparationTicks` up to 36,000 (default 6000).
`ground` writes no file.

## Route helper

```bash
python3 tools/stageplay/stageplay.py route --scene /your/films/take1.stageplay --actor tails \
  --x 320 --y 648 --out /your/films/take1-routed.stageplay --s2-rom /path/to/sonic2.gen
python3 tools/stageplay/stageplay.py decompile --scene /your/films/take1-routed.stageplay \
  --out /your/films/take1-routed.screenplay.json
```

`route` is the editors' **Plan route**. It plans for one actor from a shot's
first frame to a destination centre, writes a new scene with the route's
actions added, and changes nothing else. Route a compiled scene, then
decompile it to keep working in the screenplay.

| Option | Default | Range |
| --- | --- | --- |
| `--frame` | 0 | A shot's first frame or a hand-back from Posed (objects: a visible Held key) |
| `--start` | `WALK` | `WALK`, `JUMP`, `SPINDASH` |
| `--travel` | `WALK` | `WALK`, `RUN` |
| `--ending` | `GENTLE_STOP` | `GENTLE_STOP`, `HARD_STOP`, `OVERSHOOT` |
| `--facing` | `INHERIT` | `INHERIT`, `LEFT`, `RIGHT` |
| `--frames` | up to 300, to the end of the shot | 1–3600 |
| `--nodes` | 1024 | 1–4096 |
| `--ticks` | 120,000 | 1–500,000 |
| `--millis` | 60,000 | 1–120,000 |
| `--urgency` | 1 | above 0, at most 1 |

The result reports a status. A plan is accepted only after a fresh playback of
the new actions, from the start of the shot, reaches the destination on the
ground and settles without being hurt, dying or timing out a wait; that is
`VERIFIED`. Failures are `UNSUPPORTED`, `SEARCH_EXHAUSTED`, `BUDGET_EXCEEDED`,
`CANCELLED`, `VERIFICATION_FAILED` and `STALE_INPUT` (the scene, ROM or assets
changed during planning). None of them proves the destination unreachable. A
failure exits 2 and still returns the result with its diagnostics.

Player searches are limited to 1536 pixels across and 768 up or down from the
start, and to the given counts: `--nodes` caps expansions and `--ticks` caps
simulated frames; `--millis` only cancels a search that runs too long. A
static-terrain probe proposes controller rows with the same steering as
`MOVE_TO`, trying direct steering first and a run-up detour from the start, with
jumps where the terrain needs them. The live scene then replays those rows from
the shot's first frame, and only that replay can verify the route. A verified
player route is saved in the scene as a frozen input track (`inputTracks`,
added in document version 9): the exact controller rows, replayed as recorded,
with no commands inside its interval.

A route may start at a hand-back from Posed as well as at a shot entry. The
probe then starts in the air at the hand-back key's position with zero speed,
as the scene does, and the window must end before the player's next switch to
Posed.

When a search stops without a route, the front end submits one bounded Run
planning task of its own on the same static-terrain probe and entry, with a
quarter of the request's node and tick budgets. Its window runs to the end of
the shot or the actor's next key, at most 3600 frames. If running reaches and
settles, the result message adds *terrain near x=N: needs Run* (N is where the
stopped attempt got to), with *and more Attempt frames* when the Run route
arrives after the request's `--frames`; a Run request that only needs more time
says *needs more Attempt frames*. This is advice only: the rehearsal's rows are
never offered or applied, and the shared planner itself runs no second search.
Plan again with `--travel RUN` (and a larger `--frames`). A passed check describes this exact input; later
edits, moving objects, water and level events can change the outcome.

### Motion details

Walk caps speed at `$180` (1.5 pixels per frame), a quarter of normal top
speed. Staying below `$600` would still look fast: `SAnim_WalkRun`
(s2.asm:38449-38487) changes to the run cycle only at `$600`, which is also the
normal `Sonic_top_speed` (s2.asm:36187). The game's acceleration, friction,
slopes and live top speed stay in charge. Gentle Stop predicts coasting
distance from the current friction and releases early; Hard Stop countersteers
with the live deceleration; Overshoot passes the point by 24 pixels and comes
back. Left or Right adds one directional tap after the stop.

A Spindash start taps toward the destination, coasts to a standstill (braking
uphill if the slope would win), holds down until the game reports a crouch,
then presses jump once and releases down inside a fixed 24-frame window. The
game's charge decay and launch tables decide the speed (`Sonic_CheckSpindash` /
`Sonic_UpdateSpindash`, s2.asm:37555-37688); shipped `fixBugs=0` behaviour stays
active. `Sonic_CheckSpindash` reads the crouch before movement, and
`Sonic_SlopeResist` skips zero inertia (s2.asm:37709-37732), so a fixed wait
alone is unsafe on a downhill start. A roll then coasts with roll drag, which
differs from standing friction (`Sonic_RollSpeed`, s2.asm:37009-37013), so allow
a longer window for a Spindash start with Gentle Stop. Spindash requires Run,
and is offered only to characters whose game has it. A non-Overshoot ending
that passes the point fails the check with advice to use a Walk start or a
farther destination.

### Object routes

Held objects need a clearance box: `--half-width N --height N
--foot-offset N`, with optional `--collision-path 0|1` and `--speed N` (pixels
per frame, above 0, at most 16). An object route starts at a shot's first frame
or at an existing visible Held key in the same shot, so an object can start
**Live** for a moment before it is routed. The result, `VISUAL_TERRAIN`, is a
series of object `MOVE_TO` and `STOP` commands along the floor. It follows
slopes and steps of up to 8 pixels, checked against the terrain on every frame;
gaps, walls, larger steps, low ceilings, background-layer collision and moving
solids fail. The object's own behaviour, contact and effects stay off: it is a
visual route, not a controller.

### Native two-human competition programmes

The Java `StageplayRouteTool` also authors native controller programmes through
`StageplayRoutePlanner.planNative`. This uses the existing bounded route search;
qualification is a fresh, strictly linear replay of the frozen rows on the same
production host. Existing scene point routes keep their current format and behaviour.
Both editor frontends must run native programmes in an isolated worker.

For S2, use `--competition-entry N --goals goals.json --s2-rom ROM --out NEW_STEM`,
where the retail 2×2 menu entries are 0 EHZ, 1 MCZ, 2 CNZ and 3 special stage.
Alternatively, `--native-route existing.route.json` continues its frozen rows;
`--prefix-rows N` selects the immutable prefix and `--goals` optionally supplies a
replacement programme. Completed prefix goals are evaluated, never reauthored.
`--nodes` and `--ticks` bound search; `--bk2 NEW_FILE` exports exact two-pad rows.
For a preserved traversal whose production pre-act locks changed, pass
`--native-route FILE --retime-locks MAX_ROWS`. The Stageplay planner preserves
every traversal row, authors bounded neutral waits from the live `input.locked`
observation, and cold-qualifies the entire original goal program. Previous
native stamps and anchors are discarded and need independent confirmation.

Use `-Dopenggf.headless.gl=surfaceless-egl` with `DISPLAY` and
`WAYLAND_DISPLAY` unset on Linux. Compile changed sources before running the tool.

The `.route.json` manifest retains `openggf-route/1` and adds the inlet
`{"kind":"title"}`. Its sibling `.script` holds the entire power-on/menu/controller
sequence. `PlayerIn`/`Settled`/attachment predicates select P1 or P2; `All` combines
both. Copied owner facts use `{"kind":"fact-equals","key":"...","value":1}`
or `{"kind":"facts-equal","left":"...","right":"..."}` for ties.
A host may publish `input.locked=1` while a production control lock is active.
The planner authors neutral rows until that lock releases, preserving fresh button
edges across witnessed native timing inlets. The S2 title card uses this contract.

The S2 adapter publishes `competition.phase`, selection, act, ROM zone, results
readiness, both ordinary actors' routines/rings/time/score/lives, zone wins, cage
and slot-machine facts. Ordinary sprite coordinates are not special-stage avatar
coordinates; use phase, special-stage and progress facts for special-stage entry.

`--replay-native-route FILE --s2-rom ROM --out NEW_DIRECTORY` never plans: it
replays the saved rows and writes engine pictures plus a report. Optional
`--publish NEW_STEM` writes a freshly engine-qualified copy of those same rows.
The CNZ flip witness matches resident art to ROM poses, excludes flat poses,
requires a full projected cell inside a view, and checks actual framebuffer pixels.
See `src/test/resources/routes/s2/competition/` for frozen examples.

Engine qualification is not BizHawk confirmation. The title qualification override
does not enable production `QUALIFIED_ZONES`. Native cold replay must independently
confirm the exported movie and its goals; synchronous engine load timing can differ
from hardware frame timing. Never insert fitted state or hand-edit traversal rows.

Native programme repairs use `StageplayRoutePlanner.repairNative` with the existing
reference-following search and copied engine observations for both participants.
A required seam edit tries a single changed button before wider drift repair;
qualification always replays the resulting frozen rows. Native CSV is never a
planning reference. Goal expansion also tries the existing native-state-gated
charge policy and moving Down/roll requests on each targeted human pad; native
physics owns their effects, and the saved result is still just controller rows.

Native BK2 export uses the verified witness prefix, then the engine gameplay suffix.
Set `--native-witness FILE --native-anchor-rows N` during authoring or replay with
`--publish NEW_STEM`. The manifest records `native.entry.prefixRows` (native anchor),
`engineAnchorRows` (engine anchor), `anchorBoundary: "first-ordinary-level-lfc-zero"`,
`movie` and the prefix `inputHash`. Counts mean completed rows: export is witness
`[0,prefixRows)` plus engine `[engineAnchorRows,end)`. Replay verifies the observed
engine boundary; it never derives a fitted offset or re-plans. A declared
`native.exportBlocker` refuses export of provisional rows. Optional
`qualification[].coverage` lists the checks a stamp actually establishes;
a native goal pass does not claim unlisted state/pixel parity. Accepted native
lag boundaries are recorded separately and never create input fillers. Replays also write a
`state.csv` timeline. A menu Start carried into native pause is a gameplay frontier;
do not insert an unpause row to work around it.

`competition.presentationFrame` is the production screen's copied presentation
counter. A fact-only menu goal with a leg `holds` invariant is an observation hold:
the existing expander tries bounded neutral input through that leg's row limit,
then qualifies the complete frozen rows. It never guesses missing counters or
navigates a menu while maintaining the invariant. Other numeric fact goals use
copied-value distance only to rank candidates; exact predicates decide success.
This can author an intentional results dwell based on the ROM finish-grace period
before the next Start edge, without a clock offset or native state injection.

`ehz1-p1-finish-prefix` is a qualified partial programme, not zone-results or
special-stage certification. Its earlier checkpoint instance-ID frontier was
fixed by restoring the animal's points-child construction policy; strict identity
equality remains mandatory. Continue frozen prefixes through the same planner.

Later native loads use optional `native.inlets[]`. Each entry has `engineFromRows`
(the first engine load/menu row replaced), plus the same anchor fields `movie`,
`prefixRows`, `inputHash`, `engineAnchorRows`, `anchorBoundary`. The native witness
binds its entire cold prefix through the later first ordinary Level/LFC0 boundary.
Export verifies that all rows before the replacement equal the already-composed
frozen input history, then substitutes the witnessed pre-level span and resumes
engine rows at the later engine anchor. It never shifts gameplay state or inserts
lag fillers. Changing any preceding gameplay row invalidates that witness history.
Engine replay checks each later anchor using copied `input.levelAnchorRows` and LFC0.

CLI author/replay publication can append one inlet with all four flags:
`--native-inlet-witness FILE --native-inlet-anchor-rows N
--engine-inlet-from-rows F --engine-inlet-anchor-rows A` (one command).
`F` and `A` are observed engine counts; `N` is the observed native completed count.
Do not fit them. Existing entry fields and input rows remain unchanged. Both editor
surfaces preserve and list these imported inlets, resolve their witnesses relative
to the route project and use the same export validation. Ordinary engine replays
never read native witness data.

## Render

```bash
python3 tools/stageplay/stageplay.py render --scene SCENE.stageplay --out FILM.mkv \
  --s1-rom PATH --s2-rom PATH --s3k-rom PATH --scale 4
```

| Option | Default | Meaning |
| --- | --- | --- |
| `--out` | (required) | A new `.mkv` file; missing folders are created. |
| `--s1-rom`, `--s2-rom`, `--s3k-rom` | | ROMs for the games the scene uses. |
| `--rom`, `--game` | the scene's first game | The ROM and game to start the engine with. Without `--rom`, the configured ROMs are used. |
| `--scale` | 1 | Whole-number upscale, 1–8, with sharp pixels. |
| `--ffmpeg` | `ffmpeg` | FFmpeg executable. A bare name is looked up on `PATH`; a path with a directory is resolved from your current directory. |
| `--staging-dir` | a new folder beside the output | An existing empty folder for temporary files. |

Films are FFV1 video and FLAC audio at 60 frames per second, at the scene's
size times `--scale`. Every resource is checked before encoding starts, the
audio and video clocks are checked on every frame, and a failed or cancelled
export publishes nothing. Upscaling cannot remove shimmer already present in a
fractional zoom.

The editors' **Export film** runs the same exporter in a separate process. To
run it directly:

```bash
java --enable-native-access=ALL-UNNAMED -cp target/OpenGGF-0.9.prerelease-jar-with-dependencies.jar \
  com.openggf.tools.StageplayCaptureTool --scene SCENE.stageplay --out FILM.mkv --s2-rom PATH
```

On macOS add `-XstartOnFirstThread` before `-cp`. On Linux, unset `DISPLAY` and
`WAYLAND_DISPLAY` and add `-Dopenggf.headless.gl=surfaceless-egl`; see
[headless rendering](../contributing/headless-testing.md).

## Round trips between scene and screenplay

`decompile` writes a version-8 screenplay that compiles back to the identical
scene, including unused styles, object parts, exact IDs and list order. It
does not keep comments, formatting or your original shot names: shots come back
as `shot0`, `shot1` and so on. Both editors' **Import screenplay** and
**Export screenplay** do the same. Import opens an unsaved scene; export does
not change the save state or undo history.

- Literal `id` fields on actions, cues and transitions keep their IDs; without
  them, IDs are generated.
- A `"mode": "POSED"` or `"mode": "LIVE"` field on a Live player's key records a
  switch between Live and Posed at that frame.
- `order` lists the IDs of `puppets` (Live players), `captions`, `audio`,
  `cameraEffects` and `dialogue` in their saved order when that differs from
  shot order.
- A caption, line or shake belongs to the shot where it starts and may run into
  later shots; it is kept whole, so typing, animation and shake patterns
  survive.
- Commands on the same frame keep their order.

Scenes with relative assets must be compiled and decompiled beside those
assets. The compiler rejects unknown or duplicate fields and invalid timing.

## Object coverage

```bash
python3 tools/stageplay/stageplay.py object-coverage --out coverage.json --format json
```

`object-coverage` lists every object number for every level context of each
game, with whether Stageplay can create it, whether its art loads, whether it
can be directed as Held or Posed, and why not. A registered object is not
the same as one whose art is loaded and whose picture can be captured. Bosses
that always appear at their arena show **Live: native arena position, anchor
ignored**, with the routine responsible. Objects whose directed appearance
depends on a hardware sprite mask that cannot be kept are listed as appearance
exclusions; direct a different appearance or keep them Live.

`--observations reviewed.json` appends reviewed samples (version-1 file, at
most 10,000 entries, with source, ROM and scene hashes, mode, frame, evidence
and limitations). `--source-revision` records the source revision. A sample
covers only its exact context, frame and subtype.

## How preview, simulation and export work

These details matter when you investigate a problem or write tools.

- **One live world per shot.** Every shot starts a fresh copy of its level
  with the real objects, rings, collision, timers and level events. Live
  players get controller input; nothing writes their position or velocity
  except the shot's starting placement and a hand-back from Posed, which places
  the player at its key with zero speed and lets the game's own checks decide
  whether it lands. While Posed, the player sprite is hidden from the world and
  the authored pose is drawn. Each performer uses its own game's movement rules
  over the shot's terrain.
- **Isolated worlds.** Editor preview, simulation, routes, export and mod
  playback each run the scene in their own world. The editors' preview runs in
  a separate offscreen process; planning runs in another. None of them advances
  or replaces the game or level you are editing. On Linux these processes run
  without a display and require surfaceless EGL.
- **ROMs.** Each game's ROM is read through the normal ROM pipeline. Workers
  receive exact descriptions of the configured ROM images, including combined
  images, without writing new ROM files. Saved levels and assets come from the
  scene's own folder, or from the mod's registered assets.
- **Seeking.** Seeking restores the whole world from its rewind history and
  replays input silently. Forward playback plays the cues and the game's own
  sound effects once; seeking never replays sounds.
- **Activation.** Each performer and directed object gets its own game-sized
  activation area, so cast members far apart share a shot without loading
  everything between them. All areas share the game's object slots;
  exhaustion names the placement and suggests clearing objects or splitting
  the shot.
- **Camera and backgrounds.** The camera is presentation only; the game's own
  camera and scroll still run for physics. Backgrounds draw with the game's
  parallax and deformation at the directed view, and deliberately stationary
  backgrounds (such as Death Egg's) stay still. Views taller than the game
  screen repeat the bottom row of background tiles instead of another sky.
  At 1×, the final camera origin rounds to the nearest native pixel after
  easing and shake. Zoomed shots filter only the finished world picture.
  Text is drawn separately and stays sharp.
- **Films.** Films hide the gameplay HUD and debug overlays, and show new
  terrain at once instead of the level's load fade. Authored transitions
  control the reveal.
- **Music.** A scene with any `ROM_MUSIC` or `MUSIC_STOP` cue takes over the
  level's automatic music for the whole playback, including level-entry and
  title-card requests, until playback stops. Boss and event music the level
  itself requests still plays.
- **Speech.** Voices run on the engine's emulated PSG chip, mixed into the
  normal output; they do not use the game's music or sound channels. At most
  32 scene samples overlap, and a scene may have at most 100,000 blips.
- **Facing.** Authors give Left or Right, never a raw sprite flip. Players turn
  through the game's own controls. A directed object keeps the art it had for
  its own facing and mirrors as a whole, child parts included, only when the
  requested direction differs; parts that turn independently in the game turn
  around their own anchors. A missing facing description for an object is an
  error before playback.

Agents should also read the
[stageplay-authoring skill](../../../.agents/skills/stageplay-authoring/SKILL.md).

### Two-player programmes in both editors

Open the existing Route / Tape workspace in either editor. With S2 World REV01
loaded, New route offers the Competition title/menu host and EHZ, MCZ, CNZ or
Special Stage entry. Both pads share a ruler; darker lanes, desaturated buttons
and a lock mark the immutable prefix. A different level's scenery is covered by
a neutral preview. P1 is blue, P2 purple, and joint goals teal.

Add leg supports P1, P2 and Both, plus fact-equals and facts-equal with the S2
observer key picker. Unknown/empty keys are errors. Scan copies ENGINE facts at
the cursor; a known key absent from that observation is an inline fact-form
error. Edit a desktop player chip, or choose an individual leg in the HUD Goals
menu. The programme text editor preserves compound conditions and per-leg guards.

Plan, replay, qualifying save, repair and scan use the isolated EGL worker and
the shared planner. Native programmes retain their original goal cursor across
completed prefix legs. An unchanged qualified save replays first and preserves
both files byte for byte, including comments. Goal-only writes retain unchanged
script spelling. Draft safety is unchanged.

ENGINE qualification is distinct from BIZHAWK evidence. Native anchors records
an observed witness, completed native/engine row counts and their shared gameplay
boundary. Replay verifies the engine anchor; export verifies the witness hash and
uses the shared native-prefix splice. Relative witness paths resolve from the
route's ancestry. Changed anchors require replay before export. Provisional
export controls are disabled, with the full reason in hover/Details; the anchor
form preserves blockers. The frozen CNZ routes remain provisional pending lane
F's production pause handoff correction and subsequent planner repair/native
confirmation. These editor controls do not certify native success.

### Neutral route observation holds

A native goal leg may use `"goal":{"kind":"wait","rows":360}`. The planner
supplies neutral input on both pads for that many rows and enforces the leg guard;
replay verifies the duration. Frozen-route acceptance can also assert that the saved
rows are neutral. This starts the hold relative to the preceding observed goal,
without targeting an absolute timer value. `maxRows` must admit the full hold.
S2 Competition exposes `competition.monitor.content`, `.initFrame`, `.breaker`
and `.spawned` from the actual Obj2E owner, plus `competition.levelFrame` and
`.levelPhase`. The player `.shield`, `.speedShoes`, `.invincibility`, `.routine`,
`.monitors`, `.rings` and `.lives` facts can assert the award before the hold.
The eight `routes/s2/competition/ehz-qmark-*` fixtures share a cold-title approach;
P1 breaks the first EHZ monitor, while P2 remains near the start.

### Sonic CD native scenes (development preview)

Supply `--scd-rom` with your verified USA disc path. The scene game ID is `scd`;
zone and act are registry indices, with the act index including the period
(for example zone 0, act 1 selects R11B, Palmtree Panic 1 Past). Native terrain,
player art and object preparation read that selected disc program. Workers
reopen the verified media identity; disc files are not cartridge ROMs.

The native entry title card finishes before Stageplay places its cast. Live
player movement and logical `FACE_LEFT` / `FACE_RIGHT` use native controller input.
Player-ground queries accept `scd` / `sonic`; their terrain proposals still need
landing verification. The CD example starts at centre x=800, away from entry.

CD Held/Posed object pictures retain native tile priority and foreground
occlusion; disc-backed R11B canopy pixels include a foreground-bypass negative
control. Posed player body, animation and accessory lookup uses the current shot
program, including after a period change; unavailable accessory art stays absent.
Scene `ROM_MUSIC` cues use CD native command IDs: `SCMD_R1AMUS` (15)
selects CDDA track 3, and `SCMD_PASTMUS` uses the selected Past stage PCM bank.
Both reach no-device production synthesis in the disc-backed scene test.
Stageplay and route-tape game pickers include Sonic CD. The route-tape form
uses a one-based stage number: 1–4 are act 1 Present/Past/Good/Bad Future,
5–8 are act 2 in that order, and 9–10 are act 3 Good/Bad Future. Stageplay
set indices remain zero-based. CD defaults to native Sonic alone.
Native route discovery uses the configured disc locator. Route manifests bind
a domain-separated digest of the pipeline’s verified normalized whole-disc
identity, including audio tracks; a CUE sheet hash alone is insufficient.
Earlier experimental CD tapes with container-byte hashes must be recreated.
Scene route CLI `--scd-rom` uses the same media descriptor and freshness check
as editor workers. Coverage `--game all` includes all 70 CD stage contexts;
registry rows and supplied sample observations do not certify behavior or pixels.
For CD observations, `romSha1` records the same verified source digest as native
route identity, rather than the CUE sheet or container hash.
This remains a bounded authoring preview; see the
[validation record](../../architecture/validation/2026-11-16-sonic-cd-stageplay-editor.md).

### Motion and takeoff goals

A route manifest can use a `motion` goal to require a signed minimum velocity
at a region. Set `speed` to `INERTIA` for ground speed or `HORIZONTAL` for X
velocity. `minimumSpeed` is a raw 8.8 magnitude. Zero is treated as 1 so a
stationary actor cannot satisfy a direction. `direction` is `LEFT` or
`RIGHT` and refers to the signed velocity. Use `stance` to require
`GROUNDED` or `AIRBORNE` at the destination.

An airborne goal can supply `takeoffWindow` as a second
`[left, top, right, bottom]` rectangle. The previous sample must be
grounded in that window, and the current sample must be ascending and
satisfy the destination. To qualify later airborne movement, follow the
takeoff leg with another motion leg.

The planner generates controller rows and replay checks the observed motion.
The desktop and HUD editors still need structured controls for the speed
source, threshold, direction, stance and takeoff window, plus a preview of
both rectangles. The route manifest can express these goals now.

Add an optional `landingRegion` rectangle to a motion goal with a
`takeoffWindow` to keep that leg active until the resulting flight lands.
Touching down outside the rectangle requires a fresh qualified takeoff. The
planner tries the first eligible takeoff row and up to four later eligible rows
with different jump holds. It ranks partial attempts by their progress toward
the landing rectangle. Both editor forms will also need a landing rectangle
control.

### Target hit goals

A `target-hit` leg uses the same object target as a defeat leg. It completes
when that instance loses hit points or first reports defeat. An optional
`hitPhase` also recognizes entry into that named provider phase, for example
a switch reporting `pressed`. The object must be present on both sides of
the input row in the same epoch. Spawning, disappearing, or selecting a
different instance never counts as a hit.

Search reuses the bounded encounter controller policies. Frozen replay
checks the same state transition. A sequence can use one leg to hit a switch
and another to damage the target it exposes.
