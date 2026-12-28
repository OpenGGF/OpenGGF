package com.openggf.isolation.multiplayer;

import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.Arrays;

/**
 * Fixed-schema binary framing for restricted multiplayer.
 *
 * <p>There are no variable-length payloads, strings, paths, identities, or generic RPCs on the
 * wire. Every handshake message and encrypted frame has an exact expected byte length enforced
 * before decryption or state mutation.
 */
final class WireProtocol {
    static final byte[] MAGIC = { 'O', 'G', 'M', 'P' };
    static final int PROTOCOL_VERSION = 2;
    static final String DOMAIN = "openggf-iso-mp-v" + PROTOCOL_VERSION;
    static final int SESSION_ID_BYTES = 16;

    static final byte MSG_CLIENT_HELLO = 0x01;
    static final byte MSG_SERVER_ACCEPT = 0x02;
    static final byte MSG_SERVER_REJECT = 0x03;

    static final byte FRAME_INPUT_STATE = 0x10;
    static final byte FRAME_KEEPALIVE = 0x11;
    static final byte FRAME_GOODBYE = 0x12;

    static final int CLIENT_HELLO_BYTES =
            MAGIC.length + 1 + 1 + SESSION_ID_BYTES + ContentHash.BYTE_LENGTH + 1
                    + MultiplayerCrypto.NONCE_BYTES + MultiplayerCrypto.HMAC_BYTES;
    static final int SERVER_HELLO_BYTES =
            MAGIC.length + 1 + 1 + 1 + MultiplayerCrypto.NONCE_BYTES + MultiplayerCrypto.HMAC_BYTES;

    static final int FRAME_HEADER_BYTES = 1 + 8 + 2;
    static final int INPUT_PLAINTEXT_BYTES = 2;
    static final int KEEPALIVE_PLAINTEXT_BYTES = 0;
    static final int GOODBYE_PLAINTEXT_BYTES = 1;

    static final int MAX_CIPHERTEXT_BYTES = INPUT_PLAINTEXT_BYTES + MultiplayerCrypto.GCM_TAG_BYTES;

    private static final byte[] CLIENT_HELLO_MAC_DOMAIN =
            (DOMAIN + "-client-hello").getBytes(StandardCharsets.US_ASCII);
    private static final byte[] SERVER_HELLO_MAC_DOMAIN =
            (DOMAIN + "-server-hello").getBytes(StandardCharsets.US_ASCII);

    private WireProtocol() {
    }

    record ClientHello(
            byte[] sessionId,
            ContentHash contentHash,
            byte modeWireCode,
            byte[] guestNonce,
            byte[] mac) {
    }

    record ServerHello(
            byte msgType,
            byte statusCode,
            byte[] hostNonce,
            byte[] mac) {
    }

    record DecryptedFrame(
            byte frameType,
            long sequence,
            int mask,
            byte goodbyeReasonCode) {
    }

    static byte[] encodeClientHello(
            byte[] sharedKey,
            byte[] sessionId,
            ContentHash contentHash,
            MultiplayerMode mode,
            byte[] guestNonce) {
        byte[] hashBytes = contentHash.toByteArray();
        byte modeByte = mode.wireCode();
        byte[] mac = computeClientHelloMac(sharedKey, sessionId, hashBytes, modeByte, guestNonce);

        ByteBuffer buf = ByteBuffer.allocate(CLIENT_HELLO_BYTES);
        buf.put(MAGIC);
        buf.put((byte) PROTOCOL_VERSION);
        buf.put(MSG_CLIENT_HELLO);
        buf.put(sessionId);
        buf.put(hashBytes);
        buf.put(modeByte);
        buf.put(guestNonce);
        buf.put(mac);
        return buf.array();
    }

    static ClientHello readClientHello(InputStream in) throws IOException {
        byte[] raw = readExact(in, CLIENT_HELLO_BYTES);
        ByteBuffer buf = ByteBuffer.wrap(raw);
        verifyMagicAndVersion(buf);
        byte msgType = buf.get();
        if (msgType != MSG_CLIENT_HELLO) {
            throw new MultiplayerRejectedException(
                    MultiplayerRejectionReason.PROTOCOL_VIOLATION,
                    "Unexpected handshake message type: 0x" + Integer.toHexString(msgType & 0xFF));
        }
        byte[] sessionId = new byte[SESSION_ID_BYTES];
        buf.get(sessionId);
        byte[] hashBytes = new byte[ContentHash.BYTE_LENGTH];
        buf.get(hashBytes);
        byte modeWireCode = buf.get();
        byte[] guestNonce = new byte[MultiplayerCrypto.NONCE_BYTES];
        buf.get(guestNonce);
        byte[] mac = new byte[MultiplayerCrypto.HMAC_BYTES];
        buf.get(mac);
        return new ClientHello(sessionId, ContentHash.ofBytes(hashBytes), modeWireCode, guestNonce, mac);
    }

    static byte[] computeClientHelloMac(
            byte[] sharedKey,
            byte[] sessionId,
            byte[] contentHashBytes,
            byte modeWireCode,
            byte[] guestNonce) {
        return MultiplayerCrypto.hmacSha256(
                sharedKey,
                CLIENT_HELLO_MAC_DOMAIN,
                new byte[] { (byte) PROTOCOL_VERSION },
                sessionId,
                contentHashBytes,
                new byte[] { modeWireCode },
                guestNonce);
    }

    static byte[] encodeServerHello(
            byte[] sharedKey,
            byte msgType,
            byte statusCode,
            byte[] sessionId,
            byte[] contentHashBytes,
            byte modeWireCode,
            byte[] guestNonce,
            byte[] hostNonce) {
        byte[] mac = computeServerHelloMac(
                sharedKey,
                msgType,
                statusCode,
                sessionId,
                contentHashBytes,
                modeWireCode,
                guestNonce,
                hostNonce);

        ByteBuffer buf = ByteBuffer.allocate(SERVER_HELLO_BYTES);
        buf.put(MAGIC);
        buf.put((byte) PROTOCOL_VERSION);
        buf.put(msgType);
        buf.put(statusCode);
        buf.put(hostNonce);
        buf.put(mac);
        return buf.array();
    }

    static ServerHello readServerHello(InputStream in) throws IOException {
        byte[] raw = readExact(in, SERVER_HELLO_BYTES);
        ByteBuffer buf = ByteBuffer.wrap(raw);
        verifyMagicAndVersion(buf);
        byte msgType = buf.get();
        if (msgType != MSG_SERVER_ACCEPT && msgType != MSG_SERVER_REJECT) {
            throw new MultiplayerRejectedException(
                    MultiplayerRejectionReason.PROTOCOL_VIOLATION,
                    "Unexpected server hello type: 0x" + Integer.toHexString(msgType & 0xFF));
        }
        byte statusCode = buf.get();
        byte[] hostNonce = new byte[MultiplayerCrypto.NONCE_BYTES];
        buf.get(hostNonce);
        byte[] mac = new byte[MultiplayerCrypto.HMAC_BYTES];
        buf.get(mac);
        return new ServerHello(msgType, statusCode, hostNonce, mac);
    }

    static byte[] computeServerHelloMac(
            byte[] sharedKey,
            byte msgType,
            byte statusCode,
            byte[] sessionId,
            byte[] contentHashBytes,
            byte modeWireCode,
            byte[] guestNonce,
            byte[] hostNonce) {
        return MultiplayerCrypto.hmacSha256(
                sharedKey,
                SERVER_HELLO_MAC_DOMAIN,
                new byte[] { (byte) PROTOCOL_VERSION, msgType, statusCode },
                sessionId,
                contentHashBytes,
                new byte[] { modeWireCode },
                guestNonce,
                hostNonce);
    }

    static void writeEncryptedFrame(
            OutputStream out,
            byte[] key,
            byte[] ivSalt,
            byte[] sessionId,
            byte[] contentHashBytes,
            byte frameType,
            long sequence,
            byte[] plaintext) throws IOException, GeneralSecurityException {
        int expectedPlainLen = expectedPlaintextLength(frameType);
        if (plaintext.length != expectedPlainLen) {
            throw new IllegalArgumentException("Unexpected plaintext length for frame type");
        }
        byte[] aad = buildFrameAad(sessionId, contentHashBytes, frameType, sequence);
        byte[] ciphertext = MultiplayerCrypto.encryptGcm(key, ivSalt, sequence, aad, plaintext);

        ByteBuffer wire = ByteBuffer.allocate(FRAME_HEADER_BYTES + ciphertext.length);
        wire.put(frameType);
        wire.putLong(sequence);
        wire.putShort((short) ciphertext.length);
        wire.put(ciphertext);
        out.write(wire.array());
        out.flush();
    }

    static DecryptedFrame readEncryptedFrame(
            InputStream in,
            byte[] key,
            byte[] ivSalt,
            byte[] sessionId,
            byte[] contentHashBytes,
            long lastAcceptedSeq,
            int maxSequenceGap,
            long maxSessionFrames) throws IOException {
        byte[] header = readExact(in, FRAME_HEADER_BYTES);
        ByteBuffer hdrBuf = ByteBuffer.wrap(header);
        byte frameType = hdrBuf.get();
        long sequence = hdrBuf.getLong();
        int cipherLen = hdrBuf.getShort() & 0xFFFF;

        int expectedPlainLen = expectedPlaintextLengthOrInvalid(frameType);
        if (expectedPlainLen < 0) {
            throw new MultiplayerRejectedException(
                    MultiplayerRejectionReason.PROTOCOL_VIOLATION,
                    "Unknown frame type: 0x" + Integer.toHexString(frameType & 0xFF));
        }
        int expectedCipherLen = expectedPlainLen + MultiplayerCrypto.GCM_TAG_BYTES;
        if (cipherLen != expectedCipherLen || cipherLen > MAX_CIPHERTEXT_BYTES) {
            throw new MultiplayerRejectedException(
                    MultiplayerRejectionReason.PROTOCOL_VIOLATION,
                    "Invalid encrypted frame length: " + cipherLen);
        }
        if (sequence <= 0 || sequence <= lastAcceptedSeq) {
            throw new MultiplayerRejectedException(
                    MultiplayerRejectionReason.REPLAY_DETECTED,
                    "Non-monotonic or replayed sequence: " + sequence + " <= " + lastAcceptedSeq);
        }
        if (sequence - lastAcceptedSeq > maxSequenceGap) {
            throw new MultiplayerRejectedException(
                    MultiplayerRejectionReason.PROTOCOL_VIOLATION,
                    "Sequence gap exceeded: " + (sequence - lastAcceptedSeq));
        }
        if (sequence > maxSessionFrames) {
            throw new MultiplayerRejectedException(
                    MultiplayerRejectionReason.SESSION_LIMIT_REACHED,
                    "Session frame limit exceeded: " + sequence);
        }

        byte[] ciphertext = readExact(in, cipherLen);
        byte[] aad = buildFrameAad(sessionId, contentHashBytes, frameType, sequence);
        byte[] plaintext;
        try {
            plaintext = MultiplayerCrypto.decryptGcm(key, ivSalt, sequence, aad, ciphertext);
        } catch (GeneralSecurityException e) {
            throw new MultiplayerRejectedException(
                    MultiplayerRejectionReason.PROTOCOL_VIOLATION,
                    "Frame authentication failed");
        }

        if (plaintext.length != expectedPlainLen) {
            throw new MultiplayerRejectedException(
                    MultiplayerRejectionReason.PROTOCOL_VIOLATION,
                    "Decrypted frame length mismatch");
        }
        return switch (frameType) {
            case FRAME_INPUT_STATE -> {
                // The low byte keeps Start at bit 7. Only X/Y/Z occupy the high byte.
                int mask = Byte.toUnsignedInt(plaintext[0]) | (Byte.toUnsignedInt(plaintext[1]) << 8);
                if (!LogicalControllerMask.isValid(mask)) {
                    throw new MultiplayerRejectedException(
                            MultiplayerRejectionReason.PROTOCOL_VIOLATION,
                            "Non-zero reserved bits in input frame");
                }
                yield new DecryptedFrame(frameType, sequence, mask, (byte) 0);
            }
            case FRAME_KEEPALIVE -> new DecryptedFrame(frameType, sequence, LogicalControllerMask.NEUTRAL, (byte) 0);
            case FRAME_GOODBYE -> new DecryptedFrame(frameType, sequence, LogicalControllerMask.NEUTRAL, plaintext[0]);
            default -> throw new MultiplayerRejectedException(
                    MultiplayerRejectionReason.PROTOCOL_VIOLATION,
                    "Unknown frame type");
        };
    }

    static byte[] buildFrameAad(byte[] sessionId, byte[] contentHashBytes, byte frameType, long sequence) {
        ByteBuffer aad = ByteBuffer.allocate(SESSION_ID_BYTES + ContentHash.BYTE_LENGTH + 1 + 8);
        aad.put(sessionId);
        aad.put(contentHashBytes);
        aad.put(frameType);
        aad.putLong(sequence);
        return aad.array();
    }

    static byte[] readExact(InputStream in, int length) throws IOException {
        byte[] buf = new byte[length];
        int offset = 0;
        while (offset < length) {
            int n = in.read(buf, offset, length - offset);
            if (n < 0) {
                throw new EOFException("Peer closed stream mid-frame");
            }
            offset += n;
        }
        return buf;
    }

    private static void verifyMagicAndVersion(ByteBuffer buf) throws MultiplayerRejectedException {
        byte[] magic = new byte[MAGIC.length];
        buf.get(magic);
        if (!Arrays.equals(MAGIC, magic)) {
            throw new MultiplayerRejectedException(
                    MultiplayerRejectionReason.PROTOCOL_VIOLATION,
                    "Invalid protocol magic");
        }
        int version = buf.get() & 0xFF;
        if (version != PROTOCOL_VERSION) {
            throw new MultiplayerRejectedException(
                    MultiplayerRejectionReason.PROTOCOL_VIOLATION,
                    "Unsupported protocol version: " + version);
        }
    }

    private static int expectedPlaintextLength(byte frameType) {
        int len = expectedPlaintextLengthOrInvalid(frameType);
        if (len < 0) {
            throw new IllegalArgumentException("Unknown frame type: " + frameType);
        }
        return len;
    }

    private static int expectedPlaintextLengthOrInvalid(byte frameType) {
        return switch (frameType) {
            case FRAME_INPUT_STATE -> INPUT_PLAINTEXT_BYTES;
            case FRAME_KEEPALIVE -> KEEPALIVE_PLAINTEXT_BYTES;
            case FRAME_GOODBYE -> GOODBYE_PLAINTEXT_BYTES;
            default -> -1;
        };
    }
}
