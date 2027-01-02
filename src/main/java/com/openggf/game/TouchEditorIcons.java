package com.openggf.game;

import com.openggf.control.TouchControls.Disc;
import com.openggf.control.TouchControls.Layout;
import com.openggf.game.TouchSettingsPanel.Action;
import com.openggf.graphics.PixelFont;
import com.openggf.platform.TouchPreferences;
import com.openggf.platform.TouchProfile.Look;

import static com.openggf.game.MenuChrome.*;

/** Menu glyphs and small live previews for the touch toolbar. */
final class TouchEditorIcons {
    private TouchEditorIcons() { }

    static void draw(PixelFont font, Action action, int x, int y, float[] ink,
                     TouchPreferences draft, Layout picture, boolean trying) {
        Icon glyph = switch (action) {
            case MOVE -> Icon.MOVE;
            case STYLE -> Icon.BRUSH;
            case TRY -> trying ? Icon.PENCIL : Icon.PLAY;
            case TOOLS -> Icon.PENCIL;
            case LEFT -> Icon.LEFT;
            case RIGHT -> Icon.RIGHT;
            case UP -> Icon.UP;
            case DOWN -> Icon.DOWN;
            case CANCEL -> Icon.CROSS;
            case DONE -> Icon.CHECK;
            case UNDO -> Icon.UNDO;
            default -> null;
        };
        if (glyph != null) {
            icon(font, glyph, x - 7, y - 7, ink, 1, 2);
            return;
        }

        switch (action) {
            case PRESETS -> {
                outline(font, x - 6, y - 9, 19, 14, ink, 1, 2);
                fill(font, x - 12, y - 5, 22, 15, ink == GOLD_INK ? WHITE : INK);
                outline(font, x - 12, y - 5, 22, 15, ink, 1, 2);
                disc(font, x - 6, y + 3, 3, ink, 1, ink, 1);
                disc(font, x + 5, y + 4, 2, ink, 1, ink, 1);
            }
            case ORIGINAL, MIRROR, LARGE, MOBILE -> miniature(font, x, y, picture);
            case BUTTONS -> {
                disc(font, x - 7, y + 3, 4, ink, 1, ink, .5f);
                disc(font, x + 3, y + 3, 4, ink, 1, ink, .5f);
                disc(font, x + 8, y - 6, 4, ink, 1, ink, .5f);
            }
            case SINGLE -> letter(font, x, y, "A", ink);
            case SIX -> {
                letters(font, x, y - 6, "X", "Y", "Z", ink);
                letters(font, x, y + 6, "A", "B", "C", ink);
            }
            case DEBUG -> {
                icon(font, Icon.BUG, x - 30, y - 7, ink, 1, 2);
                letters(font, x + 10, y, "A", "B", "C", ink);
            }
            case SMALLER, BIGGER -> {
                fill(font, x - 7, y - 1, 14, 3, ink);
                if (action == Action.BIGGER) fill(font, x - 1, y - 7, 3, 15, ink);
            }
            case NEXT -> {
                disc(font, x - 5, y, 6, ink, 1, ink, .4f);
                icon(font, Icon.RIGHT, x + 3, y - 3, ink);
            }
            case RESET, RESET_ALL -> {
                if (action == Action.RESET_ALL) {
                    outline(font, x - 13, y - 9, 26, 18, ink, 1, 1);
                    disc(font, x - 8, y + 3, 3, ink, 1, ink, 1);
                    disc(font, x + 8, y + 4, 2, ink, 1, ink, 1);
                    icon(font, Icon.RESTORE, x - 3, y - 5, ink);
                } else icon(font, Icon.RESTORE, x - 7, y - 7, ink, 1, 2);
            }
            case PAD -> {
                if (draft.profile().fixed()) cross(font, x, y, 9, ink);
                else {
                    disc(font, x, y, 10, ink, 1, ink, .13f);
                    disc(font, x + 2, y - 2, 5, ink, 1, ink, .8f);
                }
            }
            case LOOK -> {
                Look look = draft.profile().look();
                disc(font, x, y, 10, ink, 1, look == Look.CONTRAST ? INK : ink,
                        look == Look.OUTLINE ? 0 : look == Look.CLASSIC ? .35f : 1);
                icon(font, Icon.UP, x - 3, y - 3, ink);
            }
            case OPACITY -> {
                float alpha = draft.opacity() / 100f;
                disc(font, x - 16, y, 7, ink, alpha, ink, alpha);
                disc(font, x, y, 7, ink, alpha * .7f, ink, alpha * .7f);
                disc(font, x + 16, y, 7, ink, alpha * .4f, ink, alpha * .4f);
            }
            case VIBRATION -> {
                icon(font, Icon.VIBRATION, x - 10, y - 10, ink, 1, 3);
                if (draft.vibration()) {
                    fill(font, x - 16, y - 7, 2, 15, ink);
                    fill(font, x + 15, y - 7, 2, 15, ink);
                } else {
                    for (int i = -10; i <= 10; i++) {
                        fill(font, x + i - 2, y - i, 5, 1, INK);
                        fill(font, x + i - 1, y - i, 3, 1, ink);
                    }
                }
            }
            default -> throw new IllegalArgumentException(action.name());
        }
    }

    private static void letters(PixelFont font, int x, int y, String a, String b, String c, float[] ink) {
        letter(font, x - 14, y, a, ink);
        letter(font, x, y, b, ink);
        letter(font, x + 14, y, c, ink);
    }

    private static void letter(PixelFont font, int x, int y, String letter, float[] ink) {
        disc(font, x, y, 6, ink, 1, ink, .12f);
        compact(font, letter, x - compactWidth(letter) / 2,
                y - compactLineHeight() / 2 + compactMetrics().above(), ink);
    }

    private static void cross(PixelFont font, int x, int y, int radius, float[] ink) {
        int arm = Math.max(1, radius / 3);
        fill(font, x - arm, y - radius, arm * 2 + 1, radius * 2 + 1, ink);
        fill(font, x - radius, y - arm, radius * 2 + 1, arm * 2 + 1, ink);
    }

    private static void miniature(PixelFont font, int x, int y, Layout layout) {
        int w = Math.round(22 * layout.width() / layout.height());
        fill(font, x - w / 2 - 1, y - 12, w + 2, 24, INK);
        outline(font, x - w / 2 - 1, y - 12, w + 2, 24, DIM, 1, 1);
        button(font, layout, layout.pad(), x, y, CYAN);
        button(font, layout, layout.jump(), x, y, GOLD);
        button(font, layout, layout.rewind(), x, y, WHITE);
        button(font, layout, layout.pause(), x, y, WHITE);
    }

    private static void button(PixelFont font, Layout layout, Disc control, int x, int y, float[] ink) {
        float scale = 22 / layout.height();
        int radius = Math.max(2, (int) Math.ceil(control.radius() * scale));
        // Keep the smallest dots inside the frame even after rounding them up.
        int half = Math.round(layout.width() * scale) / 2;
        x += Math.clamp(Math.round((control.x() - layout.width() / 2) * scale), radius - half, half - radius - 1);
        y += Math.clamp(Math.round((control.y() - layout.height() / 2) * scale), radius - 11, 11 - radius);
        if (control == layout.pad() && layout.fixed()) cross(font, x, y, radius, ink);
        else disc(font, x, y, radius, ink, 1, ink, layout.look() == Look.OUTLINE ? 0 : .6f);
    }
}
