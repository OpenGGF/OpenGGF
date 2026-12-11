package openggf.bossrush;

import java.util.Locale;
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
        return String.join("-", GAME_SET, character.code, Integer.toString(rings), Integer.toString(lives),
                lifeLoss.name().toLowerCase(Locale.ROOT), restStopSupplies.name().toLowerCase(Locale.ROOT));
    }

    enum RestStopSupplies {
        RESTOCK("Restock", 3);

        final String label;
        final int rings;

        RestStopSupplies(String label, int rings) {
            this.label = label;
            this.rings = rings;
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
        SONIC("sonic", "Sonic"), TAILS("tails", "Tails");

        final String code;
        final String label;

        Character(String code, String label) {
            this.code = code;
            this.label = label;
        }
    }
}
