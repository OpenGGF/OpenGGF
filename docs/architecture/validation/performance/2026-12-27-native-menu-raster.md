# Native menu raster CPU and allocation

On the locked-on Sonic 3 & Knuckles ROM, the CPU work to draw the Blue
Spheres title fell from 1.069 to 0.487 ms per picture. Competition mode
fell from 1.286 to 0.529 ms. Both allocated 286,736 fewer bytes per draw
on the 128 MiB JVM.

## What changed

A 320 × 224 picture used to look up 143,360 plane words. Reading each
visible tile once per scanline brings that down to 17,920 on aligned
planes, or at most 18,368 with partial tiles at both edges. Each plane
starts afresh on every line so adjacent lines can scroll independently.

I tried expanding both planes into temporary rows on `0ea943f3f3`.
That was faster under C1 but read the right edge of plane A before the
left edge of plane B. A missing tile could mask an earlier error on B
or a visible sprite operator. Two small readers keep the original A, B,
sprite order and still call `Pattern.getPixel` for every sample.

Once the sprite pass finishes, each sprite pixel has one reader. Writing
the composited value back into that slot saves an `int[71680]`. The
picture still takes its own copy and queued draws retain their own RGB
values. The renderer writes one big-endian RGBA word per pixel into its
existing direct buffer, bottom row first.

## Measurement

I ran the original raster from `0ea943f3f3` under a different class name
alongside the change in this commit. Both took the same inputs. Each
pair alternated which version ran first. After four warm-up batches of
24 draws, each version ran ten batches of 48 draws cycling eight inputs.
Packing alone used six times as many iterations. The table shows median
calling-thread CPU milliseconds per draw before / after, measured with
`ThreadMXBean` on a Ryzen 9 9950X, OpenJDK 25.0.5.0.3 and Serial GC.

| Case | 128 MiB | 32 MiB, one CPU | 32 MiB, one CPU, C1 only |
| --- | ---: | ---: | ---: |
| Blue Spheres title (ROM) | 1.069 / 0.487 | 1.384 / 0.553 | 3.101 / 1.773 |
| Competition mode (ROM) | 1.286 / 0.529 | 1.297 / 0.575 | 2.725 / 1.741 |
| Arena selection (ROM) | 1.311 / 0.594 | 1.302 / 0.591 | 2.890 / 1.950 |
| Scrolling banner | 1.381 / 0.671 | 1.348 / 0.648 | 3.043 / 2.026 |
| Transparent high plane A | 1.326 / 0.680 | 1.182 / 0.549 | 3.298 / 2.147 |
| Dense sprites | 1.785 / 1.223 | 1.349 / 0.915 | 4.481 / 2.980 |
| Dense sprites, faded portraits | 2.316 / 1.655 | 1.926 / 1.370 | 5.583 / 3.971 |
| Empty planes, no sprites | 1.030 / 0.443 | 1.034 / 0.423 | 2.648 / 1.557 |
| RGBA packing alone | 0.105 / 0.056 | 0.105 / 0.055 | 0.735 / 0.430 |
| Scrolling composition alone | 1.289 / 0.526 | 1.170 / 0.502 | 2.315 / 1.402 |
| Transparent high plane composition alone | 1.099 / 0.491 | 0.959 / 0.391 | 2.494 / 1.549 |

The generated scenes start with pattern data and sprite entries and
include plane snapshots, sprite admission, composition, RGB conversion
and packing. The banner scrolls the top 64 lines of a 64 × 32 tile plane.
The dense cases use 72 four-by-four sprites. The ROM cases start with
prepared scenes, so Competition also copies its pattern bank. The two
32 MiB runs used one logical CPU. Limiting compilation to C1 adds a
slower execution mode. Each ROM draw saved 286,640 bytes there. All 240
paired batches covering the full draw used less thread CPU. The timings
exclude preparing scenes, other threads, GL calls and presentation.
They don't measure frame rate or phone performance.

## Pixel checks

Each JVM compared all 71,680 indices, RGB values and packed RGBA pixels
on 155 generated pictures and 419 ROM-backed pictures. All matched.
The 299 Blue Spheres frames included the title, results, fades and
perfect clear. The 120 Competition views covered all five menu phases,
including repeated output from the same Time Attack result. Changing
one bit in the packed buffer made the comparison fail as expected.

`TestNativeMenuRaster` exercises partial tiles, non-power-of-two wraps,
independent line scroll, hidden operators, unavailable patterns and
upload byte order. `TestS3kCompetitionMenuPixels` and
`TestBlueSpheresStageDisplay` exercise the real renderer with the local
ROM and surfaceless EGL.
