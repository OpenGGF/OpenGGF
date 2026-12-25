package com.openggf.game.modzone;

import com.openggf.data.Rom;
import com.openggf.game.GameModule;
import com.openggf.game.modzone.ModLevelSettings.SourceStage;
import com.openggf.level.objects.ObjectSpawn;

import java.io.IOException;
import java.util.BitSet;
import java.util.List;

/** Internal host capability: what of a stage of the game goes along into a level that is not one of the game's own. */
public interface ModZoneStockObjects {
    /** Whether a stock object works, and has its picture, in a level made from {@code source}, which may be null. */
    boolean runsOutsideItsStage(ModObjectZoneSet family, SourceStage source, int objectId);

    /** The things that follow a way the game lays down in their stage, so that they only work where the game itself has put them. */
    default BitSet boundToTheirPlace(ModObjectZoneSet family) { return new BitSet(); }

    /** The things of {@code source} where the game itself has put them, as its ROM lists them. */
    default List<ObjectSpawn> placements(SourceStage source, Rom rom) throws IOException { return List.of(); }

    /** The tiles that the game keeps redrawing in a level made from {@code source}, as its ROM lists them. */
    default BitSet movingTiles(SourceStage source, Rom rom) throws IOException { return new BitSet(); }

    /** The colours that the game cycles in a level made from {@code source}: one mask of colour numbers for each palette line. */
    default int[] cycledColors(SourceStage source) { return new int[4]; }

    /** Whether the ground of such a level may be drawn with the colours of a palette line. */
    default boolean groundMayUse(int paletteLine) { return true; }

    /** What the levels of a game may hold; everything, unless its host says otherwise. */
    static ModZoneStockObjects of(GameModule module) {
        return module.getModZoneAdapter() instanceof ModZoneStockObjects limits ? limits : (family, source, objectId) -> true;
    }
}
