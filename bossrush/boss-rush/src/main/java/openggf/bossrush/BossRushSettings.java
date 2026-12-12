package openggf.bossrush;

import java.util.Objects;

record BossRushSettings(int rings, int lives, LifeLoss lifeLoss, Character character) {
    static BossRushSettings defaults() {
        return new BossRushSettings(3, 3, LifeLoss.RETRY_BOSS, Character.SONIC);
    }

    BossRushSettings {
        if (rings < 0 || rings > 50 || lives < 0 || lives > 99) {
            throw new IllegalArgumentException("Boss Rush rings or lives out of range");
        }
        Objects.requireNonNull(lifeLoss, "lifeLoss");
        Objects.requireNonNull(character, "character");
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
