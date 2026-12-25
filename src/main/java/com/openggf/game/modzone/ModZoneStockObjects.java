package com.openggf.game.modzone;

import com.openggf.game.GameModule;
import com.openggf.level.objects.ObjectSpawn;

/** Internal host capability: which of the game's own things need the exact stage they were made for. */
public interface ModZoneStockObjects {
    /** Whether a stock object works in a level that is not one of the game's own. */
    boolean runsOutsideItsStage(ModObjectZoneSet family, int objectId);

    /** Whether it can also be seen there: some scenery is drawn with the tiles of its own stage. */
    default boolean isDrawnOutsideItsStage(ModObjectZoneSet family, ObjectSpawn object) { return true; }

    /** Whether the ground of such a level may be drawn with the colours of a palette line. */
    default boolean groundMayUse(int paletteLine) { return true; }

    /** What the levels of a game may hold; everything, unless its host says otherwise. */
    static ModZoneStockObjects of(GameModule module) {
        return module.getModZoneAdapter() instanceof ModZoneStockObjects limits ? limits : (family, objectId) -> true;
    }
}
