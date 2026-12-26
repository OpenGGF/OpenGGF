// Derived from Doom: Copyright (C) 1993-1996 Id Software, Inc.; Copyright (C) 2005-2014 Simon Howard.
// Java version: OpenGGF contributors, 2026. GPL-2.0-or-later, see LICENSE.
package willitrun.game;

import willitrun.Doom;
import willitrun.info.Music;
import willitrun.world.Defs;
import willitrun.world.GameState;

/** The title loop from d_main.c: pictures and recorded demos in turn until a game starts. */
final class AttractLoop {
    private final Doom doom;
    private int step, pageTics;
    private boolean pending;

    AttractLoop(Doom doom) { this.doom = doom; }

    /** D_StartTitle: from the first picture at the next tic. */
    void restart() {
        step = -1;
        pending = true;
    }

    /** D_AdvanceDemo: on to the next picture or demo at the next tic. */
    void advance() { pending = true; }

    /** Something else is about to start. */
    void cancel() { pending = false; }

    boolean pending() { return pending; }

    /** D_PageTicker. */
    void pageTicker() { if (--pageTics < 0) pending = true; }

    /** D_DoAdvanceDemo. The Ultimate Doom has a fourth demo; one the WAD lacks is skipped by {@link Game}. */
    void next() {
        GameState g = doom.game;
        pending = false;
        g.console().playerstate = Defs.PST_LIVE; // not reborn
        g.userGame = false;
        g.paused = false;
        boolean doom2 = g.mode == Defs.COMMERCIAL;
        step = (step + 1) % (g.mode == Defs.RETAIL ? 7 : 6);
        switch (step) {
            case 0 -> title(doom2 ? 11 * Defs.TICRATE : 170);
            case 1 -> doom.control.playDemo("DEMO1");
            case 2 -> page("CREDIT", 200);
            case 3 -> doom.control.playDemo("DEMO2");
            case 4 -> {
                if (doom2) title(11 * Defs.TICRATE);
                else page(g.mode == Defs.RETAIL ? "CREDIT" : "HELP2", 200);
            }
            case 5 -> doom.control.playDemo("DEMO3");
            default -> doom.control.playDemo("DEMO4");
        }
    }

    private void title(int tics) {
        page("TITLEPIC", tics);
        doom.sound.music(doom.game.mode == Defs.COMMERCIAL ? Music.mus_dm2ttl : Music.mus_intro, false);
    }

    private void page(String name, int tics) {
        doom.game.state = Defs.GS_DEMOSCREEN;
        doom.game.page = doom.wad.check(name) < 0 ? "TITLEPIC" : name;
        pageTics = tics;
    }
}
