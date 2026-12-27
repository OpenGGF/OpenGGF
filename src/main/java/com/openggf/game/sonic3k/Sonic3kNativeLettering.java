package com.openggf.game.sonic3k;

import com.openggf.data.Rom;
import com.openggf.data.RomByteReader;
import com.openggf.game.CharacterPresentation.Image;
import com.openggf.game.internal.NativeLetteringSource;
import com.openggf.game.presentation.CharacterNameComposer;
import com.openggf.game.sonic3k.constants.Sonic3kConstants;
import com.openggf.level.Pattern;
import com.openggf.util.PatternDecompressor;
import java.io.IOException;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Sonic 3 &amp; Knuckles' own lettering, decoded from the locked-on ROM for mod overlays and scenes.
 * <ul>
 * <li>MENU: ArtNem_S22POptions (sonic3k.asm:201007), the 8x8 font of the level select. Its tiles
 * follow the LEVELSELECT codepage: digits from 0, then {@code *}, the copyright sign (mapped to
 * {@code @}), {@code :}, {@code .}, then A-Z.</li>
 * <li>TITLE_CARD: the zone-name letters of every act title card plus "ZONE"
 * ({@link Sonic3kCharacterFont#title}); J, Q, W and X appear on no card and are absent.</li>
 * <li>HUD_DIGITS: ArtUnc_HUDDigits, 8x16 counter digits stored as top/bottom tile pairs, then the colon.</li>
 * <li>HUD_LABELS: the HUD letters after the 14 ring tiles of ArtNem_RingHUDText
 * (sonic3k.asm:202145), pairs S C O R R I N G T I M E; RINGS' R and I are used.</li>
 * </ul>
 * Map_HUD's pieces select palette line 1 ({@code $20} attribute, "Map - HUD.asm"); the title
 * card's select line 0, the player's line ({@code Pal_SonicTails}).
 */
public final class Sonic3kNativeLettering implements NativeLetteringSource {
    public static final Sonic3kNativeLettering INSTANCE = new Sonic3kNativeLettering();
    private static final String MENU_CHARS = "0123456789*@:.ABCDEFGHIJKLMNOPQRSTUVWXYZ";
    /** Ring tiles that precede the HUD letters in ArtNem_RingHUDText. */
    private static final int RING_TILES = 14;
    /** Letter to its 8x16 pair in the HUD letter bank (S C O R R I N G T I M E). */
    private static final String HUD_LABEL_PAIRS = "SCO\0RINGT\0ME";

    private Sonic3kNativeLettering() { }

    @Override
    public Map<Character, Image> glyphs(Rom rom, Face face) throws IOException {
        return switch (face) {
            case MENU -> {
                Pattern[] tiles = PatternDecompressor.nemesis(rom, Sonic3kConstants.ART_NEM_S22P_OPTIONS_ADDR);
                var glyphs = new LinkedHashMap<Character, Image>();
                for (int i = 0; i < MENU_CHARS.length() && i < tiles.length; i++) {
                    glyphs.put(MENU_CHARS.charAt(i), CharacterNameComposer.extract(tiles, i, 1, 1, 0, 0, 8, 8));
                }
                yield Map.copyOf(glyphs);
            }
            case TITLE_CARD -> Sonic3kCharacterFont.title(rom);
            case HUD_DIGITS -> {
                Pattern[] tiles = PatternDecompressor.uncompressed(RomByteReader.fromRom(rom),
                        Sonic3kConstants.ART_UNC_HUD_DIGITS_ADDR, Sonic3kConstants.ART_UNC_HUD_DIGITS_SIZE);
                var glyphs = new LinkedHashMap<Character, Image>();
                for (int digit = 0; digit < 10; digit++) {
                    glyphs.put((char) ('0' + digit), CharacterNameComposer.extract(tiles, digit * 2, 1, 2, 0, 0, 8, 16));
                }
                glyphs.put(':', CharacterNameComposer.extract(tiles, 20, 1, 2, 0, 0, 8, 16));
                yield Map.copyOf(glyphs);
            }
            case HUD_LABELS -> {
                Pattern[] bank = PatternDecompressor.nemesis(rom, Sonic3kConstants.ART_NEM_RING_HUD_TEXT_ADDR);
                Pattern[] tiles = Arrays.copyOfRange(bank, RING_TILES, bank.length);
                var glyphs = new LinkedHashMap<Character, Image>();
                for (int pair = 0; pair < HUD_LABEL_PAIRS.length(); pair++) {
                    char c = HUD_LABEL_PAIRS.charAt(pair);
                    if (c != 0) glyphs.put(c, CharacterNameComposer.extract(tiles, pair * 2, 1, 2, 0, 0, 8, 16));
                }
                yield Map.copyOf(glyphs);
            }
        };
    }

    // Words sit one 8-pixel cell apart on every face: TC_AIZ's L ends at 40 and ISLAND starts at 48
    // (Sonic3kTitleCardMappings, Map - Title Card.asm), so the default space width applies.

    @Override
    public int paletteLine(Face face) {
        return face == Face.HUD_LABELS || face == Face.HUD_DIGITS ? 1 : 0;
    }
}
