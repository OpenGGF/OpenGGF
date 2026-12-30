# OpenGGF Roadmap

The [0.9 roadmap](docs/project/v0.9-roadmap.md) starts with making and
sharing a level. It separates the work already on `next` from what still
needs a playthrough and the ideas under consideration. See the
[development changelog](CHANGELOG.0.9.prerelease.md) for changes as they land.

The [0.8 roadmap](docs/project/v0.8-roadmap.md) records the previous release plan.
0.7 shipped as 0.7.20261105, re-scoped: the [0.7 campaign roadmap](docs/project/v0.7-roadmap.md)
milestones it did not meet moved to 0.8 as accepted limitations (see the
[release summary](docs/changelog/v0.7-release-summary.md#known-limitations-and-release-status)).
The [0.8 release](docs/changelog/v0.8-release-summary.md) publishes
Mod API 0.8.0. The [release policy](mod-api-release-policy.properties) keeps
`develop` on 0.8 for updates to that release, and `next` prepares 0.9. The
[0.7 availability matrix](docs/project/v0.7-roadmap.md#feature-availability-during-07)
records what the earlier release included.

## Additions to 0.8

The [experimental Android app](android/README.md) shares the desktop engine.
It supports Android 10 and newer. The [signed catalogue](docs/modding/formats/catalogue.md)
lets a host offer data packs through Discover. Default builds have no catalogue feed.

### Preserve frame delivery under load

- The experimental [live scheduler](docs/architecture/designs/2026-10-31-live-frame-pacing-design.md#automatic-recovery)
  now lets overdue updates share a window picture with both controls on Auto.
  It keeps ordered input, simulation, audio and rewind on each update.
  Video capture and single steps keep individual pictures.
- [Optional interpolation](docs/architecture/designs/2026-10-31-presentation-interpolation-design.md#scheduling)
  yields first and returns after sustained headroom. If updates alone exceed
  the budget, play can still slow down. Host load never sets ROM lag state.
  Check [Android measurements](docs/architecture/validation/performance/2026-12-20-android-frame-pacing.md)
  against physical devices, including act transitions. Display-shader bypass
  stays deferred until constrained GPU measurements show a benefit after
  interpolation has yielded.

The proposal and retrospectives below record planning after `v0.4.20260304`;
their dated measurements and former scope statements are historical.

It is intentionally opinionated:

- Accuracy is more important than raw feature count.
- Shared engine maturity is more important than one-off hacks.
- A smaller number of release themes is better than a wide, vague backlog.

## Historical position after v0.4

OpenGGF has crossed an important threshold:

- Sonic 1 is broadly playable from start to finish.
- Sonic 2 is the most complete game module (122/122 checklist objects, exact CNZ and WFZ
  Tornado traces) and includes ending/credits coverage.
- Sonic 3 & Knuckles has moved from early-game bring-up into near-complete vertical-slice
  stabilization; AIZ, HCZ, CNZ, MGZ, ICZ, MHZ, and LBZ have substantial coverage (about 57% of
  the object checklist, 134 unique ids), while FBZ and the S&K-half zones remain the largest
  content frontier and sit outside release-6 trace scope.
- Game Over / Continue screens are implemented in all three games; remaining
  timing details are tracked in `docs/status/known-bugs.md`.
- The engine now has stronger multi-game architecture, better tests, and a more credible release story than before `v0.4`.

That changes the planning problem. The project no longer needs a catch-all "prove this can work" roadmap. It needs a focused roadmap that turns broad momentum into a smaller number of high-value outcomes.

## Guiding Principles

### 1. Accuracy First

Gameplay, rendering, collision, audio, and event flow should continue to be validated against ROM behavior and disassembly references. "Looks close enough" should not be accepted as a default.

### 2. Shared Systems Before Workarounds

When multiple games need the same kind of capability, prefer improving shared providers, managers, and load pipelines instead of adding more game-specific branching in core flow.

### 3. Vertical Slices Over Shallow Coverage

A smaller number of fully coherent zones, cutscenes, and gameplay flows is more valuable than many partially implemented areas.

### 4. Release Discipline

Each release should have a narrow theme, explicit exit criteria, and documentation that matches reality.

## v0.5 Retrospective (2026-04-11)

### What the roadmap asked for

v0.5 was themed **"S3K Expansion and Shared-System Hardening"** with four priority areas:
S3K zone breadth, S3K runtime resource parity, shared load/lifecycle architecture, and release/CI
hygiene.

### What actually happened

The release became the largest modernization pass since the project was revived. It delivered:

**Delivered against v0.5 goals:**
- AIZ coverage is substantially deeper: AIZ miniboss defeat flow, signpost/results, Blue Ball
  entry/return, AIZ2 Flying Battery bombing sequence, AIZ2 end boss, post-boss capsule/cutscene
  flow, and the AIZ-to-HCZ transition are represented.
- HCZ is no longer just a load/render target: HCZ water rush, conveyor, fan, block, door, water
  skim, HCZ1 miniboss, and HCZ1-to-HCZ2 transition work landed.
- S3K bonus-stage coverage expanded across Gumball, Glowing Sphere/Pachinko, and Slots.
- S3K object/badnik coverage expanded with MegaChopper, Poindexter, Blastoid, Buggernaut, Bubbler,
  TurboSpiker, InvisibleHurtBlockH, CollapsingBridge, and related art/PLC wiring.
- Shared systems hardened significantly: two-tier services, GameRuntime ownership, LevelManager
  decomposition, MutableLevel, common base classes/utilities, trace replay infrastructure, and
  broader singleton lifecycle testing.

**Still incomplete after v0.5:**
- S3K is not yet a full-game path. Non-AIZ/HCZ zones still need object, event, scroll, boss, and
  PLC parity work.
- Bonus stages are active implementations, not pixel-perfect finished systems.
- The level editor foundation exists, but the editor remains a future release goal.

### Assessment

The shared-system hardening goal was exceeded. The S3K expansion goal was partially met for AIZ
depth but missed on zone breadth. The release pulled forward substantial v0.6 editor foundation
and v0.7 gameplay gap work that was not originally planned for v0.5.

---

## Historical 0.6 priorities (updated 2026-08-28)

## v0.6 Theme: S3K Playable Slice Parity and Release Readiness

The v0.6 scope has shifted from broad bring-up to release-grade stabilization of the playable
route slices already opened. The May target of applying shared architecture to S3K route closure
has produced more breadth than originally assumed: AIZ, HCZ, CNZ, MGZ, ICZ, MHZ, and parts of LBZ
now have meaningful object/event/trace coverage, and the project has a segmented S3K complete-run
trace suite. That suite is not green, but it gives the release line concrete frontiers instead of
vague "zone parity" goals.

The highest-value v0.6 work is now to keep the release surface honest: close or document known
trace blockers, keep release/CI guardrails strict, preserve the shared runtime architecture, and
avoid starting wide new zone work unless it directly advances a route slice or release blocker.

### Progress Since the May Roadmap

- S3K route work expanded beyond AIZ -> HCZ into CNZ, MGZ, ICZ, MHZ, and LBZ. Several route-critical
  objects, badniks, events, bosses/minibosses, palette/PLC paths, and scroll handlers now have
  focused tests.
- S3K complete-run trace coverage exists as per-zone trace replay tests, using a single Sonic+Tails
  AIZ -> Doomsday route segmented by zone. Current frontiers are explicit in
  `docs/status/trace-frontier-log.md` rather than hidden as informal blockers.
- The release line gained substantial hardening: trace policy gates, ROM-asset policy checks,
  editor/config/save recovery paths, native/shader packaging validation, branch-policy hooks, and
  architecture ratchets.
- The rewind framework became part of the active release surface rather than a side experiment:
  broad manager/object/level/registry snapshots, live-play rewind, audio/held-rewind fixes, and
  performance measurement now exist. Palette and determinism-audit work remains a near-term risk
  area.
- Data select/save is functionally in place for all three games through S3K-backed presentation and
  cross-game donation; remaining work is visual and parity polish, not core save plumbing.
- The editor is a config-gated experimental overlay with tile editing, undo/redo, persistence,
  and play-test round trips. It has been dormant since 2026-06-12 and is not a 0.6 user-facing
  feature.
- The managed test-session coordinator built mid-cycle was removed after it caused unbounded
  storage growth; builds, tests, guards, and trace evidence run direct Maven in each worktree.
  The lifecycle research continues as the separate v0.8 Actworks ask.
- Trace replay moved to a no-regression policy on 2026-08-26 (`docs/status/trace-scope-release-6.md`):
  release-6 scope is the `-Ptrace-replay` profile ({AIZ, HCZ, MGZ, CNZ, ICZ, LBZ} plus S1/S2
  fixtures); S&K-half zones including FBZ and all Knuckles routes are gated into
  `-Ptrace-replay-r7` and are expected red. A known-red trace may not worsen, and every green
  trace must stay green, but 0.6 no longer waits for the frontier to clear.
- The SMPS playback authenticity programme of 2026-08-21 was withdrawn on 2026-08-27 (commit
  `b4c8fbd8a`) because its fixes produced audible regressions the suite could not detect. It was
  then re-derived piecemeal between 2026-08-28 and 2026-09-04 against emulator-captured
  per-service driver-state and chip write-stream oracles, each a hard assertion, with every engine
  fix citing the driver routine it models ([2026-09-04 audio parity handover](docs/architecture/plans/audio/2026-09-04-audio-parity-handover.md),
  `docs/changelog/v0.6-release-summary.md` Audio). Complete SMPS parity and release listening
  approval remain open; full-game parity is deferred to 0.7.
- Performance work has moved from generic cleanup to measured release work, including rewind/audio
  and rendering hot-path reductions with trace-equivalence checks.

### Primary Goals

- Make the opened S3K route slices reliable enough for a prerelease: AIZ/HCZ first, with CNZ, MGZ,
  ICZ, MHZ, and LBZ work prioritized by trace frontier and route impact.
- Treat complete-run trace frontiers as the main progress ledger for parity work. Move a frontier
  only by modelling ROM state, never by trace, frame, route, or zone carve-outs.
- Keep release-readiness guardrails green: trace policy, ROM-backed asset policy, architecture
  boundaries, editor/config/save resilience, and package validation.
- Use the runtime-owned framework stack where it directly supports the active slice:
  `ZoneRuntimeRegistry`, `PaletteOwnershipRegistry`, `AnimatedTileChannelGraph`,
  `ZoneLayoutMutationPipeline`, `ScrollEffectComposer`, `SpecialRenderEffectRegistry`, and
  `AdvancedRenderModeController`.
- Keep live rewind moving as an opt-in feature; the level editor stays dormant for 0.6, and
  neither outranks S3K route blockers, release gates, or trace determinism.

### Priority Areas

#### 1. S3K Route Slice Stabilization

- Keep AIZ -> HCZ as the primary release slice and continue using HCZ as the first continuation
  slice rather than a partial zone bring-up.
- Stabilize CNZ, MGZ, ICZ, MHZ, and LBZ where current branches/tests already opened the route.
- Defer broad FBZ/LRZ/SOZ/DEZ expansion unless it is needed for the release route or a
  low-risk shared-system fix. FBZ (zone id 4) is explicitly carved out of the release-6 trace
  profile despite sitting in the 0-6 id range.
- Use focused tests and stable-retro visual validation where practical.

#### 2. Trace Frontier Closure

- Use `docs/status/trace-frontier-log.md` as the canonical parity ledger for complete-run and level-select
  trace state.
- Prioritize first-divergence owners that block the opened route slices: sidekick CPU handoff,
  object slot/lifetime order, terrain/ring/hurt handoffs, boss/event transitions, and rewind-visible
  state.
- Keep trace fixes comparison-only. Do not hydrate gameplay state from trace rows in committed test
  or engine code.

#### 3. S3K Route-Impact Object Work

- Prioritize traversal blockers, terrain modifiers, hazards, boss/miniboss support, route-critical
  cutscenes, and high-usage badniks.
- Defer decorative or isolated objects until the target slice is playable.
- Use `S3K_OBJECT_CHECKLIST.md` as input to prioritization, not as the prioritization itself.
- The gaps listed in the June roadmap (AIZ drawbridge, HCZ large fan/block variants, MGZ
  launcher/pulley/boss work, LBZ boss/late-route work) have since landed. Remaining visible gaps
  are the ~43% of S3K checklist rows still unimplemented (mostly
  S&K-half and decorative objects), and the mostly unopened FBZ object set.

#### 4. Data Select and Save System

- S3K data select screen with ROM-accurate rendering, save slots, and team selection — **done**.
- Cross-game donation: S1/S2 can use S3K data select while retaining their own saves — **done**.
- Save persistence with JSON + SHA256 integrity hash — **done**.
- Runtime-generated S1/S2 zone previews and host emerald presentation — **done enough for v0.6**.
- Remaining: native selector mapping art, save-slot visual-state polish, and final emerald display
  parity.

#### 5. Level Editor Prototype (dormant)

- Config-gated editor/playtest loop with tile placement, world-grid navigation, undo/redo,
  persistence, and gameplay round trips exists as an experimental overlay.
- No editor work has landed since 2026-06-12 and none is planned for 0.6. Remaining: editing
  ergonomics, layer workflows, save UX, and S3K overlay compatibility.
- Editor fixes are release-relevant only when they protect teardown, saves, or mutable-level
  isolation. The modding framework the README describes is likewise planned, not started.

#### 6. Rewind and Determinism

- Keep live rewind safe as an opt-in debug/user feature: bounded history, stable object identity,
  audio correctness, and release-equivalent restore behavior.
- Close known rewind state holes that affect active S3K slices, especially palette color mutation
  and zone-event sidecar capture.
- Add or use determinism auditing to identify state missing from the rewind snapshot set; fix by
  modelling owned runtime state, not by replay special cases.

#### 7. S3K Runtime Resource Parity (continued)

- PLC, dynamic art, animated tile, palette, scroll, and render-mode improvements should follow the
  active route slices first.
- Reduce resource-reference warnings when they affect route visuals, gameplay clarity, trace
  determinism, or release packaging.

#### 8. ROM/Disassembly Tooling

- Better authoring and inspection workflows around objects, level data, and PLC data.
- Keep tooling focused on reducing ROM-address, object-table, trace-triage, and asset-intake
  mistakes during active S3K work.

### Suggested Exit Criteria for v0.6

- AIZ -> HCZ can be played as a coherent route slice with required traversal objects, event flow,
  scroll/parallax, animated tiles, palette/PLC state, transitions, and documented trace/visual
  validation status.
- CNZ, MGZ, ICZ, MHZ, and LBZ route blockers opened during v0.6 are either implemented or explicitly
  triaged with trace/frontier evidence.
- Complete-run trace replay status is documented for every included S3K segment, with no hidden
  known failures in release gating.
- The data select and save system is functional for all three games, with S3K as the primary presentation.
- The level editor is documented as a dormant experimental prototype, not a release feature.
- Live rewind is bounded, opt-in, and covered enough that it does not corrupt active gameplay,
  audio, level geometry, palette ownership, or object identity when enabled.
- S3K object coverage is broad enough in the active slices that zones feel playable, not just
  renderable.
- Release-readiness guard suites pass or have explicit, documented, non-hidden deferrals.
  Status at `develop` `2e06eb403` (2026-08-28): `-Pguards` 547/0/0 with no deferrals;
  ordinary suite 14,868 tests with 1 failure and 1 error under repair; `-Ptrace-replay`
  870 tests with the six known-red frontier failures, held under the no-regression policy.
- Trace replay meets the no-regression contract: every green trace stays green and no known-red
  trace worsens on the candidate. Clearing the frontier itself is not a 0.6 exit criterion.

## v0.7 Theme: Complete Stock Campaigns

The [detailed 0.7 roadmap](docs/project/v0.7-roadmap.md) owns the current
post-0.6 release sequence and supersedes older scope suggestions here. Finish and
validate the three stock-game flows first; S3K's late zones, character routes,
finales, outros and four continuous terminal replay chains are the main remaining
implementation work. S1/S2 full-game flows and all delivered added features stay
under regression coverage. Group each route's content, transitions, saves/rewind,
audio handoffs, ending and chain evidence so lifecycle defects surface early.

Localisation and Unicode host text, S1/S2 REV00 recognition/behavior, and the
bounded native S3 Competition host are implemented in the inspected candidate.
Private Time Attack rooms and chat are also implemented; qualification remains
scoped to the existing evidence. The detailed roadmap records their limits and
the separate AIZ1/HCZ1 route pilot and partial parity reporting tools.

Continue screens, fast/accurate FM selection, AIZ2 background level/art/tilemap
preparation and native packaging already landed through 0.6.
Retain them; do not schedule their invention again. Widescreen, modding, racing,
editor and team work have substantial implementations promoted from next into
develop, with candidate/experimental boundaries and remaining release validation.

0.7 does not require a public Mod API freeze or broad new optimization work.
Make narrow shared-policy, loading and audio fixes where campaign evidence
requires them, and keep performance and audio-parity claims tied to measurements.
The [delivered inventory](docs/project/v0.7-roadmap.md#delivered-baseline-and-remaining-work)
distinguishes inherited work, next additions and outstanding scope.

## v0.8 Theme: Graduate Added Features on the Campaign Baseline

The [detailed 0.8 roadmap](docs/project/v0.8-roadmap.md) owns these workstreams:

- Finalize typed policies and qualify the delivered bundled Time Attack/multiplayer
  mod and its menu, lifecycle, overlay and recording hooks. Preserve its current
  experimental native/JVM availability and validate samples/SDK before publishing the API.
- [Extend asynchronous ROM loading](docs/project/v0.8-roadmap.md#milestone-3--extend-asynchronous-rom-loading)
  at measured remaining art/queue bottlenecks, reusing delivered preparation and
  ROM-readiness owners; preserve partial uploads, cancellation and rewind.
- [Live FM switching](docs/project/v0.8-roadmap.md#milestone-4--live-fm-core-switching)
  uses the completed campaign audio lifecycle corpus. Crossfade transparency and
  register-history reconstruction remain hypotheses to validate, not guarantees.
- Qualify delivered modding, editor, widescreen, team and racing support against
  completed routes and declared native/JVM/service boundaries.
- Complete scheduled base-game streamed SFX overrides; the bounded S1 v1 and
  S3K v2 mod-zone adapters are implemented. Native Knuckles-in-Sonic-2 and
  [ROM image normalisation](docs/architecture/designs/2026-09-13-rom-image-normalisation-design.md)
  are also implemented in the candidate. Qualify their documented limits and
  lock-on input tiers; S3K character donation alone does not prove KiS2 parity.
- Continue observed SMPS/chip-parity and listening work with explicit scope and
  evidence. Optional creator/editor expansion remains demand-driven.
- [Optional modern-era enhancements](docs/project/v0.8-roadmap.md#optional-workstream--modern-era-enhancements):
  clean FM output, DAC sample improvements, high-resolution special stages (Blue Sphere first),
  sub-pixel scrolling, art packs, opt-in bug-fix selection, later-game moves as
  mutators, latency measurement and save anywhere. Native stays the default;
  gameplay additions prefer mutator/mod classification.

## v0.8 Tooling Ask: Actworks (historical, outside OpenGGF releases)

Agent worktree and scratch-lifecycle research continues in the public
[`OpenGGF/Actworks`](https://git.openggf.com/OpenGGF/Actworks) project. Slipmat and
the lifecycle tools live there; [cowtree](https://github.com/raiscan/cowtree)
remains its own repository. Neither is an OpenGGF 0.8 release workstream or a
runtime, build, test or contributor-workflow dependency. Any future
reintroduction must prove bounded storage, explicit lifecycle closure and
material benefit before adoption.

## 1.0 Criteria

Version `1.0` should not mean "every object from every game has been implemented."

It should mean:

- Sonic 1, Sonic 2, and Sonic 3 & Knuckles each have a credible full-game path.
- The engine can support long play sessions without major flow-breaking issues.
- Physics, collision, rendering, and audio regressions are heavily covered by automated tests.
- Remaining missing content is mainly content-completion work, not foundational architecture work.
- Contributors can understand the main extension points without reverse-engineering the entire codebase first.

## Explicit Non-Goals for the Near Term

These are all valid ideas, but they should not outrank the current roadmap themes:

- Broad new experimental features that bypass ROM accuracy concerns.
- Large UI rewrites that do not unlock gameplay, tooling, or reliability.
- Expanding many new zones at once without finishing the shared systems they depend on.
- Treating S1/S2 content growth as the main release driver while S3K remains structurally immature.

## Short Version

0.6 establishes the playable-slice and shared-runtime baseline. 0.7 completes
and validates the stock campaigns while preserving existing additions. 0.8
qualifies and publishes those additions against the stable campaign baseline,
with final Mod API design, bundled racing, measured loading extensions and live
FM switching explicitly sequenced. The versioned roadmaps own current scope;
older retrospective measurements above describe their recorded commits only.
