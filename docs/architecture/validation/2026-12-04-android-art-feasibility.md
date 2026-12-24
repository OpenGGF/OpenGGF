# Android ART feasibility

Engine revision `6940ec898a22d4be8ef2402b9cb553d5b32041e0`, with the runtime API
lane merged. The [standalone instrumentation app](../../../android/art-feasibility/)
uses the packaged engine and the native-free lifecycle seam of
[`HeadlessGameBoot`](../../../src/main/java/com/openggf/tools/HeadlessGameBoot.java#L305).
It starts GHZ1, EHZ1 and AIZ1 with Sonic solo, RNG seed zero, a fixed right
press followed by held right, and normal AIZ intro logic. Each performance
cell is one fresh process, 3,600 unpaced outer frames, with title-card
presentation omitted through the level's normal headless skip. Rewind uses
a ten-second history. FM runs render and drain one real SMPS PCM packet per
outer frame to the no-device backend. All audio timings include presentation
and drain as well as the selected core's synthesis.

**Verdict.** API 36 completed all 18 runs. All 64,800 sampled rows matched
desktop. On API 34, native ART crashed in all 18 runs before a complete
measurement was available.

## Environment and limits

- AMD Ryzen 9 7900X host with KVM. The Android 14 and Android 16 Google APIs
  AVDs were x86-64, four guest CPUs, 4 GiB guest RAM, and a 192 MiB effective app
  Java heap limit. They ran one at a time. Desktop used Corretto 25.0.4.1 and a
  512 MiB heap cap. Other host processes remained active.
- Frame timings include early JIT and measure simulation plus offline audio.
  Heap is the maximum sampled Java used heap after a timed frame, including
  the observer's small state buffer. Boot, CSV output, the restore probe,
  native memory, rendering, and audio output are outside the frame sample.
  A single emulator run per cell cannot establish the plan's 8 ms phone gate.
- S1 and S2 media matched REV01 SHA-1s. The supplied 4 MiB S3K file identified
  as the locked-on game and booted AIZ1, but its SHA-1
  `b711a909cce238ca4af3e517a2edca306228efa5` and CRC32 `0c06aa82` differ
  from the repository's canonical fixture. Every runtime used the same bytes
  for a given game. These are engine-to-engine checks for these inputs.
- No ROM was included in an APK or copied to shared emulator storage. The
  runner streams ROMs directly into private app files and removes them before
  uninstall. Build products, logs, CSVs and atrace captures live under
  `target/android/`.

## API 36 measurements

Frame and audio cells show median / p99 milliseconds. GC is the count and
total collection time reported by ART. Collection time includes concurrent work.

| Game | FM | Rewind | Frame ms | Audio ms | Peak MiB | GC count / ms |
| --- | --- | --- | ---: | ---: | ---: | ---: |
| GHZ1 | off | off | 0.670 / 2.612 | — | 115.0 | 11 / 200 |
| GHZ1 | off | on | 0.839 / 4.601 | — | 149.0 | 41 / 688 |
| GHZ1 | fast | off | 1.326 / 4.826 | 0.631 / 2.636 | 92.5 | 21 / 378 |
| GHZ1 | fast | on | 1.594 / 6.536 | 0.629 / 2.610 | 108.2 | 54 / 967 |
| GHZ1 | accurate | off | 2.632 / 6.349 | 1.920 / 3.915 | 79.5 | 23 / 419 |
| GHZ1 | accurate | on | 2.926 / 7.563 | 1.919 / 3.935 | 86.6 | 59 / 1107 |
| EHZ1 | off | off | 1.068 / 3.528 | — | 120.8 | 47 / 803 |
| EHZ1 | off | on | 1.194 / 4.735 | — | 138.2 | 59 / 1157 |
| EHZ1 | fast | off | 1.852 / 6.194 | 0.698 / 2.752 | 87.3 | 59 / 1099 |
| EHZ1 | fast | on | 1.953 / 6.887 | 0.698 / 2.861 | 90.3 | 73 / 1410 |
| EHZ1 | accurate | off | 3.017 / 6.577 | 1.924 / 3.928 | 79.1 | 64 / 1012 |
| EHZ1 | accurate | on | 3.071 / 6.807 | 1.909 / 3.735 | 89.0 | 78 / 1308 |
| AIZ1 | off | off | 1.228 / 3.724 | — | 133.5 | 33 / 753 |
| AIZ1 | off | on | 1.352 / 5.203 | — | 136.8 | 48 / 1129 |
| AIZ1 | fast | off | 1.892 / 6.184 | 0.670 / 2.817 | 117.7 | 44 / 926 |
| AIZ1 | fast | on | 2.015 / 6.779 | 0.672 / 2.850 | 120.0 | 60 / 1399 |
| AIZ1 | accurate | off | 3.179 / 7.262 | 1.953 / 4.069 | 113.3 | 46 / 992 |
| AIZ1 | accurate | on | 3.664 / 8.713 | 2.041 / 4.154 | 115.8 | 63 / 1591 |

Each synthesized run delivered 3,600 PCM packets. The nonzero-sample count
matched across rewind settings. The engine reported up to 609 retained frames
with the ten-second rewind setting. EHZ1 and AIZ1 restored exactly to row
3,596 after four held rewind steps. In GHZ1 the long hold-right run ended at
a point where live history was retired. A fresh 120-frame GHZ1 run retained
120 frames and restored exactly to row 116. YAML settings loading, checksummed
JSON save write/read, record component reflection and the NIO buffer check
passed in the completed API 36 runs.

Separate ART traces timed stop-the-world GC slices inside the 3,600-frame
window. GHZ1 silent with rewind off had 17 pauses (median 0.117 ms, max
0.334 ms, total 2.483 ms). AIZ1 with fast FM had 44 pauses with rewind off
(0.077 ms median, 0.138 ms max, 3.482 ms total) and 61 with rewind on
(0.085 ms median, 0.162 ms max, 5.286 ms total). The timing table uses
untraced runs. ART reported zero blocking-GC time in those runs.

## Desktop comparison

Every row matched API 36. The CSV SHA-256 was constant across the six
settings for each game:

- GHZ1 `8b6f6d8232291cd77dae90f236d23a3add989855f778f4a733fa7f33f5140ba9`
- EHZ1 `e44ee3037d44dce88d707f064d4acc3573f0afdf4bd74691caa8f6e8b102d2d2`
- AIZ1 `966703e8eb3ca7f3a631445bd38d405f1ca57bfe94923f710213ae901a9ab459`

An initial desktop run restored EHZ1 and AIZ1 to row 3,598 because the
working directory inherited a user configuration with tape coast enabled.
Using a clean working directory restored row 3,596 on desktop as on ART.
The short GHZ1 input prefix also matched desktop.

Across the six desktop cases per audio setting:

| FM | Frame median range (ms) | Frame p99 range (ms) |
| --- | ---: | ---: |
| off | 0.114–0.233 | 0.860–1.704 |
| fast | 0.298–0.409 | 1.504–2.200 |
| accurate | 0.802–0.927 | 2.877–4.752 |

Desktop sampled heap peaks ranged from 67.9 to 131.5 MiB.

## API 34 blocker

The API 34 AVD crashed with synthesis off, fast FM and accurate FM, each
with rewind off and on. GHZ1 and EHZ1 reached the frame loop. AIZ1 crashed
during level assembly.
No run produced a complete comparison CSV. In the default process the
crash was a `SIGSEGV` on `HeapTaskDaemon` in `libart.so`:

```text
art::mirror::ClassLoader::VisitReferences<..., ConcurrentCopying::ComputeLiveBytesAndMarkRefFieldsVisitor<true>>
ConcurrentCopying::ProcessMarkStackForMarkingAndComputeLiveBytes
ConcurrentCopying::MarkingPhase
```

A cold emulator restart, uncompressed/aligned DEX and package compilation
with `cmd package compile -m speed -f com.openggf.android.artprobe` did not
resolve it. A disposable x86-64 `wrap.sh` APK tried AIZ1 with
`-Xgc:CMC` and then `-Xgc:nogenerational_cc`. The image still logged
`CollectorTypeCC` with both options and the wrapped runs crashed, reporting
`GC tried to mark invalid reference 0x80`. They did not demonstrate a
working alternate collector. The underlying cause remains open. The fault
is inside this ART build's runtime, and the experiment does not establish
whether another API 34 image or an Android 14 phone reproduces it.
[Android debuggable APK wrapper](https://developer.android.com/ndk/guides/wrap-script)

## Reproduce

With the Android SDK platform 36, build-tools 37.0.0, JDK 25, Maven on
`PATH`, and `ROM_DIR` pointing to the three local cartridge images, run from
the repository root:

```sh
tools/testing/install-hooks.sh
python3 tools/testing/maven_queue.py -Dmse=off compile dependency:build-classpath -Dmdep.outputFile=target/cp.txt
python3 tools/android/package_engine.py
android/art-feasibility/build.sh

s1="$ROM_DIR/Sonic The Hedgehog (W) (REV01) [!].gen"
s2="$ROM_DIR/Sonic The Hedgehog 2 (W) (REV01) [!].gen"
s3k="$ROM_DIR/Sonic and Knuckles & Sonic 3 (W) [!].gen"
android/art-feasibility/run.sh desktop "$s1" "$s2" "$s3k"
```

Use AVD `openggf-api34` with `port=5564`, then `openggf-api36` with
`port=5566`. Start the emulator in its own terminal and wait for
`getprop sys.boot_completed` to return `1` before running the matrix:

```sh
"$ANDROID_HOME/emulator/emulator" -avd "$avd" -port "$port" -no-window -no-audio -no-snapshot -gpu swiftshader_indirect
# In the bench terminal, with the same variables
android/art-feasibility/run.sh "emulator-$port" "$s1" "$s2" "$s3k"
out=target/android/art-feasibility
python3 android/art-feasibility/compare.py "$out/desktop" "$out/emulator-$port"
```

For the short GHZ1 restore probe and a separate GC pause trace:

```sh
ART_PROBE_RESULT_SUFFIX=-short ART_PROBE_FRAMES=120 \
  android/art-feasibility/run.sh "emulator-$port" "$s1" "$s2" "$s3k" off s1
ART_PROBE_RESULT_SUFFIX=-traced ART_PROBE_TRACE=1 \
  android/art-feasibility/run.sh "emulator-$port" "$s1" "$s2" "$s3k" fast s3k
python3 android/art-feasibility/gc_pauses.py "$out/emulator-$port-traced/"*.atrace
"$ANDROID_HOME/platform-tools/adb" -s "emulator-$port" emu kill
```

Each CSV row records mode, zone, act, level clock, player centre, X/Y
and ground speed, camera position, RNG seed, rings and score. The comparison
checks every field and prints the first unequal row or the SHA-256 of the
matching CSV. The APK uses SDK tools directly, without including the main app
or requiring Gradle.

## Portability findings

1. **Preserve record and nest reflection through conversion.** Normal
   D8 9.5.34 output at min API 34 caused Jackson's
   `InvalidDefinitionException` while decoding the animation family record
   in [AnimationFamilies.java](../../../src/main/java/com/openggf/game/AnimationFamilies.java#L27).
   `-Dcom.android.tools.r8.emitRecordAnnotationsInDex=true` exposed real
   record components to Jackson, rewind, and the probe. The S3K private
   initial-clear guard separately failed with `SecurityException` at
   [NativePhysicalLevelLoad.java](../../../src/main/java/com/openggf/game/internal/NativePhysicalLevelLoad.java#L78).
   Emitting D8 nest annotations caused `IllegalAccessError` at
   [StockGameCatalog.java](../../../src/main/java/com/openggf/catalog/StockGameCatalog.java#L30)
   on API 34. The probe keeps D8's nest access rewriting and uses the input
   class-file nest metadata for the engine's `getNestHost()` calls.
2. **Handle sequenced collection calls on engine-declared receivers.**
   [Sonic1RingInstance.java](../../../src/main/java/com/openggf/game/sonic1/objects/Sonic1RingInstance.java#L241)
   raised `NoSuchMethodError: Sonic1RingSpawnList.getFirst()Ljava/lang/Object;`
   at the first placed ring update. The receiver inherits the Java 21 method
   from `AbstractList`. The [packager](../../../tools/android/Rewrite.java#L49)
   currently matches an explicit set of JDK receiver names. The probe
   redirects this concrete receiver to the packager's existing list shim.
   It also supplies a local `Math.clamp` backport for API 34, where the SDK
   surface lacks the method.
   Gain paths such as [AudioManager.java](../../../src/main/java/com/openggf/audio/AudioManager.java#L626)
   need the same treatment in the production conversion.
3. **Give configuration and input a host boundary.** The only LWJGL stub
   exercised is the generated GLFW key constant table read through
   [GlfwKeyNameResolver.java](../../../src/main/java/com/openggf/configuration/GlfwKeyNameResolver.java#L45).
   Boot's normal GLFW and GL calls are outside the probe lifecycle. No STB,
   LWJGL memory, graphics, or device-audio calls required simulation. Android
   ignored an attempted `user.dir` assignment, so the persistence test uses
   explicit private paths. The disabled Discord provider still produced a
   hidden-API linkage log for
   [UnixDomainSocketAddress.of](../../../src/main/java/com/openggf/integration/presence/discord/DiscordIpcTransports.java#L46).
4. **The merged Java API lane unblocked the earlier bootstrap.** Before the
   merge, API 34 failed in `MemoryStats.<init>` with
   `NoClassDefFoundError: java.lang.management.ManagementFactory`. It also
   reached the old `RingManager.<clinit>` and failed on `System.getLogger`
   after a local memory adapter. The merged engine ran without those adapters
   or a lookup-privilege bypass. The workload does not exercise every optional
   subsystem covered by that lane.

## Production packaging follow-up

The runtime JAR now backports inherited list and deque calls using class
hierarchy metadata. It also rewrites `Math.clamp` before D8 so the result
does not depend on the consumer's SDK library stubs. The app's Gradle daemon
enables DEX record metadata. AGP's default debug D8 merge dropped those
annotations after creating them in the intermediate DEX. Debug builds with
the engine therefore use a single R8 conversion from classfiles, with
shrinking, optimization and obfuscation disabled. The optional desktop
references remain tracked by the API 34 portability check. Shared native
load, rewind and provider gates
use their actual declaring class or exact owner class alongside the existing
authority checks, which keeps the original ownership contract after dexing.
The probe consumes the JAR directly without its local bytecode rewriter,
nest table, clamp shim or GLFW key stub. The packager also excludes the
desktop javac plugin registration from the app's compile classpath.

Verification used the original API 36 AVD, fast FM with ten seconds of
rewind, and one 3,600-frame run each of GHZ1, EHZ1 and AIZ1. All 10,800 rows
matched the same desktop settings. Jackson YAML and JSON, record reflection,
and the AIZ1 and EHZ1 restore checks passed. The normal
`cd android && ./gradlew --offline assembleDebug` build on JDK 21 contained
`dalvik.annotation.Record` in its DEX. The six tests in
`python3 -m unittest discover -s tools/android` passed.

The queued focused authority and S3K regression selection ran with 57 passes
and 29 media-dependent skips. The main checkout's S3K image used by the
probe does not meet the canonical ROM identity required by the tests.

```sh
python3 tools/testing/maven_queue.py -Dmse=off \
  '-Dtest=TestOwnerBoundGamePatch,TestNativeRewindAdapterPublication,TestS3kPhysicalDisplayWorld,TestS3kAiz1SkipHeadless,TestSonic3kLevelLoading,TestSonic3kBootstrapResolver,TestSonic3kDecodingUtils' test
ART_PROBE_REWIND=true android/art-feasibility/run.sh desktop "$s1" "$s2" "$s3k" fast
ART_PROBE_REWIND=true android/art-feasibility/run.sh emulator-5566 "$s1" "$s2" "$s3k" fast
```

## Android 14 crash investigation

The production package reproduced the native crash with fast FM and rewind
enabled in all three acts. Two Android 14 images reproduced the failure and
had byte-identical `libart.so` files. The Android 15 comparison used the same
APK and ROMs.

| Emulator image | ART APEX version code | Collector | 3,600-frame runs |
| --- | ---: | --- | --- |
| Android 14 Google APIs x86-64 rev 14 | 340818082 | Concurrent copying | 0/3 |
| Android 14 Google Play x86-64 rev 14 | 340818082 | Concurrent copying | 0/3 |
| Android 15 Google APIs x86-64 rev 9 | 350820300 | Concurrent mark compact | 3/3 |

Both Android 14 images had ART build ID
`b6dc79e02101ea00827a35a55ab6597a`. Android 15 had build ID
`62338b1c62e3991543c9b8b8bae2b361`. Android 15 matched all 10,800 desktop
rows. With fast FM and rewind on, GHZ1, EHZ1 and AIZ1 ran at median / p99
**1.745 / 8.624**, **2.066 / 6.682**, and **2.310 / 7.322 ms** respectively.
Peak sampled heap was 116.3 MiB against the 192 MiB cap.

The same engine DEX was also included in a disposable APK with a separate
instrumentation entry point that never booted a level. An allocation-only
control survived five collections. A separate control linked 11,262 engine
classes without initializing them and inspected 3,091 records before
triggering five collections. Two optional classes could not be linked. A
third control repeatedly used `ClassValue`, private lookup creation,
`StackWalker` with hidden frames, and a Java proxy, then survived five
collections. In a fourth control, a second thread allocated in 4 MiB
batches and requested GC while the first linked the same classes. It
completed 5,202 allocation batches and 212 collections without crashing.
Class count, record reflection, allocation pressure, and ordinary concurrent
class linking were insufficient to reproduce the failure in these controls.

An app-local `wrap.sh` with `-Xusejit:false` still crashed on Android 14.
So did S1 with D8 9.5.34 at min API 33 and with the AGP-bundled D8 9.4.24 at
min API 34. Single-pass R8 using the production debug conversion rules
also crashed in all three games, with the same class-loader scan on the
GC stack. With record metadata disabled, the run failed earlier in
Jackson at `AnimationFamilies.load`. That variant did not reach the
gameplay workload and cannot establish whether record metadata contributes
to the GC crash.

The Play image had no module-update activity available to the probe.
[AOSP identifies ART as an updateable Mainline module](https://source.android.com/docs/core/ota/modular-system/art).
Google confirms newer ART internals can reach earlier Android versions
through a Google Play system update. That makes an updated Android 14 phone
a relevant next control. The passing Android 15 run changed both the ART
version and collector, and gives no evidence that a particular Mainline
update fixes this crash on Android 14. [Google's ART compatibility note](https://android-developers.googleblog.com/2025/01/first-beta-android16.html)

Reproduction used `openggf-api34` on port 5564 and disposable AVDs
`openggf-artcheck-api34-play` and `openggf-artcheck-api35` on ports 5568
and 5572. Install and select the two additional system images:

```sh
"$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager" --install \
  'system-images;android-34;google_apis_playstore;x86_64' \
  'system-images;android-35;google_apis;x86_64'
adb -s "emulator-$port" shell getprop ro.build.fingerprint
adb -s "emulator-$port" shell pm list packages --apex-only --show-versioncode
ART_PROBE_REWIND=true android/art-feasibility/run.sh "emulator-$port" "$s1" "$s2" "$s3k" fast
adb -s "emulator-$port" emu kill
```

The tested Android 14 ART build remains a release blocker. Keep API 34
as the target minimum and qualify it on a phone with a recorded ART APEX
version before claiming support. If it reproduces there, a reduced ART
reproducer or a confirmed upstream fix is needed before selecting an
engine workaround.

## Record index with minSdk 29

The Android package now selects the indexed backend of
[`Records`](../../../src/main/java/com/openggf/platform/Records.java) at
build time. D8 desugars records for the entire minSdk 29 APK, so every Android
API level uses the same component order and canonical constructor metadata.
Jackson uses that index for record detection and creator metadata. Its own
property and annotation handling stays in place. The non-debuggable APK
contains the index and has no DEX record annotations or references to the
native record reflection API. The desktop package keeps its original Jackson
classes and uses JDK record reflection.

The API 36 Google APIs x86-64 AVD matched all 10,800 desktop rows across
GHZ1, EHZ1 and AIZ1 with fast FM and rewind enabled. The three SHA-256
digests equaled the desktop digests above. Persistence passed in all three
runs. EHZ1 and AIZ1 restored row 3,596. GHZ1 retained rewind history during
play and had no controller at the end of the run. The minSdk 29 workload
was exercised on the endpoints specified for this lane. It did not retest
the Android 14 ART collector failure.

On API 29, the unmodified record-lane package stopped at `Path.of` during
bootstrap. The standalone probe used a temporary engine JAR selected through
`ART_PROBE_ENGINE_JAR` to exercise the record path while the Java API lane was
still in progress. The probe overlay supplied path factories, immutable
collection factories and collectors, collection array conversion and ordered
set detection, stream collection, optional access, string and byte-stream
methods, object bounds and null checks, package names, hexadecimal conversion,
class-scoped caching, and caller stack inspection. The production APK assembled
with the record index and without these probe substitutions.

With that overlay, API 29 also matched all 10,800 rows and the three
SHA-256 digests above. Persistence and record reflection passed in all
three runs. EHZ1 and AIZ1 restored row 3,596. GHZ1 recorded history before
the controller went away at the end of the run. The AIZ1 run added the
`ByteArrayOutputStream.writeBytes` backport encountered in Kosinski module
preparation. Desktop and both AVDs used the same cartridge bytes, including
the noncanonical S3K dump described above.
