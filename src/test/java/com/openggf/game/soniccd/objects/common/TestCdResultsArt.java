package com.openggf.game.soniccd.objects.common;

import com.openggf.game.GameServices;
import com.openggf.game.soniccd.CdStagePayload;
import com.openggf.game.soniccd.SonicCdGameModule;
import com.openggf.game.soniccd.SonicCdZoneRegistry;
import com.openggf.game.soniccd.media.CdTestDisc;
import com.openggf.game.soniccd.objects.art.CdObjectArtProvider;
import com.openggf.tools.HeadlessGameBoot;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

/**
 * The results draw frames 0, 1 and 2 + act (ObjResults_InitData, Results/Main.asm:355-359) of the good- or bad-future
 * table, so each table needs its five frames (Results/Data/Mappings.asm:7-33) and no more. The good-future act line,
 * "FUTURE IN ZONE n", was lost when the table's length was measured from its bytes.
 */
class TestCdResultsArt {
    @RegisterExtension
    static final CdTestDisc DISC = new CdTestDisc();

    @ParameterizedTest
    @EnumSource(value = CdStagePayload.class, names = {"R11A", "R11C", "R42C", "R73C"})
    void eachResultsTableHasItsHeaderCountersAndThreeActLines(CdStagePayload payload) throws Exception {
        var disc = DISC.borrow();
        try (var boot = new HeadlessGameBoot(320, 224)) {
            boot.boot(disc, new SonicCdGameModule(), SonicCdZoneRegistry.zoneIndex(payload),
                    SonicCdZoneRegistry.actIndex(payload));
            var art = GameServices.module().getGameService(CdObjectArtProvider.class);
            for (String key : new String[] {CommonObjectArt.RESULTS_BAD, CommonObjectArt.RESULTS_GOOD,
                    CommonObjectArt.RESULTS_BAD_SSZ3, CommonObjectArt.RESULTS_GOOD_SSZ3}) {
                var sheet = art.getSheet(key);
                assertEquals(5, sheet.getFrameCount(), payload + " " + key);
                for (int frame = 0; frame < 5; frame++) {
                    assertFalse(sheet.getFrame(frame).pieces().isEmpty(), payload + " " + key + " frame " + frame);
                }
            }
        }
    }
}
