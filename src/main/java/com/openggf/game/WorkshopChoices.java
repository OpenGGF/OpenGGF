package com.openggf.game;

import com.openggf.control.InputHandler;
import com.openggf.control.MenuInput;
import com.openggf.graphics.PixelFont;
import com.openggf.i18n.UiMessages;

import java.io.IOException;
import java.util.List;

import static com.openggf.game.MenuChrome.*;

/** File, action and confirmation lists use one measured set of targets on the native grid. */
final class WorkshopChoices {
    @FunctionalInterface interface Action { void run() throws IOException; }
    record Choice(String label, Action action) {}
    private static final int VISIBLE = 6;
    private static final int STEP = 24;
    private final String title;
    private final List<Choice> choices;
    private final Action back;
    private int selected;

    WorkshopChoices(String title, List<Choice> rows, Action back) {
        this.title = title;
        this.choices = List.copyOf(rows);
        this.back = back;
    }

    private int first() {
        return Math.clamp(selected - VISIBLE / 2, 0, Math.max(0, choices.size() - VISIBLE));
    }

    void update(InputHandler input, MasterTitlePointer pointer, int width) throws IOException {
        int x = width / 2 - 130;
        boolean clicked = pointer != null && pointer.click();
        if (MenuInput.back(input) || pointer != null && (pointer.backClick()
                || clicked && pointer.over(x, 181, 260, 20))) {
            MenuFeedback.emit(MenuFeedback.Cue.CANCEL);
            back.run();
            return;
        }
        int direction = MenuInput.up(input) ? -1 : MenuInput.down(input) ? 1 : 0;
        int current = selected;
        boolean accept = MenuInput.accept(input);
        if (pointer != null) {
            if (pointer.wheel() != 0) direction = -Integer.signum(pointer.wheel());
            int top = first();
            if (clicked || pointer.moved()) {
                for (int i = top; i < Math.min(top + VISIBLE, choices.size()); i++) {
                    if (pointer.over(x, 35 + STEP * (i - top), 260, 21)) {
                        current = i;
                        accept |= clicked;
                    }
                }
            }
        }
        int next = Math.floorMod(current + direction, choices.size());
        if (next != selected) MenuFeedback.emit(MenuFeedback.Cue.NAVIGATE);
        selected = next;
        if (accept) {
            MenuFeedback.emit(MenuFeedback.Cue.CONFIRM);
            choices.get(selected).action().run();
        }
    }

    void render(PixelFont font, int width, int ticks) {
        int x = width / 2 - 130, top = first();
        header(font, width, MenuStyle.pageText(title, width - 24, 1f, ticks), "");
        for (int i = top; i < Math.min(top + VISIBLE, choices.size()); i++) {
            String text = MenuStyle.pageText(choices.get(i).label(), 248, MenuStyle.COMPACT, ticks);
            button(font, x, 35 + STEP * (i - top), 260, 21, text, i == selected, false, ticks);
        }
        scrollbar(font, x + 265, 35, STEP * VISIBLE - 3, top, VISIBLE, choices.size());
        button(font, x, 181, 260, 20, UiMessages.text("menu.details.back"), false, false, ticks);
    }
}
