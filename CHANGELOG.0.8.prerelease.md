# OpenGGF 0.8.prerelease — Development changelog

Unreleased. Changes on `develop` since [0.8.20261228.1](CHANGELOG.0.8.md). Add entries
under the matching area heading; see the
[documentation policy](docs/guide/contributing/documentation-policy.md#release-note-destination).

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

- **The all-mods JAR** has retired. `OpenGGF-universal.jar` has Time Attack,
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
  the mod off.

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
  took time and which cores and speeds Android let us see. The countdown
  no longer adds work to each picture. You’ll still see a message when
  the report is ready. They also separate time spent waiting for the screen
  from time spent waiting for the next update. Thanks to Ralsei peluche for the tablet reports!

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
