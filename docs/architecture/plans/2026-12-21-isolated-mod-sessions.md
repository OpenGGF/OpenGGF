# Isolated mod sessions

Target `next` and the unpublished Mod API candidate. Preserve existing Java source and run the engine and a selected group of mods together. Treat local files, included examples, catalogue entries, their dependencies and data-only content alike. A whole group shares one disposable security principal. The OS, the installed worker image and the small host protocol are in the trusted computing base.

## Seven delivery gates

1. Start a fresh Linux process with private storage, bounded resources, read-only runtime, no host network, no display or audio server, no home or device access, and a fail-closed parent. Exercise containment and teardown.
2. Pass only selected cartridge bytes and package bytes. Run the normal game, rewind and GL pipeline on a worker-owned offscreen context. Exchange fixed-size video, bounded PCM and logical input. Keep save commits under host control, scoped to the precise content. Exercise a complete round trip with real packages and a user cartridge.
3. Apply the same duplex contract to restricted Windows and Android workers. Enforce application-container or isolated-UID restrictions before creator code. Keep executable imports out of Play distributions. Check platform capabilities, dependencies and release builds.
4. Build an independently sandboxed macOS worker. Exercise packaged systems on their respective OS. Leave unavailable transports closed.
5. Exercise malicious lengths, invalid sequences, corrupt archives, stalled workers, resource limits, shutdown, profile separation, capability denial and unprivileged platform startup. Review independently. Carry unverified platform claims forward explicitly.
6. Authenticate catalogue metadata, pin release and dependency bytes, stage outside auto-discovery and support trials without persistence, explicit installs, upgrades and rollback. Do not derive trust from an author name or a catalogue hash alone.
7. Allow only explicitly paired controller input between trusted hosts. Keep identities, peer addresses, raw network traffic and online results out of mod sessions. Mods that require direct network access stay offline.

## Responsibilities and verification

Use the repository queue for Maven, an isolated display or surfaceless EGL for rendering, the Android build and portability checks, and focused platform checks. A platform test requires its real OS. A build or mock alone cannot qualify it.

Credentials, user-selected files, display authorities and signing material stay with the host. The host never treats worker bytes as a path, class, URL, codec, log message, socket destination, save for another profile, or instruction to grant access. The user can stop the worker independently. A failure to start containment must never select in-process mod execution.

## Decisions and discarded approaches

* The [three-scene prototype](../validation/performance/2026-12-21-android-isolated-scenes.md) at `a95c8abda4` made startup scenes portable but still ran 19 example entrypoints in the player. Extending the drawing API would leave live callbacks, patches, registration and assets in the player. Move the whole engine into the worker and present a fixed raster instead. Keep the old results separate from the figures below.
* Do not treat a Java class loader, caller check, API allowlist, hash or signature as a sandbox. A hybrid archive can carry different implementations in JVM and DEX bytecode. Even an included mod gets the same process restrictions. Validation and packaging catch compatibility problems. The player takes its launch policy from the installation.
* Convert Java packages when publishing. The Android build runs the engine rewrites before D8. A strict one-to-one class count rejected legitimate compiler helpers for lambdas and private access. Check that every original class is present, assign generated names to their owner and check collisions. Preserve record component order on the defining class. Refuse unsupported code on older devices.
* Grant the selected packages one game and one save domain. This preserves Java object identity, direct dependencies and synchronous callbacks. A group can affect its own progress. Run unrelated packages separately when they should not share a save or a cartridge. Changing the selected bytes, order or games starts a new profile. Carrying progress across that boundary requires an explicit copy.
* A controller service can share input without providing an arbitrary network channel. Time Attack retains solo bests in mod storage. Multiplayer services that take sockets, identities, chat, uploads or server addresses from game code remain unavailable in an isolated game.

## Local evidence on 21 December

The worktree started at `7e359afc18` on `next` and included the prototype at `a95c8abda4`. The game checks used the replacement worker at `b4f7578a76`. The footer adjustment followed at `a133f8275a`. The [qualification guide](../../../tools/mod-isolation/README.md) gives the commands and scope.

### Linux

On x86-64 CachyOS, [15 launcher tests](../../../tools/mod-isolation/linux/README.md#local-qualification) checked OS restrictions, resource limits and cleanup. A fresh Java fixture could neither read the player's temporary marker nor listen on loopback. Both operations worked in the player control. A normal session saved, a disposable trial left the save unchanged and a new normal session advanced it. This also passed with the three-package release layout.

All 24 packages in the all-mods build started in separate workers and returned a picture and a save acknowledgement without a cartridge. A second pass exercised four packages with one verified cartridge each. Each row is one visit with a fresh JVM on a Ryzen 9 9950X using Mesa llvmpipe. The first picture includes worker startup. After warm-up the probe took intervals between consumed pictures on the player clock. The transfer tail starts after the first read and ends after the last read of the same reply.

| Package and grant | Received frames | First picture | Median interval | p95 interval | Median transfer tail | p95 tail |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| Mica and Talon, S2 | 901 | 1,951 ms | 16.85 ms | 17.16 ms | 50 µs | 85 µs |
| Boss Rush, S3&K | 181 | 1,955 ms | 16.88 ms | 17.92 ms | 86 µs | 192 µs |
| Time Attack, S1 | 151 | 1,996 ms | 16.88 ms | 16.97 ms | 64 µs | 123 µs |
| Hello Scene, S3&K | 301 | 2,087 ms | 16.86 ms | 17.93 ms | 58 µs | 95 µs |

The probe observed changing frames and non-silent PCM on all four visits. It sent Start, held movement and requested rewind in the longest visit. The paced game and the polling interval affect these results. The transfer tail excludes GPU readback, the first chunk and display. Establishing the incremental cost of a full game needs a matched local control. These short runs establish transport and startup behaviour only.

The Linux release packaging check at `144d623e71` ran the archive steps from
the release workflow. The extracted native player passed its member audit
and package checks. On a private display without a cartridge, Time Attack
opened its menu and returned through Save and exit. Boss Rush opened in
a separate trial. End trial returned to the package list.

The [signed catalogue check](../../../tools/mod-isolation/README.md#test-a-signed-catalogue-through-to-playback)
used two temporary keys and a private HTTPS server. It rejected a single
signature, a redirect to an unapproved origin, incorrect bytes of the right
size, stale release bytes and an older signed catalogue. A trial left no
profile. An installed game persisted mod storage. A failed update preserved
the previous package. A successful update rolled back until that version
was revoked. Revocation also applied to a loose copy after reopening the
store offline. The clean version still ran after the server stopped.

### Android

The Android packager converted all 24 desktop packages, retaining each
original entry byte for byte. The example, sideload and standard release
APKs passed build, lint and portability checks. The standard release APK
had no isolated session service, dynamic DEX loader or internet permission.
The other two builds keep the worker, storage and signature provider. The
instrumentation package alone contains the two imported-code fixtures and
the session timing probe.

On Android 10 and 14, the same example APK passed `SessionIsolationCheck` with
`checkAll`, `requireHybrid` and `timing`. The player refused all 22 included
code packages. Each launched in a separate worker. The two systems both
ran a data package from a document provider. Android 10 refused the two
external DEX packages. Android 14 ran them. The checks also covered
isolated UID separation, lack of player file access and internet permission,
a stalled connection, service relaunch, catalogue signatures, a single-use
trial and the save handshake.

The tests used x86-64 emulators with KVM, SwiftShader, three virtual CPUs
and 1,792 MiB of RAM each. They ran concurrently on a shared machine. The
table uses a median across the per-visit measurements for the included
set. Each visit captured 180 pictures at the game shelf and excluded the
first 30 from interval timing. The two runs captured 8,640 pictures in all.
They used no cartridges and did not exercise every route in these mods.

| System and packages | Visits | First picture | Median interval | p95 interval |
| --- | ---: | ---: | ---: | ---: |
| Android 10 included | 22 | 1,585 ms | 16.47 ms | 18.64 ms |
| Android 10 data | 1 | 1,856 ms | 16.30 ms | 18.40 ms |
| Android 14 included | 22 | 1,345 ms | 16.30 ms | 18.56 ms |
| Android 14 data | 1 | 1,715 ms | 17.13 ms | 18.39 ms |
| Android 14 imported Boss Rush | 1 | 1,469 ms | 16.26 ms | 17.36 ms |
| Android 14 imported Time Attack | 1 | 1,398 ms | 16.26 ms | 17.52 ms |

The Android 14 touch check exercised a fresh launch without a cartridge,
the Extras menu, Act Practice, background and resume, pause and save,
the system document picker, installation, trying a data package once
and uninstalling it. The first pass had stranded the game at the file
setup screen and covered menu targets with controls. With `baf965e723`,
the worker opens Extras directly for Act Practice. Only the pause control
appears until entering the mod. The same check caught the edge of the A button
crossing the Back hint at 960×640. Reserve the standard menu footer on
displays where these controls sit inside the picture. The final Android 14
check at `f88642f092` confirmed the clear footer, Back, Send Back to game,
pause on resume, the typing consent prompt and trial exit. The same APK
passed the complete package admission checks on Android 10 and 14.

A separate check used the [sideload distribution](../../../android/README.md#build-a-sideload-distribution).
Without a keystore, Gradle produced an unsigned, non-debuggable APK with
its own application ID. With a temporary test key, the signed APK and its
instrumentation had matching certificates. On both Android 10 and 14, the
signed build repeated the 22 included launches, data import and the two
API-specific creator-code checks. These runs used no distribution key.

### Incremental frame cost

The [paired probe](../../../tools/mod-isolation/README.md#compare-frame-costs)
measures how much time it takes to move a 320×224 picture through the
isolated game pipeline. A trusted fixture renders the same moving rectangle
directly and through the restricted worker, alternating which path goes
first. It waits for GL completion on both paths and checks exact image
equality outside the timed region. The worker path includes sending input,
reading back pixels, sending video and 800 stereo audio frames, copying
the published picture, uploading a texture and drawing it. The worker
uses the normal isolated service on Android and the Linux supervisor on
desktop. No mod, user save or cartridge enters this control.

Each system ran three visits under an exclusive scheduler allocation.
All 7,560 image pairs matched. Each visit discards 120 warm-up pairs
and measures the next 720. The table gives the median of each of the
three visit statistics. Each added time is calculated within a pair
before taking percentiles.

| System | Direct median | Worker median | Added median | Added p95 | Added p99 | Median share of 16.67 ms |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| Linux, Mesa llvmpipe | 0.031 ms | 0.396 ms | 0.364 ms | 0.500 ms | 0.587 ms | 2.2% |
| Android 10, SwiftShader | 0.052 ms | 1.075 ms | 1.015 ms | 1.322 ms | 1.457 ms | 6.1% |
| Android 14, SwiftShader | 0.046 ms | 0.884 ms | 0.821 ms | 1.132 ms | 1.238 ms | 4.9% |

The three added medians ranged from 0.364 to 0.366 ms on Linux,
0.597 to 1.035 ms on Android 10 and 0.812 to 0.880 ms on Android 14.
One Android 10 run was considerably faster than the other two. These
small samples cannot establish an advantage for either Android version.

These are frame pipeline costs. They exclude game simulation, mod CPU
work, display scanout, sound playback and the cost of opening the
worker. They cannot predict frame drops or input latency on a physical
phone.

The [Android placement benchmark](../validation/performance/2026-12-20-android-mod-sandbox.md)
compared separate callbacks, batched callbacks and a worker running both
the scene and the game loop against an in-process baseline. In that test
and the [three-scene prototype](../validation/performance/2026-12-21-android-isolated-scenes.md),
the host rendered draw lists. The different workloads and Android versions
prevent a direct speed comparison with the full game worker.

## Hosted desktop checks

The [platform checks](../../../tools/mod-isolation/platforms.md#hosted-platform-checks)
use a disposable Java fixture before attempting a game. The Windows
Server 2025 runner passed all 31 checks at `7e158120b9` and `176773df5e`.
In the second run the worker allocated 320 MiB of native memory, exceeding
the JVM's 256 MiB direct buffer cap. The next native allocation failed
after 1,440 MiB in total under the 1,536 MiB Job Object limit.

The first Windows game build at `176773df5e` exposed a packaging issue
that the `java.base` fixture could not catch. The real image includes
`java.desktop`, which already supplies `bin/freetype.dll`. Keep that
library intact and bind LWJGL to its own FreeType build by absolute path.
Overwriting either copy would make one consumer depend on another
component's version and build options.

At `ffe3960eb2` the Windows job staged both libraries and received the
game worker's initial handshake. It then failed before the first ready
message. The job now checks the software renderer by itself and can
repeat the disposable fixture with limited diagnostic output. The
player continues to discard worker logs.

The [Windows diagnostic at `c88edd79f8`](https://github.com/OpenGGF/OpenGGF/actions/runs/50935089784/job/157236897912)
passed all 31 containment checks and the standalone Mesa readback.
The game failed in `WindowsLinkSupport.getRealPath` while reopening
the staged archive. Avoid granting the worker access to parents of its
AppContainer directory. Receive each length-delimited package directly
into its own temporary snapshot. Check the stream hash before opening
the ZIP and the saved bytes before reading the manifest. Keep the
entry checks, bytecode validation and cleanup.

At [`0143b8c49b` on Windows](https://github.com/OpenGGF/OpenGGF/actions/runs/50952144094/job/157293904167)
the worker passed package intake and failed opening the renderer. The same
library worked outside the AppContainer. JDK 25's `RawNativeLibraries.load(Path)`
discards the I/O exception from `toRealPath()`. The
[Windows implementation](https://github.com/openjdk/jdk25u/blob/master/src/java.base/windows/classes/sun/nio/fs/WindowsLinkSupport.java#L233-L265)
looks up each path component. Use the validated absolute filename directly
and keep the existing AppContainer grants. Changes to the binding and
desktop worker now trigger the native checks.

On Linux, a test path that threw `AccessDeniedException` from
`toRealPath()` reproduced the same library error with the original
binding. The revised binding rendered all 71,680 expected pixels with
Mesa 25.0.7 without calling that method. It also rejected a relative
name and a ZIP filesystem path spelled exactly like the real library.
The pinned Windows DLL exposed all four OSMesa entry points and imported
only Windows system DLLs directly. These checks leave native loading
inside the AppContainer for the hosted Windows job.

On macOS 15 at `ffe3960eb2`, the standard Java launcher aborted
before the fixture replied. The log recorded denied directory reads but
did not identify the cause of the abort. Keep the home directory and
window services inaccessible. Start the bundled VM through the
[headless JNI entry point](../../../tools/mod-isolation/macos/src/headless_jvm.c)
after applying the sandbox. The call into HotSpot and the binary fixture
protocol worked on Linux. Cross-compilation for both Mac architectures
checks the C code only. macOS enforcement and hardened signing need
separate evidence.

At `c88edd79f8` the macOS host refused direct invocation, then aborted in
the restricted launch before the first message from the VM loading thread.
Changing the Java launcher alone did not fix startup. The helper deliberately
tries to open the user's home to prove denial. The other denial, on `/`,
matches the [root read experiment](https://pkg.go.dev/cloudeng.io/macos/machutils/seatbelt/sbpl).
Allow reading the root directory itself. This exposes top-level names.
Keep reads of `/Users` and `/Volumes` denied and require both checks in
the [platform report](../../../tools/mod-isolation/platforms.md#hosted-platform-checks).

[The macOS 15 job at `07a43b1524`](https://github.com/OpenGGF/OpenGGF/actions/runs/50949584983/job/157285404224)
started the VM and confirmed both directory denials. Three checks failed.
The worker loaded a library from scratch despite `(deny default)`. Deny
executable file mappings explicitly and verify both scratch and runtime
permissions before starting the VM. Killing the launcher left the worker
and scratch behind. The reaper could read the same EOF event indefinitely
before it reached the kill. Read the pipe directly and reserve its event
queue for worker exit. Require the reaper itself to exit too.

On Linux a disposable test used pipe polling and a process descriptor
in place of Darwin events. It reproduced the old loop. The new code
passed six cases covering launcher loss, normal shutdown, a different
process start time, a split message, an exited worker and a launcher that
died before registering a worker. These checks cover control flow.
The [hosted runs at `0e2365b3c2`](../../../tools/mod-isolation/platforms.md#hosted-platform-checks)
subsequently passed the macOS fixture checks and the Windows containment
and game checks. The Mac helper still needs signed product qualification.

## Review and integration on 23 December

The first Android music check used WAV. With an Ogg fixture at `d5575815b5`,
both emulators stalled waiting for `media.extractor` inside the isolated
UID. Installing the Android decoder before inspection still left that
service unreachable. Keep decoding in the worker and use J-Ogg for both
inspection and playback. The JVM check of that adapter decoded 305 bundled
voice files, a 400-frame mono fixture and separate 440 and 880 Hz channels.
It rejected truncated and chained input.

Two desktop players in one directory paired with the same Boss Rush
package and S1 and S2 grants. Giving the guest a separate save digest
kept the pairing identity intact. The pause menus showed distinct profile
IDs and both players completed Save and exit. The same run showed Pause
covering the end of Quit on the worker's game shelf. Reserve the last
25 pixels of the header for the player's controls.

The two-source browser arrived on `next` at `f8d0ce11da`. Keep its separate
WebZone and Marketplace receipts and signed modes. Check known withdrawals
across all sources before starting the worker. Checking only when the
player selects a package leaves a gap while waiting for a second controller.
The standard Android release stays offline even when feed settings exist.

On Android 10 at `7b9f0e7e0f`, the direct worker tests passed, but starting
a bundled trial through Mods failed before launch. The withdrawal check
rejected [Android's own storage alias](https://android.googlesource.com/platform/system/core/+/refs/heads/android10-release/rootdir/init.rc#594)
from `/data/user/0` to `/data/data`. Resolve the package directory when
constructing the host. Keep checking for links from `files` down through
the stores, even on an installation without a configured feed.

The next menu check at `a297836fd2` exposed a build mismatch on Android
10 and 14. Starting an activity set the APK release name in the player
alone. The instrumentation skipped the activity, so both processes
used the same engine JAR version. Set the name in the application
before either process caches its identity. Check the APK name in the
instrumentation and retain the version comparison on the wire.

The imported Boss Rush package survived the first 30 pictures in Extras.
Entering the scene twice on Android 14 stopped the worker in the
[ART collector](../validation/2026-12-04-android-art-feasibility.md#android-14-crash-investigation).
The player returned to Mods. Sending Start in the automated check reproduced
the failure at picture 61. A diagnostic package converted all 13 records to
ordinary classes and passed. A second kept `java.lang.Record` as the parent
and removed only the native record metadata. It also passed. Store the
ordered names on each creator class and check that the scene keeps
producing pictures after switching controls. Refuse older native record
DEX on API 34. This evidence is from the x86-64 emulator with ART build
`b6dc79e02101ea00827a35a55ab6597a`.
