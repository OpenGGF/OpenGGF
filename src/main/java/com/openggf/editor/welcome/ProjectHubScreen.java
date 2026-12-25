package com.openggf.editor.welcome;

import com.openggf.catalog.StockGameCatalog;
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
import java.util.Map;
import java.util.Objects;

import static com.openggf.platform.Keys.*;

/**
 * The warm, responsive Project Hub front page:
 * <ul>
 *   <li>When empty (0 saved projects): shows playable starting-point picture cards directly on the
 *       hub so a first-time creator is one click away from building.</li>
 *   <li>When projects exist: features a clear "Continue where you left off" hero card alongside
 *       multi-row thumbnail cards at 1280x720 / 640x448 and one clean scrollable column at 320x224.</li>
 *   <li>Lists every unrestored per-project crash recovery with thumbnail, name, relative timestamp,
 *       Restore, and Discard without losing any other project's recovery.</li>
 * </ul>
 */
public final class ProjectHubScreen implements EditorProjectMenu.CustomPage {
    public interface Callbacks {
        void onNewProject();
        void onOpenFile();
        void onOpenProject(ProjectHubIndex.ProjectEntry entry);
        void onCardOptions(ProjectHubIndex.ProjectEntry entry);
        void onOpenTrash();
        void onRestoreRecovery(ProjectSafetyService.RecoveryInfo recovery);
        void onDiscardRecovery(ProjectSafetyService.RecoveryInfo recovery);
        default void onQuickCreateTemplate(GameId game, EditorStarterTemplates.Template template) {
            onNewProject();
        }
    }

    private enum FocusZone { TOOLBAR, RECOVERY, CARDS }

    private static final List<GameId> QUICK_GAMES = StockGameCatalog.stockCodes().stream().map(GameId::fromCode).toList();

    private final List<ProjectHubIndex.ProjectEntry> projects;
    private final List<ProjectSafetyService.RecoveryInfo> recoveries;
    private final int trashCount;
    private final Callbacks callbacks;
    private final long nowMillis;
    private final WelcomeChrome.TextureCache textures = new WelcomeChrome.TextureCache(24);

    private FocusZone zone;
    private int toolbarIndex;
    private int recoveryIndex;
    private int recoveryButton; // 0 = Restore, 1 = Discard
    private int selectedCard;
    private int quickGameIndex = 1; // Default Sonic 2 for empty-hub quick templates
    private int page;
    private int narrowScroll;
    /** A double click on the way here ends on this page. Its second press must not start a new level on the card that happens to be there. */
    static final int DOUBLE_CLICK = 20;
    private int frame;
    private InputHandler lastInput;
    private int lastWidth = 320;
    private int lastHeight = 224;
    private WelcomeChrome.Spot wayOut = WelcomeChrome.Spot.NONE;

    private record ButtonSpec(String label, boolean primary, Runnable action) { }
    private record Rect(int x, int y, int w, int h, int index) { }
    private record RecoveryHit(int recoveryIdx, Rect restore, Rect discard) { }

    public ProjectHubScreen(
            List<ProjectHubIndex.ProjectEntry> projects,
            List<ProjectSafetyService.RecoveryInfo> recoveries,
            int trashCount,
            Callbacks callbacks) {
        this(projects, recoveries, trashCount, callbacks, System.currentTimeMillis());
    }

    public ProjectHubScreen(
            List<ProjectHubIndex.ProjectEntry> projects,
            ProjectSafetyService.RecoveryInfo singleRecovery,
            int trashCount,
            Callbacks callbacks,
            long nowMillis) {
        this(projects, singleRecovery == null ? List.of() : List.of(singleRecovery), trashCount, callbacks, nowMillis);
    }

    public ProjectHubScreen(
            List<ProjectHubIndex.ProjectEntry> projects,
            List<ProjectSafetyService.RecoveryInfo> recoveries,
            int trashCount,
            Callbacks callbacks,
            long nowMillis) {
        this.projects = List.copyOf(Objects.requireNonNull(projects, "projects"));
        this.recoveries = List.copyOf(Objects.requireNonNull(recoveries, "recoveries"));
        this.trashCount = Math.max(0, trashCount);
        this.callbacks = Objects.requireNonNull(callbacks, "callbacks");
        this.nowMillis = nowMillis;
        if (!this.recoveries.isEmpty()) {
            this.zone = FocusZone.RECOVERY;
        } else {
            this.zone = FocusZone.CARDS;
        }
    }

    public int selectedCard() { return selectedCard; }
    public int page() { return page; }

    public int pageCount(int width) {
        return pageCount(width, lastHeight);
    }

    public int pageCount(int width, int height) {
        if (projects.isEmpty()) return 1;
        if (!isWide(width)) {
            int per = narrowVisibleCards(width, height);
            return Math.max(1, (projects.size() + per - 1) / per);
        }
        int page0Cap = widePage0Capacity(height);
        if (projects.size() <= page0Cap) return 1;
        int rest = projects.size() - page0Cap;
        int laterCap = wideLaterCapacity(height);
        return 1 + (rest + laterCap - 1) / laterCap;
    }

    private boolean isWide(int width) { return width >= 540; }

    private GameId quickGame() { return QUICK_GAMES.get(quickGameIndex); }

    private List<EditorStarterTemplates.Template> quickTemplates() {
        return EditorStarterTemplates.availableFor(quickGame());
    }

    private List<ButtonSpec> toolbarButtons() {
        List<ButtonSpec> list = new ArrayList<>();
        if (projects.isEmpty()) {
            // Empty hub puts quick game switch + Open file in toolbar; templates sit right below!
            for (int i = 0; i < QUICK_GAMES.size(); i++) {
                int idx = i;
                GameId g = QUICK_GAMES.get(i);
                list.add(new ButtonSpec(
                        isWide(lastWidth) ? WelcomeChrome.gameDisplayName(g) : WelcomeChrome.gameShortTab(g),
                        idx == quickGameIndex,
                        () -> {
                            quickGameIndex = idx;
                            selectedCard = 0;
                            narrowScroll = 0;
                        }));
            }
            list.add(new ButtonSpec(UiMessages.text("editor.welcome.hub.action_open"), false, callbacks::onOpenFile));
        } else {
            if (!isWide(lastWidth)) {
                list.add(new ButtonSpec(UiMessages.text("editor.welcome.hub.action_continue"), true,
                        () -> callbacks.onOpenProject(projects.getFirst())));
            }
            list.add(new ButtonSpec(UiMessages.text("editor.welcome.hub.action_new"), isWide(lastWidth),
                    callbacks::onNewProject));
            list.add(new ButtonSpec(UiMessages.text("editor.welcome.hub.action_open"), false,
                    callbacks::onOpenFile));
        }
        if (trashCount > 0) {
            String trashLabel = isWide(lastWidth)
                    ? UiMessages.text("editor.welcome.hub.action_trash_count", Map.of("count", trashCount))
                    : UiMessages.text("editor.welcome.hub.action_trash");
            list.add(new ButtonSpec(trashLabel, false, callbacks::onOpenTrash));
        }
        return list;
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
        if (MenuInput.back(input) || wayOut.pressed(pointer)) {
            MenuFeedback.emit(MenuFeedback.Cue.CANCEL);
            return false;
        }

        List<ButtonSpec> buttons = toolbarButtons();
        if (toolbarIndex >= buttons.size()) toolbarIndex = Math.max(0, buttons.size() - 1);
        int totalPages = pageCount(lastWidth, lastHeight);

        // Quick game cycle on empty hub.
        if (projects.isEmpty() && input.isKeyPressed(GLFW_KEY_TAB)) {
            quickGameIndex = (quickGameIndex + 1) % QUICK_GAMES.size();
            selectedCard = 0;
            narrowScroll = 0;
            MenuFeedback.emit(MenuFeedback.Cue.NAVIGATE);
            return true;
        }

        // Page shortcuts for many projects (PgUp/PgDn).
        if (!projects.isEmpty() && totalPages > 1) {
            if (input.isKeyPressed(GLFW_KEY_PAGE_UP) && page > 0) {
                page--;
                selectedCard = firstIndexOnPage(page, lastWidth, lastHeight);
                narrowScroll = selectedCard;
                zone = FocusZone.CARDS;
                MenuFeedback.emit(MenuFeedback.Cue.NAVIGATE);
                return true;
            }
            if (input.isKeyPressed(GLFW_KEY_PAGE_DOWN) && page + 1 < totalPages) {
                page++;
                selectedCard = firstIndexOnPage(page, lastWidth, lastHeight);
                narrowScroll = selectedCard;
                zone = FocusZone.CARDS;
                MenuFeedback.emit(MenuFeedback.Cue.NAVIGATE);
                return true;
            }
        }

        // Card options shortcut (F2 or controller Details) on saved projects.
        if (zone == FocusZone.CARDS && !projects.isEmpty()
                && (input.isKeyPressed(GLFW_KEY_F2) || MenuInput.details(input))) {
            MenuFeedback.emit(MenuFeedback.Cue.CONFIRM);
            callbacks.onCardOptions(projects.get(selectedCard));
            return true;
        }

        // Pointer interaction.
        if (handlePointer(pointer, buttons, totalPages)) {
            return true;
        }

        // Directional navigation.
        boolean up = MenuInput.up(input);
        boolean down = MenuInput.down(input);
        boolean left = MenuInput.left(input);
        boolean right = MenuInput.right(input);
        if (up || down || left || right) {
            navigate(up, down, left, right, buttons.size());
        }

        if (MenuInput.accept(input)) {
            MenuFeedback.emit(MenuFeedback.Cue.CONFIRM);
            switch (zone) {
                case TOOLBAR -> buttons.get(toolbarIndex).action().run();
                case RECOVERY -> {
                    ProjectSafetyService.RecoveryInfo target = recoveries.get(Math.clamp(recoveryIndex, 0, recoveries.size() - 1));
                    if (recoveryButton == 0) callbacks.onRestoreRecovery(target);
                    else callbacks.onDiscardRecovery(target);
                }
                case CARDS -> {
                    if (projects.isEmpty()) {
                        var tpls = quickTemplates();
                        if (!tpls.isEmpty()) {
                            callbacks.onQuickCreateTemplate(quickGame(), tpls.get(Math.clamp(selectedCard, 0, tpls.size() - 1)));
                        }
                    } else {
                        callbacks.onOpenProject(projects.get(Math.clamp(selectedCard, 0, projects.size() - 1)));
                    }
                }
            }
            return true;
        }
        return true;
    }

    /** Package-visible pointer handler shared by live updates and deterministic headless pointer tests. */
    boolean handlePointer(MenuInput.Pointer pointer) {
        return handlePointer(pointer, toolbarButtons(), pageCount(lastWidth, lastHeight));
    }

    private boolean handlePointer(MenuInput.Pointer pointer, List<ButtonSpec> buttons, int totalPages) {
        if (pointer.inside() && pointer.wheel() != 0) {
            if (!projects.isEmpty() && totalPages > 1 && isWide(lastWidth)) {
                int nextPage = Math.clamp(page - pointer.wheel(), 0, totalPages - 1);
                if (nextPage != page) {
                    page = nextPage;
                    selectedCard = firstIndexOnPage(page, lastWidth, lastHeight);
                    MenuFeedback.emit(MenuFeedback.Cue.NAVIGATE);
                }
            } else if (!isWide(lastWidth)) {
                int count = projects.isEmpty() ? quickTemplates().size() : projects.size();
                int visible = narrowVisibleCards(lastWidth, lastHeight);
                int nextScroll = Math.clamp(narrowScroll - pointer.wheel(), 0, Math.max(0, count - visible));
                if (nextScroll != narrowScroll) {
                    narrowScroll = nextScroll;
                    if (count > 0) {
                        selectedCard = Math.clamp(selectedCard, narrowScroll, Math.min(count - 1, narrowScroll + visible - 1));
                    }
                    MenuFeedback.emit(MenuFeedback.Cue.NAVIGATE);
                }
            }
        }
        if (frame > DOUBLE_CLICK && pointer.inside() && (pointer.leftPressed() || pointer.rightPressed())) {
            for (Rect b : layoutToolbar(lastWidth, buttons)) {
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
            if (!recoveries.isEmpty() && pointer.leftPressed()) {
                for (RecoveryHit rh : layoutRecoveryHits(lastWidth)) {
                    if (pointer.over(rh.restore().x(), rh.restore().y(), rh.restore().w(), rh.restore().h())) {
                        zone = FocusZone.RECOVERY;
                        recoveryIndex = rh.recoveryIdx();
                        recoveryButton = 0;
                        MenuFeedback.emit(MenuFeedback.Cue.CONFIRM);
                        callbacks.onRestoreRecovery(recoveries.get(recoveryIndex));
                        return true;
                    }
                    if (pointer.over(rh.discard().x(), rh.discard().y(), rh.discard().w(), rh.discard().h())) {
                        zone = FocusZone.RECOVERY;
                        recoveryIndex = rh.recoveryIdx();
                        recoveryButton = 1;
                        MenuFeedback.emit(MenuFeedback.Cue.CONFIRM);
                        callbacks.onDiscardRecovery(recoveries.get(recoveryIndex));
                        return true;
                    }
                }
            }
            for (Rect c : layoutVisibleCards(lastWidth, lastHeight)) {
                if (pointer.over(c.x(), c.y(), c.w(), c.h())) {
                    zone = FocusZone.CARDS;
                    selectedCard = c.index();
                    MenuFeedback.emit(MenuFeedback.Cue.CONFIRM);
                    if (projects.isEmpty()) {
                        var tpls = quickTemplates();
                        if (selectedCard < tpls.size()) callbacks.onQuickCreateTemplate(quickGame(), tpls.get(selectedCard));
                    } else if (pointer.rightPressed()) {
                        callbacks.onCardOptions(projects.get(selectedCard));
                    } else {
                        callbacks.onOpenProject(projects.get(selectedCard));
                    }
                    return true;
                }
            }
        }
        return false;
    }

    private void navigate(boolean up, boolean down, boolean left, boolean right, int buttonCount) {
        int cardCount = projects.isEmpty() ? quickTemplates().size() : projects.size();
        int cols = isWide(lastWidth) ? 3 : 1;
        switch (zone) {
            case TOOLBAR -> {
                if (left) toolbarIndex = Math.floorMod(toolbarIndex - 1, buttonCount);
                else if (right) toolbarIndex = (toolbarIndex + 1) % buttonCount;
                else if (down) {
                    if (!recoveries.isEmpty()) zone = FocusZone.RECOVERY;
                    else if (cardCount > 0) zone = FocusZone.CARDS;
                }
            }
            case RECOVERY -> {
                if (left) {
                    if (recoveryButton == 1) recoveryButton = 0;
                    else if (recoveryIndex > 0) { recoveryIndex--; recoveryButton = 1; }
                } else if (right) {
                    if (recoveryButton == 0) recoveryButton = 1;
                    else if (recoveryIndex + 1 < recoveries.size()) { recoveryIndex++; recoveryButton = 0; }
                } else if (up) {
                    zone = FocusZone.TOOLBAR;
                } else if (down && cardCount > 0) {
                    zone = FocusZone.CARDS;
                }
            }
            case CARDS -> {
                if (cardCount == 0) { zone = FocusZone.TOOLBAR; break; }
                if (left) {
                    if (selectedCard > 0) selectedCard--;
                } else if (right) {
                    if (selectedCard + 1 < cardCount) selectedCard++;
                } else if (up) {
                    if (selectedCard < cols) {
                        zone = !recoveries.isEmpty() ? FocusZone.RECOVERY : FocusZone.TOOLBAR;
                    } else {
                        selectedCard -= cols;
                    }
                } else if (down) {
                    if (selectedCard + cols < cardCount) selectedCard += cols;
                    else if (selectedCard < cardCount - 1) selectedCard = cardCount - 1;
                }
                syncPageForSelection();
            }
        }
        MenuFeedback.emit(MenuFeedback.Cue.NAVIGATE);
    }

    private void syncPageForSelection() {
        if (projects.isEmpty()) {
            if (!isWide(lastWidth)) {
                int vis = narrowVisibleCards(lastWidth, lastHeight);
                if (selectedCard < narrowScroll) narrowScroll = selectedCard;
                if (selectedCard >= narrowScroll + vis) narrowScroll = selectedCard - vis + 1;
            }
            return;
        }
        if (!isWide(lastWidth)) {
            int vis = narrowVisibleCards(lastWidth, lastHeight);
            if (selectedCard < narrowScroll) narrowScroll = selectedCard;
            if (selectedCard >= narrowScroll + vis) narrowScroll = selectedCard - vis + 1;
            page = selectedCard / Math.max(1, vis);
        } else {
            int p0 = widePage0Capacity(lastHeight);
            if (selectedCard < p0) {
                page = 0;
            } else {
                page = 1 + (selectedCard - p0) / Math.max(1, wideLaterCapacity(lastHeight));
            }
        }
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

        int totalPages = pageCount(lastWidth, lastHeight);
        String scope = (!projects.isEmpty() && totalPages > 1)
                ? (page + 1) + " / " + totalPages
                : (!projects.isEmpty() ? Integer.toString(projects.size()) : null);
        WelcomeChrome.header(font, lastWidth, UiMessages.text("editor.welcome.hub.title"), scope);

        // Toolbar.
        List<ButtonSpec> buttons = toolbarButtons();
        for (Rect r : layoutToolbar(lastWidth, buttons)) {
            ButtonSpec spec = buttons.get(r.index());
            boolean focused = zone == FocusZone.TOOLBAR && toolbarIndex == r.index();
            WelcomeChrome.warmButton(font, r.x(), r.y(), r.w(), r.h(), spec.label(), focused, spec.primary(), frame);
        }

        // Unrestored crash recoveries (every crashed project listed with thumbnail & timestamp!).
        if (!recoveries.isEmpty()) {
            renderRecoveries(font, renderer, lastWidth);
        }

        // Empty hub: warm welcome + playable starting-point picture cards directly!
        if (projects.isEmpty()) {
            renderEmptyWithStarterCards(font, renderer, lastWidth, lastHeight);
        } else {
            renderSavedProjects(font, renderer, lastWidth, lastHeight);
        }

        // Footer hints.
        List<MenuChrome.Hint> hints = new ArrayList<>();
        hints.add(MenuChrome.hint(MenuChrome.confirmKey(lastInput),
                projects.isEmpty() ? UiMessages.text("editor.welcome.new.submit") : UiMessages.text("menu.path.open_caps")));
        if (projects.isEmpty()) {
            hints.add(MenuChrome.hint("Tab", UiMessages.text("editor.welcome.new.hint_game")));
        } else if (zone == FocusZone.CARDS) {
            hints.add(MenuChrome.hint(MenuChrome.controller(lastInput) ? MenuChrome.detailsKey(lastInput) : "F2",
                    UiMessages.text("editor.welcome.hub.hint_actions")));
        }
        if (!projects.isEmpty() && totalPages > 1) {
            hints.add(MenuChrome.hint("PgUp/PgDn", UiMessages.text("editor.welcome.hub.hint_page")));
        }
        hints.add(MenuChrome.hint(MenuChrome.backKey(lastInput), UiMessages.text("editor.menu.editor_project_menu.close")));
        wayOut = WelcomeChrome.footer(font, lastWidth, lastHeight, hints, WelcomeChrome.isController(lastInput), frame);
    }

    private void renderRecoveries(PixelFont font, TexturedQuadRenderer renderer, int width) {
        int above = MenuChrome.compactMetrics().above();
        int top = recoveryTop(width);
        int h = recoveryBandHeight(width);
        boolean wide = isWide(width);
        int visibleSlots = wide ? Math.min(2, recoveries.size()) : 1;
        int first = Math.clamp(recoveryIndex - (visibleSlots - 1), 0, Math.max(0, recoveries.size() - visibleSlots));
        if (recoveryIndex < first) first = recoveryIndex;

        // Section heading above recovery cards on wide screens (keeps badges out of the time row!).
        if (wide) {
            String heading = UiMessages.text("editor.welcome.hub.recovery_heading", Map.of("count", recoveries.size()));
            WelcomeChrome.alignedCompact(font, heading, 10, width - 20, top - headingHeight() + above, MenuChrome.AMBER);
        }

        int gap = 8;
        int cardW = (width - 20 - gap * (visibleSlots - 1)) / visibleSlots;
        List<RecoveryHit> hits = layoutRecoveryHits(width);
        boolean rtl = WelcomeChrome.isRtl();
        for (int i = 0; i < visibleSlots && first + i < recoveries.size(); i++) {
            int idx = first + i;
            ProjectSafetyService.RecoveryInfo info = recoveries.get(idx);
            int cx = 10 + i * (cardW + gap);
            boolean activeCard = zone == FocusZone.RECOVERY && recoveryIndex == idx;

            MenuChrome.fill(font, cx, top, cardW, h, WelcomeChrome.RECOVERY_BG, 0.98f);
            MenuChrome.fill(font, rtl ? cx + cardW - 3 : cx, top, 3, h, MenuChrome.AMBER, 1f);
            MenuChrome.outline(font, cx, top, cardW, h, activeCard ? MenuChrome.GOLD : MenuChrome.AMBER, 1f, activeCard ? 2 : 1);

            int thumbW = wide ? 44 : 36;
            int thumbH = Math.min(h - 8, thumbW * 9 / 16 + 4);
            int thumbY = top + (h - thumbH) / 2;
            int thumbX = rtl ? cx + cardW - 6 - thumbW : cx + 6;
            int texId = renderer != null ? textures.forFile(info.thumbnailFile(), info.gameId()) : 0;
            WelcomeChrome.drawThumbnail(font, renderer, texId, thumbX, thumbY, thumbW, thumbH);

            RecoveryHit rh = hits.get(i);
            int btnLeft = Math.min(rh.restore().x(), rh.discard().x());
            int btnRight = Math.max(rh.restore().x() + rh.restore().w(), rh.discard().x() + rh.discard().w());
            int textX = rtl ? btnRight + 5 : thumbX + thumbW + 5;
            int textRoom = Math.max(30, (rtl ? thumbX - 5 : btnLeft - 5) - textX);

            // Row 1: Project name (full width, no competing badge).
            int lineH = Math.max(9, MenuChrome.compactLineHeight());
            int row1Y = top + Math.max(4, (h - lineH * 2 - 4) / 2) + above;
            WelcomeChrome.alignedCompact(font, info.projectName(), textX, textRoom, row1Y, MenuChrome.WHITE);

            // Row 2: Relative timestamp (full width so even German "vor 15 Minuten" never clips!).
            String when = ProjectHubIndex.formatRelativeTime(info.savedAtMillis(), nowMillis);
            if (!wide && recoveries.size() > visibleSlots) {
                when = (idx + 1) + "/" + recoveries.size() + "  " + when;
            }
            WelcomeChrome.alignedCompact(font, when, textX, textRoom, row1Y + lineH + 3, MenuChrome.AMBER);

            WelcomeChrome.warmButton(font, rh.restore().x(), rh.restore().y(), rh.restore().w(), rh.restore().h(),
                    UiMessages.text("editor.welcome.hub.recovery_restore"),
                    activeCard && recoveryButton == 0, true, frame);
            WelcomeChrome.warmButton(font, rh.discard().x(), rh.discard().y(), rh.discard().w(), rh.discard().h(),
                    UiMessages.text("editor.welcome.hub.recovery_discard"),
                    activeCard && recoveryButton == 1, false, frame);
        }
    }

    private void renderEmptyWithStarterCards(PixelFont font, TexturedQuadRenderer renderer, int width, int height) {
        int above = MenuChrome.compactMetrics().above();
        boolean wide = isWide(width);
        int headerY = contentTop(width);
        WelcomeChrome.alignedCompact(font, UiMessages.text("editor.welcome.hub.empty_title"),
                10, width - 20, headerY + above, MenuChrome.GOLD);
        if (wide) {
            WelcomeChrome.alignedCompact(font, UiMessages.text("editor.welcome.hub.empty_body"),
                    10, width - 20, headerY + MenuChrome.compactLineHeight() + 2 + above, MenuChrome.TEXT);
        }

        List<EditorStarterTemplates.Template> tpls = quickTemplates();
        List<Rect> cards = layoutVisibleCards(width, height);
        for (Rect card : cards) {
            EditorStarterTemplates.Template tpl = tpls.get(card.index());
            boolean focused = zone == FocusZone.CARDS && selectedCard == card.index();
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
                int pad = 4;
                int thumbH = card.h() - pad * 2;
                int thumbW = Math.min(76, thumbH * 16 / 9);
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
        if (!wide && tpls.size() > narrowVisibleCards(width, height)) {
            int top = emptyCardsTop(width);
            int availH = cardsBottom(width, height) - top;
            MenuChrome.scrollbar(font, width - 7, top, availH, narrowScroll, narrowVisibleCards(width, height), tpls.size());
        }
        if (quickGame() == GameId.S1) {
            String note = UiMessages.text("editor.welcome.template.s1_loop_note");
            int noteH = s1NoteHeight(width);
            int noteY = height - WelcomeChrome.FOOTER_H - noteH;
            boolean rtl = WelcomeChrome.isRtl();
            MenuChrome.icon(font, MenuChrome.Icon.INFO, rtl ? width - 10 - MenuChrome.ICON_SIZE : 10, noteY + 1, MenuChrome.CYAN);
            WelcomeChrome.wrappedCompact(font, note, rtl ? 10 : 22, width - 32, noteY + 1 + above, 2, MenuChrome.MUTED);
        }
    }

    private void renderSavedProjects(PixelFont font, TexturedQuadRenderer renderer, int width, int height) {
        int above = MenuChrome.compactMetrics().above();
        boolean wide = isWide(width);
        List<Rect> cards = layoutVisibleCards(width, height);

        if (wide && page == 0 && !cards.isEmpty()) {
            // Section captions above Continue Hero (left) and Your projects grid (right).
            int labelY = contentTop(width) + above;
            Rect hero = cards.getFirst();
            WelcomeChrome.alignedCompact(font, UiMessages.text("editor.welcome.hub.continue_heading"),
                    hero.x(), hero.w(), labelY, MenuChrome.GOLD);
            if (cards.size() > 1) {
                int gridX = WelcomeChrome.isRtl() ? 10 : hero.x() + hero.w() + 10;
                int gridW = width - 20 - hero.w() - 10;
                WelcomeChrome.alignedCompact(font, UiMessages.text("editor.welcome.hub.recent_heading"),
                        gridX, gridW, labelY, MenuChrome.MUTED);
            }
        }

        for (Rect card : cards) {
            ProjectHubIndex.ProjectEntry entry = projects.get(card.index());
            boolean focused = zone == FocusZone.CARDS && selectedCard == card.index();
            boolean isHero = wide && page == 0 && card.index() == 0;
            WelcomeChrome.cardBox(font, card.x(), card.y(), card.w(), card.h(), focused, isHero);

            int texId = renderer != null ? textures.forFile(entry.thumbnailPath(), entry.gameId()) : 0;
            boolean reachable = entry.reachable();
            String subline = reachable
                    ? ProjectHubIndex.formatRelativeTime(entry.lastEditedMillis(), nowMillis)
                    : UiMessages.text("editor.welcome.hub.unreachable_badge");
            float[] subColor = !reachable ? MenuChrome.AMBER : (focused ? MenuChrome.GOLD : MenuChrome.MUTED);

            if (isHero) {
                int pad = 6;
                int thumbW = card.w() - pad * 2;
                int heroFooterReserve = MenuChrome.labelLineHeight() + MenuChrome.compactLineHeight() + 48;
                int thumbH = Math.max(60, Math.min(card.h() - heroFooterReserve, (int) (thumbW * 0.72f)));
                WelcomeChrome.drawThumbnail(font, renderer, texId, card.x() + pad, card.y() + pad, thumbW, thumbH);
                MenuChrome.gameBadge(font, card.x() + pad + 4, card.y() + pad + 4, entry.gameId().code());

                int ty = card.y() + pad + thumbH + 7 + above;
                WelcomeChrome.alignedLabel(font, entry.name(), card.x() + pad, thumbW, ty,
                        reachable ? MenuChrome.WHITE : MenuChrome.MUTED);
                WelcomeChrome.alignedCompact(font, subline, card.x() + pad, thumbW,
                        ty + MenuChrome.labelLineHeight() + 3, reachable ? MenuChrome.MUTED : MenuChrome.AMBER);
                WelcomeChrome.warmButton(font, card.x() + pad, card.y() + card.h() - 26, thumbW, 20,
                        UiMessages.text(reachable ? "editor.welcome.hub.action_continue" : "editor.welcome.hub.unreachable_badge"),
                        focused, reachable, frame);
            } else if (wide) {
                int pad = 4;
                int thumbW = card.w() - pad * 2;
                int lineH = Math.max(9, MenuChrome.compactLineHeight());
                int footerSpace = lineH * 2 + 8;
                int thumbH = Math.max(36, card.h() - pad * 2 - footerSpace);
                WelcomeChrome.drawThumbnail(font, renderer, texId, card.x() + pad, card.y() + pad, thumbW, thumbH);
                MenuChrome.gameBadge(font, card.x() + pad + 3, card.y() + pad + 3, entry.gameId().code());
                int ty = card.y() + pad + thumbH + 4 + above;
                WelcomeChrome.alignedCompact(font, entry.name(), card.x() + pad, thumbW, ty,
                        !reachable ? MenuChrome.MUTED : (focused ? MenuChrome.WHITE : MenuChrome.TEXT));
                WelcomeChrome.alignedCompact(font, subline, card.x() + pad, thumbW, ty + lineH + 1, subColor);
            } else {
                // 320x224: 1 clean readable column of horizontal cards!
                int pad = 4;
                int thumbH = card.h() - pad * 2;
                int thumbW = Math.min(78, thumbH * 16 / 9);
                int thumbX = WelcomeChrome.isRtl() ? card.x() + card.w() - pad - thumbW : card.x() + pad;
                WelcomeChrome.drawThumbnail(font, renderer, texId, thumbX, card.y() + pad, thumbW, thumbH);
                MenuChrome.gameBadge(font, thumbX + 2, card.y() + pad + 2, entry.gameId().code());

                int textX = WelcomeChrome.isRtl() ? card.x() + pad : thumbX + thumbW + 6;
                int textRoom = Math.max(40, card.w() - thumbW - pad * 2 - 6);
                WelcomeChrome.alignedCompact(font, entry.name(), textX, textRoom, card.y() + 6 + above,
                        !reachable ? MenuChrome.MUTED : (focused ? MenuChrome.WHITE : MenuChrome.TEXT));
                WelcomeChrome.alignedCompact(font, subline, textX, textRoom,
                        card.y() + 8 + MenuChrome.compactLineHeight() + 2 + above, subColor);
            }
        }

        if (!wide && projects.size() > narrowVisibleCards(width, height)) {
            int top = contentTop(width);
            int availH = cardsBottom(width, height) - top;
            MenuChrome.scrollbar(font, width - 7, top, availH, narrowScroll, narrowVisibleCards(width, height), projects.size());
        }
    }

    // ------------------------------------------------------------------ Responsive layout math

    private int toolbarY() { return WelcomeChrome.HEADER_H + 5; }
    private int toolbarH(int width) { return isWide(width) ? 20 : 17; }

    private int headingHeight() { return Math.max(13, MenuChrome.compactLineHeight() + 3); }

    private int recoveryTop(int width) {
        int base = toolbarY() + toolbarH(width) + 5;
        return isWide(width) ? base + headingHeight() : base;
    }

    private int recoveryBandHeight(int width) {
        return Math.max(isWide(width) ? 38 : 36, MenuChrome.compactLineHeight() * 2 + 12);
    }

    private int contentTop(int width) {
        if (!recoveries.isEmpty()) return recoveryTop(width) + recoveryBandHeight(width) + 7;
        return toolbarY() + toolbarH(width) + 8;
    }

    private int emptyCardsTop(int width) {
        return contentTop(width) + (isWide(width) ? MenuChrome.compactLineHeight() * 2 + 8 : MenuChrome.compactLineHeight() + 5);
    }

    private int s1NoteHeight(int width) {
        String note = UiMessages.text("editor.welcome.template.s1_loop_note");
        int lines = Math.min(2, Math.max(1, com.openggf.graphics.text.HostText.shared()
                .wrap(note, Math.max(40, width - 32), com.openggf.graphics.text.TextFace.COMPACT,
                        com.openggf.graphics.text.HostTextContext.current()).size()));
        return lines * Math.max(9, MenuChrome.compactLineHeight() + 1) + 4;
    }

    private int cardsBottom(int width, int height) {
        boolean s1Note = projects.isEmpty() && quickGame() == GameId.S1;
        return height - WelcomeChrome.FOOTER_H - (s1Note ? s1NoteHeight(width) + 4 : 6);
    }

    private int wideRows(int height) {
        int top = contentTop(640) + (page == 0 ? headingHeight() : 0);
        int avail = cardsBottom(640, height) - top;
        return avail >= 280 ? 3 : 2;
    }

    private int widePage0Capacity(int height) {
        // Hero card on left + 2 columns x rows on right.
        return 1 + 2 * wideRows(height);
    }

    private int wideLaterCapacity(int height) {
        return 3 * wideRows(height);
    }

    private int firstIndexOnPage(int targetPage, int width, int height) {
        if (!isWide(width)) return targetPage * narrowVisibleCards(width, height);
        if (targetPage <= 0) return 0;
        return widePage0Capacity(height) + (targetPage - 1) * wideLaterCapacity(height);
    }

    private int narrowVisibleCards(int width, int height) {
        int top = projects.isEmpty() ? emptyCardsTop(width) : contentTop(width);
        int avail = Math.max(40, cardsBottom(width, height) - top);
        int minH = !recoveries.isEmpty() ? 42 : 44;
        return Math.max(2, avail / minH);
    }

    private List<Rect> layoutToolbar(int width, List<ButtonSpec> buttons) {
        int gap = 5;
        int margin = 10;
        int avail = width - margin * 2 - gap * Math.max(0, buttons.size() - 1);
        int[] widths = new int[buttons.size()];
        int total = 0;
        for (int i = 0; i < buttons.size(); i++) {
            widths[i] = Math.max(isWide(width) ? 58 : 34, MenuChrome.compactWidth(buttons.get(i).label()) + 14);
            total += widths[i];
        }
        if (total > avail && total > 0) {
            for (int i = 0; i < widths.length; i++) {
                widths[i] = Math.max(28, widths[i] * avail / total);
            }
        }
        List<Rect> rects = new ArrayList<>(buttons.size());
        int y = toolbarY();
        int h = toolbarH(width);
        if (WelcomeChrome.isRtl()) {
            int x = width - margin;
            for (int i = 0; i < buttons.size(); i++) {
                x -= widths[i];
                rects.add(new Rect(x, y, widths[i], h, i));
                x -= gap;
            }
        } else {
            int x = margin;
            for (int i = 0; i < buttons.size(); i++) {
                rects.add(new Rect(x, y, widths[i], h, i));
                x += widths[i] + gap;
            }
        }
        return rects;
    }

    private List<RecoveryHit> layoutRecoveryHits(int width) {
        if (recoveries.isEmpty()) return List.of();
        int top = recoveryTop(width);
        int h = recoveryBandHeight(width);
        boolean wide = isWide(width);
        int visibleSlots = wide ? Math.min(2, recoveries.size()) : 1;
        int first = Math.clamp(recoveryIndex - (visibleSlots - 1), 0, Math.max(0, recoveries.size() - visibleSlots));
        if (recoveryIndex < first) first = recoveryIndex;
        int gap = 8;
        int cardW = (width - 20 - gap * (visibleSlots - 1)) / visibleSlots;

        String restoreLabel = UiMessages.text("editor.welcome.hub.recovery_restore");
        String discardLabel = UiMessages.text("editor.welcome.hub.recovery_discard");
        int w0 = Math.max(40, MenuChrome.compactWidth(restoreLabel) + 12);
        int w1 = Math.max(38, MenuChrome.compactWidth(discardLabel) + 12);
        int btnY = top + (h - 18) / 2;

        List<RecoveryHit> hits = new ArrayList<>(visibleSlots);
        for (int i = 0; i < visibleSlots && first + i < recoveries.size(); i++) {
            int cx = 10 + i * (cardW + gap);
            Rect r0, r1;
            if (WelcomeChrome.isRtl()) {
                r0 = new Rect(cx + 5, btnY, w0, 18, 0);
                r1 = new Rect(cx + 5 + w0 + 4, btnY, w1, 18, 1);
            } else {
                int x1 = cx + cardW - 5 - w1;
                int x0 = x1 - 4 - w0;
                r0 = new Rect(x0, btnY, w0, 18, 0);
                r1 = new Rect(x1, btnY, w1, 18, 1);
            }
            hits.add(new RecoveryHit(first + i, r0, r1));
        }
        return hits;
    }

    private List<Rect> layoutVisibleCards(int width, int height) {
        List<Rect> rects = new ArrayList<>();
        boolean wide = isWide(width);
        int bottom = cardsBottom(width, height);

        if (projects.isEmpty()) {
            List<EditorStarterTemplates.Template> tpls = quickTemplates();
            int top = emptyCardsTop(width);
            int availH = Math.max(40, bottom - top);
            if (wide) {
                int cols = 3;
                int rows = Math.max(1, (tpls.size() + cols - 1) / cols);
                int gapX = 8, gapY = 8;
                int cardW = (width - 20 - gapX * (cols - 1)) / cols;
                int cardH = Math.min(150, Math.max(88, (availH - gapY * (rows - 1)) / rows));
                for (int i = 0; i < tpls.size(); i++) {
                    int r = i / cols;
                    int c = WelcomeChrome.isRtl() ? (cols - 1 - (i % cols)) : (i % cols);
                    rects.add(new Rect(10 + c * (cardW + gapX), top + r * (cardH + gapY), cardW, cardH, i));
                }
            } else {
                int visible = narrowVisibleCards(width, height);
                int gapY = 4;
                int cardH = Math.max(36, (availH - gapY * (visible - 1)) / visible);
                int rightPad = tpls.size() > visible ? 14 : 10;
                int cardW = width - 10 - rightPad;
                for (int i = 0; i < visible && narrowScroll + i < tpls.size(); i++) {
                    rects.add(new Rect(10, top + i * (cardH + gapY), cardW, cardH, narrowScroll + i));
                }
            }
            return rects;
        }

        if (!wide) {
            int top = contentTop(width);
            int availH = Math.max(40, bottom - top);
            int visible = narrowVisibleCards(width, height);
            int gapY = 4;
            int cardH = Math.max(38, (availH - gapY * (visible - 1)) / visible);
            int rightPad = projects.size() > visible ? 14 : 10;
            int cardW = width - 10 - rightPad;
            for (int i = 0; i < visible && narrowScroll + i < projects.size(); i++) {
                rects.add(new Rect(10, top + i * (cardH + gapY), cardW, cardH, narrowScroll + i));
            }
            return rects;
        }

        // Wide saved-projects layout: page 0 has featured Continue Hero on left + 2xN grid on right!
        int rows = wideRows(height);
        if (page == 0) {
            int top = contentTop(width) + headingHeight();
            int availH = Math.max(120, bottom - top);
            int heroW = 204;
            int heroX = WelcomeChrome.isRtl() ? width - 10 - heroW : 10;
            int gridX = WelcomeChrome.isRtl() ? 10 : heroX + heroW + 10;
            int gridW = width - 20 - heroW - 10;
            int cols = 2;
            int gapX = 8, gapY = 8;
            int cardW = (gridW - gapX * (cols - 1)) / cols;
            int cardH = Math.max(80, (availH - gapY * (rows - 1)) / rows);
            // As tall as the cards beside it, but never an empty column when there are few of them.
            int filled = Math.min(rows, projects.size() / cols);
            rects.add(new Rect(heroX, top, heroW, Math.min(availH, Math.max(236, filled * (cardH + gapY) - gapY)), 0));
            int maxGrid = cols * rows;
            for (int i = 0; i < maxGrid && 1 + i < projects.size(); i++) {
                int r = i / cols;
                int c = WelcomeChrome.isRtl() ? (cols - 1 - (i % cols)) : (i % cols);
                rects.add(new Rect(gridX + c * (cardW + gapX), top + r * (cardH + gapY), cardW, cardH, 1 + i));
            }
        } else {
            int top = contentTop(width);
            int availH = Math.max(120, bottom - top);
            int cols = 3;
            int gapX = 8, gapY = 8;
            int cardW = (width - 20 - gapX * (cols - 1)) / cols;
            int cardH = Math.max(80, (availH - gapY * (rows - 1)) / rows);
            int first = firstIndexOnPage(page, width, height);
            int per = cols * rows;
            for (int i = 0; i < per && first + i < projects.size(); i++) {
                int r = i / cols;
                int c = WelcomeChrome.isRtl() ? (cols - 1 - (i % cols)) : (i % cols);
                rects.add(new Rect(10 + c * (cardW + gapX), top + r * (cardH + gapY), cardW, cardH, first + i));
            }
        }
        return rects;
    }

    @Override
    public void close() {
        textures.close();
    }
}
