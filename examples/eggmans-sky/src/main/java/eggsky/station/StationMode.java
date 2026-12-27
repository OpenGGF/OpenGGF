package eggsky.station;

import com.openggf.mods.scene.SceneBackdrop;
import com.openggf.mods.scene.SceneCanvas;
import com.openggf.mods.scene.SceneDraw;
import com.openggf.mods.scene.SceneLevelKit;
import com.openggf.mods.scene.SceneSprite;
import eggsky.Game;
import eggsky.core.VoiceLine;
import eggsky.Mode;
import eggsky.art.Art;
import eggsky.core.Colour;
import eggsky.core.Controls;
import eggsky.core.Rng;
import eggsky.core.Sound;
import eggsky.game.Catalog;
import eggsky.game.Missions;
import eggsky.game.Player;
import eggsky.ui.Font;
import eggsky.ui.Ui;
import eggsky.world.StarSystem;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Docked at the Egg Station: an Egg Robo runs the counter. Sell cargo (prices depend on the
 * system's wealth and what it is short of), buy supplies, install technology with Chaos Shards
 * and materials, take and hand in missions, and repair and refuel before launching.
 */
public final class StationMode implements Mode {
    private final String[] tabKeys = {
            "station.tab.sell", "station.tab.buy", "station.tab.tech",
            "station.tab.jobs", "station.tab.fix", "station.tab.go"
    };
    private static final int TAB_COLUMNS = 3;
    private int tab;
    private int row;
    private int scroll;
    private int age;
    private StarSystem system;
    private SceneBackdrop backdrop;
    private final List<Integer> stock = new ArrayList<>();
    private List<long[]> offers;
    private String quip;
    private int quipTicks;

    /**
     * Notifications stand on the hangar floor in the left column, above the rings panel, instead of over the
     * trading lists on the right.
     */
    @Override
    public eggsky.ui.Toasts.Layout notices(Game g) {
        return eggsky.ui.Toasts.Layout.bottom(6, 200, g.height - 26);
    }

    @Override
    public boolean live() {
        return false;
    }

    @Override
    public void enter(Game g) {
        g.voice.say(VoiceLine.DOCKED);
        system = g.system();
        SceneLevelKit kit = g.art.levelKit("s3k", 11, 0);
        backdrop = kit == null ? null : kit.backdrop();
        Rng rng = new Rng(Rng.hash(system.seed, 0x53544F43L));
        int[] goods = {Catalog.CARBON, Catalog.FERRITE, Catalog.OXYGEN, Catalog.SODIUM, Catalog.DIHYDROGEN,
                Catalog.PURE_FERRITE, Catalog.CONDENSED_CARBON, Catalog.CHROMATIC_METAL, Catalog.COBALT,
                Catalog.DIHYDROGEN_JELLY, Catalog.MAGNETISED_FERRITE, Catalog.CADMIUM, Catalog.EMERIL, Catalog.INDIUM};
        stock.add(Catalog.WARP_CELL);
        stock.add(Catalog.EGG_FUEL);
        for (int id : goods) {
            if (rng.chance(0.55)) {
                stock.add(id);
            }
        }
        offers = Missions.offers(g, system);
        g.sound.music(Sound.M_COMPETITION);
        Player p = g.player;
        String done = Missions.handIn(g);
        if (done != null) {
            g.banner(VoiceLine.MISSION_COMPLETE, g.t("station.jobs.complete.title"), done, 0xFF80FF80);
            g.sound.sfx(Sound.PERFECT);
        }
        say(g.t("station.greeting." + rng.nextInt(6)));
        if (p.tutorial == 6) {
            g.toast(g.t("station.tutorial_hint"), 0xFFFFE060);
            p.tutorial = 99;
        }
        tab = g.player.stationTab;
        restore(g);
        g.save();
    }

    private void remember(Game g) {
        if (tab == tabKeys.length - 1) return;
        g.player.stationTab = tab;
        g.player.stationRows[tab] = row;
        List<Integer> items = tab == 0 ? sellable(g) : tab == 1 ? stock : List.of();
        g.player.stationItems[tab] = row < items.size() ? items.get(row) : 0;
    }

    private void restore(Game g) {
        row = g.player.stationRows[tab];
        List<Integer> items = tab == 0 ? sellable(g) : tab == 1 ? stock : List.of();
        int index = items.indexOf(g.player.stationItems[tab]);
        if (index >= 0) row = index;
        row = Math.max(0, Math.min(row, rows(g) - 1));
        scroll = Math.max(0, row - 10);
    }

    @Override public void exit(Game g) { remember(g); }

    private void say(String text) {
        quip = text;
        quipTicks = 240;
    }

    private int price(Game g, int id, boolean selling) {
        Catalog.Item item = g.catalog.item(id);
        float factor = 0.75f + 0.2f * system.wealth;
        if (selling && id == system.demand) {
            factor *= 1.6f;
        }
        if (!selling) {
            factor = 1.5f + 0.1f * (2 - system.wealth);
        }
        return Math.max(1, Math.round(item.value() * factor));
    }

    private List<Integer> sellable(Game g) {
        List<Integer> out = new ArrayList<>();
        for (int id : g.catalog.itemIds()) {
            if (g.player.cargo.count(id) > 0) {
                out.add(id);
            }
        }
        return out;
    }

    private int rows(Game g) {
        return switch (tab) {
            case 0 -> sellable(g).size();
            case 1 -> stock.size();
            case 2 -> Catalog.TECH_COUNT;
            case 3 -> offers.size() + 1;
            case 4 -> 4;
            default -> 1;
        };
    }

    @Override
    public void update(Game g) {
        age++;
        Controls in = g.in;
        if (quipTicks > 0) {
            quipTicks--;
        }
        if (in.leftPressed || in.rightPressed) {
            remember(g);
            tab = Math.floorMod(tab + (in.rightPressed ? 1 : -1), tabKeys.length);
            restore(g);
            g.sound.sfx(Sound.SWITCH, 3);
        }
        int rows = rows(g);
        if (rows > 0) {
            if (in.upRepeat) {
                row = Math.floorMod(row - 1, rows);
                g.sound.sfx(Sound.PLINK, 2);
            }
            if (in.downRepeat) {
                row = Math.floorMod(row + 1, rows);
                g.sound.sfx(Sound.PLINK, 2);
            }
        }
        row = Math.max(0, Math.min(Math.max(0, rows - 1), row));
        if (row < scroll) {
            scroll = row;
        }
        if (row >= scroll + 11) {
            scroll = row - 10;
        }
        if (in.backPressed) {
            remember(g);
            tab = tabKeys.length - 1;
            row = 0;
            // Backspace is also stock Start: cancel must not confirm Leave on the same edge.
            return;
        }
        if (in.confirmPressed && age > 3) {
            remember(g);
            act(g, g.ctx.keyDown(com.openggf.mods.scene.SceneKeys.LEFT_SHIFT));
            restore(g);
        }
    }

    private void act(Game g, boolean bulk) {
        Player p = g.player;
        switch (tab) {
            case 0 -> {
                List<Integer> list = sellable(g);
                if (row >= list.size()) {
                    return;
                }
                int id = list.get(row);
                int n = p.available(id);
                if (n == 0) {
                    g.toast(VoiceLine.RESERVE_LOCKED, g.t("station.sell.reserved"), Ui.RED);
                    return;
                }
                int earned = n * price(g, id, true);
                p.cargo.remove(id, n);
                p.rings += earned;
                p.statRingsEarned += earned;
                g.toast(VoiceLine.SOLD, g.t("station.sell.sold", Map.of(
                        "count", n, "item", g.catalog.name(g.messages(), id), "rings", Ui.num(earned))), Ui.GOLD);
                g.sound.sfx(Sound.REGISTER);
                if (earned > 5000) {
                    say(g.t("station.quip.big_sale"));
                }
            }
            case 1 -> {
                int id = stock.get(row);
                Catalog.Item item = g.catalog.item(id);
                int n = item.stack() >= 100 ? (bulk ? 100 : 25) : 1;
                int cost = n * price(g, id, false);
                if (p.rings < cost) {
                    g.toast(VoiceLine.RINGS_MISSING, g.t("station.buy.no_rings"), Ui.RED);
                    g.sound.sfx(Sound.ERROR, 4);
                    say(g.t("station.quip.no_rings"));
                    return;
                }
                if (p.cargo.room(id) < n) {
                    g.toast(VoiceLine.CARGO_FULL, g.t("surface.cargo_full"), Ui.RED);
                    g.sound.sfx(Sound.ERROR, 4);
                    return;
                }
                p.rings -= cost;
                p.cargo.add(id, n);
                g.toast(VoiceLine.BOUGHT, g.t("station.buy.bought", Map.of(
                        "count", n, "item", g.catalog.name(g.messages(), id))), 0xFF80FF80);
                g.sound.sfx(Sound.REGISTER);
            }
            case 2 -> {
                Catalog.Tech t = g.catalog.tech(row);
                int lvl = p.level(row);
                if (lvl >= t.max()) {
                    g.toast(VoiceLine.UPGRADE_MAX, g.t("station.tech.maxed_toast"), Ui.GREY);
                    return;
                }
                int next = lvl + 1;
                int shards = t.shards() * next;
                int mats = t.count() * next;
                if (p.shards < shards || !p.cargo.has(t.material(), mats)) {
                    g.toast(VoiceLine.UPGRADE_MISSING, g.t("station.tech.need", Map.of(
                            "shards", shards, "count", mats, "item", g.catalog.name(g.messages(), t.material()))),
                            Ui.RED);
                    g.sound.sfx(Sound.ERROR, 4);
                    return;
                }
                p.shards -= shards;
                p.cargo.remove(t.material(), mats);
                p.tech[row] = next;
                p.cargo.resize(p.slots());
                p.refill();
                g.banner(VoiceLine.UPGRADE_INSTALLED, g.t("station.tech.installed.title"),
                        g.t("station.tech.installed.sub", Map.of("tech", g.catalog.techName(g.messages(), row), "tier", roman(next))),
                        0xFF60E0FF);
                g.sound.sfx(Sound.CLANK);
                say(g.t("station.quip.installed"));
            }
            case 3 -> {
                if (row == 0) {
                    String done = Missions.handIn(g);
                    if (done != null) {
                        g.banner(VoiceLine.MISSION_COMPLETE, g.t("station.jobs.complete.title"), done, 0xFF80FF80);
                        g.sound.sfx(Sound.PERFECT);
                    } else if (Missions.active(p) != null && !Missions.complete(g, Missions.active(p))) {
                        g.toast(VoiceLine.MISSION_INCOMPLETE, g.t("station.jobs.incomplete"), Ui.RED);
                        g.sound.sfx(Sound.ERROR, 4);
                    }
                    return;
                }
                if (Missions.active(p) != null) {
                    g.toast(VoiceLine.MISSION_ACTIVE, g.t("station.jobs.finish_first"), Ui.RED);
                    g.sound.sfx(Sound.ERROR, 4);
                    return;
                }
                Missions.accept(p, offers.get(row - 1));
                g.toast(VoiceLine.MISSION_ACCEPTED, g.t("station.jobs.accepted"), 0xFF80FF80);
                g.sound.sfx(Sound.SWITCH);
                say(g.t("station.quip.mission_accepted"));
            }
            case 4 -> service(g);
            default -> {
                g.sound.sfx(Sound.DOOR_CLOSE);
                g.undock();
            }
        }
    }

    private int repairCost(Player p) {
        return Math.round((p.maxHull() - p.hull) * 12);
    }

    private void service(Game g) {
        Player p = g.player;
        switch (row) {
            case 0 -> {
                int cost = repairCost(p);
                if (cost <= 0) {
                    g.toast(VoiceLine.HULL_REPAIRED, g.t("station.service.hull_perfect"), Ui.GREY);
                } else if (p.rings < cost) {
                    g.toast(VoiceLine.RINGS_MISSING, g.t("station.service.no_rings_cost", Map.of("cost", Ui.num(cost))), Ui.RED);
                } else {
                    p.rings -= cost;
                    p.hull = p.maxHull();
                    g.toast(VoiceLine.HULL_REPAIRED, g.t("station.service.hull_repaired"), 0xFF80FF80);
                    g.sound.sfx(Sound.CLANK);
                }
            }
            case 1 -> {
                int cost = Math.round((100 - p.launchFuel) * 18);
                if (cost <= 0) {
                    g.toast(VoiceLine.SYSTEMS_FULL, g.t("station.service.thrusters_full"), Ui.GREY);
                } else if (p.rings < cost) {
                    g.toast(VoiceLine.RINGS_MISSING, g.t("station.service.no_rings_cost", Map.of("cost", Ui.num(cost))), Ui.RED);
                } else {
                    p.rings -= cost;
                    p.launchFuel = 100;
                    g.toast(VoiceLine.LAUNCH_RESTORED, g.t("station.service.thrusters_filled"), 0xFF80FF80);
                    g.sound.sfx(Sound.SHIELD);
                }
            }
            case 2 -> {
                p.shipShield = p.maxShipShield();
                p.life = p.maxLife();
                p.hazard = p.maxHazard();
                p.pulse = 100;
                g.toast(VoiceLine.STATION_RECHARGED, g.t("station.service.recharged"), 0xFF80FF80);
                g.sound.sfx(Sound.SHIELD);
            }
            default -> {
                int total = 0;
                for (int id : sellable(g)) {
                    Catalog.Item item = g.catalog.item(id);
                    if (item.kind() == Catalog.KIND_VALUABLE) {
                        int n = p.available(id);
                        total += n * price(g, id, true);
                        p.cargo.remove(id, n);
                    }
                }
                if (total > 0) {
                    p.rings += total;
                    p.statRingsEarned += total;
                    g.toast(VoiceLine.SOLD, g.t("station.service.sold_valuables", Map.of("rings", Ui.num(total))), Ui.GOLD);
                    g.sound.sfx(Sound.REGISTER);
                } else {
                    g.toast(VoiceLine.NO_VALUABLES, g.t("station.service.no_valuables"), Ui.GREY);
                }
            }
        }
    }

    private static String roman(int n) {
        return switch (n) {
            case 1 -> "I";
            case 2 -> "II";
            case 3 -> "III";
            case 4 -> "IV";
            case 5 -> "V";
            default -> "VI";
        };
    }

    // ---------------------------------------------------------------- drawing

    @Override
    public void draw(Game g, SceneCanvas c) {
        Player p = g.player;
        Font f = g.font;
        // The station's interior: the Death Egg's background, scrolling slowly.
        if (backdrop != null) {
            c.drawBackdrop(backdrop, 0, 0, g.width, g.height, -20, age * 0.6, age);
        } else {
            c.clear(0x101830);
        }
        // Hangar floor and counter.
        c.fill(0, 150, g.width, 74, 0xFF283040);
        c.fill(0, 150, g.width, 2, 0xFF8090B8);
        for (int x = 0; x < g.width; x += 32) {
            c.fill(x, 152, 1, 72, 0xFF1A2030);
        }
        for (int x = 0; x < g.width; x += 8) {
            c.fill(x, 220, 4, 4, 0xFFE0C020);
        }
        // The Egg Mobile parked on the pad.
        SceneSprite ship = g.art.frame("ship", Art.SHIP_BODY);
        SceneSprite head = g.art.frame("ship", (age / 20) % 2 == 0 ? Art.SHIP_HEAD_IDLE0 : Art.SHIP_HEAD_IDLE1);
        float bob = (float) Math.sin(age * 0.05) * 1.5f;
        if (head != null) {
            c.draw(head, 70, 128 + bob - 0x1C, SceneDraw.plain().withFlipX(true));
        }
        if (ship != null) {
            c.draw(ship, 70, 128 + bob, SceneDraw.plain().withFlipX(true));
        }
        // The Egg Robo shopkeeper.
        // The Egg Robo hovering behind the counter (sub_91988: body frame 1 or 3 with the thruster
        // lit, arm frame 2 at (-$1C, -4), legs frame 5 at (-$C, $1C)).
        SceneSprite body2 = g.art.frame("egg_robo", (age / 2) % 2 == 0 ? 1 : 3);
        SceneSprite arm = g.art.frame("egg_robo", 2);
        SceneSprite legs = g.art.frame("egg_robo", 5);
        float rx = 160;
        float ry = 112 + (float) Math.sin(age * 0.06) * 3;
        if (body2 != null) {
            SceneDraw rs = SceneDraw.plain();
            if (arm != null) {
                c.draw(arm, rx - 0x1C, ry - 4 + (float) Math.sin(age * 0.2) * 2, rs);
            }
            if (legs != null) {
                c.draw(legs, rx - 0xC, ry + 0x1C, rs);
            }
            c.draw(body2, rx, ry, rs);
        }
        c.fill(120, 140, 70, 12, 0xFF505C78);
        c.fill(120, 140, 70, 1, 0xFFA0B0D0);
        String stTitle = g.t("station.title");
        int titleH = f.bigHeight(stTitle, 2);
        String sysName = system.displayName(g.messages());
        String econ = g.t("station.economy", Map.of("wealth", system.wealthName(g.messages())));
        String wants = g.t("station.wants", Map.of("item", g.catalog.name(g.messages(), system.demand)));
        int infoLh = Math.max(f.height() + 1, Math.max(f.lineHeight(econ), f.lineHeight(wants)));
        // Clear of the title's drop shadow, which used to touch the system details plate.
        int hy = 15 + titleH;
        // A backing plate keeps the system details legible over the bright station interior.
        String lang = g.langTag();
        List<String> econLines = Ui.wrap(f, econ, 188, lang);
        List<String> wantsLines = Ui.wrap(f, wants, 188, lang);
        int infoW = f.width(sysName);
        for (String l : econLines) infoW = Math.max(infoW, f.width(l));
        for (String l : wantsLines) infoW = Math.max(infoW, f.width(l));
        int infoRows = 1 + econLines.size() + wantsLines.size();
        if (quipTicks > 0 && quip != null) {
            List<String> lines = Ui.wrap(f, quip, 174, lang);
            int qlh = Math.max(9, f.lineHeight(lines));
            int w = 0;
            for (String line : lines) {
                w = Math.max(w, f.width(line));
            }
            int bx = Math.max(6, 196 - w - 10);
            // Just below the system details plate.
            int by = hy + infoLh * infoRows + 4;
            Ui.panel(c, bx, by, w + 10, 8 + lines.size() * qlh, 0xF0182850);
            c.fill(bx + w - 6, by + 8 + lines.size() * qlh, 6, 4, 0xF0182850);
            int ly = by + 4;
            f.beginBlock(lines);
            for (String line : lines) {
                f.draw(c, line, bx + 5, ly, 0xFFFFFFFF);
                ly += qlh;
            }
            f.endBlock();
        }
        f.drawBig(c, stTitle, 8 + f.bigWidth(stTitle, 2) / 2f + (f.isNative() && Font.ownFont(stTitle) ? 8 : 0),
                6, 2, 0xFFFFFFFF, Ui.GOLD, 255);
        Ui.panel(c, 4, hy - 3, Math.min(infoW + 8, 196), infoLh * infoRows + 4, 0xC0081028);
        int iy = hy;
        f.draw(c, Ui.clip(f, sysName, 188), 8, iy, Ui.GREY);
        iy += infoLh;
        f.beginBlock(econLines);
        for (String l : econLines) {
            f.draw(c, l, 8, iy, Ui.GREY);
            iy += infoLh;
        }
        f.endBlock();
        f.beginBlock(wantsLines);
        for (String l : wantsLines) {
            f.draw(c, l, 8, iy, 0xFF80FF80);
            iy += infoLh;
        }
        f.endBlock();
        // Menu panel.
        int px = 206;
        int py = 6;
        int pw = g.width - px - 6;
        int ph = g.height - 12;
        Ui.panel(c, px, py, pw, ph);
        // Six tabs in two rows of three equal cells: in one row the native font's labels touched each other and
        // the panel's edge.
        String[] tabLabels = new String[tabKeys.length];
        int maxTabH = f.height();
        for (int i = 0; i < tabKeys.length; i++) {
            tabLabels[i] = g.t(tabKeys[i]);
            maxTabH = Math.max(maxTabH, f.textHeight(tabLabels[i]));
        }
        int tabH = Math.max(11, maxTabH + 2);
        int[][] cells = tabCells(px, py, pw, tabH);
        for (int i = 0; i < tabKeys.length; i++) {
            int[] r = cells[i];
            if (i == tab) {
                Ui.focus(c, r[0], r[1], r[2], r[3], g.ticks);
            }
            int th = f.textHeight(tabLabels[i]);
            int ty = r[1] + Math.max(1, (r[3] - th) / 2);
            f.centre(c, Ui.clip(f, tabLabels[i], r[2] - 4), r[0] + r[2] / 2, ty, i == tab ? Ui.WHITE : Ui.DIM);
        }
        int ruleY = cells[cells.length - 1][1] + tabH + 3;
        Ui.rule(c, px + 4, ruleY, pw - 8);
        int ly = ruleY + 5;
        switch (tab) {
            case 0 -> drawSell(g, c, px, ly, pw);
            case 1 -> drawBuy(g, c, px, ly, pw);
            case 2 -> drawTech(g, c, px, ly, pw);
            case 3 -> drawMissions(g, c, px, ly, pw);
            case 4 -> drawServices(g, c, px, ly, pw);
            default -> {
                f.centre(c, g.t("station.leave.confirm"), px + pw / 2, ly + 40, Ui.WHITE);
                if (!f.isNative()) {
                    f.centre(c, g.t("station.leave.back_hint"), px + pw / 2, ly + 54, Ui.DIM);
                }
            }
        }
        // Rings and Chaos Shards, marked as on the surface HUD (a ring and a shard) when the words no longer fit
        // beside large balances: a million rings used to print over the shard count.
        String rings = g.t("station.rings", Map.of("rings", Ui.num(p.rings)));
        String shards = g.t("station.shards", Map.of("shards", Ui.num(p.shards)));
        int barTextH = Math.max(f.textHeight(rings), f.textHeight(shards));
        int barH = Math.max(16, barTextH + 4);
        int barY = g.height - 6 - barH;
        Ui.panel(c, 6, barY, 194, barH, 0xE0081020);
        int fy = barY + Math.max(2, (barH - barTextH) / 2);
        if (f.width(rings) + f.width(shards) + 10 <= 184) {
            f.draw(c, rings, 11, fy, Ui.GOLD);
            f.right(c, shards, 195, fy, 0xFF80FFE0);
        } else {
            SceneSprite ring = g.art.frame("ring", (int) ((g.ticks / 8) % 4));
            if (ring != null) {
                c.draw(ring, 15, fy + 3, SceneDraw.plain());
            }
            f.draw(c, Ui.num(p.rings), 25, fy, Ui.GOLD);
            String count = Ui.num(p.shards);
            int sx = 195 - f.width(count) - 9;
            c.fill(sx, fy, 5, 5, 0xFF80FFE0);
            c.fill(sx + 1, fy - 1, 3, 7, 0xFF80FFE0);
            f.right(c, count, 195, fy, 0xFF80FFE0);
        }
    }

    /** Each tab's cell as {x, y, w, h}: three equal columns with {@link Ui#TAB_GAP} between, in two rows. */
    static int[][] tabCells(int px, int py, int pw) {
        return tabCells(px, py, pw, 11);
    }

    static int[][] tabCells(int px, int py, int pw, int tabH) {
        int inner = pw - 12;
        int cw = (inner - Ui.TAB_GAP * (TAB_COLUMNS - 1)) / TAB_COLUMNS;
        int rowStep = tabH + 2;
        int[][] cells = new int[6][];
        for (int i = 0; i < cells.length; i++) {
            int col = i % TAB_COLUMNS;
            int x = px + 6 + col * (cw + Ui.TAB_GAP);
            // The last column takes the odd pixel, so the row ends exactly on the panel's inner edge.
            int w = col == TAB_COLUMNS - 1 ? px + 6 + inner - x : cw;
            cells[i] = new int[] {x, py + 5 + (i / TAB_COLUMNS) * rowStep, w, tabH};
        }
        return cells;
    }

    private void cursor(Game g, SceneCanvas c, int i, int x, int y, int w, int rowH) {
        if (i == row) {
            Ui.selection(c, x, y - 1, w, rowH, g.ticks);
        }
    }

    /** Where the panel's lettering ends. */
    private static final int BOTTOM = 212;

    /** Text at the foot of the panel, ending at {@code bottom} and wrapped to the panel; returns its top. */
    private static int drawFoot(Game g, SceneCanvas c, String text, int px, int bottom, int pw, int colour) {
        Font f = g.font;
        List<String> lines = Ui.wrap(f, text, pw - 12, g.langTag());
        int lh = f.lineHeight(lines);
        int y = bottom - lines.size() * lh;
        drawLines(f, c, lines, px + 8, y, lh, colour);
        return y;
    }

    private void drawSell(Game g, SceneCanvas c, int px, int y, int pw) {
        Font f = g.font;
        List<Integer> list = sellable(g);
        if (list.isEmpty()) {
            List<String> lines = Ui.wrap(f, g.t("station.sell.empty"), pw - 16, g.langTag());
            int lh = f.lineHeight(lines);
            f.beginBlock(lines);
            for (int i = 0; i < lines.size(); i++) {
                f.draw(c, lines.get(i), px + 8, y + i * lh, Ui.GREY);
            }
            f.endBlock();
            return;
        }
        int foot = drawFoot(g, c, g.t("station.sell.hint"), px, BOTTOM, pw, Ui.DIM);
        int step = f.rowHeight(g.catalog.name(g.messages(), list.get(0)));
        int maxVis = Math.max(1, (foot - 4 - y) / step);
        int start = Math.max(0, Math.min(scroll, Math.max(0, list.size() - maxVis)));
        if (row >= start + maxVis) start = row - maxVis + 1;
        for (int i = start; i < Math.min(list.size(), start + maxVis); i++) {
            int id = list.get(i);
            int ry = y + (i - start) * step;
            cursor(g, c, i, px + 4, ry, pw - 8, step - 1);
            Catalog.Item item = g.catalog.item(id);
            c.fill(px + 8, ry + 1, 5, 5, item.colour());
            String offer = g.player.available(id) + "x" + price(g, id, true);
            String name = Ui.clip(f, g.catalog.name(g.messages(), id), pw - 6 - f.width(offer) - 6 - 16);
            f.draw(c, name, px + 16, f.level(name, ry), id == system.demand ? 0xFF80FF80 : Ui.WHITE);
            f.right(c, offer, px + pw - 6, ry, Ui.GOLD);
        }
        Ui.more(c, px + pw - 1, y - 4, foot - 2, start > 0, start + maxVis < list.size());
    }

    private void drawBuy(Game g, SceneCanvas c, int px, int y, int pw) {
        Font f = g.font;
        int foot = drawFoot(g, c, g.t("station.buy.hint"), px, BOTTOM, pw, Ui.DIM);
        int step = f.rowHeight(g.catalog.name(g.messages(), stock.get(0)));
        int maxVis = Math.max(1, (foot - 4 - y) / step);
        int start = Math.max(0, Math.min(scroll, Math.max(0, stock.size() - maxVis)));
        if (row >= start + maxVis) start = row - maxVis + 1;
        for (int i = start; i < Math.min(stock.size(), start + maxVis); i++) {
            int id = stock.get(i);
            int ry = y + (i - start) * step;
            cursor(g, c, i, px + 4, ry, pw - 8, step - 1);
            Catalog.Item item = g.catalog.item(id);
            c.fill(px + 8, ry + 1, 5, 5, item.colour());
            String cost = Ui.num(price(g, id, false));
            String name = Ui.clip(f, g.catalog.name(g.messages(), id), pw - 6 - f.width(cost) - 6 - 16);
            f.draw(c, name, px + 16, f.level(name, ry), Ui.WHITE);
            f.right(c, cost, px + pw - 6, ry, Ui.GOLD);
        }
        Ui.more(c, px + pw - 1, y - 4, foot - 2, start > 0, start + maxVis < stock.size());
    }

    private void drawTech(Game g, SceneCanvas c, int px, int y, int pw) {
        Font f = g.font;
        Player p = g.player;
        var m = g.messages();
        Catalog.Tech chosen = g.catalog.tech(row);
        int level = p.level(row);
        String costLine;
        int costCol;
        if (level < chosen.max()) {
            int next = level + 1;
            boolean ok = p.shards >= chosen.shards() * next && p.cargo.has(chosen.material(), chosen.count() * next);
            costLine = g.t("station.tech.cost", Map.of(
                    "shards", chosen.shards() * next,
                    "count", chosen.count() * next,
                    "code", g.catalog.item(chosen.material()).code()));
            costCol = ok ? 0xFF80FF80 : 0xFFFF8080;
        } else {
            costLine = g.t("station.tech.max_level");
            costCol = Ui.CYAN;
        }
        int foot = drawFoot(g, c, costLine, px, BOTTOM, pw, costCol);
        foot = drawFoot(g, c, g.catalog.techInfo(m, row), px, foot, pw, Ui.GREY);
        int step = f.rowHeight(g.catalog.techName(m, 0));
        int maxVis = Math.max(1, (foot - 4 - y) / step);
        int start = Math.max(0, Math.min(scroll, Math.max(0, Catalog.TECH_COUNT - maxVis)));
        if (row >= start + maxVis) start = row - maxVis + 1;
        for (int i = start; i < Math.min(Catalog.TECH_COUNT, start + maxVis); i++) {
            Catalog.Tech t = g.catalog.tech(i);
            int ry = y + (i - start) * step;
            cursor(g, c, i, px + 4, ry, pw - 8, step - 1);
            int lvl = p.level(i);
            String name = Ui.clip(f, g.catalog.techName(m, i), pw - 8 - t.max() * 6 - 6 - 8);
            f.draw(c, name, px + 8, f.level(name, ry), lvl >= t.max() ? Ui.CYAN : Ui.WHITE);
            for (int k = 0; k < t.max(); k++) {
                c.fill(px + pw - 8 - (t.max() - k) * 6, ry + 1, 4, 5, k < lvl ? Ui.CYAN : 0xFF303850);
            }
        }
        Ui.more(c, px + pw - 1, y - 4, foot - 2, start > 0, start + maxVis < Catalog.TECH_COUNT);
    }

    private void drawMissions(Game g, SceneCanvas c, int px, int y, int pw) {
        Font f = g.font;
        Player p = g.player;
        String activeText;
        int activeCol;
        long[] active = Missions.active(p);
        if (active == null) {
            activeText = g.t("station.jobs.none");
            activeCol = row == 0 ? Ui.WHITE : Ui.DIM;
        } else {
            boolean done = Missions.complete(g, active);
            activeText = done ? g.t("station.jobs.hand_in")
                    : g.t("station.jobs.active", Map.of("done", Missions.progress(g, active), "total", (int) active[2]));
            activeCol = done ? 0xFF80FF80 : Ui.GOLD;
        }
        int actH = Math.max(10, f.lineHeight(activeText));
        cursor(g, c, 0, px + 4, y, pw - 8, actH);
        f.draw(c, activeText, px + 8, y, activeCol);
        int ly = y + actH + 4;
        // Offers that do not all fit scroll by whole offers, far enough to show the chosen one.
        List<List<String>> jobs = new ArrayList<>();
        List<List<String>> pay = new ArrayList<>();
        int[] heights = new int[offers.size()];
        for (int i = 0; i < offers.size(); i++) {
            jobs.add(Ui.wrap(f, Missions.describe(g, offers.get(i)), pw - 16, g.langTag()));
            pay.add(Ui.wrap(f, Missions.reward(g, offers.get(i)), pw - 12, g.langTag()));
            heights[i] = jobs.get(i).size() * Math.max(9, f.lineHeight(jobs.get(i)))
                    + pay.get(i).size() * f.lineHeight(pay.get(i));
        }
        int first = 0;
        for (int need = 0, i = row - 1; i >= 0; i--) {
            need += heights[i] + 3;
            if (ly + need - 3 > BOTTOM && i < row - 1) {
                first = i + 1;
                break;
            }
        }
        int top = ly;
        int last = first;
        while (last < offers.size() && (last == first || ly + heights[last] <= BOTTOM + 2)) {
            int lh = Math.max(9, f.lineHeight(jobs.get(last)));
            cursor(g, c, last + 1, px + 4, ly, pw - 8, lh);
            ly = drawLines(f, c, jobs.get(last), px + 8, ly, lh, Ui.WHITE);
            ly = drawLines(f, c, pay.get(last), px + 8, ly, f.lineHeight(pay.get(last)), Ui.GOLD) + 3;
            last++;
        }
        Ui.more(c, px + pw - 1, top - 4, BOTTOM + 2, first > 0, last < offers.size());
    }

    /** Draws one block of lines in one lettering; returns the y below it. */
    private static int drawLines(Font f, SceneCanvas c, List<String> lines, int x, int y, int pitch, int colour) {
        f.beginBlock(lines);
        for (String line : lines) {
            f.draw(c, line, x, y, colour);
            y += pitch;
        }
        f.endBlock();
        return y;
    }

    private void drawServices(Game g, SceneCanvas c, int px, int y, int pw) {
        Font f = g.font;
        Player p = g.player;
        String[] names = {
                g.t("station.service.repair_hull"),
                g.t("station.service.fill_launch"),
                g.t("station.service.shield_life"),
                g.t("station.service.sell_valuables")
        };
        String[] costs = {
                Ui.num(repairCost(p)),
                Ui.num(Math.round((100 - p.launchFuel) * 18)),
                g.t("station.service.free"),
                ""
        };
        String[] bars = {g.t("station.service.bar_hull"), g.t("station.service.bar_launch")};
        float[] full = {p.hull / p.maxHull(), p.launchFuel / 100f};
        int[] colours = {0xFFFF6040, 0xFFFF9020};
        int step = Math.max(14, f.lineHeight(names[0]) + 3);
        int barStep = 8 + Math.max(10, f.lineHeight(bars[0]));
        // A script too tall for four rows and two labelled bars puts each bar beside its label.
        boolean beside = y + names.length * step + 2 * barStep > BOTTOM + 6;
        if (beside) {
            step = Math.min(step, (BOTTOM - y) / (names.length + bars.length));
        }
        for (int i = 0; i < names.length; i++) {
            int ry = y + i * step;
            cursor(g, c, i, px + 4, ry, pw - 8, step - 2);
            f.draw(c, Ui.clip(f, names[i], pw - 20 - f.width(costs[i])), px + 8, ry, Ui.WHITE);
            f.right(c, costs[i], px + pw - 6, ry, Ui.GOLD);
        }
        int barY = y + names.length * step;
        if (beside) {
            int labels = Math.max(f.width(bars[0]), f.width(bars[1])) + 8;
            for (int i = 0; i < bars.length; i++) {
                f.draw(c, bars[i], px + 8, barY + i * step, Ui.GREY);
                Ui.bar(c, px + 8 + labels, barY + i * step + step / 2 - 2, pw - 16 - labels, 4, full[i], colours[i], false);
            }
            return;
        }
        for (int i = 0; i < bars.length; i++) {
            Ui.bar(c, px + 8, barY + 8 + i * barStep, pw - 16, 4, full[i], colours[i], false);
            f.draw(c, bars[i], px + 8, barY + 14 + i * barStep, Ui.GREY);
        }
    }
}
