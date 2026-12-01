package com.openggf.tools;

import com.openggf.game.soniccd.CdTestMedia;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TestRouteFrameBudgetProbe {
    private static final Path PPZ_ROUTE = Path.of("src/test/resources/routes/scd/ppz1-opening.txt");

    @TempDir
    Path temp;

    @Test
    void rejectsUnknownSonicCdZoneBeforeOpeningMedia() {
        Path output = temp.resolve("frame-log.csv");
        var failure = assertThrows(IllegalArgumentException.class,
                () -> RouteFrameBudgetProbe.main(new String[] {
                        "--game", "scd", "--zone", "ghz", "--act", "0",
                        "--route", PPZ_ROUTE.toString(), "--frame-log", output.toString()
                }));
        assertTrue(failure.getMessage().contains("Unknown Sonic CD zone 'ghz'"), failure.getMessage());
    }

    @Test
    void profilesPalmtreePanicFromDiscWithAudioAndRewind() throws Exception {
        CdTestMedia.usaCue();
        Path output = temp.resolve("frame-log.csv");
        RouteFrameBudgetProbe.main(new String[] {
                "--game", "scd", "--zone", "ppz", "--act", "0", "--frames", "32",
                "--route", PPZ_ROUTE.toString(), "--rewind", "--audio", "--frame-log", output.toString()
        });

        List<String> rows = Files.readAllLines(output);
        assertEquals(33, rows.size());
        List<String> columns = List.of(rows.getFirst().split(","));
        assertTrue(columns.containsAll(List.of("audio", "rewind.capture", "render.gpu_wait", "zone", "act", "player_x")));
        for (String row : rows.subList(1, rows.size())) {
            String[] values = row.split(",");
            assertEquals("0", values[columns.indexOf("zone")]);
            assertEquals("0", values[columns.indexOf("act")]);
            assertTrue(Integer.parseInt(values[columns.indexOf("player_x")]) >= 0);
        }
    }
}
