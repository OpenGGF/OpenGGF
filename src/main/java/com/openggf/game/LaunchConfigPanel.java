package com.openggf.game;

import com.openggf.catalog.StockGameCatalog;
import com.openggf.i18n.UiMessages;
import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.control.InputHandler;
import com.openggf.control.InputHandlerInternalAccess;
import com.openggf.control.MenuInput;
import com.openggf.game.launch.DonationPlan;
import com.openggf.game.launch.LaunchProfile;
import com.openggf.game.launch.LaunchProfileStore;
import com.openggf.game.launch.LaunchToggle;
import com.openggf.graphics.PixelFont;
import com.openggf.graphics.TexturedQuadRenderer;
import com.openggf.platform.PlatformRuntime;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;

import static com.openggf.game.MenuFeedback.Cue.*;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_BACKSPACE;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_TAB;

/**
 * Game Setup: the per-game launch profile editor hosted by {@link MasterTitleScreen}.
 *
 * <p>Rows are grouped as Players, Screen, Extras and Mods. Rewind, debug tools and
 * aspect ratio follow the all-games Settings value ("Use global (Off)") until overridden.
 * Edits form a draft: Back with unsaved changes asks Save / Discard / Keep editing,
 * matching Settings and the mod manager.
 */
public final class LaunchConfigPanel {

    static final List<GameId> STOCK_GAMES = StockGameCatalog.stockCodes().stream().map(GameId::fromCode).toList();

    private static final int SCREEN_H = 224;
    private static final int DESC_Y = 163;
    private static final int DESC_H = 41;

    public enum Result { NONE, CLOSED, CANCELLED, OPEN_MODS }

    /** A single Team action edits the whole roster. Borrow from remains a one-step preset. */
    enum Item {
        BORROW(LaunchProfile.Row.CROSS_GAME, "launch.item.borrow", 44),
        TEAM(LaunchProfile.Row.MAIN_CHARACTER, "launch.item.team", 57),
        ASPECT(LaunchProfile.Row.WIDESCREEN, "launch.item.aspect", 96),
        REWIND(LaunchProfile.Row.REWIND, "launch.item.rewind", 122),
        DEBUG(LaunchProfile.Row.DEBUG_TOOLS, "launch.item.debug", 135),
        SOUNDTRACK(LaunchProfile.Row.SOUNDTRACK, "settings.key.launch_s3k_soundtrack.label", 135),
        KNUCKLES_INTRO(LaunchProfile.Row.KNUCKLES_INTRO, "settings.key.launch_s3k_knuckles_intro.label", 135),
        MODS(null, "launch.item.mods", 148),
        SAVE(null, "launch.item.save", 209);

        final LaunchProfile.Row row;
        final String messageId;
        final int y;

        Item(LaunchProfile.Row row, String label, int y) {
            this.row = row;
            this.messageId = label;
            this.y = y;
        }

        String label() { return UiMessages.text(messageId); }
    }

    record RowView(String label, String value, boolean stock, boolean nonStandard, boolean experimental) {
    }

    private final MasterTitleScreen.GameEntry entry;
    private final LaunchProfileStore store;
    private final SonicConfigurationService configService;
    private final PixelFont font;
    private final boolean touchLayout = PlatformRuntime.capabilities().touch();

    private LaunchProfile profile;
    private final LaunchProfile originalProfile;
    private List<String> enabledMods = List.of();
    private InputHandler lastInput;
    private int focusIndex;
    private int ticks;
    private int focusTicks;
    private int changeTicks = 99;
    private int viewportWidth = 320;
    private Result pendingResult = Result.NONE;
    private boolean closed;
    private String saveError;
    private boolean prompt;
    private int promptChoice;
    private int promptScroll;
    private int rowScroll;

    public LaunchConfigPanel(MasterTitleScreen.GameEntry entry,
                             LaunchProfile currentProfile,
                             LaunchProfileStore store,
                             SonicConfigurationService configService,
                             PixelFont font,
                             TexturedQuadRenderer renderer) {
        this.entry = Objects.requireNonNull(entry, "entry");
        this.store = Objects.requireNonNull(store, "store");
        this.profile = this.store.sanitize(
                Objects.requireNonNull(currentProfile, "currentProfile"), entry);
        this.originalProfile = this.profile;
        if (profile.donations() != null) customDraft = profile;
        this.configService = Objects.requireNonNull(configService, "configService");
        this.font = font;
    }

    /** Non-null while this game is suspended: true when it was paused in a level. */
    private Boolean pausedInLevel;
    private DonationTeamEditor teamEditor;
    private TeamPortraits portraits;
    private Set<GameId> available = Set.copyOf(STOCK_GAMES);
    private LaunchProfile customDraft;

    void setTeamMedia(com.openggf.data.RomImageCatalogue catalogue, Set<GameId> found) {
        portraits = new TeamPortraits(configService, catalogue);
        available = Set.copyOf(found);
    }

    private TeamPortraits portraits() {
        if (portraits == null) portraits = new TeamPortraits(configService, null);
        return portraits;
    }

    /**
     * This game is suspended behind the master title. Rewind, debug tools and (in a level) aspect
     * reach it when it resumes; the rest of the setup waits for its next start.
     */
    public void setPausedGame(boolean inLevel) {
        pausedInLevel = inLevel;
    }

    /** Names of enabled mods that apply to this game, shown read-only in the Mods row. */
    public void setEnabledMods(List<String> names) {
        enabledMods = List.copyOf(Objects.requireNonNull(names, "names"));
    }

    /** Opens with the focus on a profile row, for the hub's setup chips. */
    public void focus(LaunchProfile.Row row) {
        if (row == LaunchProfile.Row.SIDEKICK) row = LaunchProfile.Row.MAIN_CHARACTER;
        List<Item> items = focusableItems();
        for (int i = 0; i < items.size(); i++) {
            if (items.get(i).row == row) { focusIndex = i; return; }
        }
    }

    /** Opens with the focus on the Mods row. */
    public void focusMods() {
        focusIndex = focusableItems().indexOf(Item.MODS);
    }

    /** Re-arms the panel after the mod manager it opened has closed. */
    public void resumeAfterMods() {
        closed = false;
        pendingResult = Result.NONE;
    }

    public void update(InputHandler inputHandler) {
        if (closed || inputHandler == null) {
            return;
        }
        update(inputHandler, MenuInput.pointer(inputHandler, viewportWidth, SCREEN_H));
    }

    void update(InputHandler inputHandler, MenuInput.Pointer pointer) {
        ticks++;
        focusTicks++;
        changeTicks++;
        lastInput = inputHandler;
        boolean quickSave = inputHandler.isKeyPressed(GLFW_KEY_TAB) || com.openggf.control.ViewHold.setupPressed(inputHandler);
        if (teamEditor != null) {
            if (teamEditor.update(inputHandler, pointer, quickSave)) teamEditor = null;
            return;
        }
        if (prompt) {
            updatePrompt(inputHandler, pointer);
            return;
        }
        int beforeFocus = focusIndex;
        LaunchProfile beforeProfile = profile;
        boolean confirmCue = false;

        if (MenuInput.back(inputHandler) || pointer.rightPressed()) {
            requestLeave();
            return;
        }
        if (quickSave) {
            // Quick save-and-close, kept from Launch Options for keyboard regulars.
            close(Result.CLOSED);
            MenuFeedback.emit(CONFIRM);
            return;
        }
        List<Item> items = focusableItems();
        focusIndex = Math.clamp(focusIndex, 0, items.size() - 1);
        if (MenuInput.up(inputHandler)) focusIndex = Math.floorMod(focusIndex - 1, items.size());
        if (MenuInput.down(inputHandler)) focusIndex = (focusIndex + 1) % items.size();
        if (pointer.inside()) focusIndex = Math.clamp(focusIndex - pointer.wheel(), 0, items.size() - 1);
        refreshRowScroll();
        Item item = items.get(focusIndex);

        // A finger can focus a label without changing it, then choose the reset action.
        boolean touch = InputHandlerInternalAccess.touchPresentation(inputHandler);
        if (pointer.leftPressed() && previewVisible(item) && pointer.over(8, DESC_Y, viewportWidth - 16, DESC_H)) {
            focus(LaunchProfile.Row.MAIN_CHARACTER);
            openTeamEditor();
            return;
        }
        for (int i = 0; i < items.size(); i++) {
            Item candidate = items.get(i);
            if (candidate != Item.SAVE && !rowVisible(candidate)) continue;
            int[] hit = hitBox(candidate);
            if (!pointer.over(hit[0], hit[1], hit[2], hit[3])) continue;
            if (focusIndex != i && (pointer.leftPressed() || !touch && movedOver(pointer))) focusIndex = i;
            if (pointer.leftPressed()) {
                item = candidate;
                if (item == Item.SAVE) { close(Result.CLOSED); MenuFeedback.emit(CONFIRM); return; }
                if (item == Item.MODS) { openMods(); return; }
                if (item == Item.TEAM) { openTeamEditor(); return; }
                if (!touch || pointer.x() >= valueLeft()) {
                    profile = step(item, pointer.x() >= (touch ? valueCenter() : viewportWidth / 2));
                }
                break;
            }
        }

        if (item == Item.SAVE) {
            if (MenuInput.accept(inputHandler)) { close(Result.CLOSED); MenuFeedback.emit(CONFIRM); return; }
        } else if (item == Item.MODS) {
            if (MenuInput.accept(inputHandler)) { openMods(); return; }
        } else if (item == Item.TEAM && MenuInput.accept(inputHandler)) {
            openTeamEditor();
            return;
        } else if (item.row != null) {
            if (item != Item.TEAM && MenuInput.left(inputHandler)) profile = step(item, false);
            if (item != Item.TEAM && (MenuInput.right(inputHandler) || MenuInput.accept(inputHandler))) profile = step(item, true);
            if (inputHandler.isKeyPressed(GLFW_KEY_BACKSPACE) || MenuInput.details(inputHandler)) {
                profile = resetRow(item);
                if (profile.donations() != null) customDraft = profile;
                else if (item == Item.TEAM) customDraft = null;
                confirmCue = true;
            }
        }
        focusIndex = Math.min(focusIndex, focusableItems().size() - 1);
        if (beforeFocus != focusIndex) focusTicks = 0;
        if (!beforeProfile.equals(profile)) changeTicks = 0;
        if (beforeFocus != focusIndex || !beforeProfile.equals(profile)) {
            saveError = null;
            MenuFeedback.emit(confirmCue ? CONFIRM : NAVIGATE);
        }
    }

    private int lastPointerX = Integer.MIN_VALUE;
    private int lastPointerY = Integer.MIN_VALUE;

    /** Share a caption on the soundtrack page to leave room for the bottom strip. */
    int rowY(Item item) {
        if (item == Item.SAVE) return Item.SAVE.y;
        if (tallRows()) return 44 + (items().indexOf(item) - rowScroll) * rowPitch();
        int y = Item.BORROW.y;
        Item previous = null;
        for (Item row : items()) {
            if (row == Item.SAVE) continue;
            if (previous != null) y += (row == Item.ASPECT || row == Item.REWIND && !hasSoundtrack()) ? 26 : 13;
            if (row == item) return y;
            previous = row;
        }
        return item.y;
    }

    /** A row's pointer target {x, y, width, height}, or the separate Save button. */
    int[] hitBox(Item item) {
        return item == Item.SAVE ? new int[] {6, 209, saveButtonWidth(), 11}
                : new int[] {8, rowY(item) - 2, viewportWidth - 16, rowPitch()};
    }

    /** The rows Up/Down visit, in order (tests read the reading order and hit boxes). */
    List<Item> focusableItemsForTest() { return focusableItems(); }

    private boolean movedOver(MenuInput.Pointer pointer) {
        boolean moved = pointer.x() != lastPointerX || pointer.y() != lastPointerY;
        lastPointerX = pointer.x();
        lastPointerY = pointer.y();
        return moved;
    }

    private void openMods() {
        MenuFeedback.emit(CONFIRM);
        closed = true;
        pendingResult = Result.OPEN_MODS;
    }

    private void openTeamEditor() {
        teamEditor = new DonationTeamEditor(entry, profile, store, available, portraits(), this::characterRowLabel,
                updated -> {
                    profile = store.sanitize(updated, entry);
                    if (profile.donations() != null) customDraft = profile;
                    focusTicks = 0;
                    saveError = null;
                });
        MenuFeedback.emit(CONFIRM);
    }

    private LaunchProfile step(Item item, boolean forward) {
        if (item != Item.BORROW) {
            return forward ? store.withNext(profile, item.row, entry) : store.withPrevious(profile, item.row, entry);
        }
        // An accidental left/right must be reversible, including edits to repeated characters.
        var presets = new ArrayList<String>();
        presets.add("off");
        for (var game : STOCK_GAMES) {
            if (!game.code().equals(entry.gameId) && available.contains(game)) presets.add(game.code());
        }
        if (customDraft != null) presets.add(DonationPlan.CUSTOM);
        int current = presets.indexOf(profile.crossGameSource());
        String next = presets.get(current < 0 ? 0 : Math.floorMod(current + (forward ? 1 : -1), presets.size()));
        if (DonationPlan.CUSTOM.equals(next)) return profile.withDonations(customDraft.donations());
        return store.sanitize(new LaunchProfile(profile.rewind(), next, profile.debugTools(), profile.aspect(),
                profile.mainCharacter(), profile.sidekick(), profile.sonic3Music(), profile.knucklesIntro()), entry);
    }

    private LaunchProfile resetRow(Item item) {
        LaunchProfile stock = LaunchProfile.stockFor(entry);
        LaunchProfile p = profile;
        LaunchProfile reset = switch (item) {
            case REWIND -> new LaunchProfile(stock.rewind(), p.crossGameSource(), p.debugTools(), p.aspect(),
                    p.mainCharacter(), p.sidekick(), p.sonic3Music(), p.knucklesIntro(), p.donations());
            case DEBUG -> new LaunchProfile(p.rewind(), p.crossGameSource(), stock.debugTools(), p.aspect(),
                    p.mainCharacter(), p.sidekick(), p.sonic3Music(), p.knucklesIntro(), p.donations());
            case ASPECT -> new LaunchProfile(p.rewind(), p.crossGameSource(), p.debugTools(), stock.aspect(),
                    p.mainCharacter(), p.sidekick(), p.sonic3Music(), p.knucklesIntro(), p.donations());
            case BORROW -> p.withDonations(null);
            case TEAM -> {
                if (p.donations() != null) {
                    // Gameplay has its own reset. Only replace the cards here.
                    var nativeTeam = DonationPlan.expand(p.donations().host(), stock);
                    var resetTeam = p.donations().withMembers(nativeTeam.members());
                    if (!resetTeam.equals(nativeTeam)) yield p.withDonations(resetTeam);
                }
                yield new LaunchProfile(p.rewind(), p.crossGameSource(), p.debugTools(), p.aspect(),
                        stock.mainCharacter(), stock.sidekick(), p.sonic3Music(), p.knucklesIntro());
            }
            case SOUNDTRACK -> p.withSonic3Music(stock.sonic3Music());
            case KNUCKLES_INTRO -> p.withKnucklesIntro(stock.knucklesIntro());
            default -> p;
        };
        return store.sanitize(reset, entry);
    }

    private void requestLeave() {
        if (unsavedCount() == 0) {
            close(Result.CANCELLED);
            MenuFeedback.emit(CANCEL);
            return;
        }
        prompt = true;
        promptChoice = 0;
        promptScroll = 0;
        MenuFeedback.emit(CONFIRM);
    }

    private static String[] promptOptions() { return new String[] {UiMessages.text("launch.ui.save"), UiMessages.text("launch.ui.discard"), UiMessages.text("launch.ui.keep_editing")}; }

    private void updatePrompt(InputHandler input, MenuInput.Pointer pointer) {
        int before = promptChoice;
        if (MenuInput.back(input) || pointer.rightPressed()) {
            prompt = false;
            MenuFeedback.emit(CANCEL);
            return;
        }
        if (MenuInput.left(input)) promptChoice = Math.floorMod(promptChoice - 1, 3);
        if (MenuInput.right(input)) promptChoice = (promptChoice + 1) % 3;
        boolean choose = MenuInput.accept(input);
        int maxPromptScroll = Math.max(0, changeSummaryLines().size() - summaryCapacity());
        if (MenuInput.up(input)) promptScroll = Math.max(0, promptScroll - 1);
        if (MenuInput.down(input)) promptScroll = Math.min(maxPromptScroll, promptScroll + 1);
        if (pointer.inside()) promptScroll = Math.clamp(promptScroll - pointer.wheel(), 0, maxPromptScroll);
        List<PromptButton> buttons = promptButtons(viewportWidth);
        for (int i = 0; i < buttons.size(); i++) {
            PromptButton button = buttons.get(i);
            if (!pointer.over(button.x(), button.y(), button.width(), button.height())) continue;
            if (pointer.leftPressed() || movedOver(pointer)) promptChoice = i;
            choose |= pointer.leftPressed();
        }
        if (before != promptChoice) MenuFeedback.emit(NAVIGATE);
        if (!choose) return;
        prompt = false;
        switch (promptChoice) {
            case 0 -> { close(Result.CLOSED); MenuFeedback.emit(CONFIRM); }
            case 1 -> { profile = originalProfile; close(Result.CANCELLED); MenuFeedback.emit(CANCEL); }
            default -> MenuFeedback.emit(CANCEL);
        }
    }

    public Result consumeResult() {
        Result result = pendingResult;
        pendingResult = Result.NONE;
        return result;
    }

    void saveFailed() {
        closed = false;
        saveError = UiMessages.text("launch.ui.save_failed_try_again");
        int saveIndex = focusableItems().indexOf(Item.SAVE);
        if (saveIndex >= 0) focusIndex = saveIndex;
    }

    private void close(Result result) {
        if (closed) return;
        closed = true;
        pendingResult = result;
    }

    // -------------------------------------------------------------------------
    // Rendering
    // -------------------------------------------------------------------------

    public void render(int viewportWidth) {
        if (font == null) {
            return;
        }
        this.viewportWidth = Math.max(320, viewportWidth);
        int w = this.viewportWidth;
        if (teamEditor != null) {
            teamEditor.render(font, w);
            return;
        }
        font.beginMegaBatch();
        try {
            MenuChrome.background(font, w);
            String scope = pageCompact(UiMessages.text("launch.ui.this_game_only_caps"), (w - 40) / 3);
            String heading = pageLabel(UiMessages.text("launch.heading", java.util.Map.of("game", entry.menuLabel)),
                    w - MenuChrome.compactWidth(scope) - 40);
            MenuChrome.header(font, w, heading, scope);
            if (!tallRows()) {
                MenuChrome.section(font, UiMessages.text("launch.ui.players_caps"), 12, 32, w - 24);
                if (hasSoundtrack()) {
                    MenuChrome.section(font, UiMessages.text("launch.ui.options_caps"), 12, rowY(Item.ASPECT) - 12, w - 24);
                } else {
                    MenuChrome.section(font, UiMessages.text("launch.ui.screen_caps"), 12, rowY(Item.ASPECT) - 12, w - 24);
                    MenuChrome.section(font, UiMessages.text("launch.ui.extras_caps"), 12, rowY(Item.REWIND) - 12, w - 24);
                }
            }
            Item focused = focusedItem();
            for (Item item : items()) {
                if (item != Item.SAVE && rowVisible(item)) drawRow(item, item == focused && !prompt, w);
            }
            drawDescription(focused, w);
            boolean touch = TouchMenuFooter.labelsOnly();
            String status = unsavedCount() == 0 ? saveError : UiMessages.text("launch.ui.save_changes_caps");
            MenuChrome.footer(font, w, touch ? null : status,
                    touch && prompt ? List.of() : footerHints(focused), MenuChrome.controller(lastInput), ticks);
            if (!touch && unsavedCount() != 0) {
                if (focused == Item.SAVE && !prompt) MenuChrome.focus(font, 6, 209, saveButtonWidth(), 11, focusTicks);
                else MenuChrome.panel(font, 6, 209, saveButtonWidth(), 11);
                MenuChrome.compact(font, UiMessages.text("launch.ui.save_changes_caps"), 10, 211, MenuChrome.GOLD);
            }
            if (prompt) drawPrompt(w);
        } finally {
            font.endMegaBatch();
        }
    }

    private static int saveButtonWidth() {
        return MenuChrome.compactWidth(UiMessages.text("launch.ui.save_changes_caps")) + 8;
    }

    private List<MenuChrome.Hint> footerHints(Item focused) {
        List<MenuChrome.Hint> hints = new ArrayList<>();
        if (TouchMenuFooter.labelsOnly()) {
            if (focused.row != null && isResettable(focused)) {
                hints.add(MenuChrome.hint(MenuChrome.detailsKey(lastInput), resetLabel(focused)));
            }
            if (unsavedCount() != 0) hints.add(MenuChrome.hint("Tab", UiMessages.text("launch.ui.save_changes_caps")));
            hints.add(MenuChrome.hint(MenuChrome.backKey(lastInput), UiMessages.text("launch.ui.back_caps")));
            return hints;
        }
        if (focused == Item.SAVE) hints.add(MenuChrome.hint(MenuChrome.confirmKey(lastInput), UiMessages.text("launch.ui.save_caps")));
        else if (focused == Item.TEAM || focused == Item.MODS) hints.add(MenuChrome.hint(MenuChrome.confirmKey(lastInput),
                UiMessages.text("settings.screen.edit_caps")));
        else hints.add(MenuChrome.leftRight(lastInput, UiMessages.text("launch.ui.change_caps")));
        hints.add(MenuChrome.hint(MenuChrome.backKey(lastInput), unsavedCount() == 0 || focused == Item.SAVE ? UiMessages.text("launch.ui.back_caps") : UiMessages.text("launch.ui.save_or_discard_caps")));
        return hints;
    }

    private boolean tallRows() { return touchLayout || MenuChrome.compactLineHeight() > 11; }
    private int rowPitch() { return Math.max(touchLayout ? 19 : 13, MenuChrome.compactLineHeight() + 4); }
    private int valueLeft() { return viewportWidth / 2 + 6; }
    private int valueCenter() { return (valueLeft() + viewportWidth - 16) / 2; }
    private int rowCapacity() { return Math.max(1, (DESC_Y - 47) / rowPitch()); }
    private void refreshRowScroll() {
        if (!tallRows()) { rowScroll = 0; return; }
        int focused = items().indexOf(focusedItem());
        if (focused < rowScroll) rowScroll = Math.max(0, focused);
        if (focused >= rowScroll + rowCapacity()) rowScroll = focused - rowCapacity() + 1;
    }
    private boolean rowVisible(Item item) {
        refreshRowScroll();
        int index = items().indexOf(item);
        return !tallRows() || index >= rowScroll && index < rowScroll + rowCapacity();
    }


    private String pageCompact(String value, int width) { return MenuStyle.pageText(value, width, MenuStyle.COMPACT, ticks); }
    private String pageLabel(String value, int width) { return MenuStyle.pageText(value, width, 1, ticks); }

    private String setupControlText(String value, int width, boolean focused) {
        return focused ? MenuStyle.marquee(value, Math.max(0, width), MenuStyle.COMPACT, focusTicks / 8)
                : pageCompact(value, Math.max(0, width));
    }

    private void drawRow(Item item, boolean focused, int w) {
        int y = rowY(item);
        if (focused) MenuChrome.focus(font, 8, y - 1, w - 16, rowPitch() - 1, focusTicks);
        if (touchLayout) y += (rowPitch() - Math.max(13, MenuChrome.compactLineHeight() + 4)) / 2;
        // Taller scripts rise above their nominal cell, so their text starts lower inside the row's frame.
        y += MenuChrome.compactMetrics().above();
        if (item == Item.MODS) {
            String caption = MenuChrome.fitCompact(item.label(), (w - 48) / 2);
            MenuChrome.compact(font, caption, 18, y + 1, focused ? MenuChrome.WHITE : MenuChrome.TEXT);
            String names = enabledMods.isEmpty() ? UiMessages.text("launch.ui.none_for_this_game") : String.join(", ", enabledMods);
            int labelEnd = 18 + MenuChrome.compactWidth(caption) + 10;
            names = pageCompact(names, w - 30 - labelEnd);
            MenuChrome.compact(font, names, w - 26 - MenuChrome.compactWidth(names), y + 1,
                    enabledMods.isEmpty() ? MenuChrome.DIM : MenuChrome.CYAN);
            MenuChrome.triangle(font, w - 19, y + 2, 3, 'R', focused ? MenuChrome.GOLD : MenuChrome.CYAN, 1f);
            return;
        }
        String caption = setupControlText(item.label(), (w - 48) / 2, focused);
        RowView view = view(item);
        boolean inherit = isInheriting(item);
        boolean changed = !view.stock() && !inherit;
        if (changed) MenuChrome.changedMarker(font, 11, y + 3);
        MenuChrome.compact(font, caption, 18, y + 1, focused ? MenuChrome.WHITE : MenuChrome.TEXT);
        float[] color = view.experimental() ? MenuChrome.RED
                : inherit ? MenuChrome.DIM : changed ? MenuChrome.AMBER : MenuChrome.WHITE;
        String value = view.value();
        int labelEnd = 18 + MenuChrome.compactWidth(caption) + 8;
        boolean stepper = TouchMenuFooter.labelsOnly() && item != Item.TEAM;
        int right = w - 16 - (focused || stepper || item == Item.TEAM ? 8 : 0);
        int valueRoom = stepper ? right - valueLeft() - 8 : right - labelEnd - (focused ? 8 : 0);
        value = setupControlText(value, valueRoom, focused);
        int valueWidth = MenuChrome.compactWidth(value);
        int valueX = stepper ? valueCenter() - valueWidth / 2 : right - valueWidth;
        MenuChrome.compact(font, value, valueX, y + 1, color);
        if (stepper) {
            float[] arrow = focused ? MenuChrome.GOLD : MenuChrome.CYAN;
            MenuChrome.triangle(font, valueLeft() + 2, y + 2, 3, 'L', arrow, 1f);
            MenuChrome.triangle(font, w - 19, y + 2, 3, 'R', arrow, 1f);
            return;
        }
        if (!focused) {
            // The same quiet dotted leader as Settings rows, from label to value.
            int from = 18 + MenuChrome.compactWidth(item.label()) + 4;
            for (int x = from + Math.floorMod(-from, 3); x < valueX - 4; x += 3)
                MenuChrome.fill(font, x, y + 7, 1, 1, MenuChrome.EDGE, .9f);
        }
        if (item == Item.TEAM) {
            MenuChrome.triangle(font, w - 19, y + 2, 3, 'R', MenuChrome.GOLD, 1f);
        } else if (focused) {
            // The arrows hop outward for a few frames after each change.
            int nudge = changeTicks < 6 ? 1 : 0;
            MenuChrome.triangle(font, valueX - 7 - nudge, y + 2, 3, 'L', MenuChrome.GOLD, 1f);
            MenuChrome.triangle(font, w - 19 + nudge, y + 2, 3, 'R', MenuChrome.GOLD, 1f);
        }
    }

    private boolean unavailable() {
        if (profile.donations() != null) return !available.containsAll(profile.donations().donors());
        return !"off".equals(profile.crossGameSource()) && !available.contains(GameId.fromCode(profile.crossGameSource()));
    }

    private boolean previewVisible(Item item) {
        return (item == Item.TEAM || item == Item.BORROW) && saveError == null && pausedInLevel == null
                && !unavailable() && !profile.teamChosenOnSaveScreen(entry)
                && profile.teamCodes().stream().noneMatch(code -> code.contains(":"));
    }

    private void drawTeamPreview(int w) {
        MenuChrome.panel(font, 8, DESC_Y, w - 16, DESC_H);
        int x = 16;
        var members = DonationPlan.expand(GameId.fromCode(entry.gameId), profile).members();
        int shown = Math.min(4, members.size());
        for (int i = 0; i < shown; i++) {
            var member = members.get(i);
            portraits().draw(font, member.sprites(), member.character(), x, DESC_Y + 4);
            x += 37;
        }
        if (members.size() > shown) {
            String more = "+" + (members.size() - shown);
            MenuChrome.compact(font, more, x, DESC_Y + 16, MenuChrome.DIM);
            x += MenuChrome.compactWidth(more) + 6;
        }
        String edit = pageCompact(UiMessages.text("settings.teams.edit"), w - x - 32);
        MenuChrome.compact(font, edit, w - 28 - MenuChrome.compactWidth(edit), DESC_Y + 16, MenuChrome.CYAN);
        MenuChrome.triangle(font, w - 22, DESC_Y + 17, 3, 'R', MenuChrome.CYAN, 1);
    }

    private void drawDescription(Item item, int w) {
        if (previewVisible(item)) {
            drawTeamPreview(w);
            return;
        }
        List<String> lines = new ArrayList<>();
        List<float[]> colors = new ArrayList<>();
        if (item == Item.TEAM || item == Item.BORROW) {
            if (unavailable()) {
                lines.add(UiMessages.text("settings.value.unavailable"));
                colors.add(MenuChrome.RED);
            }
            profile.teamCodes().forEach(code -> describeCharacterId(code, lines));
        } else if (item == Item.ASPECT && view(item).experimental()) {
            lines.add(UiMessages.text("launch.ui.21_9_and_32_9_are_experimental"));
            colors.add(MenuChrome.RED);
        } else if (item == Item.KNUCKLES_INTRO) {
            lines.add(UiMessages.text("settings.key.launch_s3k_knuckles_intro.help"));
        } else if (item == Item.SAVE) {
            lines.add(UiMessages.text("launch.save_count", java.util.Map.of("count", unsavedCount())));
        } else if (item == Item.MODS) {
            lines.add(UiMessages.text("launch.mods_global"));
        }
        if (item != null && item.row != null && pausedInLevel != null) describePaused(item, lines, colors);
        if (saveError != null) {
            lines.add(saveError);
            while (colors.size() < lines.size() - 1) colors.add(null);
            colors.add(MenuChrome.RED);
        }
        if (lines.isEmpty() && (item == null || item.row == null || !isResettable(item) || TouchMenuFooter.labelsOnly())) return;
        List<String> wrapped = new ArrayList<>();
        List<float[]> wrappedColors = new ArrayList<>();
        for (int i = 0; i < lines.size(); i++) {
            var parts = com.openggf.graphics.text.HostText.shared().wrap(lines.get(i), w - 28,
                    com.openggf.graphics.text.TextFace.COMPACT, com.openggf.graphics.text.HostTextContext.current());
            wrapped.addAll(parts);
            for (int part = 0; part < parts.size(); part++) wrappedColors.add(i < colors.size() ? colors.get(i) : null);
        }
        int capacity = Math.max(1, (DESC_H - 16) / Math.max(MenuChrome.DESCRIPTION_PITCH, MenuChrome.compactLineHeight()));
        int first = Math.floorMod(focusTicks / 120, Math.max(1, (wrapped.size() + capacity - 1) / capacity)) * capacity;
        int end = Math.min(wrapped.size(), first + capacity);
        MenuChrome.descriptionBox(font, 8, DESC_Y, w - 16, DESC_H, wrapped.subList(first, end), wrappedColors.subList(first, end));
        if (item != null && item.row != null && isResettable(item) && !TouchMenuFooter.labelsOnly()) {
            String key = MenuChrome.controller(lastInput) ? MenuChrome.detailsKey(lastInput) : "Bksp";
            MenuChrome.hints(font, 14, keyLineY(Math.min(capacity, wrapped.size())), List.of(MenuChrome.hint(key, resetLabel(item))),
                    MenuChrome.controller(lastInput), MenuChrome.MUTED);
        }
    }

    /** The key line sits just under the description text. */
    private static int keyLineY(int lineCount) {
        if (MenuChrome.compactLineHeight() <= 10)
            return Math.min(DESC_Y + DESC_H - 12, DESC_Y + 5 + lineCount * MenuChrome.compactLineHeight());
        var metrics = MenuChrome.compactMetrics();
        return Math.min(DESC_Y + DESC_H - 3 - metrics.cellHeight() - metrics.below(),
                DESC_Y + 3 + lineCount * metrics.lineHeight() + metrics.above());
    }

    private boolean isResettable(Item item) {
        return !resetRow(item).equals(profile);
    }

    private static String resetLabel(Item item) {
        return item == Item.REWIND || item == Item.DEBUG || item == Item.ASPECT
                ? UiMessages.text("launch.ui.use_global_caps") : UiMessages.text("launch.ui.use_stock_caps");
    }

    /** Whether the suspended game takes this row on resume (see LiveSettings). */
    private void describePaused(Item item, List<String> lines, List<float[]> colors) {
        boolean live = item == Item.REWIND || item == Item.DEBUG || item == Item.ASPECT && pausedInLevel;
        while (colors.size() < lines.size()) colors.add(null);
        lines.add(live ? UiMessages.text("launch.ui.your_paused_game_takes_this_when_it_resumes")
                : UiMessages.text("launch.next_game", java.util.Map.of("game", entry.menuLabel)));
        colors.add(live ? MenuChrome.CYAN : MenuChrome.DIM);
    }

    private static String onOff(boolean value) {
        return value ? UiMessages.text("launch.ui.on") : UiMessages.text("launch.ui.off");
    }

    private String characterRowLabel(String value) {
        int separator = value.indexOf(':');
        if (separator < 0) return characterLabel(value);

        String name = store.characterName(value, entry);
        if (name.equals(value)) name = value.substring(separator + 1);
        return UiMessages.text("launch.mod_character", java.util.Map.of(
                "name", name, "mod", value.substring(0, separator)));
    }

    private static void describeCharacterId(String value, List<String> lines) {
        if (value.indexOf(':') >= 0) {
            lines.add(UiMessages.text("launch.mod_character_id", java.util.Map.of("id", value)));
        }
    }

    private static String characterLabel(String value) {
        if (value.equals("none")) return UiMessages.text("launch.character.none");
        return switch (value) {
            case "sonic" -> UiMessages.text("settings.value.sonic");
            case "tails" -> UiMessages.text("settings.value.tails");
            case "knuckles" -> UiMessages.text("settings.value.knuckles");
            default -> value;
        };
    }

    record PromptButton(int x, int y, int width, int height) { }

    static List<PromptButton> promptButtons(int width) {
        String[] labels = promptOptions();
        int[] widths = java.util.Arrays.stream(labels).mapToInt(label -> MenuChrome.compactWidth(label) + 24).toArray();
        int height = Math.max(16, MenuChrome.compactLineHeight() + 6);
        int total = java.util.Arrays.stream(widths).sum() + 16;
        List<PromptButton> result = new ArrayList<>();
        if (total <= width - 24) {
            int x = (width - total) / 2;
            for (int buttonWidth : widths) {
                result.add(new PromptButton(x, 192 - height, buttonWidth, height));
                x += buttonWidth + 8;
            }
        } else {
            int buttonWidth = Math.min(width - 32, java.util.Arrays.stream(widths).max().orElse(width - 32));
            int top = 192 - labels.length * height - (labels.length - 1) * 4;
            for (int i = 0; i < labels.length; i++)
                result.add(new PromptButton((width - buttonWidth) / 2, top + i * (height + 4), buttonWidth, height));
        }
        return List.copyOf(result);
    }

    private int summaryPitch() { return Math.max(10, MenuChrome.compactLineHeight() + 2); }
    private boolean summaryHintFits() {
        return promptButtons(viewportWidth).getFirst().y() - 77 - 8 >= 2 * summaryPitch();
    }
    private boolean nativePrompt(int width) {
        var buttons = promptButtons(width);
        return MenuChrome.compactLineHeight() <= 9 && buttons.stream().allMatch(button -> button.y() == MenuChrome.PROMPT_BUTTON_Y);
    }
    private int summaryCapacity() {
        if (nativePrompt(viewportWidth)) return 8;
        int room = promptButtons(viewportWidth).getFirst().y() - 77 - 8;
        if (summaryHintFits()) room -= summaryPitch();
        return Math.max(1, Math.min(8, room / summaryPitch()));
    }

    private void drawPrompt(int w) {
        if (nativePrompt(w)) {
            var buttons = promptButtons(w);
            List<String> changes = changeSummaryLines();
            MenuChrome.changePrompt(font, w, UiMessages.text("launch.save_question", java.util.Map.of("game", entry.menuLabel)),
                    changes, promptScroll, changes.size() > 8 ? UiMessages.text("launch.review_changes", java.util.Map.of(
                            "key", MenuChrome.verticalKey(lastInput), "count", unsavedCount())) : null,
                    promptOptions(), buttons.stream().mapToInt(PromptButton::x).toArray(),
                    buttons.stream().mapToInt(PromptButton::width).toArray(), promptChoice, ticks);
            return;
        }
        MenuChrome.fill(font, 0, 0, w, SCREEN_H, new float[] {0, 0, 0}, .62f);
        int bw = Math.min(w - 24, 300);
        int bx = (w - bw) / 2;
        MenuChrome.fill(font, bx, 45, bw, 153, MenuChrome.NAVY, .98f);
        MenuChrome.outline(font, bx, 45, bw, 153, MenuChrome.GOLD, 1f, 1);
        String title = pageLabel(UiMessages.text("launch.save_question", java.util.Map.of("game", entry.menuLabel)), bw - 20);
        MenuChrome.label(font, title, (w - MenuChrome.labelWidth(title)) / 2, 55, MenuChrome.GOLD);
        List<String> changes = changeSummaryLines();
        for (int i = 0; i < summaryCapacity() && promptScroll + i < changes.size(); i++)
            MenuChrome.compact(font, pageCompact(changes.get(promptScroll + i), bw - 20), bx + 10, 77 + i * summaryPitch(),
                    i % 2 == 0 ? MenuChrome.TEXT : MenuChrome.CYAN);
        List<PromptButton> buttons = promptButtons(w);
        if (changes.size() > summaryCapacity() && summaryHintFits()) {
            String hint = UiMessages.text("launch.review_changes", java.util.Map.of("key", MenuChrome.verticalKey(lastInput), "count", unsavedCount()));
            MenuChrome.compact(font, pageCompact(hint, bw - 20), bx + 10,
                    buttons.getFirst().y() - MenuChrome.compactLineHeight() - 5, MenuChrome.DIM);
        }
        String[] labels = promptOptions();
        for (int i = 0; i < buttons.size(); i++) {
            PromptButton button = buttons.get(i);
            if (i == promptChoice) MenuChrome.focus(font, button.x(), button.y(), button.width(), button.height(), ticks);
            else MenuChrome.panel(font, button.x(), button.y(), button.width(), button.height());
            float[] color = i == 1 ? MenuChrome.AMBER : MenuChrome.WHITE;
            String label = pageCompact(labels[i], button.width() - 14);
            MenuChrome.compact(font, label, button.x() + (button.width() - MenuChrome.compactWidth(label)) / 2,
                    button.y() + (button.height() - MenuChrome.compactLineHeight()) / 2 + MenuChrome.compactMetrics().above(), color);
        }
    }

    // -------------------------------------------------------------------------
    // Model views
    // -------------------------------------------------------------------------

    private boolean hasSoundtrack() {
        return profile.isVisibleInLaunchPanel(LaunchProfile.Row.SOUNDTRACK, entry);
    }

    private List<Item> items() {
        List<Item> items = new ArrayList<>();
        items.add(Item.BORROW);
        items.add(Item.TEAM);
        items.add(Item.ASPECT);
        items.add(Item.REWIND);
        items.add(Item.DEBUG);
        if (hasSoundtrack()) items.add(Item.SOUNDTRACK);
        if (profile.isVisibleInLaunchPanel(LaunchProfile.Row.KNUCKLES_INTRO, entry)) items.add(Item.KNUCKLES_INTRO);
        if (PlatformRuntime.capabilities().modManager()) items.add(Item.MODS);
        if (!InputHandlerInternalAccess.touchPresentation(lastInput) && unsavedCount() != 0) items.add(Item.SAVE);
        return items;
    }

    private List<Item> focusableItems() {
        return items();
    }

    private Item focusedItem() {
        List<Item> items = focusableItems();
        return items.isEmpty() ? null : items.get(Math.clamp(focusIndex, 0, items.size() - 1));
    }

    private boolean isInheriting(Item item) {
        return switch (item) {
            case REWIND -> profile.rewind().isDefault();
            case DEBUG -> profile.debugTools().isDefault();
            case ASPECT -> "global".equals(profile.aspect());
            default -> false;
        };
    }

    private RowView view(Item item) {
        LaunchProfile.Row row = item.row;
        String value = switch (item) {
            case REWIND -> toggleValue(profile.rewind(), SonicConfiguration.LIVE_REWIND_ENABLED);
            case DEBUG -> toggleValue(profile.debugTools(), SonicConfiguration.DEBUG_VIEW_ENABLED);
            case ASPECT -> "global".equals(profile.aspect()) ? UiMessages.text("launch.use_global_aspect", java.util.Map.of("aspect", globalAspectLabel()))
                    : store.displayValue(profile, row, entry);
            case BORROW -> borrowLabel(profile.crossGameSource());
            case TEAM -> teamLabel(profile);
            default -> store.displayValue(profile, row, entry);
        };
        boolean stock = profile.isStock(row, entry) && (item != Item.TEAM || profile.isStock(LaunchProfile.Row.SIDEKICK, entry));
        return new RowView(item.label(), value, stock,
                store.isNonStandard(profile, row, entry), profile.isExperimental(row));
    }

    private String toggleValue(LaunchToggle toggle, SonicConfiguration allGames) {
        return switch (toggle) {
            case DEFAULT -> UiMessages.text("launch.use_global_toggle", java.util.Map.of("value", onOff(configService.getBoolean(allGames))));
            case ON -> UiMessages.text("launch.ui.on");
            case OFF -> UiMessages.text("launch.ui.off");
        };
    }

    static String borrowLabel(String source) {
        return switch (source) {
            case "s1" -> UiMessages.text("launch.value.sonic_1");
            case "s2" -> UiMessages.text("launch.value.sonic_2");
            case "s3k" -> UiMessages.text("launch.value.sonic_3_k");
            case "scd" -> UiMessages.text("menu.onboarding.sonic_cd");
            case DonationPlan.CUSTOM -> UiMessages.text("settings.value.custom");
            default -> UiMessages.text("launch.ui.off");
        };
    }

    private String teamLabel(LaunchProfile value) {
        if (value.teamChosenOnSaveScreen(entry)) return UiMessages.text("launch.ui.chosen_on_the_save_screen");
        if (value.donations() != null) return value.donations().members().stream()
                .map(m -> characterRowLabel(m.character().persisted()) + " " + MenuChrome.gameBadgeText(m.source().code()))
                .collect(java.util.stream.Collectors.joining(" + "));
        return value.teamCodes().stream().map(this::characterRowLabel)
                .collect(java.util.stream.Collectors.joining(" + "));
    }

    private String globalAspectLabel() {
        return HubSetupChips.aspectLabel(configService.getString(SonicConfiguration.DISPLAY_ASPECT));
    }

    List<String> changeSummaryLines() {
        List<String> changes = new ArrayList<>();
        for (Item item : Item.values()) {
            if (item.row == null) continue;
            String before = item == Item.TEAM ? teamLabel(originalProfile) : store.displayValue(originalProfile, item.row, entry);
            String after = item == Item.TEAM ? teamLabel(profile) : store.displayValue(profile, item.row, entry);
            if (item == Item.TEAM && (originalProfile.donations() != null || profile.donations() != null)) {
                GameId host = GameId.fromCode(entry.gameId);
                DonationTeamEditor.describeChanges(DonationPlan.expand(host, originalProfile),
                        DonationPlan.expand(host, profile), changes);
            }
            if (before.equals(after)) continue;
            changes.add(item.label());
            changes.addAll(com.openggf.graphics.text.HostText.shared().wrap(before + " -> " + after,
                    Math.min(viewportWidth - 24, 300) - 20, com.openggf.graphics.text.TextFace.COMPACT,
                    com.openggf.graphics.text.HostTextContext.current()));
        }
        return changes;
    }

    /** Rows whose draft value differs from the value the panel opened with. */
    int unsavedCount() {
        int count = 0;
        for (LaunchProfile.Row row : LaunchProfile.Row.values()) {
            boolean same = switch (row) {
                case REWIND -> profile.rewind() == originalProfile.rewind();
                case CROSS_GAME -> profile.crossGameSource().equals(originalProfile.crossGameSource());
                case DEBUG_TOOLS -> profile.debugTools() == originalProfile.debugTools();
                case WIDESCREEN -> profile.aspect().equals(originalProfile.aspect());
                case MAIN_CHARACTER -> profile.teamCodes().equals(originalProfile.teamCodes())
                        && Objects.equals(profile.donations(), originalProfile.donations());
                case SIDEKICK -> true; // included in the Team row
                case SOUNDTRACK -> profile.sonic3Music() == originalProfile.sonic3Music();
                case KNUCKLES_INTRO -> profile.knucklesIntro() == originalProfile.knucklesIntro();
            };
            if (!same) count++;
        }
        return count;
    }

    List<RowView> rowViews() {
        List<RowView> views = new ArrayList<>();
        for (Item item : items()) {
            if (item.row != null) views.add(view(item));
        }
        return List.copyOf(views);
    }

    LaunchProfile.Row selectedRowForTest() {
        Item item = focusedItem();
        return item == null ? null : item.row;
    }

    boolean isModsRowFocusedForTest() {
        return focusedItem() == Item.MODS;
    }

    boolean isSaveFocusedForTest() {
        return focusedItem() == Item.SAVE;
    }

    boolean isPromptOpenForTest() {
        return prompt;
    }

    LaunchProfile currentProfileForTest() {
        return profile;
    }

    LaunchProfile currentProfile() {
        return profile;
    }
}
