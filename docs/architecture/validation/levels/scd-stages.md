# Sonic CD stages

## Japanese and European releases

The [regional media checks](../2026-11-18-sonic-cd-regional-media.md) decode
all 70 stage programs, their player and object art and the three attract
programs from each disc. The launch test moves the player in Palmtree
Panic act 1, calls the act-clear routine and checks entry to act 2. It
also plays the three ordinary demos to their return to the title.

On 1 January 2027 I ran the 358 stage and transition cases on each retail CHD in 0.9.
The earlier regional checks also covered the European CUE/BIN set.
`TestCdStageOpeningRewind` checks movement, a jump, an airborne restore
and repeated inputs on all 70
stages at five aspect ratios (350 cases). `TestCdGeneratorCampaign`
exercises both Palmtree Panic Past generators and the Good Future boss route.
`TestCdStageLoadRewind` checks the live rewind limit on arrival from
another act or time period and the giant ring branches. Those two
tests add four cases each.

`TestQqzBackgroundSwap` checks when the stage changes its background
while the camera moves. The USA recordings below still apply only to the
USA release. Entry and restore checks leave full regional routes open.

## Which results can I repeat on develop?

The [installed recordings](../trace/2026-12-14-five-game-trace-validation.md)
include two standalone stages, R11A and R51A. `TestSonicCdStageTraceReplay`
plays those two. `TestSonicCdRunChain` checks the members of the recorded
runs. Together they cover 34 recordings. Of those, 23 are stage recordings
covering **11 distinct programs**. A stage can occur several times, including
R11A as the first attract demo. The remaining recordings cover two special
stages, their two results sequences and seven title sequences. The optional Quartz Quadrant
controls write their reports outside the fleet.

The [matrix](#matrix) also records earlier work with local movies. Many
named tests, including `TestSonicCdFixtureFrontier` and `TestTtzBossNative`,
belong to the [11 December test tree](https://github.com/OpenGGF/OpenGGF/tree/4dc3f63510f0da12ad378ca7bce9f3da56049809/src/test/java/com/openggf/game/soniccd).
The [suite reduction](https://github.com/OpenGGF/OpenGGF/commit/60fa8b63b3e6a63d2f64c25073fa01950a59c48b)
removed them. A green cell records what was checked at the time.
It does not guarantee a repeat on each build.

The Quartz Quadrant continuation also exercises restored ring groups.
The restored object keeps its original placement index, including the
first ring in each group. `TestRingManagerRewindSnapshot` checks three
overlapping placements on a new ring manager. The ordinary disc tests
still compare movement and collection through the stage boundary.

## Stage openings at five widths

`TestCdStageOpeningRewind` boots all 70 stage programs from the USA
disc at 320, 352, 400, 528 and 800 pixels. It checks the stage and
camera width before moving Sonic. It waits for control and ground
contact, runs right for 24 updates, holds right and jump for eight,
then captures the airborne state. After restoring it, the next 96
updates must reproduce the player’s position and subpixels, velocity,
contact, animation, rings, camera and level clock at the same width.
All 350 cases passed on 17 December.

Run it with the USA disc available to the test wrapper.

```bash
python3 tools/testing/maven_queue.py -Dmse=off -Pexhaustive-audit -Dtest=TestCdStageOpeningRewind test
```

This checks repeatability within one width. It leaves native motion,
objects encountered later in a stage, deaths, checkpoints, warps and
full routes at wider settings to separate checks.

## Motion eligibility maintenance (2026-11-16)

Sonic CD ordinary levels now opt into the shared live interpolation pipeline.
All seven provider handlers supply immutable projection phases. Native camera
arithmetic selects bands on private scratch composition while cloud, water,
light and swap clocks remain frozen; native scroll-lock/dead gates capture a
held background. `TestCdMotionContinuity` checks positive provider/profile
eligibility and a capability-negative control, plus PPZ native pan/rebuild rules.

`TestCdLiveMotionPixels` boots the user-supplied USA disc for every zone's Act 1
Present stage. It checks actual midpoint pixels, complete background motion
pairing and amounts, repeated drawings, exact pictures after blending, native
scroll state/player/frame isolation and frozen scroll-lock capture after release.
Per-zone phase tests cover the stage/program variants, immutable dependencies,
water/ramp/band arithmetic and 448-row sampling. The combined initial check runs
54 tests without skips. No new native-reference, cold-route or time-travel frontier
is certified. Rendered pixels for other periods/acts, exhaustive wraps, swap edges,
and complete within-stage rewind histories remain obligations. Load and time-travel
rewind histories also remain open beyond the tested R11A → R11D time warp and
R11A → R12A act clear. The motion checks supersede the earlier test that pinned
CD's profile exclusion.

Game `scd`, all seven zones, Sonic only. A partial matrix under the
[zone and act testing standard](../../../guide/contributing/level-test-standard.md):
it records which stages a native recording certifies and how far. It is not a
completion certificate. Loading a stage is not certification; all 70 load.

**Measured at integration `6c5c0e2764`** (2026-11-13) and unchanged, stage by
stage, at `45463c80bd` with every lane merged. The per-stage cells
below and the totals in the re-host plan's
[progress measure](../../plans/2026-11-12-sonic-cd-rehost.md#progress-measure)
are the only places these numbers live; update both together when a frontier
moves. The native recordings are user-local (BizHawk 2.11, USA disc) and never
committed; every test below skips without them.

## Rewinding moving supports and hazards

Run these tests with the USA disc. Each restore replaces the objects.
The checks compare the next updates with uninterrupted play.

| Stage | What the test exercises | Test |
| --- | --- | --- |
| R12A, R42A | At 320 pixels with Sonic, restore during the horizontal door's opening script and after the big door splits. Compare the closing turn and each copied panel's slot, position and lifetime. Both checks position Sonic near a placed door. The big door uses a direct switch flag. | `TestCdDoorRewind` |
| R11B | A missile before it moves and in flight. A collapsing platform before and after the supporting piece starts to fall. | `TestPpzDynamicRewind` |
| R31B | Contact on either flipper, launch, swing, walk-off and a second landing. A sliding block with spikes or a sideways spring. | `TestCczFlipperRewind`, `TestCczHiddenBlockRewind` |
| R31A, R31B | A flame lifts and launches its rider. Two fireballs travel in opposite directions and burn out. A timed bomb can hurt the player, and dust falls and expires. | `TestCczFireShooterRewind`, `TestCczTentouGaRewind` |
| R31B, R32A, R51A | Stationary and moving spring blocks, repeat launches and two springs with different offsets on one platform. | `TestCdAttachedSpringRewind` |
| R71A | Jumping spike balls and a booster's falling pieces, including the active damage window. | `TestSszDynamicObjectRewind` |

The R51A check starts before control returns to the player. Restoring
the object list during stage entry used to drop both springs. A player
could reach that platform with no springs even without using rewind.
These checks leave whole-act rewind, other periods and the other
platform layouts open.

## Palmtree Panic boulder obligation (2026-11-15)

`TestPpzBoulderArt` checks the first section's 19 boulder tiles against the
independently decoded asset hash for all ten R1 payloads. It needs only the
USA disc, not native recordings. `TestCdObjectRegistryStageScope` checks the
zone's boulder factory and name; common-object and PPZ solid tests cover the
retained solid routine. The [development ledger](../../../changelog/v0.8-prerelease-detailed.md#2026-11-15-palmtree-panic-boulder-art)
records the original failures and loading correction. This bounded art check
does not advance the route matrix; section-transition screenshots, broader
viewport coverage and inherited rewind/lifecycle gaps remain unassessed.

## Palmtree Panic giant-ring entry (2026-12-01)

Two local cold-launch movies compare R11A through its giant-ring camera lock
and admit the special program at its native BK2 row. The trace evidence
records the contact row, altered-camera control and both fixture censuses.
Special-stage fade pacing, the return to the next act, and giant-ring rewind
remain open for these movies.
[Trace frontier](../../../status/trace-frontier-log.md#2026-12-01---sonic-cd-giant-ring-camera-lock)

## Fixed-period hosted acts

In Palmtree Panic 1 Present, `TestHostedPlayerBoost` drives through a
placed time post under power and checks that no warp starts. It also
checks the giant ring with special stages disabled, both timed charges
and the absence of a campaign save after backup RAM opens.
`TestTractorFactorExample` drives the disc-only mod through the tally
and into Palmtree Panic 2 Present. This covers one route, leaving the
other periods and rounds to their own playthroughs.

## Time Attack object rules

`TestCdTimeAttackObjects` loads the USA disc for R11A and R31A, both with
the IPX Time Attack selection and with the flag clear. It checks a placed
time post, the reserved HUD icon, the 1-Up monitor, the special-stage ring,
and the two Amy routines and intro spikes. It also checks when all seven
Time Stones can force a good future. `TestCdTimeAttackFlow` covers entry from
the title and restores the running mode through the existing rewind adapter.
These checks cover the object rules in the two tested stage files.
See [campaign Amy coverage](#palmtree-panic-campaign-amy-rose-hosted)
for the R11A interaction and its recording gap.

## Playtest follow-up (2026-11-15)

The [bounded validation record](../2026-11-15-sonic-cd-playtest-fixes.md)
covers flower progression, diagonal springs, monitor item mappings, stage-local
object names, PPZ row sampling, results digits, audio balance and hosted-game
suspension. OBJECT/PRESENT gain focused object/art evidence; CAMERA/PRESENT
gain disc-backed row sampling and ten-variant PPZ scroll checks; LIFE gains
suspension/settings checks. Rendered results digits and same-live-instance restore passed. Composed
validation and matched-baseline attribution are complete; the broad smoke
verdict remains FAILED with input/skip gaps. End-to-end rewind and the user's
manual checklist remain pending. These working-tree
checks do not requalify the historical stage cells or close inherited width,
whole-route, native-picture or lifecycle gaps.

## Stage keys

A stage is its program name `R<zone><act><period>`: zone 1 Palmtree Panic,
3 Collision Chaos, 4 Tidal Tempest, 5 Quartz Quadrant, 6 Wacky Workbench,
7 Stardust Speedway, 8 Metallic Madness; period A Present, B Past, C Good
Future, D Bad Future. Engine zone is the `CdZone` ordinal and the act index is
0-3 for act 1 A-D, 4-7 for act 2 A-D, 8-9 for act 3 C-D (`SonicCdZoneRegistry`).
Entry is the stage-select secret's route; time travel is a level transition
between periods of one act (`CdWarpTransition`).

## Evidence kinds

| Kind | Check | What it certifies |
| --- | --- | --- |
| Route | `TestSonicCdFixtureFrontier` with `-Dsoniccd.fixtures.root=<native root>/rehost-long`: a cold power-on movie from stage start to the signpost, replayed row by row | Player, camera and compared fields equal native to the route's end. The ring counter is not a frontier field |
| Act end | `TestSonicCdActEndNative`: the same routes over the signpost, results and level exit | `asserted`: every channel equal to native over the end window |
| Fixture | `TestSonicCdFixtureFrontier` on `rehost-fixtures`: 60 idle frames, then Right with a jump every 60 frames, about 14 seconds | The stage's opening seconds only |
| Boss | `Test<Zone>BossNative` over native fights | Player, camera and every boss slot against native RAM |
| Picture | zone and object picture tests | Pixels against native screenshots at named rows; masks and pairing rules per test |

## Matrix

Route column: rows equal before the first divergence / route rows, or
**green** when equal to the end. Fixture column: **green**, or the first
diverging row and the frontier test's cause label (a guess, not a diagnosis).

| Stage | Route | Act end | Fixture | Notes |
| --- | --- | --- | --- | --- |
| R11A | **green** 4,220 | asserted | green | K2 trace green on all 1,411 rows |
| R11B | **green** 3,171 | asserted | green | |
| R11C | **green** 5,790 | asserted | **green** 829 | The short fixture matches through slope fall-off at row 677 |
| R11D | none | none | green | |
| R12A | **green** 4,244 | asserted | green | |
| R12B, R12C, R12D | none | none | green | |
| R13C, R13D | boss movies | boss | green | Both fights green to the stage exit; act end loads R31A |
| R31A | **green** 5,290 | asserted | green | |
| R31B | **green** 8,241 | asserted | green | |
| R31C | **green** 6,995 | asserted | green | |
| R31D | none | none | green | |
| R32A | **green** 6,682 | asserted | green | |
| R32B, R32C, R32D | none | none | green | |
| R33C, R33D | boss movies | boss | green | Both fights equal native on every row to the stage exit |
| R41A | **green** 5,449 | asserted | green | |
| R41B | **green** 4,721 | asserted | green | |
| R41C | **green** 6,013 | asserted | green | |
| R41D | none | none | green | |
| R42A | **green** 6,411 | asserted | green | All three break-pole grips, underwater `$37` damage, hurt recovery and signpost match. Results exit on row 6411 and load R43D |
| R42B, R42C, R42D | none | none | green | |
| R43C, R43D | boss movies | boss | green | Both chase and fight recordings passed. The [fight comparisons](#tidal-tempest-fights) reached the end of both movies, including defeat and escape. |
| R51A | **green** 4,756 | asserted | green | |
| R51B | **green** 5,494 | asserted | **green** 569 | The conveyor switches to its warp step on the trigger frame |
| R51C | **green** 7,151 | asserted | green | |
| R51D | none | none | green | |
| R52A | **green** 4,772 | asserted | green | |
| R52B, R52C, R52D | none | none | green | |
| R53C, R53D | boss movies | boss | green | Both fights green past the capsule to the stage exit; act end reaches R61A |
| R61A | **green** 4,892 | asserted | green | |
| R61B | **green** 5,449 | asserted | green | The full-act recording observes both projector animals entering at row 2749 and leaving at row 3209. The route passes above their sprites. |
| R61C | **green** 6,767 | asserted | green | The short fixture observes the flying animal placed at `($0488,$04D0)`. Its on-screen region matches native at rows 631 and 647 at 3 bits per color channel. |
| R61D | none | none | green | |
| R62A | **green** 4,787 | asserted | green | |
| R62B, R62C, R62D | none | none | green | |
| R63C, R63D | boss movies | boss | green | Complete fights by real play: defeat, escape, capsule, results and the next stage equal native. Both defeat fades have per-V-INT palette comparisons. |
| R71A | **green** 3,977 | asserted | green | |
| R71B | **green** 4,918 | asserted | green | |
| R71C | **green** 6,096 | asserted | green | |
| R71D | none | none | green | |
| R72A | **green** 4,399 | asserted | green | |
| R72B, R72C, R72D | none | none | green | |
| R73C, R73D | boss movies | boss | green | Both race wins equal native on every row; ten movies with zero slot mismatches |
| R81A | **green** 4,736 | asserted | green | |
| R81B | **green** 3,991 | native tail, engine player and camera | green | The separate 5,396-row act-end recording reaches the signpost, tally, and R82A exit state. Engine player and camera match through the last trace row. |
| R81C | **green** 4,524 | none | green | A separate 4,694-row attempt reaches `($1AD5,$042E)` before stalling against terrain. |
| R81D | none | none | green | |
| R82A | **green** 5,697 | none | green | A separate 6,958-row attempt takes Mini Sonic through the lower passage and reaches `($1D9C,$0168)`, below the exit lane. |
| R82B, R82C, R82D | none | none | green | |
| R83C, R83D | boss movies | partial | green | Both fights are recorded through defeat, escape, Amy, and the stage-select return to title. `TestMmzPlayerMovies` matches player and camera through rows 6965 and 5576, respectively. Boss slots and the stage exit lack native assertions. |

Totals at `6c5c0e2764` and `45463c80bd`: routes 146,390 of 149,633 rows (97.8%; 26 of 28 to
their end); fixtures 56,879 of 57,049 rows (68 of 70). Later focused
reruns closed the R82A and R42A routes and the R11C and R51B short
fixtures. The historical totals count the diverging row as compared.
The cells above give the matched prefix length. In the act-end column
`none` means the route has no end-of-act assertion: it is not in
`TestSonicCdActEndNative`'s set, either
because it does not reach the goal or because no assertion was written. All 25
routes in that set are asserted after the R42A rerun. R81B has a separate
native act-end assertion and a full player and camera comparison described below. The
per-stage tables behind these numbers are local measurement output.

## First-divergence recheck (2026-11-18)

All four recordings reproduced their original divergence in the following
USA disc checks. Each selection used one focused fixture test with zero skips.

- Full routes on `95cac51440`, using `TestSonicCdFixtureFrontier` with
  `soniccd.fixtures.root=<native root>/rehost-long` and
  `soniccd.fixture.payloads=R42A,R82A`.
- Short fixtures on `9008241e6f`, using the same test with
  `soniccd.fixtures.root=<native root>/rehost-fixtures` and
  `soniccd.fixture.payloads=R11C,R51B`.

The R42A replay first differs when object `$05` at `x=$1590` changes from
routine 2 to 4. `ObjectIndex` (scddisasm/src/r4/object_index_2a.asm:3-8) resolves it to
the break pole.
`BreakPoleObject_0_Routine2` (scddisasm/src/objects/r4/break_pole.asm:27-52)
sets Sonic's x to the pole's x plus `$18`
on entry from the left and selects animation `$11`. The native row shows
`x=$15A8` and animation `$11`. The engine stays at `x=$158D` and animation
`$0F`. Both underwater flags are set. The frontier tool's Water label came
from the existing underwater bit.

The break-pole follow-up matched R42A through row 4403, including the grips at
4286 and 4329 and the releases at 4301 and 4384. Row 4404 is the new first
divergence. Native takes underwater hurt and spills rings near the `$37` spike
ball at `($1690,$0750)`. R41A, R41B and R41C still match to their recorded
ends. `TestSonicCdPlayerMovies` pins the matched R42A prefix. `TestTtzObjects`
checks either approach, both climb limits, the two timers, input-edge release,
death and replacement cleanup, unload, ownership through rewind recreation, and
the two disc-backed mapping frames.

The stationary spike ball follow-up matches R42A through row 4493, including the
underwater hit at row 4404. The first difference is X on the row 4494 recovery
from routine `$04` to `$02` (native `$162F`, engine `$162E`). The third grip
at row 4666 is outside the matched prefix. `TestTtzObjects` checks clearance
before contact, underwater knockback, ring spill, recreation and repeat contact
after rewind, and the disc mapping and nontransparent PLC tiles in R42A, R42C
and R42D. R42C/D still have fixture and focused evidence only. See the
[trace frontier log](../../../status/trace-frontier-log.md#2026-11-18--sonic-cd-tidal-tempest-stationary-spike-ball).

The hurt-input follow-up uses the logical pad word from the last normal
player pass while the hurt routine lands. On row 4494 the raw pad is
neutral, and the post-scroll current reads the retained Right bit. Player X
now matches at `$162F`; camera X remains `$158E`. The strict long-route
test originally reached row 5678, including the third grip at row 4666, before
a Time Stars lookup interrupted the next row. With the catalogue correction,
the strict movie matches all 6,411 rows. The separate act-end assertion
matches 748 rows around the signpost and results, then requests R43D on the
native exit row 6411. See the
[trace frontier log](../../../status/trace-frontier-log.md#2026-11-18--sonic-cd-logical-input-on-hurt-recovery).

In R82A, routing the right twin-walker platform's top-solid check to that
platform fixed the horizontal speed loss at row 4577. The next stop at row
5029 came from an invisible block cutting short Sonic's upward movement.
The native routine lets him pass through the underside. With both fixes,
R82A matches every one of its 5,697 recorded rows. The same selection kept
R81A, R81B and R81C green. The source notes and commands are in the
[trace frontier log](../../../status/trace-frontier-log.md#2026-11-18--sonic-cd-twin-walker-top-solid-receiver).

## Palmtree Panic slope fall-off recheck (2026-11-18)

The R11C short fixture first differed at row 677 in the animation ID and
mapping frame. The frontier label inferred object support from the retained
standing-slot byte `$2D`. The native On Object bit was clear and Air was set
on that row. Ground Right had selected Walk before the slope fall-off
locked movement. Publishing the admitted pose before the new lock brings
the short fixture to 829/829 rows and retains 5,790/5,790 on the long route.
See the [row evidence and commands](../../../status/trace-frontier-log.md#2026-11-18--sonic-cd-r11c-slope-fall-off-pose).

## Quartz Quadrant and Wacky Workbench riders

In R51A, `TestQqzBridgeRestore` restores a sinking bridge three times
and compares 24 walking updates each time. Sonic stands on the bridge
controller. The individual logs keep their own slots and heights.
`TestQqzPlatformFamilyRestore` checks the swing and the two moving
platform families in R52A and R52C. Only the head checks the camera
range. Other platforms keep checking their parent slot after restore.
`TestQqzFallingBlockRestore` checks
the separated pieces through the apex.

`TestWwzDynamicRewind` checks a rider on a moving snake block, the
piston sides and the individual seesaw pad. The player must remain on
the same pad after rebuilding. Other cases follow a diving enemy and
its missile, the electric beams, the bagworm's silk and spikes, and the
freezer through release and damage. These are selected R61A, R61B and
R62B interactions. They leave other periods and viewport widths open.

## Quartz Quadrant conveyor recheck (2026-11-18)

The R51B short fixture first differed at row 549, when Sonic triggered the
warp out of the Past. The conveyor selects its block list from the live period
and its speed from the period and warp flag. The trigger changes both values
before the conveyor runs in the same player update. Sonic's x velocity stays
at `$0616` while the conveyor's step changes from half a pixel to two pixels.
The short fixture now matches through all 569 recorded rows, including the 20
rows that differed on the baseline. R51A, R51C, R52A and R52B also match through
their short recordings. The R51A, R51B, R51C and R52A long routes match through
their recorded ends. These comparisons use the existing frontier fields and
recordings. See the [trace frontier log](../../../status/trace-frontier-log.md#2026-11-18--sonic-cd-quartz-quadrant-conveyor-at-warp-trigger).

## Palmtree Panic time-stop monitor

The USA disc places subtype 5 at `$0BF0,$0350` in R13C and R13D
(`StageObjects`, r1/stage_object_maps_3.asm:65-68). The item writes 300
(`ObjMonitorItem_Main`, Level/_Objects/Monitor and Time Post/Main.asm:593-611).
Native R13C captures at completed level frames 98–456 retained 300 and
the same palette step and timer. The matching unbroken control continued
cycling. `LevelStart` clears the word with the flower buffer
(Level/Main.asm:178-184), including death reentry (Level_MainLoop,
Level/Main.asm:401-408) and loading a warp destination.

`TestSonicCdCommonObjects#placedTimeStopMonitorFreezesTheStageUntilRestart`
drives Sonic into the disc placement in R13C and checks palette and ring
mapping frames across 401 subsequent level frames, rewind, and a death
reload. The ring witness uses an added slot because this part of the layout
has no rings. The native probe staged a monitor break and sampled palette
state. The ring witness and alternate future lack a native comparison.

## After a wall breaks or a floor falls

Use the USA disc for `TestCdBreakablePartsRewind`. Break a plant and
a wall in R11A, a large wall and a section of floor in R51A, and glass
in R31A. Each case restores three times, including a capture made after
the first restore. The comparison follows each piece in its original
slot for 40 updates. A piece has to remain a fragment after a rebuild.
Glass also has to advance from the captured frame of its animation.

The test exercises the moving fragments. Passage through all five
stage sections and alternative viewport widths remain separate checks.

## Standard obligations

| Obligation | State | Gap |
| --- | --- | --- |
| ENTRY | All 70 stages load from the disc (`TestCdStageLoaderAllPayloads`); three fixtures enter through the retail title and stage-select route (`TestCdRetailRouteReplay`); the master title lists Sonic CD and `TestSonicCdPlayerLaunch` starts a new game from it and equals native on 806 compared rows of R11A | Ordinary attract entries R11A, R43C and R82A have idle-title coverage in `TestCdStageDemos`. Intro-skip remains open. |
| OBJECT | Per-zone object tests and slot-exact appearance windows. `TestTtzObjects#timeStarsAnimateAndRetireInR42a` exercises all four active time-warp stars on the authenticated USA disc from a direct post-touch setup | Many objects have no native picture; layout entries without a saved-state bit respawn while live (R41C); ring collection order (R51A) |
| EVENT, CAMERA | Level events, boss arenas and scroll locks hosted; routes cover them where they pass | Wide-view triggers unchecked |
| BOSS | Native fights for seven bosses. The original Tidal Tempest limits were removed in [#430](https://github.com/OpenGGF/OpenGGF/pull/430). | Metallic Madness boss slots and campaign exit still need native assertions. |
| LIFE | Deaths, game over and checkpoints run through the program flow (`TestCdGameFlowNative`, six native runs set up with RAM pokes); the idle timer and give-up equal native on an 11,490-row movie; saves persist across runs, and RAM DATA resets the Sonic CD record through the title menu (`TestCdDurableSaves`) | Checkpoint respawn after time travel unverified |
| LOAD | Act clear to the next stage, warp to another period, giant ring to the special stage and back; state a stage change leaves behind is cleared as native does (`TestSonicCdStageChangeIsolation`); stage-load and video-read timing in normal play is estimated from emulator measurements (`gameplay.loadTimeSimulation`) | Carry into a native warp destination unverified; the checkpoint and warp entries are single samples. The load key uses the list the stage program queues ([known discrepancy](../../../status/known-discrepancies.md#sonic-cd-hardware-timings-not-modelled)) |
| REWIND | [All stage openings at five widths](#stage-openings-at-five-widths). Boss rewind tests for six zones, rings, zone signals, the Stardust Speedway lamp, the Collision Chaos drain. `TestCdStageLoadRewind` verifies that held rewind stops at the destination floor after R11A → R11D (time warp) and R11A → R12A (act clear) on the USA disc. See the [stage-load rewind policy](../../../status/known-discrepancies.md#sonic-cd-stage-load-live-rewind). | Within-stage rewind across complete routes and the other load edges remain unassessed. |
| PRESENT | Zone pictures per the presentation lanes (most early and end shots equal native); `TestCczBackgroundPicture` also compares the Act 1 Past and Good Future foreground below Y `$5C0` against native frames; `TestCdTitlePicture` | Uncertified shots listed in each zone test; widths other than 320 draw but have no native reference |
| ROUTE | 28 full-act routes as above | Act 1 Bad Future and act 2 Past and futures: fixtures only; no complete-run recording |
| ORACLE | Constants and branches cite `docs/scddisasm`; trace rows comparison-only | Lag-frame CPU timing not modelled ([known discrepancy](../../../status/known-discrepancies.md#sonic-cd-hardware-timings-not-modelled)) |

The USA idle rotation reads 23 controller samples before R11A's first
level iteration and 42 before each of R43C and R82A. The latter two
omit the title card. All three return after sample 2,048. That leaves
2,025, 2,006 and 2,006 level iterations respectively.

- **R11A.** Held Right previously moved Sonic on iteration 2.
  [#423](https://github.com/OpenGGF/OpenGGF/pull/423) applied the control lock at load.
  The disc test held Right and Jump. Right first moved Sonic on
  iteration 148 and Jump needed a fresh press. In the installed
  `attract-demo/002-DEMO11A` replay on `4a6ca7f965`, the level counter
  and rings agreed on all 2,025 completed updates. Of 2,086 recorded
  rows, 61 fall inside those updates. The interrupt counter differed on
  51 completed updates.
- **R43C.** The original comparison matched all 2,006 level iterations.
- **R82A.** The laser used to hurt Sonic on iteration 126. The disc
  fired on 121 and hit on 128. [#424](https://github.com/OpenGGF/OpenGGF/pull/424)
  corrected the vertical contact calculation. Its test checked the hit,
  beam retirement on 148 and next shot on 151. [#659](https://github.com/OpenGGF/OpenGGF/pull/659)
  also fixed a failed rewind of Bigbom's body in this demo. These checks
  cover specific events. A comparison of the whole demo remains open.

The native recordings cover Sonic alone. See [cartridge donor hosting](#cartridge-donor-hosting-2026-11-16)
for the separate character and team checks. Widths 400, 528 and 800 draw full pictures in
the capture tools but have no native reference; the other presets are unchecked.

## Stardust Speedway fireflies and race sparks

In R72A, `TestSszHotaruRewind` captures the firefly pair through patrol,
spark creation and retirement. Restores during patrol and while the spark is
live check slot identity, position, routine and collision. The parent used to
retain a link to a firefly after it left the level, breaking the next capture.

`TestSszSparkDispatch` checks the different uses of the same object number.
In acts 1 and 2 a booster can emit a visible spark. Act 3 still allocates the
slot and clears it on dispatch. Keeping a live spark during the race changes
which object runs first. The test checks object order across the stage
programs. It does not exercise all race outcomes or verify their pictures.

## Sound Test Special Stage 8

`TestCdSoundTestStageEntry` enters via the USA disc's title and Sound Test.
The completion case sets the UFO count to zero and empties the six UFO slots
after entry. The production stage session then detects completion and runs
its exit fade. The test checks the acknowledgement at 320 and 400 pixels,
the ending and title cues, held versus fresh confirmation, and unchanged
backup RAM and campaign progress. A separate case checks Start abort.
Both local native recordings end with six UFOs remaining. A natural clear
and parity for the original `SPEEND.MMD` credits presentation remain open.

## When animated tiles control movement and damage

In R32A the opposed drums at X $1938 read the same timer before the
animation update. They move eight pixels in opposite directions when
it reads zero. The reload of ten gives two moves in 22 calls.
`TestCczDrumClock` checks every call on both sides of a full restore,
the pixels in both destination windows and the ring animation.

`TestWwzSparkClockDisc` checks the spark branch in the ten Wacky
Workbench stage programs. R61C and R62C toggle the third animation
byte. The R63C boss arena tests it but its two animators leave it zero.
The test puts Sonic on actual R61C sparks with ten rings in each phase,
then checks art and clock replay after two restores. R63C checks both
sides of the first boss tile upload without repeating boss flag writes.

These cases cover the contacts and the two animation owners. They do
not cover every player path through the corresponding stages.

## Electric floor timing after rewind

`TestWwzFloorCycleRewind` on the USA disc restores Wacky Workbench
Act 1 Past (R61B) before movement starts, after discarding 120 updates.
It checks the seven palette timers and steps, then compares the next
120 updates. A second capture follows a bounce platform through the
floor flash and launch over 190 updates. A changed boss timer must
also return to its captured value without changing palette ownership.

On R62B and R61A the check places Sonic over an electric floor tile.
The floor must stay quiet on step `$3C` in the Past and `$5A` in the
Present, then launch him at `-$1600` on the same update after restore.
In both Act 3 futures, `TestWwzBossRamRewind` restores a point before
the boss has set the fight flags. On R63C the snapshot predates the
first active boss object. Returning to that snapshot must bring back
the floor launch at `-$1600` and the earlier camera limit. Restoring
a second snapshot inside the fight brings back the boss music flag,
floor suppression and the next 30 updates of Eggman's movement. R63D
also checks the boundary before the conductor writes its first flags.

The object tests cover these transitions. A full round trip through
the defeat palette change on each future still needs a separate check.

## Stage pictures and Wacky Workbench defeat fades

`StageMainLoop` (common/main.asm:329-340) waits for `VBlankStage`
(common/main.asm:854-877). That V-INT uploads the palette, horizontal scroll
and sprite table prepared by the same stage iteration. It also updates the
animated tiles in `VBlankStagePlayerGfxDone` (common/main.asm:891-902).
The other stage dialect does the same in `VInt_Level` (Level/Main.asm:821-847).
`StageMainLoopUpdate` (common/main.asm:406-410) runs objects and
`StageMainLoopDraw` (common/main.asm:443-453) cycles colors after drawing
objects. In Wacky Workbench, `CycleColor` (r6/palette_cycle_c.asm:23-46),
`BossFadeStageWritePalette` (common/palette_fade.asm:412-434), and
`ElectricBeamsAnimateMainPalette` (objects/r6/electric_beams.asm:201-211)
write the palette for that iteration.

The live engine draws the completed iteration's sprites, scroll, palette,
and animated tiles together. This is the picture the disc displays at the
next V-INT. The base engine already matched ordinary palette rows at this
pairing. Comparing engine-after-R to the CRAM sampled at the end of native
row R made ordinary writes appear early.

`EggmanDefeatSequenceFadeScreen` and `EggmanDefeatSequenceFadeObjects`
(objects/r6/boss.asm:545-559) hold the stage loop twice. The restore reads
the separate target buffer filled by `LoadFadePalette`
(common/palette_load_fade.asm:3-15). The palette cycler changes only the
active buffer.

The boss calls each fade from inside `UpdateObjects`
(`StageMainLoopUpdate`, common/main.asm:406-410). The two waits set routine
`$12` and call VSync 22 times each (`FadeToWhite`,
common/palette_fade.asm:285-295, and `BossFadeObjectsFromWhite`,
common/palette_fade.asm:463-484). `VBlank` (common/main.asm:716-738) writes
vertical scroll before dispatch. `VBlankIndex` (common/main.asm:754-765)
dispatches `VBlankPaletteFade` (common/main.asm:951-962). Its
`VBlankCommon` (common/main.asm:1014-1037) reads the pads and uploads CRAM.
`VBlankCommonResume` (common/main.asm:1039-1054) then transfers the sprite
table to VRAM `$F800` and H-scroll to `$FC00`, using the buffers that the
last completed stage iteration prepared. The fade services
`ProcessGfxQueueFast` (common/gfx_queue.asm:103-112) and advances the
decompressor setup after VSync, when the fade computes the next step. `VBlankDispatchDone`
(common/main.asm:740-750) still flushes FM requests and advances its
interrupt-owned counters.

The blocked object pass has yet to reach `StageMainLoopUpdateScroll` and
`StageMainLoopDraw` (common/main.asm:440-453). The fade interrupt omits
`LoadPlayerGfx` and `VBlankStagePlayerGfxDone`
(`VBlankStage`, common/main.asm:854-900). Existing player art, stage
animation patterns, plane maps and HUD digit tiles remain resident.
`DrawStage` (r6/stage_draw_3c.asm:17-34 and r6/stage_draw_3d.asm:17-34)
would stream the plane-map rows and columns on a regular stage V-INT.
`UpdateHudNumbers` (objects/hud_points.asm:210-257) ticks the timer and
writes its centiseconds on that same ordinary V-INT. During the four held
windows, the native hashes of H-scroll, the SAT, both plane maps, HUD art,
WWZ animation art and player art were constant within each hold. Timer
RAM was also constant.

The engine retains the last sprite and scroll picture before the boss
enters the wait. It displays the fade palette prepared by each held tick
with that picture, using the same palette pairing as ordinary frames.
The stage art and HUD publish when the next ordinary picture is due.
In both restore holds, a duplicate offscreen ring had previously consumed
16 pixels of the sprite scanline budget and clipped the escape pod.
Placed rings now enter the table through their object slots, as in
`ObjRing_Main` (Level/_Objects/Ring/Main.asm:214-232) and `DrawObject`
(common/object.asm:100-154). Tiles-only pictures already matched in all
four holds. The full-picture differences came from sprite admission and
which sprite table was on screen.

The native probe reads CRAM after `FrameAdvance`, alongside the video
buffer used for pictures. `TestWwzBossFades` compares CRAM and the backdrop
at each of the 672 recorded V-INTs to the engine after the preceding row.
The two recordings have no lag in these windows. Good Future hold rows are
5473-5495 and 5553-5575. Bad Future hold rows are 5724-5746 and 5804-5826.
The test also compares the stage frame counter at the same replay row,
including when the stage loop resumes. The user-local CRAM recordings are
under `rehost-boss-wwz/R63C-fades` and `R63D-fades`. Each hold window
includes the entry and 22 subsequent V-INTs. A rewind check restores the
first Good Future hold at row 5481 and checks the held rows, palette words,
and gameplay resumption at row 5496 on both passes. `TestWwzBossNative`
checks slots and timers at completed level frames.

`TestWwzBossHoldPictures` compares all 320×224 pixels at native channel
precision, including the HUD, during both holds in each recording and
across their boundaries. It also checks the stage animation counters
during the holds, when the fade can conceal a premature art update.
Restoring a snapshot inside a wait also restores the last published HUD
digits from the HUD object's captured values.
The Good Future picture windows are rows 5475–5495
and 5555–5575. The Bad Future picture windows are 5726–5746 and 5806–5826. These
rows have no lag. The lossless PNGs are user-local, under
`rehost-boss-wwz/{R63C,R63D}-fades/pictures/`, indexed by trace row.
The cartridge palette upload paths need their own displayed-frame checks.

## Tidal Tempest damage and lost rings

The USA R43C and R43D idle boss recordings exercise a hit while a
bubble is about to disappear. The first lost ring claims a slot on
contact. Its own turn allocates the rest, including a slot the bubble
has since freed. A later missile then runs after the boss and hits
on input row 4536 in R43C and 4492 in R43D. Check the next 67 movement
updates as well as the ring count. Both idle recordings are local
measurements. The installed fight recordings do not take this hit.

`TestLostRingSpillAtOwnerTurn` checks the order without media. It
covers damage during the player's scan and during object execution,
a pickup before the first lost ring runs, a full table and slots on
both sides of the object currently running. Additional time periods
and other simultaneous hazards remain unsampled.

## Palmtree Panic and Quartz Quadrant object order (2026-12-16)

`TestSonicCdRunChain` reconstructs the native dynamic slots from
appearance and removal events. It applies every physical row in a
repeated counter before comparing the final slot owners and nearby
coordinates. These tests only read the native rows. They do not set
the game's object state.

- In the Palmtree Panic boss route, Act 2, the door creates the splash
  with ID `$0B` on row 2,026. The platform at (0x252E, 0x0292) leaves at
  3,134 and returns in slot 47 at 3,152. The earlier version kept its
  placement consumed. The past and future routes now clear the nine
  other objects at the warp while keeping rings on their own range check.
  A first attempt also retired rings, losing 580 nearby samples.
- The Quartz Quadrant scorpion starts each countdown during setup.
  At movie input 9,506 the gun now reaches (5823, 926). The missile takes
  slot 35 on act row 2,199, two steps earlier. All 176 recorded nearby
  discrepancies cleared across 7,006 completed passes. The saved-run
  rewind check also covers the gun, shot, retracting spikes and flowers.
- `TestSonicCdStageTraceReplay` changes one ring on the completed sample
  of the first Palmtree Panic pass. The former comparison silently passed.
  The new comparison reports one error at physical row zero. This covers
  stock stage and campaign playback. An interrupt during a pass can still
  expose a different intermediate position or clock.

The tests exercise the installed recordings on the USA disc. Other
regions, all possible stage entries and the final pixels of the splash
are outside these checks.

## The swing and the Collision Chaos chase

In R12A, `TestCdRoutineChildRewind` rewinds a rider on the outer swing
piece. In R31A it rebuilds Amy, Metal Sonic, his exhaust and the hearts.
Both cases compare 24 updates after each of two restores. The chase uses
the disc's fractional vertical displacement. `TestCczMetalSonicBob` checks
the carry from the low word of the stored height, which overlaps Amy's
address. The exhaust takes the current facing on a turn, even between
sprite frame updates.

`TestCczIntroAmyCapturedRewind` brakes before the spikes and lets
Metal Sonic carry Amy off while Sonic stays alive. Each of three
destructive restores brings back Amy, her palette and the unfinished
chase. Replaying the same inputs checks the player, both actors,
the spikes and all 16 colors in palette line 1 on every update.
Returning to the completed chase restores the changed palette and
keeps Amy gone. This covers R31A within one stage load.

`TestCdChildRestoreFidelity` follows the opening shards in R31A, a spinning
checkpoint marker in R11A, the enclosing glass and release in R32A,
spike chains in R62 and the four time-warp trails in R51A. These checks
cover the named interactions. They do not establish a continuous run
across a time warp or a complete ending.

## Palmtree Panic campaign Amy Rose (hosted)

R11A hosts Amy (`$2F`) and her hearts
(`$30`). `TestPpzAmyRose` compares slot, sampled position and despawn with
the stage-select R11A recording. Its disc-backed cases cover the stationary
chase and wait thresholds, grab, jump release, removal while holding Sonic
before and after rewind, and the Time Attack write of the level-end palette.
See `ObjAmyRose` (Level/Palmtree Panic/Objects/Amy Rose/Main.asm:7-26).
The stage-select route passes Amy without a grab. Native grab and release
still need a dedicated recording.

## Object art that arrives with a camera section

`TestCdSectionArt` reads every stage on the USA disc. Each goal post, robot
generator, spring, spike, floating block and horizontal door splash draws the
one picture the disc holds of it, from camera positions 32 pixels apart while
it is on screen.
The level chooses the section once per main loop, after the camera has moved
(`UpdateSectionArt`, Level/Main.asm:428). Draw calls read that choice, not the
camera. R71A is driven from the generator's section to the goal post's, which
load different art to the same tiles, then back, and rewound in both
directions. The R12A door splash is checked from its sheet, not from a live
trigger.
Stages whose sections wait for the decode queue show the art at once.

## Parked Sonic CD gaps

- **Waterfall splash in Palmtree Panic's spin tunnel.** While Sonic is in a
  spin tunnel behind the waterfall chunk `$2F`, left of X `$15C0`, the
  original creates object `$E` at his position on every even level frame
  (`ObjSonic_MakeWaterfallSplash`, Level/_Objects/Sonic/Main.asm:161-196).
  `ObjTunnelSplash` implements the object, but nothing creates it from
  Sonic's update. Each splash takes an object slot, so check the R11 and R12
  slot order against the recordings when adding it.
- **Palmtree Panic objects choose section art while drawing.** Every other
  zone's objects draw the section the level chose (`CdLevelFlags.artSection`).
  Palmtree Panic's ramp, platforms and badniks, marked
  `@CameraRelativeDraw(ART_SELECTION)`, still work it out from the draw-time
  camera, so an interpolated picture can switch art a step early or late. Move
  them to the chosen section once the Palmtree Panic ramp work has finished.
- **Metallic Madness boss door.** `BossDoorObject_0_Routine4`
  (objects/r8/boss_door.asm:64-88) clears foreground columns as the door opens.
  `PlaceBlock` draws to VDP plane A and leaves the layout and collision data
  intact (r8/stage_draw_3c.asm:398-428, r8/stage_draw_3d.asm:398-428).
  `PlaceBlock` (r8/stage_draw_3c.asm:415-416) skips the draw when
  `CheckBlockVisible` fails, so off-screen blocks stay intact.
  The R83C and R83D fight probes record camera positions and door `$3D`
  slots. Use those movies to capture the foreground plane A tile entries
  from before the trigger through the slide and the next camera redraw.
  Use the visible lifetime of the cleared columns to specify an engine render operation.

The three screen items below stay parked until native picture sequences
are available to certify parity. Each needs a visual review against its
capture before it can close.

- **Pencil Test playback.** Visual Mode plays all 840 picture banks. The
  stream has no measured seek and uses `CdFmvStreamer.SEEK_VINTS` (20 V-INTs).
  Capture native frames from entry through exit, including the border,
  palette fades and closing sequence. Use the program's disc data for
  the border and palettes. See `Start` (FMV/Main (Pencil Test).asm:71-98)
  and `MainLoop` (FMV/Main (Pencil Test).asm:118-137).
- **Thank You presentation.** Visual Mode opens an archive contact sheet
  after the good ending. It reads the Nemesis tiles at `[$0452, $0A1C)`,
  one lookahead byte at `$0A1C`, and the Enigma map at `[$0A1C, $0AAA)`
  in `THANKS_D.BIN;1`. The 64 palette words come from `[$19CE, $1A4E)`
  in `THANKS_M.MMD;1`. Capture native frames from entry through the
  composition, animations, fades, and exit. See `ThankYou_CommandLoop`
  and `ThankYou_UpdateFrame` (Thank You/Main.asm:70-107).
- **Comin' Soon presentation.** Stage select opens an archive contact
  sheet. It reads the 150 tiles at `[$02D8, $07DC)` and palette at `$02B8`
  in `COME__.MMD;1`. Capture the native composition and palette changes
  through the return to title.
  See `Start` (Comin Soon/Main.asm:49-118) and
  `VInterrupt` (Comin Soon/Main.asm:119-156).

## Underwater contacts and the Quartz Quadrant spider

- `TestTtzRewindRestore` rebuilds Taga-Taga missiles, all six mace parts,
  falling spike tips, horizontal blocks and chains of nine platforms.
  Checks cover launch, cleanup, motion and what the player can stand on.
- `TestTtzSolidAndBubbleRewind` checks crushing blocks, a prize switch,
  a falling floor and breathing. Short animation scripts in this test
  let a bubble grow and pop during a restore. They do not measure the
  duration of the disc's animation.
- `TestTtzHazardAndPrizeRewind` follows projectile velocity, contact and
  rewards after three restores. `TestQqzKumoWebRewind` checks the trap
  and the release frame.
- `TestQqzKumoKumoSettle` holds Sonic outside the watch area in R51B.
  The first wait tick belongs to the landing update. The next hop takes
  180 updates, previously 181. This does not cover every attack path.
- `TestTtzOpeningDispatch` checks that the first off-screen bubble
  retires on the next pass and that the opening crush blocks move
  twice when created. `TestTtzWaterEffectRewind` checks the splash in
  R41A and the lifetimes of the geyser drop and R12A door splash.
- `TestQqzStalactite` follows the R51C spike through the floor. Its
  top edge still touches the floor on the 36th falling update. The
  spike leaves on the next update, six later than a bottom-edge probe.

## Tidal Tempest fights

The old stopping points were the first bubble pop and water entry at
row 5,960. [#415](https://github.com/OpenGGF/OpenGGF/pull/415) checked the first pop at
3,954, surfacing at 5,963 and diving again at 5,986 in both movies.
The player, camera, bounds and air timer passed. The next difference
was a later bubble position at 4,888 in R43C and 4,887 in R43D.

[#430](https://github.com/OpenGGF/OpenGGF/pull/430) corrected the turn direction and
removed both cutoffs. The [fight checks](https://github.com/OpenGGF/OpenGGF/blob/4dc3f63510f0da12ad378ca7bce9f3da56049809/src/test/java/com/openggf/game/soniccd/TestTtzBossNative.java#L35-L62)
passed through the final rows, 6,842 and 6,841 respectively. Both
movies start from stage select. They do not test carrying a save or
a time travel result into the fight.

## Metallic Madness moving parts and contact

Use the USA disc for these focused restores. Each test reconstructs the
objects and checks the resulting play against the uninterrupted run.

- `TestMmzChildRewindOwnership` follows the Scarab spawner after a beetle
  leaves, restores the shell and monitor, and checks the buzzsaw handle
  and both parts of a tube door in R81A and R82A.
- `TestMmzSolidAndCrusherRewind` follows standing contact on the R81A
  seesaw and R82A walker, then checks the spike extensions and tips in
  R82A and R83C.
- `TestMmzHazardAndCollapseRewind` checks blade movement and damage, the
  laser that shrinks Sonic, and standing and falling floor pieces.
- `TestMmzSpinPlatformRewind` checks the timed spin and the moving
  followers, including the rider's release. `TestMmzVanishPlatformRewind`
  checks R81A with Sonic on one of the smaller platforms. Each of
  three restores must match the next 300 updates.
- `TestObjDangoRewind` exercises the shared enemy in R71A. It checks
  curling, rolling and contact through a restore. The longer R82A
  recording also reaches the previously missing animation state.

These cases use selected placements. They do not cover every moving
surface, stage variant or player approach.

## Restoring control and future choices

On the USA disc, `TestCdStageControlRewind` compares the title card
release and forced walk in Stardust Speedway Act 1 (R71A). The player
must still be able to jump after the release. A stage that no longer
holds the player must leave other control locks alone. Restoring before
a giant ring pickup cancels the Special Stage request. Restoring during
the flash keeps the request, the scroll lock and the flash lifetime.

`TestCdRobotGeneratorProgress` checks a rolling hit in R11B, a destructive
restore on each side of the hit and the death reload. The campaign flag
and the level's copy must agree. It also checks the seven Time Stones
rule at level start, including the Time Attack exception.

`TestCdGeneratorCampaign` in the exhaustive audit starts New Game. In
each of Palmtree Panic's first two acts it visits the Past, destroys
the generator, travels through the Present to the Good Future and
crosses the signpost. The game must credit each act and start R13C.
The test places Sonic near the objects and advances the time post timer.
The program chooses each destination and runs both results sequences.
At R13C the test calls the stage-clear routine, then opens the same
temporary backup RAM in a second session. Load Game must lead to R31A
with Palmtree Panic credited.

`TestCdStageLoadRewind` starts R11A with an approach to the signpost
and 50 rings. It jumps into the giant ring, then holds the live rewind
key to just before the jump. Running below the ring must load R12A.
Jumping again must enter a Special Stage. These checks leave full
input routes, the boss fight and return from the Special Stage open.

## Rewinding the results tally

On the USA disc, `TestCdResultsRewind` reaches the R71A signpost with
37 rings. It compares the three lines, bonuses, score and level-clear
flag after a restore during the delay, graphics load, slide, tally,
countdown and completed tally. The flag must rise once per continuation
and stay set when resuming after the clear.

`TestCdStageLoadRewind` in the exhaustive audit starts a new game,
approaches the R11A signpost at 400 pixels wide and holds the rewind
key during the tally. All three lines must survive and the stage host
must load R12A. The test also checks that holding rewind at the start
of the new act stays there. Its separate warp case exercises R11D.
Other results callers, particularly the flower capsule, still need
live transitions from a restored tally.

The last hit in Collision Chaos can leave the machine or Eggman
alive after the other is gone. In Stardust Speedway, Metal Sonic
leaves at the door while Eggman is still present. `TestCczBossRewindLinks`
and `TestSszBossRewindLinks` capture and rebuild these remaining actors.
They cover the boss links at retirement. They do not certify the
whole fight under continuous rewind.

## Metallic Madness act-end routes (2026-11-21)

Cold BizHawk 2.11 replays used the USA disc and controller-only movies from
retail stage select. The movies, v5 traces and goal probes stay under the
user-local native root, in `u50-mmz-act-end/R81B` and
`u50-mmz-act-end/partial/{R81C,R82A}`. The original route pins remain the
source of the player and camera counts in the table.

- **R81B.** The 7,995-input movie triggers the signpost on trace row 4677 and
  stops the timer. The results object appears on row 4857 with 4,000 time points
  and 200 ring points. The score rises from 300 to 4,500. The goal probe
  continues one row beyond the trace to catch restart 2 and the Act 2 Present
  (R82A) exit state at row 5396. Retail stage select returns to the title.
  The results' exit state supplies the campaign selection reference.
  `TestSonicCdActEndNative#metallicMadnessPastActEnd` checks the native tail
  and compares the engine's player and camera through all 5,396 rows.
  At row 2635, the shared enemy defeat rebound reverses Sonic's downward
  speed from `$0F18` to `-$0F18` when Scarab `$2F` becomes explosion `$18`.
  `loc_206CD8` (scddisasm/src/r8/player_object_collide.asm:456-463)
  dispatches the rear touch to `sub_2069E8`.
  `loc_206A5E` (scddisasm/src/r8/player_object_collide.asm:203-216)
  awards points, changes the object ID, and negates downward speed when
  Sonic is above the enemy.
- **R81C.** The 7,047-input movie stalls against terrain at `($1AD5,$042E)`.
  Additional branches reached the upper platform and the spring below the
  ceiling, and no branch reached the signpost.
- **R82A.** The 9,297-input movie takes the lower passage as Mini Sonic and
  reaches the upper chamber below the exit lane. The return toward the
  restoring laser stalls at the one-way door near `$1DA8`.
  That movie has no signpost trigger.

## Metallic Madness fight comparison

`rehost-boss-mmz` has 7,331 rows for R83C and 6,520 for R83D, with boss,
child, and door slots in the probes. R83C records three hits, defeat near row
6666, Amy around 6797, and the stage restart at 7163. R83D records the defeat,
Amy, and stage end at row 6353.
The [original player and camera checks](https://github.com/OpenGGF/OpenGGF/blob/4dc3f63510f0da12ad378ca7bce9f3da56049809/src/test/java/com/openggf/game/soniccd/TestMmzPlayerMovies.java#L57-L76)
stopped at 6,965 in R83C after Amy, and 5,576 in R83D before Sonic
took damage on the next row. They left the rest of those recordings,
boss slots and stage exits unchecked.

### Revolving door and boss panel, 16 December 2026

The current ending campaign enters R83D after R81A and R82A. It checks a
different path from the two local stage-select movies above.

* The turnstile arms in RevolveDoorObject_0_Routine8
  (objects/r8/revolve_door.asm:187-195). At row 1,482 its three poles
  stay at X 2,467, 2,412 and 2,440. Movement starts on the following
  update. The extra step on entry had displaced 168 nearby positions.
  The grab and release test also restores the poles, animation and
  layer from a snapshot taken during the grab.
* At row 4,406 the mobile ends its pass with the player at X 3,847 and
  animation countdown 21. Reading the art size selected X 3,760.
  The live countdown selects X 3,776. All 163 nearby observations at
  4,482–4,644 now agree. The native recordings of the two stage-select
  fights show two distinct pattern offsets at the latch. The controls
  exercise four choices, damaging contact and rewind.

The three stages in the 40,214-input movie contributed 23,066 physical
stage rows. A read-only check found no difference in 112,388 nearby
slot positions or 22,406 completed player, camera and ring rows.
R83D accounts for 1,569 nearby door and 5,545 nearby boss observations.
The first 22 changed panel positions are outside the proximity window.
[The regression checks](../../../../src/test/java/com/openggf/game/soniccd/objects/boss/mmz/TestMmzObjectMotion.java)
use the USA disc and the production objects. The two local fights
supplied selector evidence only. Their historical end limits above
remain open.

## Unreachable in shipped data

- **Palmtree Panic waterfall.** The Present object index calls `$04` an
  unused, broken waterfall generator (`ObjectIndex`, Level/Palmtree Panic/Object Index (Act 1 Present).asm:7-11).
  [The placement check](https://github.com/OpenGGF/OpenGGF/blob/4dc3f63510f0da12ad378ca7bce9f3da56049809/src/test/java/com/openggf/game/soniccd/TestPpzObjectsA.java#L548-L562)
  found no placements across all ten USA Palmtree Panic layouts.
  The generator's `PlaceBlockAtPos` writes are unimplemented
  (`ObjWaterfall_Main`, Level/Palmtree Panic/Objects/Effects/Main.asm:36-58).

## Native recordings still needed

Use the USA disc in BizHawk 2.11. Keep the starting state and input together
with the recorded rows or audio and pictures needed by the check.

| Gap | Already recorded | Missing evidence |
| --- | --- | --- |
| Campaign endings | R83C and R83D stage-select fights return to the title. `rehost-programs` has video and audio of both endings entered through Visual Mode. | On the campaign route, clear R83C with all Time Stones or all good futures, and clear R83D with neither set complete. Capture the final stage exit, saved flags, `GameDone` selection, and the campaign path through credits back to title (CD Initial Program/IPX.asm:301-326). |
| Full campaign | `rehost-timetravel` records New Game warps. `rehost-flow` records act and giant-ring handoffs with RAM setup. | One cold-boot movie from empty backup RAM and New Game through the R83 clear. Include ordinary act exits, a warp, a giant-ring return, carryover between acts, and the last save and ending. |
| Natural Special Stage 8 clear | `rehost-programs/st-ss8` records Sound Test entry. `rehost-special` adds a timeout and a terrain run, both with all six UFOs left at the last active sample. | Clear all six UFOs by controller input. Capture the success state, fade, `SPEEND.MMD` credits with audio, and return to title (`SoundTest_SpecStg8`, CD Initial Program/IPX.asm:1065-1079). |
| R81C and R82A act ends | The new partial attempts have 4,694 and 6,958 trace rows, respectively. The goal probes capture no signpost trigger. | Complete both routes through the signpost, time and ring tallies, and results exit. |
| R41A swing and switch elevator ([PR #403](https://git.openggf.com/OpenGGF/OpenGGF/pulls/403)) | The long trace logs spawn events for the `$29` swing and `$30` elevator. Its player rows show no support by either object. | Ride the swing seat at `($0480,$0180)` and press its switch. At the elevator at `($09E0,$0540)`, press and release the switch and ride the side platform. Capture rider support, swing phase, switch states, and column and platform motion during those interactions. See `StageObjects` (r4/stage_object_maps_1.asm:38-41, 93-94). |

## Cartridge donor hosting (2026-11-16)

On 1 January 2027 I ran `TestTeamDonations` in 0.9 with the Japanese and
European CHDs in turn. The suite includes switching between four versions
of Sonic and rewinding on a cartridge host, a donated CD Sonic hanging
from a Hydrocity belt and two Sonics with independent colours in Tidal
Tempest. These are specific interactions. Full routes in both directions
remain open.

The original USA checks below predate the suite reduction.
`TestCdDonorHosting` boots R11A on the USA disc with six cartridge combinations:
S1 Sonic, S2 Sonic/Tails and S3K Sonic/Tails/Knuckles. It checks the bound character,
semantic spring animation, host movement ownership, ordinary rightward movement
past entry and S3K shield grants. It also checks that S1 Sonic can fully charge
and release a peel-out on flat ground in R11A and that unsupported donor characters
are refused. The reverse direction is covered by `TestCdGameDonation`, which boots
all three cartridge hosts with CD Sonic and checks the host media and donated
animation and charge rules. The Green Hill witness releases a timed dash and
observes the CD FM release request. The Marble Garden witness exercises the
timed-dash arming condition at its index-7 trigger. Full donated routes, mini/3D drawings, special stages,
bosses, time travel, other periods, teams and viewport combinations remain open.
The native matrix above describes plain Sonic. See the [original runtime validation record](../2026-11-16-sonic-cd-mod-api.md).


### Donated Data Select stage previews

`TestCdDonatedDataSelect` warms an empty cache from the selected disc, checks all
seven 80×56 previews for distinct stage art, and opens the selected card before
resuming the saved checkpoint. Each preview uses Act 1 Present, the period and
act that Continue actually loads. Both the single-donor and custom team
cases passed at 320 px on all three CHDs in 0.9. Other widths remain open.

### Metallic Madness doors with donated players

`TestMmzRevolveDoorDonation` lands Sonic, Tails and Knuckles on the two placed
R82A doors and checks both starting layers. The door shows the donor's idle pose
while it holds control for 33 level updates. It then releases the player and
flips the layer, facing and tile priority. Native CD uses its rotation script
to end the hold. Cold donor routes and mid-rotation rewind remain open.

### Charge handoffs in Sonic 3 & Knuckles

`TestObjectTimedChargeHandoffs` checks the CD dash and peel-out timers at the
Angel Island vine, Mushroom Hill pulley and Flying Battery trap spring handoffs.
Cluckoid wind exempts an armed spin dash and still pushes during peel-out.
The test sets up contact at each object. Full donor routes remain open.

`TestMegaChopperBadnikInstance`, `TestSozBadnikFamilies` and
`TestDezEndBossEnemy` exercise donated animation aliases in Mega Chopper
capture, Rock'n ground attacks and Death Egg's gravity cars. The car's
grounded contact requires a roll, while its falling contact accepts an
armed spin dash. These are component contacts. Live CD donor encounters
and cold routes remain open.

### Last turn of the Collision Chaos chase

`TestCczChaseRetirement` plays the R31A intro from the USA disc. Metal Sonic
leaves after Amy has taken her turn. The test captures with Amy still in her
slot, requires her to leave on the next update and compares eight updates
after each of two full rebuilds. This exercises the short window in which
Amy's link names an empty slot. The test starts the encounter directly and
does not check the full route or the reverse order of retirement.
