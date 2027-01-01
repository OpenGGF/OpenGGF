# S3K LBZ act 2 — native Knuckles final route

[Recorded route, December 2026](../trace/2026-12-14-five-game-trace-validation.md).
The paired EggRobo art requests must retire separately. The test follows the
final explosions and the remaining Big Arm children through the player fall
and handoff.

The older Sonic and Tails movie also checks the turret trails. A trail
behind a left-moving bolt starts to its right and finishes its animation
outside the camera. When the turret breaks, debris keeps its slot through
the last draw. The second spilled ring returns at row 43217.

Launch Base act 2, ROM zone 6/act 1, locked-on Knuckles. This local correction
ports the actual placed `$CD` prelude. It does not certify all act traversal,
Sonic/Tails final routes, donors, teams or pixels. The qualifying lane is
`bugfix/ai-s3k-finish-lbz-knux-dev`, based on pinned `2e992da7d`, with the
coherent MHZ intro prerequisite `d33f8e63b` (local mirror `ac219d5f9`) and the
scoped LBZ correction. The unchanged first-negative baseline remains in
`ai-s3k-finish-lbz-knux`. Current evidence covers all five preset admission and
rewind checks, the positioned native CD → CA → CC → carrier → released MHZ
composition and mandatory S3K startup checks. Full cold LBZ traversal remains
unqualified.

| Obligation | Contract and setup | Evidence | Remaining scope |
|---|---|---|---|
| ENTRY: native upper-route placement | Actual decoded LBZ2 record `$4410,$8440,$CD,$00`; declared boot centre `$43A0,$03E0`, no boss/camera/runtime writes after boot | `TestLbzKnuxPlacedEntryHeadless` requires real placed owner, noncollidable prelude and Boss_flag | Five resolved presets pass; cold LBZ1 → 2 arrival open |
| Camera/event gate | `word_72FEA` admission rectangle then destination lock; independent native music/Y/X bits | Same test requires bounds X `$4300`, Y `$328`, same SST through CD→CA, nine-health CA and native upward activation | No donor/team breadth yet |
| REWIND: placed prelude and CA graph | Entire gameplay registry capture, exact restore and 45/30 ordinary dispatch replay | Same test; no fitted clock, health or position values | Gate/CA graph and CC graph replay pass; fresh load history isolation passes in the positioned composition |
| Native CA→CC fight | Existing CA nine-hit owner allocates CC after rising to CameraY−`$50` | `TestLbzFinalBoss2ProductionRoute` now waits for actual placed CD and its native gate, then retains ordinary-touch nine/eight-hit oracles; player pinning remains positioned component setup | CD-composed positioned fight passes; cold ordinary-input boss approach remains open |
| Capsule/results/floor/carrier→MHZ | Real capsule opens through ordinary contact; native carrier tests P1Y against FAB0+`$200` then requests `$700` | The same positioned composition consumes the native carrier request through fresh MHZ load, live P1/camera ownership, P2 retirement, history isolation and 16 ordinary Right inputs | Released MHZ ownership/control and history isolation pass; cold LBZ controller route remains open |
| Visual/asset ownership | Existing native RobotnikShip and PLC `$71`; no disassembly-runtime fallback | Reused ROM/event/art owners; invisible CD prelude cannot queue CA draw before init | Offscreen/native pixels and full-route drawing pending |
| Lifecycle/breadth | Every currently supported aspect resolves/actualCamera.width asserted: 320/352/400/528/800 | Short admission test enumerates `WidescreenAspect`; native/off, Knuckles solo | Donor cross-product, teams/duplicates, death/restart, complete traversal and alternate arrivals inherited gaps |

## Knuckles cockpit

1 January 2027. The first turret ship uses `Obj_RobotnikHead3` and the
four EggRobo mappings on Knuckles' route (sonic3k.asm:136253-136287).
When it falls, the defeated head stays with it. The
[Knuckles movie](s3k-icz-act2.md#knuckles-boss-comparison) checks the
first fight and Big Arm separately. The latter already had its own
EggRobo. Keep the two art requests independent.

The rising ship draws in front of the ramp. Its pilot copies the high
art bit (sonic3k.asm:136261-136267). Keep that plane separate from the
individual sprite queue priorities in sonic3k.asm:153219-153265.
`TestLbzFinalBoss1LaunchRewind.risingTurretAndPilotStayInFrontOfTheRampAfterRestore`
checks both on the initial turret graph and on restore. In rows 910–1059
of `lbz_2`, the 16×16 box centred on the native pilot matches on 111 of
150 frames, up from none with the same pilot behind the ramp. Row 910
went from 244 differing pixels to zero. The remaining 39 frames differ
by 338 pixels in total. This check covers the head area only.

## Native owner and rejected shortcuts — 2026-10-13

The actual shipped placement block is byte-for-byte present at ROM `$1F065C`;
its CD record at `$1F11CC` is `44 10 84 40 CD 00`. The high Y bit controls
vertical placement eligibility, not character filtering. The factory's
unconditional placeholder was a reachable owner gap. The lower Sonic/Tails
restart staging dynamically creates CA; it does not replace this upper
Knuckles route. Manually spawning CA in a component test is therefore not a
qualification of the real arrival.

`Obj_LBZFinalBossKnux` reads the first `word_72FEA` record
`(0,$428,$4280,$4380)` through unsigned `Check_CameraInRange`. `sub_85D6A`
consumes the following lock record `($328,$328,$4300,$4300)`, sets Boss_flag,
fades music and seeds 120. `loc_85CA4` independently completes music, Y and X;
`loc_7304C` changes only the same SST code pointer. CA init runs on its next
dispatch and retains the negative music timer. Its ordinary `Obj_Wait` then
starts the upward shuttle. The former unconditional Knuckles activation return
was another real blocker. The candidate reuses the existing shared native gate
and current CA/CC child graph; it adds no scene/frame/fixture-dependent rule.

The FAA2 clear belongs to CD before PLC `$71`, not CA init. FAA3 has no current
LBZ semantic consumer; no artificial raw RAM authority is introduced. Existing
`loadLbzBigArmPostGatePlc` is the injected event bridge for the same PLC list.
`sub_7302E` raw extra-art list is called later by CC defeat, so submitting it at
CD entry would invent an earlier upload.

The first bounded camera audit incorrectly inferred native 160px tracking
from the absence of LBZ's arena opt-in. Actual `Camera.updatePosition(force)`
uses `DeadzoneGeometry.rightEdge(width)=width/2`: the ordinary wide camera is
already projected. Raw 800px cameraX at the same declared approach would be
`$4210`, outside native admission `$4280`; blindly retaining it would stall.
The candidate instead compares `NativeViewportFraming.nativeLeft`, opts the
admitted final route into the existing semantic centred-arena contract and
captures that choice in LBZ runtime flags. Native wall words stay `$4300` while
visible camera becomes `$4300−inset`; CA/CC native camera reads consume that
same view through the retained flag. Other LBZ paths retain their policy.
The five-width short check requires actual projected camera and same native
arena after restore/replay. This correction follows production geometry,
not width-dependent fixture coordinates.

`loc_7498E` reads live `_unkFAB0` seeded from the second record, so its native
minimum is `$328`, giving carrier release Y `$528`. The old ROM-data helper/test
read the first admission word 0 and claimed carrier threshold `$200`. The
candidate corrects that source selection and its explicit native oracle;
coordinates are not fitted to an observed fixture.

The first build-only compile failed on an unchecked `RomAccessor` IOException.
The corrected reader throws an explicit native-asset failure without fallback.
Combined `test-compile` passes at 17:56:29 BST in 71 seconds (3847 main and 3826
test sources). At this first compile, actual queued behavior/replay results were still
pending; compilation is not a route pass. Focused actual-placement selectors use the absolute supported
locked-on ROM property and the main-workspace updated Maven wrapper from each
intended worktree. No broad smoke request is owned by this lane.


The unchanged baseline first-negative request 90199 executes the five actual
placement cases at 18:01:55 BST: 5 failures, 0 errors/skips, all at the same
native owner type check (actual `PlaceholderObjectInstance`). The matching
first candidate 67262 executes at 18:03:54: 5 failures, 0 errors/skips, all at
exact CA graph restore after native admission/gate/activation succeeded at
every width. Fourteen managed children disappear because the common child
recreator returned null with no graph owner. Pure shells correct this; no
gameplay init, child allocation or RNG consumption runs in reconstruction.

The shell candidate compiles at 18:10:07 in 66 seconds, then focused 55118 executes
at 18:11:44: 35 cases, 0 failures, 5 errors, 0 skips. The 24 CA unit, 3 ROM-data and
3 KosM-owner cases pass. Every placed-width restore now retains the child
slots but forward replay raises `RobotnikHeadChild.boss == null`. Structural
field names are explicitly transient in the default policy unless their exact
owner field is registered; Big Arm already registers its parent/sibling edges.
The correction adds only the four corresponding CA parent/segment/head
`CAPTURED` entries, so phase-two object IDs relink exact native slots. This is
an identified semantic dependency, not nearest-parent or geometry-based fitting.
The corrected graph gate is qualified below.


The corrected exact-link candidate 69857 passes at 18:15:06 BST: 57 tests, 0 failures,
errors or skips. The five actual-placement width cases all pass the complete
native admission/gate/activation and exact gate/CA graph restore-forward
checks; the remaining 52 cases check compact capture, schema and exact policy
contracts. Exact command from the candidate tree:
`python3 "$OPENGGF_MAIN_ROOT/tools/testing/maven_queue.py" --lean -Dmse=off -Dtest=TestLbzKnuxPlacedEntryHeadless,TestRewindPolicyRegistry,TestRewindSchemaRegistry,TestCompactFieldCapturerPolicy "-Ds3k.rom.path=<absolute supported ROM>" test`.
The 30 prior CA unit/ROM-data/KosM-owner passes remain applicable to their
unchanged behavior; only the four exact identity policies were subsequently
added. This is bounded placed-route verification, not a cold act or pixel pass.

Root qualifies the supported locked-on MHZ intro prerequisite in `d33f8e63b`
(93 focused cases, 0 failures/errors/skips) and supplies it as a coherent
dependency; local mirror `ac219d5f9` cherry-picks cleanly under the candidate
build lock. The inherited positioned fight diagnostic now waits for the
actual ROM-placed CD and native gate rather than allocating CA manually. It
retains all 9/8 ordinary-touch hits, capsule/results/floor/carrier assertions,
then advances this same native carrier through actual fresh MHZ load, history
isolation, released live P1/camera/roster and ordinary controller movement.
Player pinning remains explicit component setup; this does not become a cold
Knuckles campaign claim. That composed gate and mandatory S3K startup checks
execute as request 22955, with the test-only input correction and final result
recorded below. Upstream develop updates announced subsequently remain
for coordinated integration after this frozen candidate's gate; they are not
applied to a live tested tree.


## Final focused qualification — 2026-10-13

Request 22955 completes at 18:25:57 BST: 77 tests, one failure, zero errors or
skips. The ten CC graph cases and all sixty mandatory AIZ/bootstrap/decoding/
level-loading cases pass. Six of seven positioned production-route cases also
pass. The remaining case reaches actual CD admission, CA/CC defeat, capsule,
results, floor change, carrier departure and released fresh MHZ ownership; only
the new final controller-movement assertion fails. Its new `Bk2FrameInput`
argument mistakenly put the Right mask in `frameIndex`, submitting neutral P1
input. Correcting that declaration to `(0, 8, 0, false)` changes no runtime,
route placement, boss state or destination oracle.

The exact failed identity
`TestLbzFinalBoss2ProductionRoute#realCapsuleResultsFloorAndCarrierCompleteTheKnucklesRoute`
then passes in request 54576 at 18:27:54 BST: one test, zero failures, errors or
skips. This supplies the changed test's result; the other 76 unchanged cases are
not repeated. Together with the 57-case exact-link gate above, the selected
placed-entry, graph, positioned carrier composition and mandatory startup
coverage is qualified. It is not a cold LBZ campaign, donor/team, death/restart,
pixel or broad smoke claim.

Commands from the intended candidate tree (`OPENGGF_MAIN_ROOT` names the
main checkout; the supported ROM placeholder is replaced by its absolute
existing path):

```bash
python3 "$OPENGGF_MAIN_ROOT/tools/testing/maven_queue.py" -Dmse=off '-Dtest=TestLbzFinalBoss2ProductionRoute,TestS3kLbzFinalBoss2GraphRewind,TestS3kAiz1SkipHeadless,TestSonic3kLevelLoading,TestSonic3kBootstrapResolver,TestSonic3kDecodingUtils' '-Ds3k.rom.path=<absolute supported ROM>' test
python3 "$OPENGGF_MAIN_ROOT/tools/testing/maven_queue.py" --lean -Dmse=off '-Dtest=TestLbzFinalBoss2ProductionRoute#realCapsuleResultsFloorAndCarrierCompleteTheKnucklesRoute' '-Ds3k.rom.path=<absolute supported ROM>' test
```

Final combined integration must retain upstream AIZ `standingPlayers` capture
and the four exact CA graph-edge policies together. The later upstream AIZ
source changes are lead-owned integration work and were not silently added to
this frozen, focused-tested candidate.


## R13 native launch row pointers and rewind — 2026-10-17

loc544C6 reassigns BG pointers row2→0 and row3→1; actual ROM BG width4 is
independent of the154-column FG map. The old byte copy corrupts overlapping row
storage. A short production-ROM owner test fails at8EF8/8F00 before repair, then
requires only the exact two pointer words to change. Source bytes stay unchanged;
live source-row mutation updates both aliases and the collision descriptor.
Two forced whole-world recreations restore every registry key and replay the
mutation plus two ordinary forward ticks exactly. The existing launch-signal
control uses the real four BG columns. Three affected LBZ controls pass inside
86 focused checks;118 affected source/authority/rewind guards pass, no skips.
Root's exact-hash source inspection has no material finding. No full LBZ route,
new native picture or broader product breadth is certified. [Commands and owner
limits](../../audits/trace/2026-10-14-s3k-monkey-dude-sst.md#r13-residency-smoke-regressions-native-row-pointers-and-ddz-fixture-entry--2026-10-17).

## Music ownership follow-up (2026-11-02)

The [cross-game music audit](../../audits/2026-11-02-music-transitions.md)
records corrected native request IDs and/or level-restore selection affecting
this route. Restoration selects the apparent playlist and P1 invincibility at
the native boundary. These local checks do not requalify this matrix’s inherited
route, viewport/donor/team, lifecycle or audible-comparison gaps.


## Camera-admitted end-boss art ownership — 2026-11-02

`TestLbzEndBossKosOwnerRewind.cameraRangeGateDefersBossArtUntilItsFirstAdmittedDispatch`
places the launcher just beyond the native camera edge (`X=$3B21`), verifies
no KosM ordinal is submitted in construction or an unadmitted update, then
moves to the inclusive edge (`X=$3B20`) and requires exactly one submission.
Existing pending/ready whole-world recreation and missing-owner controls use
an explicitly admitted camera (`$3900,$0460`), preserving the original handle
and failing closed rather than manufacturing replacement work.

The owning sequence is `Obj_LBZEndBoss` (sonic3k.asm:153420-153434),
`Check_CameraInRange` (sonic3k.asm:180524-180554), then
`loc_73906` (sonic3k.asm:153440-153456), at pinned reference
`8b2cf3c4178f`. The camera check rewrites the native
object dispatch once admitted. The worker's local commit `c839a6bde` passes all
24 focused boss/rewind checks and advances the standalone Knuckles trace from
249 to239 errors, with both comparison gates reached and zero skips. Art source
`$376542` → VRAM `$84A0` is unchanged; this corrects submission ownership, not
physical queue timing or art decoding.

The lead control first failed when a construction-admitted ready owner was
left pending after the camera exited before the first ordinary update. The
service gate now recognizes an existing art ordinal without admitting new
work out of range. Combined verification passes all25 boss/rewind cases within
322 functional checks, zero skips; the standalone replay remains239 errors
(232 physics/seven animation), gate reached. Cold traversal, full roster/team,
donor/viewport and native presentation breadth remain inherited gaps; this
does not certify the complete act.


### EggRobo-head producer follow-up — 2026-11-02

Native head initialization now submits the Knuckles-only module once via the
global pattern owner, selected by actual main-player identity. Behavior tests
cover one-time submission and a Sonic-main adversarial control; graph rewind
includes the initialized child flag. Worker `86ea57690` removes exactly seven
queue records at858–859, advancing239→232 errors. Composed candidate `578f985cc`
passes177 functional cases with zero skips and the two known replay failures;
the complete232-error LBZ profile matches the worker candidate. Row1454's missing
Big Arm archive$376874 is the next queue frontier. Rings55/0, movement945 and
unmatched completions6313 remain open. Inherited route, roster/team, donor,
viewport and presentation gaps remain; this is not full-act qualification.


### Big Arm INIT producer follow-up — 2026-11-02

`f0862ebaf` restores native module submission after palette loading and before
head creation. A production-route witness pins allocation-before-INIT, exact
source/destination, and restored initialized ownership without resubmission.
Worker55 controls pass with zero skips; full replay stays232 errors, every
record and coverage unchanged. This proves the component omission without
explaining row1454's absent source$376876. Actual Big Arm creation/INIT dispatch
needs observation; carried rings, movement945 and completion6313 remain open.
Inherited full-route and roster/donor/viewport/presentation gaps remain.

Composed candidate `526f8ba24` passes80 controls, including timing-authority
guards, with the known LBZ replay failure and zero errors/skips. Its complete
232-error profile matches the worker, including fields, values, spans and gate.
The independent glide candidate passes273 controls with its two known replay
failures; no unchanged broad suite or chain was repeated for Big Arm admission.

## Shared reload frame ownership (2026-11-03)

`TestS3kActTransitionFrameOwnership` adds a positioned Act 1 → Act 2 reload,
then steps the next production gameplay row and repeats it after two restores.
It checks oscillator advancement and the captured object, sprite and level owners;
the frame-boundary reload must not publish a second in-frame rewind marker.
CNZ/LBZ also retain direct in-frame transition-owned oscillator marker controls.
The seven shared cases passed in the focused run; this does not qualify cold
reachability, live rewind-floor recording, other configurations or complete routes.
Those inherited obligations remain open. See the
[shared ownership design](../../designs/2026-11-03-seamless-request-retargeting.md).


### Independent phase-one explosion lifetime — 2026-11-03

Wave-5 carried entry reaches boss retirement at traceIndex1454 and exposes the
explosion shower's invalid reference to the deleted phase-one boss. The shower
now owns only its copied position/controller and injected services. A short
witness captures after boss deletion, reconstructs fresh shells and compares
forward snapshots. Existing graph and required S3K checks pass. The full replay
now reaches its6,444-row gate with6,309 gameplay comparisons and263 divergence
records, first rings56/55 at76; parity remains red. The initial diagnostic abort
was `ExplosionShowerChild#boss`, not the earlier lane's muzzle/head attribution.
Inherited route/roster/team/donor/viewport/presentation obligations remain open.

Final fixture-only verification passes all28 boss cases, zero skips/errors.
Together with the combined graph/loading run,102 functional controls pass on
the unchanged production patch; the standalone replay reaches its gate and
remains a normal divergence assertion. This does not certify full-act parity.

## Event publication ownership — 2026-11-16

The [LBZ publication audit](../../audits/2026-11-16-s3k-lbz-event-publication.md)
records event-owned shake and background continuation, the real-load renderer
rebuild witness, and focused rewind/consumer verification. This local obligation
does not certify additional viewport, donor, roster or full-route coverage.
The smoke correction also witnesses the directed initial-process-sprites scroll
load before ScreenInit, native/tall immutable sampling, and restore-failure propagation.

## Releasing live rewind

`TestLbzRewindCompatibility` repeats the [Act 1 rewind and replay](s3k-lbz-act1.md#releasing-live-rewind)
from a direct Act 2 start. Separate checks reject malformed snapshots and
foreign act or player identities before changing live state.
`TestLbzDeathEggTerrain` also compares the recaptured event bytes while
terrain art is pending. Other teams, widths, donors and full routes remain open.

## Automatic tunnel exit (2026-12-01)

`TestAutomaticTunnelObjectInstance` covers the normal exit after another
control write during traversal. Player 1 and Player 2 release on the last
dispatch while the extension rider retains control acquired by another owner.
`TestS3kLbzZoneSliceTraceReplay` exercises the native Player 2 exit with the
sidekick CPU in its catch-up wait routine. Other rosters, donors, viewports
and native presentation remain open.

## Bobbing boss platform carry (2026-12-01)

`TestLbzEndBossInstance` runs the parent-driven swing and checks that a
follower's later solid contact uses the X saved by `sub_73FCE`
(sonic3k.asm:154075-154083) before the move. `TestS3kLbzEndBossChildLinksRewind`
exercises reconstruction of the platform chain. The Sonic+Tails zone slice
exercises the carry while an adjacent invisible block owns Sonic's push state.
Full-route parity and wider viewport, donor, roster and presentation cases
remain open.

## Spike-ball launch and finale rewind (2026-12-01)

`TestLbzEndBossInstance` checks the unmoved initialization dispatch from
`loc_73ACC` (sonic3k.asm:153593-153605), the sixteen movement steps under
`Obj_Wait`, and the first gravity step. `TestLbzEndBossLaunchRewind` covers
initialization and the first movement in both slot-admission paths.

`TestLbzFinalBoss1GraphRewind` captures and restores the P2 control helper
after the boss retires. `loc_72BBC` (sonic3k.asm:152201-152214) allocates the
helper independently. The graph tests cover restoration under slot
exhaustion, the one-time positive lock and idle-timer clear, logical input
clearing while held, raw input clearing and slot retirement on external
unlock, and immediate deletion without P2. The zone slice passes its first
projectile hit and the finale rewind boundary. Its recorded slot 5 enters
`loc_863D6` on frame 44451 with the positive lock and disappears on frame
46111 when the lock reads zero. Wider route and presentation obligations
remain open.

## Turret explosion timing and spilled rings (2026-12-01)

`TestLbzFinalBoss1Instance#explosionShowerConsumesHarnessRngStream` checks
that the copied-position shower emits on its first slot dispatch and again
three dispatches later. The zone slice exercises the resulting slot order when
Sonic spills his rings during the turret fight. The first returning ring
bounces in slot 47 on frame 43212 and is collected at 43213.

## Defeat explosions and launch sequencer (2026-12-01)

`TestLbzFinalBoss1GraphRewind#defeatExplosionShowerFollowsBossUntilItsNativeDeleteDispatch`
checks that the subtype $04 explosion shower follows the boss beyond the
unsigned $80-count lifetime, retains its final occupied slot for one
dispatch, and restores after its parent has retired. In the Sonic+Tails
slice the shower and existing explosions hold the earlier slots until
`loc_72BBC` sets the native release bit. The launch sequencer is allocated
below the flame, so its first dispatch begins on the following frame.

## Rewinding the Death Egg launch

`TestLbzFinalBoss1LaunchRewind` first restores the two engine flames
before either has run, with a second boss in the object table. This check
runs without a cartridge. The longer case needs the S3K ROM because the
first explosions read their animation script from it.

The longer case drives the launch for 2,000 updates. It saves both flames, then
the explosion sequencer with debris and the shower, then the rising ship
with smoke and puffs. The last save comes after the launching boss has
left its slot. The ship is still visible during the fade.

Each save runs twice with object reuse allowed and twice with forced
reconstruction. Slots, positions, boss identity, launch progress and the
random seed must match the uninterrupted run on every update. The seven
launch entries in the rewind inventory point to this test. The older
December 1 test names above describe historical checks. This test starts
at the auto-walk and leaves entry into the fight to the route recordings.

## Fresh camera at the Marathon Hill handoff (2026-12-02)

`TestSonic3kLevelStartCamera#freshMhzCameraScrollClearsThePreviousLevelsLookUpBias`
starts the next level with the finale's high look-up bias. It checks the
first native tracking pass after `Get_LevelSizeStart`
(sonic3k.asm:38108-38134) resets `Distance_from_top`. The Launch Base
slice observes that camera Y on the first Marathon Hill load row.

## Offscreen spin launcher contact (2026-12-03)

`TestSolidObjectManager#offscreenLbzSpinLauncherStillLaunchesCpuSidekick`
drives the normal object and solid pass with a retained clear render bit on
both the launcher and CPU sidekick. `loc_28E28` (sonic3k.asm:56549-56556)
calls `sub_1DD24` directly. The fresh-contact entry `loc_1DECE`
(sonic3k.asm:41360-41394) reads the slope and classifies the overlap
regardless of visibility. `sub_28E76` (sonic3k.asm:56583-56604) then
launches Tails from the exit, preserving the position fractions.
The regression checks the exit position, both fractions, speeds, and
rolling state. Route, presentation, and donor obligations remain open.

## Rolling drum catch with standing radii (2026-12-03)

`TestLbzRollingDrumInstance#airborneRollingLandingRunsPlayerTouchFloorBeforeRide`
covers airborne rolling captures with either rolling or standing radii.
`RideObject_SetRide` (sonic3k.asm:42067-42088) zeroes the player's angle
and calls `Player_TouchFloor` (sonic3k.asm:24375-24403). The reset uses
the incoming radius for the Y adjustment when clearing the rolling bit.
The witness checks the adjustment, standing radii, and position fractions.
The Sonic+Tails segment reaches the standing-radius case when Sonic jumps
between drums. Wider route, presentation, and donor obligations remain open.

## Super Sonic's second transformation (2026-12-03)

`TestSonic3kSuperStateRewind#sonicRetransformsWithTheRevertedPaletteCursor`
checks control release on pass 26 of a fresh transformation and pass 16
after reversion, then rewinds through the second release. The shipped
`SuperHyper_PalCycle_Revert` (sonic3k.asm:4697-4722) leaves the palette
cursor at `$00FA`. `Sonic_Transform` (sonic3k.asm:23521-23539) sets the
timer and keeps the cursor. `SuperHyper_PalCycle_FadeIn`
(sonic3k.asm:4665-4692) writes `$0100` and releases control before player
movement. The standalone Sonic+Tails replay observes this release in Act 2
after Sonic's earlier reversion in Act 1.

## Passing above the launcher

Knuckles can cross the launcher's X range above the arena.
`Check_CameraInRange` (sonic3k.asm:180524-180554) skips the setup,
collision and drawing on this path. `Delete_Sprite_If_Not_In_Range`
(sonic3k.asm:37341-37356) still keeps the object while its X is in
the coarse window. In the Knuckles Act 2 recording the launcher
holds slot 6 while the lightning shield draws in rings.

`TestOrdinaryBossCamera#launchBaseStaysDormantUntilItsCameraWindowAdmitsIt`
loads the layout at camera X $3900. With the camera at Y $40C the boss
leaves the palette alone. At Y $5A0 it sets up its cockpit and tower
once. The test restores both states with fresh objects, then checks
removal beyond the horizontal range. It covers this approach at
320 pixels. The recording checks the upper bypass. The older test
names in the next two entries describe the checks at the time of
the original runs.

## Spike-ball launcher's first camera gate (2026-12-03)

`TestLbzEndBossInstance#initialDispatchKeepsTheLiveCameraBoundsUntilTheGateRuns`
checks both sides of the dispatch boundary. `loc_73906`
(sonic3k.asm:153440-153456) prepares the arena bounds and its music timer.
`loc_7395A` (sonic3k.asm:153459-153460) runs the gate on the next
object dispatch, publishing the new bounds after Tails' movement.
`Tails_Check_Screen_Boundaries` (sonic3k.asm:28447-28490) reads the
bounds in Tails' own slot. The boss gate completion witness also checks
the countdown before the runner and platforms can spawn.

`TestLbzEndBossInstance#runnerInitializesOnAllocationPassAndMovesOnNextDispatch`
checks that the runner stays at its spawn position on the allocation pass
and moves on the next dispatch. `CreateChild1_Normal`
(sonic3k.asm:177015-177032) allocates the runner after the boss, and the
same `sub_1AAFC` sweep (sonic3k.asm:36024-36032) reaches its setup
routine. Both the standalone and the slice record this order before
the pan toward the launcher begins.

## Rewinding the launcher countdown

`TestOrdinaryBossCamera#launchBaseResumesCameraGateAndWaitAfterRewindRestore`
rebuilds the placed launcher just after admission, with only Y locked and
again after the runner appears. The test drives the camera to each bound
and checks each update against uninterrupted play. The arena reaches both
bounds by update 40 in this approach. The launcher still has to wait
through update 120. `loc_85CA4` and `sub_85D6A` (sonic3k.asm:180575-180664)
keep the timer alongside the lock. On update 121, `loc_73960`
(sonic3k.asm:153462-153468) starts one runner and four platforms.
The check covers the approach and the beginning of the fight. The routes
above retain responsibility for the fight and launch.

## Spike-ball launcher platform release (2026-12-03)

`TestLbzEndBossInstance#defeatedPlatformCarriesTailsBeforeReleasingAndReplacingItsSlot`
checks the final solid pass with Tails riding a follower platform. The
pass seats Tails at the platform's final surface with his Y fraction
intact, releases his support, clears his roll-jump flag, and leaves
debris at the platform's position in the same slot.

`loc_73D56` (sonic3k.asm:153838-153848) moves the follower through
`sub_73FCE` (sonic3k.asm:154075-154083), which calls `SolidObjectTop`
with the X from before movement. `loc_74098` and `loc_740AA`
(sonic3k.asm:154146-154167) then convert the platform to `MoveChkDel`
and call `Displace_PlayerOffObject` (sonic3k.asm:180142-180159)
to release its riders. The Sonic+Tails segment observes this order
when the launcher takes its last hit.

## Floating capsule children

`TestS3kFloatingCapsuleRelease` checks this capsule's opening order,
the animals' initial motion and the explosion controller's use of
the shared random sequence. See the [shared release checks](s3k-mgz-act2.md#the-floating-capsules-release-order)
for slot limits and rewind coverage. Approach routes, teams and
viewport coverage remain as recorded above.

## Restoring the laser and exhaust

`TestLbzGateLaserObjectInstance` checks both halves of a falling laser
through a restore, including the harmful half's touch and expiry.
`TestAutomaticTunnelObjectInstance` checks the side exit's spray against
an uninterrupted run and restores two ages of the continuous exhaust.
These object tests do not drive a player through the full tunnel.

## Big Arm's floor and camera limits

When the floor settles, `loc_74DA4` (sonic3k.asm:155271-155284)
allocates seven explosion parts, writes the camera targets and creates
`Child1_Act2LevelSize` (sonic3k.asm:180699-180706). The three objects
move the right, upper and lower boundaries in that order. Each starts
later in the same pass. The lower limit has a strict overshoot test,
so reaching it exactly leaves the object in its slot for one more turn.

`TestS3kChild1Act2LevelSizeWorkers` checks the three boundaries,
partial allocation and restoring the workers after they have gone.
`TestS3kKnucklesLbz2BigArmTraceReplay` checks slots 20–22 at row 6000
of the recorded Knuckles ending and the random state on rows 6040 and
6041. With the slots occupied, only one explosion gets space on the
latter update. Updating the camera outside the object table allowed
three and left 248 random samples out of step while player motion
still matched. This check covers the recorded ending at 320 pixels.
It does not extend the entry or viewport matrix.

## Native widescreen at the act change

The Sonic and Tails complete run goes through the Act 1 boss, sign and
results. `LBZ1BGE_Normal` (sonic3k.asm:111252-111267) loads the secondary art.
`LBZ1BGE_DoTransition` (sonic3k.asm:111285-111330) switches to Act 2.
`PLC_24` (sonic3k.asm:199887-199890) supplies the miscellaneous
art. Both `Obj_LBZCupElevator` and `Obj_LBZCupElevatorPole`
(sonic3k.asm:52582-52590,53232-53242) use its $4A offset, tile $40D.
At 400×224 on 8aae8b617b the detached Knuckles boss passed its camera gate
during pose preparation. `Obj_LBZFinalBossKnux` and `PLC_71`
(sonic3k.asm:152572-152582,200120-200123) wrote boss art over $3AA–$457
and explosion art at $500. The elevator tiles were already correct before
that write. `TestS3kDormantObjectArt` checks the live pattern buffer across
preparation and makes the same cue load outside the probe.

Later, `loc_6297A` through `loc_629C0` (sonic3k.asm:129708-129733) keep
Knuckles falling. A detached starting pose at ($3E28, $608) used to put him
back on the pillar in the left margin. Only the live actor now draws.
All 23 sampled 320×224 frames matched the previous engine pixels, including
the ship ride and the empty pillar. The comparison covers selected frames,
not an Android session or continuous pixel agreement with BizHawk.

`loc_8D2B6` (sonic3k.asm:192938-192968) gives player one $83 control.
`sub_13ECA` (sonic3k.asm:26840-26849) parks Tails at X $7F00.
`Tails_Catch_Up_Flying`
(sonic3k.asm:26514-26526) normally waits while that bit is set.
Player two can request recovery with a jump button or Start.

### Egg Mobile with a follower on the ledge

For the Sonic and Tails complete run, hold Right on controller two for
34 frames from LBZ segment row 39070 (zero-based), then release it.
Leave controller one unchanged. In BizHawk 2.11 Tails stops at
($3BBD, $0630) beside the rising ship. His airborne bit sets on movie
frame 202885. He falls and reaches $7F00 on frame 202997, before the
confrontation with Knuckles.

`loc_1CA52` (sonic3k.asm:39541-39559) queues writes to the block and
chunk tables in RAM before the pattern modules. `Process_Kos_Queue_Main`
(sonic3k.asm:2877-2903) writes to the queued destination, while
`Process_Kos_Module_Queue` (sonic3k.asm:2758-2787) handles the graphics
transfer separately. OpenGGF clears the empty chunks as soon as the chunk
job completes. It keeps nonempty definitions with their patterns so a
redraw cannot mix new references with old art. `TestLbzDeathEggTerrain`
checks the ledge and background during the transfer and restores the
event state before the remaining art arrives.

At 320 and 400 pixels Tails starts falling at row 39377, down from 39416.
BizHawk starts at 39373. The engine receives the complete job and does
not expose partial decompression writes. With a second follower added
after the boss, both follower orders also left the screen before Knuckles
appeared. The longer hover seen in the Android pictures remains unverified.
