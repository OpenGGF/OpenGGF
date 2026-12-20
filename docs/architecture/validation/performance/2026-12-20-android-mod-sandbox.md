# Android mod isolation cost

Can we run an existing Java mod outside the Android app's trusted process
and still afford a 60 Hz frame? We tried three unchanged example scenes on
Android 12 and 14 emulators. A 60 Hz frame has 16.67 ms available.

**Start with an isolated game session for mods that need to share live engine
objects.** It added 0.155–0.277 ms to the median rendered frame and kept
the game loop next to the mod. A separate mod service with batched callbacks
was close at 0.217–0.347 ms. It can give each independent mod its own
identity. Sending update and draw separately cost 0.324–0.438 ms.

The session was the fastest isolated design in five of six rendered
comparisons. The two one-call designs were always within 0.10 ms. Their order
can change across rounds. Choose the boundary according to what should
be protected. A mod in the session can affect everything in that session.

## Frame times

Cells show **median / 99th percentile in milliseconds**, followed by the
change in median from the matching in-process run. Differences use the
unrounded samples. Percentiles use nearest rank.

### Paced offscreen rendering

| Android | Example | In process | Mod, two calls | Mod, batched | Session |
| --- | --- | ---: | ---: | ---: | ---: |
| 12 | Hello Scene | 0.475 / 0.770 | 0.799 / 1.343 (+0.324) | 0.694 / 1.183 (+0.219) | 0.674 / 1.175 (+0.199) |
| 12 | Flappy Tails | 1.403 / 2.268 | 1.831 / 2.844 (+0.427) | 1.729 / 2.959 (+0.325) | 1.653 / 2.631 (+0.249) |
| 12 | Eggman’s Sky | 1.956 / 2.886 | 2.296 / 3.241 (+0.341) | 2.205 / 3.116 (+0.250) | 2.151 / 3.127 (+0.196) |
| 14 | Hello Scene | 0.479 / 0.830 | 0.838 / 1.479 (+0.358) | 0.697 / 1.251 (+0.217) | 0.733 / 1.390 (+0.253) |
| 14 | Flappy Tails | 1.362 / 2.396 | 1.800 / 3.526 (+0.438) | 1.710 / 3.663 (+0.347) | 1.640 / 3.345 (+0.277) |
| 14 | Eggman’s Sky | 1.893 / 2.813 | 2.220 / 3.391 (+0.327) | 2.145 / 3.526 (+0.252) | 2.047 / 2.992 (+0.155) |

All 34,560 timed frames finished in under 16.67 ms. The slowest took
6.315 ms. The tail deserves a closer look on a phone. On Android 14,
Flappy Tails went from 2.396 ms at p99 to 3.663 ms with batched
callbacks and 3.345 ms in an isolated session. The corresponding increases
were 1.267 ms and 0.949 ms. These are differences between percentiles.
Actual display pacing needs a device test.

### Unpaced frame preparation

| Android | Example | In process | Mod, two calls | Mod, batched | Session |
| --- | --- | ---: | ---: | ---: | ---: |
| 12 | Hello Scene | 0.019 / 0.070 | 0.208 / 0.291 (+0.189) | 0.147 / 0.226 (+0.128) | 0.125 / 0.173 (+0.106) |
| 12 | Flappy Tails | 0.255 / 0.490 | 0.569 / 1.078 (+0.314) | 0.497 / 0.930 (+0.242) | 0.471 / 0.854 (+0.216) |
| 12 | Eggman’s Sky | 0.716 / 1.045 | 0.984 / 1.559 (+0.269) | 0.902 / 1.352 (+0.186) | 0.882 / 1.394 (+0.166) |
| 14 | Hello Scene | 0.018 / 0.069 | 0.227 / 0.320 (+0.209) | 0.152 / 0.222 (+0.134) | 0.135 / 0.260 (+0.117) |
| 14 | Flappy Tails | 0.252 / 0.459 | 0.561 / 1.018 (+0.309) | 0.480 / 0.861 (+0.229) | 0.452 / 0.767 (+0.201) |
| 14 | Eggman’s Sky | 0.733 / 1.057 | 0.955 / 1.449 (+0.223) | 0.887 / 1.417 (+0.154) | 0.866 / 1.256 (+0.133) |

One of 115,200 timed preparation samples exceeded a 60 Hz budget. It took
17.529 ms in the Android 14 Eggman's Sky session. The cause is unknown.
The same scene's p99 there was 1.256 ms. Across all six comparisons,
batching saved 0.061–0.082 ms at the median. Moving the game loop into the
worker saved another 0.017–0.028 ms.

Average handoff size was 3,028 bytes for Hello Scene, 64,343 for Flappy
Tails and 104,670 for Eggman's Sky. Flappy Tails averaged 1,340 commands
per frame against 314 for Eggman's Sky. The largest byte count did not
produce the largest overhead.

## Startup and memory

| Android | Placement | Bind (ms) | First frame (ms) | Worker PSS (MiB) | Combined PSS (MiB) |
| --- | --- | ---: | ---: | ---: | ---: |
| 12 | In process | – | 34.5 | – | 64.9 |
| 12 | Mod, two calls | 13.2 | 75.6 | 32.0 | 82.4 |
| 12 | Mod, batched | 13.6 | 76.1 | 31.7 | 83.0 |
| 12 | Session | 14.2 | 79.7 | 37.1 | 84.5 |
| 14 | In process | – | 41.3 | – | 57.5 |
| 14 | Mod, two calls | 36.9 | 99.7 | 27.1 | 73.6 |
| 14 | Mod, batched | 35.6 | 94.8 | 27.1 | 71.8 |
| 14 | Session | 36.2 | 106.9 | 35.5 | 77.8 |

Each value is the median of 12 rendered trials per placement and Android
version. First frame includes service binding where applicable, scene and
renderer setup, and the first draw. The app and offscreen context are already
running. Each trial gets a fresh worker while the host stays alive.
Combined memory is the sum of the host and worker
[proportional set sizes](https://developer.android.com/reference/android/os/Debug#getPss())
per trial, sampled just before shutdown. Peak memory may be higher.
A session added roughly 20 MiB and 45–66 ms to the first frame relative to
in-process play.

## What actually ran

The [standalone APK](../../../../android/sandbox-bench/) builds three existing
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

The base was `next` at `43d1c48ca0`. We used one non-debuggable, locally
signed APK for both images. Its SHA-256 was
`710ef5b3057f2ab7a8632c011f2f2156490ea605a9f89f33f4683dfe618dc7c5`.
The build used JDK 25, Android build tools 37.0.0 and D8. The probe runs
with ART's `speed` compilation mode. It does not use the game's R8 shrinker.
A clean rebuild passed `apksigner verify`. The APK container hash changed,
but all 4,456 extracted entries matched byte for byte, including the four
DEX files.

Each Android version ran in its own exclusive `agent-run` slot on a Ryzen 9
9950X with KVM. Android Emulator 37.3.10 ran four virtual CPUs, with a
400 × 224 GLES 3 pbuffer on SwiftShader. The Android 12 image was
`SE1A.220826.006.A1` (API 31) and Android 14 was `UE1A.230829.036.A1`
(API 34). These are x86-64 emulator results. Scheduling, memory pressure,
battery, heat and GPU behaviour on an ARM phone can differ.

We rotated the four placements through each position once per example
over four rounds. We used the same inputs from tick zero on each run.
Each cell pools all four rounds for one scene, Android version and placement.
Timing uses `System.nanoTime()` in the host, including IPC waits.

- **Preparation** covers input delivery through the draw list being ready
  in host memory. Each trial ran 400 warm-up ticks and 1,200 measured ticks
  without pacing or rendering. That gives 4,800 samples per cell.
- **Rendering** covers that same path plus the engine renderer and
  `glFinish()`. Each trial ran 180 warm-up ticks and 360 measured ticks,
  with starts spaced at least 1/60 second apart. That gives 1,440 samples
  per cell. Sleeps are outside the timer. The pbuffer doesn't model Android's
  compositor, frame queue or input latency. Compare placements within one
  table because the two runs cover different parts of the input sequence.

After timing each frame we re-encoded the host's draw list and updated a
CRC32 over all commands and changed pixels, including warm-up. We also
checked the rendered RGBA pixels every 60 ticks and on the last tick.
Those checks can still affect cache behaviour and garbage collection.
All scene checksums matched between placements, rounds and both images.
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
byte again after each check. The first Android 14 preflight stopped on
`ENOENT`. [Android can omit the app's data directory from an isolated process](https://android.googlesource.com/platform/frameworks/base/%2B/refs/heads/android11-mainline-release/services/core/java/com/android/server/am/ProcessList.java#2037).
All 144 worker trials returned `ENOENT`. The harness also accepts `EACCES`
and `EPERM`.

The APK contains only fixed examples. A hostile worker could still hang a
synchronous call, produce misleading frames or misuse a capability the
host shares. A shipping design needs independently enforced deadlines,
recovery on worker death, resource budgets and explicit mediation of file,
audio and network requests. Keep external code loading disabled in the game
while these are open.

## Repeating the comparison

Use the prerequisites in [the Android guide](../../../../android/README.md#build).
Set `ANDROID_COMPILE_SDK=37.0` when the platform directory is named
`android-37.0`. The build uses its own output directory and local signing
key under `target/android/sandbox-bench/`. Run the following from the
repository root. Set `ANDROID_SERIAL` to the serial shown by `adb devices`
for a dedicated test device. The runner installs or replaces only
`com.openggf.android.sandboxbench` and leaves it installed for reruns.

```sh
python3 -B -m unittest discover -s android/sandbox-bench
agent-run --label "OpenGGF isolated scene probe build" --cores 8 --mem 3G --est 3m --java-cores -- \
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

Use new result paths per device and run. `--compile-speed` requests ART
ahead-of-time compilation of the probe. A failed request stops the run.
The two JSON files include the device build, APK digest and every frame
duration. The reader rejects incomplete trials and mismatched output.
