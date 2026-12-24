package com.openggf.editor.welcome;

import com.openggf.control.InputHandler;
import com.openggf.control.MenuInput;
import com.openggf.editor.project.EditorProjectMenu;
import com.openggf.game.GameId;
import com.openggf.game.MenuChrome;
import com.openggf.game.MenuFeedback;
import com.openggf.graphics.PixelFont;
import com.openggf.graphics.TexturedQuadRenderer;
import com.openggf.graphics.text.HostText;
import com.openggf.graphics.text.HostTextContext;
import com.openggf.graphics.text.TextFace;
import com.openggf.i18n.UiMessages;
import com.openggf.platform.image.PixelImage;
import com.openggf.platform.image.PngCodec;
import com.openggf.platform.memory.MemoryUtil;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;

import static com.openggf.platform.gl.GL.*;
import static org.lwjgl.glfw.GLFW.*;

/**
 * The Project Hub front page: recent projects as thumbnail cards, Continue/New/Open/Deleted bar,
 * crash-recovery restore banner when autosaved work exists, and full keyboard/mouse/gamepad
 * navigation. Lazily caches only the currently visible page's thumbnail textures so 200+ projects
 * stay fast and bounded in GPU memory.
 */
public final class ProjectHubScreen implements EditorProjectMenu.CustomPage {
    public interface Callbacks {
        void onNewProject();
        void onOpenFile();
        void onOpenProject(ProjectHubIndex.ProjectEntry entry);
        void onCardOptions(ProjectHubIndex.ProjectEntry entry);
        void onOpenTrash();
        void onRestoreRecovery(ProjectSafetyService.RecoveryInfo recovery);
        void onDiscardRecovery();
    }

    private enum FocusZone { TOOLBAR, RECOVERY, CARDS }

    private static final int MAX_CACHED_TEXTURES = 18;
    private static final int TOOLBAR_Y = 30;
    private static final int TOOLBAR_H = 18;
    private static final int RECOVERY_Y = 52;
    private static final int RECOVERY_H = 34;
    private static final int FOOTER_TOP = MenuChrome.FOOTER_Y;

    private final List<ProjectHubIndex.ProjectEntry> projects;
    private final ProjectSafetyService.RecoveryInfo recovery;
    private final int trashCount;
    private final Callbacks callbacks;
    private final long nowMillis;

    private FocusZone zone;
    private int toolbarIndex;
    private int recoveryButton; // 0 = Restore, 1 = Discard
    private int selectedCard;
    private int page;
    private int frame;
    private InputHandler lastInput;
    private int lastWidth = 320;

    // Bounded LRU GL texture cache (keyed by thumbnail file path or "placeholder:<game>").
    private final Map<String, Integer> textures = new LinkedHashMap<>(16, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Integer> eldest) {
            if (size() > MAX_CACHED_TEXTURES) {
                deleteTexture(eldest.getValue());
                return true;
            }
            return false;
        }
    };

    private record ButtonSpec(String label, boolean primary, Runnable action) { }
    private record ButtonRect(int x, int y, int w, int h, int index) { }
    private record CardRect(int x, int y, int w, int h, int projectIndex) { }

    public ProjectHubScreen(
            List<ProjectHubIndex.ProjectEntry> projects,
            ProjectSafetyService.RecoveryInfo recovery,
            int trashCount,
            Callbacks callbacks) {
        this(projects, recovery, trashCount, callbacks, System.currentTimeMillis());
    }

    public ProjectHubScreen(
            List<ProjectHubIndex.ProjectEntry> projects,
            ProjectSafetyService.RecoveryInfo recovery,
            int trashCount,
            Callbacks callbacks,
            long nowMillis) {
        this.projects = List.copyOf(Objects.requireNonNull(projects, "projects"));
        this.recovery = recovery;
        this.trashCount = Math.max(0, trashCount);
        this.callbacks = Objects.requireNonNull(callbacks, "callbacks");
        this.nowMillis = nowMillis;
        if (recovery != null) {
            this.zone = FocusZone.RECOVERY;
        } else if (!this.projects.isEmpty()) {
            this.zone = FocusZone.CARDS;
        } else {
            this.zone = FocusZone.TOOLBAR;
        }
    }

    public int selectedCard() { return selectedCard; }
    public int page() { return page; }
    public int pageCount(int width) {
        int perPage = cardsPerPage(width);
        return projects.isEmpty() ? 1 : (projects.size() + perPage - 1) / perPage;
    }

    private List<ButtonSpec> toolbarButtons() {
        List<ButtonSpec> list = new ArrayList<>();
        if (!projects.isEmpty()) {
            list.add(new ButtonSpec(UiMessages.text("editor.welcome.hub.action_continue"), true,
                    () -> callbacks.onOpenProject(projects.getFirst())));
        }
        list.add(new ButtonSpec(UiMessages.text("editor.welcome.hub.action_new"), projects.isEmpty(),
                callbacks::onNewProject));
        list.add(new ButtonSpec(UiMessages.text("editor.welcome.hub.action_open"), false,
                callbacks::onOpenFile));
        if (trashCount > 0) {
            list.add(new ButtonSpec(UiMessages.text("editor.welcome.hub.action_trash"), false,
                    callbacks::onOpenTrash));
        }
        return list;
    }

    private int columns(int width) { return width >= 384 ? 3 : 2; }

    private int rowsPerPage() { return recovery != null ? 1 : 2; }

    private int cardsPerPage(int width) { return columns(width) * rowsPerPage(); }

    @Override
    public boolean update(InputHandler input, int width) {
        lastInput = input;
        lastWidth = Math.max(320, width);
        frame++;
        if (MenuInput.back(input)) {
            MenuFeedback.emit(MenuFeedback.Cue.CANCEL);
            return false;
        }

        List<ButtonSpec> buttons = toolbarButtons();
        if (toolbarIndex >= buttons.size()) toolbarIndex = Math.max(0, buttons.size() - 1);
        int cols = columns(lastWidth);
        int perPage = cardsPerPage(lastWidth);
        int totalPages = pageCount(lastWidth);

        // Page shortcuts (PgUp/PgDn or gamepad details/options).
        boolean pagePrev = input.isKeyPressed(GLFW_KEY_PAGE_UP);
        boolean pageNext = input.isKeyPressed(GLFW_KEY_PAGE_DOWN);
        if (!projects.isEmpty() && totalPages > 1) {
            if (pagePrev && page > 0) {
                page--;
                selectedCard = Math.min(projects.size() - 1, page * perPage);
                zone = FocusZone.CARDS;
                MenuFeedback.emit(MenuFeedback.Cue.NAVIGATE);
            } else if (pageNext && page + 1 < totalPages) {
                page++;
                selectedCard = Math.min(projects.size() - 1, page * perPage);
                zone = FocusZone.CARDS;
                MenuFeedback.emit(MenuFeedback.Cue.NAVIGATE);
            }
        }

        // Card options shortcut: F2 or Details (F1 / Y / Triangle).
        if (zone == FocusZone.CARDS && !projects.isEmpty()
                && (input.isKeyPressed(GLFW_KEY_F2) || MenuInput.details(input))) {
            MenuFeedback.emit(MenuFeedback.Cue.CONFIRM);
            callbacks.onCardOptions(projects.get(selectedCard));
            return true;
        }

        // Pointer interaction.
        var pointer = MenuInput.pointer(input, lastWidth, MenuChrome.SCREEN_H);
        if (pointer.inside() && pointer.wheel() != 0 && !projects.isEmpty() && totalPages > 1) {
            int nextPage = Math.clamp(page - pointer.wheel(), 0, totalPages - 1);
            if (nextPage != page) {
                page = nextPage;
                selectedCard = Math.min(projects.size() - 1, page * perPage);
                MenuFeedback.emit(MenuFeedback.Cue.NAVIGATE);
            }
        }
        if (pointer.inside() && (pointer.leftPressed() || pointer.rightPressed())) {
            for (ButtonRect b : layoutToolbar(lastWidth, buttons)) {
                if (pointer.over(b.x(), b.y(), b.w(), b.h())) {
                    zone = FocusZone.TOOLBAR;
                    toolbarIndex = b.index();
                    if (pointer.leftPressed()) {
                        MenuFeedback.emit(MenuFeedback.Cue.CONFIRM);
                        buttons.get(b.index()).action().run();
                    }
                    return true;
                }
            }
            if (recovery != null && pointer.leftPressed()) {
                for (ButtonRect rb : layoutRecoveryButtons(lastWidth)) {
                    if (pointer.over(rb.x(), rb.y(), rb.w(), rb.h())) {
                        zone = FocusZone.RECOVERY;
                        recoveryButton = rb.index();
                        MenuFeedback.emit(MenuFeedback.Cue.CONFIRM);
                        activateRecovery(recoveryButton);
                        return true;
                    }
                }
            }
            for (CardRect c : layoutCards(lastWidth)) {
                if (pointer.over(c.x(), c.y(), c.w(), c.h())) {
                    zone = FocusZone.CARDS;
                    selectedCard = c.projectIndex();
                    MenuFeedback.emit(MenuFeedback.Cue.CONFIRM);
                    if (pointer.rightPressed()) callbacks.onCardOptions(projects.get(selectedCard));
                    else callbacks.onOpenProject(projects.get(selectedCard));
                    return true;
                }
            }
        }

        // Directional navigation.
        boolean up = MenuInput.up(input);
        boolean down = MenuInput.down(input);
        boolean left = MenuInput.left(input);
        boolean right = MenuInput.right(input);

        if (up || down || left || right) {
            navigate(up, down, left, right, buttons.size(), cols, perPage);
        }

        if (MenuInput.accept(input)) {
            MenuFeedback.emit(MenuFeedback.Cue.CONFIRM);
            switch (zone) {
                case TOOLBAR -> buttons.get(toolbarIndex).action().run();
                case RECOVERY -> activateRecovery(recoveryButton);
                case CARDS -> {
                    if (!projects.isEmpty()) callbacks.onOpenProject(projects.get(selectedCard));
                }
            }
            return true;
        }
        return true;
    }

    private void activateRecovery(int button) {
        if (recovery == null) return;
        if (button == 0) callbacks.onRestoreRecovery(recovery);
        else callbacks.onDiscardRecovery();
    }

    private void navigate(boolean up, boolean down, boolean left, boolean right,
                          int buttonCount, int cols, int perPage) {
        switch (zone) {
            case TOOLBAR -> {
                if (left) toolbarIndex = Math.floorMod(toolbarIndex - 1, buttonCount);
                else if (right) toolbarIndex = (toolbarIndex + 1) % buttonCount;
                else if (down) {
                    if (recovery != null) zone = FocusZone.RECOVERY;
                    else if (!projects.isEmpty()) zone = FocusZone.CARDS;
                }
            }
            case RECOVERY -> {
                if (left || right) recoveryButton = 1 - recoveryButton;
                else if (up) zone = FocusZone.TOOLBAR;
                else if (down && !projects.isEmpty()) zone = FocusZone.CARDS;
            }
            case CARDS -> {
                if (projects.isEmpty()) { zone = FocusZone.TOOLBAR; break; }
                int local = selectedCard - page * perPage;
                if (left) {
                    if (selectedCard > 0) selectedCard--;
                } else if (right) {
                    if (selectedCard + 1 < projects.size()) selectedCard++;
                } else if (up) {
                    if (local < cols) {
                        if (page > 0) selectedCard = Math.max(0, selectedCard - cols);
                        else zone = recovery != null ? FocusZone.RECOVERY : FocusZone.TOOLBAR;
                    } else {
                        selectedCard -= cols;
                    }
                } else if (down) {
                    if (selectedCard + cols < projects.size()) selectedCard += cols;
                    else if (selectedCard < projects.size() - 1) selectedCard = projects.size() - 1;
                }
                page = selectedCard / perPage;
            }
        }
        MenuFeedback.emit(MenuFeedback.Cue.NAVIGATE);
    }

    @Override
    public void render(PixelFont font, TexturedQuadRenderer renderer, int width) {
        lastWidth = Math.max(320, width);
        MenuChrome.background(font, lastWidth);

        int totalPages = pageCount(lastWidth);
        String scope = (!projects.isEmpty() && totalPages > 1)
                ? (page + 1) + " / " + totalPages
                : (!projects.isEmpty() ? Integer.toString(projects.size()) : null);
        int titleRoom = lastWidth - 18 - (scope == null ? 0 : MenuChrome.tagWidth(scope) + 10);
        MenuChrome.header(font, lastWidth,
                MenuChrome.fitLabel(UiMessages.text("editor.welcome.hub.title").toUpperCase(Locale.ROOT), titleRoom),
                scope);

        // Toolbar row.
        List<ButtonSpec> buttons = toolbarButtons();
        List<ButtonRect> buttonRects = layoutToolbar(lastWidth, buttons);
        for (ButtonRect rect : buttonRects) {
            ButtonSpec spec = buttons.get(rect.index());
            boolean focused = zone == FocusZone.TOOLBAR && toolbarIndex == rect.index();
            MenuChrome.button(font, rect.x(), rect.y(), rect.w(), rect.h(), spec.label(), focused, spec.primary(), frame);
        }

        // Recovery banner if present.
        if (recovery != null) {
            renderRecoveryBanner(font, renderer, lastWidth);
        }

        // Empty state or project cards grid.
        if (projects.isEmpty()) {
            renderEmptyState(font, lastWidth);
        } else {
            renderCards(font, renderer, lastWidth);
        }

        // Footer hints.
        List<MenuChrome.Hint> hints = new ArrayList<>();
        hints.add(MenuChrome.hint(MenuChrome.confirmKey(lastInput),
                UiMessages.text("menu.path.open_caps")));
        if (zone == FocusZone.CARDS && !projects.isEmpty()) {
            hints.add(MenuChrome.hint(MenuChrome.controller(lastInput) ? MenuChrome.detailsKey(lastInput) : "F2",
                    UiMessages.text("editor.welcome.hub.hint_actions")));
        }
        if (totalPages > 1) {
            hints.add(MenuChrome.hint("PgUp/PgDn", UiMessages.text("editor.welcome.hub.hint_page")));
        }
        hints.add(MenuChrome.hint(MenuChrome.backKey(lastInput),
                UiMessages.text("editor.menu.editor_project_menu.close")));
        MenuChrome.footer(font, lastWidth, null, hints, MenuChrome.controller(lastInput), frame);
    }

    private void renderRecoveryBanner(PixelFont font, TexturedQuadRenderer renderer, int width) {
        int x = 10, y = RECOVERY_Y, w = width - 20, h = RECOVERY_H;
        MenuChrome.fill(font, x, y, w, h, MenuChrome.NAVY, 0.96f);
        MenuChrome.outline(font, x, y, w, h, MenuChrome.AMBER, 1f, 1);

        int textX = x + 6;
        boolean narrow = width < 380;
        if (renderer != null) {
            int thumbW = narrow ? 38 : 48;
            int thumbH = narrow ? 24 : 26;
            int thumbX = x + 4, thumbY = y + (h - thumbH) / 2;
            drawThumbnail(font, renderer, recovery.thumbnailFile(), recovery.gameId(), thumbX, thumbY, thumbW, thumbH);
            textX = thumbX + thumbW + 6;
        }

        List<ButtonRect> rButtons = layoutRecoveryButtons(width);
        int buttonsLeft = rButtons.getFirst().x() - 6;
        int textRoom = Math.max(30, buttonsLeft - textX);
        int above = MenuChrome.compactMetrics().above();
        int badgeW = MenuChrome.tag(font, textX, y + 4, UiMessages.text("editor.welcome.hub.badge_recovery"), MenuChrome.AMBER);
        int titleX = textX + badgeW + 5;
        int titleRoom = Math.max(10, buttonsLeft - titleX);
        String when = ProjectHubIndex.formatRelativeTime(recovery.savedAtMillis(), nowMillis);
        if (narrow) {
            // Narrow 320px screens: pair the RECOVERY tag with the timestamp on line 1 and the project name on line 2.
            MenuChrome.compact(font, MenuChrome.fitCompact(when, titleRoom), titleX, y + 5 + above, MenuChrome.MUTED);
            MenuChrome.compact(font, MenuChrome.fitCompact(recovery.projectName(), textRoom), textX, y + 19 + above, MenuChrome.WHITE);
        } else {
            MenuChrome.compact(font, MenuChrome.fitCompact(UiMessages.text("editor.welcome.hub.recovery_title"), titleRoom),
                    titleX, y + 5 + above, MenuChrome.WHITE);
            String meta = UiMessages.text("editor.welcome.hub.recovery_meta",
                    Map.of("name", recovery.projectName(), "when", when));
            MenuChrome.compact(font, MenuChrome.fitCompact(meta, textRoom), textX, y + 19 + above, MenuChrome.MUTED);
        }

        String[] labels = {
                UiMessages.text("editor.welcome.hub.recovery_restore"),
                UiMessages.text("editor.welcome.hub.recovery_discard")
        };
        for (ButtonRect rb : rButtons) {
            boolean focused = zone == FocusZone.RECOVERY && recoveryButton == rb.index();
            MenuChrome.button(font, rb.x(), rb.y(), rb.w(), rb.h(), labels[rb.index()], focused, rb.index() == 0, frame);
        }
    }

    private void renderEmptyState(PixelFont font, int width) {
        int top = recovery != null ? RECOVERY_Y + RECOVERY_H + 14 : 68;
        int boxW = Math.min(width - 28, 300);
        int boxX = (width - boxW) / 2;
        int boxH = Math.min(FOOTER_TOP - top - 14, 92);
        MenuChrome.panel(font, boxX, top, boxW, boxH);

        int cx = boxX + boxW / 2;
        MenuChrome.icon(font, MenuChrome.Icon.INFO, cx - 7, top + 12, MenuChrome.CYAN, 1f, 2);
        String headline = UiMessages.text("editor.welcome.hub.empty_title");
        int above = MenuChrome.compactMetrics().above();
        String fittedHead = MenuChrome.fitLabel(headline, boxW - 20);
        MenuChrome.label(font, fittedHead, cx - MenuChrome.labelWidth(fittedHead) / 2, top + 34 + above, MenuChrome.WHITE);

        String body = UiMessages.text("editor.welcome.hub.empty_body");
        List<String> lines = HostText.shared().wrap(body, Math.max(40, boxW - 24), TextFace.COMPACT, HostTextContext.current());
        int linePitch = Math.max(10, MenuChrome.compactLineHeight() + 2);
        int lineY = top + 52 + above;
        for (int i = 0; i < Math.min(3, lines.size()); i++) {
            String line = lines.get(i);
            MenuChrome.compact(font, line, cx - MenuChrome.compactWidth(line) / 2, lineY + i * linePitch, MenuChrome.MUTED);
        }
    }

    private void renderCards(PixelFont font, TexturedQuadRenderer renderer, int width) {
        int above = MenuChrome.compactMetrics().above();
        int lineH = Math.max(9, MenuChrome.compactLineHeight());
        for (CardRect card : layoutCards(width)) {
            ProjectHubIndex.ProjectEntry entry = projects.get(card.projectIndex());
            boolean focused = zone == FocusZone.CARDS && selectedCard == card.projectIndex();
            if (focused) {
                MenuChrome.focus(font, card.x(), card.y(), card.w(), card.h(), frame);
            } else {
                MenuChrome.panel(font, card.x(), card.y(), card.w(), card.h());
            }

            int footerRows = lineH * 2 + 5;
            int thumbX = card.x() + 3;
            int thumbY = card.y() + 3;
            int thumbW = Math.max(16, card.w() - 6);
            int thumbH = Math.max(20, card.h() - footerRows - 5);
            drawThumbnail(font, renderer, entry.thumbnailPath(), entry.gameId(), thumbX, thumbY, thumbW, thumbH);
            MenuChrome.gameBadge(font, thumbX + 3, thumbY + 3, entry.gameId().code());

            int textY = thumbY + thumbH + 3 + above;
            String name = MenuChrome.fitCompact(entry.name(), card.w() - 10);
            MenuChrome.compact(font, name, card.x() + 5, textY, focused ? MenuChrome.WHITE : MenuChrome.TEXT);

            String when = ProjectHubIndex.formatRelativeTime(entry.lastEditedMillis(), nowMillis);
            MenuChrome.compact(font, MenuChrome.fitCompact(when, card.w() - 10),
                    card.x() + 5, textY + lineH + 1, focused ? MenuChrome.GOLD : MenuChrome.MUTED);
        }
    }

    private void drawThumbnail(PixelFont font, TexturedQuadRenderer renderer, Path thumbFile, GameId gameId,
                               int x, int y, int w, int h) {
        // Fallback fill when no GL renderer is attached (unit tests with RecordingFont).
        if (renderer == null) {
            MenuChrome.fill(font, x, y, w, h, MenuChrome.INK, 1f);
            MenuChrome.outline(font, x, y, w, h, MenuChrome.EDGE, 0.7f, 1);
            return;
        }
        int tex = textureFor(thumbFile, gameId);
        if (tex != 0) {
            font.endMegaBatch();
            // Ortho2D projection uses glY = 0 at bottom, MenuChrome uses y = 0 at top of 224.
            float glY = MenuChrome.SCREEN_H - y - h;
            renderer.drawTextureRegion(tex, x, glY, w, h, 0f, 1f, 1f, 0f, 1f, 1f, 1f, 1f);
            font.beginMegaBatch();
        } else {
            MenuChrome.fill(font, x, y, w, h, MenuChrome.INK, 1f);
        }
        MenuChrome.outline(font, x, y, w, h, MenuChrome.EDGE, 0.85f, 1);
    }

    private int textureFor(Path thumbFile, GameId gameId) {
        String key = (thumbFile != null && Files.isRegularFile(thumbFile))
                ? "file:" + thumbFile.toAbsolutePath().normalize()
                : "placeholder:" + (gameId == null ? "s2" : gameId.code());
        Integer existing = textures.get(key);
        if (existing != null) return existing;
        PixelImage image = null;
        if (thumbFile != null && Files.isRegularFile(thumbFile)) {
            try { image = PngCodec.decode(thumbFile); }
            catch (IOException ignored) { image = null; }
        }
        if (image == null) image = ProjectThumbnailRenderer.renderPlaceholder(gameId);
        int tex = uploadTexture(image);
        if (tex != 0) textures.put(key, tex);
        return tex;
    }

    private static int uploadTexture(PixelImage image) {
        int w = image.getWidth(), h = image.getHeight();
        ByteBuffer buf = MemoryUtil.memAlloc(w * h * 4);
        try {
            for (int y = 0; y < h; y++) {
                for (int x = 0; x < w; x++) {
                    int argb = image.getRGB(x, y);
                    buf.put((byte) ((argb >> 16) & 0xFF));
                    buf.put((byte) ((argb >> 8) & 0xFF));
                    buf.put((byte) (argb & 0xFF));
                    buf.put((byte) ((argb >>> 24) & 0xFF));
                }
            }
            buf.flip();
            int id = glGenTextures();
            glBindTexture(GL_TEXTURE_2D, id);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_NEAREST);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_NEAREST);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
            glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, w, h, 0, GL_RGBA, GL_UNSIGNED_BYTE, buf);
            glBindTexture(GL_TEXTURE_2D, 0);
            return id;
        } finally {
            MemoryUtil.memFree(buf);
        }
    }

    private static void deleteTexture(int id) {
        if (id != 0) glDeleteTextures(id);
    }

    private List<ButtonRect> layoutToolbar(int width, List<ButtonSpec> buttons) {
        int gap = 6;
        int margin = 10;
        int available = width - margin * 2 - gap * Math.max(0, buttons.size() - 1);
        int[] widths = new int[buttons.size()];
        int total = 0;
        for (int i = 0; i < buttons.size(); i++) {
            widths[i] = Math.max(48, MenuChrome.compactWidth(buttons.get(i).label()) + 14);
            total += widths[i];
        }
        if (total > available && total > 0) {
            for (int i = 0; i < widths.length; i++) {
                widths[i] = Math.max(36, widths[i] * available / total);
            }
        }
        List<ButtonRect> rects = new ArrayList<>(buttons.size());
        int x = margin;
        for (int i = 0; i < buttons.size(); i++) {
            rects.add(new ButtonRect(x, TOOLBAR_Y, widths[i], TOOLBAR_H, i));
            x += widths[i] + gap;
        }
        return rects;
    }

    private List<ButtonRect> layoutRecoveryButtons(int width) {
        String restoreLabel = UiMessages.text("editor.welcome.hub.recovery_restore");
        String discardLabel = UiMessages.text("editor.welcome.hub.recovery_discard");
        int w0 = Math.max(46, MenuChrome.compactWidth(restoreLabel) + 12);
        int w1 = Math.max(46, MenuChrome.compactWidth(discardLabel) + 12);
        int right = width - 14;
        int y = RECOVERY_Y + 8;
        int x1 = right - w1;
        int x0 = x1 - 5 - w0;
        return List.of(new ButtonRect(x0, y, w0, 18, 0), new ButtonRect(x1, y, w1, 18, 1));
    }

    private List<CardRect> layoutCards(int width) {
        if (projects.isEmpty()) return List.of();
        int cols = columns(width);
        int rows = rowsPerPage();
        int perPage = cols * rows;
        int marginX = 10;
        int gapX = 8;
        int gapY = 7;
        int top = recovery != null ? RECOVERY_Y + RECOVERY_H + 8 : TOOLBAR_Y + TOOLBAR_H + 8;
        int bottom = FOOTER_TOP - 6;
        int cardW = (width - marginX * 2 - gapX * (cols - 1)) / cols;
        int cardH = Math.min(74, (bottom - top - gapY * (rows - 1)) / rows);
        int first = page * perPage;
        List<CardRect> rects = new ArrayList<>(perPage);
        for (int i = 0; i < perPage; i++) {
            int idx = first + i;
            if (idx >= projects.size()) break;
            int col = i % cols;
            int row = i / cols;
            int cx = marginX + col * (cardW + gapX);
            int cy = top + row * (cardH + gapY);
            rects.add(new CardRect(cx, cy, cardW, cardH, idx));
        }
        return rects;
    }

    @Override
    public void close() {
        for (int tex : textures.values()) deleteTexture(tex);
        textures.clear();
    }
}
