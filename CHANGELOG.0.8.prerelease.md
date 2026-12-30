# OpenGGF 0.8.prerelease — Development changelog

Unreleased. Changes on `develop` since [0.8.20261229.1](CHANGELOG.0.8.md). Add entries
under the matching area heading; see the
[documentation policy](docs/guide/contributing/documentation-policy.md#release-note-destination).

## Editor

- **Route paths** take less memory to draw on long replays. The editor skips stretches outside
  the level view and draws the rest in small batches, even when the whole route fits on screen.
- In the **route tape editor**, you still need to replay after changing native anchors.
  Scanning for objects after redoing an anchor change could let you export a BK2 using an earlier replay.

## Gameplay and presentation

- In **Sonic 1**, the fans in **Star Light** now blow your partners along too.
  The conveyor belts in **Scrap Brain Act 2** carry them as well.
  Thanks to Wafi for reporting the fans!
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
  Time Attack and online races keep the previous behaviour for all three fixes.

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
  use the Super Peel-Out. Thanks to HunterG-g7u for reporting it!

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

- In [Robotnik’s Mansion](examples/robotniks-mansion/README.md), Sonic and
  Tails arrive together. Dodge the flying furniture while Tails builds a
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

- Thanks to Jayden for reporting a **Sonic 2** crash in two-player Emerald Hill
  and a white screen in **Sonic 3** Competition. Both reports are still open.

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
