package com.openggf.game.crackers;

import com.openggf.audio.session.OwnedSmpsAudioStream;
import com.openggf.audio.smps.AbstractSmpsData;
import com.openggf.audio.smps.DacData;
import com.openggf.audio.smps.SmpsSequencer;
import com.openggf.audio.smps.SmpsSequencerConfig;
import com.openggf.game.rewind.RewindSnapshottable;

/** One isolated SMPS player for the cartridge, serviced once per game tick. */
final class CrackersAudio implements AutoCloseable, RewindSnapshottable<CrackersAudio.State> {
    record State(OwnedSmpsAudioStream.Checkpoint player, int fraction) {}

    private final OwnedSmpsAudioStream player;
    private final SmpsSequencerConfig config;
    private final AbstractSmpsData[] songs;
    private final DacData samples;
    private final int rate;
    private final short[] small, large;
    private int fraction;

    CrackersAudio(OwnedSmpsAudioStream player, SmpsSequencerConfig config,
                  AbstractSmpsData[] songs, DacData samples, int rate) {
        this.player = player;
        this.config = config;
        this.songs = songs;
        this.samples = samples;
        this.rate = rate;
        small = new short[rate / 60 * 2];
        large = new short[small.length + 2];
    }

    /** The returned stereo packet is reusable until the next tick. */
    short[] advance(int command) {
        if (command >= CrackersSoundBank.FIRST && command <= CrackersSoundBank.LAST) {
            player.stopAll();
            var driver = player.logicalDriver();
            var sequence = new SmpsSequencer(songs[command - CrackersSoundBank.FIRST],
                    samples, driver, () -> {}, config);
            sequence.setSampleRate(rate);
            driver.addSequencer(sequence, false);
        } else if (command == 0xE0) {
            // Driver $07B9. The title sends this on leaving OptionSoundTest.
            player.fadeOutMusic(40, 6);
        } else if (command == 0xE1 || command >= 0 && command < 0x80 || command >= 0xF9) {
            player.stopAll();
        } else if (command == 0xE3) {
            player.stopSmpsSfx();
        }
        // Sound00..0F at $18000 are unused. $063A indexes $1C000,
        // which is not an effect bank in this build. Ignore absent slots.
        fraction += rate % 60;
        short[] pcm = fraction < 60 ? small : large;
        if (fraction >= 60) fraction -= 60;
        player.serviceAndRenderFrame(pcm, pcm.length / 2);
        return pcm;
    }

    @Override public String key() { return "crackers-audio"; }
    @Override public State capture() { return new State(player.checkpoint(), fraction); }
    @Override public void restore(State state) {
        player.restore(state.player(), source -> samples);
        fraction = state.fraction();
    }
    @Override public void close() { player.close(); }
}
