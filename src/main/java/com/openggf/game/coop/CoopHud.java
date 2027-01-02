package com.openggf.game.coop;

import com.openggf.camera.Camera;
import com.openggf.camera.CameraPresentationAccess;
import com.openggf.graphics.MenuGlyphs;
import com.openggf.i18n.UiMessages;
import com.openggf.level.objects.HudProfileAccess;
import com.openggf.mods.ui.MenuTheme;
import com.openggf.mods.ui.PixelCanvas;

/** Numbered players and returns, drawn in logical pixels over the existing campaign picture. */
final class CoopHud {
    private static final int[] COLOURS = {MenuTheme.CYAN, MenuTheme.AMBER, MenuTheme.RED, MenuTheme.GREEN};
    private static final byte[][] DIGITS = new byte[10][];
    static {
        for (int i = 0; i < DIGITS.length; i++) DIGITS[i] = MenuGlyphs.rows(MenuGlyphs.index('0' + i));
    }
    private static final int COUNTER_TOP = 39;
    private final CoopRoster roster;
    private final int[] tagX = new int[4], tagY = new int[4];

    CoopHud(CoopRoster roster) { this.roster = roster; }

    void draw(PixelCanvas canvas, Camera camera) {
        if (camera == null || roster.members().isEmpty() || !roster.camera().ready()) return;
        int hud = HudProfileAccess.nativeOriginX(com.openggf.game.GameServices.graphics(), canvas.width());
        int inset = CameraPresentationAccess.inset(camera, camera.getXCopy());
        int width = camera.getWidth(), height = camera.getHeight();
        if (CameraPresentationAccess.hasMargin(camera)) {
            for (int y = 4; y < height; y += 12) {
                canvas.fill(inset, y, 1, 4, MenuTheme.MUTED);
                canvas.fill(inset + width - 1, y, 1, 4, MenuTheme.MUTED);
            }
        }
        // Paint every trail first so it can never strike through another seat's number.
        if (!roster.returns().wipe()) {
            for (int i = 0; i < roster.members().size(); i++) {
                var state = roster.returns().at(i);
                if (state.away() && !roster.returns().retired(i)) streak(canvas, camera, i, inset, state);
            }
            for (int i = 0; i < roster.members().size(); i++) {
                var player = roster.members().get(i);
                var state = roster.returns().at(i);
                tagX[i] = -100;
                if (state.away()) {
                    if (!CoopStreak.visible(state)) continue;
                    var point = CoopStreak.at(camera, roster, i, state);
                    if (point.y() >= height + 16 || point.y() < -16) continue;
                    int y = place(i, point.x(), point.y() - 24, hud - inset, height);
                    tag(canvas, i, point.x() + inset, y, false);
                    continue;
                }
                if (player.isHidden()) continue;
                int sx = player.getCentreX() - camera.getXWithShake();
                int sy = CoopCamera.relativeY(camera, player.getCentreY(), camera.getYWithShake());
                int x = Math.clamp(sx, 10, width - 11);
                // A passenger's usual marker would cover the flying teammate.
                var rider = roster.carries().passenger(player);
                int offset = player.getYRadius() + 12;
                int preferred = roster.carries().isPassenger(i) ? sy + offset : sy - offset;
                if (rider != null) {
                    preferred -= 5; // leave space for the spinning tails
                    if (preferred < top(x, hud - inset)) {
                        // Under the counters, put both labels beneath the pair.
                        int feet = sy + CoopCamera.relativeY(camera, rider.getCentreY(), player.getCentreY())
                                + rider.getYRadius();
                        preferred = feet + 12 + 19;
                    }
                }
                int y = place(i, x, preferred, hud - inset, height);
                boolean edge = sx < 0 || sx >= width || sy < 0 || sy >= height;
                tag(canvas, i, x + inset, y, roster.camera().runner() == i);
                if (state.outside() > 0) {
                    int ticks = CoopReturns.OUTSIDE_TICKS - state.outside();
                    canvas.fill(inset + x - 6, y + 8, (ticks * 13 + 14) / CoopReturns.OUTSIDE_TICKS, 2, COLOURS[i]);
                }
                int dir = sx < 0 ? -1 : sx >= width ? 1 : 0;
                if (edge && dir != 0) {
                    for (int p = 0; p < 4; p++)
                        canvas.fill(inset + x + (7 + p) * dir, y - 3 + p, 1, 7 - 2 * p, COLOURS[i]);
                } else {
                    int dy = sy < y ? -1 : 1;
                    for (int p = 0; p < 3; p++) canvas.fill(inset + x - 2 + p, y + (6 + p) * dy, 5 - 2 * p, 1, COLOURS[i]);
                }
            }
        }
        counters(canvas, hud + 16, COUNTER_TOP);
    }

    // Camera-local coordinates for both flying and running players. Leave room
    // for the gold frame, arrow and countdown even at the NATIVE margin.
    private int top(int x, int hud) {
        return x >= hud && x < hud + 132 ? counterBottom(roster) + 10 : 9;
    }

    int place(int slot, int x, int preferred, int hud, int height) {
        int top = top(x, hud);
        int bottom = x >= hud && x < hud + 100 ? height - 38 : height - 11;
        top = Math.min(top, Math.max(0, height - 1));
        int centre = Math.clamp(preferred, top, Math.max(top, bottom));
        tagX[slot] = x;
        // Prefer stacking above the body. A one-pixel bob must not flip the
        // label from one side to the other. Three earlier seats can exclude
        // at most 3 * 37 rows out of the 112 between counters and lives.
        for (int y = centre; y >= top; y--) {
            if (free(slot, x, y)) return tagY[slot] = y;
        }
        for (int y = centre + 1; y <= bottom; y++) {
            if (free(slot, x, y)) return tagY[slot] = y;
        }
        return tagY[slot] = centre;
    }

    private boolean free(int slot, int x, int y) {
        for (int j = 0; j < slot; j++) {
            if (Math.abs(tagX[j] - x) < 22 && Math.abs(tagY[j] - y) < 19) return false;
        }
        return true;
    }

    static int counterBottom(CoopRoster roster) {
        return COUNTER_TOP + 13 * ((roster.seats().size() + 1) / 2);
    }

    private void counters(PixelCanvas canvas, int x, int y) {
        canvas.fill(x, y, 96, counterBottom(roster) - y, MenuTheme.INK);
        for (int slot = 0; slot < roster.members().size(); slot++) {
            if (roster.returns().retired(slot)) continue;
            int left = x + 48 * (slot % 2), top = y + 13 * (slot / 2);
            canvas.fill(left + 1, top + 1, 46, 11, MenuTheme.HEAD);
            canvas.fill(left + 1, top + 1, 11, 11, COLOURS[slot]);
            digit(canvas, slot + 1, left + 4, top + 3, MenuTheme.INK);
            var state = roster.returns().at(slot);
            if (state.flightTick() >= CoopReturns.FLIGHT_TICKS) {
                // Replace only this seat's counter. Never draw over the stage or score.
                var leader = roster.camera().subject();
                String cue = state.needsHit() ? UiMessages.text("coop.wait.hit")
                        : leader.isObjectControlled() || leader.isControlLocked() ? UiMessages.text("coop.wait.ride")
                        : leader.isHurt() ? UiMessages.text("coop.wait.hurt") : UiMessages.text("coop.wait.unsafe");
                cue = cue.substring(0, Math.min(cue.length(), state.needsHit() ? 4 : 6));
                int start = left + 12 + (6 - cue.length()) * MenuGlyphs.ADVANCE / 2;
                if (state.needsHit()) {
                    // Angry face beside the prompt points to the boss.
                    int faceX = left + 13;
                    start = left + 23;
                    canvas.fill(faceX + 1, top + 3, 6, 7, MenuTheme.RED);
                    canvas.fill(faceX, top + 5, 8, 4, MenuTheme.RED);
                    for (int eye : new int[]{faceX + 1, faceX + 5}) canvas.fill(eye, top + 5, 2, 2, MenuTheme.INK);
                    canvas.fill(faceX + 2, top + 8, 4, 1, MenuTheme.TEXT);
                }
                for (int i = 0; i < cue.length(); i++) {
                    glyph(canvas, MenuGlyphs.rows(MenuGlyphs.index(cue.charAt(i))), start + i * MenuGlyphs.ADVANCE,
                            top + 3, state.needsHit() ? MenuTheme.GOLD : MenuTheme.RED);
                }
                continue;
            }
            status(canvas, slot, left + 16, top + 3, state);
            int count = roster.members().get(slot).getRingCount(), right = left + 39;
            int colour = count == 0 ? MenuTheme.RED : MenuTheme.TEXT;
            do {
                digit(canvas, count % 10, right, top + 3, colour);
                right -= MenuGlyphs.ADVANCE;
                count /= 10;
            } while (count > 0 && right >= left + 24);
        }
    }

    private static void status(PixelCanvas canvas, int slot, int x, int y, CoopReturns.Return state) {
        if (!state.away()) {
            canvas.fill(x + 1, y, 4, 7, MenuTheme.GOLD);
            canvas.fill(x, y + 1, 6, 5, MenuTheme.GOLD);
            canvas.fill(x + 2, y + 2, 2, 3, MenuTheme.HEAD);
        } else if (state.phase() == CoopReturns.Phase.LOST) {
            for (int i = 0; i < 4; i++) {
                canvas.fill(x + i, y + i, 7 - 2 * i, 1, COLOURS[slot]);
                canvas.fill(x + i, y + 6 - i, 7 - 2 * i, 1, COLOURS[slot]);
            }
            int wait = CoopReturns.DEATH_DELAY + CoopReturns.FLIGHT_TICKS;
            canvas.fill(x - 2, y + 8, 30 * state.age() / wait, 1, COLOURS[slot]);
        } else {
            for (int i = 0; i < 3; i++) canvas.fill(x + i, y + 3 * i, 6, 1, COLOURS[slot]);
        }
    }

    private void streak(PixelCanvas canvas, Camera camera, int slot, int inset, CoopReturns.Return state) {
        if (state.flightTick() < 0 || state.flightTick() >= CoopReturns.FLIGHT_TICKS) return;
        var point = CoopStreak.at(camera, roster, slot, state);
        int x = point.x() + inset, y = point.y();
        int direction = x >= state.originX() + inset ? 1 : -1;
        for (int i = 0; i < 3; i++) {
            int length = 4 + (i == 1 ? 24 : 15)
                    * (CoopReturns.FLIGHT_TICKS - state.flightTick()) / CoopReturns.FLIGHT_TICKS;
            int left = x + (direction > 0 ? -length - 13 : 13);
            canvas.fill(left - 1, y + i * 5 - 6, length + 2, 4, MenuTheme.INK);
            canvas.fill(left, y + i * 5 - 5, length, 2, i == 1 ? MenuTheme.TEXT : COLOURS[slot]);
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
        glyph(canvas, DIGITS[digit], x, y, colour);
    }

    private static void glyph(PixelCanvas canvas, byte[] rows, int x, int y, int colour) {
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
