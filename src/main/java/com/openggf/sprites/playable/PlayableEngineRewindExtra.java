package com.openggf.sprites.playable;

import com.openggf.level.objects.PerObjectRewindSnapshot.ObjectSubclassRewindExtra;
import com.openggf.sprites.managers.SpinDashState;

/** Engine payload only; the exported player extra and creator subclass payload remain independent. */
record PlayableEngineRewindExtra(PendingInstaShieldRewindExtra pendingInstaShield,
                                NativePlayerSpeedWords.Snapshot nativeSpeedWords,
                                boolean timedDashReleased,
                                boolean controllerCopyLocked)
        implements ObjectSubclassRewindExtra {
    static PlayableEngineRewindExtra capture(AbstractPlayableSprite player,
                                             PendingInstaShieldRewindExtra pending) {
        var words = player.nativeSpeedPolicy() != null ? player.nativeSpeedWords.capture() : null;
        boolean released = SpinDashState.releasedTimedDash(player);
        boolean copyLocked = player.controller.retainsLockedControllerInput();
        return pending == null && words == null && !released && !copyLocked ? null
                : new PlayableEngineRewindExtra(pending, words, released, copyLocked);
    }

    static ObjectSubclassRewindExtra pending(ObjectSubclassRewindExtra extra) {
        return extra instanceof PlayableEngineRewindExtra engine ? engine.pendingInstaShield() : extra;
    }

    static void restore(AbstractPlayableSprite player, ObjectSubclassRewindExtra extra) {
        player.nativeSpeedWords.restore(player.nativeSpeedPolicy() != null
                && extra instanceof PlayableEngineRewindExtra engine ? engine.nativeSpeedWords() : null);
        SpinDashState.restoreTimedRelease(player,
                extra instanceof PlayableEngineRewindExtra engine && engine.timedDashReleased());
        player.controller.restoreControllerCopyLock(
                extra instanceof PlayableEngineRewindExtra engine && engine.controllerCopyLocked());
    }
}
