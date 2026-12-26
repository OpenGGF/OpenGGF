# Redraw the Sonic 2 signpost

In this lesson you'll swap the signpost at the end of an act for a picture you've edited.
A mod like this is called a **reskin**. The signpost behaves exactly as it did before, and
only its pictures change. You don't need to write any Java.

You need the [creator kit set up](../getting-started.md), your own Sonic 2 ROM and a pixel
art editor that saves PNG files, such as Aseprite, LibreSprite, GIMP or Krita.

## 1. Make the starter project

Run this from the unpacked kit folder.

**macOS or Linux**

```sh
sh ./ggfmod init ../my-reskin --id my-reskin --kind reskin --package example.myreskin
```

**Windows PowerShell**

```powershell
.\ggfmod.ps1 init ../my-reskin --id my-reskin --kind reskin --package example.myreskin
```

## 2. Look at the picture

Open `my-reskin/src/main/mod/sample.png` and zoom in a long way. It's only 48 pixels wide
and 8 pixels high. It holds six little pictures in a row, each 8 by 8 pixels.

Each picture is a **frame**. Games make things move by showing frames one after another,
and the signpost needs all six to spin. The first frame is number 0, so the last one is
number 5.

| Frame | When the signpost shows it |
|---|---|
| 0 | It has stopped, with the Sonic side showing |
| 1 | It has stopped, with the Tails side showing |
| 2 | It's waiting for you to reach it |
| 0 to 5 | It's spinning |

An image that holds several frames like this is called a **sprite sheet**.

## 3. Make one change

Try `sh ./ggfmod preview sprite --project ../my-reskin` from the kit folder.
In PowerShell use `.\ggfmod.ps1` in place of `sh ./ggfmod`. Open the PNG path
it prints and [preview your changes](preview.md) as you save. Check the final
colours in the game.

Fill the whole of frame 2 with red. That's the third square along, from the 17th pixel to
the 24th. Use exactly `#FF0000`, and use the pencil or the fill tool with smoothing turned
off so that no in-between shades creep in. Save over the same file.

In the preview terminal, type `q` and press Enter. Now build the mod and start the game with it.

**macOS or Linux**

```sh
python3 tools/build_project.py ../my-reskin
sh ./ggfmod run ../my-reskin/target/classes
```

**Windows PowerShell**

```powershell
py -3 tools/build_project.py ../my-reskin
.\ggfmod.ps1 run ../my-reskin/target/classes
```

If the setup guide appears, use **Locate a game** to pick your Sonic 2 ROM. If
you land on the list of games, choose **Sonic 2** and **Start**.

Play to the end of Emerald Hill Act 1. In place of the normal signpost you'll find a small
red square, which spins through the other frames when you run past. It looks tiny because
the starter art replaces the whole sign, pole included, with one 8 by 8 square.

## How the swap works

The mod's manifest is `my-reskin/src/main/resources/META-INF/openggf-mod.yaml`. It has this
entry near the end.

```yaml
artOverrides:
  signpost: art/sample.ggfs
```

`signpost` is the engine's name for the original art, which is known as an **art key**.
`art/sample.ggfs` is your picture after the build has converted it to a form the engine can
load quickly. You never edit the `.ggfs` file. Change the PNG and the build makes a new one.

The conversion follows `my-reskin/src/main/mod/sample-sheet.yaml`, which says where each
frame sits in the PNG and which 16 colours the PNG may use.

## Why the colours matter

A Mega Drive sprite gets its colours from a **palette**, a numbered list of 16 colours. The
picture stores the numbers, not the colours themselves. In the game the signpost uses the
level's palette, so colour number 12 in your picture appears as whatever colour number 12 is
in that level.

These colours look the same in your editor and in Emerald Hill, so start with them.

| Colour | Value |
|---|---|
| White | `#FFFFFF` |
| Red | `#FF0000` |
| Amber | `#FFB600` |
| Mid grey | `#929292` |
| Dark grey | `#494949` |

Black, `#000000`, is colour number 0 and is always see-through. The converter ignores your
editor's transparency, so every see-through pixel has to be saved as black.

## Try one experiment

Draw a face, a letter or an arrow in frame 0 with two of the colours above, then rebuild and
finish the act again. That's the frame Sonic's signpost stops on. Leave the other five frames
in place. If you cut the sheet down to one frame, the build may still pass but the sign can
vanish when the game asks for a frame that isn't there.

## Checkpoint

You're done when these are all true.

- The waiting signpost is red.
- It still spins, and it still ends the act.
- The build printed `Validation passed`.

## If something goes wrong

| What you see | What to do |
|---|---|
| `PNG contains colors outside the declared 16-color line` | Your editor has blended two colours. Repaint with exact values and turn off smoothing |
| `PNG dimensions must each be a positive multiple of 8` | Set the image back to 48 by 8 pixels |
| `UNKNOWN_ART_OVERRIDE_KEY` | Put the key back to `signpost`. Spelling and capitals both count |
| Part of the picture is missing | Those pixels are black, so they're see-through. Use dark grey |
| The normal signpost appears | Rebuild, then start the game again. It doesn't reload art while it's running |

## Share it

The finished mod is `my-reskin/target/my-reskin-mod.jar`. It has no code in it, so nobody
will be asked to trust any. Only share art you drew or have permission to use. Pictures copied
out of the original game aren't yours to give away, even if you've edited them. The
[installing guide](../installing-mods.md) is written for the person receiving your mod.

## Where to go next

- [Redraw one playable pose](playable-skin.md) and keep the original movement.
- Put a new enemy in the game in [the object lesson](object.md). That's the first one with Java.
- List the other things you can redraw with `sh ./ggfmod art-keys --game s2`. Each one expects
  its own set of frames, so read the [reskin reference](../content-mods.md#make-a-data-only-art-reskin)
  before you pick one.
- Read about larger frames and the converter's options in the
  [command reference](../ggfmod.md) and the [art file format](../formats/baked-containers.md).
- Compare your manifest with the [maintained reskin sample](../../../src/test/resources/mods/sample-reskin-src/META-INF/openggf-mod.yaml).

To change how a character moves, see [the character lesson](character.md).
