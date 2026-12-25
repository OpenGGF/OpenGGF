package com.openggf.game.sonic3k.objects;

import com.openggf.camera.Camera;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.game.GameModuleRegistry;
import com.openggf.game.GameStateManager;
import com.openggf.game.PlayableEntity;
import com.openggf.game.rewind.CompositeSnapshot;
import com.openggf.game.rewind.RewindRegistry;
import com.openggf.game.session.SessionManager;
import com.openggf.game.solid.DefaultSolidExecutionRegistry;
import com.openggf.game.sonic3k.Sonic3kGameModule;
import com.openggf.game.sonic3k.constants.Sonic3kAnimationIds;
import com.openggf.game.sonic3k.constants.Sonic3kObjectIds;
import com.openggf.graphics.GLCommand;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectManager;
import com.openggf.level.objects.ObjectPlayerQuery;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.SolidExecutionMode;
import com.openggf.level.objects.SolidObjectParams;
import com.openggf.level.objects.SolidObjectProvider;
import com.openggf.level.objects.TestObjectServices;
import com.openggf.sprites.managers.SpriteManager;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.sprites.playable.Sonic;
import com.openggf.sprites.playable.Tails;
import com.openggf.tests.TestEnvironment;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Isolated
class TestAizLogBridgeRetirement {
    private static final int BRIDGE_X = 0x140;
    private static final int BRIDGE_Y = 0x100;
    private static final int BRIDGE_TOP_Y = BRIDGE_Y - 8;

    private boolean savedBurnActive;

    @BeforeEach
    void captureStaticFlags() {
        TestEnvironment.resetAll();
        savedBurnActive = AizCollapsingLogBridgeObjectInstance.isDrawBridgeBurnActive();
        AizCollapsingLogBridgeObjectInstance.setDrawBridgeBurnActive(false);
    }

    @AfterEach
    void restoreStaticState() {
        AizCollapsingLogBridgeObjectInstance.setDrawBridgeBurnActive(savedBurnActive);
        AbstractObjectInstance.resetCameraBoundsForTests();
        SessionManager.clear();
        GameModuleRegistry.reset();
    }

    @Test
    void collapseEjectionClearsLiveAndLatchedContactPreservingInteractSlotAndRewindParity() {
        Harness harness = new Harness();
        AizCollapsingLogBridgeObjectInstance bridge = harness.spawnBridge(0x08);
        int bridgeSlot = bridge.getSlotIndex();
        assertTrue(bridgeSlot >= 0);

        // Place Sonic on an earlier-dropping segment and Tails on a later-dropping segment.
        harness.placeFallingOntoSurface(harness.sonic, BRIDGE_X - 0x40, BRIDGE_TOP_Y);
        harness.placeFallingOntoSurface(harness.tails, BRIDGE_X + 0x40, BRIDGE_TOP_Y);

        harness.step(1);
        assertStandingOnBridge(harness, harness.sonic, bridge, bridgeSlot);
        assertStandingOnBridge(harness, harness.tails, bridge, bridgeSlot);

        // Frame 2 arms collapse and runs the final SolidObjectTop checkpoint.
        harness.step(2);
        assertStandingOnBridge(harness, harness.sonic, bridge, bridgeSlot);
        assertStandingOnBridge(harness, harness.tails, bridge, bridgeSlot);

        // Advance until both riders are ejected while the bridge parent is still live.
        int frame = 2;
        while ((!harness.sonic.getAir() || !harness.tails.getAir()) && frame < 120) {
            harness.step(++frame);
        }
        assertFalse(bridge.isDestroyed(), "Both riders drop before STATE_FINAL deletes the parent");
        assertCleanEjection(harness, harness.sonic, bridge, bridgeSlot);
        assertCleanEjection(harness, harness.tails, bridge, bridgeSlot);

        var midCollapseSnapshot = harness.rewind.capture();

        // Advance past STATE_FINAL until the bridge parent is destroyed and unregistered.
        while (!bridge.isDestroyed() && frame < 160) {
            harness.step(++frame);
        }
        assertTrue(bridge.isDestroyed());
        assertFalse(harness.manager.getActiveObjects().contains(bridge));
        assertCleanEjection(harness, harness.sonic, bridge, bridgeSlot);
        assertCleanEjection(harness, harness.tails, bridge, bridgeSlot);

        var postRetirementSnapshot = harness.rewind.capture();

        // Rewind to mid-collapse (bridge still live in bridgeSlot) must not re-attach a dead/ejected contact.
        harness.restoreAndRelink(midCollapseSnapshot);
        assertNull(harness.manager.getRidingObject(harness.sonic));
        assertNull(harness.manager.getRidingObject(harness.tails));
        assertNull(harness.sonic.getLatchedSolidObjectInstance());
        assertNull(harness.tails.getLatchedSolidObjectInstance());
        assertEquals(bridgeSlot, harness.sonic.getInteractSlotIndex());
        assertEquals(bridgeSlot, harness.tails.getInteractSlotIndex());
        assertFalse(harness.sonic.isOnObject());
        assertFalse(harness.tails.isOnObject());
        assertTrue(harness.sonic.getAir());
        assertTrue(harness.tails.getAir());

        // Rewind to post-retirement (bridge destroyed and freed) agrees identically with forward play.
        harness.restoreAndRelink(postRetirementSnapshot);
        assertNull(harness.manager.getRidingObject(harness.sonic));
        assertNull(harness.manager.getRidingObject(harness.tails));
        assertNull(harness.sonic.getLatchedSolidObjectInstance());
        assertNull(harness.tails.getLatchedSolidObjectInstance());
        assertEquals(bridgeSlot, harness.sonic.getInteractSlotIndex());
        assertEquals(bridgeSlot, harness.tails.getInteractSlotIndex());
        assertFalse(harness.sonic.isOnObject());
        assertFalse(harness.tails.isOnObject());
        assertTrue(harness.sonic.getAir());
        assertTrue(harness.tails.getAir());
    }

    @Test
    void ordinaryDismountRetainsInteractSlotAndClearsStaleLatchOnBridgeRetirement() {
        Harness harness = new Harness();
        AizCollapsingLogBridgeObjectInstance bridge = harness.spawnBridge(0x04);
        int bridgeSlot = bridge.getSlotIndex();

        harness.placeFallingOntoSurface(harness.sonic, BRIDGE_X, BRIDGE_TOP_Y);
        harness.step(1);
        assertStandingOnBridge(harness, harness.sonic, bridge, bridgeSlot);

        // Ordinary jump dismount before frame 2's collapse-start SolidObjectTop checkpoint.
        harness.manager.clearRidingObjectForJump(harness.sonic);
        harness.sonic.setOnObject(false);
        harness.sonic.setAir(true);
        harness.sonic.setYSpeed((short) -0x680);
        harness.step(2);

        assertNull(harness.manager.getRidingObject(harness.sonic));
        assertFalse(harness.manager.hasObjectStandingBit(harness.sonic, bridge));
        assertEquals(bridgeSlot, harness.sonic.getInteractSlotIndex());

        int frame = 2;
        while (!bridge.isDestroyed() && frame < 160) {
            harness.step(++frame);
        }
        assertTrue(bridge.isDestroyed());
        assertFalse(harness.manager.getActiveObjects().contains(bridge));
        assertNull(harness.manager.getRidingObject(harness.sonic));
        assertNull(harness.sonic.getLatchedSolidObjectInstance(),
                "Retired bridge must not remain in latchedSolidObjectInstance after ordinary dismount");
        assertEquals(bridgeSlot, harness.sonic.getInteractSlotIndex(),
                "Persistent interact(a1) slot must remain after ordinary dismount and retirement");

        var snapshot = harness.rewind.capture();
        harness.restoreAndRelink(snapshot);
        assertNull(harness.manager.getRidingObject(harness.sonic));
        assertNull(harness.sonic.getLatchedSolidObjectInstance());
        assertEquals(bridgeSlot, harness.sonic.getInteractSlotIndex());
    }

    @Test
    void collapsingBridgeDoesNotDisturbNewerRideOrNewerLatch() {
        Harness harness = new Harness();
        AizCollapsingLogBridgeObjectInstance bridge = harness.spawnBridge(0x08);
        int bridgeSlot = bridge.getSlotIndex();

        int shelfX = BRIDGE_X + 0x90;
        int shelfY = BRIDGE_Y - 0x20;
        ShelfPlatform newerShelf = harness.manager.createDynamicObject(
                () -> new ShelfPlatform(new ObjectSpawn(shelfX, shelfY, 0x77, 0, 0, false, 0)));
        int shelfSlot = newerShelf.getSlotIndex();
        assertTrue(shelfSlot >= 0 && shelfSlot != bridgeSlot);

        // Both Sonic and Tails land on the collapsing bridge.
        harness.placeFallingOntoSurface(harness.sonic, BRIDGE_X + 0x30, BRIDGE_TOP_Y);
        harness.placeFallingOntoSurface(harness.tails, BRIDGE_X - 0x30, BRIDGE_TOP_Y);
        harness.step(1);
        harness.step(2);
        assertStandingOnBridge(harness, harness.sonic, bridge, bridgeSlot);
        assertStandingOnBridge(harness, harness.tails, bridge, bridgeSlot);

        // Sonic transfers onto the newer shelf while the bridge is mid-collapse; Tails stays on the bridge.
        harness.placeFallingOntoSurface(harness.sonic, shelfX, shelfY - 8);
        harness.step(3);
        assertSame(newerShelf, harness.manager.getRidingObject(harness.sonic));
        assertSame(newerShelf, harness.sonic.getLatchedSolidObjectInstance());
        assertEquals(shelfSlot, harness.sonic.getInteractSlotIndex());
        assertTrue(harness.sonic.isOnObject());
        assertFalse(harness.sonic.getAir());

        // Step the bridge all the way through collapse and retirement.
        int frame = 3;
        while (!bridge.isDestroyed() && frame < 160) {
            harness.step(++frame);
        }
        assertTrue(bridge.isDestroyed());

        // Tails was ejected by the collapsing bridge with clean ownership and retained interact slot.
        assertCleanEjection(harness, harness.tails, bridge, bridgeSlot);

        // Sonic's newer ride, latch, interact slot, and grounded status remain completely undisturbed.
        assertTrue(harness.sonic.isOnObject());
        assertFalse(harness.sonic.getAir());
        assertSame(newerShelf, harness.manager.getRidingObject(harness.sonic));
        assertTrue(harness.manager.hasObjectStandingBit(harness.sonic, newerShelf));
        assertSame(newerShelf, harness.sonic.getLatchedSolidObjectInstance());
        assertEquals(shelfSlot, harness.sonic.getInteractSlotIndex());
    }

    @Test
    void offscreenUnloadClearsDeadRideAndLatchWithoutBreakingSidekickOnObjectStatus() {
        Harness harness = new Harness();
        // Fire subtype stays intact until burn is active, isolating Delete_Sprite_If_Not_In_Range.
        AizCollapsingLogBridgeObjectInstance bridge = harness.spawnBridge(0x80);
        int bridgeSlot = bridge.getSlotIndex();

        harness.placeFallingOntoSurface(harness.tails, BRIDGE_X, BRIDGE_TOP_Y);
        harness.step(1);
        assertStandingOnBridge(harness, harness.tails, bridge, bridgeSlot);

        // Move camera past the $280 coarse window so Delete_Sprite_If_Not_In_Range deletes the bridge.
        harness.camera.setX((short) (BRIDGE_X + 0x380));
        harness.step(2);

        assertTrue(bridge.isDestroyed());
        assertFalse(harness.manager.getActiveObjects().contains(bridge));
        assertNull(harness.manager.getRidingObject(harness.tails));
        assertNull(harness.tails.getLatchedSolidObjectInstance());
        assertEquals(bridgeSlot, harness.tails.getInteractSlotIndex(),
                "Persistent interact slot stays populated for SidekickCpuController freed-slot check");
        assertTrue(harness.tails.isOnObject(),
                "ROM Delete_Sprite_If_Not_In_Range leaves Player_2 Status_OnObj intact");
        assertFalse(harness.tails.getAir());

        var snapshot = harness.rewind.capture();
        harness.restoreAndRelink(snapshot);
        assertNull(harness.manager.getRidingObject(harness.tails));
        assertNull(harness.tails.getLatchedSolidObjectInstance());
        assertEquals(bridgeSlot, harness.tails.getInteractSlotIndex());
        assertTrue(harness.tails.isOnObject());
        assertFalse(harness.tails.getAir());
    }

    private static void assertStandingOnBridge(
            Harness harness, AbstractPlayableSprite player,
            AizCollapsingLogBridgeObjectInstance bridge, int bridgeSlot) {
        assertTrue(player.isOnObject());
        assertFalse(player.getAir());
        assertSame(bridge, harness.manager.getRidingObject(player));
        assertTrue(harness.manager.hasObjectStandingBit(player, bridge));
        assertSame(bridge, player.getLatchedSolidObjectInstance());
        assertEquals(bridgeSlot, player.getInteractSlotIndex());
    }

    private static void assertCleanEjection(
            Harness harness, AbstractPlayableSprite player,
            AizCollapsingLogBridgeObjectInstance bridge, int bridgeSlot) {
        assertFalse(player.isOnObject());
        assertFalse(player.getPushing());
        assertTrue(player.getAir());
        assertEquals(Sonic3kAnimationIds.RUN.id(),
                player.getAnimationManager().captureRewindState().lastAnimationId());
        assertNull(harness.manager.getRidingObject(player));
        assertFalse(harness.manager.hasObjectStandingBit(player, bridge));
        assertNull(player.getLatchedSolidObjectInstance());
        assertEquals(0, player.getLatchedSolidObjectId());
        assertEquals(bridgeSlot, player.getInteractSlotIndex());
    }

    private static final class Harness {
        final Camera camera = new Camera(SonicConfigurationService.createStandalone());
        final SpriteManager sprites = new SpriteManager();
        final Sonic sonic = new Sonic("sonic", (short) 0x40, (short) 0x40);
        final Tails tails = new Tails("tails", (short) 0x40, (short) 0x40);
        final ObjectManager manager;
        final RewindRegistry rewind = new RewindRegistry();

        Harness() {
            camera.setX((short) 0x80);
            camera.setY((short) 0x80);
            tails.setCpuControlled(true);
            sprites.addSprite(sonic);
            sprites.addSprite(tails);
            camera.setFocusedSprite(sonic);

            ObjectPlayerQuery playerQuery = ObjectPlayerQuery.from(sprites, sonic);
            TestObjectServices services = new TestObjectServices() {
                @Override
                public ObjectPlayerQuery playerQuery() {
                    return playerQuery;
                }
            }.withCamera(camera)
                    .withGameState(new GameStateManager())
                    .withGameModule(new Sonic3kGameModule())
                    .withSolidExecutionRegistry(new DefaultSolidExecutionRegistry());

            manager = new ObjectManager(List.of(), new Sonic3kObjectRegistry(),
                    0, null, null, null, camera, services);
            services.withDirectObjectManager(manager);
            manager.reset(camera.getX());

            rewind.register(manager.rewindSnapshottable());
            rewind.register(sprites.rewindSnapshottable());
        }

        AizCollapsingLogBridgeObjectInstance spawnBridge(int subtype) {
            ObjectSpawn spawn = new ObjectSpawn(
                    BRIDGE_X, BRIDGE_Y, Sonic3kObjectIds.AIZ_COLLAPSING_LOG_BRIDGE,
                    subtype, 0, false, 0);
            return manager.createDynamicObject(() -> new AizCollapsingLogBridgeObjectInstance(spawn));
        }

        void placeFallingOntoSurface(AbstractPlayableSprite player, int centreX, int surfaceTopY) {
            int centreY = surfaceTopY + 2 - player.getYRadius();
            player.setX((short) (centreX - player.getWidth() / 2));
            player.setY((short) (centreY - player.getHeight() / 2));
            player.setAir(true);
            player.setOnObject(false);
            player.setYSpeed((short) 0x100);
        }

        void step(int frame) {
            manager.update(camera.getX(), sonic, List.of(tails), frame, false);
            manager.refreshPostCameraRenderState();
        }

        void restoreAndRelink(CompositeSnapshot snapshot) {
            rewind.restore(snapshot);
            sprites.refreshLatchedSolidObjectsAfterRewindRestore(manager);
        }
    }

    private static final class ShelfPlatform extends AbstractObjectInstance implements SolidObjectProvider {
        ShelfPlatform(ObjectSpawn spawn) {
            super(spawn, "TestShelfPlatform");
        }

        @Override
        public SolidObjectParams getSolidParams() {
            return SolidObjectParams.of(0x20, 8, 8);
        }

        @Override
        public boolean isTopSolidOnly() {
            return true;
        }

        @Override
        public boolean isPersistent() {
            return !isDestroyed();
        }

        @Override
        public SolidExecutionMode solidExecutionMode() {
            return SolidExecutionMode.MANUAL_CHECKPOINT;
        }

        @Override
        public void update(int vIntRunCount, PlayableEntity playerEntity) {
            services().solidExecution().resolveSolidNowAll();
        }

        @Override
        public void appendRenderCommands(List<GLCommand> commands) {
        }
    }
}
