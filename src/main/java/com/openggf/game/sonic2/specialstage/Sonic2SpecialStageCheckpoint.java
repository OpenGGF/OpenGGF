package com.openggf.game.sonic2.specialstage;

import com.openggf.physics.TrigLookupTable;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.IntSupplier;
import java.util.logging.Logger;

import static com.openggf.game.sonic2.specialstage.Sonic2SpecialStageSlotPool.Kind.*;

/**
 * Manages checkpoint state and messages in Sonic 2 Special Stage.
 *
 * When the player reaches a checkpoint (marker 0xFE in object data):
 * 1. Rainbow ring animation plays at the top of the track
 * 2. Ring count is compared to the requirement for this checkpoint
 * 3. Winged hand + "COOL!" message displays if rings >= requirement
 * 4. "NOT ENOUGH RINGS..." displays if rings < requirement, stage fails
 *
 * The final gate uses Obj59 ($FD). It shares Obj5A's failure text but owns
 * its own exit timer (loc_36160, s2.asm:72576-72580).
 */
public class Sonic2SpecialStageCheckpoint {
    private static final Logger LOGGER = Logger.getLogger(Sonic2SpecialStageCheckpoint.class.getName());

    /**
     * Checkpoint result after ring check.
     */
    public enum Result {
        /** Player has enough rings - continue */
        PASSED,
        /** Player doesn't have enough rings - stage fails */
        FAILED,
        /** Final checkpoint passed - stage complete, award emerald */
        STAGE_COMPLETE
    }

    /**
     * Message display state phases.
     */
    public enum MessagePhase {
        /** No message displaying */
        NONE,
        /** Rainbow ring animation playing at top of track */
        RAINBOW_RINGS,
        /** Main message displaying (COOL! or NOT ENOUGH RINGS...) */
        MESSAGE_DISPLAY,
        /** Message flying off screen */
        MESSAGE_FLYOUT,
        /** Fade out music (for failed) */
        FADE_OUT,
        /** Complete - ready for next state */
        COMPLETE
    }

    /**
     * Callback when the checkpoint result is resolved (after rainbow completes).
     */
    public interface CheckpointResolvedCallback {
        void onCheckpointResolved(Result result, int checkpointNumber,
                                  int ringRequirement, int ringsCollected, boolean isFinalCheckpoint);
    }

    /**
     * Represents a single letter/character in the message.
     * Each letter has its own position and can fly off independently.
     */
    public static class MessageLetter {
        public int x;
        public int y;
        public int tileOffset;
        public int flyoutAngle;
        public int flyoutSpeed;
        public boolean visible;
        private Sonic2SpecialStageSlotPool.Handle nativeHandle;
        private int nativeTimer = 0x46;
        private int nativeRoutine = 4;

        public Sonic2SpecialStageSlotPool.Handle getNativeHandle() { return nativeHandle; }

        public MessageLetter(int x, int y, int tileOffset) {
            this.x = x;
            this.y = y;
            this.tileOffset = tileOffset;
            this.flyoutAngle = 0;
            this.flyoutSpeed = 8;
            this.visible = true;
        }
    }

    /**
     * Represents a single rainbow ring in the checkpoint animation.
     */
    public static class RainbowRing {
        private final int baseIndex;
        private int frameIndex;
        private int positionOffset;
        private int mappingFrame;
        private int x;
        private int y;
        private boolean active;
        private Sonic2SpecialStageSlotPool.Handle nativeHandle;

        public Sonic2SpecialStageSlotPool.Handle getNativeHandle() { return nativeHandle; }

        private RainbowRing(int baseIndex) {
            this.baseIndex = baseIndex;
            this.frameIndex = 0;
            this.positionOffset = 0;
            this.mappingFrame = -1;
            this.active = true;
        }

        public int getMappingFrame() {
            return mappingFrame;
        }

        public int getX() {
            return x;
        }

        public int getY() {
            return y;
        }

        public boolean isVisible() {
            return active && mappingFrame >= 0;
        }
    }

    // Timing constants (from disassembly)
    // Original uses objoff_2A = $46 (70 decimal) for most timers
    private static final int MESSAGE_DISPLAY_FRAMES = 120; // Message visible (longer for readability)
    private static final int FADE_OUT_FRAMES = 48;       // $30 = 48 frames for music fade (from Obj5A_RingCheckTrigger)
    // Obj5A_CreateCheckpointWingedHand starts both independent peer objects at
    // y_pos = $48; only the frame-$15 hand object changes y_pos in
    // Obj5A_Handshake. The target is also $1C in the ROM's VS path.
    private static final int CHECKPOINT_HANDSHAKE_Y = 0x48;

    // Checkpoint rainbow animation data (Obj5A_Rainbow_Frames / Obj5A_Rainbow_Positions)
    private static final int[] RAINBOW_FRAMES = {
        0, 1, 1, 1, 2, 4, 6, 8, 9, -1
    };
    private static final int[] RAINBOW_POSITIONS = {
        0xF6, 0xF6, 0x70, 0x5E, 0x76, 0x58, 0x7E, 0x56, 0x88, 0x58, 0x8E, 0x5E, 0xF6, 0xF6,
        0xF6, 0xF6, 0x6D, 0x5A, 0x74, 0x54, 0x7E, 0x50, 0x8A, 0x54, 0x92, 0x5A, 0xF6, 0xF6,
        0xF6, 0xF6, 0x6A, 0x58, 0x72, 0x50, 0x7E, 0x4C, 0x8C, 0x50, 0x94, 0x58, 0xF6, 0xF6,
        0xF6, 0xF6, 0x68, 0x56, 0x70, 0x4C, 0x7E, 0x48, 0x8E, 0x4C, 0x96, 0x56, 0xF6, 0xF6,
        0x62, 0x5E, 0x66, 0x50, 0x70, 0x46, 0x7E, 0x42, 0x8E, 0x46, 0x98, 0x50, 0x9C, 0x5E,
        0x5C, 0x5A, 0x62, 0x4A, 0x70, 0x3E, 0x7E, 0x38, 0x8E, 0x3E, 0x9C, 0x4A, 0xA2, 0x5A,
        0x54, 0x54, 0x5A, 0x3E, 0x6A, 0x30, 0x7E, 0x2A, 0x94, 0x30, 0xA4, 0x3E, 0xAA, 0x54,
        0x42, 0x4A, 0x4C, 0x28, 0x62, 0x12, 0x7E, 0x0A, 0x9C, 0x12, 0xB2, 0x28, 0xBC, 0x4A,
        0x16, 0x26, 0x28, 0xFC, 0xEC, 0xEC, 0xEC, 0xEC, 0xEC, 0xEC, 0xD6, 0xFC, 0xE8, 0x26
    };
    private static final int RAINBOW_RING_COUNT = 7;
    private static final int RAINBOW_POSITION_STRIDE = 0x0E;
    private static final int RAINBOW_COMPLETE_TRIGGER_X = 0xE8;

    // State
    private MessagePhase phase = MessagePhase.NONE;
    private int phaseTimer = 0;
    private Result lastResult = Result.PASSED;
    private int currentCheckpoint = 0;
    private int ringRequirement = 0;
    private int ringsCollected = 0;

    // Message content
    private final List<MessageLetter> messageLetters = new ArrayList<>();
    private boolean showCheckpointHand = false;
    private int handX = 128;
    private int handY = CHECKPOINT_HANDSHAKE_Y;
    private int handTargetY = CHECKPOINT_HANDSHAKE_Y;
    private boolean handThumbsUp = true;
    private boolean handMovingDown = false;

    // Checkpoint rainbow rings
    private final List<RainbowRing> rainbowRings = new ArrayList<>();

    // Pending checkpoint info (resolved after rainbow completes)
    private int pendingRingRequirement = 0;
    private int pendingRingsCollected = 0;
    private boolean pendingFinalCheckpoint = false;

    // Callbacks
    private CheckpointResolvedCallback onCheckpointResolved;
    private boolean rainbowOnly = false;

    // Music fade callback
    private Runnable onMusicFadeRequested;

    // Live combined ring count, read at the moment the result is resolved.
    private IntSupplier liveRingCount;
    private Sonic2SpecialStageSlotPool nativeSlotPool;
    private Sonic2SpecialStageSlotPool.Handle nativeMarker;
    private Sonic2SpecialStageSlotPool.Handle nativeWings;
    private Sonic2SpecialStageSlotPool.Handle nativeHand;
    private int nativeWingsTimer;
    private int nativeHandTimer;
    private int nativeHandRoutine;
    private Consumer<Sonic2SpecialStageSlotPool.Handle> onNativeRingRequirementMessage;
    private Consumer<Boolean> onNativeMessageVisibility;
    private boolean nativeHandCompleted;

    /**
     * Supplies the combined ring count ({@code Ring_count + Ring_count_2P}) as it
     * stands when the checkpoint result is resolved. The ROM reads those words at
     * {@code loc_35978} (s2.asm:71958-71968), i.e. after the checkpoint rainbow has
     * finished and the object deletes itself — not when the checkpoint marker was
     * passed — so rings collected while the rainbow plays still count.
     */
    public void setLiveRingCount(IntSupplier liveRingCount) {
        this.liveRingCount = liveRingCount;
    }

    public void attachNativeSlotPool(Sonic2SpecialStageSlotPool pool) {
        nativeSlotPool = pool;
    }

    public void setOnNativeRingRequirementMessage(
            Consumer<Sonic2SpecialStageSlotPool.Handle> callback) {
        onNativeRingRequirementMessage = callback;
    }

    public void setOnNativeMessageVisibility(Consumer<Boolean> callback) {
        onNativeMessageVisibility = callback;
    }

    /** Keeps the streamed marker occupied while Obj5A_Init waits for straight track. */
    public boolean hasNativeSlotPool() { return nativeSlotPool != null; }

    public void queueNativeMarker(Sonic2SpecialStageSlotPool.Handle marker) {
        nativeMarker = marker;
    }

    public Sonic2SpecialStageSlotPool.Handle getNativeMarkerHandle() { return nativeMarker; }
    public Sonic2SpecialStageSlotPool.Handle getNativeWingsHandle() { return nativeWings; }
    public Sonic2SpecialStageSlotPool.Handle getNativeHandHandle() { return nativeHand; }

    /**
     * Sets a callback for when music fade is requested.
     */
    public void setOnMusicFadeRequested(Runnable callback) {
        this.onMusicFadeRequested = callback;
    }

    /**
     * Sets a callback for when a checkpoint result is resolved (after rainbow).
     */
    public void setOnCheckpointResolved(CheckpointResolvedCallback callback) {
        this.onCheckpointResolved = callback;
    }

    /**
     * Starts the checkpoint sequence (rainbow first, then ring check + message).
     *
     * @param checkpointNumber The checkpoint number (1-4)
     * @param ringRequirement Required rings for this checkpoint
     * @param ringsCollected Rings the player has collected
     * @param isFinalCheckpoint True if this is checkpoint 4 (final)
     */
    public void beginCheckpoint(int checkpointNumber, int ringRequirement,
                                int ringsCollected, boolean isFinalCheckpoint) {
        rainbowOnly = false;
        this.currentCheckpoint = checkpointNumber;
        this.pendingRingRequirement = ringRequirement;
        this.pendingRingsCollected = ringsCollected;
        this.pendingFinalCheckpoint = isFinalCheckpoint;

        // Start the checkpoint rainbow animation
        phase = MessagePhase.RAINBOW_RINGS;
        phaseTimer = 0;
        showCheckpointHand = false;
        messageLetters.clear();
        startRainbowRings();

        if (nativeSlotPool != null) {
            nativeSlotPool.release(nativeMarker);
            nativeMarker = null;
        }

        LOGGER.info("Checkpoint " + checkpointNumber + " triggered: " +
                   "required=" + ringRequirement + ", collected=" + ringsCollected);
    }

    /**
     * Starts a rainbow-only checkpoint animation (visual only).
     */
    public void beginRainbowOnly() {
        rainbowOnly = true;
        currentCheckpoint = 0;
        pendingRingRequirement = 0;
        pendingRingsCollected = 0;
        pendingFinalCheckpoint = false;
        ringRequirement = 0;
        ringsCollected = 0;
        lastResult = Result.PASSED;

        phase = MessagePhase.RAINBOW_RINGS;
        phaseTimer = 0;
        showCheckpointHand = false;
        messageLetters.clear();
        startRainbowRings();
    }

    /**
     * Creates the message letters for the current checkpoint result.
     */
    private void createCheckpointMessage(Result result) {
        messageLetters.clear();

        if (result == Result.FAILED) {
            // "NOT ENOUGH RINGS..." - multi-line
            // Line 1: "NOT ENOUGH" at y=$68
            createWordLetters("NOT", 0x5E, 0x68);
            createWordLetters("ENOUGH", 0x5E + 32, 0x68);
            // Line 2: "RINGS..." at y=$7E
            createWordLetters("RINGS", 0x5E, 0x7E);
            createWordLetters("...", 0x5E + 48, 0x7E);
        } else {
            // "COOL!" - single line centered at x=$74, y=$68
            createWordLetters("COOL!", 0x74, 0x68);
        }
    }

    /**
     * Creates MessageLetter objects for a word at the given position.
     */
    private void createWordLetters(String word, int startX, int y) {
        int x = startX;
        for (char c : word.toCharArray()) {
            int tileOffset = charToTileOffset(c);
            if (tileOffset >= 0) {
                messageLetters.add(new MessageLetter(x, y, tileOffset));
            }
            x += 8;  // Each letter is 8 pixels wide
        }
    }

    /**
     * Converts a character to its tile offset in SpecialMessages art.
     *
     * The charset mapping in s2.asm gives FRAME numbers, which then map to
     * actual tile offsets via obj5A.asm sprite mappings. This method returns
     * the actual tile offsets directly.
     *
     * Frame-to-tile mappings from obj5A.asm (same as used for intro messages):
     * - Frame 0 (G): tile 0x04
     * - Frame 1 (E): tile 0x02
     * - Frame 2 (T): tile 0x14
     * - Frame 3 (R): tile 0x10
     * - Frame 4 (I): tile 0x08
     * - Frame 5 (N): tile 0x0C
     * - Frame 6 (S): tile 0x12
     * - Frame 7 (C): tile 0x00
     * - Frame 8 (O): tile 0x6A
     * - Frame 9 (L): tile 0x0A
     * - Frame 10 (U): tile 0x16
     * - Frame 11 (H): tile 0x06
     * - Frame 17 (!): tile 0x18
     * - Frame 18 (.): tile 0x0E
     */
    private int charToTileOffset(char c) {
        return switch (Character.toUpperCase(c)) {
            case 'C' -> 0x00;  // Frame 7
            case 'E' -> 0x02;  // Frame 1
            case 'G' -> 0x04;  // Frame 0
            case 'H' -> 0x06;  // Frame 11
            case 'I' -> 0x08;  // Frame 4
            case 'L' -> 0x0A;  // Frame 9
            case 'N' -> 0x0C;  // Frame 5
            case 'O' -> 0x6A;  // Frame 8 - Note: outside main message art range
            case 'R' -> 0x10;  // Frame 3
            case 'S' -> 0x12;  // Frame 6
            case 'T' -> 0x14;  // Frame 2
            case 'U' -> 0x16;  // Frame 10
            case '!' -> 0x18;  // Frame 17
            case '.' -> 0x0E;  // Frame 18
            default -> -1;    // Unknown character
        };
    }

    /**
     * Updates the checkpoint animation state.
     *
     * @return true if the checkpoint sequence is complete
     */
    public boolean update(boolean drawingIndex4) {
        if (nativeSlotPool != null) {
            // The manager has already executed each live slot once. This group
            // boundary only reports completion; it must never tick them again.
            if (phase != MessagePhase.NONE && phase != MessagePhase.RAINBOW_RINGS
                    && phase != MessagePhase.COMPLETE) {
                phaseTimer++;
                boolean live = nativeSlotPool.isLive(nativeWings)
                        || nativeSlotPool.isLive(nativeHand)
                        || messageLetters.stream().anyMatch(letter -> nativeSlotPool.isLive(letter.nativeHandle));
                if (!live) {
                    phase = MessagePhase.COMPLETE;
                    showCheckpointHand = false;
                }
            }
            return phase == MessagePhase.COMPLETE && (nativeHandCompleted || rainbowOnly);
        }
        switch (phase) {
            case RAINBOW_RINGS:
                updateRainbowPhase(drawingIndex4);
                break;
            case MESSAGE_DISPLAY:
                phaseTimer++;
                updateMessageDisplayPhase();
                break;
            case MESSAGE_FLYOUT:
                phaseTimer++;
                updateMessageFlyoutPhase();
                break;
            case FADE_OUT:
                phaseTimer++;
                updateFadeOutPhase();
                break;
            case COMPLETE:
                return true;
            default:
                break;
        }

        // Update hand wave animation
        if (showCheckpointHand && phase != MessagePhase.RAINBOW_RINGS) {
            updateHandAnimation();
        }

        return phase == MessagePhase.COMPLETE;
    }

    private void updateRainbowPhase(boolean drawingIndex4) {
        // Rainbow animation: checkpoint rings fly across track top
        if (!updateRainbowRingsPhase(drawingIndex4)) {
            return;
        }

        if (rainbowOnly) {
            phase = MessagePhase.COMPLETE;
            showCheckpointHand = false;
            return;
        }

        resolveCheckpointResult();
        beginMessagePhase();
    }

    private void updateMessageDisplayPhase() {
        // Message displaying with hand waving
        if (phaseTimer >= MESSAGE_DISPLAY_FRAMES) {
            if (lastResult == Result.FAILED) {
                // For failed checkpoint, start music fade then complete
                phase = MessagePhase.FADE_OUT;
                phaseTimer = 0;
                // Request music fade
                if (onMusicFadeRequested != null) {
                    onMusicFadeRequested.run();
                }
                LOGGER.fine("Starting fade out phase for failed checkpoint");
            } else {
                // Start flyout for success
                phase = MessagePhase.MESSAGE_FLYOUT;
                phaseTimer = 0;
                initializeFlyout();
            }
        }
    }

    private void beginMessagePhase() {
        phase = MessagePhase.MESSAGE_DISPLAY;
        phaseTimer = 0;
        showCheckpointHand = true;
        handThumbsUp = (lastResult != Result.FAILED);
        handMovingDown = false;
        handY = CHECKPOINT_HANDSHAKE_Y;
        handTargetY = CHECKPOINT_HANDSHAKE_Y;

        // Create the appropriate message
        createCheckpointMessage(lastResult);

        if (onCheckpointResolved != null) {
            onCheckpointResolved.onCheckpointResolved(lastResult, currentCheckpoint,
                    ringRequirement, ringsCollected, pendingFinalCheckpoint);
        }
    }

    private void resolveCheckpointResult() {
        ringRequirement = pendingRingRequirement;
        // ROM loc_35978 (s2.asm:71958-71968) reads (Ring_count) + (Ring_count_2P)
        // here, at the end of the rainbow, and compares against
        // (SS_Ring_Requirement); the count captured when the marker was passed is
        // already stale by then. Fall back to that capture only when no live
        // source is bound (standalone construction in unit tests).
        ringsCollected = liveRingCount != null
                ? liveRingCount.getAsInt() : pendingRingsCollected;

        if (ringsCollected >= ringRequirement) {
            if (pendingFinalCheckpoint) {
                lastResult = Result.STAGE_COMPLETE;
            } else {
                lastResult = Result.PASSED;
            }
        } else {
            lastResult = Result.FAILED;
        }
    }

    private void updateFadeOutPhase() {
        // Wait for music to fade before completing
        if (phaseTimer >= FADE_OUT_FRAMES) {
            phase = MessagePhase.COMPLETE;
            showCheckpointHand = false;
            LOGGER.fine("Fade out complete, checkpoint animation finished");
        }
    }

    private void initializeFlyout() {
        // Calculate flyout angles for each letter
        // From s2.asm Obj5A_TextFlyoutInit (line 71447-71450):
        // The angle is calculated FROM center (0x80, 0x70) TO letter position,
        // so letters fly AWAY from the center point.
        // For COOL! at y=0x68 (above center 0x70), dy is negative → letters fly UP
        for (MessageLetter letter : messageLetters) {
            // Calculate vector from center to letter position
            int dx = letter.x - 0x80;  // letter pos - center (positive = right of center)
            int dy = letter.y - 0x70;  // letter pos - center (negative = above center)
            // Use atan2 to get angle (letters fly in direction away from center)
            letter.flyoutAngle = (int) (Math.atan2(dy, dx) * 128 / Math.PI);
            letter.flyoutSpeed = 8;
        }
    }

    private void updateMessageFlyoutPhase() {
        // Move letters off screen
        boolean allGone = true;
        for (MessageLetter letter : messageLetters) {
            if (!letter.visible) continue;

            // Move letter based on angle
            double angle = letter.flyoutAngle * Math.PI / 128.0;
            letter.x += (int) (Math.cos(angle) * letter.flyoutSpeed);
            letter.y += (int) (Math.sin(angle) * letter.flyoutSpeed);

            // Check if off screen
            if (letter.x < 0 || letter.x > 256 || letter.y < 0 || letter.y > 224) {
                letter.visible = false;
            } else {
                allGone = false;
            }
        }

        if (allGone) {
            phase = MessagePhase.COMPLETE;
            showCheckpointHand = false;
        }
    }

    private void updateHandAnimation() {
        // Bobbing hand animation from Obj5A_Handshake
        if (!handMovingDown) {
            handY--;
            if (handY <= handTargetY - 4) {
                handMovingDown = true;
            }
        } else {
            handY++;
            if (handY >= handTargetY + 4) {
                handMovingDown = false;
            }
        }
    }

    private void startRainbowRings() {
        rainbowRings.clear();
        if (nativeSlotPool != null) {
            // Obj5A_Init allocates base6 first, while the marker still owns RAM
            // (s2.asm:71524-71554). Each failed allocation merely skips that child.
            for (int i = RAINBOW_RING_COUNT - 1; i >= 0; i--) {
                Sonic2SpecialStageSlotPool.Handle handle = nativeSlotPool.allocate(
                        RAINBOW, 0x5A, 5, i, nativeMarker);
                if (handle != null) {
                    RainbowRing ring = new RainbowRing(i);
                    ring.nativeHandle = handle;
                    nativeSlotPool.setRoutine(handle, 2);
                    rainbowRings.add(ring);
                }
            }
            return;
        }
        for (int i = 0; i < RAINBOW_RING_COUNT; i++) {
            rainbowRings.add(new RainbowRing(i));
        }
    }

    /** Runs one real native slot in the manager's ascending RunObjects pass. */
    public boolean executeNativeSlot(Sonic2SpecialStageSlotPool.Entry entry, boolean drawingIndex4) {
        if (nativeSlotPool == null || entry == null || !nativeSlotPool.isLive(entry.handle())) {
            return false;
        }
        for (RainbowRing ring : rainbowRings) {
            if (entry.handle().equals(ring.nativeHandle)) {
                executeNativeRainbow(ring, drawingIndex4);
                return true;
            }
        }
        if (entry.handle().equals(nativeWings)) {
            if (--nativeWingsTimer == 0) {
                nativeSlotPool.release(nativeWings);
            }
            return true;
        }
        if (entry.handle().equals(nativeHand)) {
            executeNativeHand();
            return true;
        }
        for (MessageLetter letter : messageLetters) {
            if (!entry.handle().equals(letter.nativeHandle)) {
                continue;
            }
            if (letter.nativeRoutine == 4) {
                if (--letter.nativeTimer == 0) {
                    letter.nativeRoutine = 8;
                    letter.flyoutAngle = TrigLookupTable.calcAngle(
                            (short) (letter.x - 0x80), (short) (letter.y - 0x70));
                    nativeSlotPool.setRoutine(letter.nativeHandle, 8);
                    // Obj59 can also own these letters without a checkpoint.
                    if (phase == MessagePhase.MESSAGE_DISPLAY) {
                        phase = MessagePhase.MESSAGE_FLYOUT;
                    }
                }
            } else {
                letter.x += TrigLookupTable.cosHex(letter.flyoutAngle) * letter.flyoutSpeed >> 8;
                letter.y += TrigLookupTable.sinHex(letter.flyoutAngle) * letter.flyoutSpeed >> 8;
                if (letter.x < 0 || letter.x > 0x100 || letter.y < 0) {
                    letter.visible = false;
                    nativeSlotPool.release(letter.nativeHandle);
                }
            }
            return true;
        }
        return false;
    }

    private void executeNativeRainbow(RainbowRing ring, boolean drawingIndex4) {
        if (!drawingIndex4) {
            return;
        }
        int frame = RAINBOW_FRAMES[ring.frameIndex];
        ring.mappingFrame = frame;
        if (frame < 0) {
            // The first/lowest rainbow (base6) creates the complete message
            // while its own slot and the later rainbow slots remain occupied.
            if (ring.x == RAINBOW_COMPLETE_TRIGGER_X) {
                if (rainbowOnly) {
                    phase = MessagePhase.COMPLETE;
                } else {
                    if (onNativeMessageVisibility != null) {
                        onNativeMessageVisibility.accept(true);
                    }
                    resolveCheckpointResult();
                    beginNativeMessagePhase(ring.nativeHandle);
                }
            }
            ring.active = false;
            nativeSlotPool.release(ring.nativeHandle);
            return;
        }
        ring.frameIndex++;
        int posIndex = ring.baseIndex * 2 + ring.positionOffset;
        ring.x = RAINBOW_POSITIONS[posIndex];
        ring.y = RAINBOW_POSITIONS[posIndex + 1];
        ring.positionOffset += RAINBOW_POSITION_STRIDE;
    }

    private void beginNativeMessagePhase(Sonic2SpecialStageSlotPool.Handle source) {
        phase = MessagePhase.MESSAGE_DISPLAY;
        phaseTimer = 0;
        nativeHandCompleted = false;
        handThumbsUp = lastResult != Result.FAILED;
        handMovingDown = false;
        handY = CHECKPOINT_HANDSHAKE_Y;
        handTargetY = CHECKPOINT_HANDSHAKE_Y;
        nativeWings = nativeSlotPool.allocate(WING, 0x5A, 1, 0x14, source);
        nativeHand = null;
        if (nativeWings != null) {
            nativeWingsTimer = 0x46;
            nativeSlotPool.setRoutine(nativeWings, 6);
            nativeHand = nativeSlotPool.allocate(HAND, 0x5A, 0, 0x15, source);
            if (nativeHand != null) {
                nativeHandTimer = 0x46;
                nativeHandRoutine = 6;
                nativeSlotPool.setRoutine(nativeHand, 6);
            }
        }
        showCheckpointHand = nativeHand != null;
        allocateNativePhrase(source, lastResult);
        if (onCheckpointResolved != null) {
            onCheckpointResolved.onCheckpointResolved(lastResult, currentCheckpoint,
                    ringRequirement, ringsCollected, pendingFinalCheckpoint);
        }
    }

    // loc_36142 (s2.asm:72567-72573) calls the phrase routine directly.
    // loc_35D6E (s2.asm:72314-72336) bypasses the wings, hand and checkpoint callback.
    void showEmeraldFailure(Sonic2SpecialStageSlotPool.Handle source) {
        if (nativeSlotPool != null && nativeSlotPool.isLive(source)) {
            allocateNativePhrase(source, Result.FAILED);
        }
    }

    private void allocateNativePhrase(Sonic2SpecialStageSlotPool.Handle source, Result result) {
        createCheckpointMessage(result);
        for (int i = 0; i < messageLetters.size(); i++) {
            MessageLetter letter = messageLetters.get(i);
            letter.nativeHandle = nativeSlotPool.allocateAfterCurrent(
                    source, MESSAGE_LETTER, 0x5A, 1, i, source);
            letter.visible = letter.nativeHandle != null;
            if (letter.nativeHandle != null) {
                nativeSlotPool.setRoutine(letter.nativeHandle, 4);
            }
        }
        messageLetters.removeIf(letter -> letter.nativeHandle == null);
    }

    private void executeNativeHand() {
        if (nativeHandRoutine == 0xC) {
            if (--nativeHandTimer == 0) {
                // Obj5A_RingCheckTrigger (s2.asm:71986-71993) clears the slots now.
                // SpecialStage (s2.asm:6720-6725) reads SS_Check_Rings_flag after RunObjects.
                // Keep FADE_OUT active until update() reports the failure on this pass.
                nativeSlotPool.clear();
                nativeHandCompleted = true;
            }
            return;
        }
        // Obj5A_Handshake clamps after crossing +/-4, giving +/-3 endpoints.
        if (!handMovingDown) {
            handY--;
            if (handY <= handTargetY - 4) {
                handY = handTargetY - 3;
                handMovingDown = true;
            }
        } else {
            handY++;
            if (handY >= handTargetY + 4) {
                handY = handTargetY + 3;
                handMovingDown = false;
            }
        }
        if (--nativeHandTimer != 0) {
            return;
        }
        if (!handThumbsUp) {
            nativeHandRoutine = 0xC;
            nativeHandTimer = FADE_OUT_FRAMES;
            nativeSlotPool.setRoutine(nativeHand, 0xC);
            phase = MessagePhase.FADE_OUT;
            showCheckpointHand = false;
            if (onMusicFadeRequested != null) {
                onMusicFadeRequested.run();
            }
        } else {
            nativeHandCompleted = true;
            if (onNativeRingRequirementMessage != null) {
                onNativeRingRequirementMessage.accept(nativeHand);
            }
            nativeSlotPool.release(nativeHand);
            showCheckpointHand = false;
        }
    }

    /** One immutable state per actual live native owner, even when not displayed. */
    public List<Sonic2SpecialStageSlotPool.RenderState> nativeRenderStates() {
        if (nativeSlotPool == null) {
            return List.of();
        }
        List<Sonic2SpecialStageSlotPool.RenderState> states = new ArrayList<>();
        addNativeRenderState(states, nativeMarker, 0, 0, 0, false, false,
                Sonic2SpecialStageSlotPool.ArtRole.MESSAGES);
        addNativeRenderState(states, nativeWings, handX, handTargetY, 0x14, true, false,
                Sonic2SpecialStageSlotPool.ArtRole.MESSAGES);
        addNativeRenderState(states, nativeHand, handX, handY, 0x15,
                nativeHandRoutine == 6, !handThumbsUp, Sonic2SpecialStageSlotPool.ArtRole.MESSAGES);
        for (RainbowRing ring : rainbowRings) {
            addNativeRenderState(states, ring.nativeHandle, ring.x, ring.y, ring.mappingFrame,
                    ring.isVisible(), false, Sonic2SpecialStageSlotPool.ArtRole.RING);
        }
        for (MessageLetter letter : messageLetters) {
            addNativeRenderState(states, letter.nativeHandle, letter.x, letter.y,
                    Sonic2SpecialStageIntro.nativeMessageFrame(letter.tileOffset), letter.visible, false,
                    Sonic2SpecialStageSlotPool.ArtRole.MESSAGES);
        }
        states.sort(java.util.Comparator.comparingInt(state -> state.identity().slot()));
        return List.copyOf(states);
    }

    private void addNativeRenderState(List<Sonic2SpecialStageSlotPool.RenderState> states,
                                      Sonic2SpecialStageSlotPool.Handle handle,
                                      int x, int y, int frame, boolean visible, boolean yFlip,
                                      Sonic2SpecialStageSlotPool.ArtRole artRole) {
        Sonic2SpecialStageSlotPool.Entry entry = nativeSlotPool.entry(handle);
        if (entry != null) {
            states.add(new Sonic2SpecialStageSlotPool.RenderState(entry, x, y, frame,
                    false, yFlip, visible, artRole));
        }
    }

    private boolean updateRainbowRingsPhase(boolean drawingIndex4) {
        // If no rings have been spawned yet, treat as complete
        if (rainbowRings.isEmpty()) {
            return true;
        }

        boolean triggerComplete = false;

        if (drawingIndex4) {
            for (RainbowRing ring : rainbowRings) {
                if (!ring.active) {
                    continue;
                }

                if (ring.frameIndex < 0 || ring.frameIndex >= RAINBOW_FRAMES.length) {
                    ring.active = false;
                    ring.mappingFrame = -1;
                    continue;
                }

                int frame = RAINBOW_FRAMES[ring.frameIndex];
                if (frame < 0) {
                    ring.active = false;
                    ring.mappingFrame = -1;
                    if (ring.x == RAINBOW_COMPLETE_TRIGGER_X) {
                        triggerComplete = true;
                    }
                    continue;
                }

                ring.mappingFrame = frame;
                ring.frameIndex++;

                int posIndex = ring.baseIndex * 2 + ring.positionOffset;
                if (posIndex + 1 >= RAINBOW_POSITIONS.length) {
                    ring.active = false;
                    ring.mappingFrame = -1;
                    continue;
                }

                ring.x = RAINBOW_POSITIONS[posIndex];
                ring.y = RAINBOW_POSITIONS[posIndex + 1];
                ring.positionOffset += RAINBOW_POSITION_STRIDE;
            }
        }

        if (triggerComplete) {
            return true;
        }

        for (RainbowRing ring : rainbowRings) {
            if (ring.active) {
                return false;
            }
        }

        return true;
    }

    Sonic2SpecialStageSnapshot.CheckpointSnapshot captureRewindSnapshot() {
        ArrayList<Sonic2SpecialStageSnapshot.CheckpointMessageLetterSnapshot> letters =
                new ArrayList<>();
        for (MessageLetter letter : messageLetters) {
            letters.add(new Sonic2SpecialStageSnapshot.CheckpointMessageLetterSnapshot(
                    letter.x,
                    letter.y,
                    letter.tileOffset,
                    letter.flyoutAngle,
                    letter.flyoutSpeed,
                    letter.visible,
                    letter.nativeHandle,
                    letter.nativeTimer,
                    letter.nativeRoutine));
        }

        ArrayList<Sonic2SpecialStageSnapshot.CheckpointRainbowRingSnapshot> rings =
                new ArrayList<>();
        for (RainbowRing ring : rainbowRings) {
            rings.add(new Sonic2SpecialStageSnapshot.CheckpointRainbowRingSnapshot(
                    ring.baseIndex,
                    ring.frameIndex,
                    ring.positionOffset,
                    ring.mappingFrame,
                    ring.x,
                    ring.y,
                    ring.active,
                    ring.nativeHandle));
        }

        return new Sonic2SpecialStageSnapshot.CheckpointSnapshot(
                phase,
                phaseTimer,
                lastResult,
                currentCheckpoint,
                ringRequirement,
                ringsCollected,
                letters,
                showCheckpointHand,
                handX,
                handY,
                handTargetY,
                handThumbsUp,
                handMovingDown,
                rings,
                pendingRingRequirement,
                pendingRingsCollected,
                pendingFinalCheckpoint,
                rainbowOnly,
                nativeMarker,
                nativeWings,
                nativeHand,
                nativeWingsTimer,
                nativeHandTimer,
                nativeHandRoutine,
                nativeHandCompleted);
    }

    void restoreRewindSnapshot(Sonic2SpecialStageSnapshot.CheckpointSnapshot snapshot) {
        phase = snapshot.phase();
        phaseTimer = snapshot.phaseTimer();
        lastResult = snapshot.lastResult();
        currentCheckpoint = snapshot.currentCheckpoint();
        ringRequirement = snapshot.ringRequirement();
        ringsCollected = snapshot.ringsCollected();
        showCheckpointHand = snapshot.showCheckpointHand();
        handX = snapshot.handX();
        handY = snapshot.handY();
        handTargetY = snapshot.handTargetY();
        handThumbsUp = snapshot.handThumbsUp();
        handMovingDown = snapshot.handMovingDown();
        pendingRingRequirement = snapshot.pendingRingRequirement();
        pendingRingsCollected = snapshot.pendingRingsCollected();
        pendingFinalCheckpoint = snapshot.pendingFinalCheckpoint();
        rainbowOnly = snapshot.rainbowOnly();
        nativeMarker = snapshot.nativeMarker();
        nativeWings = snapshot.nativeWings();
        nativeHand = snapshot.nativeHand();
        nativeWingsTimer = snapshot.nativeWingsTimer();
        nativeHandTimer = snapshot.nativeHandTimer();
        nativeHandRoutine = snapshot.nativeHandRoutine();
        nativeHandCompleted = snapshot.nativeHandCompleted();

        messageLetters.clear();
        for (Sonic2SpecialStageSnapshot.CheckpointMessageLetterSnapshot letter : snapshot.messageLetters()) {
            MessageLetter restored = new MessageLetter(letter.x(), letter.y(), letter.tileOffset());
            restored.flyoutAngle = letter.flyoutAngle();
            restored.flyoutSpeed = letter.flyoutSpeed();
            restored.visible = letter.visible();
            restored.nativeHandle = letter.nativeHandle();
            restored.nativeTimer = letter.nativeTimer();
            restored.nativeRoutine = letter.nativeRoutine();
            messageLetters.add(restored);
        }

        rainbowRings.clear();
        for (Sonic2SpecialStageSnapshot.CheckpointRainbowRingSnapshot ring : snapshot.rainbowRings()) {
            RainbowRing restored = new RainbowRing(ring.baseIndex());
            restored.frameIndex = ring.frameIndex();
            restored.positionOffset = ring.positionOffset();
            restored.mappingFrame = ring.mappingFrame();
            restored.x = ring.x();
            restored.y = ring.y();
            restored.active = ring.active();
            restored.nativeHandle = ring.nativeHandle();
            rainbowRings.add(restored);
        }
    }

    /**
     * Resets the checkpoint state.
     */
    public void reset() {
        if (nativeSlotPool != null) {
            nativeSlotPool.release(nativeMarker);
            nativeSlotPool.release(nativeWings);
            nativeSlotPool.release(nativeHand);
            messageLetters.forEach(letter -> nativeSlotPool.release(letter.nativeHandle));
            rainbowRings.forEach(ring -> nativeSlotPool.release(ring.nativeHandle));
        }
        nativeMarker = null;
        nativeWings = null;
        nativeHand = null;
        nativeWingsTimer = 0;
        nativeHandTimer = 0;
        nativeHandRoutine = 0;
        nativeHandCompleted = false;
        phase = MessagePhase.NONE;
        phaseTimer = 0;
        messageLetters.clear();
        rainbowRings.clear();
        showCheckpointHand = false;
        handY = CHECKPOINT_HANDSHAKE_Y;
        handTargetY = CHECKPOINT_HANDSHAKE_Y;
        handMovingDown = false;
        currentCheckpoint = 0;
        ringRequirement = 0;
        ringsCollected = 0;
        pendingRingRequirement = 0;
        pendingRingsCollected = 0;
        pendingFinalCheckpoint = false;
        lastResult = Result.PASSED;
        rainbowOnly = false;
    }

    // ========== Getters for rendering ==========

    public MessagePhase getPhase() {
        return phase;
    }

    public boolean isActive() {
        return phase != MessagePhase.NONE && phase != MessagePhase.COMPLETE;
    }

    public boolean isMessageVisible() {
        // Message should appear during MESSAGE_DISPLAY, MESSAGE_FLYOUT, and FADE_OUT
        return phase == MessagePhase.MESSAGE_DISPLAY || phase == MessagePhase.MESSAGE_FLYOUT ||
               phase == MessagePhase.FADE_OUT;
    }

    public List<MessageLetter> getMessageLetters() {
        return messageLetters;
    }

    public boolean isRainbowActive() {
        return phase == MessagePhase.RAINBOW_RINGS;
    }

    public List<RainbowRing> getRainbowRings() {
        return rainbowRings;
    }

    /** How many pictures closer the rainbow's rings have come since they appeared, or -1 while none can be seen. */
    int rainbowStep() {
        return isRainbowActive() && !rainbowRings.isEmpty() ? rainbowRings.getFirst().frameIndex - 1 : -1;
    }

    public boolean isHandVisible() {
        if (nativeSlotPool != null) {
            return nativeSlotPool.isLive(nativeHand) && nativeHandRoutine == 6;
        }
        return showCheckpointHand && (phase == MessagePhase.MESSAGE_DISPLAY ||
               phase == MessagePhase.MESSAGE_FLYOUT || phase == MessagePhase.FADE_OUT);
    }

    public int getHandX() {
        return handX;
    }

    public int getWingsY() {
        return handTargetY;
    }

    public int getHandY() {
        return handY;
    }

    public boolean isHandThumbsUp() {
        return handThumbsUp;
    }

    public Result getLastResult() {
        return lastResult;
    }

    public int getCurrentCheckpoint() {
        return currentCheckpoint;
    }

    public int getRingRequirement() {
        return ringRequirement;
    }

    public int getRingsCollected() {
        return ringsCollected;
    }
}
