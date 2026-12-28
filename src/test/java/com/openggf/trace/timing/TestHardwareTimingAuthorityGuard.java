package com.openggf.trace.timing;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

/** Source-level ratchet for the one-way hardware-timing replay input boundary. */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class TestHardwareTimingAuthorityGuard {
    private static final Path SRC_MAIN = Path.of("src", "main", "java");
    private static final Path SRC_TEST = Path.of("src", "test", "java", "com", "openggf", "trace", "timing");
    private static final List<Path> UNBOUND_REQUEST_REFERENCE_SOURCES = List.of(
            Path.of("src/main/java/com/openggf/tools/audio/parity/s2/S2RequestAwareOracleSchema.java"),
            Path.of("src/main/java/com/openggf/tools/audio/parity/s2/S2RequestAwareOracleRawStream.java"));
    private final SourceCatalogueLoader sourceCatalogues =
            new SourceCatalogueLoader(new FileSystemSourceTreeAccess());
    private static final String TIMING_PACKAGE_PREFIX = "com.openggf.trace.timing";
    private static final String JACKSON_MAPPER_FACTORY = "com.openggf.serialization.EngineMappers";
    private static final String HARDWARE_TIMING_SERVICE = "com.openggf.game.timing.HardwareTimingService";
    private static final String HARDWARE_TIMING_FILE = "hardware_timing.jsonl";
    private static final Pattern PACKAGE_DECLARATION = Pattern.compile("(?m)^package\\s+([\\w.]+)\\s*;");
    private static final Pattern HARDWARE_TIMING_SERVICE_ACCESS = Pattern.compile(
            "(?m)^import\\s+(?:static\\s+)?com\\.openggf\\.game\\.timing"
                    + "(?:\\.HardwareTimingService(?:\\.[\\w*]+)?|\\.\\*)\\s*;"
                    + "|\\bcom\\.openggf\\.game\\.timing\\.HardwareTimingService\\b");
    private static final Pattern TIMING_PARSER_ACCESS = Pattern.compile(
            "(?m)^import\\s+(?:static\\s+)?com\\.openggf\\.trace\\.timing(?:\\.[\\w*]+)*\\s*;"
                    + "|\\bcom\\.openggf\\.trace\\.timing\\.[A-Z][A-Za-z0-9_]*\\b");
    private static final Pattern REPLAY_PORT_REFERENCE = Pattern.compile(
            "\\bHardwareTimingReplayPort\\b");
    private static final Pattern REPLAY_PORT_APPLY = Pattern.compile(
            "(?:\\b[A-Za-z_$][A-Za-z0-9_$]*|\\))\\s*\\.\\s*"
                    + "(?:apply|applySuppressedRowCompletion|resumeInterruptedChild)\\s*\\(");
    private static final Pattern DEFERRED_AUTHORITY_ADMISSION = Pattern.compile(
            "(?:\\b[A-Za-z_$][A-Za-z0-9_$]*|\\))\\s*\\.\\s*"
                    + "admitRecordedDeferredCompletion\\s*\\(");
    private static final Pattern SUPPRESSED_OBSERVER_APPLY = Pattern.compile(
            "(?:\\b[A-Za-z_$][A-Za-z0-9_$]*|\\))\\s*\\.\\s*"
                    + "applySuppressedRowCompletion\\s*\\(");
    private static final Pattern RECORDED_EDGE_LOOKAHEAD = Pattern.compile(
            "hasPendingCompletionAtCurrentRawFrame\\s*\\(");
    /**
     * The replay-only held-tail marker may gate a local delay, but it must
     * never be handed to another production collaborator as an argument: that
     * lets recorded timing select what a production owner does, not merely
     * when engine-created work becomes ready.
     */
    private static final Pattern REPLAY_HELD_TAIL_SIGNAL_ARGUMENT = Pattern.compile(
            "(?<!\\w)(?!if|while|switch|return|assert)[A-Za-z_$][\\w$]*\\s*\\("
                    + "[^()]*\\.\\s*defersLoopTailPreparation\\s*\\(\\s*\\)");
    private static final Pattern IMPORT_DECLARATION = Pattern.compile(
            "(?m)^import\\s+(?:static\\s+)?([\\w.]+)(?:\\.\\*)?\\s*;");
    private static final Pattern HARDWARE_TIMING_FILE_LITERAL = Pattern.compile(
            "\\\"hardware_timing\\.jsonl\\\"");
    private static final Pattern HARDWARE_TIMING_FILE_CONCATENATION = Pattern.compile(
            "\\\"hardware_\\\"\\s*\\+\\s*\\\"timing\\.jsonl\\\"");
    private static final Pattern HARDWARE_TIMING_FILE_INDIRECTION = Pattern.compile(
            "\\b(?:HARDWARE_TIMING_FILE|HARDWARE_TIMING_FILENAME|TIMING_FILE_NAME)\\b");
    private static final Pattern AUXILIARY_PARSER_MARKER = Pattern.compile(
            "aux_state\\.jsonl|\\bloadAuxEvents\\s*\\(|\\bTraceData\\s*\\.\\s*loadAuxEvents\\s*\\(");
    private static final Pattern REFLECTIVE_GAMEPLAY_ACCESS = Pattern.compile(
            "\\b(?:java\\.lang\\.reflect|java\\.lang\\.invoke\\.MethodHandles|MethodHandles|"
                    + "getDeclaredMethod|getMethod|setAccessible|unreflect|findVirtual|findStatic|findSpecial|"
                    + "invokeExact|invokeWithArguments)\\b|\\.invoke\\s*\\(");
    private static final Pattern ROOT_GAMEPLAY_MUTATION = Pattern.compile(
            "\\bGameServices\\s*\\.|\\b(?:setGameMode|setGameplayMode|setLevel|setCentre[XY]|"
                    + "setRingCount|setForcedInputMask|startSession)\\s*\\(");
    private static final List<String> GAMEPLAY_OWNER_PACKAGE_PREFIXES = List.of(
            "com.openggf.game",
            "com.openggf.level",
            "com.openggf.sprites",
            "com.openggf.physics",
            "com.openggf.control",
            "com.openggf.camera");
    private static final List<String> AUXILIARY_PARSER_PATH_PREFIXES = List.of(
            "com/openggf/trace/",
            "com/openggf/game/sonic1/specialstage/",
            "com/openggf/game/sonic3k/specialstage/");
    private static final Set<String> ROOT_GAMEPLAY_OWNER_TYPES = Set.of(
            "com.openggf.Engine",
            "com.openggf.GameLoop",
            "com.openggf.LevelIterationAdmissionController");

    @Test
    void unboundRequestReferenceReaderCannotReachHardwareTimingAuthority() throws IOException {
        List<String> violations = new ArrayList<>();
        for (Path source : UNBOUND_REQUEST_REFERENCE_SOURCES) {
            assertTrue(Files.isRegularFile(source), "missing request reference source: " + source);
            String contents = Files.readString(source);
            if (HARDWARE_TIMING_SERVICE_ACCESS.matcher(contents).find()
                    || TIMING_PARSER_ACCESS.matcher(contents).find()
                    || REPLAY_PORT_REFERENCE.matcher(contents).find()
                    || HARDWARE_TIMING_FILE_LITERAL.matcher(contents).find()) {
                violations.add(source.toString());
            }
        }
        assertEquals(List.of(), violations,
                "unbound S2 request evidence must stay outside timing authority");
    }

    @Test
    void sourceCatalogueLoadsTheSameRootOnlyOnce() throws IOException {
        Path root = Path.of("production");
        Path first = root.resolve("sample/First.java");
        Path second = root.resolve("sample/Second.java");
        CountingSourceTreeAccess access = new CountingSourceTreeAccess(
                Map.of(root, List.of(first, second)),
                Map.of(
                        first, "package sample; class First {}",
                        second, "package sample; class Second {}"));
        SourceCatalogueLoader loader = new SourceCatalogueLoader(access);

        List<SourceFile> firstLoad = loader.load(root);
        List<SourceFile> secondLoad = loader.load(root);

        assertEquals(firstLoad, secondLoad);
        assertEquals(1, access.walkCount(root));
        assertEquals(2, access.readCount());
        assertThrows(UnsupportedOperationException.class,
                () -> firstLoad.add(new SourceFile("Other.java", "sample", "Other.java", "")));
    }

    @Test
    void measurementToolingCannotBecomeRuntimeOrReplayAuthority()
            throws IOException {
        List<String> violations = productionSources().stream()
                .filter(source -> !source.relativePath().startsWith("com/openggf/tools/timing/"))
                .filter(source -> !source.fileName().equals("HardwareTimingStreamLoader.java"))
                .filter(source -> source.content().contains("com.openggf.tools.timing")
                        || source.content().contains("\"load_time_measurements.jsonl\""))
                .map(SourceFile::relativePath)
                .sorted()
                .toList();
        assertEquals(List.of(), violations,
                "measurement tooling leaked into runtime/replay authority");
    }

    @Test
    void recordedEdgesCannotSelectProductionServiceBoundaries() throws IOException {
        List<String> violations = productionSources().stream()
                .filter(source -> source.content().contains("hasPendingCompletionAtCurrentRawFrame"))
                .filter(source -> RECORDED_EDGE_LOOKAHEAD.matcher(source.content()).find())
                .map(SourceFile::relativePath)
                .sorted()
                .toList();
        assertEquals(List.of(), violations,
                "recorded timing must not choose which production boundary runs");
    }

    @Test
    void recordedHeldTailSignalCannotBePassedToProductionCollaborators()
            throws IOException {
        List<String> violations = productionSources().stream()
                .filter(source -> source.content().contains("defersLoopTailPreparation"))
                .filter(source -> REPLAY_HELD_TAIL_SIGNAL_ARGUMENT.matcher(source.content()).find())
                .map(SourceFile::relativePath)
                .sorted()
                .toList();
        assertEquals(List.of(), violations,
                "recorded timing must not select what a production owner does");
    }

    @Test
    void sourceCatalogueKeepsDifferentRootsIsolated() throws IOException {
        Path firstRoot = Path.of("first-production");
        Path secondRoot = Path.of("second-production");
        Path first = firstRoot.resolve("first/One.java");
        Path second = secondRoot.resolve("second/Two.java");
        CountingSourceTreeAccess access = new CountingSourceTreeAccess(
                Map.of(
                        firstRoot, List.of(first),
                        secondRoot, List.of(second)),
                Map.of(
                        first, "package first; class One {}",
                        second, "package second; class Two {}"));
        SourceCatalogueLoader loader = new SourceCatalogueLoader(access);

        List<SourceFile> firstSources = loader.load(firstRoot);
        List<SourceFile> secondSources = loader.load(secondRoot);

        assertEquals(List.of("first/One.java"),
                firstSources.stream().map(SourceFile::relativePath).toList());
        assertEquals(List.of("second/Two.java"),
                secondSources.stream().map(SourceFile::relativePath).toList());
        assertEquals(1, access.walkCount(firstRoot));
        assertEquals(1, access.walkCount(secondRoot));
    }

    @Test
    void sourceCatalogueKeepsCraftedViolationOrderAndTextExact() throws IOException {
        Path root = Path.of("production");
        Path first = root.resolve("first/First.java");
        Path second = root.resolve("second/Second.java");
        CountingSourceTreeAccess access = new CountingSourceTreeAccess(
                Map.of(root, List.of(second, first)),
                Map.of(
                        first, """
                                package sample.first;
                                class First { String file = "hardware_timing.jsonl"; }
                                """,
                        second, """
                                package sample.second;
                                class Second { String file = HARDWARE_TIMING_FILE; }
                                """));
        SourceCatalogueLoader loader = new SourceCatalogueLoader(access);

        List<String> violations = new ArrayList<>();
        for (SourceFile source : loader.load(root)) {
            violations.addAll(scanUnauthorizedTimingFilenameConstruction(
                    source.packageName(), source.fileName(), source.content()));
        }

        assertEquals(List.of(
                "sample.first.First.java constructs hardware_timing.jsonl outside "
                        + "com.openggf.trace.timing.HardwareTimingStreamLoader",
                "sample.second.Second.java constructs hardware_timing.jsonl outside "
                        + "com.openggf.trace.timing.HardwareTimingStreamLoader"), violations);
    }

    @Test
    void rejectsDirectWildcardStaticAndFullyQualifiedTimingServiceAccess() {
        assertDetected(scanForbiddenTimingServiceAccess("sample/TraceFrame.java", """
                import com.openggf.game.timing.HardwareTimingService;
                class TraceFrame {}
                """));
        assertDetected(scanForbiddenTimingServiceAccess("sample/TraceEvent.java", """
                import com.openggf.game.timing.*;
                class TraceEvent {}
                """));
        assertDetected(scanForbiddenTimingServiceAccess("sample/TraceBinder.java", """
                import static com.openggf.game.timing.HardwareTimingService.release;
                class TraceBinder {}
                """));
        assertDetected(scanForbiddenTimingServiceAccess("sample/TraceData.java", """
                class TraceData {
                    com.openggf.game.timing.HardwareTimingService timing;
                }
                """));
    }

    @Test
    void discoversAuxiliaryParsersFromOwnedPathsAndParserMarkers() {
        assertTrue(isComparisonOrAuxiliaryParser("com/openggf/trace/TraceData.java", """
                class TraceData { void parse() { loadAuxEvents(); } }
                """));
        assertTrue(isComparisonOrAuxiliaryParser(
                "com/openggf/game/sonic1/specialstage/Sonic1SpecialStageTraceData.java", """
                class Sonic1SpecialStageTraceData { void parse() { TraceData.loadAuxEvents(path); } }
                """));
        assertFalse(isComparisonOrAuxiliaryParser("com/openggf/game/sonic1/objects/Badnik.java", """
                class Badnik { void update() { loadAuxEvents(); } }
                """));
    }

    @Test
    void rejectsAuxiliaryParserThatUsesOnlyTheAuxFilenameLiteralToReachTimingService() {
        String relative = "com/openggf/trace/NewAuxiliaryParser.java";
        String source = """
                package com.openggf.trace;
                import com.openggf.game.timing.HardwareTimingService;
                class NewAuxiliaryParser {
                    void load(java.nio.file.Path directory) {
                        directory.resolve("aux_state.jsonl");
                    }
                }
                """;

        assertTrue(isComparisonOrAuxiliaryParser(relative, source));
        assertDetected(scanForbiddenTimingServiceAccess(relative, source));
    }

    @Test
    void rejectsDirectWildcardStaticAndFullyQualifiedParserAccessFromGameplayOwners() {
        assertDetected(scanGameplayTimingParserAccess("com.openggf.physics", "Physics.java", """
                import com.openggf.trace.timing.HardwareTimingSchedule;
                class Physics {}
                """));
        assertDetected(scanGameplayTimingParserAccess("com.openggf.control", "InputController.java", """
                import com.openggf.trace.timing.*;
                class InputController {}
                """));
        assertDetected(scanGameplayTimingParserAccess("com.openggf.camera", "Camera.java", """
                import static com.openggf.trace.timing.HardwareTimingSchedule.empty;
                class Camera {}
                """));
        assertDetected(scanGameplayTimingParserAccess("com.openggf", "GameLoop.java", """
                class GameLoop {
                    com.openggf.trace.timing.HardwareTimingSchedule schedule;
                }
                """));
        assertDetected(scanGameplayTimingParserAccess("com.openggf", "GameplayMutationRoot.java", """
                import com.openggf.trace.timing.HardwareTimingSchedule;
                class GameplayMutationRoot {
                    void update() { setGameMode(null); }
                }
                """));
    }

    @Test
    void rejectsDirectConcatenatedAndIndirectTimingFilenameConstructionOutsideTheLoader() {
        assertDetected(scanUnauthorizedTimingFilenameConstruction("com.openggf.trace", "TraceData.java", """
                class TraceData { String file = "hardware_timing.jsonl"; }
                """));
        assertDetected(scanUnauthorizedTimingFilenameConstruction("com.openggf.trace", "TraceData.java", """
                class TraceData { String file = "hardware_" + "timing.jsonl"; }
                """));
        assertDetected(scanUnauthorizedTimingFilenameConstruction("com.openggf.trace", "TraceData.java", """
                class TraceData { String file = HARDWARE_TIMING_FILE; }
                """));
        assertTrue(scanUnauthorizedTimingFilenameConstruction(TIMING_PACKAGE_PREFIX,
                "HardwareTimingStreamLoader.java", """
                class HardwareTimingStreamLoader {
                    String file = "hardware_" + "timing.jsonl";
                }
                """).isEmpty());
    }

    @Test
    void rejectsReflectiveAndMethodHandleTimingFixtureMutationAcrossTestRoots() {
        assertDetected(scanReflectiveTimingFixtureAccess("sample/TestTimingFixture.java", """
                import com.openggf.game.timing.HardwareTimingService;
                import java.lang.reflect.Method;
                class TestTimingFixture { void test(Method method) throws Exception { method.invoke(null); } }
                """));
        assertDetected(scanReflectiveTimingFixtureAccess("sample/TestTimingFixture.java", """
                class TestTimingFixture {
                    void test() throws Exception {
                        java.lang.reflect.Method method = null;
                        method.invoke(null);
                        Class.forName("com.openggf.game.timing.HardwareTimingService");
                    }
                }
                """));
        assertDetected(scanReflectiveTimingFixtureAccess("sample/TestTimingFixture.java", """
                import com.openggf.game.timing.HardwareTimingService;
                import java.lang.invoke.MethodHandles;
                class TestTimingFixture {
                    void test(MethodHandles.Lookup lookup) throws Throwable {
                        lookup.findVirtual(HardwareTimingService.class, "release", null).invoke(null);
                    }
                }
                """));
    }

    @Test
    void rejectsReplayPortApplyOutsideTheStatelessBoundaryObserver() {
        assertDetected(scanReplayPortApply("com/openggf/trace/replay/Driver.java", """
                class Driver { void drive(HardwareTimingReplayPort replayPort) {
                    replayPort.apply(null);
                } }
                """));
        assertTrue(scanReplayPortApply(
                "com/openggf/trace/timing/TraceHardwareTimingBoundaryObserver.java",
                "class TraceHardwareTimingBoundaryObserver { void x() { replayPort.apply(null); } }")
                .isEmpty());
        assertDetected(scanReplayPortApply("com/openggf/trace/replay/Alias.java", """
                class Alias { void drive(HardwareTimingReplayPort gate) {
                    gate.apply(null);
                } }
                """));
        assertDetected(scanReplayPortApply("com/openggf/trace/replay/Field.java", """
                class Field {
                    HardwareTimingReplayPort gate;
                    void drive() { this.gate.apply(null); }
                }
                """));
        assertDetected(scanReplayPortApply("com/openggf/trace/replay/Nested.java", """
                class Nested {
                    HardwareTimingReplayPort port() { return null; }
                    void drive() { port().apply(null); }
                }
                """));
        assertDetected(scanReplayPortApply("com/openggf/trace/replay/Driver.java", """
                class Driver { void drive(HardwareTimingReplayPort replayPort) {
                    replayPort.applySuppressedRowCompletion();
                } }
                """));
        assertTrue(scanReplayPortApply(
                "com/openggf/trace/timing/TraceHardwareTimingBoundaryObserver.java",
                """
                class TraceHardwareTimingBoundaryObserver {
                    void x() { replayPort.applySuppressedRowCompletion(); }
                }
                """).isEmpty());
    }

    @Test
    void deferredAuthorityIsConfinedToTheReplayPort() throws IOException {
        List<String> violations = new ArrayList<>();
        for (SourceFile source : productionSources()) {
            violations.addAll(scanDeferredAuthorityAdmission(
                    source.relativePath(), source.content()));
        }
        assertNoViolations(
                "deferred completion authority must remain inside the replay port",
                violations);

        assertDetected(scanDeferredAuthorityAdmission(
                "com/openggf/trace/replay/Driver.java", """
                class Driver {
                    void drive(RecordedCompletionAuthority authority) {
                        authority.admitRecordedDeferredCompletion(null, null, 0, null);
                    }
                }
                """));
        assertTrue(scanDeferredAuthorityAdmission(
                "com/openggf/trace/timing/HardwareTimingReplayPort.java", """
                class HardwareTimingReplayPort {
                    void x() {
                        authority.admitRecordedDeferredCompletion(null, null, 0, null);
                    }
                }
                """).isEmpty());
    }

    @Test
    void suppressedRowObserverEntryIsConfinedToTheClosure() throws IOException {
        List<String> violations = new ArrayList<>();
        for (SourceFile source : productionSources()) {
            violations.addAll(scanSuppressedObserverApply(
                    source.relativePath(), source.content()));
        }
        assertNoViolations(
                "suppressed-row observer entry must remain inside the row closure",
                violations);

        assertDetected(scanSuppressedObserverApply(
                "com/openggf/trace/replay/Driver.java", """
                class Driver {
                    void drive(TraceHardwareTimingBoundaryObserver observer) {
                        observer.applySuppressedRowCompletion();
                    }
                }
                """));
        assertTrue(scanSuppressedObserverApply(
                "com/openggf/trace/replay/TraceSuppressedRowClosure.java", """
                class TraceSuppressedRowClosure {
                    void x() { observer.applySuppressedRowCompletion(); }
                }
                """).isEmpty());
        assertTrue(scanSuppressedObserverApply(
                "com/openggf/trace/timing/TraceHardwareTimingBoundaryObserver.java", """
                class TraceHardwareTimingBoundaryObserver {
                    void x() { replayPort.applySuppressedRowCompletion(); }
                }
                """).isEmpty());
    }

    @Test
    void rejectsGameplaySubsystemDependenciesFromReplayPort() {
        assertDetected(scanReplayPortDependencies("""
                import com.openggf.level.LevelManager;
                class HardwareTimingReplayPort {}
                """));
        assertDetected(scanReplayPortDependencies("""
                import com.openggf.game.TitleCardProvider;
                class HardwareTimingReplayPort {}
                """));
        assertDetected(scanReplayPortDependencies("""
                import com.openggf.game.sonic3k.events.Sonic3kAIZEvents;
                class HardwareTimingReplayPort {}
                """));
        assertDetected(scanReplayPortDependencies("""
                import com.openggf.game.sonic2.objects.TornadoObjectInstance;
                class HardwareTimingReplayPort {}
                """));
        assertDetected(scanReplayPortDependencies("""
                import com.openggf.level.objects.ObjectManager;
                class HardwareTimingReplayPort {}
                """));
        assertTrue(scanReplayPortDependencies("""
                import com.openggf.game.timing.RecordedCompletionAuthority;
                class HardwareTimingReplayPort {}
                """).isEmpty());
    }

    @Test
    void comparisonAndAuxiliaryParsersDoNotImportTheGameplayTimingService() throws IOException {
        List<String> violations = new ArrayList<>();
        for (SourceFile source : productionSources()) {
            if (!isComparisonOrAuxiliaryParser(source.relativePath(), source.content())) {
                continue;
            }
            violations.addAll(scanForbiddenTimingServiceAccess(source.relativePath(), source.content()));
        }

        assertNoViolations("comparison and aux parsers must not control gameplay timing", violations);
    }

    @Test
    void dynamicArtParsersAndComparatorsCannotBecomeHardwareAuthority()
            throws IOException {
        List<String> violations = new ArrayList<>();
        for (SourceFile source : productionSources()) {
            boolean comparisonSource =
                    source.relativePath().startsWith("com/openggf/trace/")
                    || source.relativePath().equals(
                            "com/openggf/game/sonic1/specialstage/"
                                    + "Sonic1SpecialStageTraceData.java");
            if (!comparisonSource
                    || (!source.content().contains("DynamicArtDiagnosticsSnapshot")
                    && !source.content().contains(
                            "dynamic_art_transfer_state_per_frame"))) {
                continue;
            }
            violations.addAll(scanForbiddenTimingServiceAccess(
                    source.relativePath(), source.content()));
            violations.addAll(scanReplayPortApply(
                    source.relativePath(), source.content()));
            violations.addAll(scanUnauthorizedTimingFilenameConstruction(
                    source.packageName(), source.fileName(), source.content()));
        }
        assertNoViolations(
                "dynamic-art evidence must remain outside hardware timing authority",
                violations);
    }

    @Test
    void dynamicArtAuthorityGuardRejectsReplayPortAdmission() {
        assertDetected(scanReplayPortApply(
                "com/openggf/trace/DynamicArtComparator.java", """
                class DynamicArtComparator {
                    HardwareTimingReplayPort port;
                    void compare(Object edge) {
                        port.apply(edge);
                    }
                }
                """));
    }

    @Test
    void onlyTheDedicatedTimingPackageMayParseTheHardwareTimingFile() throws IOException {
        List<String> violations = new ArrayList<>();
        for (SourceFile source : productionSources()) {
            violations.addAll(scanUnauthorizedTimingFilenameConstruction(
                    source.packageName(), source.fileName(), source.content()));
        }

        assertNoViolations("only the timing parser package may parse the hardware timing stream", violations);
    }

    @Test
    void gameplayOwnersDoNotImportTimingParserTypes() throws IOException {
        List<String> violations = new ArrayList<>();
        for (SourceFile source : productionSources()) {
            violations.addAll(scanGameplayTimingParserAccess(
                    source.packageName(), source.fileName(), source.content()));
        }

        assertNoViolations("gameplay owners must receive timing readiness through the gameplay service", violations);
    }

    @Test
    void timingFixturesCannotInvokeGameplayMutationThroughReflection() throws IOException {
        if (!Files.isDirectory(SRC_TEST)) {
            return;
        }

        List<String> violations = new ArrayList<>();
        try (Stream<Path> stream = Files.walk(SRC_TEST)) {
            for (Path file : stream.filter(path -> path.toString().endsWith(".java")).toList()) {
                violations.addAll(scanReflectiveTimingFixtureAccess(
                        SRC_TEST.relativize(file).toString().replace('\\', '/'), Files.readString(file)));
            }
        }

        assertNoViolations("timing fixtures must not mutate gameplay through reflection", violations);
    }

    @Test
    void onlyTheBoundaryObserverMayInvokeReplayPortApply() throws IOException {
        List<String> violations = new ArrayList<>();
        for (SourceFile source : productionSources()) {
            violations.addAll(scanReplayPortApply(source.relativePath(), source.content()));
        }
        assertNoViolations("only the stateless boundary observer may apply replay edges", violations);
    }

    @Test
    void replayPortDoesNotDependOnGameplaySubsystems() throws IOException {
        SourceFile port = productionSource(
                "com/openggf/trace/timing/HardwareTimingReplayPort.java");
        assertNoViolations("replay port must remain bounded to timing authority",
                scanReplayPortDependencies(port.content()));
    }

    @Test
    void initializationPortCanOnlyReturnSchedulingDecisions() throws IOException {
        String source = productionSource("com/openggf/trace/timing/InitializationTimingReplayPort.java").content();
        assertEquals(List.of(), initializationDependencies(source));
        assertFalse(initializationDependencies("import com.openggf.level.LevelManager;").isEmpty());
        assertFalse(initializationDependencies("class P { void x() { GameServices.level(); } }").isEmpty());
        assertFalse(initializationDependencies("class P { void x() { clock.serviceRepresentedVBlank(); } }").isEmpty());
        assertEquals(List.of(), initializationDependencies(
                "import com.openggf.game.internal.NativeLevelLoadPhaseAdmission;"));
    }

    @Test
    void interruptedChildCanOnlyBeOfferedByTheModuleQueueThroughItsObserver() throws IOException {
        var violations = new ArrayList<String>();
        for (var source : productionSources()) {
            violations.addAll(scanInterruptedChild(source.relativePath(), source.content()));
        }
        assertNoViolations("interrupted completion must follow the production dependency", violations);
        assertDetected(scanInterruptedChild("com/openggf/trace/Driver.java",
                "class T { void advance() { observer.resumeInterruptedChild(parent, child); } }"));
        assertDetected(scanInterruptedChild("com/openggf/game/Owner.java",
                "class T { Object f = observer::resumeInterruptedChild; }"));
    }

    // The lexical masks below only replace text with whitespace. Check for
    // required literal fragments before allocating a mask or matching a regex.
    // Always inspect owner files with general dependency or mutation rules.
    private static List<String> scanInterruptedChild(String path, String source) {
        if (!source.contains("resumeInterruptedChild")) {
            return List.of();
        }
        if (Set.of("com/openggf/game/sonic3k/resources/S3kKosModuleQueue.java",
                "com/openggf/trace/timing/TraceHardwareTimingBoundaryObserver.java").contains(path)) {
            return List.of();
        }
        return scanAccess(path, stripCommentsAndStrings(source),
                Pattern.compile("(?:\\.|::)\\s*resumeInterruptedChild\\b"),
                " offers a child outside the production queue or its replay observer");
    }

    @Test
    void ordinaryLevelModuleHoldStaysInTheTimingPortAndProductionTail() throws IOException {
        List<String> violations = new ArrayList<>();
        for (SourceFile source : productionSources()) {
            String path = source.relativePath();
            String code = stripCommentsAndStrings(source.content());
            if (!Set.of("com/openggf/trace/TraceData.java",
                    "com/openggf/trace/timing/HardwareTimingReplayPort.java").contains(path)) {
                violations.addAll(scanAccess(path, code, Pattern.compile("\\.levelLoopModuleHoldRows\\s*\\("),
                        " accesses the held module schedule outside validation and the replay port"));
            }
            if (!Set.of("com/openggf/game/HardwareBoundaryDispatch.java",
                    "com/openggf/trace/timing/TraceHardwareTimingBoundaryObserver.java").contains(path)) {
                violations.addAll(scanAccess(path, code, Pattern.compile("\\.holdsOrdinaryLevelModuleStep\\s*\\("),
                        " queries the held module step outside the boundary observer and production dispatch"));
            }
            if (!path.equals("com/openggf/LevelFrameStep.java")) {
                violations.addAll(scanAccess(path, code, Pattern.compile("\\.serviceOrdinaryLevelPostObjects\\s*\\("),
                        " services the ordinary module tail outside the ordinary level loop"));
            }
        }
        assertNoViolations("ordinary module holds are only scheduling input for the production tail", violations);
    }

    @Test
    void specialStageInitializationHasOnlyOneSourceAndOneProductionServiceOwner() throws IOException {
        List<String> violations = new ArrayList<>();
        for (var source : productionSources()) {
            violations.addAll(scanSpecialStageInitialization(source.relativePath(), source.content()));
        }
        assertNoViolations("SpecialStage timing may only schedule its prepared startup", violations);
        assertDetected(scanSpecialStageInitialization("com/openggf/trace/TraceData.java",
                "class T { String f = \"special_stage_\" + \"initialization_timing.jsonl\"; }"));
        assertDetected(scanSpecialStageInitialization("com/openggf/trace/TraceBinder.java",
                "class T { void f() { loader.loadSpecialStageRun(dir, manifest, movieRows); } }"));
        assertDetected(scanSpecialStageInitialization("com/openggf/GameLoop.java",
                "class T { void f() { LevelFrameStep.serviceSpecialStageFirstWait(context, frame, pad, tail); } }"));
    }

    private static List<String> scanSpecialStageInitialization(String relative, String source) {
        var violations = new ArrayList<String>();
        String loader = "com/openggf/trace/timing/InitializationTimingStreamLoader.java";
        if (!loader.equals(relative)) {
            String compactStrings = stripCommentsPreservingStrings(source).replaceAll("\"\\s*\\+\\s*\"", "");
            if (compactStrings.contains("special_stage_initialization_timing.jsonl")) {
                violations.add(relative + " names the SpecialStage startup stream outside its loader");
            }
            if (!"com/openggf/TraceSessionLauncher.java".equals(relative)) {
                violations.addAll(scanAccess(relative, stripCommentsAndStrings(source),
                        Pattern.compile("\\bloadSpecialStageRun\\b"),
                        " opens the SpecialStage startup stream outside its run launcher"));
            }
        }
        if (!Set.of("com/openggf/LevelFrameStep.java", "com/openggf/SpecialStageFrameExecution.java").contains(relative)) {
            violations.addAll(scanAccess(relative, stripCommentsAndStrings(source),
                    Pattern.compile("\\bserviceSpecialStageFirstWait\\b"),
                    " services the SpecialStage startup interrupt outside its production owner"));
        }
        return violations;
    }

    @Test
    void cdDiscWorkStaysInTheRunCoordinatorAndPreparedWorkBoundary() throws IOException {
        var violations = new ArrayList<String>();
        for (var source : productionSources()) {
            violations.addAll(scanCdDiscWorkAccess(source.relativePath(), source.content()));
        }
        assertEquals(List.of(), violations);
        assertDetected(scanCdDiscWorkAccess("com/openggf/GameLoop.java",
                "class T { void step() { observer.discWorkOnly(); } }"));
        assertDetected(scanCdDiscWorkAccess("com/openggf/trace/TraceBinder.java",
                "class T { void load() { HardwareTimingStreamLoader.loadDiscWork(dir, manifest); } }"));
        assertDetected(scanCdDiscWorkAccess("com/openggf/game/soniccd/CdLevelVIntCounter.java",
                "class T { void tick() { runtime.serviceHardwareTimingBoundary(HardwareServiceBoundary.DISC_PROGRAM_ENTRY); } }"));
        assertDetected(scanCdDiscWorkAccess("com/openggf/game/soniccd/fmv/CdFmvStreamer.java",
                "class T { void tick() { runtime.serviceHardwareTimingBoundary(HardwareServiceBoundary.DISC_DATA_READY); } }"));
        assertDetected(scanCdDiscWorkAccess("com/openggf/game/soniccd/title/CdTitleScreen.java",
                "class T { void tick() { runtime.serviceHardwareTimingBoundary(HardwareServiceBoundary.DISC_DATA_READY); } }"));
        assertDetected(scanCdDiscWorkAccess("com/openggf/trace/TraceBinder.java",
                "class T { void load() { work.preparedDiscWorkSubmission(); } }"));
        assertDetected(scanCdDiscWorkAccess("com/openggf/game/soniccd/ending/CdEndingProgram.java",
                "class T { void tick() { runtime.serviceHardwareTimingBoundary(HardwareServiceBoundary.DISC_DATA_READY); } }"));
    }

    @Test
    void stageLoadCountStaysInTheTimingPortAndTheInitialClockOwner() throws IOException {
        var violations = new ArrayList<String>();
        for (var source : productionSources()) {
            violations.addAll(scanStageLoadCountAccess(source.relativePath(), source.content()));
        }
        assertEquals(List.of(), violations);
        assertDetected(scanStageLoadCountAccess("com/openggf/trace/TraceBinder.java",
                "class T { void load() { port.admitStageLoadInterruptCount(fingerprint); } }"));
        assertDetected(scanStageLoadCountAccess("com/openggf/GameLoop.java",
                "class T { void x() { clock.installStageLoadInterruptCountAdmission(port); } }"));
        assertDetected(scanStageLoadCountAccess("com/openggf/game/soniccd/CdLevelVIntCounter.java",
                "import com.openggf.trace.timing.StageLoadInterruptCountReplayPort;"));
        assertDetected(scanStageLoadCountAccess("com/openggf/trace/timing/StageLoadInterruptCountReplayPort.java",
                "class T { void x() { objects.initVblaCounter(10); } }"));
    }

    private static List<String> scanStageLoadCountAccess(String relative, String source) {
        String coordinator = "com/openggf/trace/replay/runs/CdRunReplaySession.java";
        String port = "com/openggf/trace/timing/StageLoadInterruptCountReplayPort.java";
        String loader = "com/openggf/trace/timing/HardwareTimingStreamLoader.java";
        String owner = "com/openggf/game/soniccd/CdLevelVIntCounter.java";
        String bridge = "com/openggf/game/internal/CdStageLoadInterruptCountAdmission.java";
        if (!relative.equals(port) && !source.contains("StageLoadInterruptCount")
                && !source.contains("stage_load_interrupt_count") && !source.contains("CdRunTiming")) {
            return List.of();
        }
        String code = stripCommentsAndStrings(source);
        var violations = new ArrayList<String>();
        if (!relative.equals(loader) && source.contains("\"stage_load_interrupt_count\"")) {
            violations.add(relative + " names stage-load count wire data outside the root loader");
        }
        if (!Set.of(coordinator, port, loader).contains(relative)) {
            violations.addAll(scanAccess(relative, code,
                    Pattern.compile("\\b(?:StageLoadInterruptCountReplayPort|StageLoadInterruptCount|CdRunTiming)\\b"),
                    " reaches the stage-load count payload outside the timing port and coordinator"));
        }
        if (!Set.of(port, owner, bridge).contains(relative)) {
            violations.addAll(scanAccess(relative, code,
                    Pattern.compile("\\badmitStageLoadInterruptCount\\s*\\("),
                    " admits a stage-load count outside the stage clock owner"));
        }
        if (!Set.of(owner, coordinator).contains(relative)) {
            violations.addAll(scanAccess(relative, code,
                    Pattern.compile("\\binstallStageLoadInterruptCountAdmission\\s*\\("),
                    " installs count admission outside the run coordinator"));
        }
        if (relative.equals(port)) {
            var imports = IMPORT_DECLARATION.matcher(code);
            while (imports.find()) {
                var imported = imports.group(1);
                if (imported.startsWith("com.openggf.") && !imported.startsWith(TIMING_PACKAGE_PREFIX + ".")
                        && !Set.of("com.openggf.game.internal.CdStageLoadInterruptCountAdmission",
                        "com.openggf.game.rewind.RewindSnapshottable").contains(imported)) {
                    violations.add(relative + " imports " + imported);
                }
            }
            if (ROOT_GAMEPLAY_MUTATION.matcher(code).find() || REFLECTIVE_GAMEPLAY_ACCESS.matcher(code).find()
                    || Pattern.compile("\\b(?:initVblaCounter|advanceVblaCounter|submit|claim)\\s*\\(")
                            .matcher(code).find()) {
                violations.add(relative + " mutates gameplay or hardware work");
            }
        }
        return violations;
    }

    private static List<String> scanCdDiscWorkAccess(String relative, String source) {
        if (!source.contains("DiscWork") && !source.contains("discWork")
                && !source.contains("serviceHardwareTimingBoundary")) {
            return List.of();
        }
        var code = stripCommentsAndStrings(source);
        var violations = new ArrayList<String>();
        if (!Set.of("com/openggf/trace/replay/runs/CdRunReplaySession.java",
                "com/openggf/trace/timing/HardwareTimingStreamLoader.java",
                "com/openggf/trace/timing/TraceHardwareTimingBoundaryObserver.java",
                "com/openggf/trace/timing/HardwareTimingReplayPort.java").contains(relative)) {
            violations.addAll(scanAccess(relative, code,
                    Pattern.compile("\\b(?:loadDiscWork|installDiscWork|discWorkOnly|verifyDiscWorkRow|discWorkDue)\\s*\\("),
                    " reaches CD run readiness outside its timing port and run coordinator"));
        }
        String opening = "com/openggf/game/soniccd/fmv/CdFmvScreen.java";
        // The natural ending's owner submits ENDING.MMD and its stream (contract, "Sonic CD natural ending").
        String ending = "com/openggf/game/soniccd/ending/CdEndingProvider.java";
        if (!Set.of(opening, ending).contains(relative)) {
            violations.addAll(scanAccess(relative, code,
                    Pattern.compile("\\bserviceHardwareTimingBoundary\\s*\\(\\s*(?:HardwareServiceBoundary\\.)?DISC_DATA_READY"),
                    " services the first disc bank outside its production owner"));
        }
        if (!Set.of("com/openggf/game/soniccd/SonicCdLevelInitProfile.java",
                "com/openggf/game/soniccd/special/CdSpecialStageProvider.java",
                opening, ending, "com/openggf/game/soniccd/title/CdTitleScreen.java").contains(relative)) {
            violations.addAll(scanAccess(relative, code,
                    Pattern.compile("\\bserviceHardwareTimingBoundary\\s*\\(\\s*(?:HardwareServiceBoundary\\.)?DISC_PROGRAM_ENTRY"),
                    " services disc work outside the production owner"));
            if (!relative.equals("com/openggf/game/soniccd/CdDiscWork.java")) {
                violations.addAll(scanAccess(relative, code, Pattern.compile("\\bpreparedDiscWorkSubmission\\s*\\("),
                        " submits disc work outside the production owner"));
            }
        }
        return violations;
    }

    @Test
    void ownerDependencyChecksApplyEvenWithoutTimingIdentifiers() {
        String dependency = "import com.openggf.game.GameServices;";
        assertDetected(scanStageLoadCountAccess("com/openggf/trace/timing/StageLoadInterruptCountReplayPort.java",
                dependency));
        assertDetected(scanFadeTimingAccess(FADE_PORT, dependency));
        assertDetected(scanTitleLagAccess(TITLE_LAG_PORT, dependency));
        assertDetected(scanResultsSetupTiming(RESULTS_SETUP_PORT, dependency));
        String mutation = "class T { void f() { GameServices.level(); } }";
        assertDetected(scanFadeTimingAccess(CD_RUN, mutation));
        assertDetected(scanResultsSetupTiming(CD_RUN, mutation));
    }

    /**
     * The lost-V-INT admission (contract 2026-11-13 extension): {@code vint_service_timing.jsonl} is named only by its
     * loader, and its loader, schedule and port are reached only from the timing package and the replay's one
     * coordinator. No comparison parser, gameplay owner or other test reads it; the port depends on nothing outside
     * the timing package and the coordinator mutates no gameplay state.
     */
    @Test
    void onlyTheTimingPortAndItsCoordinatorReadTheVIntServiceStream() throws IOException {
        List<String> violations = new ArrayList<>();
        for (SourceFile source : productionSources()) {
            violations.addAll(scanVIntServiceAccess(source.relativePath(), source.content()));
        }
        for (SourceFile source : sourceCatalogues.load(Path.of("src", "test", "java"))) {
            if (source.content().contains("VIntServiceTiming")
                    && !source.relativePath().startsWith("com/openggf/trace/timing/")) {
                violations.addAll(scanAccess(source.relativePath(), stripCommentsAndStrings(source.content()),
                        VINT_SERVICE_TYPES, " reaches the lost-V-INT stream outside its coordinator"));
            }
        }
        violations.addAll(scanVIntServicePortDependencies(productionSource(
                "com/openggf/trace/timing/VIntServiceTimingReplayPort.java").content()));
        violations.addAll(scanVIntServiceCoordinator(productionSource(
                "com/openggf/trace/replay/TraceVIntServiceCoordinator.java").content()));
        assertNoViolations("the lost-V-INT stream is read only by the timing port and its coordinator", violations);

        assertDetected(scanVIntServiceAccess("com/openggf/trace/TraceBinder.java",
                "import com.openggf.trace.timing.VIntServiceTimingStreamLoader;"));
        assertDetected(scanVIntServiceAccess("com/openggf/game/soniccd/CdLevelVIntCounter.java",
                "class C { int[] rows(com.openggf.trace.timing.VIntServiceTimingSchedule s) { return null; } }"));
        assertDetected(scanVIntServiceAccess("com/openggf/trace/TraceData.java",
                "class T { Path p = dir.resolve(\"vint_service_\" + \"timing.jsonl\"); }"));
        assertEquals(List.of(), scanVIntServiceAccess("com/openggf/trace/TraceData.java",
                "// vint_service_timing.jsonl is read by the coordinator\nclass T { }"));
        // The vint_service hardware boundary's wire name is not the stream.
        assertEquals(List.of(), scanVIntServiceAccess("com/openggf/game/timing/HardwareServiceBoundary.java",
                "enum B { VINT_SERVICE(\"vint_service\") }"));
        assertDetected(scanVIntServiceAccess("com/openggf/trace/TraceData.java",
                "class T { String f = \"vint_\" + \"service_timing.jsonl\"; }"));
        assertDetected(scanVIntServiceAccess("com/openggf/GameLoop.java",
                "import com.openggf.trace.replay.TraceVIntServiceCoordinator;"));
        assertDetected(scanVIntServicePortDependencies("import com.openggf.trace.TraceData;"));
        assertDetected(scanVIntServicePortDependencies("import com.openggf.game.GameServices;"));
        assertDetected(scanVIntServiceCoordinator("class C { void x() { GameServices.level(); } }"));
        assertDetected(scanVIntServiceCoordinator("import com.openggf.level.LevelManager;"));
        assertEquals(List.of(), scanVIntServiceCoordinator("import com.openggf.game.GameModule;\n"
                + "import com.openggf.game.internal.UnservicedVBlankAdmission;\nimport com.openggf.trace.TraceData;"));
    }

    private static final Pattern VINT_SERVICE_TYPES = Pattern.compile(
            "\\bVIntServiceTiming(?:StreamLoader|Schedule|ReplayPort)\\b");
    private static final Pattern VINT_SERVICE_FILE_LITERAL = Pattern.compile(
            "\"[^\"\\n]*(?:vint_service_|service_timing)[^\"\\n]*\"");
    private static final Set<String> VINT_SERVICE_READERS = Set.of(
            "com/openggf/trace/timing/VIntServiceTimingStreamLoader.java",
            "com/openggf/trace/timing/VIntServiceTimingSchedule.java",
            "com/openggf/trace/timing/VIntServiceTimingReplayPort.java",
            "com/openggf/trace/replay/TraceVIntServiceCoordinator.java");

    private static final String FADE_PORT = "com/openggf/trace/timing/SpecialStageFadeTimingPort.java";
    private static final String CD_RUN = "com/openggf/trace/replay/runs/CdRunReplaySession.java";
    private static final String CD_FADE_OWNER = "com/openggf/game/soniccd/special/CdSpecialStageSession.java";
    private static final Pattern FADE_PORT_ACCESS = Pattern.compile(
            "\\b(?:SpecialStageFadeTimingPort|admitSpecialStageFadeLag)\\b");
    private static final Pattern FADE_OWNER_ADMISSION = Pattern.compile("\\bserviceRecordedFadeLag\\b");

    @Test
    void specialStageFadeTimingStaysInThePortAndCdRunCoordinator() throws IOException {
        List<String> violations = new ArrayList<>();
        for (SourceFile source : productionSources()) {
            violations.addAll(scanFadeTimingAccess(source.relativePath(), source.content()));
        }
        assertNoViolations("fade lag can only defer an active special-stage fade step", violations);
        assertDetected(scanFadeTimingAccess("com/openggf/trace/TraceBinder.java",
                "import com.openggf.trace.timing.SpecialStageFadeTimingPort;"));
        assertDetected(scanFadeTimingAccess("com/openggf/game/GameFlow.java",
                "class C { void step() { session.serviceRecordedFadeLag(step); } }"));
        assertDetected(scanFadeTimingAccess("com/openggf/trace/TraceData.java",
                "class C { String f = \"special_stage_fade_\" + \"timing.jsonl\"; }"));
        assertDetected(scanFadeTimingAccess(FADE_PORT, "import com.openggf.game.soniccd.special.CdSpecialStageSession;"));
        assertDetected(scanFadeTimingAccess(CD_RUN, "class C { void step() { GameServices.level(); } }"));
    }

    private static List<String> scanFadeTimingAccess(String relative, String source) {
        if (!relative.equals(FADE_PORT) && !relative.equals(CD_RUN)
                && !source.contains("Fade") && !source.contains("special_stage_fade_")
                && !source.contains("fade_timing")) {
            return List.of();
        }
        List<String> violations = new ArrayList<>();
        String code = stripCommentsAndStrings(source);
        if (!relative.equals(FADE_PORT)) {
            var literals = Pattern.compile("\"[^\"\\n]*(?:special_stage_fade_|fade_timing)[^\"\\n]*\"");
            if (literals.matcher(stripCommentsPreservingStrings(source)).find()) {
                violations.add(relative + " names the special-stage fade stream outside its timing port");
            }
            if (!relative.equals(CD_RUN)) {
                violations.addAll(scanAccess(relative, code, FADE_PORT_ACCESS,
                        " reaches the special-stage fade timing port outside the CD run coordinator"));
            }
        } else if (IMPORT_DECLARATION.matcher(code).results().anyMatch(
                imported -> imported.group(1).startsWith("com.openggf.")
                        && !imported.group(1).startsWith(TIMING_PACKAGE_PREFIX + ".")
                        && !imported.group(1).equals(JACKSON_MAPPER_FACTORY))) {
            violations.add(relative + " reaches outside the timing package");
        }
        if (!Set.of(CD_RUN, CD_FADE_OWNER).contains(relative)) {
            violations.addAll(scanAccess(relative, code, FADE_OWNER_ADMISSION,
                    " attempts recorded fade admission outside the CD run coordinator"));
        }
        if (Set.of(FADE_PORT, CD_RUN).contains(relative)
                && (ROOT_GAMEPLAY_MUTATION.matcher(code).find() || REFLECTIVE_GAMEPLAY_ACCESS.matcher(code).find())) {
            violations.add(relative + " reaches gameplay state outside the fade admission boundary");
        }
        return violations;
    }

    private static final String TITLE_LAG_PORT = "com/openggf/trace/timing/CdTitleLagTimingPort.java";
    private static final String TITLE_PROGRAM = "com/openggf/game/soniccd/title/CdTitleProgram.java";

    @Test
    void titleLagStaysInTheCdRunCoordinatorAndItsPreparedTitleStep() throws IOException {
        List<String> violations = new ArrayList<>();
        for (SourceFile source : productionSources()) {
            violations.addAll(scanTitleLagAccess(source.relativePath(), source.content()));
        }
        assertNoViolations("title timing can only defer a prepared title step", violations);
        assertDetected(scanTitleLagAccess("com/openggf/trace/TraceData.java",
                "class T { String f = \"title_lag_\" + \"timing.jsonl\"; }"));
        assertDetected(scanTitleLagAccess("com/openggf/GameLoop.java",
                "class T { void x() { port.admitTitleLag(row, active); } }"));
        assertDetected(scanTitleLagAccess("com/openggf/trace/TraceBinder.java",
                "class T { void x() { title.prepareFirstTitleVSync(); } }"));
        assertDetected(scanTitleLagAccess(TITLE_LAG_PORT, "import com.openggf.game.soniccd.title.CdTitleProgram;"));
    }

    private static List<String> scanTitleLagAccess(String relative, String source) {
        if (!relative.equals(TITLE_LAG_PORT) && !source.contains("TitleLag")
                && !source.contains("title_lag_") && !source.contains("lag_timing")
                && !source.contains("prepareFirstTitleVSync")) {
            return List.of();
        }
        var violations = new ArrayList<String>();
        String code = stripCommentsAndStrings(source);
        if (!TITLE_LAG_PORT.equals(relative)) {
            if (Pattern.compile("\"[^\"\\n]*(?:title_lag_|lag_timing)[^\"\\n]*\"")
                    .matcher(stripCommentsPreservingStrings(source)).find()) {
                violations.add(relative + " names title lag outside its timing port");
            }
            if (!CD_RUN.equals(relative)) {
                violations.addAll(scanAccess(relative, code,
                        Pattern.compile("\\b(?:CdTitleLagTimingPort|admitTitleLag)\\b"),
                        " reaches title lag outside its run coordinator"));
            }
        } else if (IMPORT_DECLARATION.matcher(code).results().anyMatch(
                imported -> imported.group(1).startsWith("com.openggf.")
                        && !imported.group(1).startsWith(TIMING_PACKAGE_PREFIX + ".")
                        && !imported.group(1).equals(JACKSON_MAPPER_FACTORY))) {
            violations.add(relative + " reaches outside the timing package");
        }
        if (!Set.of(CD_RUN, TITLE_PROGRAM).contains(relative)) {
            violations.addAll(scanAccess(relative, code, Pattern.compile("\\bprepareFirstTitleVSync\\b"),
                    " prepares the replay title outside its run coordinator"));
        }
        return violations;
    }

    private static final String RESULTS_SETUP_PORT = "com/openggf/trace/timing/SpecialResultsSetupTimingPort.java";
    private static final String RESULTS_SETUP_OWNER =
            "com/openggf/game/soniccd/special/CdSpecialStageResultsSetup.java";
    private static final String RESULTS_SETUP_PROVIDER =
            "com/openggf/game/soniccd/special/CdSpecialStageProvider.java";

    @Test
    void resultsSetupTimingIsRestrictedToThePreparedSpmmContinuation() throws IOException {
        List<String> violations = new ArrayList<>();
        for (SourceFile source : productionSources()) {
            violations.addAll(scanResultsSetupTiming(source.relativePath(), source.content()));
        }
        assertNoViolations("results timing can only admit prepared SPMM setup", violations);
        assertDetected(scanResultsSetupTiming("com/openggf/trace/TraceData.java",
                "class C { String f = \"special_results_setup_\" + \"timing.jsonl\"; }"));
        assertDetected(scanResultsSetupTiming("com/openggf/GameLoop.java",
                "class C { void run() { setup.installResultsSetupAdmission(null); } }"));
        assertDetected(scanResultsSetupTiming(RESULTS_SETUP_PROVIDER,
                "class C { void run() { port.admitResultsSetup(ordinal, identity); } }"));
        assertDetected(scanResultsSetupTiming(RESULTS_SETUP_PORT, "import com.openggf.game.GameServices;"));
        assertDetected(scanResultsSetupTiming(CD_RUN, "class C { void run() { GameServices.level(); } }"));
    }

    private static List<String> scanResultsSetupTiming(String relative, String source) {
        if (!relative.equals(RESULTS_SETUP_PORT) && !relative.equals(CD_RUN)
                && !source.contains("ResultsSetup") && !source.contains("resultsSetup")
                && !source.contains("results_setup")) {
            return List.of();
        }
        List<String> violations = new ArrayList<>();
        String code = stripCommentsAndStrings(source);
        if (!relative.equals(RESULTS_SETUP_PORT)) {
            if (Pattern.compile("\"[^\"\\n]*(?:special_results_setup_|results_setup_lag|results_setup_end)[^\"\\n]*\"")
                    .matcher(stripCommentsPreservingStrings(source)).find()) {
                violations.add(relative + " names the results setup stream outside its timing port");
            }
            if (!relative.equals(CD_RUN)) {
                violations.addAll(scanAccess(relative, code, Pattern.compile(
                        "\\b(?:SpecialResultsSetupTimingPort|admitResultsSetup)\\b"),
                        " reaches the results setup timing port outside the CD run coordinator"));
            }
        } else if (IMPORT_DECLARATION.matcher(code).results().anyMatch(
                imported -> imported.group(1).startsWith("com.openggf.")
                        && !imported.group(1).startsWith(TIMING_PACKAGE_PREFIX + ".")
                        && !imported.group(1).equals(JACKSON_MAPPER_FACTORY))) {
            violations.add(relative + " reaches outside the timing package");
        }
        if (!Set.of(CD_RUN, RESULTS_SETUP_PROVIDER).contains(relative)) {
            violations.addAll(scanAccess(relative, code, Pattern.compile("\\binstallResultsSetupAdmission\\b"),
                    " installs setup admission outside the CD run coordinator"));
        }
        if (!relative.equals(RESULTS_SETUP_OWNER)) {
            violations.addAll(scanAccess(relative, code, Pattern.compile("\\bresultsSetupReady\\b"),
                    " admits setup outside its SPMM production continuation"));
        }
        if (Set.of(RESULTS_SETUP_PORT, CD_RUN).contains(relative)
                && (ROOT_GAMEPLAY_MUTATION.matcher(code).find() || REFLECTIVE_GAMEPLAY_ACCESS.matcher(code).find())) {
            violations.add(relative + " reaches gameplay state outside the setup admission boundary");
        }
        return violations;
    }

    private static List<String> scanVIntServiceAccess(String relative, String source) {
        if (!source.contains("VIntService") && !source.contains("vint_service_")
                && !source.contains("service_timing")) {
            return List.of();
        }
        List<String> violations = new ArrayList<>();
        if (!relative.equals("com/openggf/trace/timing/VIntServiceTimingStreamLoader.java")
                && VINT_SERVICE_FILE_LITERAL.matcher(stripCommentsPreservingStrings(source)).find()) {
            violations.add(relative + " names the lost-V-INT stream outside its loader");
        }
        if (!VINT_SERVICE_READERS.contains(relative)) {
            violations.addAll(scanAccess(relative, stripCommentsAndStrings(source), VINT_SERVICE_TYPES,
                    " reaches the lost-V-INT stream outside the timing port and its coordinator"));
        }
        if (!relative.equals("com/openggf/trace/replay/TraceVIntServiceCoordinator.java")
                && !relative.equals("com/openggf/trace/replay/CdStageReplaySession.java")) {
            violations.addAll(scanAccess(relative, stripCommentsAndStrings(source),
                    Pattern.compile("\\bTraceVIntServiceCoordinator\\b"),
                    " attempts lost-V-INT admission outside the hosted stage replay session"));
        }
        return violations;
    }

    private static List<String> scanVIntServicePortDependencies(String source) {
        var imports = IMPORT_DECLARATION.matcher(stripCommentsAndStrings(source));
        while (imports.find()) {
            if (imports.group(1).startsWith("com.openggf.") && !imports.group(1).startsWith("com.openggf.trace.timing.")) {
                return List.of("VIntServiceTimingReplayPort imports " + imports.group(1));
            }
        }
        return List.of();
    }

    private static List<String> scanVIntServiceCoordinator(String source) {
        String bounded = stripCommentsAndStrings(source);
        if (ROOT_GAMEPLAY_MUTATION.matcher(bounded).find() || REFLECTIVE_GAMEPLAY_ACCESS.matcher(bounded).find()) {
            return List.of("TraceVIntServiceCoordinator reaches gameplay state");
        }
        var imports = IMPORT_DECLARATION.matcher(bounded);
        while (imports.find()) {
            String imported = imports.group(1);
            if (imported.startsWith("com.openggf.") && !imported.startsWith("com.openggf.trace.")
                    && !imported.equals("com.openggf.game.GameModule")
                    && !imported.equals("com.openggf.game.internal.UnservicedVBlankAdmission")) {
                return List.of("TraceVIntServiceCoordinator imports " + imported);
            }
        }
        return List.of();
    }

    private static List<String> initializationDependencies(String source) {
        String bounded = stripCommentsAndStrings(source).replace(
                "com.openggf.game.internal.NativeLevelLoadPhaseAdmission", "NativeLevelLoadPhaseAdmission");
        for (String prefix : GAMEPLAY_OWNER_PACKAGE_PREFIXES) {
            if (bounded.contains(prefix + ".")) return List.of("initialization input reaches " + prefix);
        }
        if (ROOT_GAMEPLAY_MUTATION.matcher(bounded).find()
                || REFLECTIVE_GAMEPLAY_ACCESS.matcher(bounded).find()
                || Pattern.compile("\\b(?:advanceVblaCounter|advanceTitleCardVblankOnly|serviceRepresentedVBlank)\\s*\\(")
                        .matcher(bounded).find()) {
            return List.of("initialization input mutates production or clock state");
        }
        return List.of();
    }

    private List<SourceFile> productionSources() throws IOException {
        return sourceCatalogues.load(SRC_MAIN);
    }

    private SourceFile productionSource(String relativePath) throws IOException {
        return productionSources().stream()
                .filter(source -> source.relativePath().equals(relativePath))
                .findFirst()
                .orElseThrow(() -> new NoSuchFileException(SRC_MAIN.resolve(relativePath).toString()));
    }

    private static boolean hasPackagePrefix(String packageName, List<String> prefixes) {
        return prefixes.stream().anyMatch(prefix -> packageName.equals(prefix) || packageName.startsWith(prefix + "."));
    }

    private static boolean hasPathPrefix(String relativePath, List<String> prefixes) {
        return prefixes.stream().anyMatch(relativePath::startsWith);
    }

    private static boolean isComparisonOrAuxiliaryParser(String relative, String source) {
        return relative.equals("com/openggf/trace/TraceFrame.java")
                || relative.equals("com/openggf/trace/TraceEvent.java")
                || relative.equals("com/openggf/trace/TraceBinder.java")
                || (hasPathPrefix(relative, AUXILIARY_PARSER_PATH_PREFIXES)
                && AUXILIARY_PARSER_MARKER.matcher(stripCommentsPreservingStrings(source)).find());
    }

    private static List<String> scanForbiddenTimingServiceAccess(String relative, String source) {
        return scanAccess(relative, stripCommentsAndStrings(source), HARDWARE_TIMING_SERVICE_ACCESS,
                " accesses " + HARDWARE_TIMING_SERVICE);
    }

    private static List<String> scanGameplayTimingParserAccess(String packageName, String fileName, String source) {
        if (!source.contains(TIMING_PACKAGE_PREFIX)) {
            return List.of();
        }
        String typeName = packageName + "." + fileName.replaceFirst("\\.java$", "");
        if (typeName.equals("com.openggf.TraceSessionLauncher")) {
            return List.of();
        }
        if (!hasPackagePrefix(packageName, GAMEPLAY_OWNER_PACKAGE_PREFIXES)
                && !ROOT_GAMEPLAY_OWNER_TYPES.contains(typeName)
                && !(packageName.equals("com.openggf")
                && ROOT_GAMEPLAY_MUTATION.matcher(stripCommentsAndStrings(source)).find())) {
            return List.of();
        }
        return scanAccess(typeName.replace('.', '/') + ".java", stripCommentsAndStrings(source), TIMING_PARSER_ACCESS,
                " accesses a " + TIMING_PACKAGE_PREFIX + " parser type");
    }

    private static List<String> scanUnauthorizedTimingFilenameConstruction(
            String packageName, String fileName, String source) {
        if (!source.contains("hardware_") && !source.contains("TIMING_FILE")) {
            return List.of();
        }
        if (packageName.equals(TIMING_PACKAGE_PREFIX) && fileName.equals("HardwareTimingStreamLoader.java")) {
            return List.of();
        }
        if (HARDWARE_TIMING_FILE_LITERAL.matcher(source).find()
                || HARDWARE_TIMING_FILE_CONCATENATION.matcher(source).find()
                || HARDWARE_TIMING_FILE_INDIRECTION.matcher(stripCommentsAndStrings(source)).find()) {
            return List.of(packageName + "." + fileName + " constructs " + HARDWARE_TIMING_FILE
                    + " outside " + TIMING_PACKAGE_PREFIX + ".HardwareTimingStreamLoader");
        }
        return List.of();
    }

    private static List<String> scanReflectiveTimingFixtureAccess(String relative, String source) {
        if (!source.contains("HardwareTiming") && !source.contains("hardware_timing")) {
            return List.of();
        }
        if (REFLECTIVE_GAMEPLAY_ACCESS.matcher(stripCommentsAndStrings(source)).find()) {
            return List.of(relative + " reflectively accesses a hardware-timing gameplay boundary");
        }
        return List.of();
    }

    private static List<String> scanReplayPortApply(String relative, String source) {
        if (!source.contains("HardwareTimingReplayPort")) {
            return List.of();
        }
        if (relative.equals(
                "com/openggf/trace/timing/TraceHardwareTimingBoundaryObserver.java")) {
            return List.of();
        }
        String stripped = stripCommentsAndStrings(source);
        if (!REPLAY_PORT_REFERENCE.matcher(stripped).find()) {
            return List.of();
        }
        return scanAccess(relative, stripped, REPLAY_PORT_APPLY,
                " invokes HardwareTimingReplayPort.apply outside the boundary observer");
    }

    private static List<String> scanReplayPortDependencies(String source) {
        var imports = IMPORT_DECLARATION.matcher(
                stripCommentsAndStrings(source));
        while (imports.find()) {
            String imported = imports.group(1);
            if (imported.startsWith("com.openggf.")
                    && !imported.startsWith("com.openggf.trace.timing.")
                    && !imported.startsWith("com.openggf.game.timing.")
                    && !imported.startsWith("com.openggf.game.rewind.")) {
                return List.of(
                        "HardwareTimingReplayPort imports gameplay dependency "
                                + imported);
            }
        }
        return List.of();
    }

    private static List<String> scanDeferredAuthorityAdmission(
            String relative, String source) {
        if (!source.contains("admitRecordedDeferredCompletion")) {
            return List.of();
        }
        if (relative.equals(
                "com/openggf/trace/timing/HardwareTimingReplayPort.java")) {
            return List.of();
        }
        return scanAccess(
                relative,
                stripCommentsAndStrings(source),
                DEFERRED_AUTHORITY_ADMISSION,
                " invokes deferred completion authority outside the replay port");
    }

    private static List<String> scanSuppressedObserverApply(
            String relative, String source) {
        if (!source.contains("applySuppressedRowCompletion")) {
            return List.of();
        }
        if (relative.equals(
                "com/openggf/trace/replay/TraceSuppressedRowClosure.java")
                || relative.equals(
                "com/openggf/trace/timing/TraceHardwareTimingBoundaryObserver.java")) {
            return List.of();
        }
        return scanAccess(
                relative,
                stripCommentsAndStrings(source),
                SUPPRESSED_OBSERVER_APPLY,
                " invokes suppressed-row observer entry outside the row closure");
    }

    private static List<String> scanAccess(String relative, String source, Pattern access, String message) {
        return access.matcher(source).find() ? List.of(relative + message) : List.of();
    }

    private static void assertDetected(List<String> violations) {
        assertFalse(violations.isEmpty(), "source guard must reject this bypass form");
    }

    private static String stripCommentsAndStrings(String source) {
        StringBuilder stripped = new StringBuilder(source.length());
        boolean inLineComment = false;
        boolean inBlockComment = false;
        boolean inString = false;
        boolean inChar = false;
        boolean escaping = false;

        for (int index = 0; index < source.length(); index++) {
            char current = source.charAt(index);
            char next = index + 1 < source.length() ? source.charAt(index + 1) : '\0';
            if (inLineComment) {
                if (current == '\n' || current == '\r') {
                    inLineComment = false;
                    stripped.append(current);
                } else {
                    stripped.append(' ');
                }
            } else if (inBlockComment) {
                if (current == '*' && next == '/') {
                    stripped.append("  ");
                    index++;
                    inBlockComment = false;
                } else {
                    stripped.append(current == '\n' || current == '\r' ? current : ' ');
                }
            } else if (inString || inChar) {
                char terminator = inString ? '"' : '\'';
                stripped.append(current == '\n' || current == '\r' || current == terminator ? current : ' ');
                if (escaping) {
                    escaping = false;
                } else if (current == '\\') {
                    escaping = true;
                } else if (current == terminator) {
                    inString = false;
                    inChar = false;
                }
            } else if (current == '/' && next == '/') {
                stripped.append("  ");
                index++;
                inLineComment = true;
            } else if (current == '/' && next == '*') {
                stripped.append("  ");
                index++;
                inBlockComment = true;
            } else {
                if (current == '"') {
                    inString = true;
                } else if (current == '\'') {
                    inChar = true;
                }
                stripped.append(current);
            }
        }
        return stripped.toString();
    }

    private static String stripCommentsPreservingStrings(String source) {
        StringBuilder stripped = new StringBuilder(source.length());
        boolean inLineComment = false;
        boolean inBlockComment = false;
        boolean inString = false;
        boolean inChar = false;
        boolean escaping = false;

        for (int index = 0; index < source.length(); index++) {
            char current = source.charAt(index);
            char next = index + 1 < source.length() ? source.charAt(index + 1) : '\0';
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
                    index++;
                    inBlockComment = false;
                } else {
                    stripped.append(current == '\n' || current == '\r' ? current : ' ');
                }
                continue;
            }
            if (inString || inChar) {
                char terminator = inString ? '"' : '\'';
                stripped.append(current);
                if (escaping) {
                    escaping = false;
                } else if (current == '\\') {
                    escaping = true;
                } else if (current == terminator) {
                    inString = false;
                    inChar = false;
                }
                continue;
            }
            if (current == '/' && next == '/') {
                stripped.append("  ");
                index++;
                inLineComment = true;
            } else if (current == '/' && next == '*') {
                stripped.append("  ");
                index++;
                inBlockComment = true;
            } else {
                if (current == '"') {
                    inString = true;
                } else if (current == '\'') {
                    inChar = true;
                }
                stripped.append(current);
            }
        }
        return stripped.toString();
    }

    private static void assertNoViolations(String message, List<String> violations) {
        if (!violations.isEmpty()) {
            fail(message + ":\n  " + String.join("\n  ", violations));
        }
    }

    private record SourceFile(String relativePath, String packageName, String fileName, String content) {
    }

    private interface SourceTreeAccess {
        List<Path> javaFiles(Path root) throws IOException;

        String readString(Path file) throws IOException;
    }

    private static final class SourceCatalogueLoader {
        private final SourceTreeAccess access;
        private final Map<Path, List<SourceFile>> sourcesByRoot = new java.util.HashMap<>();

        private SourceCatalogueLoader(SourceTreeAccess access) {
            this.access = access;
        }

        private List<SourceFile> load(Path root) throws IOException {
            Path rootKey = root.toAbsolutePath().normalize();
            List<SourceFile> cachedSources = sourcesByRoot.get(rootKey);
            if (cachedSources != null) {
                return cachedSources;
            }
            List<SourceFile> sources = new ArrayList<>();
            for (Path file : access.javaFiles(root).stream().sorted().toList()) {
                String content = access.readString(file);
                var matcher = PACKAGE_DECLARATION.matcher(content);
                String relative = root.relativize(file).toString().replace('\\', '/');
                if (!matcher.find()) {
                    throw new AssertionError("missing package declaration: " + relative);
                }
                sources.add(new SourceFile(
                        relative,
                        matcher.group(1),
                        file.getFileName().toString(),
                        content));
            }
            List<SourceFile> catalogue = List.copyOf(sources);
            sourcesByRoot.put(rootKey, catalogue);
            return catalogue;
        }
    }

    private static final class CountingSourceTreeAccess implements SourceTreeAccess {
        private final Map<Path, List<Path>> filesByRoot;
        private final Map<Path, String> contents;
        private final Map<Path, Integer> walkCounts = new java.util.HashMap<>();
        private int readCount;

        private CountingSourceTreeAccess(Map<Path, List<Path>> filesByRoot, Map<Path, String> contents) {
            this.filesByRoot = filesByRoot;
            this.contents = contents;
        }

        @Override
        public List<Path> javaFiles(Path root) {
            walkCounts.merge(root, 1, Integer::sum);
            return filesByRoot.getOrDefault(root, List.of());
        }

        @Override
        public String readString(Path file) {
            readCount++;
            return contents.get(file);
        }

        private int walkCount(Path root) {
            return walkCounts.getOrDefault(root, 0);
        }

        private int readCount() {
            return readCount;
        }
    }

    private static final class FileSystemSourceTreeAccess implements SourceTreeAccess {
        @Override
        public List<Path> javaFiles(Path root) throws IOException {
            try (Stream<Path> stream = Files.walk(root)) {
                return stream.filter(path -> path.toString().endsWith(".java")).toList();
            }
        }

        @Override
        public String readString(Path file) throws IOException {
            return Files.readString(file);
        }
    }
}
