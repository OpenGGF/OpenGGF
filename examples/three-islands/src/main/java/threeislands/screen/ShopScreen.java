package threeislands.screen;

import com.openggf.mods.scene.SceneCanvas;
import com.openggf.mods.scene.SceneDraw;
import com.openggf.mods.scene.SceneSpriteSet;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import threeislands.Game;
import threeislands.audio.Audio;
import threeislands.core.Gear;
import threeislands.core.Item;
import threeislands.core.Progress;
import threeislands.core.TextRef;
import threeislands.view.Ui;

/**
 * Trading with a physical traveller; closing the shop returns to the same field position.
 */
public final class ShopScreen implements Screen {
    private final Screen field;
    private int shopSelected;
    private int gearSelected;
    private boolean gearTab;
    private TextRef message;
    private int messageTicks;
    private long ticks;

    public ShopScreen(Game game, Screen field) {
        this.field = field;
    }

    @Override
    public String name() {
        return "SHOP";
    }

    @Override
    public void update(Game game) {
        ticks++;
        if (messageTicks > 0) messageTicks--;
        updateShop(game);
    }

    static List<Gear> stock(Game game) {
        List<Gear> out = new ArrayList<>();
        for (Gear gear : Gear.values()) if (gear.shop >= 0 && gear.shop <= game.progress.island().ordinal()) out.add(gear);
        return out;
    }

    private void updateShop(Game game) {
        if (game.controls.left() || game.controls.right()) {
            gearTab = !gearTab;
            game.audio.sfx(Audio.SFX_CURSOR);
        }
        if (game.controls.back()) {
            game.swap(field);
            return;
        }
        if (gearTab) {
            updateGear(game);
            return;
        }
        Item[] items = Item.values();
        if (game.controls.up()) {
            shopSelected = (shopSelected + items.length - 1) % items.length;
            game.audio.sfx(Audio.SFX_CURSOR);
        }
        if (game.controls.down()) {
            shopSelected = (shopSelected + 1) % items.length;
            game.audio.sfx(Audio.SFX_CURSOR);
        }
        if (game.controls.accept()) {
            Item item = items[shopSelected];
            Progress progress = game.progress;
            if (progress.count(item) >= Progress.MAX_ITEMS) {
                game.audio.sfx(Audio.SFX_ERROR);
                message = TextRef.of("shop.msg.full", "You can't carry any more.");
            } else if (!progress.spendRings(item.price)) {
                game.audio.sfx(Audio.SFX_ERROR);
                message = TextRef.of("shop.msg.no_rings", "Not enough rings!");
            } else {
                progress.addItem(item, 1);
                game.audio.sfx(Audio.SFX_RING);
                message = TextRef.of("shop.msg.bought_item", Map.of("item", item.label(game.messages)),
                        "Bought a " + item.label + ".");
            }
            messageTicks = 90;
        }
    }

    private void updateGear(Game game) {
        List<Gear> stock = stock(game);
        if (game.controls.up()) gearSelected = (gearSelected + stock.size() - 1) % stock.size();
        if (game.controls.down()) gearSelected = (gearSelected + 1) % stock.size();
        if (!game.controls.accept()) return;
        Gear gear = stock.get(gearSelected);
        Progress progress = game.progress;
        if (progress.owns(gear)) {
            game.audio.sfx(Audio.SFX_ERROR);
            message = TextRef.of("shop.msg.already_owned", "You already have one. Equip it from the menu.");
        } else if (!progress.spendRings(gear.price)) {
            game.audio.sfx(Audio.SFX_ERROR);
            message = TextRef.of("shop.msg.no_rings", "Not enough rings!");
        } else {
            progress.addGear(gear);
            game.audio.sfx(Audio.SFX_RING);
            message = TextRef.of("shop.msg.bought_gear", Map.of("gear", gear.label(game.messages)),
                    "Bought the " + gear.label + ". Equip it from the menu.");
        }
        messageTicks = 120;
    }

    @Override
    public void draw(Game game, SceneCanvas c) {
        field.draw(game, c);
        int w = c.width();
        int h = c.height();
        c.fill(0, 0, w, h, 0x70000010);
        String title = game.messages.text("shop.title");
        String rings = game.messages.text("menu.stat.rings", Map.of("count", game.progress.rings()));
        String sup = game.messages.text("shop.tab.supplies");
        String acc = game.messages.text("shop.tab.accessories");
        int headerH = Math.max(26, Math.max(game.font.lineHeight(c, title), game.font.lineHeight(c, sup)) + 12);
        game.ui.window(c, 10, 8, w - 20, headerH);
        int hy = 8 + (headerH - game.font.lineHeight(c, title)) / 2;
        game.font.shadowed(c, title, 18, hy, Ui.GOLD);
        game.font.draw(c, rings, w - 20 - game.font.width(c, rings), hy, Ui.GOLD);
        int tabX = 18 + game.font.width(c, title) + 12;
        int second = tabX + game.font.width(c, sup) + 8;
        int rightEdge = w - 20 - game.font.width(c, rings) - 8;
        if (second + game.font.width(c, acc) <= rightEdge) {
            game.font.draw(c, sup, tabX, hy, gearTab ? Ui.DIM : Ui.TEXT);
            game.font.draw(c, acc, second, hy, gearTab ? Ui.TEXT : Ui.DIM);
            int underline = gearTab ? second : tabX;
            c.fill(underline, 8 + headerH - 4, game.font.width(c, gearTab ? acc : sup), 1, Ui.GOLD);
        } else {
            // Long locale labels: put tabs cleanly above the list.
            game.font.draw(c, sup, 18, 8 + headerH + 2, gearTab ? Ui.DIM : Ui.TEXT);
            int s2 = 18 + game.font.width(c, sup) + 12;
            game.font.draw(c, acc, s2, 8 + headerH + 2, gearTab ? Ui.TEXT : Ui.DIM);
            c.fill(gearTab ? s2 : 18, 8 + headerH + 2 + game.font.lineHeight(c, sup) - 1,
                    game.font.width(c, gearTab ? acc : sup), 1, Ui.GOLD);
        }
        int listTop = Math.max(42, 8 + headerH + (second + game.font.width(c, acc) <= rightEdge ? 6 : game.font.lineHeight(c, sup) + 6));
        if (gearTab) drawGear(game, c, w, h, listTop);
        else drawShop(game, c, w, h, listTop);
        if (messageTicks > 0 && message != null) {
            String msg = message.format(game.messages);
            int mh = Math.max(22, game.ui.paragraphHeight(c, msg, w - 36, 2, game.lang()) + 10);
            game.ui.window(c, 10, h - mh - 6, w - 20, mh);
            game.ui.paragraph(c, msg, 18, h - mh - 1, w - 36, Ui.TEXT, 2, game.lang());
        }
    }

    private void drawShop(Game game, SceneCanvas c, int w, int h, int listTop) {
        Item[] items = Item.values();
        List<String> labels = new ArrayList<>();
        List<String> prices = new ArrayList<>();
        List<Boolean> enabled = new ArrayList<>();
        for (Item item : items) {
            labels.add(item.label(game.messages) + "  x" + game.progress.count(item));
            prices.add(item.price + "~");
            enabled.add(game.progress.rings() >= item.price);
        }
        int pitch = game.ui.rowPitch(c, labels);
        int footerH = 42;
        int maxRows = Math.max(3, (h - listTop - footerH - 22) / pitch);
        int rows = Math.min(items.length, maxRows);
        int listW = 220;
        for (int i = 0; i < labels.size(); i++) {
            listW = Math.max(listW, game.font.width(c, labels.get(i)) + game.font.width(c, prices.get(i)) + 28);
        }
        listW = Math.min(w - 20, listW);
        int boxH = rows * pitch + 12;
        game.ui.window(c, 10, listTop, listW, boxH);
        game.ui.list(c, 16, listTop + 6, listW - 14, rows, labels, enabled, shopSelected, prices, ticks);
        Item item = items[shopSelected];
        String footer = game.messages.text("shop.item_footer", Map.of("desc", item.description(game.messages)));
        int fh = Math.max(34, game.ui.paragraphHeight(c, footer, w - 76, 3, game.lang()) + 12);
        int y = Math.min(listTop + boxH + 6, h - fh - 6);
        game.ui.window(c, 10, y, w - 20, fh);
        monitor(game, c, item, 30, y + Math.min(26, fh - 8));
        game.ui.paragraph(c, footer, 50, y + 6, w - 76, Ui.TEXT, 3, game.lang());
    }

    private void drawGear(Game game, SceneCanvas c, int w, int h, int listTop) {
        List<Gear> stock = stock(game);
        List<String> labels = new ArrayList<>();
        List<String> prices = new ArrayList<>();
        List<Boolean> enabled = new ArrayList<>();
        String ownedLabel = game.messages.text("shop.owned");
        for (Gear gear : stock) {
            boolean owned = game.progress.owns(gear);
            labels.add(gear.label(game.messages));
            prices.add(owned ? ownedLabel : gear.price + "~");
            enabled.add(!owned && game.progress.rings() >= gear.price);
        }
        int pitch = game.ui.rowPitch(c, labels);
        int footerH = 42;
        int maxRows = Math.max(3, (h - listTop - footerH - 22) / pitch);
        int rows = Math.min(stock.size(), maxRows);
        int listW = 220;
        for (int i = 0; i < labels.size(); i++) {
            listW = Math.max(listW, game.font.width(c, labels.get(i)) + game.font.width(c, prices.get(i)) + 28);
        }
        listW = Math.min(w - 20, listW);
        int boxH = rows * pitch + 12;
        game.ui.window(c, 10, listTop, listW, boxH);
        game.ui.list(c, 16, listTop + 6, listW - 14, rows, labels, enabled, gearSelected, prices, ticks);
        Gear gear = stock.get(Math.min(gearSelected, stock.size() - 1));
        String footer = game.messages.text("shop.gear_footer", Map.of("desc", gear.description(game.messages)));
        int fh = Math.max(34, game.ui.paragraphHeight(c, footer, w - 36, 3, game.lang()) + 12);
        int y = Math.min(listTop + boxH + 6, h - fh - 6);
        game.ui.window(c, 10, y, w - 20, fh);
        game.ui.paragraph(c, footer, 18, y + 6, w - 36, Ui.TEXT, 3, game.lang());
    }

    static void monitor(Game game, SceneCanvas c, Item item, int x, int feet) {
        if (item.icon < 0) {
            SceneSpriteSet sphere = game.art.sprites("s3k:sphere");
            if (sphere != null) c.draw(sphere.frame(0), x, feet - 10, SceneDraw.plain());
            return;
        }
        SceneSpriteSet set = game.art.sprites("s3k:monitor");
        if (set != null) c.draw(set.frame(item.icon), x, feet - 15, SceneDraw.plain());
    }
}
