package openggf.timeattack.ui;

import com.openggf.mods.ui.PixelCanvas;
import org.junit.jupiter.api.Test;

import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;

/** The rule that lets one row mix faces: whichever draws a label, its letters stand on the same rows. */
class TestLocalizedText {
    /** An H the host's shaped face draws, as it does every Arabic, Hindi, Bengali or Thai text. */
    private static final String SHAPED = "\u2066H\u2069";

    @Test
    void capitalsCoverTheSameRowsInEveryFace() {
        int[] capitals = {20, 26};
        assertArrayEquals(capitals, rows(canvas -> LocalizedText.drawCompact(canvas, "H", 10, 20, 0xFFFFFFFF)));
        assertArrayEquals(capitals, rows(canvas -> LocalizedText.drawCompact(canvas, "H", 10, 20, 0xFFFFFFFF, true)));
        assertArrayEquals(capitals, rows(canvas -> LocalizedText.drawCompact(canvas, SHAPED, 10, 20, 0xFFFFFFFF)));
    }

    @Test
    void bodyLinesShareABaselineInARowOfAnyHeight() {
        for (int height = LocalizedText.SHAPED_LINE; height <= 26; height++) {
            int row = height;
            assertArrayEquals(rows(canvas -> LocalizedText.drawBodyInRow(canvas, "H", 10, 20, row, 0xFFFFFFFF)),
                    rows(canvas -> LocalizedText.drawBodyInRow(canvas, SHAPED, 10, 20, row, 0xFFFFFFFF)),
                    "in a row of " + height);
        }
    }

    /** The first and last rows {@code draw} puts bright pixels on. */
    private static int[] rows(Consumer<PixelCanvas> draw) {
        int[] rows = {Integer.MAX_VALUE, Integer.MIN_VALUE};
        draw.accept(new PixelCanvas() {
            @Override public int width() { return 320; }
            @Override public int height() { return 224; }
            @Override public void fill(int x, int y, int w, int h, int argb) {
                if ((argb & 0xFF) < 0x80) return; // the shaped face's dark outline
                rows[0] = Math.min(rows[0], y);
                rows[1] = Math.max(rows[1], y + h - 1);
            }
        });
        return rows;
    }
}
