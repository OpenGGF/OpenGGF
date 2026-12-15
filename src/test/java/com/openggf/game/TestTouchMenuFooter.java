package com.openggf.game;

import com.openggf.control.InputHandler;
import com.openggf.control.InputHandlerInternalAccess;
import com.openggf.control.MenuInput;
import com.openggf.control.TouchMenuPointer;
import com.openggf.graphics.PixelFont;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

import static com.openggf.platform.HostWindow.TouchAction.DOWN;
import static com.openggf.platform.HostWindow.TouchAction.UP;
import static org.junit.jupiter.api.Assertions.*;
import static org.lwjgl.glfw.GLFW.*;

class TestTouchMenuFooter {
    private record Label(String text, int x, int y) { }

    private static final List<MenuChrome.Hint> HINTS = List.of(MenuChrome.leftRight("GAME"),
            MenuChrome.hint("Enter", "START"), MenuChrome.hint("F1", "HELP"), MenuChrome.hint("Esc", "BACK"));

    @Test
    void eachDrawnLabelRoutesToItsMenuActionWithoutAGameplayEdge() {
        var input = new InputHandler();
        var footer = new TouchMenuFooter();
        var labels = draw(footer, input);
        assertEquals(List.of("GAME", "START", "HELP", "BACK"), labels.stream().map(Label::text).toList());

        checkTap(input, footer, labels.get(0), -4, MenuInput::left);
        checkTap(input, footer, labels.get(0), 24, MenuInput::right);
        checkTap(input, footer, labels.get(1), 4, MenuInput::accept);
        checkTap(input, footer, labels.get(2), 4, MenuInput::details);
        checkTap(input, footer, labels.get(3), 4, MenuInput::back);
    }

    @Test
    void crowdedFooterKeepsTheSameActionsUnderEachFinger() {
        var hints = List.of(MenuChrome.leftRight("PREVIOUS OR NEXT"), MenuChrome.hint("Enter", "OPEN RECORDING"),
                MenuChrome.hint("F1", "MORE INFORMATION"), MenuChrome.hint("Esc", "BACK"));
        var first = MenuChrome.touchFooterLayout(320, "3 RECORDINGS", hints, 0);
        var later = MenuChrome.touchFooterLayout(320, "3 RECORDINGS", hints, 150);
        assertEquals(hints.size(), first.targets().size());
        for (var target : first.targets()) {
            var same = later.targets().get(target.index());
            assertEquals(target.hint().key(), same.hint().key());
            assertEquals(target.x(), same.x());
            assertEquals(target.width(), same.width());
        }
    }

    @Test
    void keyboardPromptsReturnAndTheFirstTapOnAKeyCapStillWorks() {
        var input = new InputHandler();
        var footer = new TouchMenuFooter();
        draw(footer, input);
        input.handleKeyEvent(GLFW_KEY_F2, GLFW_PRESS);
        var labels = new ArrayList<Label>();
        footer.draw(input, () -> MenuChrome.footer(font(labels), 320, null, HINTS, false));
        assertTrue(labels.stream().anyMatch(label -> label.text().equals("ENTER")));
        assertTrue(labels.stream().anyMatch(label -> label.text().equals("ESC")));
        var enter = labels.stream().filter(label -> label.text().equals("ENTER")).findFirst().orElseThrow();
        InputHandlerInternalAccess.noteTouch(input);
        checkTap(input, footer, enter, 4, MenuInput::accept);
        assertFalse(draw(footer, input).stream().anyMatch(label -> label.text().equals("ENTER")));
    }

    private static List<Label> draw(TouchMenuFooter footer, InputHandler input) {
        var labels = new ArrayList<Label>();
        InputHandlerInternalAccess.noteTouch(input);
        footer.draw(input, () -> MenuChrome.footer(font(labels), 320, null, HINTS, false));
        return labels;
    }

    private static void checkTap(InputHandler input, TouchMenuFooter footer, Label label, int dx,
                                 Predicate<InputHandler> action) {
        var pointer = new TouchMenuPointer();
        int x = label.x() + dx + 40; // A centred 320-unit page in the 400-unit menu.
        int y = label.y();
        pointer.touch(input, 1, DOWN, x, y, 1);
        pointer.touch(input, 1, UP, x, y, 1, () -> footer.tap(input, 400, x, y));
        assertTrue(action.test(input), label.text() + " at " + x);
        assertFalse(input.isMouseButtonPressed(GLFW_MOUSE_BUTTON_LEFT));
        input.refreshLogicalSnapshot();
        assertFalse(input.logical().player1().startPressed());
        input.update();
        assertFalse(action.test(input), "A touch action is a one-pass edge.");
    }

    private static PixelFont font(List<Label> labels) {
        return new PixelFont() {
            @Override
            public void drawText(String text, int x, int y, float scale, float r, float g, float b, float a) {
                labels.add(new Label(text, x, y));
            }
        };
    }
}
