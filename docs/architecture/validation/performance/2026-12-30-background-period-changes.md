# Background uploads on scroll period changes

A Palmtree Panic run sometimes sent 1.31 MiB of background descriptors to
OpenGL without changing a single tile. This happened when a change to the
scenery's repeat distance invalidated a texture that already covered the
whole map.

## Evidence

The [level suite](../../../guide/contributing/testing.md#reproducing-a-slow-frame)
flagged repeated jumps in buffer bytes. A separate instrumented run kept a
copy of each submitted tile rectangle. At updates 607, 626 and 760 of R11A,
the 1,344 × 256 background had **zero changed descriptors**. The 480 × 256
background in R13C had the same behaviour at 1,310 and 3,358.

Flight Recorder method traces on `da65e03efb` connected these transfers
to `setCurrentBgPeriodWidth`, `setBackgroundTilemapDirty`,
`buildBackgroundTilemapData` and `TilemapTexture.upload`. R12C showed
the same sequence at 955 and 2,594. These are zero-based update numbers.

A wrapped background needs the period to set its image width. A full
background always uses the layout width. The renderer still takes the new
period for scrolling in both cases. The change leaves any pending redraw
intact. A change of window base, wrap mode, band, descriptors, content or a
lost renderer baseline still follows its existing invalidation path.

R32A looked similar, with six identical 1,310,720-byte submissions after
warm-up. On update 601 the call came from a collision edit through
`LevelDirtyRegionDispatcher`. Foreground and background can share a
block. An unchanged image in one recording gives no guarantee about the
next edit, so that path still invalidates.

## Before and after

A temporary switch on `26302e7e1c` plus the level suite selected the original
or conditional invalidation. The timed runs used Java 25 on Linux, a Ryzen 9
9950X, a Radeon RX 9070 XT and surfaceless EGL. Each letter in ABBA ran two
passes of each opening in separate JVMs. A always invalidated on a period
change. B invalidated only for a wrapped background. Right was held for
3,600 steps with synthesis and rewind. The first 600 steps are separate.
The exclusive runner rejected interrupted batches and repeated them. Timed
runs had no method tracing or pixel readback.

| Opening | Affected frames per pass after warm-up | Client bytes avoided per pass | Median frame work on those updates, ms | Whole warm run, median p99, ms |
|---|---:|---:|---:|---:|
| R11A | 3 | 4,128,768 | 5.25 → 0.82 | 2.08 → 2.18 |
| R12C | 2 | 2,752,512 | 7.06 → 0.63 | 1.73 → 1.82 |
| R13C | 2 | 983,040 | 2.19 → 0.56 | 1.61 → 1.75 |

Those seven frames saved 7.5 MiB in all per pass. The same amount disappeared
from the pixel unpack operations that read those buffers. Count it once.
The combined median across the affected observations fell from 5.25 to
0.73 ms of work, from 5.02 to 0.57 ms of game thread CPU and from 1,375.6
to 31.3 KiB allocated. There were also eight avoided submissions during
warm-up across the three openings. All 86,400 measured updates agreed in
observed state and draw counts across the corresponding runs. Neither path
exceeded the 60 Hz budget after warm-up. The whole-run p99 was slightly
higher in all three cases in this comparison. The measured improvement is
specific to the period changes and to the amount of data submitted.

A separate run compared the rendered 320 × 224 pictures using a SHA-256
digest of each pixel array. R11A, R12C, R13C, R32A, Emerald Hill Act 1 and
Angel Island Act 1 matched at all 21,600 updates, including warm-up.
The switch, shadow copies and image checks served the investigation only.

To compare revisions use `--group openings --only '^scd-(r11a|r12c|r13c)-open$' --repeat 2`
in the level suite. Inspect `work_ns`, `render.bg`, `buffer_bytes` and
`unpack_bytes` at the updates above. The byte counts describe API requests.
They cannot measure physical bus traffic or Android performance.
