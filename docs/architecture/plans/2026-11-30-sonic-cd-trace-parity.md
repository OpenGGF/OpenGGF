# Sonic CD trace and playback parity

Design baseline `710e9554511f`, with TraceChaser pinned to `4f905c613c13` (includes lost-V-INT observer `ab66814`). The goal is one V5 capture-to-replay workflow for Sonic CD (USA) on Java 25, covering headless replay, the playback browser, discrepancy reports, and video export. Engine-authored user recordings use their existing BK2 and verification sidecar workflow. Status below describes this baseline. Proposed work and acceptance criteria follow.

## Parity matrix

| Capability | Sonic CD status | Evidence and gap |
| --- | --- | --- |
| BizHawk Lua recorder | **Missing** | TraceChaser retains six cartridge Lua recorders for diagnostics. The CD producer is C#; the Lua inventory has no CD stage recorder. Lua has diagnostic status in the current workflow. [lua-probes.md:1–5,54–57](../../../tools/tracechaser/docs/lua-probes.md#L54) · [native README:584–592](../../../tools/tracechaser/bizhawk-headless/README.md#L584) |
| Native headless recorder | **Partial** | `--scd-trace` boots pinned USA CUE/BIN and BIOS, reads main-CPU RAM and observes V-INT entry. It emits one uncompressed scratch stage and stops at program change, restart, slot exit or movie end. It omits special stages, demos, inter-stage runs and per-frame warp state. The capture matrix requires the three cartridge ROMs. [native README:584–603,630–678](../../../tools/tracechaser/bizhawk-headless/README.md#L584) · [trace_v5_capture_matrix.py:622](../../../tools/tracechaser/traces/trace_v5_capture_matrix.py#L622) |
| V5 schema and validation | **Present** for ordinary stage payloads | Producer validator accepts `scd` in V5 metadata/manifests, 42-column level rows and the V-INT companion with phase and bounds checks. Java's `TraceData.load` and execution model already read CD stage rows through the local fixture harness. Multi-program/special-stage semantics remain unqualified. [validate_trace_v5.py:16–18,113–127,278](../../../tools/tracechaser/traces/validate_trace_v5.py#L113) · [TraceExecutionModel.java:82–107](../../../src/main/java/com/openggf/trace/TraceExecutionModel.java#L82) · [CdFixtureReplay.java:217–236](../../../src/test/java/com/openggf/game/soniccd/CdFixtureReplay.java#L217) |
| Conformance generators and consumer pack | **Partial** | Producer generator includes `accept-scd-level`. The Java consumer pack is pinned by provenance to `9e51ff79e7a5` and has no `accept-scd-level` directory. Producer unit checks cover the V-INT companion. Regenerate and refresh the consumer copy through the existing provenance workflow, with shared accept/reject coverage for CD additions. [v5_conformance.py:285–290](../../../tools/tracechaser/traces/v5_conformance.py#L285) · [test_validate_trace_v5.py:91–134](../../../tools/tracechaser/testing/test_validate_trace_v5.py#L91) · [consumer provenance:4–10](../../../src/test/resources/tracechaser/provenance.json#L4) · [TestTraceChaserV5ConsumerContract.java:51–63,120–122](../../../src/test/java/com/openggf/trace/TestTraceChaserV5ConsumerContract.java#L51) |
| Fixture inventory and storage | **Partial** | Inventory hashes arbitrary fixture roots and the consumer index. The tracked trace root contains S1, S2, S3K and KiS2; CD test lookup uses local `rehost-fixtures` and `rehost-long`. Canonical CD installation needs the owner ruling below. [trace_fixture_inventory.py:27–68](../../../tools/tracechaser/traces/trace_fixture_inventory.py#L27) · [trace framework reference:1065–1074](../../guide/contributing/trace-framework-reference.md#L1065) · [scd-stages.md:30–36,85–93](../validation/levels/scd-stages.md#L85) |
| Compression and raw-payload guard | **Partial** | Java walks the entire canonical root and checks plain `physics*.csv` and `aux_state*.jsonl`, so CD would inherit both checks. The native CD command emits plain files and those patterns omit `vint_service_timing.jsonl`. Cover the new canonical companion explicitly. [TestTraceFixtureCompressionGuard.java:54–84](../../../src/test/java/com/openggf/trace/TestTraceFixtureCompressionGuard.java#L54) · [validate-policy.sh:980–985](../../../.githooks/validate-policy.sh#L980) · [native README:586–592](../../../tools/tracechaser/bizhawk-headless/README.md#L586) |
| Catalog entry and stage identity | **Missing** for single stages | `TraceCatalog` filters single-level entries through `cartridgeCodes()` and projects one-based act to `act - 1`. CD already resolves `stage_file` through `CdHostedMedia`. Its current replay profile documents direct identity only for act 1 Present. Run scanning is generic; discovery alone cannot qualify a CD run. [TraceCatalog.java:58–60,297–311,389–429](../../../src/main/java/com/openggf/trace/catalog/TraceCatalog.java#L389) · [CdHostedMedia.java:181–188](../../../src/main/java/com/openggf/game/soniccd/media/CdHostedMedia.java#L181) · [SonicCdGameModule.java:61–74](../../../src/main/java/com/openggf/game/soniccd/SonicCdGameModule.java#L61) |
| Shared headless replay test | **Missing** | Cartridge examples extend `AbstractTraceReplayTest`, whose extension fills the cartridge ROM catalogue. CD's strict R11A test calls `CdFixtureReplay` with a local disc and fixture. [TestS1Mz1TraceReplay.java:17](../../../src/test/java/com/openggf/tests/trace/s1/TestS1Mz1TraceReplay.java#L17) · [AbstractS2LevelSelectTraceReplayTest.java:10](../../../src/test/java/com/openggf/tests/trace/s2/AbstractS2LevelSelectTraceReplayTest.java#L10) · [TestS3kAizZoneSliceTraceReplay.java:9](../../../src/test/java/com/openggf/tests/trace/s3k/TestS3kAizZoneSliceTraceReplay.java#L9) · [AbstractTraceReplayTest.java:90](../../../src/test/java/com/openggf/tests/trace/AbstractTraceReplayTest.java#L90) · [TraceReplayRomCatalogueExtension.java:33–36](../../../src/test/java/com/openggf/tests/trace/TraceReplayRomCatalogueExtension.java#L33) · [TestSonicCdR11aTraceReplay.java:63–86](../../../src/test/java/com/openggf/game/soniccd/TestSonicCdR11aTraceReplay.java#L63) |
| Bootstrap and frame driving | **Partial** | CD uses shared phase classification. The test prepares a pre-load V-INT base and the CD load executes row zero's first iteration. Hosted capture consumes row zero without a second step. Shared bootstrap exposes base arithmetic but these callers own separate boot/drive paths. [TraceReplaySessionBootstrap.java:529–530](../../../src/main/java/com/openggf/trace/replay/TraceReplaySessionBootstrap.java#L529) · [CdFixtureReplay.java:440–493](../../../src/test/java/com/openggf/game/soniccd/CdFixtureReplay.java#L440) · [HostedTraceCapture.java:189–200,339–359](../../../src/main/java/com/openggf/tools/HostedTraceCapture.java#L339) |
| Run manifests and continuous chains | **Partial** | V5 accepts the game in a manifest. The producer is stage-only, and all CD alignment opt-ins are off. Local `replaySequence` loads successive fixtures with per-stage setup; it does not prove a natural transition from one movie on one timeline. The shared run test boot currently takes a cartridge path. [native README:669–682](../../../tools/tracechaser/bizhawk-headless/README.md#L669) · [SonicCdGameModule.java:61–74](../../../src/main/java/com/openggf/game/soniccd/SonicCdGameModule.java#L61) · [CdFixtureReplay.java:162–194](../../../src/test/java/com/openggf/game/soniccd/CdFixtureReplay.java#L162) · [AbstractRunChainTest.java:1238–1319](../../../src/test/java/com/openggf/tests/trace/runs/AbstractRunChainTest.java#L1238) |
| Segment carried state | **Missing** for CD-specific state | The shared importer has a one-time cold-entry boundary. CD's local replay seed is the entry V-INT base, while the actual program owner carries time stones and special-stage state across results. No CD standalone carried-state contract is established by these paths. [TraceSegmentCarriedStateImport.java:31–35,78–94](../../../src/main/java/com/openggf/trace/replay/TraceSegmentCarriedStateImport.java#L78) · [CdFixtureReplay.java:446–454](../../../src/test/java/com/openggf/game/soniccd/CdFixtureReplay.java#L446) · [CdProgramFlow.java:237–276](../../../src/main/java/com/openggf/game/soniccd/program/CdProgramFlow.java#L237) |
| Hardware timing schedule | **Partial** | The CD lost-V-INT stream has a production-side loader, port and coordinator with tests and a caller in the bespoke test replay. Hosted capture advances plateau rows with `skipFrameFromRecording` regardless of that stream. CD's normal-play stage-load/read profiles are separate from trace readiness streams. [TraceVIntServiceCoordinator.java:33–49](../../../src/main/java/com/openggf/trace/replay/TraceVIntServiceCoordinator.java#L33) · [CdFixtureReplay.java:231–273](../../../src/test/java/com/openggf/game/soniccd/CdFixtureReplay.java#L231) · [HostedTraceCapture.java:339–359](../../../src/main/java/com/openggf/tools/HostedTraceCapture.java#L339) · [known discrepancies:1573–1575](../../status/known-discrepancies.md#L1573) |
| Live comparator, reports and HUD | **Partial** | Existing live comparator and HUD can be reused. CD has test-side comparison and a narrower seven-field comparator in hosted video capture, with no demonstrated CD native-trace launch through the live comparator. [LiveTraceComparator.java:259–333](../../../src/main/java/com/openggf/trace/live/LiveTraceComparator.java#L259) · [DivergenceReport.java:22](../../../src/main/java/com/openggf/trace/DivergenceReport.java#L22) · [TraceHudOverlay.java:29–44](../../../src/main/java/com/openggf/testmode/TraceHudOverlay.java#L29) · [CdFixtureReplay.java:274–305](../../../src/test/java/com/openggf/game/soniccd/CdFixtureReplay.java#L274) · [HostedTraceCapture.java:366–401](../../../src/main/java/com/openggf/tools/HostedTraceCapture.java#L366) |
| In-game native trace playback | **Missing** as a supported path | `PlaybackLibrary` sources trace entries from the catalog; the browser dispatches typed trace requests to the existing launcher. The master title has a CD entry, but trace discovery excludes CD stages and the shared launch callback builds the existing replay driver without CD row-zero/timing qualification. [PlaybackLibrary.java:34–44](../../../src/main/java/com/openggf/game/playback/PlaybackLibrary.java#L34) · [PlaybackBrowser.java:261–282](../../../src/main/java/com/openggf/game/playback/PlaybackBrowser.java#L261) · [PlaybackLauncher.java:29–40](../../../src/main/java/com/openggf/game/playback/PlaybackLauncher.java#L29) · [TraceSessionLauncher.java:409–416,749–782](../../../src/main/java/com/openggf/TraceSessionLauncher.java#L749) |
| User recording, playback and verification | **Partial** | Capture context already stores game, engine zone/act and team. The common launch path restarts before recording or replay and attaches the verifier on playback. The production restart unconditionally opens and detects a cartridge ROM, blocking the CD round trip. [UserRecordingSessionLauncher.java:93–128,313–325](../../../src/main/java/com/openggf/game/recording/UserRecordingSessionLauncher.java#L93) · [GameplayTeamBootstrapContext.java:141–180](../../../src/main/java/com/openggf/GameplayTeamBootstrapContext.java#L141) |
| Trace-capture video | **Partial** | `TraceCaptureTool` delegates a CD trace directory to `HostedTraceCapture` for MKV/verification with a local BK2. CD tests cover pictures, lag/audio, wrong movie and a warp tail. That path has its own row driver/comparator and accepts a directory rather than the shared catalog/run selection. [TraceCaptureTool.java:366–369](../../../src/main/java/com/openggf/tools/TraceCaptureTool.java#L366) · [HostedTraceCapture.java:107–135,165–207](../../../src/main/java/com/openggf/tools/HostedTraceCapture.java#L107) · [TestSonicCdCaptureTools.java:73–225](../../../src/test/java/com/openggf/tools/TestSonicCdCaptureTools.java#L73) |
| Gameplay-capture | **Present** for stock CD BK2 input | Uses configured hosted media and stage names, plays BK2 input and emits capture output. Cartridge ROM overrides, native PCM and donor combinations are excluded by this command for hosted input. Preserve the current supported CLI surface. [GameplayCaptureTool.java:72–97](../../../src/main/java/com/openggf/tools/GameplayCaptureTool.java#L72) · [TestSonicCdCaptureTools.java:242–279](../../../src/test/java/com/openggf/tools/TestSonicCdCaptureTools.java#L242) |
| Skills and docs | **Partial** | Gameplay and trace capture skills already document CD paths. The canonical native capture skill names the three cartridges, and the publication guide's production profiles have no CD row. [gameplay-capture skill:44–46](../../../.agents/skills/gameplay-capture/SKILL.md#L44) · [trace-capture skill:50](../../../.agents/skills/trace-capture/SKILL.md#L50) · [bizhawk-headless-trace skill:3](../../../.agents/skills/bizhawk-headless-trace/SKILL.md#L3) · [V5 publication guide:39–46](../../guide/contributing/trace-v5-publication.md#L39) |

## Implementation lanes

Each lane has a single writer for the paths below. Use isolated worktrees, the queued Maven wrapper for Java tests and private runtime storage for native candidates. The integration lead owns the category/skip registries, frontier log and final verification. Lane A owns the TraceChaser pin and copied conformance pack throughout, including refreshes after chain support.

| Lane | Owned files and bounded outcome | Focused checks and stopping condition | Dependencies |
| --- | --- | --- | --- |
| **A. Producer, conformance and fixture publication** | Within TraceChaser own CD stage recorder/capture-matrix integration, validators, pack generator, inventory/compression and producer docs. In OpenGGF own gitlink, consumer conformance pack/provenance, compression guard/hook parity and canonical fixture paths. Make USA stage capture repeatable, scratch-first and compressed for publication, with an independent comparison and reproducible logical/stored hashes. Implement the Lua decision below. | `test.sh --filter Scd`, Python validator, pack byte reproduction, Java `TestTraceChaserV5ConsumerContract`, compression and movie alignment guards. Capture twice from the same private movie, validate stage, input offset and timing against the independent oracle, and freeze inventory with stored/logical hashes. Stop at a verified external candidate until installation of exact bytes is approved. | Stage producer can start immediately. Install after B replay and publication approval. Accept C's agreed manifest/segment outputs through a later producer change. |
| **B. Shared stage replay, media and comparison** | Own `trace/replay/` outside `runs/` and the carried-state importer, `trace/timing/`, `trace/live/`, CD trace profile and trace metadata/stage resolution in `CdHostedMedia`. Own `AbstractTraceReplayTest` and its catalogue extension, the new CD subclass and the `CdFixtureReplay` migration. Use existing hosted-media capability and canonical disc identity. Verify the stage payload across act and period and reject conflicting metadata. Establish a shared session entry and row-drive path for both headless and live consumers. | Focus strict R11A and stage-entry V-INT tests, `TestVIntServiceTimingReplay`, `TestHardwareTimingAuthorityGuard`, and representative S1/S2/S3K tests. Stop after the paired old/new CD comparison below and proof that wrong media/stage/movie fails before stepping. | Start on private fixtures and synthetic cases. Publish the entry/row/comparison interface for C, D and F early. |
| **C. Natural runs and carried state** | Own `TraceRunManifest`, `trace/replay/runs/`, `TraceSegmentCarriedStateImport`, shared run-chain tests and CD transition/special-stage replay adapters. Specify CD segment identity, program kinds, BK2 spans and gap semantics with A. Use production flow for act clear, time warp, and special-stage/results entry and return. Authorize individual cold-entry carry fields with program evidence. | Compare a cold continuous native BK2 chain across each boundary type. Check native destination identity and first comparable state, movie consumption through gaps, and Time Stone/state retention. Test a standalone destination with the approved seed and a continuous chain whose import is never invoked. Stop after each supported boundary has a repeatable producer and shared run consumer; report unsupported program edges individually. | B for stage admission. A owns producer changes and fixtures. D owns live scheduling call sites. Owner decisions on boundary corpus and carry authority gate acceptance. |
| **D. Native trace browser and live launch** | Own `trace/catalog/`, `game/playback/`, `TraceSessionLauncher`, trace HUD and related localization. Resolve CD stage/run entries through B's validated identity, show the payload/period and actionable media availability, and route through the existing hosted lifecycle. Feed live HUD/reporting from B's comparator and wire C's run caller. | `TestTraceCatalogRunDiscovery`, `TestPlaybackLibrary`, `TestTraceHudOverlay` and an offscreen browser-to-game CD launch. Check absent/wrong disc, malformed entry, trace end, cancel/teardown and deliberate mismatch with first row/field in HUD and report. Stop when the same movie reaches the same comparison result live and headless. | Catalog/UI can start against synthetic data and B's interface. Live stage requires B, live runs require C. D owns browser changes needed by E. |
| **E. Engine-authored recordings** | Own `game/recording/`, `LiveUserRecordingRuntime` and the recording restart in `GameplayTeamBootstrapContext`. Use hosted media for a deterministic fresh CD stage restart on both record and playback. Use existing normalized disc identity (see [RomIdentity.java:43,70](../../../src/main/java/com/openggf/route/RomIdentity.java#L43)) where needed for CD compatibility. Preserve existing cartridge manifest reads and verifier rules. | `TestUserRecordingSessionLauncher`, `TestUserRecordingVerifier`, then a disc-backed record/save/relaunch/verify round trip in a non-Present or non-act-1 stage. Alter one sidecar observation to locate a first mismatch, and exercise absent/wrong media, failure cleanup and a legacy cartridge recording. Stop at a clean recorded replay and correctly diagnosed negative controls through the existing recording entry points. | Parallel with A/B. Coordinate labels and browser availability with D. |
| **F. Capture tools and workflow** | Own `tools/HostedTraceCapture.java`, `TraceCaptureTool`, `GameplayCaptureTool`, their capture tests, OpenGGF player/contributor guides and relevant skills plus generated mirrors. Replace the hosted video row/comparison loop with B's session while retaining presentation, audio, state CSV, frame windows, lag filtering and live production tail. Keep gameplay capture on its supported BK2 path. | `TestSonicCdCaptureTools` under surfaceless EGL and a no-GL `--verify` comparison using the same fixture as B/D. Check named/catalogued trace and run capture, frame/audio counts with and without lag filtering, warp tail, wrong movie and teardown. Check guide commands, Markdown links and skill mirrors. Stop when video uses the same replay verdict and existing capture output contracts pass. | Preserve capture behavior independently early. Switch the live driver after B and add run selection after C/D. Document only verified modes. |

**Merge order.** Land A's producer/conformance groundwork and B's shared stage path first. E may land independently once its CD round trip passes. Land C and D's stage support after B, with D owning the subsequent live-run wiring. Land F's shared capture integration after B and its run/UI documentation after C/D. Install any approved canonical fixtures after their consuming checks pass against the frozen candidate tree. If C needs new metadata, C owns Java manifest semantics and A owns the producer-side changes, copied artifact and pin. If B/C need CD stage identity changes, B owns the shared resolver and C supplies boundary cases. Keep `GameLoop` changes, if needed, with the integration lead as a small wiring patch.

### Shared replay contract to qualify in B

- Resolve a verified USA disc through `HostedGameMedia`; use decoded release identity for replay so local CUE/BIN and CHD packaging can refer to the same disc. Keep pinned CUE/BIN and BIOS hashes as native capture provenance. Resolve CD stages by the program payload, with consistency checks for act and period. The MMD header hash is shared by the stage programs and cannot identify a particular stage. [CdHostedMedia.java:103–124,181–188](../../../src/main/java/com/openggf/game/soniccd/media/CdHostedMedia.java#L103) · [native README:645–648,689–693](../../../tools/tracechaser/bizhawk-headless/README.md#L689)
- Use the existing entry-only V-INT base before the load that consumes the first iteration. Match `bk2_frame_offset + row`; where load is row zero, consume its input cursor once and compare the loaded state. For each subsequent physical row distinguish main-loop, VBlank-only and unserviced VBlank. Keep previous physical input and phase state through pause, frame step, retries and permitted rewinds; a skipped service consumes input and advances no V-INT-owned work. [CdFixtureReplay.java:231–273,440–454](../../../src/test/java/com/openggf/game/soniccd/CdFixtureReplay.java#L231) · [timing contract:259–296](../designs/2026-07-27-cross-game-hardware-timing-trace-contract.md#2026-11-13-approved-extension-unserviced-vblank-lost-v-int-admission)
- Preserve the CD completed-sample rule as a comparison policy shared by headless and live playback. Keep raw row/input diagnostics and the selected expected comparison row visible. Use CD-native status/animation/projection semantics and preserve the current field set when establishing equivalence. Additional authoritative comparison channels such as rings need their own qualification. [CdFixtureReplay.java:317–400](../../../src/test/java/com/openggf/game/soniccd/CdFixtureReplay.java#L317)
- Absent timing means unobserved; an empty stream means observed with no lost V-INT. Reject out-of-order/skipped events, row-zero/main-loop events, and a stream on a host without the approved admission. Extend guard coverage if a production caller changes. No replay authority for CDDA, drive emulation, decoder/PLC progress, counter hydration, or fitted delays follows from this work. The approved lost-V-INT port and any separately approved readiness/input contracts retain their own authority. [AGENTS.md:122–151](../../../AGENTS.md#runtime-invariants) · [timing contract:259–309](../designs/2026-07-27-cross-game-hardware-timing-trace-contract.md#L259)

## Owner decisions

1. **Canonical derived CD traces and exact bytes (A, release acceptance).** The re-host plan and stage matrix explicitly keep the existing native recordings local. General fixture policy allows compressed canonical observations after approval, and the binary hook denies disc images and raw binary assets. TraceChaser is source-only with a bounded synthetic exception; its CD producer explicitly defers publication to the consumer. The sources leave authorization to publish a new CD-derived subset open. Recommend approving a freshly generated minimal subset in OpenGGF, limited to reviewed semantic V5 observations, metadata/provenance and a separately inspected input-only BK2. Audit archive members for embedded states, save RAM or media, and exclude native dumps, screenshots, firmware, disc/sourced asset bytes and the local corpus. Freeze and approve exact bytes and disclosed deltas before install. With approval pending, keep CD candidates external and run synthetic conformance plus disc-backed local tests. [Re-host plan:265–267](2026-11-12-sonic-cd-rehost.md#L265) · [scd-stages.md:30–36](../validation/levels/scd-stages.md#L30) · [validate-policy.sh:28,966–969](../../../.githooks/validate-policy.sh#L966) · [TraceChaser AGENTS.md:17–28](../../../tools/tracechaser/AGENTS.md#L17) · [V5 publication guide:19–28](../../guide/contributing/trace-v5-publication.md#L19)
2. **Lua deliverable (A).** Recommend a CD stage diagnostic Lua entry point with documented limits and a same-movie cross-check for overlapping observations. Keep the native observer as the canonical producer. An equivalent Lua V5 writer with authoritative timing requires a separate evidence gate for identical entry observation and validation. Decide whether the diagnostic satisfies the requested Lua capability before committing to a second writer. [Lua guide:1–5,54–57](../../../tools/tracechaser/docs/lua-probes.md#L1) · [native README:630–644](../../../tools/tracechaser/bizhawk-headless/README.md#L630)
3. **Boundary corpus and authority (C, then D/F run acceptance).** Recommend USA/Sonic as the supported identity and a bounded initial corpus: green ordinary stage, observed-empty timing control, one Quartz Quadrant lost-V-INT route, natural act clear, time warp, and special-stage entry/return, with direct non-Present coverage. Add title/demo/ending traces where the title/program path and row model can be qualified. Approve the corpus and any new CD-specific cold carried-state fields or timing authority before those are enabled. Derive the list from production owners and native observations. Until then keep continuous chains driven by existing state, and report unsupported entry, exit or timing semantics as such. [scd-stages.md:269–275](../validation/levels/scd-stages.md#L269) · [timing contract:313–327](../designs/2026-07-27-cross-game-hardware-timing-trace-contract.md#L313) · [segment carried-state design](../designs/2026-11-03-segment-carried-run-state.md)

## Status

Lane C's canonical campaign runs include approved recorded stage readiness.
The headless run test requires the readiness stream and compares the stages
at their physical BK2 rows through movie end.

The canonical USA [boss-clear run](../../../src/test/resources/traces/scd/runs/boss-to-next-round/run_manifest.json)
starts comparison at R11A on BK2 row 2388. Recorded `RunMMD` disc-work
completions admit R12A at 6948, R13D at 11625 and R31A at 15059. Replay
compares through the final BK2 row 15599. The fixture-backed negative
control moves only the R31A completion one row earlier and rejects it
during verified run-plan binding at ordinal 2. All four stage V-INT
timing streams are observed and empty.

The canonical USA [Quartz Continue run](../../../src/test/resources/traces/scd/runs/quartz-full/run_manifest.json)
boots the production title from the movie's internal backup RAM, chooses
Continue and compares R51A from BK2 row 2212 and R52A from 7318 through the
final row 9697 on the absolute completed V-INT clock. Rows 0 to 2211 are
consumed as physical input but not compared: the prefix has no native
observation member. Fixture-backed controls fail on an altered R52A
stage-load count, an R52A readiness edge one row early and a dropped R51A
lost V-INT.

The canonical USA [opening-return run](../../../src/test/resources/traces/scd/runs/opening-return/run_manifest.json)
compares 1,801 TITLEM rows across two visits and consumes the physical BK2
cursor from row 1332 through movie end at 9019. Its three qualified
disc-work completions are OPEN_M at 3105, the first whole OPN.STM bank at
3255, and returning TITLEM at 8901. Normal play ends the film three rows
early. One row belongs to later drive bank delivery and two to sub-CPU
peer and PCM completion. BizHawk 2.11's main-CPU execute hooks cannot
separate the two peer rows between buffer synchronization and transfer
scheduling. The film span remains provenance.
[Known discrepancies](../../status/known-discrepancies.md#sonic-cd-hardware-timings-not-modelled)

Lane B provides `CdStageReplaySession.prepare(trace, moviePath, host)` for a standalone V5 CD stage. Open the disc through the host's `HostedGameMedia` and keep it open for the gameplay session. Preparation validates stage metadata, the BK2 hash when declared, the entire physical input span and the lost-V-INT stream. Call `prepareStageLoad(loadHost, source)` on the module that owns the imminent load, load `session.level()` through production, then call `validateLoadedStage()` before consuming row zero. The load supplies the first main-loop iteration.

Lane F can attach a `RecordingFrameDriver` to `session.movie()` at `session.movieOffset()` and pass its main-loop, setup-only, VBlank and input-only callbacks to `step(...)`. Lane D can use the same step or use `prepareNextRow()` and `commitRow(row, input)` around its production scheduling. The row admits a main loop, one VBlank, or input consumption alone for load row zero and unserviced VBlank. A retried preparation returns the same row. Both consumers can publish committed rows through `LiveTraceComparator.forCdStage(...)` and `acceptCdStageRow(row)`. The physical row remains the HUD cursor, and `currentComparisonFrame()` exposes the selected completed sample. Rewind requires restoring engine and movie-driver input-edge state together before calling `rewindAfterRestore(nextRow)` and repositioning the comparator.

The paired USA CUE/BIN census used Java 25, `maven_queue.py -Dmse=off`, and the same movie, metadata, comparison and timing inputs on `0932fbb7a1` and Lane B. Both per-payload reports were byte-identical. The 70 short payloads compared 57,049 of 57,049 rows, and the 28 long payloads compared 149,633 of 149,633 rows. Neither census had divergences or harness errors. The separate R11A K2 check matched all 1,411 rows. The R51A, R51B, R51C and R52A lost-V-INT routes matched 4,735, 5,470, 7,132 and 4,752 clock samples respectively, with zero clock or ring mismatches before and after. Census SHA-256 values are `63f7a8f9f11df01063e9d50af2d329c10c5f6b273bda752859e6bf9974cb05d4` (short) and `4832f8efe1d6ffda32e754f4b58f1d9c817b2a3e2268fd10319f898dab86eb7d` (long).

Lane D resolves standalone catalog entries through `CdHostedMedia.traceStage`.
The browser probes configured media for setup diagnostics. The hosted gameplay
boot verifies the full disc and retains it until the world retires. The live
scheduler consumes load row zero once, then commits each admitted physical
row to the shared session and publishes it through the CD comparator. Trace
completion holds the last represented state for the existing HUD and return
fade. Standalone CD replay has no trace rewind.

Continuous CD runs stay unavailable in the browser until Lane C provides the
run caller. The launcher dispatches hosted stages before cartridge bootstrap.
Lane C can add a separate hosted-run dispatch there and retain ownership of the
continuous movie cursor and segment transitions. Its admitted stage rows can
use the same comparator entry point. Continuous segments must keep their
production world and carried state through the boundary.

Lane C owns continuous transition admission and carried state. Lanes D and F own the interactive scheduler and hosted capture integration, including their presentation, playback-tail and teardown checks.

### Lane C stage-to-stage qualification

A Sonic CD V5 run records each comparable stage as a `level` member with
`trace_profile: scd_stage` and its disc `stage_file`. Its physical BK2 span is
`[bk2_frame_offset, bk2_frame_offset + trace_frame_count)`. For an act
advance or time warp, the outgoing span ends at `mode_change_bk2_frame`;
subsequent unrepresented rows run to the first comparable iteration of the
destination. The headless consumer compares the production load's payload and
row against the manifest, and sends represented stage rows through Lane B's
stage admission. Continuous replay requires the owner-approved run-root
`hardware_timing.jsonl.gz` companion under the
[hardware timing contract](../designs/2026-07-27-cross-game-hardware-timing-trace-contract.md).
The first destination level V-INT releases the prepared production load at the
recorded BK2 row. An early or late entry fails comparison. The headless caller
steps production through every gap row.

The native distinction comes from IPX `RunLevel` (IPX.asm:549–602). It tests
bit 7 of `timeZone`, runs `SCMD_WARP`, then chooses the period's file for
the same act. Its normal exit considers `specialStage` before reaching the
next act. The campaign also advances from a returned Act 3 boss into the
next round's Act 1 Present (`RunBossLevel`, IPX.asm:606-629, and
`RunR4` / `RunR5`, IPX.asm:211-234). Both advances use `level_advance`
and the same recorded stage-entry readiness boundary.

A USA native boss-clear candidate recorded R11A [2388, 6608), R12A
[6948, 11192), R13D [11625, 14564), and R31A [15059, 15600). The
producer qualified the R31A entry interrupt at BK2 row 15059.
IPX `WriteSaveData` uses Word RAM as a temporary buffer between rounds
(IPX.asm:1438-1475). The producer distinguishes that buffer from an
intervening executable MMD through the entry field IPX uses
(`RunMMD`, IPX.asm:1319-1321). All four lost-V-INT streams were present
and empty. Lane C observes the warp flag while the source still owns RAM and
checks that the stage program changed during a warp gap. On the engine side,
`CdProgramFlow.stageEnded`, `CdSceneCoordinator` and the production
level loader own both paths. A warp keeps the live `CdWarpRequest` and its
carry until the destination load. No continuation calls the standalone
carried-state importer.

The owner approved three USA runs for
`src/test/resources/traces/scd/runs/`. Each run keeps its original BK2 and
replays the following spans from a single input log:

| Edge | Source BK2 span | Gap BK2 span | Destination BK2 span |
| --- | ---: | ---: | ---: |
| R11A → R12A, act clear | [2388, 6608) | [6608, 6948) | [6948, 7400) |
| R11A → R11B, Past warp | [2388, 4157) | [4157, 4859) | [4859, 8000) |
| R11A → R11D, Future warp | [2388, 4136) | [4136, 4843) | [4843, 8000) |

Recorded payloads reproduced byte-for-byte in a second native capture. The
independent flow and time-travel probes agree on player position and
subpixels, velocities, flags, rings, camera position and `levelFrames`
across both spans of each movie. The act-clear schedule combines the
New Game opening with the R11A full-act input sequence shifted by the
difference in native stage entry rows. The cold native run and independent
probe use controller input alone.

The independent probes log one-based completed frames. At zero-based BK2
rows 6947, 4858 and 4842 the destination is in the main loop with
`levelFrames = 0`. The recorder opens the segment after those rows and
samples the next advance, where `levelFrames = 1`, at the published
offsets 6948, 4859 and 4843. Each destination's input is neutral from
one row before its first iteration through movie end. The movie input
ties at the published offset and minus one. At plus one it matches every
available row and runs out of movie for the final sample. The earlier
manifest mode change anchors source closure and supplies no destination
input samples. The alignment guard uses only available rows to detect
input changes and still requires every row at the published offset.

With the existing trace bootstrap and load-time simulation `NONE`, the
production loads appear at BK2 rows 6631, 4578 and 4557 respectively, 317,
281 and 286 rows earlier than native. The first comparable act-clear state
matches. The initial Past and Future comparisons differed in `oAnim`
($02 instead of $00). `LevelStart .ClearObjects` (Level/Main.asm:186–192)
clears the player slot, `LoadTimeWarpData` restores `oFlags` without an
animation byte, and `ObjSonic_Init` returns before normal animation
(Level/_Objects/Sonic/Main.asm:135–155). The engine now preserves that
initial animation independently of the restored rolling flag.

The installed readiness streams admit the destinations at BK2 rows 6948,
4859 and 4843 after consuming 340, 702 and 707 gap rows respectively. PR #636
corrected the five-pixel landing difference at Past row 4915 and Future row
4909. `TestSonicCdRunChain` uses the canonical run directories by default and
asserts all three movies through their final rows.

No new cold-entry analogue is authorized by these observations. A future
standalone warp import would need a separate pre-load export of the bank
written by `SaveTimeWarpData` (Level/_Objects/Sonic/Main.asm:532–567) and a
field-by-field check of `LoadTimeWarpData` (Level/Load Saved Data.asm:7–40).
The destination physics rows and live ring/time counters cannot supply that
bank. Any proposal to align native load or interstitial program durations
needs its own production owner, phase observations and approval under the
[hardware timing contract](../designs/2026-07-27-cross-game-hardware-timing-trace-contract.md).
The first cold stage uses the existing Lane B entry base. Comparable stage
rows retain the existing lost-V-INT admission.

### Sonic CD V5 movie backup-RAM start

The owner approved a CD-only startup exception for movies that begin with
internal backup RAM. The USA native backup-RAM probe
(`tools/soniccd/backupram_native_probe.cs`) reports 532,480 bytes from
BizHawk 2.11 GPGX. It verifies the last 8,192 bytes against the canonical
internal CD BRAM byte order. The leading 524,288 bytes must match the
empty, formatted external volume. `TestCdBackupRamNative` compares the
engine's internal volume and save records against the native BIOS dumps.

A declared start needs the BK2 header `StartsFromSaveRam True`, exactly one
bounded `MovieSaveRam.bin` member and its lowercase SHA-256 in
`source_bk2_saveram_sha256` in the first stage metadata. The digest covers
the entire decoded member. The existing source BK2 hash still covers the
whole movie. TraceChaser verifies the GPGX image before frame zero. OpenGGF
rejects a missing, duplicate, mismatched or unsupported image, malformed
internal device, or embedded savestate before replay. Blank power-on
movies retain their existing startup path.
The title-to-New-Game recorder and replay require a blank start. The
SaveRAM start is available to ordinary CD campaign runs through Continue.

The run attaches just the verified internal bytes as a session-local
`CdBackupRamHost` before IPX `Start`. `CdBackupRam` owns the image and game
writes. The movie's title input selects Continue and `LoadGame` selects
the first stage from its ordinary save (`LoadGame`, IPX.asm:137-154,
`RunR5`, IPX.asm:229-234). The manifest verifies that choice. Writes never
reach the player's durable backup RAM. This startup input does not extend
carried-state imports or hardware timing. Physics and auxiliary observations
remain comparison-only throughout the run.
The Continue path lets stage initialization establish its own V-INT clock.
The Lane B pre-row-zero counter seed remains limited to stage-only launches
that start after the title.

The native Continue movie enters R51A at BK2 row 2212 and closes it at 6968.
It enters R52A at row 7318 after a 350-row gap. TraceChaser records lost
V-INTs at R51A rows 1369 and 3417 and R52A row 1478. The R51A and R52A
`RunMMD` completions use `disc_work` at `disc_program_entry` on BK2 rows
2212 and 7318.
Both levels bind the same SaveRAM SHA-256
`860ba444f35f9d3a1323c608148288c0eed0735217de1568b04da16f0311cb14`.

The full 9,698-row movie has BK2 SHA-256
`bf539b06d5fbc14dc6acae49dcc1184e41255761907f6d65b783a75f1b6b37e3`.
Both `NONE` and `PROFILED` on the earlier `b361c6bc` base first
reported a gameplay mismatch at BK2 row 9323
(R52A row 2005), with one ring on native and two in the engine. R51A's first
clock was 48 in both with the earlier stage-only seed. R52A's first clock
was 47 on native, 22 in the engine with `NONE` and 69 with `PROFILED`.
Removing R51A event 1369 reported
native 1417 and engine 1418 on BK2 row 3582. Before the disc-work
migration, moving only R52A readiness to BK2 row 7317 reported early LEVEL
entry. The earlier single-edge verified `disc_work` plan rejected the
same shift during binding at ordinal 0.

An opcode-checked native probe observed R52A clear its clock at `loc_201600`
(`r5/main.asm:159-165`). The campaign serviced 21 routine-zero interrupts
before the first PLC VSync at `loc_2016B0` (`r5/main.asm:215-221`). A retail
Stage Select movie for the same MMD and fresh-entry PLC serviced 22. Both then
serviced $0C once, $00 twice, $12 22 times, and the first gameplay $08
(`r5/main.asm:278-299,675-725`). `LostRingMain` uses the absolute clock plus
the scan slot before its floor check (`objects/ring.asm:401-417`). The
`disc_work` publication edge identifies the first gameplay iteration. The
live service split reduced the R52A engine clock to 48. That run first
differed at BK2 9327, with two native rings and one engine ring.

The native TITLEM probe on this movie qualified the installed handler's
first armed service at BK2 1331, Continue flag $02 at 1701, and last TITLEM
row at 1726. Native IPX runs MD and backup-RAM initialization before
dispatching the first title (IPX.asm:28-48,50-71). Headless replay opens
the production title host immediately, so the earlier unpaced replay
reached R51A at 944, before native TITLEM was armed. In the recorded run,
production Continue still chooses the stage via `LoadGame` and `RunR5`
(IPX.asm:137-150,229-234). Replay consumes the whole prefix and requires
its independently prepared load to complete the first $08 on BK2 2212.
This timing comparison covers the stage handoff. The native BIOS/IPX
and TITLEM prefix stays outside the stage observation spans.

TraceChaser `64c2144d` recorded identical full captures twice. R51A has 24
routine-zero interrupts and R52A has 23. On OpenGGF `dfc84f4e` the
approved count path matches the completed entry clocks of 48 and 47,
the subsequent absolute completed V-INT samples, and all compared
gameplay rows through BK2 9697. The 9327 ring difference is gone.
`savedCampaignMovie` consumes both recorded counts and all three
lost-V-INT rows. The owner approved the exact 11 files on 2026-12-02 and
they are installed as `quartz-full`. The test requires the disc and that
fixture by default; `-Dsoniccd.saved.run.directory` selects another local
run.

```bash
python3 tools/testing/maven_queue.py -Dmse=off \
  '-Dtest=TestSonicCdRunChain#savedCampaignMovie*' test
```

TraceChaser does not track BK2s. The OpenGGF binary hooks inspect outer
paths and do not inspect a BK2's embedded backup-RAM bytes, so each
backup-RAM movie needs owner approval of its exact bytes.

### Lane C special-stage excursion

The native route enters via the giant ring. `ObjBigRing_Main` sets the
`specialStage` flag on contact and moves Sonic past the camera before the
level program returns (Level/_Objects/Level End/Main.asm:488–515).
IPX `RunLevel.SpecialStage` copies the current stage ID and Time Stones to
the program (CD Initial Program/IPX.asm:582–602). `SPCmd_LoadSpecStage` loads
`SPMM__.MMD` and `SPSS__.BIN` before the first special-stage V-INT (CD System
Program/SPX.asm:1468–1494).

The V5 run has a `scd_special_stage` member followed by a
`scd_special_results` member for the same visit. Both cover physically
consecutive BK2 rows within their spans. `giant_ring` admits the special
stage's first fade-in V-INT. `special_results` crosses the results setup
within the same MMD. It adds no hardware readiness edge. `stage_exit`
admits the next level's first iteration through the ordinary stage-entry
readiness boundary. The observers recognize `Start` and `Results` at
their `PrepFadeFromWhite` / VSync calls and the results exit at `.Done`
(Special Stage/Main.asm:162–166,348–353,393–402).
The replay steps the production owners with the same movie input through each
gap and compares program identity at the first comparable iteration.

| ROM field | Program evidence | Continuous replay and owner approval |
| --- | --- | --- |
| `timeStones` | `Sub.asm` `.StageBeaten` sets the current bit at lines 332–336. `Main.asm` `Results` copies `timeStonesSub` at lines 295–296. IPX `.SpecialStage` reads the resulting mask at lines 593–597. | The results row and the returning level's `time_stones` observe the mask. The existing `CdProgramFlow` carries it. A standalone import of this mask would require owner approval. |
| `curSpecStage` | `Sub.asm` `.GetNextStage` searches the mask at lines 341–356. `Main.asm` `Results` stores the resulting ID at line 295. | The results row compares the next ID. The entering ID stays constant in both manifest members. A standalone import of the next ID would require owner approval. |
| `score`, `nextLifeScore`, `lives` | `Main.asm` `AddScore` updates the campaign globals at lines 433–455. | The existing results owner applies the tally. The results rows compare score, lives and bonus counters. Any standalone import of campaign score, lives or the extra-life threshold would require owner approval. |

Run continuations retain the live production state. No new field is added to
the standalone carried-state importer. The candidate bytes require independent
owner approval before installation.

Two controller-only BizHawk 2.11 USA campaign movies reached the giant
ring in R11A at BK2 row 8067 with 54 rings and continued through the results
into R12A. The special stage begins at BK2 row 9108 in both. The failure's
results begin at 14289 and R12A begins at 15244 with a zero Time Stones mask.
The win's results begin at 11265 and R12A begins at 12219 with mask $01.
Both were captured from power-on. The route search used checkpoints while
authoring. The final movies consist entirely of controller input.

OpenGGF admitted the failed movie's special program at row 9108. Native's
first post-fade update is at row 9149. A read-only execute hook on SPMM
`VInterrupt` observed an interrupt entry with no armed `VSync` on 16 rows
from 9117 through 9147. `VInterrupt` takes `VInt_Lag` in this case
(Special Stage/Main.asm:884–890,999–1007). These rows are physically present
and do not advance the white fade. The unchanged baseline Java session
advances into its first update on session frame 25, corresponding to BK2
row 9132. There it has mapping frame $01 and timer fraction $12, while
native still has $00 and $13. The disc
load's readiness edge cannot pace the running fade. This remains a
special-stage scheduling frontier. Playback leaves the native comparison
and its physical rows intact.

## Migration and acceptance

- **Migrate reusable mechanics.** Move disc-backed bootstrap, BK2 cursor and phase admission, comparison row selection, and field comparison from `CdFixtureReplay` to the shared session. Leave a thin adapter for legacy paths and per-row hooks until remaining callers migrate. Move `HostedTraceCapture.Replay` onto the same session and retain its capture-only presentation and tail logic. Avoid copying region/stage identity policy to the launcher or catalog.
- **Keep independent evidence.** Retain `TestSonicCdFixtureFrontier` and the strict 1,411-row `TestSonicCdR11aTraceReplay`, as well as CD-native object, special-stage, boss, pixel, clock and audio assertions. Keep `TestCdRetailRouteReplay` as a route diagnostic and `TestSonicCdStageChangeIsolation` as an explicit reload/isolation test. Keep the native probe/census and local file lookup for this suite. A single successful catalogued replay cannot replace any of these assertions. [CdFixtureReplay.java:162–194,274–305](../../../src/test/java/com/openggf/game/soniccd/CdFixtureReplay.java#L162) · [TestCdRetailRouteReplay.java:33–49](../../../src/test/java/com/openggf/game/soniccd/TestCdRetailRouteReplay.java#L33) · [scd-stages.md:85–93](../validation/levels/scd-stages.md#L85)
- **Measure before replacing.** On the implementation base, run `TestSonicCdFixtureFrontier` once for each local root, with the same verified media, input hashes, payload list, flags and test selection on the candidate. Use `-Dsoniccd.frontier.out=<task scratch file>` for each census and `-Dsoniccd.frontier.continue=true` for targeted reconvergence checks. Compare each payload's trace and compared row counts, first divergent row, fields/values, and harness errors. Check R11A K2 separately and compare row-zero and timing results on the four Quartz routes. First-error reporting includes the mismatch in the compared count. Use the published re-host figures only as historical context (146,390/149,633 route rows, 26/28 routes to their end; 56,879/57,049 short rows, 68/70 short fixtures at `6c5c0e2764` and `45463c80bd`). Repeat on the same base inputs, including CUE-backed tests requiring `soniccd.media.root`, before attributing changes. No runtime baseline was measured for this plan. [TestSonicCdFixtureFrontier.java:25–34,43–105](../../../src/test/java/com/openggf/game/soniccd/TestSonicCdFixtureFrontier.java#L43) · [TestSonicCdR11aTraceReplay.java:63–86](../../../src/test/java/com/openggf/game/soniccd/TestSonicCdR11aTraceReplay.java#L63) · [scd-stages.md:153–154](../validation/levels/scd-stages.md#L153) · [re-host totals and counting convention](2026-11-12-sonic-cd-rehost.md#L250)
- **Close the delivery gates.** Require shared replay to reproduce retained native assertions and discrepancy attribution. A deliberately changed observation must surface in JUnit, live report/HUD and video verification while leaving input and engine state unchanged. A deliberately invalid timing event must fail before replay. The lead runs change-based bounded smoke and guards, targeted disc runs with classified skips, and cartridge replay sentinels. Use `python3 tools/testing/maven_queue.py -Dmse=off "-Dtest=TestSonicCdFixtureFrontier" test` with the two local fixture roots for the paired census, and `python3 tools/testing/run_categories.py --base <pre-task-sha> --workers 2 --run` for bounded smoke. Record tested SHA, exact commands, input availability, first differences, named deferrals and verdict. Follow the [measurement hazards](../../agent-workflow/briefing-trace-rounds.md#measurement-hazards--all-produce-plausible-output) and [testing guide](../../../tools/testing/README.md). Report feature parity per qualified mode and keep pre-existing gameplay frontiers visible.
