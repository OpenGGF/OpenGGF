// Derived from Doom: Copyright (C) 1993-1996 Id Software, Inc.; Copyright (C) 2005-2014 Simon Howard.
// Java version: OpenGGF contributors, 2026. GPL-2.0-or-later, see LICENSE.
package willitrun.play;

import static willitrun.core.Fixed.ANG180;
import static willitrun.core.Fixed.ANG90;
import static willitrun.core.Fixed.FRACUNIT;
import static willitrun.core.Fixed.mul;
import static willitrun.info.States.S_PLAY;
import static willitrun.info.States.S_PLAY_RUN1;
import static willitrun.world.Defs.*;

import willitrun.Doom;
import willitrun.core.Fixed;
import willitrun.world.GameState;
import willitrun.world.Mobj;
import willitrun.world.Player;
import willitrun.world.TicCmd;

/** p_user.c: turning a player's input into movement, view height, weapon changes and power-up timers. */
final class Players {
    private static final int MAXBOB = 0x100000, ANG5 = ANG90 / 18, INVERSECOLORMAP = 32;

    private final Play play;
    private final Doom doom;
    private final GameState game;
    /** Keeps its last value while a teleported player is held still, so saved games need it. */
    boolean onGround;

    Players(Play play) {
        this.play = play;
        doom = play.doom;
        game = doom.game;
    }

    /** P_PlayerThink. */
    void think(Player player) {
        Mobj mo = player.mo;
        if ((player.cheats & CF_NOCLIP) != 0) mo.flags |= MF_NOCLIP;
        else mo.flags &= ~MF_NOCLIP;

        TicCmd cmd = player.cmd;
        if ((mo.flags & MF_JUSTATTACKED) != 0) { // the chainsaw pulls forward
            cmd.angleturn = 0;
            cmd.forwardmove = 0xc800 / 512;
            cmd.sidemove = 0;
            mo.flags &= ~MF_JUSTATTACKED;
        }
        if (player.playerstate == PST_DEAD) {
            deathThink(player);
            return;
        }

        if (mo.reactiontime != 0) mo.reactiontime--; // held still after a teleport
        else move(player);
        calcHeight(player);
        if (mo.subsector.sector.special != 0) doom.specials.playerInSector(player);

        if ((cmd.buttons & BT_SPECIAL) != 0) cmd.buttons = 0; // a pause or save, not a fight
        if ((cmd.buttons & BT_CHANGE) != 0) changeWeapon(player, (cmd.buttons & BT_WEAPONMASK) >> BT_WEAPONSHIFT);
        if ((cmd.buttons & BT_USE) != 0) {
            if (!player.usedown) {
                play.gunfire.use(player);
                player.usedown = true;
            }
        } else {
            player.usedown = false;
        }
        play.weapons.move(player);
        countDown(player);
    }

    /** P_Thrust. */
    private void thrust(Mobj mo, int angle, int move) {
        mo.momx += mul(move, doom.tables.cos(angle));
        mo.momy += mul(move, doom.tables.sin(angle));
    }

    /** P_MovePlayer. */
    private void move(Player player) {
        Mobj mo = player.mo;
        TicCmd cmd = player.cmd;
        mo.angle += cmd.angleturn << 16;
        onGround = mo.z <= mo.floorz;
        if (cmd.forwardmove != 0 && onGround) thrust(mo, mo.angle, cmd.forwardmove * 2048);
        if (cmd.sidemove != 0 && onGround) thrust(mo, mo.angle - ANG90, cmd.sidemove * 2048);
        if ((cmd.forwardmove != 0 || cmd.sidemove != 0) && mo.state.index == S_PLAY)
            play.mobjs.setState(mo, S_PLAY_RUN1);
    }

    /** P_CalcHeight: walking bob, landing and steps. */
    private void calcHeight(Player player) {
        Mobj mo = player.mo;
        player.bob = Math.min(MAXBOB, mul(mo.momx, mo.momx) + mul(mo.momy, mo.momy) >> 2);
        if ((player.cheats & CF_NOMOMENTUM) != 0 || !onGround) {
            player.viewz = mo.z + player.viewheight;
            return;
        }
        int angle = Fixed.FINEANGLES / 20 * game.leveltime & Fixed.FINEMASK;
        int bob = mul(player.bob / 2, doom.tables.finesine[angle]);
        if (player.playerstate == PST_LIVE) {
            player.viewheight += player.deltaviewheight;
            if (player.viewheight > VIEWHEIGHT) {
                player.viewheight = VIEWHEIGHT;
                player.deltaviewheight = 0;
            }
            if (player.viewheight < VIEWHEIGHT / 2) {
                player.viewheight = VIEWHEIGHT / 2;
                if (player.deltaviewheight <= 0) player.deltaviewheight = 1;
            }
            if (player.deltaviewheight != 0) {
                player.deltaviewheight += FRACUNIT / 4;
                if (player.deltaviewheight == 0) player.deltaviewheight = 1;
            }
        }
        player.viewz = Math.min(mo.z + player.viewheight + bob, mo.ceilingz - 4 * FRACUNIT);
    }

    /** P_DeathThink: sinks to the floor and turns to face the killer. */
    private void deathThink(Player player) {
        Mobj mo = player.mo;
        play.weapons.move(player);
        if (player.viewheight > 6 * FRACUNIT) player.viewheight -= FRACUNIT;
        if (player.viewheight < 6 * FRACUNIT) player.viewheight = 6 * FRACUNIT;
        player.deltaviewheight = 0;
        onGround = mo.z <= mo.floorz;
        calcHeight(player);

        if (player.attacker != null && player.attacker != mo) {
            int angle = doom.tables.pointToAngle(mo.x, mo.y, player.attacker.x, player.attacker.y);
            int off = angle - mo.angle;
            if (Integer.compareUnsigned(off, ANG5) < 0 || Integer.compareUnsigned(off, -ANG5) > 0) {
                mo.angle = angle;
                if (player.damagecount != 0) player.damagecount--;
            } else if (Integer.compareUnsigned(off, ANG180) < 0) {
                mo.angle += ANG5;
            } else {
                mo.angle -= ANG5;
            }
        } else if (player.damagecount != 0) {
            player.damagecount--;
        }
        if ((player.cmd.buttons & BT_USE) != 0) player.playerstate = PST_REBORN;
    }

    /** Picks the weapon; it comes up once the current one can be put away. */
    private void changeWeapon(Player player, int weapon) {
        if (weapon == WP_FIST && player.weaponowned[WP_CHAINSAW]
                && !(player.readyweapon == WP_CHAINSAW && player.powers[PW_STRENGTH] != 0)) weapon = WP_CHAINSAW;
        if (game.mode == COMMERCIAL && weapon == WP_SHOTGUN && player.weaponowned[WP_SUPERSHOTGUN]
                && player.readyweapon != WP_SUPERSHOTGUN) weapon = WP_SUPERSHOTGUN;
        if (!player.weaponowned[weapon] || weapon == player.readyweapon) return;
        // The shareware game has no pictures for these two, even for a cheat.
        if (game.mode == SHAREWARE && (weapon == WP_PLASMA || weapon == WP_BFG)) return;
        player.pendingweapon = weapon;
    }

    private void countDown(Player player) {
        int[] powers = player.powers;
        if (powers[PW_STRENGTH] != 0) powers[PW_STRENGTH]++; // counts up: the red tint fades by it
        if (powers[PW_INVULNERABILITY] != 0) powers[PW_INVULNERABILITY]--;
        if (powers[PW_INVISIBILITY] != 0 && --powers[PW_INVISIBILITY] == 0) player.mo.flags &= ~MF_SHADOW;
        if (powers[PW_INFRARED] != 0) powers[PW_INFRARED]--;
        if (powers[PW_IRONFEET] != 0) powers[PW_IRONFEET]--;
        if (player.damagecount != 0) player.damagecount--;
        if (player.bonuscount != 0) player.bonuscount--;

        if (powers[PW_INVULNERABILITY] != 0) player.fixedcolormap = shows(powers[PW_INVULNERABILITY]) ? INVERSECOLORMAP : 0;
        else player.fixedcolormap = shows(powers[PW_INFRARED]) ? 1 : 0;
    }

    /** A power's colours flicker in its last seconds. */
    private static boolean shows(int tics) { return tics > 4 * 32 || (tics & 8) != 0; }
}
