# FBZ Act 2 coverage matrix

**Death after post 6, 1 January 2027.** `TestS3kTitleCardEndsWithItsLevel` restarts
Sonic from the saved post. The title must finish before the cloud and pillar
loads begin, and the ten boss clouds must return. This positioned check
leaves the boss fight to the existing checks.

**Bonus return, 28 December 2026.** `TestS3kBonusPostReturn` positions Sonic with Tails and Knuckles at post 6
after the approach art has loaded. At 320 pixels, a jump into the stars and
a hands-off Gumball exit must restore post 6 and the ten boss clouds.
The title and terrain waits precede the cloud and pillar loads. The earlier
activation and death checks do not cover this return.

[Recorded route, December 2026](../trace/2026-12-14-five-game-trace-validation.md).
The capsule and its fragments allocate and retire independently. Check the
order of contact, release and the first results pass.
For a spill from the egg prison, check the allocated ring slot and first
floor bounce before the later pickup.

Capsule ownership maintenance (2026-11-02): the fixed capsule shares native
opening writes, body drawing and body sprite/plane priority. Its separate button,
five fragments, nine animals and explosion controller retain their native SST
graph. Opening CPU-lock ownership is also captured and can be released before
any ending pose without changing native phase or player pose. `TestS3kSharedRoutineOwnership` pins body/button high art priority and the
five FBZ2 fragment frames; FBZ1’s separate low-art fragment exception remains
outside this final-capsule graph. `TestFbzFinalEggCapsule` and graph checks cover
recreation/lifetime behavior. This does not renew whole-route or pixel/audio and
wider configuration qualifications below.

Routine selection update (2026-10-27): the reviewed full configuration products
and long cold-campaign qualifications in the [local budget record](../../research/2026-10-27-local-validation-cost.md#thirty-minute-local-command-target)
now require explicit `exhaustive-audit`. Short real contact, lifecycle and
restore/forward witnesses remain routine. Historical qualification rows retain
their original source/input scope; a current smoke pass does not renew deferred
cold reachability, accumulated route state or every replay window.

Moving-camera presentation follow-up (2026-09-15): the
[MHZ regression audit](../../audits/2026-09-15-s3k-presentation-camera.md)
tracks the shared retained-SAT/scroll correction. Earlier stationary FBZ
comparison pairs do not cover camera-relative terrain/object alignment;
moving-camera validation supplements these obligations without closing the
remaining act/character/viewport visual matrix.

Laser-room graphics follow-up (2026-09-14): the subboss child family retains
native high sprite priority. The reversed-plane renderer reads the moving
background and stationary foreground from their independent ROM coordinates.
`TestFbzAct2Subboss` checks the child priority contract; `TestFbzBossPlanePixels`
compares actual room-exit tile pixels with ROM layout/pattern/palette data.
See the [graphics audit](../../audits/2026-09-14-fbz2-laser-room-graphics.md)
for execution state and limits; the inherited full-route visual gaps remain open.

**Known donor challenge — leave unchanged (user decision, 2026-09-14):** the
right-to-left early `$0DC0` elevator crossing with S1 Sonic is feasible but
requires a demanding run-up and roll. The tested faster approach has a five-frame
safe arrival window (~0.083 seconds at 60 Hz). See the
[retained challenge and decision](../../research/s3k-zones/fbz-outstanding-actions.md#known-s1-donor-challenge-early-act-2-elevator-leave-unchanged).


Hanging-handle presentation follow-up (2026-09-14): horizontal `$72` grab regions
must not submit vertical chain art (`Obj_FBZChainLink` → `loc_3AA5A`).
`TestFbzRailAndChainPlatforms` covers all six used horizontal subtypes and
retains a positive vertical descent/mapping check. This local render-only change
preserves the existing interaction/rewind obligations and inherited visual gaps;
execution evidence is in the [completion record](../../plans/2026-09-14-fbz-completion.md).

Spike-art follow-up (2026-09-14): the ROM-backed
`TestSonic3kObjectArtProvider#fbzSpikeOrientationsUseTheirNativeTileBanksInBothActs`
passes all eight mapping frames in both acts, including piece dimensions/flips,
live upright `$200` and sideways `$494` pattern references, and exact refresh
range boundaries. The S1 elevator video is recaptured after this correction;
this local check does not close the remaining native visual checkpoint matrix.

Status: **partial; not certified**. Source inventory inspected on 2026-09-14
against develop `435ec2e68`, with focused completion evidence subsequently
recorded on `c31bdbd7a` plus local task changes. Only the explicit execution
ledger below makes current PASS claims; other named tests are source contracts.
See the [completion record](../../plans/2026-09-14-fbz-completion.md) for commands,
source changes and delivery status.
Inherited results and exact commands remain in [outstanding actions](../../research/s3k-zones/fbz-outstanding-actions.md)
and [test lanes](../2026-09-13-fbz-test-lanes.md); their commit/date limits apply.
Use the [level standard](../../../guide/contributing/level-test-standard.md).
ROM act indices are zero-based; displayed act numbers below are one-based.

Canonical slot: `S3K_FLYING_BATTERY_2`, FBZ ROM act 1. Entries include cold
level select, Act 1 results-owned reload and checkpoint respawn. Completion owns
the subboss, plane transition, end boss, final capsule and Sandopolis Act 1 request.
See [Act 1](s3k-fbz-act1.md) for shared transition and visual-tooling evidence.

## Knuckles cockpit

1 January 2027. The cartridge still shows Robotnik. The Knuckles branch
replaces the mapping and requests EggRobo tiles at $52E. The head keeps
reading $430, where PLC_6F loaded Robotnik. See
`Obj_FBZRobotnikHeadInit`, `sub_67B14` and `ObjDat_FBZRobotnikHead`
(sonic3k.asm:136192-136200,136125-136132,136715-136719,200104-200108).
`TestSonic3kPlcArtRegistry` checks the art and mapping separately.
The [Knuckles movie](s3k-icz-act2.md#knuckles-boss-comparison) has exact
32×16 head crops at `fbz_4` rows 6075 and 6660, including the defeat pose.
This exception does not carry over to Sandopolis.

## Character and configuration routes

| Route | Concrete existing contract and setup | Remaining obligation |
| --- | --- | --- |
| Sonic solo / Sonic + Tails | `TestFbzCompatibilityMatrix#configuredTeamSurvivesSharedPlaneAndBossState`; cold native start, ordinary inputs driven by live object geometry via `TestFbzAct2TraversalPreboss`. `nativePairCompletesRepresentativeRoute` runs in ordinary lane | Final eleven-route focused matrix PASS, including mandatory milestones and final SOZ request; broader act certification remains open |
| Mixed / maximum / duplicate followers | Same exhaustive method: Sonic with Tails+Knuckles, Tails+Knuckles+Sonic, or three duplicate Sonics; captures team identities and CPU ownership | All five team rows PASS with shipped sidekick death/respawn and final team-survival assertions; these are Sonic-main routes, not Tails/Knuckles-main completion |
| Tails solo | `TestFbzMainCharacterCompletion#tailsCompletesColdAct2ThroughCapsuleAndSandopolisRequest`; independently asserts concrete Tails leader, solo team and native cold ROM start, then every mandatory route/boss/capsule/SOZ milestone | PASS in the focused native-character run on `0a078cf87` plus controller/setup changes, zero skips for this method. This does not close all visual/rewind breadth |
| Knuckles solo | `TestFbzMainCharacterCompletion#knucklesCompletesColdAct2ThroughCapsuleAndSandopolisRequest`; concrete native Knuckles leader, cold ROM start, all mandatory interactions, boss defeat, capsule and SOZ request | PASS on `190cbd408` plus setup/boss/controller changes, zero skips. Native lower jump/glide inputs use live geometry; total route remains below 35,400 frames. Broader visual/rewind obligations remain open |
| Width axes | `TestFbzCompatibilityMatrix#viewportKeepsWorldThresholdsCullingAndBossContainment`: additional 400/512/640/800 complete routes; 320 represented by native team route | All four additional-width rows PASS; pixel width/culling acceptance remains separate from camera and gameplay assertions |
| Donor axes | `donatedMovementProfileCanReachTheMandatoryBossEntryWithoutSpindash`: S1/S2 ordinary-input complete route, actual donated rules and assist evidence; off covered by solo team | S1/S2 focused complete routes PASS (ledger below), replacing the inherited S1 squeeze frontier. Ordinary crossing must consume no assist and preserve no-spindash and acquired/exited-car evidence |
| Short lifecycle breadth | Standalone synchronous transition preflights sweep teams, widths 320/400/512/640/800 and off/S1/S2; Act 1 results test now includes 512/640 in its passing 105-case product plus native reset | `TestFbzEntryReloadResetMatrix` now qualifies both acts × five actual production presets × off/S1/S2, with donor-supported CPU art and two reset cycles per row; twelve separately labelled512/640 custom rows retain prior geometry. Other main/team, checkpoint/death and traversal remain separate; see the October14 qualification below |

## Obligation map

| Obligation | Named test contract / independent oracle and setup authority | Limit or open work |
| --- | --- | --- |
| ENTRY / LOAD | Native-character entry; `TestFbzAct2RomRuntimeLifecycle#act2LevelEventInitializationClaimsNativeFirstDynamicSlotBeforePlacement`, `priorAuthoritativePlaneDoesNotLeakOwnershipIntoFreshAct2EventState`; ROM-backed fresh event binding | Cover cold and incoming-transition entries across required breadth with current execution evidence |
| INTERACT | `TestFbzAct2RouteHeadless#starpost5WaveExecutesTheLowerMagneticPlatformAndChain`; `TestFbzCompatibilityMatrix#configuredTeamOptionalInteractions`, `viewportOptionalInteractions`, `donatedOptionalInteractions`; independently seeded local scenarios | `TestFbzSqueezeOrdinaryRoll` now passes 96 S1 arrival delays and 15 width/donor rows with exact Obj28 car contact/exit and no assist. Audit other interactions' sensitivity and rewind spots; local squeeze is not a complete route |
| EVENTS / BOSS | `configuredTeamRetainsPlaneEventAuthority`, `configuredTeamKeepsBossSliceOwnership`, `viewportKeepsBossSliceThresholdsAndContainment`; independent event/checkpoint slices. `TestFbzAct2Subboss`, `TestFbzPlaneTransition`, `TestFbzEndBoss`, `TestFbzFinalEggCapsule`, `TestFbzToSandopolisTransition` pin ROM state machines | Isolated graphs/slices do not replace full subboss → carrier → eight-hit boss → capsule composition for each main character |
| CHECKPOINT / DEATH | `TestFbzCheckpointRoutes#everyNativeTeamDeathReloadsAtEverySupportedCheckpoint`: Act 2 posts 1–6 × four native teams, saved authored checkpoint followed by production death/respawn; inventory checks exact ROM placements | Physical checkpoint activation, required donor/width lifecycle breadth and repeated restart/timeline spots not established by this saved-state setup |
| REWIND: bosses | `TestFbzBossGraphRewind#act2LaserSubbossGraphRoundTripsAndReplaysDeterministically`, `bossCloudExitAndCapsuleGraphsRoundTripAndReplayDeterministically`; `TestFbzEndBossRewind#restoredGraphForwardReplayMatchesUninterruptedReplay`; `TestFbz2SubbossRewind#forcedReconstructionAtRawBeamCallbackPreservesOneShotRumbleAndExplosionAllocation` | Map before creation, active attacks, hit/phase, killing hit and cleanup individually, including all relevant player/control and child identities |
| REWIND: world/events | `TestFbzEventRewindRoundTrip#act2ActiveLayoutAndBackgroundRedrawWordsRoundTripThroughRuntimeOwner`; `TestFbzAct2RomRuntimeLifecycle#activeRedrawRestoresExactRetainedPlaneAndProgressThroughProductionReconcile` | Require before/active/after reversal, camera locks/release and collision-plane reconciliation; field roundtrip alone is not every forward-replay boundary |
| REWIND: interactions/load | `TestFbzSqueezeOrdinaryRoll#productionRegistryRestoresAndReplaysTheLocalCrossing` now passes before-entry, active-car and after-exit spots with two replay cycles; shared object/environment graph tests and `TestFbzActTransitionHeadless#realLiveRewindCannotCrossResultsReloadButCanSeekInsideAct2Segment` | The 2026-10-07 ordinary recheck reproduced a pending insta-shield registration mismatch at the fresh SOZ floor. The repaired candidate passes 125 focused cases, including all twelve shield regressions and the unchanged `TestFbzSandopolisTimelineHeadless#productionExitResetsTimelineAndFreshDestinationRestoresAndReplaysTwice` with both complete eight-frame forward cycles. The transition adapter clears stale deferred boundary state at frame zero. The separate ROM-backed `TestFreshLevelBoundaryRewindHeadless#restoredBoundaryRetainsPublicationPhaseAndDispatchesDeferredAssembly` passes both explicitly captured unpublished and published phases: boundary-adapter restoration writes no player/camera state, unpublished publication restores native held state, published publication is a no-op, and completion performs deferred assembly and one initial sprite pass. Its final focused selection passes 16 cases with zero failures/errors/skips (`a33b8029`, session 58727); the identical final fixture fails both phases on the old transition owner (session 44424). See the [S1 lane audit](../../audits/2026-10-07-s1-parity-gap-verification.md). [Actual-main qualification](../../audits/2026-10-07-stock-parity-gap-verification.md#actual-main-delivery-qualification) passes this destination-restoration case without a skip and all 672 fresh guards; 27 other concrete inherited ordinary failures and 62 literal skips remain. Native-width Sonic solo does not cover held/riding/release or donor/width breadth |
| PRESENT | `TestFbzBossPlaneRenderMode`, `TestFbzBossCloudDeform`, `TestFbzEndBossAudioAndPlc`, `TestFbz2SubbossArtHandoff`, `TestFbzPlcArtHandoffs` | Missing accepted native/engine checkpoint pairs and named comparisons: outdoor boundary, subboss, carrier/reversal, end boss, exit/capsule and time series. Compatibility capture remains rejected |
| ORACLE / ROUTE | `TestS3kFbzCompleteRunTraceReplay`, ROM disassembly-owned branch/clock contracts and complete compatibility route helper | Trace parity remains red; the completion record supersedes the inherited 5,666-error baseline with measured frontier advances. Do not reuse historical July near-green results or call route-controller progress parity |

## Execution and closure

Focused evidence on `c31bdbd7a` plus local task changes (the earlier two-donor
run used `9fa8fc0a0` plus controller changes; see completion record):

| Command selection | Executed outcome | Invocation wall time |
| --- | --- | --- |
| `TestFbzSqueezeOrdinaryRoll` plus Act 1 lifecycle method | 115 Surefire tests: 111 ordinary squeeze rows and the single Act 1 lifecycle method passed; three rewind rows failed. The 111 rows comprise 96 S1 arrival delays and 15 width × off/S1/S2 cases | 51.80 s |
| `TestFbzSqueezeOrdinaryRoll#productionRegistryRestoresAndReplaysTheLocalCrossing`, `TestObjectManagerRewindSnapshot`, `TestObjectManagerRewindDynamicClassification`, `TestFbzVisualExporterGuard` | **30 passed**, zero failures/errors/skips: three rewind spots, nine snapshot tests, seventeen classification tests and one exporter guard | 46.49 s |
| `-Pfbz-routes -Dtest=TestFbzCompatibilityMatrix#donatedMovementProfileCanReachTheMandatoryBossEntryWithoutSpindash` | **Two passed**, zero failures/errors/skips: S1 and S2 reach the final SOZ request | 56.20 s |
| `-Pfbz-routes -Dtest=TestFbzCompatibilityMatrix` | **Eleven passed**, zero failures/errors/skips: four additional widths (400/512/640/800), five teams and S1/S2 donors, through final handoff | 62.306 s |

The first three rewind failures exposed comparison bookkeeping and then a real
active-car contact restoration defect. The comparator now excludes only level
CoW epoch, render-bucket dirtiness and peak-slot telemetry; all gameplay snapshot
fields remain compared. `ObjectManager` now assigns captured slots to generic
dynamic recreations before execution-table registration, restoring the fallback
lookup that rebinds moving-car riding authority. The three spots pass two
capture/restore/replay cycles each after that correction. The no-ROM snapshot
regression independently verifies slot lookup, exact riding ownership and one
forward execution tick across two reconstruction cycles.

The final eleven-route compatibility run passed on `c31bdbd7a` plus the slot
restoration and local completion changes. This is a focused route-lane result,
not a broad-suite or pixel-parity pass. Complete native-main routes now pass;
other unassessed obligation rows and accepted visual evidence remain open. The [completion record](../../plans/2026-09-14-fbz-completion.md) owns final
command/source identities and reconciliation with inherited results.
`TestFbzCompatibilityMatrix` without `-Pfbz-routes` does not execute the eleven
exhaustive routes. Keep independently runnable local checks outside that lane.
The standard requires current passed obligations, configuration breadth and rewind
spot evidence; source inventory, historical reports and fixture presence do not
certify Act 2. Visual tooling/prerequisite limits are recorded in the Act 1 matrix.


Outgoing timeline follow-up (2026-09-14, `4090860e3` plus the standalone test):
`python3 tools/testing/maven_queue.py -Dmse=off -Dtest=TestFbzSandopolisTimelineHeadless -Ds3k.rom.path=/absolute/path/to/s3k.gen test`
passed one test with zero failures/errors/skips in 19.091 seconds (test body
0.728 seconds). The fixture seeds only the local end-boss EXIT_READY setup and
camera threshold; the production object update publishes the real transition
request, and GameLoop consumes it through fade and `loadZoneAndAct`. This is
`LEVEL_LOAD` frame-zero reset, not the Act 1 seamless reset-at-current-frame
policy. After seeking the new floor, SOZ remains loaded and the outgoing boss
cannot return. The fresh destination's complete registered snapshots compare
through two restore/eight-frame forward cycles, excluding only existing
nonsemantic CoW epoch/render-bucket dirtiness/peak-slot telemetry. No SOZ route,
visual, donor/width or full FBZ boss/capsule completion claim is added.

Current qualification (2026-10-07): that historical pass is superseded for
destination restore/replay by the completed ordinary recheck at `945b74e999c`
(engine source identical to the continued swarm's `5b3a636` pin). The method
fails `SOZ restore cycle 0` with `sprites.instaShieldRegistered` false → true.
The first candidate at `2fc65c8` passes the destination restore, then differs
by one step in five dynamic-art clocks during forward cycle zero. A completed
dispatch probe attributes that mismatch to stale fresh-level boundary state
after rewind. Capturing that owner through the existing transition adapter
clears the stale boundary at the frame-zero floor, which is captured before the
fresh load assigns its deferred assembly. The repaired candidate completes
125 focused cases with zero failures, errors or skips, including the unchanged
full test and both eight-frame replay cycles. This is local lifecycle evidence. The separately qualified positive boundary
regression explicitly captures the pending owner after load, both before and
after initial publication; its final two phases pass with 14 transition controls
(16/0/0/0), while the identical final fixture fails both phases against the old
transition owner. Floor zero remains a null-boundary capture taken inside the
inner load before deferred assembly is assigned: seeking it clears stale pending
state, rather than reconstructing a captured pending assembly. Explicit phase
snapshots exercise native held-state publication/no-op and deferred completion
through real dispatch; arbitrary intermediate driver-latch captures, broader
incoming-route/character/donor/viewport breadth and combined delivery
qualification remain open. See the [S1 lane audit](../../audits/2026-10-07-s1-parity-gap-verification.md)
for matched commands and exact restoration; the [stock audit](../../audits/2026-10-07-stock-parity-gap-verification.md#continued-swarm-from-the-delivered-base)
owns combined qualification.


Entry/reload/reset follow-up (2026-09-14, `15976fff2` plus the standalone test):
`python3 tools/testing/maven_queue.py -Dmse=off -Dtest=TestFbzEntryReloadResetMatrix -Ds3k.rom.path=/absolute/path/to/s3k.gen -Dsonic1.rom.path=/absolute/path/to/s1.gen -Dsonic2.rom.path=/absolute/path/to/s2.gen test`
passed **30 rows**, zero failures/errors/skips, in 23.909 seconds (test bodies
3.764 seconds). The product is both acts × 320/400/512/640/800 × off/S1/S2 with
concrete Sonic P1 and CPU Tails linked to that leader. It checks the actual ROM
start, effective viewport and composed donor rules, current event/runtime
binding, then two cycles of opposite-act `loadZoneAndAct` followed by
`resetState` plus target-act load. Explicit old trigger/contact seeds, and
Act2-only shake/reversal seeds, do not leak to the fresh destination. The S1,
S2 REV01 and S3K ROM identities matched the repository's required CRC/SHA-1.
An initial import typo (14.733s) and invalid Act1 shake seed (20.215s) were test
setup failures, corrected before this pass. No runtime change was required.
This closes the named cold-entry/reload/reset configuration product, not
traversal, other main-character/team products, checkpoint/death or pixel parity.

### Final ordinary Act2 completion inputs (2026-09-14)

On runtime `16b8ef4e6` plus controller `af0f9facc`, all **13 complete Act2 routes passed**, zero failures/errors/skips. Command: `python3 tools/testing/maven_queue.py -Dmse=off -Pfbz-routes -Dtest=TestFbzCompatibilityMatrix,TestFbzMainCharacterCompletion test -B`, with the verified absolute S1 REV01, S2 REV01 and S3K ROM properties. Maven took 73 seconds; the 11 compatibility routes took 46.671 seconds and native Tails/Knuckles took 9.712 seconds. Five independent `TestFbzAct2TraversalPreboss#checkpointSixOrdinaryPlaneApproachReachesBossWithoutCrush` rows (native Sonic/Tails/Knuckles, Sonic with S1/S2 donation) also passed, zero skips, in 3.947 seconds.

The controller uses ordinary inputs and actual route geometry. Camping at carrier X−123 crushed all 13 routes under the fixed foreground floor at x3162/y543, before any pod hit. Prompt lower hops, crouch/charge where available, and the real 32FA/3070 springs reach the upper route. Knuckles uses glide; S1 uses the rising support and held jump. After that correction, five routes collided while blindly crossing west under the descending boss; waiting at the current-side wall, chosen from live player/pod positions, resolved those failures. No runtime state writes, weakened damage assertions or safety exemptions were added. This supersedes the old controller failures, while the matrix's untested visual/checkpoint products remain open.

Final compiled integration check on `14ce01d48`: queued `-Dmse=off -Pfbz-routes,trace-replay-r7 -Dtest=TestFbzCompatibilityMatrix,TestFbzMainCharacterCompletion,TestFbzEndBossFormalCorrections,TestS3kFbzCompleteRunTraceReplay,TestS3kSonicTailsFbzSegmentTraceReplay test -B`, all three verified absolute ROM properties, completed in 2:12. All 13 complete routes still pass, as do eight formal corrections and 30 other compatibility checks. The command runs 63 cases: 51 pass, ten older short checkpoint-to-boss slices fail at death, and both strict traces fail at the documented frontiers; no skips. Complete remains 16 groups / 44,144 comparison entries, independent 4,152 / 33,712, both zero warnings. The ten old short-slice inputs require separate correction before broad validation; the complete-route controller does not cover them.

The ten old short slices are corrected by `d982d0fba`: they reuse the accepted production-input route helper while retaining every observation, world threshold, camera lock, stage order, team identity and exact boss PRE_MUSIC assertion. Queued `-Dmse=off -B -Dtest=TestFbzCompatibilityMatrix#viewportKeepsBossSliceThresholdsAndContainment+configuredTeamKeepsBossSliceOwnership test` with all three absolute ROM properties passes all **ten rows**, zero failures/errors/skips, in **54.675 seconds** (class 5.950 seconds) on runtime `14ce01d48`. This supersedes the ten failures in the compiled combined run above. No production behavior or the passing complete-route controller changed.

Integrated verification on `f037a1218` (develop, destination `13bb3b165`): full ordinary selection completed 20,299 tests with 20,281 passes,18 inspected skips and no failures/errors (512.95s). All prior ordinary FBZ fixture/controller failures are absent. Guards complete 667 cases with only the two exact matched baseline source-guard failures, no errors/skips (173.30s). The strict/native visual gaps above remain independent of this ordinary-suite result; see the completion record for commands and diagnostics.

Early `$0DC0` elevator S1 feasibility (2026-09-14, `7610686a0`): a local
192-attempt phase sweep and actual gameplay video confirm ordinary run-up/roll
clearance. The 70-frame run-up from `$0CF0` has 17 safe phases per 96; the
84-frame run-up from `$0CC0` has 32. This temporary diagnostic and capture are
not a permanent route regression, other-width matrix, or native-parity claim.
Exact setup, commands, rejected attempts and limits are in the completion record.

Direction correction: the user's intended early `$0DC0` crossing is right-to-left.
On `31a9a6bce`, S1 ordinary rolls with 70/84-frame leftward run-ups have no safe
phase among 96 local starts each; 100 frames from `$0F10` has two safe phases.
Blocked, successful and four-frames-late crushed videos reproduce this distinction.
The prior 17/32-phase results cover left-to-right only. These are local diagnostic
observations, not permanent route tests or complete native-parity certification;
see the completion record for scripts, source identity and capture boundaries.

Matched-phase follow-up (`323e1d2ba`): actual car Ys 1985/2081, controller timer
79 and Sonic centre 3582/2033 match across ordinary reverse approaches. Entry
4.48 px/frame is crushed; 4.90 px/frame clears safely. The latter holds Left
six frames longer before releasing Left and pressing Down. Real synchronized
videos reproduce both on frame 207. This improves the demonstrated strategy;
it remains local feasibility evidence with the existing matrix limits.


Object graphics follow-up: the [laser-room audit](../../audits/2026-09-14-fbz2-laser-room-graphics.md#local-object-follow-up-2026-09-15)
records the normal-approach Robotnik/control-panel lifetime regression, cloud
coordinate/frame corrections, placement flips, and magnetic-chain end fitting.
All 46 focused checks passed; the same Wayland approach visibly restores the
room displays. Full moving-event, donor/team, and rewind route gaps remain.

### Established boundary whole-frame follow-up (2026-09-14 candidate)

Both existing controlled native/engine Act 2 outdoor-boundary afterstates now
match the entire320×224 frame, all2048 Plane-B descriptors and64 palette entries.
Root recomputed and viewed both pairs using `boundary-act2-engine-hud-clock-v1`
and the existing `boundary-act2-native-controlled-v1` reference. The candidate
uses the physical64×32 retained plane and the native HUD warning clock. Its
one-time control prerequisite remains explicit; these two samples do not prove
uncontrolled traversal, intermediate redraws or the remaining visual recipes.
See the [native validation ledger](../../research/s3k-zones/fbz-validation.md)
and [completion plan](../../plans/2026-09-14-fbz-completion.md) for verification
and the still-uncommitted delivery state. The parked S1 reverse elevator
challenge is unchanged.

Retained presentation follow-up (2026-09-15 candidate on `dedd18877`): all
thirteen complete Act 2 character/donor/viewport routes pass again, zero skips,
with the new prepared/published sprite and VBlank-counter buffers. Both existing
controlled boundary afterstates still match the full frame, palette and retained
plane. This adds no new uncontrolled visual recipe or elevator assist. The
parked right-to-left S1 challenge remains unchanged. Commands and the separately
matched S1 Act 1 gap are recorded in the completion plan.

Retained-presentation follow-up (2026-09-15): broad validation exposed unused
player DPLC tails in BEFORE_ENTRY rewind state. The frame now retains only
referenced art; all 114 ordinary-roll phase/donor/width/rewind cases pass in
the final 158-case focused run, no skips. The parked early right-to-left
challenge remains unchanged. Post-integration broad verification is pending.

## Physical starpost activation and replay (2026-09-25)

`TestFbzCheckpointRoutes#walkingIntoEveryPlacedPostActivatesAndReplaysItsSave`
starts48px left of each decoded ROM post, at its authored Y, then uses90 ordinary
Right inputs. No saved checkpoint is injected and no activation routine is called.
The11 posts across both acts are exercised with Sonic, Sonic+Tails, Tails and
Knuckles (44 cases). This is a declared local approach, not cold reachability to
every post. The existing44 saved-post death reloads and placement inventory remain
separate evidence. Width/donor products and integrated contact-to-death remain open.

The first trial took its snapshot before any admitted frame and produced24 replay
differences, despite all44 contacts activating successfully. That pre-gameplay
setup is not a live history point. Taking the snapshot after the initial neutral
gameplay frame makes all89 cases pass without runtime changes. The final test
also verifies immediate restore and repeats the90-input replay twice, comparing
every registered snapshot key (no field exclusions).

Final focused command on `9bc91e469` plus this test, Java21/DISPLAY=:0:
`python3 tools/testing/maven_queue.py -Dmse=off -Dtest=TestFbzCheckpointRoutes
-Ds3k.rom.path=/absolute/path/to/s3k.gen test`:89 passed,0 failures/errors/skips,
36.042s Maven. All44 physical activations pass immediate restore and two forward
replays. This test-only addition uses focused validation; campaign broad checks
and other act obligations remain outstanding.

## Physical checkpoint through repeated death (2026-09-25)

`TestFbzCheckpointRoutes#physicalCheckpointSurvivesTwoRealDeathReloads` composes
ordinary contact with each of the eleven ROM-placed posts and two full production
death/reload cycles. Cases cover Sonic, Tails, Sonic+Tails and Knuckles at all
selectable presets: 320, 352, 400, 528 and 800 pixels (220 cases, 440 reloads).
The local approach starts 48px left of the post at its authored Y. No saved
checkpoint is injected. A declared `applyPitDeath()` stimulus initiates normal
GameLoop death, fade, reload and title/control release; this is not a test of
hazard contact or cold traversal to every post.

Each reload verifies saved coordinates/index, main character, follower identity,
viewport width, replacement object/runtime owners, event binding and player
branch, plus outgoing live history and its reset at the full load. Repeating the
cycle checks that the rebuilt world remains usable and retains the checkpoint.
The independent activation/replay and saved-post intake tests remain intact.

On `17c191094` plus this test, Java 21 and DISPLAY=:0:
`python3 tools/testing/maven_queue.py -Dmse=off -Ds3k.rom.path=$PROJECT_ROOT/s3k.gen
-Dtest=TestFbzCheckpointRoutes test`: 309 tests, 0 failures/errors/skips,
49.002s Maven (28.30s class). Initial width failures were fixture setup: the
team helper created its camera before the display configuration. Applying the
real preset before opening the final gameplay session, and checking the width
before contact as well as after reload, verifies the intended product. No runtime
change was needed. Donor products, cold post reachability and other act-specific
mechanism/presentation obligations remain open.

## Supported donor checkpoint lifecycle (2026-09-25)

The physical checkpoint/death test now also covers the production launch roster
for S1 and S2 donors. `LaunchProfile.sanitizedFor(SONIC_3K)` selects supported
standard teams: S1 Sonic alone; S2 Sonic alone, Tails alone and Sonic+Tails.
Each visits all eleven posts at 320/352/400/528/800 and runs two real death loads
(220 additional cases, 440 additional reloads). The donor is initialized through
the fixture's production donation path using the verified root ROMs. Before
contact, at each load and after control release, assertions check donor identity,
spindash capability, participant renderer, animation set/profile and mappings.
S1 Sonic remains unable to spindash. Native lifecycle assertions remain intact.

Java 21, DISPLAY=:0, `30a3537d0` plus test changes:
`python3 tools/testing/maven_queue.py -Dmse=off -Dtest=TestFbzCheckpointRoutes
-Ds3k.rom.path=$PROJECT_ROOT/s3k.gen -Dsonic1.rom.path=$PROJECT_ROOT/s1.gen
-Dsonic2.rom.path=$PROJECT_ROOT/s2.gen test`: 529 tests, 0 failures/errors/skips,
1:07 Maven (46.73s class). This totals 880 actual reloads across the native and
supported donor standard-team products. It does not certify donor cold traversal,
hazard-contact deaths, arbitrary duplicate follower chains or pixel presentation.


### Seamless sprite-publication follow-up (2026-09-27, candidate)

`TestLevelSpritePresentationLifecycle` independently exercises FBZ/MHZ/SOZ/LRZ/
DEZ reloads: pending/published SAT and HUD counters survive, while fresh loads
still clear them. Shared validation and exact route limitations are recorded in
[the campaign audit](../../audits/2026-09-22-sk-zone-bring-up.md#seamless-sprite-publication-and-mhz-scroll-carry--2026-09-27).
This adds transition coverage, not another whole-act or native-pixel certification.


## Production-preset entry and repeated load ownership — 2026-10-14

Lane `feature/ai-s3k-parity-hpz`, runtime base
`5b2ff8e7851b99dd40998dfc41fbfd21c80031ef`, preceding lane HEAD `f4414cd52`.
`TestFbzEntryReloadResetMatrix` now has 30 production rows: both acts × all five
`WidescreenAspect` presets 320/352/400/528/800 × off/S1/S2. It applies an actual
supported launch profile and production aspect resolution, without injecting
raw width. Native/S2 use Sonic+Tails; S1 uses explicitly supported Sonic+Sonic,
with decoded donor renderer/animation and independent CPU/native-P2 authority.
Every initial production entry requests the fresh lifecycle. Every row then makes
two real act-switch/reset cycles after explicitly contaminating source event,
plane/shake and contact state. Replacement objects/runtime/events, source contact
retirement, native ROM destination start, actual main/camera focus, donor rules,
CPU leader/native-P2, configured/camera/logical-render width and restored event
state are asserted after each load. The current main is resolved after replacement;
a cached fixture player is not used as destination evidence.

Twelve separate 512/640 custom-geometry rows retain the old physical CPU fixture,
initialization and full reset assertions. The S1 Tails fixture has no donated
Tails art and is explicitly outside production-profile/usable-team certification;
it is preserved only as the inherited local geometry/control experiment.
The viewport is set only for the headless renderer; camera width comes from the
production configuration. These field/resource checks do not prove native pixels.

Queued normal shared-admission qualification with the two DDZ classes finishes
10:27:26 BST: 149 tests, 0 failures/errors/skips, 42.477 Maven seconds. This class is
**42 tests, 0 failures/errors/skips**, 5.955 case seconds: 30 production and 12 custom.
Java 25, unset desktop display variables, null OpenAL backend and surfaceless EGL
are used with all three existing original ROM paths. Exact command from the tree:

```bash
env -u DISPLAY -u WAYLAND_DISPLAY ALSOFT_DRIVERS=null   python3 tools/testing/maven_queue.py -Dmse=off   '-Dtest=TestFbzEntryReloadResetMatrix,TestS3kDdzCompatibilityMatrix,TestS3kDdzLifecycleProduction'   -Dopenggf.headless.gl=surfaceless-egl   "-Ds3k.rom.path=$PROJECT_ROOT/Sonic and Knuckles & Sonic 3 (W) [!].gen"   "-Dsonic1.rom.path=$PROJECT_ROOT/Sonic The Hedgehog (W) (REV01) [!].gen"   "-Dsonic2.rom.path=$PROJECT_ROOT/Sonic The Hedgehog 2 (W) (REV01) [!].gen" test
```

No runtime change, fixture-fed traversal, new native recording or media claim
belongs to this slice. Repeated load/reset and actual supported-profile/preset
entry are qualified; other main/team products, physical checkpoints and deaths,
per-mechanic rewind/culling, 352/528 full traversal and synchronized native
presentation/oracle obligations remain open. Historical route/transition records
above are retained rather than globally relabelled. Combined integration and
qualification remain lead-owned.


## Released checkpoint-world replay follow-up (2026-10-14)

The existing physical-post death driver now uses only the production GameLoop
fade owner and services pending render work after each tick. It checks exactly
one life lost at fresh assembly and after actual title/fade/control release,
then captures and replays the complete registered incoming world twice in both
restore directions after EACH of two real deaths. Every45-input branch requires
an alive leader, unchanged lives/post, retained roster/donor/viewport and the
same current runtime/object manager; a raw restore never crosses a load.
Short independent native320/S2-Tails800 witnesses precede the product methods.

This act contributes240 products over all its authored posts and all five
production presets, using four native standard teams and supported S1/S2 standard teams. The composed
`262e9bbb10bb317d183dbf289dcfa8568fa0258c` plus final test changes passes the
12 short witnesses in request93678 at12:58:56 UTC, then all1077 affected
products in63733 at13:13:31 UTC, zero failures/errors/skips (3:32 Maven,
queue wait separate). DEZ2 post5 still reaches its placed gravity writer through
ordinary movement and verifies the real inverted death and native cleared
gravity after reload. This adds incoming-world replay to the previously
qualified physical contact/death scope; other unchanged checks were not repeated.
[Exact selectors and source hashes](../../plans/2026-10-13-s3k-playable-completion.md#existing-checkpoint-driver-qualification-2026-10-14)
are in the completion plan. Further roster, per-mechanic and cold-route products remain open. No native pixel/audio, overall act
certification, full-suite or combined delivery claim follows.

## Object-pipeline performance follow-up (2026-10-22)

FBZ solid collision getters share immutable parameter values through the existing bounded factory. State-dependent dimensions, offset expressions, collision flags and execution profiles are unchanged; this changes allocation rather than geometry or encounter timing.

The [query/allocation audit](../../audits/performance/2026-10-22-native-object-query-performance.md)
and its companion implementation records own exact tested states, commands and
remaining delivery checks. These local checks do not close inherited viewport,
donor/team, full-route, load/respawn, audiovisual or whole-world rewind products.

## Draw ownership follow-up (2026-10-31)

`TestFbzBossCloudIdentity#renderRefreshesOnlyDrawCoordinatesAfterParallaxRunsLaterThanObjectUpdate`
binds the late-parallax redraw case. One and three further draws use the current
screen projection while preserving native coordinates and the dynamic spawn.
The update and S3K publication phases are unchanged. This constructed renderer
check does not close the existing cold-route, viewport, donor, team or native-pixel gaps.

## Music ownership follow-up (2026-11-02)

The [cross-game music audit](../../audits/2026-11-02-music-transitions.md)
records corrected native request IDs and/or level-restore selection affecting
this route. Restoration selects the apparent playlist and P1 invincibility at
the native boundary. These local checks do not requalify this matrix’s inherited
route, viewport/donor/team, lifecycle or audible-comparison gaps.


FBZ2 boss display follow-up (2026-11-02): focused regressions cover the shipped
neutral rotation head, palette-zero pilot flame, and root/arm debug geometry.
The S3K revert timer now retains invincibility until the next native eight-frame
boundary. Arms remain harmful until native dismantling; this does not guarantee
protection throughout the defeat sequence. Full-route, pixel and configuration
coverage gaps above remain open.
### Encounter presentation follow-up — 2026-11-02

The subboss roof emitters now preserve `loc_70302`'s vertical render flip
(native subtypes 0/2); floor emitters 4/6 remain unflipped. The subsequent
rising-floor entrance pillar preserves `Obj_FBZBossPillar`'s art priority bit
independently of SAT bucket 6, so terrain cannot hide the blocking pillar.
`TestFbzAct2Subboss` checks all four emitter draw calls;
`TestFbzBossPillarInstance` checks priority and the existing eight-step closure,
including a single `SpikeBalls` impact sound when displacement reaches zero.
These bounded checks retain the existing route, viewport/donor and native pixel
coverage limits above; they do not certify additional routes.


## Native checkpoint initial camera — 2026-11-05

The retained starpost5 route still proves actual lower magnetic platform/chain
materialization and execution. Its synthetic checkpoint bank derives from the
original ROM placement `$28E8/$B6C` (record401 of the full ROM-backed FBZ2 object
asset). Native `loc_1BE46` resumes common `Get_LevelSizeStart`: camera `$B0C`
clamps to `$B00`, then unconditional `Level/loc_6310` initial movement reaches
`$B06` while maxY remains `$B00` (sonic3k.asm:38187-38193,38285-38312,7788-7796).
`loc_1C186`/`loc_1C202` supply the six-pixel cap and pre-LevelSetup `$FFFF` wrap
semantics (sonic3k.asm:38523-38540,38601-38622). The old final `$B00` assertion
confused this intermediate clamp with the completed load. Only that final
assertion changes, with maxY separately retained; all saved-bank, player/X and
actual traversal assertions remain. No FBZ runtime object/event changes.

The composed camera/resource/guard/keep-green focus passes191 existing cases,
including this corrected route and all14 formerly failing actorless resource
loads. Its new camera-unit fixture initially used the nonnull focus setter
incorrectly, then all6 isolated native camera tests pass using the nullable
presentation restore. The final composed check after the caller's focus gate
is recorded by the lead. This adds no emulator capture or full-route/native
pixel certificate; inherited roster/donor/viewport/rewind breadth remains open.


The final explicit composed source `64df7449b` re-executes this real checkpoint
route with the final actorless-load admission, native camera units and resource
worlds: all199 ordinary/guard cases pass; only two separately selected existing
ICZ trace assertions remain red. No FBZ assertion is relaxed beyond replacing
the stale intermediate camera pin with the native completed-load value.

### Subboss body touch ends at the draw-wait dispatch (2026-12-03)

On the defeat transition, `loc_6FE6E` (sonic3k.asm:148222-148230)
installs `Wait_Draw` (sonic3k.asm:179742-179744). The active
`Obj_FBZ2Subboss` call still completes its hit-flash and touch tail
(sonic3k.asm:148098-148106). The next dispatch only waits and draws.
The focused regression starts defeat with an active hit flash and
checks that draw-wait passes leave its timer frozen and publish no
body collision.

### Final capsule's first edge contact (2026-12-03)

`ObjDat_EggCapsule` (sonic3k.asm:182246-182250) gives the body
$20-pixel render half-extents. The preceding sprite pass can
publish the visible bit while the body is still partly offscreen.
`Obj_EggCapsule` (sonic3k.asm:181592-181603) uses a separate
$2B-wide solid check, which stops an airborne Tails moving into
its left side. The focused regression checks the horizontal stop,
unchanged vertical speed and preserved airborne status at the
right edge of a 320-pixel view.

### Boss platform support during the victory pose (2026-12-03)

The boss-event platform calls `SolidObjectTop` through `loc_533B8`
(sonic3k.asm:109942-109955). `SolidObjectTop_1P` checks an existing
rider's airborne state and horizontal bounds before entering the carry
routine (sonic3k.asm:41838-41864). After `Set_PlayerEndingPose`
(sonic3k.asm:182073-182083) sets signed object control, the rider stays
attached and `loc_1E1CA` (sonic3k.asm:41712-41726) skips both position
writes. The focused `TestFbzPlaneTransition` regression checks that
Tails keeps his grounded ride and resumes normal carry on release.

## Top-solid landings keep the live radius (2026-12-04)

`TestSolidObjectManager#s3kTopLandingKeepsTheLiveRadiusUnlessRolling` pins
the snap. `loc_1E45A` (sonic3k.asm:42044-42062) positions a new
SolidObjectTop rider with the live `y_radius`. `Knux_TouchFloor`
(32869-32894), like `Player_TouchFloor` and `Tails_TouchFloor`, then
restores the default radius but moves `y_pos` only under `Status_Roll`.
Climbing Knuckles still carries the $A glide radius, so the Knuckles Super
FBZ3 segment lands him on the `Obj_FBZTrapSpring` at f6739 nine pixels
lower than a standing-radius snap would.

## Sliding platform blocks cull on their anchor (2026-12-04)

`TestFbzPolePropellerPistonAndBlocks` checks the block's range anchor.
`Obj_FBZPlatformBlocks` saves its placed X in `$44` (sonic3k.asm:80091)
and its `loc_3C3EE` tail passes that anchor to `Sprite_OnScreen_Test2`
(80144-80145). The engine's generic unload used the slid `x_pos`, so the
$0FE0 block that slides right to $1020 was deleted at f8451 of the Knuckles
Super FBZ3 segment while the camera sat at $0DFA. Native keeps it, and
Knuckles lands on it at f8891.

## Knuckles' curled landing replaces the transform pose (2026-12-04)

`TestSonic3kSuperTransformationEligibility#knucklesCurledLandingReplacesTheTransformationAnimByte`
pins the order. `Knux_Transform` (sonic3k.asm:32631-32636) writes only the
plain `anim` byte. The same `Knux_Stand_Freespace` pass (30698-30713) reaches
`SonicKnux_DoLevelCollision`, and a curled landing's `Knux_TouchFloor`
(32869-32879) stores anim 0 over $1F. In the Knuckles Super FBZ4 segment,
Knuckles presses B on the f4348 landing frame. Native shows Walk for the
whole $81 freeze. The engine held $1F in its forced-animation slot, which
the landing's Walk write could not replace.

## The Knuckles pilot head queues its art (2026-12-04)

`TestFbzEndBossChildren#knucklesHeadInitQueuesTheEggRoboHeadOverTheShipTilesOnce`
pins the request. `Obj_FBZRobotnikHeadInit` (sonic3k.asm:136192-136201)
branches to `sub_67B14` (136123-136132) when Player 1 is Knuckles. That
routine queues `ArtKosM_EggRoboHead` over `ArtTile_RobotnikShip` with
`Queue_Kos_Module`; other players return. Either way `Obj_FBZRobotnikHeadMain`
first runs on the next pass. In the Knuckles Super FBZ4 segment, native queues
the archive at f5852. The engine head never submitted it, although the AIZ
and HCZ heads already did.

## The capsule-wait left edge does not ease (2026-12-05)

`TestFbzCampaignBossRecipe#capsuleWaitLeftBoundaryDoesNotEaseAfterTheLastNativeWrite`
pins it. `loc_708AA` (sonic3k.asm:148990-148993) copies `Camera_X_pos` to
`Camera_min_X_pos` on every pass, including the pass on which the capsule
clears `_unkFAA8`. After that, `loc_7092A` stops writing it. S3K writes
`Camera_target_min_X_pos` but never reads it, so the last value stays. The
engine wrote only its current minimum and kept an older easing target, which
pulled the left edge back 2 px per frame. The camera then followed Knuckles
left ($2FDA against native $2FDC). The write now moves the target with it.

## Fresh approaches to Sandopolis (16 December 2026)

`TestFbzActTransitionRoutes` loads Act 2 independently at the native
start ($60,$5EC) with no rings, via the menu presets and a fresh level
lifecycle. Its six movies contain 139,295 P1 inputs in total. P2 stays
neutral. The Sonic and Tails cases keep the CPU follower and Knuckles
runs alone. All six use the stock cartridge without a donor.

| Input in `src/test/resources/routes/s3k/` | Inputs |
| --- | ---: |
| `fbz2-knuckles-cold-soz1-320.bk2` | 24,926 |
| `fbz2-team-cold-soz1-320.bk2` | 23,273 |
| `fbz2-team-cold-soz1-352.bk2` | 23,308 |
| `fbz2-team-cold-soz1-400.bk2` | 23,310 |
| `fbz2-team-cold-soz1-528.bk2` | 23,824 |
| `fbz2-team-cold-soz1-800.bk2` | 20,654 |

The 17 December revisions allow for the wider TechnoSqueek range
from `0281b6954c`. At 528 the extra contact changed the jump at input
5,099, long before the hit at 8,001. One frame of neutral input
at 5,091 changes the approach. At 800 the first hit was at 1,687.
The new jump starts at 1,686. The boss appears one frame later
on each revised route, so the player waits one more frame before
attacking. The last input still requests Sandopolis. Input numbers
here count from zero.

The player walks left to the visible limit and returns to the start
before proceeding. The right-hand combat limit belongs to the native
arena even in a wider view. The test checks the loaded cage, launcher,
chain, elevator, opening door, magnetic field placement and retirement,
ball clearance, crane and camera lock. At 528 a shorter charge clears
the rising ball. Knuckles releases the buttons after defeat to avoid
gliding into the arm.

The boss goes from eight hits remaining to zero. The capsule opens,
the arena releases, and the forced walk requests Sandopolis Act 1 with
the original roster intact. The check ends at that request. A separate
[Act 1 route](s3k-fbz-act1.md#sonic-and-tails-through-the-act-transition-16-december-2026)
reaches playable Act 2. Neither supplies a continuous two-act recording
or a cartridge reference for the wider views. Other rosters and donors
remain open.

Run `python3 tools/testing/maven_queue.py -Dmse=off -Pfbz-routes test`
with the locked-on ROM to execute all eleven cases.
