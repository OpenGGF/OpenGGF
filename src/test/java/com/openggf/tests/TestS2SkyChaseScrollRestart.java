package com.openggf.tests;

import com.openggf.game.GameServices;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.Test;

import static com.openggf.game.sonic2.scroll.Sonic2ZoneConstants.ZONE_SCZ;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@RequiresRom(SonicGame.SONIC_2)
class TestS2SkyChaseScrollRestart {
    @Test
    void sameActDeathReentryStartsTheTornadoMovingRightWithoutDescent() {
        var fixture = HeadlessTestFixture.builder().withZoneAndAct(ZONE_SCZ, 0)
                .withFreshLevelStartLifecycle().build();
        var camera = fixture.camera();
        var level = GameServices.level();
        var parallax = GameServices.parallax();
        assertTrue(level.advanceCameraDrivenScrollForFrame());
        // Crossing the ROM-authored threshold selects LevEvents_SCZ_Routine2.
        camera.setX((short) 0x1180);
        assertTrue(level.advanceCameraDrivenScrollForFrame());
        assertEquals(-1, parallax.getTornadoVelocityX());
        assertEquals(1, parallax.getTornadoVelocityY());

        level.restartCurrentLevelAfterDeath();
        short restartX = camera.getX();
        short restartY = camera.getY();
        assertTrue(level.advanceCameraDrivenScrollForFrame(),
                "The first LevelSizeLoad deformation still uses the SCZ owner");
        assertEquals(1, parallax.getTornadoVelocityX());
        assertEquals(0, parallax.getTornadoVelocityY());
        assertEquals(restartX + 1, camera.getX());
        assertEquals(restartY, camera.getY());
    }

    @Test
    void levelLoadArmsTheTornadoBeforeAnyObjectPass() {
        var fixture = HeadlessTestFixture.builder().withZoneAndAct(ZONE_SCZ, 0)
                .withFreshLevelStartLifecycle().build();
        var camera = fixture.camera();
        var level = GameServices.level();
        var parallax = GameServices.parallax();
        // Leave the Tornado descending so a stale owner is visible after the reload.
        camera.setX((short) 0x1180);
        assertTrue(level.advanceCameraDrivenScrollForFrame());
        assertEquals(-1, parallax.getTornadoVelocityX());

        level.restartCurrentLevelAfterDeath();
        // The load's scroll call (s2.asm:4931-4932) has already reached
        // LevEvents_SCZ_Routine1, so ObjB2's first title-card pass moves the plane.
        assertEquals(1, parallax.getTornadoVelocityX());
        assertEquals(0, parallax.getTornadoVelocityY());
    }
}
