package eggsky.surface;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/** The analysis visor's catalogue card must cover neither the target it is analysing nor the Egg Mobile. */
class VisorCardTest {
    private static final int W = 400;
    /** 23 characters of the native font plus margins. */
    private static final int WANTED = 195;
    private static final int VITALS_BOTTOM = 79;
    /** The Egg Mobile's half-width (Ship.halfWidth) plus the visor's 6-pixel margin, centred on screen. */
    private static final float SHIP_L = 200 - 28;
    private static final float SHIP_R = 200 + 28;

    @Test void cardKeepsClearOfTheShipAndTheTarget() {
        for (float tx = 0; tx <= W; tx += 1) {
            float tl = tx - 14;
            float tr = tx + 14;
            if (tr > SHIP_L - 6 && tl < SHIP_R + 6) {
                continue; // a target under the ship: there is no side away from it
            }
            int[] card = SurfaceHud.visorCard(W, WANTED, SHIP_L, SHIP_R, tl, tr, VITALS_BOTTOM);
            int x0 = card[0];
            int x1 = card[0] + card[2];
            assertTrue(x0 >= 0 && x1 <= W, "card on screen for target at " + tx);
            assertTrue(card[2] >= SurfaceHud.VISOR_CARD_MIN && card[2] <= WANTED, "width " + card[2]);
            // It used to stretch 195 pixels from an edge, across the middle of the screen and Eggman himself.
            assertTrue(x1 <= SHIP_L || x0 >= SHIP_R, "card [" + x0 + "," + x1 + ") covers the ship");
            assertTrue(x1 <= tl || x0 >= tr, "card [" + x0 + "," + x1 + ") covers target at " + tx);
        }
    }

    @Test void cardTakesTheSideAwayFromTheTarget() {
        int[] right = SurfaceHud.visorCard(W, WANTED, SHIP_L, SHIP_R, 250, 280, VITALS_BOTTOM);
        assertEquals(4, right[0], "target right of the ship: card on the left");
        assertEquals(VITALS_BOTTOM + 4, right[1], "below the vitals panel");
        int[] left = SurfaceHud.visorCard(W, WANTED, SHIP_L, SHIP_R, 110, 140, VITALS_BOTTOM);
        assertEquals(W - 4, left[0] + left[2], "target left of the ship: card on the right");
        assertEquals(40, left[1]);
    }
}
