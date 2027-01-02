# OpenGGF 0.8.prerelease — Development changelog

Unreleased. Changes on `develop` since [0.8.20270102](CHANGELOG.0.8.md). Add entries
under the matching area heading; see the
[documentation policy](docs/guide/contributing/documentation-policy.md#release-note-destination).

## Editor

## Gameplay and presentation

- Characters borrowed from **Sonic 2** no longer get stuck in mid-air when
  they jump at the end of an act with enough rings and emeralds to turn
  Super. Thanks to SuperSpongy for reporting this!

- In native widescreen, Scrap Brain's spiked balls now keep swinging on their
  chains at the edges of the screen. Other Sonic 1 swings, spike chains,
  spike poles, Orbinauts and Caterkillers keep their parts too, as do the
  swinging platforms in Sandopolis. Thanks to Raiscan for spotting this.

- Starting **Ice Cap 2** in Edge widescreen now shows the same bright sky
  and mountains as the original. You still get the darker colours when
  you arrive from Act 1.

- In Native widescreen, strips of ice wall no longer cover the mountains
  while Sonic snowboards down **Ice Cap 1**. Thanks to Ralsei peluche for
  reporting this! We also fixed a black gap behind the capsule after the
  **Sandopolis 2** boss.

- **Boss Rush:** you can no longer walk back into the level before a fight starts, on your first
  try or after losing a life. If you drop into the cave before Angel Island 1, through the
  collapsing bridge before Sky Sanctuary 2, or into the pit before Knuckles' Marble Garden 2
  fight, you start the approach again without losing anything.
  Mushroom Hill's first fight also starts with the camera already on you.
  Thanks to Enixoy for reporting it!
- The pipe under Eggman’s ship in **Star Light** now flashes with the ship when
  you hit it. Thanks to Amar Aliji for spotting the black patch! We also corrected
  the colours of Spring Yard’s spike, Final Zone’s plasma balls and boss effects
  in Angel Island, Hydrocity and Launch Base.
- **Heroes mode:** your shield now always stays with the character you control, even if you
  switch before it leaves the monitor. It used to get stuck on a teammate. Other items still
  rising when you switch go to you as well. Thanks to SYM for reporting this!
- In widescreen, the picture now scrolls smoothly into **Death Egg 2**'s boss
  room as you run in, and stays with you if you turn back. It used to jump there
  in one frame. With widescreen drawing set to Native, this works in every boss
  room that locks the picture, in all four games.
- In Edge widescreen, restarting from a star post after losing a life in a boss
  room puts the picture back on you in **Death Egg 2**, **Sky Sanctuary** and the
  **Lava Reef** boss act. In Death Egg 2 you could end up under the floor.
- In Edge widescreen, the ground and lava rise in both **Hill Top** acts.
  The floor appears in time in **Spring Yard 3** and **Scrap Brain 2**.
  You can get past the tower in **Launch Base 1** and take the spring to
  Final Zone in **Scrap Brain 3**. Knuckles and Eggman turn up in
  **Hydrocity 2**, **Carnival Night 2** and **Flying Battery 2**, and the
  last star post in Flying Battery restores the scenery when you restart.
- **Widescreen starts in Boss Rush:** in very wide Edge pictures you can run straight at
  **Spring Yard**, **Flying Battery**'s Laser or **Hydrocity 2** and the fight starts.
  Spring Yard's floor used to come too late, and the others could be run right past.
  The log bridges in **Angel Island** are also there at 800 wide, in Boss Rush and
  ordinary play. The sky beside the Laser no longer fills with scrambled
  graphics in wider Edge pictures.
- **Solid ground before the bar in Boss Rush:** stopping just left of the bar
  and jumping no longer drops you through the floor before Angel Island 1 or 2.
  Other entrances with solid ground underneath now catch fast falls too. Thanks
  to Enixoy for the report.
- **Boss rooms stay put in Boss Rush:** after a win, the room's walls, floor and
  machinery stay where they were until you've run past them, and explosions play
  out. Before, parts of the room vanished in one go, such as Eggman's machine and
  the pillars in Final Zone and the floor blocks in Spring Yard. Lava Reef's lava
  cools to dark rock when you win, as it does in the original game, and you then
  run on through the level itself: along the crystal corridor after **Lava Reef
  2**, and over the cooled lava into the blue crystal cave after **Lava Reef 1**.
  In very wide Native pictures, the view no longer stops and lurches on the way
  out of **Emerald Hill**, **Chemical Plant** and **Aquatic Ruin**.
  Thanks to Enixoy for the report.
- **Star Light in Boss Rush** no longer ends the run with an error after you beat
  its boss in 32:9 widescreen.
- In **Sonic 3 & Knuckles**, Sonic borrowed from **Sonic 1**, **Sonic 2** or
  **Sonic CD** now hangs from Tails’ hands instead of walking in mid-air.
  Thanks to SuperSpongy for spotting this!
- In **Heroes mode**, you can change character again as soon as a **Sonic 2** boss
  or Spring Yard’s boss in **Sonic 1** is beaten. Thanks to SYM for reporting this!
- In native widescreen, the game uses less temporary memory at the start of a
  level when it prepares objects at the sides of the screen. Thanks to Ralsei
  peluche for testing on the Galaxy Tab A7 Lite!
- Sonic and Tails no longer stop too early at the top of a fast loop in
  Chemical Plant. They can still lose their speed further round, just as in
  the original. The same fix applies to Sonic 1. Time Attack, races, Boss Rush,
  mod scenes and OpenGGF recordings keep the earlier behaviour for now.
  Thanks to SYM for reporting this (#1991).
- Fixed Sonic CD’s shield flashing the wrong pictures and the invincibility
  stars flickering out. Both now stay in front of the scenery on the near
  path in Metallic Madness. Thanks to SYM for reporting both glitches!
- Sonic 1’s invincibility stars now leave the original gaps in the trail
  behind Sonic. Four-picture star replacements from 0.7 still work.
- Ordinary shields now turn with the player. In Sonic 1 and Sonic CD, the
  invincibility stars turn too.
- In Sonic 1, Sonic CD and Sonic 3 & Knuckles, picking up invincibility
  no longer freezes a teammate’s stars.
- When the leader dies, Sonic and other partners who can't fly now slow down
  or land, and stand still on paused platforms and bridges. They leave rings
  and enemies alone until play resumes. Thanks to SYM for reporting this (#1976).
- **Sonic CD** plays the level music again when the Speed Shoes wear off.
  Thanks to SYM for reporting this!
- **Sonic CD's rolling sound** stops when you stop rolling, even with moves
  from another game. Thanks to SYM for reporting this!

- **Sonic CD:** opening a Special Stage with the debug key and letting it run out of time
  now takes you back to the level. It used to stop the game.
- In widescreen, Sonic CD monitors now show the right item at the edge of the
  screen instead of briefly showing a 1-up. Thanks to SYM for reporting this!
- **Heroes mode:** the lives counter in Sonic 1 and Sonic CD now shows the character you
  control, as it already did in Sonic 2 and Sonic 3 & Knuckles. Mod and Character Workshop
  characters with their own icon show it too. A borrowed character you start as now has
  their own game's icon from the beginning. Thanks to SYM for reporting this!

## Mods

- You can now use **Stageplay Demo** and **Sonic Air Dash & Boost** together
  in Sonic 2. Once the opening scene finishes, you can dash and boost as usual.
  If two mods need sole control, the games menu names both and leaves your
  choices alone. Thanks to Amar Aliji for reporting this (#2007)!
- **Infinite Sonic** does less work on every picture and pauses for less time when it
  lays out the next stretch of ground. We're still looking into the lag some of you
  see on Windows (#1533). Thanks to Amar Aliji, MILES, Flowery and Wafi for the reports!

## Setup

## Android

- **Sonic CD** now draws the scrolling scenery in Special Stages in fewer
  passes on tablets. Thanks to Ralsei peluche for testing on the Galaxy Tab A7 Lite!

## Multiplayer

## Playback

## Routes and Stageplay

- Live **Stageplay** scenes run more smoothly, and the pause before Stageplay
  Demo’s opening scene is shorter. Thanks to Amar Aliji for reporting the
  slowdown!
