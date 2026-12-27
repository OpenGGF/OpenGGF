package eggsky.space;

import com.openggf.mods.scene.SceneCanvas;
import com.openggf.mods.scene.SceneKeys;
import eggsky.Game;
import eggsky.core.VoiceLine;
import eggsky.Mode;
import eggsky.core.Colour;
import eggsky.core.Controls;
import eggsky.core.Rng;
import eggsky.core.Sound;
import eggsky.game.Catalog;
import eggsky.game.Player;
import eggsky.ui.Font;
import eggsky.ui.Ui;
import eggsky.world.StarSystem;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * The galaxy map: nearby stars by class, the hyperdrive's range, visited systems, the Chaos
 * Emerald signal and the way to the core. Pick a star with the arrows (or the mouse) and warp,
 * spending a Warp Cell.
 */
public final class GalaxyMode implements Mode {
    private final Mode back;
    private StarSystem here;
    private StarSystem selected;
    private float viewX;
    private float viewY;
    private float scale = 0.2f;
    private List<StarSystem> stars;
    private int age;
    private String message;
    private int messageTicks;
    private static final int GAL = 384;
    private static final float GAL_RADIUS = 3800;

    public GalaxyMode(Mode back) {
        this.back = back;
    }

    @Override
    public boolean live() {
        return false;
    }

    /** The galaxy itself as one picture: spiral arms of dust and stars around a bright core. */
    public static com.openggf.mods.scene.SceneImage galaxyImage(long seed) {
        Rng rng = new Rng(seed ^ 0x47414C41L);
        int arms = rng.range(2, 4);
        double twist = rng.range(2.2f, 3.4f);
        long n = rng.nextLong();
        int armColour = Colour.fromHsv(rng.range(190f, 290f), 0.55f, 0.85f, 255);
        int[] px = new int[GAL * GAL];
        for (int y = 0; y < GAL; y++) {
            for (int x = 0; x < GAL; x++) {
                double wx = (x + 0.5) / GAL * 2 - 1;
                double wy = (y + 0.5) / GAL * 2 - 1;
                double r = Math.sqrt(wx * wx + wy * wy);
                if (r > 1) {
                    continue;
                }
                double theta = Math.atan2(wy, wx);
                double phase = theta * arms - Math.log(r * 8 + 0.2) * twist * arms;
                double arm = Math.pow(0.5 + 0.5 * Math.cos(phase), 4);
                float noise = Rng.noise2(n, (float) (wx * 9), (float) (wy * 9)) * 0.5f + 0.5f;
                double density = arm * (0.45 + noise) * Math.max(0, 1 - r * 0.75) * 1.4 + noise * 0.12 * (1 - r);
                double core = Math.exp(-r * 9) * 1.6;
                int c = Colour.lerp(0xFF000000, armColour, (float) Math.min(0.9, density * 1.5));
                c = Colour.lerp(c, 0xFFFFE8C0, (float) Math.min(1, core));
                int a = (int) Math.min(255, (density * 1.3 + core) * 255);
                px[y * GAL + x] = Colour.alpha(c, a);
            }
        }
        return new com.openggf.mods.scene.SceneImage(GAL, GAL, px);
    }

    private com.openggf.mods.scene.SceneImage galaxy;

    @Override
    public void enter(Game g) {
        galaxy = g.galaxyImage();
        here = g.system();
        selected = here;
        viewX = here.x;
        viewY = here.y;
        refresh(g);
        g.sound.music(Sound.M_SPECIAL);
    }

    private void refresh(Game g) {
        stars = g.galaxy.near(viewX, viewY, Math.max(900, g.width / scale));
        if (Math.hypot(viewX, viewY) < 2000) {
            StarSystem core = g.galaxy.core();
            if (stars.stream().noneMatch(s -> s.id == core.id)) {
                stars.add(core);
            }
        }
    }

    @Override
    public void update(Game g) {
        age++;
        Controls in = g.in;
        if (messageTicks > 0) {
            messageTicks--;
        }
        // Enter and pad Start also open menus during flight; here they confirm.
        if (in.backPressed || (in.menuPressed && !in.confirmPressed && age > 2)) {
            g.sound.music(Sound.M_DATA_SELECT);
            g.setMode(back);
            return;
        }
        int dx = in.leftRepeat ? -1 : in.rightRepeat ? 1 : 0;
        int dy = in.upRepeat ? -1 : in.downRepeat ? 1 : 0;
        if (dx != 0 || dy != 0) {
            StarSystem next = step(dx, dy);
            if (next != null) {
                selected = next;
                g.sound.sfx(Sound.PLINK, 2);
            }
        }
        if (in.wheel != 0 || g.ctx.keyPressed(SceneKeys.EQUAL) || g.ctx.keyPressed(SceneKeys.MINUS)) {
            float factor = in.wheel > 0 || g.ctx.keyPressed(SceneKeys.EQUAL) ? 1.25f : 0.8f;
            scale = Math.max(0.03f, Math.min(1.2f, scale * factor));
            refresh(g);
        }
        if (in.mouseLeftPressed) {
            StarSystem best = null;
            float bestD = 10;
            for (StarSystem s : stars) {
                float sx = sx(g, s.x);
                float sy = sy(g, s.y);
                float d = (float) Math.hypot(sx - in.mouseX, sy - in.mouseY);
                if (d < bestD) {
                    bestD = d;
                    best = s;
                }
            }
            if (best != null) {
                if (best.id == selected.id) {
                    warp(g);
                    return;
                }
                selected = best;
                g.sound.sfx(Sound.PLINK, 2);
            }
        }
        // Keep the selection in view.
        viewX += (selected.x - viewX) * 0.12f;
        viewY += (selected.y - viewY) * 0.12f;
        if (age % 20 == 0) {
            refresh(g);
        }
        if (in.confirmPressed && age > 2) {
            warp(g);
        }
    }

    /** The star nearest in a direction from the selection. */
    private StarSystem step(int dx, int dy) {
        StarSystem best = null;
        double bestScore = Double.MAX_VALUE;
        for (StarSystem s : stars) {
            if (s.id == selected.id) {
                continue;
            }
            double ox = s.x - selected.x;
            double oy = s.y - selected.y;
            double along = ox * dx + oy * dy;
            if (along <= 0) {
                continue;
            }
            double across = Math.abs(ox * -dy + oy * dx);
            double score = along + across * 2.2;
            if (score < bestScore) {
                bestScore = score;
                best = s;
            }
        }
        return best;
    }

    private void say(Game g, String text) {
        message = text;
        messageTicks = 150;
        g.sound.sfx(Sound.ERROR, 10);
    }

    private void warp(Game g) {
        Player p = g.player;
        if (selected.id == here.id) {
            say(g, g.t("galaxy.you_are_here"));
            return;
        }
        float d = here.distanceTo(selected);
        if (selected.starClass == StarSystem.CORE) {
            if (p.emeraldCount() < 7) {
                g.voice.say(VoiceLine.CORE_LOCKED);
                say(g, g.t("galaxy.core_locked"));
                return;
            }
            if (d > p.warpRange()) {
                g.voice.say(VoiceLine.WARP_RANGE);
                say(g, g.t("galaxy.out_of_range_core"));
                return;
            }
        } else if (d > p.warpRange()) {
            g.voice.say(VoiceLine.WARP_RANGE);
            say(g, g.t("galaxy.out_of_range", Map.of("dist", Math.round(d), "range", Math.round(p.warpRange()))));
            return;
        } else if (!p.canReach(selected.starClass)) {
            g.voice.say(VoiceLine.WARP_UPGRADE);
            int driveId = selected.starClass == StarSystem.RED ? Catalog.T_RED_DRIVE
                    : selected.starClass == StarSystem.GREEN ? Catalog.T_GREEN_DRIVE : Catalog.T_BLUE_DRIVE;
            say(g, g.t("galaxy.needs_drive", Map.of("drive", g.catalog.techName(g.messages(), driveId))));
            return;
        }
        if (!p.cargo.has(Catalog.WARP_CELL, 1)) {
            g.voice.say(VoiceLine.WARP_EMPTY);
            say(g, g.t("galaxy.no_warp_cell"));
            return;
        }
        p.cargo.remove(Catalog.WARP_CELL, 1);
        g.setMode(new WarpMode(selected, false));
    }

    private float sx(Game g, float x) {
        return g.width / 2f - 60 + (x - viewX) * scale;
    }

    private float sy(Game g, float y) {
        return g.height / 2f + (y - viewY) * scale;
    }

    @Override
    public void draw(Game g, SceneCanvas c) {
        Player p = g.player;
        Font f = g.font;
        c.clear(0x04040C);
        // The galaxy's spiral arms and core.
        float gx = sx(g, -GAL_RADIUS);
        float gy = sy(g, -GAL_RADIUS);
        c.draw(galaxy, gx, gy, com.openggf.mods.scene.SceneDraw.plain().withScale(GAL_RADIUS * 2 * scale / GAL));
        float cx = sx(g, 0);
        float cy = sy(g, 0);
        // Warp range.
        float range = p.warpRange() * scale;
        float hx = sx(g, here.x);
        float hy = sy(g, here.y);
        for (int i = 0; i < 90; i++) {
            double a = i * Math.PI * 2 / 90 + age * 0.002;
            c.fill((int) (hx + Math.cos(a) * range), (int) (hy + Math.sin(a) * range), 2, 1, 0x7060C0FF);
        }
        // Route.
        if (selected.id != here.id) {
            float tx = sx(g, selected.x);
            float ty = sy(g, selected.y);
            int steps = (int) Math.max(1, Math.hypot(tx - hx, ty - hy) / 4);
            boolean ok = here.distanceTo(selected) <= p.warpRange();
            for (int i = 0; i < steps; i += 2) {
                float t = i / (float) steps;
                c.fill((int) (hx + (tx - hx) * t), (int) (hy + (ty - hy) * t), 2, 2, ok ? 0xC060FF80 : 0xC0FF6060);
            }
        }
        for (StarSystem s : stars) {
            float x = sx(g, s.x);
            float y = sy(g, s.y);
            if (x < -4 || y < -4 || x > g.width + 4 || y > g.height + 4) {
                continue;
            }
            int col = s.colour();
            boolean inRange = here.distanceTo(s) <= p.warpRange();
            if (s.starClass == StarSystem.BLACK_HOLE) {
                c.fill((int) x - 2, (int) y - 2, 5, 5, 0xFF8040C0);
                c.fill((int) x - 1, (int) y - 1, 3, 3, 0xFF000000);
            } else if (s.starClass == StarSystem.CORE) {
                c.fill((int) x - 4, (int) y - 4, 9, 9, 0x80FFFFFF);
                c.fill((int) x - 2, (int) y - 2, 5, 5, 0xFFFFFFFF);
            } else if (inRange) {
                c.fill((int) x - 2, (int) y - 2, 5, 5, Colour.alpha(col, 70));
                c.fill((int) x - 1, (int) y - 1, 3, 3, col);
                c.fill((int) x, (int) y, 1, 1, 0xFFFFFFFF);
            } else {
                c.fill((int) x, (int) y, 1, 1, Colour.alpha(col, 150));
            }
            if (p.visitedSystems.contains(s.id)) {
                c.fill((int) x - 4, (int) y + 4, 8, 1, 0xA0FFFFFF);
            }
            if (s.id == p.shrineSystem && (age / 10) % 2 == 0) {
                f.centre(c, "*", (int) x, (int) y - 11, 0xFF60FF80);
            }
        }
        // Current and selected.
        int pulse = (int) (Math.sin(age * 0.2) * 2);
        c.fill((int) hx - 6 - pulse, (int) hy, 3, 1, 0xFFFFD040);
        c.fill((int) hx + 4 + pulse, (int) hy, 3, 1, 0xFFFFD040);
        float selX = sx(g, selected.x);
        float selY = sy(g, selected.y);
        int r = 7;
        c.fill((int) selX - r, (int) selY - r, 4, 1, Ui.CYAN);
        c.fill((int) selX - r, (int) selY - r, 1, 4, Ui.CYAN);
        c.fill((int) selX + r - 3, (int) selY - r, 4, 1, Ui.CYAN);
        c.fill((int) selX + r, (int) selY - r, 1, 4, Ui.CYAN);
        c.fill((int) selX - r, (int) selY + r, 4, 1, Ui.CYAN);
        c.fill((int) selX - r, (int) selY + r - 3, 1, 4, Ui.CYAN);
        c.fill((int) selX + r - 3, (int) selY + r, 4, 1, Ui.CYAN);
        c.fill((int) selX + r, (int) selY + r - 3, 1, 4, Ui.CYAN);
        List<String> foot = Ui.hintRows(f, g.t("galaxy.footer"), g.width - 12);
        int footPitch = Math.max(10, f.lineHeight(foot));
        int footY = g.height - foot.size() * footPitch;
        // Core direction, at the edge, above the footer.
        double toCore = Math.atan2(-here.y, -here.x);
        int ax = (int) (g.width / 2 - 60 + Math.cos(toCore) * 120);
        int ay = (int) (g.height / 2 + Math.sin(toCore) * 90);
        String coreEdge = g.t("galaxy.core_edge");
        f.centre(c, coreEdge, ax, Math.min(ay, footY - f.lineHeight(coreEdge)), 0xFFFFE0C0);
        // Info panel.
        int pw = f.isNative() ? 160 : 132;
        int px = g.width - pw - 6;
        Ui.panel(c, px, 6, pw, 162);
        String sysName = selected.displayName(g.messages());
        f.draw(c, sysName, px + 6, 11, Ui.WHITE);
        int headH = Math.max(10, f.lineHeight(sysName));
        Ui.rule(c, px + 6, 11 + headH, pw - 12);
        List<String> facts = new ArrayList<>();
        List<Integer> colours = new ArrayList<>();
        facts.add(selected.className(g.messages()));
        colours.add(selected.colour());
        float d = here.distanceTo(selected);
        facts.add(g.t("galaxy.distance_ly", Map.of("dist", Math.round(d))));
        colours.add(d <= p.warpRange() ? Ui.GREEN : Ui.RED);
        if (selected.planetCount > 0) {
            facts.add(g.t("galaxy.planets", Map.of("count", selected.planetCount)));
            colours.add(Ui.GREY);
        }
        facts.add(selected.wealthName(g.messages()));
        colours.add(Ui.GREY);
        facts.add(selected.conflictName(g.messages()));
        colours.add(selected.conflict > 1 ? Ui.RED : Ui.GREY);
        facts.add(g.t("space.core_distance", Map.of("distance", Ui.num((long) selected.distanceToCore()))));
        colours.add(0xFFFFE0C0);
        boolean visited = p.visitedSystems.contains(selected.id);
        facts.add(g.t(visited ? "galaxy.visited" : "galaxy.unexplored"));
        colours.add(visited ? Ui.CYAN : Ui.GOLD);
        if (selected.id == p.shrineSystem) {
            facts.add(g.t("galaxy.emerald_signal"));
            colours.add(0xFF60FF80);
        }
        if (!p.canReach(selected.starClass) && selected.starClass <= StarSystem.BLUE) {
            facts.add(g.t("galaxy.needs_drive_short"));
            colours.add(Ui.RED);
        }
        String cells = g.t("galaxy.warp_cells", Map.of("count", p.cargo.count(Catalog.WARP_CELL)));
        String rngText = g.t("galaxy.range", Map.of("range", Math.round(p.warpRange())));
        int footStep = Math.min(16, Math.max(10, Math.max(f.lineHeight(cells), f.lineHeight(rngText))));
        f.draw(c, cells, px + 6, f.level(cells, 162 - footStep * 2), Ui.CYAN);
        f.draw(c, rngText, px + 6, f.level(rngText, 162 - footStep), Ui.GREY);
        // Rows as far apart as the script asks for, or as the panel allows.
        int ly = 15 + headH;
        int step = Math.max(10, Math.min(f.lineHeight(facts), (160 - footStep * 2 - ly) / facts.size()));
        for (int i = 0; i < facts.size(); i++) {
            f.draw(c, facts.get(i), px + 6, f.level(facts.get(i), ly + i * step), colours.get(i));
        }
        // Footer.
        f.draw(c, g.t("galaxy.title"), 6, 6, Ui.GOLD);
        for (int i = 0; i < foot.size(); i++) {
            f.draw(c, foot.get(i), 6, footY + i * footPitch, Ui.DIM);
        }
        if (messageTicks > 0) {
            List<String> mlines = Ui.wrap(f, message, g.width - 36, g.langTag());
            int mlh = Math.max(10, f.lineHeight(mlines));
            int mw = 0;
            for (String ml : mlines) mw = Math.max(mw, f.width(ml));
            int bw = mw + 16;
            int bh = mlines.size() * mlh + 6;
            int bx = Math.max(6, Math.min(g.width - bw - 6, (g.width - bw) / 2 - 40));
            int by = footY - 10 - bh;
            Ui.panel(c, bx, by, bw, bh, 0xE0401018);
            for (int i = 0; i < mlines.size(); i++) {
                f.centre(c, mlines.get(i), bx + bw / 2, by + 3 + i * mlh, 0xFFFFA0A0);
            }
        }
    }
}
