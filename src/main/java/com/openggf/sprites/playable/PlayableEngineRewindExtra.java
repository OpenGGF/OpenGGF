package com.openggf.sprites.playable;

import com.openggf.audio.GameSound;
import com.openggf.level.objects.PerObjectRewindSnapshot.ObjectSubclassRewindExtra;
import com.openggf.sprites.managers.SpinDashState;

/** Engine payload only; the exported player extra and creator subclass payload remain independent. */
record PlayableEngineRewindExtra(PendingInstaShieldRewindExtra pendingInstaShield,
                                NativePlayerSpeedWords.Snapshot nativeSpeedWords,
                                boolean timedDashReleased, int dropDashProgress, GameSound heldMovementSound,
                                boolean controllerCopyLocked,
                                int cutsceneControl,
                                RespawnEntryState respawnEntry,
                                int ctrl2Held, int ctrl2Pressed,
                                CrossingMoves crossingMoves)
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
        int dropDash = SpinDashState.dropDashProgress(player);
        boolean copyLocked = player.controller.retainsLockedControllerInput();
        var cpu = player.getCpuController();
        RespawnEntryState respawnEntry = captureRespawnEntry(cpu);
        int held = cpu == null ? 0 : cpu.getDiagnosticGeneratedHeldInput();
        int pressed = cpu == null ? 0 : cpu.getDiagnosticGeneratedPressedInput();
        return pending == null && words == null && !released && dropDash == 0 && !copyLocked && player.controller.cutsceneControl == 0
                && player.controller.heldMovementSound == null && respawnEntry == null
                && held == 0 && pressed == 0 && player.crossingMoves == null ? null
                : new PlayableEngineRewindExtra(pending, words, released, dropDash, player.controller.heldMovementSound, copyLocked,
                        player.controller.cutsceneControl, respawnEntry, held, pressed, player.crossingMoves);
    }

    static ObjectSubclassRewindExtra pending(ObjectSubclassRewindExtra extra) {
        return extra instanceof PlayableEngineRewindExtra engine ? engine.pendingInstaShield() : extra;
    }

    static void restore(AbstractPlayableSprite player, ObjectSubclassRewindExtra extra) {
        CrossingMoves.restore(player, extra instanceof PlayableEngineRewindExtra engine ? engine.crossingMoves() : null);
        player.nativeSpeedWords.restore(player.nativeSpeedPolicy() != null
                && extra instanceof PlayableEngineRewindExtra engine ? engine.nativeSpeedWords() : null);
        SpinDashState.restoreTimedRelease(player,
                extra instanceof PlayableEngineRewindExtra engine && engine.timedDashReleased());
        player.controller.heldMovementSound = extra instanceof PlayableEngineRewindExtra engine ? engine.heldMovementSound() : null;
        SpinDashState.restoreDropDash(player,
                extra instanceof PlayableEngineRewindExtra engine ? engine.dropDashProgress() : 0);
        player.controller.cutsceneControl = extra instanceof PlayableEngineRewindExtra engine
                ? engine.cutsceneControl() : 0;
        player.controller.restoreControllerCopyLock(
                extra instanceof PlayableEngineRewindExtra engine && engine.controllerCopyLocked());
        var cpu = player.getCpuController();
        if (cpu != null) {
            var saved = extra instanceof PlayableEngineRewindExtra engine ? engine : null;
            cpu.restoreLogicalLatches(saved == null ? 0 : saved.ctrl2Held(), saved == null ? 0 : saved.ctrl2Pressed());
        }
        restoreRespawnEntry(cpu,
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
