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
import com.openggf.game.PlayableEntity;
import com.openggf.graphics.GLCommand;
import com.openggf.level.Pattern;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectLifetimeOps;
import com.openggf.level.objects.ObjectManager;
import com.openggf.level.objects.ObjectRenderManager;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.ObjectSpriteSheet;
import com.openggf.level.objects.TestObjectServices;
import com.openggf.level.render.PatternSpriteRenderer;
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
    private int animalDraws;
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
        services = new TestObjectServices() {
            private final ObjectRenderManager recording = new ObjectRenderManager(null) {
                private final PatternSpriteRenderer animals = new PatternSpriteRenderer(
                        new ObjectSpriteSheet(new Pattern[0], List.of(), 0, 1)) {
                    @Override public boolean isReady() { return true; }
                    @Override public void drawFrameIndex(int frame, int x, int y, boolean hFlip, boolean vFlip) {
                        animalDraws++;
                    }
                };

                @Override public PatternSpriteRenderer getRenderer(String key) { return null; }
                @Override public PatternSpriteRenderer getAnimalRenderer() { return animals; }
                @Override public int getAnimalTypeA() { return 0; }
                @Override public int getAnimalTypeB() { return 1; }
            };

            @Override public ObjectRenderManager renderManager() { return recording; }
        }.withRng(rng).withCamera(camera)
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
        var button = button();
        assertEquals(0x11, button.getSlotIndex());
        assertEquals(List.of(0x12, 0x13), propellers().stream()
                .map(S3kFloatingEggCapsulePropeller::getSlotIndex).toList());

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
                // sub_865DE creates its children before loc_86698's swing step.
                openX = openingController().getX();
                openY = openingController().getY();
                assertEquals(openX, capsule.getX());
                // loc_867AA's child_dy change is first used by the next refresh.
                assertEquals((capsule.getY() + 0x1C) & 0xFFFF, button.getY());
                assertEquals(capsule.getX(), button.getX());
                assertEquals(5, manager.activeObjectsOfType(FbzEndEggCapsuleFragmentInstance.class).size());
                var fragments = manager.activeObjectsOfType(FbzEndEggCapsuleFragmentInstance.class).stream()
                        .sorted(Comparator.comparingInt(FbzEndEggCapsuleFragmentInstance::getSlotIndex)).toList();
                int[] fragOffsets = {0, -0x10, 0x10, -0x18, 0x18};
                for (int i = 0; i < fragOffsets.length; i++) {
                    assertEquals(0x14 + i, fragments.get(i).getSlotIndex());
                    assertEquals(i << 1, fragments.get(i).getSpawn().subtype());
                    assertEquals((openX + fragOffsets[i]) & 0xFFFF, fragments.get(i).getX());
                }

                animals = manager.activeObjectsOfType(Mgz2CapsuleAnimalInstance.class).stream()
                        .sorted(Comparator.comparingInt(Mgz2CapsuleAnimalInstance::getSlotIndex)).toList();
                int[] animalOffsets = {0, -8, 8, 0x10, -0x10, -0x18, 0x18, -4, 4};
                assertEquals(animalOffsets.length, animals.size());
                for (int i = 0; i < animalOffsets.length; i++) {
                    var animal = animals.get(i);
                    assertEquals(0x19 + i, animal.getSlotIndex());
                    assertEquals(i << 1, animal.getSpawn().subtype());
                    assertEquals((openX + animalOffsets[i]) & 0xFFFF, animal.getX());
                    assertEquals(5, animal.getPriorityBucket());
                    assertTrue(animal.isHighPriority());
                }
                assertEquals(0x22, manager.activeObjectsOfType(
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
        assertEquals((openingController().getY() - 4) & 0xFFFF, animal4.getY());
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

    private Mgz2CapsuleAnimalInstance firstAnimalFlyingLeft() {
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
        var animal0 = animalAt(0x19);

        // Clear _unkFAA8 before End_of_level_flag: loc_868B6 runs its final orbit step,
        // switches to loc_868F2, and sets hFlip = true; subq #2 begins on the following pass.
        GameServices.gameState().setEndOfLevelActive(false);
        step();
        return animal0;
    }

    @Test
    void orbitTransitionsToFlyOffAfterResultsClearAndCoarseCullsOffscreen() {
        var animal0 = firstAnimalFlyingLeft();
        int xAtTransition = animal0.getX();
        int yAtTransition = animal0.getY();
        for (int i = 1; i <= 8; i++) {
            step();
            assertEquals((xAtTransition - 2 * i) & 0xFFFF, animal0.getX());
            assertEquals(yAtTransition, animal0.getY());
        }

        // At camera X $100 the last in-range chunk begins at $80.
        for (int i = 0; i < 400 && animal0.getX() > 0x81; i++) {
            step();
        }
        assertTrue(animal0.getX() == 0x80 || animal0.getX() == 0x81);
        assertDraws(animal0, 1);
        step();
        assertTrue(animal0.getX() < 0x80);
        assertPending(animal0);

        var probe = new Blocker();
        manager.addDynamicObjectAfterSlot(probe, 0x18);
        assertTrue(probe.getSlotIndex() > 0x19);
        manager.removeDynamicObject(probe);
        camera.setX((short) 0);
        assertNextTurnFrees(animal0);
        var next = new Blocker();
        manager.addDynamicObjectAfterSlot(next, 0x18);
        assertEquals(0x19, next.getSlotIndex());
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 2, 3, 7, 8, 16, 17, 18})
    void exhaustionNeverWrapsOrDrawsForAnUnallocatedExplosion(int room) {
        var capsule = new Mgz2EndEggCapsuleInstance(X, Y);
        manager.addDynamicObjectAtSlot(capsule, manager.getLastDynamicSlotExclusive() - room - 1);
        triggerUndersideButton(capsule);
        // loc_86592 stops ChildObjDat_86B6C at the first failed allocation.
        assertEquals(Math.min(2, room - 1), propellers().size());
        moveLeadClearOfCapsule(capsule);

        step();
        int openingRoom = Math.max(0, room - 3);
        assertEquals(1 + room, manager.getActiveObjects().size());
        assertEquals(Math.min(5, openingRoom),
                manager.activeObjectsOfType(FbzEndEggCapsuleFragmentInstance.class).size());
        assertEquals(Math.min(9, Math.max(0, openingRoom - 5)),
                manager.activeObjectsOfType(Mgz2CapsuleAnimalInstance.class).size());
        assertEquals(0, rng.getSeed());
        for (int i = 0; i < 21; i++) {
            step();
        }
        assertEquals(0, rng.getSeed());
    }

    @Test
    void capsuleWithoutAnAllocatedButtonNeverOpens() {
        var capsule = new Mgz2EndEggCapsuleInstance(X, Y);
        manager.addDynamicObjectAtSlot(capsule, manager.getLastDynamicSlotExclusive() - 1);
        step();
        assertEquals(1, manager.getActiveObjects().size(), "no slot after the capsule for any part");
        for (int i = 0; i < 8; i++) {
            lead.setCentreX((short) capsule.getX());
            lead.setCentreY((short) (capsule.getY() + 0x24 + 0x1A));
            lead.setAir(true);
            lead.setYSpeed((short) -0x200);
            lead.setAnimationId(Sonic3kAnimationIds.ROLL);
            step();
        }
        assertEquals(0, capsule.traceDebugDetails().indexOf("cap=float"), capsule.traceDebugDetails());
        assertTrue(manager.activeObjectsOfType(FbzEndEggCapsuleFragmentInstance.class).isEmpty());
        assertEquals(0, rng.getSeed());
    }

    @Test
    void routeEightInitCreatesButtonThenPropellersAfterTheCapsuleInNativeSlotOrder() {
        // Team MGZ: capsule 8, button 9, slot 10 busy, propellers 11 and 12.
        manager.addDynamicObjectAtSlot(new Blocker(), 0x12);
        var capsule = Mgz2EndEggCapsuleInstance.createForCamera(CAM_X, CAM_Y);
        manager.addDynamicObjectAtSlot(capsule, 0x10);
        lead.setCentreX((short) (CAM_X + 0x40));
        lead.setCentreY((short) (CAM_Y + 0xC0));

        step(); // loc_86592 creation pass
        var button = button();
        var propellers = propellers();
        assertEquals(0x11, button.getSlotIndex());
        assertEquals(List.of(0x13, 0x14), propellers.stream()
                .map(S3kFloatingEggCapsulePropeller::getSlotIndex).toList());
        assertEquals(List.of(0, 2), propellers.stream().map(p -> p.getSpawn().subtype()).toList());
        assertEquals(CAM_X + 0xA0, capsule.getX());
        assertEquals(CAM_Y - 0x40, capsule.getY());
        assertEquals(capsule.getX(), button.getX());
        assertEquals(capsule.getY() + 0x24, button.getY());
        // loc_86802 falls into loc_86810's first Animate_RawNoSST step.
        assertEquals(7, propellers.get(0).mappingFrame());
        assertEquals(7, propellers.get(1).mappingFrame());

        int[] expectedFrames = {8, 9, 6, 7, 8, 9, 6};
        for (int frame : expectedFrames) {
            step();
            // loc_8662A moved the parent earlier in the same object pass.
            assertEquals(capsule.getX() - 0x14, propellers.get(0).getX());
            assertEquals(capsule.getX() + 0x14, propellers.get(1).getX());
            assertEquals(capsule.getY() - 0x24, propellers.get(0).getY());
            assertEquals(capsule.getX(), button.getX());
            assertEquals(capsule.getY() + 0x24, button.getY());
            assertEquals(frame, propellers.get(0).mappingFrame());
            assertEquals(frame, propellers.get(1).mappingFrame());
        }
        assertEquals(4, button.getPriorityBucket());
        assertEquals(4, propellers.getFirst().getPriorityBucket());
        assertFalse(button.isPressed());
    }

    @Test
    void partsLeaveTheirSlotsWithTheCapsule() {
        var capsule = new Mgz2EndEggCapsuleInstance(X, Y);
        manager.addDynamicObjectAtSlot(capsule, 0x10);
        step();
        step();
        assertEquals(4, manager.getActiveObjects().size());
        // Child_Draw_Sprite tests the parent on each child entry.
        com.openggf.level.objects.ObjectLifetimeOps.deleteNoRespawn(capsule);
        step();
        assertTrue(manager.getActiveObjects().isEmpty(), () -> manager.getActiveObjects().toString());
    }

    @Test
    void buttonSolidRunsBeforeItsRangeTestAndStopsAnOverlappingRiser() {
        var capsule = new Mgz2EndEggCapsuleInstance(X, Y);
        manager.addDynamicObjectAtSlot(capsule, 0x10);
        lead.setCentreX((short) (X + 0x60));
        lead.setCentreY((short) (Y + 0x80));
        step();
        var button = button();
        step();

        // Rolling Sonic inside word_867C2's range, but already eight pixels into
        // the button's air box: sub_86A54 resolves it before Check_PlayerInRange.
        int nextButtonY = button.getY();
        lead.setCentreX((short) capsule.getX());
        lead.setCentreY((short) (nextButtonY + 5 + lead.getYRadius() - 8));
        lead.setAir(true);
        lead.setYSpeed((short) -0x200);
        lead.setAnimationId(Sonic3kAnimationIds.ROLL);
        int yBefore = lead.getCentreY();
        step();
        assertFalse(button.isPressed(), () -> "y " + yBefore + " -> " + lead.getCentreY()
                + " button " + button.getY() + " ys " + lead.getYSpeed());
        assertEquals(0, lead.getYSpeed(), "sub_86A54 resolves the underside contact");
        assertTrue(lead.getCentreY() > yBefore, () -> "y " + yBefore + " -> " + lead.getCentreY()
                + " button " + button.getY());
        step();
        assertEquals(0, capsule.traceDebugDetails().indexOf("cap=float"));
    }

    @Test
    void destructiveRewindBeforeThePressReplaysTheButtonAndPropellerSlots() {
        var rewind = new RewindRegistry();
        rewind.register(manager.rewindSnapshottable());
        rewind.register(rng);

        var capsule = new Aiz2EndEggCapsuleInstance(X, Y);
        manager.addDynamicObjectAtSlot(capsule, 0x10);
        lead.setCentreX((short) (X + 0x60));
        lead.setCentreY((short) (Y + 0x80));
        step();
        step();
        int clockAtCapture = vIntClock;
        var beforePress = rewind.capture();
        var oldParts = List.<AbstractObjectInstance>of(button(), propellers().get(0), propellers().get(1));

        Runnable replay = () -> {
            pressFromBelow(capsule);
            moveLeadClearOfCapsule(capsule);
            for (int i = 0; i < 10; i++) {
                step();
            }
        };
        replay.run();
        assertTrue(button().isPressed());
        var expected = rewind.capture();

        manager.setRewindInPlaceRestoreEnabledForTest(false);
        manager.getActiveObjects().stream().toList().forEach(manager::removeDynamicObject);
        rewind.restore(beforePress);
        vIntClock = clockAtCapture;
        lead.setCentreX((short) (X + 0x60));
        lead.setCentreY((short) (Y + 0x80));

        var restoredCapsule = manager.activeObjectsOfType(Aiz2EndEggCapsuleInstance.class).getFirst();
        assertNotSame(capsule, restoredCapsule);
        assertEquals(1, manager.activeObjectsOfType(S3kFloatingEggCapsuleButton.class).size());
        assertEquals(2, propellers().size());
        assertFalse(oldParts.contains(button()));
        assertEquals(0x11, button().getSlotIndex());
        assertEquals(List.of(0x12, 0x13), propellers().stream()
                .map(S3kFloatingEggCapsulePropeller::getSlotIndex).toList());

        pressFromBelow(restoredCapsule);
        moveLeadClearOfCapsule(restoredCapsule);
        for (int i = 0; i < 10; i++) {
            step();
        }
        assertTrue(button().isPressed(), "restored button must signal the restored capsule");
        var replayed = rewind.capture();
        assertEquals(expected.entries().keySet(), replayed.entries().keySet());
        for (var key : expected.entries().keySet()) {
            var diff = RewindSnapshotDiff.diffKey(key, expected.get(key), replayed.get(key));
            assertTrue(diff.isEmpty(), diff::toString);
        }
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
        assertEquals(1, manager.activeObjectsOfType(S3kFloatingEggCapsuleButton.class).size());
        assertEquals(2, propellers().size());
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

    @Test
    void waitingAnimalDoesNotFollowItsParentOnTheDeletionPass() {
        var capsule = new Mgz2EndEggCapsuleInstance(X, Y);
        manager.addDynamicObjectAtSlot(capsule, 0x10);
        triggerUndersideButton(capsule);
        moveLeadClearOfCapsule(capsule);
        step();
        var waiting = animalAt(0x19 + 4);
        assertDraws(waiting, 1);
        camera.setX((short) (waiting.getX() + 0x180));
        step();
        assertPending(waiting);
        assertNextTurnFrees(waiting);
    }

    @Test
    void destructiveRewindRetainsPendingDeletionAfterTheCapsuleRetires() {
        var rewind = new RewindRegistry();
        rewind.register(manager.rewindSnapshottable());
        rewind.register(rng);
        var animal = firstAnimalFlyingLeft();
        ObjectLifetimeOps.deleteNoRespawn(
                manager.activeObjectsOfType(AbstractS3kFloatingEndEggCapsuleInstance.class).getFirst());
        step();
        assertTrue(manager.activeObjectsOfType(AbstractS3kFloatingEndEggCapsuleInstance.class).isEmpty());
        manager.validateRewindReferenceClosure();
        for (int i = 0; i < 400 && animal.getX() >= 0x80; i++) {
            step();
        }
        assertTrue(animal.getX() < 0x80);
        assertPending(animal);
        int clock = vIntClock;
        var pending = rewind.capture();
        assertNextTurnFrees(animal);
        var expected = rewind.capture();

        manager.setRewindInPlaceRestoreEnabledForTest(false);
        for (boolean cameraReturns : new boolean[] {false, true}) {
            manager.getActiveObjects().stream().toList().forEach(manager::removeDynamicObject);
            rewind.restore(pending);
            vIntClock = clock;
            var restored = animalAt(0x19);
            assertNotSame(animal, restored);
            assertEquals(animal.getX(), restored.getX());
            assertPending(restored);
            if (cameraReturns) {
                camera.setX((short) 0);
            }
            assertNextTurnFrees(restored);
            if (!cameraReturns) {
                var replay = rewind.capture();
                assertEquals(expected.entries().keySet(), replay.entries().keySet());
                for (var key : expected.entries().keySet()) {
                    var diff = RewindSnapshotDiff.diffKey(key, expected.get(key), replay.get(key));
                    assertTrue(diff.isEmpty(), diff::toString);
                }
            }
        }
    }

    private Mgz2CapsuleAnimalInstance animalAt(int slot) {
        return manager.activeObjectsOfType(Mgz2CapsuleAnimalInstance.class).stream()
                .filter(animal -> animal.getSlotIndex() == slot).findFirst().orElseThrow();
    }

    private void assertDraws(Mgz2CapsuleAnimalInstance animal, int expected) {
        animalDraws = 0;
        animal.appendRenderCommands(List.of());
        assertEquals(expected, animalDraws);
    }

    private void assertPending(Mgz2CapsuleAnimalInstance animal) {
        assertFalse(animal.isDestroyed());
        assertSame(animal, animalAt(animal.getSlotIndex()));
        assertDraws(animal, 0);
    }

    private void assertNextTurnFrees(Mgz2CapsuleAnimalInstance animal) {
        int x = animal.getX();
        int y = animal.getY();
        step();
        assertTrue(animal.isDestroyed());
        assertFalse(manager.getActiveObjects().contains(animal));
        assertEquals(x, animal.getX());
        assertEquals(y, animal.getY());
        assertDraws(animal, 0);
    }

    private void triggerUndersideButton(AbstractS3kFloatingEndEggCapsuleInstance capsule) {
        if (manager.activeObjectsOfType(S3kFloatingEggCapsuleButton.class).isEmpty()) {
            // Directly placed capsules allocate their parts on their first entry;
            // the button's own first entry only installs loc_86770.
            step();
        }
        var button = button();
        pressFromBelow(capsule);
        assertTrue(button.isPressed(),
                () -> "Expected the button to press. " + capsule.traceDebugDetails()
                        + " Player at " + lead.getCentreX() + ", " + lead.getCentreY()
                        + ", y speed " + lead.getYSpeed() + ", animation " + lead.getAnimationId());
        // The press entry refreshed before loc_867AA lowered child_dy.
        assertEquals((capsule.getY() + 0x24) & 0xFFFF, button.getY());
        assertTrue(manager.activeObjectsOfType(Mgz2CapsuleAnimalInstance.class).isEmpty());
    }

    private void pressFromBelow(AbstractS3kFloatingEndEggCapsuleInstance capsule) {
        lead.setCentreX((short) capsule.getX());
        // Approach from below inside loc_86770's 28-pixel trigger range.
        // Starting inside the solid button would cancel the upward speed at
        // sub_86A54 before the button tests it.
        lead.setCentreY((short) (capsule.getY() + 0x24 + 0x1A));
        lead.setAir(true);
        lead.setYSpeed((short) -0x200);
        lead.setAnimationId(Sonic3kAnimationIds.ROLL);
        step();
    }

    private FbzEndEggCapsuleExplosionController openingController() {
        return manager.activeObjectsOfType(FbzEndEggCapsuleExplosionController.class).getFirst();
    }

    private S3kFloatingEggCapsuleButton button() {
        return manager.activeObjectsOfType(S3kFloatingEggCapsuleButton.class).getFirst();
    }

    private List<S3kFloatingEggCapsulePropeller> propellers() {
        return manager.activeObjectsOfType(S3kFloatingEggCapsulePropeller.class).stream()
                .sorted(Comparator.comparingInt(S3kFloatingEggCapsulePropeller::getSlotIndex)).toList();
    }

    private static final class Blocker extends AbstractObjectInstance {
        Blocker() {
            super(new ObjectSpawn(0, 0, 0, 0, 0, false, 0), "slot-blocker");
        }

        @Override public boolean isPersistent() { return true; }
        @Override public void update(int vIntRunCount, PlayableEntity player) { }
        @Override public void appendRenderCommands(List<GLCommand> commands) { }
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
