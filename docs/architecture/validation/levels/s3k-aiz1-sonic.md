# S3K AIZ act 1 — Sonic route matrix

## Knuckles opening on Angel Island

The locked-on game starts Knuckles on the mainland. The standalone
`CutsceneKnux_SKIntro` gate (sonic3k.asm:130611-130617) leaves no
locked-on movie to replay here. The optional scene borrows the bomb
rebound and fuse from `loc_637EC` (sonic3k.asm:130912-130934) and the
recovery poses from Mushroom Hill. The loose coconut uses frame 6 and
palette line 0 from `ObjDat_MonkeyDudeCoconut` (sonic3k.asm:183371-183375).
The timing, coconut bounce, flock and exit belong to the new staging on
Angel Island.

At 320 pixels the camera starts at `$1A7F, $0355`. The palm is at
screen X 201 and Knuckles sleeps just to its right at X 228. The
blast throws him 68 pixels left to the playable centre at
`$1B1F, $03DC`. The camera moves down 39 pixels over EggRobo's
30-tick exit, ending at `$1A7F, $037C`. The act uses the normal
mainland objects and terrain throughout.

`TestS3kAizKnucklesIntro` enters through Data Select with the locked-on
ROM and no donor. Run it with `TestS3kAiz1SkipHeadless` and the Sonic
intro tests.

- At 320×224, enable **Knuckles intro** and choose Knuckles alone on
  **No Save**. The clock waits at zero. Check the palm stripe against
  the terrain alone. The coconut hits on tick 90. Knuckles flinches
  four pixels up, sits up looking the other way and goes back to sleep
  before the bomb drops. Check the poses and the bomb against the
  rendered terrain.
- The full white flash covers the palette change from bomb to EggRobo.
  Check the same grove scroll on both sides. The player takes control
  on tick 692 where the actor lands. The normal camera follows him
  from there. The title clears before the first jump even with Right
  held from the start.
- Rewind from the act card to the falling coconut, skip the scene and
  rewind again. Compare pixels and restored state at the coconut,
  seated look, fuse, flash, camera descent and card on replay.
- In `NATIVE` at 320, 352, 400, 528 and 800 pixels, exercise **Start**
  on both pads across the fade, coconut, fuse, shake, peak white,
  recovery and descent. Check the foreground lines, palette, clock,
  controls and position immediately after the skip.
- In `EDGE` with interpolation, skip during the descent at 528 pixels
  and watch the whole shot at 800. The skip snaps to play and the
  ordinary descent blends. Leave Knuckles idle for four seconds on
  first entry and retry. The Rhinobot at `$1C40` stays put until its
  waiting box reaches the central 320 pixels. Run right and use a
  jump and glide to clear the patrol and both rows of spikes.
- Widen a running 320-pixel EDGE view to 800 pixels. The camera takes
  a few ticks to centre on Knuckles. The patrol must wait for him to
  approach even if the wider view reveals it during that move.
- Go left past the spring and collect rings on the way back to the
  waterfall. Reach the original camera limit at `$1308`. Retry twice
  before a star post and check the same palm start without the scene.
  Load the act's post 2 and check that a retry honours `$2778, $025C`.
- Load a return at the big ring below the shelf, at `$1BC8, $04C0`.
  Without a star post, the next death still returns Knuckles to the palm.
- An empty slot gets the opening once. Loading it again, turning the
  option off, forcing intros off or bringing Tails keeps the regular
  waterfall start and leaves the extra art unloaded.

The rest of Knuckles' route, donor characters and other combinations
of width and screen limits remain open.

## Console output during the intro

Replay the first 900 updates of `s3k-aiz1_to_hcz_fullrun` with Sonic and
Tails at 320×224, audio and rewind enabled. The music changes at update
677. At update 754 the camera advances from `$1300` to `$1310` and the main
palette replaces the intro colours. These are zero-based benchmark
updates, corresponding to trace rows 967 and 1044.

At the default log level, successful track and palette loads should
produce no console messages at either point. At `FINE` the loader,
palette and camera diagnostics remain available. A synchronous test
handler that waits 10 ms per log record exposed two writes at each
point. Moving just the track messages to `FINE` left two 10 ms waits
in the palette change.

Check the RGBA frame and RGB palette hashes against the unchanged
renderer for updates 665–768 and 899, including the first frame with
the new colours. `TestS3kAiz1IntroArtRewind` and
`TestS3kAiz1RouteRewind` cover the intro handoff and replay. The
logging check does not cover other widths, teams or donor characters.

## First descent

`TestAngelIslandLevelLimits` drops Sonic from `($1BB0, $410)` in an
800-pixel EDGE view. The height table at `word_1C60A` (sonic3k.asm:39048-39054)
must give him room to land at centre Y `$4DC`. This checks a solo drop
after the intro. The approach with partners remains open.

## Recorded route

[Recorded route, December 2026](../trace/2026-12-14-five-game-trace-validation.md).
The drawbridge has two display groups. The group with eight logs must
allocate before the group with four. A range exit clears both references,
while a collapse can reuse their slots. A vine rider keeps the position
written by the handle through release.
Returning through a checkpoint must suppress the intro. The first enemy
art requests then leave room for the fire sequence. Check the kept layout
for already broken walls, rocks and corks before the first object pass.

## Knuckles sky

`TestSonic3kBootstrapResolver.knucklesGetsSkyOnEntryAndAfterStarPostRestart`
checks the horizon on entry and after a death at the star post. The restart
also checks a flipped foreground edge. `Adjust_AIZ1Chunks` (sonic3k.asm:104493-104496)
uses the session's player mode. A borrowed Knuckles main and the Knuckles
Boss Rush entry qualify. Passing control in Heroes mode leaves the table alone.
The intro swap only replaces 16×16 definitions and art.

For #1762, the locked-on ROM comparison covered all 97×13 foreground blocks
and 66×11 background blocks. The 88 changed words affect 40 foreground cells
(in blocks `$68`, `$7F`, `$B0`) and 64 background cells. All have clear solidity
bits on both paths. Eight foreground cells now reference shape `$FF` instead
of zero, but the solidity check rejects them before any height lookup.
All 80,704 foreground cells kept the same effective heights, widths and angles.

The solo star-post pictures at 320 and 800 show sky down to the trees.
A 30-frame rewind and replay at 320 reproduced the terrain pixels.
Loads with bonus and big-ring return state restored the same 128×128 table.
Sonic and Tails in Act 1 and Knuckles in Act 2 kept their original tables.
These checks leave full donor and Heroes runs and native pixel comparison open.

## Fire Breath contact

[`TestFireBreathTouch`](../../../../src/test/java/com/openggf/level/objects/TestFireBreathTouch.java)
flies solo Tails through Fire Breath on the approach after the fire.
`AIZMiniboss_StartDrop` (sonic3k.asm:137339-137346) creates the body
child. The parent joins the collision list on the next dispatch,
`AIZMiniboss_DropMoveWaitTouch` (sonic3k.asm:137349-137352).
Published races still register a hit during the wait with the same inputs.
The earlier cutscene, Knuckles' approach and rewind across the drop
remain outside this check.

## Miniboss fire curtain

[`TestS3kTitleCardEndsWithItsLevel`](../../../../src/test/java/com/openggf/TestS3kTitleCardEndsWithItsLevel.java)
starts at `($2FB8,$036B)` with the opening skipped. It requests a death
reload as soon as `AIZ1BGE_FireTransition` (sonic3k.asm:104690-104730)
queues the Act 2 terrain. The title card must appear and return control
to the level. The test isolates the reload and leaves the approach,
damage timing and last-life Game Over to separate checks.

[`TestS3kFormTransitions`](../../../../src/test/java/com/openggf/tools/TestS3kFormTransitions.java)
also starts solo Tails in the arena at `($2FB8,$036B)` with a 320-pixel view.
It grants the Super Emeralds and triggers the monitor transformation.
`AIZ1BGE_Finish` (sonic3k.asm:104798-104804) shifts the players and calls
`Offset_SomeObjectsDuringTransition` (sonic3k.asm:104200-104228). All four
Flickies must move by the normal flight step and `(-$2F00,-$80)`, keeping
their fractions. Live rewind must restore the new Act 2 boundary and replay
30 frames with the same flock positions. The old act has a separate history.
This covers the positioned reload, leaving the approach and other widths open.

The Act 1 miniboss covers the change from layout 0 to layout 1 with fire.
`AIZ1_AIZ2_Transition` (sonic3k.asm:104678-104683) sets six colours on
palette line 4. During the reload, `loc_4FD62` (sonic3k.asm:104776-104797)
loads the burning island palette and rewrites the six colours before
`VInt_8_NoFlash` (sonic3k.asm:748-752) displays them. Only when the fire
subsides does `loc_50160` (sonic3k.asm:105124-105140) restore the darker reds.

[`TestS3kAizFireCurtain`](../../../../src/test/java/com/openggf/tools/TestS3kAizFireCurtain.java)
starts Knuckles alone at `($2FB8,$036B)` in the Act 1 arena with no donor.
Neutral input lets the miniboss trigger the fire. The test checks the
centre of the rendered curtain before the reload, on the first Act 2
picture and on the next frame. It also checks the return of the darker
palette after the fire clears. The 400-pixel case installs the prepared
level. The 320-pixel case discards it to exercise the synchronous load.

The same test also ends a 320-pixel session during the first Act 2 redraw
and starts Sonic and Tails directly in Act 2 in a new session. The curtain
must be inactive. Only the Act 1 handler that requested the synchronous
reload supplies the fire state to its replacement. This check covers
session isolation, leaving the shelf controls to separate checks.

On `a7b6c95e5e` both paths showed the darker reds for one frame at the
reload. Both cases now pass. Of 142 Knuckles pictures compared at each
width, only the reload picture changed. The 400-pixel capture used
interpolation and native camera bounds. The 320-pixel capture used
exact frames.

A separate local check exercised both loads with a 320-pixel camera at
all five display widths. All 60 solo cases passed with interpolation
(Knuckles native, Sonic native or with S1 or S2 movement, Tails native
or with S2 movement). `CrossGameFeatureProvider.requireDonorCharacter`
rejected S1 and S2 as Knuckles donors in all 20 negative cases. These
positioned checks leave full Knuckles routes, followers and comparison
with native video open.

## Death during the fire

[`TestAizFireDeath`](../../../../src/test/java/com/openggf/TestAizFireDeath.java)
starts Sonic in the arena and lets the miniboss light the forest. It triggers
a crush death once during the approach to $68 and, in a separate run, once
the curtain accelerates. Both runs check that the position, speed, wave
phase and column animation hold for 16 gameplay steps.

`AIZ1BGE_FireTransition` (sonic3k.asm:104690-104715) skips the approach
at routine 6 or higher. The locked-on `AIZ1_FireRise` and
`AIZTrans_WavyFlame` (Lockon S3/Screen Events.asm:683-729) each repeat
the test. The latter returns before writing the column offsets, even
though the level clock continues. Drawing rows and checking $190 still
belong to the caller. This test covers stock deaths before the terrain
change. It leaves the two fast restart policies and the later reload
to separate checks.

## Hosted restart after the fire

Angel Island loads the next layout before Sonic finishes Act 1. A death
here used to restart a fast run on that second map. In Tractor Factor,
Sonic fell to his death repeatedly without any input.

[`TestS3kAiz1RoutePilot.fastDeathRestartReturnsToTheSelectedActAfterTheForestCatchesFire`](../../../../src/test/java/com/openggf/game/sonic3k/objects/TestS3kAiz1RoutePilot.java)
uses the locked-on game, Sonic and Tails, a 320-pixel view and no donor.
The recorded pad input takes an isolated run to the layout change.
The signpost still belongs to Act 1. A fast death restart must restore
the selected zone, both act numbers and an empty checkpoint.

One solo Tractor Factor playtest drowned Sonic after the fire, waited
for the restart and drove right from the waterfall with a level-one
tractor. Another used controller input to complete both loops, fit five
upgrades and land all six airship hits without dying. After the signpost
and inspection, Act 2 began at level one. Other teams, wider views,
ordinary checkpoint resets and later transitions remain separate.

## Knuckles leaving the intro in NATIVE widescreen

[`TestS3kAiz1IntroArtRewind.knucklesRunsThroughTheNativeMarginAfterHisSlotIsFreed`](../../../../src/test/java/com/openggf/tools/TestS3kAiz1IntroArtRewind.java)
starts Sonic and Tails with an 800-pixel picture. It checks control returns
at the 320-pixel camera boundary, the slot retires on the next dispatch,
and sprite pixels follow the run into the right margin. The title card is
hidden for the pixel comparison. Title card overlap and the other widths
remain visual checks.

## Rewinding the intro terrain swap

On a fresh Sonic start, `loc_1C4D0` (sonic3k.asm:38951-38968) queues
the main blocks and art at camera X `$1400`. `AIZ1BGE_Intro`
(sonic3k.asm:104621-104636) waits for the blocks. The separate tile
upload can still be pending when the background switches.

[`TestS3kAiz1IntroArtRewind.runningRightAfterRewindReloadsMainTerrain`](../../../../src/test/java/com/openggf/tools/TestS3kAiz1IntroArtRewind.java)
starts Sonic and Tails in Act 1 (zone 0, act 0) with the locked-on ROM
and a 320-pixel view. It lets the plane intro finish without input, then
holds Right. The first run must change tile `$BE` and preserve all 48
spike and spring tiles decoded from the ROM at `$494`. After the art lands,
the test uses the live rewind key to return before the trigger, to the
queue request, to the block handoff and finally before the trigger again.
The rewind effect and coasting are off so the comparison uses the same
gameplay frames. Each pass checks all resident tiles, the rendered
foreground and background, and the rewind registry against the first run.

On `076e786e83`, the first restored picture already differed at tile
`$BE` and crossing `$1400` again missed the refresh. Restoring the phase
and tiles fixed the pictures. The title card still lost seven updates
during replay, changing when enemy art entered the queue. Advancing the
overlay before the level events also restored the original job order.

## Ring visibility after Blue Spheres

[`TestS3kAiz1IntroArtRewind.ringsDrawAndCollectAfterReturningFromBlueSpheres`](../../../../src/test/java/com/openggf/tools/TestS3kAiz1IntroArtRewind.java)
starts Sonic and Tails from Data Select with a 400-pixel picture in
`NATIVE` mode. The complete-emeralds recording supplies controller input
to the first giant ring and again on the way out. Neutral input ends
Blue Spheres. The test compares the picture with and without sprites at
the first ring on the slope (`$1E90`, `$4D4`), then checks collection and
the ring counter. It needs neither a lost life nor player rewind.

On `ae222f9c12` the ring was collectible but drew no pixels. A separate
playthrough via two giant rings and the miniboss reproduced the same
problem past the signpost. At Y `$360` the rings at X `$1378`, `$1390` and
`$13A8` now draw before the counter goes from zero to three. The automated
pixel check stops at the first slope. Other teams, donor characters and
comparison with native video remain open.

## HUD during the first camera move with Knuckles

[`TestS3kHudInterpolation.knucklesFirstPanKeepsScoreAndLivesFixed`](../../../../src/test/java/com/openggf/game/sonic3k/TestS3kHudInterpolation.java)
holds Right from Knuckles’ solo start in Angel Island Act 1 (zone 0, act 0)
with the locked-on ROM, no donor and a 400×224 `NATIVE` view. The 320-pixel
camera moves inside the picture until the left margin reaches 40 pixels.
The test draws each sample with and without the HUD to find the first
visible column of SCORE, its zero digit, the lives icon and the lives count.
All four must stay in place before, during and after the wide picture starts to scroll.
It checks both HUD anchors, two interpolated phases and the exact picture.

On `a7b6c95e5e`, the first sample put SCORE at x=57 instead of 56 when
centred and at x=17 instead of 16 at the left edge. In a 155-tick capture
with four pictures per tick the label moved within 25 ticks. Keeping the
admitted HUD tiles in picture coordinates removed that movement. Of the
620 pictures, 71 changed, all within the HUD regions. The gameplay rows
and interpolation phases matched throughout.

This checks the opening pan. Later camera locks, rewind, other teams
and donor combinations remain separate route obligations.

## Background interpolation maintenance (2026-11-16)

`TestLevelMotionPixels.aizBackgroundContinuityProbe` checks 180 positioned 320px
published scroll pairs from camera ($1300,$0380): X advances four pixels per
pair, followed by vertical descents and ascents of two pixels per pair. The
baseline rejected 105 pairs because screen-row comparisons crossed deformation
bands. This is presentation continuity coverage only; it certifies no cold
route, other act, donor/team, viewport breadth or native pixel parity. Those
obligations and whole-pixel slow-pan stepping remain inherited gaps. See the
[interpolation follow-up](../../designs/2026-10-31-presentation-interpolation-design.md#aiz-background-continuity-follow-up-2026-11-16).

## Scatter collector retirement (2026-11-04)

The intro emeralds retain the exact managed Knuckles collector while it is
live. When that identity leaves the object manager, only its references are
detached; surviving emerald slots remain alive. The ROM's
`AIZPlaneIntro_EmeraldChildWaitForPlane` (sonic3k.asm:135936-135960) tests
collector proximity and velocity, while `loc_61F44` (sonic3k.asm:128809-128814)
deletes Knuckles independently. The engine's existing no-pickup behavior for a
destroyed collector is retained without keeping an unregistered rewind edge.

`TestS3kAizIntroGraphRewind` exercises the production retirement dispatch,
independent survivors, another collector's untouched reference, capture before
and after retirement, and restore/forward replay with both in-place and fresh
reconstruction. Existing exact-collector/nearby-decoy coverage and an unmanaged
collector negative control keep live identities strict. This bounded lifetime
check does not certify the positioned AIZ2 replay's newly reached suffix, intro
pickup accuracy, full routes, native pixels, donor/team or viewport products.
Those remain inherited obligations.

The bounded follow-up passes all 11 intro graph cases and 215 related object,
rewind, architectural/timing/trace guard and S3K keep-green cases, without skips.
The positioned AIZ2 trace crosses the former row-996 closure abort and compares
4,015 rows, retaining 1,072 strict divergence groups (first at row 84, X speed).
All 45,816 field observations on the common rows 0–995 equal the archived
current-base control, including all 21,803 ERROR tuples. The 3,019 newly reached
compared rows have no baseline; eight suffix rows have no serialized comparison.
This certifies the reference lifetime and unchanged observed prefix, not suffix
parity or a whole route.

## Native sprite producer maintenance (2026-11-01)

The follow-up investigates disappearing parts with sprite limits disabled.
`TestGraphicsManagerSpriteSatReplay` reproduces an ordinary offscreen mapping
piece becoming an unintended zero-X mask. It covers both zero-X equivalents on
native H40 and both limit settings; `TestSpriteSatPixels` checks the later sprite's
pixels in direct and instanced replay. Explicit mask controls remain supported.

The normal end-of-act tally had two missing admission stages: whole-element
bounds and individual mapping-piece padded-raster bounds. The results child unit
test covers initial offscreen rejection, partial visibility and a widened right
edge. `TestHczResultsTerrainPixels` exercises actual ROM-loaded tally mappings,
including a surviving whole-element boundary whose digits must still be rejected,
and retains its art/terrain pixel checks. AIZ plant culling keeps its existing
focused checks. This repairs producer semantics rather than relaxing native
limits. No new simulation state is introduced; recreation/rewind fields are
unchanged. Exact reported AIZ footage, native-emulator pixel comparison,
full routes, donor/team products and fresh whole-world rewind qualification
remain inherited gaps. Focused and combined validation outcomes are reported
with delivery; this matrix does not certify a whole level.

The follow-up positioned gameplay capture boots Sonic+Tails at centre
(6176, 1116), camera (6023, 944), steps 120 neutral inputs through the initial fade,
and shows the complete Sonic body with native limits enabled. This is a positioned
scene observation, not a replay or a whole-route certificate. A separate trace
capture produced terrain-only pictures and was rejected as sprite evidence.

## Foreground plant visibility (2026-10-29)

The [sprite-culling record](../../plans/2026-10-29-sprite-scanline-rendering.md)
tracks the reported idle-pose dropout near (6176, 1116). The baseline positioned
Sonic+Tails capture reproduces it. `TestAizForegroundPlantRendering` covers
whole-object rejection after parallax, partially visible plants, native320 and
wide528 viewports, both variant heights and the exclusive bottom edge. The
pre-fix source fails the two rejection cases while partial visibility passes.
All three cases pass after correction. The before/after positioned captures
retain a byte-identical state CSV and restore the missing body/shoe pixels.
The linked record gives commands, scope and remaining validation.

The shared display preference is checked by `TestSpriteSatLimits` (H32, H40,
wide presentation, count/pixel budgets, overflow carry and retained masks/table
capacity), `TestGraphicsManagerSpriteSatReplay` (live preference consumption)
and `TestEngineSettingsScreen` (saved menu choice and 320/400 layout). The live
preference also follows replacement/restoration of the engine context. Final
focused and guard runs retain only the matched pre-existing HCZ fan reference
coverage failure documented in the linked record. This is
bounded presentation maintenance. It adds no simulation or captured state;
existing plant recreation retains its spawn-derived projection. Full-route,
native-emulator pixel comparison, donor/team products and fresh whole-world
rewind qualification remain inherited obligations.

Routine selection update (2026-10-27): the reviewed full configuration products
and long cold-campaign qualifications in the [local budget record](../../research/2026-10-27-local-validation-cost.md#thirty-minute-local-command-target)
now require explicit `exhaustive-audit`. Short real contact, lifecycle and
restore/forward witnesses remain routine. Historical qualification rows retain
their original source/input scope; a current smoke pass does not renew deferred
cold reachability, accumulated route state or every replay window.

Original fullrun follow-up (2026-10-17): the unchanged intro/bootstrap and original
controller route now qualify the later normal bridge's exact standing SST at
rows9510–9513. That bridge is in the reloaded Act2 world; its bounded certificate,
source repair, independent owner replay and inherited auxiliary gaps belong
to the [AIZ2 matrix](s3k-aiz2.md#original-fullrun-normal-bridge-standing-sst--2026-10-17).
The separate [R2 three-worker component qualification](s3k-aiz2.md#three-act2-level-size-workers--2026-10-17-r2)
closes the omitted min-Y handoff owner; it adds no cold-route breadth.
This adds no Act1 route/configuration certification.

Canonical game/zone/act: Sonic 3 & Knuckles, Angel Island, act 1.
Runtime slots: zone 0, act 0; outgoing seamless reload: zone 0, act 1.
The trace metadata uses display act 1; it is not the runtime act index.

Continuation base: `35488abb6` on `feature/ai-gameplay-capture`.
The reviewed input helpers and pilot come from `435ec2e68`; unrelated develop
engine changes were not imported. This is a partial matrix, not level certification.

## Level-entry camera (2026-10-02)

`Get_LevelSizeStart/loc_1BF74` subtracts `$A0` from the X focus and `$60` from
the Y focus. It clamps underflow to zero, then clamps to the maximum bound; it
never reads the minimum bound. The engine's forced snap also clamped to the
minimum, which put AIZ1 at `$1308` instead of `$1300`.

`TestSonic3kLevelStartCamera` covers:
- the zero and maximum edges
- MHZ1's separate `$160` focus, which checkpoints bypass
- stable character identity
- signed words

Positioned captures and replays resnap through
`LevelCameraInitialization.recenterPositionedEntry`. Continuous runs keep the
production load camera.

Results: Knuckles opening 12,600→12,566 errors, Mega opening 18→1 and Tails
opening 17→0. Matched S1/S2 report projections are unchanged. ICZ1 Tails bounds
and the CNZ/LRZ/DEZ/HPZ cold intro offsets are outside this fix.

## Configuration inventory

The [configured frontend inlet control](#configured-frontend-backend-retention--2026-10-21)
now passes ordinary real-ROM title/DataSelect/fresh-AIZ entry and one input/object
pass with its caller-owned backend retained. It does not certify native reset,
whole-route timing or additional configurations.

The representative route is native/off, 320px, Sonic with CPU Tails. Current
short entry checks resolve every production `WidescreenAspect` preset
320/352/400/528/800 through `LaunchProfileApplier` and the display resolver,
crossed with off/S1/S2 donation. S1 uses an explicitly supported Sonic CPU;
native/S2 use Tails. Actual ROM renderer/animation, CPU chain and restored main/
camera ownership are checked. The older 512/640 checks remain separately labelled
custom geometry. Historical raw-width full-route and custom fixtures retain their
original Sonic+Tails setup, including S1's physical Tails without donated Tails art;
they are not production-profile or rendered-team certification. Remaining main-
character routes and team shapes require separate obligations; no configuration
is classified unsupported merely because this matrix has not exercised it.

## Obligations and evidence

| Obligation / spot | Contract and setup | Test / lane | Result and gap |
| --- | --- | --- | --- |
| ENTRY / ROUTE | Fresh production intro; recorded pad rows skip the metadata-derived pre-level prefix; first input follows live Level_started_flag; no P1 death; CPU identity/controller/leader and respawn audit; AIZ2 reload | `TestS3kAiz1RoutePilot#act1RouteReachesTheAct2Reload`, ordinary `slow-suite` | Initial continuation run: pass, 1 case, 0 skips, 5,174 frames, 3.306 s case time. No claim of optional-branch or boss attack coverage. |
| EVENT / REWIND intro and Knuckles | Independent fresh fixtures reach live intro/cutscene routines and completion; capture A, advance 90 pad inputs, restore A, replay twice | `TestS3kAiz1RouteRewind#liveSpotRestoresAndReplaysTwice`, parameter identities in execution record | Pass: INTRO_HANDOFF, KNUCKLES_WAIT, KNUCKLES_ACTIVE, INTRO_COMPLETE. Initial red run exposed missing palette-helper timer/frame; fixed through RewindStateful. |
| CAMERA / OBJECT / REWIND hollow tree | Approach before ROM capture threshold $2C99; active camera lock $2C60; released bounds $1300..$4000; snapshot comparison includes object graph and world state | Same parameterized test, independent TREE_APPROACH / TREE_LOCK / TREE_RELEASE | Pass: TREE_APPROACH, TREE_LOCK, TREE_RELEASE. Initial red run exposed uncaptured static Events_fg_4; registered a dedicated adapter. |
| LOAD / REWIND AIZ2 | Production seamless reload and new-timeline restore/replay; old timeline rejected under the production boundary policy | `TestS3kAiz1ReloadRewind#seamlessReloadIsolatesHistoryAndNewActReplays`, ordinary | Pass: production root at frame 5,174; backward seek clamps to AIZ2; two 30-frame replays match. The older `TestRewindAcrossActBoundary` is only a smoke check, not evidence for this edge. |
| ENTRY / LIFE / LOAD breadth | Actual fresh intro and production preset × supported-donor entry, with donor-supported CPU art/ownership; separate legacy geometry | `TestS3kAiz1EntryMatrix`, ordinary independent checks | Fifteen production cases plus six legacy512/640 cases qualified below; actual input/control release, two whole-world30-frame replay cycles and explicit main/camera identity. Checkpoints, death/restart, repeated reset and additional main/team products remain open. |
| ROUTE breadth | Every width and donor, supported main routes and team shapes | `TestS3kAiz1CompatibilityRoutes#axisRouteCompletes`, explicit `openggf.aiz1.routes=true` | All seven axis routes reach the AIZ2 reload alive; see the green-route continuation below. Full width × donor route cross-product and other teams/main routes remain missing. |
| OBJECT / REWIND opposing spring chain | Live two-spring approach, RIGHT-only rejection, spring-aware crossing, two whole-state replays | `TestS3kAiz1SpringRecovery`, explicit `openggf.aiz1.recovery=true` | 640/off, 800/off and 320/S1; see spring-chain continuation below. Full routes now complete; the independent negative-control/rewind obligation remains. |
| OBJECT / EVENT / CAMERA local boundaries | Per-mechanic before/at/after, negative activation, authority, culling and release checks | Existing `TestS3kAiz1SkipHeadless` is a source reference, not new execution evidence | Full obligation audit pending; route completion alone does not discharge local checks. |
| BOSS | Every relevant phase, damage, child graph, defeat and exit | [Fire Breath contact](#fire-breath-contact) | First drop covered. Later phases, defeat and exit remain open. |
| PRESENT / ORACLE | Native pixels/audio and independent ROM timing comparison | Separate trace/native lanes | Unrun by this delivery; snapshot equality is not rendering certification. |

## Commands and accounting

Use `mvn -Dmse=off -Dtest=TestS3kAiz1RoutePilot,TestS3kAiz1RouteRewind
-Ds3k.rom.path=/absolute/path/to/the/existing/rom.gen test` (one shell line).
Inspect every parameter identity and skip count; a missing ROM is unverified.

The user authorized separate focused accounting while the shared receipt is
owned by `kis2-trace-fixture`; elapsed time will be recorded when available.
Preflight passed with `LUA_BIN=/usr/bin/lua5.4 python3
tools/testing/run_categories.py --base 35488abb6 --preflight`.
The unchanged runner plan selects 2,518 ordinary classes plus all guards because
of the imported shared helpers and an unclassified event-manager registration.
Focused validation replaces that broad run under the proportionate-validation
policy: production changes only capture existing AIZ scalar state and retain a
helper's service binding across recreation; no movement/timing algorithm, art
bytes, camera behavior, selection policy or public Mod API changed. Native
production replay exercises the affected owners, and short helper/graph/schema
checks cover construction and restoration. The captures are width/donor-independent
scalar ownership; full-route width/donor sensitivity remains visible below.
This is focused validation, not a full ordinary or full guard-suite pass.

## Measured execution and open frontiers (2026-09-14)

Development tree: `.worktrees/ai-route-controller-continuation`, base `35488abb6`
plus this delivery. The imported native recipe reaches the same frame 5,174 as
the handover without runtime changes. Final focused set before integration:
118 tests, 117 passed, one HCZ pilot failure, zero skips. This includes both
`TestSonic3kLevelLoading` classes, `TestSonic3kBootstrapResolver`,
`TestSonic3kDecodingUtils`, `TestS3kAiz1SkipHeadless`, `TestAizIntroPaletteCycler`,
`TestAizPlaneIntroInstance`, `TestS3kAizIntroGraphRewind`,
`TestS3kAizIntroEventsHeadless`, `TestLiveRewindBoundaryPolicy`, `TestInputProgram`
and all three native route/rewind/reload classes. Invocation wall time 41.582 s.

The dedicated guards ran in a separate Maven/JVM invocation:
`mvn -Dmse=off -Pguards
-Dtest=TestRewindCoverageGuard,TestStaticStateRewindCoverageGuard,TestHelperStateRewindCoverageGuard
test`: 3/3 passed, zero skips, 22.140 s. These are the three named guards, not
the entire guard suite.

The axis command is `mvn -Dmse=off -Dopenggf.aiz1.routes=true
-Dtest=TestS3kAiz1CompatibilityRoutes -Ds3k.rom.path=... -Dsonic1.rom.path=...
-Dsonic2.rom.path=... test`; use existing absolute ROM paths. Six rows ran,
three passed, three failed, no skips (30.656 s). Required donor files fail closed.

| Row | Observed outcome / first failing assertion |
| --- | --- |
| 320/off representative | Reload frame 5,174, recorded row 5,463 |
| 400/off | Reload reached |
| 512/off | Reload reached |
| 640/off | Program exhausted at frame 5,507 / row 5,796; P1 $1E34,$04DC |
| 800/off | First non-neutral row 1,428 arrives before live Level_started_flag; frame 1,139, P1 $138A,$041B |
| 320/S1 | Program exhausted at frame 5,507 / row 5,796; P1 $1E4B,$04DC |
| 320/S2 | Reload reached |

These are assertion frontiers, not claims about the first physics divergence.
A separate detached `.worktrees/ai-route-controller-baseline` at **35488abb6**
ran the same six axis cases plus the HCZ pilot against the untouched production
engine. All seven case outcomes and the **full four failure messages** were
byte-identical to the development tree (66.526 s baseline invocation). The new
capture paths do not cause those route failures. No fitted recovery or engine
physics change was introduced to make a pad program pass.

`TestS3kHcz1RoutePilot` is an opt-in third-zone experiment, invoked with
`-Dopenggf.hcz1.pilot=true -Dtest=TestS3kHcz1RoutePilot` and the S3K ROM path.
It starts HCZ1 through production fresh-entry setup, reads the shared movie
named by metadata, and supplies pad input only. It reaches water, then P1 dies
at frame/row 3,478 at $0EA7,$0823. Fresh-level lifecycle setup does not change
that result. This is not HCZ1 route completion or proof of a water-mechanic bug;
bootstrap/cadence and first divergence still need investigation. It gives no
basis for extracting a shared stage interface yet.

The seven AIZ rewind spots completed two restore/replay cycles each with the
whole registered snapshot, using the existing semantic snapshot diff. Title-card
patterns are normalized to their 64 pixel bytes in the test because the general
diff falls back to Pattern identity; no field or pixel is excluded. The 90-frame
windows were independently reached and took 11.48 s across seven cases in the
first all-green run. Setup crosses the real route; these tests complement rather
than replace the cheaper local interaction checks still missing from this matrix.

Remaining work: live-state AIZ gates at the three measured frontiers; HCZ entry
and route-frontier investigation; before/active/after coverage for other event,
boss, checkpoint and world families; width × donor lifecycle breadth; all team
and main-character routes; native presentation/oracle evidence. The FBZ shared
InputRun migration and qualified-@ModApi hook follow-up from the original
handover remain separate work; the selected branch lacks the later FBZ route
prerequisites, which were intentionally not imported.


## Integration and branch placement

Implementation commit: `bff3e1a7a`. At the user's request, the main workspace
was restored to `develop` at `435ec2e68` (already up to date), and
`feature/ai-gameplay-capture` was moved into the continuation worktree and
fast-forwarded to the implementation. No merge conflict occurred. Disassembly
HEAD/status/diff fingerprints and the user's notes-file hash matched before and
after switching the main folder; no hard reset or dirty-content discard occurred.
The work is intentionally **not merged into develop** by this delivery.

Post-integration focused validation on `bff3e1a7a`: **124 cases, 120 passed,
4 baseline-identical failures, 0 errors, 0 skips**, 84.702 s invocation wall time.
The four failures are exactly the three AIZ axis rows and HCZ pilot above;
case identities and full failure messages were compared again with the untouched
base. The three focused guards had already passed on identical source; they
were not repeated. ROM SHA-1 identities for S1 REV01, S2 REV01 and S3K matched
the repository reference table.

The combined command used `mvn -Dmse=off` with the class list below, both
`-Dopenggf.aiz1.routes=true` and `-Dopenggf.hcz1.pilot=true`, the existing absolute
`-Ds3k.rom.path`, `-Dsonic1.rom.path`, `-Dsonic2.rom.path`, and `test`:

```text
-Dtest=TestS3kAiz1RoutePilot,TestS3kAiz1RouteRewind,TestS3kAiz1ReloadRewind,TestInputProgram,TestAizIntroPaletteCycler,TestAizPlaneIntroInstance,TestS3kAizIntroGraphRewind,TestS3kAiz1SkipHeadless,TestSonic3kLevelLoading,TestSonic3kBootstrapResolver,TestSonic3kDecodingUtils,TestS3kAizIntroEventsHeadless,TestLiveRewindBoundaryPolicy,TestS3kHcz1RoutePilot,TestS3kAiz1CompatibilityRoutes
```

Aggregate measured testing: **505.208 seconds (8.420 minutes)**, including
438.682 s focused/iteration/integration and 66.526 s matched baseline. This
includes failed setup/debugging runs, not just green checks. The user authorized
separate accounting because the shared receipt belongs to `kis2-trace-fixture`;
the final status attempt found its task lock held by another worktree. That
receipt and lock were left untouched. This document retains the accounting;
consumed raw diagnostics are removed rather than archived.

One independent static review found no high/medium issues. Its coverage limit:
these tests compare registered snapshots at restore/replay endpoints, not every
intermediate frame or unregistered state. `SidekickAudit` tolerates empty-team
suppression windows and bounds observed dead streaks; it does not prove all
possible terminal deaths recover. Documentation links and whitespace were checked.

## Route frontier continuation (base `1db888a52`)

Task worktree: `.worktrees/ai-route-frontiers`, branch `bugfix/ai-route-frontiers`;
destination remains `feature/ai-gameplay-capture`. Main workspace stays on
`develop`. This continuation changes test controllers and evidence only.

### Late intro handoff and independent breadth

`Aiz1IntroProgram` preserves every recorded neutral row. When the first
non-neutral row arrives before the live `Level_started_flag`, it supplies
neutral input and holds that row until the owner releases it. The gate runs
once; a later control lock cannot reapply it. Its unit checks cover both early
and late handoffs, preserved row identity and later lock changes.

The wider exit is production behavior: `CutsceneKnucklesAiz1Instance`
routine 12 implements ROM `loc_61F10`'s preceding-render-flag test, then
`loc_61F22` releases control (`loc_61F44` sets `Level_started_flag`). Runtime
viewport culling was retained. The native cutscene releases at engine frame
1,097, 640px at 1,133, and 800px at 1,146. The recorded first input would run
at frame 1,140; only 800px needs seven neutral ticks, then accepts it at 1,147.
The rejected earlier pilot resumed 42 frames early; that approach remains
rejected. Neither coordinates nor recorded trace values select this gate.

`TestS3kAiz1EntryMatrix` independently runs all five widths (320, 400, 512,
640, 800) × three movement donors (off, S1, S2), always Sonic + CPU Tails.
Each production intro must release control, admit input and preserve team
ownership. At first input it captures registered state, advances 30 inputs,
restores and replays the identical inputs twice. Position must advance through
live movement. All 15 cases passed, zero skips; every 800px case held seven
frames, every other case held zero. This is an explicit ROM-backed lane,
`-Dopenggf.aiz1.entry=true`, independent of the long-route opt-in. It requires
all three existing absolute ROM properties. It does not certify other teams,
characters, checkpoint/death behavior or the unregistered state surface.

### Remaining AIZ route frontiers

The combined helper/native/axis check ran nine cases: six passes and the three
known failing axes, zero errors/skips. Native reload is unchanged at 5,174;
400px reloads at 5,181, 512px at 5,190, and native S2 donor at 5,174.
640px and S1 still exhaust at frame 5,507 / row 5,796, respectively
P1 `$1E34,$04DC` and `$1E4B,$04DC`. 800px now passes the first-input assertion
and exhausts later at frame 5,507 / row 5,789, P1 `$1E4D,$04DC`. This advances
its observed frontier; it does not complete that route.

A temporary per-frame live-object survey compared native and alternate axes.
At engine frame 1,431, 640px first differs in player vertical speed:
`-848` versus native `-1104`. The MonkeyDude at x=6,200 has a different active
phase (y=1,048 versus 1,040), and contact/bounce occurs two frames earlier.
The wider activation region changes the interaction; the later spring chain
amplifies the difference. No runtime defect is established by this survey.
S1 first differs at frame 1,517 / input row 1,806: DOWN+JUMP starts native
spindash but makes the S1 moveset jump. Future steering must use the live
object geometry and movement capability, not width/donor names or fitted
position/frame constants. No speculative recovery code was retained.

### HCZ first divergence

A comparison-only survey of the unchanged HCZ pilot matched player integer
x/y, x/y speed and airborne state for rows 0–1,162. Row 1,163 is the first
mismatch: the recording repeats row 1,162's gameplay state, with lag counter
1 and gameplay counter still 1,163; the headless route advances to the next
state. P1 y is 1,530 versus recorded 1,523, vy 2,000 versus 1,944. There are
no recorded Start presses before the eventual death at row 3,477 (3,478
executed frames). Fresh-entry player state is therefore not the first observed
problem for these fields. This establishes an earlier hardware-cadence mismatch,
not a water-mechanic defect or proof that cadence alone causes the later death.

The pilot continues to consume only movie pad inputs. Trace lag rows were not
used to skip gameplay, resample the input program or hydrate state. Hardware
admission belongs to the dedicated timing contract; route control instead needs
live hazard decisions robust to timing differences. A shared stage interface
still lacks two successful zone controllers as evidence. Survey classes and raw
CSV/log output are temporary and removed after documenting these findings.

### Validation scope

Preflight passed using `LUA_BIN=/usr/bin/lua5.4` and the actual pinned base
`1db888a52`. The unchanged change-based runner selects the full ordinary suite
(2,525 classes at initial inspection) plus guards because it does not classify
the package-private test helper. Under proportionate validation this test-only
change is checked through its unit tests, every route consumer affected by the
edit, all axis cases, native route/rewind/reload and the independent entry matrix.
No production algorithm, contract, timing port, build or selection policy changed.
No broad run was launched; the normal broad cost is approximately 34 minutes.
This remains focused validation, with long-route failures explicitly retained.
The shared receipt was occupied at task start; final inspection found the peer
`kis2-tier-two` active (one broad attempt already spent). It was left untouched.
Separate task accounting continues under the user's explicit authorization.

The final combined command used `mvn -Dmse=off`, all three existing absolute ROM
properties, `-Dopenggf.aiz1.routes=true -Dopenggf.aiz1.entry=true
-Dopenggf.hcz1.pilot=true`, and:

```text
-Dtest=TestAiz1IntroProgram,TestInputProgram,TestS3kAiz1RoutePilot,TestS3kAiz1CompatibilityRoutes,TestS3kAiz1EntryMatrix,TestS3kAiz1RouteRewind,TestS3kAiz1ReloadRewind,TestS3kHcz1RoutePilot test
```

Completed: **36 cases, 32 passes, 4 failures, no errors/skips**, 67.883 s.
The failures are the three AIZ long-route axes and HCZ described above. The full
640px and S1 failure messages match the initial untouched-controller check at
`1db888a52` exactly; the 800px failure moved past intro as intended. HCZ remains
at its previously attributed death frontier. No unrelated runtime fix was made.
Independent static review found no blocking issue; it prompted an extension of
the team audit through each 30-frame forward/replay window and clearer timing
prose. A focused matrix rerun verifies that extension; unchanged route checks
are not repeated for prose edits.

The strengthened entry audit passed all 15 cases, zero skips (36.470 s).
Pre-integration aggregate testing: **315.924 seconds (5.265 minutes)**,
including survey setup failures, both survey runs, the pre-wiring controller
check, integrated gate check, entry checks and final combined validation.

Integration commit: **`32217319b`**, fast-forwarded into the destination without
conflicts. Post-integration command: `mvn -Dmse=off
-Dtest=TestAiz1IntroProgram,TestS3kAiz1RoutePilot,TestS3kAiz1EntryMatrix
-Dopenggf.aiz1.entry=true` with all three existing absolute ROM properties and
`test`: **18 passed, zero failures/errors/skips**, 39.854 s. The other
completed checks are unchanged by fast-forward integration; no full-suite or
full-guard claim is made. Final aggregate: **355.778 seconds
(5.930 minutes)**, separately accounted because the peer receipt is active.
Changed-document local links, whitespace and commit policy passed. Raw survey
and Maven diagnostics are consumed and removed; only this compact evidence
record remains.

## Spring-chain continuation (base `0bd7c5317`)

Worktree: `.worktrees/ai-aiz-steering`, branch `bugfix/ai-aiz-steering`;
destination `feature/ai-gameplay-capture`. Main remains `develop`.

This increment adds an independent OBJECT / REWIND obligation at the two
opposing horizontal springs reached by the failing 640px/off, 800px/off and
320px/S1 pad programs. `TestS3kAiz1SpringRecovery`, selected explicitly with
`-Dopenggf.aiz1.recovery=true`, derives the approach and exit from live spring
positions and collision widths. The recorded input prefix and late intro gate
are unchanged. The first spring is observed at `$1F39,$04A0`, the second at
`$1FB9,$0480`; these coordinates are evidence, not controller selectors.

At each independently reached approach, capture A. A 300-frame RIGHT-only
control fails to cross the first spring and receives its leftward launch.
Restore A, then choose RIGHT/JUMP from the live opposing-spring approach,
hold each jump through flight and release on landing. Steering must consider
both springs: a single-target attempt crosses the first but is thrown back by
the second. Require P1 to finish beyond the entire chain, without death/load,
and audit CPU team identity, controller ownership, leader chain and observed
dead-streak duration. Restore A and replay the generated 300 pad masks twice;
compare the whole registered snapshot at each restore and endpoint. This
checks engine replay for those inputs; it does not rewind the test-side policy,
prove per-frame equality or prove every late sidekick death has recovered.

The four-collision-half-width approach margin and five-second local observation
window are authored test bounds, not tuned engine physics. X-flipped horizontal
spring dispatch/launch follows `Obj_Spring` / `sub_23190`; the test uses the
live subtype and render flags. Trace physics and aux rows never drive gameplay.

### Rejected full-route recoveries

The original full-route assertions remain intact and still have the four known
frontiers (three AIZ axes, HCZ). No generic tail recovery was integrated.
Temporary ordinary-input probes established the following limits:

| Attempt | Evidence / decision |
| --- | --- |
| RIGHT after the recorded program ends | All three axes cycle against the first opposing spring; no reload in 16,000 total frames. |
| Jump from the live horizontal-spring approach | Clears the spring chain in all three axes; later stops at `$205D,$043D`. Retained only as the independent local obligation above. |
| Add a grounded stationary-position jump | 640px/S1 reach a later loop near `$2B39,$0443`; 800px can remain attached to a vine. Not a complete route. |
| Pulse jump while object-controlled | Releases the vine (the owner reads A/B/C press edges in `sub_220C2` / `loc_22136`), but all three still fail the lower loop. Not retained. |
| Global furthest-X watchdog | Jumps too aggressively and degrades progress into the `$2226..$22D5` area. Rejected. |
| Jump at the loop's invisible collision blocks | Does not establish loop traversal. Rejected. |
| Downhill / approach rolling | The first probe incorrectly held RIGHT+DOWN, which cannot enter a roll; `SonicKnux_Roll` and the S1/S2 equivalents require no left/right held. Corrected DOWN-only probes still do not complete the loop. Rejected. |

The probes approach a lower path, lose forward speed on the loop and reverse;
this is not evidence of a runtime physics defect. The next route work
should establish a valid live join into the upper route or a complete lower-loop
traversal before extracting or enabling a general recovery stage. A coarse
sampled position beyond one object is insufficient evidence of stable recovery:
the neighboring spring can return the player. The local negative-control and
whole-chain exit checks are retained to prevent repeating that mistake.

### Validation scope and accounting

The unchanged runner plan selected 1,616 ordinary common/gameplay classes plus
guards. This increment adds one explicit test class, changes no production,
shared helper, build or selection policy, and exercises its complete setup,
negative control and restore/replay paths directly. Focused validation applies
under the proportionate policy; no broad attempt was launched. Actual preflight
passed with `LUA_BIN=/usr/bin/lua5.4` against pinned base `0bd7c5317`. Existing
complete-route failures are not reclassified as passes by this local obligation.
Separate accounting remains authorized while the peer receipt is active; all
probe and failed-check elapsed time is included, not just the final passes.

Final development checks used `mvn -Dmse=off` with the existing absolute S1,
S2 and S3K ROM properties. `-Dtest=TestS3kAiz1SpringRecovery,TestS3kAiz1RoutePilot,TestAiz1IntroProgram
-Dopenggf.aiz1.recovery=true test`: **6 passed, zero errors/failures/skips**,
28.183 s. The review-strengthened spring activation check then passed all three
rows (28.333 s). The main route runner and existing full-route assertions were
not edited; no new full-route pass is claimed.

Review found no blocking restore/input-reference issue. It prompted the explicit
ROM-strength rebound check; its remaining coverage limits are stated above.
Pre-integration aggregate testing: **522.227 seconds (8.704 minutes)**,
including every exploratory and failed run. The shared receipt now belongs to
`kis2-presentation-super-completion` and was left untouched. Local links and
whitespace checks passed. Temporary probe code and raw logs are removed after
the compact findings are recorded here.

Integrated **`c160508fa`** into `feature/ai-gameplay-capture` by fast-forward,
without conflicts. Post-integration `mvn -Dmse=off
-Dtest=TestS3kAiz1SpringRecovery -Dopenggf.aiz1.recovery=true` with all three
existing absolute ROM properties and `test`: **3 passed, zero failures/errors/skips**,
26.571 s. The whole chain was crossed 83/88/88 frames after capture for
640/off, 800/off and 320/S1 respectively, and remained crossed at the 300-frame
endpoint; each replay matched twice. Final aggregate testing: **548.798 seconds
(9.147 minutes)**, separately accounted. This is focused local evidence,
not a full-suite pass or complete-route delivery. No production source changed.


## Green-route continuation (2026-09-14)

Task `route-green-20260914`, pinned base `f1843f54a1`, development tree
`.worktrees/ai-route-green`. This continuation changes private test controllers
and evidence only; production physics, objects and timing remain unchanged.

`Aiz1RouteContinuation` preserves recorded input until exhaustion or a grounded
DOWN+JUMP request that the live moveset cannot execute as spindash. It reads live
springs, platform geometry, control ownership, velocity and capabilities and
returns ordinary pad masks. No width/donor names, trace physics rows, forced
positions or fitted engine-frame gates select behavior.

- The wide routes clear opposing horizontal springs with jump edges, release
  movement-suppressing vine ownership with a fresh jump, and preserve the
  hollow tree's movement-active ride. A generic object-controlled jump gate
  was rejected because it ejects the player from the tree.
- A rollback on the lower uphill loop requests a boost. The controller returns
  to flat ground, turns right, crouches and charges using the live spindash
  table. Charging at an arbitrary wall or while facing left was rejected.
- A moveset without spindash climbs two live vertical springs, aims at the
  upper spring's left half, lands on the moving platform, and uses the upper
  ledge to continue right. Centring the upper spring missed the platform;
  walking straight off the platform returned to the impassable lower loop.
  The last latched solid owner is sticky: a later terrain landing must not be
  described as a new platform contact merely because that reference remains.
- Once the live FireBreath cutscene has locked its ROM arena, the continuation
  brakes near its centre until the production fire transition reloads AIZ2.
  Holding RIGHT instead caused ringless deaths against the right-hand body.

The maintained route checks, with their existing per-frame no-P1-death and CPU
identity/controller/leader/dead-streak audit, passed **7 cases, 0 skips**:

| Axis | Reload engine frame | Recording continuation |
| --- | ---: | --- |
| 320/off | 5,174 | Unused; native test explicitly requires this |
| 400/off | 5,181 | Unused |
| 512/off | 5,190 | Unused |
| 640/off | 7,434 | After program exhaustion |
| 800/off | 7,471 | After program exhaustion; seven intro hold frames |
| 320/S1 | 4,306 | At the unavailable spindash request |
| 320/S2 | 5,174 | Unused |

Command: `mvn -Dmse=off
-Dtest=TestS3kAiz1RoutePilot,TestS3kAiz1CompatibilityRoutes
-Dopenggf.aiz1.routes=true` with the existing absolute S1/S2/S3K ROM properties,
then `test`. Measured wall time: 33.525 seconds. Recorded-row lead is meaningful
only for uninterrupted playback; a cursor parked during live continuation is
not evidence of an engine timing lead. Review added a native-only assertion
that recovery never takes over, so an accidental native regression cannot be
hidden by the new fallback.

The runner plan selects 2,524 ordinary classes plus all guards for the new
unclassified private helper. The proportionate-validation exception applies:
there are no runtime/shared-helper/public-contract changes, and the route,
entry, rewind and local recovery consumers exercise the affected paths directly.
This is focused route validation, not a full ordinary/guard or trace-parity pass.
The existing full-level coverage gaps in the obligation table remain open.

After the native safeguard was added, `mvn -Dmse=off
-Dtest=TestS3kAiz1RoutePilot,TestS3kAiz1EntryMatrix,TestS3kAiz1RouteRewind,TestS3kAiz1ReloadRewind,TestS3kAiz1SpringRecovery,TestAiz1IntroProgram,TestInputProgram
-Dopenggf.aiz1.entry=true -Dopenggf.aiz1.recovery=true` with the same ROM properties
and `test` passed **32 cases, zero failures/errors/skips**, in 58.696 seconds.
This includes native recording preservation, 15 entry configurations, seven
independent rewind windows, reload timeline isolation, three opposing-spring
negative-control/replay cases and both input helpers.

### Trace-campaign object coverage (2026-10-02/03)

These are local object regressions with restore/replay. They do not certify the
viewport, donor or team products for the whole act. Per-fix trace numbers are in
the [frontier log](../../../status/trace-frontier-log.md#2026-10-03--s3k-trace-green-campaign-summary).

| Object/owner | Regression | ROM owner |
|---|---|---|
| Monkey Dude body continuation and timer | `TestMonkeyDudeBadnikInstance#releasedBodyKeepsAnimationCadenceOffscreenAndAcrossRewind` | `Obj_WaitOffscreen/loc_85B02`, `loc_871C2`, `loc_87218` |
| Monkey Dude linked hand | `#handLaunchesOnceFromItsPreviousFractionalChainPositionAcrossRewind`, `#armDoesNotStartAttackAtTheHorizontalRangeBoundary` | `sub_87524`, `sub_8756A`, `sub_87592`, `sub_875B4` |
| Entry-flash ring deletion | `TestSonic3kSSEntryRingFormation`, `TestS3kSsEntryFlashGraphRewind` | `SSEntryFlash_Main` |
| Tails tree release radii | `TestAizHollowTreeTailsRelease` (native aux: radius 15→19→15 at rows 2040, 2053, 2058) | `AIZTree_FallOff`, `Tails_TouchFloor` |

The old Monkey Dude throw repeated every 120 updates and was driven by body
animation. That is wrong: `sub_875B4` sets a once-only bit 0. Native Tails places
the first projectile at `(0x1E64, 0x46A)` after its first movement (physical
frame 6401).

Route prefix pins:
- `TestS3kKnucklesSuperEmeraldRunChain#aiz1ThroughGiantRingIntoFirstSpecialStageRow`
- `TestS3kTailsFullChainRunPrefix`, both the first entry and the full first
  return through segment 3 row 1
- `TestS3kSonicTailsCompleteEmeraldRunPrefix`, through two returns to
  segment 5 row 1

### Fixed fire-reload camera lock — 2026-10-03

`AIZ1BGE_Finish` writes min/max X `$10/$10`, and `Do_ResizeEvents` eases only
max Y. The AIZ request now pins the engine's X smoothing targets as well, so the
loaded defaults cannot move the lock. Without the fix,
`TestSonic3kAIZEvents#eventsFg5StartsFireTransitionAndAppliesSeamlessFlow` fails
after one ordinary boundary tick (expected 16, got 14). The native lock/release
assertions and `TestS3kAiz1ReloadRewind` pass.

## Post-boss handoff prerequisite — 2026-10-12 candidate

The full Sonic + CPU Tails `aiz1_to_hcz_fullrun` fixture exercises AIZ1's
seamless reload, AIZ2 boss/results, button and drawbridge, then HCZ title-load
submission. Over `a0e2b79cc` in `.worktrees/ai-runtime-perf-series`, its 57 inherited
errors become zero across 20,463 compared observations; terminal hardware work
also matches. The alternative `aiz_completerun` remains failing (99→59 errors,
first row 25,589 animation $13/$05) and is excluded from performance routes.

Local checks cover original-owner lifetime, allocation/dispatch boundaries,
consumed input history, signed-control support, camera/display consumers and
drawbridge countdown recreation followed by the same eject. They do not certify
whole-route rewind or viewport/donor/character breadth. Two fresh lossless
handoff captures match all 618 decoded video frames and 494,400 stereo sample
frames; this proves determinism, not native waveform/pixel parity. Matched
updated-base validation is pending; the
[performance validation record](../performance/2026-10-12-runtime-performance-series.md)
records exact commands and scope. No performance score is frozen or claimed.


## Production-preset and actual launch-profile entry — 2026-10-14

Lane `feature/ai-s3k-parity-hpz`, runtime base
`5b2ff8e7851b99dd40998dfc41fbfd21c80031ef`, prior lane HEAD `e0036138a`.
New preset overloads apply the production launch profile and resolve its aspect;
they do not inject raw width. The new AIZ1 entry path requests the actual fresh
level lifecycle, consumes only recorded controller input and waits for the live
intro owner to admit input. Every production row has an actual donor-supported
CPU and decoded ROM art/animation. Historical integer/full-route helper calls
retain their old initialization, input program, CPU fixture and geometry; no
existing route is silently relabelled as a production preset or retuned.
The short independent entry class is now in ordinary validation; its old
`slow-suite`/`openggf.aiz1.entry` opt-in no longer gates this mandatory entry floor.
Expensive full routes retain their existing deeper selection.

The two-act entry cohort first passes 57 cases at 10:05:41 BST (1:51 Maven time):
AIZ1 21 cases/25.20 seconds, HCZ1 36/60.83 seconds, all with zero failures/errors/
skips. Additional production-owner checks pass 45 cases at 10:10:56 BST (1:34),
including all 30 HCZ1 production entry/reset rows and all 15 AIZ1 released-focus rows.
The final AIZ1 immediate-restore and per-cycle focus checks pass the affected 15
cases at 10:14:15 BST (43.523 Maven seconds, 18.45 case seconds). Thus the final
scoped qualification accounts for 57 distinct identities: current 15 AIZ1 plus
current 30 HCZ1 production rows and 12 unchanged custom geometry rows, not one
final-source whole-57 invocation. A new typed-assertion compilation error was
corrected before any tests executed; it was not a runtime/route failure.

The actual production product is five presets × off/S1/S2. S1's explicit Sonic
CPU is supported by `LaunchProfile`; requesting S1 Tails instead normalizes to
None, independently verified in the [HPZ matrix](s3k-hpz-act.md#actual-launch-profile-normalization-and-hpz-entry--2026-10-14).
Both snapshots compare every registered owner; the existing title-card `Pattern`
normalization compares all 64 pixel bytes and omits no field/pixel. Explicit focus
checks cover the live main reference deliberately absent from `CameraSnapshot`.
This is entry and short replay evidence, not raster parity or complete act coverage.

All requests run from the intended worktree through normal shared admission,
Java 25, surfaceless EGL, and original absolute S3K/S1/S2 ROM paths:

```bash
env -u DISPLAY -u WAYLAND_DISPLAY ALSOFT_DRIVERS=null   python3 tools/testing/maven_queue.py -Dmse=off   '-Dtest=TestS3kAiz1EntryMatrix,TestS3kHcz1EntryMatrix'   -Dopenggf.headless.gl=surfaceless-egl   "-Ds3k.rom.path=$PROJECT_ROOT/Sonic and Knuckles & Sonic 3 (W) [!].gen"   "-Dsonic1.rom.path=$PROJECT_ROOT/Sonic The Hedgehog (W) (REV01) [!].gen"   "-Dsonic2.rom.path=$PROJECT_ROOT/Sonic The Hedgehog 2 (W) (REV01) [!].gen" test
```

The owner follow-up substitutes
`TestS3kAiz1EntryMatrix#introReleasesInputAndEntryReplaysTwice,TestS3kHcz1EntryMatrix#entryAdmitsMovementAndReplays+repeatedLoadsReplaceOwnersAndRetainPlayableConfiguration`;
the final affected selector is
`TestS3kAiz1EntryMatrix#introReleasesInputAndEntryReplaysTwice`.
Normal worktree-lease and admission waits are separate from these execution times.
No broad/full-suite, new native recording or campaign conformance claim belongs to
this slice. Real checkpoint/death/reset, all supported main/team paths, the new
352/528 complete-route products and remaining per-mechanic/boss/presentation
obligations remain explicit and are not discharged by the short entry checks.
Combined validation/integration remain lead-owned.

## Native MonkeyDude local graph — 2026-10-14

`TestS3kMonkeyDudePlacedGraph` loads the real AIZ1 ROM placement
`X=$1E58,Y=$0490,id=$8E,subtype=$10,flip=1` from table `$1E44DA`, record
`$1E45E2`, admits its five independent arm records and restores/replays the
whole registry for45 ordinary inputs twice at actual production presets
320/352/400/528/800. These are positioned local graph checks; no cold route,
donor/team breadth, rendered pixels/audio or whole-badnik parity is implied.
`TestMonkeyDudeNativeSstGraph` separately covers both orientations, checked
allocation, predecessor identity, offscreen retirement, normal/power replacement
before and after its own INIT, unknown-header rejection and forward replay.
Focused36090 passes104 cases including these13; source/rewind/trace guards90457
pass111. Strict originalAIZ/initialHCZ/both prefixes remain green, but the
continuous chain and alternateAIZ retain their prior frontiers. The
[owning audit](../../audits/trace/2026-10-14-s3k-monkey-dude-sst.md) distinguishes
physical occupancy evidence from the remaining body-facing and death-order limits.

The separate body correction replaces the old synthetic turning/32-pixel tests
with literal flip0/1 and native X/touch/render origins across both player sides
and two replay cycles. The real placement checks flip1 and X`$1E58` at all five
production presets. Negative40269 fails2/2; corrected54064 passes18/0/0/0.
Strict39401 retains four green controls and the inherited continuous-chain
failure; alternate80705 retains60 grouped errors. This body conformance repair
adds no cold-route, native pixel/audio or strict-chain closure claim.


## Native fresh-entry RNG — 2026-10-14

`Level/loc_60DE` clears the retained RNG seed before fresh sprite assembly,
including special-stage returns; preview and seamless continuation retain it.
`TestS3kFreshLevelRngState` independently passes four real-entry/preservation/
whole-world RNG replay cases, and the existing99 affected consumers remain
qualified on identical production. Strict original AIZ/initial HCZ/both prefixes
remain green; alternate60 spans and continuous-chain189/12,719/82,067 raw field
mismatches are unchanged. Sampled presence gaps726/888 close; first remaining
segment2 owner discrepancy is projectile SST43 at969. This is source/state
conformance, not a native waveform/pixel or whole-route parity claim. The
[existing audit](../../audits/trace/2026-10-14-s3k-fresh-title-sst.md#fresh-native-rng-clear--separate-follow-up-over-ddbc651e0)
records exact checks and the independently reproduced positioned-ending title
lease gap.


## Native shared projectile lifetime — 2026-10-14

`TestS3kBadnikProjectileNativeLifetime` verifies real higher-slot hand birth,
INIT→motion fallthrough, native inclusive Y/coarse-X cull boundaries and
registered object-manager restoration/replay before, during and after delayed
slot clearing. All13 pass with Monkey/Bloominator/touch/transient consumers and
mandatory startup60 in63437; its one stale anchor inventory passes corrected
73701. Actual placed Monkey graph remains qualified at320/352/400/528/800.
Strict controls remain green, but alternate60 spans and chain189/12,719/82,067
raw mismatches do not move. Sampled physical presence improves969→1055; native
status7 pending-delete versus engine clear at1055 still needs exact clock
attribution. The [existing audit](../../audits/trace/2026-10-14-s3k-monkey-dude-sst.md#shared-s3k-projectile-native-init-and-retirement)
distinguishes this local owner qualification from cold-route/pixel/audio parity
and the newly unresolved positioned title-art consumer errors.


### 2026-10-14 Act3 title admission follow-up

The new fixed-title graph now honors native Act3 continuation bypass through
existing LOADING carry state. Two internal destinations × actual production
presets320/352/400/528/800 pass independent owner/child admission and48-input
teardown negatives. Affected119 and PLC25 plus actual incoming DEZ7 pass;
both positioned art-lease errors introduced by the earlier fresh-title slice
are resolved without input/oracle changes. Original AIZ/initial HCZ/prefix2
remain green; alternate60 and chain189/12,719/82,067 raw-field frontiers stay
unchanged. [Native evidence and exact checks](../../audits/trace/2026-10-14-s3k-fresh-title-sst.md#act3-continuation-bypass--whole-graph-admission)
do not certify native screenshot/audio or whole-act parity.


### 2026-10-14 full-manager projectile follow-up

The complete manager now leaves native pending-delete projectile SST43 alive
at the coarse-X tail until its next dispatch. Two negative X edges plus four Y
controls, full-slot/collision-list restore and two replay cycles pass in the19
projectile checks; affected613 and guards111 pass. Actual original AIZ, initial
HCZ and both run prefixes remain green. Strict alternate60 grouped spans and
chain189/12,719/82,067 raw fields remain red. Sampled presence improves1055→1688,
where native cork-floor reused-parent allocation differs; second-entry ring/
flash order remains unresolved. [Exact source and evidence](../../audits/trace/2026-10-14-s3k-monkey-dude-sst.md#manager-dispatch-preserves-the-native-coarse-x-retirement)
separate local owner qualification from pixel/audio and whole-route parity.


### 2026-10-14 actual image spot evidence

Native/engine Monkey1680 and genuine AIZ2 shared-projectile6970 images are
captured and inspected; the old3224 `aiz-projectile` filename is a Bloominator
BODY and earns no projectile credit. Original movie/core hashes, actual provider
bounds, prepared/published SAT/palette and source clocks are retained. HCZ0/30
engine clips now resolve without fixture copies: native0 publishes the title,
engine0 the waterfall; native full-movie HUD carry differs from standalone
bootstrap. [Exact images and limits](../../audits/trace/2026-10-14-s3k-monkey-dude-sst.md#actual-native-and-engine-image-spots)
are bounded corroboration, not pixel/priority/waveform parity or joined fresh-
return title certification. No extra native wait or gameplay hydration was used.


## Cork native fragment graph — 2026-10-14

The placed Cork at($28C0,$047C) now retains its own SST as fragment0 and only
allocates N−1 checked higher siblings. Original-controller emerald-chain row1688
has the actual Tails break: source35+41..51 and all12 integer XY births match
the native aux record, including stationary Sonic's release. Independently
constructed native checkpoints cover pressure, old-velocity/fractional movement,
prior-render deletion and two-way recreation/two forward cycles; the component
camera edges cover320/352/400/528/800. A failed declared five-tick physical
approach was rejected and removed, rather than changing contact behavior.
Affected607 checks and111 source/rewind/timing guards pass on the owned Cork
source over `d8025e094`; strict original AIZ/initial HCZ/prefix2 remain green.
[Exact commands, negatives and limits](../../audits/trace/2026-10-14-s3k-monkey-dude-sst.md#cork-same-record-fragment-and-icz-table-follow-up).
Whole-act donor/roster/viewport physical contact, complete registered-world Cork
windows and native rendered-pixel/audio parity remain unqualified. Allocation
sampling improves1688→2133 but whole-chain and alternate AIZ frontiers remain red.


## Rhinobot native waiter — 2026-10-14

The placed Rhinobot's $20×$20 empty-map waiter now consumes the preceding full
XY render sign, holds the cleared priority/header until Init, and distinguishes
immediate waiter deletion, range-free release and Slotted next-dispatch clear.
Native original-controller returned-AIZ slot6 at($2820,$0320) stays dormant
1051..2133 and clears2154; the engine now matches those retained observations.
20 independent component camera/header/recreation cases span declared widths
320/352/400/528/800 and both native flips. The affected599 and guard111 checks
pass, with the original AIZ/initial HCZ/two-prefix controls still green.
[Exact scope and commands](../../audits/trace/2026-10-14-s3k-monkey-dude-sst.md#rhinobot-prior-render-waiter-and-native-range-phases).
Sampled allocation presence moves2133→2897; the alternate/whole-chain strict
frontiers remain red. This does not certify physical contact/registered-world
Rhinobot windows across products or native pixels/audio. Its charge/brake child
owners, slotted art/DPLC pressure and inherited nonnative dash timeout remain
separate source-conformance follow-ups.


## AIZ muzzle-flare native owner — 2026-10-14

Flare Init now precedes the ROM-backed raw cursor; F4 retains its final frame and
physical slot until the next dispatch. Its captured numeric parent3 reads live,
cleared and verified recycled headers with signed offsets/flip bits, and pure
recreation preserves birth metadata. The actual second returned-AIZ barrel pair
now uses19/20 at2897. Independent component19, existing actual-ROM napalm and
scalar/startup/SecondStrike consumers total619 passing checks; source/rewind/
timing guards111 pass on the exact owned candidate over8f7ec20a1.
[Native routines, matched negatives and commands](../../audits/trace/2026-10-14-s3k-monkey-dude-sst.md#aiz-barrel-flare-raw-lifetime-and-physical-parent3).
The five declared component camera widths are320/352/400/528/800, with two-way
recreation/two45-frame cycles; this does not extend full donor/team/product or
registered-world physical route qualification. Unknown nonempty parent headers
remain unsupported. Original AIZ/initial HCZ/prefix2 are green; alternate and
whole-chain strict frontiers remain unchanged red. Sampled segment2 allocation
advances2897→2910 (native-only17/21). Next callback allocation and shot birth
movement remain concrete separate owners; native rendered/palette/SAT/priority
and audio parity are not certified by these fields or prior-build spot images.


## AIZ shot native INIT follow-up — 2026-10-14

Stationary common/Falling Init and cleared ROM raw state preserve native birthY,
Pause/Launch cursor/timer and$60 underflow ordering. Independent11 component
cases plus existing consumers pass630; guards111 pass, with forced recreation
and two45-entry cycles at declared320/352/400/528/800 camera widths. This does
not expand full host/donor/team/world-route qualification. Original AIZ/initial
HCZ/prefix2 pass; alternate/chain strict fields remain unchanged red. Actual
segment2 shot18 birth now816; next missing pair17/21 remains2910. Pure cutscene
shot recreation/exact links and barrel callback remain required next owners.
[Native routines, negative attribution and exact qualification](../../audits/trace/2026-10-14-s3k-monkey-dude-sst.md#aiz-shot-stationary-init-and-cleared-raw-state).
Prior flare paragraph's shot-birth target is superseded by this qualified slice;
its next callback target and rendered/audio/full-product limits remain.


## AIZ shot exact live graph follow-up — 2026-10-14

Pure captured-spawn recreation and explicit exact parent/barrel ObjectRefs now
retain cutscene and fight shots independently of their camera-relative XY.
Nine new component cases plus existing consumers pass639; guards111 pass.
Moving metadata, both-way forced manager recreation, two45-entry cycles and
five declared320/352/400/528/800 cameras are covered. This supersedes the prior
shot factory gap, while full host/donor/roster/registered-world cold-route and
numeric cleared/recycled-parent pressure remain unqualified. The factory-only
change leaves ordinary dispatch unchanged; strict evidence remains scoped to
the preceding INIT source, and barrel callback2910 is required next work.
[Native links, exact negative and qualification](../../audits/trace/2026-10-14-s3k-monkey-dude-sst.md#aiz-shot-pure-recreation-and-exact-live-links).


## AIZ barrel wait callback follow-up — 2026-10-14

Native $1C zero/underflow now allocates on the callback dispatch, before the
fourth-shot signed-counter Return tail. Seven independent activation/threshold/
manager replay cases plus consumers pass646; guards111 pass. Five declared
camera widths and two-way/two45-pass snapshot cycles are component evidence,
not full viewport/donor/team/registered-world route certification. Original
AIZ/initial HCZ/prefix2 remain green; chain/alternate strict errors unchanged.
Sampled segment2 presence advances2910→2977, native-only19. The previously
listed delayed callback target is superseded; physical explosion-controller
creation, shared native byte39 alias and real cutscene FallingShot admission
remain source-backed next obligations. Rendered/audio limits remain separate.
[Native sources and exact bounded qualification](../../audits/trace/2026-10-14-s3k-monkey-dude-sst.md#aiz-barrel-same-dispatch-wait-callback).


## AIZ barrel byte39 follow-up — 2026-10-14

One native byte now supplies firing and drop-position cycling, including signed
Wait reads and unsigned wrap. Nine independent normal/flipped column/header/
replay cases plus consumers pass655; guards111 pass. Five declared component
cameras/two-way/two45-pass manager cycles retain the prior full host/donor/team/
registered-world limits. Original AIZ/HCZ/prefix2 pass; strict chain/alternate
errors and sampled native-only19 at2977 remain. This supersedes the prior byte39
alias obligation; physical Special explosion owner and cutscene FallingShot
admission remain required. No new rendered/audio conformance claim.
[Native source, negative and bounded qualification](../../audits/trace/2026-10-14-s3k-monkey-dude-sst.md#aiz-barrel-shared-native-byte39).


## AIZ physical Special explosion follow-up — 2026-10-14

The actual parent callback creates an independent SST owner for Special/Exp02,
with native Init wait, finite count, checked allocation before RNG, high-word Y,
child-init SFX and next-pass clear. Sixteen local callback/pressure/metadata/
act-clear/manager+real-RNG replay cases and existing consumers pass676; guards111
pass. Five declared camera widths/two45-pass cycles are component evidence,
not full host/donor/team/cold-route/registered-world certification. The previous
physical-controller omission is superseded. Original AIZ/HCZ/prefix2 pass;
strict fields remain unchanged red. Presence advances2977→3067 native-only21,
preceding3066. Real cutscene FallingShot and its explosion-family/pending-clear
remain required. Rendered/SAT/PCM and arbitrary recycled-header pressure stay
unqualified. [Native sources and exact qualification](../../audits/trace/2026-10-14-s3k-monkey-dude-sst.md#aiz-physical-special-explosion-owner).


## AIZ real FallingShot and copied Hitbox lifecycle follow-up — 2026-10-14

The cutscene selects the real FallingShot; Init clears its collision byte,
seven independent Hitboxes copy that role, and floor/F4 callbacks retain their
physical slots through final draw/touch before next-pass clearing. Full spawn
metadata and exact live links survive pure recreation. Sixteen new literal/
component/loaded-world vectors pass, alongside existing actual-ROM napalm4,
standalone7 and startup consumers.692 unchanged affected identities pass in
49960; seven repaired common-only family predicates pass84889 (runtime same),
not one699green invocation. Guards111 pass. Five component cameras and one
loaded-AIZ full registry/two45-pass replay retain cold-route/full viewport/
donor/team, numerical reused-parent and rendered/SAT/PCM breadth limits.

The preceding cutscene Falling/explosion-family omission is superseded. Original
AIZ/initial HCZ/two prefixes pass; strict fields remain unchanged red. Segment2
presence advances3067→3084, native-only18, preceding3081. A common-shot final
Obj_Wait marker (native18 B6 versus engine cleared) is the next confirmed owner.
[Native sources, exact bounded commands and outcomes](../../audits/trace/2026-10-14-s3k-monkey-dude-sst.md#aiz-real-cutscene-fallingshot-and-copied-explosion-lifecycle).


## AIZ common-shot final wait follow-up — 2026-10-14

Common SIMPLE shots retain their native final Go_Delete marker through Draw,
then clear on the next dispatch without movement. Their MoveWait has no local
screen cutoff. Eight independent zero/underflow/offscreen/graph/loaded-world
vectors and all previous699 consumers pass in one707-case focused invocation;
guards111 pass. Five component cameras and declared full-registry two45-pass
replay retain full cold-route/viewport/donor/team/rendered/audio and numeric
parent-pressure limits. The preceding common-shot marker obligation is closed.

Original AIZ/initial HCZ/two prefixes remain green; strict fields remain red and
unchanged. Numeric slot presence advances3084→3244, preceding3209, at the AIZ
transition context. Native-only24..37/engine-only4 need full pointer/scene-boundary
attribution; low code bytes do not prove old actor survival. No transition fix
or shared allocator/clock change is inferred. [Native owner, exact negatives,
commands and outcomes](../../audits/trace/2026-10-14-s3k-monkey-dude-sst.md#aiz-common-simple-shot-final-native-wait-and-physical-retirement).


## Native retained-scene handoff follow-up — 2026-10-14 local candidate

The previous3244 context omission is attributed and repaired locally:
AIZ1BGE_Finish retains physicalSST5..17; only active SuperTails stars102..105
receive object offsets. The cutscene graph retires through captured38bit4/code
markers and clears on the next dispatch. The transition floor likewise retains
its X7FFF/Delete_Current solid tail and status7 edge-balance suppression.
Debris Wait underflow swaps code without an early draw.827 affected/startup
cases and111 guards pass; five ROM-loaded production presets320/352/400/528/800
retain exact resource/slot/position identities and complete two45-frame full-world
cycles around receipt, marking and clearing. Native SuperTails four-slot graph,
full cold/donor/roster/rendered/audio breadth remain separate limits.

OriginalAIZ and initialHCZ pass; alternate returns its prior60 spans. Slot-key
presence advances3244→3887, preceding3858, native-only52/58. Former returned-AIZ
segment6 raw189 closes to0, but a new earlier results seam leaves the second
prefix red: segment4 rings111/0 at7589/raw51. Segment8 has raw1765/first6000 P2X
4997/4996; full chain still loses production ownership atinput68801/loadgen9.
This local candidate awaits the qualified paired RESULTS/core dependency and
matched composition, and is not an integrated or overall-green route claim.
[Exact native owners, rejected premises, commands and limits](../../audits/trace/2026-10-14-s3k-monkey-dude-sst.md#native-aiz-retained-scene-and-transition-floor-handoff--2026-10-14).


### Current retained results/title follow-up (2026-10-14)

Paired core is composed in d3ca6c022. AIZ results retain their native title SST;
real table children own reset/retirement through movement/render latches. Five
production presets pass full-registry forced recreation/two45-pass cycles and
ROM art, plus checked failure/partial-prefix/exact-parent cases. Affected137
and guards100 pass. OriginalAIZ/initialHCZ and both return prefixes pass;
segment4 rings51 errors→0. Segment8 raw1765/first6000 P2X4997/4996,
input68801/loadgen9 walk-stop and alternate60 spans remain. This updates the
preceding pending dependency/ring-seam claim; cold/donor/team/rendered/audio,
SuperTails and native pressure/cache limits remain.
[Native owner and exact evidence](../../audits/trace/2026-10-14-s3k-monkey-dude-sst.md#aiz-retained-resultstitle-sst-and-real-child-latches--2026-10-14).


Current follow-up (2026-10-15): optional physical title labels exposed an actual
hidden-monitor conversion SST leak. Native loc83760 keeps that SST occupied;
the Java replacement now detaches its obsolete handle before manager cleanup.
Negative52375 fails; five production-preset local manager/recreation/two45-pass
world cases plus three components pass51420. Final24540 passes37 including all
12 title/transfer graph cases and existing monitor consumers. Canonical45615
retains original AIZ/initial HCZ/both-prefix passes and now completes physical
labels without duplicate owners. AIZ5 raw1765 and returned HCZ input68801 stop,
alternate60 spans, broader cold/donor/team, header pressure and rendered/audio
limits remain open. See the owning audit's hidden-monitor section; no natural
cold-signpost completion is inferred from the declared local contact.

## Explicit JUnit obligation pilot (2026-10-15, candidate)

The standalone [pilot](../../../../tools/testing/check_route_obligations.py)
binds the existing AIZ1 and HCZ1 representative route, selected two-cycle rewind
and outgoing act-reload checks to an [exact expected inventory](../../../../tools/testing/aiz-hcz-route-obligations.json).
The 26 cases are independent AIZ1/HCZ1 checks, including HCZ horizontal-admission
rewind at the five widths already named by that test; they do not constitute a
continuous AIZ-to-HCZ route or certify the remaining act/configuration products.

```sh
python3 tools/testing/check_route_obligations.py --preflight --rom s3k=/absolute/path/to/existing/s3k-ROM.gen
python3 tools/testing/check_route_obligations.py --run --rom s3k=/absolute/path/to/existing/s3k-ROM.gen
```

The first command checks the canonical original-ROM SHA-1, committed input
fixtures and current source class/method references without executing tests.
The second also checks Java 25, queues exactly the six inventoried classes,
removes only their required `slow-suite` exclusion, verifies fresh XML case
identities and removes the temporary reports even on failure. No opt-in breadth
properties are needed by these six classes. A missing, skipped, failed,
duplicate or unexpected selected identity fails the lane. Existing reports can
be inspected with `--reports DIR`; the caller must supply fresh reports from
the exact tested build, command and fixtures. The tool does not infer their
build identity or freshness. Enum inventory bindings accept plain constants
only; constructor arguments, bodies and other unsupported declarations fail
closed before Maven. Integer sources bind to the selected method's own annotation,
ignore comments/literals and reject unsupported expressions. Ordinary developer skips and unrelated report identities remain
unchanged. The general LTS-04/LTS-05 migration remains open.

Observed on the remediation candidate at base `1f612ff7271d175ea17eb775e786845d5b2ee12a`:
all **26 exact pilot cases passed**, with zero failures, errors or skips
(Maven execution 93 seconds; queue wait is recorded separately). This qualified
the parameterized XML identities. The later annotation-binding hardening retains
those same identities and passes 24 Python safety checks plus canonical
preflight. See the [task record](../../plans/2026-10-15-architecture-debt-remediation.md#runtime-validation-handoff-2026-10-16)
for commands and limits. This is bounded pilot evidence; remaining matrix
obligations and general enforcement stay open.

## AnPal_AIZ1 gate, carried read and branch order — 2026-10-17

AnPal_AIZ1's counters+$02 cycle (the water colours on line 4, 12-14) now follows the
ROM's `Palette_cycle_counters+$00` gate (3217) instead of `Level_started_flag`. The plane
intro sets the gate at Sonic's x `$13D0` (loc_67712), and the AIZ1 Knuckles cutscene clears
it on exit (loc_61F22). Both writes take effect after that frame's palette call. A carried
fire-branch value is read before it wraps (3219-3223), and the fire/normal choice uses
AIZ1_Resize's decision from the previous frame (loc_1C46E). The counters belong to the
shared AnPal bank, so AIZ2 inherits the corrected phase. Tests:
- `TestS3kAiz1AnPalBoundaries`: old-source red 2/2.
- `TestS3kAiz1AnPalGateWrites`: object phase, two restore/forward-replay cycles and the
  fresh-load clear.

Native trickle equality across the act change is recorded in the
[AIZ2 matrix](s3k-aiz2.md#aiz1-boundaries-behind-the-inherited-phase--2026-10-17). The
Knuckles AIZ1 start has no plane intro, so its gate stays clear; the witness below
compares it with native.

### Knuckles AIZ1 start witness — 2026-10-17

Native: the no-write harness on the Knuckles complete-run BK2 from its AIZ1 entry
(frames 810-1110; frame 810 is Level_frame_counter 1). Engine: a headless Knuckles AIZ1
boot driven by the same BK2. Paired by Level_frame_counter 1-300:
- The AnPal bank is equal on all 300 frames. counters+$00 stays clear, as no plane intro
  runs, and counters+$02 advances with every normal run.
- The AnPal_AIZ1 destination words are equal on 279. Frames 1-17 are the level fade,
  which native writes into `Normal_palette` and the engine presents separately.
- On frames 35-38, native shows L4c12-14 at the base colours. AIZ1_Resize's camera-`$1308`
  palette reload reaches `loc_1C4A6` (sonic3k.asm:38933-38935) with `PalID_AIZ`.

Fixed 2026-10-17 in `Sonic3kAIZEvents`:
- The non-intro start keeps its `Pal_AIZ` preload but no longer marks routine 0's
  `$1308` reload done.
- The reload adds the `Player_mode` 3 `word_4FAE4` colours at line 4 colours 8-11
  at `loc_1C4A6` (sonic3k.asm:38936-38941).
- Knuckles' AIZ1_ScreenInit colours (`Adjust_AIZ1Chunks2`, 104337-104338 and
  104498-104502) go to the Target palette and the level palette.
- The engine-only routine-4 palette re-apply now runs only when the plane intro ran. ROM
  routines 2 and 4 load no palette, and on non-intro starts the re-apply wiped those
  colours on the first frame.

`TestS3kAiz1MainPaletteReload` derives the expected words from the ROM's `PalPoint` entry
and `word_4FAE4`. It covers Knuckles across the camera boundary with the complete-run
input, a Sonic control, two restore and forward-replay cycles, and a fresh load. It fails
2 of 3 on `9183561ea` sources: Knuckles' colours are absent before the boundary, and no
reload happens at it. With the change, Normal_palette lines 2-4 equal native on all 38
counters from 23 to 60, the boundary frames included. Evidence:
`spot-checks/aiz-palette-bank-v4/`.

Evidence and native pictures (`native-knux-aiz1-lfc34/35/39`):
`spot-checks/aiz-palette-bank-v3/`.


## Physical miniboss control follow-up — 2026-10-17 R3

The [AIZ2 R3 record](s3k-aiz2.md#physical-miniboss-handoff-and-alternate-ring-blocker--2026-10-17-r3)
keeps matched R1/R2 attribution and the complete native handoff correction.
Final1878 runtime passes original AIZ20463 rows, exact four standing rows/all20
assertions and the two-special-stage prefix;77 focused cases include twice-forced
full-world recreation. The distinct alternate remains UNQUALIFIED:11 ring errors,
first13740 rings1/2, ten newly exposed spans without native ring-position/writer
evidence. Native four-debris/full-SST, missing aux, configuration/BK2/cold/fullchain
limits remain; this is no act or integration certificate.

## Real configured frontend inlet — 2026-10-21 (RED)

Historical pre-fix evidence at `7d7fc8b7c`; the
[production correction below](#configured-frontend-backend-retention--2026-10-21)
qualifies the unchanged control's complete continuation.

`TestEngineConfiguredHeadlessStartup#realS3kConfiguredFrontendLaunchesFreshAizThroughOrdinaryInput`
uses a non-overridden Engine, actual ROM catalogue/detection, headless graphics,
caller-owned null audio, standalone temporary configuration and a blank temporary
save root. The original locked-on World ROM is SHA-1 checked. Its declared route
is NTSC, native 320px, donor off, Sonic with CPU Tails and intros enabled; legal
and engine master-title screens are disabled as in the authenticated runner.
Ordinary logical input drives the existing loop/presentation inlet. There is no
zone boot, state hydration, forced mode, clock/RNG/position write or ready override.

On runtime source `839ff7615abf718595cd04fa7344a5c86a523042`, the final pre-fix case failed
immediately after configured startup: the supplied `NullAudioBackend` had become
`LWJGLAudioBackend`. `Engine.initializeGame:1151` calls
`preparePresentationForLaunch:2268–2271`, which unconditionally replaces the
backend when audio is enabled. The six existing probe-engine startup tests pass;
their `initializeGame` override bypasses this real owner. The new identity
assertion was retained until production was corrected; disabling audio or
reinstalling a test backend would conceal the failure.

An earlier test iteration reached real title ACTIVE, normal Start to DataSelect,
NO SAVE launch, a new world/context retaining the pinned ROM source, fresh AIZ
Level and matching completed-load generation/cause receipt before failing the
same backend identity check on the attempted first level iteration. The final
fail-fast control preserves those later assertions plus the ordinary player/object
pass and B-edge assertions, but they remained unqualified on its final pre-fix source.

The final pre-fix command selected 106 cases across 11 actual classes: 105 passed,
one failed, no errors/skips. Both classes named `TestSonic3kLevelLoading` ran.
All four mandatory S3K controls and existing runner/input/title timing controls
passed. The exact command, source epoch and failure are in the
[dated completion plan](../../plans/2026-10-13-s3k-playable-completion.md#real-rom-configured-frontend-control--2026-10-21-red).
This is no startup pass, act certification or integration certificate. Native
reset/row0, region/SRAM equivalence, masked initial decode duration, VInt/movie-row
association and the eleven pre-run jobs' continuous identity remain open. The
title timing owner is private and separate from gameplay; no public observation
of its prepared work was invented. The native320 master-title START-layout and
hub capture-chord negatives are unchanged, separate obligations.

## Configured frontend backend retention — 2026-10-21

The same complete test, byte-identical to `7d7fc8b7c`, now passes. The production
change is confined to `Engine.preparePresentationForLaunch`: an audio-enabled
configured headless session uses `ensurePresentationSink()` on its already
initialized caller-owned backend. Interactive launches retain strict
`setBackendForLaunch(new LWJGLAudioBackend(...))`; subsequent mod-session setup
still runs. The existing ownership flag selects the branch, without a new API,
global mode, backend-class predicate or change to teardown/failure handling.

On runtime source `839ff7615abf718595cd04fa7344a5c86a523042` plus this correction,
the real-ROM case actually passes title ACTIVE, Start to DataSelect, NO SAVE to
fresh AIZ, pinned-source/new-world/Level/roster identity, completed generation-1
ORDINARY receipt, the first ordinary player/object body, a B edge and public
session cleanup. Configuration is the single NTSC/native320/donor-off/Sonic+CPU
Tails/intros-on case above. No test fixture or gameplay state was substituted.

Affected validation passed **138 distinct cases, no failures/errors/skips**:
the primary selection ran 128, backend lifetime and DataSelect patch resolution
ran nine, and the exact backend bypass guard ran one in a separate fresh JVM.
This includes all six older startup cases, the existing runner/input/title
controls, all four mandatory S3K controls, strict interactive launch selection
and external-content presentation/failure lifecycle checks. Actual XML identities
and skips were inspected; consumed reports and temporary output were removed.
Commands and source pins are in the
[dated plan](../../plans/2026-10-13-s3k-playable-completion.md#configured-frontend-backend-retention--2026-10-21).

This qualifies the configured production graph only. Native reset/row0,
region/SRAM equivalence, the interrupt-masked initial art decode, movie-row/VInt
association and continuous identity of all eleven pre-run jobs remain open.
The title's private timing owner was not observed through a fabricated API.
There is no native pixel/audio-output, long-route, rewind, alternate viewport,
donor/team or whole-boot parity certificate. The unrelated hub START-layout and
capture-chord negatives remain unchanged. Root owns integration and broader checks.

## Collapsing platform replay check

The 16 December run used
`-Ptrace-replay -Dtest=TestS3kAizTraceReplay#replayMatchesTrace` for the
armed start and the segment runner for the other five starts. All six
passed. The sign and stub both left on 9,045 in the armed recording.
The dedicated test also covers the final unpolled work that the
segment runner leaves pending. See [Act 2](s3k-aiz2.md#first-falling-fragment-16-december-2026)
for the first fragment's fall. These are replay and object checks at
the recorded width.

Separate `NATIVE` captures started Sonic and Tails 88 pixels above
the ledges at (`$1D70`, `$3F2`) and (`$2470`, `$3B0`), at widths 800
and 400 respectively. Land, then jump left as the platform collapses.
On `e7cf395d30` both ledges reappeared on the right after the last
piece fell. The [margin check](s3k-hcz1-sonic.md#broken-bars-in-native-widescreen)
also covers the opposite edge, respawn and rewind. Other routes and
the rest of the widescreen artwork remain open.

## Custom damage flash phase — 2026-11-02

The custom palette owner now reads the 32-update hit counter before decrement,
matching the ROM palette-copy tail. It writes the final normal row before
collision re-admission. `TestMhzMinibossPaletteFlash` checks every palette row
and countdown value for AIZ1 and both HCZ bosses through the public update.
Existing route, donor/team/viewport and native pixel qualification gaps remain;
this local correction does not renew whole-act certification.

## Knuckles and rings after a fatal hit

The 16 December check uses the second Angel Island segment in the
Knuckles Super Emerald campaign. The lead dies on row 4,194. Slot 27
has already moved to (829,679) with velocity (−196,−932). On 4,195
the player continues falling while that ring stays put. Executing its
routine again moved it to (828,675) and changed its vertical speed
to −908. The error continued for 32 rings over 141 completed passes.

Process_Sprites (sonic3k.asm:36005-36014) reads the primary routine
before dispatch. Routine $C and competition take the full turn.
Otherwise, from routine 6, loc_1AB0E (sonic3k.asm:36040-36046)
runs slots 0–3 and 94–109. For slots 4–93 sub_1AB1A
(sonic3k.asm:36051-36060) retains the visible sprites. The fixed
owners and player still run.

The independent replay passed all 5,174 rows. Comparing the original
power-on movie by input and occupied slot now matches 5,344 physical
and 4,608 completed moving-ring observations. The preceding check
matched 96 completed observations. This is an object-motion comparison.
The earlier camera result above covered a different property.

The current full campaign also crosses the reload on the development
base. Other death causes, alternate widths and final sprite pixels
remain outside this ring comparison.

## Music ownership follow-up (2026-11-02)

The [cross-game music audit](../../audits/2026-11-02-music-transitions.md)
records corrected native request IDs and/or level-restore selection affecting
this route. Restoration selects the apparent playlist and P1 invincibility at
the native boundary. These local checks do not requalify this matrix’s inherited
route, viewport/donor/team, lifecycle or audible-comparison gaps.

## Screen-event publication maintenance — 2026-11-16

The [AIZ publication audit](../../audits/2026-11-16-s3k-aiz-event-publication.md)
records the AIZ1 ownership/rewind checks, matched route comparisons and AIZ2
forest-loop picture preservation. Existing character, donor, team, viewport and
native pixel obligations remain open; this local change does not certify an act.

## Parked partner after a timeout (16 December 2026)

On the native Sonic and Tails recording `aiz1_to_hcz_fullrun`, the
offscreen timeout leaves Tails at `($7F00,0)` on rows 16217–16242.
His status keeps the left-facing and airborne bits (`$03`). He
returns on 16243. `TestSidekickCpuDespawnParity` also exercises the
opposite unsigned X ordering, movement lock, spin dash and ground speed
gates, loss of the ridden object and the ordinary follow path.

These checks cover a CPU state transition and the observed approach
on that recording. Other deaths, configurations and full campaigns
retain their separate route obligations.

## Saved-return bootstrap — 2026-12-01

`TestLevelEntryProvenance#savedAiz1EntryLoadsWithoutThePlaneIntroWhenIntrosAreEnabled`
drives a declared Sonic-and-Tails saved return through production level loading
and the first object pass. It checks the bootstrap mode, the absence of the
plane actor and movement custody after the first step. The ordinary intro stays
covered by the opening Sonic-and-Tails segment. Return coverage is bounded to
the normal viewport and team, through the rock contact. Retained placement
state and broader return-world and presentation coverage remain open.

[Lane replay results](../../../status/trace-frontier-log.md#aiz1-saved-return-bootstrap--2026-12-01)

### Star-post death return

`TestSonic3kBootstrapResolver#resolvesPostIntroBootstrapForAizStarPostDeath`
loads AIZ1 with intros enabled, verifies that a zero checkpoint index still
selects the intro with an activation mark present, then reloads through the
production checkpoint-death path. The saved index selects the post-intro load
block and the recreated AIZ event handler skips the plane. `LoadLevelLoadBlock`
(`sonic3k.asm:9737-9746`) and `SpawnLevelMainSprites` (`sonic3k.asm:8143-8158`)
both test `Last_star_post_hit`.


### Scroll lock on the dead player dispatch

`TestMainDeathVerticalWrap#killAllowsScrollUntilTheFirstDeadPlayerDispatch`
checks the camera on a fatal hit and the ensuing death dispatch for Sonic,
Tails and Knuckles. It also exercises both Sonic 2 cases as controls.
`Kill_Character` enters routine $06 (sonic3k.asm:21172-21195).
`loc_17CA2`, `loc_123AA` and `loc_157C8` call `sub_123C2`
(sonic3k.asm:24578-24588), which locks scrolling during that routine.

The Knuckles Super Emerald campaign reaches the same death and removes all
142 comparison errors from its second AIZ visit before the existing reload
boundary. The opening Sonic-and-Tails replay and the AIZ1 skip controls also
pass. The full campaign and broader death-path presentation remain open.

[Lane replay results](../../../status/trace-frontier-log.md#s3k-death-camera-dispatch--2026-12-02)

## Release route checks (2026-12-16)

The [local release pilot](../../../project/release-publishing.md#local-exact-candidate-rom-qualification)
restores an independent native Sonic and Tails entry at 320. It checks
the Act 2 reload, replays seven live rewind windows twice each and
checks restoration across the outgoing boundary. The pilot ends here.
Continuous play into Hydrocity and other teams need separate evidence.

## First level update in a replay with a recorded load (2026-12-17)

The bridge test in `TestS3kAizTraceReplay` compares the level counter
on full updates from the recorded load through the normal bridge. It
keeps the existing checks on the player, the bridge and the contact slot.
`TestTraceReplaySessionBootstrapClockParity` also checks the opposite
case where the first row already belongs to gameplay. These cases
exercise the level counter. They do not check the interrupt count during
the preceding load.
