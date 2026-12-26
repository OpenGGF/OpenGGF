# Add a level to Sonic 2

In this lesson you'll walk into a small level that isn't part of the original game, then change
what's in it. Most of the work is in one text file. At the end you'll find out how to draw a
proper level with the engine's editor.

You need the [creator kit set up](../getting-started.md) and your own Sonic 2 ROM. A Sonic 3 &
Knuckles ROM makes testing much quicker, but you can manage without it.

**If you'd rather draw than edit files,** skip to [Draw a level instead](#draw-a-level-instead).
The editor lets you paint a level and play it at once, with no Java at all.

## 1. Make the starter project

Run this from the unpacked kit folder.

**macOS or Linux**

```sh
sh ./ggfmod init ../my-zone --id my-zone --kind zone --package example.myzone
```

**Windows PowerShell**

```powershell
.\ggfmod.ps1 init ../my-zone --id my-zone --kind zone --package example.myzone
```

The level lives in `src/main/mod/level-source/`. `level.json` is a text file that says where
Sonic starts, which music plays and where the enemies are. The `.bin` files hold the shapes and
colours of the ground, and you don't edit those by hand.

## 2. Choose where the level appears

Open `src/main/java/example/myzone/MyZoneMod.java` and find these lines.

```java
        context.registerZone(ModZoneContribution.singleAct("sample-zone",
                new BakedLevelRef("levels/sample/level.json"), "mtz3", null, false));
```

Change `"mtz3"` to `"ehz2"`, and change `false` to `true`.

```java
                new BakedLevelRef("levels/sample/level.json"), "ehz2", null, true));
```

- `"mtz3"` meant that your level came after Metropolis Act 3, which is a long way to play for a
  test. `"ehz2"` puts it straight after Emerald Hill Act 2.
- `true` also makes your level the first one in a new game started from a save screen.

## 3. Walk into your level

Build the mod and start the game with it.

**macOS or Linux**

```sh
python3 tools/build_project.py ../my-zone
sh ./ggfmod run ../my-zone/target/classes
```

**Windows PowerShell**

```powershell
py -3 tools/build_project.py ../my-zone
.\ggfmod.ps1 run ../my-zone/target/classes
```

If the setup guide appears, use **Locate a game** to add your ROMs. Then use whichever route
matches the ROMs you have. If Sonic 2 starts by itself, hold Escape for a second to get to the
list of games.

**With Sonic 3 & Knuckles as well.** Sonic 2 has no save screen of its own, so you'll borrow one.

1. Choose **Sonic 2** in the list, then **Game Setup**.
2. Set **Borrow from** to **Sonic 3&K**, press Escape and choose **Save**.
3. Choose **Start**, begin a one-player game and pick **No Save**.

Your level opens straight away. The engine remembers the setting, so next time you only need step 3.

**With Sonic 2 only.** You'll use the developer shortcuts to hurry through Emerald Hill.

1. Choose **Sonic 2** in the list, then **Game Setup**.
2. Set **Debug tools** to **On**, press Escape and choose **Save**.
3. Start a one-player game. Press Page Up to go to Act 2, then C to jump to the last checkpoint.
4. Beat the boss and finish the act. Your level comes next.

Either way you'll see Sonic on a plain white floor with a black background. A little chequered
enemy is wandering about in front of him. It's very bare, but it's a real level.

## 4. Change what's in it

Open `src/main/mod/level-source/level.json`. The list called `objects` has one entry in it, the
enemy. Add a second one so that the end of the file looks like this.

```json
"objects":[{"placementId":1,"x":96,"y":96,"objectKey":"my-zone:sample-badnik",
"subtype":0,"renderFlags":0,"respawnTracked":false,"rawYWord":96},
{"placementId":2,"x":180,"y":96,"objectKey":"my-zone:sample-badnik",
"subtype":0,"renderFlags":0,"respawnTracked":false,"rawYWord":96}],"rings":[]}
```

Don't miss the comma between the two entries. Build and run again, and there are two enemies.

- `placementId` has to be different for every object in the level.
- `x` and `y` are measured in pixels from the top left. The floor's surface is at `y` 128 and the
  level is 256 pixels wide.
- `rawYWord` stores the height again in the form the original game used. For a plain object like
  this one, keep it the same as `y`.
- `objectKey` is your mod's id, a colon, and the name the enemy was given in `MyZoneMod.java`.

## Try one experiment

Near the top of `level.json`, `"music":{"stockId":129}` asks for the Emerald Hill tune. Change
129 to 140, then build and run again. Your level now has the Chemical Plant music. The mod only
stores the number, so no music from the game ends up in your files.

## Checkpoint

You're done when these are all true.

- You can reach the level from a normal launch of the game.
- It has two enemies, and different music if you tried the experiment.
- You know which file holds the level's settings and which one decides where it appears.

You can't finish this level yet, because the starter has no goal in it. Close the game when
you've looked around.

## If something goes wrong

| What you see | What to do |
|---|---|
| The build complains about `level.json` | Look for a missing comma, quote or bracket near your change |
| The normal Emerald Hill starts instead | That's expected without a save screen. Follow the Sonic 2 only route, or check **Borrow from** |
| The level never appears after Act 2 | Check that `"ehz2"` is spelt exactly like that, then build again |
| The new enemy is missing | Give it its own `placementId`, and keep `x` between 0 and 255 |

Other messages are in the [troubleshooting guide](../troubleshooting.md).

## Draw a level instead

You wouldn't build a whole level out of numbers. The engine has a level editor that uses the
ground and scenery from your own ROM.

1. Start the game and choose **Advanced**, which is called **More** in a narrow window.
2. Choose **Editor projects**, then **New blank level**. Pick Sonic 2 and Emerald Hill.
3. Paint a floor and press **F5** (**Playtest from level start**). Shift and Tab together bring you back.
4. Save the project. The saved `.ogfproject` file is the one you keep and edit.

The [level editor guide](../../guide/creating/level-editor.md) goes through each step with
pictures. When you're ready, there are two ways to turn the level into a mod.

- **Without Java.** Put a goal in the level and choose **Export playable campaign**. The editor
  makes the finished mod for you. A campaign starts from a save screen, so anyone playing a Sonic 2
  one also needs a Sonic 3 & Knuckles ROM to borrow the screen from, as in step 3. See
  [campaigns](../../guide/creating/level-editor.md#campaigns-and-art-import).
- **With this project.** Choose **Export level** and give it a new folder. Copy the exported files
  over the ones in `src/main/mod/level-source/`, then build as usual. Use this if your level needs
  your own enemies or rules.

If you already know the free map editor Tiled, you can
[convert a Tiled map](../ggfmod.md) as well.

**Before you share a level, check where its art came from.** A level drawn with a ROM's scenery
can contain data copied from that ROM, and exporting it doesn't give you the right to pass it on.
Share only art and layouts that are yours to share.

## Share it

The finished mod is `my-zone/target/my-zone-mod.jar`. This project contains code, so people will
be asked to [trust it](../concepts/trust.md). A campaign exported without Java won't need that.
Saved games remember which mod a level came from. If someone removes your mod, their save stays
safe and starts from the beginning of the game instead. The
[installing guide](../installing-mods.md) explains the rest.

## Where to go next

- Make a character to run through it in [the character lesson](character.md).
- Join two levels together in the [two-act campaign guide](../guides/two-act-campaign.md).
- Give your enemy better behaviour with [the object lesson](object.md).

These are for looking things up later.

- [Sonic 2 zones](../content-mods.md#add-a-sonic-2-zone) lists every option for this kind of level.
- [Sonic 3 & Knuckles zones](../content-mods.md#add-a-sonic-3k-zone) use a newer file format with
  its own colour rules, and they don't inherit events from the original zones.
- [Sonic 1 levels](../content-mods.md#add-a-flat-sonic-1-level) are supported as simple, flat
  levels. They can't be slotted between the original zones like this one.
- The [level file format](../formats/level-definition.md) describes every field in `level.json`.
- The [maintained badnik and zone sample](../../../src/test/resources/mods/sample-mod-src/README.md)
  is a tested copy of this starter.
