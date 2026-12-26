# Creator reference

[Choose a lesson](index.md) · [Find a worked example](guides/example-projects.md) · [Fix a problem](troubleshooting.md)

## Choose a project

A **patch** changes a game the player already has. A **standalone** game provides
its own levels, characters and sound. A **scene** gives your code control of the
whole screen. A scene can still need a ROM if it uses the game's pictures or music.

| What should change? | Read this | Limit to plan around |
| --- | --- | --- |
| A song | [Music packs](music-packs.md) | Use WAV or Ogg Vorbis. Stock streamed sound effects and MP3 are outside this path. |
| An object's appearance | [Reskin lesson](quickstarts/reskin.md) | Keep the original palette indices and every frame used by the object. Playable art has a separate format. |
| An enemy or object in an existing level | [Placement recipes](task-recipes.md) and [content mods](content-mods.md) | Apply edits when the level loads. Editing a live level uses a different path. |
| A playable character | [Characters](characters.md) and [archetypes](concepts/character-archetypes.md) | Start with the movement and collision sensors. Add a full sheet and super form later. |
| Levels or a campaign | [Level editor](../guide/creating/level-editor.md) and [level formats](formats/level-definition.md) | Sonic 1 and 2 use flat v1 levels. S3&K uses the bounded v2 format. Check stock object compatibility. A map alone doesn't include the original zone scripts. |
| A non-platform game or custom menu | [Mod scenes](guides/mod-scenes.md) | Choose what to draw and which inputs to handle. Supply the host ROM for ROM-backed content. |
| A new game using the platform engine | [Standalone games](standalone-games.md) | Bring your own assets. Standalone games don't stack patches or supply bonus stages, special stages or a roster screen. |
| An entry on the game list, timed acts or a ghost | [Title entries and gameplay runs](guides/gameplay-runs.md) | Decide what happens when the run ends and how the player returns to your menu. |
| A temporary rule | [Mutators](guides/mutators.md) | Choose whether it takes effect now or when the next level loads. |

## Find a file or command

| You see… | What it does |
| --- | --- |
| `ggfmod` | [Creates a project, starts one from your Sonic 3 A.I.R. mod, converts art and levels, validates, packages and runs mods](ggfmod.md). |
| `ggfmod catalogue` | [Build and verify a signed local catalogue](formats/catalogue.md) for data mods. |
| `META-INF/openggf-mod.yaml` | [Describes the mod](formats/manifest.md), its version and the games it needs. [IDs and names](concepts/id-semantics.md) explains how two mods can both have a `runner`. |
| `META-INF/openggf-settings.yaml` | [Offer switches, choices and sliders](settings.md). Choose one settings format per mod. |
| `META-INF/openggf-settings.json` | [Offer bindings and preferences in the hub](guides/mod-scenes.md#add-a-page-to-settings). |
| `audio/audio-manifest.yaml` | [Names music and effects](formats/audio-manifest.md). For sequenced music, see [SMPS packages](formats/smps-package.md). |
| `.ggfp` and other converted files | [Baked art formats](formats/baked-containers.md) describe the data the engine reads. Edit your source and convert it again. |
| `level.json` | [Level definitions](formats/level-definition.md) describe the layout, objects and assets for an act. |
| `ggfmod.local.json` | [Optional paths](getting-started.md#optional-local-paths) for tools, games and tests on your machine. Keep these private. |
| `api-docs.jar` | [Open the API reference](getting-started.md#open-the-api-reference) for the exact kit you're using. |

## Add a feature

- **Art.** [Use art from the player's ROM](guides/rom-art-remix.md) or
  [prepare original generated artwork](guides/ai-art.md). Distribute only assets you can share.
- **Controls and menus.** [Name actions players can remap](guides/action-bindings.md).
  Use [creator helpers](guides/creator-helpers.md) for fonts, layout, focus, overlays,
  animation, physics, storage and captured state.
- **Starting a game.** [Choose the first act, team, input rules and HUD](content-mods.md#choose-a-fresh-game-destination-and-presentation).
  See [session controls](content-mods.md#advanced-module-session-controls) for pacing,
  scripted rewind and display options.
- **Testing.** [Use the kit's tests](testing.md), then check graphics in the game and
  try rewind in a full session. [Validation messages](troubleshooting.md) help you
  narrow a problem to a file or setting.
- **Sharing.** Read [what a player trusts](concepts/trust.md) and [what to include](getting-started.md#verify-and-share).
  Give players the [installation guide](installing-mods.md).

## Native builds vs. the JVM jar

Both builds support data-only music and reskins, and load code mods with the same
classloader, checks, trust prompts and handling of mod failures. Native packages
include the bundled mods, including Time Attack, and don't require a separate Java
installation to play. Use a JDK to build your own project.

The default native build uses GraalVM Community 25.4.4.1.1+1.1 with runtime class
loading and a generated list of APIs and services to keep. Test reflection, code
generation and extra libraries on each build you support. The VM feature is
experimental. The [native mod study](../architecture/research/2026-10-08-graalvm-native-mod-feasibility.md)
explains what was tested.

## Working on the engine or an older mod

- [Updating a project built with the candidate SDK](getting-started.md#updating-an-older-project)
- [Maintained sample gallery](samples/index.md) and [the repository's mod-authoring skill](../../.agents/skills/mod-authoring/SKILL.md)
- [Catalogue size tests](tools/scalability.md), [framework audit](../architecture/audits/2026-10-12-mod-author-framework-audit.md),
  [deferred work](BACKLOG.md) and [GUI tooling evaluation](GUI_TOOLING_EVALUATION.md).
  These describe investigations and plans. Check the current kit before relying on a feature.
