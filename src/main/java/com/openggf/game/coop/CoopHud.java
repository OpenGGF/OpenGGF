package com.openggf.game.coop;

import com.openggf.camera.Camera;
import com.openggf.camera.CameraPresentationAccess;
import com.openggf.graphics.MenuGlyphs;
import com.openggf.mods.ui.LevelOverlayCanvas;
import com.openggf.mods.ui.MenuTheme;
import com.openggf.mods.ui.PixelCanvas;

/** Numbered players and returns, drawn in logical pixels over the existing campaign picture. */
final class CoopHud {
    private static final int[] COLOURS = {MenuTheme.CYAN, MenuTheme.AMBER, MenuTheme.RED, MenuTheme.GREEN};
    private static final byte[][] DIGITS = new byte[10][];
    static {
        for (int i = 0; i < DIGITS.length; i++) DIGITS[i] = MenuGlyphs.rows(MenuGlyphs.index('0' + i));
    }
    private final CoopRoster roster;
    private final int[] tagX = new int[4], tagY = new int[4];

    CoopHud(CoopRoster roster) { this.roster = roster; }

    void draw(PixelCanvas canvas, Camera camera) {
        if (camera == null || roster.members().isEmpty() || !roster.camera().ready()) return;
        int hud = canvas instanceof LevelOverlayCanvas level ? level.hudOriginX() : 0;
        int inset = CameraPresentationAccess.inset(camera, camera.getXCopy());
        int width = camera.getWidth(), height = camera.getHeight();
        if (CameraPresentationAccess.hasMargin(camera)) {
            for (int y = 4; y < height; y += 12) {
                canvas.fill(inset, y, 1, 4, MenuTheme.MUTED);
                canvas.fill(inset + width - 1, y, 1, 4, MenuTheme.MUTED);
            }
        }
        for (int i = 0; i < roster.members().size(); i++) {
            var player = roster.members().get(i);
            var state = roster.returns().at(i);
            int sx = player.getCentreX() - camera.getXWithShake();
            int sy = CoopCamera.relativeY(camera, player.getCentreY(), camera.getYWithShake());
            tagX[i] = -100;
            if (roster.returns().wipe()) continue;
            if (state.away()) {
                streak(canvas, camera, i, inset, width, height, state);
            } else if (!player.isHidden()) {
                int x = Math.clamp(sx, 10, width - 11);
                int y = Math.clamp(sy - player.getYRadius() - 12, 9, height - 11);
                boolean edge = sx < 0 || sx >= width || sy < 0 || sy >= height;
                if (x + inset < hud + 122 && y < 72 && x + inset > hud + 4) y = 72;
                // Co-located friends keep separate readable numbers. Stack by stable seat.
                int step = y > 65 ? -15 : 15;
                for (int j = 0; j < i; j++) {
                    if (Math.abs(tagX[j] - x) < 20 && Math.abs(tagY[j] - y) < 14) {
                        y += step;
                        j = -1;
                    }
                }
                tagX[i] = x;
                tagY[i] = y;
                tag(canvas, i, x + inset, y, roster.camera().runner() == i);
                int dir = sx < 0 ? -1 : sx >= width ? 1 : 0;
                if (edge && dir != 0) {
                    for (int p = 0; p < 4; p++)
                        canvas.fill(inset + x + (7 + p) * dir, y - 3 + p, 1, 7 - 2 * p, COLOURS[i]);
                } else {
                    int dy = sy < 0 ? -1 : 1;
                    for (int p = 0; p < 3; p++) canvas.fill(inset + x - 2 + p, y + (6 + p) * dy, 5 - 2 * p, 1, COLOURS[i]);
                }
            }
        }
        counters(canvas, hud + 16, 39);
    }

    private void counters(PixelCanvas canvas, int x, int y) {
        int rows = (roster.members().size() + 1) / 2;
        canvas.fill(x, y, 96, rows * 13, MenuTheme.INK);
        for (int slot = 0; slot < roster.members().size(); slot++) {
            int left = x + 48 * (slot % 2), top = y + 13 * (slot / 2);
            canvas.fill(left + 1, top + 1, 46, 11, MenuTheme.HEAD);
            canvas.fill(left + 1, top + 1, 11, 11, COLOURS[slot]);
            digit(canvas, slot + 1, left + 4, top + 3, MenuTheme.INK);
            canvas.fill(left + 17, top + 3, 4, 7, MenuTheme.GOLD);
            canvas.fill(left + 16, top + 4, 6, 5, MenuTheme.GOLD);
            canvas.fill(left + 18, top + 5, 2, 3, MenuTheme.HEAD);
            int count = roster.members().get(slot).getRingCount(), right = left + 39;
            int colour = count == 0 ? MenuTheme.RED : MenuTheme.TEXT;
            do {
                digit(canvas, count % 10, right, top + 3, colour);
                right -= MenuGlyphs.ADVANCE;
                count /= 10;
            } while (count > 0 && right >= left + 24);
        }
    }

    private void streak(PixelCanvas canvas, Camera camera, int slot, int inset, int width, int height,
                        CoopReturns.Return state) {
        int t = state.flightTick(), duration = CoopReturns.FLIGHT_TICKS;
        var runner = roster.camera().subject();
        int goalX = Math.clamp(runner.getCentreX() - camera.getXWithShake() - 12 * (slot + 1), 12, width - 12);
        int goalY = Math.clamp(CoopCamera.relativeY(camera, runner.getCentreY(), camera.getYWithShake()) - 28, 12, height - 12);
        if (t < 0) {
            if (state.age() < 24) {
                int y = state.originY() - state.age() * (20 - state.age()) / 3;
                tag(canvas, slot, state.originX() + inset, y, false);
            }
            return;
        }
        // A short arch, trailing glints and a little bounce while the landing is checked.
        for (int tail = 3; tail >= 0; tail--) {
            int tick = Math.clamp(t - tail * 2, 0, duration), remain = duration - tick;
            int x = goalX + (state.originX() - goalX) * remain * remain / (duration * duration);
            int y = goalY + (state.originY() - goalY) * remain / duration
                    - 144 * tick * remain / (duration * duration);
            if (t >= duration) y += Math.abs((t + slot * 4) % 20 - 10) / 2;
            y = Math.clamp(y, 12, height - 12);
            if (tail > 0) {
                canvas.fill(x + inset - 2, y - 1, 9 - 2 * tail, 2, COLOURS[slot]);
            } else {
                canvas.fill(x + inset - 6, y - 9, 13, 19, MenuTheme.INK);
                canvas.fill(x + inset - 9, y - 6, 19, 13, COLOURS[slot]);
                canvas.fill(x + inset - 5, y - 8, 11, 17, COLOURS[slot]);
                canvas.fill(x + inset - 5, y - 7, 4, 2, MenuTheme.TEXT);
                digit(canvas, slot + 1, x + inset - 2, y - 3, MenuTheme.INK);
            }
        }
    }

    private static void tag(PixelCanvas canvas, int seat, int x, int y, boolean runner) {
        canvas.fill(x - 6, y - 6, 13, 13, MenuTheme.INK);
        canvas.fill(x - 5, y - 5, 11, 11, COLOURS[seat]);
        digit(canvas, seat + 1, x - 2, y - 3, MenuTheme.INK);
        if (runner) {
            for (int side = -1; side <= 1; side += 2) {
                canvas.fill(x + side * 8, y - 6, 1, 13, MenuTheme.GOLD);
                canvas.fill(x + (side < 0 ? -8 : 5), y - 7, 4, 1, MenuTheme.GOLD);
                canvas.fill(x + (side < 0 ? -8 : 5), y + 7, 4, 1, MenuTheme.GOLD);
            }
        }
    }

    private static void digit(PixelCanvas canvas, int digit, int x, int y, int colour) {
        byte[] rows = DIGITS[digit];
        for (int r = 0; r < rows.length; r++) {
            int first = -1;
            for (int col = 0; col <= 5; col++) {
                if ((rows[r] & (16 >> col)) != 0) {
                    if (first < 0) first = col;
                } else if (first >= 0) {
                    canvas.fill(x + first, y + r, col - first, 1, colour);
                    first = -1;
                }
            }
        }
    }
}
