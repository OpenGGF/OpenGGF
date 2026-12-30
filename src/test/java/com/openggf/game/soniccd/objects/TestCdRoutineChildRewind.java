package com.openggf.game.soniccd.objects;

import com.openggf.game.GameServices;
import com.openggf.game.session.SessionManager;
import com.openggf.game.soniccd.CdDiscDataSource;
import com.openggf.game.soniccd.CdStagePayload;
import com.openggf.game.soniccd.SonicCdGameModule;
import com.openggf.game.soniccd.SonicCdZoneRegistry;
import com.openggf.game.soniccd.level.CdLevel;
import com.openggf.game.soniccd.media.CdTestDisc;
import com.openggf.game.soniccd.objects.ccz.CczAmyRose;
import com.openggf.game.soniccd.objects.ccz.CczMetalSonic;
import com.openggf.game.soniccd.objects.ccz.CczMetalSonicExhaust;
import com.openggf.game.soniccd.objects.ppz.PpzSwing;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectInstance;
import com.openggf.tests.HeadlessTestRunner;
import com.openggf.tools.HeadlessGameBoot;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Routine-spawned Sonic CD children survive a forced rewind restore, and a repeated one, under their real parent. */
class TestCdRoutineChildRewind {
    @RegisterExtension
    static final CdTestDisc DISC = new CdTestDisc();

    @Test
    void swingPiecesRestoreWhileThePlayerRidesTheOutermostPiece() throws Exception {
        var disc = DISC.borrow();
        try (var boot = new HeadlessGameBoot(320, 224)) {
            var runner = bootStage(boot, disc, CdStagePayload.R12A);
            var sonic = GameServices.camera().getFocusedSprite();
            var level = (CdLevel) GameServices.level().getCurrentLevel();
            var anchor = level.getObjects().stream().filter(o -> o.objectId() == 0x29).findFirst().orElseThrow();
            moveTo(sonic, anchor.x(), anchor.y() - 0x40);
            runner.stepIdleFrames(2);
            for (int i = 0; i < 120 && !sonic.isOnObject(); i++) {
                var outer = swings().stream().filter(s -> s.part() != 0 && s.mapFrame() == 1).findFirst().orElseThrow();
                sonic.setCentreX((short) outer.getX());
                sonic.setCentreY((short) (outer.getY() - 8 - sonic.getYRadius() - 2));
                sonic.setAir(true);
                sonic.setYSpeed((short) 0x100);
                runner.stepIdleFrames(1);
            }
            assertTrue(sonic.isOnObject(), "the player stands on the solid outermost piece");
            int pieces = (int) swings().stream().filter(s -> s.part() != 0).count();
            assertTrue(pieces > 1);

            // The anchor creates subtype & 15 pieces, each with its own link number (Palmtree Panic/Objects/Swing/Main.asm:105-123).
            assertRestoresAlike(runner, () -> signature(swings()));
            assertEquals(pieces, swings().stream().filter(s -> s.part() != 0).count());
        }
    }

    @Test
    void metalSonicExhaustAndAmyRestoreTheirLinks() throws Exception {
        var disc = DISC.borrow();
        try (var boot = new HeadlessGameBoot(320, 224)) {
            var runner = bootStage(boot, disc, CdStagePayload.R31A);
            var sonic = GameServices.camera().getFocusedSprite();
            var level = (CdLevel) GameServices.level().getCurrentLevel();
            var amySpawn = level.getObjects().stream().filter(o -> o.objectId() == 0x32).findFirst().orElseThrow();
            moveTo(sonic, amySpawn.x() + 0x10, sonic.getCentreY());
            // AmyRoseRun (objects/r3/intro.asm:303-368) reaches X $3C0 and calls Metal Sonic, who spawns $34.
            runner.stepIdleFrames(1);
            assertEquals(2, only(CczAmyRose.class).routine(), "Amy runs once the player passes her");
            sonic.setCentreX((short) 0x400);   // she follows the player; from X $3C0 she calls Metal Sonic
            for (int i = 0; i < 900 && only(CczMetalSonicExhaust.class) == null; i++) runner.stepIdleFrames(1);
            assertTrue(only(CczMetalSonicExhaust.class) != null, "Metal Sonic arrived and spawned his exhaust");
            assertFalse(only(CczMetalSonic.class).isDestroyed());

            assertRestoresAlike(runner, () -> {
                var metal = only(CczMetalSonic.class);
                var exhaust = only(CczMetalSonicExhaust.class);
                var amy = only(CczAmyRose.class);
                var hearts = active(CczAmyRose.Heart.class);
                return List.of(metal.getSlotIndex(), metal.xPosition(), metal.yPosition(), metal.mapFrame(),
                        metal.spriteFlip(), exhaust.getSlotIndex(), exhaust.xPosition(), exhaust.mapFrame(),
                        amy.routine(), amy.xPosition(), amy.mapFrame(), hearts.size(),
                        hearts.stream().map(h -> h.age() + "@" + h.getSlotIndex()).toList()).toString();
            });
            // AmyRoseCaptured (objects/r3/intro.asm:377-399) rides beside the restored Metal Sonic.
            // MetalSonicExhaustMain (objects/r3/intro.asm:849-872) trails him.
            var metal = only(CczMetalSonic.class);
            var amy = only(CczAmyRose.class);
            assertEquals(4, amy.routine());
            assertEquals(8, Math.abs(amy.xPosition() - metal.xPosition()));
            assertEquals(0x10, Math.abs(only(CczMetalSonicExhaust.class).xPosition() - metal.xPosition()));
        }
    }

    /** Capture, run, restore twice: each restored run repeats the first one frame for frame. */
    private static void assertRestoresAlike(HeadlessTestRunner runner, Supplier<String> state) {
        var rewind = SessionManager.getCurrentGameplayMode().getRewindRegistry();
        // Rebuild every dynamic actor from the capture instead of reusing the live instances.
        GameServices.level().getObjectManager().setRewindInPlaceRestoreEnabledForTest(false);
        String atCapture = state.get();
        var snapshot = rewind.capture();
        List<String> first = run(runner, state);
        for (int pass = 1; pass <= 2; pass++) {
            rewind.restore(snapshot);
            assertEquals(atCapture, state.get(), "restore " + pass);
            assertEquals(first, run(runner, state), "run after restore " + pass);
        }
    }

    private static List<String> run(HeadlessTestRunner runner, Supplier<String> state) {
        var states = new ArrayList<String>();
        for (int i = 0; i < 24; i++) {
            runner.stepIdleFrames(1);
            states.add(state.get());
        }
        return states;
    }

    private static String signature(List<PpzSwing> swings) {
        return swings.stream().map(s -> s.part() + ":" + s.getSlotIndex() + ":" + s.getX() + "," + s.getY()
                + ":" + s.mapFrame()).sorted().toList() + " " + GameServices.camera().getFocusedSprite().isOnObject();
    }

    private static List<PpzSwing> swings() {
        return active(PpzSwing.class);
    }

    private static <T extends ObjectInstance> List<T> active(Class<T> type) {
        return GameServices.level().getObjectManager().getActiveObjects().stream()
                .filter(o -> type.isInstance(o) && !o.isDestroyed()).map(type::cast).toList();
    }

    private static <T extends AbstractObjectInstance> T only(Class<T> type) {
        var all = active(type);
        assertTrue(all.size() <= 1, type.getSimpleName());
        return all.isEmpty() ? null : all.getFirst();
    }

    private static void moveTo(com.openggf.sprites.playable.AbstractPlayableSprite sonic, int x, int y) {
        sonic.setCentreX((short) x);
        sonic.setCentreY((short) y);
        var camera = GameServices.camera();
        camera.updatePosition(true);
        GameServices.level().getObjectManager().reset(camera.getX());
    }

    private static HeadlessTestRunner bootStage(HeadlessGameBoot boot, CdDiscDataSource disc, CdStagePayload payload)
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
