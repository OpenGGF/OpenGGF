# Tools and promoted probes

Index of promoted probes, oracles, comparators, samplers and `com.openggf.tools`
CLIs. Promote a probe here when it answered a recurring question or took over an
hour to get right: give the script or class a header (purpose, inputs, origin)
and add a one-line entry below. The rule for what to keep, and where lessons and
rejected approaches go, stays in
[Preserving how the work was done](../docs/agent-workflow/README.md#preserving-how-the-work-was-done).

These entries moved out of `docs/agent-workflow/README.md` so that file can stay
a navigation index. Nothing in the list was dropped.

## Promoted probes

- [Atlas cycle](performance/AtlasCycle.java) measures CPU and allocation while installing and releasing level tiles with aliases. See the [December 2026 restart comparison](../docs/architecture/validation/performance/2026-12-31-atlas-reclamation.md) for the headless workload and commands.
- [Sonic CD regional stage tables](soniccd/regional_stage_catalogues.py) verify the shared Japanese and European programs before locating stage, player and object tables. [Regional program tables](soniccd/regional_program_catalogue.py) check the three sets of movie, title and special-stage offsets. Both take `--media-root` and `--check`. See [regional validation](../docs/architecture/validation/2026-11-18-sonic-cd-regional-media.md) (December 2026).

- [Sonic CD demo probe](soniccd/demo_native_probe.sh) records player movement, camera position and rings from the three ordinary title demos in BizHawk 2.11. See the [regional comparison](../docs/architecture/validation/2026-11-18-sonic-cd-regional-media.md#ordinary-stage-demos).

- [Sonic CD disc check](soniccd/DiscCheck.java) checks all 35 tracks of a Japanese, European or USA CHD or CUE against a universal JAR without a window or saved result. Compare normal and single-reader runs when a native launch reports a FLAC error (December 2026, #1179).
- [Sonic CD tile transfers](performance/CdTileTransfers.java) checks every stage in a USA CHD or CUE against the atlas uploads on a switch, a repeat and a single tile repair. See the [December 2026 restart measurements](../docs/architecture/validation/performance/2026-12-31-cd-stage-uploads.md#check-the-tiles-without-a-display).
- [Distribution text probe](i18n/DistributionTextProbe.java) compares formatted host and mod messages across engine JARs, including regional fallbacks, plural counts and mixed-direction text. See the [release catalog checks](../docs/architecture/designs/2026-10-29-internationalisation.md#release-catalog-checks-2026-12-22) for the two-process comparison.
- [Thread allocation counter](testing/ThreadAllocationCounterProbe.java) checks for bytes charged between consecutive JDK counter reads. See the [OpenAL cursor controls](../docs/architecture/validation/audio/2026-12-17-openal-cursor-allocation.md) for commands.
- [Mod session qualification](mod-isolation/README.md) covers the [real game worker](mod-isolation/CheckSession.java), [profile and permission checks](mod-isolation/CheckProfile.java), matched frame timings on [Linux](mod-isolation/frame-cost/run.py) and [Android](mod-isolation/frame-cost/android/build.py), [software GL binding](mod-isolation/CheckSoftwareMesa.java), [Linux confinement tests](mod-isolation/linux/tests/test_openggf_isolate.py), [Windows and macOS probes](mod-isolation/windows/probe/qualify.py), [Android service checks](../android/README.md#check-session-isolation), [catalogue signing](mod-isolation/catalog/README.md) and [signed downloads through to playback](mod-isolation/catalog/check_session.py).
- [S3&K form loading](performance/FormLoad.java) measures CPU time and allocation while each character loads its powered form. See the [reload comparison](../docs/architecture/validation/performance/2026-12-31-s3k-form-art.md).
- [Three Openings](../examples/three-openings/README.md#reproducible-authoring-and-evidence) gives commands for [ChallengeProbe](../src/main/java/com/openggf/tools/challenge/ChallengeProbe.java) and [WorkerReplayDiagnostic](../src/main/java/com/openggf/tools/challenge/WorkerReplayDiagnostic.java). Compare solo and shared input, GPU frames, pre-focus audio and checkpoint replay across isolated game processes.
- [Window capture](challenge/capture_host.py), [lifecycle checks](challenge/check_host_lifecycle.py) and [startup checks](challenge/check_window_startup.py) record the Three Openings host, its private audio output and worker recovery. Run them on an isolated display.

- [Cartridge launcher probe](../src/test/java/com/openggf/tests/trace/runs/CartridgeVisualRunProbe.java) replays the nine installed cartridge runs through the production launcher, including title, gap and terminal comparisons. Run `python3 tools/testing/maven_queue.py -Dmse=off -Dtest=CartridgeVisualRunProbe test` with the verified cartridges.
- [Native S3K run probe](../src/test/java/com/openggf/tests/trace/runs/S3kNativeRunProbe.java) checks a complete run against its movie, including loads, pause waits and the recorded ending. Run `python3 tools/testing/maven_queue.py -Dmse=off -Dtest=S3kNativeRunProbe -Dopenggf.probe.run=/path/to/run -Dopenggf.probe.movie=/path/to/movie.bk2 test`. Omit the movie option for the standard shared movie layout. Add `-Dopenggf.probe.polls=/path/to/new.csv` for a post-step log of the cursor, clocks, pending loads, players and moving rings.
- [S3K poll comparison](traces/compare_s3k_run_polls.py) checks that CSV against every input of a level-only V5 run. The [moving-ring comparison](traces/compare_s3k_run_rings.py) also takes the original BK2, native endpoint log and ring CSV.gz. It reports interrupted inputs separately from completed steps and fails on any difference. See [the December audit](../docs/architecture/validation/trace/2026-12-14-five-game-trace-validation.md#moving-rings-in-the-continuous-movie).

- [Fixed-input S3K capture](bizhawk/README.md#capture-the-last-playable-input) records a private run from a selected act and a controller stream, including lag and the last gameplay state. It checks the second pass before publishing a local manifest. Use the same host to extract an uninterrupted interval of controller polls. Originates in the December 2026 Sandopolis and Death Egg checks.

- [Hard Boss Rush input replays](../src/test/java/com/openggf/TestBossRushHardInputs.java) check every runner and linked encounter at 320, 496 and 800 pixels using only [controller holds](../src/test/resources/inputs/bossrush). Run `python3 tools/testing/maven_queue.py -Dmse=off -Dtest=TestBossRushHardInputs -Dopenggf.test.allBossRushInputs=true test` with the three cartridges. Originated in the 0.9 Hard work for #1608.
- [Boss Rush gallery verifier](modding/verify_boss_rush_panels.py) checks each unscaled guide panel against the RGB pixels of a Boss Rush test capture. Pass the diagnostics root and one or more gallery PNGs. Requires Pillow.
- [Boss Rush runway](../src/test/java/com/openggf/TestHostedCartridgeHandoff.java) measures a cold cartridge change with delayed preparation, motion, audio and EGL frames. [Runway timing](../src/test/java/com/openggf/TestRunwayTiming.java) compares two completed fights across different worker delays. [Runway background](../src/test/java/com/openggf/TestRunwayBackgroundContinuity.java) compares 900 waiting frames at each width with an independent native Green Hill render. See the [isolated run](../docs/architecture/designs/2026-12-12-boss-rush-cartridges.md#reproducing-the-continuous-track) for inputs and limits. Originated in the 13 December 2026 approach spike.
- [Boss arena survey](../src/test/java/com/openggf/level/BossArenaSurvey.java) reports settled walls and the widest difference between their noise margins. Add `-Dopenggf.test.trackArenas=true` to the [wide route checks](../docs/architecture/designs/2026-12-12-boss-rush-cartridges.md#wide-boss-arenas). Originated in the 14 December 2026 Angel Island framing review.
- [Runway timing report](testing/report_runway_timing.py) matches paired capture logs with the test JVM’s HotSpot safepoints. Use `--stock-opening` for a separately booted Emerald Hill control. It flags metadata pauses during play, incomplete preparation, repeated passage pictures and skipped steps. Use `--pictures` to compare the first 141 published pictures across repeated trials at the same publication step. The optional `--loads START END` reports generated classes and committed metaspace for a window in seconds after release. See the [13 December HUD investigation](../docs/architecture/designs/2026-12-12-boss-rush-cartridges.md#first-use-and-frame-pacing-13-december) for the logging options and examples.
- [Stageplay facing prevalence probe](../src/test/java/com/openggf/stageplay/runtime/ProbeStageplayFacingPrevalence.java) renders every shot of the given Stageplay scenes through the capture path and reports, per Live player, the frames drawn facing against the authored intent, proved in pixels. Run `python3 tools/testing/maven_queue.py -Dmse=off -Dtest=ProbeStageplayFacingPrevalence -Dprobe.out=/scratch/dir "-Dprobe.scenes=/abs/a.stageplay,/abs/b.screenplay.json" test`. Originated in the Stageplay settle-facing fix on 21 December 2026.
- [Boss Rush entry probe](../src/test/java/com/openggf/BossRushEntryProbe.java) reports the live camera bounds, active act, player and native boss routine as you run right into a candidate arena. Run `python3 tools/testing/maven_queue.py -Dmse=off -Dtest=BossRushEntryProbe '-Dopenggf.probe.entries=s3k,sonic,AIZ1,0,1,0,0xF60,0x2FB,2' test`. Separate entries with semicolons. Set `-Dopenggf.probe.keepRight=true` to keep holding right after the trigger.
- [Boss Rush terrain probe](../src/test/java/com/openggf/tools/BossRushTerrainProbe.java) lists both decoded collision paths in a world rectangle. Run `python3 tools/testing/maven_queue.py -Dmse=off -Dtest=BossRushTerrainProbe#s2 -Dopenggf.probe.zone=10 -Dopenggf.probe.act=0 -Dopenggf.probe.bounds=0x150,0x100,0x190,0x150 test` with the verified cartridge. Select `s1`, `s2` or `s3k` and zero-based zone and act. For multiple rectangles on the same cartridge, replace the three probe properties with `"-Dopenggf.probe.requests=0,1,0xf00,0x300,0x1080,0x380;1,0,0x3500,0x500,0x3580,0x700"`. Add `-Dopenggf.probe.clip=true` to clip the far edges to each map. Originated in the Silver Sonic tunnel investigation on 13 December 2026.

- [Rendered held-rewind probe](../src/test/java/com/openggf/TestRenderedRewindPerformance.java) measures the live Engine scheduler with isolated EGL and no-device audio. Select it explicitly with `-Pbenchmarks -Dtest=TestRenderedRewindPerformance`; `openggf.perf.*` properties select a recorded input route, character/team, repeats and JSON/JFR destination. Use the [runtime isolation owner](performance/run_isolated.py) for counterbalanced prebuilt baseline and fixed timing runs. Engine forward/restore pixel comparisons are regression evidence, not emulator parity evidence. Origin: LRZ1/SOZ2 rewind performance, 2026-11-02.
- [Rendered cross-level cache audit](../src/test/java/com/openggf/level/TestRenderedRewindCacheMatrix.java) checks five unchanged-world restores at 68 stock act/scene entries using real EGL rendering. Select explicitly with `-Pbenchmarks -Dtest=TestRenderedRewindCacheMatrix` and all three verified ROM properties. `openggf.cacheAudit.output` selects JSON output; `openggf.cacheAudit.entry=s3k:10:1` selects a single entry. Cache assertions and reported picture matches have different scope; see the [cross-level record](../docs/architecture/audits/performance/2026-11-03-rewind-level-audit.md). Origin: other-level follow-up to LRZ1/SOZ2, 2026-11-03.

- [Stageplay speech sync](../docs/guide/creating/stageplay-authoring.md#validate-inspect-and-timeline): `timeline` emits the production PSG speech events beside exact text reveal frames (2026-10-24 voice audition task).

- [Master channel catalogue](../racing/deploy/README.md#hostname-discovery-srv-records): `racing/deploy/master_channels.py` prints a branch channel's master endpoint from `master-channels.properties` and checks the published `_openggf._tcp` SRV record against it without editing DNS; CI runs it before each testbed deploy (2026-11-01 hostname-only endpoints).
- [AMP testbed deploy](../racing/deploy/README.md#multiplayer-testbed-amp): `racing/deploy/amp_deploy.py` stops, updates and restarts a multiplayer master in CubeCoders AMP, then requires a certificate-validated WebSocket upgrade; CI runs it after smoke on develop/next (2026-11-01 testbed deployment).
- [Racing deployment witness](../racing/deploy/README.md#deployment-witness): `racing-server deployment-smoke` checks real TLS relay, recording upload, ROM replay and an external signed verdict using fresh isolated fixtures (2026-10-23 Docker deployment).
- [Racing socket stress tool](../racing/README.md#adversarial-and-capacity-testing):
  reproducible local room-capacity, hostile-state and lifecycle checks, with explicitly
  scoped protocol-load measurements (2026-10-21 racing stress task).

## Tools

- [Character title music probe](../src/test/java/com/openggf/tools/audio/CharacterMusicProbe.java) records the cartridge or packed mod’s title song, SMPS events and per-frame channel state without a sound device. See the [timing check](../docs/architecture/validation/audio/2026-12-21-character-title-timing.md) for commands and examples.

- [SMPS synthesis probe](../src/test/java/com/openggf/tools/audio/SmpsSynthesisProbe.java) checks stereo PCM hashes and times Fast FM and PSG through the paced driver. Run `com.openggf.tools.audio.SmpsSynthesisProbe <check|round-number> s1.gen s2.gen s3k.gen` on the test classpath. See the [2026-12-15 audio measurements and instructions](../docs/architecture/validation/audio/2026-12-15-fast-fm-psg.md).

- [Rendered frame region comparison](testing/compare_frame_regions.py) detects creator-coloured corruption outside independently declared regions as well as native remnants. Requires lockstep stock/clean-baseline/candidate PNGs and an authored-geometry region ledger; missing frames fail. Keep a corrupt negative control, capture hashes and full-resolution transition review. See the [usage](testing/README.md#rendered-frame-region-comparisons). Origin: S2 final cockpit capture review, 2026-11-11.
- [GHZ3 sprite-pixel comparison](traces/compare_s1_ghz3_sprites.py) aligns the GPGX published sprite table with the prior RAM table and compares the engine's full and tiles-only PNGs against native sprite pixels at 320×224. It reports differing rows and pixels after quantizing both sources to the Mega Drive's three-bit channels. Origin: 2026-12-03 Green Hill boss and capsule audit.
- [Character art coverage probe](../src/test/java/com/openggf/level/objects/TestCharacterArtCoverageAudit.java) loads the verified ROM and example sheets through production binding. `-Dart.audit.output=<external-dir>` writes numeric inventories; [report generator](modding/character_art_audit.py) joins them with creator provenance and native labels. Origin: MICA/TALON art audit, 2026-11-09. No native pixels are written; diagnostic TALON binding is not integrated Tails coverage.

- [Native S1 ending initialization timing](tracechaser/docs/capture-s1.md#ending-initialization-timing): observe actual ending/font/demo loads with fixed opcode cuts and fail-closed callback qualification, then compare independently encoded ROM fingerprints before publication. Reuse a saved native state near later probes and the unedited movie; retain strict full-run comparison. The [S1 chain audit](../docs/architecture/audits/2026-11-06-s1-chain-plc-timing.md) records the bounded clock/RNG proof and limits (2026-11-07).

- [Native S3K initialization timing](tracechaser/docs/capture-s3k.md): `--initialization-timing` observes load-phase service and completion, with rejection diagnostics for unsupported interrupted routines and later callbacks; it exports no CPU/slot state. Origin: [2026-11-03 synchronous loading](../docs/architecture/designs/2026-11-03-synchronous-load-vint-accounting.md).

- [Shared-checkout integration](git/INTEGRATION.md): `integrate.py`
  holds a machine-local checkout lease across fail-fast delivery and preserves
  conflicts/staged work through explicit recovery and handoff (issue #256).
- [Final PR refreshes](git/INTEGRATION.md#final-pr-refreshes) use
  [pr_turn.py](git/pr_turn.py) to coordinate competing CI refreshes across
  linked worktrees for the same destination (December 2026 queue audit).
- [Validation input comparison](testing/check_validation_inputs.py) checks a frozen Maven run against an exact PR merge and compiled candidate before [manual evidence reuse](testing/README.md#checking-validation-inputs) (issue #235).
- [Skill mirror sync](git/sync_skills.py) regenerates the Claude Code
  `.claude/skills/` copy from canonical `.agents/skills/`; `--check` reports drift
  without writing (2026-11-03, single-source agent guidance).
- [Checked commit preparation](testing/checked_commit.py) validates an exact message, intended staged paths, and final coauthors before ordinary Git commit. Inputs and limits are in the [contributor policy](../docs/guide/contributing/documentation-policy.md#ai-assisted-commits). Origin: issue #230.

- [Time Attack design captures](../src/test/java/com/openggf/tools/TimeAttackDesignCaptureTool.java): source-file launcher for real bundled-menu, lobby and crowded Room details pictures in an owned loopback namespace; inputs and class-loader separation are documented in the tool. Set `SHORTCUT_CAPTURE_ONLY=1` for Tab-details checks (2026-10-28/29 menu hill climb); the `tb*` states add F1/R3 details pages, long values and scripted-pad hints (2026-10-29).
- [Act Practice design captures](../src/test/java/com/openggf/tools/ActPracticeDesignCaptureTool.java): source-file launcher for the example's real menu (choice, controller hints, induced result states, in-run timer) loaded as the development mod; `PRACTICE_PRE_ESC=1` with an empty owned ROM directory pictures the no-games page (2026-10-29).

- [Transport HUD design captures](../src/main/java/com/openggf/tools/TransportHudDesignCaptureTool.java): display-free 3x pictures over a supplied S1/S2/S3K ROM at 320/400 widths, including concurrent rewind/recording, playback verification warnings and long counters (2026-10-27 menu design review round 4).

- [Stock parity report](parity/README.md): derive declared-obligation
  counts and evidence gaps, and compare unchanged contracts across reports.
  The partial catalogue includes a generated original-ROM dispatch census and
  a queued native producer for three existing replay gates. Original dispatch
  entries remain unresolved semantic placeholders
  (2026-10-29 quantitative parity task).

- [Project source atlas](project_atlas/README.md): regenerate the
  persisted component/class map, historical file-presence slider and Git
  activity/milestone views from a pinned ref (2026-10-27 project atlas task).

- [TAS evidence reports](tas_audit/README.md) preserve the original publication census and render reviewed binary scenario verdicts; the [Gens SOZ observer](gens/README.md) records read-only input-owner, completed-player and collision-response boundaries (2026-10-26 TAS audit).

- [Cartridge movie diagnostic](bizhawk/README.md#movie-endpoint-diagnostic)
  checks an input stream from power-on and can sample native movement for
  both player slots. [Compare dropped rings](bizhawk/README.md#compare-every-dropped-ring-by-slot)
  in S1, S2, lock-on and S3K by slot and input using the
  [comparison script](bizhawk/compare_ring_slots.py), physical capture
  and per-visit replay files. [Compare player samples](bizhawk/compare_movie_motion.py)
  with ordinary V5 records using the BK2, completed log and movement CSV.
  Both tools originated in the December 2026 gameplay audit.

- [S3K ring comparison](bizhawk/README.md#compare-the-14-standalone-s3k-gameplay-recordings)
  pairs [standalone observations](traces/SpillSampleAudit.java) with the
  native movie using [an offline check](bizhawk/compare_spill_motion.py).
  It distinguishes loss position, slot allocation, bounce timing and
  actor movement. Originated in the December 2026 release audit.

- [Player snapshot writer](traces/PlayerSnapshotAudit.java) and
  [reader](traces/compare_player_snapshots.py) check both actors before
  report formatting, reject inconsistent repeats and compare movement
  digests. [The support reader](traces/player_support_positions.py)
  checks the object and collision piece under each player against
  same-row native positions. Its `--slot-history` mode follows each player's
  last contact across a dismount or level load, even while airborne.
  The [S3K random seed reader](traces/s3k_random_samples.py)
  compares adjacent observed seeds and locates capsule animals by slot,
  subtype and position. With `--draws` it also checks the live calls
  between adjacent samples against each seed. See the [December 2026 beta check](../docs/architecture/audits/2026-12-16-develop-beta-fixes.md#reproducing-the-player-observations)
  for the disposable checkout, call sites and independent starts.

- [CD stage observer](traces/TestCdLocalDynamicAudit.java) and
  [CSV comparison](traces/compare_cd_actors.py) check the player, rides,
  slots and nearby objects during ordinary playback and after rewind.
  The observer can run ahead, discard those updates and resume with
  forced rebuilding or normal object reuse. Both tools use local media. See the [CD audit procedure](../docs/architecture/audits/2026-12-16-develop-beta-fixes.md#reproducing-the-cd-observations).

- [Group rewind checks](../docs/architecture/audits/2026-12-16-develop-beta-fixes.md#repeating-the-group-rewind-check)
  compare the [test inventory](traces/TestRewindGraphInventory.java),
  [restored slots in the suite](traces/ObservedRestore.java) and
  [destructive restores during replay](traces/TrialGraph.java).
  The [reader](traces/compare_rewind_graphs.py) distinguishes a missing
  test from a lost object. Use disposable checkouts.

- [Flying Battery controller trials](traces/TestFbzPadBranches.java)
  replay a common prefix of a wide team movie, then try small changes
  to the first player's inputs. See the [restore control and example](../docs/architecture/audits/2026-12-16-develop-beta-fixes.md#trying-a-route-change-on-flying-battery).

- [Live rewind key test](traces/TestHeldRewind.java) drives ordinary play,
  holds the configured key and replays the controls after release. It reports
  player, camera and contact differences separately. Use local game media
  and a disposable checkout. See the [December 2026 procedure](../docs/architecture/audits/2026-12-16-develop-beta-fixes.md#testing-the-rewind-key).

- [S3K slot windows](bizhawk/S3kSlotWindow.cs) read the object table,
  contact list and shared seed at selected inputs of a power-on BK2.
  See the [recording procedure](bizhawk/README.md#inspecting-s3k-object-slots).

- [Movement sample audit](traces/MovementSampleAudit.java) counts complete,
  partial and differing movement rows per actor from live `FrameComparison`
  results. See the [December 2026 audit](../docs/architecture/audits/2026-12-15-develop-release-readiness.md#reproduce-the-movement-counts)
  for call sites, actor prefixes and controls. Use in a disposable checkout.

- [Stock native-clock diagnostic reader](tracechaser/bizhawk-headless/README.md#stock-native-clock-diagnostic-adapter): preserves reviewed stock-core identity/access checks and raw scalar copying with explicit inputs; dormant, with no recorder/gameplay/readiness wiring or qualified phase origin (2026-10-17 S3K ending timing investigation).

- [ColdCampaign pool journal](../src/test/java/com/openggf/tools/ColdCampaignPoolJournal.java): opt-in **maintained-driver-call protocol**, with no installed campaign instrumentation. The tested R30 typed extension adds all Animal/EggRobo phase transitions and last actual removal snapshots to bounded raw SST ownership, explicit input/restore keys and sample/write passivity checks; source-epoch absence and motion-only limits stay explicit. The [existing plan](../docs/architecture/plans/2026-10-13-s3k-playable-completion.md#r30r34-matched-typed-pool-evidence-and-preservation--2026-10-17) records both803/781c arms, post-footer qualification and reversible markers (R32–R34).

- [S3K controller route observer](bizhawk/README.md#fixed-controller-movement-from-a-declared-start) compares both players from the Mushroom Hill, Sandopolis and Death Egg level starts or a positioned Carnival Night approach, including every movement fraction and speed.

- [S2 fixed-tail pressure diagnostic](bizhawk/README.md#s2-fixed-tail-pressure-diagnostic): original-ROM headless instruction/RAM observations with declared last-slot/two-parent setup, empty/live/reinstalled fixed targets and physical retirement; comparison-only, finite coverage (2026-10-24 Sideways ownership research).
- [Stageplay capture](../src/main/java/com/openggf/tools/StageplayCaptureTool.java): render a saved `.stageplay` scene with supplied ROMs to synchronized lossless MKV; see [render](../docs/guide/creating/stageplay-authoring.md#render). [Stageplay HUD pictures](../src/test/java/com/openggf/editor/project/TestStageplayHudPictures.java) use explicit `-Dopenggf.stageplay.hudPictures=true`, surfaceless EGL and an absolute S2 REV01 ROM path, writing `target/stageplay-hud/` for visual review; desktop has its equivalent `TestStageplayChromePictures` in OpenGGF Editor. The guide screenshots in `docs/guide/creating/images/stageplay/` are 256-colour palette PNGs reduced from these pictures (plus `TestStageplayRouteOverlayPictures`); refresh them from the same tests when the UI changes. Origin: 2026-10-21 Stageplay delivery.
- [Special stage displays](special-stage-looks/look.sh) films recorded Sonic 2, Blue Spheres and Sonic CD stages, with the original beside the new picture. `film --scd-stage N` can also play any of CD’s eight stages from the disc. Use `tour` to start near a particular bumper or spring and steer towards it. The tool takes stills, records state checksums and times the draws. Use `check s2`, `check s3k` or `check scd`. The last also measures the CD camera and picture delays. Needs one compile of the worktree and the corresponding ROM or disc. See [examples](../docs/architecture/designs/2026-12-30-special-stage-looks.md#try-it). From issues #1718 and #1926.
- [Stageplay authoring CLI](stageplay/stageplay.py): compiles and losslessly decompiles shot-local screenplays, discovers supplied-ROM resources, samples/validates scenes and renders offline. [Command reference](../docs/guide/creating/stageplay-authoring.md); skill `stageplay-authoring`. Origin: 2026-10-21 directing extension.
- [Competition checkpoint probe](stageplay/CompetitionCheckpointProbe.java) delegates the existing Stageplay route planner and reads the captured/live object-ID counter around restore. Inputs are a frozen route, a goal programme and the verified S2 ROM. It never writes state or weakens replay equality; a matching immediate counter does not prove deterministic subsequent object reconstruction. Run with Java25 and the engine classpath, `-Dmse=off -Dopenggf.headless.gl=surfaceless-egl`, with DISPLAY/WAYLAND unset. Origin: lane P EHZ human-P2 checkpoint frontier, 2026-11-08.
- [Competition field pixel diagnostics](../src/test/java/com/openggf/game/sonic2/competition/view/TestSonic2CompetitionFieldPixels.java): the native sixteen-row ROM oracle retains its already captured PNG and batching mode only on mismatch. Select `TestSonic2CompetitionFieldPixels` through the Maven queue with `-Dmse=off -Dopenggf.headless.gl=surfaceless-egl`, displays unset and the verified S2 ROM. Artifacts use the configured diagnostics root under `competition-field-pixels/`; a passing rerun does not explain an earlier failure. Origin: 2026-11-09 competition projection investigation.
- [S2 native competition goals](bizhawk/README.md#s2-competition-goal-observations) binds cold host/movie identity to read-only slot visibility, resident non-flat AniPLC cells, results ledgers and special-stage observations. Native lag ends comparison, not goal observation. Origin: lane P final evidence gate, 2026-11-08.
- [Stageplay route helper](../src/main/java/com/openggf/tools/StageplayRouteTool.java): bounded shot-entry native-input search with cold LIVE qualification, or visual object floor/headroom paths; same cancellable logic worker and content-bound result in both editors. Inputs are canonical scenes and supplied ROMs; see [route limits](../docs/guide/creating/stageplay-authoring.md#route-helper). Origin: 2026-10-22 complete-cast task.

- [Seven-Chaos gateway diagnostic](../src/main/java/com/openggf/tools/S3kSevenChaosGatewayCaptureTool.java): repeats the declared Tails/LRZ2 ring→sanctuary→sphere-stage→results→return scenario with verified ROM identity, fixed Limited/RAW_RGB, event/state CSVs and original PNGs; `--rom` and `--out-dir` require absolute paths, Linux uses surfaceless EGL with no display. This preserves the 2026-10-17 native RGB investigation; it is not a cold-route certificate.

- [Exact FrameComparison diff](traces/compare_frame_comparisons.py): compare explicit plain/gzip row dumps using ERROR tuples keyed by row, field, expected, actual and verification group; reports coverage gaps and first-addition snapshots without expanding grouped spans. Analysis only; it does not approve parity or attribute a cause (2026-11-04 camera/carried-state attribution).
- [Trace SST occupancy probe](../src/test/java/com/openggf/tests/trace/SlotOccupancyProbe.java): optional comparison-only `OGGF_SLOT_PROBE=1` diagnostics over existing V5 slot dumps; `OGGF_SLOT_PROBE_FULL=1` prints physical owner/phase labels, fails closed on duplicate SST owners, and writes only below `target/` (2026-10-14 AIZ retained results/title audit). Labels alone do not certify native code parity.
- [Editor HUD pictures](../src/test/java/com/openggf/editor/project/TestEditorHudPictures.java): drive the controller-first editor HUD with a synthetic gamepad over ROM-backed frames at 1600x900 with `-Dtest=TestEditorHudPictures -Dopenggf.editor.hudPictures=true -Dopenggf.headless.gl=surfaceless-egl -Dsonic2.rom.path=<absolute S2 REV01 ROM>` through the Maven queue; it asserts hotbar, stroke-undo, library, wheel and hierarchy behaviour and writes `target/editor-hud/`; review `world.png`, `block.png` and `chunk.png` there before copying them to `docs/guide/creating/images/level-editor/`.

- [68000 frame-time closure](timing/m68k-closure/frame_closure.py): decodes native per-frame execution histograms from the original ROM bytes and checks fail-closed (PASS/FAIL/INCOMPLETE/ERROR exit codes) whether instruction cycles plus pinned Genesis Plus GX 051d430d stall rules close the exact frame period; Z80-bus, FIFO and VInt endpoint terms require observer counters, so it stays INCOMPLETE without them (2026-10-16 S3K ending Kos CPU-budget research); `refine.py` proves operand/branch widths from ROM semantics and `interrupt_phase.py` derives the 50–59-cycle GPGX acceptance cost per VInt (2026-10-17 kos46 v3 patch); [usage and limits](timing/m68k-closure/README.md).
- [Native constructor reset prefix](tracechaser/bizhawk-headless/native/gpgx-audio-observer/README.md#constructor-reset-prefix-diagnostic-0006): source-locked passive reset/vector/clock and ordered first-fetch/retirement observations through the first S3K VDP status read, with matched neutral observer-on/off checkpoint controls (2026-10-21); diagnostic comparison only.
- [Native stall ABI v2 ledger checker](timing/native-ledger/ledger_closure.py): validates a TraceChaser `--m68k-ledger-window` recording fail-closed (PASS/FAIL/INCOMPLETE/ERROR), proving exact per-interval master-clock conservation and per-PC GPGX 051d430d cost admissibility (exact, branch-mix or operand-bounded, never a solved path), with named negative controls; `DeclaredIngressStateProducerV1.cs` is the consumer-side probe that produces its declared-setup ingress (2026-10-17 S3K ending Kos CPU-budget research); [usage and limits](timing/native-ledger/README.md).
- [S3K instruction-cost ledgers](timing/s3k-instruction-ledgers/README.md): fail-closed ROM micro-execution models that price the instruction time of the VInt/H-int handlers, Kos and Nemesis queues, LevelLoop skeleton, sprite renderer, background deformation and palette fades from engine-owner inputs, checked against native per-PC histograms; diagnostics only, never runtime or readiness input (2026-10-16/17 kos46 rounds R6–R17); [layout, tests and limits](timing/s3k-instruction-ledgers/README.md).
- [Cold-entry semantic control](timing/s3k-instruction-ledgers/mini68k/cold_entry.py): independently derives the original-ROM reset/prefix; default38-record pre-device control or explicit41-record first VDP status retirement with source-derived first-frame/FIFO/open-bus semantics; qualified703 native output is comparison-only, with pure continuations and no runtime/readiness authority ([inputs and limits](timing/s3k-instruction-ledgers/README.md#cold-entry-semantic-control), 2026-10-21).

- [S2 load CPU costs](timing/s2_load_costs.py): micro-executes original REV01 Kosinski streams, ring expansion/sorting and initial BG drawing for EHZ/CPZ/ARZ; reports partial CPU costs with unresolved interrupt/FIFO/device terms, never elapsed gameplay timing (2026-10-22 S2 chain-pacing research, `44c1d674004c`).
- [S2 track CPU costs](timing/s2_track_costs.py): executes four persistent original-ROM SSTrack_Draw slices, recording ordered VDP/PNT writes and restore/forward state against an independent raw-PNT reader; CPU component evidence only, without DMA/FIFO/device or complete-frame timing authority (2026-10-22 S2 chain-pacing research, `44c1d674004c`).
- [S3K load-time fingerprint inversion](timing/s3k-instruction-ledgers/kos/invert_fingerprints.py): resolves `s3k-fast-v1.json`/`s3k-v1.json` Kos submission fingerprints to ROM Kosinski descriptors, including KosM module children (184 of 184 at `00f8ab78a`) (2026-10-16 kos46 R7); [usage](timing/s3k-instruction-ledgers/README.md#kos).
- [S3K interrupt comparison](traces/check_s3k_interrupts.py) matches native and installed movie windows, checks physics identity and lists every partial pass and module hold with its return PC and row hash. See the [December 2026 validation](../docs/architecture/validation/trace/2026-12-14-five-game-trace-validation.md#sonic-3--knuckles).
- [Single-module KosM identity lookup](traces/identify_kosm_fingerprint.py): resolves opaque module-queue hashes using reference assets that uniquely match the original ROM, at most 17 candidate compressed ends by default, and 2,048 native tile destinations. Descriptor identity does not prove a production submission or authorize readiness. Origin: the missing DEZ entry batch behind the SSZ-labeled C4 abort (2026-11-04). Usage: `python3 tools/traces/identify_kosm_fingerprint.py --rom <original-s3k-rom> --assets docs/skdisasm --fingerprint <sha256> --output <lookup.json>`; repeat `--fingerprint` for additional hashes.

- [Native Mutator stage probe](../src/main/java/com/openggf/tools/MutatorStageProbeTool.java): bounded registered-mod interactive native clocks, input admission and offline PCM for all three special stages and S3K bonus stages (2026-10-08 Mutator Lab expansion); [setup and limits](media/README.md#native-mutator-stage-observations).
- [Owned Engine window capture](media/engine_window_capture.py): bounded X11 desktop video, Pulse monitor PCM and input-only JSON actions with isolated config, exact PID/title/visibility checks and owned cleanup (2026-10-07 Mutator Lab). See the [capture recipe](media/README.md).
- [Capture evidence checks](media/compare_capture_evidence.py) compare a diagnostic with the production output or pair native and engine PNGs by observed clock for [human review](media/README.md#capture-evidence-checks). Derived from the AIZ2 ending investigation.
- [Disassembly citation checker](disasm/disasm_citations.py): `check` verifies
  `file.asm:N-M` citations in code, tests and docs against the pinned (or `--rev checkout`/any)
  disassembly revision, using the label named beside each citation; `remap` carries citations
  through a disassembly diff when a pin moves; `repair [paths] --write` recovers stale labelled
  citations from local history, refusing ranges that touch edited lines. The pre-commit
  `check-staged` guard rejects per-file increases in stale/out-of-range index citations.
  Origin: citation audit, 2026-10-09; evidence in the
  [audit](../docs/architecture/audits/2026-10-09-disassembly-line-citations.md).

- [Eggman's Sky voice generator](audio/eggmans_sky_voice.py) synthesizes
  original directed Alice announcements through OpenRouter, preserves raw takes outside
  Git, verifies literal words after the approved metallic/vocoder/DAC processing, and
  derives manifest entries and queue leases from the final PCM (2026-10-08).
- [Typing of the Hedgehog voice generator](audio/typing_hedgehog_voice.py) generalises
  it to a multi-speaker cast with per-speaker voices and presets, receipted auditions, approved-recipe
  pins, taunt-tagged lines and a generated `VoiceLine` enum (2026-10-09).

- [Creator kit builder](modding/build_creator_kit.py) exports matching
  engine/SDK/API-doc/testkit artifacts, pinned portable examples and launchers;
  [catalog probe](../src/main/java/com/openggf/tools/modsdk/CreatorCatalogProbe.java)
  measures production discovery, validation and registration at explicit bounded
  catalog/asset shapes. Origin: mod framework readiness, 2026-10-07; see
  [probe limits and acceptance](../docs/modding/tools/scalability.md).

- [Copy a Creator Kit example](modding/copy_example.py) reads the unpacked
  kit's inventory and copies one project to a fresh working directory with
  its licence. It checks the exported file hashes and leaves out personal
  settings and previous builds. See [Discover examples](../docs/modding/guides/discover-examples.md).

- [Mod API consumption audit](modding/ModApiConsumptionAudit.java) compares the
  matching creator kit and signature pin, then lists pinned members rejected by
  the strict creator contract. The header gives the JDK 25 commands. Review
  each exclusion before a freeze. Success means the scan completed with a
  matching pin. Originated in the [December 2026 release audit](../docs/architecture/audits/2026-12-15-develop-release-readiness.md).

- [Sitar Hero S2 native reference](../src/test/java/com/openggf/mods/code/SitarHeroS2NativeProgram.java) (test scope): independently interprets supplied S2 ROM control flow, saved duration/frequency and service cadence; `TestSitarHeroS2SongCatalogue` compares complete requested attack streams and natural ends (2026-10-07 full-song catalogue).

- [Sitar Hero S3K song probe](../src/main/java/com/openggf/tools/SitarHeroS3kSongProbe.java): executes both locked-on ROM music tables through the production S3K driver and reports complete jump candidates, tempo boundaries, real channel/sample attacks and natural stops; input is an absolute ROM path and optional hex music IDs (2026-10-07 full song catalogue).

- [Sonic 1 startup instruction audit](audio/s1_startup_instruction_audit.py): verifies supplied REV01 ROM checksum, RAM-clear and SEGA CPU-wait instruction components; reports INCOMPLETE rather than treating instruction cycles or PCM exhaustion as presentation-time authority (2026-10-22 audio evidence); [cause and limits](../docs/architecture/validation/audio/2026-10-22-s1-s2-native-audio-evidence.md#s1-startup-causal-slice-instruction-work-is-not-presentation-time).

- The [Sonic 2 extra-life probe](audio/README.md#sonic-2-extra-life-and-effect-requests)
  replays accepted sound requests from a power-on run. It compares ordered
  chip writes across the song load, spin dash, jingle and restore. The
  [controls](audio/probes/s2-one-up/test_check.py) run without a cartridge.

- [Sonic 1 song-form survey](audio/s1_song_forms.py): independently
  walks a supplied REV01 ROM's SMPS calls, counted loops, native tempo/divider
  changes and track stops to report complete forms and natural endings. Origin:
  Sitar Hero full-song catalogue, 2026-10-07; command and limits are in the
  [catalogue evidence](../docs/architecture/designs/2026-10-07-sitar-hero-s1-song-catalogue.md).

- `GameplayAllocationTool`: ordinary BK2-driven loop/render bytes per frame, excluding PNG/readback and CSV allocation. Use `--rom <absolute-path> --input <bk2> --zone <numeric-id> --act <one-based> --out-dir target/alloc`; optional `--frames 6000 --warmup 600 --width 400 --main sonic --sidekick tails --rewind true --jfr true`. `--sidekick none` selects solo play; the console reports the live roster count. Loop allocation includes input-row decoding. Compare route state before interpreting allocation deltas; JFR includes other threads, whereas reported counters measure the gameplay thread. Keep raw diagnostics temporary.
- [Public gameplay state projection](../src/main/java/com/openggf/tools/GameplayStateProjectionTool.java): `--profile s3k-ssz1-paired-800 --rom <absolute-original-ROM> --input <BK2-or-input-log> --frames <1..20000, no longer than movie> --out-dir <new-directory>` streams 115 public fields at PRE_STEP/POST_STEP/POST_DRAW through ordinary cold SSZ zone10/act0, native800 Sonic+Tails/off, titlefalse; P2 must be neutral and debug input absent. Uses normal rendering without pixel readback, copied ring snapshots and invocation-local Java reference labels (not native addresses); shared ring accessors do not identify a collector. Output is bounded to 128 MiB/64 KiB per CSV row/1024 bindings, refuses existing directories and removes owned partial products on error. Keep observations temporary; no restore/import, native correctness or other-profile coverage. Origin: WidePaired R5 recurring public projection, `dd77b57c2483`, 2026-10-21.

- [Sprite sheet dump](../src/main/java/com/openggf/tools/modsdk/SpriteSheetDump.java) (`ggfmod sprites`): renders every mapping frame of a ROM sprite (art, mappings, optional DPLC, palettes) or a playable character (`char=sonic`, with its animation scripts) into one numbered PNG grid; `char=sonic heads=true first=0 count=32 scale=150` adds production Big Head stock/head/body/composite review panels and explicit pose classifications, for choosing frames without booting a level (2026-10-05 Slay the Robotnik; a ggfmod subcommand since 2026-10-06).
- [Promo compositor](media/promo_kit.py): beat-grid promo edits from lossless PNG clips and WAV beds/stems: slanted splits, pop-in grids, title-card headers, banded wipe/iris/push/whip/slash/shutter transitions, kinetic type, counters, beat/section detection, pacing checks, contact sheets and an ffmpeg render; `promo_kit.py demo DIR` needs no ROM. Used by the [promo-direction](../.agents/skills/promo-direction/SKILL.md) skill. Origin: distilled from the Slay the Robotnik promo, 2026-10-21.
- [Example mod capture](../src/test/java/com/openggf/mods/code/ExampleModCapture.java) (test scope) with [ExampleModHarness](../src/test/java/com/openggf/mods/code/ExampleModHarness.java): builds any `examples/` mod with a startup scene from source and records its scene headless with GL to PNGs, an MP4 (ffmpeg) and a WAV of its music and sound effects, from an input script whose `jump=` steps use the scene's `DebuggableScene` entry (2026-10-05 Slay the Robotnik capture, generalised 2026-10-06 for the example's highlight reel); `--keep-from`/`--frames`/`--input-csv`/`--input-out`/`--stem` keep a numbered per-tick range of a longer run, replay recorded controller input (`frame,held,pressed`, pad bit order, A = 64) with the scene's own autopilot off, and pin the mix to effects or music alone (2026-12-02 Flappy Tails one-button captures).
- [Mutator gameplay observation](../src/main/java/com/openggf/tools/MutatorGameplayCaptureTool.java): runs the production input-only capture loop and adds admitted policies, head scale, live/slotless spill objects and badnik observations to CSV. Uses the ordinary capture CLI and requires `-Dopenggf.headless.gl=surfaceless-egl`; no display fallback. Origin: gameplay-first Mutator Lab promo, 2026-10-10.
- [Master title sprites](media/title_logo_atlas.py) converts the [animated README logo](../docs/assets/brand/openggf-logo-animated.svg) into smooth header layers and pixel-art screensaver sprites. Run `python3 tools/media/title_logo_atlas.py` from the root with Pillow and `rsvg-convert` to refresh it. The engine loads both PNGs directly. Capture the first frame with `-Dopenggf.capture.scenePrefix=70-hub-screensaver` in the tool below. Added for the December 2026 hub animation.
- [Master title capture](../src/main/java/com/openggf/tools/MasterTitleCaptureTool.java): renders the hub, Game Setup, Settings, Advanced, help and quit pages in a hidden GLFW window (or display-free EGL with `-Dopenggf.headless.gl=surfaceless-egl`) with scripted `InputHandler` key events (never desktop input) and writes one PNG per scene. Arguments: output directory, optional viewport width (default 320) and scale (default 3), and an optional paused-frame PNG (any `GameplayCaptureTool` frame) that adds the suspended-game scenes (paused card, End game, prompt before another Start, Quit, Resume transition, paused Game Setup and Settings, and start/mid/end freeze-to-card and resume zoom frames); restart scenes (unchanged restart-only row, restart-pending hub and Settings), crowded profiles, missing-ROM location and focused Save changes actions always render; run from a directory whose ROM images supply the title logos, with `-XstartOnFirstThread` on macOS. Origin: master title redesign, 2026-10-12; paused scenes from the hold-Escape suspend, 2026-10-14.
- [Dormant bake timing probe](../src/test/java/com/openggf/level/objects/DormantBakeTimingProbe.java): `python3 tools/testing/maven_queue.py -Dmse=off -Dtest=DormantBakeTimingProbe test` prints the NATIVE widescreen dormant-pose bake cost on S1 GHZ1, S2 EHZ1 and S3K AIZ1 at 32:9 (poses, looped poses, kept frames, copy updates, slices; total and worst-slice wall clock, median/max of 7 after 2 warm-ups). Needs the three ROMs; excluded from default runs. Origin: 2026-11-26 animated phantoms, bake placement decision D18.
- [Aspect switch probe](../src/main/java/com/openggf/tools/AspectSwitchProbeTool.java): `AspectSwitchProbeTool <game> <zone> <act> <out-dir> <native|switch|stale>` renders a level after a mid-level 4:3 to 16:9 change through Engine's display-width refresh hooks (`switch`), at a native 16:9 start (`native`), or with only the camera refreshed (`stale`, a negative control); compare each with `native.png`. One mode per JVM, `-XstartOnFirstThread` on macOS. Origin: in-flight settings for suspended games, 2026-10-15.
- [Menu design capture](../src/main/java/com/openggf/tools/MenuDesignCaptureTool.java): renders the menus `MasterTitleCaptureTool` does not reach (recordings, trace replays, Mod manager and trust page, details, text editor, Files/Capture/Advanced settings, the sidekick and extra save-screen team editors, legal disclaimer, native-mod notice, content import, the hub's game support notice) to one PNG per scene with scripted `InputHandler` events. Arguments: output directory, optional viewport width (320), scale (3) and a mods directory whose jars are copied to a temporary root (the caller's mod state is never written). Display-free with `-Dopenggf.headless.gl=surfaceless-egl`; run from a directory with ROMs and the trace catalog. Origin: 2026-10-27 menu design review ([audit](../docs/architecture/audits/2026-10-27-menu-design-review.md)).
- [Overlay design capture](../src/test/java/com/openggf/tools/OverlayDesignCaptureTool.java) (test scope, run with the test classpath `target/test-classes:target/classes:<deps>` because it reaches the editor, trace HUD and Stageplay runtime): renders in-session overlays over production S2 EHZ1 through their drawing owners, with declared diagnostic/recording samples. Arguments: absolute S2 ROM, new output directory, width (320 or 400), scale (3), optional packaged Mutator Lab jar for prepared-world configuration scenes. Requires display-free surfaceless EGL, unset DISPLAY/WAYLAND_DISPLAY and NullAudioBackend; writes PNGs and a gameplay state row. Origin: 2026-10-27 menu design review round 3.
- [Shader picker design capture](../src/main/java/com/openggf/tools/DisplayShaderPickerDesignCaptureTool.java): scans an owned temporary shader library under target/ and renders folder focus, active presets, scrolling, nested breadcrumbs, empty/filter and download states over production S2 EHZ1. Arguments: absolute S2 ROM, new output directory, width (320 or 400), scale (3). Requires display-free surfaceless EGL and NullAudioBackend; never activates or downloads shaders. Origin: 2026-10-27 menu design review round 4.
- [Mutator menu design capture](../src/main/java/com/openggf/tools/MutatorMenuDesignCaptureTool.java): captures prepared example-mutator home/help (including the inherited native title), scrolled catalogue, sliders, grouped checkboxes, unavailable rows and pending-restart states at the supported display widths (320, 352, 400, 528 and 800) through production menu input and drawing. Arguments: S2 ROM, new output directory, width, scale, packaged example-mutators jar; requires surfaceless EGL, unset display variables and an owned save root. Origin: 2026-10-27 menu design review round 4.
- [Menu audio probe](../src/main/java/com/openggf/tools/MenuAudioProbeTool.java): `MenuAudioProbeTool [width=320] [hub|settings|launch]` measures native menu update, audio, draw and finish costs plus real speaker underruns during sequential cues and the 14-frame launch flash (without game bootstrap), separating 120 warm-up frames from 240 measured frames. Uses the capture classpath, an owned hidden window, and `-XstartOnFirstThread` on macOS; requires physical speaker output and nonzero cue PCM. Origin: menu breakup follow-up to `2596fbc40`, 2026-10-12.

- [Packaged MGZ arena witness](../src/test/java/com/openggf/tools/TestWestMgzBossNativeArena.java) (test scope): opt-in `secondstrike.mgz.packaged.arena=true` replays the immutable 53676 artifact pair and genuine creator economics through native Knuckles hit/glide recovery. Requires exact engine/SDK/mod properties, the original ROM and a fresh absolute `OPENGGF_M4_CAPTURE_ROOT`; ordinary Maven discovery skips it, and enabling it with current `target/classes` deliberately fails its artifact authority checks. Origin: Second Strike M4, 2026-10-16; [source and coverage limits](../docs/architecture/plans/2026-10-15-second-strike-campaign-expansion.md#compact-checkpoint).
- [Level layout dump](../src/main/java/com/openggf/tools/LevelLayoutDumpTool.java): reads real ring/object placements and the resolved start position for planning controller routes. Arguments: game, original ROM, zone, one-based act, new output directory; requires the same display-free backend. Origin: Mutator Lab enemy-chain/ring-recovery shots, 2026-10-10. Inspect actual loaded identity; a requested zone alias alone is not proof.
- [Sprite Tile reuse probe](../src/main/java/com/openggf/tools/SpriteTileReuseProbe.java): `--verify-only` checks seven fresh-frame scenes using an owned headless graphics host; paired CPU/allocation timing requires the pinned historical hint experiment and isolated admission. Current production explicitly refuses that timing comparison (2026-10-22 sprite-Tile task; [protocol and limits](../docs/architecture/audits/performance/2026-10-22-sprite-tile-reuse.md)).

- [FBZ boundary comparator](bizhawk/compare_fbz_boundary_fixture.py) supports `--sprite-publication` to compare the complete native CPU sprite table with the following consecutive frame’s VDP table; duplicate samples and gaps are explicit. The boundary exporter supplies the read-only CPU snapshots.

- [FBZ cadence pixel comparator](bizhawk/compare_fbz_cadence_pixels.py) pairs native VRAM/SAT/CRAM pixels with reconstructable actual-GPU source masks, retaining occlusions and unmatched source pixels; requires Pillow.

- `FbzVisualCaptureTool` also records actual tilemap GPU uniforms and hash-bound descriptor, lookup and atlas readbacks, so camera-state acceptance can be separated from shader sampling defects. See [FBZ GPU sampling evidence](../docs/architecture/research/s3k-zones/fbz-validation.md#gpu-sampling-and-retained-background-history-2026-09-14).

- [Movie checkpoint exporter](bizhawk/capture_movie_checkpoints.lua) and [trace checkpoint pixel comparator](bizhawk/compare_trace_checkpoint_pixels.py) capture native PNG/VDP checkpoints (with a reusable zone-entry state) and compare them with a full-run trace capture in 3-bit colour, skipping lag rows (2026-09-17 SOZ pixel checkpoints).

- [SOZ pushable-rock probe](bizhawk/capture_soz_pushable_rock.lua) finishes the native entry jump, then records the positioned push/fall/track/stop sequence with the shared host (2026-09-15 SOZ methodology v2).

- [Native reference capture](bizhawk/README.md) runs explicit zone-owned Lua exporters/plans with an isolated BizHawk 2.11 configuration, source hashes and failed-export detection. The FBZ command remains a compatibility profile (2026-09-15 SOZ methodology v2).

The following `com.openggf.tools` CLIs. Maven examples quote each `-D...` property. Runtime measurements invoke Java directly from an already-built classpath.

| Tool | Purpose | Invocation |
|------|---------|------------|
| `AgentWorkflowTool` | Preflight checklist for an object task: zone-set resolution, registry status, RomOffsetFinder commands, required guards, docs. | `mvn exec:java "-Dexec.mainClass=com.openggf.tools.AgentWorkflowTool" "-Dexec.args=object s3k MHZ 0x8A"` |
| `RomArtIntakeTool` | S3K ROM-backed art/mapping/PLC intake; wraps `RomOffsetFinder --game s3k`. Flags (caution, not a hard reject) `s3.asm`-sourced labels (Sonic 3 standalone / S3L half) — it classifies by source file, since a label search carries no ROM offset. Prefer an S&K equivalent; if an object has none, the S3-half reference is legitimate (rare; verify). Recommends StandaloneArtEntry vs LevelArtEntry and `Sonic3kConstants` / `Sonic3kPlcArtRegistry` hints. Processes multiple labels. | `mvn exec:java "-Dexec.mainClass=com.openggf.tools.RomArtIntakeTool" "-Dexec.args=ArtNem_AIZSwingVine Map_AIZSwingVine"` |
| `ObjectScaffoldTool` | Guard-friendly object/badnik skeleton + JUnit5 test shell (no `getInstance()`, no ctor `services()`, no `addDynamicObject`/`setDestroyed`; center-coord note). `--game s3k --badnik` emits the `...sonic3k.objects.badniks` package extending `AbstractS3kBadnikInstance`. | `mvn exec:java "-Dexec.mainClass=com.openggf.tools.ObjectScaffoldTool" "-Dexec.args=--game s3k --class MhzFooObjectInstance --id 0x8A --badnik"` |
| `TraceWindowAuditTool` | Recounts comparison windows from V5 recordings and checks every full and standalone attempt in a fleet summary, including bonus departures. | [Run the fleet audit](../docs/guide/contributing/trace-replay.md#verifying-the-installed-fleet) after exporting the sweep JSON. |
| `TraceTriageTool` | Reads the exact report printed by the replay, its sibling context and optional compressed aux; explains first divergence, completion and reference limits. Comparison-only. | Copy the emitted `triage:` command; start at [diagnose one replay](../docs/guide/contributing/testing.md#diagnose-one-trace-replay). |
| `ZoneSpecNormalizerTool` | Normalizes an `s3k-zone-analysis` spec into the stable 13-section layout (palette cycling vs mutation kept separate; `(not analyzed)` placeholders for gaps). | `mvn exec:java "-Dexec.mainClass=com.openggf.tools.ZoneSpecNormalizerTool" "-Dexec.args=<path-to-zone-analysis-spec.md>"` |
| `TraceBenchmarkTool` | Replays a trace headlessly with no pacing and reports per-subsystem frame-time percentiles, for comparing JVMs or catching a performance regression. Writes a JSON report. Never quote its numbers without checking the trajectory digest matched. | `mvn exec:java "-Dexec.mainClass=com.openggf.tools.TraceBenchmarkTool" "-Dexec.args=--trace aiz1 --json target/bench/temurin21-g1.json"` |
| `RouteFrameBudgetProbe` | Drives an engine-authored route `.bk2` through `GameplayCaptureSession` (real GameLoop, offscreen GL with `glFinish`) and writes one CSV row per frame: wall-clock start, wall/step/render ms, allocated KB, GC count/ms, zone/act, player/camera position and every profiler section. Launch flags reproduce a route's acceptance state (`--game`, `--width`, `--title-card`, `--intros`, `--emeralds`, `--vint-run-count`, `--setup-step`, `--input-start`). Origin: 2026-11-12 LRZ frame-budget study; launch flags 2026-11-13 all-level sweep. | `java -Dmse=off -Dopenggf.headless.gl=surfaceless-egl --enable-native-access=ALL-UNNAMED -cp "target/classes:$(cat target/cp.txt)" com.openggf.tools.RouteFrameBudgetProbe --route src/test/resources/routes/s3k/soz1-cold-sonic.bk2 --zone 8 --act 0 --main sonic --sidekick '' --intros --rewind --audio --frame-log target/soz1.csv` |
| [Level suite](performance/level_suite.py) and [report](performance/level_report.py) | Finds recurring hitches, CPU and GL upload spikes in rendered openings, trace fixtures and routes. Checks ART and native state, timing captures and Android display histories. Origin 2026-12-30 Android and iOS benchmark investigation. | [Measure and compare levels](../docs/guide/contributing/testing.md#reproducing-a-slow-frame) |
| [Sonic CD object art](../src/main/java/com/openggf/tools/CdStageArtProbe.java) | Measures object art preparation on all US disc stages. Checks sheet and tile digests after timing. Origin 2026-12-30 restart investigation. | [Compare object art](../docs/architecture/validation/performance/2026-12-30-cd-stage-art.md#repeating-the-comparison) |
| `tools/performance/level_sweep.py` | Serial frame-time, allocation, GC and hitch sweep over selected standalone traces (`TraceBenchmarkTool`) and S3K route movie (`RouteFrameBudgetProbe`): per-level statistics and route progress, over-budget frames that recur across runs, an HTML report, and [JFR attribution](performance/JfrFrameEvents.java) of spike frames, steady-state allocation/CPU and JDK 25 method traces (for example what requested a full tilemap rebuild), plus a level-by-level comparison of two sweeps. Probe JVMs run one at a time; `DRI_PRIME=1`/`mesa_glthread=false` pass through as GPU controls. Origin: 2026-11-13 all-level performance sweep. | `python3 tools/performance/level_sweep.py run --out target/perf-sweep [--only REGEX] [--repeat 3] [--jfr]`, then `summarise --out target/perf-sweep --html target/perf-sweep/report.html` and `attribute --csv X.csv --jfr X.jfr`; `compare --base OLD --new NEW --html report.html` |
| [Level transition comparison](performance/level_transitions.py) | Pairs scene changes, including same-act restarts, by case, repeat and frame. Includes neighbouring frames to catch a hitch moving into the fade. Added during the December 2026 restart investigation. | See [comparing level transitions](../docs/guide/contributing/testing.md#comparing-level-transitions). |
| [Android gameplay profile](android/gameplay_profile.py) | Refresh the install profile using [title screens and gameplay](android/GameplayProfileScenes.java) with verified games and a candidate APK. Added after the 29 December 2026 slow-tablet reports showed missing level-start and halfpipe classes. See [release steps](../android/README.md#refresh-before-a-release). | `python3 tools/android/gameplay_profile.py refresh --apk PATH` |
| [Android display intervals](performance/android_present.py) | Reads a single SurfaceView's SurfaceFlinger latency dump. Optionally aligns a game update with a frame CSV from the same launch. See the [Angel Island measurements](../docs/architecture/validation/performance/2026-12-20-android-first-sprite.md#repeating-the-display-check-on-a-phone). | `python3 tools/performance/android_present.py HISTORY [--frames CSV --update N]` |

For the Sonic CD frame-deadline baseline, run `RouteFrameBudgetProbe` with
`-Dsoniccd.disc.path=/path/to/Sonic-CD-USA.chd` and
`--game scd --zone ppz --act 0 --sidekick '' --rewind --audio --frames 960`.
Pass the [engine-authored PPZ1 opening input log](../src/test/resources/routes/scd/ppz1-opening.txt)
as `--route` and analyze CSV frames 600–959 after the first 600 warmup frames.
`--zone R11A` also selects Palmtree Panic 1 Present. Use a zero-based stage
index with zone initials or numbers. The input log follows the text format
of the 2026-11-29 frame-deadline probe kit.
| `RuntimeInputPlan` | Compile v5 controller inputs, structural loop admission and dedicated hardware readiness into a comparison-free plan for the complete runtime benchmark (2026-10-12 task). | `java -cp "$OPENGGF_RUNTIME_CLASSPATH" com.openggf.tools.RuntimeInputPlan TRACE_DIR ZONE ACT START COUNT PLAN_JSON` |
| `RuntimeEngineBenchmarkTool` | Run the normal paced Engine window/render/audio/filled-rewind workload; reports total-process CPU and presentation intervals. External process sampling supplies RSS/peak and DRM residency. Optional final CSV is qualification-only; `--load GAME ZONE ACT ROM_ROOT REPORT_JSON` measures a separate LIVE fresh load through its first gameplay presentation. | `java --enable-native-access=ALL-UNNAMED -Xmx3g -cp "$OPENGGF_RUNTIME_CLASSPATH" com.openggf.tools.RuntimeEngineBenchmarkTool PLAN_JSON ROM_ROOT REPORT_JSON MEASURE_FROM MEASURE_TO` |
| `tools/performance/sample_runtime.py` | Sample an owned runtime process outside its marked measurement window and within filled history; append steady RSS/peak and deduplicated resident GPU counters to the runtime report. | `python3 tools/performance/sample_runtime.py --pid PID --log LOG --report REPORT_JSON` |
| [Android device control](android/device.py) | Installed versions, screenshots, touch and keyboard input, memory and recorded crashes for OpenGGF on a connected phone. Refuses while the phone is locked or another app is in front. From the 0.8 beta check on a Galaxy S21 Ultra (2026-12-24). Skill: `android-device-control`. | `python3 tools/android/device.py --serial DEVICE status` |
| [Android presentation timing](android/surface_timing.py) | Check displayed frame rate and where intervals first exceeded 25 ms. Use `--input DUMP --window-ns START END` with the device's monotonic timestamps. Repeat `--input` in time order for overlapping dumps of that layer in a single launch. | `python3 tools/android/surface_timing.py --serial DEVICE --stages` |
| `BenchmarkCompareTool` | Renders a Markdown comparison from two or more benchmark reports; the first is the baseline. Pure post-processing, so it can run under any JVM. | `mvn exec:java "-Dexec.mainClass=com.openggf.tools.BenchmarkCompareTool" "-Dexec.args=--out target/bench/comparison.md target/bench/a.json target/bench/b.json"` |
| `InputLogAuthorTool` | Compiles a short controller script (`60 R; 1 D+R; repeat 3 { 1 A ; 1 - }`) into a BizHawk `Input Log.txt` or minimal `.bk2`, then re-parses it with `Bk2MovieLoader` so the file is proven loadable. Skill: `bk2-input-authoring`. | `mvn exec:java "-Dexec.mainClass=com.openggf.tools.InputLogAuthorTool" "-Dexec.args=--inline '60 R; 1 A' --out target/capture/run.txt"` |
| `GameplayMatchedStateJournal` | Comparison-only original-driver post-step/support journal and explicit-key comparator; 36 fixed scalars, 10 MiB CREATE_NEW target cap, before/after projection checks and local class dictionary. Requires an explicitly reviewed caller; none is installed. Origin: DEZ first-difference investigation, 2026-10-17. | `GameplayMatchedStateJournal baseline.bin candidate.bin original.bk2` (engine tools classpath; source/header contract governs future recording) |
| `DezFinalRouteAuthorTool` | Observes the final DEZ encounter and authors controller-only input through hands, core and escape. Declared solo Sonic boot: 200 rings, seven Super Emeralds. Optional DEZ2 input starts at ($34B0,$300), traverses its boss/real final-arena load and continues without reseeding. A fifth argument (`cold-solo`, `cold-team`, `cold-team-emeralds`) instead plays an input prefix from the real DEZ1 start without position/ring seeds. Writes input script/state CSV; no post-boot gameplay-state injection or parity claim. | `DezFinalRouteAuthorTool <ROM> <width> <output-prefix> [input [cold-solo\|cold-team\|cold-team-emeralds]]` (same Java classpath as gameplay capture) |
| `DdzIncomingRouteAuthorTool` | Replays an actual DEZ incoming movie, then authors controller-only DDZ ring collection and both boss phases. The complete native movie supplies input buttons only; no state hydration. Declared positioned or cold-team boot; complete input script and observed state CSV. | `DdzIncomingRouteAuthorTool <ROM> <width> <incoming.bk2> <reference.bk2> <output-prefix> [cold-team]` |
| `GameplayInputBranchTool` | Cold-replays one input prefix, then tries controller-only scripts from its engine-owned rewind state. Writes full-prefix BK2/scripts/state CSVs, nearby object inventory, per-input riding/standing contact owners, read-only boss routine/health/position CSVs and sampled PNGs. Preserves both controllers and input-edge history; refuses existing outputs, cross-load restores, callback-bearing fade checkpoints and pending fresh assembly. Chosen routes require fresh uninterrupted verification. Origin: LRZ2 bring-up, 2026-09-24. | `GameplayInputBranchTool <ROM> s3k lrz 1 320 sonic tails <input.bk2> <prefix> <output-dir> '30 R+A;60 R' '12 R;30 R+A;60 R'` (gameplay-capture Java classpath) |
| `SszBossInputAuthorTool` | Front-end of the shared route planner (`EncounterRouteAuthor`, since 2026-11-02). Cold-replays an SSZ input prefix, then tries controller policies from whole-registry rewind snapshots with held-input restoration. Supports GHZ/MTZ/Mecha (and LRZ1/LRZ3 bosses, `lrz1`/`lrz3`), selectable width and roster; writes complete script/BK2/state CSV and an explicit defeat/death/limit result. Refuses existing outputs and cross-load restore; selected inputs require fresh uninterrupted replay. `--boot ZONE:ACT` lets the prefix cross real loads (restores stay inside the last world); `mecha2` authors Knuckles' two-phase SSZ2 fight until `loc_7BCB0`. Origin: solo Tails S&K campaign,75c9caf16; cold LRZ→SSZ2 campaign 2026-10-15. | `SszBossInputAuthorTool [--boot 9:1] <ROM> <width> <main> <sidekick-or-none> <input.bk2> <prefix> ghz\|mtz\|mecha\|mecha2\|lrz1\|lrz3 <new-output-dir> [max-new-inputs]` (gameplay-capture Java classpath) |
| `ReferencePathInputAuthor` | Authors controller-only input along a reference run's P1 path where the reference inputs drift (RNG/V_int-phased platforms, clouds, columns). Plays the reference inputs while P1 tracks within 6 px; otherwise scores time-shifted/delayed reference inputs, reactive steer/jump policies, wait-then-jump and spin-dash variants from whole-registry snapshots by reference-path progress (hurt, ring loss and getting lost penalised), commits the best slice and repeats. Restores never cross a real load and touched giant rings count as deaths; the reference only scores positions and never seeds the world; selected inputs need a fresh uninterrupted replay. Origin: cold LRZ→HPZ→SSZ campaign (lane cold3, 2026-10-15), which carried the cold pair through SSZ1's cloud/wrap section to Mecha. Since 2026-11-02 a front-end of the shared route planner (`com.openggf.route`); writes `route.route.json` + `route.script` when solved, otherwise an unqualified `draft.script`. | `ReferencePathInputAuthor [--boot 10:1] <ROM> <width> <main> <sidekick-or-none> <prefix.bk2> <prefix-length> <reference.bk2> <ref-zone:act>[/main/sidekick] <from-index> <to-index> <new-output-dir>` (gameplay-capture Java classpath) |
| `RouteRepairTool` | Repairs a route movie with the shared route planner: keeps rows before the first editable row, then follows the route's own recorded track (`src/test/resources/routes/s3k/tracks/*.csv.gz`, header-bound to the movie's SHA-256). `--exact` / `--exact-leader` re-synchronise exactly against a `RouteTrackRecorder` track (single-row edits until every tracked player state matches again); `--checks GOALS.json` attaches a goal program. Writes `<stem>.route.json` + `.script` only after a passing cold replay. | `RouteRepairTool [--exact\|--exact-leader] [--checks <goals.json>] <ROM> 10:1 <width> <main> <sidekick-or-none> <movie.bk2> <track.csv.gz> <first-editable> <stem> <new-output-dir>` (gameplay-capture Java classpath, surfaceless EGL) |
| `RouteTrackRecorder` | Records a route movie's engine track (each player's centre, subpixels, speeds, air/roll bits and the boundary epoch per row) for exact repair. One source file that also compiles in a temporary checkout of an older engine, where routes are recorded on the revision they were authored against. | `RouteTrackRecorder <ROM> <movie.bk2> <out.csv.gz> <zone> <act0> <width> <main> <sidekick-or-none> <engine-rev>` (surfaceless EGL) |
| `RewindFidelitySweep` | Dense rewind-fidelity sweep over a controller-only route movie in the production capture harness: every STRIDE inputs it captures the whole registry, plays HORIZON inputs, restores (checking the restore reproduces the capture), replays and compares P1 rows plus every registry key. Never restores across act/level/manager/mode/pending-fade boundaries. Found the MHZ rider/cap restore gaps, the Mushmeanie shell parent and the lost act-carried shield that 45-frame spot checks missed. Origin: mhzrewind lane 2026-10-16 (`902ba8a10`); `TestMhzRewindFidelitySweep` pins the fixed MHZ1 sites. | `RewindFidelitySweep <ROM> <width> <main> <sidekick-or-none> <movie.bk2> <zone:act> <from> <to> <stride> <horizon>` (gameplay-capture Java classpath) |
| `FadeWindowRetimeTool` | Retimes a controller movie authored before 8179ccd80, when direct-level captures advanced FadeManager twice per frame. Replays from a fresh boot with the production single fade owner, measures each frozen fade window (fade active, object VInt unchanged), inserts the remaining native window frames as repeats of the last authored window input, re-measures from boot per window, and ends with one uninterrupted verification replay reporting loads, death and endpoint. Writes BK2 plus `.script` (source provenance kept). Fade-ins that run with live gameplay are never edited; a death or a route-invariant mismatch afterwards needs real re-authoring. Origin: S3K cold LRZ→HPZ→SSZ lane, 2026-10-15. | `FadeWindowRetimeTool <ROM> s3k lrz 1 320 sonic tails <old.bk2> <new.bk2> [--emeralds DDDDDDD] [--authored-fade-advances 2]` (gameplay-capture Java classpath) |
| `tools/traces/compose_route_on_movie_prefix.py` | Splices a cold engine route's controller rows onto a recorded movie's prefix (route row k becomes movie row prefix+k), so native BizHawk plays the route from the level the prefix reaches and TraceChaser can capture it. Comparison only; `--filler-before` inserts one filler row per observed native lag frame so native polls exactly the route's rows. Origin: SSZ1 native route check, `bugfix/ai-ssz1-native-routes` (2026-11-02); regenerates `traces/s3k/_movies/s3k-ssz1-cold-route-composite.bk2`. | `python3 -I tools/traces/compose_route_on_movie_prefix.py --movie src/test/resources/traces/s3k/_movies/s3k-complete-sonic-tails.bk2 --prefix-rows 396719 --route-rows 2000 --route <route.bk2> --out <composite.bk2>` |
| `tools/traces/route_native_check.py` | Native check of a cold route: composes it after a recorded entry movie, observes native lag VBlanks pass by pass and inserts one filler row per lag frame (`compose_route_on_movie_prefix.py --filler-before`), then compares both players with the route's engine track. Writes the lag facts and the verdict (`agrees` or `diverged` at a route row) as JSON. Origin: shared route planner step 6 (2026-11-02). | `python3 -I tools/traces/route_native_check.py --route-movie <exported.bk2> --engine-track <track.csv.gz> --movie src/test/resources/traces/s3k/_movies/s3k-complete-sonic-tails.bk2 --prefix-rows 396719 --trace-offset 396720 --rom <s3k.gen> --work <dir>` (`BIZHAWK_HOME` set) |
| `DezMinibossInputAuthorTool` | Front-end of the shared route planner (`EncounterRouteAuthor`, since 2026-11-02). Cold-prefix controller search for both native eight-hit DEZ1 phases. Reads the eye and native hit counter, restores held input with whole-world snapshots, and records complete script/BK2/state CSV. Includes jump release/repress policies; no position/ring/health seeds. A result requires independent uninterrupted replay. Origin: 2026-09-28 widescreen campaign. | `DezMinibossInputAuthorTool <ROM> <width> <main> <sidekick-or-none> <input.bk2> <prefix> <new-output-dir> [max-new-inputs]` (gameplay-capture Java classpath) |
| [`CoopPlaybackTool`](../src/main/java/com/openggf/tools/CoopPlaybackTool.java) | Run a shared-screen party from the act entrance. Each input row gives a repeat count and a hex [held mask](../src/main/java/com/openggf/control/CoopInputFrame.java) per seat. Negative counts rewind in live mode. Outputs `rows.csv` with control, camera, scroll and actor state plus optional one-based PNG ranges. From the shared-screen camera comparison for #1750. | `java -Dopenggf.headless.gl=surfaceless-egl --enable-native-access=ALL-UNNAMED -cp "target/classes:$(cat target/cp.txt)" com.openggf.tools.CoopPlaybackTool <media> <movie> <output> 400 PACE sonic,tails EDGE 100-159 normal 0 0` |
| `GameplayCaptureTool` | Pictures or films any gameplay section: boots a zone/act on the production path (`HeadlessGameBoot` + `GameLoop.step()`), teleports the leader, drives it from an input log or `.bk2`, and writes PNG frames, `state.csv`, and an MP4. Widths, donors and teams are flags; `--mod <jar>` applies a packaged patch mod (via `DevelopmentPatchLoader`) to film mod gameplay. Skill: `gameplay-capture`. | `mvn exec:java "-Dexec.mainClass=com.openggf.tools.GameplayCaptureTool" "-Dexec.args=--game s3k --zone fbz --act 2 --x 0x1CF0 --y 0x76C --input target/capture/run.txt --out-dir target/capture/fbz2"` |
| `LevelTileUsageLocatorTool` | Lists the 128px layout cells (foreground and background) that place given 8x8 tiles or palette-line colours, so a capture can be aimed at AniPLC destination tiles or an AnPal-cycled colour that is off screen from the level start. Origin: HPZ bring-up demo captures. | `mvn exec:java "-Dexec.mainClass=com.openggf.tools.LevelTileUsageLocatorTool" "-Dexec.args=--game s3k --zone hpz --act 2 --tiles 0x2D0-0x2DB --colors 3:1,2"` |
| `S3kLoadTimeProfileSupplement` | Appends exact native FIFO v2 (`load-time-measurement-v2`) costs for selected missing fingerprints to an existing S3K manifest without retraining it: verifies the executed BK2, frozen setup SHA-256 and recorder commit, keeps every existing row/estimator byte-for-byte, and writes a hash audit TSV. Contract: [measurement stream](../docs/architecture/designs/2026-07-29-native-load-time-measurement-stream.md#exact-fifo-v2-supplemental-authority-2026-10-15). Origin: S3K ending reunion, 2026-10-15. | `java -cp "$OPENGGF_RUNTIME_CLASSPATH" com.openggf.tools.timing.S3kLoadTimeProfileSupplement BASE.json EXECUTED.bk2 V2.jsonl INVENTORY.tsv SETUP.json SETUP_SHA256 RECORDER_COMMIT NEW.json NEW.tsv` |
| `tools/bizhawk/capture_hpz_route_reference.lua` | Native BizHawk exporter for Hidden Palace questions: records RAM (camera, players, event words, palette line 4, emerald state) and framebuffer images for plan-declared movie windows, and saves native states at planned frames so later probes load a state instead of replaying a complete-run movie. Origin: HPZ bring-up. | `python3 tools/bizhawk/capture_native_references.py ... --exporter tools/bizhawk/capture_hpz_route_reference.lua --plan plan.lua --fixture-state <state> --require-output observations.csv --require-output done.txt` |
| `tools/bizhawk/capture_ddz_route_reference.lua` | Native BizHawk exporter for Doomsday questions: records the DDZ controller/boss/body SST fields, autoscroll words (`_unkFA82..FAB8`), foreground-plane scroll and palette per frame; `plan.slots` logs every SST slot-occupancy change (load and allocation order) and `plan.boss_code` retargets the boss columns. Origin: DDZ bring-up (slot histories found the `Camera_X_pos_coarse_back` latch). | `python3 tools/bizhawk/capture_native_references.py ... --exporter tools/bizhawk/capture_ddz_route_reference.lua --plan plan.lua --fixture-state <state> --require-output observations.csv --require-output done.txt` |
| `tools/traces/aux_code_pointer_timeline.py` | Dates object code-pointer transitions in a V5 `aux_state.jsonl.gz` (`object_appeared` code pointers, `object_removed` slot releases) relative to an anchor pointer's first appearance, so player-independent boss or set-piece clockwork can be compared between native fixtures and against an engine probe. Comparison-only. Origin: round-2 solo Sonic lane, 2026-10-16 (`Obj_LRZEndBoss` takes its 14 mine hits at identical offsets from `loc_797FA` in the Tails-alone and pair fixtures). | `python3 -I tools/traces/aux_code_pointer_timeline.py <run>/hpz22/aux_state.jsonl.gz 0x797FA boss.active=0x797FA boss.defeat=0x79988 stream=0x79A70 mine.float=0x79B54` |
| `GameplayCaptureTool --native-pcm` + `tools/audio/compare_native_pcm_window.py` | Native-compatible PCM window tier. The comparator checks completion digests, row continuity and exact per-row sample counts; use `--rows` to require the intended window length (2026-10-22 gap closure). `--audio --native-pcm` with a `.bk2` `--input` opts the production presentation session into the 44.1 kHz native-compatible stage, configured from the BK2's own SyncSettings. Non-Nuked cores and PAL regions are refused. It writes `native-pcm.s16`, `native-pcm-frames.tsv` and per-frame `chip-writes.jsonl`. The comparator reads TraceChaser's `--final-pcm-window` output (pcm.s16/frames.tsv/metadata.json; TraceChaser `feaf6fb0c`) at a declared start row and reports exact equality or the first differing stereo frame. It applies no shift, tolerance or normalisation; its levels are descriptive. A capture that does not replay the native prefix is exploratory, not parity evidence. Origin: round-2 lane pcm-output, 2026-10-16. | `GameplayCaptureTool --game s3k --zone aiz --act 1 --main sonic --sidekick tails --input <movie.bk2> --input-start 577 --frames 600 --audio --native-pcm --no-video --out-dir <dir>`; `python3 -I tools/audio/compare_native_pcm_window.py --native-dir <native> --start-row 577 --engine-dir <dir>` |
| `tools/audio/native-pcm/stock_core_sin.c` | Executes a routine inside the shipped BizHawk GPGX core: it maps the unstripped `gpgx.wbx` load segments at their fixed addresses and calls the core's own musl `sin` for every 16-bit ThreeBand cutoff, on arguments formed with the core's own pi operand (its float `M_PI`). Use it as ground truth when a host-libm harness only happens to match. Origin: round-2 lane pcm-output, 2026-10-16; `TestNativeCompatiblePcmOutput` pins its dump hash. | `clang -O2 -o stock_core_sin tools/audio/native-pcm/stock_core_sin.c && ./stock_core_sin <gpgx.wbx> 0x36f00004e14 0x36f001c8a08 <out.bin>` (compiler and runtime leases per AGENTS.md) |
| `tools/audio/native-pcm/generate_vectors.sh` | Regenerates the native-compatible PCM component vectors from Genesis Plus GX's own `ym3438.c`, `blip_buf.c`, `eq.c` and `psg.c`, linked from an external BizHawk `427556b5` checkout whose files are SHA-256-verified. The self-authored driver `gpgx_pcm_vectors.c` replays the committed `strobes.csv` and `psg_writes.csv`. Origin: round-2 lane pcm-output, 2026-10-16; it regenerates the committed vectors byte for byte. | `generate_vectors.sh build <gpgx-core> <build-dir>` (compiler lease), then `generate_vectors.sh run <build-dir> src/test/resources/audio/native-compatible-pcm/v1 <out-dir>` (runtime lease) |

## Test harness helpers

- [Hard Boss Rush controller replays](../src/test/java/com/openggf/TestBossRushHardInputs.java) check the #1608 encounter catalogue and play [D-pad and jump recordings](../src/test/resources/inputs/bossrush) through the hosted scene. With verified cartridges, use the [full replay command](../docs/architecture/designs/2026-12-12-boss-rush-cartridges.md#how-to-check-a-change) to include a continuous run per game.

- [Compute report](testing/report_compute.py) reads local agent-run telemetry for the selected checkout roots. It totals queued job-hours, sampled CPU time and memory overruns without listing commands or thread IDs. See [batching and queue diagnosis](testing/README.md#batching-and-queue-diagnosis).

- [Trace fleet summary](testing/summarize_trace_torture.py) joins the installed fixture paths to a single queued sweep. Use `--reports target/trace-reports --require-complete` to check for missing, incomplete or divergent replays. Add `--cold-list target/cold.list` to select the cartridge levels and bonus stages for separate [standalone checks](../docs/guide/contributing/trace-replay.md#verifying-the-installed-fleet). See the [December 2026 five-game check](../docs/architecture/validation/trace/2026-12-14-five-game-trace-validation.md).

- [`TestSecondStrikeHczAirRecovery`](../src/test/java/com/openggf/tools/TestSecondStrikeHczAirRecovery.java) preserves the fixed, positioned HCZ1 maker114 oxygen hop/return and natural child-recreation/full-world suffix replay. Supply an actual paired jar with `-Dsecondstrike.hcz.air.mod=...`, the original S3K ROM and isolated EGL through the normal test queue; an outer owned-process deadline is separate from JUnit's limit (Second Strike, 2026-10-16).

- `tools/modding/native-linux/build_linux.py` uses a pinned rootless Ubuntu/CE
  toolchain for the experimental Linux ZIP, preserving the isolated Windows
  feature. Its native gameplay probe uses production loaders, real OpenGL,
  prepared music, scene lifecycle and module-state checks for every packaged mod.
  The shared `NativeGameplayCheck` also exercises every declared one-shot sample
  through the production session wrapper into final mixed PCM (`sfx-pcm.csv`),
  catching prepared-audio delegation gaps (2026-10-09 Eggman's Sky Vorbis refresh).
  Origin: [Linux friends ZIP, 2026-10-09](modding/native-linux/README.md).

- `tools/modding/native-windows/build_inputs.py` rebuilds all friends mods with
  the real converters and package validator; `build_windows.py` compiles a
  separately labelled Windows native image, audits retained members, qualifies
  exact JVM/native registration, runtime-loaded JDK bootstrap controls and the
  actual engine boot path through `.bat` shortcuts, and assembles the ZIP with
  per-mod shortcuts and retained licences. Origin: [experimental Windows ZIP,
  2026-10-08](modding/native-windows/README.md).
  `qualify_wine.py` consumes that immutable Windows ZIP, checks every extracted
  shortcut through representative OpenGL gameplay using original local ROMs,
  and adds explicitly labelled Wine compatibility evidence to a clean archive.

- `tools/modding/native-feasibility/probe.py` builds closed-world, Crema and optional
  JIT controls around the production mod classloader, then compiles two external
  fixture JARs after the images exist. `registration_probe.py` derives exact-class
  preservation from the canonical API and all packaged mod bytecode, audits
  types/fields/methods before creator execution, and checks real validation and
  owner transactions on JVM/native. The companion `NativeModMemberContractTest`
  covers dormant callbacks and missing linkage. Origin: [GraalVM native mod
  feasibility, 2026-10-08](../docs/architecture/research/2026-10-08-graalvm-native-mod-feasibility.md).

- `SitarHeroCapture` (`src/test/java/com/openggf/tools/`) packages the real
  example and captures ROM-backed performers, stages, finite arcade behavior,
  career boards and labelled authored-story previews for explicit ROM subsets;
  its source header records inputs and evidence limits.
  Origin: Sitar Hero proof of concept, 2026-10-06.

- `src/test/java/com/openggf/tests/route/` — shared route primitives for headless
  route controllers: `InputProgram` (parse, derive from a BK2, and step pad runs),
  `RouteSteering` (steer, walk with a speed cap, brake distance, ordinary crossing
  budget), `ObjectLifetimeFrames` (spawn/despawn identity sets per frame),
  `RecentFrameLog` (failure diagnostics) and `SidekickAudit` (CPU team contract:
  identity, ownership, leader chain, death/respawn). Extracted from the FBZ2 native
  route in commit 610464952; see
  [live-state route controllers](../docs/architecture/research/2026-09-13-live-state-route-controllers.md).
  They overlap only the failure-diagnostics part of backlog item LTS-04, which stays
  pending.
- `LevelSolidityMapProbe` (test scope, opt-in `-Dopenggf.solidity.map=<out file>` plus
  `openggf.solidity.game/zone/act/x0/x1/y0/y1/step`) writes an ASCII map of a level's
  foreground solidity from the engine's terrain sensors, so a BK2 route (glide targets,
  climbable faces, monitor perches) is authored against real terrain before any capture.
  Pair it with `tools/traces/assemble_bk2_from_input_log.py`, which packages an
  `InputLogAuthorTool` log as the BizHawk-keyed `.bk2` the TraceChaser headless harness
  accepts. Both come from the first Knuckles in Sonic 2 fixture (2026-09-14).
- `PlaneOpacityProbe` (`com.openggf.tools`, library not CLI) answers "can the plane behind
  this one show through here?" from the decoded layout / blocks / chunks / patterns alone --
  no renderer, no camera, no frame. `coverage(level, map, layer, x, y, w, h)` counts the
  see-through pixels of a rectangle and `pixelAt` resolves one, applying both flip levels.
  Use it whenever a background change produces byte-identical captures: a capture cannot
  separate "wrong pixels drawn" from "no pixels reachable", and this can. Always pair it with
  a control viewport that must report see-through pixels. Origin: LRZ slice 5 follow-up,
  2026-09-18, where it showed Lava Reef act 1's foreground is opaque across the whole dome
  (`TestS3kLrzForegroundOpacity`).
- `FloorSegmentSurveyProbe` (test scope, opt-in `-Dopenggf.floorsurvey.out=<out file>` plus
  `openggf.floorsurvey.game/acts/top`) lists each act's longest continuous, pit-free floor
  paths (per-column floor surfaces linked within 24px of height), the candidates for an arena
  or any stretch that must be walkable end to end; confirm them in a capture. With
  `openggf.floorsurvey.headroom=true` (and `minRise`, default 80) it also places the player on
  each path every 16px, jumps, and lists the spans with room to bounce. Origin: Sonic
  Survivors arena selection, 2026-10-06; headroom added 2026-10-07.
- `TestSonicSurvivors#balanceProbe` (test scope, opt-in
  `-Dsonic-survivors.balance=<csv>[,fresh|mid|max[,mode[,sonic|tails[,seed[,firstStage]]]]]`) plays
  whole Survivors runs with a scripted bouncing bot and writes the pressure curve every 30
  seconds (rings against toll, live badniks, hitpoints spawned against damage dealt, level,
  chests, evolutions). Compare across changes; it is not a human difficulty measure. Origin:
  Survivors balance pass, 2026-10-07.
- `ObjectArtContactSheetProbe` (test scope, opt-in `-Dopenggf.artsheets.out=<dir>` plus
  `openggf.artsheets.game/acts/keys`) renders every frame of the object art sheets a zone
  registers to labelled PNG contact sheets with the level palette, so mapping frames (walk,
  hurt face, projectile) are picked by eye. Origin: Sonic Survivors badnik and boss frames,
  2026-10-06.
- `FbzRouteEvidenceProbe` (test scope, opt-in `-Dmse=off -Dopenggf.fbz.evidence=true`)
  prints the `RouteCompletionEvidence` line of each of the eleven FBZ2 complete-route
  matrix rows without asserting; diff the output before and after a route-controller
  or primitives refactor to prove byte-identical behaviour.
- `TypingHedgehogRailProbe` (test scope, opt-in `-Dmse=off -Dtypinghog.rails=true`, optional
  `typinghog.rails.only/phases/out`) replays committed BK2 pad programs and the S3K cold routes
  per act as cold starts under a mod configuration (400 px, forced FAST load time, donation
  off, solo or Sonic+Tails, lag rows kept or dropped, stock badniks optionally removed) and
  writes validated length, failure class, first divergence from the recording
  (comparison-only), boss/act-end rows and course-checkpoint stand determinism as TSV.
  Origin: Typing of the Hedgehog rail kill tests, 2026-10-09.
- `TypingHedgehogRailBuilderProbe` (test scope, opt-in `-Dmse=off -Dtypinghog.railbuild=<game or game:act>`,
  `typinghog.railbuild.out=<rails dir>`) builds Typing of the Hedgehog `.rail` files: replays a recording slice
  or authored route through the mod's controlled rail semantics at 320 px, repairs hurts and drift with bounded
  local input edits spliced back onto the reference path (recorded states, comparison-only), re-validates every
  repair by a fresh straight run, and picks soak-safe boss and stand rows whose whole stand chain restores
  exactly. Its format-1 rails are retired (forward courses only since 2026-10-10); the forward builder below
  reuses its targets and recorded-run loading. Origin: rails lane, 2026-10-09.
- `TypingHedgehogRailsV2Probe` (test scope, opt-in `-Dmse=off -Dtypinghog.v2probe=all`, optional
  `typinghog.v2probe.parts=1,1p,2,4,5,6,7`) answers the forward-course prerequisites on S1 GHZ3, S2 EHZ2 and
  S3K SOZ1: launch-profile and production-boot entry equivalence, act-start `V_int_run_count` phase
  sensitivity, the native spindash countdown, the mod's `CombatHandoff` conversion (slots, children, render),
  respawn after a camera excursion, live-fight restore + reconversion against a zero-length fight, and floor
  geometry against actual traversal. Origin: rails lane, rails v2, 2026-10-10.
- `TypingHedgehogForwardRailBuilder` (test scope, opt-in `-Dmse=off -Dtypinghog.forward=<act,...>`,
  `typinghog.forward.out=<rails dir>`, diagnostic `typinghog.forward.trace=<act>:<x0>:<x1>`) authors forward
  (format 2) Typing of the Hedgehog rails by bounded beam search over native input macros under the mod's launch
  profile: entry, native countdown, fights at braked flat stops soaked through the mod's `CombatHandoff`, a stock
  boss endpoint; rejects hurt, native kills, backtracking and stalls; replays the route cold and under
  `V_int_run_count` phase offsets before writing it. Origin: rails lane, rails v2 step 4, 2026-10-10.

- `com.openggf.tests.route`: reviewed input-program, steering, object-lifetime,
  recent-frame and CPU-team audit helpers imported from `435ec2e68` for the
  route-controller continuation. `TestS3kAiz1RoutePilot` is the native AIZ1
  representative route; `TestS3kAiz1RouteRewind` checks independently reached
  live spots. The [AIZ1 matrix](../docs/architecture/validation/levels/s3k-aiz1-sonic.md)
  records their evidence and remaining coverage.

- `tools/bizhawk/capture_fbz_boundary_fixture.lua`: declared-write native FBZ boundary6 pilot; records every redraw frame with RAM/VDP bytes and bounded failure, launched by the visual host with `--fixture-state` (2026-09-14 FBZ completion).

- `FbzBoundaryFixtureCaptureTool` and [boundary comparator](bizhawk/compare_fbz_boundary_fixture.py) reproduce declared native fixture setup through production frames and compare actual retained Plane-B descriptors, uploaded palettes and framebuffers; acceptance remains independently reviewed.

- [Fresh native FBZ entry](bizhawk/capture_fbz_fresh_entry.lua), launched by the visual host with `--fresh-entry-act 1|2`, uses the complete BK2 reset opening, AIZ vine cheat and ordinary title/level-select inputs; it never writes RAM. This removes retained cloud-history residue from complete-run FBZ states.

- [`capture_lrz_boulder_reference.lua`](bizhawk/capture_lrz_boulder_reference.lua)
  records read-only native LRZ2 cutscene, rider and fresh-load carry observations from an original movie save.
- [`capture_lrz_traversal_reference.lua`](bizhawk/capture_lrz_traversal_reference.lua)
  observes LRZ turbine and chained-platform slots during unchanged native BK2 playback;
  use the common native capture host with explicit frame windows and its own movie save.

- `tools/bizhawk/capture_lrz_boss_reference.lua`: read-only original-movie LRZ3
  camera/event and object-graph observer, with optional lava/VScroll/HScroll export;
  `palette=true` also observes the shared LRZ post-boss script cursor, timer and colors;
  `background=true` observes the LRZ2 Death Egg slot, screen coordinates, priority and art-load flag;
  native save and frame-window plan inputs
  (September 22 S&K completion campaign).

- `tools/bizhawk/capture_ssz_arrival_reference.lua`: read-only original-movie SSZ1 cutscene, Death Egg child timers/animation, palette and Knuckles landing observer; explicit native save and frame-window plan (September 24 S&K completion campaign).
- [SSZ arena-static presentation demo](visuals/ssz_arena_static_demo.py): composites deterministic side-only noise over verified widescreen boss footage and emits a local comparison page; originating [2026-09-24 design study](../docs/architecture/designs/2026-09-24-widescreen-boss-arena-static.md), not an engine feature.

- `tools/bizhawk/capture_mhz_pillar_reference.lua` samples native MHZ2 pillar scroll words and their collision helpers from ordinary movie playback; use the common native capture host and an explicit movie-state plan.

- [Starpost placeholder generator](../examples/starpost-valley/tools/make_placeholder.py): authors the flat Real Valley /
  Real Ruins placeholder level records without ROM bytes (Starpost Valley P1, 2026-10-09).

- `GameplayCaptureTool --title-screen --audio` (Mutator Lab, 2026-10-07) observes
  production title-to-play initialization and exactly one final SMPS PCM packet per
  captured outer frame. InputLogAuthorTool compiles the maintained example script;
  synchronized CSV adds host pause and effective mutator revision. Captures belong
  outside Git, and the silent video may be muxed with the generated `audio.wav`.

- `MutatorGameplayCaptureTool --showcase` / `--interactive-pacing` preserves the
  all-eleven Mutator Lab film's native stage drawing, production presentation
  input/tick pump, offline PCM and policy/checkpoint/monitor observations
  (2026-10-10, source `379b66413`); see [capture contract](media/README.md#mutator-gameplay-showcase-captures).

- `GameplayCaptureTool --interactive-pacing` reuses that production presentation
  owner for ordinary capture, including title menus and Chaos Mode scheduling
  (Sonic3K Chaos Mode, 2026-10-13). Canonical one-native-tick capture remains the
  default. A canonical capture freezes presentation observers and cannot qualify
  their countdowns or menus; use the explicit flag and inspect `state.csv` before
  selecting images. See [gameplay-capture](../.agents/skills/gameplay-capture/SKILL.md).

- `ggfmod head-inventory` and `object-head-inventory` (Big Head polish,
  2026-10-11) export original-ROM indexed pixels, mapping coordinates and CPU
  production mask panels without GL, windows, input or audio. Player output also
  reviews ROM animation-frame sequences in fresh DPLC banks; standalone mapping
  order is diagnostic and can contain stale art in no-upload frames.

- `TestEggmansSkyArtPreparation`: bounded owned-visit Egg preparation timing probe (three seeded fresh scenes; originating mod audit remediation 2026-10-12); headless warmed measurements only.

- `com.openggf.tools.RuntimeEngineVisualControl`: lossless production-presented framebuffer and PCM qualification with compiled controller plans; separate from runtime acceptance timing (2026-10-12 performance series).

- [Halfpipe instance comparison](../src/test/java/com/openggf/graphics/TestGraphicsManagerPatternAtlasPageOrdering.java) checks the cached and ordinary paths over 400 deterministic grids, including atlas changes. [Commands and timing controls](../docs/architecture/validation/performance/2026-12-30-s2-strip-grid.md#recheck) (30 December 2026 Android study).
- [Live frame pacing probe](performance/LiveFramePacingProbe.java) runs the real scheduler against
  controlled display returns, update costs and drawing delays. Its CSV separates updates, pictures,
  gaps and discarded time. No ROM or device required.
  [Run and interpret the matrix](../docs/architecture/validation/performance/2026-12-20-android-frame-pacing.md#repeat-the-clock-comparison)
  (Android slowdown investigation, 2026-12-20).
- [Isolated measurements](performance/run_isolated.py) run a prebuilt Linux batch under `agent-run --exclusive`. The launcher locks its own worktree before admission and drains active builds after admission. Idle peer worktrees remain available. It writes an audit and rejects interference detected through `/proc`. Run it directly, outside another allocation. Size the reservation with `--cores`, `--mem` and `--estimate-seconds`.

  Put compilation in the [Maven queue](testing/README.md#build-only-maven-execution-and-queued-tests) first. For a prebuilt measurement, `--prepare` and `--analyse` each take an estimate in whole seconds and one quoted command. Each runs under its own shared reservation with the same CPU and memory budget. For example, from the worktree root with the level sweep classpath ready and a fresh output directory, run

  ```bash
  mkdir -p target/perf-sweep
  python3 tools/performance/run_isolated.py --audit-report target/perf-sweep/audit.json \
    --cores 4 --mem 4G --estimate-seconds 180 \
    --prepare 10 'jfr configure --input profile jdk.ExecutionSample#period=1ms jdk.NativeMethodSample#period=1ms --output target/perf-sweep/hitch.jfc' \
    --analyse 20 'python3 tools/performance/level_sweep.py summarise --out target/perf-sweep' \
    -- python3 tools/performance/level_sweep.py run --out target/perf-sweep --jfr --only '^s1-ghz1$'
  ```

  The worktree stays locked across all three stages. Use direct commands only, without a nested scheduler or build queue. The launcher splits quoted arguments without a shell and stops on the first nonzero exit. The audit covers only the measurement. Check the sweep log and CSV for the requested case before using the summary. Use a fresh output directory for each new measurement as the sweep resumes existing files.
- [Level update windows](performance/level_window.py) compare app swap intervals across live host recordings. Run `python3 tools/performance/level_window.py --first 1100 --last 1237 before.csv after.csv` on complete iteration logs from boot. Origin is the [Android title-card investigation](../docs/architecture/validation/performance/2026-12-21-android-title-card.md).
- `tools/performance/MultiplayerJfrSummary.java`: streams real multiplayer JFR recordings into bounded component/thread attribution, with explicit traffic/capture windows, separate Java/native samples, estimated allocation weights and thresholded socket observations (2026-10-21 Time Attack capacity investigation). Compile before acquiring a measurement lease; run the prebuilt summary class with a bounded heap.

- [S2 competition divergence diagnostic](../src/test/java/com/openggf/game/sonic2/competition/view/DebugSonic2CompetitionDivergence.java): test-scope production-host replay of original 2P BK2 controllers against completed native CSV rows; `s2comp.refs` (external native-reference directory), `s2comp.route` (one movie stem) and `s2comp.out` (report directory) select inputs and output, `s2comp.instrument=true` adds the touch-response observer and nearby objects to each frontier row, and `s2comp.exclude` lists columns left out of the gameplay comparison (default `vint`). Absent inputs skip cleanly, raw clock offsets remain separate, no hydration; comparison stops before the first native repeated-LFC/advancing-V-int lag row (unsupported CPU overrun), without re-alignment (2026-11-07/08 lane F). Results: [S2 Competition plan](../docs/architecture/plans/2026-11-07-s2-competition-parity.md#native-state-comparisons).
- [S2 competition C2 picture producer](../src/test/java/com/openggf/game/sonic2/competition/view/DebugSonic2CompetitionC2Capture.java): runs the production Competition host, views and renderer from the original two-controller EHZ BK2s and writes engine PNGs and state text at named physical cuts to `target/s2comp-c2b` for fixed-field-0 comparison with BizHawk screenshots. The native BK2 directory is a fixed external path in the source; no physics, auxiliary or CSV input (2026-11-07 A2-S C2b).
- [S2 competition uncut parity video](../src/test/java/com/openggf/stageplay/route/DebugSonic2CompetitionRouteVideo.java): replays a frozen `routes/s2/competition` programme (`s2video.route`, default the tie route) on the cold title host and writes one FFV1 frame plus a state row (mode, phase, LFC, VInt, title state, title lock, positions, rings, timers) per committed row to `s2video.out`, including title, menu, results and special stage. `s2video.routeFile` selects an external planner-qualified artifact. `s2video.clockOnly=true` records the same state rows without rendering or starting FFmpeg. Pair it with a native capture from [capture_every_frame.lua](bizhawk/capture_every_frame.lua) via `capture_native_references.py --dump-wave-frames N`, then compose with [s2_competition_parity_video.py](media/s2_competition_parity_video.py), which aligns at each ordinary level entry and marks held engine frames. The native BK2 must be the export of the current route content (2026-11-08 PR #270 video).
- [S2 competition fixture flow](../src/test/java/com/openggf/game/sonic2/competition/Sonic2CompetitionTestFlow.java): drives the production menu fades and title continuation before positioned gameplay/rewind probes; retains LFC0 and bounded native waits instead of assuming load return already released control.
- [Competitive special-stage divergence diagnostic](../src/test/java/com/openggf/game/sonic2/competition/specialstage/DebugSonic2CompetitiveHalfpipeDivergence.java): original standalone 2P BK2 through the production halfpipe; `s2comp.ss.refs`, `s2comp.ss.movie`, `s2comp.ss.out` select generic read-only native observations/movie/report. FadeWhite callback identifies load completion, native RunObjects entries plus V-int and actual Vint_Lag callbacks bound comparison; both actors, track speed/state, checkpoints/archives and ring/bomb slots are comparison-only, with no re-alignment. Missing external inputs skip; read the report to distinguish execution from parity (2026-11-08 lane F).
- [Competition native P1 sampler](bizhawk/S3kCompetitionNativeProbe.cs): cold title/Time Attack/Desert Palace controller ingress, reusable near-start native save, RAM-owned GO alignment and comparison-only per-frame miniature state. Origin and reproduction: [native race qualification](../docs/architecture/validation/2026-10-28-tas-support-competition.md#native-desert-palace-race-qualification-2026-11-09).
- [Read-only native execution observer](bizhawk/capture_execution_observations.lua): explicit Genesis ROM callbacks, registers, bounded MainRAM fields and owned same-movie checkpoints; required hit counts and cold/warm verification, comparison-only (2026-11-08 S2 Competition). Protocol: [native capture host](bizhawk/README.md#read-only-execution-and-ram-observations).
- [HCZ cold/phase observers and saved-evidence comparator](bizhawk/README.md#hcz-phase-publication-diagnostic): byte-checked original Sonic/Tails profile, terminal-summary and literal-region checks, per-read discrimination with explicit constant-Y limits; no engine input or fresh route certification (2026-11-10 original-E).
- [Native published-video diagnostic port](tracechaser/bizhawk-headless/README.md#diagnostic-rendered-frames): opt-in rendered GPGX frames with owned pixels/VDP domains and stale-generation guards; explicit ROM/movie/scene inputs, no canonical fixture publication (2026-10-14 S3K visual parity task).

- [Positioned S3K ending sampler](../src/main/java/com/openggf/tools/S3kEndingSamplerTool.java) and [fail-closed native RGB comparator](bizhawk/compare_native_rgb.py): explicit nine Sonic/Tails/team NTSC 320×224 title-owner products with declared progress, spot-bound or title completion, complete raw RGB pairs and explicit native filename padding/mapping/crops (2026-10-17 recurring ending parity); [protocol, commands and limits](../docs/architecture/plans/2026-10-13-s3k-playable-completion.md#2026-10-17-nine-declared-ntsc-ending-products).
- [Passive ending queue probe](../src/main/java/com/openggf/tools/S3kEndingQueueProbeTool.java): two explicit solo/+2/NTSC products, bounded LF metadata, actual production handles/child fingerprints and LIVE service/readiness projections without payloads or timing writes; [causality evidence and budget blocker](../docs/architecture/plans/2026-10-13-s3k-playable-completion.md#2026-10-17-passive-reunion-queue-causality).

- [Cold Knuckles terminal capture](../src/main/java/com/openggf/tools/S3kKnucklesTerminalCaptureTool.java): original LRZ/HPZ/shipped-SSZ2 route and one declared after-Mecha Emerald inlet, then canonical controller suffix at actual terminal-init offsets; fresh private preferences, one image, and source/runtime/input provenance. Promoted from the 2026-10-17 ending-pal diagnostic; [offset619 evidence](../docs/architecture/plans/2026-10-13-s3k-playable-completion.md#2026-10-17-cold-knuckles-eyecatch-offset-619).

- [Ground-wall sensor witness](../src/test/java/com/openggf/physics/GroundWallSensorWitness.java): test-only passive lexical wall-owner observer; live collision/playable and copied-data sink, exact pooled FG/BG/combined results before pure terrain lookups, unchanged real return and other probe callers. Origin: [HCZ R8 selected-plane observation, 2026-10-17](../docs/architecture/audits/trace/2026-10-14-s3k-monkey-dude-sst.md#r8-lexical-wall-owner-observer-and-actual7134-bg-result--2026-10-17); no standalone test or gameplay API.

- `TimeAttackRouteTool ROOT OUTPUT.ghost [MOVIE.bk2]` records GHZ1 poses from BK2 row 840 to natural completion (October 2026 capacity demonstration). The default movie is `ghz1_fullrun`. Other movies must match its first 840 input frames. Use `ROOT EMPTY_OUTPUT_DIR --batch MOVIE_DIR` to record each top-level BK2 in a fresh JVM. Each movie gets a matching `.ghost` file and log. Check for success before using the directory.
- `TimeAttackCapacityVideoTool` (`racing-server capture-video OUTPUT ROOT PLAYERS [WINDOW_SECONDS] [ROUTE_OR_DIR]`) skips the setup guide and records startup, the master browser, full relay lobby and natural GHZ1 completion. The camera player always drives `ghz1_fullrun`. One route (the default) keeps the original surges around the camera. With multiple `.ghost` files, bots take turns in filename order, starting one frame apart and playing every pose at recorded speed. Supply at most one route per bot and allow time for the slowest route plus the stagger. These are authenticated test clients replaying poses, with unverified finishes.
- `MultiplayerRehearsalTool` (`racing-server rehearse OUTPUT ROOT host|guest|solo relay|private|official|down|lan|solo SIGNAL_DIR [MASTER]`): two real display-free clients, coordinated by marker files, rehearse a master launch: NEW-identity create refusal, public relay create/discover/join/ready/race-to-finish/leave/rejoin, an official room joined, auto-started, raced, left and rejoined with nobody hosting, private-room password refusal and admission, a stopped service, manual LAN and offline solo. Writes `events.jsonl` and PNG stills per role; never prepares trust ([racing README](../racing/README.md#rehearsing-a-master); 0.8 production master preparation, 2026-12-18).
- `DeterminismFingerprintTool` (`racing-server fingerprint [--version V] ROM...`): prints the determinism fingerprint players report for each ROM (engine version and Mega Drive checksum), which an official room's configuration pins ([official rooms](../racing/deploy/README.md#official-rooms); 0.8 official rooms, 2026-12-18).
- `TimeAttackLobbyVideoTool` (`racing-server capture-lobby OUTPUT ROOT s1|s2|s3k`): skips the setup guide and records a hosted LAN room's lobby level with three loopback peers (international names/looks, lobby presence replaying the player's own poses at an offset); records the menu over the level, ready, hidden-menu play, menu return and the round hand-over as stills, `lobby.mp4` and `state.csv` with received lobby ghost positions (2026-10-22 lobby-level lane).

Stageplay's `level`, `catalog`, `simulate` and live offscreen preview/capture owners
support reproducible native ensemble routes; see the [authoring guide](../docs/guide/creating/stageplay-authoring.md#simulate)
and [live-world plan](../docs/architecture/plans/2026-10-21-stageplay-live-world-plan.md).

- [Stageplay object coverage](../src/main/java/com/openggf/tools/StageplayObjectCoverageTool.java): generate every native byte ID per registered source context, with factory, art and visual-mode reasons; constructor-free inventory, originating in the 2026-10-22 complete-cast task.
- `com.openggf.tools.editor.ObjectPropertyCoverageTool`: print the per-game editor subtype schema/raw-fallback inventory (no ROM required).

- `tools/test_reel/test_reel.py`: explicit-commit, per-case JUnit census, opt-in actual-fixture EGL recording and deterministic silent hard-cut assembly, including explicitly labelled non-drawable cards (TAS test reel, 2026-10-26); see [usage and adapter limits](test_reel/README.md). `tools/tas_audit/render_supportability_report.py` reconciles prospective repair groups against the exact executed unsupported scenarios; see [report inputs](tas_audit/README.md).

- [Default native mod build](native-image/README.md): generated API/service retention, pinned Community toolchains and native qualification commands.
- [Desktop updates](../docs/project/release-publishing.md#desktop-updates) use [the native inventory writer](native-image/package_inventory.py), `--check-update-package` and the [universal JAR handoff check](testing/check_update_handoff.py).
- [Native mod checks](native-image/README.md) exercise external JDK calls in a separately loaded mod and select the cartridge with `--check-gameplay … --game s2` for multi-game patches (December 2026 Sitar Hero startup failure).
- [Packaged save and rewind checks](native-image/README.md#live-rewind-in-a-packaged-build) compare Java and native saves and exercise the live rewind key during a full act on each supported game.
- [Native Stageplay check](native-image/NativePreviewProbe.java) compares packaged and JVM previews of local scenes through a backwards seek and terrain query. See the [release check](native-image/README.md#stageplay-in-the-packaged-game).
- [Native/JVM gameplay comparison](native-image/GameplayBenchmark.java) and [sequential matrix driver](performance/native_matrix.py): committed level-local BK2 input through the production GameLoop and completed offscreen rendering, process CPU/wall distributions, startup marker, JIT discard passes and trajectory/pixel controls; run only prebuilt artifacts under `run_isolated.py` (2026-10-27 native optimization study).
- [Native gdb PC sampler](performance/gdb_native_sample.py): runs a prebuilt native-image child under gdb, interrupts through an external timer process, and records each thread’s PC/symbol; use symbol-only sidecars and `run_isolated.py`. PC frequencies are wall-time evidence, not exact method CPU costs (2026-10-27 runtime-loading/retention ablation).

- [ModWalkthroughCaptureTool](../src/main/java/com/openggf/tools/ModWalkthroughCaptureTool.java)
  records a packaged mod's title and gameplay, native state and stereo PCM
  from a controller movie. See [Post Two Ambush](../examples/hardened-s3k/walkthroughs/README.md)
  for the inputs and command.

## Playable-art probes

- [Playable art preprocessing](modding/playable_art/README.md) — generated pose atlases to shared 15-colour indexed frames, explicit native hotspots/pixel patches, deterministic verification and disposable animation reviews (MICA W7, 2026-11-08).
- [Locked special-stage assembly](modding/playable_art/locked_stage.py), [native body measurement](modding/playable_art/measure_stage_body.py), [hip-pivot posing](modding/playable_art/stage_body_motion.py) and [review sampler](modding/playable_art/locked_stage_review.py) — generated identity/curl reuse, native PCA lean/sway/bob, screen-space relighting and independent limb/contact measurements (MICA/TALON correction, 2026-11-10).

## Later promotions

Animation-family review method: [`animation_family_review.py`](modding/animation_family_review.py)
joins the production art audit with module phase profiles, emits a cited native
script inventory and exact-palette, full-frame native/MICA GIFs. Inputs and limits
are documented in the [playable art guide](modding/playable_art/README.md#shared-family-phases).

- [Competition monitor route probe](stageplay/S2CompetitionMonitorRouteProbe.java):
  replay-only per-row content/init/award/lives/rings/position CSV from a frozen
  manifest. Run with Java 25 and `-cp target/classes:<engine-dependencies-jar>`
  followed by the source path, manifest, S2 ROM and new CSV path. The classes
  directory supplies the compiler plugin provider when using Java source launch.
  Native confirmation uses the [question-mark validator](bizhawk/check_s2_qmark_goals.py).
  Origin: eight EHZ question-mark outcomes, 2026-11-09.
