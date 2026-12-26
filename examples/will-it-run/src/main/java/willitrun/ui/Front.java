// Derived from Doom: Copyright (C) 1993-1996 Id Software, Inc.; Copyright (C) 2005-2014 Simon Howard.
// Java version: OpenGGF contributors, 2026. GPL-2.0-or-later, see LICENSE.
package willitrun.ui;

import willitrun.Doom;
import willitrun.api.Event;
import willitrun.api.Ui;
import willitrun.core.Fixed;
import willitrun.core.Screen;
import willitrun.world.Defs;
import willitrun.world.GameState;
import willitrun.world.Intermission;

/** D_Display and G_Responder: decides what is on the screen, in which order it is drawn, and who hears the keys. */
public final class Front implements Ui {
    private static final int FORCE_MELT = -1;
    private final Doom doom;
    private final Paint paint;
    private final StatusBar status;
    private final Hud hud;
    private final Cheats cheats;
    private final Automap map;
    private final Menu menu;
    private final Tally tally;
    private final Finale finale;
    private final Melt melt = new Melt();

    /** The state last drawn (wipegamestate): a different one melts in. */
    private int drawnState = Defs.GS_DEMOSCREEN;
    /** What was last on the screen, for the melt to start from. */
    private byte[] shown = new byte[0];
    private int shownWidth;
    /** The last level picture had no status bar, or a help page over it. */
    private boolean barHidden, barCovered;

    public Front(Doom doom) {
        this.doom = doom;
        Strings strings = new Strings(doom.wad);
        paint = new Paint(doom);
        status = new StatusBar(doom);
        hud = new Hud(doom, paint, strings);
        cheats = new Cheats(doom, strings);
        map = new Automap(doom, strings, status::refresh);
        menu = new Menu(doom, paint, strings, hud);
        tally = new Tally(doom, paint);
        finale = new Finale(doom, paint, strings, () -> drawnState = FORCE_MELT);
    }

    @Override public boolean responder(Event event) {
        if (menu.responder(event)) return true;
        GameState game = doom.game;
        boolean down = event.type() == Event.KEY_DOWN;
        if (game.demoPlayback || game.state == Defs.GS_DEMOSCREEN) {
            // Any key brings up the menu during the attract loop.
            if (down) menu.open();
            return down;
        }
        if (game.state == Defs.GS_FINALE) return finale.responder(event);
        if (game.state != Defs.GS_LEVEL || game.level == null) return false;
        if (hud.responder(event)) return true;
        if (down) cheats.type(event);
        return map.responder(event);
    }

    @Override public void recolour(byte[] map) { for (int i = 0; i < shown.length; i++) shown[i] = map[shown[i] & 255]; }

    @Override public void toggleMenu() { menu.toggle(); }

    @Override public void menuTicker() {
        // The skull stands still while the screen melts, as nothing but the melt runs then.
        if (melt.active()) melt.tick();
        else menu.ticker();
    }

    @Override public boolean wiping() { return melt.active(); }

    @Override public void levelStarted() {
        // G_DoLoadLevel: starting a level from inside one, after dying for example, melts too.
        if (drawnState == Defs.GS_LEVEL) drawnState = FORCE_MELT;
        map.stop();
        status.start();
        hud.start();
    }

    @Override public void levelTicker() {
        status.ticker();
        map.ticker();
        hud.ticker();
    }

    @Override public void startIntermission(Intermission stats) {
        map.stop();
        tally.start(stats);
    }

    @Override public void intermissionTicker() { tally.ticker(); }

    @Override public void startFinale() {
        map.stop();
        finale.start();
    }

    @Override public void finaleTicker() { finale.ticker(); }

    @Override public void draw(Screen to, int frac) {
        int state = doom.game.state;
        if (shown.length != to.pixels.length || shownWidth != to.width) {
            // First picture, or the player changed the window: there is nothing of this size to melt from.
            if (shown.length != 0) {
                melt.stop();
                drawnState = state;
            }
            shown = new byte[to.pixels.length];
            shownWidth = to.width;
        }
        map.resize(to.width, to.height - StatusBar.HEIGHT);
        if (state != drawnState) melt.begin(shown, to.width, to.height, doom.rng);
        drawnState = state;

        boolean still = melt.active() || !doom.options.smooth || doom.game.paused
                || menu.active() && !doom.game.demoPlayback && !doom.game.netgame;
        drawState(to, still ? Fixed.FRACUNIT : frac);
        menu.draw(to);
        if (melt.active()) {
            melt.draw(to);
            menu.draw(to);
        }
        System.arraycopy(to.pixels, 0, shown, 0, shown.length);
    }

    private void drawState(Screen to, int frac) {
        GameState game = doom.game;
        to.palette = 0;
        switch (game.state) {
            case Defs.GS_LEVEL -> {
                if (game.level == null || game.console().mo == null) paint.clear(to);
                else drawLevel(to, frac);
            }
            case Defs.GS_INTERMISSION -> tally.draw(to);
            case Defs.GS_FINALE -> finale.draw(to);
            default -> paint.page(to, game.page);
        }
        if (game.paused) drawPause(to);
    }

    private void drawLevel(Screen to, int frac) {
        GameState game = doom.game;
        int blocks = doom.options.screenBlocks;
        to.palette = status.palette();
        if (game.automapActive) {
            map.draw(to);
        } else {
            doom.renderer.view(game.display(), to, blocks, frac);
            if (blocks < 10) doom.renderer.border(to, blocks);
        }
        boolean bar = blocks < 11 || game.automapActive;
        if (barHidden && blocks < 11 || barCovered && !menu.coversScreen()) status.refresh();
        barHidden = blocks >= 11;
        barCovered = menu.coversScreen();
        if (bar) status.draw(to);
        hud.draw(to);
    }

    private void drawPause(Screen to) {
        int blocks = doom.options.screenBlocks, y = 4;
        if (blocks < 10 && !doom.game.automapActive) {
            int view = blocks * (to.height - StatusBar.HEIGHT) / 10 & ~7;
            y += (to.height - StatusBar.HEIGHT - view) / 2;
        }
        paint.picture(to, (to.width - 68) / 2, y, "M_PAUSE");
    }
}
