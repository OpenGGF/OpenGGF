package slaytherobotnik.scene;

import com.openggf.mods.scene.SceneCanvas;
import com.openggf.mods.scene.SceneDraw;
import com.openggf.mods.scene.SceneSprite;
import slaytherobotnik.ui.Colors;
import slaytherobotnik.ui.Lettering;

/**
 * The run HUD's furniture: the top bar's band and dividers, the Energy orb and the card piles.
 * Pictures come from the player's ROM (the AIZ intro's seven Chaos Emeralds, the ring's
 * sparkle, the HUD's own digits); the frames around them are flat fills in the Mega Drive
 * tones of {@link Colors}, drawn at whole-pixel sizes so they stay sharp at 400x224.
 */
final class HudArt {
    private HudArt() {
    }

    /** The bar's navy, a shade lighter at the top like the level select's window panes. */
    private static final int BAR_TOP = 0xF0102458;
    private static final int BAR_BOTTOM = 0xF0000C30;
    private static final int GOLD_LIGHT = 0xFFFCFC6C;
    private static final int GOLD = 0xFFFCB400;
    private static final int GOLD_DARK = 0xFF905400;
    private static final int SOCKET = 0xFF000418;

    // ------------------------------------------------------------------ top bar

    /**
     * The top bar's band, {@code h} pixels tall: navy with a bright top line, then a light-blue
     * and black lower edge that seats it over any picture.
     */
    static void bar(SceneCanvas c, int w, int h) {
        for (int row = 0; row < h - 2; row++) {
            c.fill(0, row, w, 1, Colors.mix(BAR_TOP, BAR_BOTTOM, row / (float) Math.max(1, h - 3)));
        }
        c.fill(0, 0, w, 1, 0x60B4D8FC);
        c.fill(0, h - 2, w, 1, Colors.PANEL_EDGE);
        c.fill(0, h - 1, w, 1, Colors.BLACK);
        c.fill(0, h, w, 1, 0x60000000);
    }

    /** A carved divider between bar sections: a dark groove with a light lip. */
    static void divider(SceneCanvas c, int x, int h) {
        c.fill(x, 3, 1, h - 6, 0xFF000418);
        c.fill(x + 1, 3, 1, h - 6, 0x6090B4FC);
    }

    /** A thin meter under a bar section: {@code fill} of it lit in {@code color}, the rest a dark groove. */
    static void meter(SceneCanvas c, int x, int y, int w, float fill, int color) {
        c.fill(x - 1, y - 1, w + 2, 4, Colors.BLACK);
        c.fill(x, y, w, 2, 0xFF300C0C);
        int lit = Math.round(w * Math.max(0f, Math.min(1f, fill)));
        c.fill(x, y, lit, 2, color);
        c.fill(x, y, lit, 1, Colors.mix(color, Colors.WHITE, 0.45f));
    }

    /** The relic tray under the bar: a dark inset strip as long as the relic row. */
    static void tray(SceneCanvas c, int x, int y, int w, int h) {
        c.fill(x, y, w, h, 0xB0000418);
        c.fill(x, y + h - 1, w, 1, 0x8090B4FC);
        c.fill(x + w - 1, y, 1, h, 0x8090B4FC);
    }

    /** An empty socket for an item monitor: a dark recess with a lit lower lip. */
    static void socket(SceneCanvas c, int x, int y, int size) {
        c.fill(x, y, size, size, Colors.BLACK);
        c.fill(x + 1, y + 1, size - 2, size - 2, SOCKET);
        c.fill(x + 1, y + size - 2, size - 2, 1, 0x806C90DA);
        c.fill(x + size - 2, y + 1, 1, size - 2, 0x806C90DA);
        // A faint monitor screen, so the slot reads as "a monitor goes here".
        int sw = size - 6;
        c.fill(x + 3, y + 3, sw, sw - 3, 0xFF0C1840);
        c.fill(x + 3, y + 3, sw, 1, 0xFF243C6C);
    }

    // ------------------------------------------------------------------ energy

    /** Diameter of the Energy orb. */
    static final int ORB = 32;

    /**
     * The Energy orb: a gold ring set with one Chaos Emerald per point of Energy this turn (the
     * AIZ intro's seven, in their order), lit while unspent and dark once used, round the
     * current Energy in the HUD's digits. {@code pulse} (0-1) flashes the orb on a gain;
     * {@code spent} (0-1) bursts the ring's sparkle from the emerald last spent.
     */
    static void energyOrb(Shell shell, SceneCanvas c, int x, int y, int energy, int perTurn, float gainPulse,
            float spentPulse) {
        int cx = x + ORB / 2;
        int cy = y + ORB / 2;
        int r = ORB / 2;
        // Black outline, gold ring shaded light top-left to dark bottom-right, navy well.
        disc(c, cx, cy, r, Colors.BLACK);
        for (int dy = -(r - 1); dy <= r - 1; dy++) {
            int half = halfWidth(r - 1, dy);
            for (int dx = -half; dx <= half; dx++) {
                float light = -(dx + dy) / (float) (2 * r);
                c.fill(cx + dx, cy + dy, 1, 1, light > 0.18f ? GOLD_LIGHT : light > -0.22f ? GOLD : GOLD_DARK);
            }
        }
        disc(c, cx, cy, r - 4, Colors.BLACK);
        disc(c, cx, cy, r - 5, energy > 0 ? 0xFF0C2058 : 0xFF141420);
        c.fill(cx - (r - 8), cy - (r - 6), (r - 8) * 2, 1, energy > 0 ? 0xFF2448A0 : 0xFF242430);
        if (gainPulse > 0) {
            disc(c, cx, cy, r - 5, Colors.alpha(Colors.WHITE, gainPulse * 0.55f));
        }
        // The emeralds, round the ring from the top, clockwise.
        int gems = Math.min(7, Math.max(perTurn, energy));
        for (int i = 0; i < gems; i++) {
            double a = -Math.PI / 2 + (gems == 1 ? 0 : i * 2 * Math.PI / gems);
            float gx = cx + (float) Math.cos(a) * (r - 2);
            float gy = cy + (float) Math.sin(a) * (r - 2);
            boolean lit = i < energy;
            emerald(shell, c, i, Math.round(gx), Math.round(gy), lit,
                    lit && gainPulse > 0 ? gainPulse : 0f);
            if (spentPulse > 0 && i == energy && i < gems) {
                sparkle(shell, c, Math.round(gx), Math.round(gy), spentPulse);
            }
        }
        // The Energy left, in the HUD's digits.
        String n = Integer.toString(Math.max(0, energy));
        Lettering text = shell.text();
        if (text != null && text.hudDigitsWidth(n) > 0) {
            int dw = text.hudDigitsWidth(n);
            text.hudDigits(c, n, cx - dw / 2, cy - Lettering.HUD_H / 2, energy == 0 && (shell.ticks / 8) % 2 == 0);
        } else {
            shell.font.drawOutlined(c, n, cx - shell.font.width(n), cy - 5, Colors.WHITE, 2);
        }
    }

    /** One Chaos Emerald of the AIZ intro (frame {@code index % 7}) centred on (x, y); dark when spent. */
    static void emerald(Shell shell, SceneCanvas c, int index, int x, int y, boolean lit, float flash) {
        SceneSprite gem = shell.art.romFrame("intro_emeralds", index % 7);
        if (gem != null) {
            SceneDraw style = SceneDraw.plain().withTint(lit ? Colors.WHITE : 0xFF383848);
            if (flash > 0) {
                style = style.withFlash(Colors.alpha(Colors.WHITE, flash * 0.8f));
            }
            Poses.centre(c, gem, x, y, style);
            return;
        }
        int[] colors = {0xFF24DA24, 0xFFFC9000, 0xFFDA24DA, 0xFF2448FC, 0xFFB4B4B4, 0xFFFC2424, 0xFF48FCFC};
        c.fill(x - 4, y - 3, 8, 7, Colors.BLACK);
        c.fill(x - 3, y - 2, 6, 5, lit ? colors[index % 7] : 0xFF383848);
    }

    /** The ring's sparkle (Map_Ring frames 4-7) bursting at (x, y) as {@code t} runs 1 to 0. */
    private static void sparkle(Shell shell, SceneCanvas c, int x, int y, float t) {
        int frame = 4 + Math.min(3, (int) ((1f - t) * 4));
        SceneSprite spark = shell.art.romFrame("ring", frame);
        if (spark != null) {
            Poses.centre(c, spark, x, y, SceneDraw.plain());
        }
    }

    private static void disc(SceneCanvas c, int cx, int cy, int r, int argb) {
        for (int dy = -r; dy <= r; dy++) {
            int half = halfWidth(r, dy);
            c.fill(cx - half, cy + dy, half * 2 + 1, 1, argb);
        }
    }

    private static int halfWidth(int r, int dy) {
        return (int) Math.round(Math.sqrt(Math.max(0, r * r - dy * dy) + 0.25 * r) - 0.25);
    }

    // ------------------------------------------------------------------ card piles

    /** How a pile's cards are drawn. */
    enum Pile { DRAW, DISCARD, EXHAUST, DECK }

    /**
     * A small stack of cards with its count in the HUD's digits over the lower right, fitted to
     * the {@code w}x{@code h} box at ({@code x}, {@code y}): backs for the draw pile and deck,
     * face-up cards fanned for the discard pile, and charred cards under the AIZ bridge's flame
     * for Exhausted cards. An empty pile shows just its outline. The top bar's deck button, and
     * any box under 16 pixels tall, counts in the small font instead.
     */
    static void pile(Shell shell, SceneCanvas c, Pile kind, int x, int y, int w, int h, int count) {
        int cw = 11;
        // The deck button's stack stays inside its frame: two cards, rows 2-12 of a 14-pixel button.
        boolean button = kind == Pile.DECK;
        int ch = button ? h - 5 : Math.min(15, h - 2);
        int layers = count <= 0 ? 0 : Math.min(button ? 2 : 3, count);
        int bx = x + 1;
        int by = y + h - ch - (button ? 2 : 1);
        if (layers == 0) {
            dashed(c, bx, by, cw, ch, 0x80B4B4B4);
        }
        for (int i = layers - 1; i >= 0; i--) {
            int dx = kind == Pile.DISCARD ? i * 3 : i * 2;
            int dy = -i * 2;
            int px = bx + dx;
            switch (kind) {
                case DRAW, DECK -> cardBack(c, px, by + dy, cw, ch);
                case DISCARD -> cardFace(c, px, by + dy, cw, ch);
                case EXHAUST -> cardCharred(c, px, by + dy, cw, ch);
            }
        }
        if (kind == Pile.EXHAUST && count > 0) {
            // One of the AIZ bridge's two flames (the frame's left half), at half size, licking
            // up from the charred cards.
            SceneSprite flame = shell.art.romFrame("aiz_bridge_fire", 3 + (int) ((shell.ticks / 4) % 5));
            if (flame != null) {
                int fw = flame.width() / 2;
                int fh = flame.height();
                c.drawRegion(flame.image(), 0, 0, fw, fh, bx + 3, y + h - fh / 2f, fw / 2f, fh / 2f,
                        SceneDraw.plain());
            }
        }
        String n = Integer.toString(Math.max(0, count));
        Lettering text = shell.text();
        if (text != null && text.hudDigitsWidth(n) > 0 && h >= Lettering.HUD_H && kind != Pile.DECK) {
            int dw = text.hudDigitsWidth(n);
            text.hudDigits(c, n, x + w - dw, y + h - Lettering.HUD_H, false);
        } else {
            shell.font.drawOutlined(c, n, x + w - shell.font.width(n) - 1, y + h - 7, Colors.WHITE, 1);
        }
    }

    /** A card back: steel-rimmed navy with a gold diamond. */
    private static void cardBack(SceneCanvas c, int x, int y, int w, int h) {
        c.fill(x, y, w, h, Colors.BLACK);
        c.fill(x + 1, y + 1, w - 2, h - 2, Colors.STEEL_LIGHT);
        c.fill(x + 2, y + 2, w - 3, h - 3, Colors.STEEL_DARK);
        c.fill(x + 2, y + 2, w - 4, h - 4, 0xFF0C2490);
        int mx = x + w / 2;
        int my = y + h / 2;
        c.fill(mx - 1, my - 3, 2, 6, GOLD);
        c.fill(mx - 2, my - 2, 4, 4, GOLD);
        c.fill(mx - 1, my - 2, 1, 2, GOLD_LIGHT);
    }

    /** A face-up card: pale body, a red title strip and a picture window. */
    private static void cardFace(SceneCanvas c, int x, int y, int w, int h) {
        c.fill(x, y, w, h, Colors.BLACK);
        c.fill(x + 1, y + 1, w - 2, h - 2, 0xFFD8D8D8);
        c.fill(x + 1, y + h - 2, w - 2, 1, 0xFF909090);
        c.fill(x + 2, y + 2, w - 4, 2, 0xFFB42424);
        c.fill(x + 2, y + 5, w - 4, h - 10, 0xFF486CB4);
        c.fill(x + 3, y + h - 4, w - 6, 1, 0xFF6C6C6C);
    }

    /** A burnt card: soot-dark with glowing edges. */
    private static void cardCharred(SceneCanvas c, int x, int y, int w, int h) {
        c.fill(x, y, w, h, Colors.BLACK);
        c.fill(x + 1, y + 1, w - 2, h - 2, 0xFF6C2400);
        c.fill(x + 2, y + 2, w - 4, h - 4, 0xFF241010);
        c.fill(x + 2, y + 2, w - 4, 1, 0xFFFC9000);
    }

    private static void dashed(SceneCanvas c, int x, int y, int w, int h, int argb) {
        for (int i = 0; i < w; i += 2) {
            c.fill(x + i, y, 1, 1, argb);
            c.fill(x + i, y + h - 1, 1, 1, argb);
        }
        for (int i = 0; i < h; i += 2) {
            c.fill(x, y + i, 1, 1, argb);
            c.fill(x + w - 1, y + i, 1, 1, argb);
        }
    }
}
