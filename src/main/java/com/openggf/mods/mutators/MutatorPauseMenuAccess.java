package com.openggf.mods.mutators;

import com.openggf.control.InputHandler;
import com.openggf.control.RecordedInputOwnership;
import com.openggf.game.LevelInputOverlay;
import com.openggf.game.session.SessionManager;
import com.openggf.game.presentation.TransportHud;

/** Host dispatch for the built-in mutator screen, outside the creator overlay API. */
public final class MutatorPauseMenuAccess {
    // About half a second at 60 Hz. This hold is a UI choice, not ROM behaviour.
    public static final int HOLD_UP_FRAMES = 30;

    private MutatorPauseMenuAccess() { }

    public static boolean isMutatorScreen(LevelInputOverlay overlay) {
        return screenFor(overlay) != null;
    }

    public static boolean handle(LevelInputOverlay overlay, InputHandler input, boolean userPaused) {
        var screen = screenFor(overlay);
        if (screen == null) return overlay != null && overlay.handleInput(input);
        if (input != null && !recorded(input)) return screen.handlePauseSample(overlay, input, userPaused);
        screen.cancelPauseHold();
        return false;
    }

    public static void cancel(LevelInputOverlay overlay) {
        var screen = screenFor(overlay);
        if (screen != null) screen.cancelPauseHold();
    }

    /** The ordinary pause plate with the available action and its hold progress. */
    public static TransportHud.Message prompt(LevelInputOverlay overlay, InputHandler input) {
        if (input == null || recorded(input)) return null;
        var screen = screenFor(overlay);
        return screen == null ? null : screen.pausePrompt(input);
    }

    private static MutatorConfigurationScreen screenFor(LevelInputOverlay overlay) {
        if (overlay instanceof MutatorConfigurationScreen screen) return screen;
        return overlay == null ? null : MutatorWorldAccess.screenForOverlay(SessionManager.getCurrentWorldSession(), overlay);
    }

    private static boolean recorded(InputHandler input) {
        return input.hasLogicalOverride() || RecordedInputOwnership.active(input);
    }
}
