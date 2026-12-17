package com.openggf.game.sonic3k.objects;

import com.openggf.camera.Camera;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.game.GameModuleRegistry;
import com.openggf.game.GameRng;
import com.openggf.game.GameServices;
import com.openggf.game.PlayerCharacter;
import com.openggf.game.rewind.RewindRegistry;
import com.openggf.game.rewind.RewindSnapshotDiff;
import com.openggf.game.rules.GameRules;
import com.openggf.game.session.SessionManager;
import com.openggf.game.solid.DefaultSolidExecutionRegistry;
import com.openggf.game.sonic3k.constants.Sonic3kAnimationIds;
import com.openggf.game.sonic3k.constants.Sonic3kZoneIds;
import com.openggf.game.sonic3k.objects.FbzEndEggCapsuleExplosionController.FbzEndEggCapsuleNormalExplosion;
import com.openggf.game.sonic3k.objects.bosses.LbzFinalBoss2EggCapsuleInstance;
import com.openggf.game.sonic3k.runtime.LrzZoneRuntimeState;
import com.openggf.level.objects.AbstractObjectInstance;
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

class TestS3kFloatingCapsuleRelease {
    private static final int CAM_X = 0x100;
    private static final int CAM_Y = 0x100;
    private static final int X = CAM_X + 0xA0;
    private static final int Y = CAM_Y + 0x40;

    private GameRng rng;
    private Camera camera;
    private TestablePlayableSprite lead;
    private ObjectManager manager;
    private TestObjectServices services;
    private int vIntClock;

    @BeforeEach
    void setUp() {
        TestEnvironment.configureGameModuleFixture(SonicGame.SONIC_3K);
        rng = new GameRng(GameRng.Flavour.S3K);
        lead = new TestablePlayableSprite("sonic", (short) 16, (short) 16);
        lead.setGameRulesForTest(GameRules.SONIC_3K);
        camera = new Camera(SonicConfigurationService.createStandalone());
        camera.setFocusedSprite(lead);
        camera.setX((short) CAM_X);
        camera.setY((short) CAM_Y);
        GameServices.gameState().resetSession();
        services = new TestObjectServices().withRng(rng).withCamera(camera)
                .withSolidExecutionRegistry(new DefaultSolidExecutionRegistry())
                .withGameState(GameServices.gameState())
                .withGameModule(GameModuleRegistry.getCurrent());
        services.zoneRuntimeRegistry().install(
                new LrzZoneRuntimeState(Sonic3kZoneIds.ZONE_LRZ_BOSS_HPZ, 0, PlayerCharacter.SONIC_ALONE));
        manager = new ObjectManager(List.of(), new Sonic3kObjectRegistry(), 0, null, null, null, camera, services);
        services.withDirectObjectManager(manager);
        manager.reset(0);
        vIntClock = 0;
    }

    @AfterEach
    void tearDown() {
        AbstractObjectInstance.resetCameraBoundsForTests();
        SessionManager.clear();
        GameModuleRegistry.reset();
    }

    private static Stream<AbstractS3kFloatingEndEggCapsuleInstance> capsules() {
        return Stream.of(
                new Aiz2EndEggCapsuleInstance(X, Y),
                new Mgz2EndEggCapsuleInstance(X, Y),
                new LbzFinalBoss2EggCapsuleInstance(X, Y),
                new LrzEndBossEggCapsule());
    }

    @ParameterizedTest
    @MethodSource("capsules")
    void allFloatingCapsulesOpenWithDeterministicChildrenAndControllerOwnedRng(
            AbstractS3kFloatingEndEggCapsuleInstance capsule) {
        manager.addDynamicObjectAtSlot(capsule, 0x10);
        if (capsule instanceof LrzEndBossEggCapsule) {
            // Route-8 init pass sets X/Y from camera before patrol begins.
            step();
            assertEquals(CAM_X + 0xA0, capsule.getX());
            assertEquals(CAM_Y - 0x40, capsule.getY());
        }
        assertEquals(4, capsule.getPriorityBucket(), "ObjDat_EggCapsule priority $200 maps to bucket 4");

        triggerUndersideButton(capsule);
        assertEquals(0, rng.getSeed(), "button trigger itself must not draw RNG");
        moveLeadClearOfCapsule(capsule);

        var expected = new GameRng(GameRng.Flavour.S3K);
        int openX = 0;
        int openY = 0;
        List<Mgz2CapsuleAnimalInstance> animals = List.of();
        for (int frame = 0; frame <= 24; frame++) {
            step();
            boolean createsExplosion = frame < 21 && frame % 3 == 0;
            int random = createsExplosion ? expected.nextRaw() : 0;
            assertEquals(expected.getSeed(), rng.getSeed(), "opening + " + frame);

            if (frame == 0) {
                openX = capsule.getX();
                openY = capsule.getY();
                assertEquals(5, manager.activeObjectsOfType(FbzEndEggCapsuleFragmentInstance.class).size());
                var fragments = manager.activeObjectsOfType(FbzEndEggCapsuleFragmentInstance.class).stream()
                        .sorted(Comparator.comparingInt(FbzEndEggCapsuleFragmentInstance::getSlotIndex)).toList();
                int[] fragOffsets = {0, -0x10, 0x10, -0x18, 0x18};
                for (int i = 0; i < fragOffsets.length; i++) {
                    assertEquals(0x11 + i, fragments.get(i).getSlotIndex());
                    assertEquals(i << 1, fragments.get(i).getSpawn().subtype());
                    assertEquals((openX + fragOffsets[i]) & 0xFFFF, fragments.get(i).getX());
                }

                animals = manager.activeObjectsOfType(Mgz2CapsuleAnimalInstance.class).stream()
                        .sorted(Comparator.comparingInt(Mgz2CapsuleAnimalInstance::getSlotIndex)).toList();
                int[] animalOffsets = {0, -8, 8, 0x10, -0x10, -0x18, 0x18, -4, 4};
                assertEquals(animalOffsets.length, animals.size());
                for (int i = 0; i < animalOffsets.length; i++) {
                    var animal = animals.get(i);
                    assertEquals(0x16 + i, animal.getSlotIndex());
                    assertEquals(i << 1, animal.getSpawn().subtype());
                    assertEquals((openX + animalOffsets[i]) & 0xFFFF, animal.getX());
                    assertEquals(5, animal.getPriorityBucket());
                    assertTrue(animal.isHighPriority());
                }
                assertEquals(0x1F, manager.activeObjectsOfType(
                        FbzEndEggCapsuleExplosionController.class).getFirst().getSlotIndex());
            } else if (frame == 1) {
                // loc_8689C Refresh_ChildPosition applies child_dy = -4 + 8 = +4.
                assertEquals((capsule.getX() - 0x10) & 0xFFFF, animals.get(4).getX());
                assertEquals((capsule.getY() + 4) & 0xFFFF, animals.get(4).getY());
                assertEquals(1, animals.getFirst().getPriorityBucket());
            }

            if (createsExplosion) {
                var latest = manager.activeObjectsOfType(FbzEndEggCapsuleNormalExplosion.class).stream()
                        .max(Comparator.comparingInt(FbzEndEggCapsuleNormalExplosion::getSlotIndex)).orElseThrow();
                assertEquals(openX + (random & 0x3F) - 0x20, latest.getX());
                assertEquals(openY + ((random >>> 16) & 0x3F) - 0x20, latest.getY());
            }
            assertEquals(frame < 22 ? 1 : 0,
                    manager.activeObjectsOfType(FbzEndEggCapsuleExplosionController.class).size(),
                    "controller occupancy on opening + " + frame);
        }
    }

    @Test
    void waitingAnimalTracksSwingingParentAndOrbitsAfterSubtypeDelay() {
        var capsule = new Mgz2EndEggCapsuleInstance(X, Y);
        manager.addDynamicObjectAtSlot(capsule, 0x10);
        triggerUndersideButton(capsule);
        // Keep lead below the capsule and to its right.
        lead.setCentreX((short) (X + 0x10));
        lead.setCentreY((short) (Y + 0x58));
        lead.setAir(false);
        lead.setXSpeed((short) 0);
        lead.setYSpeed((short) 0);
        lead.setGSpeed((short) 0);

        // Opening + 0: loc_86820 init leaves y at openY - 4 (child_dy incremented to +4 for next pass).
        step();
        var animal4 = manager.activeObjectsOfType(Mgz2CapsuleAnimalInstance.class).stream()
                .sorted(Comparator.comparingInt(Mgz2CapsuleAnimalInstance::getSlotIndex))
                .toList().get(4);
        assertEquals(8, animal4.getSpawn().subtype());
        assertEquals((capsule.getX() - 0x10) & 0xFFFF, animal4.getX());
        assertEquals((capsule.getY() - 4) & 0xFFFF, animal4.getY());
        assertEquals(5, animal4.getPriorityBucket());

        // Opening + 1..+32: loc_8689C tracks parent with child_dy = +4 while $2E counts 31..0.
        for (int frame = 1; frame <= 32; frame++) {
            step();
            assertEquals((capsule.getX() - 0x10) & 0xFFFF, animal4.getX(), "frame " + frame);
            assertEquals((capsule.getY() + 4) & 0xFFFF, animal4.getY(), "frame " + frame);
            assertEquals(5, animal4.getPriorityBucket(), "frame " + frame);
        }

        // Opening + 33: $2E underflows 0 -> -1; Refresh_ChildPosition runs, priority becomes $80,
        // and loc_868B6 starts on the next pass.
        step();
        assertEquals(1, animal4.getPriorityBucket());
        int transitionX = (capsule.getX() - 0x10) & 0xFFFF;
        int transitionY = (capsule.getY() + 4) & 0xFFFF;
        assertEquals(transitionX, animal4.getX());
        assertEquals(transitionY, animal4.getY());

        // Opening + 34: first loc_868B6 pass accelerates toward (lead.x, lead.y - $30 - subtype(8))
        // from initial xVel = -$200, yVel = 0.
        step();
        assertEquals((transitionX - 2) & 0xFFFF, animal4.getX());
        assertEquals(transitionY, animal4.getY());

        // The first five downward accelerations total 240/256 of a pixel.
        // On the sixth move the accumulated fraction advances Y.
        for (int i = 2; i <= 5; i++) {
            step();
        }
        assertEquals(transitionY, animal4.getY());
        step();
        assertEquals(transitionY + 1, animal4.getY());
        assertEquals(transitionX - 11, animal4.getX());
    }

    @Test
    void marbleGardenDriftsOnTheResultsPassBeforeTheLastAnimalLetsGo() {
        lead = new TestablePlayableSprite("tails", (short) X, (short) Y);
        lead.setGameRulesForTest(GameRules.SONIC_3K);
        camera.setFocusedSprite(lead);
        camera.setX((short) CAM_X);
        camera.setY((short) CAM_Y);
        var capsule = new Mgz2EndEggCapsuleInstance(X, Y) {
            @Override
            protected void spawnResultsScreen() {
                // The capsule starts moving before the results object runs.
            }
        };
        manager.addDynamicObjectAtSlot(capsule, 0x10);
        triggerUndersideButton(capsule);
        moveLeadClearOfCapsule(capsule);
        step();
        int openedX = capsule.getX();
        var last = manager.activeObjectsOfType(Mgz2CapsuleAnimalInstance.class).stream()
                .max(Comparator.comparingInt(Mgz2CapsuleAnimalInstance::getSlotIndex)).orElseThrow();
        for (int i = 0; i < 0x40; i++) {
            step();
        }
        assertEquals(openedX, capsule.getX());
        assertEquals(openedX + 4, last.getX());
        assertFalse(GameServices.gameState().isEndOfLevelActive());

        // The $40 post-open timer and the last animal's $40 wait expire together.
        step();
        assertTrue(GameServices.gameState().isEndOfLevelActive());
        assertEquals(openedX - 1, capsule.getX());
        assertEquals(openedX + 3, last.getX());
        step();
        assertEquals(openedX - 2, capsule.getX());
        assertEquals(openedX + 5, last.getX());
    }

    @Test
    void orbitTransitionsToFlyOffAfterResultsClearAndCoarseCullsOffscreen() {
        var capsule = new Aiz2EndEggCapsuleInstance(X, Y) {
            @Override
            protected void spawnResultsScreen() {
                // The test controls the end of the results window below.
                // No results artwork or ROM is needed to drive the animals.
            }
        };
        manager.addDynamicObjectAtSlot(capsule, 0x10);
        triggerUndersideButton(capsule);
        lead.setCentreX((short) (X + 0x40));
        lead.setCentreY((short) (Y + 0x40));
        lead.setAir(false);
        lead.setXSpeed((short) 0);
        lead.setYSpeed((short) 0);
        lead.setGSpeed((short) 0);

        // Open and advance past postOpenTimer ($40 -> -1 on opening + 65) so results start.
        for (int i = 0; i <= 66; i++) {
            step();
        }
        assertTrue(GameServices.gameState().isEndOfLevelActive());
        var animal0 = manager.activeObjectsOfType(Mgz2CapsuleAnimalInstance.class).stream()
                .sorted(Comparator.comparingInt(Mgz2CapsuleAnimalInstance::getSlotIndex))
                .findFirst().orElseThrow();

        // Clear _unkFAA8 before End_of_level_flag: loc_868B6 runs its final orbit step,
        // switches to loc_868F2, and sets hFlip = true; subq #2 begins on the following pass.
        GameServices.gameState().setEndOfLevelActive(false);
        step();
        int xAtTransition = animal0.getX();
        int yAtTransition = animal0.getY();
        for (int i = 1; i <= 8; i++) {
            step();
            assertEquals((xAtTransition - 2 * i) & 0xFFFF, animal0.getX());
            assertEquals(yAtTransition, animal0.getY());
        }

        // Fly left until Sprite_CheckDelete coarse-X culls the animal offscreen.
        for (int i = 0; i < 400 && !animal0.isDestroyed(); i++) {
            step();
        }
        assertTrue(animal0.isDestroyed(), "loc_868F2 must cull through Sprite_CheckDelete once offscreen");
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 4, 5, 13, 14, 15})
    void exhaustionNeverWrapsOrDrawsForAnUnallocatedExplosion(int room) {
        var capsule = new Mgz2EndEggCapsuleInstance(X, Y);
        manager.addDynamicObjectAtSlot(capsule, manager.getLastDynamicSlotExclusive() - room - 1);
        triggerUndersideButton(capsule);
        moveLeadClearOfCapsule(capsule);

        step();
        assertEquals(1 + room, manager.getActiveObjects().size());
        assertEquals(Math.min(5, room),
                manager.activeObjectsOfType(FbzEndEggCapsuleFragmentInstance.class).size());
        assertEquals(Math.min(9, Math.max(0, room - 5)),
                manager.activeObjectsOfType(Mgz2CapsuleAnimalInstance.class).size());
        assertEquals(0, rng.getSeed());
        for (int i = 0; i < 21; i++) {
            step();
        }
        assertEquals(0, rng.getSeed());
    }

    @Test
    void recreatingAnOpenFloatingCapsuleRebindsWaitingAnimalsWithoutRepeatingRngDraw() {
        var rewind = new RewindRegistry();
        rewind.register(manager.rewindSnapshottable());
        rewind.register(rng);

        var capsule = new LbzFinalBoss2EggCapsuleInstance(X, Y);
        manager.addDynamicObjectAtSlot(capsule, 0x10);
        triggerUndersideButton(capsule);
        moveLeadClearOfCapsule(capsule);
        step(); // opening + 0
        step(); // opening + 1 (animals 1..8 still in PHASE_WAIT tracking parent)

        var before = manager.activeObjectsOfType(Mgz2CapsuleAnimalInstance.class);
        assertEquals(9, before.size());
        assertEquals(8, before.stream().filter(animal -> animal.getPriorityBucket() == 5).count());
        int clockAtCapture = vIntClock;
        var open = rewind.capture();
        for (int i = 0; i < 12; i++) {
            step();
        }
        var expected = rewind.capture();

        manager.setRewindInPlaceRestoreEnabledForTest(false);
        manager.getActiveObjects().stream().toList().forEach(manager::removeDynamicObject);
        rewind.restore(open);
        vIntClock = clockAtCapture;

        var restoredCapsule = manager.activeObjectsOfType(LbzFinalBoss2EggCapsuleInstance.class).getFirst();
        assertNotSame(capsule, restoredCapsule);
        var after = manager.activeObjectsOfType(Mgz2CapsuleAnimalInstance.class);
        assertEquals(9, after.size());
        assertTrue(after.stream().noneMatch(before::contains));
        for (int i = 0; i < 12; i++) {
            step();
        }
        var replay = rewind.capture();
        assertEquals(expected.entries().keySet(), replay.entries().keySet());
        for (var key : expected.entries().keySet()) {
            var diff = RewindSnapshotDiff.diffKey(key, expected.get(key), replay.get(key));
            assertTrue(diff.isEmpty(), diff::toString);
        }
    }

    private void triggerUndersideButton(AbstractS3kFloatingEndEggCapsuleInstance capsule) {
        lead.setCentreX((short) capsule.getX());
        // Approach from below inside loc_86770's 28-pixel trigger range.
        // Starting inside the solid button would cancel the upward speed at
        // the collision checkpoint before the button tests it.
        lead.setCentreY((short) (capsule.getPieceY(1) + 0x1A));
        lead.setAir(true);
        lead.setYSpeed((short) -0x200);
        lead.setAnimationId(Sonic3kAnimationIds.ROLL);
        step();
        assertEquals(capsule.getY() + 0x24 - 8, capsule.getPieceY(1),
                () -> "Expected the button to recess. " + capsule.traceDebugDetails()
                        + " Player at " + lead.getCentreX() + ", " + lead.getCentreY()
                        + ", y speed " + lead.getYSpeed() + ", animation " + lead.getAnimationId());
        assertTrue(manager.activeObjectsOfType(Mgz2CapsuleAnimalInstance.class).isEmpty());
    }

    private void moveLeadClearOfCapsule(AbstractS3kFloatingEndEggCapsuleInstance capsule) {
        lead.setCentreX((short) (capsule.getX() + 0x60));
        lead.setCentreY((short) (capsule.getY() + 0x80));
        lead.setAir(true);
        lead.setYSpeed((short) 0);
    }

    private void step() {
        manager.update(camera.getX(), lead, List.of(), vIntClock++, false, true, true);
        manager.refreshPostCameraRenderState();
    }
}
