package com.openggf.game.sonic3k;

import com.openggf.configuration.SonicConfiguration;
import com.openggf.data.Rom;
import com.openggf.data.RomByteReader;
import com.openggf.game.GameServices;
import com.openggf.game.session.EngineTiming;
import com.openggf.game.sonic3k.constants.Sonic3kObjectIds;
import com.openggf.game.sonic3k.constants.Sonic3kZoneIds;
import com.openggf.game.sonic3k.objects.Mhz1CutsceneKnucklesInstance;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.TestEnvironment;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import com.openggf.tools.HeadlessGameBoot;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.parallel.Isolated;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.Set;
import java.util.stream.Collectors;

import static com.openggf.game.sonic3k.Sonic3kObjectArtKeys.*;
import static org.junit.jupiter.api.Assertions.*;

@Isolated
@RequiresRom(SonicGame.SONIC_3K)
class TestMushroomHillCartridgeArt {
    @AfterEach
    void reset() {
        TestEnvironment.resetAll();
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void onlyTheLockedOnGameAdmitsTheRivalAndItsSheet(boolean skAlone) throws Exception {
        try (var source = new Rom(); var boot = new HeadlessGameBoot(320, 224)) {
            assertTrue(source.open(RomTestUtils.ensureSonic3kRomAvailable().getAbsolutePath()));
            var bytes = RomByteReader.fromRom(source);
            var config = GameServices.configuration();
            config.setSessionOverride(SonicConfiguration.MAIN_CHARACTER_CODE, "sonic");
            config.setSessionOverride(SonicConfiguration.SIDEKICK_CHARACTER_CODE, "");
            int mhz = Sonic3kZoneIds.ZONE_MHZ;
            var loop = boot.boot(skAlone ? bytes.window(0, 0x200000) : bytes, skAlone ? "S&K" : "S3K", mhz, 0);
            assertEquals(skAlone, Sonic3kCartridgePolicy.isStandaloneSk());
            for (int i = 0; i < 12; i++) loop.step();
            var sheets = assertInstanceOf(Sonic3kObjectArtProvider.class, GameServices.module().getObjectArtProvider());
            var prepared = Sonic3kObjectArtProvider.buildStandaloneArtSheets(GameServices.rom().getRom(), mhz, 0);
            var keys = prepared.sheets().stream().map(Sonic3kObjectArtProvider.PreparedStandaloneSheet::key)
                    .collect(Collectors.toSet());
            for (String intro : Set.of(KNUX_INTRO_LAYING, SK_INTRO_KNUCKLES, SK_INTRO_KNUCKLES_GRAB)) {
                assertNotNull(sheets.getSheet(intro), intro);
                assertTrue(keys.contains(intro), intro);
            }

            // Standalone normally starts beyond this placement. Exercise the native
            // deletion guard directly with the cartridge's own object at $0389.
            var level = GameServices.level();
            var placement = level.getCurrentLevel().getObjects().stream()
                    .filter(s -> s.objectId() == Sonic3kObjectIds.MHZ1_CUTSCENE_KNUCKLES)
                    .findFirst().orElseThrow();
            var rival = level.getObjectManager().createDynamicObject(() -> new Mhz1CutsceneKnucklesInstance(placement));
            assertNotNull(rival);
            rival.update((int) EngineTiming.vIntRunCounter().value(), GameServices.sprites().getMainPlayable());
            assertAll(
                    () -> assertEquals(skAlone, rival.isDestroyed(), "rival scene"),
                    () -> assertTrue(prepared.complete(), "all sheets for this cartridge were prepared"),
                    () -> assertEquals(!skAlone, keys.contains(CUTSCENE_KNUCKLES), "prepared rival sheet"),
                    () -> assertEquals(!skAlone, sheets.getSheet(CUTSCENE_KNUCKLES) != null, "live rival sheet"),
                    () -> assertEquals(!skAlone, new Sonic3kObjectArtProvider().ensureEncounterArtLoaded(
                            GameServices.rom().getRom(), null, CUTSCENE_KNUCKLES), "detached encounter sheet"),
                    () -> assertEquals(!skAlone, sheets.loadLookSheet(CUTSCENE_KNUCKLES) != null, "preview sheet"));
        }
    }
}
