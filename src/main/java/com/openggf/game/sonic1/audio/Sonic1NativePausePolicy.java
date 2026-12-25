package com.openggf.game.sonic1.audio;

import com.openggf.audio.rewind.SmpsDriverSnapshot;
import com.openggf.audio.session.SmpsChipWrite;
import com.openggf.audio.session.SmpsNativePausePolicy;
import com.openggf.audio.session.SmpsWriteProgram;
import com.openggf.audio.smps.SmpsSequencer.TrackType;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** PauseMusic (s1.sounddriver.asm:555-629), before the ROM's tempo and track walk. */
final class Sonic1NativePausePolicy implements SmpsNativePausePolicy {
    static final Sonic1NativePausePolicy INSTANCE = new Sonic1NativePausePolicy();
    private static final SmpsWriteProgram PAUSE = pauseWrites();

    private Sonic1NativePausePolicy() { }

    @Override public void requireSupported() { }
    @Override public boolean resumeContinuesService() { return false; }
    @Override public SmpsWriteProgram pause() { return PAUSE; }

    @Override
    public SmpsWriteProgram resume(SmpsDriverSnapshot logical) {
        List<SmpsChipWrite> writes = new ArrayList<>();
        // Music, ordinary SFX, then special SFX. Restoring pan never keys a note on.
        var entries = logical.sequencers().stream()
                .sorted(Comparator.comparing(SmpsDriverSnapshot.SequencerEntry::sfx)
                        .thenComparing(entry -> entry.snapshot().specialSfx())).toList();
        for (var entry : entries) {
            for (var track : entry.snapshot().tracks()) {
                if (!track.active() || track.overridden() || track.type() == TrackType.PSG) continue;
                int channel = track.channelId();
                int pan = (track.pan() & 0xC0) | ((track.ams() & 3) << 4) | (track.fms() & 7);
                writes.add(new SmpsChipWrite.Ym2612(channel / 3, 0xB4 + channel % 3, pan));
            }
        }
        return new SmpsWriteProgram(writes);
    }

    private static SmpsWriteProgram pauseWrites() {
        List<SmpsChipWrite> writes = new ArrayList<>();
        for (int channel = 0; channel < 3; channel++) {
            writes.add(new SmpsChipWrite.Ym2612(0, 0xB4 + channel, 0));
            writes.add(new SmpsChipWrite.Ym2612(1, 0xB4 + channel, 0));
        }
        for (int channel = 2; channel >= 0; channel--) {
            writes.add(new SmpsChipWrite.Ym2612(0, 0x28, channel));
            writes.add(new SmpsChipWrite.Ym2612(0, 0x28, channel + 4));
        }
        writes.addAll(SmpsWriteProgram.SILENCE_ALL_PSG.writes());
        return new SmpsWriteProgram(writes);
    }
}
