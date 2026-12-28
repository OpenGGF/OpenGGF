package com.openggf.isolation.multiplayer;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Objects;

/**
 * Explicit out-of-band pre-paired invitation for a single two-player restricted multiplayer
 * session.
 *
 * <p>Carries a random 128-bit session identifier, a random 256-bit pre-shared key, the bound
 * {@link ContentHash}, {@link MultiplayerMode}, host endpoint, and expiration timestamp.
 * {@link #toString()} intentionally redacts the secret key material.
 */
public final class MultiplayerInvitation {
    public static final int PROTOCOL_VERSION = WireProtocol.PROTOCOL_VERSION;
    public static final int SESSION_ID_BYTES = WireProtocol.SESSION_ID_BYTES;
    public static final int SHARED_KEY_BYTES = MultiplayerCrypto.KEY_BYTES;
    public static final String TOKEN_PREFIX = "ogmp" + PROTOCOL_VERSION + ".";

    private static final int MAX_HOST_LENGTH = 253;
    private static final int FIXED_HEADER_BYTES =
            1 + SESSION_ID_BYTES + SHARED_KEY_BYTES + ContentHash.BYTE_LENGTH + 1 + 8 + 2 + 2;
    private static final int MAX_RAW_PAYLOAD_BYTES = FIXED_HEADER_BYTES + MAX_HOST_LENGTH;
    private static final int MAX_TOKEN_LENGTH = TOKEN_PREFIX.length() + ((MAX_RAW_PAYLOAD_BYTES * 4) / 3) + 8;
    private static final HexFormat HEX = HexFormat.of();

    private final int protocolVersion;
    private final byte[] sessionId;
    private final byte[] sharedKey;
    private final ContentHash contentHash;
    private final MultiplayerMode mode;
    private final String hostAddress;
    private final int port;
    private final Instant expiresAt;
    private volatile boolean destroyed;

    private MultiplayerInvitation(
            int protocolVersion,
            byte[] sessionId,
            byte[] sharedKey,
            ContentHash contentHash,
            MultiplayerMode mode,
            String hostAddress,
            int port,
            Instant expiresAt) {
        this.protocolVersion = protocolVersion;
        this.sessionId = sessionId;
        this.sharedKey = sharedKey;
        this.contentHash = contentHash;
        this.mode = mode;
        this.hostAddress = hostAddress;
        this.port = port;
        this.expiresAt = expiresAt;
    }

    static MultiplayerInvitation createFresh(
            ContentHash contentHash,
            MultiplayerMode mode,
            String hostAddress,
            int port,
            Instant expiresAt) {
        Objects.requireNonNull(contentHash, "contentHash");
        Objects.requireNonNull(mode, "mode");
        Objects.requireNonNull(expiresAt, "expiresAt");
        String validatedHost = validateHostAddress(hostAddress);
        validatePort(port);
        byte[] sessionId = MultiplayerCrypto.randomBytes(SESSION_ID_BYTES);
        byte[] sharedKey = MultiplayerCrypto.randomBytes(SHARED_KEY_BYTES);
        return new MultiplayerInvitation(
                PROTOCOL_VERSION,
                sessionId,
                sharedKey,
                contentHash,
                mode,
                validatedHost,
                port,
                expiresAt);
    }

    /** Parses an out-of-band {@code ogmp2.<base64url>} invitation token. */
    public static MultiplayerInvitation parseToken(String token) {
        Objects.requireNonNull(token, "token");
        String trimmed = token.trim();
        if (!trimmed.startsWith(TOKEN_PREFIX)) {
            throw new IllegalArgumentException("Invitation token must start with '" + TOKEN_PREFIX + "'");
        }
        if (trimmed.length() > MAX_TOKEN_LENGTH) {
            throw new IllegalArgumentException("Invitation token exceeds maximum length");
        }
        String encoded = trimmed.substring(TOKEN_PREFIX.length());
        byte[] raw = Base64.getUrlDecoder().decode(encoded);
        if (raw.length < FIXED_HEADER_BYTES + 1 || raw.length > MAX_RAW_PAYLOAD_BYTES) {
            throw new IllegalArgumentException("Invitation payload length out of bounds: " + raw.length);
        }
        ByteBuffer buf = ByteBuffer.wrap(raw);
        int version = buf.get() & 0xFF;
        if (version != PROTOCOL_VERSION) {
            throw new IllegalArgumentException("Unsupported invitation protocol version: " + version);
        }
        byte[] sessionId = new byte[SESSION_ID_BYTES];
        buf.get(sessionId);
        byte[] sharedKey = new byte[SHARED_KEY_BYTES];
        buf.get(sharedKey);
        byte[] hashBytes = new byte[ContentHash.BYTE_LENGTH];
        buf.get(hashBytes);
        ContentHash contentHash = ContentHash.ofBytes(hashBytes);
        MultiplayerMode mode = MultiplayerMode.fromWireCode(buf.get());
        long expiresEpochMillis = buf.getLong();
        int port = buf.getShort() & 0xFFFF;
        validatePort(port);
        int hostLen = buf.getShort() & 0xFFFF;
        if (hostLen < 1 || hostLen > MAX_HOST_LENGTH || buf.remaining() != hostLen) {
            MultiplayerCrypto.zeroize(sharedKey);
            throw new IllegalArgumentException("Malformed host length in invitation token");
        }
        byte[] hostBytes = new byte[hostLen];
        buf.get(hostBytes);
        String host = validateHostAddress(new String(hostBytes, StandardCharsets.UTF_8));
        return new MultiplayerInvitation(
                version,
                sessionId,
                sharedKey,
                contentHash,
                mode,
                host,
                port,
                Instant.ofEpochMilli(expiresEpochMillis));
    }

    /**
     * Encodes this invitation as an explicit out-of-band token string for the user to share with
     * one trusted peer.
     */
    public String toToken() {
        byte[] keyCopy = copySharedKey();
        try {
            byte[] hostBytes = hostAddress.getBytes(StandardCharsets.UTF_8);
            ByteBuffer buf = ByteBuffer.allocate(FIXED_HEADER_BYTES + hostBytes.length);
            buf.put((byte) protocolVersion);
            buf.put(sessionId);
            buf.put(keyCopy);
            buf.put(contentHash.toByteArray());
            buf.put(mode.wireCode());
            buf.putLong(expiresAt.toEpochMilli());
            buf.putShort((short) port);
            buf.putShort((short) hostBytes.length);
            buf.put(hostBytes);
            return TOKEN_PREFIX + Base64.getUrlEncoder().withoutPadding().encodeToString(buf.array());
        } finally {
            MultiplayerCrypto.zeroize(keyCopy);
        }
    }

    public int protocolVersion() {
        return protocolVersion;
    }

    public byte[] sessionId() {
        return sessionId.clone();
    }

    public String sessionIdHex() {
        return HEX.formatHex(sessionId);
    }

    public ContentHash contentHash() {
        return contentHash;
    }

    public MultiplayerMode mode() {
        return mode;
    }

    public String hostAddress() {
        return hostAddress;
    }

    public int port() {
        return port;
    }

    public Instant expiresAt() {
        return expiresAt;
    }

    public boolean isExpired(Instant now) {
        Objects.requireNonNull(now, "now");
        return !now.isBefore(expiresAt);
    }

    /** Scrubs the in-memory pre-shared key bytes so this invitation instance can no longer be used. */
    public void destroyKey() {
        synchronized (this) {
            destroyed = true;
            MultiplayerCrypto.zeroize(sharedKey);
        }
    }

    public boolean isDestroyed() {
        return destroyed;
    }

    byte[] copySharedKey() {
        synchronized (this) {
            if (destroyed) {
                throw new IllegalStateException("Invitation secret key has been destroyed");
            }
            return sharedKey.clone();
        }
    }

    private static String validateHostAddress(String hostAddress) {
        Objects.requireNonNull(hostAddress, "hostAddress");
        String trimmed = hostAddress.trim();
        if (trimmed.isEmpty() || trimmed.length() > MAX_HOST_LENGTH) {
            throw new IllegalArgumentException("Host address length out of bounds");
        }
        for (int i = 0; i < trimmed.length(); i++) {
            char c = trimmed.charAt(i);
            if (c <= 0x20 || c >= 0x7F) {
                throw new IllegalArgumentException("Host address contains invalid control or non-ASCII character");
            }
        }
        return trimmed;
    }

    private static void validatePort(int port) {
        if (port < 1 || port > 65535) {
            throw new IllegalArgumentException("Port out of range: " + port);
        }
    }

    @Override
    public String toString() {
        return "MultiplayerInvitation[session=" + sessionIdHex().substring(0, 8)
                + "..., mode=" + mode
                + ", host=" + hostAddress + ":" + port
                + ", contentHash=" + contentHash.shortHex() + "..."
                + ", expiresAt=" + expiresAt
                + ", destroyed=" + destroyed + "]";
    }
}
