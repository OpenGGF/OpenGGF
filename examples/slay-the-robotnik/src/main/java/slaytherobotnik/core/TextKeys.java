package slaytherobotnik.core;

/**
 * Pure message-ID builders for every catalog entity in Slay the Robotnik.
 * ARB message IDs allow {@code [A-Za-z0-9_.-]}, so internal colons ({@code sonic:spin_attack})
 * become dots ({@code card.sonic.spin_attack.name}).
 */
public final class TextKeys {
    private TextKeys() {
    }

    public static String slug(String id) {
        return id.replace(':', '.');
    }

    public static String cardName(String cardId) {
        return "card." + slug(cardId) + ".name";
    }

    public static String cardText(String cardId, boolean upgradedVariant) {
        return "card." + slug(cardId) + (upgradedVariant ? ".text_up" : ".text");
    }

    public static String relicName(String relicId) {
        return "relic." + slug(relicId) + ".name";
    }

    public static String relicDesc(String relicId) {
        return "relic." + slug(relicId) + ".desc";
    }

    public static String relicFlavor(String relicId) {
        return "relic." + slug(relicId) + ".flavor";
    }

    public static String potionName(String potionId) {
        return "potion." + slug(potionId) + ".name";
    }

    public static String potionDesc(String potionId) {
        return "potion." + slug(potionId) + ".desc";
    }

    public static String heroStat(String heroId) {
        return "hero." + slug(heroId) + ".stat";
    }

    public static String heroBlurb(String heroId) {
        return "hero." + slug(heroId) + ".blurb";
    }

    public static String actName(int act) {
        return "act." + act + ".name";
    }

    public static String actZone(int act) {
        return "act." + act + ".zone";
    }

    public static String actDesc(int act) {
        return "act." + act + ".desc";
    }

    public static String encounterName(String encounterId) {
        return "encounter." + slug(encounterId) + ".name";
    }

    public static String enemyName(String enemyId) {
        return "enemy." + slug(enemyId) + ".name";
    }

    public static String moveName(String enemyId, String moveId) {
        return "move." + slug(enemyId) + "." + moveId;
    }

    public static String powerName(String powerId) {
        return "power." + slug(powerId) + ".name";
    }

    public static String powerDesc(String powerId) {
        return "power." + slug(powerId) + ".desc";
    }

    public static String keywordName(String keyword) {
        return "keyword." + slug(keyword) + ".name";
    }

    public static String keywordTip(String keyword) {
        return "keyword." + slug(keyword) + ".tip";
    }

    public static String eventTitle(String eventId) {
        return "event." + slug(eventId) + ".title";
    }

    public static String cardType(CardType type) {
        return "card_type." + type.toString();
    }

    public static String cardRarity(String rarity) {
        return "card_rarity." + rarity;
    }

    public static String relicTier(String tier) {
        return "relic_tier." + tier;
    }

    public static String roomType(String room) {
        return "room_type." + room;
    }

    public static String roomHint(String room) {
        return "room_type." + room + ".hint";
    }

    public static String treasureSize(String size) {
        return "treasure.size." + size;
    }
}
