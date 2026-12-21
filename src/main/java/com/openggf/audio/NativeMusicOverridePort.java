package com.openggf.audio;

import com.openggf.audio.smps.AbstractSmpsData;
import com.openggf.audio.smps.DacData;

/** Native counterpart to the streamed side of the launch-owned music resolver. */
public interface NativeMusicOverridePort extends StreamedMusicPort {
    record Song(TrackRef track, AbstractSmpsData data, DacData dac) {}

    Song nativeMusicOverride(int musicId);

    /** Character is the persisted registry key of a visible mascot. */
    TrackRef characterSong(String characterKey, boolean soundTest);

    static TrackRef characterSong(StreamedMusicPort port, String characterKey, boolean soundTest) {
        return port instanceof NativeMusicOverridePort nativePort
                ? nativePort.characterSong(characterKey, soundTest) : null;
    }

    /** Optional, owner-scoped package for a single music request. */
    Song nativeMusicTrack(TrackRef track);

    /** Explicit soundtrack overrides take precedence over the character's default. */
    static Song find(StreamedMusicPort port, int musicId, TrackRef track) {
        var override = find(port, musicId);
        return override != null ? override : find(port, track);
    }

    static Song find(StreamedMusicPort port, TrackRef track) {
        return port instanceof NativeMusicOverridePort nativePort && track != null
                ? nativePort.nativeMusicTrack(track) : null;
    }

    static Song find(StreamedMusicPort port, int musicId) {
        return port instanceof NativeMusicOverridePort nativePort
                ? nativePort.nativeMusicOverride(musicId) : null;
    }
}
