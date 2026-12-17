# FBZ Act 1 coverage matrix

[Recorded route, December 2026](../trace/2026-12-14-five-game-trace-validation.md).
The launcher releases the player on its native dispatch. The ring check
depends on the order of object slots, including any rings already attracted
to a shield. Scrolling vertically past a chain must leave its slot occupied
until the horizontal range test fails.

Shield transition follow-up (2026-11-02): the exact-SST reload retains the
collected shield. A dormant Insta-Shield must defer registration while that
shared fixed slot is occupied. The parameterized
`TestFbzActTransitionHeadless#carriedShieldContinuesAnimatingAfterReload`
checks unique slot ownership and advancing fire/lightning/bubble animation
through the real synchronous reload. `TestShieldRewindRestore` checks deferred
registration for every collected shield type and registration after shield loss.
This bounded positioned transition check does not renew full-route, native
pixel, donor/team/viewport or whole-world replay qualifications; existing gaps
remain inherited.

Attack-warning eye overlay follow-up (2026-11-02): `loc_6F0CE` installs
`word_6FA5E` (mapping frame `$11`, priority `$180`) and draws the warning
child while its palette script changes line 1, color 15. The engine previously
submitted those colors but omitted the sprite. `TestFbzMinibossChildren` now
checks the overlay draw, offset and inherited tile priority;
`TestFbzMinibossArtShape` checks that the ROM-backed overlay actually consumes
the flashing color. Palette write ownership and attack timing are unchanged.
These focused checks do not renew full-route, viewport/donor/team, native pixel
comparison or whole-world rewind qualifications; those gaps remain inherited.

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

Miniboss presentation follow-up (2026-09-15): the [visual comparison](../../audits/2026-09-15-fbz1-miniboss-visual.md)
tracks the native plunger artwork, waiting-eye frame and inherited cover/face
tile priority. The local setup places Sonic above the plunger and lets real
contact open the boss. Artwork and tile priority are independent of viewport,
donor and team selection; no movement or contact authority changes. Existing
act breadth and complete-route visual gaps remain inherited. The focused child
regressions and existing encounter/art/rewind/S3K checks passed 178 tests with
zero failures/errors/skips; the corrected capture preserves the complete
player/camera CSV and observed boss positions/timers.

Hanging-handle presentation follow-up (2026-09-14, amended 2026-09-15): horizontal `$72` grab regions
must not submit vertical chain art (`Obj_FBZChainLink` → `loc_3AA5A`).
`TestFbzRailAndChainPlatforms` covers all six used horizontal subtypes and
retains a positive vertical descent/mapping check. `TestFbzChainLinkArtWord`
checks the real 15-frame mapping table, shared terminal frame, representative
piece geometry, resolved palette/priority, and exact `$467`/`$379` level-pattern
sources after the ROM's 16-bit `$E0EE + $4379` addition. This local render-only change
preserves the existing interaction/rewind obligations and inherited visual gaps;
earlier execution evidence is in the [completion record](../../plans/2026-09-14-fbz-completion.md).
Focused validation on `bugfix/ai-fbz-chain-art-word`, based on `c8138d304`, ran
`TestFbzChainLinkArtWord`, `TestFbzRailAndChainPlatforms`, the full registry mapping
crawler, the renderer corruption guard, and the required S3K loading/bootstrap
checks: 98 tests passed with zero failures, errors, or skips. This is bounded
art/presentation validation, not a full ordinary-suite or pixel-comparison pass.

Spike-art follow-up (2026-09-14): the ROM-backed
`TestSonic3kObjectArtProvider#fbzSpikeOrientationsUseTheirNativeTileBanksInBothActs`
passes all eight mapping frames in both acts, including piece dimensions/flips,
live upright `$200` and sideways `$494` pattern references, and exact refresh
range boundaries. This local presentation check does not certify the act's
remaining native visual checkpoints; see the completion record for execution.

Status: **partial; not certified**. Source inventory inspected on 2026-09-14
against develop `435ec2e68`, with focused completion evidence subsequently
recorded on the uncommitted `ai-fbz-native-loading` candidate based on
`6897a604895a4822e85b766859624a95c42bd4b6`. Only the explicit execution
ledger below makes current PASS claims; other named tests are source contracts.
See the [completion record](../../plans/2026-09-14-fbz-completion.md) for commands,
source changes and delivery status.
Inherited results and exact commands remain in [outstanding actions](../../research/s3k-zones/fbz-outstanding-actions.md)
and [test lanes](../2026-09-13-fbz-test-lanes.md); their commit/date limits apply.
Use the [level standard](../../../guide/contributing/level-test-standard.md).
ROM act indices are zero-based; displayed act numbers below are one-based.

Canonical slot: `S3K_FLYING_BATTERY_1`, FBZ ROM act 0. The outgoing
results-owned reload enters FBZ act 1 (displayed Act 2), with world translation
and carried owners; it is part of this act's completion contract.

## Character and configuration routes

| Route | Concrete existing contract and setup | Remaining obligation |
| --- | --- | --- |
| Sonic solo / Sonic + Tails | `TestFbzAct1ColdRoute#sonicAndTailsReachAct2FromColdAct1ThroughRealBossAndResults` passed the ordinary cold Sonic + Tails route on the integrated runtime (six-impact boss → sign/results → Act 2 title teardown/control release); see exact source and limits below. `TestFbzNativeCharacterRoutes#everyNativeTeamCanEnterBothActsFromLevelSelectAtTheRomStart`: production level-select selection, ROM start, concrete sprite types, two idle frames | Sonic solo candidate now passes below; representative full-route configuration breadth remains open |
| Tails solo | Same entry method with Tails radius/character assertions; checkpoint method below | Tails solo candidate now passes below; additional flight-specific and configuration coverage remains open |
| Knuckles solo | `TestFbzAct1ColdRoute#nativeSoloColdRouteReachesReleasedAct2`: actual Knuckles, ordinary jumps/glides, real boss/results/title release; 22,055 inputs after the 2026-09-27 controller repair; the independent frozen route adds 50 whole-world replay windows | Additional character-specific geometry and rewind breadth remain open |
| 400/512/640/800-pixel Sonic + Tails | `TestFbzAct1ColdRoute#fourHundredPixelColdRouteReachesReleasedAct2` and `#widerNativeColdRoutesReachReleasedAct2`: actual camera/viewport width and physical boss/results/title/control-release assertions | All four pass in the combined nine-case run below; other width/donor/team combinations remain open |
| S1 Sonic solo, 320px | `TestFbzAct1ColdRoute#sonic1DonorColdRouteReachesReleasedAct2`: real donor ROM and no-spindash assertions; ordinary run/jump controller | FAIL at the lower curved-wall transfer; exact matched baseline/current failure below. Full S1 traversal remains open |
| Width/donor/team lifecycle | `TestFbzAct1RouteHeadless#resultsOwnedReloadAndTitleLifecycleSupportsWidthsDonationsAndEveryTeamShape`: seeded boss-boundary fixture, real results/reload/title lifecycle; widths 320/352/400/512/528/640/800 × off/S1/S2 × five team shapes (105 cases), then native reset | 105-case product plus final native reset PASS in focused validation below. Not full traversal or rendered-width evidence |
| Current standard width/team/donor axes | `TestFbzCompatibilityMatrix#configuredTeamSynchronousTransitionPreflight`, `viewportSynchronousTransitionPreflight`, `donorSynchronousTransitionPreflight` | The current30 production-preset rows plus12 separate512/640 geometry rows are qualified below; historical30 raw-width rows retain their dated scope. Other supported main/team and actual death products remain open; entry/reset does not prove traversal |

## Obligation map

| Obligation | Named test contract / independent oracle and setup authority | Limit or open work |
| --- | --- | --- |
| ENTRY / LOAD | Native-character entry above; `TestFbzAct1RomRuntimeLifecycle#freshLevelEventInitializationClaimsNativeFirstDynamicSlotBeforePlacement` and `outdoorStartupPaletteAndRetainedRingSurviveRealFramePreparation`; real ROM load/frame preparation | Alternate-entry inventory, repeated resets and required breadth still need explicit executed rows |
| INTERACT / EVENTS / BOSS | `TestFbzAct1RouteHeadless#loadedFbz1PlacementStartsOnlyWhenP1ReallyStandsOnItsPlunger` and `p2AndExtraSidekickCanRideTheRealPlungerButOnlyP1CanStartIt`; real placed miniboss from local boundary setup. `TestFbzEventsAct1`, `TestFbzAct1Miniboss` pin ROM branch behavior | Seeded arena evidence does not cover reaching it. Map all encountered carriers, hazards and indoor/outdoor boundaries to local production-binding tests |
| INTERACT: stationary wire cage release | `TestFbzWireCages#stationaryCageReleasesJumpingTailsAtTheCurrentNativeCentre` checks the post-jump centre and fractions while Obj70 restores standing radii and halves horizontal speed. | The solo Tails replay supplies the independent native release. |
| INTERACT | Rotating platforms suppress edge balance for all members. | `TestFbzCarrierFamilyGraphRewind` checks both native member types in the managed, restorable object family. |
| CHECKPOINT / DEATH | `TestFbzCheckpointRoutes#romDecodedActsExposeTheCompleteAuthoredStarpostSet` and `everyNativeTeamDeathReloadsAtEverySupportedCheckpoint`: ROM placement oracle, save checkpoint then production death/reload; Act 1 posts 1–5 × four native teams. `TestFbzAct1RouteHeadless#checkpointDeathReloadRecreatesPristinePlacedBossAndClearsEncounterTransients` | Saved-state setup does not prove physical starpost activation; width/donor respawn product and repeated restart leak checks need mapping/evidence |
| LOAD / ROUTE boundary | `TestFbzActTransitionHeadless#productionReloadPreservesConcreteSstFamiliesAtExactBoundarySlotsAndLinks`, `synchronousReloadCarriesAndReadoptsTheExactOutdoorMotionSlot`, `screenEventReloadPreservesLiveTeamStateAndUsesShiftedWindows`; ROM-backed seeded transition state, production reload | Do not substitute this boundary for a complete Act 1 route |
| REWIND: boss/events | `TestFbzBossGraphRewind#act1MinibossFullNativeGraphRoundTripsAndReplaysDeterministically`; `TestFbzMinibossRewind#forcedReconstructionRelinksAllSimpleChildrenAfterAdverseChildFirstOrder`; constructed non-default object graphs and ROM-owned identities | Inventory before creation, active attack, hit, killing hit, cleanup spots individually; graph reconstruction alone is narrower than every player-contact/clock boundary |
| REWIND: real carried title initialization | `TestFbzAct1RouteHeadless#realBossTitleInitRewindsBeforeAndAfterItsFirstDispatch`: actual six-impact boss/sign/results; complete registry capture immediately before `TITLE_CARD_INIT`, after its dispatch, and after the following dispatch; two restore/replay cycles on each side | Passed in `0d4de81f1`; compare every registry owner and semantic field, including all 64 pattern pixels; only existing documented bookkeeping exclusions |
| REWIND: load/timeline | `TestFbzActTransitionHeadless#realLiveRewindRoundTripsAct1OwnersBeforeResultsPublication` and `realLiveRewindCannotCrossResultsReloadButCanSeekInsideAct2Segment`; real live rewind service | Results reload intentionally severs timeline: test old-history rejection and new Act 2 seek, not cross-boundary restoration |
| REWIND: interactions/world/camera | `TestFbzObjectRewind#eventsPolarityCarriersHazardsAndBadniksRoundTripAndReplayDeterministically`, `TestFbzEnvironmentalGraphRewind` provide local mechanisms | Assign before/contact/held/release and before/active/after redraw, palette and camera-lock spots to each applicable Act 1 binding; unassessed breadth remains open |
| PRESENT / ORACLE | `TestFbzScrollHandler#outdoorDeformUsesBobAndReadThenIncrementE00Drift`, `TestFbzAnimatedTiles`, `TestFbzPlcArtHandoffs`; ROM scripts and event constants. `TestS3kFbzCompleteRunTraceReplay` is the independent complete-run oracle | Complete V5 recording passes in the uncommitted `ai-fbz-native-loading` candidate; nine Act 1 boundary afterstates match whole frames. B2 both ways, B4 forward, intermediate redraws and other event recipes remain open; see current native validation ledger |

## Visual acceptance and execution ledger

[Native validation](../../research/s3k-zones/fbz-validation.md) and the
[amendment](../../research/s3k-zones/fbz-visual-evidence-amendment-proposal.json)
remain authoritative. The new Python/BizHawk host captured a visible native start
and six-frame native candidates for all five AniPLC channels. The paired engine
start matches level frame 35 and raw animation counters after the production
setup pass; terrain raster alignment and cloud phase still differ. `$230` is
placed only in Act 2, as proven by ROM block/chunk/layout decoding. These are
candidate references, not completed paired cadence or checkpoint acceptance.
The frozen checkpoint manifest remains unchanged. See the current native
validation record for exact artifact hashes, regions and outstanding obligations.

Read-only prerequisite check on 2026-09-14:
`tools/tracechaser/bizhawk/preflight_bizhawk_2_11.sh --bizhawk-home $BIZHAWK_HOME`
passed: exact 2.11.0.0 and 30 Lua capabilities. Mono/ffmpeg/pwsh/Lua 5.4 and
the complete Sonic/Tails BK2 exist; display access and fresh pixels were not tested.
That initial preflight produced no accepted capture. Later native execution and its
exporter defects are recorded in the completion record; those PNGs do not close
visual acceptance.

Focused lifecycle evidence on `c31bdbd7a` plus local task changes:
`mvn -Dmse=off -B -Dtest=TestFbzSqueezeOrdinaryRoll,TestFbzAct1RouteHeadless#resultsOwnedReloadAndTitleLifecycleSupportsWidthsDonationsAndEveryTeamShape test`
with absolute verified ROM properties completed in 51.80 seconds. The Act 1
method passed all 105 width × donor × team combinations and the final native
reset. Surefire reports that loop as **one test**, not 106 independently reported
cases. The combined invocation reported 115 tests: 112 passed and three local
squeeze rewind failures; it was not a green run. Those rewind failures were
subsequently resolved and narrowly verified as recorded in the Act 2 ledger.
This proves the seeded results/reload/title lifecycle, not every Act 1 main-character
route, physical checkpoint interaction, complete rewind matrix or visual outcome.

The final eleven-route Act 2 compatibility matrix also passed (62.306 seconds,
zero failures/errors/skips) on the same candidate plus slot-restoration/local
changes; see the [Act 2 ledger](s3k-fbz-act2.md). Those routes begin at cold Act 2
entry and do not close Act 1 traversal or Tails/Knuckles-main route gaps.

## Ordinary cold-route work (base `51677cdd2`)

`TestFbzAct1ColdRoute` uses the ROM start, native Sonic + Tails, live production
hardware readiness, and pad input only. The committed BK2 supplies its opening
pad sequence; comparison rows and recorded readiness never supply route state.
The first ordinary run died at `$0A63/$0BE6` on input frame 2,970: stale
recorded RIGHT walked off a moving platform. Live geometry steering now clears
the `$0A78` chain and the `$0B10`, `$0BC0`, and `$0C90` platform sequence.
Circle forecasts use the actual level clock and native phase; future landing
reachability controls when ordinary jumping starts. Stable placement anchors
track progress, while current coordinates drive steering. Treating these two
coordinate domains as interchangeable reselected the same moving platform;
forecasting the first gap prematurely also regressed it. Both were rejected.
The `$0D90/$0A80` launcher now records actual P1 standing, acceleration and
release, followed by upper-route ascent. Continuous jumping previously skipped
its standing callback and looped below the upper route. Live LEFT steering also
reaches the horizontal wire-cage chain. Subsequent live input steering completes that trap, the upper snake-platform
tower, the `$08B0` trap, upper platform/pole section, screw-door descent,
`$1940` platform-to-wire gap and the `$1B20` rider-triggered rising platform.
Live polarity/clearance inputs now cross the magnetic corridor and physically
activate starpost 4. All three following magnetic carriers, the return plunger
and launcher, three upper rotating gaps, missile bursts and real five-impact
companion release also complete. The final carrier transfer now uses ordinary run-up to clear the low ceiling,
then rides both `$2C80` rotating families through the `$2CE0` floating platform.
The full native Sonic + Tails route **passed once** at `a9354be64` plus the
candidate: 1 test, zero failures/errors/skips, 23.334 seconds Maven / 5.126
seconds class time. It activates checkpoints 4 and 5, reaches the real miniboss,
observes all six scripted impacts and defeat, the falling sign and results, and
waits for actual Act 2 title teardown and released P1 control. The live boss
driver leaves during normal-attack alignment so later, accelerating fans cannot
catch P1 on the plunger. No runtime values were changed. The final integrated native repeat also passes (details below). Representative
configuration traversal is still open; this does not certify Tails-main or
Knuckles-main traversal.

Focused queued command: `python3 tools/testing/maven_queue.py -Dmse=off -B
-Pfbz-routes -Dtest=TestFbzAct1ColdRoute -Ds3k.rom.path=<absolute locked-on ROM>
test`. On `51677cdd2` plus the candidate, the initial diagnostic run had one
error (null-spawn failure formatting); seven subsequent controller checks each
reported one failure and zero errors/skips. Their successive frontiers were
2,970, 3,271, 2,986, 3,111, 3,271, 3,363, and the 35,400-frame route watchdog.
The last check survived the outdoor gaps without dying but did not complete:
23.659 seconds Maven / 6.024 seconds class time. These are red development
checks, not inherited or new passing route evidence.

After merging `46fe2152f`, five further queued one-test checks each failed
with zero errors/skips (Maven 21.037, 21.601, 19.779, 21.043, 24.444 seconds).
The first two prove launcher progression but stale pad continuation eventually
dies near the upper egg prison. The third reaches the wire cages and trap area.
The next two expose premature trap steering/jumping during the curved climb,
which drops P1 onto the lower floor. Survival is the current safety assertion;
continuous no-hurt/ring-loss is not yet certified.

Independent ending allocation regression on `46fe2152f` plus the candidate:
`python3 tools/testing/maven_queue.py -Dmse=off -B
-Dtest=TestFbzAct1RouteHeadless#realBossSignWaitsForGroundAndAllocatesResultsInEarlierFreeSlot
-Ds3k.rom.path=<absolute locked-on ROM> test` passed **1 test, zero failures,
errors or skips**, 50.886 seconds Maven / 1.481 seconds class time. This short
local boundary fixture uses the actual placed boss and all six automatic arm
impacts. It then reserves allocation slots (explicit test setup), makes an
ordinary jump across the real sign countdown, verifies grounded gating and
first-free lower-slot results publication, and observes initialization on the
next object dispatch. It does not substitute for cold traversal.

The subsequent real-title initialization regression is committed in `0d4de81f1`
(on merged `f14a27b51`, including `5f5a73d61`). Queued focused command selects
`TestFbzAct1RouteHeadless#realBossTitleInitRewindsBeforeAndAfterItsFirstDispatch`:
**1 test, zero failures/errors/skips**, 20.069 seconds Maven / 1.998 seconds
class time. The preceding paired run reported 2 tests with one comparison
failure and zero errors/skips (51.259 seconds): allocation passed, while title
forward replay compared newly created `Pattern` identities. The corrected test
compares every pattern's complete 64-byte pixel state, not object identity;
no title/gameplay field is dropped. Full-registry restoration and forward replay
now pass twice before and after actual title initialization.

`3db7af70d` updates the real converted-controller allocation regression after
native camera-worker ownership was corrected: exact 0–3 post-controller free
slots, exact worker prefix/slots, preserved unallocated targets, and four
ordinary updates including the first nonzero worker delta. Queued selection
`TestFbzAct1RouteHeadless#realConvertedEndSignControllerAllocatesExactWorkerPrefixAndRunsFirstTwoUpdates`
passed **4 tests, zero failures/errors/skips**, 23.001 seconds Maven / 3.969
seconds class time. Two preceding 4-row red checks exposed obsolete test setup:
`TITLE_CARD_INIT` is not an initialized provider, and the corrected rebase no
longer loads the former extra StillSprite into the allocation window. Neither
was addressed by weakening worker-prefix or camera-tail assertions.

Ordinary route controller lessons: on a small trap reached from curved terrain,
LEFT cannot brake during the real slope-slip movement lock and prevents neutral
friction. The verified input solution preserves neutral while that lock burns
down, then centres on the trap; it never changes the lock. Directional input
during the subsequent ceiling arc also loses the momentum needed to climb, so
that section retains neutral until the terrain releases P1. At the lower cage,
the route goes down to the floor and uses an ordinary charged roll up the curved
wall; a direct cage-to-platform jump was an incorrect route assumption. The
cold completion assertion now requires results retirement, title completion,
and released P1 control in Act 2, not merely the early seamless reload.


The independent `TestFbzEntryReloadResetMatrix#coldEntryAndRepeatedProductionReloadsIsolateActOwners`
passed **30 rows, zero failures/errors/skips** in `ad293afee` (executed on `15976fff2` plus the new test)
(23.909 seconds Maven, 3.764 seconds body). Its product is both FBZ acts × widths
320/400/512/640/800 × donors off/S1/S2, with concrete Sonic + Tails. Each row
checks the cold ROM start, then two opposite-act `loadZoneAndAct` →
`resetState` + target-load cycles: actual viewport, composed rules, fresh event
and runtime owners, and no seeded trigger/shake/reversal or standing/riding
contact leakage. Command: `python3 tools/testing/maven_queue.py -Dmse=off
-Dtest=TestFbzEntryReloadResetMatrix -Ds3k.rom.path=<absolute S3K ROM>
-Dsonic1.rom.path=<absolute S1 ROM>
-Dsonic2.rom.path=<absolute S2 ROM> test`. This is entry
and reset breadth, not full traversal, other-main-character coverage, death or
checkpoint restoration, or pixel acceptance.


### Integrated ordinary-route evidence and rejected breadth experiments

On `4d9bcf459` (including `74b91937d`, `1e8e86743`, and `c45a977ce`) plus
the final controller, the native 320-pixel Sonic + Tails cold route passed:
**1 test, zero failures/errors/skips**, 23.530 seconds Maven / 5.788 seconds
class time, **27,051 ordinary frames** through actual Act 2 control release.
The queued command was the cold-route command above. Configuration checks
verify actual camera and viewport width, concrete Sonic/Tails CPU ownership,
and donation state; session overrides and viewport are restored. A live
low-platform gate, safe-floor run-up and centre landing replace the third
magnetic carrier's previously phase-sensitive jump from rest.

The seven short encounter/ending cases separately passed on the preceding
`74b91937d` integration plus corrected assertions: **7 tests, zero
failures/errors/skips**, 6.437 seconds Maven / 5.730 seconds class time. Command:
`python3 tools/testing/maven_queue.py -Dmse=off -B
-Dtest=TestFbzAct1RouteHeadless#realConvertedEndSignControllerAllocatesExactWorkerPrefixAndRunsFirstTwoUpdates+realBossTitleInitRewindsBeforeAndAfterItsFirstDispatch+realBossSignWaitsForGroundAndAllocatesResultsInEarlierFreeSlot+placedBossAutomaticallyReachesSignLandingResultsCompletionAndEventsFg5
-Ds3k.rom.path=<absolute locked-on ROM> surefire:test`. The earlier combined
`-Pfbz-routes` invocation executed only the tagged cold test; it did **not**
execute these untagged short methods. The one short failure was the obsolete
publication-frame `+2` bound expectation: `FBZ1BGE_Normal` subtracts `$2E00`
from both current X bounds then branches directly to `FBZ1BGE_GoDeform`. The
correct `$20/$A0` bounds retain the rest of the actual publication/owner checks.

A four-case breadth assessment passed native Sonic + Tails but failed the
400-pixel camera setup (stale session), Sonic solo traversal near `$0CA5/$08AC`
at frame 25,362, and S2-donor traversal near `$09CD/$0A45` at frame 3,033
(4 tests, 3 failures, no errors/skips, 28.314 seconds Maven). Fixing width
setup exposed a real 400-pixel controller frontier at the early `$0A78` chain,
not width coverage. A common chain-height gate was rejected: the first version
required an unreachable height; the revised version cleared that chain but
changed native timing and exposed later upper-route failures (2 failures, no
errors/skips, 29.118 seconds Maven). The accepted native controller excludes
that experiment. The subsequent 400-pixel ordinary route passes below. Other wider viewports,
solo, S1/S2-donor and other-main-character full routes remain open; none are
represented by a passing load-only test.


## Ordinary 400-pixel route follow-up

On `d36a68ef0` plus the width-specific controller,
`TestFbzAct1ColdRoute#fourHundredPixelColdRouteReachesReleasedAct2` passed
**1 test, zero failures/errors/skips**, 23.541 seconds Maven / 5.676 seconds
class time, completing in **25,765 ordinary frames**. Command:
`python3 tools/testing/maven_queue.py -Dmse=off -B -Pfbz-routes
-Dtest=TestFbzAct1ColdRoute#fourHundredPixelColdRouteReachesReleasedAct2
-Ds3k.rom.path=<absolute locked-on ROM> test`.
The route verifies the actual 400-pixel camera/viewport, preserves the native
Sonic + Tails setup, and reaches the same six-impact miniboss, sign/results,
Act 2 title teardown and released P1 control as the native-width route.
It does not establish continuous no-hurt/ring-loss, another donor or team,
rendered pixels, or a width Cartesian product.

The wider camera changes object activation timing. Its independent input
branches use actual bent-pipe/snake contacts, all eight spinning-pole grabs
and ordinary climbs/releases, raised magnetic-platform clearance, and the
real rider-triggered platform descent. The two lower oscillating steps use
actual support/height handoffs. The second wire cage needs a short jump from
the intermediate platform: jumping directly through its upper band starts
its native 40-update landing cooldown. The final cage-to-platform transfer
walks off near the predicted upper arc; `sub_39F7E` advances the actual wire
angle by four units per update. This prediction consumes live player speed,
acceleration and angle solely to choose ordinary input.

Rejected controller approaches are retained here, not in runtime: walking
into the raised bent-pipe sides stalled; one-sided descent met the left wall;
a full jump between cages triggered the native cooldown; jumping at the last
cage met its low ceiling; choosing the current high arc ignored the time to
walk off. At the rising `$1B20` platform, full ordinary charge overshot its left
edge, while heavy braking before the curve missed its right top edge. Fewer
ordinary charge taps (observed charge threshold `$400`, versus the original
route's `$600`) plus live landing steering complete that transfer. All native
320-pixel input branches remain intact. The eighteen preceding focused
400-pixel controller checks each reported one failure and zero errors/skips;
they were development frontiers, not partial passing routes.


Final combined verification after merging runtime `0b91327a1` and event carry
`20dfa3877` (worktree source `361218525` plus the cleaned controller) passed
**2 tests, zero failures/errors/skips**, 55.889 seconds Maven / 9.424 seconds
class time. Command: `python3 tools/testing/maven_queue.py -Dmse=off -B
-Pfbz-routes -Dtest=TestFbzAct1ColdRoute
-Ds3k.rom.path=<absolute locked-on ROM> test`. Native 320-pixel completion
remains **27,051 ordinary frames**; 400-pixel completion remains **25,765**.
This is focused route validation; parent delivery owns combined runtime and
structural verification. The native and representative wider route are proven,
while the other character/donor/full-route breadth gaps above remain explicit.


### Settled B1 whole-frame follow-up

Both B1 afterstates now have zero full-frame pixel, Plane-B and palette
mismatches after the S3K TIME glyph/life-digit palette corrections. The
[validation record](../../research/s3k-zones/fbz-validation.md#b1-whole-frame-hud-correction-2026-09-14-follow-up)
contains commands, hashes, focused results and the comparison video identity.
Before/mid redraw phases, other whole-frame checkpoints and retained B2/B4
sprite presentation remain open. Native solo cold-route evidence follows.


### Native solo, donor and viewport cold-route expansion (candidate)

On pinned base `6897a6048` plus uncommitted `ai-fbz-native-loading` changes,
five routes reach released Act 2 through the real boss and results:

| Route | Ordinary frames |
|---|---:|
| Native Sonic solo, 320px | 20,909 |
| Native Tails solo, 320px | 22,448 |
| S2 Sonic solo, 320px | 20,909 |
| Native Sonic/Tails, 320px | 27,563 |
| Native Sonic/Tails, 400px | 26,188 |

Queued command: `test -Dmse=off -Pfbz-routes -Dsurefire.forkCount=1
-Dtest=TestFbzAct1ColdRoute -Ds3k.rom.path=<absolute locked-on ROM>
-Dsonic2.rom.path=<absolute S2 ROM>`. The completed
`routes-glide-release-and-platform-phase-profile` invocation has nine cases:
five passes, four failures, zero errors/skips (26.15 seconds test body,
43.334 seconds Maven). Knuckles clears the three early rotating gaps but
fails at the late magnetic carriers; 512/800px fail the first outdoor transfer,
and 640px stalls in that platform sequence. S1 full Act 1 is still absent.
These are test-controller frontiers; they do not establish gameplay defects.
The earlier invocation without `-Pfbz-routes` selected zero tests and is not
validation evidence.

The controller uses pad inputs and live geometry only. This is focused
candidate evidence, not certification of all donors, widths, teams, rewind
checkpoints or the integrated tree.


### Whole-frame and wider-route follow-up

The current candidate has nine accepted Act 1 whole-frame boundary afterstates:
B1/B3/B5/B6 both directions and B4 reverse. Both established Act 2 afterstates
also match, making eleven across FBZ. B5 and Act 2 preserve their declared
control prerequisite. B6 now starts from the same native fresh-entry state as
other Act 1 fixtures. This does not close the intermediate/SAT/event matrix;
see the [native validation ledger](../../research/s3k-zones/fbz-validation.md).

The wider snake-platform driver now predicts where the moving segment will be
when the player's feet reach its top. The 640px native Sonic/Tails route reaches
released Act 2 control in **26,689 ordinary frames** in the completed
`routes-wide-snake-intercept` invocation: three cases, one pass/two failures,
zero errors/skips, Maven34.244 seconds. Previously it reached the boss only at
frame31,993 and timed out after three impacts; both arms/all ten links were
present and patrolling. This rejects missing-child allocation or a frozen
boss as explanations for that run. The 512/800px cases remain open, and the
latest combined nine-case result is still five passes/four failures before
this subsequent focused 640px pass. No broader all-route pass is claimed.


The subsequent combined nine-case check (`routes-transfer-geometry-and-pole-wait`)
has **six passes/three failures**, zero errors/skips, Maven 49.885 seconds.
A focused carrier run-up follow-up adds a **512px native Sonic/Tails pass in
21,568 ordinary frames**: six selected cases, four passes/two failures,
zero errors/skips, Maven 36.658 seconds. The other focused passes are native
Sonic/Tails solo and 640px. Knuckles' upper carousel and 800px pole/missiles
remain input-controller frontiers; S1 full Act 1 is still absent. Seven of
the nine established route cases now have passing evidence, with three of
those carried from the unchanged paths in the earlier combined invocation.


The next focused run (`routes-upper-carousel-runup`) adds an **800px native
Sonic/Tails pass in 23,163 ordinary frames**. Six selected cases: five passes,
one Knuckles failure, zero errors/skips, Maven 38.861 seconds. Eight of the
nine established cases now have passing evidence; the most recent combined
nine-case run is still the earlier six-pass/three-failure result. Knuckles'
upper carousel remains open, independently of the absent S1 full-act route.


**Established cold-route controller matrix closed on the candidate:** the
combined `routes-nine-final` invocation passes all nine cases, zero failures,
errors/skips, Maven 52.101 seconds (32.83 seconds test body). Native Knuckles
solo completes in 22,162 ordinary frames. This supersedes the earlier partial
combined results. An explicit S1 donor case is now being measured separately;
this does not close retained-SAT/intermediate visuals, Hyper progression,
rewind breadth, or integration validation.


### S1 lower-curve matched baseline

The explicit S1 full-act test remains red at the lower curved-wall transfer.
On identical fixture source and absolute S3K/S1 ROM paths, pinned unchanged
production base `6897a6048` and the current candidate each complete one test
with one failure, zero errors/skips (Maven 24.108/23.359 seconds). The entire
failure diagnostic and final 45-frame history are identical; this is an
existing route/controller frontier, not an introduced production regression.
See the [command, hashes and rejected approaches](../../plans/2026-09-14-fbz-completion.md#matched-attribution-of-the-s1-route-gap).
Nine established routes pass together; S1 full-act traversal is not certified.

Retained presentation follow-up (2026-09-15 candidate on `dedd18877`): all nine
established Act 1 cold routes still pass with identical completion frame counts.
The S1 full-act case reproduces the same failure plus all 45 history frames on
unchanged destination production code and the candidate. This remains a route
controller gap, not a new runtime regression or proof of impossibility. All
twelve Act 1 settled native/engine boundary afterstates now match whole-frame
pixels, palette and descriptors. Production full-registry capture/restore and
forward replay preserve both sprite tables and the separately published HUD
counters; the focused/strict invocation passes 97 checks, zero skips. See the
[validation ledger](../../research/s3k-zones/fbz-validation.md) for remaining
intermediate-frame and whole-zone coverage limits.

Retained-presentation follow-up (2026-09-15): real-boss title-init rewind now
excludes the results renderer's rebuildable cache flag while retaining its
gameplay readiness/timing state. The existing full-registry oracle passes in
the final 158-case focused run, with no skips; the full strict FBZ replay also
passes. All 36 fresh B2 capture PNGs match the reviewed v2 inputs exactly.


Incoming MHZ2 campaign follow-up (2026-09-23): the cold MHZ1→MHZ2→FBZ1 route
now restores and forward-replays45 neutral inputs in released FBZ1. It exposed
retained-plane reconciliation resubmitting the historical background palette
write after both palette adapters had restored their captured state. The
reconcile path now rebuilds only the tile plane. The independent
`TestFbzAct1RomRuntimeLifecycle.restoredPlaneDoesNotRepublishItsHistoricalPaletteWrite`
and retained-plane/native-row/event regressions pass in the24-case focused
selection at22:20 BST on b6c1147a2 plus campaign edits; exact command and
limitations are in the [campaign audit](../../audits/2026-09-22-sk-zone-bring-up.md).
This is native320 Sonic incoming/replay evidence, not broader act certification.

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

## Knuckles pole animation ownership follow-up (2026-09-27)

Candidate based on58001b58e: `TestKnucklesObjectControlAnimation` enters the
placed$7B pole at$A08,$1E8 while gliding, at320/800. Native loc_3C0DC/sub_3C010
owns the raw pole pose while Knuckles_Control clears double_jump_flag. The
shared ownership split preserves that pose instead of clearing the object's
bit1 gate together with the old ability. Incoming ability state, capture,
held state and forced object recreation/forward replay are covered. These two
cases pass in the queued focused run; broader verification and integration
remain pending. Existing full-act/native/presentation gaps are unchanged.


### Seamless sprite-publication follow-up (2026-09-27, candidate)

`TestLevelSpritePresentationLifecycle` independently exercises FBZ/MHZ/SOZ/LRZ/
DEZ reloads: pending/published SAT and HUD counters survive, while fresh loads
still clear them. Shared validation and exact route limitations are recorded in
[the campaign audit](../../audits/2026-09-22-sk-zone-bring-up.md#seamless-sprite-publication-and-mhz-scroll-carry--2026-09-27).
This adds transition coverage, not another whole-act or native-pixel certification.

## Solo Tails cold completion repair (2026-09-27 candidate)

The inherited2835 death is repaired through controller input only on runtime
`6088735c8`: earlier outdoor takeover and ordinary flight reach the moving
platforms and upper lift. The22,448-button frozen route reaches actual Act2 at
21836 and released Tails at(343,1520), no deaths or gameplay seeds. Independent
fresh capture matches every author row on all12 common state fields; boss/results
and incoming stills were inspected. The new `TestFbzTailsColdRouteCapture` owns
whole-world replay checks; final execution/integration are pending in the
[campaign audit](../../audits/2026-09-22-sk-zone-bring-up.md). The seven-step
pre-reload results window and independent post-reload checks are not live-history
isolation evidence. Native320 solo Tails completion does not close wider/donor
products, Knuckles' inherited Act1 failure or native pixel acceptance.


The new results replay exposed an additional inherited runtime gap: converted
chain links stopped after rewind when their old arm no longer existed, and the
missing vertical cull kept fallen links alive. The candidate also corrects
capsule-fragment MoveSprite gravity against the ROM. Three independent short
baseline regressions fail as expected. These boss-family changes and the full
frozen-route replay await candidate execution; the earlier base-runtime video
is not final corrected-debris evidence.


Candidate execution now passes the frozen route with44 whole-world restore/two-
cycle replay windows, including the bounded results window and two incoming
Act2 spots. Ordinary movement after release is asserted. The separate166-case
children/rewind/S3K focused selection passes with zero skips. Sonic and320/400
team controls still complete at their original frame counts; Knuckles retains
the identical13839 failure. These are focused results, with integration and
final candidate video verification still pending.

Final candidate footage is verified at
`$HOME/Videos/OGGF/fbz-bring-up/campaign-20260927-tails-cold-act1-320-fixed/capture.mp4`.
All22,448 input-driven state rows match the author, zero deaths;78 corrected
defeat-debris frames distinguish it from the base-runtime movie. Integration
remains pending.


## 2026-09-27 — Knuckles cold Act1 route recovery (candidate)

Base `760a22892`, isolated `feature/ai-fbz-knuckles-route`. The inherited
13,839-input Knuckles failure was an input-controller frontier. Knockback could
return him to the prior upper hub while the controller retained the next hub's
stage; explicitly retrying that transfer reaches the later carousel. Early
jumps/glides there hit the moving member's side, and accepting any rotor as a
successful landing could leave the controller waiting on the lower rotor.

The accepted input waits on the floating platform for the upper outer member
to approach the bottom of its arc from the left, uses an ordinary jump, and
requires an upper-family landing before advancing. No production physics,
collision, object phase, health or position changes. The controller's temporary
frame logging is not part of the candidate.

`fbz1-knuckles-cold-320.script/.bk2` freezes22,055 ordinary inputs, Knuckles
solo/native320/donor off, with one neutral production setup step before the
recording. Actual Act2 reload is authored input21,436; the final released
position is(343,1516). The fresh production capture matches all22,055 authored
rows on twelve gameplay fields with zero deaths or sidekick rows.
`$HOME/Videos/OGGF/fbz-bring-up/campaign-20260927-knuckles-cold-act1-320/capture.mp4`
contains6,056 frames,60fps,640x448,100.933 seconds from input16,000. Full decode
passes; upper-carousel, boss and incoming Act2 stills inspected. Runtime is
integrated760a22892. This is engine route/presentation evidence, not emulator
pixel parity.

`TestFbzKnucklesColdRouteCapture` independently replays the frozen buttons with
whole-registry restore and two forward cycles at traversal, rotating members,
upper carousel, checkpoints, boss impacts, sign/results and incoming Act2.
Intervals stay on one side of the measured reload; live-history isolation is
not claimed. That test and all five existing native/400px controller products
are queued for candidate Maven verification. Wider/donor/native-presentation
obligations remain open; this candidate is not integrated or pushed yet.


Candidate normal Maven verification now passes all6 cases with0 failures/errors/
skips in2m55, Java21/DISPLAY=:0/absolute S3K ROM/serial queue:
`-Pfbz-routes -Dtest=TestFbzAct1ColdRoute#sonicAndTailsReachAct2FromColdAct1ThroughRealBossAndResults+fourHundredPixelColdRouteReachesReleasedAct2+nativeSoloColdRouteReachesReleasedAct2,TestFbzKnucklesColdRouteCapture test`.
The existing five controller products complete at20,909(Sonic),22,448(Tails),
22,055(Knuckles),27,563(native pair) and26,188(400px pair). The independent
frozen Knuckles route passes50 whole-world windows, each replayed twice,
77.55s test body. These are focused route checks, not a new full-suite pass.
Integration and destination verification follow.


### Route drawing policy follow-up (2026-10-09)

The affected cold-route/checkpoint JUnit checks now simulate every input and
service queued render work every tick, with drawing at snapshot/replay and
playable/load checkpoints. Complete forward/replay branches stay fully drawn;
discarded screenshot readback is omitted. Their normal result establishes route
behavior and these drawn checkpoints, not presentation on every intervening frame.
For every-frame drawing use `-Dopenggf.tests.drawEveryFrame=true`. The bounded
state/pixel controls and their limits are described in the
[headless testing guide](../../../guide/contributing/headless-testing.md).
This performance change supplies no new native reference, full-route visual
certification or missing viewport/donor/character coverage; inherited gaps remain.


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

This act contributes200 products over all its authored posts and all five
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

Existing FBZ solid collision getters now use the established bounded immutable parameter factory with their complete dimensions/offsets unchanged. The squeeze adapter skips discovery only in impossible ARMED cases and retains exact CONSUMED rearming; winning native/current projections are reused. The FBZ squeeze audit records focused behavior, supported arrival widths/donors and rewind evidence.

The [query/allocation audit](../../audits/performance/2026-10-22-native-object-query-performance.md)
and its companion implementation records own exact tested states, commands and
remaining delivery checks. These local checks do not close inherited viewport,
donor/team, full-route, load/respawn, audiovisual or whole-world rewind products.

## Indoor return tile-ring initialization — 2026-11-02

`TestFbzAct1RomRuntimeLifecycle.indoorReloadSeedsRowsAtRestoredCameraHeight`
checks the initial indoor Plane-B descriptors at a restored camera Y of `$500`.
FBZ1 background initialization must fill the physical 256px ring starting at
its effective background Y, aligned to 16px, rather than source world Y zero.
The deformation bands index world Y, so a zero-origin fill at an interior
return pairs the bands with unrelated artwork until ordinary scrolling replaces
those rows. ROM `loc_528A4` calls `Reset_TileOffsetPositionEff` before
`Refresh_PlaneFull`; the latter writes sixteen successive 16px rows.
This descriptor check supplements retained-row and rewind tests; it does not
certify special-stage gameplay or native pixel parity. Existing route, viewport
and donor gaps remain as recorded above.

Focused validation: `TestFbzAct1RomRuntimeLifecycle`,
`TestFbzRetainedPlaneNativeRows`, `TestFbzScrollHandler`, `TestFbzEventsAct1`
and the four required S3K loading selectors completed 83 tests with no
failures, errors or skips using the original locked-on ROM. The new test
failed on the pre-fix implementation at world Y=608. No visual capture was
performed for this correction.

## Music ownership follow-up (2026-11-02)

The [cross-game music audit](../../audits/2026-11-02-music-transitions.md)
records corrected native request IDs and/or level-restore selection affecting
this route. Restoration selects the apparent playlist and P1 invincibility at
the native boundary. These local checks do not requalify this matrix’s inherited
route, viewport/donor/team, lifecycle or audible-comparison gaps.

## Magnetic-platform crush follow-up (2026-11-02)

`TestFbzMagneticPlatformObjectManagerIntegration` now covers a grounded Sonic
beneath the real offset solid: crush enters death, preserves rings, and rejects
later object-owned damage. `TestDeathRadiusTransition` covers direct death draw
with a preserved hurt timer, timer freeze, and a hurt-floor callback that must
not request ring loss after death. Existing route, viewport, donor, character,
rewind and native pixel-comparison gaps remain; these bounded checks do not
certify the full act or establish the exact timing of the reported ring scatter.

## Super transformation on a landing (2026-12-01)

`TestSonic3kSuperStateRewind` checks that Sonic switches to the Super animation
set at transformation start. It checks that a later Walk write survives
animation dispatch and rewind while the palette fade is active.
`TestS3kSonicTailsFbzSegmentTraceReplay` supplies a recorded landing on the
transformation frame. Other transformation routes, configurations and
native pixel comparisons remain open.

## Powered edge balance (2026-12-01)

`TestPlayableSpriteMovement` checks the terrain edge where ordinary Sonic
uses the precarious balance pose. Super and Hyper Sonic share the profile
that selects the single pose from `loc_1126E` (sonic3k.asm:22645-22647).
The Sonic+Tails FBZ segment checks the raw animation after Super Sonic
stops at the ledge. Wider route and presentation obligations remain open.

## Spindash release at a drop-off (2026-12-01)

`TestPlayableSpriteMovement#spindashReleaseProbesDropWithLiveVelocity`
checks that releasing Down publishes inertia while the floor probes
use the original x and y velocity. It exercises a reachable shallow
drop and a deeper drop with no attachment. The second owner is
`TestSonic3kSpikeObjectInstance#zeroVelocityLeftFaceStillClearsAirborneInertia`,
which checks a real solid pass against upright spikes. The Sonic+Tails
segment exercises both dispatches. The original X velocity survives
the release at frame 11273, and a later left-face spike contact clears
the stored launch inertia at 11286.

## Vertical wire cage secondary rider (2026-12-02)

`TestFbzWireCages#verticalCageSecondPlayerChecksArtLoadAndSignedControl`
uses native pose art and checks all four admission cases. It covers the
Player 2 height window and standing bit after a changed Player 1 pose,
the unchanged-pose height limit, and the negative object-control
rejection. The Sonic+Tails segment observes Player 2's capture,
despawn, and re-entry.

## Wire cage horizontal lifetime (2026-12-02)

`TestFbzWireCages#wireCageKeepsItsSlotWhenTheCameraMovesVerticallyAway`
checks the lifetime with an empty cage outside the vertical viewport.
`Delete_Sprite_If_Not_In_Range` (sonic3k.asm:37341-37358) tests the coarse
horizontal distance after player processing. The replay moves the camera
far enough vertically to exercise the retained cage and Sonic's return
into its capture range.

## Elevator left-side stop (2026-12-02)

`TestFbzElevatorObjectManagerIntegration#descendingCarClearsGroundSpeedForAnAirborneZeroXSpeedLeftContact`
runs the car's sloped solid through the object loop. It covers the
horizontal separation, clearing both speed words with zero incoming X
velocity, and preserving the airborne state and Y velocity. The
Sonic+Tails segment observes the same contact while Tails is falling.

## Upright spike damage after the offscreen solid skip (2026-12-02)

`TestSonic3kSpikeObjectInstance#uprightSpikesReadRetainedSidekickStandingBitAfterSkippedSolid`
covers a jumping Tails with a live standing bit. Below the viewport,
the spike's solid pass skips Tails and the retained bit admits the
damage routine, including its subpixel Y rewind. On-screen Tails
clears the bit during the solid pass. The Sonic+Tails segment observes
the offscreen case in the native route.

## Vertical wire cage airborne capture (2026-12-02)

`TestFbzWireCages#verticalCageAirCaptureUsesStandingRadiusWithoutClearingVerticalSpeed`
checks a rolling Tails entering the vertical cage from the air.
`sub_33C34` (sonic3k.asm:70207-70227) invokes `Player_TouchFloor` before
the cage reads the standing radius for its orbit. The cage uses the same
vertical speed to set ground speed. The Sonic+Tails segment observes
this capture immediately before Tails leaves the camera's active area.

## Wall checks after Tails despawns from a cage (2026-12-02)

`TestSidekickCpuDespawnParity#s3kDespawnMarkerReturnsToCatchUpFlightRoutine`
starts Tails with the vertical cage's wall-check suppression active.
`sub_13ECA` (sonic3k.asm:26840-26849) replaces the object-control byte,
clearing its wall-check bit while keeping the native position fractions,
velocity and animation. The standalone segment checks a ground-wall
contact after the marker and return to ordinary movement.

## Flight keeps a fast jump's upward speed (2026-12-04)

`TestPlayableSpriteMovementTailsFlight#establishedFlightKeepsItsUpwardImpulseWhenJumpIsReleased`
starts Tails in established flight at y_vel -$0630 with the button
released. `Tails_Stand_Freespace` (sonic3k.asm:27593-27595) tests
`double_jump_flag` first and branches to `Tails_FlyingSwimming`, which
never calls `Tails_JumpHeight`, so the -$0400 release cap does not
apply. Flight gravity alone gives -$0628. The solo Tails segment
observes this one frame after flight starts, and a native GPGX write
probe confirms the same velocity and Y fraction.

## Platform block balance width (2026-12-04)

`TestFbzPolePropellerPistonAndBlocks#pistonAndEveryBlockSubtypeDecodeExactMotionAndSolids`
checks each block subtype's balance width. `Obj_FBZPlatformBlocks`
(sonic3k.asm:80079-80085) writes `width_pixels` from `byte_3C344`, and
the balance test at `loc_14A16` (sonic3k.asm:27847-27866) reads that
byte rather than the solid width. The solo Tails segment stands Tails
16 pixels right of a $20-wide block's centre, where the cartridge plays
the Wait pose instead of Balance.

## Magnet ceiling probes and spike ball wait states (2026-12-04)

`TestFbzMagneticObjects#spikeBallHoldsAtTheNativeCeilingUntilTheMagnetTurnsOff`
and the magnetic cases in `TestFbzBlaster` pin the probe entry. The ball's
rising pointer `loc_3B1C4` and the Blaster's `loc_895C6`
(sonic3k.asm:78904-78914, 186627-186635) call `ObjCheckCeilingDist`, the
upward `FindFloor` entry. The ball then waits in `loc_3B1EA` or
`loc_3B1B2` (78895-78919) without moving until `_unkF7C1` flips. The
solo Tails segment checks a falling ball hitting Tails one frame after the
magnet switches off.

## Bent pipes keep the X-only lifetime (2026-12-04)

`TestFbzSnakeAndRotatingPlatforms#bentPipeStaysLoadedFarAboveTheCameraWhileItsXIsInRange`
pins the lifetime. `loc_3B718` (sonic3k.asm:79301-79311) ends in
`Sprite_OnScreen_Test` (37302-37307), which tests only the coarse X distance.
Two FBZ1 pipes, `$1D82/$8319` and `$1E27/$8213`, set the layout's
load-regardless-of-Y bit. The native solo Tails segment keeps them in slots
21 and 6 while the camera is near Y $0800, so its f9235 ring spill fills slots
37-63. The engine pipe deleted itself with a vertical on-screen test, which
moved every later allocation down by two slots and changed the spilled rings'
slot-phased floor checks.

## Sonic and Tails through the act transition (16 December 2026)

`TestFbzActTransitionRoutes` selects each menu preset with donor off.
It starts a fresh Act 1 at `($0060,$076C)`, checks CPU Tails' leader,
and runs the pending initial sprite pass before the first input.
The five recordings in `src/test/resources/routes/s3k/` contain only
the first controller's buttons. The originals used `d39dffefeb`
with the floating platform fix using the historical cold-route driver
from `4dc3f63510`. The driver handles moving platforms and the approach
to the boss. The test reads the resulting movies without that driver.

| Width | Movie | Pad rows to released Act 2 |
| ---: | --- | ---: |
| 320 | `fbz1-team-cold-released-fbz2-320.bk2` | 27,564 |
| 352 | `fbz1-team-cold-released-fbz2-352.bk2` | 25,016 |
| 400 | `fbz1-team-cold-released-fbz2-400.bk2` | 25,553 |
| 528 | `fbz1-team-cold-released-fbz2-528.bk2` | 28,760 |
| 800 | `fbz1-team-cold-released-fbz2-800.bk2` | 26,126 |

The 17 December repairs cover the two widest team routes. The
TechnoSqueek range correction in `0281b6954c` keeps an enemy on screen
that the original recordings passed without touching. At 800 pixels,
the enemy at `($05C8,$0A48)` is 776 pixels to the right of the camera
when it appears. The old route bounced at input 1,993 and died at
2,651. Jumping without holding right at 1,986 avoids the bounce.
At 528 pixels the first bounce came at 1,755. The new route starts
the jump at 1,756 instead of 1,749. Inputs count from zero.

Both movies keep their lengths and their original prefixes. Steering
through later platforms and chains brings the team back to the same
exit. At 528 pixels 55 input rows changed, with the last 5,883 unchanged.
At 800 pixels 12 changed, with the last 9,180 unchanged. The other
three team movies are unchanged. These are engine routes. Cartridge
timing at the wider sizes remains unverified.

Each replay reaches the miniboss, six scripted impacts, defeat, signpost,
results and released Act 2 control without losing the player.
`InputLogAuthorTool` round-tripped all five and a separate decoder
matched every mask. At 352 the earlier controller missed a rotating
platform. The 528 route approaches the falling platform on the right,
takes a short hop to the chain and waits for the carousel arm. These
are route choices. Only the 800 crossing exposed the missing platform
offset. No gameplay branch selects inputs by width.

`TestFbzFloatingPlatformTransition` checks the carried object at slot
35 through the real offset operation. Its live X changes from `$2CE0`
to `$FEE0`. The original range anchor stays at `$2CE0`. Recreating
the platform at this boundary must preserve that anchor and produce
the same next bob and removal.

Run `python3 tools/testing/maven_queue.py -Dmse=off -Pfbz-routes -Dtest=TestFbzActTransitionRoutes test`
with the locked-on ROM. The recordings establish cold route completion
for this team. They provide no native movement oracle for extended
widths and cover neither the rest of Act 2 nor other rosters.
