package com.openggf.game.sonic3k;

import com.openggf.data.Rom;
import com.openggf.data.RomByteReader;
import com.openggf.data.RomChannel;
import com.openggf.data.compression.NemesisReader;
import com.openggf.game.sonic3k.constants.Sonic3kConstants;
import com.openggf.level.Pattern;
import com.openggf.level.rings.RingMappingFrames;
import com.openggf.level.rings.RingSpriteSheet;
import com.openggf.util.PatternDecompressor;

import java.io.IOException;

/**
 * Loads ring art and mapping frames for Sonic 3&amp;K.
 *
 * <p>S3K ring mappings come from the ROM ({@code Map - Ring.asm}):
 * <ul>
 *   <li>Frames 0-3: spin animation (front, angled, edge, angled-mirrored)</li>
 *   <li>Frames 4-7: sparkle animation (collection effect)</li>
 * </ul>
 *
 * <p>Art is Nemesis-compressed at {@link Sonic3kConstants#ART_NEM_RING_HUD_TEXT_ADDR}.
 * Only the first 14 patterns (tiles 0-13) are ring sprite data; the remainder
 * is HUD/text art that we discard.
 * Palette index 1 (same as Sonic 1/2).
 */
public class Sonic3kRingArt {

    private static final int RING_PALETTE_INDEX = 1;
    private static final int RING_FRAME_DELAY = 8;
    private static final int SPIN_FRAME_COUNT = 4;
    // Ani_RingSparkle (sonic3k.asm:35884-35887) feeds both the bouncing
    // ring at loc_1A7D6 (sonic3k.asm:35705-35708) and the lightning pickup
    // at loc_1A920 (sonic3k.asm:35821-35826).
    private static final int ANI_RING_SPARKLE = 0x01A992;
    /** Number of 8x8 patterns used by ring sprite frames (tiles 0-13). */
    private static final int RING_PATTERN_COUNT = 14;

    private final Rom rom;
    private RingSpriteSheet cached;

    public Sonic3kRingArt(Rom rom) {
        this.rom = rom;
    }

    public RingSpriteSheet load() throws IOException {
        if (cached != null) {
            return cached;
        }

        var reader = RomByteReader.fromRom(rom);
        var mappings = S3kSpriteDataLoader.loadMappingFrames(reader, Sonic3kConstants.MAP_RING_ADDR);
        var sparkle = S3kSpriteDataLoader.loadAnimationSet(reader, ANI_RING_SPARKLE, 1).getScript(0);
        cached = RingMappingFrames.withSparkleScript(loadRingPatterns(), mappings, RING_PALETTE_INDEX,
                RING_FRAME_DELAY, SPIN_FRAME_COUNT, sparkle);
        return cached;
    }

    private Pattern[] loadRingPatterns() throws IOException {
        byte[] result;
        try (var channel = RomChannel.at(rom, Sonic3kConstants.ART_NEM_RING_HUD_TEXT_ADDR)) {
            result = NemesisReader.decompress(channel);
        }
        return PatternDecompressor.fromBytes(result, RING_PATTERN_COUNT);
    }

}
