package com.openggf.game.sonic2.audio.smps;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
@com.openggf.tests.rules.RequiresRom(com.openggf.tests.rules.SonicGame.SONIC_2)
class TestS2SfxBoundary {
    @Test void endSentinelIsExcluded() throws Exception {
        var loader = new Sonic2SmpsLoader(com.openggf.game.GameServices.rom().getRom());
        assertTrue(loader.isValidSfxId(0xf0));
        assertNotNull(loader.loadSfx(0xf0));
        assertFalse(loader.isValidSfxId(0xf1));
        assertNull(loader.loadSfx(0xf1));
    }
}
