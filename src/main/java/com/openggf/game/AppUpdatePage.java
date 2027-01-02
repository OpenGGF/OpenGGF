package com.openggf.game;

import com.openggf.control.InputHandler;
import com.openggf.graphics.PixelFont;
import com.openggf.i18n.UiMessages;
import com.openggf.platform.AppUpdates;

import java.util.List;
import java.util.Map;

import static com.openggf.platform.AppUpdates.*;

/** A release offer and its launch preference. Only an explicit button can start a manual download. */
final class AppUpdatePage {
    enum Result { STAY, BACK, QUIT }
    private enum Action {
        CHECK, DOWNLOAD, CANCEL, QUIT, POLICY, BACK, ASK, AUTO, MANUAL;

        Mode mode() {
            return switch (this) {
                case ASK -> Mode.ASK;
                case AUTO -> Mode.AUTOMATIC;
                case MANUAL -> Mode.MANUAL;
                default -> throw new IllegalStateException("Not an update preference");
            };
        }
    }
    private static final int ROW = 26;
    private static final int BUTTON = ROW - 4;
    private static final List<Action> POLICIES = List.of(Action.ASK, Action.AUTO, Action.MANUAL);
    private final AppUpdates updates;
    private final boolean canQuit;
    private Status status;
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
        return switch (status.step()) {
            case AVAILABLE -> List.of(Action.DOWNLOAD, Action.POLICY, Action.BACK);
            case CHECKING, DOWNLOADING -> List.of(Action.CANCEL, Action.POLICY, Action.BACK);
            case READY -> canQuit ? List.of(Action.QUIT, Action.CANCEL, Action.BACK)
                    : List.of(Action.CANCEL, Action.BACK);
            case BLOCKED -> List.of(Action.BACK);
            default -> List.of(Action.CHECK, Action.POLICY, Action.BACK);
        };
    }

    private static int rowWidth(int width) { return Math.min(352, width - 32); }
    private int top() { return MenuChrome.FOOTER_Y - actions().size() * ROW - 2; }

    private Result back() {
        if (!choosingMode) return Result.BACK;
        choosingMode = false;
        selected = Math.max(0, actions().indexOf(Action.POLICY));
        return Result.STAY;
    }

    Result update(TitleHubNavigation keys, MasterTitlePointer pointer, int width) {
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
                if (pointer.over((width - w) / 2, top() + i * ROW, w, BUTTON)) {
                    selected = i;
                    choose |= pointer.click();
                }
            }
        }
        if (!choose) return Result.STAY;
        switch (rows.get(selected)) {
            case CHECK -> updates.check();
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

    private void drawStatus(PixelFont font, int width, int ticks) {
        int w = rowWidth(width);
        int x = (width - w) / 2;
        int y = MenuChrome.HEADER_H + 8;
        int height = top() - y - 8;
        MenuChrome.panel(font, x, y, w, height);
        boolean progress = !choosingMode && status.step() == Step.DOWNLOADING;
        boolean done = status.step() == Step.CURRENT || status.step() == Step.READY;
        boolean error = switch (status.step()) { case INVALID, FAILED, OFFLINE, BLOCKED -> true; default -> false; };
        var colour = choosingMode ? MenuChrome.CYAN : error ? MenuChrome.AMBER : done ? MenuChrome.GREEN : MenuChrome.CYAN;
        var icon = choosingMode ? MenuChrome.Icon.GEAR : error ? MenuChrome.Icon.WARNING
                : done ? MenuChrome.Icon.CHECK : MenuChrome.Icon.DOWNLOAD;
        String heading = choosingMode || status.version().isEmpty() || error ? status.current()
                : status.current() + "  →  " + status.version();
        int start = (width - MenuChrome.compactWidth(heading) - 14) / 2;
        MenuChrome.icon(font, icon, start, y + 10, colour);
        MenuChrome.compact(font, heading, start + 14, y + 10, colour);
        int pitch = Math.max(MenuChrome.DESCRIPTION_PITCH + 2, MenuChrome.compactLineHeight() + 1);
        var lines = MenuStyle.wrap(message(), w - 18, MenuStyle.COMPACT);
        int room = height - 24 - (progress ? 12 : 4);
        int visible = Math.max(1, room / pitch);
        int first = ticks / 160 % Math.ceilDiv(lines.size(), visible) * visible;
        int count = Math.min(visible, lines.size() - first);
        int lineY = y + 23 + (room - pitch * count) / 2 + MenuChrome.compactMetrics().above();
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
        MenuChrome.background(font, width);
        MenuChrome.header(font, width, UiMessages.text("updates.title"), null);
        drawStatus(font, width, ticks);
        int w = rowWidth(width), x = (width - w) / 2;
        var rows = actions();
        for (int i = 0; i < rows.size(); i++) {
            int y = top() + i * ROW;
            var action = rows.get(i);
            String button = MenuStyle.pageText(label(action), w - (choosingMode ? 36 : 10), MenuStyle.COMPACT, ticks);
            MenuChrome.button(font, x, y, w, BUTTON, button, i == selected, action == Action.DOWNLOAD, ticks);
            if (choosingMode && action.mode() == status.mode())
                MenuChrome.icon(font, MenuChrome.Icon.CHECK, x + 7, y + 7, MenuChrome.GREEN);
        }
        MenuChrome.footer(font, width, null, List.of(
                MenuChrome.hint(MenuChrome.confirmKey(input), UiMessages.text("hub.ui.select_caps")),
                MenuChrome.hint(MenuChrome.backKey(input), UiMessages.text("hub.ui.back_caps"))),
                MenuChrome.controller(input), ticks);
    }
}
