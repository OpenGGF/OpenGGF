// Derived from Doom: Copyright (C) 1993-1996 Id Software, Inc.; Copyright (C) 2005-2014 Simon Howard.
// Java version: OpenGGF contributors, 2026. GPL-2.0-or-later, see LICENSE.
package willitrun.play;

import static willitrun.core.Fixed.FRACUNIT;
import static willitrun.info.Sprites.*;
import static willitrun.world.Defs.*;

import willitrun.Doom;
import willitrun.info.Sfx;
import willitrun.world.GameState;
import willitrun.world.Mobj;
import willitrun.world.Player;

/** The giving half of p_inter.c: what happens when a player touches an item. */
final class Items {
    private static final int BONUSADD = 6, MAXHEALTH = 100, MOST = 200;

    private final Play play;
    private final Doom doom;
    private final GameState game;
    private final int[] clipAmmo = {10, 4, 20, 1};
    private final int[] maxAmmo = {200, 50, 300, 50};

    Items(Play play) {
        this.play = play;
        doom = play.doom;
        game = doom.game;
    }

    /** G_PlayerReborn: a new life keeps only the scores. */
    void reborn(Player player) {
        player.mo = null;
        player.cmd.set(new willitrun.world.TicCmd());
        player.viewz = player.prevViewz = player.viewheight = player.deltaviewheight = player.bob = 0;
        player.armorpoints = player.armortype = 0;
        java.util.Arrays.fill(player.powers, 0);
        java.util.Arrays.fill(player.cards, false);
        java.util.Arrays.fill(player.weaponowned, false);
        java.util.Arrays.fill(player.ammo, 0);
        System.arraycopy(maxAmmo, 0, player.maxammo, 0, NUMAMMO);
        player.backpack = player.didsecret = false;
        player.cheats = player.refire = player.damagecount = player.bonuscount = 0;
        player.message = null;
        player.attacker = null;
        player.extralight = player.fixedcolormap = player.colormap = 0;
        for (willitrun.world.PspDef layer : player.psprites) {
            layer.state = null;
            layer.tics = layer.sx = layer.sy = 0;
        }

        player.usedown = player.attackdown = true; // a key still held down does nothing at first
        player.playerstate = PST_LIVE;
        player.health = 100;
        player.readyweapon = player.pendingweapon = WP_PISTOL;
        player.weaponowned[WP_FIST] = player.weaponowned[WP_PISTOL] = true;
        player.ammo[AM_CLIP] = 50;
    }

    /** P_GiveAmmo: {@code clips} loads, or half of one for 0. False when the player is full. */
    private boolean giveAmmo(Player player, int ammo, int clips) {
        if (ammo == AM_NOAMMO || player.ammo[ammo] == player.maxammo[ammo]) return false;
        int count = clips != 0 ? clips * clipAmmo[ammo] : clipAmmo[ammo] / 2;
        if (game.skill == 0 || game.skill == 4) count <<= 1; // the easiest and the hardest
        int before = player.ammo[ammo];
        player.ammo[ammo] = Math.min(before + count, player.maxammo[ammo]);
        if (before != 0) return true; // the player chose this weapon

        int ready = player.readyweapon;
        boolean weak = ready == WP_FIST || ready == WP_PISTOL;
        switch (ammo) {
            case AM_CLIP -> {
                if (ready == WP_FIST) player.pendingweapon = player.weaponowned[WP_CHAINGUN] ? WP_CHAINGUN : WP_PISTOL;
            }
            case AM_SHELL -> { if (weak && player.weaponowned[WP_SHOTGUN]) player.pendingweapon = WP_SHOTGUN; }
            case AM_CELL -> { if (weak && player.weaponowned[WP_PLASMA]) player.pendingweapon = WP_PLASMA; }
            default -> {
                if (ready == WP_FIST && player.weaponowned[WP_MISSILE]) player.pendingweapon = WP_MISSILE;
            }
        }
        return true;
    }

    /** P_GiveWeapon. */
    private boolean giveWeapon(Player player, int weapon, boolean dropped) {
        int ammo = play.weapons.info(weapon).ammo();
        boolean owned = player.weaponowned[weapon];
        if (game.netgame && game.deathmatch != 2 && !dropped) { // stays there for the other players
            if (owned) return false;
            player.bonuscount += BONUSADD;
            player.weaponowned[weapon] = true;
            giveAmmo(player, ammo, game.deathmatch != 0 ? 5 : 2);
            player.pendingweapon = weapon;
            if (player == game.console()) doom.sound.start((Mobj) null, Sfx.sfx_wpnup);
            return false;
        }
        boolean gaveAmmo = giveAmmo(player, ammo, dropped ? 1 : 2);
        if (!owned) {
            player.weaponowned[weapon] = true;
            player.pendingweapon = weapon;
        }
        return !owned || gaveAmmo;
    }

    /** P_GiveBody. */
    private boolean giveBody(Player player, int health) {
        if (player.health >= MAXHEALTH) return false;
        setHealth(player, Math.min(player.health + health, MAXHEALTH));
        return true;
    }

    private void setHealth(Player player, int health) { player.health = player.mo.health = health; }

    /** P_GiveArmor: 1 is green, 2 is blue. */
    private boolean giveArmor(Player player, int type) {
        if (player.armorpoints >= type * 100) return false;
        player.armortype = type;
        player.armorpoints = type * 100;
        return true;
    }

    /** P_GiveCard. False in a network game, where keys stay for everyone. */
    private boolean giveCard(Player player, int card, String message) {
        if (!player.cards[card]) {
            player.message = message;
            player.bonuscount = BONUSADD;
            player.cards[card] = true;
        }
        return !game.netgame;
    }

    /** P_GivePower. */
    private boolean givePower(Player player, int power) {
        switch (power) {
            case PW_INVULNERABILITY -> player.powers[power] = INVULNTICS;
            case PW_INVISIBILITY -> {
                player.powers[power] = INVISTICS;
                player.mo.flags |= MF_SHADOW;
            }
            case PW_INFRARED -> player.powers[power] = INFRATICS;
            case PW_IRONFEET -> player.powers[power] = IRONTICS;
            case PW_STRENGTH -> {
                giveBody(player, 100);
                player.powers[power] = 1;
            }
            default -> {
                if (player.powers[power] != 0) return false;
                player.powers[power] = 1;
            }
        }
        return true;
    }

    /** P_TouchSpecialThing: the sprite tells what it is. */
    void touch(Mobj item, Mobj toucher) {
        int above = item.z - toucher.z;
        if (above > toucher.height || above < -8 * FRACUNIT || toucher.health <= 0) return;
        Player player = toucher.player;
        boolean dropped = (item.flags & MF_DROPPED) != 0;
        int sound = Sfx.sfx_itemup;
        String message;
        switch (item.sprite) {
            case SPR_ARM1 -> {
                if (!giveArmor(player, 1)) return;
                message = "Picked up the armor.";
            }
            case SPR_ARM2 -> {
                if (!giveArmor(player, 2)) return;
                message = "Picked up the MegaArmor!";
            }
            case SPR_BON1 -> {
                setHealth(player, Math.min(player.health + 1, MOST));
                message = "Picked up a health bonus.";
            }
            case SPR_BON2 -> {
                player.armorpoints = Math.min(player.armorpoints + 1, MOST);
                if (player.armortype == 0) player.armortype = 1;
                message = "Picked up an armor bonus.";
            }
            case SPR_SOUL -> {
                setHealth(player, Math.min(player.health + 100, MOST));
                message = "Supercharge!";
                sound = Sfx.sfx_getpow;
            }
            case SPR_MEGA -> {
                if (game.mode != COMMERCIAL) return;
                setHealth(player, 200);
                giveArmor(player, 2);
                message = "MegaSphere!";
                sound = Sfx.sfx_getpow;
            }
            case SPR_BKEY, SPR_YKEY, SPR_RKEY, SPR_BSKU, SPR_YSKU, SPR_RSKU -> {
                if (!touchCard(player, item.sprite)) return;
                message = player.message;
            }
            case SPR_STIM -> {
                if (!giveBody(player, 10)) return;
                message = "Picked up a stimpack.";
            }
            case SPR_MEDI -> {
                if (!giveBody(player, 25)) return;
                // Tested after healing, so the urgent message never shows. The original does the same.
                message = player.health < 25 ? "Picked up a medikit that you REALLY need!" : "Picked up a medikit.";
            }
            case SPR_PINV -> {
                givePower(player, PW_INVULNERABILITY);
                message = "Invulnerability!";
                sound = Sfx.sfx_getpow;
            }
            case SPR_PSTR -> {
                givePower(player, PW_STRENGTH);
                message = "Berserk!";
                if (player.readyweapon != WP_FIST) player.pendingweapon = WP_FIST;
                sound = Sfx.sfx_getpow;
            }
            case SPR_PINS -> {
                givePower(player, PW_INVISIBILITY);
                message = "Partial Invisibility";
                sound = Sfx.sfx_getpow;
            }
            case SPR_SUIT -> {
                givePower(player, PW_IRONFEET);
                message = "Radiation Shielding Suit";
                sound = Sfx.sfx_getpow;
            }
            case SPR_PMAP -> {
                if (!givePower(player, PW_ALLMAP)) return;
                message = "Computer Area Map";
                sound = Sfx.sfx_getpow;
            }
            case SPR_PVIS -> {
                givePower(player, PW_INFRARED);
                message = "Light Amplification Visor";
                sound = Sfx.sfx_getpow;
            }
            case SPR_CLIP -> {
                if (!giveAmmo(player, AM_CLIP, dropped ? 0 : 1)) return;
                message = "Picked up a clip.";
            }
            case SPR_AMMO -> {
                if (!giveAmmo(player, AM_CLIP, 5)) return;
                message = "Picked up a box of bullets.";
            }
            case SPR_ROCK -> {
                if (!giveAmmo(player, AM_MISL, 1)) return;
                message = "Picked up a rocket.";
            }
            case SPR_BROK -> {
                if (!giveAmmo(player, AM_MISL, 5)) return;
                message = "Picked up a box of rockets.";
            }
            case SPR_CELL -> {
                if (!giveAmmo(player, AM_CELL, 1)) return;
                message = "Picked up an energy cell.";
            }
            case SPR_CELP -> {
                if (!giveAmmo(player, AM_CELL, 5)) return;
                message = "Picked up an energy cell pack.";
            }
            case SPR_SHEL -> {
                if (!giveAmmo(player, AM_SHELL, 1)) return;
                message = "Picked up 4 shotgun shells.";
            }
            case SPR_SBOX -> {
                if (!giveAmmo(player, AM_SHELL, 5)) return;
                message = "Picked up a box of shotgun shells.";
            }
            case SPR_BPAK -> {
                if (!player.backpack) for (int i = 0; i < NUMAMMO; i++) player.maxammo[i] *= 2;
                player.backpack = true;
                for (int i = 0; i < NUMAMMO; i++) giveAmmo(player, i, 1);
                message = "Picked up a backpack full of ammo!";
            }
            case SPR_BFUG -> {
                if (!giveWeapon(player, WP_BFG, false)) return;
                message = "You got the BFG9000!  Oh, yes.";
                sound = Sfx.sfx_wpnup;
            }
            case SPR_MGUN -> {
                if (!giveWeapon(player, WP_CHAINGUN, dropped)) return;
                message = "You got the chaingun!";
                sound = Sfx.sfx_wpnup;
            }
            case SPR_CSAW -> {
                if (!giveWeapon(player, WP_CHAINSAW, false)) return;
                message = "A chainsaw!  Find some meat!";
                sound = Sfx.sfx_wpnup;
            }
            case SPR_LAUN -> {
                if (!giveWeapon(player, WP_MISSILE, false)) return;
                message = "You got the rocket launcher!";
                sound = Sfx.sfx_wpnup;
            }
            case SPR_PLAS -> {
                if (!giveWeapon(player, WP_PLASMA, false)) return;
                message = "You got the plasma gun!";
                sound = Sfx.sfx_wpnup;
            }
            case SPR_SHOT -> {
                if (!giveWeapon(player, WP_SHOTGUN, dropped)) return;
                message = "You got the shotgun!";
                sound = Sfx.sfx_wpnup;
            }
            case SPR_SGN2 -> {
                if (!giveWeapon(player, WP_SUPERSHOTGUN, dropped)) return;
                message = "You got the super shotgun!";
                sound = Sfx.sfx_wpnup;
            }
            default -> throw new IllegalStateException("Unknown item, sprite " + doom.info.sprites[item.sprite]);
        }
        player.message = message;
        if ((item.flags & MF_COUNTITEM) != 0) player.itemcount++;
        play.mobjs.remove(item);
        player.bonuscount += BONUSADD;
        if (player == game.console()) doom.sound.start((Mobj) null, sound);
    }

    private boolean touchCard(Player player, int sprite) {
        return switch (sprite) {
            case SPR_BKEY -> giveCard(player, IT_BLUECARD, "Picked up a blue keycard.");
            case SPR_YKEY -> giveCard(player, IT_YELLOWCARD, "Picked up a yellow keycard.");
            case SPR_RKEY -> giveCard(player, IT_REDCARD, "Picked up a red keycard.");
            case SPR_BSKU -> giveCard(player, IT_BLUESKULL, "Picked up a blue skull key.");
            case SPR_YSKU -> giveCard(player, IT_YELLOWSKULL, "Picked up a yellow skull key.");
            default -> giveCard(player, IT_REDSKULL, "Picked up a red skull key.");
        };
    }
}
