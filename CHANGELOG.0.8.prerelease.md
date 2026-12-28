# OpenGGF 0.8.prerelease — Development changelog

Unreleased. Changes on `develop` since [0.8.20261227.1](CHANGELOG.0.8.md). Add entries
under the matching area heading; see the
[documentation policy](docs/guide/contributing/documentation-policy.md#release-note-destination).

## Gameplay and presentation

- **Wing Fortress in Sonic 2** can be finished with Tails using his Sonic 3
  & Knuckles moves. He could start flying during the automatic jump, miss
  the plane and fall to his death. Thanks to MILES for the video.

- **Heroes mode in Sonic 2** now shows the leader on the lives counter,
  signpost, act results and Continue icons. Knuckles stays on the sign when
  the results appear, even with sprite limits on. If you take Tails into Sky
  Chase, Sonic flies the plane so you don’t see two Tails. Thanks to MILES
  for reporting these.

- **Sky Chase and Wing Fortress** now show the pilot’s full animation in
  Sonic 2. Only the tips of Sonic’s ears and quills showed when Tails rode
  on the wing, and Tails sat motionless when he flew the plane. Borrowing
  Sonic from Sonic CD no longer crashes the game when Tails pilots.

- **Aquatic Ruin** now shows the bushes Sonic and his teammates run
  behind. Parts of the team could disappear into bare brickwork, and
  the same bushes kept repeating along the level. The leaves also keep
  their place after a checkpoint or rewind and as you enter Aquatic Ruin
  in Boss Rush. Thanks to MILES for the report.

- **Sonic 2** shows Eggman in the Oil Ocean submarine again and changes
  his expression as he escapes Emerald Hill. Casino Night bumpers and
  bonus blocks bounce the teammate who touched them, even with several
  followers. Thanks to MILES for reporting these.

- **Teams with several followers** stay together when you finish an act
  on the move. Extra followers could keep running through the results,
  get left behind or start the next act walking the wrong way. Thanks
  to MILES for reporting this.

- **Super Sonic** uses Sonic 2's Super poses and all four gold shades
  when you pair his Sonic 2 sprites with Sonic 3 & Knuckles moves in
  either game. This also fixes the blue around his eyes in Casino Night.
  Thanks to MILES for spotting it. Sonic 1 and Sonic CD have no Super
  poses of their own, but all four shades of blue now change colour.
- **Heroes mode** gives Tails his Super speed and colours with the seven
  Chaos Emeralds in Sonic 3 & Knuckles. His four Flickies join him with
  the Super Emeralds. The team spends one ring a second, even when you
  switch leaders. Thanks to MILES for both reports.

- **Hub music** now loops the Special Stage in Sonic 1, Options in Sonic 2,
  Data Select in Sonic 3 & Knuckles and D.A. Garden in Sonic CD. Data Select
  follows your soundtrack choice in Game Setup.
- **Switching games** no longer leaves an unused sound output open if the
  first frame plays before the speakers are ready.
- **Paused mods** keep their name on the hub card and when you’re asked
  whether to end the game.

- **Boss Rush on Android** no longer crashes when you start a custom order.

- **Hub music on Android** now plays when you turn it on in Settings.
  It comes back when you return to OpenGGF from another app. If you unplug
  your headphones, the music stops until you select another game or launch one.

- **The OpenGGF logo** spins into life on the games shelf. Leave it for
  a minute and the O and F fly through space, with the F’s tails spinning
  like a propeller. Pressing Start wakes the shelf without launching a game.
  Turn off **Hub screensaver** under **Settings → Display → Picture**.

- **Sonic 1 and Sonic 2 save slots** now open the act you reached, not the
  one you just finished. This also covers Scrap Brain's fall into act 3,
  the way up to Final Zone, giant ring special stages, the Tornado
  flights and custom campaigns. A slot saved before this update still
  opens one act early, so you replay that act once.
- **Sonic 3 & Knuckles** keeps the lift and its pole intact when you play
  straight through to Launch Base Act 2 in widescreen. Knuckles no longer
  reappears at the edge of the screen after he falls. Tails and other
  partners now fall when the ledge beside the Egg Mobile disappears.
  Eggman also loses his dazed look when he flies away at the end of
  Mushroom Hill. Thanks to MILES for the reports.

- **Sonic 3 & Knuckles** no longer closes near the end of Angel Island act 1
  when rewind is on. This hit the Windows, Linux and Mac downloads, and
  Hydrocity's breakable bars and hand launchers and the Ice Cap mini-boss
  had the same fault.
- **Super Tails** can now call his four Flickies in Sonic 1 and Sonic 2
  without crashing the game. Hyper Sonic’s stars also appear in both games.
- **Tails** has his two tails again when Sonic 2 borrows him from
  Sonic 3 & Knuckles.
- **Marble Zone** in Sonic 1 now has upright flames that spread over the
  platform in the boss fight. The nozzle under Eggman’s ship flashes white
  with the rest of it when you hit him. Both fixes also apply in Boss Rush.
- **A borrowed Sonic** keeps his own colours after Angel Island's plane intro.
  Sonic 1's Sonic with Sonic 3 & Knuckles moves used to come out of it
  slightly paler.
- **Heroes mode** draws the lives icon in the right colours when you switch to
  a character from another game. Borrowed Tails had a red face in Sonic 2.

- **The startup notice** waits five seconds only once a day. After your
  first visit, tick **Don't show again** and continue to skip it on future
  launches. You can turn it back on in Settings.
- **Android** prepares the games' code while it installs OpenGGF, so slower
  phones and tablets run them faster from the first minute. Android 15 and
  later do this by themselves. On Android 10 to 14, OpenGGF offers to install
  itself again once. If you choose **Not now**, you can find it later under
  **Advanced → Speed up this device**.
- **Angel Island's plane intro** draws the level correctly when you play as
  MICA, as MICA and TALON, or as another mod character who plays like Sonic.
  Their sprites used to replace the scenery with garbled tiles.
- **Hold View** (Back, Share or Select) on any controller for one second
  to return to the games shelf, just like holding Escape. Pressing another
  button, pulling a trigger or moving either stick past halfway on that pad
  cancels the hold.
- **Linux on Wayland** now opens the game window when you start with
  borderless or exclusive fullscreen saved.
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
- **Boss Rush** keeps the floor under you if you reach the Casino Night
  capsule before Eggman leaves. You can also Spin Dash and jump between
  fights without getting stuck on an endless stretch of floor.
  In Sonic 1 the grass in Marble Zone and the bridge in Scrap Brain stay
  in view as you run on. You can reach the next fight in both zones at 32:9.
  The animal capsule no longer flashes up as a custom run fades to the results.
- **Sonic CD** keeps the time travel tunnel centred behind Sonic and fills
  the whole screen in widescreen, going both to the past and to the future.
- **Time Attack and Boss Rush** save new settings and custom routes separately
  if the original file is damaged or too large to read. Your next edit can
  replace a damaged recovery file without touching the original. Removing
  the original keeps your recovered settings and routes available.
- **Sonic CD Metallic Madness act 3:** the opening boss doors clear the pipes
  from the arena wall again, as they do in the original. The pipes used to stay
  drawn in front of the fight. In widescreen the doors clear the whole visible
  arena.
- **Sonic 1** now shows Tails’ face and name on the lives counter when
  you play as Tails from Sonic 2 or Sonic 3 & Knuckles.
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
  below 20 seconds again after you break the first one.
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
- **Fullscreen startup** now shows the game window with exclusive fullscreen
  saved on macOS and Wayland. This also fixes borderless startup on Wayland.
- **Palmtree Panic** no longer shows a strip of bare background past the end
  of the level on wide screens.
- **Sonic CD** can rewind while the big door opens in Tidal Tempest 2
  without crashing. The floor door in Palmtree Panic 2 closes on the
  same frame after a rewind.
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
- **Eggman’s Sky** now tells you which Sonic 3 & Knuckles files you need
  if it can’t load Eggman and the Egg Mobile. You could previously start
  an expedition with a grey box for a ship.
  Thanks to Jouyoku "Kofun" Metaxas for reporting this.
- **Tractor Factor** keeps the tractor on the finish sign until the screen
  fades to black. The tractor turns through the bends on the IceCap
  snowboard run. The fuel gauge fades back in with the level after a crash.
  Other mods that run an act get the same fades for custom player
  sprites, signposts and HUDs.
- **The Typing of the Hedgehog** no longer lets a wrong pillar answer block
  the next attack. Word highlights, rescue scores, menu clicks and the
  custom dictionary path now match what you type, earn or select.
- **The Typing of the Hedgehog** saves progress separately if your profile
  is damaged and brings those scores back when you restore the original.
  A temporary read failure keeps results waiting for the next visit.
- **Playable mods** now have their own cards. Start Tractor Factor or
  Eggman’s Sky directly, or pick a Sonic game to play it as usual. Open
  **All cards** with L or the right bumper and pin the ones you play most.
  **Show card** in a mod’s details takes you to it.
  Character mods and mutators still apply to the original games.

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
