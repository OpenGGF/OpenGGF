package com.openggf.isolation.multiplayer;

/**
 * Deterministic rejection and disconnect reasons for restricted multiplayer sessions.
 */
public enum MultiplayerRejectionReason {
    /** Peer failed pre-paired cryptographic authentication (dropped silently without wire reply). */
    AUTHENTICATION_FAILED((byte) 0x01),
    /** Invitation TTL elapsed before handshake completed. */
    INVITATION_EXPIRED((byte) 0x02),
    /** Invitation was revoked or already consumed by an earlier peer. */
    INVITATION_REVOKED((byte) 0x03),
    /** Session identifier did not match the active invitation. */
    SESSION_MISMATCH((byte) 0x04),
    /** Content hash did not match the host's active session content hash. */
    CONTENT_HASH_MISMATCH((byte) 0x05),
    /** Requested multiplayer mode did not match the host's session mode. */
    MODE_MISMATCH((byte) 0x06),
    /** Handshake nonce or packet sequence replay detected. */
    REPLAY_DETECTED((byte) 0x07),
    /** Host already has a pending or connected second player. */
    SESSION_BUSY((byte) 0x08),
    /** Host user explicitly denied the join request. */
    CONSENT_DENIED((byte) 0x09),
    /** Host user did not approve the join request before the consent deadline. */
    CONSENT_TIMEOUT((byte) 0x0A),
    /** Malformed framing, unexpected message type, non-zero reserved bits, or GCM tag failure. */
    PROTOCOL_VIOLATION((byte) 0x0B),
    /** Peer exceeded bounded inbound frame or connection rate limits. */
    FLOOD_LIMIT_EXCEEDED((byte) 0x0C),
    /** Peer failed to send valid traffic or keepalive before the idle deadline. */
    IDLE_TIMEOUT((byte) 0x0D),
    /** Host shut down or disconnected the peer. */
    HOST_SHUTDOWN((byte) 0x0E),
    /** Remote peer closed the session cleanly or dropped the transport. */
    PEER_DISCONNECTED((byte) 0x0F),
    /** Maximum frame count for a single session was reached. */
    SESSION_LIMIT_REACHED((byte) 0x10);

    private final byte wireCode;

    MultiplayerRejectionReason(byte wireCode) {
        this.wireCode = wireCode;
    }

    public byte wireCode() {
        return wireCode;
    }

    public static MultiplayerRejectionReason fromWireCode(byte code) {
        for (MultiplayerRejectionReason reason : values()) {
            if (reason.wireCode == code) {
                return reason;
            }
        }
        return PROTOCOL_VIOLATION;
    }
}
