package com.openggf.tests.objects;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.openggf.game.GameServices;
import com.openggf.game.session.EngineContext;
import com.openggf.game.session.EngineServices;
import com.openggf.game.session.SessionManager;
import com.openggf.game.sonic2.objects.S2ObjectWindowing;
import com.openggf.game.sonic2.objects.SlidingSpikesObjectInstance;
import com.openggf.camera.Camera;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectInstance;
import com.openggf.level.objects.ObjectManager;
import com.openggf.level.objects.ObjectPlayerQuery;
import com.openggf.level.objects.ObjectRegistry;
import com.openggf.level.objects.ObjectServices;
import com.openggf.level.objects.ObjectSlotLayout;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.StubObjectServices;
import com.openggf.tests.FullReset;
import com.openggf.tests.SingletonResetExtension;
import com.openggf.tests.TestEnvironment;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

/**
 * Task 1.5 coordinate-semantics guard for the S2 object-side unload.
 *
 * <p>S2's per-instance off-screen unload now routes through
 * {@link S2ObjectWindowing#markObjGone(int, int)} (ROM {@code MarkObjGone},
 * docs/s2disasm/s2.asm) instead of the S1 {@code out_of_range} distance limit.
 * ROM {@code MarkObjGone} reads {@code x_pos(a0)} — the object's ROM <b>centre</b>
 * X — so the engine must feed the object's ROM out-of-range reference X (the
 * centre-aligned value), never a sprite top-left bound. A top-left X would shift
 * the unload boundary by the object's half-width.
 *
 * <p>The test builds a stub whose top-left {@code getX()} and ROM reference
 * (centre) {@code getOutOfRangeReferenceX()} differ by a known half-width, then
 * drives one engine {@code update()} and asserts the survive/delete outcome
 * matches {@code markObjGone(centreX, cameraX)} — i.e. the decision is fed the
 * centre, not the top-left.
 */
@ExtendWith(SingletonResetExtension.class)
@FullReset
public class TestS2MarkObjGoneUnloadDecision {

    /** Camera X used for all cases; unloadCoarse(cam) = (0x1500-0x80)&0xFF80 = 0x1480. */
    private static final int CAMERA_X = 0x1500;
    private static final int HALF_WIDTH = 0x100;

    private ObjectManager objectManager;
    private StubObjectServices objectServices;

    @BeforeEach
    public void setUp() {
        EngineServices.configure(EngineContext.fromLegacySingletonsForBootstrap());
        TestEnvironment.activeGameplayMode();
        GameServices.camera().resetState();
        GameServices.camera().setX((short) CAMERA_X);
        GameServices.camera().setY((short) 0);
        objectServices = new StubObjectServices() {
            @Override
            public ObjectManager objectManager() {
                return objectManager;
            }

            @Override
            public com.openggf.camera.Camera camera() {
                return GameServices.camera();
            }
        };
        objectManager = new ObjectManager(List.of(), new Sonic2LayoutRegistry(), 0, null, null,
                null, GameServices.camera(), objectServices);
    }

    @AfterEach
    public void tearDown() {
        SessionManager.clear();
    }

    @Test
    void slidingSpikesRetireOnTheObjectManagerCrossing() {
        // The post-camera loader crosses $0780 after this object pass. A new
        // platform must still see the wall mount's slot occupied on that pass.
        var spikes = slidingSpikesAt(0x06B0);
        objectManager.postCameraPlacementUpdate(0x077F);
        GameServices.camera().setX((short) 0x0782);
        objectManager.update(0x0782, null, List.of(), 1, false);
        assertTrue(isLive(spikes), "RunObjects still sees the previous coarse camera");
        objectManager.postCameraPlacementUpdate(0x0782);
        objectManager.update(0x0782, null, List.of(), 2, false);
        assertFalse(isLive(spikes), "the mount is now behind the loaded window");
    }

    @Test
    void slidingSpikesStayLoadedWhenTheMovingTipCrossesTheBoundary() {
        var spikes = slidingSpikesAt(0x0680);
        var player = new com.openggf.sprites.playable.Sonic("sonic", (short) 0, (short) 0);
        player.setCentreX((short) 0x0600);
        player.setCentreY((short) 0x05B0);
        player.setAir(false);
        GameServices.camera().setX((short) 0x077F);
        objectManager.postCameraPlacementUpdate(0x077F);
        objectManager.update(0x077F, player, List.of(), 1, false);
        objectManager.update(0x077F, player, List.of(), 2, false);
        assertEquals(0x067F, spikes.getX(), "the spike has started moving");
        assertTrue(isLive(spikes), "the wall mount remains in range");
    }

    private SlidingSpikesObjectInstance slidingSpikesAt(int x) {
        objectServices.withPlayerQuery(
                new ObjectPlayerQuery(() -> null, List::of));
        var spikes = new SlidingSpikesObjectInstance(
                new ObjectSpawn(x, 0x05B0, 0x76, 0, 0, false, 0), "Sliding spikes");
        objectManager.addDynamicObject(spikes);
        return spikes;
    }

    @Test
    public void centreInsideWindowSurvives_eventhoughTopLeftWouldBeDeleted() {
        // Centre exactly at the unload base → markObjGone false → object survives.
        int centreX = S2ObjectWindowing.unloadCoarse(CAMERA_X); // 0x1480
        // Top-left sits a half-width left of centre. If the engine wrongly used
        // top-left, (topLeft & 0xFF80) - base underflows to a huge unsigned
        // distance > $280 → markObjGone TRUE → wrong delete.
        int topLeftX = centreX - HALF_WIDTH;

        assertFalse(S2ObjectWindowing.markObjGone(centreX, CAMERA_X),
                "precondition: centre is inside the live window");
        assertTrue(S2ObjectWindowing.markObjGone(topLeftX, CAMERA_X),
                "precondition: top-left would be (wrongly) deleted");

        SemanticsObject obj = spawn(centreX, topLeftX);
        driveOneFrame();

        assertTrue(isLive(obj),
                "S2 unload must use the centre reference X (in-window → survives), "
                        + "not the top-left X (which would delete)");
    }

    @Test
    public void centreOutsideWindowDeletes_eventhoughTopLeftWouldSurvive() {
        // Centre two $80 buckets past the base (dist $300 > $280) → delete.
        int base = S2ObjectWindowing.unloadCoarse(CAMERA_X); // 0x1480
        int centreX = base + 0x300;
        // Top-left a half-width nearer the camera lands at dist $200 ≤ $280 → would survive.
        int topLeftX = centreX - HALF_WIDTH;

        assertTrue(S2ObjectWindowing.markObjGone(centreX, CAMERA_X),
                "precondition: centre is outside the live window");
        assertFalse(S2ObjectWindowing.markObjGone(topLeftX, CAMERA_X),
                "precondition: top-left would (wrongly) survive");

        SemanticsObject obj = spawn(centreX, topLeftX);
        driveOneFrame();

        assertFalse(isLive(obj),
                "S2 unload must use the centre reference X (out-of-window → deletes), "
                        + "not the top-left X (which would survive)");
    }

    @Test
    public void objectPastNativeUnloadEdgeSurvivesWhileVisibleAtSuperWidescreen() {
        int base = S2ObjectWindowing.unloadCoarse(CAMERA_X);
        int centreX = base + 0x300;
        Camera wideCamera = new Camera() {
            @Override public short getX() { return (short) CAMERA_X; }
            @Override public short getY() { return 0; }
            @Override public short getWidth() { return 800; }
            @Override public short getHeight() { return 224; }
            @Override public boolean isVerticalWrapEnabled() { return false; }
        };
        ObjectManager[] holder = new ObjectManager[1];
        ObjectServices wideServices = new StubObjectServices() {
            @Override public ObjectManager objectManager() { return holder[0]; }
            @Override public Camera camera() { return wideCamera; }
        };
        ObjectManager wideManager = new ObjectManager(
                List.of(), new Sonic2LayoutRegistry(), 0, null, null,
                null, wideCamera, wideServices);
        holder[0] = wideManager;
        SemanticsObject obj = new SemanticsObject(
                new ObjectSpawn(centreX, 0, 0x4B, 0, 0, false, 0), centreX, centreX);
        wideManager.addDynamicObject(obj);

        wideManager.update(CAMERA_X, null, List.of(), 0, false);

        assertTrue(wideManager.getActiveObjects().contains(obj) && !obj.isDestroyed(),
                "an S2 object inside the active 800px viewport must not use the native MarkObjGone limit");
    }

    @Test
    public void realManagerUsesLastSurvivingAndFirstDeletingBucketsAtNativeUltraAndSuperWide() {
        int[] widths = {320, 528, 800};
        int[] lastSurvivingBucket = {0x280, 0x300, 0x400};
        int[] firstDeletingBucket = {0x300, 0x380, 0x480};
        int base = S2ObjectWindowing.unloadCoarse(CAMERA_X);

        for (int i = 0; i < widths.length; i++) {
            int width = widths[i];
            Camera camera = fixedCamera(width);
            ObjectManager[] holder = new ObjectManager[1];
            ObjectServices services = new StubObjectServices() {
                @Override public ObjectManager objectManager() { return holder[0]; }
                @Override public Camera camera() { return camera; }
            };
            ObjectManager manager = new ObjectManager(
                    List.of(), new Sonic2LayoutRegistry(), 0, null, null,
                    null, camera, services);
            holder[0] = manager;
            SemanticsObject survivor = new SemanticsObject(
                    new ObjectSpawn(base + lastSurvivingBucket[i], 0, 0x4B, 0, 0, false, 0),
                    base + lastSurvivingBucket[i], base + lastSurvivingBucket[i]);
            SemanticsObject deleted = new SemanticsObject(
                    new ObjectSpawn(base + firstDeletingBucket[i], 0, 0x4C, 0, 0, false, 0),
                    base + firstDeletingBucket[i], base + firstDeletingBucket[i]);
            manager.addDynamicObject(survivor);
            manager.addDynamicObject(deleted);

            manager.update(CAMERA_X, null, List.of(), 0, false);

            assertTrue(manager.getActiveObjects().contains(survivor) && !survivor.isDestroyed(),
                    "last coarse bucket must survive through ObjectManager at width " + width);
            assertFalse(manager.getActiveObjects().contains(deleted),
                    "first deleting bucket must leave ObjectManager at width " + width);
        }
    }

    private static Camera fixedCamera(int width) {
        return new Camera() {
            @Override public short getX() { return (short) CAMERA_X; }
            @Override public short getY() { return 0; }
            @Override public short getWidth() { return (short) width; }
            @Override public short getHeight() { return 224; }
            @Override public boolean isVerticalWrapEnabled() { return false; }
        };
    }

    private SemanticsObject spawn(int centreX, int topLeftX) {
        SemanticsObject obj = new SemanticsObject(
                new ObjectSpawn(centreX, 0, 0x4B, 0, 0, false, 0), centreX, topLeftX);
        objectManager.addDynamicObject(obj);
        return obj;
    }

    private void driveOneFrame() {
        // Touch responses disabled: the stub debug overlay / touch manager are null.
        objectManager.update(CAMERA_X, null, List.of(), 0, false);
    }

    private boolean isLive(ObjectInstance obj) {
        return objectManager.getActiveObjects().contains(obj) && !obj.isDestroyed();
    }

    /** Registry whose layout is Sonic 2 (S2 unload path); creates no objects. */
    private static final class Sonic2LayoutRegistry implements ObjectRegistry {
        @Override
        public ObjectSlotLayout objectSlotLayout() {
            return ObjectSlotLayout.SONIC_2;
        }

        @Override
        public com.openggf.level.objects.ObjectWindowingStrategy objectWindowingStrategy() {
            return S2ObjectWindowing.INSTANCE;
        }

        @Override
        public ObjectInstance create(ObjectSpawn spawn) {
            return null;
        }

        @Override
        public void reportCoverage(List<ObjectSpawn> spawns) {
        }

        @Override
        public String getPrimaryName(int objectId) {
            return "noop";
        }
    }

    /**
     * Renderless dynamic object whose top-left {@link #getX()} and ROM reference
     * (centre) {@link #getOutOfRangeReferenceX()} differ by a known half-width.
     */
    private static final class SemanticsObject extends AbstractObjectInstance {
        private final int centreX;
        private final int topLeftX;

        private SemanticsObject(ObjectSpawn spawn, int centreX, int topLeftX) {
            super(spawn, "s2-mark-obj-gone-semantics");
            this.centreX = centreX;
            this.topLeftX = topLeftX;
        }

        @Override
        public int getX() {
            return topLeftX;
        }

        @Override
        public int getOutOfRangeReferenceX() {
            return centreX;
        }

        @Override
        public void appendRenderCommands(List<com.openggf.graphics.GLCommand> commands) {
            // no rendering in headless tests
        }
    }
}
