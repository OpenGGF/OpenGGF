package com.openggf.audio.presentation;

import com.openggf.audio.StreamedMusicPort.TrackRef;
import com.openggf.audio.rewind.AudioCommand;

/** Typed optional ingress plus forward lifecycle for a game-owned request front end. */
public interface AudioRequestService extends AudioPresentationForwardService {
    void submitMusic(int nativeRequestId, AudioCommand command);

    /** An optional local package follows the request through drivers that queue title music. */
    default void submitMusic(int nativeRequestId, AudioCommand command, TrackRef packageTrack) {
        submitMusic(nativeRequestId, command);
    }

    void submitSound(int nativeRequestId, AudioCommand command);

    /** Returns true if the driver queued the fade and the host must leave playback alone. */
    default boolean deferMusicFade(AudioCommand.FadeOutMusic fade) {
        return false;
    }

    /** Uses a game's secondary sound-request mailbox when it has one. */
    default void submitSecondarySound(int nativeRequestId, AudioCommand command) {
        submitSound(nativeRequestId, command);
    }

    /**
     * The service-owned ring left/right alternation, when this game's mailbox
     * dispatch selects it itself (e.g. Sonic 2's {@code zPlaySound_CheckRing},
     * {@code s2.sounddriver.asm:2127-2135}) rather than a caller advancing it
     * synchronously on submit. {@code null} when this service does not own
     * ring alternation, so the caller should fall back to its own bookkeeping.
     */
    default Boolean ringLeft() {
        return null;
    }
}
