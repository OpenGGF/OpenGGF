package com.openggf.isolation.multiplayer;

import java.io.IOException;
import java.util.Objects;

/**
 * Thrown when a restricted multiplayer connection is rejected by policy, consent, or verification.
 */
public final class MultiplayerRejectedException extends IOException {
    private static final long serialVersionUID = 1L;
    private final MultiplayerRejectionReason reason;

    public MultiplayerRejectedException(MultiplayerRejectionReason reason, String message) {
        super(Objects.requireNonNull(message, "message"));
        this.reason = Objects.requireNonNull(reason, "reason");
    }

    public MultiplayerRejectionReason reason() {
        return reason;
    }
}
