package eggsky.ui;

import com.openggf.mods.scene.SceneCanvas;
import com.openggf.mods.scene.SceneDraw;
import com.openggf.mods.scene.SceneSprite;
import eggsky.Game;
import eggsky.Mode;
import eggsky.world.Planet;
import eggsky.world.PlanetSpec;
import eggsky.world.Species;
import eggsky.world.StarSystem;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Browse visited planets and their surveys without moving the player or awarding discoveries. */
public final class JournalMode implements Mode {
    private record Entry(StarSystem system, PlanetSpec spec, String key) { }
    private final Mode back;
    private final List<Entry> planets = new ArrayList<>();
    private int planetRow;
    private int row;
    private int kind;
    private int age;
    private Planet survey;
    private String portraitId;
    private SceneSprite portrait;

    public JournalMode(Mode back) { this.back = back; }
    @Override public boolean live() { return false; }
    @Override public void enter(Game g) {
        planets.clear();
        for (String key : g.player.visitedPlanets) {
            String[] parts = key.split(":");
            try {
                StarSystem system = g.galaxy.system(Long.parseLong(parts[0]));
                int index = Integer.parseInt(parts[1]);
                if (system != null && index >= 0 && index < system.planetCount) {
                    planets.add(new Entry(system, system.planets(g.usableBiomes).get(index), key));
                }
            } catch (RuntimeException ignored) {
                // Ignore malformed legacy visit entries without damaging the save.
            }
        }
    }
    private List<Species> species() {
        return survey == null ? List.of() : survey.allSpecies().stream().filter(s -> s.kind == kind).toList();
    }
    @Override public void update(Game g) {
        age++;
        if (g.in.backPressed || g.in.menuPressed && !g.in.confirmPressed) {
            if (survey != null) {
                survey = null;
                portrait = null;
                portraitId = null;
            } else g.setMode(back);
            return;
        }
        if (survey != null && (g.in.leftPressed || g.in.rightPressed)) {
            kind = Math.floorMod(kind + (g.in.rightPressed ? 1 : -1), 3);
            row = 0;
        }
        int size = survey == null ? planets.size() : species().size();
        int delta = g.in.downRepeat ? 1 : g.in.upRepeat ? -1 : -g.in.wheel;
        if (size > 0 && delta != 0) {
            if (survey == null) planetRow = Math.floorMod(planetRow + delta, size);
            else row = Math.floorMod(row + delta, size);
        }
        if (survey == null && !planets.isEmpty() && g.in.confirmPressed && age > 2) {
            Entry e = planets.get(planetRow);
            Planet current = g.planet();
            survey = current != null && current.key.equals(e.key) ? current : new Planet(e.spec, e.system,
                    g.art.rom(e.spec.biome.game()).levelKit(e.spec.biome.zone(), e.spec.biome.act()), g.art, false, g.generationKey(e.system, e.spec));
            row = 0;
            kind = 0;
        }
        if (survey != null && !species().isEmpty()) {
            Species s = species().get(row);
            if (!s.id.equals(portraitId)) {
                portraitId = s.id;
                portrait = null;
                if (g.player.discovered.contains(s.id)) {
                    if (s.body != null) {
                        var set = g.art.creature(s.body, survey.palette, s.body.key() + "@journal:" + survey.spec.biome.key());
                        if (set != null) {
                            SceneSprite raw = set.frame(s.body.frames()[0]);
                            if (raw != null) portrait = new SceneSprite(s.recolor.apply(raw.image()), raw.originX(), raw.originY());
                        }
                    } else if (s.sprites != null && s.sprites.length > 0) portrait = s.sprites[0];
                }
            }
        }
    }
    private static String shortText(String text, int length) {
        return text.length() <= length ? text : text.substring(0, length - 3) + "...";
    }
    /** Notifications sit at the foot of the journal, clear of its heading and lists. */
    @Override public eggsky.ui.Toasts.Layout notices(Game g) {
        return eggsky.ui.Toasts.Layout.bottom(12, g.width - 12, g.height - 10);
    }

    @Override public void draw(Game g, SceneCanvas c) {
        c.fill(0, 0, g.width, g.height, 0xFF080C20);
        Ui.panel(c, 6, 6, g.width - 12, g.height - 12);
        Font f = g.font;
        f.drawLevel(c, g.t("journal.title"), 16, 16, Ui.GOLD);
        String foot = g.t(survey == null ? "journal.footer_planets" : "journal.footer_species");
        int footY = g.height - 10 - f.lineHeight(foot);
        if (planets.isEmpty()) {
            f.drawLines(c, Ui.wrap(f, g.t("journal.empty"), g.width - 32, g.langTag()), 16, 45, Ui.GREY);
        } else if (survey == null) {
            f.rightLevel(c, g.t("journal.planet_count", Map.of("count", planets.size())), g.width - 16, 16, Ui.CYAN);
            int start = Math.max(0, planetRow - 9);
            for (int i = start; i < Math.min(planets.size(), start + 10); i++) {
                Entry e = planets.get(i);
                int y = 36 + (i - start) * 15;
                if (i == planetRow) Ui.selection(c, 12, y - 2, g.width - 24, 13, g.ticks);
                f.drawLevel(c, shortText(g.player.names.getOrDefault(e.key, e.spec.name), 25), 18, y, Ui.WHITE);
                f.drawLevel(c, shortText(e.system.displayName(g.messages()), 22), 180, y, i == planetRow ? Ui.GREY : Ui.DIM);
            }
            Entry e = planets.get(planetRow);
            String desc = e.spec.summary(g.messages()) + " / " + e.spec.stormName(g.messages());
            f.drawLevel(c, Ui.clip(f, desc, g.width - 32), 16, Math.min(188, footY - 6), Ui.CYAN);
        } else {
            f.rightLevel(c, shortText(g.player.names.getOrDefault(survey.key, survey.spec.name), 30), g.width - 16, 16, Ui.CYAN);
            String[] tabKeys = {"journal.tab.fauna", "journal.tab.flora", "journal.tab.minerals"};
            for (int k = 0; k < 3; k++) {
                int filter = k;
                List<Species> group = survey.allSpecies().stream().filter(s -> s.kind == filter).toList();
                long known = group.stream().filter(s -> g.player.discovered.contains(s.id)).count();
                f.drawLevel(c, g.t(tabKeys[k], Map.of("known", known, "total", group.size())), 16 + k * 125, 34, k == kind ? Ui.GOLD : Ui.DIM);
            }
            List<Species> list = species();
            int start = Math.max(0, row - 9);
            for (int i = start; i < Math.min(list.size(), start + 10); i++) {
                Species s = list.get(i);
                int y = 52 + (i - start) * 14;
                if (i == row) Ui.selection(c, 12, y - 2, 166, 12, g.ticks);
                f.drawLevel(c, g.player.discovered.contains(s.id) ? shortText(s.name, 26) : g.t("journal.undiscovered"), 16, y, Ui.WHITE);
            }
            if (list.isEmpty()) f.drawLevel(c, g.t("journal.no_species"), 16, 60, Ui.DIM);
            else drawCard(g, c, list.get(row));
        }
        f.draw(c, foot, 16, footY, Ui.GREY);
    }
    private void drawCard(Game g, SceneCanvas c, Species s) {
        Font f = g.font;
        int cardW = g.width - 204;
        if (!g.player.discovered.contains(s.id)) {
            f.drawLevel(c, g.t("journal.unknown_title"), 190, 60, Ui.GOLD);
            f.drawLines(c, Ui.wrap(f, g.t("journal.unknown_hint"), cardW, g.langTag()), 190, 80, Ui.GREY);
            return;
        }
        if (portrait != null) {
            float scale = Math.min(2, Math.min(150f / portrait.width(), 55f / portrait.height()));
            c.draw(portrait, 282 - portrait.width() * scale / 2 + portrait.originX() * scale,
                    54 + portrait.originY() * scale, SceneDraw.plain().withScale(scale));
        }
        List<String> details = new ArrayList<>();
        details.add(s.name);
        details.add(s.kindName(g.messages()));
        if (s.body != null) {
            details.add(s.temperamentName(g.messages()) + " / " + s.dietText(g.messages()));
            details.add(s.noteText(g.messages()));
        } else {
            details.add(g.t("journal.yields", Map.of("item", g.catalog.name(g.messages(), s.yield))));
            details.add(g.t("journal.typical_yield", Map.of("count", s.yieldCount)));
        }
        int y = 118;
        boolean first = true;
        for (String detail : details) {
            for (String line : Ui.wrap(f, detail, cardW, g.langTag())) {
                int lh = Math.max(10, Math.min(15, f.lineHeight(line)));
                if (y + lh > 196) break;
                f.drawLevel(c, line, 190, y, first ? Ui.GOLD : Ui.GREY);
                y += lh;
                first = false;
            }
        }
    }
}
