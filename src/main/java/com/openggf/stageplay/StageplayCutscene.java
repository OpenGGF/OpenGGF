package com.openggf.stageplay;

import com.openggf.game.ModApi;
import com.openggf.mods.code.ModContext;
import java.io.IOException;
import java.util.Objects;

/**
 * A Stageplay scene a mod's full-screen {@link com.openggf.mods.scene.ModScene} can play with
 * {@link com.openggf.mods.scene.SceneContext#playStageplay}. Load it in {@code GgfMod.register}
 * (mod files are readable only then) and hand it to the scene factory; the scene is resumed through
 * {@link com.openggf.mods.scene.ModScene#stageplayEnded} with a {@link Result} once it ends.
 *
 * <p>The handle is immutable and owned by the mod that loaded it: another mod's scene cannot play it.
 * Actors are detached performers; a scene that binds the native player belongs in a level through
 * {@link StageplayPlayback}.
 */
@ModApi
public final class StageplayCutscene {
    /** How a played cutscene ended. */
    @ModApi
    public enum Outcome {
        /** Every frame was shown. */
        COMPLETED,
        /** The player skipped it with Start. */
        SKIPPED,
        /** It could not be shown (a missing ROM, an asset that failed to decode); {@link Result#failure()} says why. */
        FAILED
    }

    /**
     * The end of one {@link com.openggf.mods.scene.SceneContext#playStageplay} request.
     *
     * @param asset   the scene path the cutscene was loaded from
     * @param outcome how it ended
     * @param frames  scene frames shown before it ended
     * @param failure why it failed, or empty unless {@link Outcome#FAILED}
     */
    @ModApi
    public record Result(String asset, Outcome outcome, int frames, String failure) {
        public Result {
            Objects.requireNonNull(asset, "asset");
            Objects.requireNonNull(outcome, "outcome");
            Objects.requireNonNull(failure, "failure");
            if (frames < 0) throw new IllegalArgumentException("frames must not be negative");
        }
    }

    private final String owner;
    private final String asset;
    final StageplayPlayback.Prepared prepared;

    private StageplayCutscene(String owner, String asset, StageplayPlayback.Prepared prepared) {
        this.owner = owner;
        this.asset = asset;
        this.prepared = prepared;
    }

    /**
     * Reads a compiled {@code .stageplay} scene, and the decor, portrait, voice and authored-level files
     * it names (relative to its folder), through the mod's bounded asset root. Call it only from
     * {@code GgfMod.register}.
     *
     * @throws IOException if the scene or one of its files is missing, malformed or over budget
     * @throws IllegalStateException if registration has closed
     */
    public static StageplayCutscene load(ModContext context, String sceneAsset) throws IOException {
        Objects.requireNonNull(context, "context");
        Objects.requireNonNull(sceneAsset, "sceneAsset");
        return new StageplayCutscene(context.ownerModId(), sceneAsset,
                StageplayPlayback.prepare(context, sceneAsset, ""));
    }

    /** Engine and test construction from an already validated document with no external files. */
    static StageplayCutscene of(String owner, String asset, StageplayDocument document) {
        return new StageplayCutscene(Objects.requireNonNull(owner), Objects.requireNonNull(asset),
                new StageplayPlayback.Prepared(document, java.util.Map.of(), java.util.Map.of()));
    }

    /** The mod that loaded this cutscene. */
    public String ownerModId() { return owner; }

    /** The scene path it was loaded from. */
    public String asset() { return asset; }

    /** The scene's length in 60 Hz frames. */
    public int durationFrames() { return prepared.document().durationFrames(); }

    StageplayDocument document() { return prepared.document(); }
}
