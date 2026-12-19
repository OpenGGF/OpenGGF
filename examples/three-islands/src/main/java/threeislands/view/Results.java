package threeislands.view;

import com.openggf.mods.scene.SceneCanvas;
import threeislands.art.Font;

/**
 * Stock-style results lettering for a won battle: a large heading with a smaller line under it,
 * and bonus rows (label left, count right) like the act results' TIME BONUS and RING BONUS.
 */
public final class Results {
    private static final int ROW_WIDTH = 144;
    private final Font font;
    private final Lettering lettering;

    public Results(Font font, Lettering lettering) {
        this.font = font;
        this.lettering = lettering;
    }

    /**
     * Heading centred on {@code centreX}; {@code sub} (may be empty) sits under it, set right
     * as the act results set GOT THROUGH under the player's name.
     */
    public void heading(SceneCanvas c, String title, String sub, int centreX, int y) {
        if (lettering != null && lettering.titleFits(title) && lettering.titleFits(sub)) {
            int tw = lettering.titleWidth(title);
            lettering.title(c, title, centreX - tw / 2, y);
            if (!sub.isEmpty()) lettering.title(c, sub, centreX - tw / 2 + 24, y + Lettering.TITLE_H);
            return;
        }
        int tw = font.width(title) * 3;
        font.draw(c, title, centreX - tw / 2 + 2, y + 2, 0xFF000000, 3);
        font.draw(c, title, centreX - tw / 2, y, Ui.TEXT, 3);
        if (!sub.isEmpty()) {
            int sw = font.width(sub) * 2;
            font.draw(c, sub, centreX - sw / 2 + 1, y + 29, 0xFF000000, 2);
            font.draw(c, sub, centreX - sw / 2, y + 28, Ui.GOLD, 2);
        }
    }

    /** A bonus row: label in yellow at {@code x}, its count right-aligned {@value #ROW_WIDTH} pixels on. */
    public void row(SceneCanvas c, String label, int value, int x, int y) {
        if (lettering != null && lettering.menuFits(label) && lettering.digitsReady()) {
            lettering.menu(c, label, x, y, 1, true);
            String digits = String.valueOf(value);
            lettering.digits(c, digits, x + ROW_WIDTH - lettering.digitsWidth(digits), y, 0, 255);
            return;
        }
        font.shadowed(c, label, x, y, Ui.GOLD, 2);
        String digits = String.valueOf(value);
        int dw = font.width(digits) * 2;
        font.shadowed(c, digits, x + ROW_WIDTH - dw, y, Ui.TEXT, 2);
    }
}
