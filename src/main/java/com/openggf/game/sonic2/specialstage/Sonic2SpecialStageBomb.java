package com.openggf.game.sonic2.specialstage;

/**
 * Special Stage bomb object (Obj61 in disassembly).
 *
 * Bomb animation (from Ani_obj61):
 * - 10 perspective sizes (animation indices 0-9)
 * - Each size is a single frame with delay $0B (12 frames)
 * - Animation $A: Explosion sequence when hit
 *
 * Bombs are collidable only when animIndex == 8 (closest perspective size
 * that triggers collision test in original game).
 */
public class Sonic2SpecialStageBomb extends Sonic2SpecialStageObject {

    /** Animation frame delay for idle bomb */
    private static final int ANIM_DELAY = 11;

    /** Explosion animation index */
    private static final int EXPLOSION_ANIM = 10;

    /** Explosion animation frames (3 frames: $A, $B, $C from Ani_obj61) */
    private static final int EXPLOSION_FRAME_COUNT = 3;

    /** Explosion animation frame delay (2 from byte_36502) */
    private static final int EXPLOSION_DELAY = 2;

    @Override
    public void initialize(int depth, int angle) {
        super.initialize(depth, angle);
    }

    @Override
    public void update(int currentTrackFrame, boolean trackFlipped, int speedFactor, boolean drawingIndex4) {
        if (state == State.REMOVED) {
            return;
        }

        // Handle explosion animation for hit bombs
        if (state == State.EXPLODING) {
            // loc_34F6A/loc_34F90 keep depth movement and test priority
            // before movement. byte_36502 ends in $FF (loop), not deletion.
            updateNativeEffectPriority();
            decrementDepth(drawingIndex4, speedFactor);
            if (depthFixed <= 0) {
                markForRemoval();
                return;
            }
            updateExplosionAnimation();
            return;
        }

        // Decrement depth (object approaches) - ROM uses fixed rate based on drawing index
        decrementDepth(drawingIndex4, speedFactor);

        // Check if object has passed the player
        if (depthFixed <= 0) {
            markForRemoval();
            return;
        }

        // loc_3539E (s2.asm:71303-71340), fixBugs=0: size changes do not
        // force a script read as they do in the fixed branch.
        if (--animTimer < 0) {
            animTimer = ANIM_DELAY;
            animFrame = calculateAnimIndex();
        }
    }

    /**
     * Updates the explosion animation when the bomb is hit.
     */
    private void updateExplosionAnimation() {
        if (!effectAnimationStarted) {
            effectAnimationStarted = true;
            animIndex = EXPLOSION_ANIM;
            animFrame = 0;
            animTimer = EXPLOSION_DELAY;
        } else if (--animTimer < 0) {
            animTimer = EXPLOSION_DELAY;
            animFrame = (animFrame + 1) % EXPLOSION_FRAME_COUNT;
        }
    }

    /**
     * Called when the bomb is hit by a player.
     * Triggers the explosion animation.
     * @return true when this call transitions an active bomb to exploding
     */
    public boolean explode() {
        if (state != State.ACTIVE) {
            return false;
        }

        // Routine 6 installs effect art on the next pass (loc_34F6A, s2.asm:70844-70852).
        state = State.EXPLODING;
        animTimer = 0;
        effectAnimationStarted = false;
        return true;
    }

    @Override
    public boolean isRing() {
        return false;
    }

    @Override
    public boolean isBomb() {
        return true;
    }

    @Override
    public boolean isEmerald() {
        return false;
    }

    /**
     * Gets the mapping frame index for the current animation state.
     * Used for rendering the correct sprite.
     *
     * @return The mapping frame index (0-12)
     */
    public int getMappingFrame() {
        if (isExploding()) {
            // Explosion animation - mapping frames 10-12
            return 10 + Math.min(animFrame, 2);
        }

        // Normal perspective - single frame per size
        return animFrame;
    }

    /**
     * Returns true if this bomb is showing the explosion animation.
     */
    public boolean isExploding() {
        return state == State.EXPLODING && effectAnimationStarted;
    }

    @Override
    Sonic2SpecialStageSnapshot.ObjectSnapshot captureRewindSnapshot() {
        return new Sonic2SpecialStageSnapshot.ObjectSnapshot(
                Sonic2SpecialStageSnapshot.SpecialStageObjectType.BOMB,
                captureBaseRewindSnapshot(),
                null,
                null,
                0,
                0,
                0,
                0,
                false,
                false);
    }

    void restoreRewindSnapshot(Sonic2SpecialStageSnapshot.ObjectSnapshot snapshot) {
        restoreBaseRewindSnapshot(snapshot.base());
    }
}
