package com.openggf.game.sonic3k.objects;

import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.WidescreenAspect;
import com.openggf.debug.playback.Bk2MovieLoader;
import com.openggf.game.CrossGameFeatureProvider;
import com.openggf.game.GameServices;
import com.openggf.game.MasterTitleScreen;
import com.openggf.game.launch.LaunchProfile;
import com.openggf.game.launch.LaunchProfileApplier;
import com.openggf.game.session.SessionManager;
import com.openggf.game.sonic3k.constants.Sonic3kZoneIds;
import com.openggf.sprites.playable.Tails;
import com.openggf.tests.HeadlessTestFixture;
import com.openggf.tests.TestEnvironment;
import com.openggf.tests.route.InputProgram;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.nio.file.Path;
import java.util.EnumMap;

import static org.junit.jupiter.api.Assertions.*;

/** Replay frozen P1 pad inputs from a fresh FBZ1 load through the live act transition. */
@RequiresRom(SonicGame.SONIC_3K)
@Tag("fbz-route")
class TestFbzActTransitionRoutes {
    @ParameterizedTest
    @EnumSource(WidescreenAspect.class)
    void nativeTeamKeepsControlAcrossTheActTransition(WidescreenAspect aspect) throws Exception {
        var config = GameServices.configuration();
        var saved = new EnumMap<SonicConfiguration, Object>(SonicConfiguration.class);
        for (var key : SonicConfiguration.values()) {
            if (config.hasSessionOverride(key)) saved.put(key, config.getConfigValue(key));
        }
        var graphics = GameServices.graphics();
        int x = graphics.getViewportX(), y = graphics.getViewportY();
        int width = graphics.getViewportWidth(), height = graphics.getViewportHeight();
        try {
            config.clearSessionOverrides();
            new LaunchProfileApplier(config).apply(
                    new LaunchProfile(false, "off", false, aspect.name(), "sonic", "tails"),
                    MasterTitleScreen.GameEntry.SONIC_3K);
            config.resolveDisplayAspect();
            GameServices.crossGameFeatures().resetState();
            SessionManager.clear();
            TestEnvironment.activeGameplayMode();
            var fixture = HeadlessTestFixture.builder().withZoneAndAct(Sonic3kZoneIds.ZONE_FBZ, 0)
                    .withFreshLevelStartLifecycle().build();
            graphics.setViewport(0, 0, aspect.pixelWidth(), 224);
            assertEquals(aspect.pixelWidth(), fixture.camera().getWidth());
            assertEquals(aspect.pixelWidth(), graphics.getViewportWidth());
            assertFalse(CrossGameFeatureProvider.isActive());
            playRoute(fixture, aspect.pixelWidth());
        } finally {
            config.clearSessionOverrides();
            saved.forEach(config::setSessionOverride);
            config.resolveDisplayAspect();
            graphics.setViewport(x, y, width, height);
            GameServices.crossGameFeatures().resetState();
        }
    }

    private void playRoute(HeadlessTestFixture fixture, int width) throws Exception {
        var player = fixture.sprite();
        assertEquals("sonic", player.getCode().toLowerCase(java.util.Locale.ROOT));
        assertFalse(player.isCpuControlled());
        assertEquals(0x60, player.getCentreX());
        assertEquals(0x76C, player.getCentreY());
        var followers = GameServices.sprites().getSidekicks();
        assertEquals(1, followers.size());
        var tails = assertInstanceOf(Tails.class, followers.getFirst());
        assertTrue(tails.isCpuControlled());
        assertSame(player, tails.getCpuController().getLeader());
        assertTrue(GameServices.level().consumePendingInitialProcessSpritesPass());

        var movie = new Bk2MovieLoader().load(Path.of(
                "src/test/resources/routes/s3k/fbz1-team-cold-released-fbz2-" + width + ".bk2"));
        boolean defeated = false, sign = false, results = false;
        for (var row : movie.getFrames()) {
            InputProgram.step(fixture, row.p1InputMask());
            assertFalse(player.getDead(), () -> "Died at input " + row.frameIndex());
            var level = GameServices.level();
            var objects = level.getObjectManager();
            for (var boss : objects.activeObjectsOfType(FbzMinibossInstance.class)) {
                if (boss.isDefeated()) {
                    assertEquals(6, boss.scriptedImpactCount());
                    defeated = true;
                }
            }
            sign |= !objects.activeObjectsOfType(S3kSignpostInstance.class).isEmpty();
            boolean tally = !objects.activeObjectsOfType(S3kResultsScreenObjectInstance.class).isEmpty();
            results |= tally;
            if (level.getCurrentAct() == 1) {
                assertEquals(Sonic3kZoneIds.ZONE_FBZ, level.getCurrentZone());
                assertTrue(defeated && sign && results, "Expected miniboss, sign and results before Act 2");
                assertSame(player, GameServices.sprites().getMainPlayable());
                if (!tally && GameServices.module().getTitleCardProvider().isComplete()) {
                    assertFalse(player.isControlLocked());
                    assertFalse(player.isObjectControlled());
                    return;
                }
            }
        }
        fail("Inputs ended before Act 2 released the player at " + width + " pixels");
    }
}
