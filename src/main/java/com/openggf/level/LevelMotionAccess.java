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
        /** False during recordings and captures that will not draw a module blend. */
        private boolean modulePhaseAllowed;
        /** True while the open pair belongs to a module remainder, not a Game Speed percent. */
        private boolean modulePhase;
        private LevelManager level;
        private Object boundary;
        private int speed;
        private int remainder;

        public void beginService(boolean enabled) {
            beginService(enabled, enabled);
        }

        /**
         * {@code savedInterpolation} admits fractional Game Speed.
         * {@code modulePhaseAllowed} admits a module remainder. Recordings and
         * captures that will draw the exact picture pass false for the second.
         */
        public void beginService(boolean savedInterpolation, boolean modulePhaseAllowed) {
            requested = savedInterpolation;
            this.modulePhaseAllowed = modulePhaseAllowed;
            completed = false;
        }

        public boolean prepare(LevelManager next, Object nextBoundary, int percent) {
            if (!requested || percent % 100 == 0 || !next.spritePresentationRenderer().supportsMotion()) {
                return false;
            }
            if (level != next || modulePhase || speed != percent || !nextBoundary.equals(boundary)) {
                if (level != next) observeService(level, null, false);
                level = next;
                boundary = nextBoundary;
                speed = percent;
                modulePhase = false;
                // The first sample must not pair with history from ordinary display interpolation.
                observeService(level, null, false);
            }
            prepareService(level, true);
            return true;
        }

        /**
         * A module's own fractional step budget. The phase is the remainder passed to
         * {@link #complete(int)}, not a Game Speed percent, so a changing pace does not
         * drop the pair and a bad rate cannot reach {@link #picture(double)}.
         */
        public boolean prepareModulePhase(LevelManager next, Object nextBoundary) {
            if (!modulePhaseAllowed) return false;
            var renderer = next == null ? null : next.spritePresentationRenderer();
            if (renderer == null || !renderer.supportsMotion()) return false;
            if (level != next || !modulePhase || !nextBoundary.equals(boundary)) {
                if (level != next) observeService(level, null, false);
                level = next;
                boundary = nextBoundary;
                speed = 0;
                modulePhase = true;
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
            modulePhaseAllowed = false;
            if (!completed) reset();
            return completed;
        }

        public void reset() {
            requested = false;
            modulePhaseAllowed = false;
            modulePhase = false;
            observeService(level, null, false);
            level = null;
            boundary = null;
            completed = false;
        }

        public PictureSelection picture(double hostPhase) {
            return completed ? phase(hostPhase) : null;
        }

        /** Fractional Game Speed. Empty while the open pair is a module remainder. */
        public PictureSelection gameSpeedPicture(double hostPhase) {
            return completed && !modulePhase ? phase(hostPhase) : null;
        }

        /** A module remainder. Empty while the open pair is Game Speed. */
        public PictureSelection modulePicture() {
            return completed && modulePhase ? phase(0) : null;
        }

        private PictureSelection phase(double hostPhase) {
            // A display picture that reaches the endpoint waits there for the next native tick.
            // A non-finite slope is an exact tick: module phases keep a zero slope, and Game
            // Speed only reaches here with a percent the pump already accepted.
            double slope = speed * hostPhase;
            if (!Double.isFinite(slope)) return PictureSelection.LATEST;
            double alpha = (remainder + slope) / 100.0;
            if (!Double.isFinite(alpha) || alpha < 0) return PictureSelection.LATEST;
            return PictureSelection.between(alpha);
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
