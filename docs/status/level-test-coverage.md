# Level test coverage backlog

The [Knuckles comparison](../architecture/validation/levels/s3k-icz-act2.md#knuckles-boss-comparison)
checks the [Act 1 sign](../architecture/validation/levels/s3k-icz-act1.md#signpost-animation),
IceCap cockpit and shell fragments against the recorded run. The other
Act 2 pilots have selected picture checks. Full-frame and all-route
rendering comparisons remain open.


`TestCoopReturns.cageStillReadsPartnerJumpAfterTheFirstRiderLeaves` checks
Carnival Night 1 at 320 pixels. Sonic changes his cage pose as human Tails
boards, then both jump off in turn. Full routes, rewind on the cage, donor
characters and wider views remain open for this interaction.

`TestSonic1LevelLimits` covers the Green Hill Act 1 tunnel threshold at 400
pixels in EDGE mode, including hosted and recorded runs. The same conversion
applies to the other Green Hill acts, Marble, Spring Yard 2, Star Light 3,
and Scrap Brain 1 and 2. A separate 528-pixel check turns back when
Green Hill's signpost approach locks the visible left edge.
`TestCoopNativePresentation` checks both sides of the tunnel threshold at
400 pixels after each of the four players takes the lead. It sets the camera
at the boundary and also checks the original timing during recording.
A full four-player run through the tunnel remains open.

`TestAngelIslandLevelLimits` covers the [Sonic](../architecture/validation/levels/s3k-aiz1-sonic.md#first-descent)
and [Knuckles](../architecture/validation/levels/s3k-aiz2.md#knuckles-descent)
drops. Full routes across widths, donors and team combinations remain open.

`TestSolidObjectManager.s1PushesEachEligiblePlayerOnce` checks Star Light
fans and Scrap Brain Act 2 belts with a leader and three partners. It covers
each rider's height before a staircase moves them, airborne belt exclusion
and preservation of horizontal subpixels. Full team routes, viewport and
donor combinations and rewind across these interactions remain open.

`TestRingNativeSlotDispatch` checks shared rings on a Spring Yard Yadrin hit
and a ringless partner hit in Wacky Workbench. `TestSolidObjectManager`
checks individual and simultaneous contact with a Collision Chaos bumper
platform. Full team routes and rewind between touch and response remain open.

`TestS1MovingBlockHandoff` checks the Labyrinth Act 1 shortcut raft before,
during and after the switch press. `TestAirBubbleObjectControl` checks a
large bubble against a drowning player and a living partner in Labyrinth
and Aquatic Ruin. The [Fire Breath check](../architecture/validation/levels/s3k-aiz1-sonic.md#fire-breath-contact)
flies Tails through the waiting miniboss. Each check also exercises the
published race behaviour. The raft artwork, other player routes and rewind
across these interactions remain open.

`TestSonic1Gargoyle` checks both directions of fireball travel and the
sprite flip before and after rewind reconstruction. It covers the object
shared by Labyrinth and Scrap Brain Act 3. Full routes, donor characters
and widescreen captures remain outside this check.

The [Chemical Plant openings](../architecture/validation/levels/s2-cpz.md)
check the displayed slope, steelwork and skyline in both Sonic 2 acts. Act 1
also checks the ripple through Emerald Hill, the title screen and Level Select,
and compares player pixels as the Native widescreen margin opens.

The [IceCap rider check](../architecture/validation/levels/s3k-icz-act1.md#hosted-rider-on-the-snowboard)
follows a hosted player picture from Sonic to the board and back.
The [cave check](../architecture/validation/levels/s3k-icz-act1.md#icecap-cave-background-on-a-wide-display)
covers the scrolling window at 800 pixels and the switch back in Act 2.

The [Doomsday flight check](../architecture/validation/levels/s3k-ddz.md#hosted-player-in-flight)
covers changing player pictures, powered colours and scripted spins.

[`TestS3kSpecialEventsDeath`](../../src/test/java/com/openggf/tools/TestS3kSpecialEventsDeath.java)
checks campaign deaths during the [Angel Island ship loop](../architecture/validation/levels/s3k-aiz2.md),
the [Mushroom Hill miniboss wrap](../architecture/validation/levels/s3k-mhz-act1.md),
the [Act 2 chase](../architecture/validation/levels/s3k-mhz-act2.md) and the
[Lava Reef boss scroll](../architecture/validation/levels/s3k-lrz-boss.md).
These positioned deaths leave full routes and naturally timed hits to separate checks.

The [Angel Island fire check](../architecture/validation/levels/s3k-aiz1-sonic.md#death-during-the-fire)
covers stock deaths before and after the curtain starts accelerating.

A [fast restart after the forest catches fire](../architecture/validation/levels/s3k-aiz1-sonic.md#hosted-restart-after-the-fire)
must return a hosted run to the Angel Island Act 1 entrance.

The [December five-game replay sweep](../architecture/validation/trace/2026-12-14-five-game-trace-validation.md)
counts each installed recording once. The [disc matrix](../architecture/validation/levels/scd-stages.md)
includes the two standalone stage recordings and the run checks.
All 70 USA programs [repeat the opening jump after rewind](../architecture/validation/levels/scd-stages.md#stage-openings-at-five-widths)
at five widths. The check ends 96 updates after the snapshot. Full routes and
objects encountered later still need their own coverage.
The [Collision Chaos chase](../architecture/validation/levels/scd-stages.md#last-turn-of-the-collision-chaos-chase)
has a separate check for recording rewind history as Metal Sonic leaves.

The Glowing Spheres checks cover triangle bounces, magnet cooldown
and foreground priority on release. Blue Spheres checks cover delayed
jumps, manual spring jumps and held input across entry and rewind.
Donor and viewport combinations remain open.

The cartridge checks cover [Sonic 2 level entry](../architecture/validation/levels/s2-cnz2-sonic-tails.md),
[S3K bonus returns](../architecture/validation/levels/s3k-bonus-stage-transitions.md),
[Lava Reef’s boss entry](../architecture/validation/levels/s3k-lrz-boss.md)
and the [ending handoff](../architecture/validation/levels/s3k-ending.md).
The [cartridge contact checks](trace-frontier-log.md#cartridge-contact-and-partner-status-16-december-2026)
cover the Green Hill 3 walls, fatal Labyrinth 1 spike contact, Scrap
Brain 2 trapdoors, teleporter and crumbling floor, and the Death Egg
barrier on both stock and lock-on routes. The [Angel Island pair](../architecture/validation/levels/s3k-aiz1-sonic.md#parked-partner-after-a-timeout-16-december-2026)
keeps its facing during an offscreen timeout. These observations add
focused checks to the inventory. Full act matrices and unrecorded
team and rewind combinations remain open.

[Platform retirement tests](../guide/contributing/testing.md#object-population-and-contact-boundaries)
check that an object taking a platform’s slot has no rider, including after
rewind. The player keeps the last interaction slot and status. In Aquatic
Ruin Act 2 with Knuckles and Tails, a bubble could otherwise inherit the
ride from a swinging platform. The same check applies to Sonic CD springs
and launchers. These cases cover slot reuse and leave later collisions
to the individual route checks.

The optional [Knuckles opening](../architecture/validation/levels/s3k-aiz1-sonic.md#knuckles-opening-on-angel-island)
covers the coconut reaction, Start on either pad, rewind and taking
control at the palm in both widescreen modes. Route checks go left to
the waterfall and right past the first patrol and spikes. They also
cover retries with and without a star post.
The remainder of the Knuckles route still needs a full matrix.

The [Angel Island console check](../architecture/validation/levels/s3k-aiz1-sonic.md#console-output-during-the-intro)
covers the first track and palette changes with Sonic and Tails at 320
pixels. Other widths, teams and donors remain open.

The [Angel Island Act 1 rewind check](../architecture/validation/levels/s3k-aiz1-sonic.md#rewinding-the-intro-terrain-swap)
follows Sonic and Tails from the plane intro through the first terrain
change. It checks the spike and spring art against the ROM and compares
the tiles and rendered scene on repeated runs. The [Blue Spheres return
check](../architecture/validation/levels/s3k-aiz1-sonic.md#ring-visibility-after-blue-spheres)
also checks that the first ring on the slope draws and can be collected
in native widescreen.

The [Angel Island ledges](../architecture/validation/levels/s3k-aiz1-sonic.md#collapsing-platform-replay-check)
and [Hydrocity bars](../architecture/validation/levels/s3k-hcz1-sonic.md#broken-bars-in-native-widescreen)
share a check that broken objects stay out of both margins until a new
instance loads, including after rewind.

[Knuckles’ Act 1 sky](../architecture/validation/levels/s3k-aiz1-sonic.md#knuckles-sky)
covers the star-post restart and collision on both paths across the act.
At [Knuckles’ solo start](../architecture/validation/levels/s3k-aiz1-sonic.md#hud-during-the-first-camera-move-with-knuckles),
the first camera move checks both HUD anchors in interpolated and exact
16:9 pictures. It leaves later camera locks and rewind open.
The [miniboss fire curtain check](../architecture/validation/levels/s3k-aiz1-sonic.md#miniboss-fire-curtain)
follows Knuckles through the Act 2 reload with and without a prepared level.
It also ends a game during the redraw and checks that Sonic and Tails
start Act 2 without the previous game's flames.

In Sonic 1, `TestFixedSlotShieldReplacementRestore` collects two shields
during the object loop. Each restore mode must return one live shield in
slot 6, bound to the player. The all-emerald Spring Yard 3 recording
exercises the same replacement at row 7959. Restoring at row 9850 keeps
the live shield. Movement alone passed even when the shield disappeared.
The check leaves the animation phase on repeat pickup unverified.

The individual act matrices record other affected contacts and transitions.
In Aquatic Ruin 2, `TestS2ArzArrowGraphRewind` rewinds before and after
an arrow leaves the pillar. It checks the firing boss and eyes, flight
in both directions, riding the embedded arrow and falling off. It also
checks defeat and both allocation limits. With no free slots the random
seed stays put. With one slot the eyes appear at the chosen height and
the arrow stays out of play. These checks use selected positions and
leave a complete fight open.

The [Sonic 2 graphics checks](../architecture/validation/trace/2026-12-14-five-game-trace-validation.md#sonic-2-graphics-queue-clears)
cover both all-emerald movies, both Emerald Hill halfpipes and the direct
special-stage start. The pixel control exercises a queued playable tile
through a fade, a discard, a drain and a rewind.

`TestSonic2SpecialStageEjection` takes Sonic alone and with Tails from
Emerald Hill 1 through the first halfpipe, results and back to the level.
It credits rings to test each gate one ring short and at the exact target.
Only the win awards an emerald and advances the stage. The test starts at
stage entry, leaving the star-post approach and later halfpipe losses open.
For recorded runs, `TestTraceRunBoundaryComparator` checks the emerald
count against the rings still needed when the finish flag first appears.
That observation can fall on a lag frame after the logical finish.
The live emerald count must also match the recorded return.

For the REV01 check in BizHawk 2.11, play the first 3,795, 5,715 or
7,315 input rows of `s2-ehz-halfpipe-roundtrip.bk2` from power on, then
release both pads. The three runs finished with 22/40, 65/80 and 121/140
rings. Each went through Obj6F and returned to Emerald Hill 1 with the
first stage still selected. Both hands counted down 48 object passes
after the music fade began. The Emerald used its own 80-pass countdown
without a hand. Keeping the first 9,200 rows gave 161/140 rings, one
emerald and the second stage on the next visit.

The [launcher checks](../architecture/validation/trace/2026-12-14-five-game-trace-validation.md#visual-playback-through-the-production-game-loop)
cover the Angel Island plane start, Hidden Palace title handoffs,
Scrap Brain’s underwater exit, both Sonic 2 death restarts and the
final graphics submissions after Death Egg. The [moving-ring audit](../architecture/validation/trace/2026-12-14-five-game-trace-validation.md#moving-rings-in-the-continuous-movie)
covers the recorded Sonic and Tails route through Marble Garden,
Mushroom Hill, Flying Battery and Lava Reef. Separate Mushroom Hill
routes and mid-pass differences remain outside that result.
Unrecorded routes, alternate entries, exhaustive configurations and the
remaining rewind and rendering checks retain their existing scope.

The [Boss Rush encounter matrix](../architecture/designs/2026-12-12-boss-rush-cartridges.md#sonic-1-and-sonic-2-encounter-matrix)
tracks seven Sonic 1 and eleven Sonic 2 approaches, including the shared
Death Egg retry. The [continuous track checks](../architecture/designs/2026-12-12-boss-rush-cartridges.md#continuous-track-results-13-december)
also cover the change of cartridge. The [Angel Island and Flying Battery
matrix](../architecture/designs/2026-12-12-boss-rush-cartridges.md#angel-island-to-launch-base-and-flying-battery)
covers both reloaded maps, Knuckles' route and the linked Launch Base
and Flying Battery fights. The [later approaches](../architecture/designs/2026-12-12-boss-rush-cartridges.md#later-approaches)
add the three endings, both Death Egg exits and extended waits.
The [native runway checks](../architecture/designs/2026-12-12-boss-rush-cartridges.md#native-runway-banks)
cover the level artwork above and below each exit, floor contacts
across the repeat, the short room extensions and both output widths.
The [exit and monitor checks](../architecture/designs/2026-12-12-boss-rush-cartridges.md#native-monitor-and-defeat-timing)
exercise the escape with Right held through the last visible ship
frame, centred Green Hill, Emerald Hill and Angel Island arenas,
the final Angel Island destruction, three cartridge-specific underside
contacts and the delayed reward on running and held approaches.

The [Hard route matrix](../architecture/designs/2026-12-12-boss-rush-cartridges.md#hard-boss-rush)
adds separate expectations for the hosted variants. Check arena entry,
attacks and recovery, exits, linked retries, flight fuel and record isolation.
`TestBossRushIsland.hardThroughResults` covers route continuity with
assisted hits. `TestBossRushHardInputs` replays recorded button presses
from a cold launch through results, including both halves of each linked
fight. Run all legal choices with `-Dopenggf.test.allBossRushInputs=true`.
At 800 pixels, the Hill Top exit can keep part of the native hillside
in view after the first wrap. Check those columns against the original
map and the repeated floor against its donor bank. The Normal regression
`TestBossRushIsland.wideFlyingBatteryApproachKeepsTheRotatingPlatformsOutOfTheRunway`
crosses from Launch Base to the cage fight at the same width.
These runs leave stock cartridge coverage and hands-on balance checks
as separate obligations.

The [Hydrocity](../architecture/validation/levels/s3k-hcz2.md#rewind-during-arena-entry)
and [IceCap](../architecture/validation/levels/s3k-icz-act2.md#rewind-during-arena-entry)
boss tests now also cover a rewind partway through the camera lock.

The [wide arena checks](../architecture/designs/2026-12-12-boss-rush-cartridges.md#wide-boss-arenas)
cover camera and player walls in ordinary Green Hill, Chemical Plant,
Emerald Hill and IceCap fights and on the hosted routes.
`TestOrdinaryBossCamera` covers the Sandopolis escape, the Launch Base
[arena lock and countdown](../architecture/validation/levels/s3k-lbz-act2.md#rewinding-the-launcher-countdown),
pan and launch, Marble Garden camera step and ship across rewind,
and the Flying Battery lock at 640 pixels, including a resize during
the lift. Full fights and comparisons with native play remain on each
act's matrix.

The [Launch Base laser and tunnel checks](../architecture/validation/levels/s3k-lbz-act2.md#restoring-the-laser-and-exhaust)
cover contact and spray lifetime after rewind in Act 2 and compare
the [Act 1 smoke](../architecture/validation/levels/s3k-lbz-act1.md#tunnel-exhaust-after-rewind)
with uninterrupted play.
The Launch Base [Act 1](../architecture/validation/levels/s3k-lbz-act1.md#releasing-live-rewind)
and [Act 2](../architecture/validation/levels/s3k-lbz-act2.md#releasing-live-rewind)
checks compare the whole rewind registry on release and after replaying the same input.

The [combined routes](../architecture/designs/2026-12-12-boss-rush-cartridges.md#selecting-games-and-finishing-a-combined-run)
run all 49 Sonic fights and 41 Tails fights from setup through the
last split, including the three forward changes of cartridge across
the different game selections. These checks cover positioned entries,
scripted last contacts, special resolutions and transfers at 320 and
426 pixels. Full fights, the Labyrinth climb, other teams and native
comparisons stay with each act's existing matrix.
The [Marble Garden spiral](../architecture/validation/levels/s3k-mgz-act1.md#spiral-contact-2026-12-17)
now has an interaction check for two exits, including one after rewind.

The [240-line checks](../architecture/designs/2026-12-12-boss-rush-cartridges.md#240-line-approaches)
run the Marble Garden rescue and compare the Sky Sanctuary arena
margins before and after the HUD in Sonic's and Knuckles' routes.

The [Marble Garden escape](../architecture/validation/levels/s3k-mgz-act2.md#escape-ship-and-drill-debris-2026-12-17)
checks both end bosses, including a full object table and a rewind after the last hit.

S3K character events have focused ROM-backed checks for the
[MGZ2 lift entrances, movement and redraw](../architecture/validation/levels/s3k-mgz-act2.md#obligations),
[ICZ1 Tails intro](../architecture/validation/levels/s3k-icz-act1.md#obligations),
and [LBZ1 camera adjustment](../architecture/validation/levels/s3k-lbz-act1.md).
The act matrices retain their route, viewport and configuration obligations.

The [IceCap miniboss and snow checks](../architecture/validation/levels/s3k-icz-act1.md#miniboss-slots-and-snow-after-rewind-2026-12-16)
cover partial allocations, interruption during the rise, defeat and rewind
after the emitter retires. Team freezer state remains a separate comparison.

[IceCap sinking and shaking platforms](../architecture/validation/levels/s3k-icz-act2.md#an-offscreen-rider-on-the-sinking-platform-16-december-2026)
now have separate checks for which rider can start a movement and
what happens when the camera leaves Tails behind.

IceCap object maintenance (2026-12-01) adds focused checks for the
[swing return and ice-cube balance](../architecture/validation/levels/s3k-icz-act1.md#swing-return-and-ice-cube-balance-2026-12-01).
The wider viewport, roster, donor and native presentation obligations remain open.

Focused checks cover the
[Launch Base tunnel exit](../architecture/validation/levels/s3k-lbz-act2.md#automatic-tunnel-exit-2026-12-01)
and [Flying Battery transformation landing](../architecture/validation/levels/s3k-fbz-act1.md#super-transformation-on-a-landing-2026-12-01).
The [Angel Island](../architecture/validation/levels/s3k-aiz1-sonic.md#release-route-checks-2026-12-16)
and [Hydrocity](../architecture/validation/levels/s3k-hcz1-sonic.md#release-route-checks-2026-12-16)
Act 1 matrices describe the 26 exact-candidate checks. Only Hydrocity arena
admission spans all five menu widths.

Hydrocity Knuckles animation has a fresh-entry witness for the first
`Animate_Knuckles` dispatch and a slide-detach witness using the native
animation profile. The [strict replay checks](trace-frontier-log.md#2026-12-02--hydrocity-knuckles-animation)
cover the opening and slide passages in the Mega and Knuckles Super Emerald
routes. Full campaign playback, native pixels and other team configurations
remain open.

The [Hydrocity 2 boss check](../architecture/validation/levels/s3k-hcz2.md#last-hit-during-a-turbine-spin)
covers a final hit during spin-up and replays the fan and housing after rewind.
The [ship check](../architecture/validation/levels/s3k-hcz2.md#escape-after-a-moving-hit)
replays the killing pass and the following 348 updates.

The [Hydrocity 2 fan check](../architecture/validation/levels/s3k-hcz2.md#fan-platforms-during-creator-callbacks-2026-12-16)
covers the player’s standing reference, stock bubbles and mod ownership
through a forced reconstruction. The full creator course is still untested.

Hydrocity Act 1's [intro spring handoff](../architecture/validation/levels/s3k-hcz1-sonic.md#intro-spring-animation-handoff-2026-12-03)
has a focused contact and animation witness and strict solo-Tails campaign coverage.

The [solo carrier check](../architecture/validation/levels/s3k-mhz-act1.md#temporary-carrier-on-solo-entry-16-december-2026)
covers the jump out, the landing and removal of the temporary Tails at
native width. The Act 2 route has separate obligations.

Mushroom Hill miniboss and press lifecycles (2026-12-02): the
[Act 1](../architecture/validation/levels/s3k-mhz-act1.md) and
[Act 2](../architecture/validation/levels/s3k-mhz-act2.md) matrices track
leaf admission and motion, the boss-to-signpost slot transfer, and the press
switch's deferred retirement in both slot orders. The Sonic/Tails controller
route reaches Act 2 and passes its rewind checks. Both recorded MHZ frontiers
advance. Other configuration and native presentation obligations remain open.

The [Act 2 Madmole check](../architecture/validation/levels/s3k-mhz-act2.md#madmole-leaving-the-screen)
follows the body through rewind with its cap present, absent or next
to a second cap. The drill survives the body's last turn.

The [Mushroom Hill entry check](../architecture/validation/levels/s3k-mhz-act1.md#cartridge-entry-and-rival-art)
checks the rival placement and both sets of intro art with and without
Sonic 3 attached. The standalone start normally bypasses the placement.

The [Mushroom Hill riders](../architecture/validation/levels/s3k-mhz-act1.md#riding-and-releasing-objects-16-december-2026)
and [press and boss chase](../architecture/validation/levels/s3k-mhz-act2.md#the-press-and-the-boss-chase-16-december-2026)
checks cover the pulley, release of both players, redraw and ship
escape. The three recorded loading schedules have an independent
slot comparison. Other widths, Knuckles and unrelated object lifetimes
remain open.

The [standalone S&K ring check](../S3K_KNOWN_DISCREPANCIES.md#standalone-cartridge-qualification-boundaries)
starts beside Mushroom Hill Act 1's third giant ring. Sonic loses the
first stage at 320 pixels and clears each of the seven boards on separate
visits at 400 pixels. Each clear awards just that board's Chaos Emerald.
After the results screen Sonic returns at the ring's centre and the ring
stays collected. A continuous route from the act start remains open.

The Mushroom Hill [fresh starts](../architecture/validation/levels/s3k-mhz-act1.md#controller-routes-into-playable-act-2-2026-12-16)
include three 320-pixel rosters and an 800-pixel solo run. Three
[fixed inputs from Act 1 into Flying Battery](../architecture/validation/levels/s3k-mhz-act2.md#both-acts-from-the-first-controller-poll-2026-12-16)
check exact movement through the chase and capsule. The first movement
differences after results, the team ring history and the distinct ship
dispatch orders are recorded alongside the seven route checks.

The [standalone S&K title demos](../architecture/validation/levels/s3k-mhz-act1.md#standalone-title-demos)
enter Mushroom Hill at post 1, then play Flying Battery, Sandopolis and
a Special Stage. The locked-on title keeps its own rotation.

The [Mushroom Hill pollen burst](../architecture/validation/levels/s3k-mhz-act1.md#pollen-under-slot-pressure-2026-12-17)
checks both acts' shared particle spawner with room for part of a burst.

The Mushroom Hill [miniboss seed](../architecture/validation/levels/s3k-mhz-act1.md#miniboss-interrupt-seed--2026-12-03),
[leaf-blower Switch and carriers](../architecture/validation/levels/s3k-mhz-act2.md#leaf-blower-switch-and-lift-dispatch--2026-12-03),
and [ship escape](../architecture/validation/levels/s3k-mhz-act2.md#ship-escape-facing--2026-12-03)
have focused first-dispatch and rewind checks. The
[ship redraw](../architecture/validation/levels/s3k-mhz-act2.md#ship-foreground-redraw--2026-12-03)
checks intermediate state, propeller art admission, and the launch gate. ZoneSlice and MHZ9 reach
later comparison frontiers. The wider route and presentation obligations
remain open.

The Mushroom Hill [signpost dispatch](../architecture/validation/levels/s3k-mhz-act1.md#miniboss-signpost-results-dispatch--2026-12-03)
has a focused defeat-to-results witness covering the landed countdown and
the grounded victory pose on allocation. ZoneSlice covers the signed Tails
lock and results art on the following object passes.

The Mushroom Hill [Knuckles entry check](../architecture/validation/levels/s3k-mhz-act1.md#knuckles-falling-intro--2026-12-03)
covers the falling pose during setup and gravity on the first gameplay pass.

The Mushroom Hill Act 2 [slope-repel check](../architecture/validation/levels/s3k-mhz-act2.md#walking-pose-at-slope-repel--2026-12-03)
covers the directional pose on the first locked pass and its animation
through the lock in ZoneSlice.

The [level pollen burst](../architecture/validation/levels/s3k-mhz-act1.md#first-movement-of-a-level-pollen-burst)
now gains speed before entering drift. The paired opening keeps its
random state through the miniboss's own reseed. Recovery of spilled
rings requires independent checks of the clock and slot order.

The Mushroom Hill [cap phase check](../architecture/validation/levels/s3k-mhz-act2.md#mushroom-cap-phase-at-the-act-2-handoff--2026-12-03)
covers the Act 2 counter reset, its first ordinary animation tick,
and the rider height on the resulting cap motion in ZoneSlice.
The [arena helper check](../architecture/validation/levels/s3k-mhz-act2.md#arena-helper-positions-before-player-contact--2026-12-03)
covers live X publication before the next player touch scan.
The [post-ship walkoff check](../architecture/validation/levels/s3k-mhz-act2.md#capsule-contact-during-post-ship-walkoff--2026-12-03)
covers the scripted jump press when Sonic pushes against the capsule.
The [swing-vine return check](../architecture/validation/levels/s3k-mhz-act2.md#swing-vine-return-through-rest--2026-12-04)
covers the released vine's zero crossing and the next grab in the solo
Tails MHZ4 segment.

The [Mushroom Hill Act 2 arena art checks](../architecture/validation/levels/s3k-mhz-act2.md#arena-pillar-and-spike-art--2026-12-02)
cover the two camera-gated KosM submissions for each native player mode and
the resident Pillar pattern upload. The
[arena layout and pollen check](../architecture/validation/levels/s3k-mhz-act2.md#arena-layout-and-pollen-retirement--2026-12-03)
covers the removed foreground row, layout rewind, and the results slot after
pollen retirement.

The Mushroom Hill [Act 1 jump](../architecture/validation/levels/s3k-mhz-act1.md#mushmeanie-terminal-animation--2026-12-02)
and [Act 2 relaunch](../architecture/validation/levels/s3k-mhz-act2.md#mushmeanie-relaunch--2026-12-02)
checks cover Mushmeanie's terminal animation and shell rewind. Both r7
Knuckles traces advance. Their later combat and entry mismatches remain open.

Launch Base Act 2 has focused checks for [linked boss platform carry](../architecture/validation/levels/s3k-lbz-act2.md#bobbing-boss-platform-carry-2026-12-01)
and [spike-ball launch and finale rewind](../architecture/validation/levels/s3k-lbz-act2.md#spike-ball-launch-and-finale-rewind-2026-12-01).

The [Launch Base launcher check](../architecture/validation/levels/s3k-lbz-act2.md#passing-above-the-launcher)
covers the upper bypass and a later camera entry into the arena,
including rewind on either side of setup.

The [Flying Battery pair](../architecture/validation/levels/s3k-fbz-act1.md#sonic-and-tails-through-the-act-transition-16-december-2026)
now has fresh Act 1 input replays through the boss, signpost, results
and Act 2 control at 320, 352, 400, 528 and 800 pixels. The 800-pixel
platform has a separate restore and retirement check. Six independent
[Act 2 inputs](../architecture/validation/levels/s3k-fbz-act2.md#fresh-approaches-to-sandopolis-16-december-2026)
reach the Sandopolis request with the same team at all five widths
and Knuckles at 320. The 528 and 800 pixel team movies in both acts
now account for the wider TechnoSqueek range. Continuous two-act play,
other solo routes and donor combinations remain separate obligations.

Additional focused checks cover [Flying Battery powered balance](../architecture/validation/levels/s3k-fbz-act1.md#powered-edge-balance-2026-12-01)
and [IceCap swing landings and Star Pointer activation](../architecture/validation/levels/s3k-icz-act1.md#fresh-swing-landings-and-star-pointer-activation-2026-12-01).
Replay and component checks also cover
[Launch Base turret explosions and spilled rings](../architecture/validation/levels/s3k-lbz-act2.md#turret-explosion-timing-and-spilled-rings-2026-12-01)
and [IceCap push state at the landing edge](../architecture/validation/levels/s3k-icz-act1.md#swing-platform-push-at-the-landing-edge-2026-12-01).
Focused checks also cover [Launch Base defeat explosions and launch sequencing](../architecture/validation/levels/s3k-lbz-act2.md#defeat-explosions-and-launch-sequencer-2026-12-01)
and [Flying Battery's spindash drop-off beside spikes](../architecture/validation/levels/s3k-fbz-act1.md#spindash-release-at-a-drop-off-2026-12-01).
The [Big Arm floor checks](../architecture/validation/levels/s3k-lbz-act2.md#big-arms-floor-and-camera-limits)
cover changing the camera limits with a full object table, the next
explosion and rewinding while the limits are moving.

The [Death Egg launch](../architecture/validation/levels/s3k-lbz-act2.md#rewinding-the-death-egg-launch)
now has repeated restores while the engines fire, during the explosions,
as the ship rises and after the boss disappears.

The [Launch Base collapse and sign windows](../architecture/validation/levels/s3k-lbz-act1.md#collapse-and-signpost-allocation-16-december-2026)
cover four entrances to the Act 1 fight with limited-space and rewind
controls. [Mushroom Hill](../architecture/validation/levels/s3k-mhz-act1.md#sparkles-on-the-falling-sign-16-december-2026)
records the sparkle's position and lifetime. The slot comparisons
sample the cartridge and leave differences elsewhere in the level.

Replay and component checks exercise the [Launch Base trigger bridge](../architecture/validation/levels/s3k-lbz-act1.md#trigger-bridge-retained-visibility-2026-12-02),
[Marathon Hill camera handoff](../architecture/validation/levels/s3k-lbz-act2.md#fresh-camera-at-the-marathon-hill-handoff-2026-12-02),
[Flying Battery vertical cage](../architecture/validation/levels/s3k-fbz-act1.md#vertical-wire-cage-secondary-rider-2026-12-02),
[IceCap slide timing](../architecture/validation/levels/s3k-icz-act1.md#ice-slide-after-camera-sampling-2026-12-02),
and [IceCap frost capture and puff retirement](../architecture/validation/levels/s3k-icz-act2.md#frost-capture-around-the-bottom-solid-2026-12-02).
Additional checks cover the [IceCap platform input gate](../architecture/validation/levels/s3k-icz-act1.md#path-follow-platform-input-gate-2026-12-02),
[Super ring drain during cup ejection](../architecture/validation/levels/s3k-lbz-act1.md#super-ring-clock-during-cup-ejection-2026-12-02),
and [wire cage horizontal lifetime](../architecture/validation/levels/s3k-fbz-act1.md#wire-cage-horizontal-lifetime-2026-12-02).
The [IceCap lightning shield check](../architecture/validation/levels/s3k-icz-act1.md#breakable-ice-and-the-lightning-shield-2026-12-16)
covers ring motion on both sides of breakable ice in the object table.

The [Penguinator touch check](../architecture/validation/levels/s3k-icz-act1.md#penguinator-touch-activation-2026-12-02)
covers contact before and after patrol initialization.
The [Launch Base setup check](../architecture/validation/levels/s3k-lbz-act1.md#orbinaut-setup-and-rolling-drum-handoff-2026-12-02)
covers Orbinaut allocation and the rolling-drum handoff.

The [Mushroom Hill Act 2 arena art checks](../architecture/validation/levels/s3k-mhz-act2.md#arena-pillar-and-spike-art--2026-12-02)
cover the two camera-gated KosM submissions for each native player mode and
the resident Pillar pattern upload. The
[arena layout and pollen check](../architecture/validation/levels/s3k-mhz-act2.md#arena-layout-and-pollen-retirement--2026-12-03)
covers the removed foreground row, layout rewind, and the results slot after
pollen retirement.

The Mushroom Hill [Act 1 jump](../architecture/validation/levels/s3k-mhz-act1.md#mushmeanie-terminal-animation--2026-12-02)
and [Act 2 relaunch](../architecture/validation/levels/s3k-mhz-act2.md#mushmeanie-relaunch--2026-12-02)
checks cover Mushmeanie's terminal animation and shell rewind. Both r7
Knuckles traces advance. Their later combat and entry mismatches remain open.

S2 native debug placement uses focused EHZ1 controller, cursor acceleration,
rewind and sidekick collision checks, a CPZ1 tube entry control, SCZ1 camera
bound restoration and the chip-backed EHZ1 sound-test launch for Knuckles.
`TestSonic2SkyChaseDebugPlacementGameplay` plays SCZ1 from its ordinary start
through the Tornado scroll, placement entry and exit, the live-bottom pit
death and rewind. Full-chip KiS2 reaches placement through the title after an
idle attract demo; a tier-one boot keeps the stock placement rows.
The retail sound test also covers an ordinary act load after reopening the menu. The ROM catalogue test checks all list aliases and
row ordering. The [remaining debug placement coverage](known-bugs.md#s2-debug-placement-object-and-gate-coverage)
includes unimplemented factories, additional viewport/team combinations,
slot exhaustion and native recordings.

Wing Fortress runtime art: `TestSonic2RuntimePlcRendererRefresh` checks the
resident propeller tiles through request, the Tornado body's 27 service passes,
the first three thruster writes and mid-write rewind.
`TestSonic2PlcSharedArtRendering` checks the
six-pattern VBlank against the existing animal and explosion mappings with EGL.
The positioned propeller and early thruster are controlled witnesses. In both
stock WFZ traces the thruster child arrives after its cue drains. The tests
leave full-route pixel parity and other preloaded sprite sheets open.

[Tails’ return to the screen](../../src/test/java/com/openggf/sprites/playable/TestSidekickCpuControllerRewindCapture.java)
covers a Sonic 2 flight with two updates left on the off-screen timer.
It checks the target, movement and timeout on both sides of a rewind.
[The routine change after Sonic dies](../../src/test/java/com/openggf/sprites/playable/TestRespawnStrategies.java)
keeps the timer too. In Chemical Plant Act 1 with Knuckles and Tails,
rewinding one, six or 519 updates from the same point reproduced both
players’ movements in reverse and on release.

[Other team entries](../../src/test/java/com/openggf/sprites/playable/TestSidekickRespawnStrategyRewind.java)
cover Sonic looking for a floor and jumping back in, and Knuckles
gliding and dropping. These checks use the computer-controlled partner.
Manual control during the approach and team switches remain open.

In `TestCheckpointStarpostGraphRewind`, a player with 50 rings activates a
Sonic 2 checkpoint. The test rebuilds both posts at the same coordinates,
checks the orbit of all four stars twice and enters a Special Stage.
It checks sidekick contact, expiry of the moving ball and removal of the
original post separately. The Sonic 1 and Sonic 3 & Knuckles cases cover
a turn of the ball and the restored bonus star type. They stop before entry.
In the Knuckles Chemical Plant 2 recording, check the input immediately
after the last level update too. The movie requests a Special Stage there.

S2 checkpoint and contact maintenance uses the stock EHZ1 return, both EHZ2
boss-to-results routes, both Sky Chase campaign segments and the Wing Fortress
level-select control. Focused fixtures cover the boss child slots, dormant
capsule checker rewind, landing lift and hit-flash collision restore. The
[frontier log](trace-frontier-log.md#2026-12-01---s2-checkpoint-rings-sky-chase-contacts-and-boss-slot-order)
records the remaining campaign comparisons. Continuous run-chain replay,
whole-route rewind and additional viewport and team combinations remain open.

S2 Casino Night Act 2 has focused face coverage in
`TestCNZBossArtAndAnimation`. It checks the delayed first hit, later hits,
lead and extra partner damage, rewind and forward playback during a laugh,
the burnt face through takeoff and the published racing animation. The
400-pixel solo capture exercises contact and defeat. Other widths, donor
routes and a full team fight with rewind remain open.

`TestSonic2BossFaces` checks the drawn mappings for partner damage in
Emerald Hill, Chemical Plant and Aquatic Ruin Act 2, the drill grin in
Mystic Cave Act 2 and the laugh, hit and defeat in Metropolis Act 3.
These are focused object checks. Full team, viewport, donor and rewind
coverage of those fights remains open.

S2 Emerald Hill Act 2 has separate Stageplay pose coverage.
`TestStageplayObjectCastRom` captures all seven managed boss parts including
the off-camera drill, checks the visual proxy and seeks away and back.
`TestAbstractObjectInstanceRange` checks culling on both sides of capture.

S2 Emerald Hill Act 2 defeat rendering uses the stock Sonic and Tails
complete-emeralds recording. Trace row 2849 and the BizHawk 2.11 image at
BK2 row 59,881 show the same sprite-table publication. The comparison covers
the blast's grass overlap, the first-display delay and the chassis and far
wheel at the native scanline limits. Shared-art PLC rendering checks
also verified the VDP priority of all seven Obj58 frames after art publication.
The shared-art check does not cover full defeat routes for other bosses,
additional viewports and teams, or a rewind through the defeat sequence.

[Sky Chase camera checks](../../src/test/java/com/openggf/game/sonic2/scroll/TestSkyChaseCameraCopy.java)
cover the last visible pixel of a Turtloid shot and the adjacent miss,
the first descent, reversal, stop and rewind. Across five stock and
lock-on segments the live camera matches on 29,229 rows. The sprite
camera matches the preceding completed update on all 29,224 comparable
rows. The first update of each segment lacks that comparison. The checks
cover the foreground scroll words. Pixel comparisons and the remaining
reverse-travel placement differences are open.

Sky Chase ride transfers and Wing Fortress arena initialization add focused
checks for the Tornado's post-jump vertical tick, the case trigger boundaries,
and the platform and spike slot dispatches. Both stock level-select fixtures
serve as controls for the corresponding campaign segments. The
[frontier log](trace-frontier-log.md#2026-12-01---sky-chase-ride-transfers-and-wing-fortress-platform-release)
records the remaining route comparisons.

The [ring loss checks](../architecture/validation/levels/s1-s2-ring-dispatch.md)
cover the Star Light explosion, Casino Night placement and direct spike
contacts in Mystic Cave and Oil Ocean. Interrupted inputs and slot
identity are tracked separately.

The focused Sonic 2 death-pass checks cover the transition frame, continued
reserved-slot execution, previous-frame visibility, and rewind of the
display-only submissions. They exercise the same ordinary-level dispatch
used by the Sky Chase Seg25 death tail.

The [Hydrocity miniboss water column](../architecture/validation/levels/s3k-hcz1-sonic.md#miniboss-water-column-and-bonus-star-order-2026-12-16)
keeps its slot through sign handoff. Tails and Knuckles match the native
star positions before bonus entry. Standalone slot history, other child
families and wider approaches remain separate checks.

HCZ1 badnik score allocation (2026-11-22): the [HCZ1 matrix](../architecture/validation/levels/s3k-hcz1-sonic.md#badnik-score-popup-dispatch-2026-11-22)
records the native slot and movement on rows 417–418. Manager tests cover
both dispatch orders, a full object table and recreation between passes.
Other placements, routes and full-world rewind remain open.

The [Hydrocity rocket checks](../architecture/validation/levels/s3k-hcz1-sonic.md#rocket-slots-at-defeat-2026-12-17)
follow the four rockets, engine and exhausts through firing, slot pressure,
defeat and the sign handoff. The firing and handoff cases force object
recreation during rewind.

The [Hydrocity current and bar check](../architecture/validation/levels/s3k-hcz1-sonic.md#water-current-and-falling-bars-2026-12-16)
follows Knuckles through a star post, the conveyor and the falling pieces.
The [Act 2 handoff](../architecture/validation/levels/s3k-hcz2.md#act-change-and-air-bubbles-2026-12-16)
keeps the four live markers and all 2,563 subsequent air bubble samples
in their cartridge slots. The carrier and bounds checks cover restore and
a handoff with no retained controller. The [sign and base](../architecture/validation/levels/s3k-hcz1-sonic.md#signpost-and-base-after-results-2026-12-16)
check spans 49 exits. The [Jawz and blade checks](../architecture/validation/levels/s3k-hcz2.md#jawz-and-blade-impacts-2026-12-16)
cover the damage window and 68 impacts across six segments.

[Tidal Tempest and Quartz Quadrant](../architecture/validation/levels/scd-stages.md#underwater-contacts-and-the-quartz-quadrant-spider)
cover breathing, falling supports, projectile motion, prize payment,
spider hops and release from a web after rewind.

Temporal scroll matching (2026-11-16): [HCZ1](../architecture/validation/levels/s3k-hcz1-sonic.md#temporal-scroll-matching-2026-11-16)
and [HCZ2](../architecture/validation/levels/s3k-hcz2.md#temporal-scroll-matching-2026-11-16)
record 12 typed-publication motion checks, retaining event lifecycle, history,
rewind/load and rendered-pixel gaps. [CD stages](../architecture/validation/levels/scd-stages.md#motion-eligibility-maintenance-2026-11-16)
record CD interpolation enablement: all seven provider phases, positive profile
eligibility, PPZ frozen-scroll semantics and disc-backed Act 1 Present midpoint
pixels/state isolation in every zone. Other periods' pixels, wrap/swap/history
boundaries and native route certification remain inherited obligations.

AIZ1 background interpolation maintenance (2026-11-16): the
[AIZ1 matrix](../architecture/validation/levels/s3k-aiz1-sonic.md#background-interpolation-maintenance-2026-11-16)
records a positioned 180-pair pan regression for deformation-band continuity.
Cold routes, other acts/viewports/teams and native pixel parity remain inherited
obligations; whole-pixel slow-pan stepping is unchanged.

CNZ/SOZ screen-event maintenance (2026-11-15): the
[bounded audit](../architecture/audits/2026-11-15-s3k-low-zone-event-publication.md)
records CNZ2 death shake and SOZ shared shake/table/restore checks. The linked
act matrices retain broader viewport, donor/team and lifecycle gaps.

HCZ retained screen publication (2026-11-10): the
[HCZ2 matrix](../architecture/validation/levels/s3k-hcz2.md) records one event/capture
owner, fresh versus seamless initialization, previous-publication consumption,
signed redraw/shake continuation and the geyser's first-dispatch flag. Real P1/Tails
reads and complete registered-world held/refresh suffix replays have focused
witnesses. These positioned 320px Sonic/Tails checks do not establish cold-route,
run-chain, native pixel/audio, other viewport/donor/team or unobserved native
branch coverage. The retained native window discriminates X timing, not Y timing.


The [Stardust Speedway checks](../architecture/validation/levels/scd-stages.md#stardust-speedway-fireflies-and-race-sparks)
cover firefly retirement, repeated restores and which turn frees the
booster spark slot during the race.

Parent-linked rewind maintenance (2026-11-10): the Clamer and S1 badnik graph
witnesses named in the [rewind guide](../guide/contributing/rewind-system.md#ordinary-dynamic-objects-and-constructor-children)
check routine-spawned children against two nearby same-class parents, including
fresh reconstruction after Orbinaut satellite movement and metadata boundary/legacy
controls; the Clamer parents remain stationary.
These injected-service graph checks establish neither a native route trigger nor
act, viewport, donor/team or whole-route rewind coverage; those obligations remain
inherited. The Shellcracker graph checks add real owned spawning with a closer
decoy, explicitly verified warm reuse and forced fresh rebuilding, plus an independently
falling family after public parent retirement. The active null-parent unit checks
ordinary parent loss without claiming the native transition row's motion/timer.
Existing motion/gravity/timer order is untouched; the separately identified native
timing discrepancy remains uncorrected and no MTZ act or viewport breadth is certified.
These three hooks share an exact captured-ID lookup in the admitted population;
other proximity relinks remain unassessed. Saved-state and context record layouts
are unchanged. Scene-policy restore now retains the captured placed parent and
all eight exact-parent claws even when fresh admission is closed. A separate
placed constructor-family witness reproduced adoption of a child whose alive
parent was missing from live membership; restored population publication repairs
the parent itself. These checks cover forced rebuilding, repeated restore and
recapture, target versus future claims, and explicitly confirmed warm reuse of a
side-effect-free placement. Fresh unclaimed placement admission stays closed.
The existing retired-body graph witness retains independent falling-piece and
expiry coverage; a captured parent is no longer incorrectly treated as absent.
These injected-service checks certify no scene or native route parity.
A Shellcracker body unloaded off-screen
without destruction may also leave extending claws whose behavior changes after
rewind; the destroyed-parent witness does not establish that inherited case.
The Clamer constructor probe still requires a live Clamer before its hook can run.

[Sonic CD stage controls and time travel](../architecture/validation/levels/scd-stages.md#restoring-control-and-future-choices)
cover the title card, signpost and giant ring across rewind, plus a
New Game run to Palmtree Panic's Good Future boss with both generators
destroyed. Load Game retains the zone credit after the boss-clear
callback. The full input route and boss fight remain open.

[Fixed-period hosted acts](../architecture/validation/levels/scd-stages.md#fixed-period-hosted-acts)
cover the time post, giant ring, charged moves and campaign save isolation
in Palmtree Panic 1 Present. The mod's controller route reaches the next act.

[Quartz Quadrant and Wacky Workbench riders](../architecture/validation/levels/scd-stages.md#quartz-quadrant-and-wacky-workbench-riders)
check which object carries Sonic on bridges, platforms and seesaws.
The same group checks release from the freezer and moving hazards.

The [Sonic CD results tally](../architecture/validation/levels/scd-stages.md#rewinding-the-results-tally) has a signpost restore check
in Stardust Speedway and a live rewind through to Palmtree Panic act 2.
The flower capsule still needs a corresponding transition check.

The [Collision Chaos drum and Wacky Workbench spark checks](../architecture/validation/levels/scd-stages.md#when-animated-tiles-control-movement-and-damage)
pair platform travel and damage with the active tile animation. They
also cover rewind across an animation change.

[Wacky Workbench floor timing](../architecture/validation/levels/scd-stages.md#electric-floor-timing-after-rewind)
checks the electric floor and a bounce platform after discarding
two seconds of play. The Act 3 checks rewind from the fight to the
active floor in both futures. The full defeat palette transition
remains open.

Sonic CD donor hosting (2026-11-16): the existing [stage matrix](../architecture/validation/levels/scd-stages.md#cartridge-donor-hosting-2026-11-16)
records six cartridge-character R11A movement combinations, a Sonic 1 peel-out
witness and reverse-direction boot coverage for the three cartridge games.
That reverse coverage includes Green Hill's timed dash with disc FM audio and
Marble Garden's timed dash-trigger arming. The
[Mushroom Hill vine](../architecture/validation/levels/s3k-mhz-act1.md#sticky-vine-with-donated-movement),
[Death Egg turbine](../architecture/validation/levels/s3k-dez-act1.md#donor-coverage-for-the-turbine-route),
[IceCap segment column](../architecture/validation/levels/s3k-icz-act1.md#segmented-column-donor-contact),
[Lava Reef dash lift](../architecture/validation/levels/s3k-lrz-act1.md#dash-lift-with-donated-movement)
and [Toxomister gas](../architecture/validation/levels/s3k-lrz-act2.md#toxomister-escape-with-donated-movement)
now have focused donor coverage. Full donated routes, periods, teams and
viewports remain open.

The [Tidal Tempest damage cases](../architecture/validation/levels/scd-stages.md#tidal-tempest-damage-and-lost-rings) follow the lost rings and
the next missile through both idle boss fights. The recordings are
local. The allocation and pickup tests run without a disc.

[Palmtree Panic and Quartz Quadrant](../architecture/validation/levels/scd-stages.md#palmtree-panic-and-quartz-quadrant-object-order-2026-12-16)
check the ring bank, dynamic slot changes, nearby positions and the restored scorpion family.

[Metallic Madness moving parts](../architecture/validation/levels/scd-stages.md#metallic-madness-moving-parts-and-contact)
have repeated restore checks for rider contact, damage, beam and blade
timing and the Scarab's links after defeat.

[Japanese and European Sonic CD stages](../architecture/validation/levels/scd-stages.md#japanese-and-european-releases)
have opening and rewind checks across 70 stage programs and five aspect
ratios per release, plus Palmtree Panic campaign, time travel and attract
mode checks. The USA route recordings cover only the USA release.

Sonic CD stages (2026-11-13): the [Sonic CD stage matrix](../architecture/validation/levels/scd-stages.md)
records, for all 70 USA stage programs, which are certified by a native full-act
route to their end, which by a 14-second fixture only, and the boss recordings.
Act 1 Bad Future and act 2 Past and futures have fixture evidence only; widths,
rewind spots and lifecycle obligations are largely unassessed. The
[2026-11-15 playtest follow-up](../architecture/validation/2026-11-15-sonic-cd-playtest-fixes.md)
records focused object, PPZ background, suspension, audio and rendered results
evidence, completed composed checks and matched-baseline attribution. Broad
smoke remains FAILED with input/skip gaps; end-to-end rewind and user acceptance
remain pending. These
checks do not advance the historical route totals.

[Sonic CD moving supports and hazards](../architecture/validation/levels/scd-stages.md#rewinding-moving-supports-and-hazards)
covers individual restores on eight USA stage programs, including the
Palmtree Panic 2 and Tidal Tempest 2 doors. Longer routes,
other time periods and other viewport widths remain open.

[Sonic CD wall, floor and glass fragments](../architecture/validation/levels/scd-stages.md#after-a-wall-breaks-or-a-floor-falls) have repeatable
checks for movement, animation and slot order after rewind.

Palmtree Panic's vertical tunnel door ($35) uses the USA disc's two mappings
and twelve patterns in all eight act 1 and 2 programs. The R11A constructed
check covers the silent first trigger, the 32-update reset, side contact, and
rewind while open. The native R11A fixture matches its spawn in slot 32 at level
frame 556. The R12A native full-act movie passes the placed door at
`($24BC,$02E0)`. The disc and OpenGGF agree on the closed and open sprite
regions at trace rows 3165 and 3166. The placement masks select no active door
in R11B. Passage and frame-by-frame picture evidence cover R12A.

[Palmtree Panic and Collision Chaos](../architecture/validation/levels/scd-stages.md#the-swing-and-the-collision-chaos-chase)
check the swing rider, chase height, facing and links after rewind.
The Present chase also replays across Amy’s capture and the palette change.
Related checks follow markers, warp trails and spike chains.

[Mystic Cave Act 1 sliding spikes and lost rings](../architecture/validation/levels/s2-mcz1-sonic-tails.md)
covers the mounting point, camera crossing and subsequent ring bounces
on the Sonic and Tails route. Other widths and competition remain open.

S2 Mystic Cave rotating crates ($6A): slot and rewind checks
cover each crate's final movement at both native-width horizontal unload
boundaries and the 528-pixel right-hand range limit. Exhausted, partial and full
admission exercise graph restoration, one-shot initialization and camera-return
respawn. The [two-player block-delete test](../../src/test/java/com/openggf/level/objects/TestNativeCompetitionOccupiedFullDelete.java)
covers the display flags of both children when they spill into the next block
and the x-flipped parent's block unloads. Natural slot exhaustion, player
contact on the retirement frame and
broader character, donor and viewport coverage remain open.

S2 Mystic Cave Act 2 drawbridge ($81) has
focused balance-flag and hinge-retirement coverage
and standing-rider and later monitor comparisons in the
[complete-emerald run chain](../../src/test/java/com/openggf/tests/trace/runs/TestS2CompleteEmeraldRunChain.java).
Both checks use the existing bridge state.
Drawbridge-specific rewind, viewport, donor and character breadth remain open.

The platform landing after the MCZ2 vine drop also has a
[raw animation and mapping check](../../src/test/java/com/openggf/level/objects/TestObjectSolidContactController.java)
for the Sonic 2 floor-reset tail.

S2 spikes ($36) have subtype-width coverage
and a stopped rider comparison in the MCZ2 complete-emerald replay.
Balance coverage for other orientations and characters remains open.

S2 swinging platforms ($15) have focused contact-height coverage
and a Tails landing comparison in the Mystic Cave Act 2 complete-emerald
replay. The height is derived from the existing platform configuration and
adds no rewind state. Rewind during rider contact and route checks in other
acts remain open.

S2 Oil Ocean oil ($07) and sliding spikes ($43) have focused checks for
[airborne release and continued carry](../../src/test/java/com/openggf/tests/TestOilSurfaceManager.java)
and paired retirement.
The complete-emerald act replays exercise Tails crossing from the oil into
air, Sonic clearing the fan tumble when he lands on oil, and the later
horizontal fan pass. A
[ground movement check](../../src/test/java/com/openggf/sprites/managers/TestPlayableSpriteMovement.java)
preserves the previous animation when a slide consumes directional movement.
Donor, viewport and contact rewind coverage remain open.

S2 Oil Ocean's
[launcher transfer check](../../src/test/java/com/openggf/game/sonic2/objects/TestOozLauncherInteractOwner.java)
breaks a floor block and follows the player from the invisible launcher
through two transport balls. It recreates the objects on rewind, checks
the restored link and verifies that only the ball moves the player after
the transfer. The check uses Sonic and does not cover simultaneous riders.

S2 Oil Ocean also has focused checks for a
[popping lid's grounded edge push](../../src/test/java/com/openggf/level/objects/TestSolidObjectManager.java)
and [touch suppression during Tails' deferred death fall](../../src/test/java/com/openggf/sprites/playable/TestSidekickCpuDespawnParity.java).
The Act 1 complete-emerald replay passes through the lid's tail artwork and
the airborne jump past a monitor after an oil launcher. Monitor contact checks
cover the missed contact and the floor reset on a landing. The Act 2 replay
compares the death fall and Tails' later rebound from the boss. Boss phase checks
exercise initial dispatch, spike-chain hitbox sampling, the retained timer
through weapon changes, and the killing-hit handoff to the defeat routine.
Other routes, viewport and donor combinations, and rewind through an active
hit countdown remain open.

Sonic 2 and Knuckles in Sonic 2 share the Metropolis long platform ($65).
`TestS2MtzLongPlatformCogGraphRewind` restores two cogs with the same
mounting point while only one platform moves. The draw frames must
follow each platform's own travel with and without placement reuse.
A departed platform's cog must stay in its slot and read zero travel.
The test covers the cog animation, leaving riding and platform timing
to the separate movement checks.

S2 Metropolis rotating platforms ($6E) have balance width coverage
and a stopped rider comparison in the Metropolis Act 3 complete-emerald
replay. Other subtype, route and rider rewind checks remain open.

S2 Metropolis spin tubes ($67) have capture input and unload coverage.
The complete-emerald Act 2 replay compares the delayed logical pad during
Tails' push response. Other teams, tube exits and mid-tube rewind remain open.

S2 Metropolis block spikes ($68) and Shellcracker ($9F) have focused
range anchor and target selection coverage.
The standalone Act 2 replay compares the later conveyor contact with the
resulting object slot allocation. More player configurations and rewind at
the range boundary remain open.

The [S2 Mecha Sonic check](../../src/test/java/com/openggf/game/sonic2/objects/bosses/TestS2MechaSonicGraphRewind.java)
starts in Death Egg, supplies the final hit and checks the music request and
window slot through defeat, scrolling away, restoring the cleared room and
replaying the fight. It also checks the published solo race exception.
Other teams, donors, widths and a full timed attempt remain open.

The S2 Death Egg Robot ($C7) has an
[initial head contact check](../../src/test/java/com/openggf/tests/TestDEZDeathEggRobot.java),
and complete-emerald campaign replay coverage for the ordinary fight route
(stock and KiS2). Mid-fight rewind and other teams remain open.

After Death Egg, `TestSonic2HeroesPresentation` checks the ending choice
when Tails takes over from Sonic and finishes with all seven emeralds.
`TestS2CreditsRendering` checks that each of the 21 pages and the final logo
draw on black. These checks leave the full switched boss route and pixel
parity with the cartridge open.

The [Sky Chase object order checks](../architecture/validation/levels/s2-sky-chase-object-order.md)
cover the jet, rider and both projectile lifetimes in Sonic 2 and
lock-on. See the matrix for the remaining reverse-travel and visibility
differences.

S2 Sky Chase Nebula bombs have slot-order and fall coverage.
The KiS2 restart and stock level-select replays compare the first eligible
touch. Bomb rewind and additional player configurations remain open.

In Sky Chase, a turn back across the same placement can leave two moving
enemies alive. The [returning placement checks](../../src/test/java/com/openggf/level/objects/TestSonic2ReturningPlacement.java)
cover both cursor directions, retirement of either copy, a full table and
rewind. The stock recording matches all 11,531 occupied ordinary slots on
614 completed samples. Four more stock and lock-on comparisons cover the
adjacent approaches and exits. Repeated forward allocation failures that
shift the saved index into another record remain unverified.

Hill Top seesaw landing speed and the lock-on Wing Fortress propeller have
complete comparisons on the affected campaign routes. The
[ring and object touch order check](../../src/test/java/com/openggf/game/sonic2/bumpers/TestNativeCompetitionTouchResponseOrder.java)
covers stock single-player and native competition. The lock-on Sky Chase
restart covers simultaneous placed-ring pickup and damage. Alternate
approaches, rewind on the collision row and continuous-run entry remain open.

Hill Top's Rexon rewind coverage exercises lowest-free head allocation and family links. The KiS2 Hill Top 1
replay compares the downstream monitor award and Super glide at the
signpost. Wing Fortress's catapult checks cover the jump pass, the next
pass after contact clears, and the stored standing mask after rewind.
Other approach timings and continuous-run entry remain open.

The [moving platform check](../architecture/validation/levels/s2-wfz-platforms.md)
compares the first allocation, landing and carry in both directions,
plus the catapult's launch, return and second trip.
Three recordings cover nearby platforms in Sonic 2 and lock-on play.
Folding with two riders and a full object table remain open.

Wing Fortress exercises the laser case opening script and restart through
both stock WFZ replays and the KiS2 replay covering the boss fight. The KiS2
Tornado checks cover the airborne input lock, the scripted jump and profile
restoration through rewind. The campaign compares the exit through the
grabber hold and Super ring exhaustion. The missing f2 pilot transfer
remains a recording coverage gap.

S2 Competition monitor outcomes (2026-11-09): eight cold-title EHZ1 fixtures
exercise P1 breaking for all eight outcomes and hold the award for six seconds.
The [bounded matrix](../architecture/plans/2026-11-07-s2-competition-parity.md#question-mark-monitor-outcomes-2026-11-09)
records engine/native evidence and inherited gaps. This certifies no new act.

S2 EHZ simultaneous jump release (2026-11-09): the
[bounded investigation](../architecture/plans/2026-11-07-s2-competition-parity.md#simultaneous-ehz-jump-release-2026-11-09)
adds a cold-ROM two-human spiral-jump prefix and independent-rider unit coverage.
Both integer trajectories match native through row 3202; physical lag, a new
planner-qualified route, act-2 inlet, pictures, viewport breadth and inherited
rewind/route obligations remain open. No additional act is certified.

The [Sonic 2 split-screen entry check](../architecture/plans/2026-11-07-s2-competition-parity.md#split-screen-entry-from-the-title)
follows both players into Mystic Cave, Emerald Hill and Casino Night from
the title at 320 pixels. The full routes and native picture gaps remain open.

S2 Competition (2026-11-08): the [Competition parity plan](../architecture/plans/2026-11-07-s2-competition-parity.md#route-and-act-obligations)
records the [CNZ object-display regression](../architecture/plans/2026-11-07-s2-competition-parity.md#cnz-object-display-follow-up-2026-11-09) and the EHZ/MCZ/CNZ and special-stage route obligations as an LTS-08
auxiliary-mode increment. Native state prefixes match for EHZ 1, MCZ 1, CNZ 1
and the competitive special stage up to the first native lag frame or open
frontier; act 2 routes, results, tiebreaker and native pictures beyond the
sampled cuts remain open. Participants are fixed by the ROM; viewport width is
unassessed and held rewind is off by decision. No act is certified. ROM-backed Competition HUD tests cover signpost pole/face
uploads and rewind, digit-five SAT mapping selection, and the interrupt-before-goal
timer boundary. Scattered-ring recollection remains V-int-origin dependent under
[S2 replay limits at sub-frame load boundaries](known-discrepancies.md#s2-replay-limits-at-sub-frame-load-boundaries);
progressive HUD pixels and integrated recollection remain lead qualification work.

The [Android follow-up](../architecture/audits/2026-12-04-android-touch-design.md#android-follow-up-2026-12-13)
exercised Mystic Cave 1 from the two-player menu through level entry,
movement, pause and shelf resume. Drawing the menu now preserves the player
camera. The route, picture and act obligations above remain open.

The [LRZ1 powered-form record](../architecture/validation/levels/s3k-lrz-act1.md#powered-release-and-run-animation--2026-12-01)
covers the Super Tails release and powered Knuckles landing route comparisons,
including the component movement and rewind witnesses.

The [Lava Reef falling spike record](../architecture/validation/levels/s3k-lrz-act1.md#falling-spike-landing-width)
covers the separate solid and landing widths and the Sonic + Tails edge landing.
The [dispatch check](../architecture/validation/levels/s3k-lrz-act1.md#falling-spike-solid-dispatch)
covers damage clearing on touchdown and side contact on the following pass.

The [Lava Reef miniboss hand-shot check](../architecture/validation/levels/s3k-lrz-act1.md#miniboss-hand-shot-contact-geometry)
covers touch at the projectile's native centre, including the miss just above it.

The [Lava Reef wall ride record](../architecture/validation/levels/s3k-lrz-act1.md#wall-ride-capture-state)
covers the rolling approach, capture state and unchanged rider position.

The [Lava Reef debris tests](../architecture/validation/levels/s3k-lrz-act1.md#boulder-and-crusher-debris)
cover the boulder's release at the edge of the screen, crusher slot
order, chip bursts under slot pressure and rewind. Both acts share the
code. The route and viewport gaps in their matrices remain open.

LRZ1 slab and crusher maintenance (2026-12-01): the
[Act 1 matrix](../architecture/validation/levels/s3k-lrz-act1.md#collapsing-slab-and-crusher-cleanup-2026-12-01)
records the collapse-pass rider, final release and crusher art submission
checks. Broader cold routes, viewport, donor and native presentation
obligations remain open.

The [Lava Reef Act 1 dispatch record](../architecture/validation/levels/s3k-lrz-act1.md#native-hazard-dispatch-2026-12-02)
covers Toxomister cloud allocation, fireball launcher visibility and
Fireworm initialization. The [puff-slot witness](../architecture/validation/levels/s3k-lrz-act1.md#toxomister-puff-slots)
checks that the cloud leaves lower slots free for later allocations.
The [Act 2 matrix](../architecture/validation/levels/s3k-lrz-act2.md#shared-hazard-dispatch-2026-12-02)
records the coverage and remaining breadth for the shared implementations.
The [sinking-rock transfer record](../architecture/validation/levels/s3k-lrz-act1.md#sinking-rock-rider-transfer-2026-12-02)
covers the rock-to-spring handoff and the adjacent jump-off and rewind checks.
The [miniboss drop and slam checks](../architecture/validation/levels/s3k-lrz-act1.md#miniboss-drop-and-slam-contact)
cover collision-list publication and the first solid dispatch. The complete
Lava Reef replay retains its earlier ring mismatch.
The [powered rock contact checks](../architecture/validation/levels/s3k-lrz-act1.md#super-tails-rock-side-contact)
cover the shared Angel Island and Lava Reef rock's side-break speed for
Super Tails and the powered Sonic shortcut. Broader cold-route, viewport
and donor checks remain open.
cover collision-list publication, the first solid dispatch, fractional height
across successive slams and the hit-flash push release. The complete Lava Reef
replay reaches its next ring mismatch. The standalone Sonic + Tails replay keeps
Tails's hurt animation through the rising top lift and the cartridge's
boss-defeat countdown. A moving platform's side push now ends when Tails
steps off its edge. Tails's first balance after a hurt landing faces the
cartridge's edge. An off-screen Iwamodoki restarts Tails's walk when he
returns. Swinging platforms stay loaded while their anchor is in range, and
the replay now first differs at row 38840, as the act hands over to the next
zone.

LRZ title-owned enemy art (2026-11-07): the [submission audit](../architecture/audits/2026-11-07-lrz-enemy-art-submission.md)
and [Act1](../architecture/validation/levels/s3k-lrz-act1.md) /
[Act2](../architecture/validation/levels/s3k-lrz-act2.md) matrices record the native
three-archive recipe, two-act title/queue/rewind regression and matched Knuckles /
Tails segment controls. The Knuckles `lrz_2` FIFO abort is resolved, with first
remaining error 604; no actual common baseline clean row gains ERROR. Its newly
observed suffix has no paired baseline, and broader coverage gaps remain inherited.

The [special stage save checks](../architecture/validation/levels/s3k-hpz-sanctuary.md#special-stage-saves-and-the-falling-crystal-2026-12-16)
cover results entry, return, reloading a saved file and the first falling
crystal. They distinguish the running act from the saved destination.

Fresh sanctuary load interval (2026-11-07): the
[MHZ handoff record](../architecture/validation/levels/s3k-mhz-act1.md#fresh-shrine-routine-frontier--2026-11-07)
reproduces all four current routine-zero fronts and separates native cleared
player slots from constructed engine state before the initial sprite scan.
The executed rejection is missing phase admission; titleless terrain-load
continuation and native initialization observations remain a shared load/timing
owner obligation. No runtime fix or wider route qualification is claimed.

The [ICZ2 end-boss dispatch record](../architecture/validation/levels/s3k-icz-act2.md#end-boss-camera-and-platform-dispatch--2026-12-01)
covers the first arena camera gate pass and the moving bottom child's
contact surface, with focused boss and graph rewind controls.

The [ICZ2 tension-platform landing record](../architecture/validation/levels/s3k-icz-act2.md#tension-platform-landing-height--2026-12-01)
covers the focused sidekick landing and continuing-ride checks plus the
completed comparison of the two native contacts.

ICZ2 rider-order maintenance (2026-11-05): the
[Act2 matrix](../architecture/validation/levels/s3k-icz-act2.md#native-rider-impulse-order--2026-11-05)
records deterministic native P1/P2 tension-platform impulses, existing extra
sidekicks and checkpoint identity checks. The strict route remains red; full
route, native picture and broader product obligations remain open.

MHZ sanctuary initial camera (2026-11-05): the
[MHZ1 boundary record](../architecture/validation/levels/s3k-mhz-act1.md#run-segment-sanctuary-camera-blocker-2026-11-05)
separates fresh `Get_LevelSizeStart` camera `$0320`, native initial movement to
`$0326`, and results-backdrop `$0240`. The scoped native initial dispatch repairs
that camera error on four recorded shrine handoffs, with no added raw errors or
coverage changes in the matched five-replay control. All four still stop at the
existing player-routine mismatch on their entry rows; the MHZ3 camera frontier
and the other ten MHZ fronts remain separate. Initial-load, lock, copy/fraction,
checkpoint/results and rewind checks are bounded component evidence; inherited
route/configuration and native presentation obligations remain open.

The two “The Doomsday” menu entries have a shared cold-start check for
[the flight](../architecture/validation/levels/s3k-ddz.md#starting-from-level-select)
and [the final boss](../architecture/validation/levels/s3k-dez-final-boss.md#starting-from-level-select).
Hydrocity Act 1 checks the same load order on an ordinary stage.

DDZ recorded entry (2026-11-04): the [DDZ matrix](../architecture/validation/levels/s3k-ddz.md)
now records a green strict Sonic+Tails Zone0c replay from the native entry camera
long. This closes that recorded oracle's bootstrap gap; seeded cold-route,
team/viewport, native-pixel and ending obligations retain their separate scope.

MHZ carried-checkpoint closure (2026-11-04): the
[MHZ1 matrix](../architecture/validation/levels/s3k-mhz-act1.md) records the
switch-door parent-removal/pending-child-deletion regression. Broader route,
restore/forward and configuration obligations remain inherited.

S3K resumable fresh loads (2026-11-04): common load-boundary checks cover prepared
phase identity, terrain ownership, completion publication and rejection of rewind
during transient work. GameLoop and recording ending checks distinguish the
original terrain batch from later scene art. The [load-phase evidence](../architecture/designs/2026-11-03-synchronous-load-vint-accounting.md)
records bounded Knuckles and Sonic+Tails observations, including the separate
special-stage startup clock gap. These checks do not certify cold campaigns,
viewport/team breadth or the inherited act-matrix route and restore obligations.

Shared reload frame ownership (2026-11-03): the CNZ, LBZ and MHZ act matrices
record positioned cross-act reloads and twice-restored next-row oscillator and
owner comparisons. In-frame controls retain AIZ/HCZ/CNZ/LBZ marker semantics.
These short witnesses do not certify cold routes, live rewind-floor recording
or the broader configuration matrix; see the
[shared design](../architecture/designs/2026-11-03-seamless-request-retargeting.md).

The [MGZ1 lives counter](../architecture/validation/levels/s3k-mgz-act1.md#lives-counter-above-99)
covers overflow patterns and snapshot restore on the 320-pixel No Save HUD.

MGZ swinging-platform arithmetic (2026-11-03): the [MGZ1 matrix](../architecture/validation/levels/s3k-mgz-act1.md#swinging-platform-fractional-input--2026-11-03) records native fractional input ownership, spring timer/read and rewind bindings, and the unchanged wider route/configuration/presentation obligations.

The [Marble Garden enemy retirement check](../architecture/validation/levels/s3k-mgz-act1.md#enemy-retirement-and-ring-floor-checks-2026-12-16)
covers two team spills and one Tails spill, with Knuckles and Tails controls.

MGZ Lightning Shield attraction (2026-12-03): the [MGZ1 edge and replay checks](../architecture/validation/levels/s3k-mgz-act1.md#lightning-shield-attraction-across-coordinate-boundaries)
cover admission on either side of the unsigned coordinate edge and
the original Knuckles movie's ring order. The matrix retains its wider
route and configuration obligations.

MGZ standard breakable walls (2026-12-03): the [MGZ1 contact checks](../architecture/validation/levels/s3k-mgz-act1.md#standard-breakable-wall-contact)
cover underside and side contact, with paired Knuckles and Mega replays.

MGZ Tunnelbot trigger (2026-12-03): the [MGZ1 platform checks](../architecture/validation/levels/s3k-mgz-act1.md#tunnelbot-trigger-and-platform-contact)
cover the first step of each vertical platform and the following
side contact in the Knuckles replay.

The [MGZ1 Push-release checks](../architecture/validation/levels/s3k-mgz-act1.md#trigger-platform-push-release)
cover contact and a bounds miss while the platform moves, with the
following walk animation checked in the Knuckles replay. The
[dash-trigger checks](../architecture/validation/levels/s3k-mgz-act1.md#dash-trigger-and-slow-platform-contact)
cover the slow platform's first step and the ensuing Mega side contact.

The [HCZ1 signpost rebound checks](../architecture/validation/levels/s3k-hcz1-sonic.md#falling-signpost-terrain-rebound)
cover both directions and the original Knuckles replay's landing timing.

HCZ water walls: the [HCZ1 water-wall checks](../architecture/validation/levels/s3k-hcz1-sonic.md#water-wall-lifetime-and-spray-admission)
cover placement deletion and readmission, render-bit transitions, cleanup
art, child animation and slot release through rewind. The dispatch tests
cover the native coarse boundary and the first wall's admission at 528 px.
Both sound command pairs pass with an empty queue. Other viewport, donor
and team combinations and [competing cleanup requests](s3k-known-bugs.md#hcz-geyser-child-lifetimes-and-cleanup-sound-commands)
remain open.

HCZ slice parity (2026-11-03): the [HCZ2 matrix](../architecture/validation/levels/s3k-hcz2.md#native-capsuleresults-handoff-and-green-slice--2026-11-03) records the green native Sonic+Tails cross-act slice, unchanged sibling frontiers, 97 focused/terminal/rewind/startup checks, absent aux schemas and remaining breadth/restore limits.

HCZ2 boss setup (2026-11-03): the [HCZ2 matrix](../architecture/validation/levels/s3k-hcz2.md#end-boss-setup-and-platform-animation--2026-11-03) records callback/init/movement and raw-animation controls, unchanged sibling trace results and the remaining pending-initialization restore obligation. Broader route/configuration gaps remain inherited.

HCZ2 end-boss platform landing (2026-11-22): the [HCZ2 matrix](../architecture/validation/levels/s3k-hcz2.md#end-boss-platform-allocation-and-rolling-tails-landing) covers same-pass turbine allocation, rolling P2 placement, fractional position, continued riding, and the passing boss graph rewind selection.

HCZ2 end-boss capture (2026-12-01): the [HCZ2 matrix](../architecture/validation/levels/s3k-hcz2.md#end-boss-water-column-and-hurt-timer) covers admission with a hurt timer and an invincibility power, super capture in the continuous Sonic+Tails run, and the focused boss rewind and terminal checks.

HCZ2 spinning-column animation (2026-12-02): the [HCZ2 matrix](../architecture/validation/levels/s3k-hcz2.md#spinning-column-animation-handoff-2026-12-02) records cursor and timer preservation at capture, jump release, and a green composed Sonic and Tails replay. Other roster and viewport products remain open.

HCZ2 final platform release (2026-12-03) covers the last supported
zero-timer dispatch, the underflow release, and deletion on the following
dispatch. The [HCZ2 matrix](../architecture/validation/levels/s3k-hcz2.md#final-end-boss-platform-release)
records the green Mega HCZ6 route and the focused control and rewind scope.

S3K shake/visibility maintenance (2026-11-03; contributor cleanup 2026-11-07): the
[HCZ2 matrix](../architecture/validation/levels/s3k-hcz2.md) records pending shake
phase, natural-stop/exit, handler-lifetime and rewind checks; the [LRZ1 matrix](../architecture/validation/levels/s3k-lrz-act1.md)
records big-door off-screen completion and shake release. These are bounded local
obligations; the existing broader route/configuration gaps remain open.

MGZ Bubbles activation (2026-11-03): the
[MGZ1 matrix](../architecture/validation/levels/s3k-mgz-act1.md#bubbles-offscreen-continuation--2026-11-03)
records the wait/restore/init boundary, object restore/forward regression and
bounded native-pair trace evidence. Wider route, donor, viewport and team
obligations remain inherited.

The [live sidekick boundary check](../architecture/validation/levels/s3k-aiz2.md#live-sidekick-death-boundary-16-december-2026)
covers ordinary and hurt movement across a resize, with replay after restore
in both gravity directions. S2 retains its separate CPU limit.

AIZ2 Boss Rush waterfall (2026-12-31): the [Act 2 matrix](../architecture/validation/levels/s3k-aiz2.md#obligations)
covers player priority at the arena trigger for both entrances. Full team and
native picture coverage remain open.

AIZ2 end-boss camera scroll (2026-11-23): the [Act 2 matrix](../architecture/validation/levels/s3k-aiz2.md#obligations)
records the focused first-dispatch and exit checks and the Sonic+Tails route
replay. Broader character, viewport, donor and team obligations remain open.
The December 1 reveal and bomb checks in the same matrix cover the first
rebound and later Tails hurt sequence in two Sonic+Tails movies. Both compare
through the AIZ2 exit with zero mismatches. The full campaign remains open at
the Marble Garden to Carnival Night transition.

The [Angel Island falling log check](../architecture/validation/levels/s3k-aiz2.md#falling-bridge-pieces-and-the-next-spill-2026-12-16)
covers both types of bridge, the last visible movement and the ring spill after collapse.

The [Angel Island Act 2 bridge](../architecture/validation/levels/s3k-aiz2.md#leaving-the-collapsing-log-bridge)
has separate checks for the current ride and the slot Tails remembers.

HCZ saved returns and the MGZ results-to-title transition (2026-12-01)
have focused slot and lifetime checks in the
[HCZ2 matrix](../architecture/validation/levels/s3k-hcz2.md#saved-return-object-order-2026-12-01)
and [MGZ1 matrix](../architecture/validation/levels/s3k-mgz-act1.md#retained-act-2-title-and-camera-expansion-2026-12-01).
Both standalone replays advance with their remaining wider route and
configuration gaps still open.

The [HCZ2 matrix](../architecture/validation/levels/s3k-hcz2.md#miniboss-results-control-and-title-handoff-2026-12-01)
also records the retained miniboss results owners, their rewind witness
and the Sonic+Tails title handoff. The standalone and continuous
comparisons still have later differences.

The [HCZ2 cutscene exit](../architecture/validation/levels/s3k-hcz2.md#knuckles-cutscene-exit-camera-bounds-2026-12-01)
and [MGZ2 launcher contact](../architecture/validation/levels/s3k-mgz-act2.md#passive-top-launcher-contact-2026-12-01)
have focused object-pass witnesses and later standalone frontiers. The continuous
Sonic+Tails route still diverges in Marble Garden before Carnival Night.

The [MGZ2 switch reset](../architecture/validation/levels/s3k-mgz-act2.md#switch-reset-at-the-seamless-act-2-reload-2026-12-02)
covers the preparation and reload edges. The continuous Sonic+Tails run now
admits Carnival Night and reaches the later IceCap admission boundary.

The [HCZ2 solid contacts](../architecture/validation/levels/s3k-hcz2.md#dying-player-and-water-platform-contacts-2026-12-02)
and [MGZ2 collapse-carrier edge pose](../architecture/validation/levels/s3k-mgz-act2.md#collapse-carrier-edge-pose-2026-12-02)
have focused object tests and standalone Sonic+Tails replay comparisons.

The [floating capsule release checks](../architecture/validation/levels/s3k-mgz-act2.md#the-floating-capsules-release-order)
cover the shared opening in [Angel Island](../architecture/validation/levels/s3k-aiz2.md#floating-capsule-children),
Marble Garden, [Launch Base](../architecture/validation/levels/s3k-lbz-act2.md#floating-capsule-children)
and [Lava Reef](../architecture/validation/levels/s3k-lrz-act2.md#floating-capsule-children).
They check button contact, the propellers, the release order, slot
pressure and random draws separately from the players' motion.
Restoring the animals after the capsule disappears also checks when
the next object can take their place.

The [MGZ2 floating capsule and results](../architecture/validation/levels/s3k-mgz-act2.md#floating-capsule-and-results-2026-12-02)
have focused dispatch witnesses. The two maintained replays and the
Sonic+Tails standalone segment reach their full comparison gates.

The [CNZ1 movement comparison](../architecture/validation/levels/s3k-cnz-act1.md#miniboss-movement-from-the-third-post-2026-12-16)
covers four rosters at all five widths from a positioned start. The 45
cases include the original Knuckles fall and nine repeated rewind checks
per clear. At 320 the Tails and Knuckles movements match through Act 2
control. The Sonic cases first differ during or after the reload.
The [earlier five products](../architecture/validation/levels/s3k-cnz-act1.md#re-authored-miniboss-completion-inputs--2026-12-03)
retain the previous inputs and results.

The [miniboss hit checks](../architecture/validation/levels/s3k-cnz-act1.md#miniboss-hits-from-the-spinning-top-2026-12-17)
cover the handoff from the top to the base, the defeat score and
the release of the debris. The recorded end sign control rows identify
the boss callback, separate from the sign's appearance.

The [CNZ1 end-sign allocation check](../architecture/validation/levels/s3k-cnz-act1.md#end-sign-allocation-frame--2026-12-04)
pins the post-boss refresh fall-through and the full landing countdown.
The solo Tails CNZ segment's first mismatch moves from f13088 to f26317,
and the [off-screen Sparkle check](../architecture/validation/levels/s3k-cnz-act2.md#off-screen-sparkle-projectiles--2026-12-04)
moves it to f31765. The [hurt-rider cylinder check](../architecture/validation/levels/s3k-cnz-act2.md#hurt-players-ride-cylinders--2026-12-04)
moves it to f32005. The [overlapping-press check](../architecture/validation/levels/s3k-cnz-act2.md#overlapping-jump-button-presses--2026-12-05)
moves it to f36570. The [flying-Tails attack-angle check](../architecture/validation/levels/s3k-cnz-act2.md#flying-tails-attack-angle-on-the-end-boss--2026-12-05)
leaves one mismatch, at f40177 in the ICZ handoff tail, and the
[ICZ1 solo Tails start-height check](../architecture/validation/levels/s3k-cnz-act2.md#ice-cap-act-1-solo-tails-start-height--2026-12-05)
clears it: the segment passes.

The [CNZ2 capsule results checks](../architecture/validation/levels/s3k-cnz-act2.md#capsule-results-camera-minimum--2026-12-03)
cover the retained boss's live camera minimum, player release and cannon
dispatch. The strict standalone first mismatch moves to f35910, and the
release and slice comparisons remain green.

The [capsule allocation follow-up](../architecture/validation/levels/s3k-cnz-act2.md#capsule-allocation-before-player-release--2026-12-03)
verifies the lower slot and the solid check before player release. The
standalone comparison clears f35910 and first differs at f35911.

The [post-release camera check](../architecture/validation/levels/s3k-cnz-act2.md#camera-minimum-after-capsule-release--2026-12-03)
verifies that the live minimum holds through the walk to the cannon.
The standalone Sonic and Tails replay clears its final camera differences
and passes at the complete all-field gate.

The [HCZ2 animation restarts](../architecture/validation/levels/s3k-hcz2.md#dying-full-bounds-and-spindash-release-2026-12-02)
cover the affected object and animation passes in the standalone movies.

## Shared act-reload shield ownership

Camera placement after a level load (2026-12-17) has a separate check.
`TestCarriedShieldCameraInitialization` follows a Fire Shield through a
synchronous continuation, a Bubble Shield through deferred placement and a
Lightning Shield through repositioning with the title card present. It
checks the exact object and slot after placement. A full reset still clears
the shield, and moving the camera never restores a removed or destroyed
shield. These checks cover the shared load path. Each zone's entry script
and rendered shield pixels still need their own checks.

The 2026-11-02 shield continuity regression
`TestS3kActTransitionShieldContinuity` covers AIZ, HCZ, MGZ, CNZ, FBZ,
ICZ, LBZ, MHZ, SOZ, LRZ and DEZ act-1 to act-2 reloads with their production
object-survival policies. Each positioned check grants a fire shield with either
pending or already-registered Insta-Shield state, executes the shared reload
executor, and checks retained identity and animation progress through normal
object-manager dispatch. SSZ and DDZ have no act-1 to act-2 reload.
The separate FBZ event regression covers all three elemental shield types;
the shared refresh regression covers deferred registration and shield loss for
every shield type. This checks the reload/registration mechanism, not every
zone's boss trigger, offset/camera script, donor/team/viewport combination,
rendered pixels or whole-world replay; those matrix obligations remain inherited.


S3K common object ownership (2026-11-02): see the [HCZ2 maintenance record](../architecture/validation/levels/s3k-hcz2.md)
and [shared routine ownership audit](../architecture/object-implementation-reference.md#shared-rom-routine-ownership).
Capsule opening/effect rewind, shared cutscene-button bounds/actions and explosion
allocation/RNG checks are bounded maintenance coverage. Cold routes, pixel/audio
and broader lifecycle products remain open; HCZ/CNZ button native-pointer
authority remains an explicit inherited gap.

MGZ seamless horizontal lock (2026-11-02): the
[MGZ1 matrix](../architecture/validation/levels/s3k-mgz-act1.md#seamless-horizontal-lock--2026-11-02)
records the bounded transition correction and inherited wider route/rewind gaps.

MGZ EndSignControl allocation (2026-11-02): the
[MGZ1 allocation follow-up](../architecture/validation/levels/s3k-mgz-act1.md#endsigncontrol-allocation-2026-11-02)
records native helper creation, arm retirement, the retained control SST and
independent explosion lifetime. Wider route, donor/viewport and native whole-boss
rewind obligations remain inherited gaps.

The [Angel Island Caterkiller Jr. check](../architecture/validation/levels/s3k-aiz2.md#caterkiller-jr-pulses-and-ring-loss-2026-12-16)
covers the first visible pass, pulse lifetimes and the following Knuckles spill.

AIZ2 ending animation (2026-11-02): [Knuckles and shield controls](../architecture/validation/levels/s3k-aiz2.md#ending-knuckles-and-shield-animation-2026-11-02)
cover native script publication/cadence, deferred switches, elemental freeze,
actual object recreation and forward replay. Fresh original-movie observations
match 90 fire-shield and 70 Knuckles animation/position samples at actual V-int
values, including the native first-bounce penetration. This is bounded evidence; whole-act, native floor/bounce and wider
viewport/donor/team obligations remain inherited gaps.

Upright S3K capsule effects (2026-11-02):
`TestStageplayCapsuleControlRelease` checks the shared upright and separate HCZ
owners for seven normal explosions, priority and child-owned break sound,
alongside the floating regression. This is focused effect coverage; existing
route, rewind lifecycle, pixel/audio capture and allocation-exhaustion gaps
remain open.

AIZ2 ending drawbridge presentation (2026-11-02): the [act maintenance matrix](../architecture/validation/levels/s3k-aiz2.md#ending-drawbridge-presentation-2026-11-02) records native twelve-log geometry, delayed collapse puffs, focused lifecycle/recreation checks and original-movie visual comparison. Broader configuration and route obligations remain open.

Post-results transition music (2026-11-02): the [ICZ2 corridor](../architecture/validation/levels/s3k-icz-act2.md#post-results-transition-music-2026-11-02)
and [AIZ2 cutscene](../architecture/validation/levels/s3k-aiz2.md#post-results-transition-music-2026-11-02)
track single-owner music restoration after results. Request-level checks retain
the existing wider route, audio-output and lifecycle coverage gaps.


S3K Act 1 music handoff (2026-11-01): results-owner regressions cover no
premature music request across Act 1 zones and one request at the carried
title wait gate. The existing title/transition lifecycle checks remain the
integration coverage. This bounded correction does not certify audible output,
whole-act routes, or broader character/donor/viewport and rewind matrices;
those inherited obligations remain open.


Floating S3K capsule effects (2026-11-01): the focused
`TestStageplayCapsuleControlRelease` regression checks subtype-$08 completion,
seven normal explosion children, sprite priority and child-owned break sound.
This shared AIZ2/MGZ2 owner correction does not certify route completion;
pixel/audio captures, allocation exhaustion and broader route/lifecycle coverage
remain inherited gaps.

Death Egg gravity tube handoff (2026-12-02). The [Act 1 trace](trace-frontier-log.md#death-egg-act-1-gravity-tube-handoff-2026-12-02)
crosses the same-pass handoff between horizontal tubes. Component tests
cover the airborne reset and grounded mount. The later map-frame
divergence and broader route coverage remain open.

Death Egg turbine and Sky Sanctuary carrier (2026-12-02). The
[trace follow-up](trace-frontier-log.md#death-egg-turbine-and-sky-sanctuary-swinging-carrier-2026-12-02)
covers controlled tumble, the rotating arm's fractional X position, and
seated rider support and release. The [balance and recovery follow-up](trace-frontier-log.md#death-egg-arm-balance-and-sky-sanctuary-cloud-recovery-2026-12-02)
covers the miniboss arm's native width and the off-screen carrier-to-cloud
handoff. Broader route qualification remains open.

DEZ original-input bumper slot order (2026-10-30): the [Act1 handoff](../architecture/validation/levels/s3k-dez-act1.md#original-input-bumper-slot-order-boundary--2026-10-30)
records native bumper slot13 after turbine12 versus engine bumper11 before
movement. Strict engine parity ends at row13730; row13731 stays red. This leaf
makes no runtime or maintained-test change and stops at shared allocation/order
ownership. The original inlet and prior component/rewind obligations remain
bounded; whole-act/campaign and broader lifecycle/configuration work remain open.

DEZ turbine direct floor landing (2026-10-30): the [Act1 maintenance matrix](../architecture/validation/levels/s3k-dez-act1.md#turbine-direct-floor-landing--2026-10-30)
adds real P1/P2 floor contacts at320/800, velocity/reset and fractional-position
checks, controller recreation,24-dispatch replay, release and clean replacement.
The native/engine witness distinguishes floor geometry from the room's landing
callback. The reviewed puzzle walk-off correction is composed separately.
Wider route/configuration/lifecycle, grounded-seat sensor activation and
incoming Act2 obligations remain open.

DEZ gravity-puzzle top landing (2026-10-30): the [Act1 maintenance matrix](../architecture/validation/levels/s3k-dez-act1.md#gravity-puzzle-native-top-landing-width--2026-10-30)
adds real unsigned landing edges for P1/P2, positive-control contacts at320/800,
forced same-slot recreation,24-dispatch forward replay, clean replacement and
bobbing/earlier-slot airborne seat release.
The original-input regression crosses row13251; native comparison and the next
route boundary are bounded by the linked record. Wider donor/character/team,
restart/death/load, allocation-exhaustion and pixel/audio obligations remain open.

DEZ turbine terrain preparation (2026-10-30): the [Act1 maintenance matrix](../architecture/validation/levels/s3k-dez-act1.md#turbine-terrain-preparation-after-the-12000-row-prefix--2026-10-30)
adds P1/P2 ceiling contacts at320/800, controls and controller recreation/forward
replay. The original-input13-field prefix reaches12630 rows; the bounded15-field
observer reaches its next mismatch at13251. The gravity-puzzle landing width,
Act2 boundary and wider route/configuration/lifecycle products remain open.

AIZ1 saved-return entry (2026-12-01): the [Act 1 matrix](../architecture/validation/levels/s3k-aiz1-sonic.md#saved-return-bootstrap--2026-12-01) covers a declared Sonic-and-Tails return with intros enabled. The replay continues to the retained rock placement boundary. Full return-world coverage remains open.

The same matrix covers the [AIZ1 star-post death return](../architecture/validation/levels/s3k-aiz1-sonic.md#star-post-death-return) with intros enabled and checks the post-intro load block after checkpoint activation.

The [Act 1 scroll-lock witness](../architecture/validation/levels/s3k-aiz1-sonic.md#scroll-lock-on-the-dead-player-dispatch)
covers the fatal-hit camera pass and the first dead routine for all three
S3K characters. The Knuckles campaign now crosses the reload. The
[object pass after the fatal hit](../architecture/validation/levels/s3k-aiz1-sonic.md#knuckles-and-rings-after-a-fatal-hit)
also checks the 32 rings during the fall and fade.

AIZ foreground plant visibility (2026-10-29): the [Act 1 maintenance matrix](../architecture/validation/levels/s3k-aiz1-sonic.md#foreground-plant-visibility-2026-10-29) adds projected whole-object culling, partial visibility and variant/viewport edges, with a reproduced baseline Sonic+Tails sprite dropout. The three culling cases and 192 feature/API cases pass with no skips; the corrected positioned capture restores the sprite with unchanged recorded state. Final focused/guard runs retain only the matched pre-existing HCZ fan-reference coverage failure described in the linked record. The optional shared scanline budget is a presentation preference; native pixel parity, broader routes/donors/teams and fresh whole-world rewind coverage remain open.

DEZ Spikebonker creation (2026-10-29): the [Act 1 maintenance matrix](../architecture/validation/levels/s3k-dez-act1.md#spikebonker-creation-and-the-original-cold-opening--2026-10-29) adds native-source creation, first companion contact and actual recreation/forward checks. The cold witness uses 200 original Sonic+Tails inputs at native320 with no donor; wider route/configuration obligations and Act 2 incoming qualification remain open. The [shared Act 2 note](../architecture/validation/levels/s3k-dez-act2.md#shared-spikebonker-creation-maintenance--2026-10-29) records that inherited scope.

The [Hidden Palace crane check](../architecture/validation/levels/s3k-hpz-act.md#timing-the-crane-sparkles)
covers the first two sparkles and their shared random draws. Wider
viewport and full-route checks remain separate.

The [hosted entrance checks](../architecture/validation/levels/s3k-hpz-act.md#hosted-entrances-and-campaign-control)
cover Hidden Palace lobby control, ordinary starts and opt-out reloads in
Carnival Night, Lava Reef and Death Egg. Full acts and network play remain
separate checks.

S3K initial-focus arithmetic (2026-10-28): four added component checks cover
DEZ1/HPZ2 for Sonic/Tails and Knuckles, Knuckles CNZ1/LRZ1, excluded acts,
checkpoint bypass, unsigned word wrap and maximum saturation. They retain the
six existing `TestSonic3kLevelStartCamera` checks. This closes only the initial
focus calculation; actual title publication, full entry/viewport/donor/team
breadth and the independent cold DEZ route remain open. See the
[scoped salvage record](../architecture/plans/2026-10-22-native-gap-swarm.md#scoped-native-salvage--2026-10-28).

Routine selection (2026-10-27): canonical entry/reload matrices now run supported
pairs, and bonus transitions retain the existing pilots. Full Cartesian products
are manual `exhaustive-audit` coverage, not ordinary integration/release gates.
Historical 140/420-row results below retain their original commits and scope;
a routine pass does not renew them. See the [selection record](../architecture/research/2026-10-27-local-validation-cost.md).

Thirty-minute local command target (2026-10-27): full checkpoint/bonus/sanctuary
configuration products, full mod song catalogues and reviewed long cold campaigns
now use the same manual audit lane. Routine witnesses retain every authored
checkpoint placement, all bonus mechanisms, ceremony/outcome branches, short
incoming worlds and representative real ending lifecycles. The current AIZ1/HCZ1
entry witnesses cover every production width and donor axis without their full
cross-product. Cold accumulated-state and exhaustive route/configuration claims
remain separate. See the [budget and validation record](../architecture/research/2026-10-27-local-validation-cost.md#thirty-minute-local-command-target).

TAS mechanism accuracy (2026-10-26): the [bounded repair record](../architecture/validation/2026-10-26-tas-accuracy-repairs.md)
tracks native boundary, collision, input, boss and slot behavior with ordinary
and restore-forward controls. These are representative mechanism obligations;
complete publication approaches, campaign synchronization and the broader
viewport/donor/team act matrix remain unexecuted. No full-act certification is
inferred from the repaired local scenarios.

The [subsequent engine support](../architecture/validation/2026-10-28-tas-engine-support.md)
adds representative pause/reset, art and occurrence-ownership evidence. The
[Competition arena ledger](../architecture/validation/2026-10-28-tas-support-competition.md#route-and-output-ledger)
covers both original-S3 and locked-on act-zero bindings for all five arenas,
both human input lanes, destructive state/pixel replay and authored goal-boundary
Match/Time Attack consumers. Its [obligation matrix](../architecture/validation/2026-10-28-tas-support-competition.md#act-obligations-in-this-bounded-host-increment)
now includes [a full native DPZ Sonic Time Attack race](../architecture/validation/2026-10-28-tas-support-competition.md#native-desert-palace-race-qualification-2026-11-09):
2528 input-driven race frames, five laps and exact P1 state comparison including
subpixels and animation, with native curve-tangent steps corroborated.
[Azure Lake and Chrome Gadget](../architecture/validation/2026-10-28-tas-support-competition.md#native-azure-lake-and-chrome-gadget-race-qualification-2026-11-09)
add 2143 and 3329 exact native Sonic race rows with spring/push ownership and
bounded rewind regression checks. A [native BPZ Sonic race](../architecture/validation/2026-10-28-tas-support-competition.md#native-balloon-park-race-qualification-2026-11-09)
adds 2389 race rows through balloons, bumpers and elephants, five completed
laps, and focused pushing/landing-pose regressions. The
[Endless Mine native qualification](../architecture/validation/2026-10-28-tas-support-competition.md#native-endless-mine-race-qualification-2026-11-09)
adds a five-lap Sonic route through springs, rocks and the invisible platform. Other
arena/character traversals, GP, viewport, donor, roster and native-pixel obligations remain open;
this is an LTS-08 auxiliary-mode increment, not completed act certification.

Hosted Competition lane F (2026-11-07): positioned BPZ crossings now exercise five
lap durations through the Time Attack runtime, host finish validation, best lap
and HUD state. All five arena profiles are exported from the ROM, including
wrap geometry, five laps and twelve swap sources; S2 act source caps count ROM
monitor placements. The input-only BPZ planner fallback is a compressed 327-row
controller tape: the [bounded input author](../../racing/server/src/main/java/openggf/racing/server/tools/ArenaRouteAuthor.java)
made two attempts with no completed lap. It covers GO
at frame 240, the start crossing and a backward crossing, and replays to the
live native ghost hash with no booked laps. **That fallback does not cover arena finishes; the native BPZ race above
now covers a five-lap hosted traversal. The fallback does not contain a death**, so arena death-to-ghost-reset
replay remains an explicit gap. A positioned native death separately verifies
ARENA_DEATH_RESPAWN, clock continuation and the single ghost reset marker.
The two-attempt kill condition forbids further
route-authoring loops in this lane. Positioned state never enters replay.
A separate CPZ2 input-only Competition recording includes native deaths under
FAST_FROM_CHECKPOINT and matches the live ghost hash. Native arena swap apply
and fallback events replay at their logged frames; the network portion uses
two real loopback clients with synthetic engine observations. This does not
certify a ROM-backed two-client full race, GP, other characters, viewport or
native-pixel breadth.
[Standalone SK startup](../architecture/validation/2026-10-28-tas-support-standalone.md#parent-integration-scope)
separately covers Sonic/Knuckles title-to-MHZ1 entry, Knuckles intro/checkpoint
restart and short ordinary control at native 320. It does not supersede the
locked-on MHZ campaign matrices or their inherited route failures.

S1 native exit-owner follow-up (2026-10-23): the [owner component evidence](../architecture/plans/2026-10-22-native-gap-swarm.md)
records 90 focused and 109 structural checks without failures/errors/skips.
Actual GHZ Results restart and special-entry controls preserve the published
player-art prefix and full closing DMA journal, with refused-entry, stale-world,
non-exit, SBZ2 and standalone-host controls. Special-stage startup handler/clear
lifetime, carried-buffer terminal forwarding, historical route stamp/tail causes
and complete per-act/roster/viewport/donor matrices remain open. No route or
native capture was run for this bounded ownership correction.

S2 effective speed words (2026-10-23): the
[native-gap implementation record](../architecture/plans/2026-10-22-native-gap-swarm.md#s2-effective-speed-words--isolated-implementation-scope-2026-10-23)
tracks stock Sonic/Tails water, shoes, Super and WFZ writer controls, raw
zero/unknown ownership, direct and destructive registered restore/forward, and
non-S2/custom/donor/local-fluid negatives. This is a shared-player contract
increment, not a level or route certificate. Ordinary initialization is explicitly
coalesced at participant assembly; pre-init RAM clear, exact first-dispatch timing,
full teleport swap and all unresolved ARZ2/other trace frontiers remain open.
Final bounded qualification:540 affected tests and114 fresh owning guards pass
with zero failures/errors/skips; exact source, XML identities and open limits
are recorded in the linked task record.


SSZ rotating post/carrier support (2026-10-21): the [ID76 component increment](../architecture/validation/levels/s3k-ssz-act1.md#r16-positive-control-rotating-solid-component-contract--2026-10-21)
adds real-manager/manual-checkpoint P1 and CPU P2 held-control, fresh-jump release
and signed-bit7 contact coverage for both owners. Final focused197 checks pass;
original R15 unseat cause, cold/native800/rewind/route breadth and expected46 remain open.

Knuckles DEZ2 direct cold corridor (2026-10-21): the
[existing act-2 matrix](../architecture/validation/levels/s3k-dez-act2.md#knuckles-cold-first-gravity-corridor--2026-10-21)
now binds an ordinary native320 title-enabled solo route to the actual first two
raw gravity writers and associated tube owners. Two separate fresh drawn
ordinary witnesses agree, and the final short whole class passes2T0F0E0S with
nine two-cycle45-input whole-registry replay spots. It ends alive, grounded and
released beyond both tubes,11 rings/3 lives. This closes one level-select-only
Knuckles load/play/invert increment on8c78e7762; full act/boss/ending, seamless
entry, remaining width/donor/roster breadth and native scene acceptance remain
open. Runtime and all existing route consumers are unchanged. Root subsequently
qualified the two-case class on composed c0ef03c7, with all nine complete-world
windows and both actual method identities passing; the same direct-corridor
limits apply.

SSZ MTZ orb allocation/first-dispatch work is tracked in the
[existing act-1 matrix](../architecture/validation/levels/s3k-ssz-act1.md#mtz-orb-allocation-and-first-dispatch--2026-10-21):
sparse global/forward slot controls, initializer return, failure prefixes and rewind
boundaries are bounded encounter coverage. Route and native acceptance remain separate.

SSZ enemy-art requests (2026-10-21): the [bounded production/restoration leaf](../architecture/validation/levels/s3k-ssz-act1.md#enemy-art-production-and-restoration-requests--2026-10-21)
tracks title-owner admission, retained versus automatic claims, physical VInt
publication and two-way registered-world replay after fly-by deletion. The
[backpressure followup](../architecture/validation/levels/s3k-ssz-act1.md#incidental-producers-and-armed-title-backpressure--2026-10-21)
adds both incidental producers at physical-full, logical-full and last-slot
boundaries, including retained lease and complete registered-world replay. This
does not close scaled pixels, shared scratch/DMA source lifetime, native
presentation, intermediate viewport/donor/team breadth or cold-route obligations.

The [Slot Machine Continue and return](../architecture/validation/levels/s3k-bonus-stage-transitions.md#slot-machine-continue-and-return)
check covers a real repeat visit, a checkpoint and rewind. Standalone
bonus playback cannot prove incoming award flags.

Slot retained-plane restore (2026-10-17): the [R7G qualification](../architecture/validation/levels/s3k-bonus-stage-transitions.md#r7g-actual-captured-plane-inlet-and-bounded-repair-qualification--2026-10-17)
adds a genuine matched old-red/green with the actual stored parallax checkpoint,
then all five maintained portal pilots pass, including twice-forward world
restore and Slot wind/fade checks. R7D/E's cold-unit after-exact-restore claim is
superseded by R7F's observed missing restore. Earlier175/108 and27/API15 checks
retain their source epochs. Full finite products, combined smoke/guards and route
breadth remain open; foreground priority is separately qualified below.


Slot foreground priority (2026-10-17): [R8 qualification](../architecture/validation/levels/s3k-bonus-stage-transitions.md#r8-fixed-five-originals-native-priority-components-close--2026-10-17)
removes unsupported square-wide promotion after genuine descriptor/FBO old-red,
independent source review and54 affected passes. The single fixed five-PNG
comparison closes both targeted578/267 components:966 original pixels newly
match with zero new bad pixels; remaining counts21/23/11/12/11 are explicit.
HUD carried-life/native-high-glass and broader product/route/combined-validation
limits remain; this is bounded component closure, not zero-RGB certification.


Pachinko score-popup producer (2026-10-17): the [bounded bonus evidence](../architecture/validation/levels/s3k-bonus-stage-transitions.md#pachinko-bumper-score-popup-producer--2026-10-17)
adds actual placed-bumper contact, ordinary allocation failure, rejected/no-contact
and twice-recreated full-world contact/live-popup/deletion replay at native320
Sonic solo. Existing broader bonus products retain their earlier scope. This is
not a cold-route, full-act or new native-pixel certificate; two Sonic+Tails
Pachinko segment frontiers were exactly unchanged against Root28 at that
producer epoch. The [current refresh](../architecture/validation/levels/s3k-bonus-stage-transitions.md#current-pachinko-refresh-and-matched-timeout-owner-attribution--2026-10-18)
retains the first ring/vx frontiers but attributes a later changed status vector
to the separately qualified CPU owner; this remains an open comparison limit.
The [attracted-ring owner boundary](../architecture/validation/levels/s3k-bonus-stage-transitions.md#attracted-ring-acceptance-and-owner-award--2026-10-18)
now has an independent native phase old-red followed by six passing controls,
including naturally accepted pending whole-world restore/forward twice, actual
P2/global ledger and declared dead-main completion. R10 passes41 cases and R12
passes99 selected structural checks. Original paired route frontiers retain their
recorded first errors and complete error-array hashes; no new route-product,
viewport/donor breadth, native presentation or whole-frame certificate follows.

Pachinko vertical orb lifetime (2026-12-01): the [focused bonus evidence](../architecture/validation/levels/s3k-bonus-stage-transitions.md#pachinko-vertical-orb-lifetime--2026-12-01)
covers the vertical streaming boundary for the item and magnet orbs.
The [flipper rider checks](../architecture/validation/levels/s3k-bonus-stage-transitions.md#pachinko-flipper-rider-transitions--2026-12-01)
cover landing from a magnet release, the first-lock offset, and a single
rider detaching while the other remains locked. The [retained ring touch check](../architecture/validation/levels/s3k-bonus-stage-transitions.md#pachinko-retained-ring-touch-order--2026-12-01)
covers an item orb taking precedence over an attracted ring. The [flipper and
triangle checks](../architecture/validation/levels/s3k-bonus-stage-transitions.md#pachinko-flipper-input-and-offscreen-tails--2026-12-01)
cover offscreen catch-up, the delayed launch press and offscreen bumper contact.
The [reward deletion check](../architecture/validation/levels/s3k-bonus-stage-transitions.md#pachinko-reward-contact-during-deletion--2026-12-03)
covers the final touch of an already-paid orb and its removal on its own
next dispatch.
The [native trap slot and vertical lifetime checks](../architecture/validation/levels/s3k-bonus-stage-transitions.md#pachinko-trap-slot-and-vertical-retirement--2026-12-01)
cover the trap's slot and lifetime in all three Sonic and Tails Pachinko replays.
The broader standalone shield carry is deferred while the earlier ring
placements depend on live predecessor state. The Sonic and Tails
Pachinko f122 comparison stays strict.
clear the remaining comparisons in all three Sonic and Tails Pachinko replays.
The placed-ring window check covers vertical admission, ROM record order,
and restoration of the retained window. Solo Tails Pachinko 2 and Knuckles
Super Pachinko 3 and 4 reach zero errors in their selected segments.
[Placed-ring window evidence](../architecture/validation/levels/s3k-bonus-stage-transitions.md#pachinko-placed-ring-window--2026-12-03)

The 16 December object checks cover the
[Angel Island solid fragment](../architecture/validation/levels/s3k-aiz2.md#first-falling-fragment-16-december-2026),
[Lava Reef rock removal](../architecture/validation/levels/s3k-lrz-act1.md#push-break-before-the-special-stage)
and [IceCap activation and contact](../architecture/validation/levels/s3k-icz-act1.md#freezer-activation-and-penguinator-contact-16-december-2026).
The matrices distinguish the independent entry from a continuous run
and record the remaining differences in animal and explosion slots.

Breakable-rock special-stage return (2026-12-02): the
[AIZ2 placement check](../architecture/validation/levels/s3k-aiz2.md#breakable-rock-placement-across-a-special-stage--2026-12-02)
covers a rock's in-place break, slot retirement, and rewind. It distinguishes
the live fragment at the Tails campaign return from the already-retired
rocks in the parked Sonic+Tails standalone entries.

Exact original AIZ standing SST (2026-10-17): the [AIZ2 certificate](../architecture/validation/levels/s3k-aiz2.md#original-fullrun-normal-bridge-standing-sst--2026-10-17)
qualifies native320 Sonic + CPU Tails rows9510–9513 at SST12, including the actual
placed bridge and player centre coordinates. One signpost allocation-anchor
repair closes the earlier slot permutation; an independent owner scene restores
and replays the complete registered world twice for detached, in-place and unset
control boundaries. The separate [R2 handoff qualification](../architecture/validation/levels/s3k-aiz2.md#three-act2-level-size-workers--2026-10-17-r2)
closes the omitted `Make_LevelSizeObj` min-Y owner and remembered-results slot
reservation: a real active control creates X/min-Y/max-Y through AfterCurrent,
including min-Y's same-scan retirement at target and nontrivial accelerating
continuation, with twice-recreated full-world replay before and during the work.
Those are historical R1/R2 results. The [R3 physical-owner record](../architecture/validation/levels/s3k-aiz2.md#physical-miniboss-handoff-and-alternate-ring-blocker--2026-10-17-r3)
qualifies77 focused cases, all20 standing assertions, original AIZ and the
two-special-stage prefix after replacing the physical control and preserving
literal waits/global music allocation. The distinct alternate now has11 ring
errors, first13740 rings1/2: ten newly exposed spans remain unattributed, plus
the trailing26179 ring difference. **Alternate UNQUALIFIED; integration blocked.**
The [R5 animal lifetime unit](../architecture/validation/levels/s3k-aiz2.md#r5-low-sst-journal-and-animal-lifetime-owner--2026-10-17)
repairs a proved previous-render-flag lifetime, including zero render height,
with73 focused cases and the three maintained controls green. The corrected
alternate still has the same11 errors; Root's matched803 exact case has only
one26179 error, so all ten early spans are confirmed new and remain blockers.
R5 does not certify post-fix ring/SST ownership or nonzero/ending/capsule animals.
Native four-debris occupancy, remaining ring ownership and full aux coverage
remain explicit gaps; Root owns the next ring-owner unit. Allocation exhaustion,
full native SST comparison, missing advertised auxiliary observations,
viewport/donor/roster breadth and the full continuous chain remain open. These
bounded results do not certify a complete act.


[The AIZ2 act matrix](../architecture/validation/levels/s3k-aiz2.md)
records focused defeat-fragment allocation, motion and rewind checks. The
earlier records below describe the missing debris at their historical SHAs.

The subsequent [R7 child-retirement owner](../architecture/validation/levels/s3k-aiz2.md#r7-physical-parent-and-five-child-defeat-retirement--2026-10-17)
closes the demonstrated early five-child cleanup: actual own-SST routines retain
physical parent XY/flags through64wait, pending deletion and forced recreation.
Final65 affected checks, exact2 guards and original/standing20/twoSS pass. The
single alternate now has only the published803 trailing26179rings72/0 error;
all ten new early spans are closed. The raw alternate remains red. These local
results supersede the earlier unclosed-new-ring blocker, while fullaux, four
native debris, broader SST/configuration/cold/BK2 and Root's composed validation
remain open. Prior R1–R6 numbers retain their historical source/coverage limits.

`TestS1Pylon` checks both edges of the Star Light 1 girder at two camera
positions above and below Sonic. `TestQqzBackgroundSwap` checks the second
Quartz Quadrant 2 scroll change in the Present, with the other three periods
checked at initialisation. Both use a 320-pixel view. Wider views, map
reloads and complete approaches remain open.

The [Sonic 1 lost-ring checks](../architecture/validation/levels/s1-lost-ring-motion.md)
cover all 44 recorded ordinary segments at 320 pixels. They distinguish
the completed trajectories from interruptions, pickup sparks and other
objects in the same slots.

`TestS1FlamethrowerSound` checks the first Scrap Brain 2 pipe outside the
view. `TestTtzPrizeSound` checks ring and extra-life requests in Tidal
Tempest 1 Good Future. `TestCdPastMusicPause` follows the Palmtree Panic
Past pause commands to a replacement track. These checks cover requests,
leaving audible playback and a continuous prize-switch approach open.

[Green Hill 3 camera jumps](../../src/test/java/com/openggf/game/sonic1/TestGreenHillScrollEntry.java)
check the mountain and hill tiles across the 320-pixel view against the ROM
layout after a jump from the start to the boss. This covers the two retained
scenery bands at that destination. Other landing points and widescreen
routes remain outside this test.

The [S1 boss mechanics matrix](../architecture/audits/2026-10-22-s1-boss-components.md#bounded-verification-and-inherited-gaps)
records native component, allocation, animation, contact and recreation checks
for GHZ3, MZ3, SYZ3, LZ3 and SLZ3, plus ROM explosion pixels. Continuous boss
routes, FZ topology, SLZ escape timing and broader roster/presentation coverage
remain open; these local mechanics do not certify any complete act.

[Marble Zone 2 Caterkillers](../../src/test/java/com/openggf/game/sonic1/objects/badniks/TestS1CaterkillerChainRewind.java)
have separate checks for a moving chain beside flying fragments, for
fragments whose head has left the screen and for segments waiting to
disappear after a hit. Repeated captures must preserve each segment’s
place in the chain and the update when its slot becomes free. These
checks leave a partially allocated chain on REV00 open.

The [Marble Zone 2 handoff](../architecture/validation/levels/s1-mz-block-handoff.md)
checks which block carries Sonic as he crosses from a moving block
onto a push block. Both directions and the last turn on each edge
are covered. The moving and switch-driven variants remain open.

The [Marble Zone fire and dropped ring checks](../../src/test/java/com/openggf/level/rings/TestSonic1BossFireAnimation.java)
cover the drop, upright spread, priority, stationary expiry, nozzle palette
and reuse of a vacated slot across rewind. The [Boss Rush hit test](../../src/test/java/com/openggf/TestBossRushCartridges.java)
checks all 40 flash colours and resumes from white across a skipped draw.
On rows 15,600–16,500 of `s1/mz3_completerun`, all 2,079 fire observations
match REV01 for slot, routine, position, velocity, collision, timer, mapping,
flips and priority. The ship still pauses one movement step early on four
hits. The short `mz2` and `mz3` special-stage returns retain their
standalone startup differences.

The [2026-10-23 S1 native boss rewind repair](../architecture/plans/2026-10-22-native-gap-swarm.md#s1-native-boss-rewind-fixture-and-coverage-repair--2026-10-23)
adds bounded forced-reconstruction/forward obligations for independent SYZ, GHZ,
standard Eggman and FZ components and Obj3F display/lifetime/SFX boundaries. Its
focused execution status is recorded there; it does not certify continuous boss
routes, pixel parity or broader act/character/donor/team/viewport coverage.

The [2026-10-22 S2 presentation matrix](../architecture/validation/2026-10-22-s2-presentation.md)
records bounded MTZ3, SCZ and DEZ palette-cycle coverage and the seeded native
DEZ boss-to-ending/NTSC-PAL credits boundaries. Continuous routes and the wider
character, donor, team and viewport matrix remain explicit inherited gaps.

[Metropolis cog side-stop checks](trace-frontier-log.md#2026-12-02--metropolis-cog-left-face-stop)
exercise a penetrating left-face contact and an exact-edge contact in the
object's solid pass. Composed stock campaign and level-select replays cover
all three acts.

[Metropolis steam piston contact checks](trace-frontier-log.md#2026-12-02--metropolis-steam-piston-push-latch)
cover releasing a push after a height change and retaining Knuckles' animation
cursor through the following tumble.

[Metropolis boss decoy facing checks](trace-frontier-log.md#2026-12-02--metropolis-boss-decoy-facing)
cover the loose orb's settled animation frame and its first horizontal bounce
step. The [laser pause check](trace-frontier-log.md#2026-12-02--metropolis-boss-laser-pause)
exercises the last paused update and preserves the boss body position and hover
phase. The composed KiS2 Metropolis campaign segments pass in all three acts.

[Explosion slot lifetime checks](trace-frontier-log.md#2026-12-02--explosion-slot-lifetime)
exercise camera range retirement through the Sonic 2 object manager and verify
that the last animation step releases the slot. The KiS2 Metropolis Act 2
segment covers the resulting conveyor birth and landing order.

Assertion/allocation follow-up (2026-10-22): [bounded evidence](../architecture/validation/2026-10-22-native-gap-assertions.md) distinguishes the repaired HTZ1/CNZ1 local assertions, direct DEZ2 cold-entry contract and shared S2 capsule allocation/dispatch checks from whole-act completion. The per-act capsule table records inherited production contact/route, width/donor/team, lifecycle, rewind and native presentation gaps. The old DEZ comparison matched zero rows; its historical seeded diagnostic is not cold-route evidence.

S3K narrow object fidelity (2026-10-22): the [HCZ2 matrix](../architecture/validation/levels/s3k-hcz2.md#cutscene-floor-contacts--2026-10-22)
and [bonus matrix](../architecture/validation/levels/s3k-bonus-stage-transitions.md#slot-reward-animation-and-interpolation--2026-10-22)
record independent terrain-contact and reward animation/interpolation/rewind
checks. The [native audit](../architecture/audits/2026-10-07-s3k-parity-gap-verification.md#narrow-native-object-fidelity-follow-up--2026-10-22)
records event PLC3 phase/readiness/save ordering and remaining presentation and
route breadth. These local repairs do not certify either act or stage.

S2 Sideways safe-admission follow-up (2026-10-25): the
[repair qualification and affected-act matrix](../architecture/audits/2026-10-24-rewind-disposition-review.md#sideways-affected-act-matrix)
records 35 positive local controls for real anchored pressure, initialized solo
and pair rewind, either-member raw/marked/Stageplay retirement, strict capture
before sweep, rejection/exception cleanup, remember/reincarnation and genuine
slot reuse. The final 51-case focused selection includes unchanged malformed-link,
lifecycle and rewind guards. The engine admission/strict-rewind defect is fixed
under the [named accepted discrepancy](known-discrepancies.md#s2-sideways-platform-safe-admission-and-owned-child-retirement);
native corruption and cleared/reused partner cross-writes are intentionally not
modeled. The earlier [rejected storage candidate](../architecture/audits/2026-10-24-rewind-disposition-review.md#rejected-fixed-tail-only-implementation-and-finite-parent-boundary--2026-10-25)
remains historical counterevidence. The independent tail `anim`/`prev_anim` and
`$FD` prerequisite is untouched and its controls pass. These mechanics certify
no complete CPZ/MCZ route, player-riding product, natural exhaustion frequency,
donor/team/character breadth, native competition/human P2 or GPU presentation.
Pressure is width320; existing graph checks cover endpoint buckets at320/528/800.
Inherited load/respawn/route/presentation obligations remain open in the matrix.

S3K monitor admission follow-up (2026-10-24): the
[field audit](../architecture/audits/2026-10-24-rewind-disposition-review.md#s3k-monitor-contents-admission)
records real-manager zero/one/two-free-tail cases for stock rings and creator
Eggman contents, exact graph recreation and forward retirement, remembered
respawn and touch before/after the monitor's dispatch. These are bounded object
contracts, not complete act routes. Viewport/donor/character/team breadth, GPU
pixels and full-route contact coverage remain inherited obligations.

S2 badnik ownership rewind follow-up (2026-10-24): the
[field audit](../architecture/audits/2026-10-24-rewind-disposition-review.md#rexon-and-sol-owner-follow-up)
records two nearby Rexon/Sol families, sparse/retired links, flying fireballs,
destructive registry restoration and forward object steps. Assertions cover exact
owners, Rexon death-drop scope and Sol launch/unload behavior. Context-free
round trips also preserve live links. GPU output, automatic slot release and
complete viewport/donor/character/team route coverage remain outside this slice.

ICZ miniboss rewind follow-up (2026-10-24): the
[field audit](../architecture/audits/2026-10-24-rewind-disposition-review.md#icz-miniboss-progressed-helper-follow-up)
records destructive restoration before helper creation, at progressed orb phases
and during pending defeat handoffs. Checks compare fresh identities, helper
recipes/state, immediate collision regions and draw submissions, and forward
encounter/worker replay. They do not certify GPU output, player-contact resolution,
simultaneous boss families or complete ICZ routes/results transitions. Viewport,
donor, character and team coverage remains inherited route work.

S2 fragment-art rewind follow-up (2026-10-24): the
[field audit](../architecture/audits/2026-10-24-rewind-disposition-review.md#s2-fragment-art-follow-up)
records destructive restoration of Breakable Block pieces and both OOZ launcher
orientations, before and after movement. Explicit art keys and immutable piece
values preserve nonempty submissions while renderers resolve from current
services. Checks cover frame fallback, constructor contracts, native piece-zero
and allocation order, and retirement flags. They do not establish GPU pixels,
automatic managed-slot release or complete CPZ/HTZ/OOZ routes; viewport/donor/team
and whole-act coverage remain inherited obligations.

S1 SBZ2 false-floor rewind follow-up (2026-10-24): the
[field audit](../architecture/audits/2026-10-24-rewind-disposition-review.md#false-floor-partial-collapse-follow-up)
records destructive restore after 1, 4 or 7 blocks retire, with timer offsets
and forward comparison through floor cleanup and fragment retirement. All four
partial-collapse controls failed before the index correction; the corrected
eight-class focused selection passed 39 tests without skips. These checks cover
the local graph, identities, timers and collision width. Player riding/contact,
native rendered output, the full SBZ2 route and viewport/donor/team breadth
remain inherited obligations; no complete SBZ2 act matrix is claimed.

Object-pipeline performance follow-up (2026-10-22, local candidate): the
[query/allocation audit](../architecture/audits/performance/2026-10-22-native-object-query-performance.md)
and linked wave records track native owned-slot, FBZ/SOZ collision-allocation and
shared presentation work. Affected CNZ, LRZ boss, DEZ final boss, SSZ, FBZ and SOZ
matrices record local ownership/lifetime/rewind obligations. Focused evidence and
pending combined smoke/domain checks remain distinct; these optimizations do not
certify an act or close inherited viewport/donor/team, lifecycle or native
audiovisual products. The same [CPU wave record](../architecture/audits/performance/2026-10-22-fbz-soz-cpu-performance.md)
records 88 ROM-free OOZ snapshot/participation checks, including nested unload,
exception cleanup, larger teams and restore/forward replay. No OOZ act matrix
exists in the current catalogue; cold route, viewport/donor/team and native
presentation breadth remain inherited gaps.

Object pipeline optimization (2026-10-22): the [bounded performance record](../architecture/audits/performance/2026-10-22-object-pipeline-performance.md)
qualifies HCZ water-column selection/replacement, ICZ frost execution/painter
order and graph restoration, and SSZ owned-slot dereferences. Existing
[HCZ2](../architecture/validation/levels/s3k-hcz2.md),
[ICZ2](../architecture/validation/levels/s3k-icz-act2.md) and
[SSZ2](../architecture/validation/levels/s3k-ssz-act2.md) obligations retain their
inherited route, viewport/donor/roster, native presentation and lifecycle gaps;
these local semantics-preserving checks certify no new act product.

Typing selected-section presentation (2026-10-25): the
[HCZ2 matrix](../architecture/validation/levels/s3k-hcz2.md#directed-typing-section--2026-10-25)
records native solo Sonic at 400 pixels, legitimate spatial-entry completion,
underwater Boss Rush pixels and held-world restoration. The native event owner
only exposes a read-only readiness query. Existing stock-route, viewport/donor/
team, physical lifecycle and native audiovisual parity obligations remain open.

S3K horizontal spring terrain gate (2026-10-16): focused object fixtures sample
real collision tiles for positive/zero/negative foot distances and a slope with
only one penetrating foot; absent services, empty terrain and underwater descent
must retain airborne state. The CNZ landing-order fixture now supplies terrain.
This local gate adds no persistent state and is independent of viewport width;
full donor/roster, act-route and whole-world rewind breadth remain inherited gaps.
The completed combined smoke selection includes the four required S3K stability
classes. The ICZ zone-slice replay on candidate `5b8001ae0` and baseline
`c4f78fa1f` has identical diagnostic content (2,430 inherited errors, first at
row 11,989, field `x`); this removes no existing trace frontier or route gap.
These bounded checks do not certify an act.

Remaining S3K parity follow-up (2026-10-14, delivery in progress): native
SSZ cloud priority and the RINGS ROM glyph have73 focused passing checks and
viewed emulator/engine pictures; three diagnostic-bin pictures matched at that
checkpoint. The later [current-source input1342 observation](../architecture/validation/levels/s3k-ssz-act1.md#current-source-arrival-input1342-2026-10-17)
records0/71680 RGB differences for its declared direct-SSZ inlet; other moments,
configurations and cold continuity remain open. The inherited sky publication
replay failure now passes all five supported widths in the [local evidence](../architecture/validation/levels/s3k-ssz-act1.md#native-cloud-priority-and-rings-glyph-2026-10-14). The
[SSZ matrix](../architecture/validation/levels/s3k-ssz-act1.md#corrected-cold-incoming-world-qualification-2026-10-14)
qualifies corrected native320 and paired800 cold incoming-world boundaries,
with50/44 whole-world replay windows. The subsequent native companion arrival
repair has24 focused cases and an exact1432-row native state comparison;
whole-scene pixel limits remain explicit. The [bonus transition matrix](../architecture/validation/levels/s3k-bonus-stage-transitions.md)
records logical load/return425 and separately real portal/exit-mechanism425
cases across140 supported configurations and all three stages. Declared local
inlets retain their scope. Complete Slot rewind with the native host sprite,
resident body/tail banks and goal-fade DPLC routing passes140 actual
mechanism/live-history products and three actual-portal bank pilots, with the
fresh tail parent and replay priority repairs qualified. Runtime background
tables come from the selected ROM bank. Cold traversal and native pictures/audio
remain open. These bounded checks expand the previous delivery's evidence;
composed validation, integration/push and broader parity/products are pending.

AIZ1/HCZ1 executable pilot (2026-10-15, candidate):
the retired `check_route_obligations.py` pilot joined a 26-case inventory
to exact Surefire identities for six independent native Sonic + CPU Tails route,
rewind and act-reload classes. Its explicit `--run` mode verifies the original
S3&K SHA-1 and required fixtures before queued execution, rejects missing,
skipped, duplicate, unexpected or failed selected cases, and removes consumed
reports. Other classes' reports do not satisfy or invalidate this lane. Source
class/method checks reject stale inventory references before launch. Canonical
prerequisite preflight and 24 Python safety checks pass on the remediation
candidate; its explicit run passed all 26 exact cases with no skips at base
`1f612ff7271d175ea17eb775e786845d5b2ee12a` (see the
[validation record](../architecture/plans/2026-10-15-architecture-debt-remediation.md#runtime-validation-handoff-2026-10-16)). This is not a joined
continuous AIZ-to-HCZ campaign or general level-standard enforcement. Remaining
character/team, donor, lifecycle and presentation breadth stays in the
[AIZ1](../architecture/validation/levels/s3k-aiz1-sonic.md) and
[HCZ1](../architecture/validation/levels/s3k-hcz1-sonic.md) matrices.

Continuous AIZ-to-HCZ load qualification (2026-10-25, local candidate): the
[HCZ1 matrix](../architecture/validation/levels/s3k-hcz1-sonic.md#continuous-aiz-to-hcz-load-qualification--2026-10-25)
records a strict uninterrupted original-movie prefix through the first HCZ row,
with the native load/title PLC boundary and twice-restored queue/job regression.
The full chain still stops in returned HCZ1 at input 68801; the independent
pilot above and this load boundary do not certify HCZ completion or other products.

Alternate AIZ-to-HCZ counter boundary (2026-10-25, unresolved): the
[HCZ1 matrix](../architecture/validation/levels/s3k-hcz1-sonic.md#alternate-fresh-load-counter-boundary--2026-10-25)
separates early position publication from the native post-CPU reset, including
the physical tail omitted by ordinary comparison. The bounded source audit
identifies a missing fresh-load continuation model under current timing authority;
it lands no runtime change or new engine validation. Independent rewind phases,
nonzero/checkpoint destination selection and eventual tail reset remain open.

S3K playable completion (2026-10-13, delivery in progress): the [native ending matrix](../architecture/validation/levels/s3k-ending.md)
records Sonic/Tails `$0D01`, Knuckles SSZ2 and all native emerald-progress branches.
Bounded native lifecycle, roster, donor and whole-world replay checks pass; seven
continuous ordinary DEZ/DDZ incoming scenarios continue through credits,
post-credits and Start/title handoffs. The [placed LBZ2 Knuckles entry matrix](../architecture/validation/levels/s3k-lbz-act2.md)
records actual CD admission, same-slot CA activation, child restoration and a
positioned fight/carrier continuation into released MHZ. Repaired MHZ, LRZ and
SSZ route results are recorded in their matrices. The final cold Tails LRZ chain passes through released HPZ with its boss and
whole-world assertions retained. Cold native320 Knuckles now completes both MHZ acts into released FBZ, retaining43 Act1 and22 Act2 two-cycle world windows and actual handoff history isolation. The native terminal contract is health nine through one, with escape at one; wide Sonic retains25 windows. Paired800 SSZ now completes all three fights into released DEZ with44 two-cycle world spots and actual full-load history retirement, including a focused pass on the newer composed upstream source. The [completed composed-source qualification](../architecture/plans/2026-10-13-s3k-playable-completion.md#completed-composed-source-qualification) on `aaff73747` records 27,200 ordinary tests, one separately attributed inherited CLI assertion, zero errors and 64 inspected skips; fresh guards pass 680 tests with zero failures/errors/skips. Qualified source is integrated and pushed on develop as `f38e9b36e`; all eight owned task worktrees and local branches are retired. Historical media identities and portable reconstruction targets remain distinct in the live ending index. The three native ending presentation owners are consolidated with50 distinct focused checks; inherited route/configuration/native-conformance breadth stays explicit. These checks do not certify whole-game parity.

GitHub issue sweep (2026-10-13): the [affected act/mechanic matrix](../architecture/validation/2026-10-13-github-issues.md#affected-actmechanic-matrix)
records local S1 SYZ/results/music, S2 hurt-pipe/results/art/audio, S3K
ICZ/MGZ/CNZ interactions, and shared score/pause/priority obligations. Whole-act
viewport, donor, team, load/respawn and composed rewind coverage remains inherited;
executed commands and limits belong in the dated validation record.

Sonic3K Chaos Mode (2026-10-13): the [affected-context matrix](../architecture/plans/2026-10-13-sonic3k-chaos-mode-implementation.md#affected-context-matrix) separates native mechanic and picture checks from complete act routes. Catalogue/schema preparation covers 105 choices; route, character/team, viewport and target qualifications require their recorded behavioral checks. Cross-game donors are unavailable, and existing stock act/respawn/whole-route gaps remain inherited. The [2026-10-14 intensity revision](../architecture/plans/2026-10-14-chaos-intensity-and-reel.md) adds bounded native ring and private donor-palette checks; these do not close complete act or character/team route gaps.

Starpost Valley phase 4 (2026-10-10): the [festival and lake matrix](../architecture/designs/2026-10-09-starpost-valley.md#festival-and-lake-route-matrix) adds native solo Sonic/Tails/Knuckles at 320/400 through Race, Ring Hunt, snowboard, lake and Ice Cap fishing with result consumption and whole-registry restore/replay. Wider viewport/donor/team, load/respawn and interaction-boundary obligations remain open.

Starpost Valley integration (2026-10-10): the [integration route matrix](../architecture/designs/2026-10-09-starpost-valley.md#integration-route-matrix) covers native solo Sonic/Tails/Knuckles at 320/400px through the real farm → inn → farm loop, purchases and donor music, with whole-registry rewind/replay. The separate schedule check exercises real slope floors and doorway bases. Wider widths, donors, follower/team and respawn/festival/day-end breadth remain open; the scene valley fallback was subsequently removed by phase 4.

Starpost Valley P1 (2026-10-09): the [real valley matrix](../architecture/designs/2026-10-09-starpost-valley.md#actcharacter-route-matrix-and-rewind-spots) records real S3K solo Sonic/Tails/Knuckles routes at 320/400px, both loop paths, source collision/colour equality, native ability/occlusion visuals and a mid-valley restore/replay spot. Checkpoint respawn, interaction and loop-boundary rewind, load/history isolation, broader viewport/donor/team and scene/act handoff obligations remain open. This prototype does not certify stock GHZ or the complete level standard.

Mutator Lab expansion (2026-10-08): the [all-game affected-mechanic matrix](../architecture/validation/levels/mutator-lab-native-games.md) records native S1/S2/S3K focused cells and remaining composed capture/domain/broad obligations. Complete act, team, donor and viewport breadth remains unqualified.

Stock S2 Emerald Hill 1 (2026-11-20): positioned loop capture checks verified
solo Sonic's motion through the loop at 320 and 800 EDGE. Complete act,
checkpoint, team, donor and rewind coverage remain inherited gaps.

Mutator Lab (2026-10-07): the [S2 EHZ1 prototype matrix](../architecture/validation/levels/mutator-lab-s2-ehz1.md)
tracks native solo-Sonic opening play, configuration/load boundaries, selective
presentation and effective-state rewind. Execution and audiovisual evidence are
pending; this does not certify an act-clear, teams, donors or other viewports.

Emerald Remix example (2026-10-21): the [remix and Clover Valley matrix](../architecture/validation/levels/emerald-remix.md) records the recipe-built EHZ1 structure, an uninterrupted Sonic solo run of the remixed act and of the original Clover Valley to native results, EHZ2 → Clover Valley → CPZ1 progression, and editor import/project/export/playtest of both levels. Characters, teams, viewports, donors, rewind and respawn remain open; this does not certify stock EHZ.

Tide Circuit creator fixture (2026-10-07): the [two-act matrix](../architecture/validation/levels/tide-circuit.md) records actual runtime consumers, original floor traversal, tagged saves, event and world rewind, fresh loads and results-driven handoff. Execution and viewport/donor/character/team breadth remain explicit; the fixture does not certify stock receiving acts.

Stock parity round 3 (2026-10-08, private candidate): the [continued audit](../architecture/audits/2026-10-07-stock-parity-gap-verification.md) records native cross-game death-radius reset, S2 seventh-emerald results and [HCZ fan-child matrix follow-through](../architecture/validation/levels/s3k-hcz1-sonic.md#stock-fan-child-follow-up--2026-10-08). Root composition `84f0c20f11` against published `d740b7a0` passes 275 focused cases without failures/errors/skips. MZ1's 192 differences and the S2 results walk close in the individual normal trace lanes; returned HCZ remains unchanged. A whole fresh S1 timing fixture is withheld after downstream closure failures. Combined canonical verification completes 17 cases with four qualified assertion failures and no errors/skips, preserving the lane profiles. Candidate/actual-main ordinary and fresh guards remain pending. Existing stock act, character/team, viewport/donor, load/respawn, whole-route rewind and native presentation gaps are not certified by these local fixes. The earlier follow-ups below retain their dated scope.

Fresh stock parity recheck (2026-10-07): the [combined audit](../architecture/audits/2026-10-07-stock-parity-gap-verification.md#completed-ordinary-baseline) records current failures in selected SSZ/LRZ/MHZ/DEZ cold-route and rewind tests on both baseline and candidate. The dated campaign milestones below retain their historical evidence; they are not current passing qualification for those failing test identities. Ending implementation, native presentation and supported route breadth remain separate obligations.

Sonic Survivors (2026-10-07): the [mod act/character matrix](../architecture/designs/2026-10-06-sonic-survivors.md#v2-affected-actcharacter-matrix) records solo Sonic/Tails arena traversal, ARZ ceiling containment, modal input, lost-ring provenance/rewind and changed boss presentation. The [horde and encounter follow-up](../architecture/designs/2026-10-06-sonic-survivors.md#escalating-hordes-and-fever-2026-10-07) adds population, pressure, Fever and growing-projectile rewind obligations. The [six-slot build follow-up](../architecture/designs/2026-10-06-sonic-survivors.md#tougher-enemies-and-six-slot-builds-2026-10-07) adds loadout eligibility, new upgrade stats and escalating hit-toll rewind checks. The [damage/reward follow-up](../architecture/designs/2026-10-06-sonic-survivors.md#damage-feedback-and-enemy-drop-consolidation-2026-10-07) covers delayed destruction popups and live enemy-drop consolidation. The [music/fade follow-up](../architecture/designs/2026-10-06-sonic-survivors.md#continuous-music-and-short-lost-ring-fades-2026-10-07) adds Sonic/Tails power-up audio expiry and short lost-ring fade/rewind checks. The [roguelike-depth follow-up](../architecture/designs/2026-10-06-sonic-survivors.md#roguelike-depth-and-one-difficulty-curve-2026-10-07) adds chest/evolution rewind, rules, unlocks, both leaders' perks, zone-event and warden checks on EHZ1, plus an opt-in route balance probe. Donor and per-act boss rewind gaps remain explicit; this does not certify stock S2 acts.

Putt Putt Paradise (2026-10-05, obstruction follow-up 2026-10-06): the [EHZ1/EHZ2 golf matrix](../architecture/validation/levels/putt-putt-paradise-ehz.md) tracks fresh Sonic/Tails routes across the five actual viewport presets, every local pairing, held-course rollback/rewind, native rendering and two-JVM direct play. Short checks cover rolling side entry into a ROM upward spring and 90° chip clearance against a controlled solid wall, both characters/facings with forward replay. Execution and remaining donor/parity/rewind breadth are recorded in the local delivery plan; this is an intentional mod course, not stock EHZ certification.

Infinite Sonic prototype (2026-10-01): the [mod GHZ1 matrix](../architecture/validation/levels/infinite-sonic-ghz1.md) records 20 passing focused ROM-backed checks for ring collection, bidirectional gap jumps, terrain-aware encounters, damage, attacks, traversal, backtracking, reload and rewind/replay, confirmed through queued Maven on 2026-10-02. Five supported widths are covered for solo Sonic. Version 0.8.0 extends the course to all 18 GHZ–SBZ acts, each with a focused build/start/dry-course traversal check (61 tests passing). Version 0.10.0 adds per-zone badnik line-ups and a session lives/CONTINUE death menu; 0.11.0 derives line-ups from each act's stock placement, earns lives only from rings and makes CONTINUE revive in place (74 tests passing). Version 0.12.0 adds platform stretches of stock Obj18/Obj52 stepping stones, crossed by real physics in each act that places them at 4:3 and 16:9 (129 run, 14 skipped for the seven acts without usable stones). Version 0.13.0 adds shield-monitor and 20-ring hit absorption and a slower scroll (134 run, 14 skipped); 0.14.0 spills the toll's rings, lowers the top speed and moves the follow point to 30%. Version 0.15.0 adds Super Ring and Invincibility monitors and EXIT/Escape title requests; 0.16.0 adds high routes, reached by real physics in five zones, and per-zone hazards whose timing trials pass and hit in all six (187 run, 12 skipped). Version 0.17.0 replaces the low ledges with stepped high roads 128 px up (climbed by real physics in five zones), triples sparse signature hazards and drops Invincibility (186 run, 12 skipped). Version 0.18.0 moves the follow point to 45%, keeps rings on CONTINUE, ramps speed-ups, keeps the background continuous across window shifts in every zone and adds saved per-zone leaderboards with a title attract board (194 run, 12 skipped). GPU presentation, donor and automatic respawn coverage remain open; this does not certify stock GHZ.

S2 playable-art/spring/Coconuts follow-up (2026-10-07): the [lane audit](../architecture/audits/2026-10-07-s2-parity-gap-verification.md) records semantic Tails DPLC initialization, native spring facing/equality gates and nearest-player Coconuts targeting with rewind continuation. The final spring initialization correction returns at the native initialization-only boundary (36ce; 30 focused cases pass). Local composition replay closes ARZ (19,884 → 0 errors) and following SS7 art (22,405 → 0); every compared segment through 17 has zero physics/art differences. Special stages 2/5/6, EHZ1, ARZ and CPZ standalone fixtures and the complete-emerald prefix pass. The full chain remains red on ten gap-clock axes and the SS7 results walk at cursor 101691; the first gap edge expects clock 10308 but observes 10268 on the special-stage → EHZ1 segment-2 handoff. [Actual-main qualification](../architecture/audits/2026-10-07-stock-parity-gap-verification.md#actual-main-delivery-qualification) retains 27 inherited ordinary failures and 62 literal skips with zero errors; all 672 fresh guards pass. Production P1/P2 solid-checkpoint dispatch, full act matrices, donor/roster/wider-view and load/respawn breadth remain inherited obligations. No stock S2 act is certified by these focused checks.

S1 returned-player art/input follow-up (2026-10-07): the [lane audit](../architecture/audits/2026-10-07-s1-parity-gap-verification.md) records results-entry, release-prelude, zero-tail and art-hold rewind regressions. The shared common-load correction synchronously publishes scheduled BK2 logical input through the live GameLoop InputHandler without consuming a cursor row or writing persistent sprite forced masks. Local composition replay advances the chain stop from segment 12 to 33 and closes the three earlier art gaps; segment 8 remains at zero errors. MZ1 segment 7 falls from 5,466 to 192 physics-group errors, first row 3261 Y $03CB/$03D5; MZ2 segment 12 falls from 196,129 to three queue-state auxiliary comparator differences at row 101, with no animation differences, bootstrap errors or warnings. Seven later gap mismatches and segment 33 remain open (incomplete: 3,192 errors; first row 356 dynamic_art.edges); walk ownership is lost in TITLE_CARD at cursor 210395. Both prefix cases pass. Shared-input focused validation passes 82 cases with no failures/errors/skips; canonical composition has 16 cases, three chain assertion failures and no errors/skips. [Actual-main qualification](../architecture/audits/2026-10-07-stock-parity-gap-verification.md#actual-main-delivery-qualification) retains 27 inherited ordinary failures and 62 literal skips with zero errors; all 672 fresh guards pass. These bounded checks do not supply the missing stock per-act matrices or certify donor/team/viewport, load/respawn and whole-route rewind breadth.

S1 SBZ/FZ scrolling follow-up (2026-10-07): the [stock parity audit](../architecture/audits/2026-10-07-stock-parity-gap-verification.md#sbz-act-1-owning-routines) records twenty focused cases for REV01 cloud/building bands, signed fractional motion, rewind state and cache-window geometry at five widths. These establish local scroll arithmetic, not renderer tile residency or whole-act visuals. Native checkpoint background-X preservation and reused same-act handler initialization remain inherited gaps; stock SBZ1/SBZ2/FZ matrices and donor/team/load/respawn coverage remain pending.

S1 lifecycle follow-up (2026-10-22): the [bounded lifecycle audit](../architecture/audits/2026-10-22-s1-lifecycle-gap-closure.md) covers provider re-entry at two distinct camera seeds and fractional-state restore/replay for every S1 scroll handler, native setup after lamppost BG-word restoration, actual GHZ same-act reload and lamppost death reload, repeated GHZ credits and the LZ3 credits bank through the production GameLoop with EGL. The generic GHZ1 standalone trace now executes reference-closure validation. A bounded SBZ3 follow-up also verifies native LZ scroll selection through actual full load, SBZ2 progression, rendered wrong-routine control, checkpoint reload and fractional replay while retaining SBZ3 terrain/progression identity. These close the narrow provider/checkpoint obligations above; complete SBZ1/SBZ2/FZ and other stock per-act matrices, ordinary later-zone lamppost routes, full campaign rewind and donor/team/viewport breadth remain pending.


LBZ1 trace-campaign follow-up (2026-10-03, Ribot update 2026-10-07): the [focused act matrix](../architecture/validation/levels/s3k-lbz-act1.md) covers cup contact and control ownership, rolling-drum deletion, the miniboss fatal hit, carried-results retirement and the retained title reset, and the Act 1→2 camera hold, each with restore/replay. Ribot now returns from initialization before its first active orbit, with child-graph restoration covered. The fresh Sonic+Tails trace matches through row 30581 but is still red (1,665 errors; first row 30582 `tails_y`, native `$013D`, engine `$012C`). Full-route, viewport, donor and roster obligations remain open.

LRZ2 flame-shield follow-up (2026-09-30): the [Act2 matrix](../architecture/validation/levels/s3k-lrz-act2.md#flame-jet-fire-shield-immunity-2026-09-30) records real collision/shield regressions for all four shields and 167 focused tests without skips. Both jet variants now publish the ROM fire-immunity flag. The [2026-10-06 touch-profile guard follow-up](../architecture/validation/levels/s3k-lrz-act2.md#flame-touch-profile-guard-follow-up-2026-10-06) retains those semantics and coverage. Inherited route/rewind, donor, viewport and roster gaps remain.

LRZ2 background seam follow-up (2026-09-30): the [Act2 matrix](../architecture/validation/levels/s3k-lrz-act2.md#background-window-seam-2026-09-30)
records the direct-load source-row regression at all five widths and after rewind.
The initial physical tilemap must yield to streamed layout rows; broader route,
donor/team and native whole-scene obligations remain separate.


LRZ1 arm-explosion visibility follow-up (2026-09-29): the
[act matrix](../architecture/validation/levels/s3k-lrz-act1.md#arm-explosion-renderer-follow-up-2026-09-29)
adds a fresh-level production-init regression for renderer readiness and every
ROM explosion pixel. Previous burst-count/replay checks did not establish
visibility; native presentation remains blocked by the documented GL context.

LRZ horizontal-button orientation follow-up (2026-09-29): the
[Act 1](../architecture/validation/levels/s3k-lrz-act1.md#horizontal-button-orientation-2026-09-29)
and [Act 2](../architecture/validation/levels/s3k-lrz-act2.md#horizontal-button-orientation-2026-09-29)
matrices record placement-flip coverage through press/release and recreation.
Inherited route and whole-scene presentation gaps remain open.

Focused validation on develop, base `5a855456312` (Java 21; absolute S3&K ROM
path supplied, CRC32 `63522553`):

```sh
python3 tools/testing/maven_queue.py -Dmse=off '-Dtest=TestLrzButtonHorizontalRendering,TestLrzDoorsButtonsAndTriggers,TestLrzDoorButtonRewindSpots,TestS3kLrzButtonHorizontalLandingHeadless,TestS3kAiz1SkipHeadless,TestSonic3kLevelLoading,TestSonic3kBootstrapResolver,TestSonic3kDecodingUtils,TestPatternSpriteRendererCorruptionGuard,TestObjectPriorityBucketGuard' "-Ds3k.rom.path=$PWD/Sonic 3 & Knuckles (W) [!].gen" test
python3 tools/testing/maven_queue.py -Dmse=off -Dtest=TestLrzButtonHorizontalRendering test
```

The first run passed 87 checks and failed the eight new cases because their
fixture omitted post-construction service injection. After correcting that
fixture, the second run passed all eight cases. Neither run skipped tests.
The production fix was unchanged between runs. This is focused validation,
not a full-suite pass. The change-based plan selected 2,947 classes due to an
unrelated untracked S2 movie; proportionate validation covers this object's
placement-only draw arguments, interaction states and recreation. No gameplay,
shared renderer, art decoder or timing behavior changed. No visual capture run.

The [Lava Reef flame check](../architecture/validation/levels/s3k-lrz-act1.md#fireworm-flame-release)
covers the first random hold and the frame when the head, pieces and flames
stop hurting the player. [Act 2](../architecture/validation/levels/s3k-lrz-act2.md#fireworm-flame-release)
uses the same chain. Coverage includes rewind through the release.

LRZ Fireworm follow-up (2026-09-29): the
[Act 1](../architecture/validation/levels/s3k-lrz-act1.md#fireworm-defeat-and-palette-audit-2026-09-29)
and [Act 2](../architecture/validation/levels/s3k-lrz-act2.md#fireworm-defeat-and-palette-audit-2026-09-29)
matrices record defeat scatter/deletion, orphan rewind and loaded palette checks.
Full route-product and native whole-scene presentation gaps remain inherited.

LRZ1 sinking-rock art follow-up (2026-09-29): the
[Act 1 matrix](../architecture/validation/levels/s3k-lrz-act1.md#sinking-rock-art-binding-correction-2026-09-29)
records the ROM `$0D3` tile-base correction, a loaded-sheet regression for
both acts, and 154 focused passes without skips. Gameplay capture is blocked
by this environment's GLSL support; inherited route/configuration and native
whole-scene coverage gaps remain open.

SOZ2 opening-priority follow-up (2026-11-02): the [Act2 matrix](../architecture/validation/levels/s3k-soz-act2.md#opening-sandfall-priority-regression-2026-11-02) records the exact-entry path-trigger regression and its bounded coverage; broader route and presentation gaps remain.

SOZ1 Egg Golem art admission (2026-12-01): the production test fills three
of the four module FIFO positions, proves the boss remains in init without a
partial submission, and verifies one ordered Body/Sand pair when space frees.
The existing encounter and rewind test covers the ordinary queue and child
graph. The powered Knuckles SOZ replay reaches the full comparison gate with
an earlier ring and queue discrepancy. Broader route products and presentation
coverage remain open. See the [trace frontier log](trace-frontier-log.md#2026-12-01--sandopolis-miniboss-kosm-admission).

The SOZ2 [fixed boss inputs](../architecture/validation/levels/s3k-soz-act2.md#fixed-inputs-from-the-arena-to-lava-reef-2026-12-16) cover Knuckles at 800 and Tails at 400 and with Sonic 2 movement at 800 through the capsule, results and playable LRZ1.

The SOZ2 [Hyudoro capsule check](../architecture/validation/levels/s3k-soz-act2.md#hyudoro-capsule-edge-landing-2026-12-01) covers Sonic's ride and velocity at the edge of the native top surface.

The SOZ2 [bridge collapse check](../architecture/validation/levels/s3k-soz-act2.md#bridge-collapse-rider-release-2026-12-01) covers retained standing on the conversion frame and release on the following collapse-wave dispatch.

The SOZ2 [cold movement check](../architecture/validation/levels/s3k-soz-act2.md#cold-movement-and-lost-rings-2026-12-16) compares four native-width starts through their first death. Knuckles recovers his lost ring on the cartridge input. The team's spill still has a timing gap. None of these inputs proves a clear.

The retired SOZ2 [Sandworm slot reuse check](../architecture/validation/levels/s3k-soz-act2.md#sandworm-slot-reuse-and-tails-recovery-2026-12-02) covers the live warning code, the retained Tails CPU word and recovery after the slot clears.

The SOZ2 [rappel rider ring check](../architecture/validation/levels/s3k-soz-act2.md#rappel-wire-rider-ring-collection-2026-12-02) covers Tails collecting a placed ring while the wire owns movement and permits his touch scan.

The SOZ1 [wide Golem room check](../architecture/validation/levels/s3k-soz-act1.md#golem-room-in-wide-pictures-2026-12-28) covers the doorway, door, Golem and floor at every picture width in both draw modes. The same test covers HCZ2's crushing wall and HTZ1's earthquake at 400.

The SOZ1 [Hyper attack check](../architecture/validation/levels/s3k-soz-act1.md#hyper-attack-contact-2026-12-01) covers a placed Skorp's same-slot explosion, repeat contact and rewind recreation.

The SOZ1 [invisible block check](../architecture/validation/levels/s3k-soz-act1.md#invisible-block-push-while-riding-2026-12-02) covers the block's underside edge and the later Rockn shell ride.

The SOZ1 [leftward air ceiling check](../architecture/validation/levels/s3k-soz-act1.md#leftward-air-ceiling-overlap-2026-12-02) covers right-wall separation at the `$14` depth boundary after Sonic leaves the shell.

The SOZ1 [Rockn shell left-side check](../architecture/validation/levels/s3k-soz-act1.md#rockn-shell-left-side-stop-2026-12-02) covers retained ground speed on the exact edge and the speed clear on a three-pixel overlap.

The SOZ1 [Sandworm retirement check](../architecture/validation/levels/s3k-soz-act1.md#sandworm-slot-retirement-2026-12-02) covers parent and body slot ownership, the live delete marker and its next dispatch after rewind.

The SOZ2 [seamless fade release check](../architecture/validation/levels/s3k-soz-act2.md#seamless-fade-release-clock--2026-12-02)
covers the retained clock and the frame that releases the controller locks.

SOZ1 Knuckles bonus-route follow-up (2026-10-21): the
[Act 1 matrix](../architecture/validation/levels/s3k-soz-act1.md#natural-knuckles-glowing-sphere-release-2026-10-21)
records an independent natural `$1400` title/release/first ordinary input tick
regression and a controller-only script/BK2 refresh on `bf2c7c721`. The entire
unchanged `TestSozColdRouteCapture` passes nine cases without skips, preserving
both bonus-load history resets, the three semantic bonus replay windows, all
29 Knuckles route windows, actual boss/results and playable SOZ2. Production
readiness workloads remain intact. Broader route products and native timing,
pixel and whole-world parity remain open.

SSZ EggRobo Shot shield follow-up (2026-10-21): the
[Act 1 matrix](../architecture/validation/levels/s3k-ssz-act1.md#eggrobo-shot-shield-descriptor--2026-10-21)
records the inherited zero-byte/`NONE` descriptor contract through actual
Body/Gun allocation and public P1 arming, with both horizontal directions and
all four real shields through the completed-list touch consumer. This bounded
component correction preserves ordinary shield-loss hurt; route, configuration,
native presentation and existing rewind breadth gaps remain inherited.

S3K seven-emerald starpost correction (2026-10-29): the [HCZ2 obligation update](../architecture/validation/levels/s3k-hcz2.md#seven-emerald-starpost-invitation--2026-10-29)
separates short general eligibility and actual-ROM allocation/art/rewind
component checks from the original native 320 Sonic+Tails continuous route.
Restored invitation work removes two unmatched completions; the existing
strict-red HCZ row 1748 boss/contact frontier and MGZ admission stop remain.
No complete act, broader viewport/donor/team matrix or native pixels are certified.

The [independent starpost lifecycle follow-up](../architecture/audits/2026-10-29-s3k-campaign-terminal-certification.md#inherited-starpost-lifecycle-repair--2026-10-29)
extends this component floor with ordinary orbit exhaustion/no-art and
ring-loss-after-activation entry, all three bonus families and destructive
restore/replay. The HCZ2 matrix retains its route and configuration gaps.

Draw ownership follow-up (2026-10-31) adds bounded redraw/rewind obligations to the
[MGZ2 matrix](../architecture/validation/levels/s3k-mgz-act2.md#draw-ownership-follow-up-2026-10-31),
[ICZ1 matrix](../architecture/validation/levels/s3k-icz-act1.md#draw-ownership-follow-up-2026-10-31), and
[FBZ2 matrix](../architecture/validation/levels/s3k-fbz-act2.md#draw-ownership-follow-up-2026-10-31).
The three-frame GHZ1/EHZ1/AIZ1 rendering smoke witness compares registered state
before and after repeated pictures. These checks do not certify routes or cover
the frozen logical draw-write debt listed in the
[live frame pacing design](../architecture/designs/2026-10-31-live-frame-pacing-design.md#implementation-units).

## Historical S&K campaign snapshot — 2026-09-28

This September snapshot reconciles its dated milestones against integrated
`ee8e470e4`. Its task exclusions are historical; the October 13 summary above
reopens Knuckles MHZ and ending work.
Earlier entries retain their historical scope; their old “pending” labels are not
current blockers where a later entry records completion. No zone is certified by
route completion alone. Viewport, supported donor/roster, lifecycle, rewind and
native presentation obligations remain in the linked matrices.

| Zone | Observed route coverage | Current work / remaining acceptance |
| --- | --- | --- |
| [MHZ](../architecture/validation/levels/s3k-mhz-act2.md) | Native Sonic, Tails and native pair complete both acts; 800px Sonic completes both acts and reaches playable FBZ, with 25 whole-world replay windows. | The [six-issue boss follow-up](../architecture/validation/levels/s3k-mhz-act2.md#end-boss-lifecycle-follow-up--2026-11-02) adds positioned burst/camera/ring and rewind checks; native and full-route limits remain explicit. Native camera/pillar corrections and persistent vine-rider rewind are integrated (`a6df1f1d0`, `936292c33`). Broader viewport/donor and native presentation obligations remain. MHZ Knuckles expansion remains excluded by the accepted scope. The [Post Two Ambush example](../architecture/validation/levels/s3k-mhz-act1.md#post-two-ambush-local-prototype--2026-10-07) separately covers the second checkpoint, retry and rewind in a bounded solo-Sonic encounter. |
| [FBZ](../architecture/validation/levels/s3k-fbz-act1.md) | Act 1 native Sonic, Tails, Knuckles and 320/400 native pair reach released Act 2; frozen Tails/Knuckles inputs pass 44/50 whole-world replay windows. Act 2 retains its documented completion matrix. | Shield ownership and elemental animation across the act reload, plus attack-warning eye-overlay draw and ROM art/color checks, are recorded in the Act 1 matrix. Tails debris corrections and Knuckles input recovery are integrated (`10b066947`, `192a9956d`). Wider/donor and native presentation obligations remain. |
| [SOZ](../architecture/validation/levels/s3k-soz-act2.md) | Native solo Sonic, Tails and Knuckles complete both acts; Knuckles also completes Act 2 at 800px with whole-world replay. | The Knuckles reset and repaired routes are integrated (`49586cd86`, `38f799053`). The 2026-10-13 wide recording refresh (`8837dc657`) preserves native hurt gravity; all nine cold-route cases pass on `a2280d37b`. Other viewport/donor products and native presentation acceptance remain. |
| [LRZ](../architecture/validation/levels/s3k-lrz-act2.md) | Native Sonic/team, solo Tails and Knuckles chains reach the appropriate next stage; repaired Knuckles route reaches HPZ; solo Sonic clears the cold boss act into HPZ ([2026-10-16](../architecture/validation/levels/s3k-lrz-boss.md#solo-sonic-cold-fight-2026-10-16)). | The transport/glide repair and revised route are integrated in `49586cd86`; the [cold800 first-crusher follow-up](../architecture/validation/levels/s3k-lrz-act1.md#2026-09-28--lrz-cold-widescreen-crusher-lock-and-explosion-rewind) is integrated in `25609a0ab`, with40 two-cycle full-registry checkpoints and the native full-zone clear rechecked on destination. Broader widths/donors and native presentation remain. |
| [SSZ](../architecture/validation/levels/s3k-ssz-act1.md) | Native Sonic, Tails and pair complete Act 1; Tails and the pair complete 800px into DEZ. The new paired route retains44 two-cycle world spots and actual load/control/history boundaries. Opening Death Egg camera tracking has focused signed-delta and five-width graph-recreation/replay coverage. The actual Knuckles two-fight fixture continues through flight, both credits and terminal/title at320/800 for all three emerald-progress values. | Selected original-game fight presentation is corroborated; this is not whole-scene parity or a joined cold LRZ-to-ending campaign. Remaining donor/roster, lifecycle and presentation products stay open. |
| [DEZ](../architecture/validation/levels/s3k-dez-act2.md) | Native Sonic, Tails and pair complete both acts; Sonic clears Act 1 at800px into released Act2 with58 whole-world replay windows. Four selected cold ordinary routes continue through the final fight, native D01 rescue, both credits and Start/title; three incoming DDZ scenarios also have continuous ending qualification. | The captured turbine contact-owner fix and800px Act1 route are integrated (`f733fddb8`). Remaining viewport/donor/team, lifecycle and native-presentation breadth stays explicit; positioned checks do not certify other cold products. |
| [DDZ](../architecture/validation/levels/s3k-ddz.md) | Fresh Super and positioned incoming Hyper complete at320/800. The selected native cold emerald-team and positioned incoming Hyper routes continue through native D01 rescue, both credits, post-credits and Start/title. | Native whole-scene comparison and remaining supported viewport/donor/team and lifecycle products remain open. |

The shared seamless-presentation fix (`8258c3aed`) retains sprite publication
across in-place reloads and MHZ's background scroll origin. Combined ordinary
validation on `760a22892` completed 25,122 tests: one stale FBZ debris-lifetime
assertion, zero errors, 29 inherited skips. That oracle is corrected in
`936292c33` and its complete class plus defeat-child checks pass 24 tests.
All 672 structural guards passed. This is not a claim of a green full-suite run;
post-integration focused verification of `f411b75db` passes 122 ordinary cases,
six FBZ route cases and five separate structural guards, all with zero skips.

DEZ800 Act1 is integrated with21,100 frozen ordinary inputs, both eight-hit
phases, real load at19,889 and released Act2 control. Destination checks pass35
cases with zero skips; the [Act1 matrix](../architecture/validation/levels/s3k-dez-act1.md#2026-09-28--sonic-cold-800px-act-1-completion-and-turbine-contact-rewind)
records the58 whole-world replay windows and fresh videos. The continuing
Act2 input-authoring frontier reaches the lower gravity section but is not yet
a completed or independently certified Act2 product.

## Historical milestone ledger

[SOZ Knuckles Act1](../architecture/validation/levels/s3k-soz-act1.md#solo-knuckles-cold-completion-2026-09-27)
now has a24,059-input cold route through a real bonus visit/return, golem,
results and playable Act2, with29 full-world replay windows and both bonus
load history resets. Fresh native320 capture passes; wider/native-parity
acceptance and Knuckles Act2 remain open.
The [2026-10-03 controller refresh](../architecture/validation/levels/s3k-soz-act1.md#bonus-return-controller-refresh-2026-10-03)
re-authors the movie for the corrected bonus setup pass; all five solo cold cases pass.

[SOZ solo Sonic Act1](../architecture/validation/levels/s3k-soz-act1.md#solo-sonic-cold-completion-2026-09-27)
now has a31,671-input cold route through the golem, results and playable Act2,
with a fresh native320 movie and a dedicated full-world replay acceptance row.
Solo Sonic and Tails now complete both acts; Knuckles Act1 is covered below.
Knuckles Act2 and native-presentation breadth remain open.

SOZ [Act1](../architecture/validation/levels/s3k-soz-act1.md#production-display-lifecycle-refresh-2026-09-27)
and [Act2](../architecture/validation/levels/s3k-soz-act2.md#production-display-lifecycle-refresh-2026-09-27)
now exercise the actual320/352/400/528/800 menu presets for all physical posts,
repeated supported-team reloads and connected Act2 mechanisms:509 focused
checks, zero skips, including480 real death/reloads. Earlier512/640 cases are
historical custom-width evidence; full cold-route and native-presentation gaps
remain open.

The [Knuckles transport-reset follow-up](../architecture/validation/levels/s3k-lrz-act2.md#knuckles-transport-glide-reset-and-route-repair-2026-09-27)
reauthors the affected late Act2 inputs after the ROM-backed glide reset. The
candidate49,526-input cold route reaches playable HPZ with89 restore/replay windows;
fresh independent capture has no deaths. Shared-change broad validation and
integration remain pending; prior completion details below are historical.

[Knuckles LRZ2 completion](../architecture/validation/levels/s3k-lrz-act2.md#knuckles-cold-act2-completion-and-direct-hpz-2026-09-25)
now reaches playable Hidden Palace from cold Act1 in52659 inputs, zero deaths,
with81 additional restore/replay windows (289 across the five Knuckles tests).
The route exposed and repairs a stale collision-probe flag affecting balance
after rewind. The three mandatory native320 LRZ cold chains are complete;
broader products, native presentation and campaign integration remain open.
Earlier milestone notes below retain their historical scope.

[Knuckles LRZ2 upper climb](../architecture/validation/levels/s3k-lrz-act2.md#knuckles-upper-climb-and-door-release-2026-09-25)
now reaches the eastern door approach in40046 cold inputs, zero deaths, with53
additional restore/replay spots (101 Act2,208 across the Knuckles route tests).
Direct HPZ completion and the remaining campaign acceptance remain open.

[Knuckles LRZ2 middle route](../architecture/validation/levels/s3k-lrz-act2.md#knuckles-cold-lower-route-and-upper-tube-arrival-2026-09-25)
now reaches the upper tube arrival from cold Act1 in33763 inputs, zero deaths,
with 48 Act2 restore/replay spots and a matching fresh capture. Act2 completion,
direct HPZ, broader products and campaign integration remain open.

[Knuckles LRZ2 current-physics first-door exploration](../architecture/validation/levels/s3k-lrz-act2.md#knuckles-current-physics-first-door-proposal-2026-10-21) now preserves all24028 accepted handoff inputs and26428 R5 approach inputs in a26635-row ordinary proposal. Actual button press26510, door fully open26573 and grounded/free passage26634 at2796/1900 retain3 rings/3 lives without hurt/death. This is bounded input exploration with production loader/all-row proof, not a fresh qualifier pair, maintained method replacement or new rewind coverage. The three longer maintained Knuckles methods/controllers remain unchanged with current input5027 negatives pending.

[Independent Knuckles LRZ2 incoming first-door check](../architecture/validation/levels/s3k-lrz-act2.md#independent-knuckles-incoming-first-door-check-2026-10-21) has a fixed26635-row proposal with two matching full51-field ordinary static replays, initialized six-HP admission, actual load/history retirement and earned3-ring first-door passage. Its exact independent method passes1T/0F/0E/0S with17 destination45-input full-registry replay windows and all60 keys. Existing five method bodies and14 resources remain byte-exact; longer current input5027 negatives are not propagated or waived. This does not certify Act2 completion or native/HPZ/campaign breadth.

The [October29 native crusher-timer correction](../architecture/validation/levels/s3k-lrz-act1.md#native-crusher-timer-first-dispatch--2026-10-29)
removes an extra initializer-only tick before the world-change/bridge request.
Its93 focused cases pass without skips, but both maintained routes still die
in Act1 at15323/5027, before all17/48 destination windows. The first bridge
contact now matches native722; per-input admission hold723 remains open.
It does not reinstate historical Act2 windows or certify later route/campaign breadth.

[Knuckles LRZ1 current-physics fight/handoff](../architecture/validation/levels/s3k-lrz-act1.md#knuckles-current-physics-fight-and-act2-handoff-2026-10-21) now preserves the accepted20500-input arrival prefix, defeats the six-health miniboss and reaches released Act2 in24028 inputs with zero death/life loss. The exact second method passes1T/0F/0E/0S with68 all-key45-input replay windows (54 source/14 destination), real Level/ObjectManager replacement and nonempty-history retirement, plus45 successive moved/free destination inputs. Positive-ring carry/recovery/reset from positive remain gaps. The other three methods and other route resources remain unchanged with inherited current input5027 negatives pending; broader products and longer Act2/directHPZ/campaign propagation remain open.

The [current-physics Knuckles LRZ1 miniboss leaf](../architecture/validation/levels/s3k-lrz-act1.md#knuckles-current-physics-miniboss-arrival-2026-10-21) has20500 ordinary inputs, all70 original plus14 added full-registry45-input replay windows, real cloud escape and initialized six-health/gate admission. The exact first method passes1T/0F/0E/0S. That first-method result remains separate; the fight/handoff follow-up above qualifies only the second method. The other three methods and unpropagated longer controllers retain inherited current input5027 negatives.

The [LRZ1 door contact check](../architecture/validation/levels/s3k-lrz-act1.md#opening-door-push-release) exercises a real push followed by the door crossing the native vertical contact limit. Broader route and configuration coverage remains open.

Knuckles LRZ1: the [cloud escape follow-up](../architecture/validation/levels/s3k-lrz-act1.md#knuckles-cloud-escape-follow-up-2026-09-25) corrects glide-landing animation ownership, with production movement/rewind checks in both gravity directions and a fresh cold encounter capture. Full Knuckles completion remains open.

LRZ1 cloud-contact follow-up: the [Act 1 matrix](../architecture/validation/levels/s3k-lrz-act1.md#cloud-special-contact-and-revised-late-ascent-2026-09-24) records the real-controller regression, deferred contact rewind and reauthored cold ascent. The [cold miniboss arrival](../architecture/validation/levels/s3k-lrz-act1.md#cold-miniboss-arrival-and-final-lower-route-door-2026-09-24) extends this to thirteen routes and159 replay spots, with the final door and native priority marker asserted. The [hand-shot response check](../architecture/validation/levels/s3k-lrz-act1.md#miniboss-hand-shot-shield-response-2026-09-24) covers shield deflection and harmless-flight recreation. The [ordinary cold clear](../architecture/validation/levels/s3k-lrz-act1.md#ordinary-cold-miniboss-clear-and-act2-handoff-2026-09-24) now extends this to fourteen routes and 185 replay spots, including defeat/results/playable Act2 with zero deaths. It also fixes retired crusher-piece lifetime and pending arena-gate restoration. The [Act2 title camera release](../architecture/validation/levels/s3k-lrz-act2.md#act-title-vertical-camera-release-2026-09-24) now covers the missing vertical boundary workers and keeps the cold climb visible. The [drill replacement check](../architecture/validation/levels/s3k-lrz-act1.md#native-drill-replacement-and-detached-debris-2026-09-24) additionally verifies slot retirement and independent debris priority/recreation. The [cold Act2 climb and pipe passage](../architecture/validation/levels/s3k-lrz-act2.md#cold-climb-door-eight-and-pipe-passage-2026-09-24) now has36204 preserved inputs and31 Act2 replay spots. Full Act2 completion and other route products/breadth remain open.

The [solid-hit spill checks](../../src/test/java/com/openggf/level/rings/TestLostRingObjectInstance.java)
cover damage before and after the first free slot has had its turn. The two
Flying Battery recordings and the full IceCap recording match all four
waiting owners and all 51,923 moving ring observations. The Marble Garden
Knuckles control still has a one-slot difference on the spike child itself,
before both spill owners. Other sources of damage need their own checks.

The FBZ1 background handoff regression covers retained outdoor mode and scroll
through the seamless terrain reload. The FBZ2 regression covers scroll
publication and rewind with a seeded empty cloud address. The cartridge
allocator stops at its first failure, so pressure alone produces a missing
suffix. Full-route checks and remaining obligations are in the
[FBZ matrix](../architecture/validation/levels/s3k-fbz-act2.md).

FBZ2 laser-room graphics: the [Act 2 matrix](../architecture/validation/levels/s3k-fbz-act2.md)
tracks native child sprite priority and an independent rendered-tile comparison
at the room-exit plane swap. Execution and inherited visual gaps are recorded
in the [graphics audit](../architecture/audits/2026-09-14-fbz2-laser-room-graphics.md).

The [standard](../guide/contributing/level-test-standard.md) defines required coverage;
the [delivery plan](../architecture/plans/2026-09-13-level-test-standardisation.md)
defines the audit, pilots, reporting and migration work. This ledger starts the
backlog; it is not a completed coverage audit.

The [FBZ Act 1](../architecture/validation/levels/s3k-fbz-act1.md) and
[Act 2](../architecture/validation/levels/s3k-fbz-act2.md) matrices track the
2026-09-14 remaining-items delivery: the native Sonic + Tails cold Act 1 route
now reaches the real six-impact miniboss, sign/results and Act 2 title teardown
with player control released at widths 320 and 400 (27,051 and 25,765 ordinary
frames; final pair at `c7bb1cd94`, two passes and no skips). Thirty
independent entry/reload/reset rows cover both acts × widths 320/352/400/528/800 ×
native/S1/S2 donors. The actual Sandopolis load resets the timeline and passes two
capture/restore/forward cycles. ROM-backed spike tile banks, retained-title
initialization, scarce-slot workers and queued/presented animation-art rewind
also have bounded executed checks. The five animation channels have independently
reviewed opaque source-pixel evidence over six frames each. Full native checkpoint
geometry and strict replay parity stay open. All 13 ordinary Act2 completion rows and five independent plane-approach rows pass (`af0f9facc`); eleven bounded native world afterstates are accepted, with B2/B4 SAT presentation gaps recorded separately;
these bounded results do not certify either act. See each matrix and the dated
completion record for commands, commit limits and unexecuted obligations.

## Work packages

| ID | Work | Status | Completion evidence |
| --- | --- | --- | --- |
| LTS-01 | Publish standard, matrix template and implementation entrypoint links | Documented | Standard and mirrored guidance; [documentation validation](../architecture/validation/2026-09-13-level-test-standard.md) |
| LTS-02 | Resolve registry slots, aliases, routes and non-registry gameplay paths; map existing assertions | In progress | [Initial 26-zone source inventory and estimates](../architecture/audits/2026-09-13-level-test-coverage-inventory.md); per-act matrices and remaining dispositions pending |
| LTS-03 | FBZ/AIZ/HCZ reference matrices, plus S1 GHZ3 and S2 CPZ2 pilots | In progress | [Partial AIZ1 matrix](../architecture/validation/levels/s3k-aiz1-sonic.md), [HCZ1 partial matrix](../architecture/validation/levels/s3k-hcz1-sonic.md); Breadth, rewind boundaries, defect sensitivity and measured cost |
| LTS-04 | Minimal shared case/rewind helpers and coverage report | In progress | Bounded AIZ1/HCZ1 explicit identity pilot passed; general joins and shared helper/report adoption remain pending. Route steering/diagnostic primitives landed separately in `com.openggf.tests.route` (commit 610464952) and cover only the failure-diagnostics part |
| LTS-05 | Enforce explicit-lane prerequisites and missing/skipped case inventory | In progress | AIZ1/HCZ1 standalone pilot verified prerequisites, exact executed identities and negative tooling cases; other lanes and CI wiring remain pending |
| LTS-06 | Remaining implemented S3K acts/routes | Pending | Conformant matrices; known gaps stay open |
| LTS-07 | Remaining implemented S1/S2 acts/routes | Pending | Conformant matrices; all supported width/donor axes executed |
| LTS-08 | Auxiliary arenas, scenes, competition/bonus/special-stage dispositions | Pending | Applicable contracts and timeline policies, including paths outside registries |
| LTS-09 | Backlog closure and new-act/dimension drift detection | Pending | No unmapped implemented act or missing required evidence |

The S2-family Chemical Plant 2 and Aquatic Ruin water-surface obligation
covers the two reserved Obj04 slots, their order before the layout objects,
rewind recreation, and a single staged surface draw. The Chemical Plant
title-start witness uses the real prepared object pass. Complete act and
team coverage, including native pause presentation, remains open.

## Initial registry inventory

The [real configured frontend inlet control](../architecture/validation/levels/s3k-aiz1-sonic.md#configured-frontend-backend-retention--2026-10-21)
now passes with its supplied backend retained through real-ROM title, DataSelect,
fresh AIZ and the first ordinary input/object passes. The unchanged control covers
one NTSC/native320/donor-off/Sonic+CPU Tails/intros-on configuration. All 138 affected
cases pass without errors/skips; historical red evidence remains in the AIZ1
matrix. Native reset/clocks, eleven-job continuity, whole-route/configuration
breadth and rewind obligations remain open.

Seeded by source inspection at `5a3cb848a8d45b7bf236fc5ee8ca30cc8af1a33e`.
The [initial source inventory](../architecture/audits/2026-09-13-level-test-coverage-inventory.md)
now covers 26 zones / 55 gameplay acts for estimation, with explicit delivered versus
conditional S3K scope. Their rows link to that zone-level inventory; **conformance assessments remain pending**; the
[AIZ1 Sonic matrix](../architecture/validation/levels/s3k-aiz1-sonic.md) now records
the route-controller continuation, the level-entry camera correction and the
trace-campaign object regressions, with their inherited gaps; the
[HCZ1 partial matrix](../architecture/validation/levels/s3k-hcz1-sonic.md) records water-route
and miniboss composition, ten independent restore/replay spots, the production
reload boundary, 30 viewport/donor entry/reset cases, all 15 full width/donor
routes, and five rewind checks crossing horizontal arena admission. Other characters/teams,
checkpoint/death-restart and presentation obligations remain open. The other 34 slots
still need scope/disposition audit. No new execution result or pass is awarded.

Sources: [S1 registry](../../src/main/java/com/openggf/game/sonic1/Sonic1ZoneRegistry.java),
[S2 registry](../../src/main/java/com/openggf/game/sonic2/Sonic2ZoneRegistry.java),
[S3K registry](../../src/main/java/com/openggf/game/sonic3k/Sonic3kZoneRegistry.java).
The keys are game + registry descriptor, not a claim that a descriptor is a distinct
playable act. S3K exposes all 24 × 2 ROM slots, including aliases and non-act scenes.
Resolve canonical route and raw slot identity in LTS-02. Special stages and alternate
mode entrypoints outside these registries must be added rather than silently omitted.

Replace each pending disposition with a linked per-act matrix or a source-backed
alias/nonimplemented/non-gameplay disposition. Keep the registry key so future audits
can find missing/new slots. Track separate obligation and execution status inside
matrices; never collapse skipped or unrun into pass.

| Game | Registry descriptor | Disposition / matrix |
| --- | --- | --- |
| S1 | `S1_GREEN_HILL_1` | [Source inventory](../architecture/audits/2026-09-13-level-test-coverage-inventory.md#sonic-1--deliveredplayable-cohort); matrix pending |
| S1 | `S1_GREEN_HILL_2` | [Source inventory](../architecture/audits/2026-09-13-level-test-coverage-inventory.md#sonic-1--deliveredplayable-cohort); matrix pending |
| S1 | `S1_GREEN_HILL_3` | [Source inventory](../architecture/audits/2026-09-13-level-test-coverage-inventory.md#sonic-1--deliveredplayable-cohort) and [native boss-to-capsule sprite audit](../architecture/audits/2026-12-03-s1-ghz3-boss-visual-parity.md) for 540 matched 320×224 rows. The full act matrix remains pending. |
| S1 | `S1_MARBLE_1` | [Source inventory](../architecture/audits/2026-09-13-level-test-coverage-inventory.md#sonic-1--deliveredplayable-cohort); matrix pending. Burning-platform flame retirement has bounded registered graph restore and immediate slot-release coverage; standalone MZ1 trace covers native-width Sonic. Viewport, donor, team, load/respawn and full act rewind breadth remain open. |
| S1 | `S1_MARBLE_2` | [Source inventory](../architecture/audits/2026-09-13-level-test-coverage-inventory.md#sonic-1--deliveredplayable-cohort); matrix pending |
| S1 | `S1_MARBLE_3` | [Source inventory](../architecture/audits/2026-09-13-level-test-coverage-inventory.md#sonic-1--deliveredplayable-cohort); matrix pending |
| S1 | `S1_SPRING_YARD_1` | [Source inventory](../architecture/audits/2026-09-13-level-test-coverage-inventory.md#sonic-1--deliveredplayable-cohort); matrix pending |
| S1 | `S1_SPRING_YARD_2` | [Source inventory](../architecture/audits/2026-09-13-level-test-coverage-inventory.md#sonic-1--deliveredplayable-cohort); matrix pending |
| S1 | `S1_SPRING_YARD_3` | [Source inventory](../architecture/audits/2026-09-13-level-test-coverage-inventory.md#sonic-1--deliveredplayable-cohort); matrix pending |
| S1 | `S1_LABYRINTH_1` | [Source inventory](../architecture/audits/2026-09-13-level-test-coverage-inventory.md#sonic-1--deliveredplayable-cohort); matrix pending |
| S1 | `S1_LABYRINTH_2` | [Source inventory](../architecture/audits/2026-09-13-level-test-coverage-inventory.md#sonic-1--deliveredplayable-cohort); matrix pending |
| S1 | `S1_LABYRINTH_3` | [Source inventory](../architecture/audits/2026-09-13-level-test-coverage-inventory.md#sonic-1--deliveredplayable-cohort); matrix pending |
| S1 | `S1_STAR_LIGHT_1` | [Source inventory](../architecture/audits/2026-09-13-level-test-coverage-inventory.md#sonic-1--deliveredplayable-cohort); matrix pending |
| S1 | `S1_STAR_LIGHT_2` | [Source inventory](../architecture/audits/2026-09-13-level-test-coverage-inventory.md#sonic-1--deliveredplayable-cohort); matrix pending |
| S1 | `S1_STAR_LIGHT_3` | [Source inventory](../architecture/audits/2026-09-13-level-test-coverage-inventory.md#sonic-1--deliveredplayable-cohort); matrix pending |
| S1 | `S1_SCRAP_BRAIN_1` | [Source inventory](../architecture/audits/2026-09-13-level-test-coverage-inventory.md#sonic-1--deliveredplayable-cohort); [local scroll evidence](../architecture/audits/2026-10-07-stock-parity-gap-verification.md#sbz-act-1-owning-routines); matrix/checkpoint/renderer qualification pending |
| S1 | `S1_SCRAP_BRAIN_2` | [Source inventory](../architecture/audits/2026-09-13-level-test-coverage-inventory.md#sonic-1--deliveredplayable-cohort); [local scroll evidence](../architecture/audits/2026-10-07-stock-parity-gap-verification.md#sbz-act-1-owning-routines); matrix/checkpoint/renderer qualification pending |
| S1 | `S1_SCRAP_BRAIN_3` | [Source inventory](../architecture/audits/2026-09-13-level-test-coverage-inventory.md#sonic-1--deliveredplayable-cohort); matrix pending |
| S1 | `S1_FINAL_ZONE` | [Source inventory](../architecture/audits/2026-09-13-level-test-coverage-inventory.md#sonic-1--deliveredplayable-cohort); [local scroll evidence](../architecture/audits/2026-10-07-stock-parity-gap-verification.md#sbz-act-1-owning-routines); matrix/checkpoint/renderer qualification pending |
| S1 | `S1_ENDING_FLOWERS` | Audit pending |
| S1 | `S1_ENDING_NO_EMERALDS` | Audit pending |
| S2 | `EMERALD_HILL_1` | [Source inventory](../architecture/audits/2026-09-13-level-test-coverage-inventory.md#sonic-2--deliveredplayable-cohort); matrix pending |
| S2 | `EMERALD_HILL_2` | [Source inventory](../architecture/audits/2026-09-13-level-test-coverage-inventory.md#sonic-2--deliveredplayable-cohort); matrix pending |
| S2 | `CHEMICAL_PLANT_1` | [Source inventory](../architecture/audits/2026-09-13-level-test-coverage-inventory.md#sonic-2--deliveredplayable-cohort); matrix pending |
| S2 | `CHEMICAL_PLANT_2` | Independent team crossing latches for the shared path-switch controller are covered by `TestTasS2PathSwitch`; [Source inventory](../architecture/audits/2026-09-13-level-test-coverage-inventory.md#sonic-2--deliveredplayable-cohort); matrix pending |
| S2 | `AQUATIC_RUIN_1` | Grounder detection and facing against a three-player team are covered by `TestSonic2TriggerParticipation`; [Source inventory](../architecture/audits/2026-09-13-level-test-coverage-inventory.md#sonic-2--deliveredplayable-cohort); matrix pending |
| S2 | `AQUATIC_RUIN_2` | [Source inventory](../architecture/audits/2026-09-13-level-test-coverage-inventory.md#sonic-2--deliveredplayable-cohort); matrix pending |
| S2 | `CASINO_NIGHT_1` | Obj72 conveyor transport for a three-player team is covered by `TestS2ConveyorNativePlayers`; [Source inventory](../architecture/audits/2026-09-13-level-test-coverage-inventory.md#sonic-2--deliveredplayable-cohort); [partial Sonic matrix](../architecture/validation/levels/s2-cnz1-sonic.md); [object roll ownership](../architecture/research/2026-10-16-s2-object-roll-ownership.md) adds bounded launcher/flipper/cage release and graph-rewind checks; whole-act breadth remains inherited |
| S2 | `CASINO_NIGHT_2` | [Partial Sonic+Tails matrix](../architecture/validation/levels/s2-cnz2-sonic-tails.md): native off-screen Crawl touch, pause/attack handoff and diagonal launcher capture ordering; recorded-chain CNZ2 is green on13,045 compared rows. Later campaign physics/art gaps and independent exit/width/donor/team/lifecycle breadth remain open |
| S2 | `CASINO_NIGHT_2` | [Source inventory](../architecture/audits/2026-09-13-level-test-coverage-inventory.md#sonic-2--deliveredplayable-cohort); matrix pending. Shared [object roll ownership](../architecture/research/2026-10-16-s2-object-roll-ownership.md) checks cover local launcher/flipper/cage contracts; complete Act 2 route breadth remains inherited |
| S2 | `HILL_TOP_1` | [Partial Sonic matrix](../architecture/validation/levels/s2-htz1-sonic.md): positioned natural-earthquake crossing; cold traversal and configuration/rewind breadth remain open |
| S2 | `HILL_TOP_2` | [Source inventory](../architecture/audits/2026-09-13-level-test-coverage-inventory.md#sonic-2--deliveredplayable-cohort); matrix pending |
| S2 | `MYSTIC_CAVE_1` | [Source inventory](../architecture/audits/2026-09-13-level-test-coverage-inventory.md#sonic-2--deliveredplayable-cohort); matrix pending |
| S2 | `MYSTIC_CAVE_2` | [Source inventory](../architecture/audits/2026-09-13-level-test-coverage-inventory.md#sonic-2--deliveredplayable-cohort); matrix pending |
| S2 | `OIL_OCEAN_1` | [Aquis allocation and rewind](trace-frontier-log.md#s2-oil-ocean-aquis-allocation-and-launcher-order) covers the unsigned shot check and an occupied wing slot across rewind. [Source inventory](../architecture/audits/2026-09-13-level-test-coverage-inventory.md#sonic-2--deliveredplayable-cohort); matrix pending |
| S2 | `OIL_OCEAN_2` | [Aquis allocation and rewind](trace-frontier-log.md#s2-oil-ocean-aquis-allocation-and-launcher-order) covers the unsigned shot check and an occupied wing slot across rewind. [Source inventory](../architecture/audits/2026-09-13-level-test-coverage-inventory.md#sonic-2--deliveredplayable-cohort); matrix pending |
| S2 | `METROPOLIS_1` | [Source inventory](../architecture/audits/2026-09-13-level-test-coverage-inventory.md#sonic-2--deliveredplayable-cohort); matrix pending |
| S2 | `METROPOLIS_2` | [Source inventory](../architecture/audits/2026-09-13-level-test-coverage-inventory.md#sonic-2--deliveredplayable-cohort); matrix pending |
| S2 | `METROPOLIS_3` | [Source inventory](../architecture/audits/2026-09-13-level-test-coverage-inventory.md#sonic-2--deliveredplayable-cohort); matrix pending |
| S2 | `SKY_CHASE` | [Source inventory](../architecture/audits/2026-09-13-level-test-coverage-inventory.md#sonic-2--deliveredplayable-cohort); matrix pending |
| S2 | `WING_FORTRESS` | [Source inventory](../architecture/audits/2026-09-13-level-test-coverage-inventory.md#sonic-2--deliveredplayable-cohort); matrix pending |
| S2 | `DEATH_EGG` | [Source inventory](../architecture/audits/2026-09-13-level-test-coverage-inventory.md#sonic-2--deliveredplayable-cohort); matrix pending |
| S3K | `S3K_ANGEL_ISLAND_1` | [Second Strike hard-mode prototype matrix (incomplete)](../architecture/validation/levels/s3k-second-strike-aiz.md), including bounded lookout slot-retirement/recreation checks; [Partial Sonic-route matrix](../architecture/validation/levels/s3k-aiz1-sonic.md); [bounded Knuckles first-return pose/rewind evidence](../architecture/audits/trace/2026-10-29-knuckles-return-animation.md); other main routes and full conformance pending |
| S3K | `S3K_ANGEL_ISLAND_2` | [Second Strike hard-mode obligations (incomplete)](../architecture/validation/levels/s3k-second-strike-aiz.md); [Act 2 matrix](../architecture/validation/levels/s3k-aiz2.md) — bounded normal-entry/restart and object-graph floor qualified (1120 finite restart products across eight acts, `d13585237`; its normal-entry replay held Down, not Right, until the 2026-10-17 input correction); the act is not certified. [R11 synchronous retained16](../architecture/validation/levels/s3k-icz-act1.md#r11-synchronous-known16-handoff-repair--2026-10-17) qualifies the known559/unknown30 handoff and queued589 publication with twice-restored world replay (77 construction epoch +4 opaque-restore repair cases, no skips). Route, interaction, lifecycle and native presentation breadth remain open |
| S3K | `S3K_HYDROCITY_1` | [Sonic-route matrix](../architecture/validation/levels/s3k-hcz1-sonic.md); [local boss obligations and inherited gaps](../architecture/audits/2026-09-13-hcz1-miniboss-parity.md#hcz1-affected-route-matrix). Other main routes and full conformance remain open |
| S3K | `S3K_HYDROCITY_2` | [Act 2 matrix](../architecture/validation/levels/s3k-hcz2.md), including the [water-column throw and landing pose](../architecture/validation/levels/s3k-hcz2.md#water-column-throw-and-landing-pose-2026-12-02) and [snake coarse-cull/re-entry component coverage](../architecture/validation/levels/s3k-hcz2.md#snake-block-respawn-lifecycle--2026-10-22) — bounded normal-entry/restart and object-graph floor qualified (1120 finite restart products across eight acts, `d13585237`; its normal-entry replay held Down, not Right, until the 2026-10-17 input correction); the act is not certified. Route, interaction, lifecycle and native presentation breadth remain open |
| S3K | `S3K_MARBLE_GARDEN_1` | [Act 1 matrix](../architecture/validation/levels/s3k-mgz-act1.md) — bounded normal-entry/restart and object-graph floor qualified (1120 finite restart products across eight acts, `d13585237`; its normal-entry replay held Down, not Right, until the 2026-10-17 input correction); physical post 1 activation → hazard death → real post respawn with two-cycle world replay qualified for native320 Sonic, the native pair and the 30 supported solo preset/main/donor rows (2026-10-17; multi-participant rows open); two native320 Sonic+CPU Tails lightning-ring movie intervals with SST admission and registered restore/forward are bounded in the [ring qualification](../architecture/validation/levels/s3k-mgz-act1.md#native-attracted-ring-intervals-2026-10-22); [collected-shield rewind ownership](../architecture/validation/levels/s3k-mgz-act1.md#collected-shield-rewind-ownership--2026-11-03) adds exact dormant/elemental identity and dispatch checks; the act is not certified. Route, interaction, lifecycle and native presentation breadth remain open |
| S3K | `S3K_MARBLE_GARDEN_2` | [Act 2 matrix](../architecture/validation/levels/s3k-mgz-act2.md), including [both trigger-platform contact orders](../architecture/validation/levels/s3k-mgz-act2.md#adjacent-trigger-platform-contact-order-2026-12-02) — bounded normal-entry/restart and object-graph floor qualified (1120 finite restart products across eight acts, `d13585237`; its normal-entry replay held Down, not Right, until the 2026-10-17 input correction). The [packed warning-art correction](../architecture/validation/levels/s3k-mgz-act2.md#packed-byte-warning-art-correction--2026-10-20) adds literal native byte/tail/layout controls and states its scene/timing limits; the [update-owned blink candidate](../architecture/validation/levels/s3k-mgz-act2.md#update-owned-blink-candidate--2026-10-30) adds repeated/omitted-picture and object restore controls for both the base and Knuckles boss variants; the act is not certified. Route, interaction, lifecycle and native presentation breadth remain open |
| S3K | `S3K_CARNIVAL_NIGHT_1` | [Act 1 matrix](../architecture/validation/levels/s3k-cnz-act1.md) and [spiral tube pad-lock ownership](../architecture/validation/levels/s3k-cnz-act1.md#spiral-tube-pad-lock-ownership-2026-12-02) — bounded normal-entry/restart and object-graph floor qualified (1120 finite restart products across eight acts, `d13585237`; its normal-entry replay held Down, not Right, until the 2026-10-17 input correction); five native/off positioned-inlet miniboss→released-CNZ2 products (Sonic solo/pair at320/800, Knuckles solo at800) now qualify nine complete-world spots with two forward replays each (2026-10-17); [Act 2 reload camera bounds](../architecture/validation/levels/s3k-cnz-act1.md#act-2-reload-camera-bounds--2026-12-01) have a focused ROM regression and two improved trace frontiers; cold/physical-post/native320-Knuckles and remaining axes stay open. The act is not certified. Route, interaction, lifecycle and native presentation breadth remain open |
| S3K | `S3K_CARNIVAL_NIGHT_2` | [Act 2 matrix](../architecture/validation/levels/s3k-cnz-act2.md), including the [first Knuckles cutscene release and rewind](../architecture/validation/levels/s3k-cnz-act2.md#first-knuckles-cutscene-camera-release-2026-12-01) and [cutscene button range and slot lifetime](../architecture/validation/levels/s3k-cnz-act2.md#cutscene-button-range-and-slot-lifetime-2026-12-01) and [cylinder retirement](../architecture/validation/levels/s3k-cnz-act2.md#cylinder-retirement-with-a-captured-rider-2026-12-02), [post-title camera minimum](../architecture/validation/levels/s3k-cnz-act2.md#post-title-camera-minimum--2026-12-02), [cylinder rider contact](../architecture/validation/levels/s3k-cnz-act2.md#cylinder-rider-contact-with-the-invisible-block--2026-12-02) and [end-boss magnetic fields](../architecture/validation/levels/s3k-cnz-act2.md#end-boss-magnetic-fields--2026-12-02) and [end-boss timer stop](../architecture/validation/levels/s3k-cnz-act2.md#end-boss-timer-stop--2026-12-02) — bounded normal-entry/restart and object-graph floor qualified (1120 finite restart products across eight acts, `d13585237`; its normal-entry replay held Down, not Right, until the 2026-10-17 input correction); the [native320 Knuckles capsule handoff](../architecture/validation/levels/s3k-cnz-act2.md#knuckles-capsule-results-and-camera-opening--2026-10-20) locally qualifies real results, allocation retry, P1 control and gradual camera opening with two complete-world replay cycles. The [native beam and actual ICZ handoff](../architecture/validation/levels/s3k-cnz-act2.md#knuckles-hide-camera-rise-and-icz-handoff--2026-10-20) now qualify charge/lift, hide `$18`, camera rise, real fade/load and released ICZ with two full-world replay cycles from the positioned pre-results button inlet (affected 250/0F/0E/0S composition). The [native P1 vertical-bound operand](../architecture/validation/levels/s3k-cnz-act2.md#native-p1-vertical-bound-operand--2026-10-21) has separate declared registered-P2-focus component controls; stock cold-route impact is unproven. Cold traversal, broader products and native physical presentation remain open; the act is not certified. Route, interaction, lifecycle and native presentation breadth remain open |
| S3K | `S3K_CARNIVAL_NIGHT_1` | [Act 1 matrix](../architecture/validation/levels/s3k-cnz-act1.md) and [spiral tube pad-lock ownership](../architecture/validation/levels/s3k-cnz-act1.md#spiral-tube-pad-lock-ownership-2026-12-02) — bounded normal-entry/restart and object-graph floor qualified (1120 finite restart products across eight acts, `d13585237`; its normal-entry replay held Down, not Right, until the 2026-10-17 input correction); five native/off positioned-inlet miniboss→released-CNZ2 products (Sonic solo/pair at320/800, Knuckles solo at800) now qualify nine complete-world spots with two forward replays each (2026-10-17); [Act 2 reload camera bounds](../architecture/validation/levels/s3k-cnz-act1.md#act-2-reload-camera-bounds--2026-12-01) have a focused ROM regression and two improved trace frontiers; cold/physical-post/native320-Knuckles and remaining axes stay open. [Fan-to-balloon ordering](../architecture/validation/levels/s3k-cnz-act1.md#balloon-contact-after-the-hover-fan) has a green strict Knuckles replay and a pending-contact rewind witness. The act is not certified. Route, interaction, lifecycle and native presentation breadth remain open |
| S3K | `S3K_CARNIVAL_NIGHT_2` | [Act 2 matrix](../architecture/validation/levels/s3k-cnz-act2.md), including the [first Knuckles cutscene release and rewind](../architecture/validation/levels/s3k-cnz-act2.md#first-knuckles-cutscene-camera-release-2026-12-01) and [cutscene button range and slot lifetime](../architecture/validation/levels/s3k-cnz-act2.md#cutscene-button-range-and-slot-lifetime-2026-12-01) and [cylinder retirement](../architecture/validation/levels/s3k-cnz-act2.md#cylinder-retirement-with-a-captured-rider-2026-12-02), [post-title camera minimum](../architecture/validation/levels/s3k-cnz-act2.md#post-title-camera-minimum--2026-12-02), [cylinder rider contact](../architecture/validation/levels/s3k-cnz-act2.md#cylinder-rider-contact-with-the-invisible-block--2026-12-02) and [end-boss magnetic fields](../architecture/validation/levels/s3k-cnz-act2.md#end-boss-magnetic-fields--2026-12-02) — bounded normal-entry/restart and object-graph floor qualified (1120 finite restart products across eight acts, `d13585237`; its normal-entry replay held Down, not Right, until the 2026-10-17 input correction); the [native320 Knuckles capsule handoff](../architecture/validation/levels/s3k-cnz-act2.md#knuckles-capsule-results-and-camera-opening--2026-10-20) locally qualifies real results, allocation retry, P1 control and gradual camera opening with two complete-world replay cycles. The [native beam and actual ICZ handoff](../architecture/validation/levels/s3k-cnz-act2.md#knuckles-hide-camera-rise-and-icz-handoff--2026-10-20) now qualify charge/lift, hide `$18`, camera rise, real fade/load and released ICZ with two full-world replay cycles from the positioned pre-results button inlet (affected 250/0F/0E/0S composition). The [native P1 vertical-bound operand](../architecture/validation/levels/s3k-cnz-act2.md#native-p1-vertical-bound-operand--2026-10-21) has separate declared registered-P2-focus component controls; stock cold-route impact is unproven. Cold traversal, broader products and native physical presentation remain open; the act is not certified. Route, interaction, lifecycle and native presentation breadth remain open |
| S3K | `S3K_FLYING_BATTERY_1` | [Act 1 coverage matrix](../architecture/validation/levels/s3k-fbz-act1.md) — partial; execution/route/visual gaps remain |
| S3K | `S3K_FLYING_BATTERY_2` | [Act 2 coverage matrix](../architecture/validation/levels/s3k-fbz-act2.md) — native Sonic/Tails/Knuckles and donor completion routes pass; broader rewind/visual certification remains partial |
| S3K | `S3K_ICECAP_1` | [Act 1 matrix](../architecture/validation/levels/s3k-icz-act1.md) — bounded normal-entry/restart and object-graph floor qualified (1120 finite restart products across eight acts, `d13585237`; its normal-entry replay held Down, not Right, until the 2026-10-17 input correction); three historical native320 solo Sonic physical-post1 authoring candidates reached post contact/ring-loss hits but ended alive at the final 4594-input zero-ring endpoint; [R8 ground-aware continuation](../architecture/validation/levels/s3k-icz-act1.md#r8-ground-aware-post1-continuation--2026-10-17) (2026-10-17) reproduced that endpoint and regained platform support, then capped at 5794 after 1200 additional inputs/10 jump starts alive with zero rings, so natural death/respawn/rewind remains open; a [native Knuckles teleporter arrival candidate](../architecture/validation/levels/s3k-icz-act1.md#knuckles-native-teleporter-arrival-candidate--2026-10-20) locally qualifies the missing ScreenInit/swing/beam owner, real pool-refusal/retry and two-cycle world restoration, with ten Arrival cases and 140 entry products passing in the affected 250-case composition. The [snow-free camera-event component](../architecture/validation/levels/s3k-icz-act1.md#knuckles-snow-free-camera-event-progression--2026-10-21) also qualifies both native Knuckles camera thresholds and complete-world replay, using explicit camera words rather than ordinary traversal. Cold traversal, other route products and native physical presentation remain open. The act is not certified. Route, interaction, lifecycle and native presentation breadth remain open |
| S3K | `S3K_ICECAP_2` | [Act 2 matrix](../architecture/validation/levels/s3k-icz-act2.md) — bounded normal-entry/restart and object-graph floor qualified (1120 finite restart products across eight acts, `d13585237`; its normal-entry replay held Down, not Right, until the 2026-10-17 input correction). The initial [ordinary solo Sonic authoring frontier](../architecture/validation/levels/s3k-icz-act2.md#ordinary-solo-sonic-boss-admission-authoring-frontier--2026-10-21) reached the lower cave; the [R2 cube/button2/bridge crossing](../architecture/validation/levels/s3k-icz-act2.md#ordinary-cubebutton2bridge-cold-crossing--r2-2026-10-21) now reproduces that placed interaction and safe forward crossing in two fresh native 320 solo Sonic/off cold witnesses. The exact pair now has a [maintained partial-route consumer](../architecture/validation/levels/s3k-icz-act2.md#maintained-ordinary-partial-crossing--2026-10-21): input packaging and the corrected ordinary route pass, including all ten full-registry 45-input/two-cycle windows. The private column-decoration birth record now survives reconstruction; prior-proposal cork data are explicitly separated. This is a local partial native 320 solo Sonic/off qualification. The [capped R3/R4 platform continuation](../architecture/validation/levels/s3k-icz-act2.md#ordinary-platform-continuation-capped-before-boss-admission--r3r4-2026-10-21) preserves that input, reaches the later sinking-platform/giant-ring corridor and enters Special Stage; no placed boss, fresh qualifier or runtime fix is claimed. Placed boss admission remains open. The act is not certified. Route, interaction, lifecycle and native presentation breadth remain open |
| S3K | `S3K_LAUNCH_BASE_1` | [Act 1 matrix](../architecture/validation/levels/s3k-lbz-act1.md) — partial; cold traversal and viewport/donor/team, lifecycle and native presentation breadth remain open |
| S3K | `S3K_LAUNCH_BASE_2` | [Act 2 matrix](../architecture/validation/levels/s3k-lbz-act2.md) — actual placed Knuckles CD entry and positioned CA→CC→released MHZ are qualified; R13 native launch row-pointer/source-byte/mutation-alias and twice-world-replay controls pass; cold traversal and donor/team, lifecycle and native presentation breadth remain open |
| S3K | `S3K_MUSHROOM_HILL_1` | [Act 1 matrix](../architecture/validation/levels/s3k-mhz-act1.md) — native Sonic, Tails and Sonic+Tails routes, plus Sonic at 800px, complete the miniboss/results and released seamless Act 2 handoff. Cold native 320px Knuckles completes 30,000 ordinary inputs with 43 two-cycle whole-registry windows and actual history isolation. Other widths, supported donors/teams, lifecycle and native whole-scene conformance remain open |
| S3K | `S3K_MUSHROOM_HILL_2` | [Act 2 matrix](../architecture/validation/levels/s3k-mhz-act2.md) — native Sonic, Tails, Sonic+Tails and Sonic at 800px complete into released FBZ. Historical native320 Knuckles completion recorded66,271 inputs/22 windows and FBZ history isolation. Current372 unchanged66282-input consumer is RED at death26853 (1T/1F/0E/0S), earlier than prior c4 death37752; first differing owner/cause remain unattributed and delivery-blocking. Input-prefix preservation is not current Act1/Act2/FBZ runtime certification. Native terminal health 9..1/escape-at-one and wide Sonic 25 windows are qualified; other route products, lifecycle and whole-scene native conformance remain open |
| S3K | `S3K_SANDOPOLIS_1` | [Act 1 matrix](../architecture/validation/levels/s3k-soz-act1.md) — v2 bring-up; concrete objects, bosses, coupled events and recreation tracked; full-route/native and transient redraw gaps remain |
| S3K | `S3K_SANDOPOLIS_2` | [Act 2 matrix](../architecture/validation/levels/s3k-soz-act2.md) — v2 bring-up; concrete objects, bosses, coupled events and recreation tracked; full-route/native and transient redraw gaps remain |
| S3K | `S3K_LAVA_REEF_1` | [Act 1 matrix](../architecture/validation/levels/s3k-lrz-act1.md) — all 609 placements resolve and 331 live rings remain. Traversal, miniboss, results and seamless Act 2 handoff are implemented. Native Sonic+Tails cold completion and its interaction/fight/handoff windows are recorded; current solo Tails completes in 29,157 inputs with 58 full-registry 45-input replay windows. Knuckles at 320px and Sonic+Tails at 800px cold chains also pass with their recorded later-act windows; this does not requalify every Act 1 spot. Broader supported configuration/lifecycle and whole-scene native matching remain open; dated traversal and trace frontiers remain in the matrix |
| S3K | `S3K_LAVA_REEF_2` | [Act 2 matrix](../architecture/validation/levels/s3k-lrz-act2.md) - v2 bring-up: all 455 placements resolve to concrete implementations (281 placeholders at the slice 0 baseline), 281 live rings; scroll, animated tiles, rock sprites and the act 2 `$6E`/`$19`/`$1C`/`$16`/`$17`/`$20`/`$99`/`$9A`/`$9B` skins land, with the act 2 art keys now asserted ready at 320 and 400 by `TestS3kLrzCompatibilityMatrix`, with a positioned `$2D` moving-platform ride/recreation/replay at 320/800 after the oscillator-byte correction; the native320 Sonic+Tails cold Act1 chain now completes Act2 in43761 inputs with zero deaths, reaching the boss act with six rings. The boulder cutscene and both exits are implemented; the background Death Egg sprite now has its ROM art queue, native screen positioning, documented wide lead-in and five-width recreation/replay checks. The post-miniboss palette ramp is now implemented with native timing/color corroboration and320/800handoff replay; native comparison, other route products and remaining breadth/lifecycle obligations remain open |
| S3K | `S3K_SKY_SANCTUARY_1` | [Custom-team retracting spring](../architecture/validation/levels/s3k-ssz-act1.md#custom-team-retracting-spring) covers independent launch and pending-contact rewind; [Act 1 matrix](../architecture/validation/levels/s3k-ssz-act1.md) — v2 bring-up in progress; placement census, arrival, act-1 bounds, the opening cutscene, the background (both modes, clouds and solid cloud platforms), the animated tiles, every act-1 traversal family and the EggRobo, the death/checkpoint lifecycle and both act-1 boss recreations are covered: Green Hill (hit window, three-colour flash, ball hitbox and defeat scatter) and Metropolis (lock and spawn at both widths, the ship's two-level dispatch, the seven-orb ring and its front/back sort, the launch a hit triggers, the laser pass and the defeat that raises the `$79:$F6` pad), all driven through the real touch pass. Mecha Sonic is covered from the `$79` pad's allocation through the entry, the attack loop with
`byte_7D2FC`'s per-frame collision byte, the defeat and `loc_7D056`'s handover, by
`TestS3kSszMechaSpawnHeadless` and dated against the run's third SSZ segment `hpz_3`;
his palette rotation and spark child now pass source-row and launch-recreation checks.
The `loc_7C9BA` collision child now has ROM-table, real-hurt and rewind checks; native hit-window phase remains open. The bare allocation was verified to write no slot. The production results-to-DEZ1 launch now passes component handover/rewind checks at
320/400/800, native Sonic + Tails, Tails alone and S1 donor, with a controller Hyper
checkpoint recording through the destination load. Selected cold-route transition-history
isolation is qualified; the cold native320 Sonic+Tails and Tails-alone campaigns from LRZ1 now cross SSZ1 to the DEZ1 release in one replay each (2026-10-15, see the matrix); exhausted slots, other handover configurations and native parity remain open. Both recreations now emit defeat explosions and have defeat-graph recreation/forward-replay checks; a refreshed Metropolis checkpoint recording shows the bursts. Replacement-slot stop-byte fidelity remains open. Both recreations' entry and defeat intervals are compared against the `hpz` segment's aux rows; their orbits, flashes and laser cadence are not, and the Metropolis fight is now filmed end to end (clips 20-22) with `GameplayCaptureTool --rings` |
| S3K | `S3K_SKY_SANCTUARY_2` | [Act 2 matrix](../architecture/validation/levels/s3k-ssz-act2.md) — native/wide arrival/crane and encounter components are implemented and replay-qualified. The maintained actual two-fight input 0 fixture reaches final defeat and continues through flight, both credits and terminal/title at 320/800 for incomplete/Chaos/Super progress, with six full-registry lifecycle cases in the [ending matrix](../architecture/validation/levels/s3k-ending.md). Direct HPZ arrival/crane replay is separate. A complete cold native320 Knuckles campaign LRZ1→LRZ2→HPZ→SSZ2 fights→ending→title now replays uninterrupted from the declared LRZ1 boot (72384 inputs, 2026-10-15, see the matrix). Remaining supported lifecycle products, emerald/width breadth of the cold campaign and whole-scene native presentation remain open |
| S3K | `S3K_DEATH_EGG_1` | [Act 1 matrix](../architecture/validation/levels/s3k-dez-act1.md) — cold Sonic+Tails320 now clears all six turbine panels, both miniboss phases and the actual Act2 load in14,231frames, with40 shorter-route and22 late-route replay spots plus load-boundary isolation. v2 bring-up started. Level load, music, intro run, shared objects, the `$5A` gravity tube, the `$5F` turbine corridor, the `$61` gravity puzzle inside it, the `$A4` Spikebonkers, the `$55` energy bridges and the `$A5` Chainspikes and `$60` bumper walls and `$6D` shock blocks and `$52` lightning and `$50` conveyor belts and `$4D` torpedo launchers and `$4F` staircases and `$5E` hover machines and `$4C` hanging carriers and `$56` curved energy bridge and `$4B` tilting bridges and `$53` conveyor pads and `$4E` lift pads and `$57` light tunnels (365 of 365 objects concrete). Slice 3 is complete and slice 4 is in progress. The corridor now keeps its controller alive, bounces carried players on the puzzle/walls and passes a positioned six-panel-to-exit route at 320 px, including a contact rewind/forward check. Cold act traversal and native comparison remain open. The registered miniboss has two-phase, contact, allocation-prefix and recreated-graph checks, with connected results/reload/transport/control-release regressions from three finishing positions and solo Hyper recordings at 320/800. Cold route, native comparison and remaining roster/donor breadth remain open Spikebonker has focused native child-slot, range retirement and rewind checks. Conveyor pad underside escape has focused side-contact and push-release coverage. Chainspike child range and parent-retirement coverage is recorded in the Act 1 matrix. |
| S3K | `S3K_DEATH_EGG_2` | [Act 2 matrix](../architecture/validation/levels/s3k-dez-act2.md) — implemented main-act route with native 320px Sonic+Tails and solo 800px cold completion, gravity-boss/real final-stage handoff and recorded whole-world replay/history isolation. Current final/ending continuations are linked from the matrix; broader supported configuration/lifecycle and native conformance remain open. The following earlier bring-up milestones retain their historical scope. Reverse gravity is implemented for the player, shields, rings, solid objects, springs and the sidekick (112 of 116 ROM references covered, four not applicable; whole-route and presentation obligations remain in [s3k-known-bugs](s3k-known-bugs.md)), the five gravity families implemented so far are concrete (`$5B`, `$58`, `$59`, `$5A`, `$5C`), and slice 4 has added the `$A4` Spikebonkers, `$5D` retracting springs, `$55` energy bridges `$A5` Chainspikes and `$6D` shock blocks and `$52` lightning and `$50` conveyor belts and `$4D` torpedo launchers and `$4F` staircases and `$4C` hanging carriers and `$4A` floating platforms and `$4B` tilting bridges and `$53` conveyor pads and `$57` light tunnels — 494 of 494 objects, including the registered gravity boss. Act 2 had a **1256-frame historical strict replay frontier** from the first frame of free play, exact in player position, camera and rings and ratcheted in `TestS3kDezColdRoutes` (390 → 472 → 527 → 616 → 1256 as those four landed); the recorded first divergence was a one-pixel `x` lag on a shared `$08` platform ride, not a Death Egg object. That strict replay frontier predates the now-implemented Act2 entrance; this playable-route completion does not remeasure it. Both fixed backgrounds now have 320/352/400/528/800 composition checks and inspected captures; native centre pixels remain unchanged. The seamless act change and entrance transport now have connected regressions and 320/800 solo Hyper recordings; the cold trace has not been remeasured. The gravity boss now has connected entry/fight/defeat/exit checks, allocation-prefix and rewind coverage, plus 320/800 solo Hyper recordings. Ordinary cold DEZ1→DEZ2 Sonic+Tails now reaches the lower staircase and second gravity tube in17921frames, zero deaths, with17 Act2 full-registry rewind/replay spots; a second preserved18931-frame route adds the energy-bridge ascent, gravity switch and middle corridor, with14 additional spots. A third19810-frame cold route clears both transporters and the upper spring, with14 further replay spots; it exposed and repairs Chainspike parent identity/retirement on rewind. A fourth23190-frame route completes the upper gravity route, carrier and countdown launch, adding28 replay spots (73 across the four Act2 routes). A fifth23893-frame route clears the inverted spring shaft and corridor step, adding14 replay spots (87 total). A sixth25263-frame route crosses the lower gravity switch, staircase and tilting bridge without a shield, adding26 replay spots (113 total). A seventh28413-frame route covers the upper transport chains and east hub descent with32 further replay spots (145 total), exposing and repairing a completed trail reference retained by its controller. Knuckles inverted glide/slide ceiling contacts are implemented with a focused real-terrain replay check; reversed climbing branches and real-terrain probes are covered, while complete Knuckles traversal remains open. Cold native 320px Sonic+Tails now completes Act2 and loads final DEZ in40316frames from DEZ1, zero deaths or transformation, with59 further replay spots (204 across eight Act2 routes) and full-load history isolation. Width/roster/lifecycle breadth remains open. Native boss parity and remaining route breadth are open Spikebonker has focused native child-slot, range retirement and rewind checks. Conveyor pad underside escape has focused side-contact and push-release coverage. Gravity hub launch animation has focused and original-input replay coverage. |
| S3K | `S3K_DOOMSDAY` | [Zone matrix](../architecture/validation/levels/s3k-ddz.md) — Heroes checks flight admission, switching and shared drain at 320 and 352 pixels. Ordinary flight checks the ship’s hull at 352 pixels in Native mode. In progress; seeded Sonic route matches native; fresh Super routes complete320/800 with fight/wrap/exit replay; death/restart and live timeline reset covered at320/800; Hyper-star display-list/art-queue phase, retained HUD redraw and recording exit freeze corrected; R13 palette/stars component fixtures declare native fresh entry and preserve explicit unowned-terrain refusal; the cold native320 emerald-team movie has a59722-input prefix from DEZ1 through both acts, final fight and DDZ, with emeralds declared only at boot; positioned320/800 incoming movie prefixes have27122/27224 inputs. All three continue through actual native D01 rescue, credits, post-credits and controller Start/title, retaining fight/wrap replay and live load/history isolation. These prefix lengths are not terminal totals; remaining supported viewport/donor/team, lifecycle and native-pixel breadth stays open; [R9 flight-controller inlet](../architecture/validation/levels/s3k-ddz.md#r9-flight-controller-component-inlet--2026-10-17) repairs two synthetic component boots and retains the unknown-definition negative; no new campaign breadth |
| S3K | `S3K_DOOMSDAY_2` | Audit pending |
| S3K | `S3K_AIZ_INTRO` | Audit pending |
| S3K | `S3K_ENDING_SCENE` | [Native ending matrix](../architecture/validation/levels/s3k-ending.md) — Heroes cockpit pixels and approach rewind at 352 pixels, bounded native lifecycle, incoming composition and the three catalogued presentation owners qualified; remaining formal conformance/breadth assessment open |
| S3K | `S3K_AZURE_LAKE` | Audit pending |
| S3K | `S3K_AZURE_LAKE_2` | Audit pending |
| S3K | `S3K_BALLOON_PARK` | Audit pending |
| S3K | `S3K_BALLOON_PARK_2` | Audit pending |
| S3K | `S3K_DESERT_PALACE` | Audit pending |
| S3K | `S3K_DESERT_PALACE_2` | Audit pending |
| S3K | `S3K_CHROME_GADGET` | Audit pending |
| S3K | `S3K_CHROME_GADGET_2` | Audit pending |
| S3K | `S3K_ENDLESS_MINE` | Audit pending |
| S3K | `S3K_ENDLESS_MINE_2` | Audit pending |
| S3K | `S3K_GUMBALL` | Audit pending |
| S3K | `S3K_GUMBALL_2` | Audit pending |
| S3K | `S3K_GLOWING_SPHERE` | Audit pending |
| S3K | `S3K_GLOWING_SPHERE_2` | Audit pending |
| S3K | `S3K_SLOT_MACHINE` | [Bonus transition matrix](../architecture/validation/levels/s3k-bonus-stage-transitions.md#native-slot-sprite-banks-and-complete-rewind--2026-10-15) — complete within-stage rewind and the native host sprite/resident-bank owner pass140 finite mechanism/live-history products and three actual-portal bank pilots; bonus-loop player priority and glass overlap remain covered by `TestGameLoopBonusPlayerPriority` and `TestS3kSlotsGlassNative` ([scope and evidence](../architecture/validation/2026-09-14-slots-glass-layering.md)). [Layout submission/publication component controls](../architecture/validation/levels/s3k-bonus-stage-transitions.md#slot-layout-submission-order-and-exact-publication--2026-10-23) pass ROM cell order/capacity controls; the exact prior prepared-frame check has an explicit initial priming iteration and awaits class-only qualification; bootstrap latency remains unqualified. Cold traversal and native pictures/audio remain open. |
| S3K | `S3K_SLOT_MACHINE_2` | Audit pending |
| S3K | `S3K_LRZ_BOSS` | [Boss-act matrix](../architecture/validation/levels/s3k-lrz-boss.md) —35 placements resolve,52 live rings; carry, checkpoint, flash, autoscroll, platforms/lava, boss, capsule/results and HPZ exit implemented. Ordinary native320 Sonic+Tails now completes the entire cold LRZ chain in53047 inputs, zero deaths, with a real fire-shield pickup and no encounter hurt. The earlier declared-shield standalone completion retains separate bonus-return evidence. Widescreen generator activation now preserves the native timing window; matched320/800 checkpoint movement agrees through2634 inputs. See the matrix for the separate centered-presentation checks. Native capsule pose/slots, timing/pixels and remaining route-product/lifecycle obligations remain open; [R9 short terrain-owner check](../architecture/validation/levels/s3k-lrz-boss.md#r9-current-terrain-owner-after-restoration--2026-10-17) rebinds the current encoded/decoded map after two forced world replays; no runtime or new route-product qualification |
| S3K | `S3K_HIDDEN_PALACE` | [Act matrix](../architecture/validation/levels/s3k-hpz-act.md) and [saved-entry rewind through both Sky Sanctuary exits](../architecture/validation/levels/s3k-hpz-act.md#rewind-from-a-hidden-palace-save) — entry/events, Knuckles fight/theft/collapse and both SSZ exits are implemented with positioned and fresh direct-HPZ route evidence. Cold LRZ chains reach released HPZ for Sonic+Tails at 320px, Sonic+Tails at 800px, Tails at 320px and Knuckles at 320px with their recorded replay windows. Joined cold chains continue through HPZ to SSZ arrival for native320 Sonic+Tails (LRZ1→LRZ3→HPZ→SSZ1 control release) and Knuckles (LRZ1→LRZ2→HPZ→SSZ2 crane release), qualified at `e49ee9126` and requalified on `ef61a560f` after the native single-fade retiming (2/0/0/0, 2026-10-15); the Knuckles chain now continues through both SSZ2 fights, the ending and the title (2026-10-15, SSZ2 matrix); the ordinary title→data select→LOAD_SLOT entry into LRZ1 and the native SaveGame next-level resume at the LRZ/HPZ save sites are covered by `TestS3kLrzHpzSszColdCampaign`. The LRZ2 giant ring s9 gateway (no emeralds: Blue Sphere fail and the Saved2 LRZ2 return) is covered (LRZ2 matrix). The pair campaign continues through SSZ1's replicas, Mecha Sonic, the results SaveGame and the DEZ1 load to its intro release (85544 inputs, 2026-10-15, SSZ1 matrix). Tails alone now crosses the same chain: HPZ's Knuckles fight and altar, SSZ1 and DEZ1's release in one replay (86090 inputs, 2026-10-15, SSZ1 matrix). Sonic alone now crosses the same chain from the declared LRZ1 boot, taking LRZ3's placed fire shield before the end boss (52271 inputs, 2026-10-16, SSZ1 matrix). The separate seven-Chaos `$1701` gateway route and its declared native twin are implemented (LRZ2 matrix); authentic native cold ingress and broader products remain open. Legacy-width, configured roster/lifecycle and native whole-scene breadth remain separate |
| S3K | `S3K_DEZ_BOSS` | [Final boss matrix](../architecture/validation/levels/s3k-dez-final-boss.md) and [the core's last hit](../architecture/validation/levels/s3k-dez-final-boss.md#the-cores-final-hit) — final-floor contact corrected against native support:164 focused checks plus five repaired full-route cases pass; current solo/team endings60920/49448 inputs, cold emerald team through DDZ59722, positioned320/800 through DDZ27122/27224; prior lengths below are historical; v2 bring-up started; `$1700` reads the cartridge start table and dispatches its floor supports and final boss during [fresh assembly](../architecture/validation/levels/s3k-dez-final-boss.md#fresh-final-arena-assembly-2026-12-01); positioned fresh entry and replay after rewind have focused coverage. The Sonic+Tails standalone segment reaches its comparison gate with one remaining animation span. Floor/collapse, scroll, laser-upload, retained-plane, hand/finger, vulnerable-core, mouth/beam, fireball, emerald, escape-scenery and ship-decoration and escape-ship and main-controller components now have focused checks and a distinct rewind runtime owner; production input destroys the fingers, defeats the core and reaches the escape-ship chase; retained-plane rendering and floor redraws are connected, with five-width entry/replay checks. Positioned incoming DEZ2→final→DDZ routes pass320/800; selected cold ordinary native320 Sonic+Tails, solo Sonic and solo Tails, plus800 solo Sonic, continue from their actual final fights through native D01 rescue, both credit parts, post-credits and controller Start/title. The ordinary team/native320 Sonic/800 Sonic movie prefixes contain49448/60920/60298 inputs respectively; these are not terminal totals. The team retains31 final-phase full-registry replay spots, and actual outgoing load/history retirement is preserved. Remaining supported viewport/donor/team, lifecycle and native-pixel breadth stays open |
| S3K | `S3K_SPECIAL_STAGE_ARENA` | [Sanctuary matrix](../architecture/validation/levels/s3k-hpz-sanctuary.md) — partial; results-return reveal missing |

Initial inventory: S1: 21 slots, S2: 20 slots, S3K: 48 slots; 89 total. These are inventory counts, not coverage percentages.

## KiS2 auxiliary-route continuation

[Presentation and Super Knuckles matrix](../architecture/plans/2026-09-14-kis2-presentation-super.md#coverage-matrix)
records the seven special-stage entry/rewind windows, title, ending/continue,
results and powered-form checks. It does not certify stock S2 act routes or
all supported viewport/donor/team combinations; those inherited obligations
remain in LTS-07/LTS-08.

[KiS2 trace-readiness follow-up](../architecture/plans/2026-09-14-kis2-trace-readiness.md)
adds targeted movement/input, checkpoint/reload and results lifecycle obligations.
It does not replace full special-stage routes or powered-form gameplay rewind
coverage; those still require independent route checks. The full chain recording
is now published. The [first frontier round](../architecture/research/trace/2026-09-14-kis2-chain-frontier.md)
exercises the initial EHZ1 route and first special-stage return, plus independent
chip PLC capture/restore/forward replay. It does not certify full-act gameplay
rewind or viewport/donor/team breadth. The wall-contact continuation now exercises
signed-width wall retention and glide grabs on both sides and both solidity paths,
KiS2/S3K wall-jump position preservation, and Coconuts init/idle capture, restore
and forward replay. The chain has crossed the sixth special-stage entry and return;
the touch continuation covers both attack directions, glide/slide admission,
non-attacking ability states, the active boss-hit glide exit, and its multi-sprite
and S3K exceptions. The chain now compares all EHZ2 and CPZ1 rows, with remaining
art/queue and CPZ1 movement differences recorded in that investigation.
These checks do not certify full-act or special-stage gameplay rewind.

Standalone CNZ2 now covers Crawl's initialization-to-walk boundary before
hurt contact. The electrical overlap regression exercises the ordinary boss
body scan in the same pass. Stock CNZ2 and MCZ2 level-select replays also
cover the shared scanner. See the
[Casino Night boss verification](trace-frontier-log.md#2026-12-02--casino-night-boss-electrical-and-body-contacts).
The first-hit witness also covers the retained timer, silent first hit,
collision reactivation and ordinary later-hit feedback. See the
[timer comparison](trace-frontier-log.md#2026-12-02--casino-night-boss-first-hit-timer).
The KiS2 CNZ2 capsule now matches the results-art window. The
allocation witness covers animals on both sides of the capsule slot.
See the [capsule animal verification](trace-frontier-log.md#2026-12-02--casino-night-capsule-animal-dispatch).

OOZ1 covers the vertical fan's return from glide to normal
movement, including the angle-word reset shared with S3K. OOZ2 covers wall
collision during a fall from glide. MTZ1 covers the ring spill affected by
Asteron spike retirement. Tests for the shared Obj98 lifetime rule cover
all seven badnik projectile variants, including Asteron's retained visibility.
These are focused object and
movement contracts with native standalone comparisons through each original
frontier. Track remaining mismatches in the
[frontier log](trace-frontier-log.md#2026-12-01--kis2-crawl-dispatch-oil-ocean-glide-and-metropolis-ring-spill).
Full-act lifecycle, viewport, donor, team and rewind coverage remain open.

The follow-up checks the MTZ1 spring-wall glide exit through the stock and
lock-on registries, the OOZ1 parent-to-fragment solid checkpoint, and the CNZ2
fallback target through the KiS2 ROM and zone provider. Local composition
with the S2 object-lifetime checkpoint also exercises the OOZ2 monitor and
the MTZ3 balance boundary. See the
[follow-up verification](trace-frontier-log.md#2026-12-01--kis2-spring-wall-glide-release-collapse-dispatch-and-reel-targets)
for remaining mismatches and composition limits.

The Metropolis twin-stomper checks cover placement before the first
movement, the repeated extension and the KiS2 MTZ2 glide contact. Stock
MTZ3 matches its full level-select replay. The KiS2 MTZ2 comparison reaches
the later Super activation and leaves the remaining route open. See the
[Metropolis verification](trace-frontier-log.md#2026-12-01--metropolis-twin-stomper-first-dispatch-and-cycle).
The continuing-rider witness observes the retraction and live seat
in stock MTZ1. Stock and KiS2 standalone replays cover all three acts.
See the [live rider Y comparison](trace-frontier-log.md#2026-12-02--metropolis-twin-stomper-continued-ride-uses-live-y)
for the selected routes and remaining KiS2 frontiers.

The [Act 2 launcher](../architecture/validation/levels/s2-cnz2-sonic-tails.md#launcher-overlap-on-the-vertical-route-16-december-2026)
has a 320-pixel vertical compression and release check with Sonic alone.
`TestSavedSidekickLaunch` separately checks Emerald Hill 1 entry with
Knuckles or a mixed team stored in the configuration. It compares the
menu decision, live team and follower pixels with the donor off and with
the mixed team using an active S3K donor. These entry checks leave the
rest of the act and the other viewport combinations open.

The Casino Night flipper checks cover the exact mirrored right edge in
both stock and lock-on data, flipper roll ownership, and graph rewind.
The KiS2 CNZ2 comparison reaches the later Super activation. See the
[flipper verification](trace-frontier-log.md#2026-12-01--kis2-casino-night-flipper-slope-table-address).

The static bumper checks cover the jump latch after an accepted bounce and
the rejected triangle's preserved state. Both stock and KiS2 CNZ1
standalone comparisons pass. See the
[bumper verification](trace-frontier-log.md#2026-12-01--casino-night-bumper-jump-latch).

Oil Ocean Act 1 oil-surface checks cover landing from Roll, unrolled Slide,
and post-player tumble reset while retaining the current mapping. The
stock standalone comparison passes. KiS2 advances to the Octus contact.
See the
[oil-landing verification](trace-frontier-log.md#2026-12-01--oil-ocean-oil-surface-landing-animation).

Octus checks exercise the fractional fall and rise, the hover expiry,
and both exact horizontal detection edges. Stock OOZ1 and OOZ2 and
composed KiS2 OOZ2 match their standalone traces. KiS2 OOZ1 reaches the
Obj3D-to-Obj48 capture. See the
[Octus verification](trace-frontier-log.md#2026-12-01--oil-ocean-octus-floor-fraction-and-rise-timing).

The launcher handoff checks both orders of the Obj3D and Obj48 slots. Both
KiS2 Oil Ocean standalone acts and the stock level-select replays match
across their full comparison gates. The stock campaign controls still
carry their earlier route discrepancies in this composition. See the
[launcher verification](trace-frontier-log.md#2026-12-02--oil-ocean-launcher-slot-handoff).

Oil Ocean Act 2 boss coverage exercises the fixed-point phase transitions
and the laser contact snapshot through a movement pass. The stock
level-select and locally composed KiS2 standalone replays complete their
full comparisons. Separate laser initialization and parent-coordinate
differences remain open. See the
[Oil Ocean verification](trace-frontier-log.md#2026-12-01--oil-ocean-boss-phase-fraction-and-laser-collision-position).

The S2 title-clock follow-up (2026-12-02) covers an unchanged HUD timer
through the locked title and one tick on the first gameplay pass. The
composed KiS2 campaign now passes CPZ1 and the first CPZ2 comparison and
restores the live CPZ2 path and ARZ2 ring banks. CPZ2's second segment retains
an art mismatch and the campaign stops at the ARZ2 death-restart admission.
See the [trace record](trace-frontier-log.md#2026-12-02--s2-hud-clock-during-locked-title-card-passes).

The Obj6B contact follow-up compares all 5,510 rows of the CPZ2 segment
after the seventh special stage with zero differences. The moving-platform
witness exercises release of a retained push when the platform moves
out of contact. The [trace record](trace-frontier-log.md#2026-12-02--kis2-cpz2-moving-platform-contact)
records the composed dependencies and title and level-start checks.

The ARZ2 death-restart follow-up compares all 5,183 Seg14 rows without
gameplay differences and checks that the published movie cursor advances
once per pre-load fade pass. Restart art-publication timestamps remain
open in the continuous comparison.
See the [trace record](trace-frontier-log.md#2026-12-02--kis2-arz2-death-restart-movie-row-ownership).

The KiS2 Hill Top forced-spin replay exercises a glide interrupted by Obj84.
Focused checks cover the airborne-roll dispatch and the replacement of its
glide pose. Wing Fortress exercises a rejected wall grab where the ledge probe
uses the top solidity bit. Other layouts and wall-grab rewind remain open.

The [KiS2 object contact and carry follow-up](trace-frontier-log.md#2026-12-01--kis2-object-contact-and-carry)
adds focused checks for the Mystic Cave Act 2 drawbridge landing width,
Chemical Plant Act 2 Grabber ascent, Aquatic Ruin Act 1 glide monitor break,
and Aquatic Ruin Act 2 full-solid rising top miss. The corresponding
standalone replay segments exercise the original route witnesses. Full-act
rewind, continuous chain, viewport, donor and team coverage remain open.

The KiS2 results slide has a stock and lock-on duration control. In the
continuous route, CNZ1 matches all 8,294 rows and CNZ2 matches the reel
seed and cage release. The CNZ2 boss encounter remains open, and the
run still waits for HTZ1. See the [trace record](trace-frontier-log.md#2026-12-02--kis2-act-results-slide-and-casino-night-reel-seed).

FBZ integration verification (`f037a1218`, 2026-09-14): the full ordinary selection passes 20,281 tests with18 inspected skips and no failures/errors. Two structural-guard failures are unchanged from the baseline. This validates the implemented matrix obligations; the explicit strict replay prerequisite/SOZ entry and native SAT presentation gaps remain open. See the [completion record](../architecture/plans/2026-09-14-fbz-completion.md) for exact commands and limits.

FBZ hanging-handle follow-up (2026-09-14): both act matrices now track invisible
horizontal grab-region rendering and the positive vertical descent check. This
local fix does not certify the remaining native visual checkpoints.

FBZ Act 2 early `$0DC0` elevator: the 2026-09-14 S1 local phase sweep and
blocked/safe/crushed gameplay captures establish ordinary roll feasibility;
the Act 2 matrix records its width, entry-history and permanent-regression limits.

FBZ early elevator direction correction (2026-09-14): right-to-left S1
feasibility now has separate measured/captured evidence in the Act 2 matrix.
Its narrow successful script does not inherit the easier left-to-right timing
windows; extended phase coverage and whole-route guarantees remain open.

FBZ early reverse squeeze speed comparison: the Act 2 matrix now records
a matched car-phase/entry-position pair where about 9.4% more roll-entry speed
changes a crush into a safe crossing, reproduced by synchronized gameplay videos.

FBZ Act 1 miniboss presentation (2026-09-15): the [Act 1 matrix](../architecture/validation/levels/s3k-fbz-act1.md)
records the paired opened-boss setup and local plunger/face/priority corrections.
Full-act and complete-route visual certification remains open.

SOZ sand-rock continuation (2026-09-15): `TestSozSandRockProduction` adds short
positioned break/removal and twice-replayed registered rewind spots for both
acts, with Act 1 representative 320/640 widths, S1 donor and extra follower.
These are independent of the failed cold approach; see the
[Act 1 matrix](../architecture/validation/levels/s3k-soz-act1.md) and
[Act 2 matrix](../architecture/validation/levels/s3k-soz-act2.md). Full route,
all-character, checkpoint and native/pixel certification obligations remain open.


SOZ pushable-rock continuation (2026-09-15): the [Act 1 matrix](../architecture/validation/levels/s3k-soz-act1.md)
and [Act 2 matrix](../architecture/validation/levels/s3k-soz-act2.md) track positioned
push/fall/ride/stop spots and transition rewind checks. Cold approach, all-character
breadth, offscreen rider carry and the subtype `$87` door coupling remain open.

SOZ route-controller continuation (2026-09-15): loop fall-through `$3B` and static
solid sprites `$49` replace 33 placements. `TestSozRouteControllersProduction`
adds positioned whole-registry rewind spots at both solid shapes in both acts,
and Act 2 loop capture/held/release for all three main characters. See the
[Act 1](../architecture/validation/levels/s3k-soz-act1.md) and
[Act 2](../architecture/validation/levels/s3k-soz-act2.md) matrices for remaining
cold-route, configuration-breadth and native-comparison obligations.

SOZ connected-mechanism continuation (2026-09-15): the act matrices now bind
floating pillars `$42`, analog push switches `$45`, doors `$46`, and special-rock
slot coupling. Short production spots exercise a connected Act 2 puzzle and
moving-pillar rides with whole-registry rewind. Representative character, width,
team and S1-donor cases supplement local timing/contact/mapping tests. See the
[execution record](../architecture/plans/2026-09-15-soz-methodology-v2.md) for
observed validation and remaining gaps; full act completion is still open.

SOZ presentation obligations are explicit in both act matrices: Act 1 normal
parallax/heat shimmer, scroll-driven animated tiles and arena replacement; Act 2
event-selected backgrounds, darkness-coupled torch art, sand/wrap and boss modes.
Normal Act 1 parallax/shimmer, corrected animated art and sand palette cycling now
have focused checks and 320/528 captures; matched pixels and remaining event modes
stay open independently of the implemented placed-object families. See
the [revised SOZ batch order](../architecture/plans/2026-09-15-soz-methodology-v2.md#explicit-presentation-work-and-revised-next-batch).

SOZ cold-route continuation (2026-09-16): the [Act 1 matrix](../architecture/validation/levels/s3k-soz-act1.md#cold-controller-completion) now records a fixed-input native Sonic + Tails, width-320 run from cold entry through the real boss to playable Act 2. The explicit capture test passes on the merged runtime without skips. Other character/donor/viewport routes and exact native parity remain separate obligations.

SOZ Act 2 cold-route completion (2026-09-16): the [Act 2 matrix](../architecture/validation/levels/s3k-soz-act2.md#cold-controller-completion) records the fixed native Sonic + Tails, width-320 run through eight natural boss hits, capsule/results and playable Lava Reef. Dense capture and explicit destination-control assertions pass without skips. The lower subtype-$87 puzzle now has a connected positioned ordinary Sonic cork-to-door route with15 full-world replay spots; broader parity/configuration products remain open.


SOZ non-trace acceptance follow-up (2026-09-16): every authored checkpoint now
covers six supported character/donor combinations × five required widths, with
real activation, restore/replay and production death/reload (300 cases). Repeated native/mixed/duplicate
team reloads cover the same width/donor product in both acts (90 cases), and four
connected Act 2 mechanism routes cover that product with graph recreation/replay
(60 cases). See the [acceptance record](../architecture/plans/2026-09-15-soz-methodology-v2.md#2026-09-16-non-trace-acceptance-follow-up).
The lower subtype-$87 passage remains unverified after bounded native and engine
input attempts. Native-width cold recordings still complete; unchanged recordings
fail at widths 400/800, so wider full routes require independent input authoring.
Strict traces are deferred at the user's request; these results do not certify
native pixels or complete route/configuration breadth.


The corrected follow-up covers 30 positioned golem-to-Act2 victories and 30 solo
end-boss-to-LRZ victories: six supported character/donor combinations × five widths.
Each verifies natural victory and event/boss graph restore/replay. A five-width
threshold regression and an 800-pixel moving victory capture cover the corrected
Act 1 admission gate. These close bounded boss/transition obligations; full cold
routes remain open. Production launch policy supports Sonic/Tails/Knuckles with
donation off, Sonic with S1, and Sonic/Tails with S2. Earlier counts included
unsupported debug overrides and are superseded. Acceptance now checks usable
ROM-backed art and animations for every live participant, including after loads;
S1 team stress cases use Sonic duplicates. See the
[roster correction](../architecture/plans/2026-09-15-soz-methodology-v2.md#2026-09-16-supported-roster-correction).

SOZ playtest/priority follow-up (2026-09-16): the act matrices now cover native
slot/piece order, arena masks across five actual widths, submerged spike pixels,
miniboss child priority/recreation, Rockn child facing, synchronized pyramid
shake and dark boss-room entry/ghost fade with rewind. The user's missing-shell
and persistent-ghost entry path remains un-reproduced. See the
[combined evidence and limits](../architecture/plans/2026-09-15-soz-methodology-v2.md#playtest-findings-and-matched-allocation-measurement).


SOZ2 last-checkpoint debug skipping now has a production reload regression at
320/400/800px with native Sonic+Tails: destination events, boss wall art/solids,
brightness, preserved lives and rewind timeline isolation. Ordinary checkpoint
activation coverage did not exercise the former coordinate-only shortcut.


S&K campaign reconciliation (2026-09-22): the [audit](../architecture/audits/2026-09-22-sk-zone-bring-up.md)
distinguishes integrated MHZ/FBZ/SOZ/DDZ evidence from the local LRZ/SSZ/DEZ campaigns.
The LRZ summaries above predate their later commits. Current LRZ Act 1 has zero
placeholder placements and a working miniboss/results/act-change implementation;
Act 2 has five placeholders after the turbine continuation. These counts are not
completion claims. The [Act 2 matrix](../architecture/validation/levels/s3k-lrz-act2.md)
records 17 positioned turbine interaction and full-state rewind rows across all
five current viewport presets, S1/S2 donation and native characters, plus six
focused cases. Cold completion and the other inherited matrix gaps remain open.

SSZ Act 2 encounter deformation checkpoint (2026-09-23): the [act matrix](../architecture/validation/levels/s3k-ssz-act2.md)
now binds ROM foreground bands, horizontal/column waves and captured scroll state to
short tests. Native-width and 800-pixel arrival captures agree on all 720 gameplay
rows and on the sampled native world region. This is width preservation evidence,
not native-console visual parity; crane, final fight and seeded mask remain open.


SSZ2 post-defeat component update (2026-09-23): the [act matrix](../architecture/validation/levels/s3k-ssz-act2.md)
now records retained-DPLC breakup pieces (37-case selection, no skips) and the
stage4 floor mutation at320/800, including terrain restore/replay (8-case
arrival-class rerun, no skips). These do not close cold fight, native visual,
attack-family or seeded island/redraw obligations.


SSZ2 follow-up (2026-09-23): [act matrix](../architecture/validation/levels/s3k-ssz-act2.md)
now records hardware body-priority verification, five-preset scripted-pan checks,
wide Emerald preview handover, cold final-fight disk-clear persistence and the
real HPZ load through SSZ arrival/crane replay. These are focused advances, not
act-wide certification or a campaign full-suite result.


SSZ1 cold-route follow-up (2026-09-24): the [act matrix](../architecture/validation/levels/s3k-ssz-act1.md)
now covers fresh native320 arrival through first replica defeat, elevator/swinging
carriers and the upper walkway, with ten full-registry replay windows. The route
exposed and fixed premature carrier-child culling. User visual review also exposed
missing Act1 Eggmobile registration; both replica captures now include the body.
83focused checks pass; full-act, wide route and campaign delivery remain open.

SSZ replica arena-mask trial (2026-09-24): shared mask state/GL checks and
approved GHZ/MTZ event wiring are recorded in the [act1 matrix](../architecture/validation/levels/s3k-ssz-act1.md).
This is focused trial evidence; broader lifecycle/combined delivery checks remain open.


DEZ2 gravity-reference follow-up (2026-09-25): the
[spike hurt-routine checks](../architecture/validation/levels/s3k-dez-act2.md#spike-hurt-routine-selection-2026-09-25)
cover initial gravity/placement selection, later gravity changes, rewind and
actual solid contacts from both physical faces. Together with the preceding
monitor corrections, no gravity-reference row remains wholly missing; five
partial rows and the broader act/character/lifecycle obligations remain open.


The subsequent [hurt-boundary proof](../architecture/validation/levels/s3k-dez-act2.md#hurt-death-plane-early-return-proof-2026-09-25)
distinguishes the early hurt return from the later kill for all three characters.
Two gravity-reference rows remain partial; this evidence-only step does not
close the broader DEZ act-matrix obligations.


The [edge-balance probe proof](../architecture/validation/levels/s3k-dez-act2.md#inverted-edge-balance-probe-proof-2026-09-25)
covers shaped top-only columns, exact cutoff/precarious probes and the angle gate
for all three characters in both gravity states. The top-solid landing row is
the sole remaining partial gravity-reference row; full-act obligations remain.


DEZ2 top-solid follow-up (2026-09-25): exact flat windows and direct sloped
entry checks close the reference inventory at112 covered/four not applicable.
A mirrored slope-snap error was reproduced and fixed;161 focused checks pass,
zero skips. This is reference coverage, not full-act or combined delivery approval.


DDZ presentation follow-up (2026-11-20): the
[DDZ matrix](../architecture/validation/levels/s3k-ddz.md#boss-height-hyper-trail-and-exit-palette-2026-11-20)
records seeded 320px native comparisons for phase-2 boss height, the Hyper
after-image and the exit fade. Other viewports, teams and whole-scene pixel
coverage remain open.

DDZ presentation follow-up (2026-09-25): Hyper-star startup now follows native
module completion, matching506 observed child updates. Focused, full DDZ route
and rewind-guard checks pass; the DDZ matrix records commands and capture limits.
HUD redraw timing and remaining whole-scene/incoming-route obligations remain.


DDZ HUD follow-up (2026-09-25): live ring awards and retained HUD digits now
follow separate native redraw semantics. Exact entry/drain/publication timing
and mid-hold replay agree with native observations. See the DDZ matrix for
focused test results, coordinate-test correction and capture limitations.


LRZ Tails follow-up (2026-09-25): the [solo Act1 cold clear](../architecture/validation/levels/s3k-lrz-act1.md#tails-solo-cold-clear-and-waiting-hand-restore-2026-09-25)
adds34128 controller inputs through miniboss/results/playable Act2 and51 full-world
restore/replay spots, without gameplay seeding or deaths. It exposed and corrected
waiting-hand creation metadata during rewind. Tails Act2→boss→HPZ, the full Knuckles
route, other breadth/lifecycle products and native scene matching remain open.

Tails LRZ2 follow-up (2026-09-25): the cold solo route now reaches the middle
corridor in 41,922 inputs with no deaths and 25 Act2 full-registry replay spots.
Fresh capture matches the candidate. Later Act2/Act3/HPZ completion and breadth
remain open; see the LRZ Act2 matrix for commands and evidence limits.

The [Super Tails target check](../architecture/validation/levels/s3k-lrz-act2.md#super-tails-on-the-last-bonus-star-update-2026-12-16)
covers the last star movement before a Pachinko restart, including the
standalone and continuous boss entries.

Tails LRZ2 completion (2026-09-25): the [cold solo completion](../architecture/validation/levels/s3k-lrz-act2.md#tails-cold-act2-completion-2026-09-25)
reaches the real boulder handoff and boss act in59,712 inputs,zero deaths.
The new test passes60 later Act2 full-registry replay spots, supplementing25
middle-route spots; doors, carry and destination roster are asserted. Fresh
capture matches all59,712 rows. Tails' boss/HPZ continuation and the Knuckles
cold chain remain open; this does not certify other viewport/donor products.

Tails LRZ chain completion (2026-09-25): [cold LRZ1→LRZ2→boss→HPZ](../architecture/validation/levels/s3k-lrz-boss.md#tails-ordinary-cold-completion-2026-09-25)
now completes in68,977 inputs,zero deaths. The new focused test passes62 boss-act
replay spots and observes14 mine hits, earned fire shield, capsule/results and
playable HPZ; prior Act1/Act2 tests retain51/85 spots. Fresh playback matches
all68,977 rows. Knuckles' cold chain and broader products remain open.


[Death on the miniboss arm](../architecture/validation/levels/s3k-dez-act1.md#a-fatal-hit-on-the-miniboss-arm-16-december-2026)
now matches all three cartridge starts through the fatal update. These
starts leave the route beyond that hit open.

DEZ1 solo route follow-up (2026-09-25): ordinary native320 Sonic alone now
clears both eight-hit miniboss phases and reaches released Act2 control from
cold entry in23533 inputs, zero deaths;61 full-registry restore/replay windows
and seamless history isolation pass. See the [Act1 matrix](../architecture/validation/levels/s3k-dez-act1.md#ordinary-sonic-solo-cold-completion-2026-09-25).
Solo Act2/final, Tails, wider products and native presentation remain open.


DEZ1 Tails follow-up (2026-09-25): ordinary native320 Tails alone now completes
cold Act1 and its real Act2 arrival in29521 inputs with75 additional full-world
rewind/replay windows, zero deaths. Both solo tests pass (136 spots total).
See the [Act1 matrix](../architecture/validation/levels/s3k-dez-act1.md#ordinary-tails-solo-cold-completion-2026-09-25).
The mandatory native cold Act1 roster is covered; solo Act2/final and remaining
breadth/native presentation are open.


DEZ2 Sonic solo follow-up (2026-09-25): the ordinary native320 cold Act1/2
route now clears all8 gravity-boss hits, loads the final stage and passes103
full-registry replay windows plus actual-load history reset/seek. See the
[Act2 matrix](../architecture/validation/levels/s3k-dez-act2.md#ordinary-sonic-solo-cold-completion-2026-09-25)
for the slot-restoration and retired-parent repairs, focused results and video.
Solo final completion, Tails Act2/final, remaining breadth and combined campaign
verification/integration are still open.


DEZ2 Tails pad follow-up (2026-09-25): the lower-bridge cold frontier now has12
full-registry replay windows and a fresh47140-row capture match. The gravity-pad
codec preserves pending press/occupancy callbacks, fixing the snapshot-only
extra toggle. See the [Act2 matrix](../architecture/validation/levels/s3k-dez-act2.md#tails-lower-gravity-pad-replay-repair-2026-09-25)
for failing-before regressions, focused checks/guards and scope. Tails Act2/final
completion and remaining campaign obligations are still open.

DEZ2 gravity-render correction (2026-09-25): the
[Act2 matrix](../architecture/validation/levels/s3k-dez-act2.md#player-sprite-mirror-cancellation-2026-09-25)
records the animation/draw double-XOR regression and corrected cold solo-clear
video. All53842 recorded movement rows remain identical; frame49680 now displays
the native inverted orientation. This closes the reported player mirror defect,
not the remaining route, presentation or combined delivery obligations.

DEZ solo Sonic cold-chain milestone (2026-09-25):
[final matrix](../architecture/validation/levels/s3k-dez-final-boss.md#ordinary-solo-sonic-cold-ending-route-2026-09-25)
now records64477 inputs from DEZ1 through both acts, final hands/core/ship and
actual ending load,0 deaths,68 full-registry replay windows. Solo Tails final
completion and remaining native/width/donor/lifecycle obligations stay open.

FBZ checkpoint contact follow-up (2026-09-25): all11 posts × four native teams
now activate by ordinary movement from a declared48px local approach and pass
two full-registry90-input replays. Combined placement/contact/saved-reload test:
89 pass,0 skips. See the FBZ act matrices; this does not establish cold reachability
to every post or the remaining lifecycle/viewport/donor products.

DEZ2 Tails cold completion (2026-09-25): the
[Act2 matrix](../architecture/validation/levels/s3k-dez-act2.md#tails-solo-cold-act2-completion-2026-09-25)
now records62588 inputs,56 full-registry replay windows,all eight boss hits and
the actual final-stage load/history reset. Fresh capture matches the authored
route with no deaths. Tails' final fight and broader lifecycle/native/breadth
obligations remain open; the initial continuation runs out of time.

DEZ Tails ordinary ending route (2026-09-25): the
[final matrix](../architecture/validation/levels/s3k-dez-final-boss.md#ordinary-solo-tails-cold-ending-route-2026-09-25)
records68266 cold controller inputs through all final phases and actual ending,
with a separately captured20-field row match and no deaths. The84 new registry
replay windows passed (1 test, no failures/errors/skips); campaign validation/integration and
remaining breadth/lifecycle/native obligations are still open.

SSZ solo Sonic replica route (2026-09-25): the
[Act1 matrix](../architecture/validation/levels/s3k-ssz-act1.md#solo-sonic-replica-route-2026-09-25)
records both eight-hit fights and escapes in 11,200 cold inputs, no deaths,
42 passing full-registry replay windows and a separately matched capture.
Final Mecha/DEZ handoff and other inherited matrix obligations remain open.

SSZ solo Sonic full clear (2026-09-25):
[complete route](../architecture/validation/levels/s3k-ssz-act1.md#solo-sonic-complete-cold-route-2026-09-25)
now loads DEZ1 after all three bosses in 19,845 cold inputs, no deaths. The final
route adds 41 passing restore/replay windows and actual handoff history isolation;
Tails and remaining viewport/donor/lifecycle/native breadth remain open.

FBZ checkpoint lifecycle (2026-09-25): both act matrices now include physical
contact followed by two full death/reloads at each of eleven posts, four native
teams and five selectable widths (220 cases, 440 loads). The full checkpoint
class passes 309 tests without skips, including team/runtime replacement and
live-history isolation. Local approaches and induced pit death are declared;
donor coverage and cold reachability to every post remain distinct obligations.

FBZ donor checkpoint lifecycle (2026-09-25): real S1 Sonic and supported S2
standard teams add 220 post/width cases with two real reloads each. Native plus
donor coverage now verifies 880 reloads; the whole class passes 529 tests with
no skips. Donor activation, retained capabilities and decoded participant art
are asserted after each load. Cold routes and other matrix obligations remain open.

SSZ Tails opening (2026-09-25): the signed flight-ceiling correction restores
ascent with the native negative camera minimum. A preserved 2,556-input cold
opening clears the raised platform without deaths; complete Tails SSZ remains
open. Existing LRZ/DEZ cold routes still pass unchanged (10 tests, no skips).

SSZ Tails continuation (2026-09-26): the
[act matrix](../architecture/validation/levels/s3k-ssz-act1.md) records a fresh
17,670-input cold completion through DEZ1 and matched engine captures. New
53-window replica and47-window upper/final rewind tests pass. An800px
replay exposed an unreachable GHZ entry gate; a bounded preliminary camera
projection fix now passes the five-width cold-approach regression (7 tests
including both routes, no skips); integrated42-case route/arena verification
now passes without skips, including all8 final Tails cases.
Native presentation parity and other inherited breadth/lifecycle gaps stay open.

The800 replica continuation additionally passes53 full-registry replay windows,
both eight-hit defeats and both gated transport releases. Fresh wide movies
include defeat/release and match the independent probe's state rows. Full800
Mecha completion is still open; no additional mask behavior was changed.


SSZ wide final continuation (2026-09-26): cold Tails exposed a35px Mecha attack-box
shift missed by checkpoint starts. The final captured arena flag now uses the
existing widescreen fixed-X policy; the shared camera and player bounds are
unchanged. Cold320/800 pre-activation/allocation regressions and five checkpoint
presets pass. Native17,670 and wide16,893-input full Tails routes now pass with
actual DEZ load, all eight final hits, no deaths, history isolation and lock
retirement;100 native/102 wide route rewind windows are verified. Fresh800 video
includes the fight, results, ascent and DEZ arrival. The reusable controller
lookahead author is promoted with independent fresh-replay verification.
Other matrix gaps and native-emulator presentation parity remain open.


MHZ physical-post lifecycle follow-up (2026-09-26):
`TestMhzCheckpointRoutes` adds ROM-inventoried local activation and whole-world
rewind for all nine posts and the three accepted native rosters; real two-death
reload cases span all five presets and supported native/S1/S2 rosters. These are
local approaches, not new cold-route certification. Scripted checkpoint, broader
team and presentation obligations remain separately tracked in both act matrices.


MHZ Tails route (2026-09-26): native 320 cold Act 1 completion now has preserved
controller inputs, all six miniboss hits, actual MHZ2 rebase/released movement
and seven whole-registry replay spots. Fresh moving evidence covers fight and
handoff. The route reaches the Act 2 leaf blower; its Act 2 completion, wider
route configurations and native-emulator presentation remain open.


MHZ2 floor grab (2026-09-26): solo Tails exposed a player-slot/character-identity
confusion in raw pose selection. The ROM table is now selected by character, with
phase-specific unit coverage and 15 production entry/pose/lift/release/replay
cases across Sonic, Tails and their native pair at all five presets. Fresh Tails
video changes only the 124 affected mapping-frame rows in its shared input range.
Tails Act 2 route completion remains open.


MHZ Tails Act 2 continuation (2026-09-26): preserved cold inputs now complete
both acts, the nine-hit endboss, capsule/results, ship carry and released FBZ1.
The shared Sonic/Tails Act 2 route test adds live palette-fade deletion/recreation
and forward replay; Tails also covers the late pulley and upper flight. The live
route exposed and fixed a populated-array reconstruction error missed by the
empty-constructor inventory probe. Fresh native 320 video/state replay agrees
through the handoff. Wider/team/donor route and native presentation gaps remain.


MHZ native pair (2026-09-26): a controller-only Sonic + Tails cold Act1 route
now completes the miniboss and the Act2 introduction. Nine whole-world replay
spots exposed and now cover shared horizontal-bar hang/cooldown ownership;
three short reconstruction cases cover jump and both automatic releases.
The fresh engine movie includes the fight and paired floor-grab/lift scene.
Paired Act2 completion and wider/donor/native-reference gaps remain open.


DEZ physical checkpoint follow-up (2026-09-26): both act matrices bind
`TestDezCheckpointRoutes` to every physical starpost, local activation with full-world
restore/replay, repeated real death/reloads across five widths and supported
character/donor teams, plus800px native trio. Act2 post5 reaches inverted gravity
through its real nearby swap before each death. These positioned local checks do
not replace cold routes or native presentation evidence.


SSZ native presentation follow-up (2026-09-26): read-only original-movie
observations corroborate replica ship/body ordering and Mecha's high tile priority
through both Knuckles fights and airborne power-down. Fresh native320 engine team
and Knuckles captures complete without deaths. Per-act matrices retain the
unsupported claims explicitly: differing inputs preclude aligned pixel/timing
parity, and the native Hyper victory skips MTZ's later normal orb/laser phases.


SSZ normal MTZ reference follow-up (2026-09-26): the
[Act1 matrix](../architecture/validation/levels/s3k-ssz-act1.md) now records all
eight normal phases across two declared native checkpoint experiments. A live
laser-pair regression covers the corrected art priority and native0/2 subtypes;
92 combined encounter, cold-route and mandatory S3K checks pass without skips.
This does not certify aligned pixel/timing parity or the remaining route products.


MHZ native-pair completion (2026-09-27): the
[Act2 matrix](../architecture/validation/levels/s3k-mhz-act2.md) now records a
40,630-input cold MHZ1→MHZ2→playable FBZ route, all nine final-boss hits and zero
deaths. Sixteen paired Act2 full-registry replay spots and a separate production
GameLoop live-history reset check pass. The short Act1/entry fixtures remain
independent; remaining width/donor/team products and native visual parity stay open.


### SSZ1 bridge checkpoint follow-up (2026-09-27)

The [SSZ1 matrix](../architecture/validation/levels/s3k-ssz-act1.md#cold-bridge-checkpoint-and-repeated-respawn-2026-09-27)
adds cold arrival to the implicit checkpoint and two real GameLoop death/reloads
for25 native/donor/preset configurations. It reproduces and corrects the bridge's
activation-history/index mismatch. This closes the specific bridge-restart gap;
remaining SSZ route, roster and native-presentation obligations remain open.


### SOZ2 lower puzzle: ordinary Knuckles and viewport breadth (2026-09-27)

The [Act2 matrix](../architecture/validation/levels/s3k-soz-act2.md#ordinary-knuckles-lower-puzzle-and-current-viewport-breadth-2026-09-27)
adds a positioned ordinary-Knuckles completion and checks both Sonic/Knuckles
routes at all five current display presets, including connected cork/rock/switch/
door behavior and whole-registry replay. Full cold routes and other roster/donor
products remain separate.

SSZ MTZ orb ownership (2026-09-27): the [Act1 matrix](../architecture/validation/levels/s3k-ssz-act1.md)
adds harmful/unlisted ordinary touch rejection, production Hyper dispatch and
whole-registry pending-touch replay. Per-hit orbit counts match the native fight's
seven nonfatal launches. The paired input fixture is reauthored through the fight
and still preserves all 22/37 replica/complete replay spots and live DEZ-history
isolation. The complete route now reaches DEZ after 19,457 inputs. Solo Sonic/Tails
routes pass unchanged; freed-slot edge cases and broader native parity remain open.


### SOZ paired cold-route revalidation (2026-09-27)

The [Act1](../architecture/validation/levels/s3k-soz-act1.md#frozen-cold-route-replay-revalidation-2026-09-27)
and [Act2](../architecture/validation/levels/s3k-soz-act2.md#cold-route-revalidation-2026-09-27)
matrices now bind ordinary native320 Sonic + Tails cold completion to
`TestSozColdRouteCapture`. Act1 retains its input; Act2 has reauthored inputs after
source-backed push-switch landing corrections invalidated its old recording.
The routes cover61 periodic/destination full-world replay windows, with additional
semantic mode/boss/capsule/results checks and actual LRZ history isolation.
No runtime physics was changed to preserve the old recording. Other cold
character/donor/width products and matched native presentation remain open.


SOZ solo Sonic cold completion (2026-09-27): the
[Act2 matrix](../architecture/validation/levels/s3k-soz-act2.md#solo-sonic-cold-route-2026-09-27)
now records the native320 controller-only route through eight hits, capsule,
results and playable LRZ. `TestSozColdRouteCapture` covers both solo acts as
well as the pair. Other roster/width/donor products and native presentation
remain open; see the campaign audit for verification and integration state.


SOZ Tails Act1 cold route (2026-09-27): the
[Act1 matrix](../architecture/validation/levels/s3k-soz-act1.md#solo-tails-cold-route-2026-09-27)
adds ordinary native320 Tails golem/Act2 completion and 18 full-world traversal/
destination replay windows plus the results-start observation. Tails Act2 is
covered below; other cold products remain open. Execution/integration evidence
is in the audit.


SOZ Tails Act2 cold route (2026-09-27): the
[Act2 matrix](../architecture/validation/levels/s3k-soz-act2.md#solo-tails-cold-route-2026-09-27)
now defines the native320 solo Tails product through eight boss hits, capsule,
results and playable LRZ, with30 traversal/destination full-world replay
windows and semantic encounter/load-boundary checks. Execution and delivery
evidence is in the campaign audit. This does not close Knuckles cold routes,
other viewport/donor products or matched native presentation.


Knuckles raw-animation ownership (2026-09-27): the FBZ1 matrix now covers
placed-pole capture, glide-state clearing and whole-world restore/replay at320/800;
the SOZ2 wire receives the same short independent coverage. SSZ2's existing cold
fight/rewind route passes both widths after a one-frame controller release repair.
The refreshed800px capture exposed an inherited island/cloud rendering gap;
the SSZ2 matrix now records its shared shader correction, reproducing GPU test
and fresh full-route video. This is focused evidence,
not full campaign or widescreen visual acceptance.

### SOZ Knuckles cold Act 2 completion (2026-09-27)

The [Act 2 matrix](../architecture/validation/levels/s3k-soz-act2.md#knuckles-cold-act-2-completion-2026-09-27) now records ordinary Knuckles solo from cold native-320 entry through
the cork/rock and upper-switch puzzles, eight boss hits, capsule/results and
playable Lava Reef. The permanent fixed input has 35,315 frames; the dedicated
`TestSozColdRouteCapture` method checks 48 traversal/destination replay windows,
including eleven puzzle points, plus boss/background/capsule/results semantics
and real load-history isolation. Fresh fixed-input video and the candidate
replay checks are in the matrix; combined delivery evidence is in the campaign
audit. This completes native-320 cold routes for Sonic, Tails and Knuckles in
both SOZ acts, alongside the paired route. It does not close every act obligation.
The original input fails at 800px after an earlier light-switch hit. A separate
35,440-input [800px cold route](../architecture/validation/levels/s3k-soz-act2.md#knuckles-800px-cold-completion-2026-09-27)
now also reaches playable LRZ, with 48 replay windows and 18 semantic events.
Other viewport/donor products and native presentation certification remain open.


MHZ widescreen delivery (2026-09-27, `a2fad9a79` from base `5ff400010`): controller-only 800px Sonic Act 1 completion adds 17 whole-world
rewind/replay spots; independent five-width checks cover the miniboss gate, arena
repeat and inherited Act 2 results-window lifecycle. Native Act 2 Sonic/Tails/team
routes remain passing. The per-act matrices record exact focused counts and the
inherited reload-art glitch. 800px Act 2 completion remains pending. The integrated 299-case focused
selection and all 672 structural guards pass under the documented proportionate
validation scope; no full ordinary-suite pass or additional act certification
is claimed.

MHZ handoff art follow-up (2026-09-27): the inherited glyph corruption was a
background-tile retention fault, not stale sprite art. The existing resource
handoff now preserves the two direct-DMA ranges through reload; the per-act
matrices link the independent immediate-reload regression. Fresh native/800
captures show intact backgrounds. Empty sprite publication at the boundary and
800px Act 2 traversal remain open; this does not certify another route.

Seamless-publication candidate (2026-09-27, base`6088735c8`): independent five-zone
reload checks distinguish retained SAT/HUD from full-load reset, and MHZ carries
its native loop-adjusted background origin.187 focused cases pass. Fresh native/
800 MHZ and native DEZ/LRZ handoffs are rendered. Current-base route revalidation
also exposes FBZ Tails/Knuckles deaths;
see [open issues](s3k-known-bugs.md#cold-route-evidence--fbz-tailsknuckles-open).
Historical completion results remain historical, not current-base guarantees.

SOZ capture reconciliation: enabling the native falling intro and executing one
ordinary neutral setup step before input0 reproduces the cold Sonic route. Base
and candidate both reach Act2 at31392 with zero deaths; all31492 state rows match.
The earlier default-tool death is caused by its skip-intro entry mode, not a
regression in this native-start route. A fresh corrected SOZ handoff clip exists.


MHZ 800px continuation (2026-09-27, candidate from760a22892): frozen cold
Sonic-only inputs now reach playable FBZ through both acts with zero deaths.
The production-loop route adds25 named whole-world replay spots, each with
two replay cycles. It exposed the twisted vine's omitted persistent rider set;
four independent lower/upper-curve and320/800px cases cover both player IDs
and release after recreation. Source-only diagnostic replay passes; normal
Maven verification and integration remain pending. See the Act2 matrix for
capture provenance and the unresolved RecordingFrameDriver discrepancy.

FBZ Knuckles follow-up (2026-09-27, candidate): input-only corrections retry
the prior hub after knockback and time the upper-carousel jump. Frozen22,055
inputs reach released Act2; an independent fresh capture matches all gameplay
rows with zero deaths. Whole-world frozen-input replay and five existing route
products await normal Maven verification; native320 only, not donor/width
completion. The Act1 matrix records rejected inputs and provenance.


DEZ Act2 800px follow-up (2026-09-28, integrated559cb83d5):53,564 cold solo Sonic inputs
clear both main acts and reach the actual final-stage load at53443. The new
Act2 route adds110 whole-registry windows with two replay cycles each and
live-history reset verification. The first run exposed a falling tilting-bridge
section's stale parent reference; a local routine-boundary retirement fix and
short independent regression pass in the72-case focused selection, with no
failures/errors/skips. Destination verification adds13 passing tests with no
skips; all110 wide rewind windows and load isolation pass. Fresh forward captures
have no deaths. See the Act2 matrix and campaign audit; broader/native parity
obligations remain open.


DEZ800 ordinary ending (2026-09-28, integrated8cebbd847):60,298 cold solo Sonic inputs now
clear both main acts and all final phases through actual ending zone13/1. The
faster Act2 route saves3072 inputs without changing the timer. Fresh replay matches
all20 state fields over the complete route, zero deaths. The177-window two-cycle
rewind test and both full-load history checks pass in the corrected12-case
focused run, zero failures/errors/skips. The integrated full-route test also
passes all177 windows and both load-history checks; see the
final-arena matrix. The longer110-window Act2 route remains independent.


LRZ cold 800 Act1 follow-up (2026-09-28): a separate25,650-input native-pair
fixture now reaches all six miniboss hits, results, seamless rebase and playable
Act2 without deaths. The 115 full-world two-cycle replay windows and live-history isolation pass;
the completed ordinary lane passed25,146 tests with29 inspected skips, and the
separate guard lane passed672 checks. The runner stopped between lanes because
the later Act2 test was added during execution; that test passed separately.
[The Act1 matrix](../architecture/validation/levels/s3k-lrz-act1.md#2026-09-28--cold-widescreen-act-1-completion)
records the final evidence. The short crusher check remains independent;
The41,348-input cold wide Act2 continuation now reaches playable boss-act
arrival with104 two-cycle checkpoints and full-load history isolation passing;
see the [Act2 matrix](../architecture/validation/levels/s3k-lrz-act2.md#cold-800px-sonictails-act2-clear-2026-09-28-candidate).
The50,659-input cold wide boss continuation now reaches playable HPZ, with71
two-cycle checkpoints, earned-shield/14-hit/capsule/results observations and
full-load history isolation passing. Its independent video matches every CSV
row. [Boss matrix](../architecture/validation/levels/s3k-lrz-boss.md#cold-800px-sonictails-complete-route-2026-09-28-candidate).
Integrated as `074dafe84` / `46666b019`; destination114 tests pass with no
failures/errors/skips, final candidate guards672 pass. Other roster/donor/
native-scene breadth remains open.


SSZ collapsing-column lifetime (2026-09-28): the [Act1 matrix](../architecture/validation/levels/s3k-ssz-act1.md#collapsing-column-parent-lifetime-2026-09-28)
records a cold800 pair-route discovery and a short regression for falling debris
whose parked parent has left the rewind world. Hanging/released links, the final
parent-Y sample and repeated restore/forward replay are covered independently
of the unfinished wide pair route. This does not close the act's breadth or
native visual acceptance.


SSZ cold800 Sonic+Tails first replica (2026-09-28): the [Act1 matrix](../architecture/validation/levels/s3k-ssz-act1.md#cold-800px-pair-through-the-first-replica-2026-09-28)
adds a permanent9,914-input cold prefix through GHZ defeat and its transport,
with40 two-cycle whole-registry replay windows. Independent rendered replay
matches all recorded state fields. The complete wide pair route and native
visual parity remain open.


LRZ Toxomister presentation (2026-09-29): the
[Act1 evidence](../architecture/validation/levels/s3k-lrz-act1.md#toxomister-presentation-and-dispersal-2026-09-29)
and [Act2 binding check](../architecture/validation/levels/s3k-lrz-act2.md#toxomister-presentation-follow-up-2026-09-29)
cover native stalk coordinates, ROM cloud animation/deletion and puff rewind.
Gameplay capture is blocked by the existing macOS headless OpenGL context;
renderer commands and production ROM art are checked, without native pixel or
broader route certification.

The [Toxomister facing follow-up](../architecture/validation/levels/s3k-lrz-act1.md#facing-correction-after-the-presentation-fix-2026-09-29)
adds live nearest-player turning, breath-side, cadence and rewind checks; the
previous placement-only flip test did not cover that path.

### LRZ ordered issue fixes — 2026-09-29

The [Act 1 matrix](../architecture/validation/levels/s3k-lrz-act1.md#ordered-lrz-issue-fixes-2026-09-29)
records the eight-issue delivery from develop `144ff8b165c6`. The lava-fall
loaded-art regression checks the literal terrain tile base and mapping shape;
local evidence does not certify the inherited route/configuration/native-pixel gaps.

Issue 2 adds both-act, both-direction cardinal render checks plus existing
hazard rewind tests:13 passed,zero skips. The chain draw offset is local and
configuration independent; act-wide gaps remain inherited.

Issue 3 adds crusher art admission, upload, renderer and DMA restore/replay
coverage:25 focused tests and8 rewind guard checks passed without skips; the
final two resource checks also passed. Native cleanup enemy-art restoration
remains an inherited limitation, recorded in the Act1 matrix.

Issue 4 is an audit, not a claimed fix: the ROM targets Player1 and does not
avoid walls. Added placement/P1/P2/render-facing regression; the reported scene
remains unconfirmed pending location/team details. See both LRZ act matrices.

Issue 5 covers all four launcher/projectile flip combinations and renderer
arguments after movement and rewind recreation; unchanged cadence and hazard
state retain their independent tests. Broader act gaps remain inherited.

Issue 6 restores the arm’s subtype6 controllers:37 focused checks passed,zero
skips, including exact three-burst cadence, allocation/RNG behavior and16-frame
whole-world restoration across burst emission and controller retirement.

Issue 7 restores the main drill/body’s subtype0 death controller and adds
31-burst counting plus96-frame whole-world restore/replay through its lifetime.
The firing hand’s shorter controller is covered by issue6.

Issue 8 covers the ending pole’s parent-owned art/display priority, both
priority domains across changes and rewind relinking, and the actual LRZ
child creation and loaded1x2 mapping. No new zone-specific renderer path.

Final ordered-delivery checks: issue8’s27 checks pass; combined stability/local
rewind has65 passes and3 cold-route bootstrap errors (GLSL410 unsupported),
zero skips. Targeted structural guards pass38 with zero skips. The2951-class
plan was not run; broad preflight lacks Lua5.4/PowerShell. See the Act1 matrix
for exact commands, per-issue evidence and remaining limits. Issue4 remains
unconfirmed; no claim that all eight reports or the full suite are green.

SSZ arrival presentation (2026-09-30): the [Act1 matrix](../architecture/validation/levels/s3k-ssz-act1.md#arrival-camera-and-beam-presentation-2026-09-30)
adds 320/800 title-entry camera-lock checks, ROM swing/landing camera checks, and
an independent beam draw/flicker regression. Existing arrival rewind breadth
remains covered; whole-scene visual and donor products remain open.

The [small Death Egg art check](trace-frontier-log.md#2026-12-02--sky-sanctuary-arrival-art)
in `TestS3kSszArrivalHeadless` covers the beam-release handoff. It checks
the physical archive and its paired timing job on the release update and
checks for duplicate submission on the fall update.
The [teleporter balance check](trace-frontier-log.md#2026-12-02--sky-sanctuary-teleporter-balance)
in `TestS3kSszTeleporterPads` covers the cartridge's rider balance width and
its wider collision extent on a ROM-placed pad.

The [legacy complete-run entry checks](trace-frontier-log.md#2026-12-02--legacy-s3k-complete-run-entry-branches)
verify the LRZ3, Death Egg 1 and Death Egg boss start branches and record their
remaining standalone replay frontiers.

SSZ presentation fixes (2026-09-30): the [Act1 matrix](../architecture/validation/levels/s3k-ssz-act1.md#ssz-presentation-fixes-2026-09-30)
tracks the seven requested local corrections and focused validation. The opening
Death Egg now uses its native skyline sprite mask, and bridge rendering covers
its full solid span through extension and local restore/replay at320/800; broad compatibility and native
whole-scene parity remain inherited gaps.

SSZ elevator hang facing: the same presentation-fix matrix now adds both incoming
facings and restored ROM-backed player drawing, retaining the existing elevator
whole-registry replay obligation.

SSZ EggRobo attachment: the presentation-fix matrix adds real moving body/child
anchors, mirrored offsets, live flame versus delayed gun Y and graph recreation
in both orientations, including immediate object-manager capture after recreation.
Fly-by scaling remains open. The [special animal launch unit](../architecture/validation/levels/s3k-ssz-act1.md#r29-native-eggrobo-animal-launch-unit--2026-10-17)
now has independent real-parent and pending-child controls for both facings and
variants, twice forced full-world recreation/replay and actual renderer arguments.
R27's78 focused cases and R28's6 exact guards pass; the original uninstrumented
Sonic cold campaign still fails at49613. No cold completion, post-fix pool lineage
or unique Animal629 parent claim follows from the component qualification.

SSZ diagonal bridge collapse: the presentation-fix matrix records four local
slope-flip × collapse-side cases, exact intact-to-fragment ROM tile composition,
full stagger delays, deleted-fragment recreation and whole-registry replay.

SSZ rotating platform presentation: the matrix adds all256 pose angles against
ROM mapping geometry, both incoming facings, and complete post/carrier rotations.

SSZ background transitions: the matrix records reproduced blank-cache frames
at320/800 and adds both mode boundaries plus future-mode restore re-render checks.


AIZ fire-reload follow-up (2026-10-03): the
[AIZ1 matrix](../architecture/validation/levels/s3k-aiz1-sonic.md#fixed-fire-reload-camera-lock--2026-10-03)
covers the fixed reload lock. The
[HCZ1 matrix](../architecture/validation/levels/s3k-hcz1-sonic.md) adds the fresh
live-load ordering obligation.


Starpost Valley Real Ruins (2026-10-10): the
[band/character route matrix](../architecture/validation/levels/starpost-realruins.md)
tracks generated native Marble/Labyrinth/Scrap Brain chamber routes, scene return,
health/faint/drowning and rewind. Broader width/donor/team/forty-chamber lifecycle
obligations remain explicit gaps; creator reachability is not native-route certification.


### LRZ/SSZ physical checkpoint products — 2026-10-14

The [Act1 LRZ matrix](../architecture/validation/levels/s3k-lrz-act1.md#physical-checkpoint-products-and-incoming-replay-2026-10-14),
[Act2 LRZ matrix](../architecture/validation/levels/s3k-lrz-act2.md#physical-checkpoint-products-and-incoming-replay-2026-10-14),
[LRZ boss matrix](../architecture/validation/levels/s3k-lrz-boss.md#physical-checkpoint-products-and-incoming-replay-2026-10-14)
and [SSZ Act1 matrix](../architecture/validation/levels/s3k-ssz-act1.md#physical-checkpoint-products-and-incoming-replay-2026-10-14)
now bind all15 authored posts to880 local physical-contact products at the five
actual viewport presets. Supported solo donor/character cases and six finite
uncapped-API roster examples verify two real deaths each, exact life accounting,
fresh load/history isolation and two full-registry45-input replay/reverse cycles
after each incoming world releases title/fade/control. The final class passes
888/0/0/0 on composed `a8c9f892e` plus its final test at12:40:30 UTC (request99024).
SSZ local saved-index1 setup remains distinct from the independent ordinary
controller-only post2 contact. Wider cold route products, native presentation,
other act obligations and overall parity qualification remain open.


### MHZ/FBZ/DEZ incoming checkpoint-world replay — 2026-10-14

Both acts' existing physical-post products now add exact life accounting and
two full-registry45-input replay/reverse cycles after EACH actual death/reload,
using the production fade owner. The [MHZ1](../architecture/validation/levels/s3k-mhz-act1.md#released-checkpoint-world-replay-follow-up-2026-10-14),
[MHZ2](../architecture/validation/levels/s3k-mhz-act2.md#released-checkpoint-world-replay-follow-up-2026-10-14),
[FBZ1](../architecture/validation/levels/s3k-fbz-act1.md#released-checkpoint-world-replay-follow-up-2026-10-14),
[FBZ2](../architecture/validation/levels/s3k-fbz-act2.md#released-checkpoint-world-replay-follow-up-2026-10-14),
[DEZ1](../architecture/validation/levels/s3k-dez-act1.md#released-checkpoint-world-replay-follow-up-2026-10-14)
and [DEZ2](../architecture/validation/levels/s3k-dez-act2.md#released-checkpoint-world-replay-follow-up-2026-10-14)
matrices record315/440/322 products respectively, all1077 passing without
failures/errors/skips on composed262e9bbb1 plus the final test changes, completed
13:13:31 UTC. Twelve independently ordered short witnesses also pass. This is
local contact/death/released-world qualification; additional
rosters/mechanics/routes and native presentation remain separate obligations.


MHZ Knuckles checkpoint follow-up (2026-10-14): source64f419a3b plus final
`TestMhzCheckpointRoutes` draft adds all nine native Knuckles physical contacts
and45 products (every authored post × five widths), all54 passing without
errors/skips in50826 at13:19:59 UTC. Together with the separate315 preceding
MHZ products, the qualified death floor is360, including two actual reloads
and incoming full-world replay after each. The mixed59-test run has two
separate Sonic-follower Bubbler identity failures and is not a passing delivery
gate. [MHZ1](../architecture/validation/levels/s3k-mhz-act1.md#knuckles-physical-checkpoint-follow-up-2026-10-14)
and [MHZ2](../architecture/validation/levels/s3k-mhz-act2.md#knuckles-physical-checkpoint-follow-up-2026-10-14)
retain further roster/mechanic/cold-route/native limits.


[Death Egg to Doomsday](../architecture/validation/levels/s3k-dez-act2.md#incoming-doomsday-and-ending-loads-16-december-2026)
now has two positioned solo routes and a [team run from Act 1](../architecture/validation/levels/s3k-dez-act1.md#team-route-into-the-ending-16-december-2026)
that reach the ending load after skipping the fresh presentation.
A [shorter jump past Chainspike](../architecture/validation/levels/s3k-dez-act2.md#team-jump-past-chainspike-17-december-2026)
keeps the original team route's stage timings at 320 pixels. The check
requires the ending to load. Other teams and wider team runs remain open.

SOZ/DDZ incoming-world follow-up (2026-10-14): the older death drivers use
one production fade owner and pending-render service. SOZ's300 solo and90
team products pass in17992 at13:36:36 UTC, zero failures/errors/skips; each
requires two actual life-loss reloads and full incoming-world replay after
both releases. Doomsday's five-preset double ring-out and five ending-load
cases pass in62555 at13:34:15 UTC; its unrelated legacy Bubbler fixture red
is retained honestly and resolved separately. [SOZ1](../architecture/validation/levels/s3k-soz-act1.md#production-checkpoint-fade-and-incoming-world-replay-2026-10-14),
[SOZ2](../architecture/validation/levels/s3k-soz-act2.md#production-checkpoint-fade-and-incoming-world-replay-2026-10-14)
and [DDZ](../architecture/validation/levels/s3k-ddz.md#single-production-fade-owner-and-released-world-replay-2026-10-14)
retain mechanic/cold-route/native and broader configuration obligations.


S3K SSZ2 ending presentation (2026-10-17): one native 320 NTSC all-Super
eyecatch checkpoint now matches the emulator's original active RGB output
exactly, with an independent GPU child-priority regression. This does not
replace the remaining terminal/cold/PAL/PCM/wide/donor obligations in the
[ending matrix](../architecture/validation/levels/s3k-ending.md#knuckles-eyecatch-native-sat-priority--2026-10-17).

Blue Sphere presentation components (2026-10-17) now cover ROM integer player
projection and main-loop-only ground shadows at 320/800 for all native
character/team modes, with typed-manager restore and two forward replays.
The [sanctuary matrix](../architecture/validation/levels/s3k-hpz-sanctuary.md#blue-sphere-presentation-components--2026-10-17)
records the bounded 106-check selection. Actual composed framebuffer, complete
stage/cold route, donor, PAL and PCM limits remain open.

Blue Sphere standalone replay entry input (2026-11-05):
`S3kSpecialStageReplayHarness` samples the original BK2 offset through the
provider's native entry-fade lifetime. The final fade poll survives the
masked-interrupt load into the first sprite pass; the comparator still starts
at its first interactive non-lag row. `TestS3kSpecialStageEntryInput` has three
native boundary controls for neutral versus Up, a carried press/P2 input, and
physical-predecessor held edges. These distinguish input lifetime without
fitting a fade duration or importing gameplay comparison values.
The existing Knuckles multibonus stage, Sonic+Tails Chaos/Super stages and
Tails Chaos/Super stages remain strict controls. Tails full-chain `ss_15` now
passes all 5,600 comparisons with zero errors, retaining the three recorded-only
`rate`/`rate_timer`/`anim_frame` warning groups and consuming its native emerald
art completions. This qualifies the selected entry-starting recordings, not
post-boot cuts, full campaigns, every special-stage route, or native pixels/audio;
character configuration and the wider coverage obligations remain separate.

HPZ saved-slot roundtrip (2026-10-17): native320 donor-off Knuckles, Tails
and Sonic+Tails now have actual title/menu saved-slot entry, gameplay HPZ
SaveGame, disk read, disposed-session title reload and released SSZ1/2
proof, plus two no-exit controls and repeated world replay. The five-case
class passes without skips. This is a declared HPZ save inlet; other
configuration and cold/presentation products remain in the
[HPZ matrix](../architecture/validation/levels/s3k-hpz-act.md#saved-slot-hpz-exits-and-title-reload--2026-10-17).

Composed native RGB follow-up (2026-10-17): the actual seven-Chaos v8 capture
reduces stage reveal+22 from1112 to330 differing pixels, confined above y58;
all pixels at y128..223 match at +0/+10/+22. The17 sampled results frames
remain exact and both state/event CSVs are byte-identical to v6. See the
completion plan's composed presentation qualification. This certifies those
sampled native320 Tails/NTSC/Limited-RAW_RGB pictures only; upper HUD/distant
object phase and the wider route/configuration/PAL/PCM obligations stay open.


Distant-sphere follow-up (2026-10-17): the actual ROM mapping table aliases
several far-depth frames. Using those bytes passes138 focused checks without
skips and reduces stage reveal+22 from330 to46 raw RGB differences; the17
sampled results frames remain exact and gameplay/event CSVs are unchanged.
The remaining far-sphere overlap/priority gap is explicit in the
[completion plan](../architecture/plans/2026-10-13-s3k-playable-completion.md#blue-sphere-distant-mapping-frames--2026-10-17).
These sampled native320 Tails/NTSC/Limited-RAW_RGB pictures do not certify
complete stage/cold routes, donor/PAL/PCM or other native configurations.


Rewind fade-publication follow-up (2026-10-17): the composed white-fade change
left a restored displayed generation held in scenes without a level upload latch.
The normal scene release now flushes that independent hold. Old-source gateway
and short latch assertions fail; corrected focused112 and complete sanctuary
entry/return matrices2006 pass without skips. The [completion plan](../architecture/plans/2026-10-13-s3k-playable-completion.md#immediate-scene-fade-publication-after-rewind--2026-10-17)
records exact commands and scope. Native RGB residuals, strict traces and
configuration/cold/PAL/PCM limits outside these products remain open.


Retained HCZ repair (2026-10-17, worker `t3-3aa3bc3c`):
[HCZ1 local contracts](../architecture/validation/levels/s3k-hcz1-sonic.md#retained-hcz-handlers-and-incoming-act-2-carrier--2026-10-17)
and [HCZ2 incoming boundary](../architecture/validation/levels/s3k-hcz2.md#retained-hcz1-to-hcz2-carrier-boundary--2026-10-17)
now bind stored targets, X-lock release, actual restore/replay and final pass4
regressions. Focused/named guards pass within their recorded scope; four external
authored-AIZ JAR cases skip in the original qualification. A later bounded
load-owner fix passes134 focused and131 named guards without skips, closes the
canonical segment8 row7126 boundary through the first segment9 row, and retains
the alternate's single26179 ring failure. Matched pre-fix dc338/866 slice spans
are mixed at the same9482 frontier; historical3738 remains unmatched. New-source
full HCZ/full canonical, the exact GLFW oracle and other products/cold routes
retain their matrix gaps; Root owns combined validation.

Blue Sphere SAT/plane follow-up (2026-10-17): the private indexed compositor
resolves the first opaque sprite pixel before Plane A priority, preserves
native cell/mapping-piece order and the original unsigned `$54` gate, and
keeps players/HUD sprites before the grid and shadows after it. The fresh
maintained v11 capture has zero raw RGB differences at all 12 original-native
stage reveal checkpoints (+0..22 by 2), replacing the prior 19..46 residuals;
all 17 results samples remain exact. Its entire state.csv and ledger.csv are
byte-identical to v10, including LRZ2 return frame 2423. The [implementation,
focused GPU/resource checks and exact capture protocol](../architecture/plans/2026-10-13-s3k-playable-completion.md#blue-sphere-sat-ownership-and-plane-a-composition--2026-10-17)
record the bounded result. This repairs the sampled overlap gap without an
accepted ROM deviation; complete timelines, other native configurations,
cold/donor/PAL/PCM and strict timing/trace products remain separate obligations.


HCZ object continuity follow-up (2026-10-25, local candidate):
[HCZ1's affected obligations](../architecture/validation/levels/s3k-hcz1-sonic.md#launcher-and-chopper-continuity-repairs--2026-10-25)
and the [HCZ2 shared-launcher regression](../architecture/validation/levels/s3k-hcz2.md#shared-hand-launcher-phase-correction--2026-10-25)
record87 focused passes, retained-state restore/replay, five clean replay
companions and the still-red continuous chain. The next real P2 difference is
shared controlled-drowning dispatch at3476; source closure still fails at70718
in HCZ2. This does not certify either act, broader products or whole-route rewind.


HCZ primary-drowning continuation (2026-10-25): 178 focused cases pass without
skips, including source-backed S1/S2/S3K motion/lifetime differences, P2 death and
manual respawn, carry release, registered rewind and all four S3K anchors. The
canonical six still has one chain assertion failure; native P2 now matches,
while source HCZ1 segment 11 first differs at rings 3832 and P1 motion at miniboss
5065. The replacement destination at input 70718 is HCZ2; this does not qualify
an HCZ2 route. See the appended HCZ1/HCZ2 matrices and existing causal audit.


HCZ retained-carrier continuation (2026-10-25): native capture retains the
camera-derived target; the corrected HCZ event owner now does too. Independent
P1/P2 old-red and registered before/pending/moving restore controls are qualified
by 110 passing local/anchor cases with no skips. The affected chain walks all
14,208 stored segment-11 rows without the former input-71601 replacement, but
still fails its required giant-ring exit (1/1F/0E/0S), with 137,113 strict
differences and first monitor/rings difference 3832 (104/94). First P1 motion
moves to 8329: a measured held-versus-logical-press error in the HCZ water-skim
handler. This is local progress, not route certification. The existing HCZ audit
records exact source, selectors, queue/execution times and excluded shared
monitor-content lifetime boundary; rings/setup timing remain outside this task.


HCZ skim follow-up and upstream hold (2026-10-25): eight independent P1/P2
held/logical/raw press and registered rewind controls fail on the old guard;
the corrected local selection passes 118/0F/0E/0S, including all four S3K anchors.
Develop then advanced to `08f0a5e78`, which already contains that guard, retained
carrier targets, boss next-pass initialization and independent monitor contents.
No post-skim chain or current-upstream route qualification is claimed. Launcher
and Chopper review corrections and complete drowning ownership still require
receiving-tree reconciliation. See the existing audit's upstream boundary;
parent owns that review, affected replays and combined smoke. This extends no
act/viewport/donor/team or whole-route rewind certification.

R3 HCZ follow-up (2026-10-17), local worker merge21327d78a with Main460:
full canonical6/1F/0E/0S reaches returned HCZ11's complete14208-row reference
window but lacks the giant-ring exit;134710 field errors split115689physics and
19021animation, first reported non-camera6674 `rings`114/0. Independent full
HCZ slice2/1F/0E/0S reproduces all4353 spans(3424physics/929animation), first9482
air and9486 animation, with Poindexter passing. These are completed strict-red
qualifications, not new product certification. Matched dc3384699/8664353 remains
mixed,3738 unmatched; alternate760's one26179 ring span is reused, not freshly
passed. Active-level title-parent/movement-latch causality and the exact GLFW
oracle remain open; no fitted delay or separate fresh-load fix was substituted.
[Commands, windows, all groups and causal limits](../architecture/audits/trace/2026-10-14-s3k-monkey-dude-sst.md#r3-current-composed-strict-qualification--2026-10-17).


R4 HCZ retained-title correction (2026-10-17): the real parent survives until
its higher-slot children stop writing the movement latch. Native reset follows
last movement→parent clear→stationary parent poll; short whole-world replay twice,
focused182 and guards131 pass. New canonical chain first reported non-camera
frontier is7134 sidekick_x0175/0176, closing6674 rings;133771 field errors remain
over the complete14208-row returned-HCZ window, with its giant-ring exit absent.
The distinct independent HCZ slice reproduces all4353 spans/first9482air and
passes Poindexter. No clean route/auxiliary/product/GLFW certification or second
fix; alternate760 reused, matched4699/4353 mixed,3738 unmatched.
[Exact native evidence, selectors, windows and limits](../architecture/audits/trace/2026-10-14-s3k-monkey-dude-sst.md#r4-retained-title-parent-and-child-movement-latch--2026-10-17).


Slot bounded publication R2 (2026-10-17, owned `t3-649fee32` over Root e8f2):
zero scalar now takes native positive scroll step; queued band rows publish only
at actual eligible VInt_DrawLevel after DMA. Short phase/token/lag/rebuild and
immutable-plane ownership controls pass; queued and published complete worlds
recreate and replay twice. Final34focused pass, unaffected73/S3K4 reused, both
canonical Slot character traces retain zero errors (1024/5259 rows). Exactly five
matched original RGB frames retain661/360/50/52/58 differing pixels; visual/native
whole-Slot certification remains open. [Exact execution and pixel limits](../architecture/validation/levels/s3k-bonus-stage-transitions.md#slot-zero-step-and-native-row-publication--2026-10-17).


Slot R4 presentation-only follow-up (2026-10-17) qualifies native inter-cell
priority with an actual-ROM GPU old-red,24 affected render cases and one fixed
five-original comparison:599/295/41/52/57 remaining pixels,137 recovered/zero
newly bad. Larger578/267 components remain unattributed; native4/engine3 HUD
bootstrap difference persists. R2 gameplay/S3K4/trace results are reused, not new
route execution. [Evidence and coverage limits](../architecture/validation/levels/s3k-bonus-stage-transitions.md#slot-native-cell-priority-r3r4--2026-10-17).


R11 HCZ2 local Full2 visibility (2026-10-17,152d07 composition): independent real
HCZBlock visible/offscreen controls show old-red3/2F→four new cases green,
including twice-forced whole-world recreation/registered-key replay; total157
focused and118 affected guards pass with no skips. Existing object capability
bypasses both native-absent render gates; shared collision/movement/API unchanged.
One final original prefix through7808 closes7807 sidekick_y and matches7808;
HCZ7809/14208 rows still has206 camera/animation errors and no non-camera physics
mismatch through that bound. First remaining animation3475; later frontier is
unmeasured. Full route/exit, independent slice, alternate, exact GLFW and broader
matrix products remain open. [Affected HCZ2 matrix](../architecture/validation/levels/s3k-hcz2.md#r11-hczblock-full2-visibility-and-whole-world-replay--2026-10-17).


R12 full composed HCZ window (2026-10-17, unchangedbef8): once existing canonical
17194 compares returnedHCZ all14208 rows,125612=107498physics+18114animation,
first non-camera8329y_speed0000/-0680, still missing giant_ring exit. Earlier six
gameplay windows complete zero-error; no onward segment/act certificate. Separate
slice witness disconfirms CPUcounter/cache ownership: wrong one-pixel camera copy
at10833 publishes offscreen and correctly yields10834counter1; upstream camera
P1/history inputs remain unqualified. No runtime edit or new focused/broad pass.
[HCZ2 current frontier and source limits](../architecture/validation/levels/s3k-hcz2.md#r12-actual-composed-full-window-frontier-and-slice-cause--2026-10-17).

R14 HCZ slice input witness (2026-10-17, unchanged0cd178d8f runtime): sole
original82EA prefix104spans/10773rows remains strictred through10835. Actual
camera-entry delayed history explains engine019A correctly; matching native
selected-history/P1/delay/forced/latch values remain unqualified. No Camera/CPU
fix, new matrix product, fullroute/exit/GLFW/native or broader certification.
[HCZ2 exact input-owner limit](../architecture/validation/levels/s3k-hcz2.md#r14-slice-camera-history-input-limit--2026-10-17).

R15 HCZ native camera input (2026-10-17): one original82EA observation through
10835 matches four native endpoint controls and60 passive instruction callbacks.
Native selected0239 vs engine023A identifies the upstream P1 history-input
question; Camera/CPU arithmetic is correct, exact earlier writer unqualified.
No engine test, route/exit, visual/GLFW or matrix breadth credit is added.
[HCZ2 observation limits](../architecture/validation/levels/s3k-hcz2.md#r15-original-native-selected-camera-input-observed--2026-10-17).


2026-10-17 presentation smoke repair R5: the AIZ2 results-wait assertion now
uses production EndSignControl/signpost/art/tally allocation and observes native
first/89/90 dispatches; no private wait seeding or removed13 compensation.
Final affected selection3511 is119/0F0E0S, including donor two-cycle world
recreation, displayed-palette controls and S3K4. Existing AIZ2 R7 route evidence
keeps its original epoch and breadth limits; no new route/trace/RGB coverage
claim. See the [AIZ2 matrix](../architecture/validation/levels/s3k-aiz2.md#presentation-smoke-repair-r5--2026-10-17).


HCZ returned-route skim owner candidate (2026-10-17): the [HCZ1 matrix](../architecture/validation/levels/s3k-hcz1-sonic.md#returned-hcz8329-skim-logical-input--2026-10-17-candidate)
records independent logical-press controls (old-red2/2F,focused80/0F,authority25/0F)
and twice-restored registered-world owner-phase replay. OriginalAD40 postrow
prefix confirms8329 no false jump and native8330 velocity; its overall diagnostic
still fails an unsupported zero-animation expectation on195 errors already
recorded in bounded R10/R11 evidence (no full-vector identity proof). Required
maintained canonical49197 remains1/1F: HCZ11 completes14208 with26153 errors,first
non-camera8717 sidekick_air1/0, then crosses the giant-ring/special-stage return
and loses hcz_3 ownership at BK2cursor88306. No cold/whole-route, viewport/donor
or native presentation row is newly certified; remaining obligations stay open.


### DEZ final native resident terrain / scene clear — 2026-10-17

[Final-boss matrix](../architecture/validation/levels/s3k-dez-final-boss.md#native-final-scene-terrain-residency-and-screeninit-clear--2026-10-17)
records the source-bound122focused,5exactguards and unchanged7route cases, all
with zero skips. Native continuation retains actual known128/16 ROM writes with
final collision bank; first production ScreenInit clears FF80F8..FF8FFF once,
with two forced world replays before all tail assertions. Prior five route deaths
no longer reproduced in that source epoch. Cold and native-continuation entry
also cover the four installed row aliases, cross-layer edits and full-world
restore. Whole-route native descriptors/pixels/clocks, additional supported
products/lifecycle and the separate cold campaign remain open.


### Local ship and launcher presentation corrections — 2026-10-20

The [HCZ2 ship component](../architecture/validation/levels/s3k-hcz2.md#native-ship-escape-component--2026-10-20)
has nine native frame/rise/countdown cases plus ten boss/bucket/graph controls
passing. Head state, linkage, flame and independent lifetime remain separate.
The [DEZ1 launcher art](../architecture/validation/levels/s3k-dez-act1.md#native-player-launcher-art-publication--2026-10-20)
has four passing ROM/plan/fresh-provider checks, unchanged FBZ control and a
negative DEZ2 resource profile. Neither certifies native physical presentation
or a complete route.

A separate ICZ1 authoring episode physically activates post1, retains44rings
at contact, loses rings through ordinary hurt at input1780, then reaches the
2400-new-input cap alive with3lives and no lower-platform contact. It adds no
natural death/reload obligation: no maintained physical-checkpoint lifecycle
test or successful lethal route was authored from that result.


The [inline HCZ Eggman head state](../architecture/validation/levels/s3k-hcz2.md#inline-eggman-head-state--2026-10-20)
is now locally qualified: INIT/raw timer/cursor/stored hurt mapping/END latch
and recreated forward vectors, with all26 HCZ checks passing. Actual allocated
head linkage/lifetime and native physical/pixel presentation remain open.
The [short ICZ post1 approach observation](../architecture/validation/levels/s3k-icz-act1.md#short-post-1-approach-observation--2026-10-20)
finds collapsing-platform contact loss after10 Left inputs following actual
hurt recovery. Left is confirmed; reversal, death/reload and a gameplay defect
are not established. The stale EggRobo frozen-swing claim is disconfirmed in
inherited WIP by source audit and two passing initial-fraction cases; full-cycle
and natural paired-route coverage remain separate.


ICZ post1 route authoring (2026-10-20): the [left-charge episode](../architecture/validation/levels/s3k-icz-act1.md#left-charge-departure-and-airborne-approach--2026-10-20)
passes its one focused case and crosses the approach X gate after107 ordinary
added inputs. P1 remains airborne, alive with zero rings and post1 intact.
Earlier support loss is consistent with walking off its west edge; collapse
expiry is not proved. First landing/contact and natural checkpoint
death/reload/rewind remain open.


### Managed HCZ graph and world clear boundary — 2026-10-20

The [managed HCZ Ship/Head/Flame graph](../architecture/validation/levels/s3k-hcz2.md#managed-robotnik-ship-head-and-flame--2026-10-20)
has40 passing component/identity/draw/allocation/recreation cases within227
focused tests. This supersedes the allocated Head/Flame/lifetime gap above;
Knuckles art, ship explosion, natural fight/route and native pixels remain open.

The same run passes19 native world-clear/restore cases,30 unchanged physical
queue/header-bank leaves and selected loader/registry/authority/reference
controls. Fresh stock S3K load clears world-owned DATA channels once before
RNG/DMA/title; nonclear profiles retain them. Stable world ownership, mixed
channel refusal before mutation, nested/reentrant authority revocation and two
restore/forward cycles are covered. Ordinary current physical RAM writers,
display-list producers, SAT and rendering are not integrated by this boundary.

The [ICZ landing episode](../architecture/validation/levels/s3k-icz-act1.md#charged-approach-landing-and-bounded-return--2026-10-20)
reaches actual ground after4 Right inputs and a90-input return cap before lower
platform contact. Natural checkpoint death/reload/rewind remains open.
No broad smoke or integrated delivery is claimed.


### Knuckles presentation, explosion ownership and ICZ contact — 2026-10-20

The [HCZ2 follow-up](../architecture/validation/levels/s3k-hcz2.md#knuckles-head-art-and-ship-owned-explosions--2026-10-20)
passes8 maintained Knuckles-art and10 managed subtype4 explosion cases within
candidate-8's158T/1F/0E/0S. Its sole graph slot-probe fixture failure is corrected;
all4 graph cases pass in candidate-9. Runtime is unchanged between runs.
This qualifies those component/resource/identity/RNG/replay paths, not native
pixel/timing parity, natural fight or the retained boss/results/geyser handoff.

The [ICZ episode](../architecture/validation/levels/s3k-icz-act1.md#confirmed-lower-platform-contact--2026-10-20)
explicitly configures native320 solo Sonic, donor off, and reaches exact managed
lower-piece standing contact at1988 after208 added ordinary inputs. This is not
Knuckles route coverage. It retains1ring/3lives/post1, so ride/hazard travel and natural
death/reload/rewind still need separate evidence. The subtype0 platform is a
circular swing/reset owner; no falling-platform route is inferred.

### Jet lifecycle, physical lower-platform excursion and open HCZ world checks — 2026-10-20

The [SSZ Jet follow-up](../architecture/validation/levels/s3k-ssz-act1.md#jet-allocation-and-own-dispatch-lifecycle--2026-10-20)
passes12 new dispatch/allocation/exact-ID recreation cases and33 existing EggRobo
controls. The [solo-Sonic ICZ episode](../architecture/validation/levels/s3k-icz-act1.md#sampled-lower-platform-rise-and-return--2026-10-20)
now retains actual lower-piece riding through8 braking and32 neutral inputs to
the first sampled rise-to-return boundary; maintained full-world extraction is
still unvalidated. Neither observation transfers to a Knuckles physical route.

Candidate10 overall is239T/3F/0E/0S. Six new HCZ terminal components pass, while
[all three new terminal world checks](../architecture/validation/levels/s3k-hcz2.md#retained-terminal-candidate-and-open-world-failures--2026-10-20)
fail at parallax restoration, geyser lifetime or slot restoration. These remain
open; no broad smoke, complete-route or integrated-delivery claim follows.

### Resync, child standing bits and Gun dispatch — 2026-10-20

Candidate13 completes240T/1F/0E/0S with no skips. All9
[HCZ terminal cases](../architecture/validation/levels/s3k-hcz2.md#terminal-full-world-forward-replay--2026-10-20)
now pass unchanged complete-world forward comparisons. The maintained
[solo-Sonic ICZ lower-piece episode](../architecture/validation/levels/s3k-icz-act1.md#maintained-physical-lower-piece-replay--2026-10-20)
passes real-input contact/ride and two fresh world replays at each spot.
The [SSZ Gun follow-up](../architecture/validation/levels/s3k-ssz-act1.md#gun-dispatch-and-deferred-retirement--2026-10-20)
adds19 passing cases to45 passing Jet/presentation/clock/placed controls.

The sole current failure is a new synthetic multipart-contact fixture that
never establishes its first ride. Candidate12 was compiler-only and is not
counted as a test run. Native routes/pixels, Knuckles physical ICZ travel,
natural terminal fights and the separately listed SSZ omissions remain open.
The final combined change-based smoke and integration have not run.

### Shot lifetime and independent child-contact closure — 2026-10-20

Candidate14 passes187T/0F/0E/0S across17 focused classes, including22 new
[Shot lifetime cases](../architecture/validation/levels/s3k-ssz-act1.md#charging-shot-parent-lifetime--2026-10-20),
64 affected SSZ controls and all eight corrected solid-contact tests.
The former synthetic landing failure is closed by the normal first object-pass
snapshot, with geometry/assertions intact. The maintained
[ICZ physical replay](../architecture/validation/levels/s3k-icz-act1.md#maintained-physical-lower-piece-replay--2026-10-20)
and HCZ terminal qualification remain at their unchanged Candidate13 epoch.

The owned ICZ discovery source is accounted and removed; its successful real
inputs, failed approaches and useful lessons remain in existing maintained
coverage/docs. Natural SSZ route contact, generic unload/physical slot reuse,
copied priority/flip/aim/swing, ordinary physical display-bank integration,
combined smoke and integrated delivery remain open.

### EggRobo priority copy validation — 2026-10-20

Candidate15 passes193T/0F/0E/0S across17 focused classes:14 new
[art-priority cases](../architecture/validation/levels/s3k-ssz-act1.md#art-priority-copied-at-allocation--2026-10-20),
86 affected SSZ controls and the selected reference/schema/dynamic/API/S3K
loading regressions. Actual write timing, allocation copies, CPU tile/mask/SAT
collector output, immutable publication and fresh full-world replay are covered
within declared component inlets. The unchanged solid-contact fixture retains
Candidate14's eight-case pass; HCZ terminal and maintained ICZ physical replay
retain Candidate13 qualification.

Natural SSZ selected touch/route, scaled fly-by art, aiming, vertical-flip
carriers, full swing breadth, generic unload and ordinary physical display
production remain open. The stock placement scan supplies only flags0/1 for
26 EggRobos. Source audits and green focused checks do not certify the missing
shared RAM/queue/SAT or shared scaled-art DMA producer paths. Combined smoke,
foreign upstream reconciliation and integrated delivery are still pending.

### EggRobo signed word aim validation — 2026-10-20

Candidate16 passes203T/0F/0E/0S across17 focused classes. The existing
[Presentation class now has20 cases](../architecture/validation/levels/s3k-ssz-act1.md#signed-word-aiming-validation--2026-10-20):
signed WORD equality/wrap boundaries, both initial H flags, reached right-to-tie
body/Gun output, inclusive Y gate and two fresh full-world replay cycles at two
boundaries. All14 copied-priority cases and the affected dispatch/lifetime/clock,
identity/schema/API and mandatory S3K loading controls pass in the same source
epoch. No skips occurred.

The scoped aim obligation is closed within these component inlets. Scaled
fly-by art and shared DMA/pattern publication, natural route/touch coverage,
vertical flip, broader swing and ordinary physical display production remain
open. Existing complete-run bootstrap imports comparison-derived initial
gameplay values/clocks, so its historical results are not production-entry
route proof. The original power-on movie still contains the omitted title
input prelude; an input-only production inlet remains to be established.

### EggRobo vertical-facing component validation — 2026-10-20

The [SSZ vertical-facing correction](../architecture/validation/levels/s3k-ssz-act1.md#vertical-facing-and-child-y-offsets--2026-10-20)
passes32 new cases and all203 C16 controls in one affected18-class run:
235T/0F/0E/0S, with no skips. Body preserves initial placement V; Gun mirrors
signed DY after delayed/live selection and Jet uses live Y. Birth/INIT, local
cooldown/retirement latches and Shot's unchanged H-only/-4 contract are covered.
Original mapping-based CPU/SAT replay tiles and two fresh whole-world cycles
at seven boundaries retain exact family IDs, the remaining namespace, complete
registered keys and immutable frames. Pairing, public flags0/1/2/3 and manual
own-routine calls remain explicit component inlets.

This closes only the scoped V carrier/offset obligation. Stock SSZ1's26
placements have flags0/1 and SSZ2 has none; component flags2/3 are not natural
stock-route evidence. Broader swing, natural route/touch, generic unloading,
physical slot reuse, scaled fly-by/shared DMA, ordinary physical display
production and native pixels remain open. Root owns independent review,
delivery-wide smoke/guards, integration and publication; this worker ran none
of those lanes. See the [plan record](../architecture/plans/2026-10-13-s3k-playable-completion.md#isolated-eggrobo-vertical-facing-correction--2026-10-20).


### EggRobo literal swing and pause/history coverage — 2026-10-20

The [SSZ matrix](../architecture/validation/levels/s3k-ssz-act1.md#literal-eggrobo-swing-and-paused-history--2026-10-20)
adds12 bounded cases to the existing32 vertical-facing cases:20 literal hover
waypoints through128 for flags0/1/2/3, post-movement9/8 arming,95→0→FFFF
cooldown with frozen motion/history and two-dispatch resume, Gun delayed/live
versus Jet live anchors, and fixed H-only/-4 Shot operands. Unarmed63 and
armed63/cooldown0 are the only added snapshot spots. Equal-XY opposite-V
families run two destructive fresh complete-world cycles with exact IDs,
remaining namespace, immutable frames and four forward registered-key worlds.

This closes the specified literal full-cycle/pause/history component gap.
Declared pairing/manual dispatch/public flags and poses remain component
inlets; natural BK2 route/clock, stock V placement, route/touch coverage,
generic unloading/physical SST reuse, scaled fly-by/shared DMA, ordinary
physical display production and native pixels remain open. See the
[plan record](../architecture/plans/2026-10-13-s3k-playable-completion.md#literal-eggrobo-full-cycle-and-paused-history--2026-10-20)
for focused qualification; no production behavior or release note changes.

The one five-whole-class focused run passes110T/0F/0E/0S, including all44
VerticalFlip cases. Original reports and source fingerprint were inspected;
Java25.0.4.1/surfaceless EGL/original ROM paths are verified. No retry or broad
run was made; Root's delivery-wide validation remains independent.


CNZ2 → ICZ1 direct cold Knuckles edge (2026-10-21): the
[CNZ2 matrix](../architecture/validation/levels/s3k-cnz-act2.md#maintained-cold-knuckles-completion-edge-r6--2026-10-21)
and [ICZ1 matrix](../architecture/validation/levels/s3k-icz-act1.md#maintained-direct-cold-cnz2-knuckles-arrival-edge-r6--2026-10-21)
now record native320/off solo Knuckles ordinary entry through real capsule/results,
teleporter/load and released supported arrival. Two fresh ordinary7,164-input JVM
replays agree. The new narrow class passed2T/0F/0E/0S, including independent
input-only data inverse and21 complete60-key45-input windows replayed twice,
with actual nonempty source-history retirement and fresh-world isolation.
Normal drawing, actual roster/focus/control/lives/endfloor are checked. Earlier
prefix damage is allowed and observed;162 hurt-state samples are not a hit count.
Full CNZ/ICZ act, other roster/donor/width, checkpoint/respawn, campaign/boss,
native clock/PC/pixel and hardware boot obligations remain open. This local result
awaits Root source/data review and composed qualification; no integration is claimed.


CNZ/ICZ Root composition (2026-10-21): source/data review and one six-class
shared-JVM check now pass31T/0F/0E/0S at `7fbcfbd8a`, including the cold7164-input
Knuckles handoff and the five affected ICZ classes. The earlier pending composed
qualification is closed only for this direct320/off/solo edge and its components.
Full-act, breadth, native and other route failures remain open; Main is unmerged
and the complete original smoke selection remains red. See the
[Root evidence and limits](../architecture/plans/2026-10-13-s3k-playable-completion.md#root-icz-cnz-composition-and-smoke-disposition-2026-10-21).

MHZ current-source follow-up (2026-10-22): Root composed native glide correction
`c4c66c1a0` passes433 affected-owner tests across16 classes, with0 failures/errors/skips.
The exact maintained Knuckles Act2-to-FBZ case remains1T/1F/0E/0S at death37752;
no route data or predicate was changed. Matching the author's diagnostic death
index does not prove identical input/trajectory; the two products first differ
at35020. Older milestone passes above retain their tested epochs, while current
route qualification, bounded baseline/current attribution and combined smoke stay
open. See the [MHZ2 current record](../architecture/validation/levels/s3k-mhz-act2.md#root-native-glide-composition--2026-10-22).

S1 LZ2/LZ3 pre-object water-clock follow-up (2026-10-22): seven independent
production-frame checks cover the 64-tick suction gate, rollover, lag and
registry restore/forward; the existing three clock/logical-pad checks and
both alternate-BK2 complete-run LZ2/LZ3 controls pass without skips. The
[lane audit](../architecture/audits/2026-10-22-s1-chain-gap-closure.md) records
LZ2's emerald-route 10→0 errors and LZ3's 10,212→three queue-only differences.
Full-route timing, viewport/donor/team breadth and complete stock act matrices
remain inherited gaps; these contracts do not certify either whole act.

S1 native object-lifetime follow-up (2026-10-22): a real folded staircase now
checks lower-hole/own-slot reuse, forward execution, deferred child release
before final cleanup, and destructive restore in both manager loops. Bomb fuse
conversion retains native fractions/status and first-pass movement under full
and partial slot pressure; manual and timeout pole release replay after restore.
All 23 focused cases and the original-BK2 SLZ1/2/3 controls pass without skips;
emerald SLZ1 becomes exact in the continuous chain. [Evidence and limits](../architecture/audits/2026-10-22-s1-chain-gap-closure.md#native-sst-retirement-and-bomb-conversion)
include remaining native Bomb display-queue/initialization, SLZ3 boss boundary,
SYZ3 camera and later campaign frontiers. These checks do not replace complete
act/viewport/donor/character matrices or certify a green continuous route.


S1 grounded-roll camera follow-up (2026-10-22): 21 independent cases cover
retail S1 held bias 50/80, S2/S3K recentering, roll-stop dispatch, air resumption
and destructive restore. Existing rolling/camera tests, original SLZ/SYZ movie
controls, 60 selected S3K cases and 54 affected guards pass without skips. SYZ3's
continuous emerald segment now compares exactly. Fresh Bomb fragment animation
also preserves native cleared-frame initialization and replays after forced
recreation. [Exact selection and limitations](../architecture/audits/2026-10-22-s1-chain-gap-closure.md#retail-grounded-roll-camera-and-fresh-fragment-animation)
retain the remaining PLC, later-route, queue and API pin obligations; this does
not certify a complete act matrix or complete emerald chain.


The [Death Egg defeat](../architecture/validation/levels/s3k-dez-act1.md#chainspike-slots-after-defeat-2026-12-17)
and [range exit](../architecture/validation/levels/s3k-dez-act2.md#chainspike-at-the-range-boundary-2026-12-17)
checks distinguish active contact, pending deletion and an empty slot
across destructive rewind. The collision list check covers waiting enemies
and the retiring mace.

The [Act 1 Chainspike return](../architecture/validation/levels/s3k-dez-act1.md#chainspike-rebound-on-extension-and-return-2026-12-16)
matches cartridge movement, collision bytes and frames on five input
controls. The [Act 2 upper spike](../architecture/validation/levels/s3k-dez-act2.md#upper-chainspike-return-2026-12-16)
covers the mirrored hit sequence on a positioned conveyor approach.

### DEZ native tube/Chainspike component follow-up — 2026-10-23

The [DEZ2 matrix](../architecture/validation/levels/s3k-dez-act2.md#native-tube-ownership-and-chainspike-probe-correction--2026-10-23)
records a bounded successor to frozen `659b02c98`: a gravity-tube owner-transfer guard,
native pre-resize centre correction, distinct horizontal/vertical mount-helper
order, and Chainspike's zero floor-probe radius separate from its 128-pixel
render bound. Short native Sonic 320/off tests add destructive owner/child
recreation and forward replay. The original four checks are observed red on
unchanged runtime; helper-order and reverse-gravity controls are final-only.
Final focused validation passes 99/99 with 0 failures/errors/skips; fresh owning
guards pass 51/52 with one inherited lifecycle source-ratchet failure (586 raw
destruction calls against budget 582), no errors/skips. A matched static audit
against frozen `659b02c98` finds identical offending source; baseline JUnit was not
rerun. Native P2 dirty-d6/status aliasing in the FixBugs=0 vertical dispatch
remains unmodelled by independent RiderState entries; no whole two-player tube
fidelity or FixBugs=1 adoption is claimed. No long route,
broad smoke, native capture, rendering or new act/character/roster/donor/width
certification is claimed; inherited matrix obligations remain open.


HCZ receiving qualification (2026-10-26): merge `b3374a56c` preserves exact
upstream08 and qualifies 297 unique focused cases without skips. Canonical six
is 6/1F/0E/0S; five companions pass. Segment11 now crosses its giant-ring
boundary, with no non-camera physics error and bounded residual 11 camera /
51 animation errors. Segment13 and the later SS7 result boundary remain open.
Jawz's independent waiting/initialization collision correction qualifies 69
local/anchor cases without skips; it is not attributed to the row442 P2 hurt.
Original ROM placement identifies that source as Turbo Spiker `$96`, a separate
local HCZ owner. Independent review also reproduces stale raw ABC during primary
drowning (9 failures in 10 new controls), with logical/CPU bypass retained;
its correction remains separate. See the existing HCZ audit for commands,
fingerprints, queue/execution times, corrected fixture errors and limits.


Primary-drowning raw-input review correction (2026-10-26): ten production
player→captured-bar controls reproduce nine old-source assertion failures and
one existing P1-scripted pass. The correction refreshes the selected physical
pad before primary dispatch, without logical publication or AI. All ten cases
now pass, including P1/P2 release/break with registered restore/forward, stale
and held edges, forced logical input and independent scripted controllers.
Finished affected selection is 186/0F/0E/0S with all four S3K anchors and actual
API signatures unchanged. Exact source/command/timing is in the existing HCZ
audit. The original segment11 continuity remains crossed; final affected replay
will also include the separately identified Turbo Spiker placeholder owner.


Turbo Spiker continuation (2026-10-26): original HCZ2 ROM placement `$1E7056`
identifies the row442 source as object `$96`. Its inherited `$1A` body collision
was exposed before native initialization. Three independent old-red controls
fail without errors/skips, including actual vulnerable-P2 production touch and
registered fresh body/shell phase restore. The existing initialized-state gate
now qualifies 81 local/API/anchor cases with zero skips, preserving shell and
shared touch owners. Final affected chain results follow in the existing audit;
this local qualification adds no viewport/donor/team or full-route claim.


Final local HCZ receiving result (2026-10-26, runtime `0d7c25c68`): the exact
affected chain is 1/1F/0E/0S. Segment11 completes 14,208 stored rows and crosses
its required giant-ring exit with no non-camera physics error; residuals are
11 camera / 51 animation errors, 59 lag rows, zero bootstrap errors. This
qualifies the requested production continuity, not a zero-difference trace or
act-wide breadth. Turbo Spiker's row442 P2 hurt is gone: segment13 first
non-camera state now differs at2147 P1 Y `$04DA/$04DE`; its 4,145 differences
split 3,795 physics / 350 animation (7 lag, zero bootstrap), and it enters SS7.
The terminal outside-HCZ boundary remains SS7 results at movie cursor97208;
its cause is unproven and no timing/loader/comparator owner was changed.
The existing audit records exact command/fingerprint, 58.066-second Maven /
58.751-second wrapper timing with zero queue wait, separate receiving297,
Jawz69, raw186 and Turbo81 focused qualifications, all zero-skip, and remaining
fan/SS7 questions. Parent retains final review, combined smoke and delivery.


Jawz final-delta qualification (2026-10-26): initialized collision attributes
and previous-list publication are now checked separately through real P1/P2
player→object order. Three old-red cases fail at the expected early property;
corrected Jawz10 plus unchanged list/rewind12 and four-anchor60 coverage qualify
82 distinct physical cases across one score-service fixture repair, zero skips.
Destructive registered recreation covers both initialized-but-unpublished and
first-published phases twice. This refines the existing HCZ2 object obligation;
viewport, donor, team and full-act gaps remain inherited. See [Jawz final-delta evidence](../architecture/audits/trace/2026-10-14-s3k-monkey-dude-sst.md#jawz-final-delta-publication-phase-2026-10-26).


Post-223 DEZ boss admission (2026-10-26): the [two act matrices](../architecture/validation/levels/s3k-dez-act1.md#typed-boss-admission-and-deferred-initialization-2026-10-26)
record the bounded `$A6/$A7` creation/discovery and typed-runtime wait controls.
Whole encounter owners retain their allocation, defeat, handoff and graph replay
coverage. The same-movie cold DEZ1 inlet remains open; this changes no route
frontier or native acceptance claim.


Post-223 SSZ crumble first row (2026-10-26): the [act-1 component increment](../architecture/validation/levels/s3k-ssz-act1.md#first-crumble-row-and-carried-render-lifetime-2026-10-26)
adds2 passing320/800 checks for native first-row allocation and carried render
lifetime, with no production change. This preserves a useful old-draft stimulus;
continuous launch and native/pixel acceptance remain separate.


HCZ fan pulse continuation (2026-10-29, local candidate): the
[HCZ2 matrix](../architecture/validation/levels/s3k-hcz2.md#fan-initialization-and-repeated-pulses--2026-10-29)
records independent initialization/repeated-pulse restore controls, 76 passing
focused cases without skips and the strict returned-HCZ2 physics frontier
moving from row 2147 to 2500. The same original continuous route still stops
at SS7 results; alternate product breadth, native pixel and complete-act
obligations remain open.

HCZ platform/fan dispatch continuation (2026-10-29, local candidate over
`b0dbd4825`): the [HCZ2 matrix](../architecture/validation/levels/s3k-hcz2.md#platform-allocation-and-native-dispatch--2026-10-29)
adds original-slot solid ownership, real saturated-allocation retry and
fresh-recreation witnesses, plus an exact latch threshold separated from a
later fan's lift. Five corrected allocation/graph cases pass without skips;
the unchanged runtime also passes 13 fan cases and four facing guards.
The causal audit distinguishes the proven reversed-slot frontier from the
unobserved stale rejected-handle risk and separate spin-down effects omission.
No whole-act, expanded configuration, native pixel or campaign certification
is implied by those 22 distinct focused checks.

Final HCZ object result (same candidate): source-owned fan/platform dispatch and
column side-stop declarations close segment-13 non-camera physics through all
5,393 stored rows (zero physics / 182 animation differences). Six new column
contact/restore cases plus 13 existing column cases pass without skips. The
separate alternate movie's complete 4,354 error-span list matches fresh
`b0dbd4825`; its strict first error remains row 9482 `air`. Segment 11 is unchanged
at 11 camera physics / 51 animation differences. SS7 results still stops at
cursor 97208, with native results-phase evidence and shared handoff ownership
unresolved. The [final audit](../architecture/audits/2026-10-29-s3k-campaign-terminal-certification.md#final-local-qualification-and-handoff)
records all commands, exact source fingerprint, failures/skips and timings.
This adds no outgoing, whole-act, expanded configuration or campaign claim.

Knuckles AIZ1 first-return pose (2026-10-29, bounded local repair): the
[ROM decision and qualification record](../architecture/audits/trace/2026-10-29-knuckles-return-animation.md)
proves grounded Duck precedes terrain detachment. Two independent old-reds
become green, with neutral/no-ground-dispatch controls and a native 320px Knuckles
component using real ROM collision/animation plus two whole-registry
restore/forward cycles. The 170-case focused selection has zero failures/errors/
skips. The original continuous chain now first differs at returned row 446,
X `$2026/$201B`; ownership still fails at cursor 12011. This adds a short detach-edge
obligation only: Knuckles route/matrix breadth, viewport/donor/team products,
load-boundary rewind, pixels and later vine/chain parity remain inherited gaps.


Shared ground-owner follow-up (2026-10-29, bounded component qualification):
the [native decision and final result](../architecture/audits/trace/2026-10-29-knuckles-return-animation.md#final-focused-qualification-and-remaining-frontiers)
close Up and simultaneous-input ownership across eight native/KiS2/donor
profiles. Neutral, Up, Down, simultaneous, forced/object-control, move-lock,
held-horizontal and steep-wall no-write witnesses include applicable neutral
air continuation and explicit fresh-player registered restore/replay. All 390
focused cases pass with zero skips. Original S1/S2/S3K movie checks are clean;
KiS2's matched bootstrap/animation frontier and the Knuckles return's row-446
vine / cursor-12011 ownership frontiers remain. These solo 320px first-act
components extend the detach-edge controls only; whole-act, team, full donor,
load-boundary and native pixel obligations remain open.
DEZ1 lift-pad landing follow-up (2026-10-29): the
[act matrix](../architecture/validation/levels/s3k-dez-act1.md#lift-pad-new-landing-boundary--2026-10-29)
adds the original-movie zero-overlap decision, independent bounded contact cases
and the existing allocation/graph-recreation obligations. Complete-act, expanded
character/team/donor/viewport and campaign certification gaps remain open;
qualification results and limits belong to its linked frontier entry.


DEZ1 lift continued-ride follow-up (2026-10-30): the
[act matrix](../architecture/validation/levels/s3k-dez-act1.md#lift-pad-continued-ride-release--2026-10-30)
adds real P1/P2 landing and walk-off dispatch, held/released latch restoration,
and destructive pad/arm recreation with forward replay. Original-input cold
observation remains bounded; whole-act, native-cause, donor, wider viewport and
expanded roster obligations are not inferred from this local contract.


DEZ1 conveyor ownership follow-up (2026-10-30): the
[act matrix](../architecture/validation/levels/s3k-dez-act1.md#conveyor-moving-standing-bit-ownership--2026-10-30)
adds native jump/solid checkpoints, real P1/P2 moving-latch ownership,
replacement-slot isolation and destructive recreation with forward replay.
The strict original-input prefix ends at 3280; expanded configuration, whole-act,
pixel/audio and campaign qualification remain separate obligations.

DEZ1 floor-launcher landing follow-up (2026-10-30): the
[act matrix](../architecture/validation/levels/s3k-dez-act1.md#floor-launcher-exact-landing-boundary--2026-10-30)
adds the original-input zero-distance decision and real P1/P2 contact controls,
rejected/held destructive recreation, bounded launch/return replay and
replacement-slot isolation. The asserted original-input prefix is 5520 rows;
whole-act, expanded configuration, pixel/audio and campaign obligations remain
open. The linked frontier records completed checks and their precise limits.


DEZ staircase standing-bit follow-up (2026-10-30): the
[act matrix](../architecture/validation/levels/s3k-dez-act1.md#staircase-moving-standing-bit-ownership--2026-10-30)
and [Act 2 binding](../architecture/validation/levels/s3k-dez-act2.md#staircase-airborne-standing-ownership--2026-10-30)
add the native airborne-standing decision, real P1/P2 moving parent/child
checkpoints, forced family recreation and slot/replacement isolation, alongside
the existing allocation/placed-replay checks. The asserted original-input prefix
is 6810 rows; completed qualification and the bounded continuation's remaining
frontier are recorded in its linked evidence. Whole-act, expanded configuration,
pixel/audio and campaign obligations remain open.


DEZ conveyor walk-off follow-up (2026-10-30): the
[Act 1 binding](../architecture/validation/levels/s3k-dez-act1.md#conveyor-walk-off-standing-bit-retirement--2026-10-30)
and [Act 2 maintenance binding](../architecture/validation/levels/s3k-dez-act2.md#conveyor-walk-off-standing-bit-ownership--2026-10-30)
record per-player full-solid walk-off retirement, in-bounds controlled-latch
controls, exact-slot recreation/replacement and forward replay. Original-input
assertion coverage extends to 8770 rows; completed qualification and the next
bounded frontier are in the linked evidence. Whole-act native matching and
expanded configuration, pixel/audio and campaign obligations remain open.

DEZ puzzle allocation follow-up (2026-10-30): the
[Act1 binding](../architecture/validation/levels/s3k-dez-act1.md#puzzle-display-child-slot-and-bumper-order--2026-10-30)
adds after-parent display-child occupancy, one-time allocation, placed-owner
unload and destructive rewind/replay obligations. Original-input floor/bumper
comparison extends to13733 rows. The linked frontier retains exact completed
checks and provenance; broader companion/configuration/whole-act qualification
and resource-exhaustion/pixel/audio limits remain open.


DEZ post-turbine continuation (2026-10-30): the
[Act1 binding](../architecture/validation/levels/s3k-dez-act1.md#post-turbine-original-input-frontier--2026-10-30)
adds a strict14316-row original-input prefix and records the earlier companion
control/flight-state frontier behind the next launcher disagreement. This is
bounded observation with unchanged runtime owners. Shared-owner work, full P2,
Act1/Act2 completion and the inherited configuration/lifecycle/pixel/audio
obligations remain open; the linked frontier owns exact completed checks.


Shared Tails dispatch follow-up (2026-10-30): the
[Act1 binding](../architecture/validation/levels/s3k-dez-act1.md#shared-tails-suppressed-dispatch--2026-10-30)
adds a14106-row main+companion prefix and short main-Tails/CPU-Tails controlling-room
destructive recreation/release continuations. Companion comparison advances beyond
the corrected suppressed-flight boundary, then differs in X/ground speed at14106;
main Y/cameraY still first differs at14316. Both remain open, with lead-owned smoke
pending and the inherited whole-route/configuration/lifecycle/pixel/audio gaps
unchanged. This implementation leaf performs no integration.


DEZ tube animation word (2026-10-30): the
[Act1 binding](../architecture/validation/levels/s3k-dez-act1.md#gravity-tube-animation-word-and-launcher-continuation--2026-10-30)
adds native-slot component coverage for the animation word, deferred push clear,
non-writing controls and destructive recreation on both sides of the pending
write/consume boundary. The local correction removes the measured14106/14316
companion/launcher frontiers. The bounded observer matches P2 through14501 and
main through14520; P2's14502 marker difference remains open. Existing compare
gates, full-act/Act2 admission, configuration breadth and pixel/audio obligations
are unchanged. No integration or broad smoke is claimed by this leaf.


DEZ tube live interact word (2026-10-30): the
[Act1 binding](../architecture/validation/levels/s3k-dez-act1.md#gravity-tube-live-interact-word--2026-10-30)
adds six independent native320 component cases for both tube bodies, executing
CPU latch establishment, changed/same-word and visible/offscreen branches, slot
retirement and destructive recreation/replay before/after mount. A new cold
original-input gate compares13+10 fields through14520 without changing earlier
prefix bounds. The [native owner record](trace-frontier-log.md#2026-10-30--dez-gravity-tube-live-interact-word-at-p2-row-14502)
keeps observed outcomes and inherited route, configuration, presentation and
Act2 gaps explicit. No whole-act/campaign or broad-smoke qualification is claimed.

DEZ original-input second staircase (2026-10-30): the
[Act1 binding](../architecture/validation/levels/s3k-dez-act1.md#original-input-second-staircase-and-ring-frontier--2026-10-30)
retains a fresh native320 Sonic+CPU Tails13+10-field prefix through16215. At16216
the main ring count first differs; the diagnostic15+10-field observation otherwise
matches through16236. The shared ring owner is handed back without runtime or
fixture-gate changes. Act2 row18670, whole-route rewind, configuration breadth and
presentation/whole-act/campaign obligations remain open.

MGZ2 to CNZ1 carry handoff (2026-11-01): the
[MGZ2 matrix](../architecture/validation/levels/s3k-mgz-act2.md#mgz2-to-cnz1-carry-handoff-regression-2026-11-01)
and [CNZ1 matrix](../architecture/validation/levels/s3k-cnz-act1.md#mgz2-to-cnz1-carry-handoff-regression-2026-11-01)
record the solo/configured-Tails rescue-to-entry regression and its bounded
pickup, landing, control-release and destination replay scope. Automatic
exit-route composition, donor/viewport breadth and cross-load rewind remain open.

Native sprite producer maintenance (2026-11-01): ordinary mapping submission
now reserves zero-X for explicit masks. End-of-act tally drawing applies native
whole-element and mapping-piece culling before admission. The local regressions
and remaining scene/route limits are recorded in the
[AIZ1 maintenance matrix](../architecture/validation/levels/s3k-aiz1-sonic.md#native-sprite-producer-maintenance-2026-11-01).

ICZ2 sprite submission maintenance (2026-11-02): the
[act2 matrix](../architecture/validation/levels/s3k-icz-act2.md#native-sprite-submission-maintenance-2026-11-02)
records the actual cold controller replay, matched before/after samples, native
whole-object and multi-draw culling corrections, and the permanent raw-table
budget regression. This is a partial route witness with inherited breadth gaps;
the longer strict-red act1 replay does not certify ICZ2.

ICZ1 miniboss attack/destruction follow-up (2026-11-01): the
[bounded obligation update](../architecture/validation/levels/s3k-icz-act1.md#miniboss-attack-and-destruction-correction--2026-11-01)
tracks palette flashing, shard wait ordering, independent sign/explosion
lifetimes and rewind of the falling-ice tail. Native pixel, complete-route and
configuration breadth remain open, as does individual folded-child slot release.

MGZ2 powered rescue follow-up (2026-11-01): the
[MGZ2 matrix](../architecture/validation/levels/s3k-mgz-act2.md#powered-rescue-art-refresh--2026-11-01)
records runtime art-refresh ownership, Super/Hyper palette-clock continuation
and boss-timer reversion regressions. This bounded solo-Sonic coverage leaves
the matrix's broader route, donor/team and rewind obligations open.

LBZ1 box rewind follow-up (2026-11-01): `TestLbz1BoxRigRewind` covers fresh
controller restoration with a progressed carried/standalone box, restoration
before creation, and 180 updates of piece replay. The [act matrix](../architecture/validation/levels/s3k-lbz-act1.md)
retains the inherited route, donor, roster and viewport gaps.

LBZ1 fresh-entry follow-up (2026-11-01): the [act matrix](../architecture/validation/levels/s3k-lbz-act1.md) records the ICZ2 fade/load/title-to-ground-launch regression witness. Sonic-alone emergence and control release are bounded coverage; broader roster/viewport/donor and transition rewind obligations remain open.

MHZ1 flame palette follow-up (2026-11-02): both miniboss flame slots now
select ROM palette base 0 independently of the body sheet's base 1. See the
[bounded matrix entry](../architecture/validation/levels/s3k-mhz-act1.md#miniboss-flame-palette--2026-11-02)
for checks and inherited gaps; this does not certify the whole encounter.

The [parachute release checks](../architecture/validation/levels/s3k-mhz-act2.md#releasing-a-parachute-rider-2026-12-17)
distinguish landing, knockback, jumping and an offscreen cap. They check
the player's contact word separately from the standing bit.

MHZ parachute landing correction (2026-11-02): the focused parachute test
checks carried-player terrain dispatch and next-pass velocity-mismatch release.
See the [MHZ1 matrix](../architecture/validation/levels/s3k-mhz-act1.md#mushroom-parachute-landing-correction--2026-11-02)
and [MHZ2 matrix](../architecture/validation/levels/s3k-mhz-act2.md#mushroom-parachute-landing-correction--2026-11-02)
for inherited route, configuration and rewind gaps.

MHZ1 damage flash follow-up (2026-11-02): the boss now uses the ROM's four
palette entries and pre-decrement 32-update alternation. The
[local matrix](../architecture/validation/levels/s3k-mhz-act1.md#miniboss-damage-flash--2026-11-02)
records checks and inherited route/pixel coverage limits.

The same audit corrected custom-flash counter ordering for AIZ1, HCZ1 and HCZ2.
Their local matrices record the all-32-row output contract; existing route
qualification limits remain.

MHZ2 cutscene music follow-up (2026-11-02): the [Act 2 matrix](../architecture/validation/levels/s3k-mhz-act2.md#cutscene-music-follow-up-2026-11-02) records the restored Knuckles-theme fade and bounded regression coverage; inherited route and configuration gaps remain open.


MHZ2 end-boss rendering follow-up (2026-11-02): the
[Act 2 matrix](../architecture/validation/levels/s3k-mhz-act2.md#end-boss-rendering-follow-up--2026-11-02)
records the corrected pillar archive, ship/pilot/capsule sheets, flame palette,
chase plane sources, helper lifetime and priority, plus the positioned rendering
and rewind witness. Native pixel parity, intermediate redraw timing and broader
route/configuration products remain open.

MHZ2 ending capsule priority follow-up (2026-11-02): the [Act 2 matrix](../architecture/validation/levels/s3k-mhz-act2.md#ending-capsule-priority--2026-11-02)
records the shared upright capsule sprite/tile attribute correction and bounded
regression scope. Native pixel and route/configuration breadth remain open.

The [sanctuary matrix](../architecture/validation/levels/s3k-hpz-sanctuary.md#sanctuary-foreground-initialization-2026-11-02)
records the local foreground-clear regression for sanctuary entry and Super
Emerald results rebuilds; inherited route and native presentation gaps remain.
The [selected-pedestal follow-up](../architecture/validation/levels/s3k-hpz-sanctuary.md#selected-pedestal-standing-state-2026-11-04)
adds countdown standing-state and recreated-world checks; cold routes,
configuration breadth, native presentation and initial-camera gaps remain separate.

Cross-game music ownership follow-up (2026-11-02): affected S3K act matrices link the [music audit](../architecture/audits/2026-11-02-music-transitions.md), including native request identity and apparent-act/invincibility restoration. Inherited route/configuration and audible timing obligations remain open.

MHZ2 explosion-controller recreation now has an exact-parent adversarial graph
witness and pending-retirement replay coverage; see the [MHZ2 matrix](../architecture/validation/levels/s3k-mhz-act2.md#explosion-controller-graph-receiving-repair-2026-11-02).


LBZ2 camera-admission follow-up (2026-11-02): the [Act 2 matrix](../architecture/validation/levels/s3k-lbz-act2.md#camera-admitted-end-boss-art-ownership--2026-11-02)
records the launcher-art admission boundary, pending/ready recreation and
missing-owner controls. The local worker passes24 focused checks and advances
its standalone replay249→239 errors, without qualifying a complete route.
Combined integration passes25 boss/rewind checks, including the already-owned
ready-job camera-exit edge, within322 functional cases with zero skips; both
known replay frontiers remain red. Inherited cold traversal, roster/donor/viewport
and presentation gaps remain open.


LBZ2 EggRobo-head follow-up (2026-11-02): the [Act 2 matrix](../architecture/validation/levels/s3k-lbz-act2.md#eggrobo-head-producer-follow-up--2026-11-02)
adds native one-time module admission, actual-main identity controls and graph
rewind coverage. Standalone replay advances239→232 errors; composed functional
checks pass with zero skips. Existing full-route and breadth gaps remain open.


Big Arm INIT follow-up (2026-11-02): the [Act 2 matrix](../architecture/validation/levels/s3k-lbz-act2.md#big-arm-init-producer-follow-up--2026-11-02)
records exact module admission and initialized graph-rewind ownership. Composed
checks pass80 controls, zero skips; replay remains232 errors with an identical
profile. No full-route or roster/donor/viewport/presentation gap is closed.


FBZ2 boss display follow-up (2026-11-02): focused regressions cover the shipped
neutral rotation head, palette-zero pilot flame, and root/arm debug geometry.
The S3K revert timer now retains invincibility until the next native eight-frame
boundary. Arms remain harmful until native dismantling; this does not guarantee
protection throughout the defeat sequence. Full-route, pixel and configuration
coverage gaps above remain open.
SOZ rappel-wire art follow-up (2026-11-02):
`TestSozRapelWireArtWord` checks pulley/link/handle pattern identity and full
mapping-word resolution. See the [local matrix record](../architecture/validation/levels/s3k-soz-act2.md#rappel-wire-pulley-art-2026-11-02).
Inherited route breadth and native pixel acceptance remain open.

HCZ1 miniboss release (2026-11-02): the [HCZ1 maintenance matrix](../architecture/validation/levels/s3k-hcz1-sonic.md#miniboss-water-effect-release-2026-11-02)
records independent native-player tracking and cooldown capture/restore before
water-effect deletion. This local obligation does not certify broader route,
character, donor or viewport coverage; inherited matrix gaps remain open.

FBZ2 encounter presentation follow-up (2026-11-02): roof-emitter vertical flips
and rising-floor entrance-pillar art priority have focused draw/priority checks;
closure timing and its single impact sound are covered in the
[Act 2 matrix](../architecture/validation/levels/s3k-fbz-act2.md#encounter-presentation-follow-up--2026-11-02).
Inherited route and native pixel coverage limits remain.

SOZ2 vertical seam presentation follow-up (2026-11-02): the connected sand-carry
route requires player art at its wrap, with independent SAT admission boundary
checks. See the [SOZ2 matrix](../architecture/validation/levels/s3k-soz-act2.md#vertical-seam-sprite-admission-2026-11-02)
for the bounded coverage and remaining manual/pixel obligations.

SOZ push-switch overlap correction (2026-11-02): focused
`TestSozMechanisms.handlePrecedesRailInSatButFollowsItInPainterOrder` pins
the native main-handle-before-child-rail emission for both mounting sides and
the reverse painter order. This local presentation fix changes no movement or
rewind state; the SOZ matrix's inherited viewport/donor and native presentation
acceptance gaps remain open.

Iwamodoki self-destruct follow-up (2026-11-02): the
[LRZ1](../architecture/validation/levels/s3k-lrz-act1.md#iwamodoki-rider-release-2026-11-02)
and [LRZ2](../architecture/validation/levels/s3k-lrz-act2.md#iwamodoki-rider-release-2026-11-02)
matrices record the bounded P1/P2 shield/rider regression and inherited route,
breadth and rewind obligations.

SSZ diagonal transfers and arrival animation (2026-11-03): the
[act-1 local increment](../architecture/validation/levels/s3k-ssz-act1.md#diagonal-bridge-transfer-and-arrival-animation-2026-11-03)
adds Sonic/Tails and Tails rolling-transfer restore/replay and real-jump controls
at320/800, plus a scripted-arrival animation assertion. Existing collapse and
compatibility checks remain green. This closes the local bridge handoff gap;
full-act/native sequences and remaining donor/participant breadth stay open.

S2 ARZ2 producer-clock follow-up (2026-11-03): the [clock-selection route matrix](../architecture/research/2026-10-22-s2-chain-pacing.md#obj2c-clock-selection-and-arz2-rng-2026-11-03) records native Sonic+Tails continuous/standalone controls, an independent halfpipe movie, KiS2 campaign limits, clock-word boundaries and actual restore/forward RNG checks. The row5084 frontier moves to inherited5512; newly admitted CNZ1 remains incomplete. Wider viewports, donor/team breadth and complete-act certification remain inherited gaps. Full-profile qualification is recorded in that artifact.

LRZ Act1 local follow-up (2026-11-03): the [boulder lifetime audit](../architecture/audits/2026-11-03-lrz-boulder-lifetime.md)
records unsigned coarse-camera boundary checks and LRZ trace/keep-green results.
This is a local lifetime obligation; the Act1 matrix's broader route/rewind gaps remain open.

LRZ Act1 corkscrew follow-up (2026-11-03): [P2 dispatch audit](../architecture/audits/2026-11-03-lrz-corkscrew-p2.md)
adds a two-player held/resumed-pass witness and exercises the existing three
rewind spots; comprehensive two-player route/rewind breadth remains open.

LRZ Act1 invisible support follow-up (2026-11-03): the [status7 audit](../architecture/audits/2026-11-03-lrz-invisible-balance.md)
records the real rider edge-balance witness and invisible-block rewind checks;
full-route and broader matrix obligations remain open.


LBZ phase-one shower lifetime (2026-11-03): the [Act 2 matrix](../architecture/validation/levels/s3k-lbz-act2.md#independent-phase-one-explosion-lifetime--2026-11-03)
adds boss-deletion snapshot, destructive restoration and forward replay for
the independent explosion controller.102 functional controls pass across the
combined/final selective checks, zero skips. The standalone replay now reaches
its comparison gate with263 divergences instead of aborting at1454. Inherited
full-route and breadth gaps remain open.

AIZ intro collector lifetime follow-up (2026-11-04): the
[AIZ1 matrix](../architecture/validation/levels/s3k-aiz1-sonic.md#scatter-collector-retirement-2026-11-04)
records exact-owner detachment at managed retirement and both rewind restore
modes across independently surviving scatter emeralds. This closes the stale
collector graph edge only; full routes, pickup parity, native presentation,
donor/team/viewport breadth and the positioned replay suffix remain inherited
gaps.

DEZ miniboss eye retirement (2026-11-05): the
[DEZ1 eye graph row](../architecture/validation/levels/s3k-dez-act1.md#miniboss-eye-retirement-2026-11-05)
now covers the native eye-to-independent-debris conversion, actual parent
sign-flow slot transfer, strict capture and forced recreation/forward replay,
both velocity directions, decoy-slot independence and deferred cull/delete.
The focused eye/encounter selection passes 22 cases with zero skips. Live invalid
owner references remain strict failures. Native route parity and wider/team/donor
breadth are inherited gaps; no route certification is added.


AIZ2 Knuckles collapsing-slope landing (2026-11-05): the
[AIZ2 matrix](../architecture/validation/levels/s3k-aiz2.md#collapsing-slope-landing-during-knuckles-ledge-climb-2026-11-05)
records the native slot/code identity, player-before-solid ordering and bounded
landing window cases. Mega segment 4 removes all 2,589 errors on 7,430 actual
compared rows with zero added ERROR tuples and unchanged coverage. Segment 8's
movie-25811 ownership failure remains outside this repair. Existing act-route,
donor/team/viewport and full-route rewind obligations remain open.

MICA authored S3K ending presentation (2026-11-08): the
[ending matrix](../architecture/validation/levels/s3k-ending.md#authored-sonic-route-ending-presentation-2026-11-08)
records passing declared-entry normal/Super/Hyper mapping and capture checks.
Doomsday route entry, mod rewind and broader team/viewport certification remain open.

AIZ screen-event ownership (2026-11-16): the [bounded publication audit](../architecture/audits/2026-11-16-s3k-aiz-event-publication.md)
records the real-load shake witness, composed rewind contract, selected route
comparisons and forest-loop evidence. Existing act/character, donor, team and
viewport obligations remain inherited; this local cleanup is not zone certification.

FBZ event/scroll publication and its inherited route limits are tracked in the
[2026-11-15 FBZ audit](../architecture/audits/2026-11-15-s3k-fbz-event-publication.md).

MHZ publication ownership (2026-11-15): the
[bounded audit](../architecture/audits/2026-11-15-s3k-mhz-event-publication.md)
tracks renderer rebuild isolation and composed event/shake restoration. Both MHZ
act matrices retain their existing route/configuration and visual coverage gaps.

LBZ publication ownership (2026-11-16): the [bounded event audit](../architecture/audits/2026-11-16-s3k-lbz-event-publication.md)
tracks shake flag consumers, same-frame renderer rebuilds and composed rewind.
The existing LBZ1/LBZ2 act matrices retain all inherited route/viewport/donor/roster gaps.

ICZ publication ownership (2026-11-15): the
[bounded publication audit](../architecture/audits/2026-11-15-s3k-icz-event-publication.md)
records real-load ICZ2 indoor-hysteresis renderer rebuild, start/retained gate
boundaries, ICZ1 indoor restart and native shake-clock witnesses, snow-fall
publication ranges, and the column's one-shot landing request. These component checks do not certify complete routes,
refresh-row timing, native pixels, or broader donor/team/viewport products; the
existing ICZ act matrices and their inherited gaps remain applicable.

MGZ event publication (2026-11-15): the [bounded audit](../architecture/audits/2026-11-15-s3k-mgz-event-publication.md)
records real-load projection/rewind witnesses, trigger-frame capture, whole-manager
rejection and native end-boss/transition dispatch witnesses. The two review
trace regressions are resolved: all eleven reports exactly match baseline;
1792 focused/rewind/guard cases pass. Eight inherited replay failures remain.
The [MGZ1](../architecture/validation/levels/s3k-mgz-act1.md) and
[MGZ2](../architecture/validation/levels/s3k-mgz-act2.md) matrices retain their
wider route, donor, team and viewport obligations.

AIZ2 end-boss head art (2026-11-22): the [AIZ2 matrix](../architecture/validation/levels/s3k-aiz2.md#native-aiz2-boss-head-art-2026-11-22)
verifies that Knuckles gets EggRobo's head and Sonic and Tails keep Eggman's
head. It also covers queue restoration, the head's graph rewind and the Mega
return window. The outgoing campaign and other configurations remain open.

The S3K object regressions cover the Player 2 standing bit during a
simultaneous AIZ1 hollow-tree ride, new direction presses with overlapping
inputs during HCZ1 Mega Chopper capture, and DEZ2 collision path selection
with synthetic spring subtypes. The DEZ2 cartridge placements all use
subtype $02. Existing team, width, donor and route obligations still apply.

The [Death Egg Act 1 original-movie check](../architecture/validation/levels/s3k-dez-act1.md#original-movie-from-a-fresh-death-egg-start-2026-12-16)
compares both players from a fresh 320-pixel start through row 17,685.
Opposite interrupt parity changes the next beam hit. Reaching Act 2 on
the original campaign inputs from that fresh start remains open.
[Local Death Egg Act 1 captures](../architecture/validation/levels/s3k-dez-act1.md#turbine-lights-and-red-eye-explosions-2026-12-28)
also check the turbine lamps and Red Eye’s explosion artwork with two partners.

## Late-zone standalone entry assembly — 2026-12-01

The Sonic+Tails regression covers the assembly pass at
[Death Egg act 1](../architecture/validation/levels/s3k-dez-act1.md#standalone-entry-assembly-2026-12-01)
and [the ending](../architecture/validation/levels/s3k-ending.md#standalone-entry-assembly-2026-12-01).
It also checks that the same lava surface stays active at the
[Lava Reef boss approach](../architecture/validation/levels/s3k-lrz-boss.md#autoscroll-controller-and-lava-placement-2026-12-01)
through startup.
The measurements cover native viewport startup. Route parity and the rest of
each act's character, viewport and lifecycle matrix remain tracked separately.

MHZ1 falling mushroom platform (2026-12-01): the
[Act 1 matrix](../architecture/validation/levels/s3k-mhz-act1.md#falling-mushroom-platform-contact-and-rewind--2026-12-01)
records post-contact countdown, terrain release, rewind and the standalone
Sonic/Tails trace. Broader route, character, viewport and pixel coverage
remains open.

MHZ1 miniboss flame immunity (2026-12-01): the
[Act 1 matrix](../architecture/validation/levels/s3k-mhz-act1.md#miniboss-flame-shield-reaction--2026-12-01)
records both flame child checks and the shielded Sonic/Tails replay.
Broader boss lifecycle, team, viewport and pixel coverage remains open.

The [Mushroom Hill pulley and boss checks](../architecture/validation/levels/s3k-mhz-act2.md#pulley-grab-and-boss-damage-during-a-flash)
cover intervening wind, capacity, restored handles and spike damage during
hit flash. Opposite interrupt parity can still reverse the next knockback.

The [Mushroom Hill capsule checks](../architecture/validation/levels/s3k-mhz-act2.md#capsule-contact-and-opening-order-2026-12-16)
cover the independent button, allocation under pressure and recreation
of a partly opened capsule. The three recorded routes include both solo
leads and Sonic with Tails. Alternate widths and the other zones still
need their own contact comparisons.

MHZ2 cap rearm (2026-12-01): the
[Act 2 matrix](../architecture/validation/levels/s3k-mhz-act2.md#mushroom-cap-rearm--2026-12-01)
records the bounce restart, rewind and Sonic/Tails standalone replay.
Broader route, donor/team, viewport and pixel coverage remains open.

S2 Hill Top Spiker dispatch (2026-12-01) covers init, first patrol movement,
nearest-player throw targeting and scalar rewind with focused tests. The
[native HTZ1 and HTZ2 replay results](trace-frontier-log.md#2026-12-01--s2-hill-top-spiker-initialization)
cover the recovered HTZ1 contact and the unchanged HTZ2 comparison. Inherited
gaps include the later campaign transformations, route completion and the
wider team, donor and viewport matrix.

S2 Aquatic Ruin Act 2 and Hill Top Act 2 coverage now includes an Egg Prison
body render-edge check at native width and a boss ascent-to-hover trajectory
check alongside the existing object graph rewind cases. The
[standalone segment comparisons](trace-frontier-log.md#2026-12-01--s2-panic-despawn-capsule-visibility-and-htz-hover)
measure the observed Sonic and Tails route. Wider viewport, donor, team and
continuous campaign coverage remain open.

The [Hill Top Act 1 matrix](../architecture/validation/levels/s2-htz1-sonic.md)
records the rising-lava range and contact checks. The
[Hill Top replays](trace-frontier-log.md#2026-12-01--s2-stopped-timer-transformation-and-rising-lava-lifetime)
also cover the Act 2 capsule's interrupted Super transformation. The
focused Super test exercises the retained control lock through the
native animation script's transition to Walk.

The [Mystic Cave Act 1 continuous replay](trace-frontier-log.md#2026-12-01--s2-monitor-balance-in-the-continuous-mystic-cave-route)
and the focused Super Sonic monitor test cover the original monitor edge
threshold. The focused test checks both sides of that threshold through
ordinary player dispatch. The MCZ2 transition and the wider viewport, donor
and team matrix remain open.

The [Mystic Cave crate carry check](trace-frontier-log.md#2026-12-01--s2-obj6a-render-bit-and-rider-carry)
covers skipped and resumed carry at the lower screen boundary. The focused
run includes the crate graph rewind, native display and MTZ object profile
checks. The MCZ2 transition and the broader viewport, donor and team matrix
remain open.

The [Mystic Cave monitor break check](trace-frontier-log.md#2026-12-01--s2-monitor-break-reads-live-contact)
covers active and departed standing and pushing contacts in the real object
manager, native Player 2 contact release, and monitor rewind. That checkpoint
verified the continuous comparison through MCZ1 and entry into MCZ2.

The [Mystic Cave Act 2 boss dispatch check](trace-frontier-log.md#2026-12-02--s2-obj57-initial-dispatch-in-the-continuous-mystic-cave-route)
covers the allocated and initialized phases, rewind on both sides of the
first dispatch, and the first fractional descent step. The continuous
Sonic and Tails route now reaches Oil Ocean Act 1 using the published
spike and drawbridge fixes. The follow-up
[drill and body checks](trace-frontier-log.md#2026-12-02--s2-obj57-drill-checks-return-to-the-body-check)
cover the body hit and the next-slot scan after a drill-only overlap.
With the published oil-landing and monitor changes, the same continuous
run matches Mystic Cave Act 2 and Oil Ocean Act 1 through the load into
Oil Ocean Act 2. The Act 2 exit and the wider viewport, donor and team
matrix remain open.

S2 Hill Top Act 2's boss hover coverage includes the initialization pass and
the paused cosine during the flamethrower allocation attempt. The
[stock level-select and complete-emerald replay checks](trace-frontier-log.md#2026-12-02--s2-hill-top-boss-hover-dispatch)
exercise distinct contact timings. The existing boss graph rewind tests
cover the parent and hazard links. Broader viewport, team and donor
coverage remains open.

ARZ2 springboard standing (2026-12-02): the side-contact regression prevents
Obj40 from arming on contact with its side. The standing-order sentinel
exercises sequential native P1 and P2 contacts from above the slope.
[Trace record](trace-frontier-log.md#2026-12-02--kis2-springboard-standing-and-native-checkpoint-path).

ARZ2 death camera (2026-12-02): the stock Sonic and Tails witnesses cover
scrolling on the kill pass and the lock on the first dead player dispatch.
KiS2 Seg13 ARZ2 passes its full 1,998-row comparison. The cold Seg14 ring
frontier and broader route obligations remain open.
[Trace record](trace-frontier-log.md#2026-12-02--s2-death-camera-dispatch-and-kis2-standalone-follow-up).

MCZ2 drawbridge signed object control (2026-12-02): a direct object contact
test distinguishes the vine switch's positive control from the bit-7 veto.
Stock level select remains green, and the KiS2 route advances past underside
contact when composed with the L6 spike-width and airborne landing fixes.
The [Sky Chase and Wing Fortress advance checks](trace-frontier-log.md#2026-12-02--s2-tornado-advances-into-wing-fortress-and-death-egg)
cover named Tornado exits through the production fade and title, an
ordinary warp control, and the pending request after rewind. The
Wing Fortress hold witness checks position and both velocities without
discarding the player's horizontal fraction. Other teams and viewports
and the strict late dynamic-art edges remain open.
The [HCZ2 matrix](../architecture/validation/levels/s3k-hcz2.md#capsule-ride-during-the-victory-pose-2026-12-02)
records the capsule's retained body ride during its ending pose and the
Sonic+Tails replay that reaches the handoff.
HCZ2 repeat fan cycle (2026-12-02): the [boss matrix](../architecture/validation/levels/s3k-hcz2.md#end-boss-turbine-after-the-first-attack-cycle)
now covers the spin-down callback and retained timer on the next attack cycle.
Two independent Knuckles replays reach later capsule and platform frontiers
after the spray starts on the native pass. The Sonic+Tails and solo Tails
controls retain their prior strict results. Whole-route and alternate
viewport, donor and team coverage remain open.

The 2026-12-02 Sonic+Tails segment checks cover the
[FBZ1 elevator stop](../architecture/validation/levels/s3k-fbz-act1.md#elevator-left-side-stop-2026-12-02),
[LBZ1 powered shoe award](../architecture/validation/levels/s3k-lbz-act1.md#speed-shoes-during-super-2026-12-02)
and [ICZ1 trigger bridge retirement](../architecture/validation/levels/s3k-icz-act1.md#triggered-bridge-placement-retirement-2026-12-02).
The act matrices retain the other route and configuration obligations.

The Sonic+Tails segment follow-up adds checks for
[FBZ1 upright spike damage](../architecture/validation/levels/s3k-fbz-act1.md#upright-spike-damage-after-the-offscreen-solid-skip-2026-12-02)
and [ICZ1 placed freezer bounds](../architecture/validation/levels/s3k-icz-act1.md#placed-freezer-capture-extents-2026-12-02).
The level matrices retain the remaining configuration and route obligations.

[Sky Sanctuary's flat bridge](../architecture/validation/levels/s3k-ssz-act1.md#flat-bridge-contact-on-16-december-2026)
now has checks for the first landing, which rider sets the direction
and the first change in width. Diagonal sections and near-full slot
tables still need independent checks.

Lava Reef boss approach and Sky Sanctuary arena follow-up (2026-12-01).
Focused regressions check the [autoscroll controller and lava surface](../architecture/validation/levels/s3k-lrz-boss.md#autoscroll-controller-and-lava-placement-2026-12-01)
and the [eased Tails death plane](../architecture/validation/levels/s3k-ssz-act1.md#final-arena-sidekick-death-plane-2026-12-01).
All three affected standalone replays advance. The remaining Tails movement,
deferred-art and wider route obligations stay recorded in their matrices.

Death Egg final-arena roll reversion (2026-12-01). The boss-arena regression
checks the first ordinary roll frame after the HUD timer stops. The
[Sonic+Tails final-arena segment](../architecture/validation/levels/s3k-dez-final-boss.md)
has zero divergences across 5,105 compared rows.
The Sonic+Tails segment checks also cover the
[LBZ1 tube exit](../architecture/validation/levels/s3k-lbz-act1.md#tube-elevator-release-seat-2026-12-02),
[FBZ1 airborne cage capture](../architecture/validation/levels/s3k-fbz-act1.md#vertical-wire-cage-airborne-capture-2026-12-02)
and [ICZ1 stopped swinging platform](../architecture/validation/levels/s3k-icz-act1.md#detached-swinging-platform-stops-sliding-2026-12-02).
The matrices retain their existing route and configuration gaps.

Lava Reef's third act (2026-12-03). The
[solo Tails HPZ22 segment](trace-frontier-log.md#2026-12-03--super-tails-flicky-art-in-lava-reefs-third-act)
stops at the restart module FIFO. The candidate that reaches the full
comparison gate still needs the native Flicky contact-order change.

The [canonical HPZ boss replay](trace-frontier-log.md#2026-12-03--powered-sonic-touch-bounds-in-canonical-hpz)
covers powered Sonic's ordinary touch bounds and the
[Hyper screen attack visibility check](trace-frontier-log.md#2026-12-03--hyper-screen-attack-visibility-in-canonical-hpz).
The [Sky Sanctuary boss art checks](trace-frontier-log.md#2026-12-03--sky-sanctuary-boss-art-through-the-native-queue)
cover all three submissions in the Green Hill and Metropolis recreations.
The next strict mismatch is Sonic's Y position at row 7252.

The [solo Tails HPZ22 results-pose check](trace-frontier-log.md#2026-12-03--lava-reef-results-pose-retains-the-lava-ride)
covers the flat lava surface's retained ride. With the deferred art startup
change, the replay's next strict difference occurs in Tails's animation at
row 8249.

The later standalone checks cover the
[ICZ1 miniboss vertical camera target](../architecture/validation/levels/s3k-icz-act1.md#miniboss-camera-target-timing-2026-12-02),
[LBZ1 coasting rider with Down held](../architecture/validation/levels/s3k-lbz-act1.md#coasting-on-a-platform-with-down-held-2026-12-02),
and [FBZ1 wall contact after Tails despawns](../architecture/validation/levels/s3k-fbz-act1.md#wall-checks-after-tails-despawns-from-a-cage-2026-12-02).

The 2026-12-03 Sonic+Tails segment checks cover
[LBZ1 cup release](../architecture/validation/levels/s3k-lbz-act1.md#cup-elevator-release-standing-bit-2026-12-03),
[FBZ2 subboss touch retirement](../architecture/validation/levels/s3k-fbz-act2.md#subboss-body-touch-ends-at-the-draw-wait-dispatch-2026-12-03)
and [ICZ2 monitor support during results](../architecture/validation/levels/s3k-icz-act2.md#results-control-while-standing-on-a-monitor-2026-12-03).
The matrices retain the remaining route, configuration and presentation obligations.

The 2026-12-03 follow-up covers
[LBZ1's post-collapse camera worker](../architecture/validation/levels/s3k-lbz-act1.md#robotniks-post-collapse-camera-worker-2026-12-03)
and the FBZ2 capsule's [first edge contact](../architecture/validation/levels/s3k-fbz-act2.md#final-capsules-first-edge-contact-2026-12-03)
and [boss platform support during the victory pose](../architecture/validation/levels/s3k-fbz-act2.md#boss-platform-support-during-the-victory-pose-2026-12-03).

The December 3 focused replay checks cover the
[Sky Sanctuary results release](../architecture/validation/levels/s3k-ssz-act1.md#results-release-2026-12-03),
the [scripted launch pad](../architecture/validation/levels/s3k-ssz-act1.md#native-logical-pad-during-the-launch-2026-12-03),
and the
[Death Egg inverted energy-bridge transfer](../architecture/validation/levels/s3k-dez-act2.md#grounded-transfer-onto-an-inverted-energy-bridge-2026-12-03).
The replay frontier log records the remaining standalone mismatches.
The [Lava Reef crusher rebound record](../architecture/validation/levels/s3k-lrz-act2.md#crusher-piece-rebound-and-collision-list-order--2026-12-03)
covers the solo Tails incoming route and the complete and Sonic+Tails controls,
with component checks for early and late collision-list readers.
now reaches its full comparison gate across the restart. A focused test
covers the single first-dispatch Flicky art request and the initialization
wait. Strict restart physics remain open from row 7682.
covers the flat lava surface's retained ride. The
[results-art queue check](trace-frontier-log.md#2026-12-03--lava-reef-boss-results-name-art)
covers the Act 2 name-art destination and restores the results release.
The next strict difference occurs in Tails's Y position at the
destination load on row 8702.

The [Toxomister offscreen retirement check](../architecture/validation/levels/s3k-lrz-act1.md#toxomister-offscreen-retirement)
covers the last cloud slowdown, deferred body and cloud deletion, and rewind
across that boundary in Lava Reef Act 1.
The IceCap Sonic+Tails segment checks the
[Act 2 title card HUD reset](../architecture/validation/levels/s3k-icz-act1.md#act-2-title-card-hud-reset-2026-12-03)
and the subsequent camera release.

The IceCap Act 2 portion checks the
[sinking platform's fractional rebound and camera dispatch](../architecture/validation/levels/s3k-icz-act2.md#sinking-platform-rebound-and-camera-dispatch-2026-12-03).

The Launch Base Sonic+Tails segment checks the
[Act 1 miniboss tracking step on a hit](../architecture/validation/levels/s3k-lbz-act1.md#miniboss-tracking-on-the-hit-frame-2026-12-03)
and the following contact at the lower edge of the body hitbox.
In Act 2 it checks the [offscreen spin launcher contact](../architecture/validation/levels/s3k-lbz-act2.md#offscreen-spin-launcher-contact-2026-12-03).
The same replay covers a [rolling drum catch with standing radii](../architecture/validation/levels/s3k-lbz-act2.md#rolling-drum-catch-with-standing-radii-2026-12-03).
It also observes [Super Sonic regaining control after a second transformation](../architecture/validation/levels/s3k-lbz-act2.md#super-sonics-second-transformation-2026-12-03).
At the launcher arena it checks [the first camera gate dispatch](../architecture/validation/levels/s3k-lbz-act2.md#spike-ball-launchers-first-camera-gate-2026-12-03).
The launcher defeat checks [the final platform carry and release](../architecture/validation/levels/s3k-lbz-act2.md#spike-ball-launcher-platform-release-2026-12-03).

The [Lava Reef boss stream platform witness](../architecture/validation/levels/s3k-lrz-boss.md#stream-platform-standing-ownership-2026-12-03)
covers the rider on a separate slot while another platform from the same
spawn breaks against the boss.
The [arena wall witness](../architecture/validation/levels/s3k-lrz-boss.md#hurt-recovery-at-the-arena-wall-2026-12-03)
covers the boundary check after hurt recovery on a solid support.
