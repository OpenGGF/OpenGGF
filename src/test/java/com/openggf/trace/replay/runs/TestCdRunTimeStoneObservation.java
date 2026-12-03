package com.openggf.trace.replay.runs;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class TestCdRunTimeStoneObservation {
    @Test
    void wrongProductionMaskReportsTheReturningPhysicalRow() {
        assertNull(CdRunReplaySession.compareReturnedTimeStones(600, 1, 1));
        assertEquals("Return at BK2 row 600 time_stones expected 0x01, actual 0x00",
                CdRunReplaySession.compareReturnedTimeStones(600, 1, 0));
    }
}
