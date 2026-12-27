package com.openggf.game.soniccd.objects.ccz;

import com.openggf.game.rewind.CompositeSnapshot;
import com.openggf.game.rewind.RewindRegistry;
import com.openggf.game.session.SessionManager;
import com.openggf.game.soniccd.CdDiscDataSource;
import com.openggf.game.soniccd.CdStagePayload;
import com.openggf.game.soniccd.CdTestMedia;
import com.openggf.tools.HeadlessGameBoot;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** MetalSonicCaptureAmy (objects/r3/intro.asm:204-209) changes the intro flag and palette line 1. */
class TestCczIntroAmyCapturedRewind {
    @Test
    void repeatedRestoreFromAfterCapturePutsAmyBack() throws Exception {
        try (var disc = CdDiscDataSource.open(CdTestMedia.usaCue());
             var boot = new HeadlessGameBoot(320, 224)) {
            var stage = new CczRewindStage(boot, disc, CdStagePayload.R31A);
            CczIntroState intro = CczIntroState.of(stage.level);
            for (int i = 0; i < 300 && stage.sonic.getCentreX() < 0x298; i++) {
                stage.runner.stepFrame(false, false, false, true, false);
            }
            var start = sample(stage, intro);
            assertNotNull(start.amy());
            assertFalse(start.captured());
            RewindRegistry rewind = SessionManager.getCurrentGameplayMode().getRewindRegistry();
            CompositeSnapshot before = rewind.capture();

            var inputs = new ArrayList<Input>();
            var forward = new ArrayList<Row>();
            // Brake just beyond Amy's meeting point. Let Metal Sonic carry her
            // off instead of ending the scene early by crossing the exit.
            int remaining = 30;
            for (int frame = 0; frame < 900 && remaining > 0; frame++) {
                boolean right = stage.sonic.getCentreX() < 0x3D0;
                var input = new Input(!right && stage.sonic.getXSpeed() > 0, right);
                inputs.add(input);
                input.step(stage);
                Row row = sample(stage, intro);
                assertFalse(stage.sonic.getDead(), "Sonic died on update " + frame + " " + row);
                forward.add(row);
                if (row.captured()) remaining--;
            }
            assertTrue(forward.stream().noneMatch(row -> row.x() >= 0x4C0), "Do not skip the chase");
            assertEquals(0, remaining, "Metal Sonic must finish the chase");
            assertTrue(forward.stream().anyMatch(row -> row.metal() != null && row.amy() != null));
            Row end = forward.getLast();
            assertNotEquals(start.palette(), end.palette(), "The abduction replaces Amy's palette");
            CompositeSnapshot after = rewind.capture();

            stage.objects.setRewindInPlaceRestoreEnabledForTest(false);
            for (int pass = 1; pass <= 3; pass++) {
                rewind.restore(before);
                assertEquals(start, sample(stage, intro), "Before the chase on restore " + pass);
                for (int i = 0; i < inputs.size(); i++) {
                    inputs.get(i).step(stage);
                    assertEquals(forward.get(i), sample(stage, intro), "Restore " + pass + " update " + i);
                }
            }
            rewind.restore(before);
            rewind.restore(after);
            assertEquals(end, sample(stage, intro), "Restoring the completed chase must keep it over");

            var levels = com.openggf.game.GameServices.level();
            levels.restartCurrentLevelAfterDeath();
            var reloaded = (com.openggf.game.soniccd.level.CdLevel) levels.getCurrentLevel();
            for (int i = 0; i < 240 && reloaded.flags().ctrlLocked; i++) stage.runner.stepIdleFrames(1);
            assertTrue(CczIntroState.of(reloaded).amyCaptured(), "RunR31 is still in progress");
            for (int i = 0; i < 300 && stage.sonic.getCentreX() < 0x298; i++) {
                stage.runner.stepFrame(false, false, false, true, false);
            }
            assertTrue(stage.sonic.getCentreX() >= 0x298);
            assertTrue(levels.getObjectManager().getActiveObjects().stream()
                    .noneMatch(o -> !o.isDestroyed() && (o instanceof CczAmyRose || o instanceof CczIntroSpikes)));
        }
    }

    private record Input(boolean left, boolean right) {
        void step(CczRewindStage stage) {
            stage.runner.stepFrame(false, false, left, right, false);
        }
    }

    private record Actor(int slot, int x, int y) {}
    private record Row(int x, int y, int xSub, int ySub, int vx, int vy, boolean air, boolean hurt,
                       boolean dead, boolean captured, Actor amy, Actor metal, int spikes, List<Integer> palette) {}

    private static Row sample(CczRewindStage stage, CczIntroState intro) {
        Actor amy = null, metal = null;
        int spikes = 0;
        for (var object : stage.objects.getActiveObjects()) {
            if (object.isDestroyed()) continue;
            if (object instanceof CczAmyRose a) amy = new Actor(a.getSlotIndex(), a.getX(), a.getY());
            if (object instanceof CczMetalSonic m) metal = new Actor(m.getSlotIndex(), m.getX(), m.getY());
            if (object instanceof CczIntroSpikes) spikes++;
        }
        var sonic = stage.sonic;
        var colors = stage.level.getPalette(1).colors;
        List<Integer> palette = Arrays.stream(colors)
                .map(c -> ((c.r & 255) << 16) | ((c.g & 255) << 8) | (c.b & 255))
                .toList();
        return new Row(sonic.getCentreX(), sonic.getCentreY(), sonic.getXSubpixelRaw(), sonic.getYSubpixelRaw(),
                sonic.getXSpeed(), sonic.getYSpeed(), sonic.getAir(), sonic.isHurt(), sonic.getDead(),
                intro.amyCaptured(), amy, metal, spikes, palette);
    }
}
