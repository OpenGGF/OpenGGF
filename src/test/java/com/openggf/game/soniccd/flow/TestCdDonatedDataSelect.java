package com.openggf.game.soniccd.flow;

import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.data.RomGame;
import com.openggf.game.GameMode;
import com.openggf.game.GameServices;
import com.openggf.game.internal.DataSelectPreviewSource;
import com.openggf.game.internal.HostedDataSelect;
import com.openggf.game.save.SavePaths;
import com.openggf.game.save.SelectedTeam;
import com.openggf.game.soniccd.CdStagePayload;
import com.openggf.game.soniccd.CdTestMedia;
import com.openggf.game.soniccd.CdZone;
import com.openggf.game.soniccd.backupram.CdSaveRecord;
import com.openggf.game.soniccd.backupram.CdSaveVariables;
import com.openggf.game.soniccd.media.CdTestDisc;
import com.openggf.game.soniccd.objects.common.CdHud;
import com.openggf.game.soniccd.objects.common.CdTimeIcon;
import com.openggf.game.soniccd.objects.common.CdTitleCard;
import com.openggf.game.soniccd.program.CdProgramRequest;
import com.openggf.graphics.ScreenshotCapture;
import com.openggf.level.Palette;
import com.openggf.level.PaletteDisplayColor;
import com.openggf.tests.RomCatalogueFixture;
import com.openggf.tests.RomTestUtils;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.HashMap;

import static org.junit.jupiter.api.Assertions.*;

class TestCdDonatedDataSelect {
    @RegisterExtension
    static final CdTestDisc DISC = new CdTestDisc();

    private record SavedSessionOverride(SonicConfiguration key, boolean overridden, Object value) { }

    @ParameterizedTest
    @ValueSource(booleans = { false, true })
    void titleOpensBorrowedMenuAndResumesNativeCheckpoint(boolean custom, @TempDir Path saveRoot) throws Exception {
        Path cue = CdTestMedia.usaCue();
        File s3kRom = RomTestUtils.ensureSonic3kRomAvailable();
        Assumptions.assumeTrue(s3kRom != null,
                "S3K donor ROM is required for Sonic CD donated Data Select");
        var media = new HashMap<RomGame, Path>();
        media.put(RomGame.S3K, s3kRom.toPath());
        var team = custom ? new SelectedTeam("tails", List.of("knuckles")) : new SelectedTeam("knuckles", List.of());
        if (custom) {
            var s2Rom = RomTestUtils.ensureSonic2RomAvailable();
            Assumptions.assumeTrue(s2Rom != null, "Sonic 2 Tails requires the Sonic 2 cartridge");
            media.put(RomGame.S2, s2Rom.toPath());
        }
        String oldSaveRoot = System.getProperty(SavePaths.ROOT_PROPERTY);
        System.setProperty(SavePaths.ROOT_PROPERTY, saveRoot.toString());
        var config = GameServices.configuration();
        var savedOverrides = captureSessionOverrides(config,
                SonicConfiguration.CROSS_GAME_FEATURES_ENABLED,
                SonicConfiguration.CROSS_GAME_SOURCE,
                SonicConfiguration.CROSS_GAME_DONATIONS,
                SonicConfiguration.SONIC_2_ROM,
                SonicConfiguration.MAIN_CHARACTER_CODE,
                SonicConfiguration.SIDEKICK_CHARACTER_CODE,
                SonicConfiguration.SONIC_3K_ROM);
        config.setSessionOverride(SonicConfiguration.CROSS_GAME_FEATURES_ENABLED, true);
        config.setSessionOverride(SonicConfiguration.CROSS_GAME_SOURCE, custom ? "custom" : "s3k");
        config.setSessionOverride(SonicConfiguration.MAIN_CHARACTER_CODE, team.mainCharacter());
        config.setSessionOverride(SonicConfiguration.SIDEKICK_CHARACTER_CODE, String.join(",", team.sidekicks()));
        if (custom) {
            config.setSessionOverride(SonicConfiguration.CROSS_GAME_DONATIONS, "s2,s3k;save=s3k");
            config.clearSessionOverride(SonicConfiguration.SONIC_2_ROM);
        }
        config.clearSessionOverride(SonicConfiguration.SONIC_3K_ROM);
        try (var donorRom = RomCatalogueFixture.bind(config, GameServices.rom(), media)) {
            // Evict any stale secondary ROM reader cached earlier in this reused fork.
            GameServices.crossGameFeatures().resetState();
            GameServices.rom().close();
            try (var flow = new CdFlowHarness(DISC.borrow(cue), module -> {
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
                // Warmup leaves its last preview loaded. CD draws its title and HUD as level objects.
                var previewObjects = GameServices.level().getObjectManager().getActiveObjects();
                assertFalse(previewObjects.stream().anyMatch(CdTitleCard.class::isInstance),
                        "the incoming title card must stay out of the preview");
                assertFalse(previewObjects.stream().anyMatch(o -> o instanceof CdHud || o instanceof CdTimeIcon));
                assertFalse(flow.level().flags().ctrlLocked);
                flow.selectTitleOption(0);
                flow.until(() -> flow.loop.getCurrentGameMode() == GameMode.DATA_SELECT, 600, 0);
                var menu = flow.module.getGameService(HostedDataSelect.class);
                var payload = menu.summarize(1).payload();
                assertEquals(List.of(0, 2, 4), menu.collectibleIndices(payload));
                assertEquals(3, payload.get("goodFutures"));

                flow.idle(180);
                // A character patch asks for the presentation, while the title enters via the provider.
                var presentation = flow.module.getDataSelectPresentationProvider();
                assertSame(flow.module.getDataSelectProvider(), presentation);
                assertEquals(List.of(team), presentation.controller().availableTeams());
                presentation.draw();
                flow.step(CdFlowHarness.RIGHT, 0, false);
                flow.idle(60);
                presentation.draw();
                GameServices.graphics().flushScreenSpace();
                // The checkpoint has stones 1, 3 and 5. Sample the coloured facet of each
                // position after the stage preview has also used the menu's palette lines.
                var card = ScreenshotCapture.captureFramebuffer(320, 224);
                var stones = menu.collectibleArt(6);
                assertEquals(7, stones.icons().size());
                for (int bit = 0; bit < 7; bit++) {
                    var stone = stones.icons().get(bit);
                    int index = stone.paletteLine() * Palette.PALETTE_SIZE + stone.tile().getPixel(2, 3);
                    var colour = new Palette.Color();
                    colour.fromSegaFormat(stones.palettes(), index * Palette.BYTES_PER_COLOR);
                    int expected = PaletteDisplayColor.packed(colour, GameServices.graphics());
                    int actual = card.argb(123 + 7 * bit, 92) & 0xFFFFFF;
                    assertEquals((0x15 & (1 << bit)) != 0, actual == expected, "Time Stone " + (bit + 1));
                }
                flow.step(0, CdFlowHarness.A, false);
                flow.until(() -> flow.loop.getCurrentGameMode() == GameMode.LEVEL, 600, 0);

                assertEquals(CdStagePayload.R41A, flow.level().payload());
                assertTrue(GameServices.level().getObjectManager().getActiveObjects().stream()
                        .anyMatch(CdTitleCard.class::isInstance), "entering the real stage still presents its title");
                assertTrue(flow.level().flags().ctrlLocked);
                assertEquals(CdProgramRequest.Route.CAMPAIGN, flow.scenes.flow().route());
                assertEquals(0x15, flow.scenes.timeStones());
                assertEquals(team.mainCharacter(), flow.player().getCode());
                if (custom) {
                    assertEquals("s2", flow.player().currentCrossGameFeatures().getDonorGameId());
                    assertFalse(flow.player().getGameRules().playerCapability().tailsFlightEnabled());
                    var sidekick = GameServices.sprites().getRegisteredSidekicks().getFirst();
                    assertEquals(com.openggf.game.CharacterKey.KNUCKLES, sidekick.characterKey());
                    assertEquals("s3k", sidekick.currentCrossGameFeatures().getDonorGameId());
                    assertTrue(sidekick.getGameRules().playerCapability().glideAttacksEnabled());
                }
            } finally {
                GameServices.crossGameFeatures().resetState();
                GameServices.rom().close();
            }
        } finally {
            if (oldSaveRoot == null) System.clearProperty(SavePaths.ROOT_PROPERTY);
            else System.setProperty(SavePaths.ROOT_PROPERTY, oldSaveRoot);
            restoreSessionOverrides(config, savedOverrides);
        }
    }

    private static List<SavedSessionOverride> captureSessionOverrides(
            SonicConfigurationService config, SonicConfiguration... keys) {
        return Arrays.stream(keys)
                .map(key -> new SavedSessionOverride(
                        key,
                        config.hasSessionOverride(key),
                        config.hasSessionOverride(key) ? config.getConfigValue(key) : null))
                .toList();
    }

    private static void restoreSessionOverrides(
            SonicConfigurationService config, List<SavedSessionOverride> savedOverrides) {
        for (var saved : savedOverrides) {
            if (saved.overridden()) {
                config.setSessionOverride(saved.key(), saved.value());
            } else {
                config.clearSessionOverride(saved.key());
            }
        }
    }
}
