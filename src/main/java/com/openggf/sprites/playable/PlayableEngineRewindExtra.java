package com.openggf.sprites.playable;

import com.openggf.level.objects.PerObjectRewindSnapshot.ObjectSubclassRewindExtra;
import com.openggf.sprites.managers.SpinDashState;

/** Engine payload only; the exported player extra and creator subclass payload remain independent. */
record PlayableEngineRewindExtra(PendingInstaShieldRewindExtra pendingInstaShield,
                                NativePlayerSpeedWords.Snapshot nativeSpeedWords,
                                boolean timedDashReleased,
                                boolean controllerCopyLocked,
                                RespawnEntryState respawnEntry)
        implements ObjectSubclassRewindExtra {
    /**
     * Mutable entry state of the engine's Sonic walk-in and Knuckles glide
     * respawn strategies, which the exported CPU extra leaves to the live
     * controller wiring.
     */
    sealed interface RespawnEntryState
            permits SonicRespawnStrategy.RewindState, KnucklesRespawnStrategy.RewindState {}

    static PlayableEngineRewindExtra capture(AbstractPlayableSprite player,
                                             PendingInstaShieldRewindExtra pending) {
        var words = player.nativeSpeedPolicy() != null ? player.nativeSpeedWords.capture() : null;
        boolean released = SpinDashState.releasedTimedDash(player);
        boolean copyLocked = player.controller.retainsLockedControllerInput();
        RespawnEntryState respawnEntry = captureRespawnEntry(player.getCpuController());
        return pending == null && words == null && !released && !copyLocked && respawnEntry == null ? null
                : new PlayableEngineRewindExtra(pending, words, released, copyLocked, respawnEntry);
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
        restoreRespawnEntry(player.getCpuController(),
                extra instanceof PlayableEngineRewindExtra engine ? engine.respawnEntry() : null);
    }

    private static RespawnEntryState captureRespawnEntry(SidekickCpuController cpu) {
        return switch (cpu != null ? cpu.getRespawnStrategy() : null) {
            case SonicRespawnStrategy walkIn -> walkIn.captureEntryRewindState();
            case KnucklesRespawnStrategy glide -> glide.captureEntryRewindState();
            case null, default -> null;
        };
    }

    private static void restoreRespawnEntry(SidekickCpuController cpu, RespawnEntryState state) {
        switch (cpu != null ? cpu.getRespawnStrategy() : null) {
            case SonicRespawnStrategy walkIn -> walkIn.restoreEntryRewindState(
                    state instanceof SonicRespawnStrategy.RewindState walkInState ? walkInState : null);
            case KnucklesRespawnStrategy glide -> glide.restoreEntryRewindState(
                    state instanceof KnucklesRespawnStrategy.RewindState glideState ? glideState : null);
            case null, default -> { }
        }
    }
}
