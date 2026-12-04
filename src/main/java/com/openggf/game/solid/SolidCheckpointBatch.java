package com.openggf.game.solid;

import com.openggf.game.PlayableEntity;
import com.openggf.level.objects.ObjectInstance;

import java.util.Map;

@com.openggf.game.ModApi
public record SolidCheckpointBatch(
        ObjectInstance object,
        Map<PlayableEntity, PlayerSolidContactResult> perPlayer) {

    public SolidCheckpointBatch {
        perPlayer = defensiveCopy(perPlayer);
    }

    /**
     * Identity-keyed immutable view of the caller's results.
     *
     * <p>A batch is built for every solid object every frame, so this sits in
     * the steady-state allocation path. An empty map short-circuits to
     * {@link Map#of()} — the common case, for every object that resolves no
     * contact this frame. The engine's resolver hands over a
     * {@link SolidContactResultMap}, which this constructor seals in place:
     * every later mutation throws, so the batch is as immutable as a copy
     * without building a second table. Any other map is copied into a sealed
     * identity-keyed map, because callers hand over a map they built and the
     * batch outlives the call.
     */
    private static Map<PlayableEntity, PlayerSolidContactResult> defensiveCopy(
            Map<PlayableEntity, PlayerSolidContactResult> source) {
        if (source.isEmpty()) {
            return Map.of();
        }
        if (source instanceof SolidContactResultMap compact) {
            return compact.seal();
        }
        return SolidContactResultMap.sealedCopyOf(source);
    }
}
