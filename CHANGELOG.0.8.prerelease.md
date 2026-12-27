# OpenGGF 0.8.prerelease — Development changelog

Unreleased. Changes on `develop` since [0.8.20261227](CHANGELOG.0.8.md). Add entries
under the matching area heading; see the
[documentation policy](docs/guide/contributing/documentation-policy.md#release-note-destination).

## Gameplay and presentation

- **Linux on Wayland** now opens the game window when you start with
  borderless or exclusive fullscreen saved.
- **Sonic 3 & Knuckles** can start a new act after you leave a demo while
  enemy art is still loading. The previous act could fill the queue and
  crash the game at the next title card.
- **Custom campaigns** resume at the next act after the results in
  Sonic 3 & Knuckles.
- **Mutators** keep your existing preferences file if it cannot be read.
  Changes still work for the current session.
- **Boss Rush** keeps the floor under you if you reach the Casino Night
  capsule before Eggman leaves.
- **Time Attack and Boss Rush** save new settings and custom routes separately
  if the original file is damaged or too large to read. Your next edit can
  replace a damaged recovery file without touching the original. Removing
  the original keeps your recovered settings and routes available.
- **Sonic CD Metallic Madness act 3:** the opening boss doors clear the pipes
  from the arena wall again, as they do in the original. The pipes used to stay
  drawn in front of the fight. In widescreen the doors clear the whole visible
  arena.
- **Sonic 1 special stages** can animate 32 items at once. A busy maze
  could lose the emerald animation that ends the stage. Crossing empty
  space between a ghost block and its switch also cancels the switch.
- **Resuming Sonic CD** picks up the rewind and debug settings you saved
  for the game in Game Setup.
- **Sonic CD special stages** offer another time UFO if the clock drops
  below 20 seconds again after you break the first one.
- **Blue Spheres** lets a second player hold Jump without making Tails
  jump again on landing. Tails follows Sonic's jumps at the right time
  and reacts to yellow spheres under manual control.
- **Glowing Spheres** magnets wait the full 30 frames before grabbing
  you again. Triangle bumpers give you back your midair move.
- **Pausing a game** now hides its overlays on the main menu. Chaos Mode
  banners no longer cover the menu buttons.
- **Japanese recording and playback details** can wrap after a Latin name even
  when there is no space before the next word.
- **Fullscreen startup** now shows the game window with exclusive fullscreen
  saved on macOS and Wayland. This also fixes borderless startup on Wayland.
- **Sonic CD** can rewind while the big door opens in Tidal Tempest 2
  without crashing. The floor door in Palmtree Panic 2 closes on the
  same frame after a rewind.
- **Star Light Zone** has its foreground girders back. In Sonic CD,
  Quartz Quadrant 2 changes its background scroll at the right point.
- **Sound** in Sonic CD now pauses with the game when you replace a Past
  track. Tidal Tempest prize rings chime on collection. In Sonic 1, you
  can hear Scrap Brain flamethrowers start just out of view.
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
- **Sonic 3 & Knuckles** Competition arenas now start in Time Attack and
  LAN races with Native widescreen drawing. Starting a race from the
  game's own Competition menu also works again.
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
- **Sonic 1** keeps the shortcut raft in Labyrinth 1 hidden until you
  press its switch. The Star Light seesaw ball hurts you where it appears.
  The Marble 1 stomper leaves room for the block on top and keeps its
  falling speed if you briefly step on the switch.
- **Time Over** now ends the attempt even with a shield or invincibility
  and plays the ordinary death sound. In Sonic 1, a grounded player
  caught under the edge of a crushing block can no longer slide out.
  Green Hill edge walls still stop a jump without crushing the player.
- **Flight and gliding** in Sonic 3 & Knuckles can deflect a projectile
  on contact without a shield. Landing sideways releases the hurt pose.
- **Level restarts** clear the smash bonus chain and reset the Wing
  Fortress fire colours. Turning Super again in the same Sonic 2 act
  keeps the countdown to the next ring loss.
- **Companions** return in front of scenery and use the widescreen edge for
  walk-ins and glides. Tails can release a passenger on landing without
  losing flight. Holding jump or Start on the second controller recalls
  him in Sonic 2 and Sonic 3 & Knuckles.

- **Movement sounds** now play during competition, flight and recovery.
  Knuckles jumps off walls silently. Super music starts with the transformation
  effect, and Knuckles keeps his normal colours for two more palette updates.

- **Display settings** survive a restart when you also change the object
  slot limit. The debug shortcuts panel no longer grows every frame.

- **Sonic 3 & Knuckles** scatters rings when Eggman's monitor or the
  Sandopolis golem hits you. Tails can take the hit without dying when
  he joins Sonic. A Toxomister cloud can drain your last ring and kill
  you on its next drain, even through a shield.
- **Hydrocity** lets both players breathe from the same large bubble.
  Fire and lightning shields survive a dip if you surface before
  invincibility ends. IceCap spikes fall after shaking and Launch Base
  flames stay dangerous through their last frame.
- **Boss fights** keep Hydrocity's blades moving into position and give
  the Launch Base miniboss its last move before it explodes. Flying
  Battery's arms and the Sandopolis golem turn left when directly
  above you.

- **Read errors** when loading a bonus stage or credits demo now reach the
  error screen instead of leaving the game stuck in a fade.

- **Recording** skips invalid PATH entries when looking for FFmpeg at
  startup. If the encoder stops taking frames during live recording,
  the game stops recording instead of waiting indefinitely.
- **Pausing on Android** waits for competition and Sonic CD saves even
  if you have not opened a campaign slot yet.
- **Leaving a bonus stage** during its title card no longer carries the
  pending bonus into the next game. Switching to a solo custom character
  also clears followers left over from the previous team.
- **Saves and custom campaigns** keep your original slot if its zone is
  unavailable. Campaigns can save past the third act, start from Data Select
  in Sonic 1 and advance after results in Sonic 3 & Knuckles.
- **Time Attack and online races** now replay direction and jump presses
  correctly across pauses, menus and countdowns. Pressing a second jump
  button while holding the first also works in replays. Either could make
  the verifier reject a run you’d finished.
- **Sonic 2** shows the spikes on rotating Metropolis blocks and the moving
  hazards and platforms in two-player Mystic Cave. Rings and bombs stay on
  the halfpipe through turns. Casino Night cages let both riders go even
  when prizes travel off screen.
- **Time Attack** can race your 0.7 act ghosts again. Beat your old time and
  the original goes into an archive beside the new record. Damaged or newer
  ghosts are also kept there so you can carry on saving best times.
- **Sonic 1 lampposts** no longer save a checkpoint while you fly past
  in debug mode or when object control disables interaction.
- **Wacky Workbench** snake blocks turn back when there is no room
  for the next block. They used to wait for a block that never appeared.
- **Sonic CD** now shows Amy waiting in Collision Chaos. She and Metal Sonic
  turn as soon as you cross their path. Restarting the act after Metal
  Sonic takes her no longer repeats the chase. The scenery stops cycling colours
  as the final boss scene fades to white. The Tidal Tempest geyser also
  sets its water colours when it appears.
- **Sonic CD** now sends you to the good future boss if you win the seventh
  Time Stone at the end of act 2. Holding A after the cloud cheat no longer
  crashes the title screen.
- **Sonic CD** leaves the wreck of a destroyed robot generator on screen
  in the past. Broken monitors stay broken when you backtrack, and
  passing a goal clears any time travel you had armed.
- **Boss Rush:** after a runway arrival, the left side of the Casino Night and
  Chemical Plant arenas is whole again. The flat runway ground no longer
  replaces the bowl, wall and pinball pieces for the whole fight.
- **Boss Rush:** after the Ice Cap, Mushroom Hill and Sandopolis act 2 bosses, the
  Egg Capsule no longer appears on the way to the next boss and then vanishes.
  Boss Rush acts never show their capsule now.
- **Time Attack** keeps unreadable settings intact and recovers the latest retry key from older installations. Back cancels key capture, and leaving a solo run no longer triggers a retry. The room browser handles quick page changes, and the race display keeps distant runners and long lap lists visible.
- **Boss Rush** protects custom routes when their file cannot be read and keeps save warnings visible on the results screen.
- **Sonic 2 with a borrowed game:** the first title screen demo and **2 PLAYER VS**
  no longer crash when **Borrow from** is set. The demo starts by itself if you
  leave the title screen alone, so waiting there was enough to crash 0.8. These
  two-player acts now always use Sonic 2's own Sonic and Tails. Borrowing comes
  back when you return to the title screen.
- **Chemical Plant Act 2 in Sonic 2** starts the flood when the camera reaches
  the shaft. All five drops from the boss start at the same splash point,
  and Eggman returns to his normal expression after a hit or a laugh.
- **Emerald Hill in Sonic 2** makes Eggman laugh when either player gets
  hurt. Jumping alone no longer triggers it.
- **Aquatic Ruin in Sonic 2** checks both players against the hammer at its
  visible height. The hammer falls at the original speed after the last hit.
- **Oil Ocean in Sonic 2** stops the laser wave after eight sections. Each
  section keeps its last picture for one more tick. The pod animates while
  waiting, reacts to hits and aims independently of the hover motion.
- **Mystic Cave in Sonic 2** leaves one capsule at the exit. The side drill
  stays active as Eggman climbs. Both drills fall at the original speed and
  cross when he faces right.
- **Casino Night in Sonic 2** closes the right wall on approach and the left
  wall on entry. The lower electric field stays active after a dive. Eggman
  reacts to hits and injuries, and his generators fall in opposite directions.
- **Metropolis in Sonic 2** animates Eggman's reactions and fires lasers from
  the moving muzzle. Tails can follow you past the old arena wall after the
  boss here and in Hill Top.
- **Team icons:** Game Setup shows Sonic's icon again when your Sonic 1 cartridge is
  the first release (REV00). Sonic CD's icon, and borrowing CD Sonic, no longer
  wait for the whole disc to be checked again once it has passed.
- **Death Egg in Sonic 2** restores damage from Mecha Sonic's spikes and
  front sensor. After the last hit, Mecha Sonic explodes in steady bursts,
  and the music stays off. Eggman's run animation starts on his first step.
- **The Death Egg Robot** keeps its bomb arcs and tracks fractional movement
  with the reticle. Footsteps and the front arm follow the original order,
  and broken forearms fall away again.
- **Wing Fortress in Sonic 2** aims the laser at the nearer player. The case
  keeps its momentum at the wall and the beam stops hurting you on expiry.
  The platforms animate and explode, the dispenser keeps bursting and the
  laser walls draw in front of the player.
- **Hill Top in Sonic 2** switches to the damaged boss when the smoke starts.
  The nozzle appears only during the flame attack.
- **Chemical Plant in Sonic 2** switches the container floor animation when
  the script ends and hides the engine flame on defeat.
- **Super partners:** a Sonic or Knuckles partner no longer turns Super on its own
  and uses up your rings. Only you can, as in the original games. Heroes mode teams
  still transform together.
- **Wing Fortress in Sonic 2** lets each teammate hang from the same bar
  and release it independently. Hold jump as you grab the bar and you
  stay on until you press jump again.
- **Metropolis in Sonic 2** keeps the spin tube active while any teammate
  is still inside.
- **Chemical Plant in Sonic 2** reuses the floor of the boss’s container
  when it refills, freeing up object slots on later passes.
- **Tails in Sonic 2:** finishing an act as Tails alone shows his continue icon on
  the results screen instead of Sonic's.
- **IceCap** lines Knuckles up inside the ice and stops the freezer
  sound when you leave. Marble Garden tops let go off screen and
  Launch Base cup lifts track each extra rider's cooldown separately.
- **Carnival Night cannons** finish firing before they turn back and
  keep their angle for the next ride.
  Hydrocity's hand waits for a fresh jump press, Marble Garden loops
  carry your momentum through release and IceCap ropes follow the rider
  even when Tails is on his own. Running across an ordinary IceCap
  bridge sets the ice moving under your feet.
- **Sonic 3 & Knuckles** keeps Angel Island switch walls intact until
  triggered. Carnival Night tubes and triangle bumpers leave hurt players
  alone. Flying Tails can attack Jawz and Blastoid at point-blank range.
  Mushroom Hill's miniboss debris can hurt you until you defeat the
  boss. The Launch Base boss pauses its hit flash when it rises.
  Deflected Snale Blaster shots are harmless.
- **Sonic 3 & Knuckles enemies** no longer take a screen attack before
  they appear in Launch Base and IceCap. A rolling Tails can make Snale
  Blaster close. Mega Chopper lets go in the right direction and flying
  Tails has to hit it from below. Tunnelbot keeps drilling when you move
  above or below it. Rhinobot keeps charging on long stretches of ground,
  Penguinator turns before a delayed hop and Mushmeanie jumps left when
  you are directly overhead. Batbot and Blaster stay on screen in wide views.
  Blaster turns at ledges a frame sooner and Tunnelbot debris falls more slowly.
- **Eggman monitors in Sonic 2** now cost you a shield or your rings.
  Opening one with neither can cost a life.
  Rolling into a monitor near a launcher no longer counts as landing on it.
- **Aquatic Ruin in Sonic 2** lets both players breathe from the same bubble.
  Either player can trigger a pillar. If both land on a rising pillar,
  both roll into the air when it breaks. Falling platforms release only
  the players still riding them.
  Detached rafts float at the waterline and drift right until they hit a wall.
- **Sonic 2 partners** can bring the lower Emerald Hill waterfall into view.
  Disappearing blocks in Casino Night now drop the right player.
- **Sonic 2 vines** let you grab again as soon as the cooldown ends.
  Losing your grip on a moving vine without jumping leaves its switch on.
- **Wing Fortress in Sonic 2** lets you land on a cannon only while it is
  fully extended. You fall as soon as it starts to retract.
- **Mystic Cave in Sonic 2** puts the solid surface under the raised drawbridge
  on the correct side when it swings down.
  Gates only become solid when they finish closing.
- **Sonic 2 spirals** now accept riders arriving from another object.
- **Sonic 2 springboards and steam springs** preserve your momentum on a
  normal bounce. Steam springs also let you recover from a hit on launch.
- **Pipe springs in Sonic 2** rise for your partner and accept landings
  once the first raised frame ends.
- **Oil Ocean launchers** accept an airborne partner unless they are flying or swimming.
- **Chemical Plant in Sonic 2** keeps the boss’s pump in place as the pipe retracts.
- **Angel Island intro:** the lives icon goes back to its normal colours after the
  intro when Sonic uses another game's sprites or moves. It used to stay gold.
- Discord Rich Presence now names the mod when you play its game, scene, mode or level. Character and graphics changes keep the original game name.
- **Sonic 3 & Knuckles** now checks which player is standing on a rising
  platform or rolling onto a rock. Tails can board a Launch Base tube first
  without sending it away, and the boss ship waits for a free object slot
  before leaving. The Angel Island drawbridge turns through its full arc.
- **Mystic Cave in Sonic 2** has swing traps that react at the left edge,
  keep swinging and hurt you on contact.
- **Casino Night in Sonic 2** checks your crouching height against bumpers
  and sends you the right way on centre hits and shallow approaches. Crawl
  reacts at the edge of its range and holds its impact pose.
- **Wing Fortress in Sonic 2** keeps the hurt or death animation when you
  leave the wind tunnel. Tilting platforms start moving a little later,
  wall turrets wait until they come into view and Clucker can spot your partner.
- **Chemical Plant in Sonic 2** lets Grabber catch the partner, resume patrol
  after a miss and explode in place. Spiny pauses before crawling left.
  Wall-mounted Spinys fire from the height they reach after climbing.
- **Aquatic Ruin in Sonic 2** lets Chop Chop spot the partner and change its
  aim before charging. Grounder faces left on a tie and walks at the original
  animation speed.
- **Hill Top in Sonic 2** keeps falling fireballs active below the camera.
  Rexon no longer carries you or raises its head too soon. Its shots now
  start at its mouth.
- **Metropolis in Sonic 2** brings floor spikes back up on the level clock.
  Slicer spots you at the edge of its range. Shellcracker lowers its claw as
  soon as it returns. Detached claws, pincers and Rexon heads fall along
  their original paths. Asteron starts flashing on its third move.
- **Sky Chase in Sonic 2** lets Turtloid fire after losing its rider.
  Nebula targets the closer player when dropping bombs.
- **Sonic 2** keeps barriers from activating while another object controls
  you. Whisp flaps its wings more slowly and Buzzer waits for its
  turn to target you when playing solo.
- **Sonic CD good futures:** the results screen shows the whole message again. It
  stopped at "SONIC MADE A GOOD" and left out "FUTURE IN ZONE" and the number.
- **Sonic CD goal posts and robot generators:** they are drawn in every zone and
  time period. Most stages left them invisible or drew them from the wrong tiles.
  The same fix restores spikes, floating blocks, springs and the splashes around
  water doors in the stages that lost them, the diagonal springs of Collision
  Chaos, Quartz Quadrant, Stardust Speedway and Metallic Madness, and two swings
  in Palmtree Panic act 2's past.
- **Sonic 2 scenery** restores Oil Ocean streams, Metropolis ropes, bolt ends and boss exhaust, and Hill Top ground edges. Falling platform pieces retain their art after rewind. Reversing platforms, stairs and droplets keep their tiles upright.
- **Sonic 2 animations** keep checkpoint spinners, animal capsules, tube flashes, boosters and Wing Fortress lasers and plating in step. Hill Top smoke and fire last through the firing pose, seesaw balls face the lead, and enemy jets and shots draw in the right order. Lift clicks follow the stage clock. Offscreen lids and swinging platforms stay quiet.
- **Sonic CD enemies and platforms:** outside Palmtree Panic they switch to a new
  area's art on a game step. With in-between frames on, one could show the wrong
  tiles for a moment as the camera crossed into the next area.
- **Angel Island** keeps the water down on Knuckles' route and repeats the
  shake when you rewind past the switch. The battleship waits for earlier
  graphics to load and changes colours as it starts loading. Dying stops
  the ship's scroll and prevents the fire from starting to rise.
- **Marble Garden** lets the camera rise again when you turn back at the
  second drill. The left edge stays locked during the terrain change and
  the stone head starts its platform moving on the same frame.
  **Carnival Night** keeps the camera in the tunnel between acts. The second
  Knuckles scene in Act 2 gives control back even if the camera moves past
  the point where the scene started.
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
- **Sonic 1** remembers how many times a Spring Yard bumper has paid
  out when you scroll away and come back. Fully opened Labyrinth doors
  also stay open when you return.
- **Carnival Night in Sonic 3 & Knuckles** stops awarding points after
  ten hits on the same round bumper, even when you leave and come back.
- **Casino Night in Sonic 2** stops awarding points after ten hits on the
  same round bumper, even if you scroll away and come back. Bumpers and
  bonus blocks flash twice when hit.

## Mods

- **Tractor Factor** keeps the tractor on the finish sign until the screen
  fades to black. The fuel gauge now fades back in with the level after a
  crash. Other mods that run an act get the same fades for custom player
  sprites, signposts and HUDs.
- **Second Strike** uses the requested ROM, character and partner when
  creating a launch profile.
- **The Typing of the Hedgehog** no longer lets a wrong pillar answer block
  the next attack. Word highlights, rescue scores, menu clicks and the
  custom dictionary path now match what you type, earn or select.
- **The Typing of the Hedgehog** saves progress separately if your profile
  is damaged and brings those scores back when you restore the original.
  A temporary read failure keeps results waiting for the next visit.

## Android

## Multiplayer

- **Sitar Hero** gives both players the autoplay rests. The full dialogue
  box accepts clicks, and returning from settings keeps the results tally.
- **Super Sonic Bros** back throws launch behind you, buffered get-up
  attacks work, and pausing no longer repeats attack effects.
- **Time Attack** lets you use the lobby menu and leave the room while the
  title card is showing.
- **Relay rooms** now close a failed connection and report the error if the
  client cannot send its first message. Joining used to hang.

## Installation

- **Crash reports** can open the issue form even with a long list of mods.
  Closing a ROM now reports a read error to any remaining readers.
- Sonic CD reads several blocks of a CHD together to shorten the wait when
  loading an act or travelling through time.

## Modding and tools

- **Rewind checks** now report 228 object types whose cited tests no longer
  demonstrate a restore. The sweep lists these separately from isolated checks
  and the 38 remaining graph test references.
- **MICA and TALON** art tools find the indexed sheets, ending poses and title
  art in the example again. The TALON family review accepts a generated sheet
  with `--sheet`.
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
- **Mods** that return no frame decision or player input now go through the
  usual mod error handler, which identifies and disables the faulty mod.
- **Scene images** over 4,096 pixels on either side are rejected before decoding.
- **Route editing** accepts large repairs, and the one-hour limit also covers
  workers that stop reading or sending data.
