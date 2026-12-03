package com.openggf.game.sonic2.bumpers;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import com.openggf.audio.NullAudioBackend;
import com.openggf.game.GameServices;
import com.openggf.tests.SingletonResetExtension;
import com.openggf.tests.TestablePlayableSprite;
import java.util.List;

@ExtendWith(SingletonResetExtension.class)
class TestCNZBumperManager {
    @Test
    void successfulBounceDisarmsTheJumpWhileKeepingTheRoll() {
        GameServices.audio().setBackend(new NullAudioBackend());
        var manager = new CNZBumperManager(List.of(new CNZBumperSpawn(0, 2, 0x200, 0x100)));
        manager.reset(0x100);
        var player = new TestablePlayableSprite("knuckles", (short) 0, (short) 0);
        player.setCentreX((short) 0x200);
        player.setCentreY((short) 0x108);
        player.setRolling(true);
        player.setAir(true);
        player.setJumping(true);
        player.setRollingJump(true);
        player.setPushing(true);

        manager.update(player, 0x100, CNZBumperManager.ZONE_CNZ);

        assertEquals(0xA00, player.getYSpeed());
        assertTrue(player.getAir());
        assertTrue(player.getRolling());
        assertFalse(player.isJumping());
        assertFalse(player.getRollingJump());
        assertFalse(player.getPushing());
    }

    @Test
    void rejectedDiagonalOverlapKeepsTheJump() {
        GameServices.audio().setBackend(new NullAudioBackend());
        var manager = new CNZBumperManager(List.of(new CNZBumperSpawn(0, 0, 0x200, 0x100)));
        manager.reset(0x100);
        var player = new TestablePlayableSprite("knuckles", (short) 0, (short) 0);
        player.setCentreX((short) 0x1EC);
        player.setCentreY((short) 0x0EC);
        player.setAir(true);
        player.setJumping(true);
        player.setYSpeed((short) -0x150);
        player.setPushing(true);

        manager.update(player, 0x100, CNZBumperManager.ZONE_CNZ);

        assertEquals(-0x150, player.getYSpeed());
        assertTrue(player.isJumping());
        assertTrue(player.getPushing());
    }

    @Test
    void angleBounceForcesSurfaceWhenWordDeltaExceedsThreshold() {
        assertEquals(0x08, CNZBumperManager.resolveAngleBounceOutAngle(0xFD, 0x08));
    }

    @Test
    void angleBounceReflectsWhenWordDeltaIsWithinThreshold() {
        assertEquals(0x00, CNZBumperManager.resolveAngleBounceOutAngle(0x10, 0x08));
        assertEquals(0x0B, CNZBumperManager.resolveAngleBounceOutAngle(0x05, 0x08));
    }

    @Test
    void romWindowStartsAtCameraMinusEightAndExcludesOldBehindMargin() {
        int cameraX = 0x2015;

        assertEquals(0x200D, CNZBumperManager.romWindowStartForCamera(cameraX));
        assertEquals(0x215D, CNZBumperManager.romWindowEndExclusiveForCamera(cameraX));
        assertFalse(0x1EC0 >= CNZBumperManager.romWindowStartForCamera(cameraX)
                && 0x1EC0 < CNZBumperManager.romWindowEndExclusiveForCamera(cameraX));
    }
}
