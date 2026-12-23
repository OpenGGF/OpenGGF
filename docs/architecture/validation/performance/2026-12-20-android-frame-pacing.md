# Android frame pacing under load

A slow draw could slow the game and the supply of audio together. On a
60 Hz host, a 2 ms update followed by a 23 ms draw left 0.9 running at
40 updates per second. With the same costs and both controls on Auto,
the live clock can now run 60 updates and draw about 38 pictures per
second. The gaps between pictures are still visible.

On a two-CPU Android 12 emulator with software graphics, Green Hill
went from 23.58 to 60.09 updates per second with about 23 pictures
per second on both builds. The Sonic 2 title went from 18.75 to 29.90
pictures per second. Both sides include the 20 December rendering
changes. In [these trials](#after-the-20-december-android-rendering-merge)
the game kept time more reliably. Some pictures took longer. The cause
of missed draws on a physical Galaxy S10 remains open.

## What changed

We compared the parent `9a3681816e` with `d79870b9e1` (2 December), then
repeated the same clock inputs against `develop` at `e7cf395d30` and
`next` at `43d1c48ca0`. The change in `d79870b9e1` made full-rate
presentation strict. Once two services were due it admitted one and dropped the rest
of the elapsed time. With interpolation off, all 1,521 measured timelines
on that revision matched `next`. The interpolation fallback in
`677a581f2c` helps when optional redraws are expensive. It has no optional
pictures to shed on a 60 Hz display running NTSC with interpolation off.

The first Android port reached `next` later, in `ad8b5bd227`. This timing
rule can amplify a render regression, but cannot date a slowdown on a
particular phone. The December import also changed [Android instance
uploads](2026-12-15-android-instance-uploads.md). OpenGL ES returned to
fixed offsets in `085267e1c6`.

The [Auto recovery policy](../../designs/2026-10-31-live-frame-pacing-design.md#automatic-recovery)
shares the next window picture across due services. A 50 ms gap at
60 Hz can leave three updates due. All three still read input and run
the normal update, audio and rewind owners before the window draws.
Video capture, stepping, screenshots and reverse selections retain their
individual pictures. A numeric cap at the region rate or Exact pacing
retains strict delivery on a sufficiently fast display.

In S3&K, `VInt_0_Main` (sonic3k.asm:591-606) counts lag separately from
the ordinary `LevelLoop` (sonic3k.asm:7916-7931). That loop waits for
VSync, advances the level counter and processes the world. Each live
service still reaches [GameLoop](../../../../src/main/java/com/openggf/GameLoop.java)
through its normal presentation entry. The [gameplay pacing code](../../../../src/main/java/com/openggf/GameLoopGameplayPacing.java)
and level admission decide how much gameplay runs. A service can still
hold the world. The host scheduler never writes to the game's lag
counter, advances a ROM clock directly or supplies trace timing.

## Repeat the clock comparison

Use Java 25. Compile the checkout first with
`python3 tools/testing/maven_queue.py -Dmse=off compile`. Use the same
[probe source](../../../../tools/performance/LiveFramePacingProbe.java)
for each revision and put its classes in a separate output directory.
On Linux, with `PROBE` set to that source file and `RUN` to a fresh
scratch directory, run these commands from each prebuilt checkout.

```sh
javac -proc:none -cp target/classes -d "$RUN/classes" "$PROBE"
agent-run --exclusive --cores 3 --mem 320M --est 4s --label "Live frame pacing" -- \
  java -XX:ActiveProcessorCount=3 -Djava.io.tmpdir="$RUN" \
  -cp "$RUN/classes:target/classes" com.openggf.LiveFramePacingProbe > "$RUN/clock.csv"
```

The driver supplies costs to the production clock. It measures five
simulated seconds of warm-up followed by twenty seconds per case. A
blocking swap returns at the next refresh after submission, respecting
the nominated interval. The 59 Hz report uses a 60,000/1,001 Hz panel.
A delayed wake adds 340 µs to a requested wait. Each display configuration
gets steady draws, a single delay, a delay twice per second, a five-second
burst, expensive updates and an interpolation workload. The 53 configurations
include explicit rates, slower panels, PAL, NTSC and unregulated audio.
The 2,067 rows per build describe scheduling behaviour under imposed costs.
They do not measure a phone's rendering speed.

## Clock results

Each result gives updates per second followed by window pictures per
second. NTSC, 60 Hz display, both controls on Auto, regulated speaker
and interpolation off. The normal update takes 2 ms.

| Work per picture | Swap | develop | next | Revised Auto |
| --- | --- | ---: | ---: | ---: |
| 6 ms draw | Immediate | 60 / 60 | 60 / 60 | 60 / 60 |
| 23 ms draw | Immediate | 59.99 / 38.26 | 40 / 40 | 59.99 / 38.26 |
| 48 ms draw | Immediate | 60 / 18.33 | 20 / 20 | 60 / 18.33 |
| 15 ms draw | Blocking | 60 / 30 | 30 / 30 | 60 / 30 |
| 28 ms draw | Blocking | 60 / 20 | 30 / 30 | 60 / 30 |
| 6 ms draw plus 42 ms twice a second | Blocking | 54.15 / 54.15 | 54.15 / 54.15 | 60 / 54.15 |
| 14 ms update and 5 ms draw | Blocking | 60 / 20 | 30 / 30 | 60 / 30 |
| 25 ms update and 5 ms draw | Blocking | 34.29 / 8.57 | 30 / 30 | 30 / 30 |

In the 23 ms draw case, the old 0.9 clock discarded 6.67 seconds of
the 20-second interval. Sharing the window picture recovered the lost
time. The 95th percentile picture gap rose from 25 to 27 ms. A 260 ms
stall still resets the clock.

We tried simply restoring the earlier catch-up loop. With a 25 ms update
and a blocking swap, its 95th percentile gap between pictures reached
117 ms. The new guard stops adding work when the updates already took
one region period. It leaves that case at 33 ms. Checking the deadline
again after a quick update also matters. At 28 ms per draw, a swap can
return just before another update falls due. Spending that deadline
before the next draw raised the picture rate from 20 to 30 per second.

## Android 12 checks

These were local diagnostic builds of the actual Android host. All timings
ran under `agent-run --exclusive`. We used KVM, the AOSP API 31 x86-64 image,
two virtual CPUs, 2 GiB of guest memory and a 2280 × 1080 landscape window.
Six host CPUs were available to the emulator. The game used 16:9 Fit,
no display shader, no mods, interpolation off, live rewind on and the
Android speaker path. The first runs muted host audio. The final pair used the emulator’s WAV
output with its microphone disabled. These runs show how
the application handles pressure. They do not reproduce Samsung's
firmware, ARM cores, mobile GPU driver or thermal limits.

The app ran the normal game loop with a verified cartridge in memory,
after bypassing startup menus. Each case started a new process. We
recorded the engine's monotonic timestamps, update and swap counts, GL
errors, audio playback position, underruns and ART collection counters.
Rates use differences between the first and last measured iteration
ends, after warm-up. A picture here means a completed swap. Its actual
scanout and touch-to-display latency were not measured.

### Where the time went

A separate instrumented run used SwiftShader. The table shows mean
elapsed milliseconds inside the named calls per picture, including any
wait for earlier GPU work. Nested calls overlap.

| Scene | Draw | Buffer uploads¹ | Draw at 1140 × 540 |
| --- | ---: | ---: | ---: |
| S1 Green Hill | 40.23 | 30.35 | 15.92 |
| S2 active title | 54.10 | 48.60 | 56.96 |
| S3&K Angel Island intro | 41.02 | 15.69 | 20.77 |
| S2 Emerald Hill | 38.42 | 29.34 | — |
| S3&K Angel Island | 43.20 | 22.11 | — |

¹ Time inside `glBufferData`. Green Hill made three calls per frame.
Of 1,280 samples of the game thread, 859 caught the instanced uploader
inside that call. The title averaged 163 calls. The curved part of the
logo alone took 39.69 ms to draw. Reducing pixel count helped Green Hill
and the Angel Island intro. The logo still drew the same number of
narrow strips. A long GL call can include a wait for previously queued
work, so these timings cannot isolate the cost of copying vertex data.

### The Angel Island intro hitch

The intro had a repeatable stall on update 71. We timed the individual
GL calls and kept the last twelve graphics submissions. With ordinary
submissions the slowest call was a read of the renderbuffer binding
in `NativeSpriteOwnership`. It took 82.8 ms, or 78.6 ms with stack
sampling. The preceding command drew a single instance.

In a separate process we waited for completion after each draw, clear and
blit. The stall moved to that same instance in
`InstancedPatternRenderer.InstancedBatchCommand.executeLeased`. It took
78.1 ms at 2280 × 1080 and 77.8 ms at 1140 × 540. The state read was
waiting for earlier work. These diagnostic waits change throughput.
The result is consistent with first-use work in SwiftShader, but it
does not identify shader compilation or reproduce a Samsung driver.
No extra GL waits run in the patch.

### The input overlay drains the scene queue early

The S3&K input overlay renders after the level, even when it has nothing
to draw. The scene queue was already empty when the engine tried to use
its guarded window path. We compared both flushes in one diagnostic APK,
then repeated in reverse order on the same SwiftShader boot.

| Scene | Calls to `glGetInteger` per picture | Pictures/s in pass 1 | Pictures/s in pass 2 |
| --- | ---: | ---: | ---: |
| Angel Island intro | 80 → 6 | 23.51 → 24.09 | 24.16 → 24.92 |
| Angel Island | 116 → 6 | 22.60 → 24.61 | 22.58 → 24.66 |

The two paths matched in all 124 pre-overlay images on the 1140 × 540
surface. The intro stall still took 115–120 ms. The change helps ordinary
pictures. It does not remove the first long draw. Both flush sites now
use the existing scene admission checks. A foreign projection, framebuffer
or stencil still takes the caller-preserving path.

### Before and after the 15 December merge

We also ran complete Android revisions on the same SwiftShader boot.
The middle build includes the Android compatibility follow-up to the
merge and the concurrent launcher icon change. It immediately precedes
the ES upload change in `085267e1c6`. The service rate and picture rate
were equal in each of these trials.

| Scene | Before, `c52446db1f` | After, `9320d31cad` | Stock, `43d1c48ca0` |
| --- | ---: | ---: | ---: |
| Green Hill | 24.16 | 24.75 | 24.89 |
| Emerald Hill | 24.66 | 24.81 | 24.97 |
| Angel Island | 23.20 | 22.87 | 22.67 |
| Angel Island intro | 24.45 | 24.16 | 24.09 |
| S2 title | 20.39 | 22.71 | 20.23 |

The slowdown was present before the merge. Across that merge the largest
change in either direction in the four level trials was 0.59 updates
per second. The longest Angel Island intro iteration was service 71 in
all three builds, taking 121, 117 and 118 ms respectively. The title
shifted work from drawing to waiting at swap in the middle build.
On the accelerated boot, all 15 scene and build combinations ran within
0.1 updates and pictures per second of 60.
These samples cannot exclude a regression on a particular mobile driver.

### Comparing clocks in one Android app

Since `develop` lacked an Android host, we also tested its two service
clock classes in the same 0.9 APK. The adapter added a surface-loss reset
and returned zero for two unavailable diagnostic counters. On a single
SwiftShader boot we installed each build in turn, requested ART speed
compilation and reversed the scene order for the middle build.

| Scene | 0.8 clock adapter | Stock 0.9 | Early recovery change |
| --- | ---: | ---: | ---: |
| Green Hill | 60.20 / 24.57 | 24.39 / 24.39 | 60.02 / 21.95 |
| Emerald Hill | 59.97 / 23.85 | 21.87 / 21.87 | 60.09 / 24.45 |
| Angel Island | 59.97 / 21.93 | 22.06 / 22.06 | 60.04 / 21.56 |
| Angel Island intro | 59.93 / 23.09 | 23.81 / 23.81 | 58.91 / 21.72 |
| S2 title | 59.93 / 17.54 | 20.11 / 20.11 | 59.86 / 20.28 |

Each cell gives updates per second followed by pictures per second.
The early build still used the original logo draws. Four speaker
cursor deltas in this control were stationary or inconsistent with
the amount of audio generated. We excluded this comparison from
speaker conclusions.

Another boot used the original 0.9 clock in Green Hill. Changing only
the cap to 30 FPS gave 59.96 updates and 21.73 pictures per second.
On Auto the same build ran at 22.48 of each. Turning off either rewind
or audio alone left the game near 23 updates per second.

### Sonic 2 logo

The occlusion pass draws the bottom of the emblem again after drawing
the characters. It used 160 two-pixel strips. Adjacent strips at the
same height in one tile column submit the same tiles. Their projected
scissors can be joined into 60 runs. Scaling a wider rectangle directly
can change one pixel at the right edge on a fractional viewport.

On a separate boot, changing only this pass took the active title
from 16.39 to 28.40 pictures per second. The 95th percentile gap fell
from 79.0 to 40.9 ms. At 1140 × 540 the rates were 18.73 and 31.18.
The clock was still strict in both builds.

An early Linux ES check compared 3,332 complete images across 320 × 224,
400 × 224, 735 × 312, 857 × 480 and 1929 × 1080. All five paired
SHA-256 streams matched, including the entrance and sampled active
frames. The active title averaged 164.4 instanced draws before the
change and 64.4 after it. Two passes without the GL observer or pixel
reads reduced median elapsed time from 0.357 to 0.271 ms and from
0.346 to 0.235 ms at 400 × 224.

We rejected a faster version that shared the clip across neighbouring
tile columns. The first attempt failed at four of seven Linux sizes.
Requiring both clips to reach the projected tile edge then passed all
5,963 Linux ES pictures at nine sizes. The full Android window still
differed. On update 67 we measured 16,788 changed pixels at 2280 × 1080,
and 4,198 at 1140 × 540. The difference began at update 56 when the
emblem appeared. The title reported a 320-wide projection inside a
1928-pixel viewport on the large surface.

In a single diagnostic APK, the cross-column rule changed 64 of 119
Android title pictures. Limiting joins to identical tile columns matched
all 119. The regression test now compares the full scissor applied to
each column, including the parts beyond its projected edge.

A second difference came from the idle fade of the touch controls. The
opacity depends on wall time. Even repeating the original renderer would
have used a different opacity on 65 of 344 pictures. With opacity held
constant, the stock repeat and the selected drawing paths matched in
all 344 comparisons, both before the overlay and just before swap.
Timing tests and the application keep the normal fade.

With the final source, 7,192 whole pictures matched across eleven Linux
ES viewport sizes. The active title averaged 64.4 instanced draws at
400 × 224, 964 × 540 and 1929 × 1080 against 164.4 on stock. At 400 × 224
the median render call fell from 0.380 to 0.225 ms. The reverse order
gave 0.390 and 0.237 ms. At 1929 × 1080 the two pairs were 0.400 to
0.251 ms and 0.392 to 0.266 ms. These are submission times on the host.

### Changing just the uploader

We substituted the renderer from `9320d31cad`, the current ES renderer
and a trial using `glBufferSubData` at a fixed offset. The Angel Island
intro ran at 23.91, 24.04 and 23.57 pictures per second respectively.
On the title the fixed subdata trial cut median draw time from 46.7 to
9.2 ms but increased median swap time from 0.7 to 39.3 ms. Throughput
fell from 20.68 to 18.98 pictures per second. The imported renderer
also spent 33.7 ms at swap and ran at 22.79 pictures per second. This
emulator does not reproduce a consistent regression from that import.
The patch keeps the current ES upload path.

## Combined results

### First paired build

The first paired run used 2280 × 1080 and SwiftShader. Rates give
updates followed by completed swaps per second. The last two columns
show the 95th percentile of the gaps between swaps in milliseconds.

| Scene | Stock 0.9 | With recovery and logo change | Stock gap | Revised gap |
| --- | ---: | ---: | ---: | ---: |
| Green Hill | 24.16 / 24.16 | 60.11 / 24.00 | 46.5 | 46.1 |
| Emerald Hill | 24.88 / 24.88 | 60.03 / 24.57 | 44.1 | 44.0 |
| Angel Island | 22.41 / 22.41 | 60.06 / 21.94 | 48.3 | 48.9 |
| Angel Island intro | 22.22 / 22.22 | 58.84 / 22.94 | 52.3 | 46.6 |
| S2 title | 16.91 / 16.91 | 59.95 / 32.17 | 81.0 | 35.6 |

In the intro one draw took 113.9 ms. The whole iteration took 120.1 ms.
The following batch recovered four services and dropped another 59.5 ms.
This explains most of the shortfall in that run. With 1140 × 540 output
we injected nine 42 ms waits in Green Hill, one every 30 updates. Median
gaps across the waits were 59.8 and 59.1 ms. Eight had a following picture.
It advanced one update each time on stock and three or four with recovery.
The clock discarded 383 ms across those eight returns on stock and none
with recovery.

On a fresh boot we ran the revised APK first. The rates in Green Hill
were 59.98 updates and 24.27 pictures per second against 24.66 of each
on stock. The S2 title ran at 60.06 updates and 31.97 pictures against
20.57 of each. The S1 and S3&K titles reached 60 updates per second
to the nearest hertz but drew fewer pictures, 37.1 against 40.8 and
29.7 against 31.5. A second Angel Island intro lost 59.4 ms. The long
draw appeared near service 71 with both clocks, on both boots. The
accelerated emulator did not reproduce a comparable stall there.

The first hardware control kept the logo unchanged and used the scheduler
prototype. The guest used ANGLE on a desktop Radeon RX 9070 XT. Green
Hill, the Angel Island intro and the S2 title all ran at 60 updates and
60 pictures per second to the nearest hertz on both builds. With 18 ms
added to each Green Hill draw, the original ran at 47.01 updates and the
new clock at 59.89. Both drew about 47 pictures per second. In a separate
run each build saw ten 42 ms hitches. At the nine with a following picture,
the old clock discarded 254 ms in total and the prototype discarded none.

We then repeated the accelerated test with the combined patch installed
first. Adding 18 ms per draw gave 47.37 and 59.89 updates per second,
with 47.37 and 47.27 pictures. Green Hill had twenty 42 ms hitches and
Angel Island had fifteen. Immediately after those swaps the stock clock
discarded 584.7 and 504.1 ms. Auto recovery discarded none. The visible
delay remained. In Angel Island the median gap across the hitch went
from 58.9 to 55.9 ms and the next picture advanced three updates. The
separate Exact control lost 285 ms on both builds over ten hitches.

### Before the 20 December Android rendering merge

We rebuilt both sides from `eb9e8c7353`, including the same Android
screen setup. We tested the final drift rule, within-column logo joins
and pre-overlay flush together. The software run installed stock first.
The accelerated run reversed the order. Each used a private WAV device
with guest microphone input disabled.

| Software graphics | Stock updates/s | Patched updates/s | Stock pictures/s | Patched pictures/s | p95 gap in ms |
| --- | ---: | ---: | ---: | ---: | ---: |
| Green Hill | 22.42 | 60.02 | 22.42 | 23.49 | 51.3 → 45.8 |
| Emerald Hill | 23.95 | 59.93 | 23.95 | 23.78 | 45.6 → 44.8 |
| Angel Island | 21.83 | 60.18 | 21.83 | 22.31 | 49.4 → 49.3 |
| Angel Island intro | 22.60 | 58.94 | 22.60 | 23.25 | 49.6 → 46.0 |
| S2 title | 18.21 | 59.98 | 18.21 | 29.50 | 64.3 → 39.3 |

The long intro iteration took 133.2 ms on stock and 129.9 ms on the patch.
Four updates followed the slow draw. The remaining loss was 63.4 ms.
SurfaceFlinger also showed a title gain, from 18.40 to 29.09 pictures
per second. In Green Hill it sampled 22.99 and 23.48. The game advances
at the correct speed while the picture still changes about 23 times per
second. The compositor's short history also showed some worse intervals.
At half resolution with 42 ms hitches, the p95 gap grew from 40.9 to 49.7 ms.

The seven timed software cases included two at 1140 × 540. We counted
1,442 Android underruns over 64.57 seconds on stock and five in 25.88
seconds with the patch. This gives 22.33 and 0.19 per second. The tests
count game updates, so the slower clock runs longer.

With accelerated graphics, all three regular workloads on both builds
came within 0.3 updates and pictures per second of 60. Adding 18 ms to
every Green Hill draw gave 42.91 updates and pictures on stock, and 60.00
updates with 44.35 pictures on the patch. Both had already left the
display clock. Across twenty 42 ms delays in Green Hill and fifteen in
Angel Island, the time discarded at the following picture fell from
570.2 and 525.2 ms to zero. The median gaps at those hitches were still
47.0 and 48.9 ms. Exact lost 294.6 and 297.6 ms across ten delays.

All 28 runs produced nonzero host samples. A separate Android image
comparison at Exact with touch opacity held constant matched all 482
complete windows. It included Green Hill, the Angel Island intro and
stage, and both entrance and active title pictures in Sonic 2. The
ordinary non-debuggable local APKs passed the API 29 portability check,
installed over one another and resumed after Home on the API 31 guest.
Those launch checks used no cartridge. Game timings used diagnostic APKs.

We also added 18 ms to every draw on the accelerated Android guest
after 140, 160, 195 or 230 updates. An interrupted first run captured
one switch from display lock on the patched build, in 67 ms. We then
repeated the full series. Stock delivered 44.82 to 45.49 updates per
second and the patch 59.67 to 59.92. The patched rate cost around one
picture per second. No patched trial discarded time. The game still
recorded 13 underruns across four windows, down from 1,138.

The display qualified before the extra load in one stock and two patched
runs. Stock switched clocks after 17 swaps (374 ms). The patched builds
switched after three and four (67 and 88 ms). Those trials started at
different phases. The controlled clock sweep below compares like phases.

### After the 20 December Android rendering merge

The [rendering changes](2026-12-20-android-rendering-parity.md) reached
`next` at `7e359afc18` during this investigation. We rebuilt clean and
patched APKs there. The scheduling classes, Sonic 2 emblem and window
call sites were unchanged by the merge. We repeated the same cases on
fresh guest boots. The earlier column uses `eb9e8c7353`. Each value is
updates per second / pictures per second with SwiftShader. Comparisons
across boots include normal variation.

| Scene | Older next | Merged next | Merged with Auto fix |
| --- | ---: | ---: | ---: |
| Green Hill | 22.42 / 22.42 | 23.58 / 23.58 | 60.09 / 23.39 |
| Emerald Hill | 23.95 / 23.95 | 23.55 / 23.55 | 60.01 / 24.19 |
| Angel Island | 21.83 / 21.83 | 21.12 / 21.12 | 54.82 / 21.08 |
| Angel Island intro | 22.60 / 22.60 | 22.56 / 22.56 | 59.23 / 24.07 |
| Sonic 2 title | 18.21 / 18.21 | 18.75 / 18.75 | 60.30 / 29.90 |

The Green Hill p95 gap grew from 46.1 to 47.9 ms. On the Sonic 2 title
SurfaceFlinger independently sampled 18.79 and 29.76 pictures per
second, with p95 gaps of 67.8 and 49.0 ms. Across seven timed windows
the game recorded 1,392 underruns in 63.97 seconds on stock and six in
26.34 seconds after the change (21.76 and 0.23 per second). Neither
build lost samples from the game FIFO.

The Angel Island intro hit a 160.6 ms iteration at service 71. The
patched batch spanning that point took 120.1 ms. It recovered four
updates on the next picture but still discarded 57 ms. In the separate
level run, one patched iteration through service 326 took 415.9 ms.
Drawing occupied 410.8 ms, two updates 1.8 ms and swap 3.3 ms. With
415.3 ms of CPU on the game thread, this was active work. It exceeded
the 250 ms discontinuity limit. The next iteration ran a single update
and discarded 412.4 ms. That stall remains in the averages.

We repeated the stage in 16 new processes on a further SwiftShader
boot. Each build ran twice after the half-size Green Hill case restored
full resolution and twice without a size change. Each run used 140
warm-up updates and 260 measured updates. None repeated the long stall.
The cause is unresolved. Four launches per build on one boot cannot
estimate how often it occurs.

| Build | Updates/s | Pictures/s | Worst gap in ms | Total underruns |
| --- | ---: | ---: | ---: | ---: |
| Earlier stock | 22.18 to 22.42 | 22.18 to 22.42 | 56.1 | 1,036 |
| Earlier with patch | 59.88 to 60.10 | 22.53 to 23.15 | 54.2 | 0 |
| Merged stock | 21.93 to 22.26 | 21.93 to 22.26 | 55.3 | 1,036 |
| Merged with patch | 59.98 to 60.08 | 22.89 to 23.71 | 52.0 | 0 |

With accelerated graphics, Green Hill, the Angel Island intro and
the Sonic 2 title ran within 0.02 updates and pictures per second of
60 on both builds. No measured intro iteration exceeded 13.1 ms. Adding
18 ms per draw in Green Hill after 140 warm-up updates caught both
clocks locked. Stock switched to the wall clock after 32 swaps
(685 ms). The patch needed four (86 ms). The service rate went from
46.43 to 59.81, the picture rate from 46.43 to 46.01 and the underrun
count from 258 to one over 300 updates.

With 42 ms injected every 30 updates, Green Hill went from 56.79 to
60.00 updates per second. Angel Island rose from 56.39 to 59.92. All
35 following pictures showed two or three updates. Median gaps at the
delays were still 50.8 and 48.2 ms respectively. The stock Angel Island
run stayed in display lock, so its discarded wall time counter read
zero even as play slowed. Check actual service rate as well as that
counter. The Exact control held near 56.9 on both builds.

All 482 complete Android pictures matched across the four builds, at
both window sizes, using the fixed-opacity comparison above. Both
merged local release APKs passed the API 29 portability checks and
resumed their live game surface on API 31 after Home.

## Controls and remaining limits

The production replay check ran the same input through separate
smooth and delayed boots of Green Hill, Emerald Hill at both region
rates, and Angel Island. A fifth comparison used a locked 60 Hz display
with three 42 ms hitches in Angel Island. All 1,160 per-update samples of
movement and game clocks and all 1,160 audio packet checksums matched.
All 714 retained pictures matched the smooth picture at the same update.
Each four-second run produced 192,000 stereo frames at 48 kHz. A separate
rewind check stepped back from 120 to 104 over 16 pictures and resumed at
105. These checks use Linux offscreen EGL with the production service
and drawing code. They cover the listed inputs and observed state.

### Audio output

A muted emulator was an unreliable speaker test. In six of ten launches
the playback head stayed still for at least a second while the game
kept supplying audio. Changing the start threshold, filling the track
before play or permitting one-frame writes did not eliminate the holds.
One or more launches stalled under each of the six policies we tried.
A private PulseAudio server passed its own client check, but the emulator
failed to initialize that driver.

With the emulator's WAV output enabled and microphone input off, all ten
launches produced nonzero host samples. None showed a one-second hold or
a FIFO drop. Green Hill on Auto ran at 60.17 updates and 24.15 pictures
per second with zero underruns over 4.97 seconds. The same APK on Exact
ran at 24.58 of each, with 209 underruns over 8.50 seconds. The two
windows differ in duration because the workload counts updates. These
are emulator controls. Speaker latency and audible quality on a handset
remain unverified. No Android buffering settings changed.

### Coverage and trade-offs

Of 2,067 controlled timelines, the number reaching at least 99% of the
region rate rose from 817 to 1,454. Exactly 750 gained more than 0.3
updates per second and none lost update rate. All 624 outside automatic
full-rate recovery were unchanged. For the 444 eligible steady cases
with 2 ms updates and draws up to 48 ms, 76 reached the threshold before
and all 444 after. No case with updates costing at least 18 ms reached it
in the 148 expensive-update trials.

The picture rate fell by more than 0.3 per second in 403 cases. At worst,
the 95th percentile gap grew by 20 ms. The clock improves the speed of
play under load. A long draw or an expensive update can still be visible.

We checked whether to share a picture when another deadline passes
during the update. With 10 ms updates, 5 ms draws and PAL on a 60 Hz
panel, always doing so showed 40 pictures per second at 50 updates.
The spare refresh check restored all 50 pictures. A separate sweep varied
update, draw, swap and wake costs across 7,104 timelines. Only checking
for nanosecond rounding cost more than 0.3 updates per second in 300
cases relative to always checking. The spare refresh rule lost that much
in three, by at most 0.78 updates per second. It improved picture rate
by over 0.3 in 46 cases and reduced it by that much in three.

We shifted the initial swap through eight phases. All 960 in-band,
jitter-free starts qualified without repeated pictures or shared
updates. With compositor jitter, 2,148 of 2,220 in-band trials locked
on both builds. Repeated pictures during qualification fell from 3,342
to 1,698. The new clock shared 1,548 updates.

An immediate swap, a clearly off-rate display and fixed delays outside
the lock band never locked in the respective sweeps. Near the boundary,
jitter can still imitate a qualifying clock. Of 20,370 near-period trials
without a display clock, 86 qualified at some point against 36 on stock.
All had jitter. The largest observed lead was 0.784 of a service over
five seconds. A synthetic probe cannot certify a physical display.

### A display that slips after locking

In one accelerated run with 18 ms of extra drawing, the first recovery
build ran at 58.12 updates per second. Thirty-two consecutive returns
still counted as one refresh each. Each took about 21 ms, close enough
to round to a 60 Hz interval. We now leave display lock when the elapsed
time and counted refreshes diverge by a whole service. Auto can count
the current slow iteration once when it switches back to the host clock.

We started 12,096 simulated workloads with the display already locked.
In 32 trials with 21 ms of work per picture, 60 Hz and up to 0.5 ms of
jitter, the median time to leave the slow clock fell from 850 to 84 ms.
Median service rate rose from 47.46 on stock to 57.55 with bounded
recovery and 59.76 with the drift check. All 32 reached 99% of target.

Of 6,336 changes in draw cost, 1,415 gained more than 0.3 updates per
second from the drift check alone. The largest loss was 0.19. A half
period threshold caused six extra demotions on 2,304 in-band trials.
At a full period those decisions stayed unchanged. In 403 out-of-band
trials the change reduced the rate by more than 0.3 updates per second.
Every one had run too fast and ended closer to the intended rate.

We tested carrying another one, two or four overdue updates into the
next poll after a full batch. Each version ran 6,804 synthetic cases.
The four-update carry improved 618 cases by over 0.3 updates per second,
but reduced picture rate by over 0.3 in 207. With PAL, a 100 Hz display,
4 ms updates, 40 ms draws and repeated 114 ms spikes, it raised the
peak queued audio estimate from 80 to 200 ms. This model adds one
region period of PCM per update and drains it at real time. It does
not predict device latency. To bound bursts of work and sound, the
patch drops excess whole periods at full rate. It cannot recover all
the time lost to a very long draw.

To check the remaining rendering cost, compare local non-debuggable APKs
on the affected phone. Record the model, OS build and last known good
APK. Keep refresh, resolution, sound, shader, aspect and scaling fixed.
Watch service rate and picture rate through the three titles, Green Hill
and the Angel Island intro. Compare picture gaps with the diagnostic
**Auto recovered services** count. A normal service rate can coexist
with visible jumps when a draw still takes several display periods.

### Rejected: probe the display clock again after loading

On the constrained Android 12 emulator, slow swaps while Angel Island loads
refuse the display lock within a few updates. Auto then stays on the host
clock for the whole opening. We tried probing again after two quiet seconds,
doubling the wait after each refusal.

A first run looked promising: six launches with the retry had 2 display gaps
over 25 ms, against 37 in six without. One very slow launch supplied 36 of
those 37. A second run of 24 paired launches did not confirm the gain:

| Title card, updates 1100 to 1237 | Launches without a gap or shared update | Gaps over 25 ms |
| --- | ---: | ---: |
| Current clock | 9 of 12 | 19 of 1,627 |
| Clock with retry | 8 of 12 | 13 of 1,635 |

Both groups had slow launches, where the median game update and draw took
10 to 17 ms rather than about 8 ms. Across the two runs, which also tried
starting one period early or late, 8 of 48 launches were slow and held 91 of
the 101 gaps. The retry lost its lock as `OUT_OF_BAND` before or during the
card in both of its slow launches. Of 98 gaps with a measured previous
picture, 94 began with none waiting in Android's queue. The host spent more
time stalled on memory during the slow launches (medians of 26 and 41 ms per
second, against 10 and 5). That is an association, not a proven cause.

Requesting presentation times through `eglPresentationTimeANDROID` was worse:
58 gaps in six launches, against none in six without a requested time. The
retry was never tested on a physical phone. Repeat this there before
reconsidering it, and include launches where frames are slow.
