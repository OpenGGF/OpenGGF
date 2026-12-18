package com.openggf.game.sonic2;

import com.openggf.data.Rom;
import com.openggf.data.RomByteReader;
import com.openggf.game.CharacterPresentation.Image;
import com.openggf.game.internal.NativeLetteringSource;
import com.openggf.game.internal.NativeLetteringSource.Face;
import com.openggf.game.presentation.CharacterNameComposer;
import com.openggf.game.sonic2.constants.Sonic2Constants;
import com.openggf.level.Pattern;
import com.openggf.util.PatternDecompressor;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Sonic 2's own lettering, decoded from the ROM for mod overlays.
 * <ul>
 * <li>MENU: ArtNem_FontStuff (s2.asm:90578), the 8x8 standard font of the level select, options
 * and 2P results. Its tile order is the menu charset (s2.asm:4677-4682): digits from 0, then
 * {@code *}, the copyright sign (mapped to {@code @}), {@code :}, {@code .}, then A-Z.</li>
 * <li>TITLE_CARD: the large title-card letters of LoadTitleCard0 (see {@link Sonic2CharacterFont#title}).</li>
 * <li>HUD_DIGITS: Art_Hud (s2.asm:88564), 8x16 counter digits stored as top/bottom tile pairs, then the colon.</li>
 * <li>HUD_LABELS: ArtNem_HUD (s2.asm:90530), the 8x16 letters of SCORE, TIME and RINGS, in the
 * pair order the HUD mappings use (S C O R . I N G T . M E).</li>
 * </ul>
 */
final class Sonic2NativeLettering implements NativeLetteringSource {
    static final Sonic2NativeLettering INSTANCE = new Sonic2NativeLettering();
    private static final String MENU_CHARS = "0123456789*@:.ABCDEFGHIJKLMNOPQRSTUVWXYZ";
    private static final String HUD_LABEL_PAIRS = "SCOR\0INGT\0ME";

    private Sonic2NativeLettering() { }

    @Override
    public Map<Character, Image> glyphs(Rom rom, Face face) throws IOException {
        return switch (face) {
            case MENU -> {
                Pattern[] tiles = PatternDecompressor.nemesis(rom, Sonic2Constants.ART_NEM_FONT_STUFF_ADDR);
                var glyphs = new LinkedHashMap<Character, Image>();
                for (int i = 0; i < MENU_CHARS.length(); i++) {
                    glyphs.put(MENU_CHARS.charAt(i), CharacterNameComposer.extract(tiles, i, 1, 1, 0, 0, 8, 8));
                }
                yield Map.copyOf(glyphs);
            }
            case TITLE_CARD -> Sonic2CharacterFont.title(rom);
            case HUD_DIGITS -> {
                Pattern[] tiles = PatternDecompressor.uncompressed(RomByteReader.fromRom(rom),
                        Sonic2Constants.ART_UNC_HUD_NUMBERS_ADDR, Sonic2Constants.ART_UNC_HUD_NUMBERS_SIZE);
                var glyphs = new LinkedHashMap<Character, Image>();
                for (int digit = 0; digit < 10; digit++) {
                    glyphs.put((char) ('0' + digit), CharacterNameComposer.extract(tiles, digit * 2, 1, 2, 0, 0, 8, 16));
                }
                glyphs.put(':', CharacterNameComposer.extract(tiles, 20, 1, 2, 0, 0, 8, 16));
                yield Map.copyOf(glyphs);
            }
            case HUD_LABELS -> {
                Pattern[] tiles = PatternDecompressor.nemesis(rom, Sonic2Constants.ART_NEM_HUD_ADDR);
                var glyphs = new LinkedHashMap<Character, Image>();
                for (int pair = 0; pair < HUD_LABEL_PAIRS.length(); pair++) {
                    char c = HUD_LABEL_PAIRS.charAt(pair);
                    if (c != 0) glyphs.put(c, CharacterNameComposer.extract(tiles, pair * 2, 1, 2, 0, 0, 8, 16));
                }
                yield Map.copyOf(glyphs);
            }
        };
    }

    /** Sonic2HudStaticArtFactory's native layout: labels on line 1, everything else on line 0. */
    @Override
    public int paletteLine(Face face) {
        return face == Face.HUD_LABELS ? 1 : 0;
    }
}
