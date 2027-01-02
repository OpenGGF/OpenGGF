package com.openggf.game.soniccd.special;

import com.openggf.game.soniccd.CdDiscDataSource;
import com.openggf.game.soniccd.CdReleaseVariant;
import com.openggf.game.soniccd.CdTestMedia;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class TestCdRegionalSpecialStages {
    @Test
    void regionalStagesUseTheirOwnMovementDemoRecordingsAndResults() throws Exception {
        for (var region : List.of(CdReleaseVariant.JAPAN, CdReleaseVariant.EUROPE)) {
            try (var disc = CdDiscDataSource.open(CdTestMedia.disc(region))) {
                var assets = CdSpecialStageAssets.load(disc);
                for (int id = 0; id < CdSpecialStageAssets.STAGE_COUNT; id++) {
                    var entry = id == 7 ? CdSpecialStageEntry.secret() : CdSpecialStageEntry.normal(id, 0);
                    var session = new CdSpecialStageSession(assets, entry);
                    var stage = session.stage();
                    for (int n = 0; n < 400 && stage.stageInactive(); n++) session.frame(0);
                    assertFalse(stage.stageInactive(), region + " stage " + id);
                    int yaw = stage.sonic().yaw();
                    stage.update(4, 0);
                    // ObjSonic_Rotate (Special Stage/Objects/Sonic/Main.asm:1053-1073).
                    int step = region == CdReleaseVariant.EUROPE ? 0x73333 : 0x60000;
                    assertEquals((yaw + step) & 0x1FFFFFF, stage.sonic().yaw());
                }
                // Native attract runs, including the update that precedes the fade.
                if (region.pal()) {
                    checkDemo(assets, 0, 649, 3, 20, 52);
                    checkDemo(assets, 5, 401, 0, 120, 55);
                } else {
                    checkDemo(assets, 0, 525, 0, 160, 81);
                    checkDemo(assets, 5, 677, 4, 60, 71);
                }
                var result = new CdSpecialStageResult(0, true, 0, 1, 1, 3, 4, false, true);
                var tally = new CdSpecialStageResults(result, 0, 5000, 3, assets, ignored -> { });
                boolean heardTally = false;
                for (int n = 0; n < 600 && !tally.isComplete(); n++) {
                    tally.frame(false);
                    heardTally |= tally.sounds().contains(CdSpecialSound.TALLY);
                }
                assertTrue(tally.isComplete());
                assertEquals(140, tally.score());
                assertEquals(region != CdReleaseVariant.EUROPE, heardTally);
            }
        }
    }

    private static void checkDemo(CdSpecialStageAssets assets, int id, int updates, int ufos, int rings, int timer)
            throws Exception {
        var demo = new CdSpecialStageSession(assets, CdSpecialStageEntry.demo(id));
        for (int n = 0; n < 3000 && !demo.ended(); n++) demo.frame(0);
        String label = assets.variant() + " demo " + (id + 1);
        assertTrue(demo.ended(), label);
        assertEquals(updates, demo.stage().updates(), label);
        assertEquals(ufos, demo.result().ufosLeft(), label);
        assertEquals(rings, demo.result().rings(), label);
        assertEquals(timer, demo.result().timer(), label);
        assertFalse(demo.result().showsResults(), label);
    }
}
