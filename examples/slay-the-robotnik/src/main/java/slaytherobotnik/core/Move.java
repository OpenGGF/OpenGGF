package slaytherobotnik.core;

/**
 * One entry in an enemy's move set. {@code intent} is an {@link IntentKind} constant;
 * {@code baseDamage} and {@code hits} are only used by attack intents.
 */
public record Move(String id, String name, String intent, int baseDamage, int hits, Msg customMsg) {
    public Move(String id, String name, String intent, int baseDamage, int hits) {
        this(id, name, intent, baseDamage, hits, null);
    }

    public static Move attack(String id, String name, int damage) {
        return new Move(id, name, IntentKind.ATTACK, damage, 1, null);
    }

    public static Move multiAttack(String id, String name, int damage, int hits) {
        return new Move(id, name, IntentKind.ATTACK, damage, hits, null);
    }

    public static Move of(String id, String name, String intent) {
        return new Move(id, name, intent, 0, 0, null);
    }

    public static Move of(String id, String name, String intent, int damage, int hits) {
        return new Move(id, name, intent, damage, hits, null);
    }

    public Move withMsg(Msg msg) {
        return new Move(id, name, intent, baseDamage, hits, msg);
    }

    public Msg nameMsg(String enemyId) {
        return customMsg != null ? customMsg : Msg.of(TextKeys.moveName(enemyId, id));
    }
}
