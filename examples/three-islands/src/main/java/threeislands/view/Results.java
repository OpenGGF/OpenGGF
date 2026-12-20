package threeislands.view;

import com.openggf.mods.scene.SceneCanvas;
import threeislands.art.Font;

/**
 * Stock-style results lettering for a won battle: a large heading with a smaller line under it,
 * and bonus rows (label left, count right) like the act results' TIME BONUS and RING BONUS.
 */
public final class Results {
    private static final int ROW_WIDTH = 144;
    /** Last opaque face row of a HUD digit in its 16-pixel cell, shadow excluded. */
    static final int DIGIT_FACE_BOTTOM = 10;
    /** Last opaque face row of a level-select letter in its cell, edge excluded. */
    static final int MENU_FACE_BOTTOM = 6;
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
            // One block, as the act results set SONIC GOT / THROUGH: the name from the block's left
            // edge, the second line ending at its right edge.
            int tw = lettering.titleWidth(title);
            int sw = sub.isEmpty() ? 0 : lettering.titleWidth(sub);
            int block = Math.max(tw, sw + 24);
            int left = centreX - block / 2;
            lettering.title(c, title, left, y);
            if (!sub.isEmpty()) lettering.title(c, sub, left + block - sw, y + Lettering.TITLE_H);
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
    public static int rowWidth() { return ROW_WIDTH; }

    public void row(SceneCanvas c, String label, int value, int x, int y) {
        if (lettering != null && lettering.menuFits(label) && lettering.digitsReady()) {
            // Glyph bottoms share one baseline (measured on the rendered tally): the HUD digits'
            // face fills rows 1-10 of their 16-pixel cell and the level-select face rows 1-6 of
            // its 8-pixel cell, each with a shadow row under it, so the label sits 4 rows down.
            // ObjArray_LevResults (sonic3k.asm:62964-63010) gives TIME BONUS and its count one Y.
            lettering.menu(c, label, x, y + DIGIT_FACE_BOTTOM - MENU_FACE_BOTTOM, 1, true);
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
