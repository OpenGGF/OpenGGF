package com.openggf.level.objects.creation;

import java.util.Arrays;

/** Sixteen Genesis colours owned by a level's creations. Entry 0 is transparent and stays 0. */
public record CreationPalette(String name, int[] colors) {
    public static final int SIZE = 16;
    /** Bits a Genesis colour word may use: three bits each of blue, green and red. */
    public static final int COLOR_MASK = 0x0EEE;

    public CreationPalette {
        name = CreationDefinition.requireName(name);
        if (colors == null || colors.length != SIZE) throw new IllegalArgumentException("A creation palette has 16 colours");
        colors = colors.clone();
        for (int color : colors)
            if ((color & ~COLOR_MASK) != 0) throw new IllegalArgumentException("Creation colours must be Genesis colours");
        if (colors[0] != 0) throw new IllegalArgumentException("Creation colour 0 is transparent");
    }

    @Override public int[] colors() { return colors.clone(); }

    public int color(int index) { return colors[index]; }

    /** Replaces one visible colour. */
    public CreationPalette with(int index, int segaColor) {
        if (index < 1 || index >= SIZE) throw new IllegalArgumentException("Only colours 1..15 can change");
        int[] next = colors.clone();
        next[index] = segaColor;
        return new CreationPalette(name, next);
    }

    /** The colour as 0xRRGGBB, using the level palettes' eight-step ramp. */
    public static int rgb(int segaColor) {
        return channel(segaColor >> 1) << 16 | channel(segaColor >> 5) << 8 | channel(segaColor >> 9);
    }

    /** The closest Genesis colour word to 0xRRGGBB. */
    public static int nearest(int rgb) {
        return step(rgb >> 16) << 1 | step(rgb >> 8) << 5 | step(rgb) << 9;
    }

    private static int channel(int bits) { return ((bits & 7) * 255 + 3) / 7; }

    private static int step(int channel) { return ((channel & 255) * 7 + 127) / 255; }

    @Override public boolean equals(Object other) {
        return other instanceof CreationPalette that && name.equals(that.name) && Arrays.equals(colors, that.colors);
    }

    @Override public int hashCode() { return 31 * name.hashCode() + Arrays.hashCode(colors); }

    @Override public String toString() { return "CreationPalette[" + name + "]"; }
}
