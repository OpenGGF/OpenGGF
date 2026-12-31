package com.openggf.game.soniccd.objects.ccz;

import com.openggf.game.GameServices;
import com.openggf.game.session.SessionManager;
import com.openggf.game.soniccd.CdStagePayload;
import com.openggf.game.soniccd.SonicCdGameModule;
import com.openggf.game.soniccd.SonicCdZoneRegistry;
import com.openggf.game.soniccd.level.CdLevel;
import com.openggf.game.soniccd.media.CdTestDisc;
import com.openggf.level.objects.ObjectInstance;
import com.openggf.level.render.SpriteFrameCaptureInternalAccess;
import com.openggf.tests.HeadlessTestRunner;
import com.openggf.tools.HeadlessGameBoot;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Collision Chaos Act 1 intro: Metal Sonic ends the scene on his own turn ({@code MetalSonicCaptureAmy},
 * objects/r3/intro.asm:204-209) while Amy, carried in an earlier slot ({@code AmyRoseCaptured}, :377-399), stays
 * live until her next turn sees {@code amy_captured}. A rewind capture between the two deletions must record her
 * {@code var_34} slot link. Restoring that frame must retire Amy on her next turn.
 */
class TestCczChaseRetirement {
    @RegisterExtension
    static final CdTestDisc DISC = new CdTestDisc();

    @Test
    void amyDrawsBeforeSonicReachesHer() throws Exception {
        var disc = DISC.borrow();
        try (var boot = new HeadlessGameBoot(320, 224)) {
            var scene = new CczRewindStage(boot, disc, CdStagePayload.R31A);
            scene.sonic.setCentreX((short) 0x240);
            scene.camera.updatePosition(true);
            scene.objects.reset(scene.camera.getX());
            scene.runner.stepIdleFrames(1);
            var amy = only(CczAmyRose.class);
            assertEquals(0, amy.routine());
            var capture = SpriteFrameCaptureInternalAccess.capture(
                    () -> amy.appendRenderCommands(new ArrayList<>()));
            assertEquals(1, capture.calls().size());
            var draw = (SpriteFrameCaptureInternalAccess.FrameCall) capture.calls().getFirst();
            assertEquals(3, draw.frameIndex());
            assertEquals(1, draw.paletteOverride());
            assertTrue(draw.hFlip());
        }
    }

    @Test
    void amyOutlivesMetalSonicForOnePassAndThatPassRestores() throws Exception {
        var disc = DISC.borrow();
        try (var boot = new HeadlessGameBoot(320, 224)) {
            boot.boot(disc, new SonicCdGameModule(), SonicCdZoneRegistry.zoneIndex(CdStagePayload.R31A),
                    SonicCdZoneRegistry.actIndex(CdStagePayload.R31A));
            var sonic = GameServices.camera().getFocusedSprite();
            var level = (CdLevel) GameServices.level().getCurrentLevel();
            var runner = new HeadlessTestRunner(sonic);
            for (int i = 0; i < 240 && level.flags().ctrlLocked; i++) runner.stepIdleFrames(1);

            var amySpawn = level.getObjects().stream().filter(o -> o.objectId() == 0x32).findFirst().orElseThrow();
            sonic.setCentreX((short) (amySpawn.x() + 0x10));
            GameServices.camera().updatePosition(true);
            GameServices.level().getObjectManager().reset(GameServices.camera().getX());
            runner.stepIdleFrames(1);
            sonic.setCentreX((short) 0x400);   // Amy runs to X $3C0 and calls Metal Sonic (:303-346)

            runner.stepIdleFrames(1);
            var running = only(CczAmyRose.class);
            assertEquals(0, running.mapFrame());
            assertEquals(0, running.spriteFlip());
            sonic.setCentreX((short) (running.xPosition() - 8));
            runner.stepIdleFrames(1);
            assertEquals(0, running.mapFrame());
            assertEquals(1, running.spriteFlip(), "turn while frame 0 is held");
            sonic.setCentreX((short) 0x400);

            // He arrives, carries her, watches the player for var_30 turns, then escapes past X $528 (:135-202).
            boolean carried = false;
            for (int i = 0; i < 1200 && (!carried || only(CczMetalSonic.class) != null); i++) {
                runner.stepIdleFrames(1);
                var amy = only(CczAmyRose.class);
                carried |= amy != null && amy.routine() == 4;
            }
            assertTrue(carried, "Amy was carried by Metal Sonic");
            assertNull(only(CczMetalSonic.class), "Metal Sonic retired himself");
            var amy = only(CczAmyRose.class);
            assertTrue(amy != null && amy.routine() == 4,
                    "Amy's earlier slot ran before his deletion, so she is live for the rest of the pass");

            var rewind = SessionManager.getCurrentGameplayMode().getRewindRegistry();
            GameServices.level().getObjectManager().setRewindInPlaceRestoreEnabledForTest(false);
            String atCapture = state();
            var snapshot = assertDoesNotThrow(rewind::capture, "capture between the two deletions");
            List<String> first = run(runner);
            for (int pass = 1; pass <= 2; pass++) {
                rewind.restore(snapshot);
                assertEquals(atCapture, state(), "restore " + pass);
                assertEquals(first, run(runner), "run after restore " + pass);
            }
        }
    }

    private static List<String> run(HeadlessTestRunner runner) {
        var states = new ArrayList<String>();
        for (int i = 0; i < 8; i++) {
            runner.stepIdleFrames(1);
            if (i == 0) {
                assertNull(only(CczAmyRose.class), "Amy retires on her next turn (:248-252, :377-399)");
            }
            states.add(state());
        }
        return states;
    }

    private static String state() {
        var amy = only(CczAmyRose.class);
        var exhaust = only(CczMetalSonicExhaust.class);
        return (amy == null ? "-" : amy.getSlotIndex() + ":" + amy.routine() + "@" + amy.xPosition() + ","
                + amy.yPosition() + "/" + amy.mapFrame())
                + " " + (exhaust == null ? "-" : exhaust.getSlotIndex() + "@" + exhaust.xPosition())
                + " " + only(CczMetalSonic.class)
                + " " + active(CczAmyRose.Heart.class).stream().map(h -> h.age() + "@" + h.getSlotIndex()).toList();
    }

    private static <T extends ObjectInstance> List<T> active(Class<T> type) {
        return GameServices.level().getObjectManager().getActiveObjects().stream()
                .filter(o -> type.isInstance(o) && !o.isDestroyed()).map(type::cast).toList();
    }

    private static <T extends ObjectInstance> T only(Class<T> type) {
        var all = active(type);
        assertTrue(all.size() <= 1, type.getSimpleName());
        return all.isEmpty() ? null : all.getFirst();
    }
}
