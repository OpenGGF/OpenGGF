package com.openggf.game.sonic2.dataselect;

import com.openggf.game.GameStateManager;
import com.openggf.game.NativeGameStateOps;
import com.openggf.game.ZoneKey;
import com.openggf.game.internal.PartialSaveFields;
import com.openggf.game.save.RuntimeSaveCapture;
import com.openggf.game.save.RuntimeSaveContext;
import com.openggf.game.save.SavePayloadReader;
import com.openggf.game.save.SaveReason;
import com.openggf.game.save.SaveSnapshotProvider;
import com.openggf.game.sonic2.scroll.Sonic2ZoneConstants;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class S2SaveSnapshotProvider implements SaveSnapshotProvider, PartialSaveFields {
    @Override
    public Set<String> partialFields(SaveReason reason) {
        return Set.of();
    }

    @Override
    public Update updateFor(SaveReason reason, RuntimeSaveContext context) {
        // The ending's save follows the last act's own. After an authored campaign no zone is loaded:
        // the level manager holds a sentinel past the registry, which is not a place to resume at.
        boolean pastLastZone = reason == SaveReason.PROGRESSION_SAVE
                && context.zoneKey() instanceof ZoneKey.Stock stock
                && stock.zoneIndex() > Sonic2ZoneConstants.ZONE_DEZ;
        return Update.only(pastLastZone
                ? Set.of("lives", "chaosEmeralds", "currentSpecialStageIndex") : Set.of());
    }

    @Override
    public Map<String, Object> capture(SaveReason reason, RuntimeSaveContext context) {
        boolean hasLiveState = context.hasLiveGameplayState();
        if (reason != SaveReason.NEW_SLOT_START && !hasLiveState) {
            throw new IllegalStateException("Save reason " + reason + " requires a live runtime/gameplay mode");
        }
        Map<String, Object> payload = new LinkedHashMap<>();
        int zone = context.currentZone();
        int act = context.currentAct();
        int lives = context.lives();
        List<Integer> chaosEmeralds = context.chaosEmeralds();
        boolean clear = context.isClear();
        ZoneKey zoneKey = context.zoneKey();
        if (zoneKey instanceof ZoneKey.Stock) {
            payload.put("zone", zone);
        } else {
            S2SavedZone.write(payload, zoneKey);
        }
        payload.put("act", act);
        payload.put("mainCharacter", context.selectedTeam().mainCharacter());
        payload.put("sidekicks", context.selectedTeam().sidekicks());
        payload.put("lives", lives);
        payload.put("chaosEmeralds", chaosEmeralds);
        payload.put("currentSpecialStageIndex", RuntimeSaveCapture.currentSpecialStageIndex(context));
        payload.put("clear", clear);
        payload.put("progressCode", zoneKey instanceof ZoneKey.Stock ? zone + 1 : 1);
        payload.put("clearState", clear ? 1 : 0);
        return payload;
    }

    @Override
    public boolean restoreProgress(GameStateManager state, int lives, int continues, Map<String, Object> payload) {
        SavePayloadReader.restoreCommonProgress(state, lives, continues, payload);
        // Older slots only recorded wins. Obj59 advances on a win (loc_36172, s2.asm:72583-72594),
        // so retry the first missing emerald. A complete set wraps to stage zero.
        int count = state.getSpecialStageCount();
        int firstMissing = 0;
        while (firstMissing < count && state.hasEmerald(firstMissing)) firstMissing++;
        int index = SavePayloadReader.readSpecialStageIndex(payload, count, firstMissing == count ? 0 : firstMissing);
        NativeGameStateOps.restoreSpecialStageSaveProgress(state,
                NativeGameStateOps.specialRingCollection(state), index);
        return true;
    }
}
