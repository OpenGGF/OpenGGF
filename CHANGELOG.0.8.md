# OpenGGF 0.8.20270102

2 January 2027. Fixes from player reports for partners, water, crashes, rewind and borrowed characters,
plus the original games' debug mode by touch on Android. Time Attack gameplay and Mod API 0.8.0
are unchanged, so players on every 0.8 release can race each other in the same rooms, and mods
made for 0.8 need no changes.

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
  blocks, like the original. Thanks to Wafi for spotting the clouds and
  Raiscan for spotting the water!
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

# OpenGGF 0.8.20261231

31 December 2026. Fixes from player reports for bosses, cutscenes and Sonic 1's Special Stages,
and title codes you can enter by touch on Android. Time Attack gameplay and Mod API 0.8.0 are
unchanged, so players on every 0.8 release can race each other in the same rooms, and mods
made for 0.8 need no changes.

## Gameplay and presentation

- **Sonic 2** no longer crashes when you play with both **Stageplay Demo**
  and **Mutator Lab** enabled. Thanks to Amar Aliji for reporting this!
- While checking that crash, we found that dying in **Sonic 2** with
  **Stageplay Demo** enabled left you stuck. The act now restarts as usual.
- In **Boss Rush**, you can now see Knuckles in front of the waterfall
  when he fights EggRobo in **Angel Island Act 2**.
  Thanks to SonicTheHedgehog for reporting this!
- In **Sonic 2**’s **Casino Night** boss fight, Eggman winces when you hit
  him, laughs when you or a partner get hurt and looks singed as his ship
  explodes. He still takes a while to notice the first hit, just like on
  the Mega Drive. Thanks to MILES for spotting this!
- We found a few more of Eggman’s missing reactions in **Sonic 2**.
  Watch him grin when the drills catch you in **Mystic Cave**, or wince
  when you hit him in **Metropolis**. He also notices when your partners
  get hurt in **Emerald Hill**, **Chemical Plant** and **Aquatic Ruin**.
  Races keep the old expressions in all six fights.
- In **Sonic 3 & Knuckles**, you can now see the explosions when you break
  the giant robot’s fingers in **Death Egg** and when you beat it. Thanks
  to MILES for spotting the missing finger explosions! We also fixed missing
  explosions in **Launch Base**, **Lava Reef**, **Sky Sanctuary** and the
  earlier **Death Egg Act 2** fight.
- The giant robot’s chest laser in **Death Egg** now reaches the right
  edge of the screen. On widescreen it can hit you all the way across
  too, except in races. Thanks to MILES for spotting this!
- In the chase after the giant robot, Eggman now looks beaten when you
  land the last hit. On widescreen his ship flies all the way off screen
  after each hit and comes back on time. Races keep the old flight path.
  Thanks to MILES for reporting both problems!
- **Sonic 1** now skips Special Stages you’ve already beaten. In **Sonic 1**
  and **Sonic 2**, loading a save picks up at the right Special Stage again.
  Your old saves still work too. Thanks to SuperSpongy for reporting this!
- On **Sonic 1**’s TRY AGAIN screen, the words are back and Eggman juggles
  the right Chaos Emeralds in their proper colours. Thanks to SuperSpongy!
- The spiked platforms in **Sonic 2**’s **Wing Fortress** boss fight now spin.
  Thanks to MILES for spotting this!
- In **Sonic 2**, rewinding to before the Death Egg Robot stomps or explodes
  now stops the screen shaking. Rewind partway through and the shake lasts
  just as long as it did the first time. Thanks to MILES for reporting this!
- In **Sonic 1**, the fans in **Star Light** now blow your partners along too.
  The conveyor belts in **Scrap Brain Act 2** carry them as well.
  Thanks to Wafi for reporting the fans!
- In **Sonic 2**, Eggman’s window stays shut after you beat **Mecha Sonic**.
  It used to disappear and leave a black hole in the wall. Thanks to MILES!
- The boss music now carries on until you reach the **Death Egg Robot** in
  **Sonic 2**. The stage music used to start up again partway through.
  Thanks to MILES for spotting this!
- In **Sonic 2**, the slot machine reels in **Casino Night** now fit inside
  the red frame in widescreen and stay visible when you pause.
  In two-player mode, you no longer see a second set of reels below the machine.
  Thanks to Ralsei peluche for reporting this!
- In **Sonic 3 Competition**, the highlighted level's picture now has its
  proper colours when you choose a level, and the others are grey.
  Thanks to Wafi for reporting this!
- You and your partners now change back from **Super** or **Hyper** when a
  cutscene takes over. You can't transform or use special moves until you get
  control back. This fixes Sonic missing the Tornado or falling off it at the
  end of **Wing Fortress**. It also stops Sonic staying yellow after the
  **Angel Island** intro. Thanks to MILES and jesseeneh9-cell for the reports!

## Mods

- **Putt Putt Paradise** no longer crashes as a hole starts on some graphics
  cards, such as **Intel HD 4600**. Its title menu made a drawing call that
  their drivers reject, and clicking away from a mod's screen could leave a
  similar error. An earlier error is now logged and no longer stops the game as
  a level starts, and crash reports name your graphics card. Tiles drawn right
  after a rectangle or a full-screen effect no longer go missing. Thanks to Wafi
  for reporting this and testing the fix!
- In **Chaos Mode**, tapping the title menu now picks the option you touched.
  You can change settings with the arrows, drag either effect list to scroll
  and tap **Done** to finish a search. These controls work with a mouse too.
  Thanks to Jayden for reporting this!
- In **Tractor Factor**, you can now use nitro to smash through the spinning
  spikes in **Green Hill** and the sliding spikes in **Oil Ocean** without
  crashing the game. Thanks to Amar Aliji for reporting the Green Hill crash!
- You can now play **Typing of the Hedgehog** with the first releases of
  **Sonic 1** and **Sonic 2**. Both story chapters used to stop at “RAIL FAULT”.
  Thanks to Amar Aliji for reporting this!
- The hills and water on **Putt Putt Paradise**'s title screen now move
  smoothly. They used to jump along eight pixels at a time. Thanks to
  Raiscan for spotting this!

## Setup

- On desktop, the performance report you copy with **left Ctrl+P** (debug
  tools on) now names the graphics card OpenGGF is using, its driver version,
  your OpenGGF version and your operating system. Thanks to Raiscan for
  requesting this!
- **F12** just takes a screenshot now. With debug tools on, it used to open
  the art viewer as well. Hold left **Shift** and press **F12** to open the
  viewer instead. Thanks to Raiscan for spotting this!

## Android

- You can now play with a friend using touch and one controller. Set
  **Settings → Controls → Player 1 controller** to **none**, and the controller
  becomes Player 2 while touch stays Player 1. Player 2 can fly
  **Sonic 3 & Knuckles**’ Tails and carry you! Before, using a controller
  always switched touch off. Thanks to Ralsei peluche and Raiscan!
- In **Sonic 2**, there's less to draw when the ground moves in **Hill Top**
  and when the **Casino Night** reels line up on a larger screen.
  Thanks to Ralsei peluche for reporting both slowdowns!
- Mod menus now fit the picture when the main menu is wider. In **Boss Rush**,
  you can see the fight count and button hints on the right again.
  Thanks to MILES for reporting this!
- You can now enter title screen codes by touch, including Level Select in
  **Sonic 1** and **Sonic 2**. Thanks to Jayden for reporting this!

# OpenGGF 0.8.20261230

30 December 2026. Fixes from player reports, Sonic 2 special stages that match the original
and less drawing work on Android and desktop. Time Attack gameplay and Mod API 0.8.0 are
unchanged, so players on every 0.8 release can race each other in the same rooms, and mods
made for 0.8 need no changes.

## Editor

- **Route paths** take less memory to draw on long replays. The editor skips stretches outside
  the level view and draws the rest in small batches, even when the whole route fits on screen.
- In the **route tape editor**, you still need to replay after changing native anchors.
  Scanning for objects after redoing an anchor change could let you export a BK2 using an earlier replay.

## Gameplay and presentation

- When you play as Knuckles in **Angel Island Act 1**, the sky now reaches
  the treetops. You used to see the sea behind them. Thanks to Wafi!
- **Sonic 2's special stages** now look like the original, picture for picture.
  Every turn bends the right way; two to six in each stage used to go left
  instead of right, or right instead of left. The track no longer runs ahead of
  Sonic and Tails, and rings and bombs sit where they should on turns and hills.
  The sky is back to full brightness, moves in step with the track and has its
  own colours from the first picture. The orange studs lost their small gaps.
  **Sonic 1's** special stage background was one pixel off, and that is fixed too.
- In **widescreen**, Sonic and his teammates now run all the way off the
  screen at the end of an act. They used to run on the spot while the
  results came up. Thanks to EnGamer113 and SYM for reporting this!
- In **Angel Island Act 1**, Knuckles now runs all the way off screen at the
  end of the intro in widescreen. Thanks to Raiscan and Amar Aliji!
- In **Sonic 1**, the shortcut raft in **Labyrinth Act 1** stays hidden
  until you press the switch. In **Sonic 1 and Sonic 2**, you no longer
  stop to take a breath from a bubble after drowning. Thanks to Jayden!
- In **Angel Island Act 1** and **Boss Rush**, you and Fire Breath can
  only hit each other once it starts to drop. Thanks to MILES!
- **Time Attack** and online races keep the previous raft, bubble and Fire Breath behaviour,
  so existing times and rooms still match.
- In **Sonic 3 & Knuckles**, dying as the forest catches fire in **Angel
  Island Act 1** no longer crashes the game when the title card comes back.
- **Sonic 2** reuses the halfpipe track and shadow geometry while the view
  stays the same. It also skips repeated graphics setup once the terrain
  is ready.
- In **Sonic 3 & Knuckles**, the mountains now fill the screen on the way to
  the **Lava Reef** boss on widescreen displays. Black strips no longer cut
  into that fight or the **Carnival Night Act 1** miniboss room at 32:9.
- In **Angel Island Act 1**, the wall of fire now stops rising and rippling
  when you die during the miniboss cutscene. Races keep their existing
  restart timing. Thanks to Raiscan for spotting this!
- In **Sonic 3 & Knuckles**, the camera now stops when you die during the
  **Angel Island** bombing run, the **Mushroom Hill** chase or the **Lava Reef**
  boss approach. On widescreen, the battleship no longer drops out of the
  sequence as it arrives.
- In **Sonic 2**, all 21 pages of credits and the final logo now appear.
  Eleven pages and the logo used to leave the screen black. In **Heroes mode**,
  switching to Tails and finishing as him now gives you his ending, even with
  all seven emeralds. Thanks to sonic52471 for reporting both problems!
- **Super Tails** can now get through the fire on **Angel Island** without
  crashing. His Flickies stay with him there and at the change to **IceCap
  Act 2**, including when he’s following Hyper Sonic in Heroes mode.
  Thanks to sonic52471!
- In **Sonic 1**, fireballs from right-facing gargoyles in **Labyrinth Act 3**
  and **Scrap Brain Act 3** now face the way they travel. Thanks to MILES!
- With **Debug tools** on, pressing the Super key while standing or running
  now plays the full transformation animation in **Sonic 2** and **Sonic 3 &
  Knuckles**. Thanks to MILES!
- With **Debug tools** on, pressing **E** or **Shift+E** to get the emeralds
  now plays the checkpoint chime and keeps the music going, including in
  Boss Rush. Thanks to MILES!
- **Sonic CD’s Sonic** now curls into a ball when a spinning spring or ramp
  sends him tumbling in Sonic 2 or Sonic 3 & Knuckles. He used to cycle through
  unrelated poses, including drowning. Thanks to Q's Stuff!
- In **Sonic 2**, the bushes in both acts of **Aquatic Ruin** no longer
  cut off and pop back into view as you run in 21:9 or 32:9. The same fix
  keeps the backgrounds scrolling smoothly in **Final Zone** and the original
  revision of **Sonic 1**, and in **Hydrocity Act 2** and **IceCap Act 1**
  in **Sonic 3 & Knuckles**.
- Borrow **Tails** from Sonic 2 or Sonic 3 & Knuckles in **Sonic 1** and his feet
  now touch the ground. He used to float four pixels above it. Thanks to Pumpkin Sonic!
- In **Sonic 3 & Knuckles**, Sonic could stay grey or white if you went Super
  or Hyper again while he was fading back to blue. He now gets his colours back.
  Thanks to MILES!
- The treetops line up with the trunks in **Mushroom Hill Act 2** during the
  boss chase in Native widescreen. Thanks to TBirdMcG for spotting it! The dark
  static at the edges of the screen also stays out of the chase in both
  widescreen modes, including when the forest loops. The same fix applies
  to the scrolling section before the Lava Reef boss.
- Playing as **Sonic CD’s Sonic** in Sonic 1, Sonic 2 or Sonic 3 & Knuckles
  no longer cuts parts out of the music when you stand still, spin dash or
  use the Super Peel-Out. Thanks to HunterG-g7u and Wafi for reporting it!
- In **Sonic 3 & Knuckles**, you can now end a game while Angel Island is on fire
  and start Act 2 from Level Select without a crash. Thanks to Ralsei peluche!
- Starting a level in **native widescreen** uses less temporary memory. The engine
  prepares the objects at the edges of the screen without building a full set of
  drawing lists for each pose.
- In **Sonic 1 special stages**, the engine draws the player's tiles together.
  This cuts 15 draw calls from a typical picture of Sonic rolling through the maze.
- **Sonic 2 special stages** spend less CPU time checking the renderer's
  identity when the halfpipe fills with rings, bombs and shadows.
- In **Sonic 2 special stages**, neighbouring shadow tiles now draw together.
  This cuts the number of small buffer uploads when several rings appear at once.
- In **Sonic CD**, rocks, springs and other objects could pop into view late
  on the right in 32:9 Edge mode. Thanks to ★Nitr0 the p0rcupine★ for the
  report that led us to this fix!
- With the original title screen off, **Sonic CD** could get stuck during
  time travel, on the results screen or at Game Over. Skipping the title now
  starts a no-save game. Time travel also finishes if you turn back towards
  the first 3D ramp in **Palmtree Panic Act 1** just as the trip begins.
  Thanks to Flowery for reporting similar freezes!
- **Sonic CD** draws the scrolling scenery in special stages and the water on the
  title screen in batches when each scanline fills a whole number of pixels.
- The **Sonic 2 title screen** draws the rippling water and curved edge of the logo
  in batches at whole-number scales, cutting dozens of draw calls per frame.
- With **Sonic 2 sprites**, Super Tails' fur now glows while his gloves, shoes and tail tips
  keep their grey shading. His birds have white faces and flash yellow again. Thanks to MILES!
- **Sonic CD** now looks up each stage’s object numbers once. This cuts the work
  of checking monitors and time posts as you move through the level.
- In **Sonic 3 & Knuckles**, the Angel Island fire curtain, battleship and IceCap snow pile
  now draw groups of tiles together. This cuts hundreds of draw calls from busy pictures.
  Thanks to Q's Stuff and DanBanYT for reporting how slow the fire was on Android!
- In **Sonic 3 & Knuckles**, animated scenery in Angel Island, Flying Battery and
  Sandopolis takes less CPU time, including with mods like MICA and TALON enabled.
  The engine recognises unchanged sprite tiles without comparing every pixel again.
- **Sonic CD** spends less time drawing groups of rings on Android. Rings
  in a group share access to their renderer while the manager stays the same.
- On **Android**, Sonic CD now sends level art to the graphics chip in batches.
  Sonic 2 does the same for competition, special stage results and Hill Top's
  scrolling scenery. This cuts hundreds of small uploads when a level starts.
- With the frame limit on **Auto**, a screen switching between 60 and 120 Hz
  could briefly starve the audio queue. The game now keeps its update clock
  running while it checks the new refresh rate.
- **Audio and drawing** can now run together. When the audio thread is on, the engine can start drawing
  a frame while the thread finishes its sound. This now includes **Sonic CD** disc music
  and sound effects. Videos still play their sound on the game thread.
- With **Sonic 3 & Knuckles moves** in Sonic 2, Sonic, Tails and Knuckles stand properly on the Tornado
  at the end of Wing Fortress. They were showing pieces of a running pose. Borrowed characters also no longer flash
  a wrong pose when leaving Death Egg launchers, Flying Battery chains or Mushroom Hill swing bars,
  or as they stop in Sonic 1's ending.
- In **Sonic CD**, when only the timer changes, the game now refreshes just
  the clock digits. The other HUD tiles stay in place.
- In **Sky Sanctuary**, your partners now roll up out of the arrival beam where you can see them.
  They stayed invisible until they landed.
- The **window and Mac app icon** is now the current OpenGGF mark. The old round badge is gone.
- **Heroes mode** teams now finish the act even if a partner is still jumping back on screen
  when the leader passes the sign. In 0.8.20261229.1 a team member could also keep their
  Super colours. Thanks to MILES for reporting the partner who stayed yellow!
- **Returning Sonic partners** now land on top of the block at the Marble Zone boss
  and jump across the lava to catch up. They also jump over the open capsule
  instead of running against it until the results appear. Thanks to MILES for both reports!
- **Water surfaces** in Labyrinth, Chemical Plant, Aquatic Ruin and Hydrocity take fewer draw calls.
  The renderer draws neighbouring tiles together when they share the same settings.

## Mods

- **Discover** checks the Marketplace each time you open it. If a check
  fails, you can see what went wrong and choose **Refresh** to try again.
  Thanks to Amar Aliji for reporting this on Windows!
- **Flappy Tails 1.0.2** now shows the whole Egg Robo in Sky Sanctuary
  instead of just a flashing gun. Thanks to Amar Aliji for spotting it!
- **Putt Putt Paradise 0.1.2** draws its menu and score display in batches.
  The engine groups the title tiles and spends less time drawing the course
  while you line up a shot and watch it roll. On Android the menu
  now says “Tap to select”. Thanks to Q's Stuff for reporting the slowdown!
- [Robotnik’s Mansion](examples/robotniks-mansion/README.md) is in the source as an
  example and isn't in the Marketplace yet. Sonic and Tails now arrive together. Dodge the flying furniture while Tails builds a
  gadget from whatever he can find. The first guest gives you time to
  experiment, with hints if you get stuck. Shade the lamp, wait for a
  pair of eyes and pull the other way. The guests tug you across
  the rug and send the china flying. When a teapot turns red, watch for
  the cross on the rug and run. If you get hit, you can still catch your
  bouncing ring. Each boss gets a turn in the spotlight on a golden
  pocket watch. Follow the buttons above Sonic, take brass nuts back
  to Tails for three upgrades and look for a hidden sticker in each of
  ten rooms. You can tap the menus, doors on the map and guests in
  the sticker book. The original score uses instruments
  from your Sonic 3 & Knuckles game. The chase music follows you through
  doors and slows as you search. Each boss takes a different turn at the
  same brass call, with the hall clock ticking away underneath.
- **Example mod captures** now use the loaded ROM for SMPS tracks that borrow
  instruments from the game. If a track fails to prepare, the capture stops
  before it can record the stock music by mistake.
- In **Tractor Factor**, holding nitro against a wall in mid-air no longer sends
  you through the floor or ceiling. Thanks to MILES for reporting it!
- In **Boss Rush**, Super and Hyper colours keep cycling through pit stops between
  bosses in the same act. Super Sonic keeps his raised quills in Sonic 2. If you
  transform during the stop, your colours and poses change there too. Thanks to MILES!
- In **Boss Rush**, you can keep jumping on the way out of Hydrocity and still reach
  the next boss. A Bubble Shield could make the same stretch last forever in Marble
  Garden too. Thanks to MILES for reporting the endless floor in Hydrocity!
- **Mod Manager** reuses the layout of long reports while you read or scroll through Notices.
  The page still updates as new findings come in.
- **Mod Manager** opens faster when it needs to put a large collection of mods in dependency order.

## Setup

- **The desktop file picker** lists large folders faster when you're looking for a game.

## Android

- Unplugging headphones still mutes the game. Sound returns when you
  reconnect them, press a game control or come back to the game.
  Thanks to MILES for reporting this!
- Android can now prepare more of the code for title screens, level starts,
  Sonic 2's halfpipe and Sonic 3 & Knuckles bonus stages during installation.
- **Extras → Open-source licences** now wraps the notices to fit your screen in one pass.
- Opening **Sonic 1** and starting Green Hill takes fewer graphics calls. The engine
  sends groups of tiles together, including the scenery behind the title screen.
- **Sonic 2** and **Sonic 3 & Knuckles** upload menu artwork in groups to reduce
  pauses when opening a screen.
- With a mod such as **MICA and TALON** enabled, drawing the rings you drop when you get hit
  takes less work. The engine was checking which game supplied the drawing rules several times per ring.
  Thank you Ralsei peluche!
- On larger screens, **Sonic 3 & Knuckles** bonus stages now draw the scenery at the
  game's resolution before enlarging it, reducing the work for the graphics chip.
- If you import a mod in **Discover** that isn't from the Marketplace, OpenGGF now says so. On Android
  it explains that only Marketplace mods can be added. On a computer it tells you how to add your own.
  A damaged Marketplace download still says it could not be verified.

## Multiplayer

- **Time Attack** no longer opens your imported ghost files when you browse, host or join a room.
  Solo still picks up to seven matching ghosts to race alongside you.
- In **Time Attack**, players in an online room now show the correct ready status when you join.
  A ready update could arrive ahead of the player list and get lost.
- When you host a **Time Attack** room yourself, the game now groups ready updates for each new player.
  With everyone ready and using custom colours, those updates could disconnect somebody joining
  a large room. Online rooms get this part when the race server is next updated.

## Playback

- **Recording playback** uses less memory to check for desyncs. Opening a long recording could run out of
  memory before playback started, especially when both players changed inputs often.
- When you go back while **Playback** is loading, it stops scanning traces and skips the remaining
  recordings. It also allocates less memory when counting frames in long traces.
- **BK2 playback** needs less memory to load long recordings where the same buttons stay held across many frames.
- **BK2 movies** with Reset or Power columns now create fewer temporary objects when you load them or
  count their frames.

## Routes and Stageplay

- **Long input scripts** use less memory when you open a route or load a frozen input track in Stageplay.
  Repeats that would take a route past two million rows now report the limit without expanding every frame.

# OpenGGF 0.8.20261229.1

29 December 2026. A second set of fixes from player reports. Time Attack gameplay and
Mod API 0.8.0 are unchanged, so players on every 0.8 release can race each other in the
same rooms, and mods made for 0.8 need no changes.

## Gameplay and presentation

- **Angel Island** keeps the act 1 tune when you restart at the third star post. Once you beat
  Fire Breath, the act 2 tune comes back when invincibility wears off or you get air. Dying
  before the next star post now restarts at the beginning of act 2, as in the original. Thank you MILES!
- **Sonic 3 & Knuckles** remembers which star post you used when you return from a bonus stage.
- **Casino Night boss:** Eggman's claws open for the wide zap and close for the small spark when he drops at you,
  and they open and close around the electric ball he releases, as in the original. When you beat him, each claw
  drops off the ship instead of leaving a copy behind. Thank you MILES!
- **Super and Hyper on spikes:** spikes and similar hazards in Sonic 1 and Sonic CD no longer take a borrowed
  Super or Hyper character's rings. Thank you MILES!
- **Death Egg Robot:** both forearms and the shoulder fall away with the other parts when you beat it, and all
  eight follow the original's paths. Thank you MILES!
- **Angel Island restarts:** leaving or restarting while the zone name is on screen no longer
  crashes the next visit.
- **Hyper Sonic's stars** are white, not black and red, with Sonic 1 or Sonic 2 sprites. Thank you MILES!
- **Marble Zone:** the sky moves in five layers again instead of as one flat sheet. Thank you Wafi!
- **Knuckles in Sonic 1:** red badniks stay red instead of turning pink. Thank you Wafi!
- **Tails and Knuckles** get their own faces on the signpost and their names on the results screen in
  Sonic 1 and Sonic CD. Sonic 1 also names whoever collected all six Chaos Emeralds. Thank you Wafi!

## Mods

- **Boss Rush** no longer stops with an error when Super Sonic beats a Sonic 2 boss and runs on to the next one.
  He keeps his sparkles on the way there, too. Thank you MILES!

# OpenGGF 0.8.20261229

29 December 2026. Fixes from player reports across all four games. Sonic 1 acts
finish properly with Mica on Android, several bosses and rooms look right on wide
screens, and more Sonic 3 & Knuckles ROMs work with our mods. Time Attack gameplay
and Mod API 0.8.0 are unchanged, so players on every 0.8 release can race each other
in the same rooms, and mods made for 0.8 need no changes.

## Gameplay and presentation

- **Sonic 3 & Knuckles** draws the title screen and Data Select faster
  with Mica and Talon. On Android, even the fade into Angel Island
  could take several seconds. Thanks to Q's Stuff for the report!
- **Sonic CD** runs more smoothly with Tails and Knuckles borrowed from
  Sonic 3 & Knuckles. All games now reuse each character’s animation
  table. Thanks to Pumpkin Sonic for reporting the slowdown.
- **Boss Rush** keeps the left laser wall in Wing Fortress, so you can’t
  jump out of the fight and fall to your death. Casino Night keeps all
  four flippers and round bumpers when you run in from Aquatic Ruin.
  Thanks to MILES for both reports.
- **Boss Rush** no longer leaves a strip of the previous zone on the left
  of a wide screen when the next fight starts. Thanks to Amar Aliji,
  whose Oil Ocean report led us to spot it.
- **Death Egg Zone Act 1** now shows which of the six yellow lights you’ve
  hit in the wind tunnel. Each one turns red and stays red, even when a
  partner hits it. You can also see the explosions when you beat Red Eye.
  Thanks to MILES for both reports.
- **Lava Reef 2** no longer crashes when you leave a Bonus Stage at the boss
  checkpoint with Native widescreen drawing. Thanks to MILES for the report.
- **Sonic CD’s E key** now gives you all seven Time Stones when Debug tools
  are on. They count just like stones you’ve won: good futures, the good
  ending and Super Sonic if you’ve borrowed a character who can transform.
  It used to do nothing you could see or hear. Thanks to sonic52471 for the
  report.
- **Sky Sanctuary Act 1** no longer has blue blocks across the clouds in
  Native widescreen. Crouch beside Knuckles and face him after he’s
  lowered the bridge and he’ll wave you on. The Death Egg stays behind
  the tower as you run up it. All your partners now come through the
  teleporter at the start and run up the tower with you. Thanks to MILES
  for the pictures and the report about the missing third player.
- **Sonic 3 & Knuckles in Native widescreen** keeps the sky behind
  Marble Garden’s second boss and centres the planet in Death Egg.
  Approaching the gravity pads in Death Egg Act 2 no longer crashes
  the game or leaves Boss Rush waiting for the fight to start.
  Thanks to MILES, whose Sandopolis report led us to check the other rooms.
- **Heroes mode** — Take Sonic along and everyone who can turn Super
  joins the flight through The Doomsday Zone. Switch leaders in flight
  and the team still spends just one ring per second. Tails flies in his
  own colours, too. Saves now wait until you beat Doomsday to mark
  the game complete, even when Sonic started as a teammate.
  The first teammate who stayed behind flies the Tornado. If everyone
  flew and Super Tails came along, watch him catch the empty plane
  and turn back to normal in the cockpit. Thanks, MILES!
- **The Doomsday Zone** now shows the whole boss in widescreen. Parts
  of the ship used to disappear, and later the robot’s arms and the
  Master Emerald looked like they were floating on their own. Thanks
  to MILES for the report!
- **Sonic 2** — Collect all seven emeralds and Super Sonic now shimmers
  gold as he flies alongside the Tornado in the ending. Thanks, MILES!
- **Flying Battery Act 2** no longer shows scraps of the airship above the
  star post to the right of the laser fight on very wide screens.
- **Flying Battery 2** now returns from the last star post’s Bonus Stage
  without crashing. **Marble Garden 2** also keeps running at the lower
  star post near the boss with Native widescreen drawing. Thanks to MILES
  for the Lava Reef report that led us to both.
- **Sandopolis** now plays the golem’s music when invincibility wears
  off during the fight. The same goes for Super Sonic running out of
  rings. Borrowed Super forms in Sonic 1 and Sonic CD leave the boss
  music playing too. Thanks to MILES for the report!
- **Returning partners** can land on the same path as you again after gliding
  or jumping back in. Knuckles could fall through the upper track in Chemical
  Plant and end up on the one below. Thanks to MILES for reporting it.
- **Knuckles** now looks hurt when the boulder catches him as a partner in
  Lava Reef 2. He used to curl into a ball. Thanks to MILES for the picture.
- **The OpenGGF logo** on the games shelf now flaps its little wings as it
  flies through space. Look out for the golden Super O and the even rarer
  Hyper O, which changes colour and leaves an afterimage.
- **Sonic 1 on Android** now shows your results and moves on to the next
  act or special stage when Mica leads. The game could get stuck after
  the signpost turned, even when Mica played solo.
- **Android** could stop with an error and turn a mod off after a minute
  or two in Sonic 1, Sonic 2 or Sonic 3 & Knuckles. This could happen
  with Mica leading or even with Sonic in Mutator Lab.
  Thanks to Ralsei peluche for the signpost report that led us to both fixes.
- **Green Hill in Sonic 1** keeps its mountains and waterfalls when a mod
  moves the camera across the act in one go. At 320 pixels wide, parts of
  the scenery could turn into solid blue rectangles.
- **Sandopolis 1’s boss room** lines up again in wide pictures. With the Native
  widescreen setting (the usual one on Android) the pyramid was drawn to the
  left of the door and the Golem, with a strip of wrong tiles down the right
  side. Hydrocity 2’s crushing wall, Hill Top’s earthquake caves, Sandopolis 2’s
  boss and Sky Sanctuary 2’s island had the same fault. The pyramid also rises
  without jittering against the floor at any width. Thanks to MILES for the
  pictures.
- **Sonic 1’s special stages** now show the character you picked. Borrow
  Sonic, Tails or Knuckles from another game and you’ll see their own roll in
  their own colours, with Tails’s tails trailing behind him. The walls,
  bumpers and emeralds keep their usual colours. Thanks to MILES for the
  report.

## Mods

- **`OpenGGF-universal-all-mods.jar`** has retired. `OpenGGF-universal.jar` has Time Attack,
  Boss Rush and MICA & TALON. Get our other mods from **Mods → Discover**, or
  use **Import** with `OpenGGF-mods.zip` if you have no connection. Coming from
  the old JAR? Keep your `mods` folder and choose **Get all** in **Mods**.
- **Infinite Sonic** draws the score, rings and speed together. That saves
  hundreds of drawing calls per frame on PCs where the whole game slowed
  down. Thanks to Amar Aliji for the report and video.
- **Eggman’s Sky** and **Starpost Valley** can now start with a Sonic 3 &
  Knuckles ROM that has the original artwork but differs elsewhere. The same
  fix brings back missing pictures in **Slay the Robotnik** and **Flappy
  Tails**, restores Chaos Mode’s side games and lets Starfall Frontier,
  Robotnik Tower Defense and Hello Scene start. Thanks to Kofun, MILES
  and Amar Aliji.
- **Post Two Ambush** accepts both copies of Sonic 3 & Knuckles that
  differ only in the region letter. If you need a different ROM or
  settings, the title now tells you what to change instead of turning
  the mod off. It isn’t finished, so it isn’t in the Marketplace yet.
- **Slay the Robotnik 0.1.4** puts Eggman back in the cockpit of Flame
  Craft, Screw Mobile, Beam Rocket and Big Arm. Some copies of Sonic 3 &
  Knuckles showed the machines without their pilot. Thanks, MILES!
- **Eggman’s Sky** no longer prints the controls over the objective box
  after you land. In languages with taller letters the two take turns. This
  is version 0.1.3, which you can get from Discover.

## Android

- Drawing levels, menus and touch controls sends fewer commands to the
  graphics driver. The game reuses texture bindings and skips unchanged
  shader settings.
- **Mutator Lab** no longer rebuilds the whole list hundreds of times
  while drawing a single frame. **Mods** has its Back button again on
  both Discover and Installed. Thanks to WertyBusiness for reporting
  both problems.
- **Performance reports** show how busy the game thread was, where drawing
  took time and which cores and speeds Android let us see. They also separate
  time spent waiting for the screen from time spent waiting for the next
  update. The countdown no longer adds work to each picture. You’ll still
  see a message when the report is ready. Thanks to Ralsei peluche for the
  tablet reports!

## Modding and tools

- **Trace loading** parses level rows directly from the CSV line. This cuts
  temporary allocations during replay, especially on long recordings.
- **Gameplay capture and Boss Rush diagnostics** spend less time compressing
  PNG frames. The pixels stay the same and the files can be slightly larger.
  Requested stills use the final picture already saved for that frame.
- **Trace replay** reads each predecessor’s object, phase and ring events in
  one pass. Repeated segment checks reuse summaries while the recorded data
  stays the same.
- **Trace diagnostics** read common nearby-object records without building a
  temporary JSON tree for each one. Unrecognised fields still go through the
  full decoder.

# OpenGGF 0.8.20261228.1

28 December 2026. Opens the OpenGGF Marketplace, where you can get and update our mods
in the game, and gives playable mods their own cards on the games shelf. Slower
Android devices run faster from the first minute. There are also fixes across all
four games. Time Attack gameplay and Mod API 0.8.0 are unchanged, so players on
every 0.8 release can race each other in the same rooms, and mods made for 0.8
need no changes.

## Mods

- **The OpenGGF Marketplace** is open. **Mods → Discover** shows our mods with
  covers and descriptions, and gets, updates and removes them on Windows,
  macOS, Linux, Java and Android. Every mod there is made and signed by us,
  and the game checks it before it runs.
  - Time Attack, Boss Rush and MICA & TALON still come with every download.
    Our other mods are now separate, on Android too.
  - `OpenGGF-universal-all-mods.jar` still has every mod inside. This is the
    last release with that file. It can also get newer versions from Discover.
  - **To get back the mods you had switched on,** update, open **Mods** and
    choose **Get all**. Your choices, their order and your saves are kept.
  - **No connection?** Download `OpenGGF-mods.zip` from the release page on
    another device and pick it with **Import**. It has every mod in one file.
  - **Second Strike** and **Post Two Ambush** aren't in the Marketplace yet
    because they aren't finished. Discover will offer each one when it is
    ready. Until then you can play them in
    `OpenGGF-universal-all-mods.jar`. On Android they go away with this
    update, so wait with updating if you are in the middle of one.
- **Tractor Factor** keeps the tractor on the finish sign until the screen
  fades to black. The tractor turns through the bends on the IceCap
  snowboard run. The fuel gauge fades back in with the level after a crash.
  Other mods that run an act get the same fades for custom player
  sprites, signposts and HUDs.
- **Starpost Valley** shows the town when you walk off the farm. The screen
  used to stay black after the title card. You can also faint and wake up
  the next morning again.
- **Infinite Sonic** shows the game-over menu again when you die. You can
  restart the run or return to the title screen.
- **Second Strike** uses the requested ROM, character and partner when
  creating a launch profile.
- **The Typing of the Hedgehog** no longer lets a wrong pillar answer block
  the next attack. Word highlights, rescue scores, menu clicks and the
  custom dictionary path now match what you type, earn or select.
- **The Typing of the Hedgehog** saves progress separately if your profile
  is damaged and brings those scores back when you restore the original.
  A temporary read failure keeps results waiting for the next visit.
- **Playable mods** now have their own cards. Start Tractor Factor or
  Eggman’s Sky directly, or pick a Sonic game to play it as usual. Open
  **All cards** with L or the right bumper and pin the ones you play most.
  **Show card** in a mod’s details takes you to it. Pressing M on a mod’s
  card lists the mods for its base game. Thanks to MILES and
  Ralsei peluche, who switched a mod on and couldn’t find where to play it.
  Character mods and mutators still apply to the original games.

## Gameplay and presentation

- **Sonic 1 and Sonic 2 saves** now show CLEAR when you finish the game.
  Open the slot again to choose a zone. If your save is already on Final
  Zone or Death Egg, beat the boss there to earn the clear.
- **Super Sonic and Super Tails** now land on the plane at the end of
  Wing Fortress with Sonic 3 & Knuckles moves. In Sonic 2’s seven-emerald
  ending, Super Sonic flies alongside the plane instead of standing in
  mid-air. Thanks to MILES for reporting all three problems.
- **Sonic CD’s Sonic** holds on to bars and vines in Sonic 3 & Knuckles and
  uses his Tidal Tempest colours underwater. In Sonic 1, charging a Spin Dash
  against a monitor keeps Sonic curled up and releasing it breaks the monitor.
  Thanks to Wafi.
- **Sonic 2** shows the SEGA logo and title screen in full colour again
  after a demo. The screen could stay dark through the next two-player
  demo as well.
- **Hub music** now loops the Special Stage in Sonic 1, Options in Sonic 2,
  Data Select in Sonic 3 & Knuckles and D.A. Garden in Sonic CD. Data Select
  follows your soundtrack choice in Game Setup.
- **Switching games** no longer leaves an unused sound output open if the
  first frame plays before the speakers are ready.
- **Paused mods** keep their name on the hub card and when you’re asked
  whether to end the game.
- **The OpenGGF logo** spins into life on the games shelf. Leave it for
  a minute and the O and F fly through space, with the F’s tails spinning
  like a propeller. Pressing Start wakes the shelf without launching a game.
  Turn off **Hub screensaver** under **Settings → Display → Picture**.
- **Custom campaigns** made with Sonic 1 or Sonic 2 save the act you reached,
  not the one you just finished.
- **The startup notice** waits five seconds only once a day. After your
  first visit, tick **Don't show again** and continue to skip it on future
  launches. You can turn it back on in Settings.
- **Android** prepares the games' code while it installs OpenGGF, so slower
  phones and tablets run them faster from the first minute. Android 15 and
  later do this by themselves. On Android 10 to 14, OpenGGF offers to install
  itself again once. If you choose **Not now**, you can find it later under
  **More → Advanced → Speed up this device**. Thanks to Ralsei peluche for the
  performance reports.
- **Hold View** (Back, Share or Select) on any controller for one second
  to return to the games shelf, just like holding Escape. Pressing another
  button, pulling a trigger or moving either stick past halfway on that pad
  cancels the hold.
- **Linux on Wayland** now opens the game window when you start with
  borderless or exclusive fullscreen saved. Thanks to SYM.
- **Sonic 3 & Knuckles** can start a new act after you leave a demo while
  enemy art is still loading. The previous act could fill the queue and
  crash the game at the next title card.
- **Custom campaigns** resume at the next act after the results in
  Sonic 3 & Knuckles.
- **Time Attack results** use less memory on the host in busy rooms. The
  host builds just the rows it needs for the top ten or the page of
  standings you’re viewing.
- **Mutators** keep your existing preferences file if it cannot be read.
  Changes still work for the current session. Live rewind uses less memory
  by sharing unchanged mutator settings between frames.
- **Boss Rush** no longer flashes up the animal capsule as a custom run fades
  to the results. Thanks to EnGamer113.
- **Time Attack and Boss Rush** save new settings and custom routes separately
  if the original file is damaged or too large to read. Your next edit can
  replace a damaged recovery file without touching the original. Removing
  the original keeps your recovered settings and routes available.
- **Time Attack’s Competition menu** now uses less temporary memory by
  reusing each game's track list while you choose a race.
- **Sonic CD Metallic Madness act 3:** the opening boss doors clear the pipes
  from the arena wall again, as they do in the original. The pipes used to stay
  drawn in front of the fight. In widescreen the doors clear the whole visible
  arena.
- **Original sprite limits** no longer hide rocks, spikes, platforms, rings and
  enemies that should be on screen. Things beyond the edge of the screen were
  using up the limit, and a large team made it worse. As in the original games,
  they no longer count. Partners the original games never had don't count
  either. This applies to every game. Thanks to Wafi for the report.
- **Sonic 1** now shows Tails’ face and name on the lives counter when
  you play as Tails from Sonic 2 or Sonic 3 & Knuckles.
- **Sonic 1 special stages** show the birds and clouds, fish and bubbles
  and the chequerboard between them again. Thanks to Abdouxgo for the
  screenshots in [#1461](https://github.com/OpenGGF/OpenGGF/issues/1461).
- **Sonic 1 special stages** can animate 32 items at once. A busy maze
  could lose the emerald animation that ends the stage. Crossing empty
  space between a ghost block and its switch also cancels the switch.
- **The setup guide** checks for changes to your Sonic CD disc in the
  background on **Your games** and **Ready to play**. It used to search
  your ROM folder several times per frame, slowing down large libraries.
- **Resuming Sonic CD** picks up the rewind and debug settings you saved
  for the game in Game Setup.
- **Sonic CD’s animated logo** uses less CPU the first time each frame
  appears on the games shelf.
- **Sonic CD special stages** offer another time UFO if the clock drops
  below 20 seconds again after you break the first one. Keeping a minute
  of rewind history uses less memory, especially in widescreen.
- **Blue Spheres** lets a second player hold Jump without making Tails
  jump again on landing. Tails follows Sonic's jumps at the right time
  and reacts to yellow spheres under manual control.
- **Glowing Spheres** magnets wait the full 30 frames before grabbing
  you again. Triangle bumpers give you back your midair move.
- **Saving long recordings** uses less memory. Stopping a recording could
  previously run the game out of memory while it built the BK2 file.
- **Pausing a game** now hides its overlays on the main menu. Chaos Mode
  banners no longer cover the menu buttons.
- **BK2 recordings** load faster, especially long recordings with a
  desync check for every frame. The import size limits stay the same.
- **Japanese recording and playback details** can wrap after a Latin name even
  when there is no space before the next word.
- **Menus** use less CPU time and memory when fitting long names, scrolling
  file paths and wrapping recording details.
- **Fullscreen startup** now shows the game window with exclusive fullscreen
  saved on macOS and Wayland. This also fixes borderless startup on Wayland.
- **Sonic CD** can rewind while the big door opens in Tidal Tempest 2
  without crashing. The floor door in Palmtree Panic 2 closes on the
  same frame after a rewind.
- **Sonic CD rewind** uses less memory by sharing unchanged blocks of
  sound samples between checkpoints.
- **Star Light Zone** has its foreground girders back. In Sonic CD,
  Quartz Quadrant 2 changes its background scroll at the right point.
- **Recordings** no longer keep every frame in memory after you stop,
  even if the game can't save the file.
- **Sound** in Sonic CD now pauses with the game when you replace a Past
  track. Tidal Tempest prize rings chime on collection. In Sonic 1, you
  can hear Scrap Brain flamethrowers start just out of view.
- **The Playback browser** uses less memory to list long recordings. It
  checks each input log as it goes and loads the controller inputs for
  every frame when you start playback. A malformed Power or Reset field
  now marks just that recording as invalid, keeping the others visible.
- **Rewind** brings back the flood and rumble in Labyrinth Act 3.
  A newly spawned object waits for its first turn before it can hurt
  you, companions keep their last input and later tile edits redraw
  the right cells. PAL games now keep 50 frames per second of history.
  Adding objects past the old placement limit in an edited level keeps
  their state through rewind. Stageplay reports the right carried items
  when seeking to a checkpoint where the holder was visible.
  Reloading a mod also lets go of its old classes in the rewind cache.
- **Screenshots** now capture the whole game picture when the window has
  black bars. F12 skips empty frames while the window is minimised.
  Saving settings keeps an unreadable number in the file so
  a mistyped music volume no longer becomes a permanent mute.
- **Sound Select** in Sonic 1 now goes up to CF, so you can play effects
  such as Jump and Signpost.
- **Speed shoes** now give Sonic 1 songs the right timing, including
  Invincibility, boss fights and Act Clear. Sonic 2 keeps the outgoing
  song's tempo during a fade and starts the boss music at normal speed.
  In Sonic 3 & Knuckles, the extra life jingle plays at normal speed
  and the stage gets its previous tempo back. Getting air in a boss
  fight brings back the boss music. Rewinding to the start of a fade
  keeps its timing.
- **Sound effects** in Sonic 3 & Knuckles now keep the slide going when
  you lose rings and leave the turbine quiet after Stop SFX. Finished
  samples release the DAC and a reset stops the SEGA sample.
- **Replacement music** stays silent if you cancel a fade-in before
  the first step. A broken sample is retired after one failure. Rewind
  audio settings too large for a stereo buffer fall back to 10 MiB.
- **Sonic CD** uses less memory when loading scenery and objects after time
  travel or at the start of an act.
- **Sonic 3 & Knuckles** marks your save as clear when you finish the game.
  Replaying an earlier zone keeps that ending. You can pick the last zone
  you finished, including Sky Sanctuary as Knuckles. Data Select shows
  the zone number as you scroll and the right portrait on a clear file.
- **Rewinding in Oil Ocean** restores how far each player has sunk, so you
  have the same time left to jump out. After a rewind the camera follows
  you out of the boss arena as it did on the first pass.
- **Mystic Cave** stops the rumble when the drill stops shaking the screen,
  even if you rewind during the descent.
- **Sonic 2** reuses sprite texture space when you restart Hill Top or Metropolis.
- **Sonic 2 REV00** loads the correct sprites for two-player stages, results
  and custom character endings. The signpost and special stage background
  no longer read the wrong tables and crash.
- **Sonic 2** ignores sound effect requests past the end of the ROM table.
- **Sonic 2 special stages** restore the right colours when you rewind across
  the entrance. Stars glitter and each checkpoint rainbow picks up where the
  last one left off. Rings and bombs hold their poses as they approach, then
  switch to sparkles or explosions on the tick after contact. Touching a bomb
  while blinking sets it off without another hit or ring loss sound.
- **Sonic 2 backgrounds and water** keep the scenery aligned during boss shake
  in Aquatic Ruin and Mystic Cave. Casino Night ripples and Oil Ocean heat
  haze use the original clock. Water in Chemical Plant and Aquatic Ruin
  follows the wave animation even when a frame is drawn twice.
- **Sonic 2 competition** keeps the slow-motion unlock and plays the countdown
  warning when the player still racing has eleven seconds left.
- **The Sonic 2 ending** restores the wait before the first photo, the sky
  fade, cloud and bird motion, Tails’ colours and the flight paths for Tails and Super Sonic.
- **Sonic 2 title and results screens** keep the final entrance pose, avoid a
  flash when skipping the intro and restore the emerald flash and bright whites
  in special stage results. Title cards can reload a missing zone name.
- **Sonic 2 editing and debug tools** show idle springs in the correct pose,
  mark both harmful Hill Top lava surfaces red and award the emerald gate's
  ring count for your stage and team when you finish a special stage with End.

## Multiplayer

- **Sitar Hero** gives both players the autoplay rests. The full dialogue
  box accepts clicks, and returning from settings keeps the results tally.
- **Racing server moderation** checks one item by ID before recording a
  decision. Filtered lists now load only matching records from SQLite,
  so a long history takes less time and memory to search.
- **Super Sonic Bros** back throws launch behind you, buffered get-up
  attacks work, and pausing no longer repeats attack effects.
- **Time Attack** now groups roster updates for a player whose connection
  falls behind. Since 0.7, several players finishing together could fill
  that player's queue and disconnect them. In direct rooms, the progress
  estimate also drops a run if the player resets after a delayed update.
- **Time Attack** lets you use the lobby menu and leave the room while the
  title card is showing.
- **Relay rooms** now close a failed connection and report the error if the
  client cannot send its first message. Joining used to hang.
- **Large racing rooms** use less temporary memory when choosing which
  nearby ghosts to send to each player.
- **Multiplayer stats** let server operators see how many people are racing
  together, how many finish and where joins or races fail. The report covers
  the last seven UTC days without listing individual players.

## Installation

- **ROM folders** with several copies of the same game use less memory at
  startup. OpenGGF still prefers a verified copy, then the first in name order.
  OpenGGF retries cancelled checks and won’t use a changed lock-on dump
  for another game.
- **Crash reports** can open the issue form even with a long list of mods.
  The crash screen also shows the full button labels in every language,
  even in a 4:3 window.
- Closing a ROM now reports a read error to any remaining readers.
- Sonic CD reads several blocks of a CHD together to shorten the wait when
  loading an act or travelling through time.

## Modding and tools

- **Disassembly citation checks** index file names once per scan and read
  references in batches. The commit hook reads the staged files first and
  only opens the disassemblies when a file can introduce a stale citation.
- **Packaging** the engine for local play, Stageplay, RenderDoc, benchmarks
  and distribution skips the test compiler. The test jobs still compile and
  run the same suites, and the creator kit still builds and checks the SDK.
- **Rewind checks** now report 228 object types whose cited tests no longer
  demonstrate a restore. The sweep lists these separately from isolated checks
  and the 38 remaining graph test references.
- **MICA and TALON** art tools find the indexed sheets, ending poses and title
  art in the example again. The TALON family review accepts a generated sheet
  with `--sheet`.
- **The FM capture validator test** uses a fresh folder each time and
  leaves earlier results alone.
- **Android portability checks** compile bundled shaders in batches and
  rerun a failed batch one file at a time to identify each error.
- **BK2 playback** uses less memory when loading recordings with long
  stretches of unchanged input. Every frame keeps its original number.
- **Sonic 2 pressure checks** can retry a failed TraceChaser extraction
  without picking up partial files from the previous attempt.
- **Java 25 builds** spend less time compiling the large rewind and editor
  tables. The generated classes are unchanged.
- **Promo audio** rejects WAV files with the wrong sample width before
  mixing. Previously a 24-bit recording could come out as noise.
- **Playable art verification** rebuilds frames in a temporary folder, so a
  mismatch leaves your PNGs and manifest intact. The MICA check reads its
  recipe from the production folder.
- **Gameplay captures** and the mutator stage probe write audio in blocks.
  This cuts file operations without changing the samples or their timing.
- **Bundled mods** keep their own classes and resources when two project
  folders share a name.
- **The PowerShell character sample** writes the runner image inside the
  copied project even after you change folders with `Set-Location`. Both
  sample scripts refuse an existing output folder to protect your edits.
- **Zone analysis** keeps introductory notes and fenced examples when you
  normalise a spec. Repeating the command keeps the same file contents.
  A failed write leaves the original in place.
- **Git hooks on Linux and macOS** read changed files in batches when
  checking file sizes, local paths and changes to the Mod API.
- **Flying Battery captures** protect accepted images and receipts. You can
  retry a rejected capture in the same folder. The previous rejection goes
  into a `rejected` subfolder beside the new receipt.
- **Mods** that return no frame decision or player input now go through the
  usual mod error handler, which identifies and disables the faulty mod.
- **Scene images** over 4,096 pixels on either side are rejected before decoding.
- **Route editing** accepts large repairs, and the one-hour limit also covers
  workers that stop reading or sending data.

# OpenGGF 0.8.20261228

28 December 2026. Fixes from player reports: crashes in Sonic 3 & Knuckles, Boss
Rush on Android and games with a borrowed Tails, Sonic 1 and Sonic 2 saves that
opened the wrong act, and more than twenty faults in bosses, borrowed characters
and larger teams. Time Attack gameplay and Mod API 0.8.0 are unchanged, so
players on all five 0.8 releases can race each other in the same rooms, and mods
made for 0.8 need no changes.

## Crashes

- **Sonic 3 & Knuckles** no longer closes near the end of Angel Island act 1 or
  the start of Hydrocity act 1 on Windows, Linux and Mac when rewind is on. The Ice
  Cap mini-boss had the same fault. Thanks to Amar Aliji for the crash report.
- **Boss Rush** no longer crashes on Android when you start a custom order.
  Thanks to MILES.
- **Super Tails** can call his four Flickies in Sonic 1 and Sonic 2 without
  crashing the game. Hyper Sonic's stars also appear in both games. Thanks to
  sonic52471.

## Saves

- **Sonic 1 and Sonic 2 save slots** open the act you reached, not the one you
  just finished. This also covers Scrap Brain's fall into act 3, the way up to
  Final Zone, giant ring special stages and the Tornado flights. A slot saved
  before this update still opens one act early, so you replay that act once.
  Thanks to Ralsei peluche.

## Teams and borrowed characters

- **Teams with several followers** stay together when you finish an act on the
  move. Extra followers could keep running through the results, get left behind
  or start the next act walking the wrong way. Thanks to MILES.
- **Heroes mode in Sonic 2** shows the leader on the lives counter, signpost, act
  results and Continue icons. If you take Tails into Sky Chase, Sonic flies the
  plane so you don't see two Tails. Thanks to MILES.
- **Heroes mode in Sonic 3 & Knuckles** gives Tails his Super speed and colours
  with the seven Chaos Emeralds. The team spends one ring a second, even when you
  switch leaders. Thanks to MILES.
- **Super Sonic** uses Sonic 2's Super poses and colours when you pair his Sonic 2
  sprites with Sonic 3 & Knuckles moves, in either game. Thanks to MILES.
- **Tails** has his two tails again when Sonic 2 borrows him from Sonic 3 &
  Knuckles, and his lives icon no longer has a red face after a Heroes mode
  switch. Thanks to sonic52471.
- **A borrowed Sonic** keeps his own colours after Angel Island's plane intro.
  Sonic 1's Sonic used to come out of it slightly paler. Thanks to Pumpkin Sonic.
- **Angel Island's intro** keeps its scenery intact when you play as MICA or
  another mod character. Thanks to PappyGD and Ralsei peluche.

## Levels and bosses

- **Wing Fortress** can be finished when Tails has his Sonic 3 & Knuckles moves. He
  could start flying during the automatic jump, miss the plane and fall. Thanks to
  MILES.
- **Aquatic Ruin** shows the bushes Sonic and his teammates run behind. Parts of
  the team could disappear into bare brickwork, and the same bushes kept
  repeating along the level. Thanks to MILES.
- **Sonic 2** shows Eggman in the Oil Ocean submarine again and changes his
  expression as he escapes Emerald Hill. Casino Night bumpers and bonus blocks
  bounce the teammate who touched them, even with several followers. Thanks to
  MILES.
- **Sky Chase and Wing Fortress** show the pilot's full animation in Sonic 2.
- **Launch Base** keeps its lift intact when you play straight through to act 2 in
  widescreen, and Knuckles no longer reappears after he falls. Partners fall when
  the ledge beside the Egg Mobile disappears. Eggman also loses his dazed look as
  he flies away from **Mushroom Hill**. Thanks to MILES.
- **Marble Zone's boss** in Sonic 1 has upright flames that spread over the
  platform, and the nozzle under Eggman's ship flashes with the rest of it when you
  hit him. Thanks to Amar Aliji.
- **Sonic CD** keeps the time travel tunnel centred in widescreen (thanks to
  EnGamer113) and no longer shows a strip of bare background past the end of
  Palmtree Panic (thanks to Noah_games).

## Boss Rush

- **You can Spin Dash and jump between fights** without getting stuck on an endless
  stretch of floor, and the floor stays under you after Casino Night. Thanks to
  MILES.
- **Sonic 1's Marble Zone grass and Scrap Brain bridge** stay in view as you run on
  to the next fight. Thanks to EnGamer113.

## Example mods

- **Eggman's Sky** tells you which Sonic 3 & Knuckles files you need if it can't load
  Eggman and the Egg Mobile. You could start an expedition with a grey box for a
  ship. Thanks to Jouyoku "Kofun" Metaxas.

## Android

- **Menu music** plays when you turn it on in Settings, and comes back when you
  return to OpenGGF from another app. If you unplug your headphones, it stops until
  you select another game or launch one. Thanks to ★Nitr0 the p0rcupine★.

# OpenGGF 0.8.20261227.1

27 December 2026. A small update that fixes crashes in the two-player games and
two Android faults. Time Attack gameplay and Mod API 0.8.0 are unchanged, so
players on all four 0.8 releases can race each other in the same rooms, and mods
made for 0.8 need no changes.

## Crashes

- **Sonic 3 & Knuckles Competition** races start again from the game's own
  **Competition** menu. The arenas also start in Time Attack and LAN races with
  Native widescreen drawing.
- **Sonic 2** and **Sonic 3 & Knuckles** no longer crash when you return to the
  title after playing a competition stage. This includes using Back on Sonic 2's
  2P level select after a game over.

## Android

- **Add your games** now opens the Android file picker after you skip setup
  and restart without a game. You can also choose a Sonic CD .chd from its
  game card and import games from Settings → Files.
- **Mods** that fail while you play are switched off on Android 10 to 13, as
  they are elsewhere. The error could close the app instead.

## Borrowed characters

- **Sonic 1's and Sonic 2's Sonics** hang by their hands from the vines and bars
  in **Sonic 3 & Knuckles**. The last update drew them lying sideways.

# OpenGGF 0.8.20261227

27 December 2026. Fixes crashes and lost saves in 0.8, reduces the work each
frame takes on Android, and corrects Sonic CD's goal posts, generators and good
endings. Time Attack gameplay and Mod API 0.8.0 are unchanged, so players on
all three 0.8 releases can race each other in the same rooms, and mods made
for 0.8 need no changes.

## Crashes and lost saves

- **Sonic 2 with a borrowed game:** the first title screen demo and
  **2 PLAYER VS** no longer crash when **Borrow from** is set. The demo starts by
  itself, so waiting on the title screen was enough to crash 0.8. These
  two-player acts now always use Sonic 2's own Sonic and Tails. Borrowing comes
  back when you return to the title screen.
- **Rewind in Sonic 2:** letting go of rewind while a song is still loading no
  longer closes the level.
- **Sonic CD title screen:** holding A after the cloud cheat no longer crashes.
- **Slay the Robotnik** no longer crashes when you land on the boss at the end
  of an act. You can also return to the title after a victory or defeat.
- **Bonus stages and credits demos** that can't be read now show the error
  screen instead of leaving the game stuck in a fade. Leaving a bonus stage during
  its title card no longer carries that bonus into the next game you start.
- **Mods that return you to a game's title screen** now show it. The screen used
  to stay black and block Start.
- **Level editor:** **Import art** works in every desktop download, and **Export
  playable campaign** works in the JARs again. Choosing either one in a JAR used
  to close the game.
- **Sonic 3 & Knuckles saves:** choosing a save the game cannot read in Delete
  mode now leaves it untouched. It used to be deleted without asking.
- **Saves in custom campaigns:** continuing a save whose zone is missing no
  longer overwrites it. Campaigns can save past the third act, start from a
  borrowed Data Select in Sonic 1, and carry on after the results in
  Sonic 3 & Knuckles.
- **Your mod choices** survive a temporary read error. If OpenGGF can't save them
  safely, the **Mods** page tells you to check access to `modstate.json` and
  restart.
- **Display settings** survive a restart when you also change the object slot
  limit.
- **Eggman's Sky** opens expeditions it used to refuse after a warp, saves your
  current position, and leaves cargo that doesn't fit at the wreck. If **Save and
  Quit** fails, the menu stays open so you can try again.
- **Starfall Frontier** keeps saves made just as an enemy falls, and keeps its
  backup when it can't read it.
- **The Typing of the Hedgehog and Super Sonic Bros** no longer overwrite
  profiles or records they can't read. The Typing of the Hedgehog also keeps your
  score when it can't write the result.
- **Three Islands** keeps your party when **Retry** can't read its save.
- **Starpost Valley** can finish the winter evaluation after you load a farm. A
  full bag no longer costs you harvests, finds or one-time rewards.
- **Will It Run?** ignores save commands during demos, and can save on the next
  map after you take a hit near the exit.
- **Boss Rush and Time Attack** no longer overwrite custom routes or settings
  they can't read. Boss Rush keeps its save warning visible on the results screen.
- **Mutator Lab and MICA and TALON** can save their settings on Windows. If a
  save fails, you can still start, resume, restart or return to the games menu.
- **When OpenGGF closes after an error, the next launch says so.** On Windows,
  Linux and macOS, some errors used to close the game with no message and no
  file. OpenGGF now tries to save a crash report in `crash-reports/` first. The
  games menu names the report the next time you start. A crash inside a graphics
  driver is not covered.
- **When a mod fails, the games menu says so.** It names the mod that was turned
  off and the crash report saved for it. This works on desktop and Android.

## Android

- **Sound after a stall:** the app skips sound that is still waiting after a
  long pause in play, and drops old sound when another app takes over the
  speaker.
- **Short stalls:** with FPS and Display Pacing on Auto, the app can draw fewer
  pictures for a moment so the game and sound catch up.
- **Less work per frame:** sound is prepared on a second thread, and the sound
  chips, terrain, sprites, on-screen counters, touch controls and menus take less
  processor or graphics time. How much this helps depends on the phone. We have
  measured it on one phone and on emulators.
- **Performance (Fast FM)** is a new choice in the setup guide. It uses a 4:3
  picture and turns off rewind and interpolation. The guide also says that
  **Stock** needs more processor time, because it uses Accurate FM.
- **Performance report:** on the main menu, open **Advanced → Performance report**
  and play for 30 seconds where the game slows down. The report describes your device
  and how fast the game ran. It is a text file that stays on your phone unless you
  choose to share it.
- **Show performance panel:** this new switch under **Advanced** opens the timing
  panel that desktop players open with **P**. It stays on while you play. Its
  text is in English for now.
- **Main menu:** it is centred and fills the height between display cutouts and
  gesture bars, with the wide layout on wide screens.
- **Pausing** waits for Sonic 3 & Knuckles Competition and Sonic CD saves to
  finish, even if you haven't opened a save slot yet.
- **Memory:** with rewind off, the app no longer reserves about 11 MiB for a
  60-second sound history.
- **Loading a level** does less work to prepare the players' sprites.
- **Starting up:** the loading text stays still until the first picture appears.

## Teams and borrowed characters

- **Super partners:** a Sonic or Knuckles partner no longer turns Super alone and
  uses up your rings. Only you can start it, as in the original games. Heroes mode
  teams still transform together.
- **Sonic 1's Sonic in Sonic 3 & Knuckles** no longer turns invisible on Angel
  Island's vines and other moving parts of the levels. He uses the nearest
  Sonic 1 pose.
- **Team icons:** **Game Setup** shows Sonic's icon again when your Sonic 1 ROM is
  the first release (REV00). Sonic CD's icon, and borrowing Sonic from Sonic CD,
  no longer wait for a full check of a disc that has already passed.
- **Solo mod characters:** switching to one no longer leaves followers behind
  from your last team.

## Sonic 1 and Sonic 2

- **SEGA screens in widescreen:** the white background fills the screen and
  fades out with the logo. In Sonic 2, Sonic now dashes in and out at the real
  edges of the screen.
- **Tails in Sonic 2:** finishing an act as Tails alone shows his continue icon
  on the results screen instead of Sonic's.

## Sonic 3 & Knuckles

- **Save select** keeps its normal colours when you open it again after going
  back to the title screen.
- **Angel Island intro:** the lives icon returns to its normal colours when
  Sonic uses another game's sprites or moves. It used to stay gold.
- **Competition menus and results in widescreen** keep their 4:3 shape in the
  middle of the screen instead of stretching. The **Blue Spheres** menu and
  results in **Extras** do too.
- **Blue Spheres stages in widescreen** no longer show a thin blue strip beside
  the right edge of the stage.

## Sonic CD preview

- **Goal posts and robot generators** are drawn in every zone and time period.
  Most stages left them invisible or drew them from the wrong tiles. The same fix
  restores missing spikes, floating blocks, springs, water door splashes and two
  swings in Palmtree Panic act 2's past.
- **Enemies and platforms** outside Palmtree Panic no longer show the wrong tiles
  for a moment as you cross into the next area with interpolation on.
- **Good futures:** winning the seventh Time Stone at the end of act 2 now takes
  you to the good future boss. The results screen shows the whole message again,
  including "FUTURE IN ZONE" and the number.
- **Things you have changed stay changed:** a destroyed robot generator leaves
  its wreck on screen, and broken monitors stay broken when you backtrack.
- **Time travel:** passing a goal clears any time travel you had armed.
- **Collision Chaos:** you can see Amy while she waits for you. She and Metal
  Sonic turn as soon as you cross their path. Restarting the act after Metal
  Sonic takes her no longer repeats the chase.
- **Sounds:** checkpoints, the giant ring and exploding robot generators play the
  sounds they were missing.
- **Stardust Speedway act 3 in widescreen:** the background street lamps no
  longer slide near the ends of the act.
- **Colours:** Metallic Madness stops cycling its colours as the final boss scene
  fades to white, and Tidal Tempest's geyser sets the water colours when it
  appears.
- **Disc errors:** OpenGGF tries a CHD block that fails to decode again before giving
  up. If it still fails, the launch screen names the file, block and codec and
  points to **Settings → Files**. 0.8.20261226 said **ROM NOT FOUND** even when it
  had found the disc.

## Boss Rush and Time Attack

- **Boss Rush arenas:** the left side of the Casino Night and Chemical Plant
  arenas is whole again when you run in from the previous fight. Flat ground used
  to replace the bowl, wall and pinball pieces for the whole fight.
- **Boss Rush** never shows an act's Egg Capsule. After the Ice Cap, Mushroom
  Hill and Sandopolis act 2 bosses it used to appear on the way to the next
  fight and then vanish.
- **Time Attack** can race your 0.7 act ghosts again. Beat your old time and the
  original goes into an archive beside the new record. Damaged or newer ghosts
  are kept there too, so you can carry on saving best times.
- **Retry key:** Time Attack recovers your latest retry key from an older
  installation. Back cancels choosing a new key, and leaving a solo run no longer
  starts a retry.

## Mods

- **Slay the Robotnik:** you can leave a Starpost when your relics rule out every
  action. Losing your last HP in an event uses a spare life or ends the run. Shop
  discounts and several combat bonuses now do what their descriptions say.
  Continuing a run keeps your Tornado offers and skipped rewards.
- **Starfall Frontier:** menu and toolbar clicks match what is on screen, and
  treasure rooms no longer bury shrines.
- **Starpost Valley:** you can dig in town again, and leaving a contest early no
  longer awards a prize.
- **Three Islands:** comparing gear no longer lowers HP or EP, and battle effects
  last for the turns they promise.
- **The Typing of the Hedgehog:** **Endless** stays endless after a retry, and the
  arrow keys work in the pause menu after you have been typing.
- **Super Sonic Bros:** timed matches count a fall in the last second. A
  disconnected controller no longer traps you in the menu.
- **Sitar Hero:** either player can bend a shared part, and a guest can retry from
  the pause menu.
- **Putt Putt Paradise** shows guests the score for the hole they just finished.
- **Sonic Survivors:** defeating the boss also clears enemies you hit just before,
  **Elite Horde** applies to the opening wave, and the starting level bonus shows
  the right number.
- **Flappy Tails** clears the Super Tails banner when you restart and announces a
  medal only when you earn a new one outside practice.
- **Act Practice** keeps your ghost between retries and clears it when you change
  games.
- **Robotnik Tower Defense** accepts clicks up to the edges of its menu buttons.
- **Will It Run?** stays silent when you change the look of a paused game.
- **Hello Scene** lets the runner stop when you click at the edge of the screen.
- **Discord** shows the name of the mod you are playing, for mods that add a
  game, scene, mode or level.
- **Opening the OpenGGF JAR as a mod** now explains that it is the game itself
  and how to start it.
- **Starting up:** mods that are switched off are checked when you open **Mods**
  instead of at every launch.

## Multiplayer

- **Room browser and race display:** the browser handles quick page changes, and
  distant runners and long lap lists stay visible.
- **Official rooms** no longer accept a build with local changes, or one that
  doesn't know which commit it was made from, as an official release. The
  release downloads still race each other as before.
- **For people who run their own racing server:** the server code now repairs
  damaged recordings on upload and retries when it can't save a verdict. One
  failed maintenance step no longer stops the later ones, and malformed admin
  requests are refused. The public server hasn't been updated with these fixes.

## Installation and tools

- **Opening a JAR with an older Java version** tells you which version opened it
  and links to Java 25. This works with Java 8 to 24. Windows used to say only
  "A Java Exception has occurred."
- **Recording:** a broken `PATH` entry no longer interrupts startup while OpenGGF
  looks for FFmpeg. If FFmpeg stops taking frames, the recording stops instead of
  freezing the game.
- **Route editing** keeps a stopped repair with its own route. Finishing a save no
  longer overwrites goals you changed while it was running.
- **Debug shortcuts panel:** it no longer grows every frame.
- **Mod guides:** a new lesson shows how to [make a one-button game in 30 minutes](docs/modding/quickstarts/sweet-spot.md).
  Several examples in the other guides that didn't build are corrected.

# OpenGGF 0.8.20261226

26 December 2026. Fixes three crashes in 0.8.20261225, four Boss Rush fights
that could break, and modified Sonic 2 ROMs that wouldn't start. Time Attack
gameplay and Mod API 0.8.0 are unchanged, so players on the two versions can
race each other in the same rooms.

- **Teams with two partners:** the title screen no longer stops with "Mod key
  must contain exactly one colon" when a team has more than one partner.
- **Super Sonic in mods:** loading Super Sonic's sprites no longer uses up the
  memory on a phone. This crashed Super Sonic Bros when Sonic broke a Super
  monitor. It could also affect Slay the Robotnik and Three Islands.
- **Blue Spheres:** clearing a stage as Sonic no longer runs out of memory on
  a phone. This was the Blue Spheres game in **Extras**. Special Stages in
  Sonic 3 & Knuckles weren't affected. On wide screens, the stage is also back
  in the middle instead of over to the right.
- **Boss Rush:** the Chemical Plant, Casino Night and Metropolis bosses no
  longer vanish when you run in from the previous fight. That left the arena
  locked with nothing to hit. The Mystic Cave fight no longer crashes after
  the same kind of arrival.
- **Modified Sonic 2 ROMs:** a ROM whose sound driver has been changed starts
  again instead of stopping with "Could not decode Sonic 2 PSG envelopes". Some
  notes play without their volume changes. For full sound, use an unmodified
  World REV00 or REV01 ROM.
- **Sonic 1's Sonic:** he now curls into a spinning ball while charging a Spin
  Dash from another game. Before, he stood still or ducked.

# OpenGGF 0.8.20261225

25 December 2026. Changes since [0.7.20261105](CHANGELOG.0.7.md).
For downloads, upgrade instructions and known limits, see the
[release summary](docs/changelog/v0.8-release-summary.md).

## Frame-deadline performance

- **Frame allocations:** Packed sprite and rewind data, faster native object callbacks,
  and reuse of atlas samples reduce allocation during gameplay with rewind enabled.
  The Angel Island rewind benchmarks allocated 26–28% less.
- **Audio and loading:** Fast FM reuses operator levels between changes and
  skips amplitude modulation calculations at zero sensitivity. The PSG emits
  level changes as they occur and filters a centred signal once. FM resampling
  processes ready samples in pairs, and cartridge decompression and Sonic CD media
  decoding do less work. Level object art loads on first use. S3K prepared act
  transitions and death/zone-entry reloads now also decode registry-driven standalone
  object/boss art (and reload level-art sheets) off the frame thread via
  `LevelLoadPreparer`, validating ROM/zone/act identity before single-use frame-thread
  registration and falling back synchronously on miss.
  If the game catches up after a stall, the speakers skip stale sound
  with a short crossfade so effects stay in sync. Recordings and rewind
  keep the full audio.
- Sonic 2 can decode the next act on a worker during seamless transitions,
  with synchronous loading on the install frame if the build is unavailable.
- **Tile rendering:** The gameplay renderer reuses known framebuffer state, and
  level transitions reclaim unused atlas slots. `shader_tilemap.glsl` samples
  the atlas page recorded for each tile. The 800-pixel Sky Sanctuary and the
  Palmtree Panic benchmarks ran without atlas overflow warnings.
- Rasterize oversized background planes at screen width while preserving their parallax wrap, water effects and sprite-priority masks.
- Reuse the engine's default stencil for native sprite coverage, avoiding per-pass stencil copies.
- Split the object execution loops into smaller phases, so loading a new object type no longer forces a long recompile of the whole loop.
- Skip palette sampling for tile priority masks and colour transforms for sprites with default hue and tint.
- Reduced temporary allocations during sprite preparation, SAT replay, and hardware timing service.
- Smooth out Sonic CD's title and special stages on Android. The renderer
  uploads the moving clouds and the edges of the floor in batches, so the
  music keeps up. On a Galaxy S21 Ultra the title went from about 29 to 60
  frames per second.
- Fill the black gaps along the horizon in Sonic CD's widescreen special
  stages. The sky in the eighth stage now reaches both edges too.
- Extend Sonic CD's title scenery on widescreen displays. The moving
  clouds, coast and sea now reach both edges. The logo and menu stay in
  the centre, and the 4:3 view keeps its original framing.
- Fill the sides of Sonic CD's opening movie in widescreen. The patterned
  border around the picture now carries on out to both edges of the
  window, in the attract sequence and in Visual Mode.
- Keep Sonic CD's backdrops still in native widescreen while a level's title card
  leaves. The background moved sideways for about a third of a second and then
  moved back, just before control began. It also moved when the player died, or a
  time warp began, close to either end of a level.
- Remove thin dark lines across Sonic CD's title screen and special stages.
  They showed at some window sizes, and which ones depended on the graphics
  hardware.
- Sonic CD reads CD-DA in smaller batches, spreading CHD decompression across playback frames.
- **Rewind playback:** Batched multi-step backward rewinds into a single target restore,
  skipped redundant segment-boundary rollback/trailing captures and restores, cached dynamic
  object recreate plans and class lookups, memoized unchanged S3K title-card and collision-layout
  snapshots, batched and deduplicated AniPLC tile and palette texture uploads (a palette row
  counts as uploaded only after the GPU write, and releasing a scoped palette bank always
  clears its rows), and cached
  display shader uniform locations.
- `RouteFrameBudgetProbe` can profile Sonic CD routes from a user-supplied disc, with the same frame CSV, audio and rewind options as cartridge routes.
- **GL uploads and state queries:** instanced pattern batches append to one
  streamed instance buffer and drain `glGetError` only when
  `-Dopenggf.gl.drainInstancedErrors=true` asks for it. The level renderer reuses
  a confirmed viewport instead of querying it every frame. H- and V-scroll tables
  upload changed lines through a pixel-unpack stream and skip unchanged frames;
  the arena mask and pattern lookup keep persistent storage and skip unchanged
  uploads.
- **Sprite tables:** the SAT mask post-pass visits only the entries that cover
  each scanline, in slot order. Unchanged sprite submissions reuse their admitted
  pieces per graphics manager, the HUD submits its tiles directly, and published
  presentation frames share unchanged columns while staying immutable. Output is
  unchanged.
- **Solid contact and object dispatch:** solid checkpoints seal one compact
  contact map instead of copying it, water-schedule calls present a key claimed
  once instead of walking the caller stack every frame, and native object draw,
  refresh and mapping loops run without per-object lambdas. Solid routine
  profiles check a single cached owner before the thread-local lookup.
- **Sonic CD mapping, disc and PSG cost:** object mapping tables no longer read
  the neighbouring table as extra frames, and piece counts of `$FF` or 0 draw
  nothing, as `DrawObjects` does, so blink frames are empty. Palmtree Panic 1
  (R11A) object art needs 8,912 pattern slots instead of 16,950, and all 70
  stages 436,143 instead of 1,168,128. CHD verification, identity hashing and
  CD-DA refills reuse decode buffers (full-disc verification allocates 13 MB
  instead of 981 MB). The PSG steps each generator between counter events, with
  bit-identical output.

## Gameplay and presentation

- Mix characters from different games in **Game Setup → Team**. Try Sonic 2
  Tails with Sonic 3&K Knuckles, or switch between four versions of Sonic in
  Heroes mode. Pick a game for each player, then adjust sprites, moves and
  sounds in **Advanced**. **Gameplay** sets shared movement rules and the
  save screen. The existing **Borrow from** presets still work.
- Keep music and sound effects at their own volumes when rewind ends.
  A channel borrowed by an effect could play a note from the level music
  at the effects volume, even with music muted.
- Play replacement music from mods cleanly. Each frame was added on top of the last,
  so songs grew louder and distorted within seconds.
- Add Android 10 host support for immersive display, Back, frame pacing and audio.
  The Android launcher shows the current OpenGGF logo.
  Title screens and gameplay use fixed offsets for batched tile draws on Android,
  avoiding up to six OpenGL ES calls per batch.
  The Sonic 2 title draws the curved edge of the logo in 60 passes at native
  size, down from 160. It combines strips inside each tile column to preserve
  the outline on scaled displays.
  ROM imports accept providers without file metadata, and ROM copies stay out of backups.
  Android's own text shaper draws Arabic, Bengali, Hindi, Thai and Urdu with
  the bundled fonts. These languages previously showed empty boxes.
  Signed release builds keep the whole engine like the tested local builds.
  The previous release rules renamed fields that rewind reads by name, so the
  first rewind capture in a level closed the app.
  **Extras → Open-source licences** shows the licences and notices the APK carries,
  listing each bundled library with its licence. The setup guide says the app keeps its
  own copy of each imported game, and the app shows the version the APK was released under.

- Show a progress bar while Sonic CD checks its disc. After the title fades, a
  check that runs longer than a quarter of a second shows the game's name over a
  meter that fills with the real share of the disc hashed, then the game starts at
  once. The check itself is unchanged. The setup guide counts a found Sonic CD disc
  among the games ready, as its row's check mark already did.

- Start Sonic CD without re-checking an unchanged disc. After a CHD passes the
  whole-disc check, the app keeps a machine-local note of the file's path, size,
  modification time, file key and header hashes, and the player's later starts,
  title preview and menu music reuse the result while every field still matches.
  Each hunk is still checked against its own CRC as it is read. CUE/BIN sets,
  uncompressed CHDs, tools, tests and replays always check the whole disc.

- Restore level terrain and fullscreen effects on Android emulators using SwiftShader.
  On large Android displays, ordinary levels draw terrain at game resolution
  and reuse matching tiles to hide sprites. Scaling that picture takes less
  work while the title card slides over it. Sprites and touch controls keep
  their original placement and resolution. The widescreen camera copies
  the scroll buffer once per picture when it reaches a boundary.
  Angel Island also avoids allocating a background framebuffer as wide as the level.
  Levels with an input overlay now use the same checks for the window framebuffer
  as other levels. This reduces graphics state queries in Sonic 3 & Knuckles.
  Ordinary levels keep the cheaper drawing path after Sonic 2's two-player demo.
- Keep Sonic 2's scenery in step with the player on slopes. Chemical Plant's
  steel towers are visible again and the skyline continues past the first
  screen of buildings. The ripples keep their rhythm from Emerald Hill
  through the title screen into Chemical Plant, including after a rewind.
- Keep Sonic 2's player sprites intact when the animation changes. A new pose
  could briefly show pieces of the previous one, or Sonic could flip upside
  down for a frame as the slope changed. The optional Player Bounds outline
  follows the displayed pose.
- Reduce stage-entry stalls in Native widescreen by comparing dormant sprite
  poses directly and finding their animation periods in a single pass.
- Lower generated record methods to direct bytecode in the Android package.
  Rewind and Jackson use a packaged record index across Android 10 and later.
- Size the Android PCM queue from the device's reported burst and writable
  capacity, and refill a starved track without waiting for the full startup reserve.

- With FPS and Display Pacing both on Auto, a slow draw can now share
  the next picture across up to four due game updates. This helps keep
  gameplay and audio at 60 Hz NTSC or 50 Hz PAL. Video capture, screenshots,
  stepping and rewind keep their own pictures. Choose Exact pacing or a
  numeric limit at the region rate for an individual picture per update
  on a display that can show them. A 59 Hz report still qualifies for NTSC.
- Under host load, display interpolation yields first. Optional in-between
  pictures are skipped when drawing them, including a VSync wait, would delay
  the next gameplay frame. Repeated late frames pause interpolation until the
  host shows sustained headroom, with longer waits after a failed restore. The setting itself is never changed, and
  live diagnostics count late updates, skipped optional pictures and updates
  recovered by Auto.

- Android setup shows your screen size and highlights the aspect ratio that
  uses the most space with your scaling setting. In Balanced or Enhanced,
  preview the borders and choose that ratio, Native 4:3 or another preset.
  Wide 16:9 fills the height of a 20:9 phone with Fit scaling.
  Hold the floating pad and slide to steer. A cyan ring confirms contact and
  gold arrows show the active direction. The steering finger stays on the pad
  while a second finger can jump. Touch works with physical controllers off.
  Swipe between game cards, tap Help for a touch guide, and tap choices in
  Settings or the arrows and reset buttons in Game Setup. Native menus show
  a gold check and Back. Tap a Data Select slot, title choice, level row or
  Sonic 2 Competition card to select it, then tap it again to confirm.
  On the Sonic CD title menu, tap an arrow to change the option and the
  option itself to choose it.
  In Blue Spheres, Back returns to the game shelf. In Options and the
  Competition menu, it returns to the game's title screen.
  Mystic Cave now opens in
  split-screen without the menu resetting the player camera. The touch pause
  panel can return to the game shelf. Resuming drops the shelf's audio events,
  fixing a crash on the next music fade. Choose the side of the movement pad,
  Jump, Pause and Rewind independently, or swap all four at once. Existing
  layouts carry over. Size, opacity and vibration remain adjustable.
  The Android setup guide leads with individual ROM
  import and explains the Download folder restriction before opening the folder picker.
  Tapping a setup confirmation selects the visible choice even when it overlaps a game row.
  Keyboard and controller input restores their prompts.
- Improve gameplay, stage-load and title-screen performance across Sonic 1,
  Sonic 3 & Knuckles and Android OpenGL ES:
  - Trim Sonic 1 background tilemaps to their native height, scan only active
    columns during incremental shifts, batch title-screen layers and cut redundant
    Special Stage GL queries.
  - Index dormant sprite poses and formation parts by priority, share Sonic 1
    ring draw handles, and remove per-object callback and primitive-boxing
    allocations on ring and touch-response hot paths.
  - Reduce slowdown while the Angel Island title card slides over the level
    on Android. The HUD still draws above the card.
  - Batch Sonic 3 & Knuckles PLC, KosM, AniPLC, title-card and terrain-swap
    atlas uploads per VBlank, reuse unchanged rewind tile snapshots, remove
    redundant per-frame GL queries and GLES `glFinish()` stalls, and skip
    `ScopedValue` lookups outside level preparation.
  - Prepare the sprite and water shaders during OpenGL ES startup. On
    Android's SwiftShader renderer this avoids pauses when Angel Island's
    first sprite and title card appear and when the water surface enters
    view in Hydrocity.

- Saving and rewind now work in the Linux and Windows downloads. Starting
  Sonic CD could close the game on its first save, and cartridge slots
  and editor changes could fail to reach disk without an on-screen warning.
- **Older graphics drivers** on Windows and Linux can run OpenGGF with
  OpenGL 3.3 or 4.0 core. macOS and drivers that support 4.1 keep the
  existing shaders, including GLSL 4.10 display presets. Sonic 2 special
  stages can also restore texture sampling without the direct state access
  extension. If you're on Windows 10 with an older Intel HD Graphics
  2500 or 4000 driver, a startup message suggests an update that can
  fix slow OpenGL rendering.
- **Japanese graphics** in Settings → Display lets you use the original Miles
  artwork and Japanese logos in Sonic 2 and Sonic 3 & Knuckles. The setting
  takes effect next time you start a game and leaves your menu language and
  PAL or NTSC timing alone.
- Sonic 2's title cards cover the whole picture on wide screens. The level used
  to show through on both sides.
- Keep widescreen backgrounds in place after a taller scene. Emerald Hill could
  lose its clouds and horizon after Sonic 2's two-player demo.
- **Extras > Boss Rush** lets you pick Sonic 1, Sonic 2, Sonic 3 &
  Knuckles, any combination you have installed, or **Custom**. The menu
  starts on the longest available run and shows its fight count. In
  **Custom** mode you can open the two-pane route picker from the setup
  screen to add bosses from any installed cartridge available to your
  runner, reorder them, remove them and launch immediately (for example
  Green Hill → Emerald Hill → Angel Island 1, or Angel Island 1 → The
  Doomsday). Linked native boss pairs stay together, encounters without a
  post-fight runway such as The Doomsday stay at the end with their native
  entry rules (Super Sonic and the 50-ring floor), your last custom route
  persists per character in Boss Rush storage, and custom route records
  key on the exact ordered encounter list so they stay separate from
  full-game records. Take Sonic
  through all 49 encounters, from Green Hill to The Doomsday. Tails
  can play Sonic 2 and Sonic 3 & Knuckles, ending at the Death Egg
  chase. Knuckles has his own 23-fight route to Super Mecha Sonic.
  Choose starting rings, lives and whether a death retries the current
  arrival or starts the route again. Linked fights share one retry point
  and have separate splits. A retry in the Death Egg Robot fight, for
  instance, takes you back to Silver Sonic and the corridor.
  Rings, lives and shield carry between encounters. **Carry into Final
  Boss** lets you keep both rings and shield, either one or neither.
  For a linked finale the rule applies to the pair, including retries.
  The Doomsday starts with at least 50 rings. The full robot stays in
  view on wide screens. At 426×240, Tails can reach Sonic during
  the Marble Garden rescue and the runway sign clears both Sky
  Sanctuary boss rooms. All three games draw the extra rows while
  keeping the original vertical limits for Tails and solid contacts.
  At 240 lines, the foreground and background now pick the correct
  row when a pixel centre lands exactly between two lines.
  **Pit stops** chooses how often a supply stop appears: **Every boss**,
  **Every 2nd boss**, **Every 3rd boss** (default) or **Off**. For any
  value other than **Off**, a pit stop also always appears right before
  the final boss; it never appears after the final boss, and the
  before-final stop never doubles up with a cadence stop. When no pit
  stop is due, the runway or linked corridor leads straight into the
  next boss arena with the same paused clock and seamless join.
  At a pit stop, run or roll under both platforms to skip supplies. Jump onto
  either one from either side to break a monitor. The platforms use
  the zone's own objects or ledges from its exit. The runner stays
  in front of the monitors, even when jumping through a platform.
  A roadside sign shows the next fight, your last split and any
  shared stock left.
  **Restock** offers ten rings and a shield at each stop. **Shared
  stock** gives you one ten-ring monitor and three shields across the
  stops that appear in the run.
  Sonic 3 & Knuckles stops let you pick Fire, Lightning or Bubble.
  Each game handles its own monitor breaks, rebound, sound and rising
  icon. You get the item when the icon reaches the top.
  The finishing hit stops the clock. The boss can finish exploding
  or fly offscreen before the runway opens or the results fade in.
  Hold Right to follow the escape without a camera jump.
  On wide screens, fixed boss rooms stay centred in regular play and
  Boss Rush, including through the Angel Island miniboss explosions.
  Emerald Hill shows the full room when it fits. Larger rooms still
  scroll as you move between their original walls. Only the part
  of the view outside a wall needs static, even during a pan or
  camera shake. In Sky Sanctuary the camera follows Mecha Sonic
  to the Master Emerald and the second arena fills both the 400
  and 426-pixel views. Resizing during an escape no longer pushes
  you forward. Launch Base pans at the original speed and Flying
  Battery can close its gate after a change to a 640-pixel view.
  Each cartridge shows its own score, run time, rings and lives.
  The Sonic 3 & Knuckles clock uses the regular gameplay digits.
  All three clocks keep the full lower dot of their colon as the
  decimal point, even while the barrier moves across the HUD.
  The HUD changes with the passing barrier and keeps its native size
  if you resize the view. Read your last split at the signpost and
  compare each split with your personal best on the results screen.
  The total stands out below the splits, with the full Sonic ball
  icon when you finish in Sonic 3 & Knuckles. If you lose your last
  life after a fight, GAME OVER uses the cartridge you were still playing.
  Use Up and Down to see up to six splits per page. Local records
  are separate for each route and ruleset (including pit-stop cadence). The
  eleven-fight Sonic 2 route keeps its records when you leave pit stops
  on **Every boss** and final carry on **All**.
  Boss Rush prepares the games on your route before the first fight.
  It looks up both sets of Sonic 3 & Knuckles level objects once
  per launch so loading them is less likely to interrupt a fight.
  On a custom runway, Green Hill waits for the left edge of the
  view to reach the boss trigger. Hill Top keeps its camera climb
  when the runway starts beyond the slope. Carnival Night 1 now enters
  on its visible corridor ahead of the tunnel handoff, and Sky Sanctuary 1
  keeps the runner on screen without early left-edge static before its
  arena locks.
  The next arena scrolls in from the right as you run, even across
  cartridges. Only the music crossfades. The runway keeps moving while
  terrain, art and sound load. The renderer draws one stretch of
  ground and reuses its tiles for each repeat as the runway opens.
  Run past the flowers and palms at the end of Green Hill, over
  the grass in Emerald Hill and across
  IceCap’s gentle dips. The runner follows the slopes even on a
  longer wait. The runner and shield keep their colours
  through the join. Old objects, rings and slides retire with the arena.
  At Hill Top the runway waits until you reach the far bank above the lava.
  The Death Egg above Lava Reef keeps its fire colours when the mountains
  return after the boss. Loading IceCap or Lava Reef 3 during a run no
  longer calls OpenGL on the loading thread. The next game builds its
  colours separately, including sidekicks and custom looks. They appear
  together on the first frame without changing the outgoing picture.
  Longer waits preserve air and keep the same scrolling speed. Run time
  and splits stay frozen until the next fight starts.
  Changes to the audio device, output rate, region or FM core take
  effect on the move. Preparation leaves the current music tempo alone.
  Switching games reuses the audio rewind buffer and works with sound
  disabled. Time Attack keeps the usual act entrances. Native builds
  load the shared Sonic 3 & Knuckles Data Select screen on demand.
- In Sonic 1, Sonic 2 and Sonic 3 & Knuckles, Data Select checks the slot
  again when you start. If the save becomes unreadable, the selected
  team or destination changes or an empty slot fills, the game returns
  to the menu and leaves your progress alone. In Sonic 1, each emerald
  keeps its place around the portrait even if you missed an earlier one.
  Competition also keeps existing records when it cannot read or verify them.
- **Live FM core switching:** Changing `audio.fmCore` (`fast` ↔ `accurate`) now
  takes effect live without restarting the game. `SwitchableFmChip` tracks the
  live register image with zero steady-state buffering, primes a standby core in
  canonical register order on switch, warms it up until outputs correlate (or a
  500 ms timeout), crossfades over 20 ms, and drops the old core. An optional
  debug shortcut (`debug.keys.fmCoreToggle`, unbound by default) flips the core
  in play for A/B listening when debug tools are enabled. Its label and help
  follow the selected menu language. Rewind snapshots carry
  the active core identity and restore whichever core was live. Physical audio
  parity captures remain locked to the accurate core.

- **Heroes mode:** with a sidekick team, the A and S keys (or the left and right
  triggers) hand control to the previous or next team member mid-level; the
  member you leave follows as a CPU sidekick. The new leader inherits the camera,
  the elemental shield and Knuckles-only routes for its own body, and the HUD
  life icon shows it where the game has that icon. Super becomes a team state:
  each member takes its own Super or Hyper form and colours, and a member without
  one shows a gold shield. A refused switch waits briefly, then plays the game's
  error sound. In Sonic 1 the air countdown checks the follower list only
  when the leader changes, so title cards can finish before the team is ready.
  Heroes mode is off by default and unavailable in trace replay and recording,
  Competition, Time Attack, and special and bonus stages. Rewind restores the
  controlled member. In Sonic 3 & Knuckles a Heroes team counts two shield art
  banks per member at launch, so at most 56 members fit. See
  [Heroes mode](docs/guide/playing/controls.md#heroes-mode) and
  [known discrepancies](docs/status/known-discrepancies.md#heroes-mode-team-switching-2026-12-06).

- A CPU sidekick that turns Super, such as Knuckles in a Sonic 3&K Sonic, Tails
  and Knuckles team, now cycles its own palette instead of recolouring Player 1.
  In Sonic 3&K, the MGZ miniboss treats a creator character that behaves like
  Knuckles as Knuckles, as the ROM's character test does.

- **Flying Battery and IceCap** now wait for the first dropped ring's turn
  before releasing the rest. A late hit can leave the player’s rings on
  the counter for one more frame.

- At ROM capacity, Sonic 3 & Knuckles drops the rest of a ring spill when the
  object table fills, matching the original. This also prevents a crash when
  the spiked platforms in Lava Reef hit a player carrying many rings.
  Full-inventory Ringfall also uses object slots and drops any rings that do not fit.
- Widescreen EDGE and full-inventory Ringfall can use extra object slots when the
  native slots fill. Stock 4:3 and widescreen NATIVE use the ROM capacity by
  default. Set `objects.slotCapacity` to choose the limit for ordinary play.

- Sonic 2 boss defeat explosions draw over the foreground and appear after
  their initialization tick. Offscreen objects no longer use sprite slots
  that hide parts of the Emerald Hill Act 2 drill car during its defeat.

- Discord Rich Presence is enabled by default. Tests, headless tools and linked
  Git worktrees automatically suppress presence, and saved opt-outs still apply.
  If the game cannot read your settings, it keeps presence off for that
  session and leaves your file alone, even when you change games in the hub.
  Discord now shows which special or bonus stage you're playing and keeps
  the special stage number on the results screen. The level timer returns
  when you go back to the level. Turning off `discord.showZone` hides stage
  details too. Discord also shows the name Sonic CD in menus and during play.
- A CPU Tails who rides Death Egg's energy bridges, staircases, gravity
  switches, gravity puzzles, bumper walls or miniboss arms is no longer
  sent away when a gravity tube later catches him off screen.
- Standalone Sonic 3 & Knuckles replays can follow the real level
  initialization through a destination load. Solo Tails starts the next
  level on the native gameplay frame and retains the final Gumball load row.
  Starting a replay before Angel Island loads now keeps the level clock
  at zero until the first gameplay update. Objects that read that clock,
  including the falling logs, were a step behind throughout the level.
  The continuous Mega route resumes the Hydrocity display clear before
  issuing the first title wait. Standalone Mushroom Hill and solo Tails
  Flying Battery leaves that end in the titleless Hidden Palace load now follow it row by row.
  A replay that diverges before it reaches that load reports the missed
  load as a mismatch on its row and keeps its earlier first difference.
  A load interrupt the cartridge takes before the Gumball machine seeds
  its RNG from the frame clock is serviced before that seed, so the
  machine starts from the same seed. The Knuckles complete run now records
  its level initialization timing from start to finish.
  Standalone replays that enter an Act 3 boss with the native carry
  flag also keep the recorded timer. The Lava Reef tally now finishes
  on the same frame as the original run. Continuous play keeps its own timer.
  Standalone checkpoint returns in Angel Island now keep the displayed
  act when the terrain has already changed. Knuckles gets the same water
  level and camera limits as in the continuous run.
  Standalone Sonic 3 & Knuckles replays read the first player's shield
  with either the original slot label or the recorded solo character.
  Recorded pauses now advance one movie input per interrupt while the
  level stays still. The original Sonic and Tails movie can resume in
  Hydrocity and play through the ending in a single headless run.
  Visual replay now handles the Angel Island plane intro, bonus returns
  and changes of act that start loading during a fade. Scattered rings
  keep their places in the object list through a spill. Rings from a
  Flying Battery capsule now bounce at the right height.
  Special stages check the clear countdown, speed, speed timer and
  animation, including the interrupted flyaway.
- In Sonic 2 and Knuckles in Sonic 2, rewinding while Tails flies back
  now keeps his off-screen timer. He returns on time even if you rewind
  just a few frames. Sonic and Knuckles also finish their jump or glide
  back to the team when you rewind during their approach.

- Rewinding to an active Sonic 2 checkpoint keeps all four stars in
  orbit. Sonic and Knuckles can still jump into the Special Stage.

- Rewinding after a platform disappears no longer puts its rider on
  the next object in the same slot. In Aquatic Ruin, Tails could end
  up standing on an air bubble.

- Sonic 2 replays now follow both player slots through level setup.
  An interrupt during animated art loading sees the sprite table the
  game just built, so the first art transfers stay in order after a return.
  Starting directly after a special stage now uses the recorded checkpoint
  and the original collision path, including Knuckles in Chemical Plant.
  Knuckles also keeps the rings saved at a checkpoint after a death
  in Aquatic Ruin. Stock Sonic 2 clears them.
  Standalone special stages use the verified lock-on image for Knuckles
  even when the ROMs are outside the checkout.
  Player tiles now change when the game processes the graphics queue.
  Clearing a pending request leaves the previous tile visible, including
  after rewind. The recorded Emerald Hill return now reaches the last
  level load with the same pending transfers as the original movie.
- The trace report counts each installed recording once across the five games.
  It shows missing and incomplete comparisons and distinguishes presentation
  rows from gameplay. A presentation-only return counts only when the
  preceding special stage and its movie position match the recording.
  A return that resumes gameplay needs a live gameplay comparison.
  Independent replays can check stages beyond an earlier failure
  without clearing it from the report. The same report
  can list every cartridge level and bonus stage for a separate run from
  a fresh session. A second check counts the eligible rows directly from
  the recordings and checks each reported comparison window.
  Cartridge special stages now compare the live game during the run
  as well as the separate stage replay. The movie check verifies all
  recorded controller samples, including Start.
  The cartridge launcher plays all nine recorded runs through their
  comparison windows. Sonic 2 keeps the controls locked through title
  cards and checks the last graphics transfer out of Death Egg. The
  halfpipe checks now include both players’ fractional positions.
- In Sonic CD's Metallic Madness, the revolving door holds its poles
  still while it grabs the player. The boss uses the player's animation
  countdown to pick where its panel falls. Rewinding a grab restores
  all three poles.

- Getting hurt in Sonic CD now scatters rings in the right order.
  In Tidal Tempest, this keeps the next boss missile on course and
  restores the missing underwater hit.

- Sonic CD rings now reconnect to their original placements after a
  restore. Rings at the same position keep separate collection bits,
  and the replay no longer searches the layout again on every frame.
- Sonic 3 & Knuckles traces can record which layout ring was taken on each
  frame, so a standalone replay can rebuild the kept ring table. The Mega,
  Tails full-chain, Sonic & Tails and Knuckles complete runs now carry those
  records.

- In Death Egg's vertical gravity tubes, a CPU Tails can be caught far
  from the tube on the frames Sonic's ride loads new sprite art, and is
  caught again, restarting his swing, when he later passes the tube's
  centre band, as on the cartridge. Stacked tubes share each player's
  swing, so Tails keeps the cartridge's rhythm when a lower tube takes
  him while the upper one still holds him.

- Both “The Doomsday” entries in the Sonic 3 & Knuckles level select now
  start without crashing. The title card finishes loading its graphics
  before the stage asks for boss art.

- When Sonic dies on a Death Egg miniboss arm, the arm now lets go on
  its own turn and Tails stops rolling as he starts to fly.

- Death Egg's teleporters spin the rider's sprite without changing the
  direction the rider faces.

- In Sonic 3 & Knuckles, Tails now checks the current camera limits
  when falling out of the level, including after a hit and in reverse
  gravity. This keeps an earlier camera position from delaying his fall.

- Under Death Egg's reverse gravity, a CPU Tails who flies back in
  starts below the player, as on the cartridge.

- Under Death Egg's reverse gravity, a rolling player who lands on an
  object uncurls toward the inverted surface, as on the cartridge.

- Death Egg's gravity hub resumes ordinary player animation immediately after
  launch. Its own pose still applies while the player is inside the hub.

- A CPU Tails held in Death Egg's gravity hub no longer copies Sonic's
  direction and gets launched with him; he waits in the hub, as on the
  cartridge.

- A player whose invulnerability flash ends during a Death Egg teleporter
  ride stays hidden for the frame the flash already skipped, so a CPU
  Tails' off-screen respawn count no longer resets a frame early.

- Death Egg's gravity switches press on the frame a player lands on them,
  drop the player 8 pixels with the pad and stop Tails as well, as on the
  cartridge.

- Death Egg's tilting bridge sections keep their contact state as they
  fall, so a player pushing a dropped section restarts the walk animation,
  and walking off a section stops it tilting the bridge on the next frame,
  as on the cartridge.

- Death Egg's Chainspike keeps its spikes in their slots for one last
  step after defeat. They stop accepting hits when their turn comes.
  Attacking a retracting spike no longer bounces the player again on the
  next step. Both tips show the chain extending in the right order.
  Super Tails' Flickies keep their target position through the pass
  that releases it and use the native monitor and bonus-star response lists.

- Death Egg's conveyor pads preserve the running animation when a
  grounded player slides out from under the edge of a pad.

- Death Egg's Spikebonker keeps its mace pivot and head in separate
  slots, preserving the execution order of nearby gravity tubes. Waiting
  enemies and retiring mace heads stay out of the collision list that
  Super Tails’ Flickies search.

- **Sonic 1** preserves Eggman's last sweep position during the Green Hill boss
  explosions and clips the escaping exhaust at the original object boundary.
  Sonic's roll holds its facing until the next animation frame, and the end-of-act
  capsule follows the original switch flash and fiery explosion timing.

- **Sonic 1** keeps the shield visible when you rewind after collecting
  a second shield. The old shield could take the new one’s place on rewind.

- **Sonic 1** gives lost rings the right bounce as they fall past the left
  edge of Green Hill. Newtron shots, cannonballs, bomb fragments, air
  countdowns and moving platforms now leave their slots at the right
  time. Returning to an unflagged object can load a second copy while
  the first is still moving.

- **Green Hill (Sonic 1 REV01)** wraps the fixed cloud and water rows on the
  original 512-pixel background strip, retains the streamed hills under the
  water shear and matches the cartridge's fixed-point water perspective.
  Green Hill flowers follow the original tile update order. Sonic 1 also
  uses the original TIME and RINGS lettering and publishes the TIME
  digits on the same frame as the cartridge.

- **Marble Zone** keeps the fractional motion of Eggman's fire across
  bounces. The last stationary flames clear at the right time, and rings
  dropped in successive hits keep the original spin and sparkle timing.
  When Sonic steps onto a block floating on lava, the platform he
  just left no longer takes him back on the same turn.
  Rewinding after a Caterkiller breaks apart keeps the pieces moving
  without stopping another Caterkiller nearby.

- **Time Attack** adds five acts that end without a results tally: Sonic 1's
  Scrap Brain 3 and Final Zone, and Sonic 2's Sky Chase, Wing Fortress and
  Death Egg. A run finishes on the frame the act raises its own exit (Scrap
  Brain 3's climb out of the level, Eggman's escape off screen, the Tornado's
  arrival or the Death Egg Robot's white fade) instead of continuing into the
  next act or the ending. The acts race in solo Time Attack only; vote pools
  are unchanged. Campaign play still moves on as before.

- **Multiplayer Time Attack** prioritizes ghosts in the local camera's picture at every
  supported width, including 800-pixel ultrawide. Remote ghosts and their nameplates
  fade in and out as their live streams appear or stop. The race HUD follows the
  widescreen picture's edges, and widescreen nameplates clear the stock HUD with
  either HUD anchor. Large rooms retain the eight-stream forwarding limit per player.
  In the lobby you can hear other players jump, skid, roll and charge or release
  a spindash. Each repeated jump gets 3 dB quieter, up to a 12 dB cut.
  Jumps return to full volume after about 20 seconds without jumping.
  Rapid spindashes quieten faster, with charge and release counting together.
  Each player and move recovers independently. Your own sounds and races
  are unchanged.
  The Hidden Palace lobby keeps the player at the spawn while the menu
  holds the controls. The automatic run into the room stays in campaign play.
  Hosts can see when a public room can appear in the browser.
  The browser, lobby and room creation page label casual results
  "Times shared in this room · Unverified": room members see names and
  finish times, and nothing implies a global leaderboard.
  When the master refuses a new player's room, the browser says that new
  players can't host yet but can join and race, and keeps that message until
  the player acts. An unreachable master gets its own one-line message. The
  Create row names the chat a relay room will actually get (at most Quick
  Chat, the master's limit) instead of promising Full Chat.

- **Multiplayer servers** can open their first room. On a fresh master nobody
  has the 48 hours and 10 clean rounds needed to host, so the operator can now
  admit one reviewed player with `racing-server host-admission`. The command
  records who approved it, how the player's key was checked and why. The
  player can host casual rooms but not verified ones. The admission survives
  restarts until it is withdrawn, and a ban also ends it. Everyone else keeps
  the usual thresholds. The example master configuration and Compose file now
  match the launch: relay rooms with Quick Chat, TLS and no verifier workers.
  Verification workers move to an optional Compose overlay for isolated pilots.
  The production master for `multi.openggf.com` now has its own AMP instance,
  certificate, data and admin token. It runs only a pinned server and Java
  build, keeps the previous build for rollback, and never downloads a
  rolling build. `racing/deploy/amp_production.py` installs, verifies, rolls
  back, backs up and restores it. `racing-server rehearse` drives two real
  clients through create, browse, join, race, leave, rejoin, private
  passwords, a stopped service, LAN and solo play against a staging master.
  The guest follows the host's room ID when official rooms appear first
  and checks that the private room stays off the public list.
  The server distribution no longer ships JUnit, Mockito, ArchUnit or Byte
  Buddy, and its build refuses a runtime library that contains them.
  Verification workers are now admitted one at a time. The shared
  registration token no longer admits a worker by itself: the operator
  enrolls each worker's key with `racing-server verifier-enrollment`, and the
  worker proves it holds that key when it registers. `racing-server verifier
  --print-identity` shows the key to enroll. Revoking one worker stops its
  access at once and hands its unfinished jobs to another worker. A worker
  can download only the recording of the job it is checking right now, not
  any other stored recording. Production still runs with no workers; see the
  [official-room verification plan](docs/architecture/plans/2026-12-18-official-room-verification.md).

- **Multiplayer official rooms** are public rooms that the master runs itself,
  so there is always somewhere to race even when nobody can host yet. The
  operator lists them in the master configuration (`officialRooms`, or a file
  named by `officialRoomsFile`): game, tracks, room size, round length,
  determinism fingerprint, and whether the next track follows the list or a
  vote. The master opens them at start, keeps them listed while empty, reopens
  one that stops, and refuses to start on an invalid entry, including a
  determinism fingerprint that is not what `racing-server fingerprint` prints
  (such as a placeholder), which would otherwise refuse every player. Nobody
  holds host controls: a round starts once everyone is ready, or 30 seconds
  after the first player readies. The browser lists official rooms first with
  an OFFICIAL tag and shows the track a room races next as soon as its lobby
  announces it, and the lobby shows when the next round starts in place of a
  Start button. Each room on the launch list holds 256 players. They are
  casual, unverified Quick Chat relay rooms and NEW players join them under
  the usual rules. A finish there counts towards
  hosting only when at least two players finished that round, so racing alone
  cannot farm trust. `racing-server official-rooms` lists, closes and
  reopens them through the admin listener, with each change audited; players
  in a room an operator closes are told the server closed it. Any relay room
  now closes with its reason, so its players read "The server closed this
  room" or "The host left and the room closed" instead of a lost connection.
  `racing-server fingerprint` prints a ROM's fingerprint for the configuration,
  and the production pre-start reads `ops/official-rooms.yaml` when present.
  The protocol and Mod API are unchanged.

- **Multiplayer moderation:** a failed verification check no longer bans
  anyone. It rejects that time and opens a moderation item recording the
  player, room, track, job, recording and worker. A second failed check
  within 30 days (both configurable) puts the account on hold: the player
  leaves their rooms, cannot create, join or ready, can still browse, and
  earns no trust until a moderator decides. `racing-server moderation` lists
  items, clears them (the hold lifts and held clean rounds return) or confirms
  them (a ban), and lifts bans, including older ones. Every decision is
  audited and survives restarts. Spot checks now run only in official rooms,
  never in rooms players create. Production still runs no verification
  workers.

- **Time Attack (Sonic 3 & Knuckles)** adds the acts that end without a results
  tally: Lava Reef 2, Hidden Palace, Sky Sanctuary 2 (Knuckles), Death Egg 2, the
  Death Egg boss act and Doomsday. Each run finishes on the frame the act reaches
  its own exit, such as the end of Sonic's boulder ride in Lava Reef 2 or Knuckles'
  teleporter in Hidden Palace, and does not continue into the next act or the
  ending. Campaign play is unchanged.
  Solo Time Attack now picks a zone and then any of its eligible acts in all
  three games, and adds the five Sonic 3 & Knuckles Competition arenas at their
  native size. Solo arenas race 1 to 9 laps with items on or off, start the clock
  at the native GO, show lap and record times, and keep a best and ghost per
  arena, character, lap count and items setting. Competition rooms gain a Laps
  setting for arenas (1 to 9), carried through hosting, results and server
  verification. This raises the racing protocol to 10. The deployment smoke
  client sends the lap and split times from its replay so the worker can verify
  the same finish. After a competition game over, the verifier ends the ghost
  on the same sample as the live client. When a worker switches games it loads
  the next cartridge with its own sound decoder. Default vote pools stay
  every tally-ending act of the room's mode (plus the arenas in a Sonic 3 &
  Knuckles Competition room). The exit-finish acts race solo only, because their
  scripted exits (Doomsday's flight wrap, Hidden Palace's teleporter lift) cannot
  be told apart from a forged stream by a room's position checks. Sky Chase and
  Doomsday are timed from their release, since the Tornado and the flight
  controller carry the player before control.

- **Sonic 3 & Knuckles** now has a **Soundtrack** option in **Game Setup**.
  Choose **Sonic 3** for the original title, Knuckles' theme, miniboss music,
  jingles and more. Both soundtracks come from the same ROM. **Sonic 3&K**
  stays selected by default.

- **Sonic 3 & Knuckles music:** DAC pan reaches FM6, drum samples can finish
  after the track ends, and HOLD keeps the native note-fill countdown.
  PSG volume and signed modulation envelopes follow the cartridge driver,
  including its code-table operands and byte-wrapped durations.

- **Sonic 3 & Knuckles air abilities** respond to a fresh A, B or C press
  while another jump button is still held, as on the cartridge. Tails can
  start flying, Sonic can use his shield move and Knuckles can glide without
  releasing the button he jumped with. The Mushroom Hill Act 2 ending keeps
  holding C after its scripted jump without pressing it again.

- **Flying Tails attacks from below** using the touched part's own centre.
  A multi-part boss such as Carnival Night's Act 2 boss now takes the hit
  and bounces Tails away, instead of hurting him because the angle was
  measured from the boss's top-left corner.

- **Solo Tails title transitions** show the destination's start position
  before the cartridge's four-pixel adjustment at player assembly, including
  Ice Cap Act 1's alternate start that skips the snowboard.

- Death Egg's gravity-tube riders continue tumbling in the cartridge's
  direction when they leave a tube while moving left.

- Death Egg's run-in camera follows the assembled player position, including
  the solo Tails spawn offset.

- Sky Sanctuary's flat bridges start to break up when a player lands.
  If Tails lands alone, the bridge falls away from his side.

- Sky Sanctuary's crane flips the grabbed player's sprite while preserving
  their facing direction.

- Marble Garden's twisting loop releases rolling entries at the cartridge's
  threshold and leaves every character with the cartridge's release radius,
  so Tails no longer rides one extra turn or exits four pixels off the wall.
  The player remembers the loop as the last object touched, including
  after a rewind. A previous spring or platform can no longer hold that spot.

- Scripted player input keeps the cartridge's separate held and pressed
  buttons, so a script that holds jump without pressing it, such as
  Mushroom Hill's final-boss launch, no longer triggers a fresh jump press
  every frame.

- In Marble Garden Act 2, Robotnik's drilling ship can be hit again while it
  climbs back into the ceiling once its hit flash ends, as on the cartridge.

- When Tails plays alone, the Marble Garden Act 2 floor collapse holds and
  releases him as on the cartridge. He keeps his sub-pixel position, snaps to the
  release point, turns to face right, and then flaps up automatically before the
  player regains control.

- Robotnik's drilling ship swings over the full cartridge height in its air approach
  after the Marble Garden Act 2 floor collapse. It reacts to a hit one frame later,
  as on the cartridge, keeps the cartridge's timing between diagonal attacks, and
  its drill and body hit players where the cartridge draws them.


- **Flying Battery** can carry a floating platform across the Act 1
  transition at 800 pixels. It moves with the scenery and leaves play
  on the same update after a rewind.

- A full level load now clears both players’ last platform contacts. Tails’
  offscreen checks can no longer pick up an unrelated object in Sandopolis
  using a platform slot from Flying Battery.

- Flying Battery's rotating platforms keep idle riders from playing the
  edge-balance pose.


- Ordinary Sonic 3 & Knuckles Super transformations suppress touch and ring
  attraction in the same player update.

- Solo Tails takes the cartridge's alternate route through Launch Base's
  forward tube elevator.


- Flying Battery's stationary wire cage preserves the rider's position when
  it releases the player and restores their standing size.


- Launch Base Flybots use the cartridge's three art slots. A fourth Flybot
  retires before publishing collision, and retirement frees its slot.
- Fresh Sonic 3 & Knuckles level loads set vertical wrap from the decoded
  terrain before gameplay. IceCap wraps at the cartridge boundary.

- Terrain attachment uses the wall or floor orientation selected by the
  current terrain probe. This keeps Sonic attached after the vertical
  AutoSpin trigger in IceCap when the wall lies within reach.

- **Death Egg's miniboss arms** use their native sprite width for edge
  balance. **Sky Sanctuary's carrier and solid clouds** expose their
  live object identities to Tails' off-screen recovery check.
- **Sonic 3 & Knuckles** lets the camera follow the player's final movement
  on the fatal hit. Scrolling locks when the dead player routine runs.
  Lost rings and other moving objects hold their positions during the fall.
  Drowning keeps them moving until the player enters the death routine.

- **Death Egg act 1 and the Sonic 3 & Knuckles ending** keep the objects
  installed by the level loader through their first dispatch in standalone
  replays. The ending queues its banner art at the credits scroll and drains
  reunion rings every 61 player ticks.

- **Death Egg's final arena** uses the cartridge's start positions while the
  floor supports initialize. The boss then places Sonic and Tails at the
  entrance before their first forced step. The last hit now starts a
  separate burst of explosions that follows the sinking core.

- **Standalone Sonic 3 & Knuckles replays** carry the prior level's Act 3
  rings when the recording observes the ring persistence flag. The destination
  screen event applies the bank at the native boundary. All three bonus
  stages keep their source level's rings.
  Saved Fire and Bubble Shields return wherever the load restores them, as
  after the Gumball Machine reward. A Tails or Knuckles main now starts with
  the shield the recording shows on Player 1, Lightning included, because the
  replay rebuilds which rings the earlier visit collected.

- **Standalone Sonic 3 & Knuckles replays** that start from a load which keeps
  the respawn table (a star-post bonus or special-stage return) rebuild the
  act's broken monitors and collected rings from the recorded breaks and ring
  pickups since the act's last clearing load. Those monitors load as broken
  shells, and those rings stay gone, as on the cartridge.
  A monitor revealed by the signpost keeps its own break state when it
  moves over another box, including after rewind. Breaking a floor spawned
  by Carnival Night's water trigger leaves the trigger's state alone.

- **Standalone Sonic 3 & Knuckles replays** start the Angel Island giant
  vines' resting swing at the session's phase. The phase is counted from the
  level-loop frames that earlier segments of the run recorded, so Tails no
  longer grabs a handle that swings past him on the cartridge.

- **Hydrocity** underwater fans release bubbles while they slow down, bubble
  makers come back when you return to them, and the Act 1 boss's vortex
  bubbles spread as on the cartridge. The current carries air bubbles
  downstream. Breaking a bar leaves its first piece in place. A second
  pass over a conveyor no longer creates a duplicate belt, and its spikes
  keep moving across the whole belt. As Act 2 begins, the camera waits
  for the current to release the first player before it starts to rise.
  The boss's blades can still hit the floor beyond the camera and send up
  water columns. Their blasts and Jawz's explosions stop hurting you as
  the fourth animation frame appears.

- **Standalone cartridge replays** recover the V-blank counter's high word
  from the segment's position in an uninterrupted power-on recording. Zone
  slices with an identified source movie and recorded offset use the same
  clock reconstruction as manifest segments.

- **Sonic 3 & Knuckles** updates Super reversion before the player animates,
  so a stopped timer restarts the roll animation on the same frame.

- **Lava Reef's boss approach** clears Tails' inputs during the autoscroll
  flash and registers missile contact after impact. The boss arena keeps
  the original lava surface through startup and recognizes it during
  Tails' offscreen recovery. Collapsing bridges keep their rider contacts
  through the breakup frame and release airborne riders on the fragment's
  next update. Floating arena platforms dismount riders as they break against
  the boss, and the title card queues the arena's teleporter art.
- **Lava Reef's Toxomister clouds** release their player after the body
  leaves the active window, preserving the last native slowdown pass.
- **Lava Reef's drill miniboss** publishes contact once the drop starts
  and resolves solid contact on the first slam dispatch after impact.
  next update. Floating arena platforms dismount only their own riders when
  they break against the boss, and the title card queues the arena's teleporter art.
  Repeated drops retain the drill's fractional height. The hit flash can
  release Tails's push latch on a following slam pass. A rising player
  lifted by a solid's top edge keeps that object's push latch and current
  animation until a later pass misses. The fatal hit waits the standard
  boss-defeat countdown before the drill breaks up, so the signpost falls
  on the cartridge's frame.
- **Lava Reef's moving platforms** keep a side push after they move, so a
  player who steps away from the edge stops pushing on the same frame as
  the cartridge.
- **Edge balance after a wall or a hit** reads the same edge as the
  cartridge. A player on a wall now leaves its upper probe in the first angle
  slot, and the hurt routine no longer refreshes the balance pair, so Tails
  balances toward the correct edge after landing from a hit.
- **Lava Reef's Iwamodoki rocks** keep a sidekick's push while he is off
  screen, so when he returns the rock restarts his walk animation as the
  cartridge does.
- **Lava Reef's miniboss hands** join the touch list only while firing, as
  on the cartridge, so an idle hand no longer shifts which target Super
  Tails' birds pick next.
- **Lava Reef's miniboss** uses its own width for a player standing on it,
  so Tails no longer balances on the edge of its body where the cartridge
  shows him standing still.
- **Lava Reef's swinging platforms** stay loaded while their anchor is on
  screen, as the cartridge's range check reads the anchor rather than the
  swinging position, so a player can still push against one at the far end
  of its swing.
- **Sonic 3 & Knuckles checkpoint stars** follow the cartridge's bonus
  orbit and begin accepting contact at the native orbital position.
- **Sky Sanctuary** uses the eased arena boundary for Tails' next update.
  Mecha Sonic's entrance queues its extra art through the level's deferred
  art loader. During the launch cutscene, Tails follows its scripted pad
  instead of applying his usual steering.

- **Sonic 3 & Knuckles** preserves Tails' signed vertical position through his
  final death tick. The next control tick applies the normal level wrap.

- **Hurt recovery** checks the level walls after clearing recoil, including
  when a solid caught the player on the previous frame.

- Rewinding as the camera closes in on the Hydrocity or IceCap boss
  keeps the fight on time. Hydrocity no longer spawns a second ship
  over the first one.

- IceCap's swinging platforms return beneath their chain anchors after short swings,
  and their solid platforms stay active after a detached swing stops sliding.
  Riders on ice cubes use the original balance width. New landings keep
  the lower swinging platform's original width, including the push state
  when a landing just outside that width is rejected. Star Pointer sets up
  its orbiting points on the cartridge's initialization pass. Penguinator
  waits for its first visible turn before starting its patrol. Freezers
  use the players' current positions to start and stop their jets. The camera
  samples movement before the ice-slide acceleration, and arena frost
  captures riders in its native slot order as its animation enters the
  active range and holds its slot until its delete dispatch. Path-follow
  platforms reset their push timer when
  Player 1 releases the horizontal buttons. The miniboss starts easing
  the vertical camera bound on its first eligible gate update, and Tails
  uses the eased limit on his next movement pass. Players standing on a
  monitor keep their footing when the results sequence takes control.

- Launch Base's split laser still hurts after a rewind. The tunnel
  exhaust also resumes in place and clears at the original time.

- Native riders regain movement at the end of automatic tunnels. Sonic's
  landing animation can replace his Super transformation pose on the same frame,
  and Knuckles' curled landing does the same for his Super and Hyper pose.
  Super Sonic's palette fade releases movement before the next object pass,
  keeping late solid contacts out of the transformation frame.
  A repeat transformation also retains the previous fade-out's palette
  cursor, so Sonic can regain movement on the cartridge's first fade step.

- Tails can fly back to Super Sonic when the native catch-up timer allows it.

- Rewinding the Death Egg launch in Launch Base Act 2 keeps the engines
  firing. The explosions, smoke and departing ship resume where they left off.

- After Big Arm's floor lands in **Launch Base Act 2**, the camera
  limits change in their own object slots. This keeps the final
  explosions and the next random choices in time with the cartridge.

- Launch Base Act 2's linked boss platforms carry riders as they swing.
  On the launcher's defeat, they carry riders through the last swing step
  before letting them fall and turning into debris.
  The spike-ball launcher waits for the camera to enter the arena.
  Knuckles can pass above it without triggering the boss colours or
  removing the launcher from the lower route.
  The launcher begins its camera lock on the dispatch after setup,
  letting Sonic and Tails finish the setup pass within the existing bounds.
  Rewinding as the arena closes keeps the camera bounds and the remaining
  wait before the four platforms and Robotnik's runner appear.
  Robotnik's runner moves on the pass after it is created, preserving the
  original timing of the camera pan.
  The spike balls initialize before their first movement, and rewind can
  capture Tails' control lock after the launch boss retires. The launch
  restores Tails before allocating the lock helper, which retires when the
  lock is cleared. The turret's defeat explosions start immediately,
  restoring the original timing of nearby spilled rings. The boss-following
  explosions continue until the launch walk, restoring the original timing
  of Sonic and Tails looking up. A fresh level load resets the previous
  level's look-up camera bias, and Launch Base's trigger bridge keeps its
  riders latched while its solid check is offscreen.
  Super Sonic's ring clock pauses during the Launch Base cup's hurt dispatch.
  Speed shoes replace the current movement speeds when the monitor awards
  them during Super.

- Launch Base Orbinauts allocate their orbs after the placeholder appears,
  preserving the cartridge's rolling-drum handoff order. The placeholder
  wakes as soon as its edge reaches the screen, and leaves only when it falls
  out of the horizontal load window. The orbs circle the Orbinaut's exact
  sub-pixel position, so they touch the player on the cartridge's frame.
  Automatic-tunnel exhaust keeps puffing while the camera climbs above it,
  and is removed only when it falls behind horizontally. Knuckles' Act 1
  starts with his own layout around the boss-area building, as on the
  cartridge, so he meets its wall instead of passing through. Tube elevators keep
  riders at the original height on the frame they regain control. Cup elevators
  release their standing contact as the rider jumps. A coasting rider keeps
  the Duck pose while Down stays held, allowing the next spindash. Robotnik's
  camera helper keeps opening the arena after his ship rises.
  The Act 1 miniboss finishes its tracking step on a hit before it starts rising.

- Releasing a spindash keeps the current velocity until rolling movement.
  In Flying Battery, a spike's left face clears stored inertia even at zero X velocity.
  The vertical wire cage follows the cartridge's Player 2 capture check
  when a new Player 1 cage pose changes the art footprint. Airborne riders
  uncurl before the cage seats them. Wire cages stay
  available when the camera moves vertically out of view. Flying Battery's
  elevators can also clear stored ground speed during a left-side stop.
  The upright spikes can still hurt a standing Tails below the viewport.
  Tails keeps the upward speed of a fast jump after he starts flying and
  releases the button, as on the cartridge. Flying Battery's sliding
  platform blocks use their own width for the edge-balance pose.
  Magnetic spike balls and ceiling Blasters stop at the cartridge's ceiling
  height, and spike balls hold still until the magnet switches.
  Knuckles keeps his gliding height when he lands on a platform top from a
  climb, so a Flying Battery trap spring launches him from the right place.
  Flying Battery's sliding platform blocks stay loaded while they slide
  ahead of the camera. Bent pipes placed to load at any height stay loaded
  while the camera is far below them, so later objects and spilled rings
  take the same object slots as on the cartridge.
  Tails regains ground-wall checks when his despawn clears the cage's control.
  The Act 2 subboss stops registering body contact once its defeat wait starts.
  With Knuckles, the final boss's pilot loads the Egg Robo head art when it
  appears, as the cartridge does.
  Once the final capsule opens, the camera's left edge stays where the boss
  last set it instead of easing back.
  The final capsule becomes solid as its body enters the camera's view.
  Tails stays on the boss platform through the victory pose.

- IceCap's triggered collapsing bridges stay retired when the camera returns,
  preserving the original order of the path platform and its breakable walls.
  Placed freezer clouds use the original capture bounds.
  Breakable walls use their full drawn size for the on-screen test that gates
  their solidity, so a player pushing one keeps pushing while the camera looks
  down past it.
  Rings and the timer reset when the Act 2 title card settles.

- Super and Hyper Sonic use the original single balance pose at ledges in
  Sonic 3 & Knuckles.

- Sonic 3 & Knuckles preserves the walking pose when a slope slip locks
  movement on the same pass.

- **Mushroom Hill Act 1** starts Knuckles in his native falling pose and
  applies gravity on the first gameplay pass.
  On Sonic's solo route, Tails stops drifting when Sonic lands and flies
  out of the picture at the original speed.
  Sticky vines keep their visible tip and grip together. A rider stays
  upright near the edge of a compressed cap. Holding Down on a pulley
  changes the grip on the next update. The vertical bar restarts the
  roll when it lets go automatically.
  The act queues the miniboss body and log art on arena setup.
  The miniboss seeds its random sequence from the interrupt clock.
  Pollen that starts level with the ground now gains speed immediately
  and clears the screen in time for the next burst.
  Tree chips initialize on their birth pass and can hit players after their
  first movement pass.
  The defeated miniboss keeps its object slot for the signpost controller.
  The signpost keeps its full landing countdown and applies the grounded
  victory pose when it allocates the results object. After results, the
  sign controller releases both players in turn with nearby objects.
  This keeps the team from pushing against a monitor too early.
  The Act 2 handoff rebases the players and camera during the results frame
  and holds the arena's vertical bounds until the carried title card finishes.
  The handoff resets the mushroom caps' bobbing counter before the normal
  tile animation pass advances it.

- **Standalone recordings** follow a starpost invitation through the normal
  bonus-stage fade, title card, and gameplay, then return to the source level
  when the stage completes.

- **Mushroom Hill** keeps a burrowing Madmole attached to its own cap
  on rewind. If the cap has left the screen, the body frees its slot
  on the same update as before.

- **Mushroom Hill's mushroom caps** restart their bounce animation when a
  rider is still standing as the previous bounce cycle ends.

- **Mushroom Hill's Act 1 miniboss flames** respect Flame Shield immunity and
  emit the original drifting leaves. The leaves occupy object slots during the
  fight, preserving the order of the miniboss camera release.

- **End capsules** keep the button solid after a landing. The body opens
  on its next turn. Released animals follow their original launch order,
  so they no longer change the random sequence for later explosions.

- **Mushroom Hill's Act 2 leaf blower** submits its Switch art on the
  switch's first dispatch. Each carrier sets the lift pose on its own first
  dispatch and starts moving the player on its next. The press and
  switch retire on their own object passes. The press stops dropping
  leaves when it clears the screen. Cluckoid's wind acts in turn with
  nearby pulley handles, and Dragonfly's tail finishes its movement
  before its parts disappear.

- **Mushroom Hill Act 2** submits the end-boss terrain, body, pillar and spike
  art through the runtime decompression queues, preserving the order from
  Starpost art through the results screen. The arena replaces the full layout,
  including rows removed by the cartridge. The arena's spike positions update
  during screen events before the next player touch scan. Pollen retirement
  preserves the byte counter that governs the next landing burst. The boss restores the scripted Up
  input when results end and switches Tails to the native positive lock
  during the ship escape. The escaping ship turns the lead player and
  the visible sidekick toward itself before moving. The foreground redraw
  completes in its original sequence before the ship starts moving. The
  propeller art enters the native decompression queue on that last pass.
  Timing-aware replays keep the module step pending when the original
  level-loop interrupt preceded its submission.

- **Mushroom Hill Act 2** preserves the end boss's fractional position at the
  arena anchor and retains the logical pad on the first locked walkoff pass.
  The walkoff and ship also use the native helper that clears Tails’ logical pad.
  The chase redraw starts when the camera freezes. The ship's flame stays
  with the ship when the camera moves ahead. Boss explosions finish
  their animations even after they move out of view.
  After the ship escapes, pushing against the capsule supplies a jump press
  while the walkoff script continues to hold Right.
- **Mushroom Hill's falling mushroom platforms** start their drop timer on
  landing and carry riders down until terrain causes them to detach.

- **Mushroom Hill's Mushmeanie** rises on the last animation pass before
  its first jump and each jump after landing.

- **Mushroom Hill's twisted vines** use the cartridge's tumble poses and sprite
  flips as players ride the upper vine.

- **Carnival Night** keeps the miniboss arena camera bounds through the Act 2
  reload and starts opening the camera on the next object pass after the
  title-card handoff while retaining the live left bound.
  In Act 1 the miniboss takes damage on its turn after the spinning top
  hits it. Defeat awards 1,000 points and the base breaks apart 64
  updates later.
  Balloons launch players on their own object turn, after earlier fan updates.
  The first Act 2 Knuckles cutscene begins easing its
  camera bounds as Knuckles leaves, and its camera workers survive rewind.
  Cutscene buttons release their object slots at the native range boundary,
  preserving the allocation order for later objects and spilled rings.
  In Act 2 the escape ship starts rising when the boss breaks apart. It no
  longer leaves an extra two seconds of explosions that change later random events.
  Rewinding during the escape restores the ship’s active explosions and the
  camera controller’s original position.
  Trace replay now compares complete gameplay rows where a Tails animation
  restart publishes the same sprite mapping twice.
  Cylinders preserve their last native rider update when they leave the
  camera's object range. Invisible blocks can separate a cylinder-held
  rider sideways while the cylinder retains control.
  The spiral tube preserves controller history and separate pad locks while
  it carries riders.
  Tails can duck while slowing down during a movement lock and returns to
  his walking animation when Down and both horizontal directions are clear.
  The miniboss's open-coil sparks start drawing and hurting on their first
  active update. Its separate timed sparks follow the palette rotation
  script. Top-hit stun leaves the body rebound available, and the top and
  closed coil resolve contacts in native object order. A coil rebound during
  closing preserves the closing animation. The post-defeat scroll starts
  slowing on the pass that reaches alignment and hands off
  on the pass after reaching its final offset. The Act 1 end sign appears on
  the frame its foreground refresh finishes, so it falls, sparkles and lands
  in step with the cartridge. Sparkle badniks only fire their lightning
  projectiles when they were drawn on screen. A player knocked back by
  damage can land on an idle cylinder and is carried by it. The Act 2 boss's four arms
  carry their own magnetic hazards
  alongside the two fixed fields. Rewind preserves each field's parent,
  collision centre and lifetime. The Act 2 boss stops the timer on its
  own update, preserving Super Sonic's final powered movement after the
  finishing hit. The boss holds the camera's left edge during the capsule
  results and starts the walk-to-cannon callback on the next update after
  restoring player control. The last left bound stays in place during the
  walk to the cannon. The capsule takes the first free object slot, preserving
  the order of its solid check and the boss's control release.

- **Sonic 3 & Knuckles path markers** apply collision and sprite priority
  changes from their loaded object slots.

- Tails retains the cartridge movement lock when his ending reunion
  returns from the powered transformation to the hidden pose.

- Launch Base Act 1 arms the solo Knuckles and Tails ground launch on
  the initial sprite pass, preserving the cartridge countdown. The bomb
  strikes on the throw cue and the miniboss box opens in separate panels.
  The signpost keeps its moving sparkles through their final turn and
  shows the 100 points when a player knocks it back into the air.

- Rewinding during the Aquatic Ruin boss fight no longer crashes when
  an arrow is in play while Sonic is Super. The arrow still sticks
  in the pillar and supports the player. If the pillar has no room
  for its eyes, it leaves the next random choice alone.

- **Hidden Palace saves** can rewind from the first playable frame.
  The title finishes leaving the screen on each replay. Knuckles keeps
  the same camera bounds and background after a restore. All three teams
  can save and reload the correct act of Sky Sanctuary.

- Hidden Palace's Super Emerald sanctuary submits its Small Emerald and
  teleporter art in the cartridge's order during scene setup.
  Rewind also preserves the Master Emerald glow's slot after the ship
  removes the emerald. The first sparkle scatters as the crane grabs
  the emerald and the rest follow at four-frame intervals.
  The trace replay compares the finished sprite and camera state when the
  native capture observes an interrupt midway through the object pass.

- **Mutator Lab for Sonic CD** opens on the verified USA disc and starts a fresh
  Palmtree Panic run. It exposes ordinary-level pacing, player presentation,
  gravity, starting counters, hunger and ring or monitor filters. The monitor
  filter preserves time posts and CD-specific monitor contents.

- **Game Speed smoothing:** Enable Display Interpolation to smooth motion at
  fractional Game Speed settings in levels, including at 60 Hz and under vsync.
  At 25% in NTSC, motion can trail the latest tick by up to about 67 ms.
  `GameplayCaptureTool --interactive-pacing --interpolation` films the same
  renderer at 60 fps.

- Sonic 2 and Sonic 3 & Knuckles retain the terrain wall correction on
  the frame a spindash releases.

- **Angel Island Act 1 saved returns and star-post restarts** select the
  post-intro resources and skip the plane cutscene.

- **Angel Island and Lava Reef breakable rocks** keep their placement attached
  to the first piece of debris until it falls out of view. A special-stage
  return can reload the rock if that piece was still active at entry.
  Standalone Lava Reef replays remember when the original fragment
  has already disappeared. Collapsing platforms in Angel Island and IceCap
  drop their first piece even when the last rider has jumped away.
  A rock keeps its push state when a push slides it, so stepping away
  releases the player's push on the next pass. Tails keeps his push while
  his offscreen collision pass is skipped, and the rock's next active miss
  restarts his Walk animation, as the cartridge does.

- **S3K bonus stages** keep only the two native bonus title elements.
  Pachinko's energy beams follow the level clock, preserving the order
  in which the board allocates objects and attracted rings. A spent
  reward orb stays collidable until its slot runs the delete routine.
  In the Slot Machine, collecting a layout ring with at least 50 rings
  after the pickup awards a Continue once. Cage payouts can take you over
  50 before that pickup. The checkpoint remembers the award on return.

- **Sandopolis Act 2** lets Tails catch up after a loop and push away
  from a closing door on the same steps as the cartridge. Knuckles can
  recover a lost ring on the correct bounce when the ghosts appear.

- **Sandopolis Act 2's Hyudoro capsule** lets players land on the full
  top surface measured by the original game's collision routine.

- **Sandopolis' Act 2 fade-in** uses the retained level clock, releasing
  player controls on the original frame after the camera scroll.

- **Collapsing bridges** keep their riders on the frame the bridge breaks.
  The following collapse-wave update releases each rider at the original boundary.
  In Angel Island, rewinding after the fall keeps Sonic and Tails clear of
  the broken bridge. Fallen logs free their slots as they leave the screen,
  so the next rings bounce in the right order.

- **Sandworm sand effects** supply their original slot code to Tails, so
  his off-screen recovery can detect when the slot he remembers becomes empty.

- **Tails collects placed rings while riding Sandopolis rappel wires** when
  the object's control permits his touch scan.

- **Leftward jumps into deep ceiling overlaps** in Sonic 3 & Knuckles use
  the original right-wall check, preserving the player's vertical position.

- **Rockn shells** clear ground speed on a left-side hit even when terrain
  has already stopped horizontal movement.

- **Sandworm bodies** keep their slots through the original off-screen
  retirement sequence, so Tails begins recovery when the delete marker appears.

- **Sonic 3 & Knuckles invisible blocks** keep the original push response
  when a grounded player slips sideways from under an edge.

- **Hyper attacks** affect objects marked visible by the previous sprite
  pass. They preserve a defeated enemy's contact until its explosion
  initializes, allowing the original rebound when Sonic also touches it.

- **Pachinko orbs** leave the board's active object slots when the camera
  moves past their vertical range, freeing the slots for later objects.
  Magnet orbs release riders into normal airborne roll. Flippers set the
  original roll position on contact and release riders as soon as they ride
  off the edge.
  Attracted rings and item orbs share the slot-ordered touch scan. An earlier
  orb can delay the ring pickup until the next frame.
  Flippers preserve the logical pad and expose their native ride identity
  to Tails. Triangle bumpers can bounce Tails outside the viewport.
  The energy trap claims its original slot before layout objects load.
  Triangle bumpers, flippers and platforms leave the board at the native
  vertical boundary. Placed rings follow the board's vertical camera window,
  so the lightning shield attracts them on the original player pass.

- **Lava Reef doors** clear the player’s pushing state when an opening door moves out of contact.

- After a special-stage return, the CPU sidekick takes the collision path the
  leader's saved state restored, as it does on the cartridge. Before, Tails
  stayed on the primary path when Sonic returned to the secondary one, and in
  Sonic 3 & Knuckles' Mushroom Hill Act 2 he could stop against walls the
  original never puts in his way.

- In Sonic 3 & Knuckles, a Fire, Lightning or Bubble shield carried into a
  giant ring now survives the trip to the Hidden Palace Super Emerald shrine, as
  on the cartridge. The shield also stays visible and keeps animating when
  the camera moves into place after a level change. Previously the game
  could remember the shield but lose the object that draws it.

- Sonic 2 checkpoint replays select the ROM-authored star post and run the
  production restart and title-card sequence. Standalone S2-family carried
  state is the emerald count, the collision path a special-stage return
  restores and, in Knuckles in Sonic 2, its saved rings. The replay reads that path
  from the recorded primary player slot, including when Knuckles occupies it.
  Special-stage returns place the sidekick from the leader’s center with
  both position fractions cleared.
  The continuous replay preserves the native title loop’s player-art
  submissions after an ordinary act load.
  The first object pass after a prepared act load dispatches each title-card
  slot as its own callback, so an interrupt can land between them.
- Sonic 2 Obj98 projectiles share the original retained visibility check.
  Dynamic objects keep updating after P1 dies in two-player Competition.
- Sonic 2 and Knuckles in Sonic 2 pause the HUD timer during locked title-card
  passes, preserving the original clock when gameplay begins or resumes.
- Knuckles in Sonic 2 uses the original name-card slide in act results.
  Full-campaign replay uses the lock-on cartridge's own title-load clock
  budget, preserving the V-int phase carried into gameplay.

- **Sonic CD stage traces** show the recorded payload and time period in the
  Playback Browser. Replay with a verified USA disc and open the trace HUD
  details to inspect comparison discrepancies. The trace library includes
  Palmtree Panic and Quartz Quadrant Present replays. Playback now flags
  a single missing or extra ring on a completed stage update.

- **Sonic CD rewind** keeps you on falling platforms, restores the
  flippers and fire launchers in Collision Chaos, and brings back the
  springs and spikes attached to moving blocks. Bombs, dust and flying
  hazards resume their paths. The pair of springs on Quartz Quadrant's
  sliding platform also stays in place when the stage opens.

- **Palmtree Panic** platforms return when you double back. Water doors
  spawn the splash and rings keep moving during time warps. In Quartz
  Quadrant the scorpion fires on time, and its gun and missiles survive
  rewind along with nearby spikes and flowers.

- **Sonic CD user recordings** restart from the selected act and time period.
  Save the run as a BK2 and play it from the Playback Browser with per-frame
  verification and a check against the original disc’s verified content.
  Closing a headless session releases its replay input, including after a
  verification mismatch, so the next session can use live controls.

- Rewinding during the Sonic CD results tally now keeps the time and
  ring bonuses together and lets the next act start. Rewinding past
  the title card or signpost gives you control at the right time, and
  backing out of a giant ring cancels the Special Stage trip. You can
  keep rewind enabled through the end of the opening chase in Collision
  Chaos and through the boss escapes there and in Stardust Speedway.

- **Sonic CD time warps** preserve the original landing height when Sonic
  arrives curled and lands in the destination period. Sonic CD accounts for the stage
  graphics wait, palette fade and first gameplay interrupt separately from the
  live estimate for interrupts during initialization. Continuous Sonic CD
  replay can use the observed routine-zero interrupt count at the first
  gameplay service of each matching stage load.

- **Sonic 1, Sonic 2 and Knuckles in Sonic 2** scatter lost rings when
  the first ring gets its turn. Nearby objects can no longer take slots
  that belong to the spill and change when those rings bounce.

- **Sonic 2 Spiker** initializes before starting its patrol, preserving the
  original timing of drill throws and player contact.

- **Sonic 2** Tails finishes the panic routine after warping offscreen.
  Egg Prison body collisions use the native screen-edge visibility check,
  and the Hill Top boss preserves the original timing of its ascent and
  flamethrower hover.

- **Sonic 2** keeps Hill Top's rising lava active during the earthquake
  and reproduces the interrupted Super transformation that can occur after
  the HUD timer stops in REV00 and REV01.

- **Sky Chase** can load a second copy of a moving enemy when the camera
  doubles back while the first is still on screen. Sonic 2 and Knuckles in
  Sonic 2 now load these enemies in the order stored on the cartridge.

- **Sonic 2 monitors** use the cartridge's edge threshold when a player
  balances on top. A rolling player stays grounded when breaking a monitor
  after leaving its solid contact.

- **Mystic Cave (Sonic 2)** keeps sliding spikes loaded until their wall
  mount leaves the active area. Rings lost nearby now bounce on the same
  updates as on the cartridge.

- **Sonic 2 moving crates** keep their riders in place while the cartridge's
  visibility check skips a carry step.

- **Sky Chase** keeps riders with their Turtloids and starts Balkiry's jet
  on the first flight update. Shots and explosions leave the right slots
  free for lost rings in the recorded Sonic 2 and lock-on encounters.

- **Sonic 2** recognizes the Tornado's exits into Wing Fortress and Death Egg
  as act advances. The destination title card appears after the outgoing fade.
  The Wing Fortress docking sequence restores the original jump and landing
  order and the last player update before Death Egg.
  The Wing Fortress grabber preserves Sonic's horizontal subpixel position
  while he hangs. The small rising and falling platforms now use the
  same height for the rider and the visible deck. The catapult starts
  back on the launch turn and keeps its fractional position between trips.

- **Sonic 2** now checks for character art when starting directly with
  saved sidekicks. A lone Knuckles selection falls back to Tails when
  Knuckles is unavailable. With an active Sonic 3 & Knuckles donor, both
  can follow in the saved order. The saved preference stays intact.

- **Sonic 2** leaves the CPU sidekick slot empty in Sky Chase, Wing Fortress,
  and Death Egg. The selected team returns when a later level supports it.
  Retrying Sky Chase resets the Tornado's direction and vertical scroll.
  Loading Sky Chase also starts the Tornado moving, as the cartridge does, so
  the plane and its rider advance during the title card. Shots now stay
  active for their last visible frame at the left edge as the plane moves.

- **Sonic 2** freezes level objects again when the player dies after a fresh
  level load. The load had left the player's routine at its cleared value,
  so the cartridge's dead-player object pass never ran and objects such as the
  Tornado's pilot kept animating.

- Preserve the native title-card owner and its four child slots during cold
  Sonic 3 & Knuckles starts that omit the title presentation.

- **Sonic 3 & Knuckles intro runs** wait for the first ordinary controller
  poll before reasserting forced Right, matching the cartridge's first step.

- **Sonic 3 & Knuckles tension bridges** draw from their own display objects and
  preserve live display slots through rewind, even when the object table fills
  or a display group retires early.

- **IceCap’s breakable ice** hurts the player when the ice takes its turn.
  Rings earlier in the object list finish moving towards the lightning shield
  before the player loses it.

- **IceCap ice fragments** keep their object slots until the cartridge would
  free them. Spilled rings use the resulting object slots for their floor checks.
  The miniboss's rising orbs now follow the vertical interrupt count. Only
  orbs and shards that found a free slot can move or hit the player. The
  defeated boss can leave even when there is no room for its explosions.
  Rewind keeps falling snow after the pile that produced it is gone.

- **Eggman monitors in Sonic 3 & Knuckles** roll back the player's vertical
  movement before an accepted hit and knock the player away from the contents.

- **Fresh level starts in Sonic 3 & Knuckles** follow the cartridge's first
  controller poll. Holding action buttons into the Gumball bonus stage no
  longer triggers a jump on entry.

- **Sandopolis spawning sand blocks** seat landing players with their incoming
  collision radius before the standing pose is restored.

- **IceCap’s end boss** starts easing the arena camera on the cartridge's
  lock dispatch. Its moving lower platform uses the refreshed surface for
  landings and rides. The end capsule checks for a grounded player before
  that dispatch's solid contact. Ending poses keep existing capsule riders
  standing at their current positions. The results exit restores both
  animation bytes and resets the script before control resumes. After the
  hit that damages it, the craft finishes that frame's swing before it sinks,
  and it sinks for the cartridge's 127 steps before swinging again.

- **Upright end capsules** apply Tails' victory pose during the capsule's own
  update and clear the body's push before the solid pass. The button keeps its
  own contact state. The lead player's pad remains live for Tails' delayed
  follow input while the ending pose holds the lead player in place.

- **IceCap tension platforms** use the player's incoming collision radius on
  landing and the rider's current radius during continued rides.

- **IceCap sinking platforms** retain their fractional height between
  rebounds and keep sinking while an offscreen Tails still holds a ride.
  On platforms that shake before falling, only Player 1 starts the shake.
  Later path-platform slots can also clear an earlier platform's fast
  vertical camera request.

- **Super Tails** uses his cartridge spindash release speeds. Super Tails and
  powered Knuckles keep their native run animation thresholds on transformation
  and rewind. Knuckles uses his native balance script in both forms and
  resumes at the correct frame when turning toward an edge.
  Super Tails' Flickies use their reserved slots and select targets from the
  current object pass before moving. Each Flicky follows its target's object
  slot, counts touch-list entries whose object a later slot cleared, and lets
  go of a target the last sprite pass left off screen. A bonus star's
  on-screen flag uses its own 8-pixel width and no height, so the Flickies
  skip a star just past the screen edge. On entering a bonus stage, the
  stars finish their last orbit so the Flickies still see the right targets. An object that skips
  drawing keeps its last on-screen flag, so the Flickies ignore the
  never-drawn Toxomister cloud. Attracted rings join the touch list in slot
  order, so a Flicky in a later slot counts them. An enemy a Flicky destroys
  keeps its touch-list entry until the next frame, so Super Tails still
  bounces off its explosion as on the cartridge. Each entry names an object
  slot, read when the touch list is walked: an object deleted after listing
  leaves nothing to touch, a reused slot is tested as its new occupant when
  that object has a touch response, and rewind saves the slots. An enemy a
  player destroys keeps its touch byte until its explosion first runs, so
  Tails can still be hurt that frame by an enemy Sonic has just destroyed.

- **Lava Reef's collapsing slabs** preserve existing riders on the pass that
  starts the collapse, release the spawn for reuse, and play the collapse sound
  once. They resume catching players on the following pass. The rock crusher
  starts moving the left camera bound on its second dispatch, allocates its
  sprite mask and eight pieces after its own slot, and restores Fireworm
  and Iwamodoki art when it retires. Its lower row throws pairs of rock
  chips as it shakes. Grinding boulders can still scatter chips at the
  screen edge. The swinging boulder stays active once it starts to
  break loose and stops against the wall before rolling down the lower
  slope. Explosions start as the crusher drops and finish even if the
  crusher leaves the screen. Its pieces break away as harmless debris
  when the fallen crusher starts flickering, not when it is deleted. During
  its final wait the crusher stops drawing and leaves the touch list.

- **Lava Reef hazards** follow the cartridge's object order. Toxomister wakes
  when its wider waiting sprite reaches the screen edge and joins the touch
  list once awake. The cloud takes a slot after the body, and the puffs take
  slots after the cloud. Fireball launchers can fire while their sprite
  crosses the screen edge. Fireworm spawners wait for their wider placeholder
  to reach the screen. Each head sets its initial direction before moving on
  the next turn. Its cartridge sprite size determines when it is on screen.
  Each flame shows its first frame before starting its flicker. When the head
  leaves range, the whole chain stops hurting the player together. The flames
  finish their turn and free their slots on the next one.
  Iwamodoki stays solid
  for the full cartridge fuse before releasing riders. Its explosion keeps
  the original slot, and its fragments keep theirs through their final
  collision pass. The swinging ball keeps its chain in a separate slot at the
  fixed anchor.
  Falling spikes start solid contact on the dispatch after touchdown and
  accept riders across the cartridge's full top surface. A landed spike
  leaves the touch list.
  Super Tails still needs a fast rolling push to break the large rocks.
  The wall ride clears the rider's roll and approach angle when it takes
  control and holds its last pose through release.
  Sinking rocks start rising as soon as their last rider transfers to
  another object. Rising spike platforms clear the player's push state
  when the player leaves their side. The miniboss spends the active slam
  countdown on its fatal dispatch, preserving the timing of the signpost
  that follows. Its hand shots collide at their centre, matching the
  cartridge's contact box.
  Breaking a rock from the side ends Knuckles' active glide on that dispatch.

- **Lava Reef's Act 2 handoff** loads the secondary chunks and blocks in
  cartridge order, keeps the enemy art already resident in Act 1, and
  preserves the active results tally through the reload. The retained title
  card resets rings and the timer when its pieces finish moving.

- **Sky Sanctuary** now matches the cartridge's diagonal bridge release,
  rotating-platform jump, retracting-spring contact, arena-camera bounds and GHZ replica chain timing.

- **Caterkiller Jr.** starts moving after its first visible frame. Its pulses
  now take their own places in the object table, keeping the next ring spill
  in the original order.

- **Angel Island's hollow tree** now uses the cartridge's Player 2 standing
  bit selection when Player 1 changes riding pose.

- **Hydrocity's Mega Chopper** counts new directional presses while attached.
  Releasing one direction while holding the other no longer counts toward escape.

- **Death Egg's act boss** reloads its defeat delay to $3F before the fall.
  Its rising escape-path explosions can be rewound after the boss leaves.
- **Positioned S3K captures** retain the live native title-card graph while
  resetting the previous screen's objects. Fixed-slot objects and authored
  gizmos are reinstalled before placement. Deferred zones initialize their
  screen before loading placements. The first poll uses the native button mask.
- **Hydrocity's upward springs** replace the falling intro pose with the
  cartridge's launch animation while the player is still airborne.

- **Knuckles in Hydrocity** starts Act 1 on the cartridge's second falling
  pose and keeps his slide animation on the frame he leaves the floor in Act 2.

- **Death Egg gravity teleporters** apply the native release offset according
  to whether the midpoint gravity write changed direction.

- **Death Egg retracting springs** honor the collision path selected by their
  subtype. Retail placements keep the rider's current path.

- **Death Egg gravity tubes** clear the previous tumble when they catch an
  airborne rider, including when two tubes hand the rider off in one pass.

- **Death Egg's gravity room** advances the rider's tumble as the turbine
  moves them.

- **Death Egg's transport** gives Tails the eased lower boundary before his
  next movement pass. Inverted riders seat flush against the energy bridge
  as they transfer onto it.

- **Sky Sanctuary's swinging carriers** use the cartridge's arm position
  and keep a caught rider standing while the bar controls their movement.

- **Sky Sanctuary's flat breakaway bridges** shrink beneath standing riders
  without carrying them horizontally.

- **Death Egg's Act 1 miniboss arms** can be rewound while falling as debris
  after the encounter ends.

- **Mecha Sonic** uses the full V-blank counter to seed his attack choices.
  His Act 1 handover resets both players' idle animation timers when the
  results finish.

- **Knuckles in Sonic 3 & Knuckles** falls out of a glide when he rebounds
  from a successful boss hit, including the finishing hit.

- **Knuckles turns to face the new direction when you reverse a glide.**
  In 0.7 he could keep facing right while gliding left.

- **Sideways and downward springs in Sonic 3 & Knuckles** end Knuckles' glide
  or glide fall, and Tails' flight, on the launch frame, so the player takes
  the walking pose and normal air control. Upward and diagonal springs keep
  the state, as on the cartridge.

- **Vertically wrapping levels in Sonic 2 and Sonic 3 & Knuckles** measure the
  player's height below the camera as the cartridge does, so a player who rises
  above the top of the screen in the air sends the camera scrolling down through
  the wrap, as in Ice Cap.

- **Powered Knuckles** accelerates faster in a straight glide once he
  reaches medium speed in Knuckles in Sonic 2 and Sonic 3 & Knuckles.

- **Sandopolis' Egg Golem** waits to start its awakening until its two art
  requests fit in the Kosinski module queue.

- **Sonic 2:** Sky Chase Turtloids use the cartridge's landing window.
  Their shots launch from the body and expire using sprite visibility.
  Platform landings preserve the roll-clear lift, and enemy contacts use
  the cartridge's coordinate word checks at the screen top. The Tornado
  uses the original ride-transfer width and keeps its vertical step when
  Sonic jumps from another platform. The Wing Fortress boss can take another
  hit after its flash within an open phase, and its floating platforms
  follow the cartridge's release and initialization passes. Turtloids spawn
  their riders before moving and keep their horizontal fraction after firing.
  The Sky Chase Tornado clears its standing bit when Sonic leaves the wing.
  Chemical Plant and Metropolis moving platforms retain their contact flags
  as they move, so they can clear the player's pushing animation on separation.
  The Wing Fortress laser case opens at two hit points, and the grabber keeps
  the player's position and hitbox when it clears the rolling flag.
  Dynamic objects switch to display-only on the frame after the primary
  player dies. Reserved objects such as the Game Over card continue running.
  Emerald Hill 2 keeps its camera and Tails bounds moving forward after
  the boss is defeated. Eggmobile wheels and capsule components keep
  their cartridge allocation and retirement order through the stage clear.

- **Knuckles in Sonic 2** restarts his running animation when the signpost
  ends his Super form and keeps the cartridge's push animation timing in
  both forms.

- Mystic Cave drawbridges widen their landable surface at the end of the
  rotation, and Chemical Plant Grabbers carry the player through the last
  step of their ascent. Knuckles can break monitors with a glide or glide
  slide in Knuckles in Sonic 2.

- Full solids preserve their push state when a rising player reaches the
  landing check and continues past it. Geometry probes leave that push state
  unchanged.

- Sonic 2 springboards arm their launch when a player lands on the board.
  Mystic Cave drawbridges keep colliding with players held by a vine switch.

- Cartridge object placement follows the ROM's stored record order, so an
  out-of-range entry holds the records behind it until the camera reaches it.

- **ROM item placement in Sonic 1, Sonic 3 & Knuckles and Sonic CD.** Unlock
  each game's original debug cheat to move the cursor, cycle the current
  stage's catalogue and place objects. Each game uses its own cursor motion
  and exit state. Sonic 1 and Sonic CD freeze the level timer while the cheat
  is armed. Engine free-fly remains available in the Level debug mode setting.

- Rewinding across a seamless act handoff restores the act shown on title cards.
- Holding rewind as a level reveal fade ends now starts rewinding on the next
  eligible frame and preserves the existing rewind history.
- Rewind snapshots now capture and restore the act-completion signal (`act-completion-signal`), so restoring a snapshot taken before passing a signpost or capsule no longer leaves act completion latched on.

- **Level select** in Sonic 1 REV01 accepts both Up, Down, Left, Right and
  the Japanese Up, Down, Down, Down, Left, Right. In Sonic 2, play
  19, 65, 09, 17 in the Options sound test. Both games now play the ring
  on a fresh launch. Hold A and press Start at the title to open level select.
  Sonic 2's 15-continue code carries its award into gameplay from Options'
  1 PLAYER row. Title Start and a Level Select level launch clear the count.
  As on the cartridge, the code leaves Oil Ocean playing and blocks further
  sound confirmations until reset.
  In Sonic 2 and Knuckles in Sonic 2, the sound test plays the emerald
  jingle when it awards all seven emeralds and rings when it unlocks debug.
  Sound Test 00 now works in the Knuckles debug code.
  The Angel Island vine unlocks the Sound Test choice on the locked-on
  Sonic 3 & Knuckles title, which opens Level Select. The vine unlock also
  admits the Mushroom Hill pulley debug code.
  With the cartridge's slow-motion flag unlocked, pause during a campaign
  level and press A for the title, hold B to play every other frame, or
  press C to advance one frame. Start resumes normal play. These controls
  work in Sonic 1, Sonic 2, Knuckles in Sonic 2 and Sonic 3 & Knuckles.
  The HUD timer stays frozen through slow motion and frame advance. Sound
  follows each cartridge's driver pause and resume, including the skipped
  track update on Sonic 1 and Sonic 2 resume frames.
  Entering this pause closes an active user recording at its last complete
  gameplay frame.

- **Locked-on Sonic 3 & Knuckles level select:** the ROM's 33 choices now
  include the Lava Reef boss, Hidden Palace, the Death Egg finale, Pachinko,
  Slots and both Blue Sphere sets. C cycles the numbered teams, Start observes
  their stage restrictions, and Sound Test uses the original button controls.
  Both special-stage choices fade the menu to white over the original 22
  V-ints and return to Angel Island Act 1 in a no-save session.

- **Sonic 2 special stage:** the checkered START flags no longer fly out over
  the black side bars when the stage begins, or when rewind plays the start
  back. Special-stage sprites are now cut off at the edge of the original
  256-pixel picture at every screen width, as on the cartridge.
- **Sonic 2 and Knuckles in Sonic 2 special-stage objects** use the cartridge's
  119 dynamic slots. Dense ring groups now retry their object stream at the
  same capacity boundary as the cartridge.
  The Emerald and its shadow appear as soon as they approach. The Emerald
  changes size in steps and bobs when you earn it. If you miss the ring
  target at either checkpoint or at the Emerald, you see “NOT ENOUGH RINGS...”
  and go to the results screen. The next star post lets you retry the same stage.

- **The hub header carries the new OpenGGF logo,** the quilled, two-tailed mark
  from the README. It is drawn from a high-resolution image with smooth
  filtering, so its edges stay clean at every window size instead of breaking
  into uneven pixels like the shrunken old wordmark.

- **Angel Island Act 2's bombing run in widescreen** shows the scenery about to
  scroll in across the whole picture. The camera lock that follows the
  auto-scroll used to cover the extra width with static that trailed into the
  original 320-pixel screen, and every loop of the terrain reset it to full
  static bars, in both widescreen draw modes.

- **Sonic 3 & Knuckles act transitions:** prepare the next act's ROM data
  ahead of the reload in Hydrocity, Marble Garden, Flying Battery, Launch
  Base and Lava Reef. The live terrain handoff and visible act switch stay
  on the original frame. Angel Island also prepares the fire transition's
  object sprite sheets during the approach to the reload. The flames at
  the Act 1 miniboss now stay yellow and orange through the change to
  Act 2 without flashing red.

- **Sonic 3 & Knuckles zone changes:** prepare the destination level’s ROM
  data during the entry fade for installation on the original handoff frame.

- **Knuckles' continue icon on Sonic 3 & Knuckles special-stage results** is
  red again instead of Sonic blue. Chaos Emerald stages now apply the same
  Knuckles colours as the cartridge, as Super Emerald stages already did.
  Sonic 1 special-stage results show the playing character's own continue
  icon beside CONTINUE, as its continue screen does, instead of mini-Sonic.

- **Sonic 3 & Knuckles lives above 99** show the same two tiles as
  the cartridge, including the symbols it draws in the tens position.
  This works in No Save too.

- **Controllers with newer firmware are recognised.** The engine now ships the
  SDL_GameControllerDB mapping table on top of GLFW's own, honours
  `SDL_GAMECONTROLLERCONFIG`, and maps a controller whose firmware is newer
  than both tables from the nearest known version of the same device. An Xbox
  Wireless Controller on Bluetooth with firmware 0x0523 was ignored entirely.

- **Knuckles in Sonic 2 title with the lock-on ROM:** the strip above the N in
  SONIC shows the logo again instead of stray tiles. While rising, Knuckles stays
  behind the emblem as on the cartridge.

- **Knuckles in Sonic 2 title screen and title cards:** pressing Start on the
  lock-on title screen keeps the title artwork drawn through the exit fade
  instead of dropping to the flat sky-blue backdrop. Title cards now overwrite
  the two background fill tiles (`$5A` and `$5B`) with palette index 4 so the
  card background renders in KiS2 green instead of dark red.

- **Knuckles in Sonic 2 starts from the hub again.** Choosing Knuckles for
  Sonic 2 in Game Setup or the setup guide used to start the game as Sonic,
  because Start re-checked the profile without the built-in Knuckles option.

- **Solo Tails in Sonic 2** shows Tails' face and name on the HUD life
  counter, as the cartridge loads for Tails alone, instead of Sonic's.

- **Knuckles in Sonic 2:** the hub warns when starting tier one with the stock
  Sonic 2 title screen, special stages and ending and without Super Knuckles.
  The notice explains how to supply the optional lock-on image for tier two
  and can be hidden for later launches.

- **Pit deaths during camera resize** use the live bottom limit in Sonic 1,
  Sonic 2 and Sonic 3 & Knuckles. Sky Chase also lowers the live limit before
  moving the camera with the Tornado, matching the cartridge's update order.

- **Death camera in Sonic 2 and Knuckles in Sonic 2:** scrolling continues
  through the pass that kills the player. The first dead player update locks
  the camera.

- In Sonic 2 and Knuckles in Sonic 2, the small cogs on Metropolis's long
  platforms stay in place after rewind and turn with the right platform.

- **Metropolis cogs** clear remaining ground speed at a tooth's left face
  when terrain has already stopped the player's horizontal movement.

- **Metropolis steam pistons** keep track of a push while changing height.
  Clearing that contact when the player leaves preserves the animation phase
  on a later launch.

- **Metropolis boss decoys** update their facing when the breakaway animation
  advances. This sends the loose decoys along the cartridge's bounce path.

- **The Metropolis boss** holds its body position and hover phase during the
  pause after firing a laser. This restores the timing of Knuckles' final hit.

- **Explosions** keep their object slot until their animation finishes, even
  after the camera scrolls past them.

- **Sonic 3 & Knuckles character routes:** the upper route in Marble Garden Act 2
  activates its rising terrain for any character and keeps the player and rings visible. Tails starts IceCap Act 1
  beside the wall and rebounds from it, and Knuckles' ascent near the end of
  Launch Base Act 1 changes the upper camera limit.

- **First-run setup guide:** the first time you reach the hub, a short guide
  opens on **Select Language**, adds your games, asks **How do you want to play?**
  and starts one. The language list is the one Settings and the legal screen use,
  with Automatic first and any language already chosen preselected; a choice is
  saved and the guide and hub switch to it at once. It finds
  Sonic 1 and Sonic 2 (REV00 or REV01), combined Sonic 3 & Knuckles or a split
  Sonic 3 + Sonic & Knuckles pair, and the optional Knuckles in Sonic 2 lock-on
  dump. It saves the paths even when the files are in separate subfolders.
  Sonic CD (USA) in CHD or CUE format shows Found until its whole disc is checked
  at start. An incomplete, foreign or unreadable disc names the problem and the
  fix without blocking the other games. **Stock** is as close as we can get to
  the original games, keeping 4:3 and the original timing choices, **Balanced** (recommended) is a 16:9 picture with Native
  widescreen gameplay, **Enhanced** adds smooth motion and rewind, and
  **Just here for multiplayer** changes no
  settings and opens Time Attack rooms or Sonic 2's two-player mode. Upgrades
  keep their games and settings unless a listed change is accepted. It opens
  once per run until finished or skipped, and again from **Extras › Setup guide**.
  In prompts such as **Leave setup?**, a resting mouse pointer no longer
  overrides the choice you make with the keyboard or controller.
  Its text is a machine draft in every shipped language, awaiting native review.
  The hub now routes stock game titles and short labels through the UI catalogs
  alongside localized MODS tabs, character chips, setup-guide scan titles and
  hub notices, and all 18 full UI locale catalogs now cover every English source
  message with zero missing or stale entries — including the Stageplay
  Live/Posed/Held vocabulary and localized keyboard/HUD labels (plus Latin
  American Spanish regional overrides in `es-419`).
  The rest of OpenGGF's own screens now read their wording from the catalogs
  too: the hold-Esc toast, shader picker and shader-pack statuses, trace replay
  loading and failure pages, the replay plate hint, setup-guide scan notices,
  content import prompts, Stageplay route, export and position-picker text,
  route-tape job statuses and the editor's host commands. All 19 shipped
  locales now include machine-draft translations of those 130 host UI messages
  (with Latin American Spanish regional overrides in `es-419`), leaving zero
  missing or stale entries across the host catalog. `TestHostUiLiteralGuard`
  fails when a new English literal reaches a UI text call outside its reviewed
  list.
  The display hotkey toasts (interpolation, colour profile, shader), Sonic CD
  disc setup and launch messages, the level editor's object property panel,
  the route tape editor's remaining labels and Stageplay route summaries follow
  too. Discord Rich Presence now speaks the player's UI language for menus,
  zones and acts and special, bonus and Blue Spheres stages; game, zone and
  character names stay as the games write them. Paths, file names, stage codes
  and read errors stay exact. All 19 shipped locales include machine-draft
  translations of those 363 messages as well (with Latin American Spanish
  regional overrides in `es-419`), keeping zero missing or stale entries across
  the host catalog.
  The startup legal notice and the mod trust page were checked again in every
  language and corrected where a translation changed the meaning. The fixes
  cover Thai, Hindi, Urdu, Chinese, Russian, Arabic, Korean, Polish, German,
  Japanese, Indonesian, Italian, Portuguese and Bengali. Examples: Thai said
  OpenGGF rebuilds "the engine of" Sonic; Chinese said OpenGGF runs on the
  Mega Drive; "endorsed by Sega" had become "supported by Sega"; and "no claim
  is made" attached to Sega Corporation. The trust page's last line referred
  to a Confirm button that the page does not have. It now names the Trust and
  enable button in every language. The Russian button now says "trust", not
  "entrust". Three AI models agreed on the wording and the project has accepted
  it, so the legal notice and the four trust messages now appear in your
  language instead of English. No native speaker has checked them yet.
  On the startup notice, **Continue** stays dim while a gold bar
  fills beneath it over five seconds. It lights up as soon as you can leave.
  **Language** and **Next** work throughout the wait, and you can leave the
  first page of a longer notice open for the full five seconds without a crash.
  A second pass then corrected about 8,000 translations in OpenGGF and its mods, plus the
  spacing before punctuation in 1,400 French ones. Every Urdu, European Portuguese and
  Arabic message was read again, and recurring mistakes were fixed across the other
  languages, such as wrong game terms, a word for "heading" or "rank" where a menu leads
  back to the title screen, and counts that said "1" for 0, 21 or 31. 49 more
  sensitive messages went to the same three models. The mod details page now says in your
  language why a mod is not running. Buttons in the Mod Manager and the hub's top tabs
  make room for longer words instead of cutting them. The legal notice no longer leaves a
  single word on its second page. In Settings, shorter labels fit up to eight rows on
  screen where long ones left five, and four instead of two in Arabic, Urdu and Bengali.
  The hub's help lines no longer run into its buttons in Arabic, Urdu, Hindi, Bengali and
  Thai: they take turns on one line. In Boss Rush, Sitar Hero, Flappy Tails, Robotnik
  Tower Defence, Eggman's Sky, Starpost Valley, Putt Putt Paradise, Slay the Robotnik,
  Sonic Survivors, Infinite Sonic, Chaos Mode and Post Two Ambush, panels, buttons and
  lists make room for longer words and taller scripts where text overlapped or was cut
  off. Time Attack's menus, rooms and race display do the same: rows are as tall as the
  script needs, lists scroll when they no longer fit, and badges leave room for accents.
  Its pages are now drawn in every language by a test that fails when text overlaps or
  leaves the screen. Super Sonic Bros., Starfall Frontier, Act Practice and Hello Scene
  have shorter wording where a line did not fit. Sonic Survivors' monitor and boss names,
  the results of Chaos Mode's sidegames and two Post Two Ambush messages were still in
  English and are now translated. English players gain too: scores with a comma no longer
  cost Infinite Sonic its own lettering, and Chaos Mode's Badnik Defence shows the
  springs left to launch, which its score line had always cut off. In a 320-pixel window
  Sitar Hero now shows whole or sensibly shortened song, tour and world names, results and
  key hints where it used to cut them, and the other player's score in online play.
  Boss Rush's custom route no longer shows boxes reading FSI and PDI around names in
  Arabic and Urdu. Replacing an existing Stageplay scene with Save As asks for
  confirmation again instead of failing. The translation checks now catch counts that
  hide their number, wrong message arguments and mods without any language files.
  Downloads now share repeated translation data across languages and omit
  unused ICU dictionaries. All languages, fonts and translation review
  records stay in the package. Mod authors can keep using the same ARB files.

- **Arabic and Urdu wrapped text keeps its reading order:** when a long message
  wrapped onto a line that began with a Latin name, such as Sonic the Hedgehog,
  Sega or ROM, that line was laid out left to right. Its words read in the wrong
  order and the line no longer lined up with the rest of the paragraph. A message
  that opened with a key name or product name ("D-pad", "F1", "OpenGGF") had the
  same fault on its first line. Every wrapped line now follows its paragraph's
  direction, and any paragraph with Arabic or Urdu letters reads right to left.
  Wrapped as on screen, 337 Arabic and 540 Urdu host messages had such a line
  (the legal notice, menu descriptions, controls hints and settings help among
  them); none do now. Numbers keep their shape as well: "+25%", "-5" and the lap
  time 1'23"45 were drawn back to front, and a zone and act named inside a
  sentence swapped places. Arrows that point at a place on the screen, such as a
  dungeon's exit, keep pointing there.

- **Live rewind refills are visible:** when a checkpoint, act, zone or lost life
  refills spent rewind time, the REW plate appears and its meter and seconds fill
  back to the maximum, hold for a second and hide. Pressing rewind cancels it.
  An Unlimited budget now shows a full meter with an infinity mark in place of the
  frame counter, and the plate's edge pulses slowly while the key is held.
  When the allowance runs out, the plate shows a red stop glyph and its meter
  stays a solid empty bar whose outline pulses red for the second the plate
  shows, replacing the amber frame and dotted track.
  A new refill choice, **Never**, gives one allowance for the whole game: it
  starts full for a new game or loaded save, and no checkpoint, act, zone or lost
  life refills it (Refill on life loss shows as inactive). Each bonus or special
  stage visit still has its own fresh allowance. **Off** still disables rewind.

- **Sonic 2 positioned starts:** object loading publishes the new camera
  position before the next object update. Widescreen EDGE keeps Emerald Hill's
  loop switchers alive so Sonic can follow both sides of the loop.

- In Sonic 3 & Knuckles, invincibility now ends on the frame the original
  does. The game counts it down once every eight frames, so it could last up
  to seven frames too long. A bubble shield collected while invincible now
  starts its animation on the right frame and stays in step with the original.

- Super Sonic and Super Knuckles now leave bursts of stars at high ground
  speed in ordinary stages, including during Knuckles' fast glide slide.
  Doomsday retains its continuous flight sparkles.

- **Sonic 1** catches the outer landings on Scrap Brain trapdoors and
  drops support as the crumbling floor recedes. A jump from underneath
  now hits the remaining floor. Breaking through a wall or entering a
  teleporter clears pushing. A fatal hit freezes moving level objects on
  the next pass, preserving Sonic's final contact state.

- **Sonic 2 and Knuckles in Sonic 2** keep the Death Egg barrier solid
  through the last tick of its opening animation. Pushing clears when
  the barrier disappears.

- **Sonic 3 & Knuckles** keeps CPU Tails facing the leader after an
  offscreen timeout during his spin dash recovery, subject to the same
  speed and movement restrictions as the cartridge.

- Sonic 1 and Sonic 3 & Knuckles special stages now award a Continue at 50
  rings and lives at 100 and 200 rings. Sonic 1's 1UP block grants a life
  and shows its four-frame sparkle. Sonic 2 and Knuckles in Sonic 2 award
  a Continue and show the mini-Sonic cue when the completed act bonus
  reaches 10,000 points. Earned Continues can be spent after game over.
  Sonic 3 & Knuckles saves special-stage progress as results begin and
  when a Hidden Palace crystal falls. Both updates keep your saved life
  count and the level where you resume.

- **Score extra lives:** Sonic 2, Knuckles in Sonic 2 and Sonic 3 & Knuckles
  award a life and play the 1-up jingle at each 50,000-point threshold.
  Sonic 3 & Knuckles caps the score at 9,999,990. Rewind restores the next
  threshold along with the score and lives.

- In standalone Sonic & Knuckles, star posts cycle between Slots and Pachinko.
  A star post activated with 50 rings opens Slots. Once all seven Chaos Emeralds
  are collected, giant rings award 50 rings.

- Slots switches to Sonic's roll frames on the same update that starts the
  goal fade, including when playing as Tails or Knuckles.

- **Sonic 2 and Knuckles in Sonic 2** now play cartridge demos when the title
  idles. The cycle runs Emerald Hill, Chemical Plant, Aquatic Ruin and Casino
  Night. Stock Sonic 2 opens with split-screen Sonic and Tails. Knuckles in
  Sonic 2 runs solo with its higher demo jump. Gliding and Super are disabled
  during its demos. The demo returns through SEGA on timeout or directly to
  the title on Start.

- **Sonic 1 and Sonic 3 & Knuckles** now play their ROM demos after the
  title idles. Sonic 1 cycles Green Hill, Marble, Spring Yard and its first
  Special Stage. Locked-on Sonic 3 & Knuckles cycles Angel Island, Hydrocity,
  Marble Garden, Flying Battery, Sandopolis and the second Super Emerald stage.
  Start exits a demo and the next idle period continues the rotation.

- Sonic 1 draws the act number over the blue oval on the results card. Drum
  samples resume when level music follows the special-stage theme. Leaving a
  special stage also restores the active display projection, keeping sprites
  aligned with terrain when switching to a game with a different aspect ratio.

- **Sonic 2 and Knuckles in Sonic 2** now recognize their level-select debug
  cheats and use the cartridge object lists and accelerating cursor for
  B/A/C placement. Rewind restores the cursor and its placed objects. The
  unlocked cheat survives title attract demos. Select Engine free-fly in
  Settings to use the debug movement shortcut.
- **Sonic 2 runtime art:** the Wing Fortress Tornado cue and shared animal
  and explosion graphics now change tiles as the native queue services them.
  Their prior pixels remain visible until the write, and rewind restores
  partially written art. Knuckles in Sonic 2 uses the lock-on ROM for its
  queue's pattern sources.

- **Launch Base Act 1 miniboss:** retiring box panels now submit the cartridge's
  art restore requests in order. Knuckles queues bubbles for each lingering
  panel. Other characters queue monitors, spikes and springs, then bubbles when
  the subtype-$C panel retires.

- **Launch Base Act 2 spin launchers** can launch Tails while the launcher is
  outside the camera.

- **Launch Base rolling drums** use the rider's current collision radius when
  catching them in midair, preserving their height if the radius is already
  at its standing value.

- **Sonic 1 special-stage results** now advance the object V-int clock on each
  native finish, tally and exit wait, preserving its phase through the level
  reload. Results setup and straight-line return code add no tick.

- **Sonic 2 and Knuckles in Sonic 2 special-stage results** now show a
  flashing Perfect Bonus and tally an extra 50,000 points when every spawned
  ring is kept. Both tally sequences play blips in phase with the results
  loop's V-int counter.

- **Sonic 2 music and sound effects** now cut short notes at the right
  time even when the tempo holds the note length. The extra-life tune
  also uses the cartridge's tone order for the PSG. Playback now
  reports read errors in the driver, uncompressed music and effects.

- **Sonic 1 and Sonic 2 FM audio:** duration-only commands after a rest
  keep the channel at rest, removing stray beeps in Sonic 2's Special Stage
  music.

- **Sonic 1 and 2 extra-life audio:** a jingle that plays over silence now
  keeps sound effects blocked for the cartridge's full fade-in hold. Sonic 1
  music fades finish with the original global stop even when no song is
  playing. The stop resets FM mode and lets new effects play again on the
  following service.

- The Sonic 1 audio comparison now respects the extra-life jingle's
  sound-effect block and uses the live stop command in Final Zone.
  Both recordings now match every chip write.

- **Sonic 1 music loads** now finish with the cartridge's FM and PSG note-off
  pass before the new song starts. The closing pass skips slots claimed by
  active normal or special sound effects.

- **Sonic 3 & Knuckles** now lets the 1-up jingle finish when you enter or
  leave a bonus stage. In 0.7, dropping out of the Gumball Machine just
  after collecting an extra life could cut the jingle short.

- **Sonic 2 extra-life audio** restores the previous song as the jingle
  ends. Sound effects wait until the last fade step has finished, so the
  next ring plays on the correct side. Requests refused during the jingle
  or the fade-in clear the sound-effect priority without advancing ring
  panning, gloop alternation or spindash pitch. The fade-in restores the
  saved priority, which the cartridge clears before backup. The PSG
  fades even when its volume envelope is holding. Earning another life
  during the fade now preserves the time left before the next step.
  Repeated spin dash charges climb in pitch, and the 1-up jingle clears
  the previous sound effects as it starts.

- **Death Egg's final fight:** entering the arena now links foreground and
  background rows 4 and 31 to the same terrain as foreground row 0, as on the
  cartridge. Rewind preserves those links and edits to the shared terrain.

- **PAL music in live play:** Sonic 2 adds a music update every five driver
  services, except during the drowning countdown. Standalone Sonic 3 repeats
  the music and sound-effect update on services 6, 12 and 18, then every six.
  Sonic & Knuckles and locked-on Sonic 3 & Knuckles repeat on services 6, 11
  and 16, then every five.

- **Sonic 3 & Knuckles audio tools** now reach the global stop on schedule
  when reading samples directly during a fade with no song playing.

- **Knuckles' glide-slide dust:** Sonic 3 & Knuckles and Knuckles in Sonic 2 now
  emit dust when Knuckles slides out of a glide. In Angel Island, the dust slots
  let the first giant-ring flash start on the correct frame, so Knuckles can
  grab the ride vine after the special stage.

- **Sonic 1 and Sonic 2 title cards** now count each serviced wait toward the
  V-int clock used by objects, preserving the timing phase carried into the act.
  Sonic 2 and Knuckles in Sonic 2 arm the exit after the first locked object pass.

- **Sonic 2 spindash release:** the sound effect now keeps the cartridge's
  original FM5 transpose byte. The opening FM hit and delayed PSG noise sound
  the same.

- **Sonic 3 & Knuckles badnik score popups** now rise from the freed animal's
  first object pass, matching the cartridge's timing and slot allocation.

- **Hydrocity water walls:** the horizontal wall and vertical geyser now use
  the coarse camera window and previous render pass to choose when to
  disappear or begin cleanup. The window retains the original bounds at
  native width and expands to keep walls loaded in wider viewports. Respawn
  bits clear at the native callbacks, enemy art reloads on cleanup underflow,
  and spray advances the random stream only after a forward slot is available.
  Debris tumbles more slowly underwater. Spray and splashes finish their
  own animations and release their slots, including after a rewind.
  Both walls send the sound cleanup commands when the eruption ends.

- **Knuckles in Sonic 2 and Sonic 3 & Knuckles:** grabbing a wall initializes
  Knuckles' animation duration and cursor to the cartridge values.

- **Mushroom Hill and Carnival Night Act 1:** Solo Sonic's scripted Tails
  starts at Sonic's centre and takes flight on his first CPU dispatch. While
  carrying solo Sonic, Tails updates Sonic before his own movement in both acts.
  In paired play, Tails keeps his flight timer and responds to CPU flap inputs
  after releasing Sonic.

- **Mushroom Hill's Madmole** waits for the previous frame's sprite visibility
  before emerging. Its side drill can grab Sonic after a pulley releases him
  earlier in the same frame.
  Mushroom Hill pollen now finishes its rise offscreen before retiring,
  so the pollen cap and random draws follow the cartridge. Mushroom catapult
  caps now run in their own slots, so a drill can release Sonic before the
  side cap checks his footing. Jumping off a mushroom parachute preserves
  Sonic’s position as the roll starts. A hit during the ride keeps its full
  knockback. The parachute clears its contact on release, even when a
  platform has already caught the rider. A parachute with no remaining riders
  drifts away without grabbing another player. Carrying parachutes now check
  terrain at the upper and lower corners of both sides. Spilled rings now wait
  for their owner slot to dispatch before claiming slots for the rest of the spill.
  The Act 2 handoff retains live Act 1 object slots and shifts the eligible
  objects with the level.
  Fast twisted-vine entries preserve the existing movement lock when the
  cartridge skips writing a new one.
  Swing-vine segments and handles now occupy their own object slots, which
  preserves spilled-ring bounce timing.
  A released swing vine keeps returning through its rest angle before it
  damps, so its handle reaches the original position for the next grab.
  Sonic 3 & Knuckles spilled rings use the live V-int counter for floor probes.
  A ring you pick back up now keeps its object slot through all four
  sparkle frames and the final draw, four updates longer than before.
  Rings lost during the player touch pass enter the collision list before
  the next pass, where their overlap can end the scan before a badnik.
  Curled vines apply a new rider’s segment pressure after the first continued ride.
  Pulleys release held riders when their last rendered visibility bit clears.
  Each handle checks for a rider on its own turn, so a gust can move Tails
  into reach. The Act 2 boss's spikes stop hurting players during its hit flash.
  The miniboss camera worker runs on its allocation frame when its object slot
  is still ahead of the dispatch cursor.

- **Carnival Night Act 1:** Solo Sonic's temporary Tails starts at Sonic's
  position and takes flight on his first CPU dispatch. Tails keeps flying
  and playing his flight sound after setting Sonic down. The carry cooldown
  starts at the cartridge value and advances during the team flight pass.
  If the opening flight is skipped, Tails keeps his position and follows
  Sonic's recorded path. Players who slip off the miniboss's spinning top
  can hit its side on the next update. Knuckles can no longer cling to
  the tunnel or arena wall while the wall lock is active.

- **Angel Island Act 2:** defeating the miniboss sends four flickering pieces
  of wreckage falling from the ship, as on the cartridge.

- **Angel Island Act 2:** the end boss now loads and shows EggRobo's head when
  Knuckles reaches the fight. Sonic and Tails keep Eggman's head. Rewind
  preserves the art queue's progress through the encounter. The arena camera
  bounds begin expanding on the boss's first repositioning update. The boss
  returns to the cartridge's emerge routine when the repositioning timer expires.
  The boss can take a hit on the first player update after it emerges.
  The propeller flames and bombs follow the cartridge's firing and collision
  timing, and the bombs keep their original fall speed.

- **Angel Island Act 1 right-wall transitions:** Sonic 3 and Sonic 3 & Knuckles
  now use the direction of the terrain probes for the ROM's penetration counter.
  A deep right-wall probe arms a three-count hold. Subsequent shallow negative
  right-wall results spend one count, keep the wall angle and leave X in place.

- **Placed rings in patched and hosted levels** use the underlying
  game's vertical placement and clipping rules. In Knuckles in Sonic 2, rings
  disappear as their centres cross the top of the screen, as on the cartridge.

- **Sonic 2 Mystic Cave:** each rotating crate gets its final movement and
  solid-object pass before its slot is freed. A crate set keeps only the
  children that fit in the object slots available when it loads. In two-player
  mode, crates that survive the unload of their parent's block keep their
  original display orientation. The drawbridge skips edge balancing for
  riders, matching the cartridge. Swinging platforms use the same contact
  height when a player lands and while they ride.
  The Act 2 boss completes its setup before
  starting its descent, matching when the cartridge first allows contact.
  Its drill checks return to the vehicle body check, so invulnerable Sonic
  can still hit the body when he overlaps a drill.

  riders and unloads when its hinge leaves the object window. Swinging
  platforms use the same contact height when a player lands and while they ride.
  Landing on a solid after releasing a vine clears the hanging pose.
  Spike platforms use their subtype width to decide when a rider balances.

- **Sonic 2 Oil Ocean:** the oil surface releases riders as soon as they become
  airborne. Sliding spike pairs stay active while either travel endpoint is
  inside the cartridge's object window. Pressing a direction while sliding
  preserves the running animation's progress. Landing on oil clears the
  fan tumble before the next player animation pass. A popping lid can set the
  push pose while Tails moves away along its lower edge. Tails no longer takes
  another hit from the boss while falling after death. Airborne players keep
  their roll animation when they pass a nearby monitor without landing on it.
  The boss retains any remaining hit cooldown while it switches weapons and
  resumes the countdown after the next hit.
  The oil surface is now an object in its reserved slot, as on the cartridge,
  so it runs in the level's first object pass and survives a placement reset.

- **Sonic 2 Metropolis:** rotating platforms use their subtype width to decide
  when a rider balances at an edge. Spin tubes keep sampling the pad while
  carrying Sonic, so Tails receives the correct follower inputs. Block
  spikes use their origin to decide when to unload, and Shellcrackers
  aim at the closer player by horizontal distance.

- **Sonic 2 Death Egg:** the Death Egg Robot's head becomes vulnerable when the
  body finishes rising. Its forearms retain fractional movement during punch
  wind-up, travel and return.

- **Knuckles in Sonic 2:** forced-spin triggers hand off from gliding to Roll.
  Wall grabs use the top collision bit when checking for a ledge.

- **Sonic 2 Hill Top and Wing Fortress:** seesaws use the impact speed from
  the landing frame, Rexon heads use the first free object slots, and launch
  catapults release riders when their platform contact ends. In Knuckles in
  Sonic 2, horizontal propellers release the glide pose when the wind catches
  Knuckles, and a signpost can revert Super Knuckles during a glide without
  interrupting the pose. The Wing Fortress laser case opens on the cartridge's
  animation schedule. The lock-on Tornado sequence uses Knuckles' scripted
  inputs and preserves the grabber's hold when Super runs out.

- **Sonic 2 and Knuckles in Sonic 2:** the player collects placed rings
  before checking for enemy or boss contact. Rings collected on a damage
  frame now count toward the spill and stay collected.

- **Sonic 2 Sky Chase:** Nebula bombs allocate after the bomber's slot, so they
  can initialize their hitbox on the frame they spawn. They advance using the
  incoming fall speed before gravity takes effect.

- **Sonic 2 Chemical Plant Act 2:** the visible water surface and underwater
  palette split now bob at the same height where Sonic enters the water.
  Routine-zero interrupts during wet title loads publish the selected palette
  while retaining the previous sprite table. Chemical Plant and Aquatic Ruin
  now dispatch the two reserved water-surface objects before the layout objects.

- **Sonic 2 Chemical Plant:** blue balls use the previous sprite pass to decide
  which gloop sounds to queue, matching the cartridge at screen edges and
  on the first launch. The sound driver handles alternating playback. The
  foreground pylon keeps its reserved slot, preserving spin-tube handoff order.
  A Grabber's box, legs and string are now separate objects in their own
  slots. They run in the same object pass as the cartridge and clear their
  slots when the Grabber is gone. A Mystic Cave drawbridge's log child is
  likewise an object that runs in the same pass; the drawbridge removes it
  as it leaves.

- **Star-post restarts after a death:** in Sonic 1, Sonic 2 and Sonic 3 &
  Knuckles, the act timer resumes from the time the star post saved, as on
  the cartridge, instead of restarting at zero. The end-of-act time bonus
  after such a restart now matches the cartridge.

- **Sonic 2 SEGA and title screens:** the original music-stop request goes
  through the sound mailbox, so an admitted stop waits for a compressed song
  load to finish before it takes effect.
  Resuming from the game shelf drops the shelf's music commands so pressing
  Start on the title screen can fade the music in the right order.

- **Original Sonic 3 SEGA chant:** music and sound requests left in the
  mailbox at entry or written while the chant plays no longer start after it.
  A stop that ends the chant is cleared with the other pending requests.

- **Sonic & Knuckles and locked-on SEGA chant:** starting the chant stops
  music and sound effects that are already playing, as on the cartridge.

- **The Doomsday Zone:** the second boss phase preserves the ship's fractional
  vertical position, Hyper Sonic's after-image uses the original history slots,
  and his palette keeps cycling through the white exit fade.

- **Sky Sanctuary Act 1:** distant EggRobos grow into view using the cartridge's
  scaled fly-by art. The small Death Egg's art loads when Knuckles leaves
  the arrival beam.
  Riders balance at the cartridge's edge on the Sanctuary teleporter pads.

- **Sky Sanctuary teleporters:** Riders balance at the cartridge's edge.

- **Sky Sanctuary boss art:** The Green Hill and Metropolis recreations
  queue their art and the Mecha Sonic head on their original dispatches,
  preserving later art loads.

- **Super Tails:** The attack Flickies queue their cartridge art before they
  become active, preserving later art loads across a level restart.

- **Super and Hyper Sonic:** Enemy contact uses the normal body hitbox during
  powered forms, including when the airborne ability flag is set.

- **Lava Reef results pose:** The flat lava surface keeps an existing rider
  grounded when object control holds the player in the ending pose. The boss
  results load the character name at the Act 2 art address, letting the
  tally finish and release the player.

- **Super Tails:** The attack Flickies queue their cartridge art before they
  become active, preserving later art loads across a level restart.

- **Hydrocity Zone Act 2:** the boss turbine starts the rising water platform
  on the correct frame, so rolling Tails lands at the original height. The
  water column can lift Super Sonic and players with the invincibility power
  once their hurt timer has expired. A throw leaves the player free to switch
  out of Roll on landing. The platform still seats players under positive
  object control before the spray runs, and the spray throws both players
  on the boss-defeat pass. A final hit stops the fan hurting players but
  lets a spin already in progress finish and release its bubbles before
  the machine breaks apart. The boss finishes moving on the final hit,
  keeping the escape ship and its explosions in step. A dying player's
  old pushing pose clears when
  a solid block or spinning column moves beyond its contact bounds.
  Releasing a spindash preserves an already-running Roll animation.
  Sonic stays seated on the opened capsule through the victory pose.
  Repeated fan cycles retain the spin-down timer, so the water spray begins
  pushing Knuckles at the same point as on the cartridge. The descending
  platform keeps its last moved height, releases riders when its wait
  underflows, and retires on its next update. The capsule preserves Knuckles'
  ending pose when the solid check runs after results start.
  Saved returns reserve the
  title card's object slots before placement, and spinning columns use their
  original anchor to retire. This preserves bridge and wall contact order. Sonic and
  Tails resume their animation from the correct frame after a spinning
  column releases them.

- **Hydrocity Act 2 cutscene exit:** Knuckles uses the previous render pass to
  leave the scene. Two gradual camera workers restore the vertical and
  horizontal bounds in their original order.

- **Hydrocity miniboss results:** the four rockets break away as debris
  while the engine and exhausts release their slots on the next step.
  The water column keeps its place through the handoff. The bonus stars at the nearby
  checkpoint now turn in the original order. The signpost controller restores
  Sonic and Tails to Wait in the original object order. The separate pad
  controller locks input before the restore and starts the underwater
  carriers when the title finishes.

- Falling signposts in **Sonic 3 & Knuckles** rebound from terrain walls
  before landing. The sign and its base move with the scenery as you
  enter Act 2. In Death Egg the sign falls again when the floor opens.

- **Marble Garden Zone Act 1:** the retained results object waits for its
  title-card children to leave before the signpost starts the Act 2 camera
  expansion.

- **Sonic 3 & Knuckles breakable walls:** a hit from below preserves
  the wall and the resolved velocity. Knuckles can still break a
  standard wall with an airborne side hit.

- Vertical platforms in **Marble Garden Act 1** move on the pass that
  sees the dash trigger or Tunnelbot release. Their solid checks use
  the updated positions.

- Moving trigger platforms in **Marble Garden** clear the player's Push
  status and restart the walk animation when the player leaves their side.

- **Marble Garden's Mantis and Bubbles** free their slots on the same
  update as the cartridge. Spilled rings now check the floor on the
  correct turn as the enemies leave the screen.

- **Marble Garden Act 2 launcher:** the passive top seats riders from the
  position its launcher just published. Autonomous tops retain their own
  pre-movement contact position.

- **Marble Garden Act 2 reload:** switches from the first act clear before the
  new layout loads, so its trigger platforms wait for their own switches.
  Adjacent trigger platforms resolve contact in live object order, so the
  side contact only sets pushing after the player has landed.

- **Marble Garden Act 2 collapse:** Tails keeps his Wait pose at the edge of a
  falling rock carrier.

- Animals released from the floating capsules in **Angel Island**,
  **Marble Garden**, **Launch Base** and **Lava Reef** wait on the
  moving capsule, circle the player and fly away after the results.
  The moving button and both propellers now follow the capsule on
  their own turns. Releasing the animals no longer consumes extra
  random numbers. Rewinding after the capsule disappears keeps
  the animals in flight until their original exit.
  In Marble Garden, the capsule drifts left as the results appear.

- **Marble Garden Act 2 end sequence:** the drilling boss finishes its movement
  before defeat, and the floating capsule initializes before it starts patrol.
  Airborne Tails can press the button after leaving a solid. Results art queues
  on the results object's first update while Tails is carrying Sonic.
  Robotnik's escape ship keeps making explosions while it flies away.
  Detached drill parts and sparks fall clear of the arena, freeing their
  slots for the capsule on both routes.

- **Frame interpolation background continuity:** vertical camera movement no longer
  mistakes parallax band crossings for horizontal teleports. The previous frozen
  scroll phase is composed at the current vertical view before comparing horizontal
  offsets, including aligned vertical line/column arrays. Host capture intent is
  installed before scroll dispatch and independent of renderer history. AIZ1
  positioned coverage checks actual midpoint motion and restart capture; pair
  tests cover 224/448-row rasters. Sonic CD ordinary levels now opt into frame
  interpolation: all seven zone scrollers freeze native phase and camera-selected
  bands without advancing cloud/water clocks, preserving native scroll-lock/dead
  holds. Disc-backed checks cover actual blended pixels and exact-picture/state
  isolation in all seven Act 1 Present stages. Whole-native-pixel stepping remains
  unchanged. Internal sprite replay now reuses captured owners without inspecting
  the call stack for each sprite entry.

- **Angel Island screen events:** AIZ owns the canopy-wave origin and captures
  its publication with the shared ROM shake words. Shake setup respects stored
  death/restart routines and the contiguous timed table; water and bomb producers
  write the same flag without the water timer masking later bomb writes. Water
  timer edges publish through a game-neutral handler lifecycle; real-intro and
  independent last-offset rewind witnesses cover the publication boundaries.
  Running forward after rewinding past Sonic’s intro loads the main level
  art each time. Spikes and springs stay visible when the terrain changes,
  and rings still appear after a trip to Blue Spheres and past the signpost.

- S3K headless capture and route planning preserve the camera set by the
  native level load before player placement.
- **Sonic 3 & Knuckles** places solo Tails four pixels below the ROM
  entry position on level starts and saved-position returns, after native camera setup.
- **Mushroom Hill Act 2** keeps its entry camera bound until the title
  card that follows the Act 1 results finishes. Sonic can advance when
  the signpost controller opens the bound.
- **Sonic 3 & Knuckles** clears Duck when Down is released on a slope,
  so the next jump press takes the cartridge's normal jump path.

- When the object table fills in **Mushroom Hill**, a landing only
  advances the leaf pattern and random sequence for particles that appear.

- **Mushroom Hill screen events:** the end boss now starts the original timed
  horizontal shake at its final escape threshold, applied once to foreground,
  sprites and render bounds through the native camera copy. Background loop, animation
  bands and pillar collision positions belong to screen events and restore
  together with shake; rebuilding scroll output no longer changes gameplay.

- **Flying Battery event publication:** gameplay owns cloud drift, positions and
  shake setup; extra draws and renderer rebuilds preserve the completed event
  state, including after rewind. Subbosses request shake through its flag alone.
  Seamless reload supports mod-wrapped event providers; projected indoor views
  retain camera-copy shake, and rewind preserves timed as well as constant shake.
  The Act 1 terrain reload carries background mode and drift into Act 2.
  Act 2's cloud scroll cursor advances only for live addresses, matching the
  cartridge. This has no visible effect in shipped gameplay because allocation
  stops at the first failure and the cloud objects leave no gaps in the list.

- **Sonic CD (development preview):** Sonic CD runs from the user's own USA
  disc image (a cue sheet and its tracks, or a lossless CHD made from them with
  MAME's chdman, named by `roms.soniccd` or found in the ROM folder) as
  a stock game module on the shared engine. Nothing from the disc is in the
  repository. All 70 stage programs load: seven zones; acts 1 and 2 in the
  Present, Past, Good Future and Bad Future; act 3 in both futures. Each zone
  has its own presentation, objects and boss. Quartz Quadrant's booth sound
  fades after the booth gives out. Death restarts release held FM effects, as
  do pause restarts in every Tidal Tempest act and in Quartz Quadrant acts 1
  and 2. Ring sounds alternate speakers and resume on the right after the FM
  stop command. Palmtree Panic's solid boulders use the current section's
  graphics, replacing the title-card tiles after loading.
  The vertical tunnel doors in acts 1 and 2 now open from the left and block
  Sonic from the right while closed.
  The camera holds its position from the moment Sonic enters a giant ring.
  Flowers finish growing, diagonal springs and monitor rewards use their proper
  graphics, and object names follow the current stage's object table. The
  Palmtree Panic Act 3 time-stop monitor holds palette cycling and selected
  object animations until the stage reloads. Collision
  Chaos acts 1 and 2 have rotating spike chains with period-specific lengths
  and graphics loaded from the disc. With sprite limits enabled, offscreen object
  sprites no longer displace visible springs and blocks. Visible springs, blocks
  and stage rings share the sprite budget in object order. Stage rings draw
  once per frame, and unloaded rings in native widescreen margins stay frozen.
  The drums in Collision Chaos Act 2 now move with the animated tiles.
  In the Good Futures of Wacky Workbench Acts 1 and 2, sparks hurt Sonic
  only when lit. Rewind restores the moving drums and the spark flashes
  at the point you left them. The electric floor and bounce platforms
  also launch you on the same beat after rewind. If you rewind out of
  the Act 3 fight, the floor starts bouncing again.
  All ten Collision Chaos stages draw moving background bands from their disc
  layouts and keep the static bands repeating. Their foreground terrain wobbles
  along the lower part of the stage as it does on the disc. Defeated badniks
  play the disc's destroy sound, and Mosqui, Tamabboh and Palmtree Panic's Taga-Taga
  play their own effects on impact, firing, takeoff or landing while the badnik is
  on screen. Palmtree
  Panic backgrounds sample each row's own camera section, retaining static-row
  repetition without wrapping the moving scenery. All ten Wacky Workbench stages
  preserve their static backgrounds while moving rows scroll through the stage layout,
  including the scenery behind both boss arenas. Results show the changing
  score and bonus digits and play the tally, final chime and special-stage warp cues.
  Placed and lost rings that award a life play only the voice jingle. Wacky Workbench's
  bouncy floor plays its cue when it sends Sonic into a roll. Both Wacky Workbench boss
  defeat fades hold gameplay for 22 V-INTs each. Sprites, scenery and HUD
  tiles stay in place as the fade colors change. The level HUD updates its
  digits with the ordinary stage picture and shows the same point total as the
  results screen. Wider views extend CD object draw/touch and lifetime
  windows, centre boss locks, title cards, results and game-over text, and fill the time tunnel
  through its white fade. CD HUD pieces, including the time-period and warp icons,
  follow the centred or left-edge HUD setting in both widescreen draw modes.
  Special-stage widescreen extends the backdrop and projected floor. The
  centre picture, sprites, HUD and playfield retain their native dimensions,
  as do level walls and fixed-width programs. Holding Escape returns Sonic CD to the game shelf
  with a resumable card, the correct act label and settings restored on resume.
  Sonic plays on Sonic 1's physics
  with Sonic CD's own rules (spin dash and super peel-out, the extended camera,
  the 3D ramps, per-zone player routines and the idle timer that ends in
  Sonic giving up). The stage title card holds player controls from load until
  its art queue drains. Sonic keeps the walking pose selected by ground input on
  the frame he slips off a steep slope. Time travel, special stages
  (with pause during play, exit fades and a visible results tally that Start can finish),
  the title, ordinary title-idle stage demos with recorded disc inputs, stage
  select, Time Attack, Special Stage 8 from the sound test,
  both special-stage attract demos, backup RAM (saved in `saves/soniccd`),
  the opening video, both endings, FM
  effects, CD audio and PCM sound are hosted. Special-stage extra lives cap the
  campaign total at 249 and can award a life before the score caps. Level 1-Ups
  can raise lives past 249 and wrap from 255 to 0, where a living Sonic can
  still pause. Dying with 129 or more lives triggers Game Over, as on the disc.
  If Sonic CD cannot read your backup RAM, you can keep playing with
  temporary progress. The game leaves your existing save in place.
  Live rewind starts a fresh timeline after each time warp or act load.
  The Metallic Madness Act 2 Present attract demo plays past Bigbom’s first
  appearance and returns to the title when Start is pressed.
  In-level fades preserve later rewind history when older frames expire.
  Special-stage rewind reaches the first frame after the reveal.
  The FM loader also accepts verified Japanese and European discs
  containing the identical driver bank. The title's RAM DATA entry confirms a
  reset of Sonic CD's save to disc defaults.
  The prompt also runs in headless sessions.
  Linked objects in Collision Chaos, Tidal Tempest and Metallic Madness free
  their slots immediately when the disc calls for it, so later objects can
  reuse those slots in the same frame.
  In Metallic Madness, the spring riding a moving platform and the parts
  attached to spike blocks stay in place when the game rebuilds its objects,
  such as after a rewind or in widescreen mode.
  Rewinding in Metallic Madness keeps Sonic on the seesaw or walking
  platform. Crushers, lasers and propeller blades resume their attacks.
  Rewind also restores spinning and disappearing platforms, and works
  after a Scarab loses its beetle. Dango can finish curling and rolling
  from the same point in its attack.
  Time Attack follows the disc's object rules for time posts, the HUD time icon,
  1-Up monitors, the special-stage ring and the Collision Chaos intro.
  The special-stage ring disappears once Sonic holds all seven Time Stones,
  including after loading a save. Starting a new game clears the stones and
  makes the rings available again.
  Start pauses Sonic CD gameplay and music and allows frame-stepping during
  live play. During movie playback, recorded Start pauses and resumes the
  CD track or Past PCM according to the current time zone, including the
  destination once a time warp begins. Pausing stops the charge sound each
  paused frame. Passing a signpost clears the speed-shoes flag and leaves the
  boosted movement constants in effect until the next native physics write.
  Power-up music checks the live time zone, including the warp bit, before fading PCM.
  Press A, B or C during a pause to leave a Time Attack attempt or spend one
  life in the campaign. With lives left, Sonic restarts at the stage entrance
  with a fresh clock and zero rings. The title card stays hidden, and Quartz
  Quadrant acts 1 and 2 keep the saved checkpoint.
  Clearing Special Stage 8 opens an OpenGGF acknowledgement with the disc's
  ending music and a return to the title.
  Visual Mode plays the opening, both endings and the silent Pencil Test
  from the verified USA disc. Completing the good ending in Visual Mode opens
  a read-only Thank You disc preview. D.A. Garden plays disc music and can
  show a still view of Little Planet in the Present while music continues.
  The title-idle opening observes the disc program's screen-off wait before
  playback and before returning to the title.
  The stage-select Comin' Soon row opens an OpenGGF
  contact sheet of tiles from the verified USA disc. Back returns to the title.
  Held-key live rewind works inside special stages, including the three-frame
  floor pipeline, UFOs and effects. Stage rewind restores Tidal Tempest's rotate
  block parts, Wacky Workbench's launcher sides, and Stardust Speedway's swings
  and spring launcher parts. Tidal Tempest's water resumes at its saved height,
  bob phase, and pump speed. Stardust Speedway's Kanabun, Kabasira, booster
  sparks, and path swaps resume their saved animation script frame and timer.
  Rewind keeps Sonic on moving platforms and bending bridges in Quartz
  Quadrant. Wacky Workbench seesaws remember which pad carries him.
  Freezers release him on time, and bagworms start their attacks on the
  same frame as on the disc.
  In Palmtree Panic Act 1 Present, Amy Rose chases even a stationary Sonic
  until she's close enough to wait. Sonic can jump free, and removing Amy
  during a grab also returns control. Time Attack restores the stage palette.
  In Palmtree Panic, Quartz Quadrant and Collision Chaos, rewinding
  through a breakable wall, floor or pane of glass brings back the
  pieces at the point they had reached.
  The layout spawner preserves its cursors and live slots during gameplay,
  so objects load and run in disc order through the act clear. Explicit
  relocations rebuild the object window and refresh collision responses so
  Stageplay can capture rewind state at the destination.
  Rewind also restores the title
  card, HUD, and points popups. The master title lists Sonic CD when the disc is
  configured or found (`roms.default: scd` boots it directly) and verifies it
  against the USA release before starting. A CHD
  is verified by the same content fingerprint as a BIN/CUE set, so it is
  accepted exactly when its decoded tracks equal the Redump set; the reader is
  pure Java (CHD v5; `cdzl`, `cdlz`, `cdfl` and `cdzs` hunks or uncompressed;
  hunk CRCs and the header SHA-1s checked) and refuses delta, older-version
  and non-CD CHDs by name.
  The original D.A. Garden planet animation, ordinary-stage attract demos,
  the original Stage 8 credits and Japanese and European gameplay remain open. Disc audio, video songs and PCM sound follow the music
  and effects volumes; CD audio and PCM also share the FM presentation scale
  for their relative level. Special-stage dust replaces any active FM1 effect
  without retriggering or releasing its note. FM1 stays held until the next
  request for that channel.
  In Collision Chaos, Metal Sonic hovers a few pixels above and below his
  starting height. Amy and the exhaust follow him through each turn.
  Rewinding past Amy’s capture brings her back with the original colors.
  The chase can finish again and open the way past the spikes.
  Rewinding keeps the chase, swinging platforms, checkpoint markers and
  time-warp stars in motion.
  The time-warp stars animate from the disc in every
  stage, including Tidal Tempest. While the warp stars are active, Sonic keeps
  his rings when he lands on spikes with the disc's warp check or touches a
  Tidal Tempest boss missile. The stars also protect Sonic from Wacky
  Workbench's freezer, electric beams and sparks, and let him attack Metallic
  Madness's Scarab from its vulnerable side. Defeating it rebounds Sonic.
  When a Scarab, curled Dango, or Kabasira shot hurts Sonic, his lost rings
  scatter in the contact frame.
  Grabbing a Wacky Workbench hang
  bar ends star protection and resets the warp timer. Robotnik's projectors can be destroyed in the
  Past. In the Past acts of Palmtree Panic and Wacky Workbench, the projectors'
  flying and ground hologram animals use art from the disc.
  In both Collision Chaos Past acts, the flying and ground holograms use
  the projector's art and animate from the disc. In Palmtree Panic and
  Collision Chaos, hologram animals keep their slots until their projector
  shuts down or unloads.
  In both Tidal Tempest Past acts, two hologram animals circle the projector
  and vanish when Sonic shuts it down.
  Wacky Workbench's layout animals fly or hop after the projector is destroyed
  and in the Good Future.
  Layout objects claim slots before Sonic's turn, so player bubbles and splashes
  use the slots left by the layout pass.
  In Stardust Speedway, rewind restores fireflies and their sparks together.
  The race with Metal Sonic frees the slot for a booster spark on its first
  turn so the following objects appear in the disc's order.
  Stardust Speedway's freed ground animals hop twice before turning. Its
  flying animals now flap with the disc's sprites and retire on the native
  frame. Palmtree Panic, Quartz Quadrant and Metallic Madness draw their
  freed animals from the current section's graphics. Freed animals check
  their range after drawing, as on the disc.
  Accuracy is measured against native recordings made on an emulator running
  the USA disc: 26 of 28 full-act routes (start to signpost) equal native on
  every compared field to their end (146,390 of 149,633 rows), and 68 of 70
  fourteen-second stage fixtures do (56,879 of 57,049 rows). On a focused rerun,
  the recorded Metallic Madness Present act 2 route also matches through its end.
  Its walker platforms let Sonic pass their sides, and the invisible blocks let
  him jump through from below. A separate native recording captures Metallic
  Madness Past act 1 through its signpost, tally and Act 2 Present exit state.
  The engine matches the recording's player and camera through the last trace
  row. Metallic Madness lasers shrink Sonic on the original contact frame.
  In Sonic CD, a jump clears the look double-tap timer, so the first Down after
  landing starts a spin dash instead of looking down. A falling Metallic Madness
  spike crusher carries the player standing on it at its own speed, and it
  crushes a grounded player beneath it.
  In Stardust Speedway and Metallic Madness, a curled Dango bumps rolling
  Sonic away and reacts as an ordinary enemy to standing Sonic, including the
  rebound on defeat. Kabasira's shot bursts on rolling contact and can be
  defeated with a rebound by unrolled, invincible Sonic. Tidal Tempest hosts
  its vertical moving blocks,
  break poles and stationary spike balls, with sprites loaded from the disc. In Act 1 Present,
  Sonic can ride the rotating swing and raise the elevator with its pressure
  switch. A break pole keeps its release timer through hurt, death and
  drowning. Sonic can still climb while drowning. After the pole releases
  him, he returns to the walk pose and can steer as he falls while the
  bubbles slot continues the sink. Tidal Tempest's post-scroll
  currents use the retained direction on the hurt recovery frame. R42A matches
  through the results and next-act handoff. Both Tidal Tempest Act 3 boss
  recordings now verify Sonic's water re-entry after Robotnik escapes. Boss
  bubbles turn and pop where they do on the disc, and the boss slot comparisons
  run through the end of both recordings.
  Amenbo and Taga-Taga missiles free their object slots at the disc's despawn checks.
  Rewinding in Tidal Tempest keeps air bubbles within reach and carries
  moving platforms, missiles and prizes through their remaining turns.
  Splashes keep their place in the sequence, so a rewind no longer
  changes the timing of a later boss hit. The opening crush blocks
  move a full pixel on their first turn. Falling spikes in Quartz
  Quadrant remain dangerous until their top edge clears the floor.
  In Quartz Quadrant, Kumo Kumo counts the landing frame towards its
  next jump, and its web releases Sonic on time after a rewind.
  Quartz Quadrant Past conveyors
  change speed on the warp trigger frame, and the R51B short fixture matches
  all 569 recorded rows. Metallic Madness Act 1 hosts Poh-Bee and its swinging
  weights. Its shared badnik defeat and Good Future explosion preserve native
  slot use. Ring counts and positions match native over the 28 recorded routes
  and two Palmtree Panic loops. Ring spills and slots now match throughout the
  recorded Metallic Madness Present, Past, and Good Future routes. In Quartz
  Quadrant, Noro Noro frees its spike slot when Sonic leaves range, preserving
  the disc's object allocation order. Metallic Madness uses the collision type
  to decide which objects Sonic can touch across layers. Sonic can recover
  dropped rings on the layer where he was hurt. That layer also sets the spill's
  initial sprite bucket and tile priority. In Stardust Speedway and Metallic
  Madness, object terrain probes update sprite priority as they read collision
  blocks, including wall probes and dropped rings. Dropped rings and other
  floor-probing objects lose high tile priority when their probe reads an ordinary
  chunk. In Wacky Workbench, floor, wall and ceiling reads track each object's
  loop path and clear tile priority on entry through the loop chunk. Seesaws
  probe the inward edge of their pads, and Bata-pyon and the bounce platform
  use the native upward ceiling probe. The Past
  robot generator reacts to rolling contact over the disc's wider touch box.
  Destroying it now counts toward the Good Future even after you lose
  a life or travel through time. Destroy both generators in a zone
  to reach its Good Future boss.
  Stage loads clear the state native
  clears, so playing stages in any order matches playing each alone. In normal
  play, `gameplay.loadTimeSimulation` uses emulator measurements in `FAST` and
  `PROFILED` to estimate the stage load's routine-zero interrupts and pace the
  video player's disc wait. Every stage counts its graphics waits, 22 palette
  fade services and first gameplay service. In `NONE` and on entries without
  a measurement, the clock starts at 23 or more and reaches at least 24 for
  the first object pass. Queued graphics can raise both values. Continuous
  Sonic CD replay takes the recorded routine-zero count for each represented
  fresh load and admits V-INT drops observed during play. A deferred load
  establishes the clock at its first gameplay service, keeping the host fade
  out of the new clock.
  Continuous trace replay can follow the first ordinary attract demo from
  the title's idle rotation back to the title. Sonic's controls come from
  the disc demo tape, and the last object pass preserves the outgoing camera.
  The canonical suite includes a native USA movie of this round trip.
  A checkpoint or time-warp load uses the graphics list
  selected by its stage program when looking up measured timings. The capture tools can film Sonic CD
  by trace name, catalog index or path. Video export and no-GL `--verify` use
  the same stage replay and comparison as the headless tests. `--no-hud` hides
  the HUD, and a clip can continue past the trace into the game's own flow,
  such as a time warp. Queued test runs
  pass a USA CHD found in the project folder as `-Dsoniccd.disc.path`
  (identified by its CHD header; the disc is verified whole when opened), so the
  single-disc Sonic CD tests run without a hand-set media root; the regional
  and CUE-layout checks still take `-Dsoniccd.media.root`. A single-disc test
  that still skips while the disc is supplied now fails the category run. Third-party code is credited in `NOTICE.md`:
  the backup-RAM format code follows superctr/buram (MIT), and the PCM chip and
  stamp pixel renderer are translated from MAME (BSD-3-Clause). The stamp
  renderer computes the title clouds and special-stage floor pixels directly.
  Genesis Plus GX serves as BizHawk's reference core. The earlier code derived
  from it (non-commercial licence) was replaced. Most shared-engine changes are selected by
  Sonic CD alone (listed in the engine map); a few apply to every game and
  were checked against the other games' trace replays: wall-probe angle
  writes, the left headroom probe, the replay driver's lag-row pad rule and
  the speed-shoes timer skipping the turn on which a hurt state ends. See
  [game status](docs/guide/playing/game-status.md#sonic-cd-development-preview).

- **Widescreen that plays like the original:** a new setting,
  `display.widescreenDrawMode`, chooses how a wide screen plays. `EDGE`, the default,
  is the existing behaviour: objects wake up across the whole wide screen, so a 16:9
  game plays a little differently from a 4:3 one. `NATIVE` keeps the game itself on
  the original 320-pixel screen and draws the extra width as scenery, so every screen
  size plays exactly the same game. That makes widescreen fair for time attack, races
  and shared replays. Objects in the extra width that the original game has not woken
  up yet are drawn where they start in either margin, in normal colours by default
  (set `display.widescreenDormantStyle` to `GREYSCALE` or `HIDDEN` to change their
  appearance). Objects that animate in place play their animation there; anything that
  moves is drawn still. They come to life when the original screen reaches them.
  When it leaves them, an object that was standing still keeps the look it had,
  and one that moved goes back to where it starts. Destroyed objects, including
  collapsed platforms and broken Hydrocity bars, stay out of the margins
  until the game respawns them. Rings waiting in the extra width spin in
  step with the live rings, and collected rings stay gone. Sonic 1 shows
  every uncollected ring in a dormant group at its original spacing. Title cards and
  results screens time their exits from the game's own screen rather than the
  picture, and results screens and title, level select and save menus sit centred
  in the wider picture instead of one margin's width to the right. The HUD stays
  fully visible when the wider picture slides to frame a locked boss arena.
  With interpolation on, the HUD stays in place at either anchor when the camera
  starts following Knuckles in Angel Island Act 1. Where the wider picture
  holds still against the level's edge (the start and end of an act, or a
  narrow arena) while the original screen moves inside it,
  the background and background-speed objects (Sonic 1 and Chemical Plant pylons, Angel
  Island foreground plants, Flying Battery and Sky Sanctuary clouds) hold still with it
  instead of scrolling behind a still foreground, and resume from the same place when the
  picture starts to move. Interpolated pictures use their own camera position to frame
  the wide margins, preventing per-frame judder when first moving right in Green Hill. The background in the side margins is the right scenery: Green
  Hill's mountains and bushes no longer swap for scenery further along the level at the
  left edge. A wider picture never delays the next act or the enemies' art. In
  Sonic CD, dormant object preparation waits for the act-entry fade to finish.
  Flying Battery Act 1, Lava Reef Act 1 and Sonic CD's Stardust Speedway Act 1
  now open with dormant objects visible in the margins. Recorded Sonic 3 &
  Knuckles runs can also be filmed wider than 320 in Hydrocity and Marble
  Garden, where they used to stop with a full KosM queue. Tests run Sonic 1,
  Sonic 2 and Sonic 3 & Knuckles at 32:9 and 4:3 with the same input and check
  that the game state matches on every frame. The capture tool gained
  `--draw-mode` and `--dormant-style`; both are pinned so
  a personal setting never changes a capture.

- **Knuckles sidekick respawn:** Knuckles returns in his glide pose, facing
  his direction of travel, and switches to the falling pose when he drops.

- **Walking partners jump back in where there is no floor:** a CPU partner that
  returns by walking in (a Sonic partner, or a walking mod character) used to wait
  off screen for good wherever the level had no terrain floor to walk in on, such
  as the Sonic 3 & Knuckles final boss arena, whose floor is made of objects. After
  three failed walk-in attempts it now jumps in from below the screen with the
  jump sound, arcs over the leader, and follows again as soon as it lands on
  terrain or on a solid object. It takes no damage until it lands, and if it falls
  out again it waits and retries. Where the walk-in already worked it is unchanged.
  This is an engine extension; see "Multi-Sidekick Daisy Chain" in
  [known discrepancies](docs/status/known-discrepancies.md#multi-sidekick-daisy-chain).

- **Custom team object interactions.** Extra CPU partners can now ride Sonic 2
  conveyors, use path switches in Sonic 2 and Sonic 3 & Knuckles, and launch
  from Sky Sanctuary's retracting springs. Grounder can detect and face the
  nearest teammate. Each spring rider keeps an independent launch sequence
  through rewind. Controller 2 and dedicated native P2 slots still belong to the
  first partner.

- **Crash page:** an engine fault during play or on a menu no longer closes
  OpenGGF. The game that failed is torn down to the game shelf and a crash page
  opens over it, with a MICA gag for the kind of fault (holding the bomb, an
  Atari ST homage; tangled in cassette tape after a rewind fault; teetering over
  missing ground when a level fails to load), a row of bombs, the exact error
  and where it was raised. The full report is saved to `crash-reports/`.
  **Report on GitHub** opens a pre-filled issue form (new
  `.github/ISSUE_TEMPLATE/crash.yml`) through `openggf.com/report`, which the
  website redirects to the current issue tracker, and the player reviews and
  submits it themselves, with the home folder written as `~` and the trace shortened to fit
  the link; **Copy report**, **Details** and **Return to games** cover the rest.
  Choosing the picture, or the details key, swaps it for a QR code of the issue
  form with a title naming the error, for reporting from another device (Project
  Nayuki's MIT-licensed `qrcodegen`, listed in `NOTICE.md`). The failed work is
  never resumed, and a second fault, a failed teardown, tests and headless tools
  still rethrow; `-Dopenggf.crash.rethrow=true` restores the old behaviour. The
  pictures are reduced from generated drawings by
  `tools/modding/crash_screen_art/reduce.py`.

- **Lava Reef 1 frame hitches:** two stutters on the Lava Reef Act 1 route are
  gone. When the rock crusher opens the floor, the engine rebuilt the whole
  foreground layer (10-60 ms in a frame); it now redraws only the rewritten layout
  cells and uploads only their rows, and a test checks the result against a full
  rebuild. A sprite update of about 65-70 scattered tiles passed the old 64-tile
  limit and uploaded their whole bounding rectangle, about 37 times the changed
  bytes, and that one driver call took 1-100 ms. Changes of up to 256 tiles now
  upload only those tiles, joining neighbours in a row (about 0.02 ms there). The tilemap shader also no longer looks up its uniform
  locations on every draw. Pixels are unchanged.

- **Layout-edit frame hitches in every zone:** any change to a level's layout,
  block or chunk data made the engine rebuild and re-upload the whole foreground
  layer: 7-57 ms and 2-4 MB in one frame. Marble Garden 2's collapse did this about
  every seven frames; Sandopolis doors and passages, Flying Battery and Launch Base
  area swaps, the Angel Island battleship, the Casino Night 2 boss walls, the Wing
  Fortress rivet and the Hill Top 2 earthquake (which changes only the background)
  all stuttered. The foreground now keeps a record of the layout it was drawn from,
  redraws only the layout cells whose layout, block or chunk data differ (about
  2 microseconds a cell) and uploads only those rows, as separate spans when the
  cells are far apart. This covers every writer, tiles written straight into the
  image, prebuilt act-transition images and rewind restores; tests check each
  writer's result against a full rebuild. The Lava Reef crusher's single-cell path
  is folded into it. Pixels are unchanged.

- **Wing Fortress** saves cannon-platform contact facts without formatting
  diagnostic text on collision frames. The trace diagnostic still displays the
  last contact when requested.

- **Sonic 1 and Sonic 3 & Knuckles** prepare stock object factories during
  level setup, removing a hitch when the first layout object spawns.
  Launch Base alarms reuse the stock factory table for their Flybots.

- **Level load frame hitches:** every death respawn, act change and new game
  built the whole level's foreground layer in the frame that finished the load
  (9-16 ms, about 50 ms for Icecap 1), on top of the reload itself. A load now
  draws only the columns around the camera; the rest of the layer is drawn a slice
  per frame (about 1 ms) over the following frames, nearest the camera first, from
  the layout recorded at the load, and every foreground draw first draws any column
  it is about to show, so no visible pixel comes from an undrawn part, whatever the
  camera jump, picture width or per-line scroll. A respawn in the same act keeps the
  drawn layer and redraws only the cells the reloaded layout changes, and the Angel
  Island intro and fire transition no longer build whole-level layers in advance.
  Tests check every step against a whole-level build. In Sonic 3&K a death
  respawn also decodes its act on a background thread during the fade to black;
  the reload still happens on the same frame and uses that decode only if the
  inputs a load at that moment would use are unchanged, else it decodes as
  before. Death respawn frames went from 33-45 ms to 17-32 ms, act changes from
  25-82 ms to 15-25 ms (Casino Night 2 to Icecap 1 from 73-133 ms to 26-52 ms),
  and the frames that follow stay under 2 ms of foreground work. A new game
  after GAME OVER is unchanged (40-75 ms). Pixels and gameplay are unchanged.

- **Art upload stutters:** changing level art, animated tiles or a tilemap no
  longer makes the frame wait for the graphics driver. Uploading straight from
  memory made the engine wait until the driver had worked through everything
  queued before it. On an integrated GPU that also draws the desktop, one small
  update could take 100-700 ms: the Angel Island 1 intro, Hydrocity, Flying
  Battery, and about 230 ms at the Marble Garden act change. The art now goes
  through a pixel buffer that the GPU copies from, so the frame carries on. Over
  twelve runs per side on the integrated GPU, uploads slower than 16.7 ms after
  the level had loaded went from seven (worst 701 ms) to none (worst 8 ms); the
  discrete GPU was already below 12 ms. Loading object, HUD, player, title-card,
  special-stage and title-screen art, and Sonic 1 and 2 animated tiles, still sent
  each 8x8 tile through the buffer on its own: about 7,500 uploads per Sandopolis
  respawn, one of which waited 83 ms on the integrated GPU and up to 278 ms on the
  discrete GPU at a special stage entry. That art is now written in one batch per
  set-up step, so a respawn makes about five uploads for it, taking well under a
  millisecond. Level tiles are still uploaded one at a time while a level loads. Each
  art upload also stopped allocating a version record and a boxed tile number,
  about 16% of Angel Island's per-frame allocation. Pixels are unchanged.
  Atlas and tilemap uploads now reuse two staging buffers as their queued copies
  complete, reducing storage replacement during long animated-art sequences.
  Each buffer keeps its own capacity, so a one-off large upload does not force
  the other buffer to grow on a later upload that already fits.

- **Tails' flight in Sonic 1 and Sonic 2 with Sonic 3&K donating:** a flying
  Tails was drawn as the ball he jumped in, and a Sonic he carried was not drawn
  at all (Sonic 1) or was drawn from the wrong frames (Sonic 2). Tails and
  Knuckles wear the donor's art with the donor's own animation table, but their
  poses were looked up in the host game's table, which has no flight; only
  Sonic's lookups went to the donor. They now go to the donor's table too. The
  carried Sonic was switched to the host game's own art, which has no carried
  frames; where the host has no flight of its own he now keeps the donor's art.
  The carry with Sonic 3&K as the host is unchanged. In Sonic 1 he also had no
  tails in any pose, flying or standing: they are animated by a pass that
  follows the object loop, and Sonic 1's loop never ran it. It does now, which
  changes nothing for Sonic 1 without a donor.

- **Blue Spheres** is available under **Extras** with Sonic & Knuckles and
  Sonic 1 (REV00 or REV01). The catalogue accepts separate cartridges and
  lock-on ROM windows. The game starts at level 1. The S&K ROM supplies its
  title, generated stages, level-code menu, characters and results. Sonic 1
  supplies the lock-on header. Any button opens the menu from NO WAY! in
  OpenGGF. The cartridge needs A, B and C together.

- **Knuckles climbs Green Hill's cliffs in Sonic 1:** with Sonic 3&K donating,
  Knuckles could not grab a Green Hill cliff face unless terrain lay behind it,
  and there he pulled up short of the top and fell back. The faces are edge-wall objects,
  not terrain, and his grab and climb read terrain only. His probes now also see
  those walls, and a wall leaves him alone while he glides, climbs and pulls up.
  This is a rule of the engine's own, recorded in the known discrepancies; the
  original games are unchanged because none of their levels has such a wall.

- **Sonic 1 end-of-act PLC replacement:** NewPLC and ClearPLC cancel the active
  decoder as well as waiting cues, matching the ROM. Positioned GHZ starts near
  the signpost no longer fail when the signpost art replaces unfinished work.

- **Final Death Egg boss floor and wide views:** in the giant robot fight that
  ends Sonic 3 & Knuckles, the robot's lower body covered the girder floor. The
  original draws the floor in front of the robot, as it does Sonic and Tails.
  The floor is now in front at every width. Wide views also lost the planet
  beside the robot: live play greyed out both margins, and wide trace captures
  ended the planet with a black band on the right. The planet and floor now
  reach the screen edges. In wide views the robot also vanished once the
  emerald-beam chase carried the camera past the end of the level layout, and
  black patches appeared at the bottom of the extended planet while the screen
  shook. Both are fixed. This shipped in 0.7.

- **Mushroom Hill swing bars and the HUD after a giant ring:** the horizontal and
  vertical swing bars were always drawn unflipped, so a bar the level places
  mirrored showed its plain end where its cap belongs. They now follow the
  layout's flip bits, as the original's sprite code does. Separately, after
  running past a Super Emerald giant ring the HUD's yellow stayed a pale cream
  for the rest of the zone. The ring flashes three palette colours, two of which
  the HUD draws with; the original puts them back on every frame the ring is off
  screen, and the engine did so only when the ring was entered or paid out. It
  now restores them off screen too, and the flashing script stands still there.

- **Sonic 3 & Knuckles endings fill a wide screen:** on any screen wider than
  4:3 the endings were a 320-pixel picture between two dark bars, and inside it
  the sky, sea and island were drawn one bar's width to the left of the aircraft
  and characters (at the widest setting the island sat behind the left bar while
  its waterfalls hung in open sky). The endings now fill the screen with the
  original picture in the middle: Sonic's and Tails's rescue, Angel Island rising
  or being returned its emerald, the credits flight, and Knuckles' flight from Sky
  Sanctuary with its credits. The sky, sea and cloud layers continue to both
  edges, Angel Island slides in from the real edge of the screen, and the Tornado
  and the clouds enter and leave at the real edges instead of appearing or
  vanishing where the old 320-pixel edge was. Every scene keeps its original
  timing at every width, and at 4:3 the picture is unchanged pixel for pixel.
  Only the closing art on black (the Eggman or Mecha Sonic picture and the large
  Sonic 3 & Knuckles logo) stays 4:3 between the bars: it is 320 pixels of art
  with nothing beside it. What the wider picture adds is described under
  [ending scenes in a wider picture](docs/S3K_KNOWN_DISCREPANCIES.md#ending-scenes-in-a-wider-picture).

- **Larger CPU sidekick teams:** Settings and authored teams can use more than
  16 sidekicks. Both team editors warn above 32, and launch shows an error if
  the selected team exceeds the available character art space. In Sonic 3 &
  Knuckles, and with Sonic 3 & Knuckles donating, that check also counts the
  shield art banks. Sidekicks never hold shields, but each follower with the
  insta-shield (a follower Sonic) needs its own bank, so a team with more than
  113 of them (112 with donation) is refused at launch instead of crashing
  when one first uses it; Tails and Knuckles followers do not count. The error says how many of the team's first sidekicks fit
  and, when the team came from Settings, the game's launch setup, a save slot
  or a Data Select extra team, offers to reduce it to that many and save it.
  Teams set by a mod or a recording are not changed there.

- **Separate music and sound-effect volumes:** Settings → Audio has Music
  volume and Sound effects volume sliders (`audio.musicVolume`,
  `audio.sfxVolume`, 0–100%, applied on save). Each sound-chip channel takes
  the volume of whichever track last wrote to it, so a sound effect that
  borrows a music channel keeps the sound-effect volume. Music at 0% gives
  game audio with only sound effects, for example for recordings; the
  headless gameplay and trace capture tools have `--no-music` for the same. The volumes
  only scale the output: the sound driver, gameplay, rewind and traces are
  unchanged, and at 100% the output is bit-identical to before.

- **Sonic 1's Sonic on Sonic 3&K tumble objects:** Sonic 1 has no tumble frames,
  so a donated Sonic 1 Sonic riding a Flying Battery wire cage or another tumble
  object vanished. He now keeps his own walk and run frames there, and a donor's
  own tumble frame base (Sonic 2 Tails') carries into its translated profile.
- **Lightning-shield rings in Sonic 3&K replays and captures:** rings pulled in
  by the lightning shield moved and counted correctly but were never drawn, so
  they vanished from their places instead of flying to Sonic and sparkling.
  An object-system reset (the trace-replay start, among others) dropped the
  ring slots' link to the object pass. The link now survives resets. This
  regressed in 0.7.

- **Carnival Night lightning hazards:** The Lightning Shield protects the
  player from the miniboss's coil sparks and Sparkle's electric attacks.

- **Sonic 3 & Knuckles Lightning Shield:** ring attraction uses the
  cartridge's unsigned overlap at coordinate boundaries.

- **Keyboard in the Create Room form:** the room-access form claimed the
  keyboard for typing whenever it was open, which hid the arrow keys from its
  own rows, so a keyboard player could not reach CREATE ROOM. It now takes
  typed text only while the room password is being edited. This shipped in
  0.7.

- **S3K support notice says beta:** starting Sonic 3 & Knuckles from the hub
  now shows the beta notice, matching the 0.7 release notes. 0.7 shipped with
  the alpha notice. Players who hid the alpha notice see the beta one once.

- **Donated Sonic 2 Super Sonic has its transformation sound:** with Sonic 2's
  Super Sonic donated into another game, such as Sonic 1, the transformation was
  silent: the Super music started on the same frame and cut the sound off. The
  song now starts first and the sound plays over it, as it does in Sonic 2.

- **S2 Crawl:** paused proximity includes its zero countdown pass, Super Sonic
  selects ordinary enemy contact, and accepted enemy attacks retire through the
  shared touch owner. Shield rebound requires the Roll animation, so a gliding
  Knuckles takes the shield hit. Crawl initializes before moving or testing
  proximity, correcting the timing of its next hit in the Knuckles route.
  The Sonic+Tails chain advances from CNZ2 to HTZ2, with later route errors
  and special-stage return timing differences still open.

- **Knuckles in Sonic 2 angled landings:** Knuckles now applies the cartridge's
  vertical position correction when his collision radius returns to standing size.

- **Knuckles in Sonic 2 Oil Ocean:** vertical fans end Knuckles' glide and
  start the fan tumble. While falling from a released glide, Knuckles now
  keeps his ground speed when he hits a wall. Collapsing platforms keep
  their riders supported on the pass that creates fragments.

- **S2 Oil Ocean oil surface:** landing from a roll still publishes Walk.
  Landing already unrolled preserves Slide and other animations that the
  native floor-reset tail does not replace.

- **S2 Oil Ocean Octus:** Octus carries its fractional position through
  the floor snap and uses the native hover timer and activation range.
  It rises and collides at the original positions in both games.

- **Oil Ocean Aquis slots:** S2 and Knuckles in Sonic 2 use the original
  unsigned Y-word check for Aquis shots. An Aquis wing keeps its object slot
  until it observes its parent's retirement in its own update, including when
  rewinding to the frame between those updates.

- In **S2 Oil Ocean**, launcher balls can catch a player moved into range
  earlier in the same object pass. Rewinding between a broken launcher
  block and the next ball no longer doubles the player's speed. The same
  fixes apply in Knuckles in Sonic 2.

- **S2 Oil Ocean boss:** the vehicle carries its vertical fraction between
  phases, and each laser hitbox uses the position from its last completed
  object pass. Lasers start moving on the pass after they are fired, and the
  shooter's sway carries on from the previous phase. The same corrections
  apply in Knuckles in Sonic 2.

- **Knuckles in Sonic 2 Metropolis spring walls:** the bounce ends Knuckles'
  glide and gives him back his normal airborne steering on the next pass.

- **S2 Metropolis twin stompers:** the first extension starts on the first
  object pass. Later extensions start as soon as the lower wait expires.
  Riders follow the new surface height on the same pass that it retracts.

- **Knuckles in Sonic 2 Casino Night reels:** with the lock-on dump, the slot
  machine reads its fallback reel target from the original lock-on table.

- **Knuckles in Sonic 2 Casino Night flippers:** mirrored flippers use the
  lock-on program's slope data at the right edge, where Knuckles could
  previously enter the push animation without touching the flipper.

- **Casino Night** keeps the launcher's head in front of the coil as it
  compresses and springs back. The coil switches to its shorter picture
  halfway down. Launch speed and timing are unchanged.

- **S2 Casino Night boss:** an overlapping electrical check no longer hides
  the vehicle body from an invulnerable player's attack.
  The first hit now uses the shipped countdown and stays silent while
  later hits use the normal boss-hit sound.

- **S2 end-of-act capsules:** animals choose their variants on their own
  object pass. Casino Night results begin after the last animal clears
  at the expected time in Knuckles in Sonic 2.

- **S2 Casino Night bumpers:** a successful static bumper bounce clears the
  jump latches while keeping the player curled. Knuckles can no longer begin
  a glide from the jump that ended at the bumper.

- **Knuckles' lives name in Knuckles in Sonic 2:** without the optional lock-on
  dump, the "K.T.E" name beside his HUD head was green. The stand-in Sonic &
  Knuckles icon was drawn for a different palette line, and its name went
  through the same colour conversion as Knuckles' sprites. The name now takes
  the original game's yellow-orange, white and black, matching the lock-on
  dump's art pixel for pixel. Sonic 2 with the Sonic 3&K donor and Knuckles as
  the lead had the same green name and is fixed too.

- **S2 diagonal launcher springs:** capture both riders before deciding to
  release or decompress. A fresh Tails capture now uses the native launch force
  and can hold Sonic on the spring. The complete-chain CNZ2 segment is green;
  later campaign and art-gap failures remain open.

- **S2 Competition (two-player mode):** Choose 2 PLAYER on the Sonic 2 title. Sonic 2's own two-player mode runs natively, with Sonic on
  controller 1 and Tails on controller 2. Its menu selects Emerald Hill, Mystic
  Cave, Casino Night or the special stage. Each zone plays two acts with
  separate rings, lives, score, time and results, then zone and game results
  with their own music; a tied zone goes to a special-stage tiebreaker.
  Mystic Cave now keeps Sonic's camera in place through the title card
  and starts without crashing.
  EHZ spiral jumps now retain airborne state and upward velocity when releasing
  the invisible path controller, including simultaneous two-human routes.
  A frozen Stageplay EHZ route now races both humans concurrently in each act,
  with opposite act winners, readable results holds and a tied special-stage
  inlet. Eight short frozen Stageplay routes exercise every question-mark monitor
  outcome, with award assertions and six-second neutral holds for native comparison.
  The two-act route is ENGINE-qualified only: cold native replay encounters level lag
  before the first finish and does not reach act 2.
  The screen renders at 320x448 progressive resolution with half-height pixels,
  preserving every row of the native 8x16 cells without interlace combing.
  It splits at progressive line 216 through the shared Competition renderer; each
  half draws its player's planes, sprites and HUD from the ROM's two-player art.
  Title and menu transitions fade, and both halves show the complete title card
  before player control and the level clock start. Stageplay's visible flip checks
  use the same complete native cells as the progressive display. Signposts publish
  their native two-player pole and animated face art; act timers spend the interrupt before a
  finish crossing. Teleport monitors swap the players' positions,
  speeds, cameras and backgrounds. Badnik, bumper, bonus-block and cage
  scores go to the player who earned them, and the Casino Night slot machines
  and cages serve both players. Casino Night round bumpers, bonus blocks, slot
  cages and prizes now enter both sprite pages; plungers retain their moving head
  and fixed base with the ROM two-player art, palette and priority. Enemies whose ROM routine ends in
  `MarkObjGone_P1` retire once both cameras are more than `$300` away and
  reload when revisited; the finish-grace countdown runs before players move;
  GAME OVER and TIME OVER cards appear in both views. The competitive special stage runs both players
  on one halfpipe with its checkpoints and results. Its entry fades the previous
  results to white, holds the shared load delay, and runs startup waits; live
  pacing uses the same lag approximation as the one-player special stage. Held rewind is off in
  Competition; the progressive presentation, seam and lag-frame limits are in
  [known discrepancies](docs/status/known-discrepancies.md#s2-competition-split-screen-native-lag-and-rewind-scope).

- **S2 and KiS2 badnik chains are shared:** one chain counter serves both
  players, as in the ROM, so CPU Tails' kills and landings now continue or reset
  Sonic's chain. Every ROM landing that clears it does so, including Knuckles'
  landings in Knuckles in Sonic 2. Smashable ground and breakable blocks score
  through player 1, and only once their points popup has an object slot.

- **S2 breakable fragments use native slots:** smashable ground, breakable
  blocks and Oil Ocean launchers put their first piece in the parent's slot and
  later pieces after it, stopping at the first full slot. Fragments no longer
  depend on whether their art is ready to draw.

- **S2 points popups draw in front:** the score popup sets the high-priority
  art bit, as `Obj29_Init` does, so it is no longer hidden behind
  high-priority terrain.

- **S2 and KiS2 touch checks reach off-screen objects:** the ROM's touch scan
  has no on-screen test, so objects outside the main camera can now hurt,
  give rings or be destroyed. Sonic 1 keeps its on-screen test. The rule is a
  new `ObjectInteractionRules` component in Mod API 0.8.0.

- **S2 Casino Night conveyor belts carry the sidekick:** `Obj72` moves both
  players, as the ROM does, so a CPU sidekick rides the belts too, in Sonic 2
  and Knuckles in Sonic 2.

- **S2 Casino Night horizontal flippers accept the full landing width:**
  horizontal `Obj86` uses the ROM's `$18` landing half-width instead of 8, so
  players land on the flipper's whole top. Vertical flippers are unchanged.

- **Freed animals keep their points popup across rewind:** a destructive
  rewind restore now keeps how an animal spawns its points child, so the popup
  appears and later objects keep their identities after restore and replay.

- **S2 title cards follow Obj34:** the card's parts enter, wait and leave in the
  ROM's slot order and timing. Native Emerald Hill 1 recordings match its part
  positions on every frame and its pixels at seven sampled frames.

- **S2 signpost sparkles and thrown coconuts keep their native identities:**
  signpost sparkles stay ring-sparkle objects and Coconuts' coconuts stay their
  own child object, so rewind recreates both with their animation.


- **Time Attack Competition mode and the Sonic 3&K Competition arenas:** a
  multiplayer room can now race in Competition mode as well as Time Attack.
  Everyone starts at the same scheduled moment, there are no restarts, and the
  first past the post wins. Placement counts each player's own frames from GO,
  so network lag never changes the order. The host picks the monitor rules
  and a cutoff after the first finisher. Sonic 2 acts use the original
  two-player monitors by default: each box gives one of eight items, picked as
  the original picks them, so teleport is never guaranteed. Normal or no
  monitors are the alternatives. Sonic 2 and Sonic 3&K acts can be raced in
  either mode.
  - Sonic 3&K's five Competition arenas (Azure Lake, Balloon Park, Chrome
    Gadget, Desert Palace and Endless Mine) are new Competition-only tracks.
    Each player races them alone in one full-screen view, under the shipped
    Match Race rules: five laps, losing a lap for a backwards crossing or a
    death, false starts and the 9'59"99 limit.
  - The arena view shows exactly what the original top half shows, magnified
    twice, with full-size Sonic, Tails and Knuckles (and ghosts) posed and angled
    from the original animations. They still pass behind foreground scenery, and
    TIME, laps and the countdown keep their screen size. The item icon sits under
    TIME and is hidden when monitors are off. A wider display shows more of the
    arena to each side at the same scale, with the scenery where the racers
    stand on it. Both the hosted and split-screen arena views use less memory
    per frame for camera updates and horizontal scroll.
  - A player who jumps or falls off a platform, spring or blade stops counting
    as standing on it, as in the original. Before, the flag stayed set, sometimes for
    the rest of the race, so slopes stopped turning the player and the pose kept
    the angle it had when it left. This also applies to the two-player mode
    started from the Sonic 3&K title.
  - Azure Lake and Chrome Gadget now have full five-lap native Sonic regressions;
    wall pushing and spring release retain the original object-owned state.
    Idle miniature racers now balance at terrain and object edges with the
    original facing, pose thresholds and character-specific margins.
  - Sand bars now reject exact zero-distance top contacts, matching the
    original contact routine instead of landing a frame early. Turning on the
    ground also restarts Sonic's walk/run animation as in the original.
    Same-facing acceleration preserves pushing, and unrolled object landings
    preserve the skid pose; a native Balloon Park Sonic race covers five laps
    through balloons, bumpers and elephants.
    Endless Mine preserves the spring's contact-release pass and rock-pushing
    animation, with a full five-lap native Sonic regression.
  - A racer who rises above an arena's top edge, which the original allows,
    is no longer removed by the room's speed check as if they had jumped
    65,535 pixels.
  - Lap times, the total and the best lap are shown and ranked.
  - A teleport monitor swaps you with the nearest racer through the host.
  - Rooms without a verifier show the finish order labelled UNVERIFIED.
  - Solo arena runs now swap shoe state with the empty second slot, as the
    ROM does, instead of ignoring the swap item.
  - While the mass start holds an arena, a start card shows the track, its
    laps, the field, the racers and the live time to GO, then fades to black
    as the arena is released and its own fade brings in the 3-2-1-GO. The
    held arena is never drawn before it has run a frame: as in the original
    game, it is black until then, instead of a frozen frame with garbage
    tiles in its background.
  - After your finish, your final frame stays on screen while the other
    racers keep moving and the standings and cutoff keep counting. When the
    host ends the round, you return to the lobby: an arena has no results
    tally to end the run, so a finisher used to stay on the finish screen.
  - Engine support for solo arena runs and shorter or longer arena races: a
    hosted arena can run the original solo Time Attack rules (no items) as well
    as solo Match Race, over 1 to 9 laps instead of always five. The lap total
    is the original's own lap-total value, so the lap counter, finish, time
    limit and Chrome Gadget's background follow it as the original code does.
    Above five laps every lap is still timed, where the original's five-entry
    lap table would stop the clock. Hosted runs never save cartridge records
    or open the original menus, and the title-screen Competition mode keeps
    five laps.

## Modding and tools

- **Mod API 0.8.0** is the first published contract. Rebuild code mods made
  with the 0.7.0 candidate using the engine and SDK in `OpenGGF-creator-kit.zip`.
  Set `engineApiRange` to `">=0.8.0 <0.9.0"` and test the new JAR.
  The [creator handbook](docs/modding/getting-started.md#updating-an-older-project)
  covers the import changes. The development entries below describe the API
  as it was when each change landed.

- Give mods that ask for a wide view the full camera width, even with
  Native drawing selected. This keeps Sonic Survivors' menus centred and
  gives Infinite Sonic and Putt-Putt Paradise the playfield they request.
  Returning to the main menu restores your drawing preference.
- Start a [music pack](docs/modding/quickstarts/music-pack.md) for Angel Island
  with `ggfmod init island-song --id island-song --kind music --game s3k`.
  Use `ggfmod music-tracks` to pick another song by name. A bad track number
  now points to the field in the mod manifest.
- [Preview music and sprite edits](docs/modding/quickstarts/preview.md)
  with `ggfmod preview`. Save to reload. If an edit fails, the last working
  preview stays available. Use `ggfmod run --zone` with `--act` to start
  a local data pack in a chosen act.
- [Redraw one playable pose](docs/modding/quickstarts/playable-skin.md)
  without writing Java. Make a blank template from your cartridge ROM,
  add `--id` to generate the manifest and package just the new art.
- Reskin the Sonic 3 & Knuckles shields. A pack could already list a sheet for
  the fire, lightning or bubble shield or the insta-shield, but the game kept
  drawing its own. The new art now shows for every player who holds the shield,
  and lightning sparks, the Launch Base opening splash and star post bonus
  invitations take replacements too. Replaced art of any kind also stays intact
  when a boss or transformation loads its own during an act. The
  [guide](docs/modding/content-mods.md#sonic-3--knuckles-shields) lists each
  shield's frames.
- In **Mods → Discover**, look for **SOURCE** on bundled examples.
  The [lesson](docs/modding/guides/discover-examples.md) gives you the
  credits, matching kit, a file to change and the command to build it.

- **Locate ROM** opens Android's file picker on mobile. Only the game
  you asked for changes when you select more than one file.
- The [Android example build](android/README.md#build-with-example-mods) includes
  24 built-in mods. The signed
  [`releaseMods`](android/README.md#signed-release-with-the-built-in-mods)
  build carries the same mods under the release ID and key. Every mod starts
  switched off. Switch them on in **Mods** and choose **Apply**.
  **Will It Run?** needs a Doom WAD and stays on desktop. Stageplay scenes
  need a second program that Android cannot run, so **Stageplay Demo** is
  left out and **Three Islands** shows its written scenes instead. **Time Attack**
  offers solo races on Android and saves their best times and ghosts in the
  app's own storage. Its Settings page there leaves out the name and the
  online rows. LAN and online rooms stay on desktop.
  **Putt-Putt Paradise** offers Practice and Local Two Players on Android.
  Host and Join stay on desktop.
  **Sitar Hero**'s menus work by touch; playing a song needs a controller or
  keyboard. Touch presses no longer switch it off, and Android controllers
  now appear as pads 0 to 15, so a mod's default pad bindings reach them.
  Mod scenes have touch controls for A, B, C and Start. On narrower screens
  the pad and buttons stay above the key hints at the bottom of the scene,
  even when you swap sides. Android plays the bundled Vorbis voice clips.
  A spinner appears when a clip takes a while to load. Android caches up to
  128 MiB of decoded audio so clips load faster next time.
- Build a [signed mod catalogue](docs/modding/formats/catalogue.md) with
  `ggfmod`. The creator kit includes submission checks and a review workflow
  for music packs, object reskins and editor campaigns.
- Play Ogg music that was cut from a longer recording and kept its old timestamps.
  Mods refused these complete files as "OGG stream truncated during decode"; a few cuts
  still are, and need encoding again. Loop points count from the first frame in the file.
- Improve mod rendering, runtime dispatch and Android launch performance:
  - Batch adjacent mod overlay rectangles into a single draw call, pre-decode
    compact font glyphs and batch pixel-aligned scene images in a shared RGBA8
    atlas. Fractional scales and positions retain standalone texture sampling.
    Scenes without packed images need only one texel for solid fills. Reuse
    streaming upload memory within a scene and release it when the scene closes.
  - Cache mod callback reflection without retaining unloaded classloaders,
    avoid redundant Android caller stack walks, reuse per-tick mutator snapshots,
    verify bundled mod JARs in a single SHA-256 pass, and reuse asynchronous
    `MediaCodec` Vorbis decoders on Android.
- The all-mods Java download includes [Post Two Ambush](examples/hardened-s3k/README.md).
  Enable it in the Mod Manager. The standard download still includes three mods.
- [Mods → Discover](docs/modding/installing-mods.md#mods-bundled-with-openggf)
  lets you browse bundled mods offline by category, read their descriptions
  and locate a missing base ROM. **Show in Mods** selects the installed mod
  without changing your settings. On desktop, choose **Online mods** to
  [browse signed data packs](docs/modding/installing-mods.md#discover-a-data-pack)
  from WebZone. Android builds with a catalogue use the same menu.
  You can request screenshots, update a pack, roll back one version or
  remove it. Installs start switched off and can't contain code.
- Three Openings uses the desktop host for controller input and its window
  icon. Each game receives only the shared pad, including when touch controls
  are enabled. The selected game's audio uses the shared speaker queue.
  Scripted runs capture the last displayed frame and close cleanly even
  when that frame arrives late.

- **The level editor keeps your terrain edits when you save again.** After reopening
  a stage, pressing `Ctrl+S` could erase changes you had saved earlier. The editor
  now keeps those changes until you restore the original blocks, chunks or map cells.

- **The creator handbook starts with a game you can play without a ROM.**
  Move the player's starting point, then try a music swap, a signpost redraw or
  your first enemy. The kit and generated project READMEs use the same build and
  play commands. The lessons include checkpoints, fixes for common problems and
  two longer courses on making a scene and an original character.

- **Scene sound effects play over scene music.** A scene's own declared clips, played with
  `playSfx(String)`, were silent while its `SceneMusicPlayer` was live, because the player's
  PCM replaces the sound driver. They are now mixed over the song at the SFX volume, up to
  eight at once, without changing the song or its clock. They freeze with pause, continue on
  resume, and end cleanly when the song stops or finishes, on retry, or when the scene closes.
  Each clip is decoded once. With no player live, `playSfx` behaves as before.

- **Stageplay props and holds.** A scene can now use pictures of your own, and anyone can carry
  them. A prop is a PNG (at most 15 colours, cut into equal frames if it animates). It is drawn
  the way the game draws sprites: native tiles, a display list, tile priority, and the level's
  foreground passing in front. A hold makes a player or object carry a prop or an object role
  from a given frame: the item follows the holder's position and facing, including a Live
  player's own physics, and sits one display list in front of or behind them. A later hold hands
  the item to someone else, and an empty holder drops it where it is. An item hides with a
  holder that is hidden, not there yet, or removed by the world. The Master Emerald in Three
  Islands' Death Egg escape is hand-keyed every two frames to follow Knuckles; one hold lands it
  within a pixel of each of its 300-odd keys.
  - Screenplays, scenes, the terminal tools, both editors' save, undo and preview, film export,
    mod playback and the campaign export all carry props and their pictures.
  - The in-engine editor's **Props and holds** command adds a picture prop, holds or hands it
    over at the playhead, drops it, and lists and removes holds, with keyboard, mouse and pad
    like the other editor forms. Each change is one undo step. The menus are translated into
    all 19 languages. Blank size and origin fields show the defaults, and the focus border
    leaves the next row clear across the editor.
  - Scenes without props save byte for byte as before. A scene with props won't open in an
    older engine.
  - A prop or hold mistake in a screenplay names the shot, its frame and the item. `compile` and
    `validate` check each prop picture beside the scene.
  - The public `StageplayDocument` and the Mod API are unchanged. A mod plays props when it
    registers the scene by its asset path, and a missing or unusable picture fails registration
    naming the prop. Playing only a document read from a props scene logs a warning.
  - See the [reference](docs/guide/creating/stageplay-reference.md#props-and-holds) and the
    sitar demo in `examples/stageplay-demo/props/`.

- **Stageplay actors settle facing the way they travelled.** In the air, any held direction
  turns a player, as in the games, so a Live arrival or stop that braked mid-jump or mid-glide
  landed the actor facing backwards. Ground braking keeps that facing, so the actor stood turned
  away until a later action moved it, sometimes for hundreds of frames (Wait for Me, One More
  Take, Knuckles Confront, Beach Reunion). The brake is unchanged, so every trajectory and landing
  stays the same, but once the actor stands still it turns back to face the way it travelled,
  unless a later action has chosen a direction. A `FACE_LEFT` or `FACE_RIGHT` given while the actor
  still slides the other way keeps pressing until the slide is spent, then turns; before, it
  braked once and left the actor facing the old way (Tails Joins, Day Off). The braking turn in
  mid-air is still drawn.

- **Stageplay films line up at every width.** A camera key is the top-left of the picture, but a
  player's NATIVE widescreen preference made a 400-pixel film simulate through a 320-pixel camera:
  actors and objects were drawn 40 pixels right of the floor and walls, and speech-bubble pointers
  and Posed actors matched neither. Stageplay worlds and exports now always use the EDGE draw mode,
  so terrain, actors and pointers agree with the simulation at 320 and 400 pixels whatever the
  player's settings. Pointers aim at the bounded camera the picture uses. Scene text (dialogue,
  captions, `SceneCanvas.text`) draws g, j, p, q and y with descenders below the baseline instead
  of squashed onto it, and a dialogue's last line keeps them inside its panel. The line metric is
  still ten rows, and engine menus are unchanged.

- **Stageplay actors stand still and gesture on cue.** A Live cast member with `"idle": false`
  holds its standing frame instead of drifting into the game's wait and boredom animation
  mid-line. A `GESTURE` action (`"gesture": "point", "holdFrames": 90`) shows a named pose or
  animation for its hold, then hands the player back to Live control. Gestures are entries of
  each character's own ROM animation scripts: Sonic 3 & Knuckles Sonic (`point`, `thumbs-up`,
  `look-back`, `foot-tap`, `face-camera`, `victory`), Tails and Knuckles, plus Sonic 2 Sonic and
  Tails and Sonic 1 Sonic. `catalog --character` lists each character's gestures. Existing
  scenes keep their exact bytes.

- **Stageplay dialogue can use the games' own lettering.** A dialogue skin's optional `font`
  chooses `s2-menu` or `s3k-menu`, the level-select capitals decoded from that game's ROM, so a
  mod's cutscenes can match its menus. Lowercase draws as capitals in 8-pixel cells on a 10-pixel
  row pitch, and punctuation the face lacks (`,` `!` `?` and the rest) draws from the scene font in
  its own cell. Editing a decoration keeps the skin's font and its place in the list.
  Skins without a font keep the scene font, and their files are byte-for-byte unchanged.

- **Mods can be translated.** A mod ships an ARB catalog in the same format as OpenGGF's menus
  (`src/main/resources/i18n/source/*.arb` in English, `i18n/locales/<tag>.arb` per language) and
  reads it through `ModContext.messages()` or `SceneContext.messages()`: ICU messages with named
  arguments, in the player's language as Settings change it, falling back through `@@parents` to
  the mod's English. The reserved `mod.name`, `mod.description` and `mod.title_entry` IDs
  translate the Mod Manager, game-card chips and master-title entry, and `mutator.<id>...` IDs
  translate mutator titles, help, option labels and choices. Validation checks the catalog with
  the runtime parser and reports problems as Mod Manager warnings; a broken catalog or language
  falls back to English. `catalogs.py --root <mod i18n>` runs the host's init, check, stamp and
  status tools on a mod; run without `--root`, `check` and `warn-gaps` also cover every example
  mod and every mod the build bundles. New starter projects include an English catalog, `build_example.py`
  checks a mod's catalog before packaging, and bundled mods such as Time Attack ship their
  `i18n/` catalog, with any catalog problem failing the build. Native builds also keep the Java
  enum definitions needed to validate Time Attack's text layout code at startup.
  Separately installed mods can use Java regular expressions and gzip streams
  in native builds. Opening Sitar Hero on Sonic 2 could previously close the
  game as soon as it drew the control hints.
  A translation that matches the English spelling now counts as that language's own, so it
  shows that language's digits and is not replaced by a parent language's wording.
  Hello Scene, Time Attack, Boss Rush,
  Sonic3K Chaos Mode, Mutator Lab, Slay the Robotnik, Typing of the Hedgehog (UI, menus, keyboard
  confirm screen, Tails' School lessons and speech bubbles, HUD and results; typed English words
  and phrases stay English), Starfall Frontier, Robotnik Tower Defence, Sonic Survivors, Flappy
  Tails, Act Practice, Infinite Sonic, Hardened S3K, MICA and TALON, Second Strike, Emerald Remix,
  Stageplay Demo, Three Islands, Eggman's Sky, Starpost Valley, Putt Putt Paradise, Sitar Hero,
  Super Sonic Bros. and Tractor Factor are converted, with machine drafts for all 19 languages. Slay the Robotnik's
  English card text keeps its pixel font, and card names break between words, with a hyphen only
  for a single word too wide for the card (using per-locale syllable/morpheme hyphenation tables
  across all Latin-script translations).

- **Mod scenes can play Stageplay cutscenes.** A mod loads a compiled `.stageplay` with
  `StageplayCutscene.load(context, path)` during registration and plays it full-screen from its
  scene with `SceneContext.playStageplay(cutscene, skippable)`. The same scene instance gets
  `ModScene.stageplayEnded` once with `COMPLETED`, `SKIPPED` (player 1 Start) or `FAILED`, with
  input reset and the driver music restored; a cutscene needing a ROM the player has not
  supplied fails at once so the story can continue. Native builds run cutscenes and editor
  previews in a separate OpenGGF process, so players don't need Java installed.
  Title-first gameplay captures add the playing cutscene and its dialogue
  line, reveal and line-end state to `state.csv`.

- **Mod scenes can read the keyboard layout.** `SceneContext.keyCharacter(key)` gives the
  character a `SceneKeys` key types without Shift in the player's operating-system layout
  (`'q'` for the A-position key on AZERTY, `'ф'` on Russian), and
  `keyboardLayoutAvailable()` says whether the host can read it at all. Desktop builds read
  GLFW's layout-aware key names and notice a layout switch within half a second; headless
  runs and hosts without key names report no layout, so mods offer a manual choice.

- **Typing of the Hedgehog follows your keyboard layout.** Tails' keyboard, the one on Sonic's
  back and the next-key and Shift highlights draw your own layout, read from the operating
  system (AUTO) or picked in OPTIONS > KEYBOARD: US or UK QWERTY, French AZERTY, German QWERTZ,
  Spanish, Italian, Portuguese, Brazilian ABNT2, Japanese JIS, Dvorak or Colemak. Where the
  layout cannot be read, AUTO guesses from OpenGGF's language and asks once to confirm. The
  Typing School's row lessons use your board's rows (AZERTY's home row is `qsdfghjklm`), and
  letters typed in another script show a "switch to a Latin layout" notice instead of counting
  as misses.

- **Mod canvas text in every script.** `text` on a mod scene canvas or level overlay now draws
  translated strings instead of gaps: text outside the outlined menu font (accented Latin,
  Cyrillic, Japanese, Chinese, Korean, Arabic, Urdu, Hindi, Bengali, Thai) is shaped in the
  player's interface language with the host menus' fonts, joining and right-to-left order, and
  drawn with the same dark outline; text the menu font covers looks exactly as before. Every
  `PixelCanvas` gains `text` and `textWidth`, and `SceneCanvas` gains `textHeight`, the line
  pitch for taller scripts. A mod's own bitmap font can fall back to the canvas for characters
  it lacks (see the creator-helpers guide). Each string is shaped and rasterized once.

- **Mod Manager's Trust and enable page** now answers the arrow keys. Left and right move the
  highlight between Trust and enable (or Confirm changes) and Cancel, and Enter runs the
  highlighted button, so Cancel can be chosen from the keyboard or a controller. The Details key
  pages a long list of affected mods, and pointing at a button highlights it.

- **Tractor Factor** adds a farm vehicle to the stock acts. Collect rings to
  let Tails assemble one of 64 tractors before Knuckles conducts a safety
  inspection. Take the loops and go into orbit with Super Sonic.
  Hold **X** or **RT/R2** for nitro. Plough through badniks and breakable
  walls. Only a firing jet lets the tractor scrap a row of spikes.
  Rings top up the tank. Knuckles would like a word.
  The tractor gets its own portrait on the finish sign. Sonic was only driving.
  The zone list combines installed games automatically, up to
  87 stops or 136 with every Sonic CD period. The [example](examples/tractor-factor/README.md)
  ships in the all-mods edition with its parts, prompts and safety violations in
  [all 19 languages](examples/tractor-factor/README.md#translating-the-shed).

- **Will It Run?** answers the usual question: yes, OpenGGF runs Doom. The
  [example](examples/will-it-run/README.md) is a new Java version of the 1993 engine,
  drawn into one scene image, with its menus, automap, saves, sound and music. It
  plays the WAD you supply. No WAD is included. The Creator Kit and the standalone
  mod JAR carry the licence texts, notices and credits.
  The built-in demos of the shareware game and Freedoom match the original on
  every tic.
  With a Sonic ROM the monsters become badniks that free animals, each map takes a
  zone's scenery and music, and Sonic runs in front of the camera, dirtier the less
  health he has. That look is built in memory from your ROMs, and the options menu
  switches it off.
  Doom's songs are arranged for the Mega Drive's FM and PSG chips as they start and
  play on the engine's own sound driver. Its effects are stereo voices of the same
  audio engine, and the Sonic look's shotgun is noise squeezed through 4-bit DPCM.
  It works from a controller and ships in the all-mods edition. The code is under
  GPL-2.0-or-later, unlike the other examples.
- **Mod scenes can bring their own songs and move their sounds.** `SceneAudio` plays
  an SMPS package made while the scene runs, sets the scene's music volume, plays a
  sound effect from any supplied stock ROM without a running game, and plays mono
  samples of up to ten seconds whose volume and stereo position can change.

- Master-title mods can use supplied Sonic CD art and acts alongside
  cartridges. An isolated CD act stays in the chosen period and hands
  the clear back to the mod after the tally. The campaign save stays untouched.
  A run's fingerprint uses only its own cartridge. Disc runs leave the
  cartridge checksum at zero.
  Fast restarts return to the chosen act even after Angel Island changes
  terrain midway through Act 1.
  Act hosts can read player motion and replace the body sprite in the
  normal priority pass, including IceCap's snowboard descent. They can also
  replace the winning face on native signposts, request a rolling
  boost for one step and react to broken spikes. Scenes can mix
  short generated sound effects.

- **Settings → Mods** appears when an enabled mod supplies a settings page.
  Mod authors can group switches, sliders, choices and bindings in
  [a settings file](docs/modding/guides/mod-scenes.md#add-a-page-to-settings).
  For simpler options, try [Hello Scene's YAML controls](docs/modding/settings.md).
  Change the ring count, colours and jump height from the hub. A mod that
  declares both formats gets a warning and keeps its existing saves.
  Sitar Hero shares both players' settings with the hub. You can remap every
  fret, pad and action with a controller alone. Press a key or use a pad to
  change that binding while keeping the other. Tap B to assign it or hold
  it to cancel. You can also save tap calibration with a controller in
  Sitar Hero.
- **Sitar Hero** now speaks Sonic 2's screen language when Sonic 2 is the running game. Menus
  use the level-select font, the wordmark, song cards and callouts use title-card letters on
  the card's blue band, and a song shows the stock HUD's SCORE and TIME (the song's clock)
  with its counter digits, all through `NativeLettering.load(SceneRomArt, Face)`. Struck notes
  burst with a collected ring's sparkle, and Star Power circles the performer with the
  invincibility stars. Songs from Sonic 1 and Sonic 2 acts that have no zone pictures, such as
  Emerald Hill, now play in their own act, built from its level kit with the zone's scrolling
  background, instead of on Chemical Plant. The song list opens on the running game's songs.
  A missed note greys its lane's target and calls MISS just above the targets, HUD labels
  carry a black rim so they read over bright skies, the results grade sits on a title-card
  badge so S never reads as 5, the synth is a proper octave of white and black keys, seen from
  the audience's side of the keyboard, and the drum kit's kick pedal rests on the stage floor.
  Robotnik in his Sonic 3 & Knuckles Eggmobile sits inside the glass dome as he does in the
  game, with the rim across his chest; his native gloves rest on and play each instrument at
  the rim, the synth is braced to the ship, and his moustache no longer swings as if it were
  his arms. After a versus duel the results picture the
  winner, so PLAYER 2 WINS shows Player 2's performer, and both players' scores and stars are
  listed. With Sonic 1 or Sonic 3 & Knuckles running, the mod keeps its own font.
  Star Power now fills the arena: while it runs, your own part gains a big-venue echo, with
  repeats a dotted eighth apart that alternate sides and fade, while the band stays dry. The echo
  swells in when Star Power starts and rings out when it ends; a miss stops feeding it but lets
  the repeats already ringing fade. Either local player's Star Power echoes the part they share;
  online, each player hears their own. On the highway, struck targets throw cyan rings that
  return with the echo, dim and still with reduced flashes. Mods get the same effect from
  `SceneMusicPlayer.setPartEcho(delaySamples, feedback, send)`.
  A live crowd now rates how you are playing. About every eight bars it gives one to five
  stars for the stretch just played, on the same bands as the results screen (50, 70, 85 and
  95 percent of note heads), and cheers: a victory crowd at one star, a grandstand at two, an
  arcade crowd at three, and at four and five a cheering crowd sampled the way Sonic 1 plays
  its kick and Sonic 2 its clap, each a little louder and all well under the song. Below a quarter of
  the heads it stays silent and shows no stars. Switching on Star Power cheers too. The stars
  pop in at the top right, hold, then shrink to a small row. Co-op players count together, a
  local duel takes the better player and online each machine rates its own player. The
  **Crowd** setting turns the cheers off; the stars stay. Final stars, grades, scores and saved
  records are unchanged.

- **`NativeLettering` for mod scenes and Sonic 3 & Knuckles.** Mod scenes can now load the
  host game's own menu, title-card and HUD lettering with `NativeLettering.load(SceneRomArt, Face)`
  and draw it on their canvas in ROM palette colours. Sonic 3 & Knuckles supplies all four faces:
  the level-select font, the act title cards' letters (J, Q, W and X appear on no card), and the
  HUD's counter digits and SCORE/TIME/RINGS letters.

- **Slay the Robotnik** now looks like a Sonic 3 & Knuckles mode. The HUD uses S3K's yellow
  RINGS label and counter digits beside the hero's life icon, with the same ROM emerald for
  Energy and card costs. Turn banners, VICTORY and screen headings use title-card letters that
  slide in from the right; menus, buttons and event, Tornado and Starpost choices use the
  level-select font in white and yellow rows. Keyword tips are placed where they cover the least
  (never their own card, a card title, a heading or the HUD), END TURN stays clear of a full hand,
  the enlarged card fits its name, art, type and text without gaps, map room details sit in the
  legend strip, and the hero stands on the map at full size. The scene's debug jump can set up a
  fight's deck and relics and place a room in an act (`...+deck+knuckles:echidna_pride*@2:15:0`).
  Monkey Dudes cling to Angel Island Act 1's own palm trunk, each on its own: they climb down it
  as a fight starts and attack by whipping up an arm and throwing a coconut, never sliding or
  lunging off the tree. Moving along the hand plays the title menu's short cursor blip instead of
  the slot machine's reel clatter. Enemies whose flames blink or whose parts orbit (the Big
  Shaker, the Egg Robo Squad) hold still instead of shaking every other frame.
  The top bar is now a navy level-select pane: HP in the HUD digits over a red meter along its
  edge, a spinning ROM ring beside the ring count, recessed item-monitor sockets, FLOOR in
  yellow beside its digits, framed deck and map buttons and a relic tray beneath. Energy is a
  gold ring set with one of the AIZ intro's seven Chaos Emeralds per point, dark once spent
  (the ring's sparkle bursts as one goes), around the count in HUD digits; the draw, discard
  and exhaust piles are small card stacks (backs, face-up cards, charred cards under an AIZ
  bridge flame) with HUD-digit counts. The top bar's face, digits, ring, monitor sockets, FLOOR
  label and buttons share one centre line, with FLOOR and the "/max" HP on the digits' baseline;
  the ring count is right-aligned in a three-digit column, so a small count sits clear of the
  ring; and combat popups such as a relic's name stay whole inside the screen instead of running off
  its left edge, and a tall boss's move name and intent stay below the top bar instead of behind it, with popups that reach it stacking in order without covering each other or the intent. Gameplay is unchanged.

- **Three Islands** now stages its story on the games' own acts. Outdoor battles move to a
  flat, open stretch of the zone's real act with its native parallax background, and boss
  conversations play there before the first turn. Arrivals show the act from the side after
  its title card (the ROM's own card for S3K zones, a composed one for Sonic 1 and 2). Dual and
  Triple Techs charge in together with a screen shake and flash, bosses break apart in an
  explosion chain, and victory counts down an S3K-style results tally with the tally and
  register sounds. **High Tide**, an original victory fanfare, opens with FM brass and
  loops under the tally until you continue.
  Six turning points now play as Stageplay cutscenes on the games' own acts: Tails arriving on
  Emerald Hill, Knuckles confronting the party and later joining on Angel Island, Eggman's warning,
  the escape from the Death Egg and the reunion on the beach. Start skips one, nothing is saved
  until it ends, and without the ROM a cutscene needs its written dialogue plays instead.
  The cutscenes' subtitles are English, so players of every other language get the translated
  written dialogue instead. The pause menu and party cards show every row in taller scripts.
  In Knuckles' flashback, Hidden Palace's own cutscene takes over as Robotnik lowers the
  crane and lifts the Master Emerald while Knuckles stands by. The scene ends before his leap:
  "He said it needed repairs. I let him take it."
  Battles and dialogue now speak S3K's screen language: compact plates in the level
  select's colours, its font for commands, names, HP/EP, messages and dialogue, the HUD's RINGS
  counter (one yellow word on its own plate, so it reads over a boss), and a results tally laid out as a centred block above the fighters. Sonic 2 zones
  announce themselves in Sonic 2's own title-card letters, and the title wordmark uses S3K's card
  letters. Super Sonic stays visible through his transformation and techs, and the "Start: skip"
  and field control hints fade after a few seconds. The title menu, the field HUD (area name,
  map, party levels and HP/EP meters, prompts and notices) and the labels on the map now use the
  same font and plates as the battles, and the results tally's labels stand on its digits'
  baseline. Field ground and Star Light's roofs are drawn solid: the act's background no longer
  shows through every walkable tile as a coloured wash. Sound effects play in Sonic 1 and Sonic 2 areas too: menu moves, rings, monitors and
  Starposts were silent while those areas' music played. Bosses stay whole on screen: they bob just above the
  floor below the message, RINGS and turn-order plates, and the Convergence Engine is drawn at the ROM's own
  size, so its dome no longer runs off the top of the screen.
  Battle plates, the turn strip, menus, shop, results tally, field HUD and dialogue boxes share
  the MenuChrome navy plate language with inset focus bands and divider rules; pause menus lay
  out in two non-overlapping columns so party cards remain unobstructed beside open submenus,
  ring prices and footer icons sit cleanly inside their plates, and the idle field control hint
  fits on one row. Item monitors match Sonic 3 & Knuckles' `Map_Monitor` frames (with Blue
  Spheres drawn as spheres), Tails draws his separate tail only on idle and roll poses instead
  of doubling up while walking or running, and animated enemies anchor to a steady per-kind
  ground baseline so frame-height changes no longer jitter them vertically. Arrival vistas slide
  Sonic 2's title card directly onto the screen, hold briskly and accept skip once landed;
  screen fades and victory tallies move snappily (press Accept to finish counting early) while
  keeping notices readable; cursor sounds respond across every battle, menu, shop and title
  navigation step; **High Tide** is balanced to sit cleanly under the tally and register
  sound effects; defeating foes and bosses keeps them drawn through the finishing lunge
  and damage popup until their explosion animation completes, landing victory ring and XP
  rewards with the results tally rather than mid-attack; rival Knuckles and party heroes recoil
  with their ROM hurt pose and knockback when hit; and destroying the Convergence Engine plays
  a skippable multi-stage finale with rising-tempo Sonic 3 & Knuckles boss explosions, building
  screen shake, a single white peak bloom, breaking machine parts sinking out of frame, and
  Eggman ejecting and fleeing in the Egg Mobile before the DEFEATED tally opens, while a low
  Death Egg rumble and sporadic background explosions continue behind the still tally plates
  until the escape cutscene begins.

- **Eggman's Sky** gains oceans, a desert colossus and a cinematic mode. Hydrocity and
  Labyrinth worlds are seas that stand well over the seabed (ceiling-capped columns no longer
  count as ground), with drag, an underwater tint, bubbles, caustics and a splash at the
  surface. Desert worlds can wake a giant Sandworm. Landing starts high with a re-entry glow;
  launch climbs through a darkening sky instead of fading to a flat colour. Space lasers draw
  as streaks, and kills burst with Sonic 3 & Knuckles' boss explosions. The Tornado's propeller
  spins on its nose with its rocket booster beneath, at the offsets and frame cycle of Sonic 3 &
  Knuckles' intro plane (the propeller used to draw at the plane's centre, and in space the plane
  flew tail-first). Marble Ruins worlds show their lava pools (Sonic 1's detached zone art now
  carries each animated tile's first frame, as a normal level load does), and Magma Cavern skies
  are procedural instead of Lava Reef act 2's background, whose unloaded tiles showed stray digits.
  Tails flies with Sonic 3 & Knuckles' spinning flight tails and shows none while hurt, instead of
  a look-up tail that stuck out behind him. Holding Up on the hover
  cushion now climbs off it (the cushion spring used to cancel Up about 28 pixels above the
  ground), and the "planet discovered" banner no longer follows you into orbit. New staging
  debug commands (`cine`, `cam`, `ship:flat`, `spawn`, `worm`, `wing`, `face`, `dive`) let
  capture tools film the Door 24 trailer from real gameplay; `storm:warn` and `pirates:alert`
  stage a storm or a pirate/Tornado encounter with its natural warning, banner and system voice, and `give:warp_cell:1`
  stages one cargo item (a first hyperdrive jump) without changing the ring counter.
  The analysis visor's catalogue card now opens on the half of the screen away from its target,
  so it no longer hides the creature, plant or rock being scanned, and a creature staged with
  `spawn` from another game's zone (a Pointdexter on a Labyrinth world) takes its home zone's
  palette instead of drawing fully transparent.
  The title menu no longer lists *Play Sonic 3 & Knuckles*: Back (B, X, Backspace or a right
  click) on the title returns to the stock game, and holding Escape still reaches the master title.
  Its wordmark, HUD, menus and station screens now
  use Sonic 3 & Knuckles' own title-card and level-select lettering; the wider letters wrap
  in the controls reminder, the visor card and the intro log instead of running off screen. Sea worlds open a sky above
  the water and show the act's own underwater scenery below it, where Hydrocity used to show a
  dark wall. Sandopolis worlds use the zone's own sunset and dunes, and procedural skies are
  dithered rather than banded. Landing seeks open ground with sky above (it used to set down
  inside Aquatic Ruin's waterfalls), and the launch keeps the planet in view on the way out. A
  distant Sandworm can burrow along the horizon behind the colossus (`farworm`).
  A final polish pass keeps notifications clear of the HUD. On a planet, banners and red
  warnings sit beside the vitals panel under the planet's name (they used to cover the vitals,
  as "LAUNCH THRUSTERS NEED FUEL" did in launch shots) and wait while the visor's catalogue card
  or an echidna-ruins dialog is up. Menus and the batch dialog show warnings on their hint line,
  and the station stacks notices on the hangar floor instead of over its trading lists, newest two
  only. Long toasts wrap in the right half of the screen instead of crossing the ship. Long
  item names stop short of their counts and prices. The menu's tabs spread evenly across it and the
  station's sit in two rows of three; a selected row in any menu, station list or dialog stands out on a solid band, its text always
  bright (locked upgrades and short recipes keep their pips and warning colour as the cue); the visor's
  catalogue card fits beside the Egg Mobile instead of over it; the station's title clears its plate,
  its rings and shards stay readable past a million rings, and its system details and the
  controls reminder sit on plates. The system voice (SYSTEM → AI VOICE, on by default) plays at
  0.35 gain, at or below the ROM music and effects, which it never ducks. Launching drops a
  landing's queued announcements, "docking" plays as the bay door opens rather than after
  the ship is already inside, and an emptied pulse drive no longer stutters back on,
  replaying its ignition every half second.

- **Sonic Survivors** now looks like a Sonic 2 mode. The HUD uses Sonic 2's yellow TIME and
  RINGS labels and counter digits, with short level and Fever meters. Announcements appear one
  at a time in a fixed slot. Level-up, camp, results and Game Over screens use title-card
  headings and the level-select font. Damage numbers are gone; weapon effects keep their full
  weight, and gameplay is unchanged. Eggman's defeat now explodes with Sonic 2's fiery
  explosion art instead of the freed-animal tiles that share its VRAM slot. Badnik kills no
  longer feed Sonic 2's score, whose 50,000-point extra lives played the 1-up jingle every few
  seconds in big hordes and shut out every sound effect while it played. Thunder Lattice now
  draws heavy gold bolts, cross-links and sparks, chest cards keep an evolution's effect on its
  own line, and the chest shows its prize's monitor icon. `PatternSpriteRenderer.drawFrameIndexScaled`
  now stacks mapping pieces like a native frame (first piece in front), so a scaled monitor
  shows its icon instead of the case's glass. The new `NativeLettering` candidate API lets
  level mods draw the host's ROM menu, title-card and HUD fonts on overlay canvases, with the
  stock cards' own letter spacing. Sonic 2 supplies all four faces; other games return none
  for now.

- **Mod API release checks** now build sample manifests for the current API
  and check retired and future versions separately. The catalog probe follows
  the starter range. Linux and Windows build the same runtime control for
  the exact version being packaged. The publication guide
  includes Boss Rush and both JAR paths in the ROM art example.

- [Three Openings](examples/three-openings/README.md) is an experimental
  standalone JVM tool. Use one controller to play the openings of Sonic 1,
  Sonic 2 and Sonic 3 & Knuckles side by side. Each game keeps its own clock,
  input polling and sound. You can pause or restart all three and choose which
  one to hear. The prototype covers the openings only.
- Sonic 1 rewind restores the animated tiles on screen and Labyrinth's
  underwater colours immediately, even between animation updates.

- Seamless reloads can opt into a clean entry that drops outgoing level objects
  and keeps player-owned power-up effects. In Sonic 2, a cross-zone clean entry
  also loads the destination zone's object art.

- **Stageplay: Live, Held and Posed.** Every actor is now **Live** (the game
  drives it) or **Posed** (you key it by hand), and objects can also be
  **Held** (frozen and slid around). The F4 editor, menus, command-line help,
  guides and the authoring skill use these names in place of Puppet, Poser,
  Free and Pose. Saved files keep their existing field names, so 0.7 scenes
  (version 9) and screenplays (version 7) load unchanged.
  - A Live player can switch to Posed at a key and be handed back later. Posed
    stops the game's physics and shows the player from your keys; the
    hand-back restarts physics from the posed key's position with no speed,
    and the game's own floor check decides on the next frame whether the
    player lands or falls. In the editor, **Live actions** offers **Switch to
    Posed here**, and a Posed player's key menu offers **Hand back to Live
    here**. Screenplays write `"mode": "POSED"` or `"mode": "LIVE"` on the
    key. Routes can start at a hand-back, and rewind, route rows and
    screenplay round trips keep the switches. The scene format is now version
    10 and the screenplay version 8.
  - When a Walk route stops, the route diagnosis again says *terrain near
    x=…: needs Run* (and *more Attempt frames* when needed). The Stageplay
    front end works this out with one bounded Run rehearsal of its own; the
    rehearsal is advice only and is never applied.

- **Stageplay: the Master Emerald keeps its green outside Hidden Palace.** A
  Posed or Held object from another zone is drawn from a picture prepared in
  its own zone, where only its constructor runs. The S3K Master Emerald writes
  its green itself each frame it is on screen (loc_90700), so the picture kept
  Hidden Palace's level colours and the emerald drew red with a white arrow in
  every other zone. Objects whose on-screen routine writes their own colours
  can now apply just those writes while the picture is prepared; the Master
  Emerald does so, without advancing its palette script.

- **Mods that add Sonic 1 or Sonic 2 object art to a Sonic 3 & Knuckles act** keep
  S3K's own shields. Before, the Bubble, Fire, Lightning and Insta-Shields drew as a
  coloured wireframe diamond over the player in those acts (Starpost Valley's Ruins
  and valley), and S3K star posts, special-stage rings, Super and Hyper stars, boss
  art and PLC loads behind the mod's art also missed S3K's art banks.

- **S3K Chaos Mode** keeps viewer chat out of the central play area at
  320 pixels. The example checks now exercise chat and all five effects
  together. Putt Putt Paradise tests late audio startup and isolated class
  loaders. Second Strike checks each opening enemy binding and both marked
  checkpoints alongside the later zones.

- **S3K Chaos Mode** menus play the native S3K cursor click (`sfx_Switch`, $5B)
  when the cursor moves or a setting changes, on the title menu and the pause
  menu. Title-menu cues (Back, launch, refused save) now play at once instead of
  waiting for gameplay to start. Creator menus use the new Mod API
  `MenuSounds.playNative(int)` (native IDs 1..255) and `MenuSounds.play(GameSound)`.
  Configure Chaos adds **MAX ACTIVE** (1 to 5 effects at once, default 2) beside
  Interval and Duration, and Interval now also offers 1, 2 and 3 seconds. With
  MAX ACTIVE 5 and a 1-second interval, five effects pile up within seconds; the
  one-lease-per-family and one-nonvisual-effect rules still apply. The Chaos
  panel packs its rows for four or five effects so it stays above the player, and
  the top bar flashes for the last third of intervals under nine seconds. Settings
  saved before MAX ACTIVE existed load with MAX ACTIVE 2.

- Rewinding a modded Hydrocity course now restores the fan platform under
  Sonic's feet. A mod can ask the game to create a stock fan without taking
  ownership of the fan, its platform or the bubbles it blows underwater.

- **Typing of the Hedgehog dodge multiplexing & cross-act PERFECT combo:**
  Boss dodge words (`GenuineBoss` and puppet `Boss`) now register as interrupt targets on
  `TypingField` so a player locked mid-phrase can multiplex into an incoming 3–5 letter dodge
  word by typing its opening letter without raising an error or breaking their chain; the
  locked phrase parks with its progress saved (dimmed on the HUD while the dodge word draws
  active on top) and re-locks automatically once the dodge completes, is cancelled with
  Backspace, or leaves the field, with ties going to the locked prompt and dodge leads
  avoiding the locked prompt's next expected character and leads already in use. Added a
  session-wide **PERFECT** combo counting consecutive error- and Backspace-free words across
  field badniks, bosses, dodges, pickups and Typing School drills: it carries across acts
  and relaunches within a play session, survives hits taken, awards a score bonus and short
  HUD callout every ten words (`PERFECT x10`, `x20`, …), displays live beside `CHAIN` and on
  the act tally and hub results screens, and saves the best perfect combo in `profile.txt`.

- **Typing of the Hedgehog stock bosses, boss framing & dodge ball-hops (0.7 regression):**
  The four continuous courses (Green Hill 3, Final Zone, Emerald Hill 2 and Death Egg)
  now fight the game's own boss objects instead of ROM-art puppets. Sonic walks into
  the stock arena on native input, and the boss keeps its native art, animation,
  attacks, children, palette hit flash, hit sound, invulnerability window, hit count,
  explosions and escape. A typed word sends Sonic's homing strike at the boss's live
  attackable box, and the boss's own hit routine decides whether it lands. Final Zone's
  Eggman takes it through his solid side contact, as `BossFinal_Eggman_Crush` does.
  A completed word waits until the boss can actually be struck. That means it is in
  view and its routine reports an attack window (`BossState.attackReady`), which is
  closed through the post-hit flash, entry, escape and collision-off phases. Typed
  dodge words make Sonic run away from the approaching boss on native input, toward open
  arena, and never past or through it. He jumps in place only when the attack is faster
  than his run or he has no room, and lands where he took off. Each boss attack gets one
  dodge word: the next opens only when the boss's own routine starts its next attack
  (`BossState.attackCycle`). Each cycle he walks back to a fight spot re-picked from the
  boss's position, with retreat room on both sides. At Death Egg the robot's jet stomp is
  escaped by a native spindash out from under it while it is airborne. An attack he cannot outrun (Silver Sonic's dash, the Emerald Hill
  drill car) passes under a jump, and once down he walks straight back to his fight spot,
  giving way (and getting a fresh dodge word) if a new attack comes at him. A second attack
  in the same boss attack (the robot's other arm) gets its own word once the first has drawn
  back. The fight spot stays out of the boss's reach and, with the boss overhead, out from
  under any column it has come through (Final Zone's cylinders). A plasma ball falling near
  him sends him to the spot farthest from every landing, watched until it drops; threats
  moving off or swinging up away from him raise no word. Dodge words are three letters,
  and the demo typist types them at reflex speed. Hit counts are the boss's own: Death Egg is Silver Sonic (eight) and then the
  Death Egg Robot (twelve). Selected sections and Boss Rush keep the puppet fights. The
  Mod API's `CourseControl` adds read-only `bosses()` (with each boss's own `attackReady` window and `attackCycle`) and `touchBoxes()` and a one-row
  `directAttack()`. With it, a held player meets the native touch response and new solid
  contacts as an attacking free player, and harmful contact cannot hurt him.
  Dodge hops in `Homing` curl Sonic into a ball on both arcs and land him standing.
  `ControlledFrameRuntime` drains queued playable DPLCs on held controlled frames, so the
  Sonic 2 and S3K ball tiles match `mappingFrame`. Puppet boss framing (`BossMotion`,
  `Boss`, `Course`, `Puppet`) fits all five boss kinds at 320 and 400 pixels wide.

- **Supported Mod API world/rehearsal facades & Typing of the Hedgehog:** Added
  `@ModApi` `DirectedWorldPresenter`, `DetachedSectionArtBank`, `TerrainRehearsal`,
  `MultiBucketRenderable`, `ObjectRenderManager.getAnimalMappingOrdinal/getAnimalReleaseFrame`,
  `GameplayFrameController.drawScene(GraphicsManager, Camera, LevelManager)`, and
  `CourseControl` directed-hold/flight/floor helpers. **Typing of the Hedgehog** now
  builds cleanly under the strict supported-consumption guard, emptying
  `tools/modding/supported-consumption-pending.txt` (0 official examples remaining).

- **Supported Mod API title zone preview & Infinite Sonic:** Added
  `StockTitleBackground.attachSonic1ZonePreview(...)` and
  `ObjectManager.hasActiveLostRings()`, and migrated **Infinite Sonic**
  onto `ModTouchPolicy` and injected title audio/graphics. **Infinite Sonic**
  now builds cleanly under the strict supported-consumption guard and leaves
  the pending-migration list (1 example remaining: `typing-of-the-hedgehog`).

- **Supported Mod API springs, title art & Putt-Putt Paradise:** Added
  `NativeSprings` (`NativeSpringRecipe`, `SpringSideEntry`), `StockTitleArtwork`
  for detached Sonic 2 title art, and `TitleScreenProvider.draw(GraphicsManager)`.
  **Putt-Putt Paradise** now builds cleanly under the strict supported-consumption
  guard and leaves the pending-migration list (2 examples remaining).

- **Supported Mod API interaction & Sonic Survivors:** Added `ModTouchPolicy`
  (pre-dispatch touch resolution with validated `PlayerHitEdit` and `PickupReward`
  outcomes), `ObjectServices.spawnAuxiliary(Supplier)`, `PatternSpriteRenderer.drawFrameIndexScaled`,
  and `TitleScreenProvider.update(InputHandler, AudioManager)`. **Sonic Survivors**
  now builds cleanly under the strict supported-consumption guard and leaves the
  pending-migration list (3 examples remaining).

- **Supported Mod API vocabulary:** Added `PlayerInputState.Action` action queries
  and immutable edits, `PatchContext.detectModule(Rom)`, `GameMusic` boss and
  ending cues (`BOSS`, `FINAL_BOSS`, `ENDING`), `GameRules.withPowerUp`,
  `SpriteAnimationProfile.withVelocityAnimation(VelocityAnimationEdit)`, and
  promoted stateless `RenderPriority`, `TrigLookupTable` and `ObjectArtKeys`
  helpers into the candidate contract. **Starpost Valley** now builds cleanly
  under the strict supported-consumption guard and leaves the pending-migration
  list; the remaining pending examples migrated off `InputActionMasks`,
  `Sonic2Music`, `GameRules` terminal constructors, and `ScriptedVelocityAnimationProfile`
  downcasts.

- Hosted gameplay runs report native boss arena entry and the step that confirms defeat.
  Run hosts can also set and read the main player's rings and shield for encounter loadouts.
- Hosted runs can repeat a strip of native foreground terrain between
  encounters while the next act builds. Once the run observes a ready build,
  it can install the next act in place without waiting on the worker. Player supplies and screen
  position carry through and retries start in the new act. The tile planes
  dissolve over 22 frames while live sprites keep their normal opacity and
  tile priority beneath the HUD. Hosts that provide the arrival when preparing a
  runway encounter can crossfade to the next background during the run, including
  the destination's camera-driven art and entry deformation. Installing the next
  act clears the previous act's screen shake and dissolves from the displayed terrain.

- Stageplay keeps the Emerald Hill drill in a posed boss when its original
  position falls outside the source camera.

- Stageplay previews and exports keep native-scale pans and following shots
  sharp by drawing the directed camera on whole pixels at 1× zoom. Seeking
  back in a Green Hill shot now puts the clouds where they were on the first
  pass.

- **Infinite Sonic** interpolates a course while its speed is fractional, so the
  picture no longer judders between short and long steps, including when the
  saved interpolation setting is off. Turning that setting off during a frame
  does not leave one Game Speed blend behind. With interpolation on, a
  high-refresh redraw keeps that leftover tick instead of sliding back to the
  display phase. The blend snaps to
  whole pixels and uses only the module's leftover tick, not the saved
  interpolation switch, so Game Speed and above-rate smoothing stay as the
  player set them. Rewind playback, a whole speed, and the end of a run use the
  player's interpolation setting again. A module asks with
  `requestsPresentationInterpolation` and reports the leftover hundredths of a
  tick.

- A mod can close its view of the ROM without closing the game’s copy
  or interrupting queued art loads. Terrain rehearsals check bounds before
  placing a section, and detached sections keep their own mapping data.

- Creator-authored zones spawn their objects in spatial order again. The
  retail object cursor stops at the first stored record beyond the camera
  window, which only suits cartridge layouts; a creator layout listing a far
  signpost before a nearer star post left the star post unspawned.

- Run-chain manifests can record which transition rows the console spent with
  interrupts masked. The Sonic 3 & Knuckles complete run now keeps its
  vertical-interrupt clock in step through each Super Emerald round, including
  the row where the Hidden Palace results backdrop is rebuilt.

- Creator starters now declare the matching engine's Mod API contract. SDK verification compiles and runs a supported consumer from packaged artifacts and checks the Javadoc jar. The first published API release will include a matching creator kit download.

- Narrowed the unpublished 0.7 Mod API before its first baseline. The pin went
  from 24,750 to 21,256 lines. Pinned members declined in `AbstractPlayableSprite` (595 to 154),
  `LevelManager` (300 to 48), `ObjectManager` (181 to 15), `AudioManager` (113 to 56)
  and `PlayableSpriteMovement` (21 to 0). Trace lines fell from 1,452 to 0, and
  protocol lines fell from 1,924 to 1,562. Character hooks, the creator
  facades and typed multiplayer messages remain supported. See the
  [candidate compatibility notes](docs/architecture/mod-api-compatibility.md#supported-member-consumption).

- Added an all-mods universal JAR with the first-party mods featured in the Advent showcase, available through the Mod Manager.
  The build runs each project's resource generator so Starpost Valley ships all 19 translations
  within the catalog limit and Three Islands includes its High Tide victory music.

- **Starpost Valley**'s Star Light Feast fireworks pop with Sonic 3 & Knuckles' badnik explosion (`sfx_Explode`, $B4) on each burst. They played the ring chime before.

- **Starpost Valley** heads the bedtime tally with "NICE HARVEST!" for every farmer, in Sonic & Knuckles' ending-credits lettering straight on the night sky. Sonic 1's act-clear "SONIC HAS PASSED", shown for Sonic, read as a death notice out of context.

- **Starpost Valley** runs Green Hill's loop all the way round. The town gave every ring and forage find its own object, which filled Sonic 3 & Knuckles' 90 object slots, so the loop's path swappers, the totem ledge's spring, the Star Post, the last rings and the day's forage never loaded. One object now holds all the pickups. The loop's rings sit where Sonic 1 puts them round the same loop in Green Hill act 3, along Sonic's path from the left wall over the top to the right wall. Collected rings sparkle with the games' own ring sparkle (Map_Ring frames 4 to 7, six frames each) in the town, the Marble Ruins and the festival activities; before, they vanished.

- **Starpost Valley** feedback: a pickup card shows each harvest's item, icon and count; a
  small yellow arrow marks the neighbour, sign or doorway in reach; Robotnik laughs at his
  Robomart when Sonic comes near, as Sonic 1's Scrap Brain Eggman does; past 2:00 on the
  farm Sonic yawns, dozes under a "zzz" and keels over before the fade; and night deepens
  in steps of a partial fade to black over the night tint, on the farm and in the town and
  valley act, while the HUD, prompts and bubbles stay bright. The light changes a little every
  frame from a dawn glow through neutral midday, a warming afternoon and sunset into night,
  with no sudden cuts; sunrise is later and sunset earlier in winter, then autumn, then spring
  and summer, and a short summer night never reaches the darkest step. Reaching 2:00 in the valley now costs the
  pass-out's rings and Momentum, and the night screen lists the rings dropped without
  repeating the day's toasts. Leaving a valley doorway no longer flashes the scene's own
  valley before the act returns.
- **Starpost Valley** fits widescreen. Town buildings, signs and weather cover the whole picture in NATIVE draw mode instead of stopping at 320 pixels, and sit at their real positions. Sonic, neighbours and pickups pass in front of buildings and bridge decks, the Emerald Aurora stays behind the terrain, and rings and badniks pass under the HUD. The HUD, the Ruins chamber label and the festival readouts follow the HUD anchor setting: centred by default, at the screen edges with `LEFT_EDGE`. On the Snowboard Run, Sonic rides in Ice Cap's own snowboarding poses instead of running on top of a separate board. Mods can draw over the whole level picture with `LevelOverlayCanvas.levelPicture` and read the HUD anchor with `SceneContext.hudEdgeAnchored`. Snow falls through the world in three parallax layers, each flake with its own place, speed and sway, instead of a fixed pattern that rode along with the camera; the Snowboard Run no longer adds a second screen-fixed snow over its HUD.

- **Starpost Valley** draws the Marble Ruins from Sonic 1's own art.
  - **Lava:** the magma animates as Marble Zone's does, rather than showing its source art as red and yellow noise.
  - **Background:** chambers show the zone's dungeon-interior background rather than the blue backdrop through every gap.
  - **Pools:** lava fills each pit and basin where Marble Zone draws it, down to the bed and across to the stone, with no background showing between lava and stone. Chambers are generated around that lava, so doorways, rings and the route stay clear of it, and chamber layouts that would leave lava hanging over the background are avoided.
  - **Labyrinth chambers:** underwater areas use Labyrinth's water palette. Before, at 16:9 they were drawn as an empty void.
  - **Underwater colours:** below the water line the player takes the host's underwater player palette. Sonic turns the teal Labyrinth gives him, Tails keeps Hydrocity's underwater orange and Knuckles turns Hydrocity's purple. Rings, badniks, shots, animals, explosions, monitors and the Star Post switch to the underwater palette at the line, as Labyrinth does, instead of keeping their dry colours under a translucent wash. The water line shows Labyrinth's own flickering surface.
  - **Rings:** chambers use Sonic 1's own rings in each zone's ring palette. Before, Labyrinth chamber rings were olive.
  - **Doorways:** the entrance is a Star Post instead of a grey light column.
  - **No dead ends:** a hit or a misstep can no longer leave the player in a pocket with no way out. Chamber 5, The Broken Temple, began on a pillar beside a lava pit that the room's edge had walled in, and a badnik's knockback dropped Sonic in with no way out but fainting. Generation now plays every chamber from its entry, including where a hit's knockback lands and lava's floor, and checks that the doorway, the hatch or the elevator can still be reached from everywhere. A pocket gets a spring out of it, and a cut that can't be saved is replaced. The Broken Temple and The Pillared Shrine move one block east to leave their walled-in pits out.
  - **Valley:** the floating diagonal log stairs over the totem ledge and the loop are gone. Neighbours walk the ground, and a pit would get a level Green Hill bridge that sags under Sonic.

- **Starfall Frontier** draws the deep Hydrocity background with its first animated frame, replacing the numbered placeholder tiles that showed behind Sonic below depth 80.

- **Super Sonic Bros.** now uses Sonic 3 & Knuckles' own lettering at its native size. Menus,
  names and tallies use the level-select font with proportional spacing; headings, the
  countdown words, GAME! and the winner line use the title-card letters; percents and results
  numbers use the HUD's counter digits. A results placing is a large number with its suffix
  small on its foot ("1" then "ST"), and translated placings keep their prefix or suffix
  beside the number, or are written whole when they have no number or no room. White headings
  keep the title card's own lilac edge shading instead of an edge tinted with the heading's
  colour, which read as a coloured fringe on SONIC WINS!, CHOOSE A STAGE and GAME!. The stage
  grid starts under the measured foot of the CHOOSE A STAGE letters instead of covering their
  lower rows, and CHOOSE YOUR FIGHTER keeps a small gap above the roster. The title screen's
  tagline is opaque pale blue-grey instead of half-transparent white, which washed out over the
  island. Matches start their 3-2-1 countdown at once instead of
  holding a frozen "3" for two seconds per fighter, left over from the removed intro voices. The
  countdown sounds like Death Egg's tunnel launcher: its ready beep on 3, 2 and 1 and its launch
  sound on GO!, in place of the starpost and big ring sounds. The
  match HUD floats over the stage like the game's own, without grey plates; every fighter,
  CPU or not, keeps its slot colour on its pointer, HUD and stocks, and CPU fighters no longer
  carry a CPU label in play. Monitor and shield-break names no longer float over the fighters.
  Text wraps by the wider ROM letters' measured width, so How to Play and the move list's
  fighter descriptions no longer run off the right edge; the move list names the fighter in
  the menu letters above the list instead of the 28-row title-card face it ran under, and the
  title logo has a drop shadow so it stays readable over the drifting clouds.
  On the character select screen the rules line sits under the roster instead of over the
  title, the empty cards' join hints and the keyboard names fit inside their cards, and a
  joining player's cursor waits inside their card rather than on its header. The move list's
  fighter description has a backing plate, so the demo fighters no longer show through it.
  Debug battles accept `seed<n>` for reproducible captures and `log` to write a match event log.

- **Super Sonic Bros.** says one voice line at a time. A fighter pick, a Classic round card and
  the countdown no longer stack voice clips on top of each other: lines wait
  for the one before to finish, using each clip's length read from its Ogg file when the mod
  registers. A newer pick replaces the same player's lines that have not started, countdown and
  "Game!" calls drop lines still waiting, and a screen change drops the old screen's leftovers.
  A pick says only the announcer's name for the fighter; fighters speak only their win line on
  the results screen, and the unused select and intro clips are gone.
  The announcer now sounds like an arena: every line has a short hall, a slapback echo and a
  little saturation, and the next line starts when the words end while the tail rings on under it.
  The announcer plays 4 dB and the fighters 3.5 dB quieter than before. On the character select
  screen a confirmed fighter strikes a pose from their own ROM animation: Sonic's act-clear finger
  wag, Knuckles' shadow-boxing, Robotnik's laugh, Mecha Sonic's power-up stance, Rhinobot's charge
  dust and an Egg Robo laser shot. Taking the pick back cancels it. Tails' victory animation now
  uses his own act-clear pose instead of Sonic's frame numbers, which drew the wrong sprites.
  Tails falls in his ball, as Sonic and Knuckles do, and his aerials end in it. Before, he fell
  in a frame the game only shows upside down, with standing tails swishing at his feet. In the ball
  his tails trail his motion like the game's directional tails; balancing, dizzy and propeller
  frames no longer get a second set of tails drawn behind them.
  The voices are AI-generated example voices, and each set can be switched off on the Rules
  page. **Fighter voices** (off by default) turns the fighters' win lines on; **Announcer voice**
  (on by default) silences every announcer line when off, while screen text, the countdown and
  round flow keep their timing. Both settings are saved.
  The countdown's lines land on its beats again. The stage's name, said as the stage is picked,
  was still talking when the 10-tick lead-in ran out, so "Three!" came on the second beep and
  "Two!" between beeps; sudden death's line did the same to "Two!". The countdown now opens with
  a one-second lead-in (with the voices on or off) and the battle drops a waiting line that could
  not finish before "Three!"; sudden death counts down from three after the same lead-in.

- Standalone Sonic 2 and Knuckles in Sonic 2 run segments carry the recorded
  emerald count into the level so Super transformations can occur on cue.

- **Flappy Tails** cuts its Angel Island pillars and ground from floor with open sky behind the grass. They no longer carry a block of dark hollow-tree wall above the surface. Super Tails and his Flickies now use the ROM's palette cycles and bird art instead of a yellow tint.

- Stageplay routes can qualify a single hit or a named hit phase on a target.

- **Super Sonic Bros.** shows Robotnik in his Egg Mobile on the character select grid and
  the battle HUD, where only his head appeared before. Stage islands and platforms draw
  standing art whole or not at all. Props that end within the carver's prop heights are drawn
  whole: Mushroom Hill's mushrooms, and IceCap's two crystal pillar stacks at their full
  130 rows. Art that runs higher, such as Mushroom Hill's pulley ratchet, is left out. Its
  foot is filled with nearby clear ground from the act. Platform crops move so their ends
  do not cut through a prop. Before, the carver sliced this art at a fixed height or at a
  platform's end, which left crystal fragments, half-drawn flowers and the ratchet's shaft
  on the stages. Wide rails and tree lines keep the plain band.
  A wall or cave backdrop standing behind the floor is no longer cut into a strip on top of
  the ground: the carver leaves out the wall's own colours above the floor and keeps only
  ground art in front of it that stands on the floor. Sandopolis lost the band of
  half-transparent dune stripes on top of every piece, Angel Island the dark haze above its
  grass and a stub of jungle at its left end, and Hydrocity faded waterfall streaks. Only art
  the keep line actually cuts through fades out, so Launch Base's gantry rail keeps a hard
  top. Platforms are cut from level ground first: Angel Island's three were the same hillside
  sloping 16 rows under flat collision, so fighters sank into one end.
  IceCap's two floating ledges now sit outboard of the pillars, over the island's ends,
  and bob 8 pixels up and down over four seconds, half a cycle apart. A fighter standing on
  one rides it, and every fighter's full jump from the island reaches it at its highest.
  Eight stages now have a gimmick built from their zone's own objects, with the ROM's art,
  motion and sounds. Angel Island's side platforms swing left and right on the game's shared
  oscillators and its top platform dips under a rider. Hydrocity floods: after a geyser
  warning the water rises up the island with Hydrocity's foaming surface on top. Below the
  line the island, background, fighters and items take the zone's underwater palette, split
  on the line's row as the game does, and fighters are slow and floaty (half run speed, low
  gravity, a splash on the way in and out) until it drains. Marble Garden's top platform
  swings round a chained pivot. Carnival Night has two bumpers that throw a fighter away at
  seven pixels a frame. Launch Base's shuttle slides across the full stage; Mushroom Hill's
  two mushroom caps squash and throw a fighter up, harder after a fast fall; Sky Sanctuary's
  clouds sink under a rider and throw them up with their run speed restored; Death Egg's
  pods rise and fall. Fighters ride every moving platform, and CPU fighters use them. A new
  **Stage hazards** rule (on by default, saved) turns off bumpers, bouncing platforms and
  rising water, leaving the moving platforms.

- Sonic 2 checkpoint replays use the ROM-loaded star post to place Tails
  before the opening terrain adjustment.

- Sonic 2 replay tests that reuse a loaded level initialize the new players’
  native speed constants, preserving speed-shoes behavior during Super.

- Sonic CD trace tooling can record consecutive stage programs from one native
  BK2 and compare their boundaries against the engine's production campaign
  flow. The canonical USA boss-clear movie follows Palmtree Panic through
  its boss and into Collision Chaos Act 1 Present. Continuous replay uses
  recorded disc-work completions to release prepared RunMMD loads at the exact
  physical BK2 row across disc-loading gaps. The V5 stream uses ISO file
  identity, operation role, and run-local order. Both disc work boundaries
  service readiness independently of frame art callbacks. Stage identities
  distinguish Past, Present, and both Futures.
  Warp arrivals start with the original player's cleared animation and retain
  the saved rolling status.

- Sonic CD trace tooling can capture the title's first serviced VSync through
  New Game and into Palmtree Panic Act 1. Headless replay can compare the title
  and first stage at their physical movie rows, including title lag and the
  production stage-load boundary.
  The trace suite includes a native USA movie covering this boundary. Opening-return
  traces can also compare two title visits across the natural opening film,
  using verified program entry and first-bank readiness. The canonical suite
  includes a native USA opening-return movie. Deferred level loads
  preserve the frame count established by the active game's first iteration.
  Ending-return traces continue a Metallic Madness act 3 clear through the
  natural ending film into the returning title. Replay releases ENDING.MMD at
  its Start, holds the ending stream's first bank for its recorded row and
  returns to the title when the film ends naturally. The canonical suite
  includes a native USA movie from an earned Metallic Madness save through
  the bad ending into the returning title.

- Sonic CD campaign traces can begin with a verified internal backup-RAM
  image in the BK2. Replay lets Continue select the stage and keeps save
  changes within that replay session. The trace suite includes a native USA
  movie from Continue through Quartz Quadrant Act 1 into Act 2, with its three
  lost V-INTs.

- Sonic CD campaign capture recognizes giant-ring entry, special-stage gameplay
  and results, and the return to the next act. The trace suite includes the
  failed and won Palmtree Panic campaign movies through the R12A return. It
  reports the first differing physical row and checks the Time Stone mask at
  return. Replay preserves serviced lag during the native entry fade and
  SPMM results setup. Sonic CD uses its 24-pass whiteouts, starts tallying
  after the final results fade VSync, and lets the returning level install
  its own title object.
  The first gameplay update follows the final fade VSync in live play and
  replay.

- Pause and Start now open ordinary pause in Mutator Lab. Press and hold
  Player 1 Up from pause to open the catalogue. The pause plate shows the
  current Up binding and fills as you hold it. The Lab follows the selected
  display aspect and widescreen draw mode, and its HUD follows the selected anchor.

- Native route programmes can require signed approach speed, ground or air
  state, and a takeoff window when planning or replaying a launch.
  Landing goals explore different eligible takeoff rows and jump holds.
  If a landing plan stops early, its diagnostic retains the highest-ranked unfinished flight.

- Mutator Lab adds **Beta Flight** for Knuckles in Sonic 3 & Knuckles. It replaces
  his glide with the flight found in the unused Knuckles object of the Sonic 3 Winter
  CES cartridge (Dec 22, 1993): an untimed, Tails-style flap whose left and right only
  turn him around, as in that build. A **Fixed Steering** option makes left and right
  steer him in flight instead, and a **Super Jump** option gives Super and Hyper
  Knuckles that object's higher jump. The glide is unchanged while the mutator is off.

- **Mutator Lab starting values and ring hunger:** five new mutators work in
  Sonic 1, Sonic 2 and Sonic 3 & Knuckles. Start with Rings grants rings at every
  act start and life, optionally after a delay, without paying a 100/200-ring
  extra life. Start with Time puts up to 9:30 on the clock at act starts;
  checkpoint restarts keep their saved time. Start with Score and Start with
  Lives seed a new game. Hungry for Rings drains rings after a grace period and
  kills a player who stays at or under a ring count for too long; a dial beside
  the RINGS counter, in the HUD's own palette inks, shows the grace, the drain and
  a red starvation countdown in both widescreen HUD anchors. Its state rewinds.
  Held Left/Right accelerates on long sliders. `GameplayCaptureTool` and
  `MutatorGameplayCaptureTool` take a repeatable `--mutator id:option=value,...`
  flag to set mutators for a capture without touching saved settings. The 0.7
  candidate API gains `StartingStatePolicy`, `RingHungerPolicy` and five
  capabilities. Installed mutator catalogs now allocate less during ordinary
  play, including when all mutators are disabled.

- Gameplay capture can now reach the ending after a flight through
  Doomsday with the opening presentation skipped. The outgoing
  black screen used to block the next level change.

- **Gameplay capture rewind direction:** `GameplayCaptureTool` accepts several
  `--rewind FRAME:LENGTH[:half|normal|double]` windows, each holding the configured
  speed modifier with the rewind key, and pins the capture's rewind budget with
  `--rewind-scope` (now including `never`), `--rewind-seconds`, `--rewind-refill-on-life-loss`,
  `--rewind-bonus-stages` and `--rewind-special-stages`. Special-stage captures now
  draw the VHS picture and the REW plate, as the engine window does.

- Music-pack patches can replace Sonic 1, Sonic 2 and Sonic 3 & Knuckles songs
  with native SMPS packages exported by external authoring tools. Package tracks keep native
  sequencing, jingle restoration and rewind. Failed package tracks fall back
  through the normal override order and show a reason in the Mod Manager.
  S3K retail patch packages rebuild the song bank from the active cartridge
  and display a retail-derivation warning in the Mod Manager and log.

- Game Setup shows mod characters and sidekicks by display name with their owning mod.
  Focus either row to see the exact saved character ID. Open Sidekick to add,
  reorder, or remove companions in follow order for that game.

- **Sonic CD menu media:** show the native title emblem and Sonic's animation over
  the hub backdrop, display the saved Game Setup values as chips, including the
  team when borrowing from Sonic 3 & Knuckles, and play music from the disc in an
  isolated optional audio session. The preview
  closes its media after decoding; menu audio retains its own media until closed.
  Native editor persistence now retains a bounded disc/stage reference and validates
  it before native materialization. The flat-project collision guard remains
  unchanged. Internal edit replay reloads the native stage through its game owner
  and applies authored terrain, tiles, objects and rings, retaining loop semantics
  and existing object secondary bytes after moves. Source-backed playtests now
  use fresh native stage owners and authored spawn coordinates. The creator menu
  offers CD zones with act/period labels and creates a source-backed stage copy.
  Native player starts retain terrain coordinates independently of camera limits.
  Content-import and save round trips retain the reference. Native folder and ZIP
  exports carry the stage reference and authored differences. The content importer
  reconstructs the editor project using the matching verified disc. The resize
  command grows or crops source-backed stages within their collision limits
  and carries the resulting dimensions through playtest, save, and export.
- **Sonic CD Stageplay preview:** open verified disc media for native scenes and
  cold-level route tapes; preserve zone/act/period program identity through
  detached art and worker transport. Finish native title-card preparation before
  placing directed players, and admit native Sonic terrain-ground queries.
  Native/frozen/baked CD object pictures retain tile priority and foreground
  occlusion, with a disc-backed canopy negative control. Poser body/animation
  and accessory lookup follows each shot’s selected program rather than default
  stage art.
  Scene music cues reach CDDA and the selected Past-stage PCM driver through
  the no-device production audio path. Stageplay and route-tape game choices
  include CD, with native solo roster defaults. Route discovery and CLI snapshots
  use verified disc sources, binding all tracks rather than CUE/container bytes.
  Object coverage inventories all 70 zone/act/period contexts without implying
  behavior or pixel certification. Cartridge preview and exports retain their
  reader boot path alongside disc hosting. Validation scope is recorded in the
  Sonic CD Stageplay validation record. The preview worker accepts a supplied
  Sonic CD disc in both media descriptor and direct-path modes.

- **Sonic CD mod host:** admit `scd` patch manifests and `any` registrations;
  route hosted runs through the disc launcher, expose file-addressed scene and
  object art, and accept CDDA/PCM music-command replacements. The stock game
  catalogue supplies mod targets and tool choices. Contribution reports include
  CD for `any` registrations, and `ggfmod art-keys --game scd` lists CD art keys.
  The portable creator kit accepts a user's disc path with `--scd` and includes
  that flag in Sonic CD example launch and test commands.
  Module capabilities select native run characters. CD can host cartridge-donated S1 Sonic, S2
  Sonic/Tails and S3K Sonic/Tails/Knuckles, with donor-owned art, abilities,
  life icons and results names. Donated life icons use owned object-pattern banks
  so empty foreground cells and HUD text retain the disc stage's tiles.
  CPU Tails fly-ins use the donor's flight poses; host-native followers retain
  host art when the donor lacks their sheet. Game Setup saves CD donor/team choices.
  Sonic 1, 2 and 3&K can also borrow CD Sonic's disc-backed art and palette,
  timed spin dash, super peel-out, and FM charge sounds. Sonic CD retains
  peel-out with cartridge donors, including Sonic 1. Seven Time Stones unlock
  Super Sonic with S2 or S3K and Super Knuckles with S3K. Hyper stays disabled in CD.
  S3K's donated Data Select uses CD's native campaign checkpoint and supports
  No Save. The campaign card shows the Time Stones in their special stage
  results colours and order. CD refreshes the Act 1 Present previews from
  the disc without the incoming title card or HUD.
  Mushroom Hill's sticky vine accepts CD's full spin-dash release or a
  sideways jump with a donor that has no spin dash. Death Egg's turbine preserves
  a timed spin-dash charge on floor contact. Players without a spin dash can lower
  IceCap Act 1's segmented columns and break Act 2's snow piles with a moving
  ground roll. They can drive the Lava Reef Act 1 lift with Down plus a
  direction. The lift responds to CD's timed
  charge, and a full CD spin dash scatters Toxomister gas. Metallic Madness
  doors carry cartridge donors between layers. In Sonic 3&K, the Angel Island
  vine, Mushroom Hill pulley and Flying Battery trap spring clear a CD charge
  when they take control, and charging a CD spin dash lets Sonic resist Cluckoid
  wind. Mega Chopper, Rock'n, IceCap's freezer blocks and the Death Egg
  gravity cars recognize donated rolls and spin-dash charges with their
  respective contact rules. Damage and the Marble Garden dash trigger cancel
  CD's timed charge, and Death Egg's tunnel launcher uses the donor's charge
  pose during the countdown. Cartridge slots keep their original teams when
  CD's single-character roster requires a fallback at launch.
  CD authored acts support fixed-height water, collectible rings with disc art,
  fixed vertical and horizontal springs, ten-ring monitors, and owned objects, which
  spawn in X order whether or not the act has rings. Audio-state
  restoration also restores the native/streamed music selection.


- **Game rules belong to the module:** `GameModule.getPolicies()` now returns an
  immutable `GamePolicies` record holding the game's `GameRules`, so camera, ring,
  object, sidekick, power-up and drowning rules are no longer supplied by the
  physics provider. `PhysicsProvider.getRules()` and `GameModule.getRules()` are
  gone, `PhysicsProvider.fixed(profile, modifiers)` takes no rules, and a
  standalone game sets them with `StandaloneGameSpec.Builder.policies(...)`
  (Sonic 2's rules when omitted). A patch that ships a different rule overrides
  `getPolicies()` instead of wrapping physics. Cross-game donation goes through
  one composer that takes whole policies and the donor's declared capabilities,
  so only the listed player abilities can come from the donor. Gameplay is
  unchanged. Rebuild compiled mods with the 0.8 Creator Kit. See the
  [migration note](docs/architecture/mod-api-compatibility.md#game-policy-ownership-candidate-migration).
  The same record now holds `AudioRules` for playback modes and SMPS fade timing.
  Audio profiles keep the ROM catalogue and driver services. Patches that change
  game rules carry the base audio rules forward, and standalone games can use
  `AudioRules.DEFAULT`.

- **Debug labels on widescreen:** with a display aspect wider than 4:3, debug
  text tied to a place in the level (sensor, object and plane labels, the
  object-debug text) was drawn too far left: at 400 wide, at 0.8 of its distance
  from the left edge, so the sensor labels sat on the player. Lines, boxes and
  panels were right. The text renderer scaled positions back by a fixed 320
  while the picture is drawn 400 wide; it now uses the configured width.

- **Built-in sidekicks beside mod sidekicks:** a team that put Tails, Knuckles
  or a second Sonic in a sidekick slot together with a mod character anywhere in
  the team drew every character, the leader included, as a white box. The
  built-in sidekick's art was asked for by its slot code (`tails_p2`), which
  names no art, and the whole team's art was then dropped without a word. It is
  asked for by character now, and a team whose art cannot be loaded says so in
  the log.

- **MICA and TALON in Sonic CD:** both characters can now be played in Sonic
  CD's stages. Before, they stood frozen on their first idle frame, because the
  disc host gave creator sheets no animation vocabulary to bind to. They use the
  shared timed Super Peel Out and spin dash. The HUD life icon, the 1-up monitor
  face, the signpost and the results name show the leading character, and the
  results name is spelled in CD's own lettering. When borrowing Data Select
  from Sonic 3 & Knuckles, CD shows the character chosen in Game Setup on
  the campaign card and No Save. Three CD player faults that
  touched mod characters are also fixed: three minutes of idling no longer
  plays Sonic's give-up jump and "I'm outta here" voice on another sheet;
  Metallic Madness no longer gives TALON Sonic's standing height outside the
  shrink sections; and a timed-charge host now reports the spin dash in a
  character's move list. Sheets can author an optional `PEELOUT` top-speed
  cycle. MICA and TALON have no Peel Out drawings yet, so they keep their run
  cycle at top speed. Their powered forms, the Time Warp cutscene, the CD title
  screen and the special stage are planned for 0.9, and the endings are video
  and stay as Sonic.

- **Dust of mod sidekicks:** a mod character in a sidekick slot drew its spin
  dash dust, skid dust and water splash near black, as MICA's and TALON's did,
  while the same character leading the team drew them white. The dust is the
  host game's own Sonic dust, drawn in that game's palette, but a sidekick's
  dust was given the mod character's palette, whose matching colour is a dark
  grey. A mod sidekick's dust now keeps the host palette, as a leader's does.

- **MICA, an original character framework example:** The complete MICA and TALON
  mod now ships bundled with JVM and native distributions, disabled by default.
  The creator kit includes its six playable sheets and the matching art from
  the engine package. It also includes Raiscan’s *Run Into the Sunshine* as an
  editable OpenSMPS-Deck score and a portable `.smps.zip`. When MICA or TALON
  appears on the title screen, Sonic 1 and 2 bring in the bass and chords
  first, then a short snare fill leads into the rising phrase at 0:34.
  Sonic 3 opens with a drum roll. In Sonic 3 & Knuckles a synth rises
  over the low choir and holds E♭ for the first note of the melody.
  The lead takes over on the second note. Both versions play the hook
  from 0:29 with the same drum rhythm. Choosing the Sonic 3 soundtrack
  on a locked-on cartridge selects the drum roll.
  All four arrangements use each game’s own title instruments and end
  on the held high note. With MICA or TALON as the default leader,
  play **25** in the Sonic 3 & Knuckles Level Select Sound Test to hear
  the full song.
  On the Sonic 2 title screen, MICA stays behind the ribbon as she rises
  and keeps looking at you through the thumbs-up. The stray pixels in
  front of TALON’s beak are gone.
  Example build instructions identify the kit's API status.
  Enable it in the mod manager; saved enable/disable choices survive upgrades. TALON’s S3K lives label now
  spells his full name using native glyph pixels with tighter blank padding; S1,
  S2 and MICA retain their existing words and portraits. Creator S3K lives names
  preserve the native × beside the counter, as S1/S2 already do. TALON joins MICA
  by default. Data Select offers the pair and both solo characters on No Save and
  empty slots when the mod is enabled. In their team portrait, MICA sprints
  left as TALON takes off to the right. MICA’s solo portrait shows her giving
  a thumbs-up with both boots in view. In Sonic 1, TALON now flaps his wings
  when flying back to the leader. Powered banks now keep each movement
  archetype's native clocks and expose host-independent authored flight and
  transformation scripts. Powered forms follow the owner-picked concepts: Open
  Cone Gilded MICA (lifted gold plates; Hyper flashes Prism Gilt gold, white-hot,
  a pale pastel jade and rose-gold) and Corona Crest Solar TALON (flame crest, goggles down,
  flame-tipped wings), with new wait, run, roll and transformation art. Powered
  forms can hold a strike palette while a strike flies and tint each strike echo
  with its spawn-time cycle phase (`PoweredEffects.strikePalette`,
  `StrikeTrailStyle.echoPhaseSlot`). Normal TALON now stands 37 px, and every
  Solar pose keeps one gloved wing-arm per side; new
  profile-facing flight art matches his carry identity, and his flight and carry
  frames, like MICA's carried frames, share the ink outline and shading of their
  other poses; his normal sheet is despeckled, his flight, carry, victory and
  other oversized poses are redrawn to the head scale of his idle, most of his poses now
  share his idle's head and line weight instead of each drawing's own, MICA's flat poses
  and her Sonic 1 title portrait are despeckled with their scale edges kept, and every slope and
  homing-dive frame of both characters, powered forms included, is re-derived
  with a cleaner rotation. TALON's idle is now his own: he preens a flight feather,
  ruffles up and catches a loose feather instead of repeating Tails' blink and yawn.
  His victory is a two-finger salute off his goggles, and both characters' signposts
  carry one readable portrait in all three games (MICA's peace sign, TALON's salute).
  MICA keeps her idle. S1 creator
  forms play animated transformations. Joint native-pose carry redraws now
  keep MICA’s raised gloves against TALON’s shoes throughout his wingbeat,
  with native-style material contours and the complete S3K hanging sequence.
  S3K title wag sprites now own the complete glove and backing context,
  removing doubled thumbs and the cutout halo while retaining native timing.
  MICA's Sonic 1 title wag frames now share one body and change only her hand,
  so her scale edges no longer shimmer at each swap.
  TALON's S2/S3K native mapping namespaces now bind all declared poses through
  archetype-owned NFRM aliases, including S2 object tumble, S3K gravity loops,
  corkscrews, swing/grip/chain/carry and later object turns. The audit exposes
  per-ID results; native Tails remains unchanged and unknown bytes use WAIT.
  TALON ending assets now cover solo S2/Tails poses, sidekick search photos,
  goggles-down ending/SCZ/WFZ cockpit crops, a shared S3K reunion pilot and solo S3K reunion poses. Native-cell, locally paletted reel
  portraits now cover S2 CNZ and S3K Slots lead/sidekick symbols, TALON solo
  and Gilded/Solar symbols through optional candidate character presentation;
  slot rewards and other symbols remain native. MICA’s S3K title now
  adds baked jade roll-in smears and heavy radial/turn ghosts through the large
  close-ups while preserving the settling pose, ring and final portrait, and keeps a coral-pink ear, a wink owning her whole continuous eyelash group,
  short gloved finger poses with one five-digit master rotated through native wag angles and a rounded lower glove, with an unperforated silhouette over the ring. Optional per-host title mascot banks
  now supply native-selector body/hand frames and masked S3K plane art, with
  independent role palettes and native fallback; MICA and TALON supply all three
  hosts while title timing, branding and occlusion remain native. The S2 duo
  keeps MICA centre-right in the Sonic slot with a separately animated palm-facing
  thumbs-up and TALON left in the Tails slot with connected wings, no glove, and
  a three-quarter face looking at the camera through the rise and settled smile; all S1
  poses follow native geometry, and MICA's S3K bank uses baked3D shading. Native
  opaque palette clearing prevents sky holes around animated patches. S3K Competition wheel, arena selection, results panels and record icons now
  use original MICA/TALON portraits with independent palettes and native origins;
  absent portraits retain native art; failed creator loads propagate through the
  registered owner fault boundary. Intro renderer inputs are prepared during update,
  and Tornado pilot art is re-derived after rewind recreation. S2 title bodies
  now obey the native emblem masking rows through the rise without changing
  approved settled poses. Explicit solo companion cockpit banks let MICA pilot
  for solo TALON and TALON pilot for MICA; ending and SCZ/WFZ support both native
  pilot mapping families, and Tails-role ending art binds its own animation families.
  The separate final front-view cockpit now selects the companion too, using
  bounded native clear masks and independent ending-surface pattern residency. Ending
  fixes: in Sonic 2 a creator lead is drawn on the Tornado again under the level's sky
  (its playable bank no longer overwrites the level tiles, and wait/walk frames come from
  the bound sheet); in S3K every ending surface owns its pattern bank, so the rider is no
  longer doubled and the cockpit no longer corrupts through the credits; a Tails-role lead
  falls on Tails's float script and is flown by its partner from the Sonic seat; a solo
  lead can supply its partner's Sonic 2 search photos (`S2_SOLO_PHOTOS`) and the partner's
  seat on the final S3 graphics card (`S3K_SOLO_EYECATCH`); the mid-size Tornado's rider
  and cockpit head are creator surfaces (`S3K_PASSENGER` selectors 14/15,
  `S3K_MINI_TORNADO_PILOT`), and its exhaust flame is native again. TALON has his own Sonic 1
  celebration, final-card figure and island-arrival sprites. Native Competition has no character-name
  strings. S3K Competition renders MICA/TALON with
  independent native-ID miniature banks and hotspots, per-frame native fallback
  and private palettes; configured creator team members occupy their native
  archetype wheel slots while the miniature simulation stays native. His Tails archetype uses native S3K
  flight and explicitly declared S1/S2 flight; Solar doubles flap acceleration
  without Flickies. His own 282-frame sheet and palette replace the placeholder;
  generated Solar tables use white-gold plumage and flame wingtips. Shared family
  art adds ledge, hanging, tumble, air pickup, recoil, recovery and flight/swim
  variants; TALON's private flight scripts select the native pose branch and
  preserve relocated mapping indices. Airborne
  down previews targets; down+jump divebombs, while ordinary
  jump retains flight/flaps. TALON owns HUD/1-up portraits, signs, continue and save portraits,
  half-pipe and Blue Sphere body sprites independently as solo lead or follower. MICA’s
  Blue Sphere rear-view bank follows native special-stage shading, colour budgets
  and run/jump contact phases, with readable ears, face edges and scaled tail.
  Blue Sphere creator bodies share native pixel ownership before spheres and
  shadows, preserving their colours and stage fades; real stock/creator captures
  verify native mapping selections and timing.
  Dedicated final-orientation special-stage drawings keep both characters'
  highlights and asymmetric features from jumping sides. The additive candidate
  API selects explicit mirrored phases in Blue Sphere and H/V/HV phases in the
  S2 half-pipe while preserving native selectors, clocks and draw ownership.
  Missing Blue Sphere orientation drawings retain native flips. Character strike-style
  callbacks use owner fault containment, and underwater-palette and super-form
  suppliers retain their publishing owner's callback provenance.
  Both special-stage banks now reuse locked generated head/torso layers across
  upright phases, posed with native-measured hip-pivot lean, sway and bob,
  screen-space lighting, reattached limbs and separately locked curl/glint phases.
  Real 60 Hz captures verify body motion, colours, shadows and fades.
  S1 supplements spell TALON; S3K uses the longest native-cell prefix TALO;
  results retain his full name. The candidate API adds default sidekick
  selection, flight declarations and the native Tails respawn factory.
  Optional directional homing
  previews airborne homing targets, locks the reticle during strikes, and draws
  native ROM spindash/skid dust for canonical-sheet characters. A fault-bounded
  `onMovementTick()` character hook supports per-tick preview requests. Directional
  strike sheet poses follow current velocity with phase-preserving turns, normal
  facing mirrors and generic/native fallbacks. The maintained
  `examples/mica-and-talon` demo groups runtime art by surface, separates production
  records, documents its class map, and builds generated sheets only under `target/`.
  Native selector, filename, hotspot and palette-cycle tables live beside the art
  and load through one example helper; formatted Java retains gameplay and native presentation decisions.
  Its paired `micaandtalon` package keeps the same mod/character IDs. The demo plays in all three stock games with Sonic's
  single-player physics, native S2/S3K spindash (disabled in S1), character-owned
  homing (including an untargeted forward
  dash), a four-frame HOMING_DIVE pose, and Hyper-only Instagib strikes. Creator
  strike colours (`StrikeTrailStyle`) and per-form particles (`PoweredEffects`) give
  MICA a jade trail, Gilded gold glints and trail, Hyper echoes and strike flashes,
  and Solar TALON sun-ember motes and a heat trail, instead of hue-rotated blue. Its
  rerunnable original sheet has 274 frames, 52 canonical animations, slope cycles,
  a shared palette and a breathing/fidget idle. Canonical sheets preserve native
  partial-loop WAIT tails and finite hold/next endings. Shared module animation
  families bind MICA and TALON phase art at host ROM timing, using separate
  Sonic/Tails archetype vocabularies. TALON families share the approved core
  character scale, with distinct S3K yawning/stretch poses and transformation
  flash phases. The profiles supply equivalent missing
  cross-game Sonic donation scripts; 18 redundant drawings are removed without
  generating art. Ordinary art bindings keep donated animation profiles stable
  across native-scene rewind. Flight carry keeps creator leaders on their own
  carried-family sheet while native Sonic retains the ROM carry frames. MICA and TALON skip
  their idle intros after the first pass. Native object mapping bytes can
  bind semantic sheet poses; MICA supplies three native-reference hang poses for
  vines and grapples, reuses fourteen existing native mapping poses for turns, rolls, riding,
  bar release and crane release. Forty additional native-pose aliases cover early
  S3K vine swings, hollow-tree tumbles, twist front/back views, poles and bars;
  33 generated drawings and seven verified quarter-turns retain the shared palette.
  Sixty further generated object poses and three approved-art aliases close the
  remaining 63 S3K direct mappings, including gravity loops, cage entry,
  parachutes and corkscrews. Six rare/normal-transformation drawings and two TALON
  legacy poses close the requested rare scripts; tail-only TALON dummy frames
  bind blank. Complete authored tumble banks enable native rotation selection;
  partial sheets retain canonical fallbacks. Other raw poses keep named canonical
  fallbacks. The
  AIZ intro retains MICA's own art and powered palette. The 36 rotated WALK/RUN poses
  use native phase coordinates and pixel-edited contact edges; all 12 steep
  WALK/RUN hood contours are completed without changing sole support. S3K transformation
  art uses clustered gold scales and a clearer face, and the second dive shell
  has rounded scale rows. Gilded Super/Hyper forms cycle
  jade to gold and expose host settings for their gates. Optional per-form GGFP
  banks now combine normal/powered tiles once, retain exact host script timing
  and movement selection, and reconcile transformation/active rewind and art
  refresh. MICA supplies 34 generated powered base poses with deterministic
  slopes; explicit normal animation/phase aliases avoid duplicate normal PNGs,
  and Hyper shares Super geometry. S1's
  donor-free six-emerald form is explicitly mod-defined. MICA supplies HUD/name,
  act and special-stage results (including S2's Super announcement, with tally
  logic independent of ROM presentation availability), 1-up faces,
  semantic sign faces/spins/backings, special/bonus-stage player art, continue
  poses, data-select solo/team portraits and counters, thirteen ICZ snowboard
  rider frames, and endings in all three games. S1 uses eight native-timed ending
  poses; S2 retains native monochrome photos and supplies Float2 and normal/Super
  poses; S3K supplies rescue Float2/ride, reunion, transformation, tiny passengers
  and trio-eyecatch art.
  S2 photo replacements belong to the active sidekick; the first panel always
  remains native. Native art references now use the photo scene palette, S1
  continue piece palette lines and S3K transformation palette phases.
  HUD life icons and 1-up faces share her private character palette in all three
  games; save-slot life icons retain their private frontend bank.
  Private palettes preserve native stage colours, text, board/spray, companions
  and vehicles; powered ending poses use her Gilded cycle. Acceptance covers
  launch/save/rewind/disabled-owner fallback and session-owned S2 HUD/1-up art,
  with three-game headless footage
  of movement, springs, normal/powered strikes and a GHZ airborne chain. A
  [nine-part tutorial](docs/modding/guides/original-character/README.md) builds an
  original character from design to every surface, with a part 2 checkpoint mod.
  TALON is included as a playable leader and follower; this is not a released mod or full-route certification.


- **Character API on the 0.7 candidate:** canonical playable animation tables
  share host speed timing, slope cycles, explicit end actions and fallbacks across
  S1/S2/S3K. Owner-bound underwater palette suppliers complement zone-aware water
  derivation. Optional `CharacterPresentation` provides immutable indexed images,
  per-host names and supplementary glyphs, native-frame stage/screen/ending sets,
  and bounded PNG loading. Font readers inventory all three small HUD fonts and
  S3K per-zone title/results letters with pixel-level glyph coverage/composition.
  GGFP presentation sections remain pending. `SuperFormProfile` supplies per-game
  tiers, palettes, physics, animations and rewind state; scene-form operations
  support authored controllers while preserving stock ending dispatch.
  The world-session `HomingAttack` facade exposes per-call homing/Instagib,
  target-only admission, requested reticles and flight divebomb with a steep
  forward-down fallback. Mutator Lab retains its character selection and native
  air-move fallback; characters need no mutator activation.

- **Character routing and presentation:** explicitly loaded development
  characters remain available in headless native Data Select. Custom team
  archetypes use the solo Sonic route without a follower. Stock S2 Tails-alone
  results now select Miles/Tails with the native graphics-region setting.
  Data-select save life counters use the character HUD icon; miniature continue
  counters reuse its continue pose. NO SAVE refreshes custom solo/team portraits
  immediately; the Sonic+Tails+Knuckles, Sonic+Tails+Tails, Sonic+eight Tails and
  sixteen-Sonic S3K team portraits use hand-placed layouts: the leader stands in
  front with the flanking characters facing outwards, inside the save-slot rails
  and spread wider in the NO SAVE window, clear of its arrows. The S2 half-pipe ring HUD composes names from its native
  SONIC/MILES/TAILS alphabet with supplements for missing glyphs. Stock fallbacks
  and native screen/stage/ending choreography remain intact.
- **Simpler creator examples:** decoded native-level patches can add registered
  objects with engine-assigned placement identities while retaining native level
  services. Scene menus share the engine's menu theme and public drawing helpers;
  presentation-only object collections reconcile checkpoint and level changes.
  Starpost Valley uses its loaded terrain's palette claims, and Slay the Robotnik
  uses supported immutable card-type enums.

- **Two-player Competition routes in both editors:** the existing Route / Tape
  workspace now authors S2 REV01 title/menu programmes, P1/P2/joint goals and copied
  fact predicates. Isolated workers plan, replay, repair and qualify both pads;
  untouched route pairs keep their exact bytes. Locked inputs and player colours
  are shared across HUD/desktop, unrelated scenery is hidden, and observed native
  anchors use the shared BK2 splice. Provisional exports remain visibly blocked;
  engine qualification does not imply native parity. The Stageplay route planner
  behind them plans two-player goals and repairs or continues a route after a
  frozen prefix. Joint search also combines independent charge, roll and jump
  policies for the two pads, scores damage to either actor, and prunes stalled
  trials. The desktop editor's side of this lives in the separate
  OpenGGF-Editor repository.

- **Stageplay route planning:** airborne Motion legs can try a fresh jump
  press while an object holds the player, such as when leaving a pulley.

- **Recording audio recovery:** viewport recording retains the real audio lease
  when detach is refused, even after switching to silence. Stopping or restarting
  retries that lease before acquiring another, avoiding an orphaned audio tap.
  Closing the controller also ends admission permanently, so a delayed encoder
  finalizer cannot clear resources acquired by a recording started after close.
  S2 music requests now use native ROM mailbox bytes while retaining playback IDs, fixing CNZ 2P audio crashes and music priority/classification.

- **Trace clips without the original's lag frames:** `TraceCaptureTool
  --skip-lag-frames`, with `--clip frames:START:END`, leaves out the frames on
  which the recorded game could not keep up. A frame window films every row the
  original displayed, so on those rows the picture repeated and the footage
  looked as if the engine stuttered. The clip drops short counter holds on rows
  where the replay ran without gameplay. Cartridge clips require an elapsed
  VBlank. Sonic CD also drops short repeats where both counters hold. Longer
  holds such as title cards, fades, loads and pauses stay.
  The window still selects trace rows. The tool prints the output-frame to
  trace-row mapping and writes it to the capture manifest. Each omitted row
  shortens the picture and sound by one frame. The flag is off by default.

- **Wide trace captures let the act-end run-off leave the picture:** at the end
  of a Sonic 1 or Sonic 2 act the player runs right until the level's wall, which
  the ROM places 40 pixels past the right edge of its 320-pixel screen. A trace
  capture wider than 320 draws its extra width to the right of that screen, so
  the player stopped in view and ran on the spot through the results (400 wide:
  Green Hill 3 after the capsule, Emerald Hill 1 after the signpost). While the
  player crosses those last 64 pixels at the camera's right limit, the capture
  now draws from further left until the picture's right edge is the ROM
  screen's, and the player leaves it as in the original. Only the capture's
  picture moves: the replay camera, comparison, audio and 320-wide output are
  unchanged.

- **Seeded Data Select captures:** `GameplayCaptureTool --save-slots <file.json>`
  writes declared save slots through the production save manager into the
  capture's private save root before a title-first capture, and `--extra-teams`
  sets the Data Select extra team combos for that capture. The Sonic 3&K hero
  reel uses both to show custom-team saves. Title-first headless boots also run the
  donated Data Select warm-up that Engine runs before its startup mode, so a
  Sonic 1 or Sonic 2 capture with S3K donating shows the generated zone previews
  instead of S3K's placeholders.

- **Interpolated gameplay captures:** `GameplayCaptureTool --pictures-per-frame N`
  writes N evenly spaced pictures of every logic frame (N 4 is a 240 fps video), and
  `--interpolation` draws each through the live window's `display.interpolation`
  path at phase k/N of the frame. The phase comes from the picture's index, never
  a wall clock, so a capture repeats exactly; gameplay, `state.csv` and audio are
  unchanged. Without `--interpolation` the exact picture is repeated N times, so
  an interpolated and an exact capture of one input share a picture rate for
  side-by-side comparison. `pictures.csv` names each picture's frame, phase and
  the renderer's outcome (`BLENDED`, `SNAPPED`, ...). One picture per frame and
  no interpolation remain the defaults.
- [Post Two Ambush](examples/hardened-s3k/README.md) is a short trial beside
  Mushroom Hill's second checkpoint. Enable it in the Mod Manager in the
  all-mods universal JAR. Dodge two volleys, reach the exit or retry from
  the physical post. It runs with solo Sonic at 320 pixels and leaves
  save slots alone. Mods can now place registered objects and rings
  in a bounded part of a stock Sonic 2 or Sonic 3 & Knuckles act, select a
  fresh start and wait for entry art before handing control to the player.

## Frame-deadline performance

- Split object update preparation, slot execution, and fallback work into smaller JIT compilation units to reduce frame hitches during object streaming.


## Maintenance and release preparation

- The shared renderer uses the OpenGL 4.1 core and OpenGL ES 3.0 feature
  subset. Linux component pixel tests can select either API with surfaceless EGL.
  After drawing a tilemap, scene effects now restore the previous texture on
  the unit used by the second atlas page.
- Prepared the shared boot, menu, level-load, rewind and save paths for Android
  by isolating desktop runtime services and using the engine PNG codec. The
  Android package backports newer Java calls for Android 10. Each APK build
  compiles the engine afresh to exclude stale desktop classes. The engine can
  register level placements without requiring a newer Android lookup API.
- Run the live engine through a platform host for windowing, input, storage,
  ROM file selection, lifecycle and PCM output. GLFW and OpenAL remain the
  desktop implementations. The Android app runs the cartridge hub and games
  with OpenGL ES, deduplicated Android file picking (including `.chd` disc
  images), touch/gamepad/keyboard controls, AudioTrack recovery and noisy-route
  handling, zero-CPU background suspend parking, and a shrunk `release` build
  variant. Closing the engine also clears its pending restart notices so
  later settings changes in the same process cannot revive them.

- The Apple Silicon release build gives the native compiler more heap and
  time to finish. It keeps the same mod support and runs on GitHub's free
  Mac runner.
- Native downloads include `config.yaml.example`. Extracting an update
  preserves your own `config.yaml`, including your Discord preference.
  When you run the native build from another folder, it looks for
  `config.json` beside your settings and leaves the other folder alone.
- Restored the Angel Island and Hydrocity route checks on the exact release
  commit and the five menu widths for the Hydrocity arena. Private trace
  validation checks six cartridges and the USA disc. Publication now checks
  policy, tests, required builds, package notices and the published creator
  kit before creating a release.

- Sonic 3 & Knuckles run replay validates the recorded Chaos Emerald
  count against each special stage's finish, including losses and Super
  Emerald clears.
- The Sonic and Tails continuous replay uses native initialization timing
  for fresh Level loads, including routes that skip the title card.

- The Sonic and Tails continuous replay preserves native SpecialStage
  startup interrupt timing across its Chaos and Super Emerald visits.

- Sonic 2 death restarts use the native ring reset. Knuckles in Sonic 2
  restores the bank earned at the star post when preceding gameplay is present.

- Replays now report a CPU partner's different facing, pushing or
  standing state as an error even if both players' motion matches.
  Live and standalone replays also keep the lead player's routine and
  contact flags when building their diagnostic reports.

- Whole-run trace verification now advances each movie row once during the
  pre-load fade after a death.


- **No more `sun.misc.Unsafe` warning at startup.** The engine builds its 2D
  projection matrices itself and no longer depends on JOML, the maths library
  whose use of that JDK-internal API caused the warning.

- **Playable-art conversion reports bank cost without a warning label.**
  `ggfmod convert art --playable` prints `Playable art bank cost=N patterns`.
  The figure remains a VRAM budget for mod authors.

- **Wayland launches no longer log GLFW errors.** The engine skips setting the
  window icon and centring the window on Wayland, which supports neither. The
  compositor places the window and takes the icon from the `.desktop` entry
  matching the app ID.

- Local change-based smoke selects affected Java test classes within a 15-minute
  wall budget and lists any deferrals, including separate lists for cartridge
  ROM and Sonic CD disc tests. Hosted PR CI exercises only tests that can run
  without ROMs or discs. PRs merge on bounded local smoke plus hosted CI.
  Daily local smoke on develop includes cartridge ROM and disc tests and
  reports new and persistent failure identities between daily SHAs. It exits
  nonzero while failures persist. Targeted local media completion commands
  remain available.

- **Game status and object coverage.** The player guide lists the current
  attract-demo rotations and Sonic 2 debug placement. The Sonic 3 & Knuckles
  object scanner now finishes all 26 configured acts and includes Hidden
  Palace's 43 placements in the [object checklist](S3K_OBJECT_CHECKLIST.md).

- **Long gameplay sessions release old ROM work.** The hardware timing queue
  retires claimed jobs as rewind history moves past them. S3K results screens
  retain the art they need to redraw after a rewind. The scheduler reuses
  ordered job lists until queue membership changes, cutting per-frame allocation.

- Sonic 3 & Knuckles live rewind history uses about 18 MB less memory. Every
  rewind checkpoint held its own roughly 52 KB copy of the physical object-RAM
  and sprite-queue display data, although nothing between checkpoints changes
  it. Checkpoints now share one copy until the next write, a restore shares the
  copy it restored from, and restoring no longer clones the data just to check
  its size. Angel Island Act 1's 60-second history falls from about 36 MB to
  about 17 MB.

- Sonic 2 live rewind history uses about 18 MB less memory. Each rewind
  checkpoint held its own boxed copy of the title card's two plane tables,
  about 50 KB, even long after the card had gone. Checkpoints now share the
  tables until the card next writes them, and share the title-card art by
  reference. Sixty seconds of Emerald Hill 1 history fell from 22.1 MB to
  4.2 MB. Rewinding during the title card still restores it exactly.

- Sonic 3 & Knuckles live rewind history uses about 9 MB less memory. Each
  checkpoint kept its own copies of the prepared, displayed and HUD-counter
  sprite tables, about 33 KB of tile records and boxed art versions. Checkpoints
  now store the tables packed into number arrays, reuse pieces that have not
  changed since the previous checkpoint, and rebuild equal tables when rewinding.
  Sixty seconds of Angel Island 1 history fell from 35.7 MB to 26.2 MB. Packing
  and rebuilding take microseconds per checkpoint, with no change in frame times.

- Sonic 3 & Knuckles rewind checkpoints share unchanged DMA pattern bytes.
  This reduces allocation and retained history during art-heavy routes such as
  The Doomsday Zone. Rewind still captures pattern changes from other art owners.

- ICZ background loop history and indoor selection now belong to the event owner,
  so rebuilding scroll output retains the same background. Rewind captures that
  continuation together with the shared ROM shake words; ICZ objects request
  shake through the zone bridge instead of toggling the unrelated shared flag.
  Indoor restarts select the normal background routine before resize events,
  shake and rumble use the native level clock, and rewind rejects unreachable
  shake, snow-fall and intro-phase values. Unexpected failures during validated
  ICZ rewind restoration propagate instead of being logged and swallowed.

- **All-level performance sweep:** `tools/performance/level_sweep.py` plays every
  trace fixture and Sonic 3&K route movie through the frame-time probes, one at a
  time. It reports frame time, allocation, garbage collection and hitches per
  level and how far each replay got. It lists the slow frames that recur across
  runs, and it matches profiler samples, including JDK 25 method traces, to those
  frames. `compare` sets two sweeps side by side level by level, counting the
  frames over 8.33 ms and 16.67 ms that recur across runs. `RouteFrameBudgetProbe` takes a route's launch settings (`--game`,
  `--width`, `--title-card`, `--intros`, `--emeralds`, `--vint-run-count`,
  `--setup-step`, `--input-start`). `TraceBenchmarkTool --frame-log` records when
  each frame started, so a recording can be lined up with it. The trace catalogue
  now opens the Sonic 1 Scrap Brain Act 3 trace, which the ROM stores as Labyrinth
  act 4, as Scrap Brain Act 3; trace tools failed to start it before.
  `RouteFrameBudgetProbe --audio` now presents one audio frame per step, as the
  game loop does. Before, the sound driver never advanced in route runs: an
  extra-life jingle never ended, so every later sound effect was refused, and
  sound commands queued up and were applied in one burst at the next music
  change. That burst is the 17-25 ms "first sound effect" frame the first sweep
  reported in FBZ1, SOZ1, LRZ1, DEZ1 and DDZ; with audio presented those
  frames take 1-2 ms.

- **Quieter extra-life sound effects:** a sound effect requested while the
  extra-life jingle plays is still dropped, as the ROM drivers drop it, but no
  longer writes a warning to the log for each request. The admission observer
  still records the refusal.

- **Accurate FM performance:** fold the Nuked sine and exponential lookup arithmetic
  into derived tables while preserving cycle-level output. A paired six-voice
  core benchmark measured 3.9% less rendering time; this is not a gameplay FPS claim.
  The accurate core also clocks quiet stretches of cycles in runs
  (`NukedOpn2.clocks`), with identical PCM, status and snapshots: paired
  benchmarks measured 43% less time in the six-voice core and 46% less for
  S3K AIZ1 and HCZ1 music rendered end to end, once HotSpot has compiled the
  run loop. A JVM pays about three times the old per-frame cost for its first
  second of FM sound while that compile runs.

- **Draw-path caller checks:** engine renderers now pass the engine-caller
  stack check once per render host, not once per picture, frozen pattern, tile,
  bucket or frame. Sonic 1's placed rings keep their admitted draw handle instead
  of checking each ring every frame, and the sprite-table and HUD submissions
  check once. Calls from mod-loaded classes, including method references, are
  still refused. Physics reads the local-fluid flag without a stack walk. The
  Lava Reef 1 allocation profile put about 30% of the game's per-frame
  allocation in these walks; this is not a frame-rate claim.

- **Steady per-frame allocation:** native sprite drawing keeps one scratch
  stencil image per GL context instead of creating and deleting a renderbuffer
  and framebuffer every frame. The widescreen bounds-mask fade shares identical
  opacity rows between frames instead of copying seven rows a frame; each state
  still has its own unchangeable copy. Sprite-table assembly looks up each
  queued object slot once per pass instead of scanning every object per slot,
  and skips that scan for empty slots that hold no attracted ring. The HUD time
  text, the scroll arrays passed to the renderer, unchanged H-scroll uploads and
  the per-tile sprite replay callback no longer allocate or upload every frame.
  Which object owns a slot, and so the order in which objects run, is unchanged.
  Across Sonic 1 Green Hill 1 and Spring Yard 1, Sonic 2 Emerald Hill 1 and
  Sonic 3&K Angel Island trace replays, median allocation per frame fell from
  108-148 KB to 70-111 KB (25-37% less), so young collections run less often.

- **Sonic 3&K level load and respawn cost:** every Sonic 3&K level load, including
  each death respawn, read the spring mapping tables using a frame count taken
  from their first offset word. That word points past the neighbouring table,
  so each load decoded about 646,000 meaningless sprite pieces that no spring
  ever drew. The spring entries now read their own 11 frames; the frames that
  are drawn are unchanged. Player sprite renderers also digest their art one
  tile at a time instead of one pixel at a time, with the same result. In a
  headless Lava Reef 1 measurement a respawn now allocates 8.8 MB instead of
  65.6 MB and takes about 10-15 ms instead of 21-28 ms once warm; the first load
  allocates about 103 MB instead of 160 MB.

- **Load, act-transition and menu load cost:** five Sonic 2 sprite tables
  (springs, breathing bubbles, the Grabber's string, Grounder and its rocks)
  and the Sonic 3&K Gumball bonus springs took their frame count from a first
  offset word that points past the table, so loading them decoded up to about
  a million meaningless sprite pieces (about 40 MB for the Grabber string
  alone). They now read the number of frames the disassembly lists; the frames
  that are drawn are unchanged. Kosinski Moduled art now decompresses straight
  from the ROM instead of from a copied 64 KB-256 KB window, and the title
  card, title screen, continue screen, character font and Sonic 3&K data
  select no longer copy everything from the art to the end of the ROM before
  decompressing it. Pattern decoding reuses one tile buffer, and ROM reads use
  the ROM's in-memory copy instead of a locked file read. In headless
  measurements a Sonic 3&K seamless act transition allocates about 3.1-4.1 MB
  instead of 3.9-5.1 MB (FBZ 6.8 MB instead of 7.6 MB), a respawn reload about
  1.5-2.5 MB less, a Sonic 2 CPZ or ARZ respawn about 3 MB instead of
  11-12 MB, the Sonic 3&K data select load 1 MB instead of 24 MB and a title
  card's art 0.1 MB instead of 36 MB.

- **Sprite presentation performance:** the native SAT post-pass evaluates each
  scanline from primitive per-entry arrays and only over lines that sprites cover.
  SAT ingress, mask clipping, sprite preparation, native tile drawing and the
  widescreen bounds-mask fade no longer build intermediate entries, per-tile
  lambdas, list copies or per-frame working arrays. Output is unchanged; this is
  not yet a measured gameplay FPS claim.

- **Engine quality and contributions:** the README and contributor entry point now
  acknowledge maintainability weaknesses and invite focused improvements to object
  lifetime, collision contact, rewind reconstruction, trace diagnosis and navigation.

- **Contributor readability:** live objects, slots and stable identities share
  population storage; actor reconstruction and contact memory have separate owners
  behind the existing runtime entry points. Mutable contact memory is package-private
  beside its collision controller, distinct from the immutable saved contact state.
  Retiring multipart solids expires
  owned contact bits and frame history without releasing player state. Contact
  restore discards uncaptured future observations. Sole spawn-keyed dynamic solids
  now expire contact bits without clearing surviving shared owners. Constructor-child
  rewind adoption uses captured parent families, preserving interleaved structural
  links. Routine-spawned Clamer springs, Orbinaut satellites and Shellcracker claws
  share exact captured-parent lookup in the admitted population; legacy and unknown
  families retain their existing proximity lookup. Detached claws preserve their
  independent falling state after parent retirement. Restoring captured placed
  actors publishes their saved membership before child reconstruction, retaining
  authored families even when fresh scene admission is closed. Independent children can
  recreate when a parent defers to player refresh, and CNZ defeat candidates retain
  their ship family. Generic recreation installs
  construction services centrally; supported exact-spawn recipes rebuild once,
  avoiding discarded constructor graphs while preserving custom hooks and the
  fallback for declarations without that constructor. Destroyed
  object paths share unload and retirement phases within their existing schedules.
  Ordinary family/reference/coverage guidance points to the actual owners.
  Compact and scalar subclass fields share hierarchy ownership; diagnostic tools
  check actual capture membership and distinguish structural handles from dropped
  state. Mantis declares its captured parent/child references on their fields;
  the exact-policy guard rejects duplicate central ownership, and scalar fallback
  still reports links it omits.
  Production badnik and contact witnesses, shared coarse-X arithmetic with
  explicit native/wider bounds, and
  a typed rewind HUD frame make contribution paths easier to follow. HCZ owns
  its completed screen/collision publication and all three shake words in one
  validated rewind payload; objects consume the preceding publication and
  rendering only projects it. Launch Base uses the same event-owned shake words;
  its cloud and Death Egg deformation continuation rewinds with the publication,
  renderer rebuilds retain timed shake, and ship/cameo reads use LBZ’s native flag
  rather than a boolean retained by another zone. Its in-play act transition retains
  the background publication and cloud longword; shake/waves use the level clock,
  final fall retains shake words, and invalid rewind payloads are rejected before
  manager state changes. Early directed-load scroll has an immutable pre-ScreenInit
  phase; unexpected validated-restore failures propagate to their caller.
  The seamless reload retains HCZ1 deformation,
  and the geyser begins shaking on its native first dispatch. CNZ suppresses
  screen shake after player death without consuming its countdown, and HPZ,
  LRZ, SSZ, SOZ and the DEZ final arena likewise stop it from the moment a
  drowning or restarting player reaches the native death routine; SOZ uses
  the shared native shake owner as a refactor with no gameplay behaviour change,
  preserving its contiguous-table reads and rewind continuation. MGZ likewise
  owns shake, cloud phase and collision publication; drawing or rebuilding its
  scroll output cannot advance gameplay, and rewind restores the composed state,
  including the first MGZ2 rising-floor publication. Finished late loads do not
  replay the rise object's crash or camera lock. Collapse arms its countdown
  before the same frame's background shake setup. The end boss keeps its native
  setup/underflow waits and draws throughout the Sonic encounter’s initial wait;
  its allocated rescue controller runs in slot order
  with the first countdown tick on setup. Scene
  presentation spells out capture, restoration and failure cleanup in operation
  order, and pixel-oracle failures retain the rendering mode and captured frame.
  Failed trace replays print their exact test/report/triage route; triage reads
  compressed fixture auxiliaries, preserves pre-trace evidence and distinguishes
  incomplete or unknown completion from a completed comparison. Retained raw-field
  diagnostics follow that storage and are exercised on successful test paths.

- **Trace replay diagnosis:** standalone replay method entry retires verified
  prior evidence for the same invocation and scope before loading the fixture.
  Replay stopping, release assertions and publication share the verification
  scope resolved before fixture assembly, and triage selects its first
  divergence, bootstrap and evidence window from that saved scope while keeping
  global counts. Triage reports missing auxiliary references and absent
  comparison coverage without changing the published gate or mismatch totals.
  Completion metadata has one report-owned value and a strict codec. Reports
  keep carried-entry provenance and disagreements, and list retained per-frame
  result fields, separate from completion. Replay guidance routes segment
  diagnosis through the correct lane, movie and report owners.
  The attempt-report tests reuse the fixture resolver's override property name,
  preserving the guard that keeps the property literal confined to the resolver
  and its direct test.
  The legacy Lava Reef and Death Egg entry replays now select the cartridge's
  observed startup branches, including the LRZ3 title skip and the Death Egg 1
  start-table camera.

- **Fresh-level admission:** named phases expose title completion, initial
  boundary publication and player assembly while preserving their existing
  timing, pause and failure behavior. Creator-controlled native destinations
  now finish their normal title and player assembly before admitting gameplay,
  sharing the ordinary host's native title iteration. HOLD and explicit
  presentation omission remain separate choices. In-level modal overlays remain
  visible above a controlled native title in both live and captured frames.

- **Scripted website hero reels:** `tools/media/hero_reels.py` regenerates
  the Sonic 1, Sonic 2 and Sonic 3&K title-card reels from the current engine
  with one command. It replaces the hand-cut 0.6 Resolve edits. Each game's shot
  list is a committed manifest. Each shot replays a committed trace fixture or
  BK2 headlessly, and shots are joined with hard cuts. The build fails on a
  missing ROM, a short, black or frozen shot, or a death inside a shot. It
  writes a poster, a contact sheet and provenance (engine commit, manifest hash,
  frame ranges) beside each reel. The reels keep the 0.6 cut's feature beats as
  well as its zones: live rewind undoing a hit or a fall, sidekick chains (ten
  Sonics in Scrap Brain, a crowd at the Emerald Hill 2 boss), borrowed art and
  Super Sonic in Sonic 1 and Sonic 3&K, Sonic 3&K's Super Sonic in Sonic 2
  with Knuckles following, Knuckles climbing a Hill Top cliff in Sonic 2, Sonic 1
  rolling under the Flying Battery elevator, a Casino Night jackpot,
  custom-team Data Select saves, and every Sonic 3&K zone with its bonus
  and special stages. Shots sit inside their acts, and Super Sonic transforms
  only once the replay has collected 50 rings. Knuckles in Sonic 2 shots read the
  verified lock-on dump, so the HUD shows the chip's own art and colours. The reels render without native
  sprite dropout, as normal play does: `TraceCaptureTool --no-sprite-limits` turns
  off the per-line limits that trace captures otherwise keep for ROM image
  comparison. `GameplayCaptureTool --rewind FRAME:LENGTH`
  holds the live rewind key over a window and draws the rewind plate,
  `--timer FRAMES` sets the level timer a positioned start carried in,
  `--emeralds` also takes Sonic 1 and Sonic 2's six emeralds, and
  `--title-screen` now accepts `--donor`, since boot activates the donor before
  the title. `GameplayInputBranchTool` takes `--input-start`, `--resume`,
  `--resume-from` and `--skip-rows`, so a shot's input can be derived from a
  level inside a complete-run movie, with one change and the recording's own
  rows after it.

- **Trace coverage and canonical fixtures:** independent strict replay covers all
  163 segments of the Knuckles super-emerald, Mega, Sonic+Tails and KiS2 chains,
  plus six previously untested standalone slices. Existing canonical identities
  replace 30 duplicate fixture directories. The S1 complete-emerald chain now
  records native PLC readiness and real ending/credits initialization timing,
  clearing its four queue frontiers and terminal art frontier. Ending loads
  resume actual ROM-backed work; credits use their native wait and fade loops.
  Generic ending callers retain their gameplay order, and failed initialization
  preserves the original error while cleaning up its owned continuation.
  The KiS2 complete-emerald chain records native level-load initialization
  timing for its 28 level entries after the cold load. Hill Top's tile decode
  includes LoadZoneTiles' chunk-patch decompression alongside the primary one.
  Recorded physics, auxiliary observations and movie input are preserved exactly.
  The LRZ title owner submits its three enemy archives in native order,
  preventing a later results-art FIFO overflow. AIZ2 art preparation preserves
  Knuckles' terrain-only branch; Sonic/Tails also submit the battleship object
  art. The boss-glide continuation remains open pending the Knuckles SOZ route.
  Existing animation and route frontiers remain visible, including
  the fresh sanctuary's intermediate load state; its routine comparison does
  not establish player dispatch.
  Special-stage entry honors the recorded team and uses the resolved module's
  provider, including its lock-on art and DPLCs. The single entry-state import
  consumes S2-family manifest destination rings.
  Fresh KiS2 campaign entries record the ROM's placement branch so replay
  fills the player-history buffer before the initial terrain probe.
  S2 and KiS2 Tornado starts replay the locked title passes from native
  placement. Sky Chase initializes the Tornado's velocity
  before the first object pass, and Wing Fortress moves the plane on the
  last tick of its opening countdown.

  S2 and KiS2 checkpoint returns and Tornado starts replay the locked title
  passes from native placement. Stock checkpoint returns clear the ring
  bank before a pickup during those passes. Sky Chase initializes the
  Tornado's velocity before the first object pass, and Wing Fortress moves
  the plane on the last tick of its opening countdown.

- **Test suite overhaul, translation gap warnings, and Linux `agent-run` tooling:**
  trimmed redundant per-object mock/reflection, heavy soak, and generated per-segment
  trace classes across the test suite (~59% fewer test files, ~60% fewer lines) while
  preserving regression coverage across all subsystems, structural guards (`-Pguards`),
  and canonical clean-boot trace accuracy proofs. Shared ArchUnit class-graph caching
  and excluding the 689 MiB `traces/` directory from `<testResources>` cut cold
  test-compile and guard runtimes sharply. `TraceData` now defers parsing high-volume
  diagnostic-only aux events until a divergence or diagnostic getter needs them, cutting
  complete-run memory footprint so trace chains run at `-Xmx2g` and parallelize cleanly;
  a single parameterized `TestTraceSegmentLocalizer` (`-Ptrace-segment`) replaces 334
  per-segment/slice debug classes, and an opt-in full-fleet torture suite
  (`--suite trace-torture` / `-Ptrace-torture`, `TestTraceFleetTorture` +
  `tools/testing/summarize_trace_torture.py`) replays every committed chain and
  standalone fixture (442 fixtures / 3.31M frames) with a compared-frame ledger. Added non-blocking UI translation gap warnings
  (`tools/i18n/catalogs.py warn-gaps`) to CI, consolidated Linux CI into a single
  compile-once workflow under `surfaceless-egl`, and replaced the custom category/queue
  machinery with a lean Linux `agent-run` wrapper in `tools/testing/maven_queue.py`.
  Also fixed pre-existing headless palette upload (`PaletteTextureOwner`) and main-leader
  sprite lookup (`SpriteManagerInternalAccess`) test-isolation bugs.
