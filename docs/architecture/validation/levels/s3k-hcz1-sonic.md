# S3K HCZ act 1 — Sonic route coverage

[Recorded route, December 2026](../trace/2026-12-14-five-game-trace-validation.md).
The fan clears the active ability and its raw mapping control before
publishing the floating pose. The playback checks the resulting position,
animation and frame together.

## Water wall and the first star post

`TestS3kBonusPostReturn` starts Sonic with Tails and Knuckles on post 1
in a 352-pixel Native picture. The water wall’s load handler must let the
preview stop when it needs live art. Sonic can enter Gumball and return
to the same checkpoint. This checks the positioned return only.

## Broken bars in native widescreen

Start Sonic and Tails at `$589`, `$5A0` in Act 1 with an 800-pixel
`NATIVE` view. Grab the bar at `$570`, press jump to break it and
let the current carry Sonic right. On `e7cf395d30` the intact bar
reappeared at the left edge after its last piece left the picture.
The bar must stay gone until the loader creates another one.

[`TestDormantObjectLastState`](../../../../src/test/java/com/openggf/level/objects/TestDormantObjectLastState.java)
checks both margins, a fresh load and rewind for the bar and an Angel
Island platform. The positioned run checks the first bar. It leaves
the other teams and a full widescreen route open.

## Water current and falling bars (2026-12-16)

This is a separate Knuckles control. Start the original
`s3k/runs/s3-knux-multibonus-ss/hcz_2` segment at its second star post
with `python3 tools/testing/maven_queue.py --suite segment --segment s3k/runs/s3-knux-multibonus-ss/hcz_2`.
The suffix is a recording index. The segment begins in Act 1 and crosses
into Act 2. The zero-based applied input offset is 36,240.

Both players' tunnel flags contribute to one current. In
`AirCountdown_Wobble` (sonic3k.asm:33372-33394) the centre moves before
the wobble. Adding the offset to the displayed X alone loses the
displacement on the next pass. At the bar on local row 1,386 the incoming
Y is 2,085. It sets bit 5 before the clamp. Clearing by player index on
release is a different operation. The bar becomes its first piece. The
remaining pieces take free slots in order until the table fills.

The camera's previous sprite pass decides when a rising bubble, the
Buggernaut family and a falling piece leave. The large fan instead uses
the coarse X window until row 1,423. Removing it at 1,375 had stolen the
next air bubble's slot. A rejected duplicate belt must leave the first
belt's ownership intact, including across rewind.

A comparison build with the proposed ring changes matched all 11,933
inputs on moving ring state, including 13,068 observations of moving
rings. Before the act change all 2,099 air bubble observations matched
by slot and position. The same check matched 1,091 bar and debris
observations, 1,465 floor bubbler observations, 567 large fan observations
and 232 conveyor spike observations. These counts include repeated
inputs. The instrumented run used the same bubble deletion with the
direct lifetime call before its replacement by the standard helper.

Run `TestHydrocityWaterObjects` and `TestHydrocityBadnikDispatch` for
both players' flags, retained visibility, allocation limits and rewind.
The [Act 2 continuation](s3k-hcz2.md#act-change-and-air-bubbles-2026-12-16)
now preserves these placements until each owner's range check runs.
These checks leave the Sonic route from entry, multiplayer coverage and
full-world rewind as separate obligations.

## Badnik score popup dispatch (2026-11-22)

`TestDestructionEffects` checks first-free allocation with the freed animal
both before and after the explosion in the slot scan. It checks the score
mapping, first three-pixel rise, failed animal allocation and restore to a
freshly recreated animal between passes. The original-input HCZ slice
independently observes a clear slot 17 on row 417 and the popup at
`$021C/$05BE` on row 418, with zero differences on 29,285 retained comparator
rows. The existing [slot-occupancy discrepancy](../../../status/known-discrepancies.md#object-slot-occupancy-is-not-compared-and-diverges-from-rom-in-all-three-games)
covers other placement and allocation differences. The viewport, donor and
team matrix and full-world rewind at the HCZ encounter remain open.

## Temporal scroll matching (2026-11-16)

`TestHczMotionContinuity` adds 12 bounded ROM-backed checks across both acts:
vertical band crossings, exact horizontal/scalar vertical amounts, frozen and
held publications, wall-plane discrete shake, completion deformation and an
expected wall-to-normal snap. Negative controls reject unaligned rows and frozen
backgrounds. HCZ's background vertical line/column arrays are null; no such array
bug is claimed. Tests supply typed publications to production handlers/phases;
they do not certify event-driven publication lifecycle, held/resumed history,
rewind/load transitions or rendered pixels. Existing route, viewport and team
gaps remain. See the [review follow-up](../../designs/2026-10-31-presentation-interpolation-design.md#review-follow-up-after-pr-345-2026-11-16).

Routine selection update (2026-10-27): the reviewed full configuration products
and long cold-campaign qualifications in the [local budget record](../../research/2026-10-27-local-validation-cost.md#thirty-minute-local-command-target)
now require explicit `exhaustive-audit`. Short real contact, lifecycle and
restore/forward witnesses remain routine. Historical qualification rows retain
their original source/input scope; a current smoke pass does not renew deferred
cold reachability, accumulated route state or every replay window.

Canonical game/zone/act: Sonic 3 & Knuckles, Hydrocity, act 1.
Runtime slots: zone 1, act 0; outgoing production reload: zone 1, act 1.
Representative configuration: native 320px Sonic with CPU Tails, movement donor off.
Historical raw-width full routes cover320/400/512/640/800px crossed with off/S1/S2
donors. They retain their original Sonic+CPU-Tails fixture, including S1 Tails
without donated Tails art. Current short production entry/reset checks resolve
320/352/400/528/800 presets and use an explicitly supported Sonic CPU for S1,
Tails for native/S2, with actual donor ROM renderer/animation and current main/
camera ownership. Legacy512/640 geometry remains separately labelled. This is
bounded configuration/route evidence, not full level certification or trace parity.

## Obligations and current evidence

| Obligation | Test / lane | Evidence and limits |
| --- | --- | --- |
| ENTRY / ROUTE / WATER | `TestS3kHcz1RoutePilot`, ordinary `slow-suite` | Fresh production start, recorded input prefix followed by ordinary live-state steering; water must be seen; P1 death and drowning pre-death forbidden; CPU identity/controller/leader/dead-streak audit; production act-2 reload required. |
| BOSS composition | Same complete route | Six live miniboss hits, defeat and production reload. This does not cover every attack/phase independently. |
| REWIND / local hazards | `TestS3kHcz1RouteRewind`, ten independent cases | Water entry, bubble shield, both early bridges, fan lift, conveyor ride, spring ascent, boss active/hit/defeated. Each reaches its own live spot, captures all registered owners, advances 30 ordinary-input frames and checks immediate restore plus forward replay twice. |
| LOAD / fresh live handoff | `TestGameLoopFreshLevelHandoff`, ROM-backed focused lane | Real fade callback retains PALETTE_FADE and defers four title archives to the next iteration; recording and live drivers restore destination slots before the no-VInt initial sprite pass and ordinary gameplay. Pause and two consecutive loads are covered. Pending fresh transitions exclude rewind; broader viewport/donor/team handoff coverage remains open. |
| LOAD / timeline boundary | `TestS3kHcz1ReloadRewind` | Actual act-2 reload replaces object ownership and clamps live rewind history to the new root; 30 new-act frames restore/replay twice. Checkpoint/death-restart remains open. |
| Configuration entry and reset | `TestS3kHcz1EntryMatrix`,30 production cases plus6 legacy geometry cases | Five production presets × off/S1/S2: actual movement admission, two entire-world30-frame replay cycles and two repeated production resets. Actual donor-supported CPU art/chain, main/camera focus and configured/resolved width are checked after restore/replay/load. Separate512/640 rows preserve the original custom geometry/reset assertions. Exact scoped qualification below; additional supported main/team and death/checkpoint products remain open. |
| Full-route configuration axes | `TestS3kHcz1CompatibilityRoutes`, 14 cases, plus the native 320/off route pilot | Covers five historical raw widths × off/S1/S2 with ordinary pad inputs, no P1 death/drowning, CPU lifecycle checks, six-hit defeat and actual reload. Three inherited S1 donor watchdog failures are recorded in the [test pruning audit](../../audits/testing/2026-11-18-test-pruning-audit.md#validation). Other main characters/teams remain open. |
| REWIND / horizontal arena admission | `TestS3kHcz1RouteRewind`, five independent width cases | Capture before the horizontal lock; 30 saved-input frames must cross it, then immediate restore and forward replay twice must match all registered owners. Native ROM min/max X bounds remain `3680`. This late checkpoint uses donor off; donor entry replay is covered separately. |
| Arena trigger boundaries | `TestHczMinibossRomParity` | Initial camera window and horizontal admission checked on both sides at all five widths, retaining vertical-gate independence and native world-bound writes. |
| PRESENT / ORACLE | Separate trace/native lanes | No pixels/audio or trace comparison is claimed. |

## Stock trace handoff verification — 2026-10-07

The [continued stock audit](../../audits/2026-10-07-stock-parity-gap-verification.md#continued-swarm-from-the-delivered-base)
keeps strict trace parity separate from the ordinary routes above. A temporary
probe found an ordinary player pass on input 53,607, before the advertised
HCZ window at input 53,608. Moving comparison attachment earlier was rejected
because it would bind the wrong input. The candidate uses the existing shared-gap
owner for that unrepresented row and retains comparison of every advertised row.

The executed candidate's final focused startup/gap selection passes 66 tests with no
failures, errors or skips. The complete chain compares all 3,574 HCZ rows and
moves the first mismatch from row zero's fractional Y to row 653's Tails Y,
reducing 32,343 errors to 563. A standalone HCZ replay independently reports the
same first mismatch; its one compressed mismatch entry spans 75 rows, rather
than proving that only one row differs. The giant-ring exit remains missed.
The final guard forbids suppressed gap stepping at the advertised input
boundary, with a real-ROM denied-admission regression that leaves the cursor,
physics and level clock unchanged. Local commit `45c6eed2d6e3` retains the same
563-error profile after that guard. The subsequent raw-controller bar correction
(`b3eff6209ed9`) passes 75 focused cases with all mandatory startup controls;
standalone HCZ has zero compared errors. The chain removes exactly the 75 early
Tails-Y observations and retains 488 errors (402 physics, 86 animation), with
the first animation difference at row 3,531 and first physics difference at
row 3,532 primary X `1457/1452`. The native giant ring captures Sonic while the
engine lacks that ring; the collected-ring mask's native save boundary is under
investigation. All 3,574 rows and 55 lag rows remain accounted for. Combined
delivery qualification remains open. No broader
viewport, donor, character/team, native-pixel or audio coverage is inferred.

## Stock fan-child follow-up — 2026-10-08

The [round 3 lane audit](../../audits/2026-10-07-s3k-parity-gap-verification.md)
qualifies four local fan corrections at `fa2ac5e67`: one `MoveSprite2` per
bubble pass (eight pixels upward), water-owned retirement without a camera/age
cap, gameplay-counter sound/spawn cadence, and lowest-slot allocation before
randomness. Twelve fan regressions, graph restore/replay, sixteen conveyor
controls and mandatory startup consumers pass in a ninety-case focused run,
without failures/errors/skips. Native sampling separately matches 630
represented frame ends across seven player/camera/clock fields; 11900 bubble
updates retain the native eight-pixel movement outside the camera margin.
This is state corroboration, not a pixel or complete-lifetime certificate.

The normal five-case trace selection preserves the initial HCZ surface at
zero errors (3574 rows, 55 lag), and the two prefix controls pass. Returned-HCZ
standalone remains an independently matched inherited 3454-error failure,
first row0 Y speed `0000/000E`. The complete chain's returned segment11 remains
incomplete with 82067 differences (69393 physics/12674 animation), first
mapping row1507 `0063/0095`, first primary Y row1510 `07D6/07DF`, then LEVEL
ownership loss at cursor68801. Earlier AIZ6/8 profiles remain unchanged.
The fan corrections do not close that route, establish conveyor causation,
or expand the historical viewport/donor/character/team matrix above.
Root composition `84f0c20f11` passes 275 focused cases. Its combined17-case
normal trace selection retains these exact S3K profiles, with four qualified
assertion failures and no errors/skips; ordinary/guard delivery remains pending.

## Route construction and rejected approaches

Task `route-green-20260914`, pinned integration base `f1843f54a1`; isolated
HCZ development tree `.worktrees/ai-hcz-route-green`. No production state is
hydrated, no trace lag rows resample input, and no physics constants change.
Trace metadata identifies the source movie and input-window boundaries only.

The inherited recorded-only pilot died at frame 3,478. A previous comparison
survey found a hardware-cadence difference earlier, at row 1,163; that was not
proof of a water-physics defect. Live ordinary-input decisions now handle the
fan ledge, monitor alcoves, paired bridges, breakable bars, loops, conveyor
ascent and miniboss instead of assuming the recording remains synchronised.

- The collapsing bridges in the two alcoves use paired Blastoid trigger state.
  Waiting on their centres cannot substitute for defeating the paired enemy.
- A jump must remain held through the underwater rise or bubble rebound; an
  early release clips height. Breakable bars and conveyors need fresh press
  edges when their live owners accept them.
- The dry loop needs the lower branch and a right-facing charge on suitable
  ground. Charging on the rollback slope or auto-jumping before charging
  prevented the intended route.
- Repeated attempts to reach the late spring from beneath its support block
  hit the terrain ceiling. The working path presses the fan button, uses the
  conveyor to approach the spring from above, then takes the upper run-up.
- A later conveyor lock was a consequence of drowning, not an input-publication
  defect. `isDrowningDeath()` is now checked alongside `getDead()`; the reusable
  lesson is in [implementation pitfalls](../../implementation-pitfalls.md).
- A generic jump-held flag updated before the boss override suppressed the
  authored boss jump edges. The fight needs its own correct emitted-input
  history and side/above-core approach; the engine beneath the core is hazardous.
  The successful relative side approach landed all six hits with nine rings
  remaining, without changing boss behavior.

The successful pre-cleanup route reached the production act-2 reload at
**frame 12,583**, with water observed and all assertions passing: **1 case,
zero failures/errors/skips**, 24.26 seconds Maven wall time. Command:
`mvn -Dmse=off -Dopenggf.hcz1.pilot=true -Dtest=TestS3kHcz1RoutePilot
-Ds3k.rom.path=/absolute/path/to/the/existing/rom.gen test`.
The cleaned controller also passed the same single case with no skips in
24.81 seconds. It parks the recording cursor at row 1,997 and uses named
stages and ROM-loaded placement landmarks. Its emitted-pad diagnostic hash
(`-3592398407471656479`) matched the successful pre-cleanup route exactly;
the hash is evidence of cleanup equivalence, not a test assertion or runtime input.

## Original pilot validation scope

The original pilot delivery used proportionate focused validation for private route controllers,
plus the affected CI argument/guard checks. The existing broad runner selection
is disproportionate to these bounded test-only and branch-context changes.
A green route means the assertions above passed; it is not a full ordinary,
full structural-guard, full-level matrix or trace-parity certification.

## HCZ rewind and configuration follow-up

Task tree `.worktrees/ai-hcz-route-coverage`, pinned develop base
`14d902d3900104108b3f550d6f8d4841deddabc3`. The extracted `Hcz1Route`
keeps input decisions in test code and never writes player or trace physics.
The first unchanged-native extraction retained the original 12,583-frame pad hash.

The new rewind checks exposed multiple issues. Persistent shield visuals
can share slot 100, so the snapshot comparator must pair stable object identities
and compare every field. The CPU also retained a destroyed bridge contact that
could not be recreated as a live owner; recording its released-contact provenance
preserves the next-frame decision even after slot reuse. Tests reject dropped or
duplicated identities and accidental relinking to future or nearby contacts.

Strengthening the bridge selectors from route approach stages to live triggered
bridge owners moved their capture points to frames 3,124 and 4,204. Both then
exposed pending explosion factories lost during recreation: missing animal/points
children changed allocation order and RNG during the 30-frame replay. The explosion
snapshot now retains the exact configured factories and all initialization/animation
state, while restored services supply the live renderer and child ownership.

The first completed focused verification passed all ten native rewind spots,
the production reload and native route, plus nine candidate API signature checks:
21 cases, no failures/errors/skips. Separately, all 30 entry/reset matrix cases
passed. These are observed focused results before the subsequent route-controller
breadth refinements; final combined verification is recorded in the
[handover](../../plans/2026-09-14-route-controller-handover.md#integrated-develop-verification).

Wider viewports change activation timing. Temporary controller experiments showed
that preserving momentum between early water hazards and attacking the paired
Blastoid directly can complete 320/off, 400/off, 512/off and 320/S2 routes. These
are survey results, not maintained full-route coverage. Predictive upper steering
and a Down-only roll brought the S1 donor beyond the bridges, but its final curve
still lacked a successful ordinary-input run-up. At 800px, the boss can appear
before the camera lock; walking into the current drowned and repeated jumps
stalled on the upper terrain. A 640px probe reached that boss boundary with the
original upper-bridge steering; alternative bridge approaches were not consistently
safe. No viewport runtime defect or physics change is inferred from these probes.

The delivery retains the established native controller rather than committing an
unfinished multi-configuration controller. Full-route breadth remains explicitly
open; the committed cross-product coverage exercises entry, replay and repeated
load/reset behavior. The handover records rejected navigation approaches so the
next route-authoring task can start from the observed frontier.

Shared rewind state and comparator changes require normal combined change-based
validation. Entry/reset breadth and selected complete routes do not certify HCZ1's
remaining character/team, checkpoint/death, presentation or trace-parity gaps.

## Full-route viewport/donor completion

Follow-up based on `24cdc64e6`, implemented in
`.worktrees/ai-hcz-full-route-matrix`. The maintained matrix now passes all 15
configurations (zero failures/errors/skips), 61.251 test seconds / 1:18 Maven time
excluding queue waiting. This supersedes the earlier temporary survey and open
full-route breadth statement above. Completion frames for the combined controller:

| Width | Donor off | S1 donor | S2 donor |
| --- | ---: | ---: | ---: |
| 320 | 13,007 | 11,500 | 13,007 |
| 400 | 11,298 | 13,151 | 11,298 |
| 512 | 11,831 | 14,773 | 11,831 |
| 640 | 11,386 | 14,294 | 11,386 |
| 800 | 10,909 | 11,375 | 10,909 |

These are observed completion frames, not deadlines or runtime inputs. The
20,000-frame watchdog is unchanged. The controller authors a running early-water
corridor for 400/512px and retains the jumping approach for other widths. S1 uses
its actual no-spindash capability: longer running approach, live obstacle jumps,
and (in wide views) landing left of the upper Blastoid to attack before the ring
monitor. Boss steering distinguishes actual engine retraction from alternating
V-int flicker; off/S2 retain their existing side/above approach.

The only production change converts HCZ miniboss camera observations to native
framing. Wide render origins otherwise cannot reach the ROM arena threshold
before the player meets the terrain wall. The native bound writes remain unchanged.
All five before-lock rewind cases pass, and the original native controller retains
its exact pre-fix completion frame and pad hash with this runtime fix alone.

The matched native trace remains red with 4,699 divergences, first frame 9,482
`air`; candidate and baseline normalized reports are identical. See the
[handover](../../plans/2026-09-14-route-controller-handover.md#full-route-viewportdonor-completion-follow-up)
for commands, rejected approaches and final delivery validation. Other main
characters/teams, checkpoint/death-restart, donor breadth at late rewind spots,
presentation/oracle and trace-parity obligations remain open.

## Full SaveGame consumer boundary — 2026-10-08

Results act-2 completion clears the inherited AIZ mask before HCZ initialization, preserving same-zone seamless loads and special-stage returns. Final combined replay has complete segment9 with zero errors/55 lag and successful giant-ring handoff; standalone matches 3519 executed samples of 3574 rows, zero physics/animation/bootstrap/warnings. Newly reachable segment11 remains incomplete: 82067 errors (69393 physics/12674 animation), first primary Y row1510 `07D6/07DF`, ownership lost at cursor68801 in LEVEL, load generation9, zone1 act0.

`828bc94d8` clears the native32-bit collected-ring mask at exactly seven existing
full-SaveGame gates; existing game-state rewind owns the mask. Focused138 cases
pass without failures/errors/skips, including direct Results tally/helper and
mask-restoration checks. The other six non-tally live routes, successful disk
persistence, live SK-alone, and this matrix's remaining route/rewind/breadth
products are not newly certified. Generic persistence and special-stage/lives/
death/reload/seamless semantics remain distinct. See the [lane audit](../../audits/2026-10-07-s3k-parity-gap-verification.md)
for native ordering and scope, and [combined qualification](../../audits/2026-10-07-stock-parity-gap-verification.md#final-composed-canonical-replay-2026-10-08)
for exact commands/frontiers. [Actual-main qualification](../../audits/2026-10-07-stock-parity-gap-verification.md#actual-main-delivery-qualification)
retains 27 concrete inherited ordinary failures and 62 literal skips with zero
errors; all 672 fresh guards pass. This preserves the route/breadth limits above.

Composed canonical71207 passes standalone HCZ and complete chain segment9:
3,574 source rows,55lag, zero physics/animation/bootstrap/warnings, and the
giant-ring handoff succeeds. The newly reached segment11 is incomplete, first
row1510 Y07D6/07DF; AIZ frontiers remain unchanged. This does not establish
native pixel, dynamic-art or audio parity beyond the fixture's comparisons.


## Production presets, actual CPU art and repeated reset — 2026-10-14

The [paired AIZ1/HCZ1 cohort record](s3k-aiz1-sonic.md#production-preset-and-actual-launch-profile-entry--2026-10-14)
retains exact source, selectors, environment, ROM paths and all execution limits.
There are 30 mandatory production cases: 15 movement/entry/two-cycle30-frame replay
rows and 15 repeated-reset rows, each crossing the five actual presets with off/S1/S2.
Six 512/640 custom-geometry cases retain entry replay and the complete prior two-reset
contract, including ROM start, actual movement after reset, donor/CPU/contact state
and replacement object ownership. New preset overloads never inject raw width and
use the actual launch applier; old integer full-route/custom fixture initialization
and controller behavior are unchanged. An explicitly supported S1 Sonic CPU has
real donor art rather than treating the old invisible S1 Tails fixture as a
production-compatible participant. The old fixture remains explicitly historical.

The first full two-entry-class cohort passes 57/0/0/0 at 10:05:41 BST; HCZ1 is 36 cases,
60.83 seconds. The affected production-owner follow-up passes 45/0/0/0 at 10:10:56 BST;
HCZ1 is 30 cases, 51.98 seconds. Those 30 current rows plus six unchanged custom rows
account for all 36 HCZ1 identities. The later sole-AIZ immediate-focus follow-up
changes no HCZ1 source/behavior. Camera focus and CPU leader references are asserted
immediately after both production restores, after both replays and each reset;
they are not assumed from a snapshot that deliberately omits camera focus.
Entry/reset is qualified; additional main/team, actual checkpoint/death, per-mechanic
and new 352/528 full-route products, native pixels/audio and trace conformance remain
separate obligations. Combined delivery is lead-owned and pending.

## Native fresh-title ownership follow-up — 2026-10-14

`TestS3kFreshTitleCardSstGraph` independently loads actual AIZ2 and HCZ1
fresh boundaries: absolute SST8 and four following children precede placements,
survive omitted presentation, and obey native wait/retirement order. Its graph
restore/replay checks use the five actual production display presets
320/352/400/528/800, with camera width verified before and after loading, two
independent parent graphs and two complete registry replay cycles. D01 excludes
the ordinary title graph. This is a bounded native entry/graph contract; it does
not qualify the older route width inventory above or rendered pixels/audio.
The [audit](../../audits/trace/2026-10-14-s3k-fresh-title-sst.md) records commands,
negative evidence and the unchanged original AIZ/initial HCZ controls.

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


## Retained HCZ handlers and incoming act-2 carrier — 2026-10-17

Worker source `b9c1c8b3d` composes final hand/chopper/miniboss/drowned/monitor
contracts. `TestSonic3kHCZEvents` checks stored swing targets after camera motion,
current/target X-lock ownership, and real manager/player/camera restore twice
with forward release replay; `TestSonic3kLevelEventRewindSnapshot` and
`TestZoneEventRewindSchemaGuard` cover both distinct captured target words.
Focused1591/0/0/4 includes broader consumers, not 1591 HCZ products; four external
authored-AIZ JAR cases skip. Named guards113/0/0/0 pass. The hard-coded GLFW
pixel oracle fails before scene verification; native-only original 320 Sonic+Tails
images do not replace engine pixel equality or additional viewport/donor/roster
products. The [audit](../../audits/trace/2026-10-14-s3k-monkey-dude-sst.md#final-single-invocation-strict-qualification)
records the three assertion-red qualifiers, summary-only returned-HCZ7134 row,
missing exit, load7126, unqualified slice spans and absent auxiliary coverage.
Cold traversal, full product breadth, boss and cross-load/respawn obligations
retain their inherited gaps; Root owns combined delivery validation.


## Fresh load and title submission ownership — 2026-10-17

The same worker's followup after866 adds a short real-load test for Level's ten HCZ1 Nemesis descriptors before title dispatch, first-loop preparation, next-VBlank six-pattern drain and twice-restored queue/job ordinals. Old-red4/3F becomes4/0F/0E/0S. Focused134 plus source/authority/schema guards131 pass without skips. Canonical load-prefix through the first segment9 row passes, including complete segment8 with its prior7126 position/camera errors gone; the alternate BK2 still has exactly26179 `rings`72/0. [Evidence/commands/native observations](../../audits/trace/2026-10-14-s3k-monkey-dude-sst.md#bounded-followup-qualification-and-limits).

This covers the native320 Sonic+Tails load owner and short semantic replay, not cold-route traversal, an engine pixel product, cross-load timeline policy or the full matrix. Matched pre-fix slice totals4699 ondc338 and4353 on866 include mixed span deltas and the same9482 frontier; historical3738 is not attributed. Full new-source HCZ replay, other viewports/donors/teams and the exact GLFW oracle remain open.


## R3 full strict qualification on Main460 composition — 2026-10-17

Worker merge21327d78a: canonical3815 is6/1F/0E/0S, with all three prefixes,
standalone AIZ and initial HCZ passing. Returned HCZ11 consumes14208 reference
rows,134710 field mismatches(115689physics/19021animation), first reported
non-camera6674 `rings`114/0 and missing giant-ring exit. HCZ90977 is2/1F/0E/0S:
full31482 reference rows,29302 comparison records,4353 spans(3424physics/929animation),
first9482 `air`1/0, first animation9486; independent Poindexter passes. The entire
slice error array matches the prior4353 result. Matched4699/4353 deltas remain
mixed;3738 is unmatched. Alternate760's one26179 ring span is reused, not rerun.
No new entry, viewport/donor/team, pixel, cold traversal or cross-load product is
certified. Active-level ring-reset/title-latch ownership, later route exit and
the exact GLFW oracle remain unqualified. No new runtime fix. [Exact source,
commands, windows and rejected load attribution](../../audits/trace/2026-10-14-s3k-monkey-dude-sst.md#r3-current-composed-strict-qualification--2026-10-17).


R4 title-owner follow-up (2026-10-17): HCZ's carried results SST now receives
its native child-movement gate through the existing request/carry contract.
Short real allocation-hole/latch tests recreate and replay every registered
world key twice; focused182 and guards131 pass without skips. Native slot15's
last child movement69754 precedes clear69755/reset69756. Canonical2015 moves the
first reported non-camera frontier6674 rings→7134 sidekick_x0175/0176, with
133771 field mismatches over the same14208-row returned-HCZ window and missing
exit. Independent full HCZ65594 retains exactly4353 spans/first9482air, Poindexter
passes; earlier divergence prevents a second clean repaired-owner claim. No new
entry, product breadth, engine pixel or cross-load timeline certification.
[Exact evidence and limits](../../audits/trace/2026-10-14-s3k-monkey-dude-sst.md#r4-retained-title-parent-and-child-movement-latch--2026-10-17).


### Returned HCZ8329 skim logical input — 2026-10-17 candidate

The existing HCZ skim owner now consumes the logical A/B/C pressed edge rather
than held/raw input (`loc_385D2`). Independent held/noedge and logical-edge/raw-
neutral controls are genuinely old-red2/2F then pass in focused80/0F0E0S,
including curve exit, native P2 and two registered-world owner-phase replay
continuations; fresh authority25/0F0E0S also passes. These are declared component
inlets at arbitrary water200, not cold traversal or new viewport/donor rows.
One unchanged originalAD40 boot prefix directly observes active skim8328,
ordinary exit8329 with Yspeed0 and no falsejump, then native-matching8330 velocity.
Its live8331 cutoff is still206 errors=11camera-physics+195animation; the prefix
itself fails an unsupported extra animation0 expectation. Existing bounded
R10/R11 evidence already records195 with the same first3475 sidekick17/1C,
without proving full vector identity. No corrected prefix was run. One separately
authorized original maintained canonical49197 is1/1F0E0S: returned HCZ11 completes
14208 rows with26153=23312physics+2841animation,0warnings/bootstrap,lag59, first
non-camera8717 sidekick_air1/0 (previously8329 y_speed0/-680). It crosses the
manifest giant_ring→ss_6→hcz_3 boundaries, then loses ownership at BK2cursor88306.
The newly reached hcz_3 is incomplete,63295=54642physics+8653animation,first287
y06D4/06DA; no route certification follows from reduced counts or later progress.
Earlier six gameplay windows remain complete-zero. No further probe/fix follows. See [exact evidence and limits](../../audits/trace/2026-10-14-s3k-monkey-dude-sst.md#canonical-returned-hcz8329-water-skim-input-owner--2026-10-17).

## Continuous AIZ-to-HCZ load qualification — 2026-10-25

`TestS3kSonicTailsCompleteEmeraldRunPrefix#aiz1ThroughHczLoadBoundary`
now defends one uninterrupted native 320px Sonic + CPU Tails replay from AIZ1
through the first HCZ row (segment 9, one row consumed). It retains the original
movie, all predecessor comparisons, timing admission and parity assertions.
On `f7620e579` plus the narrowly adapted fresh-load correction, completed segment 8
covers all 7,175 represented rows, including 62 lag closures, with zero physics,
animation, bootstrap errors or warnings. Its former four row-7126 position/camera
errors are gone. The full-chain observation also completes segment 9's 3,574
represented rows, including 55 lag closures, without compared errors.

`Level/loc_6068` and `loc_60DA` submit Nemesis descriptors before the title wait
(sonic3k.asm:7603-7647); `loc_62CC` dispatches the card and prepares the first head
before the next six-pattern VBlank service (sonic3k.asm:7769-7780).
`TestS3kFreshTitlePlcLoadBoundary` checks the real load with live and recording
drivers, ten queued HCZ descriptors before title dispatch, four card-owned KosM
archives, the 56-to-50-pattern service boundary, and two registry restores with
forward replay and unchanged job ordinals. The four cases are independently
old-red (three assertion failures) and corrected-green. The affected focused
run passes 149 cases, including all four mandatory S3K startup anchors, without
failures, errors or skips.

This qualifies the load boundary only. The full canonical chain still loses
production ownership in HCZ1 segment 11 at input 68801, load generation 9:
81,981 errors in the incomplete comparison, first row 1768 `y` expected `$0870`,
actual `$0871`. The strict alternate AIZ recording's trailing ring boundary and
remaining viewport, donor, character/team, outgoing-HCZ, lifecycle and presentation
products remain separate. Exact commands, source fingerprints and continuation
scope are in the [current frontier entry](../../../status/trace-frontier-log.md#2026-10-25--fresh-load-plc-order-qualifies-the-continuous-aiz-to-hcz-load-boundary).

## Alternate fresh-load counter boundary — 2026-10-25

The alternate AIZ recording does not yet qualify HCZ1's counter reset. Position
publication must retain the source bank, while a later post-terrain CPU-setup
edge publishes the selected destination bank before initial sprite dispatch. Native reset
occurs on physical row 26227, which the ordinary gameplay comparator omits;
its existing row-26179 failure cannot certify that tail. The
[bounded feasibility audit](../../plans/2026-10-25-audit-remediation.md#fresh-load-cpu-boundary-feasibility--2026-10-25)
records why current production owners and timing authority do not authenticate
that later edge, and the finite fresh-load continuation prerequisite. Rings
remain unresolved; runtime and tests are unchanged. Independent position/counter
rewind phases, selected nonzero/checkpoint destinations, eventual tail reset,
idempotence and initial dispatch once remain unqualified. No new engine run,
route/configuration breadth or full-level certification is claimed.


## Launcher and Chopper continuity repairs — 2026-10-25

Local candidate on pinned base`61be1910` repairs the hand's after-motion solid
phase and per-player retained standing/rewind bits, then the independently proven
Mega Chopper P1 lock and live logical input. The [exact causal and validation
record](../../audits/trace/2026-10-14-s3k-monkey-dude-sst.md#hcz-object-phase-repairs-and-remaining-continuity-gate--2026-10-25)
contains commands, physical case identities, fingerprints, diagnostic negatives
and queue/execution times.

| Obligation | Executed evidence and limit |
| --- | --- |
|OBJECT / ORACLE|Launcher15 controls, including four red-first phase controls; Chopper8, including P1/P2/simultaneous capture, mask/live-word/history and release. Continuous native rows1767–1770 and1863/1891–1893 match after repair.|
|REWIND|Registered launcher graph3 recreates/relinks parent/arm, restores clear/landed/held state and replays escape/automatic release. Registered Chopper object/player restore runs twice; fresh Chopper recreation is not newly covered.|
|ENTRY / LOAD|All four required S3K anchors (60 physical cases across five classes) and all three original-movie prefixes pass without skips; AIZ/HCZ standalone20,463/3,519 compared samples pass, subject to their advertised auxiliary-schema gaps.|
|ROUTE / LIFE|Returned segment11 remains incomplete:36366 differences, first3475 sidekick_routine`0C/02`,53lag. First actual P2 gravity difference3476 is the shared controlled-drowning dispatch blocker. The chain reaches70718/HCZ2 gen9, following P1 death7477; this is not HCZ completion.|

Combined focused validation is87/0F/0E/0S; companion replays5/0F/0E/0S and
final affected chain1/1F/0E/0S. The shared routine/CPU/death owner is outside this
object patch; no local release, comparator tolerance or fitted boss offset was
added to conceal it. Width/donor/character/team breadth, native pictures/audio,
whole-route rewind, physical input shake ingress and remaining encounter/lifecycle
obligations are inherited gaps, not certified products. The manual solid phase
itself has no viewport dependency; physical timing/route qualification here uses
only the recorded native Sonic+Tails product. Parent owns combined smoke and delivery.


HCZ review follow-up (2026-10-25): the existing launcher/Chopper regression
selection now includes real player-pass simultaneous Left/Right consumption
with restore/forward and a manager-level support transfer before the next grab,
also repeated after restore. The 28 affected review cases pass across the final
control and reused unchanged cases. These controls do not certify the still
incomplete continuous route; see the appended HCZ audit for measured limits.


## Primary drowning continuation — 2026-10-25

The shared drowning correction adds 16 independent native-owner controls:
P1 across S1/S2/S3K, P2 in S2/S3K, move-before-gravity, exactly 120 fixed-slot
passes, registered before/after transition restore and forward replay, controlled
wait preservation, carry release, full P2 death marker/manual respawn, and
successful/failed allocation RNG. The affected selection passes 178 physical
cases with zero failures/errors/skips, including all four S3K anchors.

Canonical coverage remains bounded: all three prefixes and standalone AIZ/HCZ
pass, but segment 11 has 31,207 differences, first row 3832 rings 104/94. P2
entry/death/despawn now match native; first P1 motion still differs at miniboss
row 5065. The source segment is the second HCZ1 stint (`hcz_2`); the unexpected
replacement destination at cursor 70718 is HCZ2, generation 9. This adds no HCZ2
route/viewport/donor/team or native-picture qualification. Exact source, commands,
fixture corrections, timing and limits are in the appended HCZ audit. The ring
owner is excluded and the source-proven miniboss loop-entry question is separate.


HCZ miniboss continuation (2026-10-25): next-pass loop entry now has two
independent old-red controls, registered before/pending/initialized recreation
and forward replay, and 91 passing local/anchor cases with no skips. The actual
chain contact at 5065 now matches; first P1 motion moves to the retained Act2
carrier at 6804, with source ownership replacement 71601. The chain remains
1/1F/0E/0S and the first comparison is excluded monitor/rings3832. This qualifies
the local boss entry, not HCZ2 or whole-route breadth; see the appended audit.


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

## TAS mechanism accuracy — 2026-10-26

The water-skim owner now retires after participants exit and the native P1-anchored range tail admits removal. Mixed-P2, range boundary, allocation reuse and restore-forward controls are bounded owner evidence. The full HCZ boss-overwrite/death route remains unexecuted. See the [repair record](../2026-10-26-tas-accuracy-repairs.md) for source identities, commands and limits.

## Custom damage flash phase — 2026-11-02

The custom palette owner now reads the 32-update hit counter before decrement,
matching the ROM palette-copy tail. It writes the final normal row before
collision re-admission. `TestMhzMinibossPaletteFlash` checks every palette row
and countdown value for AIZ1 and both HCZ bosses through the public update.
Existing route, donor/team/viewport and native pixel qualification gaps remain;
this local correction does not renew whole-act certification.

### Miniboss water-effect release (2026-11-02)

`sub_6A9B8` (sonic3k.asm:140281-140301) records native players below the
water effect independently of capture ownership. `loc_6A5FA`
(sonic3k.asm:139925-139930) releases them at vortex end but retains those
slots for `loc_6A636` (sonic3k.asm:139945-139952), whose deletion release
sets InAir again through `sub_6A996` (sonic3k.asm:140254-140259).
`TestHczMinibossWaterEffectCleanup` exercises non-captured players and a
cooldown capture/restore followed by landing and deletion. The existing
multi-sidekick tests cover extension-owner relinking and cleanup.

These are local release/rewind obligations. The HCZ slice and sibling traces
remain the route checks; inherited segment-start state differences, broader
character/donor/viewport coverage and the matrix's other gaps remain open.

## Signpost and base after results (2026-12-16)

In `s3k/runs/s3-knux-multibonus-ss/hcz_2`, the sign in slot 15 still
draws on row 4,848. Its base in 16 no longer draws. Both slots become
free on 4,849. `Obj_EndSignAfter` (sonic3k.asm:176340-176375) schedules
deletion before the grounded partner pose check. A withdrawn sign
cannot reveal another monitor. `TestS3kSignpostRetirement` checks both
pose paths, the last draw, restore, the world offset applied to both
objects and the falling floor in Death Egg.

On `67b53048a6` with the same Hydrocity handoff on both sides, 49
recorded exits across 11 zones had 42,804 sign position observations.
Before the change 3,159 were absent and 2,875 others had the wrong
coordinates. All positions and all 49 final sign and base dispatches now
match. For solo Tails in Sandopolis, 18,109 is a held row between
withdrawal on 18,108 and retirement on 18,110. The pair started in
the recorded slots in 42 exits on both builds. The seven inherited
allocation differences cover Angel Island, IceCap, four Launch Base
exits and one Lava Reef exit. They are outside this retirement check.

The two segment sweeps each compared 1,227,583 of 1,235,623 planned
rows. Each standalone AIZ-to-HCZ check stopped at the same pending
submission assertion on 20,792. Use `TestS3kAizTraceReplay#replayMatchesTrace`
for that inlet and its four pending submissions. It passes on the
combined follow-up. Other viewport and roster gaps remain open.

## Water-wall lifetime and spray admission

`TestHCZWaterWallObjectInstance` dispatches both Hydrocity wall subtypes
through the S3K object manager. It covers the inclusive coarse-X fringe,
draw-tail deletion, placement readmission, the previous render bit, the
cleanup underflow and enemy-art submission, and forward spray slots and RNG
through object recreation. `Sprite_OnScreen_Test` and
`Delete_Sprite_If_Not_In_Range` clear the placement bit before deletion
(sonic3k.asm:37302-37318,37341-37357). The vertical fall callback can also
clear it while its cleanup slot stays live (sonic3k.asm:65327-65351).

The dispatch fixture uses Sonic. It checks the unsigned coarse boundary at
320 px and the horizontal wall's survival at 528 px, including admission of
the first HCZ1 placement at X=$0A00 when the camera reaches X=$0780. Other
viewport, donor and team combinations and whole-route native pixel parity
remain outside this coverage.

`TestHCZWaterWallChildren` drives both bursts through the manager. All
14 cases failed on `d39dffefeb`. They now check the descending animation
frames, drag with retained fractions, the previous draw at the right
edge, all four surface scripts and the separate irregular splash script.
The tests repeat slot retirement after recreation. A bubble draws on the
crossing and retires on its next pass. The splash draws 18 times and
retires on dispatch 19.

The horizontal wall submits mute then stop. The vertical one submits stop
then mute. Both pairs reach the sound command timeline once when the queue
starts empty. The [cleanup audio audit](../../../status/s3k-known-bugs.md#hcz-geyser-child-lifetimes-and-cleanup-sound-commands)
tracks competing requests in the same update.

## Intro spring animation handoff (2026-12-03)

HCZ1's entry routine writes the falling animation once. The upward spring's
`sub_22F98` sets the airborne state and `loc_22FE0` writes Walk and the flip
for subtype bit 0 (sonic3k.asm:8164-8190,47759-47794). The spring runs after
the player's animation pass, so the launch row retains the previous mapping.
The next player dispatch animates the new pose.

`TestS3kHcz1IntroState.springLaunchSupersedesTheIntroAnimationWhileStillAirborne`
exercises the spring contact under the live intro. It checks the launch's Walk
write and the next airborne player update. The existing tests still check
startup, falling pose persistence and ordinary terrain landing. The solo-Tails
campaign exercises the native spring placement before the usual terrain landing.
The other configuration and native-pixel obligations in this matrix remain open.
## Miniboss water column and bonus star order (2026-12-16)

In Act 1 the camera trigger creates a separate water column. The column
takes the next free slot after the boss before the post creates its orbit.
Folding the water into the boss left a slot free. A second bonus star then
ran on the wrong pass and was one pixel out on its first update.

`Obj_HCZMiniboss` (sonic3k.asm:139294-139304) calls
`CreateChild1_Normal` (sonic3k.asm:177015-177022) with
`ChildObjDat_6AD6E` (sonic3k.asm:140727-140730).
`loc_6A636` (sonic3k.asm:139945-139952) reaches
`Go_Delete_Sprite_2` (sonic3k.asm:179237-179240) on sign handoff.
A reservation released with the parent failed the handoff check.
The child must survive until its next dispatch. In the Tails return,
slot 15 stays occupied through row 1,941 and is free on 1,942.
All 1,943 observations of slot presence matched.

`TestHczMinibossWaterChild` checks the actual trigger, allocation failure,
post order and restored handoff. On `d39dffefeb` the test room admitted the
four stars at 6, 7, 9 and 10. With the column the slots are 7, 9, 10 and 11.
Run `python3 tools/testing/maven_queue.py -Dmse=off -Dtest=TestHczMinibossWaterChild test`.

| Act 1 segment | Inclusive rows | Incorrect star positions before | After | Bonus entry in continuous play |
| --- | --- | --- | --- | --- |
| Solo Tails `hcz_2` | 1,332–1,480 | 134 of 596 | 0 | Input 54,223, slots 13, 18, 22, 23 |
| Knuckles `hcz_3` | 304–568 | 250 of 1,060 | 0 | Input 63,700, slots 15, 19, 22, 23 |

These names denote sections of the recordings. All three standalone
movement comparisons (1,483, 572 and 6,692 rows) already passed. Counting
the stars by birth order exposed the difference. Absolute slots require
the full predecessor history. Tails had defeated a Buggernaut and a
Blastoid, and Knuckles a Blastoid. Standalone carried state omits those
entries. The comparison did not import object slots or movement.

With the final bonus-star update from `e5f111517d` applied separately,
both continuous prefixes agreed through the entry itself, 600 of 600
and 1,064 of 1,064 slot and coordinate samples. The boss still owns
water movement and drawing. Rocket engines, exhaust, later debris and
splash slots need separate work. The observations concern these two
histories, without a claim about other widths or teams.

## Falling signpost terrain rebound

After gravity and movement, `EndSign_CheckWall` tests the camera
edge and then terrain on the side the signpost is moving toward
(sonic3k.asm:176507-176533). A hit reverses X velocity and retains
the position and its fraction.

`TestS3kSignpostInstance#fallingSignpostReflectsFromTerrainBeforeTheCameraEdge`
checks both travel directions inside the camera bounds. The
[paired Knuckles HCZ4 replay](../../../status/trace-frontier-log.md#2026-12-03--falling-signpost-terrain-rebound-in-hydrocity)
checks the later landing and results timing. Sonic+Tails HCZ2 retains
its existing complete gate. Wider route, donor, roster, viewport and
rewind-configuration obligations remain open.

## Release route checks (2026-12-16)

The [local release pilot](../../../project/release-publishing.md#local-exact-candidate-rom-qualification)
starts native Sonic and Tails in Act 1. It checks ten live rewind
windows, outgoing reload and arena admission at the five menu widths
320, 352, 400, 528 and 800. The opening recording gives way to live
controller inputs. At 528 and 800 a ringless approach can meet a Blastoid
shot earlier on the lower bridge. The controller jumps over it. The game
receives the usual directional and jump buttons. The check at each width
ends at arena admission. Only the 320 route continues to the reload.
Borrowed characters and continuous Angel Island entry remain separate.

At `3cb4bec48b`, ten checks stopped during the ascent. On the 320-wide
route Sonic jumped as soon as he caught the upper belt, fell below the
spring ledge and drowned. A direct retry that steered back towards the
lower spring left him jumping between belts.

The rightward belt ends at its second subtype `$0E` placement.
HCZConveyor_BoundsData (sonic3k.asm:66332-66348) gives the same
right edge. Holding Right carries Sonic along it.
HCZConveyorBelt_ApplyMovement (sonic3k.asm:66455-66470) checks
for a fresh jump press before moving Sonic along the belt.
The controller now rides to the last tile before pressing Jump.
I checked the Act 2 handoff at 320 and the arena lock at 800 with
ordinary inputs. This changes only the test controller. The rewind
windows, width list and reload checks are unchanged.

## Rocket slots at defeat (2026-12-17)

`HCZMinibossLoop_Init` (sonic3k.asm:139384-139398) creates the four rockets
and engine in `Child1_HCZMiniboss_RocketsEngine` order
(sonic3k.asm:140715-140726). Each rocket then creates its own exhaust.
In the team `hcz_2` recording the rockets occupy slots 11–14, the engine
15 and the exhausts 16–19. At 5,614 the rockets become moving debris
while the other five parts select deletion. Those five slots are free at
5,615. The rockets still occupy their slots at 5,678 when the music fade
and results controller take 16 and 17. The controller needs room after
its own slot for the carriers and transition bubbles.

`TestHczMinibossPartSlots` checks the order with a real object manager,
stops at the first failed allocation, checks the lower pair's initial
wait, and rewinds through firing. The engine's fire-shield contact and
the four exhaust entries use the low bit of the interrupt count.
With the S3K ROM, two additional cases follow the debris, explosion
controller and sign through destructive rewind. The miniature arena
checks relative slots. The recording remains the reference for the
actual slot numbers and downstream bubble draws.
