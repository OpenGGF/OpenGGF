package com.openggf.game.soniccd.objects.boss.mmz;

import com.openggf.game.GameServices;
import com.openggf.game.session.SessionManager;
import com.openggf.game.soniccd.CdDiscDataSource;
import com.openggf.game.soniccd.CdStagePayload;
import com.openggf.game.soniccd.SonicCdGameModule;
import com.openggf.game.soniccd.SonicCdZoneRegistry;
import com.openggf.game.soniccd.level.CdLevel;
import com.openggf.game.soniccd.media.CdTestDisc;
import com.openggf.game.soniccd.objects.mmz.MmzRevolveDoor;
import com.openggf.game.soniccd.zones.mmz.MmzStageSignals;
import com.openggf.physics.Direction;
import com.openggf.tests.HeadlessTestRunner;
import com.openggf.tools.HeadlessGameBoot;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TestMmzObjectMotion {
    @RegisterExtension
    static final CdTestDisc DISC = new CdTestDisc();

    @Test
    void turnstileStartsMovingOnTheUpdateAfterTheGrab() throws Exception {
        var disc = DISC.borrow();
        try (var boot = new HeadlessGameBoot(320, 224)) {
            bootStage(boot, disc);
            var camera = GameServices.camera();
            var sonic = camera.getFocusedSprite();
            var level = (CdLevel) GameServices.level().getCurrentLevel();
            var signals = MmzStageSignals.of(sonic.currentGameModule(), level);
            var runner = new HeadlessTestRunner(sonic);
            for (int i = 0; i < 240 && level.flags().ctrlLocked; i++) runner.stepIdleFrames(1);
            assertFalse(level.flags().ctrlLocked);

            var door = level.getObjects().stream().filter(o -> o.objectId() == 0x3E).findFirst().orElseThrow();
            sonic.setCentreX((short) door.x());
            sonic.setCentreY((short) (door.y() - 8 - sonic.getYRadius() - 2));
            sonic.setAir(true);
            sonic.setYSpeed((short) 0x100);
            sonic.setDirection(Direction.RIGHT);
            camera.updatePosition(true);
            GameServices.level().getObjectManager().reset(camera.getX());
            for (int i = 0; i < 8 && !signals.revolveHold(); i++) runner.stepIdleFrames(1);
            assertTrue(signals.revolveHold());

            // loc_20B8AA (objects/r8/revolve_door.asm:71-92) uses radius $20 until the first routine A.
            assertEquals(List.of(-28, 0, 27), poleOffsets(door.x()));
            var rewind = SessionManager.getCurrentGameplayMode().getRewindRegistry();
            var grab = rewind.capture();
            for (int pass = 0; pass < 2; pass++) {
                if (pass == 1) rewind.restore(grab);
                assertTrue(signals.revolveHold());
                runner.stepIdleFrames(1);
                assertEquals(List.of(-20, -3, 21), poleOffsets(door.x()), "pass " + pass);
                runner.stepIdleFrames(32);
                assertFalse(signals.revolveHold());
                assertEquals(1, signals.stageLayer());
                assertEquals(List.of(-21, 0, 20), poleOffsets(door.x()));
                runner.stepIdleFrames(1);
                assertEquals(2, GameServices.level().getObjectManager().getActiveObjects().stream()
                        .filter(o -> o instanceof MmzRevolveDoor && o.getPriorityBucket() == 4).count(),
                        "both positive-angle poles retain their layer while idle");
            }
        }
    }

    private static List<Integer> poleOffsets(int x) {
        return GameServices.level().getObjectManager().getActiveObjects().stream()
                .filter(o -> o instanceof MmzRevolveDoor pole && pole.getOnScreenHalfWidth() == 8)
                .map(o -> o.getX() - x).sorted().toList();
    }

    @Test
    void firstPanelUsesTheAnimationCountdownWhenTheLastPanelStartsRising() throws Exception {
        var disc = DISC.borrow();
        try (var boot = new HeadlessGameBoot(320, 224)) {
            bootStage(boot, disc);
            var sonic = GameServices.camera().getFocusedSprite();
            var objects = GameServices.level().getObjectManager();
            var eggman = new MmzBossEggman(0xF00, 0x13C);
            var mobile = new MmzBossEggMobile(eggman.getX(), eggman.getY(), eggman);
            var panel = new MmzBossPanel(eggman.getX(), eggman.getY(), mobile, 0, 0);
            objects.addDynamicObject(eggman);
            objects.addDynamicObject(mobile);
            objects.addDynamicObject(panel);
            eggman.eggMobile = mobile;
            eggman.hitsLeft = 2;
            mobile.panelsUp = mobile.panelsDown = 1;
            mobile.panelSelect = 0xFF;
            mobile.setIndex = 4;
            mobile.radius = 0x100;
            panel.setRoutine(4);
            panel.update(0, sonic); // sub_20CBEA (objects/r8/boss.asm:2909-2937) places the extended hazard.
            mobile.setRoutine(0xA);
            panel.update(1, sonic); // loc_20C740 (objects/r8/boss.asm:2377-2385) starts the last panel.

            // loc_20C4A4 (objects/r8/boss.asm:2108-2118) latches the next pattern before the fall.
            sonic.setCentreX((short) 0xEFF);
            var rewind = SessionManager.getCurrentGameplayMode().getRewindRegistry();
            var beforeSelection = rewind.capture();
            for (int tick = 0; tick < 4; tick++) {
                if (tick > 0) rewind.restore(beforeSelection);
                panel = objects.getActiveObjects().stream().filter(MmzBossPanel.class::isInstance)
                        .map(MmzBossPanel.class::cast).findFirst().orElseThrow();
                sonic.setAnimationTick(tick);
                panel.eggMobile.update(2, sonic);
                sonic.setAnimationTick(0);
                // loc_20C892 (objects/r8/boss.asm:2541-2579) rises to $E0, checks readiness, waits 30 ticks.
                int rise = panel.getY() - 0xE0;
                for (int i = 0; i < rise + 1 + 0x1E; i++) panel.update(i + 2, sonic);
                // loc_20C9AA (objects/r8/boss.asm:2637-2648) reads column zero of that eight-byte row.
                int row = (3 + tick) & 3;
                assertEquals(panel.image().u16(panel.table("panelDropXs") + row * 8), panel.getX(), "tick " + tick);
                assertEquals(0xBB, panel.colType()); // word_20CD84 (objects/r8/boss.asm:2985-2986)
            }
        }
    }

    @Test
    void amyHoldsTheCyclingColorsEvenBeforeTheFirstBrightening() throws Exception {
        var disc = DISC.borrow();
        try (var boot = new HeadlessGameBoot(320, 224)) {
            bootStage(boot, disc);
            var amy = new MmzBossAmy(0xEA0, 0x1CC);
            GameServices.level().getObjectManager().addDynamicObject(amy);
            amy.setRoutine(0xE);
            var cycle = GameServices.level().getAnimatedPaletteManager();
            var sonic = GameServices.camera().getFocusedSprite();
            int before = amy.paletteWord(0x26);
            for (int i = 0; i < 10; i++) {
                amy.update(i, sonic);
                cycle.update();
                assertEquals(before, amy.paletteWord(0x26));
            }
        }
    }

    private static void bootStage(HeadlessGameBoot boot, CdDiscDataSource disc) throws Exception {
        var payload = CdStagePayload.R83D;
        boot.boot(disc, new SonicCdGameModule(), SonicCdZoneRegistry.zoneIndex(payload),
                SonicCdZoneRegistry.actIndex(payload));
    }
}
