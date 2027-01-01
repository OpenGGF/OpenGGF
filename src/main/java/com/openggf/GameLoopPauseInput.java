package com.openggf;

import com.openggf.audio.AudioManager;
import com.openggf.control.CoopLocalInput;
import com.openggf.control.InputHandler;
import com.openggf.control.InputHandlerInternalAccess;
import com.openggf.control.LogicalInputSnapshot;
import com.openggf.game.GameStateManager;
import com.openggf.game.NativeGameStateOps;
import com.openggf.control.RecordedInputOwnership;
import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.game.GameMode;
import com.openggf.debug.playback.PlaybackDebugManager;
import com.openggf.debug.playback.PlaybackInputBridge;
import com.openggf.game.LevelInputOverlay;
import com.openggf.game.TitleScreenProvider;
import com.openggf.game.GameServices;
import com.openggf.game.internal.NativeLevelInputOwner;
import com.openggf.game.session.GameplayModeContext;
import com.openggf.game.session.SessionManager;
import com.openggf.game.session.EngineServices;
import com.openggf.game.presentation.TransportHud;
import com.openggf.mods.mutators.MutatorPauseMenuAccess;

import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

/** Modal input ownership and the host's visible pause, separate from ROM pause state. */
final class GameLoopPauseInput {
    private GameLoopPauseInput() { }

    /** The local menu is serviced even while simulation and rewind are held. */
    static boolean holdLocalParty(GameLoop loop) {
        var input = loop.getInputHandler();
        if (!CoopLocalInput.bound(input)
                || loop.getCurrentGameMode() == GameMode.MASTER_TITLE_SCREEN) return false;
        // Sample once before PLC, fades, the game clock or any native owner can move.
        var config = GameServices.configuration();
        CoopLocalInput.prepare(input, config.getInt(SonicConfiguration.JUMP), config.getInt(SonicConfiguration.PAUSE_KEY));
        var pause = CoopLocalInput.pause(input);
        if (pause == null) return !CoopLocalInput.admit(input);
        boolean held = pause.paused();
        CoopLocalInput.sampleMenu(input, loop.getCurrentGameMode() == GameMode.CONTINUE_SCREEN);
        CoopLocalInput.applyMenu(input);
        if (!held && !pause.paused()) return !CoopLocalInput.admit(input);
        if (pause.paused() != loop.isUserPaused()) loop.toggleUserPause();
        InputHandlerInternalAccess.discardOrderedGameplayInput(input);
        input.update();
        if (pause.ending()) loop.returnToMasterTitle();
        return true;
    }

    record Ownership(boolean ownsPause, boolean hostPauseExit, boolean titleOwnsEscape,
                     LevelInputOverlay configurationOverlay) { }

    /** Publish the movie sample before native Start consumers, then arbitrate host pause/configuration. */
    static Ownership resolveOwnership(Supplier<GameMode> mode, InputHandler input,
                                      PlaybackDebugManager playback, Runnable publishPlayback,
                                      HostedRunController hostedRuns, Supplier<TitleScreenProvider> titleScreen) {
        return resolveOwnership(mode, input, playback, publishPlayback, hostedRuns, titleScreen, false);
    }

    static Ownership resolveOwnership(Supplier<GameMode> mode, InputHandler input,
                                      PlaybackDebugManager playback, Runnable publishPlayback,
                                      HostedRunController hostedRuns, Supplier<TitleScreenProvider> titleScreen,
                                      boolean userPaused) {
        if (CoopLocalInput.local(input) && mode.get() != GameMode.MASTER_TITLE_SCREEN)
            return new Ownership(true, false, false, null);
        boolean recordedNativeOwnsPause = false;
        var nativeOwner = nativeInputOwner(mode.get());
        if (nativeOwner != null && playback.isDriving(mode.get())) {
            // Publication is idempotent; ordinary admission retains cursor ownership.
            publishPlayback.run();
            recordedNativeOwnsPause = nativeOwner.handleInput(input);
        } else if (nativeOwner != null && TraceSessionLauncher.isTerminalTailRow()
                && input.hasLogicalOverride()) {
            // The physical driver already published this movie row. The native
            // ending still polls Start after the last compared gameplay row.
            recordedNativeOwnsPause = nativeOwner.handleInput(input);
        }
        boolean ownsPause = recordedNativeOwnsPause || handleOverlay(mode.get(), input, userPaused)
                || hostedRuns.ownsStart(mode.get());
        boolean hostPauseExit = userPaused && !ownsPause && handleHostPausedInput(mode.get(), input);
        var configurationOverlay = overlay(mode.get());
        var titleOwner = mode.get() == GameMode.TITLE_SCREEN ? titleScreen.get() : null;
        boolean titleOwnsEscape = titleOwner != null && titleOwner.ownsEscapeInput();
        if (configurationOverlay == null && titleOwnsEscape) {
            configurationOverlay = GameServices.module().getGameService(LevelInputOverlay.class);
        }
        return new Ownership(ownsPause || hostPauseExit, hostPauseExit, titleOwnsEscape, configurationOverlay);
    }

    static boolean handleOverlay(GameMode mode, InputHandler input) {
        return handleOverlay(mode, input, false);
    }

    static boolean handleOverlay(GameMode mode, InputHandler input, boolean userPaused) {
        var overlay = overlay(mode);
        if (ExternalFrameOrInputOwnership.active(EngineServices.current())) {
            MutatorPauseMenuAccess.cancel(overlay);
            return false;
        }
        return MutatorPauseMenuAccess.handle(overlay, input, userPaused);
    }

    static boolean mutatorsOwnPause(LevelInputOverlay overlay) {
        return MutatorPauseMenuAccess.isMutatorScreen(overlay) && overlay.pausesGameplay();
    }

    static TransportHud.Message mutatorPausePrompt(GameMode mode, InputHandler input) {
        if (input == null || ExternalFrameOrInputOwnership.active(EngineServices.current())) return null;
        return MutatorPauseMenuAccess.prompt(overlay(mode), input);
    }

    private static boolean handleHostPausedInput(GameMode mode, InputHandler input) {
        var owner = nativeInputOwner(mode);
        return owner != null && !RecordedInputOwnership.active(input)
                && !ExternalFrameOrInputOwnership.active(com.openggf.game.session.EngineServices.current())
                && owner.handleHostPausedInput(input);
    }

    static NativeLevelInputOwner nativeInputOwner(GameMode mode) {
        var world = SessionManager.getCurrentWorldSession();
        return mode == GameMode.LEVEL && world != null && world.getGameModule() != null
                ? world.getGameModule().getGameService(NativeLevelInputOwner.class) : null;
    }

    static LevelInputOverlay overlay(GameMode mode) {
        var world = SessionManager.getCurrentWorldSession();
        if (mode != GameMode.LEVEL || world == null || world.getGameModule() == null) {
            return null;
        }
        return world.getGameModule().getGameService(LevelInputOverlay.class);
    }

    static boolean configurationPaused(GameMode mode) {
        var overlay = overlay(mode);
        return overlay != null && overlay.pausesGameplay();
    }

    static boolean userPauseAllowed(GameMode mode) {
        return switch (mode) {
            case LEVEL, TITLE_CARD, SPECIAL_STAGE, SPECIAL_STAGE_RESULTS, BONUS_STAGE -> true;
            default -> false;
        };
    }

    static boolean nextUserPaused(GameMode mode, InputHandler input, SonicConfigurationService config,
                                  boolean paused, boolean overlayOwnsPause, boolean takeoverConsumed,
                                  PlaybackDebugManager playback,
                                  BooleanSupplier requestTakeover) {
        if (!userPauseAllowed(mode)) {
            return false;
        }
        // Live keyboard/gamepad Start owns visible host pause. A recorded-input owner
        // leaves that same edge to the native controller consumers instead.
        if (!overlayOwnsPause && !takeoverConsumed && (input.isKeyPressed(config.getInt(SonicConfiguration.PAUSE_KEY))
                || (!RecordedInputOwnership.active(input)
                && !TraceSessionLauncher.isRunFrameDriverActive()
                && !playback.isDriving(mode) && input.logical().player1().startPressed()))) {
            if (paused && requestTakeover.getAsBoolean()) {
                return false;
            }
            return !paused;
        }
        return paused;
    }


    private static boolean campaignInputAvailable(PlaybackDebugManager playback, HostedRunController hostedRuns) {
        return TraceSessionLauncher.active() == null && !playback.hasActiveOrScheduledSession()
                && !hostedRuns.isActive();
    }

    static boolean campaignOwnsStart(GameMode mode, GameplayModeContext context, boolean hostPaused,
                                     PlaybackDebugManager playback, HostedRunController hostedRuns) {
        return mode == GameMode.LEVEL && !hostPaused && campaignInputAvailable(playback, hostedRuns)
                && GameLoopCampaignPause.ownsStart(context);
    }

    static LogicalInputSnapshot campaignSample(InputHandler input, SonicConfigurationService config,
                                               PlaybackDebugManager playback, HostedRunController hostedRuns,
                                               boolean claimed) {
        if (claimed || !campaignInputAvailable(playback, hostedRuns)) return null;
        var sample = input.logical();
        if (sample == null || RecordedInputOwnership.active(input) || !input.isKeyPressed(config.getInt(SonicConfiguration.PAUSE_KEY))) {
            return sample;
        }
        var p1 = sample.player1();
        return LogicalInputSnapshot.ofPlayers(com.openggf.control.PlayerInputState.of(
                p1.heldMask(), p1.pressedMask(), p1.actionHeldMask(), p1.actionPressedMask(), true, true),
                sample.player2());
    }

    static boolean discardsGameplayInput(GameStateManager state) {
        return state != null && (state.isGamePaused() || NativeGameStateOps.hasCampaignPauseContinuation(state));
    }

    static boolean acceptsRecordingControls(GameMode mode, boolean claimed, GameStateManager state) {
        return mode == GameMode.LEVEL && !claimed
                && (state == null || !NativeGameStateOps.hasCampaignPauseContinuation(state));
    }

    /** The original Start path supplies recorded edges independently of campaign cheats. */
    static boolean nativeStartEdge(InputHandler input, PlaybackDebugManager playback) {
        // LevelLoop (sonic3k.asm:7916-7921) reaches Pause_Game before the
        // ordinary controller read. Pause_Main (sonic3k.asm:1557-1575) and
        // Pause_ChkStart (sonic3k.asm:1603-1617) inspect the last completed
        // poll. The upcoming poll still supplies the level's logical input.
        if (playback.isDriving(GameMode.LEVEL)) {
            return PlaybackInputBridge.wasStartPressedBeforePoll(playback);
        }
        return playback.isCurrentForcedStartPress()
                || InputHandlerInternalAccess.exclusiveStartPressed(input)
                || (RecordedInputOwnership.active(input) && input.logical().player1().startPressed());
    }

    static boolean frameStep(InputHandler input, SonicConfigurationService config, boolean paused) {
        return paused && input.isKeyPressed(config.getInt(SonicConfiguration.FRAME_STEP_KEY));
    }

    /** Hosted input needs a new baseline after pause, including an admitted frame step. */
    static boolean holdPausedFrame(BooleanSupplier paused, boolean frameStep, HostedRunController hostedRuns) {
        if (paused.getAsBoolean()) hostedRuns.suspendInput();
        return paused.getAsBoolean() && !frameStep;
    }

    static boolean requestTakeover(GameMode mode, InputHandler input,
                                   SonicConfigurationService config, boolean paused,
                                   BooleanSupplier requestTakeover) {
        return input != null && paused && userPauseAllowed(mode)
                && input.isKeyPressed(config.getInt(SonicConfiguration.PAUSE_KEY))
                && requestTakeover.getAsBoolean();
    }

    static void updateAudio(AudioManager audio, boolean paused) {
        if (paused) {
            audio.pause();
        } else {
            audio.resume();
        }
    }
}
