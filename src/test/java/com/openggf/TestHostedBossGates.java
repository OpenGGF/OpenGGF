package com.openggf;

import com.openggf.configuration.SonicConfiguration;
import com.openggf.game.GameId;
import com.openggf.game.GameServices;
import com.openggf.game.session.GameplayRunPolicy;
import com.openggf.game.sonic1.events.Sonic1LevelEventManager;
import com.openggf.game.sonic2.Sonic2LevelEventManager;
import com.openggf.mods.run.RunArea;
import com.openggf.mods.run.RunHandle;
import com.openggf.mods.run.RunSpec;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import com.openggf.tools.GameplayCaptureSession;
import com.openggf.tools.PresentationOffscreenTestContext;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.ArrayList;

import static com.openggf.TestHostedCartridgeHandoff.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** Exercise the native event owners against terrain installed through the host. */
class TestHostedBossGates {
    private static final GameplayRunPolicy POLICY = GameplayRunPolicy.isolatedAct()
            .withFastRestarts().withoutZoneIntros();

    @Test
    @RequiresRom(SonicGame.SONIC_1)
    void greenHillUsesTheStripOriginAt426() throws Exception {
        var rom = RomTestUtils.ensureSonic1RomAvailable();
        assumeTrue(PresentationOffscreenTestContext.requested() && rom != null);
        var settings = new GameplayCaptureSession.Settings(400, "sonic", "", "off", null, null, null);
        var spec = new RunSpec("s1", GHZ.zone(), GHZ.act(), "sonic", POLICY,
                RunArea.entryAt(GHZ.centreX(), GHZ.centreY()));
        try (var session = new GameplayCaptureSession(settings, 426)) {
            var handle = openSource(session, settings, rom, spec, GameId.S1, rom, new ArrayList<>());
            var camera = GameServices.camera();
            var config = GameServices.configuration();
            config.setSessionOverride(SonicConfiguration.SCREEN_WIDTH_PIXELS, 426);
            config.setSessionOverride(SonicConfiguration.WIDESCREEN_DRAW_MODE, "EDGE");
            camera.refreshViewportDimensions(config);
            assertEquals(426, camera.getWidth());
            camera.setX((short) 0x292B);
            handle.startRunway(GHZ_STRIP);
            var events = (Sonic1LevelEventManager) GameServices.module().getLevelEventProvider();
            events.setEventRoutine(2);
            // DLE_GHZ3_Boss (_inc/DynamicLevelEvents.asm:168-190).
            // The native inset would anticipate the trigger by 53 pixels.
            for (int x : new int[]{0x292B, 0x295F, 0x2960}) {
                camera.setX((short) x);
                events.update();
                assertEquals(x < 0x2960 ? 2 : 4, events.getEventRoutine(), "camera X " + x);
            }
        }
    }

    @ParameterizedTest
    @CsvSource({"0x3080,false", "0x3100,false", "0x3180,true"})
    @RequiresRom(SonicGame.SONIC_2)
    void hillTopOnlySkipsTheClimbIfItsGroundWasReplaced(int firstColumn, boolean climb) throws Exception {
        var rom = RomTestUtils.ensureSonic2RomAvailable();
        assumeTrue(PresentationOffscreenTestContext.requested() && rom != null);
        var settings = new GameplayCaptureSession.Settings(320, "sonic", "", "off", null, null, null);
        var spec = new RunSpec("s2", 4, 1, "sonic", POLICY, RunArea.entryAt(0x2EC0, 0x510));
        try (var session = new GameplayCaptureSession(settings)) {
            var handle = openSource(session, settings, rom, spec, GameId.S2, rom, new ArrayList<>());
            var bank = new RunHandle.Runway(0x3080, 128, 0x2E80, 0x3380, 0x305E, 0x500);
            handle.extendRunway(bank, firstColumn);
            var events = (Sonic2LevelEventManager) GameServices.module().getLevelEventProvider();
            events.setEventRoutine(18);
            GameServices.gameState().setBossDefeatedFlag(true);
            // LevEvents_HTZ2_Routine9 (s2.asm:21293-21309).
            var camera = GameServices.camera();
            camera.setX((short) 0x30E0);
            camera.setMinY((short) 0x42A);
            camera.setMaxY((short) 0x432);
            events.update();
            assertEquals(0x30E0, camera.getMinX());
            assertEquals(climb ? 0x428 : 0x42A, camera.getMinY());
            assertEquals(climb ? 0x430 : 0x432, camera.getMaxYTarget());
        }
    }
}
