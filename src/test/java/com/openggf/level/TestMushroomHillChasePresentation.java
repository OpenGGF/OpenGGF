package com.openggf.level;

import com.openggf.debug.playback.Bk2FrameInput;
import com.openggf.game.GameServices;
import com.openggf.game.sonic3k.Sonic3kLevelEventManager;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import com.openggf.tools.GameplayCaptureSession;
import org.junit.jupiter.api.Test;

import static com.openggf.game.sonic3k.constants.Sonic3kZoneIds.ZONE_MHZ;
import static com.openggf.sprites.playable.AbstractPlayableSprite.INPUT_JUMP;
import static com.openggf.sprites.playable.AbstractPlayableSprite.INPUT_RIGHT;
import static org.junit.jupiter.api.Assertions.*;

@RequiresRom(SonicGame.SONIC_3K)
class TestMushroomHillChasePresentation {
    @Test
    void nativeCanopyFollowsTheForestThroughTheWrap() throws Exception {
        chase("NATIVE", level -> {
            var renderer = level.spritePresentationRenderer();
            var base = renderer.spriteTables.publishedScroll();
            var wide = renderer.nativePresentation(base);
            int[] words = wide.horizontal();
            for (int row = 0; row < 0x30; row++) {
                assertEquals((short) words[0x30], words[row] >> 16, "canopy row " + row);
            }
            assertTrue(wide.registers().perLineForeground());
            int shift = base.registers().cameraX() - wide.registers().cameraX();
            assertEquals((base.horizontal()[0x30] >> 16) + shift, words[0x30] >> 16);
        });
    }

    @Test
    void movingBoundsLeaveTheChaseClearUntilTheEscapeLock() throws Exception {
        chase("EDGE", level -> assertFalse(level.spritePresentationRenderer().boundsMask.sample().visible(800)));
    }

    private static void chase(String mode, java.util.function.Consumer<LevelManager> check) throws Exception {
        var settings = new GameplayCaptureSession.Settings(800, "sonic", "", "off", null, 0x3D40, 0x320,
                null, false, false, null, null, false, null, false, false, mode, "NORMAL");
        try (var session = new GameplayCaptureSession(settings)) {
            session.boot(RomTestUtils.ensureSonic3kRomAvailable().toPath(), ZONE_MHZ, 1, settings);
            var level = GameServices.level();
            var events = ((Sonic3kLevelEventManager) GameServices.module().getLevelEventProvider()).getMhzEvents();
            assertFalse(com.openggf.game.internal.NativeArenaCameraFraming.current().nativeBoundsFollowAutoScroll());
            int lastX = 0;
            boolean wrapped = false;
            for (int frame = 0; frame < 1800; frame++) {
                session.player().setRingCount(50);
                boolean jump = frame % 60 < 20;
                int input = INPUT_RIGHT | (jump ? INPUT_JUMP : 0);
                session.step(new Bk2FrameInput(frame, input, jump ? 1 : 0, false, ""));
                if (events.isEndBossArenaBackgroundActive()) {
                    check.accept(level);
                    if (level.camera.getX() < lastX - 0x100) {
                        wrapped = true;
                        // Request the normal escape on the next pass through the loop.
                        events.signalEndBossWalkoffPrep();
                    }
                    lastX = level.camera.getX();
                } else if (wrapped && level.camera.getMinX() < 0x4420) {
                    assertFalse(LevelScrollPresentation.captureArenaMask(level).visible(800));
                } else if (wrapped) {
                    assertEquals(0x4420, level.camera.getMinX());
                    assertTrue(LevelScrollPresentation.captureArenaMask(level).visible(800));
                    return;
                }
            }
            fail("Did not wrap and reach the escape lock");
        }
    }
}
