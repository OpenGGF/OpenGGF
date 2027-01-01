# Publishing a Sonic CD stage’s level tiles

In a Java Flight Recorder sample of Collision Chaos (`R31A`, update
516), the game thread was in `glBufferSubData` under
`PatternAtlas.uploadPatternPixels`. The call came from
`CdLevel.loadPatterns` through `PatternArt.cachePatternRange`. That
helper grouped the writes on GLES. On desktop GL each 8 × 8 tile
could trigger its own buffer write and texture copy. On
`e4fea08ab9`, 60 restarts made a median 1,519.5 upload calls across
the whole frame. Tidal Tempest (`R41A`) reached 3,612.

## Send the level as a batch

The stage now decodes its four palette lines and the complete tile
bank before publishing them with `LevelGraphicsPublisher`. No draw
can see a partial upload. The publisher uses a single atlas batch for
the tiles. The existing atlas decides which rectangles need updating
and can reuse unchanged pixels. The application still constructs
fresh mutable patterns. The stage data, IDs, palette indices and
order of the writes stay the same. Loading without graphics skips
publication entirely.

## Check complete restarts

| Input | Pairs | Upload calls | Buffer KiB | In upload calls (ms) | Frame (ms) | Faster |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| Held direction | 30 | 1,519 → 18 | 1,976.2 → 1,929.1 | 0.49 → 0.23 | 33.90 → 33.72 | 16 |
| With jumps | 30 | 1,521 → 41 | 1,600.7 → 1,559.9 | 0.51 → 0.20 | 37.04 → 33.71 | 23 |
| All | 60 | 1,519.5 → 18.5 | 1,671.1 → 1,562.7 | 0.50 → 0.20 | 35.10 → 33.72 | 39 |

These are medians per restart frame. Each row includes both passes.
The 40 replays ran for 144,000 updates per build. All observed states
and draw counts matched. Only the 60 restarts changed the upload
counts. Every one used fewer calls and fewer buffer bytes, with a
total of 6,482 calls where there used to be 123,282. That’s 94.7%
fewer calls. The buffer data fell by 3.51 MiB in total. The calls
that wrote textures directly from client memory sent the same amount
as before.

Time in upload calls fell on 58 of 60 restarts. Median whole-frame work
fell by 1.38 ms and the 90th percentile fell from 43.77 to 41.10 ms.
All 60 restarts on each build missed the 16.67 ms budget. The faster
call path alone does not guarantee a faster frame. Tidal Tempest R41A
with jumps used 112 calls instead of 3,612 but took 29.59 ms, up from
29.43 ms. The stage selections also differ between the two groups,
so the difference between them cannot be attributed to jumping.

Including the 60 updates on either side, median work per window fell
from 136.83 to 132.67 ms. No surrounding frame exceeded the budget.
Each frame ends with a wait for GL completion.

An upload call counts a transfer into a buffer or texture. The buffer
can be the source of the texture copy. Adding the two byte counts
would count the same data twice. Timing a call measures the wait on
the frame thread. It cannot determine the time the GPU spent on it.

## Repeat the test

Run the [level suite](../../../guide/contributing/testing.md#run-a-small-sample)
on `7feed9e8dc` and this change alone with the verified USA disc. Use
a fresh output path each time. Run the first selection with the
baseline first and the second with the changed build first. Each case
gets a fresh JVM. The second pass reverses case order.

```text
--group openings --only '^scd-(r31a|r41a|r41b|r41c|r41d|r63d|r71c|r71d|r82c|r82d)-open$' --frames 3600 --repeat 2
--group openings --jump --only '^scd-(r41a|r41b|r52a|r62a|r62c|r63d|r71b|r72d|r81b|r81d)-jump$' --frames 3600 --repeat 2
```

Both builds for each selection shared an exclusive lease on Linux with Java 25,
a Ryzen 9 9950X, a Radeon RX 9070 XT, surfaceless EGL and a GL finish
per update. Rewind and audio synthesis were on. The timings apply to
desktop GL. GLES already batched this transfer.

The regression test caught the old path sending tile zero outside a
batch. The new path passed 66 focused tests and 354 exhaustive checks,
including all 70 openings at five widths and four load rewind checks.
There were no skips. In separate replays of the 20 inputs, 640 sampled
pictures matched pixel for pixel, including frames either side of each
restart.

## Check the tiles without a display

I also replayed all 70 USA stage tile banks in catalogue order in a
2,048 × 2,048 atlas. A memory sink copied every rectangle selected by
the real atlas. After each publication I compared all eight rows of
each resident tile against the decoded level, covering 61,956 patterns
per pass. The two packing policies produced identical checksums. Each
stage switch used one rectangle, a repeat with the tiles still intact
sent none, and overwriting one tile required exactly 64 bytes to fix.
This exercises both policies in memory. It gives no phone timings.

With `disc` set to the absolute path of the USA CHD or CUE and `out`
to a new scratch directory, run the following from the checkout on
Linux. Compiling the [probe](../../../../tools/performance/CdTileTransfers.java)
and comparing the results require no frame timing or window.

```bash
python3 tools/testing/maven_queue.py -Dmse=off compile dependency:build-classpath -Dmdep.outputFile=target/cp.txt
mkdir -p "$out"
cp="target/classes:$(cat target/cp.txt)"
javac -proc:none -J-XX:ActiveProcessorCount=3 -cp "$cp" -d "$out" tools/performance/CdTileTransfers.java
env -u DISPLAY -u WAYLAND_DISPLAY java -XX:ActiveProcessorCount=3 -Xms100m -Xmx540m \
  -Dopenggf.headless.gl=surfaceless-egl -Dopenggf.discord.presence=off \
  -cp "$out:$cp" com.openggf.graphics.CdTileTransfers "$disc" > "$out/banks.csv"
```

Each stage should have six rows with the same digest. A mismatch
between the copied bytes and the source tile fails immediately.
The byte and rectangle counts describe the atlas sink. The first
table counts calls across the entire rendered frame.
