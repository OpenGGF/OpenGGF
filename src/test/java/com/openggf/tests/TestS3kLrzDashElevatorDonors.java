package com.openggf.tests;

import com.openggf.configuration.SonicConfiguration;
import com.openggf.game.CrossGameFeatureProvider;
import com.openggf.game.GameServices;
import com.openggf.game.sonic3k.constants.Sonic3kZoneIds;
import com.openggf.game.sonic3k.objects.LrzDashElevatorObjectInstance;
import com.openggf.game.soniccd.CdTestMedia;
import com.openggf.game.soniccd.player.CdSonicAnimation;
import com.openggf.physics.Direction;
import com.openggf.sprites.managers.SpinDashState;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Controller-driven interactions at the real LRZ1 lift at ($8A0,$50C). */
@RequiresRom(SonicGame.SONIC_3K)
class TestS3kLrzDashElevatorDonors {
    private static final int LIFT_X = 0x08A0;
    private static final int LIFT_PLACED_Y = 0x050C;
    private HeadlessTestFixture fixture;
    private LrzDashElevatorObjectInstance lift;

    @AfterEach
    void clearDonation() {
        CrossGameFeatureProvider.getInstance().resetState();
        GameServices.configuration().clearSessionOverrides();
    }

    @Test
    void sonicOneCanDriveAndReleaseThePlacedLift() {
        var rom = RomTestUtils.ensureSonic1RomAvailable();
        assertNotNull(rom, "The Sonic 1 donor requires its cartridge ROM");
        GameServices.configuration().setSessionOverride(SonicConfiguration.SONIC_1_ROM, rom.getAbsolutePath());
        landOnLift("s1");
        assertFalse(SpinDashState.canCharge(fixture.sprite()));

        int start = lift.position();
        fixture.stepFrame(false, true, false, false, false);
        assertEquals(start, lift.position(), "ducking alone leaves the platform still");
        assertFalse(lift.isRiding(true));

        for (int frame = 0; frame < 12; frame++) {
            fixture.stepFrame(false, true, true, false, false);
        }
        assertTrue(lift.isRiding(true));
        assertEquals(start + (11 << 16), lift.position(), "Down + Left lowers the lift");
        assertTrue(GameServices.level().getObjectManager().isRidingObject(fixture.sprite(), lift));

        for (int frame = 0; frame < 6; frame++) {
            fixture.stepFrame(false, true, false, true, false);
        }
        assertEquals(start + (5 << 16), lift.position(), "Down + Right raises the lift");

        fixture.stepIdleFrames(1);
        assertFalse(lift.isRiding(true));
        assertEquals(start + (5 << 16), lift.position(), "letting go stops the lift");
    }

    @Test
    void cdTimedChargeDrivesThePlacedLift() throws Exception {
        CdTestMedia.usaCue();
        landOnLift("scd");
        var player = fixture.sprite();
        assertTrue(player.getGameRules().playerCapability().timedChargeMoves());
        assertFalse(player.getGameRules().playerCapability().spindashEnabled());
        int start = lift.position();

        player.setAnimationId(CdSonicAnimation.WALK0.id());
        lift.update(0, player);
        assertFalse(lift.isRiding(true), "CD walk byte $09 must not latch a standing rider");
        assertEquals(start, lift.position());
        fixture.stepIdleFrames(1);

        player.setDirection(Direction.LEFT);
        fixture.stepFrame(false, true, false, false, false);
        fixture.stepFrame(false, true, false, false, true);
        assertEquals(1, SpinDashState.timedChargeFrames(player));
        assertTrue(lift.isRiding(true), "a timed charge latches on entry");
        assertEquals(start, lift.position(), "the latch pass does not push");
        fixture.stepFrame(false, true, false, false, false);
        assertEquals(start + (1 << 16), lift.position(), "a new charge starts at base push");

        for (int frame = 0; frame < 42; frame++) {
            fixture.stepFrame(false, true, false, false, false);
        }
        int beforeFullCharge = lift.position();
        fixture.stepFrame(false, true, false, false, false);
        assertEquals(45, SpinDashState.timedChargeFrames(player));
        assertEquals(beforeFullCharge + (2 << 16), lift.position(), "full charge doubles base push");
        assertTrue(GameServices.level().getObjectManager().isRidingObject(player, lift));

        fixture.stepIdleFrames(1);
        assertTrue(SpinDashState.releasedTimedDash(player), "the lift allows a full timed release");
        assertTrue(lift.isRiding(true), "the released ground roll can finish the ride");
    }

    private void landOnLift(String donor) {
        var config = GameServices.configuration();
        config.setSessionOverride(SonicConfiguration.MAIN_CHARACTER_CODE, "sonic");
        config.setSessionOverride(SonicConfiguration.SIDEKICK_CHARACTER_CODE, "");
        config.setSessionOverride(SonicConfiguration.CROSS_GAME_FEATURES_ENABLED, true);
        config.setSessionOverride(SonicConfiguration.CROSS_GAME_SOURCE, donor);
        fixture = HeadlessTestFixture.builder()
                .withZoneAndAct(Sonic3kZoneIds.ZONE_LRZ, 0)
                .withCrossGameDonation(donor)
                .withSkippedZoneIntro()
                .startPosition((short) LIFT_X, (short) (LIFT_PLACED_Y - 0x50))
                .startPositionIsCentre()
                .build();
        assertTrue(CrossGameFeatureProvider.isActive());
        var objects = GameServices.level().getObjectManager();
        lift = objects.getActiveObjects().stream()
                .filter(LrzDashElevatorObjectInstance.class::isInstance)
                .map(LrzDashElevatorObjectInstance.class::cast)
                .filter(object -> object.getCentreX() == LIFT_X)
                .findFirst().orElseThrow();
        for (int frame = 0; frame < 60 && !objects.isRidingObject(fixture.sprite(), lift); frame++) {
            fixture.stepIdleFrames(1);
        }
        assertTrue(objects.isRidingObject(fixture.sprite(), lift), "player landed on the placed lift");
        assertFalse(fixture.sprite().getAir());
    }
}
