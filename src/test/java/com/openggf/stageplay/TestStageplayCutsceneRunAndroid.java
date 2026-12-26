package com.openggf.stageplay;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * On Android a cutscene ends as FAILED with a plain reason before any stage exists, so a scene can
 * play its written fallback; every other runtime still creates the stage.
 */
class TestStageplayCutsceneRunAndroid {
    private static StageplayCutscene cutscene() {
        return StageplayCutscene.of("islands", "stageplay/west-arrive.stageplay",
                StageplayDocument.empty("s3k", 0, 0, 0, 0, 320, 224).withDurationFrames(4));
    }

    @Test
    void androidFailsBeforeCreatingAStage() {
        var run = new StageplayCutsceneRun(cutscene(), true, List.of("s3k"),
                () -> fail("Android must not create a Stageplay stage"), "Dalvik");
        var result = run.tick(false);
        assertEquals(new StageplayCutscene.Result("stageplay/west-arrive.stageplay",
                StageplayCutscene.Outcome.FAILED, 0,
                "Stageplay scenes need a second program that Android cannot run"), result);
        assertTrue(run.finished());
        run.close();
    }

    @Test
    void otherRuntimesStillCreateTheStage() {
        int[] created = {0};
        var run = new StageplayCutsceneRun(cutscene(), false, List.of("s3k"), () -> {
            created[0]++;
            return new StageplayCutsceneRun.Stage() {
                @Override public void prepare() { }
                @Override public void frame(int frame) { }
                @Override public void draw(int frame, float[] projection, int[] viewport) { }
                @Override public void stop() { }
                @Override public void close() { }
            };
        }, "OpenJDK 64-Bit Server VM");
        assertEquals(null, run.tick(false));
        assertEquals(1, created[0]);
        run.close();
    }
}
