package com.openggf.game.patch;

/** Launch incompatibility between valid controllers, outside either owner's fault boundary. */
public final class ControllerConflict extends IllegalArgumentException {
    private final String existing;
    private final String incoming;

    public ControllerConflict(String existing, String incoming) {
        super("Incompatible gameplay controllers: " + existing + " and " + incoming);
        this.existing = existing;
        this.incoming = incoming;
    }

    public String existing() { return existing; }
    public String incoming() { return incoming; }
}
