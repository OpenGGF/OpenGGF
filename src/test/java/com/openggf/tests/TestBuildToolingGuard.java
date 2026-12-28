package com.openggf.tests;

import org.junit.jupiter.api.Test;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;
import org.xml.sax.InputSource;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import javax.xml.parsers.DocumentBuilderFactory;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

/**
 * Core build, policy, ROM-purity, S3K static-state debt, and trace-bootstrap anti-cheat guards.
 */
class TestBuildToolingGuard {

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
            "src/main/java/com/openggf/trace/replay/TraceReplaySessionBootstrap.java - if (!\"s3k_bonus_stage\".equals(meta.traceProfile())) {",
            "src/main/java/com/openggf/trace/TraceReplayBootstrap.java - && \"s3k_bonus_stage\".equals(metadata.traceProfile());");

    private static final Set<String> REVIEWED_S3K_STATIC_SESSION_STATE = Set.of(
            // Both handlers retain the last tick's participants in mutable static lists.
            // Existing session state missed by the old initializer-call filter.
            "src/main/java/com/openggf/game/sonic3k/features/HCZWaterSkimHandler.java - private static List<PlayableEntity> lastParticipants = List.of();",
            "src/main/java/com/openggf/game/sonic3k/features/HCZWaterTunnelHandler.java - private static List<PlayableEntity> lastParticipants = List.of();",
            "src/main/java/com/openggf/game/sonic3k/events/S3kSeamlessMutationExecutor.java - private static volatile AizFireTerrainData cachedAizFireTerrain;",
            "src/main/java/com/openggf/game/sonic3k/events/Sonic3kAIZEvents.java - private static volatile PendingFireSequence pendingFireSequence;",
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
            "src/main/java/com/openggf/game/sonic3k/objects/Aiz2BossEndSequenceState.java - private static volatile int cutsceneKnucklesSlot = -1;",
            "src/main/java/com/openggf/game/sonic3k/objects/Aiz2BossEndSequenceState.java - private static volatile int tailsControlReleaseDelay = -1;",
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
            "src/main/java/com/openggf/game/sonic3k/objects/IczSnowboardArtLoader.java - private static boolean loaded;",
            // Load-scope flag only: loadResultsBackdrop sets it around one
            // synchronous loadCurrentLevel call and restores it in finally, so
            // it never outlives the call or reaches a frame, snapshot or rewind.
            "src/main/java/com/openggf/game/sonic3k/Sonic3kLevelInitProfile.java - private static boolean resultsBackdropLoad;");

    @Test
    void pomEnforcesJava25Utf8MockitoAgentAndWorktreeTargetPaths() throws Exception {
        Document pom = parsePom("pom.xml");
        assertEquals("25", property(pom, "maven.compiler.release"), "compiler release must target Java 25");
        assertEquals("UTF-8", property(pom, "project.build.sourceEncoding"));
        assertEquals("UTF-8", property(pom, "project.reporting.outputEncoding"));
        String argLine = property(pom, "surefire.argLine");
        assertTrue(argLine != null && argLine.contains("${mockito.agent.argLine}"),
                "surefire.argLine must preload Mockito as a Java agent");
        String tmpDir = property(pom, "openggf.test.tmpdir");
        assertTrue(tmpDir != null && tmpDir.startsWith("${project.build.directory}/"),
                "test temp dir must stay inside the worktree's target/");
    }

    @Test
    void everyGuardTestClassIsSelectedByTheGuardsProfile() throws Exception {
        Document pom = parsePom("pom.xml");
        Element guards = profileById(pom, "guards");
        assertTrue(guards != null, "pom.xml must define the guards profile");

        List<String> includes = textValues(guards, "include");
        List<String> excludes = textValues(guards, "exclude");
        assertFalse(includes.isEmpty(), "the guards profile declares no includes");
        assertTrue(excludes.isEmpty(),
                "the guards profile must not exclude anything; excludes were " + excludes);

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

    @Test
    void releaseWorkflowPublishesOnlyOnMasterPush() throws IOException {
        String release = Files.readString(Path.of(".github/workflows/release.yml"), StandardCharsets.UTF_8);
        assertTrue(release.contains("branches:\n      - master") || release.contains("branches: [master]"),
                "release.yml must trigger pushes only on master");
        assertTrue(release.contains("github.event_name == 'push'"),
                "release publication must stay gated to master push events");
    }

    @Test
    void testSourcesHaveOutputsWhereMavenChecksForChanges() throws Exception {
        // One missing source-relative class makes the compiler plugin consider the
        // entire module stale, even on a second test-compile with no edits.
        Document pom = parsePom("pom.xml");
        List<String> roots = new ArrayList<>(List.of(property(pom, "testSourceDirectory")));
        NodeList executions = pom.getElementsByTagName("execution");
        for (int i = 0; i < executions.getLength(); i++) {
            Element execution = (Element) executions.item(i);
            if (textValues(execution, "goal").contains("add-test-source")) {
                roots.addAll(textValues(execution, "source"));
            }
        }

        Path classes = TestSessionOutputPaths.compiledTestClasses();
        List<Path> missing = new ArrayList<>();
        for (String source : roots) {
            Path root = Path.of(source);
            try (var paths = Files.walk(root)) {
                paths.filter(path -> path.toString().endsWith(".java"))
                        .filter(path -> !path.endsWith("package-info.java"))
                        .filter(path -> {
                            String name = root.relativize(path).toString();
                            String output = name.substring(0, name.length() - ".java".length()) + ".class";
                            return !Files.isRegularFile(classes.resolve(output));
                        })
                        .forEach(missing::add);
            }
        }
        assertEquals(List.of(), missing.stream().sorted().toList(),
                "Match the source directory and filename to the declared package and top-level class");
    }

    @Test
    void agentsMdIsSoleProjectInstructionFile() {
        assertTrue(Files.isRegularFile(Path.of("AGENTS.md")), "AGENTS.md must exist");
        assertFalse(Files.exists(Path.of("CLAUDE.md")), "CLAUDE.md must not exist; AGENTS.md is the sole instruction file");
    }

    @Test
    void protectedShellAndWorkflowFilesUseLfLineEndings() throws IOException {
        List<String> violations = new ArrayList<>();
        for (Path dir : List.of(Path.of(".githooks"), Path.of(".github/workflows"))) {
            if (!Files.isDirectory(dir)) continue;
            try (Stream<Path> files = Files.walk(dir)) {
                for (Path file : files.filter(Files::isRegularFile).toList()) {
                    if (file.toString().endsWith(".ps1")) continue;
                    byte[] bytes = Files.readAllBytes(file);
                    for (byte b : bytes) {
                        if (b == '\r') {
                            violations.add(file.toString().replace('\\', '/'));
                            break;
                        }
                    }
                }
            }
        }
        assertTrue(violations.isEmpty(), "Hook and workflow files must use LF line endings: " + violations);
    }

    @Test
    void policyHookPassesShellSyntaxCheck() throws Exception {
        Process process = new ProcessBuilder("sh", "-n", ".githooks/validate-policy.sh")
                .redirectErrorStream(true)
                .start();
        String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        assertEquals(0, process.waitFor(), "validate-policy.sh syntax error:\n" + output);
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
        assertTrue(violations.isEmpty(),
                "Generated ROM-derived reference fixtures must stay local and untracked:\n  "
                        + String.join("\n  ", violations));
    }

    @Test
    void executableTestsMustNotReadLocalDisassemblyTrees() throws Exception {
        List<String> violations = new ArrayList<>();
        try (Stream<Path> files = Files.walk(Path.of("src/test/java"))) {
            for (Path file : files.filter(path -> path.toString().endsWith(".java")).toList()) {
                String relative = file.toString().replace('\\', '/');
                if (relative.endsWith("TestBuildToolingGuard.java")
                        || relative.endsWith("TestArchitecturalSourceGuard.java")) {
                    continue;
                }
                String source = Files.readString(file);
                if (source.matches("(?s).*Path\\.of\\([^;]{0,300}docs(?:[/\\\", ]+)(?:s1|s2|sk|scd)disasm.*")
                        || source.matches("(?s).*new File\\([^;]{0,300}docs(?:[/\\\", ]+)(?:s1|s2|sk|scd)disasm.*")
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
    void lightningSparkPatternsShouldUseDedicatedVirtualPatternRange() throws IOException {
        String file = "src/main/java/com/openggf/game/sonic3k/objects/LightningSparkObjectInstance.java";
        String source = Files.readString(Path.of(file));
        assertFalse(source.contains("SPARK_PATTERN_BASE = 0x20100"),
                file + " allocates spark tiles inside PatternAtlasRange.OBJECTS");
        assertTrue(source.contains("PatternAtlasRange.TRANSIENT_EFFECTS.base()"),
                file + " should allocate spark tiles from PatternAtlasRange.TRANSIENT_EFFECTS");
    }

    @Test
    void releaseTestsShouldNotHideKnownFailingScenariosBehindDisabledAnnotations() throws IOException {
        List<String> violations = new ArrayList<>();
        Set<String> allowedDisabled = Set.of(
                "src/test/java/com/openggf/game/rewind/TestRewindTorture.java");
        try (Stream<Path> paths = Files.walk(Path.of("src/test/java"))) {
            for (Path path : paths.filter(p -> p.toString().endsWith(".java")).toList()) {
                String normalized = path.toString().replace('\\', '/');
                if (normalized.endsWith("TestBuildToolingGuard.java") || allowedDisabled.contains(normalized)) {
                    continue;
                }
                if (Files.readString(path).contains("@Disabled")) {
                    violations.add(normalized);
                }
            }
        }
        assertTrue(violations.isEmpty(),
                "Tests must not hide failures behind @Disabled:\n  " + String.join("\n  ", new TreeSet<>(violations)));
    }

    @Test
    void s3kStaticSessionStateDebtShouldNotGrow() throws IOException {
        Set<String> signals = new TreeSet<>();
        try (Stream<Path> paths = Files.walk(Path.of("src/main/java/com/openggf/game/sonic3k"))) {
            for (Path path : paths.filter(p -> p.toString().endsWith(".java")).toList()) {
                signals.addAll(s3kStaticSessionStateSignals(
                        path.toString().replace('\\', '/'),
                        Files.readString(path)));
            }
        }
        Set<String> added = new TreeSet<>(signals);
        added.removeAll(REVIEWED_S3K_STATIC_SESSION_STATE);
        assertTrue(added.isEmpty(),
                "New S3K static session state added; migrate to runtime-owned state:\n  "
                        + String.join("\n  ", added));
    }

    @Test
    void traceReplayBootstrapPolicySignalsStayBounded() throws IOException {
        Set<String> signalKeys = new TreeSet<>();
        for (String relative : List.of(
                "src/main/java/com/openggf/trace/TraceReplayBootstrap.java",
                "src/main/java/com/openggf/trace/replay/TraceReplaySessionBootstrap.java")) {
            for (String signal : traceBootstrapPolicySignals(relative, Files.readString(Path.of(relative)))) {
                signalKeys.add(signal.replaceFirst(":[0-9]+ - ", " - "));
            }
        }
        Set<String> added = new TreeSet<>(signalKeys);
        added.removeAll(ACCEPTED_TRACE_BOOTSTRAP_POLICY_SIGNALS);
        assertTrue(added.isEmpty(),
                "New trace replay bootstrap policy carve-out detected:\n  " + String.join("\n  ", added));
    }

    @Test
    void traceReplayBootstrapMustNotHydrateEngineStateFromTraceRows() throws IOException {
        List<String> violations = new ArrayList<>();
        for (String relative : List.of(
                "src/main/java/com/openggf/trace/TraceReplayBootstrap.java",
                "src/main/java/com/openggf/trace/replay/TraceReplaySessionBootstrap.java")) {
            violations.addAll(traceRowHydrationSignals(relative, Files.readString(Path.of(relative))));
        }
        assertTrue(violations.isEmpty(),
                "Trace replay bootstrap must never copy trace-row player state into engine state:\n  "
                        + String.join("\n  ", new TreeSet<>(violations)));
    }

    @Test
    void traceReplaySchedulingDoesNotInferPhaseFromFirstRowOutcomeValues() throws IOException {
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
        assertTrue(violations.isEmpty(),
                "Trace replay scheduling must not infer phase from frame-zero outcome values:\n  "
                        + String.join("\n  ", violations));
    }

    @Test
    void s3kOscillatorPreludeDoesNotCallFrameZeroOutcomeHelpers() throws IOException {
        String source = stripComments(Files.readString(
                Path.of("src/main/java/com/openggf/trace/TraceReplayBootstrap.java")));
        int methodStart = source.indexOf("public static int preTraceOscillationFramesForTraceReplay(");
        int methodEnd = source.indexOf("public static int initialOscillationSuppressionFramesForTraceReplay(", methodStart);
        assertTrue(methodStart >= 0 && methodEnd > methodStart, "Could not locate preTraceOscillationFramesForTraceReplay");
        String body = source.substring(methodStart, methodEnd);
        List<String> violations = List.of(
                        "trace.getFrame(0)", "isS3kCompleteRunInitialHandoffRow(",
                        "isS3kCompleteRunVisibleVelocityHoldRow(", "hasNativeInitialVelocity(",
                        ".stateEquals(", ".xSpeed(", ".ySpeed(", ".gSpeed(")
                .stream()
                .filter(body::contains)
                .toList();
        assertTrue(violations.isEmpty(),
                "S3K oscillator prelude scheduling must not inspect frame-zero player outcomes: " + violations);
    }

    @Test
    void nativeImageLwjglDiscoveryTrustsAdjacentLibrariesOnly() throws IOException {
        Path launcher = Path.of("src/main/java/com/openggf/Engine.java");
        String source = Files.readString(launcher);
        assertFalse(source.contains("java.io.tmpdir"),
                "Engine must not trust arbitrary temp paths for native library discovery");
    }

    private static List<String> guardTestSources() throws IOException {
        Path root = Path.of("src", "test", "java");
        try (Stream<Path> sources = Files.walk(root)) {
            return sources
                    .filter(Files::isRegularFile)
                    .map(path -> root.relativize(path).toString().replace('\\', '/'))
                    .filter(path -> path.endsWith(".java"))
                    .filter(path -> isGuardTestClassName(path.substring(path.lastIndexOf('/') + 1)))
                    .sorted()
                    .toList();
        }
    }

    private static boolean isGuardTestClassName(String fileName) {
        return (fileName.startsWith("Test") && fileName.contains("Guard"))
                || fileName.startsWith("TestNo")
                || fileName.startsWith("TestArchUnit")
                || fileName.equals("TestAudioPresentationBoundary.java");
    }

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

    private static Document parsePom(String file) throws Exception {
        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        factory.setNamespaceAware(false);
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        return factory.newDocumentBuilder().parse(new InputSource(Files.newBufferedReader(Path.of(file))));
    }

    private static String property(Document pom, String name) {
        NodeList nodes = pom.getElementsByTagName(name);
        return nodes.getLength() == 0 ? null : nodes.item(0).getTextContent().trim();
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
        NodeList children = root.getChildNodes();
        for (int i = 0; i < children.getLength(); i++) {
            Node child = children.item(i);
            if (child instanceof Element element && tagName.equals(element.getTagName())) {
                return element.getTextContent().trim();
            }
        }
        return null;
    }

    private static Set<String> trackedFiles(String pathspec) throws Exception {
        Process process = new ProcessBuilder("git", "ls-files", pathspec)
                .redirectErrorStream(true)
                .start();
        String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        assertEquals(0, process.waitFor(), "git ls-files failed:\n" + output);
        Set<String> paths = new TreeSet<>();
        for (String line : output.split("\\R")) {
            if (!line.isBlank()) {
                paths.add(line.replace('\\', '/'));
            }
        }
        return paths;
    }

    private static List<String> traceBootstrapPolicySignals(String relative, String source) {
        String stripped = stripComments(source);
        List<String> signals = new ArrayList<>();
        String[] lines = stripped.split("\\R", -1);
        for (int i = 0; i < lines.length; i++) {
            String line = lines[i].strip();
            if (line.isEmpty()) continue;
            for (Pattern pattern : TRACE_BOOTSTRAP_POLICY_SIGNALS) {
                if (pattern.matcher(line).find()) {
                    signals.add(relative + ":" + (i + 1) + " - " + line.replaceAll("\\s+", " "));
                    break;
                }
            }
        }
        return signals;
    }

    private static List<String> traceRowHydrationSignals(String relative, String source) {
        String stripped = stripComments(source);
        List<String> signals = new ArrayList<>();
        String[] lines = stripped.split("\\R", -1);
        for (int i = 0; i < lines.length; i++) {
            String line = lines[i].strip();
            if (!line.isEmpty() && TRACE_ROW_PLAYER_SETTER_HYDRATION.matcher(line).find()) {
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
            if (line.isEmpty()) continue;
            for (Pattern pattern : FIRST_ROW_REPLAY_SCHEDULING_SIGNALS) {
                if (pattern.matcher(line).find()) {
                    signals.add(relative + ":" + (i + 1) + " - " + line.replaceAll("\\s+", " "));
                    break;
                }
            }
        }
        return signals;
    }

    private static List<String> completeRunOutcomePhaseSchedulingSignals(String relative, String source) {
        String stripped = stripComments(source);
        int methodStart = stripped.indexOf("public static TraceExecutionPhase phaseForReplay(");
        int methodEnd = stripped.indexOf("private static boolean isSonic3kMissingCpuExecutionLagRow(", methodStart);
        if (methodStart < 0 || methodEnd < 0) {
            return List.of(relative + " - could not locate phaseForReplay");
        }
        Pattern outcomeHelper = Pattern.compile("\\b(?:isS3kCompleteRun\\w*|hasNativeInitialVelocity)\\s*\\(");
        List<String> signals = new ArrayList<>();
        for (String rawLine : stripped.substring(methodStart, methodEnd).split("\\R", -1)) {
            String line = rawLine.strip();
            if (outcomeHelper.matcher(line).find()) {
                signals.add(relative + " phaseForReplay - " + line.replaceAll("\\s+", " "));
            }
        }
        return signals;
    }

    @Test
    void initializerCallDoesNotMakeAFieldAMethod() {
        String field = "private static List<Player> participants = List.of();";
        assertEquals(List.of("Sample.java - " + field), s3kStaticSessionStateSignals(
                "Sample.java", field + "\nprivate static int size() { return 0; }"));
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
        for (String rawLine : stripped.split("\\R", -1)) {
            String line = rawLine.strip();
            String lower = line.toLowerCase();
            if (line.isEmpty() || !lower.contains("private static")
                    || lower.contains(" final ") || lower.contains(" class ") || line.split("=", 2)[0].contains("(")) {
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
}
