package starpost.core;

import com.openggf.mods.ModMessages;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Shared localisation helpers for Starpost Valley. Accepts a nullable {@link ModMessages} so
 * engine-free rule classes and unit tests continue to work without a live scene host.
 */
public final class Msg {
    private Msg() {
    }

    public static String lang(ModMessages m) {
        return m == null ? "en" : m.languageTag();
    }

    public static String text(ModMessages m, String id, String fallback) {
        return m != null ? m.text(id) : fallback;
    }

    public static String text(ModMessages m, String id, Map<String, ?> args, String fallback) {
        return m != null ? m.text(id, args) : fallback;
    }

    public static String itemName(ModMessages m, Item item) {
        if (item == null) {
            return "";
        }
        return m != null ? m.text("item." + item.id() + ".name") : item.name();
    }

    public static String itemText(ModMessages m, Item item) {
        if (item == null) {
            return "";
        }
        return m != null ? m.text("item." + item.id() + ".text") : item.text();
    }

    public static String itemName(ModMessages m, Catalog catalog, String id) {
        if (catalog != null && catalog.hasItem(id)) {
            return itemName(m, catalog.item(id));
        }
        return id;
    }

    public static String season(ModMessages m, int season) {
        return text(m, "cal.season." + season, Calendar.seasonName(season));
    }

    public static String seasonShort(ModMessages m, int season) {
        return text(m, "cal.season.short." + season, Calendar.seasonName(season).substring(0, 3));
    }

    public static String weekday(ModMessages m, int weekday) {
        return text(m, "cal.weekday." + weekday, Calendar.weekdayName(weekday));
    }

    public static String weather(ModMessages m, int weather) {
        return text(m, "weather." + weather, Game.weatherName(weather));
    }

    public static String skill(ModMessages m, int skill) {
        return text(m, "skill." + skill, Skills.name(skill));
    }

    public static String skillShort(ModMessages m, int skill) {
        return text(m, "skill.short." + skill, Skills.name(skill).substring(0, Math.min(5, Skills.name(skill).length())));
    }

    public static String professionName(ModMessages m, String profession) {
        return text(m, "prof." + profession + ".name", profession.replace('_', ' ').toUpperCase(Locale.ROOT));
    }

    public static String professionDesc(ModMessages m, String profession) {
        if (Skills.inactive(profession)) return text(m, "prof.inactive", Skills.describe(profession));
        return text(m, "prof." + profession + ".desc", Skills.describe(profession));
    }

    public static String farmerName(ModMessages m, String farmer) {
        String key = switch (farmer) {
            case Farmers.TAILS -> "farmer.tails";
            case Farmers.KNUCKLES -> "farmer.knuckles";
            default -> "farmer.sonic";
        };
        String fallback = switch (farmer) {
            case Farmers.TAILS -> "TAILS";
            case Farmers.KNUCKLES -> "KNUCKLES";
            default -> "SONIC";
        };
        return text(m, key, fallback);
    }

    public static String sneakerName(ModMessages m, int tier) {
        return text(m, "sneaker." + tier, Sneakers.name(tier));
    }

    public static String chamberName(ModMessages m, Capsule.Chamber chamber) {
        return text(m, "capsule.chamber." + chamber.id() + ".name", chamber.name());
    }

    public static String chamberReward(ModMessages m, Capsule.Chamber chamber) {
        return text(m, "capsule.chamber." + chamber.id() + ".reward", chamber.rewardText());
    }

    public static String bundleName(ModMessages m, Capsule.Bundle bundle) {
        return text(m, "capsule.bundle." + bundle.id(), bundle.name());
    }

    public static String placeName(ModMessages m, String placeId, String fallback) {
        return text(m, "place." + placeId, fallback);
    }

    public static Map<String, Object> speechArgs(ModMessages m, Game game, String template, Map<String, ?> extra) {
        Map<String, Object> args = new LinkedHashMap<>();
        if (template != null) {
            if (template.contains("{FARMER}") || template.contains("{farmer}")) {
                args.put("farmer", farmerName(m, game.farmer));
            }
            if (template.contains("{FARM}") || template.contains("{farm}")) {
                args.put("farm", game.farmName);
            }
        }
        if (extra != null) {
            args.putAll(extra);
        }
        Object itemId = args.remove("item_id");
        if (itemId instanceof String id && game != null && game.catalog.hasItem(id)) {
            args.put("item", itemName(m, game.item(id)));
        }
        return args;
    }
}
