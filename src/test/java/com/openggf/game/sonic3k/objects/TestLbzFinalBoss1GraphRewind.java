package com.openggf.game.sonic3k.objects;

import com.openggf.camera.Camera;
import com.openggf.audio.AudioManager;
import com.openggf.game.PlayerCharacter;
import com.openggf.game.PlayableEntity;
import com.openggf.game.rewind.CompositeSnapshot;
import com.openggf.game.rewind.RewindRegistry;
import com.openggf.game.rewind.RewindSnapshotDiff;
import com.openggf.game.rewind.identity.ObjectRefId;
import com.openggf.game.sonic3k.constants.Sonic3kAnimationIds;
import com.openggf.game.sonic3k.objects.bosses.LbzFinalBoss1Instance;
import com.openggf.game.sonic3k.runtime.LbzZoneRuntimeState;
import com.openggf.game.sonic3k.constants.Sonic3kZoneIds;
import com.openggf.graphics.GraphicsManager;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectInstance;
import com.openggf.level.objects.ObjectLifetimeOps;
import com.openggf.level.objects.ObjectManager;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.PlaceholderObjectInstance;
import com.openggf.level.objects.StubObjectServices;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.sprites.playable.ObjectControlState;
import com.openggf.sprites.playable.SidekickCpuController;
import com.openggf.sprites.playable.Tails;
import com.openggf.tests.TestEnvironment;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Native allocation boundary, exact graph links and retirement without diagnostic owner history. */
class TestLbzFinalBoss1GraphRewind {
    @BeforeEach
    void setUp() {
        GraphicsManager.getInstance().initHeadless();
        AbstractObjectInstance.updateCameraBounds(0x4300, 0x0500, 0x4600, 0x0900, 0);
    }

    @AfterEach
    void tearDown() {
        AbstractObjectInstance.resetCameraBoundsForTests();
        GraphicsManager.getInstance().resetState();
    }

    @Test
    void allocatedGraphRestoresBeforeDeferredNestedTurretInitialization() throws Exception {
        Harness h = new Harness();
        var boss = h.allocateBoss();
        assertEquals(7, h.manager.getActiveObjects().size() - 1);
        assertTrue(h.manager.activeObjectsOfType(LbzFinalBoss1Instance.LaserHeadChild.class).isEmpty());
        assertTrue(h.manager.activeObjectsOfType(LbzFinalBoss1Instance.GunPodChild.class).isEmpty());
        List<Link> before = h.links();
        CompositeSnapshot snapshot = h.registry.capture();
        List<CompositeSnapshot> expected = h.advance(1, 12);
        assertEquals(4, h.manager.activeObjectsOfType(LbzFinalBoss1Instance.LaserHeadChild.class).size());
        assertEquals(2, h.manager.activeObjectsOfType(LbzFinalBoss1Instance.GunPodChild.class).size());
        h.assertCompleteTurretTables();

        h.destructiveRestore(snapshot, boss);

        assertEquals(before, h.links(), "no nested slots may appear during reconstruction");
        h.assertReplay(expected, 1);
        h.assertCompleteTurretTables();
    }

    @Test
    void progressedNestedGraphRestoresExactOwnersEvenWithOverlappingBosses() throws Exception {
        Harness h = new Harness();
        var first = h.allocateBoss();
        var second = h.allocateBoss();
        h.advance(1, 4);
        List<Link> before = h.links();
        h.assertCompleteTurretTables();
        CompositeSnapshot snapshot = h.registry.capture();
        List<CompositeSnapshot> expected = h.advance(5, 12);

        h.destructiveRestore(snapshot, first);

        assertNotSame(second, h.byId(before.stream().filter(link -> link.type().equals("LbzFinalBoss1Instance"))
                .skip(1).findFirst().orElseThrow().id()));
        assertEquals(before, h.links());
        h.assertCompleteTurretTables();
        h.assertReplay(expected, 5);
    }

    @Test
    @RequiresRom(SonicGame.SONIC_3K)
    void detachRetirementReplaysAndPostRetirementRestoreDoesNotResurrectHistory() throws Exception {
        Harness h = new Harness();
        var boss = h.allocateBoss();
        h.advance(1, 1);
        var top = h.manager.activeObjectsOfType(LbzFinalBoss1Instance.TurretSegmentChild.class).stream()
                .min(Comparator.comparingInt(LbzFinalBoss1Instance.TurretSegmentChild::getDyForTest))
                .orElseThrow();
        ObjectRefId bossId = h.id(boss);
        List<ObjectRefId> retiredIds = new ArrayList<>();
        retiredIds.add(h.id(top));
        for (var head : h.manager.activeObjectsOfType(LbzFinalBoss1Instance.LaserHeadChild.class)) {
            if (field(head, "segment") == top) retiredIds.add(h.id(head));
        }
        assertEquals(3, retiredIds.size());
        CompositeSnapshot beforeDetach = h.registry.capture();
        h.hitTop(boss);
        List<CompositeSnapshot> expected = h.advance(2, 24);
        h.assertAbsent(retiredIds);
        h.destructiveRestore(beforeDetach, boss);
        h.hitTop((LbzFinalBoss1Instance) h.byId(bossId));
        h.assertReplay(expected, 2);
        h.assertAbsent(retiredIds);
        h.assertTurretLinks();

        CompositeSnapshot afterRetirement = assertDoesNotThrow(h.registry::capture);
        List<Link> remaining = h.links();
        List<CompositeSnapshot> later = h.advance(26, 12);
        h.destructiveRestore(afterRetirement, h.byId(bossId));
        assertEquals(remaining, h.links());
        h.assertAbsent(retiredIds);
        h.assertReplay(later, 26);
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 1, 2, 3, 4, 5, 6})
    void nestedAllocationFailurePrefixesStayMissingAfterRestore(int freeSlots) throws Exception {
        Harness h = new Harness();
        var boss = h.allocateBoss();
        // A bare reserveAllButNFreeSlots bit is not a rewindable occupant.
        // Real inert objects preserve both capacity and native slot order on restore.
        int fillers = h.objects.objectSlotLayout().dynamicSlotCount()
                - h.manager.getActiveObjects().size() - freeSlots;
        for (int index = 0; index < fillers; index++) {
            var filler = h.manager.createDynamicObject(() -> new PlaceholderObjectInstance(
                    new ObjectSpawn(0x4480, 0x0680, 0, 0, 0, false, 0), "slot pressure"));
            assertFalse(filler.isDestroyed());
        }
        CompositeSnapshot beforeNested = h.registry.capture();
        List<CompositeSnapshot> expected = h.advance(1, 4);
        assertEquals(Math.min(4, freeSlots),
                h.manager.activeObjectsOfType(LbzFinalBoss1Instance.LaserHeadChild.class).size());
        assertEquals(Math.max(0, freeSlots - 4),
                h.manager.activeObjectsOfType(LbzFinalBoss1Instance.GunPodChild.class).size());
        List<Link> progressed = h.links();
        CompositeSnapshot afterNested = h.registry.capture();
        h.destructiveRestore(beforeNested, boss);
        h.assertReplay(expected, 1);
        assertEquals(progressed, h.links());
        h.destructiveRestore(afterNested, h.manager.activeObjectsOfType(LbzFinalBoss1Instance.class).getFirst());
        assertEquals(progressed, h.links());
        List<CompositeSnapshot> later = h.advance(5, 4);
        assertEquals(progressed.stream().map(Link::id).toList(), h.links().stream().map(Link::id).toList(),
                "failed suffix allocations must not retry on a later segment tick");
        h.destructiveRestore(afterNested, h.manager.activeObjectsOfType(LbzFinalBoss1Instance.class).getFirst());
        h.assertReplay(later, 5);
    }

    /**
     * loc_7321A's muzzle names its head through parent3. A detached top segment turns
     * that head into Obj_FlickerMove (Child_Draw_Sprite_FlickerMove), which the engine
     * retires; the muzzle must not keep a rewind reference to the retired head in any
     * of its stages.
     */
    @ParameterizedTest
    @ValueSource(strings = {"countdown", "blink", "fired"})
    @RequiresRom(SonicGame.SONIC_3K)
    void muzzleKeepsNoReferenceToARetiredHead(String stage) throws Exception {
        Harness h = new Harness();
        var boss = h.allocateBoss();
        boss.setRenderXFlipForTest(false);
        h.advance(1, 1);
        var top = h.manager.activeObjectsOfType(LbzFinalBoss1Instance.TurretSegmentChild.class).stream()
                .min(Comparator.comparingInt(LbzFinalBoss1Instance.TurretSegmentChild::getDyForTest))
                .orElseThrow();
        LbzFinalBoss1Instance.LaserHeadChild head = null;
        for (var candidate : h.manager.activeObjectsOfType(LbzFinalBoss1Instance.LaserHeadChild.class)) {
            if (field(candidate, "segment") == top) head = candidate;
        }
        assertNotNull(head);
        // Step 8 -> 9 is mapping frame $04 with the table flip clear, matching the
        // unflipped boss: sub_733FC / loc_73450 creates the muzzle.
        head.forceArcStepForTest(8);
        head.forceStepTimerExpiredForTest();
        h.advance(2, 1);
        LbzFinalBoss1Instance.MuzzleLaserChild muzzle = null;
        for (var candidate : h.manager.activeObjectsOfType(LbzFinalBoss1Instance.MuzzleLaserChild.class)) {
            if (field(candidate, "head") == head) muzzle = candidate;
        }
        assertNotNull(muzzle, "the top head's muzzle");
        int frame = 3;
        while (!switch (stage) {
            case "countdown" -> true;
            case "blink" -> Boolean.TRUE.equals(field(muzzle, "blinking"));
            default -> muzzle.isFiredForTest();
        }) {
            h.advance(frame++, 1);
            assertFalse(muzzle.isDestroyed());
        }
        h.hitTop(boss);
        for (int index = 0; index < 40; index++) {
            h.advance(frame++, 1);
            assertDoesNotThrow(h.manager::validateRewindReferenceClosure, stage + " frame " + frame);
        }
        assertTrue(head.isDestroyed(), "the detached segment's head retires");
        if (stage.equals("countdown")) {
            assertFalse(h.manager.getActiveObjects().contains(muzzle),
                    "loc_73232 deletes a counting-down muzzle once its head has bit 7 set");
        } else {
            assertTrue(muzzle.isFiredForTest(), "a blinking or charging muzzle still fires");
        }
    }

    @Test
    @RequiresRom(SonicGame.SONIC_3K)
    void defeatExplosionShowerFollowsBossUntilItsNativeDeleteDispatch() throws Exception {
        Harness h = new Harness();
        var boss = h.allocateBoss();
        h.advance(1, 1);
        boss.forceHitCountForTest(1);
        boss.onPlayerAttack(null, null);
        h.advance(2, 1);
        var shower = h.manager.activeObjectsOfType(LbzFinalBoss1Instance.ExplosionShowerChild.class).getFirst();
        // Isolate the defeat shower from combat children whose lifetime is covered separately.
        for (var child : List.copyOf(h.manager.activeObjectsOfType(LbzFinalBoss1Instance.BossChild.class))) {
            h.manager.removeDynamicObject(child);
        }
        boss.forceSonicFinalePhaseForTest(LbzFinalBoss1Instance.FinalePhase.WAIT_RESULTS_COMPLETE);
        for (int frame = 3; frame < 390; frame++) {
            h.manager.update(h.camera.getX(), null, List.of(), frame, false);
        }
        assertEquals(List.of(shower), h.manager.activeObjectsOfType(LbzFinalBoss1Instance.ExplosionShowerChild.class),
                "the subtype $04 shower does not count down its negative $80 duration");
        boss.setCentreYForTest(boss.getCentreY() + 12);
        h.advance(390, 1);
        assertEquals(boss.getCentreY() & 0xFFFF, shower.getY());

        com.openggf.level.objects.ObjectLifetimeOps.deleteNoRespawn(boss);
        var boundary = assertDoesNotThrow(() -> h.advance(391, 1)).getFirst();
        assertFalse(h.manager.activeObjectsOfType(LbzFinalBoss1Instance.ExplosionShowerChild.class).isEmpty(),
                "Go_Delete_Sprite leaves the shower slot occupied until its next dispatch");
        assertDoesNotThrow(h.manager::validateRewindReferenceClosure);
        var later = h.advance(392, 12);
        assertTrue(h.manager.activeObjectsOfType(LbzFinalBoss1Instance.ExplosionShowerChild.class).isEmpty());
        h.destructiveRestore(boundary, boss);
        assertDoesNotThrow(h.manager::validateRewindReferenceClosure);
        h.assertReplay(later, 392);
    }

    @Test
    @RequiresRom(SonicGame.SONIC_3K)
    void launchSidekickLockFollowsNativeDispatchesAfterBossRetirement() throws Exception {
        Harness h = new Harness();
        Tails sidekick = new Tails("tails", (short) 0x44A0, (short) 0x0780);
        h.sidekicks.add(sidekick);
        SidekickCpuController cpu = new SidekickCpuController(sidekick);
        cpu.setController2SignedLocked(true);
        setCpuWord(cpu, "controlCounter", 479);
        var boss = h.allocateBoss();
        h.advance(1, 1);
        boss.forceSonicFinalePhaseForTest(LbzFinalBoss1Instance.FinalePhase.POST_RESULTS_DELAY);
        boss.forceFinaleTimerForTest(0);
        h.advance(2, 1);
        assertEquals(0, cpu.getDiagnosticControlCounter(), "loc_863C0 clears the idle timer");
        assertFalse(cpu.isController2SignedLocked(), "loc_863C0 replaces the earlier negative lock with +1");
        var helper = h.manager.activeObjectsOfType(S3kNativeP2LockInstance.class).getFirst();
        ObjectRefId helperId = h.id(helper);
        for (var child : List.copyOf(h.manager.activeObjectsOfType(LbzFinalBoss1Instance.BossChild.class))) {
            h.manager.removeDynamicObject(child);
        }
        ObjectLifetimeOps.deleteNoRespawn(boss);

        int direction = AbstractPlayableSprite.INPUT_RIGHT;
        cpu.setController2Input(direction, direction);
        setCpuWord(cpu, "controlCounter", 47);
        setCpuWord(cpu, "diagnosticCtrl2HeldLatch", direction);
        setCpuWord(cpu, "diagnosticCtrl2PressedLatch", direction);
        var snapshot = h.advance(3, 1).getFirst();
        assertTrue(sidekick.isControlLocked(), "the positive P2 lock survives the retiring boss");
        assertEquals(47, cpu.getDiagnosticControlCounter(), "loc_863D6 leaves the idle timer alone");
        assertEquals(0, cpu.getDiagnosticGeneratedHeldInput());
        assertEquals(0, cpu.getDiagnosticGeneratedPressedInput());
        assertTrue(cpu.isRawController2InputHeld(direction), "the hold clears only Ctrl_2_logical");
        assertDoesNotThrow(h.manager::validateRewindReferenceClosure);
        h.destructiveRestore(snapshot, boss);
        assertNotSame(helper, h.byId(helperId));
        assertTrue(h.manager.activeObjectsOfType(LbzFinalBoss1Instance.class).isEmpty());
        assertDoesNotThrow(h.manager::validateRewindReferenceClosure);

        sidekick.setControlLocked(false);
        setCpuWord(cpu, "diagnosticCtrl2HeldLatch", direction);
        h.advance(4, 1);
        assertFalse(sidekick.isControlLocked(), "loc_863D6 must honor another routine's unlock");
        assertFalse(cpu.isRawController2InputHeld(direction), "loc_863E2 clears Ctrl_2");
        assertEquals(direction, cpu.getDiagnosticGeneratedHeldInput(), "unlock leaves Ctrl_2_logical alone");
        assertTrue(h.manager.activeObjectsOfType(S3kNativeP2LockInstance.class).isEmpty());
    }

    @Test
    @RequiresRom(SonicGame.SONIC_3K)
    void launchRestoresSidekickWhenNativeHelperAllocationFails() {
        Harness h = new Harness();
        Tails sidekick = new Tails("tails", (short) 0x44A0, (short) 0x0780);
        h.sidekicks.add(sidekick);
        var boss = h.allocateBoss();
        h.advance(1, 1);
        int fillers = h.objects.objectSlotLayout().dynamicSlotCount() - h.manager.getActiveObjects().size();
        for (int index = 0; index < fillers; index++) {
            assertNotNull(h.manager.createDynamicObject(() -> new PlaceholderObjectInstance(
                    new ObjectSpawn(0x4480, 0x0680, 0, 0, 0, false, 0), "slot pressure")));
        }
        ObjectControlState.nativeBits0To6CpuAllowedMovementSuppressed().applyTo(sidekick);
        sidekick.setAir(true);
        sidekick.setAnimationId(Sonic3kAnimationIds.WALK);
        sidekick.setAnimationFrameIndex(3);
        sidekick.setAnimationTick(7);

        boss.forceSonicFinalePhaseForTest(LbzFinalBoss1Instance.FinalePhase.POST_RESULTS_DELAY);
        boss.forceFinaleTimerForTest(0);
        h.advance(2, 1);

        assertEquals(Sonic3kAnimationIds.WAIT.id(), sidekick.getAnimationId());
        assertEquals(0, sidekick.getAnimationFrameIndex());
        assertEquals(0, sidekick.getAnimationTick());
        assertFalse(sidekick.getAir());
        assertFalse(sidekick.isObjectControlled());
        assertEquals(h.objects.objectSlotLayout().dynamicSlotCount(), h.manager.getActiveObjects().size());
    }

    @Test
    @RequiresRom(SonicGame.SONIC_3K)
    void launchLockDeletesItselfWhenPlayerTwoIsAbsent() {
        Harness h = new Harness();
        var boss = h.allocateBoss();
        h.advance(1, 1);
        int activeBeforeLaunch = h.manager.getActiveObjects().size();
        boss.forceSonicFinalePhaseForTest(LbzFinalBoss1Instance.FinalePhase.POST_RESULTS_DELAY);
        boss.forceFinaleTimerForTest(0);
        h.advance(2, 1);
        assertEquals(activeBeforeLaunch, h.manager.getActiveObjects().size(),
                "loc_863C0 deletes its slot immediately if Player_2 has no routine");
    }

    private static void setCpuWord(SidekickCpuController cpu, String name, int value) throws Exception {
        var field = SidekickCpuController.class.getDeclaredField(name);
        field.setAccessible(true);
        field.setInt(cpu, value);
    }

    private record Link(String type, ObjectRefId id, int slot, ObjectRefId boss, ObjectRefId segment) { }

    private static Object field(Object object, String name) throws Exception {
        for (Class<?> type = object.getClass(); type != null; type = type.getSuperclass()) {
            try {
                Field field = type.getDeclaredField(name);
                field.setAccessible(true);
                return field.get(object);
            } catch (NoSuchFieldException ignored) { }
        }
        return null;
    }

    private static final class Harness {
        final Camera camera = new Camera();
        final RewindRegistry registry = new RewindRegistry();
        final List<PlayableEntity> sidekicks = new ArrayList<>();
        final AudioManager audio = org.mockito.Mockito.mock(AudioManager.class);
        final StubObjectServices services = new StubObjectServices() {
            @Override public ObjectManager objectManager() { return manager; }
            @Override public Camera camera() { return camera; }
            @Override public List<PlayableEntity> sidekicks() { return sidekicks; }
            @Override public com.openggf.level.objects.ObjectPlayerQuery playerQuery() {
                return new com.openggf.level.objects.ObjectPlayerQuery(() -> null, () -> sidekicks);
            }
            @Override public AudioManager audioManager() { return audio; }
            @Override public GraphicsManager graphicsManager() { return GraphicsManager.getInstance(); }
            @Override public com.openggf.game.RuntimeArtCoordinator runtimeArtCoordinator() {
                return TestEnvironment.activeGameplayMode().runtimeArtCoordinator();
            }
        };
        final Sonic3kObjectRegistry objects = new Sonic3kObjectRegistry() {
            @Override protected int currentRomZoneId() { return Sonic3kZoneIds.ZONE_LBZ; }
            @Override protected com.openggf.level.Level currentLevel() { return null; }
        };
        final ObjectManager manager = new ObjectManager(List.of(), objects, 0,
                null, null, GraphicsManager.getInstance(), camera, services);

        Harness() {
            camera.setX((short) 0x4400);
            camera.setY((short) 0x0600);
            services.zoneRuntimeRegistry().install(new LbzZoneRuntimeState(1, PlayerCharacter.SONIC_AND_TAILS));
            manager.reset(camera.getX());
            manager.setRewindInPlaceRestoreEnabledForTest(false);
            registry.register(manager.rewindSnapshottable());
            registry.register(services.rng());
            registry.register(camera);
        }

        LbzFinalBoss1Instance allocateBoss() {
            var boss = (LbzFinalBoss1Instance) manager.createDynamicObject(() ->
                    objects.create(new ObjectSpawn(0x44A0, 0x0780, 0xCA, 0, 0, false, 0)));
            boss.initializeOnAllocationBeforeParentRelease();
            // Both seeded head steps advance away from a firing notch. Keep this
            // graph check independent of the separately owned muzzle/head lifetime.
            boss.setRenderXFlipForTest(true);
            return boss;
        }

        void hitTop(LbzFinalBoss1Instance boss) {
            boss.forceHitCountForTest(6);
            boss.onPlayerAttack(null, null);
        }

        List<CompositeSnapshot> advance(int firstFrame, int count) {
            List<CompositeSnapshot> result = new ArrayList<>();
            for (int frame = firstFrame; frame < firstFrame + count; frame++) {
                manager.update(camera.getX(), null, List.of(), frame, false);
                result.add(registry.capture());
            }
            return result;
        }

        void assertReplay(List<CompositeSnapshot> expected, int firstFrame) {
            List<CompositeSnapshot> actual = advance(firstFrame, expected.size());
            for (int index = 0; index < expected.size(); index++) {
                for (String key : expected.get(index).entries().keySet()) {
                    assertEquals(List.of(), RewindSnapshotDiff.diffKey(key,
                            expected.get(index).get(key), actual.get(index).get(key)),
                            "frame " + (firstFrame + index) + " " + key);
                }
            }
        }

        void destructiveRestore(CompositeSnapshot snapshot, ObjectInstance oldBoss) {
            for (ObjectInstance object : List.copyOf(manager.getActiveObjects())) manager.removeDynamicObject(object);
            var divergent = manager.createDynamicObject(() -> new LbzFinalBoss1Instance(
                    new ObjectSpawn(0x44B0, 0x0790, 0xCA, 0, 0, false, 0)));
            divergent.forceHitCountForTest(1);
            registry.restore(snapshot);
            assertFalse(manager.getActiveObjects().contains(divergent));
            assertFalse(manager.getActiveObjects().contains(oldBoss), "restore must use new shells");
        }

        List<Link> links() throws Exception {
            List<Link> result = new ArrayList<>();
            for (ObjectInstance object : manager.getActiveObjects()) {
                result.add(new Link(object.getClass().getSimpleName(), id(object),
                        ((AbstractObjectInstance) object).getSlotIndex(),
                        ref(field(object, "boss")), ref(field(object, "segment"))));
            }
            return result.stream().sorted(Comparator.comparingInt(Link::slot)).toList();
        }

        void assertCompleteTurretTables() throws Exception {
            assertTurretLinks();
            for (var boss : manager.activeObjectsOfType(LbzFinalBoss1Instance.class)) {
                var segments = new ArrayList<LbzFinalBoss1Instance.TurretSegmentChild>();
                for (var segment : manager.activeObjectsOfType(LbzFinalBoss1Instance.TurretSegmentChild.class)) {
                    if (field(segment, "boss") == boss) segments.add(segment);
                }
                segments.sort(Comparator.comparingInt(LbzFinalBoss1Instance.TurretSegmentChild::getDyForTest));
                assertEquals(List.of(8, 0x30, 0x5C), segments.stream()
                        .map(LbzFinalBoss1Instance.TurretSegmentChild::getDyForTest).toList());
                for (int index = 0; index < segments.size(); index++) {
                    var segment = segments.get(index);
                    assertTrue(segment.getSlotIndex() > boss.getSlotIndex());
                    int heads = 0;
                    int guns = 0;
                    for (var child : manager.activeObjectsOfType(LbzFinalBoss1Instance.BossChild.class)) {
                        if (field(child, "segment") != segment) continue;
                        assertSame(boss, field(child, "boss"));
                        assertTrue(child.getSlotIndex() > segment.getSlotIndex(),
                                "nested allocation uses the segment's native FindNextFreeObj owner");
                        if (child instanceof LbzFinalBoss1Instance.LaserHeadChild) heads++;
                        if (child instanceof LbzFinalBoss1Instance.GunPodChild) guns++;
                    }
                    assertEquals(index < 2 ? 2 : 0, heads, "exact top/middle head pairs");
                    assertEquals(index == 2 ? 2 : 0, guns, "exact bottom gun pair");
                }
            }
        }

        void assertTurretLinks() throws Exception {
            for (var child : manager.activeObjectsOfType(LbzFinalBoss1Instance.BossChild.class)) {
                Object owner = field(child, "boss");
                assertTrue(manager.getActiveObjects().contains(owner), "boss link must be in the restored graph");
                Object segment = field(child, "segment");
                if (segment != null) {
                    assertTrue(manager.getActiveObjects().contains(segment));
                    assertSame(owner, field(segment, "boss"), "nested child and segment must use the exact same boss");
                }
            }
        }

        void assertAbsent(List<ObjectRefId> ids) {
            assertTrue(manager.getActiveObjects().stream().noneMatch(object -> ids.contains(id(object))),
                    "retired segment and its exact heads must stay absent");
        }

        ObjectInstance byId(ObjectRefId id) {
            return manager.getActiveObjects().stream().filter(object -> id(object).equals(id)).findFirst().orElseThrow();
        }

        ObjectRefId ref(Object object) { return object == null ? null : id((ObjectInstance) object); }
        ObjectRefId id(ObjectInstance object) {
            var id = manager.captureIdentityContext().requireIdentityTable().idFor(object);
            assertNotNull(id, "every asserted graph link must name a registered identity");
            return id;
        }
    }
}
