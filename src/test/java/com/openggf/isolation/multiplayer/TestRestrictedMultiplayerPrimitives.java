package com.openggf.isolation.multiplayer;

import org.junit.jupiter.api.Test;

import java.security.GeneralSecurityException;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TestRestrictedMultiplayerPrimitives {

    @Test
    void logicalControllerMaskSanitizesAndDecomposesFixedButtons() {
        assertEquals(LogicalControllerMask.NEUTRAL, LogicalControllerMask.sanitize(0));
        assertEquals(0x7FF, LogicalControllerMask.sanitize(0xFFFF_FFFF));
        assertFalse(LogicalControllerMask.isValid(0x800));
        assertTrue(LogicalControllerMask.isValid(LogicalControllerMask.ALL_BUTTONS));

        int mask = LogicalControllerMask.fromComponents(
                LogicalControllerMask.UP | LogicalControllerMask.RIGHT,
                0x01 | 0x04 | 0x08 | 0x10 | 0x20, // A + C + X + Y + Z
                true);
        assertEquals(
                LogicalControllerMask.UP | LogicalControllerMask.RIGHT
                        | LogicalControllerMask.BUTTON_A | LogicalControllerMask.BUTTON_C
                        | LogicalControllerMask.BUTTON_X | LogicalControllerMask.BUTTON_Y | LogicalControllerMask.BUTTON_Z
                        | LogicalControllerMask.START,
                mask);
        assertEquals(LogicalControllerMask.UP | LogicalControllerMask.RIGHT,
                LogicalControllerMask.directionMask(mask));
        assertEquals(0x3D, LogicalControllerMask.compactActionMask(mask));
        assertTrue(LogicalControllerMask.anyActionHeld(mask));
        assertTrue(LogicalControllerMask.startHeld(mask));
        assertEquals("UP+RIGHT+A+C+X+Y+Z+START", LogicalControllerMask.describe(mask));
        assertEquals("NEUTRAL", LogicalControllerMask.describe(0));
    }

    @Test
    void contentHashValidatesLengthAndDefensiveCopies() {
        ContentHash a = ContentHash.sha256("mod-package-v1".getBytes());
        ContentHash b = ContentHash.parseHex(a.toHex().toUpperCase());
        ContentHash c = ContentHash.sha256("mod-package-v2".getBytes());

        assertEquals(a, b);
        assertEquals(a.hashCode(), b.hashCode());
        assertNotEquals(a, c);
        assertEquals(64, a.toHex().length());
        assertEquals(12, a.shortHex().length());

        byte[] copy = a.toByteArray();
        copy[0] = (byte) (copy[0] ^ 0xFF);
        assertEquals(b, a, "mutating returned byte array must not mutate ContentHash");

        assertThrows(IllegalArgumentException.class, () -> ContentHash.ofBytes(new byte[31]));
        assertThrows(IllegalArgumentException.class, () -> ContentHash.parseHex("abcd"));
    }

    @Test
    void invitationTokenRoundTripRedactsSecretAndRejectsCorruption() {
        ContentHash hash = ContentHash.sha256("isolated-scene".getBytes());
        Instant expires = Instant.ofEpochMilli(1_800_000_000_000L);
        MultiplayerInvitation original = MultiplayerInvitation.createFresh(
                hash, MultiplayerMode.MIRRORED_INPUT, "127.0.0.1", 41234, expires);

        String token = original.toToken();
        assertTrue(token.startsWith(MultiplayerInvitation.TOKEN_PREFIX));
        assertThrows(IllegalArgumentException.class,
                () -> MultiplayerInvitation.parseToken(token.replace("ogmp2.", "ogmp1.")));
        assertFalse(original.toString().contains(token), "toString must never include raw token");

        MultiplayerInvitation parsed = MultiplayerInvitation.parseToken(token);
        assertArrayEquals(original.sessionId(), parsed.sessionId());
        assertArrayEquals(original.copySharedKey(), parsed.copySharedKey());
        assertEquals(original.contentHash(), parsed.contentHash());
        assertEquals(original.mode(), parsed.mode());
        assertEquals("127.0.0.1", parsed.hostAddress());
        assertEquals(41234, parsed.port());
        assertEquals(expires, parsed.expiresAt());

        original.destroyKey();
        assertTrue(original.isDestroyed());
        assertThrows(IllegalStateException.class, original::toToken);

        assertThrows(IllegalArgumentException.class, () -> MultiplayerInvitation.parseToken("bad.token"));
        assertThrows(IllegalArgumentException.class, () -> MultiplayerInvitation.parseToken(MultiplayerInvitation.TOKEN_PREFIX + "AAAA"));
        assertThrows(IllegalArgumentException.class,
                () -> MultiplayerInvitation.parseToken(MultiplayerInvitation.TOKEN_PREFIX + "A".repeat(1000)));
        assertThrows(IllegalArgumentException.class,
                () -> MultiplayerInvitation.createFresh(hash, MultiplayerMode.REMOTE_SECOND_CONTROLLER,
                        "bad host\n", 1234, expires));
    }

    @Test
    void cryptoDerivesDirectionalKeysAndRejectsTampering() throws GeneralSecurityException {
        byte[] sharedKey = MultiplayerCrypto.randomBytes(MultiplayerCrypto.KEY_BYTES);
        byte[] sessionId = MultiplayerCrypto.randomBytes(WireProtocol.SESSION_ID_BYTES);
        byte[] hash = ContentHash.sha256("same-content".getBytes()).toByteArray();
        byte[] hostNonce = MultiplayerCrypto.randomBytes(MultiplayerCrypto.NONCE_BYTES);
        byte[] guestNonce = MultiplayerCrypto.randomBytes(MultiplayerCrypto.NONCE_BYTES);

        MultiplayerCrypto.SessionKeys keys = MultiplayerCrypto.deriveSessionKeys(
                sharedKey, sessionId, hash, MultiplayerMode.MIRRORED_INPUT.wireCode(), hostNonce, guestNonce);
        try {
            assertFalse(Arrays.equals(keys.outboundKey(true), keys.outboundKey(false)));
            assertFalse(Arrays.equals(keys.outboundIvSalt(true), keys.outboundIvSalt(false)));

            byte[] aad = WireProtocol.buildFrameAad(sessionId, hash, WireProtocol.FRAME_INPUT_STATE, 1L);
            byte[] plain = new byte[] { (byte) LogicalControllerMask.BUTTON_A, 0 };
            byte[] cipher = MultiplayerCrypto.encryptGcm(
                    keys.outboundKey(false), keys.outboundIvSalt(false), 1L, aad, plain);
            byte[] decrypted = MultiplayerCrypto.decryptGcm(
                    keys.inboundKey(true), keys.inboundIvSalt(true), 1L, aad, cipher);
            assertArrayEquals(plain, decrypted);

            // Tampered ciphertext must fail authentication.
            byte[] tampered = cipher.clone();
            tampered[0] ^= 0x01;
            assertThrows(GeneralSecurityException.class, () -> MultiplayerCrypto.decryptGcm(
                    keys.inboundKey(true), keys.inboundIvSalt(true), 1L, aad, tampered));

            // Different sequence number must fail authentication.
            assertThrows(GeneralSecurityException.class, () -> MultiplayerCrypto.decryptGcm(
                    keys.inboundKey(true), keys.inboundIvSalt(true), 2L, aad, cipher));

            // Different content hash AAD must fail authentication.
            byte[] wrongHash = ContentHash.sha256("other-content".getBytes()).toByteArray();
            byte[] wrongAad = WireProtocol.buildFrameAad(sessionId, wrongHash, WireProtocol.FRAME_INPUT_STATE, 1L);
            assertThrows(GeneralSecurityException.class, () -> MultiplayerCrypto.decryptGcm(
                    keys.inboundKey(true), keys.inboundIvSalt(true), 1L, wrongAad, cipher));
        } finally {
            keys.destroy();
        }
        assertThrows(IllegalStateException.class, () -> keys.outboundKey(true));
    }

    @Test
    void frameRateLimiterEnforcesBurstAndRefill() {
        FrameRateLimiter limiter = FrameRateLimiter.perSecond(10, 3, 1_000_000_000L);
        assertTrue(limiter.tryAcquire(1_000_000_000L));
        assertTrue(limiter.tryAcquire(1_000_000_000L));
        assertTrue(limiter.tryAcquire(1_000_000_000L));
        assertFalse(limiter.tryAcquire(1_000_000_000L));

        // 100ms later at 10/sec -> 1 token refilled.
        assertTrue(limiter.tryAcquire(1_100_000_000L));
        assertFalse(limiter.tryAcquire(1_100_000_000L));
    }

    @Test
    void limitsValidateKeepaliveStrictlyBelowIdleTimeout() {
        assertThrows(IllegalArgumentException.class, () -> MultiplayerLimits.builder()
                .idleTimeout(Duration.ofMillis(500))
                .keepaliveInterval(Duration.ofMillis(500))
                .build());
    }
}
