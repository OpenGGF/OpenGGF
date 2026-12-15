package openggf.bossrush;

import java.util.List;
import java.util.Objects;

record BossRushSettings(int rings, int lives, LifeLoss lifeLoss, Character character,
                        RestStopSupplies restStopSupplies, Carry finalCarry, BossRushGames games,
                        PitStops pitStops) {
    BossRushSettings(int rings, int lives, LifeLoss lifeLoss, Character character,
                     RestStopSupplies supplies, Carry carry, BossRushGames games) {
        this(rings, lives, lifeLoss, character, supplies, carry, games, PitStops.EVERY_3RD);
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
    }

    BossRushSettings withGames(BossRushGames choice) {
        var runners = choice.characters();
        var runner = runners.contains(character) ? character : runners.getFirst();
        return new BossRushSettings(rings, lives, lifeLoss, runner, restStopSupplies, finalCarry, choice, pitStops);
    }

    BossRushSettings withPitStops(PitStops choice) {
        return new BossRushSettings(rings, lives, lifeLoss, character, restStopSupplies, finalCarry, games, choice);
    }

    List<BossRushEncounter> route() {
        return games.route(character);
    }

    String fingerprint() {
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
        EVERY_BOSS("Every boss", "1", 1),
        EVERY_2ND("Every 2nd boss", "2", 2),
        EVERY_3RD("Every 3rd boss", "3", 3),
        OFF("Off", "0", 0);

        final String label;
        final String code;
        final int interval;

        PitStops(String label, String code, int interval) {
            this.label = label;
            this.code = code;
            this.interval = interval;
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
        ALL("All", "a", true, true), RINGS("Rings", "r", true, false),
        SHIELD("Shield", "s", false, true), NONE("None", "n", false, false);

        final String label;
        final String code;
        final boolean rings;
        final boolean shield;

        Carry(String label, String code, boolean rings, boolean shield) {
            this.label = label;
            this.code = code;
            this.rings = rings;
            this.shield = shield;
        }
    }

    enum RestStopSupplies {
        RESTOCK("Restock"), SHARED_STOCK("Shared stock");

        final String label;

        RestStopSupplies(String label) {
            this.label = label;
        }
    }

    enum LifeLoss {
        RETRY_BOSS("Retry boss"), RESTART_RUN("Restart run");

        final String label;

        LifeLoss(String label) {
            this.label = label;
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
