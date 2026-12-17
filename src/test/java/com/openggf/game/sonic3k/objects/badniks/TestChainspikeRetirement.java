package com.openggf.game.sonic3k.objects.badniks;

import com.openggf.camera.Camera;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.data.RomByteReader;
import com.openggf.debug.DebugOverlayManager;
import com.openggf.game.rules.GameRules;
import com.openggf.game.GameStateManager;
import com.openggf.game.ShieldType;
import com.openggf.game.sonic3k.Sonic3kGameModule;
import com.openggf.game.sonic3k.Sonic3kObjectArtKeys;
import com.openggf.game.sonic3k.constants.Sonic3kAnimationIds;
import com.openggf.game.sonic3k.constants.Sonic3kObjectIds;
import com.openggf.game.sonic3k.objects.Sonic3kObjectRegistry;
import com.openggf.game.sonic3k.objects.badniks.ChainspikeBadnikInstance.ChainspikeChild;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ExplosionObjectInstance;
import com.openggf.level.objects.ObjectManager;
import com.openggf.level.objects.ObjectManagerInternalAccess;
import com.openggf.level.objects.ObjectRenderManager;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.TestObjectServices;
import com.openggf.level.objects.TouchResponseTable;
import com.openggf.level.render.PatternSpriteRenderer;
import com.openggf.tests.TestablePlayableSprite;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.Mockito;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Obj_Chainspike (sonic3k.asm:199239-199245) ends in Sprite_CheckDeleteTouch
 * (sonic3k.asm:179103-179110). A post-move chunk miss takes loc_85088
 * (sonic3k.asm:179039-179048), setting status bit 7 and installing Delete_Current_Sprite
 * for the next dispatch. The four later child slots see bit 7 in Child_DrawTouch_Sprite or
 * Child_AddToTouchList (:178144-178163) and take Go_Delete_Sprite (:179227-179230), so all
 * five slots stay occupied for one frame, without touch, and free together.
 */
class TestChainspikeRetirement {
    private static final int CAMERA_X = 0x200;
    /** {@code (CAMERA_X - $80) & $FF80}: Camera_X_pos_coarse_back. */
    private static final int COARSE_BACK = 0x180;

    @Test
    void chargingBodyAndLaterChildrenHoldTheirSlotsForOneDispatchAcrossTheChunkEdge() {
        var camera = new Camera(SonicConfigurationService.createStandalone());
        camera.setX((short) CAMERA_X);
        camera.setY((short) 0x80);
        var manager = createManager(camera);
        // Unflipped: the launch is towards -X, so the charge carries the body over $180.
        var spawn = new ObjectSpawn(0x1F0, 0x100, Sonic3kObjectIds.BATBOT, 0, 0, false, 0);
        var body = manager.createDynamicObject(() -> new ChainspikeBadnikInstance(spawn));
        try {
            int frame = activateFamily(manager, CAMERA_X);
            var children = manager.activeObjectsOfType(ChainspikeChild.class);
            assertEquals(4, children.size());
            for (var child : children) {
                assertTrue(child.getSlotIndex() > body.getSlotIndex(), "CreateChild1_Normal slot order");
            }
            var family = manager.occupiedDynamicSlotIds();
            assertEquals(5, family.size());

            // Approach the edge inside the window.
            do {
                manager.update(CAMERA_X, null, List.of(), frame++, false);
                assertTrue(frame < 512, "the charge must reach $180");
                assertEquals("CHARGING", body.routineForTest());
                assertEquals(family, manager.occupiedDynamicSlotIds(), "inside the window at X " + body.getX());
                assertNotEquals(0, body.getCollisionFlags());
            } while (body.getX() >= COARSE_BACK + 0x10);

            // An undrawn placeholder outside the window still takes loc_85AF0's immediate delete.
            var waiting = manager.createDynamicObject(() -> new ChainspikeBadnikInstance(
                    new ObjectSpawn(0x40, 0x100, Sonic3kObjectIds.BATBOT, 0, 0, false, 0)));
            assertFalse(family.containsKey(waiting.getSlotIndex()));

            // Step until the post-move X leaves the chunk. The pre-move X decides nothing.
            int before;
            do {
                assertTrue(frame < 512, "the charge must cross $180");
                before = body.getX();
                assertTrue(before >= COARSE_BACK, "retired late at X " + before);
                manager.update(CAMERA_X, null, List.of(), frame++, false);
            } while (body.routineForTest().equals("CHARGING"));
            assertEquals("DELETE", body.routineForTest());
            assertTrue(body.getX() < COARSE_BACK, "crossed from " + before + " to " + body.getX());
            assertFalse(manager.getActiveObjects().contains(waiting));
            assertRetiring(manager, family, body, children);

            var rewind = manager.rewindSnapshottable();
            var retiring = rewind.capture();
            manager.update(CAMERA_X, null, List.of(), frame, false);
            assertTrue(manager.getActiveObjects().isEmpty());
            assertTrue(manager.occupiedDynamicSlotIds().isEmpty());

            manager.setRewindInPlaceRestoreEnabledForTest(false);
            rewind.restore(retiring);
            var restoredBody = manager.activeObjectsOfType(ChainspikeBadnikInstance.class).getFirst();
            assertNotSame(body, restoredBody, "forced recreation");
            assertRetiring(manager, family, restoredBody,
                    manager.activeObjectsOfType(ChainspikeChild.class));

            // Back inside the window: the installed Delete_Current_Sprite still runs.
            camera.setX((short) 0x100);
            manager.update(0x100, null, List.of(), frame, false);
            assertTrue(manager.getActiveObjects().isEmpty());
            assertTrue(manager.occupiedDynamicSlotIds().isEmpty());
        } finally {
            AbstractObjectInstance.resetCameraBoundsForTests();
        }
    }

    private static void assertRetiring(ObjectManager manager, java.util.Map<Integer, Integer> family,
            ChainspikeBadnikInstance body, List<ChainspikeChild> children) {
        assertEquals(family, manager.occupiedDynamicSlotIds(), "Delete_Current_Sprite keeps all five slots");
        assertEquals("DELETE", body.routineForTest());
        assertFalse(body.isDestroyed());
        assertFalse(body.publishesTouchResponseListEntryThisFrame());
        assertEquals(0, body.getCollisionFlags());
        assertEquals(4, children.size());
        for (var child : children) {
            assertFalse(child.isDestroyed());
            assertTrue(child.deletionScheduledForTest(), "child " + child.indexForTest());
            assertFalse(child.publishesTouchResponseListEntryThisFrame());
            assertEquals(0, child.getCollisionFlags());
        }
    }

    private static ObjectManager createManager(Camera camera) {
        var services = new TestObjectServices().withCamera(camera).withGameModule(new Sonic3kGameModule());
        var manager = new ObjectManager(List.of(), new Sonic3kObjectRegistry(),
                0, null, null, null, camera, services);
        services.withDirectObjectManager(manager);
        manager.reset(0);
        return manager;
    }

    @Test
    void onlyActiveDeathEggGuardsEnterTheCollisionList() {
        var camera = new Camera(SonicConfigurationService.createStandalone());
        camera.setX((short) CAMERA_X);
        camera.setY((short) 0x80);
        var manager = createTouchManager(camera, null);
        var body = manager.createDynamicObject(() -> new ChainspikeBadnikInstance(
                new ObjectSpawn(0x260, 0x100, Sonic3kObjectIds.BATBOT, 0, 0, false, 0)));
        var guard = manager.createDynamicObject(() -> new SpikebonkerBadnikInstance(
                new ObjectSpawn(0x2C0, 0x100, Sonic3kObjectIds.SPARKLE, 0x20, 0, false, 0)));
        try {
            // Obj_WaitOffscreen (sonic3k.asm:180362-180394) neither lists
            // the placeholder nor executes the body on the wake-up turn.
            for (int pass = 0; pass < 2; pass++) {
                manager.update(CAMERA_X, null, List.of(), pass, false);
                manager.refreshPostCameraRenderState();
                assertTrue(ObjectManagerInternalAccess.currentCollisionResponseEntrySlots(manager).isEmpty(),
                        "waiting guard entered the list on pass " + pass);
            }
            manager.update(CAMERA_X, null, List.of(), 2, false);
            var active = ObjectManagerInternalAccess.currentCollisionResponseEntrySlots(manager);
            assertTrue(active.contains(body.getSlotIndex()));
            assertTrue(active.contains(guard.getSlotIndex()));
            assertEquals(7, active.size(), "two bodies, four Chainspike children and the mace head");

            camera.setX((short) 0x480);
            manager.update(0x480, null, List.of(), 3, false);
            assertTrue(ObjectManagerInternalAccess.currentCollisionResponseEntrySlots(manager).isEmpty());
            assertFalse(body.isDestroyed());
            assertFalse(guard.isDestroyed());
        } finally {
            AbstractObjectInstance.resetCameraBoundsForTests();
        }
    }

    private enum Defeat { PLAYER_CONTACT, LATE_SCREEN_ATTACK }

    @ParameterizedTest
    @EnumSource(Defeat.class)
    void defeatRetainsContactUntilEachChildRunsThenReleasesItsSlotOnePassLater(Defeat defeat) {
        var camera = new Camera(SonicConfigurationService.createStandalone());
        camera.setX((short) CAMERA_X);
        camera.setY((short) 0x80);
        var renderer = Mockito.mock(PatternSpriteRenderer.class);
        Mockito.when(renderer.isReady()).thenReturn(true);
        var renderManager = Mockito.mock(ObjectRenderManager.class);
        Mockito.when(renderManager.getRenderer(Sonic3kObjectArtKeys.CHAINSPIKE)).thenReturn(renderer);
        var manager = createTouchManager(camera, renderManager);
        var spawn = new ObjectSpawn(0x280, 0x100, Sonic3kObjectIds.BATBOT, 0, 0, false, 0);
        var body = manager.createDynamicObject(() -> new ChainspikeBadnikInstance(spawn));
        try {
            int frame = activateFamily(manager, CAMERA_X);
            int bodySlot = body.getSlotIndex();
            var original = manager.activeObjectsOfType(ChainspikeChild.class);
            var slots = sortedSlots(original);
            assertEquals(4, original.size());
            for (var child : original) child.appendRenderCommands(new ArrayList<>());
            Mockito.verify(renderer, Mockito.times(2))
                    .drawFrameIndex(Mockito.anyInt(), Mockito.anyInt(), Mockito.anyInt(),
                            Mockito.anyBoolean(), Mockito.anyBoolean());

            var attacker = attackingPlayer(body.getX(), body.getY());
            if (defeat == Defeat.PLAYER_CONTACT) {
                manager.snapshotTouchResponseState(true);
                manager.runTouchResponsesForPlayer(attacker, frame, true);
            } else {
                // A powered attack can kill the body after its children's slots have run.
                body.onPoweredScreenAttack(attacker);
                manager.snapshotTouchResponseState(true);
            }
            assertTrue(body.isDestroyed());
            assertExplosionAtSlot(manager, bodySlot);
            var rewind = manager.rewindSnapshottable();
            manager.setRewindInPlaceRestoreEnabledForTest(false);
            var beforeChildPass = rewind.capture();

            // Exercise the original and restored contact list, with the parent
            // gone but the children still awaiting their first turn after defeat.
            for (int pass = 0; pass < 2; pass++) {
                if (pass == 1) {
                    rewind.restore(beforeChildPass);
                    manager.snapshotTouchResponseState(true);
                }
                var live = manager.activeObjectsOfType(ChainspikeChild.class);
                assertEquals(slots, sortedSlots(live));
                for (var child : live) {
                    if (pass == 1) assertNotSame(childByIndex(original, child.indexForTest()), child);
                    assertTrue(child.publishesTouchResponseListEntryThisFrame());
                    assertNotEquals(0, child.getCollisionFlags());
                }
                var hurtBox = childByIndex(live, 2);
                var bystander = shieldedPlayer(hurtBox.getX(), hurtBox.getY());
                manager.runTouchResponsesForPlayer(bystander, frame, true);
                assertTrue(bystander.isHurt(), "the carried touch entry still hurts");
                assertFalse(bystander.hasShield());

                manager.update(CAMERA_X, attacker, List.of(), frame, false);
                assertExplosionAtSlot(manager, bodySlot);
                assertTrue(manager.activeObjectsOfType(ChainspikeBadnikInstance.class).isEmpty());
                var pending = rewind.capture();
                var retiring = manager.activeObjectsOfType(ChainspikeChild.class);
                for (int replay = 0; replay < 2; replay++) {
                    if (replay == 1) rewind.restore(pending);
                    assertExplosionAtSlot(manager, bodySlot);
                    var children = manager.activeObjectsOfType(ChainspikeChild.class);
                    assertEquals(slots, sortedSlots(children));
                    if (replay == 1) {
                        for (var child : children) {
                            assertNotSame(childByIndex(retiring, child.indexForTest()), child);
                        }
                    }
                    assertChildrenPendingWithoutDrawOrTouch(children, renderer);
                    manager.snapshotTouchResponseState(true);
                    var probe = shieldedPlayer(hurtBox.getX(), hurtBox.getY());
                    manager.runTouchResponsesForPlayer(probe, frame + 1, true);
                    assertFalse(probe.isHurt());
                    assertTrue(probe.hasShield());

                    manager.update(CAMERA_X, attacker, List.of(), frame + 1, false);
                    assertTrue(manager.activeObjectsOfType(ChainspikeChild.class).isEmpty(),
                            "restoring a pending child must not give it another turn");
                    assertExplosionAtSlot(manager, bodySlot);
                }
            }
        } finally {
            AbstractObjectInstance.resetCameraBoundsForTests();
        }
    }

    private static ObjectManager createTouchManager(Camera camera, ObjectRenderManager renderManager) {
        byte[] touchSizes = new byte[0x40];
        // Touch_Sizes (sonic3k.asm:20749-20776): $18 = (4,4) children, $1A = ($C,$C) body.
        touchSizes[0x18 * 2] = 4;
        touchSizes[0x18 * 2 + 1] = 4;
        touchSizes[0x1A * 2] = 0x0C;
        touchSizes[0x1A * 2 + 1] = 0x0C;
        var touchTable = new TouchResponseTable(RomByteReader.fromBytes(touchSizes), 0, 0x20);
        var services = new TestObjectServices() {
            @Override
            public ObjectRenderManager renderManager() {
                return renderManager;
            }
        }
                .withCamera(camera)
                .withGameState(new GameStateManager())
                .withGameModule(new Sonic3kGameModule())
                .withDebugOverlay(Mockito.mock(DebugOverlayManager.class));
        var manager = new ObjectManager(List.of(), new Sonic3kObjectRegistry(),
                0, null, touchTable, null, camera, services);
        services.withDirectObjectManager(manager);
        manager.reset(0);
        return manager;
    }

    private static int activateFamily(ObjectManager manager, int cameraX) {
        int frame = 0;
        manager.update(cameraX, null, List.of(), frame++, false);
        manager.refreshPostCameraRenderState();
        manager.update(cameraX, null, List.of(), frame++, false);
        manager.update(cameraX, null, List.of(), frame++, false);
        return frame;
    }

    private static TestablePlayableSprite attackingPlayer(int x, int y) {
        var player = new TestablePlayableSprite("sonic", (short) x, (short) y);
        player.setGameRulesForTest(GameRules.SONIC_3K);
        player.setCentreX((short) x);
        player.setCentreY((short) y);
        player.setAir(true);
        player.setRolling(true);
        player.setAnimationId(Sonic3kAnimationIds.ROLL);
        player.setYSpeed((short) 0x200);
        return player;
    }

    private static TestablePlayableSprite shieldedPlayer(int x, int y) {
        var player = new TestablePlayableSprite("tails", (short) x, (short) y);
        player.setGameRulesForTest(GameRules.SONIC_3K);
        player.setCentreX((short) x);
        player.setCentreY((short) y);
        player.setShieldStateForTest(true, ShieldType.BASIC);
        return player;
    }

    private static ChainspikeChild childByIndex(List<ChainspikeChild> children, int index) {
        return children.stream()
                .filter(child -> child.indexForTest() == index)
                .findFirst()
                .orElseThrow();
    }

    private static List<Integer> sortedSlots(List<ChainspikeChild> children) {
        return children.stream().map(ChainspikeChild::getSlotIndex).sorted().toList();
    }

    private static void assertExplosionAtSlot(ObjectManager manager, int expectedSlot) {
        assertTrue(manager.activeObjectsOfType(ExplosionObjectInstance.class).stream()
                        .anyMatch(explosion -> explosion.getSlotIndex() == expectedSlot),
                "Obj_Explosion must inherit body slot " + expectedSlot);
    }

    private static void assertChildrenPendingWithoutDrawOrTouch(
            List<ChainspikeChild> children, PatternSpriteRenderer renderer) {
        Mockito.clearInvocations(renderer);
        for (var child : children) {
            assertFalse(child.isDestroyed(), "child " + child.indexForTest());
            assertTrue(child.deletionScheduledForTest(), "child " + child.indexForTest());
            assertFalse(child.publishesTouchResponseListEntryThisFrame(), "child " + child.indexForTest());
            assertEquals(0, child.getCollisionFlags(), "child " + child.indexForTest());
            child.appendRenderCommands(new ArrayList<>());
        }
        Mockito.verifyNoInteractions(renderer);
    }
}
