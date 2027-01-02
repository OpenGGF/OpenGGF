# S3K LBZ act 1 — focused object and transition coverage

[Recorded route, December 2026](../trace/2026-12-14-five-game-trace-validation.md).
The cup elevator and miniboss must leave the player and the boss in their
live positions for the next touch scan. Compare both axes and the next attack
after the defeat sequence.

Sonic 3 & Knuckles, Launch Base act 1 (zone 6, act 0). These are focused
corrections from the 2026-10-03 trace campaign and 2026-10-07 Ribot follow-up. The act as a whole is not
certified. The recorded route is Sonic+Tails at native 320px with donor off. The
Knuckles that appears in it is the NPC cutscene, not a playable Knuckles.

| Obligation | Evidence | Remaining scope |
|---|---|---|
| ICZ2 → LBZ1 fresh entry | `TestS3kLbz1GroundLaunchIntroHeadless#icz2FreshTransitionLaunchesSonicOutOfSnow`: real fade/load/title handoff, emergence above `$05C0`, input/object-control release and controller retirement. Existing direct-entry tests retain 30-frame timing. | Sonic alone, native viewport, donor off; broader rosters/viewports, checkpoint and transition rewind remain open. |
| Solo startup dispatch | `TestS3kLbz1GroundLaunchIntroHeadless#freshSoloSetupArmsGroundLaunchBeforeOrdinaryPlayerMovement` follows the initial sprite walk and the first 30 ordinary ticks for Knuckles and Tails. It checks the held position and mapping, then the ROM launch velocity and the change from `$03` to `$01` control. | Independent fresh entries at native width. Later replay frontiers and the ICZ transition remain separate checks. |
| Flybot art admission | `TestS3kUtilityObjectRewind#flybotArtCapacityRejectsTheFourthInitializedBodyAndReopensOnRetirement` drives four live initializers, restores the waiting bodies and admits a new Flybot after retirement. | The standalone Knuckles replay supplies the native-wave comparison. |
| Tube route selection | `TestLbzTubeElevatorInstance#tubeUsesSharedAutoTunnelModeAndRawSubtype` covers solo Tails with raw subtype `$10`, Sonic, and the flagged and reverse subtypes. | The standalone Tails replay checks the moving rider and the existing seat tests cover release. |
| Cup side contact (P1 and CPU) | `TestLbzCupElevatorSolidDispatch`: real dispatch stops an airborne rolling player at the cup edge, then repeats after restore. | Other character geometry and donors |
| Cup capture/hold control and animation bit | `TestLbzCupElevatorInstance` (native P1/P2, extension, rewind) and `TestS3kLbz1KnucklesSequenceHeadless` | Full-route rewind and load/death boundaries |
| Rolling drum deletion | `TestLbzRollingDrumDeletion`: real capture and range unload, dead/extension cleanup, rewind | — |
| Miniboss box creation/recreation | `TestLbz1BoxRigRewind`: fresh owner restore, pre-creation restore, and 180 piece updates for carried and standalone boxes | Full encounter route/render checks remain separate |
| Miniboss box retirement PLC | `TestS3kLbz1BoxRestorePlc`: carried, standalone and both Knuckles rigs cross the coarse cull boundary with the ROM-backed Nemesis queue. Checks request order, an existing FIFO entry, repeat ticks and rewind/replay. | Positioned production owners at native width. Full route and visible output remain separate checks. |
| Miniboss fatal hit | `TestS3kLbz1MinibossAndTransitionHeadless`: real P1/P2 sixth hit, explosion cadence, restore/replay | — |
| Carried results → title | `TestS3kMgzLbzCarriedResultsTitleOwnership`: twelve real children through carry, rewind, publication, control release and title init; 58/59-ring tally oracle | MGZ ring difference that starts at row 9260 |
| Retained title counter reset | `TestSonic3kTitleCardKosQueue#retainedResetWaitsForArtAndLastChildMovementAndRestoresThatGate` | Full native `Obj_TitleCardWait2` presentation timing |
| Act 1→2 camera hold and size workers | `TestS3kLbz1MinibossAndTransitionHeadless#eventsFg5ReloadsLbz2WithRomWorldOffsetAndAdjustedLayout`, `TestSonic3kLbzRewindRoundTrip` | — |
| Knuckles upper camera limit | `TestS3kCharacterEvents` | ROM-backed window edges, Sonic and Tails controls, and the actual Knuckles miniboss replacing the earlier current bound with $7B6. Full spring traversal and broader configurations remain open. |
| Ribot initialization and child graph | `TestRibotBadnikInstance` and `TestSonic3kLbzRewindRoundTrip`: initialization returns before orbit, non-four gravity retained, visual children restored | Other character geometry, route/load/death boundaries and presentation |
| Recorded Sonic+Tails route | `TestS3kLbzZoneSliceTraceReplay`, 46,075 rows | Red: 1,665 errors, first row 30582 `tails_y` native `$013D`, engine `$012C`. Other widths, rosters and donors are open. |

Trace command:
`python3 tools/testing/maven_queue.py -Dmse=off -Ptrace-segments -Dtest=TestS3kLbzZoneSliceTraceReplay "-Ds3k.rom.path=<rom>" test`.
The [frontier log](../../../status/trace-frontier-log.md#2026-10-03--s3k-trace-green-campaign-summary)
has the error count after each fix.

## Corrections and ROM owners

**Miniboss box restore.** `loc_8CF1E` and `loc_8CF36` (sonic3k.asm:192607-192629)
append `PLC_MonitorsSpikesSprings` (sonic3k.asm:176718-176721) for non-Knuckles
subtype `$C`, then `PLC_LBZRobotnikAfter` (sonic3k.asm:192631-192634). Every
lingering Knuckles panel takes only the after-list. It includes bubbles at `$45C–$493`. This range
overlaps the level-backed tube elevator and smashing spikes art from
`PLC_22_23` (sonic3k.asm:199882-199885), whose tube descriptor covers `$455–$493`.
The restore requests use the ordinary logical Nemesis queue and preserve the
tube art and separate boss sheets.

**Cup contact (`bda587a99b`).** `loc_26EEA` calls `SolidObjectFull2_1P` inside
each player's control routine. It runs after the cooldown and angle gates and
before the capture test. `MANUAL_CHECKPOINT` only installs the resolver, and the
cup never called it. Older tests hid this by seeding the standing flag. At row
3714 native Sonic stops at `$11CB` (cup `$11A0` + width `$20` + padding `$0B`).

**Rolling drum (`7a85c01222`).** `loc_2C3CA` runs both `sub_2C3E8` participant
updates before `Delete_Sprite_If_Not_In_Range`. `Delete_Current_Sprite` clears
only the drum's SST and performs no `loc_2C48A` release writes. At row 9867,
native Tails is still on the object (status `$09`). The engine's synthetic
release had set the air bit, which delayed the CPU despawn.

**Cup control and animation bit (`3fa9c0a88a`, `c54cbfdf93`).** The writers are:

- capture `loc_26F26`: `$03`, which sets bit 1
- NPC helper `sub_62800`: `$81`, which clears bit 1
- parent exit `loc_6278A`: `$00`

The held routine `loc_26FF4` publishes only position, priority and mapping.
Rewriting control every held tick froze Sonic's acceleration after the cutscene
release (rows 18938–18940 natively: X speed `$000C`, `$0018`, `$0024`).

**Miniboss (`588999752d`).** `loc_7289A` installs `Wait_NewDelay`, and
`BossDefeated` writes `$3F` and returns. The first decrement happens on the next
dispatch. The engine was one row early through the whole end-sign chain (sign
allocation 21507 vs 21508, ending pose 21662 vs 21663). The explosion helper
restores through its own snapshot and rebinds to the session RNG.

**Carried results (`aea1bb0206`).** `Obj_LevelResultsWait2` tests the live
twelve-child `$30` count. `loc_2DD06` clears `_unkFAA8`, swaps the code pointer
to `Obj_TitleCard` and returns. `Obj_EndSignControlAwaitStart` restores P1/P2 when
it next observes the cleared latch, and `Obj_TitleCardInit` runs on the following
owner dispatch. Removing the old embedded-render retirement tail, the early
control shortcut and the same-pass title-init shortcut lines LBZ up exactly:

| Boundary | Native row | Before | After |
|---|---:|---:|---:|
| Last child deleted | 22187 | 22187 | 22187 |
| Publish `_unkFAA8` clear | 22188 | 22191 | 22188 |
| Control restored | 22188 | 22190 | 22188 |
| Title init | 22189 | 22192 | 22189 |

HCZ, CNZ, ICZ and MHZ error spans were unchanged. MGZ's slice went from 10,046 to
10,634 errors with the same first row (5255). Native MGZ enters results with 59
rings and the engine with 58. That makes the tally one dispatch shorter, so the
last child retires at 16509 instead of 16510. The synthetic tail had been
masking this.

**Retained title reset (`030f66cb40`).** `Obj_TitleCardWait/loc_2D810` clears
the children's `$34` movement latch. On the next stationary poll it resets
Timer and Ring_count without touching the owner's `$2E`. LBZ now resets rings at
22228, matching native; the old countdown reset them at 22227.

**Act 1→2 camera (`7324b9c50e`).** `LBZ1BGE_DoTransition` subtracts `$3A00`
from the inherited X bounds and leaves Y alone. Bounds are released only when
`Obj_EndSignControlDoStart` reaches `Change_Act2Sizes`. The three size workers
it creates (`CreateChild1_Normal`) run later in the same `Process_Sprites` pass.
Native row 22331 shows slots 35, 36 and 37 already advanced to `$4000`, `$4000`
and `$8000`. The first max-X increment is at 22334.

## Ribot initialization return — 2026-10-07

Commit `3e7e75785c8b` adds the return after visual child creation: native
`loc_8C396` initializes, branches to `loc_8C594`, then returns. Active child
`loc_8C3BC`/orbit `loc_8C41E` begins on the next dispatch. The base incorrectly
orbited during creation, leading native contact by one pass. The native hurt
is row23534; the previous row23533 claim described an early engine hurt, not a
contact absent from the ROM.

The matched 46,075-row `-Ptrace-segments` replay changed from 4,585 errors
(3,955 physics-group,630 animation) to1,665 (1,419 physics-group,246 animation),
with zero warnings. First error advanced from23533 `x_speed` (`$016F`/`$0200`)
to30582 `tails_y` (`$013D`/`$012C`). Both invocations execute one assertion-failing
test without errors/skips; the remaining trace is not green. Sixty-eight focused
object/child-graph and mandatory S3K loading/bootstrap/decoding checks pass,
without skips. See the [lane audit](../../audits/2026-10-07-s3k-parity-gap-verification.md)
for exact commands, native creation evidence and unexecuted breadth.

## Music ownership follow-up (2026-11-02)

The [cross-game music audit](../../audits/2026-11-02-music-transitions.md)
records corrected native request IDs and/or level-restore selection affecting
this route. Restoration selects the apparent playlist and P1 invincibility at
the native boundary. These local checks do not requalify this matrix’s inherited
route, viewport/donor/team, lifecycle or audible-comparison gaps.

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

## Event publication ownership — 2026-11-16

The [LBZ publication audit](../../audits/2026-11-16-s3k-lbz-event-publication.md)
records event-owned shake and background continuation, the real-load renderer
rebuild witness, and focused rewind/consumer verification. This local obligation
does not certify additional viewport, donor, roster or full-route coverage.
The smoke correction also witnesses the directed initial-process-sprites scroll
load before ScreenInit, native/tall immutable sampling, and restore-failure propagation.

## Releasing live rewind

`TestLbzRewindCompatibility` holds Right from a direct Act 1 start with
Sonic and Tails at 320 pixels and no donor. It rewinds 23 steps across
checkpoints and compares every registered snapshot with uninterrupted play
both on landing and after replaying those inputs. Other teams, widths,
donors and the act transition remain outside this check.

## Super transformation release — 2026-12-01

`TestSonic3kTransformationPalettePhase` loads LBZ1, starts Sonic's transform
after the palette pass, and checks that control stays locked through 25
gameplay passes. The 26th palette pass releases control before player
dispatch. The complete-emerald Sonic and Tails segment also matches the
smashing-pillar contact window through row 2174. The existing viewport,
donor, roster and full-route obligations remain open. See the
[replay results](../../../status/trace-frontier-log.md#2026-12-01--l11-launch-base-super-palette-release).

## Trigger bridge retained visibility (2026-12-02)

`TestLbzTriggerBridgeInstance#retainedInvisibleBridgeOmitsSolidPassAndKeepsTheRider`
publishes the retained render bit and checks real solid dispatch for a
continued rider. `loc_25FFE` (sonic3k.asm:51743-51761) calls
`SolidObjectFull2` only with the retained bit set. A hidden pass keeps
the rider latched, and a subsequent visible pass checks the collision
width again. The Sonic+Tails segment observes the offscreen secondary
rider.

## Super ring clock during cup ejection (2026-12-02)

`TestSonic3kSuperStateRewind#ordinarySuperRingClockWaitsThroughTheHurtLandingPass`
checks that an active Super form retains its ring counter during a hurt
dispatch. `loc_122BE` (sonic3k.asm:24479-24506) omits ordinary powered
control, including when that pass lands. The live Sonic+Tails segment
covers the cup's ejection and the ring count before normal control resumes.

## Speed shoes during Super (2026-12-02)

`TestNativePlayerSpeedWords#s3kShoesReplaceThePoweredBankAndSurvivePlayerRewind`
checks the shoe award, expiry and player restoration. The Sonic+Tails
segment checks the native monitor award and the resulting Tails flight
step. The ordinary S3K roster uses the native speed words while the
monitor, water transitions and shoe expiry own their writes.

## Orbinaut setup and rolling-drum handoff (2026-12-02)

`TestOrbinautBadnikInstance#placeholderVisibilityCompletesRestoreBeforeAllocatingChildren`
checks that an Orbinaut below the viewport holds no orb slots while it
waits for its placeholder to be drawn. `loc_85B02` (sonic3k.asm:180391-180393)
restores the body operation. The following `loc_8C64E`
(sonic3k.asm:191737-191741) allocates the children before the first
movement. The Sonic+Tails segment exercises the resulting slot order
when Sonic rolls from one drum onto the next. The act-spanning slice
retains its existing green comparison.

## Tube elevator release seat (2026-12-02)

`TestLbzTubeElevatorInstance#releaseDispatchKeepsNativeSeatWhenSolidEstablishesOrdinaryStanding`
checks the frame that releases a captured rider in the object loop.
`loc_2A1B6` (sonic3k.asm:58304-58318) publishes the rider's height after
the elevator's solid call. The Sonic+Tails segment exercises the release
beside an invisible block and the resulting position history used by Tails.

## Coasting on a platform with Down held (2026-12-02)

`TestScriptedVelocityAnimationProfile#s3kCoastingRiderKeepsDuckWhileLogicalDownIsHeld`
checks a coasting Tails on a moving platform. `Tails_Roll`
(sonic3k.asm:28498-28525) preserves the prior Duck animation while Down
is held, even when this dispatch makes no crouch write. Releasing Down
selects Walk. The standalone segment checks the retained Duck and the
spindash that follows.

### Cup-elevator release standing bit (2026-12-03)

A jump from the cup clears its own standing bit in `loc_26F46`
(sonic3k.asm:53127-53149). `LBZCupElevator_PlayerControl`
(sonic3k.asm:53091-53105) delays the next solid call for $12 updates.
The first eligible `SolidObjectFull2_1P` dispatch reaches the clear-bit
path (sonic3k.asm:41110-41129). A rising player in the top overlap keeps
the Y correction from `loc_1E154` (sonic3k.asm:41651-41681) and stays
airborne. The focused cup dispatch test checks the clear at release
and the first eligible correction, including unchanged Y fraction and
velocity.

A read-only BizHawk 2.11 replay from power-on confirms the cup's two
Y writes on input row 203,445 (one-based), which matches trace f9744.
After player movement reaches $00F0.9D00, cup slot 29 subtracts one
and then adds two. The player finishes at $00F1.9D00 with Y velocity
-$0058 and the standing bit clear.

### Robotnik's post-collapse camera worker (2026-12-03)

`loc_8CC8C` (sonic3k.asm:192362-192369) queues the miniboss-box art
and allocates a camera worker after Robotnik's slot. The
`Obj_IncLevEndXGradual` callback (sonic3k.asm:178250-178267)
continues independently through Robotnik's second rise, reaches
the $3EA0 limit, and deletes itself. The focused witness removes
Robotnik and confirms the admitted worker still advances the limit
with its own $4000 accumulator.

### Miniboss tracking on the hit frame (2026-12-03)

`Touch_Enemy` (sonic3k.asm:20945-20958) closes the body hitbox as
soon as it accepts the attack. The miniboss still dispatches the
tracking routine at `loc_724E2` (sonic3k.asm:151524-151569) before
`loc_7285A` (sonic3k.asm:151879-151891) installs the rising flash
routine. The focused test checks that the first dispatch moves by
the tracking velocity and consumes one flash count. Subsequent
dispatches rise two pixels until the tracking routine returns.
The tracker reads P1's current X at `loc_72502`
(sonic3k.asm:151539-151543). The arm publishes its own coordinates
through `loc_72902` (sonic3k.asm:151938-151941), and the next touch
scan reads the same coordinates at `Touch_Width` and `Touch_Height`
(sonic3k.asm:20710-20740). The zone slice checks that the outer arm
hits Tails on the native frame and knocks him away from the arm.

## Collapse and signpost allocation (16 December 2026)

The carried box opens its ten panels in later slots. Their animations
can outlive the original box. The boss, arm panels and explosion
controller own independent turns. On defeat the sign controller keeps
the boss slot. Both the sign and the base search **after** their parent.
`TestLbzSignpostAllocation` exercises the carried box and the two
Knuckles boxes, including table exhaustion, the wall anchor and a
restore that recreates the children.

A second issue preceded the fight. The thrown bomb's animation changes
command on the cartridge's forward read. The seven extra updates in
the old implementation changed where the first blast columns appeared.
The controller now sets up before moving. Each column moves before the
next request. The previous visible bounds control when the bomb gives
way to the columns. A sign bump also gets a 100-point label where there
is room. The award itself survives a full table.

The table gives the sign and base slots together. The diagnostic used
`a0f0bf370f` with the Launch Base and sign changes. The four native
recordings are `lbz_completerun` and the team, Tails and Knuckles
campaigns' `lbz` segments. These are local row numbers.

| Recording | Collapse starts | Sign appears | Previous pair | Recorded and corrected pair | Eligible dumps near sign |
| --- | ---: | ---: | --- | --- | ---: |
| Standalone | 18,656 | 21,508 | 24, 25 | 29, 30 | 77 |
| Team | 9,865 | 12,045 | 25, 26 | 29, 30 | 108 |
| Tails | 15,414 | 17,680 | 23, 24 | 29, 30 | 84 |
| Knuckles | Separate path | 14,919 | 8, 9 | 14, 15 | 116 |

Use `OGGF_SLOT_PROBE=1` and `OGGF_SLOT_PROBE_FULL=1` with
`-Ptrace-segment -Dtest=TestTraceSegmentLocalizer` and the four
segments supplied through `-Dtrace.segment=@<list>`. Each comparison
starts 500 rows before the sign and ends 699 rows after its arrival.
Slots 4 through 92 agree on occupancy on all 385 eligible dumps.
The team score label had been absent on nine dumps beginning at 12,123.
The first 241 rows from each of the three collapse starts supply 35
more dumps apiece. Those 105 also agree.

The four whole recordings cover 146,228 physical rows. The strict
replay compared 145,582. The diagnostic compared 10,213 eligible slot
dumps across the full recordings and found 2,474 with differences
outside the selected windows. Occupancy cannot establish every object's
identity, exact animation, position or visibility between dumps.

The rewind scan now distinguishes a holder from the objects declared
inside it. The box rig holds piece state while the nested panel is an
object. Both the panel and the other new owners have to pass the
destructive round trip. The check ran 1,114 isolated cases and counted
263 separately declared object graphs without missing prerequisites.

## Tunnel exhaust after rewind

`TestAutomaticTunnelObjectInstance` takes a snapshot with the first
two puffs in flight. It compares the controller, smoke frames and
velocity against the uninterrupted side exit until the controller
expires. This check uses the same exit speed in both acts. The
[Act 2 check](s3k-lbz-act2.md#restoring-the-laser-and-exhaust)
covers the water spray.

## Boss explosion art

Both miniboss rigs use the same explosion sheet. `TestS3kBossExplosionArt`
checks that a fresh Act 1 load supplies it before either rig breaks up.
