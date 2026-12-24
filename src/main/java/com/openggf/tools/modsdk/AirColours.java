package com.openggf.tools.modsdk;

import com.openggf.level.Palette;

/** Matches a mod's 0xRRGGBB colours to the game's palette lines. */
final class AirColours {
    private AirColours() { }

    static int[] of(Palette palette) {
        int[] colours = new int[Palette.PALETTE_SIZE];
        for (int i = 0; i < colours.length; i++) {
            Palette.Color colour = palette.getColor(i);
            colours[i] = (colour.r & 255) << 16 | (colour.g & 255) << 8 | colour.b & 255;
        }
        return colours;
    }

    /** The same Mega Drive colour. Tools scale its 3 bits a channel by either 36 or 255/7. */
    static boolean same(int colour, int stock) {
        for (int shift = 0; shift < 24; shift += 8) {
            int value = colour >> shift & 255, level = Math.round((stock >> shift & 255) * 7 / 255f);
            if (Math.abs(value - level * 36) > 7 && Math.abs(value - level * 255 / 7) > 7) return false;
        }
        return true;
    }

    /** Further apart than rounding to a Mega Drive colour explains: half a step, or 18 of 255. */
    static boolean visiblyDifferent(int a, int b) {
        for (int shift = 0; shift < 24; shift += 8) if (Math.abs((a >> shift & 255) - (b >> shift & 255)) > 18) return true;
        return false;
    }

    /** Index 1 to 15 of the closest colour. Negative entries are not available. */
    static int nearest(int colour, int[] line) {
        int best = 0;
        double least = Double.MAX_VALUE;
        for (int i = 1; i < line.length; i++) {
            double distance = line[i] < 0 ? Double.MAX_VALUE : same(colour, line[i]) ? 0 : distance(colour, line[i]);
            if (distance < least) { least = distance; best = i; }
        }
        return best;
    }

    /** How different two colours look: their distance in the OKLab colour space, where 0.02 is just visible. */
    static double distance(int a, int b) {
        double[] first = lab(a), second = lab(b);
        return Math.sqrt(square(first[0] - second[0]) + square(first[1] - second[1]) + square(first[2] - second[2]));
    }

    private static double square(double value) { return value * value; }

    private static double[] lab(int colour) {
        double red = linear(colour >> 16), green = linear(colour >> 8), blue = linear(colour);
        double l = Math.cbrt(0.4122214708 * red + 0.5363325363 * green + 0.0514459929 * blue);
        double m = Math.cbrt(0.2119034982 * red + 0.6806995451 * green + 0.1073969566 * blue);
        double s = Math.cbrt(0.0883024619 * red + 0.2817188376 * green + 0.6299787005 * blue);
        return new double[] {
                0.2104542553 * l + 0.7936177850 * m - 0.0040720468 * s,
                1.9779984951 * l - 2.4285922050 * m + 0.4505937099 * s,
                0.0259040371 * l + 0.7827717662 * m - 0.8086757660 * s};
    }

    private static double linear(int channel) {
        double value = (channel & 255) / 255.0;
        return value <= 0.04045 ? value / 12.92 : Math.pow((value + 0.055) / 1.055, 2.4);
    }
}
