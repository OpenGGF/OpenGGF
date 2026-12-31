# Contributing to OpenGGF

## Make a mod

You can give players a new character without changing the engine. Pick the
smallest project that does what you want.

| Goal | Start here | Try it in play |
| --- | --- | --- |
| Redraw a character in a level you're building | [Sprite Studio](docs/guide/creating/sprite-studio.md#redraw-a-character-or-object) in the editor | Play your level, then share it and play the copy. |
| Share a skin that keeps the original moves | [Draw a pose](docs/modding/quickstarts/playable-skin.md) with the Creator Kit and a PNG editor | Check the new pose, the next frame and the original with the pack off. |
| Add a selectable character with their own moves | [Build a Sonic 2 character](docs/modding/quickstarts/character.md) with a little Java | Change one jump setting and try the same jump again. |

The [creator handbook](docs/modding/index.md) covers levels, art, music and
standalone games. The [MICA and TALON course](docs/modding/guides/original-character/README.md)
takes a new character from a first drawing through abilities, partners and endings.
Share your own work and leave game assets out of your pack.

## Work on the engine

Start with the [development setup](#development-setup) and
[contributor guides](docs/guide/contributing/). OpenGGF reimplements classic
Mega Drive and Genesis games in Java for research and preservation. Check
changes to physics, rendering, timing and audio against the original game.

To add or improve a language without editing Java, see the
[translation guide](docs/guide/contributing/translations.md).

### What To Work On

Good contributions include:

- ROM-accurate object, badnik, boss, level event, palette, PLC, audio, and rendering fixes.
- Tests that make existing behavior easier to verify.
- Trace replay, rewind, and debugging improvements that preserve the engine's native behavior.
- Documentation that helps future contributors understand a real workflow or parity pitfall.

Current priority is completing and validating the stock campaigns, especially Sonic 3 &
Knuckles character routes and finales. Preserve AIZ → HCZ while choosing later-zone work
by current route blockers and trace frontiers. Start with the [roadmap](ROADMAP.md),
[game status](docs/guide/playing/game-status.md), [coverage backlog](docs/status/level-test-coverage.md),
and [trace frontier log](docs/status/trace-frontier-log.md). The per-game object checklists
record implementation coverage, not proof that a complete route matches the ROM.

## Improving Engine Quality

Some engine code is difficult to understand and risky to change. Improving it is a
valuable contribution in its own right. Our priority is to reduce the knowledge
needed to find, understand, change and verify a behavior while preserving ROM
accuracy. The [complexity audit](docs/architecture/audits/2026-11-06-ai-code-climb.md)
contains concrete walkthroughs and historical assessments; its scores apply to the
named tasks and revisions, not to the engine as a whole.

These are areas where we think help will make a meaningful difference:

- **Object lifetime and collision contact:** make admission, offscreen unloading,
  deletion and contact expiry easier to follow. Their distinct lifetimes and
  ordering rules currently require too much cross-reading.
- **Linked-object rewind reconstruction:** clarify ownership and the sequence for
  rebuilding parents, children and their references. Constructor side effects and
  deferred restoration make this especially difficult to change safely.
- **Trace diagnosis and verification:** shorten the route from a failing replay to
  the owning behavior and trustworthy evidence. Reports should make incomplete
  runs and missing prerequisites clear; instructions should agree with the tools.
- **Navigation and readability:** give responsibilities clear names and boundaries,
  simplify dense control flow, and remove obsolete guidance or overlapping paths.
  Moving files or adding another abstraction helps only if it makes a real task
  easier to understand.

A useful first contribution can be a small bug reproduction, a test of an uncovered
lifecycle boundary, or a report of a confusing reading path. Open an
[issue](https://github.com/OpenGGF/OpenGGF/issues) describing what you tried, where
you got stuck and which files or instructions led you there. You do not need to
solve the problem before reporting it.

For a refactor, explain the concrete task it makes easier and the relevant checks
that preserve behavior. Keep changes bounded so reviewers can follow the result.
Passing tests are necessary evidence for runtime changes, but do not by themselves
show that code is easier to maintain. Existing patterns are open to criticism;
please point out when following them would perpetuate the problem.

## Legal And Asset Rules

Do not commit ROM files, ripped sprites, ripped music, screenshots containing copyrighted game art,
or other copyrighted game data. OpenGGF loads runtime data from user-supplied ROMs; contributors
need their own legally obtained ROMs for local testing.

Runtime assets must come from the ROM through the engine's ROM-loading pipeline. Do not add
fallbacks that read gameplay asset bytes from `docs/` disassembly/reference trees. Those files are
for research, labels, and offset discovery only.

The repository is licensed under the GNU General Public License, version 3 only, with the
[OpenGGF Mod Exception](LICENSES/OpenGGF-Mod-Exception.txt). By submitting a contribution, you
agree that your changes are offered under the same terms, including the exception, unless the
maintainers explicitly agree otherwise. Contributions to a part of the repository that carries its
own `LICENSE` file, such as the MIT example mods or the MIT-0 mod starter material, are offered
under that licence.

## Development Setup

[Make your first small change](docs/guide/contributing/dev-setup.md) walks
through Java 25, cloning, hooks, ROM discovery, the build, focused checks and
opening a pull request. See the [architecture guide](docs/guide/contributing/architecture.md)
for source layout and the [testing guide](docs/guide/contributing/testing.md)
for test selection and inputs.

## Accuracy Rules

When porting behavior from a disassembly, cite and model the ROM behavior rather than matching a
single observed symptom.

- Per-game physics differences must be gated by semantic feature flags, usually on
  `PhysicsFeatureSet`. Do not add game-name branches in shared physics code.
- Trace fixes must not branch on zone id/name, route, frame number, or a known failing trace. Model
  the ROM state that drives the branch: object id/routine, status/control bits, frame counter,
  physics profile, event flag, subtype, or data-driven condition.
- Physics and auxiliary trace rows are comparison-only: never hydrate or sync gameplay
  from them. The isolated [hardware-timing input contract](docs/architecture/designs/2026-07-27-cross-game-hardware-timing-trace-contract.md)
  can release matching, already-submitted ROM-backed work; it cannot supply gameplay values.
- ROM `x_pos` / `y_pos` map to `getCentreX()` / `getCentreY()` in the engine. `getX()` / `getY()`
  are top-left sprite bounds.
- Object art, mappings, DPLCs, animation scripts, PLC data, and runtime bytes must be ROM-backed.

For trace work, read [Trace Replay Testing](docs/guide/contributing/trace-replay.md) before making
changes.

## Architecture Rules

Follow the existing provider and service architecture:

- Non-object code should use `GameServices`, explicit dependencies, or providers.
- Object instances should use injected `ObjectServices`; do not call manager singletons from object
  code.
- Do not call `services()` from object constructors unless the class is created through an explicit
  construction-context path.
- Spawn child runtime objects through `spawnChild(...)`, `spawnFreeChild(...)`, or an existing
  lifecycle helper. Direct `ObjectManager.addDynamicObject(...)` is for documented bridge code.
- New object behavior should prefer shared contracts such as `ObjectControlState`,
  `ObjectPlayerQuery`, `ObjectPlayerParticipationPolicy`, `ObjectLifetimeOps`, and canonical
  profiles under `com.openggf.game.profiles.*`.
- Gameplay-path tile edits should route through `ZoneLayoutMutationPipeline` or a
  `LevelMutationSurface`, not direct map writes.
- IDs above the VDP's 11-bit pattern range must render through the virtual pattern ID path.

See:

- [Architecture Deep Dive](docs/guide/contributing/architecture.md)
- [Tutorial: Implement an Object](docs/guide/contributing/tutorial-implement-object.md)
- [Adding Bosses](docs/guide/contributing/adding-bosses.md)
- [Adding Zones](docs/guide/contributing/adding-zones.md)
- [Audio System](docs/guide/contributing/audio-system.md)
- [Rewind System](docs/guide/contributing/rewind-system.md)

## Testing Expectations

All new or updated tests must use JUnit 5 / Jupiter. Do not add JUnit 4 tests, rules, runners, or
`org.junit.*` imports.

Use the narrowest useful verification:

- Unit tests for local logic.
- `HeadlessTestFixture` / headless integration tests for physics, collision, object, and level
  behavior.
- ROM-gated tests with `@RequiresRom` when real ROM data is necessary.
- Trace replay tests for parity-sensitive movement, object timing, spawn timing, collision, and
  route behavior.

When a trace frontier moves, regresses, or a trace sweep is used to choose the next target, update
[`docs/status/trace-frontier-log.md`](docs/status/trace-frontier-log.md) in the same change.

## Branches, Commits, And Documentation

Release maintainers: pushing `master` automatically publishes an OpenGGF release
after validation and builds succeed. Manual dispatch is validation-only; see [Publishing an OpenGGF release](docs/project/release-publishing.md)
for the command, tag ownership, and final checks.

Choose the PR destination from the targeted release. Use `develop` for
ordinary contributions and `next` for work assigned to the later release.
The [worked example](docs/guide/contributing/dev-setup.md#clone-and-choose-a-branch)
shows branch setup and a commit with the seven required trailers.
[Documentation and Branch Policy](docs/guide/contributing/documentation-policy.md)
covers trailer mappings and the versioned changelog.

## Pull Request Checklist

Before opening a PR:

- Update your branch from the chosen PR base if it is stale.
- Confirm no ROM files or copyrighted game assets are staged.
- Run the focused tests for the changed area and include the commands in the PR description.
- Inspect and run the change-based smoke selection for shared physics, lifecycle, rendering,
  audio, rewind, trace or runtime changes, plus affected domain checks. Keep public-release
  full-suite validation separate. Inspect skipped tests and attribute disputed failures by
  matched baseline/current test identity and assertion.
- Update the current development changelog, guide, configuration, discrepancy and trace-frontier
  documentation where required; change the root changelog only when its index/pointer changes.
- Explain ROM citations or parity reasoning for gameplay behavior changes.
- Call out known limitations or intentional discrepancies instead of hiding them in implementation
  details.

Keep PRs focused. Avoid unrelated refactors unless they are necessary to make the requested change
safe and understandable.
