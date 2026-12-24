package com.openggf.game.modzone;

/** Internal host capability: which of the game's own objects need the exact stage they were made for. */
public interface ModZoneStockObjects {
    /** Whether a stock object works in a level that is not one of the game's own. */
    boolean runsOutsideItsStage(ModObjectZoneSet family, int objectId);
}
