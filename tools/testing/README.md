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

### Focused Maven commands (pass-through)

Any non-preset invocation passes straight through to `mvn` with `-Dmse=off`,
`-Dopenggf.headless.gl=surfaceless-egl`, and verified ROM/CHD discovery:

```bash
python3 tools/testing/maven_queue.py -Dmse=off compile
python3 tools/testing/maven_queue.py -Dmse=off "-Dtest=TestCollisionLogic" test
python3 tools/testing/maven_queue.py -Dmse=off package -DskipTests
```

### Resource scheduling (`agent-run`)

`maven_queue.py` wraps Maven commands with `agent-run` using suite-tuned
`--cores`, `--mem`, `--est`, and `--java-cores` flags (override with
`--cores`, `--mem`, `--est`, or disable with `--no-agent-run` when already
inside an owned allocation). Every worktree keeps its own `target/` directory
and `target/.openggf-worktree.lock`; do not share build trees across worktrees
or delete lock files while a command is running.

### ROM and disc discovery

`tools/testing/rom_inputs.py` identifies verified `.gen` images by SHA-1 and
the Sonic CD (USA) `.chd` by its header raw-data SHA-1 in the current worktree
root (or, from a linked worktree, the main checkout) and passes absolute
`-Dsonic1.rom.path=`, `-Dsonic2.rom.path=`, `-Ds3k.rom.path=`, and
`-Dsoniccd.disc.path=` properties. Passing any ROM property explicitly overrides
discovery for that invocation.

## Release and trace helpers

- `tools/testing/classify_surefire_skips.py` + `tools/testing/release-skip-policy.json`:
  classifies Surefire skips against declared host capabilities and rejects
  unexplained or required skips.
- `tools/testing/release_media.py` checks the six cartridge identities and the
  USA disc header for the [private fixture runner](../../docs/project/release-publishing.md#media-on-the-private-fixture-runner).
  Use the queued launcher for local test runs.
- The [exact-candidate route pilot](../../docs/project/release-publishing.md#local-exact-candidate-rom-qualification)
  runs 26 Sonic and Tails route, rewind and reload checks with the original
  locked-on cartridge. Only `--run --expected-candidate <full-sha>` with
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
  a run directory, or `@path` with one fixture per line. Each starts fresh,
  so a pass there does not establish continuity across transitions.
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

## Rendered frame region comparisons

`tools/testing/compare_frame_regions.py` checks lockstep stock, clean-baseline,
and candidate rendered PNGs against an authored-geometry region ledger so
changes stay confined to declared regions and native remnants are flagged:

```bash
python3 -m unittest discover -s tools/testing -p "test_compare_frame_regions.py"
```
