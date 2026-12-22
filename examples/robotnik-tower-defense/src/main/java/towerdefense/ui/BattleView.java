package towerdefense.ui;

import com.openggf.mods.ModMessages;
import com.openggf.mods.scene.*;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import towerdefense.art.RomArt;
import towerdefense.core.*;

/** Fixed 400x224 battlefield and menus. All drawing reads state without advancing it. */
public final class BattleView {
    // Slay the Robotnik's Sonic 3 palette and compact font establish the visual vocabulary.
    public static final int WHITE = 0xFFEEEEEE, GOLD = 0xFFFFDA24, MUTED = 0xFF928CA0;
    /** The widest row of a wave tip centred at x 180 that ends before Robotnik's craft. */
    private static final int WAVE_TIP_ROOM = 340;
    private final Catalog.Prepared definitions;
    private final PixelFont font;
    private final RomArt art;

    public BattleView(PixelFont font, RomArt art) { this(font, art, new Catalog.Prepared()); }
    public BattleView(PixelFont font, RomArt art, Catalog.Prepared definitions) {
        this.font = font; this.art = art; this.definitions = java.util.Objects.requireNonNull(definitions);
    }

    private static String t(ModMessages m, String id) { return m != null ? m.text(id) : id; }
    private static String t(ModMessages m, String id, Map<String, ?> args) { return m != null ? m.text(id, args) : id; }
    private static String lang(ModMessages m) { return m != null ? m.languageTag() : "en"; }

    public boolean compactBottomBar(ModMessages m) {
        return font.ownFont(t(m, "action.help"))
                && font.ownFont(t(m, "action.sell"))
                && font.ownFont(t(m, "action.repair"))
                && font.ownFont(t(m, "action.bomb_ready"))
                && font.ownFont(t(m, "action.send_wave"));
    }

    public int shopPanelY(boolean compact) { return compact ? 184 : 176; }
    public int shopCardY(boolean compact) { return compact ? 186 : 178; }
    public int shopCardH(boolean compact) { return compact ? 27 : 25; }
    public int actionBarY(boolean compact) { return compact ? 215 : 205; }
    public int actionBarH(boolean compact) { return compact ? 9 : 17; }
    public int actionSlotX(boolean compact, int slot) {
        if (!compact) return slotX[slot];
        return switch (slot) {
            case 0 -> 3;
            case 1 -> 54;
            case 2 -> 133;
            case 3 -> 188;
            default -> 270;
        };
    }
    public int actionSlotW(boolean compact, int slot) {
        if (!compact) return slotW[slot];
        return switch (slot) {
            case 0 -> 44;
            case 1 -> 74;
            case 2 -> 50;
            case 3 -> 77;
            default -> 127;
        };
    }

    /** The action bar's slots outside the compact layout, sized by the labels last drawn. */
    private final int[] slotX = {3, 60, 143, 204, 291}, slotW = {54, 80, 58, 84, 106};
    /** Whether the labels need the gap after their key bracket: "[H]HELP" for "[H] HELP". */
    private boolean tightLabels;

    /** Shares the bar's width out by what each button's longest label needs. */
    private void layoutActions(SceneCanvas c, ModMessages m) {
        int[] need = {
                labelWidth(c, t(m, "action.help")),
                Math.max(labelWidth(c, t(m, "action.upgrade", Map.of("cost", 100))), labelWidth(c, t(m, "action.max_lv3"))),
                labelWidth(c, t(m, "action.sell")),
                labelWidth(c, t(m, "action.repair")),
                Math.max(labelWidth(c, t(m, "action.bomb_ready")), labelWidth(c, t(m, "action.bomb_cooldown", Map.of("seconds", 20))))};
        int total = 0, room = 394 - 4 * 3;
        for (int width : need) total += width;
        if (total > room && !tightLabels) {
            tightLabels = true;
            layoutActions(c, m);
            return;
        }
        int x = 3;
        for (int i = 0; i < need.length; i++) {
            slotX[i] = x;
            slotW[i] = total > room ? need[i] * room / total : need[i] + (room - total) / need.length;
            x += slotW[i] + 3;
        }
    }

    private String actionLabel(String label) { return tightLabels ? label.replace("] ", "]") : label; }
    private int labelWidth(SceneCanvas c, String label) { return font.width(c, actionLabel(label), 1); }

    public void background(SceneCanvas c, int ticks) {
        c.clear(0x172634);
        c.drawBackdrop(art.background, 0, 0, 400, 224, 20, 0, ticks);
        c.fill(0, 0, 400, 224, 0x55121B2B);
    }

    public void battlefield(SceneCanvas c, Battlefield b, int ticks, int site, int kind,
            String focus, int action, SceneMouse mouse, String message, ModMessages m) {
        background(c, ticks);
        panel(c, 0, 0, 400, 23);
        String doorLabel = t(m, "hud.door");
        font.text(c, doorLabel, 6, font.ownFont(doorLabel) ? 6 : 2, WHITE);
        int barX = Math.max(32, 10 + font.width(c, doorLabel, 1));
        int barW = Math.max(44, Math.min(70, 102 - barX));
        bar(c, barX, 5, barW, 7, b.doorHp(), Battlefield.DOOR_MAX, b.doorHp() > 70 ? 0xFF7EE5A4 : 0xFFFF7963);
        font.text(c, b.doorHp() + "/200", barX + 8, 15, WHITE);
        String scrapLabel = t(m, "hud.scrap", Map.of("scrap", b.scrap()));
        font.text(c, scrapLabel, Math.max(barX + barW + 8, 120), font.ownFont(scrapLabel) ? 7 : 3, GOLD, 2);
        String waveLabel = t(m, "hud.wave", Map.of("wave", b.wave(), "total", Catalog.WAVES));
        String pauseLabel = t(m, "hud.pause");
        int pauseW = font.width(c, pauseLabel, 1);
        int waveW = font.width(c, waveLabel, 1);
        if (font.ownFont(pauseLabel) && font.ownFont(waveLabel)) {
            font.text(c, waveLabel, Math.min(276, 392 - Math.max(pauseW, waveW) - 12), 5, WHITE);
            font.text(c, pauseLabel, Math.max(300, 396 - pauseW), 15, MUTED);
        } else {
            int pauseX = Math.max(300, 396 - pauseW);
            font.text(c, pauseLabel, pauseX, 3, MUTED);
            font.text(c, waveLabel, Math.max(210, pauseX - waveW - 10), 3, WHITE);
        }
        int previewWave = Math.min(Catalog.WAVES, Math.max(1, b.phase().equals(Battlefield.PREP) ? b.wave() + 1 : b.wave()));
        String waveName = t(m, "wave." + previewWave + ".name");
        String waveTip = t(m, "wave." + previewWave + ".tip");
        int nameH = font.lineHeight(c, waveName, 1);
        font.centered(c, waveName, 180, 27, GOLD, 1);
        int tipY = 27 + Math.max(10, nameH);
        for (String row : tipRows(c, waveTip, lang(m))) {
            font.centered(c, row, 180, tipY, WHITE, 1);
            tipY += font.pitch(c, row);
        }
        // Purpose-built gantries and door are original scene geometry, over ROM scenery.
        c.fill(0, 157, 349, 4, 0xFF576879);
        c.fill(0, 161, 349, 2, 0xFF162430);
        for (int x = 0; x < 348; x += 14) c.fill(x, 157, 7, 1, 0xFFC2D1D7);
        for (int x = 12; x < 330; x += 32) {
            c.fill(x, 87, 5, 1, 0x668DD1DC);
            c.fill(x + 4, 86, 2, 3, 0x668DD1DC);
        }
        door(c, b, ticks, m);
        Tower selected = b.tower(site);
        if (focus.equals("SHOP") || selected != null) {
            int range = selected == null ? definitions.defense(kind).range() : selected.range();
            dottedCircle(c, Battlefield.siteX(site), Battlefield.siteY(site) - 12, range, 0x5575CDE0);
        }
        for (int i = 0; i < Battlefield.SITES; i++) {
            int x = Battlefield.siteX(i), y = Battlefield.siteY(i);
            if (i >= 5) {
                c.fill(x - 13, y, 26, 4, 0xFF536B79);
                c.fill(x - 10, y + 4, 3, 38, 0x995B6E78);
                c.fill(x + 7, y + 4, 3, 38, 0x995B6E78);
            } else c.fill(x - 14, y - 2, 28, 5, 0xFF485C68);
            int color = i == site ? GOLD : 0xFF7895A3;
            frame(c, x - 17, y - 34, 34, 37, i == site ? 0xAAFFCE62 : 0x445F8D99);
            Tower tower = b.tower(i);
            if (tower == null) {
                font.centered(c, "+", x, y - 22, color, 2);
            } else {
                art.defense(c, tower.kind(), ticks, x, y - 2, 30, tower.jamTicks() > 0 ? 0xFF9C8FC8 : WHITE);
                for (int level = 0; level < tower.level(); level++) c.fill(x - 6 + level * 5, y, 3, 2, GOLD);
                if (tower.jamTicks() > 0) font.centered(c, t(m, "hud.jam"), x, y - 36, 0xFFFF9898, 1);
                if (tower.kind() == Catalog.ORBINAUT) {
                    for (int n = 0; n < 3; n++) {
                        double angle = ticks * 0.05 + n * Math.PI * 2 / 3;
                        c.fill(x + (int) (Math.cos(angle) * 14) - 2,
                                y - 15 + (int) (Math.sin(angle) * 9) - 2, 4, 4, 0xFF9FF4B8);
                    }
                }
            }
            font.text(c, Integer.toString(i + 1), x - 16, y - 33, color);
        }
        for (Flicky bird : b.birds()) bird(c, bird, ticks, m);
        for (Effect e : b.effects()) effect(c, e, ticks);
        String detail = selected != null && !focus.equals("SHOP")
                ? t(m, "detail.tower", Map.of(
                        "name", t(m, "defense." + selected.kind() + ".name"),
                        "level", selected.level(),
                        "damage", (int) selected.damage(),
                        "range", selected.range(),
                        "upgrade", b.upgradeCost(site),
                        "sell", b.sellValue(site)))
                : t(m, "defense." + kind + ".desc");
        boolean compact = compactBottomBar(m);
        tightLabels = false;
        if (!compact) layoutActions(c, m);
        int panelY = shopPanelY(compact), cardY = shopCardY(compact), cardH = shopCardH(compact);
        int actY = actionBarY(compact), actH = actionBarH(compact);
        boolean pointer = mouse.lastInputWasMouse();
        boolean inspecting = pointer && (mouse.over(0, cardY, 308, 224 - cardY) || mouse.over(312, actY, 85, actH));
        for (int i = 0; i < 6; i++) {
            if (pointer && mouse.over(3 + i * 51, cardY, 49, cardH)) detail = t(m, "defense." + i + ".desc");
        }
        if (pointer && mouse.over(actionSlotX(compact, 1), actY, actionSlotW(compact, 1), actH)) detail = selected == null ? t(m, "tip.select_upgrade")
                : selected.level() == 3 ? t(m, "tip.max_level")
                : t(m, "tip.upgrade_to", Map.of("level", selected.level() + 1, "cost", b.upgradeCost(site)));
        if (pointer && mouse.over(actionSlotX(compact, 2), actY, actionSlotW(compact, 2), actH)) detail = t(m, "tip.sell", Map.of("refund", b.sellValue(site)));
        if (pointer && mouse.over(actionSlotX(compact, 3), actY, actionSlotW(compact, 3), actH)) detail = t(m, "tip.repair");
        if (pointer && mouse.over(actionSlotX(compact, 4), actY, actionSlotW(compact, 4), actH)) detail = t(m, "tip.bomb");
        boolean showDetail = message.isEmpty() || inspecting;
        String strip = showDetail ? detail : message;
        int stripH = font.ownFont(strip) ? 8 : Math.min(18, Math.max(12, font.lineHeight(c, strip, 1)));
        int stripY = panelY - stripH;
        c.fill(0, stripY, 400, stripH, 0xF00A1028);
        font.centered(c, strip, 200, font.ownFont(strip) ? stripY + 1 : stripY, showDetail ? WHITE : GOLD, 1);
        shop(c, b, site, kind, focus, action, mouse, m, compact);
    }

    private String tip = "";
    private List<String> tipRows = List.of();

    /** The rows of a wave's tip: one where it fits, else as many as it needs, about equally wide. */
    private List<String> tipRows(SceneCanvas c, String text, String languageTag) {
        if (!text.equals(tip)) {
            int width = WAVE_TIP_ROOM;
            List<String> rows = font.wrap(c, text, width, 1, languageTag), narrower = rows;
            while (rows.size() > 1 && narrower.size() == rows.size()) {
                rows = narrower;
                narrower = font.wrap(c, text, width -= 8, 1, languageTag);
            }
            tip = text;
            tipRows = rows;
        }
        return tipRows;
    }

    private void door(SceneCanvas c, Battlefield b, int ticks, ModMessages m) {
        c.fill(349, 65, 49, 111, 0xFF223544);
        frame(c, 348, 65, 50, 111, 0xFF86A5B5);
        c.fill(354, 117, 39, 49, 0xFF091922);
        for (int y = 118; y < 160; y += 7) c.fill(355, y, 37, 3, 0xFF4C697B);
        for (int y = 65; y < 175; y += 12) {
            c.fill(350, y, 3, 5, GOLD);
            c.fill(394, y + 6, 3, 5, GOLD);
        }
        art.capsule(c, 373, 95);
        font.centered(c, t(m, "door.hq"), 373, 110, GOLD, 1);
        String label = t(m, "hud.door");
        int height = font.lineHeight(c, label, 1), edge = PixelFont.edge(height);
        font.centered(c, label, 373, edge == 0 ? 150 : 158 - height + edge, WHITE, 1);     // clear of the strip below
        bar(c, 357, 168, 34, 3, b.doorHp(), 200, 0xFF8BF1AC);
        art.robotnik(c, 373, 57 + (float) Math.sin(ticks * 0.045) * 2, b.doorHp() < 70, 0.6f);
    }

    private void bird(SceneCanvas c, Flicky bird, int ticks, ModMessages m) {
        int x = (int) bird.x(), y = (int) bird.y();
        if (bird.kind() == Catalog.ORGANISER) dottedCircle(c, x, y, 56, 0x33FF9D9D);
        int color = Catalog.birdColor(bird.kind());
        art.flicky(c, ticks + bird.id() * 3, x, y + (bird.flying() ? (float) Math.sin((ticks + bird.id() * 9) * 0.06) * 3 : 0),
                color, bird.flashing(), 1.0f);
        if (bird.kind() == Catalog.PICKETER || bird.kind() == Catalog.ORGANISER) {
            c.fill(x - 3, y - 23, 1, 15, 0xFFD7B387);
            String slogan = t(m, bird.kind() == Catalog.ORGANISER ? "slogan.union" : "slogan.pay");
            int signWidth = font.width(c, slogan, 1) + 4;
            int signHeight = font.ownFont(slogan) ? 8 : Math.min(18, font.lineHeight(c, slogan, 1));
            c.fill(x - signWidth / 2, y - 16 - signHeight, signWidth, signHeight,
                    bird.kind() == Catalog.ORGANISER ? 0xFFCE4545 : 0xFFEAD29E);
            font.text(c, slogan, x - signWidth / 2 + 2, y - 15 - signHeight, 0xFF272535);
        } else if (bird.kind() == Catalog.SHIELD) {
            c.fill(x + 5, y - 9, 5, 13, 0xFFCEDAE1);
            c.fill(x + 8, y - 7, 2, 9, 0xFF7193A5);
        } else if (bird.kind() == Catalog.COURIER) {
            c.fill(x - 6, y - 9, 10, 2, 0xFFFFCE62);
            c.fill(x - 9, y - 8, 3, 3, 0xFFFFCE62);
        } else if (bird.kind() == Catalog.SABOTEUR) {
            c.fill(x + 4, y - 15, 2, 10, 0xFF8BF1AC);
            c.fill(x + 1, y - 16, 8, 2, 0xFF8BF1AC);
        }
        if (bird.hp() < bird.maxHp()) bar(c, x - 8, y + 9, 16, 2, bird.hp(), bird.maxHp(), 0xFF83EFC0);
        if (bird.slowed()) c.fill(x - 7, y + 7, 14, 1, 0xFF8BF1AC);
    }

    private void effect(SceneCanvas c, Effect e, int ticks) {
        int x = (int) e.x(), y = (int) e.y();
        switch (e.type()) {
            case "shot", "jam" -> {
                for (int i = 0; i <= 12; i++) {
                    double p = i / 12.0;
                    c.fill((int) (x + (e.toX() - x) * p), (int) (y + (e.toY() - y) * p), 2, 2, e.color());
                }
            }
            case "burst" -> dottedCircle(c, x, y, (int) (e.toX() * (1 - e.remaining())), e.color());
            case "bomb" -> {
                dottedCircle(c, x, y, e.age() * 10, GOLD);
                if (e.age() < 20) art.explosion(c, e.age(), x - 15, y);
            }
            case "retreat" -> art.flicky(c, ticks, x - e.age() * 2, y - e.age(), e.color(), false, 1);
            case "peck" -> c.fill(x - 3, y - 6, 5, 12, e.color());
            default -> { }
        }
    }

    private void shop(SceneCanvas c, Battlefield b, int site, int kind, String focus, int action,
            SceneMouse mouse, ModMessages m, boolean compact) {
        int panelY = shopPanelY(compact), cardY = shopCardY(compact), cardH = shopCardH(compact);
        int actY = actionBarY(compact), actH = actionBarH(compact);
        panel(c, 0, panelY, 400, 224 - panelY);
        for (int i = 0; i < 6; i++) {
            int x = 3 + i * 51;
            boolean active = i == kind && focus.equals("SHOP");
            boolean hover = mouse.lastInputWasMouse() && mouse.over(x, cardY, 49, cardH);
            gradient(c, x, cardY, 49, cardH, active || hover ? 0xFF3C6CDA : 0xFF24489C,
                    active || hover ? 0xFF1C3C90 : 0xFF14285C);
            frame(c, x, cardY, 49, cardH, active ? GOLD : 0xFF6C90DA);
            String name = t(m, "defense." + i + ".short");
            c.clip(x + 1, cardY, 47, cardH - 1);
            font.centered(c, name, x + 24, font.ownFont(name) ? cardY + 3 : cardY - 1, definitions.defense(i).color(), 1);
            art.defense(c, i, b.ticks(), x + 12, cardY + cardH - 1, 15, WHITE);
            font.text(c, "$" + definitions.defense(i).cost(), x + 24, cardY + cardH - 10,
                    b.scrap() >= definitions.defense(i).cost() ? GOLD : MUTED);
            c.unclip();
        }
        boolean waveSelected = focus.equals("ACTIONS") && action == 4;
        gradient(c, 312, cardY, 85, cardH, waveSelected ? 0xFF3C6CDA : 0xFF24489C,
                waveSelected ? 0xFF1C3C90 : 0xFF14285C);
        frame(c, 312, cardY, 85, cardH, waveSelected ? GOLD : 0xFF6C90DA);
        String sendLabel = t(m, "action.send_wave");
        String waveSub = b.phase().equals(Battlefield.PREP)
                ? "[E] " + (b.wave() + 1) + "/" + Catalog.WAVES
                : t(m, "action.left", Map.of("count", b.remainingSpawns() + b.birds().size()));
        c.clip(313, cardY, 83, cardH - 1);
        int subH = font.lineHeight(c, waveSub, 1);
        if (subH > 14) {
            // Two lines of a tall script do not fit: a wave under way shows how many are left.
            font.centered(c, waveSub, 354, cardY + (cardH - subH) / 2, WHITE, 1);
        } else {
            font.centered(c, sendLabel, 354, font.ownFont(sendLabel) ? cardY + 4 : cardY - 2,
                    b.phase().equals(Battlefield.PREP) ? GOLD : MUTED, 1);
            font.centered(c, waveSub, 354, font.ownFont(waveSub) ? cardY + cardH - 8 : cardY + cardH - 13, WHITE, 1);
        }
        c.unclip();
        Tower selected = b.tower(site);
        int upgrade = b.upgradeCost(site);
        action(c, t(m, "action.help"), actionSlotX(compact, 0), actionSlotW(compact, 0), actY, actH,
                action == 5 && focus.equals("ACTIONS"), true);
        action(c, selected != null && selected.level() == 3
                ? t(m, "action.max_lv3")
                : t(m, "action.upgrade", Map.of("cost", upgrade)),
                actionSlotX(compact, 1), actionSlotW(compact, 1), actY, actH,
                action == 0 && focus.equals("ACTIONS"), upgrade > 0 && b.scrap() >= upgrade);
        action(c, t(m, "action.sell"), actionSlotX(compact, 2), actionSlotW(compact, 2), actY, actH,
                action == 1 && focus.equals("ACTIONS"), selected != null);
        action(c, t(m, "action.repair"), actionSlotX(compact, 3), actionSlotW(compact, 3), actY, actH,
                action == 2 && focus.equals("ACTIONS"),
                b.phase().equals(Battlefield.PREP) && b.doorHp() < 200 && b.scrap() >= 25);
        String bombLabel = b.bombCooldown() == 0
                ? t(m, "action.bomb_ready")
                : t(m, "action.bomb_cooldown", Map.of("seconds", (b.bombCooldown() + 59) / 60));
        action(c, bombLabel,
                actionSlotX(compact, 4), actionSlotW(compact, 4), actY, actH,
                action == 3 && focus.equals("ACTIONS"), b.phase().equals(Battlefield.WAVE) && b.bombCooldown() == 0);
    }

    private void action(SceneCanvas c, String label, int x, int width, int top, int height,
            boolean active, boolean enabled) {
        label = actionLabel(label);
        boolean own = font.ownFont(label);
        c.fill(x, top, width, height, active ? 0xFF243C90 : 0xFF102048);
        c.clip(x, top, width, height);
        int lh = font.lineHeight(c, label, 1);
        int ty = own ? top + (height - 5) / 2 : top + (height - lh) / 2;
        font.centered(c, label, x + width / 2, ty, enabled ? active ? GOLD : WHITE : MUTED, 1);
        c.unclip();
    }

    /** Width of the title's three buttons, which are centred and follow their widest label. */
    private int titleMenuW = 176;
    public int titleMenuWidth() { return titleMenuW; }

    public void title(SceneCanvas c, Records records, int cursor, int ticks, ModMessages m) {
        background(c, ticks);
        panel(c, 26, 21, 348, 108);
        logo(c, "ROBOTNIK", 183, 28, 4, ticks);
        String subtitle = t(m, "title.subtitle");
        font.centered(c, subtitle, 183, font.ownFont(subtitle) ? 61 : 58, WHITE, 3);
        c.fill(64, 90, 232, 18, 0xFFAD3B3E);
        String slogan = t(m, "title.slogan");
        font.centered(c, slogan, 180, font.ownFont(slogan) ? 95 : 91, WHITE, 2);
        art.robotnik(c, 338, 77, false, 1);
        for (int i = 0; i < 4; i++) {
            art.flicky(c, ticks + i * 9, 42 + i * 16, 151 + (i % 2) * 13, WHITE, false, 1.1f);
        }
        String tagline = t(m, "title.tagline");
        font.centered(c, tagline, 200, font.ownFont(tagline) ? 118 : 112, WHITE, 1);
        String start = t(m, "title.start"), help = t(m, "title.help"), play = t(m, "title.play_s3k");
        titleMenuW = Math.max(176, 10 + Math.max(font.width(c, start, 1), Math.max(font.width(c, help, 1), font.width(c, play, 1))));
        int menuX = 200 - titleMenuW / 2;
        button(c, start, menuX, 139, titleMenuW, 18, cursor == 0, GOLD);
        button(c, help, menuX, 162, titleMenuW, 14, cursor == 1, WHITE);
        button(c, play, menuX, 181, titleMenuW, 14, cursor == 2, WHITE);
        String stats = t(m, "title.stats", Map.of(
                "score", records.bestScore(), "wave", records.bestWave(), "wins", records.wins()));
        String controls = t(m, "title.controls");
        int statsEdge = PixelFont.edge(font.lineHeight(c, stats, 1)), controlsH = font.lineHeight(c, controls, 1);
        int statsY = font.ownFont(stats) ? 206 : 198 - 2 * statsEdge;
        font.centered(c, stats, 200, statsY, GOLD, 1);
        int ctrlY = font.ownFont(controls) ? 216
                : Math.min(225 - controlsH + PixelFont.edge(controlsH), statsY + font.pitch(c, stats));
        font.centered(c, controls, 200, ctrlY, MUTED, 1);
    }

    /** Draws the paginated help overlay and returns the current total page count for this locale. */
    public int help(SceneCanvas c, int ticks, int page, ModMessages m) {
        background(c, ticks);
        panel(c, 16, 10, 368, 206);
        String languageTag = lang(m);
        List<List<String>> rulePages = paginateRuleLines(c, m, languageTag);
        List<List<HelpEntry>> machinePages = paginateMachines(c, m, languageTag);
        int totalPages = rulePages.size() + machinePages.size();
        int current = Math.floorMod(page, totalPages);
        boolean machinesPage = current >= rulePages.size();
        String heading = t(m, machinesPage ? "help.machines.heading" : "help.rules.heading");
        font.centered(c, heading, 200, font.ownFont(heading) ? 20 : 16, GOLD, 2);
        if (!machinesPage) {
            int y = 42;
            for (String line : rulePages.get(current)) {
                font.text(c, line, 26, y, WHITE);
                y += Math.max(11, font.lineHeight(c, line, 1) + 1);
            }
        } else {
            List<HelpEntry> entries = machinePages.get(current - rulePages.size());
            int notes = 0;
            for (HelpEntry entry : entries) if (entry.machine() < 0) notes += entry.height();
            int y = HELP_TOP;
            boolean noted = false;
            for (HelpEntry entry : entries) {
                if (entry.machine() >= 0) {
                    art.defense(c, entry.machine(), ticks, 40, y + 12, 16, WHITE);
                    int row = y - PixelFont.edge(font.lineHeight(c, entry.name(), 1));
                    font.text(c, entry.name(), 58, row, entry.color());
                    row += font.pitch(c, entry.name());
                    for (String line : entry.lines()) {
                        font.text(c, line, 58, row, WHITE);
                        row += font.pitch(c, line);
                    }
                } else {
                    // The notes stand at the foot of the machines.
                    if (!noted) y = Math.max(y, HELP_TOP + HELP_ROOM - notes);
                    noted = true;
                    int row = y - PixelFont.edge(font.lineHeight(c, entry.lines().getFirst(), 1));
                    for (String line : entry.lines()) {
                        font.centered(c, line, 200, row, entry.color(), 1);
                        row += font.pitch(c, line);
                    }
                }
                y += entry.height();
            }
        }
        String footer = t(m, "help.footer", Map.of("page", current + 1, "total", totalPages));
        font.centered(c, footer, 200, font.ownFont(footer) ? 203 : 199, GOLD, 1);
        return totalPages;
    }

    private static final int HELP_TOP = 40, HELP_ROOM = 154;

    /** One machine with its description, or ({@code machine} -1) a note on a special bird. */
    private record HelpEntry(int machine, String name, List<String> lines, int color, int height) { }

    private List<List<HelpEntry>> paginateMachines(SceneCanvas c, ModMessages m, String languageTag) {
        List<String> names = new ArrayList<>(), texts = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            names.add(t(m, "help.machine_header", Map.of(
                    "name", t(m, "defense." + i + ".name"), "cost", definitions.defense(i).cost())));
            texts.add(t(m, "defense." + i + ".desc"));
        }
        texts.add(t(m, "help.enemy.organisers"));
        texts.add(t(m, "help.enemy.saboteurs"));
        boolean own = true;
        for (String text : names) own &= font.ownFont(text);
        for (String text : texts) own &= font.ownFont(text);
        List<HelpEntry> entries = new ArrayList<>();
        for (int i = 0; i < texts.size(); i++) {
            boolean machine = i < names.size();
            String text = own ? texts.get(i) : font.host(texts.get(i));
            String name = !machine ? "" : own ? names.get(i) : font.host(names.get(i));
            List<String> lines = font.wrap(c, text, machine ? 318 : 344, 1, languageTag);
            int height = machine ? font.pitch(c, name) + 2 : 1;
            for (String line : lines) height += font.pitch(c, line);
            entries.add(new HelpEntry(machine ? i : -1, name, lines,
                    machine ? definitions.defense(i).color() : i == 6 ? 0xFFFF9C9C : 0xFFAEEC90,
                    machine ? Math.max(21, height) : height));
        }
        List<List<HelpEntry>> pages = new ArrayList<>();
        int used = 0;
        for (HelpEntry entry : entries) {
            if (pages.isEmpty() || used + entry.height() > HELP_ROOM) {
                pages.add(new ArrayList<>());
                used = 0;
            }
            pages.getLast().add(entry);
            used += entry.height();
        }
        return pages;
    }

    private List<List<String>> paginateRuleLines(SceneCanvas c, ModMessages m, String languageTag) {
        List<String> wrapped = new ArrayList<>();
        for (int i = 1; i <= 13; i++) {
            String raw = t(m, "help.rule." + i);
            wrapped.addAll(font.wrap(c, raw, 344, 1, languageTag));
        }
        List<List<String>> pages = new ArrayList<>();
        List<String> pageLines = new ArrayList<>();
        int used = 0;
        int budget = 152;
        for (String line : wrapped) {
            int h = Math.max(11, font.lineHeight(c, line, 1) + 1);
            if (!pageLines.isEmpty() && used + h > budget) {
                pages.add(pageLines);
                pageLines = new ArrayList<>();
                used = 0;
            }
            pageLines.add(line);
            used += h;
        }
        if (!pageLines.isEmpty()) pages.add(pageLines);
        return pages;
    }

    public void pause(SceneCanvas c, int cursor, ModMessages m) {
        c.fill(0, 23, 400, 153, 0xB8101722);
        panel(c, 92, 66, 216, 98);
        frame(c, 92, 66, 216, 98, GOLD);
        String heading = t(m, "pause.heading");
        font.centered(c, heading, 200, font.ownFont(heading) ? 75 : 72, GOLD, 2);
        button(c, t(m, "pause.resume"), 112, 97, 176, 15, cursor == 0, WHITE);
        button(c, t(m, "pause.restart"), 112, 117, 176, 15, cursor == 1, WHITE);
        button(c, t(m, "pause.title"), 112, 137, 176, 15, cursor == 2, WHITE);
    }

    public void result(SceneCanvas c, Battlefield b, int ticks, ModMessages m) {
        background(c, ticks);
        boolean won = b.phase().equals(Battlefield.WON);
        panel(c, 28, 26, 344, 174);
        frame(c, 28, 26, 344, 174, won ? GOLD : 0xFFFF9980);
        String heading = t(m, won ? "result.won.heading" : "result.lost.heading");
        font.centered(c, heading, 200, font.ownFont(heading) ? 41 : 36, won ? GOLD : 0xFFFF9980, 3);
        art.robotnik(c, 200, 95 + (float) Math.sin(ticks * 0.045) * 3, !won, 1.0f);
        String quote = t(m, won ? "result.won.quote" : "result.lost.quote");
        List<String> quoteLines = font.wrap(c, quote, 332, 1, lang(m));
        int quoteY = (font.ownFont(quote) ? 124 : 120) - (quoteLines.size() - 1) * 9;
        for (String line : quoteLines) {
            font.centered(c, line, 200, quoteY, WHITE, 1);
            quoteY += font.pitch(c, line);
        }
        String scoreLine = t(m, "result.score_wave", Map.of("score", b.score(), "wave", b.wave(), "total", Catalog.WAVES));
        font.centered(c, scoreLine, 200, font.ownFont(scoreLine) ? 142 : 138, GOLD, 2);
        String killsLine = t(m, "result.repelled_door", Map.of("kills", b.kills(), "hp", b.doorHp()));
        font.centered(c, killsLine, 200, font.ownFont(killsLine) ? 160 : 156, WHITE, 1);
        button(c, t(m, "result.controls"), 46, 176, 308, 16, true, GOLD);
    }

    private void button(SceneCanvas c, String label, int x, int y, int w, int h, boolean active, int color) {
        gradient(c, x + 1, y + 1, w - 2, h - 2, active ? 0xFF3C6CDA : 0xFF24489C,
                active ? 0xFF1C3C90 : 0xFF14285C);
        frame(c, x, y, w, h, active ? GOLD : 0xFF6C90DA);
        int ty = font.ownFont(label) ? y + Math.max(2, (h - 5) / 2) : y + Math.max(0, (h - font.lineHeight(c, label, 1)) / 2);
        font.centered(c, label, x + w / 2, ty, color, 1);
    }

    private void bar(SceneCanvas c, int x, int y, int w, int h, double value, double max, int color) {
        c.fill(x, y, w, h, 0xFF08121C);
        c.fill(x, y, (int) Math.ceil(w * Math.max(0, Math.min(1, value / max))), h, color);
    }

    private void frame(SceneCanvas c, int x, int y, int w, int h, int color) {
        c.fill(x, y, w, 1, color); c.fill(x, y + h - 1, w, 1, color);
        c.fill(x, y, 1, h, color); c.fill(x + w - 1, y, 1, h, color);
    }

    private void panel(SceneCanvas c, int x, int y, int w, int h) {
        c.fill(x + 1, y + 1, w - 2, h - 2, 0xF0102048);
        frame(c, x, y, w, h, 0xFF6C90DA);
        c.fill(x + 1, y + 1, w - 2, 1, 0x33FFFFFF);
        c.fill(x + 1, y + h - 2, w - 2, 1, 0x66000000);
    }

    private void gradient(SceneCanvas c, int x, int y, int w, int h, int top, int bottom) {
        for (int row = 0; row < h; row += 2) {
            double t = (double) row / Math.max(1, h - 1);
            int color = 0xFF000000;
            for (int shift = 0; shift <= 16; shift += 8) {
                int a = (top >>> shift) & 255, b = (bottom >>> shift) & 255;
                color |= (int) (a + (b - a) * t) << shift;
            }
            c.fill(x, y + row, w, Math.min(2, h - row), color);
        }
    }

    /** Two-tone outlined lettering, as in the existing mod's Sonic 3-inspired logo. */
    private void logo(SceneCanvas c, String text, int cx, int y, int scale, int ticks) {
        int x = cx - font.width(text) * scale / 2;
        int bob = (int) Math.round(Math.sin(ticks * 0.05));
        for (int dy = -2; dy <= 2; dy++) {
            for (int dx = -2; dx <= 2; dx++) font.text(c, text, x + dx, y + bob + dy, 0xFF000024, scale);
        }
        font.text(c, text, x, y + bob + 2, 0xFF900000, scale);
        font.text(c, text, x, y + bob, 0xFFDA2424, scale);
        c.clip(x - 2, y + bob, font.width(text) * scale + 4, scale * 5 / 2);
        font.text(c, text, x, y + bob, GOLD, scale);
        c.unclip();
    }

    private void dottedCircle(SceneCanvas c, int x, int y, int r, int color) {
        for (int i = 0; i < 48; i++) {
            double a = i * Math.PI / 24;
            int px = x + (int) (Math.cos(a) * r), py = y + (int) (Math.sin(a) * r);
            if (px >= 0 && px < 348 && py >= 47 && py < 175) c.fill(px, py, 1, 1, color);
        }
    }
}
