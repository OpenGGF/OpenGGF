package com.openggf.game.soniccd.program;

import com.openggf.game.soniccd.CdDiscDataSource;
import com.openggf.game.soniccd.CdStagePayload;
import com.openggf.game.soniccd.CdTestMedia;
import com.openggf.game.soniccd.special.CdSpecialStageResult;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;

class TestCdProgramReturns {
    @Test
    void actTwoChoosesTheBossAfterTheSpecialStageReturns() throws Exception {
        try (var disc = CdDiscDataSource.open(CdTestMedia.usaCue())) {
            var programs = new CdProgramData(disc);
            assertEquals(CdStagePayload.R13C, bossAfterSpecialStage(programs, false, true));
            assertEquals(CdStagePayload.R13D, bossAfterSpecialStage(programs, false, false));
            assertEquals(CdStagePayload.R13C, bossAfterSpecialStage(programs, true, false));
        }
    }

    private static CdStagePayload bossAfterSpecialStage(CdProgramData programs, boolean generators, boolean won) {
        var flow = CdProgramFlow.read(programs);
        flow.titleExited(CdProgramFlow.EXIT_NEW_GAME);
        flow.stageEnded(CdStageResult.cleared(3, CdStageResult.TIME_PRESENT, false, 0x7E));
        var request = flow.stageEnded(new CdStageResult(3, CdStageResult.TIME_PRESENT, generators, true, 0x7E));
        var special = assertInstanceOf(CdProgramRequest.SpecialStage.class, request);
        var result = new CdSpecialStageResult(0, won, won ? 0 : 1, won ? 0x7F : 0x7E, 1, 0, 0, false, true);
        var boss = assertInstanceOf(CdProgramRequest.Stage.class, flow.specialStageEnded(special, result));
        assertEquals(2, flow.act());
        return boss.payload();
    }
}
