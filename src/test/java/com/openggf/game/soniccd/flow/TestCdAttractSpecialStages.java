package com.openggf.game.soniccd.flow;

import com.openggf.game.GameMode;
import com.openggf.game.soniccd.media.CdTestDisc;
import com.openggf.game.soniccd.program.CdProgramFlow;
import com.openggf.game.soniccd.special.CdSpecialStageProvider;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

@EnabledOnOs(OS.LINUX)
class TestCdAttractSpecialStages {
    @RegisterExtension
    static final CdTestDisc DISC = new CdTestDisc();

    @ParameterizedTest
    // The European disc supplies separate recordings for both attract demos.
    @CsvSource({"2,0,0,160,3,20", "4,5,4,60,0,120"})
    void titleTimeoutRunsTheDiscDemoAndReturnsToTheTitle(
            int precedingDemos, int stageIndex, int ntscUfos, int ntscRings, int palUfos, int palRings) throws Exception {
        var disc = DISC.borrow();
        try (CdFlowHarness h = new CdFlowHarness(disc, null)) {
            for (int i = 0; i < precedingDemos; i++) h.scenes.flow().titleExited(CdProgramFlow.EXIT_DEMO);
            h.until(() -> h.loop.getCurrentGameMode() == GameMode.SPECIAL_STAGE, 6000, 0);
            var provider = assertInstanceOf(CdSpecialStageProvider.class, h.loop.getActiveSpecialStageProvider());
            assertEquals(stageIndex, provider.getCurrentStage());
            assertTrue(provider.session().stage().flags().demoInput());

            h.until(provider::isFinished, 3000, 0);
            var result = provider.result();
            boolean pal = disc.variant().pal();
            assertEquals(pal ? palUfos : ntscUfos, result.ufosLeft());
            assertEquals(pal ? palRings : ntscRings, result.rings());
            assertFalse(result.showsResults());
            h.until(() -> {
                GameMode mode = h.loop.getCurrentGameMode();
                assertTrue(mode == GameMode.SPECIAL_STAGE || mode == GameMode.OPTIONS
                        || mode == GameMode.TITLE_SCREEN, "unexpected return mode " + mode);
                return mode == GameMode.TITLE_SCREEN;
            }, 120, 0);
            assertTrue(h.scenes.route().stream().anyMatch(step -> step.startsWith("special stage ended ")));
            assertEquals(0, h.scenes.flow().timeStones());
        }
    }
}
