# Will It Run?

**Yes. It runs Doom.**

This mod is the 1993 Doom engine rewritten in Java, playing inside an OpenGGF
mod scene. You bring the game itself: a Doom WAD file, just as you bring your
own Sonic ROMs. **Without a WAD there is nothing to play**, and no Doom data
comes with the mod.

If you have a Sonic ROM set up as well, Doom starts out looking a little
different. See [the Sonic look](#the-sonic-look).

## The WAD you need

Put one of these in the folder OpenGGF runs from, or in its `mods` folder:

| File | Game |
|---|---|
| `doom1.wad` | Doom, shareware: the first episode |
| `doom.wad` or `doomu.wad` | Doom or The Ultimate Doom |
| `doom2.wad` | Doom II |
| `freedoom1.wad`, `freedoom2.wad` | [Freedoom](https://freedoom.github.io), a complete free game |

The mod also looks in the places other Doom ports use: the folders in
`DOOMWADDIR` and `DOOMWADPATH`, `~/.local/share/games/doom` and the shared
`games/doom` folders on Linux. With more than one WAD it asks which to play.
With none it says where to put one, and can look again without a restart.

## Play

With Java 25, from the repository root run

```bash
python3 examples/build_example.py will-it-run --run
```

For a package, omit `--run`. The output is
`target/examples/will-it-run/will-it-run.jar`. Follow the
[mod installation guide](../../docs/modding/installing-mods.md) to enable it in
a matching JVM build. You can also get it from **Mods → Discover**. Once
it is on, start the **Will It Run?** card on the games shelf.

| | Keyboard and mouse | Mega Drive pad | Modern pad adds |
|---|---|---|---|
| Move | **W A S D**, **Up**, **Down** | D-pad | left stick |
| Turn | **Left**, **Right** | D-pad | right stick |
| Step sideways | **A**, **D** | hold **C**, then left or right | left stick |
| Fire | **Ctrl** or the left mouse button | **B** | **RT** |
| Open doors, use switches | **E** or **Space** | **C** | |
| Run | **Shift** | **A** | **LT** |
| Choose a weapon | **1** to **7**, or the wheel | hold **Start**, then left or right | **LB**, **RB** |
| Map | **Tab** | hold **Start**, then up | **Back** |
| Menu | **Escape** | **Start** | |

The pad columns name OpenGGF's own buttons, so your mapping in Settings
applies. In menus, accept with **Enter**, **A**, **C** or **Start** and go back
with **Backspace** or **B**. Hold **Escape** to return to OpenGGF at any time.

Games save in six slots for each WAD, under `saves/mods/will-it-run`. The
options are kept there too. Doom's own volume sliders work on top of OpenGGF's.
The old cheat codes still work.

## The Sonic look

With a Sonic 1, Sonic 2 or Sonic 3 & Knuckles ROM set up in OpenGGF, Doom's
levels are redrawn as zones. Badniks stand in for the monsters, rings and
monitors for the pickups, and you see Sonic from behind where the gun was.
Songs and sound effects come from the ROM too, except the shotgun. That one is
the mod's own: a burst of noise squeezed through the 4-bit DPCM that Mega Drive
drums used, crunch included. The more of the three games you have, the more
zones there are to visit.

Sonic shows his health as Doom's face did. He gets dirtier with every fifth of
it he loses, both in the status bar and in front of you. Below 40 health every
hit shows his own hurt sprite in the bar, and below 20 it stays there.

To see Doom as it was, turn off **Sonic look** in Doom's own **Options** menu.
It changes in the middle of a level, and the choice is remembered.

- Only the pictures and sounds change. The maps, monsters, weapons and rules
  are still Doom's, so you still need a WAD.
- Everything is built in memory from **your own ROMs** while you play. The mod
  contains no art, music or sound from a ROM, and writes none to disk.
- Without a ROM, the option is hidden and Doom looks like Doom.

## How close is it?

The game plays the recorded demos in the shareware WAD and both Freedoom WADs
exactly as the original engine does, on every one of their tics. At the
original 320 by 200 its picture matches too, pixel for pixel. The original here
is [Chocolate Doom](https://www.chocolate-doom.org) 3.1.0, which this code is
translated from.

What is different, on purpose:

- **The picture is wider.** It fills OpenGGF's screen, and movement is smoothed
  between Doom's 35 steps a second. Turn that off with **Smooth motion**.
- **The music is on Mega Drive chips.** Doom wrote for a PC sound card with nine
  two-operator voices or more. The mod arranges each song for the five FM channels,
  three PSG channels and one sample channel of OpenGGF's sound driver. Busy
  passages lose some notes, most of all in Freedoom's songs. A song takes a moment
  to arrange as its level starts. Pausing silences it but doesn't hold its place.
- **Sound effects** are Doom's own, in stereo, through OpenGGF's audio engine.
- **Everything works from a pad.** Questions offer Yes and No instead of asking
  for a key, and an empty save slot suggests the level's name.
- **The original's fixed limits are gone**, along with their crashes. Where it
  read past the end of its own data, this one doesn't.
- **Saved games have their own format.** They keep more than the original's did,
  and can't be exchanged with it.
- **Left out:** multiplayer, add-on WADs, recording demos, screenshots, low
  detail and mouse turning.

Registered Doom, The Ultimate Doom and Doom II have not been tried. Freedoom
uses the same features and stands in for them in the tests.

## How it is put together

Everything except `willitrun.host` is plain Java with no OpenGGF in it.

| Package | What it does | From the original |
|---|---|---|
| `core`, `world`, `info`, `api` | WAD reading, fixed-point numbers, the level's things and tables, and the interfaces between the parts | `m_*`, `w_wad.c`, `info.c` |
| `play` | Monsters, weapons, movement and damage | `p_*` |
| `map`, `game` | Loading levels, doors and lifts, new games, demos and saves | `p_spec.c`, `g_game.c` |
| `render` | Walls, floors, sprites and colours | `r_*` |
| `ui` | Menus, status bar, map, tally and finale | `m_menu.c`, `st_*`, `am_map.c`, `wi_stuff.c`, `f_*` |
| `sound` | Which effects play and where, and the arranging of songs for the sound driver | `s_sound.c`, `i_oplmusic.c` |
| `skin` | The Sonic look, which the game itself never hears about | |
| `host` | The OpenGGF side: the title entry, the pages before the game, input, saves, pictures and sound | |

Things worth copying into a mod of your own:

- [`DoomScene`](src/main/java/willitrun/host/DoomScene.java) draws a full
  screen of its own pixels through a streaming `SceneImage`.
- [`Pace`](src/main/java/willitrun/host/Pace.java) fits 35 steps a second into
  60 or 50 updates.
- [`Arranger`](src/main/java/willitrun/sound/Arranger.java) writes a song for
  OpenGGF's sound driver while the game runs, and
  [`EngineSound`](src/main/java/willitrun/host/EngineSound.java) plays it with
  `SceneAudio.playMusic` and moves effects with `SceneVoice.set`.
- [`Controls`](src/main/java/willitrun/host/Controls.java) joins keyboard,
  mouse, a mapped three-button pad and a modern pad without anything acting
  twice.

`generate_resources.py` packs the engine's own tables (`tools/engine_tables.json`)
into the mod. They come from id's source release, never from a WAD.

To test the engine without OpenGGF, run `examples/will-it-run/tools/core.sh`.
Set `DOOM_WAD` to a WAD to include the demos, saves and every map in it. The
mod's own pages are translated into [all 19 OpenGGF
languages](../../docs/guide/contributing/translations.md#translate-a-mod). The
text inside Doom comes from the WAD and the original engine, and stays English.

## Licence

This mod is under the [GNU General Public License, version 2](LICENSE), or any
later version at your option. **That is unlike the other examples, which are
MIT**: a mod that copies this code has to use the GPL as well. It is derived
from Doom, copyright (C) 1993-1996 id Software, Inc., and Chocolate Doom,
copyright (C) 2005-2014 Simon Howard.

Doom is a trademark of id Software, and Sonic the Hedgehog is a trademark of
Sega. This project is not affiliated with or endorsed by either.
