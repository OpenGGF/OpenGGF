# Put your own enemy in Emerald Hill

In this lesson you'll add a new enemy near the start of Sonic 2. The game's robots are called
**badniks**, and yours will walk back and forth until somebody jumps on it. This is the first
lesson with Java in it, but you'll only change a few lines and they're all given here.

You need the [creator kit set up](../getting-started.md) and your own Sonic 2 ROM.

## 1. Make the starter project

Run this from the unpacked kit folder.

**macOS or Linux**

```sh
sh ./ggfmod init ../my-object --id my-object --kind object --package example.myobject
```

**Windows PowerShell**

```powershell
.\ggfmod.ps1 init ../my-object --id my-object --kind object --package example.myobject
```

You'll use three files.

| File | What it's for |
|---|---|
| `src/main/java/example/myobject/MyObjectMod.java` | Tells the engine what your mod adds |
| `src/main/java/example/myobject/SampleBadnik.java` | Says how the enemy moves, looks and gets hurt |
| `src/main/mod/sample-sheet.yaml` | Describes the enemy's picture, which is `sample.png` beside it |

## 2. Give it a colour you can see

The enemy's picture is an 8 by 8 checkerboard. Open `sample-sheet.yaml` and change the second
line.

```yaml
paletteLine: 0
```

It was `1`. The game keeps four sets of 16 colours, called **palette lines**, and each picture
borrows one. Line 1 turns this enemy a pale blue that's nearly invisible against the Emerald
Hill sea. Line 0 holds Sonic's colours, where the same picture comes out orange.

## 3. Put it in the level

Open `MyObjectMod.java`. The file starts with a list of `import` lines, which name the engine
parts it uses. Add these two to the list.

```java
import com.openggf.level.LevelPlacementPlan;
import java.util.List;
```

Then find the `register` method. Add the code below after the existing `registerZone(...)`
call, just before the method's closing `}`.

```java
        context.registerLevelPlacementPlan(0, new LevelPlacementPlan(
                new LevelPlacementPlan.Bounds(240, 620, 280, 660),
                List.of(),
                List.of(new LevelPlacementPlan.ObjectAddition("sample-badnik", 260, 644, 0, 0))));
```

Here's what each part means.

- The first `0` is the level number. Emerald Hill Act 1 is 0 and Act 2 is 1.
- `Bounds` is a small box around the spot you're changing, given as left, top, right and bottom.
- The empty `List.of()` is the list of original rings to keep inside that box. There aren't any
  here. If you draw a bigger box, every original ring inside it disappears unless you list it.
- `"sample-badnik"` is the name the starter already gave your enemy with `registerObject`.
- `260, 644` is where its centre goes, in pixels from the top left of the level. Sonic starts at
  about `96, 655`.
- The last two zeros are extra settings that this enemy doesn't use.

## 4. Meet your enemy

Build the mod, then start the game with it.

**macOS or Linux**

```sh
python3 tools/build_project.py ../my-object
sh ./ggfmod run ../my-object/target/classes
```

**Windows PowerShell**

```powershell
py -3 tools/build_project.py ../my-object
.\ggfmod.ps1 run ../my-object/target/classes
```

If the setup guide appears, use **Locate a game** to pick your Sonic 2 ROM. If you land on the list
of games, choose **Sonic 2** and **Start**. Begin a one-player game. A small orange square is
drifting about just ahead of Sonic. Jump on it and it's destroyed for 100 points. Walk into it and
it hurts you.

## Why that worked

`registerObject` gives the engine a recipe for making a `SampleBadnik`. The placement plan says
where to make one. The engine then calls the enemy's `updateMovement` method once per frame, 60
times a second, and `appendRenderCommands` whenever it needs drawing.

`SampleBadnik` starts with `extends AbstractBadnikInstance`. That means it builds on the
engine's ready-made badnik, which already knows about being jumped on, hurting the player,
exploding and scoring. You only write the parts that make yours different.

## Try one experiment

Open `SampleBadnik.java` and find this line.

```java
                currentX, xSub, direction * 0x100);
```

Change `0x100` to `0x200`, then build and run again. The enemy moves twice as fast and covers
twice the distance.

Numbers starting with `0x` are written in **hexadecimal**, which counts in sixteens. Mega Drive
games measure speed in 256ths of a pixel, and `0x100` is 256, so that's exactly one pixel per
frame. `0x200` is two.

## Checkpoint

You're done when these are all true.

- The enemy appears near the start of Emerald Hill Act 1 and turns round by itself.
- Jumping on it destroys it, and walking into it hurts you.
- You changed its speed and saw the difference.

## If something goes wrong

| What you see | What to do |
|---|---|
| `cannot find symbol` | Check the spelling, and check that both `import` lines are there |
| `';' expected`, or a similar complaint | Compare your brackets with the example. The error gives the line number |
| The build passes but there's no enemy | Check that the level number is `0`, that you're in Act 1 and that you built before running |
| `Object addition is outside bounds` | The position has to be inside the `Bounds` box. Move both together |
| Rings have vanished | Your `Bounds` box covers them. Make it smaller |

Every other message is in the [troubleshooting guide](../troubleshooting.md).

## What else is in the starter

The project also contains a tiny test zone, which comes after Metropolis Act 3 in the game. You
can ignore it here, and [the zone lesson](zone.md) picks it up. `SampleCharacter.java` is an
unfinished example that isn't connected to anything. Start with
[the character lesson](character.md) if you want a new player.

## Share it

The finished mod is `my-object/target/my-object-mod.jar`. This one contains code, and mod code
can do anything on the computer that the game can do. The engine asks people to review and
**trust** that exact file before it runs, and it asks again if the file changes by a single byte.
Tell people what your mod does, and read [how trust works](../concepts/trust.md) before you ask
for it. The [installing guide](../installing-mods.md) covers their side.

## Rules for bigger objects

These don't matter for today's change. Come back when your enemy starts remembering things or
making other objects.

- Use `services()` to reach the level, camera and sound. It isn't ready inside the constructor.
- Keep anything that changes in ordinary fields on the object, never in `static` ones. The
  rewind feature saves and restores those fields.
- Keep `ModRewindRecreatable` and `recreateForRewind`, so rewind can bring back a destroyed enemy.
- Refer to your enemy from level files by its full name, `my-object:sample-badnik`. The part
  before the colon is your mod's id. [Names and ids](../concepts/id-semantics.md) has the details.

## Where to go next

- Build a place for your enemy to live in [the zone lesson](zone.md).
- Read [adding objects](../content-mods.md#add-an-object) for the full set of rules, and
  [native placements](../content-mods.md#bounded-native-placements) for the limits on plans.
- Replace or reuse an original enemy with the [task recipes](../task-recipes.md#badnik-in-a-stock-act).
- Read the maintained [badnik and zone sample](../../../src/test/resources/mods/sample-mod-src/README.md).
