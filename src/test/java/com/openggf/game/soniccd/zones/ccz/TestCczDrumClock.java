package com.openggf.game.soniccd.zones.ccz;

import com.openggf.game.GameServices;
import com.openggf.game.session.SessionManager;
import com.openggf.game.soniccd.CdDiscDataSource;
import com.openggf.game.soniccd.CdStagePayload;
import com.openggf.game.soniccd.CdTestMedia;
import com.openggf.game.soniccd.SonicCdGameModule;
import com.openggf.game.soniccd.SonicCdZoneRegistry;
import com.openggf.game.soniccd.level.CdLevel;
import com.openggf.game.soniccd.objects.ccz.CczAnimationTimer;
import com.openggf.game.soniccd.objects.ccz.CczDrumPlatform;
import com.openggf.level.Pattern;
import com.openggf.level.animation.StageRingAnimationFrameProvider;
import com.openggf.tests.HeadlessTestRunner;
import com.openggf.tools.HeadlessGameBoot;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class TestCczDrumClock {
    @Test
    void bothDrumsMoveOnTheSameTileTickAndKeepThatPhaseAfterRewind() throws Exception {
        try (var disc = CdDiscDataSource.open(CdTestMedia.usaCue());
             var boot = new HeadlessGameBoot(320, 224)) {
            var stage = CdStagePayload.R32A;
            boot.boot(disc, new SonicCdGameModule(), SonicCdZoneRegistry.zoneIndex(stage),
                    SonicCdZoneRegistry.actIndex(stage));
            var sonic = GameServices.camera().getFocusedSprite();
            var runner = new HeadlessTestRunner(sonic);
            var levels = GameServices.level();
            var level = (CdLevel) levels.getCurrentLevel();
            for (int i = 0; i < 240 && level.flags().ctrlLocked; i++) runner.stepIdleFrames(1);
            assertFalse(level.flags().ctrlLocked);
            var objects = levels.getObjectManager();
            objects.setRewindInPlaceRestoreEnabledForTest(false);
            // These two opposed drums are loaded together. Avoid landing on either.
            sonic.setCentreX((short) 0x18D0);
            sonic.setCentreY((short) 0x120);
            GameServices.camera().updatePosition(true);
            objects.reset(GameServices.camera().getX());
            runner.stepIdleFrames(2);
            var upper = drum(0x170);
            assertEquals(14, upper.step());
            assertEquals(5, drum(0x190).step());
            var rewind = SessionManager.getCurrentGameplayMode().getRewindRegistry();
            var start = rewind.capture();
            var originalTiles = drumArt(level);
            var expected = follow(runner);
            // UpdateAnimTiles (Level/Collision Chaos/Animated Tiles Update (Act 2).asm:53-55)
            // reloads 10 on underflow. In 22 calls each drum takes two 8-pixel steps.
            assertEquals(0x170 - 16, drum(0x170).getY());
            assertEquals(0x190 + 16, drum(0x190).getY());
            assertEquals(2, drum(0x190).stepTimer());
            assertEquals(2, expected.stream().filter(s -> s.timer() == 0).count());
            assertArrayEquals(originalTiles, drumArt(level), "two changes return to the original art");

            // Advance one whole animation frame, then five timer calls.
            runner.stepIdleFrames(11);
            assertFalse(java.util.Arrays.equals(originalTiles, drumArt(level)), "the drum art changed");
            runner.stepIdleFrames(5);
            rewind.restore(start);
            assertNotSame(upper, drum(0x170));
            assertArrayEquals(originalTiles, drumArt(level));
            assertEquals(expected, follow(runner));
        }
    }

    private record Sample(int timer, int upperY, int lowerY, int ringFrame) {}

    private static List<Sample> follow(HeadlessTestRunner runner) {
        var tiles = GameServices.level().getAnimatedPatternManager();
        var rings = assertInstanceOf(StageRingAnimationFrameProvider.class, tiles);
        var timer = assertInstanceOf(CczAnimationTimer.class, tiles);
        var result = new ArrayList<Sample>();
        for (int i = 0; i < 22; i++) {
            int before = timer.aniArtTimer();
            int upper = drum(0x170).getY();
            int lower = drum(0x190).getY();
            runner.stepIdleFrames(1);
            int delta = before == 0 ? 8 : 0;
            assertEquals(upper - delta, drum(0x170).getY());
            assertEquals(lower + delta, drum(0x190).getY());
            assertEquals(before == 0 ? 10 : before - 1, timer.aniArtTimer());
            result.add(new Sample(before, drum(0x170).getY(), drum(0x190).getY(), rings.stageRingAnimationFrame()));
        }
        return result;
    }

    private static byte[] drumArt(CdLevel level) {
        var windows = CczDiscTables.rows(CdStagePayload.R32A, "dma");
        int count = windows.stream().mapToInt(w -> w.a() * 2 / Pattern.PATTERN_SIZE_IN_ROM).sum();
        byte[] pixels = new byte[count * Pattern.PATTERN_SIZE_IN_MEM];
        int offset = 0;
        for (var window : windows) {
            int first = (window.b() & 0x3FFF) / Pattern.PATTERN_SIZE_IN_ROM;
            int length = window.a() * 2 / Pattern.PATTERN_SIZE_IN_ROM;
            for (int i = 0; i < length; i++) {
                level.getPattern(first + i).copyInto(pixels, offset);
                offset += Pattern.PATTERN_SIZE_IN_MEM;
            }
        }
        return pixels;
    }

    private static CczDrumPlatform drum(int startY) {
        return GameServices.level().getObjectManager().getActiveObjects().stream()
                .filter(CczDrumPlatform.class::isInstance).map(CczDrumPlatform.class::cast)
                .filter(d -> d.getSpawn().x() == 0x1938 && d.getSpawn().y() == startY)
                .findFirst().orElseThrow();
    }
}
