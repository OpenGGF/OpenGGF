# Building the background on a Sonic CD restart

[Hill Top](2026-12-30-hill-top-background-builds.md) showed the cost of
expanding a repeated layout block at every position on a full background.
The same work runs on the frame that resets a Sonic CD stage.

Palmtree Panic, Collision Chaos and Wacky Workbench can repeat a 512-pixel
strip on selected rows while the rest scroll independently. Copying tiles
after applying that rule would put a repeated strip on a moving row if the
same block appeared in both places. Instead, expand each block once in
layout coordinates. After the last copy, repeat the left side of each
static row, clipping the last strip at the edge.

The row provider supplies the period for a 16-pixel row or zero for a
direct lookup. The same period drives the existing column builder. It
still handles moving windows, unaligned strips, arbitrary remapping and
live workspaces. Aquatic Ruin uses the same rule for its mountains on
wide planes. A later build starts with empty offsets, so mutations and
rewind cannot leave stale data behind.

## Check the entire plane

The regular `TestIncrementalBgTilemapWindow` run checks the three row
layouts (R11A, R31A, R61A) and a direct one (R71C) against an equally wide
moving window starting at X=0. Each comparison checks every tile descriptor
and counts the calls to the layout. A second test exercises every US disc
stage, including the different time periods.

```sh
python3 tools/testing/maven_queue.py -Dmse=off -Pexhaustive-audit \
  '-Dtest=TestIncrementalBgTilemapWindow#everyCdBackgroundMatchesTheFullWidthWindow' test
```

All 82,968,576 bytes across 70 planes matched. A separate recording of
each plane's digest before and after changing the row rules also agreed.

| CPU layout lookups | Column builder | Direct blocks only (`a338fe0431`) | Blocks and strips |
| --- | ---: | ---: | ---: |
| 40 direct layouts | 3,031,040 | 87,616 | 87,616 |
| 30 layouts with row rules | 2,154,496 | 2,154,496 | 90,848 |
| 70 layouts | 5,185,536 | 2,242,112 | 178,464 |

The GPU receives the same background data.

## Measure the restart

The first attempt on `e4fea08ab9` packed the four descriptors of a chunk
directly into two tile rows and skipped a temporary descriptor. Across
14 resets in R31A, R52A, R71C and R81D, only six background times fell.
Median background time went from 4.45 to 4.88 ms. I dropped that change.
With repeated blocks enabled, the median in the same small sample was
2.71 ms. R31A still used its own row addressing.

The larger test compared develop at `e4fea08ab9` with two revisions of
the full background builder. Both used the same stage reader and tile
allocator as develop. Each batch ran twice in fresh Java 25 processes,
reversing case order on the second pass. 'Blocks' uses the direct
builder at `a338fe0431`. 'Blocks + strips' adds the row rules. Each
new build ran the jump batch first. I repeated the last comparison
with fresh runs in the opposite order for openings and jumps, starting
with the new code on openings and the control on jumps.

All runs used an isolated Linux
Ryzen 9 9950X and Radeon RX 9070 XT with surfaceless EGL, 320 × 224,
rewind, sound synthesis without a device and a GL finish per update.
Take all level tick resets before the title screen in these
[level suite](../../../guide/contributing/testing.md#run-a-small-sample) batches.

```text
--group openings --only '^scd-(r31a|r41a|r41b|r41c|r41d|r63d|r71c|r71d|r82c|r82d)-open$' --frames 3600 --repeat 2
--group openings --jump --only '^scd-(r41a|r41b|r52a|r62a|r62c|r63d|r71b|r72d|r81b|r81d)-jump$' --frames 3600 --repeat 2
```

| Frames | Median (ms) | Control | Blocks | Blocks + strips | Control 2 | Blocks + strips 2 |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| Direct (44) | Background | 2.81 | 0.81 | 0.90 | 3.03 | 0.87 |
| Direct (44) | Full frame | 32.11 | 30.48 | 32.31 | 33.90 | 32.48 |
| Strips (16) | Background | 4.47 | 4.04 | 1.13 | 4.19 | 1.07 |
| Strips (16) | Full frame | 30.54 | 31.48 | 28.01 | 29.37 | 29.01 |
| All (60) | Background | 3.13 | 1.02 | 0.97 | 3.28 | 0.99 |
| All (60) | Full frame | 31.69 | 30.98 | 31.34 | 31.24 | 31.96 |

The background finished sooner in 58 of 60 matched resets in each
comparison. Its 90th percentile (nearest rank) fell from 5.88 to
3.64 ms, then from 6.23 to 4.07 ms in the repeat. Median time to
paint the frame fell from 7.76 to 4.88 ms and from 7.25 to 5.00 ms.

Every reset still took longer than 1/60 s. The rest of the load
varied. Median simulation thread CPU time during the step rose from
20.31 to 21.79 ms in the first comparison and from 21.36 to 21.47 ms
in the second. The whole frame's 90th percentile rose from 38.11 to
39.00 ms and from 40.12 to 40.47 ms. These runs show a consistent
saving in the background builder. They leave the effect on the
whole frame uncertain.

Each comparison matched 144,000 updates per build on the recorded
game state and rendering counters. This checks the route through
the game. The independent plane comparisons above check the tiles.
