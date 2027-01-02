package com.openggf.game.soniccd.objects;

import com.openggf.game.CanonicalAnimation;
import com.openggf.game.GameServices;
import com.openggf.game.session.SessionManager;
import com.openggf.game.soniccd.CdDiscDataSource;
import com.openggf.game.soniccd.CdStagePayload;
import com.openggf.game.soniccd.SonicCdGameModule;
import com.openggf.game.soniccd.SonicCdZoneRegistry;
import com.openggf.game.soniccd.level.CdLevel;
import com.openggf.game.soniccd.media.CdTestDisc;
import com.openggf.game.soniccd.objects.ccz.CczGlassShatter;
import com.openggf.game.soniccd.objects.common.CdObject;
import com.openggf.game.soniccd.objects.ppz.Obj3DPlant;
import com.openggf.game.soniccd.objects.ppz.ObjBreakableWall;
import com.openggf.game.soniccd.objects.qqz.ObjLargeBreakWall;
import com.openggf.game.soniccd.objects.shared.ObjCollapseFloor;
import com.openggf.game.soniccd.objects.shared.SharedObjectCatalogue;
import com.openggf.game.soniccd.player.CdAnimationIds;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectInstance;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.TouchResponseListener;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.tests.HeadlessTestRunner;
import com.openggf.tools.HeadlessGameBoot;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Predicate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Parts a breakable or collapsing object puts in free slots survive a destructive rewind restore: each part returns in
 * its captured slot with its routine, position, speed, timers, frame and collision, and plays on exactly as before,
 * across repeated restores and a recapture of restored state. The parts come from the objects' own routines on real
 * stages: Obj3DPlant_Init and ObjBreakableWall .BreakUp (Palmtree Panic 3D Ramp and Breakable Wall Main.asm),
 * LargeBreakWallObject loc_20EA98 and CollapseFloorObject_1_Routine6 (objects/r5/large_break_wall.asm,
 * collapse_floor.asm), and the glass break's ObjGlassShatter (Collision Chaos Glass Shatter Main.asm).
 */
class TestCdBreakablePartsRewind {
    @RegisterExtension
    static final CdTestDisc DISC = new CdTestDisc();

    private static final int FRAMES = 40;

    @Test
    void palmtreePanicPlantsAndWallPiecesReturnInTheirSlots() throws Exception {
        var disc = DISC.borrow();
        try (var boot = new HeadlessGameBoot(320, 224)) {
            var runner = bootStage(boot, disc, CdStagePayload.R11A);
            loadAround(layoutSpawn(0x2C), runner);
            runner.stepIdleFrames(1);
            assertTrue(dynamicCount(Obj3DPlant.class::isInstance) >= 4, "the plant entry allocated its row");
            assertReplaysAcrossRestores(runner, Obj3DPlant.class::isInstance);

            loadAround(layoutSpawn(0x36), runner);
            breakWall(ObjBreakableWall.class, runner);
            assertTrue(dynamicCount(ObjBreakableWall.class::isInstance) >= 5, "the wall broke into pieces");
            assertReplaysAcrossRestores(runner, ObjBreakableWall.class::isInstance);
        }
    }

    @Test
    void quartzQuadrantWallPiecesAndFloorPiecesReturnInTheirSlots() throws Exception {
        var disc = DISC.borrow();
        try (var boot = new HeadlessGameBoot(320, 224)) {
            var runner = bootStage(boot, disc, CdStagePayload.R51A);
            loadAround(layoutSpawn(0x2B), runner);
            breakWall(ObjLargeBreakWall.class, runner);
            assertEquals(7, dynamicCount(ObjLargeBreakWall.class::isInstance), "the wall broke into eight pieces");
            assertReplaysAcrossRestores(runner, ObjLargeBreakWall.class::isInstance);

            int floorId = SharedObjectCatalogue.constant(CdStagePayload.R51A, "collapseFloorId");
            ObjectSpawn floorSpawn = layoutSpawn(floorId);
            loadAround(floorSpawn, runner);
            var sonic = runner.getSprite();
            active(ObjCollapseFloor.class);
            sonic.setCentreX((short) floorSpawn.x());
            sonic.setCentreY((short) (floorSpawn.y() - 0x11 - sonic.getYRadius() - 1));
            sonic.setAir(true);
            sonic.setXSpeed((short) 0);
            sonic.setYSpeed((short) 0x100);
            for (int i = 0; i < 60 && dynamicCount(TestCdBreakablePartsRewind::isFloorPiece) == 0; i++) {
                runner.stepIdleFrames(1);
            }
            runner.stepIdleFrames(10);
            assertTrue(dynamicCount(TestCdBreakablePartsRewind::isFloorPiece) >= 2, "the floor dropped a column");
            assertReplaysAcrossRestores(runner, o -> o instanceof ObjCollapseFloor || isFloorPiece(o));
        }
    }

    @Test
    void collisionChaosGlassShatterReturnsInItsSlot() throws Exception {
        var disc = DISC.borrow();
        try (var boot = new HeadlessGameBoot(320, 224)) {
            var runner = bootStage(boot, disc, CdStagePayload.R31A);
            var sonic = runner.getSprite();
            var objects = GameServices.level().getObjectManager();
            // CczPlayerProfile's glass break: one ObjGlassShatter in a free slot at the broken tile.
            objects.addDynamicObject(new CczGlassShatter(new ObjectSpawn(sonic.getCentreX() & 0xFFFF,
                    (sonic.getCentreY() - 0x20) & 0xFFFF, 0x29, 0, 0, false, 0)));
            runner.stepIdleFrames(1);
            assertEquals(1, dynamicCount(CczGlassShatter.class::isInstance));
            assertReplaysAcrossRestores(runner, CczGlassShatter.class::isInstance);
        }
    }

    /** Capture, play on, then restore and replay twice (the second from a recapture of the restored state). */
    private static void assertReplaysAcrossRestores(HeadlessTestRunner runner, Predicate<ObjectInstance> owned) {
        var rewind = SessionManager.getCurrentGameplayMode().getRewindRegistry();
        var grab = rewind.capture();
        List<String> captured = signature(owned);
        List<List<String>> reference = null;
        for (int pass = 0; pass < 3; pass++) {
            if (pass > 0) rewind.restore(grab);
            if (pass == 2) rewind.restore(rewind.capture());
            assertEquals(captured, signature(owned), "restored parts, pass " + pass);
            List<List<String>> frames = new ArrayList<>();
            for (int i = 0; i < FRAMES; i++) {
                runner.stepIdleFrames(1);
                frames.add(signature(owned));
            }
            if (reference == null) reference = frames;
            else for (int i = 0; i < FRAMES; i++) {
                assertEquals(reference.get(i), frames.get(i), "pass " + pass + " frame " + i);
            }
        }
        rewind.restore(grab);
    }

    /** Slot, class and every scalar field of each owned object, in slot order. */
    private static List<String> signature(Predicate<ObjectInstance> owned) {
        return GameServices.level().getObjectManager().getActiveObjects().stream()
                .filter(owned)
                .sorted(Comparator.comparingInt(o -> ((AbstractObjectInstance) o).getSlotIndex()))
                .map(o -> ((AbstractObjectInstance) o).getSlotIndex() + " " + o.getClass().getName()
                        + " destroyed=" + o.isDestroyed() + fields(o))
                .toList();
    }

    private static String fields(Object o) {
        var out = new StringBuilder();
        for (Class<?> c = o.getClass(); c != null && c != AbstractObjectInstance.class; c = c.getSuperclass()) {
            for (Field f : c.getDeclaredFields()) {
                if (Modifier.isStatic(f.getModifiers())) continue;
                Class<?> t = f.getType();
                if (!t.isPrimitive() && t != String.class && !t.isEnum()) continue;
                try {
                    f.setAccessible(true);
                    out.append(' ').append(c.getSimpleName()).append('.').append(f.getName()).append('=').append(f.get(o));
                } catch (ReflectiveOperationException e) {
                    throw new AssertionError(e);
                }
            }
        }
        return out.toString();
    }

    private static boolean isFloorPiece(ObjectInstance o) {
        return o.getClass().getName().equals(ObjCollapseFloor.class.getName() + "$Piece");
    }

    private static long dynamicCount(Predicate<ObjectInstance> type) {
        var layout = ((CdLevel) GameServices.level().getCurrentLevel()).getObjects();
        return GameServices.level().getObjectManager().getActiveObjects().stream().filter(type)
                .filter(o -> layout.stream().noneMatch(s -> s == o.getSpawn())).count();
    }

    private static <T> T active(Class<T> type) {
        return GameServices.level().getObjectManager().getActiveObjects().stream().filter(type::isInstance)
                .map(type::cast).findFirst().orElseThrow();
    }

    /** A rolling player's touch ({@code addq.b #1,oColStatus(a1)}), then the frame the wall breaks on. */
    private static void breakWall(Class<? extends CdObject> type, HeadlessTestRunner runner) {
        var sonic = runner.getSprite();
        var wall = (TouchResponseListener) active(type);
        sonic.setXSpeed((short) 0x600);
        sonic.setAnimationId(CdAnimationIds.resolve(sonic, CanonicalAnimation.ROLL));
        wall.onTouchResponse(sonic, null, 0);
        runner.stepIdleFrames(3);
    }

    private static ObjectSpawn layoutSpawn(int id) {
        var level = (CdLevel) GameServices.level().getCurrentLevel();
        return level.getObjects().stream().filter(s -> s.objectId() == id).findFirst().orElseThrow();
    }

    private static void loadAround(ObjectSpawn spawn, HeadlessTestRunner runner) {
        var sonic = runner.getSprite();
        var camera = GameServices.camera();
        sonic.setCentreX((short) spawn.x());
        sonic.setCentreY((short) spawn.y());
        sonic.setXSpeed((short) 0);
        sonic.setYSpeed((short) 0);
        camera.updatePosition(true);
        GameServices.level().getObjectManager().reset(camera.getX());
        runner.stepIdleFrames(1);
    }

    private static HeadlessTestRunner bootStage(HeadlessGameBoot boot, CdDiscDataSource disc, CdStagePayload payload)
            throws Exception {
        boot.boot(disc, new SonicCdGameModule(), SonicCdZoneRegistry.zoneIndex(payload),
                SonicCdZoneRegistry.actIndex(payload));
        var sonic = GameServices.camera().getFocusedSprite();
        var level = (CdLevel) GameServices.level().getCurrentLevel();
        var runner = new HeadlessTestRunner((AbstractPlayableSprite) sonic);
        for (int i = 0; i < 240 && level.flags().ctrlLocked; i++) runner.stepIdleFrames(1);
        return runner;
    }
}
