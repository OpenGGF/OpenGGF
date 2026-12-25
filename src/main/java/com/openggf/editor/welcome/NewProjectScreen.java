package com.openggf.editor.welcome;

import com.openggf.catalog.StockGameCatalog;
import com.openggf.control.InputHandler;
import com.openggf.control.MenuInput;
import com.openggf.editor.project.EditorProjectMenu;
import com.openggf.game.GameId;
import com.openggf.game.MenuChrome;
import com.openggf.game.MenuFeedback;
import com.openggf.game.MenuTextEditor;
import com.openggf.graphics.PixelFont;
import com.openggf.graphics.TexturedQuadRenderer;
import com.openggf.i18n.UiMessages;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import static com.openggf.platform.Keys.*;

/**
 * Visual 3-choice New Project screen: choose a host game, pick a starting point from illustrated
 * picture cards (with name and one-line description), and keep or customize the prefilled friendly
 * name. Responsive across 1280x720 (3x2 grid), 640x448 (3x2 grid), and 320x224 (1 readable column).
 */
public final class NewProjectScreen implements EditorProjectMenu.CustomPage {
    @FunctionalInterface
    public interface OnCreate {
        void create(GameId game, EditorStarterTemplates.Template template, String name);
    }

    private enum FocusArea { GAMES, NAME, CARDS }

    private static final List<GameId> SUPPORTED_GAMES = StockGameCatalog.stockCodes().stream().map(GameId::fromCode).toList();

    private final OnCreate onCreate;
    private final Runnable onBack;
    private final WelcomeChrome.TextureCache textures = new WelcomeChrome.TextureCache(12);

    private int gameIndex = 1; // Default to Sonic 2
    private int selectedTemplate;
    private int scrollOffset;
    private String projectName;
    private String lastAutoName;
    private FocusArea focus = FocusArea.CARDS;
    private MenuTextEditor nameEditor;
    private String errorMessage;
    private int frame;
    private InputHandler lastInput;
    private int lastWidth = 320;
    private int lastHeight = 224;
    private WelcomeChrome.Spot wayOut = WelcomeChrome.Spot.NONE;

    private record Rect(int x, int y, int w, int h, int index) { }

    public NewProjectScreen(GameId initialGame, OnCreate onCreate, Runnable onBack) {
        this.onCreate = Objects.requireNonNull(onCreate, "onCreate");
        this.onBack = onBack;
        int idx = SUPPORTED_GAMES.indexOf(initialGame);
        if (idx >= 0) this.gameIndex = idx;
        List<EditorStarterTemplates.Template> list = templates();
        this.lastAutoName = list.isEmpty() ? "" : list.getFirst().defaultName();
        this.projectName = this.lastAutoName;
    }

    public GameId selectedGame() { return SUPPORTED_GAMES.get(gameIndex); }
    public EditorStarterTemplates.Template selectedTemplate() {
        List<EditorStarterTemplates.Template> list = templates();
        return list.get(Math.clamp(selectedTemplate, 0, list.size() - 1));
    }
    public String projectName() { return projectName; }

    public void setError(String friendlyMessage) { this.errorMessage = friendlyMessage; }

    private List<EditorStarterTemplates.Template> templates() {
        return EditorStarterTemplates.availableFor(selectedGame());
    }

    private boolean isWide(int width) { return width >= 540; }

    /** The name is typed on the shared text page, which is laid out for the game's own grid. */
    @Override
    public boolean nativeGrid() { return nameEditor != null; }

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

        if (nameEditor != null) {
            nameEditor.update(input);
            switch (nameEditor.consumeResult()) {
                case ACCEPTED -> {
                    String next = nameEditor.value() == null ? "" : nameEditor.value().strip();
                    if (!next.isBlank()) projectName = next;
                    nameEditor = null;
                    errorMessage = null;
                }
                case CANCELLED -> nameEditor = null;
                case NONE -> { }
            }
            return true;
        }
        MenuInput.consumeText(input);

        var pointer = MenuInput.pointer(input, lastWidth, lastHeight);
        if (MenuInput.back(input) || wayOut.pressed(pointer) || pointer.inside() && pointer.rightPressed()) {
            MenuFeedback.emit(MenuFeedback.Cue.CANCEL);
            if (onBack != null) onBack.run();
            return false;
        }

        // Quick game switch with Tab / Q / E or F2 to edit name.
        if (input.isKeyPressed(GLFW_KEY_F2)) {
            openNameEditor();
            return true;
        }
        if (input.isKeyPressed(GLFW_KEY_Q)) {
            switchGame(Math.floorMod(gameIndex - 1, SUPPORTED_GAMES.size()));
            return true;
        }
        if (input.isKeyPressed(GLFW_KEY_E) || input.isKeyPressed(GLFW_KEY_TAB)) {
            switchGame((gameIndex + 1) % SUPPORTED_GAMES.size());
            return true;
        }

        List<EditorStarterTemplates.Template> list = templates();
        int cols = isWide(lastWidth) ? 3 : 1;

        // Pointer interaction.
        if (handlePointer(pointer)) {
            return true;
        }

        boolean up = MenuInput.up(input);
        boolean down = MenuInput.down(input);
        boolean left = MenuInput.left(input);
        boolean right = MenuInput.right(input);

        if (up || down || left || right) {
            switch (focus) {
                case GAMES -> {
                    if (left) switchGame(Math.floorMod(gameIndex - 1, SUPPORTED_GAMES.size()));
                    else if (right) switchGame((gameIndex + 1) % SUPPORTED_GAMES.size());
                    else if (down) { focus = FocusArea.NAME; MenuFeedback.emit(MenuFeedback.Cue.NAVIGATE); }
                }
                case NAME -> {
                    if (up) { focus = FocusArea.GAMES; MenuFeedback.emit(MenuFeedback.Cue.NAVIGATE); }
                    else if (down) { focus = FocusArea.CARDS; MenuFeedback.emit(MenuFeedback.Cue.NAVIGATE); }
                }
                case CARDS -> {
                    if (left && selectedTemplate > 0) selectTemplate(selectedTemplate - 1);
                    else if (right && selectedTemplate + 1 < list.size()) selectTemplate(selectedTemplate + 1);
                    else if (up) {
                        if (selectedTemplate >= cols) selectTemplate(selectedTemplate - cols);
                        else { focus = FocusArea.NAME; MenuFeedback.emit(MenuFeedback.Cue.NAVIGATE); }
                    } else if (down && selectedTemplate + cols < list.size()) {
                        selectTemplate(selectedTemplate + cols);
                    }
                }
            }
        }

        if (MenuInput.accept(input)) {
            if (focus == FocusArea.NAME) {
                openNameEditor();
            } else {
                submit();
            }
            return true;
        }
        return true;
    }

    /** Package-visible pointer handler shared by live updates and deterministic headless pointer tests. */
    boolean handlePointer(MenuInput.Pointer pointer) {
        List<EditorStarterTemplates.Template> list = templates();
        if (pointer.inside() && pointer.wheel() != 0 && !isWide(lastWidth)) {
            int visible = narrowVisibleRows(lastHeight);
            int nextScroll = Math.clamp(scrollOffset - pointer.wheel(), 0, Math.max(0, list.size() - visible));
            if (nextScroll != scrollOffset) {
                scrollOffset = nextScroll;
                if (!list.isEmpty()) {
                    selectTemplate(Math.clamp(selectedTemplate, scrollOffset, Math.min(list.size() - 1, scrollOffset + visible - 1)));
                }
            }
        }
        if (pointer.inside() && pointer.leftPressed()) {
            for (Rect g : layoutGameTabs(lastWidth)) {
                if (pointer.over(g.x(), g.y(), g.w(), g.h())) {
                    focus = FocusArea.GAMES;
                    switchGame(g.index());
                    return true;
                }
            }
            Rect nameBar = layoutNameField(lastWidth);
            if (pointer.over(nameBar.x(), nameBar.y(), nameBar.w(), nameBar.h())) {
                focus = FocusArea.NAME;
                openNameEditor();
                return true;
            }
            Rect createBtn = layoutCreateButton(lastWidth);
            if (pointer.over(createBtn.x(), createBtn.y(), createBtn.w(), createBtn.h())) {
                submit();
                return true;
            }
            for (Rect card : layoutCards(lastWidth, lastHeight, list.size())) {
                if (pointer.over(card.x(), card.y(), card.w(), card.h())) {
                    focus = FocusArea.CARDS;
                    selectTemplate(card.index());
                    return true;
                }
            }
        }
        return false;
    }

    private void switchGame(int nextIndex) {
        if (nextIndex == gameIndex) return;
        gameIndex = nextIndex;
        errorMessage = null;
        List<EditorStarterTemplates.Template> list = templates();
        selectedTemplate = Math.clamp(selectedTemplate, 0, Math.max(0, list.size() - 1));
        scrollOffset = 0;
        syncAutoName(list.get(selectedTemplate));
        MenuFeedback.emit(MenuFeedback.Cue.NAVIGATE);
    }

    private void selectTemplate(int index) {
        List<EditorStarterTemplates.Template> list = templates();
        selectedTemplate = Math.clamp(index, 0, Math.max(0, list.size() - 1));
        if (!isWide(lastWidth)) {
            int visible = narrowVisibleRows(lastHeight);
            if (selectedTemplate < scrollOffset) scrollOffset = selectedTemplate;
            if (selectedTemplate >= scrollOffset + visible) scrollOffset = selectedTemplate - visible + 1;
        }
        syncAutoName(list.get(selectedTemplate));
        MenuFeedback.emit(MenuFeedback.Cue.NAVIGATE);
    }

    private void syncAutoName(EditorStarterTemplates.Template tpl) {
        if (projectName == null || projectName.isBlank() || projectName.equals(lastAutoName)) {
            lastAutoName = tpl.defaultName();
            projectName = lastAutoName;
        }
    }

    private void openNameEditor() {
        nameEditor = new MenuTextEditor(
                UiMessages.text("editor.welcome.new.field_name"),
                projectName == null ? "" : projectName,
                64, null, MenuTextEditor.Mode.TEXT);
        MenuFeedback.emit(MenuFeedback.Cue.CONFIRM);
    }

    private void submit() {
        MenuFeedback.emit(MenuFeedback.Cue.CONFIRM);
        String name = (projectName == null || projectName.isBlank()) ? selectedTemplate().defaultName() : projectName.strip();
        onCreate.create(selectedGame(), selectedTemplate(), name);
    }

    @Override
    public void render(PixelFont font, TexturedQuadRenderer renderer, int width) {
        render(font, renderer, width, 224);
    }

    @Override
    public void render(PixelFont font, TexturedQuadRenderer renderer, int width, int height) {
        lastWidth = Math.max(320, width);
        lastHeight = Math.max(224, height);
        if (nameEditor != null) {
            nameEditor.render(font, lastWidth);
            return;
        }

        WelcomeChrome.pageBackground(font, lastWidth, lastHeight);
        WelcomeChrome.header(font, lastWidth, UiMessages.text("editor.welcome.new.title"),
                WelcomeChrome.gameShortTab(selectedGame()));

        boolean wide = isWide(lastWidth);
        int above = MenuChrome.compactMetrics().above();

        // Row 1: Game selector tabs.
        List<Rect> gameTabs = layoutGameTabs(lastWidth);
        for (Rect tab : gameTabs) {
            GameId g = SUPPORTED_GAMES.get(tab.index());
            boolean active = tab.index() == gameIndex;
            boolean focused = focus == FocusArea.GAMES && active;
            String label = wide ? WelcomeChrome.gameDisplayName(g) : WelcomeChrome.gameShortTab(g);
            WelcomeChrome.warmButton(font, tab.x(), tab.y(), tab.w(), tab.h(), label, focused, active, frame);
        }

        // Row 2: Prefilled Name bar + Create project button.
        Rect nameRect = layoutNameField(lastWidth);
        boolean nameFocused = focus == FocusArea.NAME;
        MenuChrome.fill(font, nameRect.x(), nameRect.y(), nameRect.w(), nameRect.h(),
                nameFocused ? WelcomeChrome.CARD_RAISED : WelcomeChrome.CARD_BG, 1f);
        MenuChrome.outline(font, nameRect.x(), nameRect.y(), nameRect.w(), nameRect.h(),
                nameFocused ? MenuChrome.GOLD : MenuChrome.EDGE, 1f, nameFocused ? 2 : 1);
        String namePrefix = UiMessages.text("editor.welcome.new.field_name") + ": ";
        int prefixW = MenuChrome.compactWidth(namePrefix);
        int textY = nameRect.y() + (nameRect.h() - MenuChrome.compactLineHeight()) / 2 + above;
        if (WelcomeChrome.isRtl()) {
            MenuChrome.compact(font, namePrefix, nameRect.x() + nameRect.w() - 6 - prefixW, textY, MenuChrome.MUTED);
            String val = MenuChrome.fitCompact(projectName, Math.max(24, nameRect.w() - prefixW - 14));
            MenuChrome.compact(font, val, nameRect.x() + nameRect.w() - 6 - prefixW - MenuChrome.compactWidth(val), textY, MenuChrome.WHITE);
        } else {
            MenuChrome.compact(font, namePrefix, nameRect.x() + 6, textY, MenuChrome.MUTED);
            String val = MenuChrome.fitCompact(projectName, Math.max(24, nameRect.w() - prefixW - 14));
            MenuChrome.compact(font, val, nameRect.x() + 6 + prefixW, textY, MenuChrome.WHITE);
        }

        Rect createBtn = layoutCreateButton(lastWidth);
        WelcomeChrome.warmButton(font, createBtn.x(), createBtn.y(), createBtn.w(), createBtn.h(),
                UiMessages.text("editor.welcome.new.submit"), false, true, frame);

        // Row 3: Starting point picture cards!
        List<EditorStarterTemplates.Template> list = templates();
        List<Rect> cards = layoutCards(lastWidth, lastHeight, list.size());
        for (Rect card : cards) {
            EditorStarterTemplates.Template tpl = list.get(card.index());
            boolean focused = focus == FocusArea.CARDS && selectedTemplate == card.index();
            WelcomeChrome.cardBox(font, card.x(), card.y(), card.w(), card.h(), focused, false);
            int texId = renderer != null ? textures.forTemplate(tpl, focused, frame) : 0;
            if (wide) {
                int pad = 5;
                int thumbW = card.w() - pad * 2;
                int lineH = Math.max(9, MenuChrome.compactLineHeight());
                int textReserve = lineH * 3 + 11;
                int thumbH = Math.max(36, Math.min(card.h() - pad - textReserve, thumbW * 9 / 16));
                WelcomeChrome.drawThumbnail(font, renderer, texId, card.x() + pad, card.y() + pad, thumbW, thumbH);
                int ty = card.y() + pad + thumbH + 4 + above;
                WelcomeChrome.alignedCompact(font, tpl.label(), card.x() + pad, thumbW, ty,
                        focused ? MenuChrome.GOLD : MenuChrome.WHITE);
                WelcomeChrome.wrappedCompact(font, tpl.note(), card.x() + pad, thumbW,
                        ty + lineH + 1, 2, focused ? MenuChrome.TEXT : MenuChrome.MUTED);
            } else {
                // Compact 320x224: 1 readable column (picture left, title + description right; mirrored in RTL).
                int pad = 4;
                int thumbH = card.h() - pad * 2;
                int thumbW = Math.min(82, thumbH * 16 / 9);
                int thumbX = WelcomeChrome.isRtl() ? card.x() + card.w() - pad - thumbW : card.x() + pad;
                WelcomeChrome.drawThumbnail(font, renderer, texId, thumbX, card.y() + pad, thumbW, thumbH);
                int textX = WelcomeChrome.isRtl() ? card.x() + pad : thumbX + thumbW + 6;
                int textRoom = Math.max(40, card.w() - thumbW - pad * 2 - 6);
                WelcomeChrome.alignedCompact(font, tpl.label(), textX, textRoom, card.y() + 5 + above,
                        focused ? MenuChrome.GOLD : MenuChrome.WHITE);
                WelcomeChrome.wrappedCompact(font, tpl.note(), textX, textRoom,
                        card.y() + 6 + MenuChrome.compactLineHeight() + 2 + above, 2,
                        focused ? MenuChrome.TEXT : MenuChrome.MUTED);
            }
        }

        if (!wide && list.size() > narrowVisibleRows(lastHeight)) {
            int top = cardsTop(lastWidth);
            int availH = cardsBottom(lastWidth, lastHeight) - top;
            MenuChrome.scrollbar(font, lastWidth - 7, top, availH, scrollOffset, narrowVisibleRows(lastHeight), list.size());
        }

        // Separate quiet Sonic 1 note (never replaces any template's own description!).
        boolean rtl = WelcomeChrome.isRtl();
        String bottomText = selectedGame() == GameId.S1
                ? UiMessages.text("editor.welcome.template.s1_loop_note")
                : (errorMessage != null && !errorMessage.isBlank() ? errorMessage : null);
        if (bottomText != null) {
            int noteH = bottomNoteHeight(lastWidth, bottomText);
            int noteY = lastHeight - WelcomeChrome.FOOTER_H - noteH;
            boolean isS1 = selectedGame() == GameId.S1;
            MenuChrome.icon(font, isS1 ? MenuChrome.Icon.INFO : MenuChrome.Icon.WARNING,
                    rtl ? lastWidth - 10 - MenuChrome.ICON_SIZE : 10, noteY + 1,
                    isS1 ? MenuChrome.CYAN : MenuChrome.RED);
            WelcomeChrome.wrappedCompact(font, bottomText, rtl ? 10 : 22, lastWidth - 32, noteY + 1 + above, 2,
                    isS1 ? MenuChrome.MUTED : MenuChrome.AMBER);
        }

        List<MenuChrome.Hint> hints = new ArrayList<>();
        hints.add(MenuChrome.hint(MenuChrome.confirmKey(lastInput), UiMessages.text("editor.welcome.new.submit")));
        hints.add(MenuChrome.hint("F2", UiMessages.text("editor.welcome.new.hint_rename")));
        hints.add(MenuChrome.hint("Tab", UiMessages.text("editor.welcome.new.hint_game")));
        hints.add(MenuChrome.hint(MenuChrome.backKey(lastInput), UiMessages.text("editor.menu.editor_project_menu.close")));
        wayOut = WelcomeChrome.footer(font, lastWidth, lastHeight, hints, WelcomeChrome.isController(lastInput), frame);
    }

    private List<Rect> layoutGameTabs(int width) {
        int margin = 10;
        int gap = 5;
        int y = WelcomeChrome.HEADER_H + 5;
        int h = isWide(width) ? 20 : 16;
        int n = SUPPORTED_GAMES.size();
        int totalGap = gap * (n - 1);
        int tabW = (width - margin * 2 - totalGap) / n;
        List<Rect> rects = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            int pos = WelcomeChrome.isRtl() ? (n - 1 - i) : i;
            rects.add(new Rect(margin + pos * (tabW + gap), y, tabW, h, i));
        }
        return rects;
    }

    private Rect layoutNameField(int width) {
        int y = WelcomeChrome.HEADER_H + (isWide(width) ? 30 : 24);
        int h = isWide(width) ? 20 : 17;
        int btnW = createButtonWidth(width);
        int x = WelcomeChrome.isRtl() ? 10 + btnW + 6 : 10;
        int w = Math.max(80, width - 20 - btnW - 6);
        return new Rect(x, y, w, h, 0);
    }

    private Rect layoutCreateButton(int width) {
        int y = WelcomeChrome.HEADER_H + (isWide(width) ? 30 : 24);
        int h = isWide(width) ? 20 : 17;
        int btnW = createButtonWidth(width);
        int x = WelcomeChrome.isRtl() ? 10 : width - 10 - btnW;
        return new Rect(x, y, btnW, h, 0);
    }

    private int createButtonWidth(int width) {
        String label = UiMessages.text("editor.welcome.new.submit");
        int measured = MenuChrome.compactWidth(label) + 16;
        return Math.min(isWide(width) ? 160 : 110, Math.max(76, measured));
    }

    private int cardsTop(int width) {
        return WelcomeChrome.HEADER_H + (isWide(width) ? 57 : 45);
    }

    private int bottomNoteHeight(int width, String text) {
        int lines = Math.min(2, Math.max(1, com.openggf.graphics.text.HostText.shared()
                .wrap(text, Math.max(40, width - 32), com.openggf.graphics.text.TextFace.COMPACT,
                        com.openggf.graphics.text.HostTextContext.current()).size()));
        return lines * Math.max(9, MenuChrome.compactLineHeight() + 1) + 4;
    }

    private int cardsBottom(int width, int height) {
        String note = selectedGame() == GameId.S1
                ? UiMessages.text("editor.welcome.template.s1_loop_note")
                : (errorMessage != null && !errorMessage.isBlank() ? errorMessage : null);
        return height - WelcomeChrome.FOOTER_H - (note != null ? bottomNoteHeight(width, note) + 4 : 6);
    }

    private int narrowVisibleRows(int height) {
        int avail = cardsBottom(320, height) - cardsTop(320);
        return Math.max(2, avail / 46);
    }

    private List<Rect> layoutCards(int width, int height, int count) {
        List<Rect> rects = new ArrayList<>();
        int top = cardsTop(width);
        int bottom = cardsBottom(width, height);
        int availH = Math.max(40, bottom - top);
        if (isWide(width)) {
            int cols = 3;
            int rows = Math.max(1, (count + cols - 1) / cols);
            int marginX = 10;
            int gapX = 8;
            int gapY = 8;
            int cardW = (width - marginX * 2 - gapX * (cols - 1)) / cols;
            int cardH = Math.min(160, Math.max(96, (availH - gapY * (rows - 1)) / rows));
            for (int i = 0; i < count; i++) {
                int r = i / cols;
                int c = WelcomeChrome.isRtl() ? (cols - 1 - (i % cols)) : (i % cols);
                rects.add(new Rect(marginX + c * (cardW + gapX), top + r * (cardH + gapY), cardW, cardH, i));
            }
        } else {
            int visible = narrowVisibleRows(height);
            int gapY = 4;
            int cardH = Math.max(38, (availH - gapY * (visible - 1)) / visible);
            int rightPad = count > visible ? 14 : 10;
            int cardW = width - 10 - rightPad;
            for (int i = 0; i < visible && scrollOffset + i < count; i++) {
                rects.add(new Rect(10, top + i * (cardH + gapY), cardW, cardH, scrollOffset + i));
            }
        }
        return rects;
    }

    @Override
    public void close() {
        textures.close();
    }
}
