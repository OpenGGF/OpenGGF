package com.openggf.isolation.multiplayer;

import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.security.GeneralSecurityException;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.function.LongSupplier;

/**
 * Post-handshake encrypted controller-only session connection shared by host and guest.
 *
 * <p>Enforces directional input permissions, monotonic sequence bounds, inbound flood rate
 * limiting, idle liveness timeout, stale-input fail-closed dropping, single-slot outbound
 * coalescing, and deterministic key zeroization once both I/O threads exit.
 */
final class SessionConnection {
    private static final long THREAD_JOIN_TIMEOUT_MILLIS = 1_500L;

    private record InputSnapshot(int mask, long sequence, long receivedNanos) {
    }

    private final Socket socket;
    private final InputStream inputStream;
    private final OutputStream outputStream;
    private final MultiplayerCrypto.SessionKeys keys;
    private final byte[] sessionId;
    private final byte[] contentHashBytes;
    private final boolean isHost;
    private final boolean canSendInput;
    private final boolean canReceiveInput;
    private final MultiplayerLimits limits;
    private final LongSupplier nanoClock;
    private final Consumer<MultiplayerRejectionReason> onClosed;
    private final FrameRateLimiter inboundLimiter;

    private final Object sendLock = new Object();
    private final Object writeLock = new Object();
    private final AtomicBoolean closed = new AtomicBoolean(false);
    private final AtomicBoolean started = new AtomicBoolean(false);
    private final AtomicBoolean closedCallbackFired = new AtomicBoolean(false);
    private final AtomicInteger liveIoThreads = new AtomicInteger(0);
    private final AtomicReference<InputSnapshot> latestInput = new AtomicReference<>();
    private final AtomicReference<MultiplayerRejectionReason> disconnectReason = new AtomicReference<>();
    private final AtomicLong acceptedInputFrames = new AtomicLong();
    private final AtomicLong droppedOutboundMasks = new AtomicLong();

    private int pendingOutboundMask;
    private boolean hasPendingOutboundMask;
    private long outboundSequence;
    private Thread readerThread;
    private Thread writerThread;

    SessionConnection(
            Socket socket,
            MultiplayerCrypto.SessionKeys keys,
            byte[] sessionId,
            byte[] contentHashBytes,
            boolean isHost,
            MultiplayerMode mode,
            MultiplayerLimits limits,
            LongSupplier nanoClock,
            Consumer<MultiplayerRejectionReason> onClosed) throws IOException {
        this.socket = Objects.requireNonNull(socket, "socket");
        this.keys = Objects.requireNonNull(keys, "keys");
        this.sessionId = sessionId.clone();
        this.contentHashBytes = contentHashBytes.clone();
        this.isHost = isHost;
        this.canSendInput = !isHost || mode == MultiplayerMode.MIRRORED_INPUT;
        this.canReceiveInput = isHost || mode == MultiplayerMode.MIRRORED_INPUT;
        this.limits = Objects.requireNonNull(limits, "limits");
        this.nanoClock = Objects.requireNonNull(nanoClock, "nanoClock");
        this.onClosed = Objects.requireNonNull(onClosed, "onClosed");
        this.inboundLimiter = FrameRateLimiter.perSecond(
                limits.maxInboundFramesPerSecond(),
                limits.maxInboundBurstFrames(),
                nanoClock.getAsLong());

        int idleTimeoutMillis = Math.toIntExact(Math.min(Integer.MAX_VALUE, limits.idleTimeout().toMillis()));
        socket.setSoTimeout(idleTimeoutMillis);
        this.inputStream = socket.getInputStream();
        this.outputStream = socket.getOutputStream();
    }

    void start() {
        if (closed.get() || !started.compareAndSet(false, true)) {
            return;
        }
        liveIoThreads.set(2);
        String role = isHost ? "host" : "guest";
        readerThread = new Thread(this::runReaderLoop, "openggf-iso-mp-" + role + "-reader");
        readerThread.setDaemon(true);
        writerThread = new Thread(this::runWriterLoop, "openggf-iso-mp-" + role + "-writer");
        writerThread.setDaemon(true);
        readerThread.start();
        writerThread.start();
    }

    void submitLocalMask(int logicalMask) {
        if (!canSendInput || closed.get()) {
            return;
        }
        int clean = LogicalControllerMask.sanitize(logicalMask);
        synchronized (sendLock) {
            if (closed.get()) {
                return;
            }
            if (hasPendingOutboundMask) {
                droppedOutboundMasks.incrementAndGet();
            }
            pendingOutboundMask = clean;
            hasPendingOutboundMask = true;
            sendLock.notifyAll();
        }
    }

    int pollRemoteMask() {
        return pollRemoteSample().mask();
    }

    RemoteInputSample pollRemoteSample() {
        if (closed.get()) {
            return RemoteInputSample.disconnected();
        }
        if (!canReceiveInput) {
            return RemoteInputSample.stale(0L, -1L);
        }
        InputSnapshot snap = latestInput.get();
        if (snap == null) {
            return RemoteInputSample.stale(0L, -1L);
        }
        long ageNanos = Math.max(0L, nanoClock.getAsLong() - snap.receivedNanos());
        long ageMillis = ageNanos / 1_000_000L;
        if (ageNanos > limits.inputStaleTimeout().toNanos()) {
            return RemoteInputSample.stale(snap.sequence(), ageMillis);
        }
        return RemoteInputSample.fresh(snap.mask(), snap.sequence(), ageMillis);
    }

    boolean isConnected() {
        return !closed.get();
    }

    MultiplayerRejectionReason disconnectReason() {
        return disconnectReason.get();
    }

    long acceptedInputFrames() {
        return acceptedInputFrames.get();
    }

    long droppedOutboundMasks() {
        return droppedOutboundMasks.get();
    }

    void close(MultiplayerRejectionReason reason, boolean sendGoodbye) {
        if (!closed.compareAndSet(false, true)) {
            awaitThreadsIfExternal();
            return;
        }
        latestInput.set(null);
        disconnectReason.compareAndSet(null, reason);
        if (sendGoodbye) {
            sendGoodbyeBestEffort(reason);
        }
        synchronized (sendLock) {
            sendLock.notifyAll();
        }
        MultiplayerTransportFactory.closeQuietly(socket);
        interruptIfNotCurrent(readerThread);
        interruptIfNotCurrent(writerThread);
        if (!started.get()) {
            destroySecrets();
        } else {
            awaitThreadsIfExternal();
        }
        fireClosedCallback(reason);
    }

    private void runReaderLoop() {
        long lastAcceptedSeq = 0L;
        try {
            byte[] inboundKey = keys.inboundKey(isHost);
            byte[] inboundIvSalt = keys.inboundIvSalt(isHost);
            while (!closed.get()) {
                WireProtocol.DecryptedFrame frame = WireProtocol.readEncryptedFrame(
                        inputStream,
                        inboundKey,
                        inboundIvSalt,
                        sessionId,
                        contentHashBytes,
                        lastAcceptedSeq,
                        limits.maxSequenceGap(),
                        limits.maxSessionFrames());

                long nowNanos = nanoClock.getAsLong();
                if (!inboundLimiter.tryAcquire(nowNanos)) {
                    close(MultiplayerRejectionReason.FLOOD_LIMIT_EXCEEDED, false);
                    return;
                }
                lastAcceptedSeq = frame.sequence();

                switch (frame.frameType()) {
                    case WireProtocol.FRAME_INPUT_STATE -> {
                        if (!canReceiveInput) {
                            close(MultiplayerRejectionReason.PROTOCOL_VIOLATION, false);
                            return;
                        }
                        if (!closed.get()) {
                            latestInput.set(new InputSnapshot(frame.mask(), frame.sequence(), nowNanos));
                            acceptedInputFrames.incrementAndGet();
                        }
                    }
                    case WireProtocol.FRAME_KEEPALIVE -> {
                        // Liveness updated by successful read.
                    }
                    case WireProtocol.FRAME_GOODBYE -> {
                        MultiplayerRejectionReason peerReason =
                                MultiplayerRejectionReason.fromWireCode(frame.goodbyeReasonCode());
                        close(peerReason, false);
                        return;
                    }
                    default -> {
                        close(MultiplayerRejectionReason.PROTOCOL_VIOLATION, false);
                        return;
                    }
                }
            }
        } catch (MultiplayerRejectedException e) {
            close(e.reason(), false);
        } catch (SocketTimeoutException e) {
            close(MultiplayerRejectionReason.IDLE_TIMEOUT, false);
        } catch (EOFException e) {
            close(MultiplayerRejectionReason.PEER_DISCONNECTED, false);
        } catch (IOException e) {
            close(MultiplayerRejectionReason.PEER_DISCONNECTED, false);
        } finally {
            onIoThreadExit();
        }
    }

    private void runWriterLoop() {
        long keepaliveNanos = limits.keepaliveInterval().toNanos();
        long lastSentNanos = nanoClock.getAsLong();
        try {
            while (!closed.get()) {
                int maskToSend = -1;
                boolean sendKeepalive = false;
                synchronized (sendLock) {
                    while (!closed.get()) {
                        if (hasPendingOutboundMask && canSendInput) {
                            maskToSend = pendingOutboundMask;
                            hasPendingOutboundMask = false;
                            break;
                        }
                        long elapsed = Math.max(0L, nanoClock.getAsLong() - lastSentNanos);
                        if (elapsed >= keepaliveNanos) {
                            sendKeepalive = true;
                            break;
                        }
                        long remainingMillis = Math.max(1L, (keepaliveNanos - elapsed + 999_999L) / 1_000_000L);
                        sendLock.wait(remainingMillis);
                    }
                }
                if (closed.get()) {
                    return;
                }
                if (maskToSend >= 0) {
                    writeFrameChecked(WireProtocol.FRAME_INPUT_STATE,
                            new byte[] { (byte) maskToSend, (byte) (maskToSend >>> 8) });
                    lastSentNanos = nanoClock.getAsLong();
                } else if (sendKeepalive) {
                    writeFrameChecked(WireProtocol.FRAME_KEEPALIVE, new byte[0]);
                    lastSentNanos = nanoClock.getAsLong();
                }
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (IOException | GeneralSecurityException e) {
            close(MultiplayerRejectionReason.PEER_DISCONNECTED, false);
        } finally {
            onIoThreadExit();
        }
    }

    private void writeFrameChecked(byte frameType, byte[] plaintext)
            throws IOException, GeneralSecurityException {
        synchronized (writeLock) {
            if (closed.get()) {
                return;
            }
            if (outboundSequence >= limits.maxSessionFrames()) {
                close(MultiplayerRejectionReason.SESSION_LIMIT_REACHED, false);
                return;
            }
            outboundSequence++;
            WireProtocol.writeEncryptedFrame(
                    outputStream,
                    keys.outboundKey(isHost),
                    keys.outboundIvSalt(isHost),
                    sessionId,
                    contentHashBytes,
                    frameType,
                    outboundSequence,
                    plaintext);
        }
    }

    private void sendGoodbyeBestEffort(MultiplayerRejectionReason reason) {
        synchronized (writeLock) {
            if (outboundSequence >= limits.maxSessionFrames()) {
                return;
            }
            outboundSequence++;
            try {
                WireProtocol.writeEncryptedFrame(
                        outputStream,
                        keys.outboundKey(isHost),
                        keys.outboundIvSalt(isHost),
                        sessionId,
                        contentHashBytes,
                        WireProtocol.FRAME_GOODBYE,
                        outboundSequence,
                        new byte[] { reason.wireCode() });
            } catch (IOException | GeneralSecurityException | IllegalStateException ignored) {
                // Best-effort goodbye during teardown.
            }
        }
    }

    private void onIoThreadExit() {
        if (liveIoThreads.decrementAndGet() == 0) {
            destroySecrets();
        }
    }

    private void destroySecrets() {
        keys.destroy();
        MultiplayerCrypto.zeroize(sessionId);
        MultiplayerCrypto.zeroize(contentHashBytes);
    }

    private void fireClosedCallback(MultiplayerRejectionReason reason) {
        if (closedCallbackFired.compareAndSet(false, true)) {
            onClosed.accept(reason);
        }
    }

    private void awaitThreadsIfExternal() {
        Thread current = Thread.currentThread();
        if (current == readerThread || current == writerThread) {
            return;
        }
        joinQuietly(readerThread);
        joinQuietly(writerThread);
    }

    private static void interruptIfNotCurrent(Thread thread) {
        if (thread != null && thread != Thread.currentThread()) {
            thread.interrupt();
        }
    }

    private static void joinQuietly(Thread thread) {
        if (thread == null) {
            return;
        }
        try {
            thread.join(THREAD_JOIN_TIMEOUT_MILLIS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
