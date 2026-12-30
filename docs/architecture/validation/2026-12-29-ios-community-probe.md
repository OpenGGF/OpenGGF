# Can we use GraalVM Community on an iPhone?

[OpenGGF #1333](https://github.com/OpenGGF/OpenGGF/issues/1333) starts with the
Mac native build. The first question is whether an iPhone app can start
Community's Java runtime, call some real engine code and shut it down again.
We can test that without a ROM, game window or App Store submission.

## What counts as a pass?

The small [control](../../../tools/ios/probe.py) compiles the relevant Java 25
sources directly. On the JVM, [EngineProbe](../../../tools/ios/EngineProbe.java) uses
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
| Apple Silicon, small control | [The first Mac run](https://github.com/OpenGGF/OpenGGF/actions/runs/52591197325/job/162732882227) at `c1f15b78d9` built the iOS ARM64 object in 22.6 seconds. Xcode 16.4 then failed to find the 11 device libraries. [After correcting the archive paths](https://github.com/OpenGGF/OpenGGF/actions/runs/52594479044/job/162744149509), `0358bf9195` linked both targets and returned `0` in the iOS 26.2 Simulator. |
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

## Headless engine startup

The [Mac job](../../../.github/workflows/ios-probe.yml) now builds the
[headless benchmark](2026-12-29-ios-headless-benchmark.md) with the small
control in one image. It uses Community's quick build (`-Ob`), a 192 MiB
runtime heap cap and a fresh app directory. The job links an unsigned
phone app and a Simulator app. It checks that both executables contain
`openggf_headless` (the game loop) and `openggf_startup` (the ROM-free test).

[EngineStartup](../../../tools/ios/headless/EngineStartup.java) runs on the
build JVM and again inside the app. It uses the Android workload's headless
graphics setup and persistence checks. The test installs a host with private
storage, fails on a request for a window or audio device, and verifies that
the engine selected its silent backend. The media catalogue must be empty.
Opening the configured cartridge must report missing media. Any other I/O
error fails the test. Finally it formats a message from the packaged UI
catalogue, reads YAML, round-trips a checksummed save and checks record
reflection and byte buffers.

The C caller then runs the three original comparisons in the same isolate.
Only `engine 0` from the fresh simulator passes startup. The small
control's `0` cannot pass it. A startup failure reports `engine 4` and
isolate teardown failure reports `engine 3`.

On 30 December 2026 the Linux x86-64 control passed with the engine from
`41e363466c`. The 114.38 MiB shared library exported the benchmark, started
the engine, matched all three JVM checksums and shut down. Passing a file
instead of a directory returned 4. Use `nm -gD` on Linux to check the
exports. Native Image stripped the ordinary symbol table, so `nm -g`
incorrectly reported no symbols. File size here is specific to Linux.

The two tests share the headless setup. To check that change separately,
we ran all three openings on the Linux JVM with local verified cartridges.
With rewind off and on, all six 3,600-frame runs reproduced the
[previous state checksums](2026-12-29-ios-headless-benchmark.md). The
120-frame Green Hill control restored row 116. No media went to the Mac job.

On the [hosted Mac](https://github.com/OpenGGF/OpenGGF/actions/runs/52647815339/job/162925400078)
at `0163ddcfb8`, Community built the ARM64 object in 8m 30s. Xcode 16.4
warned that the object had no platform load command. On the final executables
`vtool` showed `IOS` and `IOSSIMULATOR` respectively. Both contained the two
entry points. The iOS 26.2 Simulator returned `engine 0` after teardown.
That run stopped before gameplay.

The [private runner](../../../tools/ios/headless/private_benchmark.py) adds
a second check to the ROM-free workflow. A fresh process opens a synthetic
1 MiB file outside the app through the same benchmark entry point. It has
to read it and return `plain 5` for a wrong revision. A missing file,
denied access or an accepted image fails the check. The workflow has
no ROM input, signing credentials or artifact upload.

## Try it

Use Python 3.12 and a toolchain destination that doesn't exist yet.
The installer verifies the repository's [Community pin](../../../tools/native-image/toolchain.py).
The host control needs a C compiler and zlib. The engine check also uses
Maven, Pillow and `nm`. On Linux use the shared build queue as in the
[native build notes](../../../tools/native-image/README.md).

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

For the full engine, use the same Community JDK and prepare the Java classes
and dependencies first. The project goes in a separate directory so the
control's local signing settings survive.

```bash
export PATH="$JAVA_HOME/bin:$PATH"
mkdir -p target/maven-tmp
python3 tools/testing/maven_queue.py --no-roms -Dmse=off -Pnative -Dmaven.test.skip=true prepare-package -B

# Linux host control with a deliberately invalid storage case as well
agent-run --exclusive --cores 6 --mem 6272M --est 3m --label 'OpenGGF iOS host startup' -- \
  python3 tools/ios/probe.py host --engine

# Apple Silicon Mac with Xcode
python3 tools/ios/probe.py ios --engine
bash tools/ios/check-apple.sh --engine
open target/ios-engine/OpenGGFProbe.xcodeproj
```

The shell check creates and removes its own iPhone 16 simulator. It uses no
developer account. To try a phone, choose your team and a unique bundle ID in
**Signing & Capabilities**, select the phone and run. A
[Personal Team](https://developer.apple.com/help/account/basics/about-your-developer-account/)
can sign a local test. Regenerating the project resets the signing settings.
Record the commit, phone model, iOS and Xcode versions, the result on screen
and any console errors. No key or provisioning profile belongs in the repository.

## Private Emerald Hill comparison

After the JDK and Maven steps above, set `ROM` to the existing Sonic 2
World REV01 file on the machine doing the test. Choose one of these commands.
The Mac command builds both apps and runs the shell check for you.

```bash
# Apple Silicon Mac with Xcode and a local cartridge
python3 tools/ios/probe.py ios --engine --benchmark "$ROM"

# Linux control with the same quick build, C launcher and 192 MiB cap
agent-run --exclusive --cores 6 --mem 5440M --est 4m --label 'OpenGGF private EH1' -- \
  python3 tools/ios/probe.py host --engine --benchmark "$ROM"
```

Pass a file explicitly. The runner checks its identity before building
and refuses private input in CI. On the Mac, `simctl` gives the app the
local path through its launch environment. The benchmark opens the original
read-only. It writes settings, saves, state rows and a completion report
under private temporary storage. The phone build ignores the Simulator
launch settings. This path tests neither a phone file picker nor signing.

Each case uses a fresh JVM and a new app process. The runner uses the
compiler's own classpath for both JVM references. The workload holds Right
for 3,600 ticks, first with rewind off, then with ten seconds of history.
The runner compares all 14 fields on each row and requires both rewind
outcomes to agree. The app reports completion only after isolate teardown.
A stale marker, a partial file or a difference in any field fails the run.
The [comparison tests](2026-12-29-ios-headless-benchmark.md#reproduce-on-linux)
need no game media.

On 30 December 2026 the Linux x86-64 host matched the fresh JVM on all
7,200 paired rows. Both modes reproduced the [Emerald Hill checksum](2026-12-29-ios-headless-benchmark.md#which-checks-passed).
With rewind on, both retained 600 frames and restored row 3,596. The
private Simulator run still needs a Mac with the local cartridge.

There is a limit to this input. At frame 1,289 the player reaches a
monitor at X 4,906 and stays there for the rest of the minute. Use this run
to check state, persistence and rewind. Use a moving route to judge
sustained rendering costs.

Boot time starts after input verification. Step times exclude rendering
and sound. The runner reports the peak sampled Java heap, with no estimate
of app RSS from the `simctl` client. Keep the [optimised desktop measurements](2026-12-29-ios-headless-benchmark.md#linux-timings-and-memory)
separate from this quick build.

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
  `target/ios-probe/mobile-notices` or `target/ios-engine/mobile-notices`.
  This comparison used the published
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

Run the private comparison on a trusted Mac before adding further games.
Use a signed physical device to test import and measure launch, memory
pressure and sustained frame times.

Keep one Java simulation. Let the Apple host own file import, application
lifecycle and native devices. Before starting the renderer, check whether one
call per frame can move input and buffers across that boundary within budget.
Keep runtime code mods out of these tests. Foreign function support is disabled.
