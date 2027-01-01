package com.openggf.game.crackers;

import com.openggf.data.RomByteReader;
import com.openggf.game.competition.NativeMenuRaster;
import com.openggf.graphics.PaletteFadePresentation;
import com.openggf.graphics.color.DisplayColorExpansion;
import com.openggf.graphics.color.DisplayColorProfile;

import java.io.IOException;
import java.util.Arrays;

/** SegaScreen. Four packed 32-pixel glyphs, each shown at five successive magnifications. */
final class CrackersLogo {
    // loc_6A02 through loc_6B9E, then loc_6BD8, SegaPaletteCycle and loc_65C6.
    private static final int LETTER_TICKS = 8 + 4 + 4 + 4 + 4;
    private static final int SHINE = 4 * LETTER_TICKS + 16;
    static final int DURATION = SHINE + 12 + 65;
    private static final int[] DOUBLE_X = {96, 112, 144, 160};
    private static final int[] FINAL_X = {111, 133, 155, 181};
    private final byte[] letters = new byte[0x900];
    private final CrackersArtwork art;

    CrackersLogo(RomByteReader rom) throws IOException {
        art = new CrackersArtwork(rom);
        // sub_682C expands the stream once, before producing both sprite sizes.
        if (CrackersArtReader.read(rom, 0x6FA2, letters) < 4 * 512) {
            throw new IOException("Incomplete logo art");
        }
    }

    private int sample(int letter, int x, int y) {
        int pair = letters[letter * 512 + y * 16 + (x >> 1)] & 255;
        return (x & 1) == 0 ? pair >> 4 : pair & 15;
    }

    // loc_68F0 / loc_6934 expand nibbles horizontally and repeat each row.
    // One of the expanded tiles is still referenced on the Electric field.
    byte[] doubleTile(int letter, int column, int row) {
        var bytes = new byte[32];
        for (int i = 0; i < bytes.length; i++) {
            bytes[i] = (byte) (sample(letter, 4 * column + (i & 3), 4 * row + (i >> 3)) * 17);
        }
        return bytes;
    }

    int[] pixels(int tick, DisplayColorExpansion expansion) {
        return pixels(tick, 0, expansion);
    }

    int[] pixels(int tick, int fade, DisplayColorExpansion expansion) {
        int shine = tick - SHINE;
        for (int i = 0; i < 32; i++) {
            int word = art.rom.readU16BE(0x6F62 + i * 2);
            if (i == 15 || (shine >= 0 && shine < 12 && i == 2 + shine)) word = 0xEEE;
            // sub_6CC / sub_72C subtract one intensity step per channel.
            int dim = 0;
            for (int shift = 0; shift < 12; shift += 4) {
                dim |= Math.max(0, ((word >> shift) & 14) - 2 * fade) << shift;
            }
            art.colour(i, dim);
        }
        int[] pixels = new int[NativeMenuRaster.WIDTH * NativeMenuRaster.HEIGHT];
        if (tick < -1) return pixels;
        int active = Math.min(4, tick / LETTER_TICKS);
        int phase = tick % LETTER_TICKS;
        // The first three sizes are the two planes. Later sizes use sprites,
        // with the current four-piece glyph ahead of the settled letters.
        if (tick == -1) {
            // loc_69D2 enables the first glyph before the new scroll
            // from loc_6A02 takes effect. Its stream begins four rows in.
            draw(pixels, 0, 0, -128, 16);
        } else if (active < 4 && phase < 16) {
            // The last large-letter tick installs the smaller plane
            // (loc_6A54). The two sprite sizes follow on the next pass.
            if (phase < 7) draw(pixels, active, -96, -152, 16);
            else if (phase < 12) draw(pixels, active, 32, -24, 8);
            else draw(pixels, active, 72 + 16 * active, 40, 4);
        } else {
            int count = active + (active < 4 && phase >= 20 ? 1 : 0);
            for (int i = count - 1; i >= 0; i--) draw(pixels, i, FINAL_X[i], 88, 1);
            if (active < 4 && phase < 20) draw(pixels, active, DOUBLE_X[active], 72, 2);
        }
        return new NativeMenuRaster.Picture(pixels).rgb(art.colours, new PaletteFadePresentation(),
                DisplayColorProfile.RAW_RGB, expansion);
    }

    private void draw(int[] dest, int letter, int left, int top, int scale) {
        for (int y = 0; y < 32; y++) {
            int start = Math.max(0, top + y * scale);
            int end = Math.min(NativeMenuRaster.HEIGHT, top + (y + 1) * scale);
            for (int x = 0; x < 32; x++) {
                int colour = sample(letter, x, y);
                int from = Math.max(0, left + x * scale);
                int to = Math.min(NativeMenuRaster.WIDTH, left + (x + 1) * scale);
                if (from >= to || colour == 0) continue;
                for (int line = start; line < end; line++) {
                    int row = line * NativeMenuRaster.WIDTH;
                    Arrays.fill(dest, row + from, row + to, colour);
                }
            }
        }
    }
}
