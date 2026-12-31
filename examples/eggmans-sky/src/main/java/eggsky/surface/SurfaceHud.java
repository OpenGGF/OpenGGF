package eggsky.surface;

import com.openggf.mods.scene.SceneCanvas;
import com.openggf.mods.scene.SceneDraw;
import com.openggf.mods.scene.SceneSprite;
import eggsky.Game;
import eggsky.core.Colour;
import eggsky.game.Catalog;
import eggsky.game.Player;
import eggsky.ui.Font;
import eggsky.ui.Ui;
import eggsky.world.Biome;
import eggsky.world.Species;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** The surface heads-up display, the analysis visor and dialog boxes. */
public final class SurfaceHud {
    private static final int OBJECTIVE_PANEL = 0xD0201040;
    private static final int HINT_PANEL = 0xA0081028;
    /** How far below the middle of the screen the Egg Mobile's feet reach when it rests on the ground. */
    private static final int EGG_MOBILE_FEET = 34;

    private SurfaceHud() {
    }

    public static void draw(SurfaceMode s, Game g, SceneCanvas c) {
        Player p = g.player;
        Font f = g.font;
        var panel = vitals(s, g);
        int vPitch = panel.pitch();
        int bx = panel.barX();
        int panelW = panel.width();
        // Currencies and vital systems, top left.
        Ui.panel(c, 3, 3, panelW, vitalsBottom(s, g, vPitch) - 3);
        SceneSprite ring = g.art.frame("ring", (int) ((g.ticks / 8) % 4));
        if (ring != null) {
            c.draw(ring, 12, 12, SceneDraw.plain());
        }
        f.draw(c, Ui.num(p.rings), 22, 9, Ui.GOLD);
        c.fill(76, 9, 5, 5, 0xFF80FFE0);
        c.fill(77, 8, 3, 7, 0xFF80FFE0);
        f.draw(c, Ui.num(p.shards), 85, 9, 0xFF80FFE0);
        int y = 21;
        y = vital(c, f, g, panel.hull(), bx, panelW - 2, vPitch, p.hull / p.maxHull(), 0xFFFF6040, y, p.hull < p.maxHull() * 0.25f);
        if (p.maxShield() > 0) {
            y = vital(c, f, g, panel.shield(), bx, panelW - 2, vPitch, p.shield / p.maxShield(), 0xFF40E8FF, y, false);
        }
        y = vital(c, f, g, panel.life(), bx, panelW - 2, vPitch, p.life / p.maxLife(), 0xFF60FF80, y, p.life < p.maxLife() * 0.2f);
        if (s.planet.spec.biome.hazardous()) {
            y = vital(c, f, g, panel.hazard(), bx, panelW - 2, vPitch, p.hazard / p.maxHazard(),
                    hazardColour(s.planet.spec.biome.climate()), y, p.hazard < 20);
        }
        y = vital(c, f, g, panel.jets(), bx, panelW - 2, vPitch, p.jet / p.maxJet(), 0xFFC0C0FF, y, false);
        vital(c, f, g, panel.fuel(), bx, panelW - 2, vPitch, p.launchFuel / 100f, 0xFFFF9020, y, false);
        // Wanted stars, top centre.
        int stars = (int) s.wanted;
        if (s.wanted > 0.05f) {
            int cx = g.width / 2;
            for (int i = 0; i < 5; i++) {
                int x = cx - 40 + i * 16;
                boolean on = i < stars;
                boolean partial = i == stars;
                int col = on ? ((s.wantedFlash() / 6) % 2 == 0 ? 0xFFFF3030 : 0xFFFFFFFF) : 0xFF404858;
                star(c, x, 10, col);
                if (partial) {
                    int fill = Math.round((s.wanted - stars) * 10);
                    c.fill(x - 5, 16, fill, 2, 0xFFFF8080);
                }
            }
        }
        // Planet, time and weather, top right.
        String name = g.displayName(s.planet.spec);
        String summary = s.planet.spec.summary(g.messages());
        String tod = s.weather.timeOfDay(g.messages());
        String status = s.weather.stormActive ? g.t("weather.status.storm", Map.of("time", tod)) : tod;
        int lh = Math.max(f.height() + 2, Math.max(f.lineHeight(summary), f.lineHeight(status)));
        f.right(c, name, g.width - 5, 5, 0xFFFFFFFF);
        f.right(c, summary, g.width - 5, 5 + lh, 0xFF80C0FF);
        f.right(c, status, g.width - 5, 5 + lh * 2, s.weather.stormActive ? 0xFFFF8060 : 0xFFA0B0D0);
        if (showsSheltered(s)) {
            f.right(c, g.t("hud.sheltered"), g.width - 5, 5 + lh * 3, 0xFF80FF80);
        }
        // Bottom of the screen: the objective, with a controls reminder over it for a little while after landing.
        // When both are too tall to fit under the Egg Mobile they take turns instead.
        String objective = s.objective();
        Lines objectiveLines = objective == null ? null
                : lines(f, Ui.wrap(f, objective, g.width - 24, g.langTag()), 0);
        int objectiveTop = objective == null ? g.height - 23
                : g.height - 11 - f.lineHeight(g.t("hud.objective")) - objectiveLines.height();
        long turn = (g.ticks / 240) % 3;
        if (p.pinned == 0 && p.tutorial <= 1 && s.playing() && turn != 2) {
            Lines controls = lines(f, Ui.hintRows(f, g.t("hud.surface_controls"), g.width - 16), 10);
            int plateH = controls.height() + 3;
            int plateY = objectiveTop - 3 - plateH;
            if (plateY >= g.height / 2 + EGG_MOBILE_FEET) {
                controls(g, c, controls, plateY, plateH);
            } else if (turn == 0) {
                controls(g, c, controls, g.height - 5 - plateH, plateH);
                objective = null;
            }
        }
        if (objective != null) {
            objective(g, c, objectiveLines, objectiveTop);
        }
        // Laser heat and launch charge, near the pod.
        float shipSx = s.screenX(s.ship.x);
        float shipSy = s.screenY(s.ship.y);
        if (s.heat > 1 || s.overheated) {
            int lbx = Math.round(shipSx) - 16;
            int lby = Math.round(shipSy + s.ship.bottom + 8);
            Ui.bar(c, lbx, lby, 32, 3, s.heat / 100f, s.overheated ? 0xFFFF2020 : Colour.lerp(0xFFFFE040, 0xFFFF3010, s.heat / 100f),
                    s.overheated && (g.ticks / 4) % 2 == 0);
        }
        if (s.launchProgress() > 0) {
            int lbx = Math.round(shipSx) - 24;
            int lby = Math.round(shipSy + s.ship.top - 14);
            Ui.bar(c, lbx, lby, 48, 4, s.launchProgress(), 0xFFFF9020, false);
            String launchLbl = g.t("hud.launch");
            f.centre(c, launchLbl, Math.round(shipSx), lby - f.lineHeight(launchLbl), 0xFFFFC060);
        }
        if (s.invincibleTicks() > 0) {
            f.centre(c, g.t("hud.invincible", Map.of("seconds", s.invincibleTicks() / 60 + 1)),
                    g.width / 2, 24, 0xFFFFFFFF);
        }
    }

    /** Text already split to fit, with its line pitch and widest line. */
    private record Lines(List<String> text, int pitch, int width) {
        int height() {
            return text.size() * pitch;
        }
    }

    private static Lines lines(Font f, List<String> text, int minPitch) {
        int width = 0;
        for (String line : text) {
            width = Math.max(width, f.width(line));
        }
        return new Lines(text, Math.max(minPitch, f.lineHeight(text)), width);
    }

    private static void objective(Game g, SceneCanvas c, Lines lines, int top) {
        Font f = g.font;
        String head = g.t("hud.objective");
        int w = Math.min(g.width - 10, Math.max(f.width(head), lines.width()) + 12);
        Ui.panel(c, 4, top, w, g.height - 5 - top, OBJECTIVE_PANEL);
        f.draw(c, head, 9, top + 3, Ui.GOLD);
        int y = top + 3 + f.lineHeight(head);
        for (String line : lines.text()) {
            f.draw(c, line, 9, y, 0xFFFFFFFF);
            y += lines.pitch();
        }
    }

    private static void controls(Game g, SceneCanvas c, Lines lines, int top, int height) {
        Ui.panel(c, g.width / 2 - lines.width() / 2 - 5, top, lines.width() + 10, height, HINT_PANEL);
        int y = top + 3;
        for (String line : lines.text()) {
            g.font.centre(c, line, g.width / 2, y, 0xFFFFFFFF);
            y += lines.pitch();
        }
    }

    private static int hazardColour(int climate) {
        return switch (climate) {
            case Biome.CLIMATE_HOT -> 0xFFFF7030;
            case Biome.CLIMATE_COLD -> 0xFF80D0FF;
            case Biome.CLIMATE_TOXIC -> 0xFFB0FF30;
            default -> 0xFFFFFF40;
        };
    }

    private static int vital(SceneCanvas c, Font f, Game g, String label, int bx, int barRight, int pitch,
            float fraction, int colour, int y, boolean warn) {
        boolean flash = warn && (g.ticks / 8) % 2 == 0;
        f.draw(c, label, 8, y, flash ? 0xFFFF4040 : 0xFFC0C8E0);
        Ui.bar(c, bx, y + 1, Math.max(24, barRight - bx), 5, fraction, colour, false);
        return y + pitch;
    }

    private static void star(SceneCanvas c, int x, int y, int col) {
        c.fill(x - 1, y - 5, 3, 3, col);
        c.fill(x - 5, y - 2, 11, 3, col);
        c.fill(x - 3, y + 1, 7, 2, col);
        c.fill(x - 4, y + 3, 3, 2, col);
        c.fill(x + 2, y + 3, 3, 2, col);
    }

    /** The analysis visor: a scanning tint, brackets on the target and its catalogue card. */
    public static void drawVisor(SurfaceMode s, Game g, SceneCanvas c, float cx, float cy) {
        c.fill(0, 0, g.width, g.height, 0x3010A0C0);
        for (int y = (int) (g.ticks % 4); y < g.height; y += 4) {
            c.fill(0, y, g.width, 1, 0x1880FFFF);
        }
        int sweep = (int) ((g.ticks * 3) % g.height);
        c.fill(0, sweep, g.width, 2, 0x5080FFFF);
        Font f = g.font;
        String label = g.t("hud.visor.label");
        Object target = s.visorTarget;
        Species sp = s.speciesOf(target);
        if (target == null || sp == null) {
            f.draw(c, label, 6, g.height - 58, 0xFF80FFFF);
            List<String> noTarget = Ui.wrap(f, g.t("hud.visor.no_target"), g.width - 20, g.langTag());
            int nlh = f.lineHeight(noTarget);
            for (int i = 0; i < noTarget.size(); i++) {
                f.centre(c, noTarget.get(i), g.width / 2, g.height / 2 + 40 + i * nlh, 0xFFA0F0FF);
            }
            return;
        }
        float tx;
        float ty;
        float hw;
        float hh;
        if (target instanceof Creature cr) {
            tx = cr.x;
            ty = cr.centreY();
            hw = cr.halfWidth() + 6;
            hh = cr.height() / 2 + 6;
        } else {
            Thing t = (Thing) target;
            tx = t.x;
            ty = t.centreY();
            hw = t.halfWidth() + 6;
            hh = t.height() / 2 + 6;
        }
        float sx = s.screenX(tx);
        float sy = ty - cy;
        boolean known = g.player.discovered.contains(sp.id);
        int col = known ? 0xFF80FF80 : 0xFFFFE040;
        bracket(c, sx - hw, sy - hh, sx + hw, sy + hh, col);
        if (!known) {
            int bw = 50;
            Ui.bar(c, Math.round(sx) - bw / 2, Math.round(sy + hh + 6), bw, 4, s.analysis, 0xFFFFE040, false);
        }
        // Catalogue card: in the clear stretch beside the Egg Mobile, on the side away from the target, so it
        // covers neither (it used to sit across the middle of the screen, over Eggman himself).
        int wanted = Math.max(146, f.width("M".repeat(23)) + 11);
        float shipSx = s.screenX(s.ship.x);
        float shipHw = s.ship.halfWidth + 6;
        int vPitch = Math.max(f.height() + 2, f.lineHeight(g.t("hud.vital.hull")));
        int[] card = visorCard(g.width, wanted, shipSx - shipHw, shipSx + shipHw, sx - hw, sx + hw,
                vitalsBottom(s, g, vPitch));
        int px = card[0];
        int py = card[1];
        int cardW = card[2];
        int innerW = cardW - 10;
        String heading = known ? sp.name : g.t(sp.kind == Species.FAUNA ? "hud.visor.unknown_fauna"
                : sp.kind == Species.FLORA ? "hud.visor.unknown_flora" : "hud.visor.unknown_mineral");
        List<CardRow> rows = new ArrayList<>();
        addWrapped(rows, f, sp.kindName(g.messages()), innerW, g.langTag(), 0xFFC0D0F0);
        if (sp.kind == Species.FAUNA) {
            addWrapped(rows, f, g.t("hud.visor.body", Map.of("body", sp.body.name())), innerW, g.langTag(), 0xFFC0D0F0);
            addWrapped(rows, f, known
                    ? g.t("hud.visor.temper", Map.of("temper", sp.temperamentName(g.messages())))
                    : g.t("hud.visor.temper_unknown"), innerW, g.langTag(),
                    sp.temperament >= Species.AGGRESSIVE && known ? 0xFFFF8080 : 0xFFC0D0F0);
            addWrapped(rows, f, known
                    ? g.t("hud.visor.diet", Map.of("diet", sp.dietText(g.messages())))
                    : g.t("hud.visor.diet_unknown"), innerW, g.langTag(), 0xFFC0D0F0);
            addWrapped(rows, f, known
                    ? g.t("hud.visor.size", Map.of("height", String.format(java.util.Locale.ROOT, "%.1f", sp.heightM),
                            "weight", String.format(java.util.Locale.ROOT, "%.0f", sp.weightKg)))
                    : g.t("hud.visor.size_unknown"), innerW, g.langTag(), 0xFFC0D0F0);
            if (known) {
                addWrapped(rows, f, sp.noteText(g.messages()), innerW, g.langTag(), 0xFF90A0C0);
            }
        } else {
            Catalog.Item item = g.catalog.item(sp.yield);
            String itemName = item == null ? "-" : g.catalog.name(g.messages(), sp.yield);
            addWrapped(rows, f, g.t("hud.visor.yields", Map.of("item", itemName)), innerW, g.langTag(),
                    item == null ? 0xFFC0D0F0 : item.colour());
            addWrapped(rows, f, g.t(known ? "hud.visor.catalogued" : "hud.visor.hold_scan"), innerW, g.langTag(),
                    known ? 0xFF80FF80 : 0xFFFFE040);
        }
        int headH = f.lineHeight(heading);
        int rowLh = 9;
        for (CardRow r : rows) {
            rowLh = Math.max(rowLh, f.lineHeight(r.text()));
        }
        int cardH = headH + 16 + rows.size() * rowLh;
        if (py + cardH > g.height - 4) {
            py = Math.max(4, g.height - 4 - cardH);
        }
        // The label moves to the bottom-right corner when the card takes the left side.
        f.draw(c, label, px < g.width / 2 ? g.width - 6 - f.width(label) : 6, g.height - 58, 0xFF80FFFF);
        Ui.panel(c, px, py, cardW, cardH, 0xD0081830);
        f.draw(c, Ui.clip(f, heading, innerW), px + 5, py + 5, col);
        Ui.rule(c, px + 5, py + 5 + headH, innerW);
        int ly = py + 10 + headH;
        for (CardRow r : rows) {
            f.draw(c, r.text(), px + 5, ly, r.colour());
            ly += rowLh;
        }
        if (known) {
            String disc = g.t("hud.visor.discovered");
            f.centre(c, disc, Math.round(sx), Math.round(sy - hh - f.lineHeight(disc) - 2), 0xFF80FF80);
        }
    }

    private static void addWrapped(List<CardRow> rows, Font f, String text, int maxPx,
            String langTag, int colour) {
        for (String line : Ui.wrap(f, text, maxPx, langTag)) {
            rows.add(new CardRow(line, colour));
        }
    }

    private static boolean showsSheltered(SurfaceMode s) {
        return s.sheltered() && s.hazardDrain() == 0 && s.planet.spec.biome.hazardous();
    }

    /** Bottom edge of the planet, climate and time lines at the top right. */
    static int locationBottom(SurfaceMode s, Game g) {
        int lines = showsSheltered(s) ? 4 : 3;
        Font f = g.font;
        String summary = s.planet.spec.summary(g.messages());
        String tod = s.weather.timeOfDay(g.messages());
        String status = s.weather.stormActive ? g.t("weather.status.storm", Map.of("time", tod)) : tod;
        int lh = Math.max(f.height() + 2, Math.max(f.lineHeight(summary), f.lineHeight(status)));
        return 5 + (lines - 1) * lh + f.height();
    }

    record Vitals(String hull, String shield, String life, String hazard, String jets, String fuel,
                  int pitch, int barX, int width) {}

    static Vitals vitals(SurfaceMode s, Game g) {
        Player p = g.player;
        Font f = g.font;
        String lblHull = g.t("hud.vital.hull");
        String lblShld = g.t("hud.vital.shld");
        String lblLife = g.t("hud.vital.life");
        String lblHaz = s.planet.spec.biome.hazardous()
                ? Biome.hazardShortName(g.messages(), s.planet.spec.biome.climate()) : "";
        String lblJets = g.t("hud.vital.jets");
        String lblFuel = g.t("hud.vital.fuel");
        int maxLblW = Math.max(f.width("MMMM"), Math.max(f.width(lblHull),
                Math.max(f.width(lblLife), Math.max(f.width(lblJets), f.width(lblFuel)))));
        if (p.maxShield() > 0) maxLblW = Math.max(maxLblW, f.width(lblShld));
        if (!lblHaz.isEmpty()) maxLblW = Math.max(maxLblW, f.width(lblHaz));
        int vPitch = Math.max(f.height() + 2, Math.max(f.lineHeight(lblHull), f.lineHeight(lblLife)));
        int bx = 12 + maxLblW;
        int panelW = Math.max(122, bx + 54);
        return new Vitals(lblHull, lblShld, lblLife, lblHaz, lblJets, lblFuel, vPitch, bx, panelW);
    }

    static int vitalsBottom(SurfaceMode s, Game g, int pitch) {
        int rows = 4 + (s.planet.spec.biome.hazardous() ? 1 : 0) + (g.player.maxShield() > 0 ? 1 : 0);
        return 3 + 22 + rows * pitch;
    }

    private record CardRow(String text, int colour) {
    }

    /** Narrowest the catalogue card gets before it gives up the gap beside the ship. */
    static final int VISOR_CARD_MIN = 136;

    /**
     * The visor catalogue card as {x, y, width}. It takes the clear stretch of screen between an edge and the
     * nearer of the Egg Mobile and the target, on the side away from the target, narrowed (down to
     * {@link #VISOR_CARD_MIN}) to fit. On the left it starts below the vitals panel; on the right, below the
     * planet's name. When neither gap is wide enough it keeps the half away from the target, as before.
     */
    static int[] visorCard(int width, int wanted, float shipL, float shipR, float targetL, float targetR,
            int vitalsBottom) {
        float targetC = (targetL + targetR) / 2;
        float shipC = (shipL + shipR) / 2;
        // Left stretch ends at whichever of the ship and target comes first; likewise on the right.
        float leftEnd = Math.min(shipL, targetC < shipC ? targetL : width) - 6;
        float rightStart = Math.max(shipR, targetC > shipC ? targetR : 0) + 6;
        int leftRoom = (int) leftEnd - 4;
        int rightRoom = width - 4 - (int) Math.ceil(rightStart);
        boolean left = targetC > shipC || (targetC == shipC && leftRoom >= rightRoom);
        int room = left ? leftRoom : rightRoom;
        if (room < VISOR_CARD_MIN) {
            left = targetC > width / 2f;
            room = wanted;
        }
        int w = Math.min(wanted, room);
        int x = left ? 4 : width - 4 - w;
        int y = left ? Math.max(40, vitalsBottom + 4) : 40;
        return new int[] {x, y, w};
    }

    private static void bracket(SceneCanvas c, float x0, float y0, float x1, float y1, int col) {
        int l = 6;
        int a = Math.round(x0);
        int b = Math.round(y0);
        int e = Math.round(x1);
        int d = Math.round(y1);
        c.fill(a, b, l, 2, col);
        c.fill(a, b, 2, l, col);
        c.fill(e - l, b, l, 2, col);
        c.fill(e - 2, b, 2, l, col);
        c.fill(a, d - 2, l, 2, col);
        c.fill(a, d - l, 2, l, col);
        c.fill(e - l, d - 2, l, 2, col);
        c.fill(e - 2, d - l, 2, l, col);
    }

    public static void drawDialog(Game g, SceneCanvas c, String title, List<String> lines, String[] options,
            int choice) {
        Font f = g.font;
        int w = 320;
        int titleH = f.bigHeight(title, 2);
        int lineH = Math.max(9, f.lineHeight(lines));
        int optH = 12;
        for (String opt : options) {
            optH = Math.max(optH, f.lineHeight(opt) + 3);
        }
        int h = titleH + 22 + lines.size() * lineH + options.length * optH;
        int x = (g.width - w) / 2;
        int y = Math.max(6, (g.height - h) / 2);
        Ui.dim(c, 0x70);
        Ui.panel(c, x, y, w, h);
        f.drawBig(c, title, g.width / 2f, y + 6, 2, 0xFFFFFFFF, Ui.GOLD, 255);
        int ly = y + 12 + titleH;
        f.beginBlock(lines);
        try {
            for (String line : lines) {
                f.centre(c, line, g.width / 2, ly, 0xFFE0E8FF);
                ly += lineH;
            }
        } finally {
            f.endBlock();
        }
        ly += 4;
        for (int i = 0; i < options.length; i++) {
            int ow = f.width(options[i]) + 16;
            int ox = g.width / 2 - ow / 2;
            if (i == choice) {
                Ui.selection(c, ox, ly - 2, ow, optH - 1, g.ticks);
            }
            f.centre(c, options[i], g.width / 2, ly, i == choice ? 0xFFFFFFFF : 0xFF8090B0);
            ly += optH;
        }
    }
}
