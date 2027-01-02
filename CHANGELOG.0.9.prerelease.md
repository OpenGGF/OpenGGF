# OpenGGF 0.9.prerelease — Development changelog

Unreleased. Changes on `next` since [0.8.20261229.1](CHANGELOG.0.8.md). Fixes made on
`develop` for the next 0.8 update are in [its own changelog](CHANGELOG.0.8.prerelease.md)
and are part of this branch too. Add entries under the matching area heading; see the
[documentation policy](docs/guide/contributing/documentation-policy.md#release-note-destination).

## Playing

- **Sonic CD** now plays the Japanese and European retail discs as well as
  the USA release. Choose your disc in **Settings → Files → Sonic CD disc**.
  Europe runs at 50 Hz, Japan and the USA at 60 Hz. Recordings, playback
  and the 3D and Modern special stages follow the game disc’s speed.
  All three releases share your save.
  Have more than one disc? **Settings → Sound → Sonic CD soundtrack**
  lets you play the USA release with the Japanese music, for example.
  It defaults to the disc you’re playing and goes back to it if the music
  disc is missing. Thanks to PappyGD for the suggestion ([#1934](https://github.com/OpenGGF/OpenGGF/issues/1934)). <!-- update:feature -->

- In **Sonic CD**’s special stages you can follow a UFO and its shadow
  past the edges of the old picture on a wide screen. The title card
  slides all the way out, too. If you put the HUD at the edge, the UFO
  and ring counters move to the corners and the clock stays in the middle.
  Press H or choose **Sonic CD Special Stage display** in Settings → Display
  → Picture to watch the floor turn smoothly beneath you and the UFOs glide
  around you. **3D (L)** keeps the chunky pixels of the original 224 lines.
  **3D (M)** keeps those sharp edges at 448 lines. Both keep nearby rails
  crisp and reduce shimmer on the road ahead. **3D (H)** uses the full
  resolution of your window. In **Modern**, all eight stages are solid race
  courses with raised kerbs and pools that reflect the UFOs. The rails
  give way on impact, springs launch Sonic and trapdoors slide open
  under him. Around you are cut crystals in flowing light, towering
  clouds, a base on the sea bed, floating islands, a city at night, a
  castle in a sky of flowing colours and a pyramid under a huge green
  planet. In the secret stage Eggman himself rises from the sea.
  **Original** is still the default. You can switch while playing or paused. <!-- update:feature -->
- **Sonic CD**’s special stages fade in from white as they do on the disc,
  through light blue and blue. The fade used to run twice. The screen stayed
  white for longer, and then the stage came up pink and purple. <!-- update:fix -->
- The special stages in **Sonic 3 & Knuckles**, **Sonic & Knuckles** and
  the **Blue Spheres** game now fill a wide screen. You can see the chequered
  ball curving away beneath the stars, with more spheres and rings on either
  side. Press H during a stage or choose **S3K Special Stage display** in
  Settings → Display → Picture to make the ball roll and turn smoothly,
  even at 120 or 144 Hz. Pick **3D (L)** for the original 224 lines,
  **3D (M)** for 448 or **3D (H)** for the full resolution of the window.
  In **Modern** you run across a globe of cut glass set in brass.
  The blue and red spheres glow, with a crystal glinting inside each one.
  A blue one lights up under your feet, and then red spreads from its heart.
  The bumpers are sand-blasted steel, with red stars that roll down as they
  approach, and the yellow spheres are rubber with a spring moulded into
  them. The round Chaos Emerald and wider Super Emerald each have their own cut.
  **Original** is still the default. All five play the same. <!-- update:feature -->
- In the **Blue Spheres** game, the counter on the right now shows how many
  rings are left, as on the console. It used to count the ones you had. <!-- update:fix -->
- On phones **Modern** draws the scene at up to 720 lines. If the phone
  struggles with **3D (H)** or **Modern**, OpenGGF can draw fewer pixels or
  show each picture twice. The counters stay sharp and play carries on at
  the same speed. On a Galaxy S21 Ultra every display ran at 60 frames a
  second in all three games. <!-- update:performance -->
- On Android, open **Settings > Touch controls** to drag each button into
  reach or move it with the arrows. You can change each size, use a fixed
  D-pad, switch styles and try the layout before saving. Moving Jump
  leaves the six-button layout alone. Thanks to
  SuperSpongy, Jayden, Abdouxgo and wertyisbusiness23-afk for the suggestions! <!-- update:feature -->
- On Android the game waits less often for a processor, so fewer pictures come
  late. <!-- update:performance -->
- The **performance panel** (press P) now covers special stages in all three
  games. It names the display, shows the size it's drawn at and times the
  graphics chip. <!-- update:feature -->
- **Sonic 2**’s special stage can now move smoothly. Pick **S2 Special Stage
  display** in Settings → Display → Picture, or press H during a stage.
  On a controller, tap View. On a phone or tablet, pause and tap
  **Special stage**. **3D (L)** is as blocky as the original, **3D (M)** is
  finer and **3D (H)** is sharp. **Modern**
  gives the whole stage a new look, with a shiny glass track, glowing crystal
  balls on the arches and solid rings and bombs. All of them can use the full
  speed of a 120 or 144 Hz screen. It plays
  exactly the same whichever you choose, and jumps and pick-ups show at the
  same moment as in **Original**. The stage carries on while a new display gets
  ready. **Original** is still the default, and now fills the whole screen in
  widescreen. Thanks to moomeow96 for asking! <!-- update:feature -->

- A developer preview of **Extras > Character Workshop** lets you recolour
  and dress up to four players in Sonic 1, Sonic 2, Sonic 3 & Knuckles and
  Sonic CD. Mix helmets, shoes, a jacket and a scarf in the live preview.
  The life counter wears the first player’s helmet. Save a private design
  or share an `.ogfoc` file. Play solo in the Workshop or pick a saved look
  when joining **Co-op**. The same design works in any game that offers
  its moves, including Knuckles in Sonic 3 & Knuckles. The name stays in
  the saved file and on this machine’s display. Start with
  `-Dopenggf.characterWorkshop=true` to try it. <!-- update:feature -->
- Fixed a stall on the Angel Island title card when starting a game directly
  from the hub. <!-- update:fix -->
- An opt-in shared-screen co-op prototype lets two to four people control
  their own characters in story play. Start with `-Dopenggf.sharedScreen=true`
  to enable it. Pick **Co-op** under a game, join with
  controllers or two sets of keys, then choose characters and a camera.
  Once ready, player 1 can pick a zone and act with the keyboard or pad.
  On platforms with the editor, **My levels** lets the team play a
  saved editor project together and return to Co-op after the goal.
  If player 1 leaves, the next player leads with their own character.
  Where Tails can fly, each player flying as Tails or a Tails-based design
  can pick up one teammate. The passenger presses jump to let go.
  Everyone keeps their own rings. Co-op skips saves, special and bonus stages.
  A returning player can rejoin on a teammate’s moving platform.
  If nobody can get back to safe ground within two seconds, the team
  restarts at the checkpoint. A recall alone costs no life. <!-- update:feature -->
- **Linux on 64-bit ARM** has its own download, `OpenGGF-linux-arm64.zip`.
  Linux now tries OpenGL ES 3.0 if it can’t open an OpenGL 3.3 core window.
  Thanks to MILES for asking about the Anbernic RG40XX H. We haven’t tested
  the handheld itself yet. <!-- update:feature -->
- **OpenGGF updates** on desktop. OpenGGF checks when you start it and asks
  before downloading. See how many bugs were fixed, how many performance
  improvements there are and how many features were added. Choose **What’s
  new** to read the highlights in English. The update installs when you quit.
  Open **Extras →
  OpenGGF updates** to check now, turn on automatic downloads or switch to
  manual checks. Thanks to MILES and Wave3prime15_YT for
  [suggesting this](https://github.com/OpenGGF/OpenGGF/issues/1539). <!-- update:feature -->

- Choose **Hard** in **Extras > Boss Rush** for tougher fights on any
  preset or custom route. Watch for changes near the last hit, including
  a feint from the Emerald Hill drill car. You have three lives, no supply
  stops and no rings or shields to absorb a hit. Sonic starts The Doomsday
  with 50 fuel rings. Hard keeps its own times for each runner and route. <!-- update:feature -->
- On ultrawide screens, a rotating platform could block the run into
  Flying Battery. The path now stays clear on both difficulties. <!-- update:fix -->
- In **Sonic & Knuckles** on its own, ordinary giant rings now take Sonic and
  Knuckles to the cartridge’s own Special Stages to earn Chaos Emeralds. <!-- update:feature -->
- In **Game Setup → Team**, choose **Special move** on Sonic's card. Keep
  the usual move, choose Insta-Shield or Homing Attack, or try Drop Dash.
  Hold A after jumping to hear the spin and roll forward when you land.
  Let go before landing to cancel. <!-- update:feature -->
- Both players can bind **X, Y and Z** in **Settings > Controls**. Mods can use
  all six buttons. In Heroes mode, press X or Z to switch to the previous or
  next team member. On touchscreens the extra buttons appear in mod scenes,
  modded levels and Heroes mode. A, B and C still jump in the original games. <!-- update:feature -->
- Mushroom Hill Act 1 in standalone Sonic & Knuckles skips the rival scene
  and its artwork. Loading the act used to try to read the missing Sonic 3
  cartridge. Knuckles still has his own intro. <!-- update:fix -->
- Leave **Sonic & Knuckles** at the title screen for 18 seconds to see
  Knuckles in Mushroom Hill. Sonic takes over for Flying Battery, Sandopolis
  and a Special Stage. Press Start to return to the title. <!-- update:feature -->
- Turn on **Input visualiser** in **Settings > Display > HUD** to see which
  buttons player one is holding as you play or watch a replay. The pad from
  the OpenGGF videos now has a smaller row of X, Y and Z buttons above A, B and C. <!-- update:feature -->
- On a variable refresh rate display with interpolation off, frames are shown at
  even intervals once OpenGGF detects that the display follows the game. The
  performance panel (and Ctrl+P) shows the measured swap interval and the VRR
  result. It can't tell at an exact multiple of the game's speed, such as 120 or
  240 Hz for a 60 Hz game, and leaves frames as they were there. In a window on a
  Wayland desktop with several monitors, the **Auto** frame rate limit follows the
  fastest one. <!-- update:performance -->
- Earn [achievements](docs/guide/playing/getting-started.md#achievements)
  in Sonic 1, Sonic 2, Sonic 3 & Knuckles and Sonic CD. For example, try
  finishing an act with 50 rings. **Extras → Achievements** keeps a separate
  checklist for each game on this device. Select a goal to see a scene
  made with art from your game. Thanks to Ralsei peluche for the
  suggestion ([#1662](https://github.com/OpenGGF/OpenGGF/issues/1662)). <!-- update:feature -->
- With interpolation on, shields, invincibility stars and other player effects
  move with the player on every draw path. The picture shows whole frames while the
  Angel Island Act 2 battleship or the fire curtain is on screen, so the ship,
  its propellers and its bombs stay together. <!-- update:fix -->
- Choose **Fill the screen** in **Settings > Display > Aspect ratio** or in
  **Game Setup**. The view fits your screen at launch, even if you skip the hub.
  Resume a level from the hub to fit a new screen size. Gameplay keeps its
  original width. Ralsei peluche suggested this experimental option
  ([#1352](https://github.com/OpenGGF/OpenGGF/issues/1352)). <!-- update:feature -->
- In **Sonic 3 & Knuckles**, turn on **Knuckles intro** in Game Setup
  and start a new game as Knuckles alone. A coconut wakes him up. He
  checks the wrong side of the palm and nods off just in time for
  EggRobo's bomb. Play starts beside the palm even if you press
  **Start** to skip the scene. <!-- update:feature -->

## Modding and tools

- Paint several poses for a playable skin with the [Creator Kit](docs/modding/quickstarts/playable-skin.md).
  Give `ggfmod skin template` a list such as `--frame 1,2`, then use `ggfmod skin pack`
  to turn your drawings into one checked JAR. Your reference pictures stay out of the pack. <!-- update:feature -->
- Make your own levels, sprites and mods in the
  [level editor](docs/guide/creating/level-editor.md):
  - Draw animated sprites in the new
    [Sprite Studio](docs/guide/creating/sprite-studio.md). It has a pixel editor
    with palettes, mirror drawing and an onion skin, and it imports PNG files. Art
    copies between sprites, new looks and the ground.
  - Choose what a sprite does without code: enemies that throw things, bosses,
    blocks, moving platforms, springs, switches, keys, friends who talk and more.
    Enemies walk on your blocks and turn at them. Pick what each sprite sounds like
    from a list you can listen to.
  - Flying bosses can change form as they swoop across the screen. Give each
    side a different height and attack. Throw mini copies that dive under
    the floor and leap up or fly across the arena. Bosses flash when hit.
  - Give characters, enemies and objects a new look by drawing over them.
  - In Sonic 1, start an enemy with Chopper or the birds and fish from the
    special stage. Draw on each pose and give your enemy its own moves.
    Friends who play your level get the original pictures from their copy
    of the game.
  - Draw ground that joins up by itself and looks like its zone, with slopes or
    ledges. Place loops, hills, bridges and other ready-made pieces, or paint the
    ground and pull its shape up or down by hand.
  - Set goals and rules for a level, such as a time limit, rings or enemies
    needed to finish, weather, darkness and low gravity.
  - Drag, resize and box-select objects and rings directly on the level, and lock
    or hide what's in the way. Lay rings in shapes, save stamps to reuse, and pick
    from a library of pictures. Undo now also covers camera limits and resizing.
  - See the whole level as a map, and where you ran in your last test play.
  - Start from a template in the look of any zone, or from a copy of one of the game's
    levels, and follow a short tour. The new level has the zone's own scrolling
    background, and a copy keeps its moving tiles. The project hub keeps your last five
    saves and recovers unsaved work after a crash. If another editor or a sync program
    changed a project since you opened it, your save leaves that file alone and asks what
    to do. A stock level you edit in place is guarded the same way. Moving a project
    to Trash also keeps a new save that arrives during the move.
  - Share a level as one file with a cover picture. A friend drops it on the
    window and plays. Later it starts from **Play** in **Mods**, and New Game stays
    the original game. Bundle several levels into a campaign, add your own music, and
    share single sprites too.
  - Title cards show the name of your level in any alphabet. Levels that share a
    name are the acts of one zone. <!-- update:feature -->
- Levels made from a template keep their goal sign in later acts of Sonic 1
  and Sonic 2 campaigns. If the sign was missing in an older bundle, share it
  again from the editor. Sonic 3 & Knuckles campaigns go on after their second level. <!-- update:fix -->
- Custom levels show spikes, springs and badniks in Sonic 2 and Sonic 3 & Knuckles
  with their usual colours. <!-- update:fix -->
- The questions of the setup guide can be answered with the keys or a controller
  while the mouse rests on them. <!-- update:fix -->
- Starting or replaying an input recording could leave the screen black
  while the level played on. You can now see the level in both cases,
  even after changing the aspect ratio. The stop message clears when you
  leave the game and the playback panel leaves the score visible. <!-- update:fix -->
- Accented capital letters are as tall as plain ones in menus. <!-- update:fix -->
- Custom Sonic 3 & Knuckles levels keep their score labels and terrain colours
  when they load while another level is still fading in. <!-- update:fix -->
- **Isolated mod player (developer build):** `DesktopHost$IsolatedRun` and the separate
  `isolatedMods` Android app run each group of mods in its own restricted process, with
  no access to your files or the network. See [Isolated mod sessions](docs/modding/isolated-sessions.md).
  Ordinary launches are unchanged from 0.8: a mod you trust runs inside the game, and
  nothing in the menus starts the isolated player.
  - Choose which cartridges a mod can read, including any pair for two-game routes. Each
    selection of mods and games keeps its own save. **Try once** discards it.
  - Two desktop players can pair controllers without giving a mod network access.
  - Android 14 and later can import Java mods prepared with the
    [converter](android/README.md#import-a-mod). Android 10 to 13 accept data packs.
  - The isolated player has no **Marketplace** feed and makes no request for it.
    The standard player still offers [signed Marketplace mods](docs/modding/installing-mods.md).
- Start an OpenGGF project from a Sonic 3 A.I.R. mod you made with
  [`ggfmod import-air`](docs/modding/ggfmod.md#start-from-a-sonic-3-air-mod-you-made).
  It carries over replacement music, redrawn characters and monitors, then lists
  what is missing in `IMPORT.md`. Scripts and ROM changes don't come across, and
  A.I.R. mods still can't be played in OpenGGF directly. <!-- update:feature -->
- `ggfmod validate` and `package` warn when a mod's music would need too much
  memory. OpenGGF switches such a mod off at launch, which packaging never showed. <!-- update:feature -->
- [Replace the jump, ring and other sounds](docs/modding/music-packs.md#replace-a-sound-effect)
  in Sonic 1, Sonic 2, Sonic 3 & Knuckles and Sonic CD with a WAV or Ogg Vorbis
  file. A pack needs no code. In the level editor, choose **Projects and files →
  Sound effects** to give the player, a badnik or a boss your own sounds.
  The recordings travel with the level when you share it.
  Thanks to tomeddsworld453 for the suggestion
  ([#1946](https://github.com/OpenGGF/OpenGGF/issues/1946)). <!-- update:feature -->
- Mod API `0.9.0` is the candidate for this branch. Mods built for the published `0.8.0`
  still load.

- Starting a data pack in a chosen act with `ggfmod run --zone … --act …` no longer
  stays on the title card in Sonic 3 & Knuckles. In Sonic 1, Sonic 2 and Sonic CD
  the first lost life no longer stops the game, and rewind works. <!-- update:fix -->

## Maintenance and release preparation

- Brought `next` up to 0.8.20270102 and the fixes on `develop` after it. The entries
  previously listed here shipped in 0.8 and are in [its changelog](CHANGELOG.0.8.md).
- A failed scan for Sonic 3 & Knuckles level data no longer leaves the
  wrong table addresses in memory for the next cartridge. <!-- update:fix -->
