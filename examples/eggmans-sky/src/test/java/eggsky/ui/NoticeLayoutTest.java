package eggsky.ui;

import eggsky.Game;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Banners and red warnings keep to the space each screen gives them: on the surface they used to sit at y 34-90
 * over the vitals panel (NOTHING TO RECHARGE, LAUNCH THRUSTERS NEED FUEL, PLANET DISCOVERED), and a menu's
 * warning covered its tabs and lists.
 */
class NoticeLayoutTest {
    private static final int VITALS_BOTTOM = 79;
    private final Game g = new Game();

    private static final int VITALS_RIGHT = 125;

    /** The surface's slot: the column beside the vitals panel, below the planet's three name lines. */
    private Toasts.Layout surface(boolean visor) {
        return new Toasts.Layout(VITALS_RIGHT + 3, g.width - 3, 35, false, 90, !visor, !visor, VITALS_BOTTOM - 2);
    }

    private static boolean overlaps(int[] r, int x0, int y0, int x1, int y1) {
        return r[0] < x1 && r[0] + r[2] > x0 && r[1] < y1 && r[1] + r[3] > y0;
    }

    @Test void surfaceNoticesKeepClearOfTheVitalsPanel() {
        Toasts t = new Toasts();
        t.warning("NOTHING TO RECHARGE LAUNCH THRUSTERS", Ui.RED);
        int[] w = t.warningRect(g, surface(false));
        assertFalse(overlaps(w, 3, 3, VITALS_RIGHT, VITALS_BOTTOM), "warning " + java.util.Arrays.toString(w));
        assertTrue(w[0] + w[2] <= g.width, "warning on screen");
        for (String[] banner : new String[][] {{"PLANET DISCOVERED", "BEJYHAU  +150 RINGS"},
                {"NEW DISCOVERY", "ZHAUMEE SHROOM   +120 RINGS  +3 SHARDS"},
                {"ALL SEVEN CHAOS EMERALDS!", "The galactic core is open to you"}}) {
            t.clear();
            t.banner(banner[0], banner[1], 0xFF60FF90);
            int[] b = t.bannerRect(g, surface(false));
            assertFalse(overlaps(b, 3, 3, VITALS_RIGHT, VITALS_BOTTOM), banner[0] + " " + java.util.Arrays.toString(b));
            assertTrue(b[0] >= 0 && b[0] + b[2] <= g.width, banner[0] + " on screen");
        }
    }

    @Test void theVisorCardHoldsNoticesWithoutSpendingTheirTime() {
        Toasts t = new Toasts();
        t.warning("LAUNCH THRUSTERS NEED FUEL", Ui.RED);
        t.banner("NEW DISCOVERY", "ZHAUMEE SHROOM", 0xFF60FFB0);
        for (int i = 0; i < 1000; i++) {
            t.update(false, false);
        }
        assertNull(t.warningRect(g, surface(true)), "nothing draws under the catalogue card");
        assertNull(t.bannerRect(g, surface(true)));
        assertTrue(t.warningShowing(), "the held warning keeps its full time");
        t.add("CARBON +24", 0xFF60FF70);
        for (int i = 0; i < 1000; i++) {
            t.update(false, false);
        }
        assertEquals(1, t.toastCount(), "a held toast waits with the warning");
        assertNotNull(t.warningRect(g, surface(false)), "and shows once the card closes");
        for (int i = 0; i < 151; i++) {
            t.update(true, true);
        }
        assertFalse(t.warningShowing());
        assertNotNull(t.bannerRect(g, surface(false)), "the banner follows its warning");
    }

    @Test void bottomSlotsStayInTheirColumnAboveTheirEdge() {
        Toasts t = new Toasts();
        t.warning("NOT ENOUGH RINGS (12,500)", Ui.RED);
        Toasts.Layout station = Toasts.Layout.bottom(6, 200, g.height - 26);
        int[] w = t.warningRect(g, station);
        assertTrue(w[0] >= 6 && w[0] + w[2] <= 200, "inside the station's left column");
        assertEquals(g.height - 26, w[1] + w[3], "standing on the rings panel");
        t.banner("INSTALLED", "HULL PLATING II", 0xFF60E0FF);
        assertNull(t.bannerRect(g, station), "no banner over a menu screen");
    }

    @Test void longToastsWrapInTheRightHalfClearOfTheShip() {
        Toasts t = new Toasts();
        t.add("REFUEL: DI-HYDROGEN OR EGG FUEL", 0xFFFFC080);
        t.add("RECHARGE WITH DI-HYDROGEN OR EGG FUEL TO LAUNCH FROM THE SURFACE", 0xFFFFC080);
        for (int[] r : t.toastRects(g, surface(false))) {
            // Used to span x 92-398 at y 90, straight across the Egg Mobile in the middle of the screen.
            assertTrue(r[0] >= g.width / 2 + 20 && r[0] + r[2] <= g.width, java.util.Arrays.toString(r));
        }
    }

    @Test void aBottomSlotShowsOnlyItsNewestToasts() {
        Toasts t = new Toasts();
        Toasts.Layout station = Toasts.Layout.bottom(6, 200, g.height - 26);
        t.add("SOLD 50 FERRITE DUST +800", 0xFF60FF70);
        t.add("SOLD 50 PURE FERRITE +1,600", 0xFF60FF70);
        t.add("SOLD 50 CONDENSED CARBON +1,400", 0xFF60FF70);
        java.util.List<int[]> rects = t.toastRects(g, station);
        assertEquals(2, rects.size(), "a third used to climb over the station's Egg Mobile");
        assertEquals(g.height - 28, rects.get(0)[1] + rects.get(0)[3], "the newest sits on the rings panel");
    }

    @Test void bannerSubtitlesWrapBetweenTheirGroups() {
        assertEquals(java.util.List.of("ZHAUMEE SHROOM  +120 RINGS", "+3 SHARDS"),
                Toasts.wrapGroups("ZHAUMEE SHROOM   +120 RINGS  +3 SHARDS", 30));
        assertEquals(java.util.List.of("BEJYHAU  +150 RINGS"), Toasts.wrapGroups("BEJYHAU  +150 RINGS", 30));
        assertEquals(java.util.List.of("Sonic and Tails bail out.", "+800 rings"),
                Toasts.wrapGroups("Sonic and Tails bail out. +800 rings", 26));
    }

    @Test void longNamesStopShortOfTheirValueColumn() {
        Font f = new Font();
        String name = Ui.clip(f, "MAGNETISED FERRITE", 90);
        assertTrue(f.width(name) <= 90, name);
        assertTrue(name.endsWith("."), name);
        assertEquals("OXYGEN", Ui.clip(f, "OXYGEN", 90));
    }
}
