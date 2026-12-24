// Derived from Doom: Copyright (C) 1993-1996 Id Software, Inc.; Copyright (C) 2005-2014 Simon Howard.
// Java version: OpenGGF contributors, 2026. GPL-2.0-or-later, see LICENSE.
package willitrun.render;

import willitrun.Doom;
import willitrun.core.Wad;

/** The first half of r_things.c: which picture shows a sprite's frame from each of eight sides. */
final class SpriteFrames {
    private static final int SIDES = 8, MAX_FRAMES = 29;

    private final int first;
    /** By sprite, then {@code frame * 8 + side}: lump number counted from the first sprite, or -1. */
    private final int[][] pictures;
    private final boolean[][] flipped;
    /** By sprite, then frame: false when one picture serves all sides. */
    private final boolean[][] turns;
    /** By picture, in fixed point. */
    final int[] width, left, top;

    SpriteFrames(Doom doom) {
        Wad wad = doom.wad;
        first = wad.num("S_START") + 1;
        int count = wad.num("S_END") - first;
        width = new int[count];
        left = new int[count];
        top = new int[count];
        for (int i = 0; i < count; i++) {
            byte[] lump = wad.lump(first + i);
            if (lump.length < 8) continue;
            width[i] = Wad.i16(lump, 0) << 16;
            left[i] = Wad.i16(lump, 4) << 16;
            top[i] = Wad.i16(lump, 6) << 16;
        }
        int sprites = doom.info.sprites.length;
        pictures = new int[sprites][];
        flipped = new boolean[sprites][];
        turns = new boolean[sprites][];
        for (int i = 0; i < sprites; i++) define(wad, i, doom.info.sprites[i], count);
    }

    /** R_InitSpriteDefs: TROOA2A8 is TROO's frame A seen from side 2 and, mirrored, from side 8. Side 0 is every side. */
    private void define(Wad wad, int sprite, String name, int count) {
        int[] found = new int[MAX_FRAMES * SIDES];
        java.util.Arrays.fill(found, -1);
        boolean[] flip = new boolean[found.length], turn = new boolean[MAX_FRAMES];
        int frames = 0;
        for (int i = 0; i < count; i++) {
            String lump = wad.name(first + i);
            if (!lump.startsWith(name)) continue;
            for (int at = 4; at + 1 < lump.length(); at += 2) {
                int frame = lump.charAt(at) - 'A', side = lump.charAt(at + 1) - '0';
                if (frame < 0 || frame >= MAX_FRAMES || side < 0 || side > SIDES)
                    throw new IllegalArgumentException("Bad sprite name " + lump);
                frames = Math.max(frames, frame + 1);
                turn[frame] = side > 0;
                for (int s = side > 0 ? side - 1 : 0; s < (side > 0 ? side : SIDES); s++) {
                    found[frame * SIDES + s] = i;
                    flip[frame * SIDES + s] = at > 4;
                }
            }
        }
        for (int i = 0; i < frames * SIDES; i++)
            if (found[i] < 0) throw new IllegalArgumentException("Sprite " + name + " lacks a side of frame " + i / SIDES);
        pictures[sprite] = java.util.Arrays.copyOf(found, frames * SIDES);
        flipped[sprite] = flip;
        turns[sprite] = turn;
    }

    /** False for a sprite this WAD does not have; the shareware one lacks many. */
    boolean has(int sprite, int frame) { return frame * SIDES < pictures[sprite].length; }
    boolean turns(int sprite, int frame) { return turns[sprite][frame]; }
    int picture(int sprite, int frame, int side) { return pictures[sprite][frame * SIDES + side]; }
    boolean flipped(int sprite, int frame, int side) { return flipped[sprite][frame * SIDES + side]; }
    int lump(int picture) { return first + picture; }

    /** Loads every picture of a sprite. */
    void prepare(int sprite, Textures textures) {
        for (int picture : pictures[sprite]) textures.patch(first + picture);
    }
}
