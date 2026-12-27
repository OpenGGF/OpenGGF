package com.openggf.android;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioRouting;
import android.media.AudioTrack;
import android.os.Build;
import android.os.Handler;
import android.util.Log;

import com.openggf.platform.PcmDevice;

final class AudioTrackDevice implements PcmDevice {
    private static final int SAMPLE_RATE = 48_000;
    private static final int FRAME_BYTES = Short.BYTES * 2;
    private final Context context;
    private final AudioManager manager;
    private final Handler mainHandler;
    private final AudioAttributes attributes = new AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_GAME)
            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build();
    private final AudioRouting.OnRoutingChangedListener routeListener = this::routingChanged;
    private final BroadcastReceiver noisyReceiver = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            if (AudioManager.ACTION_AUDIO_BECOMING_NOISY.equals(intent.getAction())) pauseForNoisyRoute();
        }
    };
    private AudioFocusRequest focusRequest;
    private int focusGeneration;
    private AudioTrack track;
    private StreamBuffering buffering;
    private boolean routeChanged;
    private boolean focused;
    private boolean receiverRegistered;
    private boolean paused;
    private long retiredFrames;
    private long written;
    private long lastHead;
    private long wraps;
    private int playbackRate = SAMPLE_RATE;
    private int requestedPlaybackRate = SAMPLE_RATE;
    private boolean rateAdjustable = true;
    private boolean interrupted;
    private long retiredUnderruns;
    private int underrunsAtFlush;

    AudioTrackDevice(Context context, Handler mainHandler) {
        this.context = context;
        manager = context.getSystemService(AudioManager.class);
        this.mainHandler = mainHandler;
    }

    @Override public synchronized int initialize() {
        openTrack();
        var filter = new IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY);
        if (Build.VERSION.SDK_INT >= 33) {
            context.registerReceiver(noisyReceiver, filter, Context.RECEIVER_NOT_EXPORTED);
        } else {
            context.registerReceiver(noisyReceiver, filter);
        }
        receiverRegistered = true;
        requestFocus();
        return SAMPLE_RATE;
    }

    private void openTrack() {
        var format = new AudioFormat.Builder()
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
                .setSampleRate(SAMPLE_RATE).build();
        int minimum = AudioTrack.getMinBufferSize(SAMPLE_RATE, AudioFormat.CHANNEL_OUT_STEREO,
                AudioFormat.ENCODING_PCM_16BIT);
        track = new AudioTrack.Builder().setAudioAttributes(attributes).setAudioFormat(format)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .setBufferSizeInBytes(Math.max(minimum, 4 * PcmDevice.BUFFER_STEREO_FRAMES * FRAME_BYTES))
                .build();
        configureBuffering();
        track.addOnRoutingChangedListener(routeListener, mainHandler);
        written = lastHead = wraps = 0;
        underrunsAtFlush = track.getUnderrunCount();
        playbackRate = track.getPlaybackRate();
        rateAdjustable = true;
        routeChanged = false;
    }

    private boolean rebuildTrack() {
        retireTrack();
        try {
            openTrack();
        } catch (IllegalStateException | UnsupportedOperationException unavailable) {
            Log.w("OpenGGF", "Audio output is temporarily unavailable", unavailable);
            retireTrack();
            return false;
        }
        if (applyPlaybackRate() == AudioTrack.ERROR_DEAD_OBJECT) {
            retireTrack();
            return false;
        }
        return true;
    }

    private void retireTrack() {
        if (track == null) return;
        // The native queue is gone. Keep the source cursor aligned to the frames previously accepted.
        retiredUnderruns = underrunCount();
        retiredFrames += written;
        written = lastHead = wraps = 0;
        track.removeOnRoutingChangedListener(routeListener);
        track.release();
        track = null;
    }

    private void requestFocus() {
        abandonFocus();
        int generation = focusGeneration;
        focusRequest = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(attributes)
                .setWillPauseWhenDucked(false)
                .setOnAudioFocusChangeListener(change -> focusChanged(generation, change), mainHandler)
                .build();
        focused = manager.requestAudioFocus(focusRequest) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED;
    }

    private synchronized void focusChanged(int generation, int change) {
        if (generation != focusGeneration || change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK) return;
        focused = change == AudioManager.AUDIOFOCUS_GAIN;
        if (!focused) interruptPlayback();
    }

    private synchronized void pauseForNoisyRoute() {
        if (!receiverRegistered) return;
        abandonFocus();
        interruptPlayback();
    }

    private void interruptPlayback() {
        // Latch even a loss/gain pair between engine pumps. A normal app
        // pause/resume is separate and retains its paused queue.
        interrupted = true;
        if (track != null && track.getPlayState() == AudioTrack.PLAYSTATE_PLAYING) track.pause();
    }

    @Override public synchronized boolean discardInterruptedStream() {
        if (focused && !interrupted) return false;
        if (track != null && written > 0) {
            retiredUnderruns = underrunCount();
            retiredFrames += written;
            track.pause();
            track.flush();
            written = lastHead = wraps = 0;
            underrunsAtFlush = track.getUnderrunCount();
        }
        interrupted = false;
        return true;
    }

    private synchronized void routingChanged(AudioRouting source) {
        if (source == track) routeChanged = true;
    }

    @Override public void enqueue(short[] pcm, int frames, int sampleRate) {
        if (writeAvailable(pcm, frames, sampleRate) != frames) {
            throw new IllegalStateException("AudioTrack short write");
        }
    }

    @Override public synchronized int writeAvailable(short[] pcm, int frames, int sampleRate) {
        if (!focused || interrupted || paused) return 0;
        boolean rebuilt = track == null;
        if (rebuilt && !rebuildTrack()) return 0;
        int samples = track.write(pcm, 0, frames * 2, AudioTrack.WRITE_NON_BLOCKING);
        if (samples == AudioTrack.ERROR_DEAD_OBJECT) {
            if (!rebuilt && rebuildTrack()) {
                samples = track.write(pcm, 0, frames * 2, AudioTrack.WRITE_NON_BLOCKING);
            }
            if (samples == AudioTrack.ERROR_DEAD_OBJECT) {
                retireTrack();
                return 0;
            }
        }
        if (samples < 0 || (samples & 1) != 0) {
            throw new IllegalStateException("AudioTrack write failed (" + samples + ")");
        }
        int accepted = samples / 2;
        written += accepted;
        updatePlayback();
        return accepted;
    }

    @Override public StreamBuffering streamBuffering() { return buffering; }

    private void configureBuffering() {
        int outputRate = positiveProperty(AudioManager.PROPERTY_OUTPUT_SAMPLE_RATE, SAMPLE_RATE);
        int outputBurst = positiveProperty(AudioManager.PROPERTY_OUTPUT_FRAMES_PER_BUFFER, outputRate / 100);
        int burst = (int) Math.round(outputBurst * (double) SAMPLE_RATE / outputRate);
        // Cover the mixer's burst phase and a late NTSC frame. Keep some reserve
        // on small-burst devices while bounding our portion of output latency.
        int frames = Math.max(SAMPLE_RATE * 38 / 1000, 2 * Math.min(burst, SAMPLE_RATE / 30) + SAMPLE_RATE / 60);
        int target = Math.min(Math.max(1, track.getBufferCapacityInFrames()), Math.min(frames, SAMPLE_RATE * 64 / 1000));
        if (Build.VERSION.SDK_INT < 31) {
            // The legacy start threshold follows the effective buffer size.
            int effectiveSize = track.setBufferSizeInFrames(target);
            target = effectiveSize > 0 ? effectiveSize : Math.max(1, track.getBufferSizeInFrames());
        }
        int minimumWrite = Math.min(target, Math.max(1, Math.min(burst / 4, SAMPLE_RATE / 200)));
        // Keep a small FIFO reserve when starting so an early mixer pull does
        // not immediately consume the headroom for a late game frame.
        int prime = Math.max(target, Math.min(SAMPLE_RATE * 75 / 1000, target + burst / 2));
        buffering = new StreamBuffering(target, prime, minimumWrite);
        if (Build.VERSION.SDK_INT >= 31) {
            track.setStartThresholdInFrames(Math.max(1, target - minimumWrite));
        }
    }

    private int positiveProperty(String key, int fallback) {
        String reported = manager.getProperty(key);
        if (reported == null) return fallback;
        try {
            int value = Integer.parseInt(reported);
            return value > 0 ? value : fallback;
        } catch (NumberFormatException malformed) {
            return fallback;
        }
    }

    private void updatePlayback() {
        boolean playing = track.getPlayState() == AudioTrack.PLAYSTATE_PLAYING;
        if (paused || !focused || interrupted) {
            if (playing) track.pause();
        } else if (!playing && written > playedStereoFrames()) {
            track.play();
        }
    }

    @Override public synchronized QueueState update() {
        if (track == null) return new QueueState(0, 0, false);
        if (routeChanged) {
            routeChanged = false;
            configureBuffering();
            playbackRate = track.getPlaybackRate();
            rateAdjustable = true;
        }
        updatePlayback();
        long queued = Math.max(0, written - playedStereoFrames());
        int frames = PcmDevice.BUFFER_STEREO_FRAMES;
        return new QueueState((int) ((queued + frames - 1) / frames), queued,
                track.getPlayState() == AudioTrack.PLAYSTATE_PLAYING && focused);
    }

    @Override public synchronized long consumedStereoFrames() {
        return retiredFrames + (track == null ? 0 : playedStereoFrames());
    }

    private long playedStereoFrames() {
        long head = Integer.toUnsignedLong(track.getPlaybackHeadPosition());
        if (lastHead - head > (1L << 31)) wraps += 1L << 32;
        else if (head < lastHead) head = lastHead;
        lastHead = head;
        return Math.min(written, wraps + head);
    }

    @Override public synchronized long underrunCount() {
        return retiredUnderruns + (track == null ? 0 : Math.max(0, track.getUnderrunCount() - underrunsAtFlush));
    }

    @Override public synchronized boolean supportsPlaybackRate() { return track != null && rateAdjustable; }

    @Override public synchronized void setPlaybackRate(double ratio) {
        requestedPlaybackRate = (int) Math.round(SAMPLE_RATE * ratio);
        if (track != null && applyPlaybackRate() == AudioTrack.ERROR_DEAD_OBJECT) rebuildTrack();
    }

    private int applyPlaybackRate() {
        if (requestedPlaybackRate == playbackRate) return AudioTrack.SUCCESS;
        int result = track.setPlaybackRate(requestedPlaybackRate);
        if (result == AudioTrack.SUCCESS) {
            playbackRate = requestedPlaybackRate;
        } else if (result == AudioTrack.ERROR_INVALID_OPERATION || result == AudioTrack.ERROR_BAD_VALUE) {
            // Some routed outputs only accept their native rate. Keep PCM
            // flowing and let the engine switch to its unregulated cadence.
            rateAdjustable = false;
        } else if (result != AudioTrack.ERROR_DEAD_OBJECT) {
            throw new IllegalStateException("AudioTrack rate failed (" + result + ")");
        }
        return result;
    }

    @Override public synchronized void flush() {
        retiredUnderruns = 0;
        retiredFrames = written = lastHead = wraps = 0;
        if (track == null) return;
        track.pause();
        track.flush();
        underrunsAtFlush = track.getUnderrunCount();
    }

    @Override public synchronized void pause() {
        paused = true;
        if (track != null) track.pause();
        abandonFocus();
    }

    @Override public synchronized void resume() {
        paused = false;
        requestFocus();
        if (track != null) updatePlayback();
    }

    @Override public synchronized void close() {
        try {
            abandonFocus();
        } finally {
            try {
                retireTrack();
            } finally {
                if (receiverRegistered) {
                    receiverRegistered = false;
                    try {
                        context.unregisterReceiver(noisyReceiver);
                    } catch (IllegalArgumentException alreadyUnregistered) {
                        Log.w("OpenGGF", "Audio route receiver was already unregistered", alreadyUnregistered);
                    }
                }
            }
        }
    }

    private void abandonFocus() {
        focusGeneration++;
        var previous = focusRequest;
        focusRequest = null;
        focused = false;
        if (previous != null) manager.abandonAudioFocusRequest(previous);
    }
}
