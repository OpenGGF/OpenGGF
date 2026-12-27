package com.openggf.io;

import java.io.IOException;

/**
 * Typed {@link IOException} thrown when an archive, asset, entry list, or audio decode exceeds
 * {@link ModInputLimits}. Allows UI and import callers to distinguish size/budget limits from
 * damaged files without inspecting exception message text.
 */
public final class ModLimitExceededException extends IOException {
    public ModLimitExceededException(String message) {
        super(message);
    }

    public ModLimitExceededException(String message, Throwable cause) {
        super(message, cause);
    }
}
