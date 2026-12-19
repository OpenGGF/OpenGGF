package eggsky.surface;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/** The analysis visor's catalogue card must never cover the target it is analysing. */
class VisorCardTest {
    private static final int W = 400;
    private static final int CARD_W = 190;
    private static final int VITALS_BOTTOM = 79;

    @Test void cardTakesTheHalfAwayFromTheTarget() {
        for (float sx = 0; sx <= W; sx += 1) {
            int x0 = SurfaceHud.visorCardX(W, CARD_W, sx);
            int x1 = x0 + CARD_W;
            assertTrue(x0 >= 0 && x1 <= W, "card on screen for target at " + sx);
            // The target's centre (and a 12-pixel margin either side) stays clear of the card.
            assertTrue(sx + 12 <= x0 || sx - 12 >= x1 || (sx >= W / 2f - 12 && sx <= W / 2f + 12),
                    "card [" + x0 + "," + x1 + ") covers target at " + sx);
        }
        // A target right of centre, where the Egg Mobile faces it from the middle of the screen, used to be hidden.
        assertEquals(4, SurfaceHud.visorCardX(W, CARD_W, 255));
        assertEquals(W - CARD_W - 4, SurfaceHud.visorCardX(W, CARD_W, 140));
    }

    @Test void leftCardStartsBelowTheVitalsPanel() {
        assertEquals(VITALS_BOTTOM + 4, SurfaceHud.visorCardY(W, 255, VITALS_BOTTOM));
        assertEquals(40, SurfaceHud.visorCardY(W, 140, VITALS_BOTTOM));
    }
}
