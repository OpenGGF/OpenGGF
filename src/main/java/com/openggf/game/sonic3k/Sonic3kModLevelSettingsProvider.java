package com.openggf.game.sonic3k;

import com.openggf.data.Rom;
import com.openggf.game.PlayerCharacter;
import com.openggf.game.modzone.ModLevelSettings.StockScrollSource;
import com.openggf.game.modzone.StockModLevelSettingsProvider;
import com.openggf.game.sonic3k.constants.Sonic3kConstants;
import com.openggf.game.sonic3k.constants.Sonic3kZoneIds;
import com.openggf.game.sonic3k.scroll.LbzBackgroundEvents;
import com.openggf.game.sonic3k.scroll.SwScrlAiz;
import com.openggf.game.sonic3k.scroll.SwScrlCnz;
import com.openggf.game.sonic3k.scroll.SwScrlDdz;
import com.openggf.game.sonic3k.scroll.SwScrlFbz;
import com.openggf.game.sonic3k.scroll.SwScrlGumball;
import com.openggf.game.sonic3k.scroll.SwScrlHcz;
import com.openggf.game.sonic3k.scroll.SwScrlHpz;
import com.openggf.game.sonic3k.scroll.SwScrlIcz;
import com.openggf.game.sonic3k.scroll.SwScrlLrz;
import com.openggf.game.sonic3k.scroll.SwScrlMgz;
import com.openggf.game.sonic3k.scroll.SwScrlMhz;
import com.openggf.game.sonic3k.scroll.SwScrlPachinko;
import com.openggf.game.sonic3k.scroll.SwScrlS3kDefault;
import com.openggf.game.sonic3k.scroll.SwScrlS3kDez;
import com.openggf.game.sonic3k.scroll.SwScrlSoz;
import com.openggf.game.sonic3k.scroll.SwScrlSsz;
import com.openggf.level.Palette;

import java.io.IOException;

/**
 * The Sonic 3 & Knuckles backgrounds as they move while no event of their act is running: no opening
 * scene, rising floor, chase, boss or shaking. The slot machine, the ending and the boss of Lava Reef
 * have none that works alone. Authored water borrows Hydrocity Act 1's ROM palette.
 */
public final class Sonic3kModLevelSettingsProvider extends StockModLevelSettingsProvider {
    public Sonic3kModLevelSettingsProvider() {
        super(moving(Sonic3kStockActs.INSTANCE));
    }

    @Override protected StockScroll createStockScroll(StockScrollSource source, Rom rom) throws IOException {
        return switch (source.zone()) {
            case Sonic3kZoneIds.ZONE_AIZ -> new StockScroll(SwScrlAiz.detachedPresentation(), false);
            case Sonic3kZoneIds.ZONE_HCZ -> new StockScroll(new SwScrlHcz(table(rom,
                    Sonic3kConstants.HCZ_WATERLINE_SCROLL_DATA_ADDR, Sonic3kConstants.HCZ_WATERLINE_SCROLL_DATA_SIZE)), false);
            case Sonic3kZoneIds.ZONE_MGZ -> new StockScroll(SwScrlMgz.detachedPresentation(), true);
            case Sonic3kZoneIds.ZONE_CNZ -> new StockScroll(SwScrlCnz.detachedPresentation(), false);
            // Supplying null selects the pure indoor deformation, which no event of the act redraws.
            case Sonic3kZoneIds.ZONE_FBZ -> new StockScroll(new SwScrlFbz(() -> null), true);
            case Sonic3kZoneIds.ZONE_ICZ -> new StockScroll(SwScrlIcz.detachedPresentation(), true);
            case Sonic3kZoneIds.ZONE_LBZ -> new StockScroll(LbzBackgroundEvents.detachedPresentation(
                    table(rom, Sonic3kConstants.LBZ_WATERLINE_SCROLL_DATA_ADDR, Sonic3kConstants.LBZ_WATERLINE_SCROLL_DATA_SIZE),
                    table(rom, Sonic3kConstants.LBZ_DEATH_EGG_WAVE_DATA_ADDR, Sonic3kConstants.LBZ_DEATH_EGG_WAVE_DATA_SIZE)), false);
            case Sonic3kZoneIds.ZONE_MHZ -> new StockScroll(SwScrlMhz.detachedPresentation(), false);
            case Sonic3kZoneIds.ZONE_SOZ -> new StockScroll(SwScrlSoz.detachedPresentation(needed(rom)), false);
            case Sonic3kZoneIds.ZONE_LRZ -> new StockScroll(SwScrlLrz.detachedPresentation(), false);
            case Sonic3kZoneIds.ZONE_SSZ -> new StockScroll(SwScrlSsz.detachedPresentation(), true);
            case Sonic3kZoneIds.ZONE_DEZ -> new StockScroll(new SwScrlS3kDez(), false);
            case Sonic3kZoneIds.ZONE_LRZ_BOSS_HPZ -> new StockScroll(SwScrlHpz.detachedPresentation(false), false);
            // Behind the last boss the Earth stands as still as it does in act 2.
            case Sonic3kZoneIds.ZONE_DEZ_BOSS_SS_ARENA -> new StockScroll(source.act() == 0
                    ? new SwScrlS3kDez() : SwScrlHpz.detachedPresentation(true), false);
            case Sonic3kZoneIds.ZONE_DDZ -> new StockScroll(SwScrlDdz.detachedPresentation(), false);
            case Sonic3kZoneIds.ZONE_GUMBALL -> new StockScroll(SwScrlGumball.detachedPresentation(), false);
            case Sonic3kZoneIds.ZONE_GLOWING_SPHERE -> new StockScroll(new SwScrlPachinko(), false);
            // The two-player courses draw their pictures in their own mode. Another level of theirs
            // moves its background at a quarter of the camera's speed.
            default -> new StockScroll(new SwScrlS3kDefault(), false);
        };
    }

    /** The second act of Sky Sanctuary and the boss of Lava Reef draw theirs while they play. */
    @Override public StockScrollSource sourceFor(int zone, int act) {
        return zone == Sonic3kZoneIds.ZONE_SSZ && act > 0 || zone == Sonic3kZoneIds.ZONE_LRZ_BOSS_HPZ && act == 0
                ? null : super.sourceFor(zone, act);
    }

    /** The chamber of Hidden Palace lies deep; its hall shows the same crystals near the top of a level. */
    @Override public StockScrollSource sourceForNewLevel(int zone, int act) {
        return zone == Sonic3kZoneIds.ZONE_LRZ_BOSS_HPZ && act == 1
                ? new StockScrollSource(Sonic3kZoneIds.ZONE_DEZ_BOSS_SS_ARENA, 1) : super.sourceForNewLevel(zone, act);
    }

    @Override public int windowX(StockScrollSource source) {
        if (source.zone() == Sonic3kZoneIds.ZONE_SSZ) return SwScrlSsz.CLOUD_WINDOW_LAYOUT_X;
        return source.zone() == Sonic3kZoneIds.ZONE_ICZ && source.act() == 0 ? SwScrlIcz.ICZ1_INTRO_BG_PLANE_X : 0;
    }

    private static byte[] table(Rom rom, int address, int size) throws IOException {
        return needed(rom).readBytes(address, size);
    }

    private static Rom needed(Rom rom) throws IOException {
        if (rom == null) throw new IOException("This Sonic 3 & Knuckles background requires the host ROM scroll tables");
        return rom;
    }

    @Override protected Palette[] loadWaterPalette(Rom rom, PlayerCharacter character) {
        return new Sonic3kWaterDataProvider().getUnderwaterPalette(rom, Sonic3kZoneIds.ZONE_HCZ, 0, character);
    }
}
