package com.openggf.mods;

import com.openggf.catalog.StockGameCatalog;
import com.openggf.game.GameId;
import com.openggf.game.GameModule;
import com.openggf.game.GameModuleRegistry;
import com.openggf.game.ZoneRegistry;
import com.openggf.game.internal.DevelopmentActSelector;

import java.util.Optional;

/** A one-based CLI act resolved against the selected game's stock level list. */
public record DevelopmentAct(String game, int zoneIndex, int actIndex) {
    private static final String PROPERTY = "ggfmod.dev.start";

    /** Reject bad targets before launching a window. Only local data packs can request direct entry. */
    static DevelopmentAct resolve(ModDescriptor descriptor, String zoneName, int act) {
        var manifest = descriptor.manifest();
        String game = manifest.baseGame();
        if (manifest.type() != ModType.PATCH || !StockGameCatalog.isStockCode(game)
                || manifest.entrypoint() != null || descriptor.containsCode() || manifest.campaign() != null) {
            throw new IllegalArgumentException("Direct act start requires a data pack for one stock game");
        }
        ZoneRegistry levels = GameModuleRegistry.createStockModule(GameId.fromCode(game)).getZoneRegistry();
        String name = zoneName.strip().replace('-', ' ').replace('_', ' ');
        for (int zone = 0; zone < levels.getZoneCount(); zone++) {
            if (name.isBlank() || !name.equalsIgnoreCase(levels.getZoneName(zone))) continue;
            if (levels instanceof DevelopmentActSelector selector) {
                return new DevelopmentAct(game, zone, selector.developmentActIndex(zone, act));
            }
            int count = levels.getActCount(zone);
            if (act < 1 || act > count) {
                throw new IllegalArgumentException("Choose an act from 1 to " + count + " for " + name);
            }
            return new DevelopmentAct(game, zone, act - 1);
        }
        throw new IllegalArgumentException("Unknown zone '" + zoneName + "' for " + game
                + ". Use the full zone name without the word Zone.");
    }

    public String jvmArgument() {
        return "-D" + PROPERTY + "=" + game + ":" + zoneIndex + ":" + actIndex;
    }

    /** Ordinary launches never read this hint. Recheck the active registry in the new process. */
    public static Optional<DevelopmentAct> configured(GameModule module) {
        if (!DevelopmentModSource.isConfigured() || module == null) return Optional.empty();
        String target = System.getProperty(PROPERTY);
        if (target == null) return Optional.empty();
        String[] parts = target.split(":", -1);
        if (parts.length != 3 || !module.getGameCode().equals(parts[0])) return Optional.empty();
        if (!parts[1].matches("[0-9]{1,4}") || !parts[2].matches("[0-9]{1,4}")) return Optional.empty();
        int zone = Integer.parseInt(parts[1]);
        int act = Integer.parseInt(parts[2]);
        var levels = module.getZoneRegistry();
        if (zone < 0 || zone >= levels.getZoneCount() || act < 0 || act >= levels.getActCount(zone)) {
            return Optional.empty();
        }
        return Optional.of(new DevelopmentAct(parts[0], zone, act));
    }
}
