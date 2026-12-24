package com.openggf.tools.modsdk;

import com.openggf.audio.output.OpenAlPcmSink;
import com.openggf.audio.output.QueuedPcmSink;
import com.openggf.mods.PreparedTrack;
import com.openggf.mods.StreamedMusicPlayer;

import java.io.IOException;
import java.util.Arrays;
import java.util.Objects;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

/**
 * Live audio preview output routed through the production {@link StreamedMusicPlayer}
 * and {@link OpenAlPcmSink}. Both owners stay confined to one dedicated pump thread.
 */
final class OpenAlAudioPreviewOutput implements AudioPreviewOutput {
    private static final int PRIME_BUFFER_MULTIPLIER = 4;
    private static final int TAIL_SILENCE_BUFFERS = 5;

    private final LinkedBlockingQueue<Command> commands;
    private final AtomicBoolean closed;
    private final AtomicBoolean playing;
    private final Thread worker;
    private final int sampleRate;

    private OpenAlAudioPreviewOutput(Thread worker,
                                     int sampleRate,
                                     LinkedBlockingQueue<Command> commands,
                                     AtomicBoolean closed,
                                     AtomicBoolean playing) {
        this.worker = worker;
        this.sampleRate = sampleRate;
        this.commands = commands;
        this.closed = closed;
        this.playing = playing;
    }

    static OpenAlAudioPreviewOutput open(Consumer<String> warnings) throws IOException {
        Objects.requireNonNull(warnings, "warnings");
        CountDownLatch ready = new CountDownLatch(1);
        AtomicReference<Throwable> startupFailure = new AtomicReference<>();
        int[] negotiatedRate = new int[1];
        LinkedBlockingQueue<Command> queue = new LinkedBlockingQueue<>();
        AtomicBoolean closedFlag = new AtomicBoolean();
        AtomicBoolean playingFlag = new AtomicBoolean();

        Thread thread = new Thread(() -> pumpThread(queue, closedFlag, playingFlag,
                warnings, ready, startupFailure, negotiatedRate), "ggfmod-audio-preview");
        thread.setDaemon(true);
        thread.start();

        try {
            ready.await();
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            closedFlag.set(true);
            queue.offer(Command.closeCommand());
            thread.interrupt();
            throw new IOException("Interrupted while opening audio preview device", interrupted);
        }

        Throwable error = startupFailure.get();
        if (error != null) {
            String message = error.getMessage();
            throw new IOException("Audio output unavailable: "
                    + (message == null || message.isBlank() ? error.getClass().getSimpleName() : message), error);
        }
        return new OpenAlAudioPreviewOutput(thread, negotiatedRate[0], queue, closedFlag, playingFlag);
    }

    @Override
    public int sampleRate() {
        return sampleRate;
    }

    @Override
    public void loadAndPlay(PreparedTrack track) {
        requireOpen();
        Objects.requireNonNull(track, "track");
        if (track.pcm().sampleRate() != sampleRate) {
            throw new IllegalArgumentException("Prepared PCM rate does not match preview output rate");
        }
        commands.offer(Command.loadAndPlay(track));
    }

    @Override
    public void replay() {
        requireOpen();
        commands.offer(Command.replayCommand());
    }

    @Override
    public void stop() {
        if (!closed.get()) {
            commands.offer(Command.stopCommand());
        }
    }

    @Override
    public boolean isPlaying() {
        return !closed.get() && playing.get();
    }

    @Override
    public void close() {
        if (!closed.compareAndSet(false, true)) {
            return;
        }
        playing.set(false);
        commands.offer(Command.closeCommand());
        worker.interrupt();
        try {
            worker.join(2_000L);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        }
    }

    private void requireOpen() {
        if (closed.get()) {
            throw new IllegalStateException("Audio preview output is closed");
        }
    }

    private static void pumpThread(LinkedBlockingQueue<Command> queue,
                                   AtomicBoolean closedFlag,
                                   AtomicBoolean playingFlag,
                                   Consumer<String> warnings,
                                   CountDownLatch ready,
                                   AtomicReference<Throwable> startupFailure,
                                   int[] negotiatedRate) {
        AtomicReference<Throwable> deviceFailure = new AtomicReference<>();
        OpenAlPcmSink sink = null;
        StreamedMusicPlayer player = null;
        try {
            try {
                sink = OpenAlPcmSink.openDefault(deviceFailure::set, warnings);
            } catch (IllegalStateException | UnsatisfiedLinkError error) {
                startupFailure.set(error);
                return;
            }
            int rate = sink.sampleRate();
            player = new StreamedMusicPlayer(rate);
            negotiatedRate[0] = rate;
            ready.countDown();
            runPump(sink, player, queue, closedFlag, playingFlag, deviceFailure, warnings);
        } finally {
            ready.countDown();
            playingFlag.set(false);
            if (player != null) {
                player.close();
            }
            if (sink != null) {
                sink.close();
            }
        }
    }

    private static void runPump(OpenAlPcmSink sink,
                                StreamedMusicPlayer player,
                                LinkedBlockingQueue<Command> queue,
                                AtomicBoolean closedFlag,
                                AtomicBoolean playingFlag,
                                AtomicReference<Throwable> deviceFailure,
                                Consumer<String> warnings) {
        short[] mixScratch = new short[QueuedPcmSink.DEVICE_BUFFER_FRAMES * 2];
        short[] silence = new short[QueuedPcmSink.DEVICE_BUFFER_FRAMES * 2];
        PreparedTrack current = null;
        boolean active = false;
        int tailFlushBuffers = 0;
        boolean reportedFailure = false;

        while (!closedFlag.get()) {
            Command command = pollCommand(queue, active, closedFlag);
            while (command != null) {
                switch (command.kind) {
                    case LOAD_AND_PLAY -> {
                        current = command.track;
                        player.stop();
                        sink.onReverseBoundary();
                        player.play(current);
                        active = true;
                        tailFlushBuffers = 0;
                        playingFlag.set(true);
                    }
                    case REPLAY -> {
                        if (current != null) {
                            player.stop();
                            sink.onReverseBoundary();
                            player.play(current);
                            active = true;
                            tailFlushBuffers = 0;
                            playingFlag.set(true);
                        }
                    }
                    case STOP -> {
                        player.stop();
                        sink.onReverseBoundary();
                        active = false;
                        tailFlushBuffers = 0;
                        playingFlag.set(false);
                    }
                    case CLOSE -> {
                        player.stop();
                        sink.onReverseBoundary();
                        playingFlag.set(false);
                        return;
                    }
                }
                command = queue.poll();
            }

            if (!active) {
                continue;
            }
            Throwable failure = deviceFailure.get();
            if (failure != null) {
                if (!reportedFailure) {
                    reportedFailure = true;
                    String message = failure.getMessage();
                    warnings.accept("Audio output stopped: "
                            + (message == null || message.isBlank() ? failure.getClass().getSimpleName() : message));
                }
                active = false;
                tailFlushBuffers = 0;
                playingFlag.set(false);
                continue;
            }

            int targetQueued = QueuedPcmSink.DEVICE_BUFFER_FRAMES * PRIME_BUFFER_MULTIPLIER;
            while (sink.queuedStereoFrames() < targetQueued) {
                if (player.playing()) {
                    Arrays.fill(mixScratch, (short) 0);
                    int mixed = player.mixInto(mixScratch, QueuedPcmSink.DEVICE_BUFFER_FRAMES);
                    if (mixed > 0) {
                        short[] packet = mixed == QueuedPcmSink.DEVICE_BUFFER_FRAMES
                                ? mixScratch : Arrays.copyOf(mixScratch, mixed * 2);
                        sink.acceptStereoPcm(packet);
                    }
                    if (!player.playing()) {
                        tailFlushBuffers = TAIL_SILENCE_BUFFERS;
                    }
                } else if (tailFlushBuffers > 0) {
                    sink.acceptStereoPcm(silence);
                    tailFlushBuffers--;
                } else {
                    break;
                }
            }
            sink.updateDevice();
            if (!player.playing() && tailFlushBuffers == 0 && sink.queuedStereoFrames() == 0) {
                active = false;
                playingFlag.set(false);
            }
        }
    }

    private static Command pollCommand(LinkedBlockingQueue<Command> queue, boolean active,
                                       AtomicBoolean closedFlag) {
        try {
            return queue.poll(active ? 10L : 50L, TimeUnit.MILLISECONDS);
        } catch (InterruptedException interrupted) {
            if (closedFlag.get()) {
                return Command.closeCommand();
            }
            Thread.currentThread().interrupt();
            return Command.closeCommand();
        }
    }

    private enum CommandKind { LOAD_AND_PLAY, REPLAY, STOP, CLOSE }

    private record Command(CommandKind kind, PreparedTrack track) {
        static Command loadAndPlay(PreparedTrack track) { return new Command(CommandKind.LOAD_AND_PLAY, track); }
        static Command replayCommand() { return new Command(CommandKind.REPLAY, null); }
        static Command stopCommand() { return new Command(CommandKind.STOP, null); }
        static Command closeCommand() { return new Command(CommandKind.CLOSE, null); }
    }
}
