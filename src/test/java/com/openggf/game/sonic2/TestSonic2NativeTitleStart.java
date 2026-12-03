package com.openggf.game.sonic2;

import com.openggf.configuration.SonicConfiguration;
import com.openggf.data.RomByteReader;
import com.openggf.game.GameServices;
import com.openggf.game.internal.NativeLevelLoadPhaseAdmission.Decision;
import com.openggf.game.internal.NativeLevelLoadPhaseAdmission.Phase;
import com.openggf.game.sonic2.titlecard.TitleCardManager;
import com.openggf.game.sonic2.titlecard.TitleCardNativeDisplayAccess;
import com.openggf.level.NativeLevelLoadAccess;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import com.openggf.tools.HeadlessGameBoot;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

@RequiresRom(SonicGame.SONIC_2)
class TestSonic2NativeTitleStart {
    @Test
    void chemicalPlantPylonOccupiesItsReservedSlotDuringTitleStart() throws Exception {
        var path = RomTestUtils.ensureSonic2RomAvailable().toPath();
        try (var boot = new HeadlessGameBoot(320, 224)) {
            var config = GameServices.configuration();
            var oldMain = config.getString(SonicConfiguration.MAIN_CHARACTER_CODE);
            var oldSidekick = config.getString(SonicConfiguration.SIDEKICK_CHARACTER_CODE);
            var oldCrossGame = config.getBoolean(SonicConfiguration.CROSS_GAME_FEATURES_ENABLED);
            try {
                config.setConfigValue(SonicConfiguration.MAIN_CHARACTER_CODE, "sonic");
                config.setConfigValue(SonicConfiguration.SIDEKICK_CHARACTER_CODE, "");
                config.setConfigValue(SonicConfiguration.CROSS_GAME_FEATURES_ENABLED, false);
                var loop = boot.boot(path, 0, 0);
                var level = GameServices.level();
                NativeLevelLoadAccess.beginRepresentedTimingRun(level, phase -> Decision.RESUME);

                level.loadZoneAndAct(1, 0);
                assertTrue(NativeLevelLoadAccess.isPending(level));
                for (int row = 0; row < 300 && NativeLevelLoadAccess.isPending(level); row++) {
                    loop.step();
                }

                assertFalse(NativeLevelLoadAccess.isPending(level));
                var objects = level.getObjectManager();
                assertEquals(0x7C, objects.objectIdInSlot(13), "CPZPylon at $FFFFB340");
                assertEquals(0x19, objects.objectIdInSlot(16), "First layout object at $FFFFB400");
            } finally {
                config.setConfigValue(SonicConfiguration.MAIN_CHARACTER_CODE, oldMain);
                config.setConfigValue(SonicConfiguration.SIDEKICK_CHARACTER_CODE, oldSidekick);
                config.setConfigValue(SonicConfiguration.CROSS_GAME_FEATURES_ENABLED, oldCrossGame);
            }
        }
    }

    @Test
    void countedUploadHandsOffToThePreparedTitlePassBeforeLeaveIsArmed() throws Exception {
        var path = RomTestUtils.ensureSonic2RomAvailable().toPath();
        try (var boot = new HeadlessGameBoot(320, 224)) {
            var config = GameServices.configuration();
            var oldMain = config.getString(SonicConfiguration.MAIN_CHARACTER_CODE);
            var oldSidekick = config.getString(SonicConfiguration.SIDEKICK_CHARACTER_CODE);
            var oldCrossGame = config.getBoolean(SonicConfiguration.CROSS_GAME_FEATURES_ENABLED);
            try {
                config.setConfigValue(SonicConfiguration.MAIN_CHARACTER_CODE, "sonic");
                config.setConfigValue(SonicConfiguration.SIDEKICK_CHARACTER_CODE, "");
                config.setConfigValue(SonicConfiguration.CROSS_GAME_FEATURES_ENABLED, false);
                var loop = boot.boot(path, 0, 0);
                var level = GameServices.level();
                var title = assertInstanceOf(TitleCardManager.class, GameServices.module().getTitleCardProvider());
                var reader = RomByteReader.fromRom(GameServices.rom().getRom());
                var inputs = new Sonic2InitialObjectInputs(reader, 0x15FD8);
                String playableArt = inputs.inputs(0x01, Sonic2InitialObjectInputs.Cut.PLAYABLE_ART_PUBLICATION)
                        .fingerprint(Phase.INITIAL_OBJECTS.wireName());
                String switcher = inputs.inputs(0x03, Sonic2InitialObjectInputs.Cut.DISPATCH)
                        .fingerprint(Phase.INITIAL_OBJECTS.wireName());
                var events = new ArrayList<String>();
                int[] clockAtCut = {-1};
                boolean[] zeroServiced = {false};
                NativeLevelLoadAccess.beginRepresentedTimingRun(level, phase -> {
                    if (phase.phase() == Phase.INITIAL_OBJECTS && switcher.equals(phase.fingerprint())) {
                        if (clockAtCut[0] < 0) {
                            clockAtCut[0] = level.getObjectManager().getVblaCounter();
                            events.add("hold switcher");
                            return Decision.HOLD;
                        }
                        if (!zeroServiced[0]) {
                            zeroServiced[0] = true;
                            events.add("service zero");
                            return Decision.VINT_0;
                        }
                        assertEquals(clockAtCut[0] + 1, level.getObjectManager().getVblaCounter());
                        assertFalse(TitleCardNativeDisplayAccess.read(title).leaving());
                    }
                    if (phase.phase() == Phase.INITIAL_OBJECTS && playableArt.equals(phase.fingerprint())) {
                        events.add("submit playable art");
                    } else if (phase.phase() != Phase.INITIAL_OBJECTS) {
                        events.add(phase.phase().wireName());
                    }
                    return Decision.RESUME;
                });

                level.loadZoneAndAct(4, 0); // Hill Top 1 exercises the patched pattern upload.
                assertTrue(NativeLevelLoadAccess.isPending(level));
                assertNull(level.getCurrentLevel().getMap(), "only the title prefix is resident");
                assertEquals(0, level.getCurrentLevel().getPatternCount(), "zone tile decode has not run");
                for (int row = 0; row < 300 && NativeLevelLoadAccess.isPending(level); row++) {
                    loop.step();
                }

                assertFalse(NativeLevelLoadAccess.isPending(level));
                assertEquals(List.of("level_data_decode", "level_setup", "initial_placement", "submit playable art",
                        "hold switcher", "service zero", "initial_presentation"), events);
                assertTrue(TitleCardNativeDisplayAccess.read(title).leaving());
                assertNotNull(level.getCurrentLevel().getMap());
                assertTrue(level.getCurrentLevel().getPatternCount() > 0);
            } finally {
                config.setConfigValue(SonicConfiguration.MAIN_CHARACTER_CODE, oldMain);
                config.setConfigValue(SonicConfiguration.SIDEKICK_CHARACTER_CODE, oldSidekick);
                config.setConfigValue(SonicConfiguration.CROSS_GAME_FEATURES_ENABLED, oldCrossGame);
            }
        }
    }
}
