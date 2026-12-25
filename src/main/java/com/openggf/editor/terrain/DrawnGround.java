package com.openggf.editor.terrain;

import com.openggf.level.MutableLevel;

import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;

/**
 * Where the brush drew in a level and what it put there, for as long as the level is open. A cell that
 * was changed since then is the creator's own again: the brush only knows what is still as it left it.
 */
final class DrawnGround {
    /** Ground whose steps become slopes, ground whose steps stay ledges, and what grows beside them. */
    enum Kind { GENTLE, SQUARE, EXTRA }
    record Mark(Kind kind, int word) { }

    private final Map<Integer, Mark> marks = new HashMap<>();
    /** Blocks and chunks the brush made, to use again once nothing shows them. */
    private final Map<Integer, int[]> blocks = new HashMap<>(), chunks = new HashMap<>();

    /** What was drawn in a cell, or null when nothing was or {@code word}, which is there now, is something else. */
    Mark at(int cell, int word) {
        Mark mark = marks.get(cell);
        return mark != null && mark.word == word ? mark : null;
    }

    Mark at(int cell) { return marks.get(cell); }

    void set(int cell, Mark mark) { if (mark == null) marks.remove(cell); else marks.put(cell, mark); }

    void made(Map<Integer, int[]> newBlocks, Map<Integer, int[]> newChunks) { blocks.putAll(newBlocks); chunks.putAll(newChunks); }

    boolean madeBlock(MutableLevel level, int index) { return blocks.containsKey(index) && Arrays.equals(blocks.get(index), level.getBlock(index).saveState()); }
    boolean madeChunk(MutableLevel level, int index) { return chunks.containsKey(index) && Arrays.equals(chunks.get(index), level.getChunk(index).saveState()); }
}
