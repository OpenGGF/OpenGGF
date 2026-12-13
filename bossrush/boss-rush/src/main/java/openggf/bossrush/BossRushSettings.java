package openggf.bossrush;

import java.util.List;
import java.util.Objects;

record BossRushSettings(int rings, int lives, LifeLoss lifeLoss, Character character,
                        RestStopSupplies restStopSupplies, Carry finalCarry) {
    static final String GAME_SET = "s2";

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
    }

    String fingerprint() {
        // The shorter eight-fight route has a different total and different approaches.
        String rules = String.join("-", "track1", GAME_SET, character.code, Integer.toString(rings), Integer.toString(lives),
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

        /** Keep a single stock player through every cartridge on the route. */
        static Character[] forRoute(List<BossRushEncounter> route) {
            if (route.stream().anyMatch(fight -> fight.gameId().equals("s1"))) return new Character[] {SONIC};
            if (route.stream().anyMatch(fight -> fight.gameId().equals("s2"))) return new Character[] {SONIC, TAILS};
            return values();
        }

        final String code;
        final String label;

        Character(String code, String label) {
            this.code = code;
            this.label = label;
        }
    }
}
