# OpenGGF Linux testing & `agent-run` guide

Local builds and tests run on Linux through `tools/testing/maven_queue.py`,
which coordinates CPU and memory via `agent-run` (when available on `PATH` or
`$HOME/.local/bin/agent-run`), serializes writes to the current worktree's
`target/` directory with an `fcntl.flock`, strips `DISPLAY`/`WAYLAND_DISPLAY`
for display-free Mesa surfaceless EGL, and discovers verified ROMs/CHD
automatically.

Install the repository Git hooks once per worktree:

```bash
tools/testing/install-hooks.sh
```

## Build-only Maven execution and queued tests

### Suite presets

| Command | What runs |
|---|---|
| `python3 tools/testing/maven_queue.py --suite main` | Main regression suite (engine, physics, Linux surfaceless EGL rendering, audio, menus, rewind, multiplayer, stageplay, editor, Mod API) |
| `python3 tools/testing/maven_queue.py --suite main --forks 2` | Same main suite across 2 Surefire JVM forks (~2 min wall clock) |
| `python3 tools/testing/maven_queue.py --suite guards` | Structural/architectural guards (`-Pguards`, shared ArchUnit class graph, bytecode & policy invariants) |
| `python3 tools/testing/maven_queue.py --suite trace` | Canonical clean-boot trace replay chains, prefixes, round-trips and Sonic CD traces (`-Ptrace-replay`) |
| `python3 tools/testing/maven_queue.py --suite trace-torture --forks 2` | Full trace fleet torture sweep across ALL games (S1, S2, KiS2, S3K, Sonic CD), R6+R7 chains, and all standalone fixtures (`-Ptrace-torture`, 442 fixtures / 3.31M frames) plus compared-frame ledger |
| `python3 tools/testing/maven_queue.py --suite trace-torture --forks 2 --fill-missing` | Replay missing cartridge members independently in the same sweep. Require live and standalone comparisons of each cartridge special stage in a run. Missing, incomplete, art-only or divergent results fail the sweep. |
| `python3 tools/testing/maven_queue.py --suite segment --segment <dir>` | On-demand single-segment trace localizer (`TestTraceSegmentLocalizer`, `-Ptrace-segment`) |
| `python3 tools/testing/maven_queue.py --suite segment --segment @target/cold.list` | Replay each listed level from a new session. Generate the list with [the fleet summary](../../docs/guide/contributing/trace-replay.md#verifying-the-installed-fleet) after a complete sweep. |
| `python3 tools/testing/maven_queue.py --suite i18n` | UI i18n catalog unit tests, integrity check (`catalogs.py check`), and non-blocking translation gap warnings (`catalogs.py warn-gaps`) |
| `python3 tools/testing/maven_queue.py --suite all --forks 2` | Compile once, then run `main`, `guards`, and `i18n` |

Add `--no-roms` to reproduce ROM-free CI locally (skips `@RequiresRom` tests
without passing local `.gen`/`.chd` paths). Add `--display` only when
running an explicit windowed diagnostic.
For manual tests on Xvfb or a nested desktop, set `OPENGGF_DISCORD_PRESENCE=off` or pass `-Dopenggf.discord.presence=off` to Java to skip Discord without changing player settings.

### Focused Maven commands (pass-through)

Raw Maven arguments pass through to `mvn` with `-Dmse=off`,
`-Dopenggf.headless.gl=surfaceless-egl`, and verified ROM/CHD discovery:

```bash
python3 tools/testing/maven_queue.py -Dmse=off compile
python3 tools/testing/maven_queue.py -Dmse=off "-Dtest=TestCollisionLogic" test
python3 tools/testing/maven_queue.py -Dmse=off package -Dmaven.test.skip=true
```

For a launcher or distribution build, `-Dmaven.test.skip=true` omits both test
compilation and execution. Use `-DskipTests` instead when a later command needs
`target/test-classes` without running the tests yet. Neither is a validation run.

The main suite uses desktop GL. PR CI also runs the following pixel tests on
Mesa OpenGL ES in a separate JVM. Every named class must run without skips.
This checks shader output and texture uploads without a ROM. Android device
drivers still need testing on hardware.

```bash
python3 tools/testing/maven_queue.py --no-roms -Dmse=off -Dopenggf.headless.egl.api=es \
  -Dopenggf.surefire.reports=target/gles-reports \
  "-Dtest=TestSceneRenderer,TestEncounterDissolve,TestLevelOverlayCanvas,TestLevelPriorityPass,TestSonic1SpecialStageBackgroundPass,TestTilemapGpuRendererAtlasPages,TestShaderPixelCentreSampling,TestHczPriorityOverlay,TestHalfpipeLook,TestS3kLook,TestCdLook,TestLookHost" test
```

On Linux, `HeadlessGameBoot`, `GameplayCaptureSession` and
`MasterTitleCaptureTool` also accept `-Dopenggf.headless.gl=surfaceless-egl`
with `-Dopenggf.headless.egl.api=desktop` (core) or `=es` (ES 3.0).
Leave the API unset for legacy capture tools. Use a fresh JVM for each API.
LWJGL shares one process-wide function table between GL and ES. Reopening
the same API releases the previous context’s capabilities and installs new ones.
The [Linux ES comparison](../../docs/architecture/validation/performance/2027-01-01-linux-desktop-es.md)
records the 640 × 480 menu check, level samples and PC memory readings.
For a 2× gameplay viewport use `new GameplayCaptureSession(settings, 640, 448)`
with a logical width of 320. Changing the output width alone keeps the
224-line viewport and misses the ES combined terrain pass.

The [Android rendering comparison](../../docs/architecture/validation/performance/2026-12-20-android-rendering-parity.md)
records the ROM-backed routes, rewind intervals and sampling controls used
alongside this check.

### Repeat builds

Keep test sources under their declared package with the top-level class name as
the filename. For each test source root, including the racing and Boss Rush
sources, Maven expects the same relative path under `target/test-classes`.
A single mismatch can recompile the whole module on an unchanged run.

To diagnose it, run `python3 tools/testing/maven_queue.py -Dmse=off -Dmaven.compiler.showCompilationChanges=true test-compile`
twice in the same worktree. The second run should find both sets of classes up
to date. `TestBuildToolingGuard` checks the source-to-output paths on a clean
build.

### Reducing compiler memory on a fresh checkout

When memory is keeping jobs in the queue, try `--compact-maven` on 64-bit
HotSpot 25. The option applies only to this invocation. It adds
`-XX:+UseParallelGC -XX:+UseCompactObjectHeaders -XX:MaxNewSize=768m`
to `MAVEN_OPTS`. This limits the young generation where javac allocates
temporary objects. It leaves the maximum heap, Surefire fork options
and scheduler reservation unchanged. Extra collections can cost time.

```bash
python3 tools/testing/maven_queue.py --compact-maven --cores 3 --mem 4G --no-roms \
  -Dmse=off "-Dtest=TestCollisionLogic,TestSonic3kDecodingUtils,TestMasterTitleScreenAudio,TestSonic3kBootstrapResolver,TestHeadlessAudioOwnership" test
```

On `f7754ddcf6`, two clean Java 25 builds of these 21 cases peaked at
3.37 and 3.33 GiB of process-tree RSS with default settings. With the
three flags they peaked at 2.68 and 2.14 GiB. All case identities matched,
with no skips. These are samples from a shared machine. Check the peak
for your own selection, especially when running multiple test forks.

Use `--dry-run` to inspect the additions. If you already select a
collector, object header layout or young generation size, keep your
settings and omit this switch. Check the JVM settings in any local
launcher or argument file too.

### Resource scheduling (`agent-run`)

`maven_queue.py` wraps Maven commands with `agent-run` using suite-tuned
`--cores`, `--mem`, `--est`, and `--java-cores` flags (override with
`--cores`, `--mem`, `--est`, or disable with `--no-agent-run` when already
inside an owned allocation). Every worktree keeps its own `target/` directory
and a `maven-worktree.lock` in its Git directory. Never share build trees or
delete lock files.

When `target/test-classes` is absent, the main, guards, trace, trace-torture
and segment presets run `test-compile` and `surefire:test` in separate Maven
JVMs under one reservation and lock.
This releases the compiler heap before the first test fork, at the cost of
one more Maven startup. Compiler output goes to
`target/maven-queue-compile.log` and is printed on failure. The test log
keeps one Maven verdict for release and validation evidence. The all
preset already separates those phases and keeps its combined output.
On repeat runs the single-suite presets keep the goals together to save
startup time. Both paths let Maven check for changed inputs.
For a cold focused run, use `--suite main -Dtest=TestCollisionLogic`. Raw
Maven calls keep their original goals. Extra goals, profiles and custom
options that could have side effects keep the two goals together. This
includes goals supplied through `MAVEN_ARGS`.

Check `--dry-run` for the queue label. For example,
`agent-run --suggest --label "OpenGGF main --forks 2"` uses previous jobs
with that label. Filtered suites have a separate label. A `cold` test
label means the checkout lacked `target/test-classes` when the command
was submitted. Even warm runs can recompile after a source change.
The guards preset ignores `--forks`, and i18n and build-only jobs have
no test forks to reserve.

If a waiting command is interrupted, retry it from the same directory with
the same arguments while its detached ticket is still valid. Trace torture
chooses its sweep ID inside the reservation. Presets also check for compiled
tests there, so another build warming the tree does not change the ticket.
Each actual run still has a separate evidence ledger.

The old `--lean` switch is retired. Remove it and run the same queued command.
A single `-Dtest` still allows Maven to compile every test source. If javac
runs out of heap during `testCompile`, check the build JVM settings in
`MAVEN_OPTS`. A test fork running out of heap points to Surefire instead.
Its `surefire.argLine` defaults to `-Xmx3g` in the main build and `-Xmx2g`
in the trace replay profile. The `--mem` reservation covers the whole process
tree. It does not change either heap limit.

If the build JVM is competing for memory, try a one-off Maven setting
on a small CPU allocation. This bounds the Java heap and selects serial
garbage collection. Compiler memory needs vary across revisions.
Check existing `MAVEN_OPTS` for conflicting heap or collector settings
first. Keep enough room for the test fork.

```bash
MAVEN_OPTS="$MAVEN_OPTS -Xmx2304m -XX:+UseSerialGC" \
  python3 tools/testing/maven_queue.py --cores 3 --mem 4G --est 4m \
  -Dmse=off "-Dtest=TestCollisionLogic,TestSonic3kDecodingUtils" test
```

For a clean focused build, allow room for compilation. For example, on
Java 25 at `d39dffefeb`, `-Dtest=TestMasterTitleScreenAudio test` ran
eight cases after compiling 6,045 main and 2,583 test sources. The process
tree peaked at 3.53 GiB here, above the focused default of 3 GiB.
`--mem 4160M` reserves extra room for a similar run. Check the observed
peak before choosing a budget for another checkout.

If a clean build spends most of its samples in javac’s `Type.containsAny` or
`equalsIgnoreMetadata`, look for large `Map.ofEntries(Map.entry(...), ...)`
initialisers. Supplying the key and value types on the outer call, as in
`Map.<FieldKey, RewindFieldPolicy>ofEntries(...)`, lets Java 25 check the
entries without inferring hundreds of nested calls together. Compare
`.class` files built with the same JDK and flags before and after the edit.

### ROM and disc discovery

`tools/testing/rom_inputs.py` identifies verified `.gen` images by SHA-1 and
the Sonic CD (USA) `.chd` by its header raw-data SHA-1 in the current worktree
root (or, from a linked worktree, the main checkout) and passes absolute
`-Dsonic1.rom.path=`, `-Dsonic2.rom.path=`, `-Ds3k.rom.path=`, and
`-Dsoniccd.disc.path=` properties. Passing any ROM property explicitly overrides
discovery for that invocation.

To test the Japanese or European retail release, pin the CUE or CHD using
`-Dsoniccd.disc.path` and leave `-Dsoniccd.media.root` unset. The latter
selects USA for ordinary tests and supplies all three CUE directories for
[regional checks](../../docs/architecture/validation/2026-11-18-sonic-cd-regional-media.md#reproduce).
Use USA for the committed replays and the USA native comparison files.

Read-only tests using one Sonic CD image can register a static
`@RegisterExtension CdTestDisc` and call `borrow()` in the cases that need it.
The first call opens and hashes the disc. Later calls check the descriptor
and backing tracks, and JUnit closes it after the class. Each test still
owns its boot and game session. Open a separate disc for tests of media
identity, lifetime or changes to the input.

## Release and trace helpers

- `tools/testing/classify_surefire_skips.py` + `tools/testing/release-skip-policy.json`:
  classifies Surefire skips against declared host capabilities and rejects
  unexplained or required skips.
- `tools/testing/discord_issue_status.py` writes the bugs channel's issue updates for
  `discord-issues.yml`: new, fixed in the next update, and out now after a release.
- `tools/testing/release_media.py` checks the six cartridge identities and the
  USA disc header for the [private fixture runner](../../docs/project/release-publishing.md#media-on-the-private-fixture-runner).
  Use the queued launcher for local test runs.
- The [exact-candidate route pilot](../../docs/project/release-publishing.md#local-exact-candidate-rom-qualification)
  runs 27 Sonic and Tails route, restart, rewind and reload checks with the
  original locked-on cartridge. Only `--run --expected-candidate <full-sha>` with
  `--rom "s3k=$S3K_ROM_PATH"` binds the result to a reviewed commit.
- `tools/testing/assert_release_trace_coverage.py` and `compare_release_traces.py`
  require canonical replays, reject errors and unexpected skips and compare
  the selected tests, inputs and results against `release-trace-baseline.txt`.
  The five opt-in diagnostics and three external R52B controls may skip only
  for their recorded conditions. Both installed CD stage replays must run.
- `tools/testing/summarize_trace_torture.py`: reports the full committed trace
  fleet inventory (`--inventory`: 442 fixtures / 3.31M frames) and summarizes
  compared and zero-error frame counts from `target/trace-reports/`
  (`--reports target/trace-reports [--json summary.json] [--require-complete]`).
  The queued suite assigns a fresh sweep ID. Each installed path counts once,
  using the largest measured comparison count across attempts. An incomplete
  chain or an error in any attempt stays visible even when an isolated retry
  passes. Each run member needs a live comparison. If only its independent
  replay ran, the summary reports it as incomplete. Presentation-only
  bridges verify input, queue and art rows separately.
  Legacy reports without fixture identity cannot establish fleet coverage.
  Use the [window audit](../../docs/guide/contributing/trace-replay.md#verifying-the-installed-fleet)
  to reconcile the count for each attempt with the recorded frames.
  After the sweep, run the frozen July comparison against its owned
  reports with `python3 tools/testing/maven_queue.py -Dmse=off -Ptrace-replay -Dtest=TestTraceBaselineRegression -Dtrace.baseline.enabled=true test`.
  Pass the same `-Dopenggf.trace.reports` value if the sweep used a custom path.
  For isolated diagnostics, `--suite segment` accepts a cartridge fixture,
  a run directory, or `@path` with one fixture per line. Each starts fresh.
  The original Angel Island to Hydrocity recording ends during a load.
  The localizer runs its dedicated test, which checks all recorded
  completions and the exact four pending jobs at the handoff. A copy
  outside the selected fixture root still needs an empty queue.
  A presentation bridge has no independent gameplay start. The localizer
  fails that member and names its run, including when selected through a
  list or run directory. Use `python3 tools/testing/maven_queue.py --suite trace`
  to check release run chains, including the bridge's input, queues and art.
- `tools/testing/validate-trace-reports.py`: validates V5 trace report JSON.
- `tools/testing/checked_commit.py`: verifies staged scope, seven policy
  trailers, and `Co-authored-by` lines before running `git commit`.
- `tools/i18n/catalogs.py`: validates UI localization catalogs (`check`),
  reports coverage (`status`), and prints non-blocking missing/stale/fallback
  translation gap warnings (`warn-gaps --base origin/develop --ci-annotations`).

Run all Python tooling tests:

```bash
python3 -m unittest discover -s tools/testing -p "test_*.py"
python3 -m unittest discover -s tools/i18n -p "test_*.py"
```

## Batching and queue diagnosis

For one revision, profile, media set and JVM configuration, give Surefire the
related selectors together. This pays for one queue admission, Maven startup
and compile. For whole classes in the default profile that should all run
without skips, put wrapper options first and end with `--batch` and the
class names.

```bash
python3 tools/testing/maven_queue.py --no-roms --batch TestCollisionLogic TestSonic3kDecodingUtils
```

Surefire can report success when only one name in a list matched. The
[batch worker](focused_batch.py) checks a fresh directory under
`target/focused-reports/` after Maven exits. Trust the wrapper exit status.
A missing or ambiguous class, a skipped case or a test failure fails the
batch. A class name may include its package. Exact duplicates run once.
Check the printed report directory for the individual results.

For methods, patterns, custom profiles or expected skips, use Maven's
`-Dtest` and check the reported names and skips yourself. For example, this
runs the same two classes without the extra checks.

```bash
python3 tools/testing/maven_queue.py -Dmse=off "-Dtest=TestCollisionLogic,TestSonic3kDecodingUtils" test
```

For independent cartridge segments, put one relative fixture directory per
line in a list and pass `--suite segment --segment @target/cold.list`. The
localiser starts a fresh session for each entry. A continuous run still needs
its own replay. Keep separate runs for different inputs, process isolation
or when a failure changes what you need to try next.

Use `agent-run --status` to see the blocking resource. A queue draining for an
older waiter can leave processors idle while it makes room for that job.
Keep the pending command alive. If the work can yield to other projects,
prefix the next sweep with `AGENT_RUN_PRIORITY=background`. Reserve exclusive
access for measurements that require an idle host.

For a longer view, run the report from the checkout root. Add another
`--root` for linked worktrees outside this directory. Keep raw logs local.

```bash
python3 tools/testing/report_compute.py --agents-only --root "$PWD" \
  "${XDG_STATE_HOME:-$HOME/.local/state}"/agent-run/telemetry*.jsonl*
```

- Use `--since` and `--until` for an inclusive start and exclusive end by
  completion time, in ISO format with UTC as the default. Use `--label` for
  an exact match or `--label-prefix 'route '` for a family of jobs with
  different run numbers. The prefix is literal and case-sensitive. A generic
  `mvn` label can cover several workloads.
- Add `--label mvn --memory-by-request` to separate jobs by requested cores,
  memory and duration. Each group shows the median and 95th percentile of
  sampled peak RSS, and how often the peak exceeded the reservation. A short
  rerun and a fresh compile can request the same memory and use very different
  amounts. Check sample counts before changing a reservation.
- Compare the same inputs, fork count and cold or warm build state. CPU
  core-hours use average cores times sampled wall time. The report compares
  the average core count and peak process-tree RSS with the requested
  budgets. A brief spike can exceed a reservation. Both measures are sampled.
- Queued job-hours add across overlapping jobs. The clock estimate counts
  overlapping waits once. It uses the full waits of jobs completed in the
  selected interval, including any time spent waiting before `--since`.
  For jobs waiting over ten minutes and running under 30 seconds, compare
  queued and admitted hours. Review nonzero exits for startup failures.
  When many short jobs succeed, look for independent checks that can share
  one admission. For a set of route searches, try a complete search and
  verification first so a missing input or bad command only costs one slot.
- Each recorded interval has one category, with simultaneous CPU and
  memory pressure counted together.
  The report scales polling overshoot back to that job's wait and leaves
  unexplained time unclassified. Percentiles select the observed value at
  the zero-based index `floor(p × (n − 1))`. Nonzero exits include expected
  failures such as negative controls.

## Checking validation inputs

Use `check_validation_inputs.py` only where existing policy permits reuse.
It reads one completed queued Maven invocation. A match cannot waive required
checks or establish a CI verdict. Keep the tested checkout frozen and use
full PR head, base and actual checkout commit IDs from GitHub. Refresh all
three for the candidate. A tested branch head must include the base.
A merge must have exactly those parents in base-first order. The filtered
version resource embeds the commit, so even a tree-identical new commit
requires fresh validation.

Start in an uncompiled clean checkout. In each checkout, prepare the same
profile's generated resources and dependency classpath, and write
`target/validation.env` with the actual nonsecret JDK, Maven, platform,
renderer, media and other effective settings. Do not dump the environment.
Add `--input PATH` for each additional plugin, fixture or generated input.
Relative paths resolve in each checkout. Use a new external `$RUN` directory.

```bash
python3 tools/testing/maven_queue.py --no-roms -Dmse=off -B generate-resources \
  dependency:build-classpath -DincludeScope=test -Dmdep.outputFile=target/validation.cp
# Supply target/validation.env before taking the snapshot.
proof=(python3 -B tools/testing/check_validation_inputs.py)
pins=(--head "$PR_HEAD" --base "$PR_BASE" --commit "$TESTED_COMMIT")
scope=(--coverage TestSonic3kDecodingUtils --log "$RUN/test.log")
run=(python3 tools/testing/maven_queue.py --no-roms -Dmse=off -B -Dtest=TestSonic3kDecodingUtils test)
"${proof[@]}" before "${pins[@]}" "${scope[@]}" -- "${run[@]}" > "$RUN/before.json" &&
  "${run[@]}" > "$RUN/test.log" 2>&1
```

Only after success, prepare the candidate independently as above and run
`python3 tools/testing/maven_queue.py --no-roms -Dmse=off -B test-compile` there. Never
copy `target/`. From the frozen tested checkout, compare the live files.

```bash
"${proof[@]}" compare --before "$RUN/before.json" --candidate "$CANDIDATE" \
  --head "$CURRENT_HEAD" --base "$CURRENT_BASE" --commit "$CURRENT_COMMIT" \
  "${scope[@]}" -- "${run[@]}"
```

Use an exact `-Dtest` selection or a single `main`, `guards` or `trace` suite.
For guards pass `--reports target/guard-reports`. Keep the argv and environment
declarations accurate. The tool hashes them without executing the command.
It checks Git (including hidden submodule edits), the POM's source and
resource trees including racing and Boss Rush, Maven configuration,
`target/generated-*`, `target/compiler-processors`, discovered media, ordered
dependency bytes, compiled outputs and fresh Surefire evidence. A stale
before file that omits any of these inputs cannot establish equivalence.
Review actual coverage and suite skips separately. Rerun the selection if
a focused test skipped, a media path was overridden, the evidence is
incomplete or XML totals disagree. The tool also rejects compiled outputs
touched after Surefire wrote its first report. If inputs changed during
compilation, invalidate stale outputs and rebuild first. The check assumes
exclusive checkouts and stable external inputs. It cannot detect every
transient write or undeclared input.

## Rendered frame region comparisons

`tools/testing/compare_frame_regions.py` checks lockstep stock, clean-baseline,
and candidate rendered PNGs against an authored-geometry region ledger so
changes stay confined to declared regions and native remnants are flagged:

```bash
python3 -m unittest discover -s tools/testing -p "test_compare_frame_regions.py"
```

### Shared-screen campaign survey

[The survey](coop_survey/survey.sh) compares a fresh solo start to a second
pad trailing by six passes or standing still. The optional `seed` mode varies
the second pad deterministically. Use a new results directory and the same
recordings for each comparison. A failed movie is a lead for investigation.
The solo control must reach the relevant section before it can establish a
co-op regression.

From the checkout root with Java 25, the usual verified media, the private
co-op study directory (`inputs/emerald-hill-2.pads` and
`inputs/angel-island-1.pads`), and the local CD native recording library
(`rehost-long` and `rehost-boss-*`), run

```bash
export COOP_ART=/path/to/shared-screen CD_NATIVE=/path/to/native
agent-run --cores 5 --mem 4096M --est 430 --java-cores --label "OpenGGF co-op survey" -- \
  bash tools/testing/coop_survey/survey.sh "$COOP_ART/survey/new"
```

The script runs focused tests via the Maven queue, then qualifies each fresh solo start before replaying its buttons with a partner. It takes the buttons
from cartridge fixtures, route recordings, and the local files. It reads
recording spans and identities from metadata. On matching V5 recordings, the
three counter columns alone go to TraceExecutionModel. Held rows use
RecordingFrameDriver.skipFrameFromRecording without a new pad poll.
Standalone route scripts run as authored. The second pad runs only after a
solo handoff. A failed control leaves the co-op outcome unproven. It never imports trace state,
saved games, object positions or timing. It writes a table, a compact TSV of
outcomes, and an input index. No frames or audio are recorded. Set
`MODES=solo,copy,idle,seed` to add a fourth attempt per act.
