package com.openggf.android;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioRouting;
import android.media.AudioTrack;
import android.os.Build;
import android.os.Handler;

import com.openggf.platform.PcmDevice;

final class AudioTrackDevice implements PcmDevice {
    private static final int SAMPLE_RATE = 48_000;
    private static final int FRAME_BYTES = Short.BYTES * 2;
    private final AudioManager manager;
    private final Handler mainHandler;
    private final AudioAttributes attributes = new AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_GAME)
            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build();
    private final AudioFocusRequest focusRequest;
    private final AudioRouting.OnRoutingChangedListener routeListener = unused -> routeChanged = true;
    private AudioTrack track;
    private StreamBuffering buffering;
    private volatile boolean routeChanged;
    private volatile boolean focused;
    private boolean requestedFocus;
    private boolean paused;
    private long written;
    private long lastHead;
    private long wraps;
    private int playbackRate = SAMPLE_RATE;
    private boolean rateAdjustable = true;
    private int underrunsAtFlush;

    AudioTrackDevice(Context context, Handler mainHandler) {
        manager = context.getSystemService(AudioManager.class);
        this.mainHandler = mainHandler;
        focusRequest = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(attributes)
                .setWillPauseWhenDucked(true)
                .setOnAudioFocusChangeListener(change -> focused = change == AudioManager.AUDIOFOCUS_GAIN,
                        mainHandler)
                .build();
    }

    @Override public int initialize() {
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
        requestFocus();
        return SAMPLE_RATE;
    }

    private void requestFocus() {
        focused = manager.requestAudioFocus(focusRequest) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED;
        requestedFocus = true;
    }

    @Override public void enqueue(short[] pcm, int frames, int sampleRate) {
        if (writeAvailable(pcm, frames, sampleRate) != frames) {
            throw new IllegalStateException("AudioTrack short write");
        }
    }

    @Override public int writeAvailable(short[] pcm, int frames, int sampleRate) {
        int samples = track.write(pcm, 0, frames * 2, AudioTrack.WRITE_NON_BLOCKING);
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
        int target = Math.min(track.getBufferSizeInFrames(), Math.min(frames, SAMPLE_RATE * 64 / 1000));
        if (Build.VERSION.SDK_INT < 31) {
            // The legacy start threshold follows the effective buffer size.
            int effectiveSize = track.setBufferSizeInFrames(target);
            target = effectiveSize > 0 ? effectiveSize : track.getBufferSizeInFrames();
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
        if (paused || !focused) {
            if (playing) track.pause();
        } else if (!playing && written > consumedStereoFrames()) {
            track.play();
        }
    }

    @Override public QueueState update() {
        if (routeChanged) {
            routeChanged = false;
            configureBuffering();
            playbackRate = track.getPlaybackRate();
            rateAdjustable = true;
        }
        updatePlayback();
        long queued = Math.max(0, written - consumedStereoFrames());
        int frames = PcmDevice.BUFFER_STEREO_FRAMES;
        return new QueueState((int) ((queued + frames - 1) / frames), queued,
                track.getPlayState() == AudioTrack.PLAYSTATE_PLAYING && focused);
    }

    @Override public long consumedStereoFrames() {
        long head = Integer.toUnsignedLong(track.getPlaybackHeadPosition());
        if (head < lastHead) wraps += 1L << 32;
        lastHead = head;
        return Math.min(written, wraps + head);
    }

    @Override public long underrunCount() { return track.getUnderrunCount() - underrunsAtFlush; }
    @Override public boolean supportsPlaybackRate() { return rateAdjustable; }
    @Override public void setPlaybackRate(double ratio) {
        int rate = (int) Math.round(SAMPLE_RATE * ratio);
        if (rate == playbackRate) return;
        int result = track.setPlaybackRate(rate);
        if (result == AudioTrack.ERROR_INVALID_OPERATION || result == AudioTrack.ERROR_BAD_VALUE) {
            // Some routed outputs only accept their native rate. Keep PCM
            // flowing and let the engine switch to its unregulated cadence.
            rateAdjustable = false;
            return;
        }
        if (result != AudioTrack.SUCCESS) throw new IllegalStateException("AudioTrack rate failed (" + result + ")");
        playbackRate = rate;
    }
    @Override public void flush() {
        track.pause();
        track.flush();
        written = lastHead = wraps = 0;
        underrunsAtFlush = track.getUnderrunCount();
    }
    @Override public void pause() {
        paused = true;
        track.pause();
        abandonFocus();
    }
    @Override public void resume() {
        paused = false;
        requestFocus();
        updatePlayback();
    }
    @Override public void close() {
        abandonFocus();
        if (track != null) {
            track.removeOnRoutingChangedListener(routeListener);
            track.release();
        }
    }

    private void abandonFocus() {
        if (requestedFocus) manager.abandonAudioFocusRequest(focusRequest);
        requestedFocus = false;
        focused = false;
    }
}
