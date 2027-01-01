package com.openggf.game.chaotix;

import com.openggf.data.RomByteReader;

import java.io.IOException;

/** HUD commands built by sub_881176 and DrawMarsSprite_Powerup. */
record ChaotixHud(int score, int timer, int rings, int powers, int items) {
    private static final int PROGRAM = 0x77800;
    private static final int LABELS = 19;
    private static final int ICONS = 18;
    private static final int ZERO = 15;

    // SH2Program+$4A8..$6AE and +$C9C. The fraction is an index into
    // the cartridge's hundredths table, including on a 50 Hz console.
    void draw(RomByteReader rom, ChaotixRaster image, int turn) throws IOException {
        image.draw(LABELS, 37, 32, 16);
        number(image, score, 112, 16, 1, ZERO);
        image.draw(LABELS, 3, 32, 32);
        image.draw(LABELS, 25, 72, 28);
        image.draw(LABELS, 26, 96, 28);
        number(image, timer >>> 12, 64, 32, 1, ZERO);
        number(image, (timer >>> 6) & 63, 88, 32, 2, ZERO);
        number(image, rom.readU8(PROGRAM + 0x644 + (timer & 63)), 112, 32, 2, ZERO);
        // SH2Program+$4E8, +$598. A recall can leave a signed debt.
        int count = (short) rings;
        boolean flash = count <= 0 && (turn & 32) != 0;
        image.draw(LABELS, flash ? 2 : 1, 32, 48);
        if (count < 0) {
            int digits = count > -10 ? 1 : count > -100 ? 2 : 3;
            image.draw(LABELS, flash ? 62 : 57, 88 - 8 * digits, 48);
        }
        number(image, Math.abs(count), 88, 48, 1, flash ? 47 : ZERO);
        powerups(rom, image);
    }

    private static void number(ChaotixRaster image, int value, int x, int y, int digits, int zero)
            throws IOException {
        do {
            image.draw(LABELS, zero + value % 10, x, y);
            value /= 10;
            digits--;
            x -= 8;
        } while (value > 0 || digits > 0);
    }

    // SH2Program+$356A. The two players have separate power-up strips.
    private void powerups(RomByteReader rom, ChaotixRaster image) throws IOException {
        int y = rom.readU16BE(PROGRAM + 0x35F4);
        for (int player = 0; player < 2; player++) {
            int flags = (powers >>> (8 - 8 * player)) & 255;
            int pos = PROGRAM + 0x35FC + 6 * player;
            if ((flags & 1) != 0) image.draw(ICONS, 9, rom.readU16BE(pos), y);
            int shield = (flags >>> 1) & 7;
            int boost = (flags >>> 4) & 3;
            if (shield != 0) image.draw(ICONS, 20 + shield, rom.readU16BE(pos + 2), y);
            if (boost != 0) image.draw(ICONS, 13 + boost, rom.readU16BE(pos + 4), y);
        }
        for (int i = 0; i < 6; i++) {
            if ((items & (1 << i)) != 0) image.draw(ICONS, rom.readU8(PROGRAM + 0x3608 + i), 216 - 16 * i, y);
        }
    }
}
