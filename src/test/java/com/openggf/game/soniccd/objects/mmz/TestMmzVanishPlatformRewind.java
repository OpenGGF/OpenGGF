package com.openggf.game.soniccd.objects.mmz;

import com.openggf.game.GameServices;
import com.openggf.game.session.SessionManager;
import com.openggf.game.soniccd.CdStagePayload;
import com.openggf.game.soniccd.SonicCdGameModule;
import com.openggf.game.soniccd.SonicCdZoneRegistry;
import com.openggf.game.soniccd.level.CdLevel;
import com.openggf.game.soniccd.media.CdTestDisc;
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
import java.util.Comparator;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Destructive rewind of Metallic Madness' vanish platforms ({@code VanishPlatformObject}, objects/r8/vanish_platform.asm):
 * a placed subtype-2 platform spawns two subtype-$FF children ({@code loc_20D5D4}, :64-76) that hold the parent's slot in
 * oVar2C and its origin in oVar2E/oVar30. With in-place reuse disabled, a restore taken while Sonic rides a child must
 * rebuild both children in their captured slots and replay the same stand, vanish and return timing as uninterrupted
 * play, across repeated restores (R81A's destructive replay lost both children, then failed to resolve a ridden one).
 */
class TestMmzVanishPlatformRewind {
    @RegisterExtension
    static final CdTestDisc DISC = new CdTestDisc();

    private static final int VANISH_ID = 0x2C;
    private static final int FRAMES = 300;

    @Test
    void failedSecondSpawnDeletesTheParentAndTheFirstChildFollows() throws Exception {
        var disc = DISC.borrow();
        try (var boot = new HeadlessGameBoot(320, 224)) {
            var payload = CdStagePayload.R81A;
            boot.boot(disc, new SonicCdGameModule(), SonicCdZoneRegistry.zoneIndex(payload),
                    SonicCdZoneRegistry.actIndex(payload));
            var objects = GameServices.level().getObjectManager();
            var sonic = GameServices.camera().getFocusedSprite();
            var spawn = new ObjectSpawn(sonic.getCentreX(), sonic.getCentreY(), VANISH_ID, 2, 0, false, 0);
            var timed = new MmzSpinPlatform(new ObjectSpawn(spawn.x(), spawn.y(), 0x2A, 0, 0, false, 0));
            timed.setDebugPlacementSubtype2(1);
            objects.addDynamicObject(timed);
            var parent = new MmzVanishPlatform(spawn);
            objects.addDynamicObject(parent);
            objects.reserveAllButNFreeSlots(1);
            parent.update(0, sonic);
            assertTrue(parent.isDestroyed());
            var parts = children(objects, spawn);
            assertEquals(1, parts.size());
            parts.getFirst().update(0, sonic);
            assertTrue(parts.getFirst().isDestroyed());
            objects.reserveAllButNFreeSlots(0);
            timed.update(0, sonic);
            assertTrue(timed.isDestroyed(), "timed platform needs its partner too");
        }
    }

    @Test
    void childrenSurviveRepeatedDestructiveRestoreWhileRidden() throws Exception {
        var disc = DISC.borrow();
        try (var boot = new HeadlessGameBoot(320, 224)) {
            var payload = CdStagePayload.R81A;
            boot.boot(disc, new SonicCdGameModule(), SonicCdZoneRegistry.zoneIndex(payload),
                    SonicCdZoneRegistry.actIndex(payload));
            var camera = GameServices.camera();
            var sonic = camera.getFocusedSprite();
            var level = (CdLevel) GameServices.level().getCurrentLevel();
            ObjectManager objects = GameServices.level().getObjectManager();
            var runner = new HeadlessTestRunner(sonic);
            for (int i = 0; i < 240 && level.flags().ctrlLocked; i++) runner.stepIdleFrames(1);
            assertFalse(level.flags().ctrlLocked, "Title card should finish within 240 frames");

            ObjectSpawn parentSpawn = level.getObjects().stream()
                    .filter(o -> (o.objectId() & 0xFF) == VANISH_ID && (o.subtype() & 0xFF) == 2)
                    .findFirst()
                    .orElseThrow(() -> new AssertionError("R81A places a subtype-2 vanish platform"));

            place(sonic, parentSpawn.x(), parentSpawn.y() - 0x80);
            camera.updatePosition(true);
            objects.reset(camera.getX());
            runner.stepIdleFrames(1);
            MmzVanishPlatform parent = null;
            for (ObjectInstance o : objects.getActiveObjects()) {
                if (o instanceof MmzVanishPlatform p && !p.isDestroyed() && p.getSpawn().x() == parentSpawn.x()
                        && p.getSpawn().y() == parentSpawn.y()) parent = p;
            }
            assertNotNull(parent, "The placed vanish platform must be live");
            List<MmzVanishPlatform> children = children(objects, parentSpawn);
            assertEquals(2, children.size(), "word_20D806 lists two children");
            List<Integer> childSlots = children.stream().map(MmzVanishPlatform::getSlotIndex).toList();

            // Hold Sonic above the first child (+$20,+$10) until its first stand window (delay $B4) lets him land.
            MmzVanishPlatform ridden = children.getFirst();
            place(sonic, ridden.getX(), ridden.getY() - 0x10 - sonic.getYRadius() - 2);
            int landed = -1;
            for (int i = 0; i < 400 && landed < 0; i++) {
                if (sonic.getAir()) place(sonic, ridden.getX(), ridden.getY() - 0x10 - sonic.getYRadius() - 2);
                runner.stepIdleFrames(1);
                if (!sonic.getAir() && sonic.isOnObject()) landed = i;
            }
            assertTrue(landed >= 0, "Sonic must land on the child when it turns solid");
            runner.stepIdleFrames(4);

            var rewind = SessionManager.getCurrentGameplayMode().getRewindRegistry();
            var snapshot = rewind.capture();
            List<int[]> baseline = record(objects, sonic, runner, childSlots, FRAMES);
            assertTrue(baseline.stream().anyMatch(row -> row[3] == 1),
                    "The ridden child must vanish and drop Sonic inside the window");

            objects.setRewindInPlaceRestoreEnabledForTest(false);
            List<ObjectInstance> previous = new ArrayList<>(children);
            for (int round = 0; round < 3; round++) {
                rewind.restore(snapshot);
                List<ObjectInstance> rebuilt = new ArrayList<>();
                for (int slot : childSlots) {
                    MmzVanishPlatform child = childAt(objects, slot);
                    assertNotNull(child, "Restore " + (round + 1) + " must rebuild the child in slot " + slot);
                    for (ObjectInstance old : previous) assertNotSame(old, child, "destructive restore reuses a child");
                    rebuilt.add(child);
                }
                previous = rebuilt;
                List<int[]> replay = record(objects, sonic, runner, childSlots, FRAMES);
                for (int i = 0; i < FRAMES; i++) {
                    assertArrayEquals(baseline.get(i), replay.get(i), "destructive restore " + (round + 1)
                            + " frame " + i + " [sonicX, sonicY, ySpeed, air, onObject, (present, x, y) per child]");
                }
            }
        }
    }

    private static List<int[]> record(ObjectManager objects, AbstractPlayableSprite sonic, HeadlessTestRunner runner,
                                      List<Integer> childSlots, int frames) {
        List<int[]> rows = new ArrayList<>();
        for (int i = 0; i < frames; i++) {
            runner.stepIdleFrames(1);
            int[] row = new int[5 + childSlots.size() * 3];
            row[0] = sonic.getCentreX();
            row[1] = sonic.getCentreY();
            row[2] = sonic.getYSpeed();
            row[3] = sonic.getAir() ? 1 : 0;
            row[4] = sonic.isOnObject() ? 1 : 0;
            for (int n = 0; n < childSlots.size(); n++) {
                MmzVanishPlatform child = childAt(objects, childSlots.get(n));
                row[5 + n * 3] = child == null ? 0 : 1;
                row[6 + n * 3] = child == null ? 0 : child.getX();
                row[7 + n * 3] = child == null ? 0 : child.getY();
            }
            rows.add(row);
        }
        return rows;
    }

    private static List<MmzVanishPlatform> children(ObjectManager objects, ObjectSpawn parent) {
        List<MmzVanishPlatform> found = new ArrayList<>();
        for (ObjectInstance o : objects.getActiveObjects()) {
            if (o instanceof MmzVanishPlatform p && !p.isDestroyed() && (p.getSpawn().subtype() & 0xFF) == 0xFF
                    && p.getX() > parent.x() && p.getX() <= parent.x() + 0x40
                    && p.getY() > parent.y() && p.getY() <= parent.y() + 0x20) found.add(p);
        }
        found.sort(Comparator.comparingInt(MmzVanishPlatform::getX));
        return found;
    }

    private static MmzVanishPlatform childAt(ObjectManager objects, int slot) {
        for (ObjectInstance o : objects.getActiveObjects()) {
            if (o instanceof MmzVanishPlatform p && !p.isDestroyed() && p.getSlotIndex() == slot) return p;
        }
        return null;
    }

    private static void place(AbstractPlayableSprite sonic, int x, int y) {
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
    }
}
