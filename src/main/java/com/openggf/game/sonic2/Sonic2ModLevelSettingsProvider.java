package com.openggf.game.sonic2;

import com.openggf.data.Rom;
import com.openggf.game.PlayerCharacter;
import com.openggf.game.modzone.ModLevelSettings.StockScrollSource;
import com.openggf.game.modzone.StockModLevelSettingsProvider;
import com.openggf.game.sonic2.scroll.Sonic2ScrollHandlerProvider;
import com.openggf.game.sonic2.scroll.Sonic2ZoneConstants;
import com.openggf.game.sonic2.scroll.SwScrlScz;
import com.openggf.level.Palette;

import java.io.IOException;

/** Every Sonic 2 background without its act's events; authored water borrows the Aquatic Ruin palette. */
public final class Sonic2ModLevelSettingsProvider extends StockModLevelSettingsProvider {
    public Sonic2ModLevelSettingsProvider() {
        super(all(
                acts(Sonic2ZoneConstants.ZONE_EHZ, "Emerald Hill", 2),
                acts(Sonic2ZoneConstants.ZONE_CPZ, "Chemical Plant", 2),
                acts(Sonic2ZoneConstants.ZONE_ARZ, "Aquatic Ruin", 2),
                acts(Sonic2ZoneConstants.ZONE_CNZ, "Casino Night", 2),
                acts(Sonic2ZoneConstants.ZONE_HTZ, "Hill Top", 2),
                acts(Sonic2ZoneConstants.ZONE_MCZ, "Mystic Cave", 2),
                acts(Sonic2ZoneConstants.ZONE_OOZ, "Oil Ocean", 2),
                acts(Sonic2ZoneConstants.ZONE_MTZ, "Metropolis", 3),
                acts(Sonic2ZoneConstants.ZONE_SCZ, "Sky Chase", 1),
                acts(Sonic2ZoneConstants.ZONE_WFZ, "Wing Fortress", 1),
                acts(Sonic2ZoneConstants.ZONE_DEZ, "Death Egg", 1)));
    }

    /**
     * InitCam_ARZ and InitCam_MCZ (s2.asm:15066-15087, s2.asm:15025-15041) begin the background of the
     * first acts far above the camera, for ground as deep as theirs. Near the top of a new level the second acts' rule fits.
     */
    @Override public StockScrollSource sourceForNewLevel(int zone, int act) {
        return zone == Sonic2ZoneConstants.ZONE_ARZ || zone == Sonic2ZoneConstants.ZONE_MCZ
                ? new StockScrollSource(zone, 1) : super.sourceForNewLevel(zone, act);
    }

    @Override protected StockScroll createStockScroll(StockScrollSource source, Rom rom) throws IOException {
        if (source.zone() == Sonic2ZoneConstants.ZONE_SCZ) return new StockScroll(SwScrlScz.withoutTornado(), true);
        if (rom == null) throw new IOException("Sonic 2 backgrounds require the host ROM scroll tables");
        // The existing handlers retain shipped fixBugs=0, including Emerald Hill's final two unwritten scanlines.
        var game = Sonic2ScrollHandlerProvider.detached(rom);
        return new StockScroll(game.getHandler(source.zone()),
                (x, y) -> {
                    game.resetZoneState();
                    game.initForZone(source.zone(), source.act(), x, y);
                },
                // Before their events begin, Wing Fortress and Death Egg move the background camera with
                // the camera, pixel for pixel: LevEvents_WFZ_Routine2 (s2.asm:20617-20629) and SwScrl_DEZ
                // (s2.asm:17437-17450). Placing it anew each frame does the same.
                (x, y) -> game.getBgCamera().init(source.zone(), source.act(), x, y),
                true);
    }

    @Override protected Palette[] loadWaterPalette(Rom rom, PlayerCharacter character) {
        return new Sonic2WaterDataProvider().getUnderwaterPalette(rom, Sonic2ZoneConstants.ROM_ZONE_ARZ, 0, character);
    }
}
