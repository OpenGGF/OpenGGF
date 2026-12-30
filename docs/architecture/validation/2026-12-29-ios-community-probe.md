# Can we use GraalVM Community on an iPhone?

[OpenGGF #1333](https://github.com/OpenGGF/OpenGGF/issues/1333) starts with the
Mac native build. The first question is whether an iPhone app can start
Community's Java runtime, call some real engine code and shut it down again.
We can test that without a ROM, game window or App Store submission.

## What counts as a pass?

The [probe](../../../tools/ios/probe.py) compiles the relevant Java 25 sources
directly. On the JVM, [EngineProbe](../../../tools/ios/EngineProbe.java) uses
`Records` to read and reconstruct a `GameRngSnapshot`, generates an 8×8 image,
encodes and decodes it with `PngCodec`, then checks each pixel after rewind.
It takes a CRC32 over the direct RGBA buffer from `PngPixels` so two zlib versions
can use different compression strategies.

The [C host](../../../tools/ios/Probe.c) creates one isolate and calls the compiled Java
entry point three times. Two seeds have to give different results. Repeating
the first seed has to reproduce its result. The app reports success only after
all three match the JVM and the isolate shuts down cleanly.

| Check | Evidence and limits |
| --- | --- |
| Linux x86-64, engine sources at `36b96b7dd6` | Community 25.4.4.1.1+1.1 built the host shared library. C and the JVM returned `682745126`, `3401743403`, `682745126`. A separate build using `-H:+ExitAfterRelocatableImageWrite` and a static link passed the same checks. Increasing the first expected value by one made the C caller exit 2. |
| Linux → iOS | The mobile feature accepted the Community version and extracted the Darwin cache. Native Image stopped at the missing Darwin `HostLocaleProviderAdapterImpl` substitution. Use the macOS JDK on Apple Silicon. |
| Apple Silicon | [The first Mac run](https://github.com/OpenGGF/OpenGGF/actions/runs/52591197325/job/162732882227) at `c1f15b78d9` built the iOS ARM64 object with Community in 22.6 seconds. Xcode 16.4 then failed to find the 11 device libraries. The [PR check](../../../.github/workflows/ios-probe.yml) requires both links and a result from a fresh simulator. |
| iPhone | Requires a signed run on a physical device. A successful simulator run leaves this open. |

The [mobile example](https://github.com/HebiRobotics/staticfx/tree/main/jfx-static-examples/example-jfx-library#ios)
reports isolate creation failures on hardware at the default address reservation.
We start with its 2 GiB virtual address reservation. That value tells us nothing
about the working set a phone will tolerate. The project links the AOT object
and mobile archives into the executable. It contains no standalone dylib.

The JAR stores its archives under `<target>/lib/`. When generating a
relocatable object, HEBI's `JdkMobileFeature.beforeImageWrite` extracts them
directly into `jdk-mobile-libs/<target>/`. The original project kept the
extra `lib/` in the linker paths. Check both Xcode targets against the
extracted files when changing the mobile library pin.

## Try it

Use Python 3.12 and a toolchain destination that doesn't exist yet.
The installer verifies the repository's [Community pin](../../../tools/native-image/toolchain.py).
The host control needs a C compiler and zlib. On Linux use the shared build
queue as in the [native build notes](../../../tools/native-image/README.md).

```bash
export JAVA_HOME="$(python3 tools/native-image/toolchain.py --output target/probe-jdk)"
agent-run --exclusive --cores 4 --mem 1088M --est 20s --label 'OpenGGF iOS host' -- python3 tools/ios/probe.py host
```

On an Apple Silicon Mac use full Xcode with the iOS SDK and an installed
iPhone simulator runtime. From the repository root run

```bash
export JAVA_HOME="$(python3 tools/native-image/toolchain.py --output target/probe-jdk)"
python3 tools/ios/probe.py ios
bash tools/ios/check-apple.sh
open target/ios-probe/OpenGGFProbe.xcodeproj
```

The shell check creates and removes its own iPhone 16 simulator. It uses no
developer account. To try a phone, choose your team and a unique bundle ID in
**Signing & Capabilities**, select the phone and run. A
[Personal Team](https://developer.apple.com/help/account/basics/about-your-developer-account/)
can sign a local test. Regenerating the project resets the signing settings.
Record the commit, phone model, iOS and Xcode versions, the result on screen
and any console errors. No key or provisioning profile belongs in the repository.

## Do we need Oracle GraalVM?

Use Community for this test. The [upstream example](https://github.com/HebiRobotics/staticfx/tree/main/jfx-static-examples/example-jfx-library#ios)
uses Oracle GraalVM. The released mobile build feature checks `GRAALVM_VERSION`.
OpenGGF also checks `IMPLEMENTOR` and rejects Oracle builds. A negative test
with same-version Oracle release metadata stopped before compilation.

- The [Community licence](https://github.com/oracle/graal/blob/95ce1499c8c96ab7d5a6697c5b4bf42160f3b68b/vm/LICENSE_GRAALVM_CE)
  covers the distribution as a whole under GPLv2 with the Classpath Exception.
  Some components have separate terms. The exception permits linking independent
  modules while retaining each module's obligations.
- [HEBI's Maven package](https://repo.maven.apache.org/maven2/us/hebi/graalvm/jdk-mobile-libs/25.4.4.1.1/)
  is SHA-256 pinned before Native Image can load it. Its notice identifies
  [the mobile JDK fork](https://github.com/ennerf/labs-openjdk/tree/c693e02d74c8e529ca3eaa53d309626a042fbc12)
  and [Graal](https://github.com/oracle/graal/tree/95ce1499c8c96ab7d5a6697c5b4bf42160f3b68b).
  The latter matches the Community compiler revision. Both sets of 11 archives,
  eight C layout cache files and 22 legal files matched the
  [published mobile build](https://github.com/ennerf/labs-openjdk/releases/tag/25.4.4.1.1-c693e02d74)
  byte for byte. Its Substrate VM licence matches Community's
  `lib/svm/LICENSE_NATIVEIMAGE.txt`. The probe saves mobile notices in
  `target/ios-probe/mobile-notices`. This comparison used the published
  binaries. We didn't rebuild them from source.
- [Oracle's separate terms](https://www.oracle.com/downloads/licenses/graal-free-license.html)
  allow internal prototyping. They also cover Oracle portions in Native Image
  output. Our [previous review](../research/2026-10-08-graalvm-native-mod-feasibility.md#oracle-licence-review-2026-10-27)
  leaves distribution of such a combined build unresolved.

**Keep the app local.** This is an engineering assessment. Before distributing
a build, account for the exact linked libraries, notices, corresponding source
and build instructions. Review [OpenGGF's GPLv3 obligations](../../../LICENSE)
alongside [section 5.1 of Apple's developer agreement](https://developer.apple.com/support/terms/apple-developer-program-license-agreement/).
The [mod exception](../../../NOTICE.md#openggf-mod-exception) doesn't relicense the engine.
Keep runtime JAR loading out of this experiment. Assess any later code-mod proposal
against [App Review Guidelines 2.5.2 and 4.7](https://developer.apple.com/app-store/review/guidelines/#software-requirements).
The workflow uploads no app or library.

## What next?

If a phone passes, repeat the [Android headless experiment](2026-12-04-android-art-feasibility.md)
on device with locally supplied ROMs. Start with one 3,600-frame opening and
compare each frame against the same desktop run. Record startup time, peak
memory and frame times. Advance to the other openings if that works.

Keep one Java simulation. Let the Apple host own file import, application
lifecycle and native devices. Before starting the renderer, check whether one
call per frame can move input and buffers across that boundary within budget.
This probe exercises no rendering, sound, ROM loading, dynamic mods or full
engine reflection configuration. Foreign function support is disabled.
