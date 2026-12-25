package threeislands.view;

import com.openggf.mods.scene.SceneCanvas;
import threeislands.art.Font;

/**
 * Stock-style results lettering for a won battle: a large heading with a smaller line under it,
 * and bonus rows (label left, count right) like the act results' TIME BONUS and RING BONUS.
 */
public final class Results {
    private static final int ROW_WIDTH = 144;
    static final int DIGIT_FACE_BOTTOM = 10;
    static final int MENU_FACE_BOTTOM = 6;
    private final Font font;
    private final Lettering lettering;

    public Results(Font font, Lettering lettering) {
        this.font = font;
        this.lettering = lettering;
    }

    public void heading(SceneCanvas c, String title, String sub, int centreX, int y) {
        if (lettering != null && lettering.titleFits(title) && lettering.titleFits(sub)) {
            int tw = lettering.titleWidth(title);
            int sw = sub.isEmpty() ? 0 : lettering.titleWidth(sub);
            int block = Math.max(tw, sw + 24);
            int left = centreX - block / 2;
            lettering.title(c, title, left, y);
            if (!sub.isEmpty()) lettering.title(c, sub, left + block - sw, y + Lettering.TITLE_H);
            return;
        }
        if (font.ownFont(title) && font.ownFont(sub)) {
            int tw = font.width(title) * 3;
            font.draw(c, title, centreX - tw / 2 + 2, y + 2, 0xFF000000, 3);
            font.draw(c, title, centreX - tw / 2, y, Ui.TEXT, 3);
            if (!sub.isEmpty()) {
                int sw = font.width(sub) * 2;
                font.draw(c, sub, centreX - sw / 2 + 1, y + 29, 0xFF000000, 2);
                font.draw(c, sub, centreX - sw / 2, y + 28, Ui.GOLD, 2);
            }
            return;
        }
        int tw = c.textWidth(title);
        c.text(title, centreX - tw / 2, y + 4, Ui.TEXT);
        if (!sub.isEmpty()) {
            int sw = c.textWidth(sub);
            c.text(sub, centreX - sw / 2, y + 4 + Math.max(14, c.textHeight(title) + 2), Ui.GOLD);
        }
    }

    public static int rowWidth() { return ROW_WIDTH; }

    public void row(SceneCanvas c, String label, int value, int x, int y) {
        String digits = String.valueOf(value);
        if (lettering != null && lettering.menuFits(label) && lettering.digitsReady()) {
            lettering.menu(c, label, x, y + DIGIT_FACE_BOTTOM - MENU_FACE_BOTTOM, 1, true);
            lettering.digits(c, digits, x + ROW_WIDTH - lettering.digitsWidth(digits), y, 0, 255);
            return;
        }
        if (lettering != null && lettering.digitsReady()) {
            int lw = c.textWidth(label);
            int dw = lettering.digitsWidth(digits);
            int dy = Math.max(0, (Lettering.DIGIT_H - c.textHeight(label)) / 2);
            c.text(label, x, y + dy, Ui.GOLD);
            lettering.digits(c, digits, Math.max(x + lw + 8, x + ROW_WIDTH - dw), y, 0, 255);
            return;
        }
        font.shadowed(c, label, x, y, Ui.GOLD, 2);
        int dw = font.width(c, digits) * (font.ownFont(digits) ? 2 : 1);
        font.shadowed(c, digits, Math.max(x + font.width(c, label) + 8, x + ROW_WIDTH - dw), y, Ui.TEXT, 2);
    }
}
