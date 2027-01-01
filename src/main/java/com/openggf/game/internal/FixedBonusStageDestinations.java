package com.openggf.game.internal;

import com.openggf.game.BonusStageProvider;
import com.openggf.game.BonusStageState;
import com.openggf.game.BonusStageType;
import com.openggf.level.LevelManager;
import com.openggf.level.LevelReloadPreparationAccess;

/**
 * This provider knows both normal load destinations at the start of each fade.
 * Reading the packed entry zone and act before onEnter is side-effect free.
 * The exit destination comes from the saved visit, independent of its rewards.
 */
public interface FixedBonusStageDestinations extends BonusStageProvider {
    static void prepareEntry(LevelManager level, BonusStageProvider provider, BonusStageType type) {
        if (provider instanceof FixedBonusStageDestinations fixed) {
            prepare(level, fixed.getZoneId(type));
        }
    }

    static void prepareReturn(LevelManager level, BonusStageProvider provider, BonusStageState visit) {
        if (visit != null && provider instanceof FixedBonusStageDestinations) {
            prepare(level, visit.savedZoneAndAct());
        }
    }

    // Predecode only stock ROM data. The fade callback still owns provider
    // entry, checkpoint state, rewards and the actual level switch.
    private static void prepare(LevelManager level, int zoneAndAct) {
        if (zoneAndAct < 0) return;
        LevelReloadPreparationAccess.prepareZoneEntry(level, (zoneAndAct >>> 8) & 0xFF, zoneAndAct & 0xFF);
    }
}
