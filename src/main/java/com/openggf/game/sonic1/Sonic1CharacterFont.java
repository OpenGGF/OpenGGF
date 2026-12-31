package com.openggf.game.sonic1;

import com.openggf.data.Rom;
import com.openggf.game.CharacterPresentation.Image;
import com.openggf.game.presentation.CharacterNameComposer;
import com.openggf.game.sonic1.constants.Sonic1Constants;
import com.openggf.util.PatternDecompressor;
import java.io.IOException;
import java.util.*;

/** Native Title Cards.nem alphabet, including the unused K and U. */
public final class Sonic1CharacterFont {
    private static final String LETTERS = "ABCDEFGHIKLMNOPRSTUYZ";
    private static final int[] OFFSETS = {0,4,8,12,16,20,24,28,32,34,38,42,46,50,54,58,62,66,70,74,78};

    static int titleColumns(int letter) {
        return letter == 'I' ? 1 : 2;
    }

    static int titleTile(char letter) {
        return OFFSETS[LETTERS.indexOf(letter)];
    }

    private Sonic1CharacterFont() { }
    public static Map<Character, Image> title(Rom rom) throws IOException {
        var tiles = PatternDecompressor.nemesis(rom,
                Sonic1RomProfile.resolve(rom, Sonic1Constants.ART_NEM_TITLE_CARD_ADDR));
        var glyphs = new LinkedHashMap<Character, Image>();
        for (char letter : LETTERS.toCharArray()) {
            int columns = titleColumns(letter);
            glyphs.put(letter, CharacterNameComposer.extract(tiles, titleTile(letter), columns, 2,
                    0, 0, columns * 8, 16));
        }
        return Map.copyOf(glyphs);
    }
    /** The upper row of the native life-counter name cell; no large-font substitutions. */
    public static Map<Character, Image> hud(Rom rom) throws IOException {
        var glyphs = new LinkedHashMap<Character, Image>();
        var sonic = PatternDecompressor.nemesis(rom,
                Sonic1RomProfile.resolve(rom, Sonic1Constants.ART_NEM_LIFE_ICON_ADDR));
        com.openggf.game.presentation.HudNameFont.collect(glyphs, sonic, "SONIC", 0, 7, 14, 21, 25, 32);
        return Map.copyOf(glyphs);
    }

}
