# S3K Lava Reef Act 1 coverage matrix

[Recorded route, December 2026](../trace/2026-12-14-five-game-trace-validation.md).
The Fireworm spawner and the score pop-up keep their slots until their own
delete routines run. Follow the animal, score and spilled rings through the
next allocation. In the drill fight, check the previous sprite pass when a
bird keeps a target below the visible screen. The hand's last contact and
the parked hand have different touch-list behaviour.

The [shared rock checks](s3k-aiz1-sonic.md#breaking-rocks-from-above)
include a sidekick hitting a `$68` rock from below. Only the striking
character regains their incoming vertical speed. `LRZ1_Sprites`
(sonic3k.asm:203509-203511) places three of these rocks.

## Powered release and run animation — 2026-12-01

The standalone Super Tails and powered Knuckles `lrz_2` fixtures both play
native Lava Reef Act 1. Super Tails takes the `word_15320` release tier in
`loc_152A8` (sonic3k.asm:28792-28800). The ordinary Tails release and the
Sonic/Knuckles powered table retain their own speeds. Knuckles keeps the
`loc_17E2E` (sonic3k.asm:33177-33186) run threshold when his form activates
and when the powered profile is restored.

The movement witness checks ordinary and powered release at the same charge.
The Knuckles witness checks the effective profile after ordinary activation
and after restoring a powered snapshot. The [completed replay comparisons](../../../status/trace-frontier-log.md#2026-12-01--s3k-lava-reef-1-powered-release-and-run-animation)
cover the elevator release and terrain landing. The later replay divergences
and broader route and presentation obligations remain open.

Title-owned enemy-art batch (2026-11-07): the [LRZ submission audit](../../audits/2026-11-07-lrz-enemy-art-submission.md)
records the missing native Fireworm-segments/Iwamodoki/Toxomister recipe for both
acts. `TestLrzEnemyKosOwner` proves admission, ROM order/destinations, completion
and restore/forward replay in both acts. The Knuckles `lrz_2` fixture is native
Act 1 despite its suffix: its results-art FIFO abort is resolved; the existing
row 604 mapping frontier remains. The Act 2 `lrz_3` witness retains its row 49 ring
frontier. Exact common-row comparisons add no ERROR on baseline clean rows;
newly reached suffix rows have no paired baseline. These bounded witnesses do
not renew the cold-route, viewport, donor/team or native pixel obligations below.

Big-door lifetime maintenance (2026-11-03):
`TestLrzBigDoorPersistence.openingFinishesAndClearsShakeAfterCameraLeavesNativeWindow`
checks that opening runs through tick 64 and clears shake after the camera leaves,
then permits ordinary unload on the next dispatch. Existing placement-bit and rewind
checks remain alongside it; the Sonic+Tails LRZ segment grades the resulting CPU
visibility boundary. Broader cold-route, viewport, donor and team gaps below remain inherited.


Routine selection update (2026-10-27): the reviewed full configuration products
and long cold-campaign qualifications in the [local budget record](../../research/2026-10-27-local-validation-cost.md#thirty-minute-local-command-target)
now require explicit `exhaustive-audit`. Short real contact, lifecycle and
restore/forward witnesses remain routine. Historical qualification rows retain
their original source/input scope; a current smoke pass does not renew deferred
cold reachability, accumulated route state or every replay window.

Game / canonical zone / act: S3K `S3K_LAVA_REEF_1`, engine zone `$09` act index 0,
ROM `Current_zone_and_act = $900`, SKL object set (`Sprite_ListingK`, SK Set 2).
Character routes: Sonic + Tails, Sonic, Tails (falling intro at `($100,$20)`) and Knuckles
(start `($10,$7AD)`, intro run) through the act to the miniboss, results and the seamless
`-$2C00` handover to Act 2. Owning plan:
[LRZ bring-up](../../plans/2026-09-17-lrz-bring-up.md); starting inventory:
[LRZ placement inventory](../../research/s3k-zones/lrz-object-inventory.md).
Status: traversal families, miniboss, results and seamless handoff implemented.
Positioned320/800 boss-to-Act2 routes and palette-ramp replay pass. Fourteen preserved
native320 ordinary Sonic+Tails cold routes now include miniboss defeat, results and
playable Act2 at31440inputs, with185 full-registry replay spots. The complete route
uses no gameplay seeds and has zero deaths. A separate Tails-solo native320 cold
route now clears the act and reaches playable Act2 in 29,157 inputs, with 58
full-registry 45-input restore/replay spots and no deaths, as recorded in the
[October 13 current qualification](#current-route-qualification-2026-10-13). Other character/donor/width products,
lifecycle coverage and native whole-scene acceptance remain open. The cold800
native-pair route clears Act1 in25,650 inputs with115 two-cycle replay windows
and seamless history isolation. Bounded [composed-source smoke/guard qualification](../../plans/2026-10-13-s3k-playable-completion.md#completed-composed-source-qualification) completes on `aaff73747`, with the separately attributed inherited CLI assertion; develop source delivery and owned-worktree cleanup are complete.

Incoming: level select / data select `$900`, SOZ2 end boss -> `$900` (verified as a request and
load at the end of the campaign, not the route entry). Outgoing: seamless `$901`.

Widths / donors / characters / teams (support authority `LaunchProfile.sanitizedFor`,
same roster as HPZ and DDZ): current widths 320/352/400/528/800 (older rows retain historical presets); supported character/donor pairs
off x {Sonic, Tails, Knuckles}, S1 x Sonic, S2 x {Sonic, Tails}; teams: solo, Sonic+Tails,
S1 Sonic+Sonic duplicate, S2 Sonic+Tails, Sonic+Tails+Knuckles at 800.

Five claims are tracked separately and never aggregated: **implemented**, **cold-reachable**,
**rewind-verified**, **native behaviour matched**, **visually matched**. Nothing below certifies
the act.

Current `TestS3kLrzPlacementCensus` passes with609 placed objects and zero placeholders.
Historical slice3 baseline: **21 built a `PlaceholderObjectInstance`**, `$9A` and `$9B` (239 at `035e48a58`, 205 after slice 1,
199 after the dash elevator, 171 after slice 3b, 170 after the corkscrew, 98 after the rest of
3a and 3c, 83 after `$21`, 77 after `$22`, 75 after `$9C`); 331 live rings (332 records minus
the leading `(0,0)` sentinel). The baseline only ratchets down.

## Rock crusher camera bounds on entry (2026-12-02)

`Obj_LRZRockCrusher` (sonic3k.asm:197095-197155) sets the maximum X
and target maximum Y before creating its children. `loc_901F4`
(sonic3k.asm:197170-197200) starts moving the minimum bounds on the
following object pass. `TestLrzRockCrusher` checks both dispatches
with different camera positions. The complete Sonic and Tails replay
crosses this handoff while Tails is still recoiling.

## Collapsing slab and crusher cleanup (2026-12-01)

`TestSolidObjectManager.lrzSlabSkipsOnlyTheCollapsePassAndResolvesBeforeFinalRelease`
covers an existing Tails ride, Sonic's attempted landing during collapse, and
the final contact pass before both riders are released. The slab's standing
latches stay with its live slot when the placement becomes eligible to respawn.
The witness also checks that the collapse dispatch plays the sound exactly once.
`TestLrzRockCrusherResources.cleanupRestoresBothEnemyArchivesThroughTheGlobalQueue`
covers the two ordered archive submissions at crusher retirement. The cartridge
witnesses are the Sonic + Tails complete run and standalone Knuckles LRZ.
Broader routes, viewports, donors, and native presentation retain the obligations
listed in this matrix.

## Native hazard dispatch (2026-12-02)

The Toxomister child-slot witness leaves an earlier slot empty and verifies
that the cloud still follows the body. The wake witness places the badnik's
centre outside the viewport and checks the waiting sprite's wider bounds,
the saved routine's return dispatch, and the first breath. The fireball
launcher witness puts the launcher's centre outside the viewport and leaves its
sprite bounds visible on the next dispatch. The Fireworm witness checks the
position on both the velocity initialization and first movement dispatches.
`TestIwamodokiBadnikInstance.detonationWaitsForEveryFuseScriptEntry`
checks the full `byte_8FC30` fuse through the native explosion dispatch.
`TestIwamodokiBadnikInstance.theFragmentsPublishCollisionBeforeTheirFirstMovement`
checks the child initialization, collision publication, and first gravity step
as separate operations.
The [R7 comparisons](../../../status/trace-frontier-log.md#2026-12-02--s3k-lava-reef-hazard-dispatch)
cover the corresponding character contacts and record the later frontiers.
Broader cold routes, viewports, donors and native presentation remain open.

### Toxomister puff slots

The child-slot witness checks that spawning the puffs leaves a vacant slot
below their cloud untouched. `loc_8FDD8` (sonic3k.asm:196841-196849) calls
`CreateChild1_Normal` (sonic3k.asm:177015-177044), which allocates only after
the cloud and stops if that part of the object table is full. Leaving the
lower slot available preserves the launcher, still sprite and hidden monitor
allocation order on the complete route. The resulting spilled ring checks the
floor one dispatch earlier and retires before Tails can collect it.

## Sinking-rock rider transfer (2026-12-02)

The sinking rock reads the same standing bit that the solid helpers write.
The real rock-to-spring route test sees the spring take over the rider and
checks that the rock rises on its next dispatch. The existing jump-off test
checks the standing bit survives until the rock's own pass when a player
jumps. Object and rewind tests seat riders through the manager's bootstrap API.
The [R7 comparison](../../../status/trace-frontier-log.md#2026-12-02--s3k-lava-reef-sinking-rock-rider-transfer)
records the observed contact and later route frontier.

## Miniboss defeat during the slam wait (2026-12-02)

The slam's hit callback can replace its native wait continuation.
`loc_7871A` (sonic3k.asm:160258-160266) still runs the wait tail in that
same dispatch. The component cases check both a positive timer and the
underflow into the new callback. The
[powered Knuckles replay](../../../status/trace-frontier-log.md#2026-12-02--s3k-miniboss-and-capsule-dispatch)
checks the signpost timing through the victory pose.

## Sinking-rock art binding correction (2026-09-29)

Base: `dfd74e9791f663279f097b3cb0a52c27f71b3936`, current `develop` worktree.
`Obj_LRZSinkingRock` at ROM `$4279E` loads mappings `$42834` and art word
`$40D3`; its Act 2 branch uses `$4090`. The Act 1 registry instead used
`ArtTile_LRZMisc` (`$3A1`), displaying unrelated object tiles. Only that
registration changes; a dedicated constant preserves the distinction.

`TestS3kLrzSinkingRockArt#loadedSheetUsesTheRocksTerrainTiles` boots both
real acts, checks the two mapping frames (three/two pieces, exact dimensions
and tile offsets), palette 2, and all twelve level-pattern bindings. On the
unfixed base, Act 1 fails at tile 0 and Act 2 passes (2 tests, 1 failure,
0 skips). Both pass with the correction. ROM SHA-1:
`CFBF98C36C776677290A872547AC47C53D2761D6`.

Focused validation on the candidate: **154 tests, 0 failures/errors/skips**,
including all 82 art-registry tests (the ROM-conditional mapping crawler ran),
two renderer corruption checks and three rock restore/forward-replay spots:

```bash
python3 tools/testing/maven_queue.py -Dmse=off \
  "-Ds3k.rom.path=$PWD/Sonic 3 & Knuckles (W) [!].gen" \
  '-Dtest=TestS3kLrzSinkingRockArt,TestSonic3kPlcArtRegistry,TestPatternSpriteRendererCorruptionGuard,TestLrzSinkingRockObjectInstance,TestLrzSinkingRockRewindSpot,TestS3kAiz1SkipHeadless,TestSonic3kLevelLoading,TestSonic3kBootstrapResolver,TestSonic3kDecodingUtils' test
```

The change-based plan (`run_categories.py --base dfd74e9791f663279f097b3cb0a52c27f71b3936`)
selects 2,945 ordinary classes plus guards because the registry/constants files
are unclassified (and also sees an unrelated untracked S2 movie). Proportionate
validation uses the focused command above: shared decoding, rendering and
scheduling algorithms are unchanged. This is not a full-suite result.

This PRESENT/ORACLE correction is independent of viewport, donor, character
and team: all consumers use the same immutable art registration. Existing
interaction/rewind contracts are unchanged. Full route/configuration and
native whole-scene gaps remain inherited; this local check does not certify them.

Visual verification was attempted with `GameplayCaptureTool --game s3k --zone lrz
--act 1 --x 0x4F3 --y 0x500 --frames 40 --every 20 --stills 20,39 --no-video`,
using the same ROM and a temporary capture directory. It failed before gameplay
at shader compilation: the available OpenGL context does not support GLSL 4.10.
No screenshot or native pixel-match claim is made.

## Current route qualification (2026-10-13)

Pinned develop `5e2f51f07917d5eff8ac120007dac55327f93f32` reproduces the old
Tails zero-ring death at input19460. The replacement ordinary controller route
now passes `TestLrzTailsColdRouteCapture#coldTailsClearsActOneAndRestoresTraversalFightAndHandoff`
on parent `12d6c372e`:29,157 cold inputs, 58 full-registry45-input restore/forward
spots, all six miniboss health decrements, results, native act rebase and
playable Act2 at427/1973 with zero deaths. The native Toxomister facing, damage
and cloud drain remain unchanged. The first18,560 inputs are preserved; ordinary
six-frame release, braking, attacks and dodges repair the rest. The approach
retains nine rings and the handoff retains one until the ordinary Act2 title
reset. Endpoint rings remain zero as before.

The original focused replacement completes1 test,0 failures/errors/skips in32.012
seconds Maven time. Its earlier28500+45 raw-registry window crossed the28507
seamless act change and was rejected (`s3k:9/0` into `s3k:9/1`). The initial
interpretation as missing cross-act restoration is superseded: this load
intentionally retires outgoing live history, already asserted by
`TestLrzWideColdRouteCapture#coldTeamClearsActOneAndReleasesPlayableActTwoWithIsolatedHistory`.
The Tails test now records actual outgoing live history and requires the earliest
available destination frame to exceed it; this assertion passes in the final
three-method selection (3 tests,0 failures/errors/skips,37.95 seconds in class).
Valid45-input windows remain28450 before and28530 after the handoff. The final focused qualification is recorded
in the [October 13 follow-up](../../plans/2026-09-17-lrz-bring-up.md#playable-completion-follow-up-2026-10-13).
Other lifecycle/configuration products and native pixel matching remain open.

Knuckles native320 and pair800 cold walks through this act pass on the committed
omitted-title assembly dependency `d9b11f7db`; their selected replay windows are
later Act2/boss windows, so this does not requalify every Act1 spot. The complete
ordinary Tails route now reaches playable HPZ in62,524 inputs; its focused
Act2 and boss qualification passes as recorded by the corresponding matrices.

## Obligations

| Obligation + spot | Contract / oracle | Config cases | Test binding | Implementation | Result (revision) | Gap / action |
| --- | --- | --- | --- | --- | --- | --- |
| BASELINE: placed object and ring census | `LRZ1_Sprites` `$1F6E50` (609), `LRZ1_Rings` `$1F874C` (332 records, 331 live; `loc_EB52`/`loc_E8BE`) | native | `TestS3kLrzPlacementCensus` | implemented | pass, `3418eba6e` | Ratchet target 0 placeholders |
| ENTRY: `$900` resources, bounds, object set, title card | Registry/sprite/screen-event tables; `Sonic3kLevelResourceProfile` | native | `TestSonic3kLevelLoading`, `TestS3kLrzFallingIntroBootstrap` | implemented (inherited) | pass | Not re-verified for this campaign |
| ENTRY: falling intro / Knuckles intro run | `loc_68A6`; `LRZ1_BackgroundInit` Knuckles `$F6` chunk | native 320 | `TestS3kLrzFallingIntroBootstrap`, `TestS3kLrzDomeBackgroundHeadless#knucklesGetsTheBackgroundChunkAndSonicDoesNot` | implemented | pass | The `$F6` write is background row 1 column 4, and the Sonic half asserts the placed layout does not already hold it |
| PRESENT: parallax, bands and shake | `LRZ1_Deform`, `LRZ1_BGDeformArray` `$40,$20,$10x5,$100,$10x3,$20`, `ApplyDeformation` at `HScroll_table+$00C`; hand-walked band runs for camera `($800,$320)` | 320 and 640 | `SwScrlLrzTest`, `TestS3kLrzScrollRegistrationHeadless` | implemented | pass, `bbd156d37` | Visually matched only against the previous fallback (clip `02`), not against native |
| PRESENT: animated tiles ch0/ch1 and `AniPLC_LRZ1` | `AnimateTiles_LRZ1` / `loc_282D0` (ch0 phase, unsigned `mod $30`), `loc_28364` (ch1 `& $1F`), split tables `word_2834C`/`word_283D2`, `Anim_Counters+1/+3` seeded `-1` by `Animate_Init`, `AniPLC_LRZ1` `$28A6A` after them | native | `TestS3kLrzPatternAnimation` (all 48 ch0 and 32 ch1 phases against the ROM art bytes; channel order before the scripts) | implemented | pass, `1ef1256ca` | Visually matched by clip `03`; not compared with a native capture |
| PRESENT: palette cycles | `AnPal_LRZ1` | native | `TestS3kLrzPaletteCycling` | implemented (inherited) | pass | Not re-verified for this campaign |
| PRESENT: rock sprites | `Draw_LRZ_Special_Rock_Sprites`, `sub_1CB68`, window `loc_1CAF4` (front `Camera_X-8` forced to 1, back `+$150`), vertical `0 <= y - Camera_Y + 8 < 240`, emitted at the end of priority level 0 (`Render_Sprites_NextLevel`) | native + wide | `TestLrzRockSpriteRenderer` | implemented | pass, `fbbb793f7` | Wide viewports widen the back key only (presentation choice, recorded in the renderer); the ROM's missing sprite-budget check is reproduced, not guarded |
| EVENT: runtime state and rewind adapter | `Events_routine_bg`, `Events_bg+$0C/$10/$12`, background camera copies, `LRZ_rocks_routine`, stored camera bounds, `ShakeScreen_Setup` | native | `TestS3kLrzScrollRegistrationHeadless#runtimeStateCaptureRestoreRoundTrips` | implemented | pass | Words for later slices join the same state; no route rewind spot yet |
| EVENT: screen-event chunk edits and rock crusher | `LRZ1_ScreenEvent` `Events_bg+$0C` both signs (`a3` is `Level_layout_main`, long entries, so `$38`/`$3C`/`$40(a3)` are foreground rows 14/15/16 and `$1D(a1)` is column 29); `loc_90512`/`loc_9056E` | native | `TestS3kLrzCrusherChunkEditHeadless` | implemented | pass, `cfa443e13` | The headless case asserts the placed layout differs at the first edited cell before the request, so a no-op could not pass |
| EVENT: dome regions and locked background | `sub_56DCA`/`word_56F88` (three 5-word rows), `sub_56DAC`, `Obj_56EA0`, `LRZ1_BackgroundEvent_Index` stages 0/4/8, `Draw_delayed_rowcount $F` | native + wide | `TestLrzDomeRegions`, `TestLrzBackgroundStageMachine` (5), `SwScrlLrzTest` locked and pinned modes, `TestS3kLrzDomeBackgroundHeadless#lockingInsideARegionRewinds`, `TestLrzDomeLavaPlatform` | implemented | pass | State, stage machine, scroll and a whole-composite rewind spot inside a locked region. **Not visually verified and not verifiable today**: the engine's act 1 background plane draws no visible pixels at the dome, proved by an absurd-offset ablation, so no clip can show the lock ([s3k-known-bugs](../../../status/s3k-known-bugs.md)) |
| OBJECT: lava blocks `$6E` (34 placements, 4 subtypes) | `Obj_InvisibleLavaBlock` -> `bset #4,shield_reaction` -> `Obj_InvisibleHurtBlockHorizontal`; `sub_1F58C` mask `$73` | native, all five shield states | `TestSonic3kInvisibleHurtBlockHObjectInstance` | implemented | pass, `bbd156d37` | Fire-shield clip deferred to slice 3 (no teleport-and-walk route from a `$05` monitor to a `$6E`); clip `05` shows the hurt |
| OBJECT: dash elevator `$1E` (6 placements, 6 subtypes) | `Obj_LRZDashElevator` / `sub_4301C`: latch on `anim == 9`, ride on `anim` 2 or 9, push `8 + spin_dash_counter` negated when facing right, position clamped to `(subtype & $7F) * 8` | native 320, Sonic + Tails | `TestLrzDashElevatorObjectInstance` | implemented | pass, `1e01edaa0` | Clip `08` and a capture of the `($8A0,$50C)` placement travelling exactly 400 px; no wide or donor row yet, and no rewind spot mid-ride |
| OBJECT: doors and switches `$19` (15), `$1A` (1), `$1C` (10), `$1D` (2) | `Obj_LRZDoor` (`tst.b Level_trigger_array[subtype & $F]`, one-way latch, `GetSineCosine($2E) asr #2` negated over 64 frames), `Obj_LRZBigDoor` (unsigned Y band `[y+$40,y+$C0)` and signed X `>= $50`, `asr #1` added, `Screen_shake_flag` held at `-1`), `Obj_LRZButtonHorizontal` (`swap d6 / andi.w #3` side touch; subtype bit 6 -> bit 7, bit 4 -> latch), `Obj_LRZShootingTrigger` (`(subtype & $F0) >> 2` period, `Touch_Special` `collision_property`, `sub_42EC0` only for `anim == 2`) | native 320 | `TestLrzDoorsButtonsAndTriggers` | implemented | pass, `d2c58f148` | Cold-reachable for `$1C`/`$19` (route v5 opens the `$04` door from the level start); rewind-verified by `TestLrzDoorButtonRewindSpots` (before/active/after + forward replay). The `$1C` buttons are now solid to land on as well as to walk into: `loc_1E154` re-reads `width_pixels(a0)`, which this caller sets equal to its `d1`, and the shared `d1 - $B` reconstruction gave a ten-pixel landing strip (`TestS3kLrzButtonHorizontalLandingHeadless`, cold-route row 3154). Still owed: wide and donor rows, a cold-route spot for `$1A` and `$1D`, and `sub_42EC0` on a route. The big door now uses the shared per-placement respawn bit; same-X isolation, persistent return, fresh reset and rewind checks are recorded below |
| OBJECT: corkscrew `$15` at `($1240,$3D8)` | `Obj_LRZCorkscrew`: half-open horizontal and inclusive vertical capture box, `ground_vel` floored to `$600` then `+$10` a frame to `$1000`, accumulator high word as the ride parameter, `$700` end, both exits `neg.w ground_vel` | native 320 | `TestLrzCorkscrewObjectInstance`, `TestLrzCorkscrewRewindSpot` | implemented | pass, `9b0608d96` | Capture floor and acceleration confirmed against native rows 3393-3400; clip `14`; rewind-verified. No wide or donor row, and no cold-route spot |
| OBJECT: traversal families `$16 $17 $18 $1B $1F $20 $21 $22` | Per-id `Obj_LRZ*` routines and tables: `$16` `sub_42636` capture/ride/eject with the leftward speed floor at `-$400`; `$17` the `$2E` sine angle; `$18` the subtype-in-pixels trigger distance; `$1B` `render_flags` bit 7 gating the shot; `$1F` the four-second cycle; `$20` `sub_43604`'s chain; `$21` `loc_43128`'s `y_vel` accumulator, `RawAni_43196` and the `loc_1E10E` crush branch; `$22` `loc_4397E`'s grind and `loc_4389E`'s roll | native 320 | `TestLrzWallRideObjectInstance`, `TestLrzSinkingRockObjectInstance`, `TestLrzFallingSpikeObjectInstance`, `TestLrzFireballLauncher`, `TestLrzLavaFall`, `TestLrzSwingingSpikeBall`, `TestLrzSmashingSpikePlatformObjectInstance`, `TestLrzSpikeBall` | implemented | pass, `f0b7a6eff` | Clips `16`-`23`. Rewind spots for `$16`, `$17`, `$18`, `$1B`, `$1F`, `$20`, `$21`. Owed: wide and donor rows, act 2 skins, a rewind spot on `$18`'s landing boundary (needs real terrain) and route spots |
| OBJECT: rock crusher `$9C` subtypes 0 and 2 | `Obj_LRZRockCrusher`: `Check_CameraInRange` over `word_901B8`/`word_901C4`, the two `loc_901F4` camera latches, the `bchg #0,$38` rumble, `loc_90512`'s two request shapes, `word_902EC` drop targets, `byte_904AC` piece shake | native 320 | `TestLrzRockCrusher`, `TestS3kLrzCrusherChunkEditHeadless` | implemented | pass, `cfa443e13` / `98a8c7261` | Clip `24`. `loc_90368`'s badnik art requeue waits for slice 4's remaining consumers. Cold controller contact/release and full-registry replay are covered by the crusher/lower-east routes below; subtype and breadth gaps remain |
| OBJECT: badniks `$99 $9A $9B` (74 placements) | `Obj_Fireworm`, `Obj_Iwamodoki`, `Obj_Toxomister`; `PLCKosM_LRZ` | native 320 + 400, S1 donor, four rosters | `TestFirewormBadnikInstance`, `TestIwamodokiBadnikInstance`, `TestToxomisterBadnikInstance`, `TestS3kLrzCompatibilityMatrix` | implemented (all three) | pass, `cad4a2e07` | Clips `25`, `26`, `27` (the worm) and `28` (the mist catching a player and pinning him). `$9A` has no touch collision at all: it is a solid block with a fuse. `$9B`'s mist is a player hook -- an eighth off the speed a frame and a ring a second, escaped by a spindash or six left/right reversals. `$99` is four ROM objects: an invisible spawner, the head (the only attackable part, and the only one with DPLC art), four segments that each wait `word_8F940` frames before joining, and a flame on each segment. Later cold routes cover retired Fireworm contact, Iwamodoki fragments and crusher encounters; the cloud special-response correction and pending-contact rewind are recorded under2e56d7141 below. Full placement/roster breadth remains open |
| REWIND: route-position spots for `$18`, `$1A`, `$9C` and `$9A` | `loc_428D6`'s `MoveSprite` + `ObjCheckFloorDist` landing (needs real floor data), `Obj_LRZBigDoor`'s opening ramp, `Check_CameraInRange`'s rumble release, `Obj_Iwamodoki`'s lit fuse | native 320, act 1 entered at fixture route rows | `TestS3kLrzRouteRewindSpots` (4) | implemented | pass | `$18` (mid-fall and landed) and `$1A` compare the whole composite and require the diverging frame to change something first. `$9C` and `$9A` compare the parent's own ROM fields instead, so these legacy checks alone do not prove child recreation; later cold-route checks compare the full registry across live crusher and Iwamodoki interactions. **Coverage limit:** these enter the act at a route position, they are not walked to from the level start. Later cold shield-route checks cover `$1D` projectile interaction; the original attempted placement latch is not credited by that result |
| BREADTH: rosters, viewports and the S1 donor for every slice 3/4 class | Configured roster, `SCREEN_WIDTH_PIXELS`, `CrossGameFeatureProvider`; the S1 donor's own `playerCapability().spindashEnabled() == false` | Sonic / Sonic + Tails / Tails / Knuckles, 320 and 400, donor off and `s1` | `TestS3kLrzCompatibilityMatrix` (10 rows) | implemented | pass | Asserts the live roster, the viewport reaching the camera, the donor's capability rules reaching the playable, and a ready ROM-backed renderer for every art key a slice 3/4 class draws from. Broken on purpose once with a nonexistent art key: all ten rows failed. It does NOT re-assert registry id resolution, which `TestS3kLrzPlacementCensus` pins exactly |
| OBJECT: shared families already concrete (105 rows, 340 placements) | SK Set 2 pointer table | native | `TestS3kLrzPlacementCensus` (classification only) | implemented | classification pass | Per-subtype behaviour unverified |
| BOSS: miniboss `$9D` at `($2CA0,$880)` | `Obj_LRZMiniboss`, `off_7854C` 11 slots, `collision_property` 6; `sub_78C14`'s `$20` invulnerability; `sub_78CF4`'s `collision_property 4` hands and `loc_78D2C`'s `$38` flags | native320 +800 positioned | `TestLrzMinibossInstance`, `TestLrzMinibossHitPath`, `TestS3kLrzBossRewindHeadless`, `TestLrzPostBossPaletteRouteCapture` | implemented | pass, clips `29`-`32` | The whole fight is filmed end to end from one capture (`raw-45-lrz1-miniboss-full-fight`): arrival and arms (`29`), a hit and its flash (`30`), the right hand's fourth hit and its arm peeling (`31`), and the sixth drill hit and the defeat (`32`). Three hits fit one 95-frame slam window; the hands take one hit per pass through jump height. **Coverage limits**: the capture is a positioned entry at `($2C00,$600)`, not a cold walk-in, and it is Super Sonic with all seven emeralds, which is what the recorded native run is from its row 24174 but is not the ordinary-Sonic fight. Later follow-ups add native/wide positioned controller fights and boss-graph restoration; the ordinary native320 cold team fight is now verified below; donor/roster breadth remains open |
| LOAD: results and seamless `$901` handover | `loc_56CAA` rebases players/objects/camera; `loc_78AA8` post-results palette ramp and release | positioned320/800 Sonic with declared355rings/seven emeralds | `TestS3kLrzSeamlessActChangeHeadless`, `TestS3kBossDefeatSignpostFlow`, `TestLrzPostBossPaletteRouteCapture` | implemented | Positioned boss/results/Act2 routes and mid-ramp whole-registry replay pass; see 2026-09-23 handoff follow-up | The original stale lava plane and stuck results claims are superseded by the implemented ramp/release. Ordinary native320 cold team handoff is verified below; broader roster/donor checks and seamless timeline policy evidence remain open. |
| ROUTE: cold act 1 from the level start | Controller-driven from `($100,$20)`, no teleport or ring seeds | native320 Sonic+Tails | `TestLrzColdRouteCapture` (14 independent input routes) | native320 cold team complete | Through playable Act2(2357,1980) at31440inputs, zero rings/deaths;185 full-registry replay spots, clear follow-up below | Other route products remain open. Earlier corkscrew/door/shield/crusher frontiers are closed by the dated follow-ups below; strict native parity remains a separate claim. |
| ORACLE: strict segment replay | `TestS3kSonicTailsLrzSegmentTraceReplay`, `TestS3kTailsFullChainLrzSegmentTraceReplay` | `-Ptrace-segments` | — | — | see [trace frontier log](../../../status/trace-frontier-log.md) | Slice 11 |

## Execution evidence

Worktree `.worktrees/ai-lrz-bring-up`, ROMs by absolute path, `maven_queue.py -Dmse=off`.
Slice 0 (`3418eba6e`): `-Dtest=TestS3kLrzPlacementCensus,TestSonic3kRingPlacement,TestS3kLrzFallingIntroBootstrap,TestS3kLrzPaletteCycling,TestSonic3kLevelLoading`
= 65 tests, 0 failures, 0 errors, 0 skips. Shared ring change re-checked with
`TestS3kAiz1SkipHeadless,TestSonic3kBootstrapResolver,TestSonic3kDecodingUtils,TestRingManager,TestS3kAiz2BigRingCollision,TestS3kAiz2BigRingFormation,TestS3kCnzLateSSEntryRingPlacement,TestRingSparkleDelay`
= 59 tests, 0 failures, 0 errors, 0 skips.
Slice 1 (`bbd156d37`): focused batch of 1263 tests, 0 failures, 0 skips, plus `-Pguards` 669 tests,
0 failures. Media: `raw-00-lrz1-before/`, clips `00a-lrz1-baseline-before-work.mp4`,
`02-lrz1-parallax-before-after.mp4`, `05-lrz1-lava-block-before-after.mp4`.

### 2026-09-22 continuation: actual boss graph restoration

`TestS3kLrzBossRewindHeadless` uses a declared arena entry at `(2C00,600)`.
It captures unfolded arms, production hit flashes and defeat debris, explicitly
removes live children, then restores and compares every world snapshot entry and
one-frame forward replay. Both tests pass; direct eligible touch calls make this
rewind evidence, not controller-route completion. The inherited missing child
constructors and resurrection of retired arms are fixed; see the
[campaign audit](../../audits/2026-09-22-sk-zone-bring-up.md#rewind-findings-from-the-continuation).
Cold route, donor/team/viewport fight breadth and native comparison remain open.


### Runtime art queue follow-up (2026-09-23)

The miniboss now submits its ROM module and explosion PLC at `loc_78592`,
retaining the native 48-update wait. `TestLrzMinibossResources` tests the actual
boss's one-time submission and all module pixels. The resource/boss/rewind/art
selection passed 108 tests with no skips; three separate rewind structural
checks also passed without skips. Native Nemesis scheduling is not established
by this repair because the existing S3K PLC application is synchronous.

#### Arrival capture correction (2026-09-23)

The runtime-art arrival videos starting at `$2C00,$600` omitted the ROM
priority switch at `$2BA0,$750`; their low-priority Sonic is invalid approach
setup, not priority-parity evidence. Replacement setup `$2B70,$750` crosses
that marker using production controller input. Capture CSV includes
`high_priority`; the latch regression also exercises restore/forward crossing.
The shared arena-centering follow-up below supersedes the then-open widescreen
framing issue; native gameplay bounds remain authoritative.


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
This is not cold full-act or whole-scene native certification. Subsequent
[Act2 follow-ups](s3k-lrz-act2.md#death-egg-background-follow-up-2026-09-23) implement
the Death Egg and clip repeated terrain outside the finite layout. The remaining
Plane B seam is presentation polish, not the former missing-owner/repeated-terrain defect.

### Automatic bounds mask follow-up (2026-09-24)

The user replaced per-arena activation with a shared bounds-derived default.
Native camera/player words remain unchanged; presentation masks outside the
native view union, with world-relative fade history for newly covered visible
pixels and deterministic rewind. The 99-case focused geometry/GPU/presentation/
SSZ-route/required-S3K selection passes without skips. Positioned800 activation
footage is under `campaign-20260924-bounds-activation-800` in this zone's external
capture directory. SSZ additionally has GHZ800/400 and MTZ800/352 defeat/release
captures; all zero deaths. This does not close cold-route or cross-game breadth
obligations; combined delivery checks remain pending.

The follow-up destination-bound trial uses the shared boss gate's already-known
`_unkFAB4/_unkFAB6` rectangle, preserving `loc_85D06`'s live native ramp. Static
fades on level columns toward that destination rather than following the moving
current boundary. A 12px edge strip fades more slowly (45–90 ticks); interruptions
reverse from current opacity. The refreshed positioned800 preview is
`campaign-20260924-bounds-destination-feather-800/capture.mp4`; all 600 gameplay
rows match the prior capture and no deaths occur. Shared presentation/GPU/gate
checks pass 46 tests; LRZ boss/rewind/camera and required S3K regressions pass 109
with no skips. Full delivery and inherited breadth obligations remain open.

Player-aware bounds trial: two positioned800 simple-crossfade demos in external
`campaign-20260924-player-aware-mask/{original-input,turn-back}/capture.mp4`
cover entering destination bounds and returning to the current-bound strip.
Both have600 frames, unchanged probe/input gameplay and zero deaths. A return
at129 reverses opacity on that frame and clears by146; re-entry near289 resumes
fade-in. TestLevelBoundsMaskGeometry covers body extent, both edges, multiple
participants, follower suppression and inverted bounds. The focused78-test
selection plus corrected geometry-fixture rerun is described in the arena design;
this adds no cold-route, donor or complete viewport-breadth claim.


Latest mask revision supersedes the destination/player-aware trials above:
current native bounds remain authoritative throughout staged entry, and each
side has one shared crossfade deadline. Production 800px previews are in
`campaign-20260924-shared-edge-mask/{original-input,turn-back}/capture.mp4`
under the same external LRZ archive. Both600-frame runs retain identical gameplay,
zero deaths and complete decodes. Sixteen focused transition/geometry/GPU/gate/
presentation tests pass without skips; see the arena design for exact selection.
This is positioned presentation evidence, not additional cold-route coverage.


Source/target shape refinement replaces the carried fade deadline from911aad01b:
each changed effective boundary crossfades from the displayed mask with fresh
shared progress. Latest production previews are
`campaign-20260924-lock-shape-crossfade/{original-input,turn-back}/capture.mp4`.
Both600-row gameplay sequences remain identical, with zero deaths and complete
video decodes. The same16 focused tests pass without skips. Earlier/current
bounds remain authoritative until the final gameplay lock takes over.


## Cold corkscrew continuation (2026-09-24)

From campaign base `24813a647`, the cold ordinary Sonic+Tails route exposes a
missing `move.b #0,angle(a1)` in `loc_422E6`. The stale approach angle `$12`
survived the controlled ride and contaminated the first free step after
`loc_42396`. Clearing it at capture reproduces the ROM operation, with no
widescreen or fixture-specific behavior. A focused assertion fails before the
fix (expected0,actual18). Corkscrew unit/rewind plus the four mandatory S3K
bootstrap classes pass72 tests with zero failures/errors/skips.

`lrz1-sonic-tails-cold-corkscrew-320.{script,bk2}` preserves4501 controller frames
from the normal falling intro through rocks/door, the horizontal button,
corkscrew capture/ride/release and lower westbound platforms. No setup overrides
are used. `TestLrzColdRouteCapture` checks21 whole-registry45-frame replay spots
and the ROM's release row: input3558 centre`$1235,$057C`, velocity`$F000,0`,
ground speed`$F000`. The endpoint is `(2746,1186)`,93 rings, live Sonic+Tails.
This is a partial act route, not a completion claim.

Its first rewind run failed at input950: eight retired Fireworm body segments
changed `preUpdateCollisionFlags` from0 to`$98` after recreation. Their deleted
heads were absent, so consulting only the old head link lost the ROM's permanent
`loc_849D8` collision clear. The segment's already-captured `retired` state now
keeps it harmless independently of that link; a focused detached-head check and
the real cold route exercise the boundary. Final verification: queued Maven `-Dmse=off -Dopenggf.test.gl.native=true`
`-Ds3k.rom.path=$PROJECT_ROOT/s3k.gen -Dtest=TestFirewormBadnikInstance,TestLrzColdRouteCapture test`
passes11 tests,zero failures/errors/skips,75 seconds including compilation; the
4501-frame route and all21 replay checkpoints pass in7.72 seconds.

The change-based plan against `24813a647` falls back to full ordinary categories
because of the new route-test owner. Focused iteration is appropriate for these
two local object changes: capture state, actual release, segment retirement and
real registry recreation are directly exercised. The full combined campaign
selection remains required before integration, and is not replaced by these
focused checks.

Capture `$VIDEO_ROOT/lrz-bring-up/campaign-20260924-corkscrew-corrected-320/capture.mp4`
shows3350–4500; all4501 state rows have zero deaths. Stills3394/3565/4400 are
inspected and the full MP4 decodes cleanly. The subsequent Fireworm change only
corrects restored worlds and does not alter this uninterrupted forward capture.
See the [frontier log](../../../status/trace-frontier-log.md) for the bounded
native comparison and later unresolved position/ring disagreements.


### Shooting-trigger shield response (2026-09-24)

After `71e341556`, the next cold-route disagreement is a projectile hit at4568.
Native aux slot23 (`loc_42EE8`) travels `(2409,1221)` at4564, then deflects to
`(2401,1220)`, `(2393,1219)`, `(2385,1219)`, `(2377,1218)` at4565–4568.
The engine continued to `(2417,1229)` and hurt Sonic at `(2424,1233)`.
Native `status_secondary=$11` identifies a fire shield. The initial informal
lightning-shield description was wrong; deflection uses bit3 independently of
the fire-immunity bit4.

`loc_42E00` writes `bset #3,$2B(a1)` when creating this shot. The projectile
omitted both that shield-reaction bit and the deflection callback. The new
response uses the existing canonical single-region shield profile and transcribes
`Touch_ChkHurt_Bounce_Projectile`: word deltas, native angle/trig, multiplication
by`-$800`, arithmetic shift8, then permanent collision clear. Motion fractions
remain intact for the existing `MoveSprite2` update and the new collision-enabled
state is captured by the generic rewind owner. A focused four-direction test
fails before the change (expected reaction8,actual0).

Queued Maven `-Dtest=TestLrzShootingTriggerProjectile,TestLrzDoorsButtonsAndTriggers,TestS3kAiz1SkipHeadless,TestSonic3kLevelLoading,TestSonic3kBootstrapResolver,TestSonic3kDecodingUtils test`
with `-Dmse=off` and absolute S3K ROM passes79 tests,zero failures/errors/skips
(75 seconds including compilation). The subsequent native-GL `TestLrzColdRouteCapture`
run passes both routes,zero failures/errors/skips (11.64 seconds test,30.868 total).
`lrz1-sonic-tails-cold-shield-320` preserves4901 inputs from normal entry and adds
8 full-registry replay spots around projectile deflection and its following
route (29 across the two cold routes). At4568 the test requires a live deflected
shot with collision0 and negative X velocity, Sonic's retained shield, no hurt,
and native centre `(2424,1233)`. Endpoint `(2206,1334)`,95 rings, live team.

`$VIDEO_ROOT/lrz-bring-up/campaign-20260924-shield-deflection-320/capture.mp4`
shows4500–4900. All4901 state rows have zero deaths; stills4563/4568/4630/4820
were inspected and the full video decoded cleanly. The longer unchanged input
now first diverges in player Y at4951 (1417 versus1421), X at5021 (2188 versus2187),
and dies at7040. The dash-elevator continuation is the next cold-route frontier;
this does not erase the earlier ring-count or intro comparison differences.
Combined campaign checks and native whole-scene acceptance remain pending.


### Dash-elevator jump-off (2026-09-24)

After `3e7f4f80b`, the next difference is input4951: native Y1421 with launch
velocity`-$680`, engine Y1417 with the same velocity. The collision-trace hook
shows Y1421 before the dash elevator's solid checkpoint and Y1417 afterwards;
the checkpoint reports no contact. Every preceding checkpoint retains Y1421.
The lift's movement itself matches through4950.

`loc_43000` calls `SolidObjectFull`, whose standing-bit/airborne branch
`loc_1DC98` clears support and returns. The engine's old generic standing record
had already been cleared by an earlier object checkpoint. With no provider
declaration for the remaining per-object standing bit, the lift fell through
into new-contact overlap correction. `airborneStaleStandingBitReturnsNoContact`
already models the native early return; the elevator now opts into it together
with `airborneRiderUnseatRequiresOwnCheckpoint`. The first flag alone fails the
same regression: earlier checkpoints have already consumed the riding record.
Both declarations are required to retain ownership through the native return.
(2026-10-31: the second declaration was deleted; every object now releases an
airborne rider only at its own helper call.)
Shared collision code is unchanged. The real cold-route regression fails before this
change (expected1421,actual1417), preserving the exact native launch assertion.

`lrz1-sonic-tails-cold-elevator-320` preserves5001 ordinary input frames, with4
additional whole-registry replay spots around charging, descent and jump-off.
The earlier two route tests remain independently runnable. Final queued native-GL
`-Dtest=TestLrzDashElevatorObjectInstance,TestLrzColdRouteCapture test` with
`-Dmse=off -Ds3k.rom.path=$PROJECT_ROOT/s3k.gen` passes10 tests,zero failures/errors/
skips (85 seconds including compilation; three route tests19.71 seconds).
The preceding broader focused run passed the mandatory S3K loading/bootstrap
classes but failed the new launch assertion; it is not reported as a green run.
There are33 full-registry replay spots across the three cold route fixtures.

The longer unchanged input now matches player Y through5175 and X through5591
in this local post-elevator comparison. The next disagreement is Y5176:
engine1474,native1444; X5592:engine2785,native2790. The route dies9527 versus7040
before this fix. Earlier intro/ring disagreements remain; strict whole-prefix
parity and full-act completion are not claimed.

The selection plan against `3e7f4f80b` falls back to full ordinary categories
for the route-test change. This iteration uses focused validation because the
production change only declares the existing per-provider full-solid contract;
actual launch, descent, contact release and rewind are exercised directly.
The combined campaign still requires its full delivery selection.

Verified engine recording: `$VIDEO_ROOT/lrz-bring-up/campaign-20260924-elevator-jump-fixed-320/capture.mp4`
shows inputs4800–5000 (201 rendered frames); the5001-row state log has zero
deaths. Inspected descent4880, launch4951 and airborne5000; the full video
decodes successfully. This is engine presentation evidence, not native pixel matching.

### Dash-elevator charge-byte selection (2026-09-24)

At `1c9269fbf`, ordinary input5176 first disagrees vertically: engine1474,
native1444. Collision checkpoint observation shows the lift itself moving31
pixels, then correctly carrying its rider; this is a separate arithmetic defect.
`loc_43082` adds byte `spin_dash_counter(a1)`, the high byte of the big-endian
8.8 counter used by the player's word-sized charge/decay operations. The engine
used `counter & $FF`, converting fractional decay into whole push. It now reads
`(counter >>> 8) & $FF`; signed direction, 16.16 integration and range clamps
are unchanged. The existing unit test had seeded8 instead of`$0800`, reproducing
the same interpretation error. Correcting the seed fails before the production
fix (expected196608,actual131072); coverage now also checks fractional`$01E0`.

The independent5501-frame `lrz1-sonic-tails-cold-charge-320` fixture preserves
ordinary cold input and adds5 whole-registry replay spots around recharge and
decay. Its native comparison assertion expects grounded rider2208,1444 at5176.
This does not certify whole-prefix parity or the remaining act.

Charge-byte verification at the working tree based on `1c9269fbf`: queued
`-Dmse=off -Dopenggf.test.gl.native=true -Ds3k.rom.path=$PROJECT_ROOT/s3k.gen
-Dtest=TestLrzDashElevatorObjectInstance,TestLrzColdRouteCapture test` passes11
tests,zero failures/errors/skips (90 seconds). Four cold routes now cover38
full-registry replay spots. Engine video
`$VIDEO_ROOT/lrz-bring-up/campaign-20260924-charge-corrected-320/capture.mp4`
contains381 rendered frames (5120–5500),5501 state rows and zero deaths;
5176/5250/5450 inspected and full decode succeeds.

The corrected longer input has a transient one-pixel Y difference5248
(engine1631,native1632), matching again5249; the cause is not yet attributed.
A later hurt event5591 is absent natively (engine2787,1701 with recoil,
native2787,1706 still descending), causing first X difference5592. That
contact is the next route target. Unchanged long input dies9181; route duration
alone is not a correctness measure. Cold full-act completion remains open.

### Exploding-rock fragment shield response (2026-09-24)

After `163781be9`, the consequential contact at5591 is an Iwamodoki fragment
near2790,1717. The engine loses its fire shield and recoils toY1701, while
native continues descending atY1706. `loc_8FB90` explicitly sets
`shield_reaction` bit3 before installing `S3KBadnikProjectile_Main`. The class
described this in its comment but implemented neither the reaction bit nor
the deflection callback/profile. It now uses the existing canonical deflection
profile, applies `Touch_ChkHurt_Bounce_Projectile`'s signed-word angle and
`-$800` velocity, and permanently clears collision. Position fractions and
the existing `loc_8FBB8` gravity/animation remain intact; no shared touch logic
changes. The new four-direction unit oracle fails before the change (expected
reaction8,actual0). A5701-frame ordinary cold route adds5 full-registry replay
spots across detonation/deflection and checks actual fragment damage clearing,
retained shield and native player position5591.

Validation: queued native-GL absolute-ROM object/route/mandatory-S3K run
(`-Dtest=TestIwamodokiBadnikInstance,TestLrzColdRouteCapture,TestS3kAiz1SkipHeadless,
TestSonic3kLevelLoading,TestSonic3kBootstrapResolver,TestSonic3kDecodingUtils`)
ran71 tests with one test-expectation failure: the longer route inherited95
rings, but both native and engine collect99 by5700. Object/mandatory-S3K tests
passed. Corrected only that endpoint expectation, then queued
`-Dtest=TestLrzColdRouteCapture test`:5 tests,zero failures/errors/skips,46.258
seconds. All43 replay spots across5 cold routes pass. The selection plan against
`163781be9` is broad; focused iteration covers this object-only change directly,
while the combined campaign still owes full delivery validation.

`$VIDEO_ROOT/lrz-bring-up/campaign-20260924-shrapnel-deflection-320/capture.mp4`
shows5510–5700 (191 rendered frames),5701 state rows,zero deaths. Inspected
5589/5591/5640 and decoded the full video successfully. Subsequent long ordinary
input first disagrees after5500 atY5776 (1802vs1807), thenX5777 (3222vs3226).
Nearby objects identify the lava-fall drops at3264,1824/1776 during the hit.
Their documented bit4 is fire-shield immunity, not the bit3 deflection used
above; the drop currently lacks that reaction declaration. This is the next
implementation target, together with the same omission on launcher fireballs.
The long run dies7040; survival duration is not proof of parity. Earlier
transientY5248, intro/ring differences and full-act completion remain open.

### Fire-shield immunity on falling lava and fireballs (2026-09-24)

At `51f6670eb`, contact5776 takes the fire shield while overlapping falling
lava at3264,1824/1776. Native remains at3224,1807 without recoil.
`loc_436EE` and `loc_42BF6` both write shield-reaction bit4 on their respective
children. The drop/fireball providers omitted it; their comments incorrectly
called this a missing deflection capability. Bit4 selects fire-shield immunity
in `Touch_ChkHurt`; bit3 selects the distinct projectile-deflection path.
Both providers now publish`$10` through the existing touch-profile mapper;
shared damage handling is unchanged. Unit tests fail before the change
(expected16,actual0 for both) and distinguish immunity from deflection.
A6001-frame cold fixture adds5 whole-registry replay spots around the real
falling-lava crossing, checking retained shield and native position5776.

Queued verification with native GL and absolute ROM:
`-Dmse=off -Dopenggf.test.gl.native=true -Ds3k.rom.path=$PROJECT_ROOT/s3k.gen
-Dtest=TestLrzFireballLauncher,TestLrzLavaFall,TestTouchResponseManager,TestLrzColdRouteCapture test`
passes95 tests,zero failures/errors/skips,108seconds (six cold routes38.60s).
There are48 full-registry replay spots. The selection plan against`51f6670eb`
is broad; focused iteration exercises the two providers, shared touch contracts
and real crossing without claiming a full-suite pass. Campaign delivery
selection remains required.

Verified video`$VIDEO_ROOT/lrz-bring-up/campaign-20260924-fire-immunity-320/capture.mp4`
contains271 rendered frames5730–6000,6001 state rows,zero deaths; inspected
5776/5805/5950 and full decode passes. The unchanged12000-frame diagnostic
input now reaches its budget alive, including special-stage return; this does
not certify the act or special-stage parity. The next local post5700 difference
isX5940 (3573vs3574): collision tracing reports a side hit on
`LrzDoorObjectInstance` while standing on the button. Engine speed is reset to0
where native advances with72. First laterY5968 is1826vs1827. Select the
door/button interaction next; earlier transient and intro/ring gaps remain.

### Slot lifetime behind the button-operated door (2026-09-24)

At `bc4e3285d`, door3600,1817 starts moving5909 while native starts5908.
At5940 engineY1772/native1771 produces the first side blockage. Native button
slot5 precedes door10; engine door10 precedes button27. A cold observation
shows old bridge328, sinking rocks1272/1344/1416 and landed spikes640/704/768
still allocated long after the camera has left them.

`Sprite_OnScreen_Test` is not drawing-only: its unsigned coarse-X comparison
branches to `loc_1B5A0`, clears respawn bit7 and deletes. The LRZ implementations
had disabled shared unload after following that mistaken guide assertion.
Removed the overrides for sinking rocks, falling spikes and smashing platforms;
intact collapsing bridges use normal unload, while their post-collapse
`loc_39CE8` countdown genuinely has no range tail and remains independently
owned. Door timing is not patched or keyed to the route.

The guide claim originated in`e45a2428cf`; the sinking-rock override was
introduced in`d38a4aa343`. Both skill mirrors now explain the helper body and
phase distinction. The sibling audit finds an unresolved HCZWaterWall rationale
and records it in S3K discrepancies without changing HCZ behavior. Checked
DEZ energy-bridge and LBZ cup providers already have real range predicates.
The cold regression at2000 fails before correction on stale bridgeX328.

Verification: queued native-GL absolute-ROM
`-Dtest=TestLrzColdRouteCapture,TestLrzSinkingRockObjectInstance,TestLrzFallingSpikeObjectInstance,
TestLrzSmashingSpikePlatformObjectInstance,TestLrzSinkingRockRewindSpot,
TestLrzFallingSpikeRewindSpot,TestLrzSmashingSpikePlatformRewindSpot,TestS3kAiz1SkipHeadless,
TestSonic3kLevelLoading,TestSonic3kBootstrapResolver,TestSonic3kDecodingUtils test`
with`-Dmse=off -Dopenggf.test.gl.native=true -Ds3k.rom.path=$PROJECT_ROOT/s3k.gen`
passes96 tests,zero failures/errors/skips,104seconds. Added3 full-registry
spots5907/5908/5939 and a5940 native X/speed assertion to the existing6001-frame
fixture; focused `TestLrzColdRouteCapture#coldTeamCrossesFallingLavaWithoutLosingFireShield`
then passes1 test,zero skips,26.944seconds. Six cold routes now cover51 spots.
The development selection plan against`bc4e3285d` is full; these are iteration
checks, and combined delivery validation remains required for slot-lifetime impact.

Corrected observation: the button occupies slot5 and runs before the door;
the door opens5908, matching native. Player coordinates match locally from5700
through6066. NextX6067 is3941vs3956 andY1758vs1759, in the rock-crusher area
with falling pieces nearby. That interaction is the next target, not attributed
yet. The12000-frame diagnostic remains alive but does not finish the act.
Earlier transient/intro/ring differences remain open.

Verified`$VIDEO_ROOT/lrz-bring-up/campaign-20260924-door-slot-release-320/capture.mp4`:
131 rendered frames5870–6000,6001 state rows,zero deaths; inspected5908/5940/5990
and full video decode succeeds. Native-state comparison supports timing and
coordinates; the engine recording alone is not native pixel matching.

### Rock-crusher hit lockout (2026-09-24)

At `ce6c2741a`, positions first differ6067, but the causative velocity change
is6066: both players are3948,1758 after fire dash; nativeX velocity`$800`,
engine`-$800`. The body and upper pieces expose nonzero collision property
but did not implement `Touch_Enemy`'s collision clearing or `sub_905A8`.
They could rebound again during the native32-tick disabled interval.

Implemented per-body/per-upper-piece collision-disable and flash timer. The
shared touch owner still applies player rebound; each object's native update
then starts32, plays BossHit, alternates `word_905FC` banks into line2 colors
11/13/14, decrements and restores its saved collision byte at zero. Palette
bytes come from verified ROM address`$905FC` (12bytes); normal/white banks
match the disassembly and writes use the existing palette registry. Position
and gravity behavior are unchanged. The independent unit test fails before
correction because the crusher lacks the attack callback; it covers all32
ticks for body and an upper piece. The6201-frame ordinary cold fixture adds
5 whole-registry replay spots around first hit, renewed dash and recovery.

Queued native-GL absolute-ROM
`-Dmse=off -Dopenggf.test.gl.native=true -Ds3k.rom.path=$PROJECT_ROOT/s3k.gen
-Dtest=TestLrzRockCrusher,TestLrzColdRouteCapture test` passes19 tests,zero
failures/errors/skips,100seconds (seven routes37.62s). There are56
whole-registry replay spots. The plan against`ce6c2741a` is broad; these are
focused iteration checks, not the still-pending combined delivery selection.

Verified engine video
`$VIDEO_ROOT/lrz-bring-up/campaign-20260924-crusher-hit-recovery-320/capture.mp4`
contains201 rendered frames6000–6200,6201 state rows,zero deaths; inspected
6055/6066/6090 and full decode succeeds. It demonstrates the corrected rebound
exchange; complete native visual acceptance of the underground crusher/flash
remains open. Corrected player coordinates match locally from6000 through6233.
Next input6234 is engine3889,1820 vs native3887,1826; ownership is not yet
attributed. The unchanged long input dies11040; duration is not a correctness
metric. Earlier transient/intro/ring differences remain.

Source follow-up: `loc_903F4` falls directly into `loc_90408` when a piece is
released; the existing Java switch advances its routine without that same-pass
countdown. Audit this adjacent shake phase and its current unit expectations
before certifying the entire crusher sequence.

### Crusher piece release and native lag boundary (2026-09-24)

At `8f01665a5`, the existing unit expectation delayed `loc_90408` one object
pass after `loc_903F4` releases a piece. ROM falls through immediately: a zero
delay enters shake routine6 in that same pass; a four-frame delay is already3.
Correcting the oracle fails before production change (piece0 expected6,actual4).
Both release and later countdown dispatch now use the same routine helper.

The prior next difference6234 is now attributed to native lag, not a new
movement defect: native gameplay counter remains`$185A` while VBlank advances
`$517`→`$518` and lag counter becomes1. At6235 native resumes with the engine's
6234 position. Ordinary authored route capture executes a gameplay step for
each input; it is not the hardware-timed canonical replay. No frame-number
gate, state synchronization or delay is introduced to make this comparison
align. Continue ordinary route authoring from the verified prefix; strict
hardware timing acceptance remains a separate obligation.

Focused verification on `8f01665a5` plus this correction used queued Java21,
native GL, absolute S3K ROM and
`-Dmse=off -Dopenggf.test.gl.native=true -Ds3k.rom.path=$PROJECT_ROOT/s3k.gen -Dtest=TestLrzRockCrusher,TestLrzColdRouteCapture test`:
19 tests passed, zero failures/errors/skips,102seconds. This includes seven
cold routes and56 full-registry replay spots. Combined campaign validation
remains owed.

### Cold crusher descent and second elevator (2026-09-24)

On `5f70b27ea` plus route/test additions, `lrz1-sonic-tails-cold-lower-east-320`
extends the6201-input prefix to7671 ordinary controller frames. A short retreat
and timed jump clear the lower passage; charging the second dash elevator raises
Sonic to the eastern ledge. No engine change, state override or native hydration
is used. The endpoint is(4917,1712),103rings,live Sonic+Tails,zero deaths.
The script recompiles to identical BK2 inputs.

`TestLrzColdRouteCapture#coldTeamLeavesCrusherAndRidesSecondDashElevator`
passes with zero failures/errors/skips using queued Java21, native GL, absolute
S3K ROM and `-Dmse=off -Dopenggf.test.gl.native=true -Ds3k.rom.path=$PROJECT_ROOT/s3k.gen -Dtest=TestLrzColdRouteCapture#coldTeamLeavesCrusherAndRidesSecondDashElevator test`
(28.594seconds). Nine new45-frame full-registry replay spots are6230,6320,6450,
6540,6700,7180,7260,7420,7500. Earlier56 spots remain independently covered.
This validates authored reachability and replay, not native pixel/trace parity.

Video `$VIDEO_ROOT/lrz-bring-up/campaign-20260924-cold-lower-east-320/capture.mp4`
films6200–7670 after the full cold prefix;7671state rows,zero deaths, inspected
6600/7300stills and successful full MP4 decode. The native recording takes a
different route after the6234lag boundary; no raw-row parity claim is made.
Continue east from the ledge. Full-act completion, roster/viewport breadth and
combined campaign integration remain open.

### Cold rock wall and spike-platform ascent (2026-09-24)

On `01e3ac68f` plus these route/test additions, the ordinary cold Sonic+Tails
route extends to8750 inputs, ending(5696,1484)with107rings,zero deaths and
the live sidekick. `lrz1-sonic-tails-cold-upper-ledge-320` preserves the authored
inputs: spin dash through the rock wall, timed crossing of the spike platform,
then board it from the eastern ledge, ride upward and jump into the upper tier.
Running underneath and jumping too early were rejected controller attempts:
the low ceiling cuts the jump short, and the platform can crush the player.
No runtime change was needed. The later eastern giant-ring entry is excluded
from the committed prefix; the onward upper route remains open.

Queued Java21, native GL and absolute S3K ROM:
`-Dmse=off -Dopenggf.test.gl.native=true -Ds3k.rom.path=$PROJECT_ROOT/s3k.gen -Dtest=TestLrzColdRouteCapture#coldTeamBreaksRockWallAndRidesSpikePlatformToUpperLedge test`
passes1 test,zero failures/errors/skips. Nine45-frame full-registry replay
spots are7800,8030,8210,8300,8364,8390,8550,8620,8700;74 across the nine
independent cold routes. Authored script is compiled and round-trip checked
by InputLogAuthorTool.

Video `$VIDEO_ROOT/lrz-bring-up/campaign-20260924-cold-upper-ledge-320/capture.mp4`
films8000–8749 after the full cold prefix.8750state rows,zero deaths,8665/8749
stills inspected and whole MP4 decode passes. The upper corridor's foreground
obscures Sonic in the latter still; matched native visual acceptance remains
open. This is ordinary route/replay evidence, not strict trace or pixel parity.
Full Act1/Act2 cold completion and campaign integration remain owed.

### Cold upper crusher climb and fire dash (2026-09-24)

On `7a2604421` plus these route/test additions, `lrz1-sonic-tails-cold-high-climb-320`
takes the western ascent from the earlier platform prefix, rather than the
giant-ring corridor. It reaches(5557,940),111rings at9915 inputs,zero deaths,
live Sonic+Tails. Waiting for the platform's high phase reaches the first rock;
waiting for the next platform's low phase avoids the overhead rock clipping the
jump. The fire-shield dash then crosses the upper gap. Failed controller
attempts overshot ledges or went beneath a crusher; no engine change was made.

Queued Java21/native GL/absolute S3K ROM with
`-Dmse=off -Dopenggf.test.gl.native=true -Ds3k.rom.path=$PROJECT_ROOT/s3k.gen -Dtest=TestLrzColdRouteCapture#coldTeamClimbsUpperCrushersAndCrossesWithFireDash test`
passes1 test,zero failures/errors/skips. Fourteen45-frame full-registry replay
spots:8700,8730,8775,8890,8920,9030,9080,9130,9300,9380,9410,9500,9720,9830.
InputLogAuthorTool compiles and round-trip verifies the preserved script/BK2.

Video `$VIDEO_ROOT/lrz-bring-up/campaign-20260924-cold-high-climb-320/capture.mp4`
films8680–9914 after the cold prefix;9915state rows,zero deaths,9130still
inspected and full MP4 decode passes. Native route observations corroborate the
platform/ledge sequence, not frame timing or complete pixel parity.

Next route prerequisite: ordinary eastward attempts stop atX5637. ROM placement
$1F74D4 is `$19:07` LRZ door(5664,860), not an unexplained terrain wall or lava
fall. The matching `$1C:07` button is(5444,912); native rows8770–8810 detour
west toward it. This authored route bypassed it. Reach the button before
judging door behavior; full-act completion and combined integration remain open.

### Door7, bridge descent and upper-route spring (2026-09-24)

On `b9efc99ef` plus route/test additions, `lrz1-sonic-tails-cold-middle-spring-320`
reaches(7652,1201),119rings at11950inputs,zero deaths and a live sidekick.
The side button is contacted in flight; trigger7 becomes active and the door
opens. A first attempt landed on the button's top without activating it.
The route then descends through the collapsing bridge near(5792,1248),
returns east and approaches spring(6851,1457) from the right to launch onto
the upper route. Continuing east below that spring leads into a lower loop;
it is traversal coverage, not progress toward the boss. Native rows18000–18300
identify the successful spring approach after earlier unsuccessful passes.
No runtime changes or gameplay overrides are used.

Queued Java21/native GL/absolute S3K ROM:
`-Dmse=off -Dopenggf.test.gl.native=true -Ds3k.rom.path=$PROJECT_ROOT/s3k.gen -Dtest=TestLrzColdRouteCapture#coldTeamOpensDoorSevenDropsBridgeAndTakesUpperSpring test`
passes1 test,zero failures/errors/skips. It asserts trigger7 and opening travel
at10105, completed travel with the momentary trigger released at10165, and17
full-registry45-frame replay spots:10085,10097,10105,10125,10165,10325,10400,
10650,10700,10960,11190,11220,11570,11730,11775,11820,11900.
InputLogAuthorTool compiles and round-trip verifies the script/BK2.

Video `$VIDEO_ROOT/lrz-bring-up/campaign-20260924-cold-middle-spring-320/capture.mp4`
films9915–11949 after the full cold prefix;11950state rows,zero deaths,
10105/11790stills inspected and full MP4 decode passes. Native full-scene
acceptance remains open. Exploratory continuation eventually reaches the
X8600area but dies15391; neither that duration nor the lower loop is certified
completion. Continue the successful upper route and audit its next hazard.
Full Act1/Act2 cold completion and campaign integration remain owed.

### Late spike-platform ascent and damage recovery (2026-09-24)

On `c3d5a01f2` plus route/test additions, `lrz1-sonic-tails-cold-late-ascent-320`
reaches(8039,624),7rings at16275inputs with no deaths and a live sidekick.
The route loses its shield and rings during the approach and recovers loose
rings; those ordinary damage states are retained rather than reset. This is
not a no-hit route. The previous exploratory death15391 was in the
`$21:11` spike-platform area(8576,926), not the `$9C` rock crusher.

The successful ascent settles on the small rock before jumping to the platform
during its low phase, rides upward and exits west. Earlier jumps either
overshot that rock or met the platform while it was too high. A spin dash
clears the upper rock wall and three jumps ascend the western steps. Native
rows18900–19500 corroborate the route shape; controller timing, damage history
and scene pixels are not claimed to match. No runtime correction was required.
The exploratory top-left detour later became stuck beside an Iwamodoki and
took damage; the committed endpoint precedes it. Continue east from(8039,624).

Queued Java21/native GL/absolute S3K ROM:
`-Dmse=off -Dopenggf.test.gl.native=true -Ds3k.rom.path=$PROJECT_ROOT/s3k.gen -Dtest=TestLrzColdRouteCapture#coldTeamRecoversFromDamageAndClimbsLateSpikePlatform test`
passes1 test,zero failures/errors/skips. Twenty-one45-frame full-registry
replay spots:11980,12300,13200,14100,14680,14860,14868,14930,15040,15410,
15445,15580,15620,15655,15730,15780,15850,15900,16120,16190,16220.
They include the damage transition, recovery, rock landing, platform ride and
upper steps. InputLogAuthorTool compiles and round-trip verifies script/BK2.

Video `$VIDEO_ROOT/lrz-bring-up/campaign-20260924-cold-late-ascent-320/capture.mp4`
films14680–16274 after the full cold prefix;16275state rows,zero deaths,
15680/16274stills inspected and whole MP4 decode passes. This establishes
ordinary reachability and replay, not complete act/native visual acceptance.
Full Act1/Act2 completion and combined campaign integration remain owed.


### Cloud special contact and revised late ascent (2026-09-24)

On35b3e481d plus this correction, the real touch controller now sends the
Toxomister cloud's `$D8` to S3K `Touch_Special`, not BOSS. `loc_103FA` publishes
P1/P2 contact; `sub_8FF8C` consumes it on the next object pass and selects P1
for simultaneous contact. Continuous overlap is reconsidered after unrolling;
rolling and bubble shields are checked when consuming the byte. Pending contact
survives snapshot/restore. Hover/settled attachment still executes `Obj_Wait`,
so its newly written59 timer becomes58 in the same update.

`TestS3kLrzToxomisterReboundHeadless` failed before the correction: rising Y speed
-1024 became+1024 on cloud contact. It now covers rolling contact, unrolling
without leaving, zero-ring non-damaging contact, deferred attachment and timer
fallthrough through the actual controller. `TestToxomisterBadnikInstance` adds
pending-contact rewind and native P2/simultaneous P1 selection. Existing tests
now consume the contact before checking attachment instead of validating an
immediate callback mutation.

The first changed ordinary-route state is14973, delayed slowdown. Eleven earlier
routes passed unchanged; the former late-ascent input ended at6975 instead of8039.
The reauthored late-ascent fixture keeps the cold prefix and uses ordinary inputs
to recover, wait for the spike platform, clear the upper rock and climb west.
It now ends at(8042,624),8rings,17067inputs,zero deaths. Its23 full-registry
45-frame restore/replay spots are11980,12300,13200,14100,14680,14860,14868,14930,
14972,14985,15040,15330,15940,16075,16180,16220,16320,16440,16575,16650,16760,
16958,17010. These replace the prior21 late-ascent spots; other105 remain.

Queued Java21 commands used `-Dmse=off -Dopenggf.test.gl.native=true`, absolute
`-Ds3k.rom.path=$PROJECT_ROOT/s3k.gen`, and:

- `-Dtest=TestToxomisterBadnikInstance,TestS3kLrzToxomisterReboundHeadless,TestLrzColdRouteCapture,TestS3kAiz1SkipHeadless,TestSonic3kLevelLoading,TestSonic3kBootstrapResolver,TestSonic3kDecodingUtils test`:
  85tests,1failure,0errors/skips; only the superseded late-ascent endpoint failed.
- After reauthoring, `-Dtest=TestToxomisterBadnikInstance,TestS3kLrzToxomisterReboundHeadless,TestLrzColdRouteCapture#coldTeamRecoversFromDamageAndClimbsLateSpikePlatform test`:
  15passed,0failures/errors/skips; route15.72s.

The change-based plan against35b3e481d selected2909 ordinary classes plus guards.
This checkpoint uses focused validation because the runtime change is confined
to this object's existing response profile and contact latch; real controller,
P1/P2, rewind and all existing cold route consumers were exercised. Combined
campaign validation remains owed; these results are not a full-suite claim.
Other viewport/donor/character lifecycle and complete cold-act obligations remain
open. The exploratory later preboss input sequence is not certified by this run.

Replacement video:
`$VIDEO_ROOT/lrz-bring-up/campaign-20260924-cloud-corrected-ascent-320/capture.mp4`,
frames14940–17066,17067state rows,zero deaths. Inspected platform and upper-ledge
stills16240/17066 and decoded the complete MP4. This supersedes the earlier late
ascent demonstration for current runtime behavior; it is not native trace parity.


### Cold miniboss arrival and final lower-route door (2026-09-24)

On2e56d7141 plus these inputs/tests, `lrz1-sonic-tails-cold-miniboss-arrival-320`
reaches(11338,1968),six rings after21111inputs,zero deaths, from normal native320
Sonic+Tails entry. It extends the corrected late ascent across the upper eastern
route, beneath the timed spike platform at9600, down the elevators at9056 and10720,
over the left-facing spring, through the Toxomister encounter, under the final
elevator, through the breakable rock and lower button/door11, and across the
placed `$02/$22` priority switch at(11168,1872). No position, ring, clock, emerald,
player-state or camera override is used. Ordinary damage occurs on the approach;
this is not a no-hit route. The gate has loaded the miniboss owner at the endpoint,
but the initial arena wait has not yet completed: this is arrival, not fight proof.

The failed leftward exit from the last elevator returns to closed door10. The
successful path walks onto the lower right ledge, then back left beneath the
platform. Jumping directly from the elevator's released spindash leaves Sonic
without air steering (`Sonic_ChgJumpDir` tests `Status_RollJump`); waiting for the
roll to finish is ordinary control, not an engine workaround. Both rejected
inputs and the old short/full repeated-jump boss attempts are not implementation
or parity defects. The first authored dodge/return lands one drill hit. A subsequent moving patrol
destroys the left hand and reduces the drill from six to four hits before dying
at25857; neither attempt certifies defeat. Full ordinary defeat remains open.

`TestLrzColdRouteCapture#coldTeamOpensFinalDoorAndEntersMinibossArena` asserts
door11 fully open at20995, high player priority and exactly one boss owner at21090,
final position/rings/roster, and no deaths. Its31 whole-registry45-frame replay
spots are17080,17103,17270,17425,17890,18108,18270,18450,18530,18625,18655,
18835,18925,19100,19310,19600,19735,19865,19902,20025,20160,20340,20415,
20555,20720,20745,20880,20910,20995,21030,21050. This brings the independent
cold-route total to159 spots; previous128 remain. InputLogAuthorTool verified
the authored BK2 round trip.

Queued Java21 verification used `-Dmse=off -Dopenggf.test.gl.native=true`
`-Ds3k.rom.path=$PROJECT_ROOT/s3k.gen`
`-Dtest=TestLrzColdRouteCapture#coldTeamOpensFinalDoorAndEntersMinibossArena test`:
1pass,0failures/errors/skips,20.35s test time. Production is unchanged from the
cloud fix, so this is focused route validation, not a repeated broad campaign run.

Video `$VIDEO_ROOT/lrz-bring-up/campaign-20260924-cold-miniboss-arrival-320/capture.mp4`
films19860–21110 after the full cold prefix;21111state rows,zero deaths. Stills20750
and21110 were inspected and the entire MP4 decoded successfully. The arrival's
high priority is reached through the native marker, not a capture seed.

The obligation table was reconciled with its later evidence: old claims of no
route class, no crusher route rewind, no boss graph restoration, missing handoff
ramp and unimplemented Death Egg no longer describe current code. Their older
execution records remain historical; donor/roster/lifecycle/native breadth,
seamless timeline policy and whole-act completion are not silently credited.


### Miniboss hand-shot shield response (2026-09-24)

On a0bcd643c plus this correction, hand shots opt into the existing shield
response profile. `loc_78A02` sets bit3 of `$2B` (`shield_reaction`), not a
lifetime flag as the old comment claimed. `Touch_ChkHurt_Bounce_Projectile`
computes the signed radial velocity through GetArcTan/GetSineCosine and clears
collision_flags permanently. The child keeps its existing 8.8 movement and
independent Sprite_CheckDeleteTouchXY retirement. Rewind captures both the new
harmless state and reflected velocity. No shared touch algorithm changed.

The new real-controller test explicitly snapshots the shot before touch, asserts
admission, and checks outward eight-pixel motion and recreation/replay. Its first
harness version omitted that snapshot and therefore could not establish a
production regression. With the harness corrected, unchanged HEAD production
still failed with damage `$98` instead of zero; fixed production passed the
contact/recreation check (1 test, zero failures/errors/skips). The preceding
combined focused invocation passed93 of94 tests; its sole failure was the
unsnapshotted new test. Passing coverage included the complete21111-input cold
arrival, both palette handoff routes, boss graph rewind and required S3K smoke
classes. Commands used queued Java21, native GL, the absolute S3K ROM, and:

- Combined: `-Dtest=TestLrzMinibossHitPath,TestLrzMinibossInstance,TestS3kLrzBossRewindHeadless,TestLrzPostBossPaletteRouteCapture,TestS3kAiz1SkipHeadless,TestSonic3kLevelLoading,TestSonic3kBootstrapResolver,TestSonic3kDecodingUtils,TestLrzColdRouteCapture#coldTeamOpensFinalDoorAndEntersMinibossArena test`.
- Matched old/fixed: `-Dtest=TestLrzMinibossHitPath#shieldContactDeflectsAHandShotAndRewindsItsHarmlessFlight test`.
- Final fixed class: `-Dtest=TestLrzMinibossHitPath test`:5passed, zero failures/errors/skips,7.011s test time.

The local change-based plan selected2909 classes plus guards. Focused validation
is used for this bounded child response: real dispatch, native radial arithmetic,
recreation and existing route consumers are exercised. Combined campaign
validation remains owed. Shield-contact moving footage and broader roster/native
acceptance remain open; this check does not certify ordinary cold boss defeat.


### Ordinary cold miniboss clear and Act2 handoff (2026-09-24)

The uninterrupted native320 Sonic+Tails route now reaches playable Act2 at
(2357,1980),zero rings after31440inputs,zero deaths. It preserves the entire
ordinary cold approach, destroys the left hand, lands six drill hits and uses
timed Insta-Shield taps during later dangerous contacts. Damage and ring loss
remain part of this route; it is not a no-hit run and uses no position, shield,
ring, emerald, clock or camera seed. The last hit is visible by29681, the world
rebases at30285, and ordinary rightward movement resumes after results.

The first successful fight exposed a real handoff exception: a stale crusher
piece survived to the world-offset scan. The missing loc_903BA tail now switches
pieces to harmless Obj_FlickerMove debris when the parent retires. All eight
subtypes retain the ROM velocity table, first-pass draw/no-move, gravity, flicker
and delayed deletion. Detached art priority survives parent-free recreation.
The new input fixture is `lrz1-sonic-tails-cold-miniboss-clear-320`; authoring
round-trip verification passed. The cold-clear regression checks stale-piece
absence, fatal hit, world rebase, control release, Death Egg owner and26 new
whole-registry45-frame replay spots:
21120,21300,21570,21950,21970,22820,23700,24500,25400,25848,26260,26676,
27100,27535,27960,28435,28800,29670,29760,30220,30290,30740,30880,30940,
31100,31360. Replay does not straddle the reload; seamless timeline policy remains
an explicit separate obligation.

The first combined run on19d490a00 plus this patch used queued Java21/native GL,
`-Ds3k.rom.path=$PROJECT_ROOT/s3k.gen`, and
`-Dtest=TestLrzRockCrusher,TestLrzColdRouteCapture,TestLrzPostBossPaletteRouteCapture test`:
30tests,1failure,1error,0skips. The error was missing post-recreation service
injection in the new isolated harness; its corrected rerun passed. All previous
13 cold routes and both positioned handoffs passed. The new cold-clear replay
exposed an obsolete cameraGate DEFERRED policy at21120: restoring its empty gate
skipped the wait and submitted art early (6 versus10 timing jobs). The policy is
removed and the helper now retains a final identity for supported state capture.
Final focused verification used the same launch environment and
`-Dtest=TestLrzColdRouteCapture#coldTeamDefeatsMinibossAndReachesPlayableActTwo,TestS3kLrzBossRewindHeadless,TestLrzMinibossInstance,TestLrzMinibossHitPath test`:
33passed,0failures/errors/skips; the cold route and26 replay spots took29.15s.
The final crusher class also passed14 tests,0failures/errors/skips. The earlier
policy-only attempt failed capture on the replaceable helper's legacy codec
wrapper; making the stateful holder final uses its supported compact path.
The change-based plan selects all2909 ordinary classes plus guards because the
policy catalogue changed. This checkpoint records focused evidence only; the
combined campaign validation remains owed. The separate final guard JVM used
`-Pguards -Dtest=TestRewindCoverageGuard,TestHelperStateRewindCoverageGuard test`:
2passed,0failures/errors/skips.

Video `$VIDEO_ROOT/lrz-bring-up/campaign-20260924-cold-miniboss-clear-320/capture.mp4`
films29580–31439 after the full cold prefix;31440state rows,zero deaths. Inspected
stills29690,30300,31020,31439 and decoded the complete MP4. The native emulator
also shows the apparently sparse floor after the palette change; see the audit's
read-only416490–417600 observation. This is not a strict native pixel/trajectory
match. Other rosters, widescreen cold traversal, donor/lifecycle breadth and
combined campaign delivery remain open.


### Native drill replacement and detached debris (2026-09-24)

The continued Act2 cold route still listed a persistent, invisible drill after
the title. `loc_787E0` instead jumps into `Obj_EndSignControl` in the existing
SST slot; `Obj_EndSignControlDoStart` finally deletes that slot. On ac3464114 plus
this fix the drill transfers its slot to the shared controller and installs its
native flag/timer in the same dispatch, preserving the existing cold input timing.
The eleven `loc_78A70` pieces are standalone objects: their arcs no longer depend
on the deleted parent's update clock or rewind identity. Their `$80` priority
word now selects bucket1, rather than silently clamping the raw value to7.
Initialization draws without moving; the first movement pass is invisible, and
Go_Delete_Sprite_3 delays slot deletion until the next dispatch.

Both new regressions fail on ac3464114: the drill was not destroyed, and debris
priority was7 instead of1. The first implementation attempt called the shared
initializer before ObjectManager bound its services, causing6 errors; registering
first fixes that ordering. The direct fixture now supplies GameStateManager
because the native initialization happens immediately. The final queued Java21,
native GL, `-Ds3k.rom.path=$PROJECT_ROOT/s3k.gen` checks are:

- `-Dtest=TestLrzMinibossInstance,TestS3kLrzBossRewindHeadless,TestLrzColdRouteCapture#coldTeamDefeatsMinibossAndReachesPlayableActTwo,TestLrzPostBossPaletteRouteCapture,TestS3kBossDefeatSignpostFlow test`:36passed, zero failures/errors/skips.
- `-Dtest=TestS3kAiz1SkipHeadless,TestSonic3kLevelLoading,TestSonic3kBootstrapResolver,TestSonic3kDecodingUtils test`:59passed, zero failures/errors/skips.
- Separate JVM, `-Pguards -Dtest=TestRewindCoverageGuard,TestHelperStateRewindCoverageGuard,TestObjectPriorityBucketGuard test`:3passed, zero failures/errors/skips.

The cold endpoint remains2357,1980 with zero deaths and now asserts no drill
owner survives; its26 full-registry replay spots and both320/800 positioned
handoffs pass. The debris graph test forces removal/recreation after the parent
has retired. The inspected change-based plan selects2567 ordinary classes plus
guards; combined campaign delivery validation remains open. These are focused
checks, not a full-suite result.

Video `$VIDEO_ROOT/lrz-bring-up/campaign-20260924-miniboss-slot-release-320/capture.mp4`
films29580–31439, with31440 state rows and1860 rendered frames. Inspected29760 and
29800 stills and decoded the entire video. This is a refreshed engine demo, not
strict native whole-scene pixel acceptance. Other route products and lifecycle
breadth remain open.


### Retiring arm priority follow-up (2026-09-24)

The same raw-word mistake also existed in the inherited field write at
`LrzMinibossRingChildBase.sub78B46`: `$80` became bucket7. It now uses
`RenderPriority.fromS3kWord`, selecting bucket1 only for the retiring ring;
the other ring stays in bucket0. The hand-peel regression fails on16b34ba8b
(expected1, actual7), then passes with the fix. Queued Java21/native GL,
`-Ds3k.rom.path=$PROJECT_ROOT/s3k.gen`,
`-Dtest=TestLrzMinibossInstance,TestS3kLrzBossRewindHeadless,TestLrzColdRouteCapture#coldTeamDefeatsMinibossAndReachesPlayableActTwo test`
passes30 tests, zero failures/errors/skips, including the unchanged cold endpoint
and26 full-registry replay spots. This is focused follow-up evidence.

A read-only engine probe locates the first `$38` bit6 transition at input21593.
Video `$VIDEO_ROOT/lrz-bring-up/campaign-20260924-hand-peel-priority-320/capture.mp4`
films21540–21719 (180frames after21720cold inputs); the21594 still shows Sonic
behind the retiring arm. The guessed21890 window was too late and is discarded.
The final drill breakup is also refreshed in
`$VIDEO_ROOT/lrz-bring-up/campaign-20260924-miniboss-retirement-priority-320/capture.mp4`
(29580–29939,360frames). Both videos fully decode, with zero deaths; inspected
21594 and29700 stills. These clips exercise the corrected overlap/sequence but
are not strict native whole-scene pixel matching.


### Palette helper allocation order (2026-09-24)

Source review after a67d44aa9 found both `AllocateObject` calls in `loc_787E0`
and `loc_78AA8` incorrectly using after-current allocation. Both palette helpers
now use the first free slot; debris retains `CreateChild1_Normal` ordering and
the signpost controller retains the drill slot. A real object-manager regression
places the drill at slot40 with earlier holes and fails before the fix. A second
check covers the palette sibling's earlier-slot allocation.

Queued Java21/native GL, `-Ds3k.rom.path=$PROJECT_ROOT/s3k.gen`,
`-Dtest=TestLrzMinibossInstance,TestLrzPostDefeatCameraRelease,TestS3kLrzBossRewindHeadless,TestLrzColdRouteCapture#coldTeamDefeatsMinibossAndReachesPlayableActTwo,TestLrzPostBossPaletteRouteCapture test`
passes38 tests, zero failures/errors/skips. This covers the full ordinary cold
Act1 clear and its26 registry replay spots, detached boss-child recreation, and
native/wide palette handoffs. These are focused checks; campaign delivery
validation remains outstanding.


## Big-door placement persistence (2026-09-25)

On parent `f02e05749`, the shared two-axis placement owner already preserves
lower respawn-table bits, but `$1A Obj_LRZBigDoor` still used an obsolete zone
cache keyed only by X. The replacement follows `Obj_LRZBigDoor`'s `btst #0`
and `loc_42A68`'s `bset #0` on the original placement identity. The zone-specific
cache, its accessors and its snapshot word are removed. Shared placement state
remains the owner through rewind and persistent stage returns; fresh level reset
clears it using the existing lifecycle.

The old already-open branch also changed only `currentY`, leaving the render
and collision position at the original Y. The ROM adds `$80` to `y_pos` before
entering `loc_42B08`, so the constructor now publishes the dropped position to
both paths. No native animation or trigger condition was changed.

`TestLrzBigDoorPersistence` first failed all three cases on the old code
(3 failures,0 errors/skips). The new checks cover two placements sharing X but
having independent state, removed/recreated doors already128px down, persistent
return versus fresh reset, and restoring the moving door together with its
placement byte. Existing placed-route opening/rewind and lower-bit carry checks
are included in validation. On `f02e05749` plus the correction, queued
`TestLrzBigDoorPersistence,TestLrzDoorsButtonsAndTriggers,TestS3kLrzRouteRewindSpots,
TestPlacementLowerRespawnBits,TestPersistentRespawnDestroyLatchRoundTrip` passes32
tests, zero failures/errors/skips, using the absolute existing S3K ROM path.
A second selection (`TestLrzBossColdRouteCapture,TestS3kZoneRuntimeStateAdapters,
TestS3kAiz1SkipHeadless,TestSonic3kLevelLoading,TestSonic3kBootstrapResolver,
TestSonic3kDecodingUtils,TestModApiSignatureSurface`) passes80 tests, zero
failures/errors/skips. This includes the53047-input cold Act1→Act2→boss→HPZ
route with all62 replay spots. Removing the internal runtime accessors does not
change the candidate Mod API surface; its signature test passes unchanged.

The plan selects all2915 ordinary classes plus guards. Focused validation is
proportionate for this local consumer migration: the shared placement-byte
algorithm is unchanged; its cull/carry/reset checks, actual door route, runtime
snapshot adapters and full cold LRZ chain exercise the changed behavior and
state layout. This is focused evidence, not a full-suite pass. Combined campaign
validation against the main integration base remains pending.

Fresh-JVM `-Pguards` selection
`TestRewindFieldAudit,TestRewindFieldDispositionGuard,TestRewindTransientGuard`
also passes8 tests, zero failures/errors/skips. This is a targeted guard selection,
not the full guard suite.


## Tails solo cold clear and waiting-hand restore (2026-09-25)

`lrz-tails-cold-act1-clear-320.{script,bk2}` preserves34128 ordinary controller
inputs from the falling intro through six natural drill hits, results, the
seamless Act2 load and released movement at(427,1973). Native320, Tails solo,
donor off; no position/ring/health/clock/camera/emerald overrides. The live roster
and viewport are asserted. One ring survives the act load at33477; the carried
title resets the act counters at33903, so playable Act2 ends with zero rings.
Zero deaths. The full Tails Act2/boss/HPZ chain and Knuckles route remain open.

The first1500 controller inputs come from the committed full-chain Tails BK2
at offset370581. Later traversal uses `GameplayInputBranchTool` and independent
fresh replay. Boss inputs were authored from live landing/hand/drill observations
and saved as a fixed movie: replay contains no adaptive controller or native-state
hydration. Holding fixed jump intervals was rejected because a rebound can leave
Tails airborne for the next press, activating flight instead of another attack.
Native `lrz_2` position/input rows clarified the upper curled passage and route
turns; those observations are route references, not parity certification.

`TestLrzTailsColdRouteCapture#coldTailsClearsActOneAndRestoresTraversalFightAndHandoff`
checks51 whole-registry capture/immediate-restore/45-frame forward-replay spots:
flight landings, pressure doors, corkscrew, elevators, crusher collapse, curled
passages, boss graph creation, all six drill hits, results, and both sides of the
act load. Short constructor and encounter tests remain independent of this route.

The first run on `ecd7e56f0` failed immediate restoration at25660: a waiting
hand's spawn metadata changed from(0,0) to(11424,2176). Its live coordinates were
already correct. `CreateChild8_TreeListRepeated` copies parent x/y at allocation;
`LrzMinibossHandChild` did that after its no-op position override had caused the
base constructor to cache zero coordinates. Publish the same coordinates after
those assignments, before `Wait_Draw`. This preserves native positioning and
changes no timing, collision, art or movement rules. Both mirrored constructors
have a short regression in `TestLrzMinibossInstance`.

Validation in `ai-sk-zone-completion`, base `ecd7e56f0` plus this fix:

- `maven_queue.py -Dmse=off -Dopenggf.test.gl.native=true
  -Ds3k.rom.path=$PROJECT_ROOT/s3k.gen
  -Dtest=TestLrzTailsColdRouteCapture,TestLrzMinibossInstance,TestS3kLrzBossRewindHeadless,TestLrzMinibossHitPath,TestS3kAiz1SkipHeadless,TestSonic3kLevelLoading,TestSonic3kBootstrapResolver,TestSonic3kDecodingUtils test`:
  95 related checks pass; the route passes all51 rewind spots but initially fails
  its final ring assertion (expected1 rather than the recorded post-title0).
- Corrected only that expectation, adding the separate one-ring load assertion.
  `-Dtest=TestLrzTailsColdRouteCapture test` then passes1 test, zero skips.
- Change-based selection against `ecd7e56f0` was inspected:2917 classes via the
  unclassified route-resource fallback. Proportionate focused validation applies
  to this local constructor-cache correction and its production encounter paths;
  it is not a new broad-suite pass. Combined campaign baseline evidence remains
  in the campaign audit; final integration validation is still owed.

Fresh pre-fix replay matched all33478 rows through the handoff on10 fields
(position, velocity, ground speed, rings, death, mapping and camera), zero deaths.
Final post-fix capture and guard results are recorded in the campaign audit.
Media under `$HOME/Videos/OGGF/lrz-bring-up/` retain the full cold input
prefix: `campaign-20260925-tails-upper-climb-320` shows the middle ascent;
`campaign-20260925-tails-act2-playable-320` shows the final drill hits through
Act2 movement. These are engine visual evidence, not native whole-scene matching.


Final slice checks: the two targeted guard classes pass34 tests, zero skips.
Post-fix fresh playback of all34128 inputs matches the authoring CSV on12 fields
with zero mismatches/deaths. The final clip has1728frames at60fps (28.8seconds),
full decode passes, and inspected frames cover hits, reload, title reset and
playable Act2. The campaign audit records the command identities and limitations.


### Knuckles cloud escape follow-up (2026-09-25)

Controller-only cold Knuckles authoring exposed a stale forced glide-landing
animation: spindash state became active while the cloud still read landing `$22`
instead of Spindash9. The player landing owner now publishes `$22`/`$23` once,
matching `Knuckles_Sliding.getUp` / `Knuckles_Fall_From_Glide`; `loc_8FE50` remains
unchanged. The production corridor regression
`TestS3kReverseGravityDezCorridor.glideLandingPoseYieldsToSpindashDuringMoveLockAndReplays`
covers both landing paths, upright/inverted terrain and immediate restore plus
control replay. Focused movement/cloud/corridor checks pass248 tests, zero skips.
Fresh native320 cold replay releases the cloud at9943 and reaches `(9847,2796)`
at10559 with13 rings and no deaths. The11-second clip is
`$HOME/Videos/OGGF/lrz-bring-up/campaign-20260925-knuckles-cloud-spindash-320/capture.mp4`.
This is partial route evidence: Knuckles cold completion, native whole-scene
comparison and broader products remain open.


### Knuckles cold miniboss arrival (2026-09-25)

`lrz-knuckles-cold-miniboss-320.script/.bk2` preserves20410 controller-only
inputs from ordinary cold LRZ1 to the live miniboss arena, native320 solo
Knuckles with donor off. No position, shield, ring or emerald setup is applied.
The route earns its monitor/rings, crosses the lower crushers and button doors,
climbs both returns, takes the upper spring and presses the final lower switch.
It arrives at `(11362,1969)` with10 rings and no deaths; the placed priority
marker has made Knuckles high priority, and exactly one miniboss is live.

`TestLrzKnucklesColdRouteCapture.coldKnucklesReachesMinibossAndRestoresTraversalAndCloudEscape`
passes70 full-registry immediate restore plus45-input replay spots. These include
real cloud contact at9937 and spindash escape at9943, not seeded object states.
The independently rendered cold replay matches all20410 authoring rows on12
position/movement/ring/death/camera fields, zero differences or deaths. The
last821frames (19589–20409) are a60fps13.683-second approach clip:
`$HOME/Videos/OGGF/lrz-bring-up/campaign-20260925-knuckles-miniboss-arrival-320/capture.mp4`.
Full decode passes; the arrival still confirms the player and foreground are
visible. This is engine route evidence, not native whole-scene matching.

Fight authoring has not yet produced a surviving complete encounter. The best
initial attempt landed three drill hits before dying. Miniboss defeat, Act2,
direct HPZ completion, native comparison and breadth/lifecycle remain open.


### Knuckles cold Act1 clear and Act2 handoff (2026-09-25)

`lrz-knuckles-cold-act1-clear-320.script/.bk2` extends the arrival fixture to
25763 controller inputs, from ordinary native320 solo Knuckles cold entry to
playable Act2, zero deaths. All six drill hits occur at21301,21348,22185,23052,
23907 and24777. The real seamless load occurs at25112, rebasing11560→296 and
carrying1 ring; the Act2 title resets the ring count before movement resumes.
The route ends at `(430,1969)`,0 rings, with controls released and no follower.

`TestLrzKnucklesColdRouteCapture.coldKnucklesClearsMinibossAndRestoresFightAndActTwoHandoff`
passes37 full-registry immediate restore plus45-input replay spots covering
hand volleys, damage/ring recovery, each drill phase, low health, final defeat,
replacement/results and both sides of the load. The earlier arrival test retains
its70 traversal spots,107 total across the two independent cold tests.

Fresh controller playback matches all25113 authored rows through the load on12
position/movement/ring/death/camera fields, zero differences or deaths; the
650-frame continuation reaches playable Act2. Video captures20410–25762:
5353frames at60fps,89.216667seconds, complete decode passes, defeat and playable
Act2 stills inspected. Media:
`$HOME/Videos/OGGF/lrz-bring-up/campaign-20260925-knuckles-act1-clear-320/capture.mp4`.
This is engine route/rewind evidence, not native whole-scene matching. Knuckles
Act2 and direct HPZ completion, remaining breadth/lifecycle/native comparison
remain open. No engine behavior was changed for this fight.


### Seamless sprite-publication follow-up (2026-09-27, candidate)

`TestLevelSpritePresentationLifecycle` independently exercises FBZ/MHZ/SOZ/LRZ/
DEZ reloads: pending/published SAT and HUD counters survive, while fresh loads
still clear them. Shared validation and exact route limitations are recorded in
[the campaign audit](../../audits/2026-09-22-sk-zone-bring-up.md#seamless-sprite-publication-and-mhz-scroll-carry--2026-09-27).
This adds transition coverage, not another whole-act or native-pixel certification.


### 2026-09-28 — LRZ cold widescreen crusher lock and explosion rewind

Base `1ba376a38`, isolated `bugfix/ai-lrz-wide-crusher`. Replaying the native
53,047-input Sonic+Tails clear at800px dies at4827. The first leader motion
change is3063: native bounces on the Toxomister at(4224,856), wide does not.
A read-only lifetime probe shows that wide CPU Tails destroys it at2293 while
rolling at(4212,857), with Sonic far above at(4226,364). Revised ordinary inputs
clear the first door, corkscrew, westbound spring, upper gap, shield and elevator.
This is controller adaptation, not a physics change or ROM-parity claim.

The first crusher then exposes a real blocker. `loc_901F4` waits for
`Camera_X_pos >= $1C(a0)` ($EA0 for subtype0), after copying current Camera_X to
Camera_min_X. At800px, the physical wall stops Sonic at4040 and the visible
camera at3640, short of3744; the timer never allocates. `Check_CameraInRange`,
its latch and rumble-range reads now project the centered native320 window via
`NativeViewportFraming`. Existing LRZ native-arena framing projects camera
clamps while retaining ROM boundary words for player walls and gradual release.
The projection persists through release like the existing miniboss policy; it
is not a permanent X lock. Both subtype windows retain their ROM table values.
Comments explain original behavior and the reason for the widescreen change.

The new cold6853-input fixture reaches beyond the old wall at(4157,1841),
99rings, zero deaths. Initial full-registry replay fails at6571 in the explosion
phase: shared RNG differs and explosion children disappear. The crusher's
transient explosion controller had no captured helper state. The capsule-style
`RewindStateful` adapter now preserves its timers and pending children and
rebinds the separately restored shared RNG. This changes restored execution,
not ordinary forward behavior; no snapshot keys or differences are excluded.

Validation in progress: initial width regression5fail/0skip against base
(native320 fails the new projection-policy assertion, all four wide cases fail
native-window entry). Camera candidate88focused cases pass,0skip, including
both subtype thresholds at five widths, chunk edits, legacy positioned rewind
and four mandatory S3K stability classes. Native full cold53047-input HPZ route
passes; the new wide test's6571failure triggered the helper repair above.
Final helper/cold-route candidate command
`-Dmse=off -Ds3k.rom.path=$PROJECT_ROOT/s3k.gen -Dtest=TestLrzRockCrusher,TestLrzWideColdRouteCapture,TestLrzBossColdRouteCapture test`
passes22 cases, zero failures/errors/skips:20 object cases, the unchanged
53,047-input native HPZ clear and the cold800 crusher route with40 full-registry
checkpoints, two45-input restore/replay cycles each. Queued Maven uses Java21,
DISPLAY=:0 and serial admission in the task worktree. Fresh-JVM `-Pguards -Dtest=TestRewindTransientGuard,TestRewindFieldDispositionGuard,TestHelperStateRewindCoverageGuard test`
passes4 cases, zero failures/errors/skips (21.671s). Integrated source `d1d7ec602` as `25609a0ab` after fresh fetch/fast-forward
check, no conflicts. On destination, the same object/native-full-route/wide-route
command passes22 cases, zero failures/errors/skips (1m59), including all40 wide
replay windows. No executable edits followed.

Change-based plan selects2940 ordinary classes plus guards after adding the
new route class. Proportionate focused validation covers this local owner:
no shared camera algorithm, physics, clock or snapshot format changes. Exercise
both table branches/all widths, actual cold timer/collapse/release, helper
recreation/shared RNG, full-registry two-cycle replay, native whole-zone route,
mandatory S3K stability checks and relevant rewind guards. This is not a full
ordinary-suite or full-guard pass. Remaining coldwide Act1/Act2/boss and other
roster/donor/native-scene obligations stay open.

External video `lrz-bring-up/campaign-20260928-wide-crusher-fixed-800` shows
inputs5600–6852 (1253frames,60fps,1600x448). Full ffmpeg decode passes;
6300/6500/6800 stills inspected. All6853 independent capture rows match the
camera-candidate forward replay, zero deaths. The final helper candidate independently replays all6853 rows identically to
that video, including every CSV field; ordinary forward behavior is unchanged.


### 2026-09-28 — cold widescreen Act 1 completion

The new native Sonic+Tails, donor-off 800 route has 25,650 inputs and reaches
playable Act2 at(2357,1980), with zero deaths and no seeds. Six drill hits finish
at 23797; the seamless rebase occurs at 24349. The frozen
`lrz1-sonic-tails-cold-clear-800` fixture and the separate complete-route method
in `TestLrzWideColdRouteCapture` add periodic/semantic two-cycle full-world
replay and actual outgoing-history isolation. The existing short crusher check
remains independently runnable. The focused candidate passes 115 complete-route two-cycle replay windows,
including all six drill hits and the Act2 title-card transition; the short crusher
method retains 40 windows. A shared comparator correction verifies re-decoded
Pattern art by all 64 pixels instead of Java identity. The completed ordinary
lane passed25,146 tests with29 inspected skips; the separate guard lane passed672
checks. The combined runner stopped between lanes because later test files were
added during execution; see exact scope and separate Act2 validation in the
[campaign evidence](../../audits/2026-09-22-sk-zone-bring-up.md#2026-09-28--cold-800px-lrz-act-1-clear).
Coldwide Act2 and the end boss now have separate route/rewind evidence.
Other roster/donor/native-scene obligations remain open.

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


## Toxomister presentation and dispersal (2026-09-29)

Task: repair the floating stalk, undersized cloud and persistent upward drift,
worked directly on `develop` from `cbf7b66e81db4b56ff382f4773050d3e19924b18`.
`Obj_Toxomister` places its frame-0 sub-sprite at `y_pos + $18` (negated
for Y flip); subtracting the eight-pixel object radius at draw time shortened
the stalk. `loc_8FDBA` ends in `Child_AddToTouchList`, without drawing: the
seven `loc_8FE8E` children alone display the cloud. They now consume the
ROM's `byte_90074` growth/loop and `byte_90085` dispersal scripts through the
existing raw-animation interpreter. `loc_8FF22` changes the script pointer
without resetting animation cursor/timer, and `$F4` deletes the puff.

Suppressing the upward movement was rejected: `loc_8FF42` explicitly subtracts
`$10` from Y velocity. The missing animation/deletion, not that acceleration,
caused the persistent drift. Dispersal retains each child's last offset position,
releases its parent reference, and uses `word_90020` as a word-indexed table;
`loc_90002` signs scatter from the attached player's facing. Breath X offsets
follow `CreateChild10_NormalAdjusted`. Flicker uses the update's V-int counter;
all seven inverted subtypes are even and therefore share the same draw phase.

Focused validation (actual local S3K ROM verified as CRC32 `63522553`):

```sh
python3 tools/testing/maven_queue.py -Dmse=off \
  '-Dtest=TestToxomisterBadnikInstance,TestToxomisterPresentation,TestToxomisterArt,TestS3kLrzToxomisterReboundHeadless,TestS3kAiz1SkipHeadless,TestSonic3kLevelLoading,TestSonic3kBootstrapResolver,TestSonic3kDecodingUtils,TestPatternSpriteRendererCorruptionGuard' \
  "-Ds3k.rom.path=$S3K_ROM" test
python3 tools/testing/maven_queue.py -Dmse=off -Pguards \
  -Dtest=TestRewindArchitectureGuard test
python3 tools/testing/maven_queue.py -Dmse=off \
  -Dtest=TestToxomisterPresentation "-Ds3k.rom.path=$S3K_ROM" test
```

The combined run passed81 tests, no skips; the fresh guard JVM passed4,
no skips. The final presentation-only rerun passed6 tests with no skips, adding mid-growth
recreation with a replacement parent and ordinary seven-puff expiry to the
original4 checks (83 distinct ordinary checks, plus4 guards overall).
It checks forward render-command equality through the growth/loop boundary,
carried animation state through dispersal, deletion while still onscreen, both
placement flip axes, and the invisible collision parent. `TestToxomisterArt`
loads production art in both acts and checks palette/frame/tile selection.

Proportionate validation applies: changes stay within this object family and
its resource-cache annotation triage. The change-based plan selected2949
classes/full ordinary plus guards because of an unrelated untracked S2 movie;
that file was preserved. The full run was not performed. Tool preflight also
reported missing Lua5.4 and PowerShell; the focused checks above do not use them.

Presentation limitation: `GameplayCaptureTool` was attempted at native320,
Sonic solo, LRZ1 `(4200,420)`,360 neutral frames and99 rings. After supplying
macOS's `-XstartOnFirstThread` in a forked JVM, its existing OpenGL2.1 context
failed to compile the version410 shader. No gameplay images or native visual
parity are claimed. The renderer argument and ROM-art checks are the available
presentation evidence. This local change is independent of viewport projection
and movement donation; wider viewport/donor/team routes, native pixel matching
and the existing act-wide coverage gaps remain inherited.


### Facing correction after the presentation fix (2026-09-29)

User follow-up at `c21b7a2466`: the sprite faces away from Sonic. The old
`faceNearestPlayer` comment inverted `Find_SonicTails`'s result. The disassembly
subtracts player X from object X as a signed word; a negative result returns
`d0=2`. `Change_FlipX` sets render bit0 for that nonzero result, so rightward
facing requires the flipped mapping; equality leaves the bit clear. The real
ROM independently corroborates the helper chain: `sub_8FF5A` calls `$84B18`
then jumps to `$84B5C`, whose instructions clear bit0, test D0 and conditionally
set bit0. Toxomister's unflipped artwork faces left.

The body now uses one consistent `facingRight` meaning for placement flags,
render calls and `CreateChild10_NormalAdjusted` breath offsets. New regressions
cover Sonic left/right/equal X, the next cloud's side, nearer native P2,
equal-distance P1 precedence, the eight-V-int cadence, and facing restore/replay.
The earlier renderer test only exercised placement flags and missed the live
player-driven turn; that was insufficient evidence for facing behavior.
The previously documented capture/platform and broader route limitations remain.

Validation on the follow-up working tree based on `c21b7a2466`: the two new
methods run against unchanged production code reproduced one renderer failure
(two tests, one failure, no skips). After correction, the combined focused
command above passed85 tests with zero failures/errors/skips. The change-based
plan still selected2949 classes due to the unrelated untracked S2 movie;
proportionate validation remains appropriate for this local flip/offset fix.
No shared algorithm, asset, timing cadence or rewind schema changed, so the
previously passing independent guard checks were not repeated.

## Ordered LRZ issue fixes (2026-09-29)

Direct develop delivery, initial base `144ff8b165c6b04e8f95f0eb22f581efb4f912ac`,
one commit per reported issue. No worktrees or delegated agents.

1. Lava fall: `loc_436EE` explicitly writes `$40D3`; the previous registry
   substituted `$43A1`. `TestS3kLrzLavaFallArt` checks the real loaded sheet's
   palette, four 4x4 pieces, normalized offsets and every referenced level tile.
   This resource binding reads no viewport, donor, character or team state.
   Existing hazard rewind checks cover the unchanged emitter/drop state.
   Broader route breadth and native pixel comparison remain inherited gaps.

Issue 1 validation: queued Maven `-Dmse=off
-Dtest=TestS3kLrzLavaFallArt,TestLrzLavaFall,TestLrzHazardRewindSpots,TestSonic3kPlcArtRegistry#s3kArtRegistryMappingsStayWithinSaneSpriteSheetLimits,TestPatternSpriteRendererCorruptionGuard
-Ds3k.rom.path=<absolute verified locked-on ROM> test`: 14 passed, zero skips.
The new binding regression failed on the old registry before correction.
Java 21.0.10; ROM CRC32 `63522553`, SHA1 `CFBF98C36C776677290A872547AC47C53D2761D6`.
The plan's 2949-class fallback includes the unrelated untracked S2 movie; this
local resource fix uses proportionate focused validation, not a full-suite pass.

Issue 2, 2026-09-29: `TestLrzSwingingSpikeBall.chainAndBallRenderOnTheSameCircle`
checks all four cardinal positions in both acts and rotation directions, using
ROM centre coordinates for each draw. This draw-only fix is independent of
viewport/donor/roster; hazard rewind coverage remains applicable. Inherited
whole-route/configuration/native-scene gaps remain open.

Issue 2 validation on parent `7ffaa67457`: queued Maven `-Dmse=off
-Dtest=TestLrzSwingingSpikeBall,TestLrzHazardRewindSpots test` passed13, zero
skips. The first test-harness attempt omitted post-construction service injection;
correcting that fixture enabled the intended draw assertions. No shared renderer,
geometry, physics or captured state changed.

Issue 3: `loc_90188` submits ROM archive `$16F928` to VRAM `$A5C0` and
`PLC_BossExplosion` before palette/children. `LrzRockCrusherArtState` follows
the existing miniboss's physical DMA plus prepared-job lifecycle, with a
captured ordinal and no new wait. Replacing the sheet with a preloaded standalone
was rejected because the production upload/refresh owner was missing.
`TestLrzRockCrusherResources` covers camera admission, single submission,
source/destination identity, all three three-piece frames, every decoded pixel,
renderer refresh and readiness claim. Art binding is viewport/donor/roster
independent; existing crusher tests retain both camera windows and all widths.
Native whole-scene matching and broader act certification remain inherited gaps.
The [December cleanup follow-up](#collapsing-slab-and-crusher-cleanup-2026-12-01)
covers the enemy-art requeue.

Issue 3 validation on parent `a43ebce782`: queued Maven `-Dmse=off
-Dtest=TestLrzRockCrusherResources,TestLrzRockCrusher,TestSonic3kPlcArtRegistry#s3kArtRegistryMappingsStayWithinSaneSpriteSheetLimits,TestPatternSpriteRendererCorruptionGuard
-Ds3k.rom.path=<verified absolute ROM> test` passed25, zero skips. The final
resource-only rerun passed2, adding physical queue restore/replay with every
rendered pixel compared again. Fresh `-Pguards` selection of
`TestRewindArchitectureGuard,TestHelperStateRewindCoverageGuard,TestRewindFieldDispositionGuard,TestRewindTransientGuard`
passed8, zero skips. This is focused validation, not full ordinary/guard coverage.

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

Issue 4 validation on parent `cbdd271324`: queued Maven `-Dmse=off
-Dtest=TestFirewormBadnikInstance,TestFirewormArt
-Ds3k.rom.path=<verified absolute ROM> test` passed14, zero skips. No production
code changed for this audit; the original reported scene remains unconfirmed.

Issue 5: `Obj_LRZFireballLauncher` preserves placement bits with `ori.b #4`;
`loc_42C1A` copies render flags to its shot, while status bit0 mirrors the
X offset and velocity. Both renderer calls now retain HFlip/VFlip; dynamic
spawn flags carry them through movement and recreation without a new snapshot
field. The four-case rendering regression checks both animation frames, offset,
velocity, and identical capture/recreate/forward replay. No viewport, donor or
character/team dependency exists in this local presentation contract.

Issue 5 validation on parent `8b36eafd90`: queued Maven `-Dmse=off
-Dtest=TestLrzFireballLauncher,TestLrzHazardRewindSpots test` passed14, zero
skips. Proportionate scope: only this family’s render flags and recreation
metadata changed; no shared rendering/physics/clock algorithm changed.

Issue 6: `loc_78B86 -> Child6_CreateBossExplosion`, subtype6, selects
`CreateBossExp06` (`4,$10,$10,0`) and `Obj_BossExpControl1`. Predecrement
emits three bursts, at dispatch offsets0,3,6; each successful child allocation
consumes one RNG value and offsets X/Y independently within[-16,15]. A single
`S3kBossExplosionChild` was the wrong object identity. Reuse the existing
`LrzEndBossExplosion` controller without altering its native lifecycle.
The existing staged retirement remains hand -> ten links -> arm anchor.
The local regression counts12 controllers/36 bursts and exact cadence/ranges;
headless whole-world replay covers the live controllers, deletion and shared RNG.
Player/donor/viewport state does not select this controller’s burst schedule.
Inherited whole-scene native matching and act breadth remain open.

Issue 6 validation on parent `4a0b498cc4`: queued Maven `-Dmse=off
-Dtest=TestLrzMinibossInstance,TestS3kLrzBossRewindHeadless,TestLrzEndBossEncounterHeadless#explosionConsumesBurstBudgetButRandomizesOnlyAllocatedChildren
-Ds3k.rom.path=<verified absolute ROM> test` passed37, zero skips. This includes
the new16-frame whole-world arm-controller restore/replay through deletion.

Issue 7: auditing the complete miniboss death path found `loc_78C60` also
collapsed `Child6_CreateBossExplosion` to a single visual effect. Its cleared
subtype0 selects `CreateBossExp00` (`$20,$20,$20,0`):31 successful-budget
attempts, each three frames apart and randomized within[-32,31]. The controller
has no parent-follow contract and remains independent of the drill’s replacement
with the signpost flow. The hand-specific subtype6 sequence was fixed in issue6.
A fatal-hit regression counts all31 bursts at offsets0..90; a96-frame
whole-world rewind spans the main controller’s lifetime and shared RNG.
The existing real touch-path test and full defeat/sign/results checks supplement it.
Native whole-scene pixel matching and broader roster/donor/viewport routes remain
inherited gaps; burst sequencing itself reads none of those configuration axes.

Issue 7 validation on parent `1f620513a7`: queued Maven `-Dmse=off
-Dtest=TestLrzMinibossInstance,TestS3kLrzBossRewindHeadless,TestLrzMinibossHitPath
-Ds3k.rom.path=<verified absolute ROM> test` passed40,zero skips, including the
96-frame whole-world defeat replay and production touch hits.

Issue 8: the pole sheet is valid (`Map_SignpostStub`: one1x2 piece at[-4,-8],
two ROM art tiles), and `Obj_EndSignInit` creates its child at Y+$18.
The missing owner operation was `Obj_SignpostStubMain -> Child_GetPriority`: both
art_tile bit15 and the display-priority word must follow the sign face. The
child now derives both from its live parent, including after rewind relinking;
no new state or LRZ-specific exception is introduced. Tests cover high/low
priority changes, different sprite buckets, render coordinates, real LRZ
creation/art and reconstruction of the parent/child graph. The operation reads
no viewport, donor or roster state; existing parent policy remains unchanged.
This establishes rendering inputs, not a native whole-scene pixel comparison.

Issue 8 validation on parent `68398f0d98`: queued Maven `-Dmse=off
-Dtest=TestS3kSignpostInstance,TestS3kSignpostStubGraphRewind,TestS3kBossDefeatSignpostFlow
-Ds3k.rom.path=<verified absolute ROM> test` passed27,zero skips.

### Combined delivery validation and limits

Final executable tree: the seven issue commits through `68398f0d98` plus
the signpost priority patch. Java21.0.10 on macOS; every ROM-backed command
used `"-Ds3k.rom.path=$PWD/Sonic 3 & Knuckles (W) [!].gen"` (absolute expansion,
CRC32 `63522553`, SHA1 `CFBF98C36C776677290A872547AC47C53D2761D6`).
No trace frontier was measured or moved.

The combined change-based plan against `144ff8b165c6b04e8f95f0eb22f581efb4f912ac`
selects2951 ordinary classes plus guards. Its full-suite fallback comes from
the registry path and unrelated pre-existing untracked S2 movie. Proportionate
validation uses the actual bounded changes: one LRZ tile binding, one omitted
crusher resource submission using existing queue APIs, object-local draw flags,
existing explosion-controller bindings, and the signpost child’s native priority
copy. No shared renderer, decoder, physics algorithm, queue algorithm, clock or
snapshot schema changed. The ROM crawler, pixel bindings, allocation failures,
object state boundaries and whole-world replay exercise their plausible failures.
This is focused validation, not a full ordinary-suite or full-guard pass.

```sh
python3 tools/testing/run_categories.py --base 144ff8b165c6b04e8f95f0eb22f581efb4f912ac --preflight
python3 tools/testing/maven_queue.py -Dmse=off \
  '-Dtest=TestS3kAiz1SkipHeadless,TestSonic3kLevelLoading,TestSonic3kBootstrapResolver,TestSonic3kDecodingUtils,TestLrzBossColdRouteCapture,TestLrzWideColdRouteCapture,TestS3kLrzRouteRewindSpots' \
  "-Ds3k.rom.path=$PWD/Sonic 3 & Knuckles (W) [!].gen" test
python3 tools/testing/maven_queue.py -Dmse=off -Pguards \
  '-Dtest=TestObjectPriorityBucketGuard,TestObjectPhysicsStandardizationGuard,TestRewindArchitectureGuard' test
```

Preflight fails before execution because Lua5.4 and PowerShell are absent.
The combined Maven run completes68 tests:65 pass,3 errors,zero assertion
failures/skips. All four mandatory S3K stability classes and the six local
LRZ route-rewind spots pass (the LevelLoading selector matches both packages).
All three errors occur before gameplay in the two cold-route classes:
`HeadlessGameBoot.initGl -> GraphicsManager.init -> ShaderLoader` rejects GLSL
version410 in this Mac’s context. This is the same presentation-tool limitation
recorded in the earlier Toxomister audit; no route completion or captured-video
claim is made, and graphics tooling was not changed to bypass it.
The fresh targeted guard JVM passes38 checks,zero failures/errors/skips.

Seven reported defects are corrected. Issue4 remains an unconfirmed scene
report: direction selection follows the audited ROM path; location/team
details were requested, and no wall-avoidance or placement-facing override
was invented. Broader native visual parity, full cold routes in this environment,
act-wide breadth and the crusher’s existing cleanup-art requeue remain explicit
coverage/implementation limits. Temporary validation logs were inspected and removed.


### Arm explosion renderer follow-up (2026-09-29)

User observation after `50f0e826ba`: issue6 still appears unchanged. The earlier
`1f620513a7` correction restored controller cadence but tested allocation/counts,
not the drawing prerequisite. `S3kBossExplosionChild.appendRenderCommands`
returned immediately because fresh LRZ1 had no `BOSS_EXPLOSION` renderer.
`LrzMinibossArtState` already loaded `PLC_BossExplosion`; its tiles alone did
not register a sheet. `ObjDat_BossExplosion1` selects `Map_BossExplosion`, tile
`$500`, palette0. LRZ1 now registers that level-backed sheet, so the existing
PLC refresh range includes its renderer. This also covers crusher and main-body
bursts using the same art owner; no queue or explosion timing changed.

The production boss resource regression fails on parent `50f0e826ba` with
“arm bursts must have a registered renderer in fresh LRZ1” (one failure,
zero errors/skips). It now checks a ready renderer, animation frame availability,
live level-tile identity and every pixel against Nemesis-decoded ROM explosion
art immediately after the real boss routine2 submission.

The change-based plan against `50f0e826ba` selects2951 ordinary classes plus
guards because the registry is classified as shared. Proportionate validation
covers this single act-specific registration through the ROM mapping crawler,
renderer corruption guard, boss/crusher resources, burst behavior and world
rewind, plus the four required S3K stability classes. Shared renderer, queue and
rewind algorithms are unchanged. This is focused validation, not a full-suite
pass. Native GPU presentation remains unverified because of the already recorded
GLSL410 startup failure; no repeat cold capture or platform workaround was used.

Validation on `50f0e826ba` plus this follow-up (Java21, existing locked-on ROM):

```sh
python3 tools/testing/maven_queue.py -Dmse=off \
  '-Dtest=TestLrzMinibossResources,TestS3kLrzBossRewindHeadless,TestLrzMinibossInstance,TestLrzRockCrusherResources,TestSonic3kPlcArtRegistry#s3kArtRegistryMappingsStayWithinSaneSpriteSheetLimits,TestPatternSpriteRendererCorruptionGuard,TestS3kAiz1SkipHeadless,TestSonic3kLevelLoading,TestSonic3kBootstrapResolver,TestSonic3kDecodingUtils' \
  "-Ds3k.rom.path=$PWD/Sonic 3 & Knuckles (W) [!].gen" test
```

Completed101 tests, all passing, zero failures/errors/skips. The level-loading
selector matches both packages. Temporary plan and red/green logs were inspected
and removed. Supported donor/team/viewport breadth and actual GPU output retain
the inherited limits above; no additional presentation claim is made.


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

All six ROM posts (indices1..6) receive360 products:180 supported solo and
180 explicit-roster cases. Post5 uses an ordinary right-side approach outside
the8px touch box: its actual left-side wall invalidates a universal left
setup; the physical contact, not a preseeded post, is required.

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

## Post-title-card fade-in (2026-10-15)

A fresh LRZ1 entry (`requestZoneAndAct` through the fresh title boundary, Sonic, card
presented) now fades lines 1-3 in from black over the card's 22-frame LevelLoop hold, which
is the `Level/loc_64DC` / `Animate_Palette` reveal. Before the fix the card's black field
covered the level until the card exited, and the level then appeared at full colour (lines
1-3 sums 146/136/120). Covered by `TestS3kFreshTitleCardLevelFadeIn`. The ROM evidence,
native comparison and remaining direct-boot and omitted-presentation capture limits are
recorded in [the HPZ act matrix](s3k-hpz-act.md).

The same fade now belongs to the level (`Sonic3kLevelAnimationManager`'s `Animate_Palette`),
so every LRZ1 entry that passes through `Level` fades lines 1-3 in, with or without the card.
A death restart measured 0, 68/70/68, 113/112/100 and 146/136/120 at counters 0, 5, 10 and 21;
before the change it showed full colour as the card left. See `TestS3kLevelPaletteFadeOwner`
and the 2026-10-15 level-owned fade entry in [the HPZ act matrix](s3k-hpz-act.md).


## Knuckles current-physics miniboss arrival (2026-10-21)

The first method of `TestLrzKnucklesColdRouteCapture` now consumes the accepted
20500-input native320 solo-Knuckles/donor-off proposal. It preserves original
inputs0..3863 exactly, changes30 P1 rows in the original20410-input portion,
and appends90 Right-held inputs. Every P2 row remains neutral. The script and
BK2 contain the same ordered inputs; the BK2 has only its header and input log.
The arrival count and endpoint data reflect the observed proposal. No production
physics, terrain or test comparison changes are included, and the semantic
gameplay assertions are retained or strengthened. This is an ordinary input alternative following the wall-climb change,
not proof that the inherited controller or the unmeasured native terrain return
was wrong.

Two separate fresh ordinary row0 replays, with normal rendering every input and
no restore, helper steering or seeds, agreed on all20500 rows of their48-field
player/active-owner projection. They reached the first cloud attachment at9919,
retained the original attached-cloud check at9937 and actual spindash escape at
9943. A second cloud was attached19646..19657 and absent19658; its removal cause
is not attributed. The real miniboss first appeared20355 in routine0, its arena
gate completed20498, and its first initialized routine2 return was20499, health6.
The endpoint is LRZ1 centre(11560,1968),10 rings, high priority, solo Knuckles,
320px, no death and released object/control locks. These are Java gameplay
observations, without native clock, pixel, reset/bootstrap or cause closure.

The maintained method keeps all70 original45-input full-registry restore and
forward-replay windows. Fourteen additional starts are3863,3864,5659,5660,
9918,9919,19645,19646,19657,19658,20354,20355,20453 and20454: changed wall grabs,
first attachment/escape, second-cloud boundaries, allocation and pre-initialization.
The final window ends at20499; there are no later movie inputs and no
post-initialization replay claim. Existing normal drawing policy, full-registry
comparisons and their existing comparison normalizations remain unchanged.
The first attachment boundary and completed gate/initialized six-health boss
are asserted alongside the retained9937/9943, survival, rings, roster, zone/act
and priority checks.

Maintained focused qualification: **1T/0F/0E/0S**, exact first method once.
The exact command, observed outcome and source limits are recorded in the
[completion plan](../../plans/2026-10-13-s3k-playable-completion.md#knuckles-lrz1-first-maintained-miniboss-leaf-2026-10-21).

The other four methods and all six longer script/BK2 pairs remain byte-for-byte
`0e4f7a9f202f477018d4adeb01295316704c0ea1`. Their inherited current-physics
input5027 death failures remain pending; this first-leaf result does not qualify
those controllers, the miniboss fight/handoff, HPZ/campaign or additional widths,
rosters and donors. All seven old movies shared the full20410-input prefix;
propagation requires an actually authored fight/handoff, rather than splicing
an old fight tail or shifting downstream event indices. Earlier milestone
sections retain their historical source and validation scope.


## Knuckles current-physics fight and Act2 handoff (2026-10-21)

The maintained second method of `TestLrzKnucklesColdRouteCapture` now uses the
24028-input ordinary solo-Knuckles/native320/donor-off movie. Its first20500 rows
are exactly the accepted miniboss-arrival movie; the first23993 rows retain the
successful fight/handoff proposal, followed only by35 Right/P2-neutral inputs.
All P2 input stays neutral. The earlier two fresh uninterrupted row0 qualifiers
agreed on their complete59-field public projection; no steering or restore ran
inside them. The final35 inputs preserve the old45-input released-movement
purpose, rather than splice the old fight tail or shift old event indices.

The real six-health boss loses one health at21297,21335,22145,22182,23000 and
23037, never heals, and is defeated on the sixth hit. The signpost flow is present
23072..23973; results are present23346..23823. Actual load23397 changes zone/act
9/0 to9/1 and centreX11560 to296, preserving fractions. The WorldSession and
rewind controller survive while the Level and ObjectManager are replaced.
Controls first become free23398, but results/flow still own the presentation;
the released-movement proof instead compares successive16.16 X for all45 inputs
23983..24027, with grounded/free controls and no results, flow or pending boundary.
The final centre is(362,1967),0 rings,3 lives, with no death or life loss.
The old endpoint(430,1969) and longer25763-input budget are replaced by these
observed data. Damage at20851 leaves0 rings through the load: positive-ring
recovery, positive carry and a reset from a positive value remain explicit gaps.

All37 old fight/handoff window starts are accounted for below by actual event
categories, without a constant offset. Historical per-index intermediate phases
were not retained, so this table does not invent them or claim the old cycle count.
Every new window has45 actual future inputs. All18 starts surrounding the six
hits are the input before, at and after each listed hit.

| Original starts / purpose | Actual replacement coverage |
|---|---|
| 20410,20550,20740,20830,21000,21250,21450,21580,21640,21890: entry, hand/cycle and damage/recovery | 20354,20355,20454,20498,20499,20500,20548; damage20850/20851 and hurt-clear20903/20904; rise20980, swing21034, pre-drop21226, drop21258. No attribution of the hurt to a particular shot. |
| 21300,21347,22165,22185,23045,23052,23907,24776,24777: accepted-hit boundaries | Pre/at/post each actual hit21297,21335,22145,22182,23000,23037. Old hit data21301/21348/22185/23052/23907/24777 map to those six actual hits respectively. |
| 22330,22500,22890: between the third and fourth hits | 22146 and22181 bracket that actual interval; both hits now occur in the same observed slam. |
| 23280,23420,23780,23860: fourth-to-fifth cycle | 22214,22265,22614,22694,22748,22940,22972,22975 cover the actual recovery/rise/swing/drop interval. |
| 24160,24300,24520,24720: low-health interval | 22999,23000,23001,23036,23037,23038 cover entry to1HP and its final hit/defeat; the actual1HP interval is23000..23036. |
| 24850,24920,25000,25050: defeat/results and last source | 23071/23072,23345/23346 and23351; the last source window is23351→23396. |
| 25150,25550,25700: destination/results/released movement | First-destination23397/23398;23712,23713,23715,23803,23804,23823,23824; flow23928,23929,23973,23974; final23982→24027. |

There are68 windows:54 source and14 destination, each comparing all60 registered
keys. Each performs capture, forward45, restore/compare, forward45/compare and
final restore/compare, with original input history restored after restoration.
Before every branch input and restore, guards require the same WorldSession,
Level, ObjectManager, mode, registry and act, with no pending fresh boundary;
restorability checks reject callback-bearing fades. No source snapshot is restored
after the real Level/ObjectManager replacement, and no window crosses23397.
This method alone now uses `RouteFrameDrawing(true)` for every input; the first
method, other three methods, shared comparison helper and their drawing policy
are unchanged.

Public live-history configuration is enabled only23307..23452. The maintained
branching test observes source current360/floor0 before load and destination
current361/floor361 afterward. Assertions require a nonempty source interval,
the same controller, an advancing current and floor equal to that actual current;
they do not assume the ordinary qualifier's91 because replay branches record
additional inputs. History retirement is separate from collecting garbage or
retiring the whole WorldSession.

The first maintained attempt failed full-registry replay at21757: one future
`LrzMinibossHitSparkChild` had subtype2 versus1. The shared boss next-ordinal map
had been rebuilt from surviving children, losing retired construction history.
It is now captured with exact runtime-Class keys; no local LRZ workaround,
comparison normalization, ordinary allocation or gameplay physics changed.
The exact retired spark sequence at that checkpoint was not measured, and this
is not a native slot/timing or earlier route-death cause verdict.

Qualification on the source-frozen8d064688-based leaf: the shared focused
selection is18 classes/163T/0F/0E/0S, including the four required S3K owner names
and both level-loading classes. The one exact changed second method is
**1T/0F/0E/0S**, all68 windows and45 successive moved/free destination inputs.
Commands, RED controls, exact source pins and limits are in the
[completion plan](../../plans/2026-10-13-s3k-playable-completion.md#shared-boss-ordinal-history-and-knuckles-lrz1-fight-and-handoff-2026-10-21).
No unchanged first-method or whole-class repeat was run. Its accepted20500-input
resources, all other route resource pairs and the other three methods remain
byte-identical to8d064688. Their inherited input5027 negatives and longer
Act2/HPZ/campaign controllers remain pending. This is bounded maintained Java
route/rewind coverage, not full-act, broader-product, native-clock/pixel or reset
parity qualification.


## Native crusher timer first dispatch — 2026-10-29

A leaf based on pushed develop `bca1c3ae2` uses the unchanged Knuckles first-door
and middle-corridor controllers. Read-only baseline observation proves the
first-door death15323 comes from the attached Toxomister cloud's zero-ring
drain. Middle death5027 comes from the `$21` smashing spike platform's full-solid
squash branch with the platform active at5840/2818, subtype09; the nearby `$6B` does not issue that
kill. These remain Act1 incoming-route endpoints, before the Act2 windows.

An original-ROM cold native reference binds input0 to `Knuckles_Init` and
records completed `Process_Sprites` boundaries. The first difference in the
nine sampled position/fraction/velocity/inertia/angle/ring fields is input722:
native Y2096/angle0/standing on a generated `$31` bridge at1344/2144, engine
Y2097/angle6 with no rider until723. This is not a sinking-rock contact.
Native execute callbacks prove timer initialization and its first decrement on
level tick543, then expiry, bridge allocation and bridge initialization on722.
The independent baseline test fails178 expected/179 actual. Removing the timer
initializer's early return models its native fallthrough; its constant and
negative-underflow branch are unchanged.

The [frontier entry](../../../status/trace-frontier-log.md#2026-10-29--lrz-crusher-timer-first-dispatch-and-route-death-attribution)
records exact commands, source/ROM/movie identities, measured extents and final
qualification. This is a local timer obligation: broader viewport, donor,
roster, native clock/pixel/terrain, positive-ring handoff and complete-act gaps
remain inherited. No shared loop, loading, timing, audio or rewind implementation
is changed.


Corrected-source result: the focused owner/allocation/rewind/four-anchor
selection passes93 tests without failures/errors/skips. Both unchanged maintained
Knuckles route methods still fail in Act1, at15323 (9765/2479) and5027
(5782/2869), before all17/48 destination windows. The observed bridge contact
moves from723 to the native722, and the nine sampled fields match completed
native object passes through level732. Per-input comparison still differs at
native admission hold723; it is not waived. No new Act2 qualification follows.


## Native input admission after crusher expiry — 2026-10-29

On requested develop `e815aad643ac8cd62467d500e2336ef979e80ef8`, a fresh800-input
first-door comparison matches all nine sampled motion/angle/ring fields through
input722. At723 native VInt takes routine0 at the return from synchronous plane
refresh: no controller poll or new body runs, direct Kos count is0, and the
level counter remains722. The ordinary engine capture advances to723, producing
the first strict Y2096/2097 difference. A second native lag occurs at732 during
sprite rendering. Counter-matched diagnostics agree through native level797;
that alignment is not an input-aligned parity pass.

The [bounded frontier evidence](../../../status/trace-frontier-log.md#2026-10-29--lrz-input-723-hold-is-native-lag-at-direct-plane-refresh)
records exact source/input identities, callbacks, command, warnings, timing and
coverage limits. The engine observation shell is1T/0F/0E/0S, not a route test
pass. No further LRZ-local cause is proven, so no runtime, controller or shared
loop/timing owner is changed. Allocation/rewind/anchor results from the earlier
timer repair remain historical; no new qualification is claimed. The later
Act1 death endpoints, Act2 windows, complete route, native pixels and broader
viewport/donor/roster obligations remain inherited and unmeasured here.

## Music ownership follow-up (2026-11-02)

The [cross-game music audit](../../audits/2026-11-02-music-transitions.md)
records corrected native request IDs and/or level-restore selection affecting
this route. Restoration selects the apparent playlist and P1 invincibility at
the native boundary. These local checks do not requalify this matrix’s inherited
route, viewport/donor/team, lifecycle or audible-comparison gaps.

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

## Boulder and crusher debris

`TestLrzSpikeBallChipThrow` places a grinding boulder with its centre
outside the camera and part of its sprite still visible. The previous
draw decides whether it can release a chip. A full slot range prevents
both the chip and its random draw. The swinging variant also keeps its
slot while armed, including the turn it breaks loose. Debug placement
cannot arm it.

`TestLrzBoulderTerrain` releases the swinging boulder from its Act 1
placement over the real terrain. Both branches call
`ObjCheckLeftWallDist_Part2` with X unchanged. Flipping the low
nibble puts the first wall stop 13 pixels too far left on that update.
The team recording puts it at (4769, 2091) after 270 updates. At
update 483 it is grounded for one last chip before leaving the ledge.

`TestLrzRockCrusherChips` starts the real crusher with free slots on
both sides. The mask and eight pieces take later slots. The lower
pieces release pairs of chips from their positions before the shake
moves them. Each chip draws on its own turn, starts moving on the
next turn and can then retire off screen. The test checks both pairs
of lower pieces over a full 22-update cycle, the upper row, allocation
with zero or one slot left and destructive rewind across the burst.
`TestLrzRockCrusherExplosion` follows the controller from its first
turn through retirement. It checks the first draw on the drop,
subsequent explosions every three updates, the final occupied slot,
owner removal, slot exhaustion and a destructive restore.

These checks do not cover all act routes, viewport widths or checkpoints.

## Grinding boulder lifetime (2026-11-03)

`loc_1B666` uses the placed X and coarse-back camera. The local regression now
checks both unsigned boundaries and a camera crossing inside the placed-X block.
The four LRZ r7 replays and 69 object/keep-green tests were measured on
`e6a8b4a34`; see the [audit](../../audits/2026-11-03-lrz-boulder-lifetime.md).
This repairs the Sonic+Tails row-2726 hurt and solo-Tails row-2592 cascade.
Solo row2120 ring collection and bonus-return LRZ2/LRZ3 inlet debt remain distinct;
viewport/donor breadth, whole-route rewind and complete-act certification remain inherited gaps.

## Corkscrew P2 dispatch (2026-11-03)

The [corkscrew audit](../../audits/2026-11-03-lrz-corkscrew-p2.md) records the
executed P1 DPLC frame transition, native held P2 pass, two-player unit witness
and three existing capture/restore/forward-replay spots. The S+T frontier moves
3415 ->3791; solo LRZ and both bonus-return reports are identical. The 83-test
object/keep-green selection passes without skips. Broader matrix gaps remain inherited.

## Invisible support edge balance (2026-11-03)

The [status7 audit](../../audits/2026-11-03-lrz-invisible-balance.md) binds the
real slot6 support and player balance diagnostic at3791 to native status88.
The local object-family override removes that animation-only disagreement,
with no added error cells;103 object/rewind/keep-green checks pass without skips.
The next frontier is4630 status_byte. The existing broader matrix gaps remain open.

## Dash lift with donated movement

`TestS3kLrzDashElevatorDonors` starts next to the ROM placement at `($8A0,$50C)`,
lands on it, and uses controller input to drive it. The cases cover charge and
release with CD, plus lowering, raising, and stopping the lift with Sonic 1.
The other placements and cold donor routes remain open.

## Opening door push release

`TestSolidObjectManager#sonic3kOpeningDoorReleasesItsPushAtTheVerticalLimit`
establishes a push against a closed door, triggers its first movement and
checks that the contact owner clears the push and publishes the native
animation word at the vertical miss. The Sonic+Tails segment matches past
the previous door mismatch. Other configuration and route obligations
remain open. [Replay evidence](../../../status/trace-frontier-log.md#2026-12-01--lrz-door-push-release)


## Crusher sprite-mask allocation

`TestLrzRockCrusher#initializationAllocatesTheMaskAfterTheCrusher` gives
the crusher an occupied slot with lower holes available. It checks that
the mask goes into the next free slot after the crusher. The parent calls
its mask allocator from `loc_90154` (sonic3k.asm:197125-197137).
`CreateChild6_Simple` scans forward from the parent (sonic3k.asm:177210-177220).
The complete Sonic and Tails replay verifies the later camera easing and
the rock-to-block standing transfer in the same run.
[Replay evidence](../../../status/trace-frontier-log.md#2026-12-03--lava-reef-crusher-sprite-mask-slot)


## Smashing spike platform push release

The rising platform updates its vertical offset in `loc_431AA`
(sonic3k.asm:88637-88649). It then moves and calls the solid helper at
`loc_431E0` (sonic3k.asm:88656-88674). On an X bounds miss, `loc_1E0A2`
tests the push bit in the same live object slot (sonic3k.asm:41557-41566).
`sub_1E0C2` clears it and the player's push bit (sonic3k.asm:41573-41577).
`TestLrzSmashingSpikePlatformRewindSpot#risingPlatformClearsTheSamePushLatchAfterThePlayerLeavesItsSide`
establishes a side push, then steps outside the contact width as the
platform moves up another pixel.

## Fireworm flame release

`TestFirewormFlameRelease` starts a head in the normal object manager.
The first segment waits for its `$B` timer to underflow. Its flame shows
mapping frame 3 for one turn, then 4, 5 and 6 for four turns each.
`loc_8F97C` and `loc_8F9A4` (sonic3k.asm:196506-196526) separate setup
from the first random hold. The test checks both the timer and the shared
seed. The display script is `byte_8FA56` (sonic3k.asm:196595-196596).

When the head crosses the coarse camera boundary, `loc_8F7A4`
(sonic3k.asm:196338-196355) retires it after movement. The four segments
break away and all four flames lose contact on that turn. A flame due
to start a hold still makes its draw before it checks its parent.
The test recreates the chain at that point, returns the camera and checks
that the head and flames release their slots while the pieces keep moving.
It also removes a live head directly and checks for leftover hazards.

In the Tails `lrz_3` recording from the full chain, the first flame
in slot 41 appears at 4638 and the first draw follows at 4651. At 4807
slots 36 and 41–44 switch to deletion and 37–40 switch to debris.
The five deleting slots clear at 4808. This checks the release sequence.
The full range of viewport widths, routes and simultaneous attacks remains
open.

## Fireworm waiting sprite

`Obj_WaitOffscreen` publishes a placeholder with 32-pixel half-extents.
`loc_85B02` restores the spawner routine and returns when the preceding
render pass marks the placeholder visible (sonic3k.asm:180362-180393).
The next dispatch initializes the spawner through `loc_8F770`
(sonic3k.asm:196311-196313). `loc_8F77A` then checks player proximity
(sonic3k.asm:196315-196320).
`TestFirewormBadnikInstance#waitingSpriteReleasesFromItsWiderRenderBoundsBeforeSpawnerInitialization`
checks those passes from outside the real spawner's smaller extent.

## Falling spike landing width

`Obj_LRZFallingSpike` sets `width_pixels` to `$10` (sonic3k.asm:87992-87998).
The landed routine `loc_42904` passes `$13` to `SolidObjectFull`
(sonic3k.asm:88049-88054). A new landing reads the stored width again in
`loc_1E154` (sonic3k.asm:41651-41661). The object test checks both widths.
The Sonic + Tails route checks the inclusive left edge when Tails lands at
`$11EE` on the spike centred at `$11FE`. The existing route rewind spot
covers the spike's transition from falling to solid.

## Falling spike solid dispatch

`loc_428D6` (sonic3k.asm:88034-88046) clears damage and installs the
landed routine on touchdown, then finishes that pass through
`Sprite_CheckDeleteTouch3`. `loc_42904` (sonic3k.asm:88049-88055) first
calls `SolidObjectFull` on the next dispatch.
`TestSolidObjectManager#fallingSpikeResolvesSideContactOnTheDispatchAfterLanding`
checks that touchdown clears damage without displacing Tails and that
the following dispatch resolves his side contact.

## Miniboss hand-shot contact geometry

`loc_78A1C` (sonic3k.asm:160538-160540) moves the hand shot and
publishes it through `Sprite_CheckDeleteTouchXY`. `Touch_Width`
(sonic3k.asm:20710-20718) and `Touch_Height` (sonic3k.asm:20730-20735)
read the shot's centre and subtract the collision radii.
`TestLrzMinibossHitPath#handShotTouchesAtItsNativeCentre` checks the
one-pixel miss above the shot and the next pass's hit. The deflection
and rewind check exercises the same shot after its damage is cleared.

## Super Tails rock side contact

`AIZLRZEMZRock_CheckP1PushConditions` (sonic3k.asm:44207-44226) gives
powered Sonic the side-break shortcut and admits Knuckles separately.
`Tails_Transform` (sonic3k.asm:28712-28722) sets Tails's separate flag.
On a slow side contact, the rock therefore retains the position and
velocity that `SolidObjectFull` resolved for Super Tails. The rock
participation tests cover a contact below the `$0480` threshold, a push
at the threshold and powered Sonic's break at the lower speed.

## Wall-ride capture state

`sub_42636` (sonic3k.asm:87833-87858) is the wall ride's capture routine.
It restores standing radii, clears the prior roll and slope angle, and
sets the rider airborne and on the object. It leaves both position words
and their fractions alone. `TestLrzWallRideObjectInstance` checks the
transition from a rolling approach with a nonzero angle and confirms the
capture leaves the rider's centre and subpixels intact.

`loc_425CE` and `loc_42610` supply object control `$43`
(sonic3k.asm:87796-87825). The player's bit-1 check skips ordinary
animation, leaving the wall controller to publish its mappings.
`loc_426DA` (sonic3k.asm:87876-87881) releases control and writes Walk
and previous Run as one word. The last ride mapping stays visible through
that dispatch. The next player animation dispatch restarts Walk.

## Toxomister offscreen retirement

Sprite_CheckDeleteTouch and loc_85088 / loc_85094
(sonic3k.asm:179103-179110,179039-179048) retire the placed body after its
routine. A miss clears the placement's respawn bit, publishes the body's
status bit 7, and retains its slot until Delete_Current_Sprite runs.

In the Sonic+Tails recording, the body crosses the left coarse boundary
on row 19059. The later cloud slot runs loc_8FE50 and sub_8FFE0
(sonic3k.asm:196880-196897,197024-197038) before Child_AddToTouchList
(178159-178163) checks the parent. The cloud applies the final slowdown,
then Go_Delete_Sprite (179227-179231) publishes the status the seven puffs
use to disperse. Both slots delete on row 19060, leaving Tails's
X velocity at `-$0033` and the ring bank at `$0133`.

The focused object test checks the last attached pass, both deferred
deletions, and rewind across that boundary. It complements the existing
cloud contact, rebound and presentation tests.

## Miniboss drop and slam contact

`loc_786BC` (sonic3k.asm:160232-160237) arms the drop, and `loc_786DA`
(sonic3k.asm:160240-160243) first publishes its slot. The players run
earlier and read that slot through `Touch_Process`
(sonic3k.asm:20691-20699) on their following pass.

On impact `loc_786EA` (sonic3k.asm:160246-160255) installs the slam
routine. `loc_7871A` (sonic3k.asm:160258-160266) calls `SolidObjectFull`
when that routine first executes, before processing the hit and wait state.
In the original Sonic + Tails recording, the drill publishes after
Tails's read on row 23830, hurts him on row 23831, and starts solid
contact on row 23833. The earlier recovery branch also publishes through
`loc_78768` (sonic3k.asm:160280-160287).

The focused checks cover the drop, impact, slam and recovery publication
and the first solid contact. The solid witness leaves an airborne player
at Y `$07AD` on impact and shows contact move him to `$07A3` on the
following dispatch. Both fatal-slam witnesses and the hand-shot-centre
witness pass with the two changes composed.

`loc_786DA` (sonic3k.asm:160240-160243) adds four to the Y word.
The clamps in `loc_78628` (sonic3k.asm:160185-160189) and `loc_7878C`
(sonic3k.asm:160296-160300) also store the word. All three preserve the
fraction carried by `MoveSprite2`. In the original Sonic + Tails movie
the second impact reaches `$07B8.8000` and the first solid call lifts
Tails to `$07A4`. The two-slam test checks the resulting height and fraction.

`sub_78C14` (sonic3k.asm:160736-160764) sets status bit 6 at the start
of the hit flash. The same bit stores the Player 2 push latch.
`loc_1E0A2` (sonic3k.asm:41557-41577) can consume it on a later solid
miss and write Walk with previous Run while Tails recoils. The focused
miniboss test checks that the hit dispatch leaves the hurt animation
alone, the next miss can release the latch and the remaining flash
updates leave the consumed latch clear.

A rising player inside the top slice takes `loc_1E154` and returns
through `loc_1E198` (sonic3k.asm:41651-41681). That return lifts the
player but never reaches `loc_1E0A2` or `sub_1E0C2`. In the Sonic + Tails
movie Tails rises into the slam at Y `$07A1` on row 24581. The ROM keeps
the hit-flash latch and his Hurt animation. The next pass misses at
`$07A0` and writes Walk on row 24582. The shared solid test checks that
the lift keeps the object's pushing bit and the anim word.

The fatal hit runs `BossDefeated_StopTimer`, which falls through
`BossDefeated` and writes `$3F` to `$2E` (sonic3k.asm:180905-180914).
In the Sonic + Tails movie the drill is defeated at V-int `$64EDB` with
`$5F` left in `$2E`. The ROM replaces it with `$3F`, and `loc_7871A`'s
`Obj_Wait` tail takes one count the same frame. `loc_787E0` then runs at
`$64F1A`. The engine kept the `$5F`, so the signpost and the results
pose started about 32 frames late. Three miniboss tests check the reseed. One
checks a fatal hit mid-wait, one a fatal hit at `$2E` zero, and one the
exact `$3F`-frame fade.

## Push break before the special stage

On 16 December the solo Tails recording showed why a broken rock
returned on an independent start. The intact object was visible at
8,778. Its own slot changed from `$1FD08` to `$1FC66` at 8,946, then
retired at 8,982, before entry at 8,992. This is Lava Reef's first
moving fragment. The other debris slots cannot prove the placement
was consumed.

The [kept placement rule](../../designs/2026-11-03-segment-carried-run-state.md#kept-respawn-table-for-defeated-enemies-and-broken-terrain)
still requires the original position, a matching owner, later removal
and a unique ID in the active layout. The importer recognises both
object tables for ID `$05`. It runs once on an eligible independent
start. The chain retains its own placement state.
`TestTraceSegmentCarriedStateResolution` includes the recorded loss
and controls for an active piece, a different owner, a different
removal routine and detached debris.

In a diagnostic build based on `455842c6b4`, the Tails sign at
2,407 moved from slot 13 to 15. Its stub retained 16. Both released
at 3,561. The older complete movie kept 19 and 21 at 22,027.
These observations do not extend the permitted entry data.
