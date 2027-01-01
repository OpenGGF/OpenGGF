package com.openggf.platform;

import com.openggf.platform.text.Composition;

import java.util.List;
import java.util.function.Supplier;

/** Window operations and events are confined to the engine thread. */
public interface HostWindow extends AutoCloseable {
    record Size(int width, int height) { }
    /** Non-drawable display edges in framebuffer pixels, independent of system gestures. */
    record DisplayEdges(int left, int top, int right, int bottom) { }

    /** Automatic controls and menus also leave room for navigation gestures. */
    record Insets(int left, int top, int right, int bottom, DisplayEdges display) {
        public static final Insets NONE = new Insets(0, 0, 0, 0);

        public Insets(int left, int top, int right, int bottom) {
            this(left, top, right, bottom, new DisplayEdges(left, top, right, bottom));
        }
    }
    /**
     * A refresh of zero is unknown. The presentation ceiling only caps Auto rendering:
     * a host that cannot tell which output holds the window reports the fastest one there,
     * and its preferred monitor as the placement refresh.
     */
    record Output(long epoch, double refreshHz, double presentationCeilingHz, double placementRefreshHz) {
        public Output(long epoch, double refreshHz) { this(epoch, refreshHz, refreshHz, refreshHz); }
    }
    record TextViewport(int x, int y, int width, int height, int logicalWidth, int logicalHeight) { }
    enum TouchAction { DOWN, MOVE, UP, CANCEL }
    enum Lifecycle { SURFACE_LOST, SURFACE_REGAINED, PAUSE, RESUME, CONTEXT_LOST }

    interface TextInput {
        default void editing(boolean active) { }
        void reset();
        void caretRectangle(int x, int y, int width, int height);
    }

    interface Events {
        default void filesDropped(List<String> paths) { }
        default void pointerMoved(double x, double y) { }
        default void pointerButton(int button, int action) { }
        default void scroll(double x, double y) { }
        default void resized(int width, int height) { }
        default void exitRequested() { }
        default void backRequested() { }
        default void focused(boolean focused) { }
        default void iconified(boolean iconified) { }
        default void key(int key, int action, int modifiers) { }
        default void character(int codepoint) { }
        default void composition(Composition composition) { }
        default void malformedComposition() { }
        /** True when the contact belongs to an on-screen game control. */
        default boolean touch(int pointerId, TouchAction action, double x, double y) { return false; }
        default void lifecycle(Lifecycle event) { }
    }

    Size size();
    Size framebufferSize();
    /** Physical display density for touch geometry, or zero when the host cannot report it. */
    default double pixelsPerMillimetre() { return 0; }
    default boolean edgeToEdge() { return false; }
    default Insets safeArea() { return Insets.NONE; }
    default Output output() { return new Output(0, 0); }
    /** Requests a panel rate matching simulation, typically 50 or 60 Hz. */
    default void requestFrameRate(double hz) { }
    default void show() { }
    /** Whether the shown window has a visible desktop display. Offscreen hosts default to false. */
    default boolean visibleOnDisplay() { return false; }
    /** Dispatch queued events, even during suspension. A regained surface must be current before dispatch. */
    void pollEvents();
    /** Park the engine thread while suspended until a lifecycle or exit event arrives. */
    default void waitWhileSuspended() {
        try {
            Thread.sleep(16);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
    void swapBuffers();
    default void swapInterval(int interval) { }
    boolean shouldClose();
    void requestExit();
    default boolean focused() { return true; }
    default boolean iconified() { return false; }
    /** False when this host cannot read the active keyboard layout. */
    default boolean namesKeys() { return false; }
    /** The text an engine key code types without modifiers in the current layout, or null. */
    default String keyName(int key) { return null; }
    default String readClipboard() { return null; }
    default boolean writeClipboard(String text) { return false; }
    default TextInput textInput(Supplier<TextViewport> viewport) { return new TextInput() {
        public void reset() { }
        public void caretRectangle(int x, int y, int width, int height) { }
    }; }
    default boolean supportsWindowManagement() { return false; }
    default boolean applyDisplayMode(String mode) { return false; }
    default boolean windowed() { return false; }
    default Size availableSize() { return new Size(0, 0); }
    default Size availableClientSize() { return availableSize(); }
    default boolean maximized() { return true; }
    default void resize(int width, int height) { }
    default void sizeLimits(int width, int height) { }
    default void aspectRatio(int numerator, int denominator) { }
    @Override void close();
}
