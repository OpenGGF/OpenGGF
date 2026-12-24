// Derived from Doom: Copyright (C) 1993-1996 Id Software, Inc.; Copyright (C) 2005-2014 Simon Howard.
// Java version: OpenGGF contributors, 2026. GPL-2.0-or-later, see LICENSE.
package willitrun.api;

/** g_game.c and d_main.c: what the simulation, the menus and the host may ask for. Most take effect next tic. */
public interface GameControl {
    /** G_ExitLevel and G_SecretExitLevel. */
    void exitLevel();
    void secretExitLevel();
    /** G_WorldDone, from the intermission or a mid-game finale. */
    void worldDone();
    /** G_DeferedInitNew. */
    void newGame(int skill, int episode, int map);
    void saveGame(int slot, String description);
    void loadGame(int slot);
    /** The six slots' descriptions; null when empty. */
    String[] saveDescriptions();
    /** Back to the attract loop. */
    void endGame();
    /** Plays a demo lump. */
    void playDemo(String lump);
    /** The player chose Quit: the host closes the scene. */
    void quit();
    boolean quitRequested();
}
