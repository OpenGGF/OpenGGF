// Java version: OpenGGF contributors, 2026. GPL-2.0-or-later, see LICENSE.
package willitrun.skin;

import willitrun.info.Sfx;

/** Which Sonic sound effect stands in for each of Doom's. */
final class Effects {
    private static final int SILENT = 0;
    private final int[][] ids = new int[Sfx.NUMSFX][];

    Effects() {
        // Doom's sounds, then the ids in Sonic 1, Sonic 2 and Sonic 3 & Knuckles.
        set(0xBE, 0xBE, 0x3C, Sfx.sfx_pistol); // curling up
        set(0xC8, 0xDC, 0x43, Sfx.sfx_shotgn, Sfx.sfx_dshtgn); // fire shield dash
        set(0xB1, 0xB1, 0x45, Sfx.sfx_chgun); // lightning shield jump
        set(0xAD, 0xAD, 0x44, Sfx.sfx_plasma); // bubble shield bounce
        set(0xCA, 0xDF, 0x9F, Sfx.sfx_bfg); // turning super
        set(0xBC, 0xBC, 0xB6, Sfx.sfx_rlaunc);
        set(0xB0, 0xE0, 0xAB, Sfx.sfx_sawup, Sfx.sfx_sawful, Sfx.sfx_sawhit); // spin dash
        set(0xC4, 0xC4, 0xB4, Sfx.sfx_rxplod, Sfx.sfx_barexp, Sfx.sfx_slop, Sfx.sfx_cybdth, Sfx.sfx_spidth, Sfx.sfx_bosdth);
        set(0xAE, 0xAE, 0x4D, Sfx.sfx_firsht, Sfx.sfx_bospit, Sfx.sfx_boscub, Sfx.sfx_skeatk, Sfx.sfx_manatk);
        set(0xC1, 0xC1, 0x4E, Sfx.sfx_firxpl);
        set(0xC7, 0xC7, 0x88, Sfx.sfx_pstart);
        set(0xCD, 0xCD, 0x5B, Sfx.sfx_pstop);
        set(0xB7, 0xB7, 0x6F, Sfx.sfx_stnmov);
        set(0xBB, 0xBB, 0x8F, Sfx.sfx_doropn, Sfx.sfx_bdopn);
        set(0xBB, 0xE8, 0x91, Sfx.sfx_dorcls, Sfx.sfx_bdcls);
        set(0xA1, 0xA1, 0x63, Sfx.sfx_swtchn, Sfx.sfx_swtchx); // lamppost
        set(0xC6, 0xC6, 0xB9, Sfx.sfx_plpain); // rings lost
        set(0xA3, 0xA3, 0x35, Sfx.sfx_pldeth, Sfx.sfx_pdiehi);
        set(0xA7, 0xD7, 0x4C, Sfx.sfx_oof, Sfx.sfx_noway);
        set(0xAC, 0xAC, 0x6E, Sfx.sfx_popain, Sfx.sfx_dmpain, Sfx.sfx_vipain, Sfx.sfx_mnpain, Sfx.sfx_pepain, Sfx.sfx_bospn, Sfx.sfx_keenpn);
        set(0xC1, 0xC1, 0x3D, Sfx.sfx_podth1, Sfx.sfx_podth2, Sfx.sfx_podth3, Sfx.sfx_bgdth1, Sfx.sfx_bgdth2, Sfx.sfx_sgtdth,
                Sfx.sfx_cacdth, Sfx.sfx_skldth, Sfx.sfx_brsdth, Sfx.sfx_bspdth, Sfx.sfx_vildth, Sfx.sfx_kntdth, Sfx.sfx_pedth,
                Sfx.sfx_skedth, Sfx.sfx_mandth, Sfx.sfx_ssdth, Sfx.sfx_keendt);
        set(0xB5, 0xB5, 0x33, Sfx.sfx_itemup); // ring
        set(0xAF, 0xAF, 0x3E, Sfx.sfx_wpnup); // shield
        set(0xC3, 0xC3, 0xB3, Sfx.sfx_getpow); // giant ring
        set(0xBC, 0xEC, 0x73, Sfx.sfx_telept);
        // A badnik has no voice, but the player must hear that one has woken up.
        set(0xC2, 0xA8, 0x9D, Sfx.sfx_posit1, Sfx.sfx_posit2, Sfx.sfx_posit3, Sfx.sfx_bgsit1, Sfx.sfx_bgsit2, Sfx.sfx_sgtsit, Sfx.sfx_cacsit,
                Sfx.sfx_bspsit, Sfx.sfx_kntsit, Sfx.sfx_vilsit, Sfx.sfx_mansit, Sfx.sfx_pesit, Sfx.sfx_sssit, Sfx.sfx_skesit);
        set(0xC2, 0xEE, 0x50, Sfx.sfx_brssit, Sfx.sfx_cybsit, Sfx.sfx_spisit, Sfx.sfx_bossit);
        set(0xCB, 0xBD, 0x49, Sfx.sfx_punch, Sfx.sfx_claw, Sfx.sfx_sgtatk, Sfx.sfx_skepch);
        set(0xC0, 0xAB, 0x60, Sfx.sfx_sklatk, Sfx.sfx_skeswg);
        set(0xBD, 0xBD, 0x5D, Sfx.sfx_hoof, Sfx.sfx_metal);
        set(0xB3, 0xC8, 0x4F, Sfx.sfx_flame, Sfx.sfx_flamst, Sfx.sfx_vilatk);
    }

    private void set(int s1, int s2, int s3k, int... sounds) { for (int sfx : sounds) ids[sfx] = new int[] {s1, s2, s3k}; }

    /** 0 for a sound this look leaves out, such as a monster's idle growl. */
    int id(int sfx, String game) {
        int[] row = ids[sfx];
        return row == null ? SILENT : row[game.equals("s1") ? 0 : game.equals("s2") ? 1 : 2];
    }
}
