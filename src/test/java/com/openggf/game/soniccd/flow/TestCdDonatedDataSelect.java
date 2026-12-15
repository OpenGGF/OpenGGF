package com.openggf.game.soniccd.flow;

import com.openggf.configuration.SonicConfiguration;
import com.openggf.data.RomGame;
import com.openggf.game.GameMode;
import com.openggf.game.GameServices;
import com.openggf.game.internal.HostedDataSelect;
import com.openggf.game.internal.DataSelectPreviewSource;
import com.openggf.game.save.SavePaths;
import com.openggf.game.soniccd.CdTestMedia;
import com.openggf.game.soniccd.CdZone;
import com.openggf.tests.RomCatalogueFixture;
import com.openggf.tests.RomTestUtils;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.nio.file.Path;
import java.util.Arrays;
import com.openggf.game.soniccd.CdStagePayload;
import com.openggf.game.soniccd.backupram.CdSaveRecord;
import com.openggf.game.soniccd.backupram.CdSaveVariables;
import com.openggf.game.soniccd.program.CdProgramRequest;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class TestCdDonatedDataSelect {
    @Test
    void titleOpensBorrowedMenuAndResumesNativeCheckpoint(@TempDir Path saveRoot) throws Exception {
        CdTestMedia.usaCue();
        File s3kRom = RomTestUtils.ensureSonic3kRomAvailable();
        assertNotNull(s3kRom, "S3K donor ROM is required for Sonic CD donated Data Select");
        String oldSaveRoot = System.getProperty(SavePaths.ROOT_PROPERTY);
        System.setProperty(SavePaths.ROOT_PROPERTY, saveRoot.toString());
        var config = GameServices.configuration();
        config.setSessionOverride(SonicConfiguration.CROSS_GAME_FEATURES_ENABLED, true);
        config.setSessionOverride(SonicConfiguration.CROSS_GAME_SOURCE, "s3k");
        config.setSessionOverride(SonicConfiguration.MAIN_CHARACTER_CODE, "knuckles");
        config.setSessionOverride(SonicConfiguration.SIDEKICK_CHARACTER_CODE, "");
        try (var donorRom = RomCatalogueFixture.bind(config, GameServices.rom(),
                Map.of(RomGame.S3K, s3kRom.toPath()));
             var flow = new CdFlowHarness(module -> {
            var record = CdSaveRecord.decode(new byte[CdSaveRecord.FILE_BYTES]);
            record.store(new CdSaveVariables(0x0206, 3, 0x60, 6, 0, 4, 0x15));
            CdFlowHarness.attachReadOnlySave(module, record);
        })) {
            var previews = flow.module.getGameService(DataSelectPreviewSource.class).loadCachedPreviews();
            assertEquals(CdZone.values().length, previews.size(), "preview warmup generates all CD zones");
            for (var preview : previews.values()) {
                assertEquals(80, preview.width());
                assertEquals(56, preview.height());
                assertTrue(Arrays.stream(preview.pixels()).distinct().limit(8).count() >= 8,
                        "preview contains rendered stage detail");
            }
            assertEquals(previews.size(), previews.values().stream()
                    .map(preview -> Arrays.hashCode(preview.pixels())).distinct().count());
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
            flow.module.getDataSelectProvider().draw();
            flow.step(0, CdFlowHarness.A, false);
            flow.until(() -> flow.loop.getCurrentGameMode() == GameMode.LEVEL, 600, 0);

            assertEquals(CdStagePayload.R41A, flow.level().payload());
            assertEquals(CdProgramRequest.Route.CAMPAIGN, flow.scenes.flow().route());
            assertEquals(0x15, flow.scenes.timeStones());
            assertEquals("knuckles", flow.player().getCode());
        } finally {
            if (oldSaveRoot == null) System.clearProperty(SavePaths.ROOT_PROPERTY);
            else System.setProperty(SavePaths.ROOT_PROPERTY, oldSaveRoot);
            config.clearSessionOverride(SonicConfiguration.CROSS_GAME_FEATURES_ENABLED);
            config.clearSessionOverride(SonicConfiguration.CROSS_GAME_SOURCE);
            config.clearSessionOverride(SonicConfiguration.MAIN_CHARACTER_CODE);
            config.clearSessionOverride(SonicConfiguration.SIDEKICK_CHARACTER_CODE);
        }
    }
}
