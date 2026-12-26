package com.openggf.platform;

import org.junit.jupiter.api.Test;

import static com.openggf.platform.FrameDiagnostics.Phase.*;
import static org.junit.jupiter.api.Assertions.*;

class TestFrameDiagnostics {
    private static final class Probe extends FrameDiagnostics {
        String line;
        @Override protected void publish(String summary) { line = summary; }
    }

    @Test void separatesTicksFromPicturesAndKeepsTheTailAcrossReports() {
        var probe = new Probe();
        probe.restart(1);
        for (int i = 1; i <= 100; i++) probe.sample(UPDATE, i * 100_000L);
        probe.sample(DRAW, 250_000_001);
        probe.swapCompleted(100);
        assertFalse(probe.due(5_000_000_000L));
        assertTrue(probe.due(5_000_000_001L));
        probe.report(5_000_000_001L, "test");
        assertTrue(probe.line.contains("UPDATE=100:5000/9500/9900"), probe.line);
        assertTrue(probe.line.contains("DRAW=1:>250000"), probe.line);
        probe.swapCompleted(16_666_767);
        probe.report(10_000_000_001L, "test");
        assertFalse(probe.line.contains("UPDATE"));
        assertTrue(probe.line.contains("SWAP_GAP=1:16700"), probe.line);
        probe.restart(11_000_000_001L);
        probe.swapCompleted(12_000_000_001L);
        probe.report(16_000_000_001L, "test");
        assertFalse(probe.line.contains("SWAP_GAP"));
    }
}
