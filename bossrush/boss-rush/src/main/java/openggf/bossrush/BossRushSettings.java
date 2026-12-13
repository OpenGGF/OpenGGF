package openggf.bossrush;

import java.util.List;
import java.util.Objects;

record BossRushSettings(int rings, int lives, LifeLoss lifeLoss, Character character,
                        RestStopSupplies restStopSupplies) {
    static final String GAME_SET = "s2";

    BossRushSettings(int rings, int lives, LifeLoss lifeLoss, Character character) {
        this(rings, lives, lifeLoss, character, RestStopSupplies.RESTOCK);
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
    }

    String fingerprint() {
        // The shorter eight-fight route has a different total and different approaches.
        return String.join("-", "track1", GAME_SET, character.code, Integer.toString(rings), Integer.toString(lives),
                lifeLoss == LifeLoss.RETRY_BOSS ? "retry" : "restart",
                restStopSupplies == RestStopSupplies.RESTOCK ? "restock" : "shared");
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
