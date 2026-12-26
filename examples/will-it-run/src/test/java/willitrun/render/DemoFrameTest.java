// Derived from Doom: Copyright (C) 1993-1996 Id Software, Inc.; Copyright (C) 2005-2014 Simon Howard.
// Java version: OpenGGF contributors, 2026. GPL-2.0-or-later, see LICENSE.
package willitrun.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.zip.CRC32;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;
import willitrun.Doom;
import willitrun.core.Fixed;
import willitrun.core.Screen;
import willitrun.game.DoomApp;
import willitrun.game.Runs;
import willitrun.world.Defs;

/**
 * Replays the WAD's own demos and compares every view with the original's, through hashes in demo-views.txt. Set
 * DOOM_WAD to an IWAD; one that is not in the list is skipped.
 */
class DemoFrameTest {
    private static final int GROUP = 175;

    @TestFactory List<DynamicTest> everyViewMatchesTheOriginal() throws Exception {
        String path = System.getenv("DOOM_WAD");
        assumeTrue(path != null, "DOOM_WAD is not set");
        byte[] wad = Files.readAllBytes(Path.of(path));
        String id = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-1").digest(wad));
        String list = new String(getClass().getResourceAsStream("demo-views.txt").readAllBytes(), StandardCharsets.UTF_8);
        List<DynamicTest> tests = new ArrayList<>();
        list.lines().map(line -> line.split(" ")).filter(line -> line[0].equals(id))
                .forEach(line -> tests.add(DynamicTest.dynamicTest(line[1] + " on " + line[2], () -> replay(wad, line))));
        assumeTrue(!tests.isEmpty(), "No hashes for this WAD");
        return tests;
    }

    private static void replay(byte[] wad, String[] expected) {
        DoomApp app = Runs.app(wad, new Runs.MemoryStore());
        Doom doom = app.doom();
        doom.renderer = new View(doom);
        Screen screen = new Screen(320, 200);
        CRC32 crc = new CRC32();
        int views = 0;
        doom.control.playDemo(expected[1]);
        app.tic(); // the original runs one tic before it starts to draw
        for (app.tic(); doom.game.demoPlayback && doom.game.state == Defs.GS_LEVEL; app.tic()) {
            doom.renderer.view(doom.game.display(), screen, 10, Fixed.FRACUNIT);
            crc.update(screen.pixels, 0, 320 * 168);
            if (++views % GROUP == 0) check(expected, views, crc);
        }
        if (views % GROUP != 0) check(expected, views, crc);
        assertEquals(Integer.parseInt(expected[3]), views, "tics with a view");
    }

    private static void check(String[] expected, int views, CRC32 crc) {
        int group = (views - 1) / GROUP;
        assertEquals(expected[4 + group], String.format("%08x", crc.getValue()),
                "the views of tics " + (group * GROUP + 2) + " to " + (views + 1));
        crc.reset();
    }
}
