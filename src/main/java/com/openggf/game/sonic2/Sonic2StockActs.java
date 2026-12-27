package com.openggf.game.sonic2;

import com.openggf.data.Rom;
import com.openggf.game.internal.StockActs;
import com.openggf.level.Level;

import java.io.IOException;
import java.util.List;
import java.util.stream.Stream;

import static com.openggf.game.internal.StockActs.*;
import static com.openggf.game.sonic2.scroll.Sonic2ZoneConstants.*;

/** The acts of Sonic 2 by name. The acts of a zone share their art, colours and background. */
final class Sonic2StockActs implements StockActs {
    static final Sonic2StockActs INSTANCE = new Sonic2StockActs();

    private static final List<Act> ALL = Stream.of(
            alike(ZONE_EHZ, "Emerald Hill", 2), alike(ZONE_CPZ, "Chemical Plant", 2), alike(ZONE_ARZ, "Aquatic Ruin", 2),
            alike(ZONE_CNZ, "Casino Night", 2), alike(ZONE_HTZ, "Hill Top", 2), alike(ZONE_MCZ, "Mystic Cave", 2),
            alike(ZONE_OOZ, "Oil Ocean", 2), alike(ZONE_MTZ, "Metropolis", 3), one(ZONE_SCZ, 0, "Sky Chase"),
            one(ZONE_WFZ, 0, "Wing Fortress"), one(ZONE_DEZ, 0, "Death Egg")).flatMap(List::stream).toList();

    private final Sonic2ZoneRegistry zones = new Sonic2ZoneRegistry();

    private Sonic2StockActs() { }

    @Override public List<Act> all() { return ALL; }

    @Override public Level read(Rom rom, int zone, int act) throws IOException {
        return new Sonic2(rom).readDetachedLevel(zones.getLevelDataForZone(zone).get(act).levelIndex());
    }
}
