---
name: stageplay-authoring
description: Use when creating or revising OpenGGF Stageplay cutscenes, animatics, choreographed stories or staged promotional footage, including agent-authored directing without engine menus or desktop input.
---

# Stageplay authoring

Direct through `tools/stageplay/stageplay.py` from the engine checkout. It drives
the production compiler, simulator, route planner and renderer, prints one JSON
result on stdout and sends diagnostics to stderr. The `.stageplay` scene it
writes opens in both editors and plays in mods.

Read only what the question needs:

- [Stageplay from the terminal](../../../docs/guide/creating/stageplay-authoring.md):
  every command, flag, output, `ground` and `route` detail, and how preview,
  simulation and export work.
- [Reference](../../../docs/guide/creating/stageplay-reference.md): screenplay
  fields and defaults, actions, objects, camera, dialogue, voices, audio, route
  motion, both editors' commands and keys, limits.
- [Directing guide](../../../docs/guide/creating/stageplay-directing.md) and
  [troubleshooting](../../../docs/guide/creating/stageplay-troubleshooting.md):
  what each tool is for and what its messages mean.
- [How Day Off was made](../../../docs/guide/creating/stageplay-day-off.md) and
  `examples/stageplay-demo/`: working screenplays, including the approved
  *Day Off* film and the tutorial's `first-take.screenplay.json`.

## Workflow

1. Start from the requested story and length. Write short shots with a visible
   action and consequence in each beat.
2. Build once with `--build help`; rebuild after engine source changes. A run of
   an older jar does not validate current sources. Java 25 and FFmpeg are needed
   for films.
3. Discover existing ROM paths; never copy, rename or link ROMs. Use `catalog`
   for zones, start positions, music and character abilities, `level` for
   placement identities, and `ground` for floors (batch many columns in one
   query file and one JVM; never sweep per-Y JVMs).
4. Write a version-8 screenplay (it compiles to a version-10 scene). The 0.7
   formats (screenplay 7, scene 9) still load unchanged and save as current;
   older versions are rejected. Compile beside any relative
   assets, with a new output name for each take.
5. `simulate` with explicit ROM flags before rendering. Read actual centres,
   statuses (`ARRIVED`, `BLOCKED`), grounded state and `sample.world` events.
   `timeline` shows authored state only (Live players are `UNRESOLVED`).
6. `render` with explicit ROM flags. Keep films, JSONL and stills in an external
   task directory, never in the repository. Commit only screenplays, canonical
   scenes, drivers and concise provenance.
7. Watch the film at full speed: entrances, reactions, speaking turns, camera
   moves, transitions, accessories (Tails' tails) and pixel stability through
   every move. Check FFprobe cadence, size and audio, and decode the whole file
   with FFmpeg `-xerror`. Record the source revision and commands. A valid codec
   or one good still is not a review.

For editor refinements, return to text with either editor's **Export
screenplay** or `decompile`; recompiling reproduces the scene exactly. Don't
hand-edit generated IDs or split intervals across shots.

## Directing rules

- Vocabulary: every actor is Live (the game drives it) or Posed (hand-keyed);
  objects can also be Held (frozen and moved). Saved names are unchanged:
  `"puppet": true`/`puppets` = Live player, object `FREE`/`PUPPET`/`POSE` =
  Live/Held/Posed.
- Players are Live by default: drive them with actions (`MOVE_TO` with
  urgency, `STOP`, `JUMP` with a hold, `WAIT` with a finite timeout, abilities
  where the character's game has them). Never key a parabola, force a velocity
  or teleport to fit a beat; a destination is an attempt. Interior Live keys
  may change visibility only. Use Posed actors for deliberate hand choreography.
- A Live player switches with `"mode": "POSED"` on a key and returns with
  `"mode": "LIVE"` on a later key. Posed keys are free-form; the hand-back
  restarts physics at that key's position with zero speed and the game's own
  floor check decides landing or falling. No actions, held buttons or frozen
  input tracks inside a Posed interval.
- A speaking Live player can hold still without boredom: cast `"idle": false`
  keeps its standing frame. Act on cue with `GESTURE` (`gesture` from `catalog
  --character`, `holdFrames`); the player gets no buttons during the hold and
  then returns to Live control. Gestures are ROM animation entries; never ask
  for frames the catalog lacks.
- Use `route` (the editors' **Plan route**) for paths. Only `VERIFIED` is
  certified, and only for that exact input; search failures are not proof of
  impossibility. A verified player route is saved as a frozen input track: the
  exact controller rows from the shot's first frame, replayed as recorded. A
  stopped search adds advice from one bounded Run rehearsal (*terrain near
  x=N: needs Run[ and more Attempt frames]*); it is never applied, so plan again
  with `--travel RUN` or a larger `--frames` when the diagnosis points there.
  The editors' side panel shows a one-line result; F1 holds the full diagnosis.
  Player routes start at a shot's first frame or a hand-back to Live, and end
  before the next switch to Posed.
- Floors from `ground`, **Place on floor** and the picker are terrain only:
  apply, then confirm the landing in simulation. `INCOMPLETE` or truncated
  answers prove nothing.
- Objects: Live runs the object's own behaviour; Held and Posed suspend the
  whole object, children and contacts included. Some bosses keep their arena
  position when Live; never invent per-object position adapters. Give objects
  whose picture needs their behaviour a short Live lead-in. Clears remove
  objects, never rings or players. Check `object-coverage` for what each
  object supports.
- Props and holds: draw instruments, signs or parcels as a PNG prop (15 colours,
  opaque or transparent pixels only) and carry them with `holds` instead of
  hand-keying an item to follow someone. Set `offsetX`/`offsetY` for a holder
  facing right (it mirrors itself), choose `FRONT` or `BEHIND`, and check
  standing, walking, turning and skidding in both directions in stills. Keep
  the body clear: offset a large item forward so the chest and an arm show.
  Hold object roles only while they are Held or Posed. Mods must register the
  scene by asset path to show props.
- Facing is logical Left/Right in screen terms. Never write `flipX`.
- Make every speaker identifiable on the first readable frame: a named
  speaker (player, object or offscreen), panel placement on the speaker's side,
  framing and reaction. Colour alone is not identification. Keep panels off the
  action and dialogue out from under a transition's covered midpoint.
- Every speaker has a built-in chip voice (defaults Sonic Soft Cool, Tails
  Workshop, Knuckles Red Rattle, Motobug Patrol Buzz, Buzz Bomber Wing Chime;
  fifteen presets). Override with root `voices`; `OFF` when a recorded `VOICE`
  cue should stand alone. Check `timeline` `speech` events for sync.
- Cue music explicitly in every shot that needs it; any music cue takes over
  level music for the whole scene. Sound numbers are each game's native request
  IDs (S2 Emerald Hill is `$82` = 130); `catalog` lists music names, titles and
  numbers plus each zone's `musicId`, and screenplay `ROM_MUSIC` accepts
  `"music":"EMERALD_HILL"` instead of `soundId`. There is no old engine-ID mode.
- Film exports and previews render music and SFX at full level whatever volumes
  the player saved under Settings → Audio. For an SFX-only gameplay plate under
  a scored film, capture it with `GameplayCaptureTool --audio --no-music`.
  A cue on a shot's entry frame plays as authored in every game. Seeking is
  silent; judge sound from playback from frame 0.
- Hold integer zoom when pixels must stay still; review fractional zoom and
  tall views in motion. A larger `--scale` cannot repair shimmer.

## Boundaries

- Every shot is a fresh native world; nothing carries across a cut. Authored
  spawns and isolated simulation do not prove a continuous route or ROM parity.
- Camera, shake and zoom are presentation only.
- Mod playback holds the game and resumes it unchanged; optional player
  handover requires the same character, game and level and a free player.
- Never open a session over the user's active game or editor world, and never
  automate input on the user's desktop. The launcher renders offscreen
  (surfaceless EGL on Linux) with offline audio; see
  [headless rendering](../headless-rendering/SKILL.md).
- Imported voices are bounded relative WAV/Ogg assets; make no licensing claims.

For an explicitly requested promo, use [promo-direction](../promo-direction/SKILL.md)
and [gameplay-highlights](../gameplay-highlights/SKILL.md). A scene request alone
does not imply publishing a reel or sending messages.

## Native two-human route programmes

`StageplayRoutePlanner.planNative(hosts, launch, prefix, goals, budget, cancelled,
progress)` submits an ordered goal programme to the existing bounded native-input
search and qualifies the resulting frozen rows with a fresh linear replay. It
keeps every prefix row verbatim. Use P1/P2 `PlayerIn`, `Settled`, attachment goals,
and `All` for joint goals. Use `TargetHit` for one observed hit on a named object.
Use `Motion` for signed speed and ground or air stance
at a region, with optional takeoff and landing regions for a jump. Never author competition traversal rows by hand or
extend the older `ReferencePathInputAuthor` search.

The experimental S2 adapter is `StageplayCompetitionRouteHosts`: production title
entry, the native menu Visit, two human pads, read-only object observations and
copied `competition.*` facts. It enables the title row only in the isolated
qualification module; `QUALIFIED_ZONES` remains empty. Its `menuPrefix(entry)`
generates the native 2x2 menu input prefix (0 EHZ, 1 MCZ, 2 CNZ, 3 special).
The prefix is a native replay hypothesis until BizHawk confirms the whole movie.
No native qualification follows from engine qualification alone.

`StageplayRouteTool --native-route <draft.route.json> --s2-rom <ROM> --out <new-stem>`
plans from the draft's frozen prefix and goal programme. Optional `--prefix-rows`,
`--nodes`, `--ticks`, and `--bk2 <new-file>` bound work/export. Use only an isolated
worker with `DISPLAY`/`WAYLAND_DISPLAY` unset and
`-Dopenggf.headless.gl=surfaceless-egl`. A `title` inlet names the production title
entry; rows include title/menu input. `.route.json` remains the launch/goals/hash
and qualification authority; `.script` keeps both pads' exact held states.
`fact-equals` goals have `key`/`value`; missing facts fail. Tests and native checks
replay the saved rows, never re-plan. Native power-on timing and visibility goals
still need independent confirmation; do not label an unconfirmed prefix cold
native evidence.

For a new S2 programme, `StageplayRouteTool --competition-entry <0..3>
--goals <goal-program.json> --s2-rom <ROM> --out <new-stem>` generates the menu
prefix and plans its continuation. A programme normally begins checks at
`startRow:1200`, after the generated prefix. `competition.paused` observes the
native pause owner. The semantic `input.menu` fact admits a searched Start tap
when a non-act menu needs one; it never authors an act unpause workaround. A pause
carried from a synchronous menu load is a gameplay frontier, not a route repair.
Competition checkpoints use the complete registry and previous input row inside
one stable act, and refuse fades, pending loads and other modes. Boundary legs
retire earlier checkpoints before continuing. Existing P1 guard semantics remain;
add explicit P2 conditions when the programme needs to protect P2.

`facts-equal` (`left`/`right`) compares copied owner metrics, including
`competition.zoneWins.p1` / `.p2`. For a continuation, retain the original rows:
its completed goal cursor is evaluated over the prefix before any new search.
`--replay-native-route FILE --s2-rom ROM --out NEW_DIRECTORY` replays only and
writes engine witnesses; `--publish NEW_STEM` saves that same frozen tape with
fresh engine evidence. CNZ `competition.flip.visible` requires resident ROM art
in a non-flat pose, a full cell in a view, and a matching framebuffer pixel.
The native programme entry is separate from the scene `--worker` protocol;
editor jobs must select the S2 host for a title inlet and preserve both pad lanes.

### Native export anchors

Do not export engine title/load rows 1:1. A native programme export replaces engine
rows before its first ordinary Level boundary (LFC 0) with the verified native
witness prefix. `native.entry.prefixRows` is the native anchor count;
`native.entry.engineAnchorRows` is the observed engine anchor count;
`native.entry.anchorBoundary` is `first-ordinary-level-lfc-zero`. Both counts name
completed rows. Native movie row `prefixRows` (zero-based) plays engine tape row
`engineAnchorRows`; no fitted delays or lag fillers are inferred. `movie` identifies
frozen BK2/input-log/.script rows and `inputHash` binds exactly the witness prefix.

Supply `--native-witness FILE --native-anchor-rows N` with authoring, or with
`--replay-native-route ... --publish NEW_STEM`. The tool reads the engine anchor
from `input.gameplayAnchorRows`, an observation of the actual production boundary.
Replay checks declared anchors against that observation. Title exports without
anchors, changed witness hashes, and `native.exportBlocker` are refused. The blocker
marks provisional routes while preserving their rows and historical engine evidence.
Replay writes `state.csv` with offered rows, LFC, phase, pause and anchor observations.

`StageplayRoutePlanner.repairNative(hosts, original, reference, scope, budget,
cancelled, progress)` exposes the same source-preserving repair core for native
programmes. `ReferencePath.withParticipantPositions` accepts copied P2 centres
and explicit presence; normal reference progress measures both participants before source reuse.
A required edit first tries one native-button seam change with the original suffix,
then broader existing candidates. Goal-bearing suffix candidates must pass the
stored goal programme and fresh linear qualification; a budget failure proves no
impossibility. References are prior engine observations only, never native CSV.

Native goal stamps may include additive `qualification[].coverage` names. A
BIZHAWK goal pass states only the listed read-only observations; an accepted
native lag boundary ends state comparison without inventing filler inputs.
Record that boundary and any unmet authoring-only waypoints explicitly. Empty
coverage retains legacy unspecified scope. `passedChecks` requires named coverage.
Use the read-only S2 goal observer documented in tools/bizhawk/README.md for native
slot/cell proof, generated from verified ROM templates. Never treat an animation
counter alone or an engine image as native goal evidence.

Goal expansion can request the existing native-state-gated charge and moving
Down/roll policies on either targeted human pad. Those remain bounded candidates
in the same search. Native physics owns admission/speed; saved routes replay rows
only. An object instance-ID checkpoint mismatch is a host frontier: retain strict
identity equality and report it instead of normalizing IDs or removing objects.

A fact-only menu goal with a leg `holds` invariant requests a bounded neutral
observation hold. The same goal expander may keep the complete successful hold;
linear qualification still checks every row. `competition.presentationFrame`
copies the production presentation counter. Numeric fact distance ranks candidates
only; missing facts cannot satisfy a goal. Deliberate result holds may use the
ROM's full finish-grace period; never fit waits, seeds or clocks to native CSV.

Multi-act cold exports may declare additive `native.inlets[]`: `engineFromRows`
plus movie/prefixRows/inputHash/engineAnchorRows/anchorBoundary. Each is an observed
ordinary Level/LFC0 boundary. Native history before the replaced load must equal
already-composed frozen inputs; never fit offsets or change gameplay rows. CLI
supports the four native-inlet/engine-inlet flags documented in the guide. Both
editors preserve, list and resolve imported inlet witnesses. Replays validate
`input.levelAnchorRows` without opening native data.
