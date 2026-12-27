package com.openggf.audio.presentation;

public interface PresentationVoiceSource {
    /** A registry defers disposal until the current packet has finished mixing. */
    default void onVoiceFailure(PresentationVoice voice) { }

    int orderedVoiceCount();

    PresentationVoice orderedVoiceAt(int index);
}
