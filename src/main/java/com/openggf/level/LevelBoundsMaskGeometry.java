package com.openggf.level;

import com.openggf.camera.CameraPresentationAccess;
import com.openggf.graphics.ArenaMaskState;

/** Selects presentation bounds without changing native camera/player constraints. */
final class LevelBoundsMaskGeometry {
    private LevelBoundsMaskGeometry() { }

    record Bounds(int minX, int maxX, int roomMinX) {
        Bounds(int minX, int maxX) { this(minX, maxX, minX); }

        // Revealing the ground behind the runner must not cut short the other
        // edge's fade while the camera still overhangs a narrow moving room.
        boolean keepRightFade(int viewX, int width) {
            return minX < roomMinX && viewX < roomMinX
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
            return new Bounds(level.camera.getMinX(), Bounds.UNMASKED.maxX());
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
        // The sign locks the camera behind the runner. A continuing scene can
        // then advance both limits and unload the sign. Keep the approach visible
        // throughout, while the scene still owns the entire right boundary.
        if (features instanceof LevelSpritePresentation.SignpostContinuation scene
                && scene.continuesPastSign() && level.level != null
                && CameraPresentationAccess.width(level.camera) > ArenaMaskState.NATIVE_WIDTH) {
            int left = level.boundaryGameState().isActCompletionSignalActive()
                    ? level.level.getMinX() : level.camera.getMinX();
            return new Bounds(left, currentMaxX, level.camera.getMinX());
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
        return new Bounds(level.camera.getMinX(), currentMaxX);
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
        return new Bounds(level.getMinX(), end - ArenaMaskState.NATIVE_WIDTH);
    }
}
