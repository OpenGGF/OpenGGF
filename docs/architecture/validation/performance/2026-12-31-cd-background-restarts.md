# Building the background on a Sonic CD restart

[Hill Top](2026-12-30-hill-top-background-builds.md) introduced an opt-in for
full background builds. A renderer can expand each repeated block once if
every row looks up its source at the same horizontal position. Sonic CD
supplies a row layout for Palmtree Panic, Collision Chaos and Wacky Workbench.
Those stages can repeat a 512-pixel strip on some rows while the rest scroll
independently. They keep the original column builder. Other stages can use the
block builder when the existing whole-plane checks pass.

## Check the entire plane

`TestIncrementalBgTilemapWindow.cdFullBackgroundPreservesStaticRowsAndReusesDirectColumns`
loads Collision Chaos R31A and Stardust Speedway R71C from the verified US
disc. It compares each full plane with an equally wide window at X=0.
The window must expand every chunk. R71C must also need fewer layout reads.

For the local sweep I repeated this test over `CdStagePayload.values()`
and counted calls to the layout lookup on each side. All 82,968,576 bytes
across 70 planes matched. The 40 direct layouts needed 87,616 reads in
total, down from 3,031,040. Each of those 40 made fewer calls. On the
remaining 30 the total stayed at 2,154,496. These are CPU layout lookups.
The GPU receives the same data.

## Measure the restart

The first attempt on `e4fea08ab9` packed the four descriptors of a chunk
directly into two tile rows and skipped a temporary descriptor. Across
14 resets in R31A, R52A, R71C and R81D, only six background times fell.
Median background time went from 4.45 to 4.88 ms. I dropped that change.
With repeated blocks enabled, the median in the same small sample was
2.71 ms. R31A still used its own row addressing.

The larger test compared develop at `e4fea08ab9` with that revision plus
the full background builder and the CD opt-in. These runs did not include
the stage file cache or the atlas allocator change. Each batch ran twice
in fresh Java 25 processes, reversing case order on the second pass.
The new build ran the jump batch first. Both used an isolated Linux
Ryzen 9 9950X and Radeon RX 9070 XT with surfaceless EGL, 320 × 224,
rewind, sound synthesis without a device and a GL finish per update.
Take all level tick resets before the title screen in these
[level suite](../../../guide/contributing/testing.md#run-a-small-sample) batches.

```text
--group openings --only '^scd-(r31a|r41a|r41b|r41c|r41d|r63d|r71c|r71d|r82c|r82d)-open$' --frames 3600 --repeat 2
--group openings --jump --only '^scd-(r41a|r41b|r52a|r62a|r62c|r63d|r71b|r72d|r81b|r81d)-jump$' --frames 3600 --repeat 2
```

| Median elapsed time | Original | With block reuse |
| --- | ---: | ---: |
| Background, 44 eligible resets | 2.81 ms | 0.81 ms |
| Entire frame, 44 eligible resets | 32.11 ms | 30.48 ms |
| Background, 16 unchanged resets | 4.47 ms | 4.04 ms |
| Entire frame, 16 unchanged resets | 30.54 ms | 31.48 ms |
| Background, all 60 | 3.13 ms | 1.02 ms |
| Paint, all 60 | 7.76 ms | 5.56 ms |
| Entire frame, all 60 | 31.69 ms | 30.98 ms |

On the eligible stages, 41 of 44 backgrounds and 35 of 44 frames were
faster. Even the unchanged path varied between runs. All 60 frames still
exceeded 1/60 s. No change in the recorded state, draw and upload counts
or texture, buffer and unpack bytes was found over 144,000 updates per
side. These are unpaced `render.bg`, `paint_ns` and `work_ns` measurements.
They do not measure display latency.
