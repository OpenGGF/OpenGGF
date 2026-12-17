package com.openggf.game.soniccd.objects.mmz;

import com.openggf.game.GameServices;
import com.openggf.game.session.SessionManager;
import com.openggf.game.soniccd.CdDiscDataSource;
import com.openggf.game.soniccd.CdStagePayload;
import com.openggf.game.soniccd.CdTestMedia;
import com.openggf.game.soniccd.SonicCdGameModule;
import com.openggf.game.soniccd.SonicCdZoneRegistry;
import com.openggf.game.soniccd.level.CdLevel;
import com.openggf.game.soniccd.objects.shared.ObjMmzTubeDoor;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectInstance;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.tests.HeadlessTestRunner;
import com.openggf.tools.HeadlessGameBoot;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Metallic Madness children allocated by a routine keep native slot links through capture and full rebuilds. */
class TestMmzChildRewindOwnership {
    @Test
    void scarabBeetleShellAndMonitorAreRebuiltInTheirSlotsByADestructiveRestore() throws Exception {
        try (var disc = CdDiscDataSource.open(CdTestMedia.usaCue());
             var boot = new HeadlessGameBoot(320, 224)) {
            var runner = bootStage(boot, disc, CdStagePayload.R81A);
            ObjectSpawn entry = activateScarabWithMonitor(runner);
            List<String> before = describe(MmzScarabBody.class, MmzScarabShell.class, MmzScarabItem.class);
            List<String> later = rebuildAndReplay(runner, 24, MmzScarabBody.class, MmzScarabShell.class, MmzScarabItem.class);
            assertEquals(before, describe(MmzScarabBody.class, MmzScarabShell.class, MmzScarabItem.class));
            runner.stepIdleFrames(24);
            assertEquals(later, describe(MmzScarabBody.class, MmzScarabShell.class, MmzScarabItem.class));
            assertTrue(scarab(entry).body() != null && scarab(entry).item() != null, "restored links resolve to the rebuilt parts");
        }
    }

    @Test
    void scarabSpawnerHoldsOnlyTheSlotStateOfABeetleThatLeft() throws Exception {
        try (var disc = CdDiscDataSource.open(CdTestMedia.usaCue());
             var boot = new HeadlessGameBoot(320, 224)) {
            var runner = bootStage(boot, disc, CdStagePayload.R81A);
            ObjectSpawn entry = activateScarabWithMonitor(runner);

            // CheckObjectDespawn removes the beetle and its monitor after the spawner's routine 4 in the same pass
            // (objects/r8/scarab.asm:204-213, :554-561); the spawner reads their slots on its next turn.
            MmzScarab spawner = scarab(entry);
            var sonic = GameServices.camera().getFocusedSprite();
            sonic.setCentreX((short) (spawner.getX() + 0x300));
            GameServices.camera().updatePosition(true);
            runner.stepIdleFrames(1);
            assertTrue(describe(MmzScarabBody.class, MmzScarabItem.class).isEmpty(), "both parts despawned");
            var rewind = SessionManager.getCurrentGameplayMode().getRewindRegistry();
            var stale = rewind.capture();                                  // previously: MmzScarab#body had no id
            assertNull(spawner.body());
            assertNull(spawner.item());
            assertEquals(4, spawner.routine());
            runner.stepIdleFrames(1);
            assertNull(scarab(entry), "loc_20DE58: both slots cleared, so DespawnObject");
            rewind.restore(stale);
            MmzScarab restored = scarab(entry);
            assertNotNull(restored);
            assertNull(restored.body());
            runner.stepIdleFrames(1);
            assertNull(scarab(entry), "the restored spawner leaves on the same turn");
        }
    }

    @Test
    void buzzsawHandleIsRebuiltInItsSlotByADestructiveRestore() throws Exception {
        try (var disc = CdDiscDataSource.open(CdTestMedia.usaCue());
             var boot = new HeadlessGameBoot(320, 224)) {
            var runner = bootStage(boot, disc, CdStagePayload.R81A);
            approach(runner, layoutEntry(0x27), -0x60, () -> !active(MmzBuzzsaw.Handle.class).isEmpty());
            List<String> before = describe(MmzBuzzsaw.class, MmzBuzzsaw.Handle.class);
            List<String> later = rebuildAndReplay(runner, 40, MmzBuzzsaw.class, MmzBuzzsaw.Handle.class);
            assertEquals(before, describe(MmzBuzzsaw.class, MmzBuzzsaw.Handle.class));
            runner.stepIdleFrames(40);
            assertEquals(later, describe(MmzBuzzsaw.class, MmzBuzzsaw.Handle.class));
        }
    }

    @Test
    void tubeDoorCapAndLeafAreRebuiltInTheirSlotsByADestructiveRestore() throws Exception {
        try (var disc = CdDiscDataSource.open(CdTestMedia.usaCue());
             var boot = new HeadlessGameBoot(320, 224)) {
            var runner = bootStage(boot, disc, CdStagePayload.R82A);
            approach(runner, layoutEntry(0x20), -0x60, () -> active(ObjMmzTubeDoor.class).size() >= 3);
            List<String> before = describe(ObjMmzTubeDoor.class);
            List<String> later = rebuildAndReplay(runner, 16, ObjMmzTubeDoor.class);
            assertEquals(before, describe(ObjMmzTubeDoor.class));
            runner.stepIdleFrames(16);
            assertEquals(later, describe(ObjMmzTubeDoor.class));
        }
    }

    /** A spawner whose oSubtype2 (0-7) also makes the time monitor (loc_20DD3E, objects/r8/scarab.asm:76-98). */
    private static ObjectSpawn activateScarabWithMonitor(HeadlessTestRunner runner) {
        var level = (CdLevel) GameServices.level().getCurrentLevel();
        var entry = level.getObjects().stream()
                .filter(o -> o.objectId() == 0x2F && (level.subtype2(o) & 0xFF) <= 7)
                .findFirst().orElseThrow();
        // From the right, so the seesaw to its left stays unloaded (its parts have no rebuild hook of their own).
        approach(runner, entry, 0xD0, () -> scarab(entry) != null && scarab(entry).body() != null);
        assertNotNull(scarab(entry).item(), "the time monitor rides the beetle");
        assertEquals(3, describe(MmzScarabBody.class, MmzScarabShell.class, MmzScarabItem.class).size());
        return entry;
    }

    /** Captures, steps, rebuilds every dynamic actor from the snapshot and returns the stepped description. */
    @SafeVarargs
    private static List<String> rebuildAndReplay(HeadlessTestRunner runner, int frames,
                                                 Class<? extends ObjectInstance>... types) {
        var objects = GameServices.level().getObjectManager();
        var rewind = SessionManager.getCurrentGameplayMode().getRewindRegistry();
        var snapshot = rewind.capture();
        runner.stepIdleFrames(frames);
        List<String> later = describe(types);
        objects.setRewindInPlaceRestoreEnabledForTest(false);
        try {
            rewind.restore(snapshot);
        } finally {
            objects.setRewindInPlaceRestoreEnabledForTest(true);
        }
        return later;
    }

    private static void approach(HeadlessTestRunner runner, ObjectSpawn entry, int dx,
                                 java.util.function.BooleanSupplier ready) {
        var camera = GameServices.camera();
        var sonic = camera.getFocusedSprite();
        sonic.setCentreX((short) (entry.x() + dx));
        sonic.setCentreY((short) (entry.y() - 0x20));
        sonic.setXSpeed((short) 0);
        sonic.setYSpeed((short) 0);
        sonic.setGSpeed((short) 0);
        camera.updatePosition(true);
        GameServices.level().getObjectManager().reset(camera.getX());
        for (int i = 0; i < 30 && !ready.getAsBoolean(); i++) runner.stepIdleFrames(1);
        assertTrue(ready.getAsBoolean(), "the object allocated its parts near " + entry);
    }

    private static MmzScarab scarab(ObjectSpawn entry) {
        return active(MmzScarab.class).stream().filter(s -> s.getSpawn() == entry).findFirst().orElse(null);
    }

    private static ObjectSpawn layoutEntry(int id) {
        var level = (CdLevel) GameServices.level().getCurrentLevel();
        return level.getObjects().stream().filter(o -> o.objectId() == id).findFirst().orElseThrow();
    }

    private static <T> List<T> active(Class<T> type) {
        var result = new ArrayList<T>();
        for (var object : GameServices.level().getObjectManager().getActiveObjects()) {
            if (type.isInstance(object) && !object.isDestroyed()) result.add(type.cast(object));
        }
        return result;
    }

    @SafeVarargs
    private static List<String> describe(Class<? extends ObjectInstance>... types) {
        var result = new ArrayList<String>();
        for (var object : GameServices.level().getObjectManager().getActiveObjects()) {
            if (object.isDestroyed() || !(object instanceof AbstractObjectInstance live)) continue;
            for (var type : types) {
                if (type == object.getClass()) {
                    result.add(type.getSimpleName() + "@" + live.getSlotIndex() + " " + live.getX() + "," + live.getY());
                }
            }
        }
        result.sort(null);
        return result;
    }

    private static HeadlessTestRunner bootStage(HeadlessGameBoot boot, CdDiscDataSource disc, CdStagePayload payload)
            throws Exception {
        boot.boot(disc, new SonicCdGameModule(), SonicCdZoneRegistry.zoneIndex(payload),
                SonicCdZoneRegistry.actIndex(payload));
        var sonic = GameServices.camera().getFocusedSprite();
        var level = (CdLevel) GameServices.level().getCurrentLevel();
        var runner = new HeadlessTestRunner(sonic);
        for (int i = 0; i < 240 && level.flags().ctrlLocked; i++) runner.stepIdleFrames(1);
        assertFalse(level.flags().ctrlLocked);
        return runner;
    }
}
