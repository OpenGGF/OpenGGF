package com.openggf.game.sonic1;

import com.openggf.data.RomByteReader;
import com.openggf.game.OscillationManager;
import com.openggf.game.rewind.snapshot.PatternAnimatorSnapshot;
import com.openggf.game.GameServices;
import com.openggf.game.palette.PaletteColorStateAdapter;
import com.openggf.tests.TestEnvironment;
import com.openggf.level.AbstractLevel;
import com.openggf.game.session.SessionManager;
import com.openggf.game.sonic1.constants.Sonic1Constants;
import com.openggf.level.Level;
import com.openggf.level.Palette;
import com.openggf.level.Pattern;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Publication must rewind with the clock, including frames between transfers. */
@RequiresRom(SonicGame.SONIC_1)
public class TestSonic1PatternAnimatorRewindSnapshot {

    @BeforeEach
    void setUp() {
        TestEnvironment.activeGameplayMode();
        OscillationManager.resetForSonic1();
    }

    @AfterEach
    void tearDown() {
        SessionManager.clear();
    }

    @Test
    void publishedPatternsRestoreImmediatelyWithoutWaitingForAnotherAnimationTick() throws IOException {
        int[] zones = {Sonic1Constants.ZONE_GHZ, Sonic1Constants.ZONE_MZ,
                Sonic1Constants.ZONE_SBZ, Sonic1Constants.ZONE_ENDZ};
        for (int caseIndex = 0; caseIndex < zones.length; caseIndex++) {
            TestLevel level = new TestLevel(zones[caseIndex]);
            Sonic1PatternAnimator animator = buildAnimator(level, zones[caseIndex]);
            for (int frame = 1; frame <= 5; frame++) {
                OscillationManager.update(frame);
                animator.update();
            }
            var checkpoint = animator.capture();
            byte[] published = patternPixels(level);
            // Observe a real publication change, rather than choosing an interval
            // that can finish on the same animation frame (both SBZ smoke cycles did).
            for (int frame = 6; frame <= 505 && Arrays.equals(published, patternPixels(level)); frame++) {
                OscillationManager.update(frame);
                animator.update();
            }
            assertFalse(Arrays.equals(published, patternPixels(level)),
                    "The forward interval must change actual published art for zone " + zones[caseIndex]);
            animator.restore(checkpoint);
            assertArrayEquals(published, patternPixels(level),
                    "Restore must republish checkpoint art before the next tick for zone " + zones[caseIndex]);
            assertArrayEquals(checkpoint.handlerCounters(), animator.capture().handlerCounters());
            assertArrayEquals(checkpoint.extra(), animator.capture().extra());
        }
    }

    @Test
    void malformedPublishedPatternShapeIsRejectedBeforeCountersOrPixelsChange() throws IOException {
        TestLevel level = new TestLevel(Sonic1Constants.ZONE_GHZ);
        Sonic1PatternAnimator animator = buildAnimator(level, Sonic1Constants.ZONE_GHZ);
        var before = animator.capture();
        byte[] pixels = patternPixels(level);
        byte[] invalid = before.extra().clone();
        java.nio.ByteBuffer.wrap(invalid).putInt(0);
        var changedCounters = before.handlerCounters().clone();
        changedCounters[0] = new PatternAnimatorSnapshot.HandlerCounter(111, 222, 0);
        assertThrows(IllegalArgumentException.class, () -> animator.restore(new PatternAnimatorSnapshot(
                before.scriptCounters(), changedCounters, invalid)));
        assertArrayEquals(before.handlerCounters(), animator.capture().handlerCounters());
        assertArrayEquals(pixels, patternPixels(level));
        assertThrows(IllegalArgumentException.class, () -> animator.restore(new PatternAnimatorSnapshot(
                before.scriptCounters(), changedCounters, Arrays.copyOf(before.extra(), before.extra().length - 1))));
        assertArrayEquals(pixels, patternPixels(level));
        byte[] wrongDestination = before.extra().clone();
        java.nio.ByteBuffer.wrap(wrongDestination).putInt(Integer.BYTES, -1);
        assertThrows(IllegalArgumentException.class, () -> animator.restore(new PatternAnimatorSnapshot(
                before.scriptCounters(), changedCounters, wrongDestination)));
        assertArrayEquals(before.handlerCounters(), animator.capture().handlerCounters());
        assertArrayEquals(pixels, patternPixels(level));
    }

    private static byte[] patternPixels(Level level) {
        byte[] result = new byte[level.getPatternCount() * Pattern.PATTERN_SIZE_IN_MEM];
        for (int i = 0; i < level.getPatternCount(); i++)
            level.getPattern(i).copyInto(result, i * Pattern.PATTERN_SIZE_IN_MEM);
        return result;
    }

    private static Sonic1PatternAnimator buildAnimator(Level level, int zone) throws IOException {
        RomByteReader reader = RomByteReader.fromRom(
                com.openggf.tests.TestEnvironment.currentRom());
        return new Sonic1PatternAnimator(reader, level, zone);
    }

    @Test
    void lzReplaysThePrivateUnderwaterColorsAndBothTimersFromTheSameCheckpoint() throws IOException {
        var level = new TestLevel(Sonic1Constants.ZONE_LZ);
        var conveyor = new Sonic1ConveyorState();
        conveyor.setReversed(true);
        var cycler = new Sonic1PaletteCycler(level, level.getZoneIndex(), conveyor);
        var animator = buildAnimator(level, level.getZoneIndex());
        animator.attachPaletteCycler(cycler);
        var colors = new PaletteColorStateAdapter(level::paletteRows, () -> null, GameServices::graphics);
        for (int tick = 0; tick < 5; tick++) cycler.update();
        var checkpoint = animator.capture();
        var normal = colors.capture();
        List<byte[]> expectedCycles = new ArrayList<>();
        List<byte[]> expectedNormal = new ArrayList<>();
        for (int tick = 0; tick < 40; tick++) {
            cycler.update();
            expectedCycles.add(cycler.captureCyclerState());
            expectedNormal.add(colors.capture().normalRgb());
        }
        animator.restore(checkpoint);
        colors.restore(normal);
        assertArrayEquals(checkpoint.extra(), animator.capture().extra());
        for (int tick = 0; tick < 40; tick++) {
            cycler.update();
            assertArrayEquals(expectedCycles.get(tick), cycler.captureCyclerState());
            assertArrayEquals(expectedNormal.get(tick), colors.capture().normalRgb());
        }

        byte[] before = cycler.captureCyclerState();
        int colorBytes = level.getPaletteCount() * Palette.PALETTE_SIZE * 3;
        byte[] wrongSurface = before.clone();
        int lengthOffset = before.length - Integer.BYTES - colorBytes;
        assertEquals(colorBytes, ByteBuffer.wrap(before).getInt(lengthOffset));
        ByteBuffer.wrap(wrongSurface).putInt(lengthOffset, 0);
        for (byte[] invalid : List.of(new byte[0], wrongSurface, Arrays.copyOf(before, before.length - 1))) {
            assertThrows(IllegalArgumentException.class, () -> cycler.restoreCyclerState(invalid));
            assertArrayEquals(before, cycler.captureCyclerState());
        }
    }

    private static final class TestLevel extends AbstractLevel {
        TestLevel(int zone) {
            super(zone);
            patterns = new Pattern[1024];
            patternCount = patterns.length;
            Arrays.setAll(patterns, i -> new Pattern());
            palettes = new Palette[getPaletteCount()];
            Arrays.setAll(palettes, i -> new Palette());
        }

        Palette[] paletteRows() { return palettes; }
    }
}
