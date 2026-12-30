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
    private int columns, origin, height, base, lowBank, highBank, mask;

    /**
     * Append to a fresh page-zero batch, or leave it untouched for the ordinary
     * strip path. In screen order, consecutive rows sample successive quarters
     * of the tile. Bank offsets select the palette for each priority.
     */
    public boolean append(GraphicsManager graphics, int[] cells, int rowWidth, int x,
                          int patternBase, int lowPaletteOffset, int highPaletteOffset) {
        if (rowWidth <= 0 || cells.length == 0 || cells.length % rowWidth != 0) return false;
        var renderer = graphics.stripGridRenderer(cells.length);
        if (renderer == null) return false;
        var atlas = graphics.getPatternAtlas();
        int displayHeight = renderer.batchHeight();
        int occlusion = graphics.getCurrentSpriteTileOcclusionPaletteMask();
        if (count >= 0 && columns == rowWidth && origin == x && height == displayHeight && base == patternBase
                && lowBank == lowPaletteOffset && highBank == highPaletteOffset && mask == occlusion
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
            if (index == 0 || entries[index] != null) continue;
            var entry = atlas.getEntry(patternBase + index);
            if (entry == null || entry.atlasIndex() != 0) return false;
            used[usedCount++] = index;
            entries[index] = entry;
        }
        int emitted = 0;
        for (int i = 0; i < cells.length; i++) {
            int word = cells[i];
            // Packed tile word PCCVHIII IIIIIIII, as in PatternDesc.updateFields.
            int index = word & 0x7ff;
            if (index == 0) continue;
            boolean priority = (word & 0x8000) != 0;
            int palette = ((word >>> 13) & 3) + (priority ? highPaletteOffset : lowPaletteOffset);
            int row = i / rowWidth;
            renderer.appendAdmittedStripPattern(entries[index], palette,
                    (word & 0x800) != 0, (word & 0x1000) != 0, priority, x + (i % rowWidth) * 8,
                    row * 2, row & 3);
            emitted++;
        }
        columns = rowWidth;
        origin = x;
        height = displayHeight;
        base = patternBase;
        lowBank = lowPaletteOffset;
        highBank = highPaletteOffset;
        mask = occlusion;
        // Size for all cells, including blanks that can acquire a tile on the next picture.
        if (words == null || words.length != cells.length) {
            words = new int[cells.length];
            geometry = new float[cells.length * InstancedPatternRenderer.FLOATS_PER_INSTANCE];
        }
        renderer.copyStripGrid(geometry);
        System.arraycopy(cells, 0, words, 0, cells.length);
        count = emitted;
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
