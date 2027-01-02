package com.openggf.game;

import com.openggf.control.InputHandler;
import com.openggf.control.MenuInput;
import com.openggf.graphics.PixelFont;
import com.openggf.i18n.UiMessages;
import com.openggf.platform.AppUpdates;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static com.openggf.platform.AppUpdates.*;

/** A release offer and its launch preference. Only an explicit button can start a manual download. */
final class AppUpdatePage {
    enum Result { STAY, PAGE_CHANGED, BACK, QUIT }
    private enum Action {
        CHECK, NOTES, DOWNLOAD, CANCEL, QUIT, POLICY, BACK, ASK, AUTO, MANUAL;

        Mode mode() {
            return switch (this) {
                case ASK -> Mode.ASK;
                case AUTO -> Mode.AUTOMATIC;
                case MANUAL -> Mode.MANUAL;
                default -> throw new IllegalStateException("Not an update preference");
            };
        }
    }
    private static final List<Action> POLICIES = List.of(Action.ASK, Action.AUTO, Action.MANUAL);
    private final AppUpdates updates;
    private final boolean canQuit;
    private Status status;
    private MenuDetailsScreen notes;
    private boolean choosingMode;
    private int selected;

    AppUpdatePage(AppUpdates updates, boolean notice, boolean canQuit) {
        this.updates = updates;
        this.canQuit = canQuit;
        status = updates.status();
        updates.takeNotice();
        if (notice || status.step() == Step.READY) selected = actions().size() - 1;
    }

    private List<Action> actions() {
        if (choosingMode) return POLICIES;
        boolean showNotes = !status.highlights().text().isBlank();
        return switch (status.step()) {
            case AVAILABLE -> showNotes ? List.of(Action.NOTES, Action.DOWNLOAD, Action.POLICY, Action.BACK)
                    : List.of(Action.DOWNLOAD, Action.POLICY, Action.BACK);
            case CHECKING, DOWNLOADING -> showNotes ? List.of(Action.NOTES, Action.CANCEL, Action.POLICY, Action.BACK)
                    : List.of(Action.CANCEL, Action.POLICY, Action.BACK);
            case READY -> {
                if (canQuit) yield showNotes ? List.of(Action.NOTES, Action.QUIT, Action.CANCEL, Action.BACK)
                        : List.of(Action.QUIT, Action.CANCEL, Action.BACK);
                yield showNotes ? List.of(Action.NOTES, Action.CANCEL, Action.BACK) : List.of(Action.CANCEL, Action.BACK);
            }
            case BLOCKED -> List.of(Action.BACK);
            default -> List.of(Action.CHECK, Action.POLICY, Action.BACK);
        };
    }

    private static int rowWidth(int width) { return Math.min(352, width - 32); }
    private static int rowHeight(int rows) { return rows == 4 ? Math.max(20, MenuChrome.compactLineHeight() + 3) : 26; }
    private static int buttonHeight(int rows) { return rowHeight(rows) - (rows == 4 ? 2 : 4); }
    private static int top(int rows) { return MenuChrome.FOOTER_Y - rows * rowHeight(rows) - 2; }

    private Result back() {
        if (!choosingMode) return Result.BACK;
        choosingMode = false;
        selected = Math.max(0, actions().indexOf(Action.POLICY));
        return Result.STAY;
    }

    Result update(TitleHubNavigation keys, MasterTitlePointer pointer, int width, InputHandler input) {
        if (notes != null) {
            var mouse = pointer == null ? MenuInput.Pointer.none() : new MenuInput.Pointer(pointer.x(), pointer.y(),
                    true, pointer.click(), pointer.backClick(), pointer.wheel());
            if (!notes.update(input, mouse)) return Result.STAY;
            notes = null;
            return Result.PAGE_CHANGED;
        }
        if (keys.back() || pointer != null && pointer.backClick()) return back();
        var old = status;
        status = updates.status();
        updates.takeNotice();
        var rows = actions();
        if (old.step() != status.step() && !choosingMode) {
            // A check finishing under a click must not turn that click into permission to install.
            selected = rows.size() - 1;
            return Result.STAY;
        }
        int move = keys.up() ? -1 : keys.down() ? 1 : pointer == null ? 0 : -Integer.signum(pointer.wheel());
        selected = Math.floorMod(selected + move, rows.size());
        boolean choose = keys.accept();
        int w = rowWidth(width);
        if (pointer != null && (pointer.moved() || pointer.click())) {
            for (int i = 0; i < rows.size(); i++) {
                if (pointer.over((width - w) / 2, top(rows.size()) + i * rowHeight(rows.size()), w, buttonHeight(rows.size()))) {
                    selected = i;
                    choose |= pointer.click();
                }
            }
        }
        if (!choose) return Result.STAY;
        switch (rows.get(selected)) {
            case CHECK -> updates.check();
            case NOTES -> {
                notes = new MenuDetailsScreen(new MenuDetailsScreen.Content(label(Action.NOTES),
                        status.version(), status.highlights().text(), MenuDetailsScreen.Tone.INFO,
                        List.of(), "", List.of(), ""), width);
                return Result.PAGE_CHANGED;
            }
            case DOWNLOAD -> updates.download();
            case CANCEL -> updates.cancel();
            case QUIT -> { return Result.QUIT; }
            case POLICY -> {
                choosingMode = true;
                for (int i = 0; i < POLICIES.size(); i++) {
                    if (POLICIES.get(i).mode() == status.mode()) selected = i;
                }
            }
            case ASK, AUTO, MANUAL -> {
                updates.setMode(rows.get(selected).mode());
                status = updates.status();
                return back();
            }
            case BACK -> { return back(); }
        }
        return Result.STAY;
    }

    private String message() {
        if (choosingMode) return UiMessages.text("updates.start");
        return switch (status.step()) {
            case IDLE -> UiMessages.text("updates.manualInfo");
            case CHECKING -> UiMessages.text("updates.checking");
            case CURRENT -> UiMessages.text("updates.current");
            case AVAILABLE -> status.newLine() ? UiMessages.text("updates.line") : UiMessages.text("updates.offer");
            case DOWNLOADING -> status.percent() == 100 ? UiMessages.text("updates.verifying")
                    : UiMessages.text("updates.progress", Map.of("percent", status.percent()));
            case READY -> UiMessages.text("updates.ready");
            case OFFLINE -> UiMessages.text("updates.offline");
            case INVALID -> UiMessages.text("updates.invalid");
            case FAILED -> UiMessages.text("updates.failed");
            case BLOCKED -> UiMessages.text("updates.blocked");
        };
    }

    private String label(Action action) {
        return switch (action) {
            case NOTES -> UiMessages.text("updates.whatsNew");
            case CHECK -> UiMessages.text("updates.check");
            case DOWNLOAD -> UiMessages.text("updates.download", Map.of("size", (int) Math.ceilDiv(status.size(), 1_000_000L)));
            case QUIT -> UiMessages.text("updates.quit");
            case CANCEL -> status.step() == Step.CHECKING
                    ? UiMessages.text("menu.mods.catalogue.cancel") : UiMessages.text("updates.cancel");
            case POLICY -> UiMessages.text("updates.start");
            case BACK -> status.step() == Step.AVAILABLE ? UiMessages.text("speed.no") : UiMessages.text("menu.details.back");
            case ASK -> UiMessages.text("updates.ask");
            case AUTO -> UiMessages.text("updates.auto");
            case MANUAL -> UiMessages.text("updates.manual");
        };
    }

    private record ChangeCount(String label, int count) { }

    /** Numbers and stable, translated labels only. The English release text stays in What's new. */
    private int drawCounts(PixelFont font, int x, int y, int width, int ticks) {
        var info = status.highlights();
        var counts = new ArrayList<ChangeCount>(3);
        if (info.bugsFixed() > 0) counts.add(new ChangeCount(UiMessages.text("updates.bugsFixed"), info.bugsFixed()));
        if (info.performanceFixes() > 0) counts.add(new ChangeCount(UiMessages.text("updates.performanceFixes"), info.performanceFixes()));
        if (info.newFeatures() > 0) counts.add(new ChangeCount(UiMessages.text("updates.newFeatures"), info.newFeatures()));
        if (counts.isEmpty()) return 0;
        int pitch = MenuChrome.compactLineHeight() + 1;
        int baseline = y + MenuChrome.compactMetrics().above();
        int cell = width / counts.size();
        for (int i = 0; i < counts.size(); i++) {
            var count = counts.get(i);
            int center = x + cell * i + cell / 2;
            if (i != 0) MenuChrome.fill(font, x + cell * i, y, 1, pitch * 2, MenuChrome.EDGE);
            String number = Integer.toString(count.count());
            MenuChrome.compact(font, number, center - MenuChrome.compactWidth(number) / 2, baseline, MenuChrome.GOLD);
            String label = MenuStyle.pageText(count.label(), cell - 6, MenuStyle.COMPACT, ticks);
            MenuChrome.compact(font, label, center - MenuChrome.compactWidth(label) / 2, baseline + pitch, MenuChrome.WHITE);
        }
        return pitch * 2 + 2;
    }

    private void drawStatus(PixelFont font, int width, int ticks, int rows) {
        int w = rowWidth(width);
        int x = (width - w) / 2;
        int y = MenuChrome.HEADER_H + 5;
        int height = top(rows) - y - 5;
        MenuChrome.panel(font, x, y, w, height);
        boolean progress = !choosingMode && status.step() == Step.DOWNLOADING;
        boolean done = status.step() == Step.CURRENT || status.step() == Step.READY;
        boolean error = switch (status.step()) { case INVALID, FAILED, OFFLINE, BLOCKED -> true; default -> false; };
        var colour = choosingMode ? MenuChrome.CYAN : error ? MenuChrome.AMBER : done ? MenuChrome.GREEN : MenuChrome.CYAN;
        var icon = choosingMode ? MenuChrome.Icon.GEAR : error ? MenuChrome.Icon.WARNING
                : done ? MenuChrome.Icon.CHECK : MenuChrome.Icon.DOWNLOAD;
        // A pair of numbers has no strong direction. Keep the arrow pointing at the new version in RTL menus.
        String heading = choosingMode || status.version().isEmpty() || error ? status.current()
                : "\u200E" + status.current() + "  →  " + status.version();
        int start = (width - MenuChrome.compactWidth(heading) - 14) / 2;
        MenuChrome.icon(font, icon, start, y + 10, colour);
        MenuChrome.compact(font, heading, start + 14, y + 10, colour);
        int pitch = Math.max(MenuChrome.DESCRIPTION_PITCH + 2, MenuChrome.compactLineHeight() + 1);
        var lines = MenuStyle.wrap(message(), w - 18, MenuStyle.COMPACT);
        int bodyY = y + 21;
        if (!choosingMode && (status.step() == Step.AVAILABLE || status.step() == Step.READY) && status.highlights().hasCounts())
            bodyY += drawCounts(font, x + 3, bodyY, w - 6, ticks);
        int room = height - (bodyY - y) - (progress ? 12 : 4);
        int visible = Math.max(1, room / pitch);
        int first = ticks / 160 % Math.ceilDiv(lines.size(), visible) * visible;
        int count = Math.min(visible, lines.size() - first);
        int lineY = bodyY + (room - pitch * count) / 2 + MenuChrome.compactMetrics().above();
        for (String line : lines.subList(first, first + count)) {
            MenuChrome.compact(font, line, (width - MenuChrome.compactWidth(line)) / 2, lineY, MenuChrome.TEXT);
            lineY += pitch;
        }
        if (progress) {
            MenuChrome.fill(font, x + 10, y + height - 9, w - 20, 3, MenuChrome.EDGE);
            MenuChrome.fill(font, x + 10, y + height - 9, (w - 20) * status.percent() / 100, 3, MenuChrome.CYAN);
        }
    }

    void draw(PixelFont font, int width, int ticks, InputHandler input) {
        if (notes != null) {
            notes.render(font, width);
            return;
        }
        MenuChrome.background(font, width);
        MenuChrome.header(font, width, UiMessages.text("updates.title"), null);
        int w = rowWidth(width), x = (width - w) / 2;
        var rows = actions();
        drawStatus(font, width, ticks, rows.size());
        for (int i = 0; i < rows.size(); i++) {
            int y = top(rows.size()) + i * rowHeight(rows.size());
            var action = rows.get(i);
            String button = MenuStyle.pageText(label(action), w - (choosingMode ? 36 : 10), MenuStyle.COMPACT, ticks);
            MenuChrome.button(font, x, y, w, buttonHeight(rows.size()), button, i == selected, action == Action.DOWNLOAD, ticks);
            if (choosingMode && action.mode() == status.mode())
                MenuChrome.icon(font, MenuChrome.Icon.CHECK, x + 7, y + 7, MenuChrome.GREEN);
        }
        MenuChrome.footer(font, width, null, List.of(
                MenuChrome.hint(MenuChrome.confirmKey(input), UiMessages.text("hub.ui.select_caps")),
                MenuChrome.hint(MenuChrome.backKey(input), UiMessages.text("hub.ui.back_caps"))),
                MenuChrome.controller(input), ticks);
    }
}
