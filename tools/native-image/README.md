# Default native build

`mvn -Pnative package -Dmaven.test.skip=true` builds code-mod-capable images using
**GraalVM Community 25.4.4.1.1+1.1**, Python 3.12+ and the platform C toolchain.
The builder checks the Community release identity and its actual runtime-loading
option; unsupported toolchains fail instead of producing a closed-world image.
Windows x64, Linux x64, Linux ARM64 and macOS ARM64 archives and SHA-256 digests are pinned in
`toolchain.py`, from the [official Community release](https://github.com/graalvm/graalvm-ce-builds/releases/tag/graal-25.4.4.1.1).
Use `-Dnative.python=python` on Windows if `python3` is unavailable.

### The free Mac runner

The standard `macos-15` runner has 7 GiB of RAM, and the compiler holds about
5.4 GiB of live data after analysis. Whatever touches the whole heap goes
through macOS's memory compressor. With the earlier recipe (G1, 5.5 GiB heap)
one full collection took about three minutes, and the build took 117–122
minutes. The 16 GiB runners take about ten.

The Mac recipe therefore avoids whole-heap collections. It uses the serial
collector, a heap larger than the machine (`-J-Xmx14g`) so that old garbage can
be compressed or swapped out and left there, and a 1.2 GiB young generation.
`-J-XX:SweeperThreshold=100` stops the JVM's code cache asking for full
collections of its own. `-Os` and compact object headers stay. These options
belong to the JVM running the compiler. The game and its retention contract are
the same as before.

Hosted `macos-15` compile step on 27 December 2026. Every row keeps the full
mod contract except the fourth:

| Builder settings | Step time | Time in GC | Run |
| --- | --- | --- | --- |
| G1, 5.5 GiB (before) | 120m16s, 121m53s, 116m53s | 48–50% | 52051486233, 52081585854, 52108738875 |
| Serial, 14 GiB, code cache quiet (current) | 40m46s, 43m58s, 47m37s | 16–17% | 52180146922, 52161392958, 52170196500 |
| Serial, 10 GiB, young 1.2 GiB | 43m30s | 47.3% | 52152441069 |
| G1, 5.5 GiB, class-level JDK retention | unfinished at 60m | 33% by then | 52141885962 |
| G1, 10 GiB, late marking | unfinished at 60m | — | 52150150673 |

Runners differ. A fourth build with the current settings (run 52170233723) was
still creating the image when a new push cancelled it at 57 minutes; its
analysis took 24 minutes instead of 17–19. Allow an hour.

A 10 GiB heap with the code cache quiet took 44m58s and hit one full collection
of ten minutes, which is why the limit is 14 GiB.

If the Mac step gets slow again, compare the `in N GCs` line at the end of the
build with this table before raising the time limit. The `macOS native build`
workflow runs this recipe alone when a pull request changes it, and prints the
compressor and swap use as it goes. Peak RSS says little here, because macOS
doesn't count compressed pages.

**Don't trim the JDK packages to save memory.** Keeping only the JDK classes
that the engine and known mods name (the idea in #265) was measured on
27 December 2026. It cut live data by 340 MiB (6%) and reached the compile stage
in 49 minutes instead of 77–83. It also broke 11 of 12 ordinary JDK calls that no
current mod makes, such as `Period.ofDays`, `new Semaphore(2)` and
`new LongAdder()`. Seven of them ended the whole game, most with
`Unable to call AOT method`. All 12 work with whole packages.

Linux and Windows use the default optimisation level (`-O2`) and an 8 GiB
compiler heap on their 16 GiB standard runners.
They collect with G1. All platforms use three active processors and two compiler
workers to bound compiler and collection overhead. The Linux comparison peaked
at 9.14 GiB RSS with `-O2`.
Keep native builds in the exclusive lane, including their non-heap overhead.
The outer `exec:exec` queues the complete build, including its native compiler;
a skipped-test package command by itself bypasses test admission:

```bash
python3 tools/native-image/toolchain.py --output target/community-toolchain
export JAVA_HOME="$PWD/target/community-toolchain/graalvm-community-25.4.4.1.1+1.1"
OPENGGF_MAVEN_QUEUE=serial python3 tools/testing/maven_queue.py -Dmse=off exec:exec \
  -Dexec.executable=mvn '-Dexec.args=-Dmse=off -Pnative -Dmaven.test.skip=true package -B'
./target/OpenGGF --audit
```

macOS uses the downloaded JDK's `Contents/Home`. CI runs the same Maven profile
on each target and audits the finished image. It prepares with
`-Dnative.stage=prepare -Dmaven.test.skip=true -Dnative.macos.package.skip=true`,
then runs `python tools/native-image/build.py --stage compile` after Maven exits,
so the two heaps do not overlap. The upstream release test job remains mandatory.
`OPENGGF_NATIVE_IMAGE_HEAP` overrides the platform heap limit (for example,
`OPENGGF_NATIVE_IMAGE_HEAP=10g` for a larger reference set). The audit itself needs no ROMs. Release preparation retains its separate full-suite gates.

The generated contract starts with the complete annotated Mod API and signature
closure. It retains concrete GameModule, mutator and world-policy implementations,
then follows erased Class-keyed service factories. Bundled mod bytecode adds
static engine/JDK references. Referenced runtime dependency jars are preserved
as whole jars, including methods not reachable from engine code (for example,
Jackson calls made directly by Time Attack). Creator jars stay off the image classpath.
The image retains original engine class resources and JDK bootstrap, reflection,
charset, stream and file helpers for external code.

The three bundled mods don't call everything a separately installed mod might use.
For example, on Sonic 2, Sitar Hero used `Pattern.compile` to split its translated
control hints. That call could abort the process after a successful registration.
Preserving `java.util` doesn't cover `java.util.regex`.

During preparation, [the external test mod](../modding/native-linux/BootstrapControl.java)
contributes direct references to the same scan as the bundled mods. Its bytecode
stays off the image classpath and out of the release archive. The release job then
loads it from disk and calls the methods in the finished executable. To repeat
that check from the checkout after a native build, run

```bash
target/OpenGGF "-Dggfmod.dev.modDir=$PWD/target/native-mods/bootstrap-control-classes" --check-engine native-bootstrap-control
```

This checks specific operations, including pattern matching, decimal arithmetic,
buffer byte order, calendar units and gzip streams. It doesn't guarantee every
JDK call will work. When adding a case, exercise the operation in the test mod.
Doing it in the launcher would let the compiler see the call ahead of time.

The validator checks compiler-generated switch tables against the original enum
class files. For example, Time Attack switches on `Character.UnicodeScript` to
lay out translated text. `NativeModFeature` includes each JDK enum in the generated
contract as a class resource from its own module. The startup audit reads those
resources through the same platform loader used by the validator. This catches
missing class bytes even when reflection can still find every enum constant.

`-Dnative.mod.references=/absolute/mod-jar-directory`
adds reference inputs without putting those mod classes on the image classpath;
friends packaging uses this same recipe for its examples.

Preservation keeps the Java reflection/member contract, but does not also export
every preserved member through JNI (`-H:-PreserveIncludesJNI`). Real JNI uses,
including LWJGL callbacks, retain their normal reachability metadata. Custom JNI
libraries still need appropriate JNI metadata; blanket exports are not provided.

The explicit `--audit` command also checks the [packed UI catalogs](../../docs/guide/contributing/translations.md#how-translations-ship)
and formats mod messages with the ICU data embedded in the executable.
It compares the reflection metadata for rewind and JSON records against
the build JVM, including the codec selected for each rewind field and
the constructors for per-player state inside collections. It writes
and reopens a cartridge slot and CD backup RAM in
a new temporary directory, and checks editor save formats 1–3 and a
multiplayer greeting. The JVM and native sample files must match. Normal
startup never runs these write tests. When a new private record is used
as a JSON root, add it to `NativeJsonMetadata`. Records inside its
components, arrays, lists and maps are picked up automatically. Run the
Maven package phase before standalone image preparation so that
`target/classes/i18n/catalogs.json` is current. A subsequent Maven compile
removes that file. You can still compile an already prepared image. Run
Maven package again before starting a new preparation.
ICU loads its currency display and metadata providers by name. Keep both
no-argument constructors in `reflect-config.json`. The euro check exercises
plural names and the yen check catches the two-decimal fallback when currency
metadata is unavailable.

The launcher audits the embedded member contract before creator execution. It
uses the same Engine boot, trust prompts, immutable snapshots, validation and
fault boundaries as the JVM. First-party jars remain separate, under `bundled/`
next to the executable, and their build-pinned manifest is embedded in the image.
Retain that folder, native support libraries and `native-licenses/GraalVM` when
packaging. The release jobs copy the notices into the package's `LICENSES`.

Runtime loading is an experimental VM feature. Retention and member lookup cannot
prove every invocation, reflection target, generated class or external library.
Rendered qualification and runtime-loaded bootstrap controls supplement the audit;
they do not certify all mods, drivers, routes or performance. The [feasibility record](../../docs/architecture/research/2026-10-08-graalvm-native-mod-feasibility.md#default-native-promotion-2026-10-27)
documents observed failures and coverage. No code-mod kind is rejected
solely because the application is native.

Run `--check-online-mods` manually to check the shipped **Online mods** source.
The executable needs Internet access for this check. It loads the packaged
URL and Ed25519 public key, fetches just the index and signature over HTTPS
and checks them in a fresh temporary directory. A signed, current index with
zero listings is valid. It rejects catalogue overrides and leaves player files
alone. Startup, `--audit` and release CI do not contact that service.

`--check-marketplace [--site https-url] [mod-id]` gets Hello Scene by default, or the named mod, from the
[marketplace](../../docs/project/marketplace-runbook.md), starts again, runs its code and removes it,
all in a temporary folder. It needs Internet access but no ROM. `--site` changes only the address:
the keys are always the build's own. It gives up after 50 seconds. The Release workflow runs it on
every platform while the marketplace settings are filled in; on a Mac a failure is only a warning. The Java build has the same check:
`java -cp OpenGGF-universal.jar com.openggf.MarketplaceCheck`.

Use `--check-catalogue <directory> <public-key.der>` with the
[local signed fixture](../../docs/modding/formats/catalogue.md) to exercise
signature verification, preview decoding, data-only installation, boot
scanning and removal in a disposable directory. This also checks that the
HTTPS protocol is present without making a network request.
To test a staging host, supply its HTTPS directory in place of the local
path. This explicitly downloads **every listed package and preview** and
checks each temporary install. Use a small test catalogue and an independent
public key.

Code-mod qualification commands on the actual image are `--check-mods [owner-id]`,
`--check-engine owner-id` (normal boot, or a selected development directory), and
`--check-gameplay slug output s1-rom s2-rom s3k-rom [--game s1|s2|s3k] [scene-command ...]`.
They explicitly execute trusted local mods; use disposable working/save directories.
`--check-mods` reads `mods/` beside the executable; `--check-gameplay` reads it from
the working directory. The latter uses the existing friends probe and original ROMs, with no-device audio.
For a patch with `baseGame: any`, run each supported cartridge separately.
Omitting `--game` preserves the S3K default. A patch with a fixed game must match
that game, and a standalone game takes no `--game`. The probe checks the detected
ROM before launching a patch. For example, with a trusted `mods/sitar-hero.jar`
in a disposable working directory and fresh output paths, run

```bash
"$ENGINE" -Dopenggf.headless.gl=surfaceless-egl --check-gameplay sitar-hero "$OUT" "$S1" "$S2" "$S3K" --game s2 local:casino-night:bongos:knuckles:hard:coop autoplay
```

Sitar Hero's `perform:`, `practice:` and `local:` commands wait for the song to
reach PLAY before the probe sends the next command.

Title-entry mods exercise their menu callbacks and reopen through the production
scene host and launcher; their hosted gameplay runs are outside this bounded check.
On Linux unset DISPLAY/WAYLAND_DISPLAY and pass
`-Dopenggf.headless.gl=surfaceless-egl` for display-free rendering.
`--audit /path/to/contract.tsv` adds an audit for deliberate missing-member controls.
`--check-master-discovery host [dns://resolver:port]` runs the engine's master discovery
(JNDI SRV lookup and the same-host candidate policy) and prints the dial order or the
fail-closed reason; it sends only DNS queries. The recipe adds `jdk.naming.dns` and a
`com.sun.jndi.dns.DnsContextFactory` reflection entry for it, and refuses to build without them.

```bash
python3 -m unittest discover -s tools/native-image -p 'test_*.py' -v
```

## Stageplay in the packaged game

The native game starts another copy of its executable for isolated Stageplay
playback and editor previews. The child runs the usual member audit and sends
its diagnostics to stderr. The parent expects only JSON replies on stdout.
Players need no Java installation for this.

Registration alone misses failures at the first checkpoint or after a seek.
The native preparation step generates reflection metadata for the engine's
rewind fields, state snapshots, palette timers and object recreation methods. These internal
types do not enter the Mod API pin.

### Live rewind in a packaged build

The hosted builders have no game media. After extracting the archive, use
your own verified media and the repository's input movies. Run each command
in a clean, disposable working directory with no external mods. Set `ENGINE`
to the absolute executable path and `REPO` to the checkout. On Linux use
an isolated display or add `-Dopenggf.headless.gl=surfaceless-egl` before
`--check-rewind`. Use the same arguments with `OpenGGF.exe` on Windows.

```sh
"$ENGINE" --check-rewind s1 "$REPO/s1.gen" "$REPO/src/test/resources/traces/s1/ghz1_fullrun/ghz1_fullrun.bk2"
"$ENGINE" --check-rewind s2 "$REPO/s2.gen"
"$ENGINE" --check-rewind s3k "$REPO/s3k.gen" "$REPO/src/test/resources/routes/s3k/fbz1-team-cold-released-fbz2-320.bk2"
"$ENGINE" --check-rewind scd "$REPO/Sonic CD (USA).chd"
```

Only controller input comes from the movies. The check holds the rewind
key for 60 ticks, checks player and camera state on every backward and
replayed frame, and requires the live clock to move. Green Hill, Emerald
Hill and Flying Battery must enter Act 2. A separately loaded Palmtree
Panic act has no campaign caller, so the check requires a signpost and
the results payout. The S3K command also checks the Angel Island intro.
This is a gameplay check without audio. Test the ordinary menu, a real
profile restart and earlier save files separately on disposable copies.

### Stageplay playback and previews

After building, set `OPEN_GGF` to the extracted executable and supply paths to
your own cartridges. From the checkout root, run the JDK 25 probe against that
executable. These Linux examples cover a prop, inspectable objects and an
Angel Island checkpoint. Keep the worker diagnostics if the check fails.

```bash
java -cp "target/native-mods/host-classes:target/classes:$(cat target/native-runtime-classpath.txt)" \
  com.openggf.tools.NativePreviewProbe "$OPEN_GGF" "$S1_ROM" "$S2_ROM" "$S3K_ROM" \
  examples/stageplay-demo/props/sitar-walk.stageplay \
  examples/stageplay-demo/day-off/day-off.stageplay \
  examples/three-islands/src/main/resources/stageplay/beach-reunion.stageplay \
  2>target/native-preview.log
```

The probe compares pixels, timeline samples, object inspection and terrain
answers against the matching JVM build, including after a backwards seek. The
gameplay check below also runs the editor's floor picker for an actor before it
joins the cast. This exercises the native parent encoding the player, starting
its worker and reading the terrain reply. Put the packaged
[example](../../examples/stageplay-demo/README.md) in a disposable working
directory as `mods/stageplay-demo.jar`. Run this from there with absolute paths.

```bash
env -u DISPLAY -u WAYLAND_DISPLAY "$OPEN_GGF" -Dopenggf.headless.gl=surfaceless-egl \
  --check-gameplay stageplay-demo output "$S1_ROM" "$S2_ROM" "$S3K_ROM"
```

## Native dependencies

Native image analysis uses LWJGL 3.4.1's upstream `unsafe` core classifier.
Its default Java 25 FFM callback generator fails before GL initialization in the
pinned native runtime. Other LWJGL modules' transitive ordinary-core jar is removed
from the native analysis classpath. Normal JVM builds retain the FFM backend.

`--benchmark-gameplay rom bk2 json traversal-frames measured-frames discarded-passes`
executes a level-local AIZ1 movie through `GameplayCaptureSession` and the real
`GameLoop`, rendering and completing every frame without pacing or readback.
It reports both elapsed frame time (including GPU waits) and all-thread process
CPU time from Linux `clock_gettime(CLOCK_PROCESS_CPUTIME_ID)`, using the existing
nearest-rank benchmark statistics. The CPU clock requires 64-bit glibc Linux;
this qualification command deliberately rejects other platforms. A first-frame
stdout marker lets the external driver include process launch and the native
retention audit in startup time. The final trajectory/object/pixel controls must
match before comparing runtimes. Audio and rewind are disabled; this is bounded
rendered gameplay evidence. On Linux unset `DISPLAY` and `WAYLAND_DISPLAY`, select
`-Dopenggf.headless.gl=surfaceless-egl`, and run the prebuilt matrix with
`tools/performance/run_isolated.py --audit-report target/native-benchmark/audit.json -- python3 tools/performance/native_matrix.py ...`.
The JVM launcher targets `com.openggf.tools.nativeimage.GameplayBenchmark` with
`target/native-mods/host-classes`, `target/classes` and the runtime dependencies
on its classpath; the matrix discards two complete JVM passes before its final
traversal and measured window. See the dated feasibility record for exact commands.
