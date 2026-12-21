package com.openggf.mods.run;

import com.openggf.game.ModApi;
import com.openggf.mods.ui.LevelOverlayCanvas;

import java.util.List;

/**
 * The owner of a launched run: observes it, may hold it, draws over it and is told when it ends.
 * Callbacks run on the engine thread at fixed points of the frame and must not block. They
 * cannot change gameplay state; a host influences the run only through its
 * {@link com.openggf.game.session.GameplayRunPolicy}, by holding steps, and through
 * {@link RunHandle} commands applied at the next safe boundary.
 */
@ModApi
public interface RunHost {
    /**
     * First entrance on each cartridge of a planned runway route, including
     * the starting game. Acts without zone intros or live rewind can preflight
     * these stock decoders once before the first onLevelReady. No prepared
     * state or media is returned to the host. Empty for an unplanned route.
     */
    default List<RunHandle.Destination> routeEntries() {
        return List.of();
    }

    /**
     * The run's level is loaded and its first step is next: on launch, after every retry and
     * after every fast death restart ({@link RunLevelStart#deathRestart()}).
     */
    default void onLevelReady(RunLevelStart start) {
    }

    /**
     * Called before each level step. Returning false holds the run this frame: no gameplay
     * step executes and no {@link RunStep} is delivered (a countdown, a lobby wait).
     */
    default boolean admitStep(RunInput input) {
        return true;
    }

    /**
     * Asked when {@link #admitStep} admitted a step: true runs it with player 1's controller
     * released, so the player cannot act and the {@link RunStep} reports no buttons. The world
     * still advances (a lead-in while the level fades in).
     */
    default boolean holdsPlayerInput() {
        return false;
    }

    /**
     * A rolling boost shattered a spike object at this world position. Delivered once
     * per object after collision processing, just before {@link #afterStep}.
     */
    default void onSpikeBreak(int centreX, int centreY) {
    }

    /** The step just executed. */
    default void afterStep(RunStep step) {
    }

    /**
     * Asked when a host-returning run completes its act, before the run would end. Returning
     * true restarts the act as a retry ({@link #onLevelReady} follows) instead of ending the run.
     */
    default boolean retryOnActCompletion() {
        return false;
    }

    /** Ghosts to draw this frame; up to eight live and eight retiring poses are drawn. */
    default List<GhostPose> ghosts() {
        return List.of();
    }

    /**
     * Decorate a visible runway join between the level sprites and the HUD.
     * The same displayed edge clips the two HUDs during a world change.
     */
    default void drawRunwayJoin(LevelOverlayCanvas canvas, RunHandle.RunwayJoin join) {
    }

    /** Draws screen-space presentation above the level and stock HUD. */
    default void drawOverlay(LevelOverlayCanvas canvas) {
    }

    /** The run has ended; control is about to return to the host's scene. */
    default void onRunEnded(RunEndReason reason) {
    }
}
