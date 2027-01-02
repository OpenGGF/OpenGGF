# Sprite uploads spread across several rows

On Angel Island Act 1 update 1,994, twelve 8 × 8 tiles changed. They
occupied 768 bytes across rows 2, 3, 22 and 26 of the pattern atlas. The
renderer sent a 2,040 × 200 rectangle, or 408,000 bytes. Three smaller
rectangles sent 10,880 bytes on the same update. Other buffer writes and
the number of draws stayed the same.

## What caused it

The exact tracker holds 256 submitted slots. A large publication can run
past that limit even when only a few pixels changed. The overflow path
kept the bounds of each changed row up to the third row. On the fourth it
switched to the outer rectangle. A separate bounds probe on `26302e7e1c`
identified that behaviour on 476 updates in the Angel Island opening
after the first 600 steps.

`PatternAtlas` now keeps six row bounds per page. For four to six changed
rows it prices one rectangle against every cut into two or three bands.
Each band covers consecutive entries in the sorted list. A gap can cost
extra pixels, but the bands never overlap, so they still fit in the
page-sized staging buffer. The search considers at most 15 partitions.
An extra upload costs 16,384 bytes in the desktop comparison and 30,000
in the existing GLES model. Seven rows and full page refreshes still use
one rectangle. The exact slot path is unchanged.

An earlier build also merged nearby rows when three small spans would
fit. On 181 Angel Island updates it saved one call each but added
1,905,088 bytes in total. The median across those updates of the four-run
median upload time went from 3.62 to 3.97 µs. Three more updates during the
Glowing Sphere run also grew. The final version retains the old decision
for up to three changed rows.

## Results

A local build on `60ab0b9358` included a temporary switch for the old
three-row limit. Each letter of BAAB ran two passes of each opening in
fresh JVMs with Java 25, audio synthesis, rewind and Linux surfaceless EGL
on a Ryzen 9 9950X and a Radeon RX 9070 XT. A used the old limit, B the
six-row tracker. The [level suite](../../../guide/contributing/testing.md#reproducing-a-slow-frame)
ran unpaced under the exclusive measurement guard. No image readback
or Flight Recorder ran during the timed passes.

Each row covers the 3,000 updates after the first 600 of the opening.
Bytes count all texture payloads and buffer writes requested from the
client. Reading them back from a pixel unpack buffer counts separately
in the report and contributes nothing to this total. The counts were
the same on all four runs of each version. Times are medians of the four
per-run statistics.

| Opening | Changed updates | Client MiB | GL upload calls | Median upload time on changed updates, µs | Frame p99, ms |
|---|---:|---:|---:|---:|---:|
| Angel Island 1 | 476 | 208.70 → 28.98 | 13,269 → 14,221 | 22.01 → 5.83 | 2.42 → 2.39 |
| Sandopolis 1 | 111 | 42.11 → 18.48 | 23,148 → 23,370 | 10.99 → 4.00 | 1.67 → 1.57 |
| Glowing Sphere entry and return | 690 | 283.37 → 52.19 | 14,073 → 15,452 | 17.20 → 4.13 | 1.94 → 1.81 |

The Glowing Sphere run includes the return to the level. Of its 690 changes,
689 happened in level play and one on the title card. The same transition
still exceeded 16.67 ms once per run. No warm Angel Island or Sandopolis
frame exceeded that budget on either path.

Across 86,400 timed updates, no frame requested more client bytes with
the final version. The recorded state and draw counts agreed across passes.
Separate image comparisons matched all 10,800 rendered frames, including
warm-up. Tests replay the rectangles against an expected full page for
both desktop and embedded call costs. They exercise both orders of tile
submission, two and three bands and the seven-row fallback. The switch
and bounds probe were removed.

Repeat with `--group openings --only '^s3k-(aiz1|soz1|glowing-sphere)-open$' --repeat 2`.
Compare the payload and call count columns independently. The reduction
in submitted data costs extra calls. These measurements give no estimate
of physical bus bandwidth or device frame rate. The embedded cost model
still needs an on-device comparison.
