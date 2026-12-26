package com.openggf.game.sonic2;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import com.openggf.data.RomByteReader;
import com.openggf.game.GameServices;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;

@RequiresRom(SonicGame.SONIC_2)
class TestMtzSpikeArt {
    @Test void allFourChildDirectionsUseObj68() throws Exception {
        var rom = GameServices.rom().getRom();
        var art = new Sonic2ObjectArt(rom, RomByteReader.fromRom(rom));
        var spike = art.loadMTZSpikeSheet();
        assertTrue(spike.getFrameCount() >= 4);
        for (int i = 0; i < 4; i++) {
            assertEquals(1, spike.getFrame(i).pieces().size());
            var piece = spike.getFrame(i).pieces().getFirst();
            assertEquals((i & 1) == 0 ? 1 : 4, piece.widthTiles());
            assertEquals((i & 1) == 0 ? 4 : 1, piece.heightTiles());
            assertEquals((i & 1) * 4, piece.tileIndex());
            assertEquals(i == 0, piece.vFlip());
            assertEquals(i == 3, piece.hFlip());
        }
    }
}
