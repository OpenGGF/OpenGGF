# OpenGGF creator handbook

**[Make your first game](getting-started.md)**. Get a little platform game running, move
the starting point and play your change. You can do it without a ROM or any Java experience.

Already have a mod? [Install it or browse Online mods](installing-mods.md).

OpenGGF uses a source-first and reproducible workflow. Author your files, convert them
with `ggfmod`, validate and package a JAR, then test your own source build with `ggfmod run`
or launch the finished package in an isolated session from **Mods** on the game shelf.
Choose the smallest quickstart that matches your goal; they are ordered by typical
effort. The Mod API includes exclusive fresh-game insertion plus destination-scoped,
launch-only teams, deterministic input filters, and row-only HUD profiles; the
[content-mod reference](content-mods.md#choose-a-fresh-game-destination-and-presentation)
defines their ordering, replay, persistence, width, stock-default, and owner-fault
contracts.

For a specific behavior change, use the [task decision guide](task-recipes.md):
stock-act badniks, scoped movement, gameplay menus, persistent upgrades, native
enemy recipes, and original campaigns. Agents can use the repository
[mod-authoring skill](../../.agents/skills/mod-authoring/SKILL.md) to read only the
relevant recipe and owning source.

Your mod's licence is your choice. The engine is GPL-3.0-only, but the
[OpenGGF Mod Exception](../../LICENSES/OpenGGF-Mod-Exception.txt) lets a mod that
calls, implements or extends engine types be released under any terms, and `ggfmod init`
adds no licence (its output is [MIT-0](../../LICENSES/MIT-0.txt)). Copying engine
code into a mod is not covered by the exception. The example mods are MIT: copy one
as a starting point and keep its `LICENSE` notice with the parts you reuse.

## Native builds vs. the JVM jar

The normal player disables in-process mod discovery and the old Trust and Apply
flow for every package, including data-only packs and first-party mods bundled
with the build such as Time Attack. Opening **Mods** starts a separate isolated
game process using a matching [OS isolation runtime](../../tools/mod-isolation/README.md)
for code mods, data packs and included packages alike. The packaged Java client
needs its separate matching OS runtime beside the JAR, and unqualified platforms
refuse to start mod sessions. Inside an isolated session, direct network access
is unavailable, so Time Attack and other modes that require unrestricted
networking cannot use direct network features in the player. Desktop multiplayer
uses player-owned [controller pairing](installing-mods.md#pair-a-second-controller).
`ggfmod run` and native author qualification builds run unsandboxed with your own
privileges for source code you control.

Default native builds use pinned GraalVM Community 25.4.4.1.1+1.1 runtime class
loading with generated API and service retention. The VM feature is still
experimental: arbitrary reflection, generated code or third-party/JDK facilities
outside the retained contract need execution coverage. The
[native mod feasibility study](../architecture/research/2026-10-08-graalvm-native-mod-feasibility.md)
records the licence assessment, qualification limits and promotion decision.

1. [Music pack](quickstarts/music-pack.md)
2. [Data-only art reskin](quickstarts/reskin.md)
3. [Object or badnik](quickstarts/object.md)
4. [Sonic 2 zone](quickstarts/zone.md)
5. [Playable character](quickstarts/character.md)
6. [Standalone game](quickstarts/standalone.md)
7. [Scene or non-platformer game](guides/mod-scenes.md)
8. [Stageplay directing and cutscenes](../guide/creating/stageplay.md); to play a scene
   in your mod, see [use a scene in a mod](../guide/creating/stageplay-directing.md#use-a-scene-in-a-mod)

## What you can build

Pick something you'd like to see or hear. Each lesson starts with a working project.
You can stop after any one of them.

| I want to… | What I'll use | What I need to play |
| --- | --- | --- |
| [Hear my own tune in Emerald Hill](quickstarts/emerald-hill-music.md) | A WAV or Ogg Vorbis file and a text editor | Sonic 2 |
| [Change the opening music in Angel Island](quickstarts/music-pack.md) | A WAV or Ogg Vorbis recording | Sonic 3 & Knuckles |
| [Preview music and sprite changes](quickstarts/preview.md) | Your project files | No ROM |
| [Redraw one playable pose](quickstarts/playable-skin.md) | A PNG editor and a pose template | A supported cartridge game |
| [Redraw the signpost](quickstarts/reskin.md) | A PNG editor | Sonic 2 |
| [Add an enemy near the start](quickstarts/object.md) | A few lines of Java | Sonic 2 |
| [Make a character jump higher](quickstarts/character.md) | A movement setting | Sonic 2 |
| [Change the layout of a new level](quickstarts/zone.md) | A text file or the level editor | Sonic 2 |
| [Give my game a different jump and music](quickstarts/standalone.md) | The first game's source files | No ROM |
| [Build a checkpoint ambush](quickstarts/hardened-s3k.md) | A complete, more advanced example | Sonic 3 & Knuckles |

For the Sonic lessons, supply your own copy of the game. [Set up the kit once](getting-started.md#tools-and-artifacts)
before you start. If you're unsure where to begin, try music, then the signpost,
then the enemy. You'll learn to replace a file, convert art and finally change behaviour.

## Follow-along guides

- **Make a character.** Start with the [movement lesson](quickstarts/character.md).
  Then [draw, animate and test MICA and TALON](guides/original-character/README.md)
  across three games. You can try the character before drawing a whole sheet.
- **Make a game that fills the screen.** Start with [a scene you control](guides/mod-scenes.md)
  or [follow Flappy Tails from its first screen to a five-zone game](guides/flappy-tails/README.md).
- **Make a level.** Take the [standalone platformer](guides/standalone-platformer.md)
  from a Tiled map to a spring and a patrolling enemy, or connect two Sonic 2 acts
  in [Tide Circuit](guides/two-act-campaign.md).
- **Direct a cutscene.** [Write a Stageplay scene](../guide/creating/stageplay.md),
  then [play it in a mod](../guide/creating/stageplay-directing.md#use-a-scene-in-a-mod).

## Experimental projects

[Edit a mod you found in Discover](guides/discover-examples.md). Open a card
with a **SOURCE** badge to find the project, then copy it from your kit.

[Find an example by the feature you want](guides/example-projects.md), from a pause
menu to a racing ghost or a whole campaign. For the smaller projects built by the
engine's test suite, see the [nine maintained samples](samples/index.md).

## Reference

- **How do I change one thing?** [Recipes for common tasks](task-recipes.md)
  and [what each kind of mod can change](reference.md#choose-a-project).
- **Which file or command do I need?** [Formats, guides and API reference](reference.md)
  and [`ggfmod` commands](ggfmod.md).
- **Something went wrong.** [Find the symptom and try a fix](troubleshooting.md).
- **How do I add switches, choices and sliders?** [Give players mod settings](settings.md).
- **How do I check a catalogue?** [Build and verify a signed catalogue](formats/catalogue.md).
- **Ready to share?** [Test the mod](testing.md) and [check the package and credits](getting-started.md#verify-and-share).

## Native builds vs. the JVM jar

Players can use the normal native package or the Java version of OpenGGF for both code and
data mods. A native package includes its own runtime. Creators use the kit and a JDK to
build mods. [Check the native runtime limits](reference.md#native-builds-vs-the-jvm-jar)
if you use reflection or third-party libraries.
