package com.openggf.game.sonic2.objects;

import com.openggf.camera.Camera;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.game.GameStateManager;
import com.openggf.game.sonic2.Sonic2ObjectArtProvider;
import com.openggf.game.sonic2.constants.Sonic2ObjectIds;
import com.openggf.game.sonic2.objects.badniks.BadnikProjectileInstance;
import com.openggf.game.sonic2.objects.badniks.BalkiryBadnikInstance;
import com.openggf.game.sonic2.objects.badniks.BalkiryJetObjectInstance;
import com.openggf.game.sonic2.objects.badniks.NebulaBadnikInstance;
import com.openggf.game.sonic2.objects.badniks.TurtloidBadnikInstance;
import com.openggf.game.sonic2.objects.badniks.TurtloidRiderInstance;
import com.openggf.level.ParallaxManager;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.AnimalObjectInstance;
import com.openggf.level.objects.ExplosionObjectInstance;
import com.openggf.level.objects.NativeSstSlotAccess;
import com.openggf.level.objects.ObjectManager;
import com.openggf.level.objects.ObjectPlayerQuery;
import com.openggf.level.objects.ObjectRenderManager;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.StubObjectServices;
import com.openggf.tests.TestablePlayableSprite;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TestSkyChaseSlotOrder {
    private final GameStateManager state = new GameStateManager();
    private final Camera camera = new Camera(SonicConfigurationService.createStandalone());
    private final ParallaxManager parallax = new ParallaxManager();
    private final ObjectRenderManager render = new ObjectRenderManager(new Sonic2ObjectArtProvider());
    private TestablePlayableSprite currentPlayer;
    private final ObjectManager objects = new ObjectManager(List.of(), new Sonic2ObjectRegistry(), 0,
            null, null, null, camera, new StubObjectServices() {
                @Override public Camera camera() { return camera; }
                @Override public GameStateManager gameState() { return state; }
                @Override public ObjectRenderManager renderManager() { return render; }
                @Override public ObjectManager objectManager() { return objects; }
                @Override public ParallaxManager parallaxManager() { return parallax; }
            }.withPlayerQuery(new ObjectPlayerQuery(() -> currentPlayer, List::of)));

    @AfterEach
    void resetBounds() {
        AbstractObjectInstance.resetCameraBoundsForTests();
    }

    @Test
    void adjacentParentsTakeTheirSlotsBeforeTheirJetsAndKeepThemOffTheRightEdge() {
        start(0);
        placeBalkiry(21, 0x200);
        placeBalkiry(22, 0x260);
        assertEquals(2, objects.getActiveObjects().size(), "placement has not dispatched ObjAC_Init");
        step(1);
        assertJet(23, 0x200);
        assertJet(24, 0x260);
        assertNull(NativeSstSlotAccess.currentOwner(objects, 16), "no allocation below the parent");

        // The second parent now passes the first parent's original X. A rebuild
        // must still keep each travelling jet attached to the correct parent.
        for (int frame = 2; frame <= 33; frame++) {
            step(frame);
        }
        var rewind = objects.rewindSnapshottable();
        var snapshot = rewind.capture();
        camera.setX((short) 0x380);
        step(34);
        assertEquals(0, objects.getActiveObjects().size());
        camera.setX((short) 0);
        rewind.restore(snapshot);
        step(34);
        assertJet(23, 0x200 - 33 * 3);
        assertJet(24, 0x260 - 33 * 3);
        assertEquals(4, objects.getActiveObjects().size());
    }

    @Test
    void noLaterSlotLeavesTheParentFlyingWithoutAJet() {
        start(0);
        placeBalkiry(127, 0x100);
        step(1);
        step(2);
        assertEquals(1, objects.getActiveObjects().size());
        assertEquals(0x100 - 3, NativeSstSlotAccess.currentOwner(objects, 127).getX());
    }

    @Test
    void jetStaysWithTheParentUntilItMovesBehindTheCoarseCameraBoundary() {
        start(0x280);
        placeBalkiry(16, 0x204);
        step(1);
        step(2);
        assertJet(17, 0x201);
        step(3);
        assertNull(NativeSstSlotAccess.currentOwner(objects, 16));
        assertNull(NativeSstSlotAccess.currentOwner(objects, 17));
    }

    @Test
    void nebulaBombInitializesAfterItsParentInTheSamePass() {
        start(0);
        var bomb = dropBomb(0x40);
        assertEquals(0x98, bomb.getLiveObjectId());
        assertEquals(0x14, bomb.getSpawn().subtype());
        assertEquals(0x8B, bomb.getCollisionFlags());
        assertEquals(0x9F, bomb.getX());
        assertEquals(0x3F + 0x18, bomb.getY());
    }

    @Test
    void offscreenBombUsesTheLoadedRenderBitUntilItsFirstDisplayPass() {
        start(0);
        var bomb = dropBomb(0x500);
        assertTrue(bomb.isWithinSolidContactBounds(), "Obj98_Init seeds the bit without displaying");
        var rewind = objects.rewindSnapshottable();
        var snapshot = rewind.capture();
        step(4);
        assertFalse(bomb.isDestroyed());
        assertFalse(bomb.isWithinSolidContactBounds(), "the first display pass clears the bit");
        step(5);
        assertNull(NativeSstSlotAccess.currentOwner(objects, 22));

        rewind.restore(snapshot);
        objects.refreshPostCameraRenderState();
        camera.setY((short) 0x500);
        camera.captureRenderCopy();
        step(4);
        step(5);
        var visible = assertInstanceOf(BadnikProjectileInstance.class, NativeSstSlotAccess.currentOwner(objects, 22));
        assertTrue(visible.isWithinSolidContactBounds(), "a bomb entering view on its first display stays live");
    }

    @Test
    void turtloidShotUsesFirstFreeSlotAndWaitsForThatSlotsPass() {
        start(0);
        placeTurtloid(0xA0);
        var player = playerBelow();
        for (int frame = 1; frame <= 7; frame++) {
            step(frame, player);
        }
        var shot = assertInstanceOf(BadnikProjectileInstance.class, NativeSstSlotAccess.currentOwner(objects, 16));
        assertEquals(0x98, shot.getLiveObjectId());
        assertEquals(0x1C, shot.getSpawn().subtype());
        assertEquals(0, shot.getCollisionFlags());
        camera.setY((short) 0x500);
        camera.captureRenderCopy();
        step(8, player);
        assertEquals(0x98, shot.getCollisionFlags());
        assertTrue(shot.isWithinSolidContactBounds(), "Obj98_Init retains its loaded bit outside the view");
        assertEquals(0xA0 - 0x14, shot.getX());
        assertEquals(0x40 + 0xA, shot.getY());
        step(9, player);
        assertEquals(0xA0 - 0x14 - 1, shot.getX());
        assertFalse(shot.isWithinSolidContactBounds());
        step(10, player);
        assertNull(NativeSstSlotAccess.currentOwner(objects, 16));
    }

    @Test
    void offsetRiderCannotOutliveTurtloidAtTheCoarseLeftEdge() {
        start(0x280);
        placeTurtloid(0x200);
        step(1);
        assertEquals(0x204, NativeSstSlotAccess.currentOwner(objects, 22).getX());
        step(2);
        assertNull(NativeSstSlotAccess.currentOwner(objects, 21));
        assertNull(NativeSstSlotAccess.currentOwner(objects, 22));
        assertNull(NativeSstSlotAccess.currentOwner(objects, 23));
    }

    @Test
    void riderBecomesExplosionAndTheLowerAnimalSlotAllocatesPointsOnItsOwnPass() {
        start(0);
        placeTurtloid(0xA0);
        step(1);
        step(2);
        var player = playerBelow();
        var rider = assertInstanceOf(TurtloidRiderInstance.class, NativeSstSlotAccess.currentOwner(objects, 22));
        rider.onPlayerAttack(player, null);
        rider.onPlayerAttack(player, null);
        assertEquals(100, state.getScore());
        assertInstanceOf(ExplosionObjectInstance.class, NativeSstSlotAccess.currentOwner(objects, 22));
        assertNull(NativeSstSlotAccess.currentOwner(objects, 16));
        step(3);
        assertInstanceOf(AnimalObjectInstance.class, NativeSstSlotAccess.currentOwner(objects, 16));
        assertNull(NativeSstSlotAccess.currentOwner(objects, 17));
        step(4);
        assertInstanceOf(PointsObjectInstance.class, NativeSstSlotAccess.currentOwner(objects, 17));
        assertInstanceOf(TurtloidBadnikInstance.class, NativeSstSlotAccess.currentOwner(objects, 21));
    }

    private TestablePlayableSprite playerBelow() {
        var player = new TestablePlayableSprite("sonic", (short) 0, (short) 0);
        player.setCentreX((short) 0xA0);
        player.setCentreY((short) 0xC0);
        return player;
    }

    private BadnikProjectileInstance dropBomb(int y) {
        objects.createDynamicObjectAtSlot(() -> new NebulaBadnikInstance(
                new ObjectSpawn(0xA0, y, Sonic2ObjectIds.NEBULA, 0x12, 0, false, y)), 21);
        var player = playerBelow();
        for (int frame = 1; frame <= 3; frame++) {
            step(frame, player);
        }
        return assertInstanceOf(BadnikProjectileInstance.class, NativeSstSlotAccess.currentOwner(objects, 22));
    }

    @Test
    void jetsLoadThenHoldTheFirstMappingForTwoPasses() throws Exception {
        start(0);
        placeBalkiry(16, 0x100);
        placeTurtloid(0xA0);
        for (int pass = 1; pass <= 5; pass++) {
            step(pass);
            if (pass == 1) {
                for (int slot : List.of(17, 23)) {
                    var jet = NativeSstSlotAccess.currentOwner(objects, slot);
                    var loaded = jet.captureRewindState();
                    jet.update(2, null);
                    assertExhaustFrame(slot, slot == 17 ? 8 : 6);
                    jet.restoreRewindState(loaded);
                }
            }
            assertExhaustFrame(17, pass == 1 ? -1 : pass < 4 ? 8 : 9);
            assertExhaustFrame(23, pass == 1 ? -1 : pass < 4 ? 6 : 7);
        }
    }

    private void assertExhaustFrame(int slot, int expected) throws Exception {
        var jet = NativeSstSlotAccess.currentOwner(objects, slot);
        var frame = jet.getClass().getDeclaredField("animFrame");
        frame.setAccessible(true);
        assertEquals(expected, frame.getInt(jet));
    }

    private void start(int x) {
        camera.resetState();
        camera.setX((short) x);
        objects.reset(x);
    }

    private void placeTurtloid(int x) {
        objects.createDynamicObjectAtSlot(() -> new TurtloidBadnikInstance(
                new ObjectSpawn(x, 0x40, Sonic2ObjectIds.TURTLOID, 0x16, 0, false, 0x40)), 21);
    }

    private void placeBalkiry(int slot, int x) {
        objects.createDynamicObjectAtSlot(() -> new BalkiryBadnikInstance(
                new ObjectSpawn(x, 0x40, Sonic2ObjectIds.BALKIRY, 0x40, 0, false, 0x40)), slot);
    }

    private void step(int frame) {
        step(frame, null);
    }

    private void step(int frame, TestablePlayableSprite player) {
        currentPlayer = player;
        objects.update(camera.getX(), player, List.of(), frame, false);
        objects.refreshPostCameraRenderState();
    }

    private void assertJet(int slot, int x) {
        var jet = assertInstanceOf(BalkiryJetObjectInstance.class, NativeSstSlotAccess.currentOwner(objects, slot));
        assertEquals(x, jet.getX());
    }
}
