// Derived from Doom: Copyright (C) 1993-1996 Id Software, Inc.; Copyright (C) 2005-2014 Simon Howard.
// Java version: OpenGGF contributors, 2026. GPL-2.0-or-later, see LICENSE.
package willitrun.game;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;
import willitrun.world.Defs;

/** A saved game must go on exactly as if it had never been saved. */
class SaveGameTest {
    private static final int SAVES = 6;

    private record Point(int tic, int demoPosition) { }

    @TestFactory
    List<DynamicTest> demosContinueIdenticallyAfterLoading() {
        byte[] wad = Runs.wad();
        List<DynamicTest> tests = new ArrayList<>();
        for (int i = 1; i <= 4; i++) {
            String lump = "DEMO" + i;
            DoomApp app = Runs.app(wad, new Runs.MemoryStore());
            if (app.doom().wad.check(lump) < 0) continue;
            Demo demo = Demo.open(app.doom().wad.lump(lump));
            // Games with other players cannot be saved.
            if (demo == null || demo.playerInGame[1]) continue;
            tests.add(DynamicTest.dynamicTest(lump, () -> continues(wad, lump)));
        }
        return tests;
    }

    private static void continues(byte[] wad, String lump) {
        Runs.MemoryStore files = new Runs.MemoryStore();
        DoomApp whole = Runs.app(wad, files);
        int length = (whole.doom().wad.lump(lump).length - 14) / 4;
        List<Point> points = new ArrayList<>();
        List<String> lines = new ArrayList<>();
        whole.doom().control.playDemo(lump);
        for (whole.tic(); whole.doom().game.demoPlayback; whole.tic()) {
            lines.add(StateDump.line(whole.doom()));
            if (points.size() < SAVES && lines.size() == length * (points.size() + 1) / (SAVES + 1)) {
                assertTrue(whole.game().saveNow(points.size(), "tic " + lines.size()));
                points.add(new Point(lines.size(), whole.game().demo().at));
            }
        }
        assertEquals(SAVES, points.size());
        byte[] end = whole.game().saveFile();

        for (int slot = 0; slot < SAVES; slot++) {
            Point from = points.get(slot);
            DoomApp loaded = Runs.app(wad, files);
            assertEquals("tic " + from.tic, loaded.doom().control.saveDescriptions()[slot]);
            assertTrue(loaded.game().loadNow(slot));
            assertEquals(lines.get(from.tic - 1), StateDump.line(loaded.doom()));
            Demo demo = Demo.open(loaded.doom().wad.lump(lump));
            demo.at = from.demoPosition;
            loaded.game().resumeDemo(demo);
            int tic = from.tic;
            for (loaded.tic(); loaded.doom().game.demoPlayback; loaded.tic())
                assertEquals(lines.get(tic++), StateDump.line(loaded.doom()), "saved at " + from.tic);
            assertEquals(lines.size(), tic);
            // Everything the state lines leave out: textures, view height, who hunts whom.
            assertArrayEquals(end, loaded.game().saveFile(), "saved at " + from.tic);
        }
    }

    @Test
    void damagedAndForeignSavesAreRefusedAndTheGameGoesOn() {
        Runs.MemoryStore files = new Runs.MemoryStore();
        DoomApp app = Runs.app(Runs.wad(), files);
        app.doom().control.newGame(2, 1, 1);
        app.tic();
        app.doom().control.saveGame(3, "MY GAME");
        app.tic();
        app.tic();
        assertEquals("MY GAME", app.doom().control.saveDescriptions()[3]);
        assertEquals("game saved.", app.doom().game.console().message);
        assertNull(app.doom().control.saveDescriptions()[2]);

        String name = files.files.keySet().stream().filter(n -> n.endsWith("3.dsg")).findFirst().orElseThrow();
        byte[] bad = files.files.get(name).clone();
        bad[bad.length / 2] ^= 1;
        files.files.put(name.replace("3.dsg", "4.dsg"), bad);
        files.files.put(name.replace("3.dsg", "5.dsg"), new byte[3]);
        DoomApp again = Runs.app(Runs.wad(), files);
        assertNull(again.doom().control.saveDescriptions()[4]);
        assertNull(again.doom().control.saveDescriptions()[5]);
        again.doom().control.newGame(2, 1, 1);
        again.tic();
        int tics = again.doom().game.leveltime;
        assertFalse(again.game().loadNow(4));
        again.doom().control.loadGame(5);
        again.tic();
        assertEquals(tics + 1, again.doom().game.leveltime);
        again.doom().control.loadGame(3);
        again.tic();
        assertTrue(again.doom().game.userGame);
        assertEquals(Defs.GS_LEVEL, again.doom().game.state);
        assertEquals(StateDump.line(app.doom()), StateDump.line(again.doom()));
    }
}
