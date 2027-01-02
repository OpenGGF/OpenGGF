# S3K IceCap Act 2 coverage matrix

[Recorded route, December 2026](../trace/2026-12-14-five-game-trace-validation.md).
The test follows the boss through the cockpit handoff, the button's first
solid contact and results exit. The score sign and capsule button cannot
share the parent's update.

## Knuckles boss comparison

1 January 2027. The locked-on `s3k-knuckles-complete-superemeralds` run
passed `TestS3kKnucklesSuperEmeraldRunChain` before and after the change.
Separately, BizHawk 2.11 with Genesis Plus GX ran the same movie from
power-on. A read-only observer compared IceCap rows 0–19988 with a
standalone 320-pixel OpenGGF replay. The movie starts this segment at
input 176962. The standalone run carries the recorded clocks, seed,
emerald progress and hardware work timings. Score and lives start fresh.
No observed object state feeds the engine.

| Measured after each update | Inclusive local rows | Result |
| --- | --- | --- |
| Player and camera, 15 fields | 0–19988 | 299,835 equal values |
| [Sign](s3k-icz-act1.md#signpost-animation) and EggRobo, X/Y, mapping, cursor and timer | 8669–9592 and 17878–19085 | 924 and 1,208 matching rows |
| Ship and active base, X/Y and mapping | 17878–19085 and 17878–18790 | 1,208 and 913 matching rows |
| Fragments $16, $17, $18, X/Y and mapping through pending deletion | 18791–18853, 18791–18853 and 18791–18845 | 63, 63 and 55 matching rows |

The ship and fragments draw independently once `loc_71D80` installs
the wait for the capsule. The recorded picture presents the previous
object update. From picture 18792 through 18911 the old base left
97,033 extra pixels across the 120 pictures. The replacement has zero
extra or missing pixels for the three tested colours (#cc8800, #884400,
#002200) in x=40…111, y=79…149. This check covers the base in this shot.
It cannot certify the entire frame.

`TestS3kEndBossCameraGateRewind` checks the original head decision,
single art request, blink, last intact base draw, three flickering
trajectories and unchanged capsule delay across a destructive restore.
`TestSonic3kPlcArtRegistry` checks the four resident EggRobo mappings.
The wider route check includes [Marble Garden](s3k-mgz-act2.md#knuckles-cockpit),
[Launch Base](s3k-lbz-act2.md#knuckles-cockpit), [Mushroom Hill](s3k-mhz-act2.md#knuckles-cockpit)
and [Flying Battery](s3k-fbz-act2.md#knuckles-cockpit).

## Piston and cockpit

2 January 2027. `loc_71C36` allocates the ship before the three body
children. The ship allocates its pilot on its own turn
(sonic3k.asm:150686-150700,151363-151374,136475-136481).
On the Knuckles route the hull, ship, middle, bottom and pilot occupy
slots 5, 16, 21, 22 and 23. All use priority `$280`. The top in slot 20
uses `$200`. Earlier opaque sprites win in the table, so a boss drawing
its own children submits those five parts in slot order and reverses
them for direct painting.

`TestS3kEndBossCameraGateRewind` checks both orders with the piston
retracted. It also checks the middle section separately at screen Y
−13 (hidden) and −12 (visible). Both tests pass without a cartridge.
Although the middle section's mapping extends 20 pixels
from the centre, `word_72318` gives it a 12-pixel half-height
(sonic3k.asm:151349-151351,36397-36405).

We replayed the [same Knuckles movie](#knuckles-boss-comparison) on
`5fa92e531c` and on the patch at 320×224 with native sprite limits,
`RAW_RGB`, `LIMITED` and no ghosts. Both runs produced identical player
and camera logs and identical decoded sound effects across IceCap
picture rows 17860–19125. `TestS3kKnucklesSuperEmeraldRunChain`
also passed through Doomsday.

* At 18127, a 12×32 strip starting at hull offset (−6, −9) went from
  311 mismatches to zero. It stayed clear at 18191, fully extended.
  Both pictures also lost a 20-pixel overlap at the cockpit rim.
* Across 18018–18425, all 103,877 changed pixels matched BizHawk.
  The strip still differed in 72 pictures where Knuckles crossed
  the hull. All 8,284 differences were unchanged and correspond to
  adjacent colours in his palette cycle (sonic3k.asm:4918-4928).
* Across all 1,266 pictures, 150,935 changed pixels now matched and
  no matching pixel regressed. Another 293 changed pixels still
  differed under the score (283) and seconds (10). We checked those
  digits at the same coordinates ten seconds earlier, with the ship
  clear of the HUD. These counts include every pixel.

All 408 pictures at 18018–18425 were identical with sprite limits
enabled and disabled on the patch. Two 180-picture spot checks showed
Robotnik behind the rim and the piston behind the hull for Sonic with
Tails (`icz_completerun`, 23000–23179) and Tails alone
(`s3k-tails-full-chain-all-emeralds/icz`, 20328–20507). Only Knuckles
had an independent pixel comparison. Full-screen parity across teams
and widescreen remain open.

## Results exit animation — 2026-12-02

`loc_71DE2` (sonic3k.asm:150818-150827) restores the native player pair
after results. The focused fixture checks the Wait animation words, cleared
cursor and timer, and retained displayed frame. Both players publish the
native walking frame on their next dispatch in the standalone replay.

## Signed ending poses and standing contact — 2026-12-02

The capsule keeps an existing rider's standing bit when
`Set_PlayerEndingPose` (sonic3k.asm:182073-182082) takes control.
`loc_1E1CA` (sonic3k.asm:41712-41727) skips both position writes in
that state. The ICZ boss fixtures check retained standing and Y for
Sonic and Tails. The standalone replay covers both ending poses,
the button's later push release and the subsequent results wait.

The main player's ending pose keeps the controller's logical input live.
`TestS3kUprightCapsuleEndingPose.endingPoseKeepsTheLeaderPadLiveForFollowerHistory`
checks both movement suppression and the held input and jump edge written to
follower history. During the IceCap results wait, Sonic's jump press at frame
5921 becomes Tails' delayed input at frame 5937.

## End capsule's landing and results dispatch — 2026-12-02

`Obj_EggCapsule` (sonic3k.asm:181592-181603) runs its capsule routine
before its solid tail. The focused end-boss fixture seats Sonic at that
tail and checks that results start on the next dispatch. The
[recorded segment](../../../status/trace-frontier-log.md#2026-12-02--s3k-miniboss-and-capsule-dispatch)
covers the landing through the separate results-pose mismatch.

## End boss camera and platform dispatch — 2026-12-01

`Obj_ICZEndBoss` sets up the fade and destination rectangle on its first
dispatch. `loc_71C08` (sonic3k.asm:150646-150661) enters the shared camera
gate on the next pass. The boss's lower child refreshes its X and Y in
`loc_71F30` (sonic3k.asm:150943-150954) before checking fresh landings
and carrying standing riders. Its saved entry X supplies the native carry
operand.

The boss component tests check first dispatch, camera and music activation,
and refreshed geometry during horizontal movement and vertical shifts.
The [completed segment replay](../../../status/trace-frontier-log.md#2026-12-01--s3k-icecap-2-end-boss-camera-and-platform-dispatch)
covers the boss approach and the first player landing on the moving child.
It still reports a later animation mismatch. Existing whole-act, donor,
viewport and native-presentation obligations remain open.

## Tension platform landing height — 2026-12-01

`Obj_ICZTensionPlatform` uses the incoming player radius on the upright
landing pass. Its call at `sub_8BA1C` (sonic3k.asm:190430-190438) reaches
`loc_1E45A` (sonic3k.asm:42044-42060), which writes the new centre before
`Player_TouchFloor` can restore standing radii. The continuing ride then
uses the live radius. The same provider keeps its existing reverse-gravity
contact path and P1/P2 rider impulses.

`TestSolidObjectManager#iczTensionPlatformSeatsIncomingRadiusBeforeStandingRide`
drives both the first sidekick landing and the next solid checkpoint.
`TestS3kSonicTailsIcz2SegmentTraceReplay` compares the two recorded sidekick
landings at frames 2290 and 3325. Both now match. The completed replay still
reports a later divergence. See the [frontier measurement](../../../status/trace-frontier-log.md#2026-12-01--s3k-icecap-2-tension-platform-landing-height)
for the full comparison gate and focused controls.

## Native rider impulse order — 2026-11-05

The [rider-order audit](../../audits/2026-11-05-icz-rider-order.md) qualifies
simultaneous tension-platform departures independently of identity-map order,
including the existing extra-sidekick policy and fail-closed checkpoint identity.
Three discriminators fail on unchanged production then pass; all seven object
cases and the selected guards/keep-green controls pass. The complete canonical
ICZ2 report remains red at row483 Y with1,724 grouped errors. Historical1,035
uses swapped launch impulses and is not a lower-error native reference. Source
epochs and actual raw comparisons are explicitly qualified in the audit.
No new persistent state is added. Full routes, native pictures, donor/viewport
breadth and broader interaction/rewind products remain inherited gaps.

## Native sprite submission maintenance (2026-11-02)

The committed 2,292-row solo-Sonic native320 cube/button/bridge movie was replayed
with native sprite limits enabled. A read-only observer at SAT collection teardown
sampled raw submitted mapping pieces every 60 tables, before count/pixel/table
admission. The 39 matched samples show peaks falling from 114 to 62 entries,
26 to 18 entries on a row, and 504 to 304 declared pixels on a row. These are sampled
peaks, not the all-frame maxima or a native emulator measurement. Player centres,
camera positions, level clocks and live-object counts match in every sampled row.

At the original 114-entry sample, a wholly offscreen collapsing bridge contributed 22
pieces, an offscreen crushing column and its separate decoration contributed 14+8,
and 14 lost rings were outside their native bounds. A later row additionally exposed
12 offscreen tension-bridge segments. Drawing now applies the existing native
whole-object extents for those producers and the normal collapsing-platform/wall/
freezer paths. Tension bridge groups retain their own $40/$08 bounds and their
one-piece segment mappings use the native multi-draw origin checks. Simulation,
retirement flags, native piece geometry and captured fields are unchanged.

`TestIcz2NativeSpriteBudget` follows every production table along this actual
controller route with native limits enabled and asserts that raw submissions fit
the 80-entry table, before evaluator clipping can conceal an excess. It also checks
that the route reaches the cube/button/bridge area and observes over 2,000 tables.
The existing route test retains its rewind/forward witnesses; component tests
cover ring half-width boundaries across all three games, independent column/
decoration bounds, and partial tension-bridge admission. The native table limit
does not imply that every legitimate ring-loss cloud must fit a per-row budget.

The longer canonical ICZ replay was diagnostic only: it stayed in act1 and reported
2,430 strict errors, first at raw frame 11989. Untouched-base and final-runtime
reruns produce identical complete divergence-report payloads. It supplies no ICZ2 or full-route
qualification; the cold act2 movie above supplies the bounded ICZ2 witness. Later
act2 routes, other teams/donors/viewports, native pixel comparison and a whole-act
certificate remain inherited gaps. Final combined test outcomes are delivery
observations, not an expansion of this route matrix.

Selection update (2026-10-27): routine canonical entry/reload checks cover supported
axis pairs; bonus transitions retain their existing pilots. Full Cartesian
products are explicitly manual `exhaustive-audit` coverage, excluded from routine
and release gates. Historical exhaustive qualifications below are unchanged and
are not renewed by a routine pass. See the [selection record](../../research/2026-10-27-local-validation-cost.md).


Canonical binding: `S3K_ICECAP_2`, engine zone 5/act 1, ROM `$0501`, S3KL object set.
Edges: ICZ1 incoming structural act handoff; LBZ1 outgoing full entry.
Character routes: Native starts and end-route contexts vary by main character; all three short native starts are checked separately.

Status: in progress. The bounded normal-entry and graph floor below is qualified; the act is not certified.
Supported production presets are 320/352/400/528/800 via `WidescreenAspect` and `resolveDisplayAspect`. Configured main/donor support is off×{Sonic,Tails,Knuckles}, S1×Sonic and S2×{Sonic,Tails}. `LaunchProfile.sanitizedFor` owns configured fallback; script-created NPCs have their own native registration/art authority. Configured comma rosters are uncapped by `ActiveGameplayTeamResolver.parseConfiguredSidekicks`; pair, mixed, duplicate and declared large-roster examples do not establish a maximum.

The initial native/default binding covers all three solo mains at 320; the finite product follow-up extends that floor. The 140 finite normal-entry products below now qualify all five production presets, supported main/donor pairs and solo/pair/mixed/duplicate/seven-follower examples. Independent actual death/reload now qualifies the same 140 supported products. Other entry mechanisms, physical posts, mechanic-specific authority and route composition remain separate obligations. Raw 512/640 injection, when used by older local tests, is custom geometry evidence rather than production-preset coverage.

## Obligations

| Obligation | Contract / existing binding | Current evidence and shortest remaining action |
| --- | --- | --- |
| ENTRY / CAMERA: normal character start and current focus | `Sonic_Start_Locations` / `Knux_Start_Locations`; [`TestS3kIcz2EntryMatrix#normalEntryAppliesTheProductionPresetAndEveryDeclaredParticipantThenReplaysTwice`](../../../../src/test/java/com/openggf/tests/TestS3kIcz2EntryMatrix.java) | 140 supported products: actual host-ROM start table, all resolved production widths, typed admitted roster/ordered CPU leaders/current native P2 and camera focus, decoded current mappings and unchanged P1 lives. This is a fresh entry floor, not every intro/alternate-entry mechanism. |
| REWIND: normal entry world | Complete registered-world capture/restore and 45 ordinary Right-input frames twice; all title-card pattern bytes compared by content | Qualified for all 140 finite products. Held Right is requalified by the 2026-10-17 input correction below; the 2026-10-14 runs held Down. No P1 death or hidden life loss is permitted. This does not certify later event/interaction/child lifetimes or cross-load history policy. |
| OBJECT / EVENT / REWIND: cork/floor and slide terrain | `TestS3kIcz2StaleObjectGrounding`, `TestS3kIcz2CorkFloorRegression`, `TestSonic3kIczRewindRoundTrip`, `TestS3kIczIceObjectRewind`, `TestS3kIczPlatformHazardRewind` | Declared local/constructed ownership and terrain contracts; independent before/active/release placement products remain open. Listed bindings were setup-inspected, not independently rerun as a whole in this slice. |
| BOSS / REWIND / LOAD: end boss graph and exit | `TestS3kIczEndBossObject`, `TestS3kIczEndBossGraphRewind` | Component graph/render contracts; real arena admission, complete character paths and released LBZ1 destination products remain open. Listed bindings were setup-inspected, not independently rerun as a whole in this slice. |
| LIFE / LOAD: physical post, actual death/restart and incoming/outgoing worlds | Native checkpoint/death/reload owners and the edges listed above | All 140 supported preset/donor/main/roster products are qualified by `TestS3kIcz2EntryMatrix#actualDeathReloadPreservesTheSupportedProductAndReplaysEachIncomingWorldTwice`: two actual deaths/reloads, exactly one life lost per restart, new world owners, outgoing live-history retirement, restored current roster/camera and two complete-world 45-frame restore/replay cycles after each released destination. Physical post activation and incoming/outgoing route edges remain separate obligations. |
| PRESENT: actual viewport, palette/scroll/plane and audio | Act-owned ROM art/AniPLC/AnPal/event and music/SFX owners | Decoded playable source is checked at entry. Scene pixels, native audiovisual timing and viewport-edge parity require their own bounded native/GPU evidence. |
| ROUTE: representative completion and compatibility axes | Authentic entry→mandatory mechanics→boss/results→released next state | Complete character-route composition, every preset/donor axis and applicable team-shape traversals remain open; short entry is not route certification. |
| ORACLE: timing-sensitive native behavior | Existing ICZ trace bindings and [frontier log](../../../status/trace-frontier-log.md); no new strict trace run in this slice. | Preserve each owning strict-ledger result/source. Comparison rows do not supply gameplay; no strict trace or conformance sweep was run here. |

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

[`TestS3kIcz2EntryMatrix#actualDeathReloadPreservesTheSupportedProductAndReplaysEachIncomingWorldTwice`](../../../../src/test/java/com/openggf/tests/TestS3kIcz2EntryMatrix.java) reuses the separately qualified production death driver, independently of the normal-entry method. The same 140 supported rows cover all five resolved production presets, native/S1/S2 main support and solo/single/mixed/duplicate/seven-follower shapes. Each row boots this actual act, advances ordinary neutral inputs, invokes the semantic pit-death owner twice, requires exactly one life lost and replacement object/runtime owners on each real reload, and checks the current typed roster, CPU leader order, native P2 and camera width/focus after assembly. Nonempty outgoing live history must retire. No position, gameplay counter, checkpoint, destination or callback state is supplied to rescue the scenario.

After each title/fade/fresh-assembly release, the complete registered world is captured, advanced for 45 neutral logical ticks, restored immediately and replayed twice. Each forward tick checks P1 survival, unchanged lives and actual configured owners. Intrinsic intro control remains native-owned; this is not a forced unlock or a raw restore across the load. Physical pit traversal, physical post capture/respawn, completion edges and later mechanic lifetimes remain separate.

One coherent focused invocation qualified all eight acts: command session54147 on runtime `e57236d519a861c9fbc43ba867230793dbd6fb0d` plus this commit's nine test-only deltas, 1120 tests / 0 failures / 0 errors / 0 skips (each act 140/0/0/0), actual terminal exit0 at 13:42:47 BST (12:42:47 UTC), Maven 3m05s. Exact selection: `TestS3kAiz2EntryMatrix`, `TestS3kHcz2EntryMatrix`, `TestS3kMgz1EntryMatrix`, `TestS3kMgz2EntryMatrix`, `TestS3kCnz1EntryMatrix`, `TestS3kCnz2EntryMatrix`, `TestS3kIcz1EntryMatrix`, `TestS3kIcz2EntryMatrix`, each restricted with `#actualDeathReloadPreservesTheSupportedProductAndReplaysEachIncomingWorldTwice` in the comma-separated `-Dtest` selector. Command prefix: `env -u DISPLAY -u WAYLAND_DISPLAY ALSOFT_DRIVERS=null python3 tools/testing/maven_queue.py --lean -Dmse=off -Dopenggf.headless.gl=surfaceless-egl`; original absolute S1/S2/S3K ROM properties were supplied, followed by `test`. Entry rows were not rerun merely to repeat their unchanged evidence. This is finite lifecycle qualification, not complete act, native-pixel, strict-trace or arbitrary roster certification; combined smoke/integration/push remain lead-owned.


## Cork frame/table and fragment lifetime — 2026-10-14

This appends to the canonical matrix from `d13585237`, preserving its qualified
140 normal-entry/140 restart product records and their exact source limits.
Cork Init now stores the subtype nibble directly. `loc_2A816` uses pre-break
frame*4 to select `word_2A84C`'s high-launch suffix: native0/2/4/6/8 mapping
indices produce14/12/10/8/6 pieces. The bit4 small-floor frameA→B branch retains
the four-entry `word_2A884`; alternate-plane/signed-subtype admission is unchanged.
The original SST is piece0, sibling allocation stops on checked failure, and
native fractional motion, byte-copy priority and prior-render deletion restore
without ghost allocations.

Independent literal checkpoint tests cover those branches, partial pressure and
two-way recreation/two forward cycles. The retained `TestS3kIcz2CorkFloorRegression`
physical rolling-loop route passes within affected74672's607/0/0/0 on the owned
Cork source over `d8025e094`;111 structural/source/timing guards pass. This does
not rerun or expand the dated140-product qualifications. [Exact evidence](../../audits/trace/2026-10-14-s3k-monkey-dude-sst.md#cork-same-record-fragment-and-icz-table-follow-up).
Cork-specific physical contact/registered-world replay across all presets,
donors/rosters, whole-act completion/load/history and native pixels/audio remain
separate obligations; no ICZ strict sweep or full level certification is claimed.

## Entry replay input correction — 2026-10-17

`CanonicalEntryMatrixSupport.advanceEntry(fixture, row, frames, right)` passed its `right` flag as the second argument of `HeadlessTestFixture.stepFrame(up, down, left, right, jump)` in every committed revision from the helper's introduction in `a54c1a8ae` through `0197c5a5a`. The `#normalEntryAppliesTheProductionPresetAndEveryDeclaredParticipantThenReplaysTwice` runs recorded above on those sources therefore held **Down**, not Right, in each 45-frame capture/replay window, so a grounded P1 ducked in place instead of moving. Request 83519's uncommitted initial candidate cannot be inspected here; treat its replay input as unverified rather than as Right. Those records keep their original commands, sources and counts and remain evidence within that Down-held scope: actual start table, owners, survival, unchanged lives and full-world restore/replay equality. They did not exercise held-Right movement, the camera scroll it causes or the object placement that scroll admits. The restart products' post-release windows were already neutral and are not affected.

The helper now passes the flag as `right`. [`TestS3kCanonicalEntryRightInput`](../../../../src/test/java/com/openggf/tests/TestS3kCanonicalEntryRightInput.java) drives the same helper on native 320 solo Sonic in CNZ2, whose start is grounded on flat floor, and checks the production joypad path on each of 45 frames (Right held; Up, Down and Left absent; not crouching). It then requires P1 still grounded with `ground_vel` 45 × `$C` (`Sonic_Move` adds `Acceleration` for `button_right` in `Ctrl_1_held_logical`) and forward movement.

Corrected qualification, all on `0197c5a5a` plus this commit's test-only deltas (helper SHA-1 `49e31e0026db`), command prefix `env -u DISPLAY -u WAYLAND_DISPLAY ALSOFT_DRIVERS=null python3 <main-workspace>/tools/testing/maven_queue.py --lean -Dmse=off -Dopenggf.headless.gl=surfaceless-egl`, original absolute S1/S2/S3K ROM properties, then `test`:

- Eight-act entry selection: `-Dtest` lists `TestS3kAiz2EntryMatrix`, `TestS3kHcz2EntryMatrix`, `TestS3kMgz1EntryMatrix`, `TestS3kMgz2EntryMatrix`, `TestS3kCnz1EntryMatrix`, `TestS3kCnz2EntryMatrix`, `TestS3kIcz1EntryMatrix` and `TestS3kIcz2EntryMatrix`, each restricted with `#normalEntryAppliesTheProductionPresetAndEveryDeclaredParticipantThenReplaysTwice`, plus the first version of the input test. It finished at 02:02:24 UTC after a 193 s queue wait and 1m46s of Maven: 1121 tests / 1 failure / 0 errors / 0 skips. Every act passed 140/0/0/0 with held Right. The one failure was the input test's own premise. It first used MGZ1, whose Sonic start (ROM `$C0,$F00`) is airborne, so `ground_vel` stays zero while air control raises `x_vel` by 24 each frame. The test was moved to CNZ2; the helper was not changed.
- Revised input test with the helper restored to its `0197c5a5a` bytes: fails at Right frame 0 (`isRightPressed` false), 02:04:26–02:05:01 UTC, 1 test / 1 failure / 0 errors / 0 skips.
- Revised input test with the fix: 02:05:15–02:05:44 UTC, 1 test / 0 failures / 0 errors / 0 skips.

Death/reload products, combined smoke and integration were not rerun here. This requalifies the held-Right entry floor only; it is not act certification.


## Incoming synchronous retained16 handoff — 2026-10-17

ICZ R11 preserves559 known outgoing native pattern groups with current ICZ2
collision indices until the existing queued payload publishes all589 groups.
The independent component checks two forced whole-world restores/publication
replays within the new ICZ2 timeline. Initial77 focused cases and the later4
opaque-extent repair cases are separate source epochs, not one combined rerun.
Unknown688..717 remain absent until publication; async/cold/presentation builds
receive no new predecessor. [Exact sources, old-reds, commands and limits](s3k-icz-act1.md#r11-synchronous-known16-handoff-repair--2026-10-17).
No ICZ2 route, native pixel, full aux, physical death/reload or full-act claim follows.


## Ordinary solo Sonic boss-admission authoring frontier — 2026-10-21

A bounded input-only authoring bout on unchanged runtime
`7fbcfbd8a4597163390d5d813facec4c3e69a637` used direct `5/1`, native 320,
solo Sonic, donor off and explicit title-enabled `GameplayCaptureSession.Settings`.
All position, rings, checkpoint, emerald, clock, camera-fraction and reverse-gravity
setup fields were null/false. This admits the existing fresh assembly/title owners;
it does not import an ICZ1 world or a native trace. The ROM Sonic start
`$07E0/$0370` and placed boss record 340 (`$4490/$05B8`, ID `$BD`) remained controls.

Eleven exploratory branch requests produced 30 controller variants. One separate
uninterrupted 1800-input observation retained public loop/path/cork fields.
All 12 original Jupiter harness invocations passed 1/0/0/0 with no skips, but those
harness passes are **not route passes**: branches may stall or die. The best
proposal ends alive at `$22F5/$08EE` with 6 rings after 3821 inputs, before boss
placement/admission. One periodic-jump variant died at zero-based input 450.
No runtime omission was established; no new maintained boss-route consumer or
controller resource was promoted. Two fresh full-route witnesses, admission
rewind windows and the final route-class check were therefore not launched.

The real loop path marker 157 (`$2180/$0600`, subtype `$91`) switched C/D→E/F
at input 1709 in the observed prefix; actual corks 150/151 broke at 1724/1733.
Releasing Right through that drop let the next proposal reach the lower cave.
The remaining source-backed interaction question is actual ice cube 162
(`$2240/$08F4`) → ordinary rolling top landing/shatter → button 163
(`$2240/$08FC`, subtype 2) → trigger-mode collapsing bridge 165
(`$22C0/$0911`, subtype `$82`). `Obj_ICZIceCube`/`sub_8B3AA` requires saved
animation 2 and real standing contact; the button writes momentary trigger 2,
and `loc_20B40` latches that trigger in the bridge. This chain was not completed
or observed, and is not proof of a terrain-wall defect or an obligatory whole-act path.
The last checked restorable branch prefix is 2040 inputs of the lower-cave
proposal: alive `$221D/$08EE`, 6 rings, LEVEL, camera `$217D/$088E`; pending fresh
assembly and callback-bearing fade were rejected by the existing author tool.
Resume by replaying inputs from row 0, never by importing that checkpoint.

Useful input pairs, the exact temporary adapter source and an already-created
normal end PNG remain in the owned external task directory named in the dated
[completion plan](../../plans/2026-10-13-s3k-playable-completion.md).
Raw CSVs/PNGs other than that end still, temporary repository source/class and
owned Maven reports were consumed. This changes the authoring frontier only;
boss admission, fight/exit, incoming ICZ1 history, ordinary full-act completion,
other roster/donor/widths and native timing/pixels remain open.


## Ordinary cube/button2/bridge cold crossing — R2, 2026-10-21

The follow-up to the authoring frontier above reaches the actual lower-cave
interaction on unchanged production `7fbcfbd8a4597163390d5d813facec4c3e69a637`,
starting from docs-only `79103a4aa4cad48662cd32c521a325cc87869364`.
Only three additional controller policies were tried. The selected policy retains
all 2040 prior input rows, holds Jump before steering onto cube 162, releases
movement for the landing/bounce/button, then continues Right. The final 2292-row
proposal is an exact prefix of that policy, ending before the later enemy encounter.

Two fresh JVMs independently cold-replayed the final input, drawing every tick,
without capture/restore, authoring calls or gameplay seeds. Each original
`TestIcz2ColdRouteAuthor#coldWitness` passed 1T/0F/0E/0S. Both measured the same
placed-owner chain: cube 162 saved roll animation 2 top landing/deletion and native
`-$300` bounce at input 2095; actual button 163 riding/standing and trigger 2 at 2131;
the same bridge 165 first fell from Y 2321 to 2322 at 2183; P1 was grounded beyond
its stock `$50` right span plus player radius at 2276. After row 2291 P1 is alive,
grounded and control-released at `9023,2544`, moving right at 713, with 6 rings and
3 lives; camera `8863,2448`, same 5/1 world, native 320 solo Sonic/off.

The witness checks production script-compiler/BK2-loader equality for every row
and both pads, neutral P2/no Start/debug inputs, the unchanged 2040-row prefix,
and the final prefix against its original candidate. Explicit title-enabled
15-field Settings retain null/false gameplay setup fields. The input pair and
exact temporary witness source remain outside the repository; see the dated
[completion plan](../../plans/2026-10-13-s3k-playable-completion.md).

This is repeated ordinary gameplay evidence for this partial interaction/crossing,
not a runtime fix or maintained regression-test qualification. A maintained input
resource/consumer and the affected full-registry rewind spots are still pending.
No snapshot or newly admitted rewind checkpoint is retained. Boss admission,
combat/exit, full act, incoming ICZ1 history, roster/donor/viewport breadth and
native timing/pixel conformance remain open.


## Maintained ordinary partial crossing — 2026-10-21

[`TestIcz2ColdCubeBridgeRoute`](../../../../src/test/java/com/openggf/tools/TestIcz2ColdCubeBridgeRoute.java)
promotes the exact R2 2292-row script/BK2 as an ordinary partial-route consumer.
The independent packaging test checks all rows/both pads through the production
compiler/writer/loader, neutral P2/no Start/debug/state payload, full-file hashes
and the original 2040-row prefix digest. The route uses the same explicit
title-enabled native 320 solo Sonic/off direct 5/1 inlet, with all gameplay setup
fields null/false and normal drawing on every main and branch input. It checks
no death or life loss on every input; it permits the prefix's earlier hurt.

Ten 45-input whole-registry spots cover before/active/after path/corks
1664/1709/1724/1733/1778, cube approach/shatter/button 2040/2095/2131, bridge fall
2183 and the final crossing 2246→2291. Each compares all 60 registered keys on
immediate restore and two forward cycles, restores the external held-input
history, and rejects loads/mode changes/fresh assembly/callback-bearing fades.
Actual normal-update references and captured ObjectRefIds bind the placed owners;
equal class/coordinates are not used as identity across restore.

The original 35T/1F group failed the second restore at row 2040. An authorized
error-context-only method diagnostic (1T/1F) identified
`IczCrushingColumnObjectInstance.BottomDecoration`, raw ID `$AF`, child entry
slot 16, separately ObjectRefId slot -1/dynamicId 253. Its immutable birth spawn
Y/rawYWord changed from 2818 to 2817. Reconstruction now uses the captured spawn;
live drawing still follows `parent.y + $B0` (`loc_8A612`). A short independent
actual-manager component reconstructs twice after ordinary parent movement and
checks both the complete birth record and further live following. It is a
declared component fixture, not a second cold route.

The affected 107T/1F/0E/0S group completed all ten world windows and passed its
other 106 cases, including input packaging, 12 column controls, 8 cube, 11 button,
14 bridge and 60 required S3K core cases (both level-loading classes are included).
Its remaining failure exposed the new consumer's break/retirement confusion:
`isDestroyed` observed cork retirement at 1746/1758; public `isBroken` is the
actual break writer at the unchanged expected 1724/1733. Only that detector was
corrected; no runtime/input/timestamp or other assertion changed.

The corrected-detector route method (73490) still fails 1T/1F/0E/0S on cork151:
actual break1732 versus old expected1733, with all ten windows complete and the
requested cube/button/bridge/crossing observations unchanged. Retained observer
source shows that1733 came from attempt07, while this movie retains attempt09's
prefix; they first differ at1724 (Right versus neutral). That old data point did
not apply to this input. No runtime/input/timestamp fitting was performed.

After Root's bounded source/data review, only the cork151 expected movie datum
changes to1732; window1733 and all inputs/runtime/predicates remain unchanged.
The final exact route method (96349) passes **1T/0F/0E/0S**, with all ten 60-key
windows and 3642 normally drawn main/forward/replay inputs. It asserts actual
cube162 shatter/-$300 bounce2095, actual button163 standing/trigger2 at2131,
same placed bridge165 first fall2183 and grounded crossing2276. After input2291
P1 is alive, grounded and control-released at9023/2544, velocity713/0, rings6,
lives3 and camera8863/2448, with the original native320 solo Sonic/off roster.

Qualification combines that separately executed route pass with the affected
group's 106 unchanged passing cases; it is not a wholly green107-case invocation
or a full-suite result. The maintained partial interaction and these same-world
rewind spots are locally qualified on the pinned private-owner source; incoming
load/history boundaries and other configurations are not added.

The original failures and diagnostic remain recorded in the dated
[completion plan](../../plans/2026-10-13-s3k-playable-completion.md). This consumer
adds only this partial native 320 solo Sonic/off interaction and same-world replay.
Boss admission/combat/exit, full act, incoming ICZ1 history, roster/donor/viewport
breadth and native timing/pixel conformance remain open.

## Ordinary platform continuation capped before boss admission — R3/R4, 2026-10-21

On `8dee30daf3ed58bd8eaf39c52de5c7c0f6bf7942`, eight R3 and four R4 unique
finite input policies preserve every row and both pads of the qualified 2292-input
crossing. The explicit title-enabled native 320 solo Sonic/off direct 5/1 inlet,
null/false gameplay seeds and normal drawing remain unchanged. These are ordinary
controller proposals, not an extension of the maintained route qualification.
The exact policies, input/source hashes and original outcomes are in the dated
[completion plan](../../plans/2026-10-13-s3k-playable-completion.md#icz2-platform-continuation-r3r4--capped-ordinary-frontier-2026-10-21).

R3's best proposal dies after row 3368 at X12085. Its reached prefix 3265 ends after
row 3264 at `11914,2737`, grounded, alive, unhurt, zero rings, velocity 1536/0,
camera 11754/2626. R4 cold-replays that prefix and binds the actual selected
riding/standing receiver to ROM placement 226, ID `$B0`, subtype 6, rawY 2774/current
Y2776. A is released; the native `Sonic_Jump` press/headroom owner decides the
fresh jump. `byte_89FB2` selects routine `$0E` for subtype 6; `loc_8A178/192` sinks
the platform while stood on. No collision query is rerun to choose an input.

R4's 12- and 30-input Right+A holds reach Special Stage mode at rows 3570/3569,
respectively, without seeing the placed boss. The 12-input proposal has actual
riding/standing contact with a path-follow platform at X12480 on rows 3363–3375;
riding ends after 3376. Static ROM placement 245 is `$B0`/subtype 6 at 12480/2772, but that
later receiver's placement lineage was not retained. Likewise, static giant-ring
placement 256 at 12736/2888 is source support for the nearby entry branch, **not**
a retained selected-ring receiver. The best movie proposes 5065 rows but executes
only 3571; its remaining tail is unqualified. Both pads round-trip through the
production compiler/writer/loader, with P2 neutral and both prior prefixes exact.

Two author invocations each finish **1T/0F/1E/0S**: the world/mode guard
refuses the next restore after Special Stage entry. Only the untried policies are
then run from fresh cold prefixes; no restore crosses the boundary. The final
single-policy harness passes 1T/0F/0E/0S, not a boss route. All four R4 policies
are consumed, and no boss-admission qualifier is launched. The delayed two-Right
policy does not prove a grounded fresh jump.

The next source-supported question is a fresh ordinary jump while still riding
the later sinking platform, before falling into the giant-ring corridor. A new
checkpoint's actual ground/standing/press history, lineage and restorability
must first be measured under new authority; no saved state or fitted frame is an
inlet. No runtime omission or fix is proved. The maintained 2292 partial crossing
stays qualified; boss/full-act, incoming history, broader products and native
physical timing/pixels remain open. Useful external proposals, adapter sources
and existing normal PNGs are named in the Plan; raw diagnostics are consumed.

## Ordinary later-platform fresh jump — R5, 2026-10-21

On `b078214e74ddbcb393cbc0173fd8c74055b0dadb`, four finite ordinary policies
preserve every row through 3370 of R4's actually reached input and the complete
2292-row maintained crossing. Each cold-replays the same explicit title-enabled
native 320 solo Sonic/off direct 5/1 inlet with null/false gameplay seeds and
normal drawing. Production author/loader roundtrips and all-row checks retain
neutral P2. This is controller exploration, not a maintained route extension.

The actual checkpoint after input 3370 has P1 `12491,2739`, grounded, standing,
alive and unhurt, with released jump and controls, LEVEL mode, no pending fresh
assembly and fade NONE. Its selected sinking platform is now bound by the public
live query: spawn `12480,2778,$B0,6`, rawY2772/layout 245, and ObjectRefId
`slot=-1,generation=0,spawnId=245,dynamicId=456,DYNAMIC`. The captured receiver
record and lineage agree after restore; static placement245 alone is not the
identity. All four policies genuinely jump at3371, airborne with Yvelocity −1664.

| Right+A hold, then Right | Actual outcome | Original author request |
|---|---|---|
| 4 inputs | SpecialStage at3597, `12712,2908`; 3598 rows executed | 1T/0F/1E/0S; mode guard refuses next restore |
| 8 inputs | SpecialStage at3600, `12713,2908`; 3601 rows executed | 1T/0F/1E/0S; mode guard refuses next restore |
| 12 inputs | LEVEL death3850, `13685,2521`; 3851 rows executed | 1T/0F/1E/0S; death guard refuses next restore |
| 20 inputs | LEVEL death3850, `13685,2522`; 3851 rows executed | 1T/0F/0E/0S; final single-policy harness only |

Only untried policies start from fresh cold prefixes after a guard error. No
restore crosses a real mode/load/death boundary. Every proposal has 5171 rows;
its unexecuted tail is not reached-state evidence. The longer holds pass the
ring corridor and retain actual selected spring259, cubes271/274, monitors272/275 and
tension-platform285 contacts. Both are last alive at3849, `13685,2515`, airborne;
the actual death writer is unretained. No runtime omission or fix is inferred.

No placed boss is observed and no fresh uninterrupted qualifier is launched.
The final harness pass is **not route qualification**. The dated
[completion plan](../../plans/2026-10-13-s3k-playable-completion.md#icz2-later-platform-exit-r5--four-policy-cap-2026-10-21)
records all inputs, source/hash pins, selected lineage and retained normal images.
The maintained 2292 movie, strict oracle and its qualification remain unchanged.
Boss/full-act, incoming history, roster/donor/viewport breadth and native
timing/pixels remain open. A future checkpoint before platform285 releases its
rider still needs actual ground, fresh-press and restorability evidence.

## Object pipeline optimization — 2026-10-22

ICZ frost child ordering retains native lifetime/replacement and rewind ownership while
removing repeated query/order work. See the [performance evidence](../../audits/performance/2026-10-22-object-pipeline-performance.md)
for exact focused commands, results and structural counts. This local component
change adds no cold-route, donor/roster, viewport, native-picture or lifecycle
product beyond the obligations already recorded above.


## Post-results transition music (2026-11-02)

The retained post-results owner restores the apparent act's level music once
before the outgoing corridor/cutscene. `TestS3kPostResultsMusic` checks the
results gate, the single music request and subsequent dispatches; existing boss,
cutscene and rewind checks cover surrounding lifecycle behavior. This bounded
request check does not certify audible synthesis, whole-route timing, or broader
donor/team/viewport and rewind matrices; inherited obligations remain open.

## Snow piles and freezer rescues with donated movement

`TestS3kIczSnowPileObject` drives Sonic 1 into the placed pile at
`($131D,$5DE)` with a short run-up, then rolls to shatter it below the stock
`$600` threshold. The object cases cover the native charge byte,
foreign animation aliases and the low-speed grounded-roll restriction.
`TestS3kIczFreezerObject` checks that an aliased pose cannot rescue a captive
and that a descending roll can. Full donor routes remain open.

## Frost capture around the bottom solid (2026-12-02)

`TestS3kIczEndBossObject#newlyActiveFrostPuffCapturesOnItsSideOfTheBottomSolid`
checks the transition into the active raw-animation range with the puff
on either side of the bottom solid's slot. `loc_7205E`
(sonic3k.asm:151054-151065) animates first and tests the updated offset
in the same dispatch. The test checks Tails' freeze pose and ice-block
allocation after the source puff, including the earlier case before any
bottom-solid callback. The Sonic+Tails slice exercises both orders in the
arena and observes the ice blocks' first movements.

`TestS3kIczEndBossObject#frostPuffKeepsItsSlotUntilTheDeleteDispatch`
checks the end of the native raw animation. `loc_84600`
(sonic3k.asm:177706-177711) calls `Go_Delete_Sprite`
(sonic3k.asm:179227-179231), which installs the delete routine for
the next dispatch. The slot stays reserved until that dispatch. The
slice measures the effect on the floor-probe phase of spilled rings.

### Results control while standing on a monitor (2026-12-03)

`Monitor_ChkOverEdge` (sonic3k.asm:40640-40659) keeps the standing
bit for a grounded rider inside the monitor's half-open horizontal
span. The continued carry reaches `loc_1E1CA`
(sonic3k.asm:41712-41727), where signed object control suppresses the
position writes. The focused regression checks retained standing and
both position fractions during results control, release at the right
edge, and rejection of a new signed-control landing.

## Sinking platform rebound and camera dispatch (2026-12-03)

`TestS3kIczPathFollowPlatformObject#subtypeSixSinksWhileRiddenThenReboundsToStartY`
checks two sink and rebound cycles. `loc_8A1C6`
(sonic3k.asm:187729-187732) restores the saved integer Y while retaining
the fraction and velocity. `loc_8A1A2` (sonic3k.asm:187714-187717) clears
velocity when the rider leaves to start the next rebound. The first 1/8-pixel
step in that second rebound can therefore leave the solid at the same
integer Y, which determines whether it corrects a nearby jumping Tails.

`sub_8A3C4` (sonic3k.asm:187958-187971) replaces the fast scroll request
in each path-follow platform's slot and sets it again only for a moving
platform with P1 standing. The focused camera cases exercise the P1/P2
distinction and a stationary platform clearing the preceding slot's request.
The existing route, presentation, and donor obligations remain open.

## Placed freezers and the act transition

On 16 December five IceCap replays passed with the placed freezer and
first-fragment changes. [Act 1](s3k-icz-act1.md#freezer-activation-and-penguinator-contact-16-december-2026)
records the counts and the separate capsule dependency. The samples
span the level recordings. They do not isolate every Act 2 placement
or the end boss's own frost children. The existing boss and camera
obligations remain open where recorded above.

## An offscreen rider on the sinking platform (16 December 2026)

The Sonic and Tails recording for both acts reaches a sinking platform
at X 12,480 in Act 2. On `6449a3b9e5` both players had the recorded
position, fractions, velocity, inertia, angle, routine and status.
That still left a platform movement error.

* Tails lands on the returning deck at row 17,124. When the deck
  reaches Y 2,772 at 17,141, Tails still has the second player's
  standing bit set. The cartridge enters the sink routine on the
  next turn. The position increases by one on each following turn.
* The object in cartridge slot 28 reached Y 2,778 and 2,781 at 17,148
  and 17,151. The engine's slot 9 stayed at 2,772. The player stayed
  at 2,818. The difference is in the deck.
* `SolidObjectFull` (sonic3k.asm:41045-41054) can skip the second
  player without clearing the platform's standing bit or carrying
  the player. `loc_8A178` and `loc_8A192` (sonic3k.asm:187693-187717)
  use either standing bit before that check. The shaking variant at
  `loc_89FB6` (sonic3k.asm:187506-187515) uses only the first.
  When contact runs again and the rider has left the deck,
  `loc_1DC98` (sonic3k.asm:41075-41080) clears that rider's bit.
* `TestSolidObjectManager.iceCapPlatformReadsItsOwnStandingBitsBeforeCheckingTheRiders`
  covers the two triggers, the skipped second player, the first active
  miss and the turn that starts the rebound. It uses the real collision
  pass. It does not check every offscreen position or a wider camera.
* On `2e18695232` the Sonic and Tails `icz` recording had 39
  mismatches in 1,459 comparable positions of this platform while
  supporting a player. A replay with the standing-bit change and
  the independent Wing Fortress and Sky Sanctuary fixes matched
  all 1,459, including 258 for Tails. In slot 28 the deck reached
  Y 2778 on row 17148 and 2781 on row 17151. Match by the live
  supporting object. In 180 cases its slot number differed.

## Rewind during arena entry

`TestS3kEndBossCameraGateRewind` restores the IceCap boss before and
after the camera locks. The remaining approach, boss routine, music
and camera bounds must match an uninterrupted run. The test scripts
the camera path and stops before defeat.
