package com.openggf.editor.sprite;

import com.openggf.level.objects.creation.CreationDefinition;
import com.openggf.level.objects.creation.CreationPalette;

/** Ready-made colour sets, shade ramps and colour matching. Colours are Genesis words throughout. */
public final class SpriteStudioPalettes {
    /** Colour sets a creator can start from. Each runs dark to light within a hue. */
    public enum Preset {
        TOYBOX("101 223 445 667 777 401 711 741 761 131 251 572 126 257 754"),
        MEADOW("110 210 321 432 653 130 141 252 463 674 025 147 377 641 773"),
        CANDY("202 312 503 614 725 746 767 324 435 546 657 257 477 764 777"),
        EMBER("100 200 311 411 511 621 731 741 751 763 775 211 322 433 777"),
        OCEAN("012 013 024 035 046 157 267 477 677 132 243 465 742 763 777"),
        NIGHT("001 102 113 214 325 436 547 667 123 235 346 457 640 762 777"),
        METAL("111 222 333 444 555 666 777 123 234 356 320 430 541 652 763"),
        PASTEL("323 434 545 656 767 755 766 775 574 466 456 567 676 444 777");

        private final int[] words = new int[CreationPalette.SIZE];

        Preset(String digits) {
            String[] colours = digits.split(" ");
            for (int i = 0; i < colours.length; i++)
                words[i + 1] = word(colours[i].charAt(0) - '0', colours[i].charAt(1) - '0', colours[i].charAt(2) - '0');
        }

        public int[] words() { return words.clone(); }
    }

    private SpriteStudioPalettes() { }

    /** Packs three channel levels of 0..7. */
    public static int word(int red, int green, int blue) { return red << 1 | green << 5 | blue << 9; }
    /** One channel's level 0..7: 0 red, 1 green, 2 blue. */
    public static int level(int word, int channel) { return word >> (1 + 4 * channel) & 7; }
    public static int withLevel(int word, int channel, int level) {
        int shift = 1 + 4 * channel;
        return word & ~(7 << shift) | Math.clamp(level, 0, 7) << shift;
    }

    /**
     * For each old colour, the slot of the closest new one. A slot that already holds the same
     * colour keeps its place, so switching between related palettes changes as little as possible.
     * {@code from} may be several sets in a row, such as a level's; the first slot of each is clear.
     */
    static int[] closest(int[] from, int[] to) {
        int[] table = new int[from.length];
        for (int i = 1; i < table.length; i++) {
            if (i % CreationPalette.SIZE == 0) continue;
            int best = Integer.MAX_VALUE;
            for (int j = 1; j < CreationPalette.SIZE; j++) {
                int distance = 2 * distance(from[i], to[j]) + (i % CreationPalette.SIZE == j ? 0 : 1);
                if (distance < best) { best = distance; table[i] = j; }
            }
        }
        return table;
    }

    /** How far a sprite drawn in one set of colours would be from the same one in the closest colours of another. */
    static long difference(CreationDefinition creation, int[] from, int[] to) {
        int[] table = closest(from, to);
        long off = 0;
        for (var frame : creation.frames()) for (byte pixel : frame.pixels()) if (pixel != 0) off += distance(from[pixel], to[table[pixel]]);
        return off;
    }

    /** How different two colours look; 0 for the same one. */
    public static int distance(int a, int b) {
        int red = level(a, 0) - level(b, 0), green = level(a, 1) - level(b, 1), blue = level(a, 2) - level(b, 2);
        // The eye weighs green most and blue least.
        return 3 * red * red + 6 * green * green + 2 * blue * blue;
    }

    /** Even steps between two colours of the palette, replacing the ones between them. */
    static int[] ramp(int[] words, int from, int to) {
        int[] next = words.clone();
        int first = Math.min(from, to), last = Math.max(from, to), span = last - first;
        for (int i = first + 1; i < last; i++) {
            int word = 0;
            for (int channel = 0; channel < 3; channel++) {
                int a = level(words[first], channel), b = level(words[last], channel);
                word = withLevel(word, channel, Math.round(a + (b - a) * (i - first) / (float) span));
            }
            next[i] = word;
        }
        return next;
    }
}
