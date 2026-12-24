// Derived from Doom: Copyright (C) 1993-1996 Id Software, Inc.; Copyright (C) 2005-2014 Simon Howard.
// Java version: OpenGGF contributors, 2026. GPL-2.0-or-later, see LICENSE.
package willitrun.game;

import willitrun.world.Defs;
import willitrun.world.TicCmd;

/** A recorded game: who plays which map, then four bytes per player per tic. */
final class Demo {
    private static final int VERSION = 109, HEADER = 13, END = 0x80;

    final int skill, episode, map, deathmatch, consolePlayer;
    final boolean respawn, fast, noMonsters;
    final boolean[] playerInGame = new boolean[Defs.MAXPLAYERS];
    private final byte[] data;
    int at = HEADER;

    private Demo(byte[] d) {
        data = d;
        skill = d[1];
        episode = d[2];
        map = d[3];
        deathmatch = d[4];
        respawn = d[5] != 0;
        fast = d[6] != 0;
        noMonsters = d[7] != 0;
        consolePlayer = d[8];
        for (int i = 0; i < playerInGame.length; i++) playerInGame[i] = d[9 + i] != 0;
    }

    /** Null for a recording from another version, which the original refuses too. */
    static Demo open(byte[] data) {
        if (data.length <= HEADER || data[0] != VERSION || data[8] < 0 || data[8] >= Defs.MAXPLAYERS
                || data[9 + data[8]] == 0) return null;
        return new Demo(data);
    }

    /** G_ReadDemoTiccmd: false at the end. */
    boolean read(TicCmd cmd) {
        if (at + 4 > data.length || (data[at] & 255) == END) return false;
        cmd.forwardmove = data[at++];
        cmd.sidemove = data[at++];
        cmd.angleturn = (short) (data[at++] << 8);
        cmd.buttons = data[at++] & 255;
        return true;
    }
}
