package com.openggf.game.internal;

import com.openggf.data.Rom;
import com.openggf.game.CharacterPresentation.Image;
import java.io.IOException;
import java.util.Map;

/**
 * A game's ROM lettering for the mod-facing {@code NativeLettering}: indexed glyphs (palette
 * indices, zero transparent) for each face the game ships. Returns null for a face the game has
 * no art for.
 */
public interface NativeLetteringSource {
    /** The lettering styles a game can supply; mirrors {@code NativeLettering.Face} by name. */
    enum Face { MENU, TITLE_CARD, HUD_DIGITS, HUD_LABELS }

    Map<Character, Image> glyphs(Rom rom, Face face) throws IOException;

    /** The palette line the game draws {@code face} with in a level. */
    int paletteLine(Face face);

    /** Pixels added between {@code previous} and {@code next} in {@code face}: negative pulls them together. */
    default int kerning(Face face, char previous, char next) { return 0; }

    /** Pixels a space advances in {@code face}. */
    default int spaceWidth(Face face) { return 8; }
}
