package com.openggf.game.render;

/**
 * Engine-only presentation declaration for draws outside the collected sprite table.
 * An effect that draws from a secondary camera implements this and refuses motion while
 * it is active, which keeps the entire scene exact, including its attached objects.
 * Effects without a declaration follow the picture's camera and do not block motion.
 * Queries must be read-only.
 */
public interface SpecialRenderMotionPolicy {
    boolean permitsMotion(SpecialRenderEffectContext context);

    static boolean permitsScene(SpecialRenderEffectRegistry registry, SpecialRenderEffectContext context) {
        return registry == null || registry.permitsMotion(context);
    }
}
