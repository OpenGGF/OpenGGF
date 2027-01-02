package com.openggf.graphics;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Mode-5 SAT evaluation before mapping pieces expand into tiles. Admission follows
 * SAT order, independent of the sprite/background priority bit. The optional S3K
 * Render_Sprites rewrite changes whole-word $07C0 entries to X=1 and their successor
 * to X=0; native budgets and ordinary X=0 masking apply even without that rewrite.
 * Presentation may disable the line budgets while retaining table capacity and masks.
 *
 * <p>Hardware rules: Genesis Plus GX, vdp_render.c, parse_satb_m5/render_obj_m5,
 * revision 49c584764893b0505ac7f768a754f97330fa4392. Offscreen, transparent and masked
 * entries consume declared width. Reaching (not only exceeding) the pixel budget
 * arms X=0 masking on the next line; count overflow alone does not. An overflowing
 * piece retains its leftmost screen columns, including when horizontally flipped.
 * Evaluation is frame-local, with no state retained across render/rewind calls.</p>
 *
 * <p>Gameplay ghosts are presentation-only: native entries retain their table, line
 * and pixel budgets when ghosts are interleaved. Ghosts are clipped by the mask at
 * their submission position, but never arm one or become a native marker/companion.
 * Partners beyond the game's own roster follow the same rule, so a large team cannot push
 * the level's objects out of the table ({@link SpriteSatEntry#outsideNativeTable()}).</p>
 */
public final class SpriteSatMaskPostProcessor {
    private static final int MASK_TILE_WORD = 0x7C0;
    private static final boolean VERIFY_FAST_PATH = Boolean.getBoolean("openggf.sat.verifyFastPath");
    private static final ThreadLocal<Scratch> SCRATCH = ThreadLocal.withInitial(Scratch::new);

    private SpriteSatMaskPostProcessor() { }

    /** Logical raster, not the physical window size or a trace's native camera width. */
    public record Raster(int x, int y, int width, int height, int hardwareWidth) {
        public Raster(int x, int y, int width, int height) {
            this(x, y, width, height, width == 256 ? 256 : 320);
        }
        public Raster {
            if ((hardwareWidth != 256 && hardwareWidth != 320)
                    || width < hardwareWidth || (width & 7) != 0 || height <= 0) {
                throw new IllegalArgumentException("SAT raster needs a tile-aligned width >= 256 and positive height");
            }
        }

        public static Raster h40(int x, int y, int height) { return new Raster(x, y, 320, height); }
        public static Raster h32(int x, int y, int height) { return new Raster(x, y, 256, height); }

        /**
         * Wider gameplay is a presentation extension with fixed H40 hardware capacity.
         * Side pieces compete for the same 20/320/80 budget; masks span the full logical
         * raster, whose coordinates do not wrap at nine bits. This is not a native-wide
         * parity claim. H32 consumers pass their fixed inner 256px raster.
         */
        public static Raster extended(int x, int y, int width, int height) {
            return new Raster(x, y, width, height);
        }

        int lineSprites() { return hardwareWidth / 16; }
        int tableSprites() { return hardwareWidth / 4; }
    }

    /** Exact presentation span over an aligned native SAT capacity. */
    public static final class LogicalViewport {
        private final Raster alignedRaster;
        private final int logicalWidth;

        private LogicalViewport(Raster alignedRaster, int logicalWidth) {
            this.alignedRaster = alignedRaster;
            this.logicalWidth = logicalWidth;
        }

        /** Wider presentation retains H40 admission without rounding its right edge. */
        public static LogicalViewport h40(int x, int y, int width, int height) {
            if (width < 320) throw new IllegalArgumentException("Logical H40 viewport needs width >= 320");
            return new LogicalViewport(Raster.h40(x, y, height), width);
        }

        static LogicalViewport fromAligned(Raster raster) {
            return new LogicalViewport(raster, raster.width());
        }

        int x() { return alignedRaster.x(); }
        int y() { return alignedRaster.y(); }
        int width() { return logicalWidth; }
        int height() { return alignedRaster.height(); }
        int hardwareWidth() { return alignedRaster.hardwareWidth(); }
        int lineSprites() { return alignedRaster.lineSprites(); }
        int tableSprites() { return alignedRaster.tableSprites(); }
    }

    /** Fresh, retainable native H40 result. The flag controls only the ROM marker rewrite. */
    public static List<SpriteSatEntry> process(List<SpriteSatEntry> entries, boolean spriteMaskEnabled) {
        return process(entries, spriteMaskEnabled, Raster.h40(0, 0, 224));
    }

    public static List<SpriteSatEntry> process(List<SpriteSatEntry> entries, boolean spriteMaskEnabled, Raster raster) {
        return new ArrayList<>(processReusable(entries, spriteMaskEnabled, raster));
    }

    /** Thread-owned synchronous result, invalidated by the next call on this thread. */
    static List<SpriteSatEntry> processReusable(List<SpriteSatEntry> entries, boolean spriteMaskEnabled) {
        return processReusable(entries, spriteMaskEnabled, Raster.h40(0, 0, 224));
    }

    static List<SpriteSatEntry> processReusable(List<SpriteSatEntry> entries, boolean spriteMaskEnabled, Raster raster) {
        return processLogicalReusable(entries, spriteMaskEnabled,
                entries == null || entries.isEmpty() ? null : LogicalViewport.fromAligned(raster));
    }

    /** Thread-owned result; whole admitted source columns precede destination viewport clipping. */
    static List<SpriteSatEntry> processLogicalReusable(List<SpriteSatEntry> entries, boolean spriteMaskEnabled,
                                                       LogicalViewport raster) {
        return processLogicalReusable(entries, spriteMaskEnabled, raster, true);
    }

    /** Presentation may relax sprite budgets; explicit masks remain native. */
    static List<SpriteSatEntry> processLogicalReusable(List<SpriteSatEntry> entries, boolean spriteMaskEnabled,
                                                       LogicalViewport raster, boolean scanlineLimits) {
        Scratch scratch = SCRATCH.get();
        scratch.processed.clear();
        if (entries == null || entries.isEmpty()) return scratch.processed;
        if (tryFastPath(entries, spriteMaskEnabled, raster, scanlineLimits, scratch)) {
            if (VERIFY_FAST_PATH) {
                List<SpriteSatEntry> fastResult = new ArrayList<>(scratch.processed);
                Scratch verifyScratch = new Scratch();
                List<SpriteSatEntry> exactResult = processLogicalExact(
                        entries, spriteMaskEnabled, raster, scanlineLimits, verifyScratch);
                if (!fastResult.equals(exactResult)) {
                    throw new AssertionError("SAT fast path diverged from exact path: fast="
                            + fastResult.size() + " exact=" + exactResult.size());
                }
            }
            return scratch.processed;
        }
        return processLogicalExact(entries, spriteMaskEnabled, raster, scanlineLimits, scratch);
    }

    /** Package-private exact scanline path, exposed for differential fast-path verification. */
    static List<SpriteSatEntry> processLogicalExact(List<SpriteSatEntry> entries, boolean spriteMaskEnabled,
                                                    LogicalViewport raster, boolean scanlineLimits) {
        Scratch scratch = SCRATCH.get();
        scratch.processed.clear();
        if (entries == null || entries.isEmpty()) return scratch.processed;
        return processLogicalExact(entries, spriteMaskEnabled, raster, scanlineLimits, scratch);
    }

    /**
     * Proven zero-mask, zero-overflow fast path. Partitions raster lines into 8-pixel bands
     * and checks an upper bound on every band's native sprite count and tile width. When no
     * mask marker+companion exists, no admitted covering native entry has {@code rawX == 0},
     * and (with limits active) every 8-pixel band stays strictly below the pixel cap and within
     * the sprite-count cap, every admitted visible entry retains all its source columns on every
     * covered scanline — proving output is identical to {@link #processLogicalExact}.
     */
    static boolean tryFastPath(List<SpriteSatEntry> entries, boolean spriteMaskEnabled,
                               LogicalViewport raster, boolean scanlineLimits, Scratch scratch) {
        int size = entries.size();
        int height = raster.height();
        int rasterX = raster.x();
        int rasterY = raster.y();
        int rasterWidth = raster.width();
        int rasterRight = rasterX + rasterWidth;
        int rasterBottom = rasterY + height;
        int hardwareWidthTiles = raster.hardwareWidth() >>> 3;
        int lineSprites = raster.lineSprites();
        int tableSprites = raster.tableSprites();
        int[] bandSprites = null;
        int[] bandTiles = null;
        if (scanlineLimits) {
            int bandCount = (height + 7) >>> 3;
            scratch.resetBands(bandCount);
            bandSprites = scratch.bandSprites;
            bandTiles = scratch.bandTiles;
        }
        int nativeEntries = 0;
        boolean tableCapped = false;
        for (int i = 0; i < size; i++) {
            SpriteSatEntry entry = entries.get(i);
            SpritePiece piece = entry.piece();
            boolean ghost = entry.outsideNativeTable();
            if (spriteMaskEnabled && !ghost && isMaskMarkerPiece(piece) && hasFollowingNonGhost(entries, i)) {
                return false;
            }
            if (ghost) continue;
            if (scanlineLimits && nativeEntries >= tableSprites) {
                tableCapped = true;
                continue;
            }
            nativeEntries++;
            int from = clampRow((long) piece.y() - rasterY, height);
            int to = Math.max(from, clampRow((long) piece.endYExclusive() - rasterY, height));
            if (to <= from) continue;
            int biasedX = piece.x() - rasterX + 128;
            int rawX = rasterWidth <= 320 ? biasedX & 0x1FF : biasedX;
            if (rawX == 0) return false;
            if (scanlineLimits) {
                int widthTiles = piece.widthTiles();
                if (widthTiles >= hardwareWidthTiles) return false;
                int firstBand = from >>> 3;
                int lastBand = (to - 1) >>> 3;
                for (int b = firstBand; b <= lastBand; b++) {
                    if (++bandSprites[b] > lineSprites || (bandTiles[b] += widthTiles) >= hardwareWidthTiles) {
                        return false;
                    }
                }
            }
        }
        ArrayList<SpriteSatEntry> output = scratch.processed;
        if (!tableCapped) {
            for (int i = 0; i < size; i++) {
                emitFastVisible(entries.get(i), rasterX, rasterY, rasterRight, rasterBottom, output);
            }
        } else {
            int emittedNative = 0;
            for (int i = 0; i < size; i++) {
                SpriteSatEntry entry = entries.get(i);
                if (entry.outsideNativeTable() || emittedNative++ < tableSprites) {
                    emitFastVisible(entry, rasterX, rasterY, rasterRight, rasterBottom, output);
                }
            }
        }
        return true;
    }

    /** Test helper: reports whether the fast-path proof accepts the given table. */
    static boolean acceptsFastPathForTest(List<SpriteSatEntry> entries, boolean spriteMaskEnabled,
                                          LogicalViewport raster, boolean scanlineLimits) {
        if (entries == null || entries.isEmpty()) return true;
        Scratch scratch = SCRATCH.get();
        scratch.processed.clear();
        return tryFastPath(entries, spriteMaskEnabled, raster, scanlineLimits, scratch);
    }

    private static void emitFastVisible(SpriteSatEntry entry, int rasterX, int rasterY, int rasterRight,
                                        int rasterBottom, ArrayList<SpriteSatEntry> output) {
        SpritePiece piece = entry.piece();
        if (piece.endXExclusive() <= rasterX || piece.x() >= rasterRight) return;
        int widthTiles = piece.widthTiles();
        int colCountTiles = piece.colCountTiles();
        if (widthTiles <= 0 || colCountTiles <= 0) return;
        int naturalTop = Math.max(piece.y(), entry.visibleTopY());
        int naturalBottom = Math.min(piece.endYExclusive(), entry.visibleBottomY());
        int top = Math.max(naturalTop, rasterY);
        int bottom = Math.min(naturalBottom, rasterBottom);
        if (top >= bottom) return;
        boolean wholeLines = top == naturalTop && bottom == naturalBottom;
        if (entry.replayFragments() != null) {
            int visibleTop = wholeLines ? entry.visibleTopY() : top;
            int visibleBottom = wholeLines ? entry.visibleBottomY() : bottom;
            appendReplayFragments(entry, piece.startColTile(), colCountTiles, visibleTop, visibleBottom, output);
        } else if (wholeLines) {
            output.add(entry);
        } else {
            output.add(entry.withVisibleScanlines(top, bottom));
        }
    }

    static boolean isMaskMarkerPiece(SpritePiece piece) {
        return piece.rawTileWordLow11() == MASK_TILE_WORD && !piece.hFlip() && !piece.vFlip()
                && !piece.piecePriority() && (piece.paletteIndex() & 3) == 0;
    }

    private static boolean hasFollowingNonGhost(List<SpriteSatEntry> entries, int index) {
        for (int next = index + 1, size = entries.size(); next < size; next++) {
            if (!entries.get(next).outsideNativeTable()) return true;
        }
        return false;
    }

    private static List<SpriteSatEntry> processLogicalExact(List<SpriteSatEntry> entries, boolean spriteMaskEnabled,
                                                            LogicalViewport raster, boolean scanlineLimits,
                                                            Scratch scratch) {
        int size = entries.size();
        scratch.reset(size);
        int firstMarker = -1;
        for (int i = 0; i < size; i++) {
            int companion = spriteMaskEnabled ? maskCompanion(entries, i) : -1;
            if (companion >= 0) {
                scratch.control[i] = true;
                scratch.control[companion] = true;
                scratch.xOverride[i] = 1;
                scratch.xOverride[companion] = 0;
                if (firstMarker < 0) firstMarker = i;
            }
        }
        // Existing front-shell producers describe native entries preceding the mask,
        // although the object can submit them later. Place them before evaluation too:
        // they must compete for the same budgets as every other entry.
        int ordered = 0;
        for (int i = 0; i < size; i++) {
            if (i == firstMarker) {
                for (int j = i + 1; j < size; j++) {
                    if (entries.get(j).piece().maskReplayRole() == SpriteMaskReplayRole.PRE_MASK_FRONT && !scratch.control[j]) {
                        scratch.order[ordered++] = j;
                    }
                }
            }
            if (firstMarker >= 0 && i > firstMarker
                    && entries.get(i).piece().maskReplayRole() == SpriteMaskReplayRole.PRE_MASK_FRONT && !scratch.control[i]) continue;
            scratch.order[ordered++] = i;
        }
        int total = 0;
        int nativeEntries = 0;
        int tableSprites = raster.tableSprites();
        for (int slot = 0; slot < ordered; slot++) {
            int index = scratch.order[slot];
            if (!scanlineLimits || entries.get(index).outsideNativeTable() || nativeEntries++ < tableSprites) {
                scratch.order[total++] = index;
            }
        }
        // Hoist admitted geometry into slot-ordered primitive arrays, then bucket every
        // admitted slot by the raster rows it covers. Each row visits only its covering
        // entries, in slot order, instead of testing every admitted entry on every line.
        int height = raster.height();
        int rasterX = raster.x();
        int rasterY = raster.y();
        int rasterRight = raster.x() + raster.width();
        int rasterWidth = raster.width();
        int hardwareWidth = raster.hardwareWidth();
        int lineSprites = raster.lineSprites();
        scratch.resetRows(height);
        int[] rowOffsets = scratch.rowOffsets;
        int firstRow = height;
        int endRow = 0;
        int cells = 0;
        for (int slot = 0; slot < total; slot++) {
            int index = scratch.order[slot];
            SpriteSatEntry entry = entries.get(index);
            SpritePiece piece = entry.piece();
            scratch.width[slot] = piece.widthTiles();
            scratch.ghost[slot] = entry.outsideNativeTable();
            scratch.inside[slot] = piece.endXExclusive() > rasterX && piece.x() < rasterRight;
            int rawX = scratch.xOverride[index];
            if (rawX < 0) {
                int biasedX = piece.x() - rasterX + 128;
                // Expanded raster coordinates exceed the native nine-bit SAT field.
                rawX = rasterWidth <= 320 ? biasedX & 0x1FF : biasedX;
            }
            scratch.rawX[slot] = rawX;
            int from = clampRow((long) piece.y() - rasterY, height);
            int to = Math.max(from, clampRow((long) piece.endYExclusive() - rasterY, height));
            scratch.rowFrom[slot] = from;
            scratch.rowTo[slot] = to;
            // This slot's column results occupy cells [cellBase + from, cellBase + to).
            scratch.cellBase[slot] = cells - from;
            cells += to - from;
            if (to > from) {
                rowOffsets[from + 1]++;
                rowOffsets[to + 1]--;
                if (from < firstRow) firstRow = from;
                if (to > endRow) endRow = to;
            }
        }
        // Difference counts -> per-row counts -> row start offsets into the bucket array.
        for (int row = 1; row <= height; row++) rowOffsets[row] += rowOffsets[row - 1];
        for (int row = 1; row <= height; row++) rowOffsets[row] += rowOffsets[row - 1];
        scratch.resetCells(cells);
        int[] fill = scratch.rowFill;
        System.arraycopy(rowOffsets, 0, fill, 0, height);
        int[] bucket = scratch.bucket;
        for (int slot = 0; slot < total; slot++) {
            for (int row = scratch.rowFrom[slot], to = scratch.rowTo[slot]; row < to; row++) {
                bucket[fill[row]++] = slot;
            }
        }
        int[] columns = scratch.columns;
        // A line no entry covers only clears the carried mask arm, so evaluation may
        // start at the first covered line with nothing carried and stop after the last.
        boolean carry = false;
        for (int row = firstRow; row < endRow; row++) {
            boolean armed = carry;
            boolean masked = false;
            carry = false;
            int count = 0;
            int pixels = 0;
            for (int p = rowOffsets[row], end = rowOffsets[row + 1]; p < end; p++) {
                int slot = bucket[p];
                if (scratch.ghost[slot]) {
                    if (!masked && scratch.inside[slot]) {
                        columns[scratch.cellBase[slot] + row] = scratch.width[slot];
                    }
                    continue;
                }
                if (scanlineLimits && count++ == lineSprites) {
                    // Native evaluation is exhausted; this entry is dropped, later ghosts still draw.
                    admitLaterGhosts(scratch, bucket, p + 1, end, masked, row);
                    break;
                }
                if (scratch.rawX[slot] != 0) armed = true;
                else if (armed) masked = true;
                int widthTiles = scratch.width[slot];
                int columnCount = scanlineLimits
                        ? Math.min(widthTiles, Math.max(0, (hardwareWidth - pixels) / 8))
                        : widthTiles;
                pixels += widthTiles * 8;
                if (!masked && !scratch.control[scratch.order[slot]] && scratch.inside[slot]) {
                    columns[scratch.cellBase[slot] + row] = columnCount;
                }
                if (scanlineLimits && pixels >= hardwareWidth) {
                    carry = true;
                    admitLaterGhosts(scratch, bucket, p + 1, end, masked, row);
                    break;
                }
            }
        }
        for (int slot = 0; slot < total; slot++) {
            int index = scratch.order[slot];
            if (!scratch.control[index]) appendVisible(entries.get(index), slot, raster, scratch);
        }
        return scratch.processed;
    }

    /** What {@code masks} and the masks among {@code added} leave of it. New masks join {@code masks}. */
    static List<SpriteSatEntry> unmasked(List<SpriteSatEntry> masks, List<SpriteSatEntry> added, LogicalViewport picture) {
        var table = new ArrayList<>(masks);
        table.addAll(added);
        for (int i = 0; i < added.size(); i++) {
            int companion = maskCompanion(added, i);
            if (companion < 0) continue;
            masks.add(added.get(i));
            masks.add(added.get(companion));
        }
        if (masks.isEmpty()) return added;
        // The camera can still move up or down. Keep the lines just outside the picture.
        var raster = LogicalViewport.h40(picture.x(), picture.y() - picture.height(), picture.width(), 3 * picture.height());
        return List.copyOf(processLogicalReusable(table, true, raster, false));
    }

    private static int clampRow(long row, int height) {
        return (int) Math.max(0L, Math.min(height, row));
    }

    /** After native exhaustion a row still admits later ghosts at their submission position. */
    private static void admitLaterGhosts(Scratch scratch, int[] bucket, int from, int end, boolean masked, int row) {
        if (masked) return;
        for (int p = from; p < end; p++) {
            int slot = bucket[p];
            if (scratch.ghost[slot] && scratch.inside[slot]) {
                scratch.columns[scratch.cellBase[slot] + row] = scratch.width[slot];
            }
        }
    }

    private static int maskCompanion(List<SpriteSatEntry> entries, int index) {
        SpriteSatEntry entry = entries.get(index);
        if (entry.outsideNativeTable() || entry.piece().rawTileWordLow11() != MASK_TILE_WORD || entry.piece().hFlip() || entry.piece().vFlip()
                || entry.piece().piecePriority() || (entry.piece().paletteIndex() & 3) != 0) return -1;
        // Ghosts do not occupy the native SAT link that selects the companion.
        for (int next = index + 1; next < entries.size(); next++) {
            if (!entries.get(next).outsideNativeTable()) return next;
        }
        return -1;
    }

    private static void appendVisible(SpriteSatEntry entry, int slot, LogicalViewport raster, Scratch scratch) {
        int cellBase = scratch.cellBase[slot] - raster.y();
        int top = Math.max(Math.max(entry.piece().y(), entry.visibleTopY()), raster.y());
        int bottom = Math.min(Math.min(entry.piece().endYExclusive(), entry.visibleBottomY()), raster.y() + raster.height());
        int start = top;
        while (start < bottom) {
            int columns = scratch.columns[cellBase + start];
            int end = start + 1;
            while (end < bottom && scratch.columns[cellBase + end] == columns) end++;
            if (columns > 0) {
                int left = entry.piece().hFlip() ? entry.piece().widthTiles() - columns : 0;
                int right = entry.piece().hFlip() ? entry.piece().widthTiles() : columns;
                left = Math.max(left, entry.piece().startColTile());
                right = Math.min(right, entry.piece().startColTile() + entry.piece().colCountTiles());
                if (right > left) {
                    boolean wholeColumns = left == entry.piece().startColTile()
                            && right - left == entry.piece().colCountTiles();
                    boolean wholeLines = start == Math.max(entry.piece().y(), entry.visibleTopY())
                            && end == Math.min(entry.piece().endYExclusive(), entry.visibleBottomY());
                    int visibleTop = wholeLines ? entry.visibleTopY() : start;
                    int visibleBottom = wholeLines ? entry.visibleBottomY() : end;
                    if (entry.replayFragments() != null) {
                        // Only the fragments are replayed. Intersect them with the admitted window directly.
                        appendReplayFragments(entry, left, right - left, visibleTop, visibleBottom, scratch.processed);
                    } else if (wholeColumns && wholeLines) {
                        scratch.processed.add(entry);
                    } else if (wholeColumns) {
                        scratch.processed.add(entry.withVisibleScanlines(start, end));
                    } else {
                        scratch.processed.add(entry.clipRectAndScanlines(left, right - left, entry.piece().startRowTile(),
                                entry.piece().rowCountTiles(), visibleTop, visibleBottom));
                    }
                }
            }
            start = end;
        }
    }

    private static void appendReplayFragments(SpriteSatEntry entry, int startColumn, int columnCount,
            int visibleTop, int visibleBottom, List<SpriteSatEntry> output) {
        SpritePiece admitted = entry.piece();
        int left = admitted.x() + (admitted.hFlip()
                ? admitted.widthTiles() - startColumn - columnCount : startColumn) * 8;
        int right = left + columnCount * 8;
        int groupTop = Math.max(visibleTop, admitted.y());
        int groupBottom = Math.min(visibleBottom, admitted.endYExclusive());
        List<SpriteSatEntry> fragments = entry.replayFragments();
        for (int i = 0, n = fragments.size(); i < n; i++) {
            SpriteSatEntry fragment = fragments.get(i);
            SpritePiece fp = fragment.piece();
            int fx = fp.x();
            int fy = fp.y();
            int fw = fp.widthTiles();
            int fh = fp.heightTiles();
            int fRight = fx + fw * 8;
            int fBottom = fy + fh * 8;
            if (fRight <= left || fx >= right || fBottom <= groupTop || fy >= groupBottom) {
                continue;
            }
            if (fx >= left && fRight <= right && fy >= groupTop && fBottom <= groupBottom
                    && fragment.visibleTopY() == fy && fragment.visibleBottomY() == fBottom
                    && fp.colCountTiles() > 0 && fh > 0) {
                output.add(fragment);
                continue;
            }
            int firstScreenCol = Math.max(0, Math.floorDiv(left - fx + 7, 8));
            int endScreenCol = Math.min(fw, Math.floorDiv(right - fx, 8));
            int sourceLeft = fp.hFlip() ? fw - endScreenCol : firstScreenCol;
            int sourceRight = fp.hFlip() ? fw - firstScreenCol : endScreenCol;
            sourceLeft = Math.max(sourceLeft, fp.startColTile());
            sourceRight = Math.min(sourceRight, fp.startColTile() + fp.colCountTiles());
            int top = Math.max(groupTop, Math.max(fy, fragment.visibleTopY()));
            int bottom = Math.min(groupBottom, Math.min(fBottom, fragment.visibleBottomY()));
            if (sourceRight > sourceLeft && bottom > top) {
                output.add(fragment.clipRectAndScanlines(sourceLeft, sourceRight - sourceLeft,
                        fp.startRowTile(), fp.rowCountTiles(), top, bottom));
            }
        }
    }

    private static final class Scratch {
        final ArrayList<SpriteSatEntry> processed = new ArrayList<>();
        // Compact per-slot column results; a slot owns only the raster rows it covers.
        int[] columns = new int[0];
        int[] xOverride = new int[0];
        int[] order = new int[0];
        boolean[] control = new boolean[0];
        // Slot-ordered admitted geometry, valid for the current call only.
        int[] width = new int[0];
        int[] rawX = new int[0];
        int[] rowFrom = new int[0];
        int[] rowTo = new int[0];
        int[] cellBase = new int[0];
        boolean[] ghost = new boolean[0];
        boolean[] inside = new boolean[0];
        // Row buckets: slots covering row r are bucket[rowOffsets[r] .. rowOffsets[r + 1]).
        int[] rowOffsets = new int[0];
        int[] rowFill = new int[0];
        int[] bucket = new int[0];
        // Fast-path 8-pixel band upper bounds.
        int[] bandSprites = new int[0];
        int[] bandTiles = new int[0];

        void resetBands(int bandCount) {
            if (bandSprites.length < bandCount) {
                bandSprites = new int[bandCount];
                bandTiles = new int[bandCount];
            } else {
                Arrays.fill(bandSprites, 0, bandCount, 0);
                Arrays.fill(bandTiles, 0, bandCount, 0);
            }
        }

        void reset(int size) {
            if (order.length < size) {
                order = new int[size];
                xOverride = new int[size];
                control = new boolean[size];
                width = new int[size];
                rawX = new int[size];
                rowFrom = new int[size];
                rowTo = new int[size];
                cellBase = new int[size];
                ghost = new boolean[size];
                inside = new boolean[size];
            } else Arrays.fill(control, 0, size, false);
            Arrays.fill(xOverride, 0, size, -1);
        }

        void resetRows(int height) {
            if (rowOffsets.length < height + 2) {
                rowOffsets = new int[height + 2];
                rowFill = new int[height + 1];
            } else Arrays.fill(rowOffsets, 0, height + 2, 0);
        }

        void resetCells(int cells) {
            if (columns.length < cells) {
                columns = new int[cells];
                bucket = new int[cells];
            } else Arrays.fill(columns, 0, cells, 0);
        }
    }
}
