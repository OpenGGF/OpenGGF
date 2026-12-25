package com.openggf.stageplay;

import com.openggf.audio.AudioManager;
import com.openggf.mods.scene.host.SceneRomLibrary;
import com.openggf.stageplay.runtime.StageplayRomTransport;
import java.util.List;
import java.util.Objects;
import java.util.function.Supplier;

/**
 * Engine-internal: one play of a {@link StageplayCutscene} on behalf of a mod scene host. The host
 * calls {@link #tick} once per 60 Hz scene tick and {@link #draw} per presented frame; {@code tick}
 * returns the {@link StageplayCutscene.Result} exactly once, on the tick the cutscene ends, after
 * the stage has stopped (restoring the borrowed soundtrack) and been released. A cutscene needing a
 * ROM the scene cannot read ends as {@link StageplayCutscene.Outcome#FAILED} before it starts, and so
 * does every cutscene on Android: the live stage resolves frames in a second Java program, which
 * Android cannot start.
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
    private final List<String> availableGames;
    private final Supplier<Stage> stages;
    private final boolean android;
    private Stage stage;
    private int frame = -1;
    private StageplayCutscene.Result result;

    /**
     * A run whose stage is created on its first tick. {@code availableGames} are the games whose ROMs
     * the stage can read, or null when the scene has no ROM library; a cutscene that needs another
     * game ends as FAILED before any stage is created.
     */
    public StageplayCutsceneRun(StageplayCutscene cutscene, boolean skippable, List<String> availableGames,
                                Supplier<Stage> stages) {
        this(cutscene, skippable, availableGames, stages, System.getProperty("java.vm.name"));
    }

    /** As above, for the runtime named {@code vmName}; ART reports the Dalvik VM name on Android. */
    StageplayCutsceneRun(StageplayCutscene cutscene, boolean skippable, List<String> availableGames,
                         Supplier<Stage> stages, String vmName) {
        this.android = "Dalvik".equals(vmName);
        this.cutscene = Objects.requireNonNull(cutscene, "cutscene");
        this.skippable = skippable;
        this.availableGames = availableGames == null ? null : List.copyOf(availableGames);
        this.stages = Objects.requireNonNull(stages, "stages");
    }

    /** The live stage: the scene's ROM library (not owned) and the engine audio manager. */
    public static StageplayCutsceneRun live(StageplayCutscene cutscene, boolean skippable,
                                           SceneRomLibrary library, AudioManager audio) {
        return new StageplayCutsceneRun(cutscene, skippable,
                library == null || audio == null ? null : library.availableGames(),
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
     * A cutscene whose ROMs this scene cannot read fails before it starts; any other stage failure
     * is an engine fault and propagates.
     *
     * @param skipPressed player 1 pressed Start this tick
     */
    public StageplayCutscene.Result tick(boolean skipPressed) {
        if (result != null) throw new IllegalStateException("Cutscene has already ended");
        if (stage == null) {
            String missing = missingRequirement();
            if (!missing.isEmpty()) return finish(StageplayCutscene.Outcome.FAILED, missing);
            stage = Objects.requireNonNull(stages.get(), "stage");
            stage.prepare();
        }
        if (skippable && skipPressed) return finish(StageplayCutscene.Outcome.SKIPPED, "");
        if (frame + 1 >= cutscene.durationFrames()) return finish(StageplayCutscene.Outcome.COMPLETED, "");
        stage.frame(frame + 1);
        frame++;
        return null;
    }

    private String missingRequirement() {
        if (android) return "Stageplay scenes need a second program that Android cannot run";
        if (availableGames == null) return "This scene has no ROM library or audio for Stageplay";
        for (String game : StageplayRomTransport.requiredGames(cutscene.document()))
            if (!availableGames.contains(game)) return "Supply the " + game + " ROM to play " + cutscene.asset();
        return "";
    }

    /** Draws the current frame; a null projection records without rendering. */
    public void draw(float[] projection, int[] viewport) {
        if (result != null || stage == null || frame < 0) return;
        stage.draw(frame, projection, viewport);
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
        result = new StageplayCutscene.Result(cutscene.asset(), outcome, frame + 1, failure);
        release();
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
