package com.openggf.game.soniccd.flow;

import com.openggf.configuration.SonicConfiguration;
import com.openggf.game.GameMode;
import com.openggf.game.GameServices;
import com.openggf.game.internal.HostedDataSelect;
import com.openggf.game.soniccd.CdStagePayload;
import com.openggf.game.soniccd.backupram.CdSaveRecord;
import com.openggf.game.soniccd.backupram.CdSaveVariables;
import com.openggf.game.soniccd.program.CdProgramRequest;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class TestCdDonatedDataSelect {
    @Test
    void titleOpensBorrowedMenuAndResumesNativeCheckpoint() throws Exception {
        var config = GameServices.configuration();
        config.setSessionOverride(SonicConfiguration.CROSS_GAME_FEATURES_ENABLED, true);
        config.setSessionOverride(SonicConfiguration.CROSS_GAME_SOURCE, "s3k");
        config.setSessionOverride(SonicConfiguration.MAIN_CHARACTER_CODE, "knuckles");
        config.setSessionOverride(SonicConfiguration.SIDEKICK_CHARACTER_CODE, "");
        try (var flow = new CdFlowHarness(module -> {
            var record = CdSaveRecord.decode(new byte[CdSaveRecord.FILE_BYTES]);
            record.store(new CdSaveVariables(0x0206, 3, 0x60, 6, 0, 4, 0x15));
            CdFlowHarness.attachReadOnlySave(module, record);
        })) {
            flow.selectTitleOption(0);
            flow.until(() -> flow.loop.getCurrentGameMode() == GameMode.DATA_SELECT, 600, 0);
            var menu = flow.module.getGameService(HostedDataSelect.class);
            var payload = menu.summarize(1).payload();
            assertEquals(List.of(0, 2, 4), menu.collectibleIndices(payload));
            assertEquals(3, payload.get("goodFutures"));

            flow.idle(180);
            flow.module.getDataSelectProvider().draw();
            flow.step(CdFlowHarness.RIGHT, 0, false);
            flow.idle(60);
            flow.step(0, CdFlowHarness.A, false);
            flow.until(() -> flow.loop.getCurrentGameMode() == GameMode.LEVEL, 600, 0);

            assertEquals(CdStagePayload.R41A, flow.level().payload());
            assertEquals(CdProgramRequest.Route.CAMPAIGN, flow.scenes.flow().route());
            assertEquals(0x15, flow.scenes.timeStones());
            assertEquals("knuckles", flow.player().getCode());
        } finally {
            config.setSessionOverride(SonicConfiguration.CROSS_GAME_FEATURES_ENABLED, false);
            config.setSessionOverride(SonicConfiguration.MAIN_CHARACTER_CODE, "sonic");
        }
    }
}
