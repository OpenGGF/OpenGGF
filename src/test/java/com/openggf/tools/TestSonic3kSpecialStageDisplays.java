package com.openggf.tools;

import com.openggf.configuration.SonicConfiguration;
import com.openggf.game.GameServices;
import com.openggf.game.SpecialStageViewport;
import com.openggf.game.sonic3k.specialstage.S3kSpecialStageTraceData;
import com.openggf.game.sonic3k.specialstage.Sonic3kSpecialStageProvider;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class TestSonic3kSpecialStageDisplays {
    @Test
    @RequiresRom(SonicGame.SONIC_3K)
    void filmsARecordedSuperEmeraldThroughTheExitSpinWithoutChangingTheStage() throws Exception {
        var directory = Path.of("src/test/resources/traces/s3k/runs/s3k-knuckles-complete-superemeralds/ss_10");
        var trace = S3kSpecialStageTraceData.load(directory);
        try (var boot = new HeadlessGameBoot(800, 224, 800, 224)) {
            var config = GameServices.configuration();
            config.clearSessionOverrides();
            var team = SpecialStageRecording.team(directory);
            config.setSessionOverride(SonicConfiguration.MAIN_CHARACTER_CODE, team.getFirst());
            config.setSessionOverride(SonicConfiguration.SIDEKICK_CHARACTER_CODE, team.getLast());
            config.setSessionOverride(SonicConfiguration.CROSS_GAME_FEATURES_ENABLED, false);
            boot.boot(RomTestUtils.ensureSonic3kRomAvailable().toPath(), 0, 0);
            var stage = (Sonic3kSpecialStageProvider) GameServices.module().getSpecialStageProvider();
            try (var run = new SpecialStageRecording(directory, stage)) {
                assertTrue(stage.getManager().isSuperEmeraldMode());
                int seen = 0;
                for (int row = 0; row <= run.finishRow() && !stage.isFinished(); row++) {
                    run.step();
                    if (run.loading() || row >= trace.frameCount() || trace.getFrame(row).lag()) continue;
                    var expected = trace.getFrame(row);
                    var actual = stage.getManager().captureComparisonState();
                    assertEquals(expected.animFrame(), actual.animFrame());
                    assertEquals(expected.spheresLeft(), actual.spheresLeft());
                    assertEquals(expected.ringCount(), actual.ringsCollected());
                    int bit = 1 << actual.animFrame();
                    if ((seen & bit) != 0) continue;
                    seen |= bit;
                    long before = run.state();
                    for (int width : new int[]{320, 800}) {
                        stage.setSpecialStageViewport(SpecialStageViewport.fromLogicalWidth(width));
                        stage.draw();
                        GameServices.graphics().flush();
                        assertEquals(before, run.state(), "drawing changed the stage at row " + row);
                    }
                }
                assertEquals(23, Integer.bitCount(seen));
                assertTrue(stage.isFinished());
                assertTrue(stage.isEmeraldCollected());
            } finally {
                stage.reset();
            }
        }
    }
}
