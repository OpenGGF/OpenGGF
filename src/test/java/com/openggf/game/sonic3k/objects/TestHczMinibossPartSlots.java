package com.openggf.game.sonic3k.objects;

import com.openggf.audio.AudioManager;
import com.openggf.camera.Camera;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.game.CheckpointState;
import com.openggf.game.GameStateManager;
import com.openggf.game.rewind.RewindRegistry;
import com.openggf.game.sonic3k.Sonic3kGameModule;
import com.openggf.game.sonic3k.constants.Sonic3kObjectIds;
import com.openggf.level.WaterSystem;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectInstance;
import com.openggf.level.objects.ObjectManager;
import com.openggf.level.objects.ObjectPlayerQuery;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.TestObjectServices;
import com.openggf.level.objects.TouchResponseProvider;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.Comparator;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;

/**
 * Obj_HCZ_MinibossLoop's parts are nine real SSTs: Child1_HCZMiniboss_RocketsEngine
 * allocates four rockets and the engine after the boss, and each rocket's Init
 * allocates its HCZMiniboss_RocketTouch exhaust after the engine
 * (sonic3k.asm:139384-139394,139650-139655,140715-140726). Their lifetimes after
 * the killing hit decide which low slots later allocations reuse.
 */
class TestHczMinibossPartSlots {
    private final RewindRegistry rewind = new RewindRegistry();
    private final Camera camera = new Camera(SonicConfigurationService.createStandalone());
    private final ObjectSpawn bossSpawn = new ObjectSpawn(0x3720, 0x580,
            Sonic3kObjectIds.HCZ_MINIBOSS, 0, 0, false, 0x580, 0);

    @AfterEach
    void resetCameraBounds() {
        AbstractObjectInstance.resetCameraBoundsForTests();
    }

    private ObjectManager arena() {
        camera.setX((short) 0x3670);
        camera.setY((short) 0x500);
        var services = new TestObjectServices() {
            final CheckpointState checkpoint = mock(CheckpointState.class);
            final ObjectPlayerQuery query = new ObjectPlayerQuery(() -> null, List::of);
            @Override public CheckpointState checkpointState() { return checkpoint; }
            @Override public ObjectPlayerQuery playerQuery() { return query; }
        };
        services.withCamera(camera).withGameState(new GameStateManager())
                .withGameModule(new Sonic3kGameModule()).withWaterSystem(new WaterSystem())
                .withAudioManager(mock(AudioManager.class));
        var manager = new ObjectManager(List.of(bossSpawn), new Sonic3kObjectRegistry(), 0, null, null, null,
                camera, services);
        services.withDirectObjectManager(manager);
        manager.enableExecThenLoadPlacement();
        manager.reset(camera.getX());
        manager.setRewindInPlaceRestoreEnabledForTest(false);
        rewind.register(manager.rewindSnapshottable());
        return manager;
    }

    private void step(ObjectManager manager) {
        manager.update(camera.getX(), null, List.of(), manager.getFrameCounter(), false);
    }

    /** Trigger window, arena locks, the $78 fade wait, then HCZMinibossLoop_Init. */
    private HczMinibossInstance runToTrigger(ObjectManager manager) {
        step(manager);
        var boss = manager.activeObjectsOfType(HczMinibossInstance.class).getFirst();
        camera.setY((short) 0x390);
        step(manager);
        camera.setX((short) 0x3680);
        camera.setY((short) 0x638);
        return boss;
    }

    private void runToLoopInit(ObjectManager manager, HczMinibossInstance boss) {
        for (int i = 0; i < 200 && manager.activeObjectsOfType(HczMinibossInstance.RocketChild.class).isEmpty(); i++) {
            step(manager);
        }
        assertFalse(boss.isDestroyed());
        assertFalse(manager.activeObjectsOfType(HczMinibossInstance.RocketChild.class).isEmpty(),
                "the loop did not create its rockets");
    }

    private static <T extends AbstractObjectInstance> List<T> bySlot(ObjectManager manager, Class<T> type) {
        return manager.activeObjectsOfType(type).stream()
                .filter(o -> !o.isDestroyed())
                .sorted(Comparator.comparingInt(AbstractObjectInstance::getSlotIndex)).toList();
    }

    private static List<Integer> slots(List<? extends AbstractObjectInstance> objects) {
        return objects.stream().map(AbstractObjectInstance::getSlotIndex).toList();
    }

    @Test
    void loopInitAllocatesRocketsAndEngineThenEachRocketsExhaustInOnePass() {
        var manager = arena();
        var boss = runToTrigger(manager);
        int slot = boss.getSlotIndex();
        runToLoopInit(manager, boss);

        var rockets = bySlot(manager, HczMinibossInstance.RocketChild.class);
        assertEquals(List.of(slot + 2, slot + 3, slot + 4, slot + 5), slots(rockets),
                "the four rockets follow the boss and its water column");
        assertEquals(List.of(0, 2, 4, 6), rockets.stream().map(HczMinibossInstance.RocketChild::subtype).toList());
        var engine = bySlot(manager, HczMinibossInstance.EngineChild.class);
        assertEquals(List.of(slot + 6), slots(engine), "Obj_HCZMiniboss_Engine is the fifth list entry");
        var thruster = engine.getFirst();
        assertEquals(slot, thruster.parentSlot());
        assertEquals(0x10, thruster.getShieldReactionFlags());
        assertFalse(thruster.publishesTouchResponseListEntryThisFrame(), "init only installs the routine");
        assertTrue(rockets.stream().allMatch(rocket -> rocket.parentSlot() == slot));
        var exhausts = bySlot(manager, HczMinibossInstance.RocketTouchChild.class);
        assertEquals(List.of(slot + 7, slot + 8, slot + 9, slot + 10), slots(exhausts),
                "each rocket's Init allocates its exhaust on the same object pass, after the engine");
        assertEquals(slots(rockets), exhausts.stream().map(HczMinibossInstance.RocketTouchChild::parentSlot).toList());
        for (var rocket : rockets) {
            assertEquals(0x8B, rocket.getCollisionFlags(), "SetUp_ObjAttributes arms $8B for the Init pass");
            assertTrue(rocket.publishesTouchResponseListEntryThisFrame());
        }

        step(manager);
        for (var rocket : rockets) {
            assertEquals(0, rocket.getCollisionFlags(), "_WaitForParentActive clears collision_flags");
        }
        TouchResponseProvider.TouchRegion[] regions = boss.getMultiTouchRegions();
        assertNotNull(regions);
        assertEquals(1, regions.length, "only the core occupies the boss's touch entry");
        for (int i = 0; i < 2; i++) {
            step(manager);
            boolean even = (manager.getVblaCounter() & 1) == 0;
            assertEquals(even, thruster.publishesTouchResponseListEntryThisFrame());
            assertEquals(even ? 0x92 : 0, thruster.getCollisionFlags());
            assertEquals(boss.getY() + 0x24, thruster.getY());
            assertTrue(exhausts.stream().noneMatch(HczMinibossInstance.RocketTouchChild::publishesTouchResponseListEntryThisFrame));
        }
    }

    @Test
    void rocketsWaitOneDispatchForBitThreeAndTheLowerPairHoldsItsPlace() {
        var manager = arena();
        var boss = runToTrigger(manager);
        runToLoopInit(manager, boss);
        var rockets = bySlot(manager, HczMinibossInstance.RocketChild.class);
        int[] heldX = rockets.stream().mapToInt(ObjectInstance::getX).toArray();
        int[] heldY = rockets.stream().mapToInt(ObjectInstance::getY).toArray();

        // Init pass, then _WaitForParentActive reads bit 3 and only installs the angles.
        step(manager);
        for (int i = 0; i < 4; i++) {
            assertEquals(heldX[i], rockets.get(i).getX(), "no sub_6AB1A on the arming dispatch");
            assertEquals(heldY[i], rockets.get(i).getY());
        }
        step(manager);
        // Subtypes 0/2 enter routine 4 and orbit; 4/6 sit in routine 6 without moving.
        assertNotEquals(heldY[0], rockets.get(0).getY(), "subtype 0 follows the descending boss");
        assertEquals(heldY[2], rockets.get(2).getY(), "subtype 4 waits in routine 6");
        assertEquals(heldY[3], rockets.get(3).getY(), "subtype 6 waits in routine 6");
    }

    @Test
    @RequiresRom(SonicGame.SONIC_3K)
    void killingHitKeepsRocketSlotsAsDebrisAndFreesEngineAndExhaustsOnTheirNextDispatch() {
        var manager = arena();
        var boss = runToTrigger(manager);
        int slot = boss.getSlotIndex();
        runToLoopInit(manager, boss);
        for (int i = 0; i < 0x60; i++) {
            step(manager);
        }
        boss.collapseToFinalHit();
        boss.onPlayerAttack(null, null);
        assertTrue(boss.isDefeated());

        step(manager);
        var rockets = bySlot(manager, HczMinibossInstance.RocketChild.class);
        assertEquals(List.of(slot + 2, slot + 3, slot + 4, slot + 5), slots(rockets));
        for (var rocket : rockets) {
            assertTrue(rocket.statusBit7(), "loc_849D8 converts the same SST");
            assertEquals(0, rocket.getCollisionFlags());
            assertFalse(rocket.publishesTouchResponseListEntryThisFrame());
        }
        for (int part = slot + 6; part <= slot + 10; part++) {
            assertFalse(manager.reserveDynamicSlot(part), "Go_Delete_Sprite keeps SST " + part + " this pass");
        }
        assertEquals(List.of(slot + 11), slots(bySlot(manager, HczMinibossInstance.DefeatExplosion.class)),
                "Child6_CreateBossExplosion allocates after the nine parts");

        step(manager);
        for (int part = slot + 6; part <= slot + 10; part++) {
            assertTrue(manager.reserveDynamicSlot(part), "Delete_Current_Sprite freed SST " + part);
            manager.releaseDynamicSlot(part);
        }
        assertEquals(List.of(slot + 2, slot + 3, slot + 4, slot + 5),
                slots(bySlot(manager, HczMinibossInstance.RocketChild.class)), "debris keeps its SSTs");

        var controller = bySlot(manager, HczMinibossInstance.DefeatExplosion.class).getFirst();
        assertReplaysIdentically(manager, 4);
        var restored = bySlot(manager, HczMinibossInstance.DefeatExplosion.class).getFirst();
        assertNotSame(controller, restored);
        assertEquals(slot + 11, restored.getSlotIndex());
    }

    @Test
    void createChildStopsAtTheFirstFailedAllocation() {
        var manager = arena();
        var boss = runToTrigger(manager);
        int slot = boss.getSlotIndex();
        int last = manager.getLastDynamicSlotExclusive();
        for (int s = slot + 4; s < last; s++) {
            manager.reserveDynamicSlot(s);
        }
        runToLoopInit(manager, boss);
        step(manager);

        var rockets = bySlot(manager, HczMinibossInstance.RocketChild.class);
        assertEquals(List.of(slot + 2, slot + 3), slots(rockets));
        assertEquals(List.of(0, 2), rockets.stream().map(HczMinibossInstance.RocketChild::subtype).toList());
        assertTrue(bySlot(manager, HczMinibossInstance.EngineChild.class).isEmpty(), "no engine after a failure");
        assertTrue(bySlot(manager, HczMinibossInstance.RocketTouchChild.class).isEmpty(),
                "each rocket's own exhaust allocation fails silently");
        assertFalse(boss.isDestroyed());
    }

    @Test
    void rocketsAndExhaustsRewindAcrossTheFirstFiringPass() {
        var manager = arena();
        var boss = runToTrigger(manager);
        runToLoopInit(manager, boss);
        // WaitForParentActive, two $3F waits, then $1F before firing
        // (HCZMiniboss_Rockets_Fire, sonic3k.asm:139687-139723).
        int fire = 1 + 0x40 + 0x40 + 0x20;
        for (int i = 0; i < fire - 1; i++) {
            step(manager);
        }
        var before = bySlot(manager, HczMinibossInstance.RocketChild.class);
        assertEquals(4, before.size());
        assertTrue(before.stream().allMatch(r -> r.exhaustHidden() && r.getCollisionFlags() == 0x8B));
        assertReplaysIdentically(manager, 1);
        var after = bySlot(manager, HczMinibossInstance.RocketChild.class);
        assertEquals(slots(before), slots(after));
        assertNotSame(before.getFirst(), after.getFirst());
        assertTrue(after.stream().noneMatch(HczMinibossInstance.RocketChild::exhaustHidden));
        var exhausts = bySlot(manager, HczMinibossInstance.RocketTouchChild.class);
        assertEquals(slots(after), exhausts.stream().map(HczMinibossInstance.RocketTouchChild::parentSlot).toList());
        for (int pass = 0; pass < 2; pass++) {
            for (var exhaust : exhausts) {
                assertEquals((manager.getVblaCounter() & 1) == 0, exhaust.publishesTouchResponseListEntryThisFrame());
                assertEquals(0, exhaust.getCollisionFlags());
            }
            step(manager);
        }
    }

    private void assertReplaysIdentically(ObjectManager manager, int passes) {
        manager.validateRewindReferenceClosure();
        var saved = rewind.capture();
        List<List<String>> first = run(manager, passes);
        manager.resetForSynchronousActTransition(camera.getX());
        rewind.restore(saved);
        manager.validateRewindReferenceClosure();
        assertEquals(first, run(manager, passes));
    }

    private List<List<String>> run(ObjectManager manager, int passes) {
        List<List<String>> frames = new java.util.ArrayList<>();
        for (int i = 0; i < passes; i++) {
            step(manager);
            frames.add(describeParts(manager));
        }
        return frames;
    }

    private static List<String> describeParts(ObjectManager manager) {
        return manager.getActiveObjects().stream()
                .filter(o -> o instanceof HczMinibossInstance.RocketChild
                        || o instanceof HczMinibossInstance.EngineChild
                        || o instanceof HczMinibossInstance.RocketTouchChild)
                .map(o -> (AbstractObjectInstance) o)
                .filter(o -> !o.isDestroyed())
                .sorted(Comparator.comparingInt(AbstractObjectInstance::getSlotIndex))
                .map(o -> o.getSlotIndex() + ":" + o.getClass().getSimpleName() + "@" + o.getX() + "," + o.getY()
                        + " c=" + ((TouchResponseProvider) o).getCollisionFlags()
                        + " l=" + o.publishesTouchResponseListEntryThisFrame()
                        + " b=" + o.getPriorityBucket())
                .toList();
    }

    @Test
    @RequiresRom(SonicGame.SONIC_3K)
    void postResultsControlTakesTheLowestSlotLeftByTheEngineAndExhaustsWhileDebrisRemains() {
        var manager = arena();
        var boss = runToTrigger(manager);
        int slot = boss.getSlotIndex();
        runToLoopInit(manager, boss);
        for (int i = 0; i < 0x80; i++) {
            step(manager);
        }
        camera.setY((short) (boss.getY() - 0x40));
        boss.collapseToFinalHit();
        boss.onPlayerAttack(null, null);
        for (int i = 0; i < 0x50 && !boss.isDestroyed(); i++) {
            // Follow the scattering debris as the player's camera would, so the
            // rockets stay inside Obj_FlickerMove's range window until the handoff.
            var debris = bySlot(manager, HczMinibossInstance.RocketChild.class);
            if (!debris.isEmpty()) {
                int left = debris.stream().mapToInt(ObjectInstance::getX).min().orElseThrow();
                int right = debris.stream().mapToInt(ObjectInstance::getX).max().orElseThrow();
                camera.setX((short) ((left + right) / 2 - 0xA0));
            }
            step(manager);
        }
        assertTrue(boss.isDestroyed(), "loc_6A22A replaced the boss");
        assertEquals(List.of(slot + 2, slot + 3, slot + 4, slot + 5),
                slots(bySlot(manager, HczMinibossInstance.RocketChild.class)), "debris still holds its SSTs");
        var post = manager.activeObjectsOfType(HczMinibossEndSignControl.PostResultsControl.class);
        assertEquals(1, post.size());
        // Wait_FadeToLevelMusic's loc_85674 takes the lowest free SST for
        // Obj_Song_Fade_ToLevelMusic, then loc_6A22A's AllocateObject takes the
        // next one (sonic3k.asm:179747-179759,139588-139597).
        assertEquals(slot + 7, post.getFirst().getSlotIndex());
        var sign = bySlot(manager, HczMinibossEndSignControl.class).getFirst();
        assertEquals(slot, sign.getSlotIndex());
        assertEquals(0x77, sign.waitTimerAfterInitialization());
        var retained = sign.retainedChildDrawHeader();
        manager.validateRewindReferenceClosure();
        var saved = rewind.capture();
        manager.resetForSynchronousActTransition(camera.getX());
        rewind.restore(saved);
        manager.validateRewindReferenceClosure();
        var restored = bySlot(manager, HczMinibossEndSignControl.class).getFirst();
        var restoredPost = bySlot(manager, HczMinibossEndSignControl.PostResultsControl.class).getFirst();
        assertNotSame(post.getFirst(), restoredPost);
        assertNotSame(sign, restored);
        assertEquals(slot, restored.getSlotIndex());
        assertEquals(slot + 7, restoredPost.getSlotIndex());
        assertEquals(retained, restored.retainedChildDrawHeader());
        assertEquals(0x77, restored.waitTimerAfterInitialization());
    }
}
