package threeislands.core;

import com.openggf.mods.ModMessages;

/**
 * One thing that happened during a turn, in order, for the view to animate: a translatable
 * message, optional semantic action/status tags (so the view never parses display text), and
 * optionally an actor moving at a target with a number popping up.
 */
public record BattleEvent(int type, Combatant source, Combatant target, int amount, String text,
        Element element, boolean critical, TextRef message, String actionKey, int statusTag) {
    public static final int MESSAGE = 0;
    public static final int HIT = 1;
    public static final int HEAL = 2;
    public static final int BLOCK = 3;
    public static final int KO = 4;
    public static final int REVIVE = 5;
    public static final int BUFF = 6;
    public static final int CHARGE = 7;
    public static final int SUPER = 8;
    public static final int EP = 9;
    public static final int LUNGE = 10;
    public static final int FLEE = 11;
    /** {@code target} is a newly summoned foe joining the battle. */
    public static final int SUMMON = 12;
    /** {@code target} gained or suffered a status; {@code element} names it. */
    public static final int STATUS = 13;

    public static final int STATUS_NONE = 0;
    public static final int STATUS_BURN = 1;
    public static final int STATUS_SOAKED = 2;
    public static final int STATUS_STUN = 3;

    public BattleEvent(int type, Combatant source, Combatant target, int amount, TextRef message,
            Element element, boolean critical) {
        this(type, source, target, amount, message == null ? "" : message.fallback(), element, critical, message, "", STATUS_NONE);
    }

    public BattleEvent(int type, Combatant source, Combatant target, int amount, TextRef message,
            Element element, boolean critical, String actionKey, int statusTag) {
        this(type, source, target, amount, message == null ? "" : message.fallback(), element, critical, message,
                actionKey == null ? "" : actionKey, statusTag);
    }

    public static BattleEvent message(TextRef ref) {
        return new BattleEvent(MESSAGE, null, null, 0, ref, Element.NONE, false);
    }

    public String resolve(ModMessages messages) {
        return message != null ? message.format(messages) : text;
    }

    public String actionLabel(ModMessages messages) {
        if (actionKey == null || actionKey.isEmpty()) return "";
        return messages == null ? actionKey : messages.text(actionKey);
    }
}
