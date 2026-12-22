package com.openggf.mods.scene;

/**
 * A full-screen screen owned by a mod: a menu, a minigame, or a whole game drawn with
 * {@link SceneCanvas} instead of the level renderer.
 *
 * <p>The engine calls {@link #enter} once when the scene opens, then {@link #update} 60 times
 * per second and {@link #draw} once per presented frame, and finally {@link #exit} when the
 * scene closes for any reason (the scene asked to leave, the player held Escape, or the
 * engine shut down). Every call runs inside the mod fault boundary: an exception disables
 * the mod and returns the player to the master title instead of crashing the engine.
 *
 * <p>Keep all state on the scene instance. Mod classes may not hold static state.
 *
 * <pre>{@code
 * public final class HelloScene implements ModScene {
 *     private int ticks;
 *     public void enter(SceneContext ctx) { ctx.audio().playMusic(0x2F); }
 *     public void update(SceneContext ctx) {
 *         ticks++;
 *         if (ctx.buttonPressed(SceneButtons.B)) ctx.exitToGameTitle();   // B goes back
 *     }
 *     public void draw(SceneContext ctx, SceneCanvas canvas) {
 *         canvas.clear(0x102040);
 *         canvas.text("HELLO " + ticks / 60, 16, 16, 0xFFFFFFFF);
 *     }
 * }
 * }</pre>
 */
@com.openggf.game.ModApi
public interface ModScene {
    /** The scene opens: load art, start music. */
    void enter(SceneContext ctx);

    /** One 60 Hz tick: read input and advance state. Do not draw here. */
    void update(SceneContext ctx);

    /** Draws the current state. Must not change game state; it may be skipped or repeated. */
    void draw(SceneContext ctx, SceneCanvas canvas);

    /** An act has ended. The original scene/context and ROM library are retained.
     * Audio is re-prepared before this fault-bounded callback; restart desired music here. */
    default void resume(SceneContext context, ActResult result) {}

    /**
     * A cutscene started with {@link SceneContext#playStageplay} has ended and the scene is shown
     * again; called once per request, on the same scene and context. Restart any
     * {@link SceneContext#music()} players here; driver music playing at the start is restored.
     */
    default void stageplayEnded(SceneContext ctx, com.openggf.stageplay.StageplayCutscene.Result result) {}

    /**
     * True while the scene takes keyboard text (a name, an address, chat). The engine then holds
     * back its global keyboard shortcuts (display profile, shaders, capture) so typing cannot
     * trigger them. Polled once per frame; keep it cheap.
     */
    default boolean capturesTextInput() {
        return false;
    }

    /** A run launched through {@link SceneContext#gameplay()} has ended and the scene is shown again. */
    default void resumed(SceneContext ctx, com.openggf.mods.run.RunEndReason reason) {
    }

    /**
     * The window lost foreground focus or was minimized. Called on the engine/platform thread
     * even while updates are paused or this scene is suspended. Clear revealed secrets here.
     * This callback runs inside the owner's fault boundary and stops after the visit closes.
     */
    default void focusLost(SceneContext ctx) {}

    /** The scene is closing; save anything worth keeping. Images are released afterwards. */
    default void exit(SceneContext ctx) {
    }
}
