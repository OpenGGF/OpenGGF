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

    /** Heroes mode: joins the leader's Super form under the game's own form rules. */
    public static boolean startTeamTransformation(SuperStateController controller) {
        return controller != null && controller.startTeamTransformation();
    }

    /** Heroes mode: the team leaves its Super form together. */
    public static void revertWithTeam(SuperStateController controller) {
        if (controller != null) controller.revertWithTeam();
    }

    /**
     * Heroes mode: a body whose transformation starts {@code delegate}'s form instead (the session
     * main's), or {@code null} for its own.
     */
    public static void setTeamFormDelegate(SuperStateController controller, SuperStateController delegate) {
        if (controller != null) controller.setTeamFormDelegate(delegate);
    }

    /** Heroes mode: only the team's drain owner drains the shared rings. */
    public static void setTeamDrainSuppressed(SuperStateController controller, boolean suppressed) {
        if (controller != null) controller.setTeamDrainSuppressed(suppressed);
    }
}
