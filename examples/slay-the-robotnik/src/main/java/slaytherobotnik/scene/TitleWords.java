package slaytherobotnik.scene;

import com.openggf.mods.scene.SceneCanvas;
import slaytherobotnik.ui.Colors;
import slaytherobotnik.ui.Lettering;

/**
 * Headings and announcements in the act title card's own letters, moving as the card's zone name
 * does (ObjArray_TtlCard, see {@link TitleCard}): in from the right at 16 pixels a frame, a hold,
 * then out to the right at 32 pixels a frame. Words the card's letters cannot spell (J, Q, W, X)
 * fall back to the small font at double size.
 */
final class TitleWords {
    /** Pixels a frame on the way in and out, as the title card's elements move. */
    private static final int IN_SPEED = 16;
    private static final int OUT_SPEED = 32;

    private TitleWords() {
    }

    /** A still heading centred on {@code cx}, its top at {@code y}. */
    static void heading(Shell shell, SceneCanvas c, String text, int cx, int y) {
        shell.keepClear(cx - width(shell, text) / 2, y, width(shell, text), Lettering.TITLE_H, 10);
        Lettering l = shell.text();
        if (l != null && l.titleFits(text)) {
            l.title(c, text, cx - l.titleWidth(text) / 2, y, 1f);
            return;
        }
        shell.font.drawOutlined(c, text, cx - shell.font.width(text), y + 4, Colors.WHITE, 2);
    }

    static int width(Shell shell, String text) {
        Lettering l = shell.text();
        return l != null && l.titleFits(text) ? l.titleWidth(text) : shell.font.width(text) * 2;
    }

    /**
     * An announcement {@code age} frames into a {@code life}-frame showing, centred on the
     * screen at {@code y}: it slides in from the right edge, holds, and leaves to the right over
     * its last frames.
     */
    static void announce(Shell shell, SceneCanvas c, String text, int age, int life, int y) {
        int w = shell.width();
        int tw = width(shell, text);
        int rest = (w - tw) / 2;
        int start = w + 8;
        int x = Math.max(rest, start - age * IN_SPEED);
        int leaveFrames = Math.max(1, (w - rest + 8) / OUT_SPEED + 1);
        int left = life - age;
        if (left < leaveFrames) {
            x = rest + (leaveFrames - left) * OUT_SPEED;
        }
        if (x >= w) {
            return;
        }
        heading(shell, c, text, x + tw / 2, y);
    }

    /**
     * A short label in the level select's font where it has every character (centred on the
     * small font's line at {@code y}), else the small font: returns the width drawn.
     */
    static int label(Shell shell, SceneCanvas c, String text, int x, int y, Lettering.Tone tone, int fallback) {
        Lettering l = shell.text();
        String upper = text.toUpperCase();
        if (l != null && l.menuFits(upper)) {
            l.menu(c, upper, x, y - 1, tone);
            return l.menuWidth(upper);
        }
        shell.font.drawShadowed(c, upper, x, y, fallback);
        return shell.font.width(upper);
    }

    static int labelWidth(Shell shell, String text) {
        Lettering l = shell.text();
        String upper = text.toUpperCase();
        return l != null && l.menuFits(upper) ? l.menuWidth(upper) : shell.font.width(upper);
    }

    /** An option's label as it reads on screen: content may write it "[Take it]"; the brackets are not shown. */
    static String optionLabel(String label) {
        return label.replaceAll("^\\s*\\[|\\]\\s*$", "").toUpperCase();
    }

    /**
     * One menu row in the manner of the S3K save and options screens: the label in the menu
     * font, white, turning yellow with a flashing cursor bar when focused and grey when
     * unavailable; {@code detail} (markup) follows in the small font. With {@code twoLines} the
     * detail sits under the label. No box is drawn around unfocused rows.
     */
    static void option(Shell shell, SceneCanvas c, String label, String detail, int x, int y, int w, int h,
            boolean focus, boolean enabled, boolean twoLines) {
        if (focus && enabled) {
            c.fill(x, y, w, h, slaytherobotnik.ui.Colors.BUTTON_FOCUS);
            if ((shell.ticks / 8) % 2 == 0) {
                c.fill(x, y, 2, h, slaytherobotnik.ui.Colors.FOCUS);
            }
        }
        Lettering.Tone tone = !enabled ? Lettering.Tone.GREY : focus ? Lettering.Tone.YELLOW : Lettering.Tone.WHITE;
        int fallback = !enabled ? slaytherobotnik.ui.Colors.TEXT_DIM
                : focus ? slaytherobotnik.ui.Colors.GOLD : slaytherobotnik.ui.Colors.TEXT;
        int textY = twoLines ? y + 3 : y + (h - slaytherobotnik.ui.SmallFont.HEIGHT) / 2;
        int lw = label(shell, c, optionLabel(label), x + 6, textY, tone, fallback);
        if (detail == null || detail.isEmpty()) {
            return;
        }
        int detailColour = enabled ? slaytherobotnik.ui.Colors.TEXT : slaytherobotnik.ui.Colors.TEXT_DIM;
        if (twoLines) {
            shell.font.drawMarkup(c, detail, x + 6, y + 3 + slaytherobotnik.ui.SmallFont.LINE + 1, detailColour);
        } else {
            shell.font.drawMarkup(c, detail, x + 6 + lw + 6, textY, detailColour);
        }
    }
}
