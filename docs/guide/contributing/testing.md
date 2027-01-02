# Testing

This page covers the engine's test infrastructure and how to write tests for new features.

All new or updated tests must use JUnit 5 / Jupiter. Do not add JUnit 4 tests, rules, runners, or `org.junit.*` imports.

Pick the check from what you changed:

| Change | Run |
|---|---|
| One class or a bounded fix | The focused test: `python3 tools/testing/maven_queue.py -Dmse=off -Dtest=<TestClass> test` |
| Shared code, or impact you are unsure of | Main suite + guards + i18n checks: `python3 tools/testing/maven_queue.py --suite all --forks 2` |
| Structural rules (guards) | `python3 tools/testing/maven_queue.py --suite guards` |
| UI localization & translation gaps | `python3 tools/testing/maven_queue.py --suite i18n` |
| Canonical trace accuracy | `python3 tools/testing/maven_queue.py --suite trace` |
| Full trace fleet torture (442 fixtures / 3.31M frames) | `python3 tools/testing/maven_queue.py --suite trace-torture --forks 2` |
| A public release | `-Pfull-suite`, through the [release workflow](#release-builds-in-github) only |

## Running Tests

```bash
# Main regression suite (2 forks, Linux surfaceless EGL, auto-discovered ROMs):
python3 tools/testing/maven_queue.py --suite main --forks 2
# Main suite + structural guards + i18n checks (compile once; add --no-roms to mirror CI):
python3 tools/testing/maven_queue.py --suite all --forks 2
# Focused regression:
python3 tools/testing/maven_queue.py -Dmse=off -Dtest=TestCollisionLogic test
# Single method:
python3 tools/testing/maven_queue.py -Dmse=off '-Dtest=TestCollisionLogic#decodesRetailEhzAndHtzPrimaryCollisionIndices' test
# Structural guards:
python3 tools/testing/maven_queue.py --suite guards
# Public release preparation ONLY:
python3 tools/testing/maven_queue.py -Dmse=off -Pfull-suite test -B
```

`tools/testing/maven_queue.py` schedules Linux builds and tests through
`agent-run`, guards the current worktree's `target/` directory with an
`fcntl.flock`, strips display variables for Mesa `surfaceless-egl`, and
discovers verified ROMs/CHD automatically. Package without tests via
`python3 tools/testing/maven_queue.py -Dmse=off package -Dmaven.test.skip=true`.

See [testing utilities](../../../tools/testing/README.md#build-only-maven-execution-and-queued-tests).

Tests use one reused 3 GiB JVM by default, or two forks with `--forks 2`
(`-Ptest-concurrent`); Jupiter execution remains serial inside each fork.
Guards run in their own JVM under `-Pguards`.

### Short survival witnesses and manual soaks

Sonic Survivors' 20,000-frame endless-run soak belongs to `exhaustive-audit`.
Routine smoke retains the independent deadline/pause/rewind, reward lifetime and
emerald controls, plus a short live boundary witness after ordinary run entry.
That witness creates a real formation, seeds the crowded near-deadline/expiry
state, then checks ordinary-wave admission beyond 100 enemies, fresh formation
admission and actual removal of expired rewards. Its three post-entry production
frames do not certify five minutes of accumulated history. The long soak remains
available for an explicitly requested investigation.

### TraceChaser immutable consumer copies

Ordinary `TestTraceChaserV5ConsumerContract` runs the frozen v5 pack through Java
consumers and checks its declared provenance without an initialized submodule.
Its temporary local Git fixtures also distinguish immutable-origin preservation
from a later producer HEAD, and reject byte tampering and missing/extra files.

The opt-in method first requires the initialized checkout to match OpenGGF's
exact gitlink. It then compares all three declared copies, including complete v5
file membership and exact bytes, with Git objects at `provenance.json`'s
`origin_commit`. That origin must already be available locally; the test fails
clearly if it is absent and never fetches or substitutes HEAD. A passing
historical-copy check does not establish current producer compatibility.

```bash
python3 tools/testing/maven_queue.py -Dmse=off \
  '-Dtest=com.openggf.trace.TestTraceChaserV5ConsumerContract' test -B
python3 tools/testing/maven_queue.py -Dmse=off -Ptracechaser-integration \
  '-Dtest=com.openggf.trace.TestTraceChaserV5ConsumerContract#initializedCheckoutPreservesConsumerCopiesFromDeclaredImmutableOrigin' test -B
```

### TAS trick verdicts

Published Sonic TAS tricks are indexed in the
[representative verdict record](../../architecture/validation/2026-10-26-tas-trick-verdicts.md).
Each completed assessment records an independent native expectation, an executed
production scenario, a relevant control and a supported or unsupported verdict.
The record explicitly identifies any remaining named mechanism under investigation.
A passing current-limitation regression confirms an engine mismatch; it is not
proof that the trick works. Broad families retain their original IDs and can contain
different named tricks with different outcomes. Publication-route and whole-movie
synchronization remain separate from representative mechanism support. The
[first regression pass](../../architecture/validation/2026-10-26-tas-trick-regressions.md)
preserves the earlier component-evidence assessment.

## CI in GitHub

| Event | What runs |
|---|---|
| Push to `develop` or `next` | Basic CI in the Integration smoke workflow (`integration-smoke.yml`): the `smoke` profile, once the branch has had no push for 30 minutes. Branch policy runs at once in its own workflow and checks every commit since its last successful run. |
| Non-draft pull request, any base | Routine CI: branch policy, the bounded smoke suite and `-Pguards`. Draft PRs run nothing until marked ready; a newer push cancels the older run. |
| Push to `master` | The Release workflow below: full validation, native packaging, publication. |
| Push to a feature or bugfix branch | Nothing. Open a pull request, or run CI by hand. |
| Manual dispatch | The CI workflow (`ci.yml`) runs smoke and guards on the chosen ref. The ROM-fixture develop trace replay is its own manual workflow, Develop trace replay (`trace-replay.yml`), on the self-hosted runner. |

<details>
<summary>How the 30-minute quiet period works</summary>

The 30-minute quiet period is the `ci-quiet-period` environment's wait timer
(repository Settings -> Environments). The smoke job waits there without using a
runner, and a newer push to the same branch cancels the wait and starts another,
so a burst of pushes produces one smoke run for its last commit. Edit the timer
there to change the delay. Deleting the environment removes the delay: GitHub
recreates it on the next run without a timer.

</details>

Guards are not part of push CI, so run `-Pguards` locally before pushing
straight to `develop` or `next`. Pull requests do not build native packages;
packaging failures first show on the master push that would publish.

## Release builds in GitHub

The Release workflow builds Windows, macOS, Linux, and the universal JAR on
GitHub-hosted runners. Its blocking `test` job explicitly runs `-Pfull-suite` and
structural guards on Ubuntu, installing Lua 5.4 first. Private ROMs are absent
on these runners, so ROM-dependent skips remain visible in the uploaded test
evidence; a successful cloud build does not establish ROM replay parity.

A push to `master` validates, builds and publishes a release with a new
version tag; see [publishing an OpenGGF release](../../project/release-publishing.md).
Manual Release dispatch is for release preparation; it runs full-suite and builds
without publishing. Routine manual CI uses smoke.

ROM-backed release evidence is collected locally with the existing release
comparison and skip-classification tools. The optional `validate_roms` manual
input also enables the unchanged strict checks on a separately configured
`release-fixtures` runner. It defaults to false and is not a dependency of the
cloud builds. The no-regression policy in
[release 6 trace scope](../../status/trace-scope-release-6.md) still applies to
ROM-backed sign-off.

<details>
<summary>History boundary and content audit for release checks</summary>

Release checks use the fixed reviewed `develop` snapshot
`45cecf566825aa50612f5e687b2682fc9681aed1` as the 0.6 history boundary, as
approved by the maintainer on September 11, 2026. They audit every entry of
the final Git tree once for forbidden assets, oversized or uncompressed
payloads, scratch artifacts, and unsafe symlinks. Python 3 runs this audit.
All newer incoming commits retain their normal content checks, including
new local paths and violations introduced and subsequently removed. New
release commits also retain their documentation-trailer checks. The original
resource cutover remains the fallback for histories before this snapshot.

The baseline is an immutable commit, not a moving branch name. Existing
trailer debt is preserved without rewriting published history. Future
baseline changes require explicit review; an audit failure is never ignored.

</details>

## Reproducing a slow frame

Use the [level suite](../../../tools/performance/level_suite.py) to find frames
worth investigating. It runs each case in a fresh JVM, renders offscreen and
records the game state after each measured step. The second pass reverses the
order. The default workload includes audio synthesis and rewind recording.
It has no speaker, display queue or touch input.

The [December 2026 measurements](../../architecture/validation/performance/2026-12-30-level-frame-suite.md)
show how to check a repeated restart, a first draw, a large upload and
uneven presentation on a phone. They include additional special stages
and identify the revision used for each comparison.

### Run a small sample

From the worktree root, use Java 25 and the [queued build](../../../tools/testing/README.md).
Keep both the benchmark and its output off the shared desktop. The Linux
measurement wrapper waits for an exclusive slot and checks for competing
builds. Run it directly. It handles its own queue reservation.

```bash
work=$(mktemp -d "${BENCH_ROOT:?choose a disk-backed scratch directory}/level-suite-XXXXXXXX")
export TMPDIR="$work"
python3 tools/testing/maven_queue.py -Dmse=off "-Djava.io.tmpdir=$work" \
    compile dependency:build-classpath -Dmdep.outputFile=target/cp.txt
python3 tools/performance/level_suite.py list --only '^s2-ehz1'
python3 tools/performance/run_isolated.py --audit-report "$work/timing.json" \
    --estimate-seconds 40 --cores 4 --mem 1600M --vram 128M -- \
    python3 tools/performance/level_suite.py run --only '^s2-ehz1' --out "$work/ehz"
python3 tools/performance/level_report.py report "$work/ehz" --out "$work/report"
```

Open `report/index.html` in a browser. Pick a level, select a metric and
point to a bar for the original zero-based frame number. Each bar shows the
highest observed value in that block. The two runs use the same scale.
`events.csv` keeps the individual events and `repeated.csv` groups nearby
events that recur. Each group's frame, location, run and timings describe
its first hit. Look up that frame in the original CSV for the full breakdown.
`report.json` includes percentiles and coverage by run.
Use a fresh directory for each command that takes `--out`.

### Choose a workload

- `--group openings` covers the cartridge acts, all stage codes from the
  [Sonic CD catalogue](../../../src/main/resources/soniccd/stage-catalogue.tsv),
  plus first special stages and the three S3K bonus types. Ordinary openings
  hold Right for 3,600 steps with a solo player. `--frames` changes this length.
  The stage tests start with one second of neutral input and exercise the
  game's own entry code. A missing target mode fails the run.
- For a wall or a ledge, try `--group openings --jump --only '^s1-ghz2-jump$'`.
  This adds the repeating jump from the Android gameplay profile. It doesn't
  use player position. The case has a separate name and state control.
- `--group routes` uses the standalone cartridge trace reader and selected
  engine routes with their own launch settings. A trace consumes setup and
  non-gameplay rows without counting them as rendered updates. The CSV records
  the source row in `trace_index`. A movie drives the normal game loop.
  `--limit` caps measured route frames for a smoke test. Multi-segment runs
  and special-stage traces require their own readers.
- Without a filter, the suite runs openings and routes twice. List the selection
  first. The full matrix needs the verified local cartridge images and Sonic CD
  media, including lock-on support. See [media setup](../../../tools/testing/README.md).
  A missing input is a failed case. Keep logs and CSVs on a disk with a few
  GiB free. On shared hosts use `--only` to split the work into short batches.
  Use background priority for deferrable sweeps on an otherwise idle host.
  One report can take multiple directories
  with the same settings and disjoint case IDs.
- `--paced` waits after each step to target 60 Hz. This lets background work
  run at a different cadence. `--no-audio` and `--no-rewind` isolate costs.
  Each JVM has its own `--timeout` in seconds. Use `--repeat 1` to check a
  launch. Only a repeated workload can confirm an event.

### Split a long run

Use `--shard 1/4` through `--shard 4/4` with otherwise identical arguments
to run four shorter batches. Filtering comes first. The first batch takes
every fourth case, starting with the first. Each case keeps all its
repeats. The number of batches cannot exceed the case count. Preview
any batch by using the same filters and shard number with `list`.

For practice, split four openings into two batches using the build and
scratch directory from the small sample above.

```bash
for i in 1 2; do
    python3 tools/performance/run_isolated.py --audit-report "$work/split-$i.json" \
        --estimate-seconds 24 --cores 4 --mem 1200M --vram 128M -- \
        python3 tools/performance/level_suite.py run --group openings \
        --only '^s2-(ehz|htz)' --shard "$i/2" --out "$work/part-$i" || break
done
python3 tools/performance/level_report.py report "$work/part-1" "$work/part-2" --out "$work/combined"
```

If a build interrupts a measurement, repeat just that batch in a fresh
directory. Pass all successful directories to one report command. It
reassembles the selection and checks its case settings. A missing or
changed part fails the check. Use `--only` on its own for a smaller
standalone report.

### Interpret the results

Frame work runs from the beginning of the step through rendering and enabled
audio and rewind work. `next_start_ms` measures the start-to-start interval.
`between_ms` includes waiting, logging and any intervening unmeasured work.
An interval belongs to the earlier row, even at the warm-up boundary. The
final row has no following interval. Only paced runs count intervals more
than 3 ms either side of the 60 Hz target as uneven. On an unpaced run the
report flags 2 ms or more between steps. Neither count measures display lag.

A slow update and the gap after it can have different causes. In
`events.csv`, `scene` describes the update and `gap_scene` describes its
following interval. A gap leading into a scene change counts as a change.
When the next measured trace step skips source rows, the report shows
`trace-gap` instead and gives the count in `unlogged_to_next`. The driver
can also retry setup without consuming a row. Zero omitted rows therefore
cannot rule out setup. In `repeated.csv`, only `between` and `cadence`
use the interval's scene. Other signals describe the step itself.

The report keeps the first 600 rows separate. Change this with `--warmup`.
These are cold gameplay samples. Boot happens earlier. The table uses the
worst run after warm-up. A miss means work above 1/60 second. The JSON also
counts frames above 1/120 second and the longest run of 60 Hz misses. The
percentiles use nearest rank.

- `thread_ns` and `step_cpu_ns` measure CPU time on the thread driving the game.
  A large wall time with little CPU time is a reason to check scheduling or
  blocking. Other threads and GPU execution have separate clocks.
- `paint_ns` includes work inside the renderer. `finish_ns` measures the
  existing `glFinish` calls. `upload_ns` times the calls that supply data to GL.
  Those times can overlap the profiler sections. Don't add them together.
  The largest named section can cover only a fraction of the frame.
- Client bytes count texture payloads and buffer writes once. Texture sizes
  use the submitted rectangle and pixel format. `unpack_bytes` measures texture
  transfers from a pixel buffer, whose original write is already counted.
  Empty storage allocations don't count. The counters measure requested
  data and time in GL calls. Measuring physical bus traffic or GPU execution
  requires device-specific tools. Sort by KiB/frame to find sustained traffic.
  One large transfer can mask improvements elsewhere in the same level.
  Each window includes total client bytes, unpack bytes, uploads and draws.
  Compare totals over equal lengths and check whether sending fewer bytes
  cost more calls. Older reports can still compare distributions. The
  comparison omits any total missing from either build.
- A jump requires at least twice the preceding frame's value and an increase
  of at least 2 ms of CPU or finish time, 1 ms of upload time, or 128 KiB
  of client, texture, buffer or unpack payload. GC observations and allocations
  of at least 40 MiB are also flagged. Allocation covers the game thread.
- A repeat needs the same signal within two frames in distinct runs with matching
  observed states, recording, input order and renderer. Each run counts once
  per cluster. The low and high columns bound the per-run peaks. The report
  separates scene changes, level clock resets and everything after a return to
  the title screen from in-play misses. A stopped player or a trace more than
  16 pixels away on either axis for 60 consecutive steps warrants investigation.
  Identical repeats can take the same wrong route. The report shows exact
  position matches separately from the 16-pixel tolerance. Trace events
  include `trace_dx` and `trace_dy` in pixels (player minus recording).
  `trace_position` is `exact`, `near` (up to 16 pixels on each axis),
  `off` or `absent`. A repeated group uses the first event's position.
  A nearby position does not establish agreement on other state.
  Check the count of
  distinct 16-pixel cells visited and the longest stationary stretch during
  level play before treating an opening as coverage of the whole act.
  Jumping in place can visit new cells. Check horizontal coverage by zone
  and act too. The report uses the engine's IDs and counts each 16-pixel
  column once per act, including warm-up. Entry, mode changes, absent
  players and any demo after returning to the title contribute nothing.

### Follow a lead

Rerun just the suspect case with `--jfr --repeat 1`. Use
`python3 tools/performance/level_sweep.py attribute --csv CASE.csv --jfr CASE.jfr`
to match sample stacks to slow frames. For specific calls, add e.g.
`--method-trace 'com.openggf.level.LevelTilemapManager::invalidateAllTilemaps'`
to the recording command. Add `--class-loads` to a suite recording when
the first use of an object is slow. The output lists the six longest
class loads on the selected thread and the calls that requested them.
Loading a class can load others. Their durations overlap.

To examine individual uploads, select one case with `--only` and add
`--gpu-frame 6048` to the run for `^s2-htz$`, for example. Use the measured
frame number from the first sweep. This separate diagnostic requires 64-bit
desktop [GL timestamps](https://registry.khronos.org/OpenGL/extensions/ARB/ARB_timer_query.txt).
It brackets up to 512 upload calls on that one update, reads the queries
after the run and writes a matching `.uploads.csv` per pass. An unsupported
timer, overflow or missing target fails the run. The HTML report shows
the transfer order, byte counts, texture dimensions, host call times and
GL clock intervals. A buffer write and a texture read from that buffer are
different calls. The latter reuses the bytes.

GL timestamps mark completion of earlier commands. Time between two
markers may include waiting or other dependencies. Inserting markers can
also change how work gets batched. Recheck the same frame without them
before drawing conclusions about a hitch. Don't divide the byte count by
the interval to estimate bus bandwidth.

To check scheduling and page faults on Linux, add `--task-frame 16520`
to a single-case run such as `--only '^s3k-mgz$' --limit 16600 --paced`.
The Python parent samples the child JVM using
[task scheduling counters](https://docs.kernel.org/scheduler/sched-stats.html)
and [page fault counts](https://man7.org/linux/man-pages/man5/proc_pid_stat.5.html).
The default matches `java`, `main` and names starting with `java:`.
Use `--task-name` with a full regular expression for other Linux thread
names. The reader discovers threads every 50 ms. It can miss short-lived
workers and threads renamed after discovery.

Sampling starts at launch for unpaced runs. For paced runs it starts
roughly a second before the earliest expected start of the selected
update. Use `--task-delay N` to start N whole seconds after launch.
Recording stops after 30 seconds or a million thread samples, whichever
comes first. If a late update falls outside the window, move it with
`--task-delay`. Use the smallest thread selection that answers the question.

The report gives the first and last read offsets, largest interval
between reads, and observed changes in CPU time, runnable wait, time slices
and faults per thread. The matching `.tasks.json` keeps the readings.
Only complete reads inside measured work count, with a 100 µs margin at
each end for clock alignment. Each reported thread needs two reads.
A frame without any such pairs fails the run. Small updates can be too
short. Check the sample span before interpreting a zero. The kernel can
update counters late and several threads may run at once. A fault count
doesn't identify the pages or time spent waiting for them. Repeat without
sampling to see if the same update still runs long.

Java 25 reads the Flight Recorder event timestamps directly. Calls and samples belong
to the measured frame containing their start. Traced calls outside frame
work have frame number `-1`. The report also intersects top-level GC pauses
with each slow frame, including pauses on VM threads. A whole collection
can span more time than the pause. Sampling can miss short calls and
tracing can change the cost. Check the times again without recording.
To compare two builds, run the same workload in each worktree.

```bash
python3 tools/performance/level_report.py compare before/report.json after/report.json > changes.csv
```

The comparison lists the observed ranges. A shift outside the earlier range
is a lead to reproduce. The command returns a nonzero status for an invalid
comparison, including a missing case or different controls. A report also
returns nonzero if a batch was incomplete or its repeats differed. It keeps
the usable individual samples.

### Comparing level transitions

Take two [isolated measurements](#run-a-small-sample) with the same cases and
settings. Give each build a fresh output directory. Keep JFR, class loading
logs, task samples, GPU queries and pixel readback in separate diagnostic runs.
For example,
use `--group openings --only '^(s1-syz1|scd-r31a)-open$' --frames 2250 --repeat 2`
on each build. Then compare the raw captures offline.

```bash
python3 tools/performance/level_transitions.py --before "$work/old" \
    --after "$work/new" --out "$work/changes"
```

Each side can take several directories with disjoint cases. The comparator
checks the frame logs, inputs, renderer, module, 14 state fields, player
presence and trace indices across all repeats. A mismatch stops the comparison.
It cannot verify identical pixels, machine load or which change caused a stall.
Keep the isolation reports with the original captures.

The standard suite visits the first Special Stage. To compare other boards,
use the [expanded capture tools](https://github.com/OpenGGF/OpenGGF/pull/1780)
on **both** builds. For example, select `--only '^s1-special3-open$'`.
That runner asks for layout 3 and records the board the stage provider
actually opened. The comparator rejects a forced start if the recorded
`special_layout` is missing or differs from the request.

- `runs.csv` counts frames with changed draw and transfer counters across the
  whole run, including runs with no transition. It records revisions, dirty
  flags and log checksums. Save the diff when testing a dirty checkout.
- `changes.csv` pairs every change of mode, zone or act and every level tick
  reset in level play through the first return to the title screen. Frame
  indices start at zero. The first frame and later title demos are excluded.
  Select the same kinds of change before comparing times. A restart may reset
  the tick without changing mode. A title card can end on a separate frame.
- Compare `work_ns` with `window_work_ns`, `window_misses` (over 1/60 s) and
  `other_peak_ns` (largest neighbouring frame). Each window includes up to 12
  frames either side. Set `--radius` to change that span. Windows can overlap,
  so adding their totals would double-count some frames. `next_start_ns` is
  the interval to the next update, blank on the last frame. Only paced
  captures spend the intervening time waiting for the next deadline.

### Cross-check the other clocks

The [ART workload](../../../android/art-feasibility/src/com/openggf/tools/ArtFeasibilityProbe.java)
and the JVM and native feasibility probes export 14 fields per update. Use
`--no-audio` for the matching 3,600-step opening, with the same rewind setting.
The state command reports the first mismatch using the reference's one-based
row number. The timing reader takes the existing one-based `frame,ns,workNs`
capture format and reports the work and the interval to the next start.

```bash
python3 tools/performance/level_suite.py state s2-ehz1-open-r1.csv s2-off-true.csv
python3 tools/performance/level_report.py timing benchmark-timing.csv
python3 tools/performance/level_report.py surface surface.jsonl --serial DEVICE --seconds 30
python3 tools/performance/level_report.py surface surface.jsonl --window-ns FIRST LAST
```

For Android, start the game and keep it visible. Pass the ADB serial for
`DEVICE` and override `--package` for builds other than `com.openggf.android.dev`.
The recorder samples one SurfaceView approximately every 600 ms, so the
duration can run a little long. It writes one JSON array of raw
`dumpsys SurfaceFlinger --latency` lines per dump to a new file. Supply the
two returned `window_ns` values as `FIRST LAST` to reproduce the capture.
Those inclusive device timestamps exclude earlier pictures in the first dump.
With no window the reader uses the entire recorded history.

The [display reader](../../../tools/android/surface_timing.py) requires
identical overlapping timestamps for at least one complete interval. It
identifies where a gap first exceeded 25 ms. By default it rejects a change
of refresh period. With `--allow-refresh-changes` it keeps the overlap check
and counts changes in dump headers across the whole history. Those headers
cannot date a switch to a particular frame.
The timing and display readers both count intervals more than 3 ms either
side of 16.667 ms. Alternating short and long intervals can average 60 pictures
per second. For display histories and paced runs, `cadence_sequences` counts
groups of consecutive uneven intervals. `longest` counts intervals in the
longest group. `first_interval` gives its first zero-based index within
that window, or null if there is none. `paired_long` counts late intervals
with a short neighbour when the pair spans 33.33 ± 3 ms. Each late interval
counts once even if both neighbours qualify. A pair still contains two
uneven intervals.

For the same two pictures, `cadence_pairs` checks the interval at buffer
readiness and again at display. `ready_only` counts intervals outside
tolerance at readiness and within it at display. `display_only` counts the
reverse. `both_within` and `both_uneven` complete the comparison. Shared
presentations, missing fences and unusable or non-increasing ready times
go under `uncertain`. A single unusual interval cannot identify a cause.
The display reader also reports time from readiness to presentation,
omitting shared presentations and unusable timestamps. This measures
only part of input latency. Keep it separate from offscreen frame work.

## Rewind Tests And Benchmark

The rewind system has both ordinary regression tests and an opt-in benchmark. See
[Rewind System](rewind-system.md) for usage, limitations, and architecture details.

### Object population and contact boundaries

For contact retirement, start with the real landing/pushing, equal-key survivor,
occurrence and removal-callback boundaries:

```bash
python3 tools/testing/maven_queue.py -Dmse=off \
  '-Dtest=TestDynamicSolidContactRetirement,TestSolidContactMemory,TestObjectSolidContactController,TestObjectManagerRewindSnapshot,TestObjectRemovalCallbackOwnership' test
```

`TestDynamicSolidContactRetirement` covers explicit/destroyed dynamic retirement
and a placed range-unload/reentry. Its placed case calls both object execution
and post-camera placement: counter-mode `update()` alone does not advance the
loader. Removing a platform must end every ride on that instance and clear its
standing and pushing bits. The player keeps the native interaction slot, status
and movement. Occupy the freed slot with another solid, capture, restore and
check that the new solid still has no rider. When two objects share a spawn
key, also check the surviving object's ride independently.

For retained-SST transfer, snapshot round trips or late player effects, use:

```bash
python3 tools/testing/maven_queue.py -Dmse=off \
  '-Dtest=TestSolidContactMemory,TestObjectSolidContactController,TestSolidObjectManager,TestObjectManagerRewindSnapshot,TestShieldRewindPendingRestore,TestObjectManagerDynamicChainRewindRestore' test
```

The first three classes cover contact memory, real solid calls and retained-SST
transfer; the manager snapshot class covers population round trips. The last pair
exercises late player-bound admission and children that precede their parents in
capture order. For a transfer walkthrough, start at
`TestObjectSolidContactController#transitionContactsRetainLiveCarriedPieceWithoutRecreatingClearedOrNoncarriedBits`:
real landings establish the bits, an object release and continued ride leave one
piece live, then the production transition carries only the surviving owner.
`TestSolidObjectManager` supplies the non-surviving-object control. For late
effects, follow reverse player-refresh/identity and retry in
`TestShieldRewindPendingRestore`. Snapshot piece-key restoration is a separate
boundary from live-manager transfer.

For ordinary graph reconstruction, constructor-child families and forward
references, use:

```bash
python3 tools/testing/maven_queue.py -Dmse=off \
  '-Dtest=TestConstructorChildFamilyRewind,TestObjectManagerDynamicChainRewindRestore,TestTwoPhaseRestoreOrdering,TestObjectManagerRewindSnapshot,TestModOwnedDynamicObjectRewind' test
```

`TestConstructorChildFamilyRewind` distinguishes interleaved same-class families,
moving children and deferred/absent parents. `TestObjectRewindExactAdoption`
instead exercises event-owned exact SST-slot adoption and rollback; add it when
changing that separate surface. It is not the ordinary constructor-child witness.

The late-effect witness calls actual player refresh hooks in reverse order and
compares captured identities and the complete object snapshot. It covers the
deferred scalar restore path; `TestTwoPhaseRestoreOrdering` covers references
between actors reconstructed in the ordinary graph pass.

Use the [ownership map](architecture.md#finding-an-object-lifecycle-owner) to find
the production entry. Check which cases executed and why any skipped. This
bounded command does not replace change-based smoke, guards or affected ROM/trace
checks required by the change.

### General rewind coverage

Run the regular rewind suite:

```bash
python3 tools/testing/maven_queue.py -Dmse=off "-Dtest=*Rewind*" test
```

Run the compact schema foundation tests when changing automatic rewind capture,
field policy classification, or value codecs:

```bash
python3 tools/testing/maven_queue.py -Dmse=off "-Dtest=TestRewindStateBuffer,TestRewindSchemaRegistry,TestCompactFieldCapturer,TestCompactFieldCapturerPolicy,TestRewindRecordCodecs,TestRewindHelperCodecs,TestRewindCollectionCodecs,TestRewindPolicyRegistry,TestRewindPlayerReferenceCodecs,TestRewindObjectReferenceCodecs,TestRewindIdentityTable" test
```

Generate the runtime-owner field inventory when planning object/player rewind
coverage work:

```bash
python3 tools/testing/maven_queue.py -Dmse=off -DskipTests test-compile exec:java \
  "-Dexec.mainClass=com.openggf.tools.rewind.RewindFieldInventoryTool"
```

Add `"-Dexec.args=--object-rollout-candidates"` to list default object subclass
capture candidates instead of unsupported fields. Use that list before adding
per-object rewind annotations or overrides; most scalar object state should move
through the central default-capture path.

Use `"-Dexec.args=--annotation-density"` to report `@RewindTransient` /
`@RewindDeferred` density by class, declared type, and package, including
redundant transient annotations that central policy already infers.

When object, boss, badnik, or trace work touches source guards, treat baselines as
shrink-only migration artifacts. New code should prefer `ObjectControlState`,
`ObjectPlayerQuery` / `ObjectPlayerParticipationPolicy`, `ObjectLifetimeOps`, and
canonical profiles under `com.openggf.game.profiles.*`; only add a baseline entry for a
documented legacy bridge or a temporary `level.objects` compatibility wrapper, and remove
entries when a migration closes them.

Run the child/spawn graph audit when planning object family coverage:

```bash
python3 tools/testing/maven_queue.py -Dmse=off -DskipTests test-compile exec:java \
  "-Dexec.mainClass=com.openggf.tools.rewind.ChildGraphPolicyInventoryTool"
```

Run the focused encounter validation foundation:

```bash
python3 tools/testing/maven_queue.py -Dmse=off "-Dtest=TestRewindEncounterValidation" test
```

Run the focused presentation checks after changing reverse audio, trace rewind,
or fade behaviour:

```bash
python3 tools/testing/maven_queue.py -Dmse=off "-Dtest=com.openggf.TestTraceSessionLauncherRewindPresentation,com.openggf.graphics.TestFadeManagerRewindSnapshot,com.openggf.game.rewind.TestLiveRewindManagerAudioCleanup,com.openggf.audio.TestAudioManagerRewindSuppression" test
```

Run the benchmark only when you need timing, footprint, or long-tail determinism data:

```bash
python3 tools/testing/maven_queue.py -Dmse=off "-Dtest=RewindBenchmark" \
  "-Dopenggf.rewind.benchmark.run=true" test
```

The benchmark accepts `-Dopenggf.rewind.benchmark.keyframeInterval=<frames>` to compare
memory and seek behaviour at intervals such as `60`, `30`, and `15`. Results are printed
to stdout and written to `target/rewind-benchmark-results.json`.

## ROM-Dependent Tests

Many tests require ROM files to load level data, object art, or audio. These tests
**skip gracefully** when ROMs are absent, so CI and contributors without ROMs can still
run the rest of the suite. The local category runner treats these missing-ROM
skips as incomplete coverage, so a ROM-less run cannot claim a passing verdict
for the selected ROM-backed checks.

### `@RequiresRom` Annotation

Annotate the test class with `@RequiresRom` and declare which game's ROM is needed.
The attached JUnit 5 extension handles ROM loading, game module detection, and environment
reset automatically. When the ROM is absent, the entire class is skipped.

```java
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.Test;

@RequiresRom(SonicGame.SONIC_2)
class TestMyFeature {

    @Test
    void testSomething() {
        // ROM is loaded, game module configured, environment reset —
        // just write your test logic
    }
}
```

Available game values: `SonicGame.SONIC_1`, `SonicGame.SONIC_2`, `SonicGame.SONIC_3K`.

The annotation system provides several benefits over manual checks:
- **Automatic environment reset** — `TestEnvironment.configureRomFixture(rom)` resets and rebuilds the gameplay context before each test.
- **ROM caching** — ROMs are loaded once per JVM and shared across all tests via `RomCache`.
- **Clean skip reporting** — JUnit reports skipped tests with a clear reason rather than
  silently passing.
- **Game module setup** — The ROM-backed game module is configured automatically.

### `@RequiresGameModule` (No Real ROM)

For tests that need a game module configured but don't need real ROM data (e.g., testing
logic that only depends on which game is active):

```java
import com.openggf.tests.rules.RequiresGameModule;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.Test;

@RequiresGameModule(SonicGame.SONIC_2)
class TestGameSpecificLogic {

    @Test
    void testSomething() {
        // Game module is set, but no ROM loaded
    }
}
```

Note: `@RequiresRom` and `@RequiresGameModule` are mutually exclusive on the same class.

### `@FullReset`

Use `@FullReset` when a test needs the full singleton/runtime reset path between methods.
This is the preferred replacement for older manual reset boilerplate.

```java
import com.openggf.tests.FullReset;
import org.junit.jupiter.api.Test;

@FullReset
class TestSomethingStateful {

    @Test
    void testSomething() {
        // The test environment is fully reset before this runs
    }
}
```

### Legacy: `RomTestUtils` (Manual Check)

Older tests use `RomTestUtils` to check for ROM availability inline. This still works but
is not recommended for new tests:

```java
import static com.openggf.tests.RomTestUtils.ensureRomAvailable;

@Test
void testEHZCollision() {
    File romFile = ensureRomAvailable();
    org.junit.jupiter.api.Assumptions.assumeTrue(romFile != null, "ROM not available");
    // ... test logic
}
```

### ROM Path Configuration

Queued test commands identify verified original `.gen` files by SHA-1 in the worktree
root, then (from a linked worktree) the main checkout, and pass their absolute paths. The
wrapper prints the found, caller-supplied and missing properties:

```bash
python3 tools/testing/maven_queue.py -Dmse=off -Dtest=TestSonic3kLevelLoading test
```

To pin a different dump, name the property yourself; a command that names any ROM property
keeps exactly its own ROM set, and an empty value such as `-Ds3k.rom.path=` proves a skip.
Environment variables also take precedence over discovery:

```bash
python3 tools/testing/maven_queue.py -Dmse=off -Dtest=TestS1Ghz1TraceReplay \
  -Dsonic1.rom.path=/absolute/other-s1.gen test
export SONIC_1_ROM_PATH="/absolute/s1.gen"
export SONIC_2_ROM_PATH="/absolute/s2.gen"
export SONIC_3K_ROM_PATH="/absolute/s3k.gen"
```

The wrappers also discover the Sonic CD (USA) disc as a CHD v5 file (`*.chd`)
in the same places and pass it as `-Dsoniccd.disc.path=<the .chd>`. The CHD is
recognised by its header's raw-data SHA-1 rather than by hashing the whole file;
the engine verifies the whole disc against the USA release when a test opens
it. Name a `.cue` sheet or another CHD yourself with `-Dsoniccd.disc.path=`.
`-Dsoniccd.media.root=<directory holding USA/<disc>.cue>` (with `Europe/` and
`Japan/` beside it) wins over the disc path; the regional and CUE-layout checks
need it and skip without it. Native Sonic CD recordings are user-local and never
committed; tests read them from `-Dsoniccd.native.root` (default
`<media root>/../native` when a media root is set) and skip without them. A
category run sees the media and native roots only through `MAVEN_ARGS` or a JVM
option variable, and declares those inputs present only when the property is
set. See
[configuration](../../../CONFIGURATION.md#sonic-cd-disc-and-native-captures).

## HeadlessTestFixture

The `HeadlessTestFixture` provides a builder-pattern API for setting up a test level
without a GPU window. It initializes the game module, loads level data, and provides
frame-stepping controls.

### Basic Usage

```java
@Test
void testPlayerLandsOnGround() {
    HeadlessTestFixture fixture = HeadlessTestFixture.builder()
            .withZoneAndAct(0, 0)  // EHZ Act 1
            .startPosition((short) 0x100, (short) 0x200)
            .build();

    // Step 60 frames (1 second at 60fps)
    fixture.stepIdleFrames(60);

    // Assert the player landed on the ground
    AbstractPlayableSprite player = fixture.sprite();
    assertFalse(player.getAir());
    assertTrue(player.getY() > 0x200);  // Fell from starting position
}
```

### Setting Up Specific Scenarios

```java
// Set up fixture with specific start position
HeadlessTestFixture fixture = HeadlessTestFixture.builder()
        .withZoneAndAct(4, act)  // HTZ engine index; act is zero-based
        .startPosition((short) 0x500, (short) 0x300)
        .build();

// Snap camera to player
fixture.camera().setX((short) (0x500 - 160));
fixture.camera().setY((short) (0x300 - 112));
fixture.camera().updatePosition(true);  // Snap (no smooth scroll)

// Step frames with per-frame inspection
for (int i = 0; i < 120; i++) {
    fixture.stepFrame(false, false, false, false, false);  // no input
    if (fixture.sprite().getX() >= targetX) {
        break;
    }
}
```

### What HeadlessTestFixture Does

The fixture delegates to `HeadlessTestRunner` and the shared `RecordingFrameDriver`.
`LevelFrameStep` owns frame-level ordering and `SpriteManager.update(...)` owns
playable/team ordering, so tests and trace captures use the production update path.
Do not reproduce a partial camera/event/object loop in the test itself.

The snippets assume the matching `@RequiresRom` annotation and zero-based engine
zone/act indices. `startPosition(...)` uses top-left coordinates by default; add
`startPositionIsCentre()` when supplying ROM `x_pos` / `y_pos` coordinates and
compare them with `getCentreX()` / `getCentreY()`.

## Bounded work inside a test

Independent CPU-bound source audits can use
`com.openggf.tests.SourceScanExecutor.invokeOrdered` with one or two workers.
Each task owns its compiler/file manager, scanner state and result list. The
executor preserves input order, propagates worker exceptions and assertions,
and cancels unfinished siblings before waiting for teardown. Parser workers
count against the queued job's existing CPU and memory budget; adding threads
does not qualify a test for a smaller heap.

Keep engine/session state, configuration mutation and graphics contexts on
their owning thread. Worker preparation must consume captured independent
inputs rather than resolve global engine services. Jupiter test execution
remains serial. See the
[source-audit experiment](../../architecture/research/2026-10-27-local-validation-cost.md#bounded-parser-concurrency-experiment)
for the measured benefit, memory cost and focused validation limits.

## Test Organisation

Tests are grouped by the systems they exercise:

```
src/test/java/com/openggf/
  physics/         -- Physics and collision tests
  level/           -- Level loading, object spawning tests
  audio/           -- Audio regression tests
  game/
    sonic1/        -- S1-specific tests
    sonic2/        -- S2-specific tests
    sonic3k/       -- S3K-specific tests
```

### Naming Conventions

- `Test<Feature>.java` -- Unit tests for a specific feature.
- `Test<Zone><Feature>.java` -- Tests for zone-specific behavior (e.g., `TestHTZEarthquake`).
- `Test<Object>Instance.java` -- Tests for a specific object type.

## Physics Integration Tests

Physics tests verify that the engine produces the same player positions and velocities as
the original game for specific scenarios.

### Pattern: Step-Frame Position Assertion

```java
@Test
void testRollingDownSlope() {
    HeadlessTestFixture fixture = HeadlessTestFixture.builder()
            .withZoneAndAct(0, 0)  // EHZ Act 1
            .startPosition((short) 0x800, (short) 0x340)
            .build();

    // Set initial speed
    fixture.sprite().setGSpeed((short) 0x200);

    fixture.stepIdleFrames(30);

    // Player should have accelerated down the slope
    int speed = fixture.sprite().getGSpeed();
    assertTrue(speed > 0x200, "Player should accelerate on downhill slope");
}
```

### Pattern: Collision Edge Case

```java
@Test
void testWallCollisionAtSpeed() {
    HeadlessTestFixture fixture = HeadlessTestFixture.builder()
            .withZoneAndAct(0, 0)  // EHZ Act 1
            .startPosition((short) (wallX - 100), (short) wallY)
            .build();

    fixture.sprite().setGSpeed((short) 0xC00);  // 12 pixels/frame

    fixture.stepIdleFrames(30);

    // Player should stop at the wall, not pass through
    assertTrue(fixture.sprite().getX() <= wallX);
    assertEquals(0, fixture.sprite().getGSpeed());
}
```

## Trace Replay Tests

Trace replay tests run a BK2 movie through the engine and compare each frame against a trace
recorded from the original ROM in BizHawk. They are used for parity work where ordinary unit tests
are too local to expose the real divergence.

Current examples:

- `TestS1Ghz1TraceReplay`
- `TestS1Mz1TraceReplay`

Run these release-6 examples with the replay profile:

```bash
python3 tools/testing/maven_queue.py -Dmse=off -Ptrace-replay -Dsurefire.forkCount=1 \
  -Dtest=TestS1Ghz1TraceReplay,TestS1Mz1TraceReplay test
```

### Diagnose one trace replay

1. **Run one concrete segment with fresh output.** Use Java 25 and the
   parameterized segment localizer (`TestTraceSegmentLocalizer`, `-Ptrace-segment`)
   with unused output directories (here `hcz-attempt-1`):

   ```bash
   python3 tools/testing/maven_queue.py -Dmse=off -Ptrace-segment \
     -Dsurefire.forkCount=1 -Dtrace.print.summary=true \
     -Dopenggf.surefire.reports=target/hcz-attempt-1/surefire \
     -Dopenggf.trace.reports=target/hcz-attempt-1/trace-reports \
     -Dtrace.segment=s3k/runs/s3k-sonic-tails-complete-emeralds/hcz test
   ```

2. **Check prerequisites and this invocation's result.** Check the wrapper's
   verified-ROM discovery line, fixture payload and referenced movie (lookup
   below). Read this class's fresh Surefire result in
   `target/hcz-attempt-1/surefire/`. Confirm the invocation executed without
   errors or skips. Setup failures and prerequisite skips before a new trace
   report is published may leave an older trace artifact in a reused directory.

3. **Execute the printed triage command.** The standalone
   `AbstractTraceReplayTest` driver prints its concrete test, resolved fixture,
   exact report and a copyable triage command; `trace.print.summary=true` prints
   that route on success too. Execute the actual command to inspect the report,
   sibling context and fixture's plain or compressed auxiliary evidence without
   finding hashed report names yourself.

4. **Interpret the gate and coverage limits.** Confirm in the published report
   or triage brief that this invocation reached its intended gate. The brief
   distinguishes a completed comparison gate, an incomplete prefix and reports with no published
   gate, whose completion is UNKNOWN. Triage reads saved evidence and does not
   certify freshness or process success. Planned trace rows and retained
   comparison rows count different boundaries, so totals need not match.
   The report's optional `recorded_fields` lists retained per-frame result keys
   across all verification groups, including MATCHes and exemptions. Absent
   metadata means unknown; an empty list means no field results were retained.
   Names do not prove strict equality, comparator execution or bootstrap coverage.
   Indexed object/art fields can make the literal brief list long; the JSON
   retains the full list. Auxiliary availability is best effort: an absent or
   unrecognised optional field does not establish full reference coverage.
   Standalone segments are instrumentation;
   run chains supply release-gate evidence. A completed leaf does not establish
   run-chain parity.

   For a real divergence, read the
   [trace diagnosis procedure](../../../.agents/skills/trace-replay-bug-fixing/SKILL.md)
   and its linked measurement hazards before reporting counts or changing code.
   Comparison spans use the loaded `TraceFrame.frame()` key from the CSV; the
   replay loop's row ordinal and ROM counters are separate. Check each auxiliary
   lookup's key rather than assuming the numbers coincide. Trace comparisons do
   not authorise copying observed gameplay state into the engine. Record new
   measured frontiers in the existing [frontier log](../../status/trace-frontier-log.md),
   with the tested commit and command.

#### Scope controls and shortened runs

`-Dtrace.verification=all|physics|animation` selects the verification scope
(default `all`); animation-only requires CSV v7 character-animation fields.
The driver resolves that scope once before fixture assembly; frontier stopping,
release assertions and publication share it, including a subclass override.
Standalone reports use a separate scope suffix for physics and animation.
Triage uses the scope saved in the report's gate for its first divergence,
bootstrap diagnosis, context/auxiliary focus and frontier-log hint. Bootstrap
discrepancies belong to physics. The published totals and summary still cover
all verification groups, so a narrow brief can select a later mismatch or show
no selected divergence while the global error count remains positive.
Changing a JVM property while reading a saved report does not change that scope.

Narrow diagnosis requires every published error/warning group to carry a
canonical `verification_group` (`physics` or `animation`). Unclassifiable groups
fail evidence reading instead of appearing clean. ALL and absent-gate reports
retain their global diagnosis and accept older unclassified groups; absence of
a replay gate still means UNKNOWN completion.

For a shorter diagnostic run, `-Dtrace.frontierOnly=true` stops after the first
selected error and its context window; an early stop publishes an INCOMPLETE
gate. `-Dtrace.print.context=true` prints the first error's context to stderr.
`-Dtrace.context.radius=<frames>` sets the context radius (default 2), used by
both report windows and frontier stopping. These switches do not relax assertions
or make a shortened prefix complete.

#### Fixture lookup, producer differences and freshness exceptions

The concrete test's `game()`, `zone()`, `act()` and `traceDirectory()` identify
the engine entry and fixture. Read its `metadata.json` for the recorded team,
row count and `source_bk2`. The replay loader first checks the fixture parent's
`_movies/<source_bk2>`, then the run-root movie beside the segment directories,
then a retained `.bk2` in the fixture directory. Sonic/Tails run segments use
the run-root placement; not every movie lives in the game's `_movies/` pool.
A missing movie can skip the test.

Find current lane membership in the `trace-replay`, `trace-replay-r7` and
`trace-segment` profiles in [root pom.xml](../../../pom.xml).
The [release-scope record](../../status/trace-scope-release-6.md) describes historical
scope; its status table and a test's comments are not current results.
The first HCZ leaf ends at the giant-ring transition into `ss_5`. For the
act-spanning neighbour, pass `-Dtrace.segment=s3k/runs/s3k-sonic-tails-complete-emeralds/hcz_2`
with the same command and fresh output directories. `hcz_2` is the second HCZ segment,
not an act-2-only test. It enters engine act
index 0 and crosses the act transition. Use metadata and recorded
`zone_act_state` events to locate the mismatch's act; copied run-wide notes and
the report's initial logical key are insufficient.

Some current special-stage/credits producers omit gate metadata and do not
print the standalone diagnostic route; inspect their own publication and
Surefire evidence. Credits currently publish only on divergence, so even a
clean rerun can leave an older failing report. UNKNOWN does not by itself mean
an old file.

Standalone level reports may also publish `carried_entry_diagnostics`: the
provenance, disagreements and unresolved notes from the entry evaluation that
was already computed by the one carried-state import. Triage lists those strings
separately from mismatches and completion. Presence means an evaluation was
reported; it does not establish which gameplay values were imported, complete
entry provenance or run-chain parity, even when both note lists are empty.
Absent metadata means not reported/unknown, including paths that never computed
that evaluation. Special-stage, credits and continuous drivers do not acquire
this standalone diagnostic claim. Malformed present diagnostics fail evidence
reading with CLI status 1 and no brief; older reports without them remain readable.

On method entry, the standalone driver retires earlier report/context/owner files
only when their sidecar verifies this invocation, lane and verification scope.
It preserves unverified or foreign artifacts, and leaves the whole triple when
the context path is a link or directory. Retirement is also disabled if the report
path or any ancestor is symbolic, even though publication can follow that link.
Conditions and extensions that prevent method entry cannot use retirement, so
it does not replace fresh output directories and Surefire evidence. An owner
hash distinguishes tests, not freshness. Preserve prior evidence before clearing
generated reports, and keep output in this worktree's `target/`.

For the full workflow, including recording traces and reading divergence reports, see
[Trace Replay Testing](trace-replay.md).

## Visual Regression Tests

Visual regression tests capture rendered frames and compare them against reference images.
They verify that changes to the rendering pipeline or art loading do not introduce visual
regressions.

These tests require ROM files and a GPU context. On Linux, add
`-Dopenggf.headless.gl=surfaceless-egl` to the queued Maven command so they render
offscreen without a display; see
[offscreen rendering prerequisites](headless-testing.md#offscreen-rendering-prerequisites).
They typically:
1. Load a level and set the camera to a known position.
2. Render one or more frames.
3. Compare the rendered output against a stored reference image.
4. Fail if the pixel difference exceeds a threshold.

Visual regression tests are slower and more environment-sensitive than headless tests.
They are primarily used for validating art loading, palette, and rendering pipeline changes.

## Audio Regression Tests

Audio tests verify that the SMPS sequencer produces correct output for specific songs.
The approach:

1. Load a music track from the ROM.
2. Run the sequencer for N frames.
3. Capture the register writes or audio samples.
4. Compare against expected output (from SMPSPlay or a known-good capture).

These tests catch regressions in tempo calculation, note mapping, modulation, and channel
state management.

## Tips

- **Keep tests independent.** The default reuses one JVM, and an optional profile
  uses two forks. Do not depend on another test's state or execution order.
- **Skip gracefully without ROMs.** Use `@RequiresRom` to gate ROM-dependent tests.
  Never let a test fail just because a ROM is absent.
- **Use constants from the disassembly.** When asserting positions or velocities, use the
  same hex values that appear in the ASM. This makes it easier to trace failures back to
  the source.
- **Test behavior, not implementation.** Assert that the player lands on the ground, not
  that a specific internal method was called.

## Next Steps

- [Dev Setup](dev-setup.md) -- Build and run configuration
- [Tutorial: Implement an Object](tutorial-implement-object.md) -- Testing is step 7
- [Trace Replay Testing](trace-replay.md) -- ROM-vs-engine parity workflow
