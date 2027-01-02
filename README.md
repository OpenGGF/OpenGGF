<h1 align="center">
  <img src="docs/assets/brand/openggf-logo-animated.svg" alt="OpenGGF" width="640">
</h1>

OpenGGF is a free, open-source game engine that plays the classic Sega Mega Drive /
Genesis games *Sonic the Hedgehog*, *Sonic the Hedgehog 2* and *Sonic 3 & Knuckles*.
It is written in Java. You bring your own copies of the games, and OpenGGF does the rest.

> [!NOTE]
> This branch holds version 0.9, still in development. The latest release is
> [OpenGGF 0.8.20270102](https://github.com/OpenGGF/OpenGGF/releases/tag/v0.8.20270102)
> ([release notes](docs/changelog/v0.8-release-summary.md)).
> [Game status](docs/guide/playing/game-status.md) lists what works and what doesn't yet.

> [!IMPORTANT]
> OpenGGF is a fan project with no connection to Sega. Sega has not sponsored,
> approved or endorsed it. Sonic the Hedgehog and all related characters, names and trademarks
> belong to Sega Corporation. This repository contains no game files, art or music.
> You must supply your own legally obtained ROMs.

## How it works

A game cartridge holds two things: the game's data, such as levels, art and music,
and the game's code, the instructions that make Sonic run, jump and collect rings.

An emulator pretends to be a Mega Drive. It runs the original code exactly as the
console did, one instruction at a time.

OpenGGF doesn't do that. We rewrote the code for all three games in Java, by hand.
To make it, we used a combination of strategies:

1. Resources written by the Sonic fan community on the games' physics and mechanics.
2. Emulators and Lua scripts that watch the console's memory and pinpoint exactly
   what changes during gameplay.
3. The disassemblies, which are the games' original code turned back into readable
   form by the fan community, when we need to understand complex behaviour.

You don't need any of these to play. OpenGGF loads the data from your ROM file, the
copy of the cartridge you supply, and runs our code in place of Sega's.

The goal is for OpenGGF to play exactly like the original games, bugs included. To
check, our tests press the same buttons in OpenGGF and in an emulator and compare the
two games frame by frame.

## Why rebuild the games?

Sega wrote each game for one console, one TV picture size and one cartridge that
nobody else would ever change. Because OpenGGF's code is ours, we can change it to do
things the original developers never had to plan for.

- **One engine for all three games.** Sonic 1, Sonic 2 and Sonic 3 & Knuckles run on
  the same engine. They share physics, collision, the camera, water and sound, and
  each game adds its own rules on top. We don't know of another project that runs
  all three this way.
- **The games can borrow from each other.** Play Sonic 1 with Sonic 2's spin dash, or
  use Sonic 3 & Knuckles' save screen in Sonic 2. Knuckles in Sonic 2 is built in.
- **Mods without ROM hacking.** Changing the original games means patching assembly
  code inside the ROM. An OpenGGF mod is ordinary Java code that uses our mod API. Mods
  can add new objects, characters, levels and whole campaigns, or turn the engine into
  a different game. Our example mods include a platform fighter, a farming game, a
  rhythm game and a deck-building game. A mod holds only its own code and loads the
  art and music from the player's ROM, so you can share it without sharing Sega's files.
- **Widescreen.** OpenGGF knows the whole level, not just the part on screen, so it can
  show more of it on a wide display.
- **New tools.** OpenGGF adds a [level editor](docs/guide/creating/level-editor.md),
  [Stageplay](docs/guide/creating/stageplay.md) for making short films with the games'
  characters, live rewind, video capture, and Time Attack with online racing.
- **Code you can read.** The engine is a readable record of how these games work. Its
  comments point to the matching routines in the disassemblies, which makes it useful
  for research and preservation.

## Features

- Sonic 1, Sonic 2 and Sonic 3 & Knuckles, plus Knuckles in Sonic 2.
- Physics, collision, objects and bosses built to match the original games.
- Each game's own music and sound effects, played through emulated Mega Drive sound chips.
- An [experimental Android app](android/README.md) with touch controls.
- Live rewind, with the sound played backwards.
- Widescreen modes, as well as the original 4:3 picture.
- Features borrowed between games.
- Video capture, and recording and playback of your button presses.
- A level editor for all three games, with a [pixel editor](docs/guide/creating/sprite-studio.md) for your own sprites.
- Stageplay, for making short films and cutscenes.
- Mods, from music packs to completely new games.
- The Time Attack example, with ghosts of your best runs and online racing.

[See all features](docs/guide/features.md).

## Getting started

### What you need

- A graphics driver with OpenGL 3.3 core or later on Windows and Linux, or
  OpenGL 4.1 core on macOS. The 0.9 Linux game also supports OpenGL ES 3.0 through EGL.
- Your own game files. The [Sonic CD preview](docs/guide/playing/game-status.md#sonic-cd-development-preview)
  supports discs from Japan, Europe and the USA. Use a lossless CHD on
  Android. Desktop also accepts the CUE sheet with its tracks.

Our cartridge tests use these versions.

| Game | Version | CRC32 | SHA-1 |
|---|---|---|---|
| Sonic the Hedgehog | World, Revision 01 | `AFE05EEE` | `69E102855D4389C3FD1A8F3DC7D193F8EEE5FE5B` |
| Sonic the Hedgehog 2 | World, Revision 01 | `7B905383` | `8BCA5DCEF1AF3E00098666FD892DC1C2A76333F9` |
| Sonic 3 & Knuckles | World, locked-on | `63522553` | `CFBF98C36C776677290A872547AC47C53D2761D6` |

OpenGGF also recognises World REV00 for Sonic 1 and Sonic 2. For automatic
discovery, keep cartridge images directly in the scan folder. Any file name
works as long as it ends in `.gen`, `.bin` or `.md`. The engine checks the
contents. It also accepts
lock-on dumps, and separate Sonic 3 and Sonic & Knuckles ROMs. See
[ROM files](CONFIGURATION.md#rom-files).

### Download a release

1. Download the package for your computer from
   [Releases](https://github.com/OpenGGF/OpenGGF/releases) and extract it to
   a writable folder. If you are upgrading, [back up your settings and saves](docs/guide/playing/getting-started.md)
   before starting the new version.
2. Put your ROMs in that folder or find them from OpenGGF's start screen.
3. For a native package, run `OpenGGF.exe` on Windows, `./OpenGGF` on Linux or
   `OpenGGF.app` on Apple Silicon if the release includes the macOS download.
   These packages don't require a Java install.

For the universal JAR, use Java 25. On macOS run
`java -XstartOnFirstThread -jar OpenGGF-universal.jar`. On Windows or Linux
run `java -jar OpenGGF-universal.jar`. Get more of our mods from **Mods → Discover**
in the game. Mod authors can download the
[Creator Kit](docs/modding/getting-started.md) from the same release.

From 0.9, desktop releases check for updates on launch. Choose **What’s new**
to read the highlights before you download. In **Extras → OpenGGF updates** you can
[change this or check now](docs/guide/playing/getting-started.md#update-openggf).

### Build from source

You need JDK 25, Maven and Python 3 with Pillow to package the example art.

```sh
git clone --branch next https://github.com/OpenGGF/OpenGGF.git
cd OpenGGF
mvn -Dmse=off -Dmaven.test.skip=true package
java -jar target/OpenGGF-0.9.prerelease-jar-with-dependencies.jar
```

On macOS, add `-XstartOnFirstThread` before `-jar`. If you plan to contribute, follow
[dev setup](docs/guide/contributing/dev-setup.md) instead. It also installs the
repository's Git hooks.

[Getting started](docs/guide/playing/getting-started.md) walks through every step,
[controls](docs/guide/playing/controls.md) lists the keys and gamepad buttons, and
[configuration](docs/guide/playing/configuration.md) explains the settings.

## Game status

| Game | Status |
|---|---|
| Sonic the Hedgehog | Playable from start to finish, including bosses, special stages, the ending and credits. |
| Sonic the Hedgehog 2 | Playable from start to finish, including all zones and bosses, special stages, the ending and credits. |
| Sonic 3 & Knuckles | Most of the game is playable as Sonic, Tails and Knuckles, through to the endings. We are still testing every route and fixing differences from the original. |

[Sonic CD](docs/guide/playing/game-status.md#sonic-cd-development-preview)
is available as a development preview.

Playable doesn't mean identical to the original everywhere. The
[game status guide](docs/guide/playing/game-status.md) lists the known gaps, and
[known discrepancies](docs/status/known-discrepancies.md) lists the differences we
made on purpose.

## Engine quality and where we need help

Parts of OpenGGF are low-quality and need substantial improvement. Playable games
and passing tests do not make all of the code clear, maintainable or adequately
tested. Some central classes carry too many responsibilities, and ordinary changes
can require too much knowledge of distant systems and their ordering rules.

Our biggest maintainability concerns include object lifetime and collision contact
state, linked-object reconstruction during rewind, and the path from a failed trace
to a useful diagnosis. Package navigation and overlapping contributor guidance also
make the engine harder to approach. The [code complexity audit](docs/architecture/audits/2026-11-06-ai-code-climb.md)
records concrete contributor tasks and the limits of the cleanup so far.

We welcome help fixing these weaknesses: clearer ownership and control flow, tests
that exercise real behavior, reproducible bug reports, and documentation that makes
a task easier to complete. You do not need to understand the whole engine to help;
reporting where you got lost is useful too. See
[quality improvement contributions](CONTRIBUTING.md#improving-engine-quality) for
starting points. We are responsible for making this code easier to contribute to.

## Documentation

| I want to… | Start here |
|---|---|
| Play | [Getting started](docs/guide/playing/getting-started.md), [controls](docs/guide/playing/controls.md), [configuration](docs/guide/playing/configuration.md), [troubleshooting](docs/guide/playing/troubleshooting.md) |
| Make levels | [Level editor](docs/guide/creating/level-editor.md) |
| Make films and cutscenes | [Stageplay](docs/guide/creating/stageplay.md), [your first film](docs/guide/creating/stageplay-first-film.md) |
| Make mods | [Mod creator handbook](docs/modding/index.md), [installing mods](docs/modding/installing-mods.md) |
| Contribute code | [Make your first small change](docs/guide/contributing/dev-setup.md), [contributing](CONTRIBUTING.md), [architecture](docs/guide/contributing/architecture.md), [testing](docs/guide/contributing/testing.md) |
| Compare the engine with the disassembly | [How the engine reads ROMs](docs/guide/cross-referencing/how-the-engine-reads-roms.md), [68000 primer](docs/guide/cross-referencing/68000-primer.md), [per-game notes](docs/guide/cross-referencing/per-game-notes.md) |

The [user guide](docs/guide/index.md) lists every guide, and
[CONFIGURATION.md](CONFIGURATION.md) lists every setting.

## FAQ

### What does "GGF" stand for?

Gotta Go Fast!

### Is this an emulator?

No. See [how it works](#how-it-works). Sound is the one exception. OpenGGF emulates
the Mega Drive's two sound chips, the YM2612 and the SN76489, and our own version of
each game's sound program plays music through them. For the YM2612 you can choose a
fast version or an accurate one based on Nuked OPN2. [CREDITS.md](CREDITS.md) lists
the projects we learned from, including [libvgm] and [Genesis Plus GX].

The disassemblies we work from are [s1disasm], [s2disasm] and [skdisasm].

[s1disasm]: https://github.com/sonicretro/s1disasm
[s2disasm]: https://github.com/sonicretro/s2disasm
[skdisasm]: https://github.com/sonicretro/skdisasm
[libvgm]: https://github.com/ValleyBell/libvgm
[Genesis Plus GX]: https://github.com/ekeeke/Genesis-Plus-GX

### Where do I get ROMs?

We don't supply ROMs. You must provide your own legally obtained copies. See
[what you need](#what-you-need) for the versions we test.

### Why Java?

We knew Java, and nobody had done it before. Every other Sonic engine like this is
written in C, C++ or C#. OpenGGF shows it can be done in Java, and Java programs run
on Windows, macOS and Linux without a separate build for each. We also offer native
builds for those who prefer them.

### But Java sucks? Why not Rust?

OpenGGF began in 2013, two years before Rust 1.0 came out. Rewriting it now would
take years, and players wouldn't notice the difference. The hard part of this project
is matching the original games exactly, and a new language doesn't help with that.

Java also suits a moddable engine. A Java program can load new code while it runs,
which is how OpenGGF loads mods. Our native packages run without Java installed and
still load those mods, at a small cost in speed.

And modern Java is fast enough to run all three games at full speed.

### What platforms does it run on?

Windows, macOS and Linux. OpenGGF uses OpenGL 4.1 core on macOS.
Windows and Linux also try 4.0 and 3.3 if 4.1 is unavailable. From 0.9, the Linux
game tries OpenGL ES 3.0 through EGL last.
The universal JAR runs on all three platforms, including Intel Macs.
See the [install steps](docs/guide/playing/getting-started.md#install-and-run)
for native packages and launch commands.

The [experimental Android app](android/README.md) needs Android 10 or newer and OpenGL ES 3.0.
It accepts touch, gamepad and keyboard input. Online racing remains desktop-only.

Each release is a snapshot. Security updates for the libraries OpenGGF uses go into
the next version, not into releases already published.

### Will Sega shut this down?

This project contains no copyrighted material. The repository has no ROM data,
sprites, music or other Sega files. OpenGGF is our own code, and players must supply
their own legally obtained ROMs. We have no connection with Sega and make no claim to
any of their intellectual property.

OpenGGF also shows this disclaimer when it starts. Set
`startup.legalDisclaimer: false` in `config.yaml` to turn it off.

### Did you use AI to write this? / This is AI slop!

We have used AI agents at various points, including Claude, Codex and Gemini in many
models and versions. The commit history doesn't hide it, and you'll see
`Co-Authored-By` tags throughout. But the project began in 2013, long before AI coding
assistants existed.

We wrote the core of the engine by hand over many years, before any agent touched the
code. That core is the engine's framework and design, the graphics, the physics and
its fine-grained movement, and the collision system. We built other parts with heavy
AI help under close human supervision. The sound engine in particular was built by
AI and checked against existing sound chip emulators rather than written by hand. We
also used AI for research, and to speed up work on objects, bosses, debugging and
tests. We checked accuracy against the original disassemblies throughout. We review
and test every commit, and fix it where needed.

[You can't prompt your way to ROM accuracy (yet!)](docs/project/ai-journey.md). But we
certainly prompted our way through objects, research and boilerplate code a lot
faster than we could have by hand.

The [development timeline](docs/project/development-timeline.md) tells the same story
in pictures. It shows real builds, bugs and all, from a 2015 prototype with white
boxes for graphics to today, including the sound slowly getting less garbled.

### What licence is OpenGGF under? Do mods have to be GPL?

OpenGGF is under GPL-3.0-only. Mods don't have to be: the [OpenGGF Mod Exception](LICENSES/OpenGGF-Mod-Exception.txt)
lets a mod that doesn't copy engine code take any licence, or none. See [Licence](#licence).

### How can I contribute?

Follow [Make your first small change](docs/guide/contributing/dev-setup.md) from
clone to pull request. For ways to help, see [CONTRIBUTING.md](CONTRIBUTING.md),
the issue tracker, [game status](docs/guide/playing/game-status.md) and the
[coverage backlog](docs/status/level-test-coverage.md) for gaps. Right now our main
goal is finishing and testing the three original games. See the
[0.8 roadmap](docs/project/v0.8-roadmap.md).

## Releases

| Release | Status | Main themes |
|---|---|---|
| 0.9 | In development | The new level editor includes a pixel editor and works in 20 languages. Give sprites actions without code and share a level as one file. Switch between [Original, 3D and Modern](docs/guide/playing/configuration.md#how-do-i-switch-special-stage-displays) in Sonic 2’s half-pipe, Blue Spheres and Sonic CD’s UFO stages. A [separate player](docs/modding/isolated-sessions.md) runs mods in their own restricted process. See the [0.9 changelog](CHANGELOG.0.9.prerelease.md). |
| [0.8.20270102](docs/changelog/v0.8-release-summary.md) | Latest release | Fixes from player reports. Tails no longer costs you your rings in Sonic 1 and Sonic CD. Water reaches both edges of a wide screen, borrowed characters take on each level's underwater colours, and Sonic 1 plays its ending music again. Flying Battery and Sonic CD each lose a crash, rewinding a boss fight no longer leaves you stuck in Casino Night, and Android has debug mode by touch. See the [0.8 changelog](CHANGELOG.0.8.md). |
| [0.8.20261231](docs/changelog/v0.8-release-summary.md) | Released | Fixes from player reports. Eggman reacts in more Sonic 2 boss fights, the last giant robot in Sonic 3 & Knuckles has its explosions and full laser, and Super characters change back before cutscenes. Sonic 1 skips Special Stages you've beaten, and Android has title codes by touch. See the [0.8 changelog](CHANGELOG.0.8.md). |
| [0.8.20261230](docs/changelog/v0.8-release-summary.md) | Released | Sonic 2's special stages look like the original, and all of its credits appear. Fixes from player reports cover crashes and stuck screens in Angel Island and Sonic CD, the end of acts on wide screens, sound after you unplug headphones on Android and much more. Drawing and long recordings take less work. See the [0.8 changelog](CHANGELOG.0.8.md). |
| [0.8.20261229.1](docs/changelog/v0.8-release-summary.md) | Released | More fixes from player reports. Super and Hyper characters keep their rings on spikes in Sonic 1 and Sonic CD, Boss Rush carries on after Super Sonic wins, and Tails and Knuckles get their own signposts and results in Sonic 1 and Sonic CD. See the [0.8 changelog](CHANGELOG.0.8.md). |
| [0.8.20261229](docs/changelog/v0.8-release-summary.md) | Released | Fixes from player reports in all four games. Mica can finish Sonic 1 acts on Android, bosses and rooms line up on wide screens, partners come through the Sky Sanctuary teleporter, and more Sonic 3 & Knuckles ROMs work with our mods. See the [0.8 changelog](CHANGELOG.0.8.md). |
| [0.8.20261228.1](docs/changelog/v0.8-release-summary.md) | Released | The [OpenGGF Marketplace](docs/modding/installing-mods.md): find, get and update our mods in the game under **Mods → Discover**, on Android too. Playable mods have their own cards on the games shelf. Slower Android devices run faster from the first minute. See the [0.8 changelog](CHANGELOG.0.8.md). |
| [0.8.20261228](docs/changelog/v0.8-release-summary.md) | Released | Fixes for crashes in Sonic 3 & Knuckles on the Windows, Linux and Mac downloads, in Boss Rush on Android, and with Super Tails in Sonic 1 and Sonic 2. Sonic 1 and Sonic 2 saves open the act you reached. Larger teams, borrowed characters, bosses and levels have fixes too. See the [0.8 changelog](CHANGELOG.0.8.md). |
| [0.8.20261227.1](docs/changelog/v0.8-release-summary.md) | Released | Fixes for crashes in Sonic 3 & Knuckles Competition and when you leave two-player games. On Android, **Add your games** opens the file picker after a skipped setup, and a mod that fails while you play is switched off on every supported version. See the [0.8 changelog](CHANGELOG.0.8.md). |
| [0.8.20261227](docs/changelog/v0.8-release-summary.md) | Released | Fixes for crashes in Sonic 2, Sonic CD, Slay the Robotnik and the level editor, and for saves and settings that could be lost. Less work per frame on Android, with a lighter setup choice and an optional performance report. Sonic CD draws its goal posts and robot generators in every zone. See the [0.8 changelog](CHANGELOG.0.8.md). |
| [0.8.20261226](docs/changelog/v0.8-release-summary.md) | Released | Fixes for three crashes in 0.8: starting with two partners, going Super in some mods, and clearing Blue Spheres as Sonic. Four Sonic 2 bosses in Boss Rush no longer vanish or crash, and modified Sonic 2 ROMs start again. See the [0.8 changelog](CHANGELOG.0.8.md). |
| [0.8.20261225](docs/changelog/v0.8-release-summary.md) | Released | [Sonic CD preview](docs/guide/playing/game-status.md#sonic-cd-development-preview) from your own USA disc image, the [experimental Android app](android/README.md), improved rewind, Competition racing, translated menus and mods, support for signed data pack catalogues, and the first published Mod API with a downloadable Creator Kit. See the [0.8 changelog](CHANGELOG.0.8.md). |
| [0.7.20261105](docs/changelog/v0.7-release-summary.md) | Released | Most of Sonic 3 & Knuckles playable as Sonic, Tails and Knuckles through to the native endings, as a beta still being tested route by route. Knuckles in Sonic 2, a new start screen, widescreen, smoother frame pacing, the level editor for all three games, Stageplay, a rewind budget and Time Attack with online racing. Mods are included as a preview; the mod interface is published in 0.8. See the [0.7 changelog](CHANGELOG.0.7.md). |
| [0.6.20260917](docs/changelog/v0.6-release-summary.md) | Released | Accurate play through Sonic 3 & Knuckles from Angel Island to Hydrocity, and most of Sonic 1 and 2. More accurate sound, a faster sound chip emulator, continue screens, rewind, and video capture. 0.6.20260917 is 0.6.20260911 with a fix for the native packages. See the [0.6 changelog](CHANGELOG.0.6.md). |
| [0.5.20260411](CHANGELOG.0.5.md) | Released | A rebuilt engine design, more of Sonic 3 & Knuckles, the start of the editor, better graphics and sound, and more tests. |
| [0.4.20260304](CHANGELOG.0.4.md) | Released | More of Sonic 1 and Sonic 2, the first Sonic 3 & Knuckles zone, and better level loading and tools. |
| [0.3.20260206](CHANGELOG.0.3.md) | Released | Support for several games, playable Tails, rewritten physics, and many more objects and bosses. |

[CHANGELOG.md](CHANGELOG.md) lists earlier releases, the
[0.8 roadmap](docs/project/v0.8-roadmap.md) and other release documents.

## Licence

OpenGGF is free software under the [GNU General Public License, version 3 only](LICENSE)
(`GPL-3.0-only`).

Mods do not have to use the GPL. The [OpenGGF Mod Exception](LICENSES/OpenGGF-Mod-Exception.txt)
lets a mod that uses OpenGGF's mod interface, including engine types beyond the
`@ModApi` set, be released under any terms, alone or with OpenGGF, as long as it
doesn't copy engine code. `ggfmod init` adds no licence: what it writes is under
[MIT No Attribution](LICENSES/MIT-0.txt), so a new project is yours to license or not.
The example mods in `examples/`, the Time Attack example in `racing/time-attack/`
and the creator kit's sample campaign are under the [MIT License](examples/hello-scene/LICENSE),
so you can copy and extend their code freely. Each one carries its own `LICENSE`
file, and the creator kit exports it with the source. The one exception is
[Will It Run?](examples/will-it-run/README.md), which is derived from Doom and is under
the [GNU General Public License, version 2 or later](LICENSES/GPL-2.0.txt).

The YM2612 sound code in `src/main/java/com/openggf/audio/synth/nuked/` is a Java port
of [Nuked OPN2](https://github.com/nukeykt/Nuked-OPN2) by Alexey Khokholov (Nuke.YKT).
It stays under the [GNU Lesser General Public License, version 2.1 or later](LICENSES/LGPL-2.1.txt),
and you may take it out and reuse it under that licence on its own. The rest of OpenGGF
uses it as a library; we do not convert it to the GPL. [NOTICE.md](NOTICE.md) records
where that code came from and what we changed. [CREDITS.md](CREDITS.md) lists every
contributor, reference and library. The JAR includes these files under
`META-INF/openggf/`, and release downloads include them next to the program.
