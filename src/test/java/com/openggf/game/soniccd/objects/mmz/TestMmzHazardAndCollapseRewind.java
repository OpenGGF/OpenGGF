package com.openggf.game.soniccd.objects.mmz;

import com.openggf.game.GameServices;
import com.openggf.game.rewind.CompositeSnapshot;
import com.openggf.game.rewind.FieldKey;
import com.openggf.game.rewind.schema.RewindSchemaRegistry;
import com.openggf.game.session.SessionManager;
import com.openggf.game.soniccd.CdDiscDataSource;
import com.openggf.game.soniccd.CdStagePayload;
import com.openggf.game.soniccd.SonicCdGameModule;
import com.openggf.game.soniccd.SonicCdZoneRegistry;
import com.openggf.game.soniccd.level.CdLevel;
import com.openggf.game.soniccd.media.CdTestDisc;
import com.openggf.game.soniccd.zones.mmz.MmzStageSignals;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectInstance;
import com.openggf.level.objects.ObjectSpawn;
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
 * Destructive rewind parity for Metallic Madness dynamic hazards and falling debris:
 * {@link MmzPropeller}/{@link MmzPropeller.Blade} (R81x), {@link MmzLaser} (R82x), and
 * {@link MmzCollapseFloor}/{@link MmzCollapseFloor.Piece} (R83x).
 */
class TestMmzHazardAndCollapseRewind {
    @RegisterExtension
    static final CdTestDisc DISC = new CdTestDisc();


    @Test
    void compactSchemaCapturesAllTargetClassesAndLinksWithoutFallback() {
        var prop = RewindSchemaRegistry.defaultObjectFieldSelectionForAudit(MmzPropeller.class).orElseThrow();
        assertTrue(prop.compact(), "MmzPropeller stays on compact projection");
        assertTrue(prop.capturedFields().contains(new FieldKey(MmzPropeller.class.getName(), "rewindAnimation")));

        var blade = RewindSchemaRegistry.defaultObjectFieldSelectionForAudit(MmzPropeller.Blade.class).orElseThrow();
        assertTrue(blade.compact(), "MmzPropeller$Blade stays on compact projection");
        assertTrue(blade.capturedFields().contains(new FieldKey(MmzPropeller.Blade.class.getName(), "baseSlot")));
        assertTrue(blade.capturedFields().contains(new FieldKey(MmzPropeller.Blade.class.getName(), "offsetY")));
        assertTrue(blade.capturedFields().contains(new FieldKey(MmzPropeller.Blade.class.getName(), "flipped")));
        assertTrue(blade.capturedFields().contains(new FieldKey(MmzPropeller.Blade.class.getName(), "rewindAnimation")));

        var laser = RewindSchemaRegistry.defaultObjectFieldSelectionForAudit(MmzLaser.class).orElseThrow();
        assertTrue(laser.compact(), "MmzLaser stays on compact projection");
        assertTrue(laser.capturedFields().contains(new FieldKey(MmzLaser.class.getName(), "childSlot")));
        assertTrue(laser.capturedFields().contains(new FieldKey(MmzLaser.class.getName(), "rewindAnimation")));

        var floor = RewindSchemaRegistry.defaultObjectFieldSelectionForAudit(MmzCollapseFloor.class).orElseThrow();
        assertTrue(floor.compact(), "MmzCollapseFloor stays on compact projection");

        var piece = RewindSchemaRegistry.defaultObjectFieldSelectionForAudit(MmzCollapseFloor.Piece.class).orElseThrow();
        assertTrue(piece.compact(), "MmzCollapseFloor$Piece stays on compact projection");
        assertTrue(piece.capturedFields().contains(new FieldKey(MmzCollapseFloor.Piece.class.getName(), "mapFrame")));
        assertTrue(piece.capturedFields().contains(new FieldKey(MmzCollapseFloor.Piece.class.getName(), "yFixed")));
    }

    @Test
    void propellerBladesFollowHurtAndDespawnAcrossDestructiveRestores() throws Exception {
        var disc = DISC.borrow();
        try (var boot = new HeadlessGameBoot(320, 224)) {
            var runner = bootStage(boot, disc, CdStagePayload.R81A);
            var sonic = GameServices.camera().getFocusedSprite();

            ObjectSpawn entry = layoutEntryNear(0x28, 1856, 1091);
            approach(runner, entry, -0x80, -0x40, () -> active(MmzPropeller.Blade.class).size() >= 2);

            // Step until at least one blade enters its spinning hurting state (collision $A8).
            for (int i = 0; i < 120 && active(MmzPropeller.Blade.class).stream()
                    .noneMatch(b -> b.getCollisionFlags() == 0xA8); i++) {
                runner.stepIdleFrames(1);
            }
            assertTrue(active(MmzPropeller.Blade.class).stream().anyMatch(b -> b.getCollisionFlags() == 0xA8),
                    "a propeller blade entered its spinning hurting phase");
            // Advance a few frames into the spin so animator phase and base crawl are mid-cycle.
            runner.stepIdleFrames(5);

            var rewind = SessionManager.getCurrentGameplayMode().getRewindRegistry();
            CompositeSnapshot s1 = rewind.capture();
            String startState = describeAll(sonic, MmzPropeller.class, MmzPropeller.Blade.class);

            runner.stepIdleFrames(14);
            String midRef = describeAll(sonic, MmzPropeller.class, MmzPropeller.Blade.class);
            runner.stepIdleFrames(66);
            String endRef = describeAll(sonic, MmzPropeller.class, MmzPropeller.Blade.class);

            // Repeated destructive restores: s1 -> +14 (capture s2) -> +80, s2 -> +80, s1 -> +80.
            destructiveRestore(s1);
            assertEquals(startState, describeAll(sonic, MmzPropeller.class, MmzPropeller.Blade.class));
            runner.stepIdleFrames(14);
            assertEquals(midRef, describeAll(sonic, MmzPropeller.class, MmzPropeller.Blade.class));
            CompositeSnapshot s2 = rewind.capture();
            runner.stepIdleFrames(66);
            assertEquals(endRef, describeAll(sonic, MmzPropeller.class, MmzPropeller.Blade.class));

            destructiveRestore(s2);
            assertEquals(midRef, describeAll(sonic, MmzPropeller.class, MmzPropeller.Blade.class));
            runner.stepIdleFrames(66);
            assertEquals(endRef, describeAll(sonic, MmzPropeller.class, MmzPropeller.Blade.class));

            destructiveRestore(s1);
            assertEquals(startState, describeAll(sonic, MmzPropeller.class, MmzPropeller.Blade.class));
            runner.stepIdleFrames(80);
            assertEquals(endRef, describeAll(sonic, MmzPropeller.class, MmzPropeller.Blade.class));

            // Hurt/injury parity: restored spinning blade ($A8) injures Sonic identically to forward play.
            destructiveRestore(s1);
            MmzPropeller.Blade spinning = active(MmzPropeller.Blade.class).stream()
                    .filter(b -> b.getCollisionFlags() == 0xA8)
                    .findFirst().orElseThrow();
            sonic.setRingCount(5);
            sonic.setCentreX((short) spinning.getX());
            sonic.setCentreY((short) spinning.getY());
            sonic.setXSpeed((short) 0);
            sonic.setYSpeed((short) 0);
            sonic.setGSpeed((short) 0);
            CompositeSnapshot hurtStart = rewind.capture();
            runner.stepIdleFrames(4);
            assertTrue(sonic.isHurt() || sonic.getRingCount() < 5, "spinning blade injured Sonic");
            String hurtRef = describeAll(sonic, MmzPropeller.class, MmzPropeller.Blade.class)
                    + " hurt=" + sonic.isHurt() + " rings=" + sonic.getRingCount();

            destructiveRestore(hurtStart);
            runner.stepIdleFrames(4);
            String hurtAfter = describeAll(sonic, MmzPropeller.class, MmzPropeller.Blade.class)
                    + " hurt=" + sonic.isHurt() + " rings=" + sonic.getRingCount();
            assertEquals(hurtRef, hurtAfter);

            // Base despawn parity: moving far away despawns the base, and both rebuilt blades self-delete.
            destructiveRestore(s1);
            sonic.setCentreX((short) (entry.x() + 0x400));
            GameServices.camera().updatePosition(true);
            runner.stepIdleFrames(3);
            assertTrue(active(MmzPropeller.class).stream().noneMatch(p -> p.getSpawn() == entry),
                    "propeller base despawned");
            assertTrue(active(MmzPropeller.Blade.class).isEmpty(),
                    "rebuilt blades deleted themselves once base left its slot");
        }
    }

    @Test
    void laserBeamSplashLinkAndShrinkHitSurviveDestructiveRestores() throws Exception {
        var disc = DISC.borrow();
        try (var boot = new HeadlessGameBoot(320, 224)) {
            var runner = bootStage(boot, disc, CdStagePayload.R82A);
            var sonic = GameServices.camera().getFocusedSprite();
            var level = (CdLevel) GameServices.level().getCurrentLevel();
            MmzStageSignals signals = MmzStageSignals.of(GameServices.module(), level);
            assertNotNull(signals);
            assertFalse(signals.shrunk(), "Sonic starts full-size");

            // Pick the subtype-0 (shrink) laser so full-size Sonic exercises the shrink hit and no unrelated
            // checkpoint ball occupies the nearby slot table.
            ObjectSpawn entry = level.getObjects().stream()
                    .filter(o -> o.objectId() == 0x1D && o.subtype() == 0)
                    .findFirst().orElseThrow();
            // Keep Sonic safely to the side of the emitter while beam extends and creates the floor splash.
            approach(runner, entry, -0x60, 0, () -> active(MmzLaser.class).stream()
                    .anyMatch(l -> l.getX() == entry.x() && l.routine() == 8));

            MmzLaser beamAtCapture = active(MmzLaser.class).stream()
                    .filter(l -> l.getX() == entry.x() && l.routine() == 6)
                    .findFirst().orElseThrow();
            int beamSlot = beamAtCapture.getSlotIndex();
            int splashSlot = beamAtCapture.childSlot();
            assertTrue(splashSlot >= 0, "retracting beam records its floor splash slot");
            assertTrue(active(MmzLaser.class).stream()
                    .anyMatch(l -> l.getSlotIndex() == splashSlot && l.routine() == 8),
                    "floor splash occupies recorded childSlot");

            var rewind = SessionManager.getCurrentGameplayMode().getRewindRegistry();
            CompositeSnapshot s1 = rewind.capture();
            String startState = describeAll(sonic, MmzLaser.class);

            runner.stepIdleFrames(6);
            String midRef = describeAll(sonic, MmzLaser.class);
            runner.stepIdleFrames(34);
            String endRef = describeAll(sonic, MmzLaser.class);

            // Confirm the splash was cleaned up when its retracting beam finished (no leaked splash in childSlot).
            destructiveRestore(s1);
            assertEquals(startState, describeAll(sonic, MmzLaser.class));
            MmzLaser rebuiltBeam = findBySlot(MmzLaser.class, beamSlot);
            assertNotNull(rebuiltBeam, "retracting beam rebuilt in its exact slot");
            assertEquals(splashSlot, rebuiltBeam.childSlot(), "rebuilt beam preserves childSlot");
            boolean splashRemoved = false;
            for (int i = 0; i < 40; i++) {
                runner.stepIdleFrames(1);
                if (active(MmzLaser.class).stream().noneMatch(l -> l.getSlotIndex() == splashSlot && l.routine() == 8)) {
                    splashRemoved = true;
                    break;
                }
            }
            assertTrue(splashRemoved, "retracting beam signalled its rebuilt floor splash to delete");

            // Repeated destructive restores: s1 -> +6 (capture s2) -> +40, s2 -> +40, s1 -> +40.
            destructiveRestore(s1);
            assertEquals(startState, describeAll(sonic, MmzLaser.class));
            runner.stepIdleFrames(6);
            assertEquals(midRef, describeAll(sonic, MmzLaser.class));
            CompositeSnapshot s2 = rewind.capture();
            runner.stepIdleFrames(34);
            assertEquals(endRef, describeAll(sonic, MmzLaser.class));

            destructiveRestore(s2);
            assertEquals(midRef, describeAll(sonic, MmzLaser.class));
            runner.stepIdleFrames(34);
            assertEquals(endRef, describeAll(sonic, MmzLaser.class));

            destructiveRestore(s1);
            assertEquals(startState, describeAll(sonic, MmzLaser.class));
            runner.stepIdleFrames(40);
            assertEquals(endRef, describeAll(sonic, MmzLaser.class));

            // Beam knock-back and shrink toggle parity across destructive restore.
            destructiveRestore(s1);
            MmzLaser beam = active(MmzLaser.class).stream()
                    .filter(l -> l.getX() == entry.x() && (l.routine() == 6 || l.routine() == 4))
                    .findFirst().orElseThrow();
            sonic.setCentreX((short) (beam.getX() - 2));
            sonic.setCentreY((short) (beam.getY() - 20));
            sonic.setAir(true);
            sonic.setXSpeed((short) 0);
            sonic.setYSpeed((short) 0);
            sonic.setGSpeed((short) 0);
            CompositeSnapshot hitStart = rewind.capture();
            runner.stepIdleFrames(3);
            assertTrue(signals.shrunk(), "subtype-0 laser beam shrank full-size Sonic");
            assertTrue(sonic.isHurt(), "laser beam put Sonic into knock-back state");
            String hitRef = describeAll(sonic, MmzLaser.class)
                    + " shrunk=" + signals.shrunk() + " rx=" + sonic.getXRadius() + " ry=" + sonic.getYRadius()
                    + " hurt=" + sonic.isHurt();

            destructiveRestore(hitStart);
            assertFalse(signals.shrunk(), "shrunk signal restored before beam hit");
            runner.stepIdleFrames(3);
            String hitAfter = describeAll(sonic, MmzLaser.class)
                    + " shrunk=" + signals.shrunk() + " rx=" + sonic.getXRadius() + " ry=" + sonic.getYRadius()
                    + " hurt=" + sonic.isHurt();
            assertEquals(hitRef, hitAfter);
        }
    }

    @Test
    void collapseFloorSolidStandingAndFallingPiecesSurviveDestructiveRestores() throws Exception {
        var disc = DISC.borrow();
        try (var boot = new HeadlessGameBoot(320, 224)) {
            var runner = bootStage(boot, disc, CdStagePayload.R83C);
            var objects = GameServices.level().getObjectManager();
            var sonic = GameServices.camera().getFocusedSprite();

            ObjectSpawn entry = layoutEntryNear(0x25, 520, 168);
            approach(runner, entry, 0, -0x40, () -> active(MmzCollapseFloor.class).stream()
                    .anyMatch(f -> f.getSpawn() == entry && f.routine() == 2));

            MmzCollapseFloor floor = active(MmzCollapseFloor.class).stream()
                    .filter(f -> f.getSpawn() == entry)
                    .findFirst().orElseThrow();
            // Stand near the right half so Sonic stays supported after the trailing left column drops.
            placeStandingOn(sonic, floor, 8);
            for (int i = 0; i < 40 && active(MmzCollapseFloor.Piece.class).isEmpty(); i++) {
                runner.stepIdleFrames(1);
            }
            assertFalse(active(MmzCollapseFloor.Piece.class).isEmpty(), "collapse floor spawned falling pieces");
            // Step a few frames so the lower piece is accelerating while the upper piece is waiting/starting.
            runner.stepIdleFrames(4);
            assertTrue(objects.hasObjectStandingBit(sonic, floor),
                    "Sonic still stands on remaining collapse floor columns at capture");

            int floorSlot = floor.getSlotIndex();
            var rewind = SessionManager.getCurrentGameplayMode().getRewindRegistry();
            CompositeSnapshot s1 = rewind.capture();
            String startState = describeAll(sonic, MmzCollapseFloor.class, MmzCollapseFloor.Piece.class);

            runner.stepIdleFrames(10);
            String midRef = describeAll(sonic, MmzCollapseFloor.class, MmzCollapseFloor.Piece.class);
            runner.stepIdleFrames(40);
            String endRef = describeAll(sonic, MmzCollapseFloor.class, MmzCollapseFloor.Piece.class);

            // Repeated destructive restores: s1 -> +10 (capture s2) -> +50, s2 -> +50, s1 -> +50.
            destructiveRestore(s1);
            assertEquals(startState, describeAll(sonic, MmzCollapseFloor.class, MmzCollapseFloor.Piece.class));
            MmzCollapseFloor restoredFloor = findBySlot(MmzCollapseFloor.class, floorSlot);
            assertNotNull(restoredFloor, "collapse floor restored in its exact slot");
            assertTrue(objects.hasObjectStandingBit(sonic, restoredFloor),
                    "standing solid contact resolves to restored collapse floor");

            runner.stepIdleFrames(10);
            assertEquals(midRef, describeAll(sonic, MmzCollapseFloor.class, MmzCollapseFloor.Piece.class));
            CompositeSnapshot s2 = rewind.capture();
            runner.stepIdleFrames(40);
            assertEquals(endRef, describeAll(sonic, MmzCollapseFloor.class, MmzCollapseFloor.Piece.class));

            destructiveRestore(s2);
            assertEquals(midRef, describeAll(sonic, MmzCollapseFloor.class, MmzCollapseFloor.Piece.class));
            runner.stepIdleFrames(40);
            assertEquals(endRef, describeAll(sonic, MmzCollapseFloor.class, MmzCollapseFloor.Piece.class));

            destructiveRestore(s1);
            assertEquals(startState, describeAll(sonic, MmzCollapseFloor.class, MmzCollapseFloor.Piece.class));
            runner.stepIdleFrames(50);
            assertEquals(endRef, describeAll(sonic, MmzCollapseFloor.class, MmzCollapseFloor.Piece.class));
        }
    }

    private static void placeStandingOn(AbstractPlayableSprite sonic, AbstractObjectInstance solid, int dx) {
        int topY = solid.getY() - solid.getOnScreenHalfHeight() - sonic.getYRadius();
        sonic.setCentreX((short) (solid.getX() + dx));
        sonic.setCentreY((short) (topY - 2));
        sonic.setAir(true);
        sonic.setXSpeed((short) 0);
        sonic.setYSpeed((short) 0x100);
        sonic.setGSpeed((short) 0);
    }

    private static void destructiveRestore(CompositeSnapshot snapshot) {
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
        for (int i = 0; i < 60 && !ready.getAsBoolean(); i++) runner.stepIdleFrames(1);
        assertTrue(ready.getAsBoolean(), "object allocated its parts near " + entry);
    }

    private static ObjectSpawn layoutEntryNear(int id, int x, int y) {
        var level = (CdLevel) GameServices.level().getCurrentLevel();
        return level.getObjects().stream()
                .filter(o -> o.objectId() == id && o.x() == x && o.y() == y)
                .findFirst()
                .orElseGet(() -> level.getObjects().stream().filter(o -> o.objectId() == id).findFirst().orElseThrow());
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
            if (live instanceof TouchResponseProvider touch) {
                sb.append(" col=").append(touch.getCollisionFlags());
            }
            if (live instanceof MmzPropeller p) {
                sb.append(" mf=").append(p.mapFrame());
            } else if (live instanceof MmzPropeller.Blade b) {
                sb.append(" bs=").append(b.baseSlot()).append(" oy=").append(b.offsetY())
                        .append(" fl=").append(b.flipped()).append(" r=").append(b.routine())
                        .append(" t=").append(b.timer()).append(" mf=").append(b.mapFrame());
            } else if (live instanceof MmzLaser l) {
                sb.append(" r=").append(l.routine()).append(" a=").append(l.anim())
                        .append(" mf=").append(l.mapFrame()).append(" cs=").append(l.childSlot())
                        .append(" sp=").append(l.split());
            } else if (live instanceof MmzCollapseFloor cf) {
                sb.append(" r=").append(cf.routine()).append(" c=").append(cf.columns());
            } else if (live instanceof MmzCollapseFloor.Piece cp) {
                sb.append(" r=").append(cp.routine()).append(" t=").append(cp.timer())
                        .append(" mf=").append(cp.mapFrame()).append(" v=").append(cp.speed())
                        .append(" yf=").append(cp.yFixed());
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
