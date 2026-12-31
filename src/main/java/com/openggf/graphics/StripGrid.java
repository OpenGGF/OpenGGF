package com.openggf.graphics;

import java.util.Arrays;

/**
 * One renderer's last grid of two-pixel strips. Only geometry is retained.
 * Each submission still owns its buffer, shader state and live texture bindings.
 */
public final class StripGrid {
    private final PatternAtlas.Entry[] entries = new PatternAtlas.Entry[0x800];
    private final int[] used = new int[entries.length];
    private int usedCount;
    private int[] words;
    private float[] geometry;
    private int count = -1;
    private int columns, origin, height, base, bank, mask;

    /**
     * Append to a fresh page-zero batch, or leave it untouched for the ordinary
     * strip path. In screen order, consecutive rows sample successive quarters
     * of the tile. The palette offset applies to every cell.
     */
    public boolean append(GraphicsManager graphics, int[] cells, int rowWidth, int x,
                          int patternBase, int paletteOffset) {
        if (rowWidth <= 0 || cells.length == 0 || cells.length % rowWidth != 0) return false;
        var renderer = graphics.stripGridRenderer(cells.length);
        if (renderer == null) return false;
        var atlas = graphics.getPatternAtlas();
        int displayHeight = renderer.batchHeight();
        int occlusion = graphics.getCurrentSpriteTileOcclusionPaletteMask();
        if (count >= 0 && columns == rowWidth && origin == x && height == displayHeight && base == patternBase
                && bank == paletteOffset && mask == occlusion
                && Arrays.equals(words, cells) && resident(atlas)) {
            renderer.restoreStripGrid(geometry, count);
            return true;
        }

        // Validate the complete grid before emitting anything. A missing tile or
        // page boundary needs the normal path's skip / flush / restart behaviour.
        count = -1;
        while (usedCount > 0) entries[used[--usedCount]] = null;
        for (int word : cells) {
            int index = word & 0x7ff;
            if (entries[index] != null) continue;
            var entry = atlas.getEntry(patternBase + index);
            if (entry == null || entry.atlasIndex() != 0) return false;
            used[usedCount++] = index;
            entries[index] = entry;
        }
        for (int i = 0; i < cells.length; i++) {
            int word = cells[i];
            // Packed tile word PCCVHIII IIIIIIII, as in PatternDesc.updateFields.
            int palette = ((word >>> 13) & 3) + paletteOffset;
            int row = i / rowWidth;
            renderer.appendAdmittedStripPattern(entries[word & 0x7ff], palette,
                    (word & 0x800) != 0, (word & 0x1000) != 0, (word & 0x8000) != 0,
                    x + (i % rowWidth) * 8, row * 2, row & 3);
        }
        columns = rowWidth;
        origin = x;
        height = displayHeight;
        base = patternBase;
        bank = paletteOffset;
        mask = occlusion;
        if (words == null || words.length != cells.length) {
            words = new int[cells.length];
            geometry = new float[cells.length * InstancedPatternRenderer.FLOATS_PER_INSTANCE];
        }
        renderer.copyStripGrid(geometry);
        System.arraycopy(cells, 0, words, 0, cells.length);
        count = cells.length;
        return true;
    }

    private boolean resident(PatternAtlas atlas) {
        for (int i = 0; i < usedCount; i++) {
            int index = used[i];
            if (atlas.getEntry(base + index) != entries[index]) return false;
        }
        return true;
    }
}
