package com.openggf.game.sonic2.specialstage;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class TestHalfpipePerspective {
    @Test void negativeBaseIsSignedExactlyOnce() {
        for (int base : new int[] {(byte) 0xF8, 0xF8}) {
            var entry = new Sonic2PerspectiveData.PerspectiveEntry(128, base, 145, 182, 0, 255);
            assertEquals(174, entry.calculateScreenPosition(0x40, false)[1]);
        }
    }
}
