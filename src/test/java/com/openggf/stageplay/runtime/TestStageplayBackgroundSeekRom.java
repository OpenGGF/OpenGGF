package com.openggf.stageplay.runtime;

import com.openggf.capture.GlReadPixelsGrabber;
import com.openggf.game.session.SessionManager;
import com.openggf.mods.scene.host.SceneRomLibrary;
import com.openggf.stageplay.StageplayDocument;
import com.openggf.stageplay.StageplayTimeline;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import com.openggf.tools.GameplayCaptureSession;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

@RequiresRom(SonicGame.SONIC_1)
class TestStageplayBackgroundSeekRom {
    @Test
    void seekingBackToTheShotOpeningReproducesGreenHillClouds() throws Exception {
        var rom = RomTestUtils.ensureSonic1RomAvailable().toPath();
        var scene = StageplayDocument.empty("s1", 0, 0, 5240, 552, 320, 224);
        var settings = new GameplayCaptureSession.Settings(scene.width(), "sonic", "", "off", null, null, null);
        try (var session = new GameplayCaptureSession(settings)) {
            session.boot(rom, 0, 0, settings);
            try (var library = SceneRomLibrary.open(Map.of("s1", rom));
                 var world = StageplayLiveWorld.adoptOffline(library, SessionManager.getCurrentGameplayMode());
                 var pixels = new GlReadPixelsGrabber(scene.width(), scene.height())) {
                var opening = picture(world, scene, pixels, 0);
                var next = picture(world, scene, pixels, 1);
                assertFalse(Arrays.equals(opening, next), "The stationary shot must show motion");
                picture(world, scene, pixels, 30);
                assertArrayEquals(next, picture(world, scene, pixels, 1));
                assertArrayEquals(opening, picture(world, scene, pixels, 0));
            }
        }
    }

    private static byte[] picture(StageplayLiveWorld world, StageplayDocument scene, GlReadPixelsGrabber pixels, int frame) {
        world.draw(world.resolve(scene, StageplayTimeline.sample(scene, frame)));
        return pixels.grab().clone();
    }
}
