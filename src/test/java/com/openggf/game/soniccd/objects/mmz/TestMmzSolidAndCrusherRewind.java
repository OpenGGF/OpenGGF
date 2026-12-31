package com.openggf.game.soniccd.objects.mmz;

import com.openggf.game.GameServices;
import com.openggf.game.session.SessionManager;
import com.openggf.game.soniccd.CdDiscDataSource;
import com.openggf.game.soniccd.CdStagePayload;
import com.openggf.game.soniccd.SonicCdGameModule;
import com.openggf.game.soniccd.SonicCdZoneRegistry;
import com.openggf.game.soniccd.level.CdLevel;
import com.openggf.game.soniccd.media.CdTestDisc;
import com.openggf.game.soniccd.objects.shared.ObjMmzSeesaw;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectInstance;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.ReevaluatingSolidObject;
import com.openggf.level.objects.TouchResponseProvider;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.tests.HeadlessTestRunner;
import com.openggf.tools.HeadlessGameBoot;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Destructive rewind parity for Metallic Madness solid/hazard dynamic parts:
 * {@link ObjMmzSeesaw} (R81x), {@link MmzTwinWalker} (R82A), and
 * {@link MmzSpikeCrusher}/{@link MmzSpikeCrusherTip} (R82A and R83C).
 */
class TestMmzSolidAndCrusherRewind {
    @RegisterExtension
    static final CdTestDisc DISC = new CdTestDisc();


    @Test
    void seesawPlatformSolidContactAndBallMotionSurviveRepeatedDestructiveRestores() throws Exception {
        var disc = DISC.borrow();
        try (var boot = new HeadlessGameBoot(320, 224)) {
            var runner = bootStage(boot, disc, CdStagePayload.R81A);
            var objects = GameServices.level().getObjectManager();
            var sonic = GameServices.camera().getFocusedSprite();

            ObjectSpawn entry = layoutEntry(0x35);
            approach(runner, entry, 0, -0x60, () -> active(ObjMmzSeesaw.class).size() >= 3);

            // Land Sonic onto the dynamic platform (y = originY - 0x2C, yRadius = 0xC) so the seesaw activates
            // and SolidContacts holds a standing latch on the dynamic platform instance.
            ObjMmzSeesaw platform = active(ObjMmzSeesaw.class).stream()
                    .filter(s -> s.getOnScreenHalfHeight() == 0xC)
                    .findFirst().orElseThrow();
            placeStandingOn(sonic, platform);
            for (int i = 0; i < 6 && !objects.hasObjectStandingBit(sonic, platform); i++) {
                runner.stepIdleFrames(1);
            }
            assertTrue(objects.hasObjectStandingBit(sonic, platform), "Sonic stands on the dynamic seesaw platform");
            runner.stepIdleFrames(1); // ball launches upward while Sonic still stands on the platform
            assertTrue(objects.hasObjectStandingBit(sonic, platform),
                    "Sonic still stands on the dynamic seesaw platform at capture");

            int platformSlot = platform.getSlotIndex();
            var rewind = SessionManager.getCurrentGameplayMode().getRewindRegistry();
            var s1 = rewind.capture();
            String startState = describeAll(sonic, ObjMmzSeesaw.class);

            runner.stepIdleFrames(12);
            String midRef = describeAll(sonic, ObjMmzSeesaw.class);
            runner.stepIdleFrames(38);
            String endRef = describeAll(sonic, ObjMmzSeesaw.class);
            assertTrue(active(ObjMmzSeesaw.class).stream().anyMatch(s -> s.getCollisionFlags() == 0xA4),
                    "seesaw ball reached apex and turned hurtful during reference run");

            // Repeated destructive restores: s1 -> +12 (capture s2) -> +50, then s2 -> +50, then s1 -> +50.
            destructiveRestore(s1);
            assertEquals(startState, describeAll(sonic, ObjMmzSeesaw.class));
            ObjMmzSeesaw restoredPlatform = findBySlot(ObjMmzSeesaw.class, platformSlot);
            assertNotNull(restoredPlatform, "seesaw platform rebuilt in its exact slot");
            assertTrue(objects.hasObjectStandingBit(sonic, restoredPlatform),
                    "standing solid contact resolves to rebuilt seesaw platform");

            runner.stepIdleFrames(12);
            assertEquals(midRef, describeAll(sonic, ObjMmzSeesaw.class));
            var s2 = rewind.capture();
            runner.stepIdleFrames(38);
            assertEquals(endRef, describeAll(sonic, ObjMmzSeesaw.class));

            destructiveRestore(s2);
            assertEquals(midRef, describeAll(sonic, ObjMmzSeesaw.class));
            runner.stepIdleFrames(38);
            assertEquals(endRef, describeAll(sonic, ObjMmzSeesaw.class));

            destructiveRestore(s1);
            assertEquals(startState, describeAll(sonic, ObjMmzSeesaw.class));
            runner.stepIdleFrames(50);
            assertEquals(endRef, describeAll(sonic, ObjMmzSeesaw.class));
        }
    }

    @Test
    void twinWalkerRightSolidContactAndSwingSurviveRepeatedDestructiveRestores() throws Exception {
        var disc = DISC.borrow();
        try (var boot = new HeadlessGameBoot(320, 224)) {
            var runner = bootStage(boot, disc, CdStagePayload.R82A);
            var objects = GameServices.level().getObjectManager();
            var sonic = GameServices.camera().getFocusedSprite();

            ObjectSpawn entry = layoutEntry(0x26);
            approach(runner, entry, 0, -0x60, () -> active(MmzTwinWalker.class).size() >= 9);

            MmzTwinWalker main = active(MmzTwinWalker.class).stream()
                    .filter(w -> w.getSpawn() == entry)
                    .findFirst().orElseThrow();
            MmzTwinWalker right = main.rightPlatform();
            assertNotNull(right);

            // Step onto MAIN first to start the swing, then stand on the dynamic RIGHT pivot platform while
            // the 7 rope links and MAIN swing around it.
            placeStandingOn(sonic, main);
            for (int i = 0; i < 8 && main.platformRoutine() == 0; i++) {
                runner.stepIdleFrames(1);
            }
            assertEquals(2, main.platformRoutine(), "twin walker started swinging");

            placeStandingOn(sonic, right);
            for (int i = 0; i < 6 && !objects.hasObjectStandingBit(sonic, right); i++) {
                runner.stepIdleFrames(1);
            }
            assertTrue(objects.hasObjectStandingBit(sonic, right), "Sonic stands on the dynamic right platform");

            int rightSlot = right.getSlotIndex();
            int[] linkSlots = new int[7];
            for (int i = 0; i < 7; i++) {
                assertNotNull(main.link(i));
                linkSlots[i] = main.link(i).getSlotIndex();
            }

            var rewind = SessionManager.getCurrentGameplayMode().getRewindRegistry();
            var s1 = rewind.capture();
            String startState = describeAll(sonic, MmzTwinWalker.class);

            runner.stepIdleFrames(12);
            String midRef = describeAll(sonic, MmzTwinWalker.class);
            runner.stepIdleFrames(18);
            String endRef = describeAll(sonic, MmzTwinWalker.class);

            destructiveRestore(s1);
            assertEquals(startState, describeAll(sonic, MmzTwinWalker.class));
            MmzTwinWalker restoredMain = active(MmzTwinWalker.class).stream()
                    .filter(w -> w.getSpawn() == entry).findFirst().orElseThrow();
            MmzTwinWalker restoredRight = restoredMain.rightPlatform();
            assertNotNull(restoredRight, "right platform link resolves after destructive restore");
            assertEquals(rightSlot, restoredRight.getSlotIndex(), "right platform keeps exact slot");
            for (int i = 0; i < 7; i++) {
                assertNotNull(restoredMain.link(i), "link " + i + " resolves after destructive restore");
                assertEquals(linkSlots[i], restoredMain.link(i).getSlotIndex(), "link " + i + " keeps exact slot");
            }
            assertTrue(objects.hasObjectStandingBit(sonic, restoredRight),
                    "standing solid contact resolves to rebuilt twin walker right platform");

            runner.stepIdleFrames(12);
            assertEquals(midRef, describeAll(sonic, MmzTwinWalker.class));
            var s2 = rewind.capture();
            runner.stepIdleFrames(18);
            assertEquals(endRef, describeAll(sonic, MmzTwinWalker.class));

            destructiveRestore(s2);
            assertEquals(midRef, describeAll(sonic, MmzTwinWalker.class));
            runner.stepIdleFrames(18);
            assertEquals(endRef, describeAll(sonic, MmzTwinWalker.class));

            destructiveRestore(s1);
            assertEquals(startState, describeAll(sonic, MmzTwinWalker.class));
            runner.stepIdleFrames(30);
            assertEquals(endRef, describeAll(sonic, MmzTwinWalker.class));
        }
    }

    @Test
    void spikeCrusherExtensionsAndTipsSurviveRepeatedDestructiveRestoresInR82A() throws Exception {
        verifySpikeCrusherDestructiveRewind(CdStagePayload.R82A);
    }

    @Test
    void spikeCrusherExtensionsAndTipsSurviveRepeatedDestructiveRestoresInR83C() throws Exception {
        verifySpikeCrusherDestructiveRewind(CdStagePayload.R83C);
    }

    private static void verifySpikeCrusherDestructiveRewind(CdStagePayload payload) throws Exception {
        var disc = DISC.borrow();
        try (var boot = new HeadlessGameBoot(320, 224)) {
            var runner = bootStage(boot, disc, payload);
            var sonic = GameServices.camera().getFocusedSprite();

            ObjectSpawn entry = layoutEntry(0x33);
            approach(runner, entry, 0, 0x40,
                    () -> active(MmzSpikeCrusher.class).size() >= 3 && active(MmzSpikeCrusherTip.class).size() >= 2);

            // Trigger all 3 parts to fall while Sonic stays safely below inside the trigger window.
            sonic.setCentreX((short) entry.x());
            sonic.setCentreY((short) (entry.y() + 0x60));
            sonic.setAir(false);
            sonic.setXSpeed((short) 0);
            sonic.setYSpeed((short) 0);
            for (int i = 0; i < 6 && active(MmzSpikeCrusher.class).stream().anyMatch(c -> c.routine() < 4); i++) {
                runner.stepIdleFrames(1);
            }
            assertTrue(active(MmzSpikeCrusher.class).stream().allMatch(c -> c.routine() == 4),
                    "all spike crusher parts entered falling routine in " + payload);
            assertTrue(active(MmzSpikeCrusherTip.class).stream().allMatch(t -> t.getCollisionFlags() != 0),
                    "spike crusher tips have active hurting collision flags in " + payload);

            var rewind = SessionManager.getCurrentGameplayMode().getRewindRegistry();
            var s1 = rewind.capture();
            String startState = describeAll(sonic, MmzSpikeCrusher.class, MmzSpikeCrusherTip.class);

            runner.stepIdleFrames(12);
            String midRef = describeAll(sonic, MmzSpikeCrusher.class, MmzSpikeCrusherTip.class);
            runner.stepIdleFrames(12);
            String endRef = describeAll(sonic, MmzSpikeCrusher.class, MmzSpikeCrusherTip.class);

            destructiveRestore(s1);
            assertEquals(startState, describeAll(sonic, MmzSpikeCrusher.class, MmzSpikeCrusherTip.class));
            runner.stepIdleFrames(12);
            assertEquals(midRef, describeAll(sonic, MmzSpikeCrusher.class, MmzSpikeCrusherTip.class));
            var s2 = rewind.capture();
            runner.stepIdleFrames(12);
            assertEquals(endRef, describeAll(sonic, MmzSpikeCrusher.class, MmzSpikeCrusherTip.class));

            destructiveRestore(s2);
            assertEquals(midRef, describeAll(sonic, MmzSpikeCrusher.class, MmzSpikeCrusherTip.class));
            runner.stepIdleFrames(12);
            assertEquals(endRef, describeAll(sonic, MmzSpikeCrusher.class, MmzSpikeCrusherTip.class));

            destructiveRestore(s1);
            assertEquals(startState, describeAll(sonic, MmzSpikeCrusher.class, MmzSpikeCrusherTip.class));
            runner.stepIdleFrames(24);
            assertEquals(endRef, describeAll(sonic, MmzSpikeCrusher.class, MmzSpikeCrusherTip.class));
        }
    }

    private static void placeStandingOn(AbstractPlayableSprite sonic, AbstractObjectInstance solid) {
        int topY = solid.getY() - solid.getOnScreenHalfHeight() - sonic.getYRadius();
        sonic.setCentreX((short) solid.getX());
        sonic.setCentreY((short) (topY - 2));
        sonic.setAir(true);
        sonic.setXSpeed((short) 0);
        sonic.setYSpeed((short) 0x100);
        sonic.setGSpeed((short) 0);
    }

    private static void destructiveRestore(com.openggf.game.rewind.CompositeSnapshot snapshot) {
        var objects = GameServices.level().getObjectManager();
        var rewind = SessionManager.getCurrentGameplayMode().getRewindRegistry();
        objects.setRewindInPlaceRestoreEnabledForTest(false);
        try {
            rewind.restore(snapshot);
        } finally {
            objects.setRewindInPlaceRestoreEnabledForTest(true);
        }
    }

    private static void approach(HeadlessTestRunner runner, ObjectSpawn entry, int dx, int dy, BooleanSupplier ready) {
        var camera = GameServices.camera();
        var sonic = camera.getFocusedSprite();
        sonic.setCentreX((short) (entry.x() + dx));
        sonic.setCentreY((short) (entry.y() + dy));
        sonic.setXSpeed((short) 0);
        sonic.setYSpeed((short) 0);
        sonic.setGSpeed((short) 0);
        camera.updatePosition(true);
        GameServices.level().getObjectManager().reset(camera.getX());
        for (int i = 0; i < 30 && !ready.getAsBoolean(); i++) runner.stepIdleFrames(1);
        assertTrue(ready.getAsBoolean(), "object allocated its parts near " + entry);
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

    private static <T extends AbstractObjectInstance> T findBySlot(Class<T> type, int slot) {
        for (T item : active(type)) {
            if (item.getSlotIndex() == slot) return item;
        }
        return null;
    }

    @SafeVarargs
    private static String describeAll(AbstractPlayableSprite sonic, Class<? extends ObjectInstance>... types) {
        var objects = GameServices.level().getObjectManager();
        int standingSlot = -1;
        for (var object : objects.getActiveObjects()) {
            if (!object.isDestroyed() && object instanceof AbstractObjectInstance live
                    && objects.hasObjectStandingBit(sonic, object)) {
                standingSlot = live.getSlotIndex();
                break;
            }
        }
        var lines = new ArrayList<String>();
        lines.add("P " + sonic.getCentreX() + "," + sonic.getCentreY()
                + " v=" + sonic.getXSpeed() + "," + sonic.getYSpeed() + "," + sonic.getGSpeed()
                + " air=" + sonic.getAir() + " stand=" + standingSlot);
        var objLines = new ArrayList<String>();
        for (var object : objects.getActiveObjects()) {
            if (object.isDestroyed() || !(object instanceof AbstractObjectInstance live)) continue;
            boolean match = false;
            for (var type : types) {
                if (type == object.getClass()) {
                    match = true;
                    break;
                }
            }
            if (!match) continue;
            var sb = new StringBuilder();
            sb.append(live.getClass().getSimpleName())
                    .append('@').append(live.getSlotIndex())
                    .append(' ').append(live.getX()).append(',').append(live.getY())
                    .append(" p=").append(live.getPriorityBucket());
            if (live instanceof ReevaluatingSolidObject solid) {
                sb.append(" sv=").append(solid.solidXVelocity()).append(',').append(solid.solidYVelocity());
            }
            if (live instanceof TouchResponseProvider touch) {
                sb.append(" col=").append(touch.getCollisionFlags());
            }
            if (live instanceof MmzTwinWalker tw) {
                sb.append(" ph=").append(tw.phase()).append(" st=").append(tw.steps())
                        .append(" ang=").append(tw.angle()).append(" pr=").append(tw.platformRoutine());
            } else if (live instanceof MmzSpikeCrusher sc) {
                sb.append(" r=").append(sc.routine()).append(" f=").append(sc.mapFrame())
                        .append(" l=").append(sc.landed());
            }
            objLines.add(sb.toString());
        }
        objLines.sort(null);
        lines.addAll(objLines);
        return String.join("\n", lines);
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
