# Agent Workflow

Support material to help agents implement OpenGGF objects/zones/trace-fixes with less context loss.

Promoted probes, oracles, comparators, samplers and tool CLIs are indexed in
[tools/README.md](../../tools/README.md). This file is the navigation index
and the rule for preserving how the work was done.

Zone delivery: [methodology v2](../architecture/designs/2026-09-15-zone-methodology-v2.md)
retains FBZ's route slices and adds early short native comparisons and compatibility
checks. Its first target is the [Sandopolis plan](../architecture/plans/2026-09-15-soz-methodology-v2.md).

## Default delivery

Agent work defaults to a PR against the targeted release's `develop` or `next`
branch. Follow [root guidance](../../AGENTS.md#delivery-and-documentation) for
release selection, copy-on-write worktrees, verification, task-branch push and
PR retention. Leave merging to review unless the user authorizes it; direct
integration is an explicit opt-in. The main checkout keeps its branch and
unrelated work.

## Delivery skills

- [Mod authoring](../../.agents/skills/mod-authoring/SKILL.md) routes creator
  requests through task recipes, supported extension points and focused checks
  while preserving expert overrides.

- [S3K zone bring-up](../../.agents/skills/s3k-zone-bring-up/SKILL.md) is the
  end-to-end entry point: inventory, playable slices, visual/native evidence,
  compatibility and rewind, current acceptance status, media and integration.
- [Gameplay capture](../../.agents/skills/gameplay-capture/SKILL.md) records an
  individual ordinary gameplay scenario.
- [BizHawk native reference capture](../../.agents/skills/bizhawk-native-reference-capture/SKILL.md)
  runs a zone-specific Lua exporter in BizHawk for native screenshots and state
  observations used as ROM corroboration or visual references.
- [Gameplay highlights](../../.agents/skills/gameplay-highlights/SKILL.md) maintains
  the unified source archive and curates a reproducible, act-ordered moving reel.
  It also replaces outdated excerpts after follow-up fixes. Every delivered reel,
  promo or showcase must publish its production sources and external asset catalog
  to [OpenGGF-Media](https://git.openggf.com/OpenGGF/OpenGGF-Media), with the production
  link and archive commit included in delivery; large media files remain external.

These skills apply the methodology and current repository policy; plans retain
per-task decisions and evidence. Highlights do not certify uninterrupted routes.

## Tools

The promoted-probe and CLI catalogue lives in
[tools/README.md](../../tools/README.md). Queue local tests through
[`tools/testing/maven_queue.py`](../../tools/testing/maven_queue.py).
Output ownership is under [Direct Maven output](#direct-maven-output).

## Test harness helpers

Route, capture and diagnostic helpers are indexed in
[tools/README.md](../../tools/README.md#test-harness-helpers).

## Docs

- [Release publishing](../project/release-publishing.md) — automatic publication on
  `master` push, skipped-job diagnosis, and publication verification;
  use the mirrored `release-publishing` skill for this task.
- [runbooks/README.md](runbooks/README.md) — step-by-step runbooks per task type
- [ci-guard-failure-explainer.md](ci-guard-failure-explainer.md) — guard test → correct fix
- [pitfall-catalogue-index.md](pitfall-catalogue-index.md) — known ROM pitfalls grouped by bug class
- [documentation-obligation-checklist.md](documentation-obligation-checklist.md) — trailers / TRACE_FRONTIER_LOG / changelog
- [delegation-prompt-templates.md](delegation-prompt-templates.md) — research/impl/triage/art/review prompt templates
- [briefing-trace-rounds.md](briefing-trace-rounds.md) — how to hand a trace divergence to an agent: supply the symptom, not your hypothesis.
  Also the accumulated round rules, with a scannable index: the evidence rules, the operational ones (the branch is the artifact; create worktrees copy-on-write; concurrent rounds are a budget), and a
  **measurement-hazard table** listing each hazard's signature and what it looks like. Read that table before reporting any suite number — every entry in it produces output indistinguishable from a real result.

## Worktree resource-link policy

The `post-checkout` hook may create convenience links in a linked worktree for
local ROMs, `config.yaml`, and reference-disassembly directories. Those links
are **filesystem-only scaffolding**: their targets are relative to the
worktree, so they remain portable on the same machine, but they must never
enter a Git tree. Moving a worktree to a different depth (`git worktree move`)
breaks those relative targets; the hook repairs a broken relative link whose
final path component names the same resource on the next branch checkout, or
immediately via `.githooks/post-checkout 0 0 1` (the third argument marks a
branch checkout). Working relative links and links to other names are left
alone.

Do not stage generated-resource entries. The policy rejects symlinks at
`config.yaml`, any path ending in `.gen`, and `docs/s1disasm`,
`docs/s2disasm`, `docs/kis2disasm`, `docs/scddisasm`, or `docs/skdisasm`.
Separately, the repository-wide ROM-like asset rule rejects added or modified
paths ending in `.gen`, `.smd`, `.bin`, `.sms`, `.gg`, or `.32x`. The reviewed
authored-content exceptions are Tide Circuit's 22 original assets and Clover
Valley's 11 original assets, pinned by exact canonical path, mode `100644`, byte
length and SHA-256 in [the Tide manifest](../../.githooks/authored-fixtures.json)
and [the Clover Valley manifest](../../.githooks/authored-clover-valley-assets.json).
[The shared verifier](../../.githooks/authored_fixture_policy.py) checks Git blobs
in staged, historical-commit and delivered-snapshot admission; it never runs a
candidate generator. Changed bytes, moved/case-varied paths, other binaries,
executable files and symlinks receive no exception. Prefer the existing
`binary-assets.properties` text-source convention for future authored fixtures;
neither manifest is a directory or filename-pattern exemption.

The policy also rejects absolute symlink targets anywhere in the repository. If a broad
`git add` includes one, unstage it, keep or recreate the local link only in the
filesystem, and inspect `git diff --cached` before committing. The ignore rules
cover both a real reference directory and a hook-created link; use `git add -f`
only for an intentional policy test fixture, never to commit local resources.

The policy also rejects new textual machine-local user-home paths. Use a
repository-relative path, `$HOME`, an environment variable, or a neutral
placeholder such as `<user>` in documentation, commands, and reports. Put
intentional architecture audits and handovers in their matching
`docs/architecture/` category instead of committing root-level
`MERGE-STATUS*.md` or `HANDOVER*.md` scratch files.

`pre-commit` gives immediate staged-content feedback, and `commit-msg` repeats
the check for merge resolutions before the normal merge-specific policy path
can return. `pre-push` checks every non-deletion update: an existing branch is
checked over its outgoing range, while a new branch is checked for commits
unique to that remote as well as its tip. A clean tip does not make an earlier,
newly published violation acceptable; remove the bad commit from unpublished
history, then run the hook again. CI applies the same commit-range and
delivered-tree checks on every branch push.

## Direct Maven output

Local Maven tests run through `tools/testing/maven_queue.py`; category runs
queue themselves. Each worktree owns its
`target/` tree, including Surefire reports, trace reports, diagnostics,
temporary files, and per-fork LWJGL extraction. Do not redirect these outputs
into shared session storage. Put durable captures in an explicit external task
or archive directory and retain only the evidence the task requires.

## Start here

Run `AgentWorkflowTool` for a preflight, read the matching runbook, scaffold with
`ObjectScaffoldTool`, intake art with `RomArtIntakeTool`, and triage traces with
`TraceTriageTool`. For performance work, start from
[`runbooks/runbook-jvm-benchmark.md`](runbooks/runbook-jvm-benchmark.md) rather
than the benchmark CLIs directly — the numbers are easy to misread.

Local Maven tests: [`tools/testing/maven_queue.py`](../../tools/testing/maven_queue.py) waits automatically for a shared execution slot across linked worktrees; category runs use it too; `--stats` summarises test wait/hold/memory telemetry. Recognized build-only commands bypass shared test admission, protect their own worktree, and hold an activity lease that permits isolated measurements to drain builds. Direct Maven builds are allowed when that worktree is otherwise idle; see the [build and test guide](../../tools/testing/README.md#build-only-maven-execution-and-queued-tests).

## Preserving how the work was done

OpenGGF is an early large-scale AI-agent reimplementation. The method is
part of what the project preserves, for future contributors and for anyone
studying how it was done. Keep the record light and put things where they
already belong; do not create new document types.

- **Scripts and probes.** A one-off diagnostic stays temporary. A probe,
  oracle, comparator, or sampler that answered a question likely to recur,
  or that took more than an hour to get right, is promoted: engine-facing
  tools to `com.openggf.tools`, analysis scripts to the matching `tools/`
  subdirectory, trace production to TraceChaser. Give it a header stating
  purpose, inputs, and the originating commit or task, and a one-line entry
  in [tools/README.md](../../tools/README.md).
- **Methods and lessons.** A measurement protocol, hazard, or ROM pitfall
  learned during a task goes into the existing catalogue it belongs to
  (pitfall catalogue, measurement-hazard table, implementation pitfalls),
  not a new file.
- **Decisions and evidence.** Record what was tried and rejected as well as
  what landed, with commit hashes, in the dated `docs/architecture/`
  artifact for the task. A rejected approach with its kill evidence saves
  the next agent from repeating it.
- **Narrative.** `docs/project/ai-journey.md` grows only at milestones, not
  per task.

Test: keep it if a future agent would otherwise re-derive it; delete it if
it can be regenerated from committed inputs in minutes. Raw logs, run
directories, fitted constants, and rejected code on merged branches are
never preserved.

## Find the owning reference

- New contributors can follow [Make your first small change](../guide/contributing/dev-setup.md)
  from clone to pull request.
- Release publication/skipped jobs: `release-publishing` and
  [publishing guide](../project/release-publishing.md).
- Architecture/services: [engine map](../architecture/engine-map.md).
- Objects/bosses: matching `s1-`, `s2-`, `s3k-` or `scd-implement-*` skill and
  [implementation reference](../architecture/object-implementation-reference.md).
- Object rewind, reconstruction and parent/child ownership:
  [rewind guide](../guide/contributing/rewind-system.md#ordinary-dynamic-objects-and-constructor-children).
- Disassembly lookup: matching `s1disasm-guide`, `s2disasm-guide`,
  `s3k-disasm-guide` or `scddisasm-guide` skill.
- Sonic CD: [re-host plan](../architecture/plans/2026-11-12-sonic-cd-rehost.md)
  (rules, engine variants, status), [stage matrix](../architecture/validation/levels/scd-stages.md),
  disc and capture properties in [CONFIGURATION.md](../../CONFIGURATION.md#sonic-cd-disc-and-native-captures).
- Trace failures: `trace-replay-bug-fixing`; multiple independent traces:
  `trace-green-fleet`; video: `trace-capture`; recording: `bizhawk-headless-trace`.
- Native BizHawk screenshots or state observations for ROM corroboration:
  `bizhawk-native-reference-capture`.
- Picture or movie of any gameplay section: `gameplay-capture`; scripted
  controller input for it or for a probe: `bk2-input-authoring`.
- Promo, trailer or mod-showcase creative direction: `promo-direction`, composed
  with `tools/media/promo_kit.py`; evidence reels and archiving: `gameplay-highlights`.
- PLC/art queues: `plc-system`, plus `s3k-plc-system` for S3K.
- Zone work: relevant S3K zone/events/parallax/animated-tiles/palette skill;
  whole-zone delivery: `s3k-zone-bring-up`.
- Offscreen engine rendering for tests, captures and tools: `headless-rendering`.
- Menus, dialogs and in-game overlays: `ui-design-language`.
- Stageplay cutscene/animatic authoring: `stageplay-authoring`; [CLI reference](../guide/creating/stageplay-authoring.md).
- Headless tests: [headless testing](../guide/contributing/headless-testing.md).
- Current gaps: [general](../status/known-discrepancies.md),
  [S3K](../S3K_KNOWN_DISCREPANCIES.md). Configuration: [CONFIGURATION.md](../../CONFIGURATION.md).

- Mod authoring: [mod-authoring skill](../../.agents/skills/mod-authoring/SKILL.md)
  and [task recipes](../modding/task-recipes.md) route creator work to supported
  helpers, lifecycle contracts and focused verification.

- Next-line Mod API and multiplayer contracts: [subsystem reference](../architecture/next-line-subsystems.md),
  [creator handbook](../modding/index.md), and
  [API compatibility](../architecture/mod-api-compatibility.md).
