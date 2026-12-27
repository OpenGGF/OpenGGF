package starpost.scene;

import com.openggf.mods.scene.SceneCanvas;
import com.openggf.mods.scene.SceneDraw;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import starpost.core.Game;
import starpost.core.Item;
import starpost.core.Recipe;
import com.openggf.mods.ui.CompactFont;
import starpost.ui.Text;

/**
 * Tails's workshop: upgrades (the watering can's tank, more monitor slots, the Fire and Lightning
 * Shields, a fishing rod) and things to build from scrap, wood and marble. Rows whose ingredients
 * the game does not know yet (an uninstalled system) are left out.
 */
final class WorkshopMenu implements Screen {
    private static final int ROWS = 6;
    private static final int ROW_H = 24;

    /** One row: what it makes, its price, and what happens when it is bought. */
    private record Offer(String name, String icon, int rings, Map<String, Integer> inputs, Runnable effect, String text,
            java.util.function.BooleanSupplier deliver) {
        Offer(String name, String icon, int rings, Map<String, Integer> inputs, Runnable effect, String text) {
            this(name, icon, rings, inputs, effect, text, () -> true);
        }
    }

    private int cursor;
    private int top;

    @Override
    public boolean overlay() {
        return true;
    }

    private List<Offer> offers(Shell shell) {
        Game game = shell.game;
        var m = shell.messages();
        List<Offer> out = new ArrayList<>();
        int cap = game.waterCapacity;
        if (cap < 80) {
            int next = cap * 2;
            out.add(new Offer(shell.t("workshop.water_tank", Map.of("count", next)), "water_shield",
                    cap == 10 ? 500 : cap == 20 ? 2000 : 5000,
                    inputs("marble_chip", cap == 10 ? 10 : 0, "scrap", cap == 10 ? 0 : cap == 20 ? 25 : 50),
                    () -> {
                        game.waterCapacity = next;
                        game.waterCharges = next;
                    }, shell.t("workshop.water_tank.desc", Map.of("count", next))));
        }
        if (game.inventory.size() < 36) {
            int slots = game.inventory.size() + 12;
            out.add(new Offer(shell.t("workshop.monitor_slots", Map.of("count", slots)), "item_monitor",
                    slots == 24 ? 2000 : 10000, Map.of(),
                    () -> game.inventory.resize(slots), shell.t("workshop.monitor_slots.desc", Map.of("count", slots))));
        }
        int open = game.farm.open();
        if (open < starpost.core.Farm.COLUMNS) {
            int next = Math.min(starpost.core.Farm.COLUMNS, open + 12);
            int price = open < 36 ? 1500 : open < 48 ? 4000 : 9000;
            out.add(new Offer(shell.t("workshop.clear_land"), "palm_wood", price,
                    inputs("palm_wood", open < 36 ? 20 : 50, "scrap", 0),
                    () -> game.farm.open(next),
                    shell.t("workshop.clear_land.desc", Map.of("from", open, "to", next))));
        }
        for (String geode : new String[] {"marble_geode", "tide_geode", "scrap_geode"}) {
            if (shell.catalog.hasItem(geode) && game.inventory.total(geode) > 0) {
                out.add(new Offer(shell.t("workshop.crack", Map.of("item", starpost.core.Msg.itemName(m, game.item(geode)))),
                        geode, 25, inputs(geode, 1, "scrap", 0),
                        () -> {}, shell.t("workshop.crack.desc"), () -> crack(shell, geode)));
            }
        }
        tool(out, shell, "fire_shield", 300, inputs("scrap", 5, "marble_chip", 0));
        tool(out, shell, "lightning_shield", 2500, inputs("scrap", 20, "marble_chip", 20));
        tool(out, shell, "fishing_rod", 400, inputs("scrap", 3, "palm_wood", 10));
        for (WorkshopOffer offer : Systems.workshopOffers(shell)) {
            out.add(new Offer(offer.name(), offer.icon(), offer.rings(), offer.inputs(), offer.effect(), offer.text()));
        }
        for (Recipe recipe : shell.catalog.recipes()) {
            if (recipe.unlock() != null && !game.flags.contains(recipe.unlock())) {
                continue;                       // offered once its story flag is set
            }
            Item product = game.item(recipe.product());
            String name = recipe.count() > 1
                    ? shell.t("workshop.recipe_count", Map.of("item", starpost.core.Msg.itemName(m, product), "count", recipe.count()))
                    : starpost.core.Msg.itemName(m, product);
            out.add(new Offer(name, product.id(), recipe.rings(), recipe.inputs(),
                    () -> {}, starpost.core.Msg.itemText(m, product),
                    () -> game.inventory.add(product, recipe.count()) == 0));
        }
        out.removeIf(o -> !o.inputs().keySet().stream().allMatch(shell.catalog::hasItem));
        return out;
    }

    /** What a geode holds: mostly ore, sometimes its band's gem, rarely an Emerald Shard. */
    private static boolean crack(Shell shell, String geode) {
        Game game = shell.game;
        int roll = game.rng.nextInt(100);
        String gem = switch (geode) {
            case "tide_geode" -> "tide_sapphire";
            case "scrap_geode" -> "spark_topaz";
            default -> "lava_ruby";
        };
        String find = roll < 5 ? "emerald_shard" : roll < 40 ? gem : "marble_ore";
        int count = find.equals("marble_ore") ? 3 : 1;
        if (shell.catalog.hasItem(find) && game.inventory.add(game.item(find), count) == 0) {
            shell.toast(shell.t("workshop.geode_inside", Map.of(
                    "count", count, "item", starpost.core.Msg.itemName(shell.messages(), game.item(find)))));
            return true;
        }
        return false;
    }

    private static void tool(List<Offer> out, Shell shell, String id, int rings, Map<String, Integer> inputs) {
        Game game = shell.game;
        if (game.inventory.total(id) == 0 && !game.flags.contains("built_" + id)) {
            Item item = game.item(id);
            out.add(new Offer(starpost.core.Msg.itemName(shell.messages(), item), id, rings, inputs,
                    () -> game.flags.add("built_" + id), starpost.core.Msg.itemText(shell.messages(), item),
                    () -> game.inventory.add(item, 1) == 0));
        }
    }

    private static Map<String, Integer> inputs(String a, int na, String b, int nb) {
        Map<String, Integer> m = new LinkedHashMap<>();
        if (na > 0) {
            m.put(a, na);
        }
        if (nb > 0) {
            m.put(b, nb);
        }
        return m;
    }

    private static boolean affordable(Game game, Offer offer) {
        if (game.rings < offer.rings()) {
            return false;
        }
        for (Map.Entry<String, Integer> e : offer.inputs().entrySet()) {
            if (game.inventory.total(e.getKey()) < e.getValue()) {
                return false;
            }
        }
        return true;
    }

    @Override
    public void update(Shell shell) {
        if (shell.in.back || shell.in.menu && !shell.in.confirm) {
            shell.pop();
            return;
        }
        List<Offer> offers = offers(shell);
        if (offers.isEmpty()) {
            return;
        }
        if (shell.in.downPressed) {
            cursor = (cursor + 1) % offers.size();
            shell.sfx(Sfx.SWITCH);
        } else if (shell.in.upPressed) {
            cursor = (cursor + offers.size() - 1) % offers.size();
            shell.sfx(Sfx.SWITCH);
        }
        cursor = Math.min(cursor, offers.size() - 1);
        top = Math.max(0, Math.min(top, cursor));
        if (cursor >= top + ROWS) {
            top = cursor - ROWS + 1;
        }
        if (shell.in.confirm) {
            Offer offer = offers.get(cursor);
            Game game = shell.game;
            if (!affordable(game, offer)) {
                shell.toast(shell.t("workshop.not_enough"));
                shell.sfx(Sfx.ERROR);
                return;
            }
            // Spending ingredients may free slots. Undo the exact stacks and geode roll on refusal.
            var inv = game.inventory;
            String[] ids = new String[inv.size()];
            int[] counts = new int[inv.size()];
            for (int i = 0; i < ids.length; i++) {
                ids[i] = inv.id(i);
                counts[i] = inv.count(i);
            }
            long seed = game.rng.snapshot();
            for (Map.Entry<String, Integer> e : offer.inputs().entrySet()) {
                game.inventory.remove(e.getKey(), e.getValue());
            }
            if (!offer.deliver().getAsBoolean()) {
                for (int i = 0; i < ids.length; i++) inv.set(i, ids[i], counts[i]);
                game.rng.restore(seed);
                shell.toast(shell.t("shop.no_room"));
                shell.sfx(Sfx.ERROR);
                return;
            }
            game.rings -= offer.rings();
            offer.effect().run();
            shell.sfx(Sfx.REGISTER);
            shell.toast(shell.t("workshop.built", Map.of("name", offer.name())));
        }
    }

    @Override
    public void draw(Shell shell, SceneCanvas canvas) {
        Game game = shell.game;
        var m = shell.messages();
        List<Offer> offers = offers(shell);
        int w = 352, h = 34 + ROWS * ROW_H + 24, x = (canvas.width() - w) / 2, y = 14;
        Text.panel(canvas, x, y, w, h);
        Text.heading(canvas, shell.t("workshop.title"), shell.t("ui.rings_count", Map.of("count", game.rings)),
                x + 10, y + 8, w - 20, Text.YELLOW, Text.WHITE);
        int visibleEnd = Math.min(offers.size(), top + ROWS);
        List<String> costs = new ArrayList<>();
        // The engine's lettering is wider than the compact font: the price in rings then stands beside the name.
        boolean english = shell.langTag().startsWith("en");
        for (int i = top; i < visibleEnd; i++) {
            Offer offer = offers.get(i);
            StringBuilder cost = new StringBuilder(offer.rings() > 0 && english ? price(shell, offer) : "");
            for (Map.Entry<String, Integer> e : offer.inputs().entrySet()) {
                boolean have = game.inventory.total(e.getKey()) >= e.getValue();
                String part = shell.t(have ? "workshop.cost_item" : "workshop.cost_item_missing",
                        Map.of("count", e.getValue(), "item", starpost.core.Msg.itemName(m, game.item(e.getKey()))));
                cost.append(cost.isEmpty() ? "" : "  ").append(part);
            }
            costs.add(cost.toString());
        }
        boolean costsAscii = english && Text.allAscii(costs);
        for (int i = top; i < visibleEnd; i++) {
            Offer offer = offers.get(i);
            int ry = y + 26 + (i - top) * ROW_H;
            if (i == cursor) {
                canvas.fill(x + 6, ry - 2, w - 12, ROW_H - 1, 0x60B66D24);
            }
            shell.art.icons.draw(canvas, game.item(offer.icon()), x + 10, ry + 2, SceneDraw.plain());
            boolean can = affordable(game, offer);
            String price = english || offer.rings() <= 0 ? "" : Text.hosted(price(shell, offer));
            int priceWidth = price.isEmpty() ? 0 : canvas.textWidth(price) + 8;
            int nameY = Text.tall(canvas, offer.name()) ? ry - 1 : ry + 1;
            Text.shadow(canvas, Text.fit(canvas, Text.lettered(offer.name(), shell.langTag()), w - 44 - priceWidth), x + 32, nameY,
                    can ? (i == cursor ? Text.YELLOW : Text.WHITE) : Text.GREY);
            String costLine = costs.get(i - top);
            if (costsAscii) {
                CompactFont.shadowed(canvas, CompactFont.fit(costLine, w - 44, 1), x + 32, ry + 13, 1,
                        can ? 0xFF92DBFF : 0xFFFF6D6D, 0xFF000000);
            } else {
                int costColour = can ? Text.BLUE : Text.RED;
                Text.right(canvas, price, x + w - 12, nameY, costColour);
                Text.shadow(canvas, Text.fit(canvas, Text.hosted(costLine), w - 44), x + 32, ry + 12, costColour);
            }
        }
        if (!offers.isEmpty()) {
            Text.notes(canvas, offers.get(Math.min(cursor, offers.size() - 1)).text(), x + 10, y + h - 16, w - 20, Text.GREY,
                    shell.langTag());
        }
    }

    private static String price(Shell shell, Offer offer) {
        return shell.t("ui.rings_count", Map.of("count", offer.rings()));
    }

}
