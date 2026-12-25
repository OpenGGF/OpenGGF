package com.openggf.game.sonic3k;

import com.openggf.data.Rom;
import com.openggf.game.internal.StockActs;
import com.openggf.level.Level;

import java.io.IOException;
import java.util.List;
import java.util.stream.Stream;

import static com.openggf.game.internal.StockActs.*;
import static com.openggf.game.sonic3k.constants.Sonic3kZoneIds.*;

/** The acts of Sonic 3 & Knuckles by name. Its tables have room for two acts each; places with only one are listed once. */
final class Sonic3kStockActs implements StockActs {
    static final Sonic3kStockActs INSTANCE = new Sonic3kStockActs();

    private static final List<Act> ALL = Stream.of(
            each(ZONE_AIZ, "Angel Island", 2), each(ZONE_HCZ, "Hydrocity", 2), each(ZONE_MGZ, "Marble Garden", 2),
            each(ZONE_CNZ, "Carnival Night", 2), each(ZONE_FBZ, "Flying Battery", 2), each(ZONE_ICZ, "IceCap", 2),
            each(ZONE_LBZ, "Launch Base", 2), each(ZONE_MHZ, "Mushroom Hill", 2), each(ZONE_SOZ, "Sandopolis", 2),
            each(ZONE_LRZ, "Lava Reef", 2), still(ZONE_LRZ_BOSS_HPZ, 0, "Lava Reef Boss", 0), one(ZONE_LRZ_BOSS_HPZ, 1, "Hidden Palace"),
            one(ZONE_DEZ_BOSS_SS_ARENA, 1, "Hidden Palace Shrine"), each(ZONE_SSZ, "Sky Sanctuary", 1), still(ZONE_SSZ, 1, "Sky Sanctuary", 2),
            each(ZONE_DEZ, "Death Egg", 2), one(ZONE_DEZ_BOSS_SS_ARENA, 0, "Death Egg Boss"), one(ZONE_DDZ, 0, "The Doomsday"),
            still(ZONE_INTRO_ENDING, 1, "Ending", 0), one(ZONE_ALZ, 0, "Azure Lake"), one(ZONE_BPZ, 0, "Balloon Park"),
            one(ZONE_DPZ, 0, "Desert Palace"), one(ZONE_CGZ, 0, "Chrome Gadget"), one(ZONE_EMZ, 0, "Endless Mine"),
            one(ZONE_GUMBALL, 0, "Gumball"), one(ZONE_GLOWING_SPHERE, 0, "Glowing Spheres"),
            still(ZONE_SLOT_MACHINE, 0, "Slot Machine", 0)).flatMap(List::stream).toList();

    private Sonic3kStockActs() { }

    @Override public List<Act> all() { return ALL; }

    @Override public Level read(Rom rom, int zone, int act) throws IOException {
        var level = Sonic3kObjectArtProvider.completeLevel(rom, zone, act);
        for (var line : Sonic3kObjectArtProvider.settledPalettes(rom, zone, act).entrySet())
            for (int color = 0; color < 16; color++) level.getPalette(line.getKey()).setColor(color, line.getValue().getColor(color));
        return level;
    }
}
