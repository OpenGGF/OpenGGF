package slaytherobotnik.scene;

import static org.junit.jupiter.api.Assertions.assertEquals;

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
}
