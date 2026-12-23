package com.openggf.mods.settings;

import com.openggf.control.InputHandler;
import com.openggf.control.MenuInput;
import com.openggf.control.MenuRepeat;
import com.openggf.game.MenuChrome;
import com.openggf.game.MenuContentFrame;
import com.openggf.game.MenuDetailsScreen;
import com.openggf.game.MenuFeedback;
import com.openggf.game.MenuStyle;
import com.openggf.game.ModSettingsHost;
import com.openggf.graphics.MenuPixelFont;
import com.openggf.graphics.PixelFont;
import com.openggf.graphics.text.HostTextContext;
import com.openggf.i18n.UiMessages;
import com.openggf.mods.mutators.MutatorOption;
import com.openggf.mods.mutators.MutatorScope;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import static com.openggf.game.MenuFeedback.Cue.*;

/**
 * Host-owned settings screen for one ordinary mod's validated {@link ModSettingsSchema}.
 *
 * <p>Reuses {@link MenuChrome} controls and {@link MutatorOption} semantics (switches, choices,
 * bounded sliders with held-repeat acceleration), shows when each setting applies, supports
 * controller/keyboard/pointer navigation, details inspection, reset to defaults, and Save /
 * Discard / Keep editing on exit.</p>
 */
public final class ModSettingsScreen implements ModSettingsHost.Editor {
    private static final int ROW_TOP = 36;
    private static final int VISIBLE_ROWS = 8;
    private static final int DESC_Y = 170;
    private static final int DESC_H = 34;
    private static final int SLIDER_W = 85;
    private static final int[][] ACCELERATION_TIERS = { { 8, 10 }, { 30, 100 }, { 60, 1000 } };
    private static final int ACCELERATED_MINIMUM_POSITIONS = 20;

    private record Line(String caption, int index, ModSettingsSchema.Entry entry) { }

    private final ModSettingsCatalog.OwnerEntry owner;
    private final ModSettingsDraft draft;
    private final PixelFont font;
    private final boolean pausedGame;
    private final List<Line> lines;

    private int row;
    private int scroll;
    private int ticks;
    private int focusTicks;
    private int width = 320;
    private boolean saveFocused;
    private boolean resetFocused;
    private boolean choosing;
    private int choiceIndex;
    private boolean resetPrompt;
    private int resetChoice = 1;
    private boolean savePrompt;
    private int promptChoice;
    private int promptScroll;
    private MenuDetailsScreen details;
    private InputHandler lastInput;
    private String flashMessage;
    private int flashTicks;
    private boolean closeRequested;
    private boolean saved;
    private int lastPointerX = Integer.MIN_VALUE;
    private int lastPointerY = Integer.MIN_VALUE;
    private int repeatRowIndex = -1;
    private int repeatDirection;
    private int repeatPulses;
    private int repeatTick = Integer.MIN_VALUE / 2;

    public ModSettingsScreen(ModSettingsCatalog.OwnerEntry owner, PixelFont font, boolean pausedGame) {
        this.owner = Objects.requireNonNull(owner, "owner");
        this.font = font;
        this.pausedGame = pausedGame;
        ModSettingsStore.LoadResult loaded = owner.store().load(owner.schema());
        this.draft = new ModSettingsDraft(owner.schema(), loaded);
        this.lines = buildLines(owner.schema());
    }

    /** Standalone update convenience for direct tests outside {@code EngineSettingsScreen}. */
    public void update(InputHandler input) {
        if (input == null) return;
        MenuContentFrame frame = MenuContentFrame.fit(width);
        update(input, frame.local(MenuInput.pointer(input, frame.surfaceWidth(), MenuChrome.SCREEN_H)), frame.width());
    }

    /** Standalone render convenience for direct tests outside {@code EngineSettingsScreen}. */
    public void renderStandalone(int surfaceWidth) {
        if (font == null) return;
        MenuContentFrame frame = MenuContentFrame.fit(surfaceWidth);
        this.width = frame.width();
        MenuChrome.background(font, frame.surfaceWidth());
        if (font instanceof MenuPixelFont menuFont) {
            menuFont.withHorizontalOffset(frame.left(), () -> render(frame.width()));
        } else {
            render(frame.width());
        }
    }

    @Override
    public void update(InputHandler input, MenuInput.Pointer pointer, int contentWidth) {
        if (input == null || closeRequested) return;
        this.width = Math.max(320, contentWidth);
        ticks++;
        focusTicks++;
        if (flashTicks > 0 && --flashTicks == 0) flashMessage = null;
        lastInput = input;

        if (details != null) {
            if (details.update(input)) details = null;
            return;
        }
        if (resetPrompt) { updateResetPrompt(input, pointer); return; }
        if (savePrompt) { updateSavePrompt(input, pointer); return; }
        if (choosing) { updateChoicePicker(input, pointer); return; }

        if (!MenuInput.back(input) && MenuInput.details(input) && !saveFocused && !resetFocused) {
            details = new MenuDetailsScreen(detailsContent(selectedEntry()));
            MenuFeedback.emit(CONFIRM);
            return;
        }
        if (MenuInput.back(input) || pointer.rightPressed()) {
            requestClose();
            return;
        }
        if (updatePointer(pointer)) return;

        int entryCount = owner.schema().entries().size();
        if (saveFocused) {
            if (MenuInput.accept(input)) {
                if (saveDraft()) closeRequested = true;
            } else if (MenuInput.down(input)) {
                saveFocused = false;
                focusRow(0);
                MenuFeedback.emit(NAVIGATE);
            } else if (MenuInput.up(input)) {
                saveFocused = false;
                resetFocused = true;
                MenuFeedback.emit(NAVIGATE);
            }
            return;
        }
        if (resetFocused) {
            if (MenuInput.accept(input)) {
                openResetPrompt();
            } else if (MenuInput.up(input)) {
                resetFocused = false;
                focusRow(entryCount - 1);
                MenuFeedback.emit(NAVIGATE);
            } else if (MenuInput.down(input)) {
                resetFocused = false;
                if (draft.canSave()) saveFocused = true;
                else focusRow(0);
                MenuFeedback.emit(NAVIGATE);
            }
            return;
        }

        if (MenuInput.up(input)) {
            if (row == 0) {
                if (draft.canSave()) saveFocused = true;
                else resetFocused = true;
            } else {
                focusRow(row - 1);
            }
            MenuFeedback.emit(NAVIGATE);
            return;
        }
        if (MenuInput.down(input)) {
            if (row == entryCount - 1) resetFocused = true;
            else focusRow(row + 1);
            MenuFeedback.emit(NAVIGATE);
            return;
        }

        ModSettingsSchema.Entry current = selectedEntry();
        if (MenuInput.left(input) || MenuInput.right(input)) {
            int dir = MenuInput.left(input) ? -1 : 1;
            int accel = sliderAcceleration(current, dir);
            Object before = draft.value(current.id());
            draft.stepSlider(current.id(), dir, accel);
            if (!Objects.equals(before, draft.value(current.id()))) {
                flashMessage = null;
                MenuFeedback.emit(NAVIGATE);
            }
        } else if (MenuInput.accept(input)) {
            activateEntry(current);
        }
    }

    private void activateEntry(ModSettingsSchema.Entry entry) {
        switch (entry.option()) {
            case MutatorOption.Checkbox ignored -> {
                draft.step(entry.id(), 1);
                flashMessage = null;
                MenuFeedback.emit(CONFIRM);
            }
            case MutatorOption.Choice choice -> {
                choosing = true;
                choiceIndex = Math.max(0, choice.tokens().indexOf(draft.value(entry.id())));
                MenuFeedback.emit(CONFIRM);
            }
            case MutatorOption.IntegerSlider ignored -> {
                Object before = draft.value(entry.id());
                draft.step(entry.id(), 1);
                MenuFeedback.emit(Objects.equals(before, draft.value(entry.id())) ? ERROR : NAVIGATE);
            }
        }
    }

    private boolean updatePointer(MenuInput.Pointer pointer) {
        if (!pointer.inside()) return false;
        boolean moved = pointer.x() != lastPointerX || pointer.y() != lastPointerY;
        lastPointerX = pointer.x();
        lastPointerY = pointer.y();

        int entryCount = owner.schema().entries().size();
        if (pointer.wheel() != 0) {
            int target = Math.clamp(row - pointer.wheel(), 0, entryCount - 1);
            if (target != row || saveFocused || resetFocused) {
                focusRow(target);
                MenuFeedback.emit(NAVIGATE);
            }
            return true;
        }
        if (draft.canSave() && pointer.over(width - saveButtonWidth() - 8, 8, saveButtonWidth(), saveButtonHeight())) {
            if (moved || pointer.leftPressed()) { saveFocused = true; resetFocused = false; }
            if (pointer.leftPressed() && saveDraft()) closeRequested = true;
            return pointer.leftPressed();
        }
        if (pointer.over(width - resetButtonWidth() - 8, resetButtonY(), resetButtonWidth(), resetButtonHeight())) {
            if (moved || pointer.leftPressed()) { resetFocused = true; saveFocused = false; }
            if (pointer.leftPressed()) openResetPrompt();
            return pointer.leftPressed();
        }
        int visible = visibleRows();
        int rh = rowHeight();
        for (int i = 0; i < visible && scroll + i < lines.size(); i++) {
            if (!pointer.over(8, ROW_TOP + i * rh - 1, width - 22, rh)) continue;
            Line line = lines.get(scroll + i);
            if (line.caption() != null) return false;
            if ((moved || pointer.leftPressed()) && (saveFocused || resetFocused || row != line.index())) {
                focusRow(line.index());
                MenuFeedback.emit(NAVIGATE);
            }
            if (pointer.leftPressed()) {
                ModSettingsSchema.Entry entry = line.entry();
                int sliderX = sliderX();
                if (entry.option() instanceof MutatorOption.IntegerSlider && pointer.x() >= sliderX - 4
                        && pointer.x() <= sliderX + SLIDER_W + 4) {
                    draft.setSliderFraction(entry.id(), (pointer.x() - sliderX) / (double) SLIDER_W);
                    MenuFeedback.emit(NAVIGATE);
                    return true;
                }
                activateEntry(entry);
                return true;
            }
            return false;
        }
        return false;
    }

    private int sliderAcceleration(ModSettingsSchema.Entry entry, int direction) {
        boolean repeat = row == repeatRowIndex && direction == repeatDirection
                && ticks - repeatTick <= MenuRepeat.INTERVAL + 1;
        repeatPulses = repeat ? repeatPulses + 1 : 0;
        repeatRowIndex = row;
        repeatDirection = direction;
        repeatTick = ticks;
        if (!(entry.option() instanceof MutatorOption.IntegerSlider slider)) return 1;
        long positions = ((long) slider.maximum() - slider.minimum()) / slider.step() + 1;
        int multiplier = 1;
        for (int[] tier : ACCELERATION_TIERS) {
            if (repeatPulses >= tier[0] && positions / tier[1] >= ACCELERATED_MINIMUM_POSITIONS) {
                multiplier = tier[1];
            }
        }
        return multiplier;
    }

    private void updateChoicePicker(InputHandler input, MenuInput.Pointer pointer) {
        if (MenuInput.back(input) || pointer.rightPressed()) {
            choosing = false;
            MenuFeedback.emit(CANCEL);
            return;
        }
        ModSettingsSchema.Entry entry = selectedEntry();
        MutatorOption.Choice choice = (MutatorOption.Choice) entry.option();
        int count = choice.tokens().size() + 1;
        int pitch = Math.max(18, MenuChrome.labelLineHeight() + 4);
        int visible = Math.max(1, (202 - 40) / pitch);
        int first = Math.clamp(choiceIndex - visible / 2, 0, Math.max(0, count - visible));
        int end = Math.min(count, first + visible);
        boolean accept = MenuInput.accept(input);
        if (pointer.leftPressed() && pointer.over(9, 37, width - 18, (end - first) * pitch)) {
            choiceIndex = first + (pointer.y() - 37) / pitch;
            accept = true;
        } else {
            int previous = choiceIndex;
            if (pointer.inside() && pointer.wheel() != 0) choiceIndex = Math.clamp(choiceIndex - pointer.wheel(), 0, count - 1);
            if (MenuInput.up(input)) choiceIndex = Math.floorMod(choiceIndex - 1, count);
            if (MenuInput.down(input)) choiceIndex = (choiceIndex + 1) % count;
            if (previous != choiceIndex) MenuFeedback.emit(NAVIGATE);
        }
        if (!accept) return;
        if (choiceIndex == choice.tokens().size()) draft.resetOption(entry.id());
        else draft.set(entry.id(), choice.tokens().get(choiceIndex));
        choosing = false;
        flashMessage = null;
        MenuFeedback.emit(CONFIRM);
    }

    private void openResetPrompt() {
        resetPrompt = true;
        resetChoice = 1;
        MenuFeedback.emit(CONFIRM);
    }

    private void updateResetPrompt(InputHandler input, MenuInput.Pointer pointer) {
        if (MenuInput.back(input) || pointer.rightPressed()) {
            resetPrompt = false;
            MenuFeedback.emit(CANCEL);
            return;
        }
        if (MenuInput.left(input) || MenuInput.right(input) || MenuInput.up(input) || MenuInput.down(input)) {
            resetChoice = 1 - resetChoice;
            MenuFeedback.emit(NAVIGATE);
        }
        boolean accept = MenuInput.accept(input);
        for (int i = 0; i < 2; i++) {
            if (pointer.over(resetPromptX(i), resetPromptY(i), resetPromptWidth(i), resetPromptHeight())
                    && pointer.leftPressed()) {
                resetChoice = i;
                accept = true;
            }
        }
        if (!accept) return;
        resetPrompt = false;
        if (resetChoice == 0) {
            draft.resetToDefaults();
            flashMessage = null;
            MenuFeedback.emit(CONFIRM);
        } else {
            MenuFeedback.emit(CANCEL);
        }
    }

    private void requestClose() {
        if (draft.dirty()) {
            savePrompt = true;
            promptChoice = 0;
            promptScroll = 0;
            MenuFeedback.emit(CONFIRM);
        } else {
            MenuFeedback.emit(CANCEL);
            closeRequested = true;
        }
    }

    private void updateSavePrompt(InputHandler input, MenuInput.Pointer pointer) {
        int before = promptChoice;
        if (MenuInput.back(input) || pointer.rightPressed()) {
            savePrompt = false;
            MenuFeedback.emit(CANCEL);
            return;
        }
        if (MenuInput.left(input)) promptChoice = Math.floorMod(promptChoice - 1, 3);
        if (MenuInput.right(input)) promptChoice = (promptChoice + 1) % 3;
        int maxScroll = Math.max(0, changeSummaryLines().size() - summaryCapacity());
        if (MenuInput.up(input)) promptScroll = Math.max(0, promptScroll - 1);
        if (MenuInput.down(input)) promptScroll = Math.min(maxScroll, promptScroll + 1);
        boolean choose = MenuInput.accept(input);
        int[] xs = promptButtonXs();
        boolean moved = pointer.x() != lastPointerX || pointer.y() != lastPointerY;
        lastPointerX = pointer.x();
        lastPointerY = pointer.y();
        for (int i = 0; i < 3; i++) {
            if (!pointer.over(xs[i], promptButtonY(i), promptButtonWidth(i), promptButtonHeight())) continue;
            if (pointer.leftPressed() || moved) promptChoice = i;
            choose |= pointer.leftPressed();
        }
        if (before != promptChoice) MenuFeedback.emit(NAVIGATE);
        if (!choose) return;
        savePrompt = false;
        switch (promptChoice) {
            case 0 -> {
                if (saveDraft()) closeRequested = true;
            }
            case 1 -> {
                MenuFeedback.emit(CANCEL);
                closeRequested = true;
            }
            default -> MenuFeedback.emit(CANCEL);
        }
    }

    private boolean saveDraft() {
        ModSettingsStore.SaveResult result = draft.apply(owner.store());
        if (result.successful()) {
            saved = true;
            flashMessage = null;
            MenuFeedback.emit(CONFIRM);
            return true;
        }
        flash(UiMessages.text("settings.screen.save_failed_try_again"));
        MenuFeedback.emit(ERROR);
        return false;
    }

    private void flash(String message) {
        flashMessage = message;
        flashTicks = 180;
    }

    private void focusRow(int index) {
        saveFocused = false;
        resetFocused = false;
        row = Math.clamp(index, 0, owner.schema().entries().size() - 1);
        int line = lineOf(row);
        int top = line > 0 && lines.get(line - 1).caption() != null ? line - 1 : line;
        if (top < scroll) scroll = top;
        if (line >= scroll + visibleRows()) scroll = line - visibleRows() + 1;
        focusTicks = 0;
    }

    private int lineOf(int entryIndex) {
        for (int i = 0; i < lines.size(); i++) {
            if (lines.get(i).index() == entryIndex) return i;
        }
        throw new IllegalArgumentException("No setting row " + entryIndex);
    }

    private ModSettingsSchema.Entry selectedEntry() {
        List<ModSettingsSchema.Entry> entries = owner.schema().entries();
        return entries.get(Math.clamp(row, 0, entries.size() - 1));
    }

    @Override
    public boolean consumeCloseRequested() {
        boolean result = closeRequested;
        closeRequested = false;
        return result;
    }

    @Override
    public boolean consumeSaved() {
        boolean result = saved;
        saved = false;
        return result;
    }

    /** Current focused setting id; package-private for focused behavioural tests. */
    String selectedIdForTest() { return selectedEntry().id(); }

    /** Current draft; package-private for focused behavioural tests. */
    ModSettingsDraft draftForTest() { return draft; }

    // -------------------------------------------------------------------------
    // Rendering
    // -------------------------------------------------------------------------

    @Override
    public void render(int contentWidth) {
        if (font == null) return;
        this.width = Math.max(320, contentWidth);
        if (details != null) {
            details.render(font, width);
            return;
        }
        if (choosing) {
            renderChoicePicker();
            return;
        }
        font.beginMegaBatch();
        try {
            MenuChrome.background(font, width);
            String title = owner.displayName().toUpperCase(UiMessages.locale());
            int titleRoom = draft.canSave() ? width - saveButtonWidth() - 26 : width - 110;
            MenuChrome.header(font, width, pageLabel(title, Math.max(40, titleRoom)),
                    draft.canSave() ? "" : UiMessages.text("settings.mods.badge_caps"));
            if (draft.canSave()) {
                int saveX = width - saveButtonWidth() - 8;
                if (saveFocused && !savePrompt) MenuChrome.focus(font, saveX, 8, saveButtonWidth(), saveButtonHeight(), focusTicks);
                else MenuChrome.panel(font, saveX, 8, saveButtonWidth(), saveButtonHeight());
                String saveText = draft.dirty()
                        ? UiMessages.text("settings.screen.save_changes_caps")
                        : UiMessages.text("settings.mods.repair_caps");
                MenuChrome.compact(font, pageCompact(saveText, saveButtonWidth() - 14),
                        saveX + 7, 10 + MenuChrome.compactMetrics().above(), MenuChrome.GOLD);
            }
            renderRows();
            int resetX = width - resetButtonWidth() - 8;
            int resetY = resetButtonY();
            if (resetFocused) MenuChrome.focus(font, resetX, resetY, resetButtonWidth(), resetButtonHeight(), focusTicks);
            else MenuChrome.panel(font, resetX, resetY, resetButtonWidth(), resetButtonHeight());
            int resetTextY = MenuStyle.contentY(resetY, resetButtonHeight(), MenuChrome.compactLineHeight())
                    + MenuChrome.compactMetrics().above();
            if (draft.anyNonDefault()) {
                MenuChrome.changedMarker(font, 11, resetY + resetButtonHeight() / 2);
                MenuChrome.compact(font, UiMessages.text("settings.screen.changed_from_default_caps"),
                        18, resetTextY, MenuChrome.DIM);
            }
            MenuChrome.compact(font, pageCompact(UiMessages.text("settings.mods.reset_defaults_caps"),
                    resetButtonWidth() - 14), resetX + 7, resetTextY, MenuChrome.AMBER);
            renderDescription();
            renderFooter();
            if (savePrompt) renderSavePrompt();
            if (resetPrompt) renderResetPrompt();
        } finally {
            font.endMegaBatch();
        }
    }

    private void renderRows() {
        int rh = rowHeight();
        int visible = Math.min(visibleRows(), lines.size() - scroll);
        int above = MenuChrome.compactMetrics().above();
        for (int i = 0; i < visible; i++) {
            Line line = lines.get(scroll + i);
            int y = ROW_TOP + i * rh;
            if (line.caption() != null) {
                MenuChrome.section(font, pageCompact(line.caption().toUpperCase(UiMessages.locale()), width - 34),
                        12, y + 1 + above, width - 34);
                continue;
            }
            int index = line.index();
            ModSettingsSchema.Entry entry = line.entry();
            boolean focused = !saveFocused && !resetFocused && row == index && !savePrompt && !resetPrompt;
            if (focused) MenuChrome.focus(font, 8, y - 1, width - 22, rh, focusTicks);
            boolean nonDefault = draft.nonDefault(entry.id());
            if (nonDefault) MenuChrome.changedMarker(font, 11, y + 3);
            float[] labelColor = focused ? MenuChrome.WHITE : MenuChrome.TEXT;
            float[] valueColor = nonDefault ? MenuChrome.AMBER : MenuChrome.WHITE;
            String label = owner.schema().optionLabel(entry, owner.messages());
            int right = width - 30;
            int valueLeft;

            if (entry.option() instanceof MutatorOption.Checkbox) {
                boolean on = (Boolean) draft.value(entry.id());
                String word = on ? UiMessages.text("mutator.menu.on") : UiMessages.text("mutator.menu.off");
                int wordW = MenuChrome.compactWidth(word);
                int wordX = right - wordW;
                int toggleX = wordX - 5 - MenuChrome.TOGGLE_W;
                MenuChrome.toggle(font, toggleX, y + 1 + above, on, true);
                MenuChrome.compact(font, word, wordX, y + 1 + above, valueColor);
                valueLeft = toggleX;
            } else if (entry.option() instanceof MutatorOption.IntegerSlider slider) {
                int current = (Integer) draft.value(entry.id());
                String text = formatSliderValue(slider, current);
                String shown = MenuChrome.fitCompact(text, 54);
                int textX = right - MenuChrome.compactWidth(shown);
                int trackX = sliderX();
                if (trackX + SLIDER_W + 6 > textX) trackX = textX - SLIDER_W - 6;
                long span = Math.max(1L, (long) slider.maximum() - slider.minimum());
                int fill = (int) Math.round(SLIDER_W * ((long) current - slider.minimum()) / (double) span);
                MenuChrome.fill(font, trackX, y + 4, SLIDER_W, 2, MenuChrome.EDGE);
                MenuChrome.fill(font, trackX, y + 4, fill, 2, MenuChrome.CYAN);
                MenuChrome.fill(font, trackX + fill - 1, y + 1, 3, 8, MenuChrome.GOLD);
                MenuChrome.compact(font, shown, textX, y + 1 + above, valueColor);
                valueLeft = trackX;
            } else {
                String valueText = formatValue(entry, draft.value(entry.id()));
                String shown = focused ? pageCompact(valueText, 110) : MenuChrome.fitCompact(valueText, 110);
                int textX = right - MenuChrome.compactWidth(shown);
                MenuChrome.compact(font, shown, textX, y + 1 + above, valueColor);
                valueLeft = textX;
            }

            if (focused) {
                MenuChrome.triangle(font, valueLeft - 7, y + 2 + above, 3, 'L', MenuChrome.GOLD, 1f);
                MenuChrome.triangle(font, right + 5, y + 2 + above, 3, 'R', MenuChrome.GOLD, 1f);
            }
            int labelRoom = Math.max(24, valueLeft - 18 - 12);
            String shownLabel = focused ? pageCompact(label, labelRoom) : MenuChrome.fitCompact(label, labelRoom);
            MenuChrome.compact(font, shownLabel, 18, y + 1 + above, labelColor);
        }
        if (lines.size() > visibleRows()) {
            MenuChrome.scrollbar(font, width - 12, ROW_TOP - 1, visibleRows() * rh, scroll, visibleRows(), lines.size());
        }
    }

    private void renderDescription() {
        List<String> desc = new ArrayList<>();
        List<float[]> colors = new ArrayList<>();
        if (resetFocused) {
            desc.add(UiMessages.text("settings.mods.reset_help"));
            desc.add(UiMessages.text("settings.screen.you_can_review_the_changes_before_saving"));
            colors.add(MenuChrome.TEXT);
            colors.add(MenuChrome.MUTED);
        } else if (saveFocused) {
            desc.add(draft.dirty()
                    ? UiMessages.text("settings.screen.save_your_changes_and_return_to_the_menu")
                    : UiMessages.text("settings.mods.save_repair_help"));
            colors.add(MenuChrome.TEXT);
        } else {
            ModSettingsSchema.Entry current = selectedEntry();
            String help = owner.schema().optionHelp(current, owner.messages());
            if (!help.isBlank()) {
                List<String> wrapped = MenuStyle.wrap(MenuDetailsScreen.readable(help), width - 28, MenuStyle.COMPACT);
                if (!wrapped.isEmpty()) {
                    desc.add(wrapped.getFirst());
                    colors.add(MenuChrome.TEXT);
                }
            }
            if (flashMessage != null) {
                desc.add(pageCompact(flashMessage, width - 28));
                colors.add(MenuChrome.RED);
            } else if (draft.needsRepair()) {
                String recovery = draft.loadStatus() == ModSettingsStore.LoadStatus.RECOVERED_DEFAULTS
                        ? UiMessages.text("settings.mods.recovered_all_notice")
                        : UiMessages.text("settings.mods.recovered_notice");
                desc.add(pageCompact(recovery, width - 28));
                colors.add(MenuChrome.AMBER);
            } else {
                desc.add(pageCompact(timingText(current.option().editScope()), width - 28));
                colors.add(current.option().editScope() == MutatorScope.LIVE ? MenuChrome.CYAN : MenuChrome.MUTED);
            }
        }
        MenuChrome.descriptionBox(font, 8, descriptionY(), width - 16, descriptionHeight(), desc, colors, focusTicks);
        if (!saveFocused && !resetFocused) {
            ModSettingsSchema.Entry current = selectedEntry();
            String verb = switch (current.option()) {
                case MutatorOption.Checkbox ignored -> UiMessages.text("mutator.menu.toggle");
                case MutatorOption.Choice ignored -> UiMessages.text("settings.screen.choose_caps");
                case MutatorOption.IntegerSlider ignored -> UiMessages.text("mutator.menu.step");
            };
            List<MenuChrome.Hint> hints = List.of(
                    MenuChrome.hint(MenuChrome.confirmKey(lastInput), verb),
                    MenuChrome.hint(MenuChrome.detailsKey(lastInput), UiMessages.text("settings.screen.details_caps")));
            MenuChrome.hints(font, 14, descriptionHintY(), hints, MenuChrome.controller(lastInput), MenuChrome.MUTED);
            String def = UiMessages.text("settings.default_value",
                    Map.of("value", MenuDetailsScreen.readable(formatValue(current, current.option().defaultValue()))));
            def = pageCompact(def, Math.max(0, width - 36 - MenuChrome.hintsWidth(hints)));
            MenuChrome.compact(font, def, width - 14 - MenuChrome.compactWidth(def), descriptionHintY() + 2, MenuChrome.DIM);
        }
    }

    private void renderFooter() {
        String status = flashMessage != null ? flashMessage
                : draft.dirty() ? UiMessages.text("settings.unsaved_count", Map.of("count", draft.changedCount()))
                : draft.needsRepair() ? UiMessages.text("settings.mods.recovered_caps") : null;
        List<MenuChrome.Hint> hints = new ArrayList<>();
        if (saveFocused) {
            hints.add(MenuChrome.hint(MenuChrome.confirmKey(lastInput), UiMessages.text("settings.screen.save_caps")));
        } else if (resetFocused) {
            hints.add(MenuChrome.hint(MenuChrome.confirmKey(lastInput), UiMessages.text("settings.screen.reset_caps")));
        } else {
            hints.add(MenuChrome.leftRight(lastInput, UiMessages.text("settings.screen.change_caps")));
        }
        hints.add(MenuChrome.hint(MenuChrome.backKey(lastInput),
                draft.dirty() ? UiMessages.text("settings.screen.save_or_discard_caps")
                        : UiMessages.text("settings.screen.back_caps")));
        MenuChrome.footer(font, width, status, hints, MenuChrome.controller(lastInput), ticks);
    }

    private void renderChoicePicker() {
        ModSettingsSchema.Entry entry = selectedEntry();
        MutatorOption.Choice choice = (MutatorOption.Choice) entry.option();
        font.beginMegaBatch();
        try {
            MenuChrome.background(font, width);
            MenuChrome.header(font, width,
                    pageLabel(owner.schema().optionLabel(entry, owner.messages()), width - 90),
                    UiMessages.text("settings.screen.choose_caps"));
            List<String> tokens = choice.tokens();
            int count = tokens.size() + 1;
            int pitch = Math.max(18, MenuChrome.labelLineHeight() + 4);
            int visible = Math.max(1, (202 - 40) / pitch);
            int first = Math.clamp(choiceIndex - visible / 2, 0, Math.max(0, count - visible));
            int end = Math.min(count, first + visible);
            for (int i = first; i < end; i++) {
                int top = 37 + (i - first) * pitch;
                int y = top + 3;
                if (choiceIndex == i) MenuChrome.focus(font, 9, top, width - 18, pitch - 2, ticks);
                String label = i == tokens.size()
                        ? UiMessages.text("settings.screen.restore_default")
                        : owner.schema().choiceLabel(entry, tokens.get(i), owner.messages());
                boolean nonDefault = i < tokens.size() && !tokens.get(i).equals(choice.defaultValue());
                boolean current = i < tokens.size() && tokens.get(i).equals(draft.value(entry.id()));
                if (current) MenuChrome.fill(font, 14, y + 3, 3, 3, MenuChrome.CYAN);
                MenuChrome.compact(font, MenuStyle.fit(label, width - 40, MenuStyle.COMPACT),
                        22, y, nonDefault ? MenuChrome.AMBER : MenuChrome.WHITE);
            }
            MenuChrome.footer(font, width, null, List.of(
                    MenuChrome.hint(MenuChrome.confirmKey(lastInput), UiMessages.text("settings.screen.set_caps")),
                    MenuChrome.hint(MenuChrome.backKey(lastInput), UiMessages.text("settings.screen.cancel_caps"))),
                    MenuChrome.controller(lastInput), ticks);
        } finally {
            font.endMegaBatch();
        }
    }

    private void renderResetPrompt() {
        MenuChrome.fill(font, 0, 0, width, MenuChrome.SCREEN_H, new float[] {0, 0, 0}, .65f);
        int bottom = resetPromptY(1) + resetPromptHeight() + 10;
        MenuChrome.fill(font, 12, 66, width - 24, bottom - 66, MenuChrome.NAVY, .97f);
        MenuChrome.outline(font, 12, 66, width - 24, bottom - 66, MenuChrome.GOLD, 1f, 1);
        String title = pageLabel(UiMessages.text("settings.mods.reset_prompt_title"), width - 40);
        MenuChrome.label(font, title, (width - MenuChrome.labelWidth(title)) / 2, 76, MenuChrome.GOLD);
        centred(owner.displayName(), 94, MenuChrome.TEXT);
        centred(UiMessages.text("settings.screen.changes_stay_in_the_draft_until_saved"), 106, MenuChrome.MUTED);
        for (int i = 0; i < 2; i++) {
            int x = resetPromptX(i), y = resetPromptY(i), bw = resetPromptWidth(i);
            if (resetChoice == i) MenuChrome.focus(font, x, y, bw, resetPromptHeight(), ticks);
            else MenuChrome.panel(font, x, y, bw, resetPromptHeight());
            String label = pageCompact(resetPromptLabel(i), bw - 14);
            MenuChrome.compact(font, label, x + (bw - MenuChrome.compactWidth(label)) / 2,
                    y + 2 + MenuChrome.compactMetrics().above(),
                    i == 0 ? MenuChrome.AMBER : resetChoice == i ? MenuChrome.WHITE : MenuChrome.TEXT);
        }
    }

    private void renderSavePrompt() {
        String[] options = promptOptions();
        int[] widths = new int[3];
        for (int i = 0; i < 3; i++) widths[i] = promptButtonWidth(i);
        List<String> summaries = changeSummaryLines();
        String more = summaries.size() > 8
                ? UiMessages.text("settings.review_changes", Map.of(
                        "key", MenuChrome.verticalKey(lastInput), "count", draft.changedCount()))
                : null;
        MenuChrome.changePrompt(font, width, UiMessages.text("settings.screen.save_settings_caps"),
                summaries, promptScroll, more, options, promptButtonXs(), widths, promptChoice, ticks);
    }

    private MenuDetailsScreen.Content detailsContent(ModSettingsSchema.Entry entry) {
        String label = owner.schema().optionLabel(entry, owner.messages());
        String help = owner.schema().optionHelp(entry, owner.messages());
        List<MenuDetailsScreen.Row> rows = new ArrayList<>();
        rows.add(new MenuDetailsScreen.Row(UiMessages.text("settings.screen.current"),
                formatValue(entry, draft.value(entry.id()))));
        rows.add(new MenuDetailsScreen.Row(UiMessages.text("settings.screen.default"),
                formatValue(entry, entry.option().defaultValue())));
        rows.add(new MenuDetailsScreen.Row(UiMessages.text("settings.screen.applies"),
                timingText(entry.option().editScope())));
        rows.add(new MenuDetailsScreen.Row(UiMessages.text("settings.mods.details_mod"),
                owner.displayName() + " (" + owner.ownerId() + ")"));
        rows.add(new MenuDetailsScreen.Row(UiMessages.text("settings.mods.details_key"), entry.id()));
        List<MenuDetailsScreen.Section> sections = List.of(new MenuDetailsScreen.Section("", rows, false));
        return new MenuDetailsScreen.Content(label, "", help, MenuDetailsScreen.Tone.INFO,
                sections, "", List.of(), "");
    }

    private String timingText(MutatorScope scope) {
        return switch (scope) {
            case LIVE -> pausedGame ? UiMessages.text("settings.mods.applies_live_paused")
                    : UiMessages.text("settings.mods.applies_live");
            case LOAD -> UiMessages.text("settings.mods.applies_load");
            case LAUNCH -> UiMessages.text("settings.mods.applies_launch");
        };
    }

    private String formatValue(ModSettingsSchema.Entry entry, Object value) {
        return switch (entry.option()) {
            case MutatorOption.Checkbox ignored -> (Boolean) value
                    ? UiMessages.text("mutator.menu.on") : UiMessages.text("mutator.menu.off");
            case MutatorOption.Choice ignored -> owner.schema().choiceLabel(entry, (String) value, owner.messages());
            case MutatorOption.IntegerSlider slider -> formatSliderValue(slider, (Integer) value);
        };
    }

    private static String formatSliderValue(MutatorOption.IntegerSlider slider, int value) {
        return slider.unit().isEmpty() ? Integer.toString(value) : value + slider.unit();
    }

    private List<String> changeSummaryLines() {
        List<String> result = new ArrayList<>();
        for (ModSettingsDraft.Change change : draft.changes()) {
            ModSettingsSchema.Entry entry = owner.schema().entry(change.id());
            result.add(owner.schema().optionLabel(entry, owner.messages()));
            result.add(formatValue(entry, change.before()) + " -> " + formatValue(entry, change.after()));
        }
        return result;
    }

    private static List<Line> buildLines(ModSettingsSchema schema) {
        List<Line> result = new ArrayList<>();
        String currentGroup = "";
        List<ModSettingsSchema.Entry> entries = schema.entries();
        for (int i = 0; i < entries.size(); i++) {
            ModSettingsSchema.Entry entry = entries.get(i);
            if (!entry.group().isEmpty() && !entry.group().equals(currentGroup)) {
                result.add(new Line(entry.group(), -1, null));
                currentGroup = entry.group();
            } else if (entry.group().isEmpty()) {
                currentGroup = "";
            }
            result.add(new Line(null, i, entry));
        }
        return List.copyOf(result);
    }

    private static String[] promptOptions() {
        return new String[] {
                UiMessages.text("settings.screen.save"),
                UiMessages.text("settings.screen.discard"),
                UiMessages.text("settings.screen.keep_editing")
        };
    }

    private int sliderX() { return width - 160; }
    private int rowHeight() { return Math.max(13, MenuChrome.compactLineHeight() + 3); }
    private int visibleRows() { return Math.max(1, Math.min(VISIBLE_ROWS, (resetButtonY() - (ROW_TOP - 1)) / rowHeight())); }
    private int saveButtonWidth() {
        String label = draft.dirty() ? UiMessages.text("settings.screen.save_changes_caps")
                : UiMessages.text("settings.mods.repair_caps");
        return Math.min(width - 32, Math.max(104, MenuChrome.compactWidth(label) + 14));
    }
    private int saveButtonHeight() { return Math.max(17, MenuChrome.compactLineHeight() + 4); }
    private int resetButtonWidth() {
        return Math.min(width - 32, Math.max(88, MenuChrome.compactWidth(UiMessages.text("settings.mods.reset_defaults_caps")) + 14));
    }
    private int resetButtonHeight() { return Math.max(12, MenuChrome.compactLineHeight() + 4); }
    private static int descriptionHeight() { return Math.max(DESC_H, 2 * MenuChrome.compactLineHeight() + 6); }
    private static int descriptionY() { return Math.min(DESC_Y, MenuChrome.FOOTER_Y - 1 - descriptionHeight()); }
    private static int descriptionHintY() {
        if (MenuChrome.compactLineHeight() <= 10) return DESC_Y + 22;
        var metrics = MenuChrome.compactMetrics();
        return descriptionY() + descriptionHeight() - 3 - metrics.cellHeight() - metrics.below();
    }
    private int resetButtonY() { return descriptionY() - resetButtonHeight() - 3; }

    private String resetPromptLabel(int i) {
        return i == 0 ? UiMessages.text("settings.mods.reset_confirm") : UiMessages.text("settings.screen.cancel");
    }
    private int resetPromptWidth(int i) { return Math.max(92, MenuChrome.compactWidth(resetPromptLabel(i)) + 16); }
    private int resetPromptHeight() { return Math.max(17, MenuChrome.compactLineHeight() + 4); }
    private int resetPromptX(int i) {
        return (width - resetPromptWidth(0) - resetPromptWidth(1) - 8) / 2
                + (i == 0 ? 0 : resetPromptWidth(0) + 8);
    }
    private int resetPromptY(int i) { return 130; }

    private int promptButtonWidth(int i) { return MenuChrome.compactWidth(promptOptions()[i]) + 24; }
    private int promptButtonHeight() { return MenuChrome.PROMPT_BUTTON_H; }
    private int promptButtonY(int i) { return MenuChrome.PROMPT_BUTTON_Y; }
    private int[] promptButtonXs() {
        int total = 16;
        for (int i = 0; i < 3; i++) total += promptButtonWidth(i);
        int x = (width - total) / 2;
        int[] xs = new int[3];
        for (int i = 0; i < 3; i++) {
            xs[i] = x;
            x += promptButtonWidth(i) + 8;
        }
        return xs;
    }
    private int summaryCapacity() { return 8; }

    private void centred(String text, int y, float[] color) {
        String shown = pageCompact(text, width - 40);
        MenuChrome.compact(font, shown, (width - MenuChrome.compactWidth(shown)) / 2, y, color);
    }

    private String pageCompact(String value, int pixels) {
        return MenuStyle.pageText(HostTextContext.current(), value, Math.max(1, pixels), MenuStyle.COMPACT, ticks);
    }

    private String pageLabel(String value, int pixels) {
        return MenuStyle.pageText(HostTextContext.current(), value, Math.max(1, pixels), 1f, ticks);
    }
}
