package com.openggf.game.sonic2;

import com.openggf.configuration.SonicConfiguration;
import com.openggf.data.RomByteReader;
import com.openggf.game.GameServices;
import com.openggf.game.internal.NativeLevelLoadPhaseAdmission.Decision;
import com.openggf.game.internal.NativeLevelLoadPhaseAdmission.Phase;
import com.openggf.game.sonic2.constants.Sonic2ObjectIds;
import com.openggf.game.sonic2.objects.WaterSurfaceObjectInstance;
import com.openggf.game.sonic2.titlecard.TitleCardManager;
import com.openggf.game.sonic2.titlecard.TitleCardNativeDisplayAccess;
import com.openggf.graphics.PaletteUploadPresentation;
import com.openggf.level.LevelSpritePresentation;
import com.openggf.level.NativeLevelLoadAccess;
import com.openggf.level.Palette;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import com.openggf.tools.HeadlessGameBoot;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

@RequiresRom(SonicGame.SONIC_2)
class TestSonic2NativeTitleStart {
    @Test
    void wetDecodeInterruptPublishesLivePaletteAndRetainsTheSpriteTable() throws Exception {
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
                var graphics = GameServices.graphics();
                var water = GameServices.water();
                int[] observations = {0};
                NativeLevelLoadAccess.beginRepresentedTimingRun(level, phase -> {
                    if (phase.phase() != Phase.LEVEL_DATA_DECODE) return Decision.RESUME;
                    return switch (observations[0]++) {
                        case 0, 2, 4 -> Decision.HOLD;
                        case 1, 3 -> Decision.VINT_0;
                        case 5 -> Decision.RESUME;
                        default -> throw new AssertionError("unexpected wet level-decode observation");
                    };
                });

                level.loadZoneAndAct(1, 1);
                for (int row = 0; row < 300 && observations[0] == 0; row++) loop.step();
                assertEquals(1, observations[0], "the first decode row is held");
                int zone = level.getFeatureZoneId();
                int act = level.getFeatureActId();
                assertTrue(water.isLiveWaterFlagSet(zone, act), "Level_InitWater precedes KosDec");
                var normal = argb(level.getCurrentLevel().getPalette(0));
                var underwater = argb(water.getUnderwaterPalette(zone, act)[0]);
                assertFalse(Arrays.equals(normal, underwater));
                graphics.clearPaletteFadePresentation();
                var publishedSat = LevelSpritePresentation.published(level);
                NativeLevelLoadAccess.prepareInitialCpuSprites(level);
                int clockAtCut = level.getObjectManager().getVblaCounter();

                loop.step();
                assertEquals(3, observations[0]);
                assertSame(publishedSat, LevelSpritePresentation.published(level));
                assertEquals(clockAtCut + 1, level.getObjectManager().getVblaCounter());
                assertArrayEquals(normal, PaletteUploadPresentation.copyDisplayedPaletteArgb(graphics, 0));

                water.setFullScreenFlag(zone, act, true);
                loop.step();
                assertEquals(5, observations[0]);
                assertSame(publishedSat, LevelSpritePresentation.published(level));
                assertEquals(clockAtCut + 2, level.getObjectManager().getVblaCounter());
                assertArrayEquals(underwater, PaletteUploadPresentation.copyDisplayedPaletteArgb(graphics, 0));

                for (int row = 0; row < 300 && NativeLevelLoadAccess.isPending(level); row++) {
                    loop.step();
                }
                assertFalse(NativeLevelLoadAccess.isPending(level));
                assertEquals(6, observations[0]);
                assertArrayEquals(normal, PaletteUploadPresentation.copyDisplayedPaletteArgb(graphics, 0),
                        "the normal terrain palette resumes after load ownership ends");
            } finally {
                config.setConfigValue(SonicConfiguration.MAIN_CHARACTER_CODE, oldMain);
                config.setConfigValue(SonicConfiguration.SIDEKICK_CHARACTER_CODE, oldSidekick);
                config.setConfigValue(SonicConfiguration.CROSS_GAME_FEATURES_ENABLED, oldCrossGame);
            }
        }
    }

    private static int[] argb(Palette palette) {
        var colors = new int[palette.getColorCount()];
        for (int i = 0; i < colors.length; i++) {
            var color = palette.getColor(i);
            colors[i] = 0xFF000000 | (color.r & 0xFF) << 16
                    | (color.g & 0xFF) << 8 | (color.b & 0xFF);
        }
        return colors;
    }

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
    void initialMainPlayerDispatchAdvancesRoutineZeroSoDeathIsVisible() throws Exception {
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
                for (int row = 0; row < 300 && NativeLevelLoadAccess.isPending(level); row++) {
                    loop.step();
                }

                assertFalse(NativeLevelLoadAccess.isPending(level));
                var player = GameServices.sprites().getMainPlayable();
                // Obj01_Init (s2.asm:36179-36180) advances the cleared routine byte.
                assertNull(player.getObjectRoutineOverride(), "Obj01_Init left routine 0");
                assertFalse(com.openggf.sprites.playable.NativePlayableRoutine
                        .isAtOrBeyondDeathForNativeRead(player));
                player.setDead(true);
                // RunObjects (s2.asm:29805-29822) then takes RunObjectsWhenPlayerIsDead.
                assertTrue(com.openggf.sprites.playable.NativePlayableRoutine
                        .isAtOrBeyondDeathForNativeRead(player));
            } finally {
                config.setConfigValue(SonicConfiguration.MAIN_CHARACTER_CODE, oldMain);
                config.setConfigValue(SonicConfiguration.SIDEKICK_CHARACTER_CODE, oldSidekick);
                config.setConfigValue(SonicConfiguration.CROSS_GAME_FEATURES_ENABLED, oldCrossGame);
            }
        }
    }

    @Test
    void chemicalPlantWaterSurfaceSlotsDispatchAndRewindBeforeDynamicObjects() throws Exception {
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
                var reader = RomByteReader.fromRom(GameServices.rom().getRom());
                var inputs = new Sonic2InitialObjectInputs(reader, 0x15FD8);
                var callbackIds = List.of(Sonic2ObjectIds.CPZ_PYLON, Sonic2ObjectIds.WATER_SURFACE,
                        Sonic2ObjectIds.GENERIC_PLATFORM_B);
                var callbacks = callbackIds.stream().map(id ->
                        inputs.inputs(id, Sonic2InitialObjectInputs.Cut.DISPATCH)
                                .fingerprint(Phase.INITIAL_OBJECTS.wireName())).toList();
                var order = new ArrayList<Integer>();
                NativeLevelLoadAccess.beginRepresentedTimingRun(level, phase -> {
                    if (phase.phase() == Phase.INITIAL_OBJECTS) {
                        int index = callbacks.indexOf(phase.fingerprint());
                        if (index >= 0) order.add(callbackIds.get(index));
                    }
                    return Decision.RESUME;
                });

                level.loadZoneAndAct(1, 1);
                for (int row = 0; row < 300 && NativeLevelLoadAccess.isPending(level); row++) {
                    loop.step();
                }
                assertFalse(NativeLevelLoadAccess.isPending(level));
                assertEquals(List.of(0x7C, 0x04, 0x04, 0x19), order.subList(0, 4));
                var objects = level.getObjectManager();
                var surfaces = objects.activeObjectsOfType(WaterSurfaceObjectInstance.class);
                assertEquals(List.of(14, 15), surfaces.stream().map(WaterSurfaceObjectInstance::getSlotIndex).toList());
                assertEquals(List.of(0x60, 0x120), surfaces.stream().map(WaterSurfaceObjectInstance::getX).toList());
                assertTrue(surfaces.stream().allMatch(surface -> surface.getY() > 0));
                var rewind = objects.rewindSnapshottable();
                var captured = rewind.capture();
                surfaces.forEach(surface -> surface.update(0, null));
                var nextFrames = surfaces.stream().map(WaterSurfaceObjectInstance::mappingFrame).toList();
                assertEquals(List.of(1, 1), nextFrames);
                surfaces.forEach(objects::removeDynamicObject);
                rewind.restore(captured);
                var restored = objects.activeObjectsOfType(WaterSurfaceObjectInstance.class);
                assertEquals(List.of(14, 15), restored.stream().map(WaterSurfaceObjectInstance::getSlotIndex).toList());
                assertNotSame(surfaces.getFirst(), restored.getFirst());
                restored.forEach(surface -> surface.update(0, null));
                assertEquals(nextFrames, restored.stream().map(WaterSurfaceObjectInstance::mappingFrame).toList());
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
                String titleObject = inputs.inputs(0x34, Sonic2InitialObjectInputs.Cut.DISPATCH)
                        .fingerprint(Phase.INITIAL_OBJECTS.wireName());
                var titlePhases = new ArrayList<Integer>();
                var events = new ArrayList<String>();
                int[] clockAtTitleCut = {-1};
                boolean[] titleZeroServiced = {false};
                TitleCardNativeDisplayAccess.Display[] titleBeforeZero = {null};
                int[] clockAtCut = {-1};
                boolean[] zeroServiced = {false};
                NativeLevelLoadAccess.beginRepresentedTimingRun(level, phase -> {
                    if (phase.phase() == Phase.INITIAL_OBJECTS && titleObject.equals(phase.fingerprint())) {
                        if (titlePhases.size() < 5) {
                            titlePhases.add(phase.phaseOrdinal());
                            if (titlePhases.size() == 5) {
                                clockAtTitleCut[0] = level.getObjectManager().getVblaCounter();
                                titleBeforeZero[0] = TitleCardNativeDisplayAccess.read(title);
                                events.add("hold fifth title callback");
                                return Decision.HOLD;
                            }
                        } else if (phase.phaseOrdinal() == titlePhases.getLast()) {
                            assertEquals(titleBeforeZero[0], TitleCardNativeDisplayAccess.read(title));
                            if (!titleZeroServiced[0]) {
                                titleZeroServiced[0] = true;
                                events.add("service zero before fifth title callback");
                                return Decision.VINT_0;
                            }
                            assertEquals(clockAtTitleCut[0] + 1, level.getObjectManager().getVblaCounter());
                        } else {
                            titlePhases.add(phase.phaseOrdinal());
                            assertTrue(titleZeroServiced[0]);
                        }
                    }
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
                assertEquals(6, titlePhases.size());
                assertEquals(6, titlePhases.stream().distinct().count());
                assertEquals(List.of("level_data_decode", "level_setup", "initial_placement", "submit playable art",
                        "hold fifth title callback", "service zero before fifth title callback",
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
