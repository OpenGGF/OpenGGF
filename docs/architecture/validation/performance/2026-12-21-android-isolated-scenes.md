# Isolated Android startup scenes

21 December 2026 • OpenGGF 0.9 prerelease • [Original build and device checks](https://github.com/OpenGGF/OpenGGF/blob/a95c8abda4bffe352d9025414ac4c58dab18d280/android/README.md#check-scene-isolation)

This report records the three-scene prototype at `a95c8abda4`. The later [game worker experiment](https://github.com/OpenGGF/OpenGGF/blob/cb0a0078da625093af2f23d3dd6622d2141773fa/tools/mod-isolation/README.md) used a different protocol. Neither experiment ships in 0.8.

## Scope

The example APK runs Hello Scene, Flappy Tails and Eggman's Sky in separate
[isolated Android services](https://developer.android.com/guide/topics/manifest/service-element).
Each visit has its own process and UID. The host registers a proxy before
the example's Java entrypoint can run. The worker performs the actual
registration and owns the scene's game loop. All three example projects
are unchanged.

The APK and its build are trusted. Only verified, prelinked examples can
register. The other 19 approved entrypoints keep their in-process access.
Unknown entrypoints fail registration. A failed worker cannot trigger a
retry in the app process. The ordinary APK leaves out the example catalog
and the worker.

| Capability | Host rule |
| --- | --- |
| Time and input | The host schedules ticks and pictures. Each tick carries mapped controller actions, pointer state and the state of scene keys. |
| Cartridge art | Copy the logical S3&K cartridge into memory. Eggman's Sky also gets S1 and S2 when available. The worker sees the cartridge bytes. The host sends no filesystem paths. |
| Saves | Resolve fixed slot numbers against the active owner's existing storage. Limit each file to 1 MiB. Each visit has a budget of eight writes and 2 MiB per one-second window. |
| Audio | Resolve numeric song and effect IDs on the host. Only Eggman's Sky can request local named clips. |
| Drawing | Copy each shared packet into host memory before parsing. Bound the packet to 8 MiB, the picture to 32,768 quads and 64 screenfuls of visible area, and live handles to 2,048 images and 4,194,304 pixels. |
| Failure | Allow 3 s to bind, 4 s for the open exchange, 1.5 s for ordinary exchanges and 0.5 s to close. A disconnect, invalid reply or timeout aborts the visit through the existing mod fault boundary. |

A one-way Binder call hands the worker a socket and shared memory. The
host checks sequence numbers, message types, payload sizes and flags. It
handles at most 32 nested requests and 2 MiB of request and response data
per exchange, in addition to the cartridge or picture packet. The deadlines
bound waiting for the worker. They do not pre-empt host filesystem calls or
enforce a hard CPU or memory limit on the process.

## Why these three

Of the 22 examples in this checkout, 11 register a startup scene. The three
admitted here need no asset files during registration and can use the
operations listed above. Each service receives an empty mod asset root.
Providing a generic file reader would give it more authority than it needs.

The other eight startup scenes need at least the following work before
they can move. This list comes from their source, without running them in
a worker.

| Example | Additional requirements |
| --- | --- |
| [Robotnik Tower Defense](../../../../examples/robotnik-tower-defense/src/main/java/towerdefense/TowerDefenseMod.java), Starfall Frontier, Slay the Robotnik, Three Islands and Super Sonic Bros | Supply bounded, read-only files from the verified archive at registration. These include fonts, game data and audio. Review each scene's save and media calls too. |
| [Sitar Hero](../../../../examples/sitar-hero/src/main/java/sitarhero/SitarScene.java) | Support multiple base games, timestamped physical input and asynchronous music preparation. |
| [Starpost Valley](../../../../examples/starpost-valley/src/main/java/starpost/StarpostValleyMod.java) and [Typing of the Hedgehog](../../../../examples/typing-of-the-hedgehog/src/main/java/typinghog/TypingHedgehogMod.java) | Coordinate gameplay services, object or zone registration and transitions between the scene and the game. |

The remaining 11 examples use other registration paths. A startup scene
proxy cannot isolate those callbacks.

## Why draw on demand

The [original benchmark](https://github.com/OpenGGF/OpenGGF/pull/1018)
paired every update with a picture. The window can draw before the first
tick, skip pictures while catching up, or redraw without a tick. Preserve
each update, including its button edges and menu repeat. Only encode a
picture on a drawing request.

On a simulated clock each update costs 2 ms and each picture costs 23 ms.
One picture takes a further 42 ms. We drove the installed scheduler with
750 ms of warm-up and three more seconds per scene. The counts include
warm-up. The simulated clock cannot predict a phone's frame rate.

| Source | Updates | Pictures | Most updates between pictures |
| --- | ---: | ---: | ---: |
| `next` plus this change | 148 | 149 | 1 |
| Same change with the five PRs below | 222 | 142 | 4 |

The separate integration checkout combined the previous
[experiment](https://github.com/OpenGGF/OpenGGF/pull/1018),
[frame pacing](https://github.com/OpenGGF/OpenGGF/pull/1027),
[sprite preparation](https://github.com/OpenGGF/OpenGGF/pull/1029),
[terrain](https://github.com/OpenGGF/OpenGGF/pull/1042) and
[title card](https://github.com/OpenGGF/OpenGGF/pull/1049) snapshots at
`5a91f4c9c1`, `b149ddb56f`, `9e18bf49ec`, `8246cb1477` and `60af038c7e`.
All three scenes passed in the combined Android 12 app. The integration
also passed 223 focused tests, the cartridge replay and the APK portability
check. The changes are independently reviewable.

## The expensive menu

Starting a flight as soon as Play appeared missed a failure during the title
fade. Outlined menu text uses thousands of small fills. The initial 8,192
operation cap rejected a normal draw. Waiting for the fade and visiting
Records exposed up to 13,469 operations without cartridge art. Keep the
separate area, packet and image limits even with the larger operation cap.

Sending every rectangle again was costly. In a short Android 12 run,
28 of 64 isolated menu frames exceeded 16.67 ms. The encoder now compares solid
fills from the end of the list. When the number of background sprites
changes, text at the end can still match. Each consecutive set of matches
takes one run length. The host verifies the range, rejects image references
and charges every reused rectangle against both the operation and area
limits. The idle menu packet at update 60
fell from 554,548 bytes to 316 bytes. The same short test then recorded two
slow frames. Both short runs used shared host capacity. Use the dedicated
runs below to estimate the current cost.

## Cost in the example APK

The comparison uses this change on `next` at `7e359afc18`. Each system
ran the same non-debuggable example APK on a fresh AOSP x86-64 guest with
two virtual CPUs, KVM, Android Emulator 37.3.10 and SwiftShader GLES 3.0.
The Android 12 image (`SE1A.220826.006.A1`) used 2 GiB. The emulator
raised the Android 14 image (`UE1A.230829.036.A1`) to 2.5 GiB.
Compare placements within each system. Both runs had exclusive use of the
shared build queue.

Compile both installed packages in speed mode before the
[full timing check](https://github.com/OpenGGF/OpenGGF/blob/a95c8abda4bffe352d9025414ac4c58dab18d280/android/README.md#check-scene-isolation).

```sh
adb shell cmd package compile -m speed -f com.openggf.android.dev
adb shell cmd package compile -m speed -f com.openggf.android.dev.test
adb shell am instrument -w -e timing full com.openggf.android.dev.test/com.openggf.android.scene.SceneIsolationCheck
```

Alternate which placement runs first. Warm up for 120 frames and record 360
more per visit at a requested 60 Hz. Each sample starts before the host
step and ends after GLES completes the 400 × 224 picture. Compare two CRC32
checksums per visit, one over the commands of every picture and one over
pixels sampled every 30 frames and on the last frame. These checks take
place outside the timer. A known two-pixel image checks orientation before
the first trial.

Hello Scene moves and jumps. Flappy Tails and Eggman's Sky run their
animated titles, avoiding wall-clock seeds for new expeditions.

All times are in milliseconds. Local and isolated frame times are medians
of four visit medians. The p95 and p99 columns show the median of the four
isolated visit percentiles. For each added cost, subtract the local time
from the isolated time in the same round, then take the median of those
differences. This can differ from subtracting the two displayed medians.

The tick cost is part of the frame cost. First draw includes opening a
fresh scene and its first tick. Slow counts show frames over 16.67 ms,
local / isolated, out of 1,440 frames each.

| API | Scene | Local | Isolated | Added per frame | p95 | p99 | Slow | Added per tick | Added to first draw |
| --- | --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| 31 | Hello Scene | 0.81 | 1.22 | 0.42 | 1.67 | 2.21 | 0 / 0 | 0.32 | 34.66 |
| 31 | Flappy Tails | 7.34 | 8.31 | 1.47 | 11.14 | 12.89 | 1 / 7 | 0.33 | 37.68 |
| 31 | Eggman’s Sky | 2.05 | 2.70 | 0.58 | 3.93 | 4.90 | 0 / 0 | 0.32 | 33.85 |
| 34 | Hello Scene | 0.79 | 1.24 | 0.45 | 1.72 | 2.47 | 0 / 0 | 0.33 | 44.43 |
| 34 | Flappy Tails | 5.97 | 7.10 | 1.11 | 9.57 | 11.40 | 0 / 0 | 0.27 | 60.78 |
| 34 | Eggman’s Sky | 2.02 | 2.68 | 0.67 | 3.84 | 4.72 | 0 / 0 | 0.24 | 47.25 |

All 48 visits produced matching drawing and pixel checksums for the same
scene, including across Android versions. Both runs together measured
17,280 frames. The isolated scenes added 0.24–0.33 ms per tick and
0.42–1.47 ms per rendered frame. Opening a new worker added 34–61 ms to
the first draw.

Flappy Tails on Android 12 accounted for all eight frames over 16.67 ms.
Seven occurred in its first isolated visit and one in its first local
visit. The slowest isolated frame took 21.81 ms. On Android 14 the
slowest isolated frame was 16.43 ms. Four pairs per scene give a small
sample. For the Android 12 Flappy Tails menu the paired differences
ranged from −0.50 to +1.61 ms.

## Failure and lifecycle checks

The matching test APK ran on blank Android 10, 12, 14 and 17 emulators
(API 29, 31, 34 and 37). It checked that a trust decision alone cannot
activate external code and that a mismatched built-in registration fails.
It exercised a stalled socket, invalid UTF-8, invalid slot and owner
requests, a bad sequence number, an actual worker disconnect and a fresh
visit. Hello Scene's first ring reached only its own test save. The app
also cold-started, went to the background and resumed on each emulator.
Android's activity manager recorded five distinct isolated UIDs and all
five worker stops per recovery run. Both timing runs showed 12 separate
isolated UIDs and 12 stops each.

The JVM tests also cover an invalid picture tail, missing or redefined
image handles, oversized live pixel sets across pictures, non-finite
coordinates and excessive drawing. A registration policy failure reaches
the existing per-owner transaction. It retains the error and prevents
another attempt in the same runtime.

## APK checks

Only the example APK contains the worker and 22 example archives. The
service is private and Android marks it as isolated. The ordinary local
and unsigned minified builds contain neither. None of the three includes
the instrumentation classes or requests internet access.

`tools/android/check_portability.py --apk` passed on the example and
ordinary local builds. The minified release check exits with 50 stale
exception entries and zero unreviewed references. Building unmodified
`next` at `7e359afc18` with the same tools produced the same exit status
and exactly the same 50 entries. The exception list is unchanged.

## What remains unverified

These emulator runs cover off-screen drawing. A physical ARM device,
its display compositor, input latency, sustained heat and live audio still
need measurement. The device checks run without installed cartridges.
[The separate cartridge replay](https://github.com/OpenGGF/OpenGGF/blob/a95c8abda4bffe352d9025414ac4c58dab18d280/tools/android/check_scene_sessions.py)
uses the packaged engine with verified S1, S2 and S3&K on the JVM. It
compares the encoded and replayed drawing packets across 4,800 ticks and
3,924 requested pictures, including skipped and repeated draws.

Keep external Java disabled. A downloaded mod would need a separate
loading and distribution design, resource and abuse controls, and a
review of which game data it should receive. Mods sharing a worker
would share that worker's authority. The three visits here never share one.
