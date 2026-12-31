# OpenGGF 0.8.prerelease — Development changelog

Unreleased. Changes on `develop` since [0.8.20261230](CHANGELOG.0.8.md). Add entries
under the matching area heading; see the
[documentation policy](docs/guide/contributing/documentation-policy.md#release-note-destination).

## Editor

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

- In [Robotnik’s Mansion](examples/robotniks-mansion/README.md), dust
  drifts through the moonlight. Turn the torch away and the specks keep
  glowing as they float past. In the cloakroom, watch where the hat
  lands. There’s a way to catch Swoosh in two pulls. You can try it
  again from his sticker. All eight guests now have three challenges
  each. Take souvenirs to the kitchen to try four new fittings, choose
  which room to visit first upstairs and follow the clues to a new
  ending. **After hours** adds **Hide and Seek** and **The Long Night**.
  Your earlier mansion saves still work.

- In **Chaos Mode**, tapping the title menu now picks the option you touched.
  You can change settings with the arrows, drag either effect list to scroll
  and tap **Done** to finish a search. These controls work with a mouse too.
  Thanks to Jayden for reporting this!
- In **Tractor Factor**, you can now use nitro to smash through the spinning
  spikes in **Green Hill** and the sliding spikes in **Oil Ocean** without
  crashing the game. Thanks to Amar Aliji for reporting the Green Hill crash!
- **Putt Putt Paradise**'s title menu no longer makes a drawing call that some
  graphics drivers reject. The leftover error could crash the game as a hole
  started. Clicking away from a mod's screen could leave a similar error. An
  earlier error is now logged and no longer stops the game as a level starts,
  and crash reports name your graphics card. Tiles drawn right after a rectangle
  or a full-screen effect no longer go missing. Thanks to Wafi for reporting this!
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

## Multiplayer

## Playback

## Routes and Stageplay
