package com.openggf.android;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;
import android.os.Handler;

import com.openggf.audio.output.QueuedPcmSink;
import com.openggf.platform.PcmDevice;

final class AudioTrackDevice implements PcmDevice {
    private static final int SAMPLE_RATE = 48_000;
    private static final int FRAME_BYTES = Short.BYTES * 2;
    private final AudioManager manager;
    private final AudioAttributes attributes = new AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_GAME)
            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build();
    private final AudioFocusRequest focusRequest;
    private AudioTrack track;
    private volatile boolean focused;
    private boolean requestedFocus;
    private boolean paused;
    private long written;
    private long lastHead;
    private long wraps;

    AudioTrackDevice(Context context, Handler mainHandler) {
        manager = context.getSystemService(AudioManager.class);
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
                .setBufferSizeInBytes(Math.max(minimum, 4 * QueuedPcmSink.DEVICE_BUFFER_FRAMES * FRAME_BYTES))
                .build();
        track.setStartThresholdInFrames(QueuedPcmSink.DEVICE_BUFFER_FRAMES * 2);
        requestFocus();
        return SAMPLE_RATE;
    }

    private void requestFocus() {
        focused = manager.requestAudioFocus(focusRequest) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED;
        requestedFocus = true;
    }

    @Override public void enqueue(short[] pcm, int frames, int sampleRate) {
        int samples = track.write(pcm, 0, frames * 2, AudioTrack.WRITE_NON_BLOCKING);
        if (samples != frames * 2) throw new IllegalStateException("AudioTrack short write (" + samples + ")");
        written += frames;
        updatePlayback();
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
        updatePlayback();
        long queued = Math.max(0, written - consumedStereoFrames());
        int frames = QueuedPcmSink.DEVICE_BUFFER_FRAMES;
        return new QueueState((int) ((queued + frames - 1) / frames), queued,
                track.getPlayState() == AudioTrack.PLAYSTATE_PLAYING && focused);
    }

    @Override public long consumedStereoFrames() {
        long head = Integer.toUnsignedLong(track.getPlaybackHeadPosition());
        if (head < lastHead) wraps += 1L << 32;
        lastHead = head;
        return Math.min(written, wraps + head);
    }

    @Override public long underrunCount() { return track.getUnderrunCount(); }
    @Override public boolean supportsPlaybackRate() { return true; }
    @Override public void setPlaybackRate(double ratio) {
        int result = track.setPlaybackRate((int) Math.round(SAMPLE_RATE * ratio));
        if (result != AudioTrack.SUCCESS) throw new IllegalStateException("AudioTrack rate failed (" + result + ")");
    }
    @Override public void flush() {
        track.pause();
        track.flush();
        written = lastHead = wraps = 0;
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
        if (track != null) track.release();
    }

    private void abandonFocus() {
        if (requestedFocus) manager.abandonAudioFocusRequest(focusRequest);
        requestedFocus = false;
        focused = false;
    }
}
