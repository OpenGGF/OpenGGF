package com.openggf.stageplay;

import static com.openggf.stageplay.StageplayDocument.*;
import static org.junit.jupiter.api.Assertions.assertEquals;

import com.openggf.game.GameServices;
import com.openggf.game.session.EngineServices;
import com.openggf.mods.scene.host.SceneRomLibrary;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * The live stage a mod scene host uses plays a detached cutscene through a real ROM library and
 * the engine audio, with no gameplay level loaded, and completes after its last frame.
 */
@RequiresRom(SonicGame.SONIC_2)
class TestStageplayCutsceneRunRom {
    private static final int DURATION = 12;

    @Test
    void liveSceneStagePlaysADetachedCutsceneToCompletionWithoutALevel() throws Exception {
        EngineServices.current().graphics().initHeadless();
        var line = new DialogueCue("hello", 2, 10, "hero", "", "Hi", "", "", 8, 140, 304, 76, "", List.of());
        var document = StageplayDocument.empty("s2", 0, 0, 0, 528, 320, 224).withDurationFrames(DURATION)
                .withActors(List.of(new Actor("hero", "Sonic", "s2", "sonic",
                        List.of(new ActorKey(0, 160, 656, 0, -1, Facing.RIGHT, true, 1, Interpolation.HOLD)))))
                .withDialogue(List.of(line));
        var cutscene = StageplayCutscene.of("islands", "stageplay/intro.stageplay", document);
        try (var library = SceneRomLibrary.open(Map.of("s2", RomTestUtils.ensureSonic2RomAvailable().toPath()))) {
            var run = StageplayCutsceneRun.live(cutscene, false, library, GameServices.audio());
            StageplayCutscene.Result result = null;
            for (int tick = 0; tick <= DURATION && result == null; tick++) {
                result = run.tick(false);
                if (result == null) {
                    run.draw(null, null);
                    assertEquals(tick, run.frame());
                    assertEquals(tick >= 2 && tick < 10 ? 0 : -1, run.dialogueState().line());
                }
            }
            assertEquals(new StageplayCutscene.Result("stageplay/intro.stageplay",
                    StageplayCutscene.Outcome.COMPLETED, DURATION, ""), result);
            run.close();
        }
    }

    @Test
    void cutsceneOfAGameWithoutItsRomFailsInsteadOfThrowing() throws Exception {
        var document = StageplayDocument.empty("s1", 0, 0, 0, 0, 320, 224).withDurationFrames(DURATION);
        var cutscene = StageplayCutscene.of("islands", "stageplay/s1.stageplay", document);
        try (var library = SceneRomLibrary.open(Map.of("s2", RomTestUtils.ensureSonic2RomAvailable().toPath()))) {
            var run = StageplayCutsceneRun.live(cutscene, true, library, GameServices.audio());
            var result = run.tick(false);
            assertEquals(StageplayCutscene.Outcome.FAILED, result.outcome(), String.valueOf(result));
            assertEquals(0, result.frames());
        }
    }
}
