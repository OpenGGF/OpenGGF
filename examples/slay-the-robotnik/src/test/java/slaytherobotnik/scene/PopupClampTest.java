package slaytherobotnik.scene;

import static org.junit.jupiter.api.Assertions.assertEquals;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

/** Popups centred near a screen edge slide inward so their whole text reads. */
class PopupClampTest {
    @Test
    void relicNameNearTheLeftEdgeStaysInside() {
        // A relic's name pops centred at x 40; 80 pixels wide it would start at 0, and wider at <0.
        assertEquals(CombatView.POPUP_MARGIN, CombatView.popupLeft(100, 40, 400));
    }

    @Test
    void popupNearTheRightEdgeStaysInside() {
        assertEquals(400 - CombatView.POPUP_MARGIN - 60, CombatView.popupLeft(60, 390, 400));
    }

    @Test
    void popupWellInsideStaysCentred() {
        assertEquals(170, CombatView.popupLeft(60, 200, 400));
    }

    @Test
    void moveNameAboveATallBossStaysBelowTheHud() {
        // Screw Mobile's "DEPTH CHARGES" pops 24 px above a sprite whose top is near the HUD.
        assertEquals(RunScreen.HUD_HEIGHT + CombatView.POPUP_MARGIN_BELOW_HUD, CombatView.popupTop(18));
        assertEquals(RunScreen.HUD_HEIGHT + CombatView.POPUP_MARGIN_BELOW_HUD, CombatView.popupTop(-6.5f));
    }

    @Test
    void intentBobbingAtTheClampNeverTouchesTheHud() {
        float lowest = RunScreen.HUD_HEIGHT + CombatView.POPUP_MARGIN_BELOW_HUD - 1.5f;
        assertEquals(RunScreen.HUD_HEIGHT + CombatView.POPUP_MARGIN_BELOW_HUD, CombatView.popupTop(lowest));
    }

    @Test
    void popupWellBelowTheHudKeepsItsHeight() {
        assertEquals(120, CombatView.popupTop(120.2f));
    }

    // ------------------------------------------------------------ popup stacks near the HUD

    private static final int FLOOR = RunScreen.HUD_HEIGHT + CombatView.POPUP_MARGIN_BELOW_HUD - 1;

    private static CombatView.Box line(int x, int y, int w) {
        return new CombatView.Box(x, y, w, 7); // one outlined line of the bitmap face
    }

    private static void assertNoOverlap(CombatView.Box[] boxes, int[] tops, List<CombatView.Box> intents) {
        for (int i = 0; i < boxes.length; i++) {
            CombatView.Box a = new CombatView.Box(boxes[i].x(), tops[i], boxes[i].w(), boxes[i].h());
            assertTrue(a.y() >= FLOOR, "popup " + i + " rises into the HUD at " + a.y());
            for (int j = i + 1; j < boxes.length; j++) {
                CombatView.Box b = new CombatView.Box(boxes[j].x(), tops[j], boxes[j].w(), boxes[j].h());
                assertTrue(!a.overlapsColumns(b) || a.bottom() <= b.y() || b.bottom() <= a.y(),
                        "popups " + i + " and " + j + " overlap at rows " + a.y() + " and " + b.y());
            }
            for (CombatView.Box in : intents) {
                assertTrue(!a.overlapsColumns(in) || a.bottom() <= in.y() || in.bottom() <= a.y(),
                        "popup " + i + " covers the intent icon");
            }
        }
    }

    @Test
    void twoPopupsRisingTogetherAtTheHudKeepTheirOrderAndSpacing() {
        // Mecha Sonic: "-1 ARTIFACT" (spawned 10 rows higher) and "NEGATED" have both risen past the HUD floor.
        CombatView.Box[] boxes = {line(300, 20, 60), line(305, 30, 44)};
        int[] tops = CombatView.stackPopups(boxes, new float[] {40, 50}, List.of());
        assertEquals(FLOOR, tops[0]);
        assertEquals(FLOOR + 7 + CombatView.POPUP_STACK_GAP, tops[1]); // the natural 10-row pitch survives
        assertNoOverlap(boxes, tops, List.of());
    }

    @Test
    void threePopupsAtTheHudStackDownwardInOrder() {
        // Flame Craft's move name, a WEAK change and a damage number all at or above the floor in one column.
        CombatView.Box[] boxes = {line(280, 26, 70), line(290, 22, 40), new CombatView.Box(300, 30, 16, 12)};
        int[] tops = CombatView.stackPopups(boxes, new float[] {50, 46, 54}, List.of());
        assertEquals(FLOOR, tops[1]);
        assertTrue(tops[1] < tops[0] && tops[0] < tops[2], "order by how far each has risen");
        assertNoOverlap(boxes, tops, List.of());
    }

    @Test
    void popupsInOtherColumnsShareTheFloorRow() {
        CombatView.Box[] boxes = {line(40, 20, 50), line(300, 20, 50)};
        int[] tops = CombatView.stackPopups(boxes, new float[] {40, 40}, List.of());
        assertEquals(FLOOR, tops[0]);
        assertEquals(FLOOR, tops[1]);
    }

    @Test
    void statusPopupNeverCoversABossIntentAtTheHud() {
        // A tall boss: the intent is clamped to the floor, and "+2 WEAK" spawns in its rows.
        CombatView.Box intent = new CombatView.Box(290, FLOOR + 1, 40, 16);
        CombatView.Box[] boxes = {line(285, FLOOR + 4, 44), line(288, FLOOR - 6, 38)};
        int[] tops = CombatView.stackPopups(boxes, new float[] {FLOOR + 6, FLOOR + 4}, List.of(intent));
        assertTrue(tops[0] >= intent.bottom() && tops[1] >= intent.bottom(), "both stay under the icon");
        assertNoOverlap(boxes, tops, List.of(intent));
    }

    @Test
    void popupStartingOnALowIntentGoesAboveItWhenThereIsRoom() {
        CombatView.Box intent = new CombatView.Box(200, 100, 30, 16);
        CombatView.Box[] boxes = {line(195, 104, 40)};
        int[] tops = CombatView.stackPopups(boxes, new float[] {104}, List.of(intent));
        assertEquals(100 - 1 - 7, tops[0]);
        assertNoOverlap(boxes, tops, List.of(intent));
    }

    @Test
    void popupRisingFromBelowStopsUnderTheIntent() {
        CombatView.Box intent = new CombatView.Box(200, 100, 30, 16);
        CombatView.Box[] boxes = {line(195, 110, 40)}; // started at 130, has risen into the icon
        int[] tops = CombatView.stackPopups(boxes, new float[] {130}, List.of(intent));
        assertEquals(intent.bottom() + 1, tops[0]);
    }

    @Test
    void popupsWellBelowTheHudKeepTheirOwnRows() {
        CombatView.Box[] boxes = {line(100, 120, 40), line(100, 140, 40)};
        int[] tops = CombatView.stackPopups(boxes, new float[] {130, 150}, List.of());
        assertEquals(120, tops[0]);
        assertEquals(140, tops[1]);
    }
}
