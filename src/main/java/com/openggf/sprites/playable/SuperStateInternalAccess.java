package com.openggf.sprites.playable;

import com.openggf.game.internal.NativeSuperStateBeforeAnimation;
import com.openggf.game.internal.OrdinarySuperControl;
import com.openggf.level.Palette;

/** Trusted engine bridge for split native control and global palette owners. */
public final class SuperStateInternalAccess {
    private SuperStateInternalAccess() { }

    public static OrdinarySuperControl advanceOrdinaryControlBeforeAnimation(SuperStateController controller) {
        return controller != null ? controller.advanceOrdinaryControlBeforeAnimation() : null;
    }

    public static void updateStatusAfterOrdinaryControl(SuperStateController controller) {
        controller.updateStatusAfterMovement(true);
    }

    public static void toggleDebugForm(AbstractPlayableSprite playable) {
        if (playable.isCpuControlled() || CutsceneControl.active(playable)) return;
        var form = playable.getSuperStateController();
        if (form == null) return;
        if (form.isSuper()) form.debugDeactivate();
        else form.debugActivate();
    }

    /** Advance only the body's colours while its movement, status and ring drain are held. */
    public static void advanceHeldPalette(SuperStateController controller) {
        if (controller instanceof NativeSuperStateBeforeAnimation nativeOwner) {
            nativeOwner.updateNativeGlobalPaletteAfterObjects();
            return;
        }
        if (controller.getState() == SuperState.TRANSFORMING) {
            if (controller instanceof OrdinarySuperControl ordinary) {
                // The last fade step already wrote this frame's colours.
                if (ordinary.advanceTransformationPalette()) controller.finishNativeTransformationAfterPalette();
                return;
            }
            if (controller.updateTransformationAnimation()) controller.finishNativeTransformationAfterPalette();
        }
        if (controller.isSuper()) controller.updateSuperPalette();
        controller.updatePostRevertEffects();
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

    public static boolean hasTeamForm(SuperStateController controller) {
        return controller != null && controller.hasTeamForm();
    }

    /** Heroes mode: joins the team's Super form under the body's own form rules. */
    public static boolean startTeamTransformation(SuperStateController controller) {
        return controller != null && controller.startTeamTransformation();
    }

    /** Heroes mode: the team leaves its Super form together. */
    public static void revertWithTeam(SuperStateController controller) {
        if (controller != null) controller.revertWithTeam();
    }

    /** Heroes mode: whether ring drain is currently suppressed on this controller. */
    public static boolean isTeamDrainSuppressed(SuperStateController controller) {
        return controller != null && controller.isTeamDrainSuppressed();
    }

    /** Heroes mode: reads a controller's ring-drain frame countdown. */
    public static int getTeamRingDrainCounter(SuperStateController controller) {
        return controller != null ? controller.getTeamRingDrainCounter() : 0;
    }

    /** Heroes mode: synchronizes a controller's ring-drain frame countdown to the team's active cadence. */
    public static void setTeamRingDrainCounter(SuperStateController controller, int counter) {
        if (controller != null) controller.setTeamRingDrainCounter(counter);
    }

    /**
     * Heroes mode: marks a body as a member of a switchable team, whose form rules apply wherever
     * it stands in the team (Tails's Super form does not require Player 1's slot).
     */
    public static void setTeamFormMember(SuperStateController controller, boolean member) {
        if (controller != null) controller.setTeamFormMember(member);
    }

    /** Whether {@link #setTeamFormMember} marked this controller's body as a team member. */
    public static boolean isTeamFormMember(SuperStateController controller) {
        return controller != null && controller.isTeamFormMember();
    }

    /**
     * Binds the palette context a sidekick body renders through, so its Super palette cycle
     * writes that context rather than the main character's line 0. {@code null} shares line 0.
     */
    public static void bindOwnPaletteContext(SuperStateController controller, com.openggf.graphics.RenderContext context) {
        if (controller != null) controller.bindOwnPaletteContext(context);
    }

    /** The stage supplies both the live row to cycle and its original colours on reversion. */
    public record TeamWater(Palette current, Palette normal) {
        public void restore(int index) {
            current.mergeColorsFrom(normal, index, index);
        }
    }

    public static void bindTeamWater(SuperStateController controller, Palette row) {
        if (controller == null || controller.teamWater != null && controller.teamWater.current() == row) return;
        controller.teamWater = row == null ? null : new TeamWater(row, row.deepCopy());
    }

    public static TeamWater teamWater(SuperStateController controller) {
        return controller.teamWater;
    }

    /** Whether the body writes its own palette context rather than the level's palette line. */
    public static boolean hasOwnPaletteContext(SuperStateController controller) {
        return controller != null && controller.hasOwnPaletteContext();
    }

    /** Heroes mode: only the team's drain owner drains the shared rings. */
    public static void setTeamDrainSuppressed(SuperStateController controller, boolean suppressed) {
        if (controller != null) controller.setTeamDrainSuppressed(suppressed);
    }
}
