package com.openggf.isolation.multiplayer;

import java.io.IOException;
import java.io.OutputStream;
import java.net.Socket;
import java.time.Clock;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.LongSupplier;

/**
 * Trusted host-side client for joining a single pre-paired restricted multiplayer host.
 *
 * <p>Requires both an explicit out-of-band {@link MultiplayerInvitation} and the guest's own
 * locally computed {@link ContentHash}. Only host-sampled 11-bit logical button masks are sent
 * over the authenticated encrypted channel.
 */
public final class RestrictedMultiplayerClient implements AutoCloseable {
    public enum ClientState {
        CREATED,
        CONNECTING,
        CONNECTED,
        CLOSED
    }

    public record ClientStatus(
            ClientState state,
            MultiplayerMode mode,
            ContentHash contentHash,
            boolean connected,
            MultiplayerRejectionReason lastDisconnectReason,
            long acceptedInputFrames,
            long droppedOutboundMasks) {
    }

    private final MultiplayerInvitation invitation;
    private final ContentHash localContentHash;
    private final MultiplayerLimits limits;
    private final MultiplayerTransportFactory transportFactory;
    private final Clock clock;
    private final LongSupplier nanoClock;

    private final AtomicReference<ClientState> state = new AtomicReference<>(ClientState.CREATED);
    private final AtomicReference<SessionConnection> activeSession = new AtomicReference<>();
    private final AtomicReference<MultiplayerRejectionReason> lastDisconnectReason = new AtomicReference<>();

    private RestrictedMultiplayerClient(Builder builder) {
        this.invitation = Objects.requireNonNull(builder.invitation, "invitation");
        this.localContentHash = Objects.requireNonNull(builder.localContentHash, "localContentHash");
        this.limits = Objects.requireNonNull(builder.limits, "limits");
        this.transportFactory = Objects.requireNonNull(builder.transportFactory, "transportFactory");
        this.clock = Objects.requireNonNull(builder.clock, "clock");
        this.nanoClock = Objects.requireNonNull(builder.nanoClock, "nanoClock");
    }

    public static Builder builder(MultiplayerInvitation invitation, ContentHash localContentHash) {
        return new Builder(invitation, localContentHash);
    }

    /**
     * Connects to the invited host, performs mutual HMAC-SHA256 authentication, waits for host
     * user consent, and starts the encrypted controller-only session.
     */
    public void connect() throws IOException {
        if (!state.compareAndSet(ClientState.CREATED, ClientState.CONNECTING)) {
            throw new IllegalStateException("Client cannot connect from state " + state.get());
        }
        if (invitation.isExpired(clock.instant())) {
            failConnect(MultiplayerRejectionReason.INVITATION_EXPIRED);
            throw new MultiplayerRejectedException(
                    MultiplayerRejectionReason.INVITATION_EXPIRED,
                    "Invitation has already expired");
        }
        if (!localContentHash.equals(invitation.contentHash())) {
            failConnect(MultiplayerRejectionReason.CONTENT_HASH_MISMATCH);
            throw new MultiplayerRejectedException(
                    MultiplayerRejectionReason.CONTENT_HASH_MISMATCH,
                    "Local content hash does not match invitation content hash");
        }

        byte[] sharedKey = null;
        Socket socket = null;
        boolean handedOff = false;
        try {
            sharedKey = invitation.copySharedKey();
            byte[] sessionId = invitation.sessionId();
            byte[] hashBytes = localContentHash.toByteArray();
            byte[] guestNonce = MultiplayerCrypto.randomBytes(MultiplayerCrypto.NONCE_BYTES);

            int connectTimeoutMillis = Math.toIntExact(
                    Math.min(Integer.MAX_VALUE, limits.handshakeTimeout().toMillis()));
            long serverWaitMillis = limits.handshakeTimeout().toMillis()
                    + limits.consentTimeout().toMillis() + 1_000L;
            int readTimeoutMillis = Math.toIntExact(Math.min(Integer.MAX_VALUE, serverWaitMillis));

            socket = transportFactory.connectSocket(
                    invitation.hostAddress(),
                    invitation.port(),
                    connectTimeoutMillis,
                    readTimeoutMillis);

            byte[] helloFrame = WireProtocol.encodeClientHello(
                    sharedKey,
                    sessionId,
                    localContentHash,
                    invitation.mode(),
                    guestNonce);
            OutputStream out = socket.getOutputStream();
            out.write(helloFrame);
            out.flush();

            WireProtocol.ServerHello reply = WireProtocol.readServerHello(socket.getInputStream());
            byte[] expectedServerMac = WireProtocol.computeServerHelloMac(
                    sharedKey,
                    reply.msgType(),
                    reply.statusCode(),
                    sessionId,
                    hashBytes,
                    invitation.mode().wireCode(),
                    guestNonce,
                    reply.hostNonce());
            if (!MultiplayerCrypto.constantTimeEquals(expectedServerMac, reply.mac())) {
                failConnect(MultiplayerRejectionReason.AUTHENTICATION_FAILED);
                throw new MultiplayerRejectedException(
                        MultiplayerRejectionReason.AUTHENTICATION_FAILED,
                        "Host authentication failed");
            }
            if (reply.msgType() == WireProtocol.MSG_SERVER_REJECT) {
                MultiplayerRejectionReason reason = MultiplayerRejectionReason.fromWireCode(reply.statusCode());
                failConnect(reason);
                throw new MultiplayerRejectedException(reason, "Host rejected join request: " + reason);
            }
            if (reply.statusCode() != 0) {
                failConnect(MultiplayerRejectionReason.PROTOCOL_VIOLATION);
                throw new MultiplayerRejectedException(
                        MultiplayerRejectionReason.PROTOCOL_VIOLATION,
                        "Non-zero accept status code");
            }

            MultiplayerCrypto.SessionKeys sessionKeys = MultiplayerCrypto.deriveSessionKeys(
                    sharedKey,
                    sessionId,
                    hashBytes,
                    invitation.mode().wireCode(),
                    reply.hostNonce(),
                    guestNonce);

            SessionConnection session = new SessionConnection(
                    socket,
                    sessionKeys,
                    sessionId,
                    hashBytes,
                    false,
                    invitation.mode(),
                    limits,
                    nanoClock,
                    this::onSessionClosed);
            activeSession.set(session);
            if (!state.compareAndSet(ClientState.CONNECTING, ClientState.CONNECTED)) {
                session.close(MultiplayerRejectionReason.PEER_DISCONNECTED, true);
                activeSession.compareAndSet(session, null);
                throw new IOException("Client closed while connecting");
            }
            handedOff = true;
            session.start();
        } catch (IllegalStateException e) {
            failConnect(MultiplayerRejectionReason.INVITATION_REVOKED);
            throw new MultiplayerRejectedException(
                    MultiplayerRejectionReason.INVITATION_REVOKED,
                    e.getMessage());
        } catch (IOException e) {
            if (state.get() == ClientState.CONNECTING) {
                failConnect(MultiplayerRejectionReason.PEER_DISCONNECTED);
            }
            throw e;
        } finally {
            MultiplayerCrypto.zeroize(sharedKey);
            if (!handedOff) {
                MultiplayerTransportFactory.closeQuietly(socket);
            }
        }
    }

    /** Submits the guest host's locally sampled 11-bit logical button mask (non-blocking, coalescing). */
    public void submitLocalMask(int logicalMask) {
        SessionConnection session = activeSession.get();
        if (session != null) {
            session.submitLocalMask(logicalMask);
        }
    }

    /**
     * Polls the host's mirrored logical button mask in {@link MultiplayerMode#MIRRORED_INPUT} mode.
     * Always returns {@link LogicalControllerMask#NEUTRAL} ({@code 0}) in
     * {@link MultiplayerMode#REMOTE_SECOND_CONTROLLER} mode or when disconnected/stale.
     */
    public int pollRemoteMask() {
        SessionConnection session = activeSession.get();
        return session != null ? session.pollRemoteMask() : LogicalControllerMask.NEUTRAL;
    }

    /** Polls the host's mirrored input sample with freshness/sequence metadata. */
    public RemoteInputSample pollRemoteSample() {
        SessionConnection session = activeSession.get();
        return session != null ? session.pollRemoteSample() : RemoteInputSample.disconnected();
    }

    public ClientState state() {
        return state.get();
    }

    public ClientStatus status() {
        SessionConnection session = activeSession.get();
        return new ClientStatus(
                state.get(),
                invitation.mode(),
                localContentHash,
                session != null && session.isConnected(),
                lastDisconnectReason.get(),
                session != null ? session.acceptedInputFrames() : 0L,
                session != null ? session.droppedOutboundMasks() : 0L);
    }

    @Override
    public void close() {
        state.set(ClientState.CLOSED);
        SessionConnection session = activeSession.get();
        if (session != null) {
            session.close(MultiplayerRejectionReason.PEER_DISCONNECTED, true);
        }
    }

    private void failConnect(MultiplayerRejectionReason reason) {
        lastDisconnectReason.compareAndSet(null, reason);
        state.set(ClientState.CLOSED);
    }

    private void onSessionClosed(MultiplayerRejectionReason reason) {
        lastDisconnectReason.compareAndSet(null, reason);
        state.set(ClientState.CLOSED);
    }

    public static final class Builder {
        private final MultiplayerInvitation invitation;
        private final ContentHash localContentHash;
        private MultiplayerLimits limits = MultiplayerLimits.defaults();
        private MultiplayerTransportFactory transportFactory = MultiplayerTransportFactory.plainTcp();
        private Clock clock = Clock.systemUTC();
        private LongSupplier nanoClock = System::nanoTime;

        private Builder(MultiplayerInvitation invitation, ContentHash localContentHash) {
            this.invitation = Objects.requireNonNull(invitation, "invitation");
            this.localContentHash = Objects.requireNonNull(localContentHash, "localContentHash");
        }

        public Builder limits(MultiplayerLimits limits) {
            this.limits = Objects.requireNonNull(limits, "limits");
            return this;
        }

        public Builder transportFactory(MultiplayerTransportFactory transportFactory) {
            this.transportFactory = Objects.requireNonNull(transportFactory, "transportFactory");
            return this;
        }

        public Builder clock(Clock clock) {
            this.clock = Objects.requireNonNull(clock, "clock");
            return this;
        }

        public Builder nanoClock(LongSupplier nanoClock) {
            this.nanoClock = Objects.requireNonNull(nanoClock, "nanoClock");
            return this;
        }

        public RestrictedMultiplayerClient build() {
            return new RestrictedMultiplayerClient(this);
        }
    }
}
