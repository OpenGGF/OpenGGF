# Make a game of your own

A **standalone** mod is a separate game that runs on the OpenGGF engine. It brings its own
character, level and sound, so nobody needs a ROM to play it. In this lesson you'll change how the
starter game plays and sounds, and find out what it still needs.

**Coming from [Make your first game](../getting-started.md)?** Keep `first-game`.
Its Java files are in `src/main/java/example/firstgame/`. Skip to
[Play it](#2-play-it) and use `first-game` wherever a command says `my-standalone`.

Otherwise [set up the kit](../getting-started.md#tools-and-artifacts) and start here.

## 1. Make the starter project

Run this from the unpacked kit folder.

**macOS or Linux**

```sh
sh ./ggfmod init ../my-standalone --id my-standalone --kind standalone --package example.mystandalone
```

**Windows PowerShell**

```powershell
.\ggfmod.ps1 init ../my-standalone --id my-standalone --kind standalone --package example.mystandalone
```

Look in `src/main/java/example/mystandalone/` for the Java files. If you're
continuing with `first-game`, open `src/main/java/example/firstgame/` instead.

| File | What it's for |
|---|---|
| `SampleStandaloneModule.java` | Describes the game, including its zone, music and rules |
| `SampleCharacter.java` | How the player moves |
| `SampleBadnik.java` | A walking object that doesn't have a picture yet |
| `Phase3StandaloneMod.java` | Loads the files and hands the game to the engine |

## 2. Play it

Turn the volume down before starting. The tiny sample sound loops very quickly.

**macOS or Linux**

```sh
python3 tools/build_project.py ../my-standalone
sh ./ggfmod run ../my-standalone/target/classes
```

**Windows PowerShell**

```powershell
py -3 tools/build_project.py ../my-standalone
.\ggfmod.ps1 run ../my-standalone/target/classes
```

1. If the setup guide appears and you don't have any ROMs, choose **Set up later** and then
   **Skip for now**.
2. If a screen called **Add your games** appears, press Escape. This game doesn't need any.
3. Press Left or Right until you reach **Phase 3 Standalone Sample**, then choose **Start** and
   **New Game**.

You're the small white square standing on the white floor. Move with the arrow keys and jump with
Space. You'll also hear a harsh buzz, which is a tiny sound file looping where the music should be.
You'll replace that sound in [step 4](#4-replace-the-buzz).

## 3. Change the jump

Open `SampleCharacter.java` and find the movement line.

```java
                .movement(0x18, 0x80, 0x18, 0x500, 0x700).build());
```

The last number is the jump. Change `0x700` to `0x900`, then build, run and start a new game. The
square jumps a good deal higher.

The other numbers are acceleration, braking, friction and top speed, in that order.
[The character lesson](character.md#what-the-numbers-mean) explains how to read them.

## 4. Replace the buzz

1. Copy a WAV or Ogg Vorbis file that's yours to use into `src/main/resources/audio/`. Give it a
   simple lower-case name such as `my-song.ogg`.
2. Open `audio-manifest.yaml` in the same folder and find the track whose `id` is `zone-theme`.
3. Change its `assetPath` to `audio/my-song.ogg`.
4. Delete the line `loopEndFrame: 8`. It made the starter repeat the first 8 samples of its sound,
   which is why it buzzed. Without that line, the track plays to the end before it loops.
5. Build, run and start a new game.

Leave the `id` alone. `SampleStandaloneModule.java` asks for `zone-theme` by name, so you can swap
the file behind it without touching any Java. Leave the entry called `hit` alone too. That's a
sound effect.

## Try one experiment

In `SampleCharacter.java`, change the top speed from `0x500` to `0x300`. A slower character makes
the same small level feel larger. Change it back, or keep it if you prefer it.

## Checkpoint

You're done when these are all true.

- The game starts from the engine's list of games without a ROM.
- Your new jump works and your own music plays.
- You know which file controls the player and which one describes the game.

## If something goes wrong

| What you see | What to do |
|---|---|
| The game isn't in the list | Check that the build passed, and that you ran this project's folder |
| **Locate ROM** is the only button | You're on one of the original games. Keep pressing Left or Right |
| An old level or position comes back | Choose **New Game** instead of **Continue** |
| The build says `AUDIO_ASSET_MISSING` | Make `assetPath` match the file name exactly |

The [troubleshooting guide](../troubleshooting.md) has the full list of messages.

## What the starter leaves out

It proves that a game can run with no ROM. It isn't a finished game, and it helps to know what's
missing before you build on it.

- **There's no ending.** The level has no goal, so you can't complete it.
- **The walking object is invisible.** It's in the level, but its drawing method is empty.
- **The names are placeholders.** The list shows the `name` from
  `src/main/resources/META-INF/openggf-mod.yaml`, so change that to rename your game. Leave the
  `id` as it is, because saved games depend on it.
- **It looks very plain.** The player's picture is `src/main/mod/runner.png`, and the level is in
  `src/main/mod/level-source/`.

A standalone game can't borrow the original games' special stages, bonus stages or character
select screen, and other mods can't add things to it. You'd build your own versions of anything
you need.

## Share it

The finished game is `my-standalone/target/my-standalone-mod.jar`. Players still need OpenGGF, but
not a ROM. The game contains code, so they'll be asked to [trust it](../concepts/trust.md). Make
sure all the art, sound and level data is yours to share. Then follow the
[installing guide](../installing-mods.md) on a fresh copy of the engine to see what your players
will see.

Before you share a real game, test starting it, continuing from a save, reaching the ending and
returning to the title.

## Where to go next

- Build a complete small platform game, with a proper level, an enemy and a double jump, in the
  [standalone platformer guide](../guides/standalone-platformer.md).
- If your idea isn't a platform game, use [mod scenes](../guides/mod-scenes.md). They suit card
  games, puzzles and menus.

These are for looking things up later.

- [Standalone games](../standalone-games.md) covers saves, levels, characters and the current limits.
- [Names and ids](../concepts/id-semantics.md) explains what has to stay the same between versions.
- The [maintained standalone sample](../../../src/test/resources/mods/sample-standalone-src/README.md)
  is a tested version of this starter.
