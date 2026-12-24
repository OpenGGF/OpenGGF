// Derived from Doom: Copyright (C) 1993-1996 Id Software, Inc.; Copyright (C) 2005-2014 Simon Howard.
// Java version: OpenGGF contributors, 2026. GPL-2.0-or-later, see LICENSE.
package willitrun.world;

public final class Player {
    public final int index;
    public Mobj mo;
    /** Defs.PST_LIVE, PST_DEAD or PST_REBORN. */
    public int playerstate;
    public final TicCmd cmd = new TicCmd();
    public int viewz, viewheight, deltaviewheight, bob;
    /** viewz a tic ago, for drawing between tics only. */
    public int prevViewz;
    public int health, armorpoints, armortype;
    public final int[] powers = new int[Defs.NUMPOWERS];
    public final boolean[] cards = new boolean[Defs.NUMCARDS];
    public boolean backpack;
    public final int[] frags = new int[Defs.MAXPLAYERS];
    public int readyweapon, pendingweapon;
    public final boolean[] weaponowned = new boolean[Defs.NUMWEAPONS];
    public final int[] ammo = new int[Defs.NUMAMMO];
    public final int[] maxammo = new int[Defs.NUMAMMO];
    public boolean attackdown, usedown;
    public int cheats, refire, killcount, itemcount, secretcount;
    /** HUD message for this tic, or null. The HUD clears it once read. */
    public String message;
    public int damagecount, bonuscount;
    public Mobj attacker;
    public int extralight, fixedcolormap, colormap;
    public final PspDef[] psprites = {new PspDef(), new PspDef()};
    public boolean didsecret;

    public Player(int index) { this.index = index; }
}
