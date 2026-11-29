package com.openggf.game.sonic2.options;

/** One of the two independent counters in CheckCheats (s2.asm:12876-12921). */
public final class Sonic2SoundTestSequence {
    private final int[] sounds;
    private int matched;

    public Sonic2SoundTestSequence(int... sounds) {
        this.sounds = sounds.clone();
    }

    public void reset() {
        matched = 0;
    }

    public boolean accept(int sound) {
        if (sound != sounds[matched]) {
            reset();
            return false;
        }
        if (++matched < sounds.length) {
            return false;
        }
        reset();
        return true;
    }
}
