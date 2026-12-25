package com.openggf.trace.timing;

import com.openggf.trace.timing.HardwareTimingStreamLoader.StageLoadInterruptCount;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class TestStageLoadInterruptCountReplayPort {
    private static final String STAGE = "sha256:" + "a".repeat(64);

    @Test
    void eachVisitClaimsTheCountOnceAndRewindRestoresTheCursor() {
        var port = new StageLoadInterruptCountReplayPort(List.of(
                new StageLoadInterruptCount(32, 0, STAGE, 0),
                new StageLoadInterruptCount(128, 1, STAGE, 24)));
        port.beginStageLoadCountRow(32);
        var previous = port.capture();
        assertEquals(0, port.admitStageLoadInterruptCount(STAGE));
        assertThrows(IllegalStateException.class, () -> port.admitStageLoadInterruptCount(STAGE));
        port.restore(previous);
        assertEquals(0, port.admitStageLoadInterruptCount(STAGE));
        port.beginStageLoadCountRow(128);
        assertEquals(24, port.admitStageLoadInterruptCount(STAGE));
        port.verifyStageLoadCountsComplete();
    }

    @Test
    void admissionFailsClosedForAnUnexpectedLoadOrAnUnusedRecord() {
        var port = new StageLoadInterruptCountReplayPort(List.of(new StageLoadInterruptCount(32, 0, STAGE, 24)));
        port.beginStageLoadCountRow(31);
        assertThrows(IllegalStateException.class, () -> port.admitStageLoadInterruptCount(STAGE));
        port.beginStageLoadCountRow(32);
        assertThrows(IllegalStateException.class, () -> port.admitStageLoadInterruptCount("sha256:" + "b".repeat(64)));
        assertThrows(IllegalStateException.class, port::verifyStageLoadCountsComplete);
        assertThrows(IllegalStateException.class, () -> port.beginStageLoadCountRow(33));
    }
}
