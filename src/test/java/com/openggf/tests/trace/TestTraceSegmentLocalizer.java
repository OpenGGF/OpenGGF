package com.openggf.tests.trace;

import com.openggf.tests.rules.SonicGame;
import com.openggf.trace.TraceMetadata;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * On-demand single-segment trace localizer replacing hundreds of per-segment
 * wrapper classes. Run via:
 *
 * <pre>
 * mvn -Dmse=off -Ptrace-segment \
 *   -Dtrace.segment=s3k/runs/s3k-sonic-tails-complete-emeralds/hcz test
 * </pre>
 *
 * <p>The {@code -Dtrace.segment} value may be relative to
 * {@code src/test/resources/traces}, relative to the repository root, or an
 * absolute directory containing {@code metadata.json}. Game, zone, and act are
 * resolved from {@code metadata.json}.
 */
@Tag("trace-segment")
public class TestTraceSegmentLocalizer extends AbstractTraceReplayTest {

    private static final String SEGMENT_PROPERTY = "trace.segment";
    private static final Path DEFAULT_TRACES_ROOT = Path.of("src/test/resources/traces");

    private Path resolvedSegmentDir;
    private TraceMetadata resolvedMetadata;

    private Path requireSegmentDirectory() {
        if (resolvedSegmentDir != null) {
            return resolvedSegmentDir;
        }
        String raw = System.getProperty(SEGMENT_PROPERTY);
        Assumptions.assumeTrue(raw != null && !raw.isBlank(),
                "Pass -D" + SEGMENT_PROPERTY + "=<trace-dir> to run a single segment");
        Path candidate = Path.of(raw.trim());
        if (!Files.isDirectory(candidate)) {
            Path underTraces = DEFAULT_TRACES_ROOT.resolve(candidate);
            if (Files.isDirectory(underTraces)) {
                candidate = underTraces;
            }
        }
        Path resolved = TraceFixtureRoot.resolve(candidate);
        if (!Files.isDirectory(resolved)) {
            throw new IllegalArgumentException(
                    "Trace segment directory not found: " + raw + " (resolved: " + resolved + ")");
        }
        resolvedSegmentDir = candidate;
        return candidate;
    }

    private TraceMetadata requireMetadata() {
        if (resolvedMetadata != null) {
            return resolvedMetadata;
        }
        Path dir = TraceFixtureRoot.resolve(requireSegmentDirectory());
        try {
            resolvedMetadata = TraceMetadata.load(dir.resolve("metadata.json"));
            return resolvedMetadata;
        } catch (IOException e) {
            throw new UncheckedIOException("Failed to load metadata.json from " + dir, e);
        }
    }

    static SonicGame resolveGame(TraceMetadata meta) {
        String game = meta.game();
        if (game == null) {
            throw new IllegalArgumentException("metadata.json missing 'game' field");
        }
        return switch (game.toLowerCase(java.util.Locale.ROOT)) {
            case "s1", "sonic1" -> SonicGame.SONIC_1;
            case "s2", "sonic2", "kis2" -> SonicGame.SONIC_2;
            case "s3k", "sonic3k" -> SonicGame.SONIC_3K;
            default -> throw new IllegalArgumentException("Unsupported cartridge game in metadata: " + game);
        };
    }

    static int resolveZone(TraceMetadata meta) {
        int romZoneId = meta.zoneId() != null ? meta.zoneId() : 0;
        if ("s1".equalsIgnoreCase(meta.game())) {
            if (romZoneId == 1 && meta.act() == 4) {
                return 5; // SBZ3 is stored as LZ act 4 in ROM, progression zone 5 in engine
            }
            if (romZoneId == 5 && meta.act() == 3) {
                return 6; // FZ is stored as SBZ act 3 in ROM, progression zone 6 in engine
            }
            return switch (romZoneId) {
                case 0 -> 0; // GHZ
                case 1 -> 3; // LZ
                case 2 -> 1; // MZ
                case 3 -> 4; // SLZ
                case 4 -> 2; // SYZ
                case 5 -> 5; // SBZ
                case 6 -> 6; // FZ
                default -> romZoneId;
            };
        }
        return romZoneId;
    }

    static int resolveAct(TraceMetadata meta) {
        int romZoneId = meta.zoneId() != null ? meta.zoneId() : 0;
        if ("s1".equalsIgnoreCase(meta.game())) {
            if (romZoneId == 1 && meta.act() == 4) {
                return 2; // SBZ3 engine act index
            }
            if (romZoneId == 5 && meta.act() == 3) {
                return 0; // FZ engine act index
            }
        }
        return Math.max(0, meta.act() - 1);
    }

    @Override
    protected SonicGame game() {
        return resolveGame(requireMetadata());
    }

    @Override
    protected int zone() {
        return resolveZone(requireMetadata());
    }

    @Override
    protected int act() {
        return resolveAct(requireMetadata());
    }

    @Override
    protected Path traceDirectory() {
        return requireSegmentDirectory();
    }

    @Test
    @Override
    public void replayMatchesTrace() throws Exception {
        requireSegmentDirectory();
        super.replayMatchesTrace();
    }
}
