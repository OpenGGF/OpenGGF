package com.openggf.stageplay;

import com.openggf.audio.AudioManager;
import com.openggf.mods.scene.host.SceneRomLibrary;
import java.util.List;
import java.util.Objects;
import java.util.function.Supplier;

/**
 * Engine-internal: one play of a {@link StageplayCutscene} on behalf of a mod scene host. The host
 * calls {@link #tick} once per 60 Hz scene tick and {@link #draw} per presented frame; {@code tick}
 * returns the {@link StageplayCutscene.Result} exactly once, on the tick the cutscene ends, after
 * the stage has stopped (restoring the borrowed soundtrack) and been released. Failures inside the
 * stage end the play as {@link StageplayCutscene.Outcome#FAILED}; they never escape to the caller.
 */
public final class StageplayCutsceneRun implements AutoCloseable {
    /** The presentation a run drives. The live stage renders through the scene's ROM library. */
    public interface Stage extends AutoCloseable {
        /** Validates resources and prepares audio before the first frame. */
        void prepare();
        /** Evaluates and plays one forward frame. */
        void frame(int frame);
        /** Draws the last evaluated frame; a null projection records without rendering. */
        void draw(int frame, float[] projection, int[] viewport);
        /** Stops audio and restores the soundtrack that was playing at entry. */
        void stop();
        /** Releases the stage; never restores audio twice. */
        @Override void close();
    }

    /** Per-tick dialogue observation for capture tooling. {@code line} is -1 with no active line. */
    public record DialogueState(String asset, int frame, int line, boolean ready, boolean end) { }

    private final StageplayCutscene cutscene;
    private final boolean skippable;
    private final Supplier<Stage> stages;
    private Stage stage;
    private int frame = -1;
    private RuntimeException deferredFailure;
    private StageplayCutscene.Result result;

    /** A run whose stage is created on its first tick. */
    public StageplayCutsceneRun(StageplayCutscene cutscene, boolean skippable, Supplier<Stage> stages) {
        this.cutscene = Objects.requireNonNull(cutscene, "cutscene");
        this.skippable = skippable;
        this.stages = Objects.requireNonNull(stages, "stages");
    }

    /** The live stage: the scene's ROM library (not owned) and the engine audio manager. */
    public static StageplayCutsceneRun live(StageplayCutscene cutscene, boolean skippable,
                                           SceneRomLibrary library, AudioManager audio) {
        return new StageplayCutsceneRun(cutscene, skippable,
                () -> StageplayPlayback.sceneStage(cutscene.prepared, library, audio));
    }

    public StageplayCutscene cutscene() { return cutscene; }

    /** The cutscene's picture size in pixels. */
    public int width() { return cutscene.document().width(); }
    public int height() { return cutscene.document().height(); }

    /** The frame last shown, or -1 before the first. */
    public int frame() { return frame; }

    /** True once the result has been returned. */
    public boolean finished() { return result != null; }

    /**
     * Advances one tick. Returns null while the cutscene plays and its result on the tick it ends.
     *
     * @param skipPressed player 1 pressed Start this tick
     */
    public StageplayCutscene.Result tick(boolean skipPressed) {
        if (result != null) throw new IllegalStateException("Cutscene has already ended");
        try {
            if (deferredFailure != null) { var failure = deferredFailure; deferredFailure = null; throw failure; }
            if (stage == null) {
                stage = Objects.requireNonNull(stages.get(), "stage");
                stage.prepare();
            }
            if (skippable && skipPressed) return finish(StageplayCutscene.Outcome.SKIPPED, "");
            if (frame + 1 >= cutscene.durationFrames()) return finish(StageplayCutscene.Outcome.COMPLETED, "");
            stage.frame(frame + 1);
            frame++;
            return null;
        } catch (RuntimeException failure) {
            String message = failure.getMessage() == null ? failure.getClass().getSimpleName() : failure.getMessage();
            return finish(StageplayCutscene.Outcome.FAILED, message);
        }
    }

    /** Draws the current frame. A drawing failure ends the play as FAILED on the next tick. */
    public void draw(float[] projection, int[] viewport) {
        if (result != null || stage == null || frame < 0 || deferredFailure != null) return;
        try { stage.draw(frame, projection, viewport); }
        catch (RuntimeException failure) { deferredFailure = failure; }
    }

    /** The active dialogue line at the frame last shown. */
    public DialogueState dialogueState() {
        StageplayDocument document = cutscene.document();
        if (result != null || frame < 0) return new DialogueState(cutscene.asset(), frame, -1, false, false);
        List<StageplayDocument.DialogueCue> cues = document.dialogue();
        for (int index = 0; index < cues.size(); index++) {
            var cue = cues.get(index);
            if (cue.startFrame() > frame || frame >= cue.endFrame()) continue;
            List<Integer> reveals = StageplayDialogue.revealFrames(document, cue);
            int elapsed = frame - cue.startFrame();
            boolean ready = reveals.isEmpty() || elapsed >= reveals.get(reveals.size() - 1);
            return new DialogueState(cutscene.asset(), frame, index, ready, frame == cue.endFrame() - 1);
        }
        return new DialogueState(cutscene.asset(), frame, -1, false, false);
    }

    private StageplayCutscene.Result finish(StageplayCutscene.Outcome outcome, String failure) {
        String reason = failure;
        try { release(); }
        catch (RuntimeException cleanup) {
            if (outcome != StageplayCutscene.Outcome.FAILED) {
                outcome = StageplayCutscene.Outcome.FAILED;
                reason = cleanup.getMessage() == null ? cleanup.getClass().getSimpleName() : cleanup.getMessage();
            }
        }
        result = new StageplayCutscene.Result(cutscene.asset(), outcome, frame + 1, reason);
        return result;
    }

    private void release() {
        Stage owned = stage;
        stage = null;
        if (owned == null) return;
        try { owned.stop(); } finally { owned.close(); }
    }

    /** Abandons an unfinished play (its scene closed); restores audio and releases the stage. */
    @Override public void close() {
        if (result == null) result = new StageplayCutscene.Result(cutscene.asset(),
                StageplayCutscene.Outcome.FAILED, frame + 1, "Scene closed");
        release();
    }
}
