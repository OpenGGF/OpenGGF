package com.openggf.game.soniccd.objects.ccz;

import com.openggf.camera.Camera;
import com.openggf.game.rewind.CompositeSnapshot;
import com.openggf.game.rewind.FieldKey;
import com.openggf.game.rewind.schema.RewindSchemaRegistry;
import com.openggf.game.session.SessionManager;
import com.openggf.game.soniccd.CdStagePayload;
import com.openggf.game.soniccd.media.CdTestDisc;
import com.openggf.game.soniccd.objects.common.CdAnimator;
import com.openggf.level.objects.ObjectInstance;
import com.openggf.level.objects.ObjectManager;
import com.openggf.level.objects.RewindRecreatable;
import com.openggf.physics.Direction;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.tests.HeadlessTestRunner;
import com.openggf.tools.HeadlessGameBoot;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Live Collision Chaos (R31B) forced destructive rewind regressions for Tentou ({@code $2E}, {@link CczTentou}) and Ga
 * ({@code $2D}, {@link CczGa}): the runtime {@link CczTentou.Bomb} and {@link CczGa.Dust} children must be recreated in
 * their own slots with their timers, motion, collision and animation, and the placed parents must keep their animation
 * script position and facing, so every later frame (bomb hurt and explosion, dust lifetime and slot release) replays
 * exactly.
 */
class TestCczTentouGaRewind {
    @RegisterExtension
    static final CdTestDisc DISC = new CdTestDisc();

    private static final int TENTOU_X = 7288;
    private static final int TENTOU_Y = 1422;
    private static final int GA_X = 4432;
    private static final int GA_Y = 960;

    private record TentouFrame(int routine, int x, int xSub, int y, int ySub, int phase, int hVel, int mapFrame,
                               int spriteFlip, int slot, List<BombFrame> bombs, int explosions,
                               int sonicX, int sonicY, boolean sonicHurt, boolean sonicInvulnerable,
                               int sonicRings) { }

    private record BombFrame(int routine, int x, int y, int ySub, int timer, int mapFrame, int colType, int slot) { }

    private record GaFrame(int routine, int x, int xSub, int y, int ySub, int timer, int hVel, int vVel,
                           int mapFrame, int spriteFlip, int colType, int slot, List<DustFrame> dust) { }

    private record DustFrame(int x, int y, int ySub, int timer, int mapFrame, int slot) { }

    @Test
    void parentsAndChildrenCaptureTheirAnimationOnCompactSchemas() {
        for (Class<?> type : List.of(CczTentou.class, CczTentou.Bomb.class, CczGa.class, CczGa.Dust.class)) {
            var selection = RewindSchemaRegistry.defaultObjectFieldSelectionForAudit(type).orElseThrow();
            assertTrue(selection.compact(), type.getSimpleName() + " must stay on the compact rewind schema");
            assertTrue(selection.capturedFields().contains(new FieldKey(CczObject.class.getName(), "rewindAnimation")),
                    type.getSimpleName() + " must capture rewindAnimation");
        }
        assertTrue(RewindRecreatable.class.isAssignableFrom(CczTentou.Bomb.class));
        assertTrue(RewindRecreatable.class.isAssignableFrom(CczGa.Dust.class));
    }

    @Test
    void destructiveRewindKeepsLiveTentouBombHurtAndExplosion() throws Exception {
        var disc = DISC.borrow();
        try (var boot = new HeadlessGameBoot(320, 224)) {
            var scene = new CczRewindStage(boot, disc, CdStagePayload.R31B);
            var camera = scene.camera;
            var sonic = scene.sonic;
            var objects = scene.objects;
            var runner = scene.runner;
            placeSonic(sonic, camera, objects, TENTOU_X - 0x40, TENTOU_Y - 0x20);
            sonic.setRingCount(10);

            var rewind = SessionManager.getCurrentGameplayMode().getRewindRegistry();
            CczTentou tentou = null;
            CczTentou.Bomb firstBomb = null;
            int firstBombSlot = -1;
            CompositeSnapshot fallSnapshot = null;
            for (int i = 0; i < 400 && fallSnapshot == null; i++) {
                runner.stepIdleFrames(1);
                tentou = findTentou(objects);
                List<CczTentou.Bomb> bombs = bombs(objects);
                if (!bombs.isEmpty()) {
                    firstBomb = bombs.getFirst();
                    firstBombSlot = firstBomb.getSlotIndex();
                    fallSnapshot = rewind.capture();
                }
            }
            assertNotNull(fallSnapshot, "R31B Tentou should drop a bomb while flying from Sonic");
            assertNotNull(tentou);
            assertEquals(6, tentou.routine(), "Tentou drops bombs only while flying");
            CdAnimator tentouAnimator = tentou.animator;
            assertNotNull(tentouAnimator);

            // Live baseline: the bomb lands and arms; Sonic is put onto it and is hurt ($8B is Player_TouchHazard, which
            // leaves the bomb's oColStatus clear, so it keeps arming), then it fuses and explodes on its own timer.
            List<TentouFrame> baseline = new ArrayList<>();
            CompositeSnapshot armedSnapshot = null;
            int armedIndex = -1;
            int touchStep = -1;
            CompositeSnapshot fuseSnapshot = null;
            int fuseIndex = -1;
            boolean sawHurt = false;
            boolean sawExplosion = false;
            for (int i = 0; i < 520; i++) {
                if (i == touchStep) touchBomb(sonic, firstBomb);
                runner.stepIdleFrames(1);
                List<CczTentou.Bomb> bombs = bombs(objects);
                if (armedSnapshot == null && bombs.contains(firstBomb) && firstBomb.routine() == 4
                        && firstBomb.timer() == 0x70) {
                    armedSnapshot = rewind.capture();
                    armedIndex = i;
                    touchStep = i + 3;
                }
                if (fuseSnapshot == null && bombs.contains(firstBomb) && firstBomb.routine() == 6
                        && firstBomb.timer() == 0x40) {
                    assertNotNull(firstBomb.animator, "A fusing bomb animates Ani_TentouBomb");
                    fuseSnapshot = rewind.capture();
                    fuseIndex = i;
                }
                TentouFrame frame = captureTentou(objects, sonic);
                if (frame.sonicHurt) sawHurt = true;
                if (touchStep >= 0 && i > touchStep && !bombs.contains(firstBomb) && frame.explosions > 0) {
                    sawExplosion = true;
                }
                baseline.add(frame);
            }
            assertNotNull(armedSnapshot, "First bomb should land and arm");
            assertTrue(sawHurt, "The armed bomb should hurt Sonic");
            assertTrue(sawExplosion, "The touched bomb should fuse and become an explosion");
            assertNotNull(fuseSnapshot, "The touched bomb should reach its fuse animation");

            objects.setRewindInPlaceRestoreEnabledForTest(false);

            replay("fall", rewind, fallSnapshot, -1, armedIndex + 3, firstBomb, firstBombSlot, tentou, tentouAnimator,
                    baseline, runner, objects, sonic);
            replay("armed", rewind, armedSnapshot, armedIndex, armedIndex + 3, null, -1, null, null,
                    baseline, runner, objects, sonic);
            replay("fuse", rewind, fuseSnapshot, fuseIndex, -1, null, -1, null, null,
                    baseline, runner, objects, sonic);
        }
    }

    @Test
    void destructiveRewindKeepsLiveGaDustAndSlots() throws Exception {
        var disc = DISC.borrow();
        try (var boot = new HeadlessGameBoot(320, 224)) {
            var scene = new CczRewindStage(boot, disc, CdStagePayload.R31B);
            var camera = scene.camera;
            var sonic = scene.sonic;
            var objects = scene.objects;
            var runner = scene.runner;
            placeSonic(sonic, camera, objects, GA_X - 0x60, GA_Y);

            var rewind = SessionManager.getCurrentGameplayMode().getRewindRegistry();
            CczGa ga = null;
            CczGa.Dust firstDust = null;
            int firstDustSlot = -1;
            CompositeSnapshot dustSnapshot = null;
            for (int i = 0; i < 400 && dustSnapshot == null; i++) {
                runner.stepIdleFrames(1);
                ga = findGa(objects);
                List<CczGa.Dust> dust = dust(objects);
                if (!dust.isEmpty()) {
                    firstDust = dust.getFirst();
                    firstDustSlot = firstDust.getSlotIndex();
                    for (int k = 0; k < 20; k++) runner.stepIdleFrames(1);
                    dustSnapshot = rewind.capture();
                }
            }
            assertNotNull(dustSnapshot, "R31B Ga should leave dust when it turns");
            assertEquals(8, ga.routine());
            CdAnimator gaAnimator = ga.animator;
            CdAnimator dustAnimator = firstDust.animator;
            assertNotNull(gaAnimator);
            assertNotNull(dustAnimator);

            List<GaFrame> baseline = new ArrayList<>();
            boolean sawTwoDust = false;
            boolean sawDustRelease = false;
            for (int i = 0; i < 260; i++) {
                runner.stepIdleFrames(1);
                GaFrame frame = captureGa(objects);
                if (frame.dust.size() >= 2) sawTwoDust = true;
                if (sawTwoDust && !dust(objects).contains(firstDust)) sawDustRelease = true;
                baseline.add(frame);
            }
            assertTrue(sawTwoDust, "Ga should leave a second dust while the first is still alive");
            assertTrue(sawDustRelease, "The first dust should expire and release its slot");

            objects.setRewindInPlaceRestoreEnabledForTest(false);
            rewind.restore(dustSnapshot);
            CczGa restoredGa = findGa(objects);
            assertNotSame(ga, restoredGa, "Destructive restore recreates the placed Ga");
            List<CczGa.Dust> restoredDust = dust(objects);
            assertEquals(1, restoredDust.size(), "Destructive restore must recreate the live dust");
            assertNotSame(firstDust, restoredDust.getFirst());
            assertEquals(firstDustSlot, restoredDust.getFirst().getSlotIndex(), "Dust keeps its slot");
            assertNotSame(gaAnimator, restoredGa.animator);
            assertNotSame(dustAnimator, restoredDust.getFirst().animator);
            for (int i = 0; i < baseline.size(); i++) {
                runner.stepIdleFrames(1);
                assertEquals(baseline.get(i), captureGa(objects), "Ga/dust destructive restore mismatch at step " + i);
            }
        }
    }

    private static void replay(String label, com.openggf.game.rewind.RewindRegistry rewind, CompositeSnapshot snapshot,
                               int snapshotIndex, int touchStep, CczTentou.Bomb originalBomb, int originalBombSlot,
                               CczTentou originalTentou,
                               CdAnimator originalAnimator, List<TentouFrame> baseline, HeadlessTestRunner runner,
                               ObjectManager objects, AbstractPlayableSprite sonic) throws Exception {
        rewind.restore(snapshot);
        List<CczTentou.Bomb> restored = bombs(objects);
        assertFalse(restored.isEmpty(), label + ": destructive restore must recreate the live bomb");
        if (originalBomb != null) {
            assertNotSame(originalBomb, restored.getFirst(), label + ": bomb is a fresh instance");
            assertEquals(originalBombSlot, restored.getFirst().getSlotIndex(), label + ": bomb keeps its slot");
        }
        if (originalTentou != null) {
            CczTentou tentou = findTentou(objects);
            assertNotSame(originalTentou, tentou, label + ": Tentou is a fresh instance");
            assertNotSame(originalAnimator, tentou.animator, label + ": no stale Tentou animator");
        }
        for (int i = snapshotIndex + 1; i < baseline.size(); i++) {
            if (i == touchStep) touchBomb(sonic, bombs(objects).getFirst());
            runner.stepIdleFrames(1);
            assertEquals(baseline.get(i), captureTentou(objects, sonic),
                    label + ": Tentou/bomb destructive restore mismatch at step " + i);
        }
    }

    private static void touchBomb(AbstractPlayableSprite sonic, CczTentou.Bomb bomb) {
        sonic.setCentreX((short) bomb.xPosition());
        sonic.setCentreY((short) (bomb.yPosition() - 4));
    }

    private static void placeSonic(AbstractPlayableSprite sonic, Camera camera, ObjectManager objects, int x, int y) {
        sonic.setAir(true);
        sonic.setOnObject(false);
        sonic.setJumping(false);
        sonic.setRolling(false);
        sonic.setXSpeed((short) 0);
        sonic.setGSpeed((short) 0);
        sonic.setYSpeed((short) 0);
        sonic.setDirection(Direction.RIGHT);
        sonic.setCentreX((short) x);
        sonic.setCentreY((short) y);
        camera.updatePosition(true);
        objects.reset(camera.getX());
    }

    private static TentouFrame captureTentou(ObjectManager objects, AbstractPlayableSprite sonic) {
        CczTentou t = findTentou(objects);
        List<BombFrame> bombs = bombs(objects).stream().map(b -> new BombFrame(b.routine(), b.xPosition(),
                b.yPosition(), b.ySubpixel(), b.timer(), b.mapFrame(), b.getCollisionFlags(), b.getSlotIndex())).toList();
        int explosions = 0;
        for (ObjectInstance obj : objects.getActiveObjects()) {
            if (obj instanceof com.openggf.game.soniccd.objects.common.CdExplosion) explosions++;
        }
        return new TentouFrame(t == null ? -1 : t.routine(), t == null ? 0 : t.xPosition(),
                t == null ? 0 : t.xSubpixel(), t == null ? 0 : t.yPosition(), t == null ? 0 : t.ySubpixel(),
                t == null ? 0 : t.phase(), t == null ? 0 : t.horizontalVelocity(), t == null ? 0 : t.mapFrame(),
                t == null ? 0 : t.spriteFlip(), t == null ? -1 : t.getSlotIndex(), bombs, explosions,
                sonic.getCentreX(), sonic.getCentreY(), sonic.isHurt(), sonic.getInvulnerable(), sonic.getRingCount());
    }

    private static GaFrame captureGa(ObjectManager objects) {
        CczGa g = findGa(objects);
        List<DustFrame> dust = dust(objects).stream().map(d -> new DustFrame(d.xPosition(), d.yPosition(),
                d.ySubpixel(), d.timer(), d.mapFrame(), d.getSlotIndex())).toList();
        assertNotNull(g, "Ga should stay loaded");
        return new GaFrame(g.routine(), g.xPosition(), g.xSubpixel(), g.yPosition(), g.ySubpixel(), g.timer(),
                g.horizontalVelocity(), g.verticalVelocity(), g.mapFrame(), g.spriteFlip(), g.getCollisionFlags(),
                g.getSlotIndex(), dust);
    }

    private static CczTentou findTentou(ObjectManager objects) {
        for (ObjectInstance obj : objects.getActiveObjects()) {
            if (obj instanceof CczTentou t && !t.isDestroyed() && t.getSpawn().x() == TENTOU_X
                    && t.getSpawn().y() == TENTOU_Y) {
                return t;
            }
        }
        return null;
    }

    private static CczGa findGa(ObjectManager objects) {
        for (ObjectInstance obj : objects.getActiveObjects()) {
            if (obj instanceof CczGa g && !g.isDestroyed() && g.getSpawn().x() == GA_X && g.getSpawn().y() == GA_Y) {
                return g;
            }
        }
        return null;
    }

    private static List<CczTentou.Bomb> bombs(ObjectManager objects) {
        List<CczTentou.Bomb> list = new ArrayList<>();
        for (ObjectInstance obj : objects.getActiveObjects()) {
            if (obj instanceof CczTentou.Bomb b && !b.isDestroyed()) list.add(b);
        }
        list.sort(Comparator.comparingInt(CczTentou.Bomb::getSlotIndex));
        return list;
    }

    private static List<CczGa.Dust> dust(ObjectManager objects) {
        List<CczGa.Dust> list = new ArrayList<>();
        for (ObjectInstance obj : objects.getActiveObjects()) {
            if (obj instanceof CczGa.Dust d && !d.isDestroyed()
                    && Math.abs(d.xPosition() - GA_X) < 0x100 && Math.abs(d.yPosition() - GA_Y) < 0x100) {
                list.add(d);
            }
        }
        list.sort(Comparator.comparingInt(CczGa.Dust::getSlotIndex));
        return list;
    }
}
