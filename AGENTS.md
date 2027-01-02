# OpenGGF agent guidance

Use `AGENTS.md` for both Codex and Claude Code. Keep it as the sole project
instruction file. The [policy hook](.githooks/validate-policy.sh) rejects
`CLAUDE.md` and checks the staged skill trees byte for byte, including
references and metadata.

Edit skills only in `.agents/skills/`. Run `python3 tools/git/sync_skills.py --check`
to inspect working-tree differences. Preserve any independent changes before
running `python3 tools/git/sync_skills.py`, which replaces `.claude/skills/`.
Stage both trees together. See the
[staging checklist](docs/agent-workflow/documentation-obligation-checklist.md#7-skills--agentsskills----trailer-skills).

## Project and scope

OpenGGF is an alpha Java 25 reimplementation of Sonic 1, Sonic 2,
Knuckles in Sonic 2 and Sonic 3 & Knuckles for research and preservation.
[Sonic CD is in development preview](docs/guide/playing/game-status.md#sonic-cd-development-preview).
Players supply their own ROMs and disc images. The editor is experimental
and 0.8 publishes Mod API 0.8.0; `next` holds the 0.9.0 candidate. The project has no Sega affiliation.

Accuracy means reproducing the shipped ROMs, never tuning to make a fixture pass. Explain differences with the disassembly. Prioritise S3K playable routes and keep AIZ → HCZ stable; pick later work by route blockers and trace frontiers. Cleanup must serve the task or remove an active risk.

Reimplement game algorithms, state and output. Do not add CPU instruction or cycle simulation, virtual VDP or beam timing, or hardware bus and register protocols. Translate hardware-facing routines into engine semantics and document what is unsupported. Sound-chip synthesis is the only emulation allowed, and it does not extend to the CPU, video or bus around it. See the [reimplementation boundary](docs/architecture/engine-map.md#reimplementation-boundary).

Carry authorised work through verification and delivery. User instructions override skill defaults.

## Coordination and progress

- Give each delegate a bounded outcome, its own files or worktree, focused checks and a stopping condition. Do not add workers that only watch or repeat a review.
- One lead owns the delivery's validation plan. Workers run focused checks on their own changes.
- Before launching costly validation, reuse an existing job only when its source, inputs, selection and environment match.
- [Batch compatible checks](tools/testing/README.md#batching-and-queue-diagnosis) for one source revision and environment. Keep separate runs when a result determines the next input or the checks need fresh processes. Keep the original queue ticket alive while it waits.
- At each handoff, record the outcome, tested SHA, owners, checks and their limits, live jobs, blocker and next action in the existing task status.
- Follow the [testing guide](tools/testing/README.md) for Linux `agent-run` execution, suite presets, and timing reports.

## Build and verification

Run Maven tests through [the queue](tools/testing/README.md#build-only-maven-execution-and-queued-tests).
It locks the worktree's build, budgets CPU and memory via `agent-run` on Linux
when available, and strips display variables by default. Build-only and
`exec:java` commands can use the same queue. They need explicit media and
GL setup when applicable.

```bash
python3 tools/testing/maven_queue.py -Dmse=off compile
python3 tools/testing/maven_queue.py -Dmse=off "-Dtest=TestCollisionLogic" test
python3 tools/testing/maven_queue.py --batch TestCollisionLogic TestSonic3kDecodingUtils
python3 tools/testing/maven_queue.py --suite main --forks 2
python3 tools/testing/maven_queue.py --suite guards
python3 tools/testing/maven_queue.py --suite i18n
python3 tools/testing/maven_queue.py --suite all --forks 2 --no-roms
python3 tools/testing/maven_queue.py --suite trace
python3 tools/testing/maven_queue.py --suite segment s1/ghz1_completerun
python3 tools/testing/maven_queue.py --suite trace-torture --forks 2 --fill-missing
python3 tools/testing/maven_queue.py -Dmse=off package -Dmaven.test.skip=true
```

- Maven output belongs in this worktree's `target/`. Never share or copy build trees.
- Choose focused `-Dtest=...` checks for bounded changes. For guidance-only changes check links, mirrors, policy and affected examples. Shared or uncertain code changes get `--suite all --forks 2`. It compiles once for the bounded Main Suite, guards and i18n checks. Release qualification has a separate `-Pfull-suite` profile.
- [PR CI](.github/workflows/ci.yml) also checks branch policy and Python tooling on non-draft PRs. `--no-roms` disables queue discovery only. For a ROM-free comparison check environment variables, configured paths and local media too. Verify which tests ran and which skipped.
- Keep tests lean. Exercise production behaviour and avoid getter or mock boilerplate, source-regex mirrors and per-segment wrappers. Use `TestTraceSegmentLocalizer` for independent cartridge segments and `--suite trace` for canonical replays. For [fleet coverage](docs/guide/contributing/trace-replay.md#verifying-the-installed-fleet) use the unfiltered `TestTraceFleetTorture` sweep above. `--fill-missing` adds independent cartridge replays and requires complete coverage. Check the Maven verdict and the sweep summary. Use `python3 tools/testing/summarize_trace_torture.py --inventory` for current fixture counts.
- Attribute a failure by running the same tests on the baseline and comparing identities, assertions and skips. New or worse failures block delivery.
- Never delete worktree lock files, and never edit or build the tree while a test run is active in the same worktree.
- Skip classification uses `tools/testing/release-skip-policy.json`; add skip-policy rules only for verified explicit opt-ins or optional inputs.
- Use Java 25, JUnit 5 and `-Dmse=off`. GL tests run display-free with `-Dopenggf.headless.gl=surfaceless-egl` (injected for queued test goals and rendering suites); window diagnostics need an isolated display, never the shared desktop.
- Report the command, commit, outcome, skips and limits, and read the [measurement hazards](docs/agent-workflow/briefing-trace-rounds.md#measurement-hazards--all-produce-plausible-output). Full procedures: [testing guide](tools/testing/README.md).

## Enforced correction contracts

| Contract | Owner; enforcement |
| --- | --- |
| Headless boot always installs no-device audio, even without synthesis; no fresh-JVM assumption. | `HeadlessGameBoot.installAudioBackend()`; `TestHeadlessAudioOwnership`, ROM `TestHeadlessGameBootAudioIdentity`. |
| Restore caller GL backend, including absent/empty properties, for reused JVMs. | Global `HeadlessStateTeardownExtension`; `TestHeadlessBackendPropertyIsolation`, `TestHeadlessStateTeardownGuard`. |
| New pixel fixtures use shared configured context; raw GLFW debt only shrinks. | `PresentationOffscreenTestContext.openConfigured(...)`; `TestRawGlfwTestSetupGuard` pins bytecode/method-reference callers/counts, rejects both historical fixtures. |
| Puppet/Pose pictures retain native priority/tile occlusion. | `StageplayObjectDraw` batch; ROM/EGL `TestStageplayObjectPriorityRendering`: native/frozen/baked GHZ-loop pixels, non-occluding negative control. |
| Stageplay logical Left/Right; native presentation owns flips/orientation. | Typed `Facing`, strict screenplay, `ObjectVisualFacing`; `TestStageplayFacingGuard`, exhaustive factory-bytecode `TestNativeObjectFacingGuard`, both-direction native pixels. |

## Level test coverage

New zones and acts follow the [zone and act testing standard](docs/guide/contributing/level-test-standard.md) and link their route matrix from the [coverage backlog](docs/status/level-test-coverage.md). Changes to existing levels update the affected obligations and record inherited gaps. Loading a level is not certification.

## ROM and reference setup

[Queued test discovery](tools/testing/rom_inputs.py) checks the worktree root,
then an optional `--rom-dir`, then the main checkout for `.gen` files and a USA
`.chd`. An explicit path overrides discovery for that input. The launcher's
`found` list includes caller choices, so confirm the actual identity and skips.
Never rename, copy, delete or link game media. Leave any [hook-created resource links](docs/agent-workflow/README.md#worktree-resource-link-policy)
unstaged.

| ROM | Test property | CRC32 | SHA-1 |
|---|---|---|---|
| S1 World REV00 | `-Dsonic1.rev00.rom.path=` | `F9394E97` | `6DDB7DE1E17E7F6CDB88927BD906352030DAA194` |
| S1 World REV01 | `-Dsonic1.rom.path=` | `AFE05EEE` | `69E102855D4389C3FD1A8F3DC7D193F8EEE5FE5B` |
| S2 World REV00 | `-Dsonic2.rev00.rom.path=` | `24AB4C3A` | `14DD06FC3AA19A59A818EA1F6DE150C9061B14D4` |
| S2 World REV01 | `-Dsonic2.rom.path=` | `7B905383` | `8BCA5DCEF1AF3E00098666FD892DC1C2A76333F9` |
| Knuckles in Sonic 2 | `-Dkis2.rom.path=` | `2AC1E7C6` | `6CD0537A3AEE0E012BB86D5837DDFF9342595004` |
| S3&K locked-on | `-Ds3k.rom.path=` | `63522553` | `CFBF98C36C776677290A872547AC47C53D2761D6` |
| Sonic CD (USA) CHD v5 | `-Dsoniccd.disc.path=` | `C49A6447` | `2204960425E0F338D038CFC1AC98DE6CB003EEDE` |

The wrapper selects the USA CHD by raw-data SHA-1
`8BCF26F53545DCD560AC9FD8DB91766B977F1EFD` at header offset 0x40.
For [Japanese or European checks](docs/architecture/validation/2026-11-18-sonic-cd-regional-media.md#reproduce),
pass `-Dsoniccd.disc.path=<file.cue or file.chd>`. Leave
`-Dsoniccd.media.root` unset for a single disc. A media root containing
`USA/`, `Europe/` and `Japan/` takes precedence and selects USA for ordinary
tests. The three-disc and CUE-layout checks use that directory structure.
Tests and tools verify the whole disc on open. Only the player can reuse a
recorded check of the same unchanged CHD (`CdPlayerDiscCheck`).

Sonic CD's optional native probes use `-Dsoniccd.native.root` or the
`native` directory beside a configured media root. Keep these recordings
local. The USA disc alone suffices for the committed CD replays.

The disassemblies in `docs/s1disasm`, `docs/s2disasm`, `docs/skdisasm` and
`docs/scddisasm` are optional research references. Initialise only the
submodule you need, for example `git submodule update --init docs/s2disasm`.
Cite a label beside its lines, e.g. `loc_390FA (s2.asm:77149-77163)`.
Use the pinned revision even if the local checkout differs.

To check citations in the instructions and skills, run
`python3 tools/disasm/disasm_citations.py check --strict --verbose AGENTS.md AGENTS_S3K.md .agents/skills`.
Inspect the summary for missing references and verify nearby matches in
the source. The hook checks staged citations. When moving a pin, run
`python3 tools/disasm/disasm_citations.py remap <name> <old> <new> --write`
for that disassembly.

Trace production lives in the optional pinned `tools/tracechaser/` submodule (`git submodule update --init --recursive tools/tracechaser`); follow its guide and BizHawk 2.11 requirement.

## Runtime invariants

1. Load original game assets through the ROM or disc pipeline. Disassemblies are research references only. Keep creator assets within the mod boundary.
2. Shared runtime consumes semantic rules, not game/zone names: `GameRules` for game-wide gates, providers/profiles/registries for narrower differences ([placement](docs/architecture/per-game-rule-placement.md)).
3. Trace fixes model ROM state, generalize to another BK2 and cite owning routines for constants/branches; never key on fixtures, routes, frame indices or fitted measurements.
4. **Trace data is comparison-only by default.** Never hydrate/sync gameplay
   from physics/aux rows mid-run. The approved
   [carried-state contract](docs/architecture/designs/2026-11-03-segment-carried-run-state.md)
   allows `TraceSegmentCarriedStateImport` to import only authorized carried run
   state once, at standalone segment entry. Run-chain continuations keep the
   engine's existing state and never call the import. At a cold S3K
   start-table entry, only a missing inherited camera X fraction may
   come from the PreLevel camera long. Keep the production camera when
   the previous level or recorded load already supplies it.
   `TestTraceSegmentCarriedStateResolution` covers carried-state resolution.

   Only the isolated [dedicated hardware-timing input contract](docs/architecture/designs/2026-07-27-cross-game-hardware-timing-trace-contract.md)
   governs recorded timing input. Authority stays in its timing port/guard.
   It may release only the readiness of a matching, prepared, production-submitted
   ROM-backed job. Timing admission stays within existing ROM loop and interrupt
   semantics. The approved synchronous-initialization extension requires a real
   resumable load. For a matching phase, it may hold or resume an independently
   prepared ROM-backed production continuation and admit observed zero-routine
   interrupt service. It cannot move interrupts across an unproven clock/RNG read.
   The ordinary S3K LevelLoop module-hold kind may defer only the pending
   production module-queue step across a verified zero-routine interrupt.
   The recorded structural phase carries no queue identity or readiness.
   After the ordinary level VInt, the prepared final direct child of a
   pending S3K module may finish first only when adjacent parent and
   child edges on the same row match both jobs, ordinals, fingerprints
   and boundaries. Production must still prepare and retire the parent.
   Timing input supplies no gameplay values, counters or decoder progress.
   The one exception is the Sonic CD stage-load initial-base extension, which
   permits only the observed count of routine-zero interrupts for one matching
   fresh stage load, replacing its live estimate before the first gameplay
   service. The timing port calls no gameplay owners, creates or selects
   no work, uses no physics/aux comparison data and never keys on
   frame/zone/route/game names. Consult the contract for implemented kinds
   and fixtures. Never infer implementation or coverage from scope.
5. V5 (`trace_schema: 5`) alone governs metadata/rows/timing/manifests. Recorder provenance never selects behavior; `lua_script_version` is removed. Commit compressed trace payloads only.
6. Objects use injected `services()`, never `getInstance()`. Gameplay tile edits use `ZoneLayoutMutationPipeline` / `LevelMutationSurface`; editor commands/initial decoders are exempt.
7. Model shipped `FixBugs = 0` / `fixBugs = 0`; comment which conditional branch, why, and fixed-branch differences. The [S2 Sideways exception](docs/status/known-discrepancies.md#s2-sideways-platform-safe-admission-and-owned-child-retirement) omits failed-allocation corruption and cleared/reused-slot cross-writes: preserve bounded Java admission/lifetime, no SST/RAM emulation or relaxed strict rewind/trace checks. It sets no global fixed-bug policy.
8. `mod-api-release-policy.properties` is the sole authority for branch topology, API version/status and published baselines. Surface/version changes update descriptor, `ModApiVersion` and normalized signature pins together: candidate `MAJOR.MINOR`, immutable published `MAJOR.MINOR.PATCH`. Publish only by master promotion. `develop` ships updates to the released line with master's published API unchanged; API additions go to `next`.
9. Creator content uses `ModContext` transactions/fault boundaries; never trust creator-reported owners, allocate numeric mod IDs or use standalone content as ROM fallback. Assets: bounded `ModAssetRoot` + typed `LoadOp`.

## Implementation details that change decisions

- ROM `x_pos`/`y_pos` mean `getCentreX()`/`getCentreY()`; `getX()`/`getY()`/HUD `Pos:` are top-left. Playable native writes: `NativePositionOps`.
- Object `update` receives `V_int_run_count`, not executed-frame count/`Level_frame_counter`; name the ROM clock read.
- Rewind: new objects need [recreation and captured state](docs/guide/contributing/rewind-system.md#ordinary-dynamic-objects-and-constructor-children); persistent managers need registered `RewindSnapshottable` adapters.
- Keep logic in managers, not `Engine.java`; match nearby idioms.
- Read [pitfalls](docs/architecture/implementation-pitfalls.md) (collision/tiles/headless/rewind/audio) and [S3K rules](AGENTS_S3K.md) (half/tables/zones).
- S3K changes keep `TestS3kAiz1SkipHeadless`, `TestSonic3kLevelLoading`, `TestSonic3kBootstrapResolver`, `TestSonic3kDecodingUtils` green.

## Delivery and documentation

Default to PR-based delivery (`stage-to-PR`) unless the user establishes another
flow. Select `develop` or `next` from the targeted release using
`mod-api-release-policy.properties` and the destination's `pom.xml`; do not
hard-code release numbers. With no other target established, use the main
workspace's branch when it is `develop` or `next`. Ask only if the release target
remains ambiguous. Fetch the selected destination and branch from its updated
remote tip, even when the main workspace has another branch checked out.

Never switch the main workspace's branch. Create isolated `.worktrees/`
checkouts with branches named `feature/ai-*` or `bugfix/ai-*` using the cowtree
skill's `git cowtree add` helper. Accept its normal-checkout fallback when
reflinks are unavailable; never hard-link files. Preserve unrelated work and
dirty submodules.

Run the relevant required checks, commit, push the task branch, and create or
update its PR against the selected destination. Routine task-branch updates,
pushes and CI reruns are authorized. Leave the PR open for review unless the
user explicitly authorizes merging (including Full Send). Do not locally merge
into or push the destination in the default flow. Retain the task branch and
worktree while the PR needs them; after merge, clean up only when every change
is accounted for. Direct-to-dev-branch delivery requires explicit opt-in.
Report the PR, tested commit, checks and remaining state.

When several PRs have explicit merge approval for the same destination,
agree the order with one lead. Refresh only the next PR for its final CI
run. Other agents can continue testing and reviewing their changes. Agents
sharing a clone can [coordinate that turn](tools/git/INTEGRATION.md#final-pr-refreshes)
without keeping a process or a build reservation alive.

Install the hooks with `tools/testing/install-hooks.sh` and never use `--no-verify`. Non-master, non-merge commits carry all seven documentation trailers matching the staged files. See the [policy hook](.githooks/validate-policy.sh) and [trailer checklist](docs/agent-workflow/documentation-obligation-checklist.md#trailer--filedir-map-authoritative). A `feat`, `fix` or `perf` touching `src/main/` needs a changelog entry or an inline reason.

End AI-assisted commits with one `Co-authored-by` line per contributing
model, including its name and version. Use `noreply@openai.com` for Codex.
Leave one blank line between the policy trailers and the contiguous co-author
block. Verify every co-author with `git interpret-trailers --parse <message-file>`
on the exact prepared message before committing.

Development prose goes in the `CHANGELOG.<version>.md` named by the branch's `pom.xml` version. The `Changelog: updated` trailer maps only to root `CHANGELOG.md`, the release index. Fold fixes to unreleased features into their existing entry. Use the [staging checklist](docs/agent-workflow/documentation-obligation-checklist.md) for frontier-log, artifact, version and branch obligations, and [release rollover](docs/project/release-rollover.md) for promotions. The README release section changes only when a merge adds or changes a version theme.

Any non-deletion push to GitHub `master` publishes a release; PRs and manual dispatch do not. Never tag first or reuse a version. Use the `release-publishing` skill and [guide](docs/project/release-publishing.md), and confirm the release and downloads.

## Preserving how the work was done

Promote a probe that answered a recurring question or took over an hour to get right, with a header (purpose, inputs, origin) and an index entry. Put lessons in the existing catalogues, and record rejected approaches with their evidence and commits in the dated task artifact. Create no new document types and keep no raw or regenerable output. Details: [preserving methods](docs/agent-workflow/README.md#preserving-how-the-work-was-done).

## Find the owning reference

- Use `orchestrate-blueprint-feature` for broad features with independent workstreams.
- [Skill/doc map](docs/agent-workflow/README.md#find-the-owning-reference): architecture, objects/bosses, disassembly, traces, captures/input, promos, PLC, zones, rendering, UI, mods, gaps/configuration.
- ROM implementation: matching `s1-`, `s2-`, `s3k-` object/boss/disassembly/zone/PLC skills; Sonic CD: `scd-implement-object`, `scd-implement-boss`, `scddisasm-guide`.
- Replay: `s1-trace-replay`, `trace-replay-bug-fixing`, `trace-green-fleet`; footage: `trace-capture`, `gameplay-capture`, `gameplay-highlights`, `promo-direction`.
- Native references: `bizhawk-headless-trace`, `bizhawk-native-reference-capture`, `bk2-input-authoring`; rendering/UI: `headless-rendering`, `ui-design-language`; Android phone: `android-device-control`; creation: `stageplay-authoring`, `mod-authoring`.
