package eggsky.station;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/** In one row the native font's SELL BUY TECH JOBS FIX GO touched each other and the panel's edge. */
class StationTabsTest {
    @Test void stationTabsFormTwoRowsInsideThePanel() {
        int px = 206;
        int pw = 188;
        int[][] cells = StationMode.tabCells(px, 6, pw);
        for (int i = 0; i < cells.length; i++) {
            int[] r = cells[i];
            assertTrue(r[0] >= px + 6 && r[0] + r[2] <= px + pw - 6, "cell " + i + " inside the panel");
            // REPAIR, the longest label, in the native font's 8-pixel letters, with room either side.
            assertTrue(r[2] >= 6 * 8 + 4, "cell " + i + " fits REPAIR");
            if (i % 3 > 0) {
                assertEquals(eggsky.ui.Ui.TAB_GAP, r[0] - cells[i - 1][0] - cells[i - 1][2], "gap before " + i);
            }
        }
        assertTrue(cells[3][1] >= cells[0][1] + cells[0][3] + 2, "rows apart");
    }
}
