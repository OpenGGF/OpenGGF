package com.openggf.tests.trace;

import com.openggf.tests.SessionInvocationExtension;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Opt-in full-fleet standalone torture sweep covering every committed
 * standalone cartridge trace without a full dedicated replay. Use
 * {@code --fill-missing} to also run cartridge segments that the continuous
 * walks did not reach or only checked for dynamic art.
 *
 * <p>Run via:
 * <pre>
 * python3 tools/testing/maven_queue.py --suite trace-torture --forks 2 --fill-missing
 * </pre>
 *
 * <p>Narrow with {@code -Dtrace.torture.filter=<regex>}, e.g. {@code ^s1/}
 * or {@code soz_completerun}.
 */
@Tag("trace-torture")
@ExtendWith(SessionInvocationExtension.class)
public class TestTraceFleetTorture {

    private static final Path TRACES_ROOT = Path.of("src/test/resources/traces");
    private static final String FILTER_PROPERTY = "trace.torture.filter";

    /**
     * Standalone directories already replayed by dedicated canonical classes
     * included in {@code -Ptrace-torture}. A targeted probe such as the SSZ1
     * bridge test, which stops before the first lag row, still needs a full replay.
     */
    private static final Set<String> COVERED_BY_DEDICATED_CLASSES = Set.of(
            "kis2/ehz1",
            "s1/credits_00_ghz1",
            "s1/credits_01_mz2",
            "s1/credits_02_syz3",
            "s1/credits_03_lz3",
            "s1/credits_04_slz3",
            "s1/credits_05_sbz1",
            "s1/credits_06_sbz2",
            "s1/credits_07_ghz1b",
            "s1/ghz1_fullrun",
            "s1/mz1_fullrun",
            "s2/arz",
            "s2/arz2",
            "s2/cnz",
            "s2/cnz2",
            "s2/cpz",
            "s2/cpz2",
            "s2/dez_ending",
            "s2/ehz1_fullrun",
            "s2/htz",
            "s2/htz2",
            "s2/mcz",
            "s2/mcz2",
            "s2/mtz",
            "s2/mtz2",
            "s2/mtz3",
            "s2/ooz",
            "s2/ooz2",
            "s2/scz",
            "s2/special_stage",
            "s2/wfz",
            "s3k/aiz1_to_hcz_fullrun",
            "s3k/cnz",
            "s3k/mgz"
    );

    private static final Set<String> CARTRIDGE_GAMES = Set.of("s1", "s2", "kis2", "s3k");

    public static List<String> standaloneFixtures() throws IOException {
        Path root = TraceFixtureRoot.resolve(TRACES_ROOT);
        if (!Files.isDirectory(root)) {
            return List.of();
        }
        String rawFilter = System.getProperty(FILTER_PROPERTY);
        Pattern filter = (rawFilter != null && !rawFilter.isBlank()) ? Pattern.compile(rawFilter.trim()) : null;

        try (Stream<Path> walk = Files.walk(root, 3)) {
            return walk
                    .filter(p -> p.getFileName().toString().equals("metadata.json"))
                    .map(Path::getParent)
                    .map(dir -> root.relativize(dir).toString().replace('\\', '/'))
                    .filter(rel -> !rel.contains("/runs/"))
                    .filter(rel -> {
                        int slash = rel.indexOf('/');
                        return slash > 0 && CARTRIDGE_GAMES.contains(rel.substring(0, slash));
                    })
                    .filter(rel -> !COVERED_BY_DEDICATED_CLASSES.contains(rel))
                    .filter(rel -> filter == null || filter.matcher(rel).find())
                    .sorted(Comparator.naturalOrder())
                    .toList();
        }
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("standaloneFixtures")
    void replayStandaloneFixture(String relativeFixtureDir) throws Exception {
        CartridgeTraceReplay.assertMatches(TRACES_ROOT.resolve(relativeFixtureDir));
    }
}
