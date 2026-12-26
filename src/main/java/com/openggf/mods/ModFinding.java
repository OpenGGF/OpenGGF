package com.openggf.mods;

import java.util.Objects;
import java.util.regex.Pattern;

/** Stable, renderable diagnostic produced while discovering a mod. */
public record ModFinding(ModFindingSeverity severity, String code, String message,
                         String assetPath) {
    static final Pattern UPPER_SNAKE_CODE = Pattern.compile("[A-Z][A-Z0-9]*(?:_[A-Z0-9]+)*");

    public ModFinding {
        Objects.requireNonNull(severity, "severity");
        Objects.requireNonNull(code, "code");
        Objects.requireNonNull(message, "message");
        if (message.isBlank()) {
            throw new IllegalArgumentException("Finding message must not be blank");
        }
        if (!UPPER_SNAKE_CODE.matcher(code).matches()) {
            throw new IllegalArgumentException("Finding code must be uppercase snake case: " + code);
        }
    }
}
