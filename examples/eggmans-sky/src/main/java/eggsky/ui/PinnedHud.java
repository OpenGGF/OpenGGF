package eggsky.ui;

import com.openggf.mods.scene.SceneCanvas;
import eggsky.Game;
import eggsky.game.ShoppingList;
import java.util.Map;

/** Compact recipe checklist; indentation marks refining/crafting intermediates. */
public final class PinnedHud {
    private PinnedHud() { }
    public static void draw(Game g, SceneCanvas c) {
        var needs = ShoppingList.needs(g.player);
        int extra = g.player.pinned < 0 ? 1 : 0;
        String title = "* " + ShoppingList.title(g.player, g.messages());
        int lh = Math.max(9, g.font.lineHeight(title));
        int maxW = Math.max(194, g.font.width(title) + 12);
        for (var need : needs) {
            String label = (need.depth() > 0 ? "> " : "") + g.catalog.name(g.messages(), need.item())
                    + " " + need.owned() + "/" + need.required();
            lh = Math.max(lh, g.font.lineHeight(label));
            maxW = Math.max(maxW, g.font.width(label) + 14 + need.depth() * 6);
        }
        String shardLine = null;
        if (extra > 0) {
            var t = g.catalog.tech(-g.player.pinned - 1);
            int cost = g.player.level(t.id()) >= t.max() ? 0 : t.shards() * (g.player.level(t.id()) + 1);
            shardLine = g.t("pinned.shards", Map.of("have", g.player.shards, "cost", cost));
            lh = Math.max(lh, g.font.lineHeight(shardLine));
            maxW = Math.max(maxW, g.font.width(shardLine) + 14);
        }
        int panelW = Math.min(g.width - 8, maxW);
        int height = 10 + lh + (needs.size() + extra) * lh;
        int top = Math.max(82, g.height - 30 - height);
        Ui.panel(c, 4, top, panelW, height, 0xC0081028);
        g.font.draw(c, title, 9, top + 5, Ui.GOLD);
        int y = top + 7 + lh;
        for (var need : needs) {
            String label = g.catalog.name(g.messages(), need.item()) + " " + need.owned() + "/" + need.required();
            g.font.draw(c, (need.depth() > 0 ? "> " : "") + label, 9 + need.depth() * 6, y,
                    need.owned() >= need.required() ? Ui.CYAN : Ui.WHITE);
            y += lh;
        }
        if (shardLine != null) {
            g.font.draw(c, shardLine, 9, y, Ui.CYAN);
        }
    }
}
