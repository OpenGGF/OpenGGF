package com.openggf.game.sonic1.objects;

import com.openggf.game.GameServices;
import com.openggf.game.session.SessionManager;
import com.openggf.game.sonic1.Sonic1SwitchManager;
import com.openggf.game.sonic1.scroll.Sonic1ZoneConstants;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import com.openggf.tools.GameplayCaptureSession;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

@RequiresRom(SonicGame.SONIC_1)
class TestS1SwitchStomper {
    @Test
    void marbleSwitchLeavesRoomForTheBlockOnTheChainAfterRewind() throws Exception {
        var settings = new GameplayCaptureSession.Settings(320, "sonic", "", "off", null, null, null);
        try (var game = new GameplayCaptureSession(settings)) {
            game.boot(RomTestUtils.ensureSonic1RomAvailable().toPath(), Sonic1ZoneConstants.ZONE_MZ, 0, settings);
            for (int i = 0; i < 90; i++) game.step(null);
            var player = game.player();
            var button = GameServices.level().getCurrentLevel().getObjects().stream()
                    .filter(s -> s.objectId() == 0x32).findFirst().orElseThrow();
            // Enter the lower camera band before moving back to the switch.
            GameServices.camera().setMaxY((short) 0x340);
            player.setCentreX((short) 0xDA0);
            player.setCentreY((short) 0x3A0);
            GameServices.camera().updatePosition(true);
            game.step(null);
            player.setYSpeed((short) 0);
            player.setCentreX((short) button.x());
            player.setCentreY((short) (button.y() - 36));
            player.setAir(true);
            GameServices.camera().updatePosition(true);
            GameServices.level().getObjectManager().reset(GameServices.camera().getX());
            for (int i = 0; i < 32; i++) game.step(null);
            assertTrue(GameServices.module().getGameService(Sonic1SwitchManager.class).isPressed(0));
            var rewind = SessionManager.getCurrentGameplayMode().getRewindRegistry();
            var saved = rewind.capture();
            for (int pass = 0; pass < 2; pass++) {
                if (pass > 0) rewind.restore(saved);
                var objects = GameServices.level().getObjectManager().getActiveObjects();
                var chain = objects.stream().filter(Sonic1ChainedStomperObjectInstance.class::isInstance)
                        .findFirst().orElseThrow();
                var block = objects.stream().filter(Sonic1PushBlockObjectInstance.class::isInstance)
                        .findFirst().orElseThrow();
                for (int i = 0; i < 220; i++) game.step(null);
                assertTrue(GameServices.module().getGameService(Sonic1SwitchManager.class).isPressed(0));
                assertEquals(0x37C + 16, chain.getY());
                assertEquals(chain.getY() - 28, block.getY());
            }
        }
    }
}
