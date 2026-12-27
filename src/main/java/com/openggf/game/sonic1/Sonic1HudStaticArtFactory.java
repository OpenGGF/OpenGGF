package com.openggf.game.sonic1;

import static com.openggf.game.sonic1.Sonic1RomProfile.resolve;

import com.openggf.data.RomByteReader;
import com.openggf.game.internal.HudSatLayout;
import com.openggf.level.Palette;
import com.openggf.level.Pattern;
import com.openggf.level.objects.HudStaticArt;
import com.openggf.level.objects.HudStaticArtFactory;
import com.openggf.level.objects.HudStaticArtFactory.Layout;
import com.openggf.level.render.SpriteMappingFrame;
import com.openggf.level.render.SpriteMappingPiece;
import com.openggf.level.render.SpriteMappingPieces;

import java.util.List;

public final class Sonic1HudStaticArtFactory {
    /** Map_HUD / Map_HUD_internal, World REV01; byte counts and five-byte pieces. */
    private static final int HUD_SAT_MAPPING_ADDR = 0x1CD6A;
    private static final Layout LAYOUT = new Layout(0, 0, 0, true);

    private Sonic1HudStaticArtFactory() {
    }

    public static HudStaticArt create(Pattern[] textPatterns, Pattern[] livesPatterns) {
        return HudStaticArtFactory.create(textPatterns, livesPatterns, LAYOUT);
    }

    static HudStaticArt create(Pattern[] textPatterns, Pattern[] livesPatterns, HudSatLayout mapping,
                               int facePalette) {
        HudStaticArt common = create(textPatterns, livesPatterns);
        if (common == null || mapping == null) {
            return common;
        }
        // Map_HUD_internal (docs/s1disasm/_maps/HUD.asm:4-19) uses distinct
        // glyphs for the I in TIME and RINGS, and a separate R from SCORE.
        SpriteMappingFrame normal = mapping.frame(false, false, false);
        SpriteMappingFrame time = labelRow(normal, -0x70, 32);
        SpriteMappingFrame rings = labelRow(normal, -0x60, 40);
        SpriteMappingFrame lives = common.livesFrame();
        if (facePalette != 0) {
            var face = lives.pieces().getFirst();
            lives = new SpriteMappingFrame(List.of(SpriteMappingPieces.withAttributes(face, face.tileIndex(),
                    face.hFlip(), face.vFlip(), facePalette, face.priority()), lives.pieces().getLast()));
        }
        return new HudStaticArt(common.patterns(), common.scoreFrame(), common.debugScoreFrame(),
                time, time, rings, rings, lives);
    }

    static void installTails(Pattern[] lives, Pattern[] donor, boolean s3k) {
        // Both donors store a 2x2 face on the character palette followed by a 4x2
        // name and counter on HUD line 1. Keep S1's lower row (multiply sign and digits).
        System.arraycopy(donor, 0, lives, 0, 4);
        int yellow = s3k ? 5 : 12;
        for (int tile = 4; tile < 12; tile += 2) {
            Pattern name = donor[tile];
            for (int y = 0; y < Pattern.PATTERN_HEIGHT; y++) {
                for (int x = 0; x < Pattern.PATTERN_WIDTH; x++) {
                    int colour = name.getPixel(x, y);
                    if (colour == 0) continue;
                    // S1 uses yellow 15, white 6 and black 1. S3K adds a white highlight.
                    int ink = colour == yellow ? 15 : (s3k && colour == 1 ? 6 : 1);
                    name.setPixel(x, y, (byte) ink);
                }
            }
            lives[tile] = name;
        }
    }

    private static SpriteMappingFrame labelRow(SpriteMappingFrame frame, int y, int width) {
        return new SpriteMappingFrame(frame.pieces().stream()
                .filter(piece -> piece.yOffset() == y && piece.xOffset() < width)
                .map(piece -> new SpriteMappingPiece(piece.xOffset(), 0, piece.widthTiles(), piece.heightTiles(),
                        piece.tileIndex(), piece.hFlip(), piece.vFlip(), piece.paletteIndex()))
                .toList());
    }

    static HudSatLayout loadSatLayout(RomByteReader reader) {
        return new HudSatLayout(S1SpriteDataLoader.loadMappingFrames(reader, resolve(reader, HUD_SAT_MAPPING_ADDR), 4));
    }

    static Palette createKnucklesLivesPalette(Palette basePalette) {
        if (basePalette == null) {
            return null;
        }
        Palette override = basePalette.deepCopy();
        setColor(override, 12, 255, 73, 109);
        setColor(override, 13, 219, 0, 36);
        setColor(override, 14, 109, 0, 36);
        return override;
    }

    static void copyPatternPair(Pattern[] dest, int destIndex, Pattern[] src, int srcIndex) {
        if (src == null || srcIndex < 0 || srcIndex + 1 >= src.length) {
            return;
        }
        if (destIndex < 0 || destIndex + 1 >= dest.length) {
            return;
        }
        if (dest[destIndex] == null) {
            dest[destIndex] = new Pattern();
        }
        if (dest[destIndex + 1] == null) {
            dest[destIndex + 1] = new Pattern();
        }
        dest[destIndex].copyFrom(src[srcIndex]);
        dest[destIndex + 1].copyFrom(src[srcIndex + 1]);
    }

    private static void setColor(Palette palette, int index, int r, int g, int b) {
        Palette.Color color = palette.getColor(index);
        color.r = (byte) r;
        color.g = (byte) g;
        color.b = (byte) b;
    }
}
