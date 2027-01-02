package com.openggf.level;

import com.openggf.camera.CameraPresentationAccess;
import com.openggf.graphics.ArenaMaskState;
import com.openggf.camera.NativeViewportFraming;

/** Selects presentation bounds without changing native camera/player constraints. */
final class LevelBoundsMaskGeometry {
    private LevelBoundsMaskGeometry() { }

    record Bounds(int minX, int maxX, int roomMinX, boolean walkOff) {
        Bounds(int minX, int maxX, int roomMinX) { this(minX, maxX, roomMinX, false); }
        Bounds(int minX, int maxX) { this(minX, maxX, minX); }

        // Opening the approach alone leaves the right fade running. Once the
        // native room itself fills the view, the released edge clears at once.
        boolean keepRightFade(int width) {
            return minX < roomMinX
                    && (long) maxX - roomMinX + ArenaMaskState.NATIVE_WIDTH < width;
        }

        /** Covers any viewport without overflowing the mask's edge arithmetic. */
        static final Bounds UNMASKED = new Bounds(Integer.MIN_VALUE / 4, Integer.MAX_VALUE / 4);
    }

    static Bounds select(LevelManager level, int currentMaxX, boolean canWalkOff) {
        // A wrapping strip covers the viewport even when the camera is one
        // step from wrapping. Its endpoint is not a physical arena wall.
        if (LevelFrameRuntimeAccess.onRunwayStrip(level)) return Bounds.UNMASKED;
        // An exit bank can already be visible while the native escape
        // still limits the camera. The bank already covers the extra width.
        if (level.runway != null && level.runway.extendingExit()) {
            return new Bounds(NativeViewportFraming.pictureMinX(level.camera), Bounds.UNMASKED.maxX());
        }
        var features = level.getZoneFeatureProvider();
        if (features instanceof com.openggf.game.internal.NativeArenaCameraFraming framing) {
            var origin = framing.presentationNativeHorizontalOrigin();
            if (origin.isPresent()) return new Bounds(origin.getAsInt(), origin.getAsInt());
            if (framing.ownsWidescreenMargins()) return Bounds.UNMASKED;
            // An auto-scroll lock is the camera itself, not an arena: masking it drew a
            // world-anchored fade trailing 4px/frame into the native window, and each loop
            // wrap (a camera jump wider than the picture) restarted it as full margins.
            if (framing.nativeBoundsFollowAutoScroll()) return Bounds.UNMASKED;
        }
        // The camera locks behind the runner on approach, before the sign spins.
        // A hosted start beyond the sign opens the corridor without passing it,
        // so it keeps the scene's own left wall.
        if (features instanceof LevelSpritePresentation.SignpostContinuation scene
                && scene.continuesPastSign() && level.level != null
                && CameraPresentationAccess.width(level.camera) > ArenaMaskState.NATIVE_WIDTH) {
            if (level.camera.getMaxX() == level.level.getMaxX()
                    || level.boundaryGameState().isActCompletionSignalActive()) {
                if (com.openggf.game.session.GameplayRunRouting.usesPublishedRunRules())
                    return new Bounds(level.level.getMinX(), currentMaxX, level.camera.getMinX());
                // Let the native window hide the runners until the corridor starts to open.
                // Uncover their extra walk-off space as the original right limit advances.
                int opened = level.camera.getMaxX() - level.level.getMaxX();
                int limit = Math.min(scene.corridorMaxX(), level.camera.getMaxX() + Math.min(64, opened));
                return new Bounds(level.level.getMinX(), limit, level.camera.getMinX(), true);
            }
            return new Bounds(level.camera.getMinX(), currentMaxX);
        }
        // A signpost closes the camera behind a runner. A capsule can raise the same
        // completion signal in a boss arena, so recognise the actual sign on approach.
        if (canWalkOff && level.level != null && level.objectManager != null
                && CameraPresentationAccess.width(level.camera) > ArenaMaskState.NATIVE_WIDTH
                && level.camera.getX() + CameraPresentationAccess.width(level.camera) >= level.camera.getMaxX()
                && level.camera.getMinX() <= level.camera.getMaxX()) {
            for (var object : level.objectManager.getActiveObjects()) {
                if (object instanceof LevelSpritePresentation.WalkOffSignpost sign && !sign.isDestroyed()
                        && sign.getX() >= level.camera.getMaxX()
                        && sign.getX() < level.camera.getMaxX() + ArenaMaskState.NATIVE_WIDTH
                        && sign.endsInWalkOff()) {
                    return walkOffBounds(level.level, currentMaxX, sign.groundY());
                }
            }
        }
        // The ROM shared boss gate (loc_85D06/loc_85D28) first ratchets a
        // temporary boundary with the camera. loc_85D36 installs the final arena
        // only when reached. In widescreen those intermediate boundaries are
        // visible: mask the current playable interval, even if Sonic has already
        // entered the destination. Masking _unkFAB4/6 early concealed space he
        // could still return to and created competing current/destination fades.
        // Keep inverted domains intact for the renderer's no-op rule.
        return new Bounds(NativeViewportFraming.pictureMinX(level.camera), currentMaxX);
    }

    private static Bounds walkOffBounds(Level level, int currentMaxX, int groundY) {
        // Keep the ordinary playable strip. Beyond it, follow the ground at the sign
        // only to the first empty layout block. Emerald Hill has zero-filled padding
        // before the end of its map, while Palmtree Panic ends at the map edge.
        int size = level.getBlockPixelSize();
        int row = groundY / size;
        int end = currentMaxX + ArenaMaskState.NATIVE_WIDTH;
        int width = level.getLayerWidthBlocks(0);
        if (row >= 0 && row < level.getLayerHeightBlocks(0)) {
            for (int column = end / size; column < width; column++) {
                if (level.getMap().getValue(0, column, row) == 0) break;
                end = (column + 1) * size;
            }
        }
        return new Bounds(level.getMinX(), end - ArenaMaskState.NATIVE_WIDTH, level.getMinX(), true);
    }
}
