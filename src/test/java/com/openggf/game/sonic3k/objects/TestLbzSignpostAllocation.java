package com.openggf.game.sonic3k.objects;

import com.openggf.audio.AudioManager;
import com.openggf.camera.Camera;
import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.game.GameRng;
import com.openggf.game.GameStateManager;
import com.openggf.game.rewind.RewindRegistry;
import com.openggf.game.rewind.RewindSnapshotDiff;
import com.openggf.game.sonic3k.Sonic3kGameModule;
import com.openggf.game.sonic3k.constants.Sonic3kObjectIds;
import com.openggf.game.sonic3k.resources.S3kRuntimeArtCoordinator;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectManager;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.TestObjectServices;
import com.openggf.tests.TestablePlayableSprite;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;

/** LBZ1 allocates children after the executing owner, including the box that drops the boss. */
class TestLbzSignpostAllocation {
    private static final int ROOT = 10;
    private static final int X = 0x3EC0;
    private static final int Y = 0x160;

    @AfterEach
    void clearCamera() {
        AbstractObjectInstance.resetCameraBoundsForTests();
    }

    @Test
    @RequiresRom(SonicGame.SONIC_3K)
    void carriedBoxReleasesBeforeItsChildrenAndSignUsesTheOriginalBossSlot() {
        var world = new World("sonic", X - 128, Y - 64);
        var ship = new Lbz1RobotnikEventController(new ObjectSpawn(
                X, Y - 0x34, Sonic3kObjectIds.LBZ1_ROBOTNIK, 0, 0, false, 0));
        world.manager.addDynamicObjectAtSlot(ship, ROOT);
        world.step(1);
        assertEquals(List.of(11), world.slots(Lbz1RobotnikEventController.Attachment.class));
        assertEquals(List.of(12), world.slots(LbzMinibossBoxChild.class));
        assertEquals(sequence(13, 10), world.slots(LbzMinibossBoxRig.Panel.class));

        // Start at the second rise threshold. The flame comes after all ten panels.
        ship.forceRoutineForTest(0x0C);
        world.step(1);
        assertEquals(List.of(11, 23), world.slots(Lbz1RobotnikEventController.Attachment.class));
        world.step(31);
        assertTrue(world.slots(LbzMinibossInstance.class).isEmpty());
        world.step(1);
        assertEquals(List.of(24), world.slots(LbzMinibossInstance.class));
        assertEquals(sequence(25, 13), world.slots(LbzMinibossInstance.ArmPanel.class));
        var boss = world.manager.activeObjectsOfType(LbzMinibossInstance.class).getFirst();
        assertEquals(X, boss.getX());
        assertEquals(Y, boss.getY());
        world.step(1);
        assertTrue(world.slots(LbzMinibossBoxChild.class).isEmpty());
        world.step(24);
        assertEquals(sequence(19, 4), world.slots(LbzMinibossBoxRig.Panel.class));

        boss.forceOpenForTest(X, Y);
        for (int hit = 0; hit < 6; hit++) {
            if (hit > 0) world.step(0x20);
            boss.onPlayerAttack(world.player, null);
        }
        assertTrue(boss.isDefeatedForTest());
        world.step(1 + 0x40);
        assertEquals(List.of(24), world.slots(S3kBossDefeatSignpostFlow.class));
        assertFalse(world.slots(LbzMinibossInstance.ArmPanel.class).isEmpty());
        world.replay(3);
        world.step(0x77 - 3);
        assertTrue(world.slots(S3kSignpostInstance.class).isEmpty());
        world.step(1);
        assertEquals(List.of(25), world.slots(S3kSignpostInstance.class));
        assertEquals(List.of(26), world.slots(S3kSignpostStubChild.class));
    }

    @Test
    @RequiresRom(SonicGame.SONIC_3K)
    void bothKnucklesBoxesPrecedeThePanelsAndTheWallOutlivesTheSignHandoff() {
        var world = new World("knuckles", 0x3BC0, 0x932);
        var staging = new LbzMinibossBoxKnuxInstance(new ObjectSpawn(
                0x3CC0, 0x990, Sonic3kObjectIds.LBZ_MINIBOSS_BOX_KNUX, 0, 0, false, 0));
        world.manager.addDynamicObjectAtSlot(staging, ROOT);
        world.step(1);
        assertEquals(List.of(11, 12), world.slots(LbzMinibossBoxChild.class));
        assertEquals(sequence(13, 20), world.slots(LbzMinibossBoxRig.Panel.class));
        world.step(120);
        assertTrue(world.slots(LbzMinibossInstance.class).isEmpty());
        world.step(1);
        assertEquals(List.of(33, 34), world.slots(LbzMinibossInstance.class));
        assertEquals(sequence(35, 26), world.slots(LbzMinibossInstance.ArmPanel.class));
        world.step(24);
        assertEquals(List.of(19, 20, 21, 22, 29, 30, 31, 32), world.slots(LbzMinibossBoxRig.Panel.class));

        staging.onKnucklesMinibossDefeated(0);
        world.step(1);
        assertTrue(world.slots(LbzMinibossBoxKnuxInstance.WallAnchor.class).isEmpty());
        staging.onKnucklesMinibossDefeated(2);
        world.step(1);
        assertEquals(List.of(11), world.slots(LbzMinibossBoxKnuxInstance.RaiseMaxY.class));
        assertEquals(sequence(12, 5), world.slots(LbzMinibossBoxKnuxInstance.WallAnchor.class));
        assertEquals(List.of(17, 18, 23, 24, 25), world.slots(LbzMinibossInstance.ExplosionControl.class));
        assertEquals(5, world.slots(S3kBossExplosionChild.class).size());
        world.step(40);
        assertTrue(world.slots(LbzMinibossBoxKnuxInstance.RaiseMaxY.class).isEmpty());
        assertEquals(0xA80, world.camera.getMaxY());
        world.replay(3);
        world.camera.setY((short) 0xA7C);
        world.step(2);
        assertEquals(List.of(ROOT), world.slots(S3kBossDefeatSignpostFlow.class));
        world.step(120);
        assertEquals(List.of(11), world.slots(S3kSignpostInstance.class));
        assertEquals(List.of(17), world.slots(S3kSignpostStubChild.class));
        assertTrue(world.slots(LbzMinibossInstance.ExplosionControl.class).isEmpty());
        assertEquals(sequence(12, 5), world.slots(LbzMinibossBoxKnuxInstance.WallAnchor.class));
    }

    @Test
    @RequiresRom(SonicGame.SONIC_3K)
    void lastHitMovesBodyAndChainBeforeExplosionAndRelease() {
        var world = new World("sonic", X - 128, Y - 64);
        var boss = new LbzMinibossInstance(new ObjectSpawn(
                X, Y, Sonic3kObjectIds.LBZ_MINIBOSS, 0, 0, false, 0));
        world.manager.addDynamicObjectAtSlot(boss, ROOT);
        world.step(1);
        boss.forceOpenForTest(X, Y);
        int linkX = boss.getPanelXForTest(0, false);
        world.player.setCentreX((short) (X + 8));
        world.player.setCentreY((short) Y);
        boss.collapseToFinalHit();
        boss.onPlayerAttack(world.player, null);
        world.step(1);
        assertEquals(X + 1, boss.getX());
        assertEquals(Y - 1, boss.getY());
        assertEquals(linkX + 1, boss.getPanelXForTest(0, false));
        var burst = world.manager.activeObjectsOfType(LbzMinibossInstance.ExplosionControl.class).getFirst();
        assertEquals(X + 1, burst.getX());
        assertEquals(Y - 1, burst.getY());
    }

    @Test
    void wallAnchorLivesThroughItsOwnWaitEvenWhenTheBurstCannotSpawn() {
        var world = new World("knuckles", 0x3BC0, 0x932);
        int last = world.manager.getLastDynamicSlotExclusive() - 1;
        var anchor = new LbzMinibossBoxKnuxInstance.WallAnchor(new ObjectSpawn(
                0x3CC0, 0x990, 0, 6, 0, false, 0));
        world.manager.addDynamicObjectAtSlot(anchor, last);
        world.step(1);
        assertEquals(0x3D00, anchor.getX());
        assertEquals(0xA20, anchor.getY());
        assertTrue(world.slots(LbzMinibossInstance.ExplosionControl.class).isEmpty());
        world.step(0x100);
        assertEquals(List.of(last), world.slots(LbzMinibossBoxKnuxInstance.WallAnchor.class));
        world.step(1);
        assertTrue(world.slots(LbzMinibossBoxKnuxInstance.WallAnchor.class).isEmpty());
    }

    @Test
    void inactiveAlternateBoxRetainsItsPlacementUntilTheCoarseBoundaryIsCrossed() {
        var world = new World("knuckles", X, Y);
        var box = new LbzMinibossBoxInstance(new ObjectSpawn(
                X, Y, Sonic3kObjectIds.LBZ_MINIBOSS_BOX, 0, 0, false, 0));
        world.manager.addDynamicObjectAtSlot(box, ROOT);
        world.step(2);
        assertEquals(List.of(ROOT), world.slots(LbzMinibossBoxInstance.class));
        assertTrue(world.slots(LbzMinibossBoxRig.Panel.class).isEmpty());
        world.camera.setX((short) ((X & ~0x7F) + 0x100));
        world.step(1);
        assertTrue(world.slots(LbzMinibossBoxInstance.class).isEmpty());
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 3, 10})
    void panelAllocationStopsAtTheEndOfTheTableAndRewindsWithoutDuplicates(int available) {
        var world = new World("sonic", X - 128, Y - 64);
        int boxSlot = world.manager.getLastDynamicSlotExclusive() - available - 1;
        var box = new LbzMinibossBoxInstance(new ObjectSpawn(
                X, Y, Sonic3kObjectIds.LBZ_MINIBOSS_BOX, 0, 0, false, 0));
        world.manager.addDynamicObjectAtSlot(box, boxSlot);
        world.step(1);
        assertEquals(sequence(boxSlot + 1, available), world.slots(LbzMinibossBoxRig.Panel.class));
        world.replay(1);
        assertNotSame(box, world.manager.activeObjectsOfType(LbzMinibossBoxInstance.class).getFirst());
    }

    private static List<Integer> sequence(int first, int count) {
        return IntStream.range(first, first + count).boxed().toList();
    }

    @Test
    @RequiresRom(SonicGame.SONIC_3K)
    void throwWaitsForTheCommandAndRisingColumnsWaitForTheNextPass() {
        var world = new World("sonic", 0x3AE7, 0xA0);
        world.player.setCentreX((short) 0x3B87);
        world.player.setCentreY((short) 0x100);
        var actor = new CutsceneKnucklesLbz1Instance(new ObjectSpawn(
                0x3BF4, 0xEC, Sonic3kObjectIds.CUTSCENE_KNUCKLES, 0, 0, false, 0));
        world.manager.addDynamicObjectAtSlot(actor, ROOT);
        world.step(1);
        assertTrue(actor.hasHelperSignalForTest());
        world.step(1 + 60);
        assertEquals(6, actor.getRoutineForTest());
        world.step(53);
        assertEquals(0x1B, actor.getMappingFrameForTest());
        assertTrue(world.slots(CutsceneKnucklesLbz1ThrownBomb.class).isEmpty());
        world.step(1);
        var thrown = world.manager.activeObjectsOfType(CutsceneKnucklesLbz1ThrownBomb.class).getFirst();
        assertEquals(0x3BEA, thrown.getX());
        assertEquals(0xD8, thrown.getY());
        world.step(111);
        assertEquals(549, thrown.getY());
        assertFalse(thrown.isDestroyed(), "Sprite_CheckDeleteXY keeps the slot on the out-of-bounds turn");
        world.step(1);
        assertTrue(world.slots(CutsceneKnucklesLbz1ThrownBomb.class).isEmpty());

        world.step(32);
        var pillars = world.manager.activeObjectsOfType(CutsceneKnucklesLbz1CollapseChild.class);
        assertEquals(4, pillars.size());
        assertTrue(pillars.stream().allMatch(p -> p.getY() == 0x1A0));
        assertTrue(world.slots(S3kBossExplosionChild.class).isEmpty());
        var rng = world.manager.getObjectServices().rng();
        var expected = new GameRng(GameRng.Flavour.S3K);
        assertEquals(expected.getSeed(), rng.getSeed());
        world.step(1);
        var bursts = world.manager.activeObjectsOfType(S3kBossExplosionChild.class);
        assertEquals(4, bursts.size());
        for (int i = 0; i < 4; i++) {
            int random = expected.nextRaw();
            assertEquals(0x3BC0 - i * 0x40 + (random & 63) - 32, bursts.get(i).getX());
            assertEquals(0x19C + ((random >>> 16) & 63) - 32, bursts.get(i).getY());
        }
        assertEquals(expected.getSeed(), rng.getSeed());
        world.step(6);
        assertEquals(12, world.slots(S3kBossExplosionChild.class).size());
        world.replay(12);
        var restoredPillars = world.manager.activeObjectsOfType(CutsceneKnucklesLbz1CollapseChild.class);
        assertEquals(List.of(0, 1, 2, 3), restoredPillars.stream().map(p -> p.getSpawn().subtype()).toList());
        assertEquals(List.of(0x3BC0, 0x3B80, 0x3B40, 0x3B00),
                restoredPillars.stream().map(CutsceneKnucklesLbz1CollapseChild::getX).toList());
        assertTrue(restoredPillars.stream().noneMatch(pillars::contains));
        world.step(75);
        assertEquals(4, world.slots(CutsceneKnucklesLbz1CollapseChild.class).size());
        world.step(1);
        assertTrue(world.slots(CutsceneKnucklesLbz1CollapseChild.class).isEmpty());
    }

    private static final class World {
        private final Camera camera;
        private final TestablePlayableSprite player;
        private final ObjectManager manager;
        private final RewindRegistry rewind = new RewindRegistry();
        private int frame;

        private World(String character, int x, int y) {
            var config = SonicConfigurationService.createStandalone();
            config.setSessionOverride(SonicConfiguration.MAIN_CHARACTER_CODE, character);
            camera = new Camera(config);
            camera.setX((short) x);
            camera.setY((short) y);
            player = new TestablePlayableSprite(character, (short) x, (short) y);
            camera.setFocusedSprite(player);
            var services = new TestObjectServices() {
                private final S3kRuntimeArtCoordinator art = new S3kRuntimeArtCoordinator(hardwareTiming());
                @Override public S3kRuntimeArtCoordinator runtimeArtCoordinator() { return art; }
            };
            services.withCamera(camera).withConfiguration(config).withGameState(new GameStateManager())
                    .withGameModule(new Sonic3kGameModule()).withAudioManager(mock(AudioManager.class));
            manager = new ObjectManager(List.of(), new Sonic3kObjectRegistry(), 0, null, null, null, camera, services);
            services.withDirectObjectManager(manager);
            manager.enableExecThenLoadPlacement();
            manager.enforceSlotLimit();
            manager.reset(x);
            manager.setRewindInPlaceRestoreEnabledForTest(false);
            rewind.register(manager.rewindSnapshottable());
            rewind.register(services.rng());
        }

        private void replay(int steps) {
            var saved = rewind.capture();
            int start = frame;
            step(steps);
            var expected = rewind.capture();
            manager.resetForSynchronousActTransition(camera.getX());
            rewind.restore(saved);
            manager.validateRewindReferenceClosure();
            frame = start;
            step(steps);
            var actual = rewind.capture();
            assertEquals(expected.entries().keySet(), actual.entries().keySet());
            for (var key : expected.entries().keySet()) {
                var diff = RewindSnapshotDiff.diffKey(key, expected.get(key), actual.get(key));
                assertTrue(diff.isEmpty(), diff::toString);
            }
        }

        private void step(int count) {
            for (int i = 0; i < count; i++) manager.update(camera.getX(), player, List.of(), frame++, false);
        }

        private List<Integer> slots(Class<? extends AbstractObjectInstance> type) {
            return manager.activeObjectsOfType(type).stream().map(AbstractObjectInstance::getSlotIndex).sorted().toList();
        }
    }
}
