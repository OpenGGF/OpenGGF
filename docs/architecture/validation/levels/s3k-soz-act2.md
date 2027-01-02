# S3K Sandopolis Act 2 coverage matrix

[Recorded route, December 2026](../trace/2026-12-14-five-game-trace-validation.md).
A powered bird can hit the sand cork without a second playable character. The
cork publishes the break pass and its debris leaves the collision list. The
boss wall checks the player after moving. The Sandworm warning and splashes
run to their individual exits. Follow the fading ghosts' slots through the
boss and results allocation on the Knuckles route.

Routine selection update (2026-10-27): the reviewed full configuration products
and long cold-campaign qualifications in the [local budget record](../../research/2026-10-27-local-validation-cost.md#thirty-minute-local-command-target)
now require explicit `exhaustive-audit`. Short real contact, lifecycle and
restore/forward witnesses remain routine. Historical qualification rows retain
their original source/input scope; a current smoke pass does not renew deferred
cold reachability, accumulated route state or every replay window.

Canonical slot: `S3K_SANDOPOLIS_2`; ROM zone `$08`, act index 1, SKL pointer set.
Status: dated native-movement solo Sonic, solo Tails, solo Knuckles and Sonic + Tails cold completion at width320,
with rendered whole-world rewind checks and actual LRZ timeline isolation.
Knuckles also has a separate 800px cold completion with the same replay obligations.
The [2026-10-13 controller refresh](#knuckles-800px-controller-refresh-2026-10-13)
passes its independent frozen-input check. On current pinned `fbeb962da80d3ec4ab726ad2b77e4b241c312e00`,
the two maintained Knuckles cases fail as recorded below; the dated completion
claims do not certify these current routes. Other current route coverage remains
with the delivery lead.
Full methodology acceptance, broader routes and native/visual parity remain open.
“Native” configuration here means the engine movement profile, not emulator
parity. Dated evidence retains its original scope; the final
[Cold controller completion](#cold-controller-completion) closes only that route.
Owning [v2 execution plan](../../plans/2026-09-15-soz-methodology-v2.md) and
[placed inventory](../../research/s3k-zones/soz-object-inventory.md).


## Background after the boss

`loc_56676` (sonic3k.asm:114719-114731) and `loc_566A8` (sonic3k.asm:114737-114742)
refill the plane and maintain its rows from `$200`. Follow Tails through
the boss exit with `soz2-tails-400-off-boss-exit.bk2` from the positioned
start in `TestSozBossExitRoutes`. At 400 and 800 pixels in Native mode,
check the masonry behind the capsule once the wall clears. It should extend
across the visible room without a black strip. The moving boss wall still
uses its own camera. This picture check does not cover the other characters.

## Opening sandfall priority regression (2026-11-02)

The seamless entry retains the player's art priority and places Sonic at centre
`$0140,$03AC` (`loc_55C84`). The first ROM path marker is at `$0140,$0380`,
subtype `$01`: `loc_1CD3C` initializes its side with strict `>`, then falls through
to `sub_1CDDA`, whose crossing test includes equality. That first pass therefore
clears high priority before the opening sandfalls. Seeding the latch with `>=`
and returning loses that write, leaving Sonic in front until another marker.

`TestPlaneSwitcherStateIsolation.initialEqualityExecutesNativeCrossing` covers
this entry with inherited high priority, plus both axes and the shared S2 owner.
Off-marker starts and grounded-only gates retain their native behavior. The
existing per-player isolation and rewind cases cover independent crossing
latches and restoration. The focused class passes 13 tests with zero failures,
errors or skips on the implementation based on `27a693ef9` (Java 25.0.5). This local trigger check does not certify a new cold
route, visual parity, donor/viewport breadth, or the inherited matrix gaps below.


## Current Knuckles cold-route limits (2026-10-22)

An exact three-case focused selection on pinned
`fbeb962da80d3ec4ab726ad2b77e4b241c312e00` includes
`TestSozColdRouteCapture#knucklesColdActTwoCompletesWithPuzzleReplayAndPlayableLavaReef`
and `#knucklesWideColdActTwoCompletesWithPuzzleReplayAndPlayableLavaReef`.
The native320 case fails the survival assertion at zero-based input **12288**;
the 800px case fails it at **24051**. The third selected case is solo Knuckles
Act1, recorded in the [Act1 matrix](s3k-soz-act1.md). All three execute with
zero skips or aborts. Separate uninterrupted ordinary observations reproduce
the two Act2 deaths at `(5272,845)` and `(8583,172)` respectively.

The configuration is native Knuckles, donor off, no followers, intro enabled,
with the actual initial ProcessSprites pass consumed. Java 25.0.5 uses
surfaceless EGL and no-device audio with no desktop/display connection. The
absolute S3&K ROM has SHA-1 `CFBF98C36C776677290A872547AC47C53D2761D6`.
No Act2 controller, count, expected result, gameplay owner or rewind/drawing
predicate changes in this bounded Act1 controller investigation. The final exact-three selection after the Act1-only data update passes
Knuckles Act1 and reproduces these same two Act2 survival failures: **1 pass,
2 failures, 0 errors, 0 skips**,19.743 seconds in JUnit. These two failures
remain open; this is neither a fresh Act2 completion nor native parity.
The command, identities and delivery limits are recorded in the
[dated completion plan](../../plans/2026-10-13-s3k-playable-completion.md).

## Cold-route revalidation (2026-09-27)

At base `7a00b2915`, the original paired Act2 recording dies at input11512.
Fresh captures rendered every input and every fourth input agree on all11,513
rows of position, velocity, grounded/airborne state and rings. The new full-world
replay test reaches the same failure; rewind and capture cadence are not its cause.
The unchanged recording still completes on its original `de765d83d` base.

The first motion difference is input1230 at a push switch: current Y is three
pixels lower, with matching velocities. The later `2d9a6cfb5` correction models
`Obj_SOZPushSwitch`'s `$30` landing width and `loc_1E154`'s native landing path.
This source-backed behavior must not be reverted to fit an older recording.
The paths reconverge before later contacts accumulate enough drift to miss the
swing-to-rappel-wire transfer. Reauthored ordinary controller inputs now complete
the upper/lower rising-sand rooms, later wrap and pillar/vine traversal, upper
cork foreground mutation, recharged final doors, eight-hit boss, capsule, results
and playable LRZ. No runtime movement, collision, event or object logic changed.
The31417-input canonical BK2 was round-tripped by `InputLogAuthorTool`.

`TestSozColdRouteCapture` runs the frozen route from cold native320 Sonic + Tails,
donor off, with the intro enabled and no gameplay seeds. LRZ loads at input31236;
33 periodic/destination45-input whole-registry restore/replay windows pass.
Additional semantic checks cover20 named observations: all nine observed
background modes, boss entry, each of eight hits, capsule opening and results
start. Live history is enabled on capsule opening rather than at an old recorded
frame; nonempty outgoing history is observed before the actual LRZ load resets it.
Both destination control owners release, and the configured roster is retained.
This adds current cold reachability/replay evidence; native/emulator trajectory
and pixel parity, other widths/donors/characters and full per-placement breadth
remain open. Positioned mechanism, boss and lifecycle results retain their scope.

## Production display lifecycle refresh (2026-09-27)

The earlier five-width matrices used 320/400/512/640/800, including two custom
widths rather than the current menu's 352/528 presets. The checkpoint, repeated
team reload and connected-mechanism tests now enumerate `WidescreenAspect.values()`
and select `DISPLAY_ASPECT` through `resolveDisplayAspect()`, without overriding
the derived pixel width. They assert the selected preset, resolved width and live
camera width after boot and each tested reload. Historical 512/640 results below
retain their original scope; other unchanged suites' “five widths” still refer
to those historical rows, not newly executed 352/528 coverage.

At base `9c0360625`, worktree `feature/ai-soz-display-lifecycle`, the queued Java21
explicit-S3K/S1/S2-ROM command selecting `TestSozCheckpointReloadProduction`,
`TestSozTeamCheckpointResetProduction`, `TestSozConnectedMechanismsProduction`
and the four required S3K gates passes 509 tests, zero failures/errors/skips,
2m 04s. The eight completed XML classes include both level-loading classes.
Both acts together contribute 300 physical post contact/recreation/replay/death
cases (all ten posts × six supported character/donor combinations × five
presets), 90 one-/two-/six-follower cases with two consecutive real deaths each,
and 60 connected Act2 mechanism cases. That is 480 real death/reloads, with
ROM-backed roster/art checks; team reloads additionally check control release,
owner replacement and outgoing rewind-history isolation.

The optional connected-room capture companion also passes four scenes at each
of352/528, rendered every frame at60fps. Both upper-room vertical wraps and
lower-room exits are present; eight movies decode successfully under external
`soz-bring-up/campaign-20260927-production-preset-WIDTH/SCENE/capture.mp4`.
These positioned engine captures are not native pixel matching.

This is focused validation of test configuration and its direct production
consumers, not a full-suite pass or new cold-route/native-parity certification.
The change-based planner's 2,929-class fallback is caused by the SOZ test helper;
no runtime code, shared timing/physics, save contract or build policy changed.
Complete solo/Tails/Knuckles routes, broader incoming transitions and matched
native presentation remain open. The positioned controller starts and existing
ring setup are unchanged; they do not establish cold reachability.

## Supported donor roster (corrected 2026-09-16)

The production [launch policy](../../../../src/main/java/com/openggf/game/launch/LaunchProfile.java)
and [configuration contract](../../../../CONFIGURATION.md) allow Sonic/Tails/Knuckles
with donation off, Sonic only with S1, and Sonic/Tails with S2. This yields six
supported character/donor combinations, not nine. `TestLaunchProfile` checks that
S1 Tails/Knuckles and S2 Knuckles requests are clamped by the production policy.
These combinations are unsupported by an existing contract, not excluded because
a route failed.

Earlier dated counts below are historical and included raw debug overrides that
bypassed this gate. They do not certify unsupported participants. The current SOZ
checks derive eligibility from `LaunchProfile.sanitizedFor`, assert each live
participant's ROM-backed renderer, animation profile/scripts and decoded mappings,
and repeat those assertions after tested loads. Single/mixed/six-follower stress
rows retain participant counts using supported characters: S1 uses Sonic duplicates;
S2 replaces Knuckles with Sonic. The native/off rosters are unchanged.

## Route and configuration obligations

| Route/dimension | Obligation | Current evidence / gap |
| --- | --- | --- |
| Sonic solo / Sonic + Tails | Cold entry, ordinary traversal, checkpoint/death, boss and exit | Sonic solo and Sonic + Tails at native 320 complete cold entry through eight natural boss hits, capsule/results and playable Lava Reef using fixed controller input with whole-world replay; broader products remain open |
| Tails solo | Same, including native character branches and flight interactions | Native 320 solo cold completion reaches playable Lava Reef with eight hits and whole-world replay. Every authored post activates/reloads; positioned solo victory covers off/S2 donors at all five widths. Wider/donor cold routes remain open; S1-donor Tails is outside the production roster |
| Knuckles solo | Verify distinct start/capsule/boss/progression branches from ROM | Dated native-profile 320/800 fixed-input cold completions cover cork/rock and upper-switch puzzles, all eight boss hits, capsule/results and playable LRZ, each with 48 traversal/destination replay windows plus semantic events. The 2026-10-13 wide controller refresh passes its independent frozen-input check; fresh class validation is pending. Every authored post activates/reloads; positioned solo victory covers all five widths. The original 320 input fails at 800; the separately authored wide route closes that traversal gap below |
| Mixed / maximum / duplicate followers | Independent held state, authority, release, death and leader chain | Selected mechanisms and three-player terrain restore/replay covered; repeated checkpoint team reset evidence below. No finite follower maximum is declared by the production team contract; full multi-owner interaction breadth remains open |
| Production presets 320/352/400/528/800 | Actual selected preset and camera width; entry/reset × every supported donor; sensitive interactions and rewind | Checkpoint and team lifecycle matrices now select `WidescreenAspect.values()` through the production resolver, including previously omitted352/528. See current execution below; historical512/640 checks remain historical custom-width evidence, not menu coverage |
| Donors off/S1/S2 | Confirm production support, actual movement profile, mandatory mechanics and rewind | Every authored checkpoint covers the six supported character/donor combinations × five widths, asserting movement capability and reload state. Thirty positioned boss-to-LRZ cases cover all six supported character/donor combinations at each width; full traversal/interaction breadth remains open |

Decoded checkpoint placements: `$02` at `($0860,$05C8)`, `$03` at `($13F0,$0428)`, `$04` at `($1F00,$0108)`, `$05` at `($3280,$01A8)`, `$06` at `($4EC0,$04A8)`.
`TestSozCheckpointReloadProduction` now physically activates post2 at `($860,$5C8)`,
recreates/restores the activation state, then exercises production death/reload
for Sonic, Tails and Knuckles. All five posts have native-character activation/reload checks. Every post covers the complete five-width × six-supported-character/donor product, including restored activation and production death/reload.

## Behavioral obligations

| Boundary | Implementation / test binding | Reachability | Rewind | Native behavior | Pixels |
| --- | --- | --- | --- | --- | --- |
| PARALLAX / BACKGROUND MODES | `SwScrlSoz` normal half-scroll, rising rooms, boss wall and saved background modes | `TestSozScreenEvents` exercises room/boss modes and native position gates; connected route open | Sand collision offset, ROM layout mutation and boss-wall solid recreation tested; positioned upper wrap and lower-room exit replay cover five widths × three donors; cold/native sequence comparison open | `sub_566D2`, `sub_566E8`, `sub_56706`, `SOZ2_BGDrawArray` source checks | Standard/wide matched native sequence comparison open |
| ANIMATED TORCH TILES / PALETTE | Custom torch DMA and captured master/fade/sand clocks implemented, including boss hold/release | `TestSozLightGhostCompatibility` covers actual light hold/release and ghost/fade behavior | Palette/torch clocks and art state covered by focused lighting/animation and production replay; full cadence movie open | `AnimateTiles_SOZ2`: old-byte frame sequence 0/1/2, eight-pass period, six-tile DMA; pinned intensity branch | Torch pixels must agree with palette at adjacent steps; GPU visibility open |
| ENTRY / LOAD / RESET | ROM loading and event/scroll owners implemented; cold sand intro in Act1 and title-owned ghosts in Act2 | Fresh/seamless entry and title-owned ghosts tested; cold Act 1 Sonic + Tails route reaches playable Act 2; broader incoming routes open | Act1→Act2 destination replay, all checkpoints and selected repeated team reloads covered; repeated seamless-transition cycles open | Unmatched | Unmatched |
| Quicksand entry/held/release | `TestSozQuicksand`: four variant branches, unsigned bounds, input and clock tests | Act 1 short cold route: `TestSozAct1QuicksandRoute`; Act 2 binding/traversal open | Local slide cooldown reconstruction; full registered-state before/contact/release spots open | Native Act 1 acquisition/held force observations corroborate source; no full engine sequence match | Invisible owner; terrain/palette presentation unverified |
| Sand-rock rolling landing / breakup / removal | `SozBreakableSandRockObjectInstance`; saved animation and owner standing latch | `TestSozSandRockProduction`: positioned first-rock spot; cold reachability open | All registered state restored and replayed twice at break, phase 6 and phase 24 removal | Source-derived; mixed-rider and offscreen retained-latch unit checks; native trajectory unmatched | ROM mapping/art checks pass; Act 1 shares the inspected mapping; Act 2 visual comparison open |
| Pushable rock / edge fall / track ride / stop | `SozPushableRockObjectInstance`; ROM track and native push priority | `TestSozPushableRockProduction`: first-rock positioned push, board/brake and complete ride at 320; cold reachability open | All registered state restored/replayed twice at push, initial fall, horizontal start and terminal; boarding also covered | Source-reviewed and real rider carry tested; native trajectory open; subtype `$87` connected cork/rock/switch/door passage now passes a2512-input positioned ordinary Sonic route with15 full-world replay spots; other route products remain open | ROM mapping/art checks pass; shared Act 1 display inspected; Act 2 pixel comparison open |
| Other traversal objects / badniks | All 599 Act1/490 Act2 placed records bind to concrete factories; family production tests listed below | Positioned family reachability plus the recorded cold Sonic + Tails route; per-family cold milestone coverage and other routes remain open | Short graph/contact/creation/deletion restore/replay, including forced recreation; complete per-placement/participant product open | Source-backed branches; matched native sequences remain open | Local ROM-art captures; full pixel comparison open |
| CHECKPOINT / DEATH | `TestSozCheckpointReloadProduction`: all five authored posts × six supported character/donor combinations × five widths | Physical activation from positioned approaches; cold route between posts open | Activation recreated/replayed, production death/reload; selected repeated mixed/duplicate-team reset checks below | Source checkpoint placement/respawn assertions; matched native death movie open | Native pixel comparison open |
| WORLD / CAMERA / EVENTS | Captured `SozEventState`/lighting/wall owners and mutation pipeline | Positioned cork/room/wall and boss stimuli exercised | `TestSozScreenEvents` covers cork layout, fractional sand collision and eight-solid wall graph; connected full-route sequence open | ROM tables and native event thresholds checked; matched sequence open | Local captures; whole-route comparison open |
| BOSS / EXIT | Endboss eight-hit combat, wall reconstruction, capsule/results and LRZ load implemented | `TestSozColdAct2Capture`: cold Sonic + Tails route through natural combat, capsule, results and LRZ load; positioned `TestSozEndBossProduction` supplies short independent boundary checks | Graph/charge and killing-hit/results/post-results replay; outgoing timeline reset and LRZ title/control readiness verified. Thirty solo combat/exit cases cover all six supported character/donor combinations × five widths; repeated exits remain open | Native source graph/combat/escape; matched native trajectory open | Seven actual widths exercised; sparse boss stills, not matched continuous native combat film |
| Darkness / switch / ghosts / torches | Native pilot plus engine switch/capsule/ghost and coupled palette/torch owners implemented | Native ordinary-input Tails pull plus positioned engine switch/capsule/ghost behavior in 19 configurations; cold Sonic + Tails traversal recorded, full lighting/participant sequence comparison open | Hold/release, capsule opening and actual multi-player ghost contacts recreated/replayed; complete lighting journey open | 900-frame darkness and four-frame palette cadence observed; independent P2 switch ownership proven | Native PNGs inspected; engine comparison open |
| Vertical wrap / rising sand | Runtime extended wrap and fractional rising-sand collision implemented | Connected upper cork→carry→wrap and lower cork→switches→swing→room-exit routes cover five widths × three donors; cold reachability remains separate | Fractional collision offset, terrain mutation and connected cross-wrap/room-exit movement recreated/replayed; full per-placement/participant product remains open | Source-derived arithmetic; native sequence match open | Matched sequence open |

## Spring-vine continuation

All five placed `$3F` vines now bind to the shared SOZ spring-vine implementation
and ROM-backed art. The Act 1 first-vine route supplies representative local
mechanic/rewind evidence; it does not establish ordinary reachability, respawn,
phase coverage or rendered parity for these Act 2 placements. Those remain open.

## Execution evidence

See the execution plan for exact command, commit, configurations, results/skips
and external native capture directory. Pending tests are not passing evidence.
The unit and short-route checks do not satisfy the remaining full act matrix.

## Loop-exit and solid-sprite continuation

`TestSozRouteControllersProduction` exercises positioned landings on both `$49`
shapes in both acts, with whole-registry restoration and forward replay twice at
landing. Representative width 640, S1 donor and mixed followers supplement native
320 checks. Static dimensions are viewport-independent; no donor movement branch
exists in either new owner. Full width/donor/team and cold-route coverage remain open.

Act 2's first `$3B` loop exit has independent positioned capture, held movement and
release checks for Sonic, Tails and Knuckles, plus Sonic at width 640. The captured
player bypasses ordinary movement using the existing native full-control contract.
Local tests cover speed/bounds/routine gates, literal radii, fixed-point fractions,
release equality, subtype bit 7 masking and independent participant restoration.
No full route or matched native trajectory/pixel certification is implied.

## Connected mechanism continuation

All 41 placed `$42` pillars, 19 `$45` push switches and 20 `$46` doors have
concrete ROM-backed owners. `TestSozMechanismsProduction` starts before the switch
at `($2630,$1B0)`, charges shared channel 8, jumps across the switch and downstream
door at `($268C,$1C0)`, then continues until the switch becomes an invisible decay
owner. Whole-registry restore/replay spots cover charge, opening, traversal and
retention. Cases cover Sonic/Tails at 320/640, solo Tails, solo Knuckles, mixed
followers and an S1-donor Sonic/Tails route; each verifies the configured roster,
width and donor movement capability. This is representative breadth, not the full
viewport × donor × character product.

A separate placed horizontal pillar at `($303F,$2C0)` covers landing and carried
movement with whole-registry rewind. Local mechanism checks cover both door
orientations/signs, shared trigger interoperability, exact decay boundaries,
retained replacement, native slot invalidation and upper/lower spiked faces.
The special rock at `($4770,$5B5)` publishes `_unkF7C4` for the switch at
`($4830,$5B0)`; the consumer is `SOZPushSwitch.sub_41AA8`, correcting the earlier
attribution to the door. Its positioned production spot covers link publication and invalidation on
fall, independently of the ordinary channel-8 puzzle. Positive contact is covered
locally; full positive placed-puzzle reachability remains open. Exact outcomes
belong to the execution plan.

Native channel-8 observations corroborate charging, door displacement and passage.
They are not matched engine trajectories or pixel certification. Cold reachability,
all puzzle placements, full load/death/checkpoint breadth, lighting/ghost events
and boss/exit obligations remain open.

Push-switch visual follow-up: the fixed frame-0 track is painted before the
frame-1 moving body, matching native main-before-child SAT precedence. The
connected-mechanism capture is repeated at the same entry/input for overlap QA;
this local correction does not close the inherited whole-act visual gaps.


Animation ownership follow-up: both SOZ custom routines return without executing
`AniPLC_LRZ1`, despite its table pointer. `TestS3kSozPatternAnimation` now checks
that Act2's static `$350..$357` tiles survive48 update/VBlank passes. The unused
list is excluded; the completion batch now implements the separate custom torch animation.

## Completion campaign integration

The integrated first object batches (`2cd537cf4`, `9b9738d9c`, `6728de471`)
cover swinging platforms/wires, sand blocks/path swaps/rising walls/corks, and
Skorp/Sandworm/Rockn. Their short production checks include whole-registry
recreation and forward replay; reached subtypes are exercised by focused tests.
These replace the earlier placeholder classification, not the open cold-route
or native-matched trajectory obligations.

`47fc96483` preserves lower object-state bits across kept bonus/special-stage
returns, including layout entries above255. Tests distinguish a kept return
from a normal reset and preserve ring state alongside mechanism state.

`6f10f848e` adds light-switch hold/release, Hyudoro controller/body, both art
triggers, the capsule/button/escape graph and boss-area mask. Eleven focused
unit cases and five production cases passed across targeted invocations, with
no skips; mapping sanity also passed. Switch and capsule films are local
scenarios. The attempted ordinary capsule approach stalled near `($B1C,$234)`;
the positioned opening capture therefore does not certify that approach.

`9a26b6f9e` adds the boss wall's coupled thirteen deformation rows/eight solids,
queued terrain/art and background restoration. Five screen-event checks plus
wall-state and comparator checks pass with no skips (12 total). Integrated
combat and results-to-LRZ-request are covered by `TestSozEndBossProduction`;
complete-route traversal and remaining matrix breadth are pending.

## Integrated completion evidence

`a203872dc` makes graph-reference ownership explicit and forces actual recreation
in badnik, swing/wire and ghost production replay helpers.58guard/production
checks and24strengthened recreation checks passed without skips. Local passing
checks do not establish a connected cold route.

`37260aa17` adds physical checkpoint activation, out-of-place full-state replay
and production death/reload for all three native leaders at one post per act
(six cases, zero skips). The final boss GameLoop test consumes the native exit,
loads LRZ1, finishes the destination title/fade, releases controls and verifies
that the outgoing rewind timeline was reset (one case, zero skips).

Ghost/light compatibility checks cover19 actual configurations across native
characters, widths320/400/512/640/800, Sonic+Tails, S1/S2 donors and extra
followers, with real switch holds, ghost behavior and capsule opening.57cases
passed across corrected invocations; this is selected breadth, not a complete
Cartesian product. Final boss breadth asserts seven actual viewport widths and
follower counts;68latest boss tests passed with no skips.

Checkpoint breadth now covers both acts × three native leaders × five widths
(320/400/512/640/800) × donors off/S1/S2:90physical activation, full-state
recreation/replay and death/reload cases passed, no skips (21.253s). Actual
width and donor activation are asserted before interaction and after reload;
donor identity and movement capability are asserted before interaction. All remaining checkpoint placements have24additional native-character cases
(19.432s,0skips). Repeated mixed/duplicate-team checks are recorded below; a finite maximum roster is not specified by production.

`1bd8dfcb5` implements the separate layout-driven `sub_730C` sand slide,
including speed, facing, radii, animation, exit lock and per-act row mask.
Twenty-seven focused ROM/shared-provider/production checks pass with zero skips,
including both acts, wrapped coordinates, three actual players and recreation.
`36af09e67` moves the handler after camera scrolling and screen events; both-act production frame-order and full-state replay checks pass. Ordinary route replay is still being re-evaluated.

## Repeated team checkpoint resets and remaining limits

`TestSozTeamCheckpointResetProduction` physically activates the representative
post with Sonic plus `tails,knuckles`, and with Sonic plus
`tails,tails,knuckles,sonic,knuckles,sonic`. Both acts run two consecutive
GameLoop death/reloads in the same session (four cases, eight reloads). The
checks assert independent duplicate sprites, the exact live CPU leader chain,
new object/runtime owners, retirement of a deliberately stale rock-slot pointer,
outgoing live-rewind timeline reset, and native title/fade control release.
These are native-donor, 320-pixel cases with Sonic leading; they do not close
all-character/donor/viewport team reset coverage.

There is no finite maximum follower count in `ActiveGameplayTeamResolver`,
`GameplayTeamBootstrap` or `SelectedTeam`; the seven-player case is a bounded
stress roster, not proof of a maximum-supported boundary.

This check exposed an audio-clock lifecycle bug with live rewind enabled:
external recording moved the host command clock back to the smaller rewind
frame number, so death-fade completion could append load audio out of order.
The correction retains logical-to-audio frame coordinates for seek/truncation,
including pruning and reroots, without suppressing the timeline invariant.
The shared controller/audio regression selection passed 75 tests with zero skips
(including these four production cases); this is focused validation, not a full suite.

Remaining obligations include cold victory routes beyond width-320 Sonic + Tails, matched native
trajectories/pixels, repeated seamless/next-zone transitions, every checkpoint's
full width/donor/team product, and coupled mechanism ownership across those
routes. Selected configuration and local graph tests are not full-act certification.

## Connected incoming Act1 victory

`TestSozAct1VictoryProduction` now drives the positioned Sonic/Tails Act1 arena
through pursuit, native positional sink, results, alignment and door fade into
this act, without seeded boss/defeat/transition state. It restores/replays eight
outgoing graph edges and the incoming Act2 graph, and verifies restored palette
lines after control release. This is a native-donor 320-pixel incoming route;
the later cold Act 1 route also reaches this destination. Broader cold routes
and repeated seamless transition products remain open.

## Connected lower rising-sand escape

`aa90938e9` extends the positioned lower-room route through cork activation,
trigger8 and its door, the placed swinging platform at`($2800,$130)`, trigger9
and door`($29C0,$D2)`, then the native exit gate and completed background redraw.
The same ordinary controller sequence drives production checks and the capture;
both consume the pending initial Process_Sprites pass before input. The setup
wait supplies neutral input while the native background initializer is at0.
No trigger, sand height, collision plane or exit state is written by the route.

Whole-graph forced recreation and replay cover activation, both switches,
platform boarding, collision release and redraw20. The final combined selection
`TestSozConnectedMechanismsProduction,TestSozConnectedMechanismCapture` passes
8tests,0failures/errors/skips. The initial lower-room run is Sonic plus fallback Sonic,width400,donoroff:
its attempted `none` follower identifier resolved to Sonic. `496f44d99` corrects
the solo setting to blank and asserts the actual live roster in production and
capture; the same8checks pass with zero skips. The three other scenarios assert
Sonic+Tails. Definitive movies are under `verified-rosters`; the initial
`aligned-complete-route` lower capture remains a labelled fallback-team attempt. Other characters/configurations and
cold reachability remain open. Root inspected external
`completion-connected-mechanisms/verified-rosters/lower/frames/03060.png`:
Sonic is alive beyond the exit, with the temple floor correctly drawn. All four
scenario movies and their input/state records remain beside the originals.

Five additional ordinary-input trials of the late switchB passage did not prove
crossing: the subtype9B charge decays before the attempted door crossing, while
low ceilings constrain acceleration and the final jump. Source-owned collision
or track defects were not established, so no geometry or timing was altered.
`switch-passage-probe1` through`5` preserve the attempted input/state records.
Positive rock/switch coupling is implemented but its connected puzzle route
remains unverified; direct player charging alone does not prove it optional.

## Controller-driven final boss and outgoing transition

`9fc8974f8` adds `TestSozEndBossInputRoute` and the matching
`TestSozEndBossVictoryCapture`, sharing `SozEndBossVictoryRoute`. From the
positioned `$51C0/$620` approach with99rings, ordinary controller input reaches
the placed boss, delivers eight hits and proceeds through capsule, results,
forced walk and Lava Reef. No position, velocity, boss HP or phase writes occur
after setup. This is actual Sonic solo, native320, donor off; both harnesses
assert the live roster. It does not establish cold-route reachability.

Forced object recreation and forward replay cover the shell, every hit, capsule,
results and exit walk. Continuous capture snapshots additionally caught the
independent exit helper retaining the retired boss. The helper now follows the
captured native global fall signal. The worker's final63-test route/boss/capture
selection and required58-test S3K quartet passed without skips. In the3050-frame
capture, hits occur at257/318/586/634/883/925/1144/1270 and Lava Reef loads at2869.
Root inspected frame03048: Sonic and the destination cavern are visible.
The complete movie and input/state records are in
`completion-endboss-victory/native-320` in the unified external capture folder.

## Post-boss presentation during art admission

`60526be71` retains the native BG2C descriptor plane through resource admission
and its two-row redraws. This removes the first-entry art flash at native width
and reproduces the visible partial redraw beside the arena at widths 528/800.
`TestSozPostBossPlaneState` covers row cadence, moving-camera maintenance and
wrap/clipping. `TestSozEndBossInputRoute` recreates/replays all eight redraw
boundaries. `TestSozPostBossRedrawCapture` verifies identical full-registry
restoration at the same revision and checks every descriptor after returning to
normal caching. The final three source and three graphics cases pass without
skips; required bootstrap/cache checks also pass. Slow-motion clips remain in
the unified capture folder. Matched native framebuffer certification remains open.

## Cold controller completion

`de765d83d` adds `TestSozColdAct2Capture` and
`src/test/resources/routes/s3k/soz2-cold-sonic-tails.bk2`: 32,432 fixed input
frames from cold native Sonic + Tails at width320, with intros enabled. The
route crosses three corks, the lower sand-room escape, late wires and timed
doors, then uses the upper late switch/swing route. It does not certify the
unverified lower subtype-$87 rock passage.

The real boss takes eight controller-generated hits at frames30,265 / 30,469 /
30,517 / 30,562 / 30,836 / 30,868 / 31,092 / 31,141. Results begin at31,420,
the capsule opens at31,465, results finish at32,007 and LRZ loads at32,252.
The remaining180 frames settle the destination. Assertions cover no death,
actual Sonic+Tails, boss damage, capsule/results, visible target palette/world,
and cleared control lock/object control at the final frame. There are no
post-boot state writes or trace timing inputs.

The dense explicit capture passed one test without skips (137.1s test, 2:35
Maven); the added control-release assertions passed a sparse repeat without
skips (4.747s test, 23.416s Maven). Root inspected the visible LRZ destination
with both characters. Full native parity and other character/donor/viewport
products remain open; short graph tests provide rewind coverage separately.

## Non-trace acceptance follow-up (2026-09-16)

Strict trace replay is deferred at the user's request. With the corrected support
contract, `TestSozCheckpointReloadProduction` covers 300 cases across both acts:
every authored post × widths 320/400/512/640/800 × six supported character/donor
combinations. Each case
physically activates the post, restores/replays activation and uses the production
death/reload loop. Reload assertions check position, actual width, leader identity,
donor identity and movement capability. These are positioned lifecycle checks,
not full routes or rendered-width certification.

`TestSozTeamCheckpointResetProduction` passes 90 cases without failures/errors/skips:
each act × five widths × three donors × one-, two- and six-follower rosters
adapted to the supported donor characters described above. Each performs two consecutive
real checkpoint death/reloads, asserting live CPU chains and identities, donor
capabilities, usable participant art/animations, control release, timeline reset and stale rock-owner cleanup.
The stress roster is not a declared maximum; the engine has no finite maximum.

`TestSozConnectedMechanismsProduction` passes 60 cases without failures/errors/skips:
four positioned Act 2 scenarios × five widths × three donors. It covers upper
cork/carry/wrap, the connected lower sand-room escape, rock fall/link invalidation,
and direct switch charging with forced graph recreation and forward replay.
The S1-donor pair is Sonic + Sonic; off/S2 use Sonic + Tails.
The lower sand-room escape is distinct from the late subtype-$87 puzzle.

The modified capture tests assert requested width and actual follower identities.
Matched sparse-capture controls still complete both acts at native width 320.
Reusing those fixed inputs at 400/800 does not establish wider completion: Act 1
dies at frames 10,536/1,804 respectively, and Act 2 does not reach the boss at
either width. This is failed input-route portability, not an attributed engine
regression. Further authored routes and native/pixel comparison remain open.


`TestSozEndBossInputRoute` covers 30 positioned, controller-only victories:
Sonic with off/S1/S2 donors, Tails with off/S2, and Knuckles with donation off, each
at widths 320/400/512/640/800. Each case asserts the actual solo character, width
and donor movement capability, delivers eight natural hits, opens the capsule,
finishes results and reaches playable LRZ through the real GameLoop-owned load
and title/fade release. Destination character, width and movement capability are
asserted again. Full registry restoration/replay covers shell
opening, hits, capsule/results and background redraw milestones. No damage,
boss-phase or post-setup player-position writes are used. The authoring setup
starts at the arena approach with 99 rings; this is not a cold whole-act route.
S1-donor Tails is not a supported launch combination. A paired probe found its
raw debug fixture lacked an animation profile: at the first pilot contact, the
S2 control attacked while the S1 fixture took damage. The failed route search
therefore did not establish a supported gameplay defect. Mixed-team combat,
repeated exits and native trajectory/pixel comparison remain open.

## Sprite composition follow-up (2026-09-16)

The [priority audit](../../plans/2026-09-15-soz-methodology-v2.md#2026-09-16-sprite-priority-and-masking-pass)
corrects shared slot/piece ordering and activates SOZ's native sprite masks.
Positioned upper/lower/rock/switch moving captures complete with the corrected
shared renderer. Door, generic-spike and floating/spiked-pillar bucket/terrain
metadata match their disassembly owners. This does not certify every placement,
laser-mask phase or native pixel parity; those presentation obligations remain.

A native held-scene probe independently corroborates pillar/spike occlusion by
rising sand. `TestSozFloatingPillarArtWord` checks both spike directions' full-word
carry and ROM pattern identity; `TestSozSandPriorityPixels` compares submerged
spike pixels against terrain-only rendering and requires exposed body pixels.
This fixes both raw mapping priority and the missing BG-high mask contribution.
The probe is declared positioned/held presentation, not a completed native route.

The boss-entry lighting regression starts with live ghosts, rejects camera
Y `$4FF`, admits `$500`, and verifies brightening, eight wall solids, ghost
fade-out and restored forward replay. The cold320px Sonic+Tails route also
reaches the boss-background mode with darkness/fade zero and continues to LRZ
with live rewind enabled. The reported missing outer shell and persistent ghosts
were traced to the coordinate-only last-checkpoint debug shortcut, which retained
early-room event state. The shortcut now uses the production checkpoint reload.
`TestSozLastCheckpointShortcutProduction` covers native Sonic+Tails at 320/400/800px,
unchanged lives, isolated rewind history, destination events, wall solids and art
submission. Broader donor/leader products for the shortcut remain untested.


## Lower rock puzzle prerequisite reproduced (2026-09-25)

On campaign commit `f631b1832`, the old fresh rock-side reproduction still takes
the falling-track path. The missing prerequisite is now identified in production:
breaking the subtype `$9C` cork at `($4940,$450)` publishes `Events_fg_4` and
`openAct2ForegroundPassage` copies layout columns `$AB..$B3`, rows10..13, into
`$8C..$94`. This changes the floor throughout the lower rock/switch corridor,
including the spot where the fresh rock previously fell. The same event also
copies four chunks on row7. It is a terrain transition, not a different track
pointer or a switch eligibility exception.

A positioned Knuckles run at320, no donor/follower, starts at `$4940/$430` with
37 declared rings. `100 -;30 A;70 -` falls to the ledge and jumps into the actual
cork in rolling animation. By input120 the cork is broken and its real falling
columns exist; by240 the lower column has reached `$580`. Subsequent ordinary
movement reaches the lower corridor at player Y=`$5AC`, whereas the reproduction
without breaking the cork falls to `$66C/$6AC`. No gameplay state was hydrated
from the native trace, no terrain was injected, and no engine behavior changed.
Native comparison-only observations remain the earlier Knuckles segment:
rows29870 onward show the same falling-column routine `loc_41E6A`, and the later
rock remains in `loc_405D6` while it crosses this corridor.

External attempts live under `$VIDEO_ROOT/soz-bring-up/`:
`campaign-20260925-cork-jump-return-320/` contains the1400-plus-frame positioned
presentation attempt and state CSV; `cork-rock-door-v2.bk2` through
`cork-rock-door-v6.bk2` preserve the subsequent input variations. They are
exploration, not completed puzzle evidence. The latest route breaks the cork,
returns over the switch, and reaches the rock's right side. The scorpion beside
the rock hits the return jump (inspected inputs930/945); knockback prevents landing
on its left. Pushing the switch alone reaches full charge, but it decays before
Knuckles reaches the door. That negative control is expected and does not prove
rock coupling. Full connected rock-held switch/door passage and its replay checks
remain open. Next author the safe return to the rock's left, then hold the switch
with the rock and cross the raised door; do not retune the ROM track to compensate
for the missing cork event.


## Connected lower rock puzzle passage (2026-09-25)

On `fc68cbcb7`, an ordinary Sonic-solo positioned route completes the previously
unverified lower puzzle. It starts at `$4940/$430`, native320, donation off,
37 declared rings, no shield or emeralds. The preserved2512 controller inputs
are `src/test/resources/routes/s3k/soz2-lower-rock-sonic-320.script` and `.bk2`.
After breaking the real cork and returning west, Sonic uses a spindash to kill
the scorpion rather than trying to push the rock while being shot from behind.
He pushes the rock to `$4834/$5B4`, which holds the switch at `$4850/$5B0`, then
jumps over and crosses the door at `$4A0D`. At input2400 the player is more than
80px beyond the switch, the charge remains `$80` and the door is at Y=`$500`.
The route uses ordinary inputs throughout and includes damage/ring recovery;
it is not a no-hurt or cold-full-act claim.

The committed native Knuckles segment corroborates the mechanism independently:
auxiliary object rows31240/31300 show `loc_405D6` rock at `$4834/$5B4` and
`loc_418E4` switch at `$4850/$5B0`; row31420 shows `loc_41BE0` door at `$4A0D/$514`
as it starts closing after the rock leaves the camera's lifetime window. These
are comparison-only observations. The native run is Hyper Knuckles (its trail
owner is `Obj_HyperSonicKnux_Trail_Main`), whereas this engine route is ordinary
Sonic, so this proves the shared puzzle mechanism and passage, not synchronized
character movement, slot timing or pixel parity. Ordinary Knuckles and broader
route products remain open.

`TestSozLowerRockPuzzleCapture` checks the actual floor replacement, terminal
rock/switch coordinates, held charge with the player away, raised door, no death
and passage. Fifteen45-input full-registry replay windows surround the cork
break/falling columns, return, scorpion encounter, first pushes, switch coupling,
charge saturation, jump-off, held door and passage. Queued focused command
`-Dmse=off -Dtest=TestSozLowerRockPuzzleCapture -Ds3k.rom.path=$REPO_ROOT/s3k.gen test`
passes1 test, zero failures/errors/skips, on `fc68cbcb7` plus the new fixture.
All15 replay windows pass. No production engine behavior was modified.

The full2512-frame capture has zero death rows, ends at `$4A75/$5AC` with one
ring and control, and fully decodes with ffmpeg. Inputs2400 (rock-held switch
behind Sonic) and2490 (past the raised door) were inspected:
`$VIDEO_ROOT/soz-bring-up/campaign-20260925-lower-puzzle-complete-320/capture.mp4`.
This continuous native320 video is positioned-route evidence, not full-act or
native framebuffer acceptance.

The change-based plan selects all2914 ordinary classes plus guards because the
new route/test resources fall under broad fallback rules. Focused validation is
proportionate for this addition: no production, build, shared algorithm or test
selection policy changes; the new test directly runs every input and all15
registry replay windows. The combined campaign's required broad verification
remains separate and pending.


## Ordinary Knuckles lower puzzle and current viewport breadth (2026-09-27)

The positioned native Knuckles route starts at`($4940,$430)`, no follower/donor,
37 declared rings and no emeralds. Its2839 ordinary inputs are committed as
`soz2-lower-rock-knuckles-320.script`/`.bk2`. It breaks the real cork, returns west
rolling, jumps over the rock/scorpion, gets behind the rock, pushes it onto the
switch and crosses the raised door. The fresh320/800 movies retain37 rings and
finish at`($4A75,$5AC)`. This is ordinary Knuckles, unlike the comparison-only
Hyper Knuckles native segment discussed above; it remains a positioned route,
not a cold full-act completion or synchronized native parity claim.

The existing Sonic inputs reach the corridor with Knuckles but leave him on the
rock's right; pressing the switch with the player alone does not hold the door.
The accepted route replaces that approach with a roll and a later left jump from
the rock's right edge. A longer delay also passes but loses rings; a spindash
before that jump dies to the scorpion. No puzzle, collision or character physics
were changed to make a controller sequence succeed.

`TestSozLowerRockPuzzleCapture` now covers Sonic and Knuckles at all five current
`WidescreenAspect` presets (320/352/400/528/800), with actual character identity,
solo roster, viewport and ROM-backed player renderer assertions. Both routes
assert the real floor replacement; terminal rock`($4834,$5B4)`; switch`($4850,$5B0)`
at full`$80`charge while the player is away; doorY`$500`; and live passage beyond
`$4A40`. The320/352/400 Sonic rows retain15 whole-registry45-input replay spots; the two
wider Sonic variants and every Knuckles row have16, totaling157 windows. These
surround cork, westward return/scorpion, first push, coupling/charge, jump-off and
door passage.528px uses independently authored variants for each character, and
800px Sonic has its own route. All other widths reuse the corresponding320 input.

The width variants address observable controller outcomes rather than changing
engine rules: at528 the scorpion phase changes the jump approach; at800 Sonic
avoids an earlier hit, so the old spindash sequence instead jumps over the rock
while still moving. Walking into it from the left works without damage. The528
Knuckles route takes damage and recovers three rings; the320/800 movies remain
unharmed with37. These distinctions are asserted/recorded rather than hidden by
seeded collision, invulnerability or a retuned rock track.

Execution and delivery evidence is in the campaign audit. Donor, team, Tails and
cold-route breadth remain separate obligations; this does not certify all SOZ.


## Solo Sonic cold route (2026-09-27)

`src/test/resources/routes/s3k/soz2-cold-sonic.bk2` contains31,797 ordinary
controller inputs from a native320 solo Sonic cold start, donor off and intro
enabled. No position, rings, collision, boss or event state is seeded. The route
charges the actual switches, breaks the rising-sand cork, uses the moving
carriers/swing and lights, then lands eight natural boss hits and opens the
capsule itself. Solo-specific controller timing replaces paired inputs that
depend on different contact/ghost phases or Tails opening the capsule. No
runtime behavior was retuned to preserve a recording.

A fresh `TestSozColdAct2Capture` replay records hits at28653/28845/29325/29773/
30064/30108/30286/30331, capsule30743, results finished31331 and LRZ load31576.
All31,797 inputs complete without death;221 destination inputs are retained.
The capture and authored branch match all31,577 shared state rows through load
on position, velocity, inertia, air/roll/hurt/death/rings, mapping, camera and mode.
The3797-frame60fps movie covers input28000 onward; final-hit, capsule and
destination stills were inspected and full video decode passed.

`TestSozColdRouteCapture` now includes both solo acts, with the existing periodic
45-input whole-registry restore/replay checks and Act2 semantic boss/background/
capsule/results windows plus real outgoing-history isolation at LRZ. Execution
and integration results are recorded in the campaign audit. This native320 solo
route does not close Tails/Knuckles, other widths/donors, or matched native
presentation obligations. Video: `$VIDEO_ROOT/soz-bring-up/`
`campaign-20260927-solo-cold-act2-clear-320/capture.mp4`.


## Solo Tails cold route (2026-09-27)

`src/test/resources/routes/s3k/soz2-cold-tails.bk2` contains28,782 ordinary
controller inputs from native320 solo Tails, donor off and intro enabled.
No position, rings, boss, collision or event state is seeded. Authored jumps,
flight, light-switch pauses, side pushes and carrier/rope transfers replace
Sonic timings that did not suit Tails. The fight reaches eight natural hits
at26025/26212/26251/26401/26458/27030/27457/27519, followed by capsule/results
and playable LRZ at28601 in the authoring run. The existing positioned99-ring
boss controller alone did not survive this route's21-ring arrival; the frozen
inputs combine immediate ground jumps, a flight interval and ground jumps
for the final two hits. No runtime behavior was retuned.

The permanent cold test covers30 periodic/destination45-input full-registry
restore/replay windows, semantic background/boss-hit/capsule/results windows,
and actual outgoing-history isolation on LRZ load. Fresh frozen-input replay,
media verification and integration outcomes are recorded in the campaign
audit; test definitions alone are not proof of execution. Knuckles, additional
width/donor products and matched native presentation remain separate gaps.
Video destination: `$VIDEO_ROOT/soz-bring-up/`
`campaign-20260927-tails-cold-act2-clear-320/capture.mp4`.

Fresh capture confirms the same28,782-frame route without death, capsule27750,
results27781..28350 and LRZ28601. All19 selected state fields match the authored
run. Candidate execution passes68 focused checks (including all six cold
products), zero failures/errors/skips;30 periodic/destination and20 semantic
observations run for this route. The53.033333-second60fps video covers input
25600 onward; final-hit/capsule/destination stills and full decode are checked.
This is focused validation, not a full ordinary-suite or guard pass.


## Knuckles cold-route investigation and grab-state repair (2026-09-27)

At base58001b58e in feature/ai-soz-knuckles-act2, controller-only cold traversal
reaches the upper light-switch/door passage with2 rings. Native
`Knuckles_Control/loc_165AE` clears `double_jump_flag` when object-control bit0
suppresses movement. The engine previously skipped that write, retaining the
glide pose while hanging and replacing `sub_40F52`'s release speed on the next
player pass. The candidate shared movement-gate correction restores the hanging
mapping145 and normal release acceleration/gravity; the live cold probe now
passes the doorway. The preceding13173 input rows remain identical.

The focused regression covers all five glide/climb states, preserved native
property/radii semantics, hanging animation and release velocity. The shared
raw-frame flag also needed an ownership split: an ability relinquishes its
mapping when object-control cancels glide, while a capturing object's bit1 gate
continues to suppress scripted animation. `TestKnucklesObjectControlAnimation`
covers the placed SOZ wire and FBZ pole with real Knuckles at320/800, including
whole-world restore and forward replay. The first queued owner-focused run
passes34 checks with0skips; its two SSZ-route failures are tracked separately
in the campaign audit. Broader checks and integration remain pending.

The cold authoring prefix now passes switches7/8/9/12, the subsequent vertical
wrap/spike corridor and checkpoint ledge, then reaches the eastern pyramid.
After actually grabbing the light at(17904,1232), the selected input reaches
(18293,1140),36rings,no deaths: prefix25752 of
`target/knuckles2-lit-pyramid-entry/variant-0.bk2`. The later pillar room still
blocks continuation; attempts that drop to its lower floor are rejected after
crushing deaths. This supersedes earlier authoring frontiers, not the act's
acceptance rows. This was the authoring frontier before the cold completion recorded below;
retain it as investigation history. Other viewport/donor and native-presentation
breadth remain open.

## Knuckles cold Act 2 completion (2026-09-27)

This supersedes the preceding pyramid authoring frontier. The fixed ordinary
Knuckles solo route now completes cold SOZ Act 2 at native 320px, with donation
off, no position/ring/emerald seed, intro enabled and the initial production
Process_Sprites pass consumed. Its 35,315 inputs release the cork, pull the
lights, hold the lower door with the rock, cross the upper switch/spike passage,
open the last door, defeat the boss, open the capsule, finish results and load
LRZ1. Lava Reef becomes playable at input 35,392 under neutral continuation.

The failed lower-rock attempts had skipped the cork's floor replacement; its
fall was correct. The later spike passage requires moving the upper push switch
before jumping from its edge. Native powered Knuckles footage helped navigate,
but was not an ordinary-character movement oracle. Neither puzzle geometry nor
boss/player physics was changed to make these inputs succeed. The shared grab
state correction described above remains the runtime repair.

`TestSozColdRouteCapture` now includes this character/act row. Its 48 selected
45-input whole-world restore/forward-replay windows include eleven explicit
points around the cork, light pull, rock/door, upper switch, spike/wall crossing,
last switch and arena drop. Separate semantic checks cover boss entry, all eight
hits, capsule/results and seven background modes. The actual LRZ load resets
outgoing rewind history; destination control and rendered continuation are
verified. Short object/puzzle tests remain independent of this long route.

The fresh fixed-input capture had no deaths in 35,494 observed frames. Hits were
at 31,955 / 32,307 / 32,659 / 33,011 / 33,363 / 33,683 / 34,035 / 34,086;
capsule at 34,603; results finished at 35,179; LRZ loaded at 35,314. Its final
state is playable LRZ1 at (331,1969), with three naturally collected rings.
The 60fps video is the final 9,394 frames, starting at input 26,100, not a
video of the entire cold prefix. All prefix inputs were nevertheless rendered
and recorded in the complete CSV. The MP4 decoded completely; representative
cork/light, spike clearance, boss-hit, capsule and LRZ frames were inspected.

Media: `$HOME/Videos/OGGF/soz-bring-up/campaign-20260927-knuckles-cold-act2-clear-320/`
contains the MP4, fixed script/BK2, complete state CSV, milestones, stills and
provenance. Candidate base is `58001b58e`; final integration evidence belongs in
the campaign audit.

**Width limit:** the same fixed inputs fail the fresh 800px probe at input 3,441.
The first player-state difference is damage while hanging at the early light
switch on input 1,645, at (1616,912), losing four rings. The exact damaging owner
has not been independently corroborated. This establishes a wide-route input
frontier, not a physics defect or widescreen completion. Other viewport/donor
products, native presentation comparison and the remaining act obligations stay
open. The accepted strict-trace deferral is unchanged.


## Knuckles 800px cold completion (2026-09-27)

A separate 35,440-input ordinary controller recording now completes cold SOZ2 at
800px. Runtime is unchanged from `49586cd86`: no physics, enemy, puzzle or boss
parameters were adjusted for the recording. The original 320 recording's failure
above remains reproducible; it is superseded as a wide-route frontier, not repaired
by weakening gameplay. Knuckles solo, donor off, intro enabled, no position,
ring or emerald seed; actual roster, renderer and camera width are asserted.

The revised input leaves the early light before the Sandworm contact, adjusts
ledge/wall grabs and vertical wraps, passes below the unwanted wire grab, waits
for grounded spindash admission, and crosses the upper spikes after dodging the
Skorp shot and stopping without leftward drift. The cork, light, lower rock/door,
upper switch, breakable walls and final switch are reached through their real
entry paths. Six collected rings reach the boss. A controller-only 16/4/-48 rhythm
is frozen into the final asset; the engine does not consume those authoring
parameters. Hits occur at 30988/31323/31675/32379/32731/33435/33771/34123;
capsule 34720, results finish 35304, LRZ load 35439, playable LRZ 35517.

An independent fixed-input candidate of `TestSozColdRouteCapture` passes one test
with no failures/errors/skips (37.431 seconds): 48 selected 45-input whole-world
restore/replay windows, including eleven puzzle spots, plus 18 semantic events.
The real LRZ load clears nonempty outgoing history and retains the 800px solo
roster through 180 playable destination frames. The permanent method is
`knucklesWideColdActTwoCompletesWithPuzzleReplayAndPlayableLavaReef`. The
permanent native/wide selection subsequently passed both tests with no failures,
errors or skips (61.87 seconds), retaining 48 replay windows and 18 semantic
events per width. Command and integrated runtime evidence are in the audit.

Fresh `TestSozColdAct2Capture` also passes: 35,619 observed frames, no death,
final LRZ (331,1969), 3 rings. The 60fps 1600x448 movie covers inputs 26000–35618
(9,619 frames, 160.316667 seconds). The prefix omitted from the movie was also rendered
and recorded. Full decode and sampled moving sequences at the spike crossing,
final hit and destination passed inspection. Media, full CSV, inputs, milestones,
stills and provenance are under
`$HOME/Videos/OGGF/soz-bring-up/campaign-20260927-knuckles-cold-act2-clear-800/`.
This closes the 800px Knuckles cold traversal/replay product; other widths,
supported donors and native-emulator presentation certification remain open.


### Seamless sprite-publication follow-up (2026-09-27, candidate)

`TestLevelSpritePresentationLifecycle` independently exercises FBZ/MHZ/SOZ/LRZ/
DEZ reloads: pending/published SAT and HUD counters survive, while fresh loads
still clear them. Shared validation and exact route limitations are recorded in
[the campaign audit](../../audits/2026-09-22-sk-zone-bring-up.md#seamless-sprite-publication-and-mhz-scroll-carry--2026-09-27).
This adds transition coverage, not another whole-act or native-pixel certification.

The fresh native320 Sonic handoff uses `S3K_SKIP_INTROS=false` and one ordinary
neutral setup frame before the unchanged `soz1-cold-sonic.bk2`. It reaches Act2
at31392 with zero deaths; all31492 baseline/candidate state rows match. The
initial default-tool failure was an intro-configuration mismatch, not a failure
of this native-start route. Video:
`$HOME/Videos/OGGF/seamless-presentation/campaign-20260927-soz-handoff-320/capture.mp4`.

## Cold-route drawing checkpoints (2026-10-08)

`TestSozColdRouteCapture` now simulates every movie input and services queued
render work every tick, while drawing traversal checkpoints and both complete
45-frame rewind replay branches. It also draws the final playable destination.
The matched nine-case comparison retains every ready frame, replay-window count
and semantic event set, passing without skips; class time falls from 138.309 to
45.423 seconds. Real completion and full-world restore/replay obligations remain.

Four bounded state/pixel controls compare fully drawn and skipped SOZ traversal
at 320/800 widths for Sonic Act 1 and Knuckles Act 2, with a poisoned framebuffer
that rejects stale-image success. These controls add checkpoint reconstruction
evidence and do not close broader character/team/donor or native visual gaps.
Default traversal no longer certifies presentation on every intermediate frame.
Use `-Dopenggf.soz.drawEveryFrame=true` with the same focused command for every-frame
drawing; screenshot/capture tools keep their own rendering behavior. Exact methods,
commands and coverage limits are in the [memory/throughput research](../../research/2026-10-07-ordinary-suite-memory-cause.md#soz-drawing-gap-follow-up-2026-10-08).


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

## Knuckles 800px controller refresh (2026-10-13)

The 35,440-input wide recording and results in the 2026-09-27 section remain
historical evidence on their original runtime. The GitHub issue sweep's native
hurt correction invalidated that recording: at input 24045, hurt Knuckles leaves
the light with Y velocity `-$3D0` rather than `-$400`. Shipped `loc_17BD0` adds
`$30` after integrating motion despite object control. Restoring the omitted
gravity would contradict that owning routine. A separate terrain-landing repair
allows `Player_TouchFloor` / `Knux_TouchFloor` to clear InAir before HurtStop
tests it and clears control; ordinary held movement remains suppressed.

Commit `8837dc657` promotes the canonical wide controller script and BK2
after authoring ordinary buttons through the lower rock, upper Skorp and narrow
spike-corner passage, then freezing a replacement boss/capsule suffix. The current
`src/test/resources/routes/s3k/soz2-cold-knuckles-800.script` and `.bk2` have the
same 35,412 controller inputs. Runtime physics, puzzle geometry, damage, enemy
and boss parameters were not retuned to fit the route. No position, rings,
velocity, timer or object state is supplied by the recording.

The independent frozen-input helper passed one case on `73f23d89e` runtime,
with no failures, errors or skips. It observed all eight natural boss hits at
31299/31763/32115/32467/32819/33171/33523/33875 and real LRZ load/control readiness
at 35191. Its 48 selected 45-input whole-world restore/replay windows include
eleven puzzle spots; 18 semantic events cover background/boss/capsule/results
boundaries. Nonempty outgoing history is cleared by the actual LRZ load, and
180 playable destination inputs retain the solo roster and released control.
The script/BK2 controller logs match; temporary authoring and witness code was
removed before promotion.

The permanent owner remains
`TestSozColdRouteCapture#knucklesWideColdActTwoCompletesWithPuzzleReplayAndPlayableLavaReef`.
Fresh execution on `a2280d37b` passed all nine permanent class cases, zero
failures/errors/skips, in 67 Maven seconds (45.66 test seconds). The native
graphics group passed ten cases and fresh guards passed 680 cases without
skips; those are bounded integration checks, not additional cold-route products. The prior 2026-09-27 video and counts do not document this
new recording. This is engine cold-route and selected drawn replay evidence,
not native-emulator trajectory/pixel parity, presentation on every intermediate
frame, or certification of additional viewport/donor/character products.
Exact issue-sweep attribution, rejected inputs and validation history are in the
[dated issue artifact](../2026-10-13-github-issues.md#soz-recording-repair-and-merged-develop-checks).


## Production checkpoint fade and incoming-world replay (2026-10-14)

The solo and team drivers now use only GameLoop's production fade owner and
service pending render work after every tick. Solo contact restores/replays
its complete registered world twice; every solo/team product then loses
exactly one life through EACH of two actual deaths, installs a fresh object
manager/runtime, isolates outgoing history, waits through title/fade/pending
assembly/control release, and restores/replays all incoming keys twice over
45 neutral ticks. Alive leader, unchanged lives/post, selected width, donor
rules/art and live team chain remain required; no raw replay crosses a load.
The explicit stale pushable-rock pointer resets under the actual team reload.

Each act contributes150 solo and45 mixed/duplicate-team products. Four solo
and four team independent witnesses pass in62555 at13:34:15 UTC. The full
300 solo +90 team products pass in17992 at13:36:36 UTC (396 total including
six corrected legacy Bubbler checks), zero failures/errors/skips,1:36 Maven
with queue waiting separate. Source isd35fbaa41 plus the final test drafts
and the independent Bubbler owner fix; production SOZ is unchanged. Exact
selectors/hashes and command environment are recorded in the completion plan.
This upgrades the prior physical-post lifecycle floor rather than inventing
new cold traversal, every mechanism/team product or native pixel/audio credit.

## Object-pipeline performance follow-up (2026-10-22)

SOZ solid getters retain complete dimensions/offsets through the existing immutable parameter factory. Failed end-boss particle allocation still checks the raw terminal SST flag, including pending deletion, through a native slot query; direct terminal references and unrelated-slot behavior are unchanged. `TestSozEndBoss` covers allocation prefixes and terminal publication.

The [query/allocation audit](../../audits/performance/2026-10-22-native-object-query-performance.md)
and its companion implementation records own exact tested states, commands and
remaining delivery checks. These local checks do not close inherited viewport,
donor/team, full-route, load/respawn, audiovisual or whole-world rewind products.


## Current reconciled-source Knuckles negatives (2026-10-23)

One separately authorized queued request at clean local merge
`68662f644613ef94f978bd47721ac1835d7712b4` selected only the two maintained
Knuckles Act2 methods, with unchanged controller inputs, setup, assertions and
48 selected replay windows per width. Actual result: **2T/2F/0E/0S**.

| Current method in TestSozColdRouteCapture | Width | First reported assertion |
| --- | --- | --- |
| knucklesColdActTwoCompletesWithPuzzleReplayAndPlayableLavaReef |320| cold death at11787, test188 |
| knucklesWideColdActTwoCompletesWithPuzzleReplayAndPlayableLavaReef |800| cold death at23478, test188 |

These are current delivery blockers. The older fbeb962 stops12288/24051 remain
historical and are not substituted. No first differing production owner, damage
receiver, writer, death cause or current terminal position was recorded. Earlier
indices alone do not attribute a regression to one change. Complete48-window,
boss/capsule/results and playable LRZ qualification was not reached; no earlier
rewind mismatch was reported before the death assertion.

Source hash `0c1ca516…` matched after the run; the worktree remained clean.
Original BK2 hashes remain `8ee03087629c35f43abb02db24e4e2aa6dd453511e65d0b3e40b903129f300e8`
(35315 inputs) and `21b57f734145320c1b99a5551dd0ccfc24fcd759b6e4fdbcb942c47a60bfabb9`
(35412 inputs), with neutral P2. Java25.0.5, surfaceless EGL, intended cwd and the
original absolute verified locked-on ROM property were inspected. Maven printed
39.695s, suite9.709s, cases4.178/5.147s; no queue wait was printed. Individual
compiler/parent times are unknown.

The one-request scope stopped at terminal. No companion, retry, controller
retiming, runtime fix, native capture, Main integration or push followed. Exact
command/environment and the current-vs-historical distinction are recorded in the
[completion plan](../../plans/2026-10-13-s3k-playable-completion.md); owned raw
diagnostics were consumed after readback. A fresh source-only comparison may
propose later observation, but grants no new execution authority.

## TAS mechanism accuracy — 2026-10-26

The authored Sonic fire-dash entry now matches completed-player native correction and reverse exit, with the no-dash control and two registered-world restore-forward runs. Sonic/Tails response-axis component controls cover the native quadrant boundary. Existing long-route and Knuckles frontiers are unchanged; this is not a complete act replay. See the [repair record](../2026-10-26-tas-accuracy-repairs.md) for source identities, commands and limits.

## Music ownership follow-up (2026-11-02)

The [cross-game music audit](../../audits/2026-11-02-music-transitions.md)
records corrected native request IDs and/or level-restore selection affecting
this route. Restoration selects the apparent playlist and P1 invincibility at
the native boundary. These local checks do not requalify this matrix’s inherited
route, viewport/donor/team, lifecycle or audible-comparison gaps.

### Vertical seam sprite admission (2026-11-02)

The sand-carry wrap in `TestSozConnectedMechanismsProduction` now requires
player art in the published sprite presentation at the seam. The independent
`TestSpriteSatVerticalWrap` exercises SAT admission with cameras below zero
and beyond the 2048-pixel period. These are bounded presentation checks;
manual traversal from the switch at (8607, 414) and the rappel at (12434, 1689),
pixel acceptance, and the remaining viewport/donor matrix remain separate gaps.

### Rappel wire pulley art (2026-11-02)

`TestSozRapelWireArtWord` checks the production SOZ sheet's stationary pulley,
links and handle against their level pattern identities. The pulley mapping
word `$FFC4` must add the full parent art word `$4411`, yielding `$43D5`:
tile `$3D5`, palette 2, no flips or priority. Resolving only the tile index
loses this wrap and leaves the pulley blank. Both acts share this art builder.
The existing `TestSozSwingAndWireProduction` covers placed wires in both acts,
including extension, ratcheting and graph recreation/forward replay. This local
art regression does not close inherited viewport, donor or native pixel coverage.

## Screen-event shake maintenance (2026-11-15)

The [five-zone audit](../../audits/2026-11-15-s3k-low-zone-event-publication.md)
records the bounded CNZ death-output witness and SOZ ROM-table/publication plus
runtime restore/forward checks. These use the default fixture viewport/character;
whole-route, donor/team breadth, native pixels and full-world lifecycle coverage
remain inherited obligations. The shake owner change does not certify this act.

## Hyudoro capsule edge landing (2026-12-01)

`TestSozLightAndGhostsProduction#capsuleTopLandingUsesItsNativeWidthByte`
drives Sonic onto the capsule at an offset of `$25` from its centre. It
checks that the solid pass installs the ride, clears airborne state and zeroes
vertical speed. `sub_89D9C` (`sonic3k.asm:187278-187284`) passes the full-solid
width `$2B`. The landing branch `loc_1E154` (`sonic3k.asm:41651-41661`) reads
the capsule's `$30` width from `SOZHyudoroCapsule_InitTbl`
(`sonic3k.asm:196179-196183`). This check covers Sonic's landing at the standard
viewport. The route matrix tracks further donor and viewport qualification.

## Bridge collapse rider release (2026-12-01)

`TestS3kCollapsingBridgeParity#collapseConversionKeepsAnOutOfBoundsRiderUntilTheWaveDispatch`
starts a collapse with Sonic at the bridge's exclusive right edge. It checks
that the conversion pass preserves the ride and standing bit, then that the
next object pass clears them and sets Sonic airborne. The test drives the
normal inline solid dispatcher on the shared collapsing-bridge family.
`loc_209A0` (`sonic3k.asm:45170-45194`) branches to fragmentation.
`Obj_PlatformCollapseWaitHandlePlayer` (`sonic3k.asm:45373-45389`)
calls `Check_CollapsePlayerRelease` (`sonic3k.asm:45394-45424`)
on the following dispatch. The SOZ2 wire route observes this boundary on a
placed bridge. The route matrix tracks broader viewport and donor coverage.

## Cold movement and lost rings (2026-12-16)

The five old recordings are failed attempts to finish the level. Four
use the cartridge width. On `acc9650853725f66aa8cbbafdcc04da42b338b48`
with the unmodified inputs, Sonic and Tails died on input 6,097. They
survive to 15,103 on the cartridge. A death earlier on a route that
also fails on the original game still needs explaining.

### What changed

The first different movement was Tails on 1,865. Sonic first differed
on 3,409. A spring vine left slot 5 in Tails's interaction field. When
he was on a loop the slot held quicksand. The CPU saved `$0003` on
1,435. By 1,864 the occupant was an invisible path switch, code
`$0001CD8A`. The loop set the on-object bit without replacing the old
pointer. On 1,865 the cartridge went through `sub_13EFC`, `loc_13F24`
and `loc_13ECA` (sonic3k.asm:26856-26885). Tails left the screen at
`($7F00,13)` in catch-up flight. The engine had kept the old word
through both replacements. The sand, marker, prison and button now
expose their live routine banks. Slot reads follow current occupants
even when a different object supports the player.

The remaining 37 movement differences were all Tails, on 4,282–4,318.
On 4,281 a closing door moved his centre from 3,049 to 3,037. With
ground speed directed away, the side contact kept X speed −296 and
set the push bit for one step. `loc_41C16` calls the full solid routine
(sonic3k.asm:87054-87064). Its edge branch returns to `loc_1E042`
(sonic3k.asm:41630-41639,41513-41545). That bit prevents an extra
one-pixel move on the next step.

Knuckles lost rings at 1,811. On a declared fresh start with presentation
skipped, the engine used to place the ghost controller after deleting the object
in slot 8. `loc_2D86E` allocates before deletion
(sonic3k.asm:62303-62312,62335-62342). The live owner now retires the
pending handoff in its own turn. The controller goes in 9 and the
first ghost in 10 on input 34. The four lost rings occupy 4, 10, 11
and 18. All 843 moving ring states on 1,811–2,050 match by slot,
both coordinates, fractions and speeds. The first ring returns at 1,985.
No card duration changed.

### What the cartridge established

At 320 pixels, start the act with native movement, no donor and no
checkpoint. Use `soz2-cold-<roster>.bk2` from the repository's
`src/test/resources/routes/s3k`. Count the initial post-setup sample as
−1 and press the first pad on input zero. The figures include the first
death. They exclude later inputs.

| Roster | Death input | Samples per player | Players checked |
| --- | ---: | ---: | ---: |
| sonic | 6,815 | 6,817 | 1 |
| tails | 6,612 | 6,614 | 1 |
| sonic-tails | 15,103 | 15,105 | 2 |
| knuckles | 11,787 | 11,789 | 1 |

Both centre coordinates, their 16-bit fractions, X and Y speed, ground
speed, angle, air and rolling match at all 55,430 player samples. The
camera and low seven status bits agree throughout. All three solo ring
counts match. In all four cases the ghost hits an unprotected player
at maximum darkness. The old 800-pixel Knuckles run first died at 23,478
on the base. Its inputs at 320 die at 9,074. It supplies no wide-screen
cartridge reference. The boss approaches use separate starting points.

### Repeat these checks

Build the [controller observer](../../../../tools/bizhawk/README.md#fixed-controller-movement-from-a-declared-start)
with BizHawk 2.11. After setting up the same host, issue the following
commands in its allocation. Use an empty output directory.

```bash
for pair in sonic:1 tails:2 sonic-tails:0 knuckles:3; do
    roster=${pair%:*}
    movie="$root/src/test/resources/routes/s3k/soz2-cold-$roster.bk2"
    code=0
    mono "$out/Observe.exe" "$ROM" "$sync_movie" "$movie" "${pair#*:}" 0 soz2 80 \
        > "$out/$roster.log" || code=$?
    test "$code" = 2
    grep '^DEATH ' "$out/$roster.log"
done
```

Use the observer's digest command with first index −1, the count
in the table and the number of players. The
[Java test](../../../../src/test/java/com/openggf/tools/TestSozColdMovement.java) uses the same digests.
Run `python3 tools/testing/maven_queue.py -Dmse=off -Pexhaustive-audit -Dtest=TestSozColdMovement test`.
The test also forces object recreation before and after the live
quicksand bank change and across the ghost, spill, loop and push.
It compares complete snapshots on restore and after replay. It uses
no render or audio oracle.

### Where the team still differs

The team movie has no hardware timing stream. On the cartridge, with
80 menu waits, all 320 moving ring states on 8,779–8,788 agree. The
first extra interrupt occurs during the spill on 8,780. On 8,789
the cartridge entered `loc_1A75C` (sonic3k.asm:35664-35683) in slot
44 with Y 1,383, Y speed 44, D7 65 and interrupt count 9,479.
The sum of the last two values is divisible by eight. The floor check
produced Y 1,351 and speed −51. The engine had the same slot, phase,
Y and speed before the test. Its count was 8,790. It skipped the
floor and finished with speed 68.

The first ring count difference is 4 against 3 on 8,895. Across the
whole attempt 5,577 counts differ. Varying only the menu wait from
80 through 87 changed the pickup history but left both players' movement
and death unchanged. Keep the original comparison. Do not invent a
hold from an end-of-frame counter or move a clock read to match a ring.
An interrupt-qualified trace is needed for a separate timed check.

## Sandworm slot reuse and Tails recovery (2026-12-02)

The retired `TestS3kLiveInteractSlotProduction` pointed Tails' retained
interaction slot at a placed Sandworm's live warning.
The production CPU latches its word, keeps it while Tails is off-object
and enters catch-up flight after the warning is gone and Tails again has
the on-object bit. `loc_8EBE2` (`sonic3k.asm:195076-195112`) keeps the
live warning's code in bank `$0008`. `sub_13EFC`
(`sonic3k.asm:26856-26883`) reads the current slot occupant on each
eligible pass. The scenario checks Sonic and Tails at the default viewport.

## Rappel wire rider ring collection (2026-12-02)

`TestRingManager#testCpuSidekickHeldByNativeObjectCanCollectPlacedRing`
checks that a CPU sidekick held under `$03` object control collects a ring
at the lower edge of his touch box. The recovery and bit-7 cases check
suppression. The wire rider setup in `loc_4B13E`
(`sonic3k.asm:98158-98194`) gives Tails `$03` object control.
The Tails dispatch in `loc_138E4` (`sonic3k.asm:26302-26309`) admits
`TouchResponse` for that control byte. `TouchResponse`
(`sonic3k.asm:20646-20649`) runs the placed-ring scan before the object touch
scan. The Sonic and Tails segment observes this phase at four rappel pickups.

## Seamless fade release clock — 2026-12-02

`loc_56324` and `loc_56366` (`sonic3k.asm:114434-114470`) test the low bit of
`Level_frame_counter`. The last odd pass releases both controller locks.
`LevelLoop` (`sonic3k.asm:7916-7930`) runs player objects and scrolls the camera
before `ScreenEvents`, so the player first consumes unlocked input on the next
iteration.

In the solo Tails route, the engine's level and event counters were `$471C`
and `$0063` at row 18208. The event counter had restarted on the act reload,
so the fade released control on an even level frame. The retained level clock
puts the release on row 18209, after the player and camera passes. Tails reads
Down on row 18210. The title overlay owns neither controller lock during the
sampled window.

`TestSozScreenEvents#seamlessEntryReleasesControlOnTheOddLevelClock` supplies
opposite clock parities and checks that the even level frame preserves the
fade timer and lock, then the odd level frame advances the background routine
and unlocks control. This check covers the seamless fade release. The broader
viewport, donor and team obligations remain open.

## Fixed inputs from the arena to Lava Reef (2026-12-16)

The December rerun of the retired `TestSozEndBossInputRoute` exposed
three failures in the old adaptive controller. Knuckles at 800 died
at frame 306. Tails at 400 and Tails with Sonic 2 movement at 800 died
at 1,342 after seven hits. Those attempts remain failures. The three
fixed inputs below establish a playable path for each launch.

`TestSozBossExitRoutes` starts a solo player at centre `$51C0,$0620` with
99 rings. Each movie under `src/test/resources/routes/s3k/` uses only
Left, Right and Jump through the release of results. No controller
decision depends on where the boss or the player has moved.

| Movie | Inputs | Outcome |
| --- | ---: | --- |
| `soz2-knuckles-800-off-boss-exit.bk2` | 2,905 | Playable LRZ1 |
| `soz2-tails-400-off-boss-exit.bk2` | 3,345 | Playable LRZ1 |
| `soz2-tails-800-s2-boss-exit.bk2` | 2,561 | Playable LRZ1 |

All three earn eight separate hits and see all eight background
revisions. At each new milestone, including shell opening, capsule,
results and walk release, the test disables in-place object restore.
It compares the registered world after restoration and again after
replaying that input. Neutral input in `GameLoop` then carries the
forced walk and level replacement through unlocked control. The test
checks the destination character, donor, width, renderer, animation
and lives.

`python3 tools/testing/maven_queue.py -Dmse=off -Pexhaustive-audit -Dtest=TestSozBossExitRoutes test`
passed all three cases with no skips on `acc9650853` plus these tests.
This covers the positioned approaches only. Cold starts, other launch
combinations, cartridge movement and matching pixels require separate
checks.

## Detached boss art

`loc_7767C` (sonic3k.asm:158871-158881) requests
`PLC_6D` (sonic3k.asm:200091-200095) to load the ship, explosion and
capsule when the boss initializes. At 400×224,
preparing the Sandopolis Act 2 layout during the Sonic and Tails complete
run changed live patterns in the $500–$57F range on 8aae8b617b. The same
pass leaves the tiles intact with the probe guard. `TestS3kDormantObjectArt`
also checks a fresh load and confirms that a live cue can still write.
This checks pattern ownership, without claiming a visible Sandopolis glitch.
