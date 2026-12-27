package com.openggf.game.sonic2.specialstage;

/**
 * Special Stage ring object (Obj5B/Obj60 in disassembly).
 *
 * Ring animation (from Ani_obj5B_obj60):
 * - 10 perspective sizes (animation indices 0-9)
 * - Each size has a four-entry spin loop:
 *   size -> size+$0A -> size+$14 -> size+$0A
 * - Delay 5 holds each entry for six updates
 * - Animation $A: Sparkle sequence for collection
 *
 * Rings are collidable only when animIndex == 8 (closest perspective size
 * that triggers collision test in original game).
 */
public class Sonic2SpecialStageRing extends Sonic2SpecialStageObject {

    /** Animation frame delay for spin animation */
    private static final int ANIM_DELAY = 5;

    /** Animation frame delay for sparkle (original game uses 1) */
    private static final int SPARKLE_ANIM_DELAY = 1;

    /** Number of spin frames per size */
    private static final int SPIN_FRAMES = 4;

    /** Sparkle animation index */
    private static final int SPARKLE_ANIM = 10;

    /** Sparkle animation frames (original has 3: $1E, $1F, $20) */
    private static final int SPARKLE_FRAME_COUNT = 3;

    /** Current spin frame within the size animation (0-3) */
    private int spinFrame;

    @Override
    public void initialize(int depth, int angle) {
        super.initialize(depth, angle);
        this.spinFrame = 0;
    }

    @Override
    public void update(int currentTrackFrame, boolean trackFlipped, int speedFactor, boolean drawingIndex4) {
        if (state == State.REMOVED) {
            return;
        }

        // Handle sparkle animation for collected rings
        if (state == State.COLLECTED) {
            // loc_35010 runs loc_34F90 before movement, then continues depth
            // movement until loc_3516C deletes the owner. The $FF in
            // byte_36324 loops the animation; it does not delete the ring.
            updateNativeEffectPriority();
            decrementDepth(drawingIndex4, speedFactor);
            if (depthFixed <= 0) {
                markForRemoval();
                return;
            }
            updateSparkleAnimation();
            return;
        }

        // Decrement depth (object approaches) - ROM uses fixed rate based on drawing index
        decrementDepth(drawingIndex4, speedFactor);

        // Check if object has passed the player
        if (depthFixed <= 0) {
            markForRemoval();
            return;
        }

        // loc_3539E (s2.asm:71303-71340), fixBugs=0: only the fixed branch
        // refreshes the picture when depth changes before the next script tick.
        if (animTimer > ANIM_DELAY) {
            animTimer = 0;
            spinFrame = (spinFrame + 1) % SPIN_FRAMES;
        }
        if (animTimer++ == 0) {
            animFrame = Sonic2SpecialStageSpriteData.getRingMappingFrame(calculateAnimIndex(), spinFrame);
        }
    }

    /**
     * Updates the sparkle animation when the ring is collected.
     * Uses faster frame delay (1) compared to spin animation (5).
     */
    private void updateSparkleAnimation() {
        if (!effectAnimationStarted) {
            effectAnimationStarted = true;
            animIndex = SPARKLE_ANIM;
            animFrame = 0;
            animTimer = SPARKLE_ANIM_DELAY;
        } else if (--animTimer < 0) {
            animTimer = SPARKLE_ANIM_DELAY;
            animFrame = (animFrame + 1) % SPARKLE_FRAME_COUNT;
        }
    }

    /**
     * Called when the ring is collected by a player.
     * @return true when this call transitions an active ring to collected
     */
    public boolean collect() {
        if (state != State.ACTIVE) {
            return false;
        }

        // Routine 6 installs effect art on the next pass (loc_35010, s2.asm:70906-70914).
        state = State.COLLECTED;
        effectAnimationStarted = false;
        return true;
    }

    @Override
    public boolean isRing() {
        return true;
    }

    @Override
    public boolean isBomb() {
        return false;
    }

    @Override
    public boolean isEmerald() {
        return false;
    }

    /**
     * Gets the mapping frame index for the current animation state.
     * Used for rendering the correct sprite.
     *
     * @return The mapping frame index (0-32)
     */
    public int getMappingFrame() {
        if (isSparkle()) {
            // Sparkle animation - mapping frames 30-32
            return 30 + Math.min(animFrame, 2);
        }

        // Keep the picture latched at the last script read.
        return animFrame;
    }

    /**
     * Gets the current spin frame (0-3).
     */
    public int getSpinFrame() {
        return spinFrame;
    }

    /**
     * Returns true if this ring is showing the sparkle animation.
     */
    public boolean isSparkle() {
        return state == State.COLLECTED && effectAnimationStarted;
    }

    @Override
    Sonic2SpecialStageSnapshot.ObjectSnapshot captureRewindSnapshot() {
        return new Sonic2SpecialStageSnapshot.ObjectSnapshot(
                Sonic2SpecialStageSnapshot.SpecialStageObjectType.RING,
                captureBaseRewindSnapshot(),
                spinFrame,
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
        spinFrame = snapshot.ringSpinFrame() != null ? snapshot.ringSpinFrame() : 0;
    }
}
