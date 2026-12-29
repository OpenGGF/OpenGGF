package com.openggf.game.soniccd;

import com.openggf.game.GameServices;
import com.openggf.game.session.SessionManager;
import com.openggf.game.soniccd.level.CdLevel;
import com.openggf.game.soniccd.media.CdTestDisc;
import com.openggf.game.soniccd.objects.ccz.CczBlock;
import com.openggf.game.soniccd.objects.shared.ObjQqzPlatform;
import com.openggf.game.soniccd.objects.shared.SharedAttachedSpring;
import com.openggf.level.objects.ObjectInstance;
import com.openggf.level.objects.ObjectManager;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.physics.Direction;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.tests.HeadlessTestRunner;
import com.openggf.tools.HeadlessGameBoot;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Destructive rewind of the shared attached spring on Collision Chaos' moving block (R31B, block placed at
 * (2416,1195), {@code ObjBlock} subtype 2; its neighbour at (2384,1195) is subtype 1 and carries none): the spring at
 * (2416,1173) is a dynamic child spawned by
 * {@code SpawnObjectAfter} with {@code oVar34} naming the block. A restore with in-place reuse disabled must rebuild
 * both in their captured slots, keep the spring following the rebuilt block at its {@code oVar38}/{@code oVar39}
 * offset, and give the same launch and trajectory as uninterrupted play, across repeated restores and from a
 * mid-animation capture. Quartz Quadrant's sliding platform checks a parent with two springs, each with its own
 * {@code obj.var_38}.
 */
class TestCdAttachedSpringRewind {
    @RegisterExtension
    static final CdTestDisc DISC = new CdTestDisc();

    /** ObjBlock, object $21. */
    private static final int BLOCK_ID = 0x21;
    /** ObjBlock's spring: oVar38 = 0, oVar39 = $EA (Block/Main.asm init). */
    private static final int OFFSET_Y = -0x16;
    private static final int FRAMES_AFTER_LAUNCH = 24;

    /** The past (R31B, the reported stage): the block stands still ({@code tst.b timeZone; beq.s .End}). */
    @Test
    void pastBlockSpringSurvivesDestructiveRewindAndReplaysLaunch() throws Exception {
        verify(CdStagePayload.R31B, 2416, 1195, false);
    }

    /**
     * The present (R32A; R31A has no spring block): the block runs its motion records, so the rebuilt spring must
     * follow the rebuilt block.
     */
    @Test
    void movingBlockSpringFollowsRebuiltBlockAcrossDestructiveRewind() throws Exception {
        verify(CdStagePayload.R32A, 6480, 1048, true);
    }

    /**
     * R51A's platform at (1120,672), type 14 (PlatformMoveX48), spawns two springs ({@code PlatformSpawnSpring},
     * objects/r5/platform.asm:552-566, d2 = -$10 and $10, var_39 = -$18). Each rebuilt spring keeps its slot and its
     * own X offset while the rebuilt platform slides. The setup runs during the title card, whose dormant
     * presentation probe ({@code DormantObjectLayer.prepareAtFrameBoundary}) already restores the population each
     * frame, so the springs must also survive that ordinary-play restore with their offsets.
     */
    @Test
    void qqzPlatformSpringsKeepTheirSlotsAndOffsetsAcrossDestructiveRewind() throws Exception {
        var disc = DISC.borrow();
        try (var boot = new HeadlessGameBoot(320, 224)) {
            var payload = CdStagePayload.R51A;
            boot.boot(disc, new SonicCdGameModule(), SonicCdZoneRegistry.zoneIndex(payload),
                    SonicCdZoneRegistry.actIndex(payload));
            var camera = GameServices.camera();
            var sonic = camera.getFocusedSprite();
            ObjectManager objects = GameServices.level().getObjectManager();
            var runner = new HeadlessTestRunner(sonic);
            runner.stepIdleFrames(1);
            place(sonic, 1120, 672 - 0x60);
            camera.updatePosition(true);
            objects.reset(camera.getX());
            runner.stepIdleFrames(2);
            ObjQqzPlatform platform = null;
            for (ObjectInstance o : objects.getActiveObjects()) {
                if (o instanceof ObjQqzPlatform p && p.getSpawn().x() == 1120 && p.getSpawn().y() == 672) platform = p;
            }
            assertNotNull(platform, "R51A platform (1120,672) must be live");
            assertEquals(14, platform.getSpawn().subtype() & 0x1F);
            int platformSlot = platform.getSlotIndex();
            List<Integer> springSlots = new ArrayList<>();
            List<Integer> offsets = new ArrayList<>();
            for (ObjectInstance o : objects.getActiveObjects()) {
                if (o instanceof SharedAttachedSpring s && !s.isDestroyed() && s.getY() == platform.getY() - 0x18
                        && Math.abs(s.getX() - platform.getX()) <= 0x20) {
                    springSlots.add(s.getSlotIndex());
                    offsets.add(s.getX() - platform.getX());
                }
            }
            assertEquals(List.of(-0x10, 0x10), offsets.stream().sorted().toList(), "Two springs, d2 = -$10 and $10");

            var rewind = SessionManager.getCurrentGameplayMode().getRewindRegistry();
            var snapshot = rewind.capture();
            List<int[]> baseline = recordPlatform(objects, runner, platformSlot, springSlots, offsets, 40);
            assertTrue(baseline.stream().mapToInt(row -> row[0]).distinct().count() > 1, "The platform must slide");

            objects.setRewindInPlaceRestoreEnabledForTest(false);
            List<ObjectInstance> previous = new ArrayList<>();
            for (int round = 0; round < 2; round++) {
                rewind.restore(snapshot);
                for (int slot : springSlots) {
                    SharedAttachedSpring rebuilt = springAt(objects, slot);
                    assertNotNull(rebuilt, "Restore must rebuild the spring in slot " + slot);
                    for (ObjectInstance old : previous) assertNotSame(old, rebuilt);
                }
                previous.clear();
                for (int slot : springSlots) previous.add(springAt(objects, slot));
                assertFrames(baseline, recordPlatform(objects, runner, platformSlot, springSlots, offsets, 40),
                        "QQZ destructive restore " + (round + 1));
            }
        }
    }

    private static List<int[]> recordPlatform(ObjectManager objects, HeadlessTestRunner runner, int platformSlot,
                                              List<Integer> springSlots, List<Integer> offsets, int frames) {
        List<int[]> rows = new ArrayList<>();
        for (int i = 0; i < frames; i++) {
            runner.stepIdleFrames(1);
            ObjQqzPlatform platform = null;
            for (ObjectInstance o : objects.getActiveObjects()) {
                if (o instanceof ObjQqzPlatform p && !p.isDestroyed() && p.getSlotIndex() == platformSlot) platform = p;
            }
            assertNotNull(platform, "platform frame " + i);
            int[] row = new int[9];
            row[0] = platform.getX();
            row[1] = platform.getY();
            for (int n = 0; n < springSlots.size(); n++) {
                SharedAttachedSpring spring = springAt(objects, springSlots.get(n));
                assertNotNull(spring, "spring slot " + springSlots.get(n) + " frame " + i);
                assertEquals(platform.getX() + offsets.get(n), spring.getX(), "spring X offset, frame " + i);
                assertEquals(platform.getY() - 0x18, spring.getY(), "spring Y offset, frame " + i);
                row[2 + n * 2] = spring.getX();
                row[3 + n * 2] = spring.getY();
            }
            rows.add(row);
        }
        return rows;
    }

    private static void verify(CdStagePayload payload, int blockX, int blockY, boolean blockMoves) throws Exception {
        var disc = DISC.borrow();
        try (var boot = new HeadlessGameBoot(320, 224)) {
            boot.boot(disc, new SonicCdGameModule(), SonicCdZoneRegistry.zoneIndex(payload),
                    SonicCdZoneRegistry.actIndex(payload));
            var camera = GameServices.camera();
            var sonic = camera.getFocusedSprite();
            var level = (CdLevel) GameServices.level().getCurrentLevel();
            ObjectManager objects = GameServices.level().getObjectManager();
            var runner = new HeadlessTestRunner(sonic);
            for (int i = 0; i < 240 && level.flags().ctrlLocked; i++) runner.stepIdleFrames(1);
            assertFalse(level.flags().ctrlLocked, "Title card should finish within 240 frames");

            ObjectSpawn blockSpawn = level.getObjects().stream()
                    .filter(o -> (o.objectId() & 0xFF) == BLOCK_ID && o.x() == blockX && o.y() == blockY)
                    .findFirst()
                    .orElseThrow(() -> new AssertionError(payload + " places a block at (" + blockX + "," + blockY + ")"));
            assertTrue((blockSpawn.subtype() & 0xFF) >= 2, payload + " block carries a spring: " + blockSpawn);
            short springSpeed = (short) ((blockSpawn.subtype() & 1) != 0 ? -0x0A00 : -0x1000);

            // Load the block in range, let ObjBlock_Init spawn its spring, then hold Sonic just above the spring.
            place(sonic, blockX, blockY - 0x80);
            camera.updatePosition(true);
            objects.reset(camera.getX());
            runner.stepIdleFrames(1);
            CczBlock block = block(objects, blockSpawn);
            assertNotNull(block, "Block must be live");
            SharedAttachedSpring spring = springOf(objects, block);
            assertNotNull(spring, "ObjBlock_Init must attach a spring that follows the block");
            assertTrue(spring.getSlotIndex() > block.getSlotIndex(), "SpawnObjectAfter: the spring follows its block");
            place(sonic, spring.getX(), spring.getY() - 8 - sonic.getYRadius() - 6);
            camera.updatePosition(true);
            int blockSlot = block.getSlotIndex();
            int springSlot = spring.getSlotIndex();

            var rewind = SessionManager.getCurrentGameplayMode().getRewindRegistry();
            var approach = rewind.capture();

            // Uninterrupted play: Sonic lands on the spring and is launched; record the following frames.
            int launchFrame = -1;
            for (int i = 0; i < 30 && launchFrame < 0; i++) {
                runner.stepIdleFrames(1);
                if (sonic.getYSpeed() == springSpeed) launchFrame = i + 1;
            }
            assertTrue(launchFrame > 0, "Sonic must be launched by the attached spring");
            int frames = launchFrame + FRAMES_AFTER_LAUNCH;
            objects.setRewindInPlaceRestoreEnabledForTest(true);
            rewind.restore(approach);
            List<int[]> baseline = record(objects, sonic, runner, blockSlot, springSlot, frames);
            int[] launched = baseline.get(launchFrame - 1);
            assertEquals(springSpeed, (short) launched[3], "ObjSpring_Main_Up sets the launch speed");
            assertEquals(1, launched[4], "The launch puts Sonic in the air");
            assertEquals(blockMoves, baseline.stream().mapToInt(row -> row[5]).distinct().count() > 1,
                    payload + " block motion: " + baseline.stream().map(r -> r[5] + "," + r[6]).distinct().toList());

            // Destructive restore, twice: new instances in the captured slots, the same launch and trajectory.
            objects.setRewindInPlaceRestoreEnabledForTest(false);
            ObjectInstance previous = spring;
            for (int round = 0; round < 2; round++) {
                rewind.restore(approach);
                SharedAttachedSpring rebuilt = springAt(objects, springSlot);
                CczBlock rebuiltBlock = blockAt(objects, blockSlot);
                assertNotNull(rebuilt, "Restore must rebuild the attached spring in its captured slot");
                assertNotNull(rebuiltBlock, "Restore must rebuild the block in its captured slot");
                assertNotSame(previous, rebuilt, "Destructive restore must construct a new spring");
                assertEquals(1, springsOn(objects, rebuiltBlock), "Exactly one spring rides the block");
                assertEquals(rebuiltBlock.getX(), rebuilt.getX());
                assertEquals(rebuiltBlock.getY() + OFFSET_Y, rebuilt.getY());
                previous = rebuilt;
                List<int[]> replay = record(objects, sonic, runner, blockSlot, springSlot, frames);
                assertFrames(baseline, replay, "destructive restore " + (round + 1));
            }

            // A capture while the spring animates after the launch rebuilds mid-animation.
            rewind.restore(approach);
            runner.stepIdleFrames(launchFrame + 1);
            var midAnimation = rewind.capture();
            int recovery = nextLaunch(objects, sonic, runner, springSlot, springSpeed);
            assertTrue(recovery > 1, "The spring must finish its animation before it can launch again");
            rewind.restore(midAnimation);
            SharedAttachedSpring animating = springAt(objects, springSlot);
            assertNotNull(animating, "Mid-animation restore must rebuild the spring");
            assertNotSame(previous, animating);
            assertFrames(baseline.subList(launchFrame + 1, frames),
                    record(objects, sonic, runner, blockSlot, springSlot, frames - launchFrame - 1),
                    "mid-animation restore");
            rewind.restore(midAnimation);
            assertEquals(recovery, nextLaunch(objects, sonic, runner, springSlot, springSpeed),
                    "Reconstructing a raised spring must not restart its cooldown");
        }
    }

    // Try the top on every update to measure when the animated spring can launch Sonic again.
    private static int nextLaunch(ObjectManager objects, AbstractPlayableSprite sonic, HeadlessTestRunner runner,
                                  int springSlot, short speed) {
        for (int i = 1; i <= FRAMES_AFTER_LAUNCH; i++) {
            SharedAttachedSpring spring = springAt(objects, springSlot);
            place(sonic, spring.getX(), spring.getY() - 8 - sonic.getYRadius());
            runner.stepIdleFrames(1);
            if (sonic.getYSpeed() == speed) return i;
        }
        throw new AssertionError("Spring never became ready");
    }

    private static List<int[]> record(ObjectManager objects, AbstractPlayableSprite sonic, HeadlessTestRunner runner,
                                      int blockSlot, int springSlot, int frames) {
        List<int[]> rows = new ArrayList<>();
        for (int i = 0; i < frames; i++) {
            runner.stepIdleFrames(1);
            CczBlock block = blockAt(objects, blockSlot);
            SharedAttachedSpring spring = springAt(objects, springSlot);
            assertNotNull(block, "block frame " + i);
            assertNotNull(spring, "spring frame " + i);
            assertEquals(block.getX(), spring.getX(), "spring follows block X, frame " + i);
            assertEquals(block.getY() + OFFSET_Y, spring.getY(), "spring follows block Y, frame " + i);
            rows.add(new int[] {sonic.getCentreX(), sonic.getCentreY(), sonic.getXSpeed(), sonic.getYSpeed(),
                    sonic.getAir() ? 1 : 0, block.getX(), block.getY(), spring.getX(), spring.getY()});
        }
        return rows;
    }

    private static void assertFrames(List<int[]> expected, List<int[]> actual, String label) {
        assertEquals(expected.size(), actual.size(), label + " frame count");
        String[] names = {"sonic x", "sonic y", "x speed", "y speed", "air", "block x", "block y", "spring x", "spring y"};
        for (int i = 0; i < expected.size(); i++) {
            for (int c = 0; c < names.length; c++) {
                assertEquals(expected.get(i)[c], actual.get(i)[c], label + ": " + names[c] + " at frame " + i);
            }
        }
    }

    private static void place(AbstractPlayableSprite sonic, int x, int y) {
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
    }

    private static CczBlock block(ObjectManager objects, ObjectSpawn spawn) {
        for (ObjectInstance o : objects.getActiveObjects()) {
            if (o instanceof CczBlock b && !b.isDestroyed() && b.getSpawn().x() == spawn.x()
                    && b.getSpawn().y() == spawn.y()) return b;
        }
        return null;
    }

    private static SharedAttachedSpring springOf(ObjectManager objects, CczBlock block) {
        for (ObjectInstance o : objects.getActiveObjects()) {
            if (o instanceof SharedAttachedSpring s && !s.isDestroyed() && s.getX() == block.getX()
                    && s.getY() == block.getY() + OFFSET_Y) return s;
        }
        return null;
    }

    private static int springsOn(ObjectManager objects, CczBlock block) {
        int count = 0;
        for (ObjectInstance o : objects.getActiveObjects()) {
            if (o instanceof SharedAttachedSpring s && !s.isDestroyed() && s.getX() == block.getX()
                    && s.getY() == block.getY() + OFFSET_Y) count++;
        }
        return count;
    }

    private static SharedAttachedSpring springAt(ObjectManager objects, int slot) {
        for (ObjectInstance o : objects.getActiveObjects()) {
            if (o instanceof SharedAttachedSpring s && !s.isDestroyed() && s.getSlotIndex() == slot) return s;
        }
        return null;
    }

    private static CczBlock blockAt(ObjectManager objects, int slot) {
        for (ObjectInstance o : objects.getActiveObjects()) {
            if (o instanceof CczBlock b && !b.isDestroyed() && b.getSlotIndex() == slot) return b;
        }
        return null;
    }
}
