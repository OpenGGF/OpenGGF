# OpenGGF 0.8.prerelease — Development changelog

Unreleased. Changes on `develop` since [0.8.20261228](CHANGELOG.0.8.md). Add entries
under the matching area heading; see the
[documentation policy](docs/guide/contributing/documentation-policy.md#release-note-destination).

## Gameplay and presentation

- **Sonic CD’s Sonic** holds on to bars and vines in Sonic 3 & Knuckles and
  uses his Tidal Tempest colours underwater. In Sonic 1, charging a Spin Dash
  against a monitor keeps Sonic curled up and releasing it breaks the monitor.
  Thanks to Wafi.

- **Starpost Valley** now shows the town when you walk off the farm.
  The screen used to stay black after the title card.

- **Sonic 1 and Sonic 2 saves** now show CLEAR when you finish the game.
  Open the slot again to choose a zone. If your save is already on Final
  Zone or Death Egg, beat the boss there to earn the clear.
- **Sonic 2** shows the SEGA logo and title screen in full colour again
  after a demo. The screen could stay dark through the next two-player
  demo as well.
- **Super Sonic and Super Tails** now land on the plane at the end of
  Wing Fortress with Sonic 3 & Knuckles moves. In Sonic 2’s seven-emerald
  ending, Super Sonic flies alongside the plane instead of standing in
  mid-air. Thanks to MILES for reporting all three problems.

- **Hub music** now loops the Special Stage in Sonic 1, Options in Sonic 2,
  Data Select in Sonic 3 & Knuckles and D.A. Garden in Sonic CD. Data Select
  follows your soundtrack choice in Game Setup.
- **Switching games** no longer leaves an unused sound output open if the
  first frame plays before the speakers are ready.
- **Paused mods** keep their name on the hub card and when you’re asked
  whether to end the game.
- **The OpenGGF logo** spins into life on the games shelf. Leave it for
  a minute and the blue O flaps its little wings through space while the
  F’s tails spin like a propeller. Look out for the golden Super O and
  the even rarer Hyper O, which changes colour and leaves an afterimage.
  Pressing Start wakes the shelf without launching a game.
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
  **Advanced → Speed up this device**.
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
- **Boss Rush** no longer flashes up the animal capsule as a custom run fades
  to the results.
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

## Mods

- **Infinite Sonic** shows the game-over menu again when you die. You can
  restart the run or return to the title screen.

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
- **Eggman’s Sky** no longer prints the controls over the objective box
  after you land. In languages with taller letters the two take turns.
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
  **Show card** in a mod’s details takes you to it.
  Pressing M on a mod’s card lists the mods for its base game.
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
- **Trace loading** parses level rows directly from the CSV line. This cuts
  temporary allocations during replay, especially on long recordings.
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
- **Gameplay capture and Boss Rush diagnostics** spend less time compressing
  PNG frames. The pixels stay the same and the files can be slightly larger.
  Requested stills use the final picture already saved for that frame.
- **The PowerShell character sample** writes the runner image inside the
  copied project even after you change folders with `Set-Location`. Both
  sample scripts refuse an existing output folder to protect your edits.
- **Zone analysis** keeps introductory notes and fenced examples when you
  normalise a spec. Repeating the command keeps the same file contents.
  A failed write leaves the original in place.
- **Git hooks on Linux and macOS** read changed files in batches when
  checking file sizes, local paths and changes to the Mod API.
- **Trace replay** reads each predecessor’s object, phase and ring events in
  one pass. Repeated segment checks reuse summaries while the recorded data
  stays the same.
- **Flying Battery captures** protect accepted images and receipts. You can
  retry a rejected capture in the same folder. The previous rejection goes
  into a `rejected` subfolder beside the new receipt.
- **Mods** that return no frame decision or player input now go through the
  usual mod error handler, which identifies and disables the faulty mod.
- **Trace diagnostics** read common nearby-object records without building a
  temporary JSON tree for each one. Unrecognised fields still go through the
  full decoder.
- **Scene images** over 4,096 pixels on either side are rejected before decoding.
- **Route editing** accepts large repairs, and the one-hour limit also covers
  workers that stop reading or sending data.
