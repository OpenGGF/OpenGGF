package com.openggf.game.sonic1;

import com.openggf.audio.rewind.AudioCommand;
import com.openggf.game.GameServices;
import com.openggf.game.session.SessionManager;
import com.openggf.game.sonic1.audio.Sonic1Sfx;
import com.openggf.tests.RomTestUtils;
import com.openggf.tools.HeadlessGameBoot;
import org.junit.jupiter.api.Test;

import static com.openggf.game.sonic1.constants.Sonic1Constants.ZONE_LZ;
import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class TestLabyrinthWaterRewind {
    @Test
    void crossingTheSlideAgainRaisesTheWaterImmediatelyAndReplaysTheRumble() throws Exception {
        var rom = RomTestUtils.ensureSonic1RomAvailable();
        assumeTrue(rom != null, "Sonic 1 ROM unavailable");
        GameServices.graphics().initHeadless();
        try (var boot = new HeadlessGameBoot(320, 224)) {
            boot.boot(rom.toPath(), 3, 2); // Labyrinth Act 3 in progression order
            var registry = SessionManager.getCurrentGameplayMode().getRewindRegistry();
            var features = (Sonic1ZoneFeatureProvider) GameServices.module().getZoneFeatureProvider();
            var events = features.getWaterEvents();
            var camera = GameServices.camera();
            camera.getFocusedSprite().setCentreY((short) 0x500);
            camera.setX((short) 0x5FF);
            events.update();
            var before = registry.capture();

            for (int pass = 0; pass < 2; pass++) {
                if (pass == 1) registry.restore(before);
                assertEquals(0x900, GameServices.water().getWaterLevelY(ZONE_LZ, 2));
                assertFalse(features.isWindTunnelDisabled());
                var timeline = GameServices.audio().commandTimeline();
                timeline.clear();
                camera.setX((short) 0x600);
                events.update();
                GameServices.level().flushQueuedLayoutMutations();
                assertEquals(0x4C8, GameServices.water().getWaterLevelY(ZONE_LZ, 2));
                assertEquals(0x4B, GameServices.level().getCurrentLevel().getMap().getValue(0, 6, 2));
                assertEquals(1, events.getWaterRoutine());
                var cue = assertInstanceOf(AudioCommand.PlaySfx.class, timeline.entries().getLast().command());
                assertEquals(Sonic1Sfx.RUMBLING.id, cue.sfxId());
                features.setWindTunnelDisabled(true);
            }
        }
    }
}
