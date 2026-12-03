package com.openggf.level;

import com.openggf.graphics.SpriteMotionInternalAccess;
import com.openggf.sprites.managers.SpriteManager;
import java.util.Objects;

/** The live window and opt-in gameplay capture bridge to renderer motion history. */
public final class LevelMotionAccess {
    private LevelMotionAccess() { }
    /** Install capture intent before native scroll dispatch, including the first resumed service. */
    public static void prepareService(LevelManager level, boolean active) {
        if (level != null && level.parallaxManager != null) level.parallaxManager.motionCaptureEnabled(active);
    }
    public static void observeService(LevelManager level, SpriteManager sprites, boolean active) {
        prepareService(level, active);
        if (level != null) level.spritePresentationRenderer().observeMotionService(sprites, active);
    }
    /**
     * Per-host picture selection for fractional Game Speed. The interactive pump brackets native
     * ticks with this observer. A pacing-owned zero-tick service can finish without observing,
     * leaving the native pair intact. Canonical stepping never enters this scope.
     */
    public static final class Paced {
        private boolean requested;
        private boolean completed;
        private LevelManager level;
        private Object boundary;
        private int speed;
        private int remainder;

        public void beginService(boolean enabled) {
            requested = enabled;
            completed = false;
        }

        public boolean prepare(LevelManager next, Object nextBoundary, int percent) {
            if (!requested || percent % 100 == 0 || !next.spritePresentationRenderer().supportsMotion()) {
                return false;
            }
            if (level != next || speed != percent || !nextBoundary.equals(boundary)) {
                if (level != next) observeService(level, null, false);
                level = next;
                boundary = nextBoundary;
                speed = percent;
                // The first sample must not pair with history from ordinary display interpolation.
                observeService(level, null, false);
            }
            prepareService(level, true);
            return true;
        }

        public void observeTick(SpriteManager sprites) {
            observeService(level, sprites, true);
        }

        public void complete(int remainder) {
            this.remainder = remainder;
            completed = true;
        }

        /** Ends admission even if the host did not hand off to the gameplay pump. */
        public boolean endService() {
            requested = false;
            if (!completed) reset();
            return completed;
        }

        public void reset() {
            requested = false;
            observeService(level, null, false);
            level = null;
            boundary = null;
            completed = false;
        }

        public PictureSelection picture(double hostPhase) {
            if (!completed) return null;
            // A display picture that reaches the endpoint waits there for the next native tick.
            return PictureSelection.between((remainder + speed * hostPhase) / 100.0);
        }
    }

    /** The callback includes the scene flush. Every installed projection ends with this picture. */
    public static void present(LevelManager level, PictureSelection selection, Runnable draw) {
        Objects.requireNonNull(selection); Objects.requireNonNull(draw);
        if (level == null) { draw.run(); return; }
        var renderer = level.spritePresentationRenderer();
        if (renderer.motionScope) throw new IllegalStateException("Nested level motion picture");
        renderer.motionScope = true;
        renderer.motionOutcome = LevelRenderer.MotionOutcome.NOT_DRAWN;
        renderer.motionRequestedBlend = selection instanceof PictureSelection.Between;
        if (selection instanceof PictureSelection.Latest) renderer.motionHistory.presentedLatest();
        renderer.motionOffer = renderer.motionHistory.offer(selection);
        try { draw.run(); }
        finally {
            renderer.motionOffer = null;
            renderer.motionScope = false;
            renderer.clearMotionDraw();
            if (level.graphicsManager != null) SpriteMotionInternalAccess.clearProjection(level.graphicsManager);
        }
    }
    /** One diagnostic line for the performance overlay; never a rendering input. */
    public static String diagnostics(LevelManager level) {
        if (level == null) return "Level blend: no level";
        var renderer = level.spritePresentationRenderer();
        return "Level blend: " + renderer.motionOutcome + " (blended level pictures " + renderer.motionBlendedPictures + ")";
    }
    /** Short performance-panel form of {@link #diagnostics}. */
    public static String panelOutcome(LevelManager level) {
        return level == null ? "lvl -" : "lvl " + level.spritePresentationRenderer().motionOutcome;
    }
    public static void cut(LevelManager level, MotionCut cut) {
        Objects.requireNonNull(cut);
        if (level != null) {
            var renderer = level.spritePresentationRenderer();
            if (renderer != null && renderer.motionPackets.active) renderer.motionCuts.put(cut, ++renderer.motionCutOrdinal);
        }
    }
}
