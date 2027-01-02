package com.openggf.game.mode;

import com.openggf.camera.Camera;
import com.openggf.control.LogicalInputSnapshot;
import com.openggf.game.presentation.RewindPresentation;
import com.openggf.graphics.GraphicsManager;
import com.openggf.level.LevelManager;

import java.util.function.BooleanSupplier;

/** One engine scene and one gameplay mode. Both retain their own callback and rewind identities. */
public final class SceneFrameController implements GameplayFrameController {
    private final GameplayFrameController scene;
    private final BooleanSupplier active;
    private final GameplayFrameController gameplay;
    private GameplayFrameController row;

    public SceneFrameController(GameplayFrameController scene, BooleanSupplier active,
                                GameplayFrameController gameplay) {
        this.scene = scene;
        this.active = active;
        this.gameplay = gameplay;
    }

    public GameplayFrameController scene() { return scene; }

    /** Course checkpoints taken by the mode must still exclude its own ledger. */
    public GameplayFrameController gameplay() { return gameplay; }

    // Outside a tick, consult restored playback state. During a tick, even a request from
    // an object or a scene finishing on its last HOLD cannot change the row's owner.
    private GameplayFrameController owner() {
        if (row != null) return row;
        return active.getAsBoolean() ? scene : gameplay;
    }

    @Override public boolean requiresExclusiveControl() { return true; }

    @Override public boolean beforeTick(CourseControl course, LogicalInputSnapshot input) {
        return beforeFrame(course, input) != GameplayFrameDisposition.HOLD;
    }

    @Override public GameplayFrameDisposition beforeFrame(CourseControl course, LogicalInputSnapshot input) {
        // Idle scenes also observe load generations, so a later request belongs to the right act.
        var decision = scene.beforeFrame(course, input);
        row = decision != GameplayFrameDisposition.ADVANCE_NATIVE_INPUT || active.getAsBoolean()
                ? scene : gameplay;
        return row == scene ? decision : gameplay.beforeFrame(course, input);
    }

    @Override public void afterTick(CourseControl course, boolean advanced) {
        try { row.afterTick(course, advanced); }
        finally { row = null; }
    }

    @Override public LogicalInputSnapshot nativeInput(CourseControl course) { return owner().nativeInput(course); }
    @Override public boolean capturesKeyboardText() { return owner().capturesKeyboardText(); }
    @Override public boolean retainRolling() { return owner().retainRolling(); }
    @Override public boolean drawScene() { return owner().drawScene(); }
    @Override public boolean drawScene(LevelManager level) { return owner().drawScene(level); }
    @Override public boolean drawScene(GraphicsManager graphics, Camera camera, LevelManager level) {
        return owner().drawScene(graphics, camera, level);
    }
    @Override public void drawOverlay() { owner().drawOverlay(); }
    @Override public void drawOverlay(GraphicsManager graphics, Camera camera, LevelManager level) {
        owner().drawOverlay(graphics, camera, level);
    }
    @Override public RewindPresentation rewindPresentation() { return owner().rewindPresentation(); }
    @Override public boolean presentationPaused() { return owner().presentationPaused(); }
    // A rewind can cross the scene boundary. Both owners must let the host see the key release.
    @Override public boolean allowsDebugRewind() {
        return scene.allowsDebugRewind() && gameplay.allowsDebugRewind();
    }
    @Override public boolean consumeTitleRequest() { return owner().consumeTitleRequest(); }

    @Override public void close() {
        row = null;
        try { scene.close(); }
        finally { gameplay.close(); }
    }
}
