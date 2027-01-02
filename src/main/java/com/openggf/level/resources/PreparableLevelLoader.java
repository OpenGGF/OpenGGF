package com.openggf.level.resources;

import com.openggf.level.Level;

import java.io.IOException;
import java.util.concurrent.Callable;

/**
 * A game whose level loads can be split into an off-thread build and a
 * frame-thread install.
 *
 * <p>Seamless act transitions (for example the S3K AIZ1 fire hand-off) already
 * wait several seconds on ROM-modelled decompression queues before the target
 * level is installed. The engine's own level construction is host-side work
 * with no ROM counterpart, so it may run during that wait instead of on the
 * install frame. Correctness contract:
 *
 * <ul>
 *   <li>{@link #prepareLevelBuildTask} captures configuration on the frame thread.
 *       Its returned task reads only the bound ROM and immutable inputs; it produces
 *       the same data as a synchronous load for those inputs, minus graphics publication.</li>
 *   <li>{@link #installPreparedLevel} runs on the frame thread and performs
 *       everything the synchronous load does after construction (graphics
 *       publication, load-time palette overrides).</li>
 *   <li>Native transition owners choose the install frame and can load
 *       synchronously when their build is unavailable. Hosted encounters on
 *       ready-only loaders reserve a completed build before requesting an install.</li>
 * </ul>
 */
public interface PreparableLevelLoader {

    /**
     * Captures load inputs on the frame thread and returns the ROM-only build task.
     * The task must not resolve current-session services when it later executes.
     * Returns {@code null} if this loader cannot prepare the requested level.
     *
     * @param levelIndex  the game's level index
     * @param mutationKey the seamless-transition mutation the install will
     *                    apply afterwards, or {@code null}; the loader may
     *                    pre-apply the layout portion so tilemaps built from
     *                    this level already match the post-mutation layout
     */
    Callable<PreparedLevelBuild> prepareLevelBuildTask(int levelIndex, String mutationKey);

    /** A hosted build may carry separate draw-only presentation data. */
    default Callable<PreparedLevelBuild> prepareHostedEncounter(int levelIndex, boolean preview) {
        return prepareLevelBuildTask(levelIndex, null);
    }

    /**
     * The caller discards a setup build. Loaders may skip play-only cache
     * preparation in that case. The default builds the same data for both uses.
     */
    enum EntryUse { SETUP, PLAY }

    /**
     * Builds on a private, never-published module. The caller supplies all
     * session choices explicitly. No current-world state is available here.
     */
    default PreparedLevelBuild buildHostedEntry(int levelIndex, String character, EntryUse use) throws Exception {
        var task = prepareHostedEncounter(levelIndex, true);
        return task == null ? null : task.call();
    }

    /** Whether act transitions and death reloads fall back to synchronous loading if the build is late. */
    default boolean isActTransitionBuildReadyOnly() {
        return false;
    }

    /**
     * Prepares the destination's ROM data without sampling any predecessor resource bank.
     * Called from an event that knows the destination and its secondary PLC selection.
     */
    default Callable<PreparedLevelBuild> prepareResidentActTransitionTask(
            int levelIndex, boolean omitSecondaryLevelPlc) {
        return null;
    }

    /**
     * Checks the prepared inputs against the load the executing transition owns now.
     * A rejection takes the same synchronous path as a preparation miss.
     */
    default boolean transitionInputsStillMatch(
            PreparedLevelBuild build, DeferredLevelResourceTracker deferredResources) {
        return !deferredResources.hasExplicitPolicy();
    }

    /**
     * Installs a prepared build on the frame thread and returns the level
     * exactly as a synchronous {@code loadLevel(levelIndex)} would have.
     */
    Level installPreparedLevel(PreparedLevelBuild build) throws IOException;

    /**
     * Captures, on the frame thread, the inputs a synchronous {@code loadLevel(levelIndex)}
     * would use if it ran now, and returns the ROM-only task that builds that level from
     * them, or {@code null} when this load cannot be built ahead (it would read live level
     * state beyond those inputs). Used during a committed zone-entry or death
     * respawn fade so the decode can finish before the full load.
     */
    default Callable<PreparedLevelBuild> prepareReloadBuildTask(int levelIndex) {
        return null;
    }

    /**
     * True when a synchronous {@code loadLevel} of {@code build}'s level, started now,
     * would use exactly the inputs {@code build} was prepared from, so installing it yields
     * the same level. A reload build whose inputs changed (or any other build) is discarded.
     */
    default boolean reloadInputsStillMatch(PreparedLevelBuild build) {
        return false;
    }
}
