package com.openggf.game.coop;

import com.openggf.game.GameId;
import com.openggf.game.GameModuleRegistry;
import com.openggf.game.ZoneRegistry;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/** A local label and a portable starting point. A shared level's zone is relative to its pack. */
public record CoopStartChoice(String label, GameId game, int zone, int act, String contentDigest) {
    public CoopStartChoice {
        if (label.isBlank()) throw new IllegalArgumentException("Missing level label");
        Objects.requireNonNull(game);
        new CoopSession.Start(zone, act, contentDigest);
    }

    public CoopSession.Start start() {
        return new CoopSession.Start(zone, act, contentDigest);
    }

    /** Registries with non-campaign slots or multiple time periods supply their playable entries. */
    public interface Catalogue {
        List<CoopStartChoice> campaignStarts(GameId game);
    }

    public static List<CoopStartChoice> stock(GameId game) {
        var zones = GameModuleRegistry.createStockModule(game).getZoneRegistry();
        if (zones instanceof Catalogue catalogue) return List.copyOf(catalogue.campaignStarts(game));
        var rows = new ArrayList<CoopStartChoice>();
        for (int zone = 0; zone < zones.getZoneCount(); zone++) {
            for (int act = 0; act < zones.getActCount(zone); act++) rows.add(ordinary(game, zones, zone, act));
        }
        return List.copyOf(rows);
    }

    public static CoopStartChoice ordinary(GameId game, ZoneRegistry zones, int zone, int act) {
        String number = zones.getActCount(zone) > 1 ? " " + (act + 1) : "";
        return new CoopStartChoice(zones.getZoneName(zone) + number, game, zone, act, null);
    }
}
