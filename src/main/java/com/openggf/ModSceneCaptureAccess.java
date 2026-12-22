package com.openggf;

import com.openggf.stageplay.StageplayCutsceneRun;

/** Capture tooling's read-only view of the loop's mod scene host, kept out of the size-ratcheted loop. */
public final class ModSceneCaptureAccess {
    private ModSceneCaptureAccess() {
    }

    /** The dialogue state of a cutscene a mod scene is playing, or null when none plays. */
    public static StageplayCutsceneRun.DialogueState stageplayDialogue(GameLoop loop) {
        return loop.modSceneHost.stageplayDialogue();
    }
}
