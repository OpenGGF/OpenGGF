// Derived from Doom: Copyright (C) 1993-1996 Id Software, Inc.; Copyright (C) 2005-2014 Simon Howard.
// Java version: OpenGGF contributors, 2026. GPL-2.0-or-later, see LICENSE.
package willitrun.game;

import willitrun.Doom;
import willitrun.api.Pad;
import willitrun.world.Defs;
import willitrun.world.Player;
import willitrun.world.TicCmd;

/** G_BuildTiccmd: turns what the player holds into one tic of movement. */
final class CommandBuilder {
    private static final int SLOW_TURN_TICS = 6, SLOW_TURN = 320, MAX_MOVE = 50;

    private final Doom doom;
    /** Tics a turn key has been held: the first few turn slowly, for aiming. */
    private int turnHeld;

    CommandBuilder(Doom doom) { this.doom = doom; }

    void clear() { turnHeld = 0; }

    void build(TicCmd cmd) {
        Pad pad = doom.pad;
        boolean run = pad.run ^ doom.options.alwaysRun;
        int walk = run ? 50 : 25, sidestep = run ? 40 : 24, turn = run ? 1280 : 640;
        turnHeld = pad.turnLeft || pad.turnRight ? turnHeld + 1 : 0;
        if (turnHeld > 0 && turnHeld < SLOW_TURN_TICS) turn = SLOW_TURN;

        int angle = 0, forward = 0, side = 0;
        if (pad.turnRight) angle -= turn;
        if (pad.turnLeft) angle += turn;
        // A cubic curve gives fine aim near the stick's centre.
        float stick = limit(pad.turn);
        angle -= Math.round(1280 * stick * stick * stick);
        if (pad.forward) forward += walk;
        if (pad.back) forward -= walk;
        forward += Math.round(walk * limit(pad.move));
        if (pad.strafeRight) side += sidestep;
        if (pad.strafeLeft) side -= sidestep;
        side += Math.round(sidestep * limit(pad.strafe));

        cmd.forwardmove = Math.clamp(forward, -MAX_MOVE, MAX_MOVE);
        cmd.sidemove = Math.clamp(side, -MAX_MOVE, MAX_MOVE);
        cmd.angleturn = (short) angle;
        cmd.buttons = (pad.fire ? Defs.BT_ATTACK : 0) | (pad.use ? Defs.BT_USE : 0);
        int weapon = pad.weapon;
        if (weapon < 0) weapon = doom.game.state == Defs.GS_LEVEL ? step(weapon == -1 ? -1 : 1) + 1 : 0;
        if (weapon > 0) cmd.buttons |= Defs.BT_CHANGE | weapon - 1 << Defs.BT_WEAPONSHIFT;
        pad.weapon = 0; // one press, one change
    }

    private static float limit(float stick) { return Math.clamp(stick, -1f, 1f); }

    /** G_NextWeapon: the number key that selects the next weapon the player could use. */
    private int step(int direction) {
        int[] order = {Defs.WP_FIST, Defs.WP_CHAINSAW, Defs.WP_PISTOL, Defs.WP_SHOTGUN, Defs.WP_SUPERSHOTGUN,
                Defs.WP_CHAINGUN, Defs.WP_MISSILE, Defs.WP_PLASMA, Defs.WP_BFG};
        Player p = doom.game.console();
        int current = p.pendingweapon == Defs.WP_NOCHANGE ? p.readyweapon : p.pendingweapon;
        int start = 0;
        while (start < order.length - 1 && order[start] != current) start++;
        int i = start;
        do i = Math.floorMod(i + direction, order.length); while (i != start && !selectable(p, order[i]));
        // The chainsaw shares the fist's key and the super shotgun the shotgun's.
        return order[i] == Defs.WP_CHAINSAW ? Defs.WP_FIST : order[i] == Defs.WP_SUPERSHOTGUN ? Defs.WP_SHOTGUN : order[i];
    }

    private boolean selectable(Player p, int weapon) {
        if (weapon == Defs.WP_SUPERSHOTGUN && doom.game.mode != Defs.COMMERCIAL) return false;
        if ((weapon == Defs.WP_PLASMA || weapon == Defs.WP_BFG) && doom.game.mode == Defs.SHAREWARE) return false;
        if (!p.weaponowned[weapon]) return false;
        return weapon != Defs.WP_FIST || !p.weaponowned[Defs.WP_CHAINSAW] || p.powers[Defs.PW_STRENGTH] != 0;
    }
}
