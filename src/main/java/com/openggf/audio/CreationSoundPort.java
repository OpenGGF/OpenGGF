package com.openggf.audio;

/** Additional one-shots owned by an authored level. A sprite ID is local to the current act. */
public interface CreationSoundPort {
    enum Moment { ACTION, HIT, DEFEAT }

    StreamedMusicPort.SfxRef creationSound(String spriteId, Moment moment);

    static StreamedMusicPort.SfxRef find(StreamedMusicPort port, String spriteId, Moment moment) {
        return port instanceof CreationSoundPort sounds ? sounds.creationSound(spriteId, moment) : null;
    }
}
