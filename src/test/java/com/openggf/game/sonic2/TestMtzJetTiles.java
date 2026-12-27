package com.openggf.game.sonic2;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
@com.openggf.tests.rules.RequiresRom(com.openggf.tests.rules.SonicGame.SONIC_2)
class TestMtzJetTiles {
    @Test
    void bothJetFramesHaveBackingArt() throws Exception {
        var rom = com.openggf.game.GameServices.rom().getRom();
        var sheet = new Sonic2ObjectArt(rom, com.openggf.data.RomByteReader.fromRom(rom)).loadMTZBossSheet();
        for (int frame = 0; frame < 2; frame++) {
            var jet = sheet.getFrame(frame).pieces().getFirst();
            assertEquals(0x1E4 + frame * 4, jet.tileIndex());
            assertEquals(4, jet.widthTiles() * jet.heightTiles());
            for (int tile = jet.tileIndex(); tile < jet.tileIndex() + 4; tile++) {
                assertTrue(tile < sheet.getPatterns().length, "Missing exhaust tile " + tile);
                assertNotNull(sheet.getPatterns()[tile]);
            }
        }
    }
}
