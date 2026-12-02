package com.openggf.game.soniccd;

import com.openggf.game.GameId;
import com.openggf.tests.trace.AbstractTraceReplayTest;

import java.nio.file.Path;

class TestSonicCdR11ACanonicalTrace extends AbstractTraceReplayTest {
    private static final CdStagePayload STAGE = CdStagePayload.R11A;

    @Override protected GameId hostedGame() { return GameId.SCD; }
    @Override protected int zone() { return SonicCdZoneRegistry.zoneIndex(STAGE); }
    @Override protected int act() { return SonicCdZoneRegistry.actIndex(STAGE); }
    @Override protected Path traceDirectory() {
        CanonicalCdStageTrace.require(STAGE);
        return CanonicalCdStageTrace.installedPath(STAGE);
    }
}
