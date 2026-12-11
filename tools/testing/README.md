# Testing utilities

OpenGGF uses Maven directly. Build and test output stays below the current
worktree's `target/` directory.

Install the repository hooks once per worktree:

```bash
tools/testing/install-hooks.sh
```

PowerShell uses `tools/testing/install-hooks.ps1`.

## Default suite and release-only validation

Plain Maven `test` and `package` use the existing bounded `smoke` exclusions.
`-Psmoke` remains an explicit alias. Use this suite for routine development,
integration, baseline comparisons, pull requests and manual CI. Add focused
regressions, affected traces and structural guards as needed. Full ordinary suites
are **only** for preparing a new version for public release:

```bash
# Routine broad coverage: all smoke candidates, queued in batches plus guards.
python3 tools/testing/run_categories.py --category all --run
# Public release preparation only; includes slow ordinary oracles, not manual audits.
python3 tools/testing/maven_queue.py -Dmse=off -Pfull-suite test -B
```

The Release workflow explicitly opts into `full-suite`, including manual release
preparation and ROM-fixture validation. Separate trace/audio/route profiles retain
their own prerequisites. For a targeted slow oracle during development, use an exact
`-Dtest` selector and `-Dsurefire.excludedGroups=`; do not use that override for an
unfiltered routine run. Smoke passes do not establish exhaustive-oracle coverage. ROM-heavy smoke runs can
still take an hour overall; the category runner yields shared admission between
batches rather than holding it for that whole duration. Raw unfiltered Maven `test`
and `package` remain monolithic. Use the runner for routine broad coverage and
package with `-DskipTests` after the required validation.
In category plan JSON, `full` means all smoke categories were selected, not that
the release-only full suite will run; `suite` and `scope` identify the bounded lane.

## Exceptional exhaustive audits

`exhaustive-audit` is a deliberately manual lane, excluded from plain Maven,
smoke, guards, CI and release `full-suite`. It is not an integration gate. Use it
only for an explicitly requested configuration sweep or source-policy audit:

```bash
python3 tools/testing/maven_queue.py -Dmse=off -Pexhaustive-audit test -B
# Prefer the particular audit under investigation:
python3 tools/testing/maven_queue.py -Dmse=off -Pexhaustive-audit \
  '-Dtest=TestS3kAiz2EntryMatrix' test -B
```

Supply the original absolute ROM paths for the selected ROM-backed audits.
The profile selects only `@Tag("exhaustive-audit")` tests and restores their normal
filename discovery, including guards. Do not combine it with another selection
profile. It contains the eight canonical acts' complete 140-row entry/reload
products, 980 bonus-stage/portal/slot products, the deleted-codec wording scan,
the whole-tree clock-parameter terminology check, and the Java wrapper that
launches the complete Python release-tool suites. The release workflow retains
its explicit Python tool checks, and tool changes run their affected Python
tests directly. Routine entry and actual
reload checks retain a deterministic supported-pair covering set; all existing
bonus pilots and behavioral authority guards remain routine. This trades
three/four-axis exhaustive combinations for lower local cost, not for a claim of
complete configuration certification. See the
[selection and validation record](../../docs/architecture/research/2026-10-27-local-validation-cost.md).


The Sonic Survivors 20,000-frame endless soak is also manual audit coverage.
Its unchanged body remains available; routine smoke instead has a three-frame
live boundary witness after normal run entry, plus the independent
expiry/pause/rewind/deadline controls. The short witness explicitly seeds its
pre-boundary clocks and crowd. It verifies actual new wave/formation objects and
expired-object removal, not just injected counters; it does not certify a
continuous five-minute history.

Routine change-based smoke has a **15-minute wall budget**, including preparation
and Maven queue waits. Hosted PR CI exercises only tests that can run without
ROMs or discs. Keep routine
checks discriminating and preserve long sweeps in their existing explicit profiles.
Record wall time, queue waits and Maven execution separately. The
[historical measurement](../../docs/architecture/research/2026-10-27-local-validation-cost.md#thirty-minute-local-command-target)
describes the earlier all-category command on a different host.

Within the single guard JVM, the native-holder and active-payload source audits
use at most two parser threads through `SourceScanExecutor`. Each task owns its
compiler/file manager and scanner state; results merge in source order and all
workers finish before teardown, including after failure. Jupiter execution
remains serial and the existing 3 GiB guard heap/admission budget remains in use.
The [focused experiment](../../docs/architecture/research/2026-10-27-local-validation-cost.md#bounded-parser-concurrency-experiment)
reduced their combined reported class time from 37.92 seconds to 24.70–25.06
seconds, with a small increase in sampled test-process RSS. This measures those
two audits, not a new complete-suite duration or low-heap qualification.

## Coordination and progress

- Give delegated work a bounded outcome, owned files/worktree, focused checks
  and a stopping condition. Delegate independent work that can advance the task;
  do not create extra workers just to watch the same job or repeat an unchanged review.
- One lead owns the delivery-wide validation plan and schedules combined smoke
  coverage when the policy below requires it. Workers validate their own changes
  with relevant focused checks; do not assign the same broad run to every worker.
- Before submitting costly validation, check the task's existing queued/running
  jobs. For the same unchanged worktree/source fingerprint (including uncommitted
  inputs), selection, fixtures, flags and environment, use the existing job
  instead of submitting another copy. A completed result is
  reusable only when current policy permits it and its tested state and coverage
  match; a branch name or identical command alone is insufficient. New edits,
  failures or unresolved risk still require the affected checks.
- Keep one command session and one observer per job. Prefer completion
  notifications or a bounded wait. For lengthy jobs that need polling, back off
  to 30–60 seconds or longer, read only changed status or a bounded final
  summary, and avoid repeated full-log reads or identical progress commands.
  Report meaningful progress to the user independently of the polling cadence.
- Queue waiting is pending work, not a failed run. Keep the existing request
  alive and advance independent work while it waits. Cancel only task-owned jobs
  that are no longer needed; do not restart a request merely because admission is
  slow. Coordination never bypasses the Maven queue, changes resource limits or
  forces unrelated worktrees to serialize.
- At a work-slice boundary, handoff, compaction or changed blocker, update a
  compact checkpoint in the existing task plan/status or a task message: outcome,
  current/tested SHA and relevant uncommitted changes, ownership,
  validation selection/results/limits, live job
  handles, blocker and next action. Reuse that summary; load only the references
  needed for the next question. Do not create pass caches, validation receipts or
  extra log archives; existing diagnostic cleanup still applies.
- Distinguish queue delay, execution, user-response waits and unmeasured time in
  status reports. Parallel worker/process intervals overlap; their sum is not
  elapsed delivery time. Report unavailable timing as unknown.

## Test categories

Use Python 3.11+ and Java 25. The runner uses the existing Maven defaults and exclusions;
ordinary lanes explicitly select `smoke`, excluding exhaustive `slow-suite` and performance
measurements even when every category is selected. Full-suite validation is public-release-only.

```bash
python3 tools/testing/run_categories.py --list
# Compact plan: categories, candidate counts and changed paths.
python3 tools/testing/run_categories.py --base develop
# Validate a finished change against its actual integration base, including local edits.
python3 tools/testing/run_categories.py --base develop --run
# Add coverage for a semantic dependency the source selector cannot discover.
python3 tools/testing/run_categories.py --base develop --category audio --run
# Focused development; not a substitute for the change-based delivery command.
python3 tools/testing/run_categories.py --category physics --run
# All bounded smoke categories and separate guards (still excludes slow-suite).
python3 tools/testing/run_categories.py --category all --run
# Linux without a display: use surfaceless EGL throughout the validation run.
python3 tools/testing/run_categories.py --category all --headless-gl surfaceless-egl --run
```

Use the actual integration branch or pinned base SHA. The diff includes committed,
staged, unstaged, deleted, renamed and untracked files. Both names of a rename
contribute. The planner selects changed ordinary Java test classes, tests that
reference changed types, tests of direct dependents, and users of shared test
helpers and base classes. Changed resource filenames are matched against
literal source references. Dependency matching uses Java identifiers and can
overselect types with the same name. Reflection and generated classes may
require an explicit category or domain check.

For prose without source consumers, check Markdown and edited example syntax,
relative links and anchors, generated mirrors (such as the skill trees), and
repository policy. Documentation referenced by main or test sources is treated
as a test input, including in mixed changes. The planner looks for paths,
filenames and directory reader references. It selects the tests that read
those inputs and enables the guards lane when a structural guard reads them.
The runner lists unmapped paths and uses the broad smoke inventory within the
budget when any path is unmapped. This covers build, workflow, test
infrastructure and resources whose consumers cannot be found. JUnit platform
configuration, service-registration files and globally registered JUnit
extensions explicitly select the same budgeted broad coverage and guards.

Explicit categories add candidates to a change-based plan within its budget.
Without `--run`, no Maven process starts. Use `--json` for the full selected,
deferred, unmapped, shared-input and guard-input lists.

On Linux, optional `--headless-gl surfaceless-egl` forwards the exact Maven argument
`-Dopenggf.headless.gl=surfaceless-egl` to `test-compile`, every ordinary batch and
the guard invocation. These Maven launches omit `DISPLAY` and `WAYLAND_DISPLAY`
even when the caller has a desktop session. The selected backend is recorded in
the plan, including the plan rebuilt under the worktree lock. Omitting the option
keeps the existing command defaults. The caller's environment, JVM capacity and
test selection stay unchanged.
Tool preflight checks prerequisites; it does not create or validate an EGL context.

| Category | Coverage |
|---|---|
| `common` | Shared and unclassified ordinary tests; included in explicit category runs |
| `physics` | Movement, collision, sensors, solid objects and playable sprites |
| `gameplay` | Objects, bosses, zone events, stages and game flow |
| `audio` | Audio drivers, synthesis, presentation and audio tooling, excluding exhaustive slow-suite oracles |
| `rendering` | Graphics, palettes, scrolling, sprite art and viewports |
| `rewind` | Rewind, recording, playback and save state |
| `content` | ROM decoding, compression and resource loading |
| `mods` | Mod API, creator content and SDK tools |
| `network` | Networking and presence integration |
| `tooling` | Editor, configuration, diagnostics, launchers and tool tests |

Ownership lives in `test-categories.json`. Package rules select a primary category; class-name
rules add cross-cutting categories for legacy locations. Recognized game/zone names
assign otherwise unowned legacy tests to gameplay without pulling audio-owned S2
oracles into gameplay. Categories overlap. New ordinary
classes without a narrower owner fall into `common`, so naming changes cannot silently drop
them. Candidate counts include Maven-discovered helper/abstract classes, not just executed tests.
The union covers the ordinary source inventory; Maven's existing tags and exclusions still apply.
The inventory reads the POM's ordinary test source directory and static
`build-helper-maven-plugin` `add-test-source` executions, including the separate
Time Attack and racing-server projects. Identical resolved roots are deduplicated;
missing/dynamic/escaping roots, overlapping roots, symlinked source children and
duplicate Java class paths fail planning instead of silently losing tests. Profile-only
source executions are outside the ordinary inventory.

The budget reserves time for cold compilation, Maven launches and queue delays.
Edited tests are prioritized, followed by direct references and one-hop
dependents. Affected disc tests get priority within each dependency tier when
the runner discovers a verified disc. Budgeted broad fallback distributes its
remaining capacity across test ownership categories.
The class estimates use conservative defaults and rounded overrides from slow
classes observed on PR #584. They are planning estimates. The wall deadline
also stops work when actual costs or queue delays exhaust the budget, allowing
time to reap Maven and report classes without completed batches. The external
`agent-run` queue may add wait before the runner starts.

When the estimate defers classes, the runner lists them by path and emits
`VERDICT BOUNDED` if the selected tests finish successfully. An interrupted
selection or a budget that defers every candidate reports
`VERDICT INCOMPLETE` and exits nonzero. Failure and unexplained-skip rules
still apply. Hosted PR CI exercises only tests that can run without ROMs or
discs. The runner names deferred cartridge ROM and Sonic CD disc classes
separately. Use `--base <sha> --rom-only --run` for affected cartridge tests,
`--base <sha> --disc-only --run` for affected Sonic CD disc tests, or
`--base <sha> --uncapped --run` for the entire affected selection. ROM selection
recognizes `@RequiresRom`, inherited gates, and standard cartridge lookup helpers.
Disc selection uses the exact skip policy.

Ordinary candidates are partitioned deterministically into batches of at most **50
source classes**, preserving the entire selected inventory and existing smoke tag
exclusions. The runner prepares compiled classes and resources once with
`test-compile` under its retained worktree lock, outside shared test admission.
Each batch then queues an independent `surefire:test` invocation against those
prepared artifacts. Existing heap qualification, fork reuse, smoke tags and ROM
argument handling apply to each batch. A POM contract check rejects lifecycle bindings or lane-profile changes
that this split cannot preserve; source changes during preparation or between
batches invalidate the run. Keep external IDE builds out of the worktree during
validation: they do not honor Maven's lock, and batches now reuse prepared output.
Shared fallback and `--category all` queue guards after ordinary batches.
Add `--guards` to request them for other selections. Trace
replay, native graphics, diagnostics, performance profiles and TraceChaser integration retain
their existing commands and prerequisites. Gameplay category coverage does not replace affected
replay fixtures or the domain skill's required checks. A category run is never a full trace sweep.

When reproducing a recorded category batch with a direct `surefire:test` goal,
keep its profiles, fork shape and inputs. Prepare the command's actual temporary
directories before launch: `test-concurrent` needs both `fork-1` and `fork-2`
under its configured `openggf.test.tmpdir`. The plugin goal skips lifecycle
initialization; an earlier `test-compile` using the default directory does not
prepare a different custom directory. Missing directories can appear as Mockito
agent-attachment failures or JUnit `TempDir` errors. Check the causal I/O error,
repair that prerequisite and retain the failed control before a justified rerun.
Ordinary focused checks should continue to use the queue wrapper's `test` lifecycle.

Use `--workers 2` to opt into the `test-concurrent` Maven profile for the ordinary lane.
The default is one reused JVM; the opt-in uses two reused JVMs with serial JUnit
execution. Normal batches retain 3 GiB heaps. Reviewed low-heap classes are grouped
into separate batches with 1 GiB Maven/test heaps; two-fork low-heap batches use
shared 5 GiB / 8-core admission. Heavy two-fork batches retain the normal exclusive budget. Allow memory for both heaps, Maven and native allocations.
Guards keep their separate single-worker invocation. Selection is unchanged; compare matched runs before choosing two workers on a new machine.
This distributes test classes between JVMs, so one long class cannot use both workers.

The ordinary FBZ matrix keeps one full native route plus independent compatibility
checks. `mvn -Dmse=off -Pfbz-routes test -B` selects the exhaustive eleven-route
matrix instead; supply all three verified ROM paths as described in the
[headless guide](../../docs/guide/contributing/headless-testing.md#fbz-compatibility-and-exhaustive-routes).
Run that additional lane for FBZ traversal changes and exhaustive ROM validation.
The category runner's ordinary/guard result does not include this lane.

The runner and the focused queue share `rom_inputs.py`, which identifies existing `.gen`
files by the documented SHA-1 identities and passes absolute ROM paths. It also passes a
Sonic CD (USA) CHD as `soniccd.disc.path`, identified by its CHD v5 header's raw-data SHA-1
(only the 124-byte header is read; the engine verifies the whole disc when a test opens it).
A caller's `soniccd.media.root` covers the disc and suppresses that injection. The skip classifier then declares the `soniccd_disc` input present, so a single-disc
Sonic CD test that still skips is required, not allowed; `soniccd_media` stays present only for
an explicit media root, which the regional and CUE-layout tests need. It searches the
worktree root first, then an explicit `--rom-directory /absolute/original/ROM/directory`,
then the repository's main checkout when the root is a linked worktree. No other worktree
is searched. The first original found for a property wins, including the documented KiS2
lock-on dump when present. Each path is one Maven argument, including filenames with spaces.
This avoids Java environment injection and creates no ROM links or copies. A ROM property
already set in `MAVEN_ARGS`, `MAVEN_OPTS`, the JVM option variables, `.mvn` configuration or
the `SONIC_1/2/3K_ROM_PATH` variables stays the caller's choice. Discovery runs once per
invocation; the plan and verdict name the found, caller-supplied and missing ROM properties,
never ROM contents. A test skipped for a missing ROM has no skip-policy rule, so the run
reports incomplete rather than passed.

Each run starts in `target/category-tests/<run-id>/`. The plan retains the tested head,
working-tree fingerprint, ordinary worker count and selected source classes; command arrays record the exact Maven
arguments for preparation and every batch. `preparation.json` records build status,
elapsed time and the source fingerprint separately from JUnit coverage. A failed,
interrupted or timed-out preparation launches no batches and leaves the run
incomplete. `results.json` aggregates each lane's worker count, totals,
completed/planned batch counts, skipped cases and failure details, and `status.json`
distinguishes passed, failed and incomplete runs. Diagnostic lists are capped at 1,000 records
per kind with explicit omitted counts; messages/stacks are bounded excerpts; skip
classification counts are never capped. The runner checks exit status and nonempty
execution and rejects a changed working tree at completion. A failed Maven batch
without JUnit failure reports stops further execution and preserves the failed
batch identity and causal log; remaining coverage is incomplete. It does not cache or authenticate
passes for Git hooks, or claim that every candidate source produced a report.

Before deleting each batch's XML, the runner prints its three slowest reported
classes and retains the 20 slowest classes and individual test cases per lane in
`results.json` (`slowest_classes`, `slowest_cases`, each with `reported_seconds`).
The bounded ranking merges across all completed batches, preserving parameterized
case names. Class/suite and case times are separate Surefire observations: suite
setup can be expensive even when methods are cheap. Missing, invalid, negative or
nonfinite times are omitted from the rankings without changing outcome counts.
These are execution-cost clues, not elapsed delivery time; they exclude Maven
preparation and queue waits, may overlap across two forks, and do not attribute
work in a crashed JVM that produced no report. Existing acknowledgment/cleanup
rules remove these diagnostics along with the rest of the run.

### Validation decisions and failure attribution

Use JUnit 5/Jupiter. `-Dmse=off` exposes full Maven logs; PowerShell quotes
`-D...` arguments. Surefire inherits Maven's JVM; set `JAVA_HOME` to JDK 25.
Maven output belongs in the current worktree's `target/` directory. Do not share or
copy build trees. Per-Surefire-fork LWJGL extraction uses `target/test-tmp`.
Keep diagnostic output bounded with targeted searches and reads.

Use headless engine tests for behavior and offscreen captures for routine visual
validation and promo footage. Never automate focus or keyboard input on the user's
shared desktop. Window/focus/close diagnostics must use an owned isolated display
and fail before Engine launch if isolation is unavailable; never fall back to the
ambient X11/Wayland session. Keep such diagnostics separate from routine tests.

**Proportionate validation:** choose checks from changed behavior, consumers
and plausible failure modes. Focused regression/integration checks can replace
broad smoke when impact is bounded and understood and no cross-cutting risk
remains. Inspect the change-based plan and explain a disproportionate selection;
no further approval is needed. Shared algorithm, public contract, build/selection-policy,
timing/physics or uncertain changes normally use change-based smoke. Documentation-only
changes use syntax, links, mirrors, policy and scenario checks. Required affected
ROM/trace/domain checks remain separate; routine validation is not an exhaustive trace sweep.
Do not manually narrow the runner's selection; add semantic dependencies with `--category`.

Before broad smoke, state candidate class count, expected cost and stopping rule.
Complete required checks once; repeat for new edits, failures, repaired prerequisites
or unresolved risk. Do not rerun unchanged smoke on baseline, development and
integrated trees as a ceremony. Attribute disputed failures with bounded matched
baseline/current checks, comparing exact test identities, assertions and skips.
New/worsened failures block delivery. After a red broad run, fix regressions caused
by the change and verify narrowly; do not fix unrelated donor paths, graphics helpers
or platform tooling merely to turn it green. Unattributed failures remain explicitly
unattributed. Report remaining failures and incomplete coverage; partial validation
is never fully green and does not waive applicable CI/release gates.

For changes confined to the Python category-runner implementation/tests and its prose
(no POM, selection-policy, Java, workflow or hook changes), run the Python safety suite
and actual tool preflight, not the engine suite. Broader changes follow change-based validation.
A smoke/category/focused pass is bounded validation, never a full-suite pass.
Record exact commands, outcomes, skips and coverage limits. Public releases retain
full ordinary (`-Pfull-suite`), guards and required ROM/trace validation.
Before reporting suite results, read the
[measurement-hazard table](../../docs/agent-workflow/briefing-trace-rounds.md#measurement-hazards--all-produce-plausible-output);
attribute results to the command, commit and completed run and inspect skips.
The focused wrapper preserves Maven output/exit status and adds no test timeout;
local category timeouts do not alter CI/release timeouts.

### Skip classification and verdict

Every ordinary and guard skip is classified with `classify_surefire_skips.py` against
`release-skip-policy.json`, the release workflow's exact `class#method` policy. Each
lane records uncapped `skip_classification` counts and a bounded `unexplained_skips`
list. A skip that is unclassified, required (its input is declared present), depends
on an undeclared input, or lacks a report identity leaves the lane and run
**incomplete** with exit 1. Test failures take precedence (**failed**), and a lane
whose every case skipped still fails even when each skip is allowed.

The runner declares only inputs it can establish from the test environment: `gl` is
present when `DISPLAY` or `WAYLAND_DISPLAY` is set, matching the release gate's display check
(this capability describes display-backed GL; explicit EGL fixtures enforce
their own backend requirements). With `--headless-gl surfaceless-egl`, the runner
removes both display variables from Maven preparation and test launches and
reports display-backed GL as absent. `s2_bk2` and
`s3k_observations` are present when `JAVA_TOOL_OPTIONS`, `JDK_JAVA_OPTIONS`,
`_JAVA_OPTIONS` or `MAVEN_ARGS` passes their `-D` property; generated local
references are absent. Unparseable options and new policy inputs stay undeclared,
so their skips fail closed. A malformed policy stops `--run` and `--preflight`
before any tool or Maven launch.

Every run ends with one `VERDICT PASSED|FAILED|INCOMPLETE` line: tested head and
source fingerprint, selection mode and candidate classes, completed/planned batches
per lane, test/failure/error/skip totals with allowed/unexplained counts, missing ROM
properties, declared skip inputs, any stop reason, and the statement that it is a
bounded smoke selection, not a full-suite pass. Up to 20 unexplained skips per lane
are printed above it. Quote that line when reporting the run.

Rationale (2026-11-03): manual `results.json` inspection and acknowledgment after
every pass was ceremony, while a run whose skips nobody read could still report
success with missing ROMs or required inputs. Classifying with the existing release
policy keeps one authority; a separate wrapper or new selection/queue behaviour was
not needed. Add a policy rule only for a verified explicit opt-in gate or optional
input: the release classifier uses the same rules, so a rule also accepts that skip
there. Real failures and mandatory prerequisites never get rules.

### Cost, prerequisites and stopping

Every `--run` checks prerequisites before any test lane: Maven must use Java 25; selections with guards require executable Lua 5.4 (`LUA_BIN`,
default `lua`) and `pwsh` on PATH. Failures are collected before any test lane starts.
The Maven version probe holds a shared build-activity lease, inherited by its JVM,
so it waits for isolated measurements without joining the test queue. Its 20-second
launch timeout starts after that wait. The lease is released before guard-tool
checks and test admission; do not wrap preflight in another activity lease.
For an independent Maven/JDK version check, run `python3 tools/testing/maven_queue.py -v`
from the intended worktree (or use the current Main wrapper by absolute path).
A direct `mvn -v` also starts JVMs and must not bypass isolation; some launchers
run a suppressed `java -version` helper before the Maven launcher itself.
This checks tool launches, not ROM completeness, native display access or every fixture
prerequisite. On macOS use the known working native display/service permissions from the
first graphics launch, especially after a documented sandbox failure.
`--preflight` runs the same checks alone and also prints the skip-policy rule count,
declared skip inputs and found/missing ROM properties; it is optional, not a
required step before `--run`.

All-category selections and selections of at least 500 candidate classes print a cost warning.
These are bounded smoke selections, not exhaustive release validation.
The September normalization run measured about 24 minutes ordinary and 10 minutes guards;
this measured the former full ordinary suite, not today's smoke default. Category `--max-minutes` defaults to
**40 minutes of Maven execution** for explicit category, uncapped, ROM-only and disc-only runs.
For routine change-based runs, `--max-minutes` can shorten the 15-minute wall budget. There is also a **10-minute no-output timeout**.
Both terminate the Maven process tree and report incomplete validation. Queue waiting counts toward the change-based wall budget. Tool probes
have individual limits of up to 20 seconds.

Plan the combined checks against the pre-task integration SHA, finish focused fixes first,
and inspect failures before deciding what needs another run. No task registration,
receipts, cumulative budget, retry authorization or manual timing records are required.
Repeated checks should have a reason, such as changed code or repaired prerequisites;
there is no hard attempt limit. Partial or interrupted coverage never certifies a pass.

<a id="queued-maven-execution"></a>

### Build-only Maven execution and queued tests

Category `--run` commands automatically wait for a shared Maven slot across all linked
worktrees. For focused tests or lifecycle commands that run tests, run this from the intended
worktree (PowerShell accepts the same Python command):

```bash
python3 tools/testing/maven_queue.py -Dmse=off "-Dtest=TestCollisionLogic" test
python3 tools/testing/maven_queue.py -Dmse=off package
```

Test lifecycles (`test`, `package` or `verify`, optionally with `clean`) receive the same
verified ROM discovery as the category runner, so ordinary focused ROM-backed tests need
no hand-assembled `-D...rom.path` flags. The wrapper prints one line naming the found,
caller-supplied and missing properties. Admission, estimates and automatic lean
qualification use the command as typed, before ROM paths are appended. A command that
names any ROM property, including an intentionally empty `-Ds3k.rom.path=`, keeps exactly
its own ROM set; use that to pin a different dump or prove a skip. Build-only commands,
plugin goals, alternate POMs/reactor selections, custom `.mvn/maven.config`,
`MAVEN_ARGS`, `--stats` and `--dashboard` are never changed.
A missing ROM never blocks a ROM-free test; its ROM-gated tests skip, which is not a
ROM-backed pass. Discovery does not select a graphics backend.

Trace replay fixtures also bind those available images into the runtime ROM
catalogue after `@RequiresRom` resets configuration. The primary ROM test
property alone does not make a donor ROM available to built-in patches. The
standalone and chain replay bases use `TraceReplayRomCatalogueExtension` to
restore the bindings after each invocation, including the directory of an
explicit KiS2 lock-on image for tier-two assets. This supports isolated
worktrees without ROM links; a local `config.yaml` alone cannot survive the
fixture's configuration reset.

Other harnesses querying the runtime catalogue need their own binding. In
particular, `SceneRomLibrary` discovers inactive games through
`RomManager.catalogue()`, using reset configuration defaults and `user.dir`,
rather than the verified test properties. Different working-directory images
can therefore activate optional chapter checks that return early in another
worktree without a JUnit skip. Bind the intended images with
[`RomCatalogueFixture.bind(...)`](../../src/test/java/com/openggf/tests/RomCatalogueFixture.java)
after the primary fixture boots, and compare effective catalogue availability
when attributing failures. The
[matched directory controls](../../docs/architecture/audits/2026-11-06-ai-code-climb.md#c4c9-qualification-and-catalogue-attribution)
record this distinction. A fork-level `user.dir` diagnostic also changes
Java-relative fixture lookups; verify those paths and compiled-class ownership.

Build-only commands bypass the shared test scheduler automatically, including its
resource reservations, priority and serial override:

```bash
python3 tools/testing/maven_queue.py -Dmse=off compile
python3 tools/testing/maven_queue.py -Dmse=off test-compile
python3 tools/testing/maven_queue.py -Dmse=off -DskipTests package
python3 tools/testing/maven_queue.py -Dmse=off -DskipTests compile dependency:build-classpath -Dmdep.outputFile=target/examples-classpath.txt
```

They hold the current worktree's `maven-worktree.lock`, preventing concurrent
writes to its `target/` by another wrapped build or test. Ordinary tests in other
worktrees do not delay them. On POSIX they also hold a shared repository activity
lease during execution; isolated performance measurements can temporarily pause
builds as described below. Builds publish no shared waiting/running records or queue telemetry.
Direct `mvn compile` and `mvn -DskipTests package` are also allowed when nothing else
is writing this worktree's `target/`; use the wrapper when that exclusion matters.

Recognition covers this POM's lifecycle phases before `test`, later phases with
explicit `-DskipTests` or `-Dmaven.test.skip=true`, and `dependency:build-classpath`.
That dependency goal only resolves dependencies and writes a classpath; it does
not execute or fork tests. Mod launch shortcuts combine it with `compile`, so
their engine build bypasses the shared test queue. They can still wait for a
build or test using the same worktree's `target/`. The last definition of each
property wins; `false` does not skip tests. Split `-D`/`--define` forms are supported.
Arbitrary plugin goals (including direct Surefire/Failsafe goals), alternate POMs,
unknown profiles, non-default `.mvn/maven.config` and `MAVEN_ARGS` stay queued because
their test behavior is uncertain. A skip flag does not certify an arbitrary plugin
goal as build-only. Custom settings or Maven extensions may also change lifecycle
bindings; inspect those before relying on automatic recognition. A native-image build
with tests skipped bypasses admission too; its CPU/memory cost is not the Java-build
estimate. Build CPU/RAM is visible as ordinary host load when later tests seek admission.

`tools/performance/run_isolated.py` accepts only prebuilt measurement commands.
It first waits for its own worktree outside the test queue, then queues once for
exclusive test admission and takes the repository build
activity lease exclusively. Existing active builds finish; an intent mutex blocks
new builds while they drain and throughout measurement. Retained but idle category
worktrees do not delay it. Its own worktree remains locked to protect the measured
artifacts. Never request test admission or launch a build inside an activity lease.
The runner does not sweep other worktree locks, release admission and requeue, or
preempt running jobs. Queue hold time includes active-build draining; the measurement
audit's start/end timestamps cover the launched command instead. Category preparation
records activity waiting separately and excludes it from the execution timeout.

Use the updated wrappers in all participating worktrees, or invoke the main
workspace's wrapper by absolute path from the intended cwd. Running Python wrappers
retain their loaded code. Direct Maven/IDE builds and older wrappers do not honor
the activity lease; the measurement runner rejects observed bypassing build/test
processes through its existing 0.5-second `/proc` sampling, which can miss short
overlaps. The lease is scoped to linked worktrees, not other clones or arbitrary
host activity. No timing estimate is a hard runtime deadline.

On this Linux host (32 logical CPUs, Java 21.0.12.1, Maven 3.9.16), clean builds
of `607e97d54` measured on 2026-10-09 with the existing local dependency cache were:

- `clean compile`: 58.48 seconds, 1.524 GiB peak process-tree RSS, 1.891 average
  CPU cores, 53.3 MiB allocated under `target/`.
- `clean package -DskipTests`: 96.57 seconds, 3.427 GiB peak process-tree RSS,
  2.088 average CPU cores, 893.4 MiB allocated under `target/`. This still compiles
  test sources; `-Dmaven.test.skip=true` also skips test compilation.

Both used `python3 tools/testing/maven_queue.py -Dmse=off -B` with no custom
heap/thread limits and exited successfully. These are build measurements, not
suite validation or guaranteed resource limits. The existing `UsageSampler`
sampled the wrapper/Maven descendants every 100 ms; RSS sums shared pages and
short-lived peaks/CPU can be missed. Disk figures exclude the checkout and Maven's
dependency cache. Native-image compilation was not measured. The 7 GiB / 8-core
test reservation below includes a separate test JVM and is not a build requirement.

On Linux, exact focused commands with `-Dmse=off` automatically use the **lean
lane** when every selected class belongs to the reviewed small-test registry in
`maven_small.py` (90 classes, including the 35 bounded additions in the
[2026-10-24 qualification](../../docs/architecture/research/2026-10-24-lean-test-qualification.md)). Up to 50
classes or exact methods qualify per invocation. Unknown or ambiguous selectors,
profiles, custom properties/JVM settings and expensive fixture annotations keep
normal admission. Prepared category batches also use the separately reviewed
`BATCH_ONLY_CLASSES` pool; those registrations do not extend automatic focused
admission, which needs separate evidence for its standalone execution. The
wrapper prints when it selects the smaller budget. Use
`--normal` before Maven arguments to retain the larger heap.

To qualify a frequently used small class permanently, review its source and
fixtures, verify the exact focused command with `--lean`, add it to
`QUALIFIED_CLASSES` in `maven_small.py` and run the Python safety checks. Keep the
registry's source and invocation guards; a fast runtime or one low RSS sample is
not sufficient evidence.

For other focused tests with known bounded memory needs, explicitly use the lean lane:

```bash
python3 tools/testing/maven_queue.py --lean -Dmse=off "-Dtest=TestCollisionLogic" test
```

Automatic and explicit lean runs have two stages. First the caller's command, with
`test` replaced by `test-compile` (including any `clean`), compiles under the normal
Maven environment like a build: it holds this worktree's lock and the build activity
lease, but no test admission. The wrapper then releases the activity lease, keeps
the worktree lock, and queues once for test admission. Execution runs the caller's
selectors, properties and discovered ROMs with `surefire:test` in place of `test`,
so it never recompiles or cleans. It caps both Maven and the reused test JVM at
**1 GiB heap each**, preserving the Mockito agent, CDS setting and macOS
first-thread flag, and reserves **4 GiB RAM / 4 cores** rather than the normal
7 GiB / 8 cores. The same headroom, three-run ceiling and waiting order apply;
queue wait/hold telemetry covers only the test stage.

A failed compilation returns its exit status and launches no tests. A tracked or
untracked source edit during compilation or the admission wait stops the run
before tests launch. A POM that `test-compile` plus `surefire:test` could not
reproduce (the category runner's preparation contract) keeps an automatic
command on the normal lane and rejects explicit `--lean`. An out-of-memory test
run is a failed run; rerun that test with `--normal` and report the lean failure.
Nothing is retried automatically. Full suites, wildcard selectors, goals other
than `[clean] test`, explicit profiles, custom build/JVM overrides and custom
`.mvn` launch settings are rejected by `--lean`. Explicit lean remains a
development option; it does not qualify an unknown class for the aged-head
backfill allowance below.
Required broad, trace, native and release checks keep their coverage and lanes.
Ordinary category batches use bounded heaps only when every candidate qualifies. Qualified classes are grouped into separate batches of at
most 50, preserving their order within that pool and preserving the complete
selected multiset. One-worker low-heap batches use 4 GiB / 4-core admission;
two-worker low-heap batches use shared 5 GiB / 8-core admission, serial Jupiter
inside each fork and isolated temporary/native directories. Final source or
environment rejection keeps normal heaps and the requested workers. Includes and
assertions are unchanged; guards and mixed/heavy batches keep their existing budget.

An older worktree can use the updated wrapper by its absolute path while remaining
in the intended worktree: the caller's working directory selects the build tree.
For example, invoke `/path/to/main/tools/testing/maven_queue.py --lean ...` with
Python. Update worktree tooling for the new admission and aging rules throughout
the queue; older wrappers remain lock-compatible but reserve normal budgets.

Submit checks when ready, even while another agent is testing. Leave the command session
running: it prints a waiting notice every 30 seconds and starts automatically when it
acquires a slot. On Linux, the queue admits up to three invocations in different
worktrees when memory and CPU budgets fit. Category runs release shared CPU/RAM
admission after each ordinary batch and before guards, retaining their worktree
lock throughout so another command cannot overwrite `target/` or prune active
diagnostics. Each batch joins the ordinary waiting order afresh.
The same worktree always remains exclusive. Unsupported resource probes/platforms
and CPU allocations smaller than two per-run reservations retain serial execution.
There is no background service, task owner or approval step. Participating waiters
use short-run priority with aging; different clones have separate queues. Each command still uses its own worktree and `target/` directory.

Exact POM defaults `-Dsurefire.forkCount=1` and `-Dsurefire.reuseForks=true`
retain shared admission, including for trace/audio profiles. Other fork counts,
reuse settings, heap overrides or unknown profiles remain exclusive. A safe flag
does not neutralize an unsafe flag elsewhere in the command.

OS locks release automatically; never delete Maven queue/slot/worktree lock files
to force access. Waiting requires no permission or manual lock cleanup. Cancellation
releases a waiting request or stops its running Maven process tree; the slot is held
only during execution. Direct `mvn` bypasses the queue; use the wrapper for local builds/tests.
Do not clear required graphics flags to get a slot.

#### Queue telemetry

Each admitted or cancelled request appends one line to `.git/maven-queue-log.jsonl`:
kind (`focused`, `focused-lean`, `focused-auto-lean`, `full`, `category`, `category-full`, `profile:<names>`, `exclusive`,
`cleanup`, `category-batch`, `category-batch-lean`, `category-guards`), worktree name, wait and hold seconds, sampled peak RSS and mean CPU. It
records no Maven arguments and no test results, so it is not a validation receipt.
The log is trimmed to its newest half above 512 KiB. Summarise it with:

```bash
python3 tools/testing/maven_queue.py --stats
```

For a live browser view of the shared queue, run this from any linked worktree:

```bash
python3 tools/testing/maven_queue.py --dashboard
# Optional alternative port:
python3 tools/testing/maven_queue.py --dashboard --port 8767
```

Open `http://127.0.0.1:8766`. Keep the command running and stop it with Ctrl-C.
The dashboard uses Python's standard library, binds only to loopback, and refreshes
every two seconds. It shows running jobs, priority-ordered waiters, host resources,
per-job reservations and sampled usage, plus recent execution history. The Queue
history section adds four charts with shared time-range and job-kind filters:
mean wait by UTC finish weekday/hour, sampled peak RSS versus mean CPU cores,
estimated versus actual execution, and wait p50/p95 over UTC finish-time bins.
Hover or keyboard-focus marks for values and sample counts. Grey heatmap cells
and gaps in the percentile trend mean no samples, not zero wait.

Charts read the newest 512 KiB / at most 4,096 valid JSON records from the existing
rolling log, without changing retention. Invalid timestamps and missing fields
are excluded from affected views. Wait charts include cancelled/interrupted
requests; resource and estimate charts include only completed positive-duration
executions. Historical reservation budgets and build-only activity are absent,
so resource charts show observed usage, not reservation efficiency. Finish-time
bins do not measure queue occupancy, and overlapping waits are not delivery wall
time. Small samples make p95 unstable. Job-kind names do not establish suite coverage.

Pause and refresh controls affect only the display. It never submits, cancels or reorders jobs,
acquires admission slots, or prunes queue files. Completed history entries describe
the wrapper's execution outcome, not whether tests passed.

The admission summary shows the dashboard's loaded tooling revision, configured
standard budget, lean budget, registry size and per-invocation class limit.
Waiting rows show their own reported RAM/CPU reservations, including custom
values; legacy rows remain `Unknown` rather than inheriting the current defaults.
Registry membership still requires source and command-shape checks in the caller's
worktree. Updating files does not reload a running dashboard: restart only the
dashboard to load new code and registry entries. A warning identifies jobs with
newer tooling than the dashboard; leave queued and running test requests intact.

Scheduling age includes carried wait credit; it is separate from actual wait.
Older wrappers do not publish actual wait/start metadata, so those fields display
`Unknown`. Do not restart a test just to populate the view. On Linux the view
checks existing OS leases without taking locks; when liveness cannot be verified,
records are shown separately instead of counted as active jobs. Stale usage is
marked explicitly. Priority order is not a guaranteed start order: capacity and
worktree ownership can permit backfilling. The server serves only the dashboard
and `/api/queue`, with no file browsing or job-control endpoints.

New waiters publish why they cannot start: memory/CPU shortfall, occupied slots,
exclusive execution, their own busy worktree, priority or draining for an older
request. The view labels scheduler reports separately from resource observations
inferred for older clients. Reports expire after 15 seconds; incomplete or stale
observations remain unknown. An available backfill allowance is not a promise
that a job will fit or start next.

Live rows show the queue tooling revision and waiting PIDs, and name the earlier
request when a fresh scheduler report identifies it. Revisions are self-reported
and advisory; they never affect admission, priority or resource accounting.
"Current" means the job reports the dashboard's revision, not verified source
identity. A lower revision is older, a higher one is newer, and missing/malformed
metadata is unknown. Unknown does not prove obsolete behavior: wrappers from before
revision reporting can already contain the relevant fix. Bump `TOOLING_REVISION`
when admission, ordering, validation or lease semantics change. These stamps do
not identify the source commit or test coverage.

Updating main does not update another worktree's files or a running Python
process. Owners should use the current main-workspace wrapper by absolute path
from their intended cwd for subsequent commands. If a verified admission defect
requires replacing an obsolete waiting request, its owner first confirms that no
test/measurement child has started, cancels through the owned command session,
and confirms exit before one replacement with unchanged arguments and inputs.
Leave executing jobs intact. Never restart solely for queue delay or a tooling
badge, edit another owner's live request, or launch a duplicate.

The displayed scheduling estimate is a coarse ordering hint, often based on
class counts. It is not a measured runtime, a timeout, or a start-time prediction.

Peak RSS sums shared pages and two-second sampling misses short peaks; see the
[2026-09-15 profiling](../../docs/architecture/research/2026-09-15-maven-resource-admission.md).
The [2026-10-07 focused-throughput investigation](../../docs/architecture/research/2026-10-07-maven-focused-throughput.md)
records the lean lane's design, evidence and coverage limits.
The [2026-10-16 category-throughput investigation](../../docs/architecture/research/2026-10-16-test-throughput.md)
records preparation reuse, bounded continuation credit and small-job qualification.

#### Waiting order

New requests are ordered by estimated duration, then arrival time. After **five minutes**
a request enters an aged group ordered by arrival time, ahead of all unaged requests.
This protects larger runs from a continuous stream of new short checks. Five minutes
is a priority threshold, not a start-time guarantee: running Maven commands are never
preempted, and external resource pressure can still delay admission.

A category invocation carries bounded waiting credit across its ordinary batches
and guards. On each admission it caps accumulated credit plus actual queue wait at
five minutes, then subtracts the time spent holding the execution slot. For example,
a 3,600-second wait followed by 40 seconds of execution leaves 260 seconds of credit;
the next batch needs another 40 seconds of waiting to become aged. This prevents
each batch from losing all earlier waiting without allowing a long wait to buy
priority for the rest of the suite. Preparation and gaps between admissions earn
no credit. The balance lives only in that runner process; standalone Maven requests
keep their existing ordering. Queue telemetry always reports actual wait and hold
times, not this scheduling credit.

An unaged request blocked by its worktree, an exclusive run or resource limits can be
bypassed by another request that fits (backfilling). Once the oldest aged request
needs shared capacity, it normally drains existing runs. If only memory or CPU
blocks a resource-aware head, **one qualified small job** in a different worktree
may use spare capacity first: at most 4 GiB / 4 cores and a duration estimate of
60 seconds or less. The allowance is consumed only after actual admission and
stays spent after that small job finishes. Further admissions pause until the
aged request starts or leaves the queue. This bounds overtaking by count, not by
wall-clock time; a small job is never killed for exceeding its estimate. Serial
heads, occupied slots and unknown admission state still drain immediately.
An aged resource-aware request waiting only for its
own busy worktree allows unrelated trees to proceed: pausing them cannot release its
`target/`. Later requests for that same tree cannot overtake it, even if the holder
exits during a scheduler scan. Aged serial requests still drain the shared queue.
A category continuation retains its worktree lease: same-tree requests cannot
prevent that holder from resuming to finish and release `target/`. This also applies
to an aged serial waiter on that held tree; unrelated aged capacity requests keep
their normal priority. Execution locks, not the continuation marker, authorize work.
Foreign schedulers probe shared capacity for a retained-tree continuation so its
own worktree lease does not make it appear blocked and forfeit its priority.
Already-running backfill can still delay an older request. The gate-protected
`.git/maven-backfill.json` stores consumed allowances only for live waiting IDs;
it is not a pass cache or an execution lease. Missing state starts empty; malformed
or unwritable state disables extra backfill while normal admission stays available.
If another live waiter's worktree metadata disappears, admission ignores only
that foreign missing-lock/missing-parent combination, including an aged serial
waiter. Its owner retains the waiting lease. Own-worktree loss, busy locks,
permission failures and other I/O errors remain authoritative; the queue neither
recreates foreign metadata nor deletes locks or live waiting records.

Estimates are coarse ordering hints, independent of the RAM/CPU reservation:

| Request shape | Initial estimate |
|---|---:|
| Exact `-Dtest=Class` or `Class#method` selector | 30 seconds startup, plus 0.3 seconds per additional comma-separated selector |
| Ordinary category batch | 30 seconds startup, plus 0.3 seconds per additional candidate (at most 50) |
| Category guard lane | 180 seconds |
| Full suite, wildcard selector, or unknown Maven command/profile | 900 seconds |
| Explicit guard-only Maven run without a test selector | 180 seconds |
| Diagnostic acknowledgment | 1 second, exclusive metadata operation |

Estimates are capped at 900 seconds. The per-class allowance rounds the earlier
722-second / 2,588-class ordinary profile; it is only a rough average. The category
estimate uses the plan at submission;
the actual selection is recomputed after acquiring the worktree lock. Source
fingerprints are checked after shared-admission waits and after every batch; edits
invalidate the combined run instead of launching more batches from stale inputs. Compilation, expensive individual
tests and local cache state can make these estimates inaccurate. Aging handles mistakes;
there is no timing history, estimate override flag, timeout change or smaller heap budget
for a focused request. A short check submitted after a full suite has already started
cannot interrupt it, but may use the other slot when its resource budget fits.

The wrapper forwards Maven arguments without shell interpolation, streams normal output,
and returns Maven's exit status. It adds no timeout to a focused/raw Maven command.
Ctrl-C or SIGTERM cancels a waiting request or stops the running Maven process tree before
releasing the slot. Category runs retain their timeouts and diagnostic summaries. Category
selection is recomputed after the worktree wait; shared-admission waits are checked
against the combined source fingerprint. Execution timeouts accumulate across
batches and guards, excluding every queue wait.
Avoid editing that worktree during execution; the category runner rejects changed trees.

Admission uses available memory, CPU affinity, visible cgroup v2 limits and one-minute
system load. Each normal run reserves **7 GiB RAM and 8 CPU cores**, with **2 GiB
memory headroom**; the lean lane reserves **4 GiB and 4 cores**. Existing runs
retain their own full reservations. While a run holds a
slot, its wrapper samples the run's process tree every two seconds and publishes RSS and
recent CPU in an OS-leased `.git/maven-running/*.lease` record. Admission credits that
realised usage, capped at the run's own reservation, because OS counters already
contain it: without the credit, one grown full suite made a second run look unaffordable
on a 30 GiB host. A young run is uncredited until measured; a stale, malformed or
unlocked record (older wrapper, killed parent) earns no credit and keeps the full
normal reservation. This safely accounts for mixed normal/lean runs, with missing
usage or budget records making admission more conservative. These are admission
estimates, not hard limits or a guarantee against
unrelated host load. No running command is preempted when resources later fall.

The exact `-Dopenggf.headless.gl=surfaceless-egl` flag in `JAVA_TOOL_OPTIONS`,
`JDK_JAVA_OPTIONS` or `MAVEN_OPTS` selects the supported isolated graphics backend
without changing heap/fork/thread budgets. It therefore does **not** force global
exclusive admission and remains intact in the lean environment. Unknown options,
malformed quoting or that flag mixed with a resource override remain conservative.
This is a narrow allowance, not permission to strip flags or reduce reservations.

The estimate covers one reused test fork with the shared 3 GiB heap. That is the
single-worker default suite and the profiles that keep it: `smoke`, `guards`, `ci`,
`trace-replay`, `trace-segments`, `trace-replay-r7`, `trace-diagnostics`, `fbz-routes`,
`audio-reference` and `audio-local-wave`. A Python test pins that shape against `pom.xml`.
`benchmarks` (wall-clock sensitive), `test-concurrent` (two forks), `audio-stress`,
`tracechaser-integration`, packaging with tests and other profiles, heavy category `--workers 2`,
Maven thread/fork/heap overrides, and unrecognized options in `MAVEN_OPTS`,
`JAVA_TOOL_OPTIONS` or `JDK_JAVA_OPTIONS` retain exclusive execution. Implicit profiles
or heap settings in custom project/user Maven configuration are not detected; use the
serial override for those unmeasured shapes.

Use `OPENGGF_MAVEN_QUEUE=serial` for an exclusive run (in PowerShell, set
`$env:OPENGGF_MAVEN_QUEUE = 'serial'`). The default is `auto`. Serial callers and the
previous single-lock wrapper exclude resource-aware callers in both directions.
Shared Git settings tune the policy across linked worktrees:

```bash
git config openggf.mavenMaxRuns 3
git config openggf.mavenMemoryGiB 7
git config openggf.mavenCpuCores 8
git config openggf.mavenHeadroomGiB 2
```

Values must be positive and finite; `mavenMaxRuns` is an integer from 1 to 64. Change
settings between runs: callers read policy when they enter the queue. A request whose
budget cannot fit waits until resources or the request's configuration change; cancel
and resubmit after changing settings. Separate clones have separate reservations.

The shared Git directory contains `maven-queue.lock`, an OS-managed compatibility lock,
`maven-admission.lock` for atomic admission, and numbered `maven-slot-*.lock` leases.
Each worktree's Git directory also contains `maven-worktree.lock`. Their
presence is **not** evidence of an active run. Never delete these files to force access:
that could create two independent locks. Normal exits and handled cancellation release
them automatically. While waiting, the scheduler creates a unique leased
`maven-waiters/*.request` file under the shared Git directory containing only worktree
lock location, arrival time, estimated duration, execution mode and resource budget. No Maven arguments,
PIDs or gameplay data are stored. The OS lease determines liveness; dispatch/cancellation
removes the request, and later scheduler scans prune unlocked records from killed waiters.
These temporary request records are not validation receipts or manual task registration. On POSIX the Maven child
inherits all execution lock descriptors as protection against a killed Python parent. After a forced
kill, especially on Windows, check for surviving Maven/JVM processes before further work.
This is local coordination, not a sandbox against arbitrary commands.

Direct `mvn` and runners predating the single-lock queue do not participate. Use the
wrapper for local tests and for builds that need worktree exclusion. Previous single-lock and resource-admission wrappers remain lock-compatible, but
they do not publish priority requests and can bypass waiting order. Update participating
worktrees to this scheduler for its priority/aging policy to apply throughout the queue. Existing `openggf-validation/task.json`, `task.lock` and
`target/category-tests-last-broad.json` files are ignored, not migrated or deleted;
they do not authorize or block new runs. CI and release commands/gates are unchanged.

Changes confined to the Python runner/tests and this prose guidance use the Python safety
suite below plus actual tool preflight. Changes to selection policy, POM, Java, workflows
or hooks still require their normal change-based validation. This avoids launching tens
of thousands of engine tests to verify timeout, subprocess and retention behavior.

### Exploratory resource profiling

The optional profiler requires `psutil` in the Python launch environment. It invokes the
category runner, so queueing, timeouts, ROM discovery and diagnostics remain unchanged:

```bash
LUA_BIN=/usr/bin/lua5.4 python3 tools/testing/profile_maven.py --output target/maven-profile.json -- --category all --run
```

It samples descendant process RSS and cumulative user/system CPU once per second and
writes an aggregate JSON every 30 samples and at exit. Wall time and mean CPU include
queue wait; profile an uncontended queue for an isolated estimate. RSS sums shared pages
and can overcount physical memory; sampling misses short-lived processes and peaks,
so CPU time is a lower bound. It measures ordinary and guard lanes, not separate
trace/native profiles. Inspect category results and skips before describing coverage.
`complete` means the runner exited, not that tests passed. Record useful measurements
and conditions in the task's existing architecture artifact; remove temporary JSON
and acknowledge retained failed/incomplete category diagnostics after consuming them.

### Automatic storage cleanup

Acknowledgment holds the current worktree's lock and a shared compatibility lock.
It can overlap resource-aware Maven runs in other worktrees, but waits for writes
in its own tree and for legacy/serial exclusive clients. It does not occupy a JVM
slot, join the admission queue or require CPU/memory headroom.

Diagnostics are temporary, not a run history. A passing CLI run prints its verdict and
deletes its run directory; nothing remains to acknowledge. Failed or incomplete runs keep
bounded diagnostics. After reading `results.json` (including unexplained skips and
failures) and any relevant log tail, acknowledge consumption:

```bash
python3 tools/testing/run_categories.py --acknowledge <run-id>
```

This deletes the **entire run directory**, including summaries, plans and commands, without
running Maven. Only exact runner IDs are accepted, never paths or symlinked directories.
A repeated acknowledgment is harmless. Agents must acknowledge consumed, retained failed/incomplete results before
delivery; there is no background process that can detect when a human has read a file.

- Success logs and raw XML are deleted immediately after extracting results. A passing
  run's compact results are deleted after the verdict unless `--keep-diagnostics` was given.
  Direct `run_plan` callers (Python tests) keep passing runs for inspection.
- Failed/interrupted results include rolling log tails until acknowledged. Each Maven
  invocation keeps two chunks of at most **2 MiB each** while running. Read `.log.1` before
  `.log`. Raw XML is deleted after summary extraction.
- Before launching another run, the runner deletes all unacknowledged, recognized prior
  run directories, including legacy retained runs. This also cleans abandoned diagnostics;
  it never follows symlinks or prunes unrelated target contents.
- Only an explicit `--keep-diagnostics` on `--run` retains a passing run, or any run
  across later launches.
  Use it only at the user's request. Opt-in retention remains bounded to **two runs /
  100 MiB**, and acknowledgment deletes these folders too. Raw XML and temporary fixture
  data are still removed; this flag retains bounded logs and JSON, not complete build output.
- Each invocation uses its own `openggf.test.tmpdir` and `TMPDIR`/`TMP`/`TEMP`, deleted after
  Maven's process tree exits, including on handled interruption. After a force-killed runner,
  confirm its processes exited. The next launch removes leftovers.

No validation receipt or pass cache is written. The temporary storage needed by an active
test is not limited by the retention limit. Build caches, ROMs, unrelated target folders
and other worktrees are not pruned. Do not copy local logs into another archive to evade
cleanup. Dedicated release/partition evidence uses its existing explicit workflow below.

The selector, queue and retention tests run in the CI smoke and full test jobs. Run them locally after changes:

```bash
python3 -m unittest discover -s tools/testing -p 'test_run_categor*.py'
```

Two memory-observer controls compile and run small real JUnit fixtures when the
JDK and cached console JAR are available. Compilation holds the intended
repository worktree and shared build-activity leases; each Java probe uses normal
execution admission after compilation releases those leases. Their fixed 128 MiB
children use the existing 4 GiB/4-core small-job reservation and inherit their
leases; they do not reserve a normal 7 GiB Maven/engine job. These controls can wait behind isolated measurements even
though the rest of the Python safety suite uses private repositories or mocks.

## CI selection and scheduling

The Integration smoke workflow runs smoke on develop/next after a 30-minute quiet period, and
`push-policy.yml` runs branch policy from the last successful check. Non-draft pull
requests run branch policy, the smoke profile and separate guards. The hosted
jobs exercise only tests that can run without a ROM or disc. Manual CI uses
smoke and guards too. Feature/bugfix pushes run nothing. Direct integration pushes are not
guard-checked by CI. Master pushes run Release's explicit `-Pfull-suite`, guards,
packaging and publication. Manual Release dispatch is public-release preparation:
it validates/builds with full-suite without publishing. Routine CI dispatch never selects it.

## Daily local smoke on develop

Pull requests merge on budgeted change-based smoke plus hosted CI. Hosted
CI has no cartridge ROMs or Sonic CD disc. The bounded run names deferred
media-backed classes and provides targeted local completion commands. The
daily run covers the entire local smoke inventory, including affected and
unaffected cartridge ROM and Sonic CD disc classes, with two workers and
the separate guard lane.

Create a dedicated detached worktree once. Run the daily command from a
checkout containing this script after the change lands on develop. Use an
absolute path for the worktree and a persistent state directory outside it.

```bash
git fetch origin develop
git cowtree add --detach .worktrees/daily-smoke origin/develop
agent-run --mem 10G --cores 10 --est 2h \
  --label 'OpenGGF daily smoke' -- env LUA_BIN=/usr/bin/lua5.4 \
  python3 tools/testing/daily_smoke.py \
  --worktree "$PWD/.worktrees/daily-smoke" \
  --state-dir /absolute/path/to/daily-smoke-state
```

Schedule that command once a day. The script fetches and pins the current
`origin/develop` SHA each time. It requires the ordinary cartridge inputs and
a Sonic CD disc, uses surfaceless EGL, and preserves the normal Maven queue,
batch and fork settings. Use `--rom-directory` if verified media are stored
outside the checkout and its main checkout. Regional disc and native fixtures
continue to follow the existing input and skip rules. The Maven execution
limit defaults to 180 minutes, with queue time measured separately.

Each attempt writes its SHA, runner log, verdict and comparison in the state
directory. The compressed case inventory includes lane, class, test name,
outcome and occurrence count. The first complete run establishes the baseline.
Later runs report new, persistent and cleared failures, new skips, and identity additions and
removals against the previous complete daily run. New failures are reported
against the tested SHA range and its first-parent develop commits. The range
identifies the merges to investigate. A partial run, missing media or a fork
abort leaves the previous baseline in place, so the next comparison spans
the intervening commits. A complete run with JUnit failures can become the
baseline. Persistent failures remain in the daily report, and the command
exits nonzero for new failures, persistent failures or incomplete evidence.

If the daily fetch rejects a non-fast-forward update, confirm the force-push
was intentional, then refresh the tracking ref with
`git fetch origin +refs/heads/develop:refs/remotes/origin/develop`. If the old
daily SHA is outside the new develop history, the runner reports
`NON_LINEAR_HISTORY` and preserves the old baseline. Use a new
`--state-dir` to establish a baseline on the rewritten history and keep the old
directory for its records.

## Local PR gate on Forgejo

`pr_gate.py` posts bounded `local-ci/*` checks to the OpenGGF Forgejo
REST API. Use a repository-write token file readable only by the service
account. Start with a new state directory so previous forge approval and
status records cannot be reused by pull request number.

Each `poll` lists open, non-draft PRs into `develop`, `next` or `master`
and does the following:

- `local-ci/merge`: a `git merge-tree` check of the head against the base
  branch's current tip, on every poll. A failure names the conflicting paths.
- `local-ci/policy`: `validate-policy.sh ci-pr` from a throwaway merge of
  the head into the base tip, as the hosted `policy` job ran it.
- `local-ci/tests`: `run_categories.py --base <base tip> --guards --workers 2
  --headless-gl surfaceless-egl --run` on the same merge. The description
  summarises the final `VERDICT` line. `PASSED`, `BOUNDED` and no selected
  Java tests post success, `FAILED` posts failure and anything else posts error.

Policy and test evidence is current only for the exact head SHA and base tip
it tested. The test description starts with the tested base, such as
`develop@1a2b3c4d5e: passed: ...`, and the report shows it in its own column.
When the head changes, the PR queues for a new run. When the base moves under
an unchanged head, the old evidence becomes stale: the policy and test
statuses return to `pending` with "stale: tested against develop@<old>;
queued", and the PR joins the queue. `pr_gate.py rerun <number>` also queues
it.

A poll runs at most `--max-runs` PRs (default 1), so a develop merge that
makes every PR stale does not launch the whole queue. Candidates run in this
order: explicit reruns, interrupted runs, heads without evidence, then stale
evidence. Ties go to the PR updated longest ago, then the lower PR number.
Other waiting heads show `pending` until a later poll reaches them. A head
that conflicts with its base is not tested.

Only PRs whose head repository is `OpenGGF/OpenGGF` run code. A fork PR gets
the merge check and a pending `local-ci/tests` status, "awaiting maintainer
approval". After reviewing the fork's code, approve exactly that head with
`pr_gate.py approve <number> <head-sha>`. A new push needs a new approval.

The throwaway merge uses `git merge --no-ff --no-commit` in a dedicated
detached worktree. Nothing is committed or pushed. Before and after each run,
the gate aborts the merge, resets and removes untracked files. It deletes
`target/` before each run, so failed-run diagnostics stay until the next one. Ignored files, including the ROM links from the post-checkout hook,
stay in place. A lock in the state directory and one in the worktree's
metadata make an overlapping poll exit at once. Run the gate outside
`agent-run`; `run_categories.py` queues its own Maven work.

The state directory, outside the repository, holds `results/<number>.json`,
`approvals/`, `reruns/` and per-run logs in `logs/`. Each poll writes
`status.json` and `index.html` there. They list every open PR with its title,
branch, head SHA, merge, policy and test states, run time and log path.
Statuses carry no `target_url` because the logs are local. `--dry-run` prints
the statuses and runs it would make, without posting, testing or recording.

Create the dedicated worktree once and run the gate from a checkout that
contains the script. Use absolute paths for the worktree and the state
directory.

```bash
git fetch origin develop
git cowtree add --detach .worktrees/pr-gate origin/develop
STATE=/absolute/path/to/forgejo-pr-gate-state
env LUA_BIN=/usr/bin/lua5.4 python3 tools/testing/pr_gate.py --state-dir "$STATE" --token-file "$HOME/.config/openggf/forgejo-pr-gate-token" \
  poll --worktree "$PWD/.worktrees/pr-gate"
python3 tools/testing/pr_gate.py --state-dir "$STATE" status
python3 tools/testing/pr_gate.py --state-dir "$STATE" rerun 123
python3 tools/testing/pr_gate.py --state-dir "$STATE" approve 124 <full-head-sha>
python3 -m unittest discover -s tools/testing -p 'test_pr_gate.py'
```

`poll --only <number>` limits statuses and runs to that PR. The report still
lists every open PR. Guards need Lua 5.4 and `pwsh` on `PATH`, as for any
guard run.

To poll every 15 minutes, a systemd user service and timer can run it. These
are examples; install them only when the gate should run unattended. Save
them under `~/.config/systemd/user/`, then run
`systemctl --user daemon-reload && systemctl --user enable --now openggf-pr-gate.timer`.

```ini
# openggf-pr-gate.service
[Unit]
Description=OpenGGF local PR gate poll

[Service]
Type=oneshot
WorkingDirectory=/absolute/path/to/OpenGGF
Environment=LUA_BIN=/usr/bin/lua5.4
Environment=PATH=%h/.local/bin:/usr/local/bin:/usr/bin:/bin
ExecStart=/usr/bin/python3 tools/testing/pr_gate.py --state-dir %h/.local/state/openggf-forgejo-pr-gate --token-file %h/.config/openggf/forgejo-pr-gate-token poll --worktree /absolute/path/to/OpenGGF/.worktrees/pr-gate
```

```ini
# openggf-pr-gate.timer
[Unit]
Description=Poll OpenGGF PRs for the local PR gate every 15 minutes

[Timer]
OnCalendar=*:0/15
Persistent=true

[Install]
WantedBy=timers.target
```

Systemd does not start a oneshot service again while it is still running, and
the gate's lock covers manual polls that overlap a timer firing.

## Local exact-candidate release pilot

For local release preparation, the existing AIZ1/HCZ1 obligation tool supports
`--run --expected-candidate <full-reviewed-SHA> --rom s3k=/absolute/original-ROM`.
This opt-in strict mode pins the committed pilot inventory, rejects mutable
candidate inputs, queues a clean rebuild with surfaceless EGL, checks before/after
source/fixture/ROM state and requires all 26 exact cases once with zero skips.
Temporary reports are inspected and removed, with no receipt/pass cache.
`--preflight` does not execute tests; routine development without the SHA option
retains mutable/custom-inventory behavior. See the
[release procedure and enforcement limits](../../docs/project/release-publishing.md#local-exact-candidate-rom-qualification).
No ROM upload or private-runner dependency is added to hosted publication.

Run the focused Python safety coverage after changes to this contract:

```bash
python3 -m unittest discover -s tools/testing -p 'test_check_route_obligations.py'
python3 -m unittest discover -s tools/testing -p 'test_*release*.py'
python3 -m unittest discover -s tools/testing -p 'test_classify_surefire_skips.py'
```

## Per-test memory diagnostics

Start with exact likely-expensive tests rather than a full-suite memory census:

```bash
python3 tools/testing/profile_test_memory.py --gc test --repeat 3 \
  TestGameplayCaptureSmoke TestAiz2ShipLoopRewindRoundTrip \
  com.openggf.tests.TestSonic3kLevelLoading TestRomReadAllBytes
```

Use fully qualified names for ambiguous classes; `Class#method` selects one method.
Wildcards are rejected. The tool builds this worktree's test classes through Maven,
then compiles a standalone JUnit Platform listener outside the ordinary test classpath.
It preserves the Mockito agent and uses one 3 GiB diagnostic JVM with serial Jupiter
execution, existing test extensions and verified root ROM paths. It resolves the launcher
version from the project's actual platform dependency; no project dependency is added.
The entire build/profile holds an exclusive shared-queue lease. Normal tests incur no
profiling overhead. This diagnostic does not reproduce Surefire's profile/tag selection
or certify the ordinary suite.

`target/test-memory-report.json` records each test's executing-thread allocated bytes,
elapsed time, heap deltas, GC counters and sampled JVM-wide heap/RSS/direct/mapped-buffer
peaks. Dynamic and parameterized cases keep their JUnit identities and display names;
skips, aborts and container failures remain explicit. RSS is available on Linux only.
Native LWJGL malloc is outside the direct-buffer metric, worker allocation is outside the
thread counter, and short peaks may fall between samples. Peaks include fixtures, caches
and profiler overhead; elapsed time includes optional boundary GC overhead.

Three passes reuse the same JVM. Each pass also measures heap after a requested GC once
launcher execution and class teardown have returned. Compare the later pass floors for
persistent retention; the first pass includes initialization and caches. `--gc test`
adds GC at test boundaries, `--gc class` adds it at class boundaries, and the default
`--gc none` leaves boundaries alone. A missing observed GC produces no post-GC test delta.
Test-boundary deltas can still include live fixtures and are **retention candidates, not
proof of leaks**. GC profiling changes timing; use a second run with fewer boundary GCs
when investigating throughput. Stable Java heap does not prove native memory is stable.

`--sample-ms` defaults to 100; `--max-minutes` defaults to 20 execution minutes, with a
10-minute no-output limit. Queue wait is excluded. Failed or interrupted reports are
marked incomplete unless the launcher finished, and command exit status is separate
from completeness. Inspect skipped/aborted cases before interpreting coverage. Raw
events, rolling logs, compiled helper and temporary test artifacts are deleted after
extracting the compact report, including handled interruption. `--output` can place the
compact report in an explicit task directory; record durable findings in the existing
engineering artifact and discard consumed target reports.

To investigate memory accumulation across the **actual ordinary Surefire suite**,
use the separate suite observer:

```bash
python3 tools/testing/profile_ordinary_memory.py --cold-compile --max-minutes 180
# Exact controls/reproductions, with and without requested boundary GC:
python3 tools/testing/profile_ordinary_memory.py --test TestCollisionLogic,TestBuildIdentity --max-minutes 10
python3 tools/testing/profile_ordinary_memory.py --gc none --test TestCollisionLogic,TestBuildIdentity --max-minutes 10
```

This invokes the worktree's real `mvn test` selection with one reused 3 GiB fork,
verified ROM paths and a temporary JUnit service-listener classpath. The broad run
does not supply `-Dtest`; it preserves ordinary tags/exclusions. It holds an exclusive
queue lease. Allow one to two hours on this host; `--max-minutes` defaults to 120
and caps at 180 execution minutes, excluding queue wait. Preparation, the Maven run
and its idle timeout share that budget. Class progress and minute heartbeats keep
long route tests visible. There is no instrumentation on the normal test classpath.

The default `--gc between-class` records requested-GC floors at class boundaries,
plus a final floor at normal JVM shutdown after all plan callbacks have returned.
**Within-plan floors can include JUnit-owned `PER_CLASS` fixtures after class
teardown.** `allPlansFinished` distinguishes the final floor; growth rankings are
retention candidates, not application-leak proof. A no-GC run has no retained-growth
ranking. The report preserves per-test
and class allocation/duration/peaks, explicit skips/aborts/failures, GC evidence,
metaspace/direct/mapped buffers, RSS/swap and bounded high-watermark histograms/native
memory summaries. It also samples the **Maven parent separately** without capping
its existing heap, including cold test compilation in that process.
`--cold-compile` removes only generated classes/compiler metadata under the held
worktree lease; it preserves prior reports and rejects linked output directories.
Without it, Maven may reuse already-compiled classes. Native Memory
Tracking is enabled only for the diagnostic; it does not account for all driver or
third-party native allocations. RSS can include shared pages and miss short peaks.
Histogram entries are a lead, not a reference-chain or leak proof. Compare a suspect
group in a bounded natural-GC reproduction before attributing an OOM.

`target/ordinary-memory-report.json` distinguishes Maven exit status from listener
completion and records the source commit/tool hashes. Missing or incomplete listener
coverage fails the diagnostic even if Maven exits successfully. Forced GC changes
timing and can mask allocation pressure; this run is not uninstrumented suite
certification. Inspect Surefire outcomes/skips as well as memory. Raw event files,
rotating GC/Maven logs, temporary helper classes and test artifacts are removed after
extracting the report, including handled interruption. Record durable conclusions
in the research artifact and remove consumed target reports.

## Bounded small-test qualification

For reviewed small classes, `profile_small_tests.py` runs an ordinary Surefire
invocation with explicit normal or lean heaps and Linux process-tree sampling:

```bash
python3 tools/testing/profile_small_tests.py --lane lean \
  --test com.openggf.tests.TestCollisionLogic,com.openggf.version.TestBuildIdentity \
  --cold-compile --max-minutes 10 --output target/small-lean.json
python3 tools/testing/profile_small_tests.py --lane normal \
  --test com.openggf.tests.TestCollisionLogic,com.openggf.version.TestBuildIdentity \
  --max-minutes 10 --output target/small-normal.json
```

For category-batch qualification, add `--prepare`. It holds the worktree lock,
runs normal-memory `test-compile` under a shared build-activity lease, releases
that activity before requesting test admission, then measures only `surefire:test`.
The preparation contract and source fingerprint are checked before reuse; no pass
cache or receipt is created. Preparation cost/build waiting are recorded separately;
its active time counts against the execution watchdog. Memory sampling and
`executionSeconds` cover the measured test invocation; preparation is unsampled.
This mode is separate from `--cold-compile`, which deliberately measures the
whole lifecycle with the selected Maven heap and can expose compiler memory limits.

It accepts at most 50 exact fully qualified class names, without methods,
wildcards, profiles or JVM overrides. The execution watchdog defaults to ten
minutes and caps at thirty; queue/tree waiting and build draining are recorded
separately. It takes own-worktree ownership, exclusive test admission, then
exclusive build activity, and passes these leases into Maven. `--cold-compile`
clears only generated class/compiler outputs under that ownership. Normal uses
the existing 3 GiB test heap and Maven launch defaults; lean bounds Maven and each
test heap to 1 GiB. `--workers 2` uses the existing `test-concurrent` profile with
isolated per-fork temporary/native paths and serial Jupiter inside each fork.
It requires sampled overlap of both test JVMs; two forks retain the normal
7 GiB / 8-core reservation, including for lean qualification. One lean fork uses
4 GiB / 4 cores. It does not change the registry or queue limits.

The compact report includes sampled simultaneous RSS plus swap, separate peaks,
per-process heap arguments, complete case identities/multiplicity, skips, and
pre-wait and before/after fingerprints of source/fixture/build inputs. Missing JVM evidence,
sampler errors, source drift (including during admission waiting), incomplete/unexpected
case inventories, timeout or
Maven failure fail the diagnostic. A complete diagnostic can still contain skips:
review their causes and exact outcomes before accepting a candidate. No JVM
listener, attach probe, forced GC or allocation accounting is installed.

A disappearing process is a normal sampling race. A missing `VmSwap` field is
accepted only for the same process start identity with Linux `PF_EXITING`, zero
virtual size/RSS, and a fresh status showing at most one remaining thread and no swap
field. This excludes a dying leader hiding live sibling threads. Such observations
are counted as `exitingSamplesSkipped`; other missing/unreadable fields fail
qualification. JVM environment overrides, including `_JAVA_OPTIONS`, are checked
before applying bounded heaps; custom `.mvn` configuration is checked in the
actual target worktree.

Sampling waits 100 ms between scans; scans are non-atomic, can miss short peaks,
and RSS can double-count shared pages. Reservations are admission estimates,
not enforced limits. Cold/warm runs are not matched timing pairs. The tool
excludes concurrent dashboard/prose edits from its source fingerprint, but tracks
Java, fixtures, added source roots and testing runtime helpers. Keep those inputs
stable during a run. Output must be new; raw logs/XML and temporary directories
are cleaned after extraction, including handled interruption. Consume and delete
the target report after recording durable conclusions in the research artifact.
This is bounded qualification evidence, not broad suite certification.

## Bounded category-result comparison

`compare_category_outcomes.py` compares the ordinary failures and skips in a
completed category runner's `results.json` with an explicitly supplied light
baseline. The baseline names its tested `source` (or `tested_sha`) and `run`,
and supplies `failures` entries with `identity`, `kind`, `type`, `message` plus
`skips` entries with `identity`, `message`. Failure identity is `class#test`;
messages contain the complete assertion or causal line, not a capped excerpt.

```bash
python3 tools/testing/compare_category_outcomes.py \
  --baseline /absolute/task/baseline-summary.json \
  --results target/category-tests/<run-id>/results.json \
  --output /absolute/task/comparison.json
python3 -m unittest discover -s tools/testing -p 'test_compare_category_outcomes.py'
```

The tool requires both ordinary and guard lanes, reconciles negative-case
inventories with their counters, and rejects incomplete exits, omitted or
duplicate identities, and unavailable full assertions. It recovers a capped
2 KiB assertion only from matching complete runner detail. A Surefire JUnit abort message
may contain a stack: the tool compares its complete first causal line only when every
remaining line is a stack frame. Chained causes, arbitrary multiline tails and capped
messages remain invalid evidence. The runner checks the entire uncapped XML abort
stack before projecting its complete causal line, recording the projection kind,
original character count and validated frame count. This keeps long framework stacks
from exhausting the 4 KiB message bound. Unrecognized tails and causal lines that
reach that bound remain capped excerpts; the comparator still rejects them.
Changed or absent failures, changed skip causes,
and any guard failure/skip require review. Exit
0 means unchanged negative cases; 1 means differences; 2 means invalid evidence.
A failed comparison writes an invalid verdict rather than leaving a prior
successful output at the requested path.

`--normalize-known-ssz-blobs` is an explicit, narrow exception for independently
verified Java object hashes in the named SSZ Tails cold-route testcase. It also
recognizes that owner's `@HASH` light-summary projection; other test identities,
numbers and values remain literal. Record why this normalization is valid.

This is negative-case post-processing, not a complete outcome inventory or suite
certification. Independently verify selection, source fingerprint, terminal run
status, and baseline reuse authority. It neither runs tests nor changes runner
selection or diagnostic cleanup. Inspect the comparison, then acknowledge the
category run if its failed/incomplete diagnostics were retained. Passing runs clean themselves.
The complete inventory tools below cover all outcomes.

## Complete Surefire outcome inventories

The PowerShell utilities in this directory export, validate, partition, and
compare complete Surefire outcome inventories:

- `Export-SurefireOutcomeInventory.ps1` converts one or more report roots into
  an ordinal-sorted TSV.
- `Compare-SurefireOutcomeInventory.ps1` compares candidate outcomes with one
  or more parent inventories.
- `New-SurefirePartitionMap.ps1` creates deterministic class partitions for a
  suite that cannot complete as one monolithic run.
- `Test-SurefireOutcomeInventory.ps1` exercises the inventory contract.

An inventory source file contains one fully qualified selected top-level class
per line. A testcase belongs to that root when its XML `classname` is exactly
the root or begins with the exact `root + '$'` boundary. Duplicate testcase
identities are fatal unless a reviewed cardinality file declares the exact
identity, count, and reason.

An authenticated explicit-source export is atomic. Retain all of these
artifacts from the run being exported:

- the ordinal-sorted top-level source-class inventory;
- its exact ordinal-bijective slash-path selector file, supplied to Maven by
  one canonical absolute `surefire.includesFile` argument;
- the exact Maven argument vector, one argument per line;
- the effective POM generated with the same profiles and property overrides;
  and
- the exact `OPENGGF_RUNTIME_INPUTS` value used for the run. It contains the
  canonical selector, Maven-argument inventory, and effective-POM paths exactly
  once for a direct capacity override, plus the reviewed repeated-identity
  cardinality file exactly once when that file is used.

Direct Maven may use an explicit `surefire.argLine` only as a capacity
override. A certifying invocation must contain exactly one explicit value for
each of `surefire.includesFile`, `surefire.argLine`, `surefire.forkCount`,
`surefire.reuseForks`, and `surefire.runOrder`; fork count and reuse must be `1`
and `true`, while run order must be `alphabetical`. The resolved arg line
must preserve exact CDS and Mockito-agent semantics, may retain macOS
`-XstartOnFirstThread`, and must end in the proven-sufficient `-Xmx3g` heap.
The raw Maven vector may instead carry exactly
`${test.cds.argLine} ${mockito.agent.argLine} -Xmx3g`, with the leading
`-XstartOnFirstThread` only when the effective project profile has that same
prefix. The effective execution must expand this canonical template before the
exporter authenticates its final tokens.
Maven may leave the exact `${settings.localRepository}` prefix unresolved in
the effective Mockito property, project argLine, or execution argLine. In that
case, pass the canonical physical repository directory separately as
`-MavenLocalRepositoryPath`. The exporter accepts that evidence only for the
exact `org/mockito/mockito-core/<version>/mockito-core-<version>.jar` suffix,
requires that exact jar to exist below the non-reparse repository path, and
substitutes only within each field's single expected Mockito `-javaagent:`
token before authenticating the resolved JVM arguments. The placeholder is
rejected in every other project or execution token, including temp and LWJGL
paths, and multiple occurrences in either field are rejected. The resolved
project and execution agents must match the same effective Mockito artifact
path and version. Omit this parameter when all effective Mockito paths are
already absolute. This is Maven-environment resolution evidence, not runtime
input selection, so its canonical path must occur zero times in
`OPENGGF_RUNTIME_INPUTS`, including normalized-equivalent forms.
The selected Surefire execution must prove the same resolved JVM arguments and
then exactly the target-local `java.io.tmpdir` and fork-local LWJGL extraction
properties. Any other raw `${...}` placeholder, every raw Surefire `@{...}`
placeholder, including the empty `${}` and `@{}` forms, or an unresolved
placeholder in the final authenticated tokens or paths fails closed, as do
duplicate or mismatched evidence, external temp paths, and shared LWJGL paths.
The 3-GiB value is proven sufficient by the recorded capacity run; it is not a
claim that 3 GiB is the minimum usable heap.
Unlike historical managed-session evidence, direct mode neither supplies nor
accepts invented adapter-owned `user.home`, LWJGL, session-root, or run-id
suffixes.

For example, this records a truthful one-fork/3-GiB direct invocation. The
class and selector inventories must already contain the complete selected
suite described above:

```powershell
$worktree = (Resolve-Path .).Path
$evidence = Join-Path $worktree 'target/surefire-inventory-evidence'
$classes = Join-Path $evidence 'ordinary-classes.txt'
$selector = (Resolve-Path (Join-Path $evidence 'ordinary.includes')).Path
$effectivePom = Join-Path $evidence 'ordinary-effective-pom.xml'
$argumentInventory = Join-Path $evidence 'ordinary-maven-arguments.txt'
$effectiveProjectArgLine = (& mvn -Dmse=off help:evaluate `
    -Dexpression=surefire.argLine -q -DforceStdout).Trim()
$mavenLocalRepository = (& mvn -Dmse=off help:evaluate `
    -Dexpression=settings.localRepository -q -DforceStdout).Trim()
$mavenLocalRepository = (Resolve-Path -LiteralPath $mavenLocalRepository).Path
$macLauncher = if ($effectiveProjectArgLine.StartsWith(
        '-XstartOnFirstThread ', [StringComparison]::Ordinal)) {
    '-XstartOnFirstThread '
} else {
    ''
}
$capacityArgLine = $macLauncher +
    '${test.cds.argLine} ${mockito.agent.argLine} -Xmx3g'
$capacityProperties = @(
    '-Dmse=off'
    "-Dsurefire.argLine=$capacityArgLine"
    '-Dsurefire.forkCount=1'
    '-Dsurefire.reuseForks=true'
    '-Dsurefire.runOrder=alphabetical'
    "-Dsurefire.includesFile=$selector"
)
$mavenArguments = @($capacityProperties) + 'test'

New-Item -ItemType Directory -Force -Path $evidence | Out-Null
& mvn @capacityProperties help:effective-pom "-Doutput=$effectivePom"
[IO.File]::WriteAllLines($argumentInventory, $mavenArguments,
    [Text.UTF8Encoding]::new($false))
$argumentInventory = (Resolve-Path $argumentInventory).Path
$env:OPENGGF_RUNTIME_INPUTS = @(
    $selector, $argumentInventory, $effectivePom
) -join `
    [IO.Path]::PathSeparator
& mvn @mavenArguments

& ./tools/testing/Export-SurefireOutcomeInventory.ps1 `
    -SourceClassInventory $classes `
    -SelectorPatternInventory $selector `
    -MavenArgumentInventory $argumentInventory `
    -RuntimeInputs $env:OPENGGF_RUNTIME_INPUTS `
    -EffectivePomPath $effectivePom `
    -MavenLocalRepositoryPath $mavenLocalRepository `
    -ReportRoot (Join-Path $worktree 'target/surefire-reports') `
    -DirectMaven `
    -CanonicalWorktree $worktree `
    -OutputPath (Join-Path $evidence 'ordinary-outcomes.tsv')
```

Run the exporter from PowerShell so multiple report roots remain an array:

```powershell
& ./tools/testing/Export-SurefireOutcomeInventory.ps1 `
    -SourceClassInventory ./evidence/candidate-classes.txt `
    -ReportRoot @(
        ./target/surefire-reports
    ) `
    -DirectMaven `
    -CanonicalWorktree (Resolve-Path .).Path `
    -OutputPath ./evidence/candidate-outcomes.tsv
```

`-DirectMaven` makes expected-red reports usable without inventing coordinator
session values. It requires the explicit canonical worktree and accepts report
roots only at or below that worktree's `target/surefire-reports`; volatile
worktree paths are normalized to `<WORKTREE>`. Direct mode rejects symbolic
links and reparse points in the worktree/report ancestry and anywhere below a
report root before reading XML, so lexical containment cannot hide an external
report tree. Historical managed-session
evidence remains supported without `-DirectMaven`, where any red outcome still
requires the complete `CanonicalWorktree`, `SessionRoot`, and `RunId` provenance
set.

The export schema is:

```text
identity class method outcome red_kind exception_type normalized_message red_body_bytes red_body_sha256 report
```

Outcomes are `PASS`, `FAILURE`, `ERROR`, or `SKIPPED`. Red bodies have LF line
endings before their complete UTF-8 byte length and streaming SHA-256 are
recorded. Textual TSV values use the reversible escape layer implemented by
the exporter and validator.

Compare candidate and parent inventories with:

```powershell
& ./tools/testing/Compare-SurefireOutcomeInventory.ps1 `
    -ParentInventoryPath ./evidence/parent-outcomes.tsv `
    -CandidateInventoryPath ./evidence/candidate-outcomes.tsv `
    -OutputPath ./evidence/parent-candidate-comparison.tsv
```

If a monolithic suite cannot produce a complete inventory, create a stable
union map and run every non-empty per-tree selector:

```powershell
& ./tools/testing/New-SurefirePartitionMap.ps1 `
    -NextClassInventory ./evidence/next-classes.txt `
    -DevelopClassInventory ./evidence/develop-classes.txt `
    -CandidateClassInventory ./evidence/candidate-classes.txt `
    -SlotSize 75 `
    -OutputPath ./evidence/surefire-partitions.tsv
```

A partial monolithic run is not a suite result. Retain it as failed-run
evidence; only a complete monolithic inventory or complete deterministic
partition aggregate may be reported.

Run the literal fixture suite with:

```powershell
pwsh -NoProfile -File tools/testing/Test-SurefireOutcomeInventory.ps1
```

## Trace fixture validation

The remaining trace validation scripts in this directory validate committed
metadata, run manifests, timing sidecars, and fixture compression. They are
independent of the Maven launcher and continue to operate on caller-supplied
paths.

## Rendered frame region comparisons

[`compare_frame_regions.py`](compare_frame_regions.py) compares stock, a trusted
clean baseline and a candidate capture. It rejects any candidate change outside
independently declared allowed rectangles, including new creator-coloured pixels
that a stock-palette scan misses. It also reports new non-stock pixels separately.
All selected frames and region entries are required; missing inputs fail rather
than reducing coverage. JSON output records per-frame counts/bounds and a digest
of all compared pixels. Pillow is required.

```bash
python3 tools/testing/compare_frame_regions.py \
  --stock /capture/stock/frames --baseline /capture/before/frames \
  --candidate /capture/current/frames --regions /capture/allowed-regions.json \
  --first 3900 --last 4437 --output /capture/region-result.json
python3 -m unittest discover -s tools/testing -p test_compare_frame_regions.py
```

The region file maps frame numbers to lists of `[left, top, right, bottom]`
rectangles (exclusive right/bottom), such as `{"3900": [[150, 100, 190, 140]]}`.
Derive regions from authored geometry and a read-only production-state ledger,
never from a corrupted candidate's pixel bounds. Keep a known corrupt capture as
a negative control and inspect transition frames visually. This is comparison
only; region data must never enter gameplay. Record capture source/artifact hashes
and distinguish rejected intermediate captures from final review evidence.
