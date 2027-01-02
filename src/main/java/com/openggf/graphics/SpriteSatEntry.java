package com.openggf.graphics;

/**
 * Transient SAT envelope: immutable geometry plus native admission, exact scanline
 * clipping and presentation state, consumed synchronously during replay.
 */
public record SpriteSatEntry(
        int priorityBucket,
        SpritePiece piece,
        int visibleTopY,
        int visibleBottomY,
        SpritePresentation.Subject presentationSubject,
        java.util.List<SpriteSatEntry> replayFragments,
        int tileOcclusionPaletteMask,
        PixelOperation pixelOperation,
        Ghost ghost,
        MotionPacket.Binding motionOwner,
        boolean unbudgeted) {
    public SpriteSatEntry(int priorityBucket, SpritePiece piece, int visibleTopY, int visibleBottomY,
            SpritePresentation.Subject presentationSubject, java.util.List<SpriteSatEntry> replayFragments,
            int tileOcclusionPaletteMask, PixelOperation pixelOperation, Ghost ghost,
            MotionPacket.Binding motionOwner) {
        this(priorityBucket, piece, visibleTopY, visibleBottomY, presentationSubject, replayFragments,
                tileOcclusionPaletteMask, pixelOperation, ghost, motionOwner, false);
    }

    public SpriteSatEntry(int priorityBucket, SpritePiece piece, int visibleTopY, int visibleBottomY,
            SpritePresentation.Subject presentationSubject, java.util.List<SpriteSatEntry> replayFragments,
            int tileOcclusionPaletteMask, PixelOperation pixelOperation, Ghost ghost) {
        this(priorityBucket, piece, visibleTopY, visibleBottomY, presentationSubject, replayFragments,
                tileOcclusionPaletteMask, pixelOperation, ghost, null);
    }

    public SpriteSatEntry withMotionOwner(MotionPacket.Binding owner) {
        return new SpriteSatEntry(priorityBucket, piece, visibleTopY, visibleBottomY, presentationSubject,
                replayFragments, tileOcclusionPaletteMask, pixelOperation, ghost, owner, unbudgeted);
    }

    /** Constrained indexed native operators; this does not enable general shadow/highlight mode. */
    public enum PixelOperation { NORMAL, SHADOW_15 }

    /**
     * A gameplay ghost's draw style. Ghosts are not ROM sprites: a sprite mask clips them like
     * any later SAT entry, but they never arm one (see {@link SpriteSatMaskPostProcessor}).
     *
     * @param alpha          ghost opacity
     * @param preserveColour keep palette colours (a player's look) instead of desaturating
     */
    public record Ghost(float alpha, boolean preserveColour) { }

    /** Visible-scanline bound meaning "no sprite-mask clip on this side". */
    public static final int UNCLIPPED_TOP = Integer.MIN_VALUE;
    public static final int UNCLIPPED_BOTTOM = Integer.MAX_VALUE;

    public SpriteSatEntry {
        java.util.Objects.requireNonNull(presentationSubject, "presentation subject");
        java.util.Objects.requireNonNull(pixelOperation, "pixel operation");
        replayFragments = replayFragments == null ? null : java.util.List.copyOf(replayFragments);
        if (priorityBucket < RenderPriority.MIN || priorityBucket > RenderPriority.MAX) {
            throw new IllegalArgumentException("Priority bucket out of range");
        }
        java.util.Objects.requireNonNull(piece, "sprite piece");
        if (visibleTopY > visibleBottomY) {
            throw new IllegalArgumentException("Visible scanlines must not be inverted");
        }
        if ((tileOcclusionPaletteMask & ~0xF) != 0) {
            throw new IllegalArgumentException("Terrain palette mask must contain only four palette bits");
        }
    }

    /** Ordinary low sprites hide behind every high terrain palette. */
    public SpriteSatEntry(int priorityBucket, SpritePiece piece, int visibleTopY, int visibleBottomY,
            SpritePresentation.Subject presentationSubject, Ghost ghost) {
        this(priorityBucket, piece, visibleTopY, visibleBottomY, presentationSubject, null,
                java.util.Objects.requireNonNull(piece, "sprite piece").globalHighPriority() ? 0 : 0xF,
                PixelOperation.NORMAL, ghost);
    }

    /** A real (ROM) sprite entry without a scanline clip or presentation overlay. */
    public SpriteSatEntry(int priorityBucket, SpritePiece piece) {
        this(priorityBucket, piece, UNCLIPPED_TOP, UNCLIPPED_BOTTOM, SpritePresentation.Subject.WORLD, null);
    }

    public boolean isGhost() {
        return ghost != null;
    }

    /**
     * A sprite the original game never had in its table: a gameplay ghost, or a partner beyond the
     * game's own roster. It is masked where it was submitted but takes no table place or line
     * budget from native sprites, and never arms or pairs with a mask.
     */
    public boolean outsideNativeTable() {
        return unbudgeted || ghost != null;
    }

    public SpriteSatEntry withGhost(Ghost style) {
        return new SpriteSatEntry(priorityBucket, piece, visibleTopY, visibleBottomY, presentationSubject,
                replayFragments, tileOcclusionPaletteMask, pixelOperation, style, motionOwner, unbudgeted);
    }

    public SpriteSatEntry withPresentationSubject(SpritePresentation.Subject subject) {
        return new SpriteSatEntry(priorityBucket, piece, visibleTopY, visibleBottomY, subject,
                replayFragments, tileOcclusionPaletteMask, pixelOperation, ghost, motionOwner, unbudgeted);
    }

    /** The same picture {@code dx} pixels across, on the row the live vertical wrap gives it. */
    SpriteSatEntry moved(int bucket, int dx, java.util.function.IntUnaryOperator row) {
        int y = row.applyAsInt(piece.y()), dy = y - piece.y();
        if (bucket == priorityBucket && dx == 0 && dy == 0) return this;
        return new SpriteSatEntry(bucket, piece.movedTo(piece.x() + dx, y),
                visibleTopY == UNCLIPPED_TOP ? UNCLIPPED_TOP : visibleTopY + dy,
                visibleBottomY == UNCLIPPED_BOTTOM ? UNCLIPPED_BOTTOM : visibleBottomY + dy,
                presentationSubject, replayFragments == null ? null
                        : replayFragments.stream().map(part -> part.moved(part.priorityBucket, dx, row)).toList(),
                tileOcclusionPaletteMask, pixelOperation, ghost, motionOwner, unbudgeted);
    }

    /** One hardware admission piece may replay scattered, immutable ROM-backed art fragments. */
    public SpriteSatEntry withReplayFragments(java.util.List<SpriteSatEntry> fragments) {
        return new SpriteSatEntry(priorityBucket, piece, visibleTopY, visibleBottomY, presentationSubject,
                fragments, tileOcclusionPaletteMask, pixelOperation, ghost, motionOwner, unbudgeted);
    }

    public SpriteSatEntry withTileOcclusionPaletteMask(int mask) {
        return new SpriteSatEntry(priorityBucket, piece, visibleTopY, visibleBottomY, presentationSubject,
                replayFragments, mask, pixelOperation, ghost, motionOwner, unbudgeted);
    }

    public SpriteSatEntry withPixelOperation(PixelOperation operation) {
        return new SpriteSatEntry(priorityBucket, piece, visibleTopY, visibleBottomY, presentationSubject,
                replayFragments, tileOcclusionPaletteMask, operation, ghost, motionOwner, unbudgeted);
    }

    public static SpriteSatEntry of(int x, int y, int widthTiles, int heightTiles,
            int firstPatternIndex, int paletteIndex, boolean hFlip, boolean vFlip,
            boolean piecePriority, boolean globalHighPriority) {
        return of(x, y, widthTiles, heightTiles, firstPatternIndex, firstPatternIndex & 0x7FF,
                paletteIndex, hFlip, vFlip, piecePriority, globalHighPriority);
    }

    public static SpriteSatEntry of(int x, int y, int widthTiles, int heightTiles,
            int firstPatternIndex, int rawTileWordLow11, int paletteIndex, boolean hFlip, boolean vFlip,
            boolean piecePriority, boolean globalHighPriority) {
        return new SpriteSatEntry(RenderPriority.MIN,
                new SpritePiece(x, y, widthTiles, heightTiles, firstPatternIndex, rawTileWordLow11, paletteIndex,
                        hFlip, vFlip, piecePriority, globalHighPriority, SpriteMaskReplayRole.NORMAL,
                        0, widthTiles, 0, heightTiles, null));
    }

    public SpriteSatEntry clipRect(int col, int cols, int row, int rows) {
        return new SpriteSatEntry(priorityBucket, piece.clipRect(col, cols, row, rows),
                visibleTopY, visibleBottomY, presentationSubject, replayFragments,
                tileOcclusionPaletteMask, pixelOperation, ghost, motionOwner, unbudgeted);
    }

    /** {@link #clipRect} then {@link #withVisibleScanlines}, as one envelope for the SAT post-pass. */
    SpriteSatEntry clipRectAndScanlines(int col, int cols, int row, int rows, int top, int bottom) {
        SpritePiece clipped = piece.clipRect(col, cols, row, rows);
        if (clipped == piece && top == visibleTopY && bottom == visibleBottomY) return this;
        return new SpriteSatEntry(priorityBucket, clipped,
                top, bottom, presentationSubject, replayFragments,
                tileOcclusionPaletteMask, pixelOperation, ghost, motionOwner, unbudgeted);
    }

    public SpriteSatEntry clipRows(int row, int rows) {
        return clipRect(piece.startColTile(), piece.colCountTiles(), row, rows);
    }

    public SpriteSatEntry withMaskReplayRole(SpriteMaskReplayRole role) {
        return new SpriteSatEntry(priorityBucket, piece.withMaskReplayRole(role),
                visibleTopY, visibleBottomY, presentationSubject, replayFragments,
                tileOcclusionPaletteMask, pixelOperation, ghost, motionOwner, unbudgeted);
    }

    /** Copy restricted to screen scanlines {@code [top, bottom)}; tile rows are left whole. */
    public SpriteSatEntry withVisibleScanlines(int top, int bottom) {
        return new SpriteSatEntry(priorityBucket, piece, top, bottom, presentationSubject,
                replayFragments, tileOcclusionPaletteMask, pixelOperation, ghost, motionOwner, unbudgeted);
    }

    /**
     * First visible pixel row (0-8) of an 8x8 tile drawn with its top at {@code drawY}.
     * Returns 8 when the tile is entirely hidden by a sprite-mask clip.
     */
    public int visibleTileRowStart(int drawY) {
        long start = (long) visibleTopY - drawY;
        return (int) Math.max(0, Math.min(8, start));
    }

    /** Exclusive last visible pixel row (0-8) of an 8x8 tile drawn with its top at {@code drawY}. */
    public int visibleTileRowEnd(int drawY) {
        long end = (long) visibleBottomY - drawY;
        return (int) Math.max(0, Math.min(8, end));
    }

    /**
     * Renderer-owned value cache for submitted SAT envelopes. Entries are immutable, so an
     * unchanged submission (same geometry, scanline bounds, presentation state, and identical
     * subject, motion owner and replay fragments) reuses the envelope admitted by a recent
     * collection instead of allocating a new piece and entry every frame. Lookups compare every
     * component; a hit is indistinguishable from a fresh construction except by identity.
     * Entries unused for {@link #KEEP_GENERATIONS} collections are dropped, which also bounds
     * how long a cached envelope can retain a retired subject or motion owner.
     */
    static final class Interner {
        private static final int MIN_CAPACITY = 256;
        private static final int MAX_CAPACITY = 1 << 14;
        private static final int KEEP_GENERATIONS = 8;
        private static final int SWEEP_INTERVAL = 64;

        private SpriteSatEntry[] table = new SpriteSatEntry[MIN_CAPACITY];
        private int[] hashes = new int[MIN_CAPACITY];
        private int[] stamps = new int[MIN_CAPACITY];
        private int count;
        private int generation;

        /** One collection boundary; periodically sweeps envelopes no recent collection used. */
        void nextGeneration() {
            if (++generation % SWEEP_INTERVAL == 0 && count != 0) rebuild();
        }

        void clear() {
            java.util.Arrays.fill(table, null);
            count = 0;
        }

        SpriteSatEntry intern(int bucket, int x, int y, int width, int height, int pattern, int rawTileWord,
                int palette, boolean hFlip, boolean vFlip, boolean piecePriority, boolean globalPriority,
                SpriteMaskReplayRole role, int startCol, int cols, int startRow, int rows, String debugSource,
                int top, int bottom, SpritePresentation.Subject subject, int occlusionMask,
                PixelOperation operation, boolean ghost, float ghostAlpha, boolean ghostColour,
                MotionPacket.Binding motionOwner) {
            int flags = (hFlip ? 1 : 0) | (vFlip ? 2 : 0) | (piecePriority ? 4 : 0) | (globalPriority ? 8 : 0)
                    | (ghost ? 16 : 0) | (ghostColour ? 32 : 0) | (role == null ? 0xF : role.ordinal()) << 6 | operation.ordinal() << 10;
            int alphaBits = ghost ? Float.floatToIntBits(ghostAlpha) : 0;
            int h = mix(mix(mix(mix(mix(mix(mix(mix(mix(mix(mix(mix(mix(
                    bucket, x), y), width), height), pattern), rawTileWord), palette), flags),
                    startCol), cols), startRow), rows), top) * 31 + bottom + occlusionMask * 17 + alphaBits;
            h ^= h >>> 16;
            int mask = table.length - 1;
            int slot = h & mask;
            for (SpriteSatEntry e; (e = table[slot]) != null; slot = (slot + 1) & mask) {
                if (hashes[slot] != h || e.replayFragments != null) continue;
                SpritePiece p = e.piece;
                if (e.priorityBucket == bucket && p.x() == x && p.y() == y && p.widthTiles() == width
                        && p.heightTiles() == height && p.firstPatternIndex() == pattern
                        && p.rawTileWordLow11() == rawTileWord && p.paletteIndex() == palette
                        && p.hFlip() == hFlip && p.vFlip() == vFlip && p.piecePriority() == piecePriority
                        && p.globalHighPriority() == globalPriority && p.maskReplayRole() == role
                        && p.startColTile() == startCol && p.colCountTiles() == cols
                        && p.startRowTile() == startRow && p.rowCountTiles() == rows
                        && java.util.Objects.equals(p.debugSource(), debugSource)
                        && e.visibleTopY == top && e.visibleBottomY == bottom
                        && e.presentationSubject == subject && e.tileOcclusionPaletteMask == occlusionMask
                        && e.pixelOperation == operation && e.motionOwner == motionOwner && !e.unbudgeted
                        && sameGhost(e.ghost, ghost, ghostAlpha, ghostColour)) {
                    stamps[slot] = generation;
                    return e;
                }
            }
            SpriteSatEntry created = new SpriteSatEntry(bucket, new SpritePiece(x, y, width, height, pattern,
                    rawTileWord, palette, hFlip, vFlip, piecePriority, globalPriority, role,
                    startCol, cols, startRow, rows, debugSource), top, bottom, subject, null, occlusionMask,
                    operation, ghost ? new Ghost(ghostAlpha, ghostColour) : null, motionOwner);
            insert(slot, h, created);
            return created;
        }

        /** Cached {@code geometry.withReplayFragments(fragments)}; fragments compare by identity. */
        SpriteSatEntry withReplayFragments(SpriteSatEntry geometry, java.util.List<SpriteSatEntry> fragments) {
            // Subjects compare by identity and may carry large head payloads: hash geometry only.
            int h = (geometry.piece.hashCode() * 31 + geometry.priorityBucket) * 31
                    + System.identityHashCode(fragments);
            h ^= h >>> 16;
            int mask = table.length - 1;
            int slot = h & mask;
            for (SpriteSatEntry e; (e = table[slot]) != null; slot = (slot + 1) & mask) {
                if (hashes[slot] == h && e.replayFragments == fragments && sameEnvelope(e, geometry)) {
                    stamps[slot] = generation;
                    return e;
                }
            }
            SpriteSatEntry created = geometry.withReplayFragments(fragments);
            // An immutable list is retained as-is, so later identical submissions can match it.
            if (created.replayFragments != fragments) return created;
            insert(slot, h, created);
            return created;
        }

        private static boolean sameEnvelope(SpriteSatEntry a, SpriteSatEntry b) {
            return a.priorityBucket == b.priorityBucket && a.piece.equals(b.piece)
                    && a.visibleTopY == b.visibleTopY && a.visibleBottomY == b.visibleBottomY
                    && a.presentationSubject == b.presentationSubject
                    && a.tileOcclusionPaletteMask == b.tileOcclusionPaletteMask
                    && a.pixelOperation == b.pixelOperation && java.util.Objects.equals(a.ghost, b.ghost)
                    && a.motionOwner == b.motionOwner && a.unbudgeted == b.unbudgeted;
        }

        private static boolean sameGhost(Ghost value, boolean ghost, float alpha, boolean colour) {
            if (value == null) return !ghost;
            return ghost && Float.floatToIntBits(value.alpha()) == Float.floatToIntBits(alpha)
                    && value.preserveColour() == colour;
        }

        private static int mix(int hash, int value) {
            return (hash ^ value) * 0x9E3779B9;
        }

        private void insert(int slot, int hash, SpriteSatEntry entry) {
            table[slot] = entry;
            hashes[slot] = hash;
            stamps[slot] = generation;
            if (++count * 2 > table.length) rebuild();
        }

        /** Drops stale envelopes and resizes; never exceeds {@link #MAX_CAPACITY}. */
        private void rebuild() {
            int keepFrom = generation - KEEP_GENERATIONS;
            int live = 0;
            for (int i = 0; i < table.length; i++) {
                if (table[i] != null && stamps[i] - keepFrom >= 0) live++;
            }
            int capacity = MIN_CAPACITY;
            while (capacity < live * 4 && capacity < MAX_CAPACITY) capacity <<= 1;
            if (live * 2 > capacity) {
                // Too many distinct recent envelopes to cache usefully: keep only this collection's.
                keepFrom = generation;
                live = 0;
                for (int i = 0; i < table.length; i++) {
                    if (table[i] != null && stamps[i] == generation) live++;
                }
                if (live * 2 > capacity) keepFrom = generation + 1;
            }
            SpriteSatEntry[] oldTable = table;
            int[] oldHashes = hashes, oldStamps = stamps;
            table = new SpriteSatEntry[capacity];
            hashes = new int[capacity];
            stamps = new int[capacity];
            count = 0;
            int mask = capacity - 1;
            for (int i = 0; i < oldTable.length; i++) {
                if (oldTable[i] == null || oldStamps[i] - keepFrom < 0) continue;
                int slot = oldHashes[i] & mask;
                while (table[slot] != null) slot = (slot + 1) & mask;
                table[slot] = oldTable[i];
                hashes[slot] = oldHashes[i];
                stamps[slot] = oldStamps[i];
                count++;
            }
        }
    }
}
