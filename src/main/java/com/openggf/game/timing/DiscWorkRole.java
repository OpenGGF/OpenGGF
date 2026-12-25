package com.openggf.game.timing;

/** A disc operation and the service that publishes its prepared continuation. */
public enum DiscWorkRole {
    RUN_MMD("RunMMD", HardwareServiceBoundary.DISC_PROGRAM_ENTRY),
    STREAM_START("StreamStart", HardwareServiceBoundary.DISC_DATA_READY),
    FILE_READ("FileRead", HardwareServiceBoundary.DISC_DATA_READY);

    private final String wireIdentity;
    private final HardwareServiceBoundary boundary;

    DiscWorkRole(String wireIdentity, HardwareServiceBoundary boundary) {
        this.wireIdentity = wireIdentity;
        this.boundary = boundary;
    }

    public String wireIdentity() {
        return wireIdentity;
    }

    static DiscWorkRole fromIdentity(String identity) {
        for (DiscWorkRole role : values()) {
            if (role.wireIdentity.equals(identity)) return role;
        }
        throw new IllegalArgumentException("Unknown disc work role: " + identity);
    }

    public HardwareServiceBoundary boundary() {
        return boundary;
    }
}
