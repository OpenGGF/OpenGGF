package com.openggf.game.crackers;

import com.openggf.data.RomByteReader;
import com.openggf.data.RomChannel;
import com.openggf.data.compression.NemesisReader;
import com.openggf.game.competition.NativeMenuRaster;
import com.openggf.graphics.PaletteFadePresentation;
import com.openggf.graphics.SpriteSatEntry;
import com.openggf.graphics.color.DisplayColorExpansion;
import com.openggf.graphics.color.DisplayColorProfile;
import com.openggf.level.Palette;
import com.openggf.level.Pattern;

import java.io.IOException;
import java.util.Arrays;
import java.util.List;

/** Per-scene tiles and colours. Only the source cartridge is shared between scenes. */
final class CrackersArtwork {
    final RomByteReader rom;
    final Pattern[] patterns = new Pattern[2048];
    final Palette[] colours = { new Palette(), new Palette(), new Palette(), new Palette() };
    private final Pattern[] pauseArt = new Pattern[128];
    private final PaletteFadePresentation noFade = new PaletteFadePresentation();

    CrackersArtwork(RomByteReader rom) {
        this.rom = rom;
        patterns[0] = new Pattern();
    }

    // An upload replaces its Pattern reference. Decoded tiles themselves
    // never change. Palettes, on the other hand, are animated in place.
    CrackersArtwork(CrackersArtwork source) {
        rom = source.rom;
        System.arraycopy(source.patterns, 0, patterns, 0, patterns.length);
        System.arraycopy(source.pauseArt, 0, pauseArt, 0, pauseArt.length);
        for (int i = 0; i < colours.length; i++) colours[i].mergeColorsFrom(source.colours[i], 0, 15);
    }

    void palette(int first, int address, int count) {
        for (int i = 0; i < count; i++) {
            colour(first + i, rom.readU16BE(address + i * 2));
        }
    }

    void colour(int index, int value) {
        colours[index >> 4].getColor(index & 15).fromSegaFormat(value);
    }

    void nemesis(int first, int address) throws IOException {
        install(first, NemesisReader.decompress(RomChannel.at(rom, address)));
    }

    void install(int first, byte[] data) {
        for (int i = 0; i < data.length; i += Pattern.PATTERN_SIZE_IN_ROM) {
            var pattern = new Pattern();
            pattern.fromSegaFormat(Arrays.copyOfRange(data, i, i + Pattern.PATTERN_SIZE_IN_ROM));
            patterns[first++] = pattern;
        }
    }

    // UnkData. The side and overhead modes use different pattern bases.
    void common(int base, int... indices) {
        for (int index : indices) {
            int row = 0xFA6A + index * 8;
            int target = rom.readU16BE(row);
            byte[] bytes = rom.slice(rom.readU32BE(row + 2), 2 * rom.readU16BE(row + 6));
            install(base + target / 32, bytes);
            // sub_F328 places the pause strips over shared object art.
            // This changes the top half of the stars until sub_FA44
            // restores them, even when the stars are outside the strip.
            for (int i = 0; i < bytes.length; i += 32) {
                int at = target + i, column = at % 128;
                if (at < 0x980 ? column != 64 : at >= 0xE00 || column >= 80) continue;
                var copy = Arrays.copyOfRange(bytes, i, i + 32);
                int length = at < 0x980 ? 16 : Math.min(32, 80 - column);
                for (int j = 0; j < length; j++) copy[j] = (byte) rom.readU8(0xF350 + j % 2);
                var pattern = new Pattern();
                pattern.fromSegaFormat(copy);
                pauseArt[at / 32] = pattern;
            }
        }
    }

    /** MapScreen reads a rectangular section with an independent destination row stride. */
    void map(int[] words, int offset, int stride, int address, int width, int height, int base) {
        for (int y = 0; y < height; y++, offset += stride) {
            for (int x = 0; x < width; x++, address += 2) {
                words[offset + x] = (rom.readU16BE(address) + base) & 0xFFFF;
            }
        }
    }

    int[] draw(NativeMenuRaster.Plane front, NativeMenuRaster.Plane back, List<SpriteSatEntry> sprites,
               int backdrop, boolean shadow, DisplayColorExpansion expansion) {
        return draw(front, back, sprites, backdrop, shadow, expansion, 0);
    }

    int[] draw(NativeMenuRaster.Plane front, NativeMenuRaster.Plane back, List<SpriteSatEntry> sprites,
               int backdrop, boolean shadow, DisplayColorExpansion expansion, int pause) {
        Pattern[] tiles = patterns;
        NativeMenuRaster.Window window = null;
        if (pause > 0) {
            // sub_F328 / loc_F3B6, moving in from the right and bottom.
            if (patterns[1] == null) {
                int source = rom.readU32BE(0xF330);
                install(1, rom.slice(source + rom.readU32BE(source + 2), rom.readU16BE(source)));
            }
            var fill = new NativeMenuRaster.Plane(1, 1, new int[]{rom.readU16BE(0xF350)}, 0, 0);
            window = new NativeMenuRaster.Window(fill, 320 - pause * 16, 224 - (pause - 1) * 24);
            tiles = patterns.clone();
            for (int i = 0; i < pauseArt.length; i++) {
                if (pauseArt[i] != null) tiles[0x580 + i] = pauseArt[i];
            }
        }
        return NativeMenuRaster.compose(front, back, tiles, sprites, shadow, backdrop, window)
                .rgb(colours, noFade, DisplayColorProfile.RAW_RGB, expansion);
    }
}
