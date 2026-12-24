// Derived from Doom: Copyright (C) 1993-1996 Id Software, Inc.; Copyright (C) 2005-2014 Simon Howard.
// Java version: OpenGGF contributors, 2026. GPL-2.0-or-later, see LICENSE.
package willitrun.game;

import willitrun.Doom;
import willitrun.api.Event;
import willitrun.api.Renderer;
import willitrun.api.Sound;
import willitrun.api.Ui;
import willitrun.core.Screen;
import willitrun.world.Defs;
import willitrun.world.Intermission;
import willitrun.world.Mobj;
import willitrun.world.Player;
import willitrun.world.Sector;

/** Placeholders until the real parts land. {@link DoomApp} stops using each as its replacement arrives. */
final class StandIns {
    private StandIns() { }

    static final class Quiet implements Sound {
        @Override public void start(Mobj origin, int sfx) { }
        @Override public void start(Sector origin, int sfx) { }
        @Override public void stop(Object origin) { }
        @Override public void levelStarted() { }
        @Override public void music(int song, boolean loop) { }
        @Override public void stopMusic() { }
        @Override public void pause() { }
        @Override public void resume() { }
        @Override public void update(Mobj listener) { }
    }

    static final class Blank implements Renderer {
        @Override public void levelLoaded() { }
        @Override public void view(Player player, Screen to, int blocks, int frac) { }
        @Override public void border(Screen to, int blocks) { }
    }

    /** No menus; intermissions and finales pass after two seconds. */
    static final class Bare implements Ui {
        private final Doom doom;
        private int wait;

        Bare(Doom doom) { this.doom = doom; }

        @Override public boolean responder(Event event) { return false; }
        @Override public void menuTicker() { }
        @Override public void levelStarted() { }
        @Override public void levelTicker() { }
        @Override public void startIntermission(Intermission stats) { wait = 70; }
        @Override public void intermissionTicker() { if (--wait == 0) doom.control.worldDone(); }
        @Override public void startFinale() { wait = 70; }
        @Override public void finaleTicker() {
            if (--wait == 0 && doom.game.mode == Defs.COMMERCIAL) doom.control.worldDone();
        }
        @Override public void draw(Screen to, int frac) {
            if (doom.game.state == Defs.GS_LEVEL)
                doom.renderer.view(doom.game.display(), to, doom.options.screenBlocks, frac);
        }
        @Override public void toggleMenu() { }
    }
}
