package com.openggf.game.rewind;

import com.openggf.audio.AudioManager;
import com.openggf.camera.Camera;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.game.GameStateManager;
import com.openggf.game.LevelGamestate;
import com.openggf.game.LevelState;
import com.openggf.game.sonic3k.Sonic3kGameModule;
import com.openggf.game.sonic3k.constants.Sonic3kObjectIds;
import com.openggf.game.sonic3k.objects.Sonic3kObjectRegistry;
import com.openggf.game.sonic3k.objects.bosses.CnzEndBossInstance;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectInstance;
import com.openggf.level.objects.ObjectManager;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.TestObjectServices;
import com.openggf.level.objects.TouchResponseProvider;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;

/**
 * Destructive rewind of the production CNZ end boss graph. At each live phase
 * the graph is captured, run forward as the reference, deleted outright, then
 * restored. The rebuilt graph must match the captured slots, positions and
 * touch contacts, and must replay the same frames, RNG and camera bounds.
 */
// The defeat phase allocates S3kBossExplosionChild, whose frames are ROM AniRaw data.
@RequiresRom(SonicGame.SONIC_3K)
class TestS3kCnzEndBossGraphRewind {
    private static final String P = "CnzEndBoss";
    private final Camera camera = new Camera(SonicConfigurationService.createStandalone());
    private final TestObjectServices services = new TestObjectServices() {
        private final LevelState timer = new LevelGamestate();
        @Override public LevelState levelGamestate() { return timer; }
    };
    private final RewindRegistry rewind = new RewindRegistry();
    private ObjectManager objects;
    private int pass;

    @BeforeEach
    void setup() {
        services.withGameModule(new Sonic3kGameModule()).withGameState(new GameStateManager())
                .withCamera(camera).withAudioManager(mock(AudioManager.class));
        objects = new ObjectManager(List.of(), new Sonic3kObjectRegistry(), 0, null, null, null, camera, services);
        services.withDirectObjectManager(objects);
        objects.enableExecThenLoadPlacement();
        objects.enforceSlotLimit();
        camera.setX((short) 0x45C0);
        camera.setY((short) 0x240);
        camera.setMinY((short) 0x240);
        camera.setMaxX((short) 0x47E0);
        objects.reset(camera.getX());
        rewind.register(objects.rewindSnapshottable());
        rewind.register(services.rng());
        rewind.register(camera);
        rewind.register(services.gameState());
    }

    @AfterEach
    void clearBounds() {
        AbstractObjectInstance.resetCameraBoundsForTests();
    }

    @Test
    void productionGraphRebuildsAfterDestructiveRestoreAtEachLivePhase() throws Exception {
        var spawn = new ObjectSpawn(0x4660, 0x290, Sonic3kObjectIds.CNZ_END_BOSS, 0, 0, false, 0);
        var boss = objects.createDynamicObjectAtSlot(() -> new CnzEndBossInstance(spawn), 5);
        // Enter after the camera gate: loc_6E4F2 allocates ship, magnet and four
        // arms; the ship's first pass adds the head.
        setRoutine(boss, "INIT");
        step(2);
        setRoutine(boss, "CHARGE");
        field(boss, "routineTimer").setInt(boss, 1);
        step(4);
        assertFamilies("ArmChild", 4, "FieldChild", 6, "MagnetChild", 1,
                "RobotnikShipChild", 1, "RobotnikHeadChild", 1);
        assertTrue(liveOf("FieldChild").stream().allMatch(
                ObjectInstance::publishesTouchResponseListEntryThisFrame), "charge lobes touch");
        checkpoint("charge", 12, "ArmChild", "FieldChild", "MagnetChild",
                "RobotnikShipChild", "RobotnikHeadChild");

        boss = objects.activeObjectsOfType(CnzEndBossInstance.class).getFirst();
        services.gameState().setCurrentBossId(Sonic3kObjectIds.CNZ_END_BOSS);
        boss.collapseToFinalHit();
        boss.onPlayerAttack(null, null);
        step(58);
        assertFamilies("ExplosionControllerChild", 1, "MagnetChild", 1, "ArmChild", 4);
        // Crosses loc_6E6C6's scatter: magnet retires, arms scatter, ship rises.
        checkpoint("defeat scatter", 16, "ExplosionControllerChild", "MagnetChild",
                "ArmChild", "FieldChild", "RobotnikShipChild", "RobotnikHeadChild");
        assertFamilies("MagnetChild", 0, "RobotnikFlameChild", 1);

        step(115);
        assertFamilies("BoundaryController", 1, "RobotnikFlameChild", 1,
                "ExplosionControllerChild", 1, "RobotnikShipChild", 1);
        checkpoint("escape", 12, "BoundaryController", "RobotnikFlameChild",
                "ExplosionControllerChild", "RobotnikShipChild", "RobotnikHeadChild");
    }

    private void checkpoint(String phase, int frames, String... rebuilt) {
        Set<ObjectInstance> captured = Collections.newSetFromMap(new IdentityHashMap<>());
        captured.addAll(objects.getActiveObjects());
        var snapshot = rewind.capture();
        int start = pass;
        List<String> reference = new ArrayList<>(List.of(fingerprint()));
        for (int i = 0; i < frames; i++) {
            step(1);
            reference.add(fingerprint());
        }
        for (ObjectInstance object : List.copyOf(objects.getActiveObjects())) {
            if (object.getClass().getSimpleName().startsWith(P)) objects.removeDynamicObject(object);
        }
        assertTrue(liveOf("").isEmpty(), phase + ": the graph is gone before restore");
        rewind.restore(snapshot);
        pass = start;
        assertEquals(reference.get(0), fingerprint(), phase + ": rebuilt graph");
        for (String family : rebuilt) {
            List<ObjectInstance> live = liveOf(family);
            assertFalse(live.isEmpty(), phase + ": " + family + " rebuilt");
            assertTrue(live.stream().noneMatch(captured::contains), phase + ": " + family + " is fresh");
        }
        for (int i = 1; i <= frames; i++) {
            step(1);
            assertEquals(reference.get(i), fingerprint(), phase + ": replay +" + i);
        }
    }

    /** Slot, class, position and touch contact of every live object, plus shared state. */
    private String fingerprint() {
        var out = new StringBuilder();
        out.append("rng=").append(services.rng().getSeed())
                .append(" cam=").append(camera.getMinX()).append(',').append(camera.getMaxX())
                .append(',').append(camera.getMinY()).append(',').append(camera.getMaxY())
                .append(" boss=").append(services.gameState().getCurrentBossId()).append('\n');
        objects.getActiveObjects().stream().filter(o -> !o.isDestroyed())
                .sorted(Comparator.comparingInt(TestS3kCnzEndBossGraphRewind::slot))
                .forEach(o -> {
                    out.append(slot(o)).append(' ').append(o.getClass().getSimpleName())
                            .append(" @").append(o.getX()).append(',').append(o.getY());
                    if (o instanceof TouchResponseProvider touch) {
                        out.append(" touch=").append(o.publishesTouchResponseListEntryThisFrame());
                        for (var region : touch.getMultiTouchRegions()) {
                            out.append(' ').append(region.x()).append(',').append(region.y())
                                    .append(':').append(region.collisionFlags());
                        }
                    }
                    out.append('\n');
                });
        return out.toString();
    }

    private void assertFamilies(Object... expected) {
        for (int i = 0; i < expected.length; i += 2) {
            assertEquals(expected[i + 1], liveOf((String) expected[i]).size(), "live " + expected[i]);
        }
    }

    private List<ObjectInstance> liveOf(String family) {
        return objects.getActiveObjects().stream().filter(o -> !o.isDestroyed())
                .filter(o -> o.getClass().getSimpleName().startsWith(P + family))
                .filter(o -> !(o instanceof CnzEndBossInstance) || family.isEmpty())
                .toList();
    }

    private static int slot(ObjectInstance object) {
        return object instanceof AbstractObjectInstance a ? a.getSlotIndex() : Integer.MAX_VALUE;
    }

    private void step(int count) {
        for (int i = 0; i < count; i++) objects.update(camera.getX(), null, List.of(), pass++, false);
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private static void setRoutine(Object target, String constant) throws Exception {
        Field routine = field(target, "routine");
        routine.set(target, Enum.valueOf((Class<? extends Enum>) routine.getType(), constant));
    }

    private static Field field(Object target, String name) throws NoSuchFieldException {
        Field field = target.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }
}
