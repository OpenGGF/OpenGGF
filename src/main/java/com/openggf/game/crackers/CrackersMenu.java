package com.openggf.game.crackers;

import com.openggf.data.RomByteReader;
import com.openggf.game.competition.NativeMenuRaster;
import com.openggf.graphics.SpriteSatEntry;
import com.openggf.graphics.color.DisplayColorExpansion;

import java.io.IOException;
import java.util.List;

import static com.openggf.game.crackers.CrackersSprites.piece;

/** TitleLoad, LevelSelect and OptionSoundTest share the cartridge's menu font. */
final class CrackersMenu {
    private static final NativeMenuRaster.Plane EMPTY = new NativeMenuRaster.Plane(1, 1, new int[1], 0, 0);
    private final CrackersArtwork art;

    CrackersMenu(RomByteReader rom) throws IOException {
        art = new CrackersArtwork(rom);
        art.nemesis(0, 0x75DA);
        art.nemesis(0x60, 0x90B6);
        art.palette(0, 0x749C, 32);
    }

    int[] title(int selection, DisplayColorExpansion expansion) {
        art.palette(0, 0x749C, 32);
        int[] words = new int[64 * 32];
        art.map(words, 2 * 64 + 2, 64, 0x78E8, 38, 16, 0);
        art.map(words, 20 * 64 + 12, 128, 0x7DA8, 8, 4, 0);
        art.map(words, 23 * 64 + 30, 128, 0x7DE8, 8, 2, 0);
        return draw(words, 0, EMPTY, List.of(piece(80, 160 + selection * 16, 0, 0x1E)), expansion);
    }

    int[] option(int number, DisplayColorExpansion expansion) {
        art.palette(0, 0x749C, 32);
        int[] words = new int[64 * 32];
        art.map(words, 8 * 64 + 16, 64, 0x9440, 6, 1, 0);
        // sub_5090 emits all four hexadecimal digits, including leading zeroes.
        for (int i = 0; i < 4; i++) {
            int nibble = (number >> (12 - 4 * i)) & 15;
            words[16 * 64 + 16 + i] = art.rom.readU8(0x50CA + nibble);
        }
        return draw(words, 0, EMPTY, List.of(), expansion);
    }

    int lastAttraction(int world) {
        return art.rom.readU16BE(0x8FB6 + 2 * world);
    }

    int[] select(int world, int attraction, DisplayColorExpansion expansion) {
        art.colour(1, 0xEEE);
        art.colour(17, 0xEEE);
        int[] front = new int[64 * 32], back = new int[64 * 32];
        art.map(front, 4 * 64, 64, 0x90EA, 40, 4, 0);
        art.map(back, 10 * 64 + 4, 64, 0x922A + world * 16, 8, 1, 0);
        if (world < 7) {
            art.map(back, 12 * 64 + 8, 128, 0x92CA, 16, 6, 0);
        } else if (world < 9) {
            art.map(back, 20 * 64 + 8, 128, 0x938A, 16, 1, 0);
            art.map(back, 22 * 64 + 8, 128, 0x936A, 16, 1, 0);
        } else {
            art.map(back, 22 * 64 + 8, 128, 0x93AA, 16, 1, 0);
        }
        var cursor = piece(40, 176 - attraction * 16, 0, 0x1E);
        var border = piece(144, 32, 15, 0x60);
        return draw(front, 144 - world * 32, new NativeMenuRaster.Plane(64, 32, back, 0, 0),
                List.of(cursor, border), expansion);
    }

    private int[] draw(int[] words, int scroll, NativeMenuRaster.Plane back,
                       List<SpriteSatEntry> entries, DisplayColorExpansion expansion) {
        return art.draw(new NativeMenuRaster.Plane(64, 32, words, scroll, 0), back,
                entries, 0, false, expansion);
    }
}
