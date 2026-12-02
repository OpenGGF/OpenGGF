package com.openggf.game.soniccd;

import com.openggf.audio.rewind.AudioCommand;
import com.openggf.configuration.SonicConfiguration;
import com.openggf.game.CanonicalAnimation;
import com.openggf.game.CrossGameFeatureProvider;
import com.openggf.game.GameId;
import com.openggf.game.GameServices;
import com.openggf.game.dataselect.DataSelectSessionController;
import com.openggf.game.dataselect.NativeDataSelectLaunchFlow;
import com.openggf.game.session.SessionManager;
import com.openggf.game.sonic3k.Sonic3kLevelTriggerManager;
import com.openggf.game.sonic3k.constants.Sonic3kZoneIds;
import com.openggf.game.sonic3k.objects.MGZDashTriggerObjectInstance;
import com.openggf.game.sonic3k.objects.S3kDezTunnelLauncherObjectInstance;
import com.openggf.game.soniccd.player.CdAnimationIds;
import com.openggf.sprites.animation.ScriptedVelocityAnimationProfile;
import com.openggf.sprites.managers.PlayableSpriteMovement;
import com.openggf.sprites.managers.SpinDashState;
import com.openggf.game.sonic3k.objects.MhzStickyVineObjectInstance;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.ObjectPlayerQuery;
import com.openggf.level.objects.TestObjectServices;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.tests.HeadlessTestRunner;
import com.openggf.tools.HeadlessGameBoot;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class TestCdGameDonation {
    @ParameterizedTest
    @CsvSource({"S1,sonic1.rom.path", "S2,sonic2.rom.path", "S3K,s3k.rom.path"})
    void cartridgeHostsLoadCdSonicWithoutReplacingTheirMedia(GameId host, String romProperty) throws Exception {
        CdTestMedia.usaCue();
        String rom = System.getProperty(romProperty);
        assumeTrue(rom != null && Files.isRegularFile(Path.of(rom)), "Set " + romProperty);
        var config = GameServices.configuration();
        boolean skipIntros = config.getBoolean(SonicConfiguration.S3K_SKIP_INTROS);
        config.setSessionOverride(SonicConfiguration.CROSS_GAME_FEATURES_ENABLED, true);
        config.setSessionOverride(SonicConfiguration.CROSS_GAME_SOURCE, "scd");
        config.setSessionOverride(SonicConfiguration.MAIN_CHARACTER_CODE, "sonic");
        config.setSessionOverride(SonicConfiguration.SIDEKICK_CHARACTER_CODE, "");
        config.setSessionOverride(SonicConfiguration.S3K_SKIP_INTROS, true);
        try (var boot = new HeadlessGameBoot(320, 224)) {
            int zone = host == GameId.S3K ? Sonic3kZoneIds.ZONE_MGZ : 0;
            var loop = boot.boot(Path.of(rom), zone, 0);
            var world = SessionManager.getCurrentWorldSession();
            assertEquals(host, world.getGameModule().getGameId());
            assertTrue(world.getDataSource().rom().isPresent());
            assertTrue(CrossGameFeatureProvider.isActive());

            var player = GameServices.camera().getFocusedSprite();
            assertSame(world.getGameModule().getPolicies().rules().playerMovement(), player.getGameRules().playerMovement());
            assertTrue(player.getGameRules().playerCapability().timedChargeMoves());
            assertFalse(player.getGameRules().playerCapability().spindashEnabled(), "CD uses its timed charge model");
            var profile = assertInstanceOf(ScriptedVelocityAnimationProfile.class, player.getAnimationProfile());
            assertEquals(CdAnimationIds.PEELOUT, profile.getHighSpeedWalkRunAnimId());
            assertNotNull(player.getAnimationSet().getScript(player.resolveAnimationId(CanonicalAnimation.SPRING)));
            assertNotNull(GameServices.crossGameFeatures().loadCharacterPalette("sonic"));
            assertThrows(IllegalArgumentException.class,
                    () -> GameServices.crossGameFeatures().loadPlayerSpriteArt("tails"));
            for (int i = 0; i < 240; i++) loop.step();
            assertFalse(player.getDead());
            if (host == GameId.S1) assertTimedDashInGreenHill(player);
            if (host == GameId.S3K) {
                var controller = new DataSelectSessionController(world.getGameModule().getDataSelectHostProfile());
                NativeDataSelectLaunchFlow.loadAvailableTeams(controller, "");
                assertEquals(java.util.List.of(new com.openggf.game.save.SelectedTeam("sonic", java.util.List.of())),
                        controller.availableTeams());
                assertTimedDashArmsMarbleGardenTrigger(player);
            }
            assertHurtCancelsTimedCharge(player);
            if (host == GameId.S3K) assertDeathEggLauncherUsesDonorChargePose(player);
        } finally {
            config.setSessionOverride(SonicConfiguration.CROSS_GAME_FEATURES_ENABLED, false);
            config.setSessionOverride(SonicConfiguration.S3K_SKIP_INTROS, skipIntros);
        }
    }

    private static void assertTimedDashInGreenHill(AbstractPlayableSprite player) {
        var runner = new HeadlessTestRunner(player);
        var movement = (PlayableSpriteMovement) player.getMovementManager();
        // GHZ1's flat floor from TestTasS1Movement.
        player.setCentreX((short) 384);
        player.setCentreY((short) 940);
        runner.stepIdleFrames(8);
        assertFalse(player.getAir());
        assertEquals(0, player.getAngle());

        var beforeCharge = player.captureRewindState();
        var vine = new MhzStickyVineObjectInstance(new ObjectSpawn(
                player.getCentreX(), player.getCentreY(), 0x0A, 0, 0, false, 0));
        vine.update(0, player);
        runner.stepFrame(false, true, false, false, false);
        runner.stepFrame(false, true, false, false, true);
        runner.stepIdleFrames(1);
        assertFalse(SpinDashState.releasedTimedDash(player));
        vine.update(1, player);
        assertTrue(vine.traceDebugDetails().contains("armed=false"), "early release must not free the vine");
        player.restoreRewindState(beforeCharge);

        runner.stepFrame(false, true, false, false, false);
        runner.stepFrame(false, true, false, false, true);
        assertEquals(1, movement.timedChargeTimer());
        assertTrue(player.getRolling());
        for (int i = 0; i < 45; i++) runner.stepFrame(false, true, false, false, false);
        assertEquals(45, movement.timedChargeTimer());
        runner.stepIdleFrames(1);
        assertEquals(0, movement.timedChargeTimer());
        assertTrue(player.getXSpeed() >= 0xA00);
        assertTrue(SpinDashState.releasedTimedDash(player));
        var release = player.captureRewindState();
        runner.stepIdleFrames(1);
        assertFalse(SpinDashState.releasedTimedDash(player));
        player.restoreRewindState(release);
        assertTrue(SpinDashState.releasedTimedDash(player), "rewind restores the release observation");
        vine.update(2, player);
        assertTrue(vine.traceDebugDetails().contains("armed=true"));
        runner.stepIdleFrames(1);
        for (int frame = 3; frame < 18; frame++) vine.update(frame, player);
        assertTrue(vine.traceDebugDetails().contains("retracting=true"));
        assertTrue(GameServices.audio().commandTimeline().entries().stream()
                .map(entry -> entry.command())
                .anyMatch(command -> command instanceof AudioCommand.PlaySfx sound
                        && "scd".equals(sound.donorGameId()) && sound.sfxId() == 0x91),
                "The release request resolves to the disc donor's FM sequence");
    }


    private static void assertTimedDashArmsMarbleGardenTrigger(AbstractPlayableSprite player) {
        // MGZ1's index-7 route and approach from TestS3kMgzDashTriggerNoSpindashDonation.
        int triggerX = 0x12D0;
        int triggerY = 0x5C4;
        player.setCentreX((short) (triggerX - 0x40));
        player.setCentreY((short) triggerY);
        player.setAir(false);
        var camera = GameServices.camera();
        camera.updatePosition(true);
        var objects = GameServices.level().getObjectManager();
        objects.reset(camera.getX());
        var runner = new HeadlessTestRunner(player);
        runner.stepIdleFrames(1);
        var trigger = objects.getActiveObjects().stream()
                .filter(MGZDashTriggerObjectInstance.class::isInstance)
                .filter(object -> object.getX() == triggerX && object.getY() == triggerY)
                .findFirst().orElseThrow();
        runner.stepFrame(false, true, false, false, false);
        // Enter the charge from a fresh standing contact. The ordinary Down frame
        // can settle the approach before the button edge.
        player.setCentreX((short) (trigger.getX() - 27 - player.getStandXRadius()));
        player.setCentreY((short) trigger.getY());
        player.setAir(false);
        player.setRolling(false);
        player.setGSpeed((short) 0);
        player.setXSpeed((short) 0);
        player.setYSpeed((short) 0);
        runner.stepFrame(false, true, false, false, true);
        assertEquals(1, ((PlayableSpriteMovement) player.getMovementManager()).timedChargeTimer());
        assertEquals(7, trigger.getSpawn().subtype() & 0x0F);
        assertTrue(Sonic3kLevelTriggerManager.testAny(7),
                () -> "Timed dash did not arm index 7 at player=(" + player.getCentreX() + "," + player.getCentreY()
                        + "), rolling=" + player.getRolling() + ", air=" + player.getAir()
                        + ", entry=(" + player.getPrePhysicsCentreX() + "," + player.getPrePhysicsCentreY() + ")");
        player.setCentreX((short) trigger.getX());
        player.setCentreY((short) trigger.getY());
        objects.forceRidingObjectForBootstrap(player, trigger);
        trigger.update(0, player);
        assertTrue(player.getAir(), "The armed trigger must launch the rider");
        assertEquals(0, ((PlayableSpriteMovement) player.getMovementManager()).timedChargeTimer(),
                "The launcher must consume the rider's charge");
    }

    private static void assertHurtCancelsTimedCharge(AbstractPlayableSprite player) throws Exception {
        var movement = (PlayableSpriteMovement) player.getMovementManager();
        // Force a live charge at the damage boundary in each cartridge host.
        var timer = PlayableSpriteMovement.class.getDeclaredField("chargeTimer");
        timer.setAccessible(true);
        timer.setInt(movement, 1);
        player.setRolling(true);
        assertTrue(player.applyHurt(player.getCentreX() - 1));
        assertEquals(0, movement.timedChargeTimer(), "Damage must clear the CD charge timer");
    }

    private static void assertDeathEggLauncherUsesDonorChargePose(AbstractPlayableSprite player) {
        var launcher = new S3kDezTunnelLauncherObjectInstance(new ObjectSpawn(0x100, 0x400, 0x57, 0, 0, false, 0));
        launcher.setServices(new TestObjectServices() {
            @Override public ObjectPlayerQuery playerQuery() {
                return new ObjectPlayerQuery(() -> player, List::of);
            }
        }.withGameState(GameServices.gameState()));
        player.setCentreX((short) launcher.getX());
        player.setCentreY((short) launcher.getY());
        player.setAir(false);
        launcher.update(0, player);
        assertTrue(player.isObjectControlled());
        assertEquals(player.resolveAnimationId(CanonicalAnimation.SPINDASH), player.getAnimationId());
    }
}
