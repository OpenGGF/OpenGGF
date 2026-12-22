# Angel Island title card on Android

The display rate during the card rose from 38.4 to 52.2 fps on the
constrained Android 12 emulator. The game continued at 60 updates per
second. Drawing and swapping still took 16.77 ms per picture on average,
leaving too little time for a steady 60 fps.

A whole-intro average hid the drop. The first run averaged 57.7 fps
while the title card ran at 43.3 fps.
The app submitted 59.9 pictures per second before the card and 59.4 after it.

## What cost time

The level drains its draw queue before putting the card under the HUD. That
flush consumes the viewport recorded for the level. The card uses its own
screen coordinates. The HUD could no longer tell whether
the host owned the target. Each native sprite pass saved and restored the
full caller state, including queries that can wait on earlier GPU work.

The level now records the current viewport again after the underlay. The
host checks both framebuffer bindings at the next flush. The card retains
its screen projection. A private target or a scene pass retains its existing
state protection. In separate diagnostic runs over 426 updates, scalar
integer queries fell from 7,952 to 952 and vector queries from 400 to zero.
Restoring the viewport alone moved the card from 42.1 to 47.5 fps in the paired run.
That accounted for only part of the drop.

One steady card used 342 tile instances. Building the geometry took about
0.04 ms. Waiting for each draw to finish in a separate probe put the card
at 3.48 ms. Removing the entire card draw while keeping the original pass
order still left the scene below 49 fps. Reusing upload buffers alone moved
much of the wait to swap. Looking only at time inside the draw function
would have overstated its benefit.

## What changed

The red banner reuses a solid mapping piece. When every uploaded texel in a
piece has the same palette index, one rectangle uses the original texture
and palette. The steady card went from 342 tiles to 132 in the
diagnostic build. Unconfirmed uploads, modified aliases, clipped banks and
replacement art with detail keep the original tile path. Flipped pieces
and live palette changes still use their own mapping and colours.

When OpenGL ES reports SwiftShader, the renderer submits each batch as
a list of triangles. The triangles have the same winding, UVs and order as the
individual strips. They keep the same shaders, palette lookup, water and
priority rules. One reusable staging buffer handles up to 512 tiles at a
time. The other ES drivers keep their [fixed-offset instance uploads](2026-12-15-android-instance-uploads.md).
Desktop GL keeps its instance stream. No clock, frame cap, resolution or
gameplay rule changed.

The existing fallback batch brought a 69.9 ms first-use stall. Prewarming
it removed the spike but would add another startup draw. A separate colour
pass needed its own warmup and changed the order of batch flushes for a
small gain in one run. Merging touch-control geometry failed to improve
either comparison. The selected path keeps the original controls and uses
the same sprite program on both sides of the card transition. Changing
how the background pass reads its blend state reached 55.3 fps against
54.6 and 55.2 in the unchanged runs. Omitting that check reached 51.1.
That left no clear reason to change how the pass restores blend state.

## Measurement

The comparison starts at `next` revision `7e359afc18` with the preceding
Android changes applied together (`b149ddb56f`, `9e18bf49ec`, `8246cb1477`).
Both sides run the normal Android host and automatic pacing with sound and
touch controls enabled. The test uses a verified locked-on S3&K cartridge,
Android 12 API 31 x86-64 on KVM, two guest vCPUs, 2 GiB of guest RAM and
SwiftShader at 2280 × 1080. Each emulator session ran under
`agent-run --exclusive` on the same six host CPUs. This stresses software
rendering. It does not predict timings on a Galaxy S10 GPU.

Count completed swaps between the first and last measured pictures inside
each range of level updates. The first visible tiles arrived at update 1106
and the last around 1235. Include the immediate entry and exit in the card
window. Use [level_window.py](../../../../tools/performance/level_window.py)
with a complete host CSV for each launch.

```sh
python3 tools/performance/level_window.py --first 1100 --last 1237 before.csv after.csv
```

The final run order was control, candidate, candidate, control. Each
launch used a fresh app process. The two controls submitted 37.2 and
37.5 fps during the card. The two candidates submitted 53.2 and 53.0.
The control varied across emulator sessions, so compare each change
against the control from the same session.

Each cell is the mean of 2 launches per build. The p95 columns average the
95th-percentile picture intervals measured separately in each launch.

| Window | Before (fps) | With fix (fps) | Before p95 (ms) | With fix p95 (ms) |
|---|---:|---:|---:|---:|
| Before card, 950–1090 | 55.85 | 59.16 | 21.60 | 20.23 |
| During card, 1100–1237 | 37.38 | 53.09 | 32.91 | 22.31 |
| After card, 1240–1380 | 54.20 | 56.81 | 23.21 | 21.00 |
| On display during card | 38.44 | 52.16 | 39.97 | 34.21 |

The app averaged 26.76 ms per picture in the card window before the fix
and 18.84 ms after it. Drawing and swapping together accounted for 24.20
and 16.77 ms. Intervals longer than 25 ms fell from 111 of 170 to zero
of 242. The game still advanced at about 60 updates per second in both
builds. Both builds kept all wall time and reported no audio frames lost during the card.

A 60 Hz frame has 16.67 ms for the entire iteration. Drawing and swapping
alone still use that budget on this emulator. The earlier first-sprite
hitch did not recur. In the two candidate launches, the worst intervals
over updates 54–102 were 21.2 and 25.4 ms.

A separate launch stops while the card is still visible. One 65-record
sample extended back to update 1105, just before the first visible tiles.
For both builds, count SurfaceFlinger presentations between the first
completed swaps at or after updates 1106 and 1215. Check the last 48
presentations inside each window separately. Those smaller samples gave
38.3 and 52.8 fps. A presentation can lag submission by one or more frames.

The display rates varied from 34.2 to 42.7 fps on the control and 51.6
to 52.7 on the candidate. Two launches per build establish the result
for these runs. They do not establish a hardware limit.

Separate runs with exact pacing, fixed touch opacity and readback before
swap compared SHA-256 hashes of the full RGBA buffer. All 609 card
comparisons matched across 2280 × 1080, 1520 × 720 and 1140 × 540. The
earlier Angel Island intro plus direct Green Hill, Emerald Hill and Angel
Island gameplay brought the total to 997 matches. Readback runs are
excluded from the timing results.
