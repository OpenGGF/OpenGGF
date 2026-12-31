package com.openggf.game.soniccd.objects.art;

import com.openggf.game.*;
import com.openggf.game.presentation.CharacterNameComposer;
import com.openggf.game.presentation.StageCharacterPresentation;
import com.openggf.sprites.managers.SpriteManager;
import com.openggf.level.objects.ObjectSpriteSheet;
import com.openggf.level.render.SpriteMappingFrame;
import com.openggf.level.render.SpriteMappingPiece;
import java.io.IOException;
import java.util.*;

/**
 * CD's results header owns five SONIC pieces followed by the native message. Keep all lettering
 * in CD's results palette. Donor title cards can include their own opaque background.
 */
public final class CdDonorNames {
    /** The results name cell: SONIC is four 16-pixel letters and the 8-pixel I. */
    private static final int NAME_CELL = 72;

    /**
     * Results letters by tile, relative to the results art (scddisasm
     * src/Level/_Objects/Results/Data/Mappings.asm):
     * MapSpr_ResultsBadHeader ("SONIC GOT", Results/Data/Mappings.asm:38-48),
     * MapSpr_ResultsBadAct1 ("THROUGH", Results/Data/Mappings.asm:50-62),
     * MapSpr_ResultsGoodHeader ("SONIC MADE A GOOD", Results/Data/Mappings.asm:92-108) and
     * MapSpr_ResultsGoodAct1 ("FUTURE IN", Results/Data/Mappings.asm:110-123).
     * Each letter is a 2x2 tile piece, except the 1x2 I.
     */
    private static final Map<Character, Integer> LETTER_TILES = Map.ofEntries(
            Map.entry('S', 0x00), Map.entry('O', 0x04), Map.entry('N', 0x08), Map.entry('I', 0x0C),
            Map.entry('C', 0x0E), Map.entry('G', 0x12), Map.entry('T', 0x16), Map.entry('H', 0x1A),
            Map.entry('R', 0x1E), Map.entry('U', 0x22), Map.entry('M', 0x36), Map.entry('A', 0x3A),
            Map.entry('D', 0x3E), Map.entry('E', 0x42), Map.entry('F', 0x46));

    // After the five native frames (header, counters and three acts).
    private static final int TAILS_HEADER = 5;
    private static final int KNUCKLES_HEADER = 6;

    private CdDonorNames() { }

    /** The act may have loaded before a Heroes handover. Keep the native row state at frame zero. */
    public static int header(ObjectSpriteSheet sheet, SpriteManager sprites) {
        if (sheet == null || sheet.getFrameCount() <= KNUCKLES_HEADER || sprites == null) return 0;
        var player = sprites.getMainPlayable();
        if (player == null) return 0;
        if (CharacterKey.TAILS.equals(player.characterKey())) return TAILS_HEADER;
        if (CharacterKey.KNUCKLES.equals(player.characterKey())) return KNUCKLES_HEADER;
        return 0;
    }

    public static ObjectSpriteSheet results(ObjectSpriteSheet sheet) throws IOException {
        var definition = StageCharacterPresentation.activeDefinition();
        if (definition == null) {
            if (!CrossGameFeatureInternalAccess.anyDonatedArt()) return sheet;
            var letters = font(sheet);
            var extra = missingLetters(sheet, letters);
            var tails = CharacterNameComposer.compose("TAILS", letters, extra, 0);
            var knuckles = CharacterNameComposer.compose("KNUCKLES", letters, extra, 0);
            var variants = withName(sheet, tails.image(), true);
            return withName(variants, knuckles.image(), true);
        }
        var presentation = StageCharacterPresentation.presentation(definition, GameId.SCD);
        if (presentation == null || presentation.displayName() == null) return sheet;
        var name = CharacterNameComposer.composeToWidth(presentation.displayName(), font(sheet),
                presentation.supplementaryGlyphs().getOrDefault(new CharacterPresentation.Font(
                        CharacterPresentation.Host.SCD, CharacterPresentation.Style.RESULTS), Map.of()), NAME_CELL);
        // A name the disc and the creator cannot spell keeps the native header.
        if (!name.complete() || name.image().height() > 16) return sheet;
        return withName(sheet, name.image(), false);
    }

    /** CD's results letters, read from the loaded results art. */
    static Map<Character, CharacterPresentation.Image> font(ObjectSpriteSheet sheet) {
        var patterns = sheet.getPatterns();
        var font = new HashMap<Character, CharacterPresentation.Image>();
        LETTER_TILES.forEach((letter, tile) -> {
            int columns = letter == 'I' ? 1 : 2;
            if (tile + columns * 2 > patterns.length) return;
            font.put(letter, CharacterNameComposer.extract(patterns, tile, columns, 2, 0, 0, columns * 8, 16));
        });
        return Map.copyOf(font);
    }

    /** CD has no K or L in its results bank. Both use the upright from I, with the foot of E
     * for L and the diagonal from Zone's Z (tile $26) turned back on itself for K. */
    private static Map<Character, CharacterPresentation.Image> missingLetters(ObjectSpriteSheet sheet,
            Map<Character, CharacterPresentation.Image> letters) {
        byte[] upright = letters.get('I').pixels();
        byte[] foot = letters.get('E').pixels();
        byte[] diagonal = CharacterNameComposer.extract(sheet.getPatterns(), 0x26, 2, 2, 0, 0, 16, 16).pixels();
        byte[] k = new byte[16 * 16];
        byte[] l = new byte[16 * 16];
        for (int y = 0; y < 16; y++) {
            System.arraycopy(upright, y * 8 + 2, k, y * 16, 5);
            System.arraycopy(upright, y * 8 + 2, l, y * 16, 5);
        }
        System.arraycopy(foot, 12 * 16, l, 12 * 16, 4 * 16);
        // Z's sloping stroke spans rows 5..11. Join the two arms at row 8.
        for (int y = 2; y <= 14; y++) {
            int distance = Math.abs(y - 8);
            int x = 3 + distance;
            System.arraycopy(diagonal, (11 - distance) * 16 + x - 2, k, y * 16 + x, 7);
        }
        System.arraycopy(foot, 15 * 16 + 9, k, 15 * 16 + 9, 7);
        return Map.of('K', new CharacterPresentation.Image(16, 16, k),
                'L', new CharacterPresentation.Image(16, 16, l));
    }

    private static ObjectSpriteSheet withName(ObjectSpriteSheet sheet, CharacterPresentation.Image image,
            boolean alternate) {
        // Creator names retain their original 72-pixel cell and supplementary glyphs.
        if (!alternate && image.width() > NAME_CELL) {
            byte[] pixels = new byte[NAME_CELL * image.height()];
            byte[] source = image.pixels();
            for (int y = 0; y < image.height(); y++)
                for (int x = 0; x < NAME_CELL; x++)
                    pixels[y * NAME_CELL + x] = source[y * image.width() + x * image.width() / NAME_CELL];
            image = new CharacterPresentation.Image(NAME_CELL, image.height(), pixels);
        }
        var tiles = CharacterNameComposer.tiles(image);
        var original = sheet.getPatterns();
        var combined = Arrays.copyOf(original, original.length + tiles.length);
        System.arraycopy(tiles, 0, combined, original.length, tiles.length);
        var frame = sheet.getFrame(0).pieces();
        var last = frame.get(4);
        // Preserve the centre of the header. KNUCKLES MADE A GOOD spans 312 pixels at full size.
        int shift = alternate ? (image.width() - NAME_CELL) / 2 : 0;
        int right = last.xOffset() + last.widthTiles() * 8 + shift;
        int columns = (image.width() + 7) / 8;
        int rows = (image.height() + 7) / 8;
        var pieces = new ArrayList<SpriteMappingPiece>();
        for (int x = 0; x < columns; x += 4)
            pieces.add(new SpriteMappingPiece(right - image.width() + x * 8, last.yOffset(),
                    Math.min(4, columns - x), rows, original.length + x * rows,
                    false, false, last.paletteIndex(), last.priority()));
        for (var p : frame.subList(5, frame.size())) {
            pieces.add(shift == 0 ? p : new SpriteMappingPiece(p.xOffset() + shift, p.yOffset(),
                    p.widthTiles(), p.heightTiles(), p.tileIndex(), p.hFlip(), p.vFlip(), p.paletteIndex(), p.priority()));
        }
        var frames = new ArrayList<SpriteMappingFrame>();
        for (int i = 0; i < sheet.getFrameCount(); i++) frames.add(sheet.getFrame(i));
        if (alternate) frames.add(new SpriteMappingFrame(pieces));
        else frames.set(0, new SpriteMappingFrame(pieces));
        return new ObjectSpriteSheet(combined, frames, sheet.getPaletteIndex(), sheet.getFrameDelay());
    }
}
