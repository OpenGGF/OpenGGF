# Five ways to make a first mod easier

This work starts on `next` at `1665746369` for the 0.9 development line.
A useful first session ends with a second edit the creator can see or hear,
a package they can give someone else and a way to recover from a mistake.

## December 0.8 integration

The 0.8 candidate takes the five creator workflows from #1108 without
the player and worker changes in #1106. Discover gets its lessons from
verified built-in rows. Settings uses the registered owner list from
#1111. Each mod declares one format. The YAML options and JSON bindings
share the hub tab and keep their original save formats. A mod that ships
both declarations gets a warning and no page, since both can write
`settings.txt`.

The 0.9 player integration below remains on `next`. Its isolated Time Attack
menu only offers solo play. The release workflow packages the worker on
Linux alone. Keep desktop mods and online racing available in 0.8 while
the other packages and multiplayer path are qualified.

## Scope and constraints

Use the [creator kit](../../modding/getting-started.md) from one build for the
whole exercise. Keep existing projects working, including the Sonic 2 music
default. The [December API freeze](../../project/v0.8-mod-api-publication-runbook.md)
still applies. Use the current API, SDK tools and host internals. Leave signature
pins, publication versions and the release candidate alone.

Discover already has a bundled shelf and a signed data catalogue on this base.
[The Marketplace integration](https://github.com/OpenGGF/OpenGGF/pull/1106)
landed on `next` at `f8d0ce11da` with [isolated play](https://github.com/OpenGGF/OpenGGF/pull/1059)
and both signed feeds.
Keep WebZone and Marketplace as the existing online sources. Their installers,
trust decisions, trials, receipts, save ownership and cartridge grants are
independent of the lessons here. Reading a listing must never open an archive,
run creator code, contact a service or grant access. A matching ID from a
different source is insufficient to identify a bundled example.

## Work and acceptance

### 1. Start with Angel Island

**Owner** — Music starter and validation. Extend `ggfmod init --kind music`
with game and track selection. Derive the track list from the same stock data as
validation. Name Angel Island Act 1 in the lesson and the generated readme.
Point a bad stock ID to `audioOverrides` in the main manifest. Report a missing
asset once with a useful path. Explain how to rebuild an older data pack for
a matching kit.

Prove the default still targets Emerald Hill, an explicit Sonic 3 & Knuckles
project targets Angel Island, and bad input can be corrected without starting
again. Package the result under strict validation.

### 2. Hear and see a second edit

**Owner** — Creator preview. Let the author preview local audio and sprite
source, edit it and reload in place. Reuse the production converters and
decoders. Failed or incomplete writes must explain the problem and allow a
retry. Clean up playback, files and any watcher on close. A preview never
loads Java mods, edits installed state or changes the snapshot used by
`ggfmod run`. Keep a headless way to exercise the same reload logic.

Prove a second valid edit changes the samples or pixels. Exercise an invalid
edit followed by recovery and compare the result with the packaging path.
Document what still needs an in-game check.

### 3. Change one playable pose with data

**Owner** — Playable art. Support sparse, validated replacements selected by
game, playable and pose. Keep the original animation, alignment, flips,
priority, collision and untouched frames. Respect the active palette. Derive
templates locally and keep game assets out of source control. Reuse bounded
asset reads and the normal owner, ordering and unload rules. No entrypoint or
code trust is needed for a data-only pack.

Prove that one replacement appears, a neighbouring pose still uses stock art,
and disabling the pack restores the original. Reject invalid indices, unsafe
paths and malformed art before activation. Check the result on a real playable.

### 4. Give ordinary mods standard controls

**Owner** — Settings. Reuse mutator option semantics and host menu controls
for switches, choices and bounded sliders. Make the schema optional and
validate it before use. Keep values in owner-scoped storage. Show when a
change takes effect and support back, reset and save from a controller.
Give one ordinary mod a visible use for a saved setting, with no bespoke menu.

Prove persistence across fresh sessions, isolation of two owners with the
same option key, reset and recovery from malformed values. Preserve existing
mutator behaviour. Design for the game process to own access to the selection's
save, including when it runs in an isolated worker.

### 5. Take a bundled example home from Discover

**Owner** — Discover lessons. Tie a curated set of bundled listings to
matching editable source in the exported kit. For each, give credit, the kit
identity, an exact source location, one edit to make and the build command.
Use the existing export and preserve the licence. Include an approachable
visual or audio edit and a more involved example. A creator must be able to
work offline once they have the matching kit.

Check real listing navigation and the corresponding exported files. Verify
a fresh copy builds after an edit. Unlisted, local and online packages must
not inherit a lesson, even if their IDs match. Retain all existing install
and launch actions.

## What to try

| Priority | First action | Evidence of a successful edit |
| --- | --- | --- |
| Music | [Start Island Song](../../modding/quickstarts/music-pack.md) with `--game s3k` | The recording replaces Act 1 and leaves Act 2 alone. |
| Preview | [Watch the source](../../modding/quickstarts/preview.md) and save a second edit | Playback or the image changes. A broken save keeps the previous result. |
| Art | [Make a pose template](../../modding/quickstarts/playable-skin.md) with `--id first-pose` | The manifest and output directory are ready. Only the selected pose changes in play. |
| Settings | Change the [Hello Scene ring count](../../modding/settings.md) | The next visit uses the saved value. Reset restores six rings. |
| Discover | Open **SOURCE** and [copy the example](../../modding/guides/discover-examples.md) | The edited copy builds independently and includes its licence. |

A data preview reads source files only. An in-game check starts a fresh
development run and can enter a stock act by name. It never replaces code
in a running game. Cartridge templates have blank canvases. Any optional
reference stays outside the package. Disc stages may expose different pose
tables and only matching frames change.

Discover links five existing bundled projects to their corresponding kit
sources. The normal download keeps its three included mods. MICA and TALON
is the starting point for music and art there. The all-mods build adds
Hello Scene, Stageplay Demo, Emerald Remix and Flappy Tails to the lessons.
The guide links to Tide Circuit for a short campaign that is in the kit.
The game reads the listing supplied by the host. A lesson never transfers
permissions from an installed mod to the editable copy.

## Integration order and checks

1. Develop the five areas in parallel with separate file ownership. The lead
   owns shared CLI dispatch, menu message integration, cross-links, release
   notes and combined verification. Run the preview against the music starter
   and a sparse skin. Reconcile settings and Discover with the Marketplace
   changes without pulling unpublished catalogue code into this branch.
2. After edits stop, run focused tests through `tools/testing/maven_queue.py`,
   including the four S3K loading checks. Exercise the shipped creator kit from
   a clean directory, strict packaging, malformed input, and the edited example.
   Check the engine and SDK identities. Use the repository's existing ROMs
   through normal discovery. Report missing inputs separately.
3. Run `python3 tools/testing/maven_queue.py --suite all --forks 2`, the
   relevant Python tooling checks and the documentation checks. Compare any
   failures with the same selection on the starting branch. Record coverage
   limits, including anything only checked headlessly, in the handoff.
4. Open the pull request against `next` and merge once review and CI pass.

## Integrating with the player

After #1106, the player builds Discover from bundled index cards and signed
offers. Only a bundled card can show a lesson. The package actions and
catalogue identity still come from the player. The settings menu belongs
to the game session. Choose **Open game menu** to reach it before play.

The combined tree at `93ad6352c9` dropped the Details shortcut between
player and game. The regression test sends a tap through the session
protocol. The game needs the menu action even when typing is off, so the
player sends a single Details flag while the game menu is open. Only the
pad masks cross a controller pairing.

For a usability follow-up, give new creators a kit and ask them to change one
song and one pose. Record whether they finish unaided, time to first and
second edit, recovery from an invalid input and independent installation of
the result. Automated checks cannot establish those timings.
