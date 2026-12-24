package com.openggf.editor.welcome;

import com.openggf.control.InputHandler;
import com.openggf.control.MenuInput;
import com.openggf.editor.project.EditorLevelCheck;
import com.openggf.editor.project.EditorProjectMenu;
import com.openggf.game.MenuChrome;
import com.openggf.game.MenuFeedback;
import com.openggf.graphics.PixelFont;
import com.openggf.graphics.TexturedQuadRenderer;
import com.openggf.graphics.text.HostText;
import com.openggf.graphics.text.HostTextContext;
import com.openggf.graphics.text.TextFace;
import com.openggf.i18n.UiMessages;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;

/**
 * Friendly Level Check screen: either a clear green "Ready to share" confirmation or a concise
 * scrollable list of things to fix, where picking any item jumps the editor camera and cursor
 * directly to that spot.
 */
public final class EditorLevelCheckScreen implements EditorProjectMenu.CustomPage {
    private final EditorLevelCheck.Report report;
    private final Consumer<EditorLevelCheck.Finding> onJump;
    private int selected;
    private int frame;
    private InputHandler lastInput;
    private int lastWidth = 320;

    public EditorLevelCheckScreen(EditorLevelCheck.Report report, Consumer<EditorLevelCheck.Finding> onJump) {
        this.report = Objects.requireNonNull(report, "report");
        this.onJump = Objects.requireNonNull(onJump, "onJump");
    }

    public int selectedIndex() { return selected; }

    @Override
    public boolean update(InputHandler input, int width) {
        lastInput = input;
        lastWidth = Math.max(320, width);
        frame++;
        if (MenuInput.back(input)) {
            MenuFeedback.emit(MenuFeedback.Cue.CANCEL);
            return false;
        }
        List<EditorLevelCheck.Finding> findings = report.findings();
        if (findings.isEmpty()) {
            if (MenuInput.accept(input)) {
                MenuFeedback.emit(MenuFeedback.Cue.CONFIRM);
                return false;
            }
            var pointer = MenuInput.pointer(input, lastWidth, MenuChrome.SCREEN_H);
            if (pointer.inside() && pointer.leftPressed()) {
                MenuFeedback.emit(MenuFeedback.Cue.CONFIRM);
                return false;
            }
            return true;
        }

        int count = findings.size();
        int prev = selected;
        if (MenuInput.up(input)) selected = Math.floorMod(selected - 1, count);
        if (MenuInput.down(input)) selected = (selected + 1) % count;
        var pointer = MenuInput.pointer(input, lastWidth, MenuChrome.SCREEN_H);
        if (pointer.inside() && pointer.wheel() != 0) {
            selected = Math.clamp(selected - pointer.wheel(), 0, count - 1);
        }
        boolean clicked = false;
        if (pointer.inside() && pointer.leftPressed()) {
            int rowH = rowHeight();
            int top = listTop();
            int visible = visibleRows(top, rowH);
            int first = firstVisible(visible, count);
            for (int i = 0; i < visible && first + i < count; i++) {
                int ry = top + i * rowH;
                if (pointer.over(10, ry, lastWidth - 20, rowH - 2)) {
                    selected = first + i;
                    clicked = true;
                    break;
                }
            }
        }
        if (prev != selected) MenuFeedback.emit(MenuFeedback.Cue.NAVIGATE);
        if (MenuInput.accept(input) || clicked) {
            MenuFeedback.emit(MenuFeedback.Cue.CONFIRM);
            onJump.accept(findings.get(selected));
            return false;
        }
        return true;
    }

    @Override
    public void render(PixelFont font, TexturedQuadRenderer renderer, int width) {
        lastWidth = Math.max(320, width);
        MenuChrome.background(font, lastWidth);

        List<EditorLevelCheck.Finding> findings = report.findings();
        String scope = findings.isEmpty() ? null : (selected + 1) + " / " + findings.size();
        int titleRoom = lastWidth - 18 - (scope == null ? 0 : MenuChrome.tagWidth(scope) + 10);
        MenuChrome.header(font, lastWidth,
                MenuChrome.fitLabel(UiMessages.text("editor.welcome.check.title").toUpperCase(Locale.ROOT), titleRoom),
                scope);

        if (findings.isEmpty()) {
            renderAllClear(font, lastWidth);
        } else {
            renderFindings(font, lastWidth, findings);
        }

        List<MenuChrome.Hint> hints = new ArrayList<>();
        if (!findings.isEmpty()) {
            hints.add(MenuChrome.upDown(lastInput, UiMessages.text("editor.menu.editor_project_menu.move")));
            hints.add(MenuChrome.hint(MenuChrome.confirmKey(lastInput), UiMessages.text("editor.welcome.check.jump_action")));
        }
        hints.add(MenuChrome.hint(MenuChrome.backKey(lastInput), UiMessages.text("editor.menu.editor_project_menu.close")));
        MenuChrome.footer(font, lastWidth, null, hints, MenuChrome.controller(lastInput), frame);
    }

    private void renderAllClear(PixelFont font, int width) {
        int boxW = Math.min(width - 28, 300);
        int boxX = (width - boxW) / 2;
        int boxY = 48;
        int boxH = 124;
        MenuChrome.panel(font, boxX, boxY, boxW, boxH);
        MenuChrome.outline(font, boxX, boxY, boxW, boxH, MenuChrome.GREEN, 0.85f, 1);

        int cx = boxX + boxW / 2;
        MenuChrome.icon(font, MenuChrome.Icon.CHECK, cx - 7, boxY + 14, MenuChrome.GREEN, 1f, 2);
        int above = MenuChrome.compactMetrics().above();
        String headline = MenuChrome.fitLabel(UiMessages.text("editor.welcome.check.ready_title"), boxW - 20);
        MenuChrome.label(font, headline, cx - MenuChrome.labelWidth(headline) / 2, boxY + 38 + above, MenuChrome.GREEN);

        String body = UiMessages.text("editor.welcome.check.ready_body");
        List<String> lines = HostText.shared().wrap(body, Math.max(40, boxW - 24), TextFace.COMPACT, HostTextContext.current());
        int linePitch = Math.max(10, MenuChrome.compactLineHeight() + 2);
        for (int i = 0; i < Math.min(3, lines.size()); i++) {
            String line = lines.get(i);
            MenuChrome.compact(font, line, cx - MenuChrome.compactWidth(line) / 2, boxY + 58 + i * linePitch + above, MenuChrome.TEXT);
        }

        String closeLabel = UiMessages.text("editor.menu.editor_project_menu.close");
        int btnW = Math.min(boxW - 24, Math.max(72, MenuChrome.compactWidth(closeLabel) + 22));
        MenuChrome.button(font, cx - btnW / 2, boxY + boxH - 28, btnW, 20, closeLabel, true, true, frame);
    }

    private void renderFindings(PixelFont font, int width, List<EditorLevelCheck.Finding> findings) {
        int above = MenuChrome.compactMetrics().above();
        int blockers = Math.toIntExact(report.blockerCount());
        String summary = blockers > 0
                ? UiMessages.text("editor.welcome.check.fix_needed", Map.of("count", blockers))
                : UiMessages.text("editor.welcome.check.ready_with_warnings", Map.of("count", Long.toString(report.warningCount())));
        MenuChrome.icon(font, blockers > 0 ? MenuChrome.Icon.WARNING : MenuChrome.Icon.CHECK,
                12, 34, blockers > 0 ? MenuChrome.AMBER : MenuChrome.GREEN);
        MenuChrome.compact(font, MenuChrome.fitCompact(summary, width - 34), 24, 33 + above,
                blockers > 0 ? MenuChrome.AMBER : MenuChrome.GREEN);
        MenuChrome.compact(font, MenuChrome.fitCompact(UiMessages.text("editor.welcome.check.jump_hint"), width - 24),
                12, 45 + above, MenuChrome.MUTED);

        int rowH = rowHeight();
        int top = listTop();
        int visible = visibleRows(top, rowH);
        int first = firstVisible(visible, findings.size());
        int rowW = width - (findings.size() > visible ? 28 : 22);
        int textW = rowW - 28;
        int linePitch = Math.max(10, MenuChrome.compactLineHeight() + 1);

        for (int i = 0; i < visible && first + i < findings.size(); i++) {
            int idx = first + i;
            EditorLevelCheck.Finding finding = findings.get(idx);
            int y = top + i * rowH;
            boolean focused = idx == selected;
            if (focused) {
                MenuChrome.focus(font, 11, y + 1, rowW, rowH - 3, frame);
            } else {
                MenuChrome.panel(font, 11, y + 1, rowW, rowH - 3);
            }
            boolean isBlocker = finding.severity() == EditorLevelCheck.Severity.BLOCKER;
            MenuChrome.icon(font, isBlocker ? MenuChrome.Icon.WARNING : MenuChrome.Icon.INFO,
                    16, y + 7, isBlocker ? MenuChrome.RED : MenuChrome.AMBER);
            MenuChrome.compact(font, MenuChrome.fitCompact(finding.title(), textW - 10),
                    28, y + 5 + above, focused ? MenuChrome.WHITE : MenuChrome.TEXT);
            List<String> wrapped = HostText.shared().wrap(finding.guidance(), Math.max(30, textW - 10),
                    TextFace.COMPACT, HostTextContext.current());
            for (int l = 0; l < Math.min(2, wrapped.size()); l++) {
                MenuChrome.compact(font, wrapped.get(l), 28, y + 5 + linePitch * (l + 1) + above,
                        focused ? MenuChrome.MUTED : MenuChrome.DIM);
            }
            if (finding.hasLocation()) {
                MenuChrome.triangle(font, 11 + rowW - 10, y + (rowH - 6) / 2, 3, 'R',
                        focused ? MenuChrome.GOLD : MenuChrome.DIM, 1f);
            }
        }
        if (findings.size() > visible) {
            MenuChrome.scrollbar(font, width - 10, top, visible * rowH, first, visible, findings.size());
        }
    }

    private int listTop() { return 57; }

    private int rowHeight() { return Math.max(36, MenuChrome.compactLineHeight() * 3 + 12); }

    private int visibleRows(int top, int rowH) {
        return Math.max(1, (MenuChrome.FOOTER_Y - 4 - top) / rowH);
    }

    private int firstVisible(int visible, int total) {
        return Math.clamp(selected - visible / 2, 0, Math.max(0, total - visible));
    }
}
