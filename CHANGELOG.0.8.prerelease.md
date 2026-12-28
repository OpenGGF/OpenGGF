# OpenGGF 0.8.prerelease — Development changelog

Unreleased. Changes on `develop` since [0.8.20261228.1](CHANGELOG.0.8.md). Add entries
under the matching area heading; see the
[documentation policy](docs/guide/contributing/documentation-policy.md#release-note-destination).

## Gameplay and presentation

- **Sonic CD’s E key** now gives you all seven Time Stones when Debug tools
  are on. They count just like stones you’ve won: good futures, the good
  ending and Super Sonic if you’ve borrowed a character who can transform.
  It used to do nothing you could see or hear. Thanks to sonic52471 for the
  report.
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
- **Sandopolis** now plays the golem’s music when invincibility wears
  off during the fight. The same goes for Super Sonic running out of
  rings. Borrowed Super forms in Sonic 1 and Sonic CD leave the boss
  music playing too. Thanks to MILES for the report!
- **The OpenGGF logo** on the games shelf now flaps its little wings as it
  flies through space. Look out for the golden Super O and the even rarer
  Hyper O, which changes colour and leaves an afterimage.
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

- **Eggman’s Sky** and **Starpost Valley** can now start with a Sonic 3 &
  Knuckles ROM that has the original artwork but differs elsewhere. The same
  fix brings back missing pictures in **Slay the Robotnik** and **Flappy
  Tails**, restores Chaos Mode’s side games and lets Starfall Frontier,
  Robotnik Tower Defense and Hello Scene start. Thanks to Kofun and MILES.

- **Slay the Robotnik 0.1.4** puts Eggman back in the cockpit of Flame
  Craft, Screw Mobile, Beam Rocket and Big Arm. Some copies of Sonic 3 &
  Knuckles showed the machines without their pilot. Thanks, MILES!
- **Eggman’s Sky** no longer prints the controls over the objective box
  after you land. In languages with taller letters the two take turns. This
  is version 0.1.3, which you can get from Discover.

## Android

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
