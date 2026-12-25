package com.openggf.mods.scene;

import com.openggf.control.LogicalInputSnapshot;
import com.openggf.control.PhysicalInput;

/**
 * Everything a {@link ModScene} can use: input, the screen size, art loading, audio,
 * storage, and ways to leave. One context lives for one visit to the scene.
 */
@com.openggf.game.ModApi
public interface SceneContext {
    /** The mod that owns the scene. */
    String ownerModId();

    /**
     * Logical screen width in pixels, fixed while the scene is open: the player's display
     * aspect decides it (320 for 4:3, 352, 400 for 16:9, 528 or 800) unless the mod requires
     * an aspect. Lay out from this value rather than assuming one width.
     */
    int width();

    /** Logical screen height in pixels (224). */
    int height();

    /** Ticks since the scene opened. */
    long ticks();

    /**
     * True while any of {@code buttons} ({@link SceneButtons} bits, combined with {@code |}) is
     * held on player 1's pad or the keyboard keys mapped to it. Once the scene reads player 1's
     * Start key itself through {@link #keyDown} or {@link #keyPressed}, that key reports only as a
     * key and {@link SceneButtons#START} comes from pads alone, so one press never means two things.
     */
    boolean buttonDown(int buttons);

    /** True on the tick any of {@code buttons} went down. */
    boolean buttonPressed(int buttons);

    /**
     * True on the tick any of {@code buttons} went down, and again every 4 ticks once it has been
     * held for 24, as the engine's own menus repeat: use it to move a cursor through a menu.
     */
    boolean buttonRepeated(int buttons);

    /**
     * This tick's keyboard and gamepad state for both players, merged; {@link #buttonDown} and
     * friends cover player 1 more simply. The {@code menu*} flags are true on the tick a
     * direction or button went down. In a scene {@code menuAccept} is A, C or Start and
     * {@code menuBack} is B (the Genesis convention; see {@link SceneButtons}), so they never
     * fire together.
     */
    LogicalInputSnapshot input();

    /** Physical keyboard/pad events, timestamped in the host's monotonic clock domain. */
    default PhysicalInput physicalInput() { return PhysicalInput.neutral(); }

    /**
     * What to call one of player 1's logical buttons on the device a scene's prompt names, from the
     * live bindings ({@link com.openggf.control.ButtonPrompts}): with {@code controller} false, the
     * keyboard key bound to it ("Space" for A by default, remaps followed); with {@code controller}
     * true, the physical button that produces it on player 1's assigned pad, named in that pad's
     * family ("X" on Xbox, "Square" on PlayStation, "West" otherwise, for A). The scene decides which
     * device to name (for instance from {@link #physicalInput()}); the label never changes input.
     * Empty when the button is unbound on that device, no pad is assigned, or the context has no
     * live input (headless and test contexts): name the Genesis button ("A") instead.
     */
    default java.util.Optional<String> buttonLabel(com.openggf.control.ButtonPrompts.Button button,
                                                   boolean controller) {
        return java.util.Optional.empty();
    }

    /**
     * Claims the keyboard's text and editing keys through the next tick, so host shortcuts bound
     * to letters (display filters, recording chords) do not fire while the player types. Call it
     * every tick the scene wants typing; the claim lapses on its own. Escape, function keys and
     * gamepads stay with the host. {@link #keyDown}, {@link #keyPressed} and
     * {@link #physicalInput()} still report claimed keys to this scene.
     */
    default void captureKeyboardText() { }

    /** True while a key is held ({@link SceneKeys} code, such as {@code SceneKeys.TAB}). */
    boolean keyDown(int key);

    /** True on the tick a key went down ({@link SceneKeys} code). */
    boolean keyPressed(int key);

    /**
     * The text typed since the previous tick, as Unicode code points in the order they arrived:
     * keyboard characters after the player's layout, dead keys and Shift are applied, and text
     * an input method (IME) has committed, so any script can be entered. Uncommitted IME
     * composition is not reported, nor are control characters; read Enter, Escape and Backspace
     * with {@link #keyPressed}. Empty on most ticks. Text fields should use this rather than
     * mapping key codes to characters, which only works for one keyboard layout. Each call
     * within a tick returns the same text.
     */
    default String typedText() { return ""; }

    /**
     * True when this host can read the player's operating-system keyboard layout, so
     * {@link #keyCharacter} reports real characters. False in headless and test contexts, on hosts
     * without layout-aware key names, and while the platform names no keys: then let the player
     * choose a layout. A switch to another layout (Win+Space, Alt+Shift) shows up within about
     * half a second while the scene keeps asking, and at once when the window regains focus.
     */
    default boolean keyboardLayoutAvailable() { return false; }

    /**
     * The character {@code key} (a {@link SceneKeys} code: a physical key named by its US
     * position) types without Shift in the player's current keyboard layout, as a Unicode code
     * point: {@code 'q'} for {@code SceneKeys.A} on AZERTY, {@code 'ф'} on Russian. 0 when the
     * key types no single character (a non-printable key, a dead key the platform does not name)
     * or {@link #keyboardLayoutAvailable()} is false. Use it to draw an on-screen keyboard or to
     * pick practice keys that match the player's own keyboard, and tell a non-Latin layout apart
     * with {@link Character.UnicodeScript}; read what the player types with {@link #typedText()},
     * never from this. Within one tick every call sees the same layout. Cheap; never allocates.
     */
    default int keyCharacter(int key) { return 0; }

    /** Bounded write-only clipboard access. Contexts without a platform owner report unavailable. */
    default SceneClipboard clipboard() { return SceneClipboard.unavailable(); }

    /** Number of foreground losses during this visit, delivered before any subsequent presentation. */
    default long focusLossGeneration() { return 0; }
    /** Global personal chat preference, live after saving Engine Settings; scenes cannot change it. */
    default boolean censorMultiplayerProfanity() { return true; }

    /** Global personal receive/display opt-out for player chat, including Quick Chat. */
    default boolean multiplayerChatDisabled() { return false; }

    /**
     * Global widescreen HUD placement, live after saving Engine Settings: true when HUD content is
     * pinned to the screen edges, false (the default) when it stays inside the centred native
     * 320-pixel frame. Level overlays get the same frame from {@code LevelOverlayCanvas.hudOriginX()}.
     */
    default boolean hudEdgeAnchored() { return false; }

    /** The mouse, in logical screen pixels. */
    SceneMouse mouse();

    /** Image decoding: PNGs from the mod's files and art from the player's ROM. */
    SceneArt art();

    /** Base-game driver music/SFX and this mod's declared audio-manifest SFX. */
    SceneAudio audio();

    /** Finite ROM music with an audible sample clock, independent of scene update cadence. */
    default SceneMusic music() { throw new UnsupportedOperationException("Finite scene music unavailable"); }

    /** Explicit, bounded direct peer messaging owned by this scene visit. */
    default SceneNetwork network() { throw new UnsupportedOperationException("Scene networking unavailable"); }

    /** Launches stock gameplay runs from this scene, when the scene's entry allows it. */
    default SceneGameplay gameplay() { throw new UnsupportedOperationException("Gameplay launch unavailable"); }

    /** Small text files kept for this mod across sessions (saves, settings, high scores). */
    SceneStorage storage();

    /**
     * This mod's translatable text from its {@code i18n/} catalog, in the player's language and
     * following language changes while the scene is open. The same catalog as
     * {@code ModContext.messages()}; contexts without one return message IDs.
     */
    default com.openggf.mods.ModMessages messages() { return com.openggf.mods.ModMessageCatalog.none(ownerModId()); }

    /** Suspends this visit and launches an owned, registered mod act at the next frame boundary.
     * The same scene and context receive {@link ModScene#resume} when it exits. */
    default void startAct(ActLaunch launch) {
        throw new UnsupportedOperationException("Scene acts unavailable");
    }

    /**
     * Plays an owned {@link com.openggf.stageplay.StageplayCutscene} full-screen once the current
     * callback returns. While it plays this scene receives no {@code update} or {@code draw}; when it
     * ends the same scene and context receive {@link ModScene#stageplayEnded} exactly once, with
     * input reset and the driver music that was playing restored. With {@code skippable}, player 1's
     * Start skips it. A cutscene needing a ROM this scene cannot read ends at once as
     * {@link com.openggf.stageplay.StageplayCutscene.Outcome#FAILED}, so the story can continue.
     *
     * @throws IllegalArgumentException if another mod loaded {@code cutscene}
     * @throws IllegalStateException if the visit is not active, an act or cutscene is already pending,
     *                               or a run launched with {@link SceneGameplay#launchBehind} is still
     *                               playing behind this scene (wait for {@link ModScene#resumed})
     */
    default void playStageplay(com.openggf.stageplay.StageplayCutscene cutscene, boolean skippable) {
        throw new UnsupportedOperationException("Stageplay cutscenes unavailable");
    }

    /**
     * Fades out, closes the scene and starts {@code act} of {@code zone} in the running game
     * with this mod's patches active. Indices are the running game's zone registry indices, as a
     * title screen's start zone uses. Returns false, doing nothing, when the indices are out of
     * range or the host cannot start gameplay (headless or mid-transition). Gameplay returns
     * here when a frame controller requests the title
     * ({@link com.openggf.game.mode.GameplayFrameController#consumeTitleRequest()}).
     */
    default boolean startStockAct(int zone, int act) { return false; }

    /** The running stock session's game and team. */
    default SceneLaunch currentLaunch() { return null; }

    /**
     * Relaunches through the master title into {@code launch}'s game with its team for this
     * session only (the player's own settings are untouched), reopening this mod's startup scene
     * there. Use it to move between supplied games or to fix the team a mode needs. Returns
     * false, doing nothing, when that game's ROM is unavailable or the host is mid-transition.
     */
    default boolean relaunch(SceneLaunch launch) { return false; }

    /** Fades out and returns to the base game's own title screen. */
    void exitToGameTitle();

    /** Fades out and returns to the OpenGGF master title (game picker). */
    void exitToMasterTitle();
}
