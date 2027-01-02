package com.openggf.game;

import com.openggf.control.InputHandler;
import com.openggf.game.achievements.Achievement;
import com.openggf.game.achievements.LocalAchievements;
import com.openggf.graphics.PixelFont;
import com.openggf.i18n.UiMessages;

import java.util.List;

/** The same four ledgers are available even if a disc or cartridge is currently unplugged. */
public final class AchievementPage {
    private static final List<MasterTitleScreen.GameEntry> GAMES = List.of(MasterTitleScreen.GameEntry.values());
    private static final List<Achievement> GOALS = List.of(Achievement.values());
    private static final int TOP = MenuChrome.HEADER_H + 5;
    private static final int TAB_HEIGHT = 25;
    private static final int ROW = 23;
    private static final int TOP_ROW = TOP + TAB_HEIGHT + 8;
    private static final int LIST_X = AchievementCard.WIDTH + 10;
    private final LocalAchievements progress;
    private final AchievementPictures pictures;
    private int highlighted;
    private int selected;

    AchievementPage(LocalAchievements progress) {
        this(progress, new AchievementPictures(null, null, java.util.Set.of()));
    }

    AchievementPage(LocalAchievements progress, AchievementPictures pictures) {
        this.progress = progress;
        this.pictures = pictures;
        if (progress.latestGame() != null) {
            selected = GAMES.indexOf(MasterTitleScreen.GameEntry.fromGameId(progress.latestGame().code()));
        }
    }

    private static int width(int screen) { return Math.min(384, screen - 16); }
    private static int tabWidth(int screen) { return width(screen) / GAMES.size(); }
    GameId game() { return GameId.fromCode(GAMES.get(selected).gameId); }

    Achievement goal() { return GOALS.get(highlighted); }

    boolean update(TitleHubNavigation keys, MasterTitlePointer pointer, int screen) {
        if (keys.back() || pointer != null && pointer.backClick()) return true;
        int step = keys.left() ? -1 : keys.right() ? 1 : 0;
        selected = Math.floorMod(selected + step, GAMES.size());
        int row = keys.up() ? -1 : keys.down() || keys.accept() ? 1
                : pointer == null ? 0 : -Integer.signum(pointer.wheel());
        highlighted = Math.floorMod(highlighted + row, GOALS.size());
        int x = (screen - width(screen)) / 2;
        if (pointer != null && (pointer.click() || pointer.moved())) {
            if (pointer.click()) {
                if (pointer.y() >= MenuChrome.FOOTER_Y) return true;
                int w = tabWidth(screen);
                for (int i = 0; i < GAMES.size(); i++) {
                    if (pointer.over(x + i * w, TOP, w - 2, TAB_HEIGHT)) selected = i;
                }
            }
            for (int i = 0; i < GOALS.size(); i++) {
                if (pointer.over(x + LIST_X, TOP_ROW + i * ROW, width(screen) - LIST_X, ROW)) highlighted = i;
            }
        }
        return false;
    }

    void draw(PixelFont font, int screen, int ticks, InputHandler input) {
        var game = game();
        int earned = progress.count(game);
        int w = width(screen), x = (screen - w) / 2, tab = tabWidth(screen);
        MenuChrome.background(font, screen);
        // Keep one numeric run. Spaces around the slash reverse the two numbers in an RTL header.
        MenuChrome.header(font, screen, UiMessages.text("achievements.title"), earned + "/" + GOALS.size());
        for (int i = 0; i < GAMES.size(); i++) {
            String label = MenuStyle.pageText(GAMES.get(i).localizedMenuLabel(), tab - 10, MenuStyle.COMPACT, ticks);
            MenuChrome.button(font, x + i * tab, TOP, tab - 2, TAB_HEIGHT, label, i == selected, false, ticks);
        }
        int top = TOP_ROW;
        int rowX = x + LIST_X, rowWidth = w - LIST_X;
        MenuChrome.panel(font, x, top, AchievementCard.WIDTH + 4, AchievementCard.HEIGHT + 4);
        pictures.picture(game, goal()).draw(font, x + 2, top + 2);
        if (progress.earned(game, goal())) {
            MenuChrome.outline(font, x, top, AchievementCard.WIDTH + 4, AchievementCard.HEIGHT + 4,
                    MenuChrome.GOLD, 1, 1);
        }
        for (int i = 0; i < GOALS.size(); i++) {
            MenuChrome.fill(font, x + i * w / GOALS.size(), top - 5, w / GOALS.size() - 2, 2,
                    i < earned ? MenuChrome.GOLD : MenuChrome.EDGE);
            var goal = GOALS.get(i);
            boolean done = progress.earned(game, goal);
            int y = top + i * ROW;
            MenuChrome.panel(font, rowX, y, rowWidth, ROW - 2);
            if (i == highlighted) {
                MenuChrome.fill(font, rowX, y, rowWidth, ROW - 2, MenuChrome.FOCUS_FILL);
                MenuChrome.outline(font, rowX, y, rowWidth, ROW - 2, MenuChrome.GOLD, 1, 1);
            }
            MenuChrome.icon(font, done ? MenuChrome.Icon.CHECK : MenuChrome.Icon.LOCK,
                    rowX + 7, y + 7, done ? MenuChrome.GREEN : MenuChrome.MUTED);
            String label = MenuStyle.pageText(goal.goal(), rowWidth - 24, MenuStyle.COMPACT, ticks);
            MenuChrome.compact(font, label, rowX + 19, baseline(y, ROW - 2), done ? MenuChrome.GOLD : MenuChrome.TEXT);
        }
        boolean failed = progress.unsaved();
        String hint = failed ? UiMessages.text("achievements.unsaved") : UiMessages.text("achievements.local");
        MenuChrome.compact(font, MenuStyle.pageText(hint, w - 4, MenuStyle.COMPACT, ticks), x + 2,
                baseline(top + ROW * GOALS.size(), MenuChrome.FOOTER_Y - top - ROW * GOALS.size()),
                failed ? MenuChrome.AMBER : MenuChrome.DIM);
        MenuChrome.footer(font, screen, null, List.of(
                MenuChrome.leftRight(input, UiMessages.text("achievements.game")),
                MenuChrome.upDown(input, UiMessages.text("achievements.title")),
                MenuChrome.hint(MenuChrome.backKey(input), UiMessages.text("hub.ui.back_caps"))),
                MenuChrome.controller(input), ticks);
    }

    private static int baseline(int y, int height) {
        return y + (height - MenuChrome.compactLineHeight()) / 2 + MenuChrome.compactMetrics().above();
    }

    /** A brief, silent indication between the native HUD and the on-screen controls. */
    public static void drawNotice(PixelFont font, int screen, Achievement goal) {
        String text = MenuChrome.fitCompact(goal.goal(), screen - 56);
        int w = MenuChrome.compactWidth(text) + 26;
        int x = (screen - w) / 2;
        int height = MenuChrome.compactLineHeight() + 10;
        int y = 170 - height;
        font.beginMegaBatch();
        try {
            MenuChrome.panel(font, x, y, w, height);
            MenuChrome.icon(font, MenuChrome.Icon.CHECK, x + 6, y + (height - 7) / 2, MenuChrome.GREEN);
            MenuChrome.compact(font, text, x + 19, baseline(y, height), MenuChrome.GOLD);
        } finally {
            font.endMegaBatch();
        }
    }
}
