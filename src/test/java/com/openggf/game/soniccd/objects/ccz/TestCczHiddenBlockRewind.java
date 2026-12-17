package com.openggf.game.soniccd.objects.ccz;

import com.openggf.camera.Camera;
import com.openggf.game.PlayableEntity;
import com.openggf.game.rewind.CompositeSnapshot;
import com.openggf.game.rewind.RewindRegistry;
import com.openggf.game.rewind.snapshot.ObjectManagerSnapshot;
import com.openggf.game.session.SessionManager;
import com.openggf.game.soniccd.CdDiscDataSource;
import com.openggf.game.soniccd.CdStagePayload;
import com.openggf.game.soniccd.CdTestMedia;
import com.openggf.game.soniccd.objects.common.CdSpring;
import com.openggf.graphics.GLCommand;
import com.openggf.graphics.GraphicsManager;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectInstance;
import com.openggf.level.objects.ObjectManager;
import com.openggf.level.objects.ObjectServices;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.SpawnRewindRecreatable;
import com.openggf.level.objects.StubObjectServices;
import com.openggf.physics.Direction;
import com.openggf.tools.HeadlessGameBoot;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Destructive rewind of Collision Chaos' hidden block ({@code $22}, {@link CczHiddenBlock}) and the children it spawns
 * in real R31B: spikes ({@code $20} subtype 2, {@link CczSpikes}) and sideways springs ({@code $0A}, {@link CdSpring}).
 * Both are dynamic children that follow their block ({@code oVar34}, Level/Collision Chaos/Objects/Block/Main.asm:277-293).
 * A full-registry restore must rebuild each child under its recreated block, so the solid-execution owner's reference to
 * the child resolves, no child is duplicated, nothing follows a discarded block, and play continues exactly as in the
 * forward run.
 */
class TestCczHiddenBlockRewind {
    private static final int SPRING_ID = 0x0A;
    private static final int FLIPPER_ID = 0x1E;
    private static final int SPIKES_ID = 0x20;

    /** The reported site: sitting on the R31B flipper at (3616,619) with both spiked hidden blocks loaded. */
    @Test
    void destructiveRestoreOnFlipperRebuildsHiddenBlockSpikes() throws Exception {
        try (var disc = CdDiscDataSource.open(CdTestMedia.usaCue());
             var boot = new HeadlessGameBoot(320, 224)) {
            CczRewindStage stage = new CczRewindStage(boot, disc, CdStagePayload.R31B);
            ObjectSpawn flipperSpawn = stage.level.getObjects().stream()
                    .filter(o -> (o.objectId() & 0xFF) == FLIPPER_ID && o.x() == 3616 && o.y() == 619)
                    .findFirst().orElseThrow();
            placeAirborne(stage, flipperSpawn.x(), flipperSpawn.y() - stage.sonic.getYRadius() - 6);
            for (int i = 0; i < 16 && CczFlipperObject.standingOn(stage.sonic) == null; i++) {
                stage.runner.stepIdleFrames(1);
            }
            assertNotNull(CczFlipperObject.standingOn(stage.sonic), "Sonic should land on the (3616,619) flipper");

            Map<CczHiddenBlock, CczSpikes> before = spikedBlocks(stage.objects);
            assertEquals(2, before.size(), "Both spiked hidden blocks near the flipper must be live: " + before);

            var rewind = rewind();
            CompositeSnapshot snapshot = rewind.capture();
            List<String> baseline = record(stage, 12);

            stage.objects.setRewindInPlaceRestoreEnabledForTest(false);
            rewind.restore(snapshot);
            Map<CczHiddenBlock, CczSpikes> restored = assertRebuilt(stage.objects, before);
            assertEquals(baseline, record(stage, 12),
                    "Play after the destructive restore must match the forward run");

            // A capture taken after the restore must keep each rebuilt child's family, so a second destructive
            // restore rebuilds it again under the then-current block.
            CompositeSnapshot recaptured = rewind.capture();
            List<String> recapturedBaseline = record(stage, 6);
            rewind.restore(recaptured);
            assertRebuilt(stage.objects, restored);
            assertEquals(recapturedBaseline, record(stage, 6), "Play after the second restore must match");
        }
    }

    /**
     * The block at (3536,1105) slides down while Sonic is left of its left edge; its spikes follow. A restore taken
     * mid-slide must leave the rebuilt spikes following the rebuilt block, not the discarded one.
     */
    @Test
    void restoredSpikesFollowTheRebuiltSlidingBlock() throws Exception {
        try (var disc = CdDiscDataSource.open(CdTestMedia.usaCue());
             var boot = new HeadlessGameBoot(320, 224)) {
            CczRewindStage stage = new CczRewindStage(boot, disc, CdStagePayload.R31B);
            placeAirborne(stage, 3500, 1040);
            CczHiddenBlock sliding = null;
            for (int i = 0; i < 4 && sliding == null; i++) {
                stage.runner.stepIdleFrames(1);
                sliding = spikedBlocks(stage.objects).keySet().stream()
                        .filter(b -> b.getSpawn().x() == 3536 && b.getSpawn().y() == 1105)
                        .findFirst().orElse(null);
            }
            assertNotNull(sliding, "The (3536,1105) spiked block must load");
            assertTrue(sliding.offset() > 0 && sliding.offset() < 0x20,
                    "Capture mid-slide (offset " + sliding.offset() + ")");

            Map<CczHiddenBlock, CczSpikes> before = spikedBlocks(stage.objects);
            var rewind = rewind();
            CompositeSnapshot snapshot = rewind.capture();
            List<String> baseline = record(stage, 8);
            assertTrue(baseline.getLast().contains("(3536,1137) offset=32 spikes"),
                    "The forward run must finish the slide: " + baseline.getLast());

            stage.objects.setRewindInPlaceRestoreEnabledForTest(false);
            rewind.restore(snapshot);
            assertRebuilt(stage.objects, before);
            assertEquals(baseline, record(stage, 8),
                    "The rebuilt spikes must follow the rebuilt block exactly");
        }
    }

    /**
     * R31B block (3824,1424) subtype 3 carries a sideways {@link CdSpring} at +$18 X. Capturing mid-slide while the
     * spring is on screen exercises both the solid-execution dynamic reference and parent-following across destructive
     * restores and recapture.
     */
    @Test
    void destructiveRestoreRebuildsHiddenBlockSpringAndFollowsSlide() throws Exception {
        try (var disc = CdDiscDataSource.open(CdTestMedia.usaCue());
             var boot = new HeadlessGameBoot(320, 224)) {
            CczRewindStage stage = new CczRewindStage(boot, disc, CdStagePayload.R31B);
            placeAirborne(stage, 3780, 1380);
            CczHiddenBlock sliding = null;
            for (int i = 0; i < 4; i++) {
                stage.runner.stepIdleFrames(1);
                sliding = springBlocks(stage.objects).keySet().stream()
                        .filter(b -> b.getSpawn().x() == 3824 && b.getSpawn().y() == 1424)
                        .findFirst().orElse(null);
                if (sliding != null && i >= 1) break;
            }
            assertNotNull(sliding, "The (3824,1424) subtype-3 spring block must load");
            assertTrue(sliding.offset() > 0 && sliding.offset() < 0x20,
                    "Capture mid-slide after the spring has run on screen (offset " + sliding.offset() + ")");

            Map<CczHiddenBlock, CdSpring> before = springBlocks(stage.objects);
            CdSpring springBefore = before.get(sliding);
            assertEquals(3848, springBefore.getX(), "Attached spring starts at block X + $18");
            assertEquals(sliding.getY(), springBefore.getY(), "Attached spring shares block Y");

            var rewind = rewind();
            CompositeSnapshot snapshot = rewind.capture();
            List<String> baseline = recordSprings(stage, 8);
            assertTrue(baseline.getLast().contains("(3824,1456) offset=32 spring")
                            && baseline.getLast().contains("(3848,1456)"),
                    "The forward run must finish the block slide and carry its spring: " + baseline.getLast());

            stage.objects.setRewindInPlaceRestoreEnabledForTest(false);
            rewind.restore(snapshot);
            Map<CczHiddenBlock, CdSpring> restored = assertSpringRebuilt(stage.objects, before);
            assertEquals(baseline, recordSprings(stage, 8),
                    "The rebuilt spring must survive solid-execution restore and follow the rebuilt block");

            CompositeSnapshot recaptured = rewind.capture();
            List<String> recapturedBaseline = recordSprings(stage, 6);
            rewind.restore(recaptured);
            var rebuilt = assertSpringRebuilt(stage.objects, restored);
            assertEquals(recapturedBaseline, recordSprings(stage, 6),
                    "Play after the second destructive restore must match");

            CdSpring spring = rebuilt.values().stream()
                    .filter(child -> child.getX() == 3848).findFirst().orElseThrow();
            pushUntilLaunch(stage, spring);
            stage.runner.stepIdleFrames(1);
            var extended = rewind.capture();
            int recovery = pushUntilLaunch(stage, spring);
            assertTrue(recovery > 1, "Spring must finish animating before it can fire again");
            rewind.restore(extended);
            CdSpring raised = assertSpringRebuilt(stage.objects, rebuilt).values().stream()
                    .filter(child -> child.getX() == 3848).findFirst().orElseThrow();
            assertEquals(recovery, pushUntilLaunch(stage, raised),
                    "Restoring an extended spring must preserve the first eligible contact");
        }
    }

    private static int pushUntilLaunch(CczRewindStage stage, CdSpring spring) {
        var sonic = stage.sonic;
        for (int turn = 1; turn <= 24; turn++) {
            sonic.setAir(false);
            sonic.setCentreX((short) (spring.getX() + 16));
            sonic.setCentreY((short) spring.getY());
            sonic.setXSpeed((short) -0x100);
            sonic.setGSpeed((short) -0x100);
            stage.objects.update(stage.camera.getX(), sonic, List.of(), turn);
            if (sonic.getXSpeed() == 0xA00) return turn;
        }
        throw new AssertionError("No sideways launch");
    }

    /**
     * Validates all dynamic {@link CdSpring} ownership shapes across destructive restores:
     * unattached without a parent ({@code ObjMovingSpring}), unattached spawned via {@code spawnChild} under a moving
     * parent ({@code MmzMoveSpring}/{@code MmzSpikes}), attached under a live parent ({@code CczHiddenBlock}), and
     * attached whose parent is absent at capture.
     */
    @Test
    void dynamicCdSpringsPreserveAttachmentAndUnattachedIdentityAcrossRestore() {
        GraphicsManager.getInstance().initHeadless();
        try {
            ObjectManager manager = createIsolatedManager();
            manager.setRewindInPlaceRestoreEnabledForTest(false);

            ObjectSpawn freeSpawn = new ObjectSpawn(0x100, 0x200, SPRING_ID, 6, 0, false, 0);
            CdSpring freeSpring = new CdSpring(freeSpawn);
            manager.addDynamicObject(freeSpring);

            MovingCarrier unattachedCarrier = manager.createDynamicObject(
                    () -> new MovingCarrier(new ObjectSpawn(0x140, 0x200, 0x7101, 0, 0, false, 0)));
            CdSpring childUnattached = unattachedCarrier.spawnUnattachedSpring(0x140, 0x1F0);

            MovingCarrier attachedCarrier = manager.createDynamicObject(
                    () -> new MovingCarrier(new ObjectSpawn(0x180, 0x200, 0x7102, 0, 0, false, 0)));
            CdSpring childAttached = attachedCarrier.spawnAttachedSpring(0x180, 0x200, 0x18, -0x10);

            MovingCarrier missingCarrier = manager.createDynamicObject(
                    () -> new MovingCarrier(new ObjectSpawn(0x1C0, 0x200, 0x7103, 0, 0, false, 0)));
            CdSpring orphanedAttached = missingCarrier.spawnAttachedSpring(0x1C0, 0x200, 0x18, 0);

            childAttached.update(1, null);
            orphanedAttached.update(1, null);
            assertEquals(0x198, childAttached.getX());
            assertEquals(0x1F0, childAttached.getY());
            assertEquals(0x1D8, orphanedAttached.getX());
            assertEquals(0x200, orphanedAttached.getY());

            // Simulate the attached parent despawning before capture while the spring stays active.
            manager.removeDynamicObject(missingCarrier);

            ObjectManagerSnapshot snapshot = manager.rewindSnapshottable().capture();
            unattachedCarrier.moveBy(16, 8);
            attachedCarrier.moveBy(16, 8);

            manager.rewindSnapshottable().restore(snapshot);

            List<CdSpring> springs = manager.getActiveObjects().stream()
                    .filter(o -> o instanceof CdSpring s && !s.isDestroyed())
                    .map(CdSpring.class::cast)
                    .toList();
            assertEquals(4, springs.size(), "All four dynamic springs must rebuild");
            CdSpring rebuiltFree = findSpringBySpawn(springs, freeSpawn);
            CdSpring rebuiltChildUnattached = findSpringBySpawn(springs, childUnattached.getSpawn());
            CdSpring rebuiltChildAttached = findSpringBySpawn(springs, childAttached.getSpawn());
            CdSpring rebuiltOrphaned = findSpringBySpawn(springs, orphanedAttached.getSpawn());

            assertNotSame(freeSpring, rebuiltFree);
            assertNotSame(childUnattached, rebuiltChildUnattached);
            assertNotSame(childAttached, rebuiltChildAttached);
            assertNotSame(orphanedAttached, rebuiltOrphaned);
            assertEquals(freeSpring.getSlotIndex(), rebuiltFree.getSlotIndex());
            assertEquals(childUnattached.getSlotIndex(), rebuiltChildUnattached.getSlotIndex());
            assertEquals(childAttached.getSlotIndex(), rebuiltChildAttached.getSlotIndex());
            assertEquals(orphanedAttached.getSlotIndex(), rebuiltOrphaned.getSlotIndex());

            MovingCarrier rebuiltUnattachedCarrier = findCarrier(manager, unattachedCarrier.getSpawn());
            MovingCarrier rebuiltAttachedCarrier = findCarrier(manager, attachedCarrier.getSpawn());
            assertNotSame(unattachedCarrier, rebuiltUnattachedCarrier);
            assertNotSame(attachedCarrier, rebuiltAttachedCarrier);

            // Move the rebuilt carriers and also mutate the discarded carrier differently to prove real parentage.
            rebuiltUnattachedCarrier.moveBy(24, 12);
            rebuiltAttachedCarrier.moveBy(24, 12);
            attachedCarrier.moveBy(100, 100);

            rebuiltFree.update(2, null);
            rebuiltChildUnattached.update(2, null);
            rebuiltChildAttached.update(2, null);
            rebuiltOrphaned.update(2, null);

            assertEquals(0x100, rebuiltFree.getX(), "Unattached free spring must not move");
            assertEquals(0x200, rebuiltFree.getY(), "Unattached free spring must not move");
            assertEquals(0x140, rebuiltChildUnattached.getX(), "Unattached child spring must not attach to its spawner");
            assertEquals(0x1F0, rebuiltChildUnattached.getY(), "Unattached child spring must not attach to its spawner");
            assertEquals(0x180 + 24 + 0x18, rebuiltChildAttached.getX(), "Attached spring must follow rebuilt parent X");
            assertEquals(0x200 + 12 - 0x10, rebuiltChildAttached.getY(), "Attached spring must follow rebuilt parent Y");
            assertEquals(0x1D8, rebuiltOrphaned.getX(), "Orphaned spring stays at its captured X");
            assertEquals(0x200, rebuiltOrphaned.getY(), "Orphaned spring stays at its captured Y");

            // Recapture and restore a second time to verify preserved construction family and unattached flags.
            ObjectManagerSnapshot recaptured = manager.rewindSnapshottable().capture();
            manager.rewindSnapshottable().restore(recaptured);

            List<CdSpring> springs2 = manager.getActiveObjects().stream()
                    .filter(o -> o instanceof CdSpring s && !s.isDestroyed())
                    .map(CdSpring.class::cast)
                    .toList();
            assertEquals(4, springs2.size(), "All four dynamic springs must survive the second restore");
            MovingCarrier rebuiltUnattachedCarrier2 = findCarrier(manager, unattachedCarrier.getSpawn());
            MovingCarrier rebuiltAttachedCarrier2 = findCarrier(manager, attachedCarrier.getSpawn());
            CdSpring rebuiltChildUnattached2 = findSpringBySpawn(springs2, childUnattached.getSpawn());
            CdSpring rebuiltChildAttached2 = findSpringBySpawn(springs2, childAttached.getSpawn());
            rebuiltUnattachedCarrier2.moveBy(8, 4);
            rebuiltAttachedCarrier2.moveBy(8, 4);
            rebuiltChildUnattached2.update(3, null);
            rebuiltChildAttached2.update(3, null);
            assertEquals(0x140, rebuiltChildUnattached2.getX());
            assertEquals(0x1F0, rebuiltChildUnattached2.getY());
            assertEquals(0x180 + 24 + 8 + 0x18, rebuiltChildAttached2.getX());
            assertEquals(0x200 + 12 + 4 - 0x10, rebuiltChildAttached2.getY());
        } finally {
            GraphicsManager.getInstance().resetState();
        }
    }

    private static void placeAirborne(CczRewindStage stage, int x, int y) {
        var sonic = stage.sonic;
        sonic.setAir(true);
        sonic.setOnObject(false);
        sonic.setJumping(false);
        sonic.setRolling(false);
        sonic.setXSpeed((short) 0);
        sonic.setGSpeed((short) 0);
        sonic.setYSpeed((short) 0x100);
        sonic.setDirection(Direction.RIGHT);
        sonic.setCentreX((short) x);
        sonic.setCentreY((short) y);
        stage.camera.updatePosition(true);
        stage.objects.reset(stage.camera.getX());
    }

    private static RewindRegistry rewind() {
        return SessionManager.getCurrentGameplayMode().getRewindRegistry();
    }

    /** Each live spike-carrying block and the one spikes child spawned at its base. */
    private static Map<CczHiddenBlock, CczSpikes> spikedBlocks(ObjectManager objects) {
        Map<CczHiddenBlock, CczSpikes> pairs = new LinkedHashMap<>();
        List<ObjectInstance> active = new ArrayList<>(objects.getActiveObjects());
        for (ObjectInstance o : active) {
            if (!(o instanceof CczHiddenBlock block) || block.isDestroyed()
                    || (block.getSpawn().subtype() & 3) != 1) continue;
            List<CczSpikes> children = active.stream()
                    .filter(c -> c instanceof CczSpikes s && !s.isDestroyed() && isChildOf(s, block))
                    .map(CczSpikes.class::cast)
                    .toList();
            assertEquals(1, children.size(), "Exactly one spikes child per block at " + block.getSpawn());
            pairs.put(block, children.getFirst());
        }
        return pairs;
    }

    private static boolean isChildOf(CczSpikes spikes, CczHiddenBlock block) {
        ObjectSpawn s = spikes.getSpawn();
        return (s.objectId() & 0xFF) == SPIKES_ID && s.subtype() == 2
                && s.x() == block.getSpawn().x() && s.y() == block.getSpawn().y();
    }

    /** Fresh blocks and children replaced every discarded instance, one child each, in the captured slots. */
    private static Map<CczHiddenBlock, CczSpikes> assertRebuilt(ObjectManager objects,
                                                                 Map<CczHiddenBlock, CczSpikes> discarded) {
        Map<CczHiddenBlock, CczSpikes> rebuilt = spikedBlocks(objects);
        assertEquals(discarded.size(), rebuilt.size(), "Every spiked block must return: " + rebuilt);
        Set<ObjectInstance> old = Collections.newSetFromMap(new IdentityHashMap<>());
        old.addAll(discarded.keySet());
        old.addAll(discarded.values());
        for (ObjectInstance o : objects.getActiveObjects()) {
            assertFalse(old.contains(o), "A discarded instance stayed live: " + o);
        }
        for (var oldPair : discarded.entrySet()) {
            var newPair = rebuilt.entrySet().stream()
                    .filter(e -> e.getKey().getSpawn().equals(oldPair.getKey().getSpawn()))
                    .findFirst().orElseThrow();
            assertNotSame(oldPair.getKey(), newPair.getKey());
            assertNotSame(oldPair.getValue(), newPair.getValue());
            assertEquals(oldPair.getKey().getSlotIndex(), newPair.getKey().getSlotIndex(), "Block slot");
            assertEquals(oldPair.getValue().getSlotIndex(), newPair.getValue().getSlotIndex(), "Spikes slot");
        }
        return rebuilt;
    }

    /** Steps idle frames and records the player and every spiked block and its child after each. */
    private static List<String> record(CczRewindStage stage, int frames) {
        List<String> rows = new ArrayList<>();
        for (int f = 0; f < frames; f++) {
            stage.runner.stepIdleFrames(1);
            var sonic = stage.sonic;
            StringBuilder row = new StringBuilder(String.format(
                    "f%d sonic=(%d.%04x,%d.%04x) v=(%d,%d) g=%d air=%s onObj=%s rings=%d hurt=%s",
                    f, sonic.getCentreX(), sonic.getXSubpixelRaw(), sonic.getCentreY(), sonic.getYSubpixelRaw(),
                    sonic.getXSpeed(), sonic.getYSpeed(), sonic.getGSpeed(), sonic.getAir(), sonic.isOnObject(),
                    sonic.getRingCount(), sonic.isHurt()));
            for (var pair : spikedBlocks(stage.objects).entrySet()) {
                CczHiddenBlock block = pair.getKey();
                CczSpikes spikes = pair.getValue();
                row.append(String.format(" | block%d(%d,%d) offset=%d spikes%d(%d,%d) move=%d",
                        block.getSlotIndex(), block.getX(), block.getY(), block.offset(),
                        spikes.getSlotIndex(), spikes.getX(), spikes.getY(), spikes.moveOffset()));
            }
            rows.add(row.toString());
        }
        return rows;
    }

    /** Each live spring-carrying block (low bits 2 or 3) and the one sideways spring spawned at its base. */
    private static Map<CczHiddenBlock, CdSpring> springBlocks(ObjectManager objects) {
        Map<CczHiddenBlock, CdSpring> pairs = new LinkedHashMap<>();
        List<ObjectInstance> active = new ArrayList<>(objects.getActiveObjects());
        for (ObjectInstance o : active) {
            if (!(o instanceof CczHiddenBlock block) || block.isDestroyed()
                    || (block.getSpawn().subtype() & 3) < 2) continue;
            List<CdSpring> children = active.stream()
                    .filter(c -> c instanceof CdSpring s && !s.isDestroyed() && isSpringChildOf(s, block))
                    .map(CdSpring.class::cast)
                    .toList();
            assertEquals(1, children.size(), "Exactly one sideways spring child per block at " + block.getSpawn());
            pairs.put(block, children.getFirst());
        }
        return pairs;
    }

    private static boolean isSpringChildOf(CdSpring spring, CczHiddenBlock block) {
        ObjectSpawn s = spring.getSpawn();
        int expectedSubtype = ((block.getSpawn().subtype() & 1) << 1) | 4;
        return (s.objectId() & 0xFF) == SPRING_ID && s.subtype() == expectedSubtype && s.layoutIndex() < 0
                && s.x() == block.getSpawn().x() && s.y() == block.getSpawn().y();
    }

    private static Map<CczHiddenBlock, CdSpring> assertSpringRebuilt(ObjectManager objects,
                                                                     Map<CczHiddenBlock, CdSpring> discarded) {
        Map<CczHiddenBlock, CdSpring> rebuilt = springBlocks(objects);
        assertEquals(discarded.size(), rebuilt.size(), "Every spring-carrying block must return: " + rebuilt);
        Set<ObjectInstance> old = Collections.newSetFromMap(new IdentityHashMap<>());
        old.addAll(discarded.keySet());
        old.addAll(discarded.values());
        for (ObjectInstance o : objects.getActiveObjects()) {
            assertFalse(old.contains(o), "A discarded instance stayed live: " + o);
        }
        for (var oldPair : discarded.entrySet()) {
            var newPair = rebuilt.entrySet().stream()
                    .filter(e -> e.getKey().getSpawn().equals(oldPair.getKey().getSpawn()))
                    .findFirst().orElseThrow();
            assertNotSame(oldPair.getKey(), newPair.getKey());
            assertNotSame(oldPair.getValue(), newPair.getValue());
            assertEquals(oldPair.getKey().getSlotIndex(), newPair.getKey().getSlotIndex(), "Block slot");
            assertEquals(oldPair.getValue().getSlotIndex(), newPair.getValue().getSlotIndex(), "Spring slot");
        }
        return rebuilt;
    }

    private static List<String> recordSprings(CczRewindStage stage, int frames) {
        List<String> rows = new ArrayList<>();
        for (int f = 0; f < frames; f++) {
            stage.runner.stepIdleFrames(1);
            var sonic = stage.sonic;
            StringBuilder row = new StringBuilder(String.format(
                    "f%d sonic=(%d.%04x,%d.%04x) v=(%d,%d) g=%d air=%s onObj=%s rings=%d hurt=%s",
                    f, sonic.getCentreX(), sonic.getXSubpixelRaw(), sonic.getCentreY(), sonic.getYSubpixelRaw(),
                    sonic.getXSpeed(), sonic.getYSpeed(), sonic.getGSpeed(), sonic.getAir(), sonic.isOnObject(),
                    sonic.getRingCount(), sonic.isHurt()));
            for (var pair : springBlocks(stage.objects).entrySet()) {
                CczHiddenBlock block = pair.getKey();
                CdSpring spring = pair.getValue();
                row.append(String.format(" | block%d(%d,%d) offset=%d spring%d(%d,%d)",
                        block.getSlotIndex(), block.getX(), block.getY(), block.offset(),
                        spring.getSlotIndex(), spring.getX(), spring.getY()));
            }
            rows.add(row.toString());
        }
        return rows;
    }

    private static ObjectManager createIsolatedManager() {
        ObjectManager[] holder = new ObjectManager[1];
        Camera camera = new Camera() {
            @Override public short getX() { return 0; }
            @Override public short getY() { return 0; }
            @Override public short getWidth() { return 320; }
            @Override public short getHeight() { return 224; }
            @Override public boolean isVerticalWrapEnabled() { return false; }
        };
        ObjectServices services = new StubObjectServices() {
            @Override public ObjectManager objectManager() { return holder[0]; }
            @Override public Camera camera() { return camera; }
            @Override public GraphicsManager graphicsManager() { return GraphicsManager.getInstance(); }
        };
        holder[0] = new ObjectManager(List.of(), null, 0, null, null,
                GraphicsManager.getInstance(), camera, services);
        holder[0].reset(0);
        return holder[0];
    }

    private static CdSpring findSpringBySpawn(List<CdSpring> springs, ObjectSpawn spawn) {
        return springs.stream().filter(s -> s.getSpawn().equals(spawn)).findFirst().orElseThrow();
    }

    private static MovingCarrier findCarrier(ObjectManager manager, ObjectSpawn spawn) {
        return manager.getActiveObjects().stream()
                .filter(o -> o instanceof MovingCarrier c && !c.isDestroyed() && c.getSpawn().equals(spawn))
                .map(MovingCarrier.class::cast)
                .findFirst().orElseThrow();
    }

    static final class MovingCarrier extends AbstractObjectInstance implements SpawnRewindRecreatable {
        private int x;
        private int y;

        MovingCarrier(ObjectSpawn spawn) {
            super(spawn, "MovingCarrier");
            this.x = spawn.x();
            this.y = spawn.y();
        }

        CdSpring spawnUnattachedSpring(int sx, int sy) {
            ObjectSpawn spawn = new ObjectSpawn(sx, sy, SPRING_ID, 4, 0, false, 0);
            return spawnChild(() -> new CdSpring(spawn));
        }

        CdSpring spawnAttachedSpring(int sx, int sy, int dx, int dy) {
            ObjectSpawn spawn = new ObjectSpawn(sx, sy, SPRING_ID, 6, 0, false, 0);
            return spawnChild(() -> new CdSpring(spawn).attach(this, dx, dy));
        }

        void moveBy(int dx, int dy) {
            x += dx;
            y += dy;
        }

        @Override public int getX() { return x; }
        @Override public int getY() { return y; }
        @Override public void update(int frameCounter, PlayableEntity player) { }
        @Override public void appendRenderCommands(List<GLCommand> commands) { }
    }
}
