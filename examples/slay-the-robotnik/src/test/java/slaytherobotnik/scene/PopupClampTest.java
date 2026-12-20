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
}
