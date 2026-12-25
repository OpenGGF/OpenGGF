package com.openggf.game.sonic3k;

/**
 * ROM-independent palette-cell contract for the fixed S3K lives HUD art.
 * Line 0 covers the icon's first piece; line 1 covers the
 * icon's second piece, including the life-count digits written into it.
 */
final class S3kHudPaletteUseContract {
    private static final int[] RESERVED_COLOR_MASKS = {
            0xBC1E, // line 0: 1, 2, 3, 4, 10, 11, 12, 13, 15
            0xD022, // line 1: 1, 5, 12, 14, 15
            0,
            0
    };
    /**
     * The line-1 words most stock zones share (MGZ, CNZ, ICZ, MHZ and FBZ among them), used by
     * the {@code $210E} second lives-icon piece in the stock {@code Map_HUD} and by every HUD label.
     * AIZ alone has {@code $0EAA/$0ECC} at 12 and 14, which turns the labels' dark edge pale.
     */
    private static final int[] LINE_ONE_SEGA_WORDS = {
            -1, 0x0EEE, -1, -1, -1, 0x00EE, -1, -1,
            -1, -1, -1, -1, 0x0CAA, -1, 0x0644, 0x0044
    };

    private S3kHudPaletteUseContract() {
    }

    static boolean isReserved(int paletteLine, int color) {
        if (paletteLine < 0 || paletteLine >= RESERVED_COLOR_MASKS.length
                || color <= 0 || color >= 16) {
            return false;
        }
        return (RESERVED_COLOR_MASKS[paletteLine] & (1 << color)) != 0;
    }

    /** A colour that ground may be drawn with although no creator can choose it: the score's, on the line both share. */
    static boolean isShown(int paletteLine, int color) {
        return paletteLine == 1 && isReserved(paletteLine, color);
    }

    static int hostSegaWord(int paletteLine, int color) {
        if (paletteLine != 1 || !isReserved(paletteLine, color)) {
            throw new IllegalArgumentException(
                    "No fixed S3K HUD host color for line " + paletteLine + ", color " + color);
        }
        return LINE_ONE_SEGA_WORDS[color];
    }
}
