package com.openggf.tools;

import com.openggf.debug.playback.Bk2FrameInput;
import com.openggf.game.GameServices;
import com.openggf.game.sonic3k.Sonic3kLevelEventManager;
import com.openggf.game.sonic3k.runtime.LrzZoneRuntimeState;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static com.openggf.game.sonic3k.constants.Sonic3kZoneIds.*;
import static com.openggf.sprites.playable.AbstractPlayableSprite.INPUT_JUMP;
import static com.openggf.sprites.playable.AbstractPlayableSprite.INPUT_RIGHT;
import static org.junit.jupiter.api.Assertions.*;

@RequiresRom(SonicGame.SONIC_3K)
class TestS3kSpecialEventsDeath {
    @Test
    void mushroomHillMinibossSkipsTheWrapIfTheLeadDiedAtTheBoundary() throws Exception {
        var settings = new GameplayCaptureSession.Settings(320, "sonic", "tails", "off", null, 0x4350, 0x780);
        try (var session = new GameplayCaptureSession(settings)) {
            session.boot(RomTestUtils.ensureSonic3kRomAvailable().toPath(), ZONE_MHZ, 0, settings);
            var mhz = ((Sonic3kLevelEventManager) GameServices.module().getLevelEventProvider()).getMhzEvents();
            for (int i = 0; i < 60 && !mhz.isBossFlag(); i++) session.step(null);
            assertTrue(mhz.isBossFlag());
            // loc_54CB0 (sonic3k.asm:112402-112421) would rebase the entire arena by $200.
            var camera = GameServices.camera();
            camera.setX((short) 0x4400);
            int x = session.player().getCentreX();
            assertTrue(session.player().applyCrushDeath());
            session.step(null);
            assertEquals(0x4400, camera.getX());
            assertEquals(x, session.player().getCentreX());
        }
    }

    @ParameterizedTest
    @CsvSource({
            "0,  1, 0x4260, 0x1F0, 320", // AIZ2 ship
            "0,  1, 0x4260, 0x1F0, 800", // presentation restore before the ship gets a slot
            "7,  1, 0x3D40, 0x320, 320", // MHZ2 chase
            "22, 0, 0x09C0, 0x360, 320"  // LRZ boss diagonal scroll
    })
    void deathHoldsTheMovingArena(int zone, int act, int x, int y, int width) throws Exception {
        var settings = new GameplayCaptureSession.Settings(width, "sonic", "tails", "off", null, x, y,
                null, false, false, null, null, false, 50, false, false, "NATIVE", "NORMAL");
        try (var session = new GameplayCaptureSession(settings)) {
            session.boot(RomTestUtils.ensureSonic3kRomAvailable().toPath(), zone, act, settings);
            var camera = GameServices.camera();
            var events = (Sonic3kLevelEventManager) GameServices.module().getLevelEventProvider();
            for (int frame = 0; frame < 900 && !scrolling(zone, events); frame++) {
                boolean jump = zone == ZONE_MHZ && frame % 60 < 20;
                int pad = INPUT_RIGHT | (jump ? INPUT_JUMP : 0);
                session.step(zone == ZONE_LRZ_BOSS_HPZ ? null : new Bk2FrameInput(frame, pad, jump ? 1 : 0, false, ""));
            }
            assertTrue(scrolling(zone, events));
            int entry = camera.getX();
            for (int i = 0; i < 22; i++) session.step(null);
            int left = camera.getX(), top = camera.getY(), playerX = session.player().getCentreX();
            assertTrue(scrolling(zone, events), "loop ended before the death");
            assertTrue(left > entry);
            int smooth = zone == ZONE_AIZ ? events.getAizEvents().getBattleshipSmoothScrollX() : 0;
            assertTrue(session.player().applyCrushDeath());
            for (int i = 0; i < 64; i++) session.step(null);
            assertTrue(session.player().getDead());
            assertEquals(left, camera.getX());
            assertEquals(top, camera.getY());
            assertEquals(playerX, session.player().getCentreX());
            if (zone == ZONE_AIZ) assertEquals(smooth, events.getAizEvents().getBattleshipSmoothScrollX());
        }
    }

    private static boolean scrolling(int zone, Sonic3kLevelEventManager events) {
        return switch (zone) {
            case ZONE_AIZ -> events.getAizEvents().isBattleshipAutoScrollActive();
            case ZONE_MHZ -> events.getMhzEvents().isEndBossAutoScrollActive();
            case ZONE_LRZ_BOSS_HPZ -> {
                var boss = ((LrzZoneRuntimeState) GameServices.zoneRuntimeState()).bossAct();
                yield boss.autoscrollRoutine() >= 0 && boss.autoscrollDelay() == 0;
            }
            default -> throw new AssertionError(zone);
        };
    }
}
