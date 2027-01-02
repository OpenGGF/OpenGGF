# Restarting the same Sonic CD stage

A death can load the same program from the disc again. In Collision Chaos
R31A at update 1,033, a separate JFR recording on `e4fea08ab9` showed 2.51 ms
in `CdStageLoader.readStage`. Terrain, rings and object sections made 174 calls
to `CdStageImage.nemesis`, many at the same offsets, taking 4.10 ms in total.
With the change, a second read was unnecessary and the same calls took 0.04 ms.
Some of these calls are nested in the stage load. Do not add nested durations
or use instrumented frames for the comparison below.

## What survives a restart

`SonicCdGame` only reuses the current payload on its own disc. The ISO entry
lookup still checks the live data track, so closing or changing the track
cannot silently turn a reload into a cache hit. Demos keep their own program.
The new level gets a distinct image identity, which tells the object art
provider to replace its mutable patterns. A different payload reads a new
file. Publishing the source and level together keeps them paired if loading
throws.

The reusable parts are the immutable reader and up to 256 KiB of successful
Nemesis output at up to 256 offsets in that file. A miss stores a private
copy when it fits. A hit returns a copy. An oversized stream still decodes.
Keeping a live art provider across deaths would also keep changes to its
tiles. The regression test changes one tile, restarts through the level
manager, checks the original pixel and then changes payload and closes the disc.

## Timed comparison

Both builds used Java 25, Linux, a Ryzen 9 9950X and Radeon RX 9070 XT,
surfaceless EGL at 320 × 224, sound synthesis without a device, rewind
and a GL finish per update. Each workload ran twice in fresh JVMs, with
the second pass in reverse order. The changed build ran the jump batch
first. Times are unpaced frame work, including completion of rendering.
The stage list came from recurring misses in the prior survey. Every
level-to-level reset in those runs is included, regardless of its time.

| Across 60 matched resets | Original | Reuse |
| --- | ---: | ---: |
| Median frame work | 31.69 ms | 27.86 ms |
| 90th percentile, nearest rank | 38.11 ms | 33.01 ms |
| Median update thread CPU in the step | 20.31 ms | 15.93 ms |
| Median step elapsed | 22.42 ms | 17.75 ms |
| Median allocation on that thread | 12.14 MiB | 11.39 MiB |
| Median work over the reset and 12 frames either side | 50.93 ms | 45.96 ms |
| Median work over those neighbours alone | 18.24 ms | 18.26 ms |
| Frames over 1/60 s | 60 | 60 |

All 60 steps used less CPU and allocated less. Four frame times increased,
including R52A jumping at 2,352 (31.07 to 37.92 ms). The median paired
frame saving was 4.47 ms. This still leaves significant art and background
work on the restart frame. These results do not measure display cadence
or phone performance.

At each of 144,000 updates per build the 14 recorded state fields and
draw, upload, texture, unpack and buffer counters matched. In a separate
run, 138 readbacks across R31A, R71C, R52A and R81D matched in dimensions
and ARGB pixels before, during and after changes. The timed samples contain
no readback, method tracing or JFR.

## Repeat

Use [the isolated level suite](../../../guide/contributing/testing.md#run-a-small-sample)
with the local verified USA disc, a fresh output directory per build and
batch, and these selectors.

```text
--group openings --only '^scd-(r31a|r41a|r41b|r41c|r41d|r63d|r71c|r71d|r82c|r82d)-open$' --frames 3600 --repeat 2
--group openings --jump --only '^scd-(r41a|r41b|r52a|r62a|r62c|r63d|r71b|r72d|r81b|r81d)-jump$' --frames 3600 --repeat 2
```

Check every manifest, input, renderer and state digest before comparing
equal case, repeat and frame indices. Select a decrease of `level_tick` in
`LEVEL` before a return to the title. Use `work_ns` for the entire frame,
`step_cpu_ns` for CPU during update and `alloc_kb` for thread allocation.
Repeat diagnostics separately with method tracing on the two methods
named above.
