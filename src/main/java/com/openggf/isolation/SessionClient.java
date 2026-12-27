package com.openggf.isolation;

import com.openggf.platform.PcmDevice;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.Objects;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.locks.LockSupport;
import java.util.function.Supplier;

/**
 * Trusted player endpoint. Neither the UI nor the watchdog waits for the worker.
 * One bounded exchange may be outstanding. Slow rendering drops stale pictures.
 */
public final class SessionClient implements AutoCloseable {
    public enum State { STARTING, PLAYING, SAVING, FINISHED, CANCELLED, FAILED, TIMEOUT }
    /** The host alone chooses the message. Never present text provided by a failed worker. */
    public enum Stage { OPEN_SAVE, LAUNCH, LOAD_PACKAGE, GAME, SAVE }
    private volatile Stage stage = Stage.OPEN_SAVE;
    private final SessionLauncher launcher;
    private final SessionPlan plan;
    private final String profile;
    private final SessionProfiles profiles;
    private final Supplier<PcmDevice> audio;
    private final SessionSettings settings;
    private final long startupBudget;
    private final long frameBudget;
    private final AtomicReference<SessionTransport> transport = new AtomicReference<>();
    private final AtomicReference<State> state = new AtomicReference<>(State.STARTING);
    private final byte[] latest = new byte[SessionWire.VIDEO_BYTES];
    private volatile long deadline;
    private volatile long lastUpdated;
    private volatile long accepted;
    private volatile boolean audioUnavailable;
    private volatile SessionWire.Controls controls = SessionWire.Controls.BUTTONS;
    private volatile boolean paused;
    private volatile boolean checkpoint;
    private SessionInput pending = SessionInput.NONE;
    private SessionInput current = SessionInput.NONE;
    private boolean unread;
    private long presented;

    /** Pass null profiles for a trial. No host save read or write is then possible. */
    public SessionClient(SessionLauncher launcher, SessionPlan plan, SessionProfiles profiles,
                         Supplier<PcmDevice> audio) {
        this(launcher, plan, profiles, audio, SessionSettings.DEFAULT, false, 60_000, 12_000);
    }

    SessionClient(SessionLauncher launcher, SessionPlan plan, SessionProfiles profiles,
                  Supplier<PcmDevice> audio, SessionSettings settings, boolean guest,
                  long startupMillis, long frameMillis) {
        this.launcher = Objects.requireNonNull(launcher);
        this.plan = Objects.requireNonNull(plan);
        this.profiles = profiles;
        profile = profiles == null ? null : plan.saveProfile(guest);
        this.audio = audio;
        this.settings = Objects.requireNonNull(settings);
        startupBudget = TimeUnit.MILLISECONDS.toNanos(startupMillis);
        frameBudget = TimeUnit.MILLISECONDS.toNanos(frameMillis);
        lastUpdated = System.nanoTime();
        deadline = lastUpdated + startupBudget;
        start("mod-session-watchdog", this::watch);
        start("mod-session-stream", this::exchange);
    }

    static void start(String name, Runnable task) {
        Thread thread = new Thread(task, name);
        thread.setDaemon(true);
        thread.start();
    }

    String saveProfile() { return profile; }
    public State state() { return state.get(); }
    public Stage stage() { return stage; }
    public long acceptedFrames() { return accepted; }
    public boolean audioUnavailable() { return audioUnavailable; }
    SessionWire.Controls controls() { return controls; }

    public synchronized void pause(boolean value) {
        current = pending = SessionInput.NONE;
        unread = false;
        lastUpdated = System.nanoTime();
        if (value && !paused) checkpoint = true;
        paused = value;
    }

    public synchronized void update(SessionInput next) {
        lastUpdated = System.nanoTime();
        // Preserve a brief tap while a presentation is in flight. Never retain a queue of events.
        current = Objects.requireNonNull(next);
        pending = unread ? new SessionInput(pending.first() | next.first(), pending.second() | next.second(),
                pending.rewind() || next.rewind(), pending.back() || next.back(),
                pending.details() || next.details(), next.x(), next.y(),
                pending.pressed() || next.pressed(), pending.wheel() + next.wheel(),
                pending.typing().append(next.typing())) : next;
        unread = true;
    }

    private synchronized SessionInput takeInput() {
        if (System.nanoTime() - lastUpdated > 250_000_000L) return SessionInput.NONE;
        if (!unread) return new SessionInput(current.first(), current.second(), current.rewind(),
                false, false, current.x(), current.y(), false, 0, current.typing().repeat());
        unread = false;
        return pending;
    }

    /** A direct, fixed-size RGBA buffer owned by the trusted GL thread. */
    public synchronized boolean copyLatest(ByteBuffer target) {
        if (presented == accepted) return false;
        target.clear();
        target.put(latest).flip();
        presented = accepted;
        return true;
    }

    private synchronized void publish(SessionWire.Picture picture) {
        System.arraycopy(picture.rgba, 0, latest, 0, latest.length);
        controls = picture.controls;
        accepted++;
    }

    public void finish() {
        if (profiles == null || state.get() == State.STARTING) {
            close();
        } else {
            state.compareAndSet(State.PLAYING, State.SAVING);
        }
    }

    private boolean active() {
        return switch (state.get()) {
            case STARTING, PLAYING, SAVING -> true;
            default -> false;
        };
    }

    private void end(State result) {
        state.updateAndGet(old -> switch (old) {
            case STARTING, PLAYING, SAVING -> result;
            default -> old;
        });
    }

    private void watch() {
        while (active()) {
            long now = System.nanoTime();
            if (now - deadline > 0) {
                end(State.TIMEOUT);
                break;
            }
            LockSupport.parkNanos(50_000_000);
        }
        release();
    }

    private void release() {
        SessionTransport endpoint = transport.getAndSet(null);
        if (endpoint != null) endpoint.close();
    }

    private void exchange() {
        PcmDevice device = null;
        try {
            if (!active()) return;
            byte[] prior = profiles == null ? new byte[0] : profiles.begin(profile);
            stage = Stage.LAUNCH;
            SessionTransport endpoint = Objects.requireNonNull(launcher.launch());
            transport.set(endpoint);
            if (!active()) return;
            var in = new DataInputStream(new BufferedInputStream(endpoint.input(), 65536));
            var out = new DataOutputStream(new BufferedOutputStream(endpoint.output(), 65536));
            SessionWire.sendVersion(out);
            SessionWire.expect(in.readInt(), SessionWire.HELLO);
            if (!active()) return;
            stage = Stage.LOAD_PACKAGE;
            SessionWire.start(out, plan, prior, settings);
            SessionWire.expect(in.readInt(), SessionWire.READY);
            stage = Stage.GAME;
            var picture = new SessionWire.Picture();
            if (audio != null) {
                try {
                    device = audio.get();
                    device.initialize();
                } catch (IllegalStateException | IllegalArgumentException | SecurityException | LinkageError unavailable) {
                    closeAudio(device);
                    audioUnavailable = true;
                    device = null;
                }
            }
            int sequence = 0;
            long nextCheckpoint = System.nanoTime() + TimeUnit.SECONDS.toNanos(15);
            while (active() && state.get() != State.SAVING) {
                // Only the player requests checkpoints. A worker cannot choose the write rate.
                if (profiles != null && state.get() == State.PLAYING && (checkpoint
                        || !paused && System.nanoTime() - nextCheckpoint >= 0)) {
                    checkpoint = false;
                    prior = save(in, out, prior, SessionWire.CHECKPOINT);
                    stage = Stage.GAME;
                    nextCheckpoint = System.nanoTime() + TimeUnit.SECONDS.toNanos(15);
                    deadline = System.nanoTime() + frameBudget;
                    // Finish or cancellation may have arrived during the checkpoint reply.
                    // Recheck state before issuing another STEP to a paused game.
                    continue;
                }
                // If focus was lost during launch, finish the first frame so we can checkpoint
                // and the player can offer Resume. Never keep stepping behind a suspended window.
                if (paused && state.get() == State.PLAYING) {
                    deadline = System.nanoTime() + frameBudget;
                    LockSupport.parkNanos(10_000_000);
                    continue;
                }
                long start = System.nanoTime();
                SessionWire.request(out, sequence, takeInput());
                picture.read(in, sequence++);
                if (!active()) return;
                deadline = System.nanoTime() + frameBudget;
                if (picture.controls == SessionWire.Controls.OVER) {
                    finish();
                    continue;
                }
                publish(picture);
                state.compareAndSet(State.STARTING, State.PLAYING);
                if (device != null) {
                    try {
                        play(device, picture);
                    } catch (IllegalStateException | IllegalArgumentException | SecurityException | LinkageError unavailable) {
                        closeAudio(device);
                        audioUnavailable = true;
                        device = null;
                    }
                }
                // A peer cannot drive the host above 90 transfers per second.
                LockSupport.parkNanos(11_111_111L - (System.nanoTime() - start));
            }
            if (profiles != null && state.get() == State.SAVING) {
                save(in, out, prior, SessionWire.SAVE_AND_EXIT);
                end(State.FINISHED);
            }
        } catch (IOException | IllegalStateException | IllegalArgumentException | SecurityException | LinkageError failed) {
            end(State.FAILED);
        } finally {
            end(State.FAILED);
            release();
            closeAudio(device);
        }
    }

    private byte[] save(DataInputStream in, DataOutputStream out, byte[] prior, int command)
            throws IOException {
        stage = Stage.SAVE;
        out.writeByte(command);
        out.flush();
        SessionWire.expect(in.readUnsignedByte(), SessionWire.SAVED);
        byte[] next = SessionWire.readSave(in);
        if (active() && !java.util.Arrays.equals(next, prior)) profiles.commit(profile, next);
        return next;
    }

    private static void play(PcmDevice device, SessionWire.Picture picture) {
        int offset = 0;
        while (offset < picture.frames && device.update().queuedBuffers() < 4) {
            int frames = Math.min(PcmDevice.BUFFER_STEREO_FRAMES, picture.frames - offset);
            if (offset > 0) System.arraycopy(picture.pcm, offset * 2, picture.pcm, 0, frames * 2);
            int written = device.writeAvailable(picture.pcm, frames, SessionWire.AUDIO_RATE);
            if (written != frames) break;
            offset += frames;
        }
    }

    private static void closeAudio(PcmDevice device) {
        if (device != null) {
            try { device.close(); } catch (IllegalStateException | SecurityException | LinkageError ignored) { }
        }
    }

    /** Cancellation is non-blocking even if the worker is no longer reading its pipe. */
    @Override public void close() { end(State.CANCELLED); }
}
