# S3K Lava Reef Act 2 coverage matrix

[Recorded route, December 2026](../trace/2026-12-14-five-game-trace-validation.md).
On a downward jump out of the turbine, the rider resumes the suspended walk
animation. On an upward jump the rider changes to spring. Test the orbiting
spikes on both camera approaches. Their anchors determine how long they stay
in the touch list, including the inactive half of their orbit.
Check both riders on the wall ride. A change of Sonic's art can hold
Tails for one pass. The solo Tails route also tests a powered run into a
breakable wall and a landing on the second of two collapsing bridges.
The first bridge must leave that new contact intact. In the older movie,
Sonic lands near the left edge of a vertical flame nozzle. That check
uses the full 24-pixel half-width of the top.

The boulder controller creates the positive P2 lock before the cutscene
starts. During both catch-up flights the CPU still steers Tails. On each
landing the recovery routine gives up movement and the lock stays active
until released by the script. `TestSidekickCpuControllerFlightAutoRecovery`
also checks raw controller input during and after that lock. The complete
movie segment includes the ensuing 21 initialization observations for
the boss load.

Rock side breaks (2026-12-02). Knuckles leaves active glide when a rock
breaks on side contact. The focused witness checks that the rock restores
the incoming speed, chooses the falling direction and preserves the current
mapping and collision radius. The powered Knuckles replay follows the falling
animation and movement through the next bonus-room request.
The [shared rock tests](s3k-aiz1-sonic.md#breaking-rocks-from-above)
check who keeps their speed on a side break. The `$F4` rocks in
`LRZ2_Sprites` (sonic3k.asm:203512-203514) keep their Knuckles restriction.

Retained title timing (2026-12-02). The Act 1 results object survives the
seamless reload and becomes the Act 2 title card. The powered Knuckles replay
verifies that the rings survive the results exit and reset on the title card's
movement gate. `TestFbzRomWorldPositionContract` checks that the screen-space
owner receives explicit timing without a coordinate offset. The matched AIZ
and FBZ offset checks exercise the ordinary transition path.

Title-owned enemy-art batch (2026-11-07): the [LRZ submission audit](../../audits/2026-11-07-lrz-enemy-art-submission.md)
records the missing native Fireworm-segments/Iwamodoki/Toxomister recipe for both
acts. `TestLrzEnemyKosOwner` proves admission, ROM order/destinations, completion
and restore/forward replay in both acts. The Knuckles `lrz_2` fixture is native
Act 1 despite its suffix: its results-art FIFO abort is resolved; the existing
row 604 mapping frontier remains. The Act 2 `lrz_3` witness retains its row 49 ring
frontier. Exact common-row comparisons add no ERROR on baseline clean rows;
newly reached suffix rows have no paired baseline. These bounded witnesses do
not renew the cold-route, viewport, donor/team or native pixel obligations below.

Routine selection update (2026-10-27): the reviewed full configuration products
and long cold-campaign qualifications in the [local budget record](../../research/2026-10-27-local-validation-cost.md#thirty-minute-local-command-target)
now require explicit `exhaustive-audit`. Short real contact, lifecycle and
restore/forward witnesses remain routine. Historical qualification rows retain
their original source/input scope; a current smoke pass does not renew deferred
cold reachability, accumulated route state or every replay window.

Game / canonical zone / act: S3K `S3K_LAVA_REEF_2`, engine zone `$09` act index 1,
ROM `Current_zone_and_act = $901`, SKL object set (`Sprite_ListingK`, SK Set 2).
Character routes: Sonic + Tails, Sonic, Tails (seamless arrival from Act 1, then the boulder
cutscene and `StartNewLevel $1600`) and Knuckles (`Obj_StartNewLevel` `$B3` at `($3FE0,$E0)` to
`$1601`). Owning plan: [LRZ bring-up](../../plans/2026-09-17-lrz-bring-up.md); starting inventory:
[LRZ placement inventory](../../research/s3k-zones/lrz-object-inventory.md).
Status: traversal families are implemented through slice 7 as of the 2026-09-22
continuation. Both exits and the boulder cutscene are implemented. Route certification
and the remaining breadth/lifecycle/native obligations are still separate gates.
The ordinary native320 Sonic+Tails cold Act1 route now reaches playable Act2
(2357,1980),zero deaths; see the [handoff evidence](s3k-lrz-act1.md#ordinary-cold-miniboss-clear-and-act2-handoff-2026-09-24).
The native320 Sonic+Tails route now completes Act2 and reaches the boss act
from cold Act1 in43761 inputs without a death. See the
[completion evidence](#ordinary-cold-act2-completion-2026-09-24). Solo Tails also completes
the cold Act1→Act2 route in53,259 inputs with96 Act2 restore/replay spots across
the middle and completion tests; see [Tails completion](#tails-cold-act2-completion-2026-09-25).
Ordinary solo Knuckles now also completes cold Act1→Act2→direct HPZ in52659
inputs with zero deaths; see [Knuckles completion](#knuckles-cold-act2-completion-and-direct-hpz-2026-09-25).
Broader products remain open.

Incoming: seamless `$900` handover, level select `$901`, star-post reload.
Outgoing: `$1600` (Sonic/Tails, with the Act 3 carry) and `$1601` (Knuckles, with `SaveGame`).

Widths / donors / characters / teams (support authority `LaunchProfile.sanitizedFor`,
same roster as HPZ and DDZ): widths 320/352/400/528/800; supported character/donor pairs
off x {Sonic, Tails, Knuckles}, S1 x Sonic, S2 x {Sonic, Tails}; teams: solo, Sonic+Tails,
S1 Sonic+Sonic duplicate, S2 Sonic+Tails, Sonic+Tails+Knuckles at 800.

Five claims are tracked separately and never aggregated: **implemented**, **cold-reachable**,
**rewind-verified**, **native behaviour matched**, **visually matched**. Nothing below certifies
the act.

Placement baseline (`TestS3kLrzPlacementCensus`): 455 placed objects, **zero remaining
placeholders** after traversal families, the boulder cutscene and exit;
281 live rings (282 records minus the leading `(0,0)` sentinel). Historical counts
were 281 at `035e48a58`, 188 before slice 7, 23 at `c708e1a2b`, and five at `87f0bf87b`.

The compatibility matrix verifies Act 2's ROM-backed skins, including its own
sinking rock, doors, buttons and swinging-spike-ball art. That does not establish
behavior at every placement; the remaining obligations below retain that distinction.

## Current route qualification (2026-10-13)

On common dependency `d9b11f7db` (from `8438d7040`),
`TestLrzKnucklesColdRouteCapture#coldKnucklesCompletesActTwoAndReachesPlayableHiddenPalace`
now passes the original 49,526-input cold movie and its full-registry
restore/forward checks. The HPZ endpoint X1069 remains unchanged. The combined
Knuckles/pair800 endpoint command passes two tests with zero failures/errors/skips
in 46.445 seconds Maven time. This closes the Knuckles fresh-boundary negative.

The native320 pair now passes
`TestLrzActTwoColdRouteCapture#coldTeamCompletesActTwoAndReachesBossActWithRepeatableWorldState`
on `f7d1aea0b` and the repaired controller inputs. The first36,318 inputs are
unchanged; ordinary jumps, braking and waiting navigate the corrected Toxomister
and placed flames. The43,761-input arrival remains296/1196 with six rings,
including native ring5 carry on the first released boss-act ScreenEvent.
The door6 assertion remains fully open: it moves from39980 (native rise63) to
40030 (rise64), with a full-registry restore/forward spot at that actual open
boundary. The focused replacement completes1 test with zero failures/errors/skips
(37.808 seconds Maven time); it replaces only the previously red arrival identity.

The full native320 pair, Knuckles and pair800 HPZ identities also pass in the
four-case boundary run; its sole arrival failure is resolved above. Tails now
qualifies the Act2 middle corridor independently:36,714 cold inputs,25 real
traversal full-registry45-input restore/forward spots,5497/1008 and two earned
rings. Native red-spring landing, flight/platform landings and both turbine
captures/releases are ordinary controller actions; six-frame braking and a
short wait avoid the real spike-ball pair before the endpoint. The old fixture's
exact ring1 becomes the newly observed positive ring2, not a zero-ring relaxation.
The exact middle replacement completes1 test,0 failures/errors/skips (31.133
seconds Maven time). The final53,259-input Tails completion preserves every
qualified middle input and reaches296/1200/ring1 in the playable boss act.
The real boulder admission at52507 satisfies `word_63B94`'s strict X/Y box;
source53057 remains object-controlled with zero rings and loads `$1600` at53058.
Doors8/5/6 remain required fully open at their actual retimed checkpoints.
All71 completion45-input full-registry restore/forward spots pass, including
both sides of the released load without replaying through its callback fade.
Together with the unchanged25 middle spots this establishes96 Act2 windows.
The final focused three-method selection completes3 tests,0 failures/errors/skips,
37.95 seconds in class (1:02 minutes Maven time) on parent `dd563ef67` plus
these route changes and the identical known checkpoint-guard dependency.
Wider donor/roster/lifecycle/native-pixel products remain open. See the
[October 13 follow-up](../../plans/2026-09-17-lrz-bring-up.md#playable-completion-follow-up-2026-10-13)
for commands, preserved incoming prefixes and rejected runtime rescue.

## Obligations

| Obligation + spot | Contract / oracle | Config cases | Test binding | Implementation | Result (revision) | Gap / action |
| --- | --- | --- | --- | --- | --- | --- |
| BASELINE: placed object and ring census | `LRZ2_Sprites` `$1F7C9C` (455), `LRZ2_Rings` `$1F8C7E` (282 records, 281 live) | native | `TestS3kLrzPlacementCensus` | implemented | pass, `3418eba6e` | Ratchet target 0 placeholders |
| OBJECT: orbiting spike balls `$2B` (12), `$2C` (40) | `Obj_LRZOrbitingSpikeBallHorizontal` (sonic3k.asm:89123-89191) and `Obj_LRZOrbitingSpikeBallVertical` (:89195-89268): `bclr #0,subtype` picks the 32x32 ball AND clears the bit, the byte angle is `(Level_frame_counter+1)*2` negated for `status` bit 0 plus the subtype, the ball is harmful (`collision_flags` `$9A` small, `$8F` large) and drawn in front only while that byte has bit 7 set, and the displacement is a fixed fraction of `cos` on one axis -- `cos asr 3`, `(cos + cos asr 1) asr 3`, `(cos + cos asr 2) asr 3` and `(cos asr 2) - (cos asr 5)` | native | `TestLrzOrbitingSpikeBall` (5) | implemented | pass | Five cases against the ROM's own `SineTable` through the routine's arithmetic, broken on purpose once (`cos asr 2` for `asr 3`) and failing on the two positional assertions only. **Owed**: no clip, no rewind spot on a route, no act 2 route position, and no wide/donor/roster row. The despawn uses the anchor x, `loc_1B666`'s own reference |
| ENTRY: `$901` resources, bounds, object set | Registry/sprite/screen-event tables | native | `TestSonic3kLevelLoading` | implemented (inherited) | pass | Not re-verified for this campaign |
| PRESENT: parallax, bands and shake | `sub_57082`, `LRZ2_BGDeformArray` `$20,$20,$20,$10x4,$F0,$10x3,$20`, `ApplyDeformation` at `HScroll_table`; `Camera_Y_pos_BG_copy` = `3Y/32` | 320 and 640 | `SwScrlLrzTest`, `TestS3kLrzScrollRegistrationHeadless` | implemented | pass, `bbd156d37` | Direct-load background art corroborated against native on2026-09-25 (below); source rows across the 256px boundary and rewind are covered by the [seam regression](#background-window-seam-2026-09-30); synchronized scroll/palette phase remains open |
| PRESENT: animated tiles and `AniPLC_LRZ2` | `AnimateTiles_LRZ2` / `loc_282D0` and `loc_28364`; `Offs_AniFunc` pairs `$901` with `AniPLC_LRZ2` `$28A84`; `Animate_Init` does **not** seed `Anim_Counters+1/+3` for `$901` | native | `TestS3kLrzPatternAnimation` | implemented | pass, `1ef1256ca` | A direct or star-post `$901` load whose first phase is 0 skips its first upload, as the ROM does; current direct-load art is corroborated against native (below); full animation timing remains separate |
| PRESENT: rock sprites | `LRZ2_Rock_Placement` (10 placements, all at `y=$7C8`), same window and vertical test as act 1 | native + wide | `TestLrzRockSpriteRenderer` | implemented | pass, `fbbb793f7` | Act 2's rocks sit in the opening corridor; not yet seen on a cold route |
| PRESENT: palette cycles | `AnPal_LRZ2` (channel D keeps the `FixBugs = 0` duplicated pair) | native | `TestS3kLrzPaletteCycling` | implemented (inherited) | pass | Not re-verified |
| PRESENT: the post-defeat palette and camera releases | `loc_78AA8` and the `loc_78AE6`/`loc_78B08` pair (sonic3k.asm:160581-160621): `End_of_level_flag` gates both, then `Camera_min_X_pos` is written at `$2C0` (with `Pal_LRZ2` over palette line 1 and `Pal_LRZMiniboss3` over lines 2 and 3) and again at `$940`. The fight's own `Pal_LRZMiniboss1`/`Pal_LRZMiniboss2` reach act 2 because `Load_Level` copies no palette | native | `TestLrzPostDefeatCameraRelease` (3) | implemented | pass | Clip `35` shows the swap on capture frame 3539 and its gold half matches the native capture `native-lrz2-bg/run1/f416433.png`. `word_78EAA` now runs its thirteen ROM rows and freezes/releases the shared palette clock; focused and actual-route rewind checks pass. Native ramp colors/timers are corroborated; full-scene matching remains open ([acceptance gap](../../../status/s3k-known-bugs.md)) |
| PRESENT: Death Egg background sprite | End of `sub_57082`: `x = $678 - HScroll_table+$004`, kept when `x <= -$7E0`, else `0`; `y = $C0 - Camera_Y_pos_BG_copy`; `loc_5711E` deletes for `Player_mode 3` | native + wide | — | implemented | focused checks pass; native whole-scene comparison open | `TestLrzDeathEggBackground`: five widths, Knuckles deletion, recreation and45-input full-registry replay; both seamless handoffs allocate exactly one owner |
| OBJECT: lava blocks `$6E` (4 placements) | `Obj_InvisibleLavaBlock`; `sub_1F58C` | native, all five shield states | `TestSonic3kInvisibleHurtBlockHObjectInstance` | implemented | pass, `bbd156d37` | Act-2 placements not exercised on a route |
| OBJECT: doors and horizontal buttons `$19` (11), `$1C` (11) | `Obj_LRZDoor` act 2 skin (`mapping_frame` 1, art base `$090`, `height_pixels $20`, so a shorter solid box) and `Obj_LRZButtonHorizontal` act 2 skin (`Map_LRZButtonHorizontal2` over `ArtTile_LRZ2Misc`, palette 1) | native | `TestLrzDoorsButtonsAndTriggers` (act 1 decode), `TestS3kLrzPlacementCensus` | implemented | pass, `d2c58f148` | The act-2 skin is registered but not exercised: no act-2 unit case, no route spot. Act 2 doors `$01-$0B` each have a `$1C` button; `$33/$05` is extra |
| OBJECT: flame throwers `$29` (52) | `Obj_LRZFlameThrower` (sonic3k.asm:89273-89494): subtype bit 7 picks the variant and the rest is `$32 = (subtype & $7F) * 4`, the idle length between `2*60`-frame bursts; emission is gated on `(Level_frame_counter+1) & 3`, `$2E = sin(angle) asr 4` with `addq.b #8,angle`, and the flame leaves at `sin/cos($2E) asl 2` from `x_pos + $10` (or `y_pos + $10`); `tst.b render_flags / bpl` makes an off-screen thrower run its cycle and its sound but allocate nothing | native | `TestLrzFlameThrower` (8) | implemented | pass | Eight cases from the ROM's immediates and its own sine table, broken on purpose once (`addq.b #4` for `#8`) and failing on the angle case only. **Owed**: no clip, no rewind spot on a route, no act 2 route position and no wide/donor/roster row |
| OBJECT: solid moving platforms `$2D` (52) | `Obj_LRZSolidMovingPlatforms` (sonic3k.asm:51052-51150): `(subtype >> 4) & 1` picks one of `byte_25826`'s two entries and `subtype & $F` one of `off_258BC`'s nine movers -- an `rts`, `Oscillating_table+$0A`/`+$1E` on x and on y, and four `sub_25974` ramps at limits `$5F` and `$7F`; `sub_25974`'s `$36` is an 8.8 accumulator whose HIGH byte the limit is compared against, and `$40` is an 8.8 acceleration stepping by 4 | native | `TestLrzSolidMovingPlatform`, `TestS3kDezFloatingPlatformObjectInstance`, `TestS3kLrzSolidMovingPlatformHeadless` | implemented; oscillator offset and cleared art flips corrected after `8a58aafbc` | native-layout table regression and actual record 49 carry/recreation/replay pass at 320/800 | Earlier reset-only tests had selected velocity instead of position. Engine offsets are `$08/$1C`, excluding the control word. Positioned ride is not a cold route or native comparison; donor/roster breadth remains open |
| OBJECT: turbines `$32` (18 placements) | `Obj_LRZTurbineSprites`, `sub_44338`, `loc_44448`, `sub_4450A`; logical press byte, three capture bands, two native player slots | 320/352/400/528/800 × native/S1/S2 Sonic, plus native Tails/Knuckles | `TestLrzTurbineSprites`, `TestS3kLrzTurbineHeadless` | implemented in 2026-09-22 continuation | 26 cases, 0 failures/errors/skips | Real placement capture/release and whole-composite mid-ride/cooldown restore + forward replay. Art ready from ROM. Positioned moving captures at 320/800 and S1 400; 134 native ride-offset samples and three release velocities corroborated by read-only BK2 replay. Matched pixels and extra-team breadth open. |
| OBJECT: spike-ball launcher `$37` (9 placements) | `Obj_LRZSpikeBallLauncher`, `loc_448A8`, `loc_44916` | native | `TestLrzSpikeBallLauncher` | inherited implementation `c708e1a2b` | focused tests pass | In-flight child removal/recreation + whole-world replay pass in `TestS3kLrzLauncherRewindHeadless`; moving capture remains open. |
| OBJECT: chained platforms `$25` (3 placements) | `Obj_LRZChainedPlatforms`, ROM group/path tables, `sub_4A818` signed division; safe top, spiked underside | all five current widths × native/S1/S2 Sonic, native Tails/Knuckles | `TestLrzChainedPlatforms`, `TestS3kLrzChainedPlatformsHeadless` | implemented | 23 behavior cases pass; isolated rewind inventory passes | All paths close both ways; all three real groups recreate without duplication; riding and underside hurt verified. Clip 38 shows positioned ride. Native first-step fraction `$73F8` agrees. Cold-route, extended teams and matched pixels remain open. |
| OBJECT: badniks `$99 $9A $9B` (52 placements) | `Obj_Fireworm`, `Obj_Iwamodoki`, `Obj_Toxomister` | native 320 + 400 | `TestFirewormBadnikInstance`, `TestIwamodokiBadnikInstance`, `TestToxomisterBadnikInstance`, `TestS3kLrzCompatibilityMatrix` | implemented (all three; the classes are act-agnostic and the badniks share one art sheet across both acts) | pass, `cad4a2e07` | Placements exercised in act 2 only through the census and the matrix's art rows; no act 2 route or clip yet |
| BREADTH: act 2's own skins | `Obj_LRZSinkingRock`'s act branch (`mapping_frame` 1 and the `$090` tile base, sonic3k.asm:87953-87956) plus the act 2 door, button and swinging-spike-ball art keys | native 320 and 400, in act 2 | `TestS3kLrzCompatibilityMatrix#actTwoExercisesItsOwnSkins`, `#actTwoSkinsAlsoLoadWide` | implemented | pass | Asserts the load really is act 2 and that each act 2 art key has a ready ROM-backed renderer. Behaviour of the act 2 placements themselves is still unverified |
| OBJECT: `$0F` collapsing bridges (25) and `$24` tunnel (10) | `Obj_CollapsingBridge` zone-9 mappings; `Obj_AutomaticTunnel` subtypes `$55-$59`, `$D5-$D9` | native | `TestS3kLrzPlacementCensus` (classification only) | implemented | classification pass | Per-subtype behaviour unverified |
| EXIT: boulder cutscene and `$1600` request | `Obj_LRZ2CutsceneKnuckles` `$AE` at `($38B0,$240)`, `CutsceneKnux_LRZ2`, `loc_63C14` (Y >= `$4C0`: `Act3_flag`, ring/timer/shield carry) | 17 width/donor/character/team rows, plus Knuckles exclusion | `TestS3kLrzBoulderCutsceneHeadless` | implemented | production approach, carry and full-world replay pass in campaign | Cold arrival, additional teams and matched native pixels remain open |
| EXIT: Knuckles `Obj_StartNewLevel` `$B3` -> `$1601` | `Check_InMyRange word_86426`; word decode at `subtype` (SST `$2D` must be 0); `SaveGame` only for `Player_mode 3` | native Sonic/Tails/Knuckles | `TestS3kStartNewLevel`, `TestS3kLrzExitHeadless` | implemented | 20-case exit/census selection passes; real HPZ load verified | Cold native320 solo Knuckles now reaches real HPZ from Act1 in52659 inputs; see completion evidence below. Wider roster/lifecycle breadth and matched native pixels remain open |
| ROUTE: act 2 from the seamless change | The `lrz` fixture's own input column from row 25558 (`~/Videos/OGGF/lrz-bring-up/inputs/lrz2-native-route-v1.txt`), driven after the production act change | native | scratch probe, recorded in the [frontier log](../../../status/trace-frontier-log.md) | measured | 923 rows exact | Player x/y match rows 25558-26481; first player divergence row 26482 (spindash release `$900` against an implied `$A00`), first camera divergence row 26416 (3 px in y). Declared positioned probe: the engine is written to the fixture's row-25558 state first, because the filmed fight is not the recorded route |
| ORACLE: strict segment replay | `TestS3kSonicTailsLrzSegmentTraceReplay` (act 2 from row 25557), `TestS3kTailsFullChainLrz3SegmentTraceReplay` | `-Ptrace-segments` | — | — | see [trace frontier log](../../../status/trace-frontier-log.md) | Slice 11 |

## Execution evidence

Worktree `.worktrees/ai-lrz-bring-up`. Slice 0 evidence is shared with the
[Act 1 matrix](s3k-lrz-act1.md). Baseline media: `~/Videos/OGGF/lrz-bring-up/raw-00-lrz2-before/`.


### 2026-09-22 continuation

See the [campaign audit](../../audits/2026-09-22-sk-zone-bring-up.md). Baseline is
updated develop `c91fd5ac7` plus the inherited LRZ branch; worktree
`.worktrees/ai-sk-zone-completion`. The old status table is historical: the newest
inherited commit already implements the launcher, and the current turbine slice
reduces Act 2 placeholders from 23 to 5 (`$25`, `$AE`, `$B3`). Registration does
not establish route completion.

Queued Maven `-Dmse=off -Dtest=TestS3kLrzTurbineHeadless,TestLrzTurbineSprites`
with absolute S1/S2/S3K ROM properties: **23 tests, 0 failures/errors/skips**,
2026-09-22 14:51:57 BST. The unit held-input regression failed before the logical
press fix. The first breadth attempts exposed a stale camera in the test session;
recreating the session after resolving the display preset fixed the test setup,
without an engine change. The actual supported presets are 320/352/400/528/800;
the older standard's 512/640 numeric rows are not selectable presets today.

Media: `$VIDEO_ROOT/lrz-bring-up/raw-52-turbine-320-20260922`,
`raw-53-turbine-800-20260922`, `raw-54-turbine-s1-400-20260922`, and
`raw-55-turbine-approach-320-20260922`. All are declared positioned entries,
not cold routes. The latter starts above the upper capture band, falls into the
real placement and jumps free at frame 240. Native corroboration is still open.

The chained-platform continuation uses the ROM's `SolidObjectFull` high d6 bits
18/19 (underside), not bits 20/21 (top landing). Queued focused tests passed 24
cases including the rewind inventory; its counts are 1157/917/240 (total/isolated/
graph-covered), with no unresolved buckets. The native exporter and complete
provenance are described in the campaign audit. New footage remains positioned.

## Exit continuation (2026-09-22)

`$B3:2D` now follows `Obj_StartNewLevel` ($863EC): half-open signed bounds,
packed subtype destination `$1601`, and `SaveGame` gated on LRZ + Knuckles only.
Sonic/Tails reaching this placement still take its transition, as in ROM.
`TestS3kStartNewLevel,TestS3kLrzPlacementCensus,TestS3kLrzExitHeadless` passed
20 tests without failures/errors/skips using the queued Maven wrapper and absolute
S3K ROM. The real placement at `(3FE0,E0)` reaches HPZ through GameLoop's fade
for native Sonic, Tails and Knuckles. Rewind/profile guards pass; the inventory is
1158 = 918 isolated passes + 240 graph-covered, with no failure tails.
Clip 39 shows a positioned Knuckles approach and HPZ arrival (360 frames, zero
hurt/dead frames); this does not establish a cold route or wide/donor breadth.

## Boulder continuation (2026-09-22)

`TestS3kLrzBoulderCutsceneHeadless` covers the actual `$AE` approach and `$1600`
request/load, 17 width/donor/character/team cases plus Knuckles exclusion. It
checks the native first-49-move trajectory, recreates all three cutscene objects,
and compares whole-world restore and forward replay. Rings/time and fire shield
carry through the receiving load; the separate continuation tests cover all three
elemental shields and failure/replacement/direct-entry boundaries. Clip 40 and
901 read-only native rows corroborate the stages; see the
[campaign audit](../../audits/2026-09-22-sk-zone-bring-up.md).
Cold arrival, additional team breadth and matched native presentation remain open.


#### Shared arena centering (2026-09-23)

The native viewport is centered at wide resolutions without changing player
boundary words. `TestNativeArenaCameraFraming` covers LRZ1 and DEZ2 at all five
widths, both view limits, unchanged bounds, fresh state and captured policy
restoration. The LRZ arm regression retains world anchors `$2C20/$2D20`;
release checks exercise either side of both rebased thresholds and the
production seamless transition carries the framing flag. DEZ encounter tests
cover the native exit wall and the original final-act request threshold.
Positioned captures live under the campaign archive: LRZ
`miniboss-centered-20260923-800-v2`, DEZ `104-end-boss-centered-800`.
The 600-frame LRZ native run is unchanged and its wide gameplay CSV matches
exactly except for camera X minus 240. The DEZ 800px controller replay completes
eight real enemy hits and loads zone 23 after 6837 steps, no hurt/death rows.
These bounded checks do not close inherited cold-route, donor/team, native
parity or whole-zone rewind obligations. Combined delivery validation remains due.


### Post-results palette and handoff follow-up (2026-09-23)

The13-row ROM palette ramp and shared clock freeze/release are implemented.
Native111-frame observation corroborates all colors/durations, callback68 and
post-AnPal write ordering (CRAM one frame later). Native/wide actual positioned
boss/results/Act2 routes have no hurt/death and pass whole-registry mid-ramp
restore/45-input replay. Final corrected selection passes77cases;24S3K palette
consumer classes pass128cases, no skips. Earlier LRZ/required-S3K selection
passed558cases before the native timer-order correction. Full campaign checks
remain owed. See the [campaign audit](../../audits/2026-09-22-sk-zone-bring-up.md).
This is not cold full-act or whole-scene native certification. The800px capture
reveals left-of-start scenery while the centered Act2 camera is negative; that
separate edge remains open; the Death Egg follow-up below closes its missing owner.


### Death Egg background follow-up (2026-09-23)

`LrzDeathEggBackgroundInstance` now owns loc_5711E/loc_57156, allocated once by
both direct initialization and seamless stage0. It uses ROM mapping$5719E,
runtime-queued art$15A112/tile$39F, palette3, sprite bucket7 and low hardware
priority. SwScrlLrz publishes the actual scroll-table word through rewind state.
Native320 retains the signed gate; wider views extend its offscreen lead-in by
width-minus320 and unwrap the relevant SAT coordinate turn into a single body.
The code documents this presentation difference, including earlier wide art loading.
Seven focused cases cover gate boundaries, all five widths' full-registry recreation
and45-input replay, and Knuckles deletion. Both existing real miniboss/results
handoffs now assert exactly one owner. With the required four S3K regression classes,
68cases pass, zero skips; selected priority/services/rewind guards pass18cases.
Native3301-row observation corroborates position/gate/priority; positioned320/800
movement captures have240frames each and zero hurt/death. This is not full-scene
native parity or cold-act certification. Campaign inventory and broader delivery
checks remain outstanding; see the campaign audit for the exact failed inventory.


### Finite foreground edges (2026-09-23)

The centered handoff's negative camera no longer displays opposite-end level
terrain. The shared renderer clips finite widescreen foreground samples outside
the layout while preserving explicit rings and native320sampling; camera/player
bounds are unchanged. Real-GL checks cover left/right edges, high-priority masks
and one-shot reset. Existing4200frame handoff gameplay rows are unchanged; native
1200PNGs are identical and wide359changed frames differ only outside the latched
layout extent. The newly exposed area shows Plane B, leaving a visible vertical
transition at X=0: scene-extension polish remains open, distinct from the fixed
unrelated-terrain repeat. Shared-renderer broad validation remains due.


### Act-title vertical camera release (2026-09-24)

On `6df1ba780` plus this fix, the cold Act1 handoff exposed a missing
`Change_Act2Sizes` child pair: min-Y remained `$710` while the player climbed
above the viewport. Native observation at movie417000 already has camera-Y1707
(player2737,1803), whereas the old engine remained at1808. The ROM's
`Child1_Act2LevelSize` creates max-X, min-Y and max-Y workers, in that order,
after the title; the engine previously created only max-X. The shared flow now
also creates the existing native gradual worker for min-Y and max-Y. Its
explicit act-level target source supplies the loaded ROM LevelSizes where no
cutscene runtime owns Camera_stored_*. Existing cutscene workers retain their
mutable runtime source. Rewind captures the source selection and accumulator.
The LRZ reload continues to preserve Y bounds: snapping them there would move
the release earlier than the ROM. The LRZ-specific post-defeat children only
advance min-X and are not substitutes for the title workers.

A new cold-clear assertion failed on the old code (expected min-Y0, actual1808).
Queued Java21/native GL verification, explicit `-Ds3k.rom.path=$PROJECT_ROOT/s3k.gen`,
`-Dtest=TestS3kBossDefeatSignpostFlow,TestLrzColdRouteCapture#coldTeamDefeatsMinibossAndReachesPlayableActTwo,TestLrzPostBossPaletteRouteCapture,TestMhzBossObjects,TestS3kAiz1SkipHeadless,TestSonic3kLevelLoading,TestSonic3kBootstrapResolver,TestSonic3kDecodingUtils test`
passes188 tests, zero failures/errors/skips. This includes the26 whole-registry
cold-clear replay spots and both positioned handoff widths; the short worker
check proves quarter/half-pixel acceleration, target preservation and retirement.
This is focused evidence, not the outstanding combined campaign suite.

Video `$VIDEO_ROOT/lrz-bring-up/campaign-20260924-act2-camera-release-320/capture.mp4`
films31440–32199 after the full cold prefix. At31800 the camera is1707; at32000
it is1482 with Sonic at1563. The player stays visible through the climb.
The inspected32000 still and full MP4 decode pass. The760-frame clip is ordinary
Sonic+Tails native320, zero deaths; Sonic does take a hit later in the clip.
Inputs authored against the previously stuck camera need further route work,
because correct camera movement changes which objects are active. Full Act2
cold traversal and the existing breadth/lifecycle/native obligations remain open.

Additional focused checks in the same Java21/ROM environment:
`-Dtest=TestS3kMhzAuthoredRoute test` passes1, zero skips, preserving MHZ's
cold defeat/title handoff; a separate JVM with
`-Pguards -Dtest=TestRewindCoverageGuard,TestHelperStateRewindCoverageGuard test`
passes2, zero skips. The change-based plan was inspected against6df1ba780;
its broad run remains part of the combined campaign delivery, not repeated at
this local implementation checkpoint.


### Ordinary cold upper-route progress (2026-09-24)

On da563ad89, the authored Sonic-and-Tails/native320 continuation replays34674
inputs from cold Act1 entry, ending at5055/1004 with9 rings and zero deaths.
This passes the first Act2 platforms, vertical lift, both upper turbine launches,
upper passage and middle drop. It is an exploratory continuation, not yet a
committed Act2 route fixture or full-act/replay certification.

`$VIDEO_ROOT/lrz-bring-up/campaign-20260924-act2-upper-route-320/capture.mp4`
films32300–34673 (2374frames). `GameplayCaptureTool --game s3k --zone lrz
--act 1 --main sonic --sidekick tails --frames 34674 --capture-from 32300`
uses the external route-author `middle-turn-east/variant-0.bk2` and explicit
`$PROJECT_ROOT/s3k.gen`. Fresh capture reproduces the authoring endpoint; the
33152 turbine-launch still is inspected and the entire video decodes. Source
rows confirm the camera follows the climb. No native trajectory equivalence
is claimed: the reference movie uses Super Sonic here.

Read-only BizHawk2.11 reference extensions `upper-route`, `top-route` and
`east-route` under `campaign-20260924-native-act2-floor` cover418600–425000
from the existing415400 state, with verified ROM/movie identity and zero host
failures. Inspected419400/419800 and421000/421200/421800 establish route geometry
and spring/drop choices. These are navigation/scene observations, not a
substitute for ordinary-engine cold completion or whole-scene pixel acceptance.


### Rewind preserves current Act2 art (2026-09-24)

The cold-route branch-authoring probe showed spring-like red fragments instead
of the orbiting spike balls. Direct Act2 entry rendered the correct ROM art.
A positioned real boss/results handoff initially also had correct PLC `$30`
pixels at tile `$40D`; its first registry restore replaced them with the old
miniboss image. Temporary write tracing identified
`KosinskiModuleQueue.restorePatternWrites`, not a late level PLC or animation
write. The diagnostic instrumentation was removed. This corrects the initial
suspicion of a corrupt seamless load: rewind, including the authoring tool's
branch restore, caused the overwrite. Fresh uninterrupted footage is not
evidence of the bug.

The shared DMA journal now samples current target bytes for its tracked ranges
when capturing. A Nemesis PLC or replacement level can have overwritten the
queue's last payload. An unflushed restore still captures its requested logical
image, avoiding sampling stale physical memory during owner gaps. Queue timing,
archive identity and sprite priority are unchanged. Reapplying PLC `$30` after
the corruption would hide the stale journal and was rejected.

Two pure regressions fail on c913c8d65: later overlapping writes (expected9,
actual2) and a replacement level image (expected7, actual1). Both native320 and
wide800 handoff regressions independently fail on PLC `$30` tile `$40D`
(expected0, actual12). The fixed handoff checks compare every pixel of both
ROM-decompressed PLC entries after the middle-ramp restore/replay.

Queued Java21 with native GL and `-Ds3k.rom.path=$PROJECT_ROOT/s3k.gen`:

- `-Dtest=TestKosinskiModuleQueue*,TestLrzPostBossPaletteRouteCapture,TestLrzColdRouteCapture#coldTeamDefeatsMinibossAndReachesPlayableActTwo,TestS3kLrzBossRewindHeadless,TestPatternSpriteRendererCorruptionGuard,TestSonic3kPlcArtRegistry#s3kArtRegistryMappingsStayWithinSaneSpriteSheetLimits test`:25 passed, zero skips. Includes26 cold-clear registry replay spots and pending-target journal cases.
- `-Dtest=TestS3kAiz1SkipHeadless,TestSonic3kLevelLoading,TestSonic3kBootstrapResolver,TestSonic3kDecodingUtils test`:59 passed, zero skips.
- Fresh `-Pguards -Dtest=TestRewindCoverageGuard,TestHelperStateRewindCoverageGuard,TestObjectPriorityBucketGuard test`:3 passed, zero skips.

The inspected change-based plan selects all2909 ordinary classes plus guards.
This shared algorithm remains in the combined campaign delivery scope; these87
focused/stability/guard checks are not a full-suite result.

After restoring the full engine registry at35660, inspected image
`$VIDEO_ROOT/lrz-bring-up/campaign-20260924-route-author/deep-spike-phase/variant-7-35900.png`
shows the proper metallic balls passing behind the pipe. Earlier branch images
under `deep-east-enemy` show the corruption. Native421800/422200 references
show the same ball art family; this is not whole-scene pixel parity. Input
authoring now crosses the hazardous pipe and reaches the next ledge at6197/1452.
The longer cold Act2 fixture, replay spots and completion remain open.


Fresh uninterrupted capture on9dca397d8 now replays36000 ordinary cold inputs
to6197/1452 with zero deaths. Video
`$VIDEO_ROOT/lrz-bring-up/campaign-20260924-act2-pipe-crossing-320/capture.mp4`
films35080–35999 (920frames), showing the descending platforms, pipe crossing
while its balls pass behind it, and the exit jump. State35770 and35830 inspected,
35830 still inspected and full video decode passes. This confirms the authored
route independently of branch restoration; the separate restored image and
regressions above establish the journal fix. Full-act completion remains open.


### Cold climb, door eight and pipe passage (2026-09-24)

`lrz2-sonic-tails-cold-pipe-passage-320.{script,bk2}` preserves36204 ordinary
controller inputs from cold LRZ1 entry, through the miniboss and seamless Act2
arrival, to6741/1484 with one ring and zero deaths. It climbs the opening steps,
rising platforms and two turbines, follows the upper route and descending
platforms, crosses the orbiting-ball pipe, presses door8's horizontal button
and passes beneath the following flamethrower. It does not complete Act2.

`TestLrzActTwoColdRouteCapture` exercises31 whole-registry restore/45-frame
forward-replay spots across those Act2 interactions and checks the real door8
is open, the final position, retained Tails roster and released player control.
The Act1 prefix is replayed normally; its existing test owns earlier rewind
spots. No replay window straddles a level load.

Fresh uninterrupted video on cfc53e5a9 plus these test inputs:
`$VIDEO_ROOT/lrz-bring-up/campaign-20260924-act2-door-eight-320/capture.mp4`
films35750–36203 (454frames). All36204 state rows contain no death; stills35930
and36090 inspected and full video decode passes. This establishes native320
Sonic+Tails reachability and engine presentation, not native pixel parity or
wide/donor coverage. The next enemy corridor and cold Act2 exit remain open.

Queued Java21/native GL, explicit `-Ds3k.rom.path=$PROJECT_ROOT/s3k.gen`,
`-Dmse=off -Dtest=TestLrzActTwoColdRouteCapture test`:1 test passed,
31 replay spots, zero failures/errors/skips. This test/input-only addition uses
focused validation: the inspected selection falls back to2912 ordinary classes
plus guards for unclassified route assets, whereas its full production consumer
is directly exercised here and independently in the fresh capture. Earlier
shared runtime changes still require combined campaign validation.


### Cold eastern turbine bank (2026-09-24)

Fresh replay on ff9343838 extends the ordinary native320 Sonic+Tails route to
36871 inputs, endpoint7824/684, zero rings and zero deaths. The controller
sequence clears the Toxomister corridor, steps up the pipe, catches the turbine
at7816/1224, releases into7824/968 and launches onto the high ledge. Subsequent
exploratory inputs reach the upper spring and walkway at7652/428. The full Act2
exit is still open; the committed31 replay spots end at the earlier pipe passage.

Video `$VIDEO_ROOT/lrz-bring-up/campaign-20260924-act2-turbine-bank-320/capture.mp4`
contains667 frames, input36204–36870. All36871 state rows checked for death,
stills36750/36870 inspected and full decode passes. Reproducible input lives at
`$VIDEO_ROOT/lrz-bring-up/campaign-20260924-route-author/east-turbine-upper-exit/variant-0.bk2`.
The turbine's phase-dependent release, not a runtime change, supplies the
height. Native comparison-only rows423225–423500 show the same two-turbine route
and high-ledge destination; the reference is Super Sonic, not an ordinary
trajectory oracle. Whole-scene matching and new-section rewind coverage remain open.

A separate120-frame positioned direct-load recheck at `$2438,$629` on ff9343838
(`$VIDEO_ROOT/lrz-bring-up/campaign-20260924-direct-background-recheck-320`) ends
at9272/1580 with camera9112/1484. Still60 shows purple background forms without
the obvious HUD lettering in the historical report. This observation does not
close the direct-load background issue: art ownership and a matched native
view still need verification. It is not evidence from the cold route.


### Eastern walls and lower tunnel reached (2026-09-24)

Fresh replay on a3af3f566 reaches8782/1289 after38552 cold inputs,14 rings and
zero deaths. Spindashing breaks the paired walls at8912/736 and8944/736. A
fast first approach rebounds from the upper spring; braking on the return lets
Sonic fall onto the lower pipe, then running west enters the tunnel at8832/976.
These were controller-route choices; no runtime change was made. Further
exploration takes the return drop to9260/1614, then reaches10528/1132 before
a lethal hazard. That failed tail is not part of the fresh video.

`$VIDEO_ROOT/lrz-bring-up/campaign-20260924-act2-wall-tunnel-320/capture.mp4`
films37951–38551 (601frames). All38552 state rows checked for death, stills38340
and38551 inspected and full decode passes. Input is
`$VIDEO_ROOT/lrz-bring-up/campaign-20260924-route-author/lower-tunnel-entry/variant-0.bk2`.
The latest committed rewind fixture still ends at36204; new-section rewind
coverage and full-act completion remain open.

Native read-only `far-east` reference under `campaign-20260924-native-act2-floor`
adds4001 continuous rows425000–429000 from the existing415400 save/movie.
The host verifies the same ROM/movie/state identities and reports zero failures.
Inspected425500 confirms the lower tunnel;426000 shows the subsequent corridor.
The native reference is Super Sonic and cannot supply ordinary trajectory
expectations. Visual comparison also prompted a palette check: the cold route
does install Pal_LRZ2 and Pal_LRZMiniboss3, with later differences in cycling
entries. A complete native palette sample is being compared before attributing
the apparent colour difference to a runtime defect. Native pixel acceptance
remains open.


Palette follow-up on00ca5c135: the temporary full64-colour native sample at
425734 (`palette-check` under the same native root; zero host failures) has
Pal_LRZ2 byte-for-byte in line1. Differences from Pal_LRZMiniboss3 lie in the
`AnPal_LRZ2` cycle windows: line2 colours1–4, line3 colours1–2 and11–14. The
cold probe at36203 likewise retains the ROM table outside those windows.
Native still425734 shows the blue crystal phase, unlike the gold phase in
426000. Thus the observation does not establish a missing palette load or
justify changing the palette owner. This is table/phase corroboration, not
synchronized whole-scene pixel matching; the direct-load background acceptance
remains separate. Temporary probes are not promoted as runtime oracles.


### Cold lower corridor and door five (2026-09-24)

Fresh replay on eaf1529ae extends the cold Sonic+Tails native320 route to39830
inputs, endpoint11149/1805 with11 rings and zero deaths. It steers left from
the spring at9264/1660, returns over the pit, drops onto the floor button at
9816/1652 and crosses door5 at10160/1576 into the downhill section. The adjacent
giant ring made an overlong leftward jump enter a special stage; that candidate
was rejected. A12-input left jump lands on the button without entering it,
followed by a separate jump after landing. No runtime change was required.

Video `$VIDEO_ROOT/lrz-bring-up/campaign-20260924-act2-door-five-320/capture.mp4`
films38971–39829 (859frames). All39830 rows checked for death, stills39486
(button top,9824/1632) and39607 (past the door,10279/1603) inspected and full
decode passes. Input is
`$VIDEO_ROOT/lrz-bring-up/campaign-20260924-route-author/deep-door-exit/variant-1.bk2`.
The following attempt reaches door6 at11600/1760; its elevated side button
requires a different approach from the low ceiling at the door face. Full-act
completion and rewind checks for the new section remain open.


### Door six and the late fixed platforms (2026-09-24)

Fresh cold native320 Sonic+Tails replay on97f47284e reaches12257/1516 after
40626 inputs, five rings and zero deaths. Down alone at39830 starts a roll
through the downhill curve, reaching the elevated side button at11576/1710
and opening door6 at11600/1760. Earlier Down+Right attempts did not roll and
missed the button before the low ceiling. Beyond the collapsing bridges, Sonic
jumps onto the fixed platform at12352/1688, then the right ledge and back onto
12288/1568. The next object at12192/1472 is a vertical oscillating platform;
its phase-dependent approach is still being authored. These are input choices,
not changes to collision, movement or native level geometry.

Video `$VIDEO_ROOT/lrz-bring-up/campaign-20260924-act2-door-six-climb-320/capture.mp4`
films39830–40625 (796frames). All40626 state rows checked for death, stills39910
and40625 inspected and full decode passes. Input is
`$VIDEO_ROOT/lrz-bring-up/campaign-20260924-route-author/late-return-platform/variant-2.bk2`.
A subsequent brake variant stops safely on the upper platform at12276/1516.
Full-act completion, the added section's rewind spots and wider route products
remain open. The committed cold Act2 fixture still ends at36204.


### Lift, flame pause and ceiling route (2026-09-24)

Fresh cold native320 Sonic+Tails replay on eefb77ead reaches12237/1132 after
41862 inputs, five rings and zero deaths. A16-input wait before the westward
lift exit clears the upward flame at12048/1336 without losing rings. The next
spring launches Sonic onto the ceiling. At41640 the observed X velocity is
+1726 but ground speed is-1726: keeping Left sustains that inverted run.
Switching to Right at41611 decelerates it and drops Sonic. The initial suspicion
of an early Jump release was rejected by the actual BK2: Jump was already off
and both runs match through41610. Preserve the full ceiling traversal before
turning right on the upper platform. No movement or flame logic was changed.

Video `$VIDEO_ROOT/lrz-bring-up/campaign-20260924-act2-lift-ceiling-320/capture.mp4`
films40626–41861 (1236frames). All41862 state rows checked for death, stills40942
and41640 inspected and full decode passes. Input is
`$VIDEO_ROOT/lrz-bring-up/campaign-20260924-route-author/late-high-gap/variant-2.bk2`.
The recording ends back on the safe platform after a jump encounters the second
oscillating lift while it is too high; that next lift at12344/1120 is still being
authored. Full-act completion and added-section rewind coverage remain open.


### Ordinary cold Act2 completion (2026-09-24)

On619eca534 plus the new input/test fixture, ordinary native320 Sonic+Tails
completes Act2 from cold Act1 in43761 inputs, with zero deaths and no initial
position, shield, ring or emerald writes. The boulder carries five rings into
zone22/act0; Sonic ends at296/1196 with six rings and a live Tails. The boss-act
flash is still active at the endpoint. This closes this Act2 traversal, not the
subsequent fight, native pixel matching, or other width/donor/roster products.

The preserved fixture is `lrz2-sonic-tails-cold-boss-act-arrival-320.script`/`.bk2`
in `src/test/resources/routes/s3k/`. `TestLrzActTwoColdRouteCapture` adds50
full-registry restore/45-input replay spots over the remaining traversal and
boulder phases, with separate post-load checks. No replay window crosses the
level load. Door5/6 opening, boulder control, carried rings, destination and
roster are asserted. The initial door6 assertion at39950 was premature: the
measured timer was40, with opening starting39911 and reaching the ROM's64-step
completion at39974. The final assertion samples39980; no runtime change.

Fresh moving evidence:
- `$VIDEO_ROOT/lrz-bring-up/campaign-20260924-act2-high-bridges-320/capture.mp4`:450frames,41862–42311; stills42100/42251 inspected.
- `$VIDEO_ROOT/lrz-bring-up/campaign-20260924-act2-cold-boss-act-arrival-320/capture.mp4`:1449frames,42312–43760; stills43350/43760 inspected.

Both complete CSVs have zero deaths and both videos pass full decode. The second
lift requires a run-up; the next bridge jump must happen before running off its
edge. The rejected automated continuation dies in the boss act at44805 and is
not part of this fixture. Its first lava crossing is the next cold-route frontier.

Validation selection from619eca534 chooses2912 ordinary classes plus guards
because new route files are unclassified. This slice changes only controller
fixtures and their regression test, so focused route/replay validation is
proportionate; it is not a full-suite pass. Combined campaign validation,
including the earlier shared DMA journal change, remains owed.

Final focused command: `JAVA_HOME=<JDK21> DISPLAY=:0 python3
tools/testing/maven_queue.py -Dmse=off -Ds3k.rom.path=$PROJECT_ROOT/s3k.gen
-Dtest=TestLrzActTwoColdRouteCapture test` on619eca534 plus this slice:
2 tests pass,0 failures/errors/skips,81 total full-registry replay spots.
The new script/BK2 passes the production author/loader round trip.


### Direct-load background art native corroboration (2026-09-25)

Current revision `f9944ccd7` does not reproduce the historical font-art symptom
at `($2438,$629)`. A180-frame native320 Sonic-solo capture settles at player
`(9272,1580)`, camera`(9112,1484)`, with no deaths. Still120 shows the purple
background forms; the whole MP4 decodes successfully.

```sh
python3 tools/testing/maven_queue.py -Dmse=off exec:java \
  -Dexec.mainClass=com.openggf.tools.GameplayCaptureTool \
  "-Dexec.args=--game s3k --rom $REPO_ROOT/s3k.gen --zone lrz --act 2 --x 0x2438 --y 0x0629 --frames 180 --stills 30,120 --out-dir $VIDEO_ROOT/lrz-bring-up/campaign-20260925-direct-act2-current-320"
```

Fresh native corroboration uses the existing `capture_movie_checkpoints.lua`
exporter and `capture_native_references.py` host, official Linux BizHawk2.11,
locked-on ROM SHA1`CFBF98C36C776677290A872547AC47C53D2761D6`, movie SHA256
`AD40FB0B0A74FA12B08AB71B2E48A7455B388D14F43F4CDED502AC4A15D1B3C0`,
and the existing415400 state (SHA256
`DE4CD8733D3B6F582A2BC592B54D7D8B8ABE7355586AA0766A507E2C2CBB09CF`).
Plan: `return {state_frame=415400,frames={425734}}`. Output is
`$VIDEO_ROOT/lrz-bring-up/campaign-20260925-native-act2-art/run1`.
The host completed with zero failures. The observed camera is`(9109,1486)`;
the inspected screenshot corroborates the same background near the engine view.
Its VRAM SHA256 is
`86e470aa157256dfa592712c63a070eb7a04c99d58b0195aded2c2a0e9da6467`.

Art comparison method: enumerate every pattern referenced by128px background
blocks`$D5–$E4`, pack each current engine8×8pattern into its32Genesis bytes,
and compare at `tileIndex*32` in native VRAM. All79static referenced tiles
(`$13C,$181,$2DD–$31F,$35E–$367`) match exactly. The remaining48tiles are
`$320–$343` and`$344–$34F`, the native `loc_282D0`/`loc_28364` animation
channels. Compare each whole channel with the eight ROM frames and legal
cyclic split-DMA rotations:

| Channel | ROM source / frame bytes | Engine frame, band | Native frame, band |
| --- | --- | --- | --- |
| `$320` | `$C0300 / $480`, rotation`band*$C0` | 5,2 | 6,2 |
| `$344` | `$C2700 / $180`, rotation`band*$60` | 3,0 | 3,0 |

Thus all127referenced patterns have native corroboration; none requires a
missing-art fallback or secondary-load patch. The earlier416433dump was not
sufficient: cameraXremained0 after the seamless change and its second channel
had not acquired a current animated frame. That rejected comparison does not
justify changing direct-load timing. The fresh later sample resolves the art
question without hydrating engine state from native observations.

This closes the specific missing-art report, not synchronized whole-scene
pixel or animation-phase acceptance. The native reference is Super Sonic;
the engine is a declared positioned ordinary Sonic load. The historical root
cause is unassigned. No production code changed and no engine test rerun is
needed for this evidence/status-only update.

## Tails solo opening traversal (2026-09-25)

A fresh uninterrupted native320 Tails-solo run now continues from cold Act1
through its seamless handoff and the opening Act2 flame/pillar section into the
upper-left climb. On `bc5e57709`, all36361 frames match the authored candidate
on12 recorded fields (position, velocities, ground speed, rings, death, mapping
frame, camera, follower presence and priority), with no deaths. Final state is
Tails at(3786,1329),11 rings, no follower. No gameplay state was seeded.

`$HOME/Videos/OGGF/lrz-bring-up/campaign-20260925-tails-act2-first-climb-320/capture.mp4`
records inputs34128–36360 after replaying the full prefix:2233 frames,60fps,
37.216667 seconds. Full video decode passed and the pillar/upper-turn stills were
inspected. Its external README preserves the exact command and source movie
(`campaign-20260925-tails-branch117/variant-0.bk2`).

This is partial cold traversal and engine presentation evidence. Act2 completion,
its full-registry replay spots and native visual matching remain open. The
committed Act1 movie/test already covers51 replay spots; those do not certify
this continuation. Route experiments that kept going right took a lower path;
the native Tails `lrz_3` rows5360–5540 instead show the upper-left turn. That
reference guided controller authoring only, without importing gameplay state.

## Tails middle corridor and replay checks (2026-09-25)

The preserved `lrz-tails-cold-act2-middle-320.{script,bk2}` now runs 41,922
ordinary inputs from cold Act1 to Tails at (5497,1008), one ring and zero deaths.
`TestLrzTailsColdRouteCapture#coldTailsRestoresActTwoTraversalToTheMiddleCorridor`
asserts the actual solo Tails roster/native320 and passes 25 full-registry
immediate restores plus 45-frame replays: platforms, both turbine captures and
releases, flight, monitor alcove, path switches, spring return and lower passage.
Act2 completion and its later mechanics remain open.

The fresh video at
`$HOME/Videos/OGGF/lrz-bring-up/campaign-20260925-tails-act2-turbines-corridor-320/capture.mp4`
records inputs37300–41921 after the entire cold prefix: 4622 frames, 60fps,
77.033333 seconds. All 41,922 rows match the authoring candidate on the same
12 state fields listed above, zero differences/deaths. Full decode passed;
stills37590,39221,41921 were inspected. The external README carries the exact
command. This is engine presentation and replay evidence, not native pixel parity.

The upper turbine needs a phase-dependent release (`loc_443C4`,
`byte_443B4`); jumping on its descending side was rejected because it launches
downward. Flying over the path switches near (3904,512)/(4096,512) left the
right-hand pipe impassable; returning below them and crossing normally succeeds.
The middle spring return initially failed because walking left hit the rock
badnik and bounced back into the spring. A leftward spindash clears that enemy.
These were controller choices; no production behavior changed.

On `c8f265822` plus this test/input change:
`JAVA_HOME=<JDK21> LUA_BIN=lua5.4 DISPLAY=:0 python3 tools/testing/maven_queue.py
-Dmse=off -Dopenggf.test.gl.native=true -Ds3k.rom.path=$PROJECT_ROOT/s3k.gen
-Dtest=TestLrzTailsColdRouteCapture#coldTailsRestoresActTwoTraversalToTheMiddleCorridor test`
passes one test, zero failures/errors/skips. Script regeneration yields the
identical BK2 input payload. The inspected change plan selects 2917 classes
because route assets are unclassified. Focused validation is proportionate for
this test/input-only extension: its complete production playback and all new
replay spots are exercised, with an independent fresh capture. No new broad
suite claim; combined campaign integration verification remains outstanding.

## Tails eastern climb and lower tunnel (2026-09-25)

Fresh playback on `42fa53430` extends the solo/native320 cold route to53,245
inputs, ending at(8724,1270),ten rings,zero deaths. It passes door8, the Fireworm
approach, the eastern turbine pair and breakable walls, then brakes before the
upper spring to enter the lower tunnel. The external source is
`campaign-20260925-tails-branch162/variant-0.bk2`; the committed replay fixture
still ends41922 and later rewind/exit coverage remains open.

`$HOME/Videos/OGGF/lrz-bring-up/campaign-20260925-tails-act2-eastern-tunnel-320/capture.mp4`
records49600–53244:3645 frames/60fps/60.75seconds. Full decode passes. All53,245
rows match authoring on12 recorded fields with zero differences/deaths. Stills
50153,51282,53244 were inspected; the final fresh image is pixel-identical to
the corresponding branch-authoring image. The external README gives the command.

The final tunnel's black background area was checked against existing BizHawk
`campaign-20260924-native-act2-floor/far-east/f425500.png`, which shows that
feature too. Its verified native CSV gives player(8751,1274),camera(8591,1146),
versus engine(8724,1270),camera(8580,1174). Host metadata records the stock ROM
SHA1, exit0 and no failures. This is nearby-scene corroboration of that feature,
not exact pixel parity, a matched Tails/clock oracle or closure of the broader
native presentation obligations. No runtime change was justified.

## Tails lower-door passage (2026-09-25)

Fresh cold playback on `aa5ce2094` reaches(11965,1776),16 rings,zero deaths
in56,062 inputs. The solo/native320 route descends to floor button(9816,1652),
opens the lower door and passes into the late lava platforms. Holding the left
jump for12 inputs entered the adjacent giant ring; a one-input jump followed
by11 Left inputs,25 neutral and a separate right jump avoids it. No movement,
object or collision behavior was changed.

`$HOME/Videos/OGGF/lrz-bring-up/campaign-20260925-tails-act2-lower-door-320/capture.mp4`
records53245–56061:2817 frames,60fps,46.95seconds. All56,062 rows match the
source `campaign-20260925-tails-branch171/variant-0.bk2` on the12 fields above,
with zero differences/deaths. Full decode passes; stills55375,55500,56061 were
inspected. The external README records the exact command. This extends fresh
engine presentation evidence; the committed rewind fixture still ends41922,
and Act2 completion/Act3 handoff remain open.

The rejected giant-ring attempt exposed an authoring-tool limitation: its
checkpoint restores gameplay state, but its boundary guard only checks level
identity. A second candidate started in the previous candidate's special-stage
results mode. That comparison is invalid and discarded; use separate processes
for candidates that leave gameplay until the guard is strengthened. The selected
route above independently replays from cold and never takes that detour.

## Tails cold Act2 completion (2026-09-25)

On `4dd304319` plus this test/input extension, ordinary cold solo Tails reaches
boss-act zone22/act0 in59,712 inputs with zero deaths. The real boulder carry
loads at59511 with zero rings; the destination route earns one ring and ends
at(296,1200),with no sidekick and player control released. The white arrival
flash is still active. Input is `lrz-tails-cold-act2-clear-320.script`/`.bk2`.
No initial position, shield, ring or emerald values were supplied.

`TestLrzTailsColdRouteCapture.coldTailsCompletesActTwoAndRestoresTheBoulderHandoff`
passes60 full-registry immediate-restore/45-input replay spots across the later
return, doors8/5/6, Fireworm approach, eastern turbine pair, breakable walls,
lower tunnel, platform flights, final stairs and boulder sequence. Door opening,
real handoff, carry and destination roster are asserted. The existing middle
route retains its25 earlier Act2 spots; this follow-up does not repeat them.

The initial test crossed the callback-bearing act-transition fade at its
59460 replay window and failed with an already-active native blocking fade.
That window is intentionally excluded by production `GameLoop.isRewindBlocked`:
the callback is transient and live rewind clears history there. The final
source spot is59430, ending before that boundary; independent destination
spots59550/59650 cover the new act. This was a test-scope error, not a runtime
fix or a claim that host transition callbacks are rewindable.

Focused command (Java21, absolute verified ROM):
`JAVA_HOME=<JDK21> LUA_BIN=lua5.4 DISPLAY=:0 python3 tools/testing/maven_queue.py
-Dmse=off -Dopenggf.test.gl.native=true -Ds3k.rom.path=$PROJECT_ROOT/s3k.gen
-Dtest=TestLrzTailsColdRouteCapture#coldTailsCompletesActTwoAndRestoresTheBoulderHandoff test`
passes one test, zero failures/errors/skips (37.02seconds test,57.405seconds
Maven). Regenerating the BK2 from its script yields identical input bytes.
The inspected plan selects2917 classes due to unclassified route assets;
focused complete playback/replay and independent capture are proportionate to
this test/input-only extension. No new broad-suite claim.

`$HOME/Videos/OGGF/lrz-bring-up/campaign-20260925-tails-act2-boulder-arrival-320/capture.mp4`
records58259–59711:1453frames,60fps,24.216667seconds. All59,712 rows match
authoring on the12 fields listed above, zero differences/deaths. Full decode
passes; stills59100,59400,59711 inspected. The external README preserves the
command. Tails' boss fight/HPZ route, Knuckles' cold chain, wider products and
matched native presentation remain open.

The subsequent [Tails boss-act completion](s3k-lrz-boss.md#tails-ordinary-cold-completion-2026-09-25)
now closes this native320 solo chain through playable HPZ in68,977 inputs,
with62 additional boss-act replay spots. The Knuckles chain and wider products
remain open.

## Knuckles cold lower route and upper tube arrival (2026-09-25)

`lrz-knuckles-cold-act2-middle-320.{script,bk2}` preserves 33,763 controller
inputs from cold Act1, through its miniboss and seamless handoff, to ordinary
solo Knuckles at (6678,1132), zero rings and zero deaths. Native320, donor off;
no position, shield, ring or emerald setup. This establishes the lower Act2
passages and long tube arrival, not Act2 completion or direct HPZ reachability.

`TestLrzKnucklesColdRouteCapture#coldKnucklesRestoresActTwoTraversalToTheMiddleCorridor`
passes 48 full-registry immediate restores and 45-input replays across the first
switch/door, spike chains, stepped walls, lower tube curve, spring bypass,
moving solids, second switch/door, cloud spindash, chained-platform chamber and
long tube. The actual roster, native width, zero deaths, final coordinates and
released object control are asserted. Prior Act1 tests retain their 107 spots.

On `6bff013cc` plus this test/input extension, Java21/native GL:

```
python3 tools/testing/maven_queue.py -Dmse=off -Dopenggf.test.gl.native=true -Ds3k.rom.path=$PROJECT_ROOT/s3k.gen -Dtest=TestLrzKnucklesColdRouteCapture#coldKnucklesRestoresActTwoTraversalToTheMiddleCorridor test
```

One test passes, zero failures/errors/skips, 22.61 seconds test time and
42.807 seconds Maven. Selection against `6bff013cc` was inspected: 2918 ordinary
classes because route assets are unclassified. Focused validation is proportionate
for this test/input-only addition: the whole production route and every new
replay spot execute, with an independent fresh capture. No production behavior
changed. Combined campaign validation and integration remain outstanding.

Fresh capture:
`$HOME/Videos/OGGF/lrz-bring-up/campaign-20260925-knuckles-act2-middle-320/capture.mp4`.
The video covers inputs30281–33762: 3482 frames at60fps, 58.033333 seconds.
All33763 fresh state rows match the authoring source on x/y, velocities, ground
speed, air/rolling/hurt/dead, rings and camera x/y; zero differences, deaths or
followers. Full video decode passes; cloud-spindash and upper-arrival stills
were inspected. The external README carries the exact capture command. This is
engine presentation/replay evidence, not native pixel parity.

Rejected controller choices explain several apparent stalls: holding Right
brakes the leftward tube exit and returns through the same tube; neutral input
preserves momentum through the lower curve. Turning east too early at the lower
drop lands on the spring at(3760,2438), returning to the upper passage. Dropping
beside it and jumping over it reaches the lower path. Jumping under a horizontal
switch cannot press its side; backing up then approaching in a jump opens it.
The cloud corridor needs a spindash escape. These observations changed authored
inputs, not engine physics, object behavior or ROM expectations. The powered-up
native recording was used only to locate the route, never to supply engine state.

## Knuckles upper climb and door release (2026-09-25)

`lrz-knuckles-cold-act2-upper-320.{script,bk2}` extends the cold Act1 recording
to40046 inputs, ordinary solo Knuckles/native320/donor off, ending at(8501,236)
with zero rings and zero deaths. It traverses the timed flame shaft, wall
transfers, moving-block clearance, upper checkpoint, switch4 and its door,
then the eastern cloud corridor. The next door and the rest of the direct HPZ
route remain outside this fixture. No position, shield, ring or emerald seed.

`TestLrzKnucklesColdRouteCapture#coldKnucklesRestoresActTwoUpperClimbsAndDoorRelease`
passes53 full-registry immediate restores and45-input replays, including both
sides of the switch/door interaction, flame waiting points, short jumps onto
emitter bodies, wall transfers, moving solids, spindash and subsequent jump.
The actual solo roster, native width, final position, released object control
and zero deaths are asserted. Earlier Act2 coverage retains48 spots, and Act1
retains107. The complete current set is208 spots (107+48+53),
with each owning test retaining its separate scope.

On `d85754836` plus this test/input extension, Java21/native GL:

```
python3 tools/testing/maven_queue.py -Dmse=off -Dopenggf.test.gl.native=true -Ds3k.rom.path=$PROJECT_ROOT/s3k.gen -Dtest=TestLrzKnucklesColdRouteCapture#coldKnucklesRestoresActTwoUpperClimbsAndDoorRelease test
```

One test passes, zero failures/errors/skips,41.64 seconds test time and1:07
Maven. The inspected selection against `d85754836` contains2918 ordinary
classes from unclassified route assets. Focused validation is proportionate
for this test/input-only extension: full production playback, every new replay
spot and a separate fresh capture. No runtime code changed. Combined campaign
verification and integration remain outstanding; this is not a full-suite pass.

Fresh video:
`$HOME/Videos/OGGF/lrz-bring-up/campaign-20260925-knuckles-act2-upper-320/capture.mp4`.
It covers inputs33763–40045,6283 frames at60fps,104.716667 seconds. All40046
fresh rows match the authoring source on the12 state fields listed in the
preceding milestone, zero differences/deaths/followers. Full video decode
passes; flame climb, opened-door crossing and final approach stills were
inspected. Exact command/provenance are in the external README. This is engine
presentation and rewind evidence, not native pixel parity or Act2 completion.

Rejected approaches and their evidence: a full-height jump from the lower
flame ledge enters the upper jet; a short hop lands safely on the lower emitter
and provides a waiting point. The next moving solid changes Knuckles' X while
he climbs, so the native stored-X grip check releases him; waiting for its
opening succeeds without changing collision. At switch4, a full jump enters
the upper jet, while a short hop from the moving platform presses the side.
The next spindash initially became a roll because Knuckles was still moving;
a brief brake before Down allows a real charge. The discarded long run then
rebounds west; jumping before that obstacle keeps the route eastward. These
are recorded controller choices, not changes to native gameplay semantics.


## Knuckles cold Act2 completion and direct HPZ (2026-09-25)

`lrz-knuckles-cold-hpz-320.{script,bk2}` preserves52659 controller inputs from
cold Act1, ordinary solo Knuckles/native320/donor off, with zero deaths. It
opens doors9/10, traverses the eastern tubes, lower return passage and flame
stairs, breaks the two placed rocks and crosses the collapsing bridges, then
uses `Obj_StartNewLevel` at($3FE0,$E0). The actual zone22/act1 load occurs at
input52418; another240 Right inputs end at(1075,748), zero rings, no follower
and normal player control. No position, shield, rings or emeralds are seeded.
Knuckles never enters LRZ's boss act. This closes the three mandatory native320
cold roster chains: Sonic+Tails, solo Tails and solo Knuckles. Wider products,
lifecycle breadth and native presentation comparison remain separate obligations.

`TestLrzKnucklesColdRouteCapture#coldKnucklesCompletesActTwoAndReachesPlayableHiddenPalace`
adds81 full-registry immediate-restore and45-input forward-replay windows.
Source windows stop before the callback-bearing load fade; three destination
windows exercise HPZ. The test asserts a replacement level object, actual
zone/act identity, roster, final position, released control and no deaths.
The earlier208 windows retain their separate scope (107 Act1,101 Act2); with
this extension the complete Knuckles set contains289 windows.

The first run exposed a real replay defect at input41205: position agreed but
facing, look-delay and status history differed. A diagnostic confirmed that
restore retained collision sensor activation from the future upward jump.
`Sonic_Balance` explicitly calls `ChooseChkFloorEdge`; those engine cache flags
are not a native gate. The movement routine now temporarily enables its floor
probes and restores their flags afterward. A bounded real-terrain regression
failed before the fix (expected no balance, actual balance2) and exercises both
edges, all three S3K characters and both gravity directions with disabled flags.
No input-specific condition, snapshot comparison exclusion or gameplay seed.

Rejected controller approaches: jumping directly beneath button10 hits its
underside; backing up allows side contact. The return spring before the lower
passage sends an uninterrupted run west, so the route brakes before it and
follows the lower curve. Repeated jumps clear the eastern staircase but land
on the final nozzle; a timed retreat and drop pass beneath its leftward flame.
The powered native recording served only as a navigation reference, never as
state input or a normal-character physics oracle.

On `dd3db3d61` plus this fix and route extension, queued Java21/native GL:

```
python3 tools/testing/maven_queue.py -Dmse=off -Dopenggf.test.gl.native=true -Ds3k.rom.path=$PROJECT_ROOT/s3k.gen -Dtest=TestGroundSensor,TestPlayableSpriteMovement,TestEdgeBalance,TestLrzKnucklesColdRouteCapture#coldKnucklesCompletesActTwoAndReachesPlayableHiddenPalace test
python3 tools/testing/maven_queue.py -Dmse=off -Dopenggf.test.gl.native=true -Ds3k.rom.path=$PROJECT_ROOT/s3k.gen -Dtest=TestS3kAiz1SkipHeadless,TestSonic3kLevelLoading,TestSonic3kBootstrapResolver,TestSonic3kDecodingUtils,TestS3kReverseGravityDezCorridor test
```

The first selection passes221 tests,0 failures/errors/skips,1:39 Maven;
the route itself takes31.04 seconds and passes all81 windows. The second passes
107 tests,0 failures/errors/skips,25.854 seconds Maven. The change-based plan
selects2918 ordinary classes plus guards because shared movement changed;
combined campaign validation remains owed before integration. Separately,
`maven_queue.py -Dmse=off -Pguards -Dtest=TestObjectPhysicsStandardizationGuard,TestRewindTransientGuard test`
passes35 tests,0 failures/errors/skips,23.999 seconds Maven. After adding
an explicit S1/S2/S3K enabled/disabled floor-cache check,
`maven_queue.py -Dmse=off -Dtest=TestGroundSensor test` passes31 tests,
0 failures/errors/skips,20.731 seconds Maven. These focused
passes are not a new full-suite claim.

Final post-fix video:
`$HOME/Videos/OGGF/lrz-bring-up/campaign-20260925-knuckles-cold-hpz-fixed-320/capture.mp4`.
It covers47762–52658,4897 frames at60fps,81.616667 seconds. All52419 authored
source rows match fresh playback on x/y, x/y velocity, ground speed, air,
rolling, hurt, dead, rings and camera x/y. All52659 fresh rows have no deaths
or follower; final position/rings agree with the test. The video passes full
decode; upper climb and playable HPZ stills are inspected. The earlier pre-fix
capture is superseded. Exact command and provenance accompany the external
capture. This is engine presentation evidence, not native pixel parity.


## Knuckles transport glide reset and route repair (2026-09-27)

Candidate `feature/ai-soz-knuckles-act2`, based on `58001b58e`: the shared
Knuckles movement gate now clears `double_jump_flag` when native object-control
bit0 suppresses movement, matching `Knuckles_Control/loc_165AE`. The old route
had depended on stale glide physics after a transport capture. Its first changed
mapping is input41285 and first changed motion41331. Matched isolated tests
passed the old asset on base and failed it on the candidate; the native reset
was retained and the ordinary controller inputs were repaired.

The canonical `lrz-knuckles-cold-hpz-320.{script,bk2}` now contains49,526 inputs.
Its cold LRZ1 replay reaches real HPZ at49286, then ends at(1069,748),zero rings,
normal control and no deaths. It preserves the earlier route through41330;
new inputs time the flame approaches, clear moving solids and change into glide
earlier during the ceiling-limited wall transfer. No state seeds or runtime
exceptions are used. The old52,659-input record above is historical evidence.

Queued Java21/DISPLAY=:0/explicit root ROM command:
`python3 tools/testing/maven_queue.py -Dmse=off -Ds3k.rom.path="$S3K_ROM" -Dtest=TestLrzKnucklesColdRouteCapture#coldKnucklesCompletesActTwoAndReachesPlayableHiddenPalace test`
passes1 case,zero failures/errors/skips,32.64s test time (53.679s Maven).
All89 immediate-restore/45-input replay windows pass, including the repaired
transport approaches and three destination windows. The initial fresh run
passed those windows but caught the old final-X oracle1075; the revised movie
has one fewer destination movement input, verified as1069 by independent capture.
This replaces this method's old81 windows; the earlier208 are unchanged and
were not rerun here. Broad validation/integration of the shared reset is pending.

Independent uninterrupted GameplayCaptureTool capture has49,526 alive rows.
External `lrz-bring-up/campaign-20260927-knuckles-glide-reset-hpz-320` contains
input provenance, full state CSV, selected stills and the video for45700–49525:
3,826 frames,60fps,960x672,63.766667 seconds. Wall-transfer and playable HPZ
stills were inspected; full ffmpeg decoding passes. This is engine route evidence,
not new native pixel parity or broader viewport/donor certification.


### Seamless sprite-publication follow-up (2026-09-27, candidate)

`TestLevelSpritePresentationLifecycle` independently exercises FBZ/MHZ/SOZ/LRZ/
DEZ reloads: pending/published SAT and HUD counters survive, while fresh loads
still clear them. Shared validation and exact route limitations are recorded in
[the campaign audit](../../audits/2026-09-22-sk-zone-bring-up.md#seamless-sprite-publication-and-mhz-scroll-carry--2026-09-27).
This adds transition coverage, not another whole-act or native-pixel certification.


## Cold 800px Sonic+Tails Act2 clear (2026-09-28, candidate)

On base `f46863ed0`, the41,348-input
`lrz2-sonic-tails-cold-boss-act-arrival-800.{script,bk2}` completes both preceding
acts from ordinary cold LRZ1 entry, zero deaths, then reaches playable boss-act
position296/1196 with10 rings and Tails. Act2 opens door8, takes the upper route
past the giant-ring corridor, rejoins the lower corridor, opens door6, traverses
the late lifts/ceiling/collapsing bridge and finishes the Knuckles boulder scene.
No forward runtime change was needed. Door5 is bypassed by this upper route;
the native route retains that mechanism's direct coverage.

Full load is41127. `LevelContinuationCarry` restores the nine carried rings on
the destination screen-event update41128; an ordinary ring is collected at41228.
`TestLrzWideActTwoColdRouteCapture` adds two-cycle whole-registry replay windows
and real outgoing/live-history isolation. Its separate focused execution passed
104 checkpoints, with two replay cycles each and no failures/errors/skips.
The new test was added after that broad run compiled, so that run alone cannot
certify this additional test. No production source changed during the run.

Independent GameplayCaptureTool output matches all41,348 authored CSV rows,
zero deaths. External `lrz-bring-up/campaign-20260928-wide-cold-act2-clear-800/capture.mp4`
shows37965–41347:3,383frames,60fps,1600x448,56.383333s. Full ffmpeg decode passes;
38580/40900/41125/41300 stills inspected. The earlier door-eight clip covers the
opening climb. These are engine presentation observations, not synchronized
native pixel parity. The separate coldwide boss route now reaches HPZ. Remaining
roster/donor/viewport/native-scene matrix obligations remain open.

Wide Act2 focused validation completed on the candidate: queued Java21,
explicit root S3K ROM, `-Dmse=off -Dtest=TestLrzWideActTwoColdRouteCapture test`:
one test,zero failures/errors/skips,104 whole-registry checkpoints with two
45-input replay cycles each,51.01s test time (1m12 Maven). Door8/door6 opening,
boulder control,nine-ring destination carry,playable boss arrival and full-load
live-history isolation all pass. The separate full guard lane also passed672 tests, zero failures/errors/skips
(`-Dmse=off -Pguards test -B`,3m16s).

Integrated as source `074dafe84`, merge `46666b019`. Destination combined LRZ/
mandatory-S3K selection passes114 tests with zero failures/errors/skips,
including all three coldwide routes and their complete rewind/history checks.
Final candidate guards pass672 checks. This records the delivered slice;
remaining roster/donor/viewport and native-scene obligations are unchanged.


## Fireworm defeat and palette audit (2026-09-29)

Direct develop follow-up based on `7905de0696dbeaaaadc4f2d05f62e59953d04151`.
The previous retirement stopped collision but deliberately left frozen segments.
The earlier claim that the velocity index was unknown is disproved by
`loc_8F8F0`'s explicit `moveq #0,d0` immediately before the child draw tail.
`Set_IndexedVelocity` uses subtype 0/2/4/6 to select the first four pairs;
`Obj_FlickerMove` supplies gravity, flicker and unsigned horizontal/vertical culling.
Conversion draws without moving, and out-of-range deletion runs on the next dispatch.

`TestFirewormBadnikInstance` covers both facing directions, all four velocities,
old-velocity integration, gravity, harmlessness, no new flames while dying,
orphan capture/recreation and identical forward replay through slot retirement.
`TestFirewormArt` loads both LRZ acts and checks the head and segment/flame sheets:
ROM palette 1 and mapping palette offset zero. No palette change was justified;
palette 3 is only the invisible placement spawner.

Validation is focused: the change-based plan selects 2,945 classes because of an
unrelated pre-existing untracked S2 movie. The change modifies only Fireworm's
retired phase, with no shared movement or palette algorithm edits. Existing
LRZ route rewind and the four mandatory S3K smoke/loading checks supplement the
short regression; object/rewind structural checks run separately. Full route,
viewport/donor/roster breadth and whole-scene native pixel comparison remain
inherited gaps. Debris is player/donor independent; native culling retains its
fixed ROM rectangle rather than extending lifetime to the display width.

Completed on the above develop base plus this patch, Java 21.0.10, verified locked-on
ROM CRC32 `63522553` / SHA1 `CFBF98C36C776677290A872547AC47C53D2761D6`:

```bash
JAVA_HOME=$(/usr/libexec/java_home -v 21) python3 tools/testing/maven_queue.py -Dmse=off \
  '-Dtest=TestFirewormBadnikInstance,TestFirewormArt,TestS3kLrzRouteRewindSpots,TestS3kAiz1SkipHeadless,TestSonic3kLevelLoading,TestSonic3kBootstrapResolver,TestSonic3kDecodingUtils' \
  "-Ds3k.rom.path=$PWD/Sonic 3 & Knuckles (W) [!].gen" test
JAVA_HOME=$(/usr/libexec/java_home -v 21) python3 tools/testing/maven_queue.py -Dmse=off -Pguards \
  '-Dtest=TestObjectPriorityBucketGuard,TestObjectPhysicsStandardizationGuard,TestRewindArchitectureGuard,TestRewindFieldDispositionGuard,TestRewindTransientGuard' test
```

Results:78 focused tests and41 structural checks passed,zero failures/errors/skips.
These are focused checks, not a full-suite pass. The initial sandbox launch could
not acquire `.git/maven-admission.lock`; the completed runs used the approved
native execution environment. No trace frontier was changed or measured.

## Horizontal-button orientation (2026-09-29)

`Obj_LRZButtonHorizontal` preserves placement flip bits via
`ori.b #4,render_flags(a0)`. The draw call now passes those bits to the mapping
renderer instead of forcing right-facing art. `TestLrzButtonHorizontalRendering`
exercises both act skins, all four flip combinations, press/release and recreation.
The existing `TestLrzDoorButtonRewindSpots` supplies capture/restore and forward
replay checks for button state. This draw-only contract reads neither viewport,
donor nor character/team state; no configuration cross-product is needed for it.
Inherited route-product and native whole-scene presentation gaps remain open.

Validation: focused Maven selection on develop based on `5a855456312`; see the
2026-09-29 button entry in the coverage backlog for the command and outcome.


## Toxomister presentation follow-up (2026-09-29)

The shared object correction and focused evidence are recorded in the
[Act1 follow-up](s3k-lrz-act1.md#toxomister-presentation-and-dispersal-2026-09-29).
`TestToxomisterArt` verifies the production Act2 palette and all eight mapping
frames; object tests cover growth, dispersal and reconstruction. This is not
an Act2 route or native-pixel certification. Existing viewport/donor/team and
lifecycle gaps remain inherited.

The subsequent [facing correction](s3k-lrz-act1.md#facing-correction-after-the-presentation-fix-2026-09-29)
also applies to Act2's shared object: live player-driven flip and the next breath
now agree with `Find_SonicTails` / `Change_FlipX`.

Issue 2, 2026-09-29: `TestLrzSwingingSpikeBall.chainAndBallRenderOnTheSameCircle`
checks all four cardinal positions in both acts and rotation directions, using
ROM centre coordinates for each draw. This draw-only fix is independent of
viewport/donor/roster; hazard rewind coverage remains applicable. Inherited
whole-route/configuration/native-scene gaps remain open.

Issue 4, Fireworm initial direction audit (2026-09-29): `loc_8F77A` uses
`Find_SonicTails` only for proximity admission. The allocated head's
`loc_8F7F4` calls `Set_VelocityXTrackSonic` with `d4=-$100`; that helper
explicitly selects Player1 and `Find_OtherObject` returns right only for a
negative signed object-minus-player X word. Equality selects left. It clears
render bit0, then sets it and negates velocity for rightward travel. Placement
flip and nearer P2 do not select the initial direction. `loc_8F862/loc_8F89A`
turn after swimming half-cycles; neither routine tests walls.

`TestFirewormBadnikInstance.initialFacingIgnoresPlacementFlipAndNearerFollower`
checks all four placement flags, P1 left/equal/right, a closer opposite-side
follower, rendered HFlip, latched direction and segment velocity inheritance.
The reported scene has not been identified or reproduced, so no speculative
direction/wall-avoidance change was made. Location/team clarification remains
open. These local, player-slot-sensitive checks do not close inherited
route/configuration/native-pixel gaps.


### Background window seam (2026-09-30)

Baseline `f74e82a01`, direct `develop` work per user request. The screenshot's
horizontal cavern cut came from `LRZ2_BackgroundInit` retaining its initial
64x32 Plane-B image. Source Y=$100 wrapped to row zero rather than reading the
next layout rows. `sub_57082` and `LRZ2_BGDeformArray` already match the ROM;
changing their scroll ratios or bands would conceal the tilemap ownership bug.
`loc_5705C` calls `Draw_TileRow` every background event. The source-window renderer
now releases the seed after `Refresh_PlaneFull`, as LRZ3 already did for its
`DrawBGAsYouMove`/`DrawTilesVDeform2` paths. No new state or ROM asset data is added.

`TestS3kLrzScrollRegistrationHeadless#actTwoBackgroundKeepsLayoutRowsAcrossTheVdpBoundaryAndRewind`
boots real LRZ2 at ($2438,$629), checks decoded ROM descriptors at source
Y=$F8/$100/$108/$180, and repeats after capture/restore/forward stepping at
320/352/400/528/800. The original production classes fail the native320 case at the
32-row height assertion. The first run also had four wide-case setup failures
(the pre-existing native camera was not recreated); those are not seam evidence. Existing Act1 dome and
boss-act checks protect the other refresh consumers. This is a local presentation
regression, not additional donor/team or full-route certification; inherited
native whole-scene, lifecycle and breadth obligations remain open.

Validation uses Java 21 and absolute `sonic3k.rom.path` pointing at the existing
`Sonic 3 & Knuckles (W) [!].gen`, verified SHA1
`CFBF98C36C776677290A872547AC47C53D2761D6`. The change-based plan selects all 2951
ordinary classes, including because of an unrelated untracked S2 movie. Under
proportionate validation the bounded LRZ event change uses focused checks instead;
the shared rendering code, scroll arithmetic and gameplay are unchanged. Broad
preflight additionally reports missing Lua 5.4 and PowerShell. No broad-suite pass
is claimed.


Queued verification on the baseline plus this fix:

```sh
JAVA_HOME=$(/usr/libexec/java_home -v 21) python3 tools/testing/maven_queue.py -Dmse=off \
  '-Dtest=TestS3kLrzScrollRegistrationHeadless,SwScrlLrzTest,SwScrlLrz3Test,TestLrz2BackgroundStageMachine,TestS3kLrzDomeBackgroundHeadless,TestS3kLrzBossCameraHeadless,TestS3kAiz1SkipHeadless,TestSonic3kLevelLoading,TestSonic3kBootstrapResolver,TestSonic3kDecodingUtils' \
  "-Ds3k.rom.path=$PWD/Sonic 3 & Knuckles (W) [!].gen" test
```

Combined candidate run: 117 cases, 113 pass, 4 fail, 0 errors/skips.
A first 12-case focused retry repeated the same four viewport failures.
All candidate failures were new-test viewport assertions: the ROM extension had already opened a native-width gameplay session before
the per-case configuration. The regression now explicitly selects each
production `WidescreenAspect` and reopens the gameplay session before boot;
its targeted rerun uses the same command with
`-Dtest=TestS3kLrzScrollRegistrationHeadless`. Production code did not change
between those runs.

Visual check: `GameplayCaptureTool --game s3k --zone lrz --act 2 --x 0x2438
--y 0x629 --frames 120 --capture-from 119 --no-video`, original versus corrected
production classes. At frame 119, player (9272,1580), camera (9112,1484), the old
source-Y=$100 wrap is visible at screen Y=117. The corrected image continues the
cavern/lava rows instead of repeating its ceiling. All 120 gameplay CSV rows are
byte-identical. This is engine before/after evidence plus disassembly ownership,
not a new synchronized native capture. The macOS capture helper requested GL 2.1
against GLSL 410: a temporary copy under `target/` requested a 4.1 core context and
omitted legacy matrix calls for both captures, leaving the checked-in helper
unchanged. Initial one-frame capture was discarded because startup art had not
settled; both compared captures use the same 120-frame setup.


Final focused rerun: 12 passed, 0 failures/errors/skips (33.126s), including all
five actual camera widths, source-row checks and restore/forward replay. Together
with the unchanged checks from the combined run, all 117 selected cases passed;
this remains focused validation. Also inspected frame 119 of the corrected 800px
capture at camera (8872,1484); the visible cavern continues across the old boundary.

### Flame jet fire-shield immunity (2026-09-30)

On develop, based on `eef4474356d80e282949d6dcc62b0b4cfec2d0b6`, the flame child now
publishes `shield_reaction` bit 4 as written by both `loc_43E4E` and
`loc_43F84` in `sonic3k.asm`. The shared touch controller consequently passes
`DamageCause.FIRE` to Sonic's existing shield handling. No projectile deflection,
collision disarming, movement or lifetime change is introduced.

`TestTouchResponseManager.lrzJetFlameOnlyAllowsFireShieldImmunity` exercises
the real flame through ObjectManager against Sonic with each of the four
shield types: fire retains the shield and avoids hurt; basic, lightning and
bubble lose their shields and enter hurt. The flame remains harmful and does
not acquire shield deflection.

Focused validation (Java 21, verified locked-on ROM CRC32 `63522553`):

```bash
python3 tools/testing/maven_queue.py -Dmse=off "-Dtest=TestLrzFlameThrower,TestTouchResponseManager,TestTouchResponseProfileMapping,TestS3kAiz1SkipHeadless,TestSonic3kLevelLoading,TestSonic3kBootstrapResolver,TestSonic3kDecodingUtils" "-Ds3k.rom.path=${PWD}/Sonic 3 & Knuckles (W) [!].gen" test
```

Result: 167 tests, zero failures/errors/skips. An initial compilation attempt
used a nonexistent test getter; corrected to `isHurt()` before this completed run.
The change-based plan selected 2,952 classes, including all categories because
of an unrelated untracked S2 movie. Proportionate validation replaces that
selection for this constant object metadata repair: collision dispatch, real
shield handling, existing jet behavior and mandatory S3K loading regressions
are covered directly. Broad preflight found Lua 5.4 and PowerShell unavailable;
no full suite or structural-guard pass is claimed. Existing route/rewind,
viewport, donor and roster obligations remain inherited; this check does not
certify those products or add an act-route replay.

### Flame touch-profile guard follow-up (2026-10-06)

PR #211, starting at `96a6042f2`, declares the flame's existing touch behavior
through an explicit profile as required by the object standardization guard.
The ROM's collision byte `$98` and fire-shield bit 4, single-region overlap,
render gating and absence of shield deflection are preserved. The same real
four-shield collision regression and flame lifecycle checks above apply.
There is no new act-route, rewind, viewport, donor or roster coverage; the
inherited gaps remain. Combined validation is recorded in the
[PR task design](../../designs/2026-10-05-slay-the-robotnik.md#ci-guard-follow-up-2026-10-06).

## Full SaveGame consumer boundary — 2026-10-08

The existing Knuckles LRZ StartNewLevel full SaveGame gate (sonic3k.asm:181476) now dispatches through the semantic helper; character/zone and packed destination gates are unchanged.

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


## Physical checkpoint products and incoming replay (2026-10-14)

All five ROM posts (placement order4/1/5/2/3) receive300 products:150 supported
solo and150 explicit-roster cases. Their actual saved position and reload are
verified independently of the long cold Act1 route.

Each product approaches the literal ROM-placed star post through ordinary
movement, captures the full registered world on both sides of contact, and
replays and reverses it twice. It then invokes the production pit-death owner
twice, waits for actual GameLoop reload/title/fade/control release, and verifies
one lost life, saved coordinates/index, fresh runtime/object manager, retained
ordered roster/CPU leader identities, donor art and retired outgoing history.
Each incoming world independently captures and replays a45-input neutral window
twice in both restore directions, without hiding a second death or life loss.
All comparisons retain every registry key; no incoming raw restore crosses a
load. The configured rosters include duplicate names and seven followers;
these are finite examples of the uncapped API, not proof of every possible team.

The five cases per configuration use the actual320/352/400/528/800 presets.
Supported solo pairs are off×{Sonic,Tails,Knuckles}, S1×Sonic and
S2×{Sonic,Tails}, where the act has that character route. Six explicit configured
rosters cover native mixed/duplicate/large teams, S1 duplicate Sonic, and S2
mixed/large teams. The common test is `TestLrzSszCheckpointRoutes`; independent
census, layout witnesses and an S2 Tails/seven-follower800 witness run before
the long product method. The combined class passes888 tests, zero failures,
errors or skips, on `a8c9f892e855855f96c7ecad368e127880c9af3e` plus the final
class (SHA256`3ed4c7346c79cd06d694e7fc17cf625aaa941d4951db606702734d631115f818`),
request99024, completed2026-10-14 12:40:30 UTC. Exact commands, prerequisites,
rejected setups and the distinction from earlier qualification are recorded in
[the completion plan](../../plans/2026-10-13-s3k-playable-completion.md#checkpoint-product-qualification-2026-10-14).

This qualifies local physical contact and reload/replay products. It supplies
no cold route for every configuration, native whole-scene/audio acceptance or
combined smoke/guard/integration claim. Other matrix obligations stay open.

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
| `lrz2-sonic-tails-cold-boss-act-arrival-320.bk2` | `fbd3b97798a93334edfbad508373fff31bad2c04075ed0e77cd2151452c5f3df` | `7f529386bbcf7520ad61f1069b0569a17b59aeba3610f635ce48c4386270b3c8` | 43555:23→+11 | 43772 | 30285, 43577 | 296,1196, 6 rings, zone 22/0 |
| `lrz-knuckles-cold-hpz-320.bk2` | `9f6962af70fcb2cfe47e891e9ee402e5fe60825059c5794e8ff910dddad2d1f5` | `2852441ec293729845c6db4e435cac32a19121eaa2417204b3ffd98d98f35da8` | 49275:22→+11 | 49537 | 25112, 49297 | 1069,748, 0 rings, zone 22/1 |
| `lrz-tails-cold-act2-clear-320.bk2` | `46ad76275ca5f5248825f8f0d63e806e6dbb9d950db351838af619f4c8b125af` | `b6109f6ff75e6e33c88396f221432c504a18757363c9f3f66fb83b9cfb6b68a1` | 53047:23→+11 | 53270 | 28507, 53069 | 296,1200, 1 rings, zone 22/0 |

Validation on ef61a560f plus the retimed fixtures (`TestLrzActTwoColdRouteCapture`, `TestLrzKnucklesColdRouteCapture`, `TestLrzTailsColdRouteCapture`), focused selectors through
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

## Cold giant-ring s9 gateway and LRZ2 return (2026-10-15)

`TestS3kLrzHpzSszColdCampaign#tailsGiantRingGatewayReturnsToLrzTwo` replays one
uninterrupted controller-only native320 solo Tails movie from the declared LRZ1 boot into
the LRZ2 giant ring s9 at ($2640,$640) and back to LRZ2. No emeralds are declared.

| Movie | SHA-256 | Inputs | Source |
|---|---|---|---|
| `lrz-tails-cold-giant-ring-s9-320.bk2` | `d0e1af426f3107140446428f925eb46babf06df697634d54f88f72098fa33d93` | 50947 | inputs 0–49072 equal `lrz-tails-cold-hpz-320.bk2` (`229c5036eb936aacb38603fd2195e76baa0c150c36deae900f1fc37e9ec0ec94`, the fade-retimed `a492bba2…`; unchanged before its first retimed load at 53058); 49073–49084 are the 12-input L+A hold recorded above as entering the adjacent giant ring; then neutral |

Base ef61a560f, run `cold-g-verify` (Maven Finished 05:42:07Z): 1/0/0/0. The ring is entered
at input 49165 with `Collected_special_ring_array` bit 9 set and Saved2
(9792,1600, 1 ring, timer 20232) recorded; `SSEntryFlash_GoSS` starts Blue Sphere, which
neutral input fails; results begin at 49912; the real LRZ2 reload releases control at 50546
at the Saved2 X with the saved ring count, the collected ring is not respawned and the
emerald states stay zero. Two-cycle 45-input whole-world replays run at +60 and +200 after
release. Every input is drawn.

Not covered by this cold route: the seven-Chaos `$1701` branch. A probe with declared
`1111111` reached the sanctuary at 49188 and released control at 50080.
`HPZSSEntryControl.exitEligible` refuses the exit band while any emerald awaits a pedestal
stage. This note originally concluded that returning needs a won Super stage; that is wrong
(see the seven-Chaos section below). A failed pedestal stage also returns to LRZ2 at Saved2,
and only the band is closed. With all seven declared Super the ring pays out rings instead
of opening a stage. Blue Sphere winning inputs and the LRZ1/LRZ2 other giant rings remain
open.

Engine pictures (320 px) in `$HOME/Videos/OGGF/s3k-parity-coverage-2026-10-14/spot-checks/cold-campaign-v1/g/`
were inspected: ring approach (49080), Tails taken by the ring (49150), Blue Sphere (49400),
results (50100) and the released LRZ2 return with the saved timer and ring (50620). The results
card draws blue spike glyphs over its SCORE/RING BONUS/PERFECT labels. Native comparison
(campaign-visual lane, 2026-10-15; Tails complete run, every `Game_mode $48` results card,
won and failed): the glyphs are native, present on every card at the same places. The card's
backdrop was not: native is `$CCC` grey from the locked-on `Pal_Results` ($2E318), the engine
drew white from the S3-half copy and a hard-coded clear. Fixed in `a34473db8`
(`TestS3kSpecialStageResultsBackdrop`, red first). Pictures and provenance:
`$HOME/Videos/OGGF/s3k-parity-coverage-2026-10-14/spot-checks/campaign-visual-v1/`
(`native-tails`, `native-tails-2`, `engine-g`, `engine-g-fixed`).

### Wide boss-act arrival movie retimed (2026-10-15)

Surfaced after the rewind-snapshot rows cleared on Root 2adfa37a7: the movie was
authored under the pre-8179ccd80 double fade advance, so its full load landed 11
frames early. `FadeWindowRetimeTool` measured the owned frozen fade-out window in
the production harness, inserted the native remainder and verified one
uninterrupted replay with no death. Test frame constants move by 11 at and after
the old load. No runtime behaviour changed.

| Movie | Old SHA-256 | New SHA-256 | Windows `start:native→+inserted` | Frames | New full loads | Verified end |
|---|---|---|---|---|---|---|
| `lrz2-sonic-tails-cold-boss-act-arrival-800.bk2` | `5d3810ec279fd3a09cdbdb1dfc4299a31250149476248dfca43a78780e809f0a` | `df925a0672a333560958767c13e44856bf6fbd36d44655cb7c303ee044be0991` | 41116:23→+11 | 41359 | 24349, 41138 | 296,1196, 10 rings, zone 22/0 |

Validation: run `probe-v1` (focused queued selectors, S3K ROM, branch
bugfix/ai-s3k-route-behaviour-regressions on 2adfa37a7) passed the owning test, 0 skips.

## Seven-Chaos giant ring s9 gateway and load-frame rewind repair (2026-10-16)

This is a short positioned proof, not a cold route.
`TestS3kLrz2SevenChaosGiantRingGateway` covers native320 solo Tails and Sonic without a
donor, on integration `73d296f12` plus this slice.

**Declared boundaries:**

- Persistent progress is declared before the first dispatch: `1111111` (seven Chaos), or
  `3333333` for the payout control.
- The approach to s9 is a declared local placement: one horizontal move, `<= $80`
  vertical steps for `Load_Sprites`' Y pass, then a contact placement.
- The pedestal uses `TestS3kSanctuaryPedestalLifecycle`'s falling-contact stimulus.
- Everything else is production. The Super stage fails under ordinary neutral input; the
  END/DEL outcome stimulus is not used.

**Seven Chaos (sonic3k.asm):**

- The ring is the Super Emerald ring (`Obj_SSEntryRing` :128291-128309).
- `SSEntryFlash_GoSS`/`loc_618AC` (:128438-128477) record Saved2 at the ring and restart
  into `$1701`, not Blue Sphere. They set ring bit 9 and clear `Last_star_post_hit`, and
  the `$1701` load retires the LRZ2 history.
- `Obj_HPZSSEntryControl` (:197949-197987) converts every Chaos Emerald to gray
  (`2222222`, `Emeralds_converted_flag`). Ordinary right/left input across the band and pad
  then leaves the hub in place, because `loc_90C58` needs `$38` bit 5 (:198136-198154).
- A gray pedestal selects the stage (`loc_90926` :197827-197841), with selection and
  Super-stage replays. Neutral input fails the stage.
- The results return to LRZ2 at Saved2 (:12709-12712, :7571-7582) with:
  - the saved X and ring count;
  - the ring not respawned and the emeralds still gray;
  - `Last_star_post_hit|$80` set and the pre-ring star-post mark restored;
  - the timer running and Saved2 consumed;
  - a two-cycle 45-frame whole-world replay.

**Seven Super:** `loc_61794` pays 50 rings with no load, no flash and no Saved2, and the
same replay passes.

**Repair.** The first execution failed only at that final LRZ2 replay.
`LrzZoneRuntimeState.delayedRowcount` was 0 on the first pass and -1 after the replay.

- **Measured cause:** the capture lands on the first frame after the reload, before LRZ's
  first background event. The engine runs `LRZ2_BackgroundInit` (skdisasm 044fa46 sonic3k.asm:115750-115763), which
  the native level setup runs before frame one, at that first dispatch. Its one-shot mark
  lived on `Sonic3kLRZEvents`, outside every rewind snapshot. After a restore the replay
  therefore took `loc_5700C`'s stage-0 refresh and allocated a second Death Egg
  background. The `LRZ1_BackgroundInit` mark had the same defect: Knuckles lost the
  `$F6` Plane B chunk after a load-frame rewind.
- **Fix:** both marks now live in `LrzZoneRuntimeState`, which is captured. The seamless
  act change marks act 2's new state after its synchronous reload.
- **Red/green:** `TestS3kLrzBackgroundInitRewind` (direct LRZ2 Tails, direct LRZ1 Knuckles)
  was red 2/2 on the unpatched source (22:30:27+01:00): `[8,0,1]` vs `[8,-1,1]`, and `$F6`
  lost (`$EB`).

**Checks after the fix:** 29 focused selectors ran, 2231/0/0/0 (Finished 22:44:27+01:00):

- the two new classes;
- the LRZ neighbours, including `TestS3kLrzSeamlessActChangeHeadless`;
- both sanctuary lifecycles;
- `TestS3kLrzHpzSszColdCampaign#tailsGiantRingGatewayReturnsToLrzTwo`;
- the four required S3K checks.

**Load-frame restore (fixed 2026-10-17).** An immediate restore of a direct-boot LRZ
load-frame snapshot used to change captured scroll RAM: act 2's background X went 0 to 1 and
act 1's Y 0 to -23. The post-restore rebuild ran `SwScrlLrz.update`, which publishes those
words. `SwScrlLrz` now implements `ScrollOutputRebuilder`. The regression adds exact
immediate-restore equality at the load frame and mid-scroll, with two forward replays; see
the native-twin section below.

**Cold continuation.**
`TestS3kLrzHpzSszColdCampaign#tailsSevenChaosGiantRingFailsAPedestalStageAndReturnsToLrzTwo`
replays one uninterrupted, controller-only native320 solo Tails movie from the declared LRZ1
boot. The only declared state is `1111111` at boot.

| Movie | SHA-256 | Inputs | Source |
|---|---|---|---|
| `lrz-tails-cold-seven-chaos-s9-320.bk2` | `75b8f5d6f2cd4e150db402ae867f069797a19c7ece36ed635ac5581a207f34fe` | 53192 | inputs 0–50099 equal `lrz-tails-cold-giant-ring-s9-320.bk2`; then the authored `45 R;46 -;1 A;3000 -` (script sha256 `4a06c445…`) |

Authoring used `GameplayInputBranchTool`, restoring from a 50100-input prefix. That is a
measured candidate search, not a fitted position:

- Approaching pedestal 2 from the left always lands on its left edge.
  `SolidObjectTop` (`loc_1E42E`, skdisasm 044fa46 sonic3k.asm:42062-42088) admits the first frame with
  `x_pos(a1)-x_pos(a0)+$1B >= 0`, which leaves 0 px of margin.
- The chosen tail coasts to a stop under the pedestal and jumps straight up through the
  top-only solid. It lands on the descent at x 5805, `d0=40` inside `[0,$36)`, with
  3 px to spare in the `-16..0` height window.

On `10fdf6ab4` plus this route (Finished 23:32:36+01:00) the test passed 1/0/0/0, and the
existing s9 Blue Sphere method in the same run was unchanged (49165/49912/50546).

- The ring restarts into `$1701` at 49188, with Saved2, bit 9 and `Last_star_post_hit`
  cleared.
- The conversion releases at 50080 with `2222222` and `Emeralds_converted_flag`.
- Real input stands on pedestal 2 at 50210, and Super stage 2 loads at 50227.
- Neutral input fails it, with results at 50718.
- The LRZ2 Saved2 release at 51352 has the Saved2 X and rings, the ring not respawned,
  gray emeralds, `Last_star_post_hit|$80` and the restored star-post mark.
- Two-cycle 45-input whole-world replays pass at hub release +10 and LRZ2 return +60/+200.
- Pictures from the authoring run are in
  `$HOME/scratch/agent-tmp/codex/s3k-parity-coverage-20261014/seven-chaos-gateway-authoring/branch4/`,
  including the landing (`variant-0-50220.png`, Tails centred on pedestal 2). They are
  engine output only: there is no native corroboration of this route.

**Still open:**

- The exit band is exercised only by the short test, not by the cold route.
- History retirement across the loads is asserted only by the short test.
- Knuckles, wide presets and donors on this branch.
- A won Super stage from an ordinary ring.
- The other LRZ1/LRZ2 giant rings.
- Native corroboration of the seven-Chaos cold route itself: no native movie reaches LRZ2 s9 under
  seven Chaos (see the declared native twin below).

### Declared native twin of the seven-Chaos branch (2026-10-17)

**Why declared.** No authentic native ingress reaches this branch. Every native seven-Chaos
`$1701` visit comes from MHZ: `s3k-tails-full-chain-all-emeralds` `dez23` at 240636 and
`s3k-sonic-tails-complete-emeralds` `dez23` at 227779. All seven Super stages in those runs are
won, so no native failure return exists either.

The probe `Lrz2SevenChaosNativeProbe.cs` (external task dir `seven-chaos-native/probe`, outside
TraceChaser) runs the pinned headless host `bf3c539` (sha256 `71b949a6…`) on the locked-on ROM
`CFBF98C3…`, with SyncSettings from `s3k-full-chain-tails-all-emeralds.bk2` (`cb62a83a…`).
Its declared setup, labelled as such:

- After title Start, at `Game_mode $4C`, it writes `Player_option=2` (Tails),
  `Current/Apparent_zone_and_act=$0901`, Chaos 7, Super 0, `1111111` and converted 0.
- It sets VInt0/RNG0 once, before the initial ProcessSprites.
- It holds Tails at (s9−40, y→s9_y−8) until the placed `$85/9` ring reaches mapping 8, then
  makes one contact placement and writes no RAM afterwards.
- The hub tail `45 R;46 -;1 A` starts at native release +20, then neutral input.

A temporary engine twin runs the same declared scenario. It uses `GameplayCaptureSession`, a
direct `$0901` boot and LIMITED+RAW_RGB applied after construction. Both are diagnostics, not
certification, and make no timing acceptance claim.

| Event (frames after the declared start) | Native | Engine twin |
| --- | --- | --- |
| Contact placement | 340 | 338 |
| First `$1701` level frame | 467 | 403 |
| Hub release (object control cleared) | 1353 | 1295 |
| Pedestal 2 landing (5805,896) | release+130 | release+130 |
| Selection (`object_control $81`) | release+130 | release+131 before this slice |
| Special stage / results / LRZ2 reload | 1499 / 1902 / 2609 | 1442 / 1933 / 2567 |

Native RAM confirms the gateway contract:

- At the `$1701` restart: ring bit 9, Saved2 zone `$0901`, star post 0.
- Ceremony release, then `Current_special_stage=2`.
- The stage end writes zone `$0901` and star post `$80`.
- The results rebuild `$1701`, and the reload lands at Saved2 (9792,1600).

The hub trajectories are identical frame for frame from release. Raw-RGB comparison over the
320×224 active area (native at (14,8), no normalization) gives:

- 0 differing pixels at hub release, +20 and +130, and at intake +20.
- 420 at results +300.
- 902 at return +30, all title-card residue: the engine capture omits cards.

Findings:

- **Fixed: pedestal selection was one frame late.** `loc_908DE` calls `SolidObjectTop` and tests
  `p1_standing_bit` in the same routine (skdisasm 044fa46 sonic3k.asm:197914-197928). The engine pedestal used
  the automatic solid pass after its update, so it saw the ride one frame later.
  `HPZSuperEmeraldObjectInstance` now uses a manual checkpoint at that call point.
  `TestS3kLrzHpzSszColdCampaign`'s same-frame assertion was red (expected 50210, was 50211;
  Finished 00:34:42+01:00) before the fix.

  After the fix, the cold route selects at 50210 and the Super stage starts at 50226
  (selection+16, as native). Focused checks: 15 selectors, 2410/0/0/0 (Finished
  01:22:27+01:00), covering both seven-Chaos tests, `TestS3kLrzBackgroundInitRewind`, both
  sanctuary lifecycles (1426 pedestal cases), the HPZ sanctuary, results-backdrop, mutator
  admission and graph-rewind tests, and the required S3K four.

  The seven Tails full-chain `dez23` segment replays (`-Ptrace-replay-r7`, expected-red frontier
  harnesses) have identical totals and first errors with and without the fix (12/19/15/41/28/13/30
  errors; Finished 01:31:46 and 01:33:48+01:00).
- **Corrected test claim.** `Level` masks `Last_star_post_hit` with `andi.b #$7F` just before
  `LevelLoop` (`loc_64DC`, skdisasm 044fa46 sonic3k.asm:7945); native `$FE2A` reads 0 on the first `$0C` frame. The two seven-Chaos tests
  no longer assert that `$80` survives into gameplay. After the return the engine boolean plays
  the role of `Tails_CPU_star_post_flag`, which `Tails_Init` (`loc_137A4`, :26235) copies before
  the mask; native `$F746` reads `$80`. This is a semantic projection, not a runtime defect (S3K
  known-bugs #57).
- **Fixed: LRZ load-frame restore.** `TestS3kLrzBackgroundInitRewind#immediateRestoreIsExactAndForwardReplaysMatch`
  was red for both acts at the load frame (act 2 bytes 22-31, act 1 byte 25; Finished
  02:03:51+01:00). It was exact for LRZ2 Tails mid-scroll. `SwScrlLrz.rebuildOutput` derives
  output from the restored RAM without the native publications. Checks: 19 selectors,
  144/0/0/0 (Finished 02:07:43+01:00), covering the regression (6), the Saved2-return controls
  (gateway 4, cold s9 and seven-Chaos 2), `TestParallaxRewindSnapshot`, the LRZ scroll, dome,
  seamless, crusher, Death Egg, pattern-animation and opacity tests, and the S3K four.
- **Unattributed: intake +1** (483 px). Natively the flash is allocated in slot 5, below the ring's
  slot 6, and initialises next frame. The engine twin draws it on contact +1. The engine already
  models `AllocateObject`'s lowest free slot, so different slot occupancy under the declared
  hold is suspected; an engine slot log is needed.
- **Capture limitation, fixed (`39fb32b32`).** The capture session drew the `$1701` level during
  `SPECIAL_STAGE`, so the v1 stage frames were not comparable. It now follows Engine's dispatcher:
  the level while the entry fade-to-white is active, then the provider's own draw.
- **v2 pairs (2026-10-17).** Native v2 and engine twin v2 snapshots run every 2 frames over the first
  160 frames of the stage and of results, plus +300. They are paired on the published reveal: the
  first non-uniform frame after the white minimum.
  - Stage: both hub frames fade to white (engine by +22, native by +20). The native screen then
    stays white until +136 and reveals at +138; the engine reveals at +24. The engine's
    fade-to-white flag ends at +29.
  - Stage content: once live (reveal +20/+22) the engine shows a different Super stage, with 118
    blue spheres against native's 72. `sub_85B0` (skdisasm `044fa46` sonic3k.asm:10881) selects
    the S&K layout set from `SK_special_stage_flag`; the engine selects it only for indices 8 and
    up (S3K known-bugs #58). The longer engine stage before failing is consistent with that
    layout, and is not separately attributed.
  - Results: the native mode starts during the stage fade-out and reveals the card at +128; the
    engine reveals at +52. Paired on that event, the frames are identical for 8 frames. They then
    reach a static 420 px, mostly the digit column, which the engine draws one tile left
    (known-bugs #58).
  - The native white hold of about 116 frames before the stage appears is recorded without a
    timing claim.
  - Pictures are in `seven-chaos-native-v2`, `seven-chaos-engine-twin-v2` and `seven-chaos-compare-v2`
    (`pair_reveal_v2.json` and the reveal side-by-sides).

Pictures: `$HOME/Videos/OGGF/s3k-parity-coverage-2026-10-14/spot-checks/seven-chaos-native-v1`,
`seven-chaos-engine-twin-v1` and `seven-chaos-compare-v1`, which holds side-by-sides and
`compare.json`.


### Coarse camera discontinuity recovery — 2026-10-17

The composed source2056 retained the correct native first-chunk backward borrow
but regressed this matrix's existing800px cold route. The loader now rebuilds
its current window when signed visible-camera movement and its masked coarse
movement disagree; native backward loads keep the ROM borrow branch. The full
route is requalified without changing the movie or supplying gameplay state.
See the [repair and validation record](../../plans/2026-10-13-s3k-playable-completion.md#wide-route-coarse-camera-discontinuity--2026-10-17)
for the matched baseline, causal controls, exact commands and remaining limits.


## Knuckles current-physics first-door proposal (2026-10-21)

This is an ordinary-input exploration frontier on
`b078214e74ddbcb393cbc0173fd8c74055b0dadb`, following the accepted
[24028-input fight/handoff](s3k-lrz-act1.md#knuckles-current-physics-fight-and-act2-handoff-2026-10-21).
It does not replace the maintained middle/upper/completion movies or their
assertions. Those three methods and the unpropagated longer controllers remain
unchanged, with inherited current input5027 negatives pending. No fresh static
qualifier pair or new route rewind coverage was run in this slice.

The inlet is the same cold zone9/act0 native320 solo Knuckles, donor off,
original locked-on ROM (SHA1 `CFBF98C36C776677290A872547AC47C53D2761D6`),
ordinary title policy and normal rendering after every input. No position,
clock, ring, health, terrain or private-state seeds are supplied. Indices below
are zero-based movie inputs, not native clocks.

R5 replayed the accepted24028 inputs once, reaching the released Act2 endpoint
362/1967 with zero rings. Two finite policies each appended2400 ordinary inputs:
held Right ended2357/1980; a ground jump/glide policy reached2741/1900 with three
earned rings. Its authoring branch restored the engine's whole registry and
external held-input history only while WorldSession, Level, ObjectManager,
player and LEVEL ownership remained the same; all60 keys matched immediately
after restoration. The selected26428-row proposal preserves every accepted
input and neutral P2. It ended grounded/jump-clear, with3 lives, no hurt/death
or life loss, free controls and no pending boundary. The nearby actual Java
owners were button slot9 at2744/1838 and door slot13 at2768/1888; these are
run-local Java identities, not native object addresses.

R6 used two fresh uninterrupted cold replays of that exact26428-row proposal,
with no restoration or adaptive steering. Both reproduced input26427 exactly:
centre2741/1900, fractions3072/27904, X speed/ground speed12, Y speed0,
grounded/jump-clear/glide0, three rings/lives and free controls. The first
finite tail used the existing middle-script recipe35L/35R+A/1R/80R+A then Right.
It pressed the button and fully opened the door, but did not cross the door's
solid window; after2400 inputs it ended2384/2092 without hurt/death/life loss.
Its release at26579 changed glide1 to fall2 at2768/1909. The existing movement
owner checks released jump after glide movement/collision and divides X speed
by4 when entering fall (`PlayableSpriteMovement:993-994,1968-1984`). This
supports trying a longer held jump, not a native cause verdict for the first
trajectory.

The final policy kept35L/35R+A/1R and allowed160R+A before ordinary Right.
It stopped at genuine first-door passage after207 appended inputs, so only
35L/35R+A/1R/**136R+A** were actually emitted. No following Right tail ran.
The observed public owner events were:

| Input | Actual event / state after normal rendering |
| --- | --- |
| 26510 | Button mapping1 and door opening/timer1; button and door trigger index1 |
| 26513 | Button mapping returns0; door opening remains latched |
| 26573 | Door fully open, timer64, centre2768/1824 |
| 26580 / 26591 | Glide1→slide3, then grounded glide0 |
| 26634 | First P1 centreX beyond doorX+$1B:2796/1900, fractions4608/15616, X/ground speed336, Y speed0; grounded/jump-clear/free,3 rings/3 lives |

All207 tail observations retained the same WorldSession, Level, ObjectManager
and player, LEVEL9/1, no pending boundary, free control flags and the actual
button/door references. No hurt/death or life loss occurred. Public rows of both
R6 policies were identical through26578 before their different jump-release
choice. The button's pure mapping/trigger getters (`LrzButtonHorizontalObjectInstance:195-214`)
and door's pure timer/opening/open getters (`LrzDoorObjectInstance:169-189`) were
observed; contact predicates and terrain probes were never invoked by the
author. Their existing owners are `Obj_LRZButtonHorizontal` and `Obj_LRZDoor`;
this slice adds no native execution, descriptor/d1, pixel or clock proof.

The final **26635-input proposal** is retained outside the repository in
`$TASK_ARTIFACT_ROOT/lrz-knuckles-first-door-r6-20261021/`:

- `lrz-knuckles-cold-act2-first-door-passage-320-proposal.script`, SHA256
  `f0f39cd4d8a4b70453429ff271fb8dd2dac35a16096fd428a1c5310bf88ee74f`;
- matching `.bk2`, SHA256
  `b7ed53c9c8685c0988b6cdf042ccdaf2e2f373751557dbaec1448d54f96c13cc`.

Production InputLogAuthorTool/Bk2MovieLoader round trips and an independent
ordered script/BK2 row comparison agree on all26635 inputs, all26428 R5 prefix
rows and all24028 accepted rows. P2 is neutral throughout. The zip contains
only `Header.txt` and `Input Log.txt`, with the correct Genesis two-pad header
and26635 count, no state payload. Compact selected public rows and the finite
author sources remain with the proposal; full state series, logs and adapter
classes were consumed after inspection.

R5's sole queued author execution (session20431) completed0, Maven18.046s;
R6 sessions13843/86867 completed0, Maven16.520s/16.535s. The last R6 queue wait
notices were241s/60s; exact admission times are not inferred from those notices.
These standalone executions ran **zero JUnit tests**. Java25.0.4.1, surfaceless
EGL, null OpenAL, Lua5.4, the verified original absolute ROM, unset ambient JVM
options and no desktop display were retained. Missing measured KOS cost
profiles used deterministic estimates; no native load-time claim follows.
No runtime, POM, maintained resource/test/oracle or first/second-method change
was made. Fresh static replays, semantic replay windows and coherent downstream
route propagation remain separate work before this proposal can replace a
maintained route. The unreconstructed native floor descriptor/d1 and the cause
of the old input5027 failures remain open.


## Independent Knuckles incoming first-door check (2026-10-21)

On runtime `b078214e74ddbcb393cbc0173fd8c74055b0dadb`, the fixed26635-input
first-door proposal from the R5/R6 exploration (`ed736fd3b`) has two fresh
uninterrupted ordinary static replays. Both used the original locked-on ROM,
cold9/0 native320 solo Knuckles/off Settings, normal drawing on every input,
and the accepted public live-history recording seam23307..23452. Neither
restored, steered, seeded gameplay or invoked terrain/contact predicates.

The two original selected-public-state files are byte-identical:26635 rows,
all51 fields,6292632 bytes each, SHA256
`9fdf60e5d2588c14bb23895c0b9f9ae57fc2163dd1badd7e4dc0af0c847e247d`.
This is the complete selected player/button/door/boss/results/flow/history/owner
projection, not every object or native state. No pair field was excluded.
It retains actual initialized six-HP/gate admission20499, same WorldSession/P1/
controller but new Level/ObjectManager23397, nonempty history90/0→91/91,
released362/1967 at24027, earned rings1/2/3 at24528/24536/24544, button press/
opening26510, fully-open64 at26573, grounded landing26591 and passage26634.
Final2796/1900, fractions4608/15616, X/ground speed336, Y speed0,3 rings/3 lives,
grounded/jump-clear/free; no death/life loss, and no hurt in the2607 new Act2
inputs. Forty selected rows remain externally; both full raw series were read,
compared and consumed after inspection.

The new independent method is
`TestLrzKnucklesColdRouteCapture#coldKnucklesReplaysIncomingRouteAndFirstActTwoDoor`.
It forces normal every-input drawing and asserts those real owner/route events,
including history-retirement relations rather than a fixed history frame.
Its exact script/BK2 resources are `lrz-knuckles-cold-act2-first-door-320`:
script SHA256 `f0f39cd4d8a4b70453429ff271fb8dd2dac35a16096fd428a1c5310bf88ee74f`,
BK2 SHA256 `b7ed53c9c8685c0988b6cdf042ccdaf2e2f373751557dbaec1448d54f96c13cc`.
Production author/loader and ordered input checks preserve every26428 R5,
24028 accepted handoff and20500 miniboss row, all P2 neutral, two zip members
without a state payload. The five original method bodies and shared helpers
reconstruct byte-exactly by removing only the new method/separators; all14
existing Knuckles LRZ resources remain unchanged. The other three longer
maintained methods retain their prior current input5027 negatives; they were
not rerun here.

The accepted second method retains its68 fight/handoff windows. The new method
adds17 destination windows, using that unchanged helper's actual WorldSession/
Level/ObjectManager/mode/pending/fade guards, original input-history restoration
and strict full-key capture/restore/forward comparison:

| Purpose | Window starts |45-input endpoints |
| --- | --- | --- |
| First-door approach |26427 |26472 |
| Jump edge |26462,26463 |26507,26508 |
| Glide edge |26498,26499 |26543,26544 |
| Button pre/pressed/released |26509,26510,26513 |26554,26555,26558 |
| Full-open pre/at/post |26572,26573,26574 |26617,26618,26619 |
| Glide-to-slide pre/post |26579,26580 |26624,26625 |
| Landing endpoints pre/at/post |26545,26546,26547 |26590,26591,26592 |
| Grounded passage endpoint |26589 |26634 |

All starts follow the real23397 load; no outgoing snapshot crosses replacement.
Only43 inputs follow landing26591, so no post-landing45-input start is claimed.
There are no inputs after passage26634. The one exact new-method request
(session74285) passes **1T/0F/0E/0S**, with all17 windows and all60 registered
keys. Actual XML selected only this method with Java25.0.4.1, surfaceless EGL
and the original absolute S3K ROM property; Maven43.118s, queue wait353s.
The two qualifiers ran zero JUnit tests. Build-only test-compile passed before
the method request; no original method or whole class was rerun. Owned raw
series/logs/XML/tmp/adapter class were consumed after inspection. Missing
measured load-time manifests retained NONE/estimated costs, not native timing
proof.
This partial route is independent of the longer failing methods, not Act2
completion or HPZ/campaign/native pixel/clock/terrain-d1/positive-ring-handoff
reset coverage.

## Current Knuckles stair and lower-tube proposals — 2026-10-22

Root continued the qualified 26,635-input first-door movie on reconciled
`d454376ea23eaee513837214374be8df46dfb9ea`, then `fbeb962da` (only documentation
and four unrelated comment changes). Six queued `GameplayInputBranchTool`
requests tried 25 ordinary proposals, with normal drawing after every input.
These are controller-authoring observations, **zero JUnit tests; skips N/A**.

The first three requests died beside the oscillating blocks and stairs. An
independent source review identified a fresh stair jump that the held-Right
proposal had never tried. From the reached prefix26851, `35 R+A;48 R;35 R+A`
clears that section: the fourth request reached X4250 alive. The fifth request
jumped from actual grounded input27122 at4248/1836, entered the placed
AutomaticTunnel path21 and reached X4784, then its lower west exit. Its selected
complete partial movie ended29657 at4245/1868,14rings, alive and unhurt throughout
that new tail. Holding Right subsequently re-entered the tube; this is not an
attributed physics defect.

The sixth request tested the actual west exit at input27274,4456/2287 with
VX/G−3944. All five complete tails stayed alive and unhurt. Neutral coasting
before Left reached X3923; continued Left settled near4162/2334. None reached the
maintained middle endpoint6678/1132, upper endpoint or HPZ. Existing three long
route negatives and all semantic/rewind assertions remain unchanged.

Full 21-column prefixes were compared across every proposal in requests3–6.
Their engine-owned exploration restores are not strict whole-registry/45-input
certification or two fresh uninterrupted final-route replays. The source-supported
full-solid squash path is only a possible explanation for the early deaths:
actual side/bottom contact owner and platform Y were not retained. Empty
standing/riding columns do not exclude those contacts. No native trajectory,
terrain descriptor, pixel, positive-ring handoff or full-act claim follows.

Useful proposal scripts/BK2 and reproducible launchers remain under
`$TASK_ARTIFACT_ROOT/lrz-current-completion-20261022/`.
Consumed CSV/PNG/log/temp outputs were removed from the owned target namespaces;
compiled output and foreign native/ROM/configuration files were preserved. See
the [dated plan](../../plans/2026-10-13-s3k-playable-completion.md#current-lrz-stair-and-tube-authoring--2026-10-22)
for commands, measured intervals and remaining coverage.

## Matched current first-door regression — 2026-10-23

The unchanged maintained first-door and middle-corridor methods were compared
on historical `ae025629e971e4ff9616d5a7c400834505741e1d` and receiving candidate
`1237de4bc0d3d2c3c73d3335df91cfeff65bd099`. Complete test and all six Knuckles
script/BK2 pairs are identical; the candidate adds only the documented false
hundredths default to bundled configuration. Working configuration is absent.

| Obligation | Historical80355 | Candidate87702 | Current limit |
| --- | --- | --- | --- |
| Incoming route and first Act2 door,17 replay windows | PASS,60 keys | FAIL: death15323 | Stops in incoming LRZ1 before the explicit23307 history request/23397 destination capture |
| Middle-corridor traversal,48 replay windows | FAIL: death5027 | FAIL: death5027 | No replay window reached in either run |

Both requests execute2 tests with0 errors/skips. Historical totals1 pass/1 failure,
queue430s/Maven1:29; current0 pass/2 failures, queue750s/Maven1:52. Java25.0.5,
surfaceless EGL, original absolute ROM properties, selected identities and
streams were inspected. This proves a changed first-door outcome between
source epochs; first departure, contact owner and native cause remain unknown.
No physics, pad, timing or comparison adaptation is made. The existing
historical17-window evidence above remains attributed to its original source,
not the current candidate. Whole Act2/HPZ/campaign coverage remains open.

Exact selector, launch environment, source framing and warning limits are in
the [matched source comparison](../../plans/2026-10-22-native-gap-swarm.md#matched-lrz-knuckles-source-comparison--2026-10-23).
The two-request matched scope is closed. A separate current-source diagnostic
preparation permits source and pure-unit work only; its gameplay driver and
all historical passive observation packages remain disabled.


## Resident resources at the seamless handoff — 2026-12-02

`loc_56BD2` (sonic3k.asm:115320-115339) submits the secondary chunks
to `Chunk_table+$180` and blocks to `Block_table+$128` before the art
module. The background event claims the direct writes while Act 1's
layout is live. `loc_56CAA` (sonic3k.asm:115393-115406) then loads the
Act 2 layout and solids while keeping the resident enemy art.
`TestS3kLrzSeamlessActChangeHeadless` checks the ordered direct entries
and the reload's module submissions through the following dispatch.

The same reload preserves the results and end-sign flags. The
headless witness sets the live results flag before the handoff and
checks it after the reload. The powered Knuckles segment keeps its
ending pose through the rebase and reaches the later results-to-title
handoff.

## Incoming crusher timer causal correction — 2026-10-29

The [Act1 timer record](s3k-lrz-act1.md#native-crusher-timer-first-dispatch--2026-10-29)
attributes the incoming route deaths and corrects the crusher timer's first
native decrement. Its first measured bridge-contact difference is in Act1 at
input722; the old first-door15323 and middle5027 endpoints are not Act2 failures.
The [current qualification record](../../../status/trace-frontier-log.md#2026-10-29--lrz-crusher-timer-first-dispatch-and-route-death-attribution)
keeps maintained route outcomes separate from short object/rewind checks.
Historical17/48 destination windows, complete Act2, HPZ/campaign propagation,
positive-ring handoff and broader supported configurations are not qualified by
this timer correction alone.


Corrected-source result: the focused owner/allocation/rewind/four-anchor
selection passes93 tests without failures/errors/skips. Both unchanged maintained
Knuckles route methods still fail in Act1, at15323 (9765/2479) and5027
(5782/2869), before all17/48 destination windows. The observed bridge contact
moves from723 to the native722, and the nine sampled fields match completed
native object passes through level732. Per-input comparison still differs at
native admission hold723; it is not waived. No new Act2 qualification follows.

## Iwamodoki rider release (2026-11-02)

Iwamodoki's self-destruct tail calls `Displace_PlayerOffObject` after setting
status bit 7. The local regression in `TestIwamodokiBadnikInstance` establishes
real solid contacts for P1/P2, burns the fuse with each shield type, and checks
that both riders become airborne while a third player's separate support survives.
The focused object run passes eight tests without skips on the refreshed develop
base. This corrects the missing object-owned release; general destroyed-support ROM
bugs remain unchanged. This short object check does not qualify cold routes,
viewport/donor breadth, or whole-world rewind and forward replay; those inherited
matrix obligations remain open.

## Toxomister escape with donated movement

`TestToxomisterBadnikInstance` checks that the shared Lava Reef cloud ignores
animation byte `$09` from CD or Sonic 1. It checks scatter on CD's full timed
spin-dash release and the six direction changes needed to shake off the gas
with Sonic 1. This is object coverage. A full donor route through the corridor
remains open.

## Fireworm flame release

The [shared Fireworm check](s3k-lrz-act1.md#fireworm-flame-release)
covers flame animation, the shared random hold, the head's range check,
removal of the chain from contact and a rewind through the last active
turn. Both acts use the same classes. This object test does not cover a
whole Act 2 rewind, the art handoff at every checkpoint or every route.

## Shared hazard dispatch (2026-12-02)

The [Act 1 dispatch record](s3k-lrz-act1.md#native-hazard-dispatch-2026-12-02)
covers the shared Toxomister, fireball launcher and Fireworm implementations.
The focused selection exercises their dispatch or contact through the nearby
object, route and rewind tests. The R7 route witnesses start in Act 1.
Act 2 cold-route breadth, viewport coverage and native visuals remain open.

## Debris at the screen edge

The [Act 1 checks](s3k-lrz-act1.md#boulder-and-crusher-debris) exercise
the shared boulder and crusher code, including an armed swing outside
the placement window and rewind after a chip burst. They leave the
Act 2 return routes, viewport matrix and full-act rewind open.

## Crusher-piece rebound and collision list order — 2026-12-03

The Super Tails solo route exercises the late Flicky slots, the same-slot
Iwamodoki explosion, the fixed swing anchor and the live crusher-piece contact.
The retained list serves the earlier player touch pass. A Flicky searches the
entries published since `Obj_ResetCollisionResponseList` (sonic3k.asm:8499-8501,
35333-35360) and resolves contact before moving (sonic3k.asm:35182-35198).
The focused checks cover the two read phases, contact before movement and the
stationary left turn. The [replay evidence](../../../status/trace-frontier-log.md#2026-12-03--lava-reef-crusher-rebound-with-flicky-art)
includes the paired complete, solo Tails and Sonic+Tails comparisons. Act 2
cold-route breadth, viewport coverage and native visuals remain open.

## Moving platform side push survives the move (2026-12-04)

`loc_2588C` (sonic3k.asm:51075-51089) moves `Obj_LRZSolidMovingPlatforms`
and then calls `SolidObjectFull` on the same SST. An edge
contact sets that slot's pushing bit and the player's `Status_Push` at
`loc_1E06E` (41533-41545). The next miss finds the slot's bit and clears
both at `loc_1E0A2` / `sub_1E0C2` (41557-41577), however far the platform
has moved since. The engine keyed the latch by the platform's dynamic
spawn, and `updateDynamicSpawn` rebuilds that spawn whenever the platform
moves. The latch from the contact frame was orphaned, the miss found no
bit, and Tails kept pushing. The platform now keys its latches by the live
instance, as the other moving S3K solids already do.

In the Sonic + Tails movie Tails touches the right edge of the subtype 5
platform on row 27911 and steps off on row 27912, where the ROM clears his
push bit. `TestSolidObjectManager` drives the `$5F` y ramp through a step-off
on a frame where the platform moves. The old key keeps the push bit, and the
instance key clears it.

## Balance edge after a hurt landing (2026-12-05)

On row 30701 of the Sonic + Tails movie Tails takes his first control frame
after a hurt landing. `Tails_InputAcceleration_Path` balances on the
`next_tilt`/`tilt` pair copied at the end of the previous control frame
(`loc_138AA`, sonic3k.asm:26283-26284). The hurt routine `loc_1569C`
(29214-29226) lands through `sub_15716` and `Tails_DoLevelCollision` and has
no copy, so the pair is still the one from the last control frame before the
hit: `next_tilt` `$01`, `tilt` `$03`. The ROM takes the `tilt` branch, sets
`Status_Facing` and plays animation `$06`.

That pair is not Tails's own probe. He was airborne over empty tiles, and
`Sonic_CheckFloor` leaves both registers alone when its search finds no tile,
so the copy picked up what Sonic's AnglePos had left. Sonic was on a left
wall, where `Player_WalkVertL` (19079-19109) probes the upper edge into
`Primary_Angle` and the lower edge into `Secondary_Angle`;
`Player_WalkVertR` (18920-18949) does the same. The engine always sent the
second ground sensor to `Primary_Angle`, which is right for floor and ceiling
but is the lower edge on a wall, so it published `$03`/`$01` instead.

Two changes fix the row: the player tail skips the copy on a hurt-routine
dispatch, and wall-mode AnglePos publishes the upper sensor as the primary
probe. `TestPlayableSpriteMovement` covers both and fails without each change.

## Iwamodoki push release while the rock is off screen (2026-12-05)

In the Sonic + Tails movie Tails pushes an Iwamodoki until row 32204. On row
32205 his idle branch in `Tails_InputAcceleration_Path`
(sonic3k.asm:27830-27854) clears his own `Status_Push`, but the rock keeps
his pushing bit. He is off screen, so `SolidObjectFull` skips the Player_2
pass (41045-41054) for the next twenty frames. On row 32225 he is back on
screen while the rock is not. `loc_1DF88` (41435-41436) sends the off-screen
rock to `loc_1E0A2`, which finds the bit and writes `$0001` to `anim` and
`prev_anim`. Tails's walk script restarts at mapping frame `$07` on row
32226.

The engine reaches the same release through its off-screen solid gate, which
writes the Walk/Run word only when it can tell the object still owns the
push. Tails was no longer pushing and had no push at frame start, so the
gate dropped the word. `Obj_Iwamodoki` calls `SolidObjectFull` every frame
until it detonates (196606-196625), so the rock now declares that its
pushing bit stays authoritative across skipped Player_2 passes.
`TestSolidObjectManager` fails without the change.

## Swinging platforms are range-checked by their anchor (2026-12-05)

Sonic + Tails LRZ first differed at row 34801: Sonic's `x_speed` was `$02D3`
where the ROM shows `$0000`. In the ROM, Sonic is pushing left against an
`Obj_LRZSolidMovingPlatforms` (51052) placed with anchor `$2020`, subtype 2. The
engine had already deleted that platform at row 34512, and the one anchored at
`$2060` at row 34151. `loc_2588C` (51075-51089) ends with
`move.w $30(a0),d0 / jmp (Sprite_OnScreen_Test2).l`, and
`Sprite_OnScreen_Test2` (37321-37326) range-tests `d0`, the anchor. The engine
had range-tested the current, swinging `x_pos`. The platform now reports its
anchor as its out-of-range reference. `TestLrzSolidMovingPlatform` fails
without the change.


## Super Tails on the last bonus star update (2026-12-16)

The solo Tails run touches the second Pachinko entrance at movie input
387,039, row 9,401 of `lrz_2`. The first accepted star requests the restart.
It and the later stars still finish `loc_2D4CA` through the movement and
contact-list call (sonic3k.asm:61959-62053). The level loop checks for
restart after processing the sprites (sonic3k.asm:7921-7928).

Deleting the star on acceptance left slots 8, 10 and 11 in the list.
Retaining slot 12 lets bird 103 keep that target at Y `$078D` and
bird 105 orbit at Y `$077E`. Both used to finish one pixel too low.
`TestMutatorStageAdmission` checks denial, two overlapping stars, a single
accepted request, final movement and retirement on all three variants.
The full run accepted one request on each of nine observed entrances.

The comparison used existing native object observations, with separate
standalone and continuous replays. It matched all 32,620 completed bird
updates in Act 2 on each path. The raw comparison at row 1,294 still
differs on slot 105 during an interrupted object pass. Its completed
position is on the following lag row. The 41 lag-only and 88 frozen tail
samples add no new object updates. Standalone and continuous target lists
had different slot identities on 785 rows, with matching list lengths,
cursor and observed bird motion.

The boss segment matched 31,795 native bird observations, including
10,876 through the previously reported row 8,938. The bonus restart clears
the range containing `_unkF66C`. The recording exposes positions, not
that cursor byte. No cursor import is needed to reproduce these results.

Hydrocity 2 still has a distinct earlier allocation difference. At
movie input 54,223 the engine stars occupy slots 10, 13, 18 and 22,
against 13, 18, 22 and 23 on the cartridge. The second child's position
matches the preceding native row. The touched star and player movement
agreed. This check leaves that allocation order open.

## Floating capsule children

`TestS3kFloatingCapsuleRelease` checks this capsule's opening order,
the animals' initial motion and the explosion controller's use of
the shared random sequence. See the [shared release checks](s3k-mgz-act2.md#the-floating-capsules-release-order)
for slot limits and rewind coverage. Approach routes, teams and
viewport coverage remain as recorded above.
