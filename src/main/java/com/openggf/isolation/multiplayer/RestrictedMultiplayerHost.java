package com.openggf.isolation.multiplayer;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketException;
import java.net.SocketTimeoutException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.function.LongSupplier;

/**
 * Trusted host service for Phase 7 restricted two-player controller multiplayer.
 *
 * <p>Host-only API for UI/CLI integration:
 * <ol>
 *   <li>Construct with the locally verified {@link ContentHash} and call {@link #start()}.</li>
 *   <li>Call {@link #createInvitation()} (or {@link #createInvitation(String, Duration)}) when the
 *       user explicitly chooses to invite one second player, and share {@link MultiplayerInvitation#toToken()}
 *       out-of-band.</li>
 *   <li>Observe {@link #pendingJoinRequest()} (or register {@link #setConsentListener(Consumer)})
 *       and call {@link #approveJoin(String)} or {@link #denyJoin(String)} for explicit user consent.</li>
 *   <li>Poll {@link #pollSecondPlayerMask()} each gameplay tick to obtain a single sanitized
 *       11-bit logical button mask (always fails closed to {@code 0} when disconnected or stale).</li>
 *   <li>Call {@link #stop()} / {@link #close()} to tear down sockets, threads, and secret keys.</li>
 * </ol>
 */
public final class RestrictedMultiplayerHost implements AutoCloseable {
    private static final int MAX_REPLAY_NONCES_PER_INVITATION = 128;
    private static final long THREAD_JOIN_TIMEOUT_MILLIS = 2_000L;
    private static final HexFormat HEX = HexFormat.of();

    public enum HostState {
        CREATED,
        LISTENING,
        AWAITING_CONSENT,
        CONNECTED,
        CLOSED
    }

    public record HostStatus(
            HostState state,
            int boundPort,
            MultiplayerMode mode,
            ContentHash contentHash,
            boolean hasActiveInvitation,
            boolean hasPendingJoin,
            boolean peerConnected,
            MultiplayerRejectionReason lastDisconnectReason,
            long acceptedInputFrames,
            long droppedOutboundMasks,
            long rejectedConnections) {
    }

    private enum ConsentDecision {
        APPROVED,
        DENIED,
        HOST_SHUTDOWN
    }

    private static final class ActiveInvitation {
        final byte[] sessionId;
        final byte[] sharedKey;
        final String sessionIdHex;
        final Instant expiresAt;
        final Set<String> seenGuestNonces = new HashSet<>();
        boolean revoked;

        ActiveInvitation(MultiplayerInvitation invitation) {
            this.sessionId = invitation.sessionId();
            this.sharedKey = invitation.copySharedKey();
            this.sessionIdHex = invitation.sessionIdHex();
            this.expiresAt = invitation.expiresAt();
        }

        synchronized boolean isRevoked() {
            return revoked;
        }

        synchronized byte[] copyKeyIfActive() {
            return revoked ? null : sharedKey.clone();
        }

        synchronized boolean recordGuestNonce(byte[] guestNonce) {
            if (seenGuestNonces.size() >= MAX_REPLAY_NONCES_PER_INVITATION) {
                return false;
            }
            return seenGuestNonces.add(HEX.formatHex(guestNonce));
        }

        synchronized void revokeAndScrub() {
            revoked = true;
            MultiplayerCrypto.zeroize(sharedKey);
            seenGuestNonces.clear();
        }
    }

    private record PendingConsent(
            PendingJoinRequest request,
            CompletableFuture<ConsentDecision> decision) {
    }

    private final ContentHash contentHash;
    private final MultiplayerMode mode;
    private final InetAddress bindAddress;
    private final int configuredPort;
    private final MultiplayerLimits limits;
    private final MultiplayerTransportFactory transportFactory;
    private final Clock clock;
    private final LongSupplier nanoClock;
    private final FrameRateLimiter connectionLimiter;

    private final Object lifecycleLock = new Object();
    private final AtomicReference<HostState> state = new AtomicReference<>(HostState.CREATED);
    private final AtomicReference<ActiveInvitation> activeInvitation = new AtomicReference<>();
    private final AtomicReference<PendingConsent> pendingConsent = new AtomicReference<>();
    private final AtomicReference<SessionConnection> activeSession = new AtomicReference<>();
    private final AtomicReference<Consumer<PendingJoinRequest>> consentListener;
    private final AtomicReference<MultiplayerRejectionReason> lastDisconnectReason = new AtomicReference<>();
    private final AtomicBoolean handshakeInProgress = new AtomicBoolean(false);
    private final AtomicLong totalAcceptedInputFrames = new AtomicLong();
    private final AtomicLong totalDroppedOutboundMasks = new AtomicLong();
    private final AtomicLong rejectedConnections = new AtomicLong();

    private ServerSocket serverSocket;
    private Thread acceptThread;
    private volatile Thread handshakeThread;

    private RestrictedMultiplayerHost(Builder builder) {
        this.contentHash = Objects.requireNonNull(builder.contentHash, "contentHash");
        this.mode = Objects.requireNonNull(builder.mode, "mode");
        this.bindAddress = Objects.requireNonNull(builder.bindAddress, "bindAddress");
        this.configuredPort = builder.port;
        this.limits = Objects.requireNonNull(builder.limits, "limits");
        this.transportFactory = Objects.requireNonNull(builder.transportFactory, "transportFactory");
        this.clock = Objects.requireNonNull(builder.clock, "clock");
        this.nanoClock = Objects.requireNonNull(builder.nanoClock, "nanoClock");
        this.consentListener = new AtomicReference<>(builder.consentListener);
        this.connectionLimiter = new FrameRateLimiter(
                limits.maxConnectionAttemptsPerWindow(),
                limits.maxConnectionAttemptsPerWindow(),
                limits.connectionRateWindow().toNanos(),
                nanoClock.getAsLong());
    }

    public static Builder builder(ContentHash contentHash) {
        return new Builder(contentHash);
    }

    /** Binds the listening socket and begins accepting pre-paired connection attempts. */
    public void start() throws IOException {
        synchronized (lifecycleLock) {
            HostState current = state.get();
            if (current == HostState.CLOSED) {
                throw new IllegalStateException("Host is already closed");
            }
            if (current != HostState.CREATED) {
                return;
            }
            serverSocket = transportFactory.bindServerSocket(bindAddress, configuredPort);
            state.set(HostState.LISTENING);
            acceptThread = new Thread(this::runAcceptLoop, "openggf-iso-mp-host-accept");
            acceptThread.setDaemon(true);
            acceptThread.start();
        }
    }

    /** Returns the bound local TCP port, or {@code -1} if not listening. */
    public int boundPort() {
        synchronized (lifecycleLock) {
            return serverSocket != null ? serverSocket.getLocalPort() : -1;
        }
    }

    /** Registers or clears the callback invoked when an authenticated peer awaits user consent. */
    public void setConsentListener(Consumer<PendingJoinRequest> listener) {
        consentListener.set(listener);
    }

    /**
     * Generates a fresh single-use invitation using the host's bound address and default TTL.
     * Any previous unused invitation is immediately revoked and scrubbed.
     */
    public MultiplayerInvitation createInvitation() {
        return createInvitation(bindAddress.getHostAddress(), limits.defaultInvitationTtl());
    }

    /**
     * Generates a fresh single-use invitation bound to this host's {@link ContentHash} and
     * {@link MultiplayerMode}. Any previous unused invitation is immediately revoked and scrubbed.
     */
    public MultiplayerInvitation createInvitation(String advertisedHostAddress, Duration ttl) {
        Objects.requireNonNull(advertisedHostAddress, "advertisedHostAddress");
        Objects.requireNonNull(ttl, "ttl");
        if (ttl.compareTo(Duration.ofMillis(100)) < 0 || ttl.compareTo(MultiplayerLimits.MAX_INVITATION_TTL) > 0) {
            throw new IllegalArgumentException("Invitation TTL out of range: " + ttl);
        }
        synchronized (lifecycleLock) {
            HostState current = state.get();
            if (current == HostState.CREATED || current == HostState.CLOSED) {
                throw new IllegalStateException("Host must be running to create an invitation (state=" + current + ")");
            }
            int port = serverSocket.getLocalPort();
            Instant expiresAt = clock.instant().plus(ttl);
            MultiplayerInvitation invitation = MultiplayerInvitation.createFresh(
                    contentHash, mode, advertisedHostAddress, port, expiresAt);
            ActiveInvitation previous = activeInvitation.getAndSet(new ActiveInvitation(invitation));
            if (previous != null) {
                previous.revokeAndScrub();
            }
            return invitation;
        }
    }

    /** Revokes and scrubs any currently active invitation. Does not disconnect an already connected peer. */
    public void revokeInvitation() {
        ActiveInvitation previous = activeInvitation.getAndSet(null);
        if (previous != null) {
            previous.revokeAndScrub();
        }
    }

    /** Returns the currently waiting authenticated join request, if any. */
    public Optional<PendingJoinRequest> pendingJoinRequest() {
        PendingConsent current = pendingConsent.get();
        return current != null ? Optional.of(current.request()) : Optional.empty();
    }

    /** Explicitly approves a pending join request by its opaque {@code requestId}. */
    public boolean approveJoin(String requestId) {
        return completeConsent(requestId, ConsentDecision.APPROVED);
    }

    /** Explicitly denies a pending join request by its opaque {@code requestId}. */
    public boolean denyJoin(String requestId) {
        return completeConsent(requestId, ConsentDecision.DENIED);
    }

    /**
     * Non-blocking poll for the remote second player's current sanitized 11-bit logical button mask.
     *
     * <p>Always returns {@link LogicalControllerMask#NEUTRAL} ({@code 0}) when no peer is
     * connected or when remote input has gone stale past {@link MultiplayerLimits#inputStaleTimeout()}.
     */
    public int pollSecondPlayerMask() {
        SessionConnection session = activeSession.get();
        return session != null ? session.pollRemoteMask() : LogicalControllerMask.NEUTRAL;
    }

    /** Non-blocking poll returning the remote player's mask together with freshness/sequence metadata. */
    public RemoteInputSample pollSecondPlayerSample() {
        SessionConnection session = activeSession.get();
        return session != null ? session.pollRemoteSample() : RemoteInputSample.disconnected();
    }

    /**
     * Submits the host's own locally sampled logical button mask in {@link MultiplayerMode#MIRRORED_INPUT}
     * mode. Ignored in {@link MultiplayerMode#REMOTE_SECOND_CONTROLLER} mode or when disconnected.
     */
    public void submitHostMask(int logicalMask) {
        if (mode != MultiplayerMode.MIRRORED_INPUT) {
            return;
        }
        SessionConnection session = activeSession.get();
        if (session != null) {
            session.submitLocalMask(logicalMask);
        }
    }

    /** Disconnects the currently connected peer (if any) while keeping the host listening. */
    public void disconnectPeer() {
        SessionConnection session = activeSession.getAndSet(null);
        if (session != null) {
            session.close(MultiplayerRejectionReason.HOST_SHUTDOWN, true);
            accumulateSessionCounters(session);
        }
        state.compareAndSet(HostState.CONNECTED, HostState.LISTENING);
    }

    public HostState state() {
        return state.get();
    }

    /** A handshake can still hold the single worker slot while the host reports LISTENING. */
    boolean handshakeInProgress() {
        return handshakeInProgress.get();
    }

    public HostStatus status() {
        SessionConnection session = activeSession.get();
        ActiveInvitation invitation = activeInvitation.get();
        boolean invitationActive = invitation != null && !invitation.isRevoked()
                && clock.instant().isBefore(invitation.expiresAt);
        long accepted = totalAcceptedInputFrames.get() + (session != null ? session.acceptedInputFrames() : 0L);
        long dropped = totalDroppedOutboundMasks.get() + (session != null ? session.droppedOutboundMasks() : 0L);
        return new HostStatus(
                state.get(),
                boundPort(),
                mode,
                contentHash,
                invitationActive,
                pendingConsent.get() != null,
                session != null && session.isConnected(),
                lastDisconnectReason.get(),
                accepted,
                dropped,
                rejectedConnections.get());
    }

    /** Idempotently shuts down the host, active peer session, listener socket, threads, and keys. */
    public void stop() {
        ServerSocket socketToClose;
        Thread acceptToJoin;
        Thread handshakeToJoin;
        synchronized (lifecycleLock) {
            if (state.getAndSet(HostState.CLOSED) == HostState.CLOSED) {
                return;
            }
            revokeInvitation();
            PendingConsent pending = pendingConsent.getAndSet(null);
            if (pending != null) {
                pending.decision().complete(ConsentDecision.HOST_SHUTDOWN);
            }
            socketToClose = serverSocket;
            serverSocket = null;
            acceptToJoin = acceptThread;
            acceptThread = null;
            handshakeToJoin = handshakeThread;
        }

        SessionConnection session = activeSession.getAndSet(null);
        if (session != null) {
            session.close(MultiplayerRejectionReason.HOST_SHUTDOWN, true);
            accumulateSessionCounters(session);
        }

        MultiplayerTransportFactory.closeQuietly(socketToClose);
        if (acceptToJoin != null) {
            acceptToJoin.interrupt();
            joinQuietly(acceptToJoin);
        }
        if (handshakeToJoin != null) {
            handshakeToJoin.interrupt();
            joinQuietly(handshakeToJoin);
        }
    }

    @Override
    public void close() {
        stop();
    }

    private boolean completeConsent(String requestId, ConsentDecision decision) {
        if (requestId == null) {
            return false;
        }
        PendingConsent pending = pendingConsent.get();
        if (pending == null || !pending.request().requestId().equals(requestId)) {
            return false;
        }
        return pending.decision().complete(decision);
    }

    private void runAcceptLoop() {
        while (state.get() != HostState.CLOSED) {
            ServerSocket listener;
            synchronized (lifecycleLock) {
                listener = serverSocket;
            }
            if (listener == null || listener.isClosed()) {
                return;
            }
            Socket clientSocket;
            try {
                clientSocket = listener.accept();
            } catch (SocketException e) {
                return;
            } catch (IOException e) {
                if (state.get() == HostState.CLOSED) {
                    return;
                }
                continue;
            }

            if (state.get() == HostState.CLOSED) {
                MultiplayerTransportFactory.closeQuietly(clientSocket);
                return;
            }

            if (!connectionLimiter.tryAcquire(nanoClock.getAsLong())) {
                rejectedConnections.incrementAndGet();
                lastDisconnectReason.set(MultiplayerRejectionReason.FLOOD_LIMIT_EXCEEDED);
                MultiplayerTransportFactory.closeQuietly(clientSocket);
                continue;
            }

            if (activeSession.get() != null || !handshakeInProgress.compareAndSet(false, true)) {
                rejectedConnections.incrementAndGet();
                lastDisconnectReason.set(MultiplayerRejectionReason.SESSION_BUSY);
                MultiplayerTransportFactory.closeQuietly(clientSocket);
                continue;
            }

            Thread worker = new Thread(() -> runHandshake(clientSocket), "openggf-iso-mp-host-handshake");
            worker.setDaemon(true);
            handshakeThread = worker;
            worker.start();
        }
    }

    private void runHandshake(Socket socket) {
        boolean handedOff = false;
        byte[] keyCopy = null;
        try {
            int handshakeTimeoutMillis = Math.toIntExact(
                    Math.min(Integer.MAX_VALUE, limits.handshakeTimeout().toMillis()));
            transportFactory.configureAcceptedSocket(socket, handshakeTimeoutMillis);

            WireProtocol.ClientHello hello = WireProtocol.readClientHello(socket.getInputStream());
            ActiveInvitation invitation = activeInvitation.get();
            if (invitation == null) {
                rejectSilently(MultiplayerRejectionReason.INVITATION_REVOKED);
                return;
            }
            keyCopy = invitation.copyKeyIfActive();
            if (keyCopy == null) {
                rejectSilently(MultiplayerRejectionReason.INVITATION_REVOKED);
                return;
            }

            // Authenticate MAC first before checking session fields so unauthenticated probes get zero oracle.
            byte[] receivedHashBytes = hello.contentHash().toByteArray();
            byte[] expectedMac = WireProtocol.computeClientHelloMac(
                    keyCopy,
                    hello.sessionId(),
                    receivedHashBytes,
                    hello.modeWireCode(),
                    hello.guestNonce());
            if (!MultiplayerCrypto.constantTimeEquals(expectedMac, hello.mac())) {
                rejectSilently(MultiplayerRejectionReason.AUTHENTICATION_FAILED);
                return;
            }

            // Peer is now proven to hold the invitation's pre-shared key.
            Instant now = clock.instant();
            if (invitation.isRevoked()) {
                sendReject(socket.getOutputStream(), keyCopy, hello, MultiplayerRejectionReason.INVITATION_REVOKED);
                return;
            }
            if (!now.isBefore(invitation.expiresAt)) {
                sendReject(socket.getOutputStream(), keyCopy, hello, MultiplayerRejectionReason.INVITATION_EXPIRED);
                return;
            }
            if (!MultiplayerCrypto.constantTimeEquals(invitation.sessionId, hello.sessionId())) {
                sendReject(socket.getOutputStream(), keyCopy, hello, MultiplayerRejectionReason.SESSION_MISMATCH);
                return;
            }
            if (!contentHash.equals(hello.contentHash())) {
                sendReject(socket.getOutputStream(), keyCopy, hello, MultiplayerRejectionReason.CONTENT_HASH_MISMATCH);
                return;
            }
            if (hello.modeWireCode() != mode.wireCode()) {
                sendReject(socket.getOutputStream(), keyCopy, hello, MultiplayerRejectionReason.MODE_MISMATCH);
                return;
            }
            if (!invitation.recordGuestNonce(hello.guestNonce())) {
                sendReject(socket.getOutputStream(), keyCopy, hello, MultiplayerRejectionReason.REPLAY_DETECTED);
                return;
            }
            if (activeSession.get() != null) {
                sendReject(socket.getOutputStream(), keyCopy, hello, MultiplayerRejectionReason.SESSION_BUSY);
                return;
            }

            ConsentDecision decision = awaitUserConsent(invitation, now);
            if (decision == null) {
                sendReject(socket.getOutputStream(), keyCopy, hello, MultiplayerRejectionReason.CONSENT_TIMEOUT);
                return;
            }
            if (decision == ConsentDecision.DENIED) {
                sendReject(socket.getOutputStream(), keyCopy, hello, MultiplayerRejectionReason.CONSENT_DENIED);
                return;
            }
            if (decision == ConsentDecision.HOST_SHUTDOWN || state.get() == HostState.CLOSED) {
                sendReject(socket.getOutputStream(), keyCopy, hello, MultiplayerRejectionReason.HOST_SHUTDOWN);
                return;
            }

            // Re-check invitation after user consent wait (user may have revoked or invitation expired).
            if (invitation.isRevoked() || activeInvitation.get() != invitation) {
                sendReject(socket.getOutputStream(), keyCopy, hello, MultiplayerRejectionReason.INVITATION_REVOKED);
                return;
            }
            if (!clock.instant().isBefore(invitation.expiresAt)) {
                sendReject(socket.getOutputStream(), keyCopy, hello, MultiplayerRejectionReason.INVITATION_EXPIRED);
                return;
            }

            byte[] hostNonce = MultiplayerCrypto.randomBytes(MultiplayerCrypto.NONCE_BYTES);
            byte[] acceptFrame = WireProtocol.encodeServerHello(
                    keyCopy,
                    WireProtocol.MSG_SERVER_ACCEPT,
                    (byte) 0x00,
                    invitation.sessionId,
                    receivedHashBytes,
                    mode.wireCode(),
                    hello.guestNonce(),
                    hostNonce);
            OutputStream out = socket.getOutputStream();
            out.write(acceptFrame);
            out.flush();

            MultiplayerCrypto.SessionKeys sessionKeys = MultiplayerCrypto.deriveSessionKeys(
                    keyCopy,
                    invitation.sessionId,
                    receivedHashBytes,
                    mode.wireCode(),
                    hostNonce,
                    hello.guestNonce());

            // Single-use invitation: consume and scrub immediately upon admitting the peer.
            if (activeInvitation.compareAndSet(invitation, null)) {
                invitation.revokeAndScrub();
            }

            SessionConnection session = new SessionConnection(
                    socket,
                    sessionKeys,
                    invitation.sessionId,
                    receivedHashBytes,
                    true,
                    mode,
                    limits,
                    nanoClock,
                    this::onSessionClosed);
            if (!activeSession.compareAndSet(null, session)) {
                session.close(MultiplayerRejectionReason.SESSION_BUSY, true);
                rejectedConnections.incrementAndGet();
                return;
            }
            if (!state.compareAndSet(HostState.AWAITING_CONSENT, HostState.CONNECTED)) {
                if (activeSession.compareAndSet(session, null)) {
                    session.close(MultiplayerRejectionReason.HOST_SHUTDOWN, true);
                }
                return;
            }
            handedOff = true;
            session.start();
        } catch (MultiplayerRejectedException e) {
            rejectSilently(e.reason());
        } catch (SocketTimeoutException e) {
            rejectSilently(MultiplayerRejectionReason.IDLE_TIMEOUT);
        } catch (IOException e) {
            rejectSilently(MultiplayerRejectionReason.PROTOCOL_VIOLATION);
        } finally {
            MultiplayerCrypto.zeroize(keyCopy);
            if (!handedOff) {
                MultiplayerTransportFactory.closeQuietly(socket);
                state.compareAndSet(HostState.AWAITING_CONSENT, HostState.LISTENING);
            }
            handshakeThread = null;
            handshakeInProgress.set(false);
        }
    }

    private ConsentDecision awaitUserConsent(ActiveInvitation invitation, Instant now) {
        if (!state.compareAndSet(HostState.LISTENING, HostState.AWAITING_CONSENT)) {
            return ConsentDecision.HOST_SHUTDOWN;
        }
        String requestId = HEX.formatHex(MultiplayerCrypto.randomBytes(12));
        Instant consentDeadline = now.plus(limits.consentTimeout());
        PendingJoinRequest request = new PendingJoinRequest(
                requestId,
                invitation.sessionIdHex,
                contentHash,
                mode,
                now,
                consentDeadline);
        CompletableFuture<ConsentDecision> future = new CompletableFuture<>();
        PendingConsent holder = new PendingConsent(request, future);
        pendingConsent.set(holder);
        try {
            Consumer<PendingJoinRequest> listener = consentListener.get();
            if (listener != null) {
                listener.accept(request);
            }
            return future.get(limits.consentTimeout().toMillis(), TimeUnit.MILLISECONDS);
        } catch (TimeoutException e) {
            return null;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return ConsentDecision.HOST_SHUTDOWN;
        } catch (ExecutionException e) {
            return ConsentDecision.DENIED;
        } finally {
            pendingConsent.compareAndSet(holder, null);
        }
    }

    private void sendReject(
            OutputStream out,
            byte[] keyCopy,
            WireProtocol.ClientHello hello,
            MultiplayerRejectionReason reason) {
        rejectedConnections.incrementAndGet();
        lastDisconnectReason.set(reason);
        byte[] hostNonce = MultiplayerCrypto.randomBytes(MultiplayerCrypto.NONCE_BYTES);
        byte[] rejectFrame = WireProtocol.encodeServerHello(
                keyCopy,
                WireProtocol.MSG_SERVER_REJECT,
                reason.wireCode(),
                hello.sessionId(),
                hello.contentHash().toByteArray(),
                hello.modeWireCode(),
                hello.guestNonce(),
                hostNonce);
        try {
            out.write(rejectFrame);
            out.flush();
        } catch (IOException ignored) {
            // Peer already closed socket; rejection already accounted locally.
        }
    }

    private void rejectSilently(MultiplayerRejectionReason reason) {
        rejectedConnections.incrementAndGet();
        lastDisconnectReason.set(reason);
    }

    private void onSessionClosed(MultiplayerRejectionReason reason) {
        lastDisconnectReason.set(reason);
        SessionConnection ended = activeSession.getAndSet(null);
        if (ended != null) {
            accumulateSessionCounters(ended);
        }
        state.compareAndSet(HostState.CONNECTED, HostState.LISTENING);
    }

    private void accumulateSessionCounters(SessionConnection session) {
        totalAcceptedInputFrames.addAndGet(session.acceptedInputFrames());
        totalDroppedOutboundMasks.addAndGet(session.droppedOutboundMasks());
    }

    private static void joinQuietly(Thread thread) {
        try {
            thread.join(THREAD_JOIN_TIMEOUT_MILLIS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    public static final class Builder {
        private final ContentHash contentHash;
        private MultiplayerMode mode = MultiplayerMode.REMOTE_SECOND_CONTROLLER;
        private InetAddress bindAddress = InetAddress.getLoopbackAddress();
        private int port = 0;
        private MultiplayerLimits limits = MultiplayerLimits.defaults();
        private MultiplayerTransportFactory transportFactory = MultiplayerTransportFactory.plainTcp();
        private Consumer<PendingJoinRequest> consentListener;
        private Clock clock = Clock.systemUTC();
        private LongSupplier nanoClock = System::nanoTime;

        private Builder(ContentHash contentHash) {
            this.contentHash = Objects.requireNonNull(contentHash, "contentHash");
        }

        public Builder mode(MultiplayerMode mode) {
            this.mode = Objects.requireNonNull(mode, "mode");
            return this;
        }

        public Builder bindAddress(InetAddress bindAddress) {
            this.bindAddress = Objects.requireNonNull(bindAddress, "bindAddress");
            return this;
        }

        public Builder port(int port) {
            if (port < 0 || port > 65535) {
                throw new IllegalArgumentException("Port out of range: " + port);
            }
            this.port = port;
            return this;
        }

        public Builder limits(MultiplayerLimits limits) {
            this.limits = Objects.requireNonNull(limits, "limits");
            return this;
        }

        public Builder transportFactory(MultiplayerTransportFactory transportFactory) {
            this.transportFactory = Objects.requireNonNull(transportFactory, "transportFactory");
            return this;
        }

        public Builder consentListener(Consumer<PendingJoinRequest> consentListener) {
            this.consentListener = consentListener;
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

        public RestrictedMultiplayerHost build() {
            return new RestrictedMultiplayerHost(this);
        }
    }
}
