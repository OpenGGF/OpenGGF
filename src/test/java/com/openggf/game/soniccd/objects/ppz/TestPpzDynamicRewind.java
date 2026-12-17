package com.openggf.game.soniccd.objects.ppz;

import com.openggf.game.GameServices;
import com.openggf.game.rewind.RewindSnapshotDiff;
import com.openggf.game.session.SessionManager;
import com.openggf.game.soniccd.CdDiscDataSource;
import com.openggf.game.soniccd.CdStagePayload;
import com.openggf.game.soniccd.CdTestMedia;
import com.openggf.game.soniccd.SonicCdGameModule;
import com.openggf.game.soniccd.SonicCdZoneRegistry;
import com.openggf.game.soniccd.level.CdLevel;
import com.openggf.game.soniccd.objects.common.CdAnimator;
import com.openggf.game.soniccd.objects.common.CdObject;
import com.openggf.level.objects.ObjectInstance;
import com.openggf.level.objects.ObjectManager;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.tests.HeadlessTestRunner;
import com.openggf.tools.HeadlessGameBoot;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Predicate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Dynamic Palmtree Panic objects survive a registry restore that recreates every actor (in-place reuse off):
 * the collapsing platform's pieces ({@code ObjCollapsePlatform_BreakUp_*}) and Tamabboh's missiles
 * ({@code ObjTamabboh_Fire}), both admitted by their real stage spawners in R11B. Each checkpoint compares the
 * forward run with the restored replay frame by frame, for every piece and missile field (routine, delay, solid
 * flag, fall speed, subpixels, animation cursor) and the player's position, subpixels, speeds and standing state,
 * then requires the whole world capture to match.
 */
class TestPpzDynamicRewind {
    private static final int WINDOW = 24;
    private static final Set<String> GAMEPLAY_KEYS =
            Set.of("object-manager", "solid-execution", "sprites", "collision-system", "camera", "gamerng");
    /**
     * World entries this check does not judge: CdPcmDriver$Track has no value equality, so the audio diff reports
     * every track by identity, and the palette cycle colours and palette owners are restored by their own owners.
     * Neither depends on a piece or a missile.
     */
    private static final Set<String> OUTSIDE_THESE_OBJECTS =
            Set.of("soniccd-subcpu-audio", "palette-colors", "palette-ownership");

    @Test
    void collapsingPiecesAndMissilesSurviveForcedRegistryRestores() throws Exception {
        try (var disc = CdDiscDataSource.open(CdTestMedia.usaCue());
             var boot = new HeadlessGameBoot(320, 224)) {
            var payload = CdStagePayload.R11B;
            boot.boot(disc, new SonicCdGameModule(), SonicCdZoneRegistry.zoneIndex(payload),
                    SonicCdZoneRegistry.actIndex(payload));
            var camera = GameServices.camera();
            var sonic = camera.getFocusedSprite();
            var level = (CdLevel) GameServices.level().getCurrentLevel();
            var runner = new HeadlessTestRunner(sonic);
            for (int i = 0; i < 240 && level.flags().ctrlLocked; i++) runner.stepIdleFrames(1);
            assertFalse(level.flags().ctrlLocked);
            ObjectManager manager = GameServices.level().getObjectManager();
            manager.setRewindInPlaceRestoreEnabledForTest(false);

            // Tamabboh fires once the player is inside its $50 box (ObjTamabboh_CheckInRange).
            ObjectSpawn tamabboh = level.getObjects().stream()
                    .filter(s -> s.objectId() == 0x22 && s.subtype() == 0).findFirst().orElseThrow();
            teleport(sonic, tamabboh.x() + 0x30, tamabboh.y() - 0x20);
            int frames = 0;
            while (count(manager, o -> o instanceof ObjTamabbohMissile) < 2 && frames++ < 180) runner.stepIdleFrames(1);
            assertEquals(2, count(manager, o -> o instanceof ObjTamabbohMissile), "Tamabboh fired");
            // Routine 0 (direction only in oVar3F), then mid-flight with live subpixels.
            checkpoint(runner, manager, sonic, "missiles at birth");
            runner.stepIdleFrames(6);
            checkpoint(runner, manager, sonic, "missiles in flight");

            // A multi-row platform: the player lands on it, it breaks into delayed pieces and then they fall.
            ObjectSpawn platform = level.getObjects().stream()
                    .filter(s -> s.objectId() == 0x20 && (s.subtype() & 0x80) == 0).findFirst().orElseThrow();
            teleport(sonic, platform.x(), platform.y() - 0x40);
            frames = 0;
            while (count(manager, TestPpzDynamicRewind::isPiece) == 0 && frames++ < 120) runner.stepIdleFrames(1);
            assertTrue(count(manager, TestPpzDynamicRewind::isPiece) > 0, "the platform broke up");
            checkpoint(runner, manager, sonic, "pieces just broken");
            runner.stepIdleFrames(2);
            assertTrue(sonic.isOnObject(), "the player stands on a delaying top piece");
            checkpoint(runner, manager, sonic, "player riding a delaying piece");
            frames = 0;
            while (manager.getActiveObjects().stream().noneMatch(o -> isPiece(o) && intField(o, "routine") == 6)
                    && frames++ < 120) {
                runner.stepIdleFrames(1);
            }
            checkpoint(runner, manager, sonic, "pieces delaying and falling");
            runner.stepIdleFrames(8);
            assertTrue(manager.getActiveObjects().stream().anyMatch(o -> isPiece(o) && intField(o, "ySub") != 0),
                    "a falling piece carries a subpixel");
            checkpoint(runner, manager, sonic, "pieces falling");
        }
    }

    private static void checkpoint(HeadlessTestRunner runner, ObjectManager manager, AbstractPlayableSprite sonic,
                                   String label) {
        var world = SessionManager.getCurrentGameplayMode().getRewindRegistry();
        var baseline = world.capture();
        List<ObjectInstance> before = tracked(manager);
        assertFalse(before.isEmpty(), label + ": nothing to restore");
        String atCapture = state(manager, sonic);
        List<String> forward = run(runner, manager, sonic);
        var expected = world.capture();

        world.restore(baseline);
        List<ObjectInstance> after = tracked(manager);
        assertEquals(before.size(), after.size(), label + ": dynamic objects lost by the restore");
        Map<ObjectInstance, Boolean> old = new IdentityHashMap<>();
        before.forEach(o -> old.put(o, true));
        for (ObjectInstance o : after) assertFalse(old.containsKey(o), label + ": reused " + o);
        assertNotSame(before.get(0), after.get(0));
        assertEquals(atCapture, state(manager, sonic), label + ": restored state");
        List<String> replay = run(runner, manager, sonic);
        for (int i = 0; i < WINDOW; i++) assertEquals(forward.get(i), replay.get(i), label + ": frame +" + (i + 1));
        var actual = world.capture();
        assertEquals(expected.entries().keySet(), actual.entries().keySet());
        assertTrue(expected.entries().keySet().containsAll(GAMEPLAY_KEYS), label + ": missing gameplay owners");
        for (String key : expected.entries().keySet()) {
            if (OUTSIDE_THESE_OBJECTS.contains(key)) continue;
            var diff = RewindSnapshotDiff.diffKey(key, expected.get(key), actual.get(key));
            assertTrue(diff.isEmpty(), () -> label + " " + key + " " + diff);
        }
    }

    private static List<String> run(HeadlessTestRunner runner, ObjectManager manager, AbstractPlayableSprite sonic) {
        List<String> rows = new ArrayList<>();
        for (int i = 0; i < WINDOW; i++) {
            runner.stepIdleFrames(1);
            rows.add(state(manager, sonic));
        }
        return rows;
    }

    private static void teleport(AbstractPlayableSprite sonic, int x, int y) {
        sonic.setCentreX((short) x);
        sonic.setCentreY((short) y);
        sonic.setXSpeed((short) 0);
        sonic.setGSpeed((short) 0);
        sonic.setYSpeed((short) 0x100);
        sonic.setAir(true);
        var camera = GameServices.camera();
        camera.updatePosition(true);
        GameServices.level().getObjectManager().reset(camera.getX());
    }

    private static boolean isPiece(ObjectInstance o) {
        return o instanceof ObjCollapsePlatform p && p.isPiece();
    }

    private static List<ObjectInstance> tracked(ObjectManager manager) {
        return manager.getActiveObjects().stream()
                .filter(o -> isPiece(o) || o instanceof ObjTamabbohMissile)
                .filter(o -> !o.isDestroyed()).toList();
    }

    private static long count(ObjectManager manager, Predicate<ObjectInstance> test) {
        return tracked(manager).stream().filter(test).count();
    }

    /** Every captured field of each live piece and missile, sorted by slot, and the player's motion state. */
    private static String state(ObjectManager manager, AbstractPlayableSprite sonic) {
        StringBuilder out = new StringBuilder();
        out.append(String.format("player %04X:%02X %04X:%02X xs=%d ys=%d gs=%d air=%b onObject=%b%n",
                sonic.getCentreX() & 0xFFFF, sonic.getXSubpixelRaw(), sonic.getCentreY() & 0xFFFF,
                sonic.getYSubpixelRaw(), sonic.getXSpeed(), sonic.getYSpeed(), sonic.getGSpeed(), sonic.getAir(),
                sonic.isOnObject()));
        tracked(manager).stream().sorted(Comparator.comparingInt(o -> ((CdObject) o).getSlotIndex()))
                .forEach(o -> out.append(((CdObject) o).getSlotIndex()).append(' ')
                        .append(o.getClass().getSimpleName()).append(' ').append(fields(o)).append('\n'));
        return out.toString();
    }

    private static Map<String, Object> fields(Object o) {
        Map<String, Object> values = new TreeMap<>();
        for (Class<?> c = o.getClass(); c != CdObject.class.getSuperclass(); c = c.getSuperclass()) {
            for (Field f : c.getDeclaredFields()) {
                if (Modifier.isStatic(f.getModifiers())) continue;
                f.setAccessible(true);
                try {
                    Object v = f.get(o);
                    if (v instanceof CdAnimator.StageRewind rewind) v = rewind.captureRewindStateValue();
                    else if (v instanceof CdAnimator) continue;  // read through its StageRewind
                    else if (v != null && !(v instanceof Number || v instanceof Boolean || v instanceof String
                            || v instanceof Enum<?>)) continue;
                    values.put(c.getSimpleName() + "." + f.getName(), v);
                } catch (IllegalAccessException e) {
                    throw new IllegalStateException(e);
                }
            }
        }
        return values;
    }

    private static int intField(Object o, String name) {
        try {
            Field f = o.getClass().getDeclaredField(name);
            f.setAccessible(true);
            return f.getInt(o);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }
}
