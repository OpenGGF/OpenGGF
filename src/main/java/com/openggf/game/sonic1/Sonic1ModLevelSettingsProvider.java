package com.openggf.game.sonic1;

import com.openggf.data.Rom;
import com.openggf.game.PlayerCharacter;
import com.openggf.game.modzone.ModLevelSettings.StockScrollSource;
import com.openggf.game.modzone.StockModLevelSettingsProvider;
import com.openggf.game.sonic1.constants.Sonic1Constants;
import com.openggf.game.sonic1.scroll.Sonic1ScrollHandlerProvider;
import com.openggf.game.sonic1.scroll.Sonic1ZoneConstants;
import com.openggf.level.Palette;

import java.io.IOException;

/**
 * Every Sonic 1 background: the camera alone moves them all. Labyrinth lends its underwater palette
 * to authored water.
 */
public final class Sonic1ModLevelSettingsProvider extends StockModLevelSettingsProvider {
    public Sonic1ModLevelSettingsProvider() {
        super(all(
                acts(Sonic1ZoneConstants.ZONE_GHZ, "Green Hill", 3),
                acts(Sonic1ZoneConstants.ZONE_MZ, "Marble", 3),
                acts(Sonic1ZoneConstants.ZONE_SYZ, "Spring Yard", 3),
                acts(Sonic1ZoneConstants.ZONE_LZ, "Labyrinth", 3),
                acts(Sonic1ZoneConstants.ZONE_SLZ, "Star Light", 3),
                acts(Sonic1ZoneConstants.ZONE_SBZ, "Scrap Brain", 3),
                acts(Sonic1ZoneConstants.ZONE_FZ, "Final Zone", 1),
                acts(Sonic1ZoneConstants.ZONE_ENDING, "Ending", 1)));
    }

    @Override protected StockScroll createStockScroll(StockScrollSource source, Rom rom) throws IOException {
        var game = new Sonic1ScrollHandlerProvider();
        game.load(rom);
        // Scrap Brain act 3 is a Labyrinth act: the provider picks its handler by the act it starts.
        game.initForZone(source.zone(), source.act(), 0, 0);
        return new StockScroll(game.getHandler(source.zone()), true);
    }

    @Override protected Palette[] loadWaterPalette(Rom rom, PlayerCharacter character) {
        return new Sonic1WaterDataProvider().getUnderwaterPalette(rom, Sonic1Constants.ZONE_LZ, 0, character);
    }
}
