package com.openggf.game.sonic3k.objects;

import com.openggf.camera.Camera;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.game.GameModuleRegistry;
import com.openggf.game.GameRng;
import com.openggf.game.GameServices;
import com.openggf.game.rewind.RewindRegistry;
import com.openggf.game.rewind.RewindSnapshotDiff;
import com.openggf.game.rules.GameRules;
import com.openggf.game.session.SessionManager;
import com.openggf.game.solid.DefaultSolidExecutionRegistry;
import com.openggf.game.sonic3k.objects.FbzEndEggCapsuleExplosionController.FbzEndEggCapsuleNormalExplosion;
import com.openggf.game.sonic3k.objects.bosses.HczEndBossEggCapsuleInstance;
import com.openggf.game.sonic3k.objects.bosses.MhzEndBossEggCapsuleInstance;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.NativeSstSlotAccess;
import com.openggf.level.objects.ObjectManager;
import com.openggf.level.objects.TestObjectServices;
import com.openggf.tests.TestEnvironment;
import com.openggf.tests.TestablePlayableSprite;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

class TestS3kUprightCapsuleRelease {
    private static final int X = 160, Y = 112;
    private GameRng rng;
    private TestablePlayableSprite lead;
    private ObjectManager manager;

    @BeforeEach
    void setUp() {
        TestEnvironment.configureGameModuleFixture(SonicGame.SONIC_3K);
        rng = new GameRng(GameRng.Flavour.S3K);
        lead = new TestablePlayableSprite("sonic", (short) 16, (short) 16);
        var camera = new Camera(SonicConfigurationService.createStandalone());
        camera.setFocusedSprite(lead);
        var services = new TestObjectServices().withRng(rng).withCamera(camera)
                .withSolidExecutionRegistry(new DefaultSolidExecutionRegistry())
                .withGameState(GameServices.gameState())
                .withGameModule(GameModuleRegistry.getCurrent());
        manager = new ObjectManager(List.of(), new Sonic3kObjectRegistry(), 0, null, null, null, camera, services);
        services.withDirectObjectManager(manager);
        manager.reset(0);
    }

    @AfterEach
    void tearDown() {
        AbstractObjectInstance.resetCameraBoundsForTests();
        SessionManager.clear();
        GameModuleRegistry.reset();
    }

    private static Stream<AbstractS3kEggCapsuleInstance> capsules() {
        return Stream.of(new MhzEndBossEggCapsuleInstance(X, Y),
                new HczEndBossEggCapsuleInstance(X, Y), new FbzEndEggCapsuleInstance(X, Y));
    }

    @Test
    void uprightButtonInitializesAfterItsParentAndSignalsOnItsOwnContactTurn() {
        var body = new MhzEndBossEggCapsuleInstance(X, Y);
        manager.addDynamicObjectAtSlot(body, 0x10);
        lead.setGameRulesForTest(GameRules.SONIC_3K);
        lead.setAir(true);
        lead.setCentreX((short) X);
        lead.setCentreY((short) (Y - 0x24 - 4 - lead.getYRadius() + 1));
        lead.setYSpeed((short) 0x180);
        step();
        var button = NativeSstSlotAccess.currentOwner(manager, 0x11);
        assertNotNull(button, "loc_8657A allocates the button before any fragment");
        assertEquals(Y - 0x24, button.getY());
        assertFalse(body.isButtonTriggered());
        assertTrue(lead.getAir());
        step();
        assertTrue(body.isButtonTriggered());
        assertFalse(body.isOpened());
        assertFalse(lead.getAir());
        assertEquals(0, rng.getSeed());
        step();
        assertTrue(body.isOpened());
        assertSame(button, NativeSstSlotAccess.currentOwner(manager, 0x11));
        assertInstanceOf(FbzEndEggCapsuleFragmentInstance.class,
                NativeSstSlotAccess.currentOwner(manager, 0x12));
    }

    @ParameterizedTest
    @MethodSource("capsules")
    void animalIndicesAndSuccessfulExplosionsDriveTheOpening(AbstractS3kEggCapsuleInstance capsule) {
        manager.addDynamicObjectAtSlot(capsule, 0x10);
        step();
        int firstChild = capsule.getSlotIndex() + 2;
        if (capsule instanceof AbstractS3kUprightEggCapsuleInstance upright) {
            upright.signalButtonPressed();
        } else {
            ((FbzEndEggCapsuleInstance) capsule).signalButtonPressed();
        }

        var expected = new GameRng(GameRng.Flavour.S3K);
        List<FbzEndEggCapsuleAnimalInstance> animals = List.of();
        for (int frame = 0; frame <= 24; frame++) {
            step();
            boolean createsExplosion = frame < 21 && frame % 3 == 0;
            int random = createsExplosion ? expected.nextRaw() : 0;
            assertEquals(expected.getSeed(), rng.getSeed(), "opening + " + frame);
            if (createsExplosion) {
                var latest = manager.activeObjectsOfType(FbzEndEggCapsuleNormalExplosion.class).stream()
                        .max(Comparator.comparingInt(FbzEndEggCapsuleNormalExplosion::getSlotIndex)).orElseThrow();
                assertEquals(X + (random & 0x3F) - 0x20, latest.getX());
                assertEquals(Y + ((random >>> 16) & 0x3F) - 0x20, latest.getY());
            }
            assertEquals(frame < 22 ? 1 : 0,
                    manager.activeObjectsOfType(FbzEndEggCapsuleExplosionController.class).size(),
                    "controller occupancy on opening + " + frame);
            if (frame == 0) {
                assertEquals(5, manager.activeObjectsOfType(FbzEndEggCapsuleFragmentInstance.class).size());
                animals = manager.activeObjectsOfType(FbzEndEggCapsuleAnimalInstance.class).stream()
                        .sorted(Comparator.comparingInt(FbzEndEggCapsuleAnimalInstance::getSlotIndex)).toList();
                int[] offsets = {0, -8, 8, 16, -16, -24, 24, -4, 4};
                assertEquals(offsets.length, animals.size());
                for (int i = 0; i < offsets.length; i++) {
                    var animal = animals.get(i);
                    assertEquals(firstChild + 5 + i, animal.getSlotIndex());
                    assertEquals(2 * i, animal.getSpawn().subtype());
                    assertEquals(X + offsets[i], animal.getX());
                    assertEquals(Y - 4, animal.getY());
                }
                assertEquals(firstChild + 14, manager.activeObjectsOfType(
                        FbzEndEggCapsuleExplosionController.class).getFirst().getSlotIndex());
            } else if (frame == 2) {
                // The centre child has expired its wait. The next index still waits.
                assertEquals(X + 2, animals.getFirst().getX());
                assertEquals(Y - 8, animals.getFirst().getY());
                assertEquals(X - 8, animals.get(1).getX());
                assertEquals(Y - 4, animals.get(1).getY());
            }
        }
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 8, 14, 15})
    void exhaustionNeverWrapsOrDrawsForAnUnallocatedExplosion(int room) {
        var capsule = new MhzEndBossEggCapsuleInstance(X, Y);
        manager.addDynamicObjectAtSlot(capsule, manager.getLastDynamicSlotExclusive() - room - 1);
        capsule.signalButtonPressed();
        step();
        assertEquals(1 + room, manager.getActiveObjects().size());
        assertEquals(Math.min(9, Math.max(0, room - 6)),
                manager.activeObjectsOfType(FbzEndEggCapsuleAnimalInstance.class).size());
        assertEquals(0, rng.getSeed());
        for (int i = 0; i < 21; i++) step();
        assertEquals(0, rng.getSeed());
    }

    @Test
    void recreatingAnOpenCapsuleResumesItsChildrenWithoutRepeatingADraw() {
        var rewind = new RewindRegistry();
        rewind.register(manager.rewindSnapshottable());
        rewind.register(rng);
        var capsule = new MhzEndBossEggCapsuleInstance(X, Y);
        manager.addDynamicObjectAtSlot(capsule, 0x10);
        capsule.signalButtonPressed();
        step();
        step();
        var open = rewind.capture();
        for (int i = 0; i < 8; i++) step();
        var expected = rewind.capture();
        manager.setRewindInPlaceRestoreEnabledForTest(false);
        manager.getActiveObjects().stream().toList().forEach(manager::removeDynamicObject);
        rewind.restore(open);
        assertNotSame(capsule, manager.activeObjectsOfType(MhzEndBossEggCapsuleInstance.class).getFirst());
        for (int i = 0; i < 8; i++) step();
        var replay = rewind.capture();
        assertEquals(expected.entries().keySet(), replay.entries().keySet());
        for (var key : expected.entries().keySet()) {
            var diff = RewindSnapshotDiff.diffKey(key, expected.get(key), replay.get(key));
            assertTrue(diff.isEmpty(), diff::toString);
        }
    }

    private void step() {
        manager.update(0, lead, List.of(), 0, false, true, true);
        manager.refreshPostCameraRenderState();
    }
}
