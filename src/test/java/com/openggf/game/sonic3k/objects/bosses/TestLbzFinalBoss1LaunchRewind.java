package com.openggf.game.sonic3k.objects.bosses;

import com.openggf.audio.AudioManager;
import com.openggf.camera.Camera;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.game.GameRng;
import com.openggf.game.PlayableEntity;
import com.openggf.game.rewind.CompositeSnapshot;
import com.openggf.game.rewind.RewindRegistry;
import com.openggf.game.sonic3k.Sonic3kGameModule;
import com.openggf.game.sonic3k.constants.Sonic3kObjectIds;
import com.openggf.game.sonic3k.objects.Sonic3kObjectRegistry;
import com.openggf.level.LevelManager;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectInstance;
import com.openggf.level.objects.NativeSstSlotAccess;
import com.openggf.level.objects.ObjectManager;
import com.openggf.level.objects.ObjectRenderManager;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.TestObjectServices;
import com.openggf.tests.OwnedMocks;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The launch foreground family (engine flames, sequencer, debris, Death Egg
 * miniatures, smoke and puffs) is made by routines, not constructors, and
 * outlives the objects that allocated it. Destructive restores must rebuild
 * every member in its captured slot, linked to its captured boss rather than
 * another live final boss, and replay the launch exactly. The family also
 * outlives the boss itself: loc_72CDA deletes the boss while the miniatures
 * keep flying through the level-freezing fade, and captures there must hold.
 */
class TestLbzFinalBoss1LaunchRewind {
    private static final String FOREGROUND =
            "com.openggf.game.sonic3k.objects.bosses.LbzFinalBoss1Instance$LaunchForegroundChild";

    private final OwnedMocks mocks = new OwnedMocks();
    private final Camera camera = new Camera(SonicConfigurationService.createStandalone());
    private final GameRng rng = new GameRng(GameRng.Flavour.S3K, 0x2A6D365AL);
    private final ObjectManager objects;
    private final RewindRegistry rewind = new RewindRegistry();
    private final LbzFinalBoss1Instance boss = new LbzFinalBoss1Instance(
            new ObjectSpawn(0x4420, 0x0640, Sonic3kObjectIds.LBZ_FINAL_BOSS_1, 0, 0, false, 0));
    private final LbzFinalBoss1Instance decoy = new LbzFinalBoss1Instance(
            new ObjectSpawn(0x4460, 0x0640, Sonic3kObjectIds.LBZ_FINAL_BOSS_1, 0, 0, false, 0));
    private int frame;
    private int fallFrame = Integer.MAX_VALUE;

    TestLbzFinalBoss1LaunchRewind() {
        var render = mocks.mock(ObjectRenderManager.class);
        var level = mocks.mock(LevelManager.class);
        var services = new TestObjectServices() {
            @Override public ObjectRenderManager renderManager() { return render; }
            @Override public LevelManager levelManager() { return level; }
        }.withCamera(camera).withGameModule(new Sonic3kGameModule()).withRng(rng)
                .withAudioManager(mocks.mock(AudioManager.class));
        objects = new ObjectManager(List.of(), new Sonic3kObjectRegistry(), 0, null, null, null, camera, services);
        services.withDirectObjectManager(objects);
        objects.reset(0);
        camera.setX((short) 0x4380);
        camera.setY((short) 0x0600);
        rewind.register(objects.rewindSnapshottable());
        rewind.register(rng);
    }

    @AfterEach
    void releaseMocks() {
        mocks.close();
    }

    private void approachLaunch() {
        // Two live final bosses, as in the native two-boss population. The
        // launching boss sits below the decoy, so a nearest-slot guess for a
        // flame above the decoy would choose the wrong owner.
        objects.addDynamicObjectAtSlot(boss, 4);
        objects.addDynamicObjectAtSlot(decoy, 9);
        for (int i = 0; i < 3; i++) {
            step();
        }
        boss.forceSonicFinalePhaseForTest(LbzFinalBoss1Instance.FinalePhase.AUTOWALK);
    }

    @Test
    void risingTurretAndPilotStayInFrontOfTheRampAfterRestore() {
        objects.addDynamicObjectAtSlot(boss, 4);
        for (int i = 0; i < 3; i++) step();
        var saved = rewind.capture();
        for (int pass = 0; pass < 2; pass++) {
            if (pass == 1) rewind.restore(saved);
            var ship = assertInstanceOf(LbzFinalBoss1Instance.class,
                    NativeSstSlotAccess.currentOwner(objects, 4));
            assertTrue(ship.isHighPriority(), "ship behind the ramp");
            assertEquals(5, ship.getPriorityBucket());
            assertPlaneAndOrder(LbzFinalBoss1Instance.RobotnikHeadChild.class, 1, 5);
            assertPlaneAndOrder(LbzFinalBoss1Instance.TopAttachmentChild.class, 1, 4);
            assertPlaneAndOrder(LbzFinalBoss1Instance.TurretSegmentChild.class, 3, 4);
            assertPlaneAndOrder(LbzFinalBoss1Instance.OrbitingPodChild.class, 1, 6);
            assertPlaneAndOrder(LbzFinalBoss1Instance.LaserHeadChild.class, 4, 3);
            assertPlaneAndOrder(LbzFinalBoss1Instance.GunPodChild.class, 2, 5);
        }
    }

    private void assertPlaneAndOrder(Class<? extends LbzFinalBoss1Instance.BossChild> type,
                                     int count, int bucket) {
        var children = objects.activeObjectsOfType(type);
        assertEquals(count, children.size(), type.getSimpleName());
        for (var child : children) {
            assertTrue(child.isHighPriority(), type.getSimpleName());
            assertEquals(bucket, child.getPriorityBucket(), type.getSimpleName());
        }
    }

    @Test
    void bothFlamesRestoreBeforeTheirFirstExplosion() throws Exception {
        approachLaunch();
        // Dispatch the boss alone. The flames do not read the cartridge's
        // explosion animation until their own turns later in the pass.
        boss.update(frame, null);
        assertEquals(2, classesNamed("EngineFlameChild").size());
        String before = fingerprint();
        var saved = rewind.capture();
        objects.setRewindInPlaceRestoreEnabledForTest(false);
        rewind.restore(saved);
        assertNotSame(boss, NativeSstSlotAccess.currentOwner(objects, 4));
        assertEquals(before, fingerprint());
        assertForegroundOwnedByLaunchingBoss();
    }

    @Test
    @RequiresRom(SonicGame.SONIC_3K)
    void repeatedDestructiveRestoresRebuildTheWholeLaunchFamily() throws Exception {
        approachLaunch();
        step();
        List<String> flames = classesNamed("EngineFlameChild");
        assertEquals(2, flames.size(), "loc_72C3C allocates both engine flames");

        Map<Integer, CompositeSnapshot> captures = new TreeMap<>();
        Map<Integer, String> reference = new TreeMap<>();
        int end = frame + 2000;
        int flameCapture = frame + 0x20;
        int debrisCapture = -1;
        int miniatureCapture = -1;
        fallFrame = end - 0x80;
        int deletedCapture = fallFrame + 0x11;
        while (frame < end) {
            String fingerprint = fingerprint();
            reference.put(frame, fingerprint);
            if (frame == flameCapture) {
                assertEquals(2, classesNamed("EngineFlameChild").size());
                captures.put(frame, rewind.capture());
            }
            if (debrisCapture < 0 && fingerprint.contains("DeathEggExplosionDebrisChild")
                    && fingerprint.contains("ExplosionSequencerChild")
                    && fingerprint.contains("ExplosionShowerChild")) {
                debrisCapture = frame;
                captures.put(frame, rewind.capture());
            }
            if (miniatureCapture < 0 && fingerprint.contains("DeathEggMiniatureChild")
                    && !fingerprint.contains("ExplosionSequencerChild")
                    && fingerprint.contains("DeathEggSmokeChild")
                    && fingerprint.contains("DeathEggSmokePuffChild")) {
                miniatureCapture = frame;
                captures.put(frame, rewind.capture());
            }
            if (frame == fallFrame) {
                assertTrue(fingerprint.contains("boss4=milestones=true,true"),
                        "loc_72CDA follows launch milestone B");
            }
            if (frame == deletedCapture) {
                assertFalse(fingerprint.contains("\n4 LbzFinalBoss1Instance"), "loc_72CDA deleted the boss");
                assertTrue(fingerprint.contains("DeathEggMiniatureChild"), "the miniatures outlive the boss");
                captures.put(frame, rewind.capture());
            }
            step();
        }
        reference.put(frame, fingerprint());
        assertTrue(debrisCapture > flameCapture, "the sequencer must follow the flames");
        assertTrue(miniatureCapture > debrisCapture, "the miniature and smoke must outlive the sequencer");
        assertEquals(4, captures.size());

        for (boolean inPlace : new boolean[] {true, false}) {
            objects.setRewindInPlaceRestoreEnabledForTest(inPlace);
            for (int repeat = 0; repeat < 2; repeat++) {
                for (var capture : captures.entrySet()) {
                    rewind.restore(capture.getValue());
                    frame = capture.getKey();
                    assertEquals(reference.get(frame), fingerprint(),
                            "restore " + (inPlace ? "in place" : "forced") + " at " + frame);
                    assertForegroundOwnedByLaunchingBoss();
                    while (frame < end) {
                        step();
                        assertEquals(reference.get(frame), fingerprint(),
                                "replay " + (inPlace ? "in place" : "forced") + " from "
                                        + capture.getKey() + " diverged at " + frame);
                    }
                }
            }
        }
    }

    private void step() {
        PlayableEntity player = null;
        if (frame == fallFrame) {
            // ROM loc_72CDA: P1 has fallen past camera.y + $120.
            var launching = (LbzFinalBoss1Instance) NativeSstSlotAccess.currentOwner(objects, 4);
            launching.forceSonicFinalePhaseForTest(LbzFinalBoss1Instance.FinalePhase.FINAL_FALL);
            player = mocks.mock(PlayableEntity.class);
            org.mockito.Mockito.when(player.getCentreY()).thenReturn((short) 0x7FFF);
        }
        objects.update(camera.getX(), player, List.of(), 0, false);
        frame++;
    }

    private List<String> classesNamed(String simpleName) {
        List<String> found = new ArrayList<>();
        for (ObjectInstance object : objects.getActiveObjects()) {
            if (object.getClass().getSimpleName().equals(simpleName)) {
                found.add(simpleName);
            }
        }
        return found;
    }

    /** Every member resolves the launching boss, or nothing once it is deleted; never the decoy. */
    private void assertForegroundOwnedByLaunchingBoss() throws Exception {
        var owner = NativeSstSlotAccess.currentOwner(objects, 4);
        LbzFinalBoss1Instance launching = owner instanceof LbzFinalBoss1Instance b ? b : null;
        assertInstanceOf(LbzFinalBoss1Instance.class, NativeSstSlotAccess.currentOwner(objects, 9));
        for (ObjectInstance object : objects.getActiveObjects()) {
            if (Class.forName(FOREGROUND).isInstance(object) && !((AbstractObjectInstance) object).isDestroyed()) {
                assertSame(launching, familyBoss(object), object.getClass().getSimpleName());
            }
        }
    }

    private static Object familyBoss(Object member) throws ReflectiveOperationException {
        var accessor = Class.forName(FOREGROUND).getDeclaredMethod("boss");
        accessor.setAccessible(true);
        return accessor.invoke(member);
    }

    /** Slot, class, position and owner of every live object, plus RNG and boss milestones. */
    private String fingerprint() {
        Map<ObjectInstance, Integer> seen = new IdentityHashMap<>();
        List<AbstractObjectInstance> live = new ArrayList<>();
        for (ObjectInstance object : objects.getActiveObjects()) {
            assertNull(seen.put(object, 1), "duplicate active entry");
            if (object instanceof AbstractObjectInstance aoi && !aoi.isDestroyed()) {
                live.add(aoi);
            }
        }
        live.sort(Comparator.comparingInt(AbstractObjectInstance::getSlotIndex));
        StringBuilder out = new StringBuilder();
        out.append("rng=").append(Long.toHexString(rng.getSeed()));
        for (int slot : new int[] {4, 9}) {
            out.append(" boss").append(slot).append('=').append(bossState(slot));
        }
        int previousSlot = Integer.MIN_VALUE;
        for (AbstractObjectInstance object : live) {
            int slot = object.getSlotIndex();
            assertNotEquals(previousSlot, slot, "two live objects share slot " + slot);
            previousSlot = slot;
            out.append('\n').append(slot).append(' ').append(object.getClass().getSimpleName())
                    .append(' ').append(Integer.toHexString(object.getX()))
                    .append(',').append(Integer.toHexString(object.getY()))
                    .append(" owner=").append(ownerSlot(object));
        }
        return out.toString();
    }

    private String bossState(int slot) {
        try {
            if (!(NativeSstSlotAccess.currentOwner(objects, slot) instanceof LbzFinalBoss1Instance owner)) {
                return "absent";
            }
            StringBuilder out = new StringBuilder();
            out.append("milestones=");
            for (String name : new String[] {"launchMilestoneA", "launchMilestoneB"}) {
                Field field = LbzFinalBoss1Instance.class.getDeclaredField(name);
                field.setAccessible(true);
                out.append(field.get(owner)).append(name.endsWith("A") ? "," : "");
            }
            Field phase = LbzFinalBoss1Instance.class.getDeclaredField("finalePhase");
            phase.setAccessible(true);
            return out.append(" phase=").append(phase.get(owner)).toString();
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }

    private static String ownerSlot(AbstractObjectInstance object) {
        try {
            Class<?> foreground = Class.forName(FOREGROUND);
            if (!foreground.isInstance(object)) {
                return "-";
            }
            Object owner = familyBoss(object);
            return owner == null ? "null" : Integer.toString(((AbstractObjectInstance) owner).getSlotIndex());
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }
}
