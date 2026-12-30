package com.openggf.platform;

import com.sun.management.ThreadMXBean;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;

import java.lang.management.ManagementFactory;

import static com.openggf.platform.FrameDiagnostics.Phase.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@Isolated
class TestPerformanceReport {
    @AfterEach void reset() { PerformanceReport.cancel(); }

    @Test void inactiveHotPathDoesNotAllocateOrReachTheDevice() {
        PerformanceReport.cancel();
        var device = mock(PerformanceReport.Device.class);
        var host = mock(PerformanceReport.Host.class);
        when(host.openReport()).thenReturn(device);
        PerformanceReport.arm(host);
        PerformanceReport.cancel();
        verify(device).close();
        var bean = (ThreadMXBean) ManagementFactory.getThreadMXBean();
        long thread = Thread.currentThread().threadId();
        probe(100_000);
        // The JVM can charge one-off bookkeeping to this thread. A real allocation
        // on this path would show up in every round.
        long bytes = Long.MAX_VALUE;
        for (int round = 0; round < 5 && bytes != 0; round++) {
            long start = bean.getThreadAllocatedBytes(thread);
            int hits = probe(100_000);
            bytes = Math.min(bytes, bean.getThreadAllocatedBytes(thread) - start);
            assertEquals(0, hits);
        }
        assertEquals(0, bytes);
        verifyNoMoreInteractions(device);
    }

    private static int probe(int n) {
        int hits = 0;
        for (int i = 0; i < n; i++) {
            var capture = PerformanceReport.active();
            if (capture != null) {
                capture.beginDraw();
                hits++;
            }
            if (PerformanceReport.notice()) hits++;
        }
        return hits;
    }

    @Test void lostContextAbandonsQueriesEvenIfSwapIsStillReturning() {
        var device = mock(PerformanceReport.Device.class);
        var host = mock(PerformanceReport.Host.class);
        when(host.openReport()).thenReturn(device);
        PerformanceReport.arm(host);
        var report = PerformanceReport.active();
        report.play(true, 0);
        clearInvocations(device);
        PerformanceReport.contextLost();
        report.swapped(0);
        PerformanceReport.cancel();
        assertNull(PerformanceReport.active());
        verifyNoInteractions(device);
    }

    @Test void discardsInvalidGpuSamplesAndNeverUsesMissingDataAsFastGpuEvidence() {
        var report = new PerformanceReport(mock(PerformanceReport.Device.class));
        report.gpu(20_000_000, true);
        report.gpu(0, false);
        report.gpu(0xffffffffL, false);
        assertEquals(0, report.sampleCount(GPU));
        report.gpu(3_100_001, false);
        assertEquals(3200, report.upperMicros(GPU, 95));
        assertEquals("Couldn't tell. Try again somewhere slower.", PerformanceReport.verdict(30, 60, 60, 1500, 0, 0, 900));
        assertEquals("Your graphics chip is holding the game back.", PerformanceReport.verdict(30, 60, 60, 5000, 19000, 890, 900));
        assertEquals("Your processor is holding the game back.", PerformanceReport.verdict(30, 60, 60, 21000, 8000, 900, 900));
        assertEquals("The game ran at full speed.", PerformanceReport.verdict(60, 60, 60, 3000, 0, 0, 1800));
    }

    @Test void savesOnceAfterThirtySecondsOfPlayWithoutSharingOrCountingSuspension() {
        var device = mock(PerformanceReport.Device.class);
        var host = mock(PerformanceReport.Host.class);
        when(host.openReport()).thenReturn(device);
        when(device.device()).thenReturn("OpenGGF build on phone\nChip and GPU");
        when(device.save(anyString())).thenReturn(true);
        PerformanceReport.arm(host);
        var report = PerformanceReport.active();
        report.scene("S2\nSettings", 60, 60);
        report.play(true, 0);
        for (int i = 0; i <= 900; i++) report.swappedAt(0, 0, 1 + i * 1_000_000_000L / 60, 0);
        report.play(false, 0);
        assertEquals(15, report.remaining());
        report.play(true, 0);
        for (int i = 0; i < 900; i++) report.swappedAt(0, 0, 90_000_000_000L + i * 1_000_000_000L / 60, 0);
        verify(device, never()).save(anyString());
        report.swappedAt(0, 0, 105_000_000_000L, 0);
        verify(device).save(argThat(text -> text.contains("Play time (ms) 30000")
                && text.contains("GPU  unavailable") && text.lines().skip(6).findFirst().orElseThrow().isBlank()));
        verify(device).close();
        verify(host, never()).shareReport();
        assertNull(PerformanceReport.active());
    }

    @Test void engineShareUsesWholeSwapIntervalsAndExcludesPausesAndWorkerCpu() {
        var device = mock(PerformanceReport.Device.class);
        var report = new PerformanceReport(device);
        report.scene("Level", 60, 60);
        report.play(true, 0);
        report.swappedAt(0, 0, 100, 50);
        when(device.cpuNanos()).thenReturn(200_000L);
        report.updated(0);
        report.workerSound(500);
        report.swappedAt(0, 0, 300, 200);
        report.play(false, 0);
        report.play(true, 0);
        report.swappedAt(0, 0, 10000, 9000);
        report.swappedAt(0, 0, 10100, 9030);
        assertTrue(report.format("", 0).contains("(one core) 60.0%"));
        assertEquals(1, report.sampleCount(CPU_ONE_UPDATE));
        assertEquals(200, report.upperMicros(CPU_ONE_UPDATE, 50));
        verify(device, times(1)).sampleCore();
        report.swappedAt(0, 0, 10200, -1);
        assertTrue(report.format("", 0).contains("(one core) unavailable"));
    }

    @Test void sampledDrawChargesOverlayOnceAndLeavesOtherPicturesUntimedInsideGl() {
        var host = mock(PerformanceReport.Host.class);
        var device = mock(PerformanceReport.Device.class);
        when(host.openReport()).thenReturn(device);
        PerformanceReport.arm(host);
        var report = PerformanceReport.active();
        report.scene("Level", 60, 60);
        report.play(true, 0);
        assertEquals(-1, PerformanceReport.beginGl());
        var now = new java.util.concurrent.atomic.AtomicLong();
        when(device.cpuNanos()).thenAnswer(call -> now.get());
        long start = report.beginDraw();
        long texture = PerformanceReport.beginGl();
        now.addAndGet(100_000);
        PerformanceReport.endGl(texture, DRAW_TEXTURE);
        long buffer = PerformanceReport.beginGl();
        now.addAndGet(200_000);
        PerformanceReport.endGl(buffer, DRAW_BUFFER);
        long submit = PerformanceReport.beginGl();
        now.addAndGet(300_000);
        PerformanceReport.endGl(submit, DRAW_SUBMIT);
        long overlay = report.beginOverlay();
        assertEquals(-1, PerformanceReport.beginGl());
        now.addAndGet(400_000);
        report.endOverlay(overlay);
        now.addAndGet(500_000);
        report.drawn(start);
        report.swappedAt(0, 0, 1, now.get());
        assertEquals(100, report.upperMicros(DRAW_TEXTURE, 50));
        assertEquals(200, report.upperMicros(DRAW_BUFFER, 50));
        assertEquals(300, report.upperMicros(DRAW_SUBMIT, 50));
        assertEquals(400, report.upperMicros(DRAW_OVERLAY, 50));
        assertEquals(500, report.upperMicros(DRAW_OTHER, 50));
        assertEquals(1500, report.upperMicros(DRAW, 50));
        start = report.beginDraw();
        assertEquals(-1, PerformanceReport.beginGl());
        report.drawn(start);
        report.swappedAt(0, 0, 2, now.get());
        assertEquals(1, report.sampleCount(DRAW_OTHER));
    }

    @Test void onlyActivePlayCountsAndMultipleUpdatesAreSummedPerPicture() {
        var device = mock(PerformanceReport.Device.class);
        var report = new PerformanceReport(device);
        report.scene("S2", 60, 60);
        report.play(false, 0);
        report.beginDraw();
        report.swapped(0);
        verifyNoInteractions(device);
        report.play(true, 0);
        when(device.cpuNanos()).thenReturn(1_000_000L, 2_000_000L, 4_000_000L, 5_000_000L, 6_000_000L);
        report.sound(500_000L);
        report.updated(0);
        report.updated(2_000_000L);
        report.workerSound(800_000L);
        report.beginSwap();
        report.swapped(1);
        assertEquals(3500, report.upperMicros(UPDATE, 50));
        assertEquals(0, report.sampleCount(CPU_ONE_UPDATE));
        assertTrue(report.format("", 0).contains("per game update (us) 1750"));
        assertTrue(report.format("", 0).contains("0/1/2/3/4+ updates 0/0/1/0/0"));
        assertEquals(1300, report.upperMicros(AUDIO, 50));
        assertEquals(1000, report.upperMicros(SWAP, 50));
        assertEquals(1, report.sampleCount(SWAP_WALL));
        report.play(false, 1);
        report.swapped(2);
        assertEquals(1, report.sampleCount(UPDATE));
    }

    @Test void waitsAccumulateAcrossPollsAndResetOnPauseAndSwap() {
        var report = new PerformanceReport(mock(PerformanceReport.Device.class));
        report.scene("Level", 60, 60);
        report.play(true, 0);
        report.waited(10_000_000);
        report.play(false, 0);
        report.play(true, 0);
        report.waited(200_000);
        report.waited(500_000);
        report.updated(report.beginUpdate());
        report.updated(report.beginUpdate());
        report.drawn(report.beginDraw());
        report.beginSwap();
        report.swapped(0);
        assertEquals(700, report.upperMicros(ENGINE_WAIT, 50));
        assertEquals(1, report.sampleCount(UPDATE_WALL));
        assertEquals(1, report.sampleCount(DRAW_WALL));
        assertEquals(1, report.sampleCount(SWAP_OFF_CPU));
        report.beginSwap();
        report.swapped(0);
        assertEquals(0, report.upperMicros(ENGINE_WAIT, 50));
        assertTrue(report.format("", 0).contains("Mean us ENGINE_WAIT / SWAP_WALL / SWAP_OFF_CPU 350 /"));
    }
}
