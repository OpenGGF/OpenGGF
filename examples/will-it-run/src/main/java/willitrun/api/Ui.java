// Derived from Doom: Copyright (C) 1993-1996 Id Software, Inc.; Copyright (C) 2005-2014 Simon Howard.
// Java version: OpenGGF contributors, 2026. GPL-2.0-or-later, see LICENSE.
package willitrun.api;

import willitrun.core.Screen;
import willitrun.world.Intermission;

/** m_menu, hu_stuff, st_stuff, am_map, wi_stuff, f_finale, f_wipe and D_Display. */
public interface Ui {
    /** Offers an event to the menu, then the HUD, status bar (cheats) and map, or the finale. True when used up. */
    boolean responder(Event event);
    /** M_Ticker: every tic, even paused. */
    void menuTicker();
    /** ST_Start and HU_Start. */
    void levelStarted();
    /** ST_Ticker, AM_Ticker and HU_Ticker. */
    void levelTicker();
    /** WI_Start; when the tally ends the ui calls {@link GameControl#worldDone}. */
    void startIntermission(Intermission stats);
    void intermissionTicker();
    /** F_StartFinale and F_Ticker; Doom II's mid-game texts end with {@link GameControl#worldDone}. */
    void startFinale();
    void finaleTicker();
    /**
     * D_Display: the whole picture for the current game state, menu included, with the melt between states.
     * May be called more or less often than the tics. {@code frac} is as in {@link Renderer#view}.
     */
    void draw(Screen to, int frac);
    /**
     * True while the melt runs. The original stops the game for it: until it ends, a tic should call only
     * {@link #menuTicker}, which moves the melt on.
     */
    default boolean wiping() { return false; }
    /** The colours changed: {@code map} gives the new number for each old one in a picture kept for the melt. */
    default void recolour(byte[] map) { }
    /** Opens the menu (host's pause button) or closes it. */
    void toggleMenu();
}
