// Derived from Doom: Copyright (C) 1993-1996 Id Software, Inc.; Copyright (C) 2005-2014 Simon Howard.
// Java version: OpenGGF contributors, 2026. GPL-2.0-or-later, see LICENSE.
package willitrun.world;

/** doomstat.h: the state every part reads. Only {@code game} writes it, except where a field says otherwise. */
public final class GameState {
    /** Defs.SHAREWARE, REGISTERED, COMMERCIAL (Doom II) or RETAIL (The Ultimate Doom). */
    public int mode;
    public int skill, episode = 1, map = 1;
    public int gametic, leveltime, levelstarttic;
    /** Defs.GS_*. */
    public int state = Defs.GS_DEMOSCREEN;
    public boolean paused, userGame, demoPlayback, demoRecording, netgame;
    public int deathmatch;
    public boolean respawnMonsters, fastMonsters, noMonsters;
    public final Player[] players = {new Player(0), new Player(1), new Player(2), new Player(3)};
    public final boolean[] playerInGame = new boolean[Defs.MAXPLAYERS];
    public int consolePlayer, displayPlayer;
    /** Counted by the simulation as it spawns things and sectors. */
    public int totalKills, totalItems, totalSecret;
    /** The full-screen picture of the attract loop while {@code state} is GS_DEMOSCREEN. */
    public String page = "TITLEPIC";
    /** The running map, null before the first one loads. */
    public Level level;
    /** ui writes these two. */
    public boolean menuActive, automapActive;

    public Player console() { return players[consolePlayer]; }
    public Player display() { return players[displayPlayer]; }
}
