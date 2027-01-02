package com.openggf.audio;

/** Internal profile-owned admission rules for optional native ROM audio. */
public interface NativeAudioEffectCues {
    /** Rolling holds the charge voice until an explicit stop or release. */
    interface HeldRoll { }

    /** Only profiles with a Super form supply a transformation effect. */
    interface SuperTransformation {
        int transformationSfxId();
    }

    boolean permitsTemporaryMusic(int musicId);
    boolean permitsLandingCue(int sfxId);
    boolean isWarningCue(int sfxId);

    /** Native request ID in this installed profile's loader namespace; absent by default. */
    default int groundSlideSfxId() { return -1; }
}
