package com.openggf.mods.ui;

import com.openggf.control.ButtonPrompts;
import com.openggf.control.ControllerPromptStyle;
import com.openggf.control.InputHandler;
import com.openggf.control.MenuInput;
import com.openggf.control.PhysicalBinding;
import com.openggf.control.PhysicalGamepad;
import com.openggf.control.PhysicalInput;
import com.openggf.control.PhysicalInputEvent;
import com.openggf.game.EngineSettingsScreen;
import com.openggf.game.MenuChrome;
import com.openggf.game.MenuDetailsScreen;
import com.openggf.game.MenuFeedback;
import com.openggf.game.MenuStyle;
import com.openggf.graphics.PixelFont;
import com.openggf.i18n.UiMessages;
import com.openggf.mods.code.OwnedModSettings;
import com.openggf.mods.settings.ModSettingsDraft;
import com.openggf.mods.settings.ModSettingsSchema.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static com.openggf.game.MenuFeedback.Cue.*;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_DELETE;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_DOWN;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_UP;

/** Settings > Mods. Only the owner list shares the engine tab strip. */
public final class ModSettingsMenu implements EngineSettingsScreen.ModTab {
    private enum Page { OWNERS, GROUPS, ROWS, OPTIONS }
    private record Section(File file, Group group) { }

    private final List<OwnedModSettings> owners;
    private final int[] selection = new int[Page.values().length];
    private final int[] scroll = new int[Page.values().length];
    private Page page = Page.OWNERS;
    private List<Section> sections = List.of();
    private ModSettingsDraft draft;
    private MenuDetailsScreen dialog;
    private BindingCapture capture;
    private PhysicalBinding capturedDirection;
    private PhysicalInput physical = PhysicalInput.neutral();
    private InputHandler input;
    private int ticks;
    private int mouseX = Integer.MIN_VALUE, mouseY;

    public static ModSettingsMenu create(List<OwnedModSettings> owners) {
        return owners.isEmpty() ? null : new ModSettingsMenu(owners);
    }

    private ModSettingsMenu(List<OwnedModSettings> owners) { this.owners = List.copyOf(owners); }

    private OwnedModSettings owner() { return owners.get(selection[Page.OWNERS.ordinal()]); }
    private Section section() { return sections.get(selection[Page.GROUPS.ordinal()]); }
    private List<Row> rows() { return section().group().rows(); }
    private Row row() { return rows().get(selection[Page.ROWS.ordinal()]); }
    private List<String> options() { return ((Choice) row().control()).options(); }
    private int selected() { return selection[page.ordinal()]; }
    private int size() {
        return switch (page) {
            case OWNERS -> owners.size();
            case GROUPS -> sections.size();
            case ROWS -> rows().size() + 1;
            case OPTIONS -> options().size();
        };
    }
    private boolean reset() { return page == Page.ROWS && selected() == rows().size(); }

    @Override public boolean insidePage() { return page != Page.OWNERS || dialog != null; }

    @Override
    public Focus update(InputHandler input, MenuInput.Pointer pointer, int width, int top, boolean focused) {
        this.input = input;
        ticks++;
        boolean moved = pointer.x() != mouseX || pointer.y() != mouseY;
        mouseX = pointer.x();
        mouseY = pointer.y();
        if (dialog != null) {
            if (dialog.update(input, pointer)) dialog = null;
            return Focus.UNCHANGED;
        }
        if (page == Page.ROWS) {
            physical = input.capturePhysicalInput();
            if (capturedDirection != null && !directionHeld(capturedDirection)) capturedDirection = null;
            if (capture != null) {
                if (pointer.rightPressed() || capture.finished(physical)) {
                    if (capture.result() != null) {
                        draft.bind(row(), capture.result());
                        if (directionHeld(capture.result())) capturedDirection = capture.result();
                        MenuFeedback.emit(CONFIRM);
                    } else MenuFeedback.emit(CANCEL);
                    capture = null;
                    ticks = 0;
                }
                return Focus.UNCHANGED;
            }
        }
        if (insidePage() && (MenuInput.back(input) || pointer.rightPressed())) {
            back();
            return Focus.UNCHANGED;
        }
        int index = selected();
        boolean click = false;
        int first = first(top);
        if (pointer.inside() && pointer.wheel() != 0) {
            select(Math.clamp(index - pointer.wheel(), 0, size() - 1));
            return Focus.ROWS;
        }
        if (moved || pointer.leftPressed()) {
            for (int i = 0; i < visible(top) && first + i < size(); i++) {
                if (!pointer.over(8, listTop(top) + i * pitch(), width - 22, pitch())) continue;
                select(first + i);
                click = pointer.leftPressed();
                if (!click && !focused) return Focus.ROWS;
                break;
            }
        }
        if (!focused && !click) return Focus.UNCHANGED;
        if (!click && capturedDirection == null && MenuInput.up(input)) {
            if (index == 0 && page == Page.OWNERS) {
                MenuFeedback.emit(NAVIGATE);
                return Focus.TABS;
            }
            select(Math.floorMod(index - 1, size()));
        } else if (!click && capturedDirection == null && MenuInput.down(input)) {
            select((index + 1) % size());
        } else if (MenuInput.details(input)) {
            dialog = new MenuDetailsScreen(title(), String.join("\n", label(selected()), value(selected()), help()));
            MenuFeedback.emit(CONFIRM);
        } else if (page == Page.ROWS && !reset() && row().control() instanceof Binding
                && (input.isPhysicalKeyPressed(GLFW_KEY_DELETE) || clearPad())) {
            boolean pad = !input.isPhysicalKeyPressed(GLFW_KEY_DELETE);
            draft.bind(row(), new PhysicalBinding(pad ? 'B' : 'K', pad ? 0 : -1, -1, 1));
            MenuFeedback.emit(CANCEL);
        } else if (page == Page.ROWS && !reset() && !(row().control() instanceof Binding)
                && (MenuInput.left(input) || MenuInput.right(input))) {
            draft.step(row(), MenuInput.left(input) ? -1 : 1);
            MenuFeedback.emit(NAVIGATE);
        } else if (click || MenuInput.accept(input)) {
            activate(click ? mouseX : -1, width);
        }
        return Focus.ROWS;
    }

    private boolean clearPad() {
        return physical.events().stream().anyMatch(event -> event.kind() == PhysicalInputEvent.Kind.BUTTON
                && event.code() == PhysicalGamepad.BUTTON_LEFT_BUMPER && event.pressed());
    }

    /** A held direction belongs to capture until released, even after the normal repeat delay. */
    private boolean directionHeld(PhysicalBinding binding) {
        return switch (binding.kind()) {
            case 'K' -> (binding.code() == GLFW_KEY_UP || binding.code() == GLFW_KEY_DOWN)
                    && physical.keyDown(binding.code());
            case 'B' -> (binding.code() == PhysicalGamepad.BUTTON_DPAD_UP || binding.code() == PhysicalGamepad.BUTTON_DPAD_DOWN)
                    && physical.buttonDown(binding.device(), binding.code());
            case 'A' -> binding.code() == PhysicalGamepad.AXIS_LEFT_Y
                    && physical.axis(binding.device(), binding.code()) * binding.direction() > .25f;
            default -> false;
        };
    }

    private void select(int index) {
        if (index != selected()) {
            selection[page.ordinal()] = index;
            ticks = 0;
            MenuFeedback.emit(NAVIGATE);
        }
    }

    private void activate(int pointerX, int width) {
        ticks = 0;
        switch (page) {
            case OWNERS -> {
                sections = owner().schema().files().stream()
                        .flatMap(file -> file.groups().stream().map(group -> new Section(file, group))).toList();
                page = Page.GROUPS;
                selection[page.ordinal()] = 0;
            }
            case GROUPS -> {
                try {
                    draft = new ModSettingsDraft(owner().storage(), section().file());
                } catch (IllegalArgumentException invalid) {
                    dialog = new MenuDetailsScreen(title(), UiMessages.text("settings.mods.unreadable"));
                    MenuFeedback.emit(ERROR);
                    return;
                }
                page = Page.ROWS;
                selection[page.ordinal()] = 0;
            }
            case ROWS -> {
                if (reset()) {
                    dialog = question(UiMessages.text("settings.mods.reset_prompt"), List.of(
                            new MenuDetailsScreen.Action(UiMessages.text("settings.mods.reset"), () -> {
                                draft.reset(section().group());
                                dialog = null;
                            }, false)));
                } else switch (row().control()) {
                    case Binding ignored -> capture = new BindingCapture(physical);
                    case Choice ignored -> {
                        page = Page.OPTIONS;
                        selection[page.ordinal()] = options().indexOf(draft.value(row()));
                    }
                    case Toggle ignored -> draft.step(row(), 1);
                    case Slider slider -> {
                        if (pointerX >= width - 138) {
                            double fraction = Math.clamp((pointerX - width + 138) / 64.0, 0, 1);
                            draft.slide(row(), fraction);
                        } else draft.step(row(), 1);
                    }
                }
            }
            case OPTIONS -> {
                draft.step(row(), selected() - options().indexOf(draft.value(row())));
                page = Page.ROWS;
            }
        }
        MenuFeedback.emit(CONFIRM);
    }

    private void back() {
        ticks = 0;
        switch (page) {
            case OWNERS -> throw new IllegalStateException("The parent owns Back on the tab strip");
            case GROUPS -> page = Page.OWNERS;
            case OPTIONS -> page = Page.ROWS;
            case ROWS -> {
                if (!draft.dirty()) leaveRows();
                else dialog = question(UiMessages.text("settings.mods.save_prompt"), List.of(
                        new MenuDetailsScreen.Action(UiMessages.text("settings.screen.save"), this::save, true),
                        new MenuDetailsScreen.Action(UiMessages.text("settings.screen.discard"), this::leaveRows, false)));
            }
        }
        MenuFeedback.emit(CANCEL);
    }

    private MenuDetailsScreen question(String message, List<MenuDetailsScreen.Action> actions) {
        return new MenuDetailsScreen(new MenuDetailsScreen.Content(title(), message,
                UiMessages.text("settings.mods.scope"), MenuDetailsScreen.Tone.INFO,
                List.of(), "", actions, ""));
    }

    private void save() {
        if (draft.save()) leaveRows();
        else {
            dialog = new MenuDetailsScreen(title(), UiMessages.text("settings.screen.save_failed_try_again"));
            MenuFeedback.emit(ERROR);
        }
    }

    private void leaveRows() {
        dialog = null;
        capturedDirection = null;
        draft = null;
        page = Page.GROUPS;
    }

    private String title() {
        return switch (page) {
            case OWNERS -> UiMessages.text("settings.category.mods");
            case GROUPS -> owner().name();
            case ROWS -> owner().text(section().group().label());
            case OPTIONS -> owner().text(row().label());
        };
    }

    private String label(int index) {
        return switch (page) {
            case OWNERS -> owners.get(index).name();
            case GROUPS -> owner().text(sections.get(index).group().label());
            case ROWS -> index == rows().size() ? UiMessages.text("settings.mods.reset")
                    : owner().text(rows().get(index).label());
            case OPTIONS -> owner().choice(row().key(), options().get(index));
        };
    }

    private String value(int index) {
        if (page != Page.ROWS || index == rows().size()) return "";
        Row item = rows().get(index);
        String value = draft.value(item);
        return switch (item.control()) {
            case Toggle ignored -> UiMessages.text(Boolean.parseBoolean(value) ? "settings.value.on" : "settings.value.off");
            case Slider slider -> value + owner().text(slider.unit());
            case Choice ignored -> owner().choice(item.key(), value);
            case Binding ignored -> bindingName(draft.binding(item, false)) + "  /  " + bindingName(draft.binding(item, true));
        };
    }

    private String bindingName(PhysicalBinding binding) {
        if (binding.code() < 0) return UiMessages.text("settings.value.unbound");
        if (binding.kind() == 'K') return ButtonPrompts.keyName(binding.code()).orElse(binding.label());
        var pad = physical.gamepad(binding.device());
        var style = ControllerPromptStyle.forName(pad == null ? "Xbox" : pad.name());
        String name = binding.kind() == 'A' ? style.axis(binding.code(), binding.direction()) : style.button(binding.code());
        return UiMessages.text("settings.mods.pad", Map.of("number", binding.device() + 1, "button", name));
    }

    private String help() {
        return switch (page) {
            case OWNERS -> owner().description();
            case GROUPS -> UiMessages.text("settings.mods.scope");
            case ROWS -> reset() ? UiMessages.text("settings.mods.reset_help")
                    : !row().help().isEmpty() ? owner().text(row().help())
                    : row().control() instanceof Binding ? UiMessages.text("settings.mods.binding_help")
                    : UiMessages.text("settings.screen.changes_stay_in_the_draft_until_saved");
            case OPTIONS -> owner().text(row().help());
        };
    }

    private int listTop(int top) { return page == Page.OWNERS ? top : MenuChrome.HEADER_H + 6; }
    private int pitch() { return Math.max(16, MenuChrome.compactLineHeight() + 6); }
    private int descriptionY() { return MenuChrome.FOOTER_Y - Math.max(38, 2 * MenuChrome.compactLineHeight() + 10); }
    private int visible(int top) { return Math.max(1, (descriptionY() - 4 - listTop(top)) / pitch()); }
    private int first(int top) {
        int visible = visible(top);
        // Hovering a row must not move it away from the pointer.
        int start = Math.clamp(scroll[page.ordinal()], selected() - visible + 1, selected());
        return scroll[page.ordinal()] = Math.clamp(start, 0, Math.max(0, size() - visible));
    }

    @Override
    public void render(PixelFont font, int width, int top, boolean focused) {
        if (dialog != null) { dialog.render(font, width); return; }
        if (page == Page.OWNERS) drawPage(font, width, top, focused);
        else {
            font.beginMegaBatch();
            try { drawPage(font, width, top, focused); }
            finally { font.endMegaBatch(); }
        }
    }

    private void drawPage(PixelFont font, int width, int top, boolean focused) {
        if (page != Page.OWNERS) {
            MenuChrome.background(font, width);
            String count = (selected() + 1) + " / " + size();
            int room = width - 30 - MenuChrome.chipWidth(count);
            MenuChrome.header(font, width, MenuStyle.pageText(title(), room, 1, ticks), count);
        }
        int first = first(top), visible = visible(top);
        int y = listTop(top);
        for (int i = first; i < Math.min(size(), first + visible); i++, y += pitch()) {
            drawRow(font, width, i, y, focused && i == selected());
        }
        if (size() > visible) MenuChrome.scrollbar(font, width - 9, listTop(top), visible * pitch(),
                first, visible, size());

        List<MenuChrome.Hint> hints = new ArrayList<>();
        String description = help();
        if (!focused) {
            description = UiMessages.text("settings.mods.intro");
            hints.add(MenuChrome.leftRight(input, UiMessages.text("settings.screen.tab_caps")));
        } else if (capture != null) {
            description = UiMessages.text("settings.mods.capture", Map.of("button", padStyle().back()));
            hints.add(MenuChrome.hint("Esc", UiMessages.text("settings.screen.cancel_caps")));
            hints.add(MenuChrome.hint(padStyle().back(), UiMessages.text("settings.mods.hold_cancel")));
        } else if (page == Page.ROWS && !reset() && row().control() instanceof Binding) {
            hints.add(MenuChrome.hint(MenuChrome.confirmKey(input), UiMessages.text("settings.screen.rebind_caps")));
            hints.add(MenuChrome.hint(MenuChrome.controller(input) ? padStyle().leftBumper() : "Del",
                    UiMessages.text("settings.mods.clear")));
        } else if (page == Page.ROWS && !reset() && row().control() instanceof Slider) {
            hints.add(MenuChrome.leftRight(input, UiMessages.text("settings.screen.change_caps")));
        } else {
            hints.add(MenuChrome.hint(MenuChrome.confirmKey(input), UiMessages.text("settings.screen.choose_caps")));
        }
        if (capture == null) {
            if (focused) hints.add(MenuChrome.hint(MenuChrome.detailsKey(input), UiMessages.text("settings.screen.details_caps")));
            hints.add(MenuChrome.hint(MenuChrome.backKey(input), page == Page.ROWS && draft.dirty()
                    ? UiMessages.text("settings.screen.save_or_discard_caps") : UiMessages.text("settings.screen.back_caps")));
        }
        MenuChrome.descriptionBox(font, 8, descriptionY(), width - 16, MenuChrome.FOOTER_Y - descriptionY() - 3,
                List.of(description), List.of(MenuChrome.TEXT), ticks);
        MenuChrome.footer(font, width, null, hints, MenuChrome.controller(input), ticks);
    }

    private ControllerPromptStyle padStyle() {
        return ControllerPromptStyle.forMenu(input);
    }

    private void drawRow(PixelFont font, int width, int index, int top, boolean focused) {
        int y = top + (pitch() - MenuChrome.compactLineHeight()) / 2 + MenuChrome.compactMetrics().above();
        if (focused) MenuChrome.focus(font, 8, top, width - 22, pitch(), ticks);
        int right = width - 23;
        if (page == Page.ROWS && index < rows().size()) {
            Row item = rows().get(index);
            String value = focused && capture != null ? UiMessages.text("settings.mods.listening") : value(index);
            String shown = MenuStyle.pageText(value, width / 2, MenuStyle.COMPACT, ticks);
            right -= MenuChrome.compactWidth(shown);
            MenuChrome.compact(font, shown, right, y, focused ? MenuChrome.GOLD : MenuChrome.CYAN);
            right -= 9;
            if (item.control() instanceof Toggle) {
                right -= MenuChrome.TOGGLE_W;
                MenuChrome.toggle(font, right, top + (pitch() - 7) / 2, Boolean.parseBoolean(draft.value(item)), true);
                right -= 6;
            } else if (item.control() instanceof Slider slider) {
                int x = width - 138, mid = top + pitch() / 2;
                if (right > x + 64) {
                    int filled = (int) (64L * ((long) Integer.parseInt(draft.value(item)) - slider.min())
                            / ((long) slider.max() - slider.min()));
                    MenuChrome.fill(font, x, mid, 64, 2, MenuChrome.EDGE);
                    MenuChrome.fill(font, x, mid, filled, 2, MenuChrome.CYAN);
                    MenuChrome.fill(font, x + filled - 1, mid - 3, 3, 8, MenuChrome.GOLD);
                    right = x - 8;
                }
            }
            if (draft.changed(item)) MenuChrome.changedMarker(font, 12, top + pitch() / 2);
        } else if (page == Page.OPTIONS) {
            if (draft.value(row()).equals(options().get(index)))
                MenuChrome.icon(font, MenuChrome.Icon.CHECK, right - 10, top + (pitch() - 10) / 2, MenuChrome.GREEN);
            right -= 14;
        } else if (page != Page.ROWS) {
            MenuChrome.triangle(font, right - 4, top + pitch() / 2 - 3, 4, 'R', MenuChrome.GOLD, 1f);
            right -= 10;
        }
        String name = focused ? MenuStyle.pageText(label(index), right - 19, MenuStyle.COMPACT, ticks)
                : MenuStyle.fit(label(index), right - 19);
        MenuChrome.compact(font, name, 19, y, focused ? MenuChrome.WHITE : MenuChrome.TEXT);
    }
}
