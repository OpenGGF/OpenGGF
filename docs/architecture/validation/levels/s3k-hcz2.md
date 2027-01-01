# S3K Hydrocity Act 2 coverage matrix

## Boss outline

The camera trigger for both routes clears `Normal_palette+$1E` before
loading the ship palette (sonic3k.asm:140850-140864). This is a single
write to normal line 0, colour 15. The damage flash and its recovery
only need the following line. There is no extra colour restore on escape.
`TestS3kEndBossCameraGateRewind.hczBlacksOnlyTheNormalOutlineAtTheCameraGate`
checks the frame before entry, the near edge of the arena and the next
update. It also checks the neighbouring colour and underwater line.

On the Knuckles Super Emerald recording, `hcz_7` rows 7100–7249 had
7,580 differences in the 16×16 pixels around the pilot. Every difference
was black in BizHawk and dark grey in OpenGGF. The corrected capture
matches in all 150 of those boxes and all 150 wider 80×20 cockpit crops.
This comparison excludes HUD totals, scenery and other actors away from
the cockpit. Angel Island's `aiz_5` rows 2238–2387 matched before and
after in the same check.

## Recorded route

[Recorded route, December 2026](../trace/2026-12-14-five-game-trace-validation.md).
The capsule button must retain its slot relative to the results object. On
the control-release pass, a still-standing player can be pushed by the later
button.

## End-boss water column and hurt timer

`HCZEndBossColumn_ProcessPlayer` tests the player's hurt-invulnerability
timer byte before it checks the capture region (sonic3k.asm:141879-141890).
`TestHczEndBossWaterColumnControlPolicy#captureChecksHurtTimerIndependentlyOfTheInvincibilityPowerUp`
checks a player in that region with the invincibility power and a live hurt
timer. With the timer cleared, capture applies the first lift on the same
dispatch and preserves the power. The focused boss graph rewind and terminal
ownership checks also pass.

The continuous Sonic+Tails campaign matches Super Sonic's capture at HCZ4
frame 2008 and reaches Marble Garden. HCZ4 retains a camera mismatch at frame
940 and has its next non-camera mismatch at frame 2054. The continuous
HCZ1 results handoff and broader route, viewport, donor and team coverage
remain open. See the [frontier record](../../../status/trace-frontier-log.md#2026-12-01--hcz-end-boss-water-column-capture).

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

## Retained HCZ screen publication — 2026-11-10

`Sonic3kHCZEvents` owns HCZ2 progression, completed foreground/background words,
collision differences and all three shared shake words. The event manager passes
registered P1 and the already-incremented level frame counter once after object
execution and camera movement. P1, Tails and the wall object consume the preceding
completed publication. The wall latches its pose in its own slot; scroll, rebuild
and viewport projection read the publication without advancing it.

Fresh `HCZ2_BackgroundInit` belongs to level assembly before initial placements;
the seamless handoff first publishes the completing HCZ1 deformation, then reaches
ordinary background state 0. Fresh initialization uses native LF=0 and does not
run shake setup or enable collision. The primary geyser queues art and writes ST
in its first dispatch, followed by the signed $5F wait. The end pulse is
consumed once, retains a positive shake flag and holds the background for sixteen
software-row dispatches including the end dispatch, then refreshes eight row pairs.
These are software continuation counts from the owning ROM branches.

`HczZoneRuntimeState` is a noncapturing adapter. HCZ's versioned internal payload
captures the scalar publication and three shake words together; malformed framed
HCZ payloads are rejected before manager base/event mutation. The format is a
same-build snapshot contract and rejects the prior scalar-only HCZ payload.

Use `TestS3kHczScreenEventConsumerPublication` for actual P1/Tails reads and the
before-first ordinary-frame restore, `TestS3kHczMovingWallShakeRewind` for moving and
stationary full-world suffix replay, and the focused event, scroll, composed-state
and native-routine tests for branch semantics. The consumer witness also captures
actual held/refresh worlds and compares two ordinary suffix replays, including
every registry key and every horizontal scroll word. Exact source-specific
execution and domain dispositions are recorded in the cleanup audit.

The retained native observation discriminates changing X reads in its window;
Y timing remains unproven by value changes. Cold route, run-chain, native pixels,
other viewports/donors/teams and the unobserved native dead/timed branches retain
their separate obligations. Earlier qualifications below keep their dated sources.

## Earlier dated qualifications

Contributor cleanup (2026-11-07): `Sonic3kHCZEvents` retains the next shake
locally and publishes the preceding value once; post-physics end signalling
cannot repeat wall movement or the timer decrement. `TestSonic3kHCZEvents`
adds natural stop/countdown, timed exit/transition/refresh, absent and disappearing
handler, and post-physics-only fallback witnesses. The signed countdown follows
`ScreenShakeArray`; these component checks supplement the existing whole-world
moving-wall rewind witness. Exact executions and the act-spanning replay
comparison belong to the [cleanup audit](../../audits/2026-11-06-ai-code-climb.md#next-increment-remaining-contributor-paths-2026-11-07).
The final combined selection passed 372 cases without skips, including these
component and full-world rewind witnesses. Baseline/candidate act-spanning HCZ2
reports are exactly equal: 26 inherited errors at frame 6640, 14,149 compared
rows and reached 14,208-row gate; eight advertised aux schemas are absent.
The route, viewport, donor, team and audiovisual gaps below remain inherited;
this cleanup does not certify the act.

Screen-shake maintenance (2026-11-03):
`TestSonic3kHCZEvents.wallShakePublishesPreviousSetupAndRestoresThePreparedOffset`
checks the HCZ2 screen-event/setup ordering and restored pending phase; the existing
`TestS3kHczMovingWallShakeRewind` remains the whole-world forward-replay witness.
The Sonic+Tails zone-slice trace separately grades the resulting CPU visibility
boundary. Broader route, viewport, donor and team obligations below remain inherited.


Selection update (2026-10-27): routine canonical entry/reload checks cover supported
axis pairs; bonus transitions retain their existing pilots. Full Cartesian
products are explicitly manual `exhaustive-audit` coverage, excluded from routine
and release gates. Historical exhaustive qualifications below are unchanged and
are not renewed by a routine pass. See the [selection record](../../research/2026-10-27-local-validation-cost.md).


Capsule ownership maintenance (2026-11-02): HCZ now shares upright capsule
opening/effects/drawing/geometry and common rewind state, while retaining its
real button SST, deferred ending pose and retained boss/results/geyser handoff.
The common `$40` results wait uses signed pre-decrement underflow, and common
animal creation supplies the upright count/offset. Focused capsule/effect replay,
HCZ graph/control and transient recreation checks cover this maintenance;
whole cold-route/pixel/audio and broader lifecycle/configuration gaps below
remain inherited obligations.

Canonical binding: `S3K_HYDROCITY_2`, engine zone 1/act 1, ROM `$0101`, S3KL object set.
Edges: HCZ1 incoming structural act handoff; MGZ1 outgoing full entry.
Character routes: Knuckles and Sonic/Tails use different native starts and end-route contexts.

Status: in progress. The bounded normal-entry and graph floor below is qualified; the act is not certified.
Supported production presets are 320/352/400/528/800 via `WidescreenAspect` and `resolveDisplayAspect`. Configured main/donor support is off×{Sonic,Tails,Knuckles}, S1×Sonic and S2×{Sonic,Tails}. `LaunchProfile.sanitizedFor` owns configured fallback; script-created NPCs have their own native registration/art authority. Configured comma rosters are uncapped by `ActiveGameplayTeamResolver.parseConfiguredSidekicks`; pair, mixed, duplicate and declared large-roster examples do not establish a maximum.

The initial native/default binding covers all three solo mains at 320; the finite product follow-up extends that floor. The 140 finite normal-entry products below now qualify all five production presets, supported main/donor pairs and solo/pair/mixed/duplicate/seven-follower examples. Independent actual death/reload now qualifies the same 140 supported products. Other entry mechanisms, physical posts, mechanic-specific authority and route composition remain separate obligations. Raw 512/640 injection, when used by older local tests, is custom geometry evidence rather than production-preset coverage.

## Obligations

| Obligation | Contract / existing binding | Current evidence and shortest remaining action |
| --- | --- | --- |
| ENTRY / CAMERA: normal character start and current focus | `Sonic_Start_Locations` / `Knux_Start_Locations`; [`TestS3kHcz2EntryMatrix#normalEntryAppliesTheProductionPresetAndEveryDeclaredParticipantThenReplaysTwice`](../../../../src/test/java/com/openggf/tests/TestS3kHcz2EntryMatrix.java) | 140 supported products: actual host-ROM start table, all resolved production widths, typed admitted roster/ordered CPU leaders/current native P2 and camera focus, decoded current mappings and unchanged P1 lives. This is a fresh entry floor, not every intro/alternate-entry mechanism. |
| REWIND: normal entry world | Complete registered-world capture/restore and 45 ordinary Right-input frames twice; all title-card pattern bytes compared by content | Qualified for all 140 finite products. Held Right is requalified by the 2026-10-17 input correction below; the 2026-10-14 runs held Down. No P1 death or hidden life loss is permitted. This does not certify later event/interaction/child lifetimes or cross-load history policy. |
| OBJECT / EVENT / CAMERA: raised floor, wall and twisting loop | `TestS3kHcz2RaisedFloorWallCollisionHeadless`, `TestS3kHcz2TwistingLoopRegression`, `TestS3kHcz2SpindashStuckRegression`, `TestSonic3kHCZEvents` | Positioned/event regressions; cold traversal and five-preset/donor/roster interaction products remain open. Listed bindings were setup-inspected, not independently rerun as a whole in this slice. |
| OBJECT / LIFETIME: snake-block coarse cull and camera return | [`TestObjectManagerVerticalPlacement#snakeCoarseCullReleasesPlacementForCameraReturnAndRewind`](../../../../src/test/java/com/openggf/level/objects/TestObjectManagerVerticalPlacement.java) | The actual snake retires through manager execution, releases its allocated slot, avoids the permanent placement latch and reloads as a fresh instance on camera return, including two restores of the post-cull manager boundary. This is component lifecycle coverage, not cold traversal or complete-world replay; see the qualification below. |
| BOSS / REWIND: end boss and water columns | `TestS3kHczEndBossGraphRewind`, `TestHczEndBossInstance`, `TestHczEndBossWaterColumnControlPolicy` | Component/arena graph checks; actual arena admission, completion and outgoing lifecycle breadth remain separate. Listed bindings were setup-inspected, not independently rerun as a whole in this slice. |
| LIFE / LOAD: physical post, actual death/restart and incoming/outgoing worlds | Native checkpoint/death/reload owners and the edges listed above | All 140 supported preset/donor/main/roster products are qualified by `TestS3kHcz2EntryMatrix#actualDeathReloadPreservesTheSupportedProductAndReplaysEachIncomingWorldTwice`: two actual deaths/reloads, exactly one life lost per restart, new world owners, outgoing live-history retirement, restored current roster/camera and two complete-world 45-frame restore/replay cycles after each released destination. Physical post activation and incoming/outgoing route edges remain separate obligations. |
| PRESENT: actual viewport, palette/scroll/plane and audio | Act-owned ROM art/AniPLC/AnPal/event and music/SFX owners | Decoded playable source is checked at entry. Scene pixels, native audiovisual timing and viewport-edge parity require their own bounded native/GPU evidence. |
| ROUTE: representative completion and compatibility axes | Authentic entry→mandatory mechanics→boss/results→released next state | Complete character-route composition, every preset/donor axis and applicable team-shape traversals remain open; short entry is not route certification. |
| ORACLE: timing-sensitive native behavior | `TestS3kSonicTailsHcz2SegmentTraceReplay`, `TestS3kTailsFullChainHcz2SegmentTraceReplay` | Preserve each owning strict-ledger result/source. Comparison rows do not supply gameplay; no strict trace or conformance sweep was run here. |

## Directed typing section — 2026-10-25

The [Typing integration record](../../designs/2026-10-09-typing-of-the-hedgehog.md#develop-integration-and-route-authoring-2026-10-25)
qualifies a separate 400-pixel, native solo Sonic mod presentation. Its spatial
entry beyond the wall chase now waits on a read-only query of the existing
background transition/refresh owner before holding the world. No native event
state, dispatch, timer or ordinary entry behavior is replaced. The affected
course completes and retries, and `TestTypingHedgehogSectionRendering` checks
Boss Rush terrain/body pixels, native low priority, underwater palette reveal,
held clocks, published SAT and snapshot preservation. The final focused case
passes without skips; the combined required S3K/course/API gate passes 102 cases
without skips. This adds no stock-route, other-character/donor/team, other-width,
physical-post, native audiovisual timing or full-act parity qualification.

## Qualification — 2026-10-14

Base/runtime lineage: `5b2ff8e78`; branch tip before this slice `390ebd765`, plus this commit’s explicit native-scripted art owner and test. Worktree `.worktrees/ai-s3k-parity-hpz`, Java 25.0.4.1, all three original ROMs by absolute path, `env -u DISPLAY -u WAYLAND_DISPLAY ALSOFT_DRIVERS=null`.

`python3 tools/testing/maven_queue.py -Dmse=off -Dopenggf.headless.gl=surfaceless-egl "-Dtest=TestS3kCanonicalEntryLifecycle,TestLevelPlayableArtInitializerModArt,TestDonorTailsTailBanks,TestSpriteManagerRewindCapture,TestS3kCnzSoloCarryInHeadless,TestS3kAiz1SkipHeadless,TestSonic3kLevelLoading,TestSonic3kBootstrapResolver,TestSonic3kDecodingUtils"` with `-Ds3k.rom.path`, `-Dsonic1.rom.path`, `-Dsonic2.rom.path`, then `test`: request 31958 completed 10:58:41 BST (09:58:41 UTC), 169 tests/0 failures/0 errors/0 skips, Maven 37.197 s. The new class contributes 70 cases/0/0/0 (7.070s); these are bounded focused checks, not broad smoke/full-suite certification. No integration/push is claimed by this local record.

The shared selection’s first measured CNZ NPC art failure, rejected alternatives and coherent correction are recorded in the [CNZ1 matrix](s3k-cnz-act1.md). They do not imply a new native scene-parity qualification for this act.

## Finite normal-entry products — 2026-10-14

The independent per-act class above supplies 140 distinct rows: native 75, S1 Sonic 20, S2 Sonic 25 and S2 Tails 20, each spanning 320/352/400/528/800 production presets. Solo, supported single follower, mixed two, duplicate two and declared seven-follower examples deduplicate only when donor character support makes rows identical. Unsupported follower names are explicitly substituted by the generator's declared Sonic intent; that is not a menu fallback or a participant cap. Every admitted identity and CPU leader is checked at entry and every ordinary/replay step. Two full-world restore/45-frame forward cycles remain in the same loaded world.

The eight-act/animation-consumer request 83519 on `6e9d951aa` plus the initial carry-art candidate completed 1186 tests/1 failure/8 errors/0 skips at 11:44:40 BST (10:44:40 UTC), Maven 1m53s. All seven other acts passed their 140 rows (CNZ1 also passed 3 native mixed/duplicate/seven-follower carry-authority vectors). AIZ2 passed 139/140; its S2-Tails/800/seven-Sonic case reordered player refs 3/5 in AutoSpin's unordered identity map during immediate restoration. Separately, 8 mocked art-manager consumers exposed a bridge-dispatch setup issue, corrected by the carry slice and its 61-case gate. These consumer errors do not erase the completed per-act rows and are not described as a green invocation.

After qualified carry art `a54c1a8ae`, Root's collision dependency `eea476471` and canonical player-key map capture dependency `e77b387a3` were adopted as `6c5ae479d`/`cacd63b77`. The valid-source follow-up request 30705 completed 163/0/0/0 at 12:06:02 BST (11:06:02 UTC), Maven 1m23s: AIZ2's complete 140 rows, player-reference codec 5, AIZ2 object codec 3, object-manager snapshot 11 and carried-art/handoff 4. Its exact selector is `TestS3kAiz2EntryMatrix,TestRewindPlayerReferenceCodecs,TestNativeCarriedPlayerArtBinding,TestAiz2ObjectRewindCodecs,TestObjectManagerRewindSnapshot`. All use the local queued lean wrapper, `-Dmse=off`, surfaceless EGL, unset DISPLAY/WAYLAND_DISPLAY, null OpenAL and original absolute S1/S2/S3K ROM properties. An earlier dependent request was accidentally submitted during dependency prose conflicts and was canceled at compilation with exit 130; it executed no tests and earns no behavioral credit.

Thus 1120 distinct normal-entry rows are qualified through retained 980 unaffected rows and the repaired AIZ2 source's 140, with explicit source scope; this is not one pristine 1120-case green run. No current native pixel, strict trace, physical post, death/reload, incoming/outgoing lifecycle or whole-act completion claim follows from this entry product. The listed remaining mechanic, route and presentation obligations stay open.

## Independent actual restart floor — 2026-10-14

[`TestS3kCanonicalDeathLifecycle`](../../../../src/test/java/com/openggf/tests/TestS3kCanonicalDeathLifecycle.java) independently boots this actual act binding, native 320 solo Sonic, then invokes the production pit-death owner twice. It writes no position, clock, ring, life, checkpoint or destination state. Each real `GameLoop` reload replaces the object/runtime owner, costs exactly one life, restores the current typed roster, resolved camera width and P1 focus, and retires nonempty outgoing live history. Title/fade/fresh assembly release is required separately from any intrinsic intro control. Each released same-world destination has immediate full-registry restoration and two 45-frame neutral forward cycles; no raw snapshot crosses the load.

Qualified source: `5d334596e` (includes early donor boot, frozen native camera and single production fade ownership) plus this commit's private dead-main mask correction and the two new death test classes. Queued lean request 40522 completed 12:59:51 BST (11:59:51 UTC), Maven 1m16s: 247 tests / 0 failures / 0 errors / 0 skips. The eight-act floor contributes 8 cases; `TestMainDeathVerticalWrap` contributes 18 literal main-motion/real-roster/live-mask cases; existing death/radius/movement/CPU rewind, reverse-gravity and S1 LZ3 wrap neighbors contribute 221. Command: `python3 tools/testing/maven_queue.py --lean -Dmse=off -Dopenggf.headless.gl=surfaceless-egl "-Dtest=TestMainDeathVerticalWrap,TestDeathRestartRoutineParity,TestDeathRadiusTransition,TestS3kCanonicalDeathLifecycle,TestS3kReverseGravityBoundary,TestS1Lz3VerticalWrap,TestPlayableSpriteMovement,TestSidekickCpuControllerRewindCapture"`, original absolute S1/S2/S3K ROM properties, then `test`; DISPLAY/WAYLAND_DISPLAY unset and `ALSOFT_DRIVERS=null`.

This is the independently executed native 320/Sonic restart floor, not the remaining finite lifecycle cross-product, physical pit traversal, post activation, route completion, native pixels or a strict trace sweep. Shared-change smoke, integration and push remain lead-owned and pending. The [MGZ1 record](s3k-mgz-act1.md#native-main-death-wrap-owner-correction-2026-10-14) retains the measured gameplay blocker and rejected partial repair.

## Finite actual restart products — 2026-10-14

[`TestS3kHcz2EntryMatrix#actualDeathReloadPreservesTheSupportedProductAndReplaysEachIncomingWorldTwice`](../../../../src/test/java/com/openggf/tests/TestS3kHcz2EntryMatrix.java) reuses the separately qualified production death driver, independently of the normal-entry method. The same 140 supported rows cover all five resolved production presets, native/S1/S2 main support and solo/single/mixed/duplicate/seven-follower shapes. Each row boots this actual act, advances ordinary neutral inputs, invokes the semantic pit-death owner twice, requires exactly one life lost and replacement object/runtime owners on each real reload, and checks the current typed roster, CPU leader order, native P2 and camera width/focus after assembly. Nonempty outgoing live history must retire. No position, gameplay counter, checkpoint, destination or callback state is supplied to rescue the scenario.

After each title/fade/fresh-assembly release, the complete registered world is captured, advanced for 45 neutral logical ticks, restored immediately and replayed twice. Each forward tick checks P1 survival, unchanged lives and actual configured owners. Intrinsic intro control remains native-owned; this is not a forced unlock or a raw restore across the load. Physical pit traversal, physical post capture/respawn, completion edges and later mechanic lifetimes remain separate.

One coherent focused invocation qualified all eight acts: command session54147 on runtime `e57236d519a861c9fbc43ba867230793dbd6fb0d` plus this commit's nine test-only deltas, 1120 tests / 0 failures / 0 errors / 0 skips (each act 140/0/0/0), actual terminal exit0 at 13:42:47 BST (12:42:47 UTC), Maven 3m05s. Exact selection: `TestS3kAiz2EntryMatrix`, `TestS3kHcz2EntryMatrix`, `TestS3kMgz1EntryMatrix`, `TestS3kMgz2EntryMatrix`, `TestS3kCnz1EntryMatrix`, `TestS3kCnz2EntryMatrix`, `TestS3kIcz1EntryMatrix`, `TestS3kIcz2EntryMatrix`, each restricted with `#actualDeathReloadPreservesTheSupportedProductAndReplaysEachIncomingWorldTwice` in the comma-separated `-Dtest` selector. Command prefix: `env -u DISPLAY -u WAYLAND_DISPLAY ALSOFT_DRIVERS=null python3 tools/testing/maven_queue.py --lean -Dmse=off -Dopenggf.headless.gl=surfaceless-egl`; original absolute S1/S2/S3K ROM properties were supplied, followed by `test`. Entry rows were not rerun merely to repeat their unchanged evidence. This is finite lifecycle qualification, not complete act, native-pixel, strict-trace or arbitrary roster certification; combined smoke/integration/push remain lead-owned.

## Entry replay input correction — 2026-10-17

`CanonicalEntryMatrixSupport.advanceEntry(fixture, row, frames, right)` passed its `right` flag as the second argument of `HeadlessTestFixture.stepFrame(up, down, left, right, jump)` in every committed revision from the helper's introduction in `a54c1a8ae` through `0197c5a5a`. The `#normalEntryAppliesTheProductionPresetAndEveryDeclaredParticipantThenReplaysTwice` runs recorded above on those sources therefore held **Down**, not Right, in each 45-frame capture/replay window, so a grounded P1 ducked in place instead of moving. Request 83519's uncommitted initial candidate cannot be inspected here; treat its replay input as unverified rather than as Right. Those records keep their original commands, sources and counts and remain evidence within that Down-held scope: actual start table, owners, survival, unchanged lives and full-world restore/replay equality. They did not exercise held-Right movement, the camera scroll it causes or the object placement that scroll admits. The restart products' post-release windows were already neutral and are not affected.

The helper now passes the flag as `right`. [`TestS3kCanonicalEntryRightInput`](../../../../src/test/java/com/openggf/tests/TestS3kCanonicalEntryRightInput.java) drives the same helper on native 320 solo Sonic in CNZ2, whose start is grounded on flat floor, and checks the production joypad path on each of 45 frames (Right held; Up, Down and Left absent; not crouching). It then requires P1 still grounded with `ground_vel` 45 × `$C` (`Sonic_Move` adds `Acceleration` for `button_right` in `Ctrl_1_held_logical`) and forward movement.

Corrected qualification, all on `0197c5a5a` plus this commit's test-only deltas (helper SHA-1 `49e31e0026db`), command prefix `env -u DISPLAY -u WAYLAND_DISPLAY ALSOFT_DRIVERS=null python3 <main-workspace>/tools/testing/maven_queue.py --lean -Dmse=off -Dopenggf.headless.gl=surfaceless-egl`, original absolute S1/S2/S3K ROM properties, then `test`:

- Eight-act entry selection: `-Dtest` lists `TestS3kAiz2EntryMatrix`, `TestS3kHcz2EntryMatrix`, `TestS3kMgz1EntryMatrix`, `TestS3kMgz2EntryMatrix`, `TestS3kCnz1EntryMatrix`, `TestS3kCnz2EntryMatrix`, `TestS3kIcz1EntryMatrix` and `TestS3kIcz2EntryMatrix`, each restricted with `#normalEntryAppliesTheProductionPresetAndEveryDeclaredParticipantThenReplaysTwice`, plus the first version of the input test. It finished at 02:02:24 UTC after a 193 s queue wait and 1m46s of Maven: 1121 tests / 1 failure / 0 errors / 0 skips. Every act passed 140/0/0/0 with held Right. The one failure was the input test's own premise. It first used MGZ1, whose Sonic start (ROM `$C0,$F00`) is airborne, so `ground_vel` stays zero while air control raises `x_vel` by 24 each frame. The test was moved to CNZ2; the helper was not changed.
- Revised input test with the helper restored to its `0197c5a5a` bytes: fails at Right frame 0 (`isRightPressed` false), 02:04:26–02:05:01 UTC, 1 test / 1 failure / 0 errors / 0 skips.
- Revised input test with the fix: 02:05:15–02:05:44 UTC, 1 test / 0 failures / 0 errors / 0 skips.

Death/reload products, combined smoke and integration were not rerun here. This requalifies the held-Right entry floor only; it is not act certification.


## Retained HCZ1-to-HCZ2 carrier boundary — 2026-10-17

`TestSonic3kHCZEvents` now binds incoming X-lock ownership to both current and
target bounds and checks each carrier's captured `$3A` target after camera motion.
Actual manager/player/camera restoration twice replays both carriers through P1
release and native size-child ownership; manager recreation and the schema guard
also check distinct per-player target words. These local fixtures pass within
worker focused1591/0/0/4; named guards113/0/0/0 pass on `b9c1c8b3d`, including
Root prerequisite `534a69e74`. They add no fresh-entry matrix products.

The [audit](../../audits/trace/2026-10-14-s3k-monkey-dude-sst.md#final-single-invocation-strict-qualification)
records three assertion-red qualifiers, returned-HCZ first reported non-camera
physics7134 and absent owned exit, the separate load7126 boundary, and HCZ slice
4353 spans first9482 `air` without matched-baseline attribution. Native-only 320
Sonic+Tails images are inspected; the engine GLFW pixel oracle is blocked at init.
Cold traversal, other products, arena completion and cross-load rewind policy
retain their existing obligations; no general HCZ2 certification.


Followup after866 (2026-10-17): the independent load/title owner is qualified narrowly by old-red/green, focused134, guards131 and a canonical prefix closing HCZ1-entry row7126. The distinct alternate retains its one26179 ring span. This adds no HCZ2 cold/fresh/arena or cross-load matrix product. Pre-fix dc338/866 full-slice comparison has identical windows but mixed span deltas (4699/4353);3738 is not a matched baseline. New-source full slice and returned HCZ11 remain unqualified. [Exact evidence](../../audits/trace/2026-10-14-s3k-monkey-dude-sst.md#bounded-followup-qualification-and-limits).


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


HCZ7134 test-only decision (2026-10-17, base3896): independent one-tick coupled
CPU/movement/wall/integration and no-nudge control pass in focused86494
(7/0F/0E/0S total). Generic ordering is supported; actual7134 branch/probe/terrain
is still unknown. Equal final X can conceal different velocity/Push results.
No new route, matrix product or runtime qualification. [Exact evidence and
missing live fields](../../audits/trace/2026-10-14-s3k-monkey-dude-sst.md#hcz7134-coupled-cpu-and-ground-wall-decision--2026-10-17).


R6 live witness (2026-10-17, Root86171 composition): one canonical prefix through
7135 observes correct CPU nudge/acceleration/projection but missing wall response
at7134. Engine final0176.F800/vx-ground0270/noPush vs native0175.F800/0170-0/Push.
BG collision is active; selected distance, translated BG terrain and native layer
comparison are still missing. Prefix217 errors/7136 rows is a partial window,
not improvement versus full R4 or a matrix certification. No runtime change or
new independent slice/GLFW qualification. [Fields/clocks and seam limit](../../audits/trace/2026-10-14-s3k-monkey-dude-sst.md#r6-actual-hcz7134-cpu-and-wall-input-witness--2026-10-17).


R7 selected BG attempt (2026-10-17): actual7133 projected wall selects BG+18,
empty tile0, provider0200/0500, translatedFF7D/0338. The single invocation67242
fails an observer shared-probe count assertion after7133 (1/1F/0E/0S), so actual
7134 selected distance/terrain remains unobserved. Partial206 errors over7134
reference rows matches R6's same earlier window; no matrix/route certification.
Native P2 layer/raw BG state fields are absent; inferred native diffs are kept
separate. No retry or runtime edit. [Evidence and excluded stale vertical pool](../../audits/trace/2026-10-14-s3k-monkey-dude-sst.md#r7-native-inventory-and-partial-selected-bg-witness--2026-10-17).


R8 corrected observer (2026-10-17, production86171 unchanged): original prefix
44688 reaches7135 with the same217 comparator errors/7136 reference rows and
first7134sidekick_x0175/0176. Observation assertions pass1/0F/0E/0S. Actual7134
FG/BG/combined+31 selects BG, transformed0180/0838→FF80/0338, provider0200/0500,
empty BG descriptor0/no flips/primary-secondary collision0. Exactly one lexical
wall-owner call per observed tick; floor/clamp calls pass unchanged. Native P2
layer/selected terrain remains missing; no wrapping fault or production fix
established. No new route/matrix/GLFW qualification. R7's partial assertion red
is preserved. [Full selected metrics, passivity and native gaps](../../audits/trace/2026-10-14-s3k-monkey-dude-sst.md#r8-lexical-wall-owner-observer-and-actual7134-bg-result--2026-10-17).


R9 source inventory (2026-10-17,32a): retained native7134 BG-1 now qualifies
layers0E/0F/provider0200/0500. Source resolves FF907F94 to current HCZ shared
16×16 ROM bytes and adjacent703E0179 to retained HCZ1 128×128 table tail.
One cold-HCZ2 regression32483 is1/0F/1E/0S at missing block224 before lookup
assertions; it is not an active-transition old-red. No runtime/API fix, retry,
new engine trace, rewind/matrix/route qualification or native execution here.
Internal address lookup plus resident-table/capture design handed back to Root.
[Exact source and limits](../../audits/trace/2026-10-14-s3k-monkey-dude-sst.md#r9-native-word-layout-byte-provenance-and-resident-table-boundary--2026-10-17).


### R10 encoded collision and resident asset ownership — 2026-10-17

Actual HCZ1→HCZ2 production job/request/build/commit now preserves unwritten
128×128 destination bytes and encoded layout row addressing. Current live16×16
bytes select A216 at FF80/0338; retained prior-act0179 selects the adjacent cell.
Positive MOVEA.W aliases read the current constructor ROM's immutable bounded
prefix, with source-derived zero/nonzero controls; unknown regions still fail.
No public API expansion, observation hydration, zone or row fit.

Independent transition old-red21043→green6557; ROM owner old-red53171→final3897
7/0F/0E/0S. Every snapshot key matches after two forced whole-world recreations,
live definition/map mutations, scene swap and forward replay. Captures start
after the intentional cross-load history reset; no retired timeline is revived.

Original prefix49095: actual7133 FG18/BG2/combined2;7134 FG31/BG-1/combined-1,
P20175.F800/vx0170/g0/pushing matches native. Through7135, HCZ7136/14208 rows
has206 errors (11camera physics/195animation), lag53 and no non-camera physics
mismatch. Observer pass is not full parity. Full returned-HCZ, independent slice,
alternate, viewport/roster/cold/PAL/auxiliary breadth and GLFW remain open.
[Exact command, hashes, inherited failures and all compared windows](../../audits/trace/2026-10-14-s3k-monkey-dude-sst.md#r10-encoded-collision-words-resident-destinations-and-rom-aliases--2026-10-17).


### R11 HCZBlock Full2 visibility and whole-world replay — 2026-10-17

On152d07 composition, only HCZBlock's existing offscreen bypass capability
changes to match loc1F3CA→SolidObjectFull2. Both the Player2 render gate and the
object loc1DF88 gate are absent from that native path. Independent actual HCZ2
object controls use visible/visible, visible/offscreen and offscreen/offscreen
participants; corrected genuine old-red85345 fails only the last two. New four
cases pass within41923's157 focused checks (mandatoryS3K4 included), including
two forced whole-world recreations and complete registered-key forward replay.
Affected source/authority/rewind guards22063 pass118 without skips.

Final original prefix7687 consumes7809/14208 HCZ rows,206 errors=11camera physics+
195animation, lag53, warnings/bootstrap0. Native7807/7808 P2 endpoints now match;
no non-camera physics mismatch through7808. Earlier complete gameplay windows
0/2/4/6/8/9 remain zero errors. First remaining all-group error3475 companion
animation17/1C; later non-camera frontier not observed. The once final observer
contains only post-row reads and is removed after facts are durable. No full
act/returned exit/slice/alternate/GLFW/viewport/roster/native presentation
certification; Root owns remaining route and delivery validation.
[Source, controls, clocks, commands and exact window comparison](../../audits/trace/2026-10-14-s3k-monkey-dude-sst.md#r11-hczblock-full2-visibility-owner-closes7807-through7808--2026-10-17).


### R12 actual composed full-window frontier and slice cause — 2026-10-17

No production/test edit onbef8; R11 code/test bytes retained. Once existing full
canonical17194 completes all14208 returnedHCZ rows with125612 field errors
(107498physics/18114animation),lag59,warn/bootstrap0. First non-camera now8329
y_speed0000/-0680; pre-R11 same-window133258 started7807sidekick_y. Earlier six
gameplay windows remain complete zero-error. The giant_ring exit is still absent,
so no onward segment/playable exit or act certification. Four suppressed unmatched
hardware completions are not attributed to a new timing owner.

Separate original82EA slice prefix68487 reaches10835, strict1/1F/0E/0S and104
spans/10773 compared rows.10833camera copy019A (native0199) makes the real render
edge negative instead of inclusive0; valid cached false correctly yields counter1
on10834, then resets10835 after visibility returns. Fresh-entry delay is disabled.
No CPU/cache/width fix. Selected camera P1/history/latch inputs were not captured;
actual native aux lacks those selected-history/scroll fields. Observer's
PRE_MAIN_LOOP label corrected to loop tail. Independent disconfirming test design
is handed back, not run; all temporary observers removed before canonical.
Full independent-slice delta attribution, later8329 owner/exit, other BK2/GLFW/
viewport/roster/native presentation breadth remain open. Root owns delivery.
[Exact source, clocks, comparison windows and limits](../../audits/trace/2026-10-14-s3k-monkey-dude-sst.md#r12-slice-cached-visibility-consequence-and-full-composed-canonical--2026-10-17).

### R14 slice camera history input limit — 2026-10-17

On unchanged0cd178d8f production, sole original82EA prefix63258 compares10773
rows through10835 with104=92physics+12animation spans, strict1/1F/0E/0S, first
9482air1/0. Four actual camera-entry samples prove delay2→1→0 selects0226 then
023A; at10833currentP10231.CD00 differs from latesthistory023A. Correct native
camera arithmetic for these engine inputs yields019A. No Camera/CPU/counter fix
or independent old-red is supported. Native final poses/index/copies do not
supply matching selected history, H_scroll, forced/latch or camera-entry P1.
No new native/fullslice/canonical/alternate/8329/GLFW/broad or matrix breadth
qualification. Temporary observer removed; R12's returned8329/absent exit and
mixed whole-slice vector limits remain. Root owns missing native-plan review.
[Actual source pins, fixture identity, clocks and passivity](../../audits/trace/2026-10-14-s3k-monkey-dude-sst.md#r14-slice-camera-entry-history-inputs-no-camera-or-cpu-repair--2026-10-17).

### R15 original native selected camera input observed — 2026-10-17

One original82EA native power-on pass46154,0..38005, observes raw10831..35.
All four10832..35 endpoint controls,60 ordered/passive callbacks and immediate
pre/post identity guards pass. Actual10833 RecordPos0239.E0 writesFFE548;
delay0100 selects0239 ->camera0199. R14 engine latest023A ->019A uses the same
correct rule. Native prior selected0225 vs engine0226 shows producer divergence
already before this camera consequence. Exact earlier engine P1 writer remains
unknown; no Camera/CPU or unobserved late-object repair is justified.
No new engine replay/focused pass, matrix product, full route/exit, alternate,
GLFW or native visual acceptance. Existing strict slice/8329/exit limits remain.
[Exact original inputs, byte pins, CPU/publication phases and disconfirming proposal](../../audits/trace/2026-10-14-s3k-monkey-dude-sst.md#r15-original-native-camerahistory-input-plan--2026-10-17).


## R18 spinning-column owner witness (2026-10-17)

On Rootf196, one unchanged original AD40 boot prefix10733 reaches row8720
inclusive. Actual8717 column slot11/P2 binding is intact, cached visibility
valid/false, private rider active/prior-standing true, yet the column selects
hold. Native AUX binds the same code326B6/sub2/interactB32E/SST11 and publishes
Air/control release at8717. The exact engine checkpoint retains player OnObj but
leaves its private rider standing flag false; next8718 existing release clears
OnObj/control without Air. See the [R18 audit](../../audits/trace/2026-10-14-s3k-monkey-dude-sst.md#r18-hcz8717-column-cached-visibility-owner-witness--2026-10-17).
Strict prefix remains red:213=15physics+198animation/8721 rows, first non-camera
8717 sidekick_air1/0, lag59/0warnings/bootstrap,1/1F0E0S. Earlier six gameplay
windows complete zero. No independent old-red, runtime repair, new native,
whole canonical or viewport/roster qualification. Logs are removed after facts;
this records an owner question and preserves all existing coverage limits.


## R19 independent column release old-red (2026-10-17)

TestHczSpinningColumnCachedRelease uses actual ROM factory/normal allocation,
SST FullSolid landing/capture and the real copied-camera/body visibility
publisher. Focused79315 on R18df2bbf/runtimef196 is **2/1F0E0S**: visible hold/jump
passes; the intended offscreen release/retained-standing recapture assertions
fail. First hidden dispatch holds Airfalse/controlTTT and moves0408→0407 while
OnObj, actual ride binding and native standing bit remain. Twice forced whole-
world recreate/forward comparisons at both before-flip and actual post-dispatch
boundaries pass before native expectations. Correct native release/post-release
replay is **not** proven; the old state is held. The existing standing-bit getter
supports a column-local correction, with no shared/API widening. See the
[R19 source/design/results](../../audits/trace/2026-10-14-s3k-monkey-dude-sst.md#r19-independent-column-cached-release-old-red--2026-10-17).
No runtime fix, new native, trace qualification or broader roster/viewport
coverage; the existing8717 frontier and all earlier qualification limits remain.


## R20 local column release and measured limits (2026-10-17)

On f196+local column owner (d8119e4a), unchanged R19oracle now passes real SST
capture, actual cached release/retained-standing recapture and twice forced
whole-world replay around before-flip and actual release boundaries. Visible
hold/jump and unmanaged clear-held/positive-control controls also pass. Sole
focus62518 is73/0F0E0S, including required S3K loading checks. No shared/API change.
Root-reviewed source then runs one originalAD40 boot prefix93493 through8720;
actual8715..20pose/fractions/velocities/status/control match the retained native
sequence, including8717Airtrue/control0/OnObjtrue. Its JUnit1/0F is **not strict
qualification**: unfinished seg11 aggregate was not captured. No current total/
group/firstNonCamera count or213→current comparison is available. Earlier six
completed gameplay reports/gap remain zero. See [R20 evidence and reporting gap](../../audits/trace/2026-10-14-s3k-monkey-dude-sst.md#r20-local-column-release-owner-and-prefix-reporting-limit--2026-10-17).
No later frontier, full returned-HCZ/exit, independent slice/alternate, new native,
GLFW or wider viewport/roster qualification; dedicated hurt/dead cases remain open.
Stop after handback before any additional execution.


## R21 actual partial report closes R20's count gap (2026-10-17)

One separately authorized reporting-only execution95476 on the same frozen
d811/c35d/6c741 source actually records8721 compared/14208 reference rows,
completefalse: **206=11camera physics+195animation**, firstNonCameraNULL through
8720, lag59/warnbootstrap0. Strict1/1F0E0S is solely0-versus206 after original
prefix cleanup. No diagnostic failure or behavioral variant. Same-window10733
is213=15physics+198animation; only aggregate/group deltas and available recent
identities are proved, not an exhaustive error-array difference. First all-group
3475sidekick_animation_id17/1C remains; six earlier complete windows/gap are zero.
[Exact source/identity/phase/report and counts](../../audits/trace/2026-10-14-s3k-monkey-dude-sst.md#r21-actual-final-prefix-report-qualifies-the-local-column-repair--2026-10-17).
With73focused0skip, real twice-world release/recapture and R20's native-matching
8715..20 endpoints, the local owner is qualified through8720. No later frontier,
full returned-HCZ/exit, independent slice/alternate, new native, exact GLFW or
wider roster/viewport/auxiliary certification. Hurt/dead and multi-owner breadth
remain limited to the recorded source argument. No further execution here.


## R22 composed fullcanonical returned-HCZ window (2026-10-17)

On committed7df991e289b93f92b34e10e79dc4f9900ec67eaa, unchanged maintained
original AD40 fullcase76850 (trace-replay/all3ROM/normalqueue/EGL/singlefork)
finishes1/1F0E0S, no skips. ReturnedHCZ completes all14208 rows:
**11118=10054physics+1064animation**, lag59/0warnings/bootstrap, firstNonCamera
**8775 sidekick_status_byte native000B / engine000A**. Repaired8717 is passed;
no new writer is observed. Earlier complete six gameplay windows remain
all-group zero. Actual13gaps/0failures includes giant_ring77284 and SS6→hcz_3
stage_exit85097: returned-HCZ exit is present, SS parity is not certified.
Seg13 remains partial (5393 reference, exact compared count not emitted),63295
errors/first287y06D4/06DA/recent3208, ownership loss88306 atLEVEL/gen10/zone1/
act1; four suppressed unmatched hardware edges remain. No onward route green.
[Exact source/command, group/window table, recent arrays and timing limits](../../audits/trace/2026-10-14-s3k-monkey-dude-sst.md#r22-composed-full-canonical-reaches8775-status-strict-route-remains-red--2026-10-17).
The available recent5 ring does not permit exhaustive residual-set comparison;
historical49197 total26153 is same-window aggregate evidence only. R21's206
partial and73focused source epochs remain distinct. No independent slice,
alternate, auxiliary/GLFW/native or viewport/roster breadth is newly qualified.
No runtime edit/probe/rerun; next8775 causal scope belongs to Root. Own docs-only
accounting/consumed cleanup follows this single maintained route measurement.


## R25 bounded8775 facing-writer observation (2026-10-17)

On51320/Java7df, sole originalAD40 boot prefix8612 compares8777/14208,
completefalse:207=12physics+195animation, firstNonCamera8775status000B/000A,
lag59/warningsbootstrap0. JUnit1/1F0E0S is the unchanged strict0-versus207
assertion after original cleanup; no observer error/skip/retry. Existing six
complete earlier windows/gap remain zero. Actual setter stack identifies
SidekickCpuController.updatePanic3424, with moveLock0/g0/spinfalse/pinballfalse/
manual0/signedlockfalse. Engine moveLock1→0 is observed across preceding8774,
but its writer and native gate inputs are missing. No CPU/column/facing repair
is justified from the correct current PANIC arithmetic. [Exact source/command,
phases/clocks/stack, report and native limits](../../audits/trace/2026-10-14-s3k-monkey-dude-sst.md#r24r25-actual8775-facing-writer-native-guard-still-missing--2026-10-17).
This does not change R22's full14208/actual exit or certify seg13ownership88306,
slice/alternate/native/GLFW/roster/viewport breadth. Temporary source/classes and
inspected own diagnostics are removed after facts; no runtime change/new run.

## R28 native8775 PANIC guard observation (2026-10-17)

On513781/Java7df/native4fdf, after separately reviewed source and compiler,
one originalAD40 power-on pass observes raw8773..76/input71848..51 only.
Session66263 exits0; all4original endpoint controls,32callback+4endpoint
passivity checks and conditional callback order match. Actual nativeCPU/PANIC
executes, returning13F44→13FBE with move_lock001D on all four frames, idle/
spin/g/signedCtrl2lock0. No facing hook executes. FullVInt00011644..47,
LF8715..18 and callbackCompletedFrame71848..51 are separate from after-core.
P2pose/velocities and column release/recapture endpoints match original CSV/AUX.
[Exact command, reviewed hashes, counts/phases and retained originals](../../audits/trace/2026-10-14-s3k-monkey-dude-sst.md#r26r28-original-native-panic-returns-on-retained-move_lock--2026-10-17).
Historical R25engine moveLock0 at8775 differs upstream of its correct facing
choice. Earlier native timer producer and engine1→0 writer remain missing;
no shared timer/movement/CPU/column repair or independent old-red is proved.
Native observation is not engine trace green; R22full11118/first8775, actualexit,
R25partial207 and separate seg13ownership88306 remain. Originals held for Root
read; no additional run/fixture/runtime change or broader certification.

## R30 actual8774 move-lock writer (2026-10-17)

On24cd/Java7df plus two reviewed passive sources, sole originalAD40 prefix41203
is1/1F0E0S, no skip/observer failure. Actual8777/14208 partial207=12physics+
195animation/lag59/warnbootstrap0/first8775statusB/A; serialized03052 summary
matches R25's bounded report, not a complete error-vector proof. One real setter
at8774 old1/incoming0 is doSlopeRepel reached from modeNormal. PREAirtrue becomes
false by setter time, OnObjtrue; actual Air writer and prior native001D producer
remain unknown. This proves the countdown caller, not a global countdown defect.
[Exact phases/stack/source/command/results and limits](../../audits/trace/2026-10-14-s3k-monkey-dude-sst.md#r29r30-actual-move-lock-writer-reaches-ground-dispatch--2026-10-17).
All10records,8reports/8owners/XML/TXT inspected; source/classes restored/removed,
raw18files retained until Rootread. No repair/oldred/newnative/broader coverage.
R22full11118/exit/R28nativeguard/seg13ownership88306 remain prior epochs.


## R38 to R41 stale-air ride capability and current canonical (2026-10-17)

An independent real bubble/column/visible-CPU inlet establishes genuine final
lock35/34 old-red only after two held-world plus two released-world forced
recreation/forward cycles. Grounded K-1/natural0/old controls pass. Local column
capability a170 (all other Java7df runtime unchanged) plus unchanged testdb5a
passes one exact affected R40focus:76/0F0E0S, mandatory S3K4 included. No generic
CPU/timer/movement change. R41 then runs one original maintained fullcanonical:
returned HCZ complete14208 **6553=5489physics+1064animation**, firstNonCamera11920
sidekick_status_byte0002/0003, lag59/warnbootstrap0. Animation3475 remains.
Earlier six windows zero; actual SS6 entry/hcz_3 return observed, but seg13
ownership still fails88306/actualact1 vs expected2. Its incomplete summary is
byte-identical to R22. Recent5 is not a full error vector; lower11118->6553
cannot certify all fields. [Exact commands/windows/source/results/limits](../../audits/trace/2026-10-14-s3k-monkey-dude-sst.md#r41-original-canonical-advances-to11920-strict-route-remains-red--2026-10-17).
No current native/independent-BK2/caller-producer/general-route certificate;
strict residuals and later ownership remain. Originals retained for Root read;
no additional run, source variant, commit or delivery action in R41.

R42 Root DIRECTread accepts all20current originals. Comparator warn0 remains
separate from actual runtime468SMPSshadow+2FAST+1markRemembered warnings. Local
preservation/cleanup does not change this coverage or prove the11920 writer.


### R47 original canonical timeout-status measurement — 2026-10-17

After independent S2/S3K timeout old-red->R46focused156green, one unchanged
original AD40 fullcanonical35289 on d712+CPU8930 measures **complete returned
HCZ14208, TOTAL6511=5447physics+1064animation**, firstNonCamera13322status09/01
(lag59/warnbootstrap0), advancing historical R41first11920. Earlier animation
3475 and strict residual remain; recent5 is not full-vector/no-regression proof.
Six earlier complete windows stayzero. Actual giant_ring/SS6+return semantic
assertions pass, but segment13 remains incomplete with ownership88306/gen10/
matching normalized act and4suppressed hardware identities, so no fullroute certificate.
All original reports retained for RootDIRECTread; no runtime probe/native or
actual11920 caller proof. [R47 exact result/limits](../../audits/trace/2026-10-14-s3k-monkey-dude-sst.md#r47-original-canonical-firstnoncamera13322-strict-red--2026-10-17).


### R50 bounded unload-writer observation (2026-10-18 accounting)

On04ed+reviewed temporary APS9a76/testd66f, sole originalAD40 prefix83339
finishes22:55:30UTC2026-10-17, **1/1F0E0S**: only strict0/256 after cleanup.
Current partial13324/reference14208/completefalse has16physics+240animation,
firstNonCamera13322status09/01, lag59/warnbootstrap0. Ten bounded records and
38-field known-projection checks pass; actual13322 caller is hand-launcher
releaseWithoutLaunch499→onUnload512→ordinary manager range unload3427. At the
clear, actual latched and ride references still identify the same launcher.
NativeSST30 and engineinteract29 remain distinct; no allocator attribution.
This is a local writer witness, not an independent old-red/fix, full-vector
comparison or fullroute certificate. Actual11920/native29/8774/segment13 gaps
remain independent. All18 originals104865B accepted by Root DIRECTread; normal
accounting restores exact838c/deletes only inventoried diagnostic classes and
consumes accepted reports. No new JVM. [Source, clocks and limits](../../audits/trace/2026-10-14-s3k-monkey-dude-sst.md#r49r50-observed-hand-launcher-unload-onobj-writer--2026-10-17).


### R56–R63 independent moving-wall/shake rewind obligation — 2026-10-18

Real HCZ2 component inlet and continuous ordinary frames produce distinct saved
shake AND registered wall integer-X/offset values. Independent bbde originally
fails both joint cases (R56 12/2F0E0S); after HCZ producer/recreated-wall ownership
R58's151/1F retains only two active forward presentation comparisons. Accepted
R60 raw splash-state witness supports the internal supplementary owner. R62's
sole exact13-class normal lifecycle88571 on HEADdad+sevencombineda301 passes
**142/0F0E0S**, including both moving/stationary immediate full-registry and
twice same-input forward full-registry contracts. No key/oracle is dropped.
[Commands, owners, red/partial/green evidence and limits](../../audits/trace/2026-10-14-s3k-monkey-dude-sst.md#r53r63-joint-hcz-restore-owners-independent-red-to-bounded-green--2026-10-18).
This qualifies these independent component branches, not a route frontier,
actual R52 caller or the unexecuted dedicated supplementary surface-resource/
replacement-controller/missing-participant branches. Hand907443's prior restore prerequisite failure remains its historical epoch;
R64/R66 below separately qualify the unchanged final native retention oracle.
Existing canonical13322/6511, slice/alternate breadth and seg13ownership88306
are not requalified by the component pass. Root owns composed guards/delivery.


### R64–R68 ordinary hand retirement retention — 2026-10-18

Unchanged real ROM/factory/SST/SolidObjectTop/visible-CPU-warm/range-unload test907443
reaches every native final oracle after two before-birth and two held forced-world
recreation/forward/full-key controls. Genuine R64 **19/1F0E0S**, eight final native
control/status leaves, becomes R66 **149/0F0E0S / ten classes** on sole Hand817c
plus restore owners a301. All legacy extension unload, omitted-extension,
role-promotion, jump and visible-launch controls remain exact/green.
[Native deletion owner, command, epochs and limits](../../audits/trace/2026-10-14-s3k-monkey-dude-sst.md#r64r68-native-hand-retirement-independent-old-red-to-bounded-green--2026-10-18).
This qualifies local native-player preservation on ordinary object retirement,
not the following freed-SST CPU marker, final post-delete ride reference/rewind,
R52 actual caller, canonical13322 closure or independent ownership88306. New a9df
resource/missing-participant cases remain uncompiled/excluded at preservation.

The historical manifest act2 is one-based and matches engine act1. The
reported generation10 ownership loss does not identify a load caller/cause.
Later child R69 reports251 total (11 physics/240 animation), but remains red;
this composition adds no fresh Root route or native certificate.



### R68/R69 supplementary resource and registry boundaries — 2026-10-18

Exact unchanged a9df has four passing cases inside R68's sole six-class
**74/0F0E0S** lifecycle. Natural LBZ surface production and actual public art
rebuild replace same-player controllers; all-session immediate restore and twice
same-input forward equality include the supplied renderer binding. Separate
owner-only cases prove genuine missing-key defaults with nondefault ordinary
dust preserved and refusal after public P1/P2 removal before partial apply.
[Actual command, assertions, warnings and scope](../../audits/trace/2026-10-14-s3k-monkey-dude-sst.md#r68r69-fixed-dust-resource-and-registry-boundary-coverage--2026-10-18).
Cross-session/player-recreation/cache-pixel, simultaneous active-surface/spindash,
missing-controller, uncaptured-live and active-water-missing-key branches remain
open. This is component coverage, not R52 caller, canonical13322, following
freed-SST CPU marker or independent ownership88306 parity. R62's joint142 and
R66's hand149 retain their distinct observed epochs; no new result at docs SHA.


### Fixed countdown raw-animation ownership R77–R80 — 2026-10-18

Independent HCZ2 public real-ROM component old-red R77 (3T2F0E0S) reaches natural
underflow and active predeath but retains rawBlank1C instead of nativeDrown17/
following Tails map00 instead of9C; ordinary NEW-air-decrement Blank control
passes. Owner-local manager505/testb7 source fixes publication at native fixed
pass priority, with original3case bodies unchanged and one public P1 companion
using its own ROM scripts. R79 exact12class lifecycle116/0F0E0S includes all4
component cases, P1 eight phase oracles, both Loading identities and required
S3K4 plus protection/timer/RNG control. Root DIRECT accepted all24 originals.
[Source, command epoch and limits](../../audits/trace/2026-10-14-s3k-monkey-dude-sst.md#r77r80-fixed-countdown-owns-raw-drowning-animation--2026-10-18).
This qualifies those component/consumer paths only: native-at-PC/canonical3475
caller, fullroute, simultaneous untested branches and new rewind scope remain
unqualified. Prior full canonical251/first animation3475 and ownership88306 are
historical until the separately authorized R80 original run actually completes.
No snapshot/API/cadence/CPU/animation pipeline or fixture change.


## Native ship escape component — 2026-10-20

Obj_RobotnikShip2Wait retains subtype/mapping frame 5. READY compares unsigned
word Y with (Camera_Y + $40).w before decrementing Y; equality/below starts
escape without clamping position, and the decrement preserves the fractional
word. ESCAPE moves first, subtracts one from the word timer and deletes only
when the signed result is negative: a $100 timer permits 257 movement dispatches.

The local correction has nine cases in
[TestHczEndBossRobotnikShip](../../../../src/test/java/com/openggf/game/sonic3k/objects/bosses/TestHczEndBossRobotnikShip.java):
wrapped camera/unsigned Y, fractions, full countdown, signed-word wrap and two
repeated capture/recreation/forward vectors. All nine pass, as do existing
bucket (3), boss (5) and graph (2) controls. These are declared component-state
fixtures with a real isolated manager, not a naturally entered arena.

Qualification: local HEAD691de5183, uncommitted fullsrc+pom fingerprint
f5aee9ac65e0ffca4fbea2e02c2f2f357e839001cf5ab01e8cd385478e8d045e.
Candidate-2 is historically85T/1F/2E/0S; all19HCZ and61existing S3K controls pass.
The other three issues are new DEZ/ICZ fixture premises, corrected separately.
See the [composition plan](../../plans/2026-10-13-s3k-playable-completion.md#native-ship-and-dez-launcher-art--2026-10-20).

The later inline-head scalar qualification below supersedes that animation gap.
Actual head allocation/parent link, flame, independent lifetime after boss
removal and Knuckles art remain separate. No native trace mismatch, physical
queue, route or whole escape lifetime is attributed by these component checks.


## Inline Eggman head state — 2026-10-20

The existing inline visual now keeps native INIT/MAIN/END state, raw cursor,
byte timer and stored mapping. INIT does not animate. The first MAIN underflows
timer0, writes frame1 and reloads5; later raw frames last six MAIN dispatches.
Raw state advances before hurt overwrites mapping with2. Clearing hurt leaves
that mapping until the next raw write. Defeat writes3 and latches END.

Seven added literal-native cases cover these boundaries, including twice-repeated
capture/recreation forward vectors for running hurt state and frozen END.
All16 ship cases plus bucket3/boss5/graph2 pass in the local candidate-4 run,
alongside two existing EggRobo fighter checks and one distinct ICZ observation:
29T/0F/0E/0S, Maven1m16s, printed queue0s. Fullsrc+pom fingerprint
71b28bf073867504d903ca0fe0fabba1cb32f33874c5500618a3dd5276c8e947.
Root read the actual source and all originals; a fresh independent source review
found no material issue. The exact command is in the
[composition plan](../../plans/2026-10-13-s3k-playable-completion.md#inline-head-qualification-and-short-icz-approach-question--2026-10-20).

This qualifies captured scalar behavior in the existing folded renderer. Actual
allocated-head dispatch, exact parent3 linkage, allocation failure, independent
head/ship lifetime, flame, Knuckles art/delay, complete world/route and native
pixel/physical publication remain unqualified. No screenshot was captured.


## Managed Robotnik ship, head and flame — 2026-10-20

The later correction replaces the folded head visual with independent managed
Ship/Head/Flame objects. Captured references identify the actual creator; pure
recreation shells neither search for nearby bosses nor spawn substitutes.
Ship INIT allocates Head once; READY allocates Flame once. A full later-slot
pool leaves the child absent without retry. Head has its own INIT/MAIN/END raw
animation and mapping. Flame INIT does not draw; MAIN uses supplied VInt parity
and word ship velocity.

This supersedes the earlier immediate-deletion wording: ESCAPE underflow selects
pending deletion after movement and still draws that pass. The next Ship
dispatch deletes. Head/Flame follow their separate parent-delete boundaries.
Native drawing is not suppressed by control bit6.

Candidate-7 passes227T/0F/0E/0S across26 classes at fullsrc+pom
242087bf240661d9d39019a16d205681ab26e36077d6baf147df6ebe7e7e2c3f.
The HCZ subset is Ship10/Head12/Flame6/bucket3/graph4/boss5:40 cases. Coverage
includes allocation failure, identical-coordinate families with exact links,
flips/art priority, managed dispatch/draw order, two recreate/forward cycles
and the pending-delete tail after boss retirement. Graph entry uses declared
defeat/flee component inlets and the real onFleeComplete callback; it does not
prove a natural fight, health/timer path or complete route.

Root read all original reports, case identities and streams; no skips or issues.
The [composition record](../../plans/2026-10-13-s3k-playable-completion.md#managed-hcz-graph-world-clear-and-icz-landing--2026-10-20)
has the exact command and compiler-only fixture correction. Knuckles-specific
head art/script submission, ship-owned subtype4 explosion and full boss/results
flow remain separate. No native pixels, physical display-list production or
trace cause is certified.


## Knuckles head art and Ship-owned explosions — 2026-10-20

Head INIT now selects EggRobo from actual session P1 CharacterKey.KNUCKLES,
independently of the configured default, sidekick and update argument. It
submits the existing global KosM job once, retains selection through rewind,
and reads the native $0F raw script. The HCZ2 four-frame sheet references the
actual32 resident Patterns at tile$52E; completed module work is distinct from
VInt DMA presentation. No new allocation/rebind path or Head-owned claim exists.

Ship MAIN now attempts one actual subtype4 explosion controller on defeat.
It follows exact Ship identity, emits immediately and every third entry, and
keeps the native signed-negative$80 lifetime. Failed effect allocation consumes
neither shared RNG nor SFX. Successful allocation uses low/high16 word-wrapped
offsets; the explosion child's first own dispatch owns SFX. Parent bit5 or absent
code selects a deferred controller delete before position refresh/emission.
HCZ root's nonnative fixed-centre subtype0 surrogate is removed.

Candidate-8 at fullsrc+pom
a7daed03f95a177aa0a6489764e581b7eee69ae84875033c575f2d6dbb39cf5a
has158T/1F/0E/0S: all8 art cases and10 explosion cases pass, including two
recreated exact-family/shared-RNG forward cycles, resident identity, real archive
publication and pending/presented replay. The sole failure is an older graph
test: it removes the new intervening controller, then assumes allocating after
Head must return Flame. Root changes only the allocation probe to start at
Flame's actual predecessor. Candidate-9, source
b7f77975f032b507f0b5471ff44d3a41f1b2eab365a2024cc12984d8a4e68337,
passes all4 graph cases. No runtime was changed between those runs.

Both source changes received independent no-material-finding review. Root read
all original reports and skips; exact commands/epochs are in the
[composition plan](../../plans/2026-10-13-s3k-playable-completion.md#knuckles-head-ship-explosions-and-physical-icz-contact--2026-10-20).
This supersedes the two component gaps above. Existing global enqueue partial
failure, native timings/pixels, retained boss/results/geyser terminal ownership,
natural fight and whole route remain outside these bounded passes.

## Retained terminal candidate and open world failures — 2026-10-20

The source candidate retains the hidden root through capsule/results wait,
owns the current min-X/flag poll/control/music restoration, allocates capsule
and geysers first-free, and selects root deletion for its next own dispatch.
The capsule no longer substitutes for that root. Six new component cases pass,
including actual P1 Knuckles selection, both music branches and allocation
failure. The existing four Ship-family graph cases also pass; the independent
family-tail fixture now explicitly removes the retained root and names that inlet.

The three new complete-world cases fail in candidate10: immediate restore has
null-versus-initialized parallax handler state; one results slot order loses the
new geyser; the other restores a dynamic owner at slot4 instead of15.
The overall result is239T/3F/0E/0S. These failures are under source investigation;
source-review NMF and passing component cases do not replace those world proofs.
No retained terminal rewind, natural fight, native-pixel/timing or route closure
is claimed. See the [composition record](../../plans/2026-10-13-s3k-playable-completion.md#jet-dispatch-lower-platform-excursion-and-terminal-world-failures--2026-10-20).

## Terminal full-world forward replay — 2026-10-20

Candidate13 passes all9 terminal ownership cases, including the3 previously
failing complete-world cases, plus the4 Ship-family graph controls. The declared
final-FLEE/hidden-WAIT and genuine results-publication/pending-delete boundaries
restore fresh actors and forward twice, including both relative slot orders.

Candidate11 had already passed immediate restoration; its remaining slot and
workqueue differences appeared after forward execution. The retained diagnostic
identified dynamicId27 as HczEndBossGeyserCutscene in the second results order.
Those findings supersede the earlier immediate-slot-restore description.
ObjectManager resync discarded placed owners while leaving their native SST
reservations occupied. It now retires each outgoing placed slot and only its
unconsumed child reservations before clearing the placed map. Live dynamic
children, IDs, order and consumed reservations remain intact. Three new lifecycle
cases and the unchanged full-world terminal comparisons pass; no slot seeding
or world-comparison filter was added.

Candidate11 separately passes14 parallax and shared scroll/SlotPlane/CNZ
controls for restoration before native initialization and current-owner binding.
Candidate12 stopped at test compilation and supplied no test result. Candidate13
overall is240T/1F/0E/0S because of a separate synthetic solid fixture. These
terminal checks retain declared FLEE/results/STATE_EXIT component inlets; they
do not prove a natural eight-hit fight, native resource causality, native pixels,
the old strict trace's four axes or complete HCZ route closure.


## Snake-block respawn lifecycle — 2026-10-22

Root base `f0047378d9c326829aeaf38ffab59a2b70973769` plus this correction
uses the existing respawnable-offscreen operation at the unchanged saved-base
range predicate, and declares that predicate authoritative instead of applying a
second manager animated-X gate. Pinned skdisasm
`8b2cf3c4178f2382f844da67798de4befc50c5e0`, `HCZSnakeBlocks_Main` /
`HCZSnakeBlocks_DeleteAndClearRespawn` (`sonic3k.asm:50949–50964`), reads saved
baseX then clears placement bit7 before deletion. Motion, collision order, range
arithmetic, slot policy and public APIs are unchanged.

The real snake/S3K manager regression enables permanent destruction and isolates
a320×224 camera. Base2848/flags1/subD8 at camera2600 has admitted base-distance
0280 but animated-distance0300; the prior generic gate incorrectly removed it.
A separate old-source counterexample latched permanent destruction after actual
coarse culling. The final case checks allocator release, clear latch, fresh
camera-return instances and two restores of the post-cull manager boundary.
Coordinate replay occurs during corner wait and has limited moving-phase
discrimination; this is component lifecycle coverage, not whole-world rewind.

The final runtime passes **92T/0F/0E/0S** across eight affected classes, including
motion/permanent-destruction controls and required S3K loading/bootstrap checks;
its fresh owning structural guard passes **33T/0F/0E/0S** without ratchet changes.
After test-only viewport isolation, all17 owning manager cases pass separately.
No unchanged broader coverage or production chain is repeated for that fixture.

The unchanged campaign completes HCZ2 segment13 with37930 aggregate errors.
Its first non-camera mismatch moves from287 Y06D4/06DA to442 P2 horizontal
speed01C7/−0100; P1's entire emitted comparison matches at442. The original
HCZ ownership stops are absent and the walk reaches SS7 results at97208, where
it remains red. The nearby output includes the middle five snake blocks, without
a native/engine instance or slot alias proof. Contact/writer cause, native
pixels/timing, full-route and remaining lifecycle products stay open.
The [dated plan](../../plans/2026-10-13-s3k-playable-completion.md#root-hcz2-snake-coarse-cull-respawn-correction--2026-10-22)
preserves commands, original counterexamples, the rejected partial correction and
actual terminal comparisons. This is focused validation, not smoke certification.

## Cutscene floor contacts — 2026-10-22

The [narrow native audit](../../audits/2026-10-07-s3k-parity-gap-verification.md#narrow-native-object-fidelity-follow-up--2026-10-22)
records `loc_620AA` / `loc_620D8`, native stock contact positions and the exact
first/second-contact contract. `TestHcz2CutsceneFloorContacts` drives actual
`update()` through injected terrain, including optional background translation,
negative/zero/positive/missing floor distances, the post-gravity signed gate,
word overflow and both contacts. Fresh-instance restore replays the 42-pass
window across both contacts. This is an independent cutscene component gate;
actual button/bridge effects, whole-scene pixels and the existing route,
preset/donor/roster obligations remain inherited gaps.

## Object pipeline optimization — 2026-10-22

HCZ column selection retains native lifetime/replacement and rewind ownership while
removing repeated query/order work. See the [performance evidence](../../audits/performance/2026-10-22-object-pipeline-performance.md)
for exact focused commands, results and structural counts. This local component
change adds no cold-route, donor/roster, viewport, native-picture or lifecycle
product beyond the obligations already recorded above.


## Shared hand-launcher phase correction — 2026-10-25

The [HCZ1 repair record](s3k-hcz1-sonic.md#launcher-and-chopper-continuity-repairs--2026-10-25)
changes the shared hand launcher to resolve solid contact after motion and retain
prior-pass per-player standing for grab/release and rewind. The current
`TestS3kHcz2TwistingLoopRegression` passes without skips in the87-case focused
selection on base`61be1910` plus those object edits. This is one affected HCZ2
regression, not a new HCZ2 route/width/donor/team/lifecycle or native-pixel claim.
The continuous chain still has an inherited shared player-dispatch frontier;
its later HCZ2 death is not certified fixed by the HCZ1 object work.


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


Jawz final-delta qualification (2026-10-26): the initialized `$D7` attribute
gate remains; only a zero-property Jawz_Main pass publishes the next touch list.
Three independent old-red production/restore cases fail, then Jawz10 and retained
list/rewind12 plus mandatory-anchor60 checks qualify 82 distinct cases across
one fixture correction, zero skips. P1/P2 ordering, first legitimate touch,
destructive fresh restore of both publication phases, movement and both defeat
paths are covered. This adds no viewport/donor/team or whole-act claim. See the
[existing audit](../../audits/trace/2026-10-14-s3k-monkey-dude-sst.md#jawz-final-delta-publication-phase-2026-10-26).


## Fan initialization and repeated pulses — 2026-10-29

Local candidate over `3835ee568`, `bugfix/ai-hcz-campaign-frontier-20261029`:
`HCZCGZFanObjectInstance` preserves the initializer return and native idle
reload. Two independent old-red cases fail, then 14 fan cases, two existing
registered fan-family graph-restore cases and the 60 required S3K anchor cases
pass without skips. The new controls replay fresh/initialized state restoration
and three pulse cycles; the existing graph test retains destructive recreation.

The original continuous Sonic+Tails stock route consumes all 14,208 segment-11
and 5,393 segment-13 stored rows. Segment 11 retains 11 camera / 51 animation
residuals with no non-camera physics mismatch. Segment 13 improves from 4,145
to 364 residuals (182 physics / 182 animation); first non-camera physics moves
from row 2147 to 2500, Y `$026E/$026B`. Native lift at 2147 now matches. SS7
results still stop at movie cursor 97208. The separate original HCZ movie
remains strict-red at row 9482; its matched attribution is in the
[causal record](../../audits/2026-10-29-s3k-campaign-terminal-certification.md#corrected-route-and-second-movie-control).

These are local pulse/restore and bounded route checks. Native slot/latch
ownership at the remaining platform/fan disagreement, SS7 results/return,
whole-act completion, alternate viewport/donor/character/team breadth and
native pixel coverage remain inherited obligations. No full-act certification
or comparison relaxation is claimed.

## Platform allocation and native dispatch — 2026-10-29

Local candidate over `b0dbd4825`, `bugfix/ai-hcz-campaign-causal-20261029`:
the original bit-7 slot now owns the platform and allocates its fan from the
native initializer. Platform and fan retain independent manager dispatches;
failed allocation leaves the initializer available for retry. The source-owned
row-2500 cause and read-only native/engine discrimination are in the
[causal audit](../../audits/2026-10-29-s3k-campaign-terminal-certification.md#live-baseline-discrimination-and-object-repair).

Three generic-coordinate controls prove the original-slot solid, initializer
return followed by later fan Main, actual saturated-pool failure/recovery and
fresh recreation, and the exact `-$30` latch read before a later fan moves P1,
again after destructive recreation. The existing graph test recreates the
placed platform, its dynamic fan and bubble, restores exact identities and
links, and resumes native movement. All five corrected cases pass without
skips. The same runtime also passes 13 existing fan cases and four native
facing guards: 22 distinct focused checks, with the separate invocation and
fixture-correction history retained in the audit.

These local checks use one native P1 model at generic coordinates. The dispatch
and allocation mechanism contains no viewport/donor/team selector; this does
not certify traversal across those dimensions. Whole-act completion, alternate
viewport/donor/character/team breadth and native pixel coverage remain inherited
obligations. Shared execution, timing, loading, audio and rewind owners are
unchanged. The omitted spin-down sound/bubble path remains a separate inherited
risk, with its non-causality at row 2500 documented rather than silently fixed.

The causally reached column inertia frontier is also closed through existing
native full-solid provider contracts, with six new actual-ROM P2 contact/restore
cases and five existing lifecycle cases, plus eight existing column unit cases:
19/0F/0E/0S. Positive/zero/away velocity, opposite-side admission and exact-edge
preservation of both velocity words are checked, including fresh world/object
recreation. The source-owned zero-X stop and exact-edge opt-out leave shared
solids unchanged. One exact-edge control caught and blocked an intermediate
profile regression; it was retained and extended rather than weakened.

Final affected qualification is 21/2F/0E/0S: the 19 column cases pass; both
strict movie methods remain red. The continuous route consumes every segment-11
and segment-13 row. Segment 13 now has zero physics differences and 182 animation
differences, seven lag rows and zero bootstrap errors. Segment 11 retains 11
camera physics / 51 animation differences, no non-camera physics mismatch.
The alternate movie's entire 4,354 error-span list matches a fresh exact
`b0dbd4825` baseline, first row 9482 `air`, with its inherited 29,302-frame extent
and missing aux families. SS7 still stops in results at cursor 97208 before
`hcz_4`; the empty native SS7 aux and unrepresented results interval do not
attribute that next cause. Exact commands, runtime/source fingerprints,
queue/execution timings and limits are in the causal audit. This closes the two
local physics frontiers, not the outgoing boundary or inherited act matrix.


## SS7 results release and outgoing route — 2026-10-29

Local correction over pushed develop `2e35b5814`, branch
`bugfix/ai-s3k-hcz-ss7-results`: the final Chaos Emerald message now owns one
ROM countdown, with release on the zero-test pass after 240 decrements. Native
original-movie results execution and the engine align through creation,
pre-tally, perfect tally, continue wait, cleanup and release. The former
SPECIAL_STAGE_RESULTS stop at cursor 97208 is closed; no gap frames, comparison
rules or timing-port authority are changed. The
[SS7 causal audit](../../audits/2026-10-29-s3k-campaign-terminal-certification.md#ss7-results-countdown-attribution--2026-10-29)
records the input identities, executed-body clocks, commands and limits.

Four generic Sonic 3/S&K-origin and below/at-continue-threshold cases fail on the
old owner and pass after correction. All 140 focused/anchor/rewind/authority
checks pass without skips. Results remain non-rewindable; the adjacent stage
exit has its existing sixty-wait capture/restore/forward-completion checks.

The strict continuous candidate consumes all 3,687 `hcz_4` rows with zero
bootstrap errors, but remains red: first strict camera X row 940 `$3941/$3940`,
first non-camera Y row 1748 `$0777/$0772`, 27,401 residuals (22,209 physics /
5,192 animation), then MGZ destination admission denied at cursor 100896 and
unmatched production timing work. The cause of that later frontier is unassigned.
Earlier segment-11/13 reports remain identical to the fresh baseline, including
segment 13's zero physics / 182 animation differences. No whole-act/campaign,
later-HCZ rewind spots, alternate viewport/donor/roster breadth or native pixels
are certified by this bounded results correction.


## Seven-emerald starpost invitation — 2026-10-29

The [bounded starpost correction](../../audits/2026-10-29-s3k-campaign-terminal-certification.md#starpost-invitation-correction-and-bounded-continuation--2026-10-29)
removes the non-native Chaos Emerald completion gate while preserving the
ring/run/consumption and existing graph/art owners. Short ordinary-contact
eligibility cases cover 0/6/7 emeralds; separate actual-ROM native 320 solo-Sonic
component cases exercise partial bonus allocation and destructive world
restore/60-frame forward replay. These use a fixture contact in AIZ2 and are
mechanism evidence, not traversed HCZ checkpoint/lifecycle coverage.

The original native 320 Sonic+Tails continuous HCZ route restores four real
bonus children and exact parent 189/direct 269 fingerprints at completed input 98467.
All nine completed segment report JSONs remain canonically identical to the
fresh baseline. HCZ segment 15 still consumes 3,687 rows with 27,401 differences,
first non-camera row 1748 Y `$0777/$0772`, then MGZ admission fails at cursor 100896.
The next unmatched work moves to raw 2680/2681 (direct 270/parent 190), after the
earlier boss-hit/contact frontier. No comparison, fixture or timing authority
is relaxed. The remaining boss/contact cause, actual HCZ checkpoint death/
reload and later rewind spots, alternate widths/donors/characters/rosters,
native pixels and full-act/campaign certification remain open. Eligibility is
not viewport- or movement-rule-sensitive: this edit reads emerald/ring and
entry-policy state, without changing geometry, motion or roster authority.
That local sensitivity decision does not fulfill the inherited act matrix.

The [independent lifecycle follow-up](../../audits/2026-10-29-s3k-campaign-terminal-certification.md#inherited-starpost-lifecycle-repair--2026-10-29)
adds actual-ROM AIZ2 component checks for ordinary orbit allocation exhaustion
(checkpoint saved, no bonus art) against successful-orbit/failed-bonus allocation
(art still submitted), with destructive restoration and 60-frame replay. Ordinary
20/35/50-ring activation followed by ring loss retains all three selected bonus
families through entry and two destructive restores; disabled/outside contacts
and consumed siblings remain negative controls. This extends the shared mechanism
floor only. The HCZ checkpoint route, death/reload, later rewind, viewport/donor/
roster and native-pixel obligations above remain inherited and unfulfilled.

## Custom damage flash phase — 2026-11-02

The custom palette owner now reads the 32-update hit counter before decrement,
matching the ROM palette-copy tail. It writes the final normal row before
collision re-admission. `TestMhzMinibossPaletteFlash` checks every palette row
and countdown value for AIZ1 and both HCZ bosses through the public update.
Existing route, donor/team/viewport and native pixel qualification gaps remain;
this local correction does not renew whole-act certification.

## Music ownership follow-up (2026-11-02)

The [cross-game music audit](../../audits/2026-11-02-music-transitions.md)
records corrected native request IDs and/or level-restore selection affecting
this route. Restoration selects the apparent playlist and P1 invincibility at
the native boundary. These local checks do not requalify this matrix’s inherited
route, viewport/donor/team, lifecycle or audible-comparison gaps.


## End-boss setup and platform animation — 2026-11-03

`HCZEndBoss_StartMain` (sonic3k.asm:140871-140875) replaces the dispatch
pointer and returns. The subsequent `HCZEndBoss_Init` dispatch
(sonic3k.asm:140898-140918) initializes children and the descent timer;
`HCZEndBoss_MoveWait` begins on the following pass. The consolidated owner
now preserves both boundaries. `HCZEndBossPlatform_Init`
(sonic3k.asm:141175-141194) leaves the new slot's animation timer cleared;
`Animate_RawNoSST` (sonic3k.asm:177432-177446) advances first on dispatch 1,
then every four dispatches, reaching the callback on dispatch 25.

Two independent controls fail on the old source with assertion failures and
pass with the correction. The focused boss/graph-rewind/keep-green selection
passes 83 cases without skips. Native trace aux and temporary engine observers
identify turbine activation/platform creation at 28623/28788 versus the old
engine's 28621/28786, with identical 165-dispatch turbine acceleration.

The HCZ slice advances from row 28814 `x` (608 error groups) to row 28856
`tails_x` (644 groups). All ten sibling HCZ trace error lists remain identical,
including both green siblings. These are bounded Sonic+Tails route observations;
whole-act, viewport/donor/team breadth and pending-initialization graph restore
remain unqualified. The existing graph controls pass but do not specifically
capture the newly separated pending initialization dispatch.

Error-list attribution: the first removed error is row 28814 `x`; the first
added error is row 28884 `tails_cpu_ctrl2_held`, after existing Tails motion
divergence at 28856. At 28884, ROM/engine P1 are both `(40D1,07B8)`, camera
both `(4031,0738)`, while Tails is `(40CE,07F0)` / `(40D1,07E6)` and velocity
`(00B0,0000)` / `(FD80,0000)`. The addition follows an already divergent P2,
not an agreeing native state. No newly red class or earlier first error occurs.
The next local owner is the shared displacement register in
`HCZEndBossColumn_PushPlayersFromWater` (sonic3k.asm:141825-141854): both
eligible players to the right negate the same register in succession.


## End-boss paired suction — 2026-11-03

`HCZEndBossColumn_PushPlayersFromWater` (sonic3k.asm:141825-141854)
initializes the positional displacement once and retains negations across
native P1/P2. An eligible P1 to the right makes it negative; an eligible P2
to the right negates it back to positive. Skipped participants leave it
unchanged; equality takes the unnegated path. Extension participants retain
independent displacement transactions.

Executed branch instrumentation at slice row 28856 observes P1 at `(40DB,07EC)`
and P2 at `(4117,07EA)`, both right of column `40C8`, with water at `07E0`.
The old branch shifts both by -2; native P1 finishes at `40D9` and P2 at
`4119`. The corrected slice moves from 644 groups at 28856 to 635 at 28879.
Nine sibling error lists are unchanged. The remaining sibling has 229 to 230
groups solely because removing row 3796 `x` splits an existing span; expanded
row/field sets contain no added mismatch and its first error stays at row 0
`camera_y`. This is bounded route evidence; the earlier act/configuration and
pending-initialization restore gaps remain open.

The 83 unchanged focused boss/rewind/keep-green cases pass without skips;
the new paired-suction control passes separately after correcting its fixture's
inherited-field setup and below-water placement. That control covers paired
right-side players, skipped P1, and exact X equality. Earlier fixture errors
and a misplaced wrapper flag were failed attempts, not gameplay evidence.


## End-boss paired grab range — 2026-11-03

`HCZEndBossColumn_ProcessPlayers` (sonic3k.asm:141861-141874) selects the
range once. `HCZEndBossColumn_PushHeldPlayer` (sonic3k.asm:141919-141925)
consumes one word before its top check, including on a subsequent release.
The native P2 therefore sees the shifted range after P1 reaches this path.
The shipped FixBugs=0 behavior is preserved; extension participants use fresh
ranges. A shifted final pair may read the following code word as data, obtained
from the supplied ROM rather than clamped or interpreted as instructions.

The temporary branch probe at row 28879 shows carried P1 `(40BD,07C4)`,
uncontrolled P2 `(40D7,07F0)`, spray Y `07B8`, and segment 4. The old independent
range grabs P2 and lifts it to `07EE`; the native retained cursor uses `+$88`
as its top offset and excludes P2. These are local encounter observations,
not new route/configuration or pending-setup restore qualification.

The local grab-range control and focused boss/graph/keep-green selection pass
85 cases without failures, errors or skips. The slice moves from 635 error
groups at row 28879 to 600 at row 28970 `tails_y`; all ten sibling error lists
remain identical to the paired-suction baseline. The next frontier is an early
P2 turbine contact, with the native boss/turbine one pixel above the engine.


## End-boss rise-to-swing ownership — 2026-11-03

`HCZEndBoss_SetSidePassFromOrigin` (sonic3k.asm:140961-140967) writes only
integer Y and retains `y_vel`; `Swing_UpAndDown` (sonic3k.asm:177947-177981)
then reads that live velocity. The engine probe observes `075AD000/FF00`
before the handoff, but the old owner discards `D000` and resumes cached
`FFA0`. The boss now uses its live velocity throughout swing and preserves
the fraction on the integer reset. Shared swing code is unchanged.

The independent fractional-position/live-velocity control and the affected
boss/rewind/keep-green selection pass 86 cases without skips. The slice moves
from 600 errors at 28970 to 549 at 29136 `tails_x`, and all ten sibling HCZ
error lists remain identical. Broader route/configuration and pending-main
initialization restore obligations remain inherited.


## End-boss attack and spray release dispatch — 2026-11-03

`Obj_Wait` (sonic3k.asm:178040-178049) directly invokes
`HCZEndBoss_StartSidePass` (sonic3k.asm:140969-140978) on underflow.
`HCZEndBossColumn_Idle` (sonic3k.asm:141297-141310) completes its final
interaction before selecting release movement on that same pass; the next
release-movement dispatch does not interact with players. The engine probe
records pending attack at 29135, setup/release at 29136, then extra spray
interaction at 29137. Native aux selects attack/release at 29135.

The extra deferrals are removed. Two older controls that pinned those deferrals
are corrected to assert same-pass callback setup without extra movement and
one final spray interaction without repetition. All 86 focused boss/rewind/
keep-green cases pass without skips. The slice advances from 549 errors at
29136 to 404 at 29530 `y_speed`. Nine siblings stay exact; the other returns
from 230 to 229 groups by removing the previous split. The next frontier is
blade-water-chute activation. Existing breadth and pending-main restore gaps
remain open.


## Blade completion and water-chute activation — 2026-11-03

`HCZEndBossBomb_StartExplosion` (sonic3k.asm:141562-141566) only installs
animation/callback pointers. `Child_DrawTouch_Sprite`
(sonic3k.asm:178144-178150) publishes collision and draws without animation;
the new raw-acceleration script therefore starts with the cleared timer.
Executed probes show the old timer `1` on each first spin-down dispatch and
chute setup/wait-callback/first-animation at 29529/29530/29531, compared with
native 29528/29529/29530. The unsupported timer seed is removed; chute setup
and wait dispatch separation remain intact. The older blade control is
corrected to assert immediate first animation advancement and retained delay.

The 86 focused boss/rewind/keep-green cases pass without skips. The slice
advances from 404 errors at 29530 to 71 at 30646 `player_animation_id`, with
all ten sibling error lists unchanged. The remaining frontier is the local
capsule/results adapter; inherited breadth and pending-main restore gaps remain.


## Native capsule/results handoff and green slice — 2026-11-03

`sub_868F8` (sonic3k.asm:181991-182009) invokes `Set_PlayerEndingPose`
(sonic3k.asm:182073-182084) during results creation. Its animation-byte write
retains the already-published mapping until the next player pass. The retained
adapter now publishes that pose immediately, queues native P2 for its next
player slot, and permits `Obj_LevelResultsInit` (sonic3k.asm:62557-62571)
to submit art on its own initialization dispatch. Allocation's separate
first-dispatch boundary remains intact.

Executed probes showed the old main pending flag at 30646, main pose/P2 queue
and art deferral at 30647, and P2 freeze at 30648. Native comparison requires
main pose at 30646 and P2/art at 30647. The corrected production component
control and expanded focused/terminal/graph/keep-green selection pass 97 cases
with zero failures, errors or skips. The final HCZ trace selection has 12 tests,
eight inherited sibling failures, no errors or skips. Both methods in
`TestS3kHczZoneSliceTraceReplay` pass: 71 groups at 30646 become zero errors /
zero warnings, with 29,285 compared frames, 31,482 planned trace rows and the
comparison gate reached. All ten sibling error lists exactly match the
pre-task baseline; their carried-state/entry frontiers remain separate.

The trace still advertises eight absent auxiliary schemas (cage state/execution,
velocity/position writes, Sonic position history, CPU normal steps, and CNZ
cylinder state/execution). No trace comparator, bootstrap, timing authority or
fixture was changed. This is bounded native Sonic+Tails cross-act route evidence;
configuration breadth, full-level certification and the pending-main-init
restore spot remain unqualified.


## End-boss platform allocation and rolling Tails landing

`HCZEndBossFan_SpawnPlatform` (sonic3k.asm:141121-141125) invokes
`CreateChild1_Normal` (sonic3k.asm:177015-177025) from the turbine's slot.
A lower free slot between the boss and turbine made the old platform miss its
first object pass. The turbine now allocates its own child, so the platform
initializes on the birth pass and enters rise on the original schedule.

The real object-manager regression starts with that lower slot free. It checks
the platform's second rise position, rolling P2's native floor reset, both the
Y fraction and standing radius, and one continued ride dispatch. It fails
on develop at `$05DA/$05DB` and passes on the correction. The boss graph
rewind tests pass. Alternate viewport, donor, roster and whole-act coverage
remain inherited gaps.

On the original continuous Sonic+Tails segment 15, native P2 enters the solid
check at `$07BB.EC00` with radius 14. The native column sees `$07D6` after
`HCZEndBossPlatform_Rise` (sonic3k.asm:141199-141211). The engine previously
saw `$07D7`. `loc_1E45A` (sonic3k.asm:42038-42063) applies the incoming-radius
snap, and `Tails_TouchFloor` (sonic3k.asm:29173-29210) adds the radius delta of
`-1` while retaining `$EC00`. The corrected final Y is `$07BA`. The independent
HCZ slice keeps its strict result. [Replay commands and residuals](../../../status/trace-frontier-log.md#2026-11-22--hcz-end-boss-platform-landing).

## Saved-return object order (2026-12-01)

`TestS3kFreshTitleCardSstGraph` checks the five title slots after the
positioned saved return rebuilds its placement window.
`TestHczSpinningColumnCachedRelease` checks that an oscillating column
stays live when only its moving X crosses the coarse boundary, then
retires when the camera passes its saved anchor.

The Sonic+Tails HCZ4 segment matches the bridge and wall contact status at
frame 570, then first differs at frame 940 on camera X. Both changes are
bounded to the saved-return slot graph and column lifetime. Wider entry,
roster and route obligations remain open.
[Replay commands and residuals](../../../status/trace-frontier-log.md#2026-12-01--hcz-saved-return-slot-order-and-mgz-title-lifetime).

## Miniboss results control and title handoff (2026-12-01)

`TestHczMinibossRocketTouchRewind` checks the retained boss slot, the
independent explosion, the separate pad lock, and the next-pass Wait
and camera target writes across rewind. The Sonic+Tails trace matches
both players through the title handoff and reaches the next mapping
difference at frame 9021. The continuous replay reaches the existing
Carnival Night admission boundary. Wider entry, viewport and roster
obligations remain open.
[Replay commands and residuals](../../../status/trace-frontier-log.md#2026-12-01--hydrocity-miniboss-victory-to-wait-dispatch).

## Knuckles cutscene exit camera bounds (2026-12-01)

`TestHcz2CutsceneFloorContacts` exercises the previous render bit, the ordered
camera workers and their continued progress after rewind. The HCZ4 replay
matches the camera ramp and first differs on Tails animation at frame 2049.
Wider route, viewport and roster obligations remain open.
[Replay commands and residuals](../../../status/trace-frontier-log.md#2026-12-01--hydrocity-cutscene-exit-bounds-and-marble-garden-launcher-contact).

## Water-column throw and landing pose (2026-12-02)

`TestHczEndBossWaterColumnControlPolicy` checks that a throw clears the
column's animation override and writes Roll with the native upward velocity.
The Sonic+Tails HCZ4 replay checks the resulting Walk animation and the first
two mapping frames after Tails lands. Camera, viewport and alternate team
coverage retain the limits above.
[Replay results](../../../status/trace-frontier-log.md#2026-12-02--hydrocity-column-release-and-marble-garden-platform-order).

## Dying player and water platform contacts (2026-12-02)

`TestSolidObjectManager#sonic3kDyingSolidPushReleasesWhenTheVerticalBoundsMiss`
checks Full2's inclusive X edge, its retained in-bounds push and the animation
write on a vertical miss. The HCZ3 standalone comparison exercises the
moving vertical block after L8's startup correction. Wider contact families
and alternate team coverage retain the limits above.
[Replay results](../../../status/trace-frontier-log.md#2026-12-02--hydrocity-solid-contact-and-marble-garden-collapse-pose).

`TestHczEndBossWaterColumnControlPolicy` exercises the rising platform's
positive-control landing, the later spray throw, and the final active pass
on either descent or defeat. `TestS3kHczEndBossGraphRewind` checks the exact
restored spray-to-platform reference. The HCZ4 standalone segment matches
the positive-control landing and the defeat throw.

## Dying Full bounds and spindash release (2026-12-02)

`TestSolidObjectManager#sonic3kDyingSolidPushReleasesWhenTheVerticalBoundsMiss`
covers both native Full families, including the visible caller used by the
spinning column. The HCZ3 standalone comparison, with the startup correction,
checks that Tails's Walk script restarts after the second bounds miss.
`TestPlayableSpriteMovement#s3kSpindashReleaseChecksBoundaryBeforePublishingReleaseVelocity`
covers a release with a live Roll cursor as well as the normal transition
from the spindash pose. The HCZ4 comparison exercises the retained timer
and the following roll at full speed. Wider team and viewport obligations
retain the limits above.
[Replay results](../../../status/trace-frontier-log.md#2026-12-02--hydrocity-animation-restarts).

## Capsule ride during the victory pose (2026-12-02)

`TestHczEndBossInstance#capsuleResultsKeepTheExistingBodyRideWithoutCarryingSonic`
exercises the opened capsule's results wait with Sonic already riding the
body. The solid pass retains the native standing bit and ride identity at
the position set before the signed ending pose. The Sonic+Tails HCZ4
replay covers this handoff during its ordinary boss and capsule sequence.
Wider team and viewport obligations retain the limits above.
[Replay results](../../../status/trace-frontier-log.md#2026-12-02--hydrocity-capsule-standing-through-the-victory-pose).
## End-boss turbine after the first attack cycle

`Animate_RawGetSlower` (sonic3k.asm:177902-177942) writes the animation timer
before testing the slowdown limit. The first wrap at the limit writes a timer
of seven. The following three frames use the stored delay of six. The second
wrap writes seven again before `HCZEndBossFan_ResetWait`
(sonic3k.asm:141148-141151) clears collision and returns to Wait. The next
spin-up takes 172 dispatches with that retained timer. A fresh fan still
takes 165 dispatches.

The fan callback allocates the platform, whose own animation then creates
the spray. The spray's first idle dispatch can add two pixels to a player
below the water line via `HCZEndBossColumn_PushPlayersFromWater`
(sonic3k.asm:141827-141854). The two-pixel displacement was the first mismatch
in the KnucklesSuper HCZ7 and Mega HCZ6 replays.

## End-boss capsule results pose

`Set_PlayerEndingPose` (sonic3k.asm:182073-182084) writes full player control
and the ending animation, then clears the capsule body's two pushing bits.
This happens before the body calls `SolidObjectFull`. The signed-control
rejection reaches `loc_1E0A2` (sonic3k.asm:41557-41568), whose Walk write
depends on that body's remaining push bit. The HCZ capsule clears its body's
latch before this check. Its separate button retains independent contact state.

The strict KnucklesSuper HCZ7 replay now completes all 9,390 planned rows
with no mismatches. The live body push is set on frame 8344 and clears on
8345, preserving raw animation `$13` with the prior `$56` mapping. The
Sonic+Tails HCZ4 replay also reaches its complete 3,687-row gate with no
mismatches when composed with the independent capsule ride correction.

## End-boss platform height on the final solid wait

`HCZEndBossPlatform_CheckRiseCallback` (sonic3k.asm:142159-142177) runs the
descend callback when the moved Y word passes the water baseline.
`HCZEndBossPlatform_StartSolidWait` (sonic3k.asm:141244-141249) preserves the
position from that movement. The final `SolidObjectTop` calls use the retained
Y word and fraction. The original Mega and solo Tails recordings exercise
the retained Y at `$0359` and `$07D9`, respectively.

The fixed-point witness checks that the solid wait starts at `$07D9.40`
when the preceding movement crosses `$07D8`. Mega HCZ6 advances from frame
3242 Y to frame 3248 air status. Solo Tails HCZ6 advances from frame 3868
Y to its single remaining Y discrepancy at frame 5119. Both complete
their planned gates. The tests cover these route and contact obligations
on the original recordings. Wider viewport, donor, and configuration
products retain their existing coverage obligations.
## Act change and air bubbles (2026-12-16)

The [Knuckles recording](s3k-hcz1-sonic.md#water-current-and-falling-bars-2026-12-16)
crosses the background reload on local row 4,156. Before the handoff
change all 2,563 later air bubbles matched by position, including
duplicates. The engine freed four live placements, so the wall acquired
slot 4 instead of 7, the next bubble got slot 6 instead of 11 and 1,222
bubble observations differed by slot.

`HCZ1BGE_DoTransition` (sonic3k.asm:105798-105830) resets placement.
`Offset_ObjectsDuringTransition` (sonic3k.asm:104212-104227) shifts the
world positions in slots 4 through 93 by −$3600 in X. Hidden monitors 4
and 6 and path switches 10 and 13 survive. The screen-space countdown
stays put. The post-results controller owns slot 9 through row 4,771.
Carrier 11 runs on 4,723–4,881. Its release starts the three gradual
camera workers in slots 15, 16 and 43. The first two survive through
5,324 and 4,994 respectively, the third through 4,969.

At base `1eddf2cc3b` with the handoff changes the native comparison matched
all 4,662 air bubble observations, 1,091 bar and debris observations,
7,108 transition bubble observations (including 36 awaiting dispatch),
159 carrier observations, 1,741 path switch observations and 1,760 hidden
monitor observations. All include physical holds. The check compares
occupied slots and positions for the named objects. Unused coordinates
on the camera controllers, the sign's last dispatch and the later Jawz
explosion have separate checks.

On the updated base `13e2844a9b`, `TestHydrocityActTransition` checks the
live markers through a real reload, the carrier and camera workers
through a restore, and the fallback when there is no retained controller.
Run the Knuckles segment above, `s3k/hcz_completerun` and
`TestS3kAizTraceReplay#replayMatchesTrace` for the inlet. Keep the two
Carnival Night floor bubbler checks. A forced transition and the recorded
routes do not cover every roster, a new cold approach or a full slot table.

## Jawz and blade impacts (2026-12-16)

`HCZEndBossExplosion_Main` (sonic3k.asm:141596-141612) publishes touch
only for mapping frames 0–2. The raw script repeats frame zero after
initialization. In Knuckles multibonus `hcz_2`, slot 21 first draws on
7,555 at (2,864, 304), changes frames on 7,564, 7,572, 7,580 and
7,588, still draws on 7,596 and frees on 7,597. The collision byte
alone cannot establish contact. `TestHydrocityBadnikDispatch` checks
the actual touch window, the final draw and restore for both producers.
It also sends a blade past the camera to a dry or submerged floor.

The independent comparison on `13e2844a9b` covered `s3k/hcz_completerun`,
multibonus `hcz_2` and `hcz_6`, Knuckles super emeralds `hcz_7`,
Sonic and Tails `hcz_3` and solo Tails `hcz_6`. All six replay gates
passed both times, comparing 69,123 of 71,785 planned rows. Originally
58 of 68 impacts appeared and 51 occupied the recorded slot. Correcting
the animation alone recovered the lifetime of those 58. Allowing the
blades to finish falling offscreen recovered the ten missing impacts.
All 66 blade and two Jawz explosions now match by creation row, slot,
position, final draw at +41 and absence at +42. The script implies 25
harmful and 17 harmless updates. Touch coverage comes from the focused
tests. These recordings do not cover every roster or viewport.

## Spinning-column animation handoff (2026-12-02)

`TestS3kHczSpinningColumn` checks that capture publishes the twist mapping
while preserving the rider's animation frame index and timer. Its jump-release
check still follows the native launch path. On the original Sonic and Tails
movie, Tails recaptures into a retiring column with his Walk script active and
resumes the same script phase on the next player pass.

With the retained-results handoff from `af7bede766` composed in, the standalone
Sonic and Tails HCZ2 replay compares all 14,149 keys on its 14,208-row gate and
matches every comparison. This adds evidence for one cross-act team and route.
Viewport, donor, roster, lifecycle, and native presentation breadth remain
open. [Replay evidence](../../../status/trace-frontier-log.md#2026-12-02--hcz-spinning-column-preserves-the-animation-cursor).

## Solo Tails start position across a held title boundary

`loc_6310` (sonic3k.asm:7788-7795) calls `Get_LevelSizeStart`. Its
`loc_1BE7A` start-table path (sonic3k.asm:38205-38212) writes the
player coordinates before the slot has an object routine. The later
`loc_6468` (sonic3k.asm:7880-7885) calls `SpawnLevelMainSprites`.
Solo Tails' `loc_6B42` (sonic3k.asm:8415-8422) then adds four to the
player's Y word.

The original solo Tails recordings exercise this boundary on the Gumball
load and the Hydrocity-to-Marble Garden handoff. The ROM-backed
`TestS3kCanonicalEntryLifecycle#soloTailsPublishesNativeStartYBeforeFinalTitleAssembly`
holds the Hydrocity Act 2 to Marble Garden Act 1 transition, checks
`$0F00` during the early publication and checks `$0F04` at release.
It repeats both checks after rewind. Broader route, viewport, and donor
coverage retain their separate obligations. See the
[paired replays](../../../status/trace-frontier-log.md#2026-12-03--solo-tails-y-at-the-synchronous-title-boundary).

## Final end-boss platform release

`HCZEndBossPlatform_SolidWait` (sonic3k.asm:141252-141260) checks
top-solid contact before `Obj_Wait` (sonic3k.asm:178040-178048) subtracts
from the signed timer word. The zero word still supports riders. On
underflow, `HCZEndBossPlatform_Delete` (sonic3k.asm:141263-141265)
calls `Displace_PlayerOffObject` (sonic3k.asm:180142-180159) to clear
standing and set air. `Go_Delete_Sprite_2` (sonic3k.asm:179237-179240)
replaces the callback, leaving the slot for its next dispatch.

`TestHczEndBossWaterColumnControlPolicy#solidWaitReleasesStandingPlayerOnUnderflowAndDeletesNextDispatch`
checks the three dispatches and verifies that release adds no launch speed.
Mega HCZ6 covers the complete recorded route through the platform's
retirement. The Sonic and Tails control and the boss graph rewind tests
exercise the related encounter paths. Other viewport, donor, and
configuration obligations retain their existing scope. See the
[paired replay](../../../status/trace-frontier-log.md#2026-12-03--hydrocity-platform-wait-and-rider-release).

## Fan platforms during creator callbacks (2026-12-16)

`TestHostedFanRewind` loads Hydrocity 2 and a packaged test mod. A creator
callback asks the native registry for the fan at (10640, 672) and a submerged
fan. The player stands on the platform while the test captures its dynamic
identity in the solid registry. After forced reconstruction, the platform and
bubble belong to the game. The creator object keeps its original class loader.
The test advances ten more frames and compares all rewind entries. A helper
constructed directly by the restored mod still faults against that mod.

The fixture positions Sonic and builds the fans through the live registry.
It does not enable the unpublished Typing course or certify its full route.

### Last hit during a turbine spin

`TestHczEndBossLastSpin` puts the final hit on either side of the point
where the fan has time to raise a column. It checks the contact flag,
water particles and shared random state through the end of the spin.
It also checks the first movement of the body, housing and fan, their
separate lifetimes and the music change after a destructive rewind.
The two cases start at the boss. Earlier platform contact and the
approach still require the route recordings.

### Escape after a moving hit

The hit in `hcz_completerun` moves the boss from Y 1,927 to 1,926
and the ship from 1,939 to 1,938. `HCZEndBoss_Main`
(sonic3k.asm:140878-140884) finishes the routine before checking
for defeat. The first wait decrement comes one pass later.

`TestHczEndBossLastSpin` checks that velocity and fractional position
advance on that turn. With the S3K ROM, `TestHczEndBossFatalHitPass`
compares the movement against an unhit turn, then restores between
the touch and boss dispatch. It checks each interval from the
recording. The parts separate 64 updates after the hit, the flame
appears 27 updates later and expires another 257 updates later.
The controller stops drawing random numbers before expiry.

## Rewind during arena entry

`TestS3kEndBossCameraGateRewind` rebuilds the boss partway through
the camera lock and again after the ship appears. It compares camera
bounds, music, position, random state and the number of parts on each
update. On the team route, restore at row 1445 of `hcz_4`. There should
still be one ship at 1447 and Sonic's Y speed at 1650 should be +$108.
The isolated test stops during descent.
