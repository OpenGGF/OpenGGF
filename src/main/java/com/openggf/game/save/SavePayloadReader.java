package com.openggf.game.save;

import com.openggf.game.GameStateManager;

import java.util.List;
import java.util.Map;

/** Internal readers preserving permissive data-select save compatibility. */
public final class SavePayloadReader {
    private SavePayloadReader() {}

    public static SelectedTeam readTeam(Map<String, Object> payload) {
        String main = String.valueOf(payload.getOrDefault("mainCharacter", "sonic"));
        Object sidekicksRaw = payload.get("sidekicks");
        List<String> sidekicks = sidekicksRaw instanceof List<?>
                ? ((List<?>) sidekicksRaw).stream().map(String::valueOf).toList()
                : List.of();
        return new SelectedTeam(main, sidekicks);
    }

    public static int readInt(Map<String, Object> payload, String key, int fallback) {
        Object value = payload.get(key);
        return value instanceof Number number ? number.intValue() : fallback;
    }

    public static void restoreCommonProgress(GameStateManager state, int lives, int continues,
                                             Map<String, Object> payload) {
        state.restoreSaveProgress(lives, continues, integers(payload.get("chaosEmeralds")),
                integers(payload.get("superEmeralds")),
                payload.get("emeraldsConverted") instanceof Boolean converted ? converted : null);
    }

    /** A missing or unusable optional cursor must not discard an otherwise playable slot. */
    public static int readSpecialStageIndex(Map<String, Object> payload, int stageCount, int fallback) {
        if (payload.get("currentSpecialStageIndex") instanceof Number number) {
            double value = number.doubleValue();
            if (value >= 0 && value < stageCount && value == Math.rint(value)) return (int) value;
        }
        return fallback;
    }

    private static List<Integer> integers(Object raw) {
        if (!(raw instanceof List<?> list)) return List.of();
        return list.stream().filter(Number.class::isInstance).map(Number.class::cast).map(Number::intValue).toList();
    }
}
