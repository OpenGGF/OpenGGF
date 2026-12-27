package com.openggf.game.soniccd.objects;

import com.openggf.game.GameServices;
import com.openggf.game.rewind.snapshot.SolidExecutionSnapshot;
import com.openggf.game.session.SessionManager;
import com.openggf.game.soniccd.CdDiscDataSource;
import com.openggf.game.soniccd.CdStagePayload;
import com.openggf.game.soniccd.CdTestMedia;
import com.openggf.game.soniccd.SonicCdGameModule;
import com.openggf.game.soniccd.SonicCdZoneRegistry;
import com.openggf.game.soniccd.level.CdLevel;
import com.openggf.game.soniccd.objects.shared.ObjWwzPohBee;
import com.openggf.game.soniccd.objects.shared.ObjWwzPohMissile;
import com.openggf.game.soniccd.objects.shared.ObjWwzSeesaw;
import com.openggf.game.soniccd.objects.wwz.ObjElectricBeams;
import com.openggf.game.soniccd.objects.wwz.ObjFreezer;
import com.openggf.game.soniccd.objects.wwz.ObjMinomusi;
import com.openggf.game.soniccd.objects.wwz.ObjPiston;
import com.openggf.game.soniccd.objects.wwz.ObjSnakeBlocks;
import com.openggf.level.objects.ObjectInstance;
import com.openggf.level.objects.ObjectManager;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.tests.HeadlessTestRunner;
import com.openggf.tools.HeadlessGameBoot;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Wacky Workbench's dynamic actors through a destructive rewind (every object rebuilt from the capture): a snake-block
 * copy carrying the player (Snake Blocks/Main.asm:288-314) and the Poh-Bee's dive, shot and missile
 * (objects/r6/poh_bee.asm:162-311) replay the frames after the restore point exactly, as do a piston with its solid sides
 * (objects/r6/piston.asm:27-122) and a seesaw whose pad carries the player (objects/r6/seesaw.asm:23-213), restored
 * repeatedly from the same point. So do the beam handler with a Minomusi's silk and spikes
 * (Electric Beams/Main.asm:47-172, Minomusi/Main.asm:47-271), and a freezer's ice block holding the player until it
 * breaks and hurts them (Freezer/Main.asm:83-178, :265-286).
 */
class TestWwzDynamicRewind {
    /** ObjPohBee, entry 49 of Wacky Workbench's object index ({@code CdR6DataLayout}). */
    private static final int POH_BEE = 0x31;

    @Test
    void fullPoolRetiresSnakeControllerWhenItCannotStartAPath() throws Exception {
        try (var disc = CdDiscDataSource.open(CdTestMedia.usaCue());
             var boot = new HeadlessGameBoot(320, 224)) {
            bootStage(boot, disc, CdStagePayload.R61A);
            var objects = GameServices.level().getObjectManager();
            var controller = new ObjSnakeBlocks(new ObjectSpawn(128, 160, 0x2A, 0, 0, false, 0));
            objects.addDynamicObject(controller);
            assertTrue(controller.getSlotIndex() >= 0);
            objects.reserveAllButNFreeSlots(0);
            controller.update(0, null);
            assertTrue(controller.isDestroyed(), "ObjSnakeMain_Main deletes the failed spawner");
        }
    }

    @Test
    void fullPoolTurnsBackAMovingSnakeBlockAndRearmsTheController() throws Exception {
        try (var disc = CdDiscDataSource.open(CdTestMedia.usaCue());
             var boot = new HeadlessGameBoot(320, 224)) {
            bootStage(boot, disc, CdStagePayload.R61A);
            var objects = GameServices.level().getObjectManager();
            var controller = new ObjSnakeBlocks(new ObjectSpawn(128, 160, 0x2A, 0, 0, false, 0));
            objects.addDynamicObject(controller);
            controller.update(0, null);
            var copy = objects.getActiveObjects().stream().filter(TestWwzDynamicRewind::isSnakeCopy)
                    .map(ObjSnakeBlocks.class::cast).findFirst().orElseThrow();
            objects.reserveAllButNFreeSlots(1);
            int last = objects.allocateDynamicSlot();
            assertTrue(last >= 0);

            // Path 0 has more steps. After 64 moving turns and 31 waiting turns it needs a slot.
            for (int i = 0; i < 95; i++) copy.update(i, null);
            assertEquals(0xA, copy.routine(), "start moving back instead of waiting for a missing successor");
            objects.releaseDynamicSlot(last);
            controller.update(96, null);
            assertEquals(2, objects.getActiveObjects().stream().filter(TestWwzDynamicRewind::isSnakeCopy).count(),
                    "the controller starts the next path while the first block returns");
            for (int i = 0; i < 64; i++) copy.update(96 + i, null);
            assertEquals(controller.getY(), copy.getY());
        }
    }

    @Test
    void snakeCopyCarryingThePlayerReturnsWithItsMotion() throws Exception {
        try (var disc = CdDiscDataSource.open(CdTestMedia.usaCue());
             var boot = new HeadlessGameBoot(320, 224)) {
            var sonic = bootStage(boot, disc, CdStagePayload.R61A);
            var objects = GameServices.level().getObjectManager();
            var level = (CdLevel) GameServices.level().getCurrentLevel();
            var runner = new HeadlessTestRunner(sonic);
            // A set away from the pistons ($20), whose own children are outside this test.
            var placed = level.getObjects().stream().filter(o -> o.objectId() == 0x2A)
                    .filter(o -> level.getObjects().stream().noneMatch(p -> p.objectId() == 0x20
                            && Math.abs(p.x() - o.x()) < 0x400))
                    .findFirst().orElseThrow();
            hold(sonic, objects, placed.x(), placed.y() - 0x60);

            ObjSnakeBlocks copy = null;
            for (int i = 0; i < 120 && copy == null; i++) {
                runner.stepIdleFrames(1);
                copy = objects.getActiveObjects().stream().filter(TestWwzDynamicRewind::isSnakeCopy)
                        .map(ObjSnakeBlocks.class::cast).findFirst().orElse(null);
            }
            assertTrue(copy != null, "a snake-block copy is spawned");
            var rewind = SessionManager.getCurrentGameplayMode().getRewindRegistry();
            boolean carried = false;
            for (int i = 0; i < 16 && !carried && !copy.isDestroyed(); i++) {
                sonic.setCentreX((short) copy.getX());
                sonic.setCentreY((short) (copy.getY() - 16 - sonic.getYRadius()));
                sonic.setAir(true);
                sonic.setXSpeed((short) 0);
                sonic.setYSpeed((short) 0x100);
                runner.stepIdleFrames(1);
                var id = objects.captureIdentityContext().requireIdentityTable().encodeObject(copy);
                var solid = (SolidExecutionSnapshot) rewind.capture().get("solid-execution");
                carried = solid.previousStanding().stream().anyMatch(entry -> id.equals(entry.objectId()));
            }
            assertTrue(carried, "the player stands on the moving copy at the restore point");

            objects.setRewindInPlaceRestoreEnabledForTest(false);
            var point = rewind.capture();
            List<String> first = record(runner, objects, sonic, 140, ObjSnakeBlocks.class);
            rewind.restore(point);
            assertTrue(objects.getActiveObjects().stream().anyMatch(TestWwzDynamicRewind::isSnakeCopy),
                    "the copy is rebuilt");
            assertEquals(first, record(runner, objects, sonic, 140, ObjSnakeBlocks.class));
        }
    }

    @Test
    void pohBeeDiveAndMissileReplayAfterRestore() throws Exception {
        try (var disc = CdDiscDataSource.open(CdTestMedia.usaCue());
             var boot = new HeadlessGameBoot(320, 224)) {
            var sonic = bootStage(boot, disc, CdStagePayload.R62B);
            var objects = GameServices.level().getObjectManager();
            var level = (CdLevel) GameServices.level().getCurrentLevel();
            var runner = new HeadlessTestRunner(sonic);
            var rewind = SessionManager.getCurrentGameplayMode().getRewindRegistry();
            ObjWwzPohBee bee = null;
            for (ObjectSpawn spawn : level.getObjects()) {
                if (spawn.objectId() != POH_BEE || spawn.subtype() != 0) continue;
                hold(sonic, objects, spawn.x() + 0x50, spawn.y());
                runner.stepIdleFrames(1);
                bee = objects.getActiveObjects().stream().filter(ObjWwzPohBee.class::isInstance)
                        .map(ObjWwzPohBee.class::cast).filter(b -> b.getSpawn().subtype() == 0).findFirst().orElse(null);
                if (bee != null) break;
            }
            assertTrue(bee != null, "a diving Poh-Bee is in range");
            objects.setRewindInPlaceRestoreEnabledForTest(false);
            // RoutineE (the dive's countdown) and Routine12 (the recovery while the missile is out).
            for (int restoreRoutine : new int[] {0xE, 0x12}) {
                for (int i = 0; i < 0x600 && bee.routine() != restoreRoutine; i++) holdStep(runner, sonic, bee);
                assertEquals(restoreRoutine, bee.routine());
                boolean missile = restoreRoutine == 0x12;
                assertEquals(missile, objects.getActiveObjects().stream().anyMatch(ObjWwzPohMissile.class::isInstance));
                var point = rewind.capture();
                List<String> first = beeRecord(runner, objects, sonic, bee);
                rewind.restore(point);
                bee = objects.getActiveObjects().stream().filter(ObjWwzPohBee.class::isInstance)
                        .map(ObjWwzPohBee.class::cast).filter(b -> b.getSpawn().subtype() == 0).findFirst().orElseThrow();
                assertEquals(missile, objects.getActiveObjects().stream().anyMatch(ObjWwzPohMissile.class::isInstance),
                        "the missile is rebuilt");
                assertEquals(first, beeRecord(runner, objects, sonic, bee), "restore at routine " + restoreRoutine);
            }
        }
    }

    @Test
    void pistonAndItsSidesReturnOnEveryRestore() throws Exception {
        try (var disc = CdDiscDataSource.open(CdTestMedia.usaCue());
             var boot = new HeadlessGameBoot(320, 224)) {
            var sonic = bootStage(boot, disc, CdStagePayload.R61A);
            var objects = GameServices.level().getObjectManager();
            var level = (CdLevel) GameServices.level().getCurrentLevel();
            var runner = new HeadlessTestRunner(sonic);
            var placed = level.getObjects().stream().filter(o -> o.objectId() == 0x20 && o.subtype() < 0x80)
                    .findFirst().orElseThrow();
            // Clear of the column at its highest ($50 up, $28 radius), so nothing pushes the player out of range.
            int holdX = placed.x(), holdY = placed.y() - 0xA0;
            hold(sonic, objects, holdX, holdY);
            for (int i = 0; i < 30 && sides(objects) < 2; i++) runner.stepIdleFrames(1);
            long sides = sides(objects);
            assertTrue(sides >= 2, "the column has spawned its two sides");
            var rewind = SessionManager.getCurrentGameplayMode().getRewindRegistry();
            objects.setRewindInPlaceRestoreEnabledForTest(false);
            var point = rewind.capture();
            List<String> first = pistonRecord(runner, objects, sonic, holdX, holdY);
            // A side deletes itself once its column's slot no longer holds ID $20 (:118-122): the sides must keep their link.
            assertEquals(sides, sides(objects), "the sides follow their columns");
            for (int restore = 0; restore < 3; restore++) {
                rewind.restore(point);
                assertEquals(sides, sides(objects), "the sides are rebuilt");
                assertEquals(first, pistonRecord(runner, objects, sonic, holdX, holdY), "restore " + restore);
                assertEquals(sides, sides(objects), "the rebuilt sides follow their columns");
            }
        }
    }

    @Test
    void seesawPadCarriesThePlayerAndReturnsOnEveryRestore() throws Exception {
        try (var disc = CdDiscDataSource.open(CdTestMedia.usaCue());
             var boot = new HeadlessGameBoot(320, 224)) {
            var sonic = bootStage(boot, disc, CdStagePayload.R61B);
            var objects = GameServices.level().getObjectManager();
            var level = (CdLevel) GameServices.level().getCurrentLevel();
            var runner = new HeadlessTestRunner(sonic);
            var placed = level.getObjects().stream().filter(o -> o.objectId() == 0x2C && o.subtype() == 0)
                    .findFirst().orElseThrow();
            hold(sonic, objects, placed.x() - 0x80, placed.y() - 0x80);
            for (int i = 0; i < 30 && pads(objects).size() < 2; i++) runner.stepIdleFrames(1);
            assertEquals(2, pads(objects).size(), "the seesaw has spawned its pads");
            // The raised pad (var_2a, $28 left and $18 above the body, :34-39); a rider there starts the push-up (:84-104).
            for (int i = 0; i < 16 && !(objects.getRidingObject(sonic) instanceof ObjWwzSeesaw.Pad); i++) {
                var pad = pads(objects).stream().min(java.util.Comparator.comparingInt(ObjectInstance::getX)).orElseThrow();
                sonic.setCentreX((short) pad.getX());
                sonic.setCentreY((short) (pad.getY() - 8 - sonic.getYRadius()));
                sonic.setAir(true);
                sonic.setXSpeed((short) 0);
                sonic.setYSpeed((short) 0x100);
                GameServices.camera().updatePosition(true);              // TopSolidObject skips a pad not drawn last frame
                runner.stepIdleFrames(1);
            }
            // TopSolidObject runs with a0 = the pad (:77-81): the pad, not the body, is the standing owner.
            assertInstanceOf(ObjWwzSeesaw.Pad.class, objects.getRidingObject(sonic), "the pad holds the rider");
            var rewind = SessionManager.getCurrentGameplayMode().getRewindRegistry();
            objects.setRewindInPlaceRestoreEnabledForTest(false);
            var point = rewind.capture();
            List<String> first = seesawRecord(runner, objects, sonic);
            // A pad deletes itself once its body's slot no longer holds ID $2C (SeesawChildObject, :205-213).
            assertEquals(2, pads(objects).size(), "the pads stay with their body");
            for (int restore = 0; restore < 3; restore++) {
                rewind.restore(point);
                assertEquals(2, pads(objects).size(), "the pads are rebuilt");
                assertInstanceOf(ObjWwzSeesaw.Pad.class, objects.getRidingObject(sonic), "the rebuilt pad holds the rider");
                assertEquals(first, seesawRecord(runner, objects, sonic), "restore " + restore);
                assertEquals(2, pads(objects).size(), "the rebuilt pads stay with their body");
            }
        }
    }

    @Test
    void beamHandlerAndMinomusiPartsReturnOnEveryRestore() throws Exception {
        try (var disc = CdDiscDataSource.open(CdTestMedia.usaCue());
             var boot = new HeadlessGameBoot(320, 224)) {
            var sonic = bootStage(boot, disc, CdStagePayload.R61B);
            var objects = GameServices.level().getObjectManager();
            var level = (CdLevel) GameServices.level().getCurrentLevel();
            var runner = new HeadlessTestRunner(sonic);
            // A bagworm among the beams, above camera Y $400 so the handler's timer runs (:64-68).
            var placed = level.getObjects().stream().filter(o -> o.objectId() == 0x33 && o.subtype() == 0
                    && o.y() < 0x300 && level.getObjects().stream().anyMatch(b -> b.objectId() == 0x21
                    && Math.abs(b.x() - o.x()) < 0x80)).findFirst().orElseThrow();
            // Below it, inside ObjMinomusi_CheckPlayer's box ($28 to $A0 under it, :116-129), clear of its drop.
            int holdX = placed.x(), holdY = placed.y() + 8 + 0x80;
            hold(sonic, objects, holdX, holdY);
            for (int i = 0; i < 8 && minomusiParts(objects, holdX) == 0; i++) {
                holdStep(runner, sonic, holdX, holdY);
            }
            assertEquals(1, minomusiParts(objects, holdX), "initial silk");
            var body = objects.getActiveObjects().stream().filter(ObjMinomusi.class::isInstance)
                    .filter(o -> o.getX() == holdX && o.getSpawn().y() == placed.y()).findFirst().orElseThrow();
            // MinomusiObject_0_Routine2 (objects/r6/minomusi.asm:77-85) counts the silk's
            // creation turn. Routine6 moves immediately, as does the silk in its later slot.
            for (int i = 0; i < 120; i++) holdStep(runner, sonic, holdX, holdY);
            assertEquals(placed.y() + 8, body.getY());
            for (int i = 1; i <= 12; i++) {
                holdStep(runner, sonic, holdX, holdY);
                assertEquals(placed.y() + 8 + Math.min(95, i * 8), body.getY(), "drop step " + i);
            }
            // RoutineE starts animating immediately. The thirtieth entry arms the spikes.
            for (int i = 1; i <= 30; i++) {
                holdStep(runner, sonic, holdX, holdY);
                assertEquals(i == 30 ? 2 : 1, minomusiParts(objects, holdX), "attack step " + i);
            }
            for (int i = 0; i < 0x600 && !(handler(objects) != null && minomusiParts(objects, holdX) == 2); i++) {
                holdStep(runner, sonic, holdX, holdY);
            }
            assertTrue(handler(objects) != null, "a placed beam has allocated the handler");
            assertEquals(2, minomusiParts(objects, holdX), "the attack has allocated the spikes beside the silk");
            var rewind = SessionManager.getCurrentGameplayMode().getRewindRegistry();
            objects.setRewindInPlaceRestoreEnabledForTest(false);
            var point = rewind.capture();
            List<String> first = beamRecord(runner, objects, sonic, holdX, holdY);
            assertTrue(first.stream().anyMatch(f -> f.contains("handler 4")), "the handler flashes in the window");
            assertTrue(first.stream().anyMatch(f -> f.contains("parts 1")),
                    "the spikes delete in the window (ObjMinomusiSpikes, :236-246)");
            for (int restore = 0; restore < 3; restore++) {
                rewind.restore(point);
                assertTrue(handler(objects) != null, "the handler is rebuilt");
                assertEquals(2, minomusiParts(objects, holdX), "the silk and spikes are rebuilt");
                assertEquals(first, beamRecord(runner, objects, sonic, holdX, holdY), "restore " + restore);
            }
        }
    }

    @Test
    void fullPoolLeavesSonicFreeUntilTheNozzleCanAllocateIce() throws Exception {
        try (var disc = CdDiscDataSource.open(CdTestMedia.usaCue());
             var boot = new HeadlessGameBoot(320, 224)) {
            var sonic = bootStage(boot, disc, CdStagePayload.R61B);
            var objects = GameServices.level().getObjectManager();
            int x = sonic.getCentreX(), y = sonic.getCentreY();
            var machine = new ObjFreezer(new ObjectSpawn(x, y - 36, 5, 0, 0, false, 0));
            objects.addDynamicObject(machine);
            for (int i = 0; i < 120; i++) machine.update(i, sonic);
            var nozzle = objects.getActiveObjects().stream()
                    .filter(o -> o instanceof ObjFreezer && o.getName().equals("FreezerPart")
                            && o.getX() == x && o.getY() == y)
                    .map(ObjFreezer.class::cast).findFirst().orElseThrow();
            objects.reserveAllButNFreeSlots(1);
            int last = objects.allocateDynamicSlot();
            assertTrue(last >= 0);
            for (int i = 0; i < 12; i++) nozzle.update(i, sonic);
            assertTrue(!sonic.isObjectControlled() && !sonic.isHidden());
            objects.releaseDynamicSlot(last);
            nozzle.update(12, sonic);
            assertTrue(sonic.isObjectControlled() && sonic.isHidden());
        }
    }

    @Test
    void iceBlockHoldsReleasesAndHurtsThePlayerOnEveryRestore() throws Exception {
        try (var disc = CdDiscDataSource.open(CdTestMedia.usaCue());
             var boot = new HeadlessGameBoot(320, 224)) {
            var sonic = bootStage(boot, disc, CdStagePayload.R61B);
            var objects = GameServices.level().getObjectManager();
            var level = (CdLevel) GameServices.level().getCurrentLevel();
            var runner = new HeadlessTestRunner(sonic);
            var placed = level.getObjects().stream().filter(o -> o.objectId() == 0x05).findFirst().orElseThrow();
            // On the nozzle, 36 below the machine (ObjFreezer_Main, :44-65), until its animation 1 freezes the player.
            int holdX = placed.x(), holdY = placed.y() + 36;
            hold(sonic, objects, holdX, holdY);
            sonic.setRingCount(10);                                   // HurtPlayer scatters them rather than killing
            for (int i = 0; i < 0x300 && !sonic.isObjectControlled(); i++) holdStep(runner, sonic, holdX, holdY);
            assertTrue(sonic.isObjectControlled() && sonic.isHidden(), "the ice block holds the player");
            var rewind = SessionManager.getCurrentGameplayMode().getRewindRegistry();
            objects.setRewindInPlaceRestoreEnabledForTest(false);
            var point = rewind.capture();
            long held = freezerParts(objects);
            List<String> first = freezerRecord(runner, objects, sonic);
            assertTrue(first.getFirst().startsWith("held") && first.stream().anyMatch(f -> f.startsWith("free hurt")),
                    "the block breaks, releases and hurts the player");
            for (int restore = 0; restore < 3; restore++) {
                rewind.restore(point);
                assertEquals(held, freezerParts(objects), "the nozzle and ice block are rebuilt");
                assertTrue(sonic.isObjectControlled() && sonic.isHidden(), "the rebuilt block still holds the player");
                assertEquals(first, freezerRecord(runner, objects, sonic), "restore " + restore);
            }
        }
    }

    private static List<String> beamRecord(HeadlessTestRunner runner, ObjectManager objects,
                                           AbstractPlayableSprite sonic, int x, int y) {
        var out = new ArrayList<String>();
        for (int i = 0; i < 520; i++) {
            holdStep(runner, sonic, x, y);
            var handler = handler(objects);
            var frame = new StringBuilder(sonic.isHurt() + " handler "
                    + (handler == null ? "-" : handler.routine() + "/" + handler.beamMode()) + " parts "
                    + minomusiParts(objects, x));
            for (var o : objects.getActiveObjects()) {
                if (o instanceof ObjMinomusi || isMinomusiPart(o)) frame.append(describe(o));
            }
            out.add(frame.toString());
        }
        return out;
    }

    /** Idle input: the block lands, the 15 frames for a jump pass, and HurtPlayer breaks it (:109-150). */
    private static List<String> freezerRecord(HeadlessTestRunner runner, ObjectManager objects,
                                              AbstractPlayableSprite sonic) {
        var out = new ArrayList<String>();
        for (int i = 0; i < 160; i++) {
            runner.stepIdleFrames(1);
            var frame = new StringBuilder((sonic.isObjectControlled() ? "held " : "free ")
                    + (sonic.isHurt() ? "hurt " : "- ") + sonic.getDead() + " " + sonic.getRingCount() + " "
                    + sonic.isHidden() + " " + sonic.getCentreX() + "," + sonic.getCentreY() + " " + sonic.getYSpeed());
            for (var o : objects.getActiveObjects()) {
                if (o instanceof ObjFreezer f) {
                    frame.append(describe(o)).append('/').append(f.routine()).append('/').append(f.mapFrame());
                }
            }
            out.add(frame.toString());
        }
        return out;
    }

    private static ObjElectricBeams handler(ObjectManager objects) {
        return objects.getActiveObjects().stream().filter(o -> o instanceof ObjElectricBeams b && b.isHandler()
                && !o.isDestroyed()).map(ObjElectricBeams.class::cast).findFirst().orElse(null);
    }

    /** The silk and spikes of the bagworm at {@code x}: both copy its X (:76, :213). */
    private static long minomusiParts(ObjectManager objects, int x) {
        return objects.getActiveObjects().stream().filter(o -> isMinomusiPart(o) && !o.isDestroyed() && o.getX() == x)
                .count();
    }

    private static boolean isMinomusiPart(ObjectInstance o) {
        return o.getClass().getSimpleName().equals("ObjMinomusiPart");
    }

    private static long freezerParts(ObjectManager objects) {
        return objects.getActiveObjects().stream().filter(o -> o instanceof ObjFreezer && !o.isDestroyed()
                && o.getName().equals("FreezerPart")).count();
    }

    private static void holdStep(HeadlessTestRunner runner, AbstractPlayableSprite sonic, int x, int y) {
        sonic.setCentreX((short) x);
        sonic.setCentreY((short) y);
        sonic.setAir(true);
        sonic.setXSpeed((short) 0);
        sonic.setYSpeed((short) 0);
        runner.stepIdleFrames(1);
    }

    /** A full cycle: up in 10 frames, 60 raised, down in 80, 60 lowered (ObjPiston_Move, :90-119). */
    private static List<String> pistonRecord(HeadlessTestRunner runner, ObjectManager objects,
                                             AbstractPlayableSprite sonic, int x, int y) {
        var out = new ArrayList<String>();
        for (int i = 0; i < 220; i++) {
            sonic.setCentreX((short) x);
            sonic.setCentreY((short) y);
            sonic.setAir(true);
            sonic.setXSpeed((short) 0);
            sonic.setYSpeed((short) 0);
            runner.stepIdleFrames(1);
            var frame = new StringBuilder();
            for (var o : objects.getActiveObjects()) {
                if (o instanceof ObjPiston piston) frame.append(describe(o)).append('/').append(piston.offset());
            }
            out.add(frame.toString());
        }
        return out;
    }

    private static List<String> seesawRecord(HeadlessTestRunner runner, ObjectManager objects,
                                             AbstractPlayableSprite sonic) {
        var out = new ArrayList<String>();
        for (int i = 0; i < 160; i++) {
            runner.stepIdleFrames(1);
            var riding = objects.getRidingObject(sonic);
            var frame = new StringBuilder(sonic.getCentreX() + "," + sonic.getCentreY() + " on "
                    + (riding == null ? "-" : describe(riding)));
            for (var o : objects.getActiveObjects()) {
                if (o instanceof ObjWwzSeesaw || o instanceof ObjWwzSeesaw.Pad) frame.append(describe(o));
            }
            out.add(frame.toString());
        }
        return out;
    }

    private static long sides(ObjectManager objects) {
        return objects.getActiveObjects().stream().filter(o -> o instanceof ObjPiston && !o.isDestroyed()
                && o.getSpawn().subtype() == 0xFF).count();
    }

    private static List<ObjectInstance> pads(ObjectManager objects) {
        return objects.getActiveObjects().stream().filter(o -> o instanceof ObjWwzSeesaw.Pad && !o.isDestroyed()).toList();
    }

    private static List<String> beeRecord(HeadlessTestRunner runner, ObjectManager objects,
                                          AbstractPlayableSprite sonic, ObjWwzPohBee bee) {
        var frames = new ArrayList<String>();
        for (int i = 0; i < 0x50; i++) {
            holdStep(runner, sonic, bee);
            var frame = new StringBuilder(bee.routine() + " " + bee.mapFrame() + " " + bee.spriteFlip());
            for (var o : objects.getActiveObjects()) {
                if (o instanceof ObjWwzPohBee || o instanceof ObjWwzPohMissile) frame.append(describe(o));
            }
            frames.add(frame.toString());
        }
        return frames;
    }

    /** Keeps the player inside the bee's corridor (PohBeeCheckTurnaround, objects/r6/poh_bee.asm:96-125), clear of it. */
    private static void holdStep(HeadlessTestRunner runner, AbstractPlayableSprite sonic, ObjWwzPohBee bee) {
        sonic.setCentreX((short) (bee.getX() + 0x50));
        sonic.setCentreY((short) bee.getY());
        sonic.setAir(true);
        sonic.setXSpeed((short) 0);
        sonic.setYSpeed((short) 0);
        runner.stepIdleFrames(1);
    }

    private static List<String> record(HeadlessTestRunner runner, ObjectManager objects, AbstractPlayableSprite sonic,
                                       int frames, Class<?> type) {
        var out = new ArrayList<String>();
        for (int i = 0; i < frames; i++) {
            runner.stepIdleFrames(1);
            var frame = new StringBuilder(sonic.getCentreX() + "," + sonic.getCentreY());
            for (var o : objects.getActiveObjects()) if (type.isInstance(o)) frame.append(describe(o));
            out.add(frame.toString());
        }
        return out;
    }

    private static String describe(ObjectInstance o) {
        return " " + o.getClass().getSimpleName() + "@" + o.getX() + "," + o.getY() + (o.isDestroyed() ? "x" : "");
    }

    private static boolean isSnakeCopy(ObjectInstance o) {
        return o instanceof ObjSnakeBlocks && !o.isDestroyed() && o.getSpawn().subtype() == 0xFF;
    }

    private static void hold(AbstractPlayableSprite sonic, ObjectManager objects, int x, int y) {
        sonic.setCentreX((short) x);
        sonic.setCentreY((short) y);
        sonic.setAir(true);
        var camera = GameServices.camera();
        camera.updatePosition(true);
        objects.reset(camera.getX());
    }

    private static AbstractPlayableSprite bootStage(HeadlessGameBoot boot, CdDiscDataSource disc, CdStagePayload payload)
            throws Exception {
        boot.boot(disc, new SonicCdGameModule(), SonicCdZoneRegistry.zoneIndex(payload),
                SonicCdZoneRegistry.actIndex(payload));
        var sonic = GameServices.camera().getFocusedSprite();
        var level = (CdLevel) GameServices.level().getCurrentLevel();
        var runner = new HeadlessTestRunner(sonic);
        // Stage entry can rebuild the population. Take actor references only after the player has control.
        for (int i = 0; i < 240 && level.flags().ctrlLocked; i++) runner.stepIdleFrames(1);
        assertTrue(!level.flags().ctrlLocked, "Stage never released control");
        return sonic;
    }
}
