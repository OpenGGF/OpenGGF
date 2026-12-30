# Robotnik's Mansion

Robotnik has invited Sonic for the night. Something in the cloakroom has
tried on every hat in the house.

The first wing is playable. It contains four rooms, a kitchen workshop, a
two-part boss and seven stickers. This example runs on the published Mod
API 0.8.0. It needs the player's locked-on Sonic 3 & Knuckles game.

## Play

With Java 25 and the game set up in OpenGGF, run this at the repository root.

```sh
python3 examples/build_example.py robotniks-mansion --run
```

To build a JAR for Mod Manager, omit `--run`. The output is
`target/examples/robotniks-mansion/robotniks-mansion.jar`. On Android, use the
[example build](../../android/README.md#build-with-example-mods) and enable
Robotnik's Mansion in Mods.

| Action | Touch or pad | Default keyboard |
| --- | --- | --- |
| Move or lean | Left and Right | Left and Right |
| Shade lamp, heave, search or confirm | A or C | Space |
| Use a door | Up | Up |
| Open the house map between catches | Down | Down |
| Pause | Start or B | Enter or Escape |
| Go back | B | Escape |

Walk towards the eyes. Hold the lamp button to shade the light, then let go
when the guest peeks out. Wait for the gold glint for extra time. Wait too
long and the guest gets to say boo first.

Once the horn catches hold, lean away from the guest. Tap the same button
when the line turns gold. Keep leaning and tap on the next beat. Watch
where the guest lands. The first guest waits while you get the hang of it.

A gold ribbon takes a close startle and quick pulls. Select a guest in the
book for a free rematch, even in the middle of another catch. Once a room lights
up, check the furniture for a sparkle. Each secret has a hint in the book.
The map takes you back to any room you have opened. If you lose all three
rings, Tails puts the kettle on and you can try again.

## Saves

The mod uses its own storage under `mods/robotniks-mansion/`. It writes
`night.sav` after a catch, secret, purchase or change of room. The previous
valid entry goes into `night.bak`. Resume returns to the last safe point
in the room. A broken entry can recover from the spare copy. A newer save
stays untouched until you explicitly choose to start over.

## How it works

- [Tug](src/main/java/mansion/Tug.java) handles a single catch in 60 Hz ticks.
  [House](src/main/java/mansion/House.java) owns the controls, rooms and pages.
- [Journal](src/main/java/mansion/Journal.java) stores stable room names and a
  versioned checkpoint. Doors and brass nuts follow the guests already found.
- [Art](src/main/java/mansion/Art.java) assembles one sheet on scene entry.
  [RoomView](src/main/java/mansion/RoomView.java) cuts the torch beam from
  the lit half of each plate. There is no moving texture to upload.
- [NightWalk](src/test/java/mansion/NightWalk.java) plays through with button
  inputs. [HouseTest](src/test/java/mansion/HouseTest.java) also interrupts a
  catch and exercises damaged, newer and unwritable saves.

## Art and sound

The following original pixel art is by the OpenGGF contributors under
the [MIT licence](LICENSE). Each plate and sprite was drawn on an integer
pixel grid with a custom brush script, using eight levels per colour channel.
Concept pictures were made with OpenAI ImageGen for composition and colour
studies only. No concept pixels are included.

| File in `src/main/resources/art` | Process |
| --- | --- |
| `hall.png`, `cloak.png`, `parlour.png`, `banquet.png` | Built up furniture, curtains, architecture and patterned tiles. Painted moonlight and shadow with separate palette ramps for each light state. |
| `guests.png` | Drew the guests, poses, facial expressions and the lid in 64-pixel cells. |
| `kit.png`, `details.png` | Drew the horn, wheels, coupling, invitation, sparkles, beam stipple, trinkets and catch effects. Aligned the horn to enlarged native hand positions in a local preview. |
| `kitchen.png` | Drew a copper stove, crockery and workbench around a chalk drawing of the horn. |
| `manor.png`, `lettering.png` | Drew the moonlit house, trees and ironwork and lettered the sign from original pixel alphabets. |
| `album.png` | Drew a stitched album, brass clasps and ribbons, then made miniature versions of the rooms for the cutaway map. |

Sonic, Tails, Robotnik, the rings, driver music and sound effects come from
the player's game at run time. OpenGGF supplies the fonts and menu helpers.
The licence for this example covers the original contributions only.
No cartridge art, sound, music or recordings are distributed here.
