package com.openggf.game.sonic1;

import com.openggf.data.Rom;
import com.openggf.game.internal.StockActs;
import com.openggf.level.Level;

import java.io.IOException;
import java.util.List;
import java.util.stream.Stream;

import static com.openggf.game.internal.StockActs.*;
import static com.openggf.game.sonic1.scroll.Sonic1ZoneConstants.*;

/** The acts of Sonic 1 by name. Only Scrap Brain changes: a factory outside, one inside, and Labyrinth in its colours. */
final class Sonic1StockActs implements StockActs {
    static final Sonic1StockActs INSTANCE = new Sonic1StockActs();

    private static final List<Act> ALL = Stream.of(
            alike(ZONE_GHZ, "Green Hill", 3), alike(ZONE_MZ, "Marble", 3), alike(ZONE_SYZ, "Spring Yard", 3),
            alike(ZONE_LZ, "Labyrinth", 3), alike(ZONE_SLZ, "Star Light", 3), each(ZONE_SBZ, "Scrap Brain", 3),
            one(ZONE_FZ, 0, "Final Zone"), one(ZONE_ENDING, 0, "Ending")).flatMap(List::stream).toList();

    private final Sonic1ZoneRegistry zones = new Sonic1ZoneRegistry();

    private Sonic1StockActs() { }

    @Override public List<Act> all() { return ALL; }

    @Override public Level read(Rom rom, int zone, int act) throws IOException {
        return new Sonic1(rom).buildDetachedPictureLevel(zones.getLevelDataForZone(zone).get(act).levelIndex());
    }
}
