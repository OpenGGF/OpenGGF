# Make a new character for Sonic 2

In this lesson you'll play Sonic 2 as a character who isn't in the original game, then make them
jump much higher. They're only a small chequered square to begin with. Getting the movement
right first means you won't have to redo pages of drawings later.

You need the [creator kit set up](../getting-started.md) and your own Sonic 2 ROM. There's a
little Java, and you'll change one number at a time.

If you want new pictures with the usual moves, try a
[playable skin](playable-skin.md). You can draw it and pack it without Java code.

## 1. Make the starter project

Run this from the unpacked kit folder.

**macOS or Linux**

```sh
sh ./ggfmod init ../my-character --id my-character --kind character --package example.mycharacter
```

**Windows PowerShell**

```powershell
.\ggfmod.ps1 init ../my-character --id my-character --kind character --package example.mycharacter
```

These are the files that matter.

| File | What it's for |
|---|---|
| `src/main/java/example/mycharacter/SampleCharacter.java` | The character's name, speed and jump |
| `src/main/mod/runner.png` | Their picture, which is 8 by 8 pixels for now |
| `src/main/mod/runner-sheet.yaml` | How the picture is divided up and animated |

`Phase3CharacterMod.java` adds the character to the game, and you can leave it alone. The odd
name is left over from the kit's own development.

## 2. Play as them

Build the mod and start the game with it.

**macOS or Linux**

```sh
python3 tools/build_project.py ../my-character
sh ./ggfmod run ../my-character/target/classes
```

**Windows PowerShell**

```powershell
py -3 tools/build_project.py ../my-character
.\ggfmod.ps1 run ../my-character/target/classes
```

If the setup guide appears, use **Locate a game** to pick your Sonic 2 ROM. If Sonic 2 starts by
itself, hold Escape for a second to get to the list of games. Now choose your character.

1. Choose **Sonic 2** in the list, then **Game Setup**.
2. Open **Team**. On the first card, change **Character** to **Phase Runner**.
3. Select each follower and choose **Advanced → Remove** until only Phase Runner remains.
4. Choose **Done**, save any changes in Game Setup, then choose **Start**.

You only have to do that once, because the choice is saved in the kit folder. In Emerald Hill the
little chequered square is you. Run, jump and roll to get a feel for it.

## 3. Make them jump higher

Open `SampleCharacter.java` and find this line.

```java
                .movement(0x10, 0x80, 0x10, 0x500, 0x640)
```

Change the last number to `0x900`.

```java
                .movement(0x10, 0x80, 0x10, 0x500, 0x900)
```

Run both commands again and jump. They should go about twice as high as before.

## What the numbers mean

The five numbers are always in this order.

| Position | Name | What it does | Starter | Sonic in Sonic 2 |
|---|---|---|---|---|
| 1 | Acceleration | How quickly they speed up | `0x10` | `0x0C` |
| 2 | Deceleration | How hard they brake | `0x80` | `0x80` |
| 3 | Friction | How quickly they slow down when you let go | `0x10` | `0x0C` |
| 4 | Top speed | Their fastest normal run | `0x500` | `0x600` |
| 5 | Jump | How fast they leave the ground | `0x640` | `0x680` |

The `0x` means that a number is written in **hexadecimal**, which counts in sixteens. Speeds are
in 256ths of a pixel per frame, and there are 60 frames a second. `0x500` is 1280, which works
out at 5 pixels per frame.

The next line in the file, `.rolling(...)`, does the same job for rolling into a ball.

## Try one experiment

Put the jump back to `0x640` and change the top speed from `0x500` to `0x800`. They now outrun
Sonic on the flat. Notice how much harder it is to stop in time, and then try a bigger
deceleration. Change one number at a time so you always know what caused the difference.

## Checkpoint

You're done when these are all true.

- You can choose Phase Runner in Game Setup and start Emerald Hill with them.
- Your new jump or speed is easy to feel.
- You've picked numbers you like and written them down.

## If something goes wrong

| What you see | What to do |
|---|---|
| Sonic appears instead | Open **Game Setup** and choose Phase Runner again, then save |
| Phase Runner isn't in the list | Check that the build passed, and that you ran the `my-character` folder |
| Nothing has changed | Build before you run. The game only loads a mod when it starts |
| The character flickers against the background | The chequered pattern does that. It goes away when you draw a proper picture |
| Sonic's face is still beside the lives counter | That's expected. The starter doesn't include that picture |

The [troubleshooting guide](../troubleshooting.md) explains any message from the build.

## What the starter leaves out

- There's a single picture for every action, so running, rolling and getting hurt all look alike.
- There's no special move in the air.
- There's no lives icon, title screen picture or super form. The engine shows Sonic's where it
  needs one, and the character can't turn super.

You can add all of those. When you start on the art, add `WALK`, `RUN`, `ROLL` and the others to
the `animations` list in `runner-sheet.yaml`. The engine falls back to
`WAIT` when it has nothing better, so you can draw them one at a time.

## Share it

The finished mod is `my-character/target/my-character-mod.jar`. It contains code, so the engine
asks each player to [trust that exact file](../concepts/trust.md) before it runs. Use your own
drawings, or art you have permission to share, and don't include sprites taken from a ROM. The
[installing guide](../installing-mods.md) is there for your players.

## Where to go next

For a first move, try the [native spindash](../characters.md#native-ground-abilities)
in Sonic 2. The host game decides which moves are available. Sonic 1 keeps
its original rules. For a flying character, read about the
[Tails flight model](../characters.md#tails-archetype-and-flight-extensions)
and follow [the course on moves and partners](../guides/original-character/05-moves-and-duo.md).

- Take a character from first sketch to finished sprites in
  [the original character course](../guides/original-character/README.md). It's the natural next step.
- Give this one a whole game of their own in [the standalone lesson](standalone.md).

These are for looking things up later.

- [Playable characters](../characters.md) covers animations, special moves, super forms, portraits
  and what happens when a piece is missing.
- [Behaviour types](../concepts/character-archetypes.md) explains the `SONIC_ALONE` setting. It
  decides which original character the game treats yours as when it picks a route or a scene.
- The [maintained character sample](../../../src/test/resources/mods/sample-character-src/README.md)
  is a tested version of this starter.
