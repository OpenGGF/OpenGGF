# S3K Carnival Night Act 1 coverage matrix

[Recorded route, December 2026](../trace/2026-12-14-five-game-trace-validation.md).
The miniboss approach installs its wait before the start routine runs. Slot
order determines the first pass of the top and the scrolling controller.

Selection update (2026-10-27): routine canonical entry/reload checks cover supported
axis pairs; bonus transitions retain their existing pilots. Full Cartesian
products are explicitly manual `exhaustive-audit` coverage, excluded from routine
and release gates. Historical exhaustive qualifications below are unchanged and
are not renewed by a routine pass. See the [selection record](../../research/2026-10-27-local-validation-cost.md).


Canonical binding: `S3K_CARNIVAL_NIGHT_1`, engine zone 3/act 0, ROM `$0300`, S3KL object set.
Edges: MGZ2 incoming full entry; CNZ2 outgoing structural/results handoff.
Character routes: Solo Sonic has a native temporary Tails carry-in; an incapable first configured follower retains its ordinary role alongside that intrinsic carrier. Configured teams retain all of their followers. Literal carried-P1 mappings borrow host-ROM presentation resources while the script owns them, then return to configured donor resources. Tails and Knuckles have distinct entry and progression contexts.

Status: in progress. The bounded normal-entry and graph floor below is qualified; the act is not certified.
Supported production presets are 320/352/400/528/800 via `WidescreenAspect` and `resolveDisplayAspect`. Configured main/donor support is off×{Sonic,Tails,Knuckles}, S1×Sonic and S2×{Sonic,Tails}. `LaunchProfile.sanitizedFor` owns configured fallback; script-created NPCs have their own native registration/art authority. Configured comma rosters are uncapped by `ActiveGameplayTeamResolver.parseConfiguredSidekicks`; pair, mixed, duplicate and declared large-roster examples do not establish a maximum.

This act additionally qualifies solo Sonic at every preset with off/S1/S2 donation, plus the supported configured pair at each preset/donor (S1 Sonic follower, otherwise Tails). Natural NPC flyoff, recreation and reverse absence are separate checks; native 320/S1 also checks scene retirement and subsequent art refresh. The native scripted carrier is not a configured donor participant. The initial native/default binding covers all three solo mains at 320; the finite product follow-up extends that floor. The 140 finite normal-entry products below now qualify all five production presets, supported main/donor pairs and solo/pair/mixed/duplicate/seven-follower examples. Independent actual death/reload now qualifies the same 140 supported products. Other entry mechanisms, physical posts, mechanic-specific authority and route composition remain separate obligations. Raw 512/640 injection, when used by older local tests, is custom geometry evidence rather than production-preset coverage.

## Cylinder rider ownership — 2026-10-29

An inactive cylinder unloading no longer releases a player held by a different
cylinder. The ROM-backed CNZ replay's first divergence advances from frame
10691 to frame 17322; four miniboss checks also pass where the earlier sweep
failed. Four replay-class cases remain failing, including the primary replay.
The cylinder unit tests and CNZ mechanism/player-reference rewind checks pass;
this does not qualify complete routes or the remaining configuration products.

## Act 2 reload camera bounds — 2026-12-01

The ROM-backed `TestS3kCnzAct1EventFlow#cnzDoTransitionAppliesRomCoordinateRemapImmediately`
runs the production reload and checks all four shifted bounds after camera
easing. `cnzPostTransitionStartsRomAct2LevelSizeGradualAfterTitleCardHandoff`
covers holding the arena until title completion and starting the gradual
camera workers on the following object pass. Both passed in the 17-case
event selection. The
[title handoff checkpoint](../../../status/trace-frontier-log.md#cnz-title-completion-and-first-camera-worker-dispatch)
records the confirmed opening cadence in both replays and their next
camera divergence at the Act 2 Knuckles cutscene. The standalone Sonic and
Tails segment still diverges at frame 2695, and the existing route and
configuration coverage gaps still apply.

## Obligations

| Obligation | Contract / existing binding | Current evidence and shortest remaining action |
| --- | --- | --- |
| ENTRY / CAMERA: normal character start and current focus | `Sonic_Start_Locations` / `Knux_Start_Locations`; [`TestS3kCnz1EntryMatrix#normalEntryAppliesTheProductionPresetAndEveryDeclaredParticipantThenReplaysTwice`](../../../../src/test/java/com/openggf/tests/TestS3kCnz1EntryMatrix.java) | 140 supported products: actual host-ROM start table, all resolved production widths, typed admitted roster/ordered CPU leaders/current native P2 and camera focus, decoded current mappings and unchanged P1 lives. This is a fresh entry floor, not every intro/alternate-entry mechanism. |
| REWIND: normal entry world | Complete registered-world capture/restore and 45 ordinary Right-input frames twice; all title-card pattern bytes compared by content | Qualified for all 140 finite products. Held Right is requalified by the 2026-10-17 input correction below; the 2026-10-14 runs held Down. No P1 death or hidden life loss is permitted. This does not certify later event/interaction/child lifetimes or cross-load history policy. |
| OBJECT / PRESENT / REWIND: native solo-Sonic carrier | `loc_68D8` creates `Obj_Tails`; `loc_13A10` first arms routine $C, next dispatch writes x_vel $100; `loc_140AC` naturally clears offscreen P2 | 15 preset×donor cases qualify native typed CPU/P2/leader ownership and host-ROM body/palette/dust/tail source; 15 more restore the naturally deleted carrier and reverse to actual absence. No native pixel comparison is claimed. |
| LOAD / REWIND: script roster retirement and configured donor controls | Explicit engine-only native-scripted registration; immutable role restored by recreation factory or internal retired-roster binding | 1 native 320/S1 scene-retirement/refresh case; 15 configured pair controls preserve configured follower donor body/palette data; the carried P1 temporarily uses the host bank required by the literal mapping owner. No public snapshot or Mod API shape changes. |
| PRESENT / REWIND: literal carried-P1 mappings and resource return | `sub_1459E` / `Tails_Carry_Sonic` / `AniRaw_Tails_Carry` write $91,$90,$92 with their raw timer; [`TestNativeCarriedPlayerArtBinding`](../../../../src/test/java/com/openggf/tests/TestNativeCarriedPlayerArtBinding.java) | 3 off/S1/S2 native-320 lifecycle vectors capture active carry, the final native pose after P2 release, ordinary resource return, and reverse restoration before first attachment twice. A fourth vector preserves a distinct later script resource owner. Physics/rules/powered-controller identities remain unchanged. Other powered, donor-character and manual-carry products remain independent obligations. |
| OBJECT / REWIND: carry, tubes, cylinders, fans and teleporter | `TestS3kCnzSoloCarryInHeadless`, `TestS3kCnzCarryHeadless`, `TestS3kCnzTubeTraversalHeadless`, `TestS3kCnzMechanismRewind`, `TestS3kCnzLocalMechanicsRewind`, `TestS3kCnzTraversalPlayerReferenceRewind` | Existing local contracts. Constructed mechanism tests do not establish every production placement or complete configuration products. Listed bindings were setup-inspected, not independently rerun as a whole in this slice. |
| LOCAL: Tails' grounded carry release | `loc_14016`, `loc_1446A`, `loc_14534`, and `Tails_FlyingSwimming` | `TestSidekickCpuControllerCarry` checks the CPU and post-movement cooldown writes. `TestS3kCnzCarryHeadless` checks the release pose, the single `+$08` step, odd-frame flight timer and on-screen flight sound request in the paired intro. `TestS3kCnzSoloCarryInHeadless` checks the solo carrier skips the later cooldown tick. Native audiovisual output beyond that local window remains a separate obligation. |
| BOSS / EVENT / CAMERA: miniboss tunnel and scrolling arena | `TestS3kCnzMinibossArenaHeadless`, `TestS3kCnzMinibossHeadless`, `TestS3kCnzAct1EventFlow`; [`TestS3kCnz1MinibossCompletionEdge`](../../../../src/test/java/com/openggf/tests/TestS3kCnz1MinibossCompletionEdge.java) | Local unit/event contracts plus five fixed-input positioned-inlet products reach real placed boss → four top-on-open-coil hits → defeat → scrolling/FG refresh → sign/results → released CNZ2. See the bounded qualification below. Cold routes and native timing/rendering parity remain open. |
| LOAD / REWIND: results/title lease and CNZ2 publication | `TestS3kCnzAct1EventFlow#productionCnzReloadCarriesTheResultsTitleOwnerUntilTitleCompletion`, `#productionCnzCarriedTitleOwnerRewindsAtEveryOwnershipBoundary` | Actual local production resource/title ownership boundaries, reached from explicit post-boss state; not a cold act route. Listed bindings were setup-inspected, not independently rerun as a whole in this slice. |
| LIFE / LOAD: physical post, actual death/restart and incoming/outgoing worlds | Native checkpoint/death/reload owners and the edges listed above | All 140 supported preset/donor/main/roster products are qualified by `TestS3kCnz1EntryMatrix#actualDeathReloadPreservesTheSupportedProductAndReplaysEachIncomingWorldTwice`: two actual deaths/reloads, exactly one life lost per restart, new world owners, outgoing live-history retirement, restored current roster/camera and two complete-world 45-frame restore/replay cycles after each released destination. Physical post activation and incoming/outgoing route edges remain separate obligations. |
| PRESENT: actual viewport, palette/scroll/plane and audio | Act-owned ROM art/AniPLC/AnPal/event and music/SFX owners | Decoded playable source is checked at entry. One current native320 NTSC paired carry spot matches the independently normalized body/playfield rectangles; corrected S1 before/after bodies have equal raw-state rows. PAL, other scenes, viewport edges and native audiovisual timing remain separate bounded native/GPU obligations. |
| ROUTE: representative completion and compatibility axes | Authentic entry→mandatory mechanics→boss/results→released next state | Complete character-route composition, every preset/donor axis and applicable team-shape traversals remain open; short entry is not route certification. |
| ORACLE: timing-sensitive native behavior | Existing CNZ trace bindings and [frontier log](../../../status/trace-frontier-log.md); no new strict trace run in this slice. | Preserve each owning strict-ledger result/source. Comparison rows do not supply gameplay; no strict trace or conformance sweep was run here. |

## Qualification — 2026-10-14

Base/runtime lineage: `5b2ff8e78`; branch tip before this slice `390ebd765`, plus this commit’s explicit native-scripted art owner and test. Worktree `.worktrees/ai-s3k-parity-hpz`, Java 25.0.4.1, all three original ROMs by absolute path, `env -u DISPLAY -u WAYLAND_DISPLAY ALSOFT_DRIVERS=null`.

`python3 tools/testing/maven_queue.py -Dmse=off -Dopenggf.headless.gl=surfaceless-egl "-Dtest=TestS3kCanonicalEntryLifecycle,TestLevelPlayableArtInitializerModArt,TestDonorTailsTailBanks,TestSpriteManagerRewindCapture,TestS3kCnzSoloCarryInHeadless,TestS3kAiz1SkipHeadless,TestSonic3kLevelLoading,TestSonic3kBootstrapResolver,TestSonic3kDecodingUtils"` with `-Ds3k.rom.path`, `-Dsonic1.rom.path`, `-Dsonic2.rom.path`, then `test`: request 31958 completed 10:58:41 BST (09:58:41 UTC), 169 tests/0 failures/0 errors/0 skips, Maven 37.197 s. The new class contributes 70 cases/0/0/0 (7.070s); these are bounded focused checks, not broad smoke/full-suite certification. No integration/push is claimed by this local record.

The first 39-case request 14562 completed 39/5/0/0: every S1 CNZ carrier row had a null renderer; the other 34 cases passed. `loc_68D8` requires native Obj_Tails, while the configured S1 art provider correctly has no Tails. Removing the NPC or broadening configured S1 admission was rejected. Explicit per-scripted-participant host art fixes the measured failure without changing configured donor policy or gameplay physics. Request 49659 then stopped at test compilation (a new checked-exception declaration), so executed no tests; 31958 is the coherent qualification after that test-only correction.

## Literal carry resources follow-up — 2026-10-14

The finite CNZ entry expansion exposed S1 P1 mapping145 ($91) against its 88-frame donor bank. Replacing the raw native pose with a fallback donor animation was rejected: `AniRaw_Tails_Carry` owns the mapping bytes and shared timer. The reusable internal resource binding borrows host body/palette/animation resources, retains the last native pose until an actual ordinary mapping publication, and restores configured resources without changing gameplay/controller RAM. Its internal adapter captures ACTIVE and RETURN independently of public player/object snapshot shapes; inactive bindings retire and cannot overwrite a later script owner.

Base `6e9d951aa` plus this slice. The first owner/neighbor gate completed 156/0/0/0 at 11:41:36 BST (10:41:36 UTC). A subsequent entry/consumer gate exposed 8 component-fixture errors because a new bridge directly read a mocked manager field; dispatch through the existing manager abstraction corrected them (61/0/0/0 at 11:46:44 BST). Final handoff/art qualification: `env -u DISPLAY -u WAYLAND_DISPLAY ALSOFT_DRIVERS=null python3 tools/testing/maven_queue.py --lean -Dmse=off -Dopenggf.headless.gl=surfaceless-egl "-Dtest=TestDonorTailsTailBanks,TestNativeCarriedPlayerArtBinding,TestPlayableSpriteAnimation,TestS3kCanonicalEntryLifecycle"` with all 3 original absolute ROM properties, then `test`: request92212 completed 132 tests/0 failures/0 errors/0 skips at 11:57:02 BST (10:57:02 UTC), Maven 1m22s. The new owner class contributes 4 cases; the existing canonical class 70. These are scoped focused results, not broad smoke or an act certification.

Native320 NTSC screenshot spot: candidate engine frame 80, driven only by the ordinary complete-run BK2 slice starting 131870, matches native movie 131950 at P1 (109,1662), P2 (109,1634), camera (0,1529), mapping 144. Independently inspected PNGs have 0/3744 differing 3-bit Genesis pixels in carry-body rectangle (84,84)-(136,156) and 0/48000 in the playfield rectangle (0,48)-(320,198); score/lives HUD differs. Native reference: `$OGGF_CAPTURE_ROOT/hpz-bring-up/native/probe-cnz`, verified ROM SHA-1 CFBF98C36C776677290A872547AC47C53D2761D6 and BK2 SHA-256 ad40fb0b0a74fa12b08ab71b2e48a7455b388d14f43f4cded502ac4a15d1b3c0. Engine command, exact jar/source/input hashes, UTC child intervals, PNG/CSV identities and rectangles are under `$OGGF_TASK_ROOT/cnz-carry-art-and-visuals/`. The immutable image jar is the earlier 156-qualified candidate (SHA-256 6d30d16e9974413895c9e5709fdf755580cae4393297e1355277ea7ba6de4abc), before the independent component/handoff corrections. This one spot is not PAL/wide/donor or blanket native-pixel parity. S1 before/after attempts missed the intended carry owner because of late capture-host donor registration and remain failed visual setup; a separate host correction owns that follow-up. RAM zone $1701 alone also proved insufficient to identify a displayed sanctuary: the inspected 292900 reference still showed Blue Sphere, and later frames showed results.

## Finite normal-entry products — 2026-10-14

The independent per-act class above supplies 140 distinct rows: native 75, S1 Sonic 20, S2 Sonic 25 and S2 Tails 20, each spanning 320/352/400/528/800 production presets. Solo, supported single follower, mixed two, duplicate two and declared seven-follower examples deduplicate only when donor character support makes rows identical. Unsupported follower names are explicitly substituted by the generator's declared Sonic intent; that is not a menu fallback or a participant cap. Every admitted identity and CPU leader is checked at entry and every ordinary/replay step. Two full-world restore/45-frame forward cycles remain in the same loaded world.

The eight-act/animation-consumer request 83519 on `6e9d951aa` plus the initial carry-art candidate completed 1186 tests/1 failure/8 errors/0 skips at 11:44:40 BST (10:44:40 UTC), Maven 1m53s. All seven other acts passed their 140 rows (CNZ1 also passed 3 native mixed/duplicate/seven-follower carry-authority vectors). AIZ2 passed 139/140; its S2-Tails/800/seven-Sonic case reordered player refs 3/5 in AutoSpin's unordered identity map during immediate restoration. Separately, 8 mocked art-manager consumers exposed a bridge-dispatch setup issue, corrected by the carry slice and its 61-case gate. These consumer errors do not erase the completed per-act rows and are not described as a green invocation.

After qualified carry art `a54c1a8ae`, Root's collision dependency `eea476471` and canonical player-key map capture dependency `e77b387a3` were adopted as `6c5ae479d`/`cacd63b77`. The valid-source follow-up request 30705 completed 163/0/0/0 at 12:06:02 BST (11:06:02 UTC), Maven 1m23s: AIZ2's complete 140 rows, player-reference codec 5, AIZ2 object codec 3, object-manager snapshot 11 and carried-art/handoff 4. Its exact selector is `TestS3kAiz2EntryMatrix,TestRewindPlayerReferenceCodecs,TestNativeCarriedPlayerArtBinding,TestAiz2ObjectRewindCodecs,TestObjectManagerRewindSnapshot`. All use the local queued lean wrapper, `-Dmse=off`, surfaceless EGL, unset DISPLAY/WAYLAND_DISPLAY, null OpenAL and original absolute S1/S2/S3K ROM properties. An earlier dependent request was accidentally submitted during dependency prose conflicts and was canceled at compilation with exit 130; it executed no tests and earns no behavioral credit.

Thus 1120 distinct normal-entry rows are qualified through retained 980 unaffected rows and the repaired AIZ2 source's 140, with explicit source scope; this is not one pristine 1120-case green run. No current native pixel, strict trace, physical post, death/reload, incoming/outgoing lifecycle or whole-act completion claim follows from this entry product. The listed remaining mechanic, route and presentation obligations stay open.

## Capture-host donor entry follow-up — 2026-10-14

The failed S1 screenshot setup above was not evidence that the carried-art repair was inert. `HeadlessGameBoot` reset the donor, loaded the native entry, then `GameplayCaptureSession` replaced P1 late; CPU/event bindings still pointed to the original actor. The configured donor is now initialized after subsystem reset and before the original roster/load, matching the existing Engine gameplay sequence. The late fallback remains available. No position, physics, animation RAM or controller input is patched to rescue the capture.

On composed parent `a1feced93` (Root `c92dae73a` plus owned entry products), request 70710 ran `TestGameplayCaptureDonorEntry,TestGameplayCaptureSmoke,TestGameplayCaptureDataSelectLaunch,TestStandaloneHeadlessBoot,HeadlessGameBootTest,TestGameplayCaptureFreshLoad,TestGameplayCaptureSkippedTitles,TestHeadlessGameBootAudioIdentity`: 49 tests/0 failures/0 errors/0 skips, completed 12:14:38 BST (11:14:38 UTC), Maven 1m18s. Local lean wrapper, `-Dmse=off`, explicit surfaceless EGL, unset DISPLAY/WAYLAND_DISPLAY, null OpenAL and all 3 original absolute ROM properties were used. The new 28 configurations cover supported donors/mains and solo/pair/mixed/duplicate/seven-follower examples at native 320, checking the actual capture's first ROM assembly, stable current P1/camera, every CPU leader, native NPC/art role and literal carried mapping. The 21 existing controls retain default boot, native title/data-select, fresh load, omitted title, visible rendering and audio behavior. This is a separate host qualification, not PAL/wide or full campaign coverage. Corrected S1 before/after PNGs and the independent frozen-camera guard remain follow-ups until their actual capture identities are inspected.

## Independent actual restart floor — 2026-10-14

[`TestS3kCanonicalDeathLifecycle`](../../../../src/test/java/com/openggf/tests/TestS3kCanonicalDeathLifecycle.java) independently boots this actual act binding, native 320 solo Sonic, then invokes the production pit-death owner twice. It writes no position, clock, ring, life, checkpoint or destination state. Each real `GameLoop` reload replaces the object/runtime owner, costs exactly one life, restores the current typed roster, resolved camera width and P1 focus, and retires nonempty outgoing live history. Title/fade/fresh assembly release is required separately from any intrinsic intro control. Each released same-world destination has immediate full-registry restoration and two 45-frame neutral forward cycles; no raw snapshot crosses the load.

Qualified source: `5d334596e` (includes early donor boot, frozen native camera and single production fade ownership) plus this commit's private dead-main mask correction and the two new death test classes. Queued lean request 40522 completed 12:59:51 BST (11:59:51 UTC), Maven 1m16s: 247 tests / 0 failures / 0 errors / 0 skips. The eight-act floor contributes 8 cases; `TestMainDeathVerticalWrap` contributes 18 literal main-motion/real-roster/live-mask cases; existing death/radius/movement/CPU rewind, reverse-gravity and S1 LZ3 wrap neighbors contribute 221. Command: `python3 tools/testing/maven_queue.py --lean -Dmse=off -Dopenggf.headless.gl=surfaceless-egl "-Dtest=TestMainDeathVerticalWrap,TestDeathRestartRoutineParity,TestDeathRadiusTransition,TestS3kCanonicalDeathLifecycle,TestS3kReverseGravityBoundary,TestS1Lz3VerticalWrap,TestPlayableSpriteMovement,TestSidekickCpuControllerRewindCapture"`, original absolute S1/S2/S3K ROM properties, then `test`; DISPLAY/WAYLAND_DISPLAY unset and `ALSOFT_DRIVERS=null`.

This is the independently executed native 320/Sonic restart floor, not the remaining finite lifecycle cross-product, physical pit traversal, post activation, route completion, native pixels or a strict trace sweep. Shared-change smoke, integration and push remain lead-owned and pending. The [MGZ1 record](s3k-mgz-act1.md#native-main-death-wrap-owner-correction-2026-10-14) retains the measured gameplay blocker and rejected partial repair.

## Finite actual restart products — 2026-10-14

[`TestS3kCnz1EntryMatrix#actualDeathReloadPreservesTheSupportedProductAndReplaysEachIncomingWorldTwice`](../../../../src/test/java/com/openggf/tests/TestS3kCnz1EntryMatrix.java) reuses the separately qualified production death driver, independently of the normal-entry method. The same 140 supported rows cover all five resolved production presets, native/S1/S2 main support and solo/single/mixed/duplicate/seven-follower shapes. Each row boots this actual act, advances ordinary neutral inputs, invokes the semantic pit-death owner twice, requires exactly one life lost and replacement object/runtime owners on each real reload, and checks the current typed roster, CPU leader order, native P2 and camera width/focus after assembly. Nonempty outgoing live history must retire. No position, gameplay counter, checkpoint, destination or callback state is supplied to rescue the scenario.

After each title/fade/fresh-assembly release, the complete registered world is captured, advanced for 45 neutral logical ticks, restored immediately and replayed twice. Each forward tick checks P1 survival, unchanged lives and actual configured owners. Intrinsic intro control remains native-owned; this is not a forced unlock or a raw restore across the load. Physical pit traversal, physical post capture/respawn, completion edges and later mechanic lifetimes remain separate.

One coherent focused invocation qualified all eight acts: command session54147 on runtime `e57236d519a861c9fbc43ba867230793dbd6fb0d` plus this commit's nine test-only deltas, 1120 tests / 0 failures / 0 errors / 0 skips (each act 140/0/0/0), actual terminal exit0 at 13:42:47 BST (12:42:47 UTC), Maven 3m05s. Exact selection: `TestS3kAiz2EntryMatrix`, `TestS3kHcz2EntryMatrix`, `TestS3kMgz1EntryMatrix`, `TestS3kMgz2EntryMatrix`, `TestS3kCnz1EntryMatrix`, `TestS3kCnz2EntryMatrix`, `TestS3kIcz1EntryMatrix`, `TestS3kIcz2EntryMatrix`, each restricted with `#actualDeathReloadPreservesTheSupportedProductAndReplaysEachIncomingWorldTwice` in the comma-separated `-Dtest` selector. Command prefix: `env -u DISPLAY -u WAYLAND_DISPLAY ALSOFT_DRIVERS=null python3 tools/testing/maven_queue.py --lean -Dmse=off -Dopenggf.headless.gl=surfaceless-egl`; original absolute S1/S2/S3K ROM properties were supplied, followed by `test`. Entry rows were not rerun merely to repeat their unchanged evidence. This is finite lifecycle qualification, not complete act, native-pixel, strict-trace or arbitrary roster certification; combined smoke/integration/push remain lead-owned.

## Correct-host inspected carry screenshots — 2026-10-14

The separate early-donor boot (`79630ebdb`), native frozen-camera (`4fd998fa9`, adopted `738dc9fec`) and single-fade ownership (`8179ccd80`, adopted `5d334596e`) corrections are composed in runtime `e57236d519`. Normal shared admission command session88665 completed exit0 at 13:15:24 BST (12:15:24 UTC); this was a screenshot command, not a test pass. The immutable current jar has SHA-256 `3e256627dcdcd1eab05a69df3632221a9a31efb44c6ad7efa7124b417cccff7c`. Commands, exact source/Java/dependency/jar/input hashes, child UTC execution bounds, PNG/state identities and the inspection are preserved under `$OGGF_TASK_ROOT/cnz-carry-art-and-visuals/correct-host-e57236d51/`.

Current native320 NTSC paired engine frame80, ordinary complete-run BK2 slice starting131870, independently matches native movie131950 at P1(109,1662), P2(109,1634), camera(0,1529), mapping144 and displayed LEVEL. Original PNGs remain unchanged. The independent logical-color conversion is engine `(v*7+127)//255` and GPGX `(v+17)//34`; results are 0/3744 differing pixels in `(84,84)-(136,156)` and 0/48000 in `(0,48)-(320,198)`. HUD progress differs and is excluded explicitly. Native PNG SHA-256 `5c47a3b71f6f5f5f76127ded7b053496d8558e6a4db33f00aca9e001f94bcef2`; current engine PNG `3c8808602094a26be722cb0ae2262162534be7289f16b224a1d0df2c3bc1788c`. This rechecks the earlier candidate spot on the composed source, not PAL/wide/donor or whole-scene conformance. Native `probe-cnzpal` names a palette-RAM export, not a PAL-region qualification.

The corrected S1 extension captures now start at the actual ROM entry P1(24,1536)/camera(0,1440), with 120 ordinary neutral inputs and no position/RAM setup. All 120 before/after state rows are equal, including literal carried mappings and motion: frame80 P1(109,1662), P2(109,1634), camera(0,1534), mapping146. Inspected before/after PNGs show the missing/white carried bodies corrected; frame119 is alive with ordinary S1 mapping9 after resource return. The before jar SHA-256 `a8fc493fa205437c64d683cba13990d82b6acd8c4f22df1d79ebf73befe9d322` is explicitly a mixed comparison baseline: gameplay `5b2ff8e78` plus exactly the current `HeadlessGameBoot` and `GameplayCaptureSession` host classes, so both sides reach the same real entry. It is not a pristine baseline pass or a native ROM donor counterpart. Historical failed late-registration/positioned attempts above are preserved as failed setups and are superseded only for this inspected carry spot.

The same command's HPZ sparse cold capture failed before its intended scene: first P1 death44833 in LRZ, zero HPZ PNGs. Source inspection found the sparse CLI omits render-thread service on uncaptured frames; its cause remains unqualified until the actual drawing/service contract is exercised. This failed setup certifies no HPZ pixels or complete route and does not justify runtime/input fitting.


## Native story-writer admission and incapable-first recreation — 2026-10-14

The current entry/death floor is requalified on `d63bd6bc9` plus this commit's
native Saved2 eligibility and intrinsic-carrier changes. `loc_13A10` is the sole
`Obj_Tails` Player_2 story writer. The shared CPU consumes an engine-internal
admission contract; S3K selects a capable first configured follower or an intrinsic
native Tails. Incapable first participants and every extra CPU retain their configured
identity, donor resources and leader chain. The intrinsic actor is appended, not
substituted for generic native-P2 queries, and uses the existing native-art and
recreation role. No participant cap or public snapshot/Mod API shape is introduced.

The initial8-case authority negative had5 actual failures at20:23:04 UTC: four
incapable-first configurations used a Sonic story writer and native solo MHZ had
none. Request2571 is terminal0 at20:51:39 UTC: **399/0/0/0** with the queued lean
wrapper, `-Dmse=off`, surfaceless EGL, unset DISPLAY/WAYLAND_DISPLAY, null OpenAL
and all three original absolute ROM properties. The exact selection and complete
case accounting are in [the sanctuary follow-up](s3k-hpz-sanctuary.md#saved2-cpu-eligibility-and-intrinsic-fresh-carrier--2026-10-14).
CNZ contributes all140 entry products, all140 actual two-reload/incoming-world
products and the earlier3 extra-follower controls. The independent carrier class
adds10 native/default/donor/roster vectors including forced S2-Tails flight, plus
2 S1/seven-Sonic CNZ/MHZ natural retirement→recreation→reverse-absence cases.
Every restored live carrier replays45 whole-world ticks twice. Capture-host28
checks preserve the original current P1 and configured CPU leaders while explicitly
recognizing the intrinsic role. This requalifies those products; later mechanism,
route, native audiovisual and viewport-edge obligations remain separate.

## Local giant-ring ownership correction — 2026-10-17

`TestS3kGiantRingDmaOwnership` independently uses the decoded subtype-4 ring at `$2DC0,$064C` after its ordinary
formation, then a declared inlet outside its collision box and one Right frame. Native 320 solo Sonic/Tails/Knuckles
all reproduce the old missing mapping bit/global `$FF` write, and pass after the owning object publishes both.
Capture, immediate full-world restore and two forward replays include the flash graph and per-VInt DMA record.
Eight representative MHZ→sanctuary→Saved2 origin returns separately confirm ordinary mapping ownership releases.
The [r3 design record](../../designs/2026-10-13-s3k-ending-lifecycle.md#review-r3-actual-giant-ring-dma-ownership-2026-10-17)
records the three old-source failures, the repaired unit harness, 35-case follow-up and 109 separate guard checks.

This does not qualify a cold CNZ giant-ring route, a direct emulator RGB comparison, or this interaction's complete
viewport/donor/team matrix. Those inherited obligations, physical checkpoint/hazard coverage and natural completion
remain separate from the entry and dead-dispatch floors above.

## Entry replay input correction — 2026-10-17

`CanonicalEntryMatrixSupport.advanceEntry(fixture, row, frames, right)` passed its `right` flag as the second argument of `HeadlessTestFixture.stepFrame(up, down, left, right, jump)` in every committed revision from the helper's introduction in `a54c1a8ae` through `0197c5a5a`. The `#normalEntryAppliesTheProductionPresetAndEveryDeclaredParticipantThenReplaysTwice` runs recorded above on those sources therefore held **Down**, not Right, in each 45-frame capture/replay window, so a grounded P1 ducked in place instead of moving. Request 83519's uncommitted initial candidate cannot be inspected here; treat its replay input as unverified rather than as Right. Those records keep their original commands, sources and counts and remain evidence within that Down-held scope: actual start table, owners, survival, unchanged lives and full-world restore/replay equality. They did not exercise held-Right movement, the camera scroll it causes or the object placement that scroll admits. The restart products' post-release windows were already neutral and are not affected.

The helper now passes the flag as `right`. [`TestS3kCanonicalEntryRightInput`](../../../../src/test/java/com/openggf/tests/TestS3kCanonicalEntryRightInput.java) drives the same helper on native 320 solo Sonic in CNZ2, whose start is grounded on flat floor, and checks the production joypad path on each of 45 frames (Right held; Up, Down and Left absent; not crouching). It then requires P1 still grounded with `ground_vel` 45 × `$C` (`Sonic_Move` adds `Acceleration` for `button_right` in `Ctrl_1_held_logical`) and forward movement.

Corrected qualification, all on `0197c5a5a` plus this commit's test-only deltas (helper SHA-1 `49e31e0026db`), command prefix `env -u DISPLAY -u WAYLAND_DISPLAY ALSOFT_DRIVERS=null python3 <main-workspace>/tools/testing/maven_queue.py --lean -Dmse=off -Dopenggf.headless.gl=surfaceless-egl`, original absolute S1/S2/S3K ROM properties, then `test`:

- Eight-act entry selection: `-Dtest` lists `TestS3kAiz2EntryMatrix`, `TestS3kHcz2EntryMatrix`, `TestS3kMgz1EntryMatrix`, `TestS3kMgz2EntryMatrix`, `TestS3kCnz1EntryMatrix`, `TestS3kCnz2EntryMatrix`, `TestS3kIcz1EntryMatrix` and `TestS3kIcz2EntryMatrix`, each restricted with `#normalEntryAppliesTheProductionPresetAndEveryDeclaredParticipantThenReplaysTwice`, plus the first version of the input test. It finished at 02:02:24 UTC after a 193 s queue wait and 1m46s of Maven: 1121 tests / 1 failure / 0 errors / 0 skips. Every act passed 140/0/0/0 with held Right. The one failure was the input test's own premise. It first used MGZ1, whose Sonic start (ROM `$C0,$F00`) is airborne, so `ground_vel` stays zero while air control raises `x_vel` by 24 each frame. The test was moved to CNZ2; the helper was not changed.
- Revised input test with the helper restored to its `0197c5a5a` bytes: fails at Right frame 0 (`isRightPressed` false), 02:04:26–02:05:01 UTC, 1 test / 1 failure / 0 errors / 0 skips.
- Revised input test with the fix: 02:05:15–02:05:44 UTC, 1 test / 0 failures / 0 errors / 0 skips.

Death/reload products, combined smoke and integration were not rerun here. This requalifies the held-Right entry floor only; it is not act certification.

## Fixed-input miniboss completion and nine rewind spots — 2026-10-17

Source: task worktree `t3-fa8da232`, based on `467d070a35e1ba311641a1864830ef1099df8f66`,
with this change's two CNZ runtime owners, phase-fixture correction and maintained
`TestS3kCnz1MinibossCompletionEdge`. The inlet is a fresh positioned act assembly at
ROM star post 3's centre `($2CC0,$02A8)`, not a physically activated checkpoint,
checkpoint respawn or cold route. After that inlet, only ordinary P1 input is
supplied: no health, rings, lives, clock, checkpoint, position, camera or defeat
writes. The actual ROM census requires the sole placed `$A6` at `($32C0,$020C)`.

The three committed held-button streams in
[`src/test/resources/inputs/s3k/cnz1-miniboss`](../../../../src/test/resources/inputs/s3k/cnz1-miniboss)
were recovered once from successful retained runs. The maintained test never
searches offsets or steers from boss observations. Pair and solo Sonic replay
the same stream independently with their actual configured roster and focus.
All rows use native/off donation.

| Product | Input ticks | Camera gate / release / first top | Four real damage ticks | Sign / results / CNZ2 load / released control |
| --- | --- | --- | --- | --- |
| Sonic + Tails, 320 | 3953 | 288 / 408 / 410 | 1150, 1592, 1932, 2029 | 2777 / 2914 / 2921 / 3892 |
| Sonic solo, 320 | 3953 | 288 / 408 / 410 | 1150, 1592, 1932, 2029 | 2777 / 2914 / 2921 / 3892 |
| Sonic + Tails, 800 | 3545 | 328 / 448 / 450 | 1042, 1100, 1467, 1648 | 2369 / 2506 / 2513 / 3484 |
| Sonic solo, 800 | 3545 | 328 / 448 / 450 | 1042, 1100, 1467, 1648 | 2369 / 2506 / 2513 / 3484 |
| Knuckles solo, 800 | 3737 | 328 / 448 / 450 | 992, 1242, 1496, 1847 | 2561 / 2698 / 2705 / 3676 |

Ticks are zero-based fixture input indices, not native movie frames or strict
trace comparisons. Native object admission is tick190 and wide admission186;
the boss remains dormant until the `$31E0` camera predicate and `2*60` wait.
The actual locked-on ROM bytes at `$6D99C` are
`303c31e0b078ee7863024e75`. The removed `$3000` engine precondition had allowed
wide admission to execute Init early. The independent short old-source witness
failed at wide tick186 (routine2 instead of0), while native320 passed.

Each product checks complete registered-world capture, immediate restore and
45 fixed-input forward ticks twice at prespawn, active attack with children,
killing hit, post-defeat scrolling, foreground refresh, end sign, loaded CNZ2
with its title/results lease and released CNZ2. A ninth results spot uses four
ticks to stop before owner replacement. Every declared spot must be visited.
Comparisons retain players, objects/children, event/camera state, terrain,
art/pattern contents and the remaining registered world; no contact fields or
list differences are discarded. External controller edge history is primed from
the preceding fixed input. No raw restore across the act's owner replacement or
live `GameLoop` history retirement is claimed.

The added native scroll spot originally exposed one unresolved Tails ride:
`($326E,$02CC)`, `$A6`, slot10, referring to the defeated top. ROM `loc_6DDD2`
explicitly calls `Displace_PlayerOffObject` (`$8594E`) before deletion; the engine
omitted it. The correction clears this owner's standing support and each named
rider's OnObj/InAir status through the existing native-P2 extension, preserving
position/velocity and unrelated support. A short three-participant unit control
was red on its first standing-bit assertion before the correction. Both native
world restores now pass without comparison normalization.

Executed qualification: final affected selection **710/0 failures/0 errors/0
skips**, 22 selectors resolving23 classes, session79883, terminal0 at
10:43:10 UTC, Maven39.833s and no queue wait. This includes the new class14,
all original CNZ/codec consumers and the four mandatory S3K selectors (60 cases),
plus solid-contact controls3. Separate source guard: **72/0/0/0**, session85415,
terminal0 at10:45:06 UTC (60s queue wait, Maven27.426s). Standalone five-row
rewind method: **5/0/0/0**, session4166, terminal0 at10:45:45 UTC, Maven31.584s.
Exact commands and rejected setup attempts are in the
[delivery plan](../../plans/2026-10-13-s3k-playable-completion.md#cnz1-fixed-input-miniboss-completion-recovery--2026-10-17).
These are focused passes, not a full suite or act certification.

One bounded engine-only800 capture rendered all260 input ticks with the first260
buttons of the Sonic800 stream, using its own production capture boot. At inspected
frame220, P1 is alive in LEVEL mode and camera X is `$3008`, below `$31E0`; the
boss is absent from its visible arena position. The external task directory is
`cnz-recovery-gate-spot/current` in the session's Codex scratch root; inspected
`still-00220.png` and `state.csv` are retained there. This is a presentation spot,
not an assertion that the capture driver shares fixture tick alignment. Existing
native intro images do not cover this late arena; no native late-arena RGB,
whole-scene or frame-parity claim is made.

Remaining gaps: native320 Knuckles (the retained first candidate died at tick1294,
`($32CA,$02EC)`, zero rings, boss3HP); Tails main; 352/400/528; donors; broader
mixed/duplicate/large teams; physical post capture/respawn; cold approach and
incoming route; allocation-failure breadth; native late-arena presentation and
live history across the seamless reload. No new route candidate was attempted
for an uncovered row during recovery. Neutral inlet and truncated-after-approach
controls cannot produce the outgoing completion edge.

## Object-pipeline performance follow-up (2026-10-22)

CNZ fan execution setup now reads the adjacent owned SSTs, including every typed occupant sharing a slot. Pending deletion, layout order and overlapping lift windows retain their previous predicates. `TestCnzHoverFanNativeSlotQueries` adds pending-deletion/replacement, steady-state and duplicate-slot checks; `TestCnzHoverFanObjectInstance` retains movement/landing coverage.

The [query/allocation audit](../../audits/performance/2026-10-22-native-object-query-performance.md)
and its companion implementation records own exact tested states, commands and
remaining delivery checks. These local checks do not close inherited viewport,
donor/team, full-route, load/respawn, audiovisual or whole-world rewind products.

## MGZ2 to CNZ1 carry handoff regression (2026-11-01)

`TestS3kMgzCnzCarryHandoffHeadless` engages the real MGZ rescue controller,
then submits the normal CNZ1 zone request with solo Sonic and configured Tails.
The production recording driver owns fade, load and title-card completion.
It checks destination pickup, the native `$100` horizontal flight velocity,
eight-frame complete-world restore/replay, landing, and control release.
On base `745eb44df` with the corrected regression `211cc9d95`, the solo
case passed and the configured-Tails case failed at destination attachment.
The run had two tests, one failure, zero errors and zero skips. MGZ replaces
the controller's carry trigger, and fresh assembly retains it.
The repair restores the module's normal trigger during sidekick assembly.

The disassembly's `loc_13A32` selects the CNZ pickup and `loc_13FC2` starts
carrying. `loc_14016` detects Sonic's landing. This is a positioned local rescue
and destination-load witness, not automatic boss/results/fade route completion.
It does not add donor or viewport breadth, cross-load rewind, or native pixel
qualification. Those inherited matrix obligations remain open.

The repair on `211cc9d95` plus the one-line runtime change passed both handoff
cases and the combined 171-test consumer selection with zero failures, errors
or skips. The selection covered CNZ pair/solo carry, scripted carrier admission,
MGZ rescue/events, sidekick spawn/start policy, and the four required S3K
bootstrap/load/decode/AIZ checks. The runner's shared-file plan selected 4386
smoke classes; focused checks replace that disproportionate selection because
only the destination carry-policy binding changes. This is bounded validation,
not a full-suite or exhaustive trace qualification.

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

## Path-switch placement (2026-12-01)

`TestPlaneSwitcherStateIsolation#twoAxisPathSwitchRequiresALoadedObjectSlot`
checks a marker whose X position is in the placement window while its Y
position defers loading. The unloaded crossing leaves Tails' path alone.
Once the object loads, a new crossing sets the path and sprite priority.
`TestS3kSonicTailsCnzSegmentTraceReplay` now reaches frame 6817 before its
first mismatch, a delayed Tails input bit. The comparison gate processed all
36,644 planned rows. The route and presentation gaps in the matrix above
remain open.

## Spiral tube pad-lock ownership (2026-12-02)

`TestS3kCnzTubeTraversalHeadless` covers native-style object control during
capture, route movement, and release while a separate pad lock is active.
`TestCnzSpiralTubeMultiSidekick` covers pad-lock preservation during cleanup
and after rider identities are restored. The standalone Sonic and Tails
replay measures the delayed input seen by Tails during the Act 1 traversal.

## Lightning Shield contact — 2026-12-02

`TestTouchResponseManager#cnzCoilSparkChecksLightningShieldBeforeHurt`
exercises the open-coil spark through the production touch manager with
lightning, fire and basic shields. The unflagged contact control still
reaches hurt with a Lightning Shield. `TestS3kCnz1MinibossCompletionEdge`
passed all 14 maintained viewport, roster and rewind cases. Other native
timed-spark and cold-route gaps remain tracked in the
[trace frontier log](../../../status/trace-frontier-log.md).

## Open-coil spark and post-defeat scroll dispatch — 2026-12-02

`TestCnzMinibossTopPhysics#openCoilSparkAppliesSidekickHurtKnockback`
checks the setup return and the first active collision publication.
`TestCnzMinibossAnimationArt` checks electricity animation and draw order.
The two spark cases in `TestScalarOnlyCodecDeletion` cover identity and
publication after rewind. `TestS3kCnzMinibossArenaHeadless` checks the
first deceleration on the aligned dispatch and the final handoff on the
dispatch after reaching the threshold.

These changes passed all 14 maintained completion cases together and
preserved both strict CNZ comparator reports. The open-coil spark and
the two-phase scroll correction also passed the route suite individually.
Cold starts and the native timing of the other miniboss mechanics
remain open. See the dated [trace frontier log](../../../status/trace-frontier-log.md).

## First ordinary player poll after the intro walk

`loc_6468` (sonic3k.asm:7880-7892) clears the pad locks after the initial
`Process_Sprites` pass. The intro runner releases its setup-owned lock and
forced Right at that boundary. Its target remains initialized.
`Obj_LevelIntro_PlayerRun` and `loc_44A26` (sonic3k.asm:89986-90011) then
reapply Right after the first ordinary player dispatch. The CNZ1 Knuckles
witness checks that the first neutral poll leaves X unchanged and the next
dispatch advances the X fraction to `$0C00`.

The strict Knuckles CNZ replay advances to f1389. The same startup
release also closes the first-poll error in Knuckles Hidden Palace
and solo Tails' Death Egg entry. The resulting Hidden Palace replay
passes the complete comparison. Wider donor products and the CNZ
replay after the new frontier retain their existing obligations.

## Re-authored miniboss completion inputs — 2026-12-03

The [miniboss accuracy checkpoint](../../../status/trace-frontier-log.md#2026-12-03--cnz1-timed-sparks-and-miniboss-contact-order)
(`a8107edebc`)
changes the timed sparks, body rebound, top collision and closed-coil
hit transfer. The original maintained inputs pass 14/14 on the parent.
With the correction, both 320 px engine runs score two hits and fail to
complete. Both 800 px Sonic runs die at tick 3192 after one hit. The
800 px Knuckles run dies at tick 1588 after two hits. Only the two
dormant-gate cases pass with the original inputs.

The [route re-authoring standard](../../../guide/contributing/level-test-standard.md#re-authoring-after-an-accuracy-fix)
was applied from the declared positioned inlet. For each 320 px mode,
BizHawk 2.11 with the verified locked-on ROM boots via the original
level-select movie. Before input tick zero, the loader selects Sonic
and Tails or solo Sonic and sets P1 at the star post 3 start, with
camera ($2C20,$0248). P1 starts ordinary input settled at ($2CC0,$02AC).
For both rosters the seed sets `Tails_CPU_star_post_flag` to `$01` to
take the ordinary CPU branch at `loc_13AF4` and keeps `Last_star_post_hit`
at `$00`. The run supplies only the held controller stream after the
inlet. In both native modes the old stream hits at ticks 1149 and 1594,
then Sonic dies at tick 2636 with two boss hits remaining.

The replacement 320 px stream preserves the first 1610 input ticks.
The new attack sequence gives both native modes two more open-coil hits.
Each cold replay uses the same 4397 input ticks and reaches CNZ2 with
ordinary Right control and no player death.

| BizHawk 2.11 roster | Four damage ticks | Sign / results / CNZ2 load | Apparent act / title retired / Right movement |
| --- | --- | --- | --- |
| Sonic + Tails | 1149, 1594, 1857, 1981 | 2712 / 2850 / 2858 | 3827 / 3971 / 3971 |
| Solo Sonic | 1149, 1594, 1851, 1996 | 2712 / 2850 / 2857 | 3826 / 3970 / 3970 |

The 800 px Sonic stream preserves ticks 0–1089 before changing its
remaining attacks. The 800 px Knuckles stream preserves ticks 0–1449
before changing its remaining attacks. After defeat, Left plus Jump and
then Left bring Knuckles to ground for the signpost's results check.
The three 800 px products use engine verification. The maintained CNZ1
completion matrix has two 320 px rows and three 800 px rows.

| Engine product | Input ticks | Four damage ticks | Sign / results / CNZ2 load / ordinary control |
| --- | --- | --- | --- |
| Sonic + Tails, 320 | 4397 | 1148, 1593, 1856, 1980 | 2713 / 2850 / 2857 / 3828 |
| Solo Sonic, 320 | 4397 | 1148, 1593, 1856, 1980 | 2713 / 2850 / 2857 / 3828 |
| Sonic + Tails, 800 | 4352 | 1041, 1445, 1829, 1951 | 2689 / 2826 / 2833 / 3813 |
| Solo Sonic, 800 | 4352 | 1041, 1445, 1829, 1951 | 2689 / 2826 / 2833 / 3813 |
| Solo Knuckles, 800 | 4468 | 992, 1453, 1774, 2420 | 3137 / 3274 / 3281 / 4260 |

`TestS3kCnz1MinibossCompletionEdge` passed all 14 original cases, including
the nine rewind spots in each of the five products. The Java 25 run
selected the class alongside the strict CNZ release and slice classes, the
standalone CNZ replay and the component and rewind witnesses. The fixed
inputs and comparisons retain the positioned-inlet coverage scope.
## Balloon contact after the hover fan

`loc_103FA` (sonic3k.asm:21222-21230) publishes a balloon contact in
`collision_property`. The balloon's own `loc_31754` dispatch
(sonic3k.asm:66809-66824) consumes it before animation and
`sub_317AE` (sonic3k.asm:66849-66870) writes the launch.
An earlier hover fan can still clear Y speed through `loc_31EDE`
(sonic3k.asm:67441-67450), so the object order decides the final velocity.

The original Knuckles replay exercises the earlier fan and later balloon
on the same pass. `TestCnzBalloonInstance` checks the deferred launch, the
underwater child path, and the queued player reference through rewind.
Wider roster, donor and viewport coverage retain their existing
obligations. See the [paired replay](../../../status/trace-frontier-log.md#2026-12-03--carnival-night-balloon-contact-in-object-order).

## End-sign allocation frame — 2026-12-04

`loc_51DAE` rearms `Draw_delayed_rowcount` and falls through into
`CNZ1BGE_FGRefresh2` in the same frame, so the second refresh draws its
first row on the frame the first one finishes. `loc_51E42` therefore
allocates `Obj_EndSign` 30 frames after the first `Events_fg_5`
(sonic3k.asm:107593-107651). The engine now takes that fall-through. It
no longer needs the sign's extra landing sparkle or its one-entry
post-land catch-up, which made up for the late allocation. The sign
always arms the full `$40` countdown in `loc_838AA`
(sonic3k.asm:176282-176285).

`TestS3kCnzAct1EventFlow#firstRefreshCompletionFallsThroughIntoTheSecondPassSameFrame`
pins the 30-frame allocation, and
`TestS3kSignpostInstance#landingAlwaysArmsTheFullRomCountdown` pins the
countdown. The solo Tails CNZ segment matches the native end-sign
trajectory and `Random_Number` sequence through the underwater balloons.
The Sonic complete run, Sonic and Tails segment and zone slice remain
green with identical reports.

## Miniboss movement from the third post (2026-12-16)

The [fixed-input observer](../../../../tools/bizhawk/README.md#fixed-controller-movement-from-a-declared-start)
uses the locked-on cartridge and the same controller masks as
`TestS3kCnz1MinibossCompletionEdge`. Use `cnz1`, 83 menu waits and zero
tail. The fresh inlet bypasses the airlift, places P1 at the third post
and clears checkpoint ownership. There is no preceding level history.
Observation −1 precedes input. Both contact and movement indices start
at zero. The previous table labelled the top's contacts as damage.
The base applies each hit on the following update. The slot records
below establish the damage frames directly.

| Roster | Input file | Top contacts | Exact consecutive observations | First movement difference |
| --- | --- | --- | ---: | --- |
| Sonic | `sonic-320.txt` | 1148, 1593, 1850, 1995 | 3,974, both slots | 3973 in Act 2 |
| Sonic with Tails | `sonic-320.txt` | 1148, 1593, 1856, 1980 | 2,858, both slots | 2857 at rebase |
| Tails | `tails-native-gate.txt` | 976, 1297, 1769, 2149 | 4,094 | None through 4092 |
| Knuckles | `knuckles-native-gate.txt` | 952, 1413, 1734, 2552 | 4,584 | None through 4582 |
| Knuckles, original fall | `knuckles-wall-fall.txt` | 952, 1413, then death | 2,083 | None through 2081 |

Every window checks centre, both fractions, both velocities, ground
speed, air, rolling and angle after each input. These are consecutive
samples at the same input index, including the initial state. Four separate
problems had been obscured by checking only the arrival or the total hits.

1. Solo Sonic used to take the team's last two hits, and P1 first moved
   differently at 1899. The temporary carrier already starts at Sonic's
   centre in `loc_68D8` (sonic3k.asm:8222-8229). The bypass in
   `loc_13AF4` (sonic3k.asm:26498-26511) clears motion and control
   without moving Tails to the regular follower offset.
2. Rebuilding the entire delay history on this bypass lost the first
   recorded target. Keep the entries from `Sonic_Init_Continued`
   (sonic3k.asm:21972-21977). This reduced 2,856 differing carrier
   observations to one, at the top.
3. A continued ride ends at the exact right edge. `SolidObjectFull_1P`
   and `loc_1DC98` (sonic3k.asm:41061-41080) clear both the rider and the
   top's standing bit. The next side contact moves the carrier to X 13041
   at 1561 and Knuckles to X 13097 at 863. Leaving the top bit set put
   each player two pixels short.
4. The background event disallows a wall grab before the camera locks.
   `CNZ1BGE_Normal` (sonic3k.asm:107503-107523) sets the flag in the
   tunnel. `AfterBoss_CNZ` (sonic3k.asm:176675-176678) returns with it set.
   `CNZ1BGE_DoTransition` (sonic3k.asm:107654-107681) releases it.
   Knuckles leaves glide at 1623 with flag 2 and Y velocity 736. The old
   input really does fall on both machines. Changing the finish kept the
   first two hits and earned the other two in ordinary play.

### Checks outside the movement digest

At 80 menu waits the cartridge clock was 701 interrupts ahead of the
engine. At 83 it was 704 ahead. The latter keeps the floor-check phase
of `loc_1A75C` (sonic3k.asm:35664-35690) for the observed dropped rings.
All 2,246 live ring samples then matched, including positions, fractions
and velocity. The 11 solo and 10 team ring-count differences disappeared
with no change to the player movement. The short camera differences in
the positioned Tails and Knuckles inlets end by input 26.

### Why Sonic moves differently in Act 2

Both Sonic runs first diverge on when the load queue finishes. We repeated
the four clears above with read-only probes on the locked-on cartridge
and in the engine. Each reproduced its own 17,474 observations at the
original input indices. The probes supplied no state or timing to either run.

At 2850 both Sonic rosters start the same results stream (`$D6A64` to
`$A400`). The engine assigns both two `PRE_MAIN_LOOP` services for the same
measured job. On the cartridge `Set_Kos_Bookmark` (sonic3k.asm:2851-2863)
records an interruption at 2851 for both and again at 2852 for the team.
At 2852 `Process_Kos_Module_Queue` (sonic3k.asm:2758-2782) reads the direct
queue count at `$1B4E`. Solo reads zero. The team reads `$8001` and waits.

On the cartridge `Obj_LevelResultsCreate` (sonic3k.asm:62631-62664) first
reads different module bytes at 2853, `$01` for solo and `$81` for the
team. Both still wait. At 2857 only solo sets
`Events_fg_5`. The team does so at 2858. In that same pass
`CNZ1BGE_DoTransition` (sonic3k.asm:107654-107699) offsets both players
and the camera by (−12,288, +512). Both team players match again from
2858 through 3827. The engine restores team control one input before
`Obj_EndSignControlAwaitStart` (sonic3k.asm:180502-180508) does on the
cartridge, so both players move earlier at 3828.

| Input at each event | Engine, both | Cartridge, solo | Cartridge, team |
| --- | ---: | ---: | ---: |
| Act 2 rebase | 2857 | 2857 | 2858 |
| Player control restored | 3827 | 3827 | 3828 |
| First poll with all four archives ready | 3835 | 3838 | 3839 |
| Ring count reset | 3864 | 3867 | 3868 |
| Right camera limit rises from 608 to 609 | 3971 | 3974 | 3975 |

The four streams after control returns take 2, 2, 1 and 2 decompression
passes on the cartridge and one each in the engine. From the successful
poll in `Obj_TitleCardCreate` (sonic3k.asm:62209-62213) all three cases
take 29 inputs to reset rings and 136 to open the right camera limit.

At 3973 solo Sonic starts at X 904 with fraction `$FC00`. Speed +84
projects X 905 with fraction `$5000`. On the cartridge
`Player_LevelBound` (sonic3k.asm:23207-23221) still reads 608. The limit
is 608 + `$128` = 904, so `Player_Boundary_Sides` (sonic3k.asm:23246-23252)
clears the fraction, X velocity and ground speed. The engine already
reads 610 and allows the move. Knuckles also sees an earlier camera
opening (4547 against 4549) but his movement matches through 4582.
Tails' input ends before that gate.

The earlier comparison from the first free run found 419 solo and 425
team matching P1 samples. That relative check does not extend the
same-input counts above. The load-time difference remains open.

### Fixed input and rewind at all five display widths

`python3 tools/testing/maven_queue.py -Dmse=off -Pexhaustive-audit -Dtest=TestS3kCnz1MinibossCompletionEdge test`
passed 45 cases without skips. Twenty ordinary clears and twenty matching
rewind runs cover the four rosters at 320, 352, 400, 528 and 800. Each
repeats nine restore windows twice. Two dormant starts, no input, a
truncated approach and the original Knuckles fall are the negative
controls. The restore windows stay on one side of the level replacement.

Only solo Sonic at 800 uses `sonic-wide-finish.txt`. The 320 input
lost him at 2982 after two hits. Both finishes share contacts 1148 and 1593.
The new finish makes contact at 2004 and 2243. The other widths retain their
ordinary stream. Playing the old 800 inputs on the 320 cartridge also
reproduced the engine's deaths or unfinished attempt at that width.
A wide clear establishes playability for those inputs only.

## Miniboss hits from the spinning top (2026-12-17)

The top writes the contact flag. On its next turn the base runs its
current routine, then applies the damage. For a nonfatal hit, the base
starts closing one turn later. In `s3k/cnz` the second hit sets the stun
at row 14,978. Closing starts at 14,979. Movement resumes at 15,004 and
the stun clears at 15,009. Delaying the closing animation to compensate
for an early hit preserved the movement on row 15,004 but shortened
the contact window.

In the positioned runs, check slot 8 in `aux_state.jsonl.gz`. The
first three damage frames enter hit stun (status bit 6). The last
enters `Wait_FadeToLevelMusic` with bit 7 set. The base still has its
previous status on each of the contact frames listed above.

| 320 pixel roster | Damage frames from input zero |
| --- | --- |
| Sonic | 1149, 1594, 1851, 1996 |
| Sonic with Tails | 1149, 1594, 1857, 1981 |
| Tails | 977, 1298, 1770, 2150 |
| Knuckles | 953, 1414, 1735, 2553 |
| Knuckles, original fall | 953, 1414, then death |

The fourth hit stops the timer and awards 1,000 points. The top and
open sparks give up contact immediately but keep their slots until
their next turn. The coil frees its slot immediately. Two separate
objects control the explosions. Only a successful allocation consumes a
random value. The body remains visible until the fade callback releases
the debris. The following rows are from the native object records.

| Recording | Defeat | Debris | End sign control |
| --- | ---: | ---: | ---: |
| `s3k/cnz` | 15,627 | 15,691 | 15,811 |
| `s3k/cnz_completerun` | 13,099 | 13,163 | 13,283 |
| Sonic and Tails, `cnz` | 13,007 | 13,071 | 13,191 |
| Tails, `cnz` | 9,709 | 9,773 | 9,893 |
| Knuckles with Super Emeralds, `cnz_2` | 3,292 | 3,356 | 3,476 |

At `4a6ca7f965`, the first random state difference in each recording
occurred one row before defeat. The engine took one draw on that row
and another on defeat. The cartridge took both on defeat.

`TestCnzMinibossHitOrder` exercises an impact by the moving top,
rewind with the hit pending, the closing animation, both types of
explosion, a full slot table and a second rewind during the fade.
`TestS3kCnz1MinibossCompletionEdge` covers the separate route into
Act 2. Neither checks the rendered palette during the fade.
