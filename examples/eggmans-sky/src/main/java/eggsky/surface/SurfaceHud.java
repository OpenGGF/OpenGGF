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
    private SurfaceHud() {
    }

    public static void draw(SurfaceMode s, Game g, SceneCanvas c) {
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
        y = vital(c, f, g, lblHull, bx, panelW - 2, vPitch, p.hull / p.maxHull(), 0xFFFF6040, y, p.hull < p.maxHull() * 0.25f);
        if (p.maxShield() > 0) {
            y = vital(c, f, g, lblShld, bx, panelW - 2, vPitch, p.shield / p.maxShield(), 0xFF40E8FF, y, false);
        }
        y = vital(c, f, g, lblLife, bx, panelW - 2, vPitch, p.life / p.maxLife(), 0xFF60FF80, y, p.life < p.maxLife() * 0.2f);
        if (s.planet.spec.biome.hazardous()) {
            y = vital(c, f, g, lblHaz, bx, panelW - 2, vPitch, p.hazard / p.maxHazard(),
                    hazardColour(s.planet.spec.biome.climate()), y, p.hazard < 20);
        }
        y = vital(c, f, g, lblJets, bx, panelW - 2, vPitch, p.jet / p.maxJet(), 0xFFC0C0FF, y, false);
        vital(c, f, g, lblFuel, bx, panelW - 2, vPitch, p.launchFuel / 100f, 0xFFFF9020, y, false);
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
        if (s.sheltered() && s.hazardDrain() == 0 && s.planet.spec.biome.hazardous()) {
            f.right(c, g.t("hud.sheltered"), g.width - 5, 5 + lh * 3, 0xFF80FF80);
        }
        // Objective, bottom left.
        String objective = s.objective();
        if (objective != null) {
            String objHead = g.t("hud.objective");
            List<String> objLines = Ui.wrap(f, objective, g.width - 24, g.langTag());
            int objLh = f.lineHeight(objLines);
            int headLh = f.lineHeight(objHead);
            int w = f.width(objHead) + 12;
            for (String ol : objLines) {
                w = Math.max(w, f.width(ol) + 12);
            }
            w = Math.min(g.width - 10, w);
            int h = 6 + headLh + objLines.size() * objLh;
            int top = g.height - 5 - h;
            Ui.panel(c, 4, top, w, h, 0xD0201040);
            f.draw(c, objHead, 9, top + 3, Ui.GOLD);
            int oy = top + 3 + headLh;
            for (String ol : objLines) {
                f.draw(c, ol, 9, oy, 0xFFFFFFFF);
                oy += objLh;
            }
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
        // Controls reminder for a little while after landing.
        if (p.pinned == 0 && p.tutorial <= 1 && s.playing() && (g.ticks / 240) % 3 != 2) {
            String controls = g.t("hud.surface_controls");
            List<String> clines = Ui.wrap(f, controls, g.width - 12, g.langTag());
            int clh = f.lineHeight(clines);
            int baseY = g.height - 34 - (clines.size() - 1) * clh;
            for (int i = 0; i < clines.size(); i++) {
                f.centre(c, clines.get(i), g.width / 2, baseY + i * clh, 0xC0FFFFFF);
            }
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
        // Catalogue card.
        int cardW = Math.max(146, Math.min(g.width / 2 - 8, f.width("M".repeat(23)) + 11));
        int innerW = cardW - 10;
        int px = visorCardX(g.width, cardW, sx);
        int vPitch = Math.max(f.height() + 2, f.lineHeight(g.t("hud.vital.hull")));
        int py = visorCardY(g.width, sx, vitalsBottom(s, g, vPitch));
        // The label moves to the bottom-right corner when the card takes the left side.
        f.draw(c, label, px == 4 ? g.width - 6 - f.width(label) : 6, g.height - 58, 0xFF80FFFF);

        String heading = known ? sp.name : g.t(sp.kind == Species.FAUNA ? "hud.visor.unknown_fauna"
                : sp.kind == Species.FLORA ? "hud.visor.unknown_flora" : "hud.visor.unknown_mineral");
        List<String> rows = new ArrayList<>();
        List<Integer> rowCols = new ArrayList<>();
        addWrapped(rows, rowCols, f, sp.kindName(g.messages()), innerW, g.langTag(), 0xFFC0D0F0);
        if (sp.kind == Species.FAUNA) {
            addWrapped(rows, rowCols, f, g.t("hud.visor.body", Map.of("body", sp.body.name())), innerW, g.langTag(), 0xFFC0D0F0);
            addWrapped(rows, rowCols, f, known
                    ? g.t("hud.visor.temper", Map.of("temper", sp.temperamentName(g.messages())))
                    : g.t("hud.visor.temper_unknown"), innerW, g.langTag(),
                    sp.temperament >= Species.AGGRESSIVE && known ? 0xFFFF8080 : 0xFFC0D0F0);
            addWrapped(rows, rowCols, f, known
                    ? g.t("hud.visor.diet", Map.of("diet", sp.dietText(g.messages())))
                    : g.t("hud.visor.diet_unknown"), innerW, g.langTag(), 0xFFC0D0F0);
            addWrapped(rows, rowCols, f, known
                    ? g.t("hud.visor.size", Map.of("height", String.format(java.util.Locale.ROOT, "%.1f", sp.heightM),
                            "weight", String.format(java.util.Locale.ROOT, "%.0f", sp.weightKg)))
                    : g.t("hud.visor.size_unknown"), innerW, g.langTag(), 0xFFC0D0F0);
            if (known) {
                addWrapped(rows, rowCols, f, sp.noteText(g.messages()), innerW, g.langTag(), 0xFF90A0C0);
            }
        } else {
            Catalog.Item item = g.catalog.item(sp.yield);
            String itemName = item == null ? "-" : g.catalog.name(g.messages(), sp.yield);
            addWrapped(rows, rowCols, f, g.t("hud.visor.yields", Map.of("item", itemName)), innerW, g.langTag(),
                    item == null ? 0xFFC0D0F0 : item.colour());
            addWrapped(rows, rowCols, f, g.t(known ? "hud.visor.catalogued" : "hud.visor.hold_scan"), innerW, g.langTag(),
                    known ? 0xFF80FF80 : 0xFFFFE040);
        }
        int headH = f.lineHeight(heading);
        int rowLh = Math.max(9, f.lineHeight(rows));
        int cardH = Math.max(92, headH + 12 + rows.size() * rowLh + 4);
        if (py + cardH > g.height - 4) {
            py = Math.max(4, g.height - 4 - cardH);
        }
        Ui.panel(c, px, py, cardW, cardH, 0xD0081830);
        f.draw(c, heading, px + 5, py + 5, col);
        Ui.rule(c, px + 5, py + 5 + headH, cardW - 10);
        int ly = py + 10 + headH;
        for (int i = 0; i < rows.size(); i++) {
            f.draw(c, rows.get(i), px + 5, ly, rowCols.get(i));
            ly += rowLh;
        }
        if (known) {
            String disc = g.t("hud.visor.discovered");
            f.centre(c, disc, Math.round(sx), Math.round(sy - hh - f.lineHeight(disc) - 2), 0xFF80FF80);
        }
    }

    private static void addWrapped(List<String> rows, List<Integer> cols, Font f, String text, int maxPx,
            String langTag, int colour) {
        for (String line : Ui.wrap(f, text, maxPx, langTag)) {
            rows.add(line);
            cols.add(colour);
        }
    }

    /** Bottom edge of the top-left vitals panel. */
    private static int vitalsBottom(SurfaceMode s, Game g, int pitch) {
        int rows = 4 + (s.planet.spec.biome.hazardous() ? 1 : 0) + (g.player.maxShield() > 0 ? 1 : 0);
        return 3 + 22 + rows * pitch;
    }

    /**
     * Left edge of the visor catalogue card. The card sits on the half of the screen away from the analysed target, so it
     * never covers the creature, plant or rock being scanned (it used to stay on the right and hid any target there).
     */
    static int visorCardX(int width, int cardW, float targetSx) {
        return targetSx > width / 2f ? 4 : width - cardW - 4;
    }

    /** Top of the visor catalogue card: on the left it starts below the vitals panel instead of over it. */
    static int visorCardY(int width, float targetSx, int vitalsBottom) {
        return targetSx > width / 2f ? Math.max(40, vitalsBottom + 4) : 40;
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
        for (String line : lines) {
            f.centre(c, line, g.width / 2, ly, 0xFFE0E8FF);
            ly += lineH;
        }
        ly += 4;
        for (int i = 0; i < options.length; i++) {
            int ow = f.width(options[i]) + 16;
            int ox = g.width / 2 - ow / 2;
            if (i == choice) {
                Ui.focus(c, ox, ly - 2, ow, optH - 1, g.ticks);
            }
            f.centre(c, options[i], g.width / 2, ly, i == choice ? 0xFFFFFFFF : 0xFF8090B0);
            ly += optH;
        }
    }
}
