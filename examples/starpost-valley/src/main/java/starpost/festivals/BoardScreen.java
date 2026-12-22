package starpost.festivals;

import com.openggf.mods.scene.SceneCanvas;
import com.openggf.mods.scene.SceneDraw;
import com.openggf.mods.scene.SceneImage;
import com.openggf.mods.ui.CompactFont;
import java.util.ArrayList;
import java.util.List;
import starpost.core.Calendar;
import starpost.core.Game;
import starpost.people.People;
import starpost.people.VillagerDef;
import starpost.scene.Screen;
import starpost.scene.Sfx;
import starpost.scene.Shell;
import starpost.ui.Text;

/**
 * The Signpost Board, up close (an overlay; the clock stops): three pages, the requests pinned
 * to it, the season's calendar and the festivals' records. The cursor starts on the page tabs
 * (left and right turn the page); down goes into the page. Requests are taken on with jump; the
 * calendar shows the festivals and the neighbours' birthdays, and the bottom line says what the
 * chosen day holds; the records give each festival's result this year, its best and its trophy.
 * Prizes waiting for room in the monitors are handed over on opening. The board says what
 * happened on its own bottom line (a toast would land on its rows).
 */
final class BoardScreen implements Screen {
    private static final int W = 368;
    private static final int H = 192;

    private static final int REQUESTS = 0;
    private static final int CALENDAR = 1;
    private static final int RECORDS = 2;
    /** How long the board's own message stays on its bottom line. */
    private static final int SAY_TICKS = 150;

    private final FestivalSystem sys;
    private int page = REQUESTS;
    private String said = "";
    private long saidAt = -1000;
    /** -1 on the tabs; otherwise the row (requests) or the day cell (calendar). */
    private int cursor = -1;
    private int season;
    private long opened;

    BoardScreen(FestivalSystem sys) {
        this.sys = sys;
    }

    @Override
    public boolean overlay() {
        return true;
    }

    @Override
    public void enter(Shell shell) {
        opened = shell.ticks;
        season = shell.game.calendar.season();
        List<String> handed = sys.festivals.collect(shell.game, shell.messages());
        if (!handed.isEmpty()) {
            say(shell, shell.t("board.collected", java.util.Map.of("items", String.join(", ", handed))));
            shell.sfx(Sfx.PERFECT);
        }
    }

    /** Puts a message on the board's bottom line for a while. */
    private void say(Shell shell, String text) {
        said = text;
        saidAt = shell.ticks;
    }

    /** Debug: opens on the calendar, today's cell chosen. */
    void debugCalendar() {
        page = CALENDAR;
        cursor = 12;
    }

    /** Debug: opens on the records. */
    void debugRecords() {
        page = RECORDS;
    }

    /** The requests page's rows: postings first, then what's been taken on. */
    private List<Request> rows() {
        List<Request> out = new ArrayList<>(sys.festivals.board.posted());
        out.addAll(sys.festivals.board.active());
        return out;
    }

    @Override
    public void update(Shell shell) {
        var in = shell.in;
        if (in.back || in.menu && !in.confirm) {
            shell.pop();
            return;
        }
        if (cursor < 0) {
            if (in.leftPressed || in.rightPressed) {
                page = Math.floorMod(page + (in.rightPressed ? 1 : -1), 3);
                shell.sfx(Sfx.SWITCH);
            } else if ((in.downPressed || in.confirm) && page != RECORDS) {
                cursor = page == CALENDAR ? shell.game.calendar.day() - 1 : 0;
                if (page == REQUESTS && rows().isEmpty()) {
                    cursor = -1;
                }
                if (page == CALENDAR && season != shell.game.calendar.season()) {
                    cursor = 0;
                }
            }
            return;
        }
        if (page == CALENDAR) {
            updateCalendar(shell);
        } else {
            updateRequests(shell);
        }
    }

    private void updateCalendar(Shell shell) {
        var in = shell.in;
        if (in.upPressed) {
            cursor -= 7;
            if (cursor < 0) {
                cursor = -1;
            }
        } else if (in.downPressed) {
            cursor = Math.min(Calendar.DAYS_PER_SEASON - 1, cursor + 7);
        } else if (in.leftPressed) {
            if (--cursor < 0) {
                season = (season + 3) % 4;
                cursor = Calendar.DAYS_PER_SEASON - 1;
            }
        } else if (in.rightPressed) {
            if (++cursor >= Calendar.DAYS_PER_SEASON) {
                season = (season + 1) % 4;
                cursor = 0;
            }
        }
    }

    private void updateRequests(Shell shell) {
        var in = shell.in;
        List<Request> rows = rows();
        if (rows.isEmpty()) {
            cursor = -1;
            return;
        }
        if (in.upPressed) {
            cursor--;
        } else if (in.downPressed) {
            cursor = Math.min(rows.size() - 1, cursor + 1);
        }
        if (cursor < 0 || !in.confirm) {
            return;
        }
        Request r = rows.get(Math.min(cursor, rows.size() - 1));
        Game game = shell.game;
        if (r.accepted) {
            say(shell, r.type == Request.POP ? progress(shell, r, game)
                    : shell.t("board.say.deliver_progress", java.util.Map.of(
                            "progress", progress(shell, r, game), "name", name(shell, r.villager))));
            return;
        }
        Board board = sys.festivals.board;
        if (board.active().size() >= Board.MAX_ACTIVE) {
            say(shell, shell.t("board.say.max_active"));
            shell.sfx(Sfx.ERROR);
            return;
        }
        shell.push(new Ask(shell.t("board.ask.take"), () -> {
            if (board.accept(r, game)) {
                shell.sfx(Sfx.REGISTER);
                say(shell, r.type == Request.POP
                        ? shell.t("board.say.taken_pop")
                        : shell.t("board.say.taken_deliver", java.util.Map.of("name", name(shell, r.villager))));
            }
        }));
    }

    // ------------------------------------------------------------------ drawing

    @Override
    public void draw(Shell shell, SceneCanvas canvas) {
        int x = (canvas.width() - W) / 2, y = 14;
        FestivalScreen.solidPanel(canvas, x, y, W, H);
        String tab = switch (page) {
            case CALENDAR -> shell.t("board.tab.calendar", java.util.Map.of(
                    "season", starpost.core.Msg.season(shell.messages(), season)));
            case RECORDS -> shell.t("board.tab.records");
            default -> shell.t("board.tab.requests");
        };
        int tabColour = cursor < 0 && (shell.ticks / 16) % 2 == 0 ? Text.YELLOW : Text.WHITE;
        String title = shell.t("board.title");
        tab = "< " + tab + " >";
        if (canvas.textWidth(title) + canvas.textWidth(tab) <= W - 32) {        // the page's name matters more
            Text.shadow(canvas, title, x + 10, y + 8, Text.YELLOW);
        }
        Text.right(canvas, tab, x + W - 10, y + 8, cursor < 0 ? tabColour : Text.GREY);
        canvas.fill(x + 8, y + 21, W - 16, 1, 0xFFB66D24);
        String note = switch (page) {
            case CALENDAR -> drawCalendar(shell, canvas, x, y);
            case RECORDS -> drawRecords(shell, canvas, x, y);
            default -> drawRequests(shell, canvas, x, y);
        };
        boolean saying = !said.isEmpty() && shell.ticks - saidAt < SAY_TICKS;
        canvas.fill(x + 8, y + H - 21, W - 16, 1, 0x80B66D24);
        Text.note(canvas, saying ? said : note, x + 10, y + H - 16, W - 20, saying ? Text.GREEN : Text.YELLOW);
    }

    /**
     * The notes: what is wanted on the first line (an item's icon at the end), who wants it and
     * for how long, with the pay, on the second. Postings first, then what's been taken on.
     */
    private String drawRequests(Shell shell, SceneCanvas canvas, int x, int y) {
        Game game = shell.game;
        var m = shell.messages();
        List<Request> rows = rows();
        int today = game.calendar.dayNumber();
        if (rows.isEmpty()) {
            Text.centred(canvas, shell.t("board.empty.title"), y + 70, Text.GREY);
            Text.centred(canvas, shell.t("board.empty.sub"), y + 86, Text.GREY);
        }
        int postedCount = sys.festivals.board.posted().size();
        List<String> subs = new ArrayList<>();
        List<String> pays = new ArrayList<>();
        boolean metaAscii = true;
        for (Request r : rows) {
            String sub = r.accepted
                    ? shell.t("board.req.sub_active", java.util.Map.of(
                            "name", name(shell, r.villager),
                            "days", r.daysLeft(today),
                            "progress", progress(shell, r, game)))
                    : shell.t("board.req.sub", java.util.Map.of(
                            "name", name(shell, r.villager),
                            "days", r.daysLeft(today)));
            String pay = shell.t("ui.rings_count", java.util.Map.of("count", r.rings));
            subs.add(sub);
            pays.add(pay);
            if (!Text.isAscii(sub) || !Text.isAscii(pay)) metaAscii = false;
        }
        // The engine's lettering is wider and, in some scripts, taller than the compact font: while there
        // are few notes, each takes more of the page and its second line may run on to a third.
        boolean tall = !subs.isEmpty() && Text.tall(canvas, subs.get(0));
        int second = tall ? 13 : 10;
        int pitch = metaAscii ? 23 : Math.max(23, Math.min(3 * second + 1, 137 / rows.size()));
        for (int i = 0; i < rows.size(); i++) {
            Request r = rows.get(i);
            int ry = y + 28 + i * pitch + (i >= postedCount && postedCount > 0 ? 6 : 0);
            if (i == postedCount && postedCount > 0) {
                canvas.fill(x + 8, ry - 5, W - 16, 1, 0x80B66D24);       // above: posted; below: taken on (green)
            }
            if (i == cursor) {
                canvas.fill(x + 6, ry - 3, W - 12, pitch - 1, 0x60B66D24);
            }
            SceneImage face = sys.peopleArt().head(body(r.villager, game));
            if (face != null) {
                int fh = Math.min(18, face.height());
                canvas.drawRegion(face, 0, 0, face.width(), fh, x + 12, ry - 1, face.width(), fh, SceneDraw.plain());
            }
            boolean special = r.type == Request.SPECIAL;
            String what = special ? Board.specialHeadline(r, game, m) : Board.describe(r, game, m);
            int colour = r.accepted ? Text.GREEN : special ? Text.RED : Text.WHITE;
            Text.shadow(canvas, Text.fit(canvas, what, W - 74), x + 42, ry, colour);
            if (r.delivery() && game.catalog.hasItem(r.item)) {
                shell.art.icons.draw(canvas, game.item(r.item), x + W - 30, ry - 3, SceneDraw.plain());
            }
            String sub = subs.get(i);
            String pay = pays.get(i);
            if (metaAscii) {
                CompactFont.shadowed(canvas, CompactFont.fit(sub, W - 116, 1), x + 42, ry + 11, 1, 0xFFB6B6B6, 0xFF000000);
                CompactFont.shadowed(canvas, pay, x + W - 12 - CompactFont.width(pay, 1), ry + 11, 1, 0xFFFFDB00,
                        0xFF000000);
            } else {
                pay = Text.hosted(pay);
                int room = W - 62 - canvas.textWidth(pay);
                int at = Math.min(second, pitch - 12);
                List<String> lines = Text.wrap(canvas, sub, room, shell.langTag());
                if (lines.size() == 2 && pitch >= 3 * at) {
                    Text.shadow(canvas, lines.get(0), x + 42, ry + at, Text.GREY);
                    Text.shadow(canvas, lines.get(1), x + 42, ry + 2 * at - 1, Text.GREY);
                } else {
                    Text.shadow(canvas, Text.fit(canvas, Text.hosted(sub), room), x + 42, ry + at, Text.GREY);
                }
                Text.right(canvas, pay, x + W - 12, ry + at, Text.YELLOW);
            }
        }
        if (cursor >= 0 && cursor < rows.size()) {
            Request r = rows.get(cursor);
            if (r.accepted) {
                return r.delivery()
                        ? shell.t("board.hint.talk_deliver", java.util.Map.of("name", name(shell, r.villager)))
                        : shell.t("board.hint.pop_anywhere");
            }
            if (r.type == Request.SPECIAL) {
                return shell.t("board.hint.special", java.util.Map.of("count", r.count));
            }
            return shell.t("board.hint.take", java.util.Map.of(
                    "active", sys.festivals.board.active().size(), "max", Board.MAX_ACTIVE));
        }
        return shell.t("board.hint.requests");
    }

    /** What a taken-on request still needs, in the second line's words. */
    private String progress(Shell shell, Request r, Game game) {
        int done = sys.festivals.board.progress(r, game);
        return shell.t(r.type == Request.POP ? "board.progress.pop" : "board.progress.have",
                java.util.Map.of("done", done, "count", r.count));
    }

    static String name(String villager, Game game) {
        People people = game.section(People.class);
        VillagerDef v = people == null ? null : people.cast.get(villager);
        return v == null ? villager.toUpperCase() : v.name;
    }

    static String name(Shell shell, String villager) {
        return starpost.core.Msg.text(shell.messages(), "people." + villager + ".name", name(villager, shell.game));
    }

    private String body(String villager, Game game) {
        People people = game.section(People.class);
        VillagerDef v = people == null ? null : people.cast.get(villager);
        return v == null ? FestivalScreen.body(villager) : v.body();
    }

    /**
     * The season's four weeks: festivals in brown with a ring, birthdays with the neighbour's
     * face, today framed in yellow; under the grid, the chosen festival's blurb.
     */
    private String drawCalendar(Shell shell, SceneCanvas canvas, int x, int y) {
        Game game = shell.game;
        var m = shell.messages();
        FestivalBook book = sys.festivals.book;
        People people = game.section(People.class);
        int cw = 48, ch = 26, gx = x + (W - 7 * cw) / 2, gy = y + 36;
        String[] days = new String[7];
        boolean daysAscii = true;
        for (int d = 0; d < 7; d++) {
            days[d] = starpost.core.Msg.weekday(m, d);
            if (!Text.isAscii(days[d])) daysAscii = false;
        }
        for (int d = 0; d < 7; d++) {
            if (daysAscii) {
                CompactFont.shadowed(canvas, days[d], gx + d * cw + 2, gy - 9, 1, 0xFFB6B6B6, 0xFF000000);
            } else {
                Text.shadow(canvas, Text.fit(canvas, days[d], cw - 1), gx + d * cw + 2, gy - 12, Text.GREY);
            }
        }
        for (int i = 0; i < Calendar.DAYS_PER_SEASON; i++) {
            int day = i + 1;
            int cx = gx + i % 7 * cw, cy = gy + i / 7 * ch;
            boolean isToday = season == game.calendar.season() && day == game.calendar.day();
            Festival f = book.on(season, day);
            canvas.fill(cx + 1, cy + 1, cw - 2, ch - 2, f != null ? 0xFF6D2400 : 0xFF101838);
            if (isToday) {
                canvas.fill(cx, cy, cw, 1, 0xFFFFDB00);
                canvas.fill(cx, cy + ch - 1, cw, 1, 0xFFFFDB00);
                canvas.fill(cx, cy, 1, ch, 0xFFFFDB00);
                canvas.fill(cx + cw - 1, cy, 1, ch, 0xFFFFDB00);
            }
            if (i == cursor) {
                canvas.fill(cx + 1, cy + 1, cw - 2, ch - 2, 0x60FFFFFF);
            }
            CompactFont.shadowed(canvas, Integer.toString(day), cx + 3, cy + 3, 1, isToday ? 0xFFFFDB00 : 0xFFFFFFFF,
                    0xFF000000);
            if (f != null) {
                canvas.draw(shell.art.ring.frame((int) (shell.ticks / 8 % 4)), cx + cw - 12, cy + 9, SceneDraw.plain());
            }
            VillagerDef birthday = birthdayOn(people, season, day);
            SceneImage face = birthday == null ? null : sys.peopleArt().head(birthday.body());
            if (face != null) {
                // Beside the day's number, not over it.
                int fh = Math.min(ch - 4, face.height());
                int fw = Math.min(cw / 2, face.width());
                canvas.drawRegion(face, 0, 0, fw, fh, cx + 17, cy + ch - 2 - fh, fw, fh, SceneDraw.plain());
            }
        }
        if (cursor < 0) {
            return shell.t("board.hint.calendar");
        }
        int day = cursor + 1;
        Festival f = book.on(season, day);
        VillagerDef birthday = birthdayOn(people, season, day);
        String seasonName = starpost.core.Msg.season(m, season);
        if (f != null) {
            String blurbText = shell.t("board.cal.blurb", java.util.Map.of(
                    "where", shell.t("fest." + f.id + ".where"),
                    "hours", f.hours(),
                    "blurb", shell.t("fest." + f.id + ".blurb")));
            if (Text.isAscii(blurbText)) {
                List<String> blurb = wrapCompact(blurbText, W - 20);
                for (int i = 0; i < Math.min(2, blurb.size()); i++) {
                    CompactFont.shadowed(canvas, blurb.get(i), x + 10, gy + 4 * ch + 5 + i * 9, 1, 0xFFFFFFFF, 0xFF000000);
                }
            } else {
                List<String> blurb = Text.wrap(canvas, blurbText, W - 20, shell.langTag());
                // Three close lines of ordinary letters fit above the rule, or two of a tall script.
                int most = Text.tall(canvas, blurbText) ? 2 : 3;
                int pitch = blurb.size() > 2 && most == 3 ? 10 : 12;
                for (int i = 0; i < Math.min(most, blurb.size()); i++) {
                    Text.shadow(canvas, blurb.get(i), x + 10, gy + 4 * ch + (pitch == 10 ? 1 : 2) + i * pitch, Text.WHITE);
                }
            }
            String fName = shell.t("fest." + f.id + ".name");
            return birthday != null
                    ? shell.t("board.cal.fest_bday", java.util.Map.of(
                            "season", seasonName, "day", day, "festival", fName, "name", name(shell, birthday.id)))
                    : shell.t("board.cal.fest", java.util.Map.of("season", seasonName, "day", day, "festival", fName));
        }
        return birthday != null
                ? shell.t("board.cal.bday", java.util.Map.of("season", seasonName, "day", day, "name", name(shell, birthday.id)))
                : shell.t("board.cal.nothing", java.util.Map.of("season", seasonName, "day", day));
    }

    /**
     * Every festival: when it falls, this year's result, its best and, for the six contests, the
     * trophy (a gold ring when it is on the shelf). The requests done go underneath.
     */
    private String drawRecords(Shell shell, SceneCanvas canvas, int x, int y) {
        Game game = shell.game;
        var m = shell.messages();
        Festivals festivals = sys.festivals;
        int year = game.calendar.year();
        List<Festival> all = festivals.book.all();
        List<String> subs = new ArrayList<>();
        boolean subAscii = true;
        for (Festival f : all) {
            String when = shell.t("fest.card_date", java.util.Map.of(
                    "season", starpost.core.Msg.season(m, f.season), "day", f.day));
            String best = festivals.bestLine(f.id, m);
            String sub = best.isEmpty() ? when
                    : shell.t("board.records.when_best", java.util.Map.of("when", when, "best", best));
            subs.add(sub);
            if (!Text.isAscii(sub)) subAscii = false;
        }
        // The engine's lettering is taller than the compact font: name and date share a line when they all fit.
        int resultWidth = 0, nameWidth = 0, subWidth = 0;
        for (int i = 0; i < all.size(); i++) {
            resultWidth = Math.max(resultWidth, canvas.textWidth(festivals.resultLine(all.get(i).id, year, m)));
            nameWidth = Math.max(nameWidth, canvas.textWidth(Text.hosted(shell.t("fest." + all.get(i).id + ".name"))));
            subWidth = Math.max(subWidth, canvas.textWidth(Text.hosted(subs.get(i))));
        }
        boolean oneLine = !subAscii && nameWidth + subWidth + resultWidth <= W - 56;
        for (int i = 0; i < all.size(); i++) {
            Festival f = all.get(i);
            int ry = y + 27 + i * 18;
            boolean trophy = Festivals.hasTrophy(f.id) && festivals.prizeTaken("trophy." + f.id);
            String name = shell.t("fest." + f.id + ".name");
            Text.shadow(canvas, Text.fit(canvas, subAscii ? name : Text.hosted(name), W - 110), x + 30,
                    oneLine ? ry + 4 : ry, trophy ? Text.YELLOW : Text.WHITE);
            if (oneLine) {
                Text.right(canvas, Text.hosted(subs.get(i)), x + W - 20 - resultWidth, ry + 4, Text.GREY);
            } else if (subAscii) {
                CompactFont.shadowed(canvas, CompactFont.fit(subs.get(i), W - 110, 1), x + 30, ry + 10, 1,
                        0xFFB6B6B6, 0xFF000000);
            } else {
                Text.shadow(canvas, Text.fit(canvas, Text.hosted(subs.get(i)), W - 110), x + 30, ry + 9, Text.GREY);
            }
            int place = festivals.place(f.id, year);
            String result = festivals.resultLine(f.id, year, m);
            int resColor = place == 1 && Festivals.hasTrophy(f.id) ? Text.YELLOW : place < 0 ? Text.GREY : Text.WHITE;
            Text.right(canvas, result, x + W - 12, ry + 4, resColor);
            if (trophy) {
                canvas.draw(shell.art.ring.frame((int) ((shell.ticks / 8 + i) % 4)), x + 18, ry + 8, SceneDraw.plain());
            } else if (Festivals.hasTrophy(f.id)) {
                canvas.draw(shell.art.ring.frame(0), x + 18, ry + 8, SceneDraw.plain().withAlpha(0.25f));   // still to win
            }
        }
        Board board = festivals.board;
        return board.specialOrders() > 0
                ? shell.t("board.records.footer_special", java.util.Map.of(
                        "year", year, "done", board.completed(), "special", board.specialOrders()))
                : shell.t("board.records.footer", java.util.Map.of("year", year, "done", board.completed()));
    }

    /** Splits text into lines of the compact font no wider than {@code width} pixels. */
    static List<String> wrapCompact(String text, int width) {
        List<String> lines = new ArrayList<>();
        StringBuilder line = new StringBuilder();
        for (String word : text.split(" ")) {
            String next = line.isEmpty() ? word : line + " " + word;
            if (CompactFont.width(next, 1) > width && !line.isEmpty()) {
                lines.add(line.toString());
                line = new StringBuilder(word);
            } else {
                line = new StringBuilder(next);
            }
        }
        lines.add(line.toString());
        return lines;
    }

    /** Whose birthday falls on a date (the neighbours met or not; never a pet's), or null. */
    private static VillagerDef birthdayOn(People people, int season, int day) {
        if (people == null) {
            return null;
        }
        for (VillagerDef v : people.cast.all()) {
            if (!v.isPet() && v.birthdaySeason() == season && v.birthdayDay() == day) {
                return v;
            }
        }
        return null;
    }
}
