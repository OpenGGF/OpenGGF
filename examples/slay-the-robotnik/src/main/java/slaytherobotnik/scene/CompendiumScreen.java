package slaytherobotnik.scene;

import com.openggf.mods.scene.SceneCanvas;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import slaytherobotnik.core.Card;
import slaytherobotnik.core.CardColor;
import slaytherobotnik.core.CardDef;
import slaytherobotnik.core.CardRarity;
import slaytherobotnik.core.Catalog;
import slaytherobotnik.core.PotionDef;
import slaytherobotnik.core.Relic;
import slaytherobotnik.core.RelicTier;
import slaytherobotnik.core.TextKeys;
import slaytherobotnik.ui.Colors;
import slaytherobotnik.ui.Gfx;
import slaytherobotnik.ui.Hotspots;
import slaytherobotnik.ui.SmallFont;

/**
 * Every card, relic and item monitor in the game, browsable from the title screen (Slay the
 * Spire's Compendium). Cards can be shown upgraded.
 */
final class CompendiumScreen implements Screen {
    private final String[] TAB_KEYS = {
            "compendium.tab.sonic", "compendium.tab.tails", "compendium.tab.knuckles",
            "compendium.tab.colorless", "compendium.tab.relics", "compendium.tab.monitors"
    };
    private final String[] CARD_COLORS = {CardColor.BLUE, CardColor.ORANGE, CardColor.RED, CardColor.COLORLESS};
    private final String[] RARITY_ORDER = {CardRarity.BASIC, CardRarity.COMMON, CardRarity.UNCOMMON,
            CardRarity.RARE, CardRarity.SPECIAL, CardRarity.CURSE};
    private final String[] TIER_ORDER = {RelicTier.STARTER, RelicTier.COMMON, RelicTier.UNCOMMON,
            RelicTier.RARE, RelicTier.BOSS, RelicTier.SHOP, RelicTier.EVENT};
    private static final int ICON_COLUMNS = 10;
    private static final int ICON_CELL = 26;
    private static final int GRID_TOP = 46;

    private final Hotspots spots = new Hotspots();
    private CardRenderer renderer;
    private int tab;
    private boolean upgraded;
    private CardGrid grid;
    private List<Card> cards = List.of();
    private List<Relic> relics = List.of();
    private List<PotionDef> potions = List.of();
    private int iconScroll;

    /** Opens on a tab (0-5), for screenshots and debugging. */
    CompendiumScreen(int tab) {
        this.tab = tab;
    }

    CompendiumScreen() {
        this(0);
    }

    @Override
    public void enter(Shell shell) {
        renderer = new CardRenderer(shell);
        Catalog catalog = shell.catalog;
        List<Relic> allRelics = new ArrayList<>();
        for (Catalog.RelicEntry entry : catalog.allRelics()) {
            allRelics.add(catalog.newRelic(entry.id()));
        }
        allRelics.sort(Comparator.comparingInt((Relic r) -> indexOf(TIER_ORDER, r.tier())).thenComparing(Relic::name));
        relics = allRelics;
        List<PotionDef> allPotions = new ArrayList<>(catalog.allPotions());
        allPotions.sort(Comparator.comparingInt((PotionDef p) -> indexOf(RARITY_ORDER, p.rarity()))
                .thenComparing(PotionDef::name));
        potions = allPotions;
        selectTab(shell, tab);
    }

    private void selectTab(Shell shell, int index) {
        tab = index;
        iconScroll = 0;
        if (tab < CARD_COLORS.length) {
            List<CardDef> defs = new ArrayList<>();
            for (CardDef def : shell.catalog.allCards()) {
                boolean colorless = tab == 3 && (def.color().equals(CardColor.CURSE));
                if (def.color().equals(CARD_COLORS[tab]) || colorless) {
                    defs.add(def);
                }
            }
            defs.sort(Comparator.comparingInt((CardDef d) -> indexOf(RARITY_ORDER, d.rarity()))
                    .thenComparing(CardDef::type).thenComparing(CardDef::name));
            List<Card> list = new ArrayList<>();
            for (CardDef def : defs) {
                Card card = new Card(def);
                if (upgraded && card.canUpgrade()) {
                    card.upgrade();
                }
                list.add(card);
            }
            cards = list;
            grid = new CardGrid(cards, GRID_TOP, 2, 5);
        }
    }

    private int indexOf(String[] order, String value) {
        for (int i = 0; i < order.length; i++) {
            if (order[i].equals(value)) {
                return i;
            }
        }
        return order.length;
    }

    private int iconCount() {
        return tab == 4 ? relics.size() : tab == 5 ? potions.size() : 0;
    }

    private void layout(Shell shell, SceneCanvas c) {
        spots.clear();
        int avail = shell.width() - 24;
        int[] widths = new int[TAB_KEYS.length];
        int total = 0;
        boolean hostTab = false;
        for (int i = 0; i < TAB_KEYS.length; i++) {
            String label = shell.tr(TAB_KEYS[i]);
            if (!shell.font.ownFont(label)) {
                hostTab = true;
            }
            widths[i] = shell.font.width(c, label) + 10;
            total += widths[i] + 3;
        }
        if (total - 3 > avail) {
            // The longest names give way first; the short ones keep their full width.
            int widest = avail;
            while (widest > 0 && capped(widths, widest) + (TAB_KEYS.length - 1) * 2 > avail) {
                widest--;
            }
            for (int i = 0; i < widths.length; i++) {
                widths[i] = Math.min(widths[i], widest);
            }
        }
        int x = 12;
        int tabH = hostTab ? 16 : 13;
        int tabY = hostTab ? 26 : 26;
        int gap = total - 3 > avail ? 2 : 3;
        for (int i = 0; i < TAB_KEYS.length; i++) {
            spots.add("tab" + i, x, tabY, widths[i], tabH);
            x += widths[i] + gap;
        }
        if (tab < CARD_COLORS.length) {
            grid.layout(spots, shell);
            spots.add("upgrades", 12, shell.height() - 21,
                    Math.max(134, shell.font.width(c, upgradesLabel(shell)) + 10), 16);
        } else {
            int rows = 5;
            for (int i = 0; i < iconCount(); i++) {
                int row = i / ICON_COLUMNS - iconScroll;
                if (row >= 0 && row < rows) {
                    spots.add("icon" + i, 12 + (i % ICON_COLUMNS) * ICON_CELL, GRID_TOP + row * ICON_CELL, 22, 22);
                }
            }
        }
        spots.add("back", shell.width() - 82, shell.height() - 21, 70, 16);
        if (spots.focused() == null) {
            spots.focus(tab < CARD_COLORS.length ? "card0" : "icon0");
        }
    }

    /** The widths' sum once none is wider than {@code widest}. */
    private static int capped(int[] widths, int widest) {
        int sum = 0;
        for (int w : widths) {
            sum += Math.min(w, widest);
        }
        return sum;
    }

    private String upgradesLabel(Shell shell) {
        return shell.tr("compendium.upgrades", Map.of("state", upgraded ? "on" : "off"));
    }

    @Override
    public void update(Shell shell) {
        layout(shell, null);
        if (tab < CARD_COLORS.length && grid.scrollForMove(shell, spots)) {
            layout(shell, null);
        }
        String before = spots.focused();
        String picked = spots.update(shell.in);
        if (before != null && !before.equals(spots.focused())) {
            shell.sfx(Sounds.SFX_CURSOR);
        }
        if (tab < CARD_COLORS.length) {
            grid.wheel(shell);
        } else {
            scrollIcons(shell);
        }
        if (shell.in.back || shell.in.mouse.rightPressed()) {
            back(shell);
            return;
        }
        if (picked == null) {
            return;
        }
        if (picked.startsWith("tab")) {
            shell.sfx(Sounds.SFX_SWITCH);
            selectTab(shell, Integer.parseInt(picked.substring(3)));
            spots.focus(picked);
        } else if (picked.equals("upgrades")) {
            shell.sfx(Sounds.SFX_STARPOST);
            upgraded = !upgraded;
            selectTab(shell, tab);
        } else if (picked.equals("back")) {
            back(shell);
        }
    }

    private void back(Shell shell) {
        shell.sfx(Sounds.SFX_SWITCH);
        shell.go(new TitleScreen());
    }

    private void scrollIcons(Shell shell) {
        int maxRow = Math.max(0, (iconCount() + ICON_COLUMNS - 1) / ICON_COLUMNS - 5);
        if (shell.in.mouse.wheel() != 0) {
            iconScroll = Math.max(0, Math.min(maxRow, iconScroll - shell.in.mouse.wheel()));
        }
        String f = spots.focused();
        if (f != null && f.startsWith("icon") && (shell.in.up || shell.in.down)) {
            int row = Integer.parseInt(f.substring(4)) / ICON_COLUMNS;
            if (shell.in.down && row - iconScroll >= 4 && iconScroll < maxRow) {
                iconScroll++;
            } else if (shell.in.up && row - iconScroll <= 0 && iconScroll > 0) {
                iconScroll--;
            }
        }
    }

    @Override
    public void draw(Shell shell, SceneCanvas c) {
        Backdrops.menu(c, shell.width(), shell.height(), shell.ticks);
        SmallFont f = shell.font;
        f.drawOutlined(c, shell.tr("compendium.title"), 12, 6, Colors.GOLD, 2);
        layout(shell, c);
        for (int i = 0; i < TAB_KEYS.length; i++) {
            Hotspots.Spot s = spots.spot("tab" + i);
            Gfx.button(c, f, shell.tr(TAB_KEYS[i]), s.x(), s.y(), s.w(), s.h(),
                    spots.isFocused(s.id()) || tab == i, true, shell.ticks);
        }
        if (tab < CARD_COLORS.length) {
            grid.draw(shell, renderer, c, spots, null);
            Card focus = grid.focusedCard(spots);
            if (focus != null) {
                renderer.drawBig(c, focus, null, null, shell.width() - CardRenderer.BIG_W - 14, GRID_TOP + 2, false);
                shell.cardTips(focus, shell.width() - CardRenderer.BIG_W - 14, GRID_TOP + 2, CardRenderer.BIG_W);
                String rarity = shell.tr(TextKeys.cardRarity(focus.rarity()));
                f.drawShadowed(c, rarity, shell.width() - CardRenderer.BIG_W / 2 - 14 - f.width(c, rarity) / 2,
                        GRID_TOP + CardRenderer.BIG_H + 5, Colors.TEXT_DIM);
            }
            Hotspots.Spot u = spots.spot("upgrades");
            Gfx.button(c, f, upgradesLabel(shell),
                    u.x(), u.y(), u.w(), u.h(), spots.isFocused("upgrades"), true, shell.ticks);
            String count = shell.tr("compendium.card_count", Map.of("count", cards.size()));
            f.drawShadowed(c, count, u.x() + u.w() + 8, shell.height() - Math.max(16, f.height(c, count) + 4),
                    Colors.TEXT_DIM);
        } else {
            drawIcons(shell, c, f);
        }
        Hotspots.Spot b = spots.spot("back");
        Gfx.button(c, f, shell.tr("ui.back"), b.x(), b.y(), b.w(), b.h(), spots.isFocused("back"), true, shell.ticks);
    }

    private void drawIcons(Shell shell, SceneCanvas c, SmallFont f) {
        int focus = -1;
        for (int i = 0; i < iconCount(); i++) {
            Hotspots.Spot s = spots.spot("icon" + i);
            if (s == null) {
                continue;
            }
            Gfx.panel(c, s.x(), s.y(), s.w(), s.h());
            if (tab == 4) {
                HudIcons.relic(shell, c, relics.get(i), s.x() + 1, s.y() + 1, 20);
            } else {
                HudIcons.potion(shell, c, potions.get(i), s.x() + 2, s.y() + 2, Math.min(s.w(), s.h()) - 4);
            }
            if (spots.isFocused(s.id())) {
                Gfx.focusFrame(c, s.x(), s.y(), s.w(), s.h(), shell.ticks);
                focus = i;
            }
        }
        if (focus < 0) {
            return;
        }
        int px = 12 + ICON_COLUMNS * ICON_CELL + 6;
        int pw = shell.width() - px - 8;
        int ph = 148;
        Gfx.panel(c, px, GRID_TOP, pw, ph);
        String name;
        String sub;
        String body;
        String flavor = null;
        if (tab == 4) {
            Relic r = relics.get(focus);
            name = shell.tr(r.nameMsg());
            String tier = shell.tr(TextKeys.relicTier(r.tier()));
            if (r.character() != null) {
                String heroName = shell.catalog.character(r.character()).name();
                sub = shell.tr("compendium.relic_sub_hero", Map.of("tier", tier, "hero", heroName));
            } else {
                sub = shell.tr("compendium.relic_sub", Map.of("tier", tier));
            }
            body = shell.tr(r.descriptionMsg());
            flavor = shell.tr(r.flavorMsg());
        } else {
            PotionDef p = potions.get(focus);
            name = shell.tr(p.nameMsg());
            sub = shell.tr("compendium.monitor_sub", Map.of("rarity", shell.tr(TextKeys.cardRarity(p.rarity()))));
            body = shell.tr(p.describeMsg(p.potency()));
        }
        boolean detailHost = f.needsHost(name, sub, body, flavor);
        c.clip(px + 3, GRID_TOP + 3, pw - 6, ph - 6);
        int y = GRID_TOP + 5;
        y += f.drawParagraph(c, f.wrap(c, name, pw - 10, detailHost), px + 5, y, Colors.GOLD, detailHost);
        f.drawShadowed(c, f.ellipsis(c, sub, pw - 10, detailHost), px + 5, y, Colors.TEXT_DIM, 1, detailHost);
        y += f.lineHeight(c, sub, detailHost) + 2;
        y += f.drawParagraph(c, f.wrap(c, body, pw - 10, detailHost), px + 5, y, Colors.TEXT, detailHost);
        if (flavor != null && !flavor.isEmpty()) {
            y += 3;
            f.drawParagraph(c, f.wrap(c, flavor, pw - 10, detailHost), px + 5, y, Colors.TEXT_DIM, detailHost);
        }
        c.unclip();
    }
}
