# OpenGGF creator handbook

**[Make your first game](getting-started.md)**. Get a little platform game running, move
the starting point and play your change. You can do it without a ROM or any Java experience.

Already have a mod someone else made? [Install it, update it or switch it off](installing-mods.md).

## What you can build

Pick something you'd like to see or hear. Each lesson starts with a working project.
You can stop after any one of them.

| I want to… | What I'll use | What I need to play |
| --- | --- | --- |
| [Hear my own tune in Emerald Hill](quickstarts/emerald-hill-music.md) | A WAV or Ogg Vorbis file and a text editor | Sonic 2 |
| [Change the opening music in Angel Island](quickstarts/music-pack.md) | A WAV or Ogg Vorbis recording | Sonic 3 & Knuckles |
| [Preview music and sprite changes](quickstarts/preview.md) | Your project files | No ROM |
| [Make a playable skin](quickstarts/playable-skin.md) | A PNG editor and one or more pose templates | A supported cartridge game |
| [Redraw the signpost](quickstarts/reskin.md) | A PNG editor | Sonic 2 |
| [Make a one-button game in 30 minutes](quickstarts/sweet-spot.md) | A little Java | Sonic 2 |
| [Add an enemy near the start](quickstarts/object.md) | A few lines of Java | Sonic 2 |
| [Add a selectable character and change their jump](quickstarts/character.md) | A little Java | Sonic 2 |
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
- **Engine developers:** test mods in a restricted process with the [isolated player](isolated-sessions.md).
- **Something went wrong.** [Find the symptom and try a fix](troubleshooting.md).
- **How do I add switches, choices and sliders?** [Give players mod settings](settings.md).
- **How do I check a catalogue?** [Build and verify a signed catalogue](formats/catalogue.md).
- **Ready to share?** [Test the mod](testing.md) and [check the package and credits](getting-started.md#verify-and-share).

## Native builds vs. the JVM jar

Players can use the normal native package or the Java version of OpenGGF for both code and
data mods. A native package includes its own runtime. Creators use the kit and a JDK to
build mods. [Check the native runtime limits](reference.md#native-builds-vs-the-jvm-jar)
if you use reflection or third-party libraries.
