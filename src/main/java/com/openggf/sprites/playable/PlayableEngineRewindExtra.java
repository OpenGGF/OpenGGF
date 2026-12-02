package com.openggf.sprites.playable;

import com.openggf.level.objects.PerObjectRewindSnapshot.ObjectSubclassRewindExtra;
import com.openggf.sprites.managers.SpinDashState;

/** Engine payload only; the exported player extra and creator subclass payload remain independent. */
record PlayableEngineRewindExtra(PendingInstaShieldRewindExtra pendingInstaShield,
                                NativePlayerSpeedWords.Snapshot nativeSpeedWords,
                                boolean timedDashReleased)
        implements ObjectSubclassRewindExtra {
    static PlayableEngineRewindExtra capture(AbstractPlayableSprite player,
                                             PendingInstaShieldRewindExtra pending) {
        var words = player.nativeSpeedPolicy() != null ? player.nativeSpeedWords.capture() : null;
        boolean released = SpinDashState.releasedTimedDash(player);
        return pending == null && words == null && !released ? null
                : new PlayableEngineRewindExtra(pending, words, released);
    }

    static ObjectSubclassRewindExtra pending(ObjectSubclassRewindExtra extra) {
        return extra instanceof PlayableEngineRewindExtra engine ? engine.pendingInstaShield() : extra;
    }

    static void restoreMovement(AbstractPlayableSprite player, ObjectSubclassRewindExtra extra) {
        player.nativeSpeedWords.restore(player.nativeSpeedPolicy() != null
                && extra instanceof PlayableEngineRewindExtra engine ? engine.nativeSpeedWords() : null);
        SpinDashState.restoreTimedRelease(player,
                extra instanceof PlayableEngineRewindExtra engine && engine.timedDashReleased());
    }
}
