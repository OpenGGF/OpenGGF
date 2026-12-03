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

/** Native MHZ1 drill despawn between the two mushroom cap slots. */
@RequiresRom(SonicGame.SONIC_3K)
class TestS3kMhzCatapultDispatch {
    @AfterEach void reset() {
        SonicConfigurationService.getInstance().clearSessionOverrides();
        SessionManager.clear();
    }

    @Test void drillRetiresBeforeCatapultSideCapDispatch() throws Exception {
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
        for (int frame = 1; frame <= 14502; frame++) {
            step(fixture, movie.getFrame(frame));
        }
        var manager = GameServices.level().getObjectManager();
        var sideCap = assertInstanceOf(AbstractObjectInstance.class, manager.getRidingObject(fixture.sprite()));
        assertEquals("MHZMushroomCatapultSideCap", sideCap.getName());
        assertEquals(31, sideCap.getSlotIndex());
        var centerCap = centerCapAtSeam(manager);
        int centerSlot = centerCap.getSlotIndex();
        var drill = manager.getActiveObjects().stream()
                .filter(object -> "MadmoleSideDrill".equals(object.getName()))
                .filter(object -> object.getX() == 7234 && object.getY() == 1809)
                .map(AbstractObjectInstance.class::cast)
                .findFirst().orElseThrow();
        assertEquals(20, drill.getSlotIndex());
        assertEquals(1524, fixture.sprite().getCentreY());
        var registry = fixture.gameplayMode().getRewindRegistry();
        var before = registry.capture();

        step(fixture, movie.getFrame(14503));
        assertTrue(fixture.sprite().getAir());
        assertFalse(fixture.sprite().isOnObject());
        assertEquals(1524, fixture.sprite().getCentreY(), "airborne drill release bypasses the cap's slope snap");
        var expected = registry.capture();

        // Force cold reconstruction of both children.
        sideCap.setDestroyedByOffscreen();
        centerCap.setDestroyedByOffscreen();
        step(fixture, movie.getFrame(14504));
        assertFalse(manager.getActiveObjects().contains(sideCap));
        assertFalse(manager.getActiveObjects().contains(centerCap));

        registry.restore(before);
        var restoredCap = assertInstanceOf(AbstractObjectInstance.class, manager.getRidingObject(fixture.sprite()));
        assertNotSame(sideCap, restoredCap);
        assertEquals(31, restoredCap.getSlotIndex());
        var restoredCenter = centerCapAtSeam(manager);
        assertNotSame(centerCap, restoredCenter);
        assertEquals(centerSlot, restoredCenter.getSlotIndex());
        fixture.runner().primeInputState(movie.getFrame(14502));
        step(fixture, movie.getFrame(14503));
        var replayed = registry.capture();
        assertEquals(expected.entries().keySet(), replayed.entries().keySet());
        for (String key : expected.entries().keySet()) {
            var differences = com.openggf.game.rewind.RewindSnapshotDiff.diffKey(key, expected.get(key), replayed.get(key));
            assertTrue(differences.isEmpty(), () -> key + ": " + differences);
        }
    }

    private static AbstractObjectInstance centerCapAtSeam(ObjectManager manager) {
        return manager.getActiveObjects().stream()
                .filter(object -> "MHZMushroomCatapultCenterCap".equals(object.getName()))
                .filter(object -> object.getX() == 7200)
                .map(AbstractObjectInstance.class::cast)
                .findFirst().orElseThrow();
    }

    private static void step(HeadlessTestFixture fixture, Bk2FrameInput input) {
        int mask = input.p1InputMask();
        fixture.stepFrame((mask & 1) != 0, (mask & 2) != 0, (mask & 4) != 0, (mask & 8) != 0, (mask & 16) != 0);
    }

}
