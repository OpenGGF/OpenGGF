package eggsky.ui;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/** Tab rows used to pack their labels a pixel apart and run into the panel's edge in the native font. */
class TabRowTest {
    private static final String[] MENU = {"CARGO", "REFINE", "CRAFT", "RECHARGE", "TECH", "LOG", "SYSTEM"};

    @Test void tabsSpreadEvenlyEdgeToEdge() {
        Font f = new Font();
        int text = 0;
        for (String label : MENU) {
            text += f.width(label);
        }
        // From roomy down to the native font's room: 40 pixels left over once each label has 2 pixels a side.
        for (int w : new int[] {360, 300, text + MENU.length * 4 + 40}) {
            int[][] spans = Ui.tabSpans(f, MENU, 18, w);
            assertEquals(18, spans[0][0], "first tab on the row's left edge");
            assertEquals(18 + w, spans[6][0] + spans[6][1], "last tab on its right edge at width " + w);
            int min = Integer.MAX_VALUE;
            int max = 0;
            for (int i = 0; i < spans.length; i++) {
                assertTrue(spans[i][1] >= f.width(MENU[i]) + 4, "label padded");
                if (i > 0) {
                    int gap = spans[i][0] - spans[i - 1][0] - spans[i - 1][1];
                    min = Math.min(min, gap);
                    max = Math.max(max, gap);
                }
            }
            assertTrue(min >= Ui.TAB_GAP, "gap " + min + " at width " + w);
            assertTrue(max - min <= 1, "even gaps " + min + ".." + max);
        }
    }
}
