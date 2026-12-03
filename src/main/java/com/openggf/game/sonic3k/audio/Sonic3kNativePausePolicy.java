package com.openggf.game.sonic3k.audio;

import com.openggf.audio.rewind.SmpsDriverSnapshot;
import com.openggf.audio.session.SmpsChipWrite;
import com.openggf.audio.session.SmpsNativePausePolicy;
import com.openggf.audio.session.SmpsWriteProgram;
import com.openggf.audio.smps.SmpsSequencer.TrackType;

import java.util.ArrayList;
import java.util.List;

/**
 * zPauseUnpause (Sound/Z80 Sound Driver.asm:2232-2302) and
 * zPauseAudio (Sound/Z80 Sound Driver.asm:2541-2587).
 */
final class Sonic3kNativePausePolicy implements SmpsNativePausePolicy {
    static final Sonic3kNativePausePolicy INSTANCE = new Sonic3kNativePausePolicy();
    private static final SmpsWriteProgram PAUSE = pauseWrites();

    private Sonic3kNativePausePolicy() { }

    @Override public void requireSupported() { }
    @Override public SmpsWriteProgram pause() { return PAUSE; }

    @Override
    public boolean resumeStopsAllSound(SmpsDriverSnapshot logical) {
        return logical.fadeOutTimeout() != 0;
    }

    @Override
    public SmpsWriteProgram resume(SmpsDriverSnapshot logical) {
        List<SmpsChipWrite> writes = new ArrayList<>();
        for (var entry : logical.sequencers()) {
            // Shipped fix_sndbugs=0 scans beyond the SFX RAM, so no SFX
            // pans are restored here. The stray PSG1 slot writes FM1 pan.
            if (entry.sfx()) continue;
            boolean psg1Active = false;
            for (var track : entry.snapshot().tracks()) {
                if (!track.active()) continue;
                int channel = track.channelId();
                if (track.type() == TrackType.PSG) {
                    psg1Active |= channel == 0;
                    continue;
                }
                int pan = (track.pan() & 0xC0) | ((track.ams() & 3) << 4) | (track.fms() & 7);
                writes.add(new SmpsChipWrite.Ym2612(channel / 3, 0xB4 + channel % 3, pan));
            }
            if (psg1Active) writes.add(new SmpsChipWrite.Ym2612(0, 0xB4, 0));
        }
        return new SmpsWriteProgram(writes);
    }

    private static SmpsWriteProgram pauseWrites() {
        // Shipped fix_sndbugs=0 silences PSG here and once more on fallthrough.
        List<SmpsChipWrite> writes = new ArrayList<>(SmpsWriteProgram.SILENCE_ALL_PSG.writes());
        for (int channel = 0; channel < 5; channel++) {
            writes.add(new SmpsChipWrite.Ym2612(channel / 3, 0xB4 + channel % 3, 0));
        }
        for (int channel = 0; channel < 6; channel++) {
            writes.add(new SmpsChipWrite.Ym2612(0, 0x28, channel));
        }
        writes.addAll(SmpsWriteProgram.SILENCE_ALL_PSG.writes());
        return new SmpsWriteProgram(writes);
    }
}
