# OpenGGF features

This page lists what OpenGGF can do, with a link to the guide for each feature. It
covers OpenGGF 0.8.20270102. Items
marked "New in 0.7" aren't in the 0.6 release. Items marked "Experimental" work, but
have limits listed in their guides and may change.

We haven't tested every feature in every game, level and setting yet.
[Game status](playing/game-status.md) says how complete each game is, and the
[coverage backlog](../status/level-test-coverage.md) lists what our tests cover.

- [The games](#the-games)
- [Accuracy](#accuracy)
- [Sound](#sound)
- [Playing](#playing)
- [Display](#display)
- [Recording and capture](#recording-and-capture)
- [Level editor](#level-editor)
- [Stageplay](#stageplay)
- [Mods](#mods)
- [Boss Rush](#boss-rush)
- [Time Attack and multiplayer](#time-attack-and-multiplayer)
- [Tools for developers and researchers](#tools-for-developers-and-researchers)
- [Platforms and builds](#platforms-and-builds)

## The games

OpenGGF plays three cartridge games from ROMs you supply. New in 0.8, you can
also try Sonic CD with your own Japanese, European or USA disc image.

The games share one engine for physics, collision, camera movement, water and
sound. Each game adds its own rules. That lets the games borrow features from
each other and share a mod system. The three cartridge games also share
the [level editor](#level-editor).

| Game | What's there |
|---|---|
| Sonic the Hedgehog | All zones and bosses, special stages, Labyrinth water, ending, credits and demos. Broadly playable from start to finish. |
| Sonic the Hedgehog 2 | All zones and bosses, special stages, Tails, Super Sonic, the original options screen and sound test, ending and credits. Broadly playable from start to finish. |
| Sonic 3 & Knuckles | Both Sonic 3 and Sonic & Knuckles, with routes for Sonic, Tails and Knuckles, Blue Sphere and all three bonus stages, the save screen and the endings. We are still testing every route and fixing differences from the original. |
| [Sonic CD](playing/game-status.md#sonic-cd-development-preview) | Development preview with all seven rounds, time travel and special stages from your disc image. See [disc setup](playing/game-status.md#disc-setup) and [known gaps](playing/game-status.md#known-gaps-2). |

The engine also has these:

- **Knuckles in Sonic 2.** New in 0.7. Choose Knuckles as Sonic 2's main character
  to play a built-in patch with Knuckles' physics, glide, climb and rearranged object
  layouts. It needs a Sonic & Knuckles + Sonic 2 lock-on dump, which is the only
  source of the Knuckles in Sonic 2 data. See [image identity](../../CONFIGURATION.md#image-identity)
  and the [Knuckles in Sonic 2 codes](playing/controls.md#knuckles-in-sonic-2-title-and-sound-test-codes).
- **Sidekicks.** The games' CPU-controlled Tails follows the player, and launch
  settings choose the team.
- **Each game's own screens.** Title screens, level select, title cards, results
  and continue screens all come from the game's own data.

Sonic 2's two-player Competition mode is available: choose 2 PLAYER on the
Sonic 2 title for the game's own split-screen mode, with Sonic on controller 1
and Tails on controller 2, Emerald Hill, Mystic Cave, Casino Night or the
special stage, each player's rings, lives, score and time, and the game's
results screens. Live rewind is off in this mode. See
[known discrepancies](../status/known-discrepancies.md#s2-competition-split-screen-native-lag-and-rewind-scope)
for how the split screen differs from the original.

## Accuracy

OpenGGF isn't an emulator. It loads levels, art and music from your ROM, but runs
our own Java version of the game code. The README explains
[how it works](../../README.md#how-it-works). The goal is to play exactly like the
original games.

- **Built from the original code.** We rewrote physics, collision, objects and
  bosses from the fan community's disassemblies of the original code:
  [s1disasm](https://github.com/sonicretro/s1disasm),
  [s2disasm](https://github.com/sonicretro/s2disasm) and
  [skdisasm](https://github.com/sonicretro/skdisasm). Comments in our code point to
  the matching original routines.
- **Original bugs stay in.** The engine plays like the shipped games, bugs included.
  [Known discrepancies](../status/known-discrepancies.md) and
  [S3K discrepancies](../S3K_KNOWN_DISCREPANCIES.md) list the differences we made on purpose.
- **Tests compare every frame.** Our trace tests take button presses recorded in the
  BizHawk emulator, play them in OpenGGF, and compare the two games on every frame.
  See [trace replay testing](contributing/trace-replay.md) and the
  [trace frontier log](../status/trace-frontier-log.md).

## Sound

- **Each game's own sound program.** Each game had its own program for playing music
  and sound effects. OpenGGF has its own version of all three, rebuilt from the ROMs.
- **Emulated sound chips.** Sound is the one part OpenGGF emulates. It emulates the
  Mega Drive's two sound chips, the YM2612 and the SN76489. The `audio.fmCore`
  setting chooses between the default fast YM2612 and an accurate one based on
  Nuked OPN2.
- **Sound tests.** Tests compare music, sound effects and fades with the original
  games. The [audio frontier log](../status/audio-frontier-log.md) lists the open gaps.

See the [audio system guide](contributing/audio-system.md).

## Playing

- **Game hub.** New in 0.7. The hub shows a shelf of game cards with each game's
  animated title logo. Pick a game, check what Start will launch, and open Game
  Setup, Playback, Mods, Settings or Extras with a keyboard, controller or mouse.
  Pausing a game shrinks its picture into a card you can resume.
  See [getting started](playing/getting-started.md#first-launch).
- **Game Setup and Settings.** New in 0.7. Game Setup holds per-game choices for
  players, screen shape, rewind, borrowed features and debug tools. Settings holds
  the choices for all games. Both save to `config.yaml`. See
  [configuration](playing/configuration.md).
- **ROM discovery.** Put ROMs in a folder and the engine identifies them by their
  contents. It also accepts lock-on dumps, and separate Sonic 3 and Sonic & Knuckles
  images. See [ROM files](../../CONFIGURATION.md#rom-files).
- **Live rewind.** Hold a key to rewind gameplay, and the sound plays backwards.
  See [how to enable live rewind](playing/configuration.md#how-do-i-enable-live-rewind).
- **Borrowing between games.** One game can lend features to another. Sonic 2 can
  give Sonic 1 its character art, spin dash and sound effects. Sonic 3 & Knuckles can
  give Sonic 1 and Sonic 2 its save screen, and lending its character art is
  experimental.
  Choose **Borrow from** in Game Setup for a preset. **Team** lets each
  player take their character from a different game. See [cross-game
  features](playing/configuration.md#how-do-i-enable-cross-game-features).
- **Controls.** Keyboard and standard gamepads both work. You can rebind keys,
  including chords such as `Ctrl+Shift+O`. See [controls](playing/controls.md).
- **NTSC or PAL timing.** See [NTSC and PAL](playing/configuration.md#how-do-i-switch-between-ntsc-and-pal).
- **Debug tools.** Overlays show sensors, hitboxes, camera bounds and objects. There
  is also an art viewer, frame stepping, zone and act skipping, and each game's own
  debug mode. See [controls](playing/controls.md#debug-overlays).

## Display

- **Display pacing.** With FPS and pacing both on Auto, one picture can
  cover several updates after a delay. Exact uses the system clock.
  See [display timing](playing/configuration.md#how-do-i-switch-between-ntsc-and-pal).

- **Special stages.** In 0.9, try a glass half-pipe in Sonic 2, a globe of
  cut glass in Blue Spheres or reflective pools in Sonic CD. You can
  [switch displays](playing/configuration.md#how-do-i-switch-special-stage-displays)
  while paused to compare the same scene. **Original** is the default.
- **Widescreen.** New in 0.7. The original games are 320 pixels wide. OpenGGF
  supports 352 and 400 pixel wide modes, and wider modes of 528 and 800 pixels are
  experimental. Our accuracy tests still use the original 320 pixel picture. See
  [wider display aspect](playing/configuration.md#how-do-i-use-a-wider-display-aspect).
- **Object capacity.** Widescreen EDGE can keep more objects active when the
  native slots fill. At 4:3 and in widescreen NATIVE the default is the ROM limit,
  unless a mutator such as full-inventory Ringfall needs more slots. You can
  choose the capacity for ordinary play in [object slot settings](../../CONFIGURATION.md#object-slots).
- **Window modes.** Choose windowed, borderless or fullscreen, with whole-number or
  fit scaling.
- **Colour profiles.** Choose raw RGB, a Mega Drive analog ramp or soft NTSC, plus a
  limited-range option. See [less bright colours](playing/configuration.md#how-do-i-make-colors-less-bright).
- **Your own display shaders.** The engine loads shaders from a `shaders/` folder, and
  you can switch between them in game. See the
  [display shader library](../../CONFIGURATION.md#display-shader-library).

## Recording and capture

- **Live recording.** Press `Shift+O` to record the game view to a lossless video
  file with FFV1 video and FLAC audio. Recordings include rewinds. You can also take
  screenshots. See [capture](../../CONFIGURATION.md#capture).
- **Input recordings.** Hold `Shift+F9` for a second during a level. The level
  restarts and OpenGGF records your input from the start.
  Record is F9 by default (`debug.recording.recordKey`). Press it alone to stop.
  Select the game and choose **Playback** on the hub to replay your input
  with fast-forward and desync checks.
- **Offline capture tools.** These tools render a gameplay section or a trace replay
  to video without opening a window. See the `gameplay-capture` and `trace-capture`
  skills in `.agents/skills/`.

## Level editor

Experimental. Build playable levels for Sonic 1, Sonic 2 and Sonic 3 & Knuckles from
the art in your own ROMs. Pick a starting point, draw ground that joins up by itself,
place objects, rings and ready-made pieces, and play the result straight away. Recovery
copies protect work you haven't saved.

Draw your own animated sprites in the [Sprite Studio](creating/sprite-studio.md) and
choose what they do without writing code. You can also redraw the games' characters
and objects, and paint new ground. Share a level as one file that a friend drops on
the window to play. The editor works with a mouse and keyboard or a controller.

It does not edit the games' scripted events and bosses. See the
[level editor guide](creating/level-editor.md). When you install the optional
desktop app [OpenGGF Editor](https://github.com/OpenGGF/OpenGGF-Editor), it replaces
the built-in editor interface.

## Stageplay

New in 0.7. Experimental. Stageplay makes short films and cutscenes with the games'
characters.

![Day Off, a short film made with Stageplay: Sonic 1's Motobug says "Thirty-five years" on a Green Hill ledge.](creating/images/stageplay/day-off-motobug.png)

Cast Sonic, Tails, Knuckles and the games' badniks, animals and bosses, and put them
in any level. Then direct them. You choose where they go, when they jump, what they
say, where the camera looks and what music plays. Characters move with the games' own
physics, and the Genesis sound chip voices their dialogue. You can direct a scene in
the engine by pressing `F4` in the level editor, in OpenGGF Editor, or as a text
screenplay. Export the scene as a lossless film, or play it as a cutscene in a mod.

Start with [the Stageplay guide](creating/stageplay.md) and
[your first film](creating/stageplay-first-film.md), or read
[how Day Off was made](creating/stageplay-day-off.md).

## Mods

OpenGGF 0.8 includes the first published Mod API, version 0.8.0. If you built
a mod against the 0.7 candidate, rebuild it with the 0.8 Creator Kit.

To change the original games, people patch assembly code inside the ROM. An OpenGGF
mod is ordinary Java code instead. It holds only its own code and data, and loads the
art and music from the player's ROM, so you can share it without sharing Sega's files.

- **Mod Manager.** The hub's Mod Manager installs, orders, enables and disables mods.
  It asks you to trust a mod before running its code.
- **What mods can do.** Mods can replace music, reskin objects, add objects,
  characters, zones and whole campaigns, edit stock levels, or replace the whole
  screen with a different game that still uses the ROM's art and music.
- **[Discover](playing/getting-started.md#get-mods).** Get our mods inside the game, on
  desktop and Android. Downloads start switched off. A **SOURCE** badge shows where
  to find an example in the Creator Kit.
- **[Settings → Mods](../modding/settings.md).** An enabled mod can provide
  preferences and controller bindings in the hub.
- **The [`ggfmod` tool](../modding/ggfmod.md).** Preview, convert, check and package mods.
- **Builds.** Every download includes Time Attack, Boss Rush and MICA and TALON. On
  Android they start switched off. Two examples need the desktop player: Android has no
  way to add the Doom WAD for **Will It Run?** or launch the second program that
  **Stageplay Demo** needs.

Start with the [mod creator handbook](../modding/index.md) or
[installing mods](../modding/installing-mods.md).

### Example mods

The [`examples/`](../../examples/) folder holds complete mods that use the API.

| Mod | What it is |
|---|---|
| [Act Practice](../../examples/act-practice/README.md) | Timed first-act runs with retries and a ghost of your last attempt |
| [Eggman's Sky](../../examples/eggmans-sky/README.md) | Space exploration across planets remixed from your ROMs' zones |
| [Emerald Remix](../../examples/emerald-remix/README.md) | Sonic 2 with a remixed Emerald Hill and a new act |
| [Flappy Tails](../../examples/flappy-tails/README.md) | One-button flying through five S3K zones |
| [Hello Scene](../../examples/hello-scene/README.md) | The smallest full-screen mod, to start your own |
| [Infinite Sonic](../../examples/infinite-sonic/README.md) | Endless courses built from Sonic 1's zones |
| [Mutator Lab](../../examples/example-mutators/README.md) | 16 effects each for Sonic 1 and Sonic 2, 18 for Sonic 3 & Knuckles and 11 for Sonic CD. Some effects depend on your character. |
| [Putt Putt Paradise](../../examples/putt-putt-paradise/README.md) | Sonic 2 mini golf, with multiplayer |
| [Robotnik Tower Defence](../../examples/robotnik-tower-defense/README.md) | Tower defence with badniks guarding Robotnik's base |
| [Second Strike](../../examples/second-strike/README.md) | A prototype of a harder S3K campaign |
| [Sitar Hero](../../examples/sitar-hero/README.md) | A rhythm game on your ROMs' music, with co-op, duels and direct-connect matches |
| [Slay the Robotnik](../../examples/slay-the-robotnik/README.md) | A deck-building roguelike on S3K |
| [Sonic Survivors](../../examples/sonic-survivors/README.md) | A survivors-style roguelike on Sonic 2 |
| [Sonic3K Chaos Mode](../../examples/sonic3k-chaos-mode/README.md) | Random timed effects during an S3K playthrough |
| [Stageplay demo](../../examples/stageplay-demo/README.md) | A Stageplay scene played as a mod cutscene |
| [Starfall Frontier](../../examples/starfall-frontier/README.md) | Mining, crafting and building on Angel Island |
| [Starpost Valley](../../examples/starpost-valley/README.md) | A farming life game set after the credits |
| [Super Sonic Bros.](../../examples/super-sonic-bros/README.md) | A platform fighter for one to four players |
| [Three Islands](../../examples/three-islands/README.md) | A turn-based RPG across all three games |
| [Typing of the Hedgehog](../../examples/typing-of-the-hedgehog/README.md) | Type words to defeat badniks |
| [Will It Run?](../../examples/will-it-run/README.md) | Doom, from the WAD you supply, with an optional Sonic look built from your ROMs |

## Blue Spheres

New in 0.8. Open **Extras > Blue Spheres** with Sonic & Knuckles and Sonic 1
REV00 or REV01 in your ROM catalogue. It accepts separate ROM files, a combined
S&K + Sonic 1 dump, or the S&K half of a Sonic 3&K or Knuckles in Sonic 2 dump
alongside Sonic 1. The game starts at level 1.

- **NO WAY!** Press any button to open the menu. The cartridge needs A, B and C
  held together; OpenGGF accepts any button.
- **Levels and codes.** Each cleared stage moves to the next level, and a perfect
  stage (every ring collected) skips ten. Each level has a 12-digit code; pick
  **CODE**, enter the digits and press Start to jump to that level.
- **Sonic or Knuckles.** Press A, B or C on the menu to switch character.

The supported Sonic 2 and Sonic 3 cartridges select their own lock-on games.

## Boss Rush

Open **Extras > Boss Rush** to fight the bosses and minibosses from the
cartridges you have set up. Pick a character and a group of games, or
choose **Custom** to put together a shorter run. Linked fights stay together.

In 0.9, **Difficulty** lets you choose **Normal** or **Hard**. Hard changes
the attacks and gives you three lives for the entire run. A death restarts
the current fight or linked pair. There are no supply stops. The only rings
are fuel for The Doomsday. The two difficulties keep separate records.
See the [Boss Rush guide](../../bossrush/boss-rush/README.md) for routes,
supplies and how the timer works.

## Time Attack and multiplayer

New in 0.7. Experimental. Time Attack is a bundled example with its
own card on the games shelf. You can also open it from **Extras > Time Attack**.

- **Solo runs.** Time your runs, retry instantly and race ghosts of your best times.
- **Racing.** Host or join races on your local network, or browse public and private
  rooms on a master server. Every player needs the same engine build and ROM.
- **Competition mode.** New in 0.8. A room can race in Competition mode instead of
  Time Attack: everyone starts together, there are no restarts, and the first past
  the post wins. The host picks the monitor rules and a cutoff after the first
  finisher. Sonic 2 and Sonic 3&K acts work in either mode. Sonic 1 stays Time
  Attack only.
- **Sonic 3&K Competition arenas.** New in 0.8. Azure Lake, Balloon Park, Chrome
  Gadget, Desert Palace and Endless Mine are Competition tracks. You race them alone
  under the original five-lap rules, and lap times, total time and best lap are
  ranked. The view is the original top half's camera, magnified twice, with
  full-size characters and ghosts. Rooms without a verifier label their results
  UNVERIFIED.
- **Chat.** Players can chat, and an optional filter masks profanity.

Time Attack comes with every desktop build, including the native packages. See
[Time Attack](../../CONFIGURATION.md#time-attack-bundled-mod).

## Tools for developers and researchers

- **Headless engine tests.** JUnit tests run real gameplay without a window. See
  [testing](contributing/testing.md) and [headless testing](contributing/headless-testing.md).
- **Trace replay and visual trace test mode.** Compare the engine with BizHawk
  recordings in tests, or watch a replay in the engine. The recording tools live in
  [TraceChaser](https://github.com/OpenGGF/TraceChaser), an optional submodule.
- **ROM tools.** Find and verify ROM offsets, test decompression and inspect art load
  lists. See [tooling](cross-referencing/tooling.md).
- **Cross-referencing guides.** These guides map the engine to the disassembly. Start
  with [how the engine reads ROMs](cross-referencing/how-the-engine-reads-roms.md).
- **Agent workflows.** Skills and procedures for AI coding agents that work on the
  project live in `.agents/skills/` and [`docs/agent-workflow/`](../agent-workflow/).

## Platforms and builds

- **[Android](playing/getting-started.md#android).** New in 0.8. The experimental app
  needs Android 10 or later and OpenGL ES 3.0. It supports touch controls
  and imports copies of your games. Switch on Time Attack in **Mods** for solo
  races. LAN and online racing need a desktop build.
- **Operating systems.** OpenGGF needs OpenGL 3.3 core or later on
  Windows and Linux, and 4.1 core on macOS. From 0.9 the Linux game
  can also use OpenGL ES 3.0 via EGL.
- **Native packages.** Windows x64 and Linux x64 packages run without
  Java. From 0.9, look for `OpenGGF-linux-arm64.zip` on 64-bit ARM Linux. On Apple Silicon, check the release for `OpenGGF-macos.zip` or
  use the universal JAR. Native packages include the Time Attack example and load code mods.
  This support is new, so a mod that relies on unusual Java features may still need
  the `.jar` build.
- **The JVM build.** The `.jar` build needs Java 25. It runs on every platform,
  including Intel Macs.

See [getting started](playing/getting-started.md) to install, or
[dev setup](contributing/dev-setup.md) to build from source.
