package com.openggf.game.soniccd.objects.shared;

import com.openggf.game.GameServices;
import com.openggf.game.rewind.CompositeSnapshot;
import com.openggf.game.session.SessionManager;
import com.openggf.game.soniccd.CdDiscDataSource;
import com.openggf.game.soniccd.CdStagePayload;
import com.openggf.game.soniccd.CdTestMedia;
import com.openggf.game.soniccd.SonicCdGameModule;
import com.openggf.game.soniccd.SonicCdZoneRegistry;
import com.openggf.game.soniccd.level.CdLevel;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.tests.HeadlessTestRunner;
import com.openggf.tools.HeadlessGameBoot;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Stardust Speedway's Hotaru family (objects/r7/hotaru.asm) links the spawner, its two fireflies and their sparks by
 * slot address only. A firefly that rises away (loc_20E09E) or leaves the range (loc_20E0AA) retires while the
 * spawner keeps running, and an ordinary capture must still succeed. Restoring a capture taken mid-patrol and one
 * taken during the electric phase must rebuild the fireflies and sparks under their spawner with the same motion,
 * routines and collision on every repeated restore.
 */
class TestSszHotaruRewind {
    private static final int LIMIT = 900;

    @Test
    void familySurvivesRetirementCapturesAndRepeatedRestores() throws Exception {
        try (var disc = CdDiscDataSource.open(CdTestMedia.usaCue());
             var boot = new HeadlessGameBoot(320, 224)) {
            var payload = CdStagePayload.R72A;
            boot.boot(disc, new SonicCdGameModule(), SonicCdZoneRegistry.zoneIndex(payload),
                    SonicCdZoneRegistry.actIndex(payload));
            var camera = GameServices.camera();
            AbstractPlayableSprite sonic = camera.getFocusedSprite();
            var level = (CdLevel) GameServices.level().getCurrentLevel();
            var objects = GameServices.level().getObjectManager();
            var runner = new HeadlessTestRunner(sonic);
            for (int i = 0; i < 240 && level.flags().ctrlLocked; i++) runner.stepIdleFrames(1);

            // A fast pair (subtype bit 0 clear) sparks; row 8 of word_20E33A puts the minus firefly in wake range.
            var spawn = level.getObjects().stream()
                    .filter(o -> o.objectId() == ObjHotaru.ID && (o.subtype() & 1) == 0 && (o.subtype() & 0xC) == 8)
                    .findFirst().orElseThrow();
            int[] pin = {spawn.x(), spawn.y()};
            pinPlayer(sonic, pin);
            camera.updatePosition(true);
            objects.reset(camera.getX());

            var rewind = SessionManager.getCurrentGameplayMode().getRewindRegistry();
            List<String> trace = new ArrayList<>();
            CompositeSnapshot patrolSnapshot = null;
            int patrolFrame = -1;
            CompositeSnapshot sparkSnapshot = null;
            int sparkFrame = -1;
            boolean sawPair = false;
            boolean sawRetirementWithLiveSpawner = false;
            for (int frame = 0; frame < LIMIT; frame++) {
                step(runner, sonic, pin);
                String row = family(objects.getActiveObjects());
                trace.add(row);
                var snapshot = rewind.capture();                    // every ordinary capture must succeed
                long fireflies = count(objects.getActiveObjects(), ObjHotaruFirefly.class);
                long sparks = count(objects.getActiveObjects(), ObjHotaruSpark.class);
                if (fireflies == 2 && patrolSnapshot == null) {
                    patrolSnapshot = snapshot;
                    patrolFrame = frame;
                    sawPair = true;
                }
                if (sparks > 0 && sparkSnapshot == null) {
                    sparkSnapshot = snapshot;
                    sparkFrame = frame;
                }
                var spawner = spawner(objects.getActiveObjects());
                if (sawPair && fireflies < 2 && spawner != null) sawRetirementWithLiveSpawner = true;
                if (sawPair && fireflies == 0 && spawner == null && sparks == 0) break;
            }
            assertTrue(sawPair, "the spawner released its pair");
            assertTrue(sparkFrame > patrolFrame, "the fast pair reached its electric phase");
            assertTrue(sawRetirementWithLiveSpawner, "a firefly retired while its spawner still ran");
            int end = trace.size();

            CompositeSnapshot[] snapshots = {patrolSnapshot, sparkSnapshot};
            int[] frames = {patrolFrame, sparkFrame};
            for (int k = 0; k < snapshots.length; k++) {
                int from = frames[k];
                for (int pass = 0; pass < 3; pass++) {
                    rewind.restore(snapshots[k]);
                    assertEquals(trace.get(from), family(objects.getActiveObjects()),
                            "restored family at frame " + from + " pass " + pass);
                    for (int frame = from + 1; frame < end; frame++) {
                        step(runner, sonic, pin);
                        assertEquals(trace.get(frame), family(objects.getActiveObjects()),
                                "frame " + frame + " after restoring " + from + " pass " + pass);
                        rewind.capture();
                    }
                }
            }
            assertFalse(trace.isEmpty());
        }
    }

    private static void step(HeadlessTestRunner runner, AbstractPlayableSprite sonic, int[] pin) {
        pinPlayer(sonic, pin);
        runner.stepIdleFrames(1);
    }

    /** Hold the player at the spawner, unhurt, so the pair wakes, flies to the screen centre and sparks. */
    private static void pinPlayer(AbstractPlayableSprite sonic, int[] pin) {
        sonic.setCentreX((short) pin[0]);
        sonic.setCentreY((short) pin[1]);
        sonic.setXSpeed((short) 0);
        sonic.setYSpeed((short) 0);
        sonic.setGSpeed((short) 0);
        sonic.setInvulnerableFrames(0x78);
    }

    private static long count(java.util.Collection<? extends Object> active, Class<?> type) {
        return active.stream().filter(type::isInstance)
                .filter(o -> !((AbstractObjectInstance) o).isDestroyed()).count();
    }

    private static ObjHotaru spawner(java.util.Collection<? extends Object> active) {
        return active.stream().filter(ObjHotaru.class::isInstance).map(ObjHotaru.class::cast)
                .filter(o -> !o.isDestroyed()).findFirst().orElse(null);
    }

    /** Slot, position, routine and collision of every live Hotaru object, and the spawner's pointer slots. */
    private static String family(java.util.Collection<? extends Object> active) {
        StringBuilder row = new StringBuilder();
        active.stream()
                .filter(o -> o instanceof ObjHotaru || o instanceof ObjHotaruFirefly || o instanceof ObjHotaruSpark)
                .map(AbstractObjectInstance.class::cast)
                .filter(o -> !o.isDestroyed())
                .sorted(Comparator.comparingInt(AbstractObjectInstance::getSlotIndex))
                .forEach(o -> {
                    row.append(o.getClass().getSimpleName()).append('@').append(o.getSlotIndex())
                            .append(' ').append(Integer.toHexString(o.getX())).append(',')
                            .append(Integer.toHexString(o.getY()));
                    if (o instanceof ObjHotaru h) {
                        row.append(" r").append(h.routine()).append(" p").append(h.plusSlot)
                                .append(" m").append(h.minusSlot);
                    } else if (o instanceof ObjHotaruFirefly f) {
                        row.append(" r").append(f.routine()).append(" c").append(Integer.toHexString(f.getCollisionFlags()));
                    } else if (o instanceof ObjHotaruSpark s) {
                        row.append(" c").append(Integer.toHexString(s.getCollisionFlags()));
                    }
                    row.append("; ");
                });
        return row.toString();
    }
}
