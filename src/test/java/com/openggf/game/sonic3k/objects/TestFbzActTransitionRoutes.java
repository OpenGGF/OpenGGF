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
import com.openggf.game.sonic3k.Sonic3kObjectArtKeys;
import com.openggf.game.sonic3k.constants.Sonic3kZoneIds;
import com.openggf.level.objects.ObjectManager;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.sprites.playable.Knuckles;
import com.openggf.sprites.playable.Sonic;
import com.openggf.sprites.playable.Tails;
import com.openggf.tests.HeadlessTestFixture;
import com.openggf.tests.TestEnvironment;
import com.openggf.tests.route.InputProgram;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.nio.file.Path;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Replay P1 inputs from independent starts in each act, with the real menu presets. */
@RequiresRom(SonicGame.SONIC_3K)
@Tag("fbz-route")
class TestFbzActTransitionRoutes {
    @ParameterizedTest
    @EnumSource(WidescreenAspect.class)
    void nativeTeamKeepsControlAcrossTheActTransition(WidescreenAspect aspect) throws Exception {
        launch(aspect, 0, true);
    }

    @ParameterizedTest
    @EnumSource(WidescreenAspect.class)
    void sonicAndTailsReachSandopolis(WidescreenAspect aspect) throws Exception {
        launch(aspect, 1, true);
    }

    @Test
    void knucklesReachesSandopolis() throws Exception {
        launch(WidescreenAspect.NATIVE_4_3, 1, false);
    }

    private void launch(WidescreenAspect aspect, int act, boolean team) throws Exception {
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
            new LaunchProfileApplier(config).apply(new LaunchProfile(false, "off", false,
                    aspect.name(), team ? "sonic" : "knuckles", team ? "tails" : "none"),
                    MasterTitleScreen.GameEntry.SONIC_3K);
            config.resolveDisplayAspect();
            GameServices.crossGameFeatures().resetState();
            SessionManager.clear();
            TestEnvironment.activeGameplayMode();
            var fixture = HeadlessTestFixture.builder().withZoneAndAct(Sonic3kZoneIds.ZONE_FBZ, act)
                    .withFreshLevelStartLifecycle().build();
            graphics.setViewport(0, 0, aspect.pixelWidth(), 224);
            assertEquals(aspect.pixelWidth(), fixture.camera().getWidth());
            assertEquals(aspect.pixelWidth(), graphics.getViewportWidth());
            assertFalse(CrossGameFeatureProvider.isActive());
            assertTrue(GameServices.level().consumePendingInitialProcessSpritesPass());
            if (act == 0) {
                playAct1(fixture, aspect.pixelWidth());
            } else {
                playAct2(fixture, team, aspect.pixelWidth());
            }
        } finally {
            config.clearSessionOverrides();
            saved.forEach(config::setSessionOverride);
            config.resolveDisplayAspect();
            graphics.setViewport(x, y, width, height);
            GameServices.crossGameFeatures().resetState();
        }
    }

    private void playAct1(HeadlessTestFixture fixture, int width) throws Exception {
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

    private enum Milestone {
        LEFT_EDGE, NATIVE_RIGHT_EDGE, CAGE, LAUNCHER, CHAIN, ELEVATOR, DOOR_OPEN, FIELD_CULLED, SPIKE,
        CRANE, SUBBOSS_LOCK, BOSS_ENTRY, COMBAT, DEFEAT, CAPSULE_RELEASE, CAPSULE_OPEN, EXIT_RELEASE, FORCED_WALK
    }

    private void playAct2(HeadlessTestFixture fixture, boolean team, int width) throws Exception {
        var missing = EnumSet.allOf(Milestone.class);
        var level = GameServices.level();
        var player = fixture.sprite();
        var camera = fixture.camera();
        assertEquals(Sonic3kZoneIds.ZONE_FBZ, level.getCurrentZone());
        assertEquals(1, level.getCurrentAct());
        if (team) assertInstanceOf(Sonic.class, player);
        else assertInstanceOf(Knuckles.class, player);
        assertFalse(player.isCpuControlled());
        assertEquals(0x60, player.getCentreX());
        assertEquals(0x5EC, player.getCentreY());
        assertEquals(0, player.getRingCount());
        assertEquals(0, camera.getX());
        assertEquals(0x58C, camera.getY());
        var followers = List.copyOf(GameServices.sprites().getSidekicks());
        assertEquals(team ? 1 : 0, followers.size());
        Tails tails = team ? assertInstanceOf(Tails.class, followers.getFirst()) : null;
        int deadFrames = 0;

        var objects = level.getObjectManager();
        // Follow the stationary field above the moving $18C0 ball through both placement edges.
        var placement = objects.getAllSpawns().stream()
                .filter(s -> s.x() == 0x18C0 && s.y() == 0x0590).findFirst().orElseThrow();
        assertNull(objects.getActiveObjectForRewind(placement));
        FbzMagneticSpikeBallObjectInstance field = null;
        var movie = new Bk2MovieLoader().load(Path.of("src/test/resources/routes/s3k/fbz2-"
                + (team ? "team" : "knuckles") + "-cold-soz1-" + width + ".bk2"));
        for (var row : movie.getFrames()) {
            int x = player.getCentreX(), screenX = x - camera.getX();
            assertTrue(screenX >= 0 && screenX < width, () -> "Off screen at input " + row.frameIndex());
            if (screenX <= 16) missing.remove(Milestone.LEFT_EDGE);
            if (screenX >= 320 - 24) missing.remove(Milestone.NATIVE_RIGHT_EDGE);
            if (camera.getMinX() == 0x32B8 && camera.getMaxX() == 0x32B8) missing.remove(Milestone.SUBBOSS_LOCK);
            if (camera.getMaxXTarget() == 0x2FDC) missing.remove(Milestone.CAPSULE_RELEASE);
            if (camera.getMaxXTarget() == 0x3738) missing.remove(Milestone.EXIT_RELEASE);

            var live = objects.getActiveObjectForRewind(placement);
            int offset = placement.x() - camera.getX();
            if (field == null && live != null) {
                field = assertInstanceOf(FbzMagneticSpikeBallObjectInstance.class, live);
                assertEquals(FbzMagneticSpikeBallObjectInstance.Kind.FIELD_WIDE, field.kind());
                int lead = Math.max(0x280, width + 0x80);
                assertTrue(offset >= lead - 0x80 && offset < lead + 0x80, "Field spawn " + offset);
                assertFalse(field.isPersistent() || objects.isRemembered(placement));
            } else if (field != null && live != field && missing.remove(Milestone.FIELD_CULLED)) {
                assertNull(live);
                assertTrue(offset >= -0x180 && offset <= -0x80, "Field cull " + offset);
                assertFalse(field.isDestroyed() || objects.isRemembered(placement));
            }

            assertEquals(followers, GameServices.sprites().getSidekicks(), "Sidekick identity changed");
            if (tails != null) {
                assertTrue(tails.isCpuControlled());
                assertSame(player, tails.getCpuController().getLeader());
                deadFrames = tails.getDead() ? deadFrames + 1 : 0;
                assertTrue(deadFrames <= 0x100, "Tails did not respawn");
            }
            observe(objects, player, tails, row.p1InputMask(), missing);
            InputProgram.step(fixture, row.p1InputMask());
            assertFalse(player.getDead(), () -> "Died at input " + row.frameIndex());
            if ((x >= 0x1718 && x <= 0x1A40) || !missing.contains(Milestone.BOSS_ENTRY)) {
                assertFalse(player.isHurt(), () -> "Hit at input " + row.frameIndex());
            }
            if (!missing.contains(Milestone.ELEVATOR)) {
                assertTrue(level.getLevelGamestate().getRings() > 0, () -> "Lost rings at input " + row.frameIndex());
            }
            if (level.getRequestedZone() == Sonic3kZoneIds.ZONE_SOZ) {
                assertEquals(movie.getFrameCount(), row.frameIndex() + 1);
                break;
            }
        }
        assertTrue(player.getCentreX() >= 0x32B8 + 320 - 24, "P1 never reached the native right world edge");
        assertTrue(missing.isEmpty(), () -> "Missed " + missing);
        assertEquals(Sonic3kZoneIds.ZONE_SOZ, level.getRequestedZone());
        assertEquals(0, level.getRequestedAct());
        assertSame(player, GameServices.sprites().getMainPlayable());
        assertEquals(followers, GameServices.sprites().getSidekicks());
        if (tails != null) {
            assertFalse(tails.getDead());
            assertNotEquals(tails.getGameRules().sidekickCpu().sidekickDespawnX() & 0xFFFF, tails.getCentreX() & 0xFFFF);
        }
        for (String key : List.of(Sonic3kObjectArtKeys.FBZ_EXIT_DOOR,
                Sonic3kObjectArtKeys.FBZ_EXIT_HALL_DOOR_SCENERY, Sonic3kObjectArtKeys.FBZ_EXIT_HALL)) {
            var renderer = level.getObjectRenderManager().getRenderer(key);
            assertNotNull(renderer, key);
            assertTrue(renderer.isReady(), key);
        }
    }

    private static void observe(ObjectManager objects, AbstractPlayableSprite player, Tails tails,
                                int pad, EnumSet<Milestone> missing) {
        var ride = objects.getRidingObject(player);
        if (ride instanceof FbzDezPlayerLauncherObjectInstance) missing.remove(Milestone.LAUNCHER);
        if (ride instanceof FbzElevatorObjectInstance.Car car && car.getCentreX() == 0x08C0) {
            missing.remove(Milestone.ELEVATOR);
        }
        for (var object : objects.getActiveObjects()) {
            switch (object) {
                case FbzWireCageObjectInstance cage when cage.heldByParticipant(0) -> missing.remove(Milestone.CAGE);
                case FbzChainLinkObjectInstance chain when player.isObjectControlled()
                        && player.getLatchedSolidObjectInstance() == chain && chain.stateForParticipant(0).grabbed()
                        -> missing.remove(Milestone.CHAIN);
                case FbzSpiderCraneObjectInstance crane when player.isObjectControlled()
                        && crane.getSpawn().x() == 0x26C8 && crane.getX() == player.getCentreX()
                        && crane.getY() + 0x10 == player.getCentreY() -> missing.remove(Milestone.CRANE);
                case FbzScrewDoorObjectInstance door when door.getX() == 0x1718 && door.getY() < door.getSpawn().y()
                        -> missing.remove(Milestone.DOOR_OPEN);
                // Touch_NoInstaShield (sonic3k.asm:20678-20689) tests P1 at ±8 by ±(radius - 3).
                // Touch_Sizes (sonic3k.asm:20749-20776) gives the $9A ball a 12-pixel radius.
                case FbzMagneticSpikeBallObjectInstance ball when ball.getX() == 0x18C0
                        && ball.kind() == FbzMagneticSpikeBallObjectInstance.Kind.BALL
                        && Math.abs(ball.getX() - player.getCentreX()) <= 12 + 8 && ball.rising()
                        && player.getCentreY() - ball.getY() > 12 + player.getYRadius() - 3
                        -> missing.remove(Milestone.SPIKE);
                case FbzEndEggCapsuleInstance capsule when capsule.isOpened() -> missing.remove(Milestone.CAPSULE_OPEN);
                case FbzEndBossInstance boss -> {
                    if (missing.remove(Milestone.BOSS_ENTRY)) {
                        assertEquals(8, boss.getCollisionProperty());
                        if (tails != null) assertFalse(tails.getDead());
                    }
                    switch (boss.phase()) {
                        case OPENING_ROTATION, ATTACK, ROTATION -> {
                            missing.remove(Milestone.COMBAT);
                            var camera = GameServices.camera();
                            int x = player.getCentreX();
                            assertTrue(x >= camera.getMinX() + 16 && x <= camera.getMaxX() + 320 - 24,
                                    "P1 escaped the native boss arena");
                        }
                        case DEFEAT_RECENTER -> {
                            assertEquals(0, boss.getCollisionProperty());
                            missing.remove(Milestone.DEFEAT);
                        }
                        case EXIT_READY -> {
                            if (pad == 0 && player.isControlLocked()
                                    && (player.getForcedInputMask() & AbstractPlayableSprite.INPUT_RIGHT) != 0) {
                                missing.remove(Milestone.FORCED_WALK);
                            }
                        }
                    }
                }
                default -> { }
            }
        }
    }
}
