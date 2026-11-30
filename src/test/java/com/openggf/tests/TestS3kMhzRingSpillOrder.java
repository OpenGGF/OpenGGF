package com.openggf.tests;

import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.debug.playback.Bk2FrameInput;
import com.openggf.debug.playback.Bk2MovieLoader;
import com.openggf.game.GameServices;
import com.openggf.game.session.SessionManager;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectManager;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import java.nio.file.Path;
import static org.junit.jupiter.api.Assertions.*;

/** Native catapult and ring spill dispatch seam from the old paired MHZ1 tape. */
@RequiresRom(SonicGame.SONIC_3K)
class TestS3kMhzRingSpillOrder {
    @AfterEach void reset() {
        SonicConfigurationService.getInstance().clearSessionOverrides();
        SessionManager.clear();
    }

    @Test void catapultCapsAllocateBeforeTheRingOwnersSpillLoop() throws Exception {
        var config = SonicConfigurationService.getInstance(); config.clearSessionOverrides();
        config.setSessionOverride(SonicConfiguration.MAIN_CHARACTER_CODE, "sonic");
        config.setSessionOverride(SonicConfiguration.SIDEKICK_CHARACTER_CODE, "tails");
        config.setSessionOverride(SonicConfiguration.DISPLAY_ASPECT, "NATIVE_4_3");
        config.setSessionOverride(SonicConfiguration.SCREEN_WIDTH_PIXELS, 320);
        SessionManager.clear(); TestEnvironment.activeGameplayMode();
        var fixture = HeadlessTestFixture.builder().withZoneAndAct(7, 0).withFreshLevelStartLifecycle().build();
        assertEquals(320, fixture.camera().getWidth());
        assertEquals("sonic", fixture.sprite().getCode());
        var introCarriers = GameServices.sprites().getSidekicks();
        assertEquals(1, introCarriers.size(), "native MHZ1 carry-in Tails is the only Player_2");
        assertTrue(GameServices.level().consumePendingInitialProcessSpritesPass());
        var movie = new Bk2MovieLoader().loadMovieOrInputLog(Path.of(
                "src/test/resources/routes/s3k/mhz1-team-cold-complete-320.bk2"));
        fixture.runner().primeInputState(movie.getFrame(0));
        for (int frame = 1; frame <= 25519; frame++) {
            step(fixture, movie.getFrame(frame));
        }
        var objects = GameServices.level().getObjectManager();
        assertFalse(objects.getActiveObjects().stream().anyMatch(object ->
                object.getName().equals("MHZMushroomCatapult") && object.getX() == 7200));
        assertEquals(4, fixture.sprite().getRingCount());

        step(fixture, movie.getFrame(25520));

        assertOwner(objects, 10, "MHZMushroomCatapult");
        assertOwner(objects, 12, "Obj37_LostRing");
        assertOwner(objects, 13, "MHZMushroomCatapultSideCap");
        assertOwner(objects, 14, "MHZMushroomCatapultCenterCap");
        assertOwner(objects, 15, "Obj37_LostRing");
        assertOwner(objects, 17, "Obj37_LostRing");
        assertOwner(objects, 21, "Obj37_LostRing");
        assertEquals(0, fixture.sprite().getRingCount());
    }

    private static void assertOwner(ObjectManager objects, int slot, String name) {
        var owner = objects.getActiveObjects().stream()
                .filter(AbstractObjectInstance.class::isInstance)
                .map(AbstractObjectInstance.class::cast)
                .filter(object -> object.getSlotIndex() == slot)
                .findFirst().orElseThrow(() -> new AssertionError("Empty slot " + slot));
        assertEquals(name, owner.getName(), "slot " + slot);
    }

    private static void step(HeadlessTestFixture fixture, Bk2FrameInput input) {
        int mask = input.p1InputMask();
        fixture.stepFrame((mask & 1) != 0, (mask & 2) != 0, (mask & 4) != 0, (mask & 8) != 0, (mask & 16) != 0);
    }

}
