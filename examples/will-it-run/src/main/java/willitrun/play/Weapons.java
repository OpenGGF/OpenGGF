// Derived from Doom: Copyright (C) 1993-1996 Id Software, Inc.; Copyright (C) 2005-2014 Simon Howard.
// Java version: OpenGGF contributors, 2026. GPL-2.0-or-later, see LICENSE.
package willitrun.play;

import static willitrun.core.Fixed.ANG180;
import static willitrun.core.Fixed.ANG90;
import static willitrun.core.Fixed.FRACUNIT;
import static willitrun.core.Fixed.mul;
import static willitrun.info.States.*;
import static willitrun.play.Gunfire.MELEERANGE;
import static willitrun.play.Gunfire.MISSILERANGE;
import static willitrun.world.Defs.*;

import willitrun.Doom;
import willitrun.core.Fixed;
import willitrun.info.Sfx;
import willitrun.info.State;
import willitrun.info.Things;
import willitrun.world.GameState;
import willitrun.world.Mobj;
import willitrun.world.Player;
import willitrun.world.PspDef;

/** p_pspr.c and d_items.c: the weapon on screen, and firing it. */
final class Weapons {
    /** weaponinfo_t: ammunition and the state each stage of handling starts in. */
    record WeaponInfo(int ammo, int up, int down, int ready, int attack, int flash) { }

    private static final int SPEED = 6 * FRACUNIT, BOTTOM = 128 * FRACUNIT, TOP = 32 * FRACUNIT;
    private static final int BFG_CELLS = 40;

    private final Play play;
    private final Doom doom;
    private final GameState game;
    /** P_BulletSlope's result, shared by every pellet of a shot. */
    private int bulletSlope;

    private final WeaponInfo[] weapons = {
        new WeaponInfo(AM_NOAMMO, S_PUNCHUP, S_PUNCHDOWN, S_PUNCH, S_PUNCH1, S_NULL),
        new WeaponInfo(AM_CLIP, S_PISTOLUP, S_PISTOLDOWN, S_PISTOL, S_PISTOL1, S_PISTOLFLASH),
        new WeaponInfo(AM_SHELL, S_SGUNUP, S_SGUNDOWN, S_SGUN, S_SGUN1, S_SGUNFLASH1),
        new WeaponInfo(AM_CLIP, S_CHAINUP, S_CHAINDOWN, S_CHAIN, S_CHAIN1, S_CHAINFLASH1),
        new WeaponInfo(AM_MISL, S_MISSILEUP, S_MISSILEDOWN, S_MISSILE, S_MISSILE1, S_MISSILEFLASH1),
        new WeaponInfo(AM_CELL, S_PLASMAUP, S_PLASMADOWN, S_PLASMA, S_PLASMA1, S_PLASMAFLASH1),
        new WeaponInfo(AM_CELL, S_BFGUP, S_BFGDOWN, S_BFG, S_BFG1, S_BFGFLASH1),
        new WeaponInfo(AM_NOAMMO, S_SAWUP, S_SAWDOWN, S_SAW, S_SAW1, S_NULL),
        new WeaponInfo(AM_SHELL, S_DSGUNUP, S_DSGUNDOWN, S_DSGUN, S_DSGUN1, S_DSGUNFLASH1),
    };

    Weapons(Play play) {
        this.play = play;
        doom = play.doom;
        game = doom.game;
    }

    WeaponInfo info(int weapon) { return weapons[weapon]; }

    private WeaponInfo ready(Player player) { return weapons[player.readyweapon]; }

    /** P_SetPsprite. */
    private void setState(Player player, int layer, int state) {
        PspDef psp = player.psprites[layer];
        do {
            if (state == S_NULL) {
                psp.state = null;
                return;
            }
            State st = doom.info.states[state];
            psp.state = st;
            psp.tics = st.tics;
            if (st.misc1 != 0) {
                psp.sx = st.misc1 << 16;
                psp.sy = st.misc2 << 16;
            }
            play.act(st.action, player, psp); // may change the layer's state itself
            if (psp.state == null) return;
            state = psp.state.next;
        } while (psp.tics == 0);
    }

    /** P_SetupPsprites. */
    void setup(Player player) {
        for (PspDef psp : player.psprites) psp.state = null;
        player.pendingweapon = player.readyweapon;
        bringUp(player);
    }

    /** P_MovePsprites. */
    void move(Player player) {
        for (int i = 0; i < player.psprites.length; i++) {
            PspDef psp = player.psprites[i];
            if (psp.state != null && psp.tics != -1 && --psp.tics == 0) setState(player, i, psp.state.next);
        }
        player.psprites[PS_FLASH].sx = player.psprites[PS_WEAPON].sx;
        player.psprites[PS_FLASH].sy = player.psprites[PS_WEAPON].sy;
    }

    /** P_BringUpWeapon. */
    private void bringUp(Player player) {
        if (player.pendingweapon == WP_NOCHANGE) player.pendingweapon = player.readyweapon;
        if (player.pendingweapon == WP_CHAINSAW) doom.sound.start(player.mo, Sfx.sfx_sawup);
        int state = weapons[player.pendingweapon].up;
        player.pendingweapon = WP_NOCHANGE;
        player.psprites[PS_WEAPON].sy = BOTTOM;
        setState(player, PS_WEAPON, state);
    }

    /** P_DropWeapon, and any other time the weapon goes down. */
    void drop(Player player) { setState(player, PS_WEAPON, ready(player).down); }

    /** P_CheckAmmo: with too little for a shot, puts the weapon away for the best one that can fire. */
    private boolean checkAmmo(Player player) {
        int ammo = ready(player).ammo;
        int needed = player.readyweapon == WP_BFG ? BFG_CELLS : player.readyweapon == WP_SUPERSHOTGUN ? 2 : 1;
        if (ammo == AM_NOAMMO || player.ammo[ammo] >= needed) return true;
        player.pendingweapon = bestLoaded(player);
        drop(player);
        return false;
    }

    private int bestLoaded(Player player) {
        boolean[] owned = player.weaponowned;
        int[] ammo = player.ammo;
        if (owned[WP_PLASMA] && ammo[AM_CELL] != 0 && game.mode != SHAREWARE) return WP_PLASMA;
        if (owned[WP_SUPERSHOTGUN] && ammo[AM_SHELL] > 2 && game.mode == COMMERCIAL) return WP_SUPERSHOTGUN;
        if (owned[WP_CHAINGUN] && ammo[AM_CLIP] != 0) return WP_CHAINGUN;
        if (owned[WP_SHOTGUN] && ammo[AM_SHELL] != 0) return WP_SHOTGUN;
        if (ammo[AM_CLIP] != 0) return WP_PISTOL;
        if (owned[WP_CHAINSAW]) return WP_CHAINSAW;
        if (owned[WP_MISSILE] && ammo[AM_MISL] != 0) return WP_MISSILE;
        if (owned[WP_BFG] && ammo[AM_CELL] > 40 && game.mode != SHAREWARE) return WP_BFG;
        return WP_FIST;
    }

    /** P_FireWeapon. */
    private void fire(Player player) {
        if (!checkAmmo(player)) return;
        play.mobjs.setState(player.mo, S_PLAY_ATK1);
        setState(player, PS_WEAPON, ready(player).attack);
        play.monsters.noiseAlert(player.mo, player.mo);
    }

    // Weapon states' actions, named after the original A_ functions.

    void weaponReady(Player player, PspDef psp) {
        Mobj mo = player.mo;
        if (mo.state.index == S_PLAY_ATK1 || mo.state.index == S_PLAY_ATK2) play.mobjs.setState(mo, S_PLAY);
        if (player.readyweapon == WP_CHAINSAW && psp.state.index == S_SAW) doom.sound.start(mo, Sfx.sfx_sawidl);
        if (player.pendingweapon != WP_NOCHANGE || player.health == 0) {
            drop(player);
            return;
        }
        if ((player.cmd.buttons & BT_ATTACK) != 0) {
            // The missile launcher and BFG fire once per press.
            if (!player.attackdown || player.readyweapon != WP_MISSILE && player.readyweapon != WP_BFG) {
                player.attackdown = true;
                fire(player);
                return;
            }
        } else {
            player.attackdown = false;
        }
        int angle = 128 * game.leveltime & Fixed.FINEMASK;
        int[] sine = doom.tables.finesine;
        psp.sx = FRACUNIT + mul(player.bob, sine[angle + Fixed.FINEANGLES / 4]);
        psp.sy = TOP + mul(player.bob, sine[angle & Fixed.FINEANGLES / 2 - 1]);
    }

    void reFire(Player player) {
        if ((player.cmd.buttons & BT_ATTACK) != 0 && player.pendingweapon == WP_NOCHANGE && player.health != 0) {
            player.refire++;
            fire(player);
        } else {
            player.refire = 0;
            checkAmmo(player);
        }
    }

    void checkReload(Player player) { checkAmmo(player); }

    void lower(Player player, PspDef psp) {
        psp.sy += SPEED;
        if (psp.sy < BOTTOM) return;
        if (player.playerstate == PST_DEAD) {
            psp.sy = BOTTOM; // stays down
        } else if (player.health == 0) {
            setState(player, PS_WEAPON, S_NULL);
        } else {
            player.readyweapon = player.pendingweapon;
            bringUp(player);
        }
    }

    void raise(Player player, PspDef psp) {
        psp.sy -= SPEED;
        if (psp.sy > TOP) return;
        psp.sy = TOP;
        setState(player, PS_WEAPON, ready(player).ready);
    }

    void gunFlash(Player player) {
        play.mobjs.setState(player.mo, S_PLAY_ATK2);
        flash(player, 0);
    }

    private void flash(Player player, int frame) { setState(player, PS_FLASH, ready(player).flash + frame); }

    private void useAmmo(Player player, int amount) { player.ammo[ready(player).ammo] -= amount; }

    void punch(Player player) {
        int damage = doom.rng.play() % 10 + 1 << 1;
        if (player.powers[PW_STRENGTH] != 0) damage *= 10;
        melee(player.mo, MELEERANGE, damage);
        Mobj hit = play.gunfire.lineTarget;
        if (hit == null) return;
        doom.sound.start(player.mo, Sfx.sfx_punch);
        player.mo.angle = doom.tables.pointToAngle(player.mo.x, player.mo.y, hit.x, hit.y);
    }

    private void melee(Mobj mo, int range, int damage) {
        int angle = mo.angle + (doom.rng.playSub() << 18);
        int slope = play.gunfire.aim(mo, angle, range);
        play.gunfire.shoot(mo, angle, range, slope, damage);
    }

    void saw(Player player) {
        Mobj mo = player.mo;
        int damage = 2 * (doom.rng.play() % 10 + 1);
        melee(mo, MELEERANGE + 1, damage); // one more than a punch, so the puff keeps its spark
        Mobj hit = play.gunfire.lineTarget;
        if (hit == null) {
            doom.sound.start(mo, Sfx.sfx_sawful);
            return;
        }
        doom.sound.start(mo, Sfx.sfx_sawhit);
        // Turn towards the victim, wobbling around it.
        int angle = doom.tables.pointToAngle(mo.x, mo.y, hit.x, hit.y);
        int off = angle - mo.angle;
        if (Integer.compareUnsigned(off, ANG180) > 0) {
            if (off < -ANG90 / 20) mo.angle = angle + ANG90 / 21;
            else mo.angle -= ANG90 / 20;
        } else {
            if (Integer.compareUnsigned(off, ANG90 / 20) > 0) mo.angle = angle - ANG90 / 21;
            else mo.angle += ANG90 / 20;
        }
        mo.flags |= MF_JUSTATTACKED;
    }

    void fireMissile(Player player) {
        useAmmo(player, 1);
        play.mobjs.spawnPlayerMissile(player.mo, Things.MT_ROCKET);
    }

    void fireBfg(Player player) {
        useAmmo(player, BFG_CELLS);
        play.mobjs.spawnPlayerMissile(player.mo, Things.MT_BFG);
    }

    void firePlasma(Player player) {
        useAmmo(player, 1);
        flash(player, doom.rng.play() & 1);
        play.mobjs.spawnPlayerMissile(player.mo, Things.MT_PLASMA);
    }

    /** What every bullet weapon does before its pellets. */
    private void startShot(Player player, int sound, int ammo, int flashFrame) {
        if (sound != 0) doom.sound.start(player.mo, sound);
        play.mobjs.setState(player.mo, S_PLAY_ATK2);
        useAmmo(player, ammo);
        flash(player, flashFrame);
        bulletSlope = play.gunfire.autoAim(player.mo);
    }

    /** P_GunShot: one pellet, straight ahead when {@code accurate}. */
    private void gunShot(Mobj mo, boolean accurate) {
        int damage = 5 * (doom.rng.play() % 3 + 1);
        int angle = mo.angle;
        if (!accurate) angle += doom.rng.playSub() << 18;
        play.gunfire.shoot(mo, angle, MISSILERANGE, bulletSlope, damage);
    }

    void firePistol(Player player) {
        startShot(player, Sfx.sfx_pistol, 1, 0);
        gunShot(player.mo, player.refire == 0);
    }

    void fireShotgun(Player player) {
        startShot(player, Sfx.sfx_shotgn, 1, 0);
        for (int i = 0; i < 7; i++) gunShot(player.mo, false);
    }

    void fireSuperShotgun(Player player) {
        startShot(player, Sfx.sfx_dshtgn, 2, 0);
        for (int i = 0; i < 20; i++) {
            int damage = 5 * (doom.rng.play() % 3 + 1);
            int angle = player.mo.angle + (doom.rng.playSub() << Fixed.ANGLETOFINESHIFT);
            int slope = bulletSlope + (doom.rng.playSub() << 5);
            play.gunfire.shoot(player.mo, angle, MISSILERANGE, slope, damage);
        }
    }

    void fireChaingun(Player player, PspDef psp) {
        doom.sound.start(player.mo, Sfx.sfx_pistol); // even on empty
        if (player.ammo[ready(player).ammo] == 0) return;
        startShot(player, 0, 1, psp.state.index - S_CHAIN1);
        gunShot(player.mo, player.refire == 0);
    }

    /** A_BFGSpray: the ball burst, so 40 rays from the player hurt whatever they find. */
    void bfgSpray(Mobj ball) {
        for (int i = 0; i < 40; i++) {
            play.gunfire.aim(ball.target, ball.angle - ANG90 / 2 + ANG90 / 40 * i, 16 * 64 * FRACUNIT);
            Mobj hit = play.gunfire.lineTarget;
            if (hit == null) continue;
            play.mobjs.spawn(hit.x, hit.y, hit.z + (hit.height >> 2), Things.MT_EXTRABFG);
            int damage = 0;
            for (int j = 0; j < 15; j++) damage += (doom.rng.play() & 7) + 1;
            play.harm.damage(hit, ball.target, ball.target, damage);
        }
    }
}
