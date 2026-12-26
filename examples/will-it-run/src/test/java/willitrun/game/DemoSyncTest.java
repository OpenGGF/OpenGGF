// Derived from Doom: Copyright (C) 1993-1996 Id Software, Inc.; Copyright (C) 2005-2014 Simon Howard.
// Java version: OpenGGF contributors, 2026. GPL-2.0-or-later, see LICENSE.
package willitrun.game;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.fail;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;

/**
 * Plays the WAD's own demos and compares every tic's things, sectors and player with the original's. The expected
 * hashes come from tools/demo_hashes.py. When one fails, {@link Runs} writes our side in full.
 */
class DemoSyncTest {
    private static final int BLOCK = 35;

    private record Expected(String demo, int tics, List<String> hashes, String last) { }

    @TestFactory
    List<DynamicTest> demosMatchTheOriginalOnEveryTic() throws Exception {
        byte[] wad = Runs.wad();
        List<DynamicTest> tests = new ArrayList<>();
        for (Expected e : expected(wad)) tests.add(DynamicTest.dynamicTest(e.demo, () -> play(wad, e)));
        return tests;
    }

    private static List<Expected> expected(byte[] wad) throws Exception {
        String sha1 = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-1").digest(wad));
        String text;
        try (InputStream in = DemoSyncTest.class.getResourceAsStream("/willitrun/demos/" + sha1 + ".txt")) {
            assumeTrue(in != null, "No reference for the WAD with SHA-1 " + sha1);
            text = new String(in.readAllBytes(), StandardCharsets.US_ASCII);
        } catch (IOException e) {
            throw new AssertionError(e);
        }
        List<Expected> demos = new ArrayList<>();
        String[] head = null;
        List<String> hashes = null;
        for (String line : text.lines().toList()) {
            if (line.startsWith("#")) continue;
            if (line.startsWith("demo ")) {
                head = line.split(" ");
                hashes = new ArrayList<>();
            } else if (line.startsWith("last ")) {
                demos.add(new Expected(head[1], Integer.parseInt(head[2]), hashes, line.substring(5)));
            } else {
                hashes.addAll(List.of(line.split(" ")));
            }
        }
        return demos;
    }

    private static void play(byte[] wad, Expected e) {
        DoomApp app = Runs.app(wad, new Runs.MemoryStore());
        app.doom().control.playDemo(e.demo);
        int tics = 0;
        long hash = Runs.FNV_START;
        String last = null;
        long time = -System.nanoTime();
        for (app.tic(); app.doom().game.demoPlayback; app.tic()) {
            last = StateDump.line(app.doom());
            hash = Runs.fnv(hash, last + "\n");
            if (++tics % BLOCK != 0) continue;
            check(e, tics, hash, last);
            hash = Runs.FNV_START;
        }
        time += System.nanoTime();
        assertEquals(e.last, last);
        assertEquals(e.tics, tics);
        if (tics % BLOCK != 0) check(e, tics, hash, last);
        System.out.printf("%s: %d tics match, %.0f tics per second with state lines%n", e.demo, tics, tics * 1e9 / time);
    }

    private static void check(Expected e, int tics, long hash, String line) {
        int block = (tics - 1) / BLOCK;
        if (block < e.hashes.size() && e.hashes.get(block).equals(HexFormat.of().toHexDigits(hash))) return;
        fail(e.demo + " differs from the original between tics " + (block * BLOCK + 1) + " and " + tics + ". Here: " + line);
    }
}
