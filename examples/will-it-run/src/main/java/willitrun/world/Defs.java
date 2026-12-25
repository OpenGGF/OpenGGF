// Derived from Doom: Copyright (C) 1993-1996 Id Software, Inc.; Copyright (C) 2005-2014 Simon Howard.
// Java version: OpenGGF contributors, 2026. GPL-2.0-or-later, see LICENSE.
package willitrun.world;

/** Constants shared by every part, with the original names. */
public final class Defs {
    private Defs() { }

    public static final int TICRATE = 35, MAXPLAYERS = 4;
    // mobj flags
    public static final int MF_SPECIAL = 1, MF_SOLID = 2, MF_SHOOTABLE = 4, MF_NOSECTOR = 8, MF_NOBLOCKMAP = 16,
            MF_AMBUSH = 32, MF_JUSTHIT = 64, MF_JUSTATTACKED = 128, MF_SPAWNCEILING = 256, MF_NOGRAVITY = 512,
            MF_DROPOFF = 0x400, MF_PICKUP = 0x800, MF_NOCLIP = 0x1000, MF_SLIDE = 0x2000, MF_FLOAT = 0x4000,
            MF_TELEPORT = 0x8000, MF_MISSILE = 0x10000, MF_DROPPED = 0x20000, MF_SHADOW = 0x40000,
            MF_NOBLOOD = 0x80000, MF_CORPSE = 0x100000, MF_INFLOAT = 0x200000, MF_COUNTKILL = 0x400000,
            MF_COUNTITEM = 0x800000, MF_SKULLFLY = 0x1000000, MF_NOTDMATCH = 0x2000000,
            MF_TRANSLATION = 0xc000000, MF_TRANSSHIFT = 26;
    // line flags
    public static final int ML_BLOCKING = 1, ML_BLOCKMONSTERS = 2, ML_TWOSIDED = 4, ML_DONTPEGTOP = 8,
            ML_DONTPEGBOTTOM = 16, ML_SECRET = 32, ML_SOUNDBLOCK = 64, ML_DONTDRAW = 128, ML_MAPPED = 256;
    public static final int ST_HORIZONTAL = 0, ST_VERTICAL = 1, ST_POSITIVE = 2, ST_NEGATIVE = 3;
    public static final int BOXTOP = 0, BOXBOTTOM = 1, BOXLEFT = 2, BOXRIGHT = 3;
    // thing options
    public static final int MTF_EASY = 1, MTF_NORMAL = 2, MTF_HARD = 4, MTF_AMBUSH = 8;
    public static final int IT_BLUECARD = 0, IT_YELLOWCARD = 1, IT_REDCARD = 2, IT_BLUESKULL = 3, IT_YELLOWSKULL = 4,
            IT_REDSKULL = 5, NUMCARDS = 6;
    public static final int WP_FIST = 0, WP_PISTOL = 1, WP_SHOTGUN = 2, WP_CHAINGUN = 3, WP_MISSILE = 4,
            WP_PLASMA = 5, WP_BFG = 6, WP_CHAINSAW = 7, WP_SUPERSHOTGUN = 8, NUMWEAPONS = 9, WP_NOCHANGE = 10;
    public static final int AM_CLIP = 0, AM_SHELL = 1, AM_CELL = 2, AM_MISL = 3, NUMAMMO = 4, AM_NOAMMO = 5;
    public static final int PW_INVULNERABILITY = 0, PW_STRENGTH = 1, PW_INVISIBILITY = 2, PW_IRONFEET = 3,
            PW_ALLMAP = 4, PW_INFRARED = 5, NUMPOWERS = 6;
    public static final int INVULNTICS = 30 * TICRATE, INVISTICS = 60 * TICRATE, INFRATICS = 120 * TICRATE,
            IRONTICS = 60 * TICRATE;
    public static final int CF_NOCLIP = 1, CF_GODMODE = 2, CF_NOMOMENTUM = 4;
    public static final int PST_LIVE = 0, PST_DEAD = 1, PST_REBORN = 2;
    public static final int PS_WEAPON = 0, PS_FLASH = 1;
    public static final int VIEWHEIGHT = 41 << 16;
    // ticcmd buttons
    public static final int BT_ATTACK = 1, BT_USE = 2, BT_CHANGE = 4, BT_WEAPONMASK = 8 + 16 + 32, BT_WEAPONSHIFT = 3,
            BT_SPECIAL = 128, BT_SPECIALMASK = 3, BTS_PAUSE = 1, BTS_SAVEGAME = 2, BTS_SAVEMASK = 4 + 8 + 16,
            BTS_SAVESHIFT = 2;
    // game mode, from the IWAD's contents
    public static final int SHAREWARE = 0, REGISTERED = 1, COMMERCIAL = 2, RETAIL = 3;
    // gamestate
    public static final int GS_LEVEL = 0, GS_INTERMISSION = 1, GS_FINALE = 2, GS_DEMOSCREEN = 3;
}
