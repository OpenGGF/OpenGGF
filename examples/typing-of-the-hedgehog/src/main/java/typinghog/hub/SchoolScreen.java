package typinghog.hub;

import com.openggf.mods.scene.SceneCanvas;
import com.openggf.mods.scene.SceneImage;
import java.util.ArrayList;
import java.util.List;
import java.util.SplittableRandom;
import typinghog.core.TypingField;
import typinghog.hub.model.Drill;
import typinghog.hub.model.DrillSession;
import typinghog.hub.model.Grades;
import typinghog.hub.model.Handoff;
import typinghog.hub.model.School;
import typinghog.hub.model.WordMenu;

/**
 * Tails' Typing School, played entirely in the hub. Lessons on the left, graded drills on the
 * right; the Final Exam opens once every drill has a C. Tails (from a Sonic 2 or 3 &amp;
 * Knuckles ROM; a Flicky stands in for an S1-only session) instructs from the corner, and
 * a Sonic-blue keyboard shows the next key and, on the menu, your lifetime accuracy per key.
 *
 * <p>Drills run through {@link DrillSession}, which types with the course's own
 * {@code TypingField} and scores with its {@code Scorecard}. Escape leaves a drill ungraded.
 */
final class SchoolScreen implements Screen {
    private enum Mode { MENU, PLAY, RESULT }

    private static final int GRID_Y = 30;
    /** The drill arena's left edge; Tails and his speech bubble stand left of it. */
    private static final int ARENA_LEFT = 114;
    private static final int CELL_W = 95;
    private static final int CELL_H = 15;
    private static final int ROWS = 7;

    private final List<Drill> left = List.of(Drill.HOME_ROW, Drill.TOP_ROW, Drill.BOTTOM_ROW, Drill.NUMBERS,
            Drill.CAPITALS, Drill.PUNCTUATION, Drill.FINAL_EXAM);
    private final List<Drill> right = List.of(Drill.RING_RUSH, Drill.SUDDEN_DEATH, Drill.REFLEX, Drill.LONG_WORDS,
            Drill.PHRASES, Drill.BOSS_TRAINING, Drill.WEAK_KEYS);
    private final Keyboard keyboard = new Keyboard();

    private Mode mode = Mode.MENU;
    private int col;
    private int row;
    private WordMenu words;
    private DrillSession session;
    private String speechKey = "";
    private int speechVariant;
    private long speechTick;
    private long modeTick;
    private long shakeTick = -100;
    private boolean improved;
    private int sessions;
    private String typed = "";

    @Override public String name() {
        return switch (mode) {
            case MENU -> "SCHOOL";
            case PLAY -> "DRILL";
            case RESULT -> "GRADE";
        };
    }

    /** The drill under play (tests and tools). */
    DrillSession session() { return session; }

    @Override public void open(HubScene hub) {
        mode = Mode.MENU;
        modeTick = hub.ticks;
        List<WordMenu.Item> items = new ArrayList<>();
        for (Drill d : all()) items.add(WordMenu.Item.of(d.label, d.word, d.label));
        items.add(WordMenu.Item.of("BACK", "back", "menu"));
        words = new WordMenu(items);
        say(hub, "welcome", (int) (hub.ticks / 7));
        hub.say(typinghog.audio.VoiceLine.TAILS_WELCOME);
        hub.audio.theme(HubAudio.Theme.SCHOOL);
    }

    private List<Drill> all() {
        List<Drill> out = new ArrayList<>(left);
        out.addAll(right);
        return out;
    }

    private Drill selected() { return (col == 0 ? left : right).get(row); }

    private void say(HubScene hub, String key, int variant) {
        if (key == null || key.isEmpty()) return;
        if (key.equals(speechKey) && variant == speechVariant) return;
        speechKey = key;
        speechVariant = variant;
        speechTick = hub.ticks;
    }

    private String speechText(HubScene hub) {
        if (speechKey.isEmpty()) return "";
        return switch (speechKey) {
            case "welcome" -> hub.msg("tails.welcome." + Math.floorMod(speechVariant, 3));
            case "exam.locked" -> hub.msg("tails.exam.locked");
            case "exam.open" -> hub.msg("tails.exam.open");
            case "HOME_ROW" -> {
                var args = typinghog.hub.model.SchoolMaterial.tailsArgs(hub.layout());
                yield hub.msg("tails.home_row", java.util.Map.of(
                        "homeLeft", args.get("homeLeft"), "homeRight", args.get("homeRight"),
                        "bumpLeft", args.get("bumpLeft"), "bumpRight", args.get("bumpRight")));
            }
            case "BOTTOM_ROW" -> hub.msg("tails.bottom_row",
                    java.util.Map.of("bottom", typinghog.hub.model.SchoolMaterial.tailsArgs(hub.layout()).get("bottom")));
            case "quit" -> hub.msg("tails.quit");
            case "cheer" -> hub.msg("tails.cheer." + Math.floorMod(speechVariant, 4));
            case "oops" -> hub.msg("tails.oops." + Math.floorMod(speechVariant, 3));
            case "round.won" -> hub.msg("tails.round.won." + Math.floorMod(speechVariant, 3));
            case "round.lost" -> hub.msg("tails.round.lost." + Math.floorMod(speechVariant, 2));
            default -> {
                if (speechKey.startsWith("grade.")) {
                    String g = speechKey.substring(6).toLowerCase(java.util.Locale.ROOT);
                    yield hub.msg("tails.grade." + g + "." + Math.floorMod(speechVariant, 2));
                }
                yield hub.msg("tails." + speechKey.toLowerCase(java.util.Locale.ROOT));
            }
        };
    }

    @Override public void update(HubScene hub) {
        switch (mode) {
            case MENU -> menu(hub);
            case PLAY -> play(hub);
            case RESULT -> result(hub);
        }
    }

    // ---- menu -------------------------------------------------------------------------------

    private void menu(HubScene hub) {
        Controls in = hub.controls;
        Drill before = selected();
        if (in.up()) row = Math.floorMod(row - 1, ROWS);
        if (in.down()) row = Math.floorMod(row + 1, ROWS);
        if (in.left() || in.right()) col = 1 - col;
        if (in.backspace()) words.backspace();
        switch (words.type(in.typed())) {
            case REJECTED -> {
                shakeTick = hub.ticks;
                hub.audio.cue(HubAudio.Cue.ERROR);
            }
            case MOVED -> {
                hub.audio.cue(HubAudio.Cue.KEY);
                pointAt(words.cursor());
            }
            case SELECTED -> {
                if (words.selected() >= all().size()) {
                    hub.go(hub.menu);
                    return;
                }
                pointAt(words.selected());
                start(hub, selected());
                return;
            }
            default -> { }
        }
        if (selected() != before) {
            hub.audio.cue(HubAudio.Cue.MOVE);
            sayHint(hub, selected());
        }
        if (in.accept()) start(hub, selected());
        else if (in.back()) {
            hub.audio.cue(HubAudio.Cue.BACK);
            hub.go(hub.menu);
        }
    }

    private void pointAt(int index) {
        if (index < 0 || index >= all().size()) return;
        Drill d = all().get(index);
        col = left.contains(d) ? 0 : 1;
        row = (col == 0 ? left : right).indexOf(d);
    }

    private void sayHint(HubScene hub, Drill d) {
        if (d == Drill.FINAL_EXAM) {
            say(hub, School.examUnlocked(hub.profile) ? "exam.open" : "exam.locked", 0);
        } else {
            say(hub, d.name(), 0);
        }
    }

    /** Starts a drill (also the {@code drill:NAME} debug command). */
    void start(HubScene hub, Drill drill) {
        pointAt(all().indexOf(drill));
        if (drill == Drill.FINAL_EXAM && !School.examUnlocked(hub.profile)) {
            hub.refuse(hub.msg("school.refuse.exam_locked"));
            say(hub, "exam.locked", 0);
            return;
        }
        long seed = Handoff.seed(hub.profile.launches() * 31 + ++sessions, hub.ticks);
        List<DrillSession.Item> items = hub.material.items(drill, new SplittableRandom(seed), hub.profile.keyHits(),
                hub.profile.keyMisses(), hub.layout());
        if (items.isEmpty()) {
            hub.refuse(hub.msg("school.refuse.no_words"));
            return;
        }
        session = new DrillSession(drill, items, seed, hub.sessionPerfectCombo);
        mode = Mode.PLAY;
        modeTick = hub.ticks;
        typed = "";
        say(hub, drill.name(), 0);
        hub.say(HubScene.line("TAILS_" + drill.name()));
        hub.audio.cue(HubAudio.Cue.CONFIRM);
    }

    // ---- play -------------------------------------------------------------------------------

    private void play(HubScene hub) {
        Controls in = hub.controls;
        if (in.back()) {
            hub.sessionPerfectCombo = session.card().perfectCombo();
            if (hub.profile.recordPerfectCombo(session.card().bestPerfectCombo())) hub.save();
            session.abandon();
            mode = Mode.MENU;
            modeTick = hub.ticks;
            say(hub, "quit", 0);
            hub.audio.cue(HubAudio.Cue.BACK);
            return;
        }
        if (in.backspace()) session.backspace();
        List<DrillSession.Event> events = new ArrayList<>(session.type(in.typed()));
        events.addAll(session.tick());
        for (DrillSession.Event e : events) react(hub, e);
        if (session.phase() == DrillSession.Phase.FINISHED) finish(hub);
    }

    private void react(HubScene hub, DrillSession.Event e) {
        switch (e.signal()) {
            case KEY -> {
                keyboard.flash(hub.layout(), e.codePoint(), true, hub.ticks);
                hub.audio.cue(HubAudio.Cue.KEY);
            }
            case ERROR, RESTART -> {
                keyboard.flash(hub.layout(), e.codePoint(), false, hub.ticks);
                shakeTick = hub.ticks;
                hub.audio.cue(HubAudio.Cue.ERROR);
                if (e.signal() == DrillSession.Signal.RESTART || session.card().errors() % 4 == 1) {
                    say(hub, "oops", session.card().errors());
                    hub.say(session.card().errors() % 8 == 1 ? typinghog.audio.VoiceLine.TAILS_KEEP_GOING
                            : typinghog.audio.VoiceLine.TAILS_SLOW_DOWN);
                }
            }
            case PERFECT_TIER -> {
                int combo = e.codePoint();
                int bonus = typinghog.core.Scorecard.perfectTierBonus(combo);
                hub.toast(hub.msg("toast.perfect_tier", java.util.Map.of("combo", combo, "bonus", bonus)), Gfx.GOLD);
                hub.audio.cue(HubAudio.Cue.REGISTER);
            }
            case COMPLETE -> {
                hub.audio.cue(HubAudio.Cue.CONFIRM);
                int chain = session.card().chain();
                if (chain > 0 && chain % 6 == 0) {
                    say(hub, "cheer", chain / 6);
                    hub.say(chain % 12 == 0 ? typinghog.audio.VoiceLine.TAILS_AWESOME : typinghog.audio.VoiceLine.TAILS_GREAT);
                }
            }
            case ROUND_WON -> {
                hub.audio.cue(HubAudio.Cue.REGISTER);
                say(hub, "round.won", session.successes());
            }
            case ROUND_LOST, MISSED -> {
                hub.audio.cue(HubAudio.Cue.ERROR);
                if (e.signal() == DrillSession.Signal.ROUND_LOST) say(hub, "round.lost", session.completed());
            }
            default -> { }
        }
    }

    private void finish(HubScene hub) {
        mode = Mode.RESULT;
        modeTick = hub.ticks;
        typed = "";
        hub.sessionPerfectCombo = session.card().perfectCombo();
        boolean examWasOpen = School.examUnlocked(hub.profile);
        improved = School.record(hub.profile, session);
        hub.save();
        DrillSession.Result r = session.result();
        say(hub, "grade." + r.grade(), (int) hub.ticks);
        if (r.drill() == Drill.FINAL_EXAM && Grades.atLeast(r.grade(), "C")) {
            hub.say(typinghog.audio.VoiceLine.TAILS_EXAM_PASSED);
        } else {
            hub.say(HubScene.line("TAILS_GRADE_" + r.grade()));
        }
        if (!examWasOpen && School.examUnlocked(hub.profile)) hub.say(typinghog.audio.VoiceLine.TAILS_UNLOCKED);
    }

    // ---- result -----------------------------------------------------------------------------

    private void result(HubScene hub) {
        Controls in = hub.controls;
        long age = hub.ticks - modeTick;
        if (age == 24) hub.audio.cue(HubAudio.Cue.REGISTER);
        for (char c : in.typed().toCharArray()) if (Character.isLetter(c)) typed += Character.toLowerCase(c);
        if (typed.length() > 8) typed = typed.substring(typed.length() - 8);
        if (typed.endsWith("again") || typed.endsWith("retry")) {
            typed = "";
            start(hub, session.drill());
            return;
        }
        if ((in.accept() || in.back()) && age > 20) {
            mode = Mode.MENU;
            modeTick = hub.ticks;
            hub.audio.cue(HubAudio.Cue.CONFIRM);
            sayHint(hub, selected());
        }
    }

    // ---- drawing ----------------------------------------------------------------------------

    @Override public void draw(HubScene hub, SceneCanvas c) {
        long t = hub.ticks;
        Gfx.checker(c, 0, 0, c.width(), c.height(), 16, 0xFF14307C, 0xFF183A8C, t / 3);
        c.fill(0, 0, c.width(), c.height(), 0x40000820);
        switch (mode) {
            case MENU -> drawMenu(hub, c, t);
            case PLAY -> drawPlay(hub, c, t);
            case RESULT -> drawResult(hub, c, t);
        }
    }

    /** The drill grid's left edge: two {@link #CELL_W}-wide columns against the right edge. */
    private static int gridX(int width) { return width - 2 * CELL_W - 6; }

    /** Keycap size for the menu heatmap: smaller on narrow screens. */
    private static int heatKey(int width) { return width >= 380 ? 10 : 8; }

    private void drawMenu(HubScene hub, SceneCanvas c, long t) {
        int w = c.width();
        List<Drill> allDrills = all();
        String[] drillLabels = new String[allDrills.size()];
        for (int i = 0; i < allDrills.size(); i++) drillLabels[i] = typinghog.ModText.drillName(hub.messages(), allDrills.get(i));
        boolean gridOwn = hub.font.coversAll(drillLabels);
        String lessonsHead = hub.msg("school.lessons");
        String drillsHead = hub.msg("school.drills");
        boolean colHeadOwn = gridOwn && hub.font.coversAll(lessonsHead, drillsHead);
        int cellW = gridOwn ? CELL_W : (w >= 380 ? 100 : CELL_W);
        int cellH = colHeadOwn ? CELL_H : 15;
        int gx = w - 2 * cellW - 6;
        String headerRight = School.examUnlocked(hub.profile)
                ? hub.msg("school.header.exam_open")
                : hub.msg("school.header.drills_to_pass", java.util.Map.of("count", School.drillsBelowC(hub.profile)));
        hub.header(c, hub.msg(w >= 380 ? "school.title" : "school.title.short"), headerRight);
        String speechLine = speechText(hub);
        String yourKeys = hub.msg("school.your_keys");
        boolean ykOwn = hub.font.covers(yourKeys);
        int ykH = hub.font.height(c, yourKeys, 1, ykOwn);
        int ykY = ykOwn ? 136 : Math.min(134, 148 - ykH);
        int tailsY = ykOwn ? 132 : Math.min(126, ykY - 2);
        Hero.instructor(c, hub.art, hub.game, t, 28, tailsY, t - speechTick < 60);
        int bubbleX = 38, bubbleW = gx - 42;
        if (hub.font.layout(c, speechLine, bubbleW - 10, 1, hub.languageTag()).height() + 8 > 66) {
            bubbleX = 6;
            bubbleW = gx - 10;
        }
        Hero.speech(c, hub.font, speechLine, bubbleX, 25, bubbleW, 24, t - speechTick, hub.languageTag());
        // The lifetime heatmap, and the selected drill beside it.
        int key = heatKey(w);
        hub.font.drawText(c, yourKeys, 8, ykY, Gfx.GOLD, 1, ykOwn);
        keyboard.draw(c, hub.font, hub.layout(), 12, 150, key, 9, -1, hub.profile, t);
        int shake = t - shakeTick < 10 ? (int) Math.round(Math.sin((t - shakeTick) * 2.2) * 3) : 0;
        int headH = Math.max(hub.font.height(c, lessonsHead, 1, colHeadOwn), hub.font.height(c, drillsHead, 1, colHeadOwn));
        int headY = colHeadOwn ? GRID_Y - 4 : 21;
        int gridTop = colHeadOwn ? GRID_Y + 6 : Math.min(40, headY + headH - 1);
        hub.font.drawText(c, lessonsHead, gx + 4, headY, 0xFF80D0FF, 1, colHeadOwn);
        hub.font.drawText(c, drillsHead, gx + cellW + 4, headY, 0xFF80D0FF, 1, colHeadOwn);
        for (int ci = 0; ci < 2; ci++) {
            List<Drill> list = ci == 0 ? left : right;
            for (int ri = 0; ri < list.size(); ri++) {
                Drill d = list.get(ri);
                int index = allDrills.indexOf(d);
                int x = gx + ci * cellW + shake, y = gridTop + ri * cellH;
                boolean on = ci == col && ri == row;
                boolean locked = d == Drill.FINAL_EXAM && !School.examUnlocked(hub.profile);
                if (on) Gfx.highlight(c, x, y, cellW - 3, cellH - 2, t);
                else Gfx.panel(c, x, y, cellW - 3, cellH - 2, 0xC0101C48, d.exam() ? Gfx.GOLD_DARK : 0xFF3058B0);
                String raw = drillLabels[index];
                String label = gridOwn ? raw.toUpperCase(java.util.Locale.ROOT) : raw;
                String fitLabel = hub.font.fitSingleLine(c, label, cellW - 20, 1, gridOwn, hub.languageTag());
                int ly = gridOwn ? y + 2 : y + (cellH - 2 - hub.font.height(c, fitLabel, 1, false)) / 2;
                hub.font.drawText(c, fitLabel, x + 4, ly, locked ? 0xFF687088 : on ? Gfx.WHITE : Gfx.TEXT, 1, gridOwn);
                if (gridOwn && on && words.matched(index) > 0 && words.spelling(index).equalsIgnoreCase(d.word)) {
                    hub.font.draw(c, fitLabel.substring(0, Math.min(fitLabel.length(), words.matched(index))), x + 4, ly,
                            Gfx.TYPED, 1);
                }
                String grade = hub.profile.grade(d.name());
                if (locked) {
                    SceneImage lock = hub.art.image("lock");
                    if (lock != null) c.draw(lock, x + cellW - 15, y + 1);
                } else if (grade != null) {
                    badge(hub, c, grade, x + cellW - 15, y);
                }
            }
        }
        String footerHint = hub.msg("school.footer");
        int footerY = hub.footerTop(c, footerHint);
        Drill d = selected();
        int ix = 12 + Keyboard.width(key) + 12, iy = gridTop + ROWS * cellH + 3, iw = w - ix - 6;
        int infoBottom = footerY - 2;
        Gfx.panel(c, ix, iy, iw, infoBottom - iy);
        String selName = typinghog.ModText.drillName(hub.messages(), d);
        String best = hub.profile.grade(d.name());
        String bestText = best == null ? hub.msg("school.not_tried")
                : hub.msg("school.best_grade", java.util.Map.of("grade", best));
        String descText = describe(hub, d, hub.layout());
        boolean infoOwn = hub.font.coversAll(selName, bestText, descText);
        String titleShown = infoOwn ? selName.toUpperCase(java.util.Locale.ROOT) : selName;
        int bestW = hub.font.measure(c, bestText, 1, infoOwn);
        hub.font.drawText(c, hub.font.fitSingleLine(c, titleShown, Math.max(40, iw - bestW - 16), 1, infoOwn, hub.languageTag()),
                ix + 6, iy + (infoOwn ? 5 : 2), Gfx.GOLD, 1, infoOwn);
        hub.font.drawRight(c, bestText, w - 12, iy + (infoOwn ? 5 : 2), Grades.colour(best), 1, infoOwn);
        int titleH = hub.font.height(c, titleShown, 1, infoOwn);
        int ly = iy + (infoOwn ? 17 : Math.max(13, titleH - 5));
        HubFont.Block descBlock = hub.font.layout(c, descText, iw - 12, 1, hub.languageTag(), !infoOwn, 10);
        var descLines = new java.util.ArrayList<>(descBlock.lines());
        int linePitch = infoOwn ? descBlock.lineHeight() : Math.max(12, descBlock.lineHeight() - 5);
        while (descLines.size() > 1 && ly + (descLines.size() - 1) * linePitch + descBlock.lineHeight() - 5 > infoBottom) {
            descLines.removeLast();
        }
        hub.font.drawBlock(c, new HubFont.Block(descLines, descBlock.ownFont(), linePitch),
                ix + 6, ly, iw - 12, Gfx.TEXT, 1, typinghog.ModText.isRtl(hub.languageTag()));
        hub.footer(c, words.buffer(), footerHint);
    }

    /** The row lessons name the player's own keys: Q S D F G H J K L M on AZERTY. */
    private static String describe(HubScene hub, Drill d, typinghog.core.KeyLayout layout) {
        return switch (d) {
            case HOME_ROW -> hub.msg("school.desc.home_row", java.util.Map.of("keys", spaced(layout.homeRow())));
            case TOP_ROW -> hub.msg("school.desc.top_row", java.util.Map.of("keys", spaced(layout.topRow())));
            case BOTTOM_ROW -> hub.msg("school.desc.bottom_row", java.util.Map.of("keys", spaced(layout.bottomRow())));
            default -> hub.msg("school.desc." + d.name().toLowerCase(java.util.Locale.ROOT));
        };
    }

    private static String spaced(String letters) {
        return String.join(" ", letters.toUpperCase(java.util.Locale.ROOT).split(""));
    }

    private void badge(HubScene hub, SceneCanvas c, String grade, int x, int y) {
        int colour = Grades.colour(grade);
        c.fill(x, y, 11, 12, 0xFF000000);
        c.fill(x + 1, y + 1, 9, 10, Gfx.mix(colour, 0xFF000000, 0.55f));
        hub.font.draw(c, grade, x + 3, y + 2, colour, 1);
    }

    private void drawPlay(HubScene hub, SceneCanvas c, long t) {
        Drill d = session.drill();
        int w = c.width();
        String right;
        if (d.seconds > 0) {
            int left = Math.max(0, d.seconds * 60 - session.playRows());
            String clock = String.format(java.util.Locale.ROOT, "%d:%02d", left / 3600, left / 60 % 60);
            right = hub.msg("school.play.time", java.util.Map.of("time", clock));
        } else {
            right = Math.min(session.total(), session.completed() + (session.current() != null ? 1 : 0)) + " / "
                    + session.total();
        }
        String drillTitle = typinghog.ModText.drillName(hub.messages(), d);
        hub.header(c, hub.font.covers(drillTitle) ? drillTitle.toUpperCase(java.util.Locale.ROOT) : drillTitle, right);
        var card = session.card();
        int wpmVal = (int) Math.round(card.wpm());
        int accVal = (int) Math.round(card.accuracy() * 100);
        int chainVal = card.chain();
        int playBubbleW = hub.font.covers(speechText(hub)) ? 104 : 126;
        int hudX = Math.max(ARENA_LEFT + 4, 6 + playBubbleW + 6);
        int maxHudW = w - hudX - 6;
        String hud;
        if (card.perfectCombo() >= 2) {
            String full = hub.msg("school.play.hud.full", java.util.Map.of(
                    "wpm", wpmVal, "acc", accVal, "chain", chainVal, "perf", card.perfectCombo(), "score", card.score()));
            String withPerf = hub.msg("school.play.hud.perf", java.util.Map.of(
                    "wpm", wpmVal, "acc", accVal, "chain", chainVal, "perf", card.perfectCombo()));
            String base = hub.msg("school.play.hud.base", java.util.Map.of(
                    "wpm", wpmVal, "acc", accVal, "chain", chainVal));
            hud = hub.font.measure(c, full, 1) <= maxHudW ? full
                    : hub.font.measure(c, withPerf, 1) <= maxHudW ? withPerf : base;
        } else {
            String withScore = hub.msg("school.play.hud.score", java.util.Map.of(
                    "wpm", wpmVal, "acc", accVal, "chain", chainVal, "score", card.score()));
            String base = hub.msg("school.play.hud.base", java.util.Map.of(
                    "wpm", wpmVal, "acc", accVal, "chain", chainVal));
            hud = hub.font.measure(c, withScore, 1) <= maxHudW ? withScore : base;
        }
        boolean hudOwn = hub.font.covers(hud);
        String fitHud = hub.font.fitSingleLine(c, hud, maxHudW, 1, hudOwn, hub.languageTag());
        int hudY = hudOwn ? 28 : 24;
        hub.font.drawText(c, fitHud, hudX, hudY, Gfx.TEXT, 1, hudOwn);
        int hudBottom = hudY + hub.font.height(c, fitHud, 1, hudOwn);
        Hero.instructor(c, hub.art, hub.game, t, 24, 141, t - speechTick < 60);
        Hero.speech(c, hub.font, speechText(hub), 6, 24, playBubbleW, 20, t - speechTick, hub.languageTag());
        int shake = t - shakeTick < 10 ? (int) Math.round(Math.sin((t - shakeTick) * 2.2) * 3) : 0;
        int cx = ARENA_LEFT + (w - ARENA_LEFT - 6) / 2;
        if (session.phase() == DrillSession.Phase.READY) {
            String word = hub.msg(session.rows() < 50 ? "school.play.ready" : "school.play.go");
            boolean wOwn = hub.font.covers(word);
            int wScale = wOwn && hub.font.width(word, 3) <= w - ARENA_LEFT - 12 ? 3 : 2;
            int wx = Math.max(ARENA_LEFT + 4, cx - hub.font.measure(c, word, wScale, wOwn) / 2);
            hub.font.drawOutline(c, word, wx, 70, session.rows() < 50 ? Gfx.WHITE : Gfx.GOLD,
                    0xFF0A1440, wScale, wOwn);
        } else {
            arena(hub, c, cx, shake, t, hudBottom);
        }
        int key = w >= 380 ? 17 : 15;
        int kw = Keyboard.width(key);
        keyboard.draw(c, hub.font, hub.layout(), (w - kw) / 2, 144, key, 13, session.expected(), null, t);
    }

    private void arena(HubScene hub, SceneCanvas c, int cx, int shake, long t, int hudBottom) {
        DrillSession.Item item = session.current();
        List<TypingField.Target> targets = session.targets();
        int rowsLeft = session.rowsLeft();
        if (item == null || targets.isEmpty()) {
            if (session.drill() == typinghog.hub.model.Drill.REFLEX) {
                hub.font.drawCentred(c, hub.msg("school.play.wait"), cx, 80, 0x90FFFFFF, 1);
            }
            return;
        }
        switch (item.kind()) {
            case QUIZ -> {
                int aw = c.width() - ARENA_LEFT - 6;
                var question = hub.font.wrap(item.display(), aw - 12, 1);
                String quizTitle = hub.msg("school.play.quiz_title");
                boolean qOwn = hub.font.covers(quizTitle);
                int qTitleH = qOwn ? 11 : Math.max(12, hub.font.height(c, quizTitle, 1, false));
                int topY = Math.max(38, hudBottom + 2);
                Gfx.panel(c, ARENA_LEFT, topY, aw, qTitleH + 6 + question.size() * 10, 0xE0401018, 0xFFFF6040);
                hub.font.drawText(c, quizTitle, ARENA_LEFT + 6, topY + (qOwn ? 4 : 1), 0xFFFF9080, 1, qOwn);
                int qy = topY + qTitleH + 4;
                for (String line : question) {
                    hub.font.shadow(c, line, ARENA_LEFT + 6, qy, Gfx.WHITE, 1);
                    qy += 10;
                }
                int n = targets.size();
                int widest = 0;
                for (TypingField.Target target : targets) widest = Math.max(widest, hub.font.width(target.prompt().display(), 1) + 10);
                boolean side = widest * n <= aw;
                for (int i = 0; i < n; i++) {
                    TypingField.Target target = targets.get(i);
                    int px = side ? ARENA_LEFT + aw * (2 * i + 1) / (2 * n) : ARENA_LEFT + aw / 2;
                    int py = side ? Math.max(qy + 8, 92) : qy + 6 + i * 15;
                    boolean locked = target.id() == session.lockedId();
                    Gfx.plate(c, hub.font, target.prompt().display(), target.progress(), px, py,
                            locked ? Gfx.GOLD : 0xFFE0E0E0, 1, locked ? shake : 0);
                }
            }
            case LETTER -> {
                int index = session.completed() * 7 + 3;
                int px = ARENA_LEFT + 26 + Math.floorMod(index * 53, c.width() - ARENA_LEFT - 58);
                int py = 48 + Math.floorMod(index * 29, 60);
                float fade = rowsLeft < 0 ? 1 : Math.min(1, rowsLeft / 30f);
                int rim = Gfx.alpha(0xFFFF6040, 0.4f + 0.6f * fade);
                Gfx.plate(c, hub.font, item.display(), 0, px, py, rim, 3, shake);
            }
            default -> {
                String label = switch (item.kind()) {
                    case PRACTICE -> hub.msg("school.play.practice");
                    case TALK_BACK -> hub.msg("school.play.talk_back");
                    default -> null;
                };
                int plateY = 64;
                if (label != null) {
                    boolean lOwn = hub.font.covers(label);
                    int labelY = Math.max(46, hudBottom + 2);
                    hub.font.drawCentred(c, hub.font.fitSingleLine(c, label, c.width() - ARENA_LEFT - 12, 1, lOwn, hub.languageTag()),
                            cx, labelY, item.kind() == DrillSession.Kind.TALK_BACK ? 0xFFFF9080 : 0xFF80D0FF, 1, lOwn);
                    plateY = Math.max(64, labelY + hub.font.height(c, label, 1, lOwn) + 2);
                }
                TypingField.Target target = targets.getFirst();
                String text = target.prompt().display();
                int scale = hub.font.width(text, 2) + 16 > c.width() - ARENA_LEFT - 6 ? 1 : 2;
                int progress = displayProgress(target, item);
                Gfx.plate(c, hub.font, text, progress, cx, plateY, target.id() == session.lockedId() ? Gfx.GOLD : 0xFFE0E0E0,
                        scale, shake);
                List<String> next = session.upcoming(3);
                int ny = plateY + Gfx.plateHeight(scale) + 8;
                for (int i = 0; i < next.size(); i++) {
                    if (ny + i * 11 > 124) break;
                    int alpha = 200 - i * 60;
                    String upcoming = next.get(i);
                    int room = (c.width() - ARENA_LEFT - 12) / HubFont.ADVANCE;
                    if (upcoming.length() > room) upcoming = upcoming.substring(0, Math.max(1, room - 1)).strip() + ".";
                    hub.font.centred(c, upcoming, cx, ny + i * 11, (alpha << 24) | 0xC8D0E8, 1);
                }
            }
        }
        if (rowsLeft >= 0 && session.drill().seconds == 0) {
            int limit = switch (item.kind()) {
                case LETTER -> DrillSession.REFLEX_WINDOW;
                case PRACTICE -> DrillSession.PRACTICE_ROWS;
                case TALK_BACK -> DrillSession.TALK_BACK_ROWS;
                default -> DrillSession.QUIZ_ROWS;
            };
            Gfx.meter(c, ARENA_LEFT + 6, 134, c.width() - ARENA_LEFT - 18, 3, rowsLeft / (double) limit, rowsLeft < limit / 4 ? Gfx.RED : Gfx.GOLD);
        }
    }

    /** Display characters already typed: walks the display, skipping characters the typed form drops. */
    private static int displayProgress(TypingField.Target target, DrillSession.Item item) {
        String display = target.prompt().display();
        int typedChars = target.progress();
        int done = 0, shown = 0;
        while (shown < display.length() && done < typedChars) {
            char ch = display.charAt(shown);
            if (!typinghog.core.Prompt.skipped(ch, item.punctuation())) done++;
            shown++;
        }
        return shown;
    }

    private void drawResult(HubScene hub, SceneCanvas c, long t) {
        DrillSession.Result r = session.result();
        long age = t - modeTick;
        int w = c.width();
        String drillTitle = typinghog.ModText.drillName(hub.messages(), r.drill());
        hub.header(c, hub.font.covers(drillTitle) ? drillTitle.toUpperCase(java.util.Locale.ROOT) : drillTitle,
                hub.msg("school.result.header"));
        String[] labels = {hub.msg("school.result.label.speed"), hub.msg("school.result.label.accuracy"),
                hub.msg("school.result.label.words"), hub.msg("school.result.label.best_chain"),
                hub.msg("school.result.label.best_perfect"), hub.msg("school.result.label.score")};
        String[] values = {hub.msg("common.wpm", java.util.Map.of("wpm", Math.round(r.wpm()))),
                String.format(java.util.Locale.ROOT, "%.1f%%", r.accuracy() * 100),
                r.completed() + (r.total() > 0 ? " / " + r.total() : ""), Integer.toString(r.bestChain()),
                Integer.toString(r.bestPerfectCombo()), Long.toString(r.score())};
        if (r.drill() == Drill.REFLEX) {
            labels[0] = hub.msg("school.result.label.reaction");
            values[0] = hub.msg("school.result.value.ms", java.util.Map.of("ms", Math.round(r.reactionMs())));
            labels[2] = hub.msg("school.result.label.letters_hit");
        }
        if (r.drill() == Drill.BOSS_TRAINING) {
            labels[2] = hub.msg("school.result.label.rounds_won");
            values[2] = r.successes() + " / " + r.total();
        }
        boolean statsOwn = hub.font.coversAll(labels) && hub.font.coversAll(values);
        // The report card sits on the right, up to 200 wide (232 for wider scripts); Tails reads it out on the left.
        int pw = Math.min(statsOwn ? 200 : 234, w - 120), px = w - pw - 6;
        Hero.instructor(c, hub.art, hub.game, t, 30, 132, t - speechTick < 60);
        Hero.speech(c, hub.font, speechText(hub), 6, 30, Math.min(140, px - 12), 24, t - speechTick, hub.languageTag());
        Gfx.panel(c, px, 28, pw, 158);
        int tx = px + 8;
        int valRight = w - 66;
        int rowStep = statsOwn ? 12 : Math.min(15, Math.max(12, hub.font.height(c, labels[0], 1, false) - 2));
        for (int i = 0; i < labels.length; i++) {
            if (age < 6 + i * 4L) break;
            int ry = 35 + i * rowStep;
            int valW = hub.font.measure(c, values[i], 1, statsOwn);
            int maxLabelW = Math.max(40, valRight - tx - valW - 6);
            hub.font.drawText(c, hub.font.fitSingleLine(c, labels[i], maxLabelW, 1, statsOwn, hub.languageTag()),
                    tx, ry, Gfx.TEXT, 1, statsOwn);
            hub.font.drawRight(c, values[i], valRight, ry, Gfx.WHITE, 1, statsOwn);
        }
        int afterRows = 35 + labels.length * rowStep + 2;
        if (r.failed()) {
            String failed = hub.msg("school.result.failed");
            hub.font.drawText(c, hub.font.fitSingleLine(c, failed, pw - 16, 1, hub.font.covers(failed), hub.languageTag()),
                    tx, Math.min(130, afterRows), Gfx.RED, 1);
            afterRows += 13;
        }
        if (age >= 24) {
            long g = age - 24;
            int s = g < 8 ? (int) (5 + (8 - g)) : 5;
            String grade = r.grade();
            int gx = w - 38 - hub.font.width(grade, s) / 2, gy = 64 - (HubFont.H * s) / 3;
            for (int dy = -1; dy <= 1; dy++)
                for (int dx = -1; dx <= 1; dx++)
                    if (dx != 0 || dy != 0) hub.font.draw(c, grade, gx + dx * 2, gy + dy * 2, 0xFF101028, s);
            hub.font.draw(c, grade, gx, gy, Grades.colour(grade), s);
            String gradeHead = hub.msg("school.result.grade");
            hub.font.drawCentred(c, gradeHead, w - 38, hub.font.covers(gradeHead) ? 36 : 31, Gfx.DIM, 1);
            if (improved && (t / 8) % 2 == 0) {
                String nb = hub.msg("school.result.new_best");
                hub.font.drawText(c, hub.font.fitSingleLine(c, nb, pw - 16, 1, hub.font.covers(nb), hub.languageTag()),
                        tx, Math.min(144, afterRows), Gfx.GOLD, 1);
                afterRows += 14;
            }
            if (r.drill() == Drill.FINAL_EXAM && Grades.atLeast(r.grade(), "C")) {
                String grad = hub.msg("school.result.graduated");
                hub.font.drawText(c, hub.font.fitSingleLine(c, grad, pw - 16, 1, hub.font.covers(grad), hub.languageTag()),
                        tx, Math.min(156, afterRows), 0xFF60FF70, 1);
            } else if (School.examUnlocked(hub.profile) && r.drill() != Drill.FINAL_EXAM && improved) {
                String open = hub.msg("school.result.exam_open");
                hub.font.drawText(c, hub.font.fitSingleLine(c, open, pw - 16, 1, hub.font.covers(open), hub.languageTag()),
                        tx, Math.min(156, afterRows), 0xFF80D0FF, 1);
            }
        }
        // The keys this drill missed.
        String missedText = hub.msg("school.result.missed", java.util.Map.of("keys", missed(hub, session)));
        boolean mOwn = hub.font.covers(missedText);
        hub.font.drawText(c, hub.font.fitSingleLine(c, missedText, pw - 16, 1, mOwn, hub.languageTag()),
                tx, mOwn ? 168 : 164, Gfx.DIM, 1, mOwn);
        if (age > 20 && (t / 20) % 3 != 0) {
            String hint = hub.msg("school.result.hint");
            HubFont.Block hintBlock = hub.font.layout(c, hint, w - 16, 1, hub.languageTag(), false, 10);
            int hy = Math.min(c.height() - hintBlock.height() - 2, 192);
            hub.font.drawBlockCentred(c, hintBlock, w / 2, hy, Gfx.WHITE, 1);
        }
    }

    private static String missed(HubScene hub, DrillSession s) {
        String space = hub.msg("school.result.space_key");
        StringBuilder out = new StringBuilder();
        s.misses().asMap().entrySet().stream().sorted((a, b) -> Long.compare(b.getValue(), a.getValue())).limit(6)
                .forEach(e -> out.append(e.getKey() == ' ' ? space : String.valueOf(Character.toUpperCase(e.getKey())))
                        .append(' '));
        return out.isEmpty() ? hub.msg("school.result.missed_none") : out.toString().strip();
    }
}
