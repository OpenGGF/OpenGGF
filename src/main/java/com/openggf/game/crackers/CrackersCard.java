package com.openggf.game.crackers;

import com.openggf.game.competition.NativeMenuRaster;

import java.util.Arrays;

/**
 * The April stage card is deliberately blank apart from the HUD. Its
 * five moving sections draw over one another, then uncover pairs of
 * foreground rows. The only text on this screen comes from the clock.
 */
final class CrackersCard {
    private final int[] words = new int[64 * 32];
    private int rows, header, vertical, stripe, border;
    private int part;
    private boolean leaving, covered;

    CrackersCard(CrackersArtwork art) {
        // TitleCardBG_TileLocationArray (sub_F45C / sub_F472).
        var rom = art.rom;
        for (int address = 0xF490; address < 0xF4D8; address += 6) {
            int source = rom.readU32BE(address + 2);
            art.install(rom.readU16BE(address) / 32,
                    rom.slice(source + rom.readU32BE(source + 2), rom.readU16BE(source)));
        }
        fill(0, 0, 40, 32, 2);
    }

    CrackersCard(CrackersCard source) {
        System.arraycopy(source.words, 0, words, 0, words.length);
        rows = source.rows;
        header = source.header;
        vertical = source.vertical;
        stripe = source.stripe;
        border = source.border;
        part = source.part;
        leaving = source.leaving;
        covered = source.covered;
    }

    boolean waiting() { return !leaving && covered; }
    // sub_1640 publishes the HUD prepared by the first cover pass.
    boolean hudVisible() { return leaving || rows >= 4; }
    boolean done() { return leaving && part == 5; }

    void step(boolean start) {
        if (waiting() && start) {
            leaving = true;
            part = 0;
        }
        if (leaving) uncover();
        // loc_F504 consumes its final wait before loc_89E0 can poll
        // the pair. Their first update has its own display wait.
        else if (part == 5) covered = true;
        else cover();
    }

    // sub_F4FE visits loc_F59E, loc_F612, loc_F668, loc_F884 and loc_F720.
    private void cover() {
        switch (part) {
            case 0 -> {
                rows += 2;
                fill(0, 0, 64, Math.min(32, rows), 3);
                if (rows > 32) part++;
            }
            case 1 -> {
                header += 2;
                fill(40 - header, 0, 2, 5, 4);
                if (header >= 40) part++;
            }
            case 2 -> {
                vertical++;
                fill(0, 0, vertical, 28, 5);
                edge(vertical);
                if (vertical >= 9) part++;
            }
            case 3 -> {
                stripe += 3;
                fill(40 - stripe, 7, 3, 2, 10);
                if (stripe >= 33) part++;
            }
            case 4 -> {
                border++;
                int x = 40 - border, y = 28 - border;
                fill(x, 0, 1, 5, 7);
                fill(x, 5, 1, 2, 9);
                fill(x, 9, 1, 15, 9);
                fill(x, 22, 1, 6, 8);
                fill(0, y, 9, 1, 6);
                pair(9, y, 15, 16);
                fill(10, y, 24, 1, 9);
                fill(34, y, 6, 1, 8);
                if (border >= 6) part++;
            }
        }
    }

    // sub_F538 waits for a new Start, then calls the complementary
    // routines at loc_F7E8, loc_F8B2, loc_F6B8, loc_F63C and loc_F5C2.
    private void uncover() {
        switch (part) {
            case 0 -> {
                if (--border < 0) { part++; return; }
                int width = 6 - border;
                fill(34, 0, width, 5, 4);
                fill(34, 5, width, 2, 3);
                fill(34, 9, width, 19 - border, 3);
                fill(0, 22, 9, width, 5);
                for (int y = 21; y <= 21 + width; y += 2) pair(9, y, 14, 13);
                fill(10, 22, 24, width, 3);
            }
            case 1 -> {
                stripe -= 3;
                if (stripe < 0) { part++; return; }
                if (stripe == 30) {
                    fill(7, 7, 2, 2, 5);
                    pair(9, 7, 14, 13);
                } else {
                    fill(10, 7, 30 - stripe, 2, 3);
                }
            }
            case 2 -> {
                if (--vertical < -1) { part++; return; }
                fill(vertical + 1, 0, 1, 5, 4);
                fill(vertical + 1, 5, 1, 25, 3);
                if (vertical >= 0) edge(vertical);
                else {
                    // The last column at x = -1 wraps into the preceding row.
                    for (int y = 0; y < 28; y += 2) pair(63, y, y < 4 ? 11 : 14, y < 4 ? 12 : 13);
                }
            }
            case 3 -> {
                header -= 2;
                if (header < 0) { part++; return; }
                fill(0, 0, 40 - header, 5, 3);
            }
            case 4 -> {
                rows -= 2;
                if (rows < 0) part++;
            }
        }
    }

    private void fill(int x, int y, int width, int height, int tile) {
        for (int i = y; i < y + height; i++) {
            Arrays.fill(words, i * 64 + x, i * 64 + x + width, 0x8000 | tile);
        }
    }

    private void edge(int x) {
        for (int y = 0; y < 5; y++) words[y * 64 + x] = 0x8000 | (11 + (y & 1));
        for (int y = 5; y < 29; y++) words[y * 64 + x] = 0x8000 | (14 - (y & 1));
    }

    private void pair(int x, int y, int even, int odd) {
        words[y * 64 + x] = 0x8000 | ((y & 1) == 0 ? even : odd);
        words[(y + 1) * 64 + x] = 0x8000 | ((y & 1) == 0 ? odd : even);
    }

    NativeMenuRaster.Plane front(CrackersSession session) {
        if (!leaving || part < 4 || rows >= 32) {
            // The last two rows of the sweep extend past the card. The
            // first word of the overshoot also offsets the banner by 3px.
            int offset = session.stage == CrackersStage.TECHNO_TOWER && rows > 32 ? 3 : 0;
            return new NativeMenuRaster.Plane(64, 32, words, offset, 0);
        }
        var level = CrackersScene.plane(session.layers.foreground(), session.cameraX, session.cameraY);
        int[] tiles = level.words();
        // loc_F5D8 starts at 32, wrapping around to the top pair first.
        // Those slots show the row 256 pixels below the starting view
        // until the real top row is installed on the final iteration.
        if (rows > 0) {
            var below = CrackersScene.plane(session.layers.foreground(), session.cameraX, session.cameraY + 256);
            System.arraycopy(below.words(), 0, tiles, 0, 2 * level.widthTiles());
        }
        for (int y = 2; y < Math.min(rows, level.heightTiles()); y++) {
            Arrays.fill(tiles, y * level.widthTiles(), (y + 1) * level.widthTiles(), 0x8003);
        }
        return new NativeMenuRaster.Plane(level.widthTiles(), level.heightTiles(), tiles,
                level.horizontalScroll(), level.verticalScroll());
    }
}
