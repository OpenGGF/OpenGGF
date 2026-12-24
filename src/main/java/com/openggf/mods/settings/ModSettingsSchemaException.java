package com.openggf.mods.settings;

/** Checked rejection for a malformed or invalid declarative mod settings schema. */
public final class ModSettingsSchemaException extends Exception {
    public ModSettingsSchemaException(String message) {
        super(message);
    }

    public ModSettingsSchemaException(String message, Throwable cause) {
        super(message, cause);
    }
}
