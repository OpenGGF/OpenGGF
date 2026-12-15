package openggf.bossrush;

import java.util.List;
import java.util.Objects;

record BossRushSettings(int rings, int lives, LifeLoss lifeLoss, Character character,
                        RestStopSupplies restStopSupplies, Carry finalCarry, BossRushGames games) {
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
    }

    BossRushSettings withGames(BossRushGames choice) {
        var runners = choice.characters();
        var runner = runners.contains(character) ? character : runners.getFirst();
        return new BossRushSettings(rings, lives, lifeLoss, runner, restStopSupplies, finalCarry, choice);
    }

    List<BossRushEncounter> route() {
        return games.route(character);
    }

    String fingerprint() {
        // Keep totals and splits separate for each cartridge set and runner.
        // The original s2 key still owns the eleven-fight records.
        String rules = String.join("-", "track1", games.code, character.code, Integer.toString(rings), Integer.toString(lives),
                lifeLoss == LifeLoss.RETRY_BOSS ? "retry" : "restart",
                restStopSupplies == RestStopSupplies.RESTOCK ? "restock" : "shared");
        // Leave room for the encounter ID within scene storage's 64-character names.
        return finalCarry == Carry.ALL ? rules : rules + "-c" + finalCarry.code;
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
