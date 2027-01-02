package com.openggf.game.coop;

import com.openggf.game.GameStateManager;
import com.openggf.level.LevelManager;
import com.openggf.level.objects.boss.AbstractBossInstance;

/** Each seat needs fresh team progress since entering the fight or last returning. */
record CoopBossProgress(int encounter, int hits) {
    static final CoopBossProgress OPEN = new CoopBossProgress(0, 0);

    static CoopBossProgress sample(LevelManager level, GameStateManager game) {
        return game.isBossFightActive() ? new CoopBossProgress(game.getCurrentBossId(), remaining(level)) : OPEN;
    }

    CoopBossProgress track(LevelManager level, GameStateManager game) {
        if (!game.isBossFightActive()) return OPEN;
        if (encounter == game.getCurrentBossId() && hits > 0) return this;
        // The arena can lock before a hittable boss is present.
        return sample(level, game);
    }

    boolean canReturn(LevelManager level, GameStateManager game) {
        if (encounter == 0 || game.getCurrentBossId() != encounter || game.isBossDefeatedFlag()) return true;
        int now = remaining(level);
        return now >= 0 && now < hits;
    }

    private static int remaining(LevelManager level) {
        var objects = level.getObjectManager();
        if (objects == null) return -1;
        int total = -1;
        for (var object : objects.getActiveObjects()) {
            if (object instanceof AbstractBossInstance boss && !object.isDestroyed()) {
                total = Math.max(0, total) + boss.hitsRemaining();
            }
        }
        return total;
    }
}
