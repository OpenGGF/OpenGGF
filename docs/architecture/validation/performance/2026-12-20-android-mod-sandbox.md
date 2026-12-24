# Android mod isolation cost

**Historical benchmark · 20 December 2026 · [PR #1018](https://github.com/OpenGGF/OpenGGF/pull/1018) · [Original report](https://github.com/OpenGGF/OpenGGF/blob/5a91f4c9c11123e7400bcaceca7242e3cf5e90bb/docs/architecture/validation/performance/2026-12-20-android-mod-sandbox.md)**

We ran each of three Java scenes four ways. In every case the Android
app rendered the draw list. The later [experimental game worker](https://github.com/OpenGGF/OpenGGF/blob/cb0a0078da625093af2f23d3dd6622d2141773fa/docs/architecture/plans/2026-12-21-isolated-mod-sessions.md#incremental-frame-cost)
rendered the picture itself and sent pixels and audio to the player.
Use the figures below to compare placements within this experiment.

Can we run an existing Java mod outside the Android app's trusted process
and still afford a 60 Hz frame? We tried three unchanged example scenes on
Android 12 and 14 emulators using `next` at `7e359afc18`. A 60 Hz frame
has 16.67 ms available.

**Start with an isolated session for mods that need live engine objects.**
Keeping the game loop and mod together added 0.215–0.397 ms to the
median rendered frame, about 1.3–2.4% of a 60 Hz frame budget. The
isolated mod service added 0.262–0.432 ms with batched callbacks and
0.341–0.512 ms with separate update and draw calls.

The session had the lowest median among the isolated designs in all
12 comparisons across scenes, Android versions and runs. It beat the
batched mod service by 0.010–0.107 ms. The order sometimes reversed in
individual rounds. If two mods must be kept apart, give each its own
worker. Mods in the same session can affect one another.

Twelve of 69,120 paced frames took longer than 16.67 ms. All twelve
used an isolated worker on the first Android 12 run. The repeat
stayed within budget. We need physical phone measurements before
drawing a conclusion about display pacing.

## Frame times

After seeing long frames on Android 12 we repeated the entire test on
fresh emulators. Each row shows **median / 99th percentile in milliseconds**
and the median change from the in-process result in that row. Differences
use unrounded samples. Percentiles use nearest rank.

### Paced offscreen rendering

| Run | Android | Example | In process | Mod, two calls | Mod, batched | Session |
| --- | --- | --- | ---: | ---: | ---: | ---: |
| 1 | 12 | Hello Scene | 0.641 / 0.995 | 0.982 / 2.668 (+0.341) | 0.930 / 1.618 (+0.289) | 0.856 / 5.588 (+0.215) |
| 1 | 12 | Flappy Tails | 1.445 / 2.499 | 1.899 / 6.434 (+0.454) | 1.778 / 3.569 (+0.333) | 1.749 / 6.687 (+0.304) |
| 1 | 12 | Eggman’s Sky | 1.658 / 2.810 | 2.121 / 3.436 (+0.463) | 2.028 / 3.174 (+0.370) | 2.014 / 3.170 (+0.355) |
| 1 | 14 | Hello Scene | 0.629 / 0.914 | 1.033 / 1.543 (+0.404) | 0.950 / 1.373 (+0.321) | 0.890 / 1.400 (+0.261) |
| 1 | 14 | Flappy Tails | 1.399 / 3.192 | 1.829 / 2.871 (+0.430) | 1.729 / 2.629 (+0.330) | 1.719 / 2.514 (+0.320) |
| 1 | 14 | Eggman’s Sky | 1.781 / 2.467 | 2.167 / 3.043 (+0.385) | 2.044 / 3.010 (+0.262) | 2.023 / 2.830 (+0.242) |
| 2 | 12 | Hello Scene | 0.618 / 0.937 | 0.969 / 1.369 (+0.351) | 0.889 / 1.423 (+0.271) | 0.837 / 1.191 (+0.220) |
| 2 | 12 | Flappy Tails | 1.442 / 2.508 | 1.955 / 3.517 (+0.512) | 1.796 / 3.316 (+0.354) | 1.774 / 3.271 (+0.332) |
| 2 | 12 | Eggman’s Sky | 1.695 / 2.472 | 2.145 / 2.986 (+0.451) | 2.020 / 2.866 (+0.326) | 1.978 / 2.790 (+0.284) |
| 2 | 14 | Hello Scene | 0.614 / 0.986 | 1.004 / 1.534 (+0.391) | 0.911 / 1.305 (+0.298) | 0.878 / 1.403 (+0.264) |
| 2 | 14 | Flappy Tails | 1.433 / 2.467 | 1.812 / 2.795 (+0.379) | 1.810 / 3.452 (+0.378) | 1.703 / 3.310 (+0.270) |
| 2 | 14 | Eggman’s Sky | 1.668 / 2.448 | 2.180 / 3.356 (+0.512) | 2.100 / 3.132 (+0.432) | 2.065 / 3.288 (+0.397) |

All twelve long frames came in the first two rounds on Android 12.
Six used an isolated session, four used separate callbacks and two
used batched callbacks. Eleven had already exceeded the budget when
the host received the draw list. The slowest frame took 49.222 ms in
Flappy Tails with batched callbacks, including 48.158 ms before GL.
On the fresh Android 12 emulator the slowest frame took 5.851 ms.

The Android 12 session median for Hello Scene barely changed between
runs (0.856 and 0.837 ms), while its 99th percentile
went from 5.588 to 1.191 ms. The timer includes worker scheduling and
IPC waits. It cannot identify the cause of a stall.

### Unpaced frame preparation

| Run | Android | Example | In process | Mod, two calls | Mod, batched | Session |
| --- | --- | --- | ---: | ---: | ---: | ---: |
| 1 | 12 | Hello Scene | 0.020 / 0.165 | 0.215 / 0.357 (+0.195) | 0.144 / 0.344 (+0.125) | 0.136 / 0.221 (+0.117) |
| 1 | 12 | Flappy Tails | 0.256 / 0.761 | 0.593 / 1.317 (+0.337) | 0.550 / 1.354 (+0.294) | 0.494 / 1.545 (+0.238) |
| 1 | 12 | Eggman’s Sky | 0.764 / 1.314 | 1.128 / 2.187 (+0.364) | 0.982 / 1.864 (+0.218) | 0.946 / 1.757 (+0.182) |
| 1 | 14 | Hello Scene | 0.018 / 0.071 | 0.223 / 0.406 (+0.204) | 0.153 / 0.236 (+0.135) | 0.140 / 0.231 (+0.122) |
| 1 | 14 | Flappy Tails | 0.240 / 0.575 | 0.570 / 1.150 (+0.330) | 0.471 / 0.842 (+0.230) | 0.452 / 0.877 (+0.211) |
| 1 | 14 | Eggman’s Sky | 0.744 / 1.115 | 1.007 / 1.616 (+0.263) | 0.912 / 1.616 (+0.168) | 0.886 / 1.377 (+0.142) |
| 2 | 12 | Hello Scene | 0.019 / 0.105 | 0.202 / 0.285 (+0.183) | 0.147 / 0.318 (+0.128) | 0.131 / 0.183 (+0.112) |
| 2 | 12 | Flappy Tails | 0.232 / 0.564 | 0.573 / 1.074 (+0.341) | 0.497 / 1.002 (+0.264) | 0.470 / 0.986 (+0.237) |
| 2 | 12 | Eggman’s Sky | 0.745 / 1.141 | 1.001 / 1.671 (+0.256) | 0.931 / 1.724 (+0.186) | 0.902 / 1.525 (+0.157) |
| 2 | 14 | Hello Scene | 0.018 / 0.060 | 0.232 / 0.323 (+0.214) | 0.153 / 0.232 (+0.135) | 0.141 / 0.235 (+0.123) |
| 2 | 14 | Flappy Tails | 0.238 / 0.493 | 0.557 / 1.057 (+0.319) | 0.471 / 0.809 (+0.233) | 0.448 / 0.801 (+0.210) |
| 2 | 14 | Eggman’s Sky | 0.737 / 1.068 | 0.998 / 1.756 (+0.261) | 0.903 / 1.451 (+0.166) | 0.880 / 1.313 (+0.143) |

Twelve of 230,400 unpaced samples exceeded 16.67 ms. There were six
on each Android 14 run and none on Android 12. One ran in process.
The slowest took 22.249 ms in the Eggman’s Sky session. These are
separate samples from the rendering test.

In this longer input sequence, the average transfer was 3,028 bytes
for Hello Scene, 64,343 for Flappy Tails and 104,674 for Eggman’s Sky.
Flappy Tails averaged 1,340 commands per frame against 314 for
Eggman’s Sky. Despite moving fewer bytes, Flappy Tails had higher
median session overhead in all four unpaced comparisons.

### Startup and memory

| Run | Android | Placement | Bind (ms) | First frame (ms) | Worker PSS (MiB) | Combined PSS (MiB) |
| --- | --- | --- | ---: | ---: | ---: | ---: |
| 1 | 12 | In process | – | 44.4 | – | 68.2 |
| 1 | 12 | Mod, two calls | 14.2 | 86.6 | 34.5 | 87.6 |
| 1 | 12 | Mod, batched | 15.4 | 81.9 | 34.3 | 87.0 |
| 1 | 12 | Session | 15.1 | 82.4 | 38.5 | 87.8 |
| 1 | 14 | In process | – | 37.0 | – | 55.5 |
| 1 | 14 | Mod, two calls | 30.9 | 97.6 | 26.9 | 72.5 |
| 1 | 14 | Mod, batched | 31.9 | 90.9 | 26.7 | 72.5 |
| 1 | 14 | Session | 33.2 | 111.5 | 35.3 | 76.4 |
| 2 | 12 | In process | – | 36.0 | – | 69.0 |
| 2 | 12 | Mod, two calls | 15.0 | 79.7 | 33.2 | 84.3 |
| 2 | 12 | Mod, batched | 14.1 | 82.5 | 33.9 | 86.4 |
| 2 | 12 | Session | 14.1 | 85.7 | 38.9 | 87.2 |
| 2 | 14 | In process | – | 37.9 | – | 57.4 |
| 2 | 14 | Mod, two calls | 32.1 | 103.6 | 26.7 | 71.1 |
| 2 | 14 | Mod, batched | 36.2 | 95.0 | 26.6 | 72.8 |
| 2 | 14 | Session | 33.7 | 104.6 | 35.5 | 74.7 |

Each value is the median of 12 rendered trials in one run for that
placement and Android version. First frame includes service binding where
applicable, scene and renderer setup, and the first draw. The app and
offscreen context are already running. Each isolated trial gets a fresh
worker while the host stays alive.
Combined memory is the sum of the host and worker
[proportional set sizes](https://developer.android.com/reference/android/os/Debug#getPss())
per trial, sampled just before shutdown. Peak memory may be higher.

Across both runs an isolated session added 17.3–20.9 MiB of combined
PSS and 38.0–74.4 ms to the first draw. The batched mod service added
15.4–18.8 MiB and 37.5–57.0 ms. These are differences between the
unrounded medians.

## Why we reran the comparison on `next`

[PR #986](https://github.com/OpenGGF/OpenGGF/pull/986) changed the renderer
and callbacks after the original benchmark. The renderer can now pack
small static pictures into one texture when their placement and the
projection preserve the pixel grid. See the [rendering checks](2026-12-20-android-rendering-parity.md).

We found two problems in the original probe (`f0385894ee`). The projection
flipped the picture a second time. Every placement agreed on the same
upside-down result, and the new renderer would have skipped the atlas.
The receiver also recreated every image as a streaming image. Even with
the projection corrected, that would have kept static artwork out of
the atlas in the isolated runs.

We now use the engine’s `OrthoMatrix.ortho2D` and carry the image type with
each block of pixels. Reusing a static picture keeps its identity. Trying
to change its pixels or type fails the trial. After the last timed draw we
render a two-pixel marker and check for red above blue at the top left.
The corrected APK passed. An Android 14 control build with the original
projection failed this check. Both the probe and the engine
changed, so these results supersede the original figures.

## What actually ran

The [standalone APK](https://github.com/OpenGGF/OpenGGF/tree/5a91f4c9c11123e7400bcaceca7242e3cf5e90bb/android/sandbox-bench) builds three existing
Java examples with the Android engine rewrite, record index and D8. It needs
no ROMs or game saves. The probe instantiates scene classes directly, so
setup times exclude mod discovery, verification and class loading from an
external archive. The APK has its own package name and requests no Android
permissions.

All paths run `GameLoop.step()` in `MOD_SCENE` and use the same trusted
`SceneRenderer` for the graphics test. We changed where the work ran.

| Mode | Main process | Isolated process | Synchronous Binder calls per tick |
| --- | --- | --- | ---: |
| LOCAL | Game loop, scene, renderer | None | 0 |
| SPLIT | Game loop and proxy scene, renderer | Scene host and example, separate update and draw | 2 |
| BATCH | Game loop and proxy scene, renderer | Scene host and example, update and draw together | 1 |
| SESSION | Input source and renderer | Game loop, scene host and example | 1 |

The callback proxy sends the held and newly pressed buttons these scenes
use. A second `ModSceneHost` in the worker provides the scene context and
records draw calls. Batching assumes one draw per update and no change in
observable game state between them. A real engine can skip draws or render
an old frame during a transition. This shortcut needs a narrower contract
before it could become a default.

Each remote trial binds a fresh [isolated service](https://developer.android.com/guide/topics/manifest/service-element#isolated).
One worker thread owns all callbacks. Only the Binder control messages and
a 1 MiB shared frame buffer cross the boundary. Static images travel on
first use. Changed images travel in full. The host copies the written
portion into private memory before checking lengths, image IDs, dimensions,
pixel and command limits, finite coordinates and clip rectangles.
The measured cost includes both copies and decoding.

- **Hello Scene** runs and jumps between two rings. With no ROM, the
  example draws primitives and text.
- **Flappy Tails** runs the classic route on autopilot with seed 42 and
  the example's built-in fallback drawing.
- **Eggman's Sky** animates the title screen. Its 200 × 112 software image
  alone changes 89,600 bytes per frame. This exercises streaming pixels
  alongside the user interface.

## How we measured

Both emulator images used the same non-debuggable, locally signed APK.
Its SHA-256 was
`0e2a3ecc7fdba4f2726920f1f5a20e50a9d1c7977f15f4bc6ae41c845cf74924`.
The build used JDK 25, Android build tools 37.0.0 and D8.
`apksigner verify` passed. The probe uses ART’s `speed` compilation
mode and skips the game’s R8 shrinker.

We ran each full comparison twice, each time in its own exclusive
`agent-run` slot on a Ryzen 9 9950X with KVM. Android Emulator 37.3.10
used four x86-64 virtual CPUs and a 400 × 224 GLES 3 pbuffer on SwiftShader.
Android 12 ran `SE1A.220826.006.A1` (API 31) and Android 14 ran
`UE1A.230829.036.A1` (API 34). Scheduling, memory pressure,
battery, heat and GPU behaviour on an ARM phone can differ.

We rotated the four placements through each position once per example
over four rounds. We used the same inputs from tick zero on each run.
Each cell pools four rounds for one scene, Android version and placement.
Timing uses `System.nanoTime()` in the host, including IPC waits.

- **Preparation** covers input delivery through the draw list being ready
  in host memory. Each trial ran 400 warm-up ticks and 1,200 measured ticks
  without pacing or rendering. That gives 4,800 samples per cell.
- **Rendering** covers that same path plus the engine renderer and
  `glFinish()`. Each trial ran 180 warm-up ticks and 360 measured ticks,
  with starts spaced at least 1/60 second apart. That gives 1,440 samples
  per cell. Sleeps are outside the timer. The pbuffer doesn't model Android's
  compositor, frame queue or input latency. Compare placements within a row.
  The preparation and rendering tests cover different lengths of play.

After timing each frame we re-encoded the host's draw list and updated a
CRC32 over all commands and changed pixels, including warm-up. We also
checked the rendered RGBA pixels every 60 ticks and on the last tick.
Those checks can still affect cache behaviour and garbage collection.
All scene checksums matched across placements, rounds, runs and both images.
The JVM also round-tripped 1,600 frames per example byte for byte.
Flappy Tails reached 2,879 draws. The first 2,048-draw cap confused the
renderer batch size with a frame limit. The final limit is 4,096 draws
and the same 1 MiB byte cap applies throughout.

## Scope and risks

These numbers cover a single foreground mod scene. No stock level,
object callbacks, rewind, live audio, touch UI, display compositor,
network access or persistent game storage ran. A full game session containing
several mods would also let those mods affect one another inside the worker.
The proxy implements the exercised scene interface only. It cannot transport
arbitrary Java references or engine patches.

The isolation check requires `Process.isIsolated()`, a separate UID and
PID, and failure to open a host-private file. The host reads a known byte
before the test, compares the worker's path with its own and reads the
byte again after each check. The original Android 14 preflight stopped on
`ENOENT`. [Android can omit the app's data directory from an isolated process](https://android.googlesource.com/platform/frameworks/base/%2B/refs/heads/android11-mainline-release/services/core/java/com/android/server/am/ProcessList.java#2037).
All 288 timed worker trials returned `ENOENT`. The harness also accepts
`EACCES` and `EPERM`.

At the time of this experiment the Android game admitted only prelinked
code. The benchmark APK contained only fixed examples. A hostile worker
could still hang a synchronous call, produce misleading frames or misuse
a capability the host shared. We recommended keeping external code loading
disabled until the game could enforce deadlines and resource budgets,
recover from worker death and mediate file, audio and network requests.
See the [Android example build](../../../../android/README.md#build-with-example-mods).

## Repeating the comparison

If your clone lacks the benchmark, run `git fetch origin refs/pull/1018/head`.
Use a separate checkout of [`5a91f4c9c1`](https://github.com/OpenGGF/OpenGGF/commit/5a91f4c9c11123e7400bcaceca7242e3cf5e90bb)
with the [Android build prerequisites](https://github.com/OpenGGF/OpenGGF/blob/5a91f4c9c11123e7400bcaceca7242e3cf5e90bb/android/README.md#build) from that revision.
Set `ANDROID_COMPILE_SDK=37.0` when the platform directory is named
`android-37.0`. The build uses its own output directory and local signing
key under `target/android/sandbox-bench/`. Run the following from the
repository root. Set `ANDROID_SERIAL` to the serial shown by `adb devices`
for a dedicated test device. The runner installs or replaces only
`com.openggf.android.sandboxbench` and leaves it installed for reruns.

```sh
python3 -B -m unittest discover -s android/sandbox-bench
agent-run --label "OpenGGF isolated scene probe build" --cores 13 --mem 3G --est 3m --java-cores -- \
  python3 android/sandbox-bench/build.py

probe=android/sandbox-bench/run.py
out=target/android/sandbox-bench
agent-run --label "OpenGGF isolated scene prep" --exclusive --cores 5 --mem 4G --est 2m -- \
  python3 "$probe" --serial "$ANDROID_SERIAL" --compile-speed --rounds 4 --warmup 400 --frames 1200 "$out/prepare.json"
agent-run --label "OpenGGF isolated scene GLES" --exclusive --cores 5 --mem 4G --est 6m -- \
  python3 "$probe" --serial "$ANDROID_SERIAL" --compile-speed --rounds 4 --warmup 180 --frames 360 \
    --render --paced "$out/render.json"
python3 "$probe" --read "$out/render.json"
```

Use different output paths for each device and run. Repeat both commands
with the same APK on fresh emulators. Keep all flags unchanged. The
`--compile-speed` option requests ART ahead-of-time compilation of the probe.
A failed request stops the run. The JSON files include the device build,
APK digest and every frame duration. The reader rejects incomplete trials
and mismatched output.

### Replaying the probe on a later engine

On 24 December we tried the benchmark with `next` at [`d76af34180`](https://github.com/OpenGGF/OpenGGF/commit/d76af3418010ea3268b6b20dcc049df86de30b12).
The [probe](https://github.com/OpenGGF/OpenGGF/blob/5a91f4c9c11123e7400bcaceca7242e3cf5e90bb/android/sandbox-bench/src/com/openggf/mods/code/BenchOwner.java#L12-L16)
created each scene without its message catalogue, so Flappy Tails drew
message IDs in place of labels. At tick 1,049 the JVM check stopped when
4,530 draw commands exceeded the limit of 4,096. We loaded the bundled
catalogues in a temporary copy and kept the same limit. Flappy Tails
peaked at 2,879 draws again and all 4,800 frame round trips passed.
This check produced no new Android timings.
