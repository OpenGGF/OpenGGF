package com.openggf.game.sonic3k.objects;

import com.openggf.camera.Camera;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.game.GameModuleRegistry;
import com.openggf.game.GameRng;
import com.openggf.game.GameServices;
import com.openggf.game.PlayerCharacter;
import com.openggf.game.rules.GameRules;
import com.openggf.game.session.SessionManager;
import com.openggf.game.sonic3k.events.Sonic3kMHZEvents;
import com.openggf.game.sonic3k.runtime.MhzZoneRuntimeState;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectManager;
import com.openggf.level.objects.TestObjectServices;
import com.openggf.tests.TestEnvironment;
import com.openggf.tests.TestablePlayableSprite;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.Comparator;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class TestMhzPollenParticle {
    @ParameterizedTest
    @CsvSource({"0,true", "1,true", "5,true", "6,true", "0,false", "1,false"})
    void onlyAllocatedPollenConsumesLeafAndRandomState(int room, boolean landing) {
        TestEnvironment.configureGameModuleFixture(SonicGame.SONIC_3K);
        try {
            var lead = new TestablePlayableSprite("sonic", (short) 80, (short) 64);
            lead.setGameRulesForTest(GameRules.SONIC_3K);
            lead.setTopSolidBit((byte) 0x0C);
            var autumn = new Sonic3kMHZEvents() {
                @Override public boolean isSeasonFlagSet() { return true; }
            };
            var zone = new MhzZoneRuntimeState(1, PlayerCharacter.SONIC_ALONE, autumn);
            var camera = new Camera(SonicConfigurationService.createStandalone());
            var random = new GameRng(GameRng.Flavour.S3K, 4);
            var services = new TestObjectServices() {
                @Override public MhzZoneRuntimeState zoneRuntimeState() { return zone; }
            }.withRng(random).withCamera(camera).withGameState(GameServices.gameState())
                    .withGameModule(GameModuleRegistry.getCurrent());
            var objects = new ObjectManager(List.of(), new Sonic3kObjectRegistry(),
                    0, null, null, null, camera, services);
            services.withDirectObjectManager(objects);
            objects.reset(0);
            objects.enforceSlotLimit();
            int parentSlot = objects.getLastDynamicSlotExclusive() - room - 1;
            var spawner = objects.createDynamicObjectAtSlot(MhzPollenSpawnerInstance::new, parentSlot);
            if (landing) {
                lead.setAir(true);
                lead.setYSpeed((short) 0x0400);
                spawner.update(1, lead);
                lead.setAir(false);
            }
            lead.setXSpeed((short) 0x0600);
            spawner.update(2, lead);

            // sub_3DA24 (sonic3k.asm:81675-81689) always draws for the gate.
            var expected = new GameRng(GameRng.Flavour.S3K, 4);
            assertEquals(0xA4, expected.nextRaw());
            var particles = objects.activeObjectsOfType(MhzPollenParticleInstance.class).stream()
                    .sorted(Comparator.comparingInt(AbstractObjectInstance::getSlotIndex)).toList();
            assertEquals(room, particles.size());
            assertEquals(room, zone.pollenParticleCount());
            assertEquals(room, zone.pollenLeafPatternCounter());
            for (int i = 0; i < room; i++) {
                var particle = particles.get(i);
                assertEquals(parentSlot + i + 1, particle.getSlotIndex());
                assertEquals(i == 2 ? MhzPollenParticleInstance.ArtMode.POLLEN
                        : MhzPollenParticleInstance.ArtMode.BIG_LEAF, particle.getArtMode());
                if (landing) expected.nextRaw();
            }
            assertEquals(expected.getSeed(), random.getSeed());
            if (landing && room > 0) {
                // First velocity pair in word_3DB50 (sonic3k.asm:81771-81777)
                // with the next random value $00A43488.
                assertEquals(8, particles.getFirst().getVelocityX());
                assertEquals(-0xA4, particles.getFirst().getVelocityY());
            }
        } finally {
            AbstractObjectInstance.resetCameraBoundsForTests();
            SessionManager.clear();
            GameModuleRegistry.reset();
        }
    }

    @Test
    void aLevelBurstStillAcceleratesBeforeSwitchingToDrift() {
        // The first and fourth entries of word_3DB50 can cancel the
        // entire upward impulse. The rising routine still runs once.
        var particle = new MhzPollenParticleInstance(128, 64, 0x81, 0, 3, 0x40,
                MhzPollenParticleInstance.ArtMode.POLLEN, true);
        particle.update(1, null);
        assertEquals(64, particle.getY());
        assertEquals(12, particle.getVelocityY());
        particle.update(2, null);
        assertEquals(0x100, particle.getVelocityX(), "keep the burst angle on entry to drift");
        assertEquals(15, particle.getVelocityY());

        // Position uses the old speed, then the floating routine adds 3.
        // After ten floating passes 10 * 12 + 45 * 3 = 255 subpixels.
        for (int i = 3; i <= 11; i++) particle.update(i, null);
        assertEquals(64, particle.getY());
        particle.update(12, null);
        assertEquals(65, particle.getY());
    }
}
