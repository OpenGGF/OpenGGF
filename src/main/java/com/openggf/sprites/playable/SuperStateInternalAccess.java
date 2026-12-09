package com.openggf.sprites.playable;

import com.openggf.game.internal.OrdinarySuperControl;

/** Trusted engine bridge for split native control and global palette owners. */
public final class SuperStateInternalAccess {
    private SuperStateInternalAccess() { }

    public static OrdinarySuperControl advanceOrdinaryControlBeforeAnimation(SuperStateController controller) {
        return controller != null ? controller.advanceOrdinaryControlBeforeAnimation() : null;
    }

    public static void updateStatusAfterOrdinaryControl(SuperStateController controller) {
        controller.updateStatusAfterMovement(true);
    }

    public static void publishTransformationLockBeforeAnimation(SuperStateController controller) {
        if (controller != null) {
            controller.publishTransformationLockBeforeAnimation();
        }
    }

    public static void updateNativeControlFrame(SuperStateController controller) {
        controller.updateNativeControlFrame();
    }

    public static void finishNativeTransformationAfterPalette(SuperStateController controller) {
        controller.finishNativeTransformationAfterPalette();
    }
}
