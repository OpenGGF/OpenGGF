package com.openggf.editor.welcome;

import com.openggf.game.GameModule;
import com.openggf.game.modzone.ModLevelSettings;
import com.openggf.game.modzone.StockModLevelSettingsProvider;
import com.openggf.level.Block;
import com.openggf.level.ChunkDesc;
import com.openggf.level.Level;
import com.openggf.level.MutableLevel;
import com.openggf.level.Palette;
import com.openggf.level.PatternDesc;

import java.util.Arrays;
import java.util.BitSet;
import java.util.HashMap;
import java.util.Map;

/**
 * The background a new level starts with: the one of the act it takes its look from, at the place
 * where that act's scrolling looks for it, repeated over the whole level.
 */
final class ZoneBackground {
    /** What the screen shows of a background plane before it repeats. */
    private static final int PLANE = 512;
    /** The bit of a tile that puts it in front of the player. */
    private static final int PRIORITY = 0x8000;
    /** The sky of a level whose act has no background: Genesis blue, 1, 4, 7. */
    static final int SKY_R = 36, SKY_G = 146, SKY_B = 255;

    private ZoneBackground() { }

    /**
     * Fills the background layer of {@code target} and makes sure that something is seen there.
     *
     * @param act the act {@code target} has its blocks from
     */
    static void copy(GameModule module, ModLevelSettings settings, Level act, MutableLevel target) {
        if (settings.background() == null || !(module.getModLevelSettingsProvider() instanceof StockModLevelSettingsProvider stock)
                || !copy(stock.windowX(settings.background()), act, target)) showSky(target);
    }

    private static boolean copy(int windowX, Level act, MutableLevel target) {
        var from = act.getMap();
        var to = target.getMap();
        if (from == null || from.getLayerCount() < 2 || to.getLayerCount() < 2) return false;
        int empty = Byte.toUnsignedInt(to.getValue(0, 0, 0)), plane = Math.max(1, PLANE / target.getBlockPixelSize());
        int width = Math.min(from.getWidth(), Math.max(1, act.getLayerWidthBlocks(1))), height = Math.min(from.getHeight(), Math.max(1, act.getLayerHeightBlocks(1)));
        int[] blocks = sameBlocks(act, target);
        int first = Math.min(width - 1, windowX / target.getBlockPixelSize()), last = -1, rows = 0;
        boolean[] seen = new boolean[target.getBlockCount()];
        for (int block = 0; block < seen.length; block++) seen[block] = block != empty && drawn(target, block);
        for (int y = 0; y < height; y++) for (int x = 0; x < width; x++) {
            int block = blocks[Math.min(blocks.length - 1, Byte.toUnsignedInt(from.getValue(1, x, y)))];
            if (block < 0 || !seen[block] || first > 0 && (x < first || x >= first + plane)) continue;
            last = Math.max(last, x);
            rows = y + 1;
        }
        if (last < 0) return false;
        // A window on part of the layer repeats itself; anything else repeats after its last picture.
        int span = first > 0 ? plane : (last / plane + 1) * plane;
        for (int y = 0; y < to.getHeight(); y++) for (int x = 0; x < to.getWidth(); x++) {
            int column = first + Math.floorMod(x - first, span);
            int block = column < width ? blocks[Math.min(blocks.length - 1, Byte.toUnsignedInt(from.getValue(1, column, y % rows)))] : -1;
            target.setBlockInMap(1, x, y, block >= 0 && seen[block] ? block : empty);
        }
        keepBehind(act, blocks, target);
        return true;
    }

    /**
     * Some acts let bushes of their background cover the player, where their ground leaves room for it.
     * On the ground of a new level they would only be in the way.
     */
    private static void keepBehind(Level act, int[] blocks, MutableLevel target) {
        var ground = new BitSet();
        var front = act.getMap();
        for (int y = 0; y < front.getHeight(); y++) for (int x = 0; x < front.getWidth(); x++) {
            int block = blocks[Math.min(blocks.length - 1, Byte.toUnsignedInt(front.getValue(0, x, y)))];
            if (block >= 0) addChunks(target.getBlock(block), ground);
        }
        var behind = new BitSet();
        var map = target.getMap();
        for (int y = 0; y < map.getHeight(); y++) for (int x = 0; x < map.getWidth(); x++)
            addChunks(target.getBlock(Byte.toUnsignedInt(map.getValue(1, x, y))), behind);
        behind.andNot(ground);
        behind.stream().filter(chunk -> chunk < target.getChunkCount()).forEach(chunk -> {
            for (int i = 0; i < 4; i++) {
                PatternDesc tile = target.getChunk(chunk).getPatternDesc(i & 1, i >> 1);
                if (tile.getPriority()) target.setPatternDescInChunk(chunk, i & 1, i >> 1, new PatternDesc(tile.get() & ~PRIORITY));
            }
        });
    }

    private static void addChunks(Block block, BitSet chunks) {
        for (int y = 0; y < block.getGridSide(); y++) for (int x = 0; x < block.getGridSide(); x++)
            chunks.set(block.getChunkDesc(x, y).getChunkIndex());
    }

    /** Where nothing is drawn, colour 0 of the third palette line shows. */
    private static void showSky(MutableLevel level) {
        if (level.getPaletteCount() > 2) level.getPalette(2).setColor(0, new Palette.Color((byte) SKY_R, (byte) SKY_G, (byte) SKY_B));
    }

    private static boolean drawn(MutableLevel level, int block) {
        Block look = level.getBlock(block);
        for (int y = 0; y < look.getGridSide(); y++) for (int x = 0; x < look.getGridSide(); x++) {
            int index = look.getChunkDesc(x, y).getChunkIndex();
            if (index >= level.getChunkCount()) continue;
            for (int i = 0; i < 4; i++) {
                int tile = level.getChunk(index).getPatternDesc(i & 1, i >> 1).getPatternIndex();
                if (tile >= level.getPatternCount()) continue;
                for (int p = 0; p < 64; p++) if (level.getPattern(tile).getPixel(p & 7, p >> 3) != 0) return true;
            }
        }
        return false;
    }

    // ------------------------------------------------------------------ the same block in a level made from a library

    /** For each block of {@code source} the block of {@code target} that is made of the same tiles, or -1. */
    private static int[] sameBlocks(Level source, MutableLevel target) {
        var chunks = new HashMap<Look, Integer>();
        for (int i = 0; i < target.getChunkCount(); i++) chunks.putIfAbsent(new Look(target.getChunk(i).saveState()), i);
        Map<Look, Integer> blocks = new HashMap<>();
        for (int i = 0; i < target.getBlockCount(); i++) {
            var look = look(target, i, chunks);
            if (look != null) blocks.putIfAbsent(look, i);
        }
        int[] same = new int[source.getBlockCount()];
        for (int i = 0; i < same.length; i++) same[i] = blocks.getOrDefault(look(source, i, chunks), -1);
        return same;
    }

    /** A block with every cell named by the first of {@code chunks} that looks like it; null when one is not among them. */
    private static Look look(Level level, int block, Map<Look, Integer> chunks) {
        int[] words = level.getBlock(block).saveState();
        for (int cell = 0; cell < words.length; cell++) {
            int index = new ChunkDesc(words[cell]).getChunkIndex();
            Integer chunk = index < level.getChunkCount() ? chunks.get(new Look(level.getChunk(index).saveState())) : null;
            if (chunk == null) return null;
            words[cell] = words[cell] & ~0x3FF | chunk;
        }
        return new Look(words);
    }

    private record Look(int[] words) {
        @Override public int hashCode() { return Arrays.hashCode(words); }
        @Override public boolean equals(Object other) { return other instanceof Look look && Arrays.equals(words, look.words); }
    }
}
