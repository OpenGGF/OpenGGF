# Hill Top earthquake frames

Hill Top starts with a 512-pixel scrolling window. At the earthquake, the
ceiling has to appear over the foreground, so the renderer needs a full
background. In both recorded acts the game produced a 2 MiB descriptor
image on that update. The upload took under a millisecond in the first
four baseline runs per act. Building the image took 6.08–9.56 ms.

The frame numbers below are zero-based measured updates in the Sonic 2
trace reader. The source row includes setup.

| Act | Frame | Trace row | Camera X | Camera Y |
|---|---:|---:|---|---:|
| 1 | 6,048 | 6,053 | 6,142 → 6,148 | 1,357 |
| 2 | 3,134 | 3,139 | 5,307 → 5,313 | 1,612 |

Separate method traces on `da65e03efb` place
`Sonic2HTZEvents.setEarthquakeActive`,
`LevelTilemapManager.invalidateAllTilemaps` and
`buildBackgroundTilemapData` in those frames. Matching calls by the
rounded time from `jfr print` initially put the event one step early.
The level suite reads the recording timestamps directly.

## What changed

On a full background with ordinary column addressing, every occurrence
of a block describes the same tiles. Expand it once and copy its rows
from the first occurrence. The offsets belong to that one build. A later
edit, restore or new level starts with an empty table. Wrapped windows,
live workspaces, shifted lookups and independent row addressing still
use the column builder. Aquatic Ruin repeats the mountains independently
on wider images.

An earlier prototype tested every chunk for horizontal remapping.
Across three trials the background step still took a median 7.91 ms
in Act 1 and 5.28 ms in Act 2. The level now declares when every column
maps directly. A row provider that makes no declaration keeps the
original path.

## Paired measurements

A developer build on `19f451dd99` used the same frame counters on both paths
and a temporary switch at the decision to reuse blocks. The switch and a
separate byte comparison were removed before delivery. Runs used Java 25,
a Ryzen 9 9950X, a Radeon RX 9070 XT, Linux surfaceless EGL, audio synthesis
and rewind. The probes ran unpaced in fresh JVMs under the exclusive
measurement guard. Samples from interrupted reservations were discarded
and repeated. No Flight Recorder or pixel readback ran during timing.

Each letter ran both traces twice, reversing their order on the second
pass. A used the original column builder and B reused blocks. The two
rounds used ABBA BAAB and BAAB ABBA. This gave 16 observations of each
path per act. Each pair compares the same pass of adjacent A and B
batches. The times are medians in milliseconds.

| Act and measurement | Original | Reuse | Pairs lower with reuse |
|---|---:|---:|---:|
| 1, background section | 8.06 | 2.97 | 15 / 16 |
| 1, game thread CPU | 11.29 | 6.40 | 15 / 16 |
| 1, whole frame | 12.35 | 7.68 | 13 / 16 |
| 2, background section | 8.08 | 2.52 | 16 / 16 |
| 2, game thread CPU | 11.60 | 5.94 | 16 / 16 |
| 2, whole frame | 12.02 | 6.40 | 16 / 16 |

Both Act 1 frames in one B batch exceeded 16.67 ms (24.79 and 40.45 ms).
No A earthquake frame exceeded that limit. The first outlier used 6.87 ms
of game thread CPU. The second spent 6.20 ms in uploads. These data support
a lower typical rebuild cost. They cannot establish that the worst stall
has gone away. Across each trace after 600 frames, median p99 changed from
1.82 to 1.85 ms in Act 1 and from 1.89 to 1.81 ms in Act 2.

The separate byte comparison expanded both complete maps with both builders
and found no differences. Across the 608,512 measured updates, each act
kept one observed state digest, one renderer and one sequence of requested
texture bytes, buffer bytes, pixel-unpack reads and draw counts. The change
saves CPU work. The texture size stays the same.

## Reproduce

Use the [level suite](../../../guide/contributing/testing.md#reproducing-a-slow-frame)
with the verified Sonic 2 image in a fresh worktree for each revision.
Use `--group routes --only '^s2-htz2?$' --repeat 2`. Inspect the two
updates above in the frame CSVs. Compare `render.bg`, `thread_ns`,
`work_ns` and `upload_ns` separately. The timers overlap. For the
event chain repeat with `--jfr` and the three methods above using the
`--method-trace` syntax in the guide.
