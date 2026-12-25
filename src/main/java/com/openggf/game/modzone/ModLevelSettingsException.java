package com.openggf.game.modzone;

import java.util.Objects;

/**
 * Typed {@link IllegalArgumentException} describing why authored {@link ModLevelSettings} cannot
 * run on the selected host game. Keeps the public exception contract while allowing UI checks to
 * map known reasons directly to localized catalogue messages.
 */
public final class ModLevelSettingsException extends IllegalArgumentException {
    public enum Reason {
        RULES_UNSUPPORTED,
        WIND_REQUIRES_PRECIPITATION,
        RULE_UNSUPPORTED,
        BACKGROUND_UNSUPPORTED,
        WATER_UNSUPPORTED,
        SIDEKICKS_UNSUPPORTED,
        TEAM_UNSUPPORTED
    }

    private final Reason reason;
    private final ModLevelSettings.Rule rule;

    public ModLevelSettingsException(Reason reason, String message) {
        this(reason, null, message, null);
    }

    public ModLevelSettingsException(Reason reason, ModLevelSettings.Rule rule, String message) {
        this(reason, rule, message, null);
    }

    public ModLevelSettingsException(Reason reason, String message, Throwable cause) {
        this(reason, null, message, cause);
    }

    private ModLevelSettingsException(Reason reason, ModLevelSettings.Rule rule, String message, Throwable cause) {
        super(message, cause);
        this.reason = Objects.requireNonNull(reason, "reason");
        this.rule = rule;
    }

    public Reason reason() { return reason; }
    public ModLevelSettings.Rule rule() { return rule; }
}
