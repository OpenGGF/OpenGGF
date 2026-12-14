package com.openggf.game.sonic3k;

import com.openggf.data.Rom;
import com.openggf.data.RomByteReader;
import com.openggf.game.internal.HudSatLayout;
import com.openggf.level.Pattern;
import com.openggf.level.objects.HudStaticArt;
import com.openggf.level.objects.HudStaticArtFactory;
import com.openggf.level.objects.HudStaticArtFactory.Layout;
import com.openggf.level.render.SpriteMappingFrame;
import com.openggf.level.render.SpriteMappingPiece;
import com.openggf.util.PatternDecompressor;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public final class Sonic3kHudStaticArtFactory {
    private static final Layout LAYOUT = new Layout(1, null, 1, false);

    private Sonic3kHudStaticArtFactory() {
    }

    static HudSatLayout.RaceTime raceTime(Rom rom) throws IOException {
        // PLC_42 (sonic3k.asm:199945-199951) points into the S3 half:
        // ArtNem_2PTime (s3.asm:119323-119325). Only the first $30 tiles
        // belong to the clock. Keep the campaign TIME label and live palette.
        var reader = RomByteReader.fromRom(rom);
        if (reader.size() <= 0x397570) return null;
        var tiles = PatternDecompressor.nemesis(rom, 0x397570, "competition clock");
        if (tiles.length < 0x30) return null;

        // loc_37C8E (sonic3k.asm:74753-74764) uses line 0. The stock label
        // replaces piece 0 of Map_2PTime / word_37E90 (sonic3k.asm:74910-74920).
        var pieces = S3kSpriteDataLoader.loadMappingFrames(reader, 0x37E8E, 1).getFirst().pieces();
        var digits = new ArrayList<SpriteMappingPiece>(10);
        // loc_37DD0 through loc_37E14 (sonic3k.asm:74850-74893) substitute
        // the Y, size and tile words from word_37E2A (sonic3k.asm:74895-74905).
        for (int i = 0; i < 10; i++) {
            int at = 0x37E2A + i * 4;
            int size = reader.readU8(at + 1);
            int tile = reader.readU16BE(at + 2);
            digits.add(new SpriteMappingPiece(0, (byte) reader.readU8(at),
                    ((size >> 2) & 3) + 1, (size & 3) + 1, tile & 0x7FF,
                    (tile & 0x800) != 0, (tile & 0x1000) != 0, (tile >> 13) & 3, true));
        }
        // Extend the single minute cell at the native seconds pitch for longer runs.
        int advance = pieces.get(4).xOffset() - pieces.get(3).xOffset();
        return new HudSatLayout.RaceTime(Arrays.copyOf(tiles, 0x30), digits, pieces.subList(1, 8), advance);
    }

    public static HudStaticArt create(Pattern[] textPatterns, Pattern[] livesPatterns) {
        HudStaticArt common = HudStaticArtFactory.create(textPatterns, livesPatterns, LAYOUT);
        // Map_HUD's TIME piece is four contiguous columns at tile $10.
        // The I at $12 differs from the RINGS I at $0A in the ROM blob.
        SpriteMappingFrame time = new SpriteMappingFrame(List.of(
                new SpriteMappingPiece(0, 0, 1, 2, 16, false, false, 1),
                new SpriteMappingPiece(8, 0, 1, 2, 18, false, false, 1),
                new SpriteMappingPiece(16, 0, 1, 2, 20, false, false, 1),
                new SpriteMappingPiece(24, 0, 1, 2, 22, false, false, 1)));
        // Map_HUD's RINGS row starts at tile $08; SCORE uses the distinct R at $06.
        // Both glyphs come from the same ROM bank, but differ at two native pixels.
        SpriteMappingFrame rings = new SpriteMappingFrame(List.of(
                new SpriteMappingPiece(0, 0, 1, 2, 8, false, false, 1),
                new SpriteMappingPiece(8, 0, 1, 2, 10, false, false, 1),
                new SpriteMappingPiece(16, 0, 1, 2, 12, false, false, 1),
                new SpriteMappingPiece(24, 0, 1, 2, 14, false, false, 1),
                new SpriteMappingPiece(32, 0, 1, 2, 0, false, false, 1)));
        return new HudStaticArt(common.patterns(), common.scoreFrame(), common.debugScoreFrame(),
                time, common.timeFlashFrame(), rings, common.ringsFlashFrame(),
                common.livesFrame());
    }
}
