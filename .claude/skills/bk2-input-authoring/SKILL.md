---
name: bk2-input-authoring
description: Write a Genesis controller sequence as a short script and compile it into a BizHawk Input Log or .bk2 that OpenGGF's Bk2MovieLoader and GameplayCaptureTool consume.
---

# BK2 input authoring

`com.openggf.tools.InputLogAuthorTool` compiles a compact script into a real BizHawk
`Input Log.txt` (or a minimal `.bk2` zip), then re-parses it with the production
`Bk2MovieLoader` and fails if the round trip differs. This verifies the input
rows for `GameplayCaptureTool` and replay. A minimal
zip does not establish the initial state, sync settings or timing of a native
recording. Use the [native harness](../bizhawk-headless-trace/SKILL.md) to
verify a movie intended for a trace.

```bash
python3 tools/testing/maven_queue.py -Dmse=off compile exec:java "-Dexec.mainClass=com.openggf.tools.InputLogAuthorTool" \
  "-Dexec.args=--script target/capture/run.script --out target/capture/run.txt"
python3 tools/testing/maven_queue.py -Dmse=off compile exec:java "-Dexec.mainClass=com.openggf.tools.InputLogAuthorTool" \
  "-Dexec.args=--inline '60 R; repeat 3 { 1 A ; 1 - }' --out target/capture/run.bk2 --game s3k"
```

The tool prints the frame count and a run-length summary such as
`60xR, 1xA, 1x-, 1xA, 1x-, 1xA, 1x-`; check it matches what you meant.

## Script grammar

One instruction per line or separated by `;`. `#` starts a comment.

| Form | Meaning |
| --- | --- |
| `60 R` | hold Right for 60 frames |
| `30 D+R` or `30 down right` | hold several buttons; separators are `+` or spaces |
| `1 A` | press A (jump) for one frame; `jump` is an alias for `A` |
| `10 -` | neutral for 10 frames (`.` also works) |
| `4 R / L` | P1 holds Right while P2 holds Left |
| `repeat 3` … `end` | repeat the block; nestable |
| `repeat 2 { 1 A ; 1 - }` | inline repeat |

Buttons: `U D L R A B C S` (`S` is Start), case-insensitive, or the words
`up down left right a b c start jump`.

## Frames are held states

Every line is what the controller reads on those frames, exactly as BizHawk records
it. A tap is one frame pressed then a release (`1 A` then `1 -`); holding `A` for
sixty frames is one jump, not sixty. A spindash is `1 D`, then `repeat n { 1 D+A ; 1 D }`,
then `1 -` to release. Rolling needs the ROM's ground-speed threshold before `D` lands,
so put a run-up before the `D` frame.

## Output format

The log key is `#P1 Up|P1 Down|P1 Left|P1 Right|P1 Start|P1 A|P1 B|P1 C|#P2 …|`
and each frame line is `|UDLRSABC|UDLRSABC|` with `.` for released, the same writer
`UserRecordingWriter` uses for user recordings. `Bk2MovieLoader.loadInputLog` reads the
bare text file; `loadMovieOrInputLog` accepts either container by zip magic.

## Routes from the shared planner

`ReferencePathInputAuthor`, `RouteRepairTool` and the SSZ and DEZ boss authors write a
route as `<stem>.route.json` (launch, goals, provenance, qualification stamps) plus
`<stem>.script` in this grammar, with explicit letters for both pads. A route counts only
after a cold replay of its frozen rows: `RouteFiles.read` refuses drafts and content without
a passing engine stamp, and `RouteFiles.exportBk2` derives the BizHawk movie on demand.
Repair keeps a route's rows up to a first editable row and follows the route's recorded
track (`src/test/resources/routes/s3k/tracks/`), searching only where play drifts; a track is
a scoring target and is never fed to gameplay. `RouteRepairTool --exact` (or `--exact-leader`
for a CPU sidekick that cannot be re-synchronised) needs a `RouteTrackRecorder` track with full
player states: it edits single rows until every tracked state equals the recorded run again,
so the original rows after the edit replay that run exactly. Native composition (entry prefix
plus one filler row per observed lag frame) is `tools/traces/route_native_check.py`. See the
[design record](../../../docs/architecture/designs/2026-11-02-shared-route-planner.md).

## Trying alternatives after a long cold prefix

`GameplayInputBranchTool` replays a prefix once and restores the engine's own
whole-registry snapshot before each candidate. It also restores the external
input driver's held-button history. Example with the gameplay-capture Java
classpath:

```text
GameplayInputBranchTool <ROM> s3k lrz 1 320 sonic tails <input.bk2> 35660 <new-output-dir> '20 L;300 R' '20 L;16 -;300 R'
```

Arguments are ROM, game, zone, one-based act, width, main, sidekick (`none` for
solo), input file, prefix length, output directory, and candidate scripts.
Optional leading flags derive an input from a recording without editing rows:

- `--input-start N` skips the first N movie rows, as `GameplayCaptureTool` does,
  so a level inside a complete-run movie branches from its own start.
- `--resume N` appends the movie's next N rows after each candidate, so the
  candidate replaces only the rows it covers. `--resume-from R` takes them from
  replayed row R instead, for example the frame a live rewind restores.
- `--skip-rows A,B` drops declared native lag rows by absolute movie index.
  `VBlank_Lag` (sonic.asm:711-712) does not read the pad, so a direct boot,
  which polls every step, drifts one frame per lag row it replays. Find them
  where the trace's `gameplay_frame_counter` repeats, list them in the input's
  `.script`, and check that the unchanged replay matches the trace.

The probe uses a cold entry without donor or position seeding. Each candidate has a
compact full-prefix script, round-tripped BK2, state CSV and PNGs every 30 inputs
and at termination. `prefix-objects.txt` lists nearby active objects. It stops
at death, a level reload or a game-mode transition, and refuses to restore another
candidate across either world boundary. The branch checkpoint itself must be in
LEVEL mode; a special-stage transition can retain the outgoing level object while
changing active mode, so level identity alone is not a safe restore guard. Pending
fresh assembly and callback-bearing fades are also unavailable to rewind. The
production loop blocks those windows, and raw fade restore deliberately drops
its transient completion callback. Choose a pre-fade checkpoint or continue
ordinary input through the load until destination ownership is released. The
tool rejects these checkpoints before writing candidate products or restoring.
Use a new empty output directory; existing products are preserved.

These are exploratory branches, not fresh-run or parity evidence. Read the CSV
before inspecting images. Replay the chosen BK2 independently with
`GameplayCaptureTool`, then add the appropriate route assertions and rewind
checks. Never hydrate the engine from native traces to manufacture a checkpoint.
