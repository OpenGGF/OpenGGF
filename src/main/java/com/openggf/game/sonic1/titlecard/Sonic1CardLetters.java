package com.openggf.game.sonic1.titlecard;

import com.openggf.data.Rom;
import com.openggf.game.CharacterPresentation.Image;
import com.openggf.game.internal.NativeLetteringSource;
import com.openggf.game.sonic1.Sonic1CharacterFont;

import java.io.IOException;
import java.util.Map;

/** The letters of Sonic 1's title card for the card itself. The word gap is GREEN HILL's: N ends at 4, H starts at 20. */
final class Sonic1CardLetters implements NativeLetteringSource {
    @Override public Map<Character, Image> glyphs(Rom rom, Face face) throws IOException {
        return face == Face.TITLE_CARD ? Sonic1CharacterFont.title(rom) : null;
    }
    @Override public int paletteLine(Face face) { return 0; }
    @Override public int spaceWidth(Face face) { return 16; }
}
