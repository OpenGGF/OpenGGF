package com.openggf.game.sonic1;

import com.openggf.data.Rom;
import com.openggf.game.GamePoses;
import com.openggf.game.RomDataSource;
import com.openggf.game.sonic1.constants.Sonic1Constants;
import com.openggf.level.Pattern;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.HashSet;

import static org.junit.jupiter.api.Assertions.*;

class TestSonic1GamePoses {
    @Test void aSyntheticAsymmetricMarkFollowsEachMappingAndFlip() throws Exception {
        var mark = new Pattern();
        mark.setPixel(2, 1, (byte) 7);
        var tiles = new Pattern[] { new Pattern(), mark };
        byte[] map = new byte[8 * 128];
        for (int pose = 0; pose < 8; pose++) {
            for (int cell = 0; cell < 64; cell++) {
                int at = 128 * pose + cell * 2;
                map[at] = (byte) (0x40 | (pose & 3) << 3);
                map[at + 1] = (byte) (Sonic1Constants.ARTTILE_SS_BG_FISH + (cell == 9 * pose ? 1 : 0));
            }
        }
        var set = Sonic1GamePoses.birdFish(map, tiles);
        // Both grid cells are excluded. Each unique mark moves towards the grid and then out.
        int[] chunks = {7, 6, 5, 2, 3, 4};
        assertEquals(chunks.length, set.frames().size());
        for (int pose = 0; pose < chunks.length; pose++) {
            int index = chunks[pose];
            int x = index * 8 + ((index & 1) == 0 ? 2 : 5);
            int y = index * 8 + ((index & 2) == 0 ? 1 : 6);
            assertEquals(7, set.frames().get(pose).pixel(y * 64 + x));
            assertEquals(0, set.frames().get(pose).pixel(0));
        }
        assertThrows(IOException.class, () -> Sonic1GamePoses.birdFish(new byte[128], tiles));
        map[2 * 128 + 1] = 0;
        assertThrows(IOException.class, () -> Sonic1GamePoses.birdFish(map, tiles));
    }

    @Test @RequiresRom(SonicGame.SONIC_1)
    void configuredGameCanSupplyBothCataloguesWithoutAnActiveStage() throws Exception {
        var rom = new Rom();
        try {
            assertTrue(rom.open(RomTestUtils.ensureSonic1RomAvailable().getPath()));
            var media = new RomDataSource(rom, "stock");
            var first = GamePoses.open(new Sonic1GameModule(), media);
            var second = GamePoses.open(new Sonic1GameModule(), media);
            assertEquals(6, first.pictures("special-bird-fish").frames().size());
            assertEquals(2, first.pictures("chopper").frames().size());
            for (var sheet : first.sheets()) {
                var signatures = new HashSet<String>();
                var frames = first.pictures(sheet.id()).frames();
                for (int i = 0; i < frames.size(); i++) {
                    var link = first.link(sheet.id(), i);
                    assertTrue(link.reference().changes().isEmpty());
                    assertEquals(link.reference(), second.link(sheet.id(), i).reference());
                    signatures.add(link.reference().hash());
                }
                assertEquals(frames.size(), signatures.size());
            }
        } finally {
            rom.close();
        }
    }
}
