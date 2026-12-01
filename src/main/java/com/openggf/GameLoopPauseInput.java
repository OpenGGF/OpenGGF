package com.openggf;

import com.openggf.audio.AudioManager;
import com.openggf.control.InputHandler;
import com.openggf.control.RecordedInputOwnership;
import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.game.GameMode;
import com.openggf.debug.playback.PlaybackDebugManager;
import com.openggf.game.LevelInputOverlay;
import com.openggf.game.TitleScreenProvider;
import com.openggf.game.GameServices;
import com.openggf.game.internal.NativeLevelInputOwner;
import com.openggf.game.session.SessionManager;
import com.openggf.game.session.EngineServices;
import com.openggf.game.presentation.TransportHud;
import com.openggf.mods.mutators.MutatorPauseMenuAccess;

import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

/** Modal input ownership and the host's visible pause, separate from ROM pause state. */
final class GameLoopPauseInput {
    private GameLoopPauseInput() { }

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
        boolean recordedNativeOwnsPause = false;
        var nativeOwner = nativeInputOwner(mode.get());
        if (nativeOwner != null && playback.isDriving(mode.get())) {
            // Publication is idempotent; ordinary admission retains cursor ownership.
            publishPlayback.run();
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

    /** Only recorded controller edges reach ROM pause; live Start owns host pause. */
    static boolean nativeStartEdge(InputHandler input, PlaybackDebugManager playback) {
        return playback.isCurrentForcedStartPress()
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
