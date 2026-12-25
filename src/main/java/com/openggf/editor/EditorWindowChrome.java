package com.openggf.editor;

import com.openggf.control.InputHandler;

import java.util.List;

/**
 * Editor user interface drawn at window resolution around the integer-scaled game, supplied by
 * a separate editor build such as OpenGGF-Editor and discovered with {@link java.util.ServiceLoader}
 * (see {@link EditorWindowChromes}). Without an external provider, the engine uses its built-in
 * controller-first HUD. Engine-internal host extension, not creator API.
 *
 * <p>Lifecycle: {@link #init} once a GL context exists; for each displayed frame
 * {@link #setActive}, then {@link #gameViewport} before the game draws and {@link #render} after
 * the final display pass; {@link #close} at shutdown. Window input passes through the filters
 * before the engine sees it, and each editor tick reaches {@link #update} before the world
 * keyboard and mouse handler. All edits go through {@link Host#dispatch} or the controller, so
 * undo, persistence and validation are the engine's. Call the host from {@link #update}, not
 * {@link #render}: commands such as playtest switch game modes and load levels, which belongs in
 * the editor tick rather than after the frame's final display pass.
 */
public interface EditorWindowChrome extends AutoCloseable {
    /** What the engine offers a chrome. */
    interface Host {
        LevelEditorController controller();

        void dispatch(EditorInputHandler.Action action);

        /** Project, playtest and import commands, from the shared command catalogue. */
        List<EditorCommandPalette.HostCommand> commands();

        /** Shared directing workspace; null for hosts without Stageplay support. */
        default com.openggf.editor.stageplay.StageplayWorkspace stageplay() { return null; }

        /** Shared route tape workspace; null for hosts without route tape support. */
        default com.openggf.editor.route.RouteTapeWorkspace routeTapes() { return null; }

        /** Shared Sprite Studio; null for hosts without custom sprites. */
        default com.openggf.editor.sprite.SpriteStudioWorkspace spriteStudio() { return null; }

        /**
         * Writes recovery copies of everything unsaved and waits for them, before a fault in the frontend ends the
         * program. Returns false when unsaved work could not be kept.
         */
        default boolean rescue() { return true; }
    }

    /** Requires a current GL context; initialisation failures propagate to the engine. */
    void init(Host host, float framebufferScale) throws Exception;

    /** Called once per displayed frame; returns whether this chrome owns the editor frame. */
    boolean setActive(boolean editorFrame);

    boolean isActive();

    /** A frontend may present the shared form model natively while keeping edits with its owner. */
    default boolean handlesMenu(com.openggf.editor.project.EditorProjectMenu menu) { return false; }

    /**
     * Game viewport {@code {x, y, width, height}} in framebuffer pixels with OpenGL's bottom-left
     * origin; an empty array restores the engine's default layout; null leaves it unchanged.
     */
    int[] gameViewport(int windowWidth, int windowHeight, int framebufferWidth, int framebufferHeight,
                       int logicalWidth, int logicalHeight);

    /**
     * The part of the window the level view fills, asked for after {@link #gameViewport}; null draws the
     * level in the game viewport at its native size, as every other picture is.
     */
    default EditorCanvasNavigation.Frame canvas() { return null; }

    /** Draws over the finished game frame. */
    void render(int windowWidth, int windowHeight, int framebufferWidth, int framebufferHeight);

    // Window input filters: return true when the engine should also receive the event.

    default boolean mouseMove(double x, double y) { return true; }

    default boolean mouseButton(int button, int action) { return true; }

    default boolean scroll(double xOffset, double yOffset) { return true; }

    default boolean key(int key, int action, int mods) { return true; }

    default boolean character(int codepoint) { return true; }

    /** Active frontends retain their native text widgets unless a host field already owns input. */
    default boolean preedit(com.openggf.platform.text.Composition composition) { return !isActive(); }

    default void focus(boolean focused) { }

    /** One editor tick before world editing input; true when the chrome owned the whole tick. */
    default boolean update(InputHandler input) { return false; }

    /** Shows the stamps to choose from; false when this chrome has no page for them. */
    default boolean showStamps() { return false; }

    /** The computer's own windows for finding files; null leaves that to the engine's pages. */
    default FileDialogs fileDialogs() { return null; }

    /** Shows the whole level at once; false when this chrome has no page for it. */
    default boolean showOverview() { return false; }

    /** Commit any edit in progress, e.g. before undo or save. */
    default void finishPendingEdits() { }

    /** True when the chrome runs page-aware welcome/autosave ticks inside {@link #update}. */
    default boolean ownsWelcomeTick() { return false; }

    /** True while a drawing or painting stroke is in progress so autosave waits for release. */
    default boolean isStroking() { return false; }

    /**
     * True when the chrome reads the gamepads itself; while it is active the engine's Genesis and
     * menu mappings, debug buttons and rewind then see a neutral pad.
     */
    default boolean ownsGamepads() { return false; }

    @Override
    void close();
}
