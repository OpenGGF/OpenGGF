package com.openggf.isolation.multiplayer;

/**
 * Supported restricted multiplayer input topologies.
 *
 * <p>Neither mode assumes client determinism, lockstep simulation, or game-state synchronization,
 * and neither mode transfers saves, scores, results, or arbitrary mod bytes.
 */
public enum MultiplayerMode {
    /**
     * Guest acts purely as a remote second controller for the host's local co-op session.
     * Only the guest sends logical button masks; the host polls Player 2's mask locally.
     */
    REMOTE_SECOND_CONTROLLER((byte) 0x01),

    /**
     * Both hosts run independently isolated sessions on the same {@link ContentHash} and
     * exchange host-sampled logical button masks bidirectionally.
     */
    MIRRORED_INPUT((byte) 0x02);

    private final byte wireCode;

    MultiplayerMode(byte wireCode) {
        this.wireCode = wireCode;
    }

    public byte wireCode() {
        return wireCode;
    }

    public static MultiplayerMode fromWireCode(byte code) {
        for (MultiplayerMode mode : values()) {
            if (mode.wireCode == code) {
                return mode;
            }
        }
        throw new IllegalArgumentException("Unknown multiplayer mode wire code: 0x"
                + Integer.toHexString(code & 0xFF));
    }
}
