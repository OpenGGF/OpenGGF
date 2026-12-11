package com.openggf.tests;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.io.TempDir;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;
import org.xml.sax.InputSource;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import javax.xml.parsers.DocumentBuilderFactory;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

class TestBuildToolingGuard {

    /** Pull request and manual CI. */
    private static final Path CI_WORKFLOW = Path.of(".github/workflows/ci.yml");
    /** Basic CI for develop and next pushes, and the multiplayer testbed redeploy. */
    private static final Path INTEGRATION_SMOKE_WORKFLOW = Path.of(".github/workflows/integration-smoke.yml");
    /** The manual ROM-fixture develop trace replay. */
    private static final Path TRACE_REPLAY_WORKFLOW = Path.of(".github/workflows/trace-replay.yml");

    /** Full CI in ci.yml: every open non-draft pull request, plus deliberate manual runs. */
    private static final String FULL_CI_JOB_CONDITION = "github.event_name == 'workflow_dispatch'"
            + " || (github.event_name == 'pull_request' && !github.event.pull_request.draft"
            + " && github.event.action != 'closed')";
    private static final String NATIVE_PREPARE_COMMAND =
            "mvn -Dmse=off package -Pnative -Dmaven.test.skip=true -Dnative.python=python -Dbundled.python=python"
                    + " -Dnative.stage=prepare -Dnative.macos.package.skip=true -B";

    private static final Path POLICY_SCRIPT = Path.of(".githooks/validate-policy.sh").toAbsolutePath();
    private static final Path POWERSHELL_POLICY_SCRIPT =
            Path.of(".githooks/validate-policy.ps1").toAbsolutePath();
    private static final Path MACHINE_LOCAL_PATH_GRANDFATHER =
            Path.of(".githooks/machine-local-path-grandfather.sha256").toAbsolutePath();
    private static final Path POST_CHECKOUT_HOOK = Path.of(".githooks/post-checkout").toAbsolutePath();
    private static final Path PROJECT_GITIGNORE = Path.of(".gitignore").toAbsolutePath();
    private static final Path TRACE_REPORT_VALIDATOR =
            Path.of("tools/testing/validate-trace-reports.py").toAbsolutePath();
    private static final String ALL_ZERO_OID = "0000000000000000000000000000000000000000";
    private static final String RESOURCE_POLICY_CUTOVER = "ccdd33edf4f9cd4a7937791f1d4c2f37cbeeb5e0";
    // The commit this baseline is read from must be reachable from the
    // integration branch, or the guard can only pass on a clone that happens to
    // hold the other ref. 53de63da2 was such a commit: it lives only on
    // feature/ai-trace-fleet-regeneration, was never pushed to origin, and so is
    // absent from every CI checkout regardless of fetch depth -- the guard was
    // green on the authoring machine and unrunnable everywhere else. 9fb9f4011
    // is an ancestor of develop carrying the byte-identical blob
    // (c9e3704624c03827fbd3521d1ff276eb60fd3b99), so the baseline content is
    // unchanged and only its reachability differs.
    private static final String FRONTIER_GRANDFATHER_BASELINE = "9fb9f4011";
    private static final String FRONTIER_LOG_PATH = "docs/status/trace-frontier-log.md";
    // The pre-rotation develop commit that keeps the complete ledger history.
    // The live ledger names it and must begin with no grandfathered prefix.
    private static final String FRONTIER_ROTATION_ARCHIVE = "7e8a3a0337e1fca64d2bbce995bc57f60abfb379";
    private static final String ROTATED_PREFIX_MARKER = "# rotated-prefix";
    private static final List<String> SESSION_DOCUMENTATION_FILES = List.of(
            "AGENTS.md", "README.md",
            "docs/guide/contributing/dev-setup.md",
            "docs/guide/contributing/testing.md",
            "docs/guide/contributing/trace-replay.md",
            "docs/guide/contributing/trace-framework-reference.md",
            "docs/guide/playing/getting-started.md",
            "docs/guide/contributing/tutorial-implement-object.md",
            "docs/guide/PLAN.md");
    private static final List<String> TASK4_INVENTORY_FILES = List.of(
            "src/test/java/com/openggf/audio/TestLiveCaptureSurvivesBackendSwap.java",
            "src/test/java/com/openggf/audio/TestSmpsRepeatedPlaybackBenchmark.java",
            "src/test/java/com/openggf/audio/TestSmpsRepeatedPlaybackBenchmarkComparator.java",
            "src/test/java/com/openggf/audio/SmpsRepeatedPlaybackBenchmarkComparator.java",
            "src/test/java/com/openggf/audio/synth/TestYm2612ChipNukedParity.java",
            "src/test/java/com/openggf/capture/CaptureRecorderTest.java",
            "src/test/java/com/openggf/capture/LiveCaptureControllerTest.java",
            "src/test/java/com/openggf/capture/LiveCaptureRecorderFactoryTest.java",
            "src/test/java/com/openggf/game/TestInstaShieldVisual.java",
            "src/test/java/com/openggf/game/rewind/RewindBenchmark.java",
            "src/test/java/com/openggf/game/rewind/RewindRoundTripHarness.java",
            "src/test/java/com/openggf/game/rewind/TestRewindManySidekickPerformanceTrace.java",
            "src/test/java/com/openggf/game/rewind/schema/TestRewindFieldDispositionGuard.java",
            "src/test/java/com/openggf/game/sonic3k/TestS3kCnzVisualCapture.java",
            "src/test/java/com/openggf/game/sonic3k/dataselect/S3kDataSelectVisualCapture.java",
            "src/test/java/com/openggf/game/sonic3k/dataselect/TestS3kDataSelectPresentation.java",
            "src/test/java/com/openggf/game/sonic3k/specialstage/TestS3kSpecialStageResultsVisual.java",
            "src/test/java/com/openggf/graphics/VisualRegressionTest.java",
            "src/test/java/com/openggf/level/TestLevelRendererBackgroundSamplingPerformance.java",
            "src/test/java/com/openggf/tests/TestAizFireCurtainGpuDiag.java",
            "src/test/java/com/openggf/tests/trace/SlotOccupancyProbe.java",
            "src/test/java/com/openggf/graphics/shaderlib/TestDisplayShaderPackDiagnostics.java",
            "src/test/java/com/openggf/tools/TestTraceCaptureUnifiedAudio.java",
            "src/test/java/com/openggf/tools/TraceCaptureSessionTest.java",
            "src/test/java/com/openggf/tools/audio/parity/TestS1AudioParityCli.java",
            "src/test/java/com/openggf/tools/audio/parity/TestS1OpenGgfAudioCapture.java",
            "src/test/java/com/openggf/tools/audio/timeline/TestS1GameplayAudioTimelineCli.java",
            "src/test/java/com/openggf/configuration/CaptureConfigDefaultsTest.java",
            "src/test/java/com/openggf/tests/TestTempFiles.java",
            "src/test/java/com/openggf/tests/TestNoLeakedTemporaryFiles.java",
            "src/main/java/com/openggf/configuration/SonicConfigurationService.java",
            "src/main/java/com/openggf/tools/BenchmarkCompareTool.java",
            "src/main/java/com/openggf/tools/TraceBenchmarkTool.java",
            "src/main/java/com/openggf/tools/TraceCaptureTool.java",
            "src/main/java/com/openggf/tools/audio/parity/S1AudioParityTool.java",
            "src/main/java/com/openggf/tools/audio/timeline/S1GameplayAudioTimelineTool.java",
            "src/main/java/com/openggf/tools/timing/S3kLoadTimeProfileGenerator.java",
            "src/main/resources/config.yaml",
            "tools/audio/run_complete_audio_parity.sh",
            "tools/audio/run_s1_audio_parity.sh",
            "tools/audio/run_s1_ghz1_gameplay_audio_timeline.sh",
            "tools/audio/README.md",
            "src/test/java/com/openggf/tests/trace/runs/AbstractRunChainTest.java",
            "src/test/java/com/openggf/game/sonic1/objects/TestRewindFixS1Batch8Codecs.java",
            "src/test/java/com/openggf/game/sonic1/objects/TestRewindFixS1Batch9Codecs.java",
            "src/test/java/com/openggf/game/sonic1/objects/TestRewindFixS1Batch10Codecs.java",
            "src/test/java/com/openggf/game/rewind/TestScalarOnlyCodecDeletion.java",
            "src/test/java/com/openggf/game/rewind/TestS3kAizEndBossGraphRewind.java",
            "src/test/java/com/openggf/game/rewind/TestS3kHczEndBossGraphRewind.java",
            "src/packaging/assemble-macos-app.sh",
            "pom.xml");

    /*
     * These files are part of the fixed-output inventory but are not writers
     * owned by this migration: the run-chain base inherits TraceReportWriter,
     * the rewind cases only exercise state, and the remaining files document or
     * configure a producer. Keeping them in a named category makes a future
     * direct writer addition fail the inventory test instead of silently
     * becoming another shared target producer.
     */
    private static final Set<String> TASK4_SUPPORT_FILES = Set.of(
            "src/main/resources/config.yaml",
            "tools/audio/README.md",
            "src/test/java/com/openggf/tests/trace/runs/AbstractRunChainTest.java",
            "src/test/java/com/openggf/game/sonic1/objects/TestRewindFixS1Batch8Codecs.java",
            "src/test/java/com/openggf/game/sonic1/objects/TestRewindFixS1Batch9Codecs.java",
            "src/test/java/com/openggf/game/sonic1/objects/TestRewindFixS1Batch10Codecs.java",
            "src/test/java/com/openggf/game/rewind/TestScalarOnlyCodecDeletion.java",
            "src/test/java/com/openggf/game/rewind/TestS3kAizEndBossGraphRewind.java",
            "src/test/java/com/openggf/game/rewind/TestS3kHczEndBossGraphRewind.java",
            "src/test/java/com/openggf/audio/synth/TestYm2612ChipNukedParity.java",
            "src/packaging/assemble-macos-app.sh");

    private static final Pattern LEGACY_OUTPUT_WRITE = Pattern.compile(
            "(?s)(?:Files\\.(?:write|writeString|writeAllBytes|newBufferedWriter)"
                    + "|new\\s+(?:FileOutputStream|FileWriter))[^;]*"
                    + "(?:target/(?:trace-reports|audio-parity|trace-videos)|"
                    + "Path\\.of\\(\\s*\\\"target|Paths\\.get\\(\\s*\\\"target)");

    private static final Set<String> SESSION_OUTPUT_FILES = Set.of(
            "src/test/java/com/openggf/game/TestInstaShieldVisual.java",
            "src/test/java/com/openggf/game/rewind/RewindBenchmark.java",
            "src/test/java/com/openggf/game/rewind/RewindRoundTripHarness.java",
            "src/test/java/com/openggf/game/rewind/TestRewindManySidekickPerformanceTrace.java",
            "src/test/java/com/openggf/game/rewind/schema/TestRewindFieldDispositionGuard.java",
            "src/test/java/com/openggf/game/sonic3k/TestS3kCnzVisualCapture.java",
            "src/test/java/com/openggf/game/sonic3k/dataselect/S3kDataSelectVisualCapture.java",
            "src/test/java/com/openggf/game/sonic3k/dataselect/TestS3kDataSelectPresentation.java",
            "src/test/java/com/openggf/game/sonic3k/specialstage/TestS3kSpecialStageResultsVisual.java",
            "src/test/java/com/openggf/graphics/VisualRegressionTest.java",
            "src/test/java/com/openggf/level/TestLevelRendererBackgroundSamplingPerformance.java",
            "src/test/java/com/openggf/tests/TestAizFireCurtainGpuDiag.java",
            "src/test/java/com/openggf/tests/trace/SlotOccupancyProbe.java",
            "src/test/java/com/openggf/graphics/shaderlib/TestDisplayShaderPackDiagnostics.java",
            "src/main/java/com/openggf/configuration/SonicConfigurationService.java",
            "src/main/java/com/openggf/tools/TraceCaptureTool.java",
            "src/main/java/com/openggf/tools/audio/parity/S1AudioParityTool.java",
            "src/main/java/com/openggf/tools/audio/timeline/S1GameplayAudioTimelineTool.java",
            "tools/audio/run_complete_audio_parity.sh",
            "tools/audio/run_s1_audio_parity.sh",
            "tools/audio/run_s1_ghz1_gameplay_audio_timeline.sh",
            "pom.xml");

    private static final Set<String> EXPLICIT_OUTPUT_FILES = Set.of(
            "src/main/java/com/openggf/tools/BenchmarkCompareTool.java",
            "src/main/java/com/openggf/tools/TraceBenchmarkTool.java",
            "src/main/java/com/openggf/tools/timing/S3kLoadTimeProfileGenerator.java",
            "src/test/java/com/openggf/audio/TestLiveCaptureSurvivesBackendSwap.java",
            "src/test/java/com/openggf/audio/TestSmpsRepeatedPlaybackBenchmark.java",
            "src/test/java/com/openggf/audio/TestSmpsRepeatedPlaybackBenchmarkComparator.java",
            "src/test/java/com/openggf/audio/SmpsRepeatedPlaybackBenchmarkComparator.java",
            "src/test/java/com/openggf/capture/CaptureRecorderTest.java",
            "src/test/java/com/openggf/capture/LiveCaptureControllerTest.java",
            "src/test/java/com/openggf/capture/LiveCaptureRecorderFactoryTest.java",
            "src/test/java/com/openggf/tools/TestTraceCaptureUnifiedAudio.java",
            "src/test/java/com/openggf/tools/TraceCaptureSessionTest.java",
            "src/test/java/com/openggf/tools/audio/parity/TestS1AudioParityCli.java",
            "src/test/java/com/openggf/tools/audio/parity/TestS1OpenGgfAudioCapture.java",
            "src/test/java/com/openggf/tools/audio/timeline/TestS1GameplayAudioTimelineCli.java");

    private static final Set<String> NO_SESSION_EXCLUSION_FILES = Set.of(
            "src/test/java/com/openggf/configuration/CaptureConfigDefaultsTest.java",
            "src/test/java/com/openggf/tests/TestTempFiles.java",
            "src/test/java/com/openggf/tests/TestNoLeakedTemporaryFiles.java");

    /** {@code -DforkCount=...} — the flag Maven ignores here. */
    private static final Pattern STALE_FORK_COUNT_FLAG =
            Pattern.compile("-D\"?forkCount\"?\\s*=");

    private static final List<String> TRACE_REPLAY_DIAGNOSTIC_EXCLUDES = List.of(
            "**/Debug*.java",
            "**/*Debug*.java",
            "**/*Probe.java",
            "**/*Probe*.java");
    private static final List<String> TRACE_REPLAY_RELEASE_PROFILE_EXCLUDES = List.of(
            "**/tests/trace/s3k/**/*Mhz*.java",
            "**/tests/trace/s3k/**/*Fbz*.java",
            "**/tests/trace/s3k/**/*Ssz*.java",
            "**/tests/trace/s3k/**/*Soz*.java",
            "**/tests/trace/s3k/**/*Lrz*.java",
            "**/tests/trace/s3k/**/*Hpz*.java",
            "**/tests/trace/s3k/**/*Ddz*.java",
            "**/tests/trace/s3k/**/*Dez*.java",
            "**/tests/trace/s3k/**/*Zone0c*.java",
            "**/tests/trace/s3k/TestS3kGumballBonusTraceReplay.java",
            "**/tests/trace/s3k/TestS3kPachinkoBonusTraceReplay.java",
            "**/tests/trace/s3k/TestS3kSpecialStageTraceReplay.java",
            "**/tests/trace/runs/TestS3kKnucklesSuperEmeraldRunChain.java",
            "**/tests/trace/runs/TestS3kMegaRunChain.java",
            "**/tests/trace/s3k/sonictails/*.java",
            "**/tests/trace/s3k/*ZoneSliceTraceReplay.java");
    private static final List<Pattern> TRACE_BOOTSTRAP_POLICY_SIGNALS = List.of(
            Pattern.compile("\\b(?:meta|metadata)\\s*\\.\\s*(?:zoneId|act|traceProfile)\\s*\\("),
            Pattern.compile("\\bhasPerFrameSlotMachineState\\s*\\("),
            Pattern.compile("\\bfindCheckpointFrame\\s*\\("),
            Pattern.compile("\\bcheckpoint\\s*\\.\\s*name\\s*\\("),
            Pattern.compile("\\bcurrent\\s*\\.\\s*frame\\s*\\(\\s*\\)\\s*(?:[<>=!]=?|\\+|-)"));
    private static final Pattern TRACE_ROW_PLAYER_SETTER_HYDRATION = Pattern.compile(
            "\\.\\s*set(?:CentreX|CentreY|XSpeed|YSpeed|GSpeed|Angle|Air|Rolling|SubpixelRaw)\\s*\\("
                    + ".*\\b(?:current|previous|firstFrame|expected|traceFrame|frame)\\s*\\.\\s*"
                    + "(?:x|y|xSpeed|ySpeed|gSpeed|angle|air|rolling|xSub|ySub)\\s*\\(");
    private static final List<Pattern> FIRST_ROW_REPLAY_SCHEDULING_SIGNALS = List.of(
            Pattern.compile("\\btrace\\s*\\.\\s*getFrame\\s*\\(\\s*0\\s*\\)\\s*\\.\\s*"
                    + "(?:x|y|xSub|ySub|xSpeed|ySpeed|gSpeed|animationId|mappingFrame|sidekick)\\s*\\("),
            Pattern.compile("\\b(?:firstFrame|firstRow|seedFrame)\\s*\\.\\s*"
                    + "(?:x|y|xSub|ySub|xSpeed|ySpeed|gSpeed|animationId|mappingFrame|sidekick)\\s*\\("),
            Pattern.compile("\\btrace\\s*\\.\\s*(?:oscillationStateForFrame|vOscillateForFrame)"
                    + "\\s*\\(\\s*0\\s*\\)"));
    private static final Set<String> ACCEPTED_TRACE_BOOTSTRAP_POLICY_SIGNALS = Set.of(
            "src/main/java/com/openggf/trace/TraceReplayBootstrap.java - if (!meta.hasPerFrameSlotMachineState()) {",
            "src/main/java/com/openggf/trace/TraceReplayBootstrap.java - && \"level_gated_reset_aware\".equals(metadata.traceProfile())",
            "src/main/java/com/openggf/trace/TraceReplayBootstrap.java - if (current.frame() < firstLevelFrame) {",
            "src/main/java/com/openggf/trace/TraceReplayBootstrap.java - if (current.frame() == firstLevelFrame) {",
            "src/main/java/com/openggf/trace/TraceReplayBootstrap.java - if (previous != null || current.frame() != 0) {",
            "src/main/java/com/openggf/trace/TraceReplayBootstrap.java - int gameplayStartFrame = findCheckpointFrame(trace, \"gameplay_start\");",
            "src/main/java/com/openggf/trace/TraceReplayBootstrap.java - return gameplayStartFrame >= 0 && current.frame() <= gameplayStartFrame;",
            "src/main/java/com/openggf/trace/TraceReplayBootstrap.java - || !\"complete_run\".equals(metadata.traceProfile())",
            "src/main/java/com/openggf/trace/TraceReplayBootstrap.java - private static int findCheckpointFrame(TraceData trace, String checkpointName) {",
            "src/main/java/com/openggf/trace/TraceReplayBootstrap.java - && checkpointName.equals(checkpoint.name())) {",
            // s3k_bonus_stage profile discriminator gates the bonus-stage entry
            // bootstrap seam (spec docs/architecture/designs/2026-07-18-multi-stage-trace-runs-design.md,
            // engine addition #7); data-driven trace_profile gate, not a
            // zone/route/frame carve-out; comparison-only -- seeds only the
            // bootstrap "load save state" set (frame-0 rings, mirroring ROM
            // Saved_ring_count restore).
            "src/main/java/com/openggf/trace/replay/TraceReplaySessionBootstrap.java - if (!\"s3k_bonus_stage\".equals(meta.traceProfile())) {",
            // s3k_bonus_stage discriminator in the pre-frame-0 ground-snap gate
            // (green-campaign round 1): bonus-stage segments must NOT receive
            // the generic fixture ground-snap terrain probe -- the ROM enters
            // bonus stages with Special_bonus_entry_flag set and skips the
            // zone air/animation branches (sonic3k.asm:8149-8150), so snapping
            // at bootstrap forced Status_InAir one tick early and desynced
            // frame 0. Data-driven trace_profile gate, not a zone/route/frame
            // carve-out; comparison-only (removes a fixture-side mutation).
            "src/main/java/com/openggf/trace/TraceReplayBootstrap.java - && \"s3k_bonus_stage\".equals(metadata.traceProfile());");
    private static final Set<String> REVIEWED_S3K_STATIC_SESSION_STATE = Set.of(
            // Immutable ROM-derived terrain bytes only; no readiness or
            // timing-produced runtime payload is stored in this cache.
            "src/main/java/com/openggf/game/sonic3k/events/S3kSeamlessMutationExecutor.java - private static volatile AizFireTerrainData cachedAizFireTerrain;",
            "src/main/java/com/openggf/game/sonic3k/events/Sonic3kAIZEvents.java - private static volatile PendingFireSequence pendingFireSequence;",
            // Retired-slot state is reset and included in the water-skim snapshot.
            "src/main/java/com/openggf/game/sonic3k/features/HCZWaterSkimHandler.java - private static boolean slotRetired;",
            "src/main/java/com/openggf/game/sonic3k/features/HCZWaterSkimHandler.java - private static boolean skimActiveP1;",
            "src/main/java/com/openggf/game/sonic3k/features/HCZWaterSkimHandler.java - private static boolean skimActiveP2;",
            "src/main/java/com/openggf/game/sonic3k/features/HCZWaterSkimHandler.java - private static int splashAnimFrameP1;",
            "src/main/java/com/openggf/game/sonic3k/features/HCZWaterSkimHandler.java - private static int splashAnimFrameP2;",
            "src/main/java/com/openggf/game/sonic3k/features/HCZWaterSkimHandler.java - private static int splashAnimTimerP1;",
            "src/main/java/com/openggf/game/sonic3k/features/HCZWaterSkimHandler.java - private static int splashAnimTimerP2;",
            "src/main/java/com/openggf/game/sonic3k/features/HCZWaterSkimHandler.java - private static int frameCounter;",
            "src/main/java/com/openggf/game/sonic3k/features/HCZWaterSkimHandler.java - private static PatternSpriteRenderer splashRenderer;",
            "src/main/java/com/openggf/game/sonic3k/features/HCZWaterSkimHandler.java - private static boolean artLoaded;",
            "src/main/java/com/openggf/game/sonic3k/features/HCZWaterSkimHandler.java - private static int actId;",
            "src/main/java/com/openggf/game/sonic3k/features/HCZWaterTunnelHandler.java - private static boolean windTunnelFlagP1;",
            "src/main/java/com/openggf/game/sonic3k/features/HCZWaterTunnelHandler.java - private static boolean windTunnelFlagP2;",
            "src/main/java/com/openggf/game/sonic3k/features/HCZWaterTunnelHandler.java - private static int activeTunnelInfluenceP1;",
            "src/main/java/com/openggf/game/sonic3k/features/HCZWaterTunnelHandler.java - private static int activeTunnelInfluenceP2;",
            "src/main/java/com/openggf/game/sonic3k/features/HCZWaterTunnelHandler.java - private static int exitAnimTimerP1;",
            "src/main/java/com/openggf/game/sonic3k/features/HCZWaterTunnelHandler.java - private static int exitAnimTimerP2;",
            "src/main/java/com/openggf/game/sonic3k/objects/Aiz2BossEndSequenceState.java - private static volatile boolean bridgeDropTriggered;",
            "src/main/java/com/openggf/game/sonic3k/objects/Aiz2BossEndSequenceState.java - private static volatile boolean buttonPressed;",
            "src/main/java/com/openggf/game/sonic3k/objects/Aiz2BossEndSequenceState.java - private static volatile boolean eggCapsuleReleased;",
            "src/main/java/com/openggf/game/sonic3k/objects/Aiz2BossEndSequenceState.java - private static volatile boolean cutsceneOverrideObjectsActive;",
            // This slot is reset and captured by Aiz2BossEndSequenceStaticAdapter.
            "src/main/java/com/openggf/game/sonic3k/objects/Aiz2BossEndSequenceState.java - private static volatile int cutsceneKnucklesSlot = -1;",
            // This cross-act latch is captured by Aiz2BossEndSequenceStaticAdapter.
            "src/main/java/com/openggf/game/sonic3k/objects/Aiz2BossEndSequenceState.java - private static volatile int tailsControlReleaseDelay = -1;",
            // This cross-act latch is explicitly captured by Aiz2BossEndSequenceStaticAdapter.
            "src/main/java/com/openggf/game/sonic3k/objects/Aiz2BossEndSequenceState.java - private static volatile CutsceneKnucklesAiz2Instance activeKnuckles;",
            "src/main/java/com/openggf/game/sonic3k/objects/AizCollapsingLogBridgeObjectInstance.java - private static volatile boolean drawBridgeBurnActive;",
            "src/main/java/com/openggf/game/sonic3k/objects/AizHollowTreeObjectInstance.java - private static int eventsFg4;",
            "src/main/java/com/openggf/game/sonic3k/objects/AizIntroArtLoader.java - private static Pattern[] planePatterns;",
            "src/main/java/com/openggf/game/sonic3k/objects/AizIntroArtLoader.java - private static Pattern[] emeraldPatterns;",
            "src/main/java/com/openggf/game/sonic3k/objects/AizIntroArtLoader.java - private static Pattern[] introSpritesPatterns;",
            "src/main/java/com/openggf/game/sonic3k/objects/AizIntroArtLoader.java - private static Pattern[] knucklesPatterns;",
            "src/main/java/com/openggf/game/sonic3k/objects/AizIntroArtLoader.java - private static Pattern[] corkFloorPatterns;",
            "src/main/java/com/openggf/game/sonic3k/objects/AizIntroArtLoader.java - private static List<SpriteMappingFrame> planeMappings;",
            "src/main/java/com/openggf/game/sonic3k/objects/AizIntroArtLoader.java - private static List<SpriteMappingFrame> emeraldMappings;",
            "src/main/java/com/openggf/game/sonic3k/objects/AizIntroArtLoader.java - private static List<SpriteMappingFrame> waveMappings;",
            "src/main/java/com/openggf/game/sonic3k/objects/AizIntroArtLoader.java - private static List<SpriteMappingFrame> knucklesMappings;",
            "src/main/java/com/openggf/game/sonic3k/objects/AizIntroArtLoader.java - private static List<SpriteMappingFrame> corkFloorMappings;",
            "src/main/java/com/openggf/game/sonic3k/objects/AizIntroArtLoader.java - private static List<SpriteDplcFrame> knucklesDplcFrames;",
            "src/main/java/com/openggf/game/sonic3k/objects/AizIntroArtLoader.java - private static byte[] superSonicPaletteCycleData;",
            "src/main/java/com/openggf/game/sonic3k/objects/AizIntroArtLoader.java - private static byte[] cutsceneKnucklesPalette;",
            "src/main/java/com/openggf/game/sonic3k/objects/AizIntroArtLoader.java - private static byte[] emeraldPalette;",
            "src/main/java/com/openggf/game/sonic3k/objects/AizIntroArtLoader.java - private static ObjectSpriteSheet planeSheet;",
            "src/main/java/com/openggf/game/sonic3k/objects/AizIntroArtLoader.java - private static ObjectSpriteSheet emeraldSheet;",
            "src/main/java/com/openggf/game/sonic3k/objects/AizIntroArtLoader.java - private static ObjectSpriteSheet introSpritesSheet;",
            "src/main/java/com/openggf/game/sonic3k/objects/AizIntroArtLoader.java - private static ObjectSpriteSheet knucklesSheet;",
            "src/main/java/com/openggf/game/sonic3k/objects/AizIntroArtLoader.java - private static ObjectSpriteSheet corkFloorSheet;",
            "src/main/java/com/openggf/game/sonic3k/objects/AizIntroArtLoader.java - private static boolean loaded = false;",
            "src/main/java/com/openggf/game/sonic3k/objects/AizIntroArtLoader.java - private static ObjectServices activeServices;",
            "src/main/java/com/openggf/game/sonic3k/objects/AizIntroArtLoader.java - private static PatternSpriteRenderer planeRenderer;",
            "src/main/java/com/openggf/game/sonic3k/objects/AizIntroArtLoader.java - private static PatternSpriteRenderer emeraldRenderer;",
            "src/main/java/com/openggf/game/sonic3k/objects/AizIntroArtLoader.java - private static PatternSpriteRenderer introSpritesRenderer;",
            "src/main/java/com/openggf/game/sonic3k/objects/AizIntroArtLoader.java - private static PatternSpriteRenderer knucklesRenderer;",
            "src/main/java/com/openggf/game/sonic3k/objects/AizIntroArtLoader.java - private static PatternSpriteRenderer corkFloorRenderer;",
            "src/main/java/com/openggf/game/sonic3k/objects/AizIntroArtLoader.java - private static boolean renderersCached;",
            "src/main/java/com/openggf/game/sonic3k/objects/AizIntroTerrainSwap.java - private static OverlayData cachedOverlayData;",
            "src/main/java/com/openggf/game/sonic3k/objects/AizPlaneIntroInstance.java - private static int introScrollOffset = 0;",
            "src/main/java/com/openggf/game/sonic3k/objects/AizPlaneIntroInstance.java - private static boolean mainLevelPhaseActive = false;",
            "src/main/java/com/openggf/game/sonic3k/objects/AizPlaneIntroInstance.java - private static AizPlaneIntroInstance activeIntroInstance;",
            "src/main/java/com/openggf/game/sonic3k/objects/CutsceneKnucklesCnz2AInstance.java - private static volatile CutsceneKnucklesCnz2AInstance activeInstance;",
            "src/main/java/com/openggf/game/sonic3k/objects/CutsceneKnucklesCnz2BInstance.java - private static volatile CutsceneKnucklesCnz2BInstance activeInstance;",
            "src/main/java/com/openggf/game/sonic3k/objects/CutsceneKnucklesHcz2Instance.java - private static volatile CutsceneKnucklesHcz2Instance activeInstance;",
            "src/main/java/com/openggf/game/sonic3k/objects/GumballMachineObjectInstance.java - private static volatile int debugBucketFilter = -1;",
            "src/main/java/com/openggf/game/sonic3k/objects/GumballMachineObjectInstance.java - private static volatile int debugSourceFilter = -1;",
            "src/main/java/com/openggf/game/sonic3k/objects/HCZWaterRushObjectInstance.java - private static int state;",
            "src/main/java/com/openggf/game/sonic3k/objects/HCZWaterRushObjectInstance.java - private static boolean active;",
            "src/main/java/com/openggf/game/sonic3k/objects/IczSnowboardArtLoader.java - private static PatternSpriteRenderer sonicRenderer;",
            "src/main/java/com/openggf/game/sonic3k/objects/IczSnowboardArtLoader.java - private static PatternSpriteRenderer snowboardRenderer;",
            "src/main/java/com/openggf/game/sonic3k/objects/IczSnowboardArtLoader.java - private static PatternSpriteRenderer dustRenderer;",
            "src/main/java/com/openggf/game/sonic3k/objects/IczSnowboardArtLoader.java - private static boolean loaded;");

    @Test
    void javaVersionGuardAcceptsGaAndPatched25Only() throws Exception {
        NodeList matches = parsePom("pom.xml").getElementsByTagName("matches");
        String expression = null;
        for (int index = 0; index < matches.getLength(); index++) {
            Element match = (Element) matches.item(index);
            if ("${java.version}".equals(match.getAttribute("string"))) {
                expression = match.getAttribute("pattern");
                break;
            }
        }
        assertNotNull(expression, "build must require the supported Java major");
        Pattern supported = Pattern.compile(expression);
        for (String version : List.of("25", "25.0.1", "25.0.4.1")) {
            assertTrue(supported.matcher(version).find(), version);
        }
        for (String version : List.of("21", "24.0.2", "26", "250")) {
            assertFalse(supported.matcher(version).find(), version);
        }
    }

    @Test
    void surefireShouldPreloadMockitoAsJavaAgent() throws Exception {
        String file = "pom.xml";
        Document pom = parsePom(file);
        List<String> violations = new ArrayList<>();

        if (property(pom, "mockito.version") == null) {
            violations.add(file + " does not define a reusable Mockito version property");
        }
        String mockitoAgentArgLine = property(pom, "mockito.agent.argLine");
        if (mockitoAgentArgLine == null) {
            violations.add(file + " does not define a reusable Mockito javaagent property");
        }
        String mockitoAgentPath = property(pom, "mockito.agent.path");
        if (mockitoAgentPath == null) {
            violations.add(file + " does not define a reusable quoted Mockito agent path property");
        }
        String cdsArgLine = property(pom, "test.cds.argLine");
        if (cdsArgLine == null) {
            violations.add(file + " does not define a reusable test JVM CDS toggle property");
        }
        String surefireArgLine = property(pom, "surefire.argLine");
        if (surefireArgLine == null) {
            violations.add(file + " does not define a reusable Surefire argLine property");
        }
        if (mockitoAgentArgLine != null
                && !mockitoAgentArgLine.contains("-javaagent:")
                && !mockitoAgentArgLine.contains("@{mockito.agent.path}")) {
            violations.add(file + " does not preload mockito-core as a Surefire javaagent");
        }
        if (mockitoAgentPath != null && !mockitoAgentPath.contains("mockito-core-${mockito.version}.jar")) {
            violations.add(file + " does not resolve the Mockito javaagent from the reusable versioned jar path");
        }
        if (mockitoAgentArgLine != null && !mockitoAgentArgLine.contains("${mockito.agent.path}")) {
            violations.add(file + " does not route the Mockito javaagent through the shared mockito.agent.path property");
        }
        if (mockitoAgentPath != null && !mockitoAgentPath.contains("\"")) {
            violations.add(file + " does not quote or escape the Mockito javaagent path for Maven repositories with spaces");
        }
        if (cdsArgLine != null && !"-Xshare:off".equals(cdsArgLine)) {
            violations.add(file + " does not disable CDS for test JVMs after adding the Mockito agent");
        }
        if (surefireArgLine != null && !surefireArgLine.contains("${test.cds.argLine}")) {
            violations.add(file + " does not thread the CDS toggle through Surefire argLine");
        }
        if (surefireArgLine != null && !surefireArgLine.contains("${mockito.agent.argLine}")) {
            violations.add(file + " does not thread the Mockito agent property through Surefire argLine");
        }
        if (!surefirePluginUsesSharedArgLine(pom)) {
            violations.add(file + " does not wire the Surefire plugin to the shared surefire.argLine property");
        }

        if (!violations.isEmpty()) {
            fail("Surefire should preload Mockito cleanly without runtime self-attach or CDS bootstrap warnings:\n  "
                    + String.join("\n  ", new TreeSet<>(violations)));
        }
    }

    @Test
    void generatedOutputInventoryMustRemainWorktreeTargetOwned() throws Exception {
        Set<String> migrated = new TreeSet<>(SESSION_OUTPUT_FILES);
        Set<String> explicit = new TreeSet<>(EXPLICIT_OUTPUT_FILES);
        Set<String> exclusions = new TreeSet<>(NO_SESSION_EXCLUSION_FILES);
        Set<String> support = new TreeSet<>(TASK4_SUPPORT_FILES);
        List<Set<String>> categories = List.of(migrated, explicit, exclusions, support);
        List<String> violations = new ArrayList<>();

        if (new TreeSet<>(TASK4_INVENTORY_FILES).size() != TASK4_INVENTORY_FILES.size()) {
            violations.add("the Task 4 inventory contains duplicate paths");
        }
        for (int left = 0; left < categories.size(); left++) {
            for (int right = left + 1; right < categories.size(); right++) {
                Set<String> overlap = new TreeSet<>(categories.get(left));
                overlap.retainAll(categories.get(right));
                if (!overlap.isEmpty()) {
                    violations.add("Task 4 inventory categories overlap: " + overlap);
                }
            }
        }
        Set<String> classified = new TreeSet<>();
        categories.forEach(classified::addAll);
        Set<String> inventory = new TreeSet<>(TASK4_INVENTORY_FILES);
        Set<String> unclassified = new TreeSet<>(inventory);
        unclassified.removeAll(classified);
        Set<String> unexpected = new TreeSet<>(classified);
        unexpected.removeAll(inventory);
        if (!unclassified.isEmpty()) {
            violations.add("Task 4 inventory has unclassified files: " + unclassified);
        }
        if (!unexpected.isEmpty()) {
            violations.add("Task 4 categories contain files outside the inventory: " + unexpected);
        }

        for (String relative : inventory) {
            Path file = Path.of(relative);
            if (!Files.isRegularFile(file)) {
                violations.add(relative + " is missing from the fixed-output inventory");
            }
        }

        for (String relative : migrated) {
            Path file = Path.of(relative);
            if (!Files.isRegularFile(file)) {
                continue;
            }
            String source = sourceForInventory(file);
            boolean hasTargetResolver = source.contains("TestSessionOutputPaths.")
                    || source.contains("openggf.test.diagnostics")
                    || source.contains("openggf.artifact.root")
                    || source.contains("OPENGGF_TEST_DIAGNOSTICS")
                    || source.contains("${openggf.")
                    || source.contains("$REPO/target")
                    || source.contains("$repo_root/target")
                    || source.contains("repository.resolve(\"target/");
            if (!hasTargetResolver) {
                violations.add(relative + " does not resolve a default output beneath the worktree target tree");
            }
            if (LEGACY_OUTPUT_WRITE.matcher(source).find()) {
                violations.add(relative + " writes generated output directly through a legacy target path");
            }
        }

        for (String relative : explicit) {
            Path file = Path.of(relative);
            if (!Files.isRegularFile(file)) {
                continue;
            }
            String source = sourceForInventory(file);
            if (LEGACY_OUTPUT_WRITE.matcher(source).find()) {
                violations.add(relative + " writes generated output directly through a legacy target path");
            }
        }

        for (String relative : exclusions) {
            Path file = Path.of(relative);
            if (!Files.isRegularFile(file)) {
                continue;
            }
            String source = sourceForInventory(file);
            if (LEGACY_OUTPUT_WRITE.matcher(source).find()
                    || source.contains("new FileOutputStream")
                    || source.contains("new FileWriter")) {
                violations.add(relative + " is a no-session exclusion but contains a generated writer");
            }
        }

        for (String relative : support) {
            Path file = Path.of(relative);
            if (!Files.isRegularFile(file)) {
                continue;
            }
            String source = sourceForInventory(file);
            if (LEGACY_OUTPUT_WRITE.matcher(source).find()) {
                violations.add(relative + " is classified as support but contains a legacy generated writer");
            }
        }

        if (!violations.isEmpty()) {
            fail("generated diagnostic outputs must be classified and worktree-target-owned:\n  "
                    + String.join("\n  ", new TreeSet<>(violations)));
        }
    }

    @Test
    void mavenLifecycleMustUseWorktreeLocalTargetPathsWithoutSessionEnforcement() throws Exception {
        String pomText = Files.readString(Path.of("pom.xml"), StandardCharsets.UTF_8);
        String jvmConfig = Files.readString(Path.of(".mvn/jvm.config"), StandardCharsets.UTF_8);
        assertTrue(jvmConfig.lines().anyMatch("-Djava.io.tmpdir=target/maven-tmp"::equals),
                "Maven bootstrap temporary files must remain in the worktree target tree");
        assertTrue(pomText.contains("<id>prepare-worktree-test-directories</id>"),
                "validate must recreate target-local temporary directories after clean");
        assertFalse(pomText.contains("core.hooksPath"),
                "Maven lifecycle must not rewrite repository-local Git configuration");
        assertFalse(Pattern.compile("\\bgit\\s+config\\b").matcher(pomText).find(),
                "Maven lifecycle must not invoke git config");
        assertFalse(pomText.contains("<argument>${basedir}/target/OpenGGF</argument>"),
                "native packaging must not read a shared target binary");
        assertFalse(pomText.contains("<argument>${basedir}/target</argument>"),
                "native packaging must not publish into a shared target directory");
        assertTrue(pomText.contains("<argument>${project.build.directory}/OpenGGF</argument>"),
                "native packaging must consume the worktree-local build binary");
        assertTrue(pomText.contains("<argument>${openggf.distribution.root}</argument>"),
                "native packaging must consume the worktree-local distribution root");

        Document pom = parsePom("pom.xml");
        assertFalse(pomText.contains("<openggf.build.directory>"),
                "Maven's build directory must not be externally redirected by the retired session coordinator");
        assertNull(property(pom, "openggf.build.directory"),
                "Maven's build directory must not be externally redirected by the retired session coordinator");
        assertEquals("${project.build.directory}/test-tmp",
                property(pom, "openggf.test.tmpdir"));
        assertEquals("${project.build.directory}/surefire-reports",
                property(pom, "openggf.surefire.reports"));
        assertEquals("${project.build.directory}/trace-reports",
                property(pom, "openggf.trace.reports"));
        assertEquals("${project.build.directory}/diagnostics",
                property(pom, "openggf.test.diagnostics"));
        assertEquals("${project.build.directory}", property(pom, "openggf.artifact.root"));
        assertEquals("${project.build.directory}", property(pom, "openggf.distribution.root"));
        for (String property : List.of(
                "openggf.test.tmpdir",
                "openggf.surefire.reports", "openggf.trace.reports",
                "openggf.test.diagnostics", "openggf.artifact.root",
                "openggf.distribution.root")) {
            assertTrue(property(pom, property) != null,
                    "pom.xml must define the target-local path property " + property);
        }
        assertEquals("${project.build.directory}", property(pom, "openggf.distribution.root"),
                "distribution output must remain in this worktree's Maven target tree");
        Element build = directChild(pom.getDocumentElement(), "build");
        String buildDirectory = directChildText(build, "directory");
        assertTrue(buildDirectory == null || "${project.basedir}/target".equals(buildDirectory),
                "Maven build output must use the worktree-local target directory");
        assertFalse(pomText.contains("openggf-session-validate-guard"),
                "raw Maven must not require a coordinator session identity");
        assertFalse(pomText.contains("openggf-session-pre-clean-guard"),
                "raw Maven clean must not require a coordinator session identity");
        assertTrue(pom.getElementsByTagName("reportsDirectory").getLength() >= 1,
                "every supported Surefire configuration must select a target-local report root");
        NodeList reportDirectories = pom.getElementsByTagName("reportsDirectory");
        NodeList tempDirectories = pom.getElementsByTagName("tempDir");
        assertEquals(reportDirectories.getLength(), tempDirectories.getLength(),
                "every supported Surefire configuration must keep its own control files out of system temp");
        for (int i = 0; i < reportDirectories.getLength(); i++) {
            assertEquals("${openggf.surefire.reports}",
                    reportDirectories.item(i).getTextContent().trim(),
                    "Surefire reports must consume the target-local reports property");
        }
        for (int i = 0; i < tempDirectories.getLength(); i++) {
            assertEquals("${project.build.directory}/surefire",
                    tempDirectories.item(i).getTextContent().trim(),
                    "Surefire control files must remain in this worktree's target tree");
        }
        NodeList argLines = pom.getElementsByTagName("argLine");
        for (int i = 0; i < argLines.getLength(); i++) {
            assertTrue(argLines.item(i).getTextContent().contains(
                            "-Djava.io.tmpdir=\"${openggf.test.tmpdir}\"")
                            || argLines.item(i).getTextContent().contains(
                            "-Djava.io.tmpdir=\"${openggf.test.tmpdir}/fork-${surefire.forkNumber}\""),
                    "Surefire argLine must quote the target-local test temp path: "
                            + argLines.item(i).getTextContent().trim());
            assertTrue(argLines.item(i).getTextContent().contains(
                            "-Dorg.lwjgl.system.SharedLibraryExtractPath=\"${openggf.test.tmpdir}/lwjgl-${surefire.forkNumber}\""),
                    "Surefire argLine must isolate LWJGL native extraction per fork: "
                            + argLines.item(i).getTextContent().trim());
        }
    }

    @Test
    void normalLaunchersUseDirectMavenWithoutSessionGuardBypass() throws Exception {
        String pomText = Files.readString(Path.of("pom.xml"), StandardCharsets.UTF_8);

        assertFalse(pomText.contains("openggf.session.guard"),
                "the retired session guard must not remain in the POM");
        for (String launcherName : List.of("run.sh", "run.cmd", "dev.sh", "dev.cmd")) {
            String launcher = Files.readString(Path.of(launcherName), StandardCharsets.UTF_8);
            Pattern directMaven = launcherName.endsWith(".cmd")
                    ? Pattern.compile("(?im)^\\s*(?:call\\s+)?mvn(?:\\s|$)")
                    : Pattern.compile("(?m)^\\s*mvn(?:\\s|$)");
            assertTrue(directMaven.matcher(launcher).find(),
                    launcherName + " must invoke Maven directly");
            Pattern scriptDelegate = Pattern.compile(
                    "(?im)^\\s*(?:exec\\s+)?(?:bash|sh|pwsh|powershell|cmd(?:\\.exe)?)\\s+[^\\r\\n]*\\.(?:sh|ps1|cmd|bat)\\b");
            assertFalse(scriptDelegate.matcher(launcher).find(),
                    launcherName + " must not delegate Maven through a replacement script wrapper");
            for (String retired : List.of(
                    "tools/testing/test-session", "TestSessionCoordinator", "OPENGGF_TEST_RUN_",
                    "agent-scratch", "frozen-next-session")) {
                assertFalse(launcher.contains(retired),
                        launcherName + " must not delegate through retired tooling: " + retired);
            }
            if (launcherName.endsWith(".cmd")) {
                assertWindowsLauncherAnchorsRepositoryBeforeBuildAccess(launcherName, launcher);
            }
        }
        String runLauncher = Files.readString(Path.of("run.sh"), StandardCharsets.UTF_8);
        assertTrue(runLauncher.contains("-DskipTests package -q"),
                "run.sh must retain its package-and-launch fat-JAR workflow");

        String timeline = Files.readString(
                Path.of("tools/audio/run_s1_ghz1_gameplay_audio_timeline.sh"),
                StandardCharsets.UTF_8);
        int repoAssignment = timeline.indexOf("REPO=$(cd \"$SCRIPT_DIR/../..\" && pwd)");
        int repoChange = timeline.indexOf("cd \"$REPO\"");
        int firstMaven = timeline.indexOf("\"$MAVEN_BIN\"");
        assertTrue(repoAssignment >= 0 && repoChange > repoAssignment && firstMaven > repoChange,
                "the gameplay-audio timeline launcher must enter its repository before Maven access");
    }

    private static void assertWindowsLauncherAnchorsRepositoryBeforeBuildAccess(
            String launcherName, String launcher) {
        Pattern repositoryChange = Pattern.compile("(?im)^\\s*(?:cd\\s+/d|pushd)\\s+\"%~dp0\"\\s*$");
        Matcher change = repositoryChange.matcher(launcher);
        assertTrue(change.find(), launcherName + " must enter the repository containing the launcher");

        Matcher buildAccess = Pattern.compile(
                "(?im)^(?!\\s*REM\\b).*(?:\\bmvn(?:\\s|$)|\\btarget[\\\\/]).*$").matcher(launcher);
        assertTrue(buildAccess.find(), launcherName + " must perform Maven or target access");
        assertTrue(change.start() < buildAccess.start(),
                launcherName + " must enter its repository before Maven or target access");
    }

    @Test
    void routineTestsMustDefaultToSmokeAndFullSuiteMustBeReleaseOnly() throws Exception {
        Document pom = parsePom("pom.xml");
        String defaultGroups = property(pom, "surefire.excludedGroups");
        Element smoke = profileById(pom, "smoke");
        assertEquals(directChildText(directChild(smoke, "properties"), "surefire.excludedGroups"),
                defaultGroups, "plain Maven and smoke must select the same bounded suite");
        assertTrue(defaultGroups.contains("slow-suite"));
        assertTrue(defaultGroups.contains("performance-measurement"));
        assertTrue(defaultGroups.contains("exhaustive-audit"));

        Element full = profileById(pom, "full-suite");
        assertNotNull(full, "public release validation needs an explicit full-suite profile");
        assertNull(directChild(full, "activation"), "full-suite must never activate implicitly");
        String fullGroups = directChildText(directChild(full, "properties"), "surefire.excludedGroups");
        assertEquals(Set.of("tracechaser-integration", "audio-reference", "audio-stress",
                        "audio-local-wave", "fbz-route", "exhaustive-audit"), Set.of(fullGroups.split(",")),
                "release validation includes slow oracles but keeps exceptional audits separate");

        Element audit = profileById(pom, "exhaustive-audit");
        assertNotNull(audit);
        assertNull(directChild(audit, "activation"), "exceptional audits must be explicitly requested");
        assertEquals("exhaustive-audit", audit.getElementsByTagName("groups").item(0).getTextContent());
        assertEquals("exhaustive-audit", TestBuildToolingGuard.class.getDeclaredMethod(
                "releaseGateToolsShouldRejectCorruptAndChangedEvidence").getAnnotation(Tag.class).value(),
                "routine guards must not launch the complete Python release-tool suites");
        assertTrue(profileById(pom, "guards").getElementsByTagName("excludedGroups")
                .item(0).getTextContent().contains("exhaustive-audit"));

        String ci = Files.readString(CI_WORKFLOW);
        assertFalse(ci.contains("-Pfull-suite"), "routine CI must not run full-suite");
        assertFalse(Files.readString(INTEGRATION_SMOKE_WORKFLOW).contains("-Pfull-suite"),
                "integration push CI must not run full-suite");
        String release = Files.readString(Path.of(".github/workflows/release.yml"));
        Map<String, String> releaseJobs = yamlJobBlocks(release);
        assertTrue(releaseJobs.get("test").contains("mvn -Dmse=off -Pfull-suite test -B"));
        assertTrue(releaseJobs.get("rom-validation").contains("mvn -Dmse=off -Pfull-suite test -B"));
    }

    @Test
    void shortDependencyGoalMustResolveFromTheDefaultBuild() throws Exception {
        // The multiplayer distribution keeps the literal short goal: maven_queue.py
        // recognizes it as build-only. Without a default-build declaration Maven
        // resolves the "dependency" prefix and the plugin version from Central
        // metadata on every run, and a failed fetch aborts packaging with
        // "No plugin found for prefix 'dependency'" (CI runs 46971958322, 47011968057).
        assertTrue(Files.readString(Path.of("racing/server/build.py"), StandardCharsets.UTF_8)
                        .contains("\"dependency:build-classpath\""),
                "the multiplayer distribution must keep the queue's build-only classpath goal");
        Document pom = parsePom("pom.xml");
        Element build = directChild(pom.getDocumentElement(), "build");
        Element management = directChild(build, "pluginManagement");
        assertNotNull(management, "the default build must manage plugins invoked by prefix");
        Element dependencyPlugin = directChildWithText(directChild(management, "plugins"), "plugin",
                "artifactId", "maven-dependency-plugin");
        assertNotNull(dependencyPlugin,
                "maven-dependency-plugin must be declared outside the native profile");
        assertEquals("org.apache.maven.plugins", directChildText(dependencyPlugin, "groupId"));
        String version = directChildText(dependencyPlugin, "version");
        assertTrue(version != null && version.matches("\\d+(\\.\\d+)+"),
                "maven-dependency-plugin needs a literal release version, not latest-release metadata: "
                        + version);
    }

    @Test
    void defaultSuiteMustLeaveStructuralGuardsToTheFreshGuardsSession() throws Exception {
        Document pom = parsePom("pom.xml");
        Element build = directChild(pom.getDocumentElement(), "build");
        Element plugins = directChild(build, "plugins");
        Element surefire = directChildWithText(plugins, "plugin", "artifactId",
                "maven-surefire-plugin");
        Element configuration = directChild(surefire, "configuration");
        Element excludes = directChild(configuration, "excludes");
        assertTrue(excludes != null, "default Surefire execution must define exclusions");
        List<String> defaultExcludes = textValues(excludes, "exclude");
        for (String pattern : List.of(
                "**/Test*Guard*.java", "**/TestNo*.java", "**/TestArchUnit*.java",
                "**/TestAudioPresentationBoundary.java")) {
            assertTrue(defaultExcludes.contains(pattern),
                    "default Surefire execution must exclude structural guards: " + pattern);
        }
        assertTrue(defaultExcludes.contains("**/*$*"),
                "default Surefire execution must exclude compiled nested test classes exactly: **/*$*");

        Element guards = profileById(pom, "guards");
        assertTrue(guards != null, "pom.xml must retain a separate guards profile");
        assertTrue(guards.getElementsByTagName("includes").getLength() >= 1,
                "guards profile must select the excluded structural guard suite");
        assertTrue(textValues(guards, "include").contains("**/TestAudioPresentationBoundary.java"),
                "guards profile must select the heavyweight audio architecture boundary test");
    }

    @Test
    void guardsProfileMustUseOneLargerForkForWholeGraphAnalysis() throws Exception {
        Document pom = parsePom("pom.xml");
        Element guards = profileById(pom, "guards");
        assertTrue(guards != null, "pom.xml must retain a separate guards profile");

        Element properties = directChild(guards, "properties");
        assertTrue(properties != null, "guards profile must define capacity properties");
        assertEquals("1", directChild(properties, "surefire.forkCount").getTextContent().trim(),
                "whole-graph guards must run serially instead of competing across four heaps");
        assertTrue(directChild(properties, "surefire.argLine").getTextContent().contains("-Xmx3g"),
                "whole-graph guards must have enough heap for the merged production graph");
    }

    @Test
    void ordinarySuiteMustUseOneReusedThreeGibForkWithIsolatedRuntimePaths() throws Exception {
        Document pom = parsePom("pom.xml");
        Element projectProperties = directChild(pom.getDocumentElement(), "properties");
        assertTrue(projectProperties != null, "pom.xml must define ordinary capacity properties");
        assertEquals("1", directChild(projectProperties, "surefire.forkCount").getTextContent().trim(),
                "the ordinary suite must reuse one fork instead of splitting capacity across four heaps");
        Element ordinaryReuseForks = directChild(projectProperties, "surefire.reuseForks");
        assertTrue(ordinaryReuseForks != null,
                "pom.xml must expose the ordinary fork-reuse property");
        assertEquals("true", ordinaryReuseForks.getTextContent().trim(),
                "the ordinary suite must reuse its single fork");
        assertEquals("${native.access.argLine} ${test.cds.argLine} ${mockito.agent.argLine} -Xmx3g",
                directChild(projectProperties, "surefire.argLine").getTextContent().trim(),
                "the ordinary suite must retain native access, exact CDS/Mockito semantics and the proven-sufficient 3 GiB heap");

        for (String profileId : List.of("lwjgl-natives-macos", "lwjgl-natives-macos-arm64", "ci")) {
            Element profile = profileById(pom, profileId);
            assertTrue(profile != null, "pom.xml must retain the " + profileId + " profile");
            Element profileProperties = directChild(profile, "properties");
            assertTrue(profileProperties != null,
                    profileId + " must retain its explicit Surefire capacity properties");
            String profileArgLine = directChild(profileProperties, "surefire.argLine")
                    .getTextContent().trim();
            assertTrue(profileArgLine.endsWith("-Xmx3g"),
                    profileId + " must not reduce the ordinary suite below the proven-sufficient 3 GiB heap");
        }

        Element build = directChild(pom.getDocumentElement(), "build");
        Element plugins = directChild(build, "plugins");
        Element surefire = directChildWithText(plugins, "plugin", "artifactId",
                "maven-surefire-plugin");
        Element configuration = directChild(surefire, "configuration");
        assertEquals("${surefire.forkCount}", directChild(configuration, "forkCount")
                        .getTextContent().trim(),
                "the ordinary execution must consume the shared capacity property");
        assertEquals("${surefire.reuseForks}", directChild(configuration, "reuseForks")
                        .getTextContent().trim(),
                "the ordinary execution must consume the shared fork-reuse property");
        assertEquals("${surefire.argLine} -Djava.io.tmpdir=\"${openggf.test.tmpdir}\" "
                        + "-Dorg.lwjgl.system.SharedLibraryExtractPath=\"${openggf.test.tmpdir}"
                        + "/lwjgl-${surefire.forkNumber}\"",
                directChild(configuration, "argLine").getTextContent().trim(),
                "the ordinary execution must retain the fork-local temp and LWJGL paths");

        NodeList reuseForks = pom.getElementsByTagName("reuseForks");
        for (int i = 0; i < reuseForks.getLength(); i++) {
            if (reuseForks.item(i).getParentNode() == projectProperties) {
                continue;
            }
            assertEquals("${surefire.reuseForks}", reuseForks.item(i).getTextContent().trim(),
                    "every Surefire execution must consume the shared fork-reuse property");
        }
    }

    @Test
    void concurrentProfileMustIsolateProcessesAndRetainSerialJupiter() throws Exception {
        Document pom = parsePom("pom.xml");
        Element concurrent = profileById(pom, "test-concurrent");
        assertNotNull(concurrent);
        assertEquals("2", directChild(directChild(concurrent, "properties"),
                "surefire.forkCount").getTextContent().trim());
        assertEquals("false", concurrent.getElementsByTagName(
                "junit.jupiter.execution.parallel.enabled").item(0).getTextContent().trim());
        assertTrue(concurrent.getElementsByTagName("argLine").item(0).getTextContent()
                .contains("/fork-${surefire.forkNumber}"));
        Element guards = profileById(pom, "guards");
        assertTrue((concurrent.compareDocumentPosition(guards) & Node.DOCUMENT_POSITION_FOLLOWING) != 0,
                "guards must override concurrent capacity when profiles are combined");
        String text = Files.readString(Path.of("pom.xml"));
        for (int fork : List.of(1, 2)) {
            assertTrue(text.contains("<mkdir dir=\"${openggf.test.tmpdir}/fork-" + fork + "\"/>"),
                    "fork temp directories must exist before Surefire starts");
        }
    }

    @Test
    void publicAudioResourcesMustExcludeCapturedReferenceBodies() throws Exception {
        Path resources = Path.of("src/test/resources");
        var manifest = new com.fasterxml.jackson.databind.ObjectMapper().readTree(
                resources.resolve("audio/contracts/external-fixtures-v1.json").toFile());
        for (var file : manifest.path("files")) {
            String member = file.path("path").asText();
            if (!member.startsWith("audio/")) continue; // shared gameplay input movies are not audio payloads
            if (member.equals("audio/nuked-opn2/port/expected.txt")) continue; // separate synthetic expectations
            assertFalse(Files.exists(resources.resolve(member)),
                    "captured audio payload must remain external: " + member);
        }
        Path port = resources.resolve("audio/nuked-opn2/port");
        try (Stream<Path> scripts = Files.list(port)) {
            assertFalse(scripts.map(path -> path.getFileName().toString())
                    .anyMatch(name -> name.matches("(?:s1|s2|s3k)-.*")),
                    "captured game scripts must not become public resources again");
        }
        assertEquals(580, Files.readAllLines(port.resolve("expected.txt")).size(),
                "retain the independently pinned synthetic chip cases");
        String pom = Files.readString(Path.of("pom.xml"));
        assertTrue(pom.contains("dir=\"${project.build.directory}/test-classes\" erroronmissingdir=\"false\""));
        for (String retired : List.of("audio/parity/**", "audio/nuked-opn2/port/s1-*.txt.gz",
                "audio/nuked-opn2/port/s2-*.txt.gz", "audio/nuked-opn2/port/s3k-*.txt.gz",
                "audio/nuked-opn2/port/expected.txt")) {
            assertTrue(pom.contains("<include name=\"" + retired + "\"/>"),
                    "existing build trees must retire copied game references: " + retired);
        }
    }

    @Test
    void exhaustiveFbzRoutesHaveAnExplicitLane() throws Exception {
        Document pom = parsePom("pom.xml");
        assertTrue(property(pom, "surefire.excludedGroups").contains("fbz-route"));
        Element smoke = profileById(pom, "smoke");
        assertTrue(smoke.getElementsByTagName("surefire.excludedGroups").item(0)
                .getTextContent().contains("fbz-route"));
        Element routes = profileById(pom, "fbz-routes");
        assertNotNull(routes);
        assertEquals("fbz-route", routes.getElementsByTagName("groups").item(0)
                .getTextContent().trim());
        assertFalse(routes.getElementsByTagName("excludedGroups").item(0)
                .getTextContent().contains("fbz-route"));
    }

    @Test
    void deeperAudioLanesMustBeExplicit() throws Exception {
        Document pom = parsePom("pom.xml");
        String excluded = property(pom, "surefire.excludedGroups");
        assertTrue(excluded.contains("audio-reference"));
        assertTrue(excluded.contains("audio-stress"));
        assertTrue(excluded.contains("audio-local-wave"));
        for (String lane : List.of("audio-reference", "audio-stress", "audio-local-wave")) {
            Element profile = profileById(pom, lane);
            assertNotNull(profile);
            assertEquals(lane, profile.getElementsByTagName("groups").item(0).getTextContent().trim());
            assertFalse(profile.getElementsByTagName("excludedGroups").item(0)
                    .getTextContent().contains(lane), "explicit lane must actually execute");
        }
    }

    @Test
    void ordinarySurefireShouldUseSharedAlphabeticalRunOrder() throws Exception {
        Document pom = parsePom("pom.xml");
        Element projectProperties = directChild(pom.getDocumentElement(), "properties");
        Element sharedRunOrder = directChild(projectProperties, "surefire.runOrder");
        assertTrue(sharedRunOrder != null,
                "pom.xml must expose the shared Surefire run-order property");
        assertEquals("alphabetical", sharedRunOrder.getTextContent().trim(),
                "ordinary test order must be reproducible across worktrees");

        Element build = directChild(pom.getDocumentElement(), "build");
        Element plugins = directChild(build, "plugins");
        Element surefire = directChildWithText(plugins, "plugin", "artifactId",
                "maven-surefire-plugin");
        Element configuration = directChild(surefire, "configuration");
        Element configuredRunOrder = directChild(configuration, "runOrder");
        assertTrue(configuredRunOrder != null,
                "default Surefire execution must configure a deterministic run order");
        assertEquals("${surefire.runOrder}", configuredRunOrder.getTextContent().trim(),
                "default Surefire execution must consume the shared run-order property");

        NodeList pluginsInPom = pom.getElementsByTagName("plugin");
        for (int i = 0; i < pluginsInPom.getLength(); i++) {
            Element plugin = (Element) pluginsInPom.item(i);
            Element artifactId = directChild(plugin, "artifactId");
            if (artifactId == null
                    || !"maven-surefire-plugin".equals(artifactId.getTextContent().trim())) {
                continue;
            }
            Element pluginConfiguration = directChild(plugin, "configuration");
            assertTrue(pluginConfiguration != null,
                    "every Surefire declaration must have an explicit configuration");
            Element pluginRunOrder = directChild(pluginConfiguration, "runOrder");
            assertTrue(pluginRunOrder != null,
                    "every Surefire execution must configure the shared run order");
            assertEquals("${surefire.runOrder}", pluginRunOrder.getTextContent().trim(),
                    "every Surefire execution must consume the shared run-order property");
        }

        String inventoryGuide = Files.readString(Path.of("tools/testing/README.md"), StandardCharsets.UTF_8);
        String normalizedInventoryGuide = inventoryGuide.replaceAll("\\s+", " ");
        assertTrue(normalizedInventoryGuide.contains(
                        "`surefire.includesFile`, `surefire.argLine`, `surefire.forkCount`, "
                                + "`surefire.reuseForks`, and `surefire.runOrder`"),
                "the inventory guide must list the complete authenticated Surefire property set");
        assertTrue(inventoryGuide.contains("'-Dsurefire.runOrder=alphabetical'"),
                "the copy/paste inventory example must authenticate alphabetical Surefire order");
    }

    /**
     * Every Surefire {@code <forkCount>} in the POM must read the same
     * {@code ${surefire.forkCount}} property, and the name of that property is
     * the only lever that changes fork count on the command line.
     *
     * <p>This exists because {@code -DforkCount=1} silently does nothing:
     * {@code pom.xml} binds {@code <forkCount>} to {@code ${surefire.forkCount}}
     * (default 1, with profile-specific overrides), so a user-supplied
     * {@code forkCount} property is never consulted. Trace measurements were
     * previously taken under that misapprehension and had to
     * be redone; the correction is recorded in
     * {@code docs/status/trace-frontier-log.md}. The failure mode is the same
     * one the fixture alignment guard targets — a knob that reads as set but is
     * not — so this pins the property name and forbids prescriptive
     * documentation from teaching the flag that does nothing.
     */
    @Test
    void surefireForkCountShouldBeOverridableOnlyBySurefireForkCountProperty() throws Exception {
        String file = "pom.xml";
        Document pom = parsePom(file);
        List<String> violations = new ArrayList<>();

        NodeList forkCounts = pom.getElementsByTagName("forkCount");
        if (forkCounts.getLength() == 0) {
            violations.add(file + " defines no Surefire forkCount at all");
        }
        for (int i = 0; i < forkCounts.getLength(); i++) {
            String value = forkCounts.item(i).getTextContent().trim();
            if (!"${surefire.forkCount}".equals(value)) {
                violations.add(file + " binds a Surefire forkCount to '" + value
                        + "'; every one must read ${surefire.forkCount} so that a single"
                        + " documented property controls fork count everywhere");
            }
        }
        if (property(pom, "surefire.forkCount") == null) {
            violations.add(file + " does not define a default surefire.forkCount property");
        }

        // A doc that tells a reader to pass -DforkCount is teaching a no-op.
        // The frontier log is an append-only historical record of what was
        // actually run (including the runs that were wrong), so it is read as
        // evidence rather than instruction and is not rewritten here.
        List<Path> prescriptive = new ArrayList<>();
        for (String root : List.of("docs/agent-workflow", "docs/guide", ".agents", ".claude")) {
            Path base = Path.of(root);
            if (!Files.isDirectory(base)) {
                continue;
            }
            try (Stream<Path> tree = Files.walk(base)) {
                tree.filter(Files::isRegularFile)
                        .filter(candidate -> candidate.toString().endsWith(".md"))
                        // .claude/worktrees/ holds whole checkouts of this repository
                        // created by agent tooling. Their docs are copies of some other
                        // commit's docs, not this tree's instructions, so scanning them
                        // reports violations nobody here can fix (and that a later
                        // checkout resurrects). Only this repository's own docs are
                        // prescriptive.
                        .filter(candidate -> !candidate.toString()
                                .replace('\\', '/').contains("/worktrees/"))
                        .forEach(prescriptive::add);
            }
        }
        for (Path doc : List.of(Path.of("AGENTS.md"), Path.of("AGENTS_S3K.md"))) {
            if (Files.isRegularFile(doc)) {
                prescriptive.add(doc);
            }
        }
        for (Path doc : prescriptive) {
            String text = Files.readString(doc, StandardCharsets.UTF_8);
            if (STALE_FORK_COUNT_FLAG.matcher(text).find()) {
                violations.add(doc.toString().replace('\\', '/')
                        + " prescribes -DforkCount=, which Maven ignores here; use"
                        + " -Dsurefire.forkCount= instead");
            }
        }

        if (!violations.isEmpty()) {
            fail("Surefire fork configuration does not match what the docs can honestly"
                    + " promise:\n  " + String.join("\n  ", new TreeSet<>(violations)));
        }
    }

    @Test
    void supportedDocumentationMustUseQueuedMavenAndExplicitHookBootstrap() throws Exception {
        Path agentsPath = Path.of("AGENTS.md");
        String agents = Files.readString(agentsPath, StandardCharsets.UTF_8);
        List<String> violations = new ArrayList<>();

        // Claude Code loads AGENTS.md only when the project has no CLAUDE.md.
        if (Files.exists(Path.of("CLAUDE.md"))) {
            violations.add("CLAUDE.md must not exist; AGENTS.md is the sole project instruction file");
        }
        if (!agents.contains("tools/testing/install-hooks.sh")
                || !agents.contains("tools/testing/install-hooks.ps1")) {
            violations.add("AGENTS.md does not document explicit hook bootstrap");
        }
        // Local Maven goes through the shared queue wrapper (tools/testing/maven_queue.py),
        // never bare mvn: direct mvn bypasses admission and the worktree slot.
        for (String requiredText : List.of(
                "python3 tools/testing/run_categories.py --list",
                "python3 tools/testing/run_categories.py --base <pre-task-commit> --run",
                "python3 tools/testing/maven_queue.py -Dmse=off package",
                "python3 tools/testing/maven_queue.py -Dmse=off \"-Dtest=TestCollisionLogic\" test",
                "python3 tools/testing/maven_queue.py -Dmse=off -Pguards test -B",
                "Maven output belongs in the current worktree's `target/` directory.",
                "Do not share or\n  copy build trees.",
                "Direct `mvn` bypasses the queue; use the wrapper for local builds/tests.")) {
            if (!agents.contains(requiredText)) {
                violations.add("AGENTS.md does not contain required queued-Maven guidance: "
                        + requiredText);
            }
        }
        for (String script : List.of("tools/testing/install-hooks.sh")) {
            if (!Files.isRegularFile(Path.of(script)) || !Files.isExecutable(Path.of(script))) {
                violations.add(script + " must exist and be executable");
            }
        }
        if (!Files.isRegularFile(Path.of("tools/testing/install-hooks.ps1"))) {
            violations.add("tools/testing/install-hooks.ps1 must exist");
        }
        String hookScript = Files.readString(Path.of("tools/testing/install-hooks.sh"), StandardCharsets.UTF_8);
        String hookPowerShell = Files.readString(Path.of("tools/testing/install-hooks.ps1"), StandardCharsets.UTF_8);
        if (!hookScript.contains("config --local core.hooksPath .githooks")) {
            violations.add("POSIX hook bootstrap does not set core.hooksPath locally");
        }
        if (!hookPowerShell.contains("config --local core.hooksPath .githooks")) {
            violations.add("PowerShell hook bootstrap does not set core.hooksPath locally");
        }

        if (!violations.isEmpty()) {
            fail("supported documentation must describe direct Maven and explicit hook setup:\n  "
                    + String.join("\n  ", new TreeSet<>(violations)));
        }
    }

    @Test
    void activeSourcesMustRejectRetiredSessionProtocol() throws Exception {
        List<String> forbidden = List.of(
                "tools/testing/test-session",
                "TestSessionCoordinator",
                "OPENGGF_TEST_RUN_",
                "OPENGGF_BUILD_DIRECTORY",
                "OPENGGF_TEST_DIAGNOSTICS",
                "OPENGGF_ARTIFACT_ROOT",
                "OPENGGF_DISTRIBUTION_ROOT",
                "OPENGGF_TEST_TMP_ROOT",
                "OPENGGF_TEST_ROOT",
                "OPENGGF_TEST_LOCK_ROOT",
                "OPENGGF_TEST_LWJGL_ROOT_TEMPLATE",
                "OPENGGF_SUREFIRE_ROOT",
                "OPENGGF_SUREFIRE_REPORTS",
                "OPENGGF_TEST_SUREFIRE_ROOT",
                "OPENGGF_TEST_SUREFIRE_REPORTS",
                "OPENGGF_TRACE_ROOT",
                "OPENGGF_TRACE_REPORTS",
                "OPENGGF_TEST_TRACE_ROOT",
                "OPENGGF_TEST_TRACE_REPORTS",
                "agent-scratch",
                "frozen-next-session");
        List<Path> roots = List.of(
                Path.of("src/main"), Path.of("tools/audio"), Path.of("tools/bizhawk"),
                Path.of("tools/testing"), Path.of("pom.xml"), Path.of("dev.sh"),
                Path.of("dev.cmd"), Path.of("run.sh"), Path.of("run.cmd"),
                Path.of(".github/workflows"), Path.of("AGENTS.md"),
                Path.of("README.md"), Path.of("ROADMAP.md"), Path.of("docs/guide"),
                Path.of("docs/agent-workflow"), Path.of(".agents/skills"),
                Path.of(".claude/skills"));
        List<String> violations = new ArrayList<>();
        for (Path root : roots) {
            if (!Files.exists(root)) {
                continue;
            }
            Stream<Path> files = Files.isRegularFile(root)
                    ? Stream.of(root)
                    : Files.walk(root).filter(Files::isRegularFile);
            try (files) {
                files.filter(path -> !path.toString().replace('\\', '/').contains("/worktrees/"))
                        .filter(path -> isTextSource(path))
                        .forEach(path -> {
                            try {
                                String source = Files.readString(path, StandardCharsets.UTF_8);
                                for (String marker : forbidden) {
                                    if (source.contains(marker)) {
                                        violations.add(path.toString().replace('\\', '/')
                                                + " contains retired session marker " + marker);
                                    }
                                }
                            } catch (IOException e) {
                                throw new IllegalStateException("cannot inspect active source " + path, e);
                            }
                        });
            }
        }
        if (!violations.isEmpty()) {
            fail("active code, workflows, and guidance must not depend on retired session tooling:\n  "
                    + String.join("\n  ", new TreeSet<>(violations)));
        }
    }

    @Test
    void retiredAgentIsolationPlanMustBeClearlyHistorical() throws Exception {
        Path plan = Path.of(
                "docs/architecture/designs/2026-08-23-agent-test-isolation-policy-plan.md");
        String text = Files.readString(plan, StandardCharsets.UTF_8);
        List<String> violations = new ArrayList<>();

        if (!text.contains("**Status:** Historical")) {
            violations.add(plan + " is not explicitly classified as historical evidence");
        }
        if (!text.contains("2026-08-27-next-direct-maven-convergence.md")) {
            violations.add(plan + " does not link to the current direct-Maven design");
        }
        if (text.contains("2026-08-23-test-session-isolation-design.md")) {
            violations.add(plan + " still links to the retired test-session design");
        }
        if (!text.contains("Commands and paths below are historical evidence, not active guidance.")) {
            violations.add(plan + " does not bound its retired commands as historical evidence");
        }

        if (!violations.isEmpty()) {
            fail("the retained isolation plan must not masquerade as active workflow guidance:\n  "
                    + String.join("\n  ", new TreeSet<>(violations)));
        }
    }

    @Test
    void traceGuidesMustDescribeOwnerKeyedProfileReports() throws Exception {
        List<String> violations = new ArrayList<>();
        for (Path guide : List.of(
                Path.of("docs/guide/contributing/trace-replay.md"),
                Path.of("docs/guide/contributing/trace-framework-reference.md"))) {
            String text = Files.readString(guide, StandardCharsets.UTF_8);
            if (!text.contains(
                    "target/trace-reports/<profile>/<logical-key>-<lane>-<owner-hash>.json")) {
                violations.add(guide + " does not document the owner-keyed physical layout");
            }
            for (String stale : List.of(
                    "<manifest.trace_reports>",
                    "<game>_<zone><act>_report.json",
                    "s3k_aiz1_report.json",
                    "s3k_cnz1_report.json")) {
                if (text.contains(stale)) {
                    violations.add(guide + " still presents a flat report path: " + stale);
                }
            }
        }

        if (!violations.isEmpty()) {
            fail("trace guidance must match profile-scoped owner-keyed report publication:\n  "
                    + String.join("\n  ", new TreeSet<>(violations)));
        }
    }

    private static boolean isTextSource(Path path) {
        String name = path.getFileName().toString().toLowerCase(Locale.ROOT);
        return !List.of(".png", ".jpg", ".jpeg", ".gif", ".bmp", ".ico", ".wav", ".mp3",
                ".gen", ".bin", ".zip", ".gz", ".jar", ".so", ".dll", ".dylib", ".pyc",
                ".ttf", ".otf", ".ttc", ".woff", ".woff2").stream()
                .anyMatch(name::endsWith);
    }

    @Test
    void traceReplayProfileShouldExcludeDiagnosticTraceProbes() throws Exception {
        String file = "pom.xml";
        Document pom = parsePom(file);
        Element profile = profileById(pom, "trace-replay");
        List<String> violations = new ArrayList<>();

        if (profile == null) {
            violations.add(file + " does not define the trace-replay profile");
        } else {
            List<String> excludes = textValues(profile, "exclude");
            for (String diagnosticExclude : TRACE_REPLAY_DIAGNOSTIC_EXCLUDES) {
                if (!excludes.contains(diagnosticExclude)) {
                    violations.add(file + " trace-replay profile does not exclude " + diagnosticExclude);
                }
            }
        }

        if (!violations.isEmpty()) {
            fail("trace-replay should not select diagnostic Debug*/Probe tests by default:\n  "
                    + String.join("\n  ", new TreeSet<>(violations)));
        }
    }

    @Test
    void traceReplayProfileShouldNotUseBroadTraceIncludeWithoutDiagnosticExcludes() throws Exception {
        String file = "pom.xml";
        Document pom = parsePom(file);
        Element profile = profileById(pom, "trace-replay");
        List<String> violations = new ArrayList<>();

        if (profile == null) {
            violations.add(file + " does not define the trace-replay profile");
        } else {
            List<String> includes = textValues(profile, "include");
            List<String> excludes = textValues(profile, "exclude");
            boolean hasBroadTraceInclude = includes.contains("**/tests/trace/**/*.java");
            boolean hasAllDiagnosticExcludes = excludes.containsAll(TRACE_REPLAY_DIAGNOSTIC_EXCLUDES);
            if (hasBroadTraceInclude && !hasAllDiagnosticExcludes) {
                violations.add(file + " trace-replay profile uses the broad trace include without diagnostic excludes");
            }
        }

        if (!violations.isEmpty()) {
            fail("trace-replay broad includes must be paired with diagnostic test excludes:\n  "
                    + String.join("\n  ", new TreeSet<>(violations)));
        }
    }

    /**
     * Structural guards are the invariants no trace fixture can prove, so a
     * guard that stops being run stops being enforced without anything going
     * red. That happened: {@code TestS1S2PlcComparisonOnlyGuard} lives in
     * {@code com.openggf.trace}, not {@code com.openggf.tests.trace}, so the
     * trace-replay profile's {@code **}{@code /tests/trace/**} include never
     * selected it, and it sat red on develop while every gate reported green.
     *
     * <p>The guards profile selects by name convention rather than by path,
     * and this checks that the convention actually covers what is on disk. It
     * enumerates the guard sources from the filesystem and evaluates the
     * profile's patterns from {@code pom.xml}; neither side is derived from
     * the other, so adding a guard under a path or name the profile misses
     * fails here.
     */
    @Test
    void mandatoryJavaPackagingExecutionsUseMavensRuntime() throws Exception {
        Document pom = parsePom("pom.xml");
        for (String id : List.of("prepare-mod-testkit", "prepare-openggf-mod-sdk",
                "verify-openggf-mod-sdk-artifacts")) {
            NodeList executions = pom.getElementsByTagName("execution");
            boolean found = false;
            for (int index = 0; index < executions.getLength(); index++) {
                Element execution = (Element) executions.item(index);
                if (!id.equals(execution.getElementsByTagName("id").item(0).getTextContent())) {
                    continue;
                }
                assertEquals("${java.home}/bin/java",
                        execution.getElementsByTagName("executable").item(0).getTextContent(),
                        id + " must not run classfile 69 on a different PATH JVM");
                found = true;
            }
            assertTrue(found, "missing mandatory packaging execution " + id);
        }
    }

    @Test
    void everyGuardTestClassIsSelectedByTheGuardsProfile() throws Exception {
        Document pom = parsePom("pom.xml");
        Element guards = profileById(pom, "guards");
        assertTrue(guards != null, "pom.xml does not define the guards profile");

        List<String> includes = textValues(guards, "include");
        List<String> excludes = textValues(guards, "exclude");
        assertFalse(includes.isEmpty(), "the guards profile declares no includes");
        assertTrue(excludes.isEmpty(),
                "the guards profile must not exclude anything - an exclude is how a "
                        + "guard silently stops being run; excludes were " + excludes);

        List<String> violations = new ArrayList<>();
        for (String source : guardTestSources()) {
            if (includes.stream().noneMatch(pattern -> antMatches(pattern, source))) {
                violations.add(source + " is not selected by the guards profile");
            }
        }
        if (!violations.isEmpty()) {
            fail("every guard test class must be selected by -Pguards:\n  "
                    + String.join("\n  ", new TreeSet<>(violations)));
        }
    }

    /**
     * Proves the two push-reachability predicates actually disagree, so a job
     * condition cannot satisfy both and slip past every branch of
     * {@link #ciAndReleaseTriggersShouldMatchTheBranchPolicy()}.
     *
     * <p>They could: {@code conditionExcludesPush} read
     * {@code github.event_name != 'push'} as a substring, so the
     * integration-branch pin -- which contains that substring and then adds
     * {@code || github.ref == 'refs/heads/develop'} -- was reported as
     * excluding pushes. Moving a nine-minute job back onto develop pushes
     * passed both guards silently.
     */
    @Test
    void pushReachabilityPredicatesMustDisagree() {
        String pinned = "github.event_name != 'push' || github.ref == 'refs/heads/develop'"
                + " || github.ref == 'refs/heads/master'";
        assertTrue(conditionPinsPushToIntegrationBranches(pinned));
        assertFalse(conditionExcludesPush(pinned),
                "a condition that still runs on develop pushes must not read as push-free");

        String excluded = "github.event_name != 'push'";
        assertTrue(conditionExcludesPush(excluded));
        assertFalse(conditionPinsPushToIntegrationBranches(excluded));

        String dispatchOnly = "github.event_name == 'workflow_dispatch'";
        assertTrue(conditionExcludesPush(dispatchOnly));
        assertFalse(conditionPinsPushToIntegrationBranches(dispatchOnly));

        String reachable = "github.event_name == 'pull_request' || github.event_name == 'push'";
        assertFalse(conditionExcludesPush(reachable));
        assertFalse(conditionPinsPushToIntegrationBranches(reachable));
    }

    /**
     * Proves the pattern matcher above can actually reject, so the coverage
     * check cannot pass by matching everything. A guard named outside the
     * convention, or parked under a path the profile does not reach, must be
     * reported rather than quietly admitted.
     */
    @Test
    void guardSelectionMatcherRejectsClassesOutsideTheConvention() {
        assertTrue(antMatches("**/Test*Guard*.java", "com/openggf/trace/TestS1S2PlcComparisonOnlyGuard.java"));
        assertTrue(antMatches("**/Test*Guard.java", "com/openggf/tests/TestBuildToolingGuard.java"));
        assertFalse(antMatches("**/Test*Guard*.java", "com/openggf/tests/GuardTest.java"));
        assertFalse(antMatches("**/Test*Guard*.java", "com/openggf/tests/TestSomethingElse.java"));
        assertTrue(isGuardTestClassName("TestNoServicesInObjectConstructors.java"));
        assertTrue(isGuardTestClassName("TestArchUnitRules.java"));
        assertFalse(isGuardTestClassName("TestSonic2Rng.java"));
        assertFalse(isGuardTestClassName("ObjectGuardSourceScanner.java"));
        assertFalse(antMatches("**/tests/trace/**/*.java", "com/openggf/trace/TestS1S2PlcComparisonOnlyGuard.java"));
    }

    /**
     * The guards profile must exist as its own blocking CI job that invokes
     * Maven directly, and run as part of full CI: non-draft pull requests and
     * manual dispatch.
     *
     * <p>Guards are deliberately not part of basic develop/next push CI: nine
     * minutes of guards on every merge to develop was mail nobody read.
     * {@link #ciAndReleaseTriggersShouldMatchTheBranchPolicy()} keeps them off
     * the push path; release.yml runs them again before publishing.
     *
     * <p>The exposure this leaves is real: a structural guard can go red on a
     * direct develop push and stay red until a pull request, a manual dispatch
     * or the master release runs it. {@code smoke} will not catch it, because
     * the default Surefire execution excludes the guard classes by name
     * convention (98f5fe5af left three red that way).
     */
    @Test
    void ciShouldRunTheGuardsProfileAsABlockingJob() throws Exception {
        String workflow = Files.readString(Path.of(".github/workflows/ci.yml"));
        List<String> violations = new ArrayList<>();

        Map<String, String> jobs = yamlJobBlocks(workflow);
        String guardJob = jobs.get("guards");
        if (guardJob == null) {
            violations.add(".github/workflows/ci.yml does not define a guards job");
        } else {
            if (!guardJob.contains("-Pguards")) {
                violations.add(".github/workflows/ci.yml guards job does not run mvn -Pguards");
            }
            if (!guardJob.contains("run: mvn -Dmse=off -Pguards test -B")) {
                violations.add(".github/workflows/ci.yml guards job does not invoke Maven directly");
            }
            if (guardJob.contains("test-session.sh")) {
                violations.add(".github/workflows/ci.yml guards job still invokes the retired wrapper");
            }
            if (guardJob.contains("continue-on-error: true")) {
                violations.add(".github/workflows/ci.yml guards job is non-blocking, so a red guard"
                        + " reports green");
            }
            if (!FULL_CI_JOB_CONDITION.equals(yamlJobCondition(guardJob))) {
                violations.add(".github/workflows/ci.yml guards job must run exactly on full CI: "
                        + FULL_CI_JOB_CONDITION);
            }
        }

        if (!violations.isEmpty()) {
            fail("the structural guard job must stay direct and blocking:\n  "
                    + String.join("\n  ", new TreeSet<>(violations)));
        }
    }

    @Test
    void traceChaserBoundaryCiJobsShouldProvisionLua54() throws Exception {
        Map<String, String> ciJobs = yamlJobBlocks(
                Files.readString(Path.of(".github/workflows/ci.yml")));
        Map<String, String> releaseJobs = yamlJobBlocks(
                Files.readString(Path.of(".github/workflows/release.yml")));

        String guards = ciJobs.get("guards");
        assertNotNull(guards, ".github/workflows/ci.yml is missing job guards");
        assertTrue(guards.contains("LUA_BIN: lua5.4"),
                "CI guards job must select the pinned Lua executable");
        assertTrue(guards.contains("Install Lua 5.4"),
                "CI guards job must install Lua before Maven");
        assertTrue(guards.contains("sudo apt-get install --yes lua5.4"),
                "CI guards job must install the selected Lua package");
        assertTrue(guards.contains("assert(_VERSION == \"Lua 5.4\")"),
                "CI guards job must verify the installed Lua version");
        assertTrue(guards.indexOf("Install Lua 5.4") < guards.indexOf("mvn -Dmse=off"),
                "CI guards job must install Lua before running Maven");

        String releaseTest = releaseJobs.get("test");
        assertNotNull(releaseTest, ".github/workflows/release.yml is missing test job");
        assertTrue(releaseTest.contains("LUA_BIN: lua5.4"),
                "release test job must select the pinned Lua executable");
        assertTrue(releaseTest.contains("Verify Lua 5.4"),
                "release test job must preflight Lua before Maven");
        assertTrue(releaseTest.contains("command -v \"$LUA_BIN\""),
                "release test job must require its configured Lua executable");
        assertTrue(releaseTest.contains("assert(_VERSION == \"Lua 5.4\")"),
                "release test job must verify the configured Lua version");
        assertTrue(releaseTest.indexOf("Verify Lua 5.4")
                        < releaseTest.indexOf("mvn -Dmse=off -Pfull-suite test -B"),
                "release test job must verify Lua before running Maven");

        String boundaryGuard = Files.readString(Path.of(
                "src/test/java/com/openggf/tests/TestTraceChaserBoundaryGuard.java"));
        assertTrue(boundaryGuard.contains("System.getenv().getOrDefault(\"LUA_BIN\", \"lua\")"),
                "TraceChaser Lua guard must consume the CI-selected executable");
    }

    private static List<String> guardTestSources() throws Exception {
        Path root = Path.of("src", "test", "java");
        try (Stream<Path> sources = Files.walk(root)) {
            return sources
                    .filter(Files::isRegularFile)
                    .map(path -> root.relativize(path).toString().replace('\\', '/'))
                    .filter(path -> path.endsWith(".java"))
                    .filter(path -> isGuardTestClassName(
                            path.substring(path.lastIndexOf('/') + 1)))
                    .sorted()
                    .toList();
        }
    }

    /**
     * The three naming conventions structural guards use. {@code Test*Guard*}
     * is the current one; {@code TestNo*} is the older prohibition form that
     * carries hard rules 5 and 6 ({@code TestNoServicesInObjectConstructors},
     * {@code TestNoDirectMapMutationsInGameplay}); {@code TestArchUnit*} holds
     * the ArchUnit rule sets. All three must be selected by the guards
     * profile, so a new guard following any of them is picked up without
     * anyone remembering to add it.
     *
     * <p>Only {@code Test}-prefixed classes: same-named helpers (source
     * scanners, shared fixtures) carry no assertions and are not run directly.
     */
    private static boolean isGuardTestClassName(String name) {
        if (!name.startsWith("Test")) {
            return false;
        }
        return name.contains("Guard")
                || name.startsWith("TestNo")
                || name.startsWith("TestArchUnit");
    }

    /** Ant-style path matching for the surefire include patterns in {@code pom.xml}. */
    private static boolean antMatches(String pattern, String path) {
        StringBuilder regex = new StringBuilder();
        for (int i = 0; i < pattern.length(); i++) {
            char c = pattern.charAt(i);
            if (c == '*' && i + 1 < pattern.length() && pattern.charAt(i + 1) == '*') {
                if (i + 2 < pattern.length() && pattern.charAt(i + 2) == '/') {
                    regex.append("(?:[^/]+/)*");
                    i += 2;
                } else {
                    regex.append(".*");
                    i++;
                }
            } else if (c == '*') {
                regex.append("[^/]*");
            } else if (c == '?') {
                regex.append("[^/]");
            } else {
                regex.append(Pattern.quote(String.valueOf(c)));
            }
        }
        return path.matches(regex.toString());
    }

    /**
     * Every non-draft pull request -- release PRs into master included -- runs
     * ci-pr branch policy in ci.yml, and every master push runs ci-push in
     * release.yml before anything is published.
     */
    @Test
    void branchPolicyShouldRunOnPullRequestsAndMasterPushes() throws Exception {
        String workflow = Files.readString(Path.of(".github/workflows/release.yml"));
        String ciPolicy = yamlJobBlocks(normalizeLineEndings(
                Files.readString(Path.of(".github/workflows/ci.yml")))).getOrDefault("policy", "");
        List<String> violations = new ArrayList<>();

        if (!ciPolicy.contains(".githooks/validate-policy.sh ci-pr")) {
            violations.add(".github/workflows/ci.yml policy job does not run validate-policy.sh ci-pr for pull requests");
        }
        if (!ciPolicy.contains("fetch-depth: 0")) {
            violations.add(".github/workflows/ci.yml policy checkout must use fetch-depth: 0 for commit range validation");
        }
        if (!"github.event_name == 'pull_request' && !github.event.pull_request.draft && github.event.action != 'closed'"
                .equals(yamlJobCondition(ciPolicy))) {
            violations.add(".github/workflows/ci.yml policy job must run on every open non-draft pull request");
        }
        if (!workflow.contains("Validate branch policy (push)")) {
            violations.add(".github/workflows/release.yml does not validate branch policy on direct master pushes");
        }
        if (!workflow.contains(".githooks/validate-policy.sh ci-push")) {
            violations.add(".github/workflows/release.yml does not run validate-policy.sh ci-push for direct master pushes");
        }
        if (!workflow.contains("fetch-depth: 0")) {
            violations.add(".github/workflows/release.yml push validation does not fetch full cutover history");
        }
        if (workflow.contains("\"refs/remotes/origin/${{ github.ref_name }}\"")) {
            violations.add(".github/workflows/release.yml still supplies a peer-influenced pushed remote ref");
        }

        if (!violations.isEmpty()) {
            fail("pull requests and master pushes must not bypass branch policy validation:\n  "
                    + String.join("\n  ", new TreeSet<>(violations)));
        }
    }

    /**
     * Develop and next pushes run ci-push policy in push-policy.yml, outside
     * integration-smoke.yml's cancelling concurrency group, and every push check (master too)
     * validates from the last successful check rather than its own event base,
     * so a superseded or failed run cannot leave its commits unvalidated.
     */
    @Test
    void pushPolicyShouldRevalidateFromTheLastSuccessfulCheck() throws Exception {
        String pushPolicy = normalizeLineEndings(Files.readString(Path.of(".github/workflows/push-policy.yml")));
        String release = normalizeLineEndings(Files.readString(Path.of(".github/workflows/release.yml")));
        List<String> violations = new ArrayList<>();

        String triggers = workflowTriggers(pushPolicy);
        if (!workflowTriggerEvents(triggers).equals(List.of("push"))
                || !yamlIndentedBlock(triggers, "  push:", 2).stripTrailing().equals(
                        "  push:\n    branches:\n      - develop\n      - next")) {
            violations.add(".github/workflows/push-policy.yml must trigger on develop and next pushes only");
        }
        if (!pushPolicy.contains("  group: push-policy-${{ github.ref }}\n  cancel-in-progress: false\n")) {
            violations.add(".github/workflows/push-policy.yml must let a running check finish");
        }
        String job = yamlJobBlocks(pushPolicy).getOrDefault("policy", "");
        if (!job.contains("fetch-depth: 0")) {
            violations.add(".github/workflows/push-policy.yml must fetch full history and master");
        }
        if (!job.contains("actions: read") || !release.contains("      actions: read\n")) {
            violations.add("push policy jobs need actions: read to find the last successful check");
        }
        if (!job.contains("--workflow push-policy.yml --branch \"$REF_NAME\"")
                || !job.contains("--floor-ref refs/remotes/origin/master")
                || !job.contains("bash .githooks/validate-policy.sh ci-push \"$base\" \"$GITHUB_SHA\" \"$REF_NAME\"")) {
            violations.add(".github/workflows/push-policy.yml must validate ci-push from the resolved base");
        }
        if (job.contains("continue-on-error: true")) {
            violations.add(".github/workflows/push-policy.yml policy job is non-blocking");
        }
        String releasePolicy = yamlJobBlocks(release).getOrDefault("policy", "");
        if (!releasePolicy.contains("--workflow release.yml --job policy --branch \"$REF_NAME\"")
                || !releasePolicy.contains("bash .githooks/validate-policy.sh ci-push \"$base\" \"$GITHUB_SHA\" \"$REF_NAME\"")
                || releasePolicy.contains("ci-push \"${{ github.event.before }}\"")) {
            violations.add(".github/workflows/release.yml must validate ci-push from the last successful policy job");
        }

        if (!violations.isEmpty()) {
            fail("push policy must re-cover superseded and failed runs:\n  "
                    + String.join("\n  ", new TreeSet<>(violations)));
        }
    }

    @Test
    void modApiDestinationValidationShouldCoverEveryPullRequestAndPushTestPath() throws Exception {
        String ci = normalizeLineEndings(Files.readString(CI_WORKFLOW));
        String smoke = normalizeLineEndings(Files.readString(INTEGRATION_SMOKE_WORKFLOW));
        String release = normalizeLineEndings(Files.readString(Path.of(".github/workflows/release.yml")));
        List<String> violations = new ArrayList<>();

        // Pull requests to release branches check their base. Feature-stack and
        // manual runs make no release destination claim. Pushes check their own ref.
        assertPullRequestMavenDestinations(
                workflowStep(ci, "Run tests (pull request)"), ".github/workflows/ci.yml", violations);
        assertDestinationAwareMavenStep(smoke, ".github/workflows/integration-smoke.yml", "Run smoke suite (push)",
                "github.event_name == 'push'", "github.ref_name", violations);
        assertMavenStepOmitsDestination(ci, ".github/workflows/ci.yml", "Run tests (manual)",
                violations);

        assertDestinationAwareMavenStep(release, ".github/workflows/release.yml", "Run tests (push)",
                "github.event_name == 'push'", "github.ref_name", violations);
        for (String step : List.of("Run tests (manual)", "Run tests with ROM fixtures",
                "Run trace replay policy tests")) {
            assertMavenStepOmitsDestination(release, ".github/workflows/release.yml", step, violations);
        }
        assertEveryEventGatedMavenTestHasDestination(ci, ".github/workflows/ci.yml", violations);
        assertEveryEventGatedMavenTestHasDestination(smoke, ".github/workflows/integration-smoke.yml", violations);
        assertEveryEventGatedMavenTestHasDestination(release, ".github/workflows/release.yml", violations);

        if (!violations.isEmpty()) {
            fail("Mod API destination validation must be explicit on every PR/push broad-test path:\n  "
                    + String.join("\n  ", new TreeSet<>(violations)));
        }
    }

    @Test
    void releaseWorkflowShouldRunTraceReplayPolicyProfile() throws Exception {
        String workflow = Files.readString(Path.of(".github/workflows/release.yml"));
        List<String> violations = new ArrayList<>();

        if (!workflow.contains("-Ptrace-replay")) {
            violations.add(".github/workflows/release.yml does not run the trace-replay profile during release validation");
        }
        if (!workflow.contains("Run trace replay policy tests")) {
            violations.add(".github/workflows/release.yml should name the trace policy step explicitly");
        }

        if (!violations.isEmpty()) {
            fail("release validation must exercise the trace replay policy profile, not only the default suite:\n  "
                    + String.join("\n  ", new TreeSet<>(violations)));
        }
    }

    @Test
    void releaseWorkflowShouldRequireRomPathsForTraceReplay() throws Exception {
        String workflow = Files.readString(Path.of(".github/workflows/release.yml"));
        List<String> violations = new ArrayList<>();

        if (!workflow.contains("Verify trace replay ROM paths")) {
            violations.add(".github/workflows/release.yml does not fail early when release trace ROM paths are missing");
        }
        if (!workflow.contains("SONIC1_ROM_PATH")) {
            violations.add(".github/workflows/release.yml does not expose a Sonic 1 ROM path for trace replay");
        }
        if (!workflow.contains("SONIC2_ROM_PATH")) {
            violations.add(".github/workflows/release.yml does not expose a Sonic 2 ROM path for trace replay");
        }
        if (!workflow.contains("S3K_ROM_PATH")) {
            violations.add(".github/workflows/release.yml does not expose an S3K ROM path for trace replay");
        }
        if (!workflow.contains("-Dsonic1.rom.path=\"${SONIC1_ROM_PATH}\"")) {
            violations.add(".github/workflows/release.yml does not pass the Sonic 1 ROM path into Maven");
        }
        if (!workflow.contains("-Dsonic2.rom.path=\"${SONIC2_ROM_PATH}\"")) {
            violations.add(".github/workflows/release.yml does not pass the Sonic 2 ROM path into Maven");
        }
        if (!workflow.contains("-Ds3k.rom.path=\"${S3K_ROM_PATH}\"")) {
            violations.add(".github/workflows/release.yml does not pass the S3K ROM path into Maven");
        }

        if (!violations.isEmpty()) {
            fail("release trace replay validation must require explicit ROM-backed inputs:\n  "
                    + String.join("\n  ", new TreeSet<>(violations)));
        }
    }

    @Test
    void forgejoOverflowRunnersShouldReceiveCiButNeverReleaseOrPublishingJobs() throws Exception {
        Path workflows = Path.of(".github/workflows");
        String policyRunner = "runs-on: ${{ github.server_url == 'https://github.com'"
                + " && 'ubuntu-latest' || 'openggf-ci-linux' }}";
        String mavenRunner = "runs-on: ${{ github.server_url == 'https://github.com'"
                + " && 'ubuntu-latest' || 'openggf-ci-maven' }}";
        Map<String, String> ci = yamlJobBlocks(Files.readString(workflows.resolve("ci.yml")));
        Map<String, String> smoke = yamlJobBlocks(Files.readString(workflows.resolve("integration-smoke.yml")));

        assertTrue(ci.get("policy").contains(policyRunner));
        assertTrue(Files.readString(workflows.resolve("push-policy.yml")).contains(policyRunner));
        for (String job : List.of("guards", "test")) {
            assertTrue(ci.get(job).contains(mavenRunner), job);
        }
        assertTrue(smoke.get("smoke").contains(mavenRunner), "smoke");
        assertTrue(Files.readString(workflows.resolve("creator-kit.yml")).contains(mavenRunner));
        // Publishing jobs stay on ubuntu-latest, which only the VPS runner advertises.
        assertTrue(smoke.get("deploy-multiplayer").contains("runs-on: ubuntu-latest"));
        String release = Files.readString(workflows.resolve("release.yml"));
        assertFalse(release.contains("openggf-ci-linux"));
        assertFalse(release.contains("openggf-ci-maven"));
    }

    @Test
    void pullRequestWorkflowsShouldCancelAndSkipMergedOrClosedPullRequests() throws Exception {
        Path workflows = Path.of(".github/workflows");
        String ci = normalizeLineEndings(Files.readString(workflows.resolve("ci.yml")));
        String creatorKit = normalizeLineEndings(Files.readString(workflows.resolve("creator-kit.yml")));
        List<String> violations = new ArrayList<>();

        for (Map.Entry<String, String> entry : Map.of(
                ".github/workflows/ci.yml", ci,
                ".github/workflows/creator-kit.yml", creatorKit).entrySet()) {
            String name = entry.getKey();
            String workflow = entry.getValue();
            String pullRequestTrigger = yamlIndentedBlock(workflowTriggers(workflow), "  pull_request:", 2);
            if (!pullRequestTrigger.contains("types: [opened, synchronize, reopened, ready_for_review, closed]")) {
                violations.add(name + " pull_request trigger must include closed so closing/merging cancels queued runs");
            }
            if (!workflow.contains("  cancel-in-progress: true\n")) {
                violations.add(name + " must cancel in-progress runs in its concurrency group");
            }
        }
        Map<String, String> ciJobs = yamlJobBlocks(ci);
        for (String job : List.of("policy", "guards", "test")) {
            String body = ciJobs.getOrDefault(job, "");
            int checkIndex = body.indexOf("id: pr_state");
            int checkoutIndex = body.indexOf("actions/checkout@v4");
            if (checkIndex < 0 || checkoutIndex < 0 || checkIndex > checkoutIndex
                    || !body.contains("\"User-Agent\":")) {
                violations.add(".github/workflows/ci.yml " + job
                        + " must check live PR open/merged state with an explicit User-Agent before checkout");
            }
        }
        String kitJob = yamlJobBlocks(creatorKit).getOrDefault("creator-kit", "");
        if (!kitJob.contains("github.event.action != 'closed'")) {
            violations.add(".github/workflows/creator-kit.yml creator-kit job must skip the closed event itself");
        }
        int kitCheckIndex = kitJob.indexOf("id: pr_state");
        int kitCheckoutIndex = kitJob.indexOf("actions/checkout@v4");
        if (kitCheckIndex < 0 || kitCheckoutIndex < 0 || kitCheckIndex > kitCheckoutIndex
                || !kitJob.contains("\"User-Agent\":")) {
            violations.add(".github/workflows/creator-kit.yml creator-kit must check live PR open/merged state"
                    + " with an explicit User-Agent before checkout");
        }

        if (!violations.isEmpty()) {
            fail("pull request workflows must not waste runner capacity on merged/closed PRs:\n  "
                    + String.join("\n  ", new TreeSet<>(violations)));
        }
    }

    @Test
    void nativeReleaseBuildsShouldUseHostedValidationWithoutPrivateFixtures() throws Exception {
        String workflow = Files.readString(Path.of(".github/workflows/release.yml"));
        Map<String, String> jobs = yamlJobBlocks(workflow);
        String test = jobs.get("test");
        assertNotNull(test);
        assertTrue(test.contains("runs-on: ubuntu-latest"));
        assertTrue(test.contains("mvn -Dmse=off -Pfull-suite test -B"));
        assertTrue(test.contains("mvn -Dmse=off -Pguards test -B"));
        assertTrue(test.contains("sudo apt-get install --yes lua5.4"));
        assertFalse(test.contains("ROM_PATH"));
        assertFalse(test.contains("self-hosted"));
        assertFalse(test.contains("continue-on-error"));
        for (String name : List.of("build", "universal-jar")) {
            String build = jobs.get(name);
            assertTrue(build.contains("needs: test"), name);
            assertFalse(build.contains("rom-validation"), name);
        }
        for (String os : List.of("windows-latest", "macos-15", "ubuntu-latest")) {
            assertTrue(jobs.get("build").contains("\"os\":\"" + os + "\""), os);
        }
        assertFalse(jobs.get("build").contains("macos-15-intel"),
                "GraalVM 25 native macOS builds require Apple Silicon");
        assertTrue(jobs.get("rom-validation").contains(
                "if: github.event_name == 'workflow_dispatch' && inputs.validate_roms"));
        assertTrue(workflow.contains("default: false"));
    }

    @Test
    void releaseWorkflowShouldRunBroadTestsWithRomFixturesAfterPathVerification() throws Exception {
        String workflow = yamlJobBlocks(Files.readString(Path.of(".github/workflows/release.yml"))).get("rom-validation");
        assertNotNull(workflow);
        List<String> violations = new ArrayList<>();

        if (!normalizeLineEndings(workflow).contains("runs-on: [self-hosted, release-fixtures]")) {
            violations.add(".github/workflows/release.yml ROM validation job must run on the configured fixture runner");
        }
        int verifyIndex = workflow.indexOf("Verify trace replay ROM paths");
        int broadTestIndex = workflow.indexOf("Run tests");
        if (verifyIndex < 0 || broadTestIndex < 0 || verifyIndex > broadTestIndex) {
            violations.add(".github/workflows/release.yml must verify ROM paths before the broad test suite");
        }
        if (!workflow.contains("mvn -Dmse=off -Pfull-suite test -B")) {
            violations.add(".github/workflows/release.yml broad test run must disable Maven Silent Extension");
        }
        if (!workflow.contains("-Dsonic1.rom.path=\"${SONIC1_ROM_PATH}\"")) {
            violations.add(".github/workflows/release.yml broad test run must receive the Sonic 1 ROM path");
        }
        if (!workflow.contains("-Dsonic2.rom.path=\"${SONIC2_ROM_PATH}\"")) {
            violations.add(".github/workflows/release.yml broad test run must receive the Sonic 2 ROM path");
        }
        if (!workflow.contains("-Ds3k.rom.path=\"${S3K_ROM_PATH}\"")) {
            violations.add(".github/workflows/release.yml broad test run must receive the S3K ROM path");
        }

        if (!violations.isEmpty()) {
            fail("release validation must run default tests against the same verified ROM fixtures:\n  "
                    + String.join("\n  ", new TreeSet<>(violations)));
        }
    }

    @Test
    void releaseWorkflowShouldRunStructuralGuardsInTheirOwnJvm() throws Exception {
        String workflow = Files.readString(Path.of(".github/workflows/release.yml"));
        List<String> violations = new ArrayList<>();

        if (!workflow.contains("Run structural guards in a fresh JVM")) {
            violations.add(".github/workflows/release.yml does not name the fresh structural-guard JVM step");
        }
        if (!workflow.contains("run: mvn -Dmse=off -Pguards test -B")) {
            violations.add(".github/workflows/release.yml does not run -Pguards directly");
        }

        if (!violations.isEmpty()) {
            fail("release validation must keep structural guards in a fresh Maven JVM:\n  "
                    + String.join("\n  ", new TreeSet<>(violations)));
        }
    }

    @Test
    void releaseWorkflowShouldAssertTraceReplayCoverageWasNotSkipped() throws Exception {
        String workflow = Files.readString(Path.of(".github/workflows/release.yml"))
                + Files.readString(Path.of("tools/testing/assert_release_trace_coverage.py"));
        List<String> violations = new ArrayList<>();

        if (!workflow.contains("Assert trace replay coverage")) {
            violations.add(".github/workflows/release.yml does not assert trace replay coverage after running the profile");
        }
        if (!workflow.contains("surefire_dir = Path(\"target/surefire-reports\")")) {
            violations.add(".github/workflows/release.yml does not inspect the target-local surefire report root");
        }
        if (!workflow.contains("com.openggf.tests.trace*TraceReplay.txt")) {
            violations.add(".github/workflows/release.yml does not narrow release coverage to TraceReplay reports");
        }
        if (!workflow.contains("Trace replay profile produced no executed ROM-backed trace tests")) {
            violations.add(".github/workflows/release.yml does not fail when every ROM-backed trace test is absent/skipped");
        }
        if (!workflow.contains("Trace replay skipped tests are release-blocking")) {
            violations.add(".github/workflows/release.yml does not fail on unexpected skipped trace replay tests");
        }
        if (workflow.contains("allowed_skipped_reports")
                || workflow.contains("com.openggf.tests.trace.s3k.TestS3kAizTraceReplay.txt")) {
            violations.add(".github/workflows/release.yml still allowlists skipped S3K AIZ trace replay debt");
        }
        if (!workflow.contains("expected_trace_reports")) {
            violations.add(".github/workflows/release.yml does not derive expected trace reports from source tests");
        }
        if (!workflow.contains("expected_policy_reports")) {
            violations.add(".github/workflows/release.yml does not derive expected reports for the full trace-replay profile surface");
        }
        if (!workflow.contains("src/test/java/com/openggf/tests/trace")) {
            violations.add(".github/workflows/release.yml does not scan the source trace tree for expected reports");
        }
        if (!workflow.contains("source_root.rglob(\"Test*.java\")")) {
            violations.add(".github/workflows/release.yml does not scan every Test*.java selected by the trace-replay profile");
        }
        if (!workflow.contains("TRACE_REPLAY_DIAGNOSTIC_EXCLUDES")) {
            violations.add(".github/workflows/release.yml does not name the diagnostic trace exclusions used by the Maven profile");
        }
        for (String diagnosticExclude : TRACE_REPLAY_DIAGNOSTIC_EXCLUDES) {
            String pythonGlob = diagnosticExclude.replace("**/", "");
            if (!workflow.contains("\"" + pythonGlob + "\"")) {
                violations.add(".github/workflows/release.yml trace coverage assertion does not mirror Maven exclude "
                        + diagnosticExclude);
            }
        }
        if (!workflow.contains("if is_diagnostic_trace_source(source):")) {
            violations.add(".github/workflows/release.yml does not skip diagnostic trace sources before expecting reports");
        }
        if (!workflow.contains("expected_trace_reports.add")) {
            violations.add(".github/workflows/release.yml does not add expected reports from TraceReplay source classes");
        }
        if (!workflow.contains("expected_policy_reports.add")) {
            violations.add(".github/workflows/release.yml does not add expected reports from non-TraceReplay profile classes");
        }
        if (!workflow.contains("missing_expected")) {
            violations.add(".github/workflows/release.yml does not fail when expected trace reports are missing");
        }
        if (workflow.contains("allowed_missing_reports")
                || workflow.contains("TEST-com.openggf.tests.trace.s3k.TestS3kAizTraceReplay.xml")) {
            violations.add(".github/workflows/release.yml still allowlists missing S3K AIZ trace replay reports");
        }
        if (!workflow.contains("Missing expected trace replay reports")) {
            violations.add(".github/workflows/release.yml does not report missing expected trace replay reports");
        }
        if (!workflow.contains("Missing expected trace policy reports")) {
            violations.add(".github/workflows/release.yml does not report missing non-TraceReplay trace policy reports");
        }
        if (!workflow.contains("Expected trace replay report did not execute")) {
            violations.add(".github/workflows/release.yml does not fail when an expected trace report is skipped");
        }

        if (!violations.isEmpty()) {
            fail("release trace validation must prove ROM-backed trace tests actually executed:\n  "
                    + String.join("\n  ", new TreeSet<>(violations)));
        }
    }

    @Test
    void releaseWorkflowShouldMirrorTraceReplayProfileExclusions() throws Exception {
        String workflow = Files.readString(Path.of(".github/workflows/release.yml"))
                + Files.readString(Path.of("tools/testing/assert_release_trace_coverage.py"));
        List<String> violations = new ArrayList<>();

        if (!workflow.contains("TRACE_REPLAY_PROFILE_EXCLUDES")) {
            violations.add(".github/workflows/release.yml does not name release trace profile exclusions");
        }
        for (String exclusion : TRACE_REPLAY_RELEASE_PROFILE_EXCLUDES) {
            if (!workflow.contains("\"" + exclusion + "\"")) {
                violations.add(".github/workflows/release.yml does not mirror trace-replay exclusion "
                        + exclusion);
            }
        }
        if (!workflow.contains("is_release_profile_excluded_source(source)")) {
            violations.add(".github/workflows/release.yml expects reports for trace sources excluded by Maven");
        }

        if (!violations.isEmpty()) {
            fail("release trace evidence must follow the Maven release scope:\n  "
                    + String.join("\n  ", new TreeSet<>(violations)));
        }
    }

    @Test
    void releaseWorkflowShouldClassifyEveryDefaultTestSkip() throws Exception {
        String workflow = Files.readString(Path.of(".github/workflows/release.yml"));
        assertTrue(workflow.contains("python3 tools/testing/classify_surefire_skips.py --reports target/surefire-reports"));
        assertTrue(workflow.contains("--policy tools/testing/release-skip-policy.json"));
        assertTrue(workflow.contains("--capabilities gl=true,"), "release graphics tests must execute");
        assertTrue(workflow.contains("--check-evidence --root ."));
        assertFalse(workflow.contains("RELEASE_OPTIONAL_TEST_SKIPS"), "policy has one reviewed inventory");
    }

    @Test
    void releaseWorkflowShouldCompareTraceDebtAgainstReviewedBaseline() throws Exception {
        String workflow = Files.readString(Path.of(".github/workflows/release.yml"));
        String comparator = Files.readString(Path.of("tools/testing/compare_release_traces.py"));
        assertTrue(workflow.contains("python3 tools/testing/compare_release_traces.py compare"));
        assertTrue(workflow.contains("--expected-baseline"));
        assertTrue(workflow.contains("--expected-candidate"));
        assertTrue(workflow.contains("git merge-base --is-ancestor"));
        assertTrue(workflow.contains("trace_exit=$?"));
        assertTrue(workflow.contains("--exit-code \"$trace_exit\""));
        assertTrue(comparator.contains("base[kind][key] != candidate[kind][key]"),
                "compare complete report payloads including warnings, not only error totals");
        assertFalse(workflow.contains("Trace replay warnings are release-blocking;"));
        assertTrue(Files.readString(Path.of("tools/testing/release-trace-baseline.txt")).trim().matches("[0-9a-f]{40}"));
    }

    @Test
    @Tag("exhaustive-audit")
    void releaseGateToolsShouldRejectCorruptAndChangedEvidence() throws Exception {
        Process process = new ProcessBuilder("python3", "-m", "unittest", "discover", "-s", "tools/testing",
                "-p", "test_*release*.py").redirectErrorStream(true).start();
        String output = new String(process.getInputStream().readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
        assertEquals(0, process.waitFor(), output);
        Process skips = new ProcessBuilder("python3", "-m", "unittest", "discover", "-s", "tools/testing",
                "-p", "test_classify_surefire_skips.py").redirectErrorStream(true).start();
        String skipOutput = new String(skips.getInputStream().readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
        assertEquals(0, skips.waitFor(), skipOutput);
    }

    @Test
    void scheduledDevelopTraceWorkflowMustConsumeOwnerKeyedReports() throws Exception {
        String workflow = Files.readString(TRACE_REPLAY_WORKFLOW);
        List<String> violations = new ArrayList<>();

        assertOwnerKeyedTraceReportConsumer(
                ".github/workflows/trace-replay.yml", workflow, violations);
        for (String required : List.of(
                "--require-clean-profile special-stage",
                "--require-clean-logical-key s2_special_stage_0",
                "--require-clean-lane s2-0",
                "--warning-context develop-blocking")) {
            if (!workflow.contains(required)) {
                violations.add(".github/workflows/trace-replay.yml does not fail closed for the S2 keep-green report: "
                        + required);
            }
        }
        if (workflow.contains("s2_special_stage_0_report.json")
                || workflow.contains("trace_dir.glob(\"*_report.json\")")) {
            violations.add(".github/workflows/trace-replay.yml still consumes flat legacy trace-report names");
        }

        if (!violations.isEmpty()) {
            fail("scheduled develop trace validation must consume exactly the reports Maven publishes:\n  "
                    + String.join("\n  ", new TreeSet<>(violations)));
        }
    }

    @Test
    void traceReportValidatorMustEnforcePayloadAndOwnerEvidence(
            @TempDir Path temporaryDirectory) throws Exception {
        String ownerA = "0123456789abcdef" + "0".repeat(48);
        String ownerB = "fedcba9876543210" + "1".repeat(48);

        Path validRoot = temporaryDirectory.resolve("valid");
        writeTraceReport(validRoot, "special-stage", "s2_special_stage_0", "s2-0",
                ownerA, "{\"error_count\":0,\"warning_count\":0}", null);
        ProcessResult valid = runTraceReportValidator(validRoot, true);
        assertEquals(0, valid.exitCode(), () ->
                "validator rejected valid owner-keyed evidence:\n" + valid.output());

        Path positiveErrorRoot = temporaryDirectory.resolve("positive-error-allowed");
        writeTraceReport(positiveErrorRoot, "trace", "s2_mtz1", "single", ownerA,
                "{\"error_count\":3,\"warning_count\":0}", null);
        ProcessResult positiveError = runTraceReportValidator(positiveErrorRoot, false);
        assertEquals(0, positiveError.exitCode(), () ->
                "general validation must leave positive error certification to trace coverage:\n"
                        + positiveError.output());

        Path safeComponentRoot = temporaryDirectory.resolve("safe-component");
        writeTraceReport(safeComponentRoot, "trace", "logical key/with spaces", "lane",
                ownerA, "{\"error_count\":0,\"warning_count\":0}", null);
        ProcessResult safeComponent = runTraceReportValidator(safeComponentRoot, false);
        assertEquals(0, safeComponent.exitCode(), () ->
                "validator rejected a filename derived with publisher safeComponent rules:\n"
                        + safeComponent.output());

        Path emptyRoot = temporaryDirectory.resolve("empty");
        Files.createDirectories(emptyRoot);
        assertTraceValidatorRejects(runTraceReportValidator(emptyRoot, false),
                "empty", "No owner-keyed trace reports found below");

        Map<String, List<String>> invalidPayloads = new LinkedHashMap<>();
        invalidPayloads.put("malformed-payload", List.of("{", "malformed report JSON"));
        invalidPayloads.put("payload-object", List.of("[]", "payload JSON must be an object"));
        invalidPayloads.put("missing-error", List.of(
                "{\"warning_count\":0}", "missing required error_count"));
        invalidPayloads.put("missing-warning", List.of(
                "{\"error_count\":0}", "missing required warning_count"));
        invalidPayloads.put("negative-error", List.of(
                "{\"error_count\":-1,\"warning_count\":0}", "error_count must be nonnegative"));
        invalidPayloads.put("negative-warning", List.of(
                "{\"error_count\":0,\"warning_count\":-1}", "warning_count must be nonnegative"));
        invalidPayloads.put("string-count", List.of(
                "{\"error_count\":\"0\",\"warning_count\":0}", "error_count must be a JSON integer"));
        invalidPayloads.put("boolean-count", List.of(
                "{\"error_count\":0,\"warning_count\":false}", "warning_count must be a JSON integer"));
        invalidPayloads.put("float-count", List.of(
                "{\"error_count\":0,\"warning_count\":0.0}", "warning_count must be a JSON integer"));
        invalidPayloads.put("positive-warning", List.of(
                "{\"error_count\":0,\"warning_count\":1}", "Trace replay warnings are test-blocking"));
        for (Map.Entry<String, List<String>> invalid : invalidPayloads.entrySet()) {
            Path root = temporaryDirectory.resolve(invalid.getKey());
            writeTraceReport(root, "trace", "s2_mtz1", "single", ownerA,
                    invalid.getValue().get(0), null);
            assertTraceValidatorRejects(runTraceReportValidator(root, false), invalid.getKey(),
                    invalid.getValue().get(1));
        }

        Path keepGreenErrorRoot = temporaryDirectory.resolve("keep-green-error");
        writeTraceReport(keepGreenErrorRoot, "special-stage", "s2_special_stage_0", "s2-0",
                ownerA, "{\"error_count\":1,\"warning_count\":0}", null);
        assertTraceValidatorRejects(runTraceReportValidator(keepGreenErrorRoot, true),
                "keep-green-error", "required keep-green trace is red");

        Path missingSidecarRoot = temporaryDirectory.resolve("missing-sidecar");
        Path missingSidecarReport = writeTraceReport(missingSidecarRoot, "trace",
                "s2_mtz1", "single", ownerA,
                "{\"error_count\":0,\"warning_count\":0}", null);
        Files.delete(Path.of(missingSidecarReport + ".owner.json"));
        assertTraceValidatorRejects(runTraceReportValidator(missingSidecarRoot, false),
                "missing-sidecar", "missing owner sidecar");

        Map<String, List<String>> invalidSidecars = new LinkedHashMap<>();
        invalidSidecars.put("malformed-sidecar", List.of("{", "malformed owner JSON"));
        invalidSidecars.put("sidecar-object", List.of("[]", "owner JSON must be an object"));
        invalidSidecars.put("missing-owner-fields", List.of(
                "{}", "owner JSON fields must be exactly"));
        invalidSidecars.put("blank-logical-key", List.of(ownerMetadata(
                "", ownerA, temporaryDirectory.resolve("unused.json")),
                "logical_key must be a nonblank string"));
        invalidSidecars.put("wrong-owner-type", List.of(
                "{\"logical_key\":\"s2_mtz1\",\"owner_key\":false,"
                        + "\"physical_path\":\"unused\"}",
                "owner_key must be 64 lowercase hexadecimal characters"));
        invalidSidecars.put("uppercase-owner", List.of(
                "{\"logical_key\":\"s2_mtz1\",\"owner_key\":\""
                        + ownerA.toUpperCase(Locale.ROOT)
                        + "\",\"physical_path\":\"unused\"}",
                "owner_key must be 64 lowercase hexadecimal characters"));
        invalidSidecars.put("blank-physical-path", List.of(
                "{\"logical_key\":\"s2_mtz1\",\"owner_key\":\"" + ownerA
                        + "\",\"physical_path\":\" \"}",
                "physical_path must be a nonblank string"));
        invalidSidecars.put("extra-owner-field", List.of(
                "{\"logical_key\":\"s2_mtz1\",\"owner_key\":\"" + ownerA
                        + "\",\"physical_path\":\"unused\",\"extra\":true}",
                "owner JSON fields must be exactly"));
        for (Map.Entry<String, List<String>> invalid : invalidSidecars.entrySet()) {
            Path root = temporaryDirectory.resolve(invalid.getKey());
            writeTraceReport(root, "trace", "s2_mtz1", "single", ownerA,
                    "{\"error_count\":0,\"warning_count\":0}", invalid.getValue().get(0));
            assertTraceValidatorRejects(runTraceReportValidator(root, false), invalid.getKey(),
                    invalid.getValue().get(1));
        }

        Path logicalMismatchRoot = temporaryDirectory.resolve("logical-mismatch");
        Path logicalMismatchReport = writeTraceReport(logicalMismatchRoot, "trace",
                "s2_mtz1", "single", ownerA,
                "{\"error_count\":0,\"warning_count\":0}", "placeholder");
        Files.writeString(Path.of(logicalMismatchReport + ".owner.json"),
                ownerMetadata("s2_ehz1", ownerA, logicalMismatchReport),
                StandardCharsets.UTF_8);
        assertTraceValidatorRejects(runTraceReportValidator(logicalMismatchRoot, false),
                "logical-mismatch", "filename logical key does not match");

        Path hashMismatchRoot = temporaryDirectory.resolve("hash-mismatch");
        Path hashMismatchReport = writeTraceReport(hashMismatchRoot, "trace",
                "s2_mtz1", "single", ownerA,
                "{\"error_count\":0,\"warning_count\":0}", "placeholder");
        Files.writeString(Path.of(hashMismatchReport + ".owner.json"),
                ownerMetadata("s2_mtz1", ownerB, hashMismatchReport),
                StandardCharsets.UTF_8);
        assertTraceValidatorRejects(runTraceReportValidator(hashMismatchRoot, false),
                "hash-mismatch", "does not match owner_key prefix");

        Path pathMismatchRoot = temporaryDirectory.resolve("path-mismatch");
        Path mismatchedPath = temporaryDirectory.resolve("outside.json");
        Files.writeString(mismatchedPath, "{}", StandardCharsets.UTF_8);
        Path pathMismatchReport = writeTraceReport(pathMismatchRoot, "trace",
                "s2_mtz1", "single", ownerA,
                "{\"error_count\":0,\"warning_count\":0}", "placeholder");
        Files.writeString(Path.of(pathMismatchReport + ".owner.json"),
                ownerMetadata("s2_mtz1", ownerA, mismatchedPath),
                StandardCharsets.UTF_8);
        assertTraceValidatorRejects(runTraceReportValidator(pathMismatchRoot, false),
                "path-mismatch", "physical_path escapes trace report root");

        Path internalMismatchRoot = temporaryDirectory.resolve("internal-path-mismatch");
        Path internalMismatchReport = writeTraceReport(internalMismatchRoot, "trace",
                "s2_mtz1", "single", ownerA,
                "{\"error_count\":0,\"warning_count\":0}", "placeholder");
        Path otherInternalPath = internalMismatchRoot.resolve("other.txt");
        Files.writeString(otherInternalPath, "not the report", StandardCharsets.UTF_8);
        Files.writeString(Path.of(internalMismatchReport + ".owner.json"),
                ownerMetadata("s2_mtz1", ownerA, otherInternalPath),
                StandardCharsets.UTF_8);
        assertTraceValidatorRejects(runTraceReportValidator(internalMismatchRoot, false),
                "internal-path-mismatch", "physical_path does not resolve to report");

        Path sharedIdentityRoot = temporaryDirectory.resolve("shared-identity");
        writeTraceReport(sharedIdentityRoot, "trace", "s2_mtz1", "single", ownerA,
                "{\"error_count\":0,\"warning_count\":0}", null);
        writeTraceReport(sharedIdentityRoot, "trace", "s2_mtz1", "single", ownerB,
                "{\"error_count\":0,\"warning_count\":0}", null);
        ProcessResult sharedIdentity = runTraceReportValidator(sharedIdentityRoot, false);
        assertEquals(0, sharedIdentity.exitCode(), () ->
                "distinct owners may publish the same profile/logical/lane identity:\n"
                        + sharedIdentity.output());

        Path ambiguousRoot = temporaryDirectory.resolve("ambiguous-keep-green");
        writeTraceReport(ambiguousRoot, "special-stage", "s2_special_stage_0", "s2-0",
                ownerA, "{\"error_count\":0,\"warning_count\":0}", null);
        writeTraceReport(ambiguousRoot, "special-stage", "s2_special_stage_0", "s2-0",
                ownerB, "{\"error_count\":0,\"warning_count\":0}", null);
        assertTraceValidatorRejects(runTraceReportValidator(ambiguousRoot, true),
                "ambiguous-keep-green", "must resolve exactly once; found 2");

        Path duplicateOwnerRoot = temporaryDirectory.resolve("duplicate-owner");
        writeTraceReport(duplicateOwnerRoot, "trace", "s2_mtz1", "single", ownerA,
                "{\"error_count\":0,\"warning_count\":0}", null);
        writeTraceReport(duplicateOwnerRoot, "trace", "s2_ehz1", "single", ownerA,
                "{\"error_count\":0,\"warning_count\":0}", null);
        assertTraceValidatorRejects(runTraceReportValidator(duplicateOwnerRoot, false),
                "duplicate-owner", "duplicate owner_key");

        Path symlinkRoot = temporaryDirectory.resolve("symlink-escape");
        Path symlinkReport = writeTraceReport(symlinkRoot, "trace", "s2_mtz1", "single",
                ownerA, "{\"error_count\":0,\"warning_count\":0}", null);
        Path outside = temporaryDirectory.resolve("outside-report.json");
        Files.writeString(outside, "{\"error_count\":0,\"warning_count\":0}",
                StandardCharsets.UTF_8);
        Files.delete(symlinkReport);
        Files.createSymbolicLink(symlinkReport, outside);
        assertTraceValidatorRejects(runTraceReportValidator(symlinkRoot, false),
                "symlink-escape", "must not be a symbolic link");
    }

    @Test
    void traceReportValidatorMustDispatchEveryOwnerKeyedProducerSchema(
            @TempDir Path temporaryDirectory) throws Exception {
        String owner = "0123456789abcdef" + "0".repeat(48);

        Path segmentRoot = temporaryDirectory.resolve("run-chain-segment");
        writeTraceReport(segmentRoot, "run-chain", "s2_run_seg0", "segment-0", owner,
                """
                {
                  "errorCount": 0,
                  "warningCount": 0,
                  "laggedFrames": 0,
                  "complete": true,
                  "recentMismatches": [{
                    "frame": 4,
                    "field": "x_pos",
                    "romValue": "10",
                    "engineValue": "11",
                    "delta": "1",
                    "severity": "ERROR",
                    "repeatCount": 1
                  }],
                  "verification_groups": {
                    "physics": {"error_count": 0},
                    "animation": {"error_count": 0}
                  },
                  "bootstrapErrorCount": 0
                }
                """, null);
        ProcessResult segment = runTraceReportValidator(segmentRoot, false);
        assertEquals(0, segment.exitCode(), () ->
                "validator rejected an AbstractRunChainTest segment report:\n" + segment.output());

        Path segmentWarningRoot = temporaryDirectory.resolve("run-chain-segment-warning");
        writeTraceReport(segmentWarningRoot, "run-chain", "s2_run_seg0", "segment-0", owner,
                """
                {
                  "errorCount": 0,
                  "warningCount": 1,
                  "laggedFrames": 0,
                  "complete": true,
                  "recentMismatches": [],
                  "verification_groups": {
                    "physics": {"error_count": 0},
                    "animation": {"error_count": 0}
                  },
                  "bootstrapErrorCount": 0
                }
                """, null);
        assertTraceValidatorRejects(runTraceReportValidator(segmentWarningRoot, false),
                "run-chain-segment-warning", "Trace replay warnings are test-blocking");

        Map<String, List<String>> invalidSegments = new LinkedHashMap<>();
        invalidSegments.put("run-chain-missing-count", List.of(
                """
                {"warningCount":0,"laggedFrames":0,"complete":true,
                 "recentMismatches":[],"verification_groups":{},"bootstrapErrorCount":0}
                """, "missing required errorCount"));
        invalidSegments.put("run-chain-negative-count", List.of(
                """
                {"errorCount":0,"warningCount":-1,"laggedFrames":0,"complete":true,
                 "recentMismatches":[],"verification_groups":{},"bootstrapErrorCount":0}
                """, "warningCount must be nonnegative"));
        invalidSegments.put("run-chain-wrong-count-type", List.of(
                """
                {"errorCount":false,"warningCount":0,"laggedFrames":0,"complete":true,
                 "recentMismatches":[],"verification_groups":{},"bootstrapErrorCount":0}
                """, "errorCount must be a JSON integer"));
        for (Map.Entry<String, List<String>> invalid : invalidSegments.entrySet()) {
            Path root = temporaryDirectory.resolve(invalid.getKey());
            writeTraceReport(root, "run-chain", "s2_run_seg0", "segment-0", owner,
                    invalid.getValue().get(0), null);
            assertTraceValidatorRejects(runTraceReportValidator(root, false), invalid.getKey(),
                    invalid.getValue().get(1));
        }

        Map<String, List<String>> invalidVerificationGroups = new LinkedHashMap<>();
        invalidVerificationGroups.put("run-chain-missing-group", List.of(
                "{\"physics\":{\"error_count\":0}}",
                "verification_groups must contain exactly"));
        invalidVerificationGroups.put("run-chain-group-not-object", List.of(
                "{\"physics\":[],\"animation\":{\"error_count\":0}}",
                "verification_groups.physics must be a JSON object"));
        invalidVerificationGroups.put("run-chain-group-missing-count", List.of(
                "{\"physics\":{},\"animation\":{\"error_count\":0}}",
                "verification_groups.physics is missing required error_count"));
        invalidVerificationGroups.put("run-chain-group-wrong-count-type", List.of(
                "{\"physics\":{\"error_count\":false},"
                        + "\"animation\":{\"error_count\":0}}",
                "verification_groups.physics.error_count must be a JSON integer"));
        invalidVerificationGroups.put("run-chain-group-negative-count", List.of(
                "{\"physics\":{\"error_count\":-1},"
                        + "\"animation\":{\"error_count\":0}}",
                "verification_groups.physics.error_count must be nonnegative"));
        for (Map.Entry<String, List<String>> invalid : invalidVerificationGroups.entrySet()) {
            Path root = temporaryDirectory.resolve(invalid.getKey());
            writeTraceReport(root, "run-chain", "s2_run_seg0", "segment-0", owner,
                    runChainSegmentPayload(invalid.getValue().get(0)), null);
            assertTraceValidatorRejects(runTraceReportValidator(root, false), invalid.getKey(),
                    invalid.getValue().get(1));
        }

        Path gapRoot = temporaryDirectory.resolve("dynamic-art-gap");
        writeTraceReport(gapRoot, "run-chain", "s2_run_dynamic_art_gap", "dynamic-art-gap", owner,
                """
                {
                  "runId": "s2_run",
                  "gapCount": 1,
                  "failureCount": 0,
                  "failures": [],
                  "gaps": [{
                    "representedSegmentDir": "segment-0",
                    "nextSegmentDir": "segment-1",
                    "gapStartMovieLogicalFrame": 10,
                    "nextSegmentArmMovieLogicalFrame": 11,
                    "transitionCountAtGapStart": 1,
                    "transitionCountAfterNextArm": 2,
                    "transitionsAddedAcrossBoundary": ["AIZ1 -> AIZ2"]
                  }]
                }
                """, null);
        ProcessResult gap = runTraceReportValidator(gapRoot, false);
        assertEquals(0, gap.exitCode(), () ->
                "validator rejected an AbstractRunChainTest dynamic-art gap report:\n"
                        + gap.output());

        Map<String, List<String>> invalidGaps = new LinkedHashMap<>();
        invalidGaps.put("dynamic-art-gap-missing-count", List.of(
                "{\"runId\":\"s2_run\",\"failureCount\":0,\"failures\":[],\"gaps\":[]}",
                "payload is missing required gapCount"));
        invalidGaps.put("dynamic-art-gap-missing", List.of(
                "{\"runId\":\"s2_run\",\"gapCount\":0,\"failureCount\":0,\"failures\":[]}",
                "payload is missing required gaps"));
        invalidGaps.put("dynamic-art-gap-negative", List.of(
                """
                {"runId":"s2_run","gapCount":-1,"failureCount":0,
                 "failures":[],"gaps":[]}
                """, "gapCount must be nonnegative"));
        invalidGaps.put("dynamic-art-gap-wrong-type", List.of(
                """
                {"runId":"s2_run","gapCount":0,"failureCount":"0",
                 "failures":[],"gaps":[]}
                """, "failureCount must be a JSON integer"));
        for (Map.Entry<String, List<String>> invalid : invalidGaps.entrySet()) {
            Path root = temporaryDirectory.resolve(invalid.getKey());
            writeTraceReport(root, "run-chain", "s2_run_dynamic_art_gap",
                    "dynamic-art-gap", owner, invalid.getValue().get(0), null);
            assertTraceValidatorRejects(runTraceReportValidator(root, false), invalid.getKey(),
                    invalid.getValue().get(1));
        }

        Path interiorRoot = temporaryDirectory.resolve("dynamic-art-interior");
        writeTraceReport(interiorRoot, "run-chain", "s2_run_seg0_dynamic_art",
                "segment-0-dynamic-art", owner,
                """
                {
                  "comparisonCount": 1,
                  "errorCount": 1,
                  "mismatches": [{
                    "frame": 10,
                    "field": "dynamic_art.transitions",
                    "expected": "expected",
                    "actual": "actual",
                    "severity": "ERROR"
                  }]
                }
                """, null);
        ProcessResult interior = runTraceReportValidator(interiorRoot, false);
        assertEquals(0, interior.exitCode(), () ->
                "validator rejected an AbstractRunChainTest dynamic-art interior report:\n"
                        + interior.output());

        Map<String, List<String>> invalidInteriors = new LinkedHashMap<>();
        invalidInteriors.put("dynamic-art-interior-missing-count", List.of(
                "{\"comparisonCount\":0,\"mismatches\":[]}",
                "payload is missing required errorCount"));
        invalidInteriors.put("dynamic-art-interior-missing", List.of(
                "{\"comparisonCount\":0,\"errorCount\":0}",
                "payload is missing required mismatches"));
        invalidInteriors.put("dynamic-art-interior-negative", List.of(
                "{\"comparisonCount\":-1,\"errorCount\":0,\"mismatches\":[]}",
                "comparisonCount must be nonnegative"));
        invalidInteriors.put("dynamic-art-interior-type", List.of(
                "{\"comparisonCount\":0,\"errorCount\":\"0\",\"mismatches\":[]}",
                "errorCount must be a JSON integer"));
        for (Map.Entry<String, List<String>> invalid : invalidInteriors.entrySet()) {
            Path root = temporaryDirectory.resolve(invalid.getKey());
            writeTraceReport(root, "run-chain", "s2_run_seg0_dynamic_art",
                    "segment-0-dynamic-art", owner, invalid.getValue().get(0), null);
            assertTraceValidatorRejects(runTraceReportValidator(root, false), invalid.getKey(),
                    invalid.getValue().get(1));
        }

        Path unknownRoot = temporaryDirectory.resolve("unknown-run-chain-schema");
        writeTraceReport(unknownRoot, "run-chain", "s2_run_unknown", "unknown", owner,
                "{}", null);
        assertTraceValidatorRejects(runTraceReportValidator(unknownRoot, false),
                "unknown-run-chain-schema", "unknown owner-keyed report schema");
    }

    @Test
    void traceReportValidatorMustTrackOwnerKeyedProducerKeys() throws Exception {
        String producer = Files.readString(Path.of(
                "src/test/java/com/openggf/tests/trace/runs/AbstractRunChainTest.java"));
        String divergenceProducer = Files.readString(Path.of(
                "src/main/java/com/openggf/trace/DivergenceReport.java"));
        String verificationGroupProducer = Files.readString(Path.of(
                "src/main/java/com/openggf/trace/VerificationGroup.java"));
        String validator = Files.readString(Path.of(
                "tools/testing/validate-trace-reports.py"));

        assertEquals(3,
                producer.split(Pattern.quote(
                        "TestSessionOutputPaths.allocateReport(\"run-chain\""), -1).length - 1,
                "every run-chain owner-keyed publisher must be inventoried here");
        for (String key : List.of("error_count", "warning_count")) {
            assertTrue(divergenceProducer.contains("root.put(\"" + key + "\""),
                    () -> "DivergenceReport no longer publishes guarded key " + key);
            assertTrue(validator.contains("\"" + key + "\""),
                    () -> "trace report validator does not validate divergence key " + key);
        }

        for (String key : List.of(
                "errorCount", "warningCount", "laggedFrames", "complete",
                "recentMismatches", "verification_groups", "bootstrapErrorCount",
                "runId", "gapCount", "failureCount", "failures", "gaps",
                "representedSegmentDir", "nextSegmentDir", "gapStartMovieLogicalFrame",
                "nextSegmentArmMovieLogicalFrame", "transitionCountAtGapStart",
                "transitionCountAfterNextArm", "transitionsAddedAcrossBoundary",
                "comparisonCount", "mismatches", "frame", "field", "expected",
                "actual", "severity")) {
            assertTrue(producer.contains("put(\"" + key + "\""),
                    () -> "AbstractRunChainTest no longer publishes guarded key " + key);
            assertTrue(validator.contains("\"" + key + "\""),
                    () -> "trace report validator does not validate producer key " + key);
        }
        assertTrue(producer.contains(
                        "groups.put(group.id(), Map.of(\"error_count\", count))"),
                "run-chain group publisher no longer emits one integer error_count per group");
        assertTrue(verificationGroupProducer.contains("""
                public enum VerificationGroup {
                    PHYSICS("physics"),
                    ANIMATION("animation");
                """),
                "run-chain validator inventory must track the complete VerificationGroup enum");
        for (String group : List.of("physics", "animation")) {
            assertTrue(verificationGroupProducer.contains("(\"" + group + "\")"),
                    () -> "VerificationGroup no longer publishes required group " + group);
        }
        for (String validatorContract : List.of(
                "REQUIRED_VERIFICATION_GROUPS = {\"physics\", \"animation\"}",
                "def validate_verification_groups(",
                "verification_groups.{group_name}.error_count")) {
            assertTrue(validator.contains(validatorContract),
                    () -> "trace report validator lacks nested group contract "
                            + validatorContract);
        }
        for (String discriminator : List.of(
                "dynamic-art-gap", "segment-", "-dynamic-art")) {
            assertTrue(producer.contains(discriminator),
                    () -> "AbstractRunChainTest no longer publishes lane " + discriminator);
            assertTrue(validator.contains(discriminator),
                    () -> "trace report validator does not dispatch lane " + discriminator);
        }
        assertFalse(validator.contains("duplicate report identity"),
                "distinct owners must not be collapsed by profile/logical/lane identity");
    }

    private static void assertOwnerKeyedTraceReportConsumer(
            String sourceName, String workflow, List<String> violations) {
        for (String required : List.of(
                "python3 .trace-validation-tools/tools/testing/validate-trace-reports.py",
                "--root target/trace-reports",
                "--fail-on-warnings")) {
            if (!workflow.contains(required)) {
                violations.add(sourceName + " does not invoke shared semantic validation: "
                        + required);
            }
        }
        for (String bypass : List.of(
                ".get(\"error_count\", 0)",
                ".get(\"warning_count\", 0)",
                "int(data.get(",
                "trace_dir.glob(\"*_report.json\")",
                "continue-on-error: true",
                "set +e",
                "if: false")) {
            if (workflow.contains(bypass)) {
                violations.add(sourceName + " contains a trace-validation bypass: " + bypass);
            }
        }
        String joinedCommands = workflow.replaceAll("\\\\\\R\\s*", " ");
        if (Pattern.compile("validate-trace-reports\\.py[^\\n]*(?:\\|\\|\\s*true|;\\s*true)")
                .matcher(joinedCommands).find()) {
            violations.add(sourceName + " ignores the shared validator exit status");
        }
    }

    @Test
    void releaseWorkflowShouldPublishOnlyOnMasterPush() throws Exception {
        String workflow = normalizeLineEndings(Files.readString(Path.of(".github/workflows/release.yml")));
        String release = yamlJobBlocks(workflow).get("release");
        assertNotNull(release);
        assertTrue(release.contains("needs: [build, universal-jar]"),
                "publication must wait for all native builds and the universal jar");
        assertTrue(release.contains("if: github.event_name == 'push' && github.ref == 'refs/heads/master' && github.event.deleted == false"),
                "publish on a non-deletion master push, never on pull requests or manual validation runs");
        assertTrue(release.contains("Check release tag does not already exist"),
                "reject an existing version tag before publication");
        assertTrue(release.contains("git ls-remote --exit-code --tags origin \"refs/tags/v${VERSION}\""),
                "check the version tag on origin");
        assertTrue(release.contains("target_commitish: ${{ github.sha }}"),
                "tag the exact master commit whose artifacts passed validation");
    }

    @Test
    void onlyTheMacosNativeLegMayFailWithoutBlockingPublication() throws Exception {
        String workflow = normalizeLineEndings(Files.readString(Path.of(".github/workflows/release.yml")));
        Map<String, String> jobs = yamlJobBlocks(workflow);
        String build = jobs.get("build");
        String release = jobs.get("release");
        assertNotNull(build);
        assertNotNull(release);
        assertTrue(build.contains("    continue-on-error: ${{ matrix.platform == 'macos' }}\n"),
                "only the macOS leg, which exceeds the free runner's memory, may fail without blocking");
        assertEquals(1, build.split("continue-on-error", -1).length - 1,
                "no other build leg or step may tolerate failure");
        assertTrue(build.contains("timeout-minutes: ${{ matrix.platform == 'macos' && 45 || 120 }}"),
                "a stalled macOS image compiler must not hold publication for hours");
        assertTrue(release.contains("!cancelled() && needs.universal-jar.result == 'success'"),
                "publication runs after a tolerated macOS failure but never without the universal jar");
        assertTrue(release.contains("fail_on_unmatched_files: true"),
                "every selected release file must exist");
        assertTrue(release.contains("files: ${{ steps.files.outputs.list }}"),
                "the release publishes the selected file list");
        String macos = release.substring(release.indexOf("- name: Download macOS distribution"),
                release.indexOf("- name: Download Linux distribution"));
        assertTrue(macos.contains("continue-on-error: true"), "a missing macOS package must not stop publication");
        assertTrue(macos.contains("if: env.ON_GITHUB == 'true'"), "only GitHub downloads a macOS job artifact");
        assertEquals(1, release.split("continue-on-error", -1).length - 1,
                "Windows, Linux and universal-jar downloads must fail the release when missing");
        assertTrue(release.contains("\"${{ steps.macos.outcome }}\" == success"),
                "attach the macOS package only when it was downloaded");
        assertTrue(build.contains("|| '[{\"os\":\"windows-latest\",\"platform\":\"windows\"},"
                        + "{\"os\":\"ubuntu-latest\",\"platform\":\"linux\"}]')"),
                "Forgejo must queue only Windows and Linux while macOS is built manually");
    }

    @Test
    void nativeImageCompilationMustFollowMavenPreparation() throws Exception {
        String workflow = normalizeLineEndings(Files.readString(Path.of(".github/workflows/release.yml")));
        String build = yamlJobBlocks(workflow).get("build");
        assertNotNull(build);
        int prepare = build.indexOf("run: " + NATIVE_PREPARE_COMMAND);
        int compileStep = build.indexOf("- name: Build native image");
        int compile = build.indexOf("run: python tools/native-image/build.py --stage compile");
        assertTrue(prepare >= 0 && compileStep > prepare && compile > compileStep,
                "Maven preparation must end in a separate step before the image compiler starts");
        assertTrue(build.contains("python tools/native-image/toolchain.py --output"),
                "all targets must use the shared checksum-pinned Community installer");
        assertTrue(build.contains("\"os\":\"macos-15\""), "retain the standard Apple Silicon runner");
        assertFalse(build.contains("macos-15-xlarge"), "native builds must not silently select a paid runner");
    }

    @Test
    void ciAndReleaseMavenCommandsShouldDisableSilentExtension() throws Exception {
        List<String> violations = new ArrayList<>();
        String ci = Files.readString(Path.of(".github/workflows/ci.yml"));
        String release = Files.readString(Path.of(".github/workflows/release.yml"));

        if (!ci.contains("mvn -Dmse=off test -B")) {
            violations.add(".github/workflows/ci.yml test command must pass -Dmse=off");
        }
        if (!release.contains("mvn -Dmse=off -Pfull-suite test -B")) {
            violations.add(".github/workflows/release.yml broad test command must pass -Dmse=off");
        }
        if (!release.contains("mvn -Dmse=off test -Ptrace-replay -B")) {
            violations.add(".github/workflows/release.yml trace replay command must pass -Dmse=off");
        }
        if (!release.contains(NATIVE_PREPARE_COMMAND)) {
            violations.add(".github/workflows/release.yml native package command must pass -Dmse=off");
        }

        if (!violations.isEmpty()) {
            fail("CI and release Maven logs must be unsuppressed for release diagnostics:\n  "
                    + String.join("\n  ", new TreeSet<>(violations)));
        }
    }

    @Test
    void ciAndReleaseMavenJobsMustUseDirectMavenAndTargetPaths() throws Exception {
        String ci = Files.readString(CI_WORKFLOW);
        String smoke = Files.readString(INTEGRATION_SMOKE_WORKFLOW);
        String traceReplay = Files.readString(TRACE_REPLAY_WORKFLOW);
        String release = Files.readString(Path.of(".github/workflows/release.yml"));
        List<String> violations = new ArrayList<>();
        for (String command : List.of(
                "mvn -Dmse=off -Pguards test -B",
                "mvn -Dmse=off test -B")) {
            if (!ci.contains(command)) {
                violations.add(".github/workflows/ci.yml does not run directly: " + command);
            }
        }
        if (!smoke.contains("mvn -Dmse=off -Psmoke test -B")) {
            violations.add(".github/workflows/integration-smoke.yml does not run directly: mvn -Dmse=off -Psmoke test -B");
        }
        if (!traceReplay.contains("mvn -Dmse=off test -Ptrace-replay -B")) {
            violations.add(".github/workflows/trace-replay.yml does not run directly: mvn -Dmse=off test -Ptrace-replay -B");
        }
        for (String command : List.of(
                "mvn -Dmse=off -Pfull-suite test -B",
                "mvn -Dmse=off test -Ptrace-replay -B",
                NATIVE_PREPARE_COMMAND,
                "mvn -Dmse=off verify -Puniversal-jar -DskipTests -B")) {
            if (!release.contains(command)) {
                violations.add(".github/workflows/release.yml does not run directly: " + command);
            }
        }
        for (String retired : List.of("tools/testing/test-session.sh", "outputs.manifest",
                "outputs.build_root", "outputs.artifact_root", "outputs.distribution_root",
                "session[\"surefire_reports\"]", "session[\"trace_reports\"]")) {
            if (ci.contains(retired) || smoke.contains(retired) || traceReplay.contains(retired)
                    || release.contains(retired)) {
                violations.add("CI/release workflows still contain retired session coupling: " + retired);
            }
        }
        if (!ci.contains("target/surefire-reports") || !smoke.contains("target/surefire-reports")
                || !traceReplay.contains("target/surefire-reports") || !traceReplay.contains("target/trace-reports")
                || !release.contains("target/surefire-reports") || !release.contains("target/trace-reports")) {
            violations.add("CI/release workflows do not read their worktree-local target report roots");
        }
        for (String archive : List.of(
                "target/OpenGGF-windows.zip", "target/OpenGGF-macos.zip",
                "target/OpenGGF-linux.tar.gz", "target/OpenGGF-universal.jar")) {
            if (!release.contains(archive)) {
                violations.add(".github/workflows/release.yml does not publish target-local artifact " + archive);
            }
        }

        if (!violations.isEmpty()) {
            fail("CI and release Maven jobs must use direct Maven and worktree-local target paths:\n  "
                    + String.join("\n  ", new TreeSet<>(violations)));
        }
    }

    @Test
    void retiredSessionRelocationMustNotSurviveInSupportedWorkflows() throws Exception {
        String release = Files.readString(Path.of(".github/workflows/release.yml"));
        assertFalse(release.contains("path: target/*"),
                "release jobs must upload only finished archives, not the complete Maven target tree");
        for (String archive : List.of(
                "target/OpenGGF-windows.zip",
                "target/OpenGGF-macos.zip",
                "target/OpenGGF-linux.tar.gz")) {
            assertTrue(release.contains(archive), "release workflow must upload " + archive);
        }
        String traceReplay = Files.readString(TRACE_REPLAY_WORKFLOW);
        // next's owner-aware validator replaces the inline report scan. Its
        // selector and fail-closed behavior are covered by the dedicated guard
        // and malformed-evidence tests below.
        List<String> traceViolations = new ArrayList<>();
        assertOwnerKeyedTraceReportConsumer(".github/workflows/trace-replay.yml", traceReplay, traceViolations);
        assertTrue(traceViolations.isEmpty(), String.join("\n", traceViolations));
        String comparator = Files.readString(Path.of("tools/testing/compare_release_traces.py"));
        assertTrue(comparator.contains("trace_dir.rglob(\"*.json\")")
                        || comparator.contains("trace_dir.rglob('*.json')"),
                "release comparison must recurse through profile-scoped reports");
        assertFalse(comparator.contains("trace_dir.glob(\"*_report.json\")"),
                "release comparison must not assume retired root-level report names");

        String parity = Files.readString(Path.of("tools/audio/run_s1_audio_parity.sh"));
        assertTrue(parity.contains("cd \"$REPO\""),
                "audio parity Maven must run from the worktree root so .mvn/jvm.config applies");
        assertFalse(parity.contains("-f \"$REPO/pom.xml\""),
                "supported tooling must not launch Maven outside the worktree root");

        for (String file : List.of(
                "tools/audio/run_s1_audio_parity.sh",
                "tools/audio/run_complete_audio_parity.sh",
                "src/main/java/com/openggf/tools/audio/parity/S1AudioParityTool.java",
                "src/main/java/com/openggf/tools/audio/timeline/S1GameplayAudioTimelineTool.java")) {
            String source = Files.readString(Path.of(file));
            for (String retired : List.of(
                    "OPENGGF_ARTIFACT_ROOT", "OPENGGF_BUILD_DIRECTORY",
                    "OPENGGF_TEST_DIAGNOSTICS", "OPENGGF_TEST_MANIFEST")) {
                assertFalse(source.contains(retired), file + " still accepts retired relocation: " + retired);
            }
        }

        for (String file : List.of(
                "docs/guide/contributing/dev-setup.md",
                "docs/architecture/plans/2026-03-25-user-guide-authoring-plan.md",
                "docs/guide/contributing/trace-replay.md",
                "docs/guide/contributing/trace-framework-reference.md")) {
            String guidance = Files.readString(Path.of(file)).toLowerCase(Locale.ROOT);
            assertFalse(guidance.contains("session manifest"), file + " still directs contributors to session manifests");
            assertFalse(guidance.contains("session guard"), file + " still describes the retired session guard");
        }

        String roadmap = Files.readString(Path.of("ROADMAP.md"));
        assertTrue(roadmap.indexOf("## v0.8 Tooling Ask: Actworks")
                        < roadmap.indexOf("## 1.0 Criteria"),
                "the Actworks v0.8 ask must not capture the 1.0 criteria body");

        String traceGuide = Files.readString(Path.of("docs/guide/contributing/trace-replay.md"));
        assertTrue(traceGuide.contains("<profile>/<logical-key>-<lane>-<owner-hash>.json"),
                "trace guidance must document the owner-aware report layout");
    }

    @Test
    void developCiShouldProtectPullRequests() throws Exception {
        // develop/next pushes run smoke; policy and full suites run on non-draft pull
        // requests. The manual trace job continues to validate the pinned develop branch.
        String ci = Files.readString(CI_WORKFLOW);
        String traceReplay = Files.readString(TRACE_REPLAY_WORKFLOW);
        String shellPolicy = Files.readString(Path.of(".githooks/validate-policy.sh"));
        String powershellPolicy = Files.readString(Path.of(".githooks/validate-policy.ps1"));
        List<String> violations = new ArrayList<>();

        if (!ci.contains("github.event_name == 'pull_request'")) {
            violations.add(".github/workflows/ci.yml policy job must keep pull-request branch policy validation");
        }
        if (!traceReplay.contains("develop-trace-replay:")) {
            violations.add(".github/workflows/trace-replay.yml must include the manual develop trace replay job");
        }
        if (!traceReplay.contains("ref: develop")) {
            violations.add(".github/workflows/trace-replay.yml develop trace replay checkout must pin ref: develop so manual default-branch runs validate develop");
        }
        if (!shellPolicy.contains("validate_ci_commit_range \"$before_sha\" \"$after_sha\"")) {
            violations.add(".githooks/validate-policy.sh direct pushes must validate commit trailers over the pushed range");
        }
        if (!powershellPolicy.contains("Validate-CiCommitRange $BeforeSha $AfterSha")) {
            violations.add(".githooks/validate-policy.ps1 direct pushes must validate commit trailers over the pushed range");
        }

        if (!violations.isEmpty()) {
            fail("candidate CI must protect pull requests and the manual trace replay:\n  "
                    + String.join("\n  ", new TreeSet<>(violations)));
        }
    }

    @Test
    void nativeReleasePackagesShouldIncludeEditableConfigYaml() throws Exception {
        String workflow = Files.readString(Path.of(".github/workflows/release.yml"));
        List<String> violations = new ArrayList<>();

        if (!workflow.contains("Copy-Item \"$env:BUILD_ROOT/config.yaml\" \"$env:DISTRIBUTION_ROOT/OpenGGF/\"")) {
            violations.add(".github/workflows/release.yml Windows package does not include the session config.yaml");
        }
        if (!workflow.contains("zip -r OpenGGF-macos.zip OpenGGF.app config.yaml")) {
            violations.add(".github/workflows/release.yml macOS package does not include exported config.yaml");
        }
        if (!workflow.contains("cp \"$BUILD_ROOT/config.yaml\" \"$DISTRIBUTION_ROOT/OpenGGF/\"")) {
            violations.add(".github/workflows/release.yml Linux package does not include the session config.yaml");
        }

        if (!violations.isEmpty()) {
            fail("native release packages must include editable config.yaml next to the executable/app:\n  "
                    + String.join("\n  ", new TreeSet<>(violations)));
        }
    }

    @Test
    void worktreePostCheckoutHookShouldLinkCurrentYamlConfig() throws Exception {
        String hook = Files.readString(Path.of(".githooks/post-checkout"));
        List<String> violations = new ArrayList<>();

        if (!hook.contains("link_file \"config.yaml\"")) {
            violations.add(".githooks/post-checkout does not link config.yaml into worktrees");
        }
        if (hook.contains("link_file \"config.json\"")) {
            violations.add(".githooks/post-checkout still links legacy config.json");
        }

        if (!violations.isEmpty()) {
            fail("worktree resource linking must follow the current YAML config file:\n  "
                    + String.join("\n  ", new TreeSet<>(violations)));
        }
    }

    @Test
    void releaseWorkflowShouldSmokeValidatePackagedArtifactsBeforeUpload() throws Exception {
        String workflow = Files.readString(Path.of(".github/workflows/release.yml"));
        List<String> violations = new ArrayList<>();

        int smokeIndex = workflow.indexOf("Smoke validate packaged artifact");
        int uploadIndex = workflow.indexOf("Upload artifacts");
        if (smokeIndex < 0) {
            violations.add(".github/workflows/release.yml does not smoke validate assembled native archives");
        }
        if (smokeIndex < 0 || uploadIndex < 0 || smokeIndex > uploadIndex) {
            violations.add(".github/workflows/release.yml must smoke validate artifacts before upload");
        }
        if (!workflow.contains("artifact_root / f\"OpenGGF-{version}-jar-with-dependencies.jar\"")) {
            violations.add(".github/workflows/release.yml does not inspect the session packaged JVM jar");
        }
        if (!workflow.contains("META-INF/MANIFEST.MF") || !workflow.contains("Main-Class: com.openggf.Engine")) {
            violations.add(".github/workflows/release.yml does not validate manifest bootstrap metadata");
        }
        if (!workflow.contains("config.yaml")) {
            violations.add(".github/workflows/release.yml does not validate packaged config.yaml presence");
        }
        if (!workflow.contains("CFBundleShortVersionString") || !workflow.contains("CFBundleVersion")) {
            violations.add(".github/workflows/release.yml does not validate macOS bundle version metadata");
        }
        if (!workflow.contains("OpenGGF.exe") || !workflow.contains("OpenGGF.app/Contents/MacOS/OpenGGF")
                || !workflow.contains("OpenGGF/OpenGGF")) {
            violations.add(".github/workflows/release.yml does not validate platform launch entry points");
        }

        if (!violations.isEmpty()) {
            fail("release artifacts must be structurally smoke-validated before upload:\n  "
                    + String.join("\n  ", new TreeSet<>(violations)));
        }
    }

    @Test
    void releaseWorkflowShouldPublishUniversalJvmJar() throws Exception {
        String workflow = Files.readString(Path.of(".github/workflows/release.yml"));
        String normalizedWorkflow = normalizeLineEndings(workflow);
        String pom = Files.readString(Path.of("pom.xml"));
        List<String> violations = new ArrayList<>();

        if (!pom.contains("<id>universal-jar</id>")) {
            violations.add("pom.xml does not define a universal-jar profile");
        }
        List<String> expectedClassifiers = List.of(
                "natives-linux",
                "natives-linux-arm32",
                "natives-linux-arm64",
                "natives-windows",
                "natives-windows-arm64",
                "natives-windows-x86",
                "natives-macos",
                "natives-macos-arm64");
        for (String classifier : expectedClassifiers) {
            if (!pom.contains("<classifier>" + classifier + "</classifier>")) {
                violations.add("pom.xml universal-jar profile does not include LWJGL " + classifier);
            }
        }
        if (!normalizedWorkflow.contains("universal-jar:\n    needs: test")) {
            violations.add(".github/workflows/release.yml does not build the universal JVM jar after release tests");
        }
        if (!workflow.contains("mvn -Dmse=off verify -Puniversal-jar -DskipTests -B")) {
            violations.add(".github/workflows/release.yml does not verify the universal JVM jar and creator artifacts");
        }
        if (!workflow.contains("OpenGGF-universal.jar")) {
            violations.add(".github/workflows/release.yml does not publish a stable OpenGGF-universal.jar artifact");
        }
        for (String classifier : expectedClassifiers) {
            if (!workflow.contains(classifier)) {
                violations.add(".github/workflows/release.yml does not validate the universal jar native classifier "
                        + classifier);
            }
        }
        if (!normalizedWorkflow.contains("release:\n    needs: [build, universal-jar]")) {
            violations.add(".github/workflows/release.yml release job does not wait for the universal jar artifact");
        }

        if (!violations.isEmpty()) {
            fail("release workflow must publish a smoke-validated universal JVM jar:\n  "
                    + String.join("\n  ", new TreeSet<>(violations)));
        }
    }

    @Test
    void macosBundleMetadataShouldMatchMavenVersion() throws Exception {
        String mavenVersion = property(parsePom("pom.xml"), "version");
        String expectedVersion = macosBundleVersion(mavenVersion);
        String plist = Files.readString(Path.of("src/packaging/Info.plist"));
        String assembler = Files.readString(Path.of("src/packaging/assemble-macos-app.sh"));
        List<String> violations = new ArrayList<>();

        if (!plistValueEquals(plist, "CFBundleVersion", expectedVersion)) {
            violations.add("src/packaging/Info.plist CFBundleVersion must match pom.xml version " + expectedVersion);
        }
        if (!plistValueEquals(plist, "CFBundleShortVersionString", expectedVersion)) {
            violations.add("src/packaging/Info.plist CFBundleShortVersionString must match pom.xml version "
                    + expectedVersion);
        }
        if (!assembler.contains("plutil -replace CFBundleVersion")
                || !assembler.contains("plutil -replace CFBundleShortVersionString")) {
            violations.add("src/packaging/assemble-macos-app.sh must write valid numeric bundle versions");
        }

        if (!violations.isEmpty()) {
            fail("macOS release metadata must not drift from the Maven release version:\n  "
                    + String.join("\n  ", new TreeSet<>(violations)));
        }
    }

    @Test
    void sourceManifestShouldNotCarryLegacyJogampClasspath() throws Exception {
        String manifest = Files.readString(Path.of("src/main/java/META-INF/MANIFEST.MF"));
        List<String> violations = new ArrayList<>();

        if (!manifest.contains("Main-Class: com.openggf.Engine")) {
            violations.add("src/main/java/META-INF/MANIFEST.MF does not identify com.openggf.Engine as Main-Class");
        }
        if (manifest.contains("Class-Path:")) {
            violations.add("src/main/java/META-INF/MANIFEST.MF should not define a stale manual Class-Path");
        }
        for (String legacyDependency : List.of("jogl", "gluegen", "joal", "jocl")) {
            if (manifest.toLowerCase().contains(legacyDependency)) {
                violations.add("src/main/java/META-INF/MANIFEST.MF still references legacy " + legacyDependency
                        + " artifacts");
            }
        }

        if (!violations.isEmpty()) {
            fail("the checked-in manifest must not mislead packaging work with obsolete JOGL-era dependencies:\n  "
                    + String.join("\n  ", new TreeSet<>(violations)));
        }
    }

    @Test
    void nativeImageLwjglDiscoveryShouldOnlyTrustExecutableAdjacentLibraries() throws Exception {
        String engine = Files.readString(Path.of("src/main/java/com/openggf/Engine.java"));
        List<String> violations = new ArrayList<>();

        if (engine.contains("hasNativeLibs(cwd)")) {
            violations.add("Engine native-image LWJGL discovery trusts the process working directory");
        }
        if (engine.contains("target/native-libs")) {
            violations.add("Engine native-image LWJGL discovery trusts target/native-libs relative to cwd");
        }
        if (!engine.contains("findNativeLibsDirForTesting(")) {
            violations.add("Engine native-image LWJGL discovery is not covered by deterministic path-selection tests");
        }
        if (!engine.contains("isSameCanonicalFile(")) {
            violations.add("Engine native-image LWJGL discovery does not canonicalize and compare trusted directories");
        }

        if (!violations.isEmpty()) {
            fail("native-image LWJGL discovery must only trust executable-adjacent packaged libraries:\n  "
                    + String.join("\n  ", new TreeSet<>(violations)));
        }
    }

    @Test
    void branchPolicyShouldValidateCommitTrailersForMasterPullRequests() throws Exception {
        String shellPolicy = Files.readString(Path.of(".githooks/validate-policy.sh"));
        String powershellPolicy = Files.readString(Path.of(".githooks/validate-policy.ps1"));
        List<String> violations = new ArrayList<>();

        if (!shellPolicy.contains("if [ \"$base_ref\" != \"next\" ] && [ \"$base_ref\" != \"develop\" ] && [ \"$base_ref\" != \"master\" ]; then")) {
            violations.add(".githooks/validate-policy.sh ci-pr mode must continue for next, develop, and master");
        }
        if (!powershellPolicy.contains("if ($BaseRef -cne \"next\" -and $BaseRef -cne \"develop\" -and $BaseRef -cne \"master\") {")) {
            violations.add(".githooks/validate-policy.ps1 ci-pr mode must continue for next, develop, and master");
        }

        if (!violations.isEmpty()) {
            fail("release PR commits must receive the same non-master branch trailer checks as next/develop PRs:\n  "
                    + String.join("\n  ", new TreeSet<>(violations)));
        }
    }

    @Test
    void branchPolicyShouldUseReleaseTrailerCutoverForDevelopToMasterHistory() throws Exception {
        String shellPolicy = Files.readString(Path.of(".githooks/validate-policy.sh"));
        String powershellPolicy = Files.readString(Path.of(".githooks/validate-policy.ps1"));
        List<String> violations = new ArrayList<>();

        if (!shellPolicy.contains("RELEASE_TRAILER_CUTOVER_BASE=")) {
            violations.add(".githooks/validate-policy.sh does not define the release trailer cutover baseline");
        }
        if (!shellPolicy.contains("effective_base_for_ci_pr")) {
            violations.add(".githooks/validate-policy.sh does not route ci-pr ranges through an effective base helper");
        }
        if (!shellPolicy.contains("git merge-base --is-ancestor \"$RELEASE_TRAILER_CUTOVER_BASE\" \"$head_sha\"")) {
            violations.add(".githooks/validate-policy.sh does not verify the cutover baseline is reachable from the PR head");
        }
        if (!powershellPolicy.contains("$script:ReleaseTrailerCutoverBase")) {
            violations.add(".githooks/validate-policy.ps1 does not define the release trailer cutover baseline");
        }
        if (!powershellPolicy.contains("Get-EffectiveBaseForCiPr")) {
            violations.add(".githooks/validate-policy.ps1 does not route ci-pr ranges through an effective base helper");
        }
        if (!powershellPolicy.contains("merge-base\", \"--is-ancestor\", $script:ReleaseTrailerCutoverBase, $HeadSha")) {
            violations.add(".githooks/validate-policy.ps1 does not verify the cutover baseline is reachable from the PR head");
        }

        if (!violations.isEmpty()) {
            fail("develop -> master release PR policy must skip only pre-cutover historical commits while validating new work:\n  "
                    + String.join("\n  ", new TreeSet<>(violations)));
        }
    }

    @Test
    void ciPushSkipsTrailerValidationForMergeCommits(
            @TempDir Path temporaryDirectory) throws Exception {
        Path repository = newRepository(temporaryDirectory, "merge-trailer-range");
        createInitialCommit(repository);
        String baseOid = gitOutput(repository, "rev-parse", "HEAD").trim();
        String trailers = """

                Changelog: n/a
                Guide: n/a
                Known-Discrepancies: n/a
                S3K-Known-Discrepancies: n/a
                Agent-Docs: n/a
                Configuration-Docs: n/a
                Skills: n/a
                """;

        git(repository, "switch", "-c", "topic");
        writeAndStage(repository, "topic.txt", "topic\n");
        commit(repository, "topic change" + trailers);

        git(repository, "switch", "main");
        writeAndStage(repository, "main.txt", "main\n");
        commit(repository, "main change" + trailers);
        git(repository, "merge", "--no-ff", "topic", "-m", "Merge topic");
        String tipOid = gitOutput(repository, "rev-parse", "HEAD").trim();

        assertPolicyAccepts(runPolicy(
                repository, "ci-push", baseOid, tipOid, "develop"));
        String powershell = availablePowerShell();
        if (powershell != null) {
            assertPolicyAccepts(runPowerShellPolicy(
                    repository, powershell,
                    "ci-push", baseOid, tipOid, "develop"));
        }
    }

    @Test
    void hookDispatcherShouldProbePwshBeforeSkippingPowerShellFallback() throws Exception {
        String runPolicy = Files.readString(Path.of(".githooks/run-policy"));
        List<String> violations = new ArrayList<>();

        if (!runPolicy.contains("for candidate in pwsh powershell.exe")) {
            violations.add(".githooks/run-policy does not iterate over pwsh and powershell.exe candidates");
        }
        if (!runPolicy.contains("-Command \"exit 0\"")) {
            violations.add(".githooks/run-policy does not probe whether the PowerShell candidate can actually launch");
        }
        if (!runPolicy.contains("continue")) {
            violations.add(".githooks/run-policy does not continue to powershell.exe when pwsh is present but unusable");
        }

        if (!violations.isEmpty()) {
            fail("Windows hook dispatch must not stop at a broken pwsh shim before trying powershell.exe:\n  "
                    + String.join("\n  ", new TreeSet<>(violations)));
        }
    }

    @Test
    void resourcePolicyImplementationsShouldKeepConstantsAndControlFlowInParity() throws Exception {
        String shellPolicy = Files.readString(Path.of(".githooks/validate-policy.sh"));
        String powershellPolicy = Files.readString(Path.of(".githooks/validate-policy.ps1"));
        List<String> violations = new ArrayList<>();

        Map<String, String> expectedConstants = Map.ofEntries(
                Map.entry("GITHUB_FILE_SIZE_LIMIT_BYTES", "100000000"),
                Map.entry("TRACE_COMPRESSION_THRESHOLD_BYTES", "1048576"),
                Map.entry("RELEASE_TRAILER_CUTOVER_BASE", "45cecf566825aa50612f5e687b2682fc9681aed1"),
                Map.entry("RELEASE_RESOURCE_BASELINE", "45cecf566825aa50612f5e687b2682fc9681aed1"),
                Map.entry("NEXT_ROLLOVER_RESOURCE_BASELINE", "218b8fff1a829c7a509331c453d2f3be7e51533b"),
                Map.entry("NEXT_ROLLOVER_TRAILER_BASELINE", "218b8fff1a829c7a509331c453d2f3be7e51533b"),
                Map.entry("PUBLISHED_RELEASE_TRAILER_BASELINE", "37aeb6b84d6634457616c942187cdd40dd93c24f"),
                Map.entry("SHARED_DEVELOPMENT_TRAILER_BASELINE", "f514a5f13d353550f8421462c773f17f90a04100"),
                Map.entry("RESOURCE_POLICY_CUTOVER", RESOURCE_POLICY_CUTOVER),
                Map.entry("EMPTY_TREE_OID", "4b825dc642cb6eb9a060e54bf8d69288fbee4904"),
                Map.entry("ALL_ZERO_OID", ALL_ZERO_OID),
                Map.entry("POSIX_HOME_ROOT", "/home"),
                Map.entry("VAR_HOME_ROOT", "/var/home"),
                Map.entry("MACOS_HOME_ROOT", "/Users"),
                Map.entry("WINDOWS_USERS_ROOT", "[A-Za-z]:[\\\\/]+[Uu][Ss][Ee][Rr][Ss]"));
        Map<String, String> powershellNames = Map.ofEntries(
                Map.entry("GITHUB_FILE_SIZE_LIMIT_BYTES", "GithubFileSizeLimitBytes"),
                Map.entry("TRACE_COMPRESSION_THRESHOLD_BYTES", "TraceCompressionThresholdBytes"),
                Map.entry("RELEASE_TRAILER_CUTOVER_BASE", "ReleaseTrailerCutoverBase"),
                Map.entry("RELEASE_RESOURCE_BASELINE", "ReleaseResourceBaseline"),
                Map.entry("NEXT_ROLLOVER_RESOURCE_BASELINE", "NextRolloverResourceBaseline"),
                Map.entry("NEXT_ROLLOVER_TRAILER_BASELINE", "NextRolloverTrailerBaseline"),
                Map.entry("PUBLISHED_RELEASE_TRAILER_BASELINE", "PublishedReleaseTrailerBaseline"),
                Map.entry("SHARED_DEVELOPMENT_TRAILER_BASELINE", "SharedDevelopmentTrailerBaseline"),
                Map.entry("RESOURCE_POLICY_CUTOVER", "ResourcePolicyCutover"),
                Map.entry("EMPTY_TREE_OID", "EmptyTreeOid"),
                Map.entry("ALL_ZERO_OID", "AllZeroOid"),
                Map.entry("POSIX_HOME_ROOT", "PosixHomeRoot"),
                Map.entry("VAR_HOME_ROOT", "VarHomeRoot"),
                Map.entry("MACOS_HOME_ROOT", "MacosHomeRoot"),
                Map.entry("WINDOWS_USERS_ROOT", "WindowsUsersRoot"));
        expectedConstants.forEach((shellName, expectedValue) -> {
            String shellValue = policyAssignment(shellPolicy, shellName);
            String powershellValue = policyAssignment(powershellPolicy, "script:" + powershellNames.get(shellName));
            if (!expectedValue.equals(shellValue)) {
                violations.add(".githooks/validate-policy.sh assigns " + shellName + "=" + shellValue
                        + " instead of " + expectedValue);
            }
            if (!expectedValue.equals(powershellValue)) {
                violations.add(".githooks/validate-policy.ps1 assigns " + powershellNames.get(shellName)
                        + "=" + powershellValue + " instead of " + expectedValue);
            }
        });

        // Exact reviewed published commits; see docs/project/release-rollover.md.
        List<String> expectedExemptCommits = List.of(
                "aafbb4ba77d87b91050a3ab982dbf2398038bf92",
                "306b960af2be7cea46dc8d1358d6c4507962fa40");
        List<String> shellExemptCommits = commitIds(
                policyAssignment(shellPolicy, "REVIEWED_TRAILER_EXEMPT_COMMITS"));
        List<String> powershellExemptCommits = commitIds(
                policyAssignment(powershellPolicy, "script:ReviewedTrailerExemptCommits"));
        if (!expectedExemptCommits.equals(shellExemptCommits)) {
            violations.add(".githooks/validate-policy.sh exempts " + shellExemptCommits
                    + " instead of " + expectedExemptCommits);
        }
        if (!expectedExemptCommits.equals(powershellExemptCommits)) {
            violations.add(".githooks/validate-policy.ps1 exempts " + powershellExemptCommits
                    + " instead of " + expectedExemptCommits);
        }

        String shellStagedCandidates = scriptFunction(shellPolicy, "staged_candidates() {");
        String powershellStagedCandidates = scriptFunction(powershellPolicy, "function Get-StagedCandidates()");
        String shellCommitCandidates = scriptFunction(shellPolicy, "commit_candidates() {");
        String powershellCommitCandidates = scriptFunction(powershellPolicy, "function Get-CommitCandidates(");
        for (String commandArgument : List.of("--no-renames", "--diff-filter=AMT")) {
            if (!shellStagedCandidates.contains(commandArgument)
                    || !powershellStagedCandidates.contains(commandArgument)) {
                violations.add("staged candidate implementations do not both use " + commandArgument);
            }
            if (!shellCommitCandidates.contains(commandArgument)
                    || !powershellCommitCandidates.contains(commandArgument)) {
                violations.add("commit candidate implementations do not both use " + commandArgument);
            }
        }

        String shellCommitMsg = scriptFunction(shellPolicy, "validate_commit_msg_hook() {");
        String powershellCommitMsg = scriptFunction(powershellPolicy, "function Validate-CommitMsgHook(");
        int shellStagedValidation = shellCommitMsg.indexOf("validate_staged_content");
        int shellMergeReturn = shellCommitMsg.indexOf("is_merge_in_progress");
        if (shellStagedValidation < 0 || shellMergeReturn < 0 || shellStagedValidation > shellMergeReturn) {
            violations.add(".githooks/validate-policy.sh commit-msg validates staged content after its merge return");
        }
        int powershellStagedValidation = powershellCommitMsg.indexOf("Validate-StagedContent");
        int powershellMergeReturn = powershellCommitMsg.indexOf("Test-MergeInProgress");
        if (powershellStagedValidation < 0
                || powershellMergeReturn < 0
                || powershellStagedValidation > powershellMergeReturn) {
            violations.add(".githooks/validate-policy.ps1 commit-msg validates staged content after its merge return");
        }

        String shellCiRange = scriptFunction(shellPolicy, "validate_ci_commit_range() {");
        String powershellCiRange = scriptFunction(powershellPolicy, "function Validate-CiCommitRange(");
        if (!shellCiRange.contains("validate_content_commit_list \"$commits\" \"$head_sha\"")
                || !powershellCiRange.contains("Validate-ContentCommitList $commits $HeadSha")) {
            violations.add("CI commit-range implementations do not validate all commit content and the delivered tip");
        }
        if (!shellCiRange.contains("if [ \"$#\" -gt 2 ]; then")
                || !powershellCiRange.contains("if ($parentFields.Count -gt 2)")) {
            violations.add("CI commit-range implementations do not both limit trailer checks to non-merge commits");
        }
        if (!shellCiRange.contains("case \" $REVIEWED_TRAILER_EXEMPT_COMMITS \" in")
                || !powershellCiRange.contains("$script:ReviewedTrailerExemptCommits -ccontains $commit")) {
            violations.add("CI commit-range implementations do not both skip the reviewed exempt commits");
        }

        if (!violations.isEmpty()) {
            fail("shell and PowerShell must share policy values, Git candidate commands, and validation order:\n  "
                    + String.join("\n  ", new TreeSet<>(violations)));
        }
    }

    @Test
    void powershellResourcePolicyShouldUseFixedCutoverAndCaseSensitiveBranchIdentity() throws Exception {
        String powershellPolicy = Files.readString(POWERSHELL_POLICY_SCRIPT);
        String ciPush = scriptFunction(powershellPolicy, "function Validate-CiPush(");
        String ciNewRef = scriptFunction(powershellPolicy, "function Validate-CiNewRef(");
        List<String> violations = new ArrayList<>();

        if (!ciPush.contains("Validate-CiNewRef $AfterSha")
                || !ciNewRef.contains("$script:ResourcePolicyCutover")
                || !ciNewRef.contains("\"merge-base\"")
                || !ciNewRef.contains("\"--is-ancestor\"")) {
            violations.add("Validate-CiPush does not gate new refs on the fixed resource-policy cutover");
        }
        if (powershellPolicy.contains("function Resolve-PushedRemoteRef(")
                || powershellPolicy.contains("function Get-CiNewRefCommits(")) {
            violations.add("PowerShell still derives new-ref history from mutable peer refs");
        }
        if (!ciPush.contains("$RefName -ceq \"develop\"") || !ciPush.contains("$RefName -ceq \"master\"")) {
            violations.add("Validate-CiPush routes branch names with case-insensitive comparisons");
        }
        if (!violations.isEmpty()) {
            fail("PowerShell CI must use the fixed cutover and preserve case-sensitive Git branch identity:\n  "
                    + String.join("\n  ", violations));
        }
    }

    @Test
    void powershellResourcePolicyShouldMatchFailClosedShellDiagnostics() throws Exception {
        String shellPolicy = Files.readString(POLICY_SCRIPT);
        String powershellPolicy = Files.readString(POWERSHELL_POLICY_SCRIPT);
        List<String> violations = new ArrayList<>();

        List<String> shellDiagnostics = List.of(
                "\\`$path\\` is a symlink whose committed target blob could not be read.",
                "delivered tip tree $tip contains a malformed object id for $path.",
                "delivered tip tree $tip contains a truncated object id for $path.");
        List<String> powershellDiagnostics = List.of(
                "``$path`` is a symlink whose committed target blob could not be read.",
                "delivered tip tree $Tip contains a malformed object id for $path.",
                "delivered tip tree $Tip contains a truncated object id for $path.");
        for (int i = 0; i < shellDiagnostics.size(); i++) {
            if (!shellPolicy.contains(shellDiagnostics.get(i))) {
                violations.add(".githooks/validate-policy.sh is missing expected diagnostic "
                        + shellDiagnostics.get(i));
            }
            if (!powershellPolicy.contains(powershellDiagnostics.get(i))) {
                violations.add(".githooks/validate-policy.ps1 is missing matching diagnostic "
                        + powershellDiagnostics.get(i));
            }
        }

        if (!violations.isEmpty()) {
            fail("fail-closed PowerShell diagnostics must communicate the same reason as shell:\n  "
                    + String.join("\n  ", violations));
        }
    }

    @Test
    void resourcePolicyHookDispatchersShouldBeTrackedExecutable() throws Exception {
        String runPolicy = Files.readString(Path.of(".githooks/run-policy"));
        List<String> violations = new ArrayList<>();

        for (String hook : List.of("pre-commit", "commit-msg", "pre-push")) {
            String path = ".githooks/" + hook;
            String indexEntry = gitOutput(Path.of("."), "ls-files", "--stage", "--", path);
            if (!indexEntry.startsWith("100755 ")) {
                violations.add(path + " must be tracked executable");
            }
            String dispatcher = Files.readString(Path.of(path));
            if (!dispatcher.contains("\"$HOOK_DIR/run-policy\" " + hook)) {
                violations.add(path + " must dispatch " + hook + " through .githooks/run-policy");
            }
        }
        if (!runPolicy.contains("exec \"$HOOK_DIR/validate-policy.sh\" \"$@\"")) {
            violations.add(".githooks/run-policy must preserve the shell fallback and its arguments");
        }
        if (!runPolicy.contains("\"$@\" <&0")) {
            violations.add(".githooks/run-policy must preserve Git hook standard input for PowerShell pre-push");
        }

        if (!violations.isEmpty()) {
            fail("resource policy hook entry points must be executable portable dispatchers:\n  "
                    + String.join("\n  ", new TreeSet<>(violations)));
        }
    }

    /**
     * The trigger policy for the CI and release workflows:
     *
     * <ul>
     *   <li>develop and next pushes run basic CI in integration-smoke.yml -- the
     *       bounded {@code smoke} suite, and no other Maven job -- after the
     *       {@code ci-quiet-period} environment's wait timer, which a newer push
     *       to the branch restarts;</li>
     *   <li>non-draft pull requests into any branch run routine CI in ci.yml
     *       (policy, the bounded smoke suite and guards), re-run when a draft is
     *       marked ready, and are superseded by a newer push to the same pull
     *       request;</li>
     *   <li>master pushes run release.yml only: full validation, native
     *       packaging and publication;</li>
     *   <li>feature and bugfix pushes run nothing;</li>
     *   <li>manual dispatch is the only way into the ROM-fixture jobs:
     *       trace-replay.yml triggers on nothing else, and release.yml's only
     *       when its input is ticked.</li>
     * </ul>
     *
     * <p>Each event gets its own workflow file because Forgejo Actions creates
     * every job of a workflow for every event the workflow triggers on, and
     * leaves a job whose {@code if:} is false waiting until a runner with its
     * labels takes it. A push-only or fixture-runner job in ci.yml therefore
     * left every pull request's commit status pending.
     *
     * <p>Branch policy is not part of the push path: develop and next pushes
     * are validated by push-policy.yml, outside integration-smoke.yml's
     * cancelling concurrency group, and master pushes by release.yml's own
     * {@code ci-push} step; {@link #branchPolicyShouldRunOnPullRequestsAndMasterPushes()}
     * and {@link #pushPolicyShouldRevalidateFromTheLastSuccessfulCheck()} pin them.
     */
    @Test
    void ciAndReleaseTriggersShouldMatchTheBranchPolicy() throws Exception {
        String workflow = normalizeLineEndings(Files.readString(CI_WORKFLOW));
        String smokeWorkflow = normalizeLineEndings(Files.readString(INTEGRATION_SMOKE_WORKFLOW));
        String traceReplay = normalizeLineEndings(Files.readString(TRACE_REPLAY_WORKFLOW));
        String release = normalizeLineEndings(Files.readString(Path.of(".github/workflows/release.yml")));
        List<String> violations = new ArrayList<>();

        String triggers = workflowTriggers(workflow);
        if (!workflowTriggerEvents(triggers).equals(List.of("pull_request", "workflow_dispatch"))) {
            violations.add(".github/workflows/ci.yml must trigger on exactly pull_request and"
                    + " workflow_dispatch, found " + workflowTriggerEvents(triggers)
                    + "; push jobs belong in integration-smoke.yml, or Forgejo leaves them pending on every PR");
        }
        if (!yamlIndentedBlock(triggers, "  workflow_dispatch:", 2).strip().equals("workflow_dispatch:")) {
            violations.add(".github/workflows/ci.yml workflow_dispatch must take no inputs; the ROM-fixture"
                    + " trace replay is its own manual workflow, trace-replay.yml");
        }
        String pullRequestTrigger = yamlIndentedBlock(triggers, "  pull_request:", 2);
        if (!pullRequestTrigger.contains("types: [opened, synchronize, reopened, ready_for_review, closed]")) {
            violations.add(".github/workflows/ci.yml pull_request trigger must include ready_for_review and closed"
                    + " so a draft gets full CI when ready and closing/merging cancels queued runs");
        }
        if (pullRequestTrigger.contains("branches")) {
            violations.add(".github/workflows/ci.yml pull_request trigger must cover every base branch");
        }
        if (!workflow.contains("  group: ci-${{ github.event_name }}-${{ github.event.pull_request.number"
                + " || github.ref }}\n  cancel-in-progress: true\n")) {
            violations.add(".github/workflows/ci.yml must let a newer push supersede the pending or running"
                    + " check for its pull request, per event");
        }

        String smokeTriggers = workflowTriggers(smokeWorkflow);
        if (!workflowTriggerEvents(smokeTriggers).equals(List.of("push"))) {
            violations.add(".github/workflows/integration-smoke.yml must trigger on push only, found "
                    + workflowTriggerEvents(smokeTriggers));
        }
        if (!yamlIndentedBlock(smokeTriggers, "  push:", 2).stripTrailing().equals(
                "  push:\n    branches:\n      - develop\n      - next")) {
            violations.add(".github/workflows/integration-smoke.yml push trigger must list exactly develop and next;"
                    + " feature branches get CI from a pull request, master from release.yml");
        }
        if (!smokeWorkflow.contains("  group: integration-smoke-${{ github.ref }}\n  cancel-in-progress: true\n")) {
            violations.add(".github/workflows/integration-smoke.yml must let a newer push supersede the pending"
                    + " or running check for its integration branch");
        }

        String traceTriggers = workflowTriggers(traceReplay);
        if (!workflowTriggerEvents(traceTriggers).equals(List.of("workflow_dispatch"))) {
            violations.add(".github/workflows/trace-replay.yml ROM-fixture trace replay must stay manual opt-in:"
                    + " trigger on workflow_dispatch only, found " + workflowTriggerEvents(traceTriggers));
        }

        String releaseTriggers = workflowTriggers(release);
        if (!workflowTriggerEvents(releaseTriggers).equals(List.of("push", "workflow_dispatch"))) {
            violations.add(".github/workflows/release.yml must trigger on exactly push and"
                    + " workflow_dispatch, found " + workflowTriggerEvents(releaseTriggers));
        }
        if (!yamlIndentedBlock(releaseTriggers, "  push:", 2).equals("  push:\n    branches: [master]\n")) {
            violations.add(".github/workflows/release.yml push trigger must list master only");
        }
        if (!release.contains("if: github.event_name == 'workflow_dispatch' && inputs.validate_roms")) {
            violations.add(".github/workflows/release.yml ROM-fixture validation must stay manual opt-in");
        }

        String policyJob = yamlIndentedBlock(workflow, "  policy:", 2);
        if (!policyJob.contains("fetch-depth: 0")) {
            violations.add(".github/workflows/ci.yml policy checkout does not fetch full cutover history");
        }
        if (!policyJob.contains(".githooks/validate-policy.sh ci-pr")) {
            violations.add(".github/workflows/ci.yml does not invoke ci-pr policy");
        }
        if (policyJob.contains("\"refs/remotes/origin/${{ github.ref_name }}\"")
                || policyJob.contains("+refs/heads/*:refs/remotes/origin/*")) {
            violations.add(".github/workflows/ci.yml still lets fetched peer refs influence new-branch selection");
        }

        Map<String, String> jobs = yamlJobBlocks(workflow);
        Map<String, String> smokeJobs = yamlJobBlocks(smokeWorkflow);
        String smokeJob = smokeJobs.get("smoke");
        if (smokeJob == null) {
            violations.add(".github/workflows/integration-smoke.yml does not define the smoke job, so a develop or"
                    + " next push runs no tests at all");
        } else {
            if (!smokeJob.contains("run: mvn -Dmse=off -Psmoke test -B")) {
                violations.add(".github/workflows/integration-smoke.yml smoke job does not run the smoke profile directly");
            }
            if (!"github.event_name == 'push'".equals(yamlJobCondition(smokeJob))) {
                violations.add(".github/workflows/integration-smoke.yml smoke job must run on integration pushes only;"
                        + " pull requests run the default smoke suite plus guards");
            }
            // The wait timer lives on the environment (a repository setting a test
            // cannot read); the job must at least keep waiting on it.
            if (!smokeJob.contains("\n    environment: ci-quiet-period\n")) {
                violations.add(".github/workflows/integration-smoke.yml smoke job must wait on the ci-quiet-period"
                        + " environment, or every integration push runs it immediately");
            }
            if (smokeJob.contains("continue-on-error: true")) {
                violations.add(".github/workflows/integration-smoke.yml smoke job is non-blocking, so a red smoke"
                        + " suite reports green");
            }
        }
        for (Map.Entry<String, String> job : smokeJobs.entrySet()) {
            if (job.getValue().contains("mvn ") && !"smoke".equals(job.getKey())) {
                violations.add(".github/workflows/integration-smoke.yml Maven-bearing job " + job.getKey()
                        + " must not run on integration pushes; basic push CI is smoke only");
            }
        }

        for (Map.Entry<String, String> job : jobs.entrySet()) {
            if (!job.getValue().contains("mvn ")) {
                continue;
            }
            String jobCondition = yamlJobCondition(job.getValue());
            if (!conditionExcludesPush(jobCondition)) {
                violations.add(".github/workflows/ci.yml Maven-bearing job " + job.getKey()
                        + " must exclude push events; basic push CI is smoke only");
            }
        }
        for (String fullCiJob : List.of("test", "guards")) {
            if (!FULL_CI_JOB_CONDITION.equals(yamlJobCondition(jobs.getOrDefault(fullCiJob, "")))) {
                violations.add(".github/workflows/ci.yml " + fullCiJob + " job must run exactly on full CI: "
                        + FULL_CI_JOB_CONDITION);
            }
        }

        if (!violations.isEmpty()) {
            fail("CI triggers must match the branch policy:\n  "
                    + String.join("\n  ", new TreeSet<>(violations)));
        }
    }

    @Test
    void repositoryShouldForceLfForHookAndWorkflowScripts() throws Exception {
        String attributes = Files.exists(Path.of(".gitattributes"))
                ? normalizeLineEndings(Files.readString(Path.of(".gitattributes")))
                : "";
        List<String> violations = new ArrayList<>();

        if (!attributes.contains(".githooks/* text eol=lf")) {
            violations.add(".gitattributes does not force LF for .githooks/*");
        }
        if (!attributes.contains("*.sh text eol=lf")) {
            violations.add(".gitattributes does not force LF for shell scripts");
        }
        if (!attributes.contains(".github/workflows/*.yml text eol=lf")) {
            violations.add(".gitattributes does not force LF for GitHub workflow YAML");
        }
        if (!attributes.contains(".mvn/maven.config text eol=lf")) {
            violations.add(".gitattributes does not force LF for .mvn/maven.config");
        }

        if (!violations.isEmpty()) {
            fail("local hooks and CI scripts must not break under core.autocrlf=true:\n  "
                    + String.join("\n  ", new TreeSet<>(violations)));
        }
    }

    @Test
    void protectedShellAndWorkflowFilesShouldNotContainCarriageReturns() throws Exception {
        List<String> violations = new ArrayList<>();
        List<Path> protectedFiles = new ArrayList<>();
        protectedFiles.add(Path.of(".github/workflows/ci.yml"));
        protectedFiles.add(Path.of(".github/workflows/release.yml"));
        protectedFiles.add(Path.of(".github/workflows/push-policy.yml"));
        protectedFiles.add(Path.of(".mvn/maven.config"));
        protectedFiles.add(Path.of("src/packaging/assemble-macos-app.sh"));
        try (Stream<Path> hooks = Files.walk(Path.of(".githooks"))) {
            hooks.filter(Files::isRegularFile).forEach(protectedFiles::add);
        }

        for (Path path : protectedFiles) {
            byte[] bytes = Files.readAllBytes(path);
            for (byte b : bytes) {
                if (b == '\r') {
                    violations.add(path.toString().replace('\\', '/'));
                    break;
                }
            }
        }

        if (!violations.isEmpty()) {
            fail("protected shell/workflow files must be LF-only in the working tree:\n  "
                    + String.join("\n  ", new TreeSet<>(violations)));
        }
    }

    @Test
    void branchPolicyShouldRejectRootTracePayloadsToo() throws Exception {
        String shellPolicy = Files.readString(Path.of(".githooks/validate-policy.sh"));
        List<String> violations = new ArrayList<>();

        if (!shellPolicy.contains("aux_state*.jsonl|physics*.csv|*/aux_state*.jsonl|*/physics*.csv")) {
            violations.add(".githooks/validate-policy.sh trace payload size case must match root and nested trace files");
        }

        if (!violations.isEmpty()) {
            fail("branch policy must reject uncompressed trace payloads at trace-directory roots and below:\n  "
                    + String.join("\n  ", new TreeSet<>(violations)));
        }
    }

    @Test
    void branchPolicyShouldRejectRomLikeFilesAnywhere() throws Exception {
        String shellPolicy = Files.readString(Path.of(".githooks/validate-policy.sh"));
        String powershellPolicy = Files.readString(Path.of(".githooks/validate-policy.ps1"));
        List<String> gitignoreLines = Files.readAllLines(Path.of(".gitignore"));
        List<String> violations = new ArrayList<>();

        for (String extension : List.of(".gen", ".smd", ".bin", ".sms", ".gg", ".32x")) {
            if (!shellPolicy.contains(extension)) {
                violations.add(".githooks/validate-policy.sh does not deny " + extension + " files");
            }
            if (!powershellPolicy.contains(extension)) {
                violations.add(".githooks/validate-policy.ps1 does not deny " + extension + " files");
            }
            String ignorePattern = "*" + extension;
            if (!gitignoreLines.contains(ignorePattern)) {
                violations.add(".gitignore does not ignore " + ignorePattern + " in nested directories");
            }
        }
        if (!shellPolicy.contains("is_rom_like_path")) {
            violations.add(".githooks/validate-policy.sh does not define a ROM-like path predicate");
        }
        if (!powershellPolicy.contains("Test-RomLikeTrackedPath")) {
            violations.add(".githooks/validate-policy.ps1 does not define a ROM-like path predicate");
        }
        if (!shellPolicy.contains("ROM_LIKE_DENYLIST_EXTENSIONS")) {
            violations.add(".githooks/validate-policy.sh does not name the ROM-like denylist");
        }
        if (!powershellPolicy.contains("RomLikeDenylistExtensions")) {
            violations.add(".githooks/validate-policy.ps1 does not name the ROM-like denylist");
        }

        if (!violations.isEmpty()) {
            fail("branch policy must reject ROM-like binary files in any tracked directory:\n  "
                    + String.join("\n  ", new TreeSet<>(violations)));
        }
    }

    @Test
    void pomShouldDeclareUtf8BuildEncodings() throws Exception {
        Document pom = parsePom("pom.xml");
        List<String> violations = new ArrayList<>();

        if (!"UTF-8".equals(property(pom, "project.build.sourceEncoding"))) {
            violations.add("pom.xml must set project.build.sourceEncoding=UTF-8");
        }
        if (!"UTF-8".equals(property(pom, "project.reporting.outputEncoding"))) {
            violations.add("pom.xml must set project.reporting.outputEncoding=UTF-8");
        }

        if (!violations.isEmpty()) {
            fail("Maven builds should not depend on platform-default encoding:\n  "
                    + String.join("\n  ", new TreeSet<>(violations)));
        }
    }

    @Test
    void generatedRomDerivedReferenceFixturesShouldNotBeTracked() throws Exception {
        Set<String> trackedResources = trackedFiles("src/test/resources");
        List<String> violations = new ArrayList<>();

        for (String path : trackedResources) {
            if (path.startsWith("src/test/resources/audio-reference/")
                    || path.startsWith("src/test/resources/visual-reference/")
                    || (path.startsWith("src/test/resources/EHZ") && (path.endsWith(".kos") || path.endsWith(".raw")))) {
                violations.add(path);
            }
        }

        if (!violations.isEmpty()) {
            fail("Generated ROM-derived reference fixtures must stay local and untracked:\n  "
                    + String.join("\n  ", violations));
        }
    }

    @Test
    void romGatedTestsShouldUseResolvedRomPathsWithoutDisassemblyFixtures() throws Exception {
        String file = "src/test/java/com/openggf/game/sonic3k/TestSonic3kLifeIconAddresses.java";
        String source = Files.readString(Path.of(file));
        List<String> violations = new ArrayList<>();

        if (source.contains("rom.open(\"s3k.gen\")")) {
            violations.add(file + " opens the default S3K ROM filename instead of the @RequiresRom resolved path");
        }
        if (!source.contains("RomTestUtils.ensureSonic3kRomAvailable()")) {
            violations.add(file + " does not use RomTestUtils.ensureSonic3kRomAvailable()");
        }
        if (source.contains("docs/skdisasm") || source.contains("TAILS_LIFE_ICON_BIN")) {
            violations.add(file + " depends on a local disassembly fixture");
        }

        if (!violations.isEmpty()) {
            fail("@RequiresRom tests should honor configured ROM paths without local disassembly fixtures:\n  "
                    + String.join("\n  ", new TreeSet<>(violations)));
        }
    }

    @Test
    void executableTestsMustNotReadLocalDisassemblyTrees() throws Exception {
        List<String> violations = new ArrayList<>();
        try (var files = Files.walk(Path.of("src/test/java"))) {
            for (Path file : files.filter(path -> path.toString().endsWith(".java")).toList()) {
                String relative = file.toString().replace('\\', '/');
                if (relative.endsWith("TestBuildToolingGuard.java")
                        || relative.endsWith("TestArchitecturalSourceGuard.java")) {
                    continue;
                }
                String source = Files.readString(file);
                if (source.matches("(?s).*Path\\.of\\([^;]{0,300}docs(?:[/\\\", ]+)(?:s1|s2|sk)disasm.*")
                        || source.matches("(?s).*new File\\([^;]{0,300}docs(?:[/\\\", ]+)(?:s1|s2|sk)disasm.*")
                        || source.contains("SKDISASM_PATH")
                        || source.contains("resolveS3kDisassembly")
                        || source.contains("resolveSaveMenuReferenceDir")) {
                    violations.add(relative);
                }
            }
        }
        assertTrue(violations.isEmpty(),
                "Tests must use configured ROMs or committed test resources, never local disassembly trees: "
                        + violations);
    }

    @Test
    void lightningSparkPatternsShouldUseDedicatedVirtualPatternRange() throws Exception {
        String file = "src/main/java/com/openggf/game/sonic3k/objects/LightningSparkObjectInstance.java";
        String source = Files.readString(Path.of(file));
        List<String> violations = new ArrayList<>();

        if (source.contains("SPARK_PATTERN_BASE = 0x20100")) {
            violations.add(file + " allocates spark tiles inside PatternAtlasRange.OBJECTS");
        }
        if (!source.contains("PatternAtlasRange.TRANSIENT_EFFECTS.base()")) {
            violations.add(file + " should allocate spark tiles from PatternAtlasRange.TRANSIENT_EFFECTS");
        }

        if (!violations.isEmpty()) {
            fail("Lightning shield spark patterns must not collide with shared object art allocation:\n  "
                    + String.join("\n  ", new TreeSet<>(violations)));
        }
    }

    @Test
    void releaseTestsShouldNotHideKnownFailingScenariosBehindDisabledAnnotations() throws Exception {
        List<String> violations = new ArrayList<>();
        Set<String> allowedDisabled = Set.of(
                "src/test/java/com/openggf/game/rewind/TestRewindTorture.java",
                "src/test/java/com/openggf/tests/trace/DebugS1Ghz1RingParity.java");
        try (Stream<Path> paths = Files.walk(Path.of("src/test/java"))) {
            paths.filter(path -> path.toString().endsWith(".java"))
                    .forEach(path -> {
                        try {
                            String source = Files.readString(path);
                            if (source.contains("@Disabled")) {
                                String normalized = path.toString().replace('\\', '/');
                                if (!normalized.equals("src/test/java/com/openggf/tests/TestBuildToolingGuard.java")
                                        && !allowedDisabled.contains(normalized)) {
                                    violations.add(normalized);
                                }
                            }
                        } catch (Exception e) {
                            throw new RuntimeException(e);
                        }
                    });
        }

        if (!violations.isEmpty()) {
            fail("known-failing release tests must be fixed, converted to explicit accepted-debt docs, or moved out of the release suite:\n  "
                    + String.join("\n  ", new TreeSet<>(violations)));
        }
    }

    @Test
    void traceReplayBootstrapContractsShouldBeDocumentedAndOutcomeFree() throws Exception {
        String bootstrap = Files.readString(Path.of("src/main/java/com/openggf/trace/TraceReplayBootstrap.java"));
        String discrepancies = Files.readString(Path.of("docs/status/known-discrepancies.md"));
        String roadmap = Files.readString(Path.of("docs/project/release-readiness-roadmap.md"));
        List<String> violations = new ArrayList<>();

        long legacyTracePredicates = Pattern.compile("\\bboolean\\s+isLegacy\\w*Trace\\s*\\(")
                .matcher(bootstrap)
                .results()
                .count();
        if (legacyTracePredicates != 0) {
            violations.add("TraceReplayBootstrap must not expose legacy trace identity predicates");
        }
        if (bootstrap.contains("ALLOW_LEGACY") || discrepancies.contains("Legacy S3K AIZ Intro Trace Replay Bootstrap")
                || roadmap.contains("Accepted Phase 1 release debt: legacy S3K AIZ intro trace bootstrap")) {
            violations.add("legacy S3K AIZ trace bootstrap debt should be removed, not documented as accepted");
        }
        if (!bootstrap.contains("hasRecordedPreLevelPrefix(TraceData trace)")) {
            violations.add("TraceReplayBootstrap should classify recorded pre-level prefixes structurally");
        }
        if (bootstrap.contains("hasPreLevelIntroPrefix()")) {
            violations.add("TraceReplayBootstrap must not schedule replay from legacy pre-level-prefix metadata");
        }
        if (!discrepancies.contains("Pre-Level Intro Prefix Trace Bootstrap Contract")) {
            violations.add("docs/status/known-discrepancies.md does not document the pre-level prefix bootstrap contract");
        }
        if (!discrepancies.contains("S2 Tornado Ride-Start Trace Bootstrap Contract")) {
            violations.add("docs/status/known-discrepancies.md does not document the S2 Tornado ride-start bootstrap contract");
        }
        if (!discrepancies.contains("S2 CNZ Slot-Machine Trace Bootstrap Contract")) {
            violations.add("docs/status/known-discrepancies.md does not document the S2 CNZ slot-machine trace bootstrap contract");
        }
        for (String relative : List.of(
                "src/main/java/com/openggf/trace/TraceReplayBootstrap.java",
                "src/main/java/com/openggf/trace/replay/TraceReplaySessionBootstrap.java")) {
            String source = stripComments(Files.readString(Path.of(relative)));
            for (String retiredAccessor : List.of(
                    "hasSidekickSeedFramePrelude()",
                    "hasPreLevelIntroPrefix()",
                    "preTraceOscillationFrames()")) {
                if (source.contains(retiredAccessor)) {
                    violations.add(relative + " schedules replay from retired metadata "
                            + retiredAccessor);
                }
            }
            violations.addAll(firstRowReplaySchedulingSignals(relative, source));
            if (relative.endsWith("/TraceReplayBootstrap.java")) {
                violations.addAll(completeRunOutcomePhaseSchedulingSignals(relative, source));
            }
        }
        if (!discrepancies.contains("S3K Complete-Run Segment Start-Position Bootstrap Debt")) {
            violations.add("docs/status/known-discrepancies.md does not document the S3K complete-run start-position bootstrap debt");
        }
        if (!roadmap.contains("Release-blocking pre-level intro trace bootstrap")) {
            violations.add("docs/project/release-readiness-roadmap.md does not classify the pre-level intro bootstrap contract");
        }
        if (!roadmap.contains("S3K complete-run segment metadata start-position")) {
            violations.add("docs/project/release-readiness-roadmap.md does not classify the S3K complete-run start-position bootstrap as bounded debt");
        }

        if (!violations.isEmpty()) {
            fail("trace replay exceptions must be explicitly documented and bounded before release:\n  "
                    + String.join("\n  ", new TreeSet<>(violations)));
        }
    }

    @Test
    void s3kStaticSessionStateDebtShouldNotGrow() throws Exception {
        Set<String> signals = new TreeSet<>();
        try (Stream<Path> paths = Files.walk(Path.of("src/main/java/com/openggf/game/sonic3k"))) {
            paths.filter(path -> path.toString().endsWith(".java"))
                    .forEach(path -> {
                        try {
                            signals.addAll(s3kStaticSessionStateSignals(
                                    path.toString().replace('\\', '/'),
                                    Files.readString(path)));
                        } catch (Exception e) {
                            throw new RuntimeException(e);
                        }
                    });
        }

        if (!signals.equals(new TreeSet<>(REVIEWED_S3K_STATIC_SESSION_STATE))) {
            Set<String> added = new TreeSet<>(signals);
            added.removeAll(REVIEWED_S3K_STATIC_SESSION_STATE);
            Set<String> removed = new TreeSet<>(REVIEWED_S3K_STATIC_SESSION_STATE);
            removed.removeAll(signals);
            fail("S3K static session state changed; migrate new active-object/phase bridges to runtime-owned state "
                    + "or document why the release debt list changed"
                    + "\n  added:\n  " + String.join("\n  ", added)
                    + "\n  removed:\n  " + String.join("\n  ", removed));
        }
    }

    @Test
    void regeneratedS3kAizFullRunReplayIsReleaseBlocking() throws Exception {
        String file = "src/test/java/com/openggf/tests/trace/s3k/TestS3kAizTraceReplay.java";
        String source = Files.readString(Path.of(file));
        List<String> violations = new ArrayList<>();

        if (!source.contains("public void replayMatchesTrace() throws Exception")) {
            violations.add(file + " does not override the inherited full replay parity test");
        }
        if (source.contains("@Disabled(")) {
            violations.add(file + " still disables the regenerated full replay");
        }
        if (source.contains("ALLOW_LEGACY_S3K_AIZ_DIAGNOSTIC_HEURISTIC_PROPERTY")) {
            violations.add(file + " still enables the legacy diagnostic AIZ heuristic");
        }
        if (!source.contains("super.replayMatchesTrace();")) {
            violations.add(file + " override should delegate to the base release-blocking implementation");
        }

        if (!violations.isEmpty()) {
            fail("regenerated S3K AIZ full-run replay must count as release parity coverage:\n  "
                    + String.join("\n  ", new TreeSet<>(violations)));
        }
    }

    @Test
    void traceReplayBootstrapPolicySignalsStayBounded() throws Exception {
        Set<String> signals = new TreeSet<>();
        for (String relative : List.of(
                "src/main/java/com/openggf/trace/TraceReplayBootstrap.java",
                "src/main/java/com/openggf/trace/replay/TraceReplaySessionBootstrap.java")) {
            signals.addAll(traceBootstrapPolicySignals(relative, Files.readString(Path.of(relative))));
        }
        Set<String> signalKeys = new TreeSet<>();
        for (String signal : signals) {
            signalKeys.add(tracePolicySignalKey(signal));
        }

        if (!signalKeys.equals(new TreeSet<>(ACCEPTED_TRACE_BOOTSTRAP_POLICY_SIGNALS))) {
            Set<String> added = new TreeSet<>(signalKeys);
            added.removeAll(ACCEPTED_TRACE_BOOTSTRAP_POLICY_SIGNALS);
            Set<String> removed = new TreeSet<>(ACCEPTED_TRACE_BOOTSTRAP_POLICY_SIGNALS);
            removed.removeAll(signalKeys);
            fail("trace replay bootstrap policy signals changed; document and justify any new "
                    + "zone/profile/checkpoint/frame-shape carve-out before release"
                    + "\n  added:\n  " + String.join("\n  ", added)
                    + "\n  removed:\n  " + String.join("\n  ", removed));
        }
    }

    @Test
    void traceReplayBootstrapMustNotHydrateEngineStateFromTraceRows() throws Exception {
        List<String> violations = new ArrayList<>();
        for (String relative : List.of(
                "src/main/java/com/openggf/trace/TraceReplayBootstrap.java",
                "src/main/java/com/openggf/trace/replay/TraceReplaySessionBootstrap.java")) {
            violations.addAll(traceRowHydrationSignals(relative, Files.readString(Path.of(relative))));
        }

        if (!violations.isEmpty()) {
            fail("trace replay bootstrap must not copy trace-row player state back into engine state:\n  "
                    + String.join("\n  ", new TreeSet<>(violations)));
        }
    }

    @Test
    void s2TornadoReplayBootstrapKeepsMetadataCandidateSeparateFromLiveObjectAuthority() throws Exception {
        String sessionBootstrap = Files.readString(Path.of(
                "src/main/java/com/openggf/trace/replay/TraceReplaySessionBootstrap.java"));

        if (sessionBootstrap.contains("usesS2TornadoRideStartForTraceReplay(")) {
            fail("TraceReplaySessionBootstrap must use the metadata-candidate helper name and then "
                    + "narrow through the live ObjB2 Tornado instance before applying Tornado ride-start state");
        }
        if (!sessionBootstrap.contains("isS2TornadoRideStartMetadataCandidate(")) {
            fail("TraceReplaySessionBootstrap should make the metadata/live-object split explicit with "
                    + "isS2TornadoRideStartMetadataCandidate(...)");
        }
    }

    @Test
    void slotMachineReplayBootstrapUsesGenericRuntimeFeatureCapability() throws Exception {
        String bootstrap = Files.readString(Path.of("src/main/java/com/openggf/trace/TraceReplayBootstrap.java"));

        if (bootstrap.contains("hasPerFrameCnzSlotMachineState(")) {
            fail("TraceReplayBootstrap should consume generic slot-machine feature capability metadata, "
                    + "not a CNZ-named fixture predicate.");
        }
        if (!bootstrap.contains("hasPerFrameSlotMachineState(")) {
            fail("TraceReplayBootstrap should use TraceMetadata.hasPerFrameSlotMachineState() "
                    + "for the native slot-machine title-card prelude.");
        }
    }

    @Test
    void s3kReplaySchedulingIgnoresLegacyPhaseControlMetadata() throws Exception {
        List<String> violations = new ArrayList<>();
        for (String relative : List.of(
                "src/main/java/com/openggf/trace/TraceReplayBootstrap.java",
                "src/main/java/com/openggf/trace/replay/TraceReplaySessionBootstrap.java")) {
            String source = stripComments(Files.readString(Path.of(relative)));
            for (String accessor : List.of(
                    "hasSidekickSeedFramePrelude()",
                    "hasPreLevelIntroPrefix()",
                    "preTraceOscillationFrames()")) {
                if (source.contains(accessor)) {
                    violations.add(relative + " schedules S3K replay from " + accessor);
                }
            }
        }

        if (!violations.isEmpty()) {
            fail("S3K replay scheduling must ignore legacy phase-control metadata:\n  "
                    + String.join("\n  ", violations));
        }
    }

    @Test
    void traceReplaySchedulingDoesNotInferPhaseFromFirstRowOutcomeValues() throws Exception {
        List<String> violations = new ArrayList<>();
        for (String relative : List.of(
                "src/main/java/com/openggf/trace/TraceReplayBootstrap.java",
                "src/main/java/com/openggf/trace/replay/TraceReplaySessionBootstrap.java")) {
            String source = Files.readString(Path.of(relative));
            violations.addAll(firstRowReplaySchedulingSignals(relative, source));
            if (relative.endsWith("/TraceReplayBootstrap.java")) {
                violations.addAll(completeRunOutcomePhaseSchedulingSignals(relative, source));
            }
        }
        if (!violations.isEmpty()) {
            fail("trace replay scheduling must not infer execution phase from frame-zero "
                    + "player/sidekick/oscillator outcome values:\n  "
                    + String.join("\n  ", violations));
        }
    }

    @Test
    void s3kOscillatorPreludeDoesNotCallFrameZeroOutcomeHelpers() throws Exception {
        String source = stripComments(Files.readString(
                Path.of("src/main/java/com/openggf/trace/TraceReplayBootstrap.java")));
        int methodStart = source.indexOf(
                "public static int preTraceOscillationFramesForTraceReplay(");
        int methodEnd = source.indexOf(
                "public static int initialOscillationSuppressionFramesForTraceReplay(",
                methodStart);
        if (methodStart < 0 || methodEnd < 0) {
            fail("Could not locate the pre-trace oscillator scheduling method.");
        }

        String schedulingMethod = source.substring(methodStart, methodEnd);
        List<String> violations = List.of(
                        "trace.getFrame(0)",
                        "isS3kCompleteRunInitialHandoffRow(",
                        "isS3kCompleteRunVisibleVelocityHoldRow(",
                        "hasNativeInitialVelocity(",
                        ".stateEquals(",
                        ".xSpeed(",
                        ".ySpeed(",
                        ".gSpeed(")
                .stream()
                .filter(schedulingMethod::contains)
                .toList();

        if (!violations.isEmpty()) {
            fail("S3K oscillator prelude scheduling must not call frame-zero outcome helpers "
                    + "or inspect frame-zero player outcomes:\n  "
                    + String.join("\n  ", violations));
        }
    }

    @Test
    void sampleScannerDetectsTraceBootstrapPolicySignalsButIgnoresComments() {
        List<String> signals = traceBootstrapPolicySignals("sample/TraceReplayBootstrap.java", """
                class TraceReplayBootstrap {
                    /* metadata.zoneId() in docs should not count. */
                    void ok() {
                        // metadata.traceProfile() should not count.
                    }
                    void bad(TraceMetadata metadata, TraceFrame current) {
                        if (metadata.zoneId() == 0 && current.frame() < 4) {
                            run();
                        }
                    }
                }
                """);

        assertEquals(List.of(
                "sample/TraceReplayBootstrap.java:7 - if (metadata.zoneId() == 0 && current.frame() < 4) {"),
                signals);
    }

    @Test
    void sampleScannerDetectsTraceRowHydrationButIgnoresComparisonAndComments() {
        List<String> signals = traceRowHydrationSignals("sample/TraceReplaySessionBootstrap.java", """
                class TraceReplaySessionBootstrap {
                    /* player.setXSpeed(current.xSpeed()) in docs should not count. */
                    void compare(TraceFrame current) {
                        ReplayPrimaryState.fromTraceFrame(current, "trace-vblank");
                    }
                    void bad(TraceFrame current, AbstractPlayableSprite player) {
                        player.setXSpeed(current.xSpeed());
                    }
                }
                """);

        assertEquals(List.of(
                "sample/TraceReplaySessionBootstrap.java:7 - player.setXSpeed(current.xSpeed());"),
                signals);
    }

    @Test
    void sampleScannerDetectsFirstRowOutcomeSchedulingButIgnoresComments() {
        List<String> signals = firstRowReplaySchedulingSignals(
                "sample/TraceReplayBootstrap.java", """
                class TraceReplayBootstrap {
                    // TraceFrame firstFrame = trace.getFrame(0); firstFrame.xSpeed();
                    void bad(TraceData trace) {
                        TraceFrame firstFrame = trace.getFrame(0);
                        if (firstFrame.sidekick().mappingFrame() == 0) {
                            schedulePrelude();
                        }
                    }
                }
                """);

        assertEquals(List.of(
                "sample/TraceReplayBootstrap.java:5 - if (firstFrame.sidekick().mappingFrame() == 0) {"),
                signals);
    }

    @Test
    void preCommitRejectsProtectedRelativeDisassemblyLink(@TempDir Path temporaryDirectory) throws Exception {
        Path repository = newRepository(temporaryDirectory, "protected-relative-link");
        stageSymlink(repository, "docs/skdisasm", "../../shared/skdisasm", true);

        assertPolicyRejects(runPolicy(repository, "pre-commit"), "docs/skdisasm");
    }

    @Test
    void preCommitRejectsUnprotectedAbsolutePosixWindowsAndUncLinks(@TempDir Path temporaryDirectory) throws Exception {
        Path posixRepository = newRepository(temporaryDirectory, "absolute-posix-link");
        String posixPath = "/" + "opt" + "/shared-resource";
        stageSymlink(posixRepository, "docs/external-link", posixPath, false);
        assertPolicyRejects(runPolicy(posixRepository, "pre-commit"), "docs/external-link");

        Path posixHomeRepository = newRepository(temporaryDirectory, "absolute-posix-home-link");
        String posixHomePath = "/" + "home" + "/" + "policy-user" + "/workspace";
        stageSymlink(posixHomeRepository, "docs/home-link", posixHomePath, false);
        assertPolicyRejects(runPolicy(posixHomeRepository, "pre-commit"), "docs/home-link");

        Path windowsRepository = newRepository(temporaryDirectory, "absolute-windows-link");
        String windowsHomePath = "C:" + "\\" + "Users" + "\\" + "policy-user" + "\\workspace";
        stageSymlink(windowsRepository, "docs/windows-link", windowsHomePath, false);
        assertPolicyRejects(runPolicy(windowsRepository, "pre-commit"), "docs/windows-link");

        Path uncRepository = newRepository(temporaryDirectory, "absolute-unc-link");
        String uncPath = "\\" + "\\" + "server" + "\\" + "shared-resource";
        stageSymlink(uncRepository, "docs/unc-link", uncPath, false);
        assertPolicyRejects(runPolicy(uncRepository, "pre-commit"), "docs/unc-link");
    }

    @Test
    void preCommitAcceptsUnprotectedRelativeLink(@TempDir Path temporaryDirectory) throws Exception {
        Path repository = newRepository(temporaryDirectory, "unprotected-relative-link");
        stageSymlink(repository, "docs/portable-link", "../shared/portable-resource", false);

        assertPolicyAccepts(runPolicy(repository, "pre-commit"));
    }

    @Test
    void preCommitTreatsHomebrewTextAsOrdinaryText(@TempDir Path temporaryDirectory) throws Exception {
        Path repository = newRepository(temporaryDirectory, "homebrew-text");
        writeAndStage(repository, "docs/architecture/audits/homebrew.md", "/" + "homebrew" + "/example\n");

        assertPolicyAccepts(runPolicy(repository, "pre-commit"));
    }

    @Test
    void preCommitRejectsPosixAndWindowsUserHomePathsInAddedText(@TempDir Path temporaryDirectory) throws Exception {
        Path posixRepository = newRepository(temporaryDirectory, "posix-home-text");
        String posixHomePath = "/" + "home" + "/policy-user/workspace";
        writeAndStage(posixRepository, "docs/architecture/audits/posix.md", "local checkout: " + posixHomePath + "\n");
        assertPolicyRejects(runPolicy(posixRepository, "pre-commit"), "docs/architecture/audits/posix.md");

        Path windowsRepository = newRepository(temporaryDirectory, "windows-home-text");
        String windowsHomePath = "D:" + "\\" + "Users" + "\\policy-user\\workspace";
        writeAndStage(windowsRepository, "docs/architecture/audits/windows.md", "local checkout: " + windowsHomePath + "\n");
        assertPolicyRejects(runPolicy(windowsRepository, "pre-commit"), "docs/architecture/audits/windows.md");

        Path varHomeRepository = newRepository(temporaryDirectory, "var-home-text");
        String varHomePath = "/" + "var" + "/" + "home" + "/policy-user/workspace";
        writeAndStage(varHomeRepository, "docs/architecture/audits/var-home.md", "local checkout: " + varHomePath + "\n");
        assertPolicyRejects(runPolicy(varHomeRepository, "pre-commit"), "docs/architecture/audits/var-home.md");

        Path macHomeRepository = newRepository(temporaryDirectory, "mac-home-text");
        String macHomePath = "/" + "Users" + "/policy-user/workspace";
        writeAndStage(macHomeRepository, "docs/architecture/audits/mac.md", "local checkout: " + macHomePath + "\n");
        assertPolicyRejects(runPolicy(macHomeRepository, "pre-commit"), "docs/architecture/audits/mac.md");
    }

    @Test
    void shellAndPowerShellInspectOnlyIntroducedMachineLocalPathsInExistingText(
            @TempDir Path temporaryDirectory) throws Exception {
        String grandfatheredHome = "/" + "home" + "/historic-user/checkout";
        String introducedHome = "/" + "home" + "/new-user/checkout";
        String powershell = availablePowerShell();

        Path unchangedRepository = newRepository(temporaryDirectory, "grandfathered-existing-text");
        String existingPath = "docs/architecture/audits/history.md";
        writeAndStage(unchangedRepository, existingPath, "historic checkout: " + grandfatheredHome + "\n");
        commit(unchangedRepository, "historic audit");
        writeAndStage(unchangedRepository, existingPath,
                "historic checkout: " + grandfatheredHome + "\nportable follow-up\n");
        assertPolicyAccepts(runPolicy(unchangedRepository, "pre-commit"));
        if (powershell != null) {
            assertPolicyAccepts(runPowerShellPolicy(unchangedRepository, powershell, "pre-commit"));
        }

        Path modifiedRepository = newRepository(temporaryDirectory, "introduced-existing-text");
        writeAndStage(modifiedRepository, existingPath, "historic checkout: " + grandfatheredHome + "\n");
        commit(modifiedRepository, "historic audit");
        writeAndStage(modifiedRepository, existingPath,
                "historic checkout: " + grandfatheredHome + "\nnew checkout: " + introducedHome + "\n");
        assertPolicyRejects(runPolicy(modifiedRepository, "pre-commit"), existingPath);
        if (powershell != null) {
            assertPolicyRejects(runPowerShellPolicy(modifiedRepository, powershell, "pre-commit"), existingPath);
        }

        Path addedRepository = newRepository(temporaryDirectory, "introduced-new-text");
        String addedPath = "docs/architecture/audits/new.md";
        writeAndStage(addedRepository, addedPath, "new checkout: " + introducedHome + "\n");
        assertPolicyRejects(runPolicy(addedRepository, "pre-commit"), addedPath);
        if (powershell != null) {
            assertPolicyRejects(runPowerShellPolicy(addedRepository, powershell, "pre-commit"), addedPath);
        }
    }

    @Test
    void machineLocalPathGrandfatherExactlyMatchesVerifiedFrontierBaseline() throws Exception {
        byte[] baselineBytes = gitOutput(
                Path.of(".").toAbsolutePath(), "show",
                FRONTIER_GRANDFATHER_BASELINE + ":" + FRONTIER_LOG_PATH)
                .getBytes(StandardCharsets.UTF_8);
        Map<String, Integer> expected = new TreeMap<>();
        for (String line : new String(baselineBytes, StandardCharsets.UTF_8).split("\\R", -1)) {
            if (containsMachineLocalHome(line)) {
                expected.merge(sha256(line), 1, Integer::sum);
            }
        }

        Map<String, Integer> actual = new TreeMap<>();
        String expectedPrefix = ROTATED_PREFIX_MARKER + "\t" + baselineBytes.length + "\t"
                + sha256(baselineBytes) + "\t" + FRONTIER_LOG_PATH;
        int prefixEntries = 0;
        for (String line : Files.readAllLines(MACHINE_LOCAL_PATH_GRANDFATHER)) {
            if (line.equals(expectedPrefix)) {
                prefixEntries++;
                continue;
            }
            assertFalse(line.startsWith("# baseline-prefix\t") && line.endsWith("\t" + FRONTIER_LOG_PATH),
                    "the rotated frontier log must not also pin a must-preserve baseline prefix");
            if (line.isBlank() || line.startsWith("#")) {
                continue;
            }
            String[] fields = line.split("\\t", -1);
            assertEquals(3, fields.length, "grandfather entries must be hash<TAB>count<TAB>path");
            assertEquals(FRONTIER_LOG_PATH, fields[2], "grandfather entries must remain path-scoped");
            assertTrue(fields[0].matches("[0-9a-f]{64}"), "grandfather hash must be lowercase SHA-256");
            assertTrue(Integer.parseInt(fields[1]) > 0, "grandfather occurrence count must be positive");
            assertEquals(null, actual.put(fields[0], Integer.parseInt(fields[1])),
                    "grandfather entries must not be duplicated");
        }

        assertEquals(1, prefixEntries, "grandfather manifest must pin one exact verified prefix");
        assertEquals(expected, actual, "grandfather manifest must have no missing or extra baseline entries");

        // The rotated ledger points at the commit that keeps its full history,
        // that history still begins with the verified prefix, and the live
        // ledger itself carries no machine-local path.
        byte[] archived = gitOutput(Path.of(".").toAbsolutePath(), "show",
                FRONTIER_ROTATION_ARCHIVE + ":" + FRONTIER_LOG_PATH).getBytes(StandardCharsets.UTF_8);
        assertTrue(archived.length > baselineBytes.length, "the archived ledger must extend the verified prefix");
        assertEquals(sha256(baselineBytes), sha256(java.util.Arrays.copyOf(archived, baselineBytes.length)),
                "the archived ledger must begin with the verified prefix");
        String live = Files.readString(Path.of(FRONTIER_LOG_PATH));
        assertTrue(live.contains("git show " + FRONTIER_ROTATION_ARCHIVE + ":" + FRONTIER_LOG_PATH),
                "the live ledger must name the commit that keeps its history");
        assertFalse(live.startsWith(new String(baselineBytes, StandardCharsets.UTF_8)),
                "the live ledger must be rotated, not the grandfathered history");
        assertEquals(List.of(), live.lines().filter(TestBuildToolingGuard::containsMachineLocalHome).toList(),
                "the live ledger must contain no machine-local path");

        String baseline = new String(baselineBytes, StandardCharsets.UTF_8);
        for (Map.Entry<String, Integer> entry : expected.entrySet()) {
            if (entry.getValue() <= 1) {
                continue;
            }
            String repeatedLine = baseline.lines()
                    .filter(line -> {
                        try {
                            return sha256(line).equals(entry.getKey());
                        } catch (Exception exception) {
                            throw new IllegalStateException(exception);
                        }
                    })
                    .findFirst()
                    .orElseThrow();
            String replayed = baseline.replaceFirst(Pattern.quote(repeatedLine + "\n"), "")
                    + repeatedLine + "\n";
            assertFalse(sha256(replayed.getBytes(StandardCharsets.UTF_8)).equals(sha256(baselineBytes)),
                    "moving any multiplicity>1 occurrence must invalidate the prefix");
        }
    }

    @Test
    void shellAndPowerShellGrandfatherOnlyExactHistoricFrontierOccurrences(
            @TempDir Path temporaryDirectory) throws Exception {
        String publishedBaseline = gitOutput(
                Path.of(".").toAbsolutePath(), "show",
                FRONTIER_GRANDFATHER_BASELINE + ":" + FRONTIER_LOG_PATH);
        // Exercise every real grandfathered line/count without rescanning the
        // unrelated 54,000-line narrative for each introduced historical line.
        // The separate published-prefix test keeps full-size integration coverage.
        String baseline = "portable header\nportable context\n"
                + String.join("\n", publishedBaseline.lines()
                        .filter(TestBuildToolingGuard::containsMachineLocalHome).toList()) + "\n";
        Path policies = writeCompactGrandfatherPolicy(temporaryDirectory, publishedBaseline, baseline);
        Path shellPolicy = policies.resolve("validate-policy.sh");
        Path powerShellPolicy = policies.resolve("validate-policy.ps1");
        String historicLine = baseline.lines()
                .filter(TestBuildToolingGuard::containsMachineLocalHome)
                .findFirst()
                .orElseThrow();
        String powershell = availablePowerShell();

        Path exactRepository = newRepository(temporaryDirectory, "grandfather-exact");
        writeAndStage(exactRepository, FRONTIER_LOG_PATH, "portable baseline\n");
        commit(exactRepository, "neutralized frontier");
        writeAndStage(exactRepository, FRONTIER_LOG_PATH, baseline + "portable append\n");
        assertPolicyAccepts(runPolicy(exactRepository, shellPolicy, "pre-commit"));
        if (powershell != null) {
            assertPolicyAccepts(runPowerShellPolicy(exactRepository, powershell, powerShellPolicy, "pre-commit"));
        }

        Path alteredRepository = newRepository(temporaryDirectory, "grandfather-altered");
        writeAndStage(alteredRepository, FRONTIER_LOG_PATH, "portable baseline\n");
        commit(alteredRepository, "neutralized frontier");
        writeAndStage(alteredRepository, FRONTIER_LOG_PATH,
                baseline.replaceFirst(Pattern.quote(historicLine), historicLine + "-altered"));
        assertPolicyRejects(runPolicy(alteredRepository, shellPolicy, "pre-commit"), FRONTIER_LOG_PATH);
        if (powershell != null) {
            assertPolicyRejects(runPowerShellPolicy(alteredRepository, powershell, powerShellPolicy, "pre-commit"), FRONTIER_LOG_PATH);
        }

        Path replayRepository = newRepository(temporaryDirectory, "grandfather-replay");
        writeAndStage(replayRepository, FRONTIER_LOG_PATH, "portable baseline\n");
        commit(replayRepository, "neutralized frontier");
        writeAndStage(replayRepository, FRONTIER_LOG_PATH, baseline + historicLine + "\n");
        assertPolicyRejects(runPolicy(replayRepository, shellPolicy, "pre-commit"), FRONTIER_LOG_PATH);
        if (powershell != null) {
            assertPolicyRejects(runPowerShellPolicy(replayRepository, powershell, powerShellPolicy, "pre-commit"), FRONTIER_LOG_PATH);
        }

        Path deletedRepository = newRepository(temporaryDirectory, "grandfather-deletion");
        writeAndStage(deletedRepository, FRONTIER_LOG_PATH, baseline);
        commit(deletedRepository, "historic frontier");
        String deleted = baseline.replaceFirst(Pattern.quote(historicLine + "\n"), "");
        writeAndStage(deletedRepository, FRONTIER_LOG_PATH, deleted);
        assertPolicyRejects(runPolicy(deletedRepository, shellPolicy, "pre-commit"), FRONTIER_LOG_PATH);
        if (powershell != null) {
            assertPolicyRejects(runPowerShellPolicy(deletedRepository, powershell, powerShellPolicy, "pre-commit"), FRONTIER_LOG_PATH);
        }

        Path replayAfterDeletionRepository = newRepository(temporaryDirectory, "grandfather-replay-after-deletion");
        writeAndStage(replayAfterDeletionRepository, FRONTIER_LOG_PATH, baseline);
        commit(replayAfterDeletionRepository, "historic frontier");
        writeAndStage(replayAfterDeletionRepository, FRONTIER_LOG_PATH, deleted + historicLine + "\n");
        assertPolicyRejects(runPolicy(replayAfterDeletionRepository, shellPolicy, "pre-commit"), FRONTIER_LOG_PATH);
        if (powershell != null) {
            assertPolicyRejects(runPowerShellPolicy(
                    replayAfterDeletionRepository, powershell, powerShellPolicy, "pre-commit"), FRONTIER_LOG_PATH);
        }

        int firstBreak = baseline.indexOf('\n');
        int secondBreak = baseline.indexOf('\n', firstBreak + 1);
        String reordered = baseline.substring(firstBreak + 1, secondBreak + 1)
                + baseline.substring(0, firstBreak + 1)
                + baseline.substring(secondBreak + 1);
        Path reorderedRepository = newRepository(temporaryDirectory, "grandfather-reorder");
        writeAndStage(reorderedRepository, FRONTIER_LOG_PATH, baseline);
        commit(reorderedRepository, "historic frontier");
        writeAndStage(reorderedRepository, FRONTIER_LOG_PATH, reordered);
        assertPolicyRejects(runPolicy(reorderedRepository, shellPolicy, "pre-commit"), FRONTIER_LOG_PATH);
        if (powershell != null) {
            assertPolicyRejects(runPowerShellPolicy(reorderedRepository, powershell, powerShellPolicy, "pre-commit"), FRONTIER_LOG_PATH);
        }

        Path wrongPathRepository = newRepository(temporaryDirectory, "grandfather-wrong-path");
        String wrongPath = "docs/architecture/audits/copied-history.md";
        writeAndStage(wrongPathRepository, wrongPath, "portable baseline\n");
        commit(wrongPathRepository, "portable audit");
        writeAndStage(wrongPathRepository, wrongPath, historicLine + "\n");
        assertPolicyRejects(runPolicy(wrongPathRepository, shellPolicy, "pre-commit"), wrongPath);
        if (powershell != null) {
            assertPolicyRejects(runPowerShellPolicy(wrongPathRepository, powershell, powerShellPolicy, "pre-commit"), wrongPath);
        }

        Path newFileRepository = newRepository(temporaryDirectory, "grandfather-new-file");
        writeAndStage(newFileRepository, FRONTIER_LOG_PATH, historicLine + "\n");
        assertPolicyRejects(runPolicy(newFileRepository, shellPolicy, "pre-commit"), FRONTIER_LOG_PATH);
        if (powershell != null) {
            assertPolicyRejects(runPowerShellPolicy(newFileRepository, powershell, powerShellPolicy, "pre-commit"), FRONTIER_LOG_PATH);
        }

        // Rotation: pre-rotation commits still replay under the historic
        // prefix, the clean rotated ledger passes, and after rotation neither
        // a new machine-local path nor a restored historic line is allowed.
        Path rotationRepository = newRepository(temporaryDirectory, "grandfather-rotation");
        writeAndStage(rotationRepository, FRONTIER_LOG_PATH, "portable baseline\n");
        commit(rotationRepository, "neutralized frontier");
        String rotationBase = gitOutput(rotationRepository, "rev-parse", "HEAD").trim();
        writeAndStage(rotationRepository, FRONTIER_LOG_PATH, baseline + "portable append\n");
        commit(rotationRepository, "historic frontier");
        writeAndStage(rotationRepository, FRONTIER_LOG_PATH, baseline + "portable append\nlater append\n");
        commit(rotationRepository, "historic frontier append");
        String rotatedLedger = "# Rotated ledger\nportable entry\n";
        writeAndStage(rotationRepository, FRONTIER_LOG_PATH, rotatedLedger);
        assertPolicyAccepts(runPolicy(rotationRepository, shellPolicy, "pre-commit"));
        if (powershell != null) {
            assertPolicyAccepts(runPowerShellPolicy(rotationRepository, powershell, powerShellPolicy, "pre-commit"));
        }
        commit(rotationRepository, "rotate frontier");
        String rotatedTip = gitOutput(rotationRepository, "rev-parse", "HEAD").trim();
        assertPolicyAccepts(runContentRange(rotationRepository, shellPolicy, powershell, powerShellPolicy,
                rotationBase, rotatedTip, false));

        String newHome = "new checkout: " + "/" + "home" + "/new-user/checkout";
        for (String added : List.of(newHome, historicLine)) {
            writeAndStage(rotationRepository, FRONTIER_LOG_PATH, rotatedLedger + added + "\n");
            assertPolicyRejects(runPolicy(rotationRepository, shellPolicy, "pre-commit"), FRONTIER_LOG_PATH);
            if (powershell != null) {
                assertPolicyRejects(runPowerShellPolicy(
                        rotationRepository, powershell, powerShellPolicy, "pre-commit"), FRONTIER_LOG_PATH);
            }
        }
        writeAndStage(rotationRepository, FRONTIER_LOG_PATH, rotatedLedger + historicLine + "\n");
        commit(rotationRepository, "restore archived line");
        String restoredTip = gitOutput(rotationRepository, "rev-parse", "HEAD").trim();
        assertPolicyRejects(runContentRange(rotationRepository, shellPolicy, powershell, powerShellPolicy,
                rotatedTip, restoredTip, false), FRONTIER_LOG_PATH);
        assertPolicyRejects(runContentRange(rotationRepository, shellPolicy, powershell, powerShellPolicy,
                rotatedTip, restoredTip, true), FRONTIER_LOG_PATH);
    }

    @Test
    void shellAndPowerShellStillRequireAnyBaselinePrefixByteForByte(
            @TempDir Path temporaryDirectory) throws Exception {
        // No path uses the must-preserve marker today, but both hooks keep it
        // for append-only histories, and disasm_citations reads the same marker.
        String historicLine = "historic checkout: " + "/" + "home" + "/historic-user/checkout";
        String baseline = "portable header\n" + historicLine + "\n";
        Path policies = Files.createDirectories(temporaryDirectory.resolve("baseline-prefix-policy"));
        Files.copy(POLICY_SCRIPT, policies.resolve("validate-policy.sh"));
        Files.copy(POWERSHELL_POLICY_SCRIPT, policies.resolve("validate-policy.ps1"));
        String path = "docs/architecture/audits/append-only.md";
        Files.writeString(policies.resolve(MACHINE_LOCAL_PATH_GRANDFATHER.getFileName()),
                "# baseline-prefix\t" + baseline.getBytes(StandardCharsets.UTF_8).length + "\t"
                        + sha256(baseline) + "\t" + path + "\n"
                        + sha256(historicLine) + "\t1\t" + path + "\n");
        Path shellPolicy = policies.resolve("validate-policy.sh");
        Path powerShellPolicy = policies.resolve("validate-policy.ps1");
        String powershell = availablePowerShell();

        Path repository = newRepository(temporaryDirectory, "baseline-prefix");
        writeAndStage(repository, path, baseline);
        commit(repository, "append-only history");
        writeAndStage(repository, path, baseline + "portable append\n");
        assertPolicyAccepts(runPolicy(repository, shellPolicy, "pre-commit"));
        if (powershell != null) {
            assertPolicyAccepts(runPowerShellPolicy(repository, powershell, powerShellPolicy, "pre-commit"));
        }

        // Unlike a rotated prefix, removing the history is still rejected.
        writeAndStage(repository, path, "portable rewrite\n");
        ProcessResult shell = runPolicy(repository, shellPolicy, "pre-commit");
        assertPolicyRejects(shell, path);
        assertTrue(shell.output().contains("does not preserve its verified historic prefix"), shell.output());
        if (powershell != null) {
            ProcessResult result = runPowerShellPolicy(repository, powershell, powerShellPolicy, "pre-commit");
            assertPolicyRejects(result, path);
            assertTrue(result.output().contains("does not preserve its verified historic prefix"), result.output());
        }
    }

    /**
     * Replays a commit range through the content policy only (a non-integration
     * ref skips trailer checks). Runs the PowerShell policy when requested and
     * available; otherwise the shell policy.
     */
    private static ProcessResult runContentRange(
            Path repository, Path shellPolicy, String powershell, Path powerShellPolicy,
            String base, String tip, boolean usePowerShell) throws Exception {
        String ref = "feature/frontier-rotation";
        if (usePowerShell && powershell != null) {
            return runPowerShellPolicy(repository, powershell, powerShellPolicy, "ci-push", base, tip, ref);
        }
        return run(repository, List.of("sh", shellPolicy.toString(), "ci-push", base, tip, ref), null);
    }

    @Test
    void shellAndPowerShellPreservePublishedFrontierPrefixOnAppendAndTamper(
            @TempDir Path temporaryDirectory) throws Exception {
        String baseline = gitOutput(Path.of(".").toAbsolutePath(), "show",
                FRONTIER_GRANDFATHER_BASELINE + ":" + FRONTIER_LOG_PATH);
        String historicLine = baseline.lines()
                .filter(TestBuildToolingGuard::containsMachineLocalHome).findFirst().orElseThrow();
        String powershell = availablePowerShell();
        Path repository = newRepository(temporaryDirectory, "published-frontier");
        writeAndStage(repository, FRONTIER_LOG_PATH, baseline);
        commit(repository, "published frontier");

        // Normal full-size appends must preserve the real manifest's byte prefix.
        // Restoring historical lines from a neutral parent is covered by the compact matrix.
        writeAndStage(repository, FRONTIER_LOG_PATH, baseline + "portable append\n");
        assertPolicyAccepts(runPolicy(repository, "pre-commit"));
        if (powershell != null) {
            assertPolicyAccepts(runPowerShellPolicy(repository, powershell, "pre-commit"));
        }

        writeAndStage(repository, FRONTIER_LOG_PATH,
                baseline.replaceFirst(Pattern.quote(historicLine), historicLine + "-altered"));
        assertPolicyRejects(runPolicy(repository, "pre-commit"), FRONTIER_LOG_PATH);
        if (powershell != null) {
            assertPolicyRejects(runPowerShellPolicy(repository, powershell, "pre-commit"), FRONTIER_LOG_PATH);
        }
    }

    @Test
    void shellAndPowerShellAcceptTheRealRotationAndRejectLaterMachineLocalPaths(
            @TempDir Path temporaryDirectory) throws Exception {
        String archived = gitOutput(Path.of(".").toAbsolutePath(), "show",
                FRONTIER_ROTATION_ARCHIVE + ":" + FRONTIER_LOG_PATH);
        String historicLine = archived.lines()
                .filter(TestBuildToolingGuard::containsMachineLocalHome).findFirst().orElseThrow();
        String live = Files.readString(Path.of(FRONTIER_LOG_PATH));
        String powershell = availablePowerShell();
        Path repository = newRepository(temporaryDirectory, "rotated-frontier");
        writeAndStage(repository, FRONTIER_LOG_PATH, archived);
        commit(repository, "pre-rotation frontier");

        // The real rotation commit, from the archived ledger to the live one.
        writeAndStage(repository, FRONTIER_LOG_PATH, live);
        assertPolicyAccepts(runPolicy(repository, "pre-commit"));
        if (powershell != null) {
            assertPolicyAccepts(runPowerShellPolicy(repository, powershell, "pre-commit"));
        }
        commit(repository, "rotate frontier");

        String newHome = "new checkout: " + "/" + "home" + "/new-user/checkout";
        for (String added : List.of(newHome, historicLine)) {
            writeAndStage(repository, FRONTIER_LOG_PATH, live + added + "\n");
            assertPolicyRejects(runPolicy(repository, "pre-commit"), FRONTIER_LOG_PATH);
            if (powershell != null) {
                assertPolicyRejects(runPowerShellPolicy(repository, powershell, "pre-commit"), FRONTIER_LOG_PATH);
            }
        }
    }

    private static Path writeCompactGrandfatherPolicy(
            Path temporaryDirectory, String publishedBaseline, String compactBaseline) throws Exception {
        Path policies = Files.createDirectories(temporaryDirectory.resolve("compact-policy"));
        Files.copy(POLICY_SCRIPT, policies.resolve("validate-policy.sh"));
        Files.copy(POWERSHELL_POLICY_SCRIPT, policies.resolve("validate-policy.ps1"));
        String manifest = Files.readString(MACHINE_LOCAL_PATH_GRANDFATHER);
        String publishedPrefix = ROTATED_PREFIX_MARKER + "\t"
                + publishedBaseline.getBytes(StandardCharsets.UTF_8).length + "\t"
                + sha256(publishedBaseline) + "\t" + FRONTIER_LOG_PATH;
        String compactPrefix = ROTATED_PREFIX_MARKER + "\t"
                + compactBaseline.getBytes(StandardCharsets.UTF_8).length + "\t"
                + sha256(compactBaseline) + "\t" + FRONTIER_LOG_PATH;
        assertTrue(manifest.contains(publishedPrefix), "fixture must start from the verified published prefix");
        // Only the prefix bytes change. Keep all real path/hash/count allowances,
        // including duplicate occurrences, and execute byte-identical policy scripts.
        Files.writeString(policies.resolve(MACHINE_LOCAL_PATH_GRANDFATHER.getFileName()),
                manifest.replace(publishedPrefix, compactPrefix));
        return policies;
    }

    @Test
    void shellAndPowerShellRejectWindowsHomePathsWithPortableSeparatorForms(
            @TempDir Path temporaryDirectory) throws Exception {
        Map<String, String> forms = new LinkedHashMap<>();
        forms.put("forward", "C:" + "/" + "Users" + "/policy-user/workspace");
        forms.put("backward", "D:" + "\\" + "Users" + "\\policy-user\\workspace");
        forms.put("mixed", "E:" + "\\" + "Users" + "/policy-user\\workspace");
        forms.put("doubled", "F:" + "\\\\" + "Users" + "\\\\policy-user\\\\workspace");
        String powershell = availablePowerShell();

        for (Map.Entry<String, String> form : forms.entrySet()) {
            Path repository = newRepository(temporaryDirectory, "windows-home-" + form.getKey());
            String relativePath = "docs/architecture/audits/" + form.getKey() + ".md";
            writeAndStage(repository, relativePath, "local checkout: " + form.getValue() + "\n");

            assertPolicyRejects(runPolicy(repository, "pre-commit"), relativePath);
            if (powershell != null) {
                assertPolicyRejects(runPowerShellPolicy(repository, powershell, "pre-commit"), relativePath);
            }
        }
    }

    @Test
    void preCommitRejectsRootMergeAndHandoverScratchArtifacts(@TempDir Path temporaryDirectory) throws Exception {
        Path mergeRepository = newRepository(temporaryDirectory, "merge-status-scratch");
        writeAndStage(mergeRepository, "MERGE-STATUS-incident.md", "temporary status\n");
        assertPolicyRejects(runPolicy(mergeRepository, "pre-commit"), "MERGE-STATUS-incident.md");

        Path handoverRepository = newRepository(temporaryDirectory, "handover-scratch");
        writeAndStage(handoverRepository, "HANDOVER-incident.md", "temporary handover\n");
        assertPolicyRejects(runPolicy(handoverRepository, "pre-commit"), "HANDOVER-incident.md");
    }

    @Test
    void preCommitAcceptsClassifiedArchitectureAudit(@TempDir Path temporaryDirectory) throws Exception {
        Path repository = newRepository(temporaryDirectory, "classified-audit");
        writeAndStage(repository, "docs/architecture/audits/HANDOVER-incident.md", "retained engineering audit\n");

        assertPolicyAccepts(runPolicy(repository, "pre-commit"));
    }

    @Test
    void preCommitAcceptsNestedPathBelowHandoverNamedDirectory(@TempDir Path temporaryDirectory) throws Exception {
        Path repository = newRepository(temporaryDirectory, "nested-handover-guide");
        writeAndStage(repository, "HANDOVER-guides/summary.md", "retained contributor guide\n");

        assertPolicyAccepts(runPolicy(repository, "pre-commit"));
    }

    @Test
    void stagedAndPublishedTypeChangesCannotHideAbsoluteSymlinkHistory(@TempDir Path temporaryDirectory) throws Exception {
        Path remote = newBareRemote(temporaryDirectory, "type-change-remote");
        Path repository = newRepository(temporaryDirectory, "type-change-local");
        writeAndStage(repository, "docs/portable-resource", "regular base\n");
        commit(repository, "initial regular resource");
        addRemoteAndPush(repository, remote, "main");
        git(repository, "switch", "-c", "feature/type-change");

        Files.delete(repository.resolve("docs/portable-resource"));
        stageSymlink(repository, "docs/portable-resource", "/" + "opt" + "/machine-resource", false);
        assertPolicyRejects(runPolicy(repository, "pre-commit"), "docs/portable-resource");
        commit(repository, "replace regular resource with absolute link");

        Files.delete(repository.resolve("docs/portable-resource"));
        writeAndStage(repository, "docs/portable-resource", "regular restored\n");
        commit(repository, "restore regular resource");
        String localOid = gitOutput(repository, "rev-parse", "HEAD").trim();

        assertPolicyRejects(runPolicyWithInput(repository, "refs/heads/feature/type-change " + localOid
                + " refs/heads/feature/type-change " + ALL_ZERO_OID + "\n",
                "pre-push", "origin", remote.toString()), "docs/portable-resource");

        Path ciRepository = newCutoverRepository(
                temporaryDirectory, "type-change-ci", "feature/type-change-ci");
        writeAndStage(ciRepository, "docs/portable-resource", "regular base\n");
        commit(ciRepository, "add regular resource");
        Files.delete(ciRepository.resolve("docs/portable-resource"));
        stageSymlink(ciRepository, "docs/portable-resource", "/" + "opt" + "/machine-resource", false);
        commit(ciRepository, "replace regular resource with absolute link");
        Files.delete(ciRepository.resolve("docs/portable-resource"));
        writeAndStage(ciRepository, "docs/portable-resource", "regular restored\n");
        commit(ciRepository, "restore regular resource");
        String ciTip = gitOutput(ciRepository, "rev-parse", "HEAD").trim();
        assertPolicyRejects(runPolicy(
                ciRepository, "ci-push", ALL_ZERO_OID, ciTip, "feature/type-change-ci"),
                "docs/portable-resource");
    }

    @Test
    void canonicalDisassembliesStayOptionalAndTrackableWhileLocalReferencesStayIgnored(
            @TempDir Path temporaryDirectory) throws Exception {
        Path repository = newRepository(temporaryDirectory, "disassembly-ignore");
        installProjectIgnoreRules(repository);
        for (String disassembly : canonicalDisassemblyPaths()) {
            Path directory = repository.resolve(disassembly);
            Files.createDirectories(directory);
            ProcessResult result = run(
                    repository, List.of("git", "check-ignore", "-q", "--", disassembly), null);
            assertTrue(result.exitCode() != 0,
                    () -> "canonical submodule path must be trackable: " + disassembly);
            Files.delete(directory);
        }
        for (String disassembly : localDisassemblyPaths()) {
            Path directory = repository.resolve(disassembly);
            Files.createDirectories(directory);
            assertGitSucceeds(repository, "check-ignore", "-q", "--", disassembly);
            Files.delete(directory);

            Files.createSymbolicLink(directory, Path.of("../shared/" + directory.getFileName()));
            assertGitSucceeds(repository, "check-ignore", "-q", "--", disassembly);
            Files.delete(directory);
        }

        String developerSetup = Files.readString(Path.of("docs/guide/contributing/dev-setup.md"));
        assertFalse(developerSetup.contains("git clone --recurse-submodules"),
                "the default developer clone must not initialize optional disassembly references");
        assertTrue(Pattern.compile("(?m)^git clone(?: --branch develop)? https://git\\.openggf\\.com/OpenGGF/OpenGGF\\.git\\s*$")
                        .matcher(developerSetup).find(),
                "the default developer setup must use an ordinary clone, optionally selecting develop");
        assertTrue(developerSetup.contains("git submodule update --init"),
                "disassembly-backed development must retain an explicit opt-in command");

        for (String agentGuide : List.of("AGENTS.md")) {
            String guidance = Files.readString(Path.of(agentGuide))
                    .toLowerCase(Locale.ROOT)
                    .replaceAll("\\s+", " ");
            assertTrue(guidance.contains("optional development references"),
                    () -> agentGuide + " must classify the disassemblies as optional development references");
            assertTrue(guidance.contains("builds, tests, and runtime do not require them"),
                    () -> agentGuide + " must keep the disassemblies outside the project dependency graph");
        }

        try (Stream<Path> workflows = Files.walk(Path.of(".github/workflows"))) {
            for (Path workflow : workflows
                    .filter(Files::isRegularFile)
                    .filter(path -> {
                        String name = path.getFileName().toString().toLowerCase(Locale.ROOT);
                        return name.endsWith(".yml") || name.endsWith(".yaml");
                    })
                    .toList()) {
                String source = Files.readString(workflow);
                assertFalse(workflowInitializesOptionalSubmodules(source),
                        () -> workflow + " must build and test without initialized disassembly submodules");
            }
        }

        assertTrue(workflowInitializesOptionalSubmodules("submodules: recursive # checkout input\n"));
        assertTrue(workflowInitializesOptionalSubmodules("submodules: 'TRUE'\n"));
        assertTrue(workflowInitializesOptionalSubmodules("run: git submodule update --init\n"));
        assertTrue(workflowInitializesOptionalSubmodules(
                "run: git clone https://example.invalid/repository.git --recurse-submodules\n"));
        assertTrue(workflowInitializesOptionalSubmodules(
                "run: git clone --recursive https://example.invalid/repository.git\n"));
        assertFalse(workflowInitializesOptionalSubmodules("submodules: false\n"));
        assertFalse(workflowInitializesOptionalSubmodules("run: git status --short\n"));
    }

    @Test
    void traceChaserStaysExactOptionalAndOutsideOrdinaryBuilds() throws Exception {
        String modules = Files.readString(Path.of(".gitmodules"));
        assertTrue(modules.contains("[submodule \"tools/tracechaser\"]"));
        assertTrue(modules.contains("url = https://github.com/OpenGGF/TraceChaser.git"));
        assertFalse(modules.substring(modules.indexOf("[submodule \"tools/tracechaser\"]"))
                .contains("branch ="), "TraceChaser must never float on a branch");
        assertEquals("160000 " + TestTraceChaserBoundaryGuard.PIN + " 0\ttools/tracechaser",
                gitOutput(Path.of("."), "ls-files", "-s", "--", "tools/tracechaser").strip());

        String pom = Files.readString(Path.of("pom.xml"));
        String releaseGroups = directChildText(directChild(profileById(parsePom("pom.xml"),
                "full-suite"), "properties"), "surefire.excludedGroups");
        assertTrue(Set.of(releaseGroups.split(",")).contains("tracechaser-integration"),
                "release validation must keep the optional TraceChaser subprocesses separate");
        assertTrue(pom.contains("<excludedGroups>${surefire.excludedGroups}</excludedGroups>"));
        assertTrue(pom.contains("<id>tracechaser-integration</id>"));
        for (String agentGuide : List.of("AGENTS.md")) {
            String guidance = Files.readString(Path.of(agentGuide));
            assertTrue(guidance.contains("optional pinned `tools/tracechaser/` submodule"));
            assertTrue(guidance.contains(
                    "git submodule update --init --recursive tools/tracechaser"));
        }
        try (Stream<Path> workflows = Files.walk(Path.of(".github/workflows"))) {
            for (Path workflow : workflows.filter(Files::isRegularFile).toList()) {
                assertFalse(workflowInitializesOptionalSubmodules(Files.readString(workflow)),
                        () -> workflow + " must not initialize optional TraceChaser");
            }
        }
    }

    private static boolean workflowInitializesOptionalSubmodules(String source) {
        Pattern checkoutSetting = Pattern.compile(
                "(?im)^\\s*submodules\\s*:\\s*(['\"]?)(?:true|recursive)\\1\\s*(?:#.*)?$");
        Pattern directInitialization = Pattern.compile(
                "(?im)\\bgit\\s+submodule\\s+(?:init|update)\\b");
        Pattern recursiveClone = Pattern.compile(
                "(?im)\\bgit\\s+clone\\b[^\\r\\n]*--(?:recurse-submodules|recursive)\\b");
        return checkoutSetting.matcher(source).find()
                || directInitialization.matcher(source).find()
                || recursiveClone.matcher(source).find();
    }

    @Test
    void mergeHooksRejectProtectedLinkStagedDuringConflictResolution(@TempDir Path temporaryDirectory) throws Exception {
        Path repository = newRepository(temporaryDirectory, "merge-resolution-link");
        prepareConflictedMerge(repository);
        stageSymlink(repository, "docs/skdisasm", "../../shared/skdisasm", true);
        writeAndStage(repository, "conflict.txt", "resolved\n");
        Path message = repository.resolve("merge-message.txt");
        Files.writeString(message, "Merge topic\n");

        assertPolicyRejects(runPolicy(repository, "pre-commit"), "docs/skdisasm");
        assertPolicyRejects(runPolicy(repository, "commit-msg", message.toString()), "docs/skdisasm");
    }

    @Test
    void trailerDebtBaselineMustNotHideLaterResourceViolations(
            @TempDir Path temporaryDirectory) throws Exception {
        Path repository = newRepository(temporaryDirectory, "trailer-debt-resource-check");
        createInitialCommit(repository);
        String resourceCutover = gitOutput(repository, "rev-parse", "HEAD").trim();
        String trace = "src/test/resources/traces/policy-debt/physics.csv";
        writeAndStage(repository, trace, "x".repeat(1_048_576));
        commit(repository, "historical trailer debt with a resource violation");
        String trailerCutover = gitOutput(repository, "rev-parse", "HEAD").trim();
        deleteAndStage(repository, trace);
        commit(repository, """
                chore: remove trace

                Changelog: n/a
                Guide: n/a
                Known-Discrepancies: n/a
                S3K-Known-Discrepancies: n/a
                Agent-Docs: n/a
                Configuration-Docs: n/a
                Skills: n/a
                """);
        String candidate = gitOutput(repository, "rev-parse", "HEAD").trim();
        Path policy = temporaryDirectory.resolve("trailer-debt-policy.sh");
        Files.writeString(policy, Files.readString(POLICY_SCRIPT)
                .replace("RELEASE_TRAILER_CUTOVER_BASE=45cecf566825aa50612f5e687b2682fc9681aed1",
                        "RELEASE_TRAILER_CUTOVER_BASE=" + trailerCutover)
                .replace("RESOURCE_POLICY_CUTOVER=" + RESOURCE_POLICY_CUTOVER,
                        "RESOURCE_POLICY_CUTOVER=" + resourceCutover));
        assertPolicyRejects(run(repository, List.of("sh", policy.toString(), "ci-push",
                resourceCutover, candidate, "master"), null), "uncompressed trace payload");
    }

    @Test
    void resourceCutoverMustNotDiscardCommitsStillSubjectToTrailerChecks(
            @TempDir Path temporaryDirectory) throws Exception {
        Path repository = newRepository(temporaryDirectory, "independent-cutovers");
        createInitialCommit(repository);
        String trailerCutover = gitOutput(repository, "rev-parse", "HEAD").trim();
        writeAndStage(repository, "notes.txt", "requires trailers\n");
        commit(repository, "missing trailers after their cutover");
        String resourceCutover = gitOutput(repository, "rev-parse", "HEAD").trim();
        writeAndStage(repository, "later.txt", "valid later work\n");
        commit(repository, """
                chore: later work

                Changelog: n/a
                Guide: n/a
                Known-Discrepancies: n/a
                S3K-Known-Discrepancies: n/a
                Agent-Docs: n/a
                Configuration-Docs: n/a
                Skills: n/a
                """);
        String candidate = gitOutput(repository, "rev-parse", "HEAD").trim();
        Path policy = temporaryDirectory.resolve("cutover-policy.sh");
        Files.writeString(policy, Files.readString(POLICY_SCRIPT)
                .replace("RELEASE_TRAILER_CUTOVER_BASE=45cecf566825aa50612f5e687b2682fc9681aed1",
                        "RELEASE_TRAILER_CUTOVER_BASE=" + trailerCutover)
                .replace("RESOURCE_POLICY_CUTOVER=" + RESOURCE_POLICY_CUTOVER,
                        "RESOURCE_POLICY_CUTOVER=" + resourceCutover));
        assertPolicyRejects(run(repository, List.of("sh", policy.toString(), "ci-push",
                trailerCutover, candidate, "master"), null), "documentation policy");
    }

    @Test
    void releaseContentChecksShouldGrandfatherOnlyHistoryBeforeTheResourceCutover(
            @TempDir Path temporaryDirectory) throws Exception {
        Path repository = newCutoverRepository(temporaryDirectory, "release-history", "feature/release-history");
        String legacyBase = gitOutput(repository, "rev-parse",
                "978aadfe960b0b0b7f617b2b8ff3c266fdb46618^").trim();
        assertPolicyAccepts(runPolicy(repository, "ci-push", legacyBase,
                RESOURCE_POLICY_CUTOVER, "feature/release-history"));

        String trace = "src/test/resources/traces/policy-regression/physics.csv";
        writeAndStage(repository, trace, "x".repeat(1_048_576));
        commit(repository, "introduce oversized trace after cutover");
        deleteAndStage(repository, trace);
        commit(repository, "remove trace from final tree");
        String candidate = gitOutput(repository, "rev-parse", "HEAD").trim();
        assertPolicyRejects(runPolicy(repository, "ci-push", legacyBase,
                candidate, "feature/release-history"), "uncompressed trace payload");
    }

    @Test
    void prePushRejectsExistingBranchUpdateContainingBadMerge(@TempDir Path temporaryDirectory) throws Exception {
        Path remote = newBareRemote(temporaryDirectory, "existing-branch-remote");
        Path repository = newRepository(temporaryDirectory, "existing-branch-local");
        createInitialCommit(repository);
        addRemoteAndPush(repository, remote, "main");
        createBadMerge(repository);
        String localOid = gitOutput(repository, "rev-parse", "HEAD").trim();
        String remoteOid = gitOutput(repository, "rev-parse", "origin/main").trim();

        assertPolicyRejects(runPolicyWithInput(repository, "refs/heads/main " + localOid
                + " refs/heads/main " + remoteOid + "\n", "pre-push", "origin", remote.toString()), "docs/skdisasm");
    }

    @Test
    void existingCiRangeAcceptsCommitThatRemovesBaseViolation(@TempDir Path temporaryDirectory) throws Exception {
        Path repository = newRepository(temporaryDirectory, "existing-range-removal");
        createInitialCommit(repository);
        stageSymlink(repository, "docs/skdisasm", "../../shared/skdisasm", true);
        commit(repository, "base contains old generated link");
        String baseOid = gitOutput(repository, "rev-parse", "HEAD").trim();
        deleteAndStage(repository, "docs/skdisasm");
        commit(repository, "remove old generated link");
        String cleanTipOid = gitOutput(repository, "rev-parse", "HEAD").trim();

        assertPolicyAccepts(runPolicy(
                repository, "ci-push", baseOid, cleanTipOid, "feature/removal-only"));
    }

    @Test
    void prePushAndCiPushRejectNewBranchWithEarlierUniqueBadCommit(@TempDir Path temporaryDirectory) throws Exception {
        Path remote = newBareRemote(temporaryDirectory, "new-branch-remote");
        Path repository = newRepository(temporaryDirectory, "new-branch-local");
        createInitialCommit(repository);
        addRemoteAndPush(repository, remote, "main");
        git(repository, "switch", "-c", "feature/clean-tip");
        stageSymlink(repository, "docs/skdisasm", "../../shared/skdisasm", true);
        commit(repository, "bad link");
        deleteAndStage(repository, "docs/skdisasm");
        commit(repository, "remove generated link");
        String localOid = gitOutput(repository, "rev-parse", "HEAD").trim();

        assertPolicyRejects(runPolicyWithInput(repository, "refs/heads/feature/clean-tip " + localOid
                + " refs/heads/feature/clean-tip " + ALL_ZERO_OID + "\n", "pre-push", "origin", remote.toString()), "docs/skdisasm");

        Path ciRepository = newCutoverRepository(
                temporaryDirectory, "new-branch-ci", "feature/clean-tip-ci");
        stageSymlink(ciRepository, "docs/skdisasm", "../../shared/skdisasm", true);
        commit(ciRepository, "bad post-cutover link");
        deleteAndStage(ciRepository, "docs/skdisasm");
        commit(ciRepository, "remove post-cutover link");
        String ciTip = gitOutput(ciRepository, "rev-parse", "HEAD").trim();
        assertPolicyRejects(runPolicy(
                ciRepository, "ci-push", ALL_ZERO_OID, ciTip, "feature/clean-tip-ci"), "docs/skdisasm");
    }

    @Test
    void newBranchFromRemediatedRemoteHistoryDoesNotRescanPublishedBadCommit(@TempDir Path temporaryDirectory) throws Exception {
        Path remote = newBareRemote(temporaryDirectory, "remediated-remote");
        Path repository = newRepository(temporaryDirectory, "remediated-local");
        createInitialCommit(repository);
        stageSymlink(repository, "docs/skdisasm", "../../shared/skdisasm", true);
        commit(repository, "old bad link");
        deleteAndStage(repository, "docs/skdisasm");
        commit(repository, "remediate old link");
        addRemoteAndPush(repository, remote, "main");
        git(repository, "switch", "-c", "feature/clean-from-remediated", "origin/main");
        writeAndStage(repository, "docs/architecture/audits/new-work.md", "clean unpublished work\n");
        commit(repository, "clean feature work");
        String localOid = gitOutput(repository, "rev-parse", "HEAD").trim();

        assertPolicyAccepts(runPolicyWithInput(repository, "refs/heads/feature/clean-from-remediated " + localOid
                + " refs/heads/feature/clean-from-remediated " + ALL_ZERO_OID + "\n", "pre-push", "origin", remote.toString()));

        Path ciRepository = newCutoverRepository(
                temporaryDirectory, "remediated-ci", "feature/clean-from-cutover");
        writeAndStage(ciRepository, "docs/architecture/audits/new-work.md", "clean post-cutover work\n");
        commit(ciRepository, "clean post-cutover work");
        String ciTip = gitOutput(ciRepository, "rev-parse", "HEAD").trim();
        assertPolicyAccepts(runPolicy(
                ciRepository, "ci-push", ALL_ZERO_OID, ciTip, "feature/clean-from-cutover"));
    }

    @Test
    void prePushToNewRemoteSkipsHistoryPublishedOnAnotherRemote(@TempDir Path temporaryDirectory) throws Exception {
        Path origin = newBareRemote(temporaryDirectory, "published-origin");
        Path mirror = newBareRemote(temporaryDirectory, "empty-mirror");
        Path repository = newRepository(temporaryDirectory, "mirror-local");
        createInitialCommit(repository);
        stageSymlink(repository, "docs/skdisasm", "../../shared/skdisasm", true);
        commit(repository, "old bad link");
        deleteAndStage(repository, "docs/skdisasm");
        commit(repository, "remediate old link");
        addRemoteAndPush(repository, origin, "main");
        git(repository, "remote", "add", "mirror", mirror.toString());
        String publishedOid = gitOutput(repository, "rev-parse", "HEAD").trim();

        // Everything is already on origin, so a first push to the mirror rescans nothing.
        assertPolicyAccepts(runPolicyWithInput(repository, "refs/heads/main " + publishedOid
                + " refs/heads/main " + ALL_ZERO_OID + "\n", "pre-push", "mirror", mirror.toString()));

        // A bad commit that no remote has is still checked on its way to the mirror.
        git(repository, "switch", "-c", "feature/unpublished");
        stageSymlink(repository, "docs/skdisasm", "../../shared/skdisasm", true);
        commit(repository, "new bad link");
        deleteAndStage(repository, "docs/skdisasm");
        commit(repository, "remove new link");
        String unpublishedOid = gitOutput(repository, "rev-parse", "HEAD").trim();
        assertPolicyRejects(runPolicyWithInput(repository, "refs/heads/feature/unpublished " + unpublishedOid
                + " refs/heads/feature/unpublished " + ALL_ZERO_OID + "\n", "pre-push", "mirror", mirror.toString()),
                "docs/skdisasm");
    }

    @Test
    void policyReadsNonAsciiPathNames(@TempDir Path temporaryDirectory) throws Exception {
        Path remote = newBareRemote(temporaryDirectory, "non-ascii-remote");
        Path repository = newRepository(temporaryDirectory, "non-ascii-local");
        createInitialCommit(repository);
        addRemoteAndPush(repository, remote, "main");
        git(repository, "switch", "-c", "feature/non-ascii");
        String path = "docs/architecture/audits/Maxim\u2019s notes.md";
        writeAndStage(repository, path, "clean notes\n");

        assertPolicyAccepts(runPolicy(repository, "pre-commit"));
        String powershell = availablePowerShell();
        if (powershell != null) {
            assertPolicyAccepts(runPowerShellPolicy(repository, powershell, "pre-commit"));
        }

        commit(repository, "add notes with a non-ASCII name");
        String localOid = gitOutput(repository, "rev-parse", "HEAD").trim();
        assertPolicyAccepts(runPolicyWithInput(repository, "refs/heads/feature/non-ascii " + localOid
                + " refs/heads/feature/non-ascii " + ALL_ZERO_OID + "\n", "pre-push", "origin", remote.toString()));
    }

    @Test
    void ciNewBranchesRejectSharedBadHistoryRegardlessOfPeerRefs(@TempDir Path temporaryDirectory)
            throws Exception {
        Path repository = newCutoverRepository(
                temporaryDirectory, "peer-new-refs", "feature/peer-a");
        stageSymlink(repository, "docs/skdisasm", "../../shared/skdisasm", true);
        commit(repository, "shared bad post-cutover link");
        deleteAndStage(repository, "docs/skdisasm");
        commit(repository, "shared clean removal");
        String localOid = gitOutput(repository, "rev-parse", "HEAD").trim();
        git(repository, "update-ref", "refs/remotes/origin/feature/peer-a", localOid);
        git(repository, "update-ref", "refs/remotes/origin/feature/peer-b", localOid);

        assertPolicyRejects(runPolicy(
                repository, "ci-push", ALL_ZERO_OID, localOid, "feature/peer-a"), "docs/skdisasm");
        assertPolicyRejects(runPolicy(
                repository, "ci-push", ALL_ZERO_OID, localOid, "feature/peer-b"), "docs/skdisasm");
    }

    @Test
    void ciNewBranchFailsClosedWhenCutoverIsMissingOrUnreachable(@TempDir Path temporaryDirectory)
            throws Exception {
        Path missingRepository = newRepository(temporaryDirectory, "missing-cutover");
        createInitialCommit(missingRepository);
        String missingTip = gitOutput(missingRepository, "rev-parse", "HEAD").trim();
        ProcessResult missingResult = runPolicy(
                missingRepository, "ci-push", ALL_ZERO_OID, missingTip, "feature/missing-cutover");
        assertTrue(missingResult.exitCode() != 0,
                () -> "missing cutover object must reject new-ref CI:\n" + missingResult.output());
        assertTrue(missingResult.output().contains(RESOURCE_POLICY_CUTOVER),
                () -> "missing-cutover rejection must identify the fixed boundary:\n" + missingResult.output());

        Path unrelatedRepository = newRepository(temporaryDirectory, "unreachable-cutover");
        createInitialCommit(unrelatedRepository);
        String unrelatedTip = gitOutput(unrelatedRepository, "rev-parse", "HEAD").trim();
        // Borrow immutable objects without fetching/packing the project's history.
        // Only this fixture gets the alternate; its independent root and refs stay local.
        String sourceObjects = gitOutput(Path.of("."), "rev-parse",
                "--path-format=absolute", "--git-path", "objects").trim();
        Files.writeString(unrelatedRepository.resolve(".git/objects/info/alternates"), sourceObjects + "\n");
        assertEquals(RESOURCE_POLICY_CUTOVER,
                gitOutput(unrelatedRepository, "rev-parse", "--verify", RESOURCE_POLICY_CUTOVER + "^{commit}").trim());
        assertEquals(1, run(unrelatedRepository,
                List.of("git", "merge-base", "--is-ancestor", RESOURCE_POLICY_CUTOVER, unrelatedTip), null).exitCode(),
                "fixture must contain the cutover object without making it an ancestor of its tip");
        ProcessResult unrelatedResult = runPolicy(
                unrelatedRepository, "ci-push", ALL_ZERO_OID, unrelatedTip, "feature/unreachable-cutover");
        assertTrue(unrelatedResult.exitCode() != 0,
                () -> "unreachable cutover must reject new-ref CI:\n" + unrelatedResult.output());
        assertTrue(unrelatedResult.output().contains("ancestor"),
                () -> "unreachable-cutover rejection must explain ancestry:\n" + unrelatedResult.output());
    }

    @Test
    void ciPushFailsClosedWhenTipTreeEnumerationIsMalformed(@TempDir Path temporaryDirectory) throws Exception {
        Path repository = newRepository(temporaryDirectory, "tip-tree-failure");
        createInitialCommit(repository);
        String baseOid = gitOutput(repository, "rev-parse", "HEAD").trim();
        writeAndStage(repository, "clean.txt", "clean tip\n");
        commit(repository, "clean tip");
        String localOid = gitOutput(repository, "rev-parse", "HEAD").trim();

        Path fakeBin = temporaryDirectory.resolve("tip-tree-fake-bin");
        Files.createDirectories(fakeBin);
        Path fakeGit = fakeBin.resolve("git");
        Files.writeString(fakeGit, """
                #!/bin/sh
                if [ "$1" = "ls-tree" ] && [ "$2" = "-r" ]; then
                    printf '100644 blob not-an-object-id\tclean.txt\n'
                    exit 0
                fi
                PATH="$ORIGINAL_PATH"
                export PATH
                exec git "$@"
                """);
        assertTrue(fakeGit.toFile().setExecutable(true), "test git wrapper must be executable");
        String originalPath = System.getenv("PATH");
        String path = fakeBin + System.getProperty("path.separator") + originalPath;

        ProcessResult result = runPolicy(repository,
                Map.of("PATH", path, "ORIGINAL_PATH", originalPath),
                "ci-push", baseOid, localOid, "feature/tree-failure");

        assertTrue(result.exitCode() != 0, () -> "malformed tree enumeration must reject the push:\n" + result.output());
        assertTrue(result.output().contains("delivered tip tree"),
                () -> "failure must identify malformed delivered tip tree data:\n" + result.output());
    }

    @Test
    void prePushAcceptsDeletedRef(@TempDir Path temporaryDirectory) throws Exception {
        Path remote = newBareRemote(temporaryDirectory, "deleted-ref-remote");
        Path repository = newRepository(temporaryDirectory, "deleted-ref-local");
        createInitialCommit(repository);
        addRemoteAndPush(repository, remote, "main");
        String remoteOid = gitOutput(repository, "rev-parse", "origin/main").trim();

        assertPolicyAccepts(runPolicyWithInput(repository, "(delete) " + ALL_ZERO_OID
                + " refs/heads/obsolete " + remoteOid + "\n", "pre-push", "origin", remote.toString()));
    }

    @Test
    void postCheckoutCreatesRelativeDisassemblyLinkToMainRepository(@TempDir Path temporaryDirectory) throws Exception {
        Path mainRepository = newRepository(temporaryDirectory, "checkout-main");
        createInitialCommit(mainRepository);
        Files.createDirectories(mainRepository.resolve("docs/skdisasm"));
        Files.writeString(mainRepository.resolve("docs/skdisasm/marker.txt"), "source\n");
        Path linkedWorktree = temporaryDirectory.resolve("checkout-linked-worktree");
        git(mainRepository, "worktree", "add", "-b", "feature/linked", linkedWorktree.toString());
        Files.createDirectories(linkedWorktree.resolve("docs"));

        ProcessResult result = run(linkedWorktree, List.of("bash", POST_CHECKOUT_HOOK.toString(), ALL_ZERO_OID, ALL_ZERO_OID, "1"), null);
        assertEquals(0, result.exitCode(), () -> "post-checkout failed:\n" + result.output());
        Path link = linkedWorktree.resolve("docs/skdisasm");
        assertTrue(Files.isSymbolicLink(link), "post-checkout must create the missing disassembly link");
        Path target = Files.readSymbolicLink(link);
        assertFalse(target.isAbsolute(), "worktree link target must not contain an absolute machine path: " + target);
        assertEquals(mainRepository.resolve("docs/skdisasm").toRealPath(), link.getParent().resolve(target).toRealPath());
    }

    @Test
    void postCheckoutLeavesTrackedDisassemblyGitlinkAvailableForSubmoduleInitialization(
            @TempDir Path temporaryDirectory) throws Exception {
        Path mainRepository = newRepository(temporaryDirectory, "checkout-submodule-main");
        createInitialCommit(mainRepository);
        stageGitlink(mainRepository, "docs/skdisasm", gitOutput(mainRepository, "rev-parse", "HEAD").trim());
        commit(mainRepository, "track disassembly submodule");
        Path localCheckout = mainRepository.resolve("docs/skdisasm");
        Files.createDirectories(localCheckout);
        Files.writeString(localCheckout.resolve("marker.txt"), "local checkout\n");
        Path linkedWorktree = temporaryDirectory.resolve("checkout-submodule-worktree");
        git(mainRepository, "worktree", "add", "-b", "feature/submodule", linkedWorktree.toString());

        ProcessResult result = run(linkedWorktree,
                List.of("bash", POST_CHECKOUT_HOOK.toString(), ALL_ZERO_OID, ALL_ZERO_OID, "1"), null);

        assertEquals(0, result.exitCode(), () -> "post-checkout failed:\n" + result.output());
        assertFalse(Files.isSymbolicLink(linkedWorktree.resolve("docs/skdisasm")),
                "tracked gitlink must remain available to git submodule update --init");
    }

    @Test
    void postCheckoutMigratesLegacyAbsoluteLinkToExpectedMainResource(@TempDir Path temporaryDirectory)
            throws Exception {
        Path mainRepository = newRepository(temporaryDirectory, "legacy-link-main");
        createInitialCommit(mainRepository);
        Path source = mainRepository.resolve("docs/skdisasm");
        Files.createDirectories(source);
        Files.writeString(source.resolve("marker.txt"), "source\n");
        Path linkedWorktree = temporaryDirectory.resolve("legacy-link-worktree");
        git(mainRepository, "worktree", "add", "-b", "feature/legacy-link", linkedWorktree.toString());
        Path link = linkedWorktree.resolve("docs/skdisasm");
        Files.createDirectories(link.getParent());
        Files.createSymbolicLink(link, source.toAbsolutePath());

        ProcessResult result = run(linkedWorktree,
                List.of("bash", POST_CHECKOUT_HOOK.toString(), ALL_ZERO_OID, ALL_ZERO_OID, "1"), null);

        assertEquals(0, result.exitCode(), () -> "post-checkout failed:\n" + result.output());
        Path target = Files.readSymbolicLink(link);
        assertFalse(target.isAbsolute(), "legacy absolute link must be replaced with a relative target: " + target);
        assertEquals(source.toRealPath(), link.getParent().resolve(target).toRealPath());
    }

    @Test
    void postCheckoutPreservesUnknownAbsoluteSymlink(@TempDir Path temporaryDirectory) throws Exception {
        Path mainRepository = newRepository(temporaryDirectory, "unknown-link-main");
        createInitialCommit(mainRepository);
        Files.createDirectories(mainRepository.resolve("docs/skdisasm"));
        Path unknownSource = temporaryDirectory.resolve("user-owned-skdisasm");
        Files.createDirectories(unknownSource);
        Path linkedWorktree = temporaryDirectory.resolve("unknown-link-worktree");
        git(mainRepository, "worktree", "add", "-b", "feature/unknown-link", linkedWorktree.toString());
        Path link = linkedWorktree.resolve("docs/skdisasm");
        Files.createDirectories(link.getParent());
        Path originalTarget = unknownSource.toAbsolutePath();
        Files.createSymbolicLink(link, originalTarget);

        ProcessResult result = run(linkedWorktree,
                List.of("bash", POST_CHECKOUT_HOOK.toString(), ALL_ZERO_OID, ALL_ZERO_OID, "1"), null);

        assertEquals(0, result.exitCode(), () -> "post-checkout failed:\n" + result.output());
        assertEquals(originalTarget, Files.readSymbolicLink(link),
                "unknown user-authored symlink must remain untouched");
        assertEquals(unknownSource.toRealPath(), link.toRealPath());
    }

    @Test
    void postCheckoutRepairsRelativeLinkBrokenByWorktreeMove(@TempDir Path temporaryDirectory)
            throws Exception {
        Path mainRepository = newRepository(temporaryDirectory, "moved-link-main");
        createInitialCommit(mainRepository);
        Path source = mainRepository.resolve("config.yaml");
        Files.writeString(source, "source\n");
        Path linkedWorktree = temporaryDirectory.resolve("moved-link-worktree");
        git(mainRepository, "worktree", "add", "-b", "feature/moved-link", linkedWorktree.toString());
        // Written for a worktree nested two levels inside the main checkout.
        Path link = linkedWorktree.resolve("config.yaml");
        Files.createSymbolicLink(link, Path.of("../../config.yaml"));
        assertFalse(Files.exists(link), "fixture link must be broken at the moved location");

        ProcessResult result = run(linkedWorktree,
                List.of("bash", POST_CHECKOUT_HOOK.toString(), ALL_ZERO_OID, ALL_ZERO_OID, "1"), null);

        assertEquals(0, result.exitCode(), () -> "post-checkout failed:\n" + result.output());
        Path target = Files.readSymbolicLink(link);
        assertFalse(target.isAbsolute(), "repaired link must stay relative: " + target);
        assertEquals(source.toRealPath(), link.toRealPath());
    }

    @Test
    void postCheckoutPreservesBrokenRelativeLinkToDifferentResource(@TempDir Path temporaryDirectory)
            throws Exception {
        Path mainRepository = newRepository(temporaryDirectory, "foreign-link-main");
        createInitialCommit(mainRepository);
        Files.writeString(mainRepository.resolve("config.yaml"), "source\n");
        Path linkedWorktree = temporaryDirectory.resolve("foreign-link-worktree");
        git(mainRepository, "worktree", "add", "-b", "feature/foreign-link", linkedWorktree.toString());
        Path link = linkedWorktree.resolve("config.yaml");
        Path originalTarget = Path.of("../elsewhere/personal.yaml");
        Files.createSymbolicLink(link, originalTarget);

        ProcessResult result = run(linkedWorktree,
                List.of("bash", POST_CHECKOUT_HOOK.toString(), ALL_ZERO_OID, ALL_ZERO_OID, "1"), null);

        assertEquals(0, result.exitCode(), () -> "post-checkout failed:\n" + result.output());
        assertEquals(originalTarget, Files.readSymbolicLink(link),
                "broken user-authored link to another resource must remain untouched");
    }

    @Test
    void postCheckoutCreatesRelativeDisassemblyLinkWhenDestinationParentIsMissing(@TempDir Path temporaryDirectory) throws Exception {
        Path mainRepository = newRepository(temporaryDirectory, "missing-parent-main");
        createInitialCommit(mainRepository);
        Files.createDirectories(mainRepository.resolve("docs/skdisasm"));
        Files.writeString(mainRepository.resolve("docs/skdisasm/marker.txt"), "source\n");
        Path linkedWorktree = temporaryDirectory.resolve("missing-parent-worktree");
        git(mainRepository, "worktree", "add", "-b", "feature/missing-parent", linkedWorktree.toString());
        assertFalse(Files.exists(linkedWorktree.resolve("docs")), "fixture must start without the destination parent");

        ProcessResult result = run(linkedWorktree, List.of("bash", POST_CHECKOUT_HOOK.toString(), ALL_ZERO_OID, ALL_ZERO_OID, "1"), null);
        assertEquals(0, result.exitCode(), () -> "post-checkout failed:\n" + result.output());
        Path link = linkedWorktree.resolve("docs/skdisasm");
        assertTrue(Files.isSymbolicLink(link), "post-checkout must create the missing-parent disassembly link");
        Path target = Files.readSymbolicLink(link);
        assertFalse(target.isAbsolute(), "missing-parent worktree link target must remain relative: " + target);
        assertEquals(mainRepository.resolve("docs/skdisasm").toRealPath(), link.getParent().resolve(target).toRealPath());
    }

    @Test
    void postCheckoutFailsWithoutRemovingDestinationForUnsupportedCommonGitDirectory(@TempDir Path temporaryDirectory) throws Exception {
        Path mainRepository = newRepository(temporaryDirectory, "unsupported-common-dir-main");
        createInitialCommit(mainRepository);
        Files.createDirectories(mainRepository.resolve("docs/skdisasm"));
        Path linkedWorktree = temporaryDirectory.resolve("unsupported-common-dir-worktree");
        git(mainRepository, "worktree", "add", "-b", "feature/unsupported-common-dir", linkedWorktree.toString());
        Path destination = linkedWorktree.resolve("docs/skdisasm");
        Files.createDirectories(destination);

        Path fakeBin = temporaryDirectory.resolve("fake-bin");
        Files.createDirectories(fakeBin);
        Path fakeGit = fakeBin.resolve("git");
        Files.writeString(fakeGit, """
                #!/bin/sh
                if [ \"$1\" = \"rev-parse\" ] && [ \"$2\" = \"--path-format=relative\" ] && [ \"$3\" = \"--git-common-dir\" ]; then
                    echo unsupported-common-dir
                    exit 0
                fi
                PATH=\"$ORIGINAL_PATH\"
                export PATH
                exec git \"$@\"
                """);
        assertTrue(fakeGit.toFile().setExecutable(true), "test git wrapper must be executable");
        String originalPath = System.getenv("PATH");
        String path = fakeBin + System.getProperty("path.separator") + originalPath;

        ProcessResult result = run(linkedWorktree,
                List.of("bash", POST_CHECKOUT_HOOK.toString(), ALL_ZERO_OID, ALL_ZERO_OID, "1"),
                null,
                Map.of("PATH", path, "ORIGINAL_PATH", originalPath));

        assertTrue(result.exitCode() != 0, () -> "unsupported common Git directory must fail:\n" + result.output());
        assertTrue(result.output().contains("Unsupported common Git directory"),
                () -> "failure must explain the unsupported common Git directory:\n" + result.output());
        assertTrue(Files.isDirectory(destination), "unsupported layout must not remove the empty destination directory");
        assertFalse(Files.isSymbolicLink(destination), "unsupported layout must not create a destination link");
    }

    private static Path newRepository(Path temporaryDirectory, String name) throws Exception {
        Path repository = temporaryDirectory.resolve(name);
        Files.createDirectories(repository);
        git(repository, "init", "-b", "main");
        git(repository, "config", "user.name", "Policy Test");
        git(repository, "config", "user.email", "policy-test@example.invalid");
        git(repository, "config", "gc.auto", "0");
        git(repository, "config", "maintenance.auto", "false");
        return repository;
    }

    private static Path newCutoverRepository(Path temporaryDirectory, String name, String branch) throws Exception {
        Path repository = temporaryDirectory.resolve(name);
        Path sourceRepository = Path.of(".").toAbsolutePath().normalize();
        ProcessResult clone = run(temporaryDirectory,
                List.of("git", "clone", "--shared", "--no-checkout",
                        sourceRepository.toString(), repository.toString()),
                null);
        assertEquals(0, clone.exitCode(), () -> "could not create shared cutover fixture:\n" + clone.output());
        git(repository, "config", "user.name", "Policy Test");
        git(repository, "config", "user.email", "policy-test@example.invalid");
        git(repository, "config", "gc.auto", "0");
        git(repository, "config", "maintenance.auto", "false");
        git(repository, "switch", "-c", branch, RESOURCE_POLICY_CUTOVER);
        return repository;
    }

    private static Path newBareRemote(Path temporaryDirectory, String name) throws Exception {
        Path remote = temporaryDirectory.resolve(name + ".git");
        ProcessResult result = run(temporaryDirectory, List.of("git", "init", "--bare", remote.toString()), null);
        assertEquals(0, result.exitCode(), () -> "could not create bare remote:\n" + result.output());
        return remote;
    }

    private static void createInitialCommit(Path repository) throws Exception {
        writeAndStage(repository, "README.md", "fixture\n");
        commit(repository, "initial fixture");
    }

    private static void installProjectIgnoreRules(Path repository) throws Exception {
        Files.copy(PROJECT_GITIGNORE, repository.resolve(".gitignore"));
    }

    private static void addRemoteAndPush(Path repository, Path remote, String branch) throws Exception {
        git(repository, "remote", "add", "origin", remote.toString());
        git(repository, "push", "-u", "origin", branch);
    }

    private static void prepareConflictedMerge(Path repository) throws Exception {
        writeAndStage(repository, "conflict.txt", "base\n");
        commit(repository, "base conflict file");
        git(repository, "switch", "-c", "topic");
        writeAndStage(repository, "conflict.txt", "topic\n");
        commit(repository, "topic conflict");
        git(repository, "switch", "main");
        writeAndStage(repository, "conflict.txt", "main\n");
        commit(repository, "main conflict");
        ProcessResult merge = run(repository, List.of("git", "merge", "topic"), null);
        assertTrue(merge.exitCode() != 0, "fixture must enter a conflicted merge");
        assertTrue(Files.exists(repository.resolve(".git/MERGE_HEAD")), "fixture must retain MERGE_HEAD");
    }

    private static void createBadMerge(Path repository) throws Exception {
        writeAndStage(repository, "conflict.txt", "base\n");
        commit(repository, "base merge file");
        git(repository, "switch", "-c", "topic");
        writeAndStage(repository, "conflict.txt", "topic\n");
        commit(repository, "topic merge change");
        git(repository, "switch", "main");
        writeAndStage(repository, "conflict.txt", "main\n");
        commit(repository, "main merge change");
        ProcessResult merge = run(repository, List.of("git", "merge", "topic"), null);
        assertTrue(merge.exitCode() != 0, "fixture must enter a conflicted merge");
        writeAndStage(repository, "conflict.txt", "resolved\n");
        stageSymlink(repository, "docs/skdisasm", "../../shared/skdisasm", true);
        commit(repository, "merge topic with generated link");
    }

    private static void writeAndStage(Path repository, String relativePath, String contents) throws Exception {
        Path file = repository.resolve(relativePath);
        Files.createDirectories(file.getParent());
        Files.writeString(file, contents);
        git(repository, "add", "--", relativePath);
    }

    private static void stageSymlink(Path repository, String relativePath, String target, boolean force) throws Exception {
        Path link = repository.resolve(relativePath);
        Files.createDirectories(link.getParent());
        Files.deleteIfExists(link);
        Files.createSymbolicLink(link, Path.of(target));
        if (force) {
            git(repository, "add", "-f", "--", relativePath);
        } else {
            git(repository, "add", "--", relativePath);
        }
        String indexEntry = gitOutput(repository, "ls-files", "--stage", "--", relativePath);
        assertTrue(indexEntry.startsWith("120000 "), "staged symlink must retain mode 120000: " + indexEntry);
    }

    private static void stageGitlink(Path repository, String relativePath, String commitOid) throws Exception {
        git(repository, "update-index", "--add", "--cacheinfo", "160000," + commitOid + "," + relativePath);
        String indexEntry = gitOutput(repository, "ls-files", "--stage", "--", relativePath);
        assertTrue(indexEntry.startsWith("160000 "), "staged gitlink must retain mode 160000: " + indexEntry);
    }

    private static void deleteAndStage(Path repository, String relativePath) throws Exception {
        Files.delete(repository.resolve(relativePath));
        git(repository, "add", "-u", "--", relativePath);
    }

    private static void commit(Path repository, String subject) throws Exception {
        git(repository, "commit", "-m", subject);
    }

    private static ProcessResult runPolicy(Path repository, Path script, String mode) throws Exception {
        return run(repository, List.of("sh", script.toString(), mode), null);
    }

    private static ProcessResult runPolicy(Path repository, String mode, String... arguments) throws Exception {
        return runPolicy(repository, Map.of(), mode, arguments);
    }

    private static ProcessResult runPolicy(
            Path repository,
            Map<String, String> environment,
            String mode,
            String... arguments) throws Exception {
        List<String> command = new ArrayList<>(List.of("sh", POLICY_SCRIPT.toString(), mode));
        command.addAll(List.of(arguments));
        return run(repository, command, null, environment);
    }

    private static ProcessResult runPolicyWithInput(Path repository, String input, String mode, String... arguments) throws Exception {
        List<String> command = new ArrayList<>(List.of("sh", POLICY_SCRIPT.toString(), mode));
        command.addAll(List.of(arguments));
        return run(repository, command, input);
    }

    private static String availablePowerShell() throws Exception {
        for (String candidate : List.of("pwsh", "powershell.exe")) {
            try {
                ProcessResult result = run(
                        Path.of("."),
                        List.of(candidate, "-NoLogo", "-NoProfile", "-Command", "exit 0"),
                        null);
                if (result.exitCode() == 0) {
                    return candidate;
                }
            } catch (java.io.IOException ignored) {
                // The static semantic assertions still run when PowerShell is
                // unavailable in the current build environment.
            }
        }
        return null;
    }

    private static ProcessResult runPowerShellPolicy(
            Path repository,
            String powershell,
            String mode,
            String... arguments) throws Exception {
        return runPowerShellPolicy(repository, powershell, POWERSHELL_POLICY_SCRIPT, mode, arguments);
    }

    private static ProcessResult runPowerShellPolicy(
            Path repository, String powershell, Path script, String mode, String... arguments) throws Exception {
        List<String> command = new ArrayList<>(List.of(
                powershell,
                "-NoLogo",
                "-NoProfile",
                "-ExecutionPolicy",
                "Bypass",
                "-File",
                script.toString(),
                mode));
        command.addAll(List.of(arguments));
        return run(repository, command, null);
    }

    private static ProcessResult run(Path repository, List<String> command, String input) throws Exception {
        return run(repository, command, input, Map.of());
    }

    private static ProcessResult run(Path repository, List<String> command, String input, Map<String, String> environment) throws Exception {
        ProcessBuilder builder = new ProcessBuilder(command)
                .directory(repository.toFile())
                .redirectErrorStream(true);
        builder.environment().putAll(environment);
        Process process = builder.start();
        if (input != null) {
            process.getOutputStream().write(input.getBytes(StandardCharsets.UTF_8));
        }
        process.getOutputStream().close();
        String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        return new ProcessResult(process.waitFor(), output);
    }

    private static String runChainSegmentPayload(String verificationGroupsJson) {
        return """
                {
                  "errorCount": 0,
                  "warningCount": 0,
                  "laggedFrames": 0,
                  "complete": true,
                  "recentMismatches": [],
                  "verification_groups": %s,
                  "bootstrapErrorCount": 0
                }
                """.formatted(verificationGroupsJson);
    }

    private static ProcessResult runTraceReportValidator(
            Path reportRoot, boolean requireS2KeepGreen) throws Exception {
        List<String> command = new ArrayList<>(List.of(
                "python3", TRACE_REPORT_VALIDATOR.toString(),
                "--root", reportRoot.toString(),
                "--fail-on-warnings",
                "--warning-context", "test-blocking"));
        if (requireS2KeepGreen) {
            command.addAll(List.of(
                    "--require-clean-profile", "special-stage",
                    "--require-clean-logical-key", "s2_special_stage_0",
                    "--require-clean-lane", "s2-0"));
        }
        return run(Path.of("."), command, null);
    }

    private static Path writeTraceReport(
            Path root,
            String profile,
            String logicalKey,
            String lane,
            String ownerKey,
            String payload,
            String metadataOverride) throws Exception {
        String safeLogicalKey = safeTraceComponent(logicalKey);
        Path report = root.resolve(safeTraceComponent(profile)).resolve(
                safeLogicalKey + "-" + safeTraceComponent(lane) + "-"
                        + ownerKey.substring(0, 16) + ".json");
        Files.createDirectories(report.getParent());
        Files.writeString(report, payload, StandardCharsets.UTF_8);
        String metadata = metadataOverride == null
                ? ownerMetadata(logicalKey, ownerKey, report)
                : metadataOverride;
        Files.writeString(Path.of(report + ".owner.json"), metadata, StandardCharsets.UTF_8);
        return report;
    }

    private static String ownerMetadata(String logicalKey, String ownerKey, Path report) {
        return "{\"logical_key\":\"" + traceJson(logicalKey)
                + "\",\"owner_key\":\"" + traceJson(ownerKey)
                + "\",\"physical_path\":\""
                + traceJson(report.toAbsolutePath().normalize().toString()) + "\"}";
    }

    private static String safeTraceComponent(String value) {
        String safe = value.replaceAll("[^A-Za-z0-9._-]", "_");
        if (safe.isBlank()) {
            return "unnamed";
        }
        return safe.equals(".") || safe.equals("..") ? "_" + safe : safe;
    }

    private static String traceJson(String value) {
        return value.replace("\\", "\\\\").replace("\"", "\\\"")
                .replace("\n", "\\n").replace("\r", "\\r");
    }

    private static void assertTraceValidatorRejects(
            ProcessResult result, String fixture, String expectedDiagnostic) {
        assertTrue(result.exitCode() != 0, () ->
                "validator unexpectedly accepted " + fixture + ":\n" + result.output());
        assertTrue(result.output().contains(expectedDiagnostic), () ->
                "validator rejected " + fixture + " for the wrong reason; expected "
                        + expectedDiagnostic + ":\n" + result.output());
    }

    private static void git(Path repository, String... arguments) throws Exception {
        assertGitSucceeds(repository, arguments);
    }

    private static void assertGitSucceeds(Path repository, String... arguments) throws Exception {
        List<String> command = new ArrayList<>(List.of("git"));
        command.addAll(List.of(arguments));
        ProcessResult result = run(repository, command, null);
        assertEquals(0, result.exitCode(), () -> String.join(" ", command) + " failed:\n" + result.output());
    }

    /**
     * True when a job runs on pushes, but only to the integration branches.
     *
     * <p>No job is shaped this way: basic push CI is {@code smoke} alone, and
     * {@link #ciAndReleaseTriggersShouldMatchTheBranchPolicy()} requires every
     * other Maven job to exclude pushes. It stays so
     * {@link #pushReachabilityPredicatesMustDisagree()} can prove this shape is
     * never mistaken for full push exclusion.
     */
    private static boolean conditionPinsPushToIntegrationBranches(String condition) {
        if (condition == null || condition.isBlank()) {
            return false;
        }
        String normalized = condition.replace("\"", "'");
        return normalized.contains("github.event_name != 'push'")
                && normalized.contains("github.ref == 'refs/heads/develop'")
                && !normalized.contains("github.ref != ");
    }

    private static String gitOutput(Path repository, String... arguments) throws Exception {
        List<String> command = new ArrayList<>(List.of("git"));
        command.addAll(List.of(arguments));
        ProcessResult result = run(repository, command, null);
        assertEquals(0, result.exitCode(), () -> String.join(" ", command) + " failed:\n" + result.output());
        return result.output();
    }

    private static void assertPolicyRejects(ProcessResult result, String offendingPath) {
        assertTrue(result.exitCode() != 0, () -> "policy unexpectedly accepted " + offendingPath + ":\n" + result.output());
        assertTrue(result.output().contains(offendingPath), () -> "policy rejection must identify " + offendingPath + ":\n" + result.output());
    }

    private static void assertPolicyAccepts(ProcessResult result) {
        assertEquals(0, result.exitCode(), () -> "policy unexpectedly rejected valid input:\n" + result.output());
    }

    private static boolean containsMachineLocalHome(String line) {
        return Pattern.compile(
                "(?:/home|/var/home|/Users)/[^/$<\\s][^/\\s]*/|"
                        + "[A-Za-z]:[\\\\/]+[Uu][Ss][Ee][Rr][Ss][\\\\/]+"
                        + "[^\\\\/$<%\\s][^\\\\/\\s]*[\\\\/]")
                .matcher(line)
                .find();
    }

    private static String sha256(String text) throws Exception {
        return sha256(text.getBytes(StandardCharsets.UTF_8));
    }

    private static String sha256(byte[] bytes) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
    }

    private static List<String> canonicalDisassemblyPaths() {
        return List.of("docs/s1disasm", "docs/s2disasm", "docs/skdisasm", "docs/scddisasm");
    }

    private static List<String> localDisassemblyPaths() {
        return List.of("docs/kis2disasm");
    }

    private record ProcessResult(int exitCode, String output) {
    }

    private static Document parsePom(String file) throws Exception {
        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        factory.setNamespaceAware(false);
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        return factory.newDocumentBuilder().parse(new InputSource(Files.newBufferedReader(Path.of(file))));
    }

    private static String normalizeLineEndings(String text) {
        return text.replace("\r\n", "\n").replace('\r', '\n');
    }

    private static String policyAssignment(String source, String variableName) {
        Pattern assignment = Pattern.compile(
                "(?m)^\\$?" + Pattern.quote(variableName)
                        + "\\s*=\\s*(?:\"([^\"]*)\"|'([^']*)'|([^\\r\\n]+))$");
        var matcher = assignment.matcher(source);
        if (!matcher.find()) {
            return null;
        }
        for (int group = 1; group <= 3; group++) {
            if (matcher.group(group) != null) {
                return matcher.group(group).trim();
            }
        }
        return null;
    }

    private static List<String> commitIds(String assignment) {
        if (assignment == null) {
            return List.of();
        }
        List<String> ids = new ArrayList<>();
        var matcher = Pattern.compile("\\b[0-9a-f]{40}\\b").matcher(assignment);
        while (matcher.find()) {
            ids.add(matcher.group());
        }
        return ids;
    }

    private static String scriptFunction(String source, String declaration) {
        int start = source.indexOf(declaration);
        if (start < 0) {
            fail("missing script function declaration: " + declaration);
        }
        int end = source.indexOf("\n}\n", start);
        if (end < 0) {
            fail("unterminated script function declaration: " + declaration);
        }
        return source.substring(start, end + 2);
    }

    private static String yamlIndentedBlock(String source, String declaration, int indentation) {
        int start = source.indexOf(declaration);
        if (start < 0) {
            return "";
        }
        int cursor = source.indexOf('\n', start);
        if (cursor < 0) {
            return source.substring(start);
        }
        cursor++;
        while (cursor < source.length()) {
            int lineEnd = source.indexOf('\n', cursor);
            if (lineEnd < 0) {
                lineEnd = source.length();
            }
            String line = source.substring(cursor, lineEnd);
            if (!line.isBlank()) {
                int leadingSpaces = 0;
                while (leadingSpaces < line.length() && line.charAt(leadingSpaces) == ' ') {
                    leadingSpaces++;
                }
                if (leadingSpaces <= indentation) {
                    return source.substring(start, cursor);
                }
            }
            cursor = lineEnd + 1;
        }
        return source.substring(start);
    }

    private static Map<String, String> yamlJobBlocks(String workflow) {
        int jobsStart = workflow.indexOf("\njobs:\n");
        if (jobsStart < 0) {
            return Map.of();
        }
        String jobs = workflow.substring(jobsStart + 1);
        var matcher = Pattern.compile("(?m)^  ([A-Za-z0-9_-]+):\\n").matcher(jobs);
        List<String> names = new ArrayList<>();
        List<Integer> starts = new ArrayList<>();
        while (matcher.find()) {
            names.add(matcher.group(1));
            starts.add(matcher.start());
        }
        Map<String, String> blocks = new LinkedHashMap<>();
        for (int i = 0; i < names.size(); i++) {
            int end = i + 1 < starts.size() ? starts.get(i + 1) : jobs.length();
            blocks.put(names.get(i), jobs.substring(starts.get(i), end));
        }
        return blocks;
    }

    private static String yamlJobCondition(String jobBlock) {
        var matcher = Pattern.compile("(?m)^    if:\\s*(.+)$").matcher(jobBlock);
        return matcher.find() ? matcher.group(1).trim() : "";
    }

    private static boolean conditionExcludesPush(String condition) {
        if (condition.contains("github.event_name != 'push'")) {
            // Only when nothing lets a push back in. `github.event_name !=
            // 'push' || github.ref == 'refs/heads/develop'` contains the
            // exclusion but still runs on develop pushes, and reading the
            // substring alone reported that as push-free -- which is how a
            // job could be moved back onto the push path without any guard
            // noticing. A ref test in the condition means
            // conditionPinsPushToIntegrationBranches owns it instead.
            return !condition.contains("github.ref");
        }
        var eventMatches = Pattern.compile("github\\.event_name == '([^']+)'").matcher(condition);
        boolean constrainsEvent = false;
        while (eventMatches.find()) {
            constrainsEvent = true;
            if ("push".equals(eventMatches.group(1))) {
                return false;
            }
        }
        return constrainsEvent;
    }

    private static Set<String> trackedFiles(String pathspec) throws Exception {
        Process process = new ProcessBuilder("git", "ls-files", pathspec)
                .redirectErrorStream(true)
                .start();
        String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        int exitCode = process.waitFor();
        if (exitCode != 0) {
            fail("git ls-files failed for " + pathspec + ":\n" + output);
        }
        Set<String> paths = new TreeSet<>();
        for (String line : output.split("\\R")) {
            if (!line.isBlank()) {
                paths.add(line.replace('\\', '/'));
            }
        }
        return paths;
    }

    private static String property(Document pom, String name) {
        NodeList nodes = pom.getElementsByTagName(name);
        if (nodes.getLength() == 0) {
            return null;
        }
        return nodes.item(0).getTextContent().trim();
    }

    private static boolean plistValueEquals(String plist, String key, String expectedValue) {
        return Pattern.compile("<key>\\s*" + Pattern.quote(key)
                        + "\\s*</key>\\s*<string>\\s*" + Pattern.quote(expectedValue) + "\\s*</string>",
                Pattern.DOTALL).matcher(plist).find();
    }

    private static String macosBundleVersion(String mavenVersion) {
        var matcher = Pattern.compile("^(\\d+)(?:\\.(\\d+))?(?:\\.(\\d+))?").matcher(mavenVersion);
        if (!matcher.find()) {
            fail("Maven version does not start with numeric components: " + mavenVersion);
        }
        return matcher.group(1) + "."
                + (matcher.group(2) == null ? "0" : matcher.group(2)) + "."
                + (matcher.group(3) == null ? "0" : matcher.group(3));
    }

    private static boolean surefirePluginUsesSharedArgLine(Document pom) {
        NodeList argLines = pom.getElementsByTagName("argLine");
        for (int i = 0; i < argLines.getLength(); i++) {
            String value = argLines.item(i).getTextContent().trim();
            if (value.equals("${surefire.argLine}")
                    || value.startsWith("${surefire.argLine} ")) {
                return true;
            }
        }
        return false;
    }

    private static List<String> traceBootstrapPolicySignals(String relative, String source) {
        String stripped = stripComments(source);
        List<String> signals = new ArrayList<>();
        String[] lines = stripped.split("\\R", -1);
        for (int i = 0; i < lines.length; i++) {
            String line = lines[i].strip();
            if (line.isEmpty()) {
                continue;
            }
            for (Pattern pattern : TRACE_BOOTSTRAP_POLICY_SIGNALS) {
                if (pattern.matcher(line).find()) {
                    signals.add(relative + ":" + (i + 1) + " - " + line.replaceAll("\\s+", " "));
                    break;
                }
            }
        }
        return signals;
    }

    private static String tracePolicySignalKey(String signal) {
        return signal.replaceFirst(":[0-9]+ - ", " - ");
    }

    private static List<String> traceRowHydrationSignals(String relative, String source) {
        String stripped = stripComments(source);
        List<String> signals = new ArrayList<>();
        String[] lines = stripped.split("\\R", -1);
        for (int i = 0; i < lines.length; i++) {
            String line = lines[i].strip();
            if (line.isEmpty()) {
                continue;
            }
            if (TRACE_ROW_PLAYER_SETTER_HYDRATION.matcher(line).find()) {
                signals.add(relative + ":" + (i + 1) + " - " + line.replaceAll("\\s+", " "));
            }
        }
        return signals;
    }

    private static List<String> firstRowReplaySchedulingSignals(String relative, String source) {
        String stripped = stripComments(source);
        List<String> signals = new ArrayList<>();
        String[] lines = stripped.split("\\R", -1);
        for (int i = 0; i < lines.length; i++) {
            String line = lines[i].strip();
            if (line.isEmpty()) {
                continue;
            }
            for (Pattern pattern : FIRST_ROW_REPLAY_SCHEDULING_SIGNALS) {
                if (pattern.matcher(line).find()) {
                    signals.add(relative + ":" + (i + 1) + " - " + line.replaceAll("\\s+", " "));
                    break;
                }
            }
        }
        return signals;
    }

    private static List<String> completeRunOutcomePhaseSchedulingSignals(
            String relative, String source) {
        String stripped = stripComments(source);
        int methodStart = stripped.indexOf("public static TraceExecutionPhase phaseForReplay(");
        int methodEnd = stripped.indexOf(
                "private static boolean isSonic3kMissingCpuExecutionLagRow(",
                methodStart);
        if (methodStart < 0 || methodEnd < 0) {
            return List.of(relative + " - could not locate phaseForReplay");
        }

        Pattern outcomeHelper = Pattern.compile(
                "\\b(?:isS3kCompleteRun\\w*|hasNativeInitialVelocity)\\s*\\(");
        List<String> signals = new ArrayList<>();
        String[] lines = stripped.substring(methodStart, methodEnd).split("\\R", -1);
        for (String rawLine : lines) {
            String line = rawLine.strip();
            if (outcomeHelper.matcher(line).find()) {
                signals.add(relative + " phaseForReplay - " + line.replaceAll("\\s+", " "));
            }
        }
        return signals;
    }

    private static List<String> s3kStaticSessionStateSignals(String relative, String source) {
        String normalizedRelative = relative.replace('\\', '/');
        if (normalizedRelative.contains("/constants/")
                || normalizedRelative.endsWith("Sonic3kLevelSelectManager.java")
                || normalizedRelative.endsWith("Sonic3kTitleScreenManager.java")) {
            return List.of();
        }
        String stripped = stripComments(source);
        List<String> signals = new ArrayList<>();
        String[] lines = stripped.split("\\R", -1);
        for (String rawLine : lines) {
            String line = rawLine.strip();
            String lower = line.toLowerCase();
            if (line.isEmpty()
                    || !lower.contains("private static")
                    || lower.contains(" final ")
                    || lower.contains(" class ")
                    || line.contains("(")) {
                continue;
            }
            signals.add(normalizedRelative + " - " + line.replaceAll("\\s+", " "));
        }
        return signals;
    }

    private static String stripComments(String source) {
        StringBuilder stripped = new StringBuilder(source.length());
        boolean inLineComment = false;
        boolean inBlockComment = false;
        for (int i = 0; i < source.length(); i++) {
            char current = source.charAt(i);
            char next = i + 1 < source.length() ? source.charAt(i + 1) : '\0';
            if (inLineComment) {
                if (current == '\n' || current == '\r') {
                    inLineComment = false;
                    stripped.append(current);
                } else {
                    stripped.append(' ');
                }
                continue;
            }
            if (inBlockComment) {
                if (current == '*' && next == '/') {
                    stripped.append("  ");
                    i++;
                    inBlockComment = false;
                } else {
                    stripped.append(current == '\n' || current == '\r' ? current : ' ');
                }
                continue;
            }
            if (current == '/' && next == '/') {
                stripped.append("  ");
                i++;
                inLineComment = true;
                continue;
            }
            if (current == '/' && next == '*') {
                stripped.append("  ");
                i++;
                inBlockComment = true;
                continue;
            }
            stripped.append(current);
        }
        return stripped.toString();
    }

    private static void assertDestinationAwareMavenStep(String workflow, String file, String stepName,
                                                        String eventCondition, String destinationExpression,
                                                        List<String> violations) {
        String step = workflowStep(workflow, stepName);
        if (step == null) {
            violations.add(file + " does not define step '" + stepName + "'");
            return;
        }
        if (!step.contains("if: " + eventCondition)) {
            violations.add(file + " step '" + stepName + "' is not gated to " + eventCondition);
        }
        if (!step.contains("mvn ")) {
            violations.add(file + " step '" + stepName + "' is not a Maven test path");
        }
        String property = "-DmodApi.destinationBranch=\"${{ " + destinationExpression + " }}\"";
        if (!step.contains(property)) {
            violations.add(file + " step '" + stepName + "' does not pass " + property);
        }
    }

    private static void assertPullRequestMavenDestinations(String step, String file, List<String> violations) {
        if (step == null || !step.contains("if: github.event_name == 'pull_request'")) {
            violations.add(file + " must define a Maven test step gated to pull requests");
            return;
        }
        String shell = """
                case "$BASE_REF" in
                  master|develop|next)
                    mvn -Dmse=off test -B -DmodApi.destinationBranch="$BASE_REF" -Dopenggf.multiplayer.channel="$BASE_REF"
                    ;;
                  *)
                    mvn -Dmse=off test -B -Dopenggf.multiplayer.channel=develop
                    ;;
                esac
                """;
        String run = yamlIndentedBlock(step, "        run: |", 8);
        String script = run.substring(run.indexOf('\n') + 1).stripTrailing().stripIndent();
        if (!step.contains("BASE_REF: ${{ github.base_ref }}")
                || !step.contains("shell: bash")
                || !script.equals(shell.stripTrailing())) {
            violations.add(file + " must validate the API destination for master/develop/next and test feature bases without it");
        }
    }

    private static void assertMavenStepOmitsDestination(String workflow, String file, String stepName,
                                                        List<String> violations) {
        String step = workflowStep(workflow, stepName);
        if (step == null) {
            violations.add(file + " does not define step '" + stepName + "'");
            return;
        }
        if (!step.contains("mvn ")) {
            violations.add(file + " step '" + stepName + "' is not a Maven test path");
        }
        if (step.contains("modApi.destinationBranch")) {
            violations.add(file + " step '" + stepName + "' must omit destination validation");
        }
    }

    private static String workflowStep(String workflow, String stepName) {
        String marker = "      - name: " + stepName + "\n";
        int start = workflow.indexOf(marker);
        if (start < 0) {
            return null;
        }
        int end = workflow.indexOf("\n      - name: ", start + marker.length());
        return stepBody(end < 0 ? workflow.substring(start) : workflow.substring(start, end));
    }

    /**
     * Trims a chunk that starts at a step's {@code - name:} line to that step:
     * stops at the first non-blank line indented less than the step's keys, so
     * the next job's header and {@code if:} are not read as part of the step.
     */
    private static String stepBody(String chunk) {
        int lineStart = chunk.indexOf('\n') + 1;
        while (lineStart > 0 && lineStart < chunk.length()) {
            int lineEnd = chunk.indexOf('\n', lineStart);
            String line = chunk.substring(lineStart, lineEnd < 0 ? chunk.length() : lineEnd);
            if (!line.isBlank() && !line.startsWith("        ")) {
                return chunk.substring(0, lineStart);
            }
            lineStart = lineEnd + 1;
        }
        return chunk;
    }

    private static void assertEveryEventGatedMavenTestHasDestination(String workflow, String file,
                                                                      List<String> violations) {
        String[] steps = workflow.split("(?m)(?=^      - name: )", -1);
        for (String chunk : steps) {
            String step = stepBody(chunk);
            if (!step.contains("mvn ") || !step.contains(" test ")) {
                continue;
            }
            String name = step.lines().findFirst().orElse("unnamed Maven step").strip();
            if (step.contains("github.event_name == 'pull_request'")) {
                assertPullRequestMavenDestinations(step, file + " " + name, violations);
            }
            if (step.contains("github.event_name == 'push'")
                    && !step.contains("-DmodApi.destinationBranch=\"${{ github.ref_name }}\"")) {
                violations.add(file + " " + name + " is a push Maven test path without github.ref_name");
            }
        }
    }

    /** The workflow's top-level {@code on:} block, or empty when it has none. */
    private static String workflowTriggers(String workflow) {
        if (workflow.startsWith("on:\n")) {
            return yamlIndentedBlock(workflow, "on:\n", 0);
        }
        int start = workflow.indexOf("\non:\n");
        return start < 0 ? "" : yamlIndentedBlock(workflow.substring(start + 1), "on:\n", 0);
    }

    /** Names of the events directly under {@code on:}, in declaration order. */
    private static List<String> workflowTriggerEvents(String triggers) {
        List<String> events = new ArrayList<>();
        var matcher = Pattern.compile("(?m)^  ([a-z_]+):").matcher(triggers);
        while (matcher.find()) {
            events.add(matcher.group(1));
        }
        return events;
    }

    private static String sourceForInventory(Path file) throws IOException {
        String source = Files.readString(file, StandardCharsets.UTF_8);
        return file.toString().endsWith(".java") ? stripComments(source) : source;
    }

    private static Element profileById(Document pom, String id) {
        NodeList profiles = pom.getElementsByTagName("profile");
        for (int i = 0; i < profiles.getLength(); i++) {
            Element profile = (Element) profiles.item(i);
            if (id.equals(directChildText(profile, "id"))) {
                return profile;
            }
        }
        return null;
    }

    private static List<String> textValues(Element root, String tagName) {
        NodeList nodes = root.getElementsByTagName(tagName);
        List<String> values = new ArrayList<>();
        for (int i = 0; i < nodes.getLength(); i++) {
            values.add(nodes.item(i).getTextContent().trim());
        }
        return values;
    }

    private static String directChildText(Element root, String tagName) {
        Element child = directChild(root, tagName);
        return child == null ? null : child.getTextContent().trim();
    }

    private static Element directChild(Element root, String tagName) {
        NodeList children = root.getChildNodes();
        for (int i = 0; i < children.getLength(); i++) {
            Node child = children.item(i);
            if (child instanceof Element element && tagName.equals(element.getTagName())) {
                return element;
            }
        }
        return null;
    }

    private static Element directChildWithText(Element root, String tagName,
                                               String textTagName, String expectedText) {
        NodeList children = root.getChildNodes();
        for (int i = 0; i < children.getLength(); i++) {
            Node child = children.item(i);
            if (child instanceof Element element && tagName.equals(element.getTagName())
                    && expectedText.equals(directChildText(element, textTagName))) {
                return element;
            }
        }
        return null;
    }
}
