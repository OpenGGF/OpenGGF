package com.openggf.game;

import com.openggf.control.InputHandler;

/**
 * Interface for game-specific title screens.
 * Each game (Sonic 1, Sonic 2, etc.) provides its own implementation
 * with game-accurate art, palettes, and scrolling.
 */
@com.openggf.game.ModApi
public interface TitleScreenProvider {

    @com.openggf.game.ModApi
    enum TitleScreenAction {
        ONE_PLAYER,
        TWO_PLAYER,
        OPTIONS,
        LEVEL_SELECT,
        OTHER
    }

    @com.openggf.game.ModApi
    enum State {
        /** Screen is not active */
        INACTIVE,
        /** Intro text fading in from black */
        INTRO_TEXT_FADE_IN,
        /** Intro text displayed (hold) */
        INTRO_TEXT_HOLD,
        /** Intro text fading out to black */
        INTRO_TEXT_FADE_OUT,
        /** Pre-title SEGA boot logo screen */
        SEGA_LOGO,
        /** Fading in from black */
        FADE_IN,
        /** Main interactive state */
        ACTIVE,
        /** Ready to exit */
        EXITING
    }

    /**
     * Initializes the title screen.
     * Loads data from ROM and begins fade-in.
     */
    void initialize();

    /**
     * Updates the title screen state machine.
     *
     * @param input Input handler for keyboard input
     */
    void update(InputHandler input);

    /**
     * Updates the title screen state machine with an injected audio service so creator
     * titles do not need ambient service lookups.
     */
    default void update(InputHandler input, com.openggf.audio.AudioManager audio) {
        update(input);
    }

    /**
     * Renders the title screen.
     */
    void draw();

    /**
     * Renders the title screen with an injected graphics service so creator titles
     * do not need ambient service lookups.
     */
    default void draw(com.openggf.graphics.GraphicsManager graphics) {
        draw();
    }

    /** Optional screen-space decoration, supplied by the host after native title drawing. */
    default void drawOverlay(com.openggf.mods.ui.PixelCanvas canvas) { }

    /**
     * Sets the OpenGL clear color to the title screen backdrop color.
     */
    void setClearColor();

    /**
     * Resets the manager to inactive state. The host reads the selected launch
     * zone and act before calling this method, so a provider may clear its selection.
     */
    void reset();

    /**
     * Returns the current state.
     */
    State getState();

    /**
     * Returns true if the title screen is exiting (should transition to next screen).
     */
    boolean isExiting();

    /**
     * Returns true if the title screen is active (not inactive).
     */
    boolean isActive();

    /**
     * Whether this title owns Escape/back input instead of the host's hold-to-hub shortcut.
     * Stock titles retain the host shortcut. A modal title may publish host commands through
     * its {@link LevelInputOverlay} service after validating its own save/exit boundary.
     */
    default boolean ownsEscapeInput() { return false; }

    /**
     * Returns true if this title screen supports rendering as a frozen background
     * behind the level select overlay (like Sonic 1, where the title logo and Sonic
     * sprite remain visible with a brown palette while the level select text overlays).
     */
    default boolean supportsLevelSelectOverlay() {
        return false;
    }

    /**
     * Renders the title screen foreground elements (logo, sprites) without
     * the scrolling background, for use as a frozen backdrop behind the level select.
     * <p>The caller is responsible for uploading the level select palette before
     * calling this, so the art appears with the appropriate tint.
     */
    default void drawFrozenForLevelSelect() {
        // Default: no-op (Sonic 2 etc. have a completely different level select)
    }

    default TitleScreenAction consumeExitAction() {
        return TitleScreenAction.OTHER;
    }

    /**
     * Zone index a one-player title exit starts at.
     * Stock titles start the first zone; a title that offers a zone choice
     * returns the selected index. Out-of-range values start the first zone.
     */
    default int startZoneIndex() {
        return 0;
    }

    /** Logical act selected by an alternative title, defaulting to the first act.
     * The host validates it against the selected zone and reads it before {@link #reset()}. */
    default int startActIndex() { return 0; }

    default void setExitToLevelHandler(Runnable handler) {
        // Default: no-op.
    }
}
