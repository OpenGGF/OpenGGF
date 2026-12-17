package com.openggf.game.sonic3k.objects.badniks;

import com.openggf.camera.Camera;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.game.GameRng;
import com.openggf.game.sonic3k.Sonic3kGameModule;
import com.openggf.game.sonic3k.Sonic3kObjectArtKeys;
import com.openggf.game.sonic3k.constants.Sonic3kObjectIds;
import com.openggf.graphics.GraphicsManager;
import com.openggf.level.Pattern;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectInstance;
import com.openggf.level.objects.ObjectManager;
import com.openggf.level.objects.ObjectRegistry;
import com.openggf.level.objects.ObjectRenderManager;
import com.openggf.level.objects.ObjectSlotLayout;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.ObjectSpriteSheet;
import com.openggf.level.objects.TestObjectServices;
import com.openggf.level.render.PatternSpriteRenderer;
import com.openggf.tests.TestablePlayableSprite;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Behavioral rewind tests for {@link MadmoleBadnikInstance} and its
 * {@link MadmoleBadnikInstance.MadmoleBodyChild} / {@link MadmoleBadnikInstance.SideDrillChild}.
 */
class TestMadmoleParentChildRewind {

    private static final int MADMOLE_ID = Sonic3kObjectIds.BLOOMINATOR;
    private static final int BODY_COLLISION_FLAGS = 0x0B;

    @AfterEach
    void resetCameraBounds() {
        AbstractObjectInstance.resetCameraBoundsForTests();
    }

    @Test
    void orphanedPendingDeleteBodyRetainsSlotThroughDeletionOnNormalAndDestructiveRestore() {
        ObjectSpawn capSpawn = new ObjectSpawn(0x200, 0x100, MADMOLE_ID, 0, 0, false, 0);
        World world = new World(List.of(capSpawn), 0x180, 0x240);

        MadmoleBadnikInstance cap = world.singleCap();
        MadmoleBadnikInstance.MadmoleBodyChild body = world.activateAndAdvanceToSinking();
        MadmoleBadnikInstance.SideDrillChild drill = world.singleDrill();
        int bodySlot = body.getSlotIndex();
        int drillSlot = drill.getSlotIndex();
        assertSame(cap, body.parentForTests());
        assertEquals("SINKING", body.getStateName());
        assertFalse(body.isDeletePending());
        assertEquals(BODY_COLLISION_FLAGS, body.getCollisionFlags());
        assertTrue(body.publishesTouchResponseListEntryThisFrame());
        assertTrue(world.drawsBody(body), "live sinking body draws before cap unload");

        // Advance a few sinking frames, then scroll camera right so Sprite_CheckDelete
        // unloads the cap (0x200) while the straight side drill (moving right) and body stay active.
        world.step(5);
        world.moveCamera(0x300);
        world.step(1);

        assertTrue(world.caps().isEmpty(), "cap unloaded once outside camera window");
        assertSame(body, world.singleBody(), "body retains its slot on the Go_Delete_Sprite pass");
        assertSame(drill, world.singleDrill(), "side drill survives cap unload");
        assertEquals("SINKING", body.getStateName());
        assertTrue(body.isDeletePending());
        assertEquals(0, body.getCollisionFlags());
        assertFalse(body.publishesTouchResponseListEntryThisFrame());
        assertFalse(world.drawsBody(body), "Go_Delete_Sprite pass skips Draw_Sprite");
        int capturedTimer = body.getTimer();
        int capturedY = body.getY();

        var rewind = world.manager.rewindSnapshottable();
        var pendingDeleteSnapshot = rewind.capture();
        int frameBeforeDelete = world.frame;

        // Next pass frees the body's slot via Delete_Current_Sprite.
        world.step(1);
        assertTrue(world.bodies().isEmpty());
        assertFalse(world.manager.occupiedDynamicSlotIds().containsKey(bodySlot));

        for (boolean inPlace : new boolean[]{true, false}) {
            world.manager.setRewindInPlaceRestoreEnabledForTest(inPlace);
            rewind.restore(pendingDeleteSnapshot);
            world.frame = frameBeforeDelete;

            assertTrue(world.caps().isEmpty(), "cap remains absent after restore (inPlace=" + inPlace + ")");
            MadmoleBadnikInstance.MadmoleBodyChild restoredBody = world.singleBody();
            MadmoleBadnikInstance.SideDrillChild restoredDrill = world.singleDrill();
            assertEquals(bodySlot, restoredBody.getSlotIndex());
            assertEquals(drillSlot, restoredDrill.getSlotIndex());
            assertNull(restoredBody.parentForTests());
            assertEquals("SINKING", restoredBody.getStateName());
            assertEquals(capturedTimer, restoredBody.getTimer());
            assertEquals(capturedY, restoredBody.getY());
            assertTrue(restoredBody.isDeletePending());
            assertEquals(0, restoredBody.getCollisionFlags());
            assertFalse(restoredBody.publishesTouchResponseListEntryThisFrame());
            assertFalse(world.drawsBody(restoredBody), "pending-delete body stays undrawn after restore");

            // One more update runs Delete_Current_Sprite and frees the exact slot.
            world.step(1);
            assertTrue(restoredBody.isDestroyed());
            assertTrue(world.bodies().isEmpty());
            assertFalse(world.manager.occupiedDynamicSlotIds().containsKey(bodySlot));
            assertEquals(drillSlot, world.singleDrill().getSlotIndex());
        }
    }

    @Test
    void orphanedBodyWithoutPendingDeleteRunsSafelyThenSchedulesAndCompletesDeletion() {
        ObjectSpawn capSpawn = new ObjectSpawn(0x200, 0x100, MADMOLE_ID, 0, 0, false, 0);
        World world = new World(List.of(), 0x180, 0x240);

        MadmoleBadnikInstance cap = world.manager.createDynamicObject(() -> new MadmoleBadnikInstance(capSpawn));
        MadmoleBadnikInstance.MadmoleBodyChild body = world.activateAndAdvanceToSinking();
        // Advance until the body is one frame from loc_8D6D6 (timer == 0) so the
        // post-restore pass also exercises updateSinking()'s parent.clearBodyBusy() null guard.
        world.step(body.getTimer());
        assertEquals("SINKING", body.getStateName());
        assertEquals(0, body.getTimer());
        assertFalse(body.isDeletePending());
        assertEquals(BODY_COLLISION_FLAGS, body.getCollisionFlags());
        assertTrue(body.publishesTouchResponseListEntryThisFrame());
        int bodySlot = body.getSlotIndex();

        // Remove the cap after the body already ran this frame (as when cap sits in a
        // later slot or retires post-body), leaving the body live with drawTouchThisFrame=true.
        world.manager.removeDynamicObject(cap);
        assertTrue(world.caps().isEmpty());
        assertFalse(body.isDeletePending());

        var rewind = world.manager.rewindSnapshottable();
        var liveOrphanSnapshot = rewind.capture();
        int capturedFrame = world.frame;

        for (boolean inPlace : new boolean[]{true, false}) {
            world.manager.setRewindInPlaceRestoreEnabledForTest(inPlace);
            rewind.restore(liveOrphanSnapshot);
            world.frame = capturedFrame;

            MadmoleBadnikInstance.MadmoleBodyChild restored = world.singleBody();
            assertEquals(bodySlot, restored.getSlotIndex());
            assertNull(restored.parentForTests());
            assertFalse(restored.isDeletePending());
            assertEquals(BODY_COLLISION_FLAGS, restored.getCollisionFlags());
            assertTrue(restored.publishesTouchResponseListEntryThisFrame());
            assertTrue(world.drawsBody(restored), "live draw/touch state preserved immediately on restore");

            // Pass 1: updateSinking finishes safely with null parent; Child_DrawTouch_Sprite
            // sees absent parent, suppresses draw/touch, schedules deletion, and keeps slot.
            world.step(1);
            assertFalse(restored.isDestroyed());
            assertSame(restored, world.singleBody());
            assertEquals(bodySlot, restored.getSlotIndex());
            assertTrue(restored.isDeletePending());
            assertEquals(0, restored.getCollisionFlags());
            assertFalse(restored.publishesTouchResponseListEntryThisFrame());
            assertFalse(world.drawsBody(restored));

            // Pass 2: Delete_Current_Sprite frees the slot.
            world.step(1);
            assertTrue(restored.isDestroyed());
            assertTrue(world.bodies().isEmpty());
            assertFalse(world.manager.occupiedDynamicSlotIds().containsKey(bodySlot));
        }
    }

    @Test
    void orphanedBodyDoesNotStealNearbyLiveCapOnRestore() {
        ObjectSpawn ownerSpawn = new ObjectSpawn(0x200, 0x100, MADMOLE_ID, 0, 0, false, 0);
        ObjectSpawn bystanderSpawn = new ObjectSpawn(0x208, 0x100, MADMOLE_ID, 0, 0, false, 0);
        World world = new World(List.of(bystanderSpawn), 0x180, 0x161);
        MadmoleBadnikInstance ownerCap = world.manager.createDynamicObject(() -> new MadmoleBadnikInstance(ownerSpawn));

        // Player at 0x161 is within $A0 ($9F) of ownerCap (0x200) and >= $A0 ($A7) from bystanderCap (0x208).
        world.activateCaps();
        MadmoleBadnikInstance bystanderCap = world.capAt(0x208, 0x100);
        MadmoleBadnikInstance.MadmoleBodyChild body = world.singleBody();
        assertSame(ownerCap, body.parentForTests());
        assertEquals("WAIT_FOR_BODY", ownerCap.getStateName());
        assertEquals("WAIT_FOR_PLAYER", bystanderCap.getStateName());
        int bodySlot = body.getSlotIndex();

        // Keep player away so bystanderCap never spawns a body of its own.
        world.player.setCentreX((short) 0x050);
        world.step(3);

        // Unload ownerCap while bystanderCap stays live 8px away.
        ownerCap.onUnload();
        world.manager.removeDynamicObject(ownerCap);
        world.step(1);
        assertTrue(body.isDeletePending());
        assertEquals(0, body.getCollisionFlags());
        assertFalse(body.publishesTouchResponseListEntryThisFrame());

        var rewind = world.manager.rewindSnapshottable();
        var snapshot = rewind.capture();
        int capturedFrame = world.frame;
        world.step(1);
        assertTrue(world.bodies().isEmpty());

        for (boolean inPlace : new boolean[]{true, false}) {
            world.manager.setRewindInPlaceRestoreEnabledForTest(inPlace);
            rewind.restore(snapshot);
            world.frame = capturedFrame;

            MadmoleBadnikInstance.MadmoleBodyChild restoredBody = world.singleBody();
            MadmoleBadnikInstance restoredBystander = world.capAt(0x208, 0x100);
            assertEquals(bodySlot, restoredBody.getSlotIndex());
            assertNull(restoredBody.parentForTests(),
                    "orphaned body with known construction family must not steal nearby cap");
            assertTrue(restoredBody.isDeletePending());
            assertEquals(0, restoredBody.getCollisionFlags());
            assertFalse(world.drawsBody(restoredBody));

            // Re-capturing a restored orphan keeps its known-absent family and never steals bystanderCap.
            var recaptured = rewind.capture();
            rewind.restore(recaptured);
            restoredBody = world.singleBody();
            restoredBystander = world.capAt(0x208, 0x100);
            assertEquals(bodySlot, restoredBody.getSlotIndex());
            assertNull(restoredBody.parentForTests());

            world.step(1);
            assertTrue(restoredBody.isDestroyed());
            assertTrue(world.bodies().isEmpty());
            assertEquals("WAIT_FOR_PLAYER", restoredBystander.getStateName());
            assertFalse(restoredBystander.isBodyBusy());
        }
    }

    @Test
    void activeBodyRelinksExactOwnerWithTwoNearbyCapsAndCompletesLiveCycle() {
        // Place ownerCap at (0x200, 0x100) and decoyCap at (0x204, 0x110).
        // Near the bottom of SINKING (y ~ 0x10E), decoyCap is strictly closer to the
        // body in squared distance (20 vs 196) than ownerCap, exposing nearest-cap lookup bugs.
        ObjectSpawn ownerSpawn = new ObjectSpawn(0x200, 0x100, MADMOLE_ID, 0, 0, false, 0);
        ObjectSpawn decoySpawn = new ObjectSpawn(0x204, 0x110, MADMOLE_ID, 0, 0, false, 0);
        World world = new World(List.of(ownerSpawn, decoySpawn), 0x180, 0x161);
        world.player.setCentreX((short) 0x161);

        world.activateCaps();
        MadmoleBadnikInstance ownerCap = world.capAt(0x200, 0x100);
        MadmoleBadnikInstance decoyCap = world.capAt(0x204, 0x110);
        MadmoleBadnikInstance.MadmoleBodyChild body = world.singleBody();
        assertSame(ownerCap, body.parentForTests());
        assertEquals("WAIT_FOR_BODY", ownerCap.getStateName());
        assertEquals("WAIT_FOR_PLAYER", decoyCap.getStateName());

        // Move player far left so decoyCap never activates; advance body into SINKING
        // with 2 ticks remaining before loc_8D6D6 (body near y=0x10E, closer to decoyCap).
        world.player.setCentreX((short) 0x050);
        int bodySlot = body.getSlotIndex();
        world.advanceToSinking(body);
        world.step(body.getTimer() - 1);
        assertEquals(1, body.getTimer());
        assertTrue(Math.abs(body.getY() - decoyCap.getY()) < Math.abs(body.getY() - ownerCap.getY()),
                "body should be closer to decoyCap than ownerCap at capture");

        var rewind = world.manager.rewindSnapshottable();
        var activeSnapshot = rewind.capture();
        int capturedFrame = world.frame;

        for (boolean inPlace : new boolean[]{true, false}) {
            world.manager.setRewindInPlaceRestoreEnabledForTest(inPlace);
            rewind.restore(activeSnapshot);
            world.frame = capturedFrame;

            MadmoleBadnikInstance restoredOwner = world.capAt(0x200, 0x100);
            MadmoleBadnikInstance restoredDecoy = world.capAt(0x204, 0x110);
            MadmoleBadnikInstance.MadmoleBodyChild restoredBody = world.singleBody();

            assertEquals(bodySlot, restoredBody.getSlotIndex());
            assertSame(restoredOwner, restoredBody.parentForTests(),
                    "must relink to exact captured parent, not nearer decoy (inPlace=" + inPlace + ")");
            assertNotSame(restoredDecoy, restoredBody.parentForTests());
            assertTrue(restoredOwner.isBodyBusy());
            assertFalse(restoredDecoy.isBodyBusy());
            assertEquals(BODY_COLLISION_FLAGS, restoredBody.getCollisionFlags());
            assertTrue(restoredBody.publishesTouchResponseListEntryThisFrame());
            assertTrue(world.drawsBody(restoredBody));

            // Timer 1 -> 0: still sinking.
            world.step(1);
            assertFalse(restoredBody.isDeletePending());
            assertTrue(restoredOwner.isBodyBusy());

            // Timer 0 -> -1 (loc_8D6D6): clears owner's busy bit, schedules delete,
            // AND still draws/publishes touch on this pass because owner is alive.
            world.step(1);
            assertFalse(restoredBody.isDestroyed());
            assertTrue(restoredBody.isDeletePending());
            assertFalse(restoredOwner.isBodyBusy(), "body clears its own cap's busy bit");
            assertEquals(BODY_COLLISION_FLAGS, restoredBody.getCollisionFlags());
            assertTrue(restoredBody.publishesTouchResponseListEntryThisFrame());
            assertTrue(world.drawsBody(restoredBody), "live-cap loc_8D6D6 still draws on its final pass");

            // Next pass: owner observes bodyBusy==false -> enters COOLDOWN; body deletes.
            world.step(1);
            assertTrue(restoredBody.isDestroyed());
            assertTrue(world.bodies().isEmpty());
            assertFalse(world.manager.occupiedDynamicSlotIds().containsKey(bodySlot));
            assertEquals("COOLDOWN", restoredOwner.getStateName());
            assertEquals(60, restoredOwner.getTimer());
            assertEquals("WAIT_FOR_PLAYER", restoredDecoy.getStateName());
        }
    }

    private static final class World {
        final Camera camera = new Camera(SonicConfigurationService.createStandalone());
        final TestablePlayableSprite player;
        final RecordingRenderer renderer;
        final ObjectManager manager;
        int frame;

        World(List<ObjectSpawn> spawns, int cameraX, int playerX) {
            GraphicsManager.getInstance().initHeadless();
            camera.setX((short) cameraX);
            camera.setY((short) 0x80);
            player = new TestablePlayableSprite("sonic", (short) playerX, (short) 0x100);
            player.setCentreX((short) playerX);
            player.setCentreY((short) 0x100);
            renderer = new RecordingRenderer();
            ObjectRenderManager renderManager = new ObjectRenderManager(null) {
                @Override
                public PatternSpriteRenderer getRenderer(String key) {
                    return Sonic3kObjectArtKeys.MADMOLE.equals(key) ? renderer : null;
                }
            };
            TestObjectServices services = new TestObjectServices() {
                @Override
                public GameRng rng() {
                    return null;
                }

                @Override
                public ObjectRenderManager renderManager() {
                    return renderManager;
                }
            };
            services.withCamera(camera).withGameModule(new Sonic3kGameModule());
            ObjectRegistry registry = new ObjectRegistry() {
                @Override
                public ObjectInstance create(ObjectSpawn spawn) {
                    if (spawn.objectId() == MADMOLE_ID) {
                        return new MadmoleBadnikInstance(spawn);
                    }
                    throw new IllegalArgumentException("Unexpected spawn id: " + spawn.objectId());
                }

                @Override
                public void reportCoverage(List<ObjectSpawn> allSpawns) {
                }

                @Override
                public String getPrimaryName(int objectId) {
                    return "Madmole";
                }

                @Override
                public ObjectSlotLayout objectSlotLayout() {
                    return ObjectSlotLayout.SONIC_3K;
                }
            };
            manager = new ObjectManager(spawns, registry, 0, null, null, null, camera, services);
            services.withDirectObjectManager(manager);
            manager.reset(cameraX);
            publishCameraBounds();
        }

        void moveCamera(int cameraX) {
            camera.setX((short) cameraX);
            publishCameraBounds();
        }

        private void publishCameraBounds() {
            int left = camera.getX();
            int top = camera.getY();
            AbstractObjectInstance.updateCameraBounds(
                    left, top, left + camera.getWidth(), top + camera.getHeight(), 0);
        }

        void activateCaps() {
            // Frame 0: waitingForOnscreen; refreshPostCameraRenderState publishes onscreen;
            // Frame 1: clears waitingForOnscreen; Frame 2: initializes; Frame 3: WAIT_FOR_PLAYER spawns body.
            step(1);
            manager.refreshPostCameraRenderState();
            step(3);
        }

        MadmoleBadnikInstance.MadmoleBodyChild activateAndAdvanceToSinking() {
            activateCaps();
            MadmoleBadnikInstance.MadmoleBodyChild body = singleBody();
            advanceToSinking(body);
            return body;
        }

        void advanceToSinking(MadmoleBadnikInstance.MadmoleBodyChild body) {
            for (int guard = 0; guard < 160 && !"SINKING".equals(body.getStateName()); guard++) {
                step(1);
            }
            assertEquals("SINKING", body.getStateName(), "body should reach SINKING");
        }

        void step(int frames) {
            for (int i = 0; i < frames; i++) {
                publishCameraBounds();
                manager.update(camera.getX(), player, List.of(), frame++, false);
            }
        }

        boolean drawsBody(MadmoleBadnikInstance.MadmoleBodyChild body) {
            int before = renderer.drawCount;
            body.appendRenderCommands(new ArrayList<>());
            return renderer.drawCount > before;
        }

        List<MadmoleBadnikInstance> caps() {
            return manager.activeObjectsOfType(MadmoleBadnikInstance.class);
        }

        MadmoleBadnikInstance singleCap() {
            List<MadmoleBadnikInstance> list = caps();
            assertEquals(1, list.size(), "expected one cap");
            return list.getFirst();
        }

        MadmoleBadnikInstance capAt(int x, int y) {
            return caps().stream()
                    .filter(c -> c.getX() == x && c.getY() == y)
                    .findFirst()
                    .orElseThrow(() -> new AssertionError("No cap at (" + x + "," + y + ")"));
        }

        List<MadmoleBadnikInstance.MadmoleBodyChild> bodies() {
            return manager.activeObjectsOfType(MadmoleBadnikInstance.MadmoleBodyChild.class);
        }

        MadmoleBadnikInstance.MadmoleBodyChild singleBody() {
            List<MadmoleBadnikInstance.MadmoleBodyChild> list = bodies();
            assertEquals(1, list.size(), "expected one body");
            return list.getFirst();
        }

        MadmoleBadnikInstance.SideDrillChild singleDrill() {
            List<MadmoleBadnikInstance.SideDrillChild> list =
                    manager.activeObjectsOfType(MadmoleBadnikInstance.SideDrillChild.class);
            assertEquals(1, list.size(), "expected one side drill");
            return list.getFirst();
        }
    }

    private static final class RecordingRenderer extends PatternSpriteRenderer {
        int drawCount;

        RecordingRenderer() {
            super(new ObjectSpriteSheet(new Pattern[0], List.of(), 0, 0), GraphicsManager.getInstance());
        }

        @Override
        public boolean isReady() {
            return true;
        }

        @Override
        public void drawFrameIndex(int frameIndex, int originX, int originY, boolean hFlip, boolean vFlip) {
            drawCount++;
        }
    }
}
