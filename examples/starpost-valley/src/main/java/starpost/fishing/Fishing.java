package starpost.fishing;

import starpost.core.Game;
import starpost.core.Item;
import starpost.core.Skills;

/**
 * Fishing's rules beyond the bar, engine-free: what a strike hooks, how big the bubble is, and
 * what landing each catch gives. Every catch that says it does something does it here.
 */
public final class Fishing {
    /** The flag Barnaby's two-heart lesson leaves: a bigger bubble. */
    public static final String LESSON = "barnaby_fishing_lesson";
    public static final String RED_CHOPPER = "red_chopper_shell";
    public static final String HAT = "barnabys_hat";
    public static final String RED_CHOPPER_CAUGHT = "red_chopper_caught";
    public static final int POND_DEPTH = 50;

    private Fishing() {
    }

    /** What landing a catch did. */
    public record Landed(String id, String message, boolean freed, boolean kept) {
    }

    /**
     * Fishing-contest points for a catch: 5 plus a fifth of its difficulty, 10 more for a badnik;
     * junk scores nothing.
     */
    public static int contestPoints(FishDef def) {
        return def == null ? 0 : 5 + def.difficulty() / 5 + (def.isBadnik() ? 10 : 0);
    }

    /** The section, added if a save predates fishing. */
    public static FishingSection section(Game game) {
        FishingSection section = game.section(FishingSection.class);
        if (section == null) {
            section = new FishingSection();
            game.sections.add(section);
        }
        return section;
    }

    public static int level(Game game) {
        Skills skills = game.section(Skills.class);
        return skills == null ? 0 : skills.level(Skills.FISHING);
    }

    /** The slack bubble's half height for this farmer. */
    public static float bubbleHalf(Game game) {
        return BubbleBar.bubbleHalf(level(game), game.flags.contains(LESSON));
    }

    /** Whether the farmer is holding the rod. */
    public static boolean holdingRod(Game game) {
        return "fishing_rod".equals(game.inventory.selectedId());
    }

    /**
     * Lands a catch: into the monitors (or lost for want of room), the collection, experience,
     * and the catch's own rule. A badnik pops: an animal goes free and its shell is kept.
     */
    public static Landed land(Game game, String id, boolean perfect) {
        return land(game, id, perfect, null);
    }

    public static Landed land(Game game, String id, boolean perfect, com.openggf.mods.ModMessages m) {
        FishingSection section = section(game);
        FishTable table = section.table();
        Item item = game.item(id);
        boolean kept = game.inventory.add(item, 1) == 0;
        // This catch never bites again once recorded. Keep both the shell and the hat obtainable.
        if (RED_CHOPPER.equals(id) && !game.flags.contains(RED_CHOPPER_CAUGHT)
                && (!kept || !game.inventory.fits(game.item(HAT), 1))) {
            if (kept) game.inventory.remove(id, 1);
            return new Landed(id, starpost.core.Msg.text(m, "shop.no_room", "NO ROOM."), false, false);
        }
        section.record(id);
        FishDef def = table.get(id);
        if (def == null) {
            game.xp(Skills.FISHING, 1);
            String msg = kept
                    ? starpost.core.Msg.text(m, "fish.land.junk", "A CAN OF ROBO COLA. SOMEBODY LITTERED.")
                    : starpost.core.Msg.text(m, "fish.land.junk_no_room", "NO ROOM FOR THE CAN.");
            return new Landed(id, msg, false, kept);
        }
        int xp = (def.isBadnik() ? 12 : 3) + def.difficulty() / 5;
        game.xp(Skills.FISHING, perfect ? xp * 3 / 2 : xp);
        String fishName = starpost.core.Msg.itemName(m, item);
        String bonusKey = null;
        switch (id) {
            case "bubble_bass" -> {
                game.waterCharges = Math.min(game.waterCapacity, game.waterCharges + 5);
                bonusKey = "fish.land.bonus_water";
            }
            case "ring_carp" -> {
                game.rings += 5;
                bonusKey = "fish.land.bonus_rings";
            }
            case "scrap_sucker" -> {
                game.inventory.add(game.item("scrap"), 1);
                bonusKey = "fish.land.bonus_scrap";
            }
            case "emerald_koi" -> {
                game.restore(30);
                bonusKey = "fish.land.bonus_momentum";
            }
            default -> {
            }
        }
        boolean freed = false;
        if (def.isBadnik()) {
            freed = game.free();
            if (id.equals(RED_CHOPPER) && game.flags.add(RED_CHOPPER_CAUGHT) && game.catalog.hasItem(HAT)) {
                game.inventory.add(game.item(HAT), 1);
                if (game.has("scrapper")) game.inventory.add(game.item("scrap"), 1);
                return new Landed(id, starpost.core.Msg.text(m, "fish.land.red_chopper_hat",
                        "THE RED CHOPPER! AND BARNABY'S HAT!"), freed, kept);
            }
            if (game.has("scrapper")) game.inventory.add(game.item("scrap"), 1);
            if (!kept) {
                return new Landed(id, starpost.core.Msg.text(m, "fish.land.no_room",
                        java.util.Map.of("item", fishName), "NO ROOM FOR THE " + def.name()), freed, false);
            }
            String key = freed ? (perfect ? "fish.land.badnik_free_perfect" : "fish.land.badnik_free")
                    : (perfect ? "fish.land.badnik_popped_perfect" : "fish.land.badnik_popped");
            String fallback = (perfect ? "PERFECT! " : "") + def.name() + (freed ? "! AN ANIMAL IS FREE!" : "! POPPED!");
            return new Landed(id, starpost.core.Msg.text(m, key, java.util.Map.of("item", fishName), fallback), freed, true);
        }
        if (!kept) {
            return new Landed(id, starpost.core.Msg.text(m, "fish.land.no_room",
                    java.util.Map.of("item", fishName), "NO ROOM FOR THE " + def.name()), false, false);
        }
        if (bonusKey != null) {
            String key = perfect ? bonusKey + "_perfect" : bonusKey;
            String extra = switch (id) {
                case "bubble_bass" -> " +5 WATER";
                case "ring_carp" -> " +5 RINGS";
                case "scrap_sucker" -> " +1 SCRAP";
                default -> " +30 MOMENTUM";
            };
            String fallback = (perfect ? "PERFECT! " : "") + def.name() + extra;
            return new Landed(id, starpost.core.Msg.text(m, key, java.util.Map.of("item", fishName), fallback), false, true);
        }
        String fallback = (perfect ? "PERFECT! " : "") + def.name();
        String msg = perfect
                ? starpost.core.Msg.text(m, "fish.land.perfect", java.util.Map.of("item", fishName), fallback)
                : fishName;
        return new Landed(id, msg, false, true);
    }
}
