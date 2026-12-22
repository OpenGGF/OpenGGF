# The two pauses in the Angel Island intro on Android

On Android 12 with SwiftShader the frame that first showed a sprite
took about 120 ms. Nearby frames took about 40 ms. Starting straight
in the level exposed a second pause as the title card slid in. In each
case the renderer used a different sprite program for the first time.

## Isolating the work

I started S3&K as Sonic alone in a fresh process on `next` at
`7e359afc18`. The first instanced native sprite batch contained just
one tile at update 71. The render thread spent 80.8 ms reading
`GL_RENDERBUFFER_BINDING` in the next `NativeSpriteOwnership.CallerState`.
There was no collection in the measured interval in that run.

In a diagnostic APK I drained outstanding work before each instanced
draw, timed the draw through `glFinish`, then repeated it with the same
state. The repeats and forced waits were confined to this diagnostic.

| First use | Window | Tiles | Draw through completion | Immediate repeat |
|---|---:|---:|---:|---:|
| Native priority | 2280 × 1080 | 1 | 78.27 ms | 0.11 ms |
| Native priority | 1140 × 540 | 1 | 76.69 ms | 0.12 ms |
| Ordinary screen-space | 1140 × 540 | 342 | 50.38 ms | 3.61 ms |

The four-tile native batch on the next picture took 0.17 ms at full
size. On direct entry, the first ordinary batch appeared at update 1,107
in the title card pass between the level and HUD. The same state query
took 49.7 ms in a separate unsynchronised half-size run. The binding
query was waiting for an earlier submission in both cases.

The results point to first-use work in the driver. We didn't sample
its compiler internals. Both programs were already linked. These
single-launch controls helped distinguish which state mattered.

| Preparation during graphics setup | Window | Iteration containing the first native sprite |
|---|---:|---:|
| None | 2280 × 1080 | 118.1 ms |
| Priority program and blending, stencil test disabled | 2280 × 1080 | 113.5 ms |
| Offscreen target with native stencil and matching samplers | 2280 × 1080 | 40.5 ms |
| Real batch with the palette unbound | 1140 × 540 | 85.9 ms |
| Real batch with the palette set to repeat | 1140 × 540 | 86.1 ms |
| Real batch with zero area and a clamped palette on a private target | 1140 × 540 | 18.7 ms |

I also timed shader variants with the same diagnostic draw. The old
priority shader took 79.9 and 85.6 ms. Deciding which palette to use
before sampling took 66.7 and 74.1 ms. Integer texel addresses took
63.7 ms in a single trial. That small difference didn't justify changing
the rules for rounding and clamping.

## What changed

During GLES initialisation `GraphicsManager` binds a private 1 × 1
colour target. Android can still be running without a window surface.
`NativeSpriteOwnership` attaches its usual scratch stencil.
`InstancedPatternRenderer` submits a zero-area instance with its real
vertex layout, atlas, blend function and priority program. The second
instance uses the ordinary program with stencil testing disabled. Both
use the same temporary palette with nearest filtering and edge clamping.
The follow-up for water also submits one zero-area immediate tile before
releasing the palette. These draws cover no pixels and need no art.

Closing the scope restores the caller's state. The temporary target and
palette are released before initialisation returns. The tile mask stays
unallocated until the first level that uses it. The priority shader keeps
each palette's own texture height and makes one waterline decision. The
frame loop gains no extra draws or forced waits. No zone, update number
or scheduling policy selects the change.

## Measuring the result

I ran each emulator session with `agent-run --exclusive`. The guest
was AOSP Android 12 API 31 x86-64 revision 5 on KVM, two virtual
CPUs, 2 GiB and 420 dpi. The emulator had six host logical CPUs.
SwiftShader 4.0.0.1 rendered the constrained trials. Sound, rewind and
touch were on, interpolation was off, and FPS and pacing were Auto.
A private harness supplied the verified cartridge in memory and timed
the live window, audio and game loop. There was no injected delay,
forced completion or image readback in the timing runs.

Start a fresh app process per case. Enter the intro directly as Sonic.
Allow 30 level updates, then record 165 updates at full size, 140 at
half size and another 140 at full size. Reverse the cases for alternate
builds. Reverse the install order on the next boot. Time the first
iteration presenting through update 71 and the change in discarded wall
time at the following presentation. Auto can group updates in one
picture. Count game updates and pictures between the same two swaps.
App time includes the buffer swap. The display gap measures how long
the previous picture stayed on screen.

The pacing rows use the five changed Java sources from
[PR #1027 at `b149ddb56f`](https://github.com/OpenGGF/OpenGGF/commit/b149ddb56fb26d321adfdb5e84a2a4967b8447f1)
on the same base. This is an independent control. The renderer patch
applies to stock `next`. Each row shows medians across four launches
at 2280 × 1080. The range covers all four.

| Build | First sprite, ms (range) | Other pictures, ms | Time discarded at next swap, ms | Updates/s | Pictures/s |
|---|---:|---:|---:|---:|---:|
| Stock | 118.5 (116.4–129.6) | 40.7 | 101.9 | 24.14 | 24.14 |
| Renderer | 41.9 (40.2–42.2) | 40.4 | 25.3 | 24.68 | 24.68 |
| Pacing | 115.6 (114.7–135.6) | 39.4 | 59.8 | 58.69 | 24.36 |
| Both | 40.1 (38.1–42.2) | 39.5 | 0.0 | 60.03 | 25.17 |

Median graphics setup rose from 45.0 to 153.8 ms with stock pacing
and from 42.4 to 153.7 ms with the pacing change. That work now happens
while loading. Each picture still takes about 40 ms in software.
At 1140 × 540 the first sprite fell from 94.8 to 19.4 ms
with the stock scheduler and 95.7 to 17.3 ms with the pacing change
(two launches per build). No run with both changes discarded any time
at the next swap.

I checked the same pictures against the emulator’s SurfaceFlinger history
after each run. I aligned the app swaps and retained buffers at the end
of both streams. The requested timestamps and swap starts agreed to within
1.66 ms at the endpoints of the full-size event after removing the median
clock offset. I used the [actual presentation times](https://android.googlesource.com/platform/frameworks/native/+/dc057e52f5/services/surfaceflinger/FrameTracker.cpp#241)
for the gap. Its median fell from 117.6 to 61.9 ms on stock and from
115.6 to 34.8 ms with pacing. With both changes the individual gaps
ranged from 14.9 to 66.3 ms.

## Playing through the title card

Preparing the priority draw alone reduced the first event to 40.5 ms
with pacing. It left the second event at 92.3 ms, the same as pacing
alone. I then prepared both programs and reversed the install order. In this
longer pair each launch covered 1,652 measured updates at 2280 × 1080.

| Auto with #1027 | First native sprite | First title card batch | Worst iteration | Total discarded |
|---|---:|---:|---:|---:|
| Pacing alone | 122.0 ms | 91.9 ms | 122.0 ms | 81.4 ms |
| Pacing and both programs prepared | 39.8 ms | 49.8 ms | 52.6 ms | 0.0 ms |

I repeated entry through the game's title and Data Select screens by
sending confirm presses through the normal input handler. A counter at
the draw identified the first native batch in each launch. It took
116.6 ms with pacing alone and 37.9 ms with both changes. The later
pause was already absent on that route. The menus had drawn ordinary
sprites before the level. A direct level start exposed both pauses.

## Checking the picture

`TestLevelPriorityPass` observes all three startup draws on a real GLES
context, checks their programs, stencil state and samplers, then checks
that the window and viewport survived. It renders an eight-row sprite
with a letterbox offset. The rows must be red above water and blue below. A fully submerged
priority draw must be blue throughout. Dry cases cover both instanced
programs. The immediate water program must also split the colours correctly
on its first draw with a real atlas entry and real palettes.
Desktop GL runs the same pixel checks with no startup draws.

In separate Android runs I locked pacing to one update per picture and
fixed the touch overlay's opacity. I compared SHA-256 hashes of the entire
RGBA window before each swap, paired by level update. All 551 matched
stock. The intro contributed 142 full-size pictures and 171 at half
size, plus 84 at half size around the title card (updates 1,085–1,168).
Another 76 came from Angel Island gameplay at full size, and 39 each
from Green Hill and Emerald Hill at half size. Readback changes the
timing, so none of these launches contributed to the performance results.

## Accelerated control

I repeated the full-size comparison with ANGLE on the host's Radeon
RX 9070 XT. Two boots in opposite install order gave four launches
per build. I measured 230 and 160 updates after the same 30-update
warm-up. All four builds delivered about 60 pictures/s. No measured
iteration took longer than 17.8 ms.

| Build | Graphics setup | First sprite in app | Draw | Swap | Pictures/s |
|---|---:|---:|---:|---:|---:|
| Stock | 42.6 ms | 6.1 ms | 4.6 ms | 0.5 ms | 59.97 |
| Renderer | 43.7 ms | 7.6 ms | 4.5 ms | 2.0 ms | 60.00 |
| Pacing | 41.1 ms | 4.6 ms | 2.0 ms | 0.9 ms | 60.00 |
| Both | 46.4 ms | 11.1 ms | 1.3 ms | 8.7 ms | 60.00 |

The columns are separate medians. With both changes the app spent
longer waiting for swap. Its other pictures also took 11.1 ms. The
first sprite was still in the guest compositor's history for the
eight shorter launches. Their display gaps ranged from 16.2 to 17.5 ms.
The longer launches had already rolled past that picture. The emulator
doesn't reproduce a Galaxy S10's GPU, drivers or thermal limits. These
measurements isolate a software rendering stall. They don't establish
the cause of lag on a particular phone.

The emulator logged graphics warnings and rejected a desktop
`core` directive before Android finished booting. The messages recurred
during the session. In a separate check the emulator's amdgpu graphics
counter advanced by 1.89 s. The app reported no GL error at the end of
each run. The 142 intro and 84 title card pictures matched stock on
ANGLE as well. ANGLE and SwiftShader produced different hashes even
on stock, so these comparisons are within each renderer.

## When the water surface enters view

The measurements above describe the original two-program change at
`8fc68e3f6c`. On 21 December I also checked the separate immediate water
program on an Android 12 API 31 x86-64 guest (build `SE1A.220826.006.A1`),
with two virtual CPUs, 2 GiB, SwiftShader and a 2280 × 1080 window. I used
the same `next` base with the pacing and terrain changes at `b149ddb56f`
and `8246cb1477`. Each performance job ran under `agent-run --exclusive`.

For reproducibility, the SDK archive is `x86_64-31_r05.zip`, SHA-1
`58bff3cb182c79bbfe3980fe77b87b51b9f7ad71`. The SDK index lists revision
5. The installed `source.properties` inside that archive reports revision 3.

The first of 48 surface tiles took 67.18 ms through completion on a
direct Hydrocity start. The next launch reproduced 65.98 ms. With normal
asynchronous submission a following buffer upload could absorb that
wait. Starting the measurement after 140 updates missed it entirely.

| Preparation | First water draw through completion |
| --- | ---: |
| Original immediate program, no preparation | 67.18 ms |
| Priority batch instead of the original draw | 59.94 ms |
| Immediate program and constant vertex attributes | 8.55 ms |
| Immediate program using the real command and vertex layout | 0.39 ms |

These are individual diagnostic draws with explicit completion waits.
The priority batch changed 19 early pictures at each resolution. It
would have passed a later 143-picture comparison. Keep the original
immediate command. Its zero-area tile uses the first atlas texture and
the temporary startup palette, then releases the command and resets its
binding cache before the real palette arrives. No level code changes.

I compared the complete window against the two-program change, holding
the other patches constant. All 70 entrance pictures at 2280 × 1080,
46 at 1140 × 540 and 143 subsequent pictures at full size matched.

I then alternated eight fresh app starts in ABBA, BAAB order, with A
using the two-program setup and B preparing the water draw too. Each run
started directly in the level, warmed for 16 active updates and measured
321 more. I pressed Right after update 105. These runs used automatic
pacing with audio, rewind and the touch overlay, without diagnostic
waits or window reads. Each column gives medians from four launches.

| Measurement | A | B |
| --- | ---: | ---: |
| Graphics setup | 185.6 ms | 272.8 ms |
| Worst app picture interval across updates 99–116 | 100.2 ms | 29.0 ms |
| Worst interval over the entire measurement | 100.2 ms | 30.8 ms |
| Discarded time | 39.8 ms | 0 ms |
| Pictures/s after update 140 | 50.9 | 51.9 |

The four entrance intervals ranged from 95.7 to 107.0 ms with A and
27.8 to 31.4 ms with B. Across each set of four runs the app counted
five audio underruns with A and none with B. This moves about 87 ms of
work into graphics setup on this guest, including on routes that never
reach water. The overlap in steady rates gives little evidence for a
change to sustained throughput. A phone may have different driver costs.

## Repeating the display check on a phone

Use a normal APK and the same settings on each build. Restart the
process for every run. Check direct entry and entry from Data Select
separately. Record the model, firmware, GPU and screen size.

Find the game SurfaceView with `adb shell dumpsys SurfaceFlinger --list`.
On devices that expose per-layer timing, set `layer` to that exact name
and `capture` to a fresh output path. Save the short rolling history as
soon as the first sprite appears and before the app loses focus.

```bash
adb shell "dumpsys SurfaceFlinger --latency '$layer'" > "$capture"
python3 tools/performance/android_present.py "$capture"
```

The [display reader](../../../../tools/performance/android_present.py)
reports the median and largest intervals between adjacent completed
presentations. It excludes pairs with missing, repeated or out-of-order
timestamps. A gap alone can't identify the draw that caused it.

For the instrumented run, stop the app's sampling at the same swap as
the display dump. Supply `--frames "$csv" --update 71`. Each CSV row
contains the iteration's monotonic start time (`start`), its total cost
(`work`) and swap duration (`swap`), all in ns, plus a swap flag (`pic`)
and cumulative updates (`services`). The reader matches the first swap
reaching the requested update. It requires at least 32 records. Both
endpoints and the 95th percentile of the alignment error must be below
a quarter of a refresh period. All 24 software events passed. A phone
may supply different timestamps or no layer history at all.
