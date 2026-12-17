package com.openggf.game.sonic3k.objects.bosses;

import com.openggf.camera.Camera;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.game.GameStateManager;
import com.openggf.game.rewind.RewindRegistry;
import com.openggf.game.sonic3k.Sonic3kGameModule;
import com.openggf.game.sonic3k.constants.Sonic3kObjectIds;
import com.openggf.game.sonic3k.objects.Sonic3kObjectRegistry;
import com.openggf.level.WaterSystem;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectInstance;
import com.openggf.level.objects.ObjectManager;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.TestObjectServices;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Obj_HCZEndBoss and Obj_ICZEndBoss hold sub_85D6A/loc_85CA4 progress
 * (approach side, per-axis lock, music wait) across many dispatches
 * (sonic3k.asm:180609-180664). A destructive restore recreates the boss, so
 * that progress must travel with the snapshot: a reset gate has no rectangle,
 * reports complete on its first dispatch, and lets the boss enter its main
 * routine early (HCZ: a second HCZEndBoss_Init child set; ICZ: the arena
 * without the lock or the boss music).
 */
class TestS3kEndBossCameraGateRewind {
    private final Camera camera = new Camera(SonicConfigurationService.createStandalone());
    private final GameStateManager gameState = new GameStateManager();
    private final RewindRegistry rewind = new RewindRegistry();
    private final List<String> audio = new ArrayList<>();
    private final TestObjectServices services = new TestObjectServices() {
        @Override public void playMusic(int musicId) { audio.add("music:" + musicId); }
        @Override public void fadeOutMusic() { audio.add("fade"); }
    };
    private ObjectManager objects;
    private Function<Integer, int[]> cameraScript;
    private Class<? extends AbstractObjectInstance> bossType;
    private int tick;

    @AfterEach
    void clearBounds() {
        AbstractObjectInstance.resetCameraBoundsForTests();
    }

    @Test
    void hczPartlyClosedGateSurvivesRecreatingRestore() {
        setUpHcz();
        stepTo(80);
        // Partly closed: Y locked to the rectangle, X still following, the
        // 120-pass music wait pending and HCZEndBoss_Init not yet reached.
        assertEquals(0x738, camera.getMinY());
        assertEquals(0x3F80, camera.getMinX() & 0xFFFF);
        assertFalse(audio.stream().anyMatch(a -> a.startsWith("music:")));
        assertEquals(0, count(HczEndBossRobotnikShip.class));
        assertBranchesMatch(260);
        stepTo(260);
        assertChildSet();
    }

    @Test
    void hczCompletedGateDoesNotRerunInitAfterRecreatingRestore() {
        setUpHcz();
        // Post-entry: HCZEndBoss_Init has allocated one child set.
        stepTo(160);
        assertChildSet();
        assertEquals(0x4000, camera.getMinX() & 0xFFFF);
        assertEquals(0x4050, camera.getMaxX() & 0xFFFF);
        assertBranchesMatch(260);
        stepTo(260);
        assertChildSet();
    }

    @Test
    void iczPartlyClosedGateSurvivesRecreatingRestore() {
        setUpIcz();
        stepTo(80);
        assertEquals(0x5F8, camera.getMinY());
        assertEquals(0x4350, camera.getMinX() & 0xFFFF);
        assertFalse(audio.stream().anyMatch(a -> a.startsWith("music:")));
        assertFalse(icz().isArenaGateCompleteForTesting());
        assertBranchesMatch(260);
    }

    @Test
    void iczCompletedGateSurvivesRecreatingRestore() {
        setUpIcz();
        stepTo(180);
        // Post-entry: loc_71C36 has run and the descent routine owns the boss.
        assertTrue(icz().isArenaGateCompleteForTesting());
        assertTrue(icz().getState().routine >= 2);
        assertEquals(0x4390, camera.getMinX() & 0xFFFF);
        assertEquals(0x4390, camera.getMaxX() & 0xFFFF);
        assertBranchesMatch(260);
    }

    private void setUpHcz() {
        // Sonic/Tails rectangle (word_6AE96): Y 0x738, X 0x4000-0x4050. The
        // camera arrives from above-left, so loc_85CA4 ratchets min Y/X up to it.
        setUp(HczEndBossInstance.class, new ObjectSpawn(0x4028, 0x6A0, Sonic3kObjectIds.HCZ_END_BOSS, 0, 0, false, 0),
                t -> new int[] {
                        t < 100 ? 0x3F80 : Math.min(0x3F80 + (t - 100) * 4, 0x4000),
                        Math.min(0x700 + t, 0x738)},
                0x780);
    }

    private void setUpIcz() {
        // ICZ rectangle collapses to X 0x4390 / Y 0x5F8; approach from above-left.
        setUp(IczEndBossInstance.class, new ObjectSpawn(0x4400, 0x580, Sonic3kObjectIds.ICZ_END_BOSS, 0, 0, false, 0),
                t -> new int[] {
                        t < 100 ? 0x4350 : Math.min(0x4350 + (t - 100) * 2, 0x4390),
                        Math.min(0x5C0 + t, 0x5F8)},
                -1);
    }

    private void setUp(Class<? extends AbstractObjectInstance> type, ObjectSpawn spawn,
                       Function<Integer, int[]> script, int waterY) {
        bossType = type;
        cameraScript = script;
        var config = SonicConfigurationService.createStandalone();
        services.withGameModule(new Sonic3kGameModule()).withGameState(gameState)
                .withCamera(camera).withConfiguration(config);
        if (waterY >= 0) {
            services.withWaterSystem(new WaterSystem() {
                @Override public boolean hasWater(int zoneId, int actId) { return true; }
                @Override public int getWaterLevelY(int zoneId, int actId) { return waterY; }
            });
        }
        objects = new ObjectManager(List.of(), new Sonic3kObjectRegistry(), 0, null, null, null, camera, services);
        services.withDirectObjectManager(objects);
        objects.enableExecThenLoadPlacement();
        objects.enforceSlotLimit();
        // Destructive restore: the boss is reconstructed, never patched in place.
        objects.setRewindInPlaceRestoreEnabledForTest(false);
        applyCamera(0);
        objects.reset(camera.getX());
        rewind.register(objects.rewindSnapshottable());
        rewind.register(camera);
        rewind.register(services.rng());
        objects.createDynamicObjectAtSlot(() -> construct(type, spawn), 4);
    }

    private static AbstractObjectInstance construct(Class<? extends AbstractObjectInstance> type, ObjectSpawn spawn) {
        return type == HczEndBossInstance.class ? new HczEndBossInstance(spawn) : new IczEndBossInstance(spawn);
    }

    private void assertBranchesMatch(int endTick) {
        var boss = boss();
        var snapshot = rewind.capture();
        int startTick = tick;
        int audioMark = audio.size();
        List<String> normal = run(endTick);
        rewind.restore(snapshot);
        tick = startTick;
        audio.subList(audioMark, audio.size()).clear();
        assertNotSame(boss, boss(), "the restore must recreate the boss");
        List<String> restored = run(endTick);
        for (int i = 0; i < normal.size(); i++) {
            assertEquals(normal.get(i), restored.get(i), "first divergence after restore at tick " + (startTick + i + 1));
        }
        rewind.restore(snapshot);
        tick = startTick;
        audio.subList(audioMark, audio.size()).clear();
    }

    private List<String> run(int endTick) {
        List<String> frames = new ArrayList<>();
        while (tick < endTick) {
            int mark = audio.size();
            step();
            var boss = boss();
            frames.add(String.format("y=%d x=%d minX=%04X maxX=%04X minY=%04X maxY=%04X r=%d %s audio=%s %s",
                    boss.getY(), boss.getX(),
                    camera.getMinX() & 0xFFFF, camera.getMaxX() & 0xFFFF,
                    camera.getMinY() & 0xFFFF, camera.getMaxY() & 0xFFFF,
                    ((com.openggf.level.objects.boss.AbstractBossInstance) boss).getState().routine,
                    census(), audio.subList(mark, audio.size()), services.rng().getSeed()));
        }
        return frames;
    }

    private void assertChildSet() {
        assertEquals(1, count(HczEndBossInstance.class));
        assertEquals(1, count(HczEndBossRobotnikShip.class));
        assertEquals(3, count(HczEndBossBlade.class));
        assertEquals(1, count(HczEndBossLowerHousing.class));
        assertEquals(1, count(HczEndBossTurbine.class));
        assertEquals(1, count(HczEndBossRobotnikHead.class));
    }

    private IczEndBossInstance icz() {
        return (IczEndBossInstance) boss();
    }

    private String census() {
        Map<String, Integer> counts = new TreeMap<>();
        for (ObjectInstance object : objects.getActiveObjects()) {
            counts.merge(object.getClass().getSimpleName(), 1, Integer::sum);
        }
        return counts.toString();
    }

    private int count(Class<? extends AbstractObjectInstance> type) {
        return objects.activeObjectsOfType(type).size();
    }

    private AbstractObjectInstance boss() {
        var live = objects.activeObjectsOfType(bossType);
        assertEquals(1, live.size(), bossType.getSimpleName());
        return live.getFirst();
    }

    private void stepTo(int target) {
        while (tick < target) step();
    }

    private void applyCamera(int t) {
        int[] xy = cameraScript.apply(t);
        camera.setX((short) xy[0]);
        camera.setY((short) xy[1]);
    }

    private void step() {
        applyCamera(tick + 1);
        objects.update(camera.getX(), null, List.of(), ++tick, false);
    }
}
