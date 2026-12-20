package typinghog.hub;

import com.openggf.mods.scene.SceneCanvas;
import com.openggf.mods.scene.SceneDraw;
import com.openggf.mods.scene.SceneImage;
import java.util.List;
import typinghog.hub.model.Drill;
import typinghog.hub.model.Grades;
import typinghog.hub.model.Profile;
import typinghog.hub.model.SchoolMaterial;
import typinghog.hub.model.StoryBook;
import typinghog.hub.model.WordMenu;

/**
 * Records: every story act's best run (score, rank, speed, emerald, Boss Rush stars) per
 * game; the Typing School's grades; and the keyboard: lifetime per-key accuracy as a heatmap,
 * lifetime words per minute and the keys to practise. Left and Right (or typing ACTS, SCHOOL,
 * KEYS) change the page.
 */
final class RecordsScreen implements Screen {
    private final List<String> tabs = List.of("ACTS", "SCHOOL", "KEYS");
    private final WordMenu words = new WordMenu(List.of(WordMenu.Item.of("ACTS", "acts"),
            WordMenu.Item.of("SCHOOL", "school", "grades"), WordMenu.Item.of("KEYS", "keys", "keyboard"),
            WordMenu.Item.of("BACK", "back", "menu")));
    private final Keyboard keyboard = new Keyboard();
    private int tab;
    private int game;
    private long tabTick;

    @Override public String name() { return "RECORDS"; }

    void tab(String name) {
        int i = tabs.indexOf(name.toUpperCase());
        if (i >= 0) tab = i;
    }

    @Override public void open(HubScene hub) {
        words.clear();
        if (!hub.available(gameAt())) game = Math.max(0, List.of("s1", "s2", "s3k").indexOf(hub.game));
        hub.audio.theme(HubAudio.Theme.MENU);
    }

    private String gameAt() { return List.of("s1", "s2", "s3k").get(game); }

    @Override public void update(HubScene hub) {
        Controls in = hub.controls;
        if (in.left()) setTab(hub, tab - 1);
        if (in.right()) setTab(hub, tab + 1);
        if (tab == 0 && (in.up() || in.down())) {
            for (int step = 1; step <= 3; step++) {
                int g = Math.floorMod(game + (in.down() ? step : -step), 3);
                if (hub.available(List.of("s1", "s2", "s3k").get(g))) {
                    game = g;
                    hub.audio.cue(HubAudio.Cue.MOVE);
                    break;
                }
            }
        }
        if (in.backspace()) words.backspace();
        if (words.type(in.typed()) == WordMenu.Outcome.SELECTED) {
            if (words.selected() == 3) {
                hub.go(hub.menu);
                return;
            }
            setTab(hub, words.selected());
        }
        if (in.back() || in.accept()) {
            hub.audio.cue(HubAudio.Cue.BACK);
            hub.go(hub.menu);
        }
    }

    private void setTab(HubScene hub, int i) {
        tab = Math.floorMod(i, tabs.size());
        tabTick = hub.ticks;
        hub.audio.cue(HubAudio.Cue.MOVE);
    }

    @Override public void draw(HubScene hub, SceneCanvas c) {
        long t = hub.ticks;
        int w = c.width();
        hub.backdrop(c, 0.6f);
        String title = hub.msg("records.title");
        hub.header(c, title, "");
        boolean bilingual = !"en".equalsIgnoreCase(hub.languageTag());
        String[] tabKeywords = {words.items().get(0).label(), words.items().get(1).label(), words.items().get(2).label()};
        String[] tabGlosses = {hub.msg("records.tab.acts"), hub.msg("records.tab.school"), hub.msg("records.tab.keys")};
        boolean glossOwn = !bilingual || hub.font.coversAll(tabGlosses);
        int titleW = hub.font.measure(c, title, hub.font.covers(title) ? 2 : 1);
        int availTabsW = w - Math.max(110, 14 + titleW + 8) - 4;
        boolean[] showGloss = new boolean[tabKeywords.length];
        int[] tabWs = new int[tabKeywords.length];
        if (!bilingual) {
            for (int i = 0; i < tabKeywords.length; i++) tabWs[i] = hub.font.width(tabKeywords[i], 1) + 12;
        } else {
            int allTotal = 0;
            for (int i = 0; i < tabKeywords.length; i++) {
                boolean diff = !tabGlosses[i].equalsIgnoreCase(tabKeywords[i]);
                int wFull = hub.font.width(tabKeywords[i], 1)
                        + (diff ? 4 + hub.font.measure(c, tabGlosses[i], 1, glossOwn) : 0) + 10;
                allTotal += wFull + 4;
            }
            boolean allFit = allTotal <= availTabsW;
            int activeOnlyTotal = 0;
            for (int i = 0; i < tabKeywords.length; i++) {
                boolean diff = !tabGlosses[i].equalsIgnoreCase(tabKeywords[i]);
                boolean useGloss = diff && (allFit || i == tab);
                int pillW = hub.font.width(tabKeywords[i], 1)
                        + (useGloss ? 4 + hub.font.measure(c, tabGlosses[i], 1, glossOwn) : 0) + 10;
                activeOnlyTotal += pillW + 4;
                showGloss[i] = useGloss;
                tabWs[i] = pillW;
            }
            if (!allFit && activeOnlyTotal > availTabsW) {
                showGloss[tab] = false;
                tabWs[tab] = hub.font.width(tabKeywords[tab], 1) + 10;
            }
        }
        int totalTabW = 0;
        for (int tw : tabWs) totalTabW += tw + 4;
        int x = Math.min(w - totalTabW - 2, Math.max(110, 14 + titleW + 8));
        for (int i = 0; i < tabKeywords.length; i++) {
            String kw = tabKeywords[i];
            int lw = tabWs[i];
            boolean on = i == tab;
            Gfx.panel(c, x, 3, lw, 17, on ? 0xF02858C8 : 0xC0142454, on ? Gfx.GOLD : 0xFF5A8CF0);
            int pad = bilingual ? 5 : 6;
            hub.font.draw(c, kw, x + pad, 7, on ? Gfx.WHITE : Gfx.TEXT, 1);
            if (showGloss[i]) {
                String g = tabGlosses[i];
                int gx = x + pad + hub.font.width(kw, 1) + 4;
                int gh = hub.font.height(c, g, 1, glossOwn);
                int gy = glossOwn ? 7 : Math.max(1, 3 + (17 - gh) / 2);
                hub.font.drawPlain(c, g, gx, gy, on ? 0xFFD8E6FF : 0xFFA8BCE0, 1, glossOwn);
            }
            x += lw + 4;
        }
        switch (tab) {
            case 0 -> acts(hub, c, w, t);
            case 1 -> school(hub, c, w);
            default -> keys(hub, c, w, t);
        }
        hub.footer(c, words.buffer(), hub.msg(tab == 0 ? "records.footer.acts" : "records.footer.page"));
    }

    private void acts(HubScene hub, SceneCanvas c, int w, long t) {
        String g = gameAt();
        List<StoryBook.Stop> stops = hub.story.chapter(g);
        hub.font.shadow(c, HubScene.gameName(g), 10, 30, Gfx.GOLD, 1);
        hub.emeralds(c, w - 86, 28, hub.profile.emeraldCount(g));
        Gfx.panel(c, 6, 42, w - 12, 162);
        // Columns scale with the width: 150/214/250/304 on a 400-pixel screen.
        int best = w * 3 / 8, rank = w * 107 / 200, speed = w * 5 / 8, boss = w * 76 / 100;
        String[] cols = {hub.msg("records.col.zone"), hub.msg("records.col.best"), hub.msg("records.col.rank"),
                hub.msg("records.col.speed"), hub.msg("records.col.boss")};
        boolean colsOwn = hub.font.coversAll(cols);
        int colY = colsOwn ? 47 : 43;
        hub.font.drawText(c, cols[0], 14, colY, Gfx.DIM, 1, colsOwn);
        hub.font.drawText(c, cols[1], best, colY, Gfx.DIM, 1, colsOwn);
        hub.font.drawText(c, cols[2], rank - 8, colY, Gfx.DIM, 1, colsOwn);
        hub.font.drawText(c, cols[3], speed, colY, Gfx.DIM, 1, colsOwn);
        hub.font.drawText(c, cols[4], boss, colY, Gfx.DIM, 1, colsOwn);
        int rowTop = colsOwn ? 59 : 60;
        int rowH = stops.size() > 11 ? 11 : 13;
        SceneImage gem = hub.art.image("emerald");
        SceneImage star = hub.art.image("star");
        String sampleWpm = hub.msg("common.wpm", java.util.Map.of("wpm", 99));
        boolean wpmOwn = hub.font.covers(sampleWpm);
        int emerald = 0;
        for (int i = 0; i < stops.size(); i++) {
            StoryBook.Stop s = stops.get(i);
            int y = rowTop + i * rowH;
            boolean cleared = hub.profile.isCleared(g, s.zone(), s.act());
            String name = s.title().toUpperCase(java.util.Locale.ROOT) + " " + (s.act() + 1);
            int room = (best - 20) / HubFont.ADVANCE;
            if (name.length() > room) name = name.substring(0, Math.max(1, room - 1)).strip() + ".";
            hub.font.shadow(c, name, 14, y, cleared ? Gfx.WHITE : 0xFF8890A0, 1);
            Profile.Entry top = hub.profile.bestForAct(g, s.zone(), s.act());
            if (top != null) {
                hub.font.shadow(c, Long.toString(top.score()), best, y, Gfx.GOLD, 1);
                hub.font.shadow(c, top.grade(), rank, y, Grades.colour(top.grade()), 1);
                String wpm = hub.msg("common.wpm", java.util.Map.of("wpm", Math.round(top.wpm())));
                int wy = wpmOwn ? y : y - Math.max(0, (hub.font.height(c, wpm, 1, false) - 10) / 2);
                hub.font.drawText(c, wpm, speed, wy, Gfx.TEXT, 1, wpmOwn);
            } else {
                hub.font.shadow(c, "-", best, y, 0x80808898, 1);
            }
            int stars = hub.profile.stars(g, s.zone(), s.act());
            if (star != null && stars > 0) {
                c.draw(star, boss, y - 1);
                hub.font.shadow(c, "x" + stars, boss + 10, y, Gfx.GOLD, 1);
            }
            if (hub.profile.hasEmerald(g, s.zone(), s.act()) && gem != null) {
                c.draw(gem, w - 26, y - 1, SceneDraw.plain().withTint(HubArt.emeraldColour(emerald++)));
            }
        }
    }

    private void school(HubScene hub, SceneCanvas c, int w) {
        Gfx.panel(c, 6, 28, w - 12, 176);
        Drill[] drills = Drill.values();
        String[] names = new String[drills.length];
        for (int i = 0; i < drills.length; i++) names[i] = typinghog.ModText.drillName(hub.messages(), drills[i]);
        boolean own = hub.font.coversAll(names);
        int colW = (w - 12) / 2;
        for (int i = 0; i < drills.length; i++) {
            Drill d = drills[i];
            int col = i < 7 ? 0 : 1;
            int y = 36 + (i % 7) * 20;
            int x = 16 + col * colW;
            String grade = hub.profile.grade(d.name());
            String label = own ? names[i].toUpperCase(java.util.Locale.ROOT) : names[i];
            int gx = x + colW - 30;
            String fitLabel = hub.font.fitSingleLine(c, label, gx - x - 6, 1, own, hub.languageTag());
            int ly = own ? y + 3 : y + (15 - hub.font.height(c, fitLabel, 1, false)) / 2;
            hub.font.drawText(c, fitLabel, x, ly, d.exam() ? Gfx.GOLD : Gfx.TEXT, 1, own);
            c.fill(gx, y, 14, 15, 0xFF000000);
            c.fill(gx + 1, y + 1, 12, 13, Gfx.mix(Grades.colour(grade), 0xFF000000, 0.55f));
            hub.font.draw(c, grade == null ? "-" : grade, gx + 4, y + 3, Grades.colour(grade), 1);
        }
        String status = typinghog.hub.model.School.examUnlocked(hub.profile)
                ? hub.msg("records.school.exam_open")
                : hub.msg("records.school.drills_need_c",
                        java.util.Map.of("count", typinghog.hub.model.School.drillsBelowC(hub.profile)));
        boolean sOwn = hub.font.covers(status);
        hub.font.drawText(c, hub.font.fitSingleLine(c, status, w - 32, 1, sOwn, hub.languageTag()),
                16, sOwn ? 182 : 178, 0xFF80D0FF, 1, sOwn);
    }

    private void keys(HubScene hub, SceneCanvas c, int w, long t) {
        Profile p = hub.profile;
        Gfx.panel(c, 6, 28, w - 12, 176);
        String[] labels = {hub.msg("records.keys.lifetime_speed"), hub.msg("records.keys.accuracy"),
                hub.msg("records.keys.words_typed"), hub.msg("records.keys.acts_cleared")};
        String[] values = {hub.msg("common.wpm", java.util.Map.of("wpm", Math.round(p.lifetimeWpm()))),
                String.format(java.util.Locale.ROOT, "%.1f%%", p.lifetimeAccuracy() * 100),
                Long.toString(p.lifeWords()), p.actsCleared() + " / " + p.actsPlayed()};
        String weak = SchoolMaterial.weakKeys(p.keyHits(), p.keyMisses(), 5).toUpperCase(java.util.Locale.ROOT);
        String practise = hub.msg("records.keys.practise", java.util.Map.of("keys", String.join(" ", weak.split(""))));
        String legend = hub.msg("records.keys.legend");
        String bestPerf = p.bestPerfectCombo() > 0
                ? hub.msg("records.keys.best_perfect", java.util.Map.of("count", p.bestPerfectCombo())) : "";
        boolean statsOwn = hub.font.coversAll(labels) && hub.font.coversAll(values)
                && hub.font.coversAll(practise, legend, bestPerf);
        int keyH = statsOwn ? 16 : 12;
        int kbY = statsOwn ? 40 : 33;
        int key = Math.min(22, (w - 42) / 14);
        int kw = Keyboard.width(key);
        keyboard.draw(c, hub.font, hub.layout(), (w - kw) / 2, kbY, key, keyH, -1, p, t);
        int y = kbY + Keyboard.height(keyH) + (statsOwn ? 10 : 4);
        int statStep = statsOwn ? 12 : Math.min(18, Math.max(13, hub.font.height(c, labels[0], 1, false) - 1));
        int halfW = (w - 32) / 2;
        for (int i = 0; i < labels.length; i++) {
            int x = 16 + (i % 2) * halfW;
            int ly = y + (i / 2) * statStep;
            int valW = hub.font.measure(c, values[i], 1, statsOwn);
            String fitL = hub.font.fitSingleLine(c, labels[i], Math.max(40, halfW - valW - 10), 1, statsOwn, hub.languageTag());
            hub.font.drawText(c, fitL, x, ly, Gfx.TEXT, 1, statsOwn);
            hub.font.drawRight(c, values[i], x + halfW - 6, ly, Gfx.GOLD, 1, statsOwn);
        }
        int py = y + statStep * 2 + (statsOwn ? 4 : 2);
        hub.font.drawText(c, hub.font.fitSingleLine(c, practise, w - 36, 1, statsOwn, hub.languageTag()),
                20, py, 0xFF80D0FF, 1, statsOwn);
        // Legend.
        int lx = 20, ly = Math.min(190, py + (statsOwn ? 12 : statStep));
        for (double a : new double[] {0.75, 0.85, 0.92, 0.99}) {
            c.fill(lx, ly + (statsOwn ? 0 : 4), 10, 7, Keyboard.heatColour(a));
            lx += 12;
        }
        int bestW = bestPerf.isEmpty() ? 0 : hub.font.measure(c, bestPerf, 1, statsOwn);
        int legAvail = w - 24 - lx - (bestW > 0 ? bestW + 8 : 0);
        hub.font.drawText(c, hub.font.fitSingleLine(c, legend, Math.max(40, legAvail), 1, statsOwn, hub.languageTag()),
                lx + 4, ly, Gfx.DIM, 1, statsOwn);
        if (!bestPerf.isEmpty()) {
            hub.font.drawRight(c, bestPerf, w - 20, ly, Gfx.GOLD, 1, statsOwn);
        }
    }
}
