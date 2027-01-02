package com.openggf.isolation.multiplayer;

import org.junit.jupiter.api.Test;

import javax.net.ServerSocketFactory;
import javax.net.SocketFactory;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.ByteBuffer;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TestRestrictedMultiplayerLoopback {
    private static final ContentHash CONTENT_A = ContentHash.sha256("isolated-mod-pack-A".getBytes());
    private static final ContentHash CONTENT_B = ContentHash.sha256("isolated-mod-pack-B".getBytes());

    private static MultiplayerLimits fastLimits() {
        return MultiplayerLimits.builder()
                .handshakeTimeout(Duration.ofSeconds(2))
                .consentTimeout(Duration.ofSeconds(3))
                .idleTimeout(Duration.ofSeconds(2))
                .keepaliveInterval(Duration.ofMillis(200))
                .inputStaleTimeout(Duration.ofMillis(500))
                .defaultInvitationTtl(Duration.ofMinutes(2))
                .maxInboundFramesPerSecond(200)
                .maxInboundBurstFrames(100)
                .maxConnectionAttemptsPerWindow(30)
                .connectionRateWindow(Duration.ofSeconds(5))
                .build();
    }

    @Test
    void validRemoteSecondControllerSessionDeliversSanitizedMasksAndIsSingleUse() throws Exception {
        CountDownLatch consentSeen = new CountDownLatch(1);
        AtomicReference<PendingJoinRequest> capturedRequest = new AtomicReference<>();

        try (RestrictedMultiplayerHost host = RestrictedMultiplayerHost.builder(CONTENT_A)
                .mode(MultiplayerMode.REMOTE_SECOND_CONTROLLER)
                .limits(fastLimits())
                .consentListener(req -> {
                    capturedRequest.set(req);
                    consentSeen.countDown();
                })
                .build()) {
            host.start();
            assertEquals(RestrictedMultiplayerHost.HostState.LISTENING, host.state());
            assertTrue(host.boundPort() > 0);
            assertEquals(LogicalControllerMask.NEUTRAL, host.pollSecondPlayerMask());

            MultiplayerInvitation invite = host.createInvitation();
            String token = invite.toToken();
            MultiplayerInvitation guestInvite = MultiplayerInvitation.parseToken(token);

            try (RestrictedMultiplayerClient guest = RestrictedMultiplayerClient.builder(guestInvite, CONTENT_A)
                    .limits(fastLimits())
                    .build()) {
                CompletableFuture<Void> connectFuture = CompletableFuture.runAsync(() -> {
                    try {
                        guest.connect();
                    } catch (IOException e) {
                        throw new RuntimeException(e);
                    }
                });

                assertTrue(consentSeen.await(2, TimeUnit.SECONDS), "host must receive pending join request");
                PendingJoinRequest req = capturedRequest.get();
                assertNotNull(req);
                assertEquals(invite.sessionIdHex(), req.sessionIdHex());
                assertEquals(CONTENT_A, req.contentHash());
                assertEquals(MultiplayerMode.REMOTE_SECOND_CONTROLLER, req.mode());
                assertTrue(host.pendingJoinRequest().isPresent());
                assertEquals(RestrictedMultiplayerHost.HostState.AWAITING_CONSENT, host.state());

                assertTrue(host.approveJoin(req.requestId()));
                connectFuture.get(2, TimeUnit.SECONDS);

                awaitCondition(() -> host.state() == RestrictedMultiplayerHost.HostState.CONNECTED, 2_000);
                assertEquals(RestrictedMultiplayerClient.ClientState.CONNECTED, guest.state());
                assertFalse(host.status().hasActiveInvitation(), "invitation must be single-use once admitted");

                // Submit mask with extra upper bits to verify strict 11-bit sanitization.
                int desiredMask = LogicalControllerMask.RIGHT | LogicalControllerMask.BUTTON_A | LogicalControllerMask.START
                        | LogicalControllerMask.BUTTON_X | LogicalControllerMask.BUTTON_Z;
                guest.submitLocalMask(desiredMask | 0xFFFF_F800);
                awaitCondition(() -> host.pollSecondPlayerMask() == desiredMask, 2_000);

                RemoteInputSample sample = host.pollSecondPlayerSample();
                assertEquals(desiredMask, sample.mask());
                assertTrue(sample.connected());
                assertTrue(sample.fresh());
                assertTrue(sample.sequence() >= 1L);

                // In REMOTE_SECOND_CONTROLLER mode, host input is never sent to guest.
                host.submitHostMask(LogicalControllerMask.LEFT | LogicalControllerMask.BUTTON_B);
                assertEquals(LogicalControllerMask.NEUTRAL, guest.pollRemoteMask());

                // Release all buttons back to neutral.
                guest.submitLocalMask(LogicalControllerMask.NEUTRAL);
                awaitCondition(() -> host.pollSecondPlayerMask() == LogicalControllerMask.NEUTRAL
                        && host.pollSecondPlayerSample().sequence() >= 2L, 2_000);
            }

            // After graceful guest close, host returns to LISTENING with neutral mask.
            awaitCondition(() -> host.state() == RestrictedMultiplayerHost.HostState.LISTENING, 2_000);
            assertEquals(LogicalControllerMask.NEUTRAL, host.pollSecondPlayerMask());

            // Single-use invitation cannot be reused after peer disconnects.
            try (RestrictedMultiplayerClient replayGuest = RestrictedMultiplayerClient.builder(
                    MultiplayerInvitation.parseToken(token), CONTENT_A)
                    .limits(fastLimits())
                    .build()) {
                assertThrows(IOException.class, replayGuest::connect);
            }
        }
    }

    @Test
    void mirroredInputModeExchangesLogicalMasksBidirectionally() throws Exception {
        try (RestrictedMultiplayerHost host = RestrictedMultiplayerHost.builder(CONTENT_A)
                .mode(MultiplayerMode.MIRRORED_INPUT)
                .limits(fastLimits())
                .build()) {
            host.setConsentListener(req -> host.approveJoin(req.requestId()));
            host.start();
            MultiplayerInvitation invite = host.createInvitation();

            try (RestrictedMultiplayerClient guest = RestrictedMultiplayerClient.builder(
                    MultiplayerInvitation.parseToken(invite.toToken()), CONTENT_A)
                    .limits(fastLimits())
                    .build()) {
                guest.connect();
                awaitCondition(() -> host.state() == RestrictedMultiplayerHost.HostState.CONNECTED, 2_000);

                int hostMask = LogicalControllerMask.UP | LogicalControllerMask.BUTTON_C;
                int guestMask = LogicalControllerMask.DOWN | LogicalControllerMask.BUTTON_B;
                host.submitHostMask(hostMask);
                guest.submitLocalMask(guestMask);

                awaitCondition(() -> host.pollSecondPlayerMask() == guestMask
                        && guest.pollRemoteMask() == hostMask, 2_000);
            }
        }
    }

    @Test
    void customTransportFactoryIsUsedByHostAndClient() throws Exception {
        AtomicInteger serverCreateCount = new AtomicInteger();
        AtomicInteger clientCreateCount = new AtomicInteger();

        ServerSocketFactory countingServerFactory = new ServerSocketFactory() {
            private final ServerSocketFactory delegate = ServerSocketFactory.getDefault();

            @Override
            public ServerSocket createServerSocket() throws IOException {
                serverCreateCount.incrementAndGet();
                return delegate.createServerSocket();
            }

            @Override
            public ServerSocket createServerSocket(int port) throws IOException {
                return delegate.createServerSocket(port);
            }

            @Override
            public ServerSocket createServerSocket(int port, int backlog) throws IOException {
                return delegate.createServerSocket(port, backlog);
            }

            @Override
            public ServerSocket createServerSocket(int port, int backlog, InetAddress ifAddress) throws IOException {
                return delegate.createServerSocket(port, backlog, ifAddress);
            }
        };

        SocketFactory countingClientFactory = new SocketFactory() {
            private final SocketFactory delegate = SocketFactory.getDefault();

            @Override
            public Socket createSocket() throws IOException {
                clientCreateCount.incrementAndGet();
                return delegate.createSocket();
            }

            @Override
            public Socket createSocket(String host, int port) throws IOException {
                return delegate.createSocket(host, port);
            }

            @Override
            public Socket createSocket(String host, int port, InetAddress localHost, int localPort) throws IOException {
                return delegate.createSocket(host, port, localHost, localPort);
            }

            @Override
            public Socket createSocket(InetAddress host, int port) throws IOException {
                return delegate.createSocket(host, port);
            }

            @Override
            public Socket createSocket(InetAddress address, int port, InetAddress localAddress, int localPort)
                    throws IOException {
                return delegate.createSocket(address, port, localAddress, localPort);
            }
        };

        MultiplayerTransportFactory customTransport =
                MultiplayerTransportFactory.custom(countingServerFactory, countingClientFactory);

        try (RestrictedMultiplayerHost host = RestrictedMultiplayerHost.builder(CONTENT_A)
                .transportFactory(customTransport)
                .limits(fastLimits())
                .build()) {
            host.setConsentListener(req -> host.approveJoin(req.requestId()));
            host.start();
            MultiplayerInvitation invite = host.createInvitation();

            try (RestrictedMultiplayerClient guest = RestrictedMultiplayerClient.builder(
                    MultiplayerInvitation.parseToken(invite.toToken()), CONTENT_A)
                    .transportFactory(customTransport)
                    .limits(fastLimits())
                    .build()) {
                guest.connect();
                assertEquals(1, serverCreateCount.get());
                assertEquals(1, clientCreateCount.get());
            }
        }
    }

    @Test
    void unauthenticatedWrongKeyIsSilentlyDroppedWithoutConsentOrBurningInvitation() throws Exception {
        AtomicInteger consentPrompts = new AtomicInteger();
        try (RestrictedMultiplayerHost host = RestrictedMultiplayerHost.builder(CONTENT_A)
                .limits(fastLimits())
                .build()) {
            host.setConsentListener(req -> {
                consentPrompts.incrementAndGet();
                host.approveJoin(req.requestId());
            });
            host.start();
            MultiplayerInvitation realInvite = host.createInvitation();

            // Craft an invitation with the right host/port/session/hash but a wrong shared key.
            try (Socket raw = new Socket("127.0.0.1", host.boundPort())) {
                raw.setSoTimeout(1_000);
                byte[] wrongKey = MultiplayerCrypto.randomBytes(MultiplayerCrypto.KEY_BYTES);
                byte[] guestNonce = MultiplayerCrypto.randomBytes(MultiplayerCrypto.NONCE_BYTES);
                byte[] forgedHello = WireProtocol.encodeClientHello(
                        wrongKey, realInvite.sessionId(), CONTENT_A, MultiplayerMode.REMOTE_SECOND_CONTROLLER, guestNonce);
                raw.getOutputStream().write(forgedHello);
                raw.getOutputStream().flush();
                assertEquals(-1, raw.getInputStream().read(), "unauthenticated probe must receive EOF with zero oracle");
            }

            assertRejectionComplete(host, MultiplayerRejectionReason.AUTHENTICATION_FAILED);
            assertTrue(host.status().rejectedConnections() >= 1L);
            assertEquals(0, consentPrompts.get(), "unauthenticated peer must never trigger user consent");

            // The real invited peer must still be able to connect cleanly!
            try (RestrictedMultiplayerClient validGuest = RestrictedMultiplayerClient.builder(
                    MultiplayerInvitation.parseToken(realInvite.toToken()), CONTENT_A)
                    .limits(fastLimits())
                    .build()) {
                validGuest.connect();
                assertEquals(1, consentPrompts.get());
            }
        }
    }

    @Test
    void mismatchedContentHashAndModeAndSessionAreRejected() throws Exception {
        try (RestrictedMultiplayerHost host = RestrictedMultiplayerHost.builder(CONTENT_A)
                .mode(MultiplayerMode.REMOTE_SECOND_CONTROLLER)
                .limits(fastLimits())
                .build()) {
            host.setConsentListener(req -> host.approveJoin(req.requestId()));
            host.start();
            MultiplayerInvitation invite = host.createInvitation();

            // 1. Client-side check rejects mismatched local content hash before connecting.
            try (RestrictedMultiplayerClient wrongLocalClient = RestrictedMultiplayerClient.builder(
                    MultiplayerInvitation.parseToken(invite.toToken()), CONTENT_B)
                    .limits(fastLimits())
                    .build()) {
                MultiplayerRejectedException ex =
                        assertThrows(MultiplayerRejectedException.class, wrongLocalClient::connect);
                assertEquals(MultiplayerRejectionReason.CONTENT_HASH_MISMATCH, ex.reason());
            }

            // 2. Host-side check rejects raw peer presenting valid shared key but mismatched ContentHash.
            assertRawHandshakeRejected(host, invite.copySharedKey(), invite.sessionId(), CONTENT_B,
                    MultiplayerMode.REMOTE_SECOND_CONTROLLER, MultiplayerRejectionReason.CONTENT_HASH_MISMATCH);

            // 3. Host-side check rejects mismatched mode.
            assertRawHandshakeRejected(host, invite.copySharedKey(), invite.sessionId(), CONTENT_A,
                    MultiplayerMode.MIRRORED_INPUT, MultiplayerRejectionReason.MODE_MISMATCH);

            // 4. Host-side check rejects mismatched sessionId.
            assertRawHandshakeRejected(host, invite.copySharedKey(),
                    MultiplayerCrypto.randomBytes(WireProtocol.SESSION_ID_BYTES), CONTENT_A,
                    MultiplayerMode.REMOTE_SECOND_CONTROLLER, MultiplayerRejectionReason.SESSION_MISMATCH);
        }
    }

    @Test
    void consentDeniedAndConsentTimeoutRejectGuestCleanly() throws Exception {
        // Explicit deny.
        try (RestrictedMultiplayerHost host = RestrictedMultiplayerHost.builder(CONTENT_A)
                .limits(fastLimits())
                .build()) {
            host.setConsentListener(req -> host.denyJoin(req.requestId()));
            host.start();
            MultiplayerInvitation invite = host.createInvitation();

            try (RestrictedMultiplayerClient guest = RestrictedMultiplayerClient.builder(
                    MultiplayerInvitation.parseToken(invite.toToken()), CONTENT_A)
                    .limits(fastLimits())
                    .build()) {
                MultiplayerRejectedException ex = assertThrows(MultiplayerRejectedException.class, guest::connect);
                assertEquals(MultiplayerRejectionReason.CONSENT_DENIED, ex.reason());
            }
            awaitCondition(() -> host.state() == RestrictedMultiplayerHost.HostState.LISTENING, 2_000);
            assertEquals(LogicalControllerMask.NEUTRAL, host.pollSecondPlayerMask());
        }

        // Consent timeout (nobody approves).
        MultiplayerLimits shortConsent = fastLimits().toBuilder()
                .consentTimeout(Duration.ofMillis(150))
                .build();
        try (RestrictedMultiplayerHost host = RestrictedMultiplayerHost.builder(CONTENT_A)
                .limits(shortConsent)
                .build()) {
            host.start();
            MultiplayerInvitation invite = host.createInvitation();

            try (RestrictedMultiplayerClient guest = RestrictedMultiplayerClient.builder(
                    MultiplayerInvitation.parseToken(invite.toToken()), CONTENT_A)
                    .limits(shortConsent)
                    .build()) {
                MultiplayerRejectedException ex = assertThrows(MultiplayerRejectedException.class, guest::connect);
                assertEquals(MultiplayerRejectionReason.CONSENT_TIMEOUT, ex.reason());
            }
            awaitCondition(() -> host.state() == RestrictedMultiplayerHost.HostState.LISTENING, 2_000);
        }
    }

    @Test
    void expiredAndRevokedInvitationsAndHandshakeReplayAreRejected() throws Exception {
        AtomicReference<Instant> now = new AtomicReference<>(Instant.ofEpochSecond(1_700_000_000L));
        Clock fakeClock = new MutableClock(now);

        try (RestrictedMultiplayerHost host = RestrictedMultiplayerHost.builder(CONTENT_A)
                .clock(fakeClock)
                .limits(fastLimits())
                .build()) {
            host.setConsentListener(req -> host.denyJoin(req.requestId()));
            host.start();
            MultiplayerInvitation invite = host.createInvitation("127.0.0.1", Duration.ofSeconds(10));

            // Replay same guestNonce twice: first is denied by consent, second must be REPLAY_DETECTED before consent.
            byte[] fixedNonce = MultiplayerCrypto.randomBytes(MultiplayerCrypto.NONCE_BYTES);
            byte[] helloBytes = WireProtocol.encodeClientHello(
                    invite.copySharedKey(), invite.sessionId(), CONTENT_A,
                    MultiplayerMode.REMOTE_SECOND_CONTROLLER, fixedNonce);

            assertRawHelloReply(host, helloBytes, MultiplayerRejectionReason.CONSENT_DENIED);
            assertRawHelloReply(host, helloBytes, MultiplayerRejectionReason.REPLAY_DETECTED);

            // Advance clock past TTL -> server rejects with INVITATION_EXPIRED.
            now.set(now.get().plusSeconds(11));
            assertRawHandshakeRejected(host, invite.copySharedKey(), invite.sessionId(), CONTENT_A,
                    MultiplayerMode.REMOTE_SECOND_CONTROLLER, MultiplayerRejectionReason.INVITATION_EXPIRED);

            // Fresh invitation revoked before connect -> rejected silently.
            MultiplayerInvitation revocable = host.createInvitation("127.0.0.1", Duration.ofSeconds(60));
            host.revokeInvitation();
            try (RestrictedMultiplayerClient guest = RestrictedMultiplayerClient.builder(
                    MultiplayerInvitation.parseToken(revocable.toToken()), CONTENT_A)
                    .clock(fakeClock)
                    .limits(fastLimits())
                    .build()) {
                assertThrows(IOException.class, guest::connect);
                assertRejectionComplete(host, MultiplayerRejectionReason.INVITATION_REVOKED);
            }
        }
    }

    @Test
    void secondPeerWhileConnectedIsRejectedWithoutDisruptingFirstPeer() throws Exception {
        try (RestrictedMultiplayerHost host = RestrictedMultiplayerHost.builder(CONTENT_A)
                .limits(fastLimits())
                .build()) {
            host.setConsentListener(req -> host.approveJoin(req.requestId()));
            host.start();
            MultiplayerInvitation invite = host.createInvitation();

            try (RestrictedMultiplayerClient guest1 = RestrictedMultiplayerClient.builder(
                    MultiplayerInvitation.parseToken(invite.toToken()), CONTENT_A)
                    .limits(fastLimits())
                    .build()) {
                guest1.connect();
                awaitCondition(() -> host.state() == RestrictedMultiplayerHost.HostState.CONNECTED, 2_000);

                guest1.submitLocalMask(LogicalControllerMask.LEFT);
                awaitCondition(() -> host.pollSecondPlayerMask() == LogicalControllerMask.LEFT, 2_000);

                // Second peer attempting to connect is dropped immediately.
                try (Socket intruder = new Socket("127.0.0.1", host.boundPort())) {
                    intruder.setSoTimeout(1_000);
                    assertEquals(-1, intruder.getInputStream().read());
                }
                awaitCondition(() -> host.status().rejectedConnections() >= 1L, 2_000);

                // First peer remains connected and functional.
                guest1.submitLocalMask(LogicalControllerMask.UP | LogicalControllerMask.BUTTON_A);
                awaitCondition(() -> host.pollSecondPlayerMask()
                        == (LogicalControllerMask.UP | LogicalControllerMask.BUTTON_A), 2_000);
            }
        }
    }

    @Test
    void postHandshakeTamperReplayReservedByteAndFloodDisconnectAndResetMaskToNeutral() throws Exception {
        // 1. Tampered ciphertext / GCM tag.
        verifyRawSessionViolation(fastLimits(), (socket, keys, invite, out) -> {
            sendValidInput(out, keys, invite, 1L, LogicalControllerMask.BUTTON_A);
            // Send sequence 2 with flipped ciphertext byte.
            byte[] aad = WireProtocol.buildFrameAad(invite.sessionId(), CONTENT_A.toByteArray(),
                    WireProtocol.FRAME_INPUT_STATE, 2L);
            byte[] cipher = MultiplayerCrypto.encryptGcm(
                    keys.outboundKey(false), keys.outboundIvSalt(false), 2L, aad,
                    new byte[] { (byte) LogicalControllerMask.BUTTON_B, 0 });
            cipher[0] ^= 0x55;
            writeRawFrame(out, WireProtocol.FRAME_INPUT_STATE, 2L, cipher);
        }, MultiplayerRejectionReason.PROTOCOL_VIOLATION);

        // 2. Replayed sequence number (seq=1 repeated).
        verifyRawSessionViolation(fastLimits(), (socket, keys, invite, out) -> {
            sendValidInput(out, keys, invite, 1L, LogicalControllerMask.BUTTON_A);
            sendValidInput(out, keys, invite, 1L, LogicalControllerMask.BUTTON_B);
        }, MultiplayerRejectionReason.REPLAY_DETECTED);

        // 3. Non-zero reserved bit inside encrypted INPUT_STATE.
        verifyRawSessionViolation(fastLimits(), (socket, keys, invite, out) -> {
            sendValidInput(out, keys, invite, 1L, LogicalControllerMask.BUTTON_A);
            byte[] aad = WireProtocol.buildFrameAad(invite.sessionId(), CONTENT_A.toByteArray(),
                    WireProtocol.FRAME_INPUT_STATE, 2L);
            byte[] cipher = MultiplayerCrypto.encryptGcm(
                    keys.outboundKey(false), keys.outboundIvSalt(false), 2L, aad,
                    new byte[] { (byte) LogicalControllerMask.BUTTON_B, 0x08 });
            writeRawFrame(out, WireProtocol.FRAME_INPUT_STATE, 2L, cipher);
        }, MultiplayerRejectionReason.PROTOCOL_VIOLATION);

        // 4. Oversized ciphertext length header and unknown frame type.
        verifyRawSessionViolation(fastLimits(), (socket, keys, invite, out) -> {
            sendValidInput(out, keys, invite, 1L, LogicalControllerMask.BUTTON_A);
            ByteBuffer bogus = ByteBuffer.allocate(WireProtocol.FRAME_HEADER_BYTES);
            bogus.put(WireProtocol.FRAME_INPUT_STATE);
            bogus.putLong(2L);
            bogus.putShort((short) 4096);
            out.write(bogus.array());
            out.flush();
        }, MultiplayerRejectionReason.PROTOCOL_VIOLATION);

        verifyRawSessionViolation(fastLimits(), (socket, keys, invite, out) -> {
            sendValidInput(out, keys, invite, 1L, LogicalControllerMask.BUTTON_A);
            ByteBuffer bogus = ByteBuffer.allocate(WireProtocol.FRAME_HEADER_BYTES);
            bogus.put((byte) 0x7F);
            bogus.putLong(2L);
            bogus.putShort((short) 16);
            out.write(bogus.array());
            out.flush();
        }, MultiplayerRejectionReason.PROTOCOL_VIOLATION);

        // 5. Sequence gap exceeded (maxSequenceGap = 4, jumping 1 -> 10).
        MultiplayerLimits tightGap = fastLimits().toBuilder()
                .maxSequenceGap(4)
                .build();
        verifyRawSessionViolation(tightGap, (socket, keys, invite, out) -> {
            sendValidInput(out, keys, invite, 1L, LogicalControllerMask.BUTTON_A);
            sendValidInput(out, keys, invite, 10L, LogicalControllerMask.BUTTON_B);
        }, MultiplayerRejectionReason.PROTOCOL_VIOLATION);

        // 6. Inbound flood exceeding burst + rate limit.
        MultiplayerLimits tightFlood = fastLimits().toBuilder()
                .maxInboundFramesPerSecond(5)
                .maxInboundBurstFrames(4)
                .build();
        verifyRawSessionViolation(tightFlood, (socket, keys, invite, out) -> {
            for (long seq = 1; seq <= 10; seq++) {
                sendValidInput(out, keys, invite, seq, LogicalControllerMask.RIGHT);
            }
        }, MultiplayerRejectionReason.FLOOD_LIMIT_EXCEEDED);
    }

    @Test
    void connectionAttemptFloodIsRateLimitedAndDisconnectPeerAllowsFreshInvitation() throws Exception {
        // 1. Connection-level flood rate limiter rejects burst beyond maxConnectionAttemptsPerWindow.
        MultiplayerLimits tightConn = fastLimits().toBuilder()
                .maxConnectionAttemptsPerWindow(2)
                .connectionRateWindow(Duration.ofSeconds(10))
                .build();
        try (RestrictedMultiplayerHost host = RestrictedMultiplayerHost.builder(CONTENT_A)
                .limits(tightConn)
                .build()) {
            host.start();
            for (int i = 0; i < 4; i++) {
                boolean admitted = i < tightConn.maxConnectionAttemptsPerWindow();
                try (Socket raw = new Socket("127.0.0.1", host.boundPort())) {
                    raw.setSoTimeout(2_000);
                    if (admitted) {
                        // Finish the truncated hello explicitly. A client read timeout can otherwise
                        // leave its worker free to overwrite the next connection's rejection reason.
                        raw.getOutputStream().write(new byte[] { 'B', 'A', 'D', '!' });
                        raw.shutdownOutput();
                    }
                    // Excess connections must be closed even without sending a byte.
                    assertEquals(-1, raw.getInputStream().read());
                }
                assertRejectionComplete(host, admitted ? MultiplayerRejectionReason.PROTOCOL_VIOLATION
                        : MultiplayerRejectionReason.FLOOD_LIMIT_EXCEEDED);
                assertEquals(i + 1L, host.status().rejectedConnections());
            }
        }

        // 2. disconnectPeer() drops current guest cleanly and allows a fresh invitation.
        try (RestrictedMultiplayerHost host = RestrictedMultiplayerHost.builder(CONTENT_A)
                .limits(fastLimits())
                .build()) {
            host.setConsentListener(req -> host.approveJoin(req.requestId()));
            host.start();

            MultiplayerInvitation firstInvite = host.createInvitation();
            try (RestrictedMultiplayerClient guest1 = RestrictedMultiplayerClient.builder(
                    MultiplayerInvitation.parseToken(firstInvite.toToken()), CONTENT_A)
                    .limits(fastLimits())
                    .build()) {
                guest1.connect();
                awaitCondition(() -> host.state() == RestrictedMultiplayerHost.HostState.CONNECTED, 2_000);
                guest1.submitLocalMask(LogicalControllerMask.DOWN);
                awaitCondition(() -> host.pollSecondPlayerMask() == LogicalControllerMask.DOWN, 2_000);

                host.disconnectPeer();
                assertEquals(RestrictedMultiplayerHost.HostState.LISTENING, host.state());
                assertEquals(LogicalControllerMask.NEUTRAL, host.pollSecondPlayerMask());
                awaitCondition(() -> guest1.state() == RestrictedMultiplayerClient.ClientState.CLOSED, 2_000);
            }

            MultiplayerInvitation secondInvite = host.createInvitation();
            try (RestrictedMultiplayerClient guest2 = RestrictedMultiplayerClient.builder(
                    MultiplayerInvitation.parseToken(secondInvite.toToken()), CONTENT_A)
                    .limits(fastLimits())
                    .build()) {
                guest2.connect();
                awaitCondition(() -> host.state() == RestrictedMultiplayerHost.HostState.CONNECTED, 2_000);
                guest2.submitLocalMask(LogicalControllerMask.BUTTON_B);
                awaitCondition(() -> host.pollSecondPlayerMask() == LogicalControllerMask.BUTTON_B, 2_000);
            }
        }
    }

    @Test
    void staleInputDropsToNeutralAndRecoversWhenFreshFrameArrives() throws Exception {
        AtomicLong syntheticNanos = new AtomicLong(1_000_000_000L);
        MultiplayerLimits limits = fastLimits().toBuilder()
                .inputStaleTimeout(Duration.ofMillis(200))
                .idleTimeout(Duration.ofSeconds(3))
                .keepaliveInterval(Duration.ofMillis(100))
                .build();

        try (RestrictedMultiplayerHost host = RestrictedMultiplayerHost.builder(CONTENT_A)
                .limits(limits)
                .nanoClock(syntheticNanos::get)
                .build()) {
            host.setConsentListener(req -> host.approveJoin(req.requestId()));
            host.start();
            MultiplayerInvitation invite = host.createInvitation();

            try (RestrictedMultiplayerClient guest = RestrictedMultiplayerClient.builder(
                    MultiplayerInvitation.parseToken(invite.toToken()), CONTENT_A)
                    .limits(limits)
                    .build()) {
                guest.connect();
                awaitCondition(() -> host.state() == RestrictedMultiplayerHost.HostState.CONNECTED, 2_000);

                guest.submitLocalMask(LogicalControllerMask.RIGHT | LogicalControllerMask.BUTTON_A);
                awaitCondition(() -> host.pollSecondPlayerMask()
                        == (LogicalControllerMask.RIGHT | LogicalControllerMask.BUTTON_A), 2_000);

                // Advance host monotonic clock past stale threshold (250ms > 200ms).
                syntheticNanos.addAndGet(250_000_000L);
                RemoteInputSample stale = host.pollSecondPlayerSample();
                assertTrue(stale.connected());
                assertFalse(stale.fresh());
                assertEquals(LogicalControllerMask.NEUTRAL, stale.mask());
                assertEquals(LogicalControllerMask.NEUTRAL, host.pollSecondPlayerMask());

                // Fresh input from guest immediately restores active mask.
                guest.submitLocalMask(LogicalControllerMask.LEFT);
                awaitCondition(() -> host.pollSecondPlayerMask() == LogicalControllerMask.LEFT, 2_000);
                assertTrue(host.pollSecondPlayerSample().fresh());
            }
        }
    }

    @Test
    void idlePeerIsDisconnectedAndShutdownWhileAwaitingConsentUnblocksGuest() throws Exception {
        // 1. Idle timeout disconnects silent peer and resets mask to neutral.
        MultiplayerLimits shortIdle = fastLimits().toBuilder()
                .idleTimeout(Duration.ofMillis(200))
                .keepaliveInterval(Duration.ofMillis(50))
                .build();
        try (RestrictedMultiplayerHost host = RestrictedMultiplayerHost.builder(CONTENT_A)
                .limits(shortIdle)
                .build()) {
            host.setConsentListener(req -> host.approveJoin(req.requestId()));
            host.start();
            MultiplayerInvitation invite = host.createInvitation();

            try (Socket raw = new Socket("127.0.0.1", host.boundPort())) {
                raw.setSoTimeout(1_000);
                MultiplayerCrypto.SessionKeys keys = completeRawHandshake(raw, invite, CONTENT_A);
                try {
                    sendValidInput(raw.getOutputStream(), keys, invite, 1L, LogicalControllerMask.UP);
                    awaitCondition(() -> host.pollSecondPlayerMask() == LogicalControllerMask.UP, 2_000);

                    // Stay silent past idleTimeout -> host must disconnect with IDLE_TIMEOUT and clear mask.
                    awaitCondition(() -> host.state() == RestrictedMultiplayerHost.HostState.LISTENING, 2_000);
                    assertEquals(LogicalControllerMask.NEUTRAL, host.pollSecondPlayerMask());
                    assertEquals(MultiplayerRejectionReason.IDLE_TIMEOUT, host.status().lastDisconnectReason());
                } finally {
                    keys.destroy();
                }
            }
        }

        // 2. Host stop() while awaiting user consent unblocks connecting guest immediately.
        CountDownLatch awaitingConsent = new CountDownLatch(1);
        RestrictedMultiplayerHost host = RestrictedMultiplayerHost.builder(CONTENT_A)
                .limits(fastLimits())
                .consentListener(req -> awaitingConsent.countDown())
                .build();
        host.start();
        MultiplayerInvitation invite = host.createInvitation();

        try (RestrictedMultiplayerClient guest = RestrictedMultiplayerClient.builder(
                MultiplayerInvitation.parseToken(invite.toToken()), CONTENT_A)
                .limits(fastLimits())
                .build()) {
            CompletableFuture<Throwable> connectError = CompletableFuture.supplyAsync(() -> {
                try {
                    guest.connect();
                    return null;
                } catch (IOException e) {
                    return e;
                }
            });

            assertTrue(awaitingConsent.await(2, TimeUnit.SECONDS));
            host.stop();
            host.stop(); // idempotent

            Throwable error = connectError.get(2, TimeUnit.SECONDS);
            assertNotNull(error, "guest connect must fail when host stops during consent");
            if (error instanceof MultiplayerRejectedException rejected) {
                assertEquals(MultiplayerRejectionReason.HOST_SHUTDOWN, rejected.reason());
            } else {
                assertTrue(error instanceof IOException);
            }
            assertEquals(RestrictedMultiplayerHost.HostState.CLOSED, host.state());
            assertEquals(-1, host.boundPort());
        }
    }

    @Test
    void hostStopWhileConnectedDisconnectsGuestAndClearsMasks() throws Exception {
        RestrictedMultiplayerHost host = RestrictedMultiplayerHost.builder(CONTENT_A)
                .limits(fastLimits())
                .build();
        host.setConsentListener(req -> host.approveJoin(req.requestId()));
        host.start();
        MultiplayerInvitation invite = host.createInvitation();

        try (RestrictedMultiplayerClient guest = RestrictedMultiplayerClient.builder(
                MultiplayerInvitation.parseToken(invite.toToken()), CONTENT_A)
                .limits(fastLimits())
                .build()) {
            guest.connect();
            awaitCondition(() -> host.state() == RestrictedMultiplayerHost.HostState.CONNECTED, 2_000);
            guest.submitLocalMask(LogicalControllerMask.BUTTON_C);
            awaitCondition(() -> host.pollSecondPlayerMask() == LogicalControllerMask.BUTTON_C, 2_000);

            host.close();
            assertEquals(RestrictedMultiplayerHost.HostState.CLOSED, host.state());
            assertEquals(LogicalControllerMask.NEUTRAL, host.pollSecondPlayerMask());

            awaitCondition(() -> guest.state() == RestrictedMultiplayerClient.ClientState.CLOSED, 2_000);
            assertEquals(MultiplayerRejectionReason.HOST_SHUTDOWN, guest.status().lastDisconnectReason());
            assertEquals(LogicalControllerMask.NEUTRAL, guest.pollRemoteMask());
        }
    }

    @FunctionalInterface
    private interface RawSessionAction {
        void run(Socket socket, MultiplayerCrypto.SessionKeys keys, MultiplayerInvitation invite, OutputStream out)
                throws Exception;
    }

    private static void verifyRawSessionViolation(
            MultiplayerLimits limits,
            RawSessionAction action,
            MultiplayerRejectionReason expectedReason) throws Exception {
        try (RestrictedMultiplayerHost host = RestrictedMultiplayerHost.builder(CONTENT_A)
                .limits(limits)
                .build()) {
            host.setConsentListener(req -> host.approveJoin(req.requestId()));
            host.start();
            MultiplayerInvitation invite = host.createInvitation();

            try (Socket raw = new Socket("127.0.0.1", host.boundPort())) {
                raw.setSoTimeout(1_000);
                MultiplayerCrypto.SessionKeys keys = completeRawHandshake(raw, invite, CONTENT_A);
                try {
                    action.run(raw, keys, invite, raw.getOutputStream());
                    awaitCondition(() -> host.state() == RestrictedMultiplayerHost.HostState.LISTENING, 2_000);
                    assertEquals(LogicalControllerMask.NEUTRAL, host.pollSecondPlayerMask(),
                            "polled mask must fail closed to NEUTRAL after violation");
                    assertEquals(expectedReason, host.status().lastDisconnectReason());
                } finally {
                    keys.destroy();
                }
            }
        }
    }

    private static MultiplayerCrypto.SessionKeys completeRawHandshake(
            Socket raw, MultiplayerInvitation invite, ContentHash contentHash) throws IOException {
        byte[] key = invite.copySharedKey();
        byte[] guestNonce = MultiplayerCrypto.randomBytes(MultiplayerCrypto.NONCE_BYTES);
        byte[] hello = WireProtocol.encodeClientHello(
                key, invite.sessionId(), contentHash, invite.mode(), guestNonce);
        raw.getOutputStream().write(hello);
        raw.getOutputStream().flush();

        WireProtocol.ServerHello reply = WireProtocol.readServerHello(raw.getInputStream());
        assertEquals(WireProtocol.MSG_SERVER_ACCEPT, reply.msgType());
        try {
            return MultiplayerCrypto.deriveSessionKeys(
                    key, invite.sessionId(), contentHash.toByteArray(),
                    invite.mode().wireCode(), reply.hostNonce(), guestNonce);
        } finally {
            MultiplayerCrypto.zeroize(key);
        }
    }

    private static void sendValidInput(
            OutputStream out, MultiplayerCrypto.SessionKeys keys, MultiplayerInvitation invite, long seq, int mask)
            throws Exception {
        WireProtocol.writeEncryptedFrame(
                out,
                keys.outboundKey(false),
                keys.outboundIvSalt(false),
                invite.sessionId(),
                CONTENT_A.toByteArray(),
                WireProtocol.FRAME_INPUT_STATE,
                seq,
                new byte[] { (byte) mask, 0 });
    }

    private static void writeRawFrame(OutputStream out, byte frameType, long seq, byte[] ciphertext) throws IOException {
        ByteBuffer buf = ByteBuffer.allocate(WireProtocol.FRAME_HEADER_BYTES + ciphertext.length);
        buf.put(frameType);
        buf.putLong(seq);
        buf.putShort((short) ciphertext.length);
        buf.put(ciphertext);
        out.write(buf.array());
        out.flush();
    }

    private static void assertRawHandshakeRejected(
            RestrictedMultiplayerHost host,
            byte[] sharedKey,
            byte[] sessionId,
            ContentHash contentHash,
            MultiplayerMode mode,
            MultiplayerRejectionReason expected) throws IOException, InterruptedException {
        byte[] guestNonce = MultiplayerCrypto.randomBytes(MultiplayerCrypto.NONCE_BYTES);
        byte[] hello = WireProtocol.encodeClientHello(sharedKey, sessionId, contentHash, mode, guestNonce);
        assertRawHelloReply(host, hello, expected);
    }

    private static void assertRawHelloReply(
            RestrictedMultiplayerHost host,
            byte[] helloBytes,
            MultiplayerRejectionReason expected) throws IOException, InterruptedException {
        try (Socket raw = new Socket("127.0.0.1", host.boundPort())) {
            raw.setSoTimeout(2_000);
            raw.getOutputStream().write(helloBytes);
            raw.getOutputStream().flush();
            WireProtocol.ServerHello reply = WireProtocol.readServerHello(raw.getInputStream());
            assertEquals(WireProtocol.MSG_SERVER_REJECT, reply.msgType());
            assertEquals(expected, MultiplayerRejectionReason.fromWireCode(reply.statusCode()));
        }
        assertRejectionComplete(host, expected);
    }

    private static void assertRejectionComplete(
            RestrictedMultiplayerHost host, MultiplayerRejectionReason expected) throws InterruptedException {
        // The peer can receive the rejection or EOF before the worker releases its handshake slot.
        awaitCondition(() -> !host.handshakeInProgress(), 2_000);
        assertEquals(expected, host.status().lastDisconnectReason());
    }

    private static void awaitCondition(BooleanSupplier condition, long timeoutMillis) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(timeoutMillis);
        while (System.nanoTime() < deadline) {
            if (condition.getAsBoolean()) {
                return;
            }
            Thread.sleep(10);
        }
        assertTrue(condition.getAsBoolean(), "Condition not satisfied within " + timeoutMillis + " ms");
    }

    private static final class MutableClock extends Clock {
        private final AtomicReference<Instant> current;

        MutableClock(AtomicReference<Instant> current) {
            this.current = current;
        }

        @Override
        public ZoneOffset getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(java.time.ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return current.get();
        }
    }
}
