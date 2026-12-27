# Stage 1 close and reopen lab

**Stopped. Do not merge or ship.** See the [decision and held-out results](../../docs/architecture/designs/2026-12-27-state-snapshots/holdout.md).
These are standalone Java 25 tools outside the engine source roots. No menu, switch,
save-slot integration or public API. The owner graph is privileged. Never import a
file, publish a state, or commit local output. Run only on disposable lab data.

## Reproduce on Linux

Use the repository's Java 25, agent-run and software EGL setup, with all four stock
media already in the primary checkout under the names and hashes in [run.sh](run.sh).
From this worktree root, with TMPDIR set to a private repository-approved scratch directory,
compile once and run a pair or a selection.

```bash
export TMPDIR=$(mktemp -d "$HOME/scratch/agent-tmp/runtime/task-XXXXXXXX")
export JAVA_TOOL_OPTIONS="-Djava.io.tmpdir=$TMPDIR -XX:ActiveProcessorCount=3 -Xmx2500m"
export ALSOFT_DRIVERS=null PULSE_SERVER=/dev/null OPENGGF_DISCORD_PRESENCE=off
python3 tools/testing/maven_queue.py --cores 3 --mem 3700M --est 100s -Dmse=off -B \
  test-compile dependency:build-classpath -Dmdep.outputFile=target/spike-cp
tools/snapshots/run.sh s1 s2 s3k scd
tools/snapshots/run.sh twice title
tools/snapshots/run.sh $(cut -d' ' -f1 tools/snapshots/holdouts.txt)
```

Each launcher invocation uses its own private temporary home and removes its own files
on exit. It checks media by content, compiles the lab there, then runs one queued JVM
at a time. A difference or exception returns nonzero after trying the selected cases.
Expect the original four to pass and the held-out set to fail. In the two-stop case
the first reader checks offsets 0–179 and writes again at 180. The next reader skips
the first 180 **reference rows**, then compares 180–360. The printed cursor is absolute
within the suffix. No prefix is replayed in the reader.

[Routes](Routes.java) selects recordings and deterministic button runs.
[holdouts.txt](holdouts.txt) lists case, game, zero-based launch zone and act, width,
stop tick, further ticks and input. A run is `mask:length[:jumpPeriod:jumpLength]`
or `mMovieOffset:length` for a recorded BK2 slice. Commas concatenate runs. All
motion and events after the stock launch come from the engine stepping those pads.
The trial observes completed steps, without invoking a pause menu. The harness opens
no save slot, uses a null audio backend and the session-only CD flow. No attempt to
qualify all storage paths, settings, mod combinations or process failures was made.

## Boundaries of the experiment

* SnapshotTrial captures the current session's rewind registry. Wire writes tagged
  primitive values, ordered record fields, named types, shared references and indices
  into cold owners. It substitutes fresh schema IDs and calls trusted constructors.
  Catalog is the closed union of class names observed by local stock writers, including
  both stops. It contains no serialized values. Same-build only. Field layouts,
  iteration order and anchor indices are assumptions, not a portable save format.
* LocalFile checks version, length, identity and digest and atomically replaces a
  verified sibling. The original trials used the engine commit and case identifier.
  The launcher also fingerprints the lab sources and pins the four media. It has no
  user-selected rules, alternate teams or mod support. An interrupted-write matrix,
  backup rotation and hostile-file hardening remain outside this experiment.
* Comparison checks motion, player snapshots, selected actor identity, positions and
  compact scalar state, camera, RNG, level clocks, checkpoint, map, rings and progress.
  It compares full EGL pixels and ordered audio requests, plus CD track and PCM queue
  state. It does not compare every object field, waveforms or the exact musical phase.
  Extra owner hashes from Holdout are diagnostic only. The continuing writer is also
  the reference, so a side effect common to capture and reference can escape detection.
* Restart and CheckpointLog are unfinished checkpoint experiments. Do not infer
  successful migration or an exact return from their presence.
