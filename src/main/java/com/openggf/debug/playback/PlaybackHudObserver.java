package com.openggf.debug.playback;

/**
 * A session with its own transport display. Attaching its frame observer hides the
 * debug panel until that observer is detached, independently of external trace tools.
 */
public interface PlaybackHudObserver extends PlaybackDebugManager.PlaybackFrameObserver {
}
