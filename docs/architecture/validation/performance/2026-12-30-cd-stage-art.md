# Preparing Sonic CD object art on restarts

The level sweep found a reproducible delay when a death restarts a stage.
On Metallic Madness (`scd-r81d-jump`), four uninstrumented runs took
43.75, 46.10, 47.33 and 42.33 ms at measured update 1,309. A separate
recording spent 30.44 ms of its 37.79 ms inside respawn. Loading the level
took 29.67 ms of that. The tilemap upload took 0.16 ms.

A recording of Collision Chaos (`scd-r31a-open`, update 1,033) also
pointed to stage loading. Both recordings had allocation samples in the
tile store. Samples estimate where the bytes go. The comparisons below
use the game thread's allocation counter.

## What changed

Each section starts with the same picture and replaces some tiles. The
old copy built 2,048 fresh patterns with their own pixel arrays, even for
empty slots. Now a section copies the table. Private patterns can be
shared because each write replaces its destination. Empty tiles read as
transparent.

`tile()` hands out a mutable pattern. At that point the slot becomes
private to its owner. Overwriting it must update the caller's reference.
Copying an image with such a slot must give the new image a separate tile.
`window()` still hands out independent sheet pixels. The change trades a
small bitmap and a branch on writes for fewer temporary tiles.

## Object art in all 70 stage variants

I used two Java 25 builds on Linux with four active processors. A is
`ece03de6ce`, the level diagnostics on `4fe4e882bf`. B is `97ffeb7e08`,
the tile change on the same base. The first comparison ran A, B, B, A in
fresh processes with three passes through the US stage catalogue in each
process. Each pass reversed the previous order. The timer covers
`CdObjectArtProvider.loadArtForZone` after reading and decoding the stage.
The digest follows the timer. It includes the sorted sheet keys, counts,
every initial sheet pattern and all 2,048 tile slots. All 840 samples
agreed with the reference for their stage. This checks pixels and counts.
It cannot prove that an animation will choose the correct frame later.

Omitting the first pass in each process gives four samples per stage
per build. The median allocation across the 280 calls per build fell
from 5,377,680 to 2,519,584 bytes. Comparing the two medians for each
stage separately, all 70 allocated fewer bytes. Reductions ranged from
29.42% to 57.68%, with a median of 51.04%. The median elapsed time across
all calls fell from 1.89 to 1.63 ms. R41A was the exception among stage
medians. It rose from 2.50 to 2.86 ms, with CPU time up from 2.37 to
2.53 ms.

To check R41A I reversed the process order to B, A, A, B and extended
each process to nine passes. This time the probe passed each stage's
registry zone ID. The first probe used zero, which the art loader
ignores for these stages. All 2,520 digests and sheet and tile counts
matched the first comparison. Excluding pass one in each process again
leaves 16 calls per variant per build.

| Object art only | A | B | Median change per variant |
|---|---:|---:|---:|
| Bytes allocated per call | 5,376,120 | 2,517,872 | −51.06% |
| Thread CPU (ms) | 1.553 | 1.388 | −7.44% |
| Elapsed (ms) | 1.582 | 1.410 | −7.78% |

The middle columns are the medians of 1,120 warm calls each. The last
column compares the medians for each stage separately and then takes the
median of those 70 percentages. All 70 had lower medians for all three
measures in this longer test. Splitting the processes into adjacent B/A
and A/B pairs, 68 and 70 had lower CPU medians respectively. R41A fell
from 2.12 to 2.03 ms of CPU and from 2.13 to 2.03 ms elapsed across
both pairs. Repeated calls in one JVM share compilation and heap state.
The earlier reversal is a reason to treat small timing changes cautiously.

## Full updates during a restart

Run B, A, A, B with two repetitions in each batch, changing the
order of the opening cases on the second pass. This gives four separate
JVMs per build per case, 115,200 measured updates in total. The input,
observed state, per-frame draw counts, upload counts and payload sizes
agreed. Both builds ran with synthesis and rewind, without display pacing
or recording. The table uses the median of four samples per cell.

| Stage and zero-based update | Allocated A (MiB) | B (MiB) | Elapsed A (ms) | B (ms) |
|---|---:|---:|---:|---:|
| Collision Chaos R31A, 516 (cold) | 17.38 | 11.52 | 37.99 | 34.53 |
| Collision Chaos R31A, 1,033 | 17.08 | 11.22 | 37.14 | 34.16 |
| Quartz Quadrant R52A, 2,352 | 12.22 | 9.93 | 49.84 | 44.88 |
| Quartz Quadrant R52A, 2,653 | 11.89 | 9.60 | 29.07 | 29.28 |
| Wacky Workbench R62C, 1,239 | 11.22 | 8.76 | 40.49 | 39.95 |
| Wacky Workbench R62C, 2,375 | 10.82 | 8.37 | 27.17 | 26.09 |
| Metallic Madness R81D, 1,309 | 14.78 | 11.74 | 48.14 | 49.87 |

Excluding the first 600 updates of each run leaves 24 restart samples
on each build. Median game-thread allocation fell from 12.05 to 9.77 MiB,
thread CPU from 31.17 to 29.54 ms and elapsed work from 38.97 to
36.83 ms. The JVM collection counter advanced on 23 of 24 samples on
A and 20 on B. That counter alone does not establish pause duration.

**All 48 warm restarts still exceeded 16.67 ms.** Two of the six
warm frame medians rose. Warm work outside these restarts exceeded
the budget twice on A and three times on B. This is a consistent
allocation saving with an uncertain effect on the size of a hitch.

## Where the remaining time went

A separate Flight Recorder run traced methods in one more process per
case per build. All 14 selected updates passed through `respawn`. Six of
those on each build were warm. The median warm span for
`LevelManager.loadLevel` alone was 22.39 ms on A and 21.85 ms on B.
The loader runs inside the restart. It includes loading the CD level (6.27 and
6.43 ms) and preparing object art (4.02 and 5.05 ms). On all 14
updates the renderer built the background map **after** the restart
returned. Warm medians for building it were 3.87 and 3.89 ms, with a
subsequent tilemap upload of 0.40 and 0.26 ms. These are elapsed
durations from instrumented runs.

Only two of those 12 warm windows intersected a recorded top-level
GC pause. The overlaps were 3.81 ms on A and 3.68 ms on B. That explains
only part of two slow updates. Collection counters can also include a
concurrent collection. The per-call timing under tracing went the
opposite way from the longer warm art test. This confirms the remaining
synchronous work and gives no basis for promising shorter restarts on a
given device.

## Repeating the comparison

Build the two revisions separately. Follow the
[level benchmark setup](../../../guide/contributing/testing.md#reproducing-a-slow-frame)
for the Java classpath, verified US disc, isolation and storage. Set
`CD_DISC` to the verified CHD and `work` to an empty directory on disk.
To compare an older revision, use the same `CdStageArtProbe.java` source
with that revision's classpath. Run the builds in both orders.

```bash
python3 tools/performance/run_isolated.py --audit-report "$work/art.json" \
  --estimate-seconds 18 --cores 4 --mem 1200M -- \
  java -XX:ActiveProcessorCount=4 -Xmx1050m "-Djava.io.tmpdir=$work" \
  --enable-native-access=ALL-UNNAMED -cp "target/classes:$(cat target/cp.txt)" \
  com.openggf.tools.CdStageArtProbe "$CD_DISC" 9 > "$work/art.log"
grep '^CD_ART ' "$work/art.log" | cut -d' ' -f2- > "$work/art.csv"
```

Check one digest per stage across every pass before comparing elapsed
time and allocated bytes. For whole updates run the level suite with
`--group openings --only '^scd-r31a-open$'` and separately with
`--group openings --jump --only '^scd-(r52a|r62c|r81d)-jump$'`.
Keep the default 3,600 updates, synthesis and rewind. Use separate
recordings to inspect `GameLoopContinueCoordinator::respawn`,
`CdStageLoader::readStage` and `CdObjectArtProvider::loadArtForZone`.
Do not add nested times together.
