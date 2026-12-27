package com.openggf.editor.commands;

import com.openggf.editor.EditorCommand;
import com.openggf.level.MutableLevel;
import com.openggf.level.Pattern;
import com.openggf.level.SolidTile;

import java.util.Map;
import java.util.TreeMap;

/**
 * Replaces 8x8 tiles, collision shapes, chunks, blocks and map cells in one step. It keeps every
 * value it replaces, so undo and redo restore the level exactly.
 */
public final class EditGroundCommand implements EditorCommand {
    /** One block of the map. */
    public record Cell(int layer, int x, int y) implements Comparable<Cell> {
        @Override public int compareTo(Cell other) {
            int order = Integer.compare(layer, other.layer);
            if (order == 0) order = Integer.compare(y, other.y);
            return order == 0 ? Integer.compare(x, other.x) : order;
        }
    }

    /** Pictures as 64 palette indices, chunks and blocks as their saved states, all by their index in the level. */
    public record Change(Map<Integer, byte[]> pictures, Map<Integer, SolidTile> shapes, Map<Integer, int[]> chunks,
                         Map<Integer, int[]> blocks, Map<Cell, Integer> cells) {
        public boolean isEmpty() { return pictures.isEmpty() && shapes.isEmpty() && chunks.isEmpty() && blocks.isEmpty() && cells.isEmpty(); }
    }

    private final MutableLevel level;
    private final Change before, after;

    public EditGroundCommand(MutableLevel level, Change change) {
        this.level = level;
        after = change;
        before = new Change(new TreeMap<>(), new TreeMap<>(), new TreeMap<>(), new TreeMap<>(), new TreeMap<>());
        for (int index : change.pictures().keySet()) {
            byte[] pixels = new byte[Pattern.PATTERN_SIZE_IN_MEM];
            level.getPattern(index).copyInto(pixels, 0);
            before.pictures().put(index, pixels);
        }
        for (int index : change.shapes().keySet()) before.shapes().put(index, level.getSolidTile(index));
        for (int index : change.chunks().keySet()) before.chunks().put(index, level.getChunk(index).saveState());
        for (int index : change.blocks().keySet()) before.blocks().put(index, level.getBlock(index).saveState());
        for (Cell cell : change.cells().keySet()) before.cells().put(cell, Byte.toUnsignedInt(level.getMap().getValue(cell.layer(), cell.x(), cell.y())));
    }

    @Override public void apply() { install(after); }
    @Override public void undo() { install(before); }

    private void install(Change change) {
        change.pictures().forEach((index, pixels) -> {
            Pattern pattern = new Pattern();
            for (int i = 0; i < pixels.length; i++) pattern.setPixel(i % Pattern.PATTERN_WIDTH, i / Pattern.PATTERN_WIDTH, pixels[i]);
            level.setPattern(index, pattern);
        });
        change.shapes().forEach(level::setSolidTile);
        change.chunks().forEach(level::restoreChunkState);
        change.blocks().forEach(level::restoreBlockState);
        change.cells().forEach((cell, block) -> level.setBlockInMap(cell.layer(), cell.x(), cell.y(), block));
        level.markModifiedSinceLastSave();
    }
}
