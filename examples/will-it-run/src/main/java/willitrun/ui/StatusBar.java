// Derived from Doom: Copyright (C) 1993-1996 Id Software, Inc.; Copyright (C) 2005-2014 Simon Howard.
// Java version: OpenGGF contributors, 2026. GPL-2.0-or-later, see LICENSE.
package willitrun.ui;

import java.util.Arrays;
import willitrun.Doom;
import willitrun.core.Fixed;
import willitrun.core.Screen;
import willitrun.world.Defs;
import willitrun.world.Player;

/**
 * st_stuff.c and st_lib.c: ammo, health, arms, the marine's face, armour and keys, and the red, gold and green
 * tints. Drawn whole each time; the original's partial updates give the same picture.
 */
final class StatusBar {
    static final int HEIGHT = 32;
    /** Not a number: nothing is drawn. */
    private static final int NO_AMMO = 1994;
    private static final int STRIDE = 8, PAIN_LEVELS = 5, TURN = 3, OUCH = 5, EVIL_GRIN = 6, RAMPAGE = 7,
            GOD = PAIN_LEVELS * STRIDE, DEAD = GOD + 1;
    private static final int MUCH_PAIN = 20;

    private final Doom doom;
    private final int[] tall = new int[10], small = new int[10], grey = new int[6], keys = new int[Defs.NUMCARDS];
    private final int[] faces = new int[DEAD + 1];
    private final int[] keyBoxes = new int[3];
    private final boolean[] oldWeapons = new boolean[Defs.NUMWEAPONS];
    private final int[] weaponAmmo = {Defs.AM_NOAMMO, Defs.AM_CLIP, Defs.AM_SHELL, Defs.AM_CLIP, Defs.AM_MISL,
            Defs.AM_CELL, Defs.AM_CELL, Defs.AM_NOAMMO, Defs.AM_SHELL};
    /** Rows of the four ammo counts: bullets, shells, cells, rockets. */
    private final int[] ammoRows = {5, 11, 23, 17};
    /** The bar without anything on it (st_backing_screen). */
    private final Screen plate = new Screen(320, HEIGHT);
    /** Per weapon number: what was last drawn (-1 nothing, 0 grey, 1 yellow), and whose cells show the bare plate. */
    private final int[] drawnArms = new int[6];
    private final boolean[][] bareArms = new boolean[6][2];
    private boolean refresh;
    private int face, faceCount, priority, attackDelay = -1, oldHealth = -1, random;

    StatusBar(Doom doom) {
        this.doom = doom;
        for (int i = 0; i < 10; i++) {
            tall[i] = doom.wad.num("STTNUM" + i);
            small[i] = doom.wad.num("STYSNUM" + i);
        }
        for (int i = 0; i < grey.length; i++) grey[i] = doom.wad.num("STGNUM" + (i + 2));
        for (int i = 0; i < keys.length; i++) keys[i] = doom.wad.num("STKEYS" + i);
        int n = 0;
        for (int pain = 0; pain < PAIN_LEVELS; pain++) {
            for (int look = 0; look < 3; look++) faces[n++] = doom.wad.num("STFST" + pain + look);
            faces[n++] = doom.wad.num("STFTR" + pain + "0");
            faces[n++] = doom.wad.num("STFTL" + pain + "0");
            faces[n++] = doom.wad.num("STFOUCH" + pain);
            faces[n++] = doom.wad.num("STFEVL" + pain);
            faces[n++] = doom.wad.num("STFKILL" + pain);
        }
        faces[n++] = doom.wad.num("STFGOD0");
        faces[n] = doom.wad.num("STFDEAD0");
    }

    /** ST_Start. The face's timers carry over from the last level, as they always have. */
    void start() {
        face = 0;
        oldHealth = -1;
        System.arraycopy(doom.game.console().weaponowned, 0, oldWeapons, 0, oldWeapons.length);
        Arrays.fill(keyBoxes, -1);
        Arrays.fill(drawnArms, -1);
        for (boolean[] bare : bareArms) Arrays.fill(bare, false);
    }

    /** The next picture redraws the whole bar, as after opening the map or putting a help page away. */
    void refresh() { refresh = true; }

    /** ST_Ticker. */
    void ticker() {
        random = doom.rng.misc();
        Player p = doom.game.console();
        for (int i = 0; i < 3; i++) keyBoxes[i] = p.cards[i + 3] ? i + 3 : p.cards[i] ? i : -1;
        updateFace(p);
        oldHealth = p.health;
    }

    /** The PLAYPAL page for the player's pain, pickups and radiation suit (ST_doPaletteStuff). */
    int palette() {
        Player p = doom.game.console();
        int red = p.damagecount;
        // Berserk's red fades slowly.
        if (p.powers[Defs.PW_STRENGTH] != 0) red = Math.max(red, 12 - (p.powers[Defs.PW_STRENGTH] >> 6));
        if (red != 0) return 1 + Math.min((red + 7) >> 3, 7);
        if (p.bonuscount != 0) return 9 + Math.min((p.bonuscount + 7) >> 3, 3);
        int suit = p.powers[Defs.PW_IRONFEET];
        return suit > 4 * 32 || (suit & 8) != 0 ? 13 : 0;
    }

    void draw(Screen to) {
        Player p = doom.game.console();
        int x = to.left(), y = to.height - HEIGHT;
        if (x > 0) {
            String flat = doom.game.mode == Defs.COMMERCIAL ? "GRNROCK" : "FLOOR7_2";
            doom.video.tile(to, 0, y, x, HEIGHT, flat);
            doom.video.tile(to, x + 320, y, to.width - x - 320, HEIGHT, flat);
        }
        picture(plate, 0, 0, "STBAR");
        copyPlate(to, 0, 0, 320, HEIGHT);
        int kind = weaponAmmo[p.readyweapon];
        number(to, x + 44, y + 3, tall, kind == Defs.AM_NOAMMO ? NO_AMMO : p.ammo[kind], 3);
        for (int i = 0; i < Defs.NUMAMMO; i++) {
            number(to, x + 288, y + ammoRows[i], small, p.ammo[i], 3);
            number(to, x + 314, y + ammoRows[i], small, p.maxammo[i], 3);
        }
        picture(to, x + 90, y + 3, "STTPRCNT");
        number(to, x + 90, y + 3, tall, p.health, 3);
        picture(to, x + 221, y + 3, "STTPRCNT");
        number(to, x + 221, y + 3, tall, p.armorpoints, 3);
        picture(to, x + 104, y, "STARMS");
        for (int i = 0; i < 6; i++) drawArm(to, i, p.weaponowned[i + 1] ? 1 : 0);
        refresh = false;
        doom.video.patch(to, x + 143, y, faces[face]);
        for (int i = 0; i < 3; i++)
            if (keyBoxes[i] >= 0) doom.video.patch(to, x + 239, y + 3 + 10 * i, keys[keyBoxes[i]]);
    }

    /**
     * STlib_updateMultIcon for a weapon number. The original wipes the old number with the plate, not with the ARMS
     * panel that lies on it, so a cell drawn a second time keeps the plate's pixels until the next level.
     */
    private void drawArm(Screen to, int i, int owned) {
        if (drawnArms[i] != -1 && (refresh || drawnArms[i] != owned)) bareArms[i][drawnArms[i]] = true;
        drawnArms[i] = owned;
        int x = 111 + i % 3 * 12, y = 4 + i / 3 * 10;
        for (int icon = 0; icon < 2; icon++) {
            int lump = icon == 0 ? grey[i] : small[i + 2];
            if (bareArms[i][icon]) copyPlate(to, x - doom.video.patchLeft(lump), y - doom.video.patchTop(lump),
                    doom.video.patchWidth(lump), doom.video.patchHeight(lump));
        }
        doom.video.patch(to, to.left() + x, to.height - HEIGHT + y, owned == 1 ? small[i + 2] : grey[i]);
    }

    private void copyPlate(Screen to, int x, int y, int width, int height) {
        for (int row = y; row < y + height; row++)
            System.arraycopy(plate.pixels, row * 320 + x, to.pixels, (to.height - HEIGHT + row) * to.width + to.left() + x, width);
    }

    private void picture(Screen to, int x, int y, String name) { doom.video.patch(to, x, y, doom.wad.num(name)); }

    /** STlib_drawNum: right-aligned at {@code x}, at most {@code digits} digits. */
    private void number(Screen to, int x, int y, int[] font, int value, int digits) {
        if (value == NO_AMMO) return;
        boolean negative = value < 0;
        if (negative) value = -Math.max(value, digits == 2 ? -9 : -99);
        int width = doom.video.patchWidth(font[0]);
        if (value == 0) doom.video.patch(to, x - width, y, font[0]);
        for (; value != 0 && digits > 0; digits--, value /= 10) {
            x -= width;
            doom.video.patch(to, x, y, font[value % 10]);
        }
        if (negative && doom.wad.check("STTMINUS") >= 0) picture(to, x - 8, y, "STTMINUS");
    }

    /** ST_calcPainOffset. */
    private int pain(Player p) { return STRIDE * ((100 - Math.min(p.health, 100)) * PAIN_LEVELS / 101); }

    private void look(int face, int tics) {
        this.face = face;
        faceCount = tics;
    }

    /** ST_updateFaceWidget: dead beats evil grin, then turned head, then straight ahead. */
    private void updateFace(Player p) {
        if (priority < 10 && p.health == 0) {
            priority = 9;
            look(DEAD, 1);
        }
        if (priority < 9 && p.bonuscount != 0) {
            boolean grin = false;
            for (int i = 0; i < oldWeapons.length; i++) {
                if (oldWeapons[i] == p.weaponowned[i]) continue;
                grin = true;
                oldWeapons[i] = p.weaponowned[i];
            }
            if (grin) {
                priority = 8;
                look(pain(p) + EVIL_GRIN, 2 * Defs.TICRATE);
            }
        }
        // The ouch face wants health to have risen by 20 while hurt: the original's slip, kept.
        boolean ouch = p.health - oldHealth > MUCH_PAIN;
        if (priority < 8 && p.damagecount != 0 && p.attacker != null && p.attacker != p.mo) {
            priority = 7;
            look(pain(p) + (ouch ? OUCH : towardsAttacker(p)), Defs.TICRATE);
        }
        if (priority < 7 && p.damagecount != 0) {
            priority = ouch ? 7 : 6;
            look(pain(p) + (ouch ? OUCH : RAMPAGE), Defs.TICRATE);
        }
        if (priority < 6) {
            if (!p.attackdown) attackDelay = -1;
            else if (attackDelay == -1) attackDelay = 2 * Defs.TICRATE;
            else if (--attackDelay == 0) {
                priority = 5;
                look(pain(p) + RAMPAGE, 1);
                attackDelay = 1;
            }
        }
        if (priority < 5 && ((p.cheats & Defs.CF_GODMODE) != 0 || p.powers[Defs.PW_INVULNERABILITY] != 0)) {
            priority = 4;
            look(GOD, 1);
        }
        if (faceCount == 0) {
            priority = 0;
            look(pain(p) + random % 3, Defs.TICRATE / 2);
        }
        faceCount--;
    }

    private int towardsAttacker(Player p) {
        int to = doom.tables.pointToAngle(p.mo.x, p.mo.y, p.attacker.x, p.attacker.y);
        boolean ahead = Integer.compareUnsigned(to, p.mo.angle) > 0;
        int difference = ahead ? to - p.mo.angle : p.mo.angle - to;
        int half = Integer.compareUnsigned(difference, Fixed.ANG180);
        boolean right = ahead ? half > 0 : half <= 0;
        if (Integer.compareUnsigned(difference, Fixed.ANG45) < 0) return RAMPAGE;
        return right ? TURN : TURN + 1;
    }
}
