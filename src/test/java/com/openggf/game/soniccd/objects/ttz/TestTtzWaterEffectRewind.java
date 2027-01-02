package com.openggf.game.soniccd.objects.ttz;

import com.openggf.game.GameServices;
import com.openggf.game.session.SessionManager;
import com.openggf.game.soniccd.CdDiscDataSource;
import com.openggf.game.soniccd.CdStagePayload;
import com.openggf.game.soniccd.SonicCdGameModule;
import com.openggf.game.soniccd.SonicCdZoneRegistry;
import com.openggf.game.soniccd.level.CdLevel;
import com.openggf.game.soniccd.media.CdTestDisc;
import com.openggf.game.soniccd.objects.shared.ObjHDoorSplash;
import com.openggf.game.soniccd.objects.shared.SharedObjectCatalogue;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.tests.HeadlessTestRunner;
import com.openggf.tools.HeadlessGameBoot;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Water effects made by routines (the player's water splash, a geyser's drop, an H door's splash) are dynamic
 * objects: a restore taken while one lives brings it back in its slot with its script cursor, timer and
 * motion, and each repeated restore replays the same lifetime.
 */
class TestTtzWaterEffectRewind {
    @RegisterExtension
    static final CdTestDisc DISC = new CdTestDisc();

    private static final int PASSES = 3;

    @Test
    void waterSplashReturnsInItsSlotAndEndsOnItsScript() throws Exception {
        var disc = DISC.borrow();
        try (var boot = new HeadlessGameBoot(320, 224)) {
            var runner = boot(boot, disc, CdStagePayload.R41A);
            var sonic = runner.getSprite();
            // SpawnObject; move.b #$B,obj.id(a1) (the player's water entry), subtype 0.
            GameServices.level().getObjectManager().addDynamicObject(
                    new ObjSplash(new ObjectSpawn(sonic.getCentreX() & 0xFFFF, 0, 0x0B, 0, 0, false, 0)));
            runner.stepIdleFrames(3);
            assertRestoresReplay(runner, ObjSplash.class::isInstance, 90);
        }
    }

    @Test
    void geyserDropReturnsWithItsFlightAndCounter() throws Exception {
        var disc = DISC.borrow();
        try (var boot = new HeadlessGameBoot(320, 224)) {
            var runner = boot(boot, disc, CdStagePayload.R41A);
            var sonic = runner.getSprite();
            var level = (CdLevel) GameServices.level().getCurrentLevel();
            var geyser = level.getObjects().stream()
                    .filter(o -> o.objectId() == 0x2A && o.subtype() != 0xFF).findFirst().orElseThrow();
            // Right of the geyser: the load window holds it and the drops, and none of the objects to its left.
            sonic.setCentreX((short) (geyser.x() + 0xC0));
            sonic.setCentreY((short) geyser.y());
            GameServices.camera().updatePosition(true);
            GameServices.level().getObjectManager().reset(GameServices.camera().getX());
            for (int i = 0; i < 60 && drops().isEmpty(); i++) runner.stepIdleFrames(1);
            assertFalse(drops().isEmpty(), "the geyser throws a drop every 16 frames");
            var line = level.getPalette(3);
            assertEquals(List.of(0x646, 0xA8A, 0xEEE), List.of(7, 8, 9).stream()
                    .map(i -> com.openggf.game.palette.PaletteWriteSupport.segaWordFromColor(line.getColor(i)))
                    .toList());
            runner.stepIdleFrames(20);
            assertRestoresReplay(runner, ObjGeyser.Drop.class::isInstance, 160);
        }
    }

    @Test
    void hDoorSplashReturnsInItsSlotAndEndsOnItsScript() throws Exception {
        var disc = DISC.borrow();
        try (var boot = new HeadlessGameBoot(320, 224)) {
            var runner = boot(boot, disc, CdStagePayload.R12A);
            var sonic = runner.getSprite();
            var level = (CdLevel) GameServices.level().getCurrentLevel();
            int id = SharedObjectCatalogue.constant(level.payload(), "hDoorSplashId");
            assertTrue(id >= 0);
            GameServices.level().getObjectManager().addDynamicObject(
                    new ObjHDoorSplash(new ObjectSpawn(sonic.getCentreX(), sonic.getCentreY() - 4, id, 0, 0, false, 0)));
            runner.stepIdleFrames(3);
            assertRestoresReplay(runner, ObjHDoorSplash.class::isInstance, 90);
        }
    }

    /** Captures now, runs past the effect's deletion, restores and runs again; every pass must match the first. */
    private static void assertRestoresReplay(HeadlessTestRunner runner, Predicate<AbstractObjectInstance> effect,
                                             int frames) {
        var rewind = SessionManager.getCurrentGameplayMode().getRewindRegistry();
        var snapshot = rewind.capture();
        List<List<String>> passes = new ArrayList<>();
        for (int pass = 0; pass < PASSES; pass++) {
            if (pass > 0) rewind.restore(snapshot);
            List<String> rows = new ArrayList<>();
            rows.add(describe(effect));
            for (int i = 0; i < frames; i++) {
                runner.stepIdleFrames(1);
                rows.add(describe(effect));
            }
            assertFalse(rows.getFirst().isEmpty(), "pass " + pass + ": the effect is live at the restore point");
            assertTrue(rows.getLast().isEmpty() || !rows.getLast().equals(rows.getFirst()),
                    "pass " + pass + ": the captured effect ends");
            passes.add(rows);
        }
        for (int pass = 1; pass < PASSES; pass++) {
            for (int i = 0; i <= frames; i++) {
                assertEquals(passes.getFirst().get(i), passes.get(pass).get(i), "pass " + pass + " frame " + i);
            }
        }
    }

    private static String describe(Predicate<AbstractObjectInstance> effect) {
        StringBuilder out = new StringBuilder();
        for (var o : GameServices.level().getObjectManager().getActiveObjects()) {
            if (o instanceof AbstractObjectInstance instance && effect.test(instance) && !instance.isDestroyed()) {
                out.append(instance.getSlotIndex()).append(':').append(instance.getX()).append(',')
                        .append(instance.getY()).append(' ');
            }
        }
        return out.toString();
    }

    private static List<AbstractObjectInstance> drops() {
        return GameServices.level().getObjectManager().getActiveObjects().stream()
                .filter(ObjGeyser.Drop.class::isInstance).map(AbstractObjectInstance.class::cast).toList();
    }

    private static HeadlessTestRunner boot(HeadlessGameBoot boot, CdDiscDataSource disc, CdStagePayload payload)
            throws Exception {
        boot.boot(disc, new SonicCdGameModule(), SonicCdZoneRegistry.zoneIndex(payload),
                SonicCdZoneRegistry.actIndex(payload));
        var sonic = GameServices.camera().getFocusedSprite();
        var level = (CdLevel) GameServices.level().getCurrentLevel();
        var runner = new HeadlessTestRunner(sonic);
        for (int i = 0; i < 240 && level.flags().ctrlLocked; i++) runner.stepIdleFrames(1);
        return runner;
    }
}
