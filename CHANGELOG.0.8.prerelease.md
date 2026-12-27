# OpenGGF 0.8.prerelease — Development changelog

Unreleased. Changes on `develop` since [0.8.20261227](CHANGELOG.0.8.md). Add entries
under the matching area heading; see the
[documentation policy](docs/guide/contributing/documentation-policy.md#release-note-destination).

## Gameplay and presentation

- **Linux on Wayland** now opens the game window when you start with
  borderless or exclusive fullscreen saved.
- **Pausing a game** now hides its overlays on the main menu. Chaos Mode banners no longer cover the menu buttons.
- **Japanese recording and playback details** can wrap after a Latin name even when there is no space before the next word.
- **Fullscreen startup** now shows the game window with exclusive fullscreen
  saved on macOS and Wayland. This also fixes borderless startup on Wayland.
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
- **Sonic 3 & Knuckles** Competition arenas now start in Time Attack and
  LAN races with Native widescreen drawing. Starting a race from the
  game's own Competition menu also works again.
- **Sonic 3 & Knuckles** can start a new act after you leave a demo while
  enemy art is still loading. The previous act could fill the queue and
  crash the game at the next title card.

- **Display settings** survive a restart when you also change the object
  slot limit. The debug shortcuts panel no longer grows every frame.

- **Read errors** when loading a bonus stage or credits demo now reach the
  error screen instead of leaving the game stuck in a fade.

- **Sonic 3 & Knuckles** marks your save as clear when you finish the game.
  Replaying an earlier zone keeps that ending. You can pick the last zone
  you finished, including Sky Sanctuary as Knuckles. Data Select shows
  the zone number as you scroll and the right portrait on a clear file.
- **Recording** skips invalid PATH entries when looking for FFmpeg at
  startup. If the encoder stops taking frames during live recording,
  the game stops recording instead of waiting indefinitely.
- **Sound** in Sonic CD now pauses with the game when you replace a Past
  track. Tidal Tempest prize rings chime on collection. In Sonic 1, you
  can hear Scrap Brain flamethrowers start just out of view.
- **Pausing on Android** waits for competition and Sonic CD saves even
  if you have not opened a campaign slot yet.
- **Leaving a bonus stage** during its title card no longer carries the
  pending bonus into the next game. Switching to a solo custom character
  also clears followers left over from the previous team.
- **Saves and custom campaigns** keep your original slot if its zone is
  unavailable. Campaigns can save past the third act, start from Data Select
  in Sonic 1 and resume at the next act after results in Sonic 3 & Knuckles.
- **Mutators** keep your existing preferences file if it cannot be read.
  Changes still work for the current session.
- **Time Attack** can race your 0.7 act ghosts again. Beat your old time and
  the original goes into an archive beside the new record. Damaged or newer
  ghosts are also kept there so you can carry on saving best times.
- **Sonic CD** can rewind while the big door opens in Tidal Tempest 2
  without crashing. The floor door in Palmtree Panic 2 closes on the
  same frame after a rewind.
- **Sonic CD** uses less memory when loading scenery and objects after time
  travel or at the start of an act.
- **Sonic CD** now shows Amy waiting in Collision Chaos. She and Metal Sonic
  turn as soon as you cross their path. Restarting the act after Metal
  Sonic takes her no longer repeats the chase. The scenery stops cycling colours
  as the final boss scene fades to white. The Tidal Tempest geyser also
  sets its water colours when it appears.
- **Sonic 1 special stages** can animate 32 items at once. A busy maze
  could lose the emerald animation that ends the stage. Crossing empty
  space between a ghost block and its switch also cancels the switch.
- **Resuming Sonic CD** picks up the rewind and debug settings you saved
  for the game in Game Setup.
- **Sonic CD special stages** offer another time UFO if the clock drops
  below 20 seconds again after you break the first one.
- **Sonic CD** now sends you to the good future boss if you win the seventh
  Time Stone at the end of act 2. Holding A after the cloud cheat no longer
  crashes the title screen.
- **Sonic CD** leaves the wreck of a destroyed robot generator on screen
  in the past. Broken monitors stay broken when you backtrack, and
  passing a goal clears any time travel you had armed.
- **Boss Rush:** after a runway arrival, the left side of the Casino Night and
  Chemical Plant arenas is whole again. The flat runway ground no longer
  replaces the bowl, wall and pinball pieces for the whole fight. The floor
  stays under you if you reach the Casino Night capsule before Eggman leaves.
- **Boss Rush:** after the Ice Cap, Mushroom Hill and Sandopolis act 2 bosses, the
  Egg Capsule no longer appears on the way to the next boss and then vanishes.
  Boss Rush acts never show their capsule now.
- **Time Attack and Boss Rush** save new settings and custom routes separately
  if the original file is damaged or too large to read. Your next edit can
  replace a damaged recovery file without touching the original. Removing
  the original keeps your recovered settings and routes available.
- **Time Attack** recovers the latest retry key from older installations. Back cancels key capture, and leaving a solo run no longer triggers a retry. The room browser handles quick page changes, and the race display keeps distant runners and long lap lists visible.
- **Boss Rush** keeps save warnings visible on the results screen.
- **Sonic 2 with a borrowed game:** the first title screen demo and **2 PLAYER VS**
  no longer crash when **Borrow from** is set. The demo starts by itself if you
  leave the title screen alone, so waiting there was enough to crash 0.8. These
  two-player acts now always use Sonic 2's own Sonic and Tails. Borrowing comes
  back when you return to the title screen.
- **Team icons:** Game Setup shows Sonic's icon again when your Sonic 1 cartridge is
  the first release (REV00). Sonic CD's icon, and borrowing CD Sonic, no longer
  wait for the whole disc to be checked again once it has passed.
- **Super partners:** a Sonic or Knuckles partner no longer turns Super on its own
  and uses up your rings. Only you can, as in the original games. Heroes mode teams
  still transform together.
- **Tails in Sonic 2:** finishing an act as Tails alone shows his continue icon on
  the results screen instead of Sonic's.
- **Angel Island intro:** the lives icon goes back to its normal colours after the
  intro when Sonic uses another game's sprites or moves. It used to stay gold.
- **Sonic CD Metallic Madness act 3:** the opening boss doors clear the pipes
  from the arena wall again, as they do in the original. The pipes used to stay
  drawn in front of the fight. In widescreen the doors clear the whole visible
  arena.
- Discord Rich Presence now names the mod when you play its game, scene, mode or level. Character and graphics changes keep the original game name.
- **Star Light Zone** has its foreground girders back. In Sonic CD,
  Quartz Quadrant 2 changes its background scroll at the right point.
- **Sonic CD good futures:** the results screen shows the whole message again. It
  stopped at "SONIC MADE A GOOD" and left out "FUTURE IN ZONE" and the number.
- **Sonic CD goal posts and robot generators:** they are drawn in every zone and
  time period. Most stages left them invisible or drew them from the wrong tiles.
  The same fix restores spikes, floating blocks, springs and the splashes around
  water doors in the stages that lost them, the diagonal springs of Collision
  Chaos, Quartz Quadrant, Stardust Speedway and Metallic Madness, and two swings
  in Palmtree Panic act 2's past.
- **Sonic CD enemies and platforms:** outside Palmtree Panic they switch to a new
  area's art on a game step. With in-between frames on, one could show the wrong
  tiles for a moment as the camera crossed into the next area.
- **Rewind in Sonic 2:** letting go of rewind while a song is still loading no
  longer closes the level.
- **When OpenGGF closes after an error, the next launch says so.** On Windows,
  Linux and macOS, an error the crash page cannot show (running out of memory, a
  stack overflow, or a second error while the crash page is open) used to close
  the game with no message and no file. It now saves a crash report in
  `crash-reports/` first, and the games menu names the report the next time you
  start OpenGGF, in every menu language. Quitting normally or ending the
  process does not count.
- **Stardust Speedway Act 3 in widescreen:** the background street lamps hold still
  with the rest of the picture near the ends of the act. They used to slide.
- **Sonic 3 & Knuckles save select:** opening save select a second time after
  returning to the title screen keeps its normal colours instead of showing the
  title screen's palette on the background and card frames. Choosing a save
  the game cannot read in Delete mode now leaves it untouched.
- **Blue Spheres** lets a second player hold Jump without making Tails
  jump again on landing. Tails follows Sonic's jumps at the right time
  and reacts to yellow spheres under manual control.
- **Glowing Spheres** magnets wait the full 30 frames before grabbing
  you again. Triangle bumpers give you back your midair move.
- **Blue Spheres and Sonic 3 & Knuckles Competition menus in widescreen:**
  the Blue Spheres menu and results screen, and the Sonic 3 & Knuckles
  Competition menus and results screens, now centre their 4:3 picture inside
  wide displays instead of stretching across the screen.
- **Sonic 1 and Sonic 2 SEGA boot screens in widescreen:** the white backdrop
  now fills the full screen width and fades out with the logo instead of
  leaving black bars at the sides, and Sonic 2's dashing Sonic now enters and
  exits across the real screen edges while staying aligned with the centred
  logo reveal.
- **Borrowed Sonic 1 sprites in Sonic 3 & Knuckles:** swinging on Angel Island
  vines and riding other stage gimmicks now shows Sonic using the nearest
  existing Sonic 1 poses instead of turning invisible when a gimmick writes a
  Sonic 3 & Knuckles frame number.
- **Sonic 3 & Knuckles Blue Spheres in widescreen:** clipped the scrolling
  starfield background to the centred 320-pixel stage window, removing the
  8-pixel blue strip along the right edge.

## Mods

- **Tractor Factor** keeps the tractor on the finish sign until the screen
  fades to black. The fuel gauge now fades back in with the level after a
  crash. Other mods that run an act get the same fades for custom player
  sprites, signposts and HUDs.
- **Second Strike** uses the requested ROM, character and partner when creating a launch profile.
- **The Typing of the Hedgehog** protects unreadable profiles and keeps your score when a result cannot be written. Endless remains endless after a retry, and the pause menu respects arrow keys after typing. A wrong pillar answer no longer blocks the next attack. Word highlights, rescue scores, menu clicks and the custom dictionary path now match what you type, earn or select.
- **The Typing of the Hedgehog** keeps your score if the result or profile fails to save. If the profile is damaged, it saves progress separately and brings those scores back when you restore the original. A temporary read failure keeps results waiting for the next visit. Endless remains endless after a retry, and the pause menu respects arrow keys after typing.
- **Starfall Frontier** keeps saves made just as enemies fall and preserves backup data after a read error. Menu and toolbar clicks now follow the displayed controls. Treasure rooms no longer bury shrines.
- **Eggman’s Sky** recovers expeditions with a stranded Starpost, saves your current position, and leaves cargo that does not fit at the wreck. Failed saves keep the menu open for another try.
- **Slay the Robotnik** no longer crashes when you land on the boss at the end of an act.
  You can also return to the title after victory or defeat, and leave a Starpost
  when your relics rule out every action. Losing your last HP in an event now
  uses a spare life or ends the run. Shop discounts and combat bonuses apply
  when their descriptions say they do.
- **Mod preferences** survive a temporary read error. If OpenGGF cannot
  safely save your changes, the Mods page tells you to check access to
  `modstate.json` and restart the game.
- **Slay the Robotnik** keeps your Tornado offers and skipped rewards when you continue. The victory prompt works as soon as it appears.
- **A mod that fails during play now says so.** When a mod's code fails and the
  game turns the mod off, a crash report is saved in `crash-reports/` with the
  mod's name, version, the game and zone, and where the mod's code failed. The
  games menu then names the mod and the report's file. Each mod saves at most one
  report per session. On desktop and Android.
- **Three Islands** protects your party when Retry cannot read its save. Comparing gear preserves HP and EP, and battle effects last for their advertised turns.
- **Will It Run** ignores save commands in demos and can save on the next map after taking a hit near the exit. Changing the look keeps paused games silent.
- **Mica & Talon and Mutator Lab** can save settings on Windows. If a save
  fails, you can still start, resume, restart or return to the Game Hub.
- **Starpost Valley** resumes the winter evaluation after loading a farm. Full bags protect harvests, finds and one-time rewards. You can dig in town again, and leaving a contest early no longer awards a prize.

## Android

## Multiplayer

- **Time Attack** lets you use the lobby menu and leave the room while the title card is showing.
- **Relay rooms** now close a failed connection and report the error if the
  client cannot send its first message. Joining used to hang.

- **Racing master** repairs damaged recordings on upload and keeps the job
  leased if saving its verdict fails. A failed maintenance tick no longer stops
  later ticks. Admin requests reject malformed sanctions and an unwritable
  audit log prevents an attack mode change. These fixes need a server update.

- **Official rooms:** a build with local changes, or one that doesn't know which
  commit it was made from, no longer passes as an official release. Its gameplay
  may differ, so it reports its own name and can't join. The 0.8.20261225 and
  0.8.20261226 downloads still race each other as before.
- **Putt Putt Paradise** shows guests the score for the hole they just finished.
- **Sitar Hero** lets either player bend a shared part and lets a guest retry from pause. Both players now observe autoplay rests, the full dialogue box accepts clicks, and returning from settings keeps the results tally.
- **Super Sonic Bros** keeps unreadable records safe and counts last-second falls before settling timed matches. A disconnected controller no longer traps you in the menu. Back throws launch behind you, buffered get-up attacks work, and pausing no longer repeats attack effects.

## Installation

## Modding and tools

- **Rewind checks** now report 228 object types whose cited tests no longer demonstrate a restore. The sweep lists these separately from isolated checks and the 38 remaining graph test references.

- **MICA and TALON** art tools find the indexed sheets, ending poses and title art in the example again. The TALON family review accepts a generated sheet with `--sheet`.

- **The FM capture validator test** uses a fresh folder each time and
  leaves earlier results alone.
- **Sonic 2 pressure checks** can retry a failed TraceChaser extraction
  without picking up partial files from the previous attempt.
- **Promo audio** rejects WAV files with the wrong sample width before
  mixing. Previously a 24-bit recording could come out as noise.
- **Playable art verification** rebuilds frames in a temporary folder, so a
  mismatch leaves your PNGs and manifest intact. The MICA check reads its
  recipe from the production folder.
- **Bundled mods** keep their own classes and resources when two project
  folders share a name.
- **The PowerShell character sample** writes the runner image inside the
  copied project even after you change folders with `Set-Location`. Both
  sample scripts refuse an existing output folder to protect your edits.
- **Zone analysis** keeps introductory notes and fenced examples when you
  normalise a spec. Repeating the command keeps the same file contents.
  A failed write leaves the original in place.
- **Flying Battery captures** protect accepted images and receipts. You can
  retry a rejected capture in the same folder. The previous rejection goes
  into a `rejected` subfolder beside the new receipt.
- **Crash reports** can open the issue form even with a long list of mods.
  Closing a ROM now reports a read error to any remaining readers.

- Sonic CD reads several blocks of a CHD together to shorten the wait when
  loading an act or travelling through time.
- Sonic CD rechecks failed CHD blocks one at a time after a parallel read,
  even when several fail together. If a block fails twice, the launch screen names
  the file, block and codec and points to **Settings → Files**. In 0.8.20261226
  it said **ROM NOT FOUND** even when it had found the disc.
- **Opening a JAR with an older Java version** now tells you which version
  opened it and offers a link to Java 25. This works with Java 8 to 24 for
  both the standard and all-mods JARs. The Windows launcher used to say only
  "A Java Exception has occurred."

## Modding and tools

- **Mods** that return no frame decision or player input now go through the
  usual mod error handler, which identifies and disables the faulty mod.

- **Scene images** over 4,096 pixels on either side are rejected before decoding.

- **Route editing** keeps a stopped repair with its own route. Finishing
  a save no longer overwrites goals you changed while it was running.
  Large repairs now reach the editor, and the one-hour limit also covers
  workers that stop reading or sending data.

- **Hello Scene** lets the runner come to a stop when you click at the edge of the screen.
- **Act Practice** keeps your ghost across retries and clears it when you switch games.
- **Robotnik Tower Defense** accepts clicks right up to the edges of its menu buttons.
- **Flappy Tails** clears the Super Tails banner on restart and announces medals only when you earn a new tier outside practice.
- **Sonic Survivors** clears enemies hit just before the boss falls, applies Elite Horde to the opening wave and shows the correct starting level bonus.
- **Level editor:** **Import art** works in every desktop download, and **Export
  playable campaign** works in the JARs again. The JARs left out classes that both
  need, so choosing either closed the game. The Windows, macOS and Linux programs
  could export, but **Import art** always failed with an error.
- Leaving a startup scene with `exitToGameTitle()` now shows the game's title
  screen again. The screen used to stay black and block Start.
