package com.openggf.game.sonic3k.events;

import com.openggf.game.GameServices;
import com.openggf.game.sonic3k.constants.Sonic3kZoneIds;
import com.openggf.physics.Direction;
import com.openggf.tests.HeadlessTestFixture;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.sprites.playable.SecondaryAbility;
import com.openggf.sprites.NativePositionOps;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TestSonic3kIczSlideTerrain {

    @Test
    void findsIcz1SlideBlocksByRomTableOrder() {
        assertEquals(0, Sonic3kICZEvents.findIcz1SlideTableIndex(0x2E));
        assertEquals(9, Sonic3kICZEvents.findIcz1SlideTableIndex(0x2B));
        assertEquals(-1, Sonic3kICZEvents.findIcz1SlideTableIndex(0x00));
    }

    @Test
    void matchingBlockMovesGroundSpeedTowardNegativeSlideTarget() {
        AbstractPlayableSprite player = testPlayer();
        player.setAir(false);
        player.setOnObject(false);
        player.setGSpeed((short) -0x0A73);

        Sonic3kICZEvents.applyIcz1SlideTerrainForBlock(player, 0x24);

        assertTrue(player.isSliding(), "ICZ slide terrain sets status_secondary bit 7");
        assertEquals((short) -0x0AB3, player.getGSpeed(),
                "ROM loc_723E subtracts $40 until ground_vel high byte reaches the signed table target");
        assertEquals(Direction.LEFT, player.getDirection(),
                "ROM faces from the pre-adjustment ground_vel high byte sign");
        assertEquals(0x19, player.getAnimationId(), "ICZ overrides the shared slide animation to raw ID 0x19");
    }

    @Test
    void matchingBlockMovesGroundSpeedTowardPositiveSlideTarget() {
        AbstractPlayableSprite player = testPlayer();
        player.setAir(false);
        player.setOnObject(false);
        player.setSliding(true);
        player.setDirection(Direction.RIGHT);
        player.setGSpeed((short) 0x0369);

        Sonic3kICZEvents.applyIcz1SlideTerrainForBlock(player, 0x33);

        assertTrue(player.isSliding(), "directional ICZ slide terrain keeps the slide bit set");
        assertEquals((short) 0x03A9, player.getGSpeed(),
                "ROM loc_7254 adds $40 until ground_vel high byte reaches the signed table target");
        assertEquals(Direction.RIGHT, player.getDirection(),
                "ROM refreshes Status_Facing from the current ground_vel high byte every directional slide frame");
        assertEquals(0x19, player.getAnimationId(), "directional slide terrain refreshes the raw slide animation");
    }

    @Test
    void matchingBlockDoesNotOvershootDirectionalSlideTarget() {
        AbstractPlayableSprite player = testPlayer();
        player.setAir(false);
        player.setOnObject(false);
        player.setGSpeed((short) 0x0810);

        Sonic3kICZEvents.applyIcz1SlideTerrainForBlock(player, 0x33);

        assertEquals((short) 0x0810, player.getGSpeed(),
                "ROM compares only the signed high byte before applying the $40 directional step");
        assertTrue(player.isSliding(), "directional ICZ slide terrain still publishes the slide bit");
    }

    @Test
    void leavingSlideBlockClearsSlideAndAppliesMoveLock() {
        AbstractPlayableSprite player = testPlayer();
        player.setSliding(true);
        player.setAir(false);
        player.setOnObject(false);

        Sonic3kICZEvents.applyIcz1SlideTerrainForBlock(player, 0x00);

        assertFalse(player.isSliding(), "leaving ICZ slide terrain clears status_secondary bit 7");
        assertEquals(5, player.getMoveLockTimer(), "ROM writes move_lock=5 when slide terrain ends");
    }

    @Test
    @RequiresRom(SonicGame.SONIC_3K)
    void slideAccelerationRunsAfterCameraSamplesGroundSpeed() {
        var fixture = HeadlessTestFixture.builder()
                .withZoneAndAct(Sonic3kZoneIds.ZONE_ICZ, 0)
                .withSkippedZoneIntro()
                .build();
        var player = fixture.sprite();
        NativePositionOps.writeXPosPreserveSubpixel(player, (short) 0x529A);
        NativePositionOps.writeYPosPreserveSubpixel(player, (short) 0x0404);
        player.setAir(false);
        player.setOnObject(false);
        player.setRolling(true);
        player.setGSpeed((short) 0x07FE);
        var camera = fixture.camera();
        camera.setFrozen(false);
        camera.setFocusedSprite(player);
        camera.setX((short) 0x5191);
        camera.setY((short) 0x0398);
        camera.setMinY((short) -0x100);
        camera.setMaxY((short) 0x0800);
        camera.setYPosBias((short) 0x60);

        GameServices.level().updateZoneFeaturesAfterObjectExecution();
        camera.updatePosition();

        assertEquals((short) 0x039E, camera.getY(),
                "MoveCameraY uses the six-pixel cap before the $40 slide step");
        assertEquals((short) 0x07FE, player.getGSpeed());
        GameServices.module().getLevelEventProvider().update();
        assertEquals((short) 0x083E, player.getGSpeed(),
                "the later terrain pass still publishes the slide inertia this frame");
    }

    private static AbstractPlayableSprite testPlayer() {
        return new AbstractPlayableSprite("sonic", (short) 0, (short) 0) {
            @Override
            protected void defineSpeeds() {
            }

            @Override
            protected void createSensorLines() {
            }

            @Override
            public void draw() {
            }

            @Override
            public SecondaryAbility getSecondaryAbility() {
                return SecondaryAbility.INSTA_SHIELD;
            }
        };
    }
}
