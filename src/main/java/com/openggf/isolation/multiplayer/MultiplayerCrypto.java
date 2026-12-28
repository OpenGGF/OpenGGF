package com.openggf.isolation.multiplayer;

import javax.crypto.Cipher;
import javax.crypto.Mac;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.InvalidKeyException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Arrays;

/**
 * Standard JCA cryptographic primitives for restricted multiplayer:
 * HMAC-SHA256 handshake authentication, RFC 5869 HKDF-SHA256 directional key derivation,
 * and AES-256-GCM authenticated encryption.
 */
final class MultiplayerCrypto {
    static final int KEY_BYTES = 32;
    static final int HMAC_BYTES = 32;
    static final int NONCE_BYTES = 16;
    static final int GCM_IV_SALT_BYTES = 4;
    static final int GCM_IV_BYTES = 12;
    static final int GCM_TAG_BITS = 128;
    static final int GCM_TAG_BYTES = 16;

    private static final String HMAC_ALGORITHM = "HmacSHA256";
    private static final String AES_ALGORITHM = "AES";
    private static final String AES_GCM_TRANSFORMATION = "AES/GCM/NoPadding";
    private static final byte[] KDF_CONTEXT_PREFIX =
            (WireProtocol.DOMAIN + "|").getBytes(StandardCharsets.US_ASCII);
    private static final byte[] LABEL_G2H_KEY = "|G2H-KEY".getBytes(StandardCharsets.US_ASCII);
    private static final byte[] LABEL_H2G_KEY = "|H2G-KEY".getBytes(StandardCharsets.US_ASCII);
    private static final byte[] LABEL_G2H_IV = "|G2H-IV".getBytes(StandardCharsets.US_ASCII);
    private static final byte[] LABEL_H2G_IV = "|H2G-IV".getBytes(StandardCharsets.US_ASCII);

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private MultiplayerCrypto() {
    }

    static byte[] randomBytes(int length) {
        byte[] out = new byte[length];
        SECURE_RANDOM.nextBytes(out);
        return out;
    }

    static byte[] hmacSha256(byte[] key, byte[]... parts) {
        try {
            Mac mac = Mac.getInstance(HMAC_ALGORITHM);
            mac.init(new SecretKeySpec(key, HMAC_ALGORITHM));
            for (byte[] part : parts) {
                mac.update(part);
            }
            return mac.doFinal();
        } catch (NoSuchAlgorithmException | InvalidKeyException e) {
            throw new IllegalStateException("HmacSHA256 failed", e);
        }
    }

    static boolean constantTimeEquals(byte[] expected, byte[] actual) {
        return MessageDigest.isEqual(expected, actual);
    }

    static byte[] hkdfExtract(byte[] salt, byte[] ikm) {
        return hmacSha256(salt, ikm);
    }

    static byte[] hkdfExpand(byte[] prk, byte[] info, int outputLength) {
        if (outputLength < 1 || outputLength > 255 * HMAC_BYTES) {
            throw new IllegalArgumentException("Invalid HKDF output length: " + outputLength);
        }
        byte[] result = new byte[outputLength];
        byte[] previous = new byte[0];
        int offset = 0;
        int counter = 1;
        while (offset < outputLength) {
            previous = hmacSha256(prk, previous, info, new byte[] { (byte) counter });
            int copyLen = Math.min(previous.length, outputLength - offset);
            System.arraycopy(previous, 0, result, offset, copyLen);
            offset += copyLen;
            counter++;
        }
        zeroize(previous);
        return result;
    }

    static SessionKeys deriveSessionKeys(
            byte[] sharedKey,
            byte[] sessionId,
            byte[] contentHash,
            byte modeWireCode,
            byte[] hostNonce,
            byte[] guestNonce) {
        byte[] salt = new byte[hostNonce.length + guestNonce.length];
        System.arraycopy(hostNonce, 0, salt, 0, hostNonce.length);
        System.arraycopy(guestNonce, 0, salt, hostNonce.length, guestNonce.length);
        byte[] prk = hkdfExtract(salt, sharedKey);
        try {
            byte[] baseContext = concat(
                    KDF_CONTEXT_PREFIX,
                    sessionId,
                    contentHash,
                    new byte[] { modeWireCode });
            byte[] g2hKey = hkdfExpand(prk, concat(baseContext, LABEL_G2H_KEY), KEY_BYTES);
            byte[] h2gKey = hkdfExpand(prk, concat(baseContext, LABEL_H2G_KEY), KEY_BYTES);
            byte[] g2hIvSalt = hkdfExpand(prk, concat(baseContext, LABEL_G2H_IV), GCM_IV_SALT_BYTES);
            byte[] h2gIvSalt = hkdfExpand(prk, concat(baseContext, LABEL_H2G_IV), GCM_IV_SALT_BYTES);
            return new SessionKeys(g2hKey, h2gKey, g2hIvSalt, h2gIvSalt);
        } finally {
            zeroize(prk);
            zeroize(salt);
        }
    }

    static byte[] encryptGcm(byte[] key, byte[] ivSalt, long sequence, byte[] aad, byte[] plaintext)
            throws GeneralSecurityException {
        byte[] iv = buildNonce(ivSalt, sequence);
        Cipher cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION);
        cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(key, AES_ALGORITHM),
                new GCMParameterSpec(GCM_TAG_BITS, iv));
        cipher.updateAAD(aad);
        return cipher.doFinal(plaintext);
    }

    static byte[] decryptGcm(byte[] key, byte[] ivSalt, long sequence, byte[] aad, byte[] ciphertext)
            throws GeneralSecurityException {
        byte[] iv = buildNonce(ivSalt, sequence);
        Cipher cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION);
        cipher.init(Cipher.DECRYPT_MODE, new SecretKeySpec(key, AES_ALGORITHM),
                new GCMParameterSpec(GCM_TAG_BITS, iv));
        cipher.updateAAD(aad);
        return cipher.doFinal(ciphertext);
    }

    static void zeroize(byte[] data) {
        if (data != null) {
            Arrays.fill(data, (byte) 0);
        }
    }

    private static byte[] buildNonce(byte[] ivSalt, long sequence) {
        ByteBuffer buf = ByteBuffer.allocate(GCM_IV_BYTES);
        buf.put(ivSalt);
        buf.putLong(sequence);
        return buf.array();
    }

    private static byte[] concat(byte[]... arrays) {
        int total = 0;
        for (byte[] a : arrays) {
            total += a.length;
        }
        byte[] out = new byte[total];
        int pos = 0;
        for (byte[] a : arrays) {
            System.arraycopy(a, 0, out, pos, a.length);
            pos += a.length;
        }
        return out;
    }

    static final class SessionKeys {
        private final byte[] guestToHostKey;
        private final byte[] hostToGuestKey;
        private final byte[] guestToHostIvSalt;
        private final byte[] hostToGuestIvSalt;
        private volatile boolean destroyed;

        SessionKeys(
                byte[] guestToHostKey,
                byte[] hostToGuestKey,
                byte[] guestToHostIvSalt,
                byte[] hostToGuestIvSalt) {
            this.guestToHostKey = guestToHostKey;
            this.hostToGuestKey = hostToGuestKey;
            this.guestToHostIvSalt = guestToHostIvSalt;
            this.hostToGuestIvSalt = hostToGuestIvSalt;
        }

        byte[] outboundKey(boolean isHost) {
            ensureActive();
            return isHost ? hostToGuestKey : guestToHostKey;
        }

        byte[] outboundIvSalt(boolean isHost) {
            ensureActive();
            return isHost ? hostToGuestIvSalt : guestToHostIvSalt;
        }

        byte[] inboundKey(boolean isHost) {
            ensureActive();
            return isHost ? guestToHostKey : hostToGuestKey;
        }

        byte[] inboundIvSalt(boolean isHost) {
            ensureActive();
            return isHost ? guestToHostIvSalt : hostToGuestIvSalt;
        }

        void destroy() {
            destroyed = true;
            zeroize(guestToHostKey);
            zeroize(hostToGuestKey);
            zeroize(guestToHostIvSalt);
            zeroize(hostToGuestIvSalt);
        }

        private void ensureActive() {
            if (destroyed) {
                throw new IllegalStateException("Session keys have been destroyed");
            }
        }
    }
}
