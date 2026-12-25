package com.openggf.game.sonic3k.runtime;

import com.openggf.camera.Camera;
import com.openggf.game.PlayerCharacter;
import com.openggf.game.sonic3k.constants.Sonic3kZoneIds;
import com.openggf.game.sonic3k.events.FireCurtainRenderState;
import com.openggf.game.sonic3k.events.Sonic3kAIZEvents;

import java.nio.ByteBuffer;
import java.util.Objects;
import java.util.OptionalInt;

public final class AizZoneRuntimeState implements S3kZoneRuntimeState {
    private final int actIndex;
    private final PlayerCharacter playerCharacter;
    private final Sonic3kAIZEvents events;
    private boolean buttonBeforeBridgeDispatch;
    private int tailsControlReleaseDelay = -1;

    public AizZoneRuntimeState(int actIndex, PlayerCharacter playerCharacter, Sonic3kAIZEvents events) {
        this.actIndex = actIndex;
        this.playerCharacter = Objects.requireNonNull(playerCharacter, "playerCharacter");
        this.events = Objects.requireNonNull(events, "events");
    }

    @Override public int zoneIndex() { return Sonic3kZoneIds.ZONE_AIZ; }
    @Override public int actIndex() { return actIndex; }
    @Override public PlayerCharacter playerCharacter() { return playerCharacter; }
    @Override public int getDynamicResizeRoutine() { return events.getDynamicResizeRoutine(); }
    @Override public boolean isActTransitionFlagActive() { return events.isEventsFg5(); }
    @Override
    public boolean rightWallDeepProbePreservesPenetration() {
        // Player_WalkVertR applies its deep-probe recovery only when the
        // combined zone/act word is zero: AIZ1 (sonic3k.asm:18920-18977).
        return actIndex == 0;
    }
    public boolean isBackedBy(Sonic3kAIZEvents candidate) { return events == candidate; }

    /** AIZMiniboss_WaitForCamera (sonic3k.asm:137321-137336). */
    public static int minibossCameraX(PlayerCharacter character) {
        return character == PlayerCharacter.KNUCKLES ? 0x10C0 : 0x10E0;
    }

    public OptionalInt lockedNativeHorizontalCamera(Camera camera) {
        // The bounds outlive the machine during the explosions and signpost.
        // Use the existing rewind-owned spawn and lock words, so the later
        // battleship, cutscene and level-size release never inherit this inset.
        int origin = minibossCameraX(playerCharacter);
        return actIndex == 1 && events.isMinibossSpawned()
                && camera.getMinX() == origin && camera.getMaxX() == origin
                ? OptionalInt.of(origin) : OptionalInt.empty();
    }

    public boolean isBossFlagActive() { return events.isBossFlag(); }
    public boolean isMainLevelPhaseActive() { return events.isMainLevelPhaseActive(); }
    public boolean isPostFireHazeActive() { return events.isPostFireHazeActive(); }
    public boolean isBattleshipForestFrontPhaseActive() { return events.isBattleshipForestFrontPhaseActive(); }
    public boolean isFireTransitionScrollActive() { return events.isFireTransitionScrollActive(); }
    public int getFireTransitionBgX() { return events.getFireTransitionBgX(); }
    public int getFireTransitionBgY() { return events.getFireTransitionBgY(); }
    public FireCurtainRenderState getFireCurtainRenderState(int screenHeight) {
        return events.getFireCurtainRenderState(screenHeight);
    }
    public boolean isBattleshipAutoScrollActive() { return events.isBattleshipAutoScrollActive(); }
    public boolean isBattleshipForestLoopActive() { return events.isBattleshipForestLoopActive(); }
    @Override public int levelRepeatOffset() { return events.getLevelRepeatOffset(); }
    public int getLevelRepeatOffset() { return levelRepeatOffset(); }
    public int getBattleshipBgYOffset() { return events.getBattleshipBgYOffset(); }
    public int getBattleshipSmoothScrollX() { return events.getBattleshipSmoothScrollX(); }
    public int getWaveOriginFrame() { return events.getWaveOriginFrame(); }
    public void requestScreenShake(int flag) { events.triggerScreenShake(flag); }
    public int getScreenShakeOffsetY() { return events.getScreenShakeOffsetY(); }

    public boolean isButtonBeforeBridgeDispatch() {
        return buttonBeforeBridgeDispatch;
    }

    public void setButtonBeforeBridgeDispatch(boolean value) {
        buttonBeforeBridgeDispatch = value;
    }

    public void scheduleTailsControlRelease(int delay) {
        if (tailsControlReleaseDelay < 0) {
            tailsControlReleaseDelay = delay;
        }
    }

    public boolean tickTailsControlRelease() {
        if (tailsControlReleaseDelay < 0) {
            return false;
        }
        if (tailsControlReleaseDelay == 0) {
            tailsControlReleaseDelay = -1;
            return true;
        }
        tailsControlReleaseDelay--;
        return false;
    }

    public void resetBossEndSequenceDispatchState() {
        buttonBeforeBridgeDispatch = false;
        tailsControlReleaseDelay = -1;
    }

    @Override
    public byte[] captureBytes() {
        return ByteBuffer.allocate(1 + Integer.BYTES)
                .put((byte) (buttonBeforeBridgeDispatch ? 1 : 0))
                .putInt(tailsControlReleaseDelay)
                .array();
    }

    @Override
    public void restoreBytes(byte[] bytes) {
        if (bytes == null || bytes.length < 1 + Integer.BYTES) {
            return;
        }
        ByteBuffer buffer = ByteBuffer.wrap(bytes);
        buttonBeforeBridgeDispatch = buffer.get() != 0;
        tailsControlReleaseDelay = buffer.getInt();
    }
}
