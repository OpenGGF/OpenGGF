package com.openggf.game.soniccd;

import com.openggf.configuration.SonicConfiguration;
import com.openggf.game.CanonicalAnimation;
import com.openggf.game.CrossGameFeatureProvider;
import com.openggf.game.GameServices;
import com.openggf.game.soniccd.level.CdLevel;
import com.openggf.game.soniccd.objects.mmz.MmzRevolveDoor;
import com.openggf.game.soniccd.zones.mmz.MmzStageSignals;
import com.openggf.physics.Direction;
import com.openggf.tests.HeadlessTestRunner;
import com.openggf.tests.RomTestUtils;
import com.openggf.tools.HeadlessGameBoot;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.junit.jupiter.api.Assertions.*;

class TestMmzRevolveDoorDonation {
    @ParameterizedTest
    @CsvSource({"s1,sonic,0x0848,0", "s2,tails,0x0E48,1", "s3k,knuckles,0x0848,1", "s3k,sonic,0x0E48,0"})
    void placedDoorHandsControlBackOnEitherLayer(String donor, String character, String centreX, int initialLayer)
            throws Exception {
        var romKey = switch (donor) {
            case "s1" -> SonicConfiguration.SONIC_1_ROM;
            case "s2" -> SonicConfiguration.SONIC_2_ROM;
            case "s3k" -> SonicConfiguration.SONIC_3K_ROM;
            default -> throw new IllegalArgumentException(donor);
        };
        var discPath = CdTestMedia.usaCue();
        var rom = switch (donor) {
            case "s1" -> RomTestUtils.ensureSonic1RomAvailable();
            case "s2" -> RomTestUtils.ensureSonic2RomAvailable();
            case "s3k" -> RomTestUtils.ensureSonic3kRomAvailable();
            default -> throw new IllegalArgumentException(donor);
        };
        assertNotNull(rom, "The donor requires its cartridge ROM");
        var config = GameServices.configuration();
        String previousRom = config.getString(romKey);
        config.setSessionOverride(romKey, rom.getAbsolutePath());
        config.setSessionOverride(SonicConfiguration.CROSS_GAME_FEATURES_ENABLED, true);
        config.setSessionOverride(SonicConfiguration.CROSS_GAME_SOURCE, donor);
        config.setSessionOverride(SonicConfiguration.MAIN_CHARACTER_CODE, character);
        config.setSessionOverride(SonicConfiguration.SIDEKICK_CHARACTER_CODE, "");
        try (var disc = CdDiscDataSource.open(discPath);
             var boot = new HeadlessGameBoot(320, 224)) {
            boot.boot(disc, new SonicCdGameModule(), SonicCdZoneRegistry.zoneIndex(CdStagePayload.R82A),
                    SonicCdZoneRegistry.actIndex(CdStagePayload.R82A));
            assertTrue(CrossGameFeatureProvider.isActive());
            var camera = GameServices.camera();
            var player = camera.getFocusedSprite();
            var runner = new HeadlessTestRunner(player);
            CdFixtureReplay.releaseTitleCard(runner);
            var level = assertInstanceOf(CdLevel.class, GameServices.level().getCurrentLevel());
            assertEquals(CdStagePayload.R82A, level.payload());
            var signals = MmzStageSignals.of(player.currentGameModule(), level);
            if (initialLayer != 0) signals.flipStageLayer();
            player.setHighPriority(initialLayer == 0);

            int x = Integer.decode(centreX);
            var placed = level.getObjects().stream()
                    .filter(spawn -> spawn.objectId() == 0x3E && spawn.x() == x)
                    .findFirst().orElseThrow();
            // Drop directly onto the placed turnstile on the upper/lower route.
            player.setCentreX((short) x);
            player.setCentreY((short) (placed.y() - 8 - player.getYRadius() - 2));
            player.setAir(true);
            player.setYSpeed((short) 0x100);
            player.setDirection(Direction.RIGHT);
            camera.updatePosition(true);
            var objects = GameServices.level().getObjectManager();
            objects.reset(camera.getX());

            for (int frame = 0; frame < 8 && !signals.revolveHold(); frame++) runner.stepIdleFrames(1);
            assertTrue(objects.getActiveObjects().stream().filter(MmzRevolveDoor.class::isInstance)
                    .anyMatch(object -> object.getSpawn().equals(placed)));
            assertTrue(signals.revolveHold(), "the placed door caught the donated player");
            assertTrue(player.isObjectControlSuppressesMovement());
            assertEquals(x, player.getCentreX());

            // PlayerRotateBackAnim/PlayerRotateFrontAnim: eight frames, each held
            // four updates, then a script change to Idle before routine 6 releases.
            for (int frame = 1; frame <= 32; frame++) {
                runner.stepIdleFrames(1);
                assertTrue(signals.revolveHold(), "door released on frame " + frame);
                assertEquals(initialLayer, signals.stageLayer());
                assertEquals(player.resolveAnimationId(CanonicalAnimation.WAIT), player.getAnimationId());
            }
            runner.stepIdleFrames(1);
            assertFalse(signals.revolveHold());
            assertFalse(player.isObjectControlled());
            assertEquals(1 - initialLayer, signals.stageLayer());
            assertEquals(Direction.LEFT, player.getDirection());
            assertEquals(initialLayer == 1, player.isHighPriority());
            runner.stepIdleFrames(2);
            assertFalse(signals.revolveHold(), "a player still on the door cannot trigger it again");
        } finally {
            config.setSessionOverride(romKey, previousRom);
            config.setSessionOverride(SonicConfiguration.CROSS_GAME_FEATURES_ENABLED, false);
            config.setSessionOverride(SonicConfiguration.MAIN_CHARACTER_CODE, "sonic");
        }
    }
}
