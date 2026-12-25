package com.openggf.editor.welcome;

import com.openggf.control.InputHandler;
import com.openggf.control.MenuInput;
import com.openggf.editor.project.EditorProjectMenu;
import com.openggf.game.GameId;
import com.openggf.game.MenuChrome;
import com.openggf.game.MenuFeedback;
import com.openggf.graphics.PixelFont;
import com.openggf.graphics.TexturedQuadRenderer;
import com.openggf.i18n.UiMessages;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;

/**
 * Visual Saved Versions browser: shows each earlier save with its real thumbnail, localized
 * relative timestamp ("10 minutes ago"), and human-readable change summary ("12 blocks, 3 objects")
 * instead of raw timestamp file names.
 */
public final class SavedVersionsScreen implements EditorProjectMenu.CustomPage {
    private final String projectName;
    private final GameId gameId;
    private final List<ProjectSafetyService.SavedVersion> versions;
    private final Consumer<ProjectSafetyService.SavedVersion> onOpenVersion;
    private final Runnable onBack;
    private final long nowMillis;
    private final WelcomeChrome.TextureCache textures = new WelcomeChrome.TextureCache(10);

    private int selected;
    private int scroll;
    private int frame;
    private InputHandler lastInput;
    private int lastWidth = 320;
    private int lastHeight = 224;
    private WelcomeChrome.Spot wayOut = WelcomeChrome.Spot.NONE;

    private record Rect(int x, int y, int w, int h, int index) { }

    public SavedVersionsScreen(
            String projectName,
            GameId gameId,
            List<ProjectSafetyService.SavedVersion> versions,
            Consumer<ProjectSafetyService.SavedVersion> onOpenVersion,
            Runnable onBack) {
        this(projectName, gameId, versions, onOpenVersion, onBack, System.currentTimeMillis());
    }

    public SavedVersionsScreen(
            String projectName,
            GameId gameId,
            List<ProjectSafetyService.SavedVersion> versions,
            Consumer<ProjectSafetyService.SavedVersion> onOpenVersion,
            Runnable onBack,
            long nowMillis) {
        this.projectName = Objects.requireNonNull(projectName, "projectName");
        this.gameId = gameId;
        this.versions = List.copyOf(Objects.requireNonNull(versions, "versions"));
        this.onOpenVersion = Objects.requireNonNull(onOpenVersion, "onOpenVersion");
        this.onBack = onBack;
        this.nowMillis = nowMillis;
    }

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
            if (onBack != null) onBack.run();
            return false;
        }
        if (versions.isEmpty()) return true;

        int prev = selected;
        int visible = visibleCount(lastWidth, lastHeight);
        if (MenuInput.up(input)) selected = Math.floorMod(selected - 1, versions.size());
        if (MenuInput.down(input)) selected = (selected + 1) % versions.size();
        if (selected < scroll) scroll = selected;
        if (selected >= scroll + visible) scroll = selected - visible + 1;

        if (pointer.inside() && pointer.wheel() != 0) {
            selected = Math.clamp(selected - pointer.wheel(), 0, versions.size() - 1);
            if (selected < scroll) scroll = selected;
            if (selected >= scroll + visible) scroll = selected - visible + 1;
        }
        boolean clicked = false;
        if (pointer.inside() && pointer.leftPressed()) {
            for (Rect r : layoutRows(lastWidth, lastHeight)) {
                if (pointer.over(r.x(), r.y(), r.w(), r.h())) {
                    selected = r.index();
                    clicked = true;
                    break;
                }
            }
        }
        if (prev != selected) MenuFeedback.emit(MenuFeedback.Cue.NAVIGATE);
        if (MenuInput.accept(input) || clicked) {
            MenuFeedback.emit(MenuFeedback.Cue.CONFIRM);
            onOpenVersion.accept(versions.get(selected));
            return false;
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
        String scope = versions.isEmpty() ? null : (selected + 1) + " / " + versions.size();
        WelcomeChrome.header(font, lastWidth, UiMessages.text("editor.welcome.hub.versions_title"), scope);

        int above = MenuChrome.compactMetrics().above();
        int lineH = Math.max(9, MenuChrome.compactLineHeight());
        WelcomeChrome.alignedCompact(font, projectName, 12, lastWidth - 24,
                WelcomeChrome.HEADER_H + 5 + above, MenuChrome.WHITE);
        WelcomeChrome.wrappedCompact(font, UiMessages.text("editor.welcome.hub.versions_subtitle"),
                12, lastWidth - 24, WelcomeChrome.HEADER_H + 5 + lineH + 2 + above, 2, MenuChrome.MUTED);

        int visible = visibleCount(lastWidth, lastHeight);
        String restoreLabel = UiMessages.text("editor.welcome.hub.recovery_restore");
        int btnW = lastWidth >= 540 ? Math.max(66, MenuChrome.compactWidth(restoreLabel) + 14) : 0;
        boolean rtl = WelcomeChrome.isRtl();
        for (Rect r : layoutRows(lastWidth, lastHeight)) {
            ProjectSafetyService.SavedVersion v = versions.get(r.index());
            boolean focused = r.index() == selected;
            WelcomeChrome.cardBox(font, r.x(), r.y(), r.w(), r.h(), focused, false);

            int pad = 5;
            int thumbH = Math.min(r.h() - pad * 2, lastWidth >= 540 ? 44 : 38);
            int thumbW = Math.min(lastWidth >= 540 ? 96 : 68, thumbH * 16 / 9);
            int thumbY = r.y() + (r.h() - thumbH) / 2;
            int thumbX = rtl ? r.x() + r.w() - pad - thumbW : r.x() + pad;
            int texId = renderer != null ? textures.forFile(v.thumbnailFile(), gameId) : 0;
            WelcomeChrome.drawThumbnail(font, renderer, texId, thumbX, thumbY, thumbW, thumbH);

            int reservedBtn = btnW > 0 ? (btnW + 10) : 0;
            int textX = rtl ? r.x() + pad + reservedBtn + 4 : thumbX + thumbW + 8;
            int textRoom = Math.max(40, r.w() - thumbW - pad * 2 - 12 - reservedBtn);
            String when = ProjectHubIndex.formatRelativeTime(v.savedAtMillis(), nowMillis);
            String summary = ProjectHubIndex.formatVersionChanges(v);
            int topPad = lineH > 10 ? 4 : 7;
            WelcomeChrome.alignedCompact(font, when, textX, textRoom, r.y() + topPad + above,
                    focused ? MenuChrome.GOLD : MenuChrome.WHITE);
            WelcomeChrome.wrappedCompact(font, summary, textX, textRoom,
                    r.y() + topPad + lineH + 2 + above, 2,
                    focused ? MenuChrome.TEXT : MenuChrome.MUTED);

            if (btnW > 0) {
                int bx = rtl ? r.x() + pad + 2 : r.x() + r.w() - pad - btnW - 2;
                int by = r.y() + (r.h() - 18) / 2;
                WelcomeChrome.warmButton(font, bx, by, btnW, 18, restoreLabel, focused, focused, frame);
            }
        }

        if (versions.size() > visible) {
            int top = listTop(lastWidth);
            int availH = lastHeight - WelcomeChrome.FOOTER_H - 6 - top;
            MenuChrome.scrollbar(font, lastWidth - 8, top, availH, scroll, visible, versions.size());
        }

        List<MenuChrome.Hint> hints = new ArrayList<>();
        hints.add(MenuChrome.upDown(lastInput, UiMessages.text("editor.menu.editor_project_menu.move")));
        hints.add(MenuChrome.hint(MenuChrome.confirmKey(lastInput), UiMessages.text("editor.welcome.hub.recovery_restore")));
        hints.add(MenuChrome.hint(MenuChrome.backKey(lastInput), UiMessages.text("editor.menu.editor_project_menu.close")));
        wayOut = WelcomeChrome.footer(font, lastWidth, lastHeight, hints, WelcomeChrome.isController(lastInput), frame);
    }

    private int listTop(int width) {
        int lineH = Math.max(9, MenuChrome.compactLineHeight());
        String sub = UiMessages.text("editor.welcome.hub.versions_subtitle");
        int subLines = Math.min(2, Math.max(1, com.openggf.graphics.text.HostText.shared()
                .wrap(sub, Math.max(40, width - 24), com.openggf.graphics.text.TextFace.COMPACT,
                        com.openggf.graphics.text.HostTextContext.current()).size()));
        return WelcomeChrome.HEADER_H + 5 + lineH + 2 + subLines * (lineH + 2) + 5;
    }

    private int rowHeight(int width) {
        int lineH = Math.max(9, MenuChrome.compactLineHeight());
        return Math.max(width >= 540 ? 54 : 46, lineH * 3 + 12);
    }

    private int visibleCount(int width, int height) {
        int avail = Math.max(46, height - WelcomeChrome.FOOTER_H - 6 - listTop(width));
        return Math.max(1, avail / (rowHeight(width) + 5));
    }

    private List<Rect> layoutRows(int width, int height) {
        int top = listTop(width);
        int rh = rowHeight(width);
        int gap = 5;
        int visible = visibleCount(width, height);
        int rightPad = versions.size() > visible ? 14 : 10;
        int rowW = width - 10 - rightPad;
        List<Rect> rects = new ArrayList<>();
        for (int i = 0; i < visible && scroll + i < versions.size(); i++) {
            rects.add(new Rect(10, top + i * (rh + gap), rowW, rh, scroll + i));
        }
        return rects;
    }

    @Override
    public void close() {
        textures.close();
    }
}
