// Derived from Doom: Copyright (C) 1993-1996 Id Software, Inc.; Copyright (C) 2005-2014 Simon Howard.
// Java version: OpenGGF contributors, 2026. GPL-2.0-or-later, see LICENSE.
package willitrun.map;

import java.util.Arrays;
import willitrun.Doom;
import willitrun.api.Materials;

/** P_InitPicAnims and the animation part of P_UpdateSpecials: cycling flats and wall textures. */
final class Animations {
    /** First and last frame of each cycle; every picture between them in the WAD belongs to it. */
    private static final String FLATS = "NUKAGE1 NUKAGE3 FWATER1 FWATER4 SWATER1 SWATER4 LAVA1 LAVA4 BLOOD1 BLOOD3 "
            + "RROCK05 RROCK08 SLIME01 SLIME04 SLIME05 SLIME08 SLIME09 SLIME12";
    private static final String TEXTURES = "BLODGR1 BLODGR4 SLADRIP1 SLADRIP3 BLODRIP1 BLODRIP4 FIREWALA FIREWALL "
            + "GSTFONT1 GSTFONT3 FIRELAV3 FIRELAVA FIREMAG1 FIREMAG3 FIREBLU1 FIREBLU2 ROCKRED1 ROCKRED3 BFALL1 BFALL4 "
            + "SFALL1 SFALL4 WFALL1 WFALL4 DBRAIN1 DBRAIN4";
    private static final int TICS_PER_FRAME = 8;

    private final Materials materials;
    /** First and last numbers in pairs. */
    private final int[] flats, textures;

    Animations(Doom doom) {
        materials = doom.materials;
        flats = ranges(doom, FLATS.split(" "), true);
        textures = ranges(doom, TEXTURES.split(" "), false);
    }

    private int[] ranges(Doom doom, String[] names, boolean flat) {
        int[] found = new int[names.length];
        int n = 0;
        for (int i = 0; i < names.length; i += 2) {
            // Each game has only some of them.
            if (flat ? doom.wad.check(names[i]) < 0 : materials.checkTexture(names[i]) < 0) continue;
            int first = flat ? materials.flat(names[i]) : materials.texture(names[i]);
            int last = flat ? materials.flat(names[i + 1]) : materials.texture(names[i + 1]);
            if (last <= first) throw new IllegalArgumentException("Bad animation from " + names[i] + " to " + names[i + 1]);
            found[n++] = first;
            found[n++] = last;
        }
        return Arrays.copyOf(found, n);
    }

    void update(int leveltime) {
        cycle(flats, materials.flatTranslation(), leveltime);
        cycle(textures, materials.textureTranslation(), leveltime);
    }

    private static void cycle(int[] ranges, int[] translation, int leveltime) {
        for (int r = 0; r < ranges.length; r += 2) {
            int first = ranges[r], count = ranges[r + 1] - first + 1;
            for (int i = first; i < first + count; i++) translation[i] = first + (leveltime / TICS_PER_FRAME + i) % count;
        }
    }
}
