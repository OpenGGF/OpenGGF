package com.openggf.game.soniccd.objects.art;

import com.openggf.game.*;
import com.openggf.game.presentation.CharacterNameComposer;
import com.openggf.game.presentation.StageCharacterPresentation;
import com.openggf.game.session.ActiveGameplayTeamResolver;
import com.openggf.level.objects.ObjectSpriteSheet;
import com.openggf.level.render.SpriteMappingFrame;
import com.openggf.level.render.SpriteMappingPiece;
import java.io.IOException;
import java.util.*;

/**
 * CD's results header owns five SONIC pieces, followed by the unchanged native message. A donor
 * names its character in its own lettering; a creator character is spelled in CD's results letters,
 * with the creator's supplementary glyphs only for letters the disc does not draw.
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

    private CdDonorNames() { }

    public static ObjectSpriteSheet results(ObjectSpriteSheet sheet) throws IOException {
        var definition = StageCharacterPresentation.activeDefinition();
        // Borrowing Data Select also loads stage art for the previews. Only a stock
        // character has a name in the donor font. Creator keys include the owner ID.
        if (definition == null && CrossGameFeatureInternalAccess.mainArt() != null) return donorResults(sheet);
        var presentation = StageCharacterPresentation.presentation(definition, GameId.SCD);
        if (presentation == null || presentation.displayName() == null) return sheet;
        var name = CharacterNameComposer.composeToWidth(presentation.displayName(), font(sheet),
                presentation.supplementaryGlyphs().getOrDefault(new CharacterPresentation.Font(
                        CharacterPresentation.Host.SCD, CharacterPresentation.Style.RESULTS), Map.of()), NAME_CELL);
        // A name the disc and the creator cannot spell keeps the native header.
        if (!name.complete() || name.image().height() > 16) return sheet;
        return replaceName(sheet, name.image());
    }

    /** CD's results letters, read from the loaded results art. */
    static Map<Character, CharacterPresentation.Image> font(ObjectSpriteSheet sheet) {
        var patterns = sheet.getPatterns();
        var font = new HashMap<Character, CharacterPresentation.Image>();
        LETTER_TILES.forEach((letter, tile) -> {
            int columns = letter == 'I' ? 1 : 2;
            if (tile + columns * 2 > patterns.length) return;
            byte[] pixels = new byte[columns * 8 * 16];
            for (int column = 0; column < columns; column++)
                for (int row = 0; row < 2; row++) {
                    var pattern = patterns[tile + column * 2 + row];
                    for (int y = 0; y < 8; y++) for (int x = 0; x < 8; x++)
                        pixels[(row * 8 + y) * columns * 8 + column * 8 + x] = pattern.getPixel(x, y);
                }
            font.put(letter, new CharacterPresentation.Image(columns * 8, 16, pixels));
        });
        return Map.copyOf(font);
    }

    private static ObjectSpriteSheet donorResults(ObjectSpriteSheet sheet) throws IOException {
        String character = ActiveGameplayTeamResolver.resolveMainCharacterCode(GameServices.configuration());
        if ("sonic".equals(character)) return sheet;
        var name = CharacterNameComposer.compose(character.toUpperCase(Locale.ROOT),
                CrossGameFeatureInternalAccess.nameFont(CrossGameFeatureInternalAccess.mainArt()), Map.of(), 0);
        if (!name.complete()) throw new IOException("Donor cannot draw results name: " + character);
        return replaceName(sheet, name.image());
    }

    private static ObjectSpriteSheet replaceName(ObjectSpriteSheet sheet, CharacterPresentation.Image image) {
        // The native good-future header fills the screen; retain its 72-pixel name cell.
        // Resample only replacement lettering, never extend the fixed native message offscreen.
        if (image.width() > NAME_CELL) {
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
        int right = last.xOffset() + last.widthTiles() * 8;
        int columns = (image.width() + 7) / 8;
        int rows = (image.height() + 7) / 8;
        var pieces = new ArrayList<SpriteMappingPiece>();
        for (int x = 0; x < columns; x += 4)
            pieces.add(new SpriteMappingPiece(right - image.width() + x * 8, last.yOffset(),
                    Math.min(4, columns - x), rows, original.length + x * rows,
                    false, false, last.paletteIndex(), last.priority()));
        pieces.addAll(frame.subList(5, frame.size()));
        var frames = new ArrayList<SpriteMappingFrame>();
        for (int i = 0; i < sheet.getFrameCount(); i++) frames.add(i == 0 ? new SpriteMappingFrame(pieces) : sheet.getFrame(i));
        return new ObjectSpriteSheet(combined, frames, sheet.getPaletteIndex(), sheet.getFrameDelay());
    }
}
