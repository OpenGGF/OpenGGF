package com.openggf.graphics;

import com.openggf.graphics.MotionPacket.Binding;
import com.openggf.graphics.SpritePresentation.Layer;
import com.openggf.graphics.SpritePresentation.PatternVersion;
import com.openggf.graphics.SpritePresentation.Subject;
import com.openggf.graphics.SpritePresentation.Tile;

import java.util.Arrays;
import java.util.BitSet;

import static com.openggf.graphics.SpritePresentation.Frame.STYLE_INTS;
import static com.openggf.graphics.SpritePresentation.Frame.TILE_INTS;

/**
 * Growable producer buffers. A published frame only receives trimmed, immutable columns:
 * each column is either a fresh exact-size copy or an equal column this scratch published
 * recently. Published columns are never written again, so sharing them is invisible to
 * frame consumers (rewind already shares equal columns between checkpoints).
 */
final class SpriteFrameScratch {
    private static final long MAX_REFERENCED_RANGE = 1 << 20;
    /** Producers interleave (level sprites, HUD, overlays), so remember a few columns per kind. */
    private static final int RECENT_COLUMNS = 4;

    int[] tiles = new int[256 * TILE_INTS];
    int[] styles = new int[32 * STYLE_INTS];
    Subject[] subjects = new Subject[16];
    int tileCount, styleCount, subjectCount;
    private int[] styleTable = new int[64];
    private final int[] style = new int[STYLE_INTS];
    private int lastStyle = -1;
    private int lastSubject = -1;
    private int lastStylePalette, lastStyleMask, lastStyleWBits, lastStyleHBits, lastStyleABits;
    private int lastStyleRowStart, lastStyleRowEnd, lastStyleSubject, lastStyleFlags;

    private int[] patternTable = new int[128];
    private int[] patternIds = new int[64];
    private long[] patternWords = new long[64 * 4];
    private boolean[] hasVersion = new boolean[64];
    private int patternCount;
    private int firstPatternVersion = Integer.MAX_VALUE;
    private int lastPatternVersion = Integer.MIN_VALUE;
    private final BitSet referenced = new BitSet();
    int[] sortedIds = new int[64];
    int referencedCount;

    private final IntColumns recentTiles = new IntColumns();
    private final IntColumns recentStyles = new IntColumns();
    private final IntColumns recentIds = new IntColumns();
    private final long[][] recentWords = new long[RECENT_COLUMNS][];
    private final Subject[][] recentSubjects = new Subject[RECENT_COLUMNS][];
    private int wordsCursor, subjectsCursor;
    private long[] wordScratch = new long[64 * 4];

    private int[] motionOwner;
    private Binding[] bindings;
    private int bindingCount;

    void clear() {
        Arrays.fill(subjects, 0, subjectCount, null);
        if (styleCount != 0) Arrays.fill(styleTable, 0);
        if (patternCount != 0) Arrays.fill(patternTable, 0);
        referenced.clear();
        if (bindingCount != 0) {
            Arrays.fill(motionOwner, 0, Math.min(tileCount, motionOwner.length), 0);
            Arrays.fill(bindings, 0, bindingCount, null);
            bindingCount = 0;
        }
        tileCount = styleCount = subjectCount = patternCount = referencedCount = 0;
        lastStyle = lastSubject = -1;
        firstPatternVersion = Integer.MAX_VALUE;
        lastPatternVersion = Integer.MIN_VALUE;
    }

    void add(Tile tile, float x, float y) {
        add(tile.layer(), tile.patternId(), tile.palette(), tile.hFlip(), tile.vFlip(), tile.priority(),
                x, y, tile.width(), tile.height(), tile.priorityShader(), tile.occlusionMask(), tile.ghost(),
                tile.ghostAlpha(), tile.rowStart(), tile.rowEnd(), tile.subject(), tile.ghostColour(), tile.pixelOperation());
    }

    void add(Layer layer, int id, int palette, boolean hFlip, boolean vFlip, boolean priority,
             float x, float y, float width, float height, boolean priorityShader, int mask, boolean ghost,
             float alpha, int rowStart, int rowEnd, Subject subject, boolean ghostColour,
             SpriteSatEntry.PixelOperation operation) {
        int styleIdx = resolveStyle(layer, palette, hFlip, vFlip, priority, width, height, priorityShader,
                mask, ghost, alpha, rowStart, rowEnd, subject, ghostColour, operation);
        int row = tileCount++ * TILE_INTS;
        if (row == tiles.length) tiles = Arrays.copyOf(tiles, tiles.length * 2);
        tiles[row] = id;
        tiles[row + 1] = Float.floatToIntBits(x);
        tiles[row + 2] = Float.floatToIntBits(y);
        tiles[row + 3] = styleIdx;
    }

    /** Resolves (or interns) the style row once; multi-tile pieces reuse the returned index across all tiles. */
    int resolveStyle(Layer layer, int palette, boolean hFlip, boolean vFlip, boolean priority,
                     float width, float height, boolean priorityShader, int mask, boolean ghost,
                     float alpha, int rowStart, int rowEnd, Subject subject, boolean ghostColour,
                     SpriteSatEntry.PixelOperation operation) {
        if (lastSubject < 0 || subjects[lastSubject] != subject) lastSubject = subjectIndex(subject);
        // Tile record equality distinguishes signed zero and compares all NaNs as equal.
        int wBits = Float.floatToIntBits(width);
        int hBits = Float.floatToIntBits(height);
        int aBits = Float.floatToIntBits(alpha);
        int flags = layer.ordinal() | (hFlip ? 1 << 4 : 0) | (vFlip ? 1 << 5 : 0)
                | (priority ? 1 << 6 : 0) | (priorityShader ? 1 << 7 : 0)
                | (ghost ? 1 << 8 : 0) | (ghostColour ? 1 << 9 : 0) | operation.ordinal() << 10;
        if (lastStyle >= 0 && lastStyleFlags == flags && lastStylePalette == palette
                && lastStyleMask == mask && lastStyleSubject == lastSubject
                && lastStyleRowStart == rowStart && lastStyleRowEnd == rowEnd
                && lastStyleWBits == wBits && lastStyleHBits == hBits && lastStyleABits == aBits) {
            return lastStyle;
        }
        style[0] = palette;
        style[1] = mask;
        style[2] = wBits;
        style[3] = hBits;
        style[4] = aBits;
        style[5] = rowStart;
        style[6] = rowEnd;
        style[7] = lastSubject;
        style[8] = flags;
        int resolved = findOrAddStyle();
        lastStyle = resolved;
        lastStylePalette = palette;
        lastStyleMask = mask;
        lastStyleWBits = wBits;
        lastStyleHBits = hBits;
        lastStyleABits = aBits;
        lastStyleRowStart = rowStart;
        lastStyleRowEnd = rowEnd;
        lastStyleSubject = lastSubject;
        lastStyleFlags = flags;
        return resolved;
    }

    /** Ensures capacity for {@code extraTiles} additional tiles before a tight multi-tile write loop. */
    void ensureTileCapacity(int extraTiles) {
        int needed = (tileCount + extraTiles) * TILE_INTS;
        if (needed > tiles.length) {
            int next = tiles.length;
            while (next < needed) next *= 2;
            tiles = Arrays.copyOf(tiles, next);
        }
    }

    /** Appends one tile whose style was already resolved and whose backing array already has capacity. */
    void addTileFast(int id, float x, float y, int styleIdx) {
        int row = tileCount++ * TILE_INTS;
        tiles[row] = id;
        tiles[row + 1] = Float.floatToIntBits(x);
        tiles[row + 2] = Float.floatToIntBits(y);
        tiles[row + 3] = styleIdx;
    }

    private int subjectIndex(Subject subject) {
        for (int i = 0; i < subjectCount; i++) if (subjects[i] == subject) return i;
        if (subjectCount == subjects.length) subjects = Arrays.copyOf(subjects, subjectCount * 2);
        subjects[subjectCount] = subject;
        return subjectCount++;
    }

    private boolean sameStyle(int index) {
        int row = index * STYLE_INTS;
        return Arrays.equals(styles, row, row + STYLE_INTS, style, 0, STYLE_INTS);
    }

    private int findOrAddStyle() {
        if (styleCount * 2 >= styleTable.length) {
            styleTable = new int[styleTable.length * 2];
            for (int i = 0; i < styleCount; i++) {
                int slot = styleHash(styles, i * STYLE_INTS) & (styleTable.length - 1);
                while (styleTable[slot] != 0) slot = (slot + 1) & (styleTable.length - 1);
                styleTable[slot] = i + 1;
            }
        }
        int mask = styleTable.length - 1;
        int slot = styleHash(style, 0) & mask;
        for (int entry; (entry = styleTable[slot]) != 0; slot = (slot + 1) & mask) {
            if (sameStyle(entry - 1)) return entry - 1;
        }
        if (styleCount * STYLE_INTS == styles.length) styles = Arrays.copyOf(styles, styles.length * 2);
        System.arraycopy(style, 0, styles, styleCount * STYLE_INTS, STYLE_INTS);
        styleTable[slot] = styleCount + 1;
        return styleCount++;
    }

    private static int styleHash(int[] values, int from) {
        int hash = 1;
        for (int i = from; i < from + STYLE_INTS; i++) hash = 31 * hash + values[i];
        return hash ^ (hash >>> 16);
    }

    void bind(int id, PatternVersion version) {
        if (version == null) hasVersion[patternSlot(id)] = false;
        else bind(id, version.a(), version.b(), version.c(), version.d());
    }

    void bind(int id, long a, long b, long c, long d) {
        int slot = patternSlot(id);
        hasVersion[slot] = true;
        int row = slot * 4;
        patternWords[row] = a;
        patternWords[row + 1] = b;
        patternWords[row + 2] = c;
        patternWords[row + 3] = d;
    }

    private int patternSlot(int id) {
        int slot = findPattern(id);
        if (patternTable[slot] != 0) return patternTable[slot] - 1;
        if (patternCount * 2 >= patternTable.length) {
            patternTable = new int[patternTable.length * 2];
            patternIds = Arrays.copyOf(patternIds, patternCount * 2);
            patternWords = Arrays.copyOf(patternWords, patternCount * 8);
            hasVersion = Arrays.copyOf(hasVersion, patternCount * 2);
            sortedIds = Arrays.copyOf(sortedIds, patternCount * 2);
            for (int i = 0; i < patternCount; i++) patternTable[findPattern(patternIds[i])] = i + 1;
            slot = findPattern(id);
        }
        firstPatternVersion = Math.min(firstPatternVersion, id);
        lastPatternVersion = Math.max(lastPatternVersion, id);
        patternIds[patternCount] = id;
        patternTable[slot] = patternCount + 1;
        return patternCount++;
    }

    private int findPattern(int id) {
        int mask = patternTable.length - 1;
        int hash = id * 0x9E3779B9;
        int slot = (hash ^ (hash >>> 16)) & mask;
        for (int entry; (entry = patternTable[slot]) != 0; slot = (slot + 1) & mask) {
            if (patternIds[entry - 1] == id) break;
        }
        return slot;
    }

    void sortPatterns(boolean referencedOnly) {
        if (patternCount == 0) return;
        int first = firstPatternVersion, last = lastPatternVersion;
        boolean dense = (long) last - first < MAX_REFERENCED_RANGE;
        if (referencedOnly) {
            for (int row = 0; row < tileCount * TILE_INTS; row += TILE_INTS) {
                int id = tiles[row];
                if (id < first || id > last) continue;
                if (dense) referenced.set(id - first);
                else {
                    int entry = patternTable[findPattern(id)];
                    if (entry != 0) referenced.set(entry - 1);
                }
            }
        }
        for (int i = 0; i < patternCount; i++) {
            int id = patternIds[i];
            if (hasVersion[i] && (!referencedOnly || referenced.get(dense ? id - first : i)))
                sortedIds[referencedCount++] = id;
        }
        Arrays.sort(sortedIds, 0, referencedCount);
    }

    long[] freezePatternWords() {
        int length = referencedCount * 4;
        if (wordScratch.length < length) wordScratch = new long[Math.max(length, wordScratch.length * 2)];
        for (int i = 0; i < referencedCount; i++) {
            int from = (patternTable[findPattern(sortedIds[i])] - 1) * 4;
            System.arraycopy(patternWords, from, wordScratch, i * 4, 4);
        }
        for (long[] recent : recentWords) {
            if (recent != null && recent.length == length && Arrays.equals(recent, 0, length, wordScratch, 0, length))
                return recent;
        }
        long[] frozen = Arrays.copyOf(wordScratch, length);
        recentWords[wordsCursor] = frozen;
        wordsCursor = (wordsCursor + 1) % RECENT_COLUMNS;
        return frozen;
    }

    int[] freezeTiles() { return recentTiles.freeze(tiles, tileCount * TILE_INTS); }
    int[] freezeStyles() { return recentStyles.freeze(styles, styleCount * STYLE_INTS); }
    int[] freezePatternIds() { return recentIds.freeze(sortedIds, referencedCount); }

    Subject[] freezeSubjects() {
        // Subjects retain producer identity; equal but distinct subjects are not interchangeable.
        for (Subject[] recent : recentSubjects) {
            if (recent == null || recent.length != subjectCount) continue;
            int i = 0;
            while (i < subjectCount && recent[i] == subjects[i]) i++;
            if (i == subjectCount) return recent;
        }
        Subject[] frozen = Arrays.copyOf(subjects, subjectCount);
        recentSubjects[subjectsCursor] = frozen;
        subjectsCursor = (subjectsCursor + 1) % RECENT_COLUMNS;
        return frozen;
    }

    /** Recently published int columns of one kind; an equal column is shared, never rewritten. */
    private static final class IntColumns {
        private final int[][] recent = new int[RECENT_COLUMNS][];
        private int cursor;

        int[] freeze(int[] source, int length) {
            int last = length - 1;
            int firstVal = source[0];
            int secondVal = length > 1 ? source[1] : 0;
            int lastVal = source[last];
            for (int i = 0; i < RECENT_COLUMNS; i++) {
                int[] column = recent[(cursor + RECENT_COLUMNS - 1 - i) % RECENT_COLUMNS];
                if (column != null && column.length == length
                        && column[0] == firstVal && column[last] == lastVal
                        && (length <= 1 || column[1] == secondVal)
                        && Arrays.equals(column, 0, length, source, 0, length)) {
                    return column;
                }
            }
            int[] frozen = Arrays.copyOf(source, length);
            recent[cursor] = frozen;
            cursor = (cursor + 1) % RECENT_COLUMNS;
            return frozen;
        }
    }

    void bindMotion(Binding binding) {
        if (bindings == null) {
            motionOwner = new int[tiles.length / TILE_INTS];
            bindings = new Binding[16];
        } else if (motionOwner.length < tileCount) {
            motionOwner = Arrays.copyOf(motionOwner, tiles.length / TILE_INTS);
        }
        int index = bindingCount - 1;
        if (index < 0 || bindings[index] != binding) {
            index = 0;
            while (index < bindingCount && bindings[index] != binding) index++;
            if (index == bindingCount) {
                if (bindingCount == bindings.length) bindings = Arrays.copyOf(bindings, bindingCount * 2);
                bindings[bindingCount++] = binding;
            }
        }
        motionOwner[tileCount - 1] = index + 1;
    }

    MotionPacket.TileBindings freezeMotion(SpriteMotionInternalAccess.Collection collection) {
        if (bindingCount == 0) return null;
        return new MotionPacket.TileBindings(Arrays.copyOf(motionOwner, tileCount),
                Arrays.copyOf(bindings, bindingCount), collection.identity);
    }
}
