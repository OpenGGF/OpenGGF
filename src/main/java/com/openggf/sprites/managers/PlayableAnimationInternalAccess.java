package com.openggf.sprites.managers;

import com.openggf.sprites.render.PlayerResidentBanks.Pose;

/** Engine-only animation operations outside the creator-facing animation API. */
public final class PlayableAnimationInternalAccess {
    private PlayableAnimationInternalAccess() { }

    /** Private animation continuity, including transient dispatch state for exception rollback. */
    public record PresentationState(int lastAnimationId, int lastGroundMovementAnimId,
            int groundMovementAnimSpeedSnapshot, boolean groundMovementAnimationSuppressed,
            boolean nextUpdateSuppressed, boolean animationUpdateSuppressedThisFrame,
            boolean bootstrapDynamicArtPrime, boolean mappingPublishedThisUpdate,
            int levelFrameCounterThisTick) { }

    public static PresentationState captureGhostPresentation(PlayableSpriteAnimation animation) {
        return animation.capturePresentationState();
    }

    public static void restoreGhostPresentation(PlayableSpriteAnimation animation, PresentationState state) {
        animation.restorePresentationState(state);
    }

    /** Queue an alternate pose through the regular art owner while movement is suspended. */
    public static void observePresentationPose(PlayableSpriteAnimation animation, Pose pose) {
        var owner = animation.dynamicArtDecisionOwner();
        if (owner != null) owner.observe(pose);
    }

    public static Runnable prepareInitialNativeDplc(PlayableSpriteAnimation animation, Runnable playerPass) {
        return animation.prepareInitialNativeDplc(playerPass);
    }
}
