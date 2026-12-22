package com.openggf.mods.scene.host.music;

import com.openggf.audio.presentation.DecodedPcm;
import com.openggf.audio.presentation.SampleBackedVoice;

/**
 * Creator clips heard over finite scene music. The scene player replaces the driver's output,
 * so a declared clip played while it is live is mixed here, inside the player's own render:
 * it freezes when the player pauses, is discarded when it stops, and is faded by the song's
 * finite tail like everything else the player renders. Clips are decoded before admission;
 * mixing allocates only when a callback asks for more frames than any before it.
 */
final class SceneClipMixer {
    static final int VOICES = 8;
    private final SampleBackedVoice[] voices = new SampleBackedVoice[VOICES];
    private final int outputRate;
    private long nextVoice;
    private long[] accumulation = new long[8192];
    private boolean closed;

    SceneClipMixer(int outputRate) { this.outputRate = outputRate; }

    /** Starts a clip at the next render; false when closed or every voice is busy. */
    synchronized boolean play(DecodedPcm pcm, float gain) {
        if (closed) return false;
        for (int index = 0; index < VOICES; index++) {
            if (voices[index] == null || voices[index].isComplete()) {
                voices[index] = SampleBackedVoice.oneShot(++nextVoice, 0, pcm, outputRate, 1, gain);
                return true;
            }
        }
        return false;
    }

    synchronized void mix(short[] target, int frames) {
        boolean any = false;
        for (SampleBackedVoice voice : voices) any |= voice != null;
        if (!any) return;
        int count = frames * 2;
        if (accumulation.length < count) accumulation = new long[count];
        java.util.Arrays.fill(accumulation, 0, count, 0);
        for (int index = 0; index < VOICES; index++) {
            SampleBackedVoice voice = voices[index];
            if (voice == null) continue;
            voice.mixInto(accumulation, frames);
            if (voice.isComplete()) voices[index] = null;
        }
        for (int i = 0; i < count; i++)
            target[i] = (short) Math.max(Short.MIN_VALUE, Math.min(Short.MAX_VALUE, target[i] + accumulation[i]));
    }

    /** Busy voices, for diagnostics and tests. */
    synchronized int active() {
        int count = 0;
        for (SampleBackedVoice voice : voices) if (voice != null && !voice.isComplete()) count++;
        return count;
    }

    synchronized void close() { closed = true; java.util.Arrays.fill(voices, null); }
}
