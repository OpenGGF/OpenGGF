package sitarhero;

import com.openggf.mods.ModMessages;
import com.openggf.mods.scene.SceneCanvas;
import com.openggf.mods.ui.SceneCanvasTransform;
import com.openggf.mods.scene.SceneDraw;
import com.openggf.mods.scene.SceneRomArt;
import com.openggf.mods.scene.SceneSpriteSet;
import com.openggf.mods.scene.art.TitleCardPresentation;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import sitarhero.SitarScene.Mode;
import sitarhero.SitarScene.Screen;
import sitarhero.controls.ControlSettings;
import sitarhero.model.*;
import sitarhero.net.OnlineMatch;
import sitarhero.stage.ConcertStage;
import sitarhero.stage.PerformerArt;
import sitarhero.story.CareerStory;
import sitarhero.ui.Motion;
import sitarhero.ui.SitarMessages;
import sitarhero.ui.SitarUi;
import static sitarhero.ui.SitarUi.*;

/**
 * The pictures half of the scene: draws {@link SitarScene}'s state and never changes it.
 */
final class SitarScreens {
    private static void footer(SitarScene s, SceneCanvas c, String status, String keys) {
        SitarUi.footer(c, status, s.keyHelp ? keys : "", s.messages().languageTag());
    }

    /** The story dialogue box, shared with the scene's mouse hit-testing. */
    static final int STORY_TOP = 40, STORY_HEIGHT = 62;
    private final SitarScene s;

    SitarScreens(SitarScene scene) { s = scene; }

    private ModMessages m() { return s.messages(); }
    private String lang() { return m().languageTag(); }

    void draw(SceneCanvas base, long now) {
        if (s.screen == Screen.TITLE && s.title != null) { drawTitle(base, now); return; }
        drawVenue(base, now);
        if (s.screen == Screen.PLAY || s.screen == Screen.PAUSED) {
            drawPerformance(base, now);
            if (s.screen == Screen.PAUSED) drawPause(base, now);
            else if (s.previousScreen == Screen.LOADING && !titleCard(base, now, true) && SitarUi.nativeType(base))
                nativeCard(base, now, true);
            return;
        }
        if (s.screen == Screen.STORY) { drawStory(base, now); return; }
        if (s.screen == Screen.LOADING) { drawLoading(base, now); return; }
        if (s.screen == Screen.CALIBRATION) {
            SitarUi.page(base, 0, m().text("header.arcade"), m());
            drawCalibration(base, base);
            return;
        }
        int step = s.screen == Screen.CHARACTERS ? 1 : s.screen == Screen.ROLES ? 2 : s.screen == Screen.DIFFICULTY ? 3
                : s.screen == Screen.SONGS ? 4 : 0;
        SitarUi.page(base, step, m().text(s.mode == Mode.CAREER ? "header.tour" : "header.arcade"), m());
        try (var c = entering(base, now)) {
            switch (s.screen) {
                case TITLE, ERROR -> drawError(c, base);
                case RECORDS -> drawRecords(c, base);
                case HELP -> drawHelp(c, base);
                case TOURS, WORLDS -> drawCareerBoard(c, base, now);
                case ONLINE, LOBBY -> drawOnline(c, base);
                case SETTINGS -> drawSettings(c, base);
                case RESULTS -> drawResults(c, base, now);
                default -> drawChoices(c, base, now);
            }
        }
    }

    private static final int VENUE_FADE = 16;

    private void drawVenue(SceneCanvas base, long now) {
        ConcertStage current = s.backdropStage();
        if (current == null) { base.clear(0x143C74); return; }
        double t = current == s.shownStage && s.fadingStage != null
                ? Motion.progress(now, s.stageTick, VENUE_FADE) : 1;
        if (t < 1) {
            s.fadingStage.draw(base, now, sway(s.fadingStage, now));
            try (var view = new SceneCanvasTransform(base, 0, 0, (float)t)) {
                current.draw(view, now, sway(current, now));
            }
        } else current.draw(base, now, sway(current, now));
    }
    private int sway(ConcertStage stage, long now) {
        return s.title != null && stage == s.title.stage() ? s.title.sway(now) : 0;
    }

    private SceneCanvasTransform entering(SceneCanvas base, long now) {
        double t = Motion.easeOut(Motion.progress(now, s.screenTick, Motion.ENTER_TICKS));
        if (t >= 1) return new SceneCanvasTransform(base, 0, 0, 1);
        int direction = s.enteredBack ? -1 : 1;
        return new SceneCanvasTransform(base, (int) Math.round(direction * 14 * (1 - t)), 0, (float)(0.25 + 0.75 * t));
    }

    // ---------------------------------------------------------------- title

    private void drawTitle(SceneCanvas base, long now) {
        drawVenue(base, now);
        s.title.drawCast(base, now, s.reducedFlashes());
        List<String> items = SitarUi.oneFace(base, s.titleItems());
        if (SitarUi.nativeType(base)) { drawNativeTitle(base, now, items); return; }
        int x = SitarScene.TITLE_X, top = SitarScene.TITLE_TOP, width = SitarScene.TITLE_WIDTH;
        int itemH = 8;
        for (String item : items) itemH = Math.max(itemH, SitarUi.lineHeight(base, item));
        String hint = s.titleHint(s.selected), keys = m().text("title.keys");
        int row = titleRow(base, items, itemH);
        int visible = Math.max(4, Math.min(items.size(), titleRoom(base, hint, keys, top) / row));
        int first = visible == items.size() ? 0 : s.listFirst(items.size(), visible);
        int cardW = titleCardWidth(base, items, itemH, width);
        int cardBottom = top + visible * row + 4;
        titleRows(top, cardW, row, visible);
        base.fill(x - 6, 4, cardW + 18, cardBottom - 4, 0xC80A1A3C);
        SitarUi.frame(base, x - 6, 4, cardW + 18, cardBottom - 4, 0xFF365E95);
        double drop = s.titleVisits == 0 ? Motion.easeOut(Motion.progress(now, 0, 24)) : 1;
        SitarUi.logo(base, x, Motion.lerp(-30, 11, drop), 3);
        SceneCanvas c = s.titleVisits == 0 ? base : entering(base, now);
        String sub = m().text("title.subtitle");
        String countText = m().text("title.song_count", Map.of("count", s.songs.size()));
        int subW = SitarUi.width(c, sub);
        if (subW + 12 + SitarUi.width(c, countText) > cardW) countText = m().text("title.song_count_short", Map.of("count", s.songs.size()));
        SitarUi.text(c, SitarUi.fit(c, sub, cardW), x + 2, 38, CYAN);
        if (subW + 12 + SitarUi.width(c, countText) <= cardW) SitarUi.text(c, countText, x + subW + 10, 38, DIM);
        c.fill(x, top - 4, cardW, 1, 0xFF365E95);
        int barOff = visible == items.size()
                ? glide(now) * row / 16
                : bar(glide(now) * row / 16 - first * row, visible, row);
        SitarUi.highlight(c, x, top + barOff, cardW, row - 1);
        for (int slot = 0; slot < visible; slot++) {
            int i = first + slot;
            SitarUi.choiceLabel(c, items.get(i), x - 6, top + slot * row, cardW, row - 1, s.selected == i);
        }
        titleFooter(base, hint, keys);
    }

    private void drawNativeTitle(SceneCanvas base, long now, List<String> items) {
        int x = SitarScene.TITLE_X, top = SitarScene.TITLE_TOP, width = SitarScene.TITLE_WIDTH;
        int itemH = 8;
        for (String item : items) itemH = Math.max(itemH, SitarUi.lineHeight(base, item));
        int cardW = titleCardWidth(base, items, itemH, width);
        double drop = s.titleVisits == 0 ? Motion.easeOut(Motion.progress(now, 0, 24)) : 1;
        int bandY = Motion.lerp(-48, 0, drop);
        int logoWidth = SitarUi.logoWidth(base, 3);
        SitarUi.cardBand(base, 0, bandY, logoWidth + 36, 44);
        double slide = s.titleVisits == 0 ? Motion.easeOut(Motion.progress(now, 8, 24)) : 1;
        SitarUi.logo(base, Motion.lerp(base.width(), 18, slide), bandY + 6, 3);
        SceneCanvas c = s.titleVisits == 0 ? base : entering(base, now);
        String count = m().text("title.song_count", Map.of("count", s.songs.size()));
        if (SitarUi.width(base, count) > cardW + 6) count = m().text("title.song_count_short", Map.of("count", s.songs.size()));
        int countH = SitarUi.lineHeight(c, count);
        int listTop = Math.max(top, 46 + countH + 2);
        String hint = s.titleHint(s.selected), keys = m().text("title.keys_native");
        int row = titleRow(base, items, itemH);
        int visible = Math.max(4, Math.min(items.size(), titleRoom(base, hint, keys, listTop) / row));
        int first = visible == items.size() ? 0 : s.listFirst(items.size(), visible);
        titleRows(listTop, cardW, row, visible);
        c.fill(x - 6, listTop - countH - 3, cardW + 18, visible * row + countH + 6, 0xC0000024);
        SitarUi.text(c, SitarUi.fit(c, count, cardW + 8), x, listTop - countH - 1, DIM);
        int barOff = visible == items.size()
                ? glide(now) * row / 16
                : bar(glide(now) * row / 16 - first * row, visible, row);
        SitarUi.highlight(c, x - 6, listTop + barOff, cardW + 18, row - 1);
        for (int slot = 0; slot < visible; slot++) {
            int i = first + slot;
            SitarUi.choiceLabel(c, items.get(i), x - 6, listTop + slot * row, cardW + 18, row - 1, s.selected == i);
        }
        titleFooter(base, hint, keys);
    }

    /** The venue caption over the menu card, which a long one reaches, and the footer under it. */
    private void titleFooter(SceneCanvas base, String hint, String keys) {
        s.title.drawCaption(base, m(), 224 - SitarUi.footerHeight(base, hint, s.keyHelp ? keys : "", lang()));
        footer(s, base, hint, keys);
    }

    /** The height of the title menu's rows, whose tallest text box is {@code itemH} high. */
    private static int titleRow(SceneCanvas c, List<String> items, int itemH) {
        return Math.max(SitarScene.TITLE_ROW, items.stream().anyMatch(item -> SitarUi.tall(c, item)) ? 18 : itemH + 1);
    }
    /** Rows for the title menu from {@code top} to the footer. */
    private int titleRoom(SceneCanvas c, String hint, String keys, int top) {
        return Math.min(132, 222 - SitarUi.footerHeight(c, hint, s.keyHelp ? keys : "", lang()) - top);
    }
    /** The title card's width: wider when a row's label would not fit. */
    private static int titleCardWidth(SceneCanvas c, List<String> items, int itemH, int width) {
        int widest = 0;
        for (String item : items) widest = Math.max(widest, SitarUi.labelWidth(c, item));
        return Math.min(c.width() - 120, Math.max(itemH > 10 ? width + 36 : width, widest + 28));
    }
    /** Tells the scene where the title's rows are, for the mouse. */
    private void titleRows(int top, int width, int pitch, int visible) {
        s.titleTop = top; s.titleWidth = width; s.titlePitch = pitch; s.titleVisible = visible;
    }

    private int glide(long now) {
        return s.cursor.target() == s.selected * 16 ? s.cursor.at(now) : s.selected * 16;
    }

    private static int bar(int offset, int rows, int rowHeight) {
        return Math.max(0, Math.min((rows - 1) * rowHeight, offset));
    }

    // ---------------------------------------------------------------- selection lists

    private void drawList(SceneCanvas c, List<String> rows, int visible, long now) {
        List<String> labels = SitarUi.oneFace(c, rows);
        int maxH = 8;
        for (String label : labels) maxH = Math.max(maxH, SitarUi.lineHeight(c, label));
        int fittedVisible = Math.max(1, Math.min(visible, 126 / Math.max(18, maxH + 2)));
        int first = s.listFirst(labels.size(), fittedVisible), rowHeight = 126 / fittedVisible;
        int width = c.width() - 168;
        int bar = bar(glide(now) * rowHeight / 16 - first * rowHeight, Math.min(fittedVisible, labels.size()), rowHeight);
        SitarUi.highlight(c, 18, 60 + bar, width, rowHeight - 1);
        for (int row = 0; row < Math.min(fittedVisible, labels.size()); row++)
            SitarUi.choiceLabel(c, labels.get(first + row), 18, 60 + row * rowHeight, width, rowHeight - 1, s.selected == first + row);
        if (labels.size() > fittedVisible) position(c, labels.size());
    }

    private void drawChoices(SceneCanvas c, SceneCanvas base, long now) {
        Screen screen = s.screen;
        String heading = screen == Screen.CHARACTERS ? m().text("choose.performer", Map.of("player", s.choosingSecond ? 2 : 1))
                : screen == Screen.ROLES ? m().text("choose.instrument")
                : screen == Screen.DIFFICULTY ? m().text("choose.difficulty")
                : m().text("choose.song");
        String fittedHeading = SitarUi.fit(c, heading, c.width() - 24);
        SitarUi.text(c, fittedHeading, 12, headingY(c, fittedHeading), GOLD);
        int paneWidth = c.width() - 156;
        SitarUi.panel(c, 12, 55, paneWidth, 136);
        if (screen == Screen.CHARACTERS) drawList(c, s.roster.stream().map(Roster::label).toList(), 7, now);
        else if (screen == Screen.ROLES) drawList(c, java.util.Arrays.stream(Role.values()).map(r -> SitarMessages.roleLabel(m(), r)).toList(), 4, now);
        else if (screen == Screen.DIFFICULTY) drawList(c, java.util.Arrays.stream(Difficulty.values()).map(d -> SitarMessages.difficultyLabel(m(), d)).toList(), 4, now);
        else {
            List<SongSpec> choices = s.setlistSongs();
            int first = s.listFirst(choices.size(), 4);
            if (!choices.isEmpty())
                SitarUi.highlight(c, 18, 60 + bar(glide(now) * 31 / 16 - first * 31, Math.min(4, choices.size()), 31), paneWidth - 12, 29);
            for (int row = 0; row < Math.min(4, choices.size()); row++) {
                int i = first + row; SongSpec choice = choices.get(i); int y = 60 + row * 31;
                boolean supported = choice.availableRoles().contains(s.role);
                boolean nativeRow = SitarUi.nativeType(c);
                String songTitle = !supported ? m().text("choose.change_part_song", Map.of("song", choice.label())) : choice.label();
                int titleH = SitarUi.lineHeight(c, songTitle);
                String detail;
                if (s.mode == Mode.CAREER) {
                    detail = m().text("choose.career_song_detail", Map.of(
                            "kind", s.careerWorld.requiredSongIds().contains(choice.id()) ? "main" : "side",
                            "cleared", s.career.cleared(choice.id()) ? "yes" : "no",
                            "seconds", choice.durationFrames() / 60));
                } else {
                    detail = m().text("choose.song_detail", Map.of(
                            "game", choice.game().toUpperCase(Locale.ROOT),
                            "seconds", choice.durationFrames() / 60));
                }
                // In the small fonts the title has the row's middle and its detail the foot; larger letters share it out.
                int detailH = SitarUi.lineHeight(c, detail);
                boolean tall = SitarUi.tall(c, songTitle) || SitarUi.tall(c, detail);
                boolean small = !nativeRow && titleH <= 10 && detailH <= 10;
                SitarUi.choiceLabel(c, songTitle, 18, y, paneWidth - 12, tall ? 14 : small ? 25 : Math.max(15, titleH), s.selected == i);
                int detailY = tall ? SitarUi.middle(c, detail, y + 14, 15) : nativeRow ? y + 17
                        : small ? y + 19 : Math.min(y + 29 - Math.min(14, detailH), y + Math.max(15, titleH + 1));
                SitarUi.text(c, SitarUi.fit(c, detail, paneWidth - 36), 39, detailY, DIM);
            }
            if (choices.size() > 4) position(c, choices.size());
        }
        Roster preview = screen == Screen.CHARACTERS ? s.roster.get(s.selected) : s.performer;
        Role previewRole = screen == Screen.ROLES ? Role.values()[s.selected] : s.role;
        int previewX = c.width() - 140;
        SitarUi.panel(c, previewX, 55, 128, 136);
        String modeName = SitarUi.fit(c, s.modeLabel(), 122);
        SitarUi.center(c, modeName, previewX, 63, 128, CYAN);
        SitarUi.center(c, SitarUi.fit(c, preview.label(), 116), previewX, 63 + Math.max(15, SitarUi.lineHeight(c, modeName)), 128, CREAM);
        int drop = screen == Screen.CHARACTERS || screen == Screen.ROLES
                ? (int) Math.round(-6 * (1 - Motion.easeOut(s.cursor.settled(now, 8)))) : 0;
        standOnLine(c, s.actor(preview), previewX + 64, 142, now, previewRole, drop);
        SitarUi.center(c, SitarUi.fit(c, handling(previewRole), 124), previewX, 160, 128, GOLD);
        String notice = s.noticeText();
        String status = notice.isEmpty()
                ? s.performer.label() + " / " + s.shortRole() + " / " + SitarMessages.difficultyLabel(m(), s.difficulty)
                : notice;
        String keys = m().text(screen == Screen.SONGS && s.mode == Mode.CAREER ? "choose.keys_career" : "choose.keys_default");
        if (screen == Screen.SONGS && s.mode == Mode.CAREER) {
            SitarUi.frame(c, previewX + 8, 171, 112, 18, CYAN);
            String btn = SitarUi.fit(c, m().text("choose.part_and_level"), 106);
            SitarUi.center(c, btn, previewX, 171 + Math.max(1, (18 - SitarUi.lineHeight(c, btn)) / 2), 128, CREAM);
        } else {
            // The status line names the level too, so a tall footer may take this row.
            String level = SitarUi.fit(c, SitarMessages.difficultyLabel(m(), s.difficulty), 118);
            if (SitarUi.bottom(c, level, 176) <= 224 - SitarUi.footerHeight(base, status, keys, lang()))
                SitarUi.center(c, level, previewX, 176, 128, DIM);
        }
        footer(s, base, status, keys);
    }

    /**
     * List position for a list longer than its panel, on the heading's row and right-aligned to the
     * list panel's edge, so it never sits on the panel's rim or under the last row.
     */
    private void position(SceneCanvas c, int count) {
        String at = m().text("choose.list_count", Map.of("current", s.selected + 1, "total", count));
        SitarUi.text(c, at, c.width() - 144 - SitarUi.width(c, at), headingY(c, at), DIM);
    }

    /** What a part's player handles: lanes and strum, or pads and the kick. */
    private String handling(Role role) {
        return role.drums() ? m().text("choose.pads_kick")
                : m().text("choose.frets_strum", Map.of("lanes", s.difficulty.lanes()));
    }

    /** A preview performer standing on a gold stage line at row {@code lineY}. */
    private void standOnLine(SceneCanvas c, PerformerArt art, int x, int lineY, long now, Role role) {
        standOnLine(c, art, x, lineY, now, role, 0);
    }
    private void standOnLine(SceneCanvas c, PerformerArt art, int x, int lineY, long now, Role role, int lift) {
        c.fill(x - 48, lineY, 96, 3, GOLD);
        art.draw(c, x, lineY - art.footOffset() + (art.hovers() ? -6 : 0) + lift, now, role, false);
    }

    // ---------------------------------------------------------------- career

    private static int headingY(SceneCanvas c, String text) {
        return Math.max(34, Math.min(42, 54 - SitarUi.lineHeight(c, text)));
    }

    private void drawCareerBoard(SceneCanvas c, SceneCanvas base, long now) {
        boolean tourMenu = s.screen == Screen.TOURS;
        String boardHeading = tourMenu ? m().text("career.choose_journey")
                : SitarUi.fit(c, SitarMessages.tourTitle(m(), s.careerTour), c.width() - 230);
        SitarUi.text(c, boardHeading, 12, headingY(c, boardHeading), GOLD);
        int pane = c.width() - 156, x = c.width() - 140;
        SitarUi.panel(c, 12, 55, pane, 136); SitarUi.panel(c, x, 55, 128, 136);
        String route = m().text("career.tour_route");
        boolean tall = SitarUi.tall(c, route);
        if (tourMenu) {
            SitarUi.highlight(c, 18, 60 + bar(glide(now) * 40 / 16, s.tours.size(), 40), pane - 12, 36);
            for (int i = 0; i < s.tours.size(); i++) {
                CareerTour tour = s.tours.get(i);
                SitarUi.choiceLabel(c, SitarMessages.tourTitle(m(), tour), 18, 60 + i * 40, pane - 12, tall ? 18 : 22, s.selected == i);
                String detail = s.career.complete(tour)
                        ? m().text("career.tour_complete_detail", Map.of("cleared", s.career.cleared(tour)))
                        : m().text("career.tour_progress", Map.of("cleared", s.career.cleared(tour), "worlds", tour.worlds().size()));
                SitarUi.text(c, SitarUi.fit(c, detail, pane - 36), 39, (tall ? 75 : 82) + i * 40, DIM);
            }
            CareerTour preview = s.tours.get(s.selected);
            SitarUi.center(c, preview.game().toUpperCase(Locale.ROOT), x, 65, 128, CYAN);
            standOnLine(c, s.actor(s.performer), x + 64, 132, now, s.role);
            c.clip(x + 4, 144, 120, 44);
            SitarUi.wrapped(c, SitarMessages.tourSubtitle(m(), preview), x + 10, 146, 108, CREAM, lang());
            c.unclip();
        } else {
            List<CareerWorld> worlds = s.careerTour.worlds();
            boolean complete = s.career.complete(s.careerTour);
            int pitch = tall ? 31 : 24, visible = Math.min(tall ? 4 : 5, worlds.size());
            s.worldPitch = pitch; s.worldVisible = visible; s.boardButton = tall ? 19 : 12;
            s.replayTop = !tall ? 171 : complete ? 146 : 165; s.finaleTop = tall ? 166 : 184;
            int first = s.listFirst(worlds.size(), visible);
            SitarUi.highlight(c, 18, 60 + bar(glide(now) * pitch / 16 - first * pitch, visible, pitch), pane - 12, tall ? 16 : 14);
            for (int row = 0; row < visible; row++) {
                int i = first + row; CareerWorld world = worlds.get(i); int y = 60 + row * pitch;
                boolean unlocked = s.career.unlocked(s.careerTour, world);
                String worldName = SitarMessages.worldTitle(m(), world);
                SitarUi.choiceLabel(c, unlocked ? worldName : m().text("career.locked_world", Map.of("world", worldName)),
                        18, y, pane - 12, tall ? 16 : 14, s.selected == i);
                String detail = m().text("career.world_detail", Map.of(
                        "index", i + 1,
                        "cleared", s.career.cleared(world),
                        "required", world.requiredSongIds().size(),
                        "complete", s.career.complete(world) ? "yes" : "no"));
                SitarUi.text(c, SitarUi.fit(c, detail, pane - 36), 39, y + (tall ? 12 : 14), DIM);
            }
            position(c, worlds.size());
            CareerWorld preview = worlds.get(s.selected);
            // A tall script has no room for the map's title once both buttons show.
            int gigsTop = !tall ? 78 : complete ? 55 : 70, mapTop = gigsTop + (tall ? 24 : 13), mapPitch = tall ? 13 : 15;
            if (!tall || !complete) SitarUi.center(c, SitarUi.fit(c, route, 118), x, tall ? 55 : 63, 128, GOLD);
            SitarUi.center(c, SitarUi.fit(c, m().text("career.side_gigs", Map.of("count", preview.sideSongIds().size())), 118), x, gigsTop, 128, DIM);
            for (int i = 0; i < worlds.size(); i++) {
                int column = i % 3, row = i / 3, nx = x + 20 + column * 34, ny = mapTop + row * mapPitch;
                int color = s.career.complete(worlds.get(i)) ? GOLD : s.career.unlocked(s.careerTour, worlds.get(i)) ? CYAN : 0xFF365E95;
                if (column < 2 && i + 1 < worlds.size()) c.fill(nx + 10, ny + 4, 25, 1, DIM);
                if (i + 3 < worlds.size()) c.fill(nx + 4, ny + 8, 1, mapPitch - 7, DIM);
                c.fill(nx, ny, 9, 9, color);
                if (i == s.selected) {
                    int grow = s.reducedFlashes() ? 0 : (int) (now / 20 % 2);
                    SitarUi.frame(c, nx - 2 - grow, ny - 2 - grow, 13 + grow * 2, 13 + grow * 2, CREAM);
                }
            }
            boardButton(c, m().text("career.replay_scene"), x, s.replayTop, CYAN, CREAM);
            if (complete) boardButton(c, m().text("career.tour_finale"), x, s.finaleTop, GOLD, GOLD);
        }
        String notice = s.noticeText();
        String status = notice.isEmpty()
                ? s.performer.label() + " / " + s.shortRole() + " / " + SitarMessages.difficultyLabel(m(), s.difficulty)
                : notice;
        String keys = tourMenu ? m().text("career.keys_tours")
                : m().text(s.career.complete(s.careerTour) ? "career.keys_worlds_complete" : "career.keys_worlds");
        footer(s, base, status, keys);
    }

    private void boardButton(SceneCanvas c, String label, int x, int y, int frame, int color) {
        SitarUi.frame(c, x + 8, y, 112, s.boardButton, frame);
        String shown = SitarUi.fit(c, label, 106);
        SitarUi.center(c, shown, x, SitarUi.tall(c, shown) ? SitarUi.middle(c, shown, y, s.boardButton) : y + 1, 128, color);
    }

    private void drawStory(SceneCanvas base, long now) {
        CareerStory.Scene story = s.currentStory();
        CareerStory.Line line = story.lines().get(Math.min(s.storyLine, story.lines().size() - 1));
        List<Roster> cast = new ArrayList<>();
        for (CareerStory.Line each : story.lines())
            if (each.speaker() != null && !cast.contains(each.speaker()) && cast.size() < 4) cast.add(each.speaker());
        if (cast.isEmpty()) cast.add(s.performer);
        int width = base.width(), speakerX = -1;
        for (int i = 0; i < cast.size(); i++) {
            Roster who = cast.get(i);
            int x = 48 + (width - 96) * (2 * i + 1) / (2 * cast.size());
            int floor = s.venue == null ? ConcertStage.FLOOR_ROW : s.venue.floorRow(x, 0);
            PerformerArt art = s.actor(who);
            if (who == line.speaker()) {
                speakerX = x;
                base.fill(x - 26, floor - 1, 52, 3, 0x30FFF2C0);
            }
            art.draw(base, x, floor - art.footOffset() + (art.hovers() ? -6 : 1), now, who == s.performer ? s.role : signature(who), false);
        }
        SitarUi.header(base, 0, "", m());
        String title = SitarUi.fit(base, story.title(), width - 140);
        SitarUi.text(base, title, width - 12 - SitarUi.width(base, title),
                Math.max(4, (32 - SitarUi.lineHeight(base, title)) / 2), CYAN);
        SceneCanvas c = entering(base, now);
        String who = line.speaker() == null ? m().text("story.backstage")
                : line.action() ? m().text("story.stage_business", Map.of("speaker", line.speaker().label()))
                : line.speaker().label();
        int whoH = Math.max(10, SitarUi.lineHeight(c, who));
        int textTop = STORY_TOP + 8 + whoH + 4;
        int textH = SitarUi.wrappedHeight(c, line.text(), width - 44, lang());
        int boxHeight = Math.min(114, Math.max(STORY_HEIGHT, (textTop - STORY_TOP) + textH + 6));
        SitarUi.panel(c, 12, STORY_TOP, width - 24, boxHeight);
        if (speakerX >= 0) {
            for (int i = 0; i < 7; i++) {
                c.fill(speakerX - 6 + i, STORY_TOP + boxHeight - 1 + i, 13 - i * 2, 1, 0xFF365E95);
                if (i < 6) c.fill(speakerX - 5 + i, STORY_TOP + boxHeight - 1 + i, 11 - i * 2, 1, 0xF011244D);
            }
        }
        boolean headerHost = !SitarUi.coversBlock(c, who);
        SitarUi.drawUniform(c, SitarUi.fitUniform(c, who, width - 84, headerHost), 22, STORY_TOP + 6, GOLD, headerHost);
        String count = (s.storyLine + 1) + "/" + story.lines().size();
        SitarUi.drawUniform(c, count, width - 22 - SitarUi.widthUniform(c, count, headerHost), STORY_TOP + 6, DIM, headerHost);
        double t = Motion.easeOut(Motion.progress(now, s.storyLineTick, 6));
        try (var words = new SceneCanvasTransform(c, 0, 0, (float)(t >= 1 ? 1 : 0.3 + 0.7 * t))) {
            words.clip(18, textTop - 2, width - 36, boxHeight - (textTop - STORY_TOP) - 2);
            SitarUi.wrapped(words, line.text(), 22, textTop + (int) Math.round(3 * (1 - t)), width - 44, line.action() ? CYAN : CREAM, lang());
            words.unclip();
        }
        footer(s, base, m().text("story.footer_status", Map.of("performer", s.performer.label(), "role", s.shortRole())),
                m().text("story.footer_keys"));
    }

    private static Role signature(Roster who) {
        return switch (who) {
            case SONIC -> Role.SITAR;
            case TAILS, MECHA_SONIC -> Role.SYNTH;
            case KNUCKLES, SILVER_SONIC, EGG_ROBO -> Role.BONGOS;
            case ROBOTNIK -> Role.HARP;
        };
    }

    // ---------------------------------------------------------------- loading and count-in

    private void drawLoading(SceneCanvas base, long now) {
        int width = base.width();
        base.fill(0, 0, width, base.height(), 0x40000D28);
        PerformerArt art = s.actor(s.performer);
        int x = width - 44, floor = s.venue == null ? ConcertStage.FLOOR_ROW : s.venue.floorRow(x, 0);
        art.draw(base, x, floor - art.footOffset() + (art.hovers() ? -6 : 1), now, s.role, false);
        boolean card = titleCard(base, now, false);
        String loadStatus = m().text(s.preparingPart ? "loading.isolating" : "loading.rendering",
                Map.of("percent", s.loadingProgress()));
        if (!card && SitarUi.nativeType(base)) {
            nativeCard(base, now, false);
            int progress = s.loadingBar.at(now);
            String loadKeys = s.keyHelp ? m().text("loading.keys_native") : "";
            int barY = Math.min(190, 224 - SitarUi.footerHeight(base, loadStatus, loadKeys, lang()) - 10);
            // The same flat, shadowed bar as the performance meters, in the card's yellow.
            meter(base, 16, barY, width - 128, progress / 100.0, SitarUi.CARD_YELLOW);
            footer(s, base, loadStatus, m().text("loading.keys_native"));
            return;
        }
        if (!card) SitarUi.header(base, 0, m().text("header.loading"), m());
        if (!card) {
            double t = Motion.easeOut(Motion.progress(now, s.loadingTick, 16));
            try (var c = new SceneCanvasTransform(base, (int) Math.round(-40 * (1 - t)), 0, (float)t)) {
                SitarUi.panel(c, 16, 52, width - 128, 96);
                int y = 58;
                String eyebrow = m().text(s.calibratePending ? "loading.soundcheck" : "loading.next_up");
                SitarUi.text(c, eyebrow, 28, y, CYAN);
                y += Math.max(14, SitarUi.lineHeight(c, eyebrow) + 2);
                String songTitle = s.calibratePending ? m().text("loading.tap_calibration") : s.song.label();
                SitarUi.label(c, songTitle, 28, y, width - 152, GOLD);
                y += Math.max(18, SitarUi.lineHeight(c, songTitle) + 4);
                String meta = m().text("loading.song_meta", Map.of(
                        "game", s.song.game().toUpperCase(Locale.ROOT),
                        "seconds", s.song.durationFrames() / 60,
                        "mode", s.modeLabel()));
                SitarUi.text(c, SitarUi.fit(c, meta, width - 152), 28, y, DIM);
                y += Math.max(14, SitarUi.lineHeight(c, meta) + 2);
                String perf = m().text("loading.performer_line", Map.of(
                        "performer", s.performer.label(),
                        "role", s.shortRole(),
                        "difficulty", SitarMessages.difficultyLabel(m(), s.difficulty)));
                SitarUi.text(c, SitarUi.fit(c, perf, width - 152), 28, y, CREAM);
                y += Math.max(16, SitarUi.lineHeight(c, perf) + 3);
                if (y < 138) SitarUi.text(c, m().text("loading.get_ready"), 28, y, GOLD);
            }
        } else {
            String who = m().text("loading.performer_line", Map.of(
                    "performer", s.performer.label(),
                    "role", s.shortRole(),
                    "difficulty", SitarMessages.difficultyLabel(m(), s.difficulty)));
            SitarUi.text(base, SitarUi.fit(base, who, width - 140), 16, 174, CREAM);
        }
        int progress = s.loadingBar.at(now);
        base.fill(16, 186, width - 128, 6, INK);
        base.fill(17, 187, (width - 130) * progress / 100, 4, CYAN);
        footer(s, base, loadStatus, m().text("loading.keys"));
    }

    private boolean titleCard(SceneCanvas c, long now, boolean leaving) {
        SongSpec song = s.song;
        if (s.calibratePending || song == null || !song.game().equals("s3k") || !song.label().contains("Zone")) return false;
        SceneRomArt rom = s.context.art().rom(song.game());
        if (rom == null || !rom.hasTitleCard(song.zone(), song.act())) return false;
        SceneSpriteSet card = rom.titleCard(song.zone(), song.act());
        if (card == null) return false;
        long arriving = (leaving ? s.screenTick : now) - s.loadingTick;
        long exit = leaving ? now - s.screenTick + 1 : 0;
        if (leaving && exit > 40) return false;
        int offset = (c.width() - 320) / 2;
        for (int i = 0; i < Math.min(4, card.frameCount()); i++) {
            var sprite = card.frame(i);
            if (sprite == null) continue;
            var position = TitleCardPresentation.position(i, Math.max(0, arriving), exit);
            c.draw(sprite, position.x() + offset, position.y(), SceneDraw.plain());
        }
        return true;
    }

    private void nativeCard(SceneCanvas c, long now, boolean leaving) {
        if (s.calibratePending || s.song == null) return;
        int width = c.width();
        double in = Motion.easeOut(Motion.progress(leaving ? s.screenTick : now, s.loadingTick, 16));
        double out = leaving ? Motion.progress(now, s.screenTick + 30, 8) : 0;
        if (out >= 1) return;
        int offset = (int) Math.round(width * (1 - in) + width * out);
        String name = s.song.label().toUpperCase(Locale.ROOT);
        int scale = 1;
        String who = m().text("loading.performer_native", Map.of(
                "performer", s.performer.label(),
                "role", s.shortRole(),
                "difficulty", SitarMessages.difficultyLabel(m(), s.difficulty)));
        int whoH = SitarUi.lineHeight(c, who);
        int bandHeight = 16 * scale + Math.max(26, whoH + 16), y = 72;
        SitarUi.cardBand(c, offset, y, width, bandHeight);
        SitarUi.heading(c, name, offset + width - 24 - SitarUi.headingWidth(c, name, scale), y + 5, scale, CREAM);
        String fittedWho = SitarUi.fit(c, who, width - 48);
        SitarUi.text(c, fittedWho, offset + width - 24 - SitarUi.width(c, fittedWho), y + 16 * scale + 8, GOLD);
        c.fill(offset, y - 24, 6, bandHeight + 24, SitarUi.CARD_RED);
    }

    private void drawPerformance(SceneCanvas c, long now) {
        if (SitarUi.nativeType(c) && s.session2 == null) { drawNativePerformance(c, now); return; }
        RhythmSession session = s.session;
        long position = s.player != null ? s.player.samplePosition() : session.position();
        int rate = s.prepared.sampleRate();
        int lanes = s.role.drums() ? 4 : s.difficulty.lanes();
        double t = s.previousScreen == Screen.PAUSED ? 1 : Motion.easeOut(Motion.progress(now, s.screenTick, Motion.ENTER_TICKS));
        try (var hud = new SceneCanvasTransform(c, 0, 0, (float)t)) {
            hud.fill(0, 0, c.width(), 35, 0xF00B2457); hud.fill(0, 34, c.width(), 1, GOLD);
            SitarUi.text(hud, SitarUi.fit(hud, s.song.label(), c.width() - 130), 8, 6, GOLD);
            String roleDiff = s.shortRole() + " / " + SitarMessages.difficultyLabel(m(), s.difficulty);
            SitarUi.text(hud, SitarUi.fit(hud, roleDiff, c.width() - 140), 8, 20, CREAM);
            String modeText = SitarUi.fit(hud, s.modeLabel(), 110);
            SitarUi.text(hud, modeText, c.width() - 8 - SitarUi.width(hud, modeText), 20, CYAN);
            if (s.session2 == null) {
                s.highway.draw(c, session, position, rate, s.settings, s.role.drums(), lanes,
                        c.width() / 2 - 98, 53, 196, 130, now, m());
                SitarUi.panel(hud, 7, 47, 78, 136);
                SitarUi.text(hud, SitarUi.fit(hud, m().text("hud.score"), 64), 14, 53, CREAM);
                SitarUi.text(hud, Long.toString(session.score()), 14, 69, GOLD);
                SitarUi.text(hud, "X" + session.multiplier(), 14, 83, session.starActive() ? CYAN : GOLD);
                SitarUi.text(hud, SitarUi.fit(hud, m().text("hud.rock"), 64), 14, 98, CREAM);
                meter(hud, 13, 114, 63, session.rock(), rockColor(session));
                SitarUi.text(hud, SitarUi.fit(hud, m().text("hud.star_power"), 64), 14, 131, CREAM);
                meter(hud, 13, 147, 63, session.starCharge(), CYAN);
                String spState = m().text(session.starActive() ? "hud.star_power_active"
                        : session.starCharge() >= .5 ? "hud.ready_exclaim" : "hud.build_it");
                SitarUi.text(hud, SitarUi.fit(hud, spState, 66), 14, 162, GOLD);
                int x = c.width() - 47, floor = s.venue == null ? ConcertStage.FLOOR_ROW : s.venue.floorRow(x, 0);
                PerformerArt art = s.actor(s.performer);
                art.draw(c, x, floor - art.footOffset() + (art.hovers() ? -6 : 1), now, s.role, s.screen == Screen.PLAY);
                SitarUi.text(hud, SitarUi.fit(hud, s.performer.label().toUpperCase(Locale.ROOT), 80), c.width() - 84, 42, CREAM);
                if (s.mode == Mode.PRACTICE) SitarUi.text(hud, SitarUi.fit(hud, m().text("hud.no_fail"), 80), c.width() - 84, 54, CYAN);
                if (s.online != null) SitarUi.text(hud, SitarUi.fit(hud, m().text("hud.peer_score", Map.of("score", s.online.remoteScore())), 80), c.width() - 84, 54, CYAN);
            } else {
                int half = c.width() / 2;
                drawPlayerHud(hud, session, s.performer, 0, half);
                drawPlayerHud(hud, s.session2, s.performer2, half, half);
                drawLocalPerformer(c, session, 0, half, now);
                drawLocalPerformer(c, s.session2, half, half, now);
                s.highway.draw(c, session, position, rate, s.settings, s.role.drums(), lanes, 12, 77, half - 84, 107, now, m());
                s.highway2.draw(c, s.session2, position, rate, s.settings2, s.role.drums(), lanes, half + 12, 77, half - 84, 107, now, m());
                c.fill(half - 1, 37, 2, 158, 0xFF365E95);
            }
        }
        countIn(c, position, rate);
        if (s.autoplay) SitarUi.text(c, m().text("hud.demo"), 14, 185, CYAN);
        double progress = Math.max(0, Math.min(1, position / (double) s.prepared.lengthSamples()));
        c.fill(0, 197, c.width(), 2, INK); c.fill(0, 197, (int) (c.width() * progress), 2, GOLD);
        String streakLine = s.session2 == null
                ? m().text("hud.streak_best", Map.of("streak", session.streak(), "best", session.bestStreak()))
                : m().text("hud.streak_two_player", Map.of("p1", session.streak(), "p2", s.session2.streak()));
        String keys = s.mode == Mode.PRACTICE ? m().text("hud.keys_practice")
                : s.session2 != null ? m().text(s.role.drums() ? "hud.keys_two_drums" : "hud.keys_two_frets")
                : m().text("hud.keys_solo");
        footer(s, c, streakLine, keys);
    }

    static final int NATIVE_HIGHWAY_TOP = 22, NATIVE_HIGHWAY_HEIGHT = 168, NATIVE_HIGHWAY_WIDTH = 224;

    private void drawNativePerformance(SceneCanvas c, long now) {
        RhythmSession session = s.session;
        long position = s.player != null ? s.player.samplePosition() : session.position();
        int rate = s.prepared.sampleRate();
        int lanes = s.role.drums() ? 4 : s.difficulty.lanes();
        int width = c.width();
        s.highway.draw(c, session, position, rate, s.settings, s.role.drums(), lanes,
                width / 2 - NATIVE_HIGHWAY_WIDTH / 2, NATIVE_HIGHWAY_TOP, NATIVE_HIGHWAY_WIDTH, NATIVE_HIGHWAY_HEIGHT, now, m());
        int x = width - 47, floor = s.venue == null ? ConcertStage.FLOOR_ROW : s.venue.floorRow(x, 0);
        PerformerArt art = s.actor(s.performer);
        int feet = floor - art.footOffset() + (art.hovers() ? -6 : 1);
        art.draw(c, x, feet, now, s.role, s.screen == Screen.PLAY);
        if (session.starActive() && s.effects != null && !s.reducedFlashes()) s.effects.stars(c, x, feet - 20, now);
        double t = s.previousScreen == Screen.PAUSED ? 1 : Motion.easeOut(Motion.progress(now, s.screenTick, Motion.ENTER_TICKS));
        try (var hud = new SceneCanvasTransform(c, (int) Math.round(-24 * (1 - t)), 0, (float) t)) {
            String scoreLabel = m().text("hud.score");
            String timeLabel = m().text("hud.time");
            String scoreStr = Long.toString(session.score());
            long seconds = Math.max(0, position) / rate;
            String timeStr = seconds / 60 + ":" + (seconds % 60 < 10 ? "0" : "") + seconds % 60;
            int scoreRight = Math.max(120, 16 + SitarUi.hudLabelWidth(hud, scoreLabel) + 6 + SitarUi.digitsWidth(hud, scoreStr, 1));
            int timeRight = Math.max(88, 16 + SitarUi.hudLabelWidth(hud, timeLabel) + 6 + SitarUi.digitsWidth(hud, timeStr, 1));
            int scoreH = SitarUi.hudLabelHeight(hud, scoreLabel);
            int timeH = SitarUi.hudLabelHeight(hud, timeLabel);
            int timeY = scoreH > 18 ? 27 : 24;
            int multY = timeH > 18 ? timeY + 21 : 42;
            int rockY = Math.max(66, multY + 22);
            SitarUi.hudLabel(hud, scoreLabel, 16, 8, GOLD);
            SitarUi.digits(hud, scoreStr, scoreRight, 8, 1, CREAM);
            SitarUi.hudLabel(hud, timeLabel, 16, timeY, GOLD);
            SitarUi.digits(hud, timeStr, timeRight, timeY, 1, CREAM);
            int multiplier = session.multiplier();
            int multiplierColour = session.starActive() && !s.reducedFlashes() && now / 8 % 2 == 0 ? CREAM : GOLD;
            // The digits follow the X at the HUD's own letter spacing.
            String times = Integer.toString(multiplier);
            int timesRight = 16 + SitarUi.headingWidth(hud, "X", 1) + 2 + SitarUi.digitsWidth(hud, times, 1);
            SitarUi.heading(hud, "X", 16, multY, 1, multiplierColour);
            SitarUi.digits(hud, times, timesRight, multY, 1, multiplierColour);
            // These words sit straight on the venue (clouds, water, grass), so they carry a rim.
            String rockLabel = SitarUi.fit(hud, m().text("hud.rock"), 72);
            SitarUi.overlay(hud, rockLabel, 16, rockY, CREAM);
            int rockBarY = rockY + Math.max(10, SitarUi.lineHeight(hud, rockLabel) + 2);
            meter(hud, 16, rockBarY, 72, session.rock(), rockColor(session));
            String spLabel = SitarUi.fit(hud, m().text(session.starActive() ? "hud.star_power"
                    : session.starCharge() >= .5 ? "hud.star_ready" : "hud.star"), 74);
            int spY = rockBarY + 10;
            SitarUi.overlay(hud, spLabel, 16, spY, session.starActive() || session.starCharge() >= .5 ? GOLD : CREAM);
            int spBarY = spY + Math.max(10, SitarUi.lineHeight(hud, spLabel) + 2);
            meter(hud, 16, spBarY, 72, session.starCharge(), CYAN);
            String streakText = SitarUi.fit(hud, m().text("hud.streak", Map.of("count", session.streak())), 76);
            int stY = spBarY + 10;
            SitarUi.overlay(hud, streakText, 16, stY, session.streak() >= 50 ? GOLD : CREAM);
            int badgeY = stY + Math.max(14, SitarUi.lineHeight(hud, streakText) + 2);
            if (s.mode == Mode.PRACTICE) SitarUi.overlay(hud, SitarUi.fit(hud, m().text("hud.no_fail"), 76), 16, badgeY, CYAN);
            if (s.online != null) SitarUi.overlay(hud, SitarUi.fit(hud, m().text("hud.peer_score", Map.of("score", s.online.remoteScore())), 76), 16, badgeY, CYAN);
        }
        // The capture tools' scripted player is labelled on screen; it saves nothing.
        if (s.autoplay) {
            String auto = m().text("hud.autoplay");
            SitarUi.overlay(c, auto, width - 12 - SitarUi.width(c, auto), 8, DIM);
        }
        countIn(c, position, rate);
        double progress = Math.max(0, Math.min(1, position / (double) s.prepared.lengthSamples()));
        c.fill(0, 221, width, 3, 0xC0000000); c.fill(0, 221, (int) (width * progress), 2, SitarUi.CARD_YELLOW);
    }

    private void countIn(SceneCanvas c, long position, int rate) {
        if (position < 0) {
            long remaining = -position;
            int digit = (int) ((remaining + rate - 1) / rate);
            double through = 1 - (remaining - (digit - 1L) * rate) / (double) rate;
            try (var faded = new SceneCanvasTransform(c, 0, 0, (float)(1 - 0.5 * through * through))) {
                SitarUi.big(faded, Integer.toString(digit), c.width() / 2, 92 - (int) Math.round(6 * through), 5, GOLD);
            }
        } else if (position < rate / 2) {
            double through = position / (rate / 2.0);
            try (var faded = new SceneCanvasTransform(c, 0, 0, (float)(1 - through))) {
                SitarUi.big(faded, m().text("hud.go"), c.width() / 2, 92, 4, SitarUi.nativeType(faded) ? GOLD : CYAN);
            }
        }
    }

    private static int rockColor(RhythmSession who) {
        return who.failed() ? RED : who.rock() < .25 ? 0xFFFFB04B : 0xFF6CDA66;
    }

    private void drawPlayerHud(SceneCanvas c, RhythmSession who, Roster actor, int x, int width) {
        SitarUi.text(c, SitarUi.fit(c, actor.label(), width - 20), x + 10, 40, CREAM);
        String line = m().text("hud.player_score_mult", Map.of("score", who.score(), "mult", who.multiplier()));
        SitarUi.text(c, SitarUi.fit(c, line, width - 20), x + 10, 52, who.starActive() ? CYAN : GOLD);
        meter(c, x + 10, 66, width / 2 - 15, who.rock(), rockColor(who));
        meter(c, x + width / 2 + 5, 66, width / 2 - 15, who.starCharge(), CYAN);
    }
    private void drawLocalPerformer(SceneCanvas c, RhythmSession active, int x, int width, long now) {
        int centre = x + width - 36, floor = s.venue == null ? ConcertStage.FLOOR_ROW : s.venue.floorRow(centre, 0);
        PerformerArt art = s.performanceArtist(active);
        c.clip(x + width - 72, 77, 72, 109);
        art.draw(c, centre, Math.min(floor, 185) - art.footOffset() + (art.hovers() ? -6 : 1), now, s.role, s.screen == Screen.PLAY);
        c.unclip();
    }
    private static void meter(SceneCanvas c, int x, int y, int width, double value, int color) {
        if (SitarUi.nativeType(c)) {
            c.fill(x + 1, y + 1, width, 6, 0xFF000000); c.fill(x, y, width, 6, 0xFF24246D);
            c.fill(x, y, (int) (width * value), 6, color);
            return;
        }
        c.fill(x, y, width, 9, INK); SitarUi.frame(c, x, y, width, 9, DIM);
        c.fill(x + 2, y + 2, (int) ((width - 4) * value), 5, color);
    }

    private void drawPause(SceneCanvas base, long now) {
        double t = Motion.easeOut(Motion.progress(now, s.screenTick, 6));
        base.fill(0, 0, base.width(), 224, Motion.fade(0xB8000B28, t));
        try (var c = new SceneCanvasTransform(base, 0, 0, (float)t)) {
            int x = (c.width() - 248) / 2;
            SitarUi.panel(c, x, 42, 248, 150);
            title(c, m().text("pause.title"), 52);
            List<String> items = SitarUi.oneFace(c,
                    List.of(m().text("pause.resume"), m().text("pause.retry"), m().text("pause.song_select")));
            for (int i = 0; i < 3; i++) SitarUi.choice(c, items.get(i), x + 10, 79 + i * 26, 228, 22, s.selected == i);
            String notice = s.noticeText();
            if (!notice.isEmpty()) SitarUi.wrapped(c, notice, x + 12, 160, 224, GOLD, lang());
            footer(s, base, m().text("pause.status"), m().text("pause.keys"));
        }
    }

    // ---------------------------------------------------------------- results

    private void drawResults(SceneCanvas c, SceneCanvas base, long now) {
        PerformanceResult result = s.result;
        RhythmSession session = s.session;
        int width = c.width() - 156;
        boolean failed = result.failed();
        String heading = failed ? m().text("results.failed")
                : s.mode == Mode.PRACTICE ? m().text("results.practice_complete")
                : s.mode == Mode.CAREER && s.careerTour != null && s.career.complete(s.careerTour) ? m().text("results.tour_complete")
                : m().text("results.stage_clear");
        if (s.mode == Mode.LOCAL_VERSUS) {
            heading = session.score() == s.session2.score() ? m().text("results.draw")
                    : m().text("results.player_wins", Map.of("player", session.score() > s.session2.score() ? 1 : 2));
        }
        if (s.mode == Mode.ONLINE_VERSUS) {
            heading = !s.online.remoteFinished() ? m().text("results.waiting_peer")
                    : session.score() == s.online.remoteScore() ? m().text("results.draw")
                    : m().text(session.score() > s.online.remoteScore() ? "results.you_win" : "results.peer_wins");
        }
        String recordNotice = s.saveBlocked ? m().text("results.save_preserved")
                : s.saveFailed ? m().text("results.save_failed")
                : s.autoplay ? m().text("results.demo_unsaved")
                : s.saved ? m().text("results.record_saved", Map.of("clears", s.profile.clears()))
                : m().text("results.no_solo_record");
        String footerSecond = s.mode == Mode.CAREER
                ? (failed ? CareerStory.retryQuip(s.performer, m()) : CareerStory.successQuip(s.performer, m()))
                : (s.keyHelp ? m().text("results.keys") : "");
        int footerH = SitarUi.footerHeight(base, recordNotice, footerSecond, lang());
        int panelTop = 55;
        int panelBottom = Math.min(191, 224 - footerH - 2);
        List<String> items = List.of(
                m().text("results.item.retry"),
                m().text("results.item.choose_song"),
                m().text(s.mode == Mode.CAREER ? "results.item.continue_tour" : "results.item.choose_performer"),
                m().text("results.item.title"));
        boolean itemsHost = false;
        for (String it : items) if (!SitarUi.coversBlock(c, it)) { itemsHost = true; break; }
        int itemH = 8;
        for (String it : items) itemH = Math.max(itemH, SitarUi.heightUniform(c, it, itemsHost));
        boolean tall = itemH > 14 || panelBottom < 185;
        if (tall) panelTop = 54;
        int panelH = panelBottom - panelTop;

        boolean nativeType = SitarUi.nativeType(c);
        if (nativeType && heading.chars().noneMatch(Character::isDigit)) {
            double open = Math.min(1, (now - s.screenTick + 1) / 6.0);
            // A long heading (PRACTICE COMPLETE) grows rightwards, keeping its left edge on the panel's.
            int band = SitarUi.headingWidth(c, heading, 1) + 28;
            SitarUi.callout(c, "", heading, Math.max(12 + width / 2, 12 + band / 2), tall ? 29 : 31, open, failed);
        } else {
            String fittedRes = SitarUi.fit(c, heading, width);
            SitarUi.text(c, fittedRes, 12, headingY(c, fittedRes), GOLD);
        }
        SitarUi.panel(c, 12, panelTop, width, panelH);
        String songRole = s.song.label() + " / " + s.shortRole();
        boolean nonEn = !"en".equals(lang());
        boolean infoHost = itemsHost || !SitarUi.coversBlock(c, songRole);
        SitarUi.drawUniform(c, SitarUi.fitUniform(c, songRole, width - 20, infoHost), 22, tall ? panelTop + 1 : 60, CREAM, infoHost);
        long tallyStart = s.screenTick + SitarScene.TALLY_DELAY;
        double counted = result.cleared() ? Motion.progress(now, tallyStart, SitarScene.TALLY_TICKS) : 1;
        long shownScore = Math.round(session.score() * counted);
        int scoreY = tall ? panelTop + 17 : 74;
        if (nativeType && s.result2 != null) {
            // Two players: name whose score this panel holds; the side panel carries player 2's.
            SitarUi.text(c, m().text("settings.value.player", Map.of("player", 1)), 22, scoreY + 5, GOLD);
            SitarUi.hudLabel(c, m().text("hud.score"), 42, scoreY, GOLD);
            SitarUi.digits(c, Long.toString(shownScore), 22 + 120, scoreY, 1, CREAM);
        } else if (nativeType) {
            SitarUi.hudLabel(c, m().text("hud.score"), 22, scoreY, GOLD);
            SitarUi.digits(c, Long.toString(shownScore), 22 + 120, scoreY, 1, CREAM);
        } else {
            SitarUi.label(c, m().text("results.score_value", Map.of("score", shownScore)), 22, scoreY + 2, width - 116, GOLD);
        }
        if (s.newRecord && counted >= 1) {
            String nb = SitarUi.fit(c, m().text("results.new_best"), 80);
            SitarUi.text(c, nb, width - 86, scoreY - 6 - (s.reducedFlashes() ? 0 : (int) (now / 16 % 2)), CYAN);
        }
        long starsFrom = tallyStart + SitarScene.TALLY_TICKS;
        for (int i = 0; i < 5; i++) {
            boolean shown = !result.cleared() || now >= starsFrom + i * 6L;
            // Centred on the score row: the native counter digits are 16 pixels tall.
            SitarUi.star(c, width - 92 + i * 12, scoreY + (nativeType ? 4 : 5), shown && i < result.stars());
        }
        if (counted >= 1) {
            int pct = (int) Math.round(result.accuracy() * 100);
            String accLine = result.fullCombo()
                    ? m().text("results.accuracy_fc", Map.of("percent", pct))
                    : m().text("results.accuracy_grade", Map.of("percent", pct, "grade", result.grade()));
            // Avoid turning '%' into English "PERCENT" in non-English locales.
            boolean accHost = infoHost || (nonEn && accLine.indexOf('%') >= 0);
            String bestLine = s.best > 0
                    ? m().text("results.best_streak", Map.of("best", s.best, "streak", session.bestStreak()))
                    : m().text("hud.streak", Map.of("count", session.bestStreak()));
            if (tall) {
                String combined = accLine + "  /  " + bestLine;
                SitarUi.drawUniform(c, SitarUi.fitUniform(c, combined, width - 20, true), 22, scoreY + 18, CYAN, true);
            } else {
                String gradeSuffix = " " + result.grade();
                if (nativeType && !accHost && !result.fullCombo() && accLine.endsWith(gradeSuffix)
                        && SitarUi.width(c, accLine) <= width - 36) {
                    // The menu font's S and 5 share a shape, so the grade gets the title-card letter.
                    String prefix = accLine.substring(0, accLine.length() - gradeSuffix.length());
                    SitarUi.text(c, prefix, 22, 96, CYAN);
                    SitarUi.gradeBadge(c, result.grade(), 22 + SitarUi.width(c, prefix) + 6, 91);
                } else {
                    SitarUi.drawUniform(c, SitarUi.fitUniform(c, accLine, width - 24, accHost), 22, 96, CYAN, accHost);
                }
                SitarUi.drawUniform(c, SitarUi.fitUniform(c, bestLine, width - 24, accHost), 22, 109, DIM, accHost);
            }
        }
        int menuTop = tall ? Math.max(scoreY + 38, panelBottom - 66) : 123;
        int menuPitch = tall ? Math.max(14, (panelBottom - 2 - menuTop) / 4) : 16;
        s.resultsMenuTop = menuTop;
        s.resultsMenuPitch = menuPitch;
        for (int i = 0; i < 4; i++) {
            int iy = menuTop + i * menuPitch;
            int boxH = Math.max(13, menuPitch - 1);
            if (s.selected == i) SitarUi.highlight(c, 18, iy, width - 12, boxH);
            String fittedItem = SitarUi.fitUniform(c, items.get(i), width - 30, itemsHost);
            int ih = SitarUi.heightUniform(c, fittedItem, itemsHost);
            int textY = iy + (ih <= boxH ? (boxH - ih) / 2 : -(ih - boxH) / 2);
            SitarUi.drawUniform(c, fittedItem, 30, textY, s.selected == i ? GOLD : CREAM, itemsHost);
        }
        int x = c.width() - 140;
        SitarUi.panel(c, x, panelTop, 128, panelH);
        // A local duel pictures its winner under PLAYER N WINS; co-op and draws keep player 1.
        boolean p2Won = s.mode == Mode.LOCAL_VERSUS && s.session2 != null && s.session2.score() > session.score();
        Roster pictured = p2Won ? s.performer2 : s.performer;
        SitarUi.center(c, SitarUi.fit(c, pictured.label(), 116), x, panelTop + 7, 128, CREAM);
        boolean twoPlayer = s.result2 != null;
        int floorY = tall ? Math.min(twoPlayer ? 122 : 134, panelBottom - (twoPlayer ? 40 : 26)) : twoPlayer ? 132 : 146;
        standOnLine(c, p2Won ? s.performanceArtist(s.session2) : s.actor(s.performer), x + 64, floorY, now, s.role);
        if (twoPlayer) {
            // Player 2's score and stars, clear of the stage line and inside the panel at any width.
            int p2y = tall ? panelBottom - 33 : 140;
            String tagP2 = m().text("settings.value.player", Map.of("player", 2));
            String score2 = Long.toString(s.result2.score());
            if (nativeType) {
                SitarUi.text(c, tagP2, x + 10, p2y + 5, GOLD);
                SitarUi.digits(c, score2, x + 118, p2y, 1, CREAM);
            } else {
                SitarUi.center(c, SitarUi.fit(c, m().text("results.p2_score", Map.of("score", s.result2.score())), 118), x, p2y + 4, 128, GOLD);
            }
            for (int i = 0; i < 5; i++) SitarUi.star(c, x + 34 + i * 12, p2y + 20, i < s.result2.stars());
        } else if (s.online != null) {
            String peer = SitarUi.fit(c, m().text("hud.peer_score", Map.of("score", s.online.remoteScore())), 118);
            SitarUi.center(c, peer, x, Math.min(164, panelBottom - SitarUi.lineHeight(c, peer) - 2), 128, GOLD);
        } else {
            String verdictText = SitarUi.fit(c, m().text(failed ? "results.try_again" : "results.great_show"), 118);
            int vy = Math.min(164, panelBottom - SitarUi.lineHeight(c, verdictText) - 2);
            SitarUi.center(c, verdictText, x, vy, 128, GOLD);
        }
        if (s.mode == Mode.CAREER) {
            SitarUi.footer(base, recordNotice,
                    failed ? CareerStory.retryQuip(s.performer, m()) : CareerStory.successQuip(s.performer, m()),
                    lang());
        } else {
            footer(s, base, recordNotice, m().text("results.keys"));
        }
    }

    // ---------------------------------------------------------------- other menus

    private void drawRecords(SceneCanvas c, SceneCanvas base) {
        SongSpec item = s.songs.get(Math.min(s.selected, s.songs.size() - 1));
        pageHeading(c, m().text("records.heading", Map.of(
                "role", s.shortRole(),
                "difficulty", SitarMessages.difficultyLabel(m(), s.difficulty))));
        SitarUi.panel(c, 12, 55, c.width() - 24, 136);
        SitarUi.text(c, SitarUi.fit(c, item.label(), c.width() - 48), 24, 65, CREAM);
        PerformanceResult record = s.profile.best(item.id(), s.role.name(), s.difficulty.name()).orElse(null);
        if (record == null) {
            SitarUi.wrapped(c, m().text("records.none"), 24, 94, c.width() - 48, DIM, lang());
        } else {
            SitarUi.text(c, m().text("records.best_score", Map.of("score", record.score())), 24, 90, GOLD);
            int stars = s.profile.bestStars(item.id(), s.role.name(), s.difficulty.name()).orElse(record).stars();
            for (int i = 0; i < 5; i++) SitarUi.star(c, 24 + i * 12, 112, i < stars);
            SitarUi.text(c, m().text("records.accuracy", Map.of("percent", (int) Math.round(record.accuracy() * 100))), 90, 112, CYAN);
            String streak = m().text("records.best_streak", Map.of(
                    "streak", record.bestStreak(),
                    "fc", record.fullCombo() ? "yes" : "no"));
            SitarUi.text(c, SitarUi.fit(c, streak, c.width() - 48), 24, 136, CREAM);
        }
        int cleared = s.tours.stream().mapToInt(s.career::cleared).sum();
        int total = s.tours.stream().mapToInt(t -> t.worlds().stream().mapToInt(w -> w.requiredSongIds().size()).sum()).sum();
        SitarUi.text(c, SitarUi.fit(c, m().text("records.main_clears", Map.of("cleared", cleared, "total", total)), c.width() - 48), 24, 164, GOLD);
        footer(s, base, m().text("records.status"), m().text("records.keys"));
    }

    private void drawHelp(SceneCanvas c, SceneCanvas base) {
        pageHeading(c, m().text("help.heading"));
        SitarUi.panel(c, 12, 55, c.width() - 24, 136);
        String play = m().text(s.role.drums() ? "help.drums" : "help.melodic"), star = m().text("help.star_power"), modes = m().text("help.modes");
        String status = m().text("help.status"), keys = m().text("help.keys");
        int area = c.width() - 48, room = Math.min(187, 222 - SitarUi.footerHeight(base, status, s.keyHelp ? keys : "", lang())) - 59;
        int height = SitarUi.wrappedHeight(c, play, area, lang()) + SitarUi.wrappedHeight(c, star, area, lang())
                + SitarUi.wrappedHeight(c, modes, area, lang()) + 18;
        s.helpRoom = Math.max(0, height - room);
        int scroll = Math.min(s.helpScroll, s.helpRoom);
        c.clip(16, 59, c.width() - 32, room);
        int y = 62 - scroll;
        y = SitarUi.wrapped(c, play, 24, y, area, CREAM, lang()) + 6;
        y = SitarUi.wrapped(c, star, 24, y, area, GOLD, lang()) + 6;
        SitarUi.wrapped(c, modes, 24, y, area, CYAN, lang());
        c.unclip();
        if (s.helpRoom > 0) scrollBar(c, 59, room, scroll, room, height);
        footer(s, base, status, keys);
    }
    /** A page's heading over its panel: higher in a taller script. */
    private static void pageHeading(SceneCanvas c, String text) {
        String shown = SitarUi.fit(c, text, c.width() - 24);
        SitarUi.text(c, shown, 12, Math.min(40, headingY(c, shown)), GOLD);
    }
    /** The bar at a panel's right edge for {@code shown} of {@code total}, from {@code first}. */
    private static void scrollBar(SceneCanvas c, int top, int height, int first, int shown, int total) {
        int x = c.width() - 19, thumb = Math.max(16, height * shown / total);
        c.fill(x, top, 3, height, 0xFF1F3868);
        c.fill(x, top + (height - thumb) * first / Math.max(1, total - shown), 3, thumb, CYAN);
    }

    private void drawError(SceneCanvas c, SceneCanvas base) {
        SitarUi.panel(c, 12, 52, c.width() - 24, 136);
        SitarUi.label(c, m().text("error.heading"), 24, 60, c.width() - 48, GOLD);
        SitarUi.wrapped(c, s.errorText(), 24, 86, c.width() - 48, CREAM, lang());
        footer(s, base, m().text("error.status"), m().text("error.keys"));
    }

    private void drawOnline(SceneCanvas c, SceneCanvas base) {
        pageHeading(c, m().text("online.heading"));
        SitarUi.panel(c, 12, 55, c.width() - 24, 136);
        if (s.screen == Screen.LOBBY) {
            OnlineMatch online = s.online;
            String statusText = online == null ? m().text("online.no_connection")
                    : SitarMessages.onlineMessage(m(), online.status());
            int y = SitarUi.wrapped(c, statusText, 24, 65, c.width() - 48, CYAN, lang()) + 4;
            if (online != null && online.choice() != null) {
                OnlineMatch.Choice choice = online.choice();
                String line1 = choice.song() + " / " + SitarMessages.difficultyLabel(m(), choice.difficulty());
                SitarUi.text(c, SitarUi.fit(c, line1, c.width() - 48), 24, y, GOLD);
                y += Math.max(16, SitarUi.lineHeight(c, line1) + 2);
                String line2 = SitarMessages.roleLabel(m(), choice.role());
                SitarUi.text(c, SitarUi.fit(c, line2, c.width() - 48), 24, y, CREAM);
                y += Math.max(16, SitarUi.lineHeight(c, line2) + 4);
            }
            c.clip(18, Math.max(y, 132), c.width() - 36, 188 - Math.max(y, 132));
            SitarUi.wrapped(c, m().text(online != null && online.host() ? "online.lobby_host_hint" : "online.lobby_guest_hint"),
                    24, Math.max(y, 136), c.width() - 48, CREAM, lang());
            c.unclip();
            footer(s, base, m().text("online.lobby_status"), m().text("online.lobby_keys"));
        } else {
            List<String> items = SitarUi.oneFace(c, List.of(
                    m().text("online.item.host_coop"),
                    m().text("online.item.host_duel"),
                    m().text("online.item.join"),
                    m().text("online.item.address", Map.of("address", s.onlineAddress)),
                    m().text("online.item.title")));
            for (int i = 0; i < items.size(); i++)
                SitarUi.choice(c, SitarUi.fit(c, items.get(i), c.width() - 75), 18, 62 + i * 24, c.width() - 36, 22, s.selected == i);
            String notice = s.noticeText();
            footer(s, base, notice.isEmpty() ? m().text("online.status_default") : notice,
                    m().text(s.editingAddress ? "online.keys_editing" : "online.keys_default"));
        }
    }

    private void drawSettings(SceneCanvas c, SceneCanvas base) {
        ControlSettings settings = s.activeSettings();
        List<Integer> rows = s.settingsRows();
        int idx = Math.max(0, rows.indexOf(s.selected));
        String pos = m().text("choose.list_count", Map.of("current", idx + 1, "total", rows.size()));
        int posW = SitarUi.width(c, pos);
        String head = m().text("settings.heading", Map.of(
                "player", s.settingsSecond ? 2 : 1,
                "profile", s.settingsDrums ? "drums" : "frets",
                "device", s.settingsPad ? "pad" : "keyboard"));
        String fittedHead = SitarUi.fit(c, head, c.width() - 36 - posW);
        SitarUi.text(c, fittedHead, 12, headingY(c, fittedHead), GOLD);
        SitarUi.text(c, pos, c.width() - 12 - posW, headingY(c, pos), DIM);
        SitarUi.panel(c, 12, 55, c.width() - 24, 136);
        String[] names = new String[rows.size()];
        boolean rowsHost = false;
        int maxNameH = 8;
        for (int r = 0; r < rows.size(); r++) {
            int i = rows.get(r);
            names[r] = i < 10 ? SitarMessages.actionName(m(), i, s.settingsDrums)
                    : switch (i) {
                        case 10 -> m().text("settings.row.input_offset");
                        case 11 -> m().text("settings.row.display_offset");
                        case 12 -> m().text("settings.row.lefty");
                        case 13 -> m().text("settings.row.calibration");
                        case 14 -> m().text("settings.row.switch_profile");
                        case 15 -> m().text("settings.row.edit_player");
                        case 16 -> m().text("settings.row.reduced_flashes");
                        case 17 -> m().text("settings.row.highway_speed");
                        default -> m().text("settings.row.restore_defaults");
                    };
            if (!SitarUi.coversBlock(c, names[r])) rowsHost = true;
        }
        for (String name : names) maxNameH = Math.max(maxNameH, SitarUi.heightUniform(c, name, rowsHost));
        int rowPitch = Math.max(16, maxNameH + 2);
        int visible = Math.max(4, Math.min(8, 128 / rowPitch));
        s.settingsVisible = visible;
        s.settingsRowPitch = rowPitch;
        int first = Math.max(0, Math.min(rows.size() - visible, idx - visible / 2));
        boolean scrollable = rows.size() > visible;
        int rowRightMargin = scrollable ? 34 : 28;
        int rowBoxW = c.width() - 18 - (scrollable ? 24 : 18);
        for (int row = first; row < Math.min(rows.size(), first + visible); row++) {
            int i = rows.get(row), y = 59 + (row - first) * rowPitch;
            if (s.selected == i) {
                c.fill(18, y, rowBoxW, rowPitch - 1, 0xFF173B6C);
                SitarUi.frame(c, 18, y, rowBoxW, rowPitch - 1, CYAN);
                c.fill(19, y + 1, 3, rowPitch - 3, GOLD);
            }
            String name = names[row];
            String value = i < 10 ? settings.binding(s.settingsDrums, s.settingsPad, i).label()
                    : switch (i) {
                        case 10 -> m().text("settings.value.ms", Map.of("ms", settings.inputOffsetMs()));
                        case 11 -> m().text("settings.value.ms", Map.of("ms", settings.displayOffsetMs()));
                        case 12 -> m().text(settings.lefty() ? "settings.value.on" : "settings.value.off");
                        case 15 -> m().text("settings.value.player", Map.of("player", s.settingsSecond ? 2 : 1));
                        case 16 -> m().text(settings.reducedFlashes() ? "settings.value.on" : "settings.value.off");
                        case 17 -> settings.scrollSpeed() + "%";
                        default -> ">";
                    };
            boolean valHost = rowsHost && !SitarUi.coversBlock(c, value);
            int valW = SitarUi.widthUniform(c, value, valHost);
            int nameMax = Math.max(80, c.width() - rowRightMargin - 36 - valW);
            int nameH = SitarUi.heightUniform(c, name, rowsHost);
            int valH = SitarUi.heightUniform(c, value, valHost);
            int textY = y + Math.max(0, (rowPitch - 1 - nameH) / 2);
            // Align short ASCII keycaps (e.g. A, S, D) visually with taller Arabic/Thai row labels.
            int valOffset = (nameH >= 18 && valH <= 10) ? 2 : 0;
            int valY = y + Math.max(0, (rowPitch - 1 - valH) / 2 + valOffset);
            SitarUi.drawUniform(c, SitarUi.fitUniform(c, name, nameMax, rowsHost), 29, textY, s.selected == i ? GOLD : CREAM, rowsHost);
            SitarUi.drawUniform(c, value, c.width() - rowRightMargin - valW, valY, CYAN, valHost);
        }
        if (scrollable) scrollBar(c, 60, 126, first, visible, rows.size());
        footer(s, base, m().text(s.capturingBinding ? "settings.status_capture" : "settings.status_default"),
                m().text(s.capturingBinding ? "settings.keys_capture" : "settings.keys_default"));
    }

    private void drawCalibration(SceneCanvas c, SceneCanvas base) {
        ControlSettings settings = s.activeSettings();
        String kickKey = settings.binding(true, false, 4).label();
        pageHeading(c, m().text("calibration.heading"));
        SitarUi.panel(c, 12, 55, c.width() - 24, 136);
        int afterText = SitarUi.wrapped(c, m().text("calibration.instructions", Map.of("key", kickKey)),
                24, 62, c.width() - 48, CREAM, lang());
        int countY = Math.max(110, afterText + 4);
        center(c, m().text("calibration.taps", Map.of("count", s.calibration.size())), countY, GOLD);
        int barY = Math.min(148, countY + Math.max(20, SitarUi.lineHeight(c, m().text("calibration.taps", Map.of("count", 8))) + 6));
        int fill = Math.min(8, s.calibration.size());
        for (int i = 0; i < 8; i++) {
            int x = c.width() / 2 - 77 + i * 20;
            c.fill(x, barY, 14, 8, i < fill ? CYAN : INK);
            SitarUi.frame(c, x, barY, 14, 8, DIM);
        }
        SitarUi.center(c, m().text(s.calibration.size() >= 8 ? "calibration.ready" : "calibration.keep_tapping"),
                0, Math.min(170, barY + 16), c.width(), CYAN);
        footer(s, base, m().text("calibration.status", Map.of("key", kickKey)), m().text("calibration.keys"));
    }

    private static void title(SceneCanvas c, String text, int y) {
        if (SitarUi.nativeType(c) || !SitarUi.compactCovers(text)) {
            center(c, text, y, GOLD);
        } else {
            center(c, text, y + 2, INK);
            center(c, text, y, GOLD);
        }
    }
    private static void center(SceneCanvas c, String text, int y, int color) {
        SitarUi.text(c, text, (c.width() - SitarUi.width(c, text)) / 2, y, color);
    }
}
