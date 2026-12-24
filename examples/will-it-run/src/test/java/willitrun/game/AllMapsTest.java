// Derived from Doom: Copyright (C) 1993-1996 Id Software, Inc.; Copyright (C) 2005-2014 Simon Howard.
// Java version: OpenGGF contributors, 2026. GPL-2.0-or-later, see LICENSE.
package willitrun.game;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import willitrun.map.LevelLoader;
import willitrun.world.Defs;

/** Every map in the WAD: loads, runs and survives a save, whatever it is built from. */
class AllMapsTest {
    private static final int TICS = 350, NIGHTMARE = 4;

    @Test
    void everyMapRunsAndCanBeSaved() {
        byte[] wad = Runs.wad();
        Runs.MemoryStore files = new Runs.MemoryStore();
        DoomApp app = Runs.app(wad, files), copy = Runs.app(wad, files);
        boolean doom2 = app.doom().game.mode == Defs.COMMERCIAL;
        int maps = 0;
        for (int episode = 1; episode <= (doom2 ? 1 : 4); episode++) {
            for (int map = 1; map <= (doom2 ? 32 : 9); map++) {
                String name = LevelLoader.mapName(app.doom().game.mode, episode, map);
                if (app.doom().wad.check(name) < 0) continue;
                run(app, copy, name, episode, map, maps++ % 2 == 0 ? NIGHTMARE : 2);
            }
        }
        System.out.println(maps + " maps ran " + TICS + " tics");
        assertTrue(maps >= 9);
    }

    private static void run(DoomApp app, DoomApp copy, String name, int episode, int map, int skill) {
        app.doom().control.newGame(skill, episode, map);
        for (int i = 0; i < TICS; i++) {
            app.tic();
            if (app.doom().game.console().playerstate == Defs.PST_LIVE) continue;
            // Nobody defends the player; waking up again would restart the map.
            app.doom().game.console().cmd.buttons = 0;
        }
        assertEquals(TICS, app.doom().game.leveltime, name);
        assertTrue(app.game().saveNow(0, name), name);
        assertTrue(copy.game().loadNow(0), name);
        assertArrayEquals(app.game().saveFile(), copy.game().saveFile(), name);
        for (int i = 0; i < 70; i++) {
            app.tic();
            copy.tic();
            assertEquals(StateDump.line(app.doom()), StateDump.line(copy.doom()), name);
        }
        assertArrayEquals(app.game().saveFile(), copy.game().saveFile(), name);
    }

    @Test
    void aMapTheWadLacksIsRefused() {
        DoomApp app = Runs.app(Runs.wad(), new Runs.MemoryStore());
        app.tic();
        app.doom().control.newGame(2, 7, 40);
        for (int i = 0; i < 5; i++) app.tic();
        if (app.doom().game.mode == Defs.SHAREWARE || app.doom().game.mode == Defs.REGISTERED) return; // clamped to E?M9
        assertEquals(Defs.GS_DEMOSCREEN, app.doom().game.state);
        assertNull(app.doom().game.level);
    }
}
