package com.openggf.editor;

import java.util.ServiceLoader;
import java.util.logging.Level;
import java.util.logging.Logger;

/** Finds the editor window chrome on the class path, if any. */
public final class EditorWindowChromes {
    private static final Logger LOGGER = Logger.getLogger(EditorWindowChromes.class.getName());

    private EditorWindowChromes() { }

    /** An external provider if one loads, otherwise the engine's built-in HUD. */
    public static EditorWindowChrome select(java.util.function.Supplier<EditorWindowChrome> builtIn) {
        EditorWindowChrome external = discover();
        return external != null ? external : builtIn.get();
    }

    /** The first provider that loads, or null; a broken provider is logged and skipped. */
    public static EditorWindowChrome discover() {
        var providers = ServiceLoader.load(EditorWindowChrome.class).iterator();
        while (true) {
            try {
                if (!providers.hasNext()) return null;
            } catch (java.util.ServiceConfigurationError failure) {
                LOGGER.log(Level.WARNING, "Editor window chrome lookup failed", failure);
                return null;
            }
            try {
                return providers.next();
            } catch (java.util.ServiceConfigurationError | RuntimeException | LinkageError failure) {
                LOGGER.log(Level.WARNING, "Editor window chrome failed to load", failure);
            }
        }
    }
}
