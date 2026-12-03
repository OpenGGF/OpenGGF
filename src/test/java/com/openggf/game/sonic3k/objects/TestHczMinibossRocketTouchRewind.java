package com.openggf.game.sonic3k.objects;

import com.openggf.configuration.SonicConfiguration;
import com.openggf.game.GameServices;
import com.openggf.game.sonic3k.Sonic3kLevelEventManager;
import com.openggf.game.rewind.CompositeSnapshot;
import com.openggf.game.rewind.RewindRegistry;
import com.openggf.game.sonic3k.constants.Sonic3kAnimationIds;
import com.openggf.game.sonic3k.constants.Sonic3kObjectIds;
import com.openggf.game.sonic3k.constants.Sonic3kZoneIds;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectConstructionContext;
import com.openggf.level.objects.ObjectInstance;
import com.openggf.level.objects.ObjectManager;
import com.openggf.level.objects.ObjectServices;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.sprites.playable.ObjectControlState;
import com.openggf.tests.HeadlessTestFixture;
import com.openggf.tests.TestEnvironment;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Array;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

@RequiresRom(SonicGame.SONIC_3K)
class TestHczMinibossRocketTouchRewind {
    private static final String ROCKET_TOUCH_CLASS =
            "com.openggf.game.sonic3k.objects.HczMinibossInstance$RocketTouchChild";

    @AfterEach
    void cleanup() {
        TestEnvironment.resetAll();
    }

    @Test
    void rocketTouchChildrenRestoreThroughGenericRecreateAndRelinkParentSlots() throws Exception {
        HeadlessTestFixture fixture = HeadlessTestFixture.builder()
                .withZoneAndAct(Sonic3kZoneIds.ZONE_HCZ, 0)
                .build();

        ObjectManager objectManager = GameServices.level().getObjectManager();
        assertNotNull(objectManager, "ObjectManager must be available for HCZ rewind restore");

        HczMinibossInstance parent = installPlacedHczMinibossParent(objectManager);
        assertNotNull(parent, "precondition: HCZ miniboss parent must be installed as a placed active object");
        invokePrivateNoArg(parent, "spawnRocketTouchChildren");

        List<AbstractObjectInstance> capturedChildren = liveRocketChildren(objectManager);
        assertEquals(4, capturedChildren.size(),
                "precondition: HCZ miniboss must expose four rocket touch children before capture");

        int[] capturedSlots = capturedChildren.stream()
                .mapToInt(AbstractObjectInstance::getSlotIndex)
                .toArray();
        int[] capturedRocketIndexes = capturedChildren.stream()
                .mapToInt(child -> intField(child, "rocketIndex"))
                .toArray();
        int[] capturedObjectIds = capturedChildren.stream()
                .mapToInt(child -> intField(child, "objectId"))
                .toArray();
        int[] capturedLayoutIndexes = capturedChildren.stream()
                .mapToInt(child -> intField(child, "layoutIndex"))
                .toArray();

        assertParentSlots(parent, capturedChildren);

        RewindRegistry registry = fixture.gameplayMode().getRewindRegistry();
        assertNotNull(registry, "RewindRegistry must be available after S3K boot");
        CompositeSnapshot snapshot = registry.capture();
        assertNotNull(snapshot, "capture() must return a snapshot");

        for (AbstractObjectInstance child : capturedChildren) {
            objectManager.removeDynamicObject(child);
        }
        assertEquals(0, liveRocketChildren(objectManager).size(),
                "diverge step must remove all rocket touch children");

        registry.restore(snapshot);

        HczMinibossInstance restoredParent = findHczMinibossParent(objectManager);
        assertNotNull(restoredParent, "restore must keep the live HCZ miniboss parent");

        List<AbstractObjectInstance> restoredChildren = liveRocketChildren(objectManager);
        assertEquals(4, restoredChildren.size(),
                "restore must recreate exactly four rocket touch children");

        for (int i = 0; i < restoredChildren.size(); i++) {
            AbstractObjectInstance restored = restoredChildren.get(i);
            assertEquals(capturedSlots[i], restored.getSlotIndex(),
                    "restored rocket child must keep captured dynamic slot " + i);
            assertEquals(capturedRocketIndexes[i], intField(restored, "rocketIndex"),
                    "restored rocket child must keep captured rocket index " + i);
            assertEquals(capturedObjectIds[i], intField(restored, "objectId"),
                    "restored rocket child must keep captured object id " + i);
            assertEquals(capturedLayoutIndexes[i], intField(restored, "layoutIndex"),
                    "restored rocket child must keep captured layout index " + i);
            assertEquals(capturedRocketIndexes[i] * 2, restored.getSpawn().subtype(),
                    "restored spawn subtype must remain slot-derivable");
            assertEquals(Sonic3kObjectIds.HCZ_MINIBOSS, restored.getSpawn().objectId(),
                    "restored spawn object id must remain the parent HCZ miniboss id");
            assertFalse(capturedChildren.contains(restored),
                    "restore must recreate the removed child instance rather than retaining a stale reference");
        }
        assertParentSlots(restoredParent, restoredChildren);
    }

    @Test
    void endSignControlReusesTheMinibossSlotAfterItsFadeWait() throws Exception {
        var fixture = HeadlessTestFixture.builder().withZoneAndAct(Sonic3kZoneIds.ZONE_HCZ, 0).build();
        ObjectManager manager = GameServices.level().getObjectManager();
        HczMinibossInstance parent = installPlacedHczMinibossParent(manager);
        int bossSlot = parent.getSlotIndex();
        Object state = TestHczMinibossVisualParity.field(parent, "state");
        TestHczMinibossVisualParity.set(state, "defeated", true);
        TestHczMinibossVisualParity.set(state, "hitCount", 0);
        invokePrivateNoArg(parent, "onDefeatStarted");
        invokePrivateNoArg(parent, "beginDefeatWait");
        for (int frame = 0; frame < 64; frame++) {
            invokePrivateNoArg(parent, "updateDefeated");
        }

        var control = manager.activeObjectsOfType(HczMinibossEndSignControl.class)
                .stream().filter(owner -> !owner.isDestroyed()).findFirst().orElseThrow();
        assertEquals(bossSlot, control.getSlotIndex(), "loc_6A22A replaces the boss in the same SST");
        assertEquals(0x77, control.waitTimerAfterInitialization());
        assertTrue(parent.isDestroyed());

        var header = control.retainedChildDrawHeader();
        var rewind = fixture.gameplayMode().getRewindRegistry();
        var transferred = rewind.capture();
        manager.removeDynamicObject(control);
        assertTrue(manager.activeObjectsOfType(HczMinibossEndSignControl.class).isEmpty());
        rewind.restore(transferred);

        var restored = manager.activeObjectsOfType(HczMinibossEndSignControl.class).getFirst();
        assertNotSame(control, restored);
        assertEquals(bossSlot, restored.getSlotIndex());
        assertEquals(header, restored.retainedChildDrawHeader());
        assertEquals(0x77, restored.waitTimerAfterInitialization());
    }

    @Test
    void laterControllerLocksPadsBeforeEndSignPublishesWait() {
        var config = GameServices.configuration();
        config.setSessionOverride(SonicConfiguration.MAIN_CHARACTER_CODE, "sonic");
        config.setSessionOverride(SonicConfiguration.SIDEKICK_CHARACTER_CODE, "tails");
        var fixture = HeadlessTestFixture.builder().withZoneAndAct(Sonic3kZoneIds.ZONE_HCZ, 1).build();
        var sonic = fixture.sprite();
        var tails = (AbstractPlayableSprite) GameServices.sprites().getSidekicks().getFirst();
        var manager = GameServices.level().getObjectManager();
        var endSign = manager.createDynamicObject(
                () -> new HczMinibossEndSignControl(sonic.getCentreX(), 0, null));
        endSign.beginNativeReplacement(endSign.getSlotIndex());
        endSign.allocatePostResultsControl();
        var controller = manager.activeObjectsOfType(HczMinibossEndSignControl.PostResultsControl.class)
                .getFirst();
        assertTrue(endSign.getSlotIndex() < controller.getSlotIndex());

        for (int pass = 0; pass < 120; pass++) {
            endSign.update(pass, sonic);
        }
        var events = (Sonic3kLevelEventManager) GameServices.module().getLevelEventProvider();
        events.requestHczPostTransitionCutscene();
        ObjectControlState.nativeBit7FullControl().applyTo(sonic);
        ObjectControlState.nativeBit7FullControl().applyTo(tails);
        sonic.setAnimationId(Sonic3kAnimationIds.VICTORY);
        tails.setAnimationId(Sonic3kAnimationIds.VICTORY);
        // Resolve the production owners in physical order on the title publication pass.
        endSign.update(120, sonic);
        GameServices.gameState().setEndOfLevelActive(false);
        assertFalse(events.restorePendingPostResultsPlayerControl(),
                "Act 1 results leave the completion flag to the retained title");
        controller.update(120, sonic);

        assertTrue(sonic.isControlLocked());
        assertTrue(tails.isControlLocked());
        assertTrue(tails.getCpuController().isController2SignedLocked());
        assertTrue(sonic.isTouchResponseSuppressedByObjectControl());
        assertFalse(sonic.isObjectControlSuppressesMovement(), "native P1 control is $80");
        assertTrue(tails.isObjectControlSuppressesMovement(), "P2 retains $81 until EndSign");
        assertEquals(Sonic3kAnimationIds.VICTORY.id(), sonic.getAnimationId());
        assertEquals(Sonic3kAnimationIds.VICTORY.id(), tails.getAnimationId());

        int endSignSlot = endSign.getSlotIndex();
        int controllerSlot = controller.getSlotIndex();
        var rewind = fixture.gameplayMode().getRewindRegistry();
        var publication = rewind.capture();
        for (int replay = 0; replay < 2; replay++) {
            if (replay != 0) {
                manager.removeDynamicObject(endSign);
                manager.removeDynamicObject(controller);
                assertTrue(manager.activeObjectsOfType(HczMinibossEndSignControl.class).isEmpty());
                assertTrue(manager.activeObjectsOfType(HczMinibossEndSignControl.PostResultsControl.class).isEmpty());
                rewind.restore(publication);
            }
            var liveEndSign = manager.activeObjectsOfType(HczMinibossEndSignControl.class).getFirst();
            var liveController = manager.activeObjectsOfType(HczMinibossEndSignControl.PostResultsControl.class)
                    .getFirst();
            if (replay != 0) {
                assertNotSame(endSign, liveEndSign);
                assertNotSame(controller, liveController);
                assertEquals(endSignSlot, liveEndSign.getSlotIndex());
                assertEquals(controllerSlot, liveController.getSlotIndex());
            }
            liveEndSign.update(121, sonic);
            liveController.update(121, sonic);
            assertFalse(sonic.isObjectControlled(), "the lower EndSign polls on the next dispatch");
            assertFalse(tails.isObjectControlled());
            assertEquals(Sonic3kAnimationIds.WAIT.id(), sonic.getAnimationId());
            assertEquals(Sonic3kAnimationIds.WAIT.id(), tails.getAnimationId());
            assertTrue(sonic.isControlLocked(), "the title's pad lock has its own lifetime");
            assertTrue(tails.getCpuController().isController2SignedLocked());

            // The lower slot polls before the title publishes its flag.
            sonic.setInWater(true);
            tails.setInWater(true);
            var camera = fixture.camera();
            short lockedMaxY = 0x0638;
            camera.setMaxYTarget(lockedMaxY);
            liveEndSign.update(122, sonic);
            GameServices.gameState().setEndOfLevelFlag(true);
            liveController.update(122, sonic);
            assertFalse(liveEndSign.isDestroyed());
            assertFalse(sonic.isControlLocked(), "the later helper starts the carrier in this pass");
            assertFalse(tails.getCpuController().isController2SignedLocked());
            assertEquals(lockedMaxY, camera.getMaxYTarget());
            liveEndSign.update(123, sonic);
            assertEquals(GameServices.level().getCurrentLevel().getMaxY(), camera.getMaxYTarget());
            assertTrue(liveEndSign.isDestroyed(), "the lower slot consumes the flag on its next pass");
        }
    }

    @Test
    void thirtyVortexBubblesRecreateAndDeleteAtTheDefeatHandoffOnBothTimelines() throws Exception {
        HeadlessTestFixture fixture = HeadlessTestFixture.builder()
                .withZoneAndAct(Sonic3kZoneIds.ZONE_HCZ, 0).build();
        ObjectManager manager = GameServices.level().getObjectManager();
        HczMinibossInstance parent = installPlacedHczMinibossParent(manager);
        invokePrivateNoArg(parent, "beginVortexSequence");
        List<AbstractObjectInstance> bubbles = liveBubbles(manager);
        assertEquals(30, bubbles.size(), "ChildObjDat_6AD92 creates $1E children");
        for (int frame = 0; frame < 40; frame++) {
            for (AbstractObjectInstance bubble : bubbles) bubble.update(frame, null);
        }
        RewindRegistry registry = fixture.gameplayMode().getRewindRegistry();
        CompositeSnapshot active = registry.capture();
        List<Object> expected = advanceAndCaptureBubbles(bubbles, 7);
        for (AbstractObjectInstance bubble : bubbles) manager.removeDynamicObject(bubble);
        assertTrue(((List<?>) TestHczMinibossVisualParity.field(parent, "vortexBubbles")).isEmpty(),
                "removal must unlink children before the owner's next update");
        manager.validateRewindReferenceClosure();
        registry.restore(active);
        parent = findHczMinibossParent(manager);
        List<AbstractObjectInstance> restored = liveBubbles(manager);
        assertEquals(30, restored.size());
        for (AbstractObjectInstance bubble : restored) {
            assertSame(parent, TestHczMinibossVisualParity.field(bubble, "owner"));
        }
        assertEquals(expected, advanceAndCaptureBubbles(restored, 7),
                "recreation must retain each bubble's centre, chosen frame, depth and fractional motion");
        assertTrue(restored.stream().noneMatch(bubbles::contains));

        Object state = TestHczMinibossVisualParity.field(parent, "state");
        TestHczMinibossVisualParity.set(state, "defeated", true);
        TestHczMinibossVisualParity.set(state, "hitCount", 0);
        invokePrivateNoArg(parent, "onDefeatStarted");
        invokePrivateNoArg(parent, "beginDefeatWait");
        var explosion = manager.activeObjectsOfType(HczMinibossInstance.DefeatExplosion.class).getFirst();
        explosion.update(0, null);
        int explosionSlot = explosion.getSlotIndex();
        int explosionRemaining = explosion.remaining;
        int explosionWait = explosion.waitCounter;
        CompositeSnapshot killed = registry.capture();
        for (int cycle = 0; cycle < 2; cycle++) {
            if (cycle != 0) {
                for (AbstractObjectInstance bubble : restored) manager.removeDynamicObject(bubble);
                manager.removeDynamicObject(explosion);
                assertTrue(manager.activeObjectsOfType(HczMinibossInstance.DefeatExplosion.class).isEmpty());
                registry.restore(killed);
                parent = findHczMinibossParent(manager);
                restored = liveBubbles(manager);
            }
            assertEquals(30, restored.size());
            var explosions = manager.activeObjectsOfType(HczMinibossInstance.DefeatExplosion.class);
            assertEquals(1, explosions.size(), "the independent explosion SST survives rewind");
            var liveExplosion = explosions.getFirst();
            if (cycle != 0) {
                assertNotSame(explosion, liveExplosion);
                assertEquals(explosionSlot, liveExplosion.getSlotIndex());
                assertEquals(explosionRemaining, liveExplosion.remaining);
                assertEquals(explosionWait, liveExplosion.waitCounter);
            }
            List<?> owned = (List<?>) TestHczMinibossVisualParity.field(parent, "vortexBubbles");
            assertEquals(30, owned.size());
            assertTrue(owned.containsAll(restored), "parent must link live recreated children, cycle " + cycle);
            for (int frame = 0; frame < 63; frame++) invokePrivateNoArg(parent, "updateDefeated");
            assertEquals(30, liveBubbles(manager).size(), "water child bit 4 is not published by the killing hit");
            invokePrivateNoArg(parent, "updateDefeated");
            assertEquals(0, liveBubbles(manager).size(), "loc_6A636 -> Child_Draw_Sprite2 deletes the whole live batch");
            assertTrue(restored.stream().allMatch(AbstractObjectInstance::isDestroyed));
            assertFalse(liveExplosion.isDestroyed(), "EndSign transfer leaves its sibling alive");
        }
    }

    private static List<AbstractObjectInstance> liveBubbles(ObjectManager manager) {
        return manager.getActiveObjects().stream()
                .filter(object -> object.getClass().getSimpleName().equals("VortexBubbleChild"))
                .filter(object -> !object.isDestroyed())
                .map(AbstractObjectInstance.class::cast)
                .sorted(Comparator.comparingInt(AbstractObjectInstance::getSlotIndex)).toList();
    }

    private static List<Object> advanceAndCaptureBubbles(List<AbstractObjectInstance> bubbles, int frames)
            throws Exception {
        for (int frame = 0; frame < frames; frame++) {
            for (AbstractObjectInstance bubble : bubbles) bubble.update(frame, null);
        }
        List<Object> states = new ArrayList<>();
        for (AbstractObjectInstance bubble : bubbles) {
            List<Object> observation = new ArrayList<>();
            observation.add(bubble.getSpawn().x());
            observation.add(bubble.getSpawn().y());
            for (String name : List.of("xSub", "ySub", "xVel", "vortexX", "vortexY",
                    "frame", "baseFrame", "priority", "phase", "timer", "vortexEnded")) {
                observation.add(TestHczMinibossVisualParity.field(bubble, name));
            }
            states.add(observation);
        }
        return states;
    }

    private static HczMinibossInstance installPlacedHczMinibossParent(ObjectManager objectManager) throws Exception {
        ObjectSpawn spawn = new ObjectSpawn(
                0x3600, 0x0500, Sonic3kObjectIds.HCZ_MINIBOSS, 0, 0, false, 0, 0x99);
        ObjectServices services = objectServices(objectManager);
        int slot = objectManager.allocateDynamicSlot();
        assertTrue(slot >= 0, "precondition: object manager must allocate a slot for the placed parent");

        HczMinibossInstance parent = ObjectConstructionContext.with(
                services, slot, () -> new HczMinibossInstance(spawn));
        parent.setServices(services);

        Method register = ObjectManager.class.getDeclaredMethod(
                "registerActiveObject", ObjectSpawn.class, ObjectInstance.class);
        register.setAccessible(true);
        register.invoke(objectManager, spawn, parent);
        setBooleanField(objectManager, "activeObjectsCacheDirty", true);
        return parent;
    }

    private static HczMinibossInstance findHczMinibossParent(ObjectManager objectManager) {
        return objectManager.getActiveObjects().stream()
                .filter(HczMinibossInstance.class::isInstance)
                .map(HczMinibossInstance.class::cast)
                .findFirst()
                .orElse(null);
    }

    private static List<AbstractObjectInstance> liveRocketChildren(ObjectManager objectManager) throws Exception {
        Class<?> type = Class.forName(ROCKET_TOUCH_CLASS);
        List<AbstractObjectInstance> children = new ArrayList<>();
        for (ObjectInstance object : objectManager.getActiveObjects()) {
            if (object.getClass() == type && object instanceof AbstractObjectInstance aoi && !object.isDestroyed()) {
                children.add(aoi);
            }
        }
        children.sort(Comparator.comparingInt(child -> intField(child, "rocketIndex")));
        return children;
    }

    private static void assertParentSlots(
            HczMinibossInstance parent,
            List<AbstractObjectInstance> expectedChildren) throws Exception {
        Field field = HczMinibossInstance.class.getDeclaredField("rocketTouchChildren");
        field.setAccessible(true);
        Object array = field.get(parent);
        assertNotNull(array, "parent rocketTouchChildren array must be initialized");
        assertEquals(4, Array.getLength(array),
                "parent rocketTouchChildren array must have one slot per rocket");
        for (int i = 0; i < expectedChildren.size(); i++) {
            assertSame(expectedChildren.get(i), Array.get(array, i),
                    "parent rocketTouchChildren[" + i + "] must relink to the live restored child");
        }
    }

    private static void invokePrivateNoArg(Object target, String methodName) throws Exception {
        Method method = target.getClass().getDeclaredMethod(methodName);
        method.setAccessible(true);
        method.invoke(target);
    }

    private static ObjectServices objectServices(ObjectManager objectManager) throws Exception {
        Field field = ObjectManager.class.getDeclaredField("objectServices");
        field.setAccessible(true);
        return (ObjectServices) field.get(objectManager);
    }

    private static void setBooleanField(Object target, String fieldName, boolean value) throws Exception {
        Field field = target.getClass().getDeclaredField(fieldName);
        field.setAccessible(true);
        field.setBoolean(target, value);
    }

    private static int intField(Object target, String fieldName) {
        try {
            Field field = target.getClass().getDeclaredField(fieldName);
            field.setAccessible(true);
            return field.getInt(target);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError("Unable to read " + fieldName + " from " + target.getClass(), e);
        }
    }

}
