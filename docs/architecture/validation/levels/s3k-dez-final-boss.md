# S3K Death Egg final boss arena coverage matrix

[Recorded route, December 2026](../trace/2026-12-14-five-game-trace-validation.md).
The initial continuation bank survives until the destination event. The arena
floor and the final core then run in their own slots. Check the core's
visibility when the mouth closes. In solo Tails, a bird strike on the
exposed core reduces the hit count and leaves Tails' velocity alone. A
direct player attack still applies recoil to its attacker.

**Native widescreen, 28 December 2026.** `TestS3kWidescreenRightEdge`
compares the middle 320 pixels of a 400-pixel picture with the same
positioned Sonic run at 320, excluding the HUD and lives counter.
During the approach the centre of the planet must stay behind the robot.
The ordinary entrance check stops before the core fight and the chase.
The floor ring and the later moving gaps still need their route checks.

Routine selection update (2026-10-27): the reviewed full configuration products
and long cold-campaign qualifications in the [local budget record](../../research/2026-10-27-local-validation-cost.md#thirty-minute-local-command-target)
now require explicit `exhaustive-audit`. Short real contact, lifecycle and
restore/forward witnesses remain routine. Historical qualification rows retain
their original source/input scope; a current smoke pass does not renew deferred
cold reachability, accumulated route state or every replay window.

**Current selected ending composition (2026-10-13):** the unchanged cold
ordinary320 team/Sonic/Tails and800 Sonic routes pass from their actual bosses
through native D01 rescue, credits and terminal Start/title; the three incoming
DDZ scenarios also pass continuous composed endings. Exact commands, partial
failures and owning corrections are recorded below. Other donor/team/viewport
and native pixel coverage remains open; this is not whole-act certification.

**Current floor and route revalidation (2026-09-25, `c479eea6a` plus the floor fix):**
native comparison exposed pre-movement proximity grounding above the real floor.
The override is removed;24 floor/entry checks and164 broader focused checks pass.
Controller inputs were reauthored for the corrected landing: cold solo Sonic now
loads the ending in60920 inputs (68 registry replay spots), ordinary Sonic+Tails
in49448 (31 spots), and the cold emerald team reaches the DDZ ending request
in59722 (11 spots). Positioned DEZ2→final→complete DDZ passes320/800 in27122/27224
inputs with11 replay spots each. All five route cases pass without failures,
errors or skips. Earlier route lengths below are historical.
See the [campaign audit](../../audits/2026-09-22-sk-zone-bring-up.md#dez-final-standing-height-investigation-2026-09-25).

Game / canonical zone / act: S3K `S3K_DEZ_BOSS`, engine zone `$17` act index 0,
ROM `Current_zone_and_act = $1700`. **Not Sonic 2's Death Egg**, and not the
`$1701` Super Emerald sanctuary, which has its own
[matrix](s3k-hpz-sanctuary.md). Owning plan:
[S3K DEZ bring-up](../../plans/2026-09-17-s3k-dez-bring-up.md).
Status: hands, core, escape and DDZ handoff are implemented. The selected cold
native320 ordinary Sonic+Tails, solo Sonic and solo Tails routes, and800 solo
Sonic route, continue from their actual bosses through native D01 rescue,
both credit parts, post-credits and controller Start/title. All original hit/world
checkpoints and actual outgoing load/history retirement are retained. Three
incoming DDZ scenarios also complete that composition, including the cold
native emerald-team DEZ1 chain and positioned Hyper incoming routes at320/800.
Exact source-specific commands and corrections are in the October13 record
below; earlier movie lengths and request-only stop lines remain historical.
Native whole-scene matching and remaining viewport/donor/roster, deliberate
load/respawn and lifecycle breadth remain open. All seven actual incoming
DEZ/DDZ ending scenarios pass in smoke on composed `aaff73747`, with no
failures/errors/skips. The bounded [composed-source qualification](../../plans/2026-10-13-s3k-playable-completion.md#completed-composed-source-qualification)
records the completed ordinary/guard result and separately attributed inherited
CLI assertion. Develop source delivery and owned-worktree cleanup are complete.
Nothing below certifies the act.

LevelSizes (sonic3k.asm:38183): x `0`-`$6000`, y `$20`-`$20`. Level art
`levartptrs $4C,$4C,$40` (PLC `$4C`, palette `$40`, `ArtKosM_DEZ3`,
sonic3k.asm:199483). Music `Sonic3kMusic.DEZ2`. Animated tiles: `AnimateTiles_NULL`
(Offs_AniFunc entry 46) — no AniPLC script; the only animated art is the laser DMA
`sub_5A79E`. No AnPal entry (`AnPal_None`).

Incoming: the act 2 boss exit (`loc_7F310` saves `Act3_ring_count`, `Act3_timer` and
`Saved2_status_secondary`, then `StartNewLevel $1700`). The ROM level select lists
`$1700` as "DDZ act 2" (sonic3k.asm:10197); the engine now exposes the distinct final-boss level-select entry.
Outgoing: `loc_803D6` → `$C00`, `$D01` or `Game_mode 0`.
The2026-10-13 request adds native `$D01` continuation, tracked in
[the ending matrix](s3k-ending.md); historical arrival coordinates describe the
old placeholder, while the rescue writes its own native screen coordinates.

## Baseline behaviour without a resource profile (measured 2026-09-17, `035e48a58`)

A direct `$1700` load through `GameplayCaptureTool` boots the real DEZ3 layout, art and
palette (the Earth backdrop renders) but places Sonic at centre `$60,$70` — the Start
Location file, which the ROM overwrites in `loc_7FD9E` (P1 `$30,$CD`, P2 `$10,$CD`,
`object_control $81`). With no `Obj_5A7C8` arena floor the player falls out of the
level and dies at frame 98. No title card is drawn. Capture:
`~/Videos/OGGF/s3k-dez-bring-up/raw-00-baseline-before-work/1700-final-boss`.

## Five claims

| Claim | State |
| --- | --- |
| Implemented | Production entry, background stages, captured retained planes, floor/laser/art owners, final root/children, chase and escape dispatch are connected. Widescreen support and planet composition are corrected; exposed boss-body margins use ROM layout outside the preserved native view. |
| Cold-reachable | Selected cold ordinary native320 Sonic+Tails, solo Sonic and solo Tails, plus800 solo Sonic, continue from their actual final fights through native D01 rescue, both credit parts, post-credits and controller Start/title. Ordinary team/native320 Sonic/800 Sonic movie prefixes contain49448/60920/60298 inputs respectively; these are not terminal totals. The cold native320 emerald team and positioned320/800 incoming Hyper routes also complete continuous DDZ endings. Remaining supported viewport/donor/team, lifecycle and native-pixel breadth stays open. |
| Rewind-verified | Component graphs, retained planes and production entry replay at 320/352/400/528/800 pass. Positioned incoming-route spots pass at320/800. The cold ordinary team adds31 full-registry capture/restore and45-frame replay spots across final phases; lifecycle/route breadth remains open. |
| Native behaviour matched | ROM routine-backed components and native movie screenshots/VRAM. The latest Sonic+Tails standalone comparison has one remaining animation span. The solo Tails result is historical. |
| Visually matched | Native and 800px entry captures inspected; retained boss and moving floor present. Wide planet extension inspected; full phase matching remains open. |

## Obligations

| Obligation + spot | Contract / oracle | Config cases | Test binding | Implementation | Result (revision) | Gap / action |
| --- | --- | --- | --- | --- | --- | --- |
| ENTRY: `$1700` resource profile | `levartptrs $4C/$4C/$40`; player placement `loc_7FD9E`; no title card | 320/352/400/528/800 solo | `TestDezFinalScreenEntry` | connected | focused passes after `ddf517a54` | Incoming transition and roster breadth |
| ENTRY: `Act3_*` carry | `loc_7F310` bank; `loc_5A49A` restores once | Native destination boundary | `TestLevelContinuationCarry` | connected | seven focused cases pass | Full incoming fight-to-arena route |
| PRESENT: scroll and plane | `sub_5A508`, `sub_5A76C`, `loc_5A734`; `$20 + shake` | Five widths, short replay | `TestSwScrlS3kDezFinalBoss`, `TestDezFinalScreenEntry`, `TestLevelTilemapManagerRewindReset` | registered, retained planes consumed | focused passes; captures 108/111 | Full encounter visuals |
| PRESENT: laser DMA | `sub_5A79E`, `ArtUnc_DEZFBLaser` → tile `$208`, `$40` words on changed offset | Native component | `TestDezFinalArenaFloor`, `TestDezFinalMouthSequence` | connected | component passes | Rendered beam-cycle matching |
| EVENT: arena shrink stages | `$6C0` → `$2C0` → `$6C0` → 0 | Component and production hand entry | `TestDezFinalBackgroundEvents`, `TestDezFinalScreenEntry` | connected | focused passes | Complete live chase/exit |
| OBJECT: floor and falling blocks | `Obj_5A7C8`, `Obj_5A872`, `Obj_5A8E6`, `Obj_5A922`, `Obj_5A94C` | Native components; five-width entry | `TestDezFinalArenaFloor`, `TestDezFinalScreenEntry` | connected, native camera words retained | focused passes | Chase traversal and lifecycle breadth |
| BOSS: final phases and chase | `Obj_DEZ3_Boss` and children | Component graphs; solo controller frontier | `TestDezFinalBossController`, `TestDezFinalHand`, `TestDezFinalCore`, `TestDezFinalMouthSequence` | connected | component passes; six fingers and eight core hits | Complete controller fight and breadth |
| EXIT: `loc_803D6` branches | Character/emerald DDZ, ending or title branch | Component character/emerald cases | `TestDezFinalEscapeShip.fadeUsesExactCompletionAndChoosesNativeCharacterEmeraldExit` | implemented | focused passes | Real incoming DDZ/ending handoff |
| ORACLE: Sonic + Tails arena | `dez23_8`, zone 23 act 0, 5181 planned rows, offset 509032 | Standalone segment | `TestS3kSonicTailsDez238SegmentTraceReplay` | Connected | Comparison gate reached. All 5105 compared rows match. | Standalone segment only |
| ORACLE: Tails arena | Full-chain `dez23_8`, 5550 rows | Historical trace | `TestS3kTailsFullChainDez238SegmentTraceReplay` | — | 339 errors, first frame 0 `camera_y` expected `0x0010`, actual `0x0020` at `035e48a58` | Unrerun; not current certification |

## Fresh final-arena assembly (2026-12-01)

`loc_1BE7A` (sonic3k.asm:38196-38213) reads the team leader's cartridge
start table. `loc_6AB8` (sonic3k.asm:8384-8402) starts Tails at the usual
sidekick offset. `DEZ3_ScreenInit` (sonic3k.asm:120291-120338) allocates the
moving support, entry support and boss before `loc_6468`
(sonic3k.asm:7880-7889) dispatches them. The supports see the table origin,
then `loc_7FDE2` (sonic3k.asm:171048-171069) moves both players to the
entrance. `sub_7FE68` (sonic3k.asm:171104-171108) first advances them in
the following gameplay loop.

`TestDezFinalScreenEntry.nativeFreshAssemblyPreservesRomStartBeforeForcingArenaEntry`
checks this order through the native level load. It checks the leader's cartridge
position before the screen initializes, the ROM-origin follower history, the
boss-owned positions and speeds, the first grounded advance and the subsequent
rewind replay.

All 15 screen-entry cases passed. Standalone DEZ238 lacks its predecessor's
163 rings under the carried-state ruling. Broader fleet composition and the
other teams' final-arena traces remain open.
[Standalone comparison](../../../status/trace-frontier-log.md#2026-12-02--s3k-standalone-startup-retains-the-level-load).

## Execution evidence

See the [act 1 matrix](s3k-dez-act1.md#execution-evidence) for the single frontier command;
all six classes ran in one invocation with 0 skips.


### Arena component checkpoint (2026-09-23, after `7a324bdd4`)

`TestSwScrlS3kDezFinalBoss` and `TestDezFinalArenaFloor`: 13 passing tests, zero
skips. They cover the 192/32 normal scanline split, signed shake and word wrap,
retained horizontal scroll, runtime snapshot, failed floor-block allocation,
column movement and rejection, real entry-support landing at the scripted height,
falling-block reconstruction/replay, both collapse schedules, four ROM mapping
frames, and all pixels of the four laser tiles including unchanged-frame and
restored-gate behavior. `TestSonic3kHpzRuntimeStateRegistration`: two passing
checks establish isolation and stable reuse of the new `$1700` runtime state.

Commands ran through `tools/testing/maven_queue.py -Dmse=off` with explicit
`-Ds3k.rom.path=$HOME/code/projects/OpenGGF/s3k.gen` for ROM-backed tests.
The named 13 component tests, 137 loading/PLC checks (including the four mandated
S3K classes), two runtime checks and separate `-Pguards` 36-test rewind/physics
selection all passed with zero skips. The object inventory is 1275 total,
1035 isolated and 240 graph-covered, with no missing codec. These are focused
checks, not the full campaign suite. No final-arena movie or native parity claim.
ScreenInit allocations, initial layout edits, retained redraws, boss, chase and
exit remain open; the current live route still reaches an incomplete destination.


Retained-plane follow-up after `6ba7eff23`: four `TestDezFinalPlaneState` checks
pass for the native eight-pass $F0-to-zero replacement, source/destination wrap,
full refresh and rewind/replay. Together with scroll and runtime registration,
the focused run passed 10 checks without skips; the separate rewind/physics
selection passed 36 without skips. The plane is not yet consumed by the live
renderer; ScreenInit, connected stages and wide presentation remain open.


Background event follow-up after `80d67c7fb`: seven event-program cases pass for
publication, opening allocation retry, chase allocation failure/success, all
three redraw phases, laser fallthrough and four mouth layouts. Six plane checks
include native edge redraw and byte-sized direction semantics; four scroll and
two runtime checks also pass. Three structural checks pass separately. All runs
have zero skips. The event program is still unregistered pending production
layout surface, entry graph and renderer integration; no live completion claim.


Entry-object follow-up after `75d411b9b`: Robotnik/cover publications, fractional
movement, pre-init and mid-movement graph reconstruction, quake clock/flag writes
and camera threshold pass in eight focused cases. The final-act runner uses tile
$58C, separate from Act 2's destination. Source mappings pass the art registry
checks. Root allocation, connected ScreenInit and moving rendered evidence remain
open. Final focused loading/floor/entry selection: 76 passed, zero skips.


#### Hand component coverage (2026-09-23)

`TestDezFinalHand` covers partial-prefix allocations 0..3, no retry/healing,
ROM finger offsets and open-only touch/priority, three real attacks per finger,
hand-byte publication/deferred deletion, live graph recreation and dying fingers
after their parent's slot is cleared/reused. Five ROM-backed tests pass without
skips. This is unregistered component coverage; root/route/native/video and
viewport/roster/donor obligations remain open. In particular it does not certify
the complete boss graph or its downstream transition.


#### Core component coverage (2026-09-23)

`TestDezFinalCore`: five ROM-backed cases pass, zero skips, for mouth-only
vulnerability, five-color flash timing, native P1/P2 knockback credit, closing
and reopening, eight-hit defeat and single score/timer publication, distinct
root control/status retirement, and pending-hit graph reconstruction/replay.
The test uses an isolated root and direct attack callbacks. It does not prove
controller reachability, the complete encounter, viewport/donor breadth or
rendered/native parity. Those obligations remain open above.

#### Mouth/beam component coverage (2026-09-23)

`TestDezFinalMouthSequence` passes nine ROM-backed cases without skips:
button publication and forward allocation, button and beam allocation failure,
16-update opening/closing, invisible open hold, ROM laser-frame progression,
96-update release from the final zero frame, allocation-sensitive charge frame,
native P1/P2 half-open damage boundaries, tile-$001 mouth registration,
active graph restoration/replay and particles surviving beam retirement.
The focused selection with hand regression and required AIZ/loading/bootstrap/
decoding checks passed 73 cases, zero skips. Earlier core/art/sequence selection
passed 89, zero skips. These overlap and are not a combined-suite total.

The root is still a test owner, laser layout surfaces remain unconnected, and
attack input is delivered directly in component tests. Live controller entry,
full graph completion, moving render/native matching and viewport/roster/donor
obligations remain open. No new final-arena video is claimed by this checkpoint.

#### Fireball component coverage (2026-09-23)

Five ROM-backed `TestDezFinalFireball` cases pass with zero skips for the shipped
undoubled airborne lookup, two-pass cadence, ground-entry Y-refresh bypass,
three-pass floor alternation and immediate range deletion, all three flame
scripts, collision/fire-shield declarations, exhausted allocation and root-slot
retirement with restore/replay. The separate helper/field/inventory guards pass
three cases without skips; inventory is 1286 total / 1046 isolated / 240 graph /
zero missing codecs. Root-triggered emissions, actual shield contact, full
encounter route and rendered/native acceptance remain open.

#### Emerald and palette component coverage (2026-09-23)

Five ROM-backed `TestDezFinalEmerald` cases pass with zero skips: body visibility
and immediate control-bit retirement, ship release/gravity/landing and parentless
rewind, both ROM palette tables' 94-tick wrap and disabled pause, zone-owned cursor
capture/replay/reset, and all-seven-Super-Emerald gating. `TestDdzRomPalettes`
adds two passing cases for the actual DDZ emerald's shared state and both native
boss flash rows/destinations. The combined focused rerun passed seven, zero skips.
An earlier new test incorrectly assumed one fixture step meant one object update;
it now tests the falling dispatch directly before advancing the fixture.

Art registry (78), DDZ compatibility (34) and DDZ lifecycle (2) passed separately
in the initial selection without skips. No rendered DEZ emerald claim is made:
its native tile-$4D0 art still requires the pending root's module upload and the
production final encounter remains unconnected. Controller route, full graph,
native visuals and supported breadth obligations remain open.

#### Escape scenery/fade dependency coverage (2026-09-23)

`TestDezFinalEscapeScenery` covers native RNG fields, debris init/draw and strict
retirement boundary; crane flip tracking, release, draw-through callback and
retirement replay without its parent; and eight-pass white fade at native DEZ
reload 3 and DDZ reload 7, including mid-fade restoration. Three cases passed,
plus art registry 78 and DDZ lifecycle 2, with zero skips. Neither art uploads
nor the root-to-escape-to-next-level chain is connected by these tests.


#### Escape decoration and module handoff dependencies (2026-09-23)

Three `TestDezFinalShipDecoration` cases exercise ROM raw-animation cadence,
status/flip tracking, Knuckles' single module submission and end-script selection,
head retirement/restore without its retired parent, and flame V-int/motion gating
with immediate retirement. `TestDezFinalArtState` restores the zone, hardware,
physical FIFO and coordinator after crane/debris submission, then compares the
complete decoded tile pixels and drain duration. Combined with
`TestSonic3kPlcArtRegistry`, the queued Maven selection passes 82 cases, zero skips.
The first attempt exposed a private-field accessor typo at compile time; the next
found a test assertion expecting manager sweeping after a direct object update.
Both were corrected; no gameplay behavior was adjusted to accommodate the test.

These are dependency checks. Neither the escape ship nor its event owner is live,
and no new final-arena video, controller completion or full-graph claim follows.

Focused rewind guards: helper-state and field-disposition checks passed; the
first inventory check identified its stale Java count (the text header was already
updated). After updating that count, the isolated inventory rerun passed:
1,289 classes, 1,049 isolated passes, 240 graph-covered, zero unaccounted classes.
All three distinct guard cases pass without skips; this is not a full guard sweep.


#### Escape ship sequence (2026-09-23)

Ten `TestDezFinalEscapeShip` cases cover copy/live camera use, ordered child
creation, fractional chase overshoot and rewind, both credited players and the
shipped flash-row bug, exact defeat waits, all character/emerald exit requests,
independent partial prefixes, forced-slot-64 fade replacement and replay,
non-completion on external fade deletion, restored ship/child references and the
natural chase-to-defeat-to-fade sequence. With the four mandatory S3K load/bootstrap
classes, 69 cases pass without skips. Scenery (3) and DDZ production lifecycle (2)
also pass. Three focused rewind guards pass, including the updated object count.

Initial pressure testing found the production null-only allocation check wrong;
failed spawn helpers return destroyed instances. Fixed it before the passing run.
The test then replaced synthetic allocator reservations with real occupants for
rewind and limited topology comparison to the encounter (session restore adds a
fixed-slot Insta-Shield). No live root or final screen path invokes the ship yet;
this sequence does not certify controller completion or final-arena presentation.

An eleventh ship case then passed alone (zero skips): a real ObjectManager
sweep runs the forward head, crane and emerald on their allocation pass, with
the head still on its initial raw-animation frame. Total distinct ship cases: 11.


#### Main controller and child handoff (2026-09-23)

Four `TestDezFinalBossController` cases pass, zero skips: native script entry,
cover gate and exact 192-move rise; independent core/emerald/two-hand/six-finger
graph and restoration; post-hand plane change, mouth-gated fire and forward
replay; fatal stack-unwind equivalent, pending modules and deferred retirement.
The tests drive phase signals directly where noted; they do not establish a
complete production route. Existing hand/core cases pass 10 and focused rewind
guards pass 3 without skips. Production screen/plane wiring remains absent.

A fifth controller case passed separately, zero skips: 0..4 available slots
preserve independent core/emerald allocation and the two-hand successful prefix,
without healing missing hands after capacity becomes available. Total distinct
controller cases: five. All local Maven work used the queue and the absolute
root locked-on ROM path; waits were for a confirmed live shared Maven run.

### Production entry connection (after `72d4997ca`)

`DezFinalScreenEvents.initializeObjectsAndCamera` runs before the first object
pass through the production level event manager. It preserves the native
AllocateObject/CreateNewSprite4 prefix (moving support, entry support, root),
sets boss position only after root allocation succeeds, and always installs the
scroll lock, camera/copy X `$80`, window `$6C0` and initial laser upload. A
captured marker prevents recreation on subsequent frames or rewind restore.

`TestDezFinalScreenEntry` verifies a real first gameplay frame, forced player
entry and three-frame replay after graph restore, plus available capacities
0..3 and no retry after capacity returns. These two tests and the existing
root/scroll component selection passed 11 total, zero skips, with the absolute
locked-on ROM property. This establishes entry initialization only: layout row
pointers, retained planes, per-frame screen/background updates and complete
route/presentation remain open.

Validation follow-up: the combined `TestDezFinal*` plus mandatory S3K loading,
bootstrap, decoding and AIZ selection ran 143 tests, zero skips, initially with
two failures. The floor and retired-hand-slot fixtures manually construct their
encounters and were receiving a second production root on their first loop
step. Marking their component setup as already initialized preserves the
intended isolation; the independent production-entry test retains the real
initialization path. The repaired floor/hand/entry selection passed all 16,
zero skips. Commands used `tools/testing/maven_queue.py -Dmse=off` and
`-Ds3k.rom.path=$ROOT/s3k.gen`. This is focused validation; the change-based
plan selects the full ordinary suite and guards, deferred to combined campaign
validation after remaining implementation.

A production capture at native width ran 180 frames with neutral input and no
deaths, ending at Sonic `$360,$CD`, camera `$2C0,$20`. Video decode and still 90
were inspected. Durable work-in-progress files are under
`$HOME/Videos/OGGF/s3k-dez-bring-up/106-final-entry-wip-320/`. The planet/body
presentation is not certified: retained-plane rendering and subsequent event
updates still require connection.

### Connected background stages and continuation counters (after `ddf517a54`)

The production ScreenEvents pass now publishes the camera-copy and boss-plane
words, advances `DezFinalBackgroundEvents`, applies immediate chunk mutations
without invalidating retained cells, and services the zone's art jobs after the
root retires. Shake setup uses the level frame clock and leaves its result for
the next screen pass. Initial Plane A refresh resolves native row-0 aliases at
FG rows 4/31 before writing the retained name table. Rendering still does not
consume that table; Plane B's moving floor and hole redraws remain unconnected.

`TestDezFinalScreenEntry.productionRunReachesHandsAndRetainedPlaneStagesThenReplaysAfterRestore`
holds right for 410 production frames, reaches window `$2C0`, background stage
`$10`, two hands and six fingers, then checks state bytes and player position
across a 12-frame restored replay. No forced event-state writes are used.
The shared continuation helper existed, but only LRZ called its destination
restore; DEZ now calls it at foreground stage 0. The production destination
test checks consumption, 37 rings, the restored running timer and no second
restore. The timer expectation includes the subsequent ordinary-frame tick.

A 420-frame native-width capture (right held, no deaths) is stored at
`$HOME/Videos/OGGF/s3k-dez-bring-up/107-final-hands-wip-320/`. Still 380 was
inspected: the missing boss-plane rendering is visible, so this remains an
implementation diagnostic, not visual-match evidence.


### Retained rendering and widescreen entry (2026-09-23)

After `ddf517a54`, the final-object/mandatory S3K selection passed 152 cases,
entry/scroll/camera selection 31, background/counter/cache selection 28, and the
revised planet projection selection 26; all had zero skips. Commands used queued
Maven with the absolute S3K ROM. These are focused selections, not a full-suite pass.
Capture 111 at 800px completes 1200 frames with no hurt/death. Capture 108 at 320px
and the wide route differ only by camera X in recorded state. The original sky
is extended from ROM pixels above the native `$E0` split; floor scrolling remains
independent. Capture 112 subsequently verifies the body margins; its native centre matches capture 108 at four inspected frames. Full native references,
rejected capture 109/110 details and commands are in the owning plan.


The final body-margin/cache selection passed 22 tests, zero skips, including a
one-pixel native-view boundary regression. Capture 112 at 800px completes 1200
frames without hurt/death; full decode passes. Frames 190/600/1000/1199 match
capture 108's native 320px centre pixel-for-pixel, while the added margins reveal
the authored boss instead of blank retained cells. These remain entry/hand-phase
captures, not a complete fight recording. A subsequent controller-only probe
lands seven core hits before falling; no engine tuning was made for that input.


The next controller attempt defeats the core: hit eight is observed at probe
frame 11806, and the ship chase continues to the 15000-frame limit without death.
The preceding seven-hit fall remains a rejected input attempt, not a physics fix.
Ship defeat and live outgoing transition are the remaining route frontier.


Final escape follow-up after `e2120af4d`: 40 focused cases pass, zero skips,
including real explosion-child execution and owner-link rewind plus the finite
$80-count branch. A direct native-width controller-only route (solo Sonic,
200 initial rings, seven Super Emeralds) completes all phases and loads DDZ at
frame 14458. Full incoming DEZ2 continuity, widescreen/team/donor breadth and
whole-route rewind remain open; this does not certify the act.


Support carry correction after `961a04516`: native `loc_5A860`/`loc_5A8C4`
pass post-move X as the carry reference. A real grounded-rider regression
reproduced an erroneous $20 displacement (expected304, actual336), then passed
with horizontal carry disabled through the existing solid contract. The queued
arena-floor, screen-entry, boss-controller and escape-ship selection passes
38 cases, no skips. Capture113 and its route predate this correction; corrected
route replay is pending. The configured proportional widescreen deadzone remains
intentional and is not overridden to manufacture identical controller outcomes.


Destination projection regression (after `37cba17bc`): a short real final-DEZ→DDZ
load passes at320 but fails at800 with camera -240 instead of0. The final-arena
projection was reading the previous runtime during destination camera init.
The provider now also checks the destination zone/act; verification is pending.
The reusable `DezFinalRouteAuthorTool` preserves the successful controller-only
method with explicit ROM/width/output arguments, no private runtime API expansion
and no gameplay writes after boot. It is an input author, not a parity oracle.

The destination-framing selection subsequently passed30 cases without skips
(`TestDezFinalScreenEntry`, `TestNativeArenaCameraFraming`, `TestS3kDdzColdRoutes`).
Capture115 verifies the corrected actual800px final-DEZ→DDZ load and initial
flight, with no death and exact replay of the authored state. Full widescreen
DDZ completion and other incoming-route breadth remain open.


### Incoming DEZ2 encounter chain (2026-09-23)

`TestDezIncomingFinalRouteCapture` native320 passes1test with zero failures,
errors or skips at22:29:25 BST on b6c1147a2 plus campaign edits. Positioned
DEZ2 ($34B0,$300), solo Sonic, donor off, boot-only200rings/sevenSuperEmeralds
continues through actual final-arena and DDZ loads without reseeding. The
21102-frame BK2 independently replays without death, matching all20862 author
rows before its240-input DDZ tail. Eight whole-registry restore/45-input replay
spots cover hands, core, escape ship and live destination flight. Captures116/117
show the two handoffs; see the [campaign audit](../../audits/2026-09-22-sk-zone-bring-up.md).
This closes that native positioned continuity row, not cold DEZ2 traversal,
complete incoming DDZ combat, native parity or roster/donor/lifecycle breadth.


Two-width incoming follow-up: queued `-Dtest=TestDezIncomingFinalRouteCapture`
passes2cases, zero failures/errors/skips,22:34:53 BST (52.002s Maven). Both320
and800 verify every registry key at all eight restore/45-input replay spots.
The wide21109-input movie independently matches all20869 author rows, no deaths
or follower; capture118 fully decodes and stills20582/21050 were inspected.
The remaining240inputs show actual DDZ flight. No gameplay change was needed.
Complete incoming DDZ combat and cold DEZ2 traversal remain separate open rows.


Complete incoming DDZ verification now passes at320/800: queued Java21 with
absolute S3K ROM, `-Dtest=TestDezIncomingFinalRouteCapture test`,2cases, zero
failures/errors/skips, BUILD SUCCESS22:43:32 BST (62s Maven). The30918/31531
controller inputs run from the positioned DEZ2 boss through the final arena,
both DDZ phases and actual $D01 request, without deaths or reseeds. All11
required spots per width compare every registered key on restore and45-input
replay, including DDZ body damage, chase wrap and defeat. The11-family child
spawn regression plus59 mandatory S3K checks separately pass70cases, no skips
(22:42:16 BST). Earlier freshSuper route cases also pass; these are focused
checks, not the combined campaign suite. Wide incoming completion video is
`$VIDEO_ROOT/ddz-bring-up/campaign-20260923-incoming-dez2-completion-800/capture.mp4`:
31531state rows, no deaths/followers,7finalrings,1531filmed frames, full decode
passed;30369/31291/31530 inspected (last is white exit fade). It predates the
recreation-only fix, which does not run during normal forward playback.
Cold DEZ2 traversal, roster/donor breadth, history isolation and native whole-scene
matching remain open. Ending/credits remain excluded.

## Cold ordinary-team completion (2026-09-24)

After `d946b8eb0`, `dez-sonic-tails-cold-ending-320.{script,bk2}` preserves54786
ordinary controller frames from cold DEZ1 through both main acts, all six final
fingers, eight core hits, eight escape-ship hits and the real zone13/act1 ending
load. No position, ring, health, emerald or transformation override is used;
Sonic+Tails remain the live roster and there are zero deaths. With no emerald
setup the production dispatch selects the ordinary ending, not DDZ. Ending and
credits implementation remains outside this campaign's original stop line.

`TestDezIncomingFinalRouteCapture#coldOrdinaryTeamClearsHandsCoreAndEscapeShipAndLoadsEnding`
passes with31 final-sequence full-registry checkpoints, exact immediate restore
and45-frame replay, all phase/hit assertions and the destination load. Earlier
independent route tests own the main-act replay spots. Command: queued Maven
`-Dmse=off -Dopenggf.test.gl.native=true -Ds3k.rom.path=$PROJECT_ROOT/s3k.gen`
`-Dtest=TestDezIncomingFinalRouteCapture#coldOrdinaryTeamClearsHandsCoreAndEscapeShipAndLoadsEnding test`;
1 test, zero failures/errors/skips,43.40 seconds,63 seconds including compilation.
This is focused validation; combined campaign checks remain pending.

The first ordinary continuation cleared hands/core but fell behind the chase
floor after two ship hits. Approaching each ship hit from its right and braking
left before contact keeps the rebound forward; this is controller strategy,
not an engine change. The first new test incorrectly counted freshly allocated
children's pre-init zero property as defeat; the oracle now waits for production
eight-hit initialization before counting damage.

`$VIDEO_ROOT/s3k-dez-bring-up/campaign-20260924-cold-final-ending-320/capture.mp4`
shows53640–54829, including the final three hits, defeat and ending arrival.
The54830-row state stream has zero deaths; stills53720/54300/54550/54810 were
inspected and the whole video decoded without error. This is engine presentation
evidence, not matched native pixel parity. Remaining width/roster/donor/native
and lifecycle obligations are unchanged.


### 2026-09-25 — ordinary cold completion revalidated after spike correction

The [Act2 follow-up](s3k-dez-act2.md#2026-09-25--cold-routes-repaired-after-native-spike-initialization-correction)
records the failed old input, ROM attribution and controller-only repair, based
on `3881f549a`. The actual final-stage load now occurs at40315 (40316 input
frames), and the ordinary ending loads at54691 (54692 frames). Final input is
spliced at that production load; no continuation state is supplied or replaced.

Java21 / native GL / the absolute S3K ROM, with
`python3 tools/testing/maven_queue.py -Dmse=off -Dopenggf.test.gl.native=true
-Ds3k.rom.path=$S3K_ROM '-Dtest=TestDezColdRouteCapture#coldIncomingActTwoDefeatsGravityBossAndLoadsFinalStageWithoutTransformation,TestDezIncomingFinalRouteCapture#coldOrdinaryTeamClearsHandsCoreAndEscapeShipAndLoadsEnding' test`
passes both tests, zero failures/errors/skips. The first verifies eight enemy-
published gravity-boss hits,59 full-registry replay spots and final-load history
isolation. The second verifies all six fingers, eight core hits, eight ship hits,
31 full-registry replay spots, no death/transformation and the real zone13/act1
load. Together with the four shorter changed Act2 routes, this repair passes
six tests and190 replay spots. This is focused route validation; combined
campaign validation, native whole-scene acceptance and remaining breadth remain
open.

With seven Super Emeralds declared at the original DEZ1 boot, the same cold
route reaches DDZ instead at54691. Appending the fresh-DDZ input directly does
not complete the incoming fight: it exhausts rings at64520. The actual inherited
flight state requires its own controller route; fresh or positioned completion
must not be presented as full cold incoming completion.

## Ordinary solo Sonic cold ending route (2026-09-25)

At `c03dc4170`, input-only authoring now reaches the ordinary ending from cold
DEZ1. `dez-sonic-solo-cold-ending-320.{script,bk2}` has64477 inputs, native320,
Sonic alone, donor off, no position/ring/emerald/boss seeds. Final-stage load is
50993; core hits55625,55919,56238,56625,56937,57356,57660,58059; ship hits58813,
60465,61420,61748,62276,63567,63795,64190. Actual ending load64476 reaches
zone13/act1 at96/300 with no follower or deaths. Ending/credits simulation
remains outside the original scope.

Rejected inputs: later Act2 waits were shortened while preserving the original
certified route separately. An early broad wait trim missed timed bridges; a
second missed the spring shaft. Repaired trim004 saves2728 inputs to the final
stage. Final002 still timed out with3 core hits left; attacking any exposed core
in final003/004 died during the late beam phase. Prioritizing collidable fingers
in005 did not help. Attack within the first100 beam frames in006 defeated the
core, but its post-hit retreat fell off the collapsing floor. Final007 instead
runs/jumps to the surviving floor after core defeat and completes the chase.
These are controller choices, not engine timing or boss-state changes.

`coldOrdinarySoloSonicClearsAllFinalPhasesAndLoadsEnding` adds68 full-registry
restore/45-input replay spots over shortened Act2 waits, incoming final stage,
fingers, every core/ship hit, collapse and exit. It asserts18 finger health
cleared,8 core hits,8 ship hits, ordinary solo identity and the real ending load.
Queued Java21/DISPLAY=:0 verification on `c03dc4170` plus the fixture:
`python3 tools/testing/maven_queue.py -Dmse=off
-Dtest=TestDezIncomingFinalRouteCapture#coldOrdinarySoloSonicClearsAllFinalPhasesAndLoadsEnding
-Ds3k.rom.path=/absolute/path/to/s3k.gen test`:1 test passed,0 failures/errors/skips,
1:55 Maven. All68 windows and actual ending load passed.

Fresh `$HOME/Videos/OGGF/s3k-dez-bring-up/campaign-20260925-sonic-solo-cold-ending-320/`
replays all64477 inputs independently; every row matches the author on20 recorded
state columns (input formatting excluded). No deaths/follower. Video55000–64476
has9477 frames,60fps,157.95s; full decode passes. Core-defeat58060 and ship-hit58813
stills inspected. This is engine presentation, not native pixel parity. No runtime
code changed for this route; its focused behavior/replay test is the local check.
The full campaign broad run and remaining roster/native/lifecycle obligations
still precede integration and delivery.


## Ordinary solo Tails cold ending route (2026-09-25)

On`33a5b0e21` plus test/input additions, the ordinary native320 Tails route now
clears cold DEZ1/DEZ2 and all final phases through the actual ending load.
`dez-tails-solo-cold-ending-320.{script,bk2}` contains68266 controller inputs.
No position, ring, health, emerald or timer setup; no donor, follower or death.
Final entry58339; core's killing hit65104 (observed by the controller65105),
ship's killing hit67978 (observed67979), actual ending zone13/1 at68265.
The camera/floor/hands/core/ship behavior is unchanged from`bac660ab4`.

The shorter controller route removes4127 exploratory wait inputs before the
Act2 boss. It preserves authentic input through each production interaction.
The boss load arrives4128 frames earlier because of the resulting encounter
phase. Reject stationary-coordinate-only compression as a general shortcut:
short001 died35930 and short002 missed the first down-hub press. Short003
preserved that hub with200 settled inputs; short004 cleared the final hands
and four core hits before timeout65528. Short005 plus the existing read-only
final controller cleared every phase. No timer or gameplay changes were made.

Fresh capture at
`$HOME/Videos/OGGF/s3k-dez-bring-up/campaign-20260925-tails-cold-ending-320/`
matches all68266 authored rows on20 state fields. No deaths or follower.
The final-phase video covers61500–68265,6766 frames at60fps (112.766667s),
passes full decoding, and has inspected standing-floor and last-ship-hit stills.
This is engine route/presentation evidence, not native input/pixel parity.

The new`TestDezIncomingFinalRouteCapture#coldOrdinarySoloTailsClearsAllFinalPhasesAndLoadsEnding`
checks84 whole-registry restore/45-input replay windows, all six fingers,
eight core hits, eight ship hits and actual ordinary ending load. Focused verification
on `33a5b0e21` plus these test additions passed: 1 test, 0 failures/errors/skips,
1:07 Maven, using Java 21, DISPLAY=:0 and the explicit root S3K ROM. Command:
`python3 tools/testing/maven_queue.py -Dmse=off -Ds3k.rom.path=$PROJECT_ROOT/s3k.gen
-Dtest=TestDezIncomingFinalRouteCapture#coldOrdinarySoloTailsClearsAllFinalPhasesAndLoadsEnding test`.
The independent 56-window Act2 test already passed. Native full-scene, breadth/lifecycle and
campaign integration/push obligations remain open.


## Cold solo Sonic800 ending route (2026-09-28)

Base`fe5b7ff44`, isolated`feature/ai-dez-wide-ending-route`. The new
`dez-sonic-solo-cold-ending-800.{script,bk2}` preserves60,298 ordinary controller
inputs from cold DEZ1 through both main-act bosses, all six final fingers,
eight core hits, eight escape-ship hits and the actual ordinary ending load.
Native Sonic solo,800px,donor off; no position, ring, emerald, timer, boss-health
or clock seeds. No deaths. Final-stage load50371, core killing hit57136,
ship killing hit60010, actual ending zone13/1 at60297. Controller observation
logs report health changes one input later than the damage-producing step.

The longer Act2 fixture remains independent. Its final continuation hit the
real timeout at57804 (`LevelState.isTimeOver=true`,36000 timer frames).
The completed route saves3072 Act2 inputs: it proceeds directly from the lower
teleporter to the energy bridges, times the upper Spikebonker jump, and waits
on solid floor before the tilting bridge to avoid a projectile interception.
Blind stationary-wait cuts broke later interactions; a shorter launch-ledge
wait reached the boss but did not reproduce its damage sequence. A controller
that stayed near the teleporter centre did not clear the native release window;
an explicit leave/re-enter controller cleared it but took longer. Those trials
were rejected. No runtime changes or timer exceptions were introduced.

The existing`DezFinalRouteAuthorTool` in`cold-solo` mode authored the final
encounter from the real handoff. Its ordinary buttons were frozen and independently
replayed; the tool's live observations are not runtime rules or trace hydration.
`TestDezIncomingFinalRouteCapture#coldWideOrdinarySoloSonicClearsAllFinalPhasesAndLoadsEnding`
adds177 whole-registry restore/45-input replay checkpoints, two cycles each,
including the changed Act2 traversal and every final phase. It checks all required
hits, native roster/width, and nonempty outgoing live history plus frame-zero
isolation at both full loads. The incoming callback fade at50372 is explicitly
non-rewindable under the existing`FadeManagerSnapshot.isPoisoned` and
`GameLoop.isRewindBlocked` contract; the test asserts rejection there and full
restore/replay at50500 after the fade clears. The corrected candidate run passes
12 tests,0 failures/errors/skips,1m18s; all177 two-cycle checkpoints and both live
load-history checks pass. Earlier60 unaffected native/loading checks passed.
Delivered source`0114dfdfb`, integrated`8cebbd847`. The destination complete-route
test passes (0 failures/errors/skips,1m18s), including all177 two-cycle windows
and both load-history checks. No runtime code changed.

Fresh capture on`fe5b7ff44` matches all60,298 authored rows on20 state fields
(input text formatting excluded), with no deaths. External
`campaign-20260928-sonic-cold-ending-800/capture.mp4` covers50300–60297:
9998frames,60fps,1600x448,166.633seconds. Full ffmpeg decode passed;
54150,57150 and60020 inspected for core/floor and ship-defeat presentation.
This is engine route evidence, not synchronized native pixel parity. The ordinary
ending load is the accepted stop; subsequent ending/credits content is not added
to scope. Remaining donor/roster/lifecycle and native-scene obligations remain open.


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

### 2026-10-13 — ending ownership and incoming DDZ requalification

The finish lane keeps positioned DEZ2 starts separate from cold DEZ1 routes.
The current DDZ authoring outputs are rejected pending the shared fresh-entry
counter correction: the outgoing DEZ ring counter must not become extra DDZ
energy before native `loc_8160A` adds50. See the
[DDZ dependency evidence](s3k-ddz.md#2026-10-13-incoming-suffix-dependency).
No controller fixture is qualified from that surplus-energy execution.

The four ordinary cold routes (native320 Sonic team, Sonic solo320/800,
and solo Tails320) still need qualification against the coherent native ending
implementation. Their hands/core/ship hit counts, route restore/replay windows
and existing load/history boundaries remain required. The previous endpoint
`(96,300)` is an unclaimed header-entry position, not the native rescue owner:
`Obj_5D8BC` claims raw P1 coordinates `($100,$E0)`, full object control and
clears `Player_2`. The load-producing tick can legitimately leave assembly
pending until the next ordinary capture step consumes `loc_6468`; no same-tick
position fitting is appropriate. The destination checks will require live
main/camera identity, released fresh/title ownership, native rescue ownership,
typed no-emerald progress, follower removal and the Tornado release/catch with
bounded forward execution and full-registry replay. This is the current
verification obligation, not a completed ending-route result or native pixel
acceptance.

Provisional uninterrupted full-drawing prefix probes on the reviewed counter
candidate independently preserve every original movie button and add only
a120-input neutral observation budget after it. Native800 solo Sonic remains
alive through60298 original inputs: actual D01 parks P1 at`(0,0)` on60297 and
the next ordinary input60298 releases header`(96,300)` with0 rings. Native320
solo Tails does the same on68265/68266 after68266 original inputs. With the
old placeholder ending still in this compiled snapshot, neutral continuation
falls to floorY1196/1200; this is not native rescue acceptance. No movie edit
or gameplay seed is used. The same unchanged-prefix probe also reaches D01 alive for native320 Sonic
team49447/49448 and solo Sonic60919/60920. Native ending qualification remains
pending; these four observations use the old placeholder snapshot.

The final source checkpoint is intentionally outside the rewind contract.
Two independent cold native800 Sonic sessions replay the same60297-input
prefix (through60296) and capture equal `FadeManagerSnapshot` values:
`FADING_TO_BLACK`, frameCount20, RGB`(1,1,0.85714287)`, alpha0, BLACK,
holdDuration0/holdFrame0, FPC7, increment0.14285715, duration21,
exactToFadeDuration=false and hadPendingCompletion=true. Both are source
zone23/act0, request13/1, levelFrame9914, P1`(13181,131)` with15 rings,
fresh/title=false and inactive/rewindBlocked/poisoned=true.

Uninterrupted input60297 loads zone13/act1, levelFrame0, parks P1`(0,0)`
with fresh/title=true and retains15 borrowed presentation rings;60298
releases assembly, enters levelFrame1/header`(96,300)`, clears rings and
releases inactivity/rewind blocking. A raw restore of the identical source
checkpoint deliberately clears its transient callback:60297 only advances
to HOLD_BLACK/frame21/holdDuration1/holdFrame0;60298 reaches NONE/holdFrame1.
Through60300 the source remains zone23/levelFrame9914/request13, inactive
and rewind-blocked. It does not restart the fade or deliver the lost load.

`GameLoop.isRewindBlocked` already excludes pending completion callbacks and
fresh assembly; `FadeManagerSnapshot.isPoisoned` and callback-clearing restore
express the same contract. `GameplayInputBranchTool` formerly checked only
LEVEL mode before raw restore. Its new checkpoint guard rejects either
poisoned fade or parked fresh assembly before any branches or restore. The
focused guard cases remain queued with the ordinary routes. Use a released
destination checkpoint or a pre-fade source checkpoint; callback serialization,
route-input extension and native timing changes are not justified.

The seven existing incoming scenarios now continue from their actual boss
load through native rescue, reunion, credits and the terminal post object,
then issue controller Start and require the production title handoff. The
three Super-emerald DDZ scenarios additionally require the actual AIZ return.
The four ordinary cold scenarios retain hands/core/ship hit counts and every
existing world replay spot; the DDZ scenarios retain their eleven semantic
spots and add source/destination live-history isolation. Native plane release,
plane catch, credits and terminal readiness each receive a45-frame complete
registry restore/forward replay outside callback-bearing fades. Their bounded
semantic continuation performs no scene, timer or progression seeding.

Current `test-compile` completes successfully at16:52:31 BST (67 seconds),
including the coherent ending source and its read-only terminal readiness API.
The unchanged focused requests for these seven scenarios remain queued; no
continuous ending or title-return result is claimed yet.

The corrected production `GameplayInputBranchTool` also cold-replays the
unchanged native800 Sonic prefix through60296 on the coherent ending/counter
candidate. At the same checkpoint it exits1 with the explicit callback-bearing
fade error before creating any candidate products or invoking raw restore
(16:56:08 BST). The coherent ending source correctly requests fade-to-white;
the earlier exact two-arm witness above used the old fade-to-black placeholder.
This production exploration validates the tool rejection, not a JUnit pass
or completion of the still-queued continuous route.


### 2026-10-13 ordinary composition gate

The unique request37588 completes at17:52:06 BST on local`f831748bb` plus
coherent ending delta`93da7b51` and owned route/helper checks. Selector
`-Dtest=TestDezIncomingFinalRouteCapture#coldOrdinary*,TestGameplayInputBranchTool,TestGameplayInputBranchToolHeadless`
executes9 cases with the absolute supported ROM property:4 checkpoint-tool
cases and2 headless branch cases pass, while all3 selected ordinary cold
routes fail their retained immediate zone13 endpoint assertion with actual
zone23. All earlier hands/core/ship hit counts and world replay spots complete.
There are3 failures,0 errors and0 skips. `coldWideOrdinarySoloSonic...` does
not match this selector and remains independently unqualified.

The current test continuation uses its existing64-neutral native transition
budget before requiring actual D01 ownership, coordinates, roster, typed
progress and continuous terminal Start/title. An unreleased input endpoint
must retain the actual source request13/1 and callback-bearing fade; raw
world checkpoints must have nonpoisoned fades. Neither an arbitrary endpoint
coordinate nor altered movie inputs are accepted. The exact submitted-input
fade state and changed four-route qualification remain pending; no runtime
correction is inferred from these endpoint-only failures.


The current combined source includes coherent ending projectiondelta`92baba50`
(all11 before/after hashes verified) and final owner/native-clear delta
`f115d262` (11 prior-file guards and5 before/after hashes verified). Foreign
ending files remain outside this lane's staged work. Combined `test-compile`
passes18:15:23 BST in73 seconds. The new actual ending owner gate includes
immediate native dynamic-object clear and a pure routine0 render offset reset,
so earlier composed world results are not silently reused as current evidence.
The corrected ordinary selector explicitly includes all four methods:
`-Dtest=TestDezIncomingFinalRouteCapture#coldOrdinary*+coldWideOrdinary*`.
That unique request58747 remains queued; actual continuation results and
exact pending-input endpoint phase will be recorded after it runs.


The explicit four-method request58747 executes18:24:16 BST in62.69 test
seconds:4 cases,1 failure,0 errors/skips. Native320 Sonic team, solo Sonic
and solo Tails all pass the actual cold boss→rescue→reunion→credits→terminal
Start/title composition, including every original hit/world checkpoint and
the four semantic ending replays. Their unchanged input endpoint is still
source23/act0: `HOLD_WHITE`, frame21, RGB`(1,1,1)`, holdDuration1/holdFrame0,
hadPendingCompletion=true. The remaining native white hold owns the load; the
bounded ordinary continuation correctly consumes it without any input or
runtime fit.

The800 solo also clears every original hit/world checkpoint and both incoming
load/history checks, then fails its retained fixed `endingLoad == 60297`
assertion with actual−1 because the submitted movie ends before that white
hold completes. This is the same invalid host-dispatch assumption, before
its actual ending helper. The corrected check requires the live native white
owner and exact13/1 source request, then actual bounded D01 load/history
isolation and continuous terminal handoff. Only that failed wide method needs
a fresh rerun. The three native320 results are bounded composed-route passes,
not every-width/donor/team certification or native pixel acceptance.


The isolated failed800 method rerun20699 passes18:28:21 BST:1 test,0 failures,
errors or skips,31.43 test seconds. Exact selector:
`-Dtest=TestDezIncomingFinalRouteCapture#coldWideOrdinarySoloSonicClearsAllFinalPhasesAndLoadsEnding`.
The white hold remains exact at the unchanged movie endpoint; the common
helper consumes its actual callback and requires the native D01 destination,
recorded source-timeline retirement, live P1/camera/follower/progression
ownership and complete rescue→credits→terminal controller Start/title.
Together with the three320 cases that passed in58747, all four selected
ordinary cold scenarios now have continuous actual ending qualification.
The changed three incoming DDZ scenarios also pass3/0/0/0 in27637 at18:27:24.
This is bounded seven-scenario composition from actual incoming bosses, not
joined direct-ending boots or complete donor/team/viewport/pixel certification.
The unchanged branch tool guard4 and its headless controls2 passed in37588;
short native DDZ entry/restore and inherited flight cases pass4/0/0/0 in8998.

## Native single-fade retiming (2026-10-15)

8179ccd80 stopped `GameplayCaptureSession.step` from advancing a runtime-ready
loop's FadeManager a second time. Movies authored before it budget half of each
frozen fade-out (11 of the native 22 frames, during which gameplay and object
VInt do not advance), so their later inputs landed early. `FadeWindowRetimeTool`
(41405e073, 5333aece6) measured each owned frozen window in the production harness,
inserted the native remainder as repeats of the held input and verified every
movie by one uninterrupted replay with no death. On the LRZ Knuckles and Tails
chains the retimed rows equal the 22d5e6ffc rows shifted by the inserted frames,
VInt included (0 differing rows). Test frame constants move by 11 at and after each
old load frame. Base: Root ef61a560f; no runtime behaviour changed.

| Movie | Old SHA-256 | New SHA-256 | Windows `start:native→+inserted` | Frames | New full loads | Verified end |
|---|---|---|---|---|---|---|
| `dez-sonic-tails-cold-ending-320.bk2` | `cd6914dc19cbcc248bee3c51a7c9e6a5a6d70e8ae33d353e035643829b7a59bd` | `45124d5f5428822ccd0714b57b1edc9ea395f71c2c14aa9d8a20c86ed379e9fe` | 40304:23→+11 | 49459 | 14230, 40326 | 12659,125, 11 rings, zone 23/0 |
| `dez-sonic-solo-cold-ending-320.bk2` | `8cdf5840c8a8b3418a12a799312bc734251f3a6806ddae768ccb1a22f6f2a013` | `7a1287733ed5c9a72af0e053058d2d8ad9c729f500e694aac7cbd32e73bee933` | 50982:23→+11 | 60931 | 22332, 51004 | 13181,131, 12 rings, zone 23/0 |
| `dez-sonic-solo-cold-ending-800.bk2` | `24f169c0e4ccd9c5ce65764fe90147c1774975e3b3c060e35d3a537c3165b18a` | `aa3a5a4df336f2dc5320e769ff24556a8fe56fd5e4b9a4aec7cadcfa5f20c842` | 50360:23→+11 | 60309 | 19889, 50382 | 13181,131, 15 rings, zone 23/0 |
| `dez-tails-solo-cold-ending-320.bk2` | `6afdb54cc7b02f637b8bebe73355a0602831f3afacf1d2505a0242242e23245b` | `f24840e50eb0847f24b2d0c4beecd69ae68bc9ada88c79cf8432edecd0c0b8ee` | 58328:23→+11 | 68277 | 28320, 58350 | 13181,131, 11 rings, zone 23/0 |
| `dez2-through-ddz-320.bk2` | `dc8fc357759598e7c8df9209ec7a10e25b77ea00e57eed8e4f1d3c559fc0e699` | `90c6d1b943c89a450b78c758f518cad7eb418e43ac4a4aac46d29e906c19591a` | 6818:23→+11 16755:22→+11 | 27144 | 6840, 16777 | 22954,256, 10 rings, zone 12/0 |
| `dez2-through-ddz-800.bk2` | `962ebd2045dd75f13a904485de728231acc80b45883f342dee1ae46bac07ea39` | `5d5ca7eb6eb2b2e945e90b5a54dfc28f571eeea559b935bf1e4d36ccf2115698` | 6823:23→+11 16760:22→+11 | 27246 | 6845, 16782 | 23472,254, 10 rings, zone 12/0 |

Validation on ef61a560f plus the retimed fixtures (`TestDezIncomingFinalRouteCapture`), focused selectors through
`tools/testing/maven_queue.py` with the S3K ROM: run `cold-fade-verify` (Maven
Finished 04:15:51Z) passed `TestDezIncomingFinalRouteCapture` 7/0/0/0,
`TestDezSoloActTwoColdRouteCapture` 4/0/0/0, `TestLrzActTwoColdRouteCapture` 2/0/0/0,
`TestLrzTailsColdRouteCapture` 4/0/0/0 and the fade rows of `TestLrzKnucklesColdRouteCapture`
and `TestSszSoloColdRouteCapture`; run `cold-joined-retimed` (Finished 04:21:19Z) passed
`TestS3kHpzJoinedColdRouteCapture` 2/0/0/0 (pair 66 spots, HPZ 52947/52948, SSZ1
67037/67038, release 67211; Knuckles 27 spots, HPZ 49297/49298, SSZ2 50160/50161,
release 51586). That test's LRZ live-history tail now starts 36 frames before the HPZ
load (14 live frames before the native 22-frame fade-out). Rows still red there are
not fade timing and are owned elsewhere: the Knuckles act-2 restore at 37130 and the
LRZ boss sidekick overlap parity at 47471 (rewind-snapshot rows) and solo Tails' SSZ1
opening camera (behaviour row). No skips.


## Native final-scene terrain residency and ScreenInit clear — 2026-10-17

The original maintained `TestDezIncomingFinalRouteCapture` class is unchanged
(SHA256 `63ce204f11b62724a6a40c6088fc62a79541362f99d831c959792e76c3ac188b`).
On base271457 plus reviewed native carry/ScreenInit changes, run54531 completes
**7/0F0E0S** at21:05:15UTC, queue0/Maven2m11s, JUnit108.6s. This requalifies
its existing positioned incoming320/800, cold soloSonic320/Tails320/Sonic800,
ordinary team and emerald-team cases with all original death/phase/end/replay
assertions active. Earlier128-only and known16+128 candidates both had five
deaths (solo60811/Tails67976/wide60189/incoming16647/16652); they are historical
failed epochs, not remaining failures of this tested composition. No movie changed.

Independent short controls qualify public DEZ2->final native fresh continuation:
all actual ROM128 bytes, target-written414 known16 groups, retained414..765
groups and final target collision `$09CFC0/+1`, with unknown capacity distinct
from native zero writes. Cold/manual/nonmatching/REQUESTED-prepared negatives
remain explicit; no independently executed LOADING-prepared negative is claimed.
Captures/replays begin after the intentional fresh-load history reset.

Separate first-production-ScreenInit cold/public-continuation controls authenticate
the complete ROM clear and preserve all meaningful prefix/resources. Two forced
world recreations/forwards and a declared legitimate later BGedit/idempotence
control precede the final full `$FF80F8..$FF8FFF` clear assertions. Actual old-red
76475:2intendedF at FF80FF; affected74516:122pass/0skips including15ScreenEntry
cases and all `$F08` assertions; fresh5039:5exactsource/APIguardspass.

The first production ScreenInit cases also check `DEZ3_ScreenInit`
(sonic3k.asm:120291-120315) copying the FG row-0 pointer into FG and BG rows 4
and 31 before the clear. Cold and native-continuation entry both check all four
encoded words, flattened cells, collision reads and edits through every alias.
Full-world restore covers both initialized and uninitialized layouts, with
two forward replays from before screen init. Native whole-route descriptors,
pixels and clocks, broader route/lifecycle products and additional cold campaign
coverage remain open.
[Source hashes, exact commands and failed hypotheses](../../audits/trace/2026-10-14-s3k-monkey-dude-sst.md#dez-screeninit-unused-encoded-layout-owner-source-and-independent-red-design--2026-10-17).

## Object-pipeline performance follow-up (2026-10-22)

Beam particles, fireball emitters/fragments and dying fingers use live owned-slot dereferences, preserving empty-slot zero positions, replacement occupants, animation/lifetime and rewind behavior. The affected focused owners are `TestDezFinalMouthSequence`, `TestDezFinalFireball` and `TestDezFinalHand`.

The [query/allocation audit](../../audits/performance/2026-10-22-native-object-query-performance.md)
and its companion implementation records own exact tested states, commands and
remaining delivery checks. These local checks do not close inherited viewport,
donor/team, full-route, load/respawn, audiovisual or whole-world rewind products.

## The core's final hit

[The burst test](../../../../src/test/java/com/openggf/game/sonic3k/objects/TestDezCoreExplosions.java)
isolates the explosion sequence which the final core starts on its
last hit. Two other controllers follow the body. They cannot stand in
for the core's controller because it runs from another slot and follows
a different centre. The core's controller calls the shared generator
only after it has a slot for an explosion.

The check covers the first two explosions, the core moving between
them, removal when the core retires and a destructive rewind through
that sequence. It uses a sinking boss and an exposed core. The approach
to the arena, the hand fight and the ending still need route coverage.

## Starting from level select

`TestS3kLevelSelectTitleEntry` uses Down and Start in the locked-on menu
to choose the final Death Egg boss (`$1700`). It checks that the title opens before
the first object pass, that the pass has run by the time control returns,
and that 120 further updates stay in the selected stage.

Previously the first pass reached loc_7FD9E (sonic3k.asm:171030-171037)
before the title had used the four art requests available to it. The
fourth title request then overflowed the queue. The cartridge waits at
loc_62CC (sonic3k.asm:7769-7780) before setting up the stage at
loc_6310 (sonic3k.asm:7788-7796). The first stage object pass follows
at loc_6468 (sonic3k.asm:7880-7885).
The same test covers both Doomsday choices and Hydrocity Act 1.
It stops before the fight ends and leaves the separate route checks in place.

## Boss explosion art

The fingers, the core and the escape sequence all use the same renderer.
`TestS3kBossExplosionArt` loads the final arena and checks that the renderer
tracks the patterns at `$500` when loc_7FEC6 (sonic3k.asm:171146-171151)
loads them. A separate capture checked visible bursts in normal play and
Boss Rush at 320 and 400 pixels, including a rewind in normal play.

## Escape ship

`TestDezCoreExplosions` checks the final hit before and after a rewind
for both Robotnik and Egg Robo. It checks when the ship can take damage,
when it returns and when it leaves at the end. The width cases cover
320, 352, 400, 528 and 800 pixels, including a published race at 800.
See the [widescreen exception](../../../S3K_KNOWN_DISCREPANCIES.md#death-egg-escape-ship-on-widescreen).

## Chest laser

At the chest, loc_80058 (sonic3k.asm:171312-171322) sets the layout base to
`$6C0` and the robot’s X to camera X minus `$40`. That gives a Plane A origin
of `$700` at sub_5A76C (sonic3k.asm:120637-120656). The native picture ends
at `$840`. Setup_TileColumnDraw (sonic3k.asm:102732-102746) wraps the
destination at `$800` while Get_LevelChunkColumn (sonic3k.asm:102836-102850)
still reads the next layout column. The four laser patterns therefore
continue beyond the robot’s 512-pixel window.

`TestDezFinalBeam` checks the tiles from the wrap to the right edge and
the last dangerous and first safe positions at 320 and 800 pixels. See
the [widescreen damage rule](../../../S3K_KNOWN_DISCREPANCIES.md#death-egg-chest-laser-on-widescreen).
