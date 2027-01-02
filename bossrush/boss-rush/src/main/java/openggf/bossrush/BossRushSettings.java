package openggf.bossrush;

import com.openggf.mods.ModMessages;

import java.util.List;
import java.util.Objects;

record BossRushSettings(int rings, int lives, LifeLoss lifeLoss, Character character,
                        RestStopSupplies restStopSupplies, Carry finalCarry, BossRushGames games,
                        PitStops pitStops, List<BossRushEncounter> customRoute, boolean hard) {
    BossRushSettings(int rings, int lives, LifeLoss lifeLoss, Character character,
                     RestStopSupplies supplies, Carry carry, BossRushGames games,
                     PitStops pitStops, List<BossRushEncounter> customRoute) {
        this(rings, lives, lifeLoss, character, supplies, carry, games, pitStops, customRoute, false);
    }

    BossRushSettings(int rings, int lives, LifeLoss lifeLoss, Character character,
                     RestStopSupplies supplies, Carry carry, BossRushGames games, PitStops pitStops) {
        this(rings, lives, lifeLoss, character, supplies, carry, games, pitStops, null);
    }

    BossRushSettings(int rings, int lives, LifeLoss lifeLoss, Character character,
                     RestStopSupplies supplies, Carry carry, BossRushGames games) {
        this(rings, lives, lifeLoss, character, supplies, carry, games, PitStops.EVERY_3RD, null);
    }

    BossRushSettings(int rings, int lives, LifeLoss lifeLoss, Character character,
                     RestStopSupplies supplies, Carry carry) {
        this(rings, lives, lifeLoss, character, supplies, carry, BossRushGames.SONIC_2);
    }

    BossRushSettings(int rings, int lives, LifeLoss lifeLoss, Character character) {
        this(rings, lives, lifeLoss, character, RestStopSupplies.RESTOCK);
    }

    BossRushSettings(int rings, int lives, LifeLoss lifeLoss, Character character, RestStopSupplies supplies) {
        this(rings, lives, lifeLoss, character, supplies, Carry.ALL);
    }

    static BossRushSettings defaults() {
        return new BossRushSettings(3, 3, LifeLoss.RETRY_BOSS, Character.SONIC);
    }

    BossRushSettings {
        if (rings < 0 || rings > 50 || lives < 0 || lives > 99) {
            throw new IllegalArgumentException("Boss Rush rings or lives out of range");
        }
        Objects.requireNonNull(lifeLoss, "lifeLoss");
        Objects.requireNonNull(character, "character");
        Objects.requireNonNull(restStopSupplies, "restStopSupplies");
        Objects.requireNonNull(finalCarry, "finalCarry");
        Objects.requireNonNull(games, "games");
        Objects.requireNonNull(pitStops, "pitStops");
        customRoute = customRoute == null ? null : List.copyOf(customRoute);
        if (hard) {
            // All runs sharing the Hard record key play by exactly these rules.
            rings = 0;
            lives = 3;
            lifeLoss = LifeLoss.RETRY_BOSS;
            pitStops = PitStops.OFF;
            restStopSupplies = RestStopSupplies.RESTOCK;
            finalCarry = Carry.NONE;
        }
    }

    BossRushSettings hardMode() {
        return new BossRushSettings(rings, lives, lifeLoss, character, restStopSupplies, finalCarry, games,
                pitStops, customRoute, true);
    }

    boolean isCustomRoute() {
        return customRoute != null;
    }

    BossRushSettings withGames(BossRushGames choice) {
        var runners = choice.characters();
        var runner = runners.contains(character) ? character : runners.getFirst();
        return new BossRushSettings(rings, lives, lifeLoss, runner, restStopSupplies, finalCarry, choice, pitStops, null, hard);
    }

    BossRushSettings withPitStops(PitStops choice) {
        return new BossRushSettings(rings, lives, lifeLoss, character, restStopSupplies, finalCarry, games, choice, customRoute, hard);
    }

    BossRushSettings withCustomRoute(List<BossRushEncounter> encounters) {
        return new BossRushSettings(rings, lives, lifeLoss, character, restStopSupplies, finalCarry, games, pitStops,
                Objects.requireNonNull(encounters, "encounters"), hard);
    }

    List<BossRushEncounter> route() {
        return customRoute != null ? customRoute : games.route(character);
    }

    String fingerprint() {
        if (hard) {
            String scope = isCustomRoute() ? "custom-" + BossRushCustomRoute.routeKey(customRoute) : games.code;
            return "hard1-" + scope + "-" + character.code;
        }
        if (customRoute != null) {
            // Key custom routes by their exact ordered encounter list so they never mix with full-game records.
            // Keep the prefix compact so best-<fingerprint>-<encounter>.txt stays within storage's 64-char limit.
            String supplies = pitStops == PitStops.OFF ? "n"
                    : restStopSupplies == RestStopSupplies.RESTOCK ? "r" : "s";
            String rules = String.join("-", "custom", BossRushCustomRoute.routeKey(customRoute),
                    character.code.substring(0, 1), Integer.toString(rings), Integer.toString(lives),
                    lifeLoss == LifeLoss.RETRY_BOSS ? "r" : "s", supplies);
            if (finalCarry != Carry.ALL) rules += "-c" + finalCarry.code;
            if (pitStops != PitStops.EVERY_BOSS) rules += "-p" + pitStops.code;
            return rules;
        }
        // Keep totals and splits separate for each cartridge set and runner.
        // The original s2 key still owns the eleven-fight records.
        String supplies = pitStops == PitStops.OFF ? "none"
                : restStopSupplies == RestStopSupplies.RESTOCK ? "restock" : "shared";
        String rules = String.join("-", "track1", games.code, character.code, Integer.toString(rings), Integer.toString(lives),
                lifeLoss == LifeLoss.RETRY_BOSS ? "retry" : "restart", supplies);
        // Leave room for the encounter ID within scene storage's 64-character names.
        if (finalCarry != Carry.ALL) rules += "-c" + finalCarry.code;
        if (pitStops != PitStops.EVERY_BOSS) rules += "-p" + pitStops.code;
        return rules;
    }

    enum PitStops {
        EVERY_BOSS("Every boss", "settings.pit_stops.every_boss", "1", 1),
        EVERY_2ND("Every 2nd boss", "settings.pit_stops.every_2nd", "2", 2),
        EVERY_3RD("Every 3rd boss", "settings.pit_stops.every_3rd", "3", 3),
        OFF("Off", "settings.pit_stops.off", "0", 0);

        final String label;
        final String labelKey;
        final String code;
        final int interval;

        PitStops(String label, String labelKey, String code, int interval) {
            this.label = label;
            this.labelKey = labelKey;
            this.code = code;
            this.interval = interval;
        }

        String label(ModMessages messages) {
            return BossRushText.msg(messages, labelKey, label);
        }

        boolean dueAfter(int encounterIndex, int routeSize) {
            if (interval <= 0 || encounterIndex < 0 || encounterIndex >= routeSize - 1) {
                return false;
            }
            int completed = encounterIndex + 1;
            return completed == routeSize - 1 || completed % interval == 0;
        }
    }

    enum Carry {
        ALL("All", "settings.carry.all", "a", true, true),
        RINGS("Rings", "settings.carry.rings", "r", true, false),
        SHIELD("Shield", "settings.carry.shield", "s", false, true),
        NONE("None", "settings.carry.none", "n", false, false);

        final String label;
        final String labelKey;
        final String code;
        final boolean rings;
        final boolean shield;

        Carry(String label, String labelKey, String code, boolean rings, boolean shield) {
            this.label = label;
            this.labelKey = labelKey;
            this.code = code;
            this.rings = rings;
            this.shield = shield;
        }

        String label(ModMessages messages) {
            return BossRushText.msg(messages, labelKey, label);
        }
    }

    enum RestStopSupplies {
        RESTOCK("Restock", "settings.supplies.restock"),
        SHARED_STOCK("Shared stock", "settings.supplies.shared_stock");

        final String label;
        final String labelKey;

        RestStopSupplies(String label, String labelKey) {
            this.label = label;
            this.labelKey = labelKey;
        }

        String label(ModMessages messages) {
            return BossRushText.msg(messages, labelKey, label);
        }
    }

    enum LifeLoss {
        RETRY_BOSS("Retry boss", "settings.life_loss.retry_boss"),
        RESTART_RUN("Restart run", "settings.life_loss.restart_run");

        final String label;
        final String labelKey;

        LifeLoss(String label, String labelKey) {
            this.label = label;
            this.labelKey = labelKey;
        }

        String label(ModMessages messages) {
            return BossRushText.msg(messages, labelKey, label);
        }
    }

    enum Character {
        SONIC("sonic", "Sonic"), TAILS("tails", "Tails"), KNUCKLES("knuckles", "Knuckles");

        final String code;
        final String label;

        Character(String code, String label) {
            this.code = code;
            this.label = label;
        }
    }
}
