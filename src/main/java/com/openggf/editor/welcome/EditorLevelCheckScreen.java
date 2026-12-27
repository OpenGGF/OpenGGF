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
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;

/**
 * Unified friendly Level Check screen: displays either a celebratory green "Ready to share" card
 * or a clear scrollable list of blockers and heads-up items where "Take me there" jumps the editor
 * camera straight to the spot and flashes it.
 */
public final class EditorLevelCheckScreen implements EditorProjectMenu.CustomPage {
    private final EditorLevelCheck.Report report;
    private final Consumer<EditorLevelCheck.Finding> onJump;
    private int selected;
    private int frame;
    private InputHandler lastInput;
    private int lastWidth = 320;
    private int lastHeight = 224;
    private WelcomeChrome.Spot wayOut = WelcomeChrome.Spot.NONE;

    public EditorLevelCheckScreen(EditorLevelCheck.Report report, Consumer<EditorLevelCheck.Finding> onJump) {
        this.report = Objects.requireNonNull(report, "report");
        this.onJump = Objects.requireNonNull(onJump, "onJump");
    }

    public int selectedIndex() { return selected; }

    @Override
    public boolean update(InputHandler input, int width) {
        return update(input, width, 224);
    }

    @Override
    public boolean update(InputHandler input, int width, int height) {
        lastInput = input;
        lastWidth = Math.max(320, width);
        lastHeight = Math.max(224, height);
        frame++;
        MenuInput.consumeText(input);

        var pointer = MenuInput.pointer(input, lastWidth, lastHeight);
        if (MenuInput.back(input) || wayOut.pressed(pointer) || pointer.inside() && pointer.rightPressed()) {
            MenuFeedback.emit(MenuFeedback.Cue.CANCEL);
            return false;
        }
        List<EditorLevelCheck.Finding> findings = report.findings();
        if (findings.isEmpty()) {
            if (MenuInput.accept(input)) {
                MenuFeedback.emit(MenuFeedback.Cue.CONFIRM);
                return false;
            }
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
        if (pointer.inside() && pointer.wheel() != 0) {
            selected = Math.clamp(selected - pointer.wheel(), 0, count - 1);
        }
        boolean clicked = false;
        if (pointer.inside() && pointer.leftPressed()) {
            int rowH = rowHeight(lastWidth);
            int top = listTop();
            int visible = visibleRows(top, rowH, lastHeight);
            int first = firstVisible(visible, count);
            for (int i = 0; i < visible && first + i < count; i++) {
                int ry = top + i * rowH;
                if (pointer.over(10, ry, lastWidth - 20, rowH - 3)) {
                    selected = first + i;
                    clicked = true;
                    break;
                }
            }
        }
        if (prev != selected) MenuFeedback.emit(MenuFeedback.Cue.NAVIGATE);
        if (MenuInput.accept(input) || clicked) {
            EditorLevelCheck.Finding chosen = findings.get(selected);
            MenuFeedback.emit(MenuFeedback.Cue.CONFIRM);
            if (chosen.hasLocation()) {
                onJump.accept(chosen);
                return false;
            }
        }
        return true;
    }

    @Override
    public void render(PixelFont font, TexturedQuadRenderer renderer, int width) {
        render(font, renderer, width, 224);
    }

    @Override
    public void render(PixelFont font, TexturedQuadRenderer renderer, int width, int height) {
        lastWidth = Math.max(320, width);
        lastHeight = Math.max(224, height);
        WelcomeChrome.pageBackground(font, lastWidth, lastHeight);

        List<EditorLevelCheck.Finding> findings = report.findings();
        String scope = findings.isEmpty() ? null : (selected + 1) + " / " + findings.size();
        WelcomeChrome.header(font, lastWidth, UiMessages.text("editor.welcome.check.title"), scope);

        if (findings.isEmpty()) {
            renderAllClear(font, lastWidth, lastHeight);
        } else {
            renderFindings(font, lastWidth, lastHeight, findings);
        }

        List<MenuChrome.Hint> hints = new ArrayList<>();
        if (!findings.isEmpty()) {
            hints.add(MenuChrome.upDown(lastInput, UiMessages.text("editor.menu.editor_project_menu.move")));
            if (findings.get(selected).hasLocation()) {
                hints.add(MenuChrome.hint(MenuChrome.confirmKey(lastInput), UiMessages.text("editor.welcome.check.jump_action")));
            }
        }
        hints.add(MenuChrome.hint(MenuChrome.backKey(lastInput), UiMessages.text("editor.menu.editor_project_menu.close")));
        wayOut = WelcomeChrome.footer(font, lastWidth, lastHeight, hints, WelcomeChrome.isController(lastInput), frame);
    }

    private void renderAllClear(PixelFont font, int width, int height) {
        int boxW = Math.min(width - 28, width >= 540 ? 380 : 292);
        int boxH = width >= 540 ? 148 : 126;
        int boxX = (width - boxW) / 2;
        int boxY = WelcomeChrome.HEADER_H + Math.max(14, (height - WelcomeChrome.HEADER_H - WelcomeChrome.FOOTER_H - boxH) / 2);

        MenuChrome.fill(font, boxX + 2, boxY + 2, boxW, boxH, MenuChrome.INK, 0.45f);
        MenuChrome.fill(font, boxX, boxY, boxW, boxH, WelcomeChrome.HERO_BG, 0.98f);
        MenuChrome.outline(font, boxX, boxY, boxW, boxH, MenuChrome.GREEN, 0.95f, 2);

        int cx = boxX + boxW / 2;
        MenuChrome.icon(font, MenuChrome.Icon.CHECK, cx - 7, boxY + 18, MenuChrome.GREEN, 1f, 2);
        int above = MenuChrome.compactMetrics().above();
        String headline = MenuChrome.fitLabel(UiMessages.text("editor.welcome.check.ready_title"), boxW - 24);
        MenuChrome.label(font, headline, cx - MenuChrome.labelWidth(headline) / 2, boxY + 46 + above, MenuChrome.GREEN);

        String body = UiMessages.text("editor.welcome.check.ready_body");
        List<String> lines = HostText.shared().wrap(body, Math.max(40, boxW - 30), TextFace.COMPACT, HostTextContext.current());
        int linePitch = Math.max(10, MenuChrome.compactLineHeight() + 2);
        for (int i = 0; i < Math.min(3, lines.size()); i++) {
            String line = lines.get(i);
            MenuChrome.compact(font, line, cx - MenuChrome.compactWidth(line) / 2, boxY + 66 + i * linePitch + above, MenuChrome.TEXT);
        }

        String closeLabel = UiMessages.text("editor.menu.editor_project_menu.close");
        int btnW = Math.min(boxW - 30, Math.max(88, MenuChrome.compactWidth(closeLabel) + 26));
        WelcomeChrome.warmButton(font, cx - btnW / 2, boxY + boxH - 30, btnW, 20, closeLabel, true, true, frame);
    }

    private void renderFindings(PixelFont font, int width, int height, List<EditorLevelCheck.Finding> findings) {
        int above = MenuChrome.compactMetrics().above();
        int blockers = Math.toIntExact(report.blockerCount());
        int warnings = Math.toIntExact(report.warningCount());
        String summary = blockers > 0
                ? UiMessages.text("editor.welcome.check.fix_needed", Map.of("count", blockers))
                : UiMessages.text("editor.welcome.check.ready_with_warnings", Map.of("count", warnings));
        boolean rtl = WelcomeChrome.isRtl();
        int iconX = rtl ? width - 22 : 12;
        MenuChrome.icon(font, blockers > 0 ? MenuChrome.Icon.WARNING : MenuChrome.Icon.CHECK,
                iconX, WelcomeChrome.HEADER_H + 8, blockers > 0 ? MenuChrome.AMBER : MenuChrome.GREEN);
        int sumX = rtl ? 12 : 24;
        int lineH = Math.max(9, MenuChrome.compactLineHeight());
        WelcomeChrome.alignedCompact(font, summary, sumX, width - 36, WelcomeChrome.HEADER_H + 6 + above,
                blockers > 0 ? MenuChrome.AMBER : MenuChrome.GREEN);
        WelcomeChrome.alignedCompact(font, UiMessages.text("editor.welcome.check.jump_hint"),
                12, width - 24, WelcomeChrome.HEADER_H + 6 + lineH + 2 + above, MenuChrome.MUTED);

        int rowH = rowHeight(width);
        int top = listTop();
        int visible = visibleRows(top, rowH, height);
        int first = firstVisible(visible, findings.size());
        int rowW = width - (findings.size() > visible ? 26 : 20);
        String takeLabel = UiMessages.text("editor.welcome.check.take_me_there");
        int takeBtnW = width >= 540 ? Math.max(84, MenuChrome.compactWidth(takeLabel) + 14) : 0;

        for (int i = 0; i < visible && first + i < findings.size(); i++) {
            int idx = first + i;
            EditorLevelCheck.Finding finding = findings.get(idx);
            int y = top + i * rowH;
            boolean focused = idx == selected;
            WelcomeChrome.cardBox(font, 10, y + 1, rowW, rowH - 4, focused, false);

            boolean isBlocker = finding.severity() == EditorLevelCheck.Severity.BLOCKER;
            int badgeX = rtl ? 10 + rowW - 18 : 16;
            MenuChrome.icon(font, isBlocker ? MenuChrome.Icon.WARNING : MenuChrome.Icon.INFO,
                    badgeX, y + 9, isBlocker ? MenuChrome.RED : MenuChrome.AMBER);

            int reservedAction = (finding.hasLocation() && takeBtnW > 0) ? (takeBtnW + 10) : 14;
            int textX = rtl ? 10 + reservedAction : 30;
            int textRoom = Math.max(40, rowW - 26 - reservedAction);
            WelcomeChrome.alignedCompact(font, finding.title(), textX, textRoom, y + 7 + above,
                    focused ? MenuChrome.WHITE : MenuChrome.TEXT);
            WelcomeChrome.wrappedCompact(font, finding.guidance(), textX, textRoom,
                    y + 9 + MenuChrome.compactLineHeight() + above, 2,
                    focused ? MenuChrome.MUTED : MenuChrome.DIM);

            if (finding.hasLocation()) {
                if (takeBtnW > 0) {
                    int bx = rtl ? 16 : 10 + rowW - takeBtnW - 6;
                    int by = y + (rowH - 22) / 2;
                    WelcomeChrome.warmButton(font, bx, by, takeBtnW, 18, takeLabel, focused, focused, frame);
                } else {
                    int tx = rtl ? 16 : 10 + rowW - 10;
                    MenuChrome.triangle(font, tx, y + (rowH - 8) / 2, 3, rtl ? 'L' : 'R',
                            focused ? MenuChrome.GOLD : MenuChrome.DIM, 1f);
                }
            }
        }
        if (findings.size() > visible) {
            MenuChrome.scrollbar(font, width - 9, top, visible * rowH, first, visible, findings.size());
        }
    }

    private int listTop() {
        int lineH = Math.max(9, MenuChrome.compactLineHeight());
        return WelcomeChrome.HEADER_H + Math.max(33, lineH * 2 + 13);
    }

    private int rowHeight(int width) {
        return Math.max(width >= 540 ? 44 : 40, MenuChrome.compactLineHeight() * 3 + 14);
    }

    private int visibleRows(int top, int rowH, int height) {
        return Math.max(1, (height - WelcomeChrome.FOOTER_H - 4 - top) / rowH);
    }

    private int firstVisible(int visible, int total) {
        return Math.clamp(selected - visible / 2, 0, Math.max(0, total - visible));
    }
}
