package com.openggf.level;

import com.openggf.camera.NativeViewportFraming;

/** Selects presentation bounds without changing native camera/player constraints. */
final class LevelBoundsMaskGeometry {
    private LevelBoundsMaskGeometry() { }

    record Bounds(int minX, int maxX) {
        /** Covers any viewport without overflowing the mask's edge arithmetic. */
        static final Bounds UNMASKED = new Bounds(Integer.MIN_VALUE / 4, Integer.MAX_VALUE / 4);
    }

    static Bounds select(LevelManager level, int currentMaxX) {
        // A wrapping strip covers the viewport even when the camera is one
        // step from wrapping. Its endpoint is not a physical arena wall.
        if (LevelFrameRuntimeAccess.onRunwayStrip(level)) return Bounds.UNMASKED;
        // An exit bank can already be visible while the native escape
        // still limits the camera. The bank already covers the extra width.
        if (level.runway != null && level.runway.extendingExit()) {
            return new Bounds(NativeViewportFraming.pictureMinX(level.camera), Bounds.UNMASKED.maxX());
        }
        if (level.getZoneFeatureProvider() instanceof
                com.openggf.game.internal.NativeArenaCameraFraming framing) {
            var origin = framing.presentationNativeHorizontalOrigin();
            if (origin.isPresent()) return new Bounds(origin.getAsInt(), origin.getAsInt());
            if (framing.ownsWidescreenMargins()) return Bounds.UNMASKED;
            // An auto-scroll lock is the camera itself, not an arena: masking it drew a
            // world-anchored fade trailing 4px/frame into the native window, and each loop
            // wrap (a camera jump wider than the picture) restarted it as full margins.
            if (framing.nativeBoundsFollowAutoScroll()) return Bounds.UNMASKED;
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
}
