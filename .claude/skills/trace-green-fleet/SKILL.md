---
name: trace-green-fleet
description: Coordinate multiple failing OpenGGF trace replay frontiers, including isolated per-trace worktrees and parallel investigation when useful.
---

# Trace green fleet

Use `trace-replay-bug-fixing` for each investigation. This skill adds ownership,
scheduling, and fleet evidence; it does not change ROM-fidelity or integration
rules in root `AGENTS.md`.

## Select the work

Prefer a supplied failing list with test class, fixture/route, first-error
frame/field, and known passing regressions. Otherwise discover the scoped replay
inventory (`python3 tools/testing/summarize_trace_torture.py --inventory`) and
run its appropriate Maven profile through `tools/testing/maven_queue.py` using
the measurement procedure in `trace-replay-bug-fixing`:

- Canonical accuracy chains: `python3 tools/testing/maven_queue.py --suite trace --forks 2`
- Single-segment localization (no new wrapper classes): `python3 tools/testing/maven_queue.py --suite segment <relative-dir>` (`TestTraceSegmentLocalizer`)
- Run both release profiles and check every installed fixture with `python3 tools/testing/maven_queue.py --suite trace-torture --forks 2 --fill-missing`.
- Check the latest sweep with `python3 tools/testing/summarize_trace_torture.py --reports target/trace-reports --require-complete`. Add `--json <out.json>` for the attempts behind each result.

For diagnosis, omit `--fill-missing` and use `--filter REGEX` to narrow the
standalone torture class. A full sweep replays missing cartridge members
independently. Each cartridge special stage in a run needs both a live
gameplay comparison and a dedicated replay of the same window. Count that
window once. A dynamic-art match alone cannot qualify a stage.
An independent replay cannot clear a continuous failure. Check the Maven
verdict and skips as well as fixture coverage. Report unique compared rows
and presentation rows separately from the inventory's raw frame count.

The ordinary suite is not a trace sweep.

Respect explicit exclusions before discovery or execution. Build a concrete test
allowlist for a scoped request; do not run a broad wildcard and filter afterward.
Account for nested tagged tests and both replay profiles when relevant. Record
infrastructure errors separately from parity failures, without silently ignoring
native extraction or config contamination.

Group likely shared causes before assigning work. Multiple slot, queue, or
sidekick symptoms may be one runtime bug rather than independent zone fixes.
A no-improvement finding with a proven root cause is useful evidence; do not
pressure workers to fit a green fixture.

## Ownership and parallel work

Use T3 Orchestration when available, following its live instructions for
provider/model discovery, delegation, child-task lifecycle, and result delivery.
This skill supplies frontier ownership, verification, and integration guidance.

Parallel agents are useful for independent frontiers or a bounded independent
review. Use available capacity and inherit the session's model preferences;
there is no fixed slot count, model ladder, or mandatory paired investigation.
Continue locally when tasks are dependent or agent tools are unavailable.

For concurrent tests/edits, give each worker an isolated worktree branched from
the selected release destination's updated remote tip. Use cow worktrees and
follow repository worktree conventions, using
`.worktrees/trace-<game>-<route>` and `bugfix/ai-trace-<game>-<route>` when free.
Each worktree owns its `target/`. `tools/testing/maven_queue.py` coordinates
CPU/RAM through `agent-run`, guards `target/` per worktree, enables
`surfaceless-egl`, and discovers verified ROMs/CHD automatically (passing
`sonic1.rom.path`, `sonic2.rom.path`, `s3k.rom.path`, `soniccd.disc.path`);
never create ROM aliases.

A worker brief needs only:

- Exact test/fixture, baseline evidence, objective, and scope exclusions.
- Worktree/base commit and file ownership, including shared surfaces to coordinate.
- ROM/disassembly references and relevant verification commands.
- Delivery boundary: report changes and evidence; leave integration to the owner.

Assign one owner to a shared runtime change or the frontier log. Sequence
conflicting edits instead of racing them. Preserve generated fixtures/captures
outside disposable worktrees until publication, and report every new file,
including untracked artifacts.

## Verification and handoff

For each result record baseline and changed commit, exact commands, pass/fail,
error count, first-error frame/field, ROM citations, regressions, and remaining
uncertainty. Useful states are `green`, `advanced`, `unchanged`, and `unable to
measure`; state regression details independently so advancement cannot hide them.

Compare the whole causal error profile, not only the headline first error.
Review whether the change models actual ROM state, reaches all consumers, and
would hold for another BK2. Queue/dynamic-art failures need capabilities and
admission reasons as described in the diagnostic skill.

Run focused guards for affected games. Shared runtime changes require cross-game
coverage, including the S3K keep-green set in root guidance. Baseline failures
can remain, but introduced regressions block integration. If a correct fix exposes
a compensating defect, investigate it and report that relationship explicitly.

Deliver under root `AGENTS.md`: select the targeted release branch (`develop`
or `next`), use isolated cow worktrees, verify against the updated baseline,
push the task branch and open its PR. Leave it open unless merging is authorized;
retain needed worktrees/branches until merge and account for all changes before
cleanup. Follow an explicitly requested alternative flow. Preserve unresolved work.

Add required frontier evidence to the recent entries of
[trace-frontier-log.md](../../../docs/status/trace-frontier-log.md) and update its
active-frontier row; avoid machine-local absolute paths. The final
fleet report gives each frontier's outcome, significant root causes, remaining
failures, verification evidence, and PRs and pushed commits.
