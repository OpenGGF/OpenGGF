package com.openggf.isolation;

import com.openggf.platform.PcmDevice;

/** Short PCM queue, drained once per presented picture. No driver or device in this process. */
final class WorkerAudio implements PcmDevice {
    private final short[] pcm = new short[SessionWire.MAX_AUDIO_FRAMES * 2];
    private int size;
    private boolean paused;

    @Override public int initialize() { return SessionWire.AUDIO_RATE; }

    @Override public synchronized void enqueue(short[] data, int frames, int rate) {
        if (frames < 0 || frames > BUFFER_STEREO_FRAMES || rate != SessionWire.AUDIO_RATE) {
            throw new IllegalArgumentException("Unexpected PCM block");
        }
        if (frames + size > SessionWire.MAX_AUDIO_FRAMES) return;
        System.arraycopy(data, 0, pcm, size * 2, frames * 2);
        size += frames;
    }

    @Override public synchronized QueueState update() {
        return new QueueState((size + BUFFER_STEREO_FRAMES - 1) / BUFFER_STEREO_FRAMES, size, !paused && size > 0);
    }

    synchronized void drain(SessionWire.Picture picture) {
        picture.frames = paused ? 0 : size;
        System.arraycopy(pcm, 0, picture.pcm, 0, picture.frames * 2);
        if (!paused) size = 0;
    }

    @Override public synchronized void flush() { size = 0; }
    @Override public synchronized void pause() { paused = true; }
    @Override public synchronized void resume() { paused = false; }
    @Override public void close() { flush(); }
}
