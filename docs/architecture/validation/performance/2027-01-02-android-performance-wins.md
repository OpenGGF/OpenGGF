# Android performance on entry-level hardware, 2 January 2027

We investigated the [Android host](../../../../android/README.md) and the
shared engine at `0ea6e94f50`. The build targets API 37 and requires API 29
and OpenGL ES 3.0. Start with a repeatable fault, then identify its owner.
At 60 Hz the nominal budget is 16.67 ms per update. Measure simulation,
audio service and picture delivery separately. An update can succeed
while the display repeats a picture. An audio sink can also starve while
both counters look healthy.

This investigation covers phones and tablets that can run this APK.
Android 9 and older releases fall below its installation floor. Older
silicon remains relevant when vendors shipped or upgraded it to Android 10.

For the measurements, see [the four changes](#what-survived-the-experiments).
For a fresh investigation, start with the [built-in performance report](../../../../android/README.md#performance-report).
Keep the level and player count the same across runs.

| Symptom | What to separate first | Cheap check before changing code |
| --- | --- | --- |
| Movement slows down and audio stutters | Simulation and synthesis CPU time, GC pauses, wall time discarded by the scheduler | Compare a one-player opening with a two-player crowd. Compare Fast FM, rewind and interpolation one at a time. |
| Updates keep pace but the screen repeats | Presentation, swap waits and GPU work | Compare the same scene at two viewport sizes and inspect SurfaceFlinger intervals. Keep the display mode fixed. |
| A hitch occurs only on first use | File reads, decompression, class loading, compilation and shader creation | Repeat the same transition after warm-up. Compare a clean install with a profile-prepared launch. |
| Play starts well and degrades | Thermal limits, CPU frequency, heap growth and audio queue depth | Compare first and last minutes. Repeat from a similar starting temperature and check what is retained after a level change. |

## Pick a device by its hardware

Record the exact model and regional variant, CPU, process bitness, driver
and GL renderer, Java heap limit, physical and game viewport, display mode,
build type and compilation state. Record cold start separately. An OS
upgrade changes the runtime without changing the silicon. A phone with
eight cores may still have no fast core for the serial game loop.

| Representative hardware | Work it suits | Pressure to test first |
| --- | --- | --- |
| [Galaxy A11](https://www.notebookcheck.net/Samsung-Galaxy-A11.468273.0.html), [2017 Snapdragon 450](https://www.qualcomm.com/news/releases/2017/06/qualcomm-snapdragon-450-mobile-platform-bring-14nm-finfet-process-enhanced) with eight A53s and Adreno 506, [2 GB Android 10 variant](https://image-us.samsung.com/SamsungUS/samsungbusiness/pdfs/datasheet/Galaxy-A11-Series-Datasheet-Unlocked.pdf) | Small working sets and predictable integer loops. A useful control for the earliest supported OS on older silicon | Check API linkage, heap headroom at level entry, first-use shader stalls and CPU time per update. An ES 3 context alone gives no frame budget guarantee. |
| [Galaxy Tab A7 Lite](https://www.notebookcheck.net/Samsung-Galaxy-Tab-A7-Lite-Tablet-Review-Very-affordable-Samsung-tablet-in-mini-format.555447.0.html), eight Cortex-A53 cores, PowerVR GE8320, 3 GB and eMMC in the reviewed unit | Small sequential loops, compact tables and opaque passes at game resolution | Repeated population scans, per-sprite garbage, dependent texture reads and repeated full-screen blending. Time stage entry separately from drawing. |
| [Nokia C12](https://www.notebookcheck.net/Nokia-C12.712837.0.html), eight Cortex-A55 cores, PowerVR and [Android Go](https://www.hmd.com/en_in/nokia-c-12/specs) | Local data reuse and short batches. The [A55](https://developer.arm.com/community/arm-community-blogs/b/architectures-and-processors-blog/posts/arm-cortex-a55-efficient-performance-from-edge-to-cloud) improves on the A53 memory system | Still all small cores. Measure working set, short-lived allocation and stalls after level changes. Include a 32-bit test. [Redmi A3](https://www.mi.com/my/support/faq/details/KA-102945/) is an example of a phone restricted to 32-bit apps. |
| [POCO C85 4G](https://www.mi.com/uk/product/poco-c85/specs/), [two A75 and six A55](https://www.mi.com/ph/support/faq/details/KA-598270/), Mali-G52 MC2, LPDDR4X and eMMC 5.1 | Bursty serial work on a big core. A 120 Hz mode can accommodate a 60 Hz game | Compare sustained update time and actual presentation gaps after warming up. Check pixel cost at the 1,600 × 720 display resolution. |
| [Snapdragon 680](https://www.qualcomm.com/smartphones/products/6-series/snapdragon-680-4g-mobile-platform), Adreno 610 | Useful cross-vendor test of the same ES 3.0 batching and state changes | Check transient uploads and render-target switches. The open-source Turnip driver can choose [tiled or direct rendering](https://docs.mesa3d.org/drivers/freedreno.html). Do not extrapolate a Mali bandwidth result. |
| [Galaxy Tab A9](https://www.notebookcheck.net/Samsung-Galaxy-Tab-A9-review-Wieldy-entry-level-tablet-with-GPS-LTE-and-4-years-of-update.802163.0.html), Helio G99, two A76 and six A55, Mali-G57 MP2, UFS 2.2 | Stronger serial CPU and faster storage make this a useful stage-load comparison | Separate I/O, decode, shader first use and steady draw cost. A G57 with one core and one with two have different throughput. |
| [Snapdragon 6 Gen 4](https://www.notebookcheck.net/Qualcomm-Snapdragon-6-Gen-4-Processor-Benchmarks-and-Specs.963249.0.html), four A720 and four A520, or an older flagship as an ARM control | Run extended scenes, high refresh and negative controls with more CPU headroom | A clean run here can mask regressions on small cores. Confirm the change still helps after sustained load and does not raise the cost of changing data. |

These are proposed tests based on hardware specifications. The measurements
below use a separate ARM control and a 32-bit emulator. Even the [Go edition minimum
RAM](https://developer.android.com/guide/topics/androidgo) ranges from
512 MB on Android 10 to 2 GB on Android 13. Check the actual
[app heap and process memory](https://developer.android.com/topic/performance/memory-overview)
and the GL working set before proposing a cache. Count retained bytes as
well as avoided allocation.

## Match the experiment to the GPU

The [Arm throughput tables](https://documentation-service.arm.com/static/6659a973876c8d213b7870b5)
list peak rates **per core**. For example, G52 and G57 both list two
pixels per clock, while sampled texels rise from two to four. A G78 also
lists four texels per clock. The number of cores, frequency and driver
change the whole device result. A 400 × 224 picture contains 89,600
pixels. Shading a 1,600 × 720 output in full covers 1,152,000 before
overdraw. Count the actual viewport and passes before changing shaders.

| GPU family | First diagnostic | Change worth testing if confirmed |
| --- | --- | --- |
| PowerVR GE8xxx | Compare opaque terrain with translucent sprites, clears, tile reloads and stores. Check whether a full clear is masked or scissored. | Start a pass with a complete clear where the previous contents can be dropped. Avoid a target switch that forces later preservation. Keep priority and transparency rules intact. |
| Mali Bifrost, including G52 | Compare the same scene at two output sizes. A large draw-time change at fixed simulation and command counts points to pixel work. | Reduce repeated full-window shading first. Check the embedded driver’s actual texture updates when scale has little effect. |
| Mali Valhall, including G57 and G78 | Count uploads to textures still in use. A driver may wait or make a private copy to preserve an earlier draw. | Collapse writes that no draw reads. Keep update order observable at every actual consumer. The [Arm guide](https://documentation-service.arm.com/static/67a62b17091bfc3e0a947695) explains the dependency on outstanding draws. |
| Adreno 5xx and 6xx | Measure opaque passes, blending, attachment traffic and filtered GL calls on the actual driver. Low draw counts alone give no information about texel traffic. | Try fewer target switches and smaller uploads separately. Validate every pixel before considering lower shader precision. |

Use [hardware counters](https://developer.android.com/agi/sys-trace/counters)
where supported. Interpret a call count, a CPU duration and a displayed
interval separately. A wait or a readback inside the timed frame can
serialise the work being measured. The offscreen tests below use readback
specifically to check pixels. Leave GPU timer queries off on the [affected Mali-G78 driver](../../../../android/README.md#performance-report).

## What changes with Android?

The [platform API table](https://developer.android.com/guide/topics/manifest/uses-sdk-element)
gives the compatibility boundary. The same title can run under different
[ART compilation states](https://source.android.com/docs/core/runtime/configure)
on the very same phone. Keep the game profile, installation history,
power mode, input and refresh setting fixed for paired tests.

| Android generation | Consequence for this engine |
| --- | --- |
| 10, API 29 | Our minimum. Test the final DEX on a 32-bit runtime. [Concurrent copying](https://source.android.com/docs/core/runtime/gc-debug) gained a young-generation collection mode. Removing transient objects can still reduce collection pressure. The host uses the window refresh preference here. |
| 11, API 30 | [Surface frame-rate requests](https://developer.android.com/reference/android/view/Surface#setFrameRate(float,int)) become available. They are hints. Check the displayed intervals. Use [thermal headroom](https://developer.android.com/games/optimize/adpf/thermal) sparingly, with a fallback for unavailable data. |
| 12 and 12L, APIs 31–32 | [Performance hint sessions](https://developer.android.com/reference/android/os/PerformanceHintManager) can be unavailable. The host already has a trial for engine work excluding swap waits. [ART updates](https://android-developers.googleblog.com/2023/08/latest-artwork-on-hundreds-of-millions-of-devices.html) can vary independently of the OS. Exercise surface and inset changes on tablets. |
| 13, API 33 | [Vsync timelines](https://developer.android.com/reference/android/view/Choreographer.VsyncCallback) expose presentation choices. Keep region updates and audio on their existing clocks. Check newer Java [array overloads](https://developer.android.com/reference/java/util/Arrays) against the minimum even when a recent phone runs fine. |
| 14, API 34 | [ART Service](https://source.android.com/docs/core/runtime/configure) takes over on-device compilation. Compare a fresh install, warm process and profile-prepared relaunch separately. |
| 15, API 35 | [Adaptive refresh](https://source.android.com/docs/core/graphics/arr) is optional. Some devices use [ANGLE](https://developer.android.com/about/versions/15/summary) for ES. Record the selected renderer and observed cadence for every run. |
| 16, API 36 | [CPU and GPU headroom](https://developer.android.com/reference/android/os/health/SystemHealthManager) can help separate bottlenecks. Respect the minimum sample intervals and unavailable values. A headroom estimate does not identify a slow draw call. |
| 17, API 37 | Apps targeting 37 use the [lock-free MessageQueue](https://developer.android.com/about/versions/17/behavior-changes-17). Measure UI handoff separately from the engine thread. Keep the same older-device tests. |

## Where work is already saved

- **Startup and ART.** The [shipped gameplay profile](../../../../android/README.md#refresh-before-a-release)
  covers title and gameplay code. Check embedded profiles against the exact
  APK. Time launch, first level, first picture and a restart separately before
  adding preloading that would raise the peak heap.
- **Graphics.** The [terrain path](2026-12-21-android-terrain.md) already
  resolves eligible planes at game resolution. The renderer filters repeated
  state and uniforms and sends sparse atlas changes. Count calls reaching
  the driver after filtering, bytes, draws and pixels separately. Follow
  [Arm’s profiling method](https://developer.arm.com/community/arm-community-blogs/b/mobile-graphics-and-gaming-blog/posts/finding-and-fixing-hidden-performance-problems-in-mobile-games-with-arm-performance-studio)
  and [PowerVR attachment guidance](https://docs.imgtec.com/performance-guides/graphics-recommendations/html/topics/using-glclear-and-glcolormask-on-powervr.html).
  Discard only an attachment with no later reader. The priority mask and
  sampled colour targets have later readers. Preserve sprite order, clipping,
  palette lookup and the exact texel chosen at fractional scales.
- **Pacing and input.** The host already requests the game rate and
  [Auto pacing](2026-12-20-android-frame-pacing.md) can share a picture across
  updates. Keep every input event and service. Time the UI queue, hit testing,
  simulation and picture submission separately. Use [presentation gaps](https://developer.android.com/topic/performance/issues/slow-session)
  to judge the result, including long repeats.
- **Audio.** The Performance preset selects Fast FM. The host writes 48 kHz
  stereo through a non-blocking [AudioTrack](https://developer.android.com/reference/android/media/AudioTrack).
  Compare dropped frames, underruns and queue depth on the same sink. A
  larger buffer can hide starvation at the price of more latency. Route
  changes, focus loss and Bluetooth need their own tests.

## What survived the experiments

The control is `0ea6e94f50`. Each first comparison changes one part of
the engine against that revision. The Android tests used the DEX from
non-debuggable local releases. The physical control was a Galaxy S21 Ultra
(SM-G998B), Android 15, 64-bit ART, 256 MiB app heap and Mali-G78. The
Android 10 check used a 32-bit x86 emulator and SwiftShader. Neither
represents an A53 tablet's sustained CPU, memory or GPU limits.

| Priority | Decision | What the evidence establishes |
| --- | --- | --- |
| Compatibility | [Widescreen poses, #2022](https://github.com/OpenGGF/OpenGGF/pull/2022), `de324f18f4` | Removed a reproducible Android 10 linkage failure. This also keeps the earlier allocation saving usable on API 29. |
| Routine input and drawing | [Touch controls, #2024](https://github.com/OpenGGF/OpenGGF/pull/2024), `8637bf970b` | Avoids rebuilding the same immutable layout on a draw and on successive pointer events. No change to the number of events processed. |
| Busy native object lists | [Collision reads, #2026](https://github.com/OpenGGF/OpenGGF/pull/2026), `520e6e0d17` | Cuts repeated scans and temporary allocation. The saving depends on the number of addresses in the list and the population to scan. |
| Previous-picture drawing | [Playable tiles, #2025](https://github.com/OpenGGF/OpenGGF/pull/2025), `ff3b268bf2` | Fewer real GL transfers on the phone and in rendered S3K scenes. Current-picture controls retained the same upload count. |

### Compatibility on the minimum runtime

The object-array range variant of [Arrays.equals](https://developer.android.com/reference/java/util/Arrays)
survived packaging even though this overload needs API 33. The baseline
DEX threw `NoSuchMethodError` inside `SpritePresentation.Frame.matchesPose`
on API 29. Compare just the occupied subjects by value in a loop. On the
same emulator, distinct equal objects matched, the last changed subject
failed to match and an empty pose matched. Rewind keeps its own identity
test. The other PRs taken in isolation inherit that same portability
finding. Applying #2022 alongside them cleared it.

### Touch layout

A controller retains its last fit, including a null fit when the viewport is
invalid. The key includes the framebuffer, viewport, safe area, physical
density, control context, rewind permission and preferences. The regression
test changes one input at a time and compares each result to fresh fitting.

The Galaxy ran 16,384 fits per round. Values below are the range of the two
process medians per build. Allocation is approximate process bytes per fit.

| Input changes | CPU ns before | CPU ns after | Bytes before | Bytes after |
| --- | ---: | ---: | ---: | ---: |
| None | 191–234 | 18–19 | 216 | ~0 |
| Every 256 fits | 204–239 | 21–23 | 216 | 1 |
| Every fit | 194–229 | 206–239 | 216 | 216 |

The 32-bit emulator showed the same allocation pattern. On HotSpot, a
600-frame two-pointer hold with 3,000 draw and input requests fell from
820,800 to 124,800 allocated bytes. Contact and action outputs matched.
Invalidating every request adds a lookup and saves nothing. In the desktop
mod case that places a Start button, 1,800 consecutive misses actually
rose from 1,829,280 to 1,983,360 bytes. At a fixed size that mod's 3,000
fits fell from 3,288,000 bytes to zero after warm-up. We kept the change
limited to layout reuse and left button handling and appearance alone.

### Collision reads

The native response list holds addresses. A slot can be empty or hold a
different object by the time a player reads it. An index survives only one
read. The next reader rebuilds it. Destruction checks, object order, ring
positions and the duplicate-owner failure stay observable. Creator callback
boundaries and active initial reservations keep the original scan order.

On the desktop, indexing two words could cost more than scanning them.
Three or more words justify the index. For 24 actors and four listed slots
the first view fell from 96 slot reads to 24. The ten-word, 36-actor
case fell from 360 reads to 36. These are counts of lookups, independent of
processor speed.

We also counted every projection, including setup and multiple reads in
one update, across six 1,800-frame opening runs with rewind disabled.

| S3K act 1 | Total reads | One word | Four words | Three or more | Largest |
| --- | ---: | ---: | ---: | ---: | ---: |
| Angel Island | 4,598 | 420 | 0 | 0 | 1 |
| Hydrocity | 5,399 | 5,089 | 0 | 0 | 1 |
| Marble Garden | 5,399 | 318 | 0 | 0 | 2 |
| Carnival Night | 5,580 | 0 | 3,989 | 5,435 | 12 |
| Flying Battery | 5,399 | 27 | 3,970 | 4,825 | 4 |
| Mushroom Hill | 5,546 | 0 | 0 | 0 | 0 |

The one-word control mattered. In the first Galaxy batch, `f6c1597571`
needed 2.11–2.45 µs for a one-word step against 1.90–1.97 µs on the
original. Both versions allocated about 978 bytes. We removed the
temporary list and its iterator that wrapped the placed and dynamic
populations for each scan. Both populations are still visited in order
and the second scan sees the first match.

The follow-up paired the **final** build with the original in a new
A/B/B/A run on the same phone. A step is two player reads and one fresh
publication. The changing cases destroy one owner and reuse another
slot between reads. Figures are medians from each process, rounded.
The actor counts are synthetic. The four-word case reflects the common
list length observed above.

| Actors / words | CPU µs before | CPU µs after | Approx. bytes before | Approx. bytes after |
| --- | ---: | ---: | ---: | ---: |
| 12 / 1 | 1.95–2.03 | 1.71–1.74 | 978 | 431 |
| 16 / 2 | 3.35–3.41 | 2.97–3.05 | 1,795 | 700 |
| 20 / 3 | 5.51–5.57 | 3.78–3.83 | 2,591 | 451 |
| 24 / 4 | 7.79–7.85 | 4.35–4.52 | 3,413 | 464 |
| 36 / 10 | 25.20–26.10 | 6.83–8.27 | 8,258 | 524 |
| 36 / 10, changing | 30.24–30.66 | 10.76–11.66 | 8,585 | 819 |
| 64 / 24, changing | 100.67–103.10 | 16.31–17.29 | 19,866 | 922 |

All ordered-owner checks and digests matched. A four-word step saves
roughly 0.0034 ms on this phone. Even a large percentage change here is
a small part of a 16.67 ms update. The 64-actor case deliberately
stresses the algorithm beyond the lists seen in these openings.

For each checkout we ran the precompiled [level suite](../../../../tools/performance/level_suite.py)
under [the exclusive measurement wrapper](../../../../tools/performance/run_isolated.py)
with `run --group openings --only '^(s3k-(aiz1|hcz1|mgz1|cnz1|fbz1|mhz1))-open$' --frames 1800 --repeat 1 --no-rewind`
and a fresh output directory. Cartridge, module, renderer, input and the
digest over the 14 recorded state fields agreed for all 10,800 frames.
Draw counts and texture byte totals agreed in each pair. This check
covers recorded state and rendering work for those inputs only.

### Playable art

Rendering can show the previous step's picture. A playable tile load
during collection then reaches the GPU just before a restore overwrites
it. Keep that load in the atlas mirror until the restore. Other writes,
solid-colour queries and both command queues force an earlier upload.
An outer batch still owns its boundary. A failed transfer unwinds the
queue and leaves dirty art available for retry.

The Android probe changes a 16-tile pose every fourth frame. Four tiles
are invariant. For 64 frames it counts calls after `GlesState` and checks
all 1,024 displayed tile bytes on every frame through an R8 framebuffer.
The 32-bit emulator and the Mali-G78 agreed in both process pairs.

| Picture shown | Original calls | New calls | Original bytes | New bytes |
| --- | ---: | ---: | ---: | ---: |
| Previous | 47 | 31 | 36,096 | 23,808 |
| Current | 16 | 16 | 12,288 | 12,288 |

An independent 600-frame shadow texture test covered direct draws, two
playables, constant poses and an unrelated write between load and restore.
For two changing banks, upload sessions fell from 1,800 to 600
and transferred bytes fell from 1,996,800 to 1,075,200. The direct-draw and
intervening-write cases kept the original counts. No sampled texel differed.

For the scene comparison we used the real game step and renderer, a
desktop Mesa GL context, `GlesState` and Android-style client-memory
uploads. The 400 × 224 game image was read back at 800 × 224.
The boot surface is 448 pixels tall. The probe checks the dimensions of
every actual readback. Starting from the opening, hold Right after 60
frames and press Jump for 21 frames in each 81-frame cycle. Knuckles runs
solo in Marble Garden. The first 150 frames count towards pixel checks only. The columns below count **all**
`glTexSubImage2D` calls reaching the driver per measured frame.

| Opening | Frames checked | Before | After |
| --- | ---: | ---: | ---: |
| S1 Green Hill 1 | 900 | 1.448 | 1.448 |
| S2 Emerald Hill 1 | 600 | 2.224 | 2.224 |
| S2 Chemical Plant 1 | 900 | 2.199 | 2.199 |
| S3K Angel Island 1 | 900 | 4.203 | 3.320 |
| S3K Angel Island 1, longer repeat | 2,700 | 3.838 | 3.053 |
| S3K Hydrocity 1 | 1,200 | 3.252 | 2.558 |
| S3K Marble Garden 1 | 1,200 | 2.414 | 1.894 |

Each frame's pixel hash and each run's SHA-256 over the complete
framebuffer stream matched. The 8,400 comparisons include the repeated
Angel Island prefix. They establish pixel parity for these inputs.
On the longer Angel Island run, 9,786 transfers fell to 7,785 across the
2,550 measured frames. The display rate remains unmeasured.

### Reproduce the scene check

Use the same [picture upload probe](../../../../tools/performance/PictureUploadProbe.java)
against each checkout's compiled classes. Build the class path in each
checkout once. On Linux set `PROBE` to the absolute path of this Java
source and `S3K_ROM` to the verified, user-supplied cartridge. Run from
the checkout being measured, with a disk-backed task directory in
`TMPDIR`. The runner needs JDK 25 and surfaceless EGL.

```bash
set -eu
python3 tools/testing/maven_queue.py -Dmse=off test-compile dependency:build-classpath \
  -DincludeScope=test -Dmdep.outputFile=target/cp.txt
probe_cp="$PWD/target/classes:$(cat target/cp.txt)"
out=$(mktemp -d "${TMPDIR:?}/picture-check-XXXXXXXX")
javac -proc:none -cp "$probe_cp" -d "$out" "$PROBE"
(
  cd "$out" || exit 1
  agent-run --cores 4 --mem 1408M --vram 128M --est 30s --java-cores -- \
    env -u DISPLAY -u WAYLAND_DISPLAY java -Dmse=off -Xmx768m -Djava.io.tmpdir="$out" \
    -Djava.util.prefs.userRoot="$out/prefs" -Dopenggf.headless.gl=surfaceless-egl \
    --enable-native-access=ALL-UNNAMED -cp "$out:$probe_cp" com.openggf.tools.PictureUploadProbe \
    s3k "$S3K_ROM" AIZ 1 2700 sonic tails > picture.log
  tail -n 1 picture.log
)
```

The arguments are game, cartridge, zone, act, frames, player and optional
partner. Use a new process and directory for each row. Omit the partner
in Green Hill and in the Knuckles run. Compare the final `full_sha256`
and the `frame` lines before comparing calls. The proxy sits below the
state filter and deliberately selects client memory uploads. Profiling
its elapsed time would include the proxy, hashing and pixel readbacks.

## Run the Android comparison

Build each checkout with the [normal Android tools](../../../../android/README.md#build)
and `python3 tools/android/build_apk.py --non-debuggable`. Verify the
packaged APK with `python3 tools/android/check_portability.py --apk PATH`
and record any pre-existing finding. Use a clean checkout for the control.
Match the JDK, Android SDK, R8 and build type across branches. Keep each
checkout's own engine JAR and APK together.

The [probe runner](../../../../tools/android/cost_probe.py) accepts one
control checkout and one or more comparisons. Set `BASE`, `TOUCH`,
`COLLISION` and `ATLAS` to the absolute checkout paths. The last three
can point to the same checkout when testing a combined build. The layout
candidate needs `TouchControls.layout`. The control calls `Layout.fit`
directly. Each other workload uses identical entry points on both sides.

```bash
set -eu
work=$(mktemp -d "${TMPDIR:?}/android-cost-XXXXXXXX")
apk=android/app/build/outputs/apk/localRelease/app-localRelease.apk
jar=target/android/openggf-engine-android.jar
pairs=(--baseline "$BASE/$apk"
       --compare layout "$TOUCH/$apk" "$TOUCH/$jar"
       --compare collision "$COLLISION/$apk" "$COLLISION/$jar"
       --compare atlas "$ATLAS/$apk" "$ATLAS/$jar")
runner=(agent-run --cores 3 --mem 1800M --est 3m --java-cores --
        python3 tools/android/cost_probe.py "${pairs[@]}")
# Optional packaging check without a device.
"${runner[@]}" --out "$work/build" --build-only
# One coordinated batch. All builds finish before the first device command.
"${runner[@]}" --out "$work/run" --serial "$ANDROID_SERIAL"
```

Use the repository's [resource scheduler](../../../../tools/testing/README.md)
on shared Linux machines and choose disk-backed scratch for `TMPDIR`.
Use a trusted local APK. Packaging preserves its DEX files and adds one
workload DEX and a minimal manifest. The host signs the result with a
temporary key. The test app has no launcher, game files, requested
permissions or access to an existing app’s private data. It starts with a
fresh install and no shipped gameplay profile. Record that distinction
when comparing ART behaviour.

Build everything before touching the owner’s device. Use the serial of an
explicitly selected, unlocked device. The runner checks for existing
packages, refuses replacement, gives installs and measurements a shared
150-second budget and removes only the packages whose install it confirmed.
It checks for leftovers even on a failed run. Output includes release
APK hashes and per-process logs. Save a summary with the tested commits.
Keep raw results out of version control.

For each workload the order is control, candidate, candidate, control,
with four separate process launches. Each case checks its result, warms
up for four rounds and reports seven samples per process. The small
empty case estimates harness overhead. Compare matching work counts and
digests before comparing medians. The runner reports thread CPU time,
elapsed time and the process allocation delta from
[Android Debug](https://developer.android.com/reference/android/os/Debug).
Counters can advance in large steps or move backwards across a collection.
A negative reading suppresses that process's allocation figure. A zero
at this resolution is an approximation. Per-round GC deltas are in the
logs. Do not compare timings across devices or infer GPU time from a
synchronising readback.

The Galaxy ran the three groups in one 53.6-second batch. A separate
19.1-second collision-only run followed the short-list revision.
Battery temperature moved from 28.7 to 30.3 °C and from 29.8 to 29.7 °C,
respectively. Thermal status read zero at the start and end of both
batches. These readings cannot exclude frequency changes within a run.
All temporary installs were removed. These phone tests exercised isolated
code. We did not measure gameplay, audio or sustained frame delivery on
the phone.

## Combined verification

We applied the four changes to `develop` at `7abafec2a4` in a detached
checkout. The updated base included an unrelated Sonic CD debug fix.
The resulting Git tree was `999205093360f0b87132a809b3de5f00f4a920b1`.

- `python3 tools/testing/maven_queue.py --suite all --forks 2` found the
  local cartridges and disc. Of 22,554 main tests, 22,504 passed and 50
  were skipped. The release classifier accounted for every skip. All 802
  guard tests and 15 localisation tests passed. The catalogues still have
  translation gap warnings.
- The seven surfaceless EGL classes from the ES job passed all 24 tests.
  The combined build reproduced the original seven framebuffer digests
  and every per-frame pixel hash. Its upload counts matched the graphics
  branch on every run.
- `python3 tools/android/build_apk.py --non-debuggable` produced a release
  APK. `python3 tools/android/check_portability.py --apk PATH` checked
  its five DEX files against API 29 and all 34 bundled shaders against
  OpenGL ES 3.0. No unreviewed or stale exceptions remained.
- `python3 -m unittest discover -s tools/android` passed 69 tests. The
  packaging check built the six probe APKs without device access.
- We then ran all three comparisons against that combined release
  (SHA-256 `e74975ace25bb5e571b45e8377c4248f2c40fec0d56c902e06d660c5188891bb`)
  on the API 29 emulator. Work counts, output digests and upload totals
  matched the corresponding individual ARM trials in all 12 processes.
  No timing comparisons were made between x86 and ARM.

## What we set aside

- **Audio filtering.** A trial kept the coefficient cache on the
  scalar path and bypassed it for paired FIR processing. Eight isolated
  desktop JVMs ran in A/B/B/A then A/B/B/A order with synthetic integer
  inputs and 384,000 output samples per trial. For 800-sample chunks the
  control ranged from 11.60 to 13.14 ns per sample and the proposal from
  11.45 to 13.24. Checksums agreed. The overlap gives no reliable win.
- **Caching sprite entries by value.** On desktop, 2,400-frame JFR runs
  of Green Hill, Emerald Hill and Angel Island showed median main-thread
  allocation of 19.3, 28.3 and 33.9 KB per frame after 600 warm-up frames.
  Sprite pieces and SAT entries appeared among the allocation samples.
  Earlier work (`6db07be771`) already found a cost in interning those
  entries. Profile the producer and retained frame lifetimes on the target
  device before adding a new lookup or pool.
- **Merging all atlas traffic.** Joining unrelated batches can overflow
  the 256-slot tracker or six-row tracker and enlarge the upload. Keeping
  only a packed sample skips the CPU mirror needed by aliases and restores.
  Horizontal scroll updates were already conditional and range trimmed.
- **Changing policy to make a benchmark faster.** We kept resolution,
  simulation clocks, audio service and presentation rules fixed between
  builds. The existing Performance preset is a separate control. A change
  to scheduling hints, frame pacing or buffering needs sustained device
  evidence.

## Next hardware check

Follow the [sustained run protocol](2026-12-26-android-performance.md#experiment-order)
on a Galaxy Tab A7 Lite and POCO C85 4G. Keep a separate cold-start trial.
For each level, build and viewport, use the same input, a ten-second
warm-up and at least three five-minute runs with a comparable thermal
start. Alternate build order. Include a busy contact scene, a moving
two-player scene and a quiet control. Compare update rate, missed time,
p95 displayed gaps, long repeats, audio underruns, peak process memory
and retained heap after level changes. Use the named SurfaceView's
[display intervals](../../../../tools/android/surface_timing.py).
A smooth title screen cannot establish sustained gameplay performance.
