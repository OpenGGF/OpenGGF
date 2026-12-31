package com.openggf.game.sonic1;

import static com.openggf.game.sonic1.Sonic1RomProfile.resolve;

import com.openggf.data.RomByteReader;
import com.openggf.game.GameServices;
import com.openggf.game.OscillationManager;
import com.openggf.game.sonic1.constants.Sonic1Constants;
import com.openggf.graphics.GraphicsManager;
import com.openggf.graphics.PatternAtlasInternalAccess;
import com.openggf.level.Level;
import com.openggf.level.Pattern;
import com.openggf.level.animation.AnimatedPatternManager;
import com.openggf.data.compression.KosinskiReader;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.channels.Channels;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;
import java.util.logging.Logger;

/**
 * Sonic 1 animated tile system.
 *
 * <p>Unlike Sonic 2's data-driven animation scripts, Sonic 1 uses hardcoded
 * per-zone animation routines (see {@code _inc/AnimateLevelGfx.asm} in the
 * Sonic 1 disassembly). This class replicates that behavior using static
 * animation definitions per zone.
 *
 * <p>Supported zones:
 * <ul>
 *   <li>GHZ - Waterfall (2 frames), Big Flower (2 frames), Small Flower (4-step sequence)</li>
 *   <li>Ending - Big Flower (2 frames, dual dest), Small Flower (8-step), Flower3, Flower4
 *       (Flower3/4 use Kosinski-compressed Kos_EndFlowers from ROM)</li>
 *   <li>MZ - Lava surface (3 frames), Torch (4 frames)</li>
 *   <li>SBZ - Smoke Puff 1 (7 frames + 3s interval), Smoke Puff 2 (7 frames + 2s interval)</li>
 * </ul>
 */
class Sonic1PatternAnimator implements AnimatedPatternManager,
        com.openggf.game.rewind.RewindSnapshottable<com.openggf.game.rewind.snapshot.PatternAnimatorSnapshot> {

    private static final Logger LOG = Logger.getLogger(Sonic1PatternAnimator.class.getName());

    private final Level level;
    private final List<AnimHandler> handlers;
    private final boolean chainedTransfers;
    private final BitSet publishedDestinations = new BitSet();
    private Sonic1PaletteCycler paletteCycler;

    void attachPaletteCycler(Sonic1PaletteCycler cycler) {
        paletteCycler = cycler;
    }

    Sonic1PatternAnimator(RomByteReader reader, Level level, int zoneIndex) {
        this.level = level;
        this.handlers = createHandlers(reader, zoneIndex, OscillationManager::getByte);
        chainedTransfers = zoneIndex == Sonic1Constants.ZONE_GHZ;
        ensurePatternCapacity();
        for (AnimHandler handler : handlers) handler.registerDestinations(publishedDestinations);
        primeAll();
    }

    /**
     * Writes each AnimateLevelGfx script's first frame into a detached (never published) level,
     * as a normal load does through {@link #primeAll}, so pictures of the act show its animated
     * tiles (Marble Zone lava, Green Hill waterfalls and flowers) instead of whatever the level
     * art left in those slots. Oscillator reads use OscillateNumInit's values, and nothing touches
     * graphics or live game state.
     */
    static void primeDetached(RomByteReader reader, Level level, int zoneIndex) {
        List<AnimHandler> detached = createHandlers(reader, zoneIndex, OscillationManager::sonic1InitialByte);
        for (AnimHandler handler : detached) {
            int required = handler.requiredPatternCount();
            if (required > 0) {
                level.ensurePatternCapacity(required);
            }
        }
        for (AnimHandler handler : detached) {
            handler.prime(level, null);
        }
    }

    /** The tiles AnimateLevelGfx redraws in {@code zoneIndex}, read from the same scripts that draw them. */
    static BitSet movingTiles(RomByteReader reader, int zoneIndex) {
        BitSet tiles = new BitSet();
        for (AnimHandler handler : createHandlers(reader, zoneIndex, OscillationManager::sonic1InitialByte))
            handler.registerDestinations(tiles);
        return tiles;
    }

    @Override
    public void update() {
        // AnimateLevelGfx (_inc/AnimateLevelGfx.asm:6-8) returns with f_pause set.
        var state = com.openggf.game.GameServices.gameStateOrNull();
        if (state != null && state.isGamePaused()) return;
        advancePasses(1);
    }

    void advancePasses(int passes) {
        GraphicsManager graphicsManager = GameServices.graphics();
        // One atlas flush for every handler's tiles this frame (update draws nothing).
        graphicsManager.beginPatternAtlasBatch();
        try {
            for (int pass = 0; pass < passes; pass++) {
                for (AnimHandler handler : handlers) {
                    // AniArt_GHZ_Waterfall and AniArt_GHZ_Bigflower tail-call LoadTiles
                    // (docs/s1disasm/_inc/AnimateLevelGfx.asm:43-78). A transfer
                    // returns to the caller, so later timers do not tick on that pass.
                    if (handler.tick(level, graphicsManager) && chainedTransfers) {
                        break;
                    }
                }
            }
        } finally {
            graphicsManager.endPatternAtlasBatch();
        }
    }

    private static List<AnimHandler> createHandlers(RomByteReader reader, int zoneIndex,
            java.util.function.IntUnaryOperator oscillator) {
        return switch (zoneIndex) {
            case Sonic1Constants.ZONE_GHZ -> createGhzHandlers(reader);
            case Sonic1Constants.ZONE_ENDZ -> createEndingHandlers(reader);
            case Sonic1Constants.ZONE_MZ -> createMzHandlers(reader, oscillator);
            case Sonic1Constants.ZONE_SBZ -> createSbzHandlers(reader);
            default -> List.of();
        };
    }

    // ===== Ending animations (AniArt_Ending from AnimateLevelGfx.asm) =====

    /**
     * Creates ending-specific pattern animation handlers.
     *
     * <p>The ending has its own animation routines distinct from GHZ:
     * <ul>
     *   <li>BigFlower: Art_GhzFlower1 → Big_Flower_1, Kos_EndFlowers → Big_Flower_2 (duration 7)</li>
     *   <li>SmallFlower: Art_GhzFlower2, 8-step sequence {0,0,0,1,2,2,2,1} (duration 7)</li>
     *   <li>Flower3: Kos_EndFlowers+$400, 4-step {0,1,2,1}, 16 tiles (duration 14)</li>
     *   <li>Flower4: Kos_EndFlowers+$A00, 4-step {0,1,2,1}, 16 tiles (duration 11)</li>
     * </ul>
     * No waterfall animation in the ending (unlike GHZ).
     */
    private static List<AnimHandler> createEndingHandlers(RomByteReader reader) {
        List<AnimHandler> list = new ArrayList<>(4);

        // Decompress Kos_EndFlowers from ROM into a byte buffer.
        // ROM: lea (Kos_EndFlowers).l,a0 / lea (v_256x256_end-$1000).w,a1 / bsr.w KosDec
        Pattern[] kosFlowerPatterns = decompressKosEndFlowers(reader);

        // AniArt_Ending_BigFlower: 2 frames, 16 tiles, duration 7.
        // Writes Art_GhzFlower1 → ArtTile_GHZ_Big_Flower_1 AND
        //        Kos_EndFlowers  → ArtTile_GHZ_Big_Flower_2 (same frame index).
        Pattern[] flower1Art = loadArt(reader, resolve(reader, Sonic1Constants.ART_UNC_GHZ_FLOWER1_ADDR), 32);
        // Kos_EndFlowers offset 0: first 32 tiles (2 frames × 16 tiles) for Big_Flower_2
        Pattern[] flower2Art = extractPatterns(kosFlowerPatterns, 0, 32);
        list.add(new EndingBigFlowerAnim(flower1Art, flower2Art));

        // AniArt_Ending_SmallFlower: 8-step sequence {0,0,0,1,2,2,2,1}, 12 tiles, duration 7.
        // ROM: andi.w #7,d0 ; 8 frames; .sequence: dc.b 0, 0, 0, 1, 2, 2, 2, 1
        // Tile offset = sequence[frame] * $180 bytes = sequence[frame] * 12 tiles
        list.add(new CyclingAnim(
                loadArt(reader, resolve(reader, Sonic1Constants.ART_UNC_GHZ_FLOWER2_ADDR), 36),
                Sonic1Constants.ARTTILE_GHZ_SMALL_FLOWER,
                12,
                new int[]{0, 0, 0, 12, 24, 24, 24, 12}, // sequence {0,0,0,1,2,2,2,1} × 12
                7, // 8-1
                null
        ));

        // AniArt_Ending_Flower3: 16 tiles from Kos_EndFlowers+$400, duration 14.
        // ROM: lea (v_256x256_end-$1000+$400).w,a1; sequence {0,1,2,1}; frame*$200 bytes
        // $400 bytes = 32 tiles offset into decompressed data; each frame = $200 bytes = 16 tiles
        Pattern[] flower3Art = extractPatterns(kosFlowerPatterns, 32, 48); // 3 frames × 16 tiles
        list.add(new CyclingAnim(
                flower3Art,
                Sonic1Constants.ARTTILE_GHZ_FLOWER_3,
                16,
                new int[]{0, 16, 32, 16}, // sequence {0,1,2,1} × 16 tiles
                14, // $F-1
                null
        ));

        // AniArt_Ending_Flower4: 16 tiles from Kos_EndFlowers+$A00, duration 11.
        // ROM: lea (v_256x256_end-$1000+$A00).w,a1; same sequence; frame*$200 bytes
        // $A00 bytes = 80 tiles offset; 3 frames × 16 tiles
        Pattern[] flower4Art = extractPatterns(kosFlowerPatterns, 80, 48);
        list.add(new CyclingAnim(
                flower4Art,
                Sonic1Constants.ARTTILE_GHZ_FLOWER_4,
                16,
                new int[]{0, 16, 32, 16}, // sequence {0,1,2,1} × 16 tiles
                11, // $C-1
                null
        ));

        return list;
    }

    /**
     * Decompresses Kos_EndFlowers from ROM and converts to Pattern array.
     * Returns empty array on failure (graceful degradation - flowers just won't animate).
     */
    private static Pattern[] decompressKosEndFlowers(RomByteReader reader) {
        int addr = resolve(reader, Sonic1Constants.KOS_END_FLOWERS_ADDR);
        // Read generous chunk for Kosinski decompression (compressed size ~1424 bytes)
        int readSize = Math.min(2048, reader.size() - addr);
        if (readSize <= 0) {
            LOG.warning("Kos_EndFlowers: ROM too small for address 0x" + Integer.toHexString(addr));
            return new Pattern[0];
        }
        byte[] compressed = reader.slice(addr, readSize);
        try {
            byte[] decompressed = KosinskiReader.decompress(
                    Channels.newChannel(new ByteArrayInputStream(compressed)), false);
            int tileCount = decompressed.length / Pattern.PATTERN_SIZE_IN_ROM;
            Pattern[] patterns = new Pattern[tileCount];
            for (int i = 0; i < tileCount; i++) {
                Pattern p = new Pattern();
                byte[] tileBytes = new byte[Pattern.PATTERN_SIZE_IN_ROM];
                System.arraycopy(decompressed, i * Pattern.PATTERN_SIZE_IN_ROM,
                        tileBytes, 0, Pattern.PATTERN_SIZE_IN_ROM);
                p.fromSegaFormat(tileBytes);
                patterns[i] = p;
            }
            LOG.info("Kos_EndFlowers: decompressed " + decompressed.length +
                    " bytes (" + tileCount + " tiles)");
            return patterns;
        } catch (IOException e) {
            LOG.log(java.util.logging.Level.WARNING,
                    "Failed to decompress Kos_EndFlowers at 0x" + Integer.toHexString(addr), e);
            return new Pattern[0];
        }
    }

    /**
     * Extracts a sub-range of patterns from a source array.
     * Returns empty array if source is too small.
     */
    private static Pattern[] extractPatterns(Pattern[] source, int offset, int count) {
        if (source.length < offset + count) {
            // Graceful: return what we can, pad remainder with empty patterns
            Pattern[] result = new Pattern[count];
            for (int i = 0; i < count; i++) {
                if (offset + i < source.length) {
                    result[i] = source[offset + i];
                } else {
                    result[i] = new Pattern();
                }
            }
            return result;
        }
        Pattern[] result = new Pattern[count];
        System.arraycopy(source, offset, result, 0, count);
        return result;
    }

    // ===== GHZ animations =====

    private static List<AnimHandler> createGhzHandlers(RomByteReader reader) {
        List<AnimHandler> list = new ArrayList<>(3);

        // Waterfall: 2 frames, 8 tiles each, duration 5
        list.add(new CyclingAnim(
                loadArt(reader, resolve(reader, Sonic1Constants.ART_UNC_GHZ_WATER_ADDR), 16),
                Sonic1Constants.ARTTILE_GHZ_WATERFALL,
                8, // tilesPerFrame
                new int[]{0, 8}, // frame 0 → tile 0, frame 1 → tile 8
                5, // duration (6-1)
                null // uniform duration
        ));

        // Big Flower: 2 frames, 16 tiles each, duration 15
        list.add(new CyclingAnim(
                loadArt(reader, resolve(reader, Sonic1Constants.ART_UNC_GHZ_FLOWER1_ADDR), 32),
                Sonic1Constants.ARTTILE_GHZ_BIG_FLOWER_1,
                16,
                new int[]{0, 16},
                15, // 0x10-1
                null
        ));

        // Small Flower: sequence {0,1,2,1}, 12 tiles, variable duration
        // Frames 0 and 2 (even sequence values) get long duration (0x7F),
        // frames 1 and 3 (odd sequence values) get short duration (7).
        list.add(new CyclingAnim(
                loadArt(reader, resolve(reader, Sonic1Constants.ART_UNC_GHZ_FLOWER2_ADDR), 36),
                Sonic1Constants.ARTTILE_GHZ_SMALL_FLOWER,
                12,
                new int[]{0, 12, 24, 12}, // sequence 0,1,2,1 → tile offsets
                7, // default duration (8-1), overridden per-frame
                new int[]{0x7F, 7, 0x7F, 7}
        ));

        return list;
    }

    // ===== MZ animations =====

    private static List<AnimHandler> createMzHandlers(RomByteReader reader, java.util.function.IntUnaryOperator oscillator) {
        List<AnimHandler> list = new ArrayList<>(3);

        // Lava surface: 3 frames, 8 tiles each, duration 19.
        MzLavaSurfaceAnim lavaSurface = new MzLavaSurfaceAnim(
                loadArt(reader, resolve(reader, Sonic1Constants.ART_UNC_MZ_LAVA1_ADDR), 24));
        list.add(lavaSurface);

        // Magma body: 16 tiles derived from Art_MzLava2 using oscillation-based row shifts.
        // Mirrors AniArt_MZ_Magma in the disassembly.
        list.add(new MzMagmaAnim(
                loadArt(reader, resolve(reader, Sonic1Constants.ART_UNC_MZ_LAVA2_ADDR), 48),
                lavaSurface, oscillator));

        // Torch: 4 frames, 6 tiles each, duration 7
        list.add(new CyclingAnim(
                loadArt(reader, resolve(reader, Sonic1Constants.ART_UNC_MZ_TORCH_ADDR), 24),
                Sonic1Constants.ARTTILE_MZ_TORCH,
                6,
                new int[]{0, 6, 12, 18},
                7, // 8-1
                null
        ));

        return list;
    }

    // ===== SBZ animations =====

    private static List<AnimHandler> createSbzHandlers(RomByteReader reader) {
        Pattern[] smokeArt = loadArt(reader, resolve(reader, Sonic1Constants.ART_UNC_SBZ_SMOKE_ADDR), 84);
        List<AnimHandler> list = new ArrayList<>(2);

        // Smoke Puff 1: 7 visible frames, 12 tiles, duration 7, 180-frame interval
        list.add(new SmokePuffAnim(smokeArt, Sonic1Constants.ARTTILE_SBZ_SMOKE_PUFF_1, 12, 7, 180));

        // Smoke Puff 2: 7 visible frames, 12 tiles, duration 7, 120-frame interval
        list.add(new SmokePuffAnim(smokeArt, Sonic1Constants.ARTTILE_SBZ_SMOKE_PUFF_2, 12, 7, 120));

        return list;
    }

    // ===== Art loading =====

    private static Pattern[] loadArt(RomByteReader reader, int romAddr, int tileCount) {
        int byteCount = tileCount * Pattern.PATTERN_SIZE_IN_ROM;
        if (romAddr < 0 || romAddr + byteCount > reader.size()) {
            return new Pattern[0];
        }
        byte[] data = reader.slice(romAddr, byteCount);
        Pattern[] patterns = new Pattern[tileCount];
        for (int i = 0; i < tileCount; i++) {
            Pattern pattern = new Pattern();
            int start = i * Pattern.PATTERN_SIZE_IN_ROM;
            byte[] tileBytes = new byte[Pattern.PATTERN_SIZE_IN_ROM];
            System.arraycopy(data, start, tileBytes, 0, Pattern.PATTERN_SIZE_IN_ROM);
            pattern.fromSegaFormat(tileBytes);
            patterns[i] = pattern;
        }
        return patterns;
    }

    // ===== Capacity and priming =====

    private void ensurePatternCapacity() {
        for (AnimHandler handler : handlers) {
            int required = handler.requiredPatternCount();
            if (required > 0) {
                level.ensurePatternCapacity(required);
            }
        }
    }

    private void primeAll() {
        GraphicsManager graphicsManager = GameServices.graphics();
        graphicsManager.beginPatternAtlasBatch();
        try {
            for (AnimHandler handler : handlers) {
                handler.prime(level, graphicsManager);
            }
        } finally {
            graphicsManager.endPatternAtlasBatch();
        }
    }

    // ===== Animation handler interface =====

    private interface AnimHandler {
        boolean tick(Level level, GraphicsManager gm);
        void prime(Level level, GraphicsManager gm);
        int requiredPatternCount();
        /** Exact tile destinations this handler can publish, including secondary writes. */
        void registerDestinations(BitSet destinations);
        /** Returns opaque counter state for rewind snapshot. */
        com.openggf.game.rewind.snapshot.PatternAnimatorSnapshot.HandlerCounter captureCounters();
        /** Restores counters from a rewind snapshot entry. */
        void restoreCounters(com.openggf.game.rewind.snapshot.PatternAnimatorSnapshot.HandlerCounter hc);
    }

    // ===== Simple cycling animation =====

    /**
     * Handles animations that cycle through a sequence of frames at a fixed
     * or per-frame duration. Covers GHZ waterfall, flowers, MZ lava, torch.
     */
    private static class CyclingAnim implements AnimHandler {
        private final Pattern[] artPatterns;
        private final int destTileIndex;
        private final int tilesPerFrame;
        private final int[] frameTileOffsets; // maps frame counter → source tile index
        private final int defaultDuration;
        private final int[] frameDurations; // per-frame durations (null = use defaultDuration)
        private int timer;
        private int frameCounter;

        CyclingAnim(Pattern[] artPatterns, int destTileIndex, int tilesPerFrame,
                     int[] frameTileOffsets, int defaultDuration, int[] frameDurations) {
            this.artPatterns = artPatterns;
            this.destTileIndex = destTileIndex;
            this.tilesPerFrame = tilesPerFrame;
            this.frameTileOffsets = frameTileOffsets;
            this.defaultDuration = defaultDuration;
            this.frameDurations = frameDurations;
            this.timer = 0;
            this.frameCounter = 0;
        }

        @Override
        public boolean tick(Level level, GraphicsManager gm) {
            if (artPatterns.length == 0 || frameTileOffsets.length == 0) return false;

            if (timer > 0) {
                timer--;
                return false;
            }

            int frame = frameCounter % frameTileOffsets.length;
            frameCounter = frame + 1;

            // Set timer for this frame
            timer = (frameDurations != null) ? frameDurations[frame] : defaultDuration;

            onFrameApplied(frame);
            applyFrame(level, gm, frameTileOffsets[frame]);
            return true;
        }

        @Override
        public void prime(Level level, GraphicsManager gm) {
            if (artPatterns.length == 0 || frameTileOffsets.length == 0) return;
            onFrameApplied(0);
            applyFrame(level, gm, frameTileOffsets[0]);
        }

        @Override
        public int requiredPatternCount() {
            return destTileIndex + tilesPerFrame;
        }

        @Override
        public void registerDestinations(BitSet destinations) {
            destinations.set(destTileIndex, destTileIndex + tilesPerFrame);
        }

        private void applyFrame(Level level, GraphicsManager gm, int srcTileOffset) {
            int maxPatterns = level.getPatternCount();
            boolean canUpdateTextures = gm != null && gm.isGlInitialized();
            for (int i = 0; i < tilesPerFrame; i++) {
                int srcIndex = srcTileOffset + i;
                int destIndex = destTileIndex + i;
                if (srcIndex < 0 || srcIndex >= artPatterns.length) continue;
                if (destIndex < 0 || destIndex >= maxPatterns) continue;

                Pattern dest = level.getPattern(destIndex);
                dest.copyFrom(artPatterns[srcIndex]);
                if (canUpdateTextures) {
                    gm.updatePatternTexture(dest, destIndex);
                }
            }
        }

        protected void onFrameApplied(int frame) {
            // Optional hook for handlers that need the active frame index.
        }

        @Override
        public com.openggf.game.rewind.snapshot.PatternAnimatorSnapshot.HandlerCounter captureCounters() {
            return new com.openggf.game.rewind.snapshot.PatternAnimatorSnapshot.HandlerCounter(
                    timer, frameCounter, 0);
        }

        @Override
        public void restoreCounters(com.openggf.game.rewind.snapshot.PatternAnimatorSnapshot.HandlerCounter hc) {
            timer = hc.slot0();
            frameCounter = hc.slot1();
        }
    }

    /**
     * Lava surface state holder for MZ.
     * Exposes current frame index so magma animation can stay phase-locked.
     */
    private static final class MzLavaSurfaceAnim extends CyclingAnim {
        private int currentFrame;

        MzLavaSurfaceAnim(Pattern[] artPatterns) {
            super(artPatterns, Sonic1Constants.ARTTILE_MZ_ANIMATED_LAVA, 8,
                    new int[]{0, 8, 16}, 19, null);
            currentFrame = 0;
        }

        @Override
        protected void onFrameApplied(int frame) {
            currentFrame = frame;
        }

        int getCurrentFrame() {
            return currentFrame;
        }

        @Override
        public com.openggf.game.rewind.snapshot.PatternAnimatorSnapshot.HandlerCounter captureCounters() {
            // slot0=timer, slot1=frameCounter (from CyclingAnim), slot2=currentFrame
            com.openggf.game.rewind.snapshot.PatternAnimatorSnapshot.HandlerCounter base = super.captureCounters();
            return new com.openggf.game.rewind.snapshot.PatternAnimatorSnapshot.HandlerCounter(
                    base.slot0(), base.slot1(), currentFrame);
        }

        @Override
        public void restoreCounters(com.openggf.game.rewind.snapshot.PatternAnimatorSnapshot.HandlerCounter hc) {
            super.restoreCounters(hc);
            currentFrame = hc.slot2();
        }
    }

    /**
     * MZ magma body animation from AniArt_MZ_Magma.
     *
     * <p>The ROM rebuilds a 16-tile frame every 2 frames using 4 passes of row-wise
     * circular byte shifts driven by {@code v_oscillate+$A}. This reproduces the
     * same data transform on decoded Art_MzLava2 source tiles.
     */
    private static final class MzMagmaAnim implements AnimHandler {
        private static final int UPDATE_INTERVAL = 2; // move.b #2-1,v_lani1_time
        private static final int DEST_TILE_COUNT = 16;
        private static final int FRAME_BYTES = DEST_TILE_COUNT * Pattern.PATTERN_SIZE_IN_ROM; // 512
        private static final int ROW_SEGMENT_BYTES = 16;
        private static final int ROW_COUNT = 32;
        private static final int PASSES = 4;
        // AniArt reads (v_oscillate+$A). OscillationManager offsets are based at +2.
        private static final int MAGMA_OSC_OFFSET = 0x08;

        private final byte[] sourceBytes;
        private final MzLavaSurfaceAnim lavaSurfaceAnim;
        private final java.util.function.IntUnaryOperator oscillator;
        private final byte[] transformedFrame = new byte[FRAME_BYTES];
        private int timer;

        MzMagmaAnim(Pattern[] sourcePatterns, MzLavaSurfaceAnim lavaSurfaceAnim,
                java.util.function.IntUnaryOperator oscillator) {
            this.sourceBytes = toSegaBytes(sourcePatterns);
            this.lavaSurfaceAnim = lavaSurfaceAnim;
            this.oscillator = oscillator;
            this.timer = 0;
        }

        @Override
        public boolean tick(Level level, GraphicsManager gm) {
            if (sourceBytes.length < FRAME_BYTES) {
                return false;
            }
            if (timer > 0) {
                timer--;
                return false;
            }

            timer = UPDATE_INTERVAL - 1;
            applyFrame(level, gm);
            return true;
        }

        @Override
        public void prime(Level level, GraphicsManager gm) {
            if (sourceBytes.length < FRAME_BYTES) {
                return;
            }
            applyFrame(level, gm);
        }

        @Override
        public int requiredPatternCount() {
            return Sonic1Constants.ARTTILE_MZ_ANIMATED_MAGMA + DEST_TILE_COUNT;
        }

        @Override
        public void registerDestinations(BitSet destinations) {
            destinations.set(Sonic1Constants.ARTTILE_MZ_ANIMATED_MAGMA,
                    Sonic1Constants.ARTTILE_MZ_ANIMATED_MAGMA + DEST_TILE_COUNT);
        }

        private void applyFrame(Level level, GraphicsManager gm) {
            int sourceFrame = lavaSurfaceAnim != null ? lavaSurfaceAnim.getCurrentFrame() % 3 : 0;
            int frameBase = sourceFrame * FRAME_BYTES;
            if (frameBase + FRAME_BYTES > sourceBytes.length) {
                return;
            }

            int osc = oscillator.applyAsInt(MAGMA_OSC_OFFSET);
            int writePos = 0;
            for (int pass = 0; pass < PASSES; pass++) {
                int shift = osc & 0x0F;
                for (int row = 0; row < ROW_COUNT; row++) {
                    int segmentBase = frameBase + row * ROW_SEGMENT_BYTES;
                    transformedFrame[writePos] = sourceBytes[segmentBase + (shift & 0x0F)];
                    transformedFrame[writePos + 1] = sourceBytes[segmentBase + ((shift + 1) & 0x0F)];
                    transformedFrame[writePos + 2] = sourceBytes[segmentBase + ((shift + 2) & 0x0F)];
                    transformedFrame[writePos + 3] = sourceBytes[segmentBase + ((shift + 3) & 0x0F)];
                    writePos += 4;
                }
                osc = (osc + 4) & 0xFF;
            }

            int maxPatterns = level.getPatternCount();
            boolean canUpdateTextures = gm != null && gm.isGlInitialized();
            byte[] tileBytes = new byte[Pattern.PATTERN_SIZE_IN_ROM];
            for (int tile = 0; tile < DEST_TILE_COUNT; tile++) {
                int destIndex = Sonic1Constants.ARTTILE_MZ_ANIMATED_MAGMA + tile;
                if (destIndex < 0 || destIndex >= maxPatterns) {
                    continue;
                }
                System.arraycopy(transformedFrame, tile * Pattern.PATTERN_SIZE_IN_ROM,
                        tileBytes, 0, Pattern.PATTERN_SIZE_IN_ROM);
                Pattern dest = level.getPattern(destIndex);
                dest.fromSegaFormat(tileBytes);
                if (canUpdateTextures) {
                    gm.updatePatternTexture(dest, destIndex);
                }
            }
        }

        @Override
        public com.openggf.game.rewind.snapshot.PatternAnimatorSnapshot.HandlerCounter captureCounters() {
            return new com.openggf.game.rewind.snapshot.PatternAnimatorSnapshot.HandlerCounter(timer, 0, 0);
        }

        @Override
        public void restoreCounters(com.openggf.game.rewind.snapshot.PatternAnimatorSnapshot.HandlerCounter hc) {
            timer = hc.slot0();
        }

        private static byte[] toSegaBytes(Pattern[] patterns) {
            if (patterns == null || patterns.length == 0) {
                return new byte[0];
            }
            byte[] out = new byte[patterns.length * Pattern.PATTERN_SIZE_IN_ROM];
            int write = 0;
            for (Pattern pattern : patterns) {
                if (pattern == null) {
                    write += Pattern.PATTERN_SIZE_IN_ROM;
                    continue;
                }
                for (int y = 0; y < Pattern.PATTERN_HEIGHT; y++) {
                    for (int x = 0; x < Pattern.PATTERN_WIDTH; x += 2) {
                        int left = pattern.getPixel(x, y) & 0x0F;
                        int right = pattern.getPixel(x + 1, y) & 0x0F;
                        out[write++] = (byte) ((left << 4) | right);
                    }
                }
            }
            return out;
        }
    }

    // ===== Ending big flower (dual destination) =====

    /**
     * Ending BigFlower animation from AniArt_Ending_BigFlower.
     *
     * <p>Writes two sets of 16 tiles per frame:
     * <ol>
     *   <li>Art_GhzFlower1 → ArtTile_GHZ_Big_Flower_1</li>
     *   <li>Kos_EndFlowers → ArtTile_GHZ_Big_Flower_2</li>
     * </ol>
     * 2 frames, duration 7 (8-1), shared frame counter.
     */
    private static class EndingBigFlowerAnim implements AnimHandler {
        private static final int TILES_PER_FRAME = 16;
        private static final int DURATION = 7; // 8-1

        private final Pattern[] flower1Art; // Art_GhzFlower1 (32 tiles: 2 frames × 16)
        private final Pattern[] flower2Art; // Kos_EndFlowers offset 0 (32 tiles: 2 frames × 16)
        private int timer;
        private int frameCounter;

        EndingBigFlowerAnim(Pattern[] flower1Art, Pattern[] flower2Art) {
            this.flower1Art = flower1Art;
            this.flower2Art = flower2Art;
        }

        @Override
        public boolean tick(Level level, GraphicsManager gm) {
            if (timer > 0) {
                timer--;
                return false;
            }

            int frame = frameCounter & 1; // 2 frames
            frameCounter = frame + 1;
            timer = DURATION;

            applyFrame(level, gm, frame * TILES_PER_FRAME);
            return true;
        }

        @Override
        public void prime(Level level, GraphicsManager gm) {
            applyFrame(level, gm, 0);
        }

        @Override
        public int requiredPatternCount() {
            return Math.max(
                    Sonic1Constants.ARTTILE_GHZ_BIG_FLOWER_1 + TILES_PER_FRAME,
                    Sonic1Constants.ARTTILE_GHZ_BIG_FLOWER_2 + TILES_PER_FRAME);
        }

        @Override
        public void registerDestinations(BitSet destinations) {
            destinations.set(Sonic1Constants.ARTTILE_GHZ_BIG_FLOWER_1,
                    Sonic1Constants.ARTTILE_GHZ_BIG_FLOWER_1 + TILES_PER_FRAME);
            destinations.set(Sonic1Constants.ARTTILE_GHZ_BIG_FLOWER_2,
                    Sonic1Constants.ARTTILE_GHZ_BIG_FLOWER_2 + TILES_PER_FRAME);
        }

        private void applyFrame(Level level, GraphicsManager gm, int srcOffset) {
            int maxPatterns = level.getPatternCount();
            boolean canUpdate = gm != null && gm.isGlInitialized();

            // Dest 1: Art_GhzFlower1 → Big_Flower_1
            writeTiles(level, gm, flower1Art, srcOffset,
                    Sonic1Constants.ARTTILE_GHZ_BIG_FLOWER_1, maxPatterns, canUpdate);

            // Dest 2: Kos_EndFlowers → Big_Flower_2
            writeTiles(level, gm, flower2Art, srcOffset,
                    Sonic1Constants.ARTTILE_GHZ_BIG_FLOWER_2, maxPatterns, canUpdate);
        }

        @Override
        public com.openggf.game.rewind.snapshot.PatternAnimatorSnapshot.HandlerCounter captureCounters() {
            return new com.openggf.game.rewind.snapshot.PatternAnimatorSnapshot.HandlerCounter(
                    timer, frameCounter, 0);
        }

        @Override
        public void restoreCounters(com.openggf.game.rewind.snapshot.PatternAnimatorSnapshot.HandlerCounter hc) {
            timer = hc.slot0();
            frameCounter = hc.slot1();
        }

        private static void writeTiles(Level level, GraphicsManager gm,
                                        Pattern[] src, int srcOffset,
                                        int destBase, int maxPatterns, boolean canUpdate) {
            for (int i = 0; i < TILES_PER_FRAME; i++) {
                int srcIdx = srcOffset + i;
                int destIdx = destBase + i;
                if (srcIdx < 0 || srcIdx >= src.length) continue;
                if (destIdx < 0 || destIdx >= maxPatterns) continue;

                Pattern dest = level.getPattern(destIdx);
                dest.copyFrom(src[srcIdx]);
                if (canUpdate) {
                    gm.updatePatternTexture(dest, destIdx);
                }
            }
        }
    }

    // ===== SBZ smoke puff animation =====

    /**
     * Replicates the SBZ smoke puff behavior from AniArt_SBZ.
     *
     * <p>The animation cycle is:
     * <ol>
     *   <li>Show 7 smoke frames (frames 1-7 of the counter, art frames 0-6)</li>
     *   <li>On frame 0, show blank tiles and start a long interval wait</li>
     *   <li>During the interval, no animation occurs</li>
     * </ol>
     *
     * <p>The "blank" state uses the first 6 tiles of the smoke art repeated
     * to fill the 12-tile destination, matching the original behavior.
     */
    private static class SmokePuffAnim implements AnimHandler {
        private final Pattern[] artPatterns;
        private final int destTileIndex;
        private final int tilesPerFrame;
        private final int frameDuration;
        private final int intervalDuration;
        private int frameTimer;
        private int intervalTimer;
        private int frameCounter;

        SmokePuffAnim(Pattern[] artPatterns, int destTileIndex, int tilesPerFrame,
                       int frameDuration, int intervalDuration) {
            this.artPatterns = artPatterns;
            this.destTileIndex = destTileIndex;
            this.tilesPerFrame = tilesPerFrame;
            this.frameDuration = frameDuration;
            this.intervalDuration = intervalDuration;
            // Start in interval wait (smoke not visible initially)
            this.frameTimer = 0;
            this.intervalTimer = intervalDuration;
            this.frameCounter = 0;
        }

        @Override
        public boolean tick(Level level, GraphicsManager gm) {
            if (artPatterns.length == 0) return false;

            // If in interval wait, count down
            if (intervalTimer > 0) {
                intervalTimer--;
                return false;
            }

            // Decrement frame timer
            if (frameTimer > 0) {
                frameTimer--;
                return false;
            }

            // Advance frame
            int frame = frameCounter & 7; // 8-step counter (0-7)
            frameCounter = frame + 1;
            frameTimer = frameDuration;

            if (frame == 0) {
                // Frame 0 = blank; start interval wait
                intervalTimer = intervalDuration;
                applyClearSky(level, gm);
            } else {
                // Frames 1-7 → art frames 0-6
                int artOffset = (frame - 1) * tilesPerFrame;
                applyFrame(level, gm, artOffset);
            }
            return true;
        }

        @Override
        public void prime(Level level, GraphicsManager gm) {
            // Start with clear sky
            applyClearSky(level, gm);
        }

        @Override
        public int requiredPatternCount() {
            return destTileIndex + tilesPerFrame;
        }

        @Override
        public void registerDestinations(BitSet destinations) {
            destinations.set(destTileIndex, destTileIndex + tilesPerFrame);
        }

        private void applyFrame(Level level, GraphicsManager gm, int srcTileOffset) {
            int maxPatterns = level.getPatternCount();
            boolean canUpdateTextures = gm != null && gm.isGlInitialized();
            for (int i = 0; i < tilesPerFrame; i++) {
                int srcIndex = srcTileOffset + i;
                int destIndex = destTileIndex + i;
                if (srcIndex < 0 || srcIndex >= artPatterns.length) continue;
                if (destIndex < 0 || destIndex >= maxPatterns) continue;

                Pattern dest = level.getPattern(destIndex);
                dest.copyFrom(artPatterns[srcIndex]);
                if (canUpdateTextures) {
                    gm.updatePatternTexture(dest, destIndex);
                }
            }
        }

        @Override
        public com.openggf.game.rewind.snapshot.PatternAnimatorSnapshot.HandlerCounter captureCounters() {
            // slot0=frameTimer, slot1=intervalTimer, slot2=frameCounter
            return new com.openggf.game.rewind.snapshot.PatternAnimatorSnapshot.HandlerCounter(
                    frameTimer, intervalTimer, frameCounter);
        }

        @Override
        public void restoreCounters(com.openggf.game.rewind.snapshot.PatternAnimatorSnapshot.HandlerCounter hc) {
            frameTimer = hc.slot0();
            intervalTimer = hc.slot1();
            frameCounter = hc.slot2();
        }

        /**
         * Fill destination with the first half of the smoke art repeated.
         * This matches the original: first 6 tiles loaded, then a1 reset and
         * another 6 tiles loaded from the start of Art_SbzSmoke.
         */
        private void applyClearSky(Level level, GraphicsManager gm) {
            int maxPatterns = level.getPatternCount();
            boolean canUpdateTextures = gm != null && gm.isGlInitialized();
            int half = tilesPerFrame / 2;
            for (int i = 0; i < tilesPerFrame; i++) {
                int srcIndex = i % half; // wraps at half to duplicate first 6 tiles
                int destIndex = destTileIndex + i;
                if (srcIndex >= artPatterns.length) continue;
                if (destIndex < 0 || destIndex >= maxPatterns) continue;

                Pattern dest = level.getPattern(destIndex);
                dest.copyFrom(artPatterns[srcIndex]);
                if (canUpdateTextures) {
                    gm.updatePatternTexture(dest, destIndex);
                }
            }
        }
    }

    // --- RewindSnapshottable<PatternAnimatorSnapshot> ---

    @Override
    public String key() {
        return "pattern-animator";
    }

    @Override
    public com.openggf.game.rewind.snapshot.PatternAnimatorSnapshot capture() {
        com.openggf.game.rewind.snapshot.PatternAnimatorSnapshot.HandlerCounter[] hc =
                new com.openggf.game.rewind.snapshot.PatternAnimatorSnapshot.HandlerCounter[handlers.size()];
        for (int i = 0; i < handlers.size(); i++) {
            hc[i] = handlers.get(i).captureCounters();
        }
        return new com.openggf.game.rewind.snapshot.PatternAnimatorSnapshot(
                new com.openggf.game.rewind.snapshot.PatternAnimatorSnapshot.ScriptCounter[0],
                hc,
                capturePublishedPatterns());
    }

    @Override
    public void restore(com.openggf.game.rewind.snapshot.PatternAnimatorSnapshot snap) {
        ByteBuffer publication = restorePaletteAndReadPublication(snap.extra());
        com.openggf.game.rewind.snapshot.PatternAnimatorSnapshot.HandlerCounter[] hc = snap.handlerCounters();
        int restoreCount = Math.min(hc.length, handlers.size());
        for (int i = 0; i < restoreCount; i++) {
            handlers.get(i).restoreCounters(hc[i]);
        }
        if (publication != null) {
            GraphicsManager graphics = GameServices.graphics();
            boolean upload = graphics.isGlInitialized();
            // Presentation probes also restore this publication during ordinary gameplay.
            boolean batch = PatternAtlasInternalAccess.beginEmbeddedBatch(graphics);
            try {
                while (publication.hasRemaining()) {
                    int tile = publication.getInt();
                    Pattern destination = level.getPattern(tile);
                    for (int y = 0; y < Pattern.PATTERN_HEIGHT; y++)
                        for (int x = 0; x < Pattern.PATTERN_WIDTH; x++)
                            destination.setPixel(x, y, publication.get());
                    if (upload) graphics.updatePatternTexture(destination, tile);
                }
            } finally {
                if (batch) graphics.endPatternAtlasBatch();
            }
        }
    }

    private byte[] capturePublishedPatterns() {
        byte[] palette = paletteCycler == null ? null : paletteCycler.captureCyclerState();
        ByteBuffer out = ByteBuffer.allocate(publicationBytes() + (palette == null ? 0 : palette.length));
        out.putInt(publishedDestinations.cardinality());
        for (int tile = publishedDestinations.nextSetBit(0); tile >= 0;
             tile = publishedDestinations.nextSetBit(tile + 1)) {
            out.putInt(tile);
            level.getPattern(tile).copyInto(out.array(), out.position());
            out.position(out.position() + Pattern.PATTERN_SIZE_IN_MEM);
        }
        if (palette != null) out.put(palette);
        return out.array();
    }

    private int publicationBytes() {
        return Integer.BYTES + publishedDestinations.cardinality() * (Integer.BYTES + Pattern.PATTERN_SIZE_IN_MEM);
    }

    private ByteBuffer restorePaletteAndReadPublication(byte[] bytes) {
        // AniArt timers can still be positive after restore. Keep the actual last
        // published tiles, rather than advancing/reconstructing a future frame.
        if (bytes == null) return null; // Older process-local counter-only snapshot.
        if (bytes.length >= Integer.BYTES && ByteBuffer.wrap(bytes).getInt() == Sonic1PaletteCycler.CLOCKS_ONLY) {
            if (paletteCycler != null) paletteCycler.restoreCyclerState(bytes);
            return null;
        }
        int expectedLength = publicationBytes();
        if (bytes.length < expectedLength || (paletteCycler == null && bytes.length != expectedLength))
            throw new IllegalArgumentException("Invalid S1 animated pattern publication shape");
        ByteBuffer in = ByteBuffer.wrap(bytes);
        if (in.getInt() != publishedDestinations.cardinality())
            throw new IllegalArgumentException("Invalid S1 animated pattern publication count");
        for (int tile = publishedDestinations.nextSetBit(0); tile >= 0;
             tile = publishedDestinations.nextSetBit(tile + 1)) {
            if (in.getInt() != tile)
                throw new IllegalArgumentException("Invalid S1 animated pattern publication destination");
            in.position(in.position() + Pattern.PATTERN_SIZE_IN_MEM);
        }
        // Validate all destinations and the complete palette payload before
        // writing a single timer or tile. The cycler validates before mutation.
        if (paletteCycler != null) {
            paletteCycler.restoreCyclerState(java.util.Arrays.copyOfRange(bytes, expectedLength, bytes.length));
        }
        return in.limit(expectedLength).position(Integer.BYTES);
    }
}
