package com.openggf.game.rewind;

import com.openggf.LevelFrameContext;
import com.openggf.LevelFrameResult;
import com.openggf.LevelFrameStep;
import com.openggf.NativeTitleCardIteration;
import com.openggf.control.InputHandler;
import com.openggf.debug.playback.Bk2FrameInput;
import com.openggf.debug.playback.RecordedInputSnapshots;
import com.openggf.game.internal.BonusStageFrameLifecycle;
import com.openggf.game.resources.PlcFrameLifecycleCoordinator.PlcLifecycleFrame;
import com.openggf.game.resources.PlcLifecyclePhase;
import com.openggf.game.session.GameplayModeContext;

import java.util.Objects;
import java.util.function.Supplier;

/**
 * Replays one recorded live-input row through the normal level frame step.
 */
final class LiveRewindStepper implements RewindSeekAwareEngineStepper {

    private final LiveRewindInputSource inputs;
    private final Supplier<InputHandler> inputHandlerSupplier;
    private final GameplayModeContext owner;

    LiveRewindStepper(LiveRewindInputSource inputs,
                      Supplier<InputHandler> inputHandlerSupplier,
                      GameplayModeContext owner) {
        this.inputs = Objects.requireNonNull(inputs, "inputs");
        this.inputHandlerSupplier = Objects.requireNonNull(inputHandlerSupplier, "inputHandlerSupplier");
        this.owner = Objects.requireNonNull(owner, "owner");
    }

    @Override
    public LevelFrameResult step(Bk2FrameInput input) {
        var sprites = owner.getSpriteManager();
        var level = owner.getLevelManager();
        var camera = owner.getCamera();
        if (sprites == null || level == null || camera == null) {
            throw new IllegalStateException("installed live rewind owner is unavailable");
        }
        InputHandler liveInput = inputHandlerSupplier.get();
        if (liveInput == null) {
            throw new IllegalStateException("installed live rewind owner is unavailable");
        }
        var gameplayMode = owner;
        if (com.openggf.game.mode.ControlledFrameRuntime.controller(gameplayMode) != null) {
            var previous = inputs.read(Math.max(inputs.earliestFrame(), input.frameIndex() - 1));
            var metadata = inputs.pacingFrame(input.frameIndex());
            try {
                if (metadata != null) metadata.restoreBeforeTick(owner, null);
                var result = com.openggf.game.mode.ControlledFrameRuntime.step(gameplayMode, liveInput,
                        RecordedInputSnapshots.fromBk2(input, previous), true);
                if (metadata != null) metadata.restoreAfterTick(owner, null);
                return result;
            } finally {
                if (metadata != null) metadata.endReplay(owner);
            }
        }
        return gameplayMode.plcFrameLifecycle().runReplayedLogicalIteration(
                gameplayMode.getFadeManager()::update,
                frame -> step(input, sprites, level, camera, liveInput, LevelFrameContext.from(owner), frame));
    }

    LevelFrameResult step(
            Bk2FrameInput input,
            com.openggf.sprites.managers.SpriteManager sprites,
            com.openggf.level.LevelManager level,
            com.openggf.camera.Camera camera,
            InputHandler liveInput,
            LevelFrameContext context,
            PlcLifecycleFrame lifecycleFrame) {
        var metadata = inputs.pacingFrame(input.frameIndex());
        if (metadata != null && metadata.isCampaignPauseWait(owner)) {
            try {
                metadata.restoreBeforeTick(owner, null);
                LevelFrameStep.serviceVBlankOnly(context, lifecycleFrame, PlcLifecyclePhase.NORMAL_PAUSE);
                metadata.restoreAfterTick(owner, null);
                return LevelFrameResult.PAUSED;
            } finally {
                metadata.endReplay(owner);
            }
        }
        boolean bonusOwnsOverlay = BonusStageFrameLifecycle.beforeReplayFrame(owner);
        // The remaining history rows are admitted level ticks. A frame
        // released by native B/C still carries Game_paused inside the body.
        // Bypass pause admission here, then restore its recorded body state.
        if (context.gameStateManager() != null) {
            context.gameStateManager().setGamePaused(false);
        }
        var admission = LevelFrameStep.admit(
                context, level, false);
        if (admission.result() == LevelFrameResult.PAUSED) {
            LevelFrameStep.serviceVBlankOnly(
                    context, lifecycleFrame, PlcLifecyclePhase.NORMAL_PAUSE);
            return admission.result();
        }
        if (admission.result() == LevelFrameResult.SETUP_ONLY) {
            return admission.result();
        }
        // Like GameLoop.updateLevelMode, advance the overlay before the level
        // events. Its exit can submit art on the same frame as a terrain swap.
        if (!bonusOwnsOverlay && admission.result() == LevelFrameResult.GAMEPLAY_FRAME) {
            var title = context.gameModule().getTitleCardProvider();
            if (title != null) {
                NativeTitleCardIteration.updateLevelOverlay(owner, title);
            }
        }
        Bk2FrameInput previous =
                inputs.read(Math.max(inputs.earliestFrame(), input.frameIndex() - 1));
        var gameplayMode = owner;
        var recorded = RecordedInputSnapshots.fromBk2(input, previous);
        liveInput.setLogicalOverride(metadata == null ? recorded : metadata.admitted(recorded, gameplayMode, null));
        try {
            if(metadata!=null)metadata.restoreBeforeTick(gameplayMode,null);
            sprites.publishHeldInputForLevelEvents(liveInput);
            var result = LevelFrameStep.execute(
                    context, lifecycleFrame, PlcLifecyclePhase.ORDINARY_LEVEL,
                    level, camera, () -> sprites.update(liveInput),
                    LevelFrameStep.DIRECT_WRAPPER);
            BonusStageFrameLifecycle.afterReplayFrame(gameplayMode);
            if (metadata != null) metadata.restoreAfterTick(gameplayMode, null);
            return result;
        } finally {
            if(metadata!=null)metadata.endReplay(gameplayMode);
            liveInput.clearLogicalOverride();
        }
    }

    @Override
    public void restoreToFrame(int frame, Bk2FrameInput inputAtFrame) {
        // Live replay is fully driven by logical override snapshots, so no
        // persistent forced-input bridge needs priming after restore.
    }
}
