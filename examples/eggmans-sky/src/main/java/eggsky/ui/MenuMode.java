package eggsky.ui;

import com.openggf.mods.scene.SceneCanvas;
import eggsky.Game;
import eggsky.core.VoiceLine;
import eggsky.Mode;
import eggsky.core.Colour;
import eggsky.core.Controls;
import eggsky.core.Sound;
import eggsky.game.Catalog;
import eggsky.game.Missions;
import eggsky.game.Player;
import eggsky.game.Vitals;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * The pause menu over the surface or cockpit: cargo, the portable refiner, crafting, recharging
 * systems, installed technology, the discovery log, and the galaxy map, saving and quitting.
 * Left/right changes tab, up/down picks a row, confirm acts, back closes.
 */
public final class MenuMode implements Mode {
    private final String[] tabKeys = {
            "menu.tab.cargo", "menu.tab.refine", "menu.tab.craft", "menu.tab.recharge",
            "menu.tab.tech", "menu.tab.log", "menu.tab.system"
    };

    private enum SystemOption {
        RESUME, GALAXY_MAP, VOICE, SAVE, SAVE_QUIT, RENAME_PLANET
    }

    private final Mode back;
    private int tab;
    private int row;
    private int scroll;
    private int confirmDiscard = -1;
    /** Rows the log's figures can scroll by, plus one; set by the page as it is laid out. */
    private int logPositions = 1;
    private int age;
    private boolean entered;

    public MenuMode(Mode back) {
        this.back = back;
    }

    @Override
    public boolean live() {
        return false;
    }

    @Override
    public void enter(Game g) {
        g.sound.sfx(Sound.SWITCH);
        if (entered) {
            restore(g);
            return;
        }
        entered = true;
        if (g.player.menuOpened) {
            tab = g.player.menuTab;
            restore(g);
        } else if (g.player.tutorial == 2) {
            tab = 1;
        } else if (g.player.tutorial == 3) {
            tab = 2;
        } else if (g.player.tutorial == 4) {
            tab = 3;
        }
    }

    @Override
    public void exit(Game g) {
        remember(g);
        g.player.menuOpened = true;
    }

    private void remember(Game g) {
        g.player.menuTab = tab;
        g.player.menuRows[tab] = row;
        g.player.menuItems[tab] = tab == 1 && row < refinable(g).size()
                ? refinable(g).get(row).input() : 0;
    }

    private void restore(Game g) {
        row = g.player.menuRows[tab];
        if (tab == 1) {
            List<Catalog.Refine> list = refinable(g);
            for (int i = 0; i < list.size(); i++) {
                if (list.get(i).input() == g.player.menuItems[tab]) row = i;
            }
        }
        row = Math.max(0, Math.min(row, rowCount(g) - 1));
        scroll = Math.max(0, row - 8);
        confirmDiscard = -1;
        age = 0;
    }

    private boolean inSpace() {
        return back instanceof eggsky.space.SpaceMode;
    }

    @Override
    public void update(Game g) {
        age++;
        Controls in = g.in;
        // Enter and pad Start also open menus during flight; here they confirm.
        if (in.backPressed || (in.menuPressed && !in.confirmPressed && age > 2)) {
            g.sound.sfx(Sound.SWITCH);
            g.setMode(back);
            return;
        }
        if (in.leftPressed || in.rightPressed) {
            remember(g);
            tab = Math.floorMod(tab + (in.rightPressed ? 1 : -1), tabKeys.length);
            restore(g);
            confirmDiscard = -1;
            g.sound.sfx(Sound.SWITCH, 3);
        }
        int rows = rowCount(g);
        if (rows > 0) {
            if (in.upRepeat) {
                row = Math.floorMod(row - 1, rows);
                confirmDiscard = -1;
                g.sound.sfx(Sound.PLINK, 2);
            }
            if (in.downRepeat) {
                row = Math.floorMod(row + 1, rows);
                confirmDiscard = -1;
                g.sound.sfx(Sound.PLINK, 2);
            }
            if (in.wheel != 0) {
            confirmDiscard = -1;
                row = Math.max(0, Math.min(rows - 1, row - in.wheel));
            }
        }
        int visible = tab == 2 ? 9 : tab == 1 ? 10 : 12;
        if (row < scroll) {
            scroll = row;
        }
        if (row >= scroll + visible) {
            scroll = row - visible + 1;
        }
        if (tab == 0 && in.boostPressed && age > 2 && row > 0) {
            int id = g.player.cargo.itemAt(row - 1);
            if (id != 0) {
                if (g.player.reserves.containsKey(id)) g.player.reserves.remove(id);
                else g.player.reserves.put(id, g.player.cargo.count(id));
                boolean reserved = g.player.reserves.containsKey(id);
                g.toast(reserved ? VoiceLine.RESERVE_ON : VoiceLine.RESERVE_OFF,
                        g.t(reserved ? "menu.cargo.reserved_on" : "menu.cargo.reserved_off"), Ui.CYAN);
            }
        } else if (in.confirmPressed && age > 2) {
            remember(g);
            act(g);
        }
    }

    private int rowCount(Game g) {
        Player p = g.player;
        return switch (tab) {
            case 0 -> p.cargo.slots() + 1;
            case 1 -> refinable(g).size();
            case 2 -> g.catalog.recipes().size();
            case 3 -> 5;
            case 4 -> Catalog.TECH_COUNT;
            case 5 -> logPositions;
            default -> systemOptions().size();
        };
    }

    private List<SystemOption> systemOptions() {
        List<SystemOption> out = new ArrayList<>();
        out.add(SystemOption.RESUME);
        if (inSpace()) {
            out.add(SystemOption.GALAXY_MAP);
        }
        out.add(SystemOption.VOICE);
        out.add(SystemOption.SAVE);
        out.add(SystemOption.SAVE_QUIT);
        if (back instanceof eggsky.surface.SurfaceMode) {
            out.add(SystemOption.RENAME_PLANET);
        }
        return out;
    }

    private String systemLabel(Game g, SystemOption opt) {
        return switch (opt) {
            case RESUME -> g.t("menu.sys.resume");
            case GALAXY_MAP -> g.t("menu.sys.galaxy_map");
            case VOICE -> g.t("menu.sys.voice", Map.of("enabled", g.voice.enabled() ? "on" : "off"));
            case SAVE -> g.t("menu.sys.save");
            case SAVE_QUIT -> g.t("menu.sys.save_quit");
            case RENAME_PLANET -> g.t("menu.sys.rename_planet");
        };
    }

    private List<Catalog.Refine> refinable(Game g) {
        List<Catalog.Refine> out = new ArrayList<>();
        for (Catalog.Refine r : g.catalog.refines()) {
            if (g.player.cargo.count(r.input()) >= r.inCount()) {
                out.add(r);
            }
        }
        return out;
    }

    private void act(Game g) {
        Player p = g.player;
        switch (tab) {
            case 0 -> {
                if (row == 0) {
                    p.cargo.sort();
                    g.sound.sfx(Sound.SWITCH);
                    return;
                }
                int slot = row - 1;
                if (p.cargo.itemAt(slot) == 0) {
                    return;
                }
                if (p.reserves.containsKey(p.cargo.itemAt(slot))) {
                    g.toast(VoiceLine.RESERVE_LOCKED, g.t("menu.cargo.clear_reserve_first"), Ui.RED);
                    return;
                }
                if (confirmDiscard == slot) {
                    g.toast(VoiceLine.DISCARDED, g.t("menu.cargo.discarded", Map.of(
                            "count", p.cargo.countAt(slot),
                            "item", g.catalog.name(g.messages(), p.cargo.itemAt(slot)))), 0xFFFF8080);
                    p.cargo.set(slot, 0, 0);
                    confirmDiscard = -1;
                    g.sound.sfx(Sound.BREAK);
                } else {
                    confirmDiscard = slot;
                    g.sound.sfx(Sound.ERROR, 2);
                }
            }
            case 1 -> {
                List<Catalog.Refine> list = refinable(g);
                if (row >= list.size()) return;
                Catalog.Refine r = list.get(row);
                g.setMode(new BatchMode(this, r.output(), r.outCount(), new int[] {r.input()},
                        new int[] {r.inCount()}, false));
            }
            case 2 -> {
                Catalog.Recipe r = g.catalog.recipes().get(row);
                g.setMode(new BatchMode(this, r.output(), r.outCount(), r.inputs(), r.counts(), true));
            }
            case 4 -> {
                p.pinned = p.pinned == -row - 1 ? 0 : -row - 1;
                g.toast(p.pinned == 0 ? VoiceLine.OBJECTIVE_UNPINNED : VoiceLine.OBJECTIVE_PINNED,
                        g.t(p.pinned == 0 ? "menu.tech.unpinned" : "menu.tech.pinned"), Ui.CYAN);
            }
            case 5 -> g.setMode(new JournalMode(this));
            case 3 -> {
                int[] which = {Vitals.LIFE, Vitals.HAZARD, Vitals.LAUNCH, Vitals.HULL, Vitals.SHIP_SHIELD};
                Vitals.RechargeResult res = Vitals.recharge(p, which[row]);
                if (res == null) {
                    boolean full = Vitals.current(p, which[row]) >= Vitals.max(p, which[row]) - 0.5f;
                    g.toast(full ? VoiceLine.SYSTEMS_FULL : VoiceLine.RECHARGE_UNAVAILABLE,
                            g.t(full ? "menu.recharge.already_full" : "menu.recharge.nothing"), 0xFFFF8080);
                    g.sound.sfx(Sound.ERROR, 4);
                } else {
                    g.voice.recharged(p, which[row]);
                    g.toast(Vitals.formatRecharge(g.messages(), g.catalog, which[row], res), 0xFF80FFFF);
                    g.sound.sfx(Sound.SHIELD);
                }
            }
            case 6 -> {
                SystemOption option = systemOptions().get(row);
                switch (option) {
                    case RESUME -> g.setMode(back);
                    case GALAXY_MAP -> g.setMode(new eggsky.space.GalaxyMode(back));
                    case VOICE -> g.toggleVoice();
                    case SAVE -> {
                        if (g.save()) {
                            g.toast(VoiceLine.SAVE_COMPLETE, g.t("menu.sys.saved"), 0xFF80FF80);
                            g.sound.sfx(Sound.STARPOST);
                        }
                    }
                    case SAVE_QUIT -> {
                        back.exit(g);
                        if (g.save()) g.setMode(new TitleMode());
                    }
                    case RENAME_PLANET -> g.setMode(new NameEntryMode(this,
                            ((eggsky.surface.SurfaceMode) back).planet));
                }
            }
            default -> {
            }
        }
    }

    /** Notifications replace the hint line above the footer, never covering the tabs or the lists. */
    @Override
    public eggsky.ui.Toasts.Layout notices(Game g) {
        return eggsky.ui.Toasts.Layout.bottom(16, g.width - 16, g.height - 23);
    }

    @Override
    public void draw(Game g, SceneCanvas c) {
        back.draw(g, c);
        Ui.dim(c, 0xA0);
        Font f = g.font;
        Player p = g.player;
        int x0 = 12;
        int y0 = 10;
        int w = g.width - 24;
        int h = g.height - 20;
        Ui.panel(c, x0, y0, w, h);
        // Tabs spread evenly across the panel. The "< >" reminder keeps its place only when the row still has
        // comfortable gaps beside it; in the native font the seven tabs need the whole width.
        int rowW = w - 12;
        String arrows = "< >";
        String[] labels = new String[tabKeys.length];
        int text = 0;
        for (int i = 0; i < tabKeys.length; i++) {
            labels[i] = g.t(tabKeys[i]);
            text += f.width(labels[i]);
        }
        int tabH = Ui.tabHeight(f, labels);
        boolean hint = text + labels.length * 2 * 3 + (labels.length - 1) * 8 + f.width(arrows) + 10 <= rowW;
        Ui.tabRow(f, c, labels, tab, x0 + 6, y0 + 5, hint ? rowW - f.width(arrows) - 10 : rowW, g.ticks);
        if (hint) {
            f.right(c, arrows, x0 + w - 6, y0 + 7, Ui.DIM);
        }
        int ruleY = y0 + 9 + tabH;
        Ui.rule(c, x0 + 6, ruleY, w - 12);
        int ly = ruleY + 6;
        switch (tab) {
            case 0 -> drawCargo(g, c, x0, ly, w);
            case 1 -> drawRefine(g, c, x0, ly, w);
            case 2 -> drawCraft(g, c, x0, ly, w);
            case 3 -> drawRecharge(g, c, x0, ly, w);
            case 4 -> drawTech(g, c, x0, ly, w);
            case 5 -> drawLog(g, c, x0, ly, w);
            default -> drawSystem(g, c, x0, ly, w);
        }
        String backHint = g.t("menu.back_hint");
        String currencies = g.t("menu.currencies", Map.of("rings", Ui.num(p.rings), "shards", Ui.num(p.shards)));
        int footY = y0 + h - Math.max(10, Math.max(f.lineHeight(backHint), f.lineHeight(currencies)));
        // Great wealth takes the whole line.
        if (f.width(backHint) + 8 + f.width(currencies) <= w - 12) {
            f.draw(c, backHint, x0 + 6, footY, Ui.DIM);
        }
        f.right(c, currencies, x0 + w - 6, footY, Ui.GOLD);
    }

    private void listRow(Game g, SceneCanvas c, int i, int x, int y, int w, int rowH) {
        if (i == row) {
            Ui.selection(c, x, y - 1, w, rowH, g.ticks);
        }
    }

    private void drawCargo(Game g, SceneCanvas c, int x0, int y, int w) {
        Font f = g.font;
        Player p = g.player;
        String heading = g.t("menu.cargo.title", Map.of("used", p.cargo.usedSlots(), "total", p.cargo.slots()));
        f.drawLevel(c, heading, x0 + 8, y, Ui.GOLD);
        y += Math.max(11, f.pitch(heading));
        int listW = 190;
        int step = f.rowHeight(g.t("menu.cargo.sort"));
        int maxVis = Math.max(1, (192 - y) / step);
        int start = Math.max(0, Math.min(scroll, Math.max(0, rowCount(g) - maxVis)));
        if (row >= start + maxVis) start = row - maxVis + 1;
        for (int i = start; i < Math.min(rowCount(g), start + maxVis); i++) {
            int ry = y + (i - start) * step;
            listRow(g, c, i, x0 + 6, ry, listW, step - 1);
            if (i == 0) {
                f.drawLevel(c, g.t("menu.cargo.sort"), x0 + 10, ry, Ui.CYAN);
                continue;
            }
            int slot = i - 1;
            int id = p.cargo.itemAt(slot);
            if (id == 0) {
                f.drawLevel(c, g.t("menu.cargo.empty_slot"), x0 + 10, ry, i == row ? Ui.WHITE : 0xFF404868);
                continue;
            }
            Catalog.Item item = g.catalog.item(id);
            c.fill(x0 + 10, ry + 1, 5, 5, item.colour());
            String count = p.cargo.countAt(slot) + "/" + item.stack();
            int countX = x0 + 6 + listW - 4;
            f.drawLevel(c, Ui.clip(f, g.catalog.name(g.messages(), id), countX - f.width(count) - 6 - (x0 + 19)),
                    x0 + 19, ry, Ui.WHITE);
            f.right(c, count, countX, ry, i == row ? Ui.WHITE : Ui.GREY);
        }
        Ui.more(c, x0 + listW + 13, y, 192, start > 0, start + maxVis < rowCount(g));
        // Details of the selected item.
        int dx = x0 + listW + 14;
        int detailW = x0 + w - 8 - dx;
        if (row > 0 && p.cargo.itemAt(row - 1) != 0) {
            Catalog.Item item = g.catalog.item(p.cargo.itemAt(row - 1));
            int ly = paragraph(g, c, g.catalog.name(g.messages(), item.id()), dx, y, detailW, item.colour()) + 2;
            ly = paragraph(g, c, g.catalog.info(g.messages(), item.id()), dx, ly, detailW, Ui.GREY) + 4;
            ly = paragraph(g, c, g.t("menu.cargo.value", Map.of("value", Ui.num(item.value()))), dx, ly, detailW, Ui.GOLD);
            Catalog.Refine r = g.catalog.refineFor(item.id());
            if (r != null) {
                String ref = g.t("menu.cargo.refines", Map.of(
                        "inCount", r.inCount(), "outCount", r.outCount(),
                        "output", g.catalog.name(g.messages(), r.output())));
                ly = paragraph(g, c, ref, dx, ly, detailW, 0xFF80FFC0);
            }
            ly += 4;
            String resLine = p.reserves.containsKey(item.id())
                    ? g.t("menu.cargo.unreserve", Map.of("count", p.reserves.get(item.id())))
                    : g.t("menu.cargo.reserve");
            ly = paragraph(g, c, resLine, dx, ly, detailW, Ui.CYAN) + 1;
            String discLine = g.t(confirmDiscard == row - 1 ? "menu.cargo.confirm_discard" : "menu.cargo.discard");
            paragraph(g, c, discLine, dx, ly, detailW, confirmDiscard == row - 1 ? Ui.RED : Ui.DIM);
        } else {
            paragraph(g, c, g.t("menu.cargo.help"), dx, y, detailW, Ui.GREY);
        }
    }

    /** Wraps {@code text} to {@code w} and draws it in one lettering; returns the y below it. */
    private static int paragraph(Game g, SceneCanvas c, String text, int x, int y, int w, int colour) {
        return g.font.drawLines(c, Ui.wrap(g.font, text, w, g.langTag()), x, y, colour);
    }

    private void drawRefine(Game g, SceneCanvas c, int x0, int y, int w) {
        Font f = g.font;
        Player p = g.player;
        String heading = g.t("menu.refine.title");
        f.drawLevel(c, heading, x0 + 8, y, Ui.GOLD);
        y += Math.max(12, f.pitch(heading));
        List<Catalog.Refine> list = refinable(g);
        if (list.isEmpty()) {
            paragraph(g, c, g.t("menu.refine.empty"), x0 + 10, y, w - 20, Ui.GREY);
            return;
        }
        int step = f.rowHeight(g.catalog.name(g.messages(), list.get(0).input()));
        int maxVis = Math.max(1, (182 - y) / step);
        int start = Math.max(0, Math.min(scroll, Math.max(0, list.size() - maxVis)));
        if (row >= start + maxVis) start = row - maxVis + 1;
        for (int i = start; i < Math.min(list.size(), start + maxVis); i++) {
            Catalog.Refine r = list.get(i);
            int ry = y + (i - start) * step;
            listRow(g, c, i, x0 + 6, ry, w - 12, step - 1);
            Catalog.Item in = g.catalog.item(r.input());
            Catalog.Item out = g.catalog.item(r.output());
            c.fill(x0 + 10, ry + 1, 5, 5, in.colour());
            f.drawLevel(c, Ui.clip(f, r.inCount() + " " + g.catalog.name(g.messages(), r.input()),
                    x0 + 160 - 6 - (x0 + 19)), x0 + 19, ry, Ui.WHITE);
            f.draw(c, ">", x0 + 160, ry, Ui.GOLD);
            c.fill(x0 + 172, ry + 1, 5, 5, out.colour());
            String batches = "x" + p.cargo.count(r.input()) / r.inCount();
            // The selected row reads in white over its highlight; the others keep the output's colour, lifted
            // so dark items (Di-hydrogen Jelly's blue) stay legible on the navy panel. The swatch keeps the hue.
            boolean sel = i == row;
            int outCol = sel ? Ui.WHITE : Colour.lerp(out.colour(), 0xFFFFFFFF, 0.35f);
            f.drawLevel(c, Ui.clip(f, r.outCount() + " " + g.catalog.name(g.messages(), r.output()),
                    x0 + w - 12 - f.width(batches) - 6 - (x0 + 181)), x0 + 181, ry, outCol);
            f.right(c, batches, x0 + w - 12, ry, sel ? Ui.WHITE : Ui.GREY);
        }
        Ui.more(c, x0 + w - 1, y, 182, start > 0, start + maxVis < list.size());
        String hint = g.t("menu.refine.hint");
        f.draw(c, hint, x0 + 8, 194 - f.lineHeight(hint), Ui.DIM);
    }

    private void drawCraft(Game g, SceneCanvas c, int x0, int y, int w) {
        Font f = g.font;
        Player p = g.player;
        String heading = g.t("menu.craft.title");
        f.drawLevel(c, heading, x0 + 8, y, Ui.GOLD);
        y += Math.max(12, f.pitch(heading));
        List<Catalog.Recipe> list = g.catalog.recipes();
        int step = Math.max(13, f.rowHeight(g.t("menu.craft.ready")) + 1);
        int maxVis = Math.max(1, (182 - y) / step);
        int start = Math.max(0, Math.min(scroll, Math.max(0, list.size() - maxVis)));
        if (row >= start + maxVis) start = row - maxVis + 1;
        for (int i = start; i < Math.min(list.size(), start + maxVis); i++) {
            Catalog.Recipe r = list.get(i);
            int ry = y + (i - start) * step;
            listRow(g, c, i, x0 + 6, ry, w - 12, step - 2);
            Catalog.Item out = g.catalog.item(r.output());
            boolean can = true;
            for (int k = 0; k < r.inputs().length; k++) {
                can &= p.cargo.has(r.inputs()[k], r.counts()[k]);
            }
            c.fill(x0 + 10, ry + 1, 5, 5, out.colour());
            boolean pinned = p.pinned == r.output();
            String statusKey = pinned ? (can ? "menu.craft.pinned_ready" : "menu.craft.pinned_needs")
                    : (can ? "menu.craft.ready" : "menu.craft.needs");
            String status = g.t(statusKey);
            f.drawLevel(c, Ui.clip(f, g.catalog.name(g.messages(), r.output()),
                    x0 + w - 12 - f.width(status) - 6 - (x0 + 19)), x0 + 19, ry,
                    can || i == row ? Ui.WHITE : Ui.DIM);
            // Selected, a recipe short of materials keeps its cue in a bright warning colour rather than dim grey.
            f.rightLevel(c, status, x0 + w - 12, ry, can ? Ui.CYAN : i == row ? 0xFFFFA080 : Ui.DIM);
        }
        Ui.more(c, x0 + w - 1, y, 182, start > 0, start + maxVis < list.size());
        if (row < list.size()) {
            String hint = g.t("menu.craft.hint");
            f.draw(c, hint, x0 + 8, 194 - f.lineHeight(hint), Ui.CYAN);
        }
    }

    private void drawRecharge(Game g, SceneCanvas c, int x0, int y, int w) {
        Font f = g.font;
        Player p = g.player;
        var m = g.messages();
        String heading = g.t(f.isNative() ? "menu.recharge.title" : "menu.recharge.title_keys");
        f.drawLevel(c, heading, x0 + 8, y, Ui.GOLD);
        int[] which = {Vitals.LIFE, Vitals.HAZARD, Vitals.LAUNCH, Vitals.HULL, Vitals.SHIP_SHIELD};
        String[] labels = new String[which.length];
        int maxLabelW = 0;
        for (int i = 0; i < which.length; i++) {
            labels[i] = Vitals.name(m, which[i]);
            maxLabelW = Math.max(maxLabelW, f.width(labels[i]));
        }
        int barX = Math.min(x0 + 210, x0 + 16 + maxLabelW);
        y += Math.max(14, Math.min(16, f.lineHeight(heading) + 2));
        String[] uses = {
                g.t("vitals.uses.life", Map.of("oxygen", g.catalog.name(m, Catalog.OXYGEN), "gel", g.catalog.name(m, Catalog.LIFE_GEL))),
                g.t("vitals.uses.hazard", Map.of("sodium", g.catalog.name(m, Catalog.SODIUM), "battery", g.catalog.name(m, Catalog.ION_BATTERY))),
                g.t("vitals.uses.launch", Map.of("dihydrogen", g.catalog.name(m, Catalog.DIHYDROGEN), "jelly", g.catalog.name(m, Catalog.DIHYDROGEN_JELLY), "fuel", g.catalog.name(m, Catalog.EGG_FUEL))),
                g.t("vitals.uses.hull", Map.of("ferrite", g.catalog.name(m, Catalog.FERRITE), "pure", g.catalog.name(m, Catalog.PURE_FERRITE), "plating", g.catalog.name(m, Catalog.METAL_PLATING)
                        + " / " + g.catalog.name(m, Catalog.STARSHIP_REPAIR))),
                g.t("vitals.uses.ship_shield", Map.of("sodium", g.catalog.name(m, Catalog.SODIUM), "cell", g.catalog.name(m, Catalog.SHIELD_CELL)))
        };
        int[] colours = {0xFF60FF80, 0xFFFFC040, 0xFFFF9020, 0xFFFF6040, 0xFF40E8FF};
        List<List<String>> materials = new ArrayList<>();
        int lines = which.length;
        for (String use : uses) {
            materials.add(Ui.wrap(f, use, x0 + w - 8 - (x0 + 18), g.langTag()));
            lines += materials.getLast().size();
        }
        // Five systems and their materials always fit above the footer, however tall the script.
        int lh = Math.max(9, Math.min(Math.max(10, f.lineHeight(labels[0])), (194 - y - 2 * which.length) / lines));
        int ry = y;
        for (int i = 0; i < which.length; i++) {
            listRow(g, c, i, x0 + 6, ry, w - 12, lh);
            float cur = Vitals.current(p, which[i]);
            float max = Vitals.max(p, which[i]);
            f.drawLevel(c, labels[i], x0 + 10, ry, Ui.WHITE);
            int barW = Math.max(30, x0 + w - 68 - barX);
            Ui.bar(c, barX, ry + 2, barW, 5, cur / max, colours[i], false);
            f.right(c, Math.round(cur) + "/" + Math.round(max), x0 + w - 12, ry, i == row ? Ui.WHITE : Ui.GREY);
            ry += lh;
            f.beginBlock(materials.get(i));
            for (String line : materials.get(i)) {
                f.drawLevel(c, line, x0 + 18, ry, Vitals.canRecharge(p, which[i]) ? 0xFF80FF80 : Ui.DIM);
                ry += lh;
            }
            f.endBlock();
            ry += 2;
        }
    }

    private void drawTech(Game g, SceneCanvas c, int x0, int y, int w) {
        Font f = g.font;
        Player p = g.player;
        var m = g.messages();
        String heading = g.t("menu.tech.title");
        f.drawLevel(c, heading, x0 + 8, y, Ui.GOLD);
        y += Math.max(12, f.pitch(heading));
        int step = f.rowHeight(g.catalog.techName(m, 0));
        int maxVis = Math.max(1, (192 - y) / step);
        int start = Math.max(0, Math.min(scroll, Math.max(0, Catalog.TECH_COUNT - maxVis)));
        if (row >= start + maxVis) start = row - maxVis + 1;
        int pipX = x0 + 170;
        for (int i = start; i < Math.min(Catalog.TECH_COUNT, start + maxVis); i++) {
            Catalog.Tech t = g.catalog.tech(i);
            int ry = y + (i - start) * step;
            listRow(g, c, i, x0 + 6, ry, w - 12, step - 1);
            int lvl = p.level(i);
            // Unbuilt upgrades read dim, except the selected one, which is white on its band; its empty pips still
            // show it is not built yet.
            f.drawLevel(c, Ui.clip(f, g.catalog.techName(m, i), pipX - 5 - (x0 + 10)), x0 + 10, ry,
                    lvl > 0 || i == row ? Ui.WHITE : Ui.DIM);
            for (int k = 0; k < t.max(); k++) {
                c.fill(pipX + k * 7, ry + 2, 5, 5, k < lvl ? Ui.CYAN : 0xFF303850);
            }
            if (i == row) {
                int ix = pipX + 7 * 6 + 6;
                paragraph(g, c, g.catalog.techInfo(m, i), ix, y, x0 + w - 8 - ix, Ui.GREY);
            }
        }
        Ui.more(c, x0 + w - 1, y, 194, start > 0, start + maxVis < Catalog.TECH_COUNT);
    }

    private void drawLog(Game g, SceneCanvas c, int x0, int y, int w) {
        Font f = g.font;
        Player p = g.player;
        String heading = g.t("menu.log.title", Map.of("number", p.galaxyNumber));
        f.drawLevel(c, heading, x0 + 8, y, Ui.GOLD);
        y += Math.max(13, Math.min(15, f.lineHeight(heading) + 1));
        // Chaos Emeralds.
        String emLabel = g.t("menu.log.emeralds");
        f.drawLevel(c, emLabel, x0 + 10, y, Ui.WHITE);
        int emStart = x0 + 18 + f.width(emLabel);
        for (int i = 0; i < 7; i++) {
            boolean have = (p.emeralds & (1 << i)) != 0;
            int col = emerald(i);
            int ex = emStart + i * 16;
            c.fill(ex, y, 10, 8, have ? col : 0xFF303848);
            c.fill(ex + 2, y + 1, 4, 2, have ? 0xFFFFFFFF : 0xFF404858);
        }
        y += Math.max(13, Math.min(15, f.lineHeight(emLabel) + 1));
        String signalLine;
        if (p.shrineSystem == Long.MIN_VALUE) {
            signalLine = g.t("menu.log.signal_none");
        } else {
            var sys = g.galaxy.system(p.shrineSystem);
            signalLine = g.t("menu.log.signal_where", Map.of(
                    "system", sys == null ? "?" : sys.displayName(g.messages()),
                    "planet", p.shrinePlanet + 1));
        }
        y = paragraph(g, c, signalLine, x0 + 10, y, w - 20, 0xFF80FF90) + 3;
        String[][] stats = {
                {g.t("menu.log.stat.species"), Integer.toString(p.statSpecies)},
                {g.t("menu.log.stat.planets"), Integer.toString(p.statPlanets)},
                {g.t("menu.log.stat.systems"), Integer.toString(p.visitedSystems.size())},
                {g.t("menu.log.stat.warps"), Integer.toString(p.statWarps)},
                {g.t("menu.log.stat.mined"), Integer.toString(p.statMined)},
                {g.t("menu.log.stat.heroes"), Integer.toString(p.statSonicRepelled)},
                {g.t("menu.log.stat.pirates"), Integer.toString(p.statPirates)},
                {g.t("menu.log.stat.rings"), Ui.num(p.statRingsEarned)},
                {g.t("menu.log.stat.deaths"), Integer.toString(p.statDeaths)},
                {g.t("menu.log.stat.core"), g.t("menu.log.stat.core_val", Map.of("distance", Ui.num((long) g.system().distanceToCore())))},
                {g.t("menu.log.stat.time"), g.t("menu.log.stat.time_val", Map.of("minutes", p.playTicks / 3600))},
        };
        int valueX = x0 + 215;
        int statY0 = y;
        // Rows no closer than the script can be read at; those that do not fit scroll with up and down.
        int statStep = 9;
        for (String[] s : stats) {
            statStep = Math.max(statStep, Math.min(15, f.lineHeight(s[0]) - 3));
        }
        statStep = Math.max(statStep, Math.min(11, (194 - statY0) / stats.length));
        int shown = Math.min(stats.length, (197 - statY0) / statStep);
        logPositions = stats.length - shown + 1;
        int first = Math.min(row, stats.length - shown);
        for (int i = first; i < first + shown; i++) {
            f.drawLevel(c, stats[i][0], x0 + 10, y, Ui.GREY);
            f.rightLevel(c, stats[i][1], valueX, y, Ui.WHITE);
            y += statStep;
        }
        Ui.more(c, valueX + 9, statY0, 194, first > 0, first + shown < stats.length);
        drawMission(g, c, valueX + 12, statY0, x0 + w - 8);
    }

    private void drawMission(Game g, SceneCanvas c, int x, int y, int right) {
        Font f = g.font;
        String title = g.t("menu.log.mission_title");
        f.drawLevel(c, title, x, y, Ui.GOLD);
        String text = Missions.describeActive(g);
        paragraph(g, c, text == null ? g.t("menu.log.mission_none") : text, x, y + Math.max(11, f.pitch(title)),
                right - x, Ui.WHITE);
    }

    private static int emerald(int i) {
        return switch (i) {
            case 0 -> 0xFF40E060;
            case 1 -> 0xFFFFE040;
            case 2 -> 0xFF4080FF;
            case 3 -> 0xFFFF70C0;
            case 4 -> 0xFF40F0F0;
            case 5 -> 0xFFFF4040;
            default -> 0xFFE0E0F0;
        };
    }

    private void drawSystem(Game g, SceneCanvas c, int x0, int y, int w) {
        Font f = g.font;
        List<SystemOption> options = systemOptions();
        y += 8;
        List<String> note = Ui.wrap(f, g.t("menu.sys.autosave_note"), w - 40, g.langTag());
        int noteY = 190;
        for (String line : note) {
            noteY -= f.pitch(line);
        }
        int step = 16;
        for (SystemOption opt : options) {
            step = Math.max(step, f.lineHeight(systemLabel(g, opt)) + 4);
        }
        // Every choice stands clear of the note below.
        step = Math.max(15, Math.min(step, (noteY - 2 - y) / options.size()));
        for (int i = 0; i < options.size(); i++) {
            String label = systemLabel(g, options.get(i));
            int ry = y + i * step;
            int ow = f.width(label) + 20;
            if (i == row) {
                Ui.selection(c, g.width / 2 - ow / 2, ry - 3, ow, step - 3, g.ticks);
            }
            f.centre(c, label, g.width / 2, f.level(label, ry), i == row ? Ui.WHITE : Ui.GREY);
        }
        f.beginBlock(note);
        for (String line : note) {
            f.centre(c, line, g.width / 2, f.level(line, noteY), Ui.DIM);
            noteY += f.pitch(line);
        }
        f.endBlock();
    }
}
