package com.openggf.game;

import com.openggf.graphics.PixelFont;

import static com.openggf.game.MenuChrome.fill;

/** A small original platform scene for the layout workbench, available before game setup. */
final class TouchPreviewScene {
    private TouchPreviewScene() {}

    private static final float[][] INK = {
            {.10f,.16f,.40f}, {.16f,.24f,.56f}, {.34f,.35f,.65f}, {.60f,.44f,.69f},
            {.87f,.53f,.64f}, {1,.69f,.55f}, {1,.87f,.62f}, {1,.95f,.75f},
            {.28f,.27f,.55f}, {.17f,.21f,.42f}, {.08f,.15f,.30f}, {.08f,.31f,.38f},
            {.05f,.51f,.49f}, {.39f,.82f,.56f}, {.10f,.08f,.21f}, {.22f,.15f,.32f},
            {.34f,.22f,.41f}, {.96f,.73f,.23f}
    };

    static void draw(PixelFont font, int w, int h) {
        font.beginMegaBatch();
        try {
            int floor = h * 4 / 5;
            int horizon = floor - 48;
            for (int i = 0; i < 7; i++) fill(font, 0, 0, w, horizon * (7 - i) / 7, INK[6 - i]);
            int sun = w * 4 / 5;
            for (int y = -21; y <= 21; y++) {
                int r = (int) Math.sqrt(22 * 22 - y * y);
                if (y < 6 || y % 4 != 0) fill(font, sun - r, horizon - 38 + y, r * 2, 1, INK[7]);
            }
            for (int x = -18; x < w; x += 79) {
                int y = horizon - 75 + Math.floorMod(x * 7, 39);
                fill(font, x, y, 59, 2, INK[5]);
                fill(font, x + 9, y - 3, 32, 3, INK[5]);
                fill(font, x + 15, y - 6, 14, 3, INK[6]);
                fill(font, x + 46, y + 6, 25, 1, INK[6]);
            }
            for (int x = 0; x < w; x += 3) {
                int ridge = 6 + Math.abs(x % 94 - 47) * 2 / 3 + x % 7;
                fill(font, x, horizon - ridge, 3, ridge, INK[8]);
                int near = Math.abs((x + 39) % 75 - 37) / 2 + x % 4;
                fill(font, x, horizon - near, 3, near, INK[9]);
            }
            fill(font, 0, horizon, w, 48, INK[2]);
            for (int i = 0; i < 42; i += 3) {
                fill(font, sun - 19 + i % 8, horizon + i, 36 - i / 2, 1, INK[i % 2 == 0 ? 5 : 4]);
                for (int x = i * 17 % 45; x < w; x += 58) fill(font, x, horizon + i, 12 + i % 9, 1, INK[3]);
            }
            for (int x = 0; x < w; x += 11) {
                int height = 14 + Math.floorMod(x * 13, 32);
                if (x > sun - 42 && x < sun + 42) height /= 3;
                fill(font, x, floor - height, 3, height, INK[10]);
                for (int i = 0; i < height - 3; i += 3) {
                    int spread = 1 + i / 5 + i % 4;
                    fill(font, x - spread, floor - height + i, 2 * spread + 2, 4, INK[10]);
                }
            }
            ledge(font, 0, floor, w, h - floor);
            ledge(font, w - 92, floor - 29, 92, 29);
            ledge(font, 0, floor - 55, 74, 12);
            for (int i = 0; i < 4; i++) {
                int x = 19 + i * 15, y = floor - 68 - (i == 1 || i == 2 ? 5 : 0);
                for (int k = -4; k <= 4; k++) {
                    int r = 4 - Math.abs(k);
                    fill(font, x - r, y + k, 2 * r + 1, 1, INK[17]);
                    fill(font, x - r, y + k, r + 1, 1, INK[7]);
                }
            }
        } finally {
            font.endMegaBatch();
        }
    }

    private static void ledge(PixelFont font, int left, int top, int width, int height) {
        fill(font, left, top, width, height, INK[14]);
        for (int x = left; x < left + width; x += 12) {
            int depth = Math.min(height - 4, 8 + x % 17);
            fill(font, x, top + 4, 10, depth, INK[15]);
            fill(font, x, top + 4, 3, depth / 2, INK[16]);
            fill(font, x + 1, top + 4, 5, 3 + x % 3, INK[11]);
            fill(font, x + 2, top - 2, 2, 3, INK[13]);
            fill(font, x + 5, top - 4, 2, 4, INK[12]);
        }
        fill(font, left, top, width, 5, INK[12]);
        fill(font, left, top, width, 2, INK[13]);
    }
}
