# OpenGGF 0.8.prerelease — Development changelog

Unreleased. Changes on `develop` since [0.8.20261231](CHANGELOG.0.8.md). Add entries
under the matching area heading; see the
[documentation policy](docs/guide/contributing/documentation-policy.md#release-note-destination).

## Editor

## Gameplay and presentation

- In **Marble Garden**, Sonic or Tails from **Sonic 2** no longer gets stuck
  for good on a pulley. Jump always lets go. Thanks to SuperSpongy for
  reporting this!
- Borrow Sonic from **Sonic 1** or **Sonic CD** in **Sonic 3 & Knuckles** and
  he now holds on with both hands, feet down, on Marble Garden's pulleys,
  Launch Base's lowering grapples, Flying Battery's chains, Sandopolis's light
  switches and Death Egg's moving handles.
- In **Hydrocity**, extra partners using another game's Sonic are no longer
  left floating after the whirlpool or the ride into Act 2.
- Holding forward after a **Sonic CD** Peel-Out in **Sonic 1** now keeps
  Sonic's extra speed on the ground. To keep it in the air too, set
  **Game Setup → Team → Gameplay → Keep extra speed** to **Sonic 3 & Knuckles**.
  Thanks to Flowery and Avery for reporting this!
- In **Sonic CD**, when Tails lands on a spring, he bounces instead of
  launching Sonic across the screen. Partners can no longer pull Sonic
  onto a spinning disc or launcher from a distance either. Thanks to Jayden
  for reporting this!

- In **Sonic 1** and **Sonic CD**, a computer-controlled partner getting hit
  no longer costs you your rings. In **Sonic CD**, bumpers and breakable walls
  now throw or slow the player who touched them, and a partner can’t get Sonic
  grabbed by a Scarab from across the screen. Thanks to Jayden for reporting this!
- In **Sonic 1**, Sonic borrowed from **Sonic 3 & Knuckles** no longer
  looks scrambled after a quick restart or when you skip the title card.
  Thanks to Raiscan for spotting this!

- The SEGA logo in **Sonic 3 & Knuckles** no longer flashes before it fades in,
  and its white background now darkens smoothly. Thanks to Raiscan for
  reporting this!
- On the **Sonic 3 & Knuckles** title screen, Sonic now starts running as soon
  as the SEGA logo goes dark, and the last picture of the run is no longer missing.
- In widescreen, the ripples on the water now reach both edges of the
  screen in **Labyrinth**, **Scrap Brain 3**, **Chemical Plant 2**,
  **Aquatic Ruin**, **Hydrocity** and **Tidal Tempest**. Thanks to Raiscan
  for spotting this!
- The sea and clouds on the **Sonic 3** and **Sonic 3 & Knuckles** title
  screens now reach both edges in widescreen.
- With **Soundtrack** set to **Sonic 3**, Knuckles’ theme and the mini-boss
  music now use the original Sonic 3 handclaps. Thanks to Wafi for spotting this!
- In **Sonic 3 & Knuckles**, music and palette changes during the
  Angel Island intro are less likely to hitch when console output is slow.
- In **Sonic 3 & Knuckles**, the Act 1 sign starts spinning on time. The
  base of the IceCap boss breaks into three pieces when the ship escapes.
- **Knuckles** now faces EggRobo in Marble Garden, IceCap, the first
  Launch Base fight and Mushroom Hill. The Launch Base turret rises
  in front of the ramp. The Hydrocity boss gets its black outline back.
  Flying Battery keeps Robotnik’s surprise appearance from the original game.
- In **Boss Rush**, you now keep the moves of the game you're standing in until
  you cross the bar. Sonic no longer gets the **Spin Dash** early on the way out
  of Sonic 1, and Tails can keep flying right up to the edge of Sonic 3. Go back
  over the bar and you get the old moves again. Thanks to Enixoy for
  reporting this!
- In **Boss Rush**, stop before the bar between games and your character
  now stands still, looks up, ducks or charges a Spin Dash in the previous
  game’s style. Thanks to Enixoy for reporting this!
- Sinking in **Oil Ocean** or running out of time now plays the normal death
  sound. Thanks to SuperSpongy for reporting this!

- In native widescreen, the game uses less temporary memory at the start of a
  level when it prepares objects at the sides of the screen. Thanks to Ralsei
  peluche for testing on the Galaxy Tab A7 Lite!

- In native widescreen, enemies that have wandered off no longer wait at the
  edge of the picture and vanish as you get close. They come back into view
  when the game can really bring them back. Thanks to Wafi for reporting this!

- Fixed a rewind crash in **Oil Ocean** when there was no room for the
  second sliding spike.
- **Flying Battery 2** no longer crashes when you lose a life after the last
  star post, just before the boss. The title card now appears as usual and
  you pick up from that post.

- In **Sonic 1**, Sonic from **Sonic CD** now turns dark teal underwater
  in **Labyrinth Zone** and purple in **Scrap Brain Zone Act 3**, whether
  he leads or follows. Thanks to Wafi for reporting this!

- Borrowed characters now take the level’s underwater colours when they
  don’t bring their own. The colours stay consistent when Knuckles leads
  or Sonic turns Super. In **Chemical Plant**, even Sonic from **Sonic 1**
  or **Sonic CD** takes on the pink tint. Thanks to Jayden for reporting both bugs!
  Knuckles also gets the same underwater colours as a partner on ordinary
  and custom teams. His borrowed lives icon in **Sonic 2** no longer
  uses Sonic’s blues in Aquatic Ruin.
- In **Hill Top**, the engine builds the cave background faster when the ground
  starts shaking. It prepares the tiles for each repeated block just once.
  This also speeds up background loading on restarts in **Sonic CD**, including
  stages with repeating strips such as **Collision Chaos**.

- **Sonic 1** now warns you when you’re out of rings: RINGS flashes red, just
  like on the original cartridge. TIME flashes too once you pass nine minutes
  without any rings. Thanks to Avery for spotting this!
- The top row of clouds is back on **Sonic 1**’s title screen. The whole
  background was sitting too high. It now also waits a moment before it
  starts to move, and the water below moves line by line instead of in
  blocks, like the original. Thanks to Wafi for spotting the clouds!
- In the first release of **Sonic 1** (REV00), a strip of sky no longer
  appears below the water when the camera is high in **Green Hill**.
  Thanks to Avery for reporting this!
- Widescreen no longer makes it easier to die in the S-shaped tunnel in
  **Green Hill Act 1**. You can still outrun the bottom of the level at
  very high speeds, just as on the cartridge. Thanks to Avery for reporting it!
  The same fix keeps Sonic in **Angel Island Act 1** and Knuckles in
  **Act 2** alive on the way down to solid ground.

- Restarting an act in **Sonic 1**, **Sonic 2** and **Knuckles in Sonic 2**
  has less to load when the screen goes black. The game starts reading the act
  during the fade. This also helps when you come back from a Special Stage,
  including in **Sonic 3 & Knuckles**.
- **Sonic 1** plays its ending music again. If you finish with fewer than six
  Chaos Emeralds, Sonic now waits for his leap instead of holding out empty
  hands. Thanks to Jayden for reporting both bugs!
- In **Palmtree Panic**, changes in how far the scenery scrolls no longer make
  the engine send the same background to the graphics chip again.

- **Sonic CD** uses less memory to prepare object art when you start or
  restart a stage. Sections now share the tiles they have in common.
- Borrow Sonic from **Sonic 3 & Knuckles** in **Sonic 2** or **Sonic CD**
  and he now wobbles at a ledge instead of tumbling on the spot when he’s
  facing away from the drop. Thanks to SuperSpongy for spotting this!
- Restarting an act in **Sonic CD** takes less time. The game reuses the
  stage file and its decoded art when you restart in the same time period.

- Borrow Sonic from **Sonic 1** or **Sonic CD** in **Sonic 2** and he now
  hangs by his hands on Mystic Cave’s vines and Wing Fortress’s bars.
  He stays upright when he takes a hit, too. Thanks to Ralsei peluche
  for spotting this!

- Rewinding just after destroying a Buzzer in **Sonic 2** keeps its flame
  until the explosion clears. Star Pointer’s spikes in **Sonic 3 & Knuckles**
  can also finish flying or breaking apart after you rewind.
- The game now creates less temporary data when it swaps out the graphics
  for one act and loads the next.

- Rewind past your first Insta-Shield attack in **Sonic 3 & Knuckles**
  and its animation now waits until you use it again.

- In **Heroes** mode, rewinding past a Super transformation now restores
  your partners’ usual colours too.
- In **Sonic 3 & Knuckles**, loading an act with **Tails** or **Knuckles**
  now uses less memory. Neither needs a copy of Super Sonic’s sprites.

- In **Casino Night Act 2**, you can now reach the capsule after rewinding
  during the boss fight or just after the last hit. Thanks to SuperSpongy
  for reporting the blocked exit!

- When you borrow Sonic from **Sonic 3 & Knuckles**, his shield now stays
  visible after you rewind. Thanks to SuperSpongy for spotting this!

- Rewind in **Sonic CD** and the background colours now cycle in time
  with the action again, including in Palmtree Panic. Animated tiles in
  Tidal Tempest and Metallic Madness also return to the right frame.
- On desktop, **Sonic CD** now sends the level tiles to the graphics
  chip together when you load an act. It can skip tiles that are still
  there after a restart.

- If you turn off the title screen so **Sonic CD** opens straight in
  Palmtree Panic, losing your first life no longer closes OpenGGF.
  Rewind works there too. Before, holding the button did nothing.

- In **Sonic 3 & Knuckles**, the engine sends less sprite data to the graphics
  chip when a few tiles change on widely separated rows. This helps in
  Angel Island and Sandopolis.

## Mods

- Mods that add zones no longer break the original levels. The fire starts
  in Angel Island, Sonic stays on the oil in Oil Ocean, and Wing Fortress
  and Death Egg no longer crash at the Tornado or after Mecha Sonic.
  Knuckles can finish Sky Sanctuary with a mod that adds object art.
  Mods that add objects also keep the water effects in Hydrocity and
  the energy trap in the Glowing Spheres bonus stage.

- The **Marketplace** can now offer player-made Java mods alongside ours.
  We build each one from source and check the approved file before packaging it.
  Look for **PLAYER MOD** on the cover and the author names in Discover.
- The first is **Sonic Air Dash & Boost** by PappyGD. It gives Sonic a boost
  and a mid-air dash in all four games, and needs 0.8.20261231 or later.
- Mods that draw over a level now keep Android’s faster terrain drawing.
  The renderer can reuse the last batch of overlay rectangles when it
  stays the same. Drawing another batch replaces it in one upload.

- With some mods enabled, Sonic 1’s level timer started four frames late and
  Green Hill’s waterfalls and flowers were out of step. They now match the
  unmodded game.
- With some mods enabled in Sonic 3 & Knuckles, Super Sonic now changes
  colour at the right time and the stars behind him appear again when
  he runs at speed.
- Trying out a data pack with `ggfmod run --zone … --act …` no longer gets
  stuck on the title card in **Sonic 3 & Knuckles**. In **Sonic 1**,
  **Sonic 2** and **Sonic CD** it no longer closes when you lose a life,
  and you can rewind.

## Setup

## Android

- On the **Sonic 3 & Knuckles** level select, tap **C** or the character
  number to change who you play as. You can also use **A**, **B** and **C**
  on the Sound Test row. Thanks to Ralsei peluche for reporting the missing
  buttons!
- You can now use the original games’ debug mode by touch. The
  [controls guide](docs/guide/playing/controls.md#using-touch-controls-on-android)
  has the steps for each game. **B** switches between playing and placing
  objects, **A** changes the object and **C** places it. Thanks to Ralsei
  peluche for reporting this!

## Multiplayer

## Playback

## Routes and Stageplay
