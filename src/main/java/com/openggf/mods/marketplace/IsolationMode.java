package com.openggf.mods.marketplace;

/**
 * Isolation execution class declared by catalog metadata.
 * Neither value grants legacy in-process {@code modstate.json} trust.
 */
public enum IsolationMode {
    /** Data/content package intended for isolated asset loading without creator bytecode. */
    ISOLATED_CONTENT,
    /** Code-bearing mod package intended exclusively for the isolated worker runtime. */
    ISOLATED_CODE;

    public static IsolationMode parse(String text) {
        if (text == null) {
            throw new IllegalArgumentException("isolationMode must not be null");
        }
        return switch (text) {
            case "ISOLATED_CONTENT" -> ISOLATED_CONTENT;
            case "ISOLATED_CODE" -> ISOLATED_CODE;
            default -> throw new IllegalArgumentException("Unsupported isolationMode: " + text);
        };
    }
}
