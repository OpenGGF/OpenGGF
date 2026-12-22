package com.openggf.mods.scene.host;

import com.openggf.platform.HostWindow;

/**
 * Engine-internal port behind {@code SceneContext.keyCharacter}: the platform's name for a
 * printable key in the active operating-system keyboard layout. The desktop host supplies
 * {@link #forWindow}; headless runs, tests and hosts without a layout-aware key-name call
 * keep {@link #unavailable()}, and scenes then fall back to a layout the player chooses.
 */
public interface SceneKeyNames {
    /** False when this host cannot name keys at all. */
    boolean available();

    /**
     * The text {@code key} (a GLFW/SceneKeys key code for a US position) types without modifiers
     * in the current layout, or null. Called only on the thread that installed the port.
     */
    String keyName(int key);

    static SceneKeyNames forWindow(HostWindow window) {
        if (!window.namesKeys()) return unavailable();
        return new SceneKeyNames() {
            @Override public boolean available() { return true; }
            @Override public String keyName(int key) { return window.keyName(key); }
        };
    }

    /** The port for hosts that cannot read the keyboard layout. */
    static SceneKeyNames unavailable() {
        return Unavailable.INSTANCE;
    }

    /** The real "no layout" implementation: no key has a name. */
    enum Unavailable implements SceneKeyNames {
        INSTANCE;

        @Override public boolean available() { return false; }

        @Override public String keyName(int key) { return null; }
    }
}
