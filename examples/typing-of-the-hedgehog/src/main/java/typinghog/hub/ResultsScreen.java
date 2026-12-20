package typinghog.hub;

import com.openggf.mods.scene.SceneBackdrop;
import com.openggf.mods.scene.SceneCanvas;
import com.openggf.mods.scene.SceneDraw;
import com.openggf.mods.scene.SceneImage;
import java.util.List;
import typinghog.hub.model.Grades;
import typinghog.hub.model.Handoff;
import typinghog.hub.model.Profile;
import typinghog.hub.model.ResultMerge;
import typinghog.hub.model.StoryBook;
import typinghog.save.ActResult;
import typinghog.save.LaunchIntent;

/**
 * What the act came to, shown when gameplay hands back: score, words per minute, accuracy,
 * best chain and kills count up one line at a time with the ROM's tally clicks, then the rank
 * letter slams down. New records, a won emerald, a newly opened stop and Boss Rush stars
 * follow. A Boss Rush carries on to its next boss from here.
 *
 * <p>Enter returns to the mode's screen; AGAIN replays the act; NEXT starts the next story stop.
 */
final class ResultsScreen implements Screen {
    private static final int SLIDE = 16;
    private static final int LINE = 22;
    private static final int LINES = 6;

    private ResultMerge.Outcome outcome;
    private Handoff.Rush rushNext;
    private boolean rushDone;
    private boolean rushOver;
    private int rushPlace;
    private long rushScore;
    private long opened;
    private boolean skipped;
    private boolean rankPlayed;
    private boolean extrasPlayed;
    private SceneBackdrop backdrop;
    private String typed = "";

    @Override public String name() { return "RESULTS"; }

    /** Takes a merged result and works out where a Boss Rush goes next. */
    void show(HubScene hub, ResultMerge.Outcome merged, Handoff.Rush rush) {
        outcome = merged;
        rushNext = null;
        rushDone = false;
        rushOver = false;
        rushPlace = 0;
        ActResult r = merged.result();
        boolean ours = rush != null && r.mode() == LaunchIntent.Mode.BOSS_RUSH && rush.game().equals(r.game())
                && !rush.finished() && rush.nextZone() == r.zone() && rush.nextAct() == r.act();
        if (!ours) {
            hub.ctx.storage().delete(Handoff.RUSH);
            return;
        }
        Handoff.Rush after = r.cleared() ? rush.won(r.score()) : rush;
        rushScore = after.score() + (r.cleared() ? 0 : r.score());
        if (r.cleared() && !after.finished()) {
            rushNext = after;
            hub.ctx.storage().write(Handoff.RUSH, after.encode());
            return;
        }
        rushDone = r.cleared();
        rushOver = !r.cleared();
        hub.ctx.storage().delete(Handoff.RUSH);
        rushPlace = hub.profile.file(Profile.rushTable(r.game(), merged.difficulty()),
                new Profile.Entry(rushScore, r.grade(), r.wpm()));
        hub.save();
    }

    /** A made-up result for screenshots and tests ({@code sample}, {@code fail} or {@code emerald}). */
    void sample(HubScene hub, String kind) {
        // A railed stop: the running game's first, else the first of any game (S3K ships none yet).
        StoryBook.Stop stop = null;
        for (StoryBook.Stop s : hub.story.chapter(hub.game)) if (stop == null && hub.railed(s)) stop = s;
        for (StoryBook.Stop s : hub.story.stops()) if (stop == null && hub.railed(s)) stop = s;
        String game = stop == null ? hub.game : stop.game();
        int zone = stop == null ? 0 : stop.zone(), act = stop == null ? 0 : stop.act();
        boolean fail = kind.equals("fail");
        ActResult r = new ActResult(LaunchIntent.Mode.STORY, game, zone, act, !fail, fail ? 8150 : 48620,
                fail ? 31.4 : 58.7, fail ? 0.88 : 0.973, fail ? 6 : 23, fail ? 21 : 64, fail ? 4 : 1, 3, fail ? 0 : 27,
                fail ? "D" : "A", fail ? 0 : 21700, !fail, "", "", fail ? 4 : 18, fail ? 8 : 28);
        outcome = new ResultMerge.Outcome(r, hub.profile.difficulty(), "sample", fail ? 0 : 1, 41200, !fail,
                kind.equals("emerald") || kind.equals("sample"), 0);
        rushNext = null;
        rushDone = rushOver = false;
    }

    @Override public void open(HubScene hub) {
        opened = hub.ticks;
        skipped = false;
        rankPlayed = false;
        extrasPlayed = false;
        typed = "";
        ActResult r = outcome.result();
        backdrop = hub.art.zoneBackdrop(r.game(), r.zone(), r.act());
        hub.audio.theme(r.cleared() || r.mode() == LaunchIntent.Mode.ENDLESS ? HubAudio.Theme.CLEAR : HubAudio.Theme.GAME_OVER);
    }

    private int rankTick() { return SLIDE + LINES * LINE + 10; }

    @Override public void update(HubScene hub) {
        long age = hub.ticks - opened;
        if (!skipped && age > SLIDE && age < SLIDE + LINES * LINE && age % 3 == 0) hub.audio.cue(HubAudio.Cue.TALLY);
        if (!rankPlayed && (skipped || age >= rankTick())) {
            rankPlayed = true;
            hub.audio.cue(HubAudio.Cue.REGISTER);
            ActResult r = outcome.result();
            if (r.cleared() || r.mode() == LaunchIntent.Mode.ENDLESS) hub.say(HubScene.line("ANNOUNCER_RANK_" + r.grade()));
            if (outcome.place() == 1 && r.score() > outcome.previousBest()) hub.say(typinghog.audio.VoiceLine.ANNOUNCER_NEW_RECORD);
            if (outcome.newEmerald()) {
                hub.say(hub.profile.emeraldCount(r.game()) >= Profile.EMERALDS
                        ? typinghog.audio.VoiceLine.ANNOUNCER_ALL_EMERALDS : typinghog.audio.VoiceLine.ANNOUNCER_EMERALD);
            }
            if (outcome.firstClear() && chapterDone(hub, r.game())) hub.say(typinghog.audio.VoiceLine.ANNOUNCER_CHAPTER_CLEAR);
        }
        if (!extrasPlayed && (skipped || age >= rankTick() + 30)) {
            extrasPlayed = true;
            if (outcome.newEmerald()) hub.audio.theme(HubAudio.Theme.EMERALD);
        }
        Controls in = hub.controls;
        for (char c : in.typed().toCharArray()) {
            if (Character.isLetter(c)) typed = (typed + Character.toLowerCase(c));
            if (typed.length() > 8) typed = typed.substring(typed.length() - 8);
        }
        if (in.backspace() && !typed.isEmpty()) typed = typed.substring(0, typed.length() - 1);
        if (typed.endsWith("again") || typed.endsWith("retry")) {
            typed = "";
            if (finished(age)) again(hub);
            return;
        }
        if (typed.endsWith("next")) {
            typed = "";
            if (finished(age)) next(hub);
            return;
        }
        if (in.accept() || in.back()) {
            if (!finished(age)) {
                skipped = true;
                return;
            }
            carryOn(hub);
        }
    }

    /** True when every playable stop of {@code game}'s chapter is cleared. */
    private static boolean chapterDone(HubScene hub, String game) {
        for (StoryBook.Stop stop : hub.story.chapter(game)) {
            if (hub.railed(stop) && !hub.profile.isCleared(game, stop.zone(), stop.act())) return false;
        }
        return true;
    }

    private boolean finished(long age) { return skipped || age >= rankTick() + 30; }

    private void again(HubScene hub) {
        ActResult r = outcome.result();
        if (r.mode() == LaunchIntent.Mode.BOSS_RUSH) {
            carryOn(hub);
            return;
        }
        hub.audio.cue(HubAudio.Cue.CONFIRM);
        hub.play(r.mode(), r.game(), r.zone(), r.act(), 1);
    }

    private void next(HubScene hub) {
        ActResult r = outcome.result();
        List<StoryBook.Stop> chapter = hub.story.chapter(r.game());
        for (int i = 0; i + 1 < chapter.size(); i++) {
            StoryBook.Stop s = chapter.get(i);
            if (s.zone() == r.zone() && s.act() == r.act()) {
                for (int j = i + 1; j < chapter.size(); j++) {
                    StoryBook.Stop n = chapter.get(j);
                    StoryBook.State st = StoryBook.state(chapter, j, hub.profile.cleared(r.game()), hub::railed);
                    if (st == StoryBook.State.OPEN || st == StoryBook.State.CLEARED) {
                        hub.play(LaunchIntent.Mode.STORY, n.game(), n.zone(), n.act(), 1);
                        return;
                    }
                }
            }
        }
        hub.refuse(hub.msg("results.refuse.no_next"));
    }

    private void carryOn(HubScene hub) {
        hub.audio.cue(HubAudio.Cue.CONFIRM);
        if (rushNext != null) {
            hub.play(LaunchIntent.Mode.BOSS_RUSH, rushNext.game(), rushNext.nextZone(), rushNext.nextAct(),
                    hub.profile.stars(rushNext.game(), rushNext.nextZone(), rushNext.nextAct()) + 1);
            return;
        }
        ActResult r = outcome.result();
        switch (r.mode()) {
            case STORY -> {
                hub.storyMap.chapter(hub, r.game());
                hub.go(hub.storyMap);
            }
            case ARCADE -> hub.go(hub.arcade);
            case ENDLESS -> hub.go(hub.endless);
            case BOSS_RUSH -> hub.go(hub.rush);
        }
    }

    // ---- drawing ----------------------------------------------------------------------------

    @Override public void draw(HubScene hub, SceneCanvas c) {
        long t = hub.ticks;
        long age = skipped ? 10_000 : t - opened;
        int w = c.width();
        ActResult r = outcome.result();
        if (backdrop != null) {
            int top = Math.max(0, Math.min(backdrop.image().height() - c.height(), 96));
            c.drawBackdrop(backdrop, top, t * 0.3, t);
            c.fill(0, 0, w, c.height(), 0x98060C24);
        } else {
            hub.backdrop(c, 0.6f);
        }
        // The panel takes up to 276 pixels on the right (up to 296 for wider scripts); Sonic waits in what is left.
        String head = hub.msg(switch (r.mode()) {
            case ENDLESS -> "results.head.endless";
            case BOSS_RUSH -> r.cleared() ? "results.head.boss_win" : "results.head.boss_lose";
            default -> r.cleared() ? "results.head.clear" : "results.head.game_over";
        });
        String sub = hub.msg("common.act_diff_game", java.util.Map.of(
                "act", r.act() + 1,
                "difficulty", typinghog.ModText.difficulty(hub.messages(), outcome.difficulty()),
                "game", HubScene.gameName(r.game())));
        String[] labels = {hub.msg("results.label.score"), hub.msg("results.label.speed"),
                hub.msg("results.label.accuracy"), hub.msg("results.label.best_chain"),
                hub.msg("results.label.best_perfect"), hub.msg("results.label.badniks")};
        boolean statsOwn = hub.font.coversAll(labels) && hub.font.coversAll(head, sub);
        int pw = Math.min(296, w - 76);
        int home = w - pw - 8;
        Hero.sonic(c, hub.art, hub.game, HubArt.ANIM_WAIT, t, home / 2 + 4, 190, false, 1f);
        float slide = Math.min(1, age / (float) SLIDE);
        int px = home + (int) ((1 - slide) * (w - home + 16));
        int panelTop = 4;
        int panelH = c.height() - 8;
        Gfx.panel(c, px, panelTop, pw, panelH);
        hub.font.drawText(c, hub.font.fitSingleLine(c, head, pw - 20, 1, statsOwn, hub.languageTag()),
                px + 10, panelTop + (statsOwn ? 7 : 3),
                r.cleared() || r.mode() == LaunchIntent.Mode.ENDLESS ? Gfx.GOLD : Gfx.RED, 1, statsOwn);
        int headH = hub.font.height(c, head, 1, statsOwn);
        String zoneTitle = hub.stopTitle(r.game(), r.zone(), r.act()).toUpperCase(java.util.Locale.ROOT);
        int zoneY = panelTop + (statsOwn ? 18 : Math.max(16, headH + 1));
        int zoneScale = statsOwn ? 2 : (headH > 15 ? 1 : 2);
        hub.font.outline(c, zoneTitle, px + 10, zoneY, Gfx.WHITE, 0xFF0A1440, zoneScale);
        int subY = zoneY + HubFont.H * zoneScale + (statsOwn ? 3 : 1);
        hub.font.drawText(c, hub.font.fitSingleLine(c, sub, pw - 20, 1, statsOwn, hub.languageTag()),
                px + 10, subY, statsOwn ? Gfx.DIM : 0xFFC0D0EA, 1, statsOwn);
        int statsTop = subY + (statsOwn ? 13 : Math.max(12, hub.font.height(c, sub, 1, false) - 2));
        int rowStep = statsOwn ? 13 : 15;
        int valRight = px + pw - 68;
        for (int i = 0; i < LINES; i++) {
            long start = SLIDE + (long) i * LINE;
            if (age < start) break;
            float k = Math.min(1, (age - start) / (float) (LINE - 6));
            int y = statsTop + i * rowStep;
            String value = switch (i) {
                case 0 -> Long.toString(Math.round(r.score() * k));
                case 1 -> hub.msg("common.wpm", java.util.Map.of("wpm", Math.round(r.wpm() * k)));
                case 2 -> String.format(java.util.Locale.ROOT, "%.1f%%", r.accuracy() * 100 * k);
                case 3 -> Integer.toString(Math.round(r.bestChain() * k));
                case 4 -> Integer.toString(Math.round(r.bestPerfectCombo() * k));
                default -> r.rescues() > 0
                        ? hub.msg("results.badniks_rescued", java.util.Map.of("kills", Math.round(r.kills() * k), "rescues", r.rescues()))
                        : Integer.toString(Math.round(r.kills() * k));
            };
            boolean rowOwn = statsOwn && hub.font.covers(value);
            int valW = hub.font.measure(c, value, 1, rowOwn);
            int maxLabelW = Math.max(40, valRight - (px + 10) - valW - 6);
            hub.font.drawText(c, hub.font.fitSingleLine(c, labels[i], maxLabelW, 1, statsOwn, hub.languageTag()),
                    px + 10, y, Gfx.TEXT, 1, statsOwn);
            hub.font.drawRight(c, value, valRight, y, i == 0 ? Gfx.GOLD : Gfx.WHITE, 1, rowOwn);
        }
        int extrasY = statsTop + LINES * rowStep + 4;
        if (age >= rankTick()) rank(hub, c, r.grade(), px + pw - 36, Math.max(96, statsTop + 30), age - rankTick());
        if (age >= rankTick() + 20) extras(hub, c, px + 10, extrasY, pw - 20, t);
        if (finished(age)) {
            String hint = hub.msg(rushNext != null ? "results.hint.next_boss"
                    : r.mode() == LaunchIntent.Mode.STORY && r.cleared() ? "results.hint.story_clear"
                    : "results.hint.continue");
            if ((t / 20) % 3 != 0) {
                HubFont.Block hintBlock = hub.font.layout(c, hint, pw - 14, 1, hub.languageTag(), false, 10);
                int hy = panelTop + panelH - 4 - hintBlock.height();
                hub.font.drawBlockCentred(c, hintBlock, px + pw / 2, hy, Gfx.WHITE, 1);
            }
        }
    }

    private void rank(HubScene hub, SceneCanvas c, String grade, int cx, int cy, long age) {
        float scale = age < 8 ? 6 + (8 - age) * 1.5f : 6;
        int s = Math.round(scale);
        int colour = Grades.colour(grade);
        String rankLabel = hub.msg("results.rank");
        boolean rOwn = hub.font.covers(rankLabel);
        hub.font.drawCentred(c, rankLabel, cx, cy - (rOwn ? 30 : 39), rOwn ? Gfx.DIM : 0xFFC0D0EA, 1, rOwn);
        int gw = hub.font.width(grade, s);
        int x = cx - gw / 2, y = cy - (HubFont.H * s) / 3;
        hub.font.draw(c, grade, x + s / 2 + 1, y + s / 2 + 1, 0xC0000000, s);
        for (int dy = -1; dy <= 1; dy++)
            for (int dx = -1; dx <= 1; dx++)
                if (dx != 0 || dy != 0) hub.font.draw(c, grade, x + dx * 2, y + dy * 2, 0xFF101028, s);
        hub.font.draw(c, grade, x, y, colour, s);
        if (age < 12) c.fill(0, 0, c.width(), c.height(), Gfx.alpha(0xFFFFFFFF, (12 - age) / 24f));
    }

    private record Badge(String text, int colour, boolean emerald) { }

    private void extras(HubScene hub, SceneCanvas c, int x, int y, int w, long t) {
        java.util.List<Badge> badges = new java.util.ArrayList<>();
        if (outcome.place() == 1 && outcome.result().score() > outcome.previousBest()) {
            badges.add(new Badge(hub.msg("results.badge.new_record"), (t / 8) % 2 == 0 ? Gfx.GOLD : Gfx.WHITE, false));
        } else if (outcome.place() > 0) {
            badges.add(new Badge(hub.msg("results.badge.top_ten", java.util.Map.of("place", outcome.place())), Gfx.GOLD, false));
        }
        if (outcome.newEmerald()) {
            badges.add(new Badge(hub.msg("results.badge.emerald"), 0xFF60FF70, true));
        }
        if (outcome.firstClear()) {
            badges.add(new Badge(hub.msg("results.badge.next_open"), 0xFF80D0FF, false));
        }
        if (outcome.result().mode() == LaunchIntent.Mode.BOSS_RUSH && outcome.stars() > 0) {
            badges.add(new Badge(hub.msg("results.badge.star_level", java.util.Map.of("stars", outcome.stars())), Gfx.GOLD, false));
        }
        if (rushNext != null) {
            badges.add(new Badge(hub.msg("results.badge.rush_progress",
                    java.util.Map.of("won", rushNext.won(), "remaining", rushNext.remaining().size())), Gfx.WHITE, false));
        } else if (rushDone || rushOver) {
            String key = rushDone ? (rushPlace > 0 ? "results.badge.rush_complete_place" : "results.badge.rush_complete")
                    : (rushPlace > 0 ? "results.badge.rush_over_place" : "results.badge.rush_over");
            java.util.Map<String, Object> args = rushPlace > 0
                    ? java.util.Map.of("score", rushScore, "place", rushPlace)
                    : java.util.Map.of("score", rushScore);
            badges.add(new Badge(hub.msg(key, args), rushDone ? Gfx.GOLD : Gfx.RED, false));
        }
        if (badges.isEmpty()) return;
        boolean own = true;
        for (Badge b : badges) if (!hub.font.covers(b.text())) { own = false; break; }
        int badgeH = own ? 13 : Math.max(14, hub.font.height(c, badges.getFirst().text(), 1, false) - 2);
        int lx = x;
        for (Badge badge : badges) {
            String line = badge.text();
            int lw = Math.min(w, hub.font.measure(c, line, 1, own) + 8);
            int extraGem = badge.emerald() ? 14 : 0;
            if (lx > x && lx + lw + extraGem > x + w) {
                lx = x;
                y += badgeH + 2;
            }
            Gfx.panel(c, lx, y, lw, badgeH, 0xE0101830, badge.colour());
            int ty = own ? y + 2 : y + (badgeH - hub.font.height(c, line, 1, false)) / 2;
            hub.font.drawPlain(c, line, lx + 4, ty, badge.colour(), 1, own);
            if (badge.emerald()) {
                SceneImage gem = hub.art.image("emerald");
                if (gem != null) {
                    int index = Math.max(0, hub.profile.emeraldCount(outcome.result().game()) - 1);
                    float bob = (float) Math.sin(t * 0.15) * 2;
                    c.draw(gem, lx + lw + 3, y + 2 + bob, SceneDraw.plain().withTint(HubArt.emeraldColour(index)));
                    lw += 14;
                }
            }
            lx += lw + 4;
        }
    }
}
