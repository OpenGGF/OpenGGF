package com.openggf.game.sonic3k.events;

import com.openggf.game.mutation.LevelMutationSurface;
import com.openggf.game.mutation.MutationEffects;
import com.openggf.level.Level;

import java.util.Arrays;

/** The 128×128 table edits shared by Knuckles' Angel Island and the ending. */
public final class Aiz1Sky {
    private static final int SKY = 0x4B;

    private Aiz1Sky() {}

    /**
     * Adjust_AIZ1Chunks2 and sub_4FAD8 (sonic3k.asm:104508-104563).
     * Each $80-byte definition holds eight rows of eight descriptor words.
     * Preserve the gaps between the sky and the flipped tree edges.
     */
    public static MutationEffects apply(Level level, LevelMutationSurface surface) {
        for (int offset : new int[]{0x4C70, 0x4CF0, 0x4D70, 0x52F0, 0x4980, 0x4D80}) {
            int block = offset / 0x80;
            int first = (offset % 0x80) / 2;
            int[] words = level.getBlock(block).saveState();
            Arrays.fill(words, first, first + 8, SKY);
            surface.restoreBlockState(block, words);
        }

        // $3420
        int[] left = level.getBlock(0x68).saveState();
        Arrays.fill(left, 16, 24, SKY);
        left[24] = 0x402;
        Arrays.fill(left, 25, 31, SKY);
        left[31] = 2;
        surface.restoreBlockState(0x68, left);

        // $3FA0
        int[] right = level.getBlock(0x7F).saveState();
        Arrays.fill(right, 16, 24, SKY);
        right[26] = 0xC;
        right[27] = 0x406;
        right[28] = right[29] = SKY;
        right[31] = 0x40A;
        surface.restoreBlockState(0x7F, right);

        // $5820
        int[] edge = level.getBlock(0xB0).saveState();
        edge[16] = 0x40B;
        Arrays.fill(edge, 17, 23, SKY);
        edge[26] = 0xC;
        edge[27] = 0x406;
        edge[28] = edge[29] = SKY;
        surface.restoreBlockState(0xB0, edge);
        return MutationEffects.redrawAllTilemaps();
    }
}
