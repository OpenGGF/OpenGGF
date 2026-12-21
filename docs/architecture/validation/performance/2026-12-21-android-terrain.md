# The cost of scaling level terrain on Android

The Angel Island intro could run at 60 updates per second and still show
24 pictures per second. The two measurements answer different questions.
The [pacing change](https://github.com/OpenGGF/OpenGGF/pull/1027)
(`b149ddb56f`) lets updates share a picture under load. The
[sprite change](https://github.com/OpenGGF/OpenGGF/pull/1029)
(`8fc68e3f6c`) moves first-use work into graphics setup. We kept both
changes constant to measure the recurring cost of a picture.

## Where the time went

On `next` at `7e359afc18`, the 400 × 224 game occupied 1928 × 1080
pixels of a 2280 × 1080 window. The two foreground passes independently
resolved the tile, scroll, priority and palette at display resolution.
Both snapped to the same game pixel as the background. That repeated
the expensive work about 23 times per game pixel.

In a normal trace two buffer uploads occupied 35.61 ms per picture.
To separate waiting for earlier draws from the cost of the upload, we
timed individual submissions between calls to `glFinish` in a separate
run. These are medians in milliseconds for the Angel Island intro.

| Visible pass | 1928 × 1080 | 964 × 540 | Changed path at 1928 × 1080 |
| --- | ---: | ---: | ---: |
| Background scroll | 6.65 | 1.65 | 0.35 |
| Low foreground | 14.62 | 3.44 | 0.65 for both priorities |
| High foreground | 12.09 | 3.36 | Included above |
| Copy to the viewport | — | — | 2.75 |

We kept forced waits and pixel reads out of all throughput runs. Use
the pass timings for attribution only. Summing them does not predict a
whole frame with pipelining, sprites, simulation, sound and the swap.

## Choosing the draw path

- Caching twelve water shader locations eliminated repeated queries.
  The control produced 23.81 pictures/s and caching alone produced 24.03.
- Combining only foreground priorities reached 32.95 pictures/s. An
  early version with a separate 400 × 224 target and a nearest blit
  reached 59.94. All 12 sampled full-window images differed from the
  control. A pixel centre can land exactly on a logical row boundary.
  Matching the plane shaders' top-origin integer quotient and fetching
  one texel fixed all 12 images.
- A first guard required blending to be off. The Android app entered
  with blending on, so every sampled picture took the original path.
  The opaque copy must replace the destination even if the caller used
  alpha blending. The EGL test exercises both entry states.
- An input overlay can drain the queue before the final scene pass.
  Without the matching host flush, Green Hill reached 59.90 pictures/s
  while Angel Island still drew 23.19. The two drains use the same
  target checks as the corresponding change in `b149ddb56f`.

Only adjacent, matching terrain draws on a host-owned OpenGL ES viewport
at least twice the logical size on both axes qualify. When the mask needs
a separate draw, its RGBA8 target temporarily holds colour. Its ordinary
clear and mask pass still run before sprites. Private targets, reversed planes, window
clips, vertical splits and unsupported intervening draws use the original passes.
Sprites, HUD, overlays and touch controls keep their existing viewports.

## The first pass at the title card

The sprite at update 71 and the later title card are separate sources
of delay. In one 1,650-update run with pacing and early sprite setup, app
picture intervals reached 128.5 and 125.9 ms near the card. Logical
terrain cut the worst interval to 53.4 ms, but the card still appeared
at 20.92 pictures/s. A repeat in the opposite order measured 21.21.

Both card orders can flush the level queue early. Use the host admission
checks there too. During active updates 1100–1237, the median draw fell
from 42.84 to 18.48 ms and picture rate rose to 45.04/s. The full run
maintained 60 updates/s and 58.43 pictures/s, with a longest interval
of 26.67 ms. We observed no discarded time or audio underruns in that
run. The card still missed some display refreshes. The full-size card
comparison matched on all 203 updates, and another 85 matched at half
width and height.

Intervals here are between completed app swaps. The short history on
the display compositor only covered the end of this longer sequence.
A direct stage start with the same earlier fixes went from 24.00 to
58.99 pictures/s in the first comparison. Android displayed 24.07 and
57.98 pictures/s over the last 100 records. The 95th percentile of
displayed intervals fell from 67.82 to 22.94 ms.

## How much of the level are we drawing twice?

After the viewport and batching changes in
[#1049](https://github.com/OpenGGF/OpenGGF/pull/1049) (`60af038c7e`),
two launches averaged 53.09 app pictures/s during the card. Of 242
intervals, 219 exceeded 16.67 ms. None exceeded 25 ms. Drawing and
swapping alone averaged 16.77 ms, before 1.83 ms of game updates.
The pacing and startup changes were `b149ddb56f` and `9e18bf49ec`.
The starting terrain revision was `8246cb1477`.

The touch control upload appeared to cost 10.44 ms. Waiting for each
draw separately reduced it to 0.10 ms. Reusing the buffer moved most
of the wait to the swap. We held a picture still and timed complete
draws in random order, finishing each before starting the next.
Across 40 blocks at update 1140, omitting the sprite mask saved a
median 1.22 ms and changed 1,360 pixels. A framebuffer blit saved
1.19 ms and changed 4,150 pixels.

Where the mask and colour use the same tiles, keep the priority
and palette line in the alpha channel. Foreground colour replaces
the background. The maximum of both priority codes keeps the same
occlusion as the separate draws, even for a high background behind
a low foreground. A short pass expands the codes into the ordinary
sprite mask before special effects add their own coverage. Separate
draws still handle intervening overlays, scenery excluded from the
mask, and shimmer that displaces the visible foreground alone.

The final copy can also avoid integer division at every screen
pixel. Round to a nearby row boundary and compare in the original
units. On an exact boundary, select the lower row in bottom-origin
coordinates. That keeps the same top-origin rule when the division
rounds either way. The ES level draw keeps both colour clears and
the sprite stencil. It has no use for a window depth clear.

We also found a CPU cost in both `develop` (`2dff5f5319`) and
`next` (`7e359afc18`). When the camera held at a bound in Native
widescreen, the row loop requested a defensive copy of the whole
scroll raster for every row. It now edits one private copy.

In separate allocation runs during the hold, the ART counters attributed
207,469 bytes per sample to this section over 89 samples. After the change
they attributed 1,781 bytes over 92 samples. Counters advance in chunks
and include other threads. The median time inside the section fell from
0.062 to 0.004 ms. The copying explains heap pressure but accounts for
little of the missing frame time.

The first two pairs tested the new terrain passes before that change.
They averaged 54.86 displayed pictures/s before and 54.68 after. The
count of gaps over 25 ms fell from 19/198 to 13/201, including a
133.95 ms display gap. The request for update 1125 arrived 17.77 ms
after the previous one. Its buffer took another 120.65 ms to become
ready. The next draw waited during the same interval. These times
overlap. All 997 paired window images matched. This test alone showed
no sustained speedup during the card.

## How often does the display still miss?

We tested the combined changes again with the new scroll copy and mask
checks. The control combined the same four revisions listed above.
The updated build changed only the terrain branch. The Git trees for
`src/main` were `c331e23b03` and `ad8a03f680` respectively. Each of two
blocks ran control, updated, updated, control. Each entry used two fresh
processes. One ran the full opening and one stopped during the card to
capture the short display history. All used the same 400 × 224 field,
1928 × 1080 viewport, Auto pacing, sound, touch controls and rewind.

| Measurement | Control | Updated |
| --- | ---: | ---: |
| Displayed pictures/s, mean of four launches | 56.85 | 59.39 |
| Individual display rates in launch order | 56.88, 57.12, 56.68, 56.72 | 59.33, 58.35, 60.05, 59.83 |
| Display gaps over 25 ms | 22 / 409 | 4 / 429 |
| First over 25 ms at desired time / ready / display | 0 / 9 / 13 | 0 / 2 / 2 |
| Longest display gap | 38.06 ms | 36.03 ms |
| Game updates/s during the full card | 59.95 | 60.05 |
| App pictures/s during the full card | 56.23 | 56.87 |
| Mean collections over the 1,650-update opening | 15.75 | 3.75 |
| Mean allocation per update over the opening | 216.3 KiB | 52.6 KiB |

All four display pairs improved. The stages above refer to the same
presentations, so each gap counts once. Every submission between the
matched endpoints appeared in the display history. Two updated launches
had no long gaps. The other two still missed refreshes.

The uninterrupted launches varied more. One updated run fell to 49.54
app pictures/s, with eight gaps over 25 ms and a peak of 54.03 ms.
The other three reached 59.51, 58.42 and 60.01. The slow run stays
in the table. In the host samples bracketing its card, Linux read
454 MiB back from swap, compared with 2.9–41.9 MiB in the other seven
full runs. The counters include other host processes. They cannot tell
us why any particular frame ran long. No launch discarded simulation
time or added audio underruns during its measurement window.

With fixed updates and readbacks on separate launches, all 997 pairs
of full-window RGBA hashes matched. Those comparisons cover 203 card
pictures at each of three resolutions (2280 × 1080, 1520 × 720 and
1140 × 540), 91 pictures around the first sprite and 99 each from
Angel Island, Emerald Hill and Green Hill gameplay.

In a separate experiment, reusing the control buffer and tracking
blend state brought the median draw from 11.68 to 1.02 ms, but the
swap grew from 3.23 to 14.22 ms. The display had 9 long gaps in 207
intervals, against 1 in 215 with the original upload. These figures
average two launch medians for each build. We kept the original upload.
Asking for swap interval zero also failed to reduce the gaps. The EGL
configuration advertised a minimum of one.

## A moving camera and a priority replay

With Right held after 105 active updates, the camera moved from X 4895
to 6549 on Angel Island and from 0 to 599 on Green Hill. Stock next
rendered 22.35 and 24.73 pictures/s respectively. With the earlier fixes
and logical terrain, those runs reached 57.41 and 59.64.

Hydrocity still drew only 18.02 pictures/s while updating 60 times/s.
Its waterfall belongs above low foreground and below high foreground.
Combining those two foreground draws would hide part of it. Let a
compatible captured tile replay join the logical pass and keep the two
priorities separate. Leave its command leased until its ordinary queue
slot, so reuse and failure unwinding still have one owner.

An independent pair of 366-update launches on the same route measured
18.14 pictures/s before the replay change and 55.77 after. The median draw
fell from 49.7 to 13.7 ms. Both runs maintained 60 updates/s. Android
presented 18.16 and 56.70 pictures/s over the last 100 records. With
the renderer change alone we got 56.63 pictures/s, but also discarded
377 ms and counted 65 audio underruns. Both counters stayed at zero with
the earlier fixes over the same window. We also measured starts before
the movement window to separate first-use stalls from sustained cost.

Full-window comparisons use a separate launch, one update per picture
and fixed touch opacity. We hash RGBA before swap and compare the same
active updates. The waterfall matched in 143 comparisons with the other
two fixes held constant and in 143 against stock. The standalone branch
also matched 85 moving Angel Island frames and 70 half-size Hydrocity
frames. The surfaceless test checks the visible pixels, mask bytes,
blending, an unsupported overlay and reuse of the priority replay.

The waterfall and the water surface have separate costs. Starting before
the water surface appeared caught an 89 ms interval near active update
105. A synchronous trace attributed 67.18 ms to the first of 48 immediate
water tiles. A second launch reproduced it at 65.98 ms. With ordinary
submission, the following buffer upload absorbed the wait.

I rejected a probe that submitted the 48 tiles as one priority batch.
It still took 59.94 ms on first use. The later 143 waterfall comparisons
all matched, but 19 earlier pictures differed at each of 2280 × 1080 and
1140 × 540, starting at update 110. Include the entrance to the water
as well as the steady section when checking a change to this shader.

## Measuring a device

These stress tests used a KVM Android 12 API 31 x86-64 emulator, two
guest CPUs, 2 GiB of guest RAM, six host logical CPUs and SwiftShader.
Each timed run held an exclusive `agent-run` reservation. The app used
16:9 Fit with sound, touch controls and rewind enabled, interpolation off,
and automatic pacing. Each launch used a verified cartridge in memory.
We started timing after 110 active updates in the intro, 151 for a direct
Angel Island start and 150 in the other two games. We measured the
changes in service and swap counts between the same iteration endpoints.

For an independent measurement, keep the game visible and run
`python3 tools/android/surface_timing.py --serial DEVICE` on the host.
Pass `--package` to select a build other than `com.openggf.android.dev`.
The tool needs a device that exposes SurfaceFlinger layer latency. It uses
the actual presentation column, drops pending entries and counts identical
timestamps once. The rolling history can miss an earlier hitch. Repeat
on the same level and display settings, reversing build order.

For a short event, save the layer dump as soon as the event ends.
Use `--input DUMP --window-ns START END` with the two device monotonic
times for that launch. The tool rejects windows extending outside the
last continuous history. For the visible card, use the first completed
swaps at or after updates 1106 and 1215. Including entry and exit in
the app comparison gives a longer window, updates 1100–1237.
Record the actual viewport. Both a clean install at 320 × 224 and a
saved launch at 400 × 224 reported the same 16:9 preset in the probe.

Add `--stages` to check where a long gap first appeared. For each pair
of presentations more than 25 ms apart, compare the desired timestamps,
then the times the buffers were ready, then the presentation times.
Shared presentations and missing or inconsistent fence times leave
the cause uncertain. A desired timestamp can be set by the application.
Do not assume it is a swap time. For the default Android host we checked
that each desired time fell within the corresponding app iteration.
The standalone tool agreed with the matched trace on all 54 long gaps
across 1,243 intervals in three four-launch comparisons.

The two foreground passes also exist on `develop` at `c00ce10ecd`.
That revision has no Android host. The emulator establishes a scaling
cost and does not establish which change affected a specific phone.
