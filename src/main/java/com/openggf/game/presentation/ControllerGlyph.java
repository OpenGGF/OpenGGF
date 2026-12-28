package com.openggf.game.presentation;

import com.openggf.control.InputActionMasks;
import com.openggf.control.PlayerInputState;
import com.openggf.graphics.MenuPixelFont;

/** The promo pad, drawn in the same bottom-centre lane as the other player overlays. */
public final class ControllerGlyph {
    private ControllerGlyph() { }

    public static final int WIDTH = 64;
    public static final int HEIGHT = 36;

    // icon/controller.png stacks two matching 8x renders of the pad, released above held.
    // Cut between adjacent caps so each press replaces its own legend and nothing else.
    // The D-pad cuts follow the inner edges of the four arms to the nearest texel.
    private record Region(float left, float top, float right, float bottom) {
        void draw(MenuPixelFont font, int x, int y, int row) {
            font.drawHudRegion(x + left, y + top, right - left, bottom - top,
                    left / WIDTH, (row + top) / (2 * HEIGHT),
                    right / WIDTH, (row + bottom) / (2 * HEIGHT));
        }
    }

    private static final Region SHELL = new Region(0, 0, WIDTH, HEIGHT);
    // Mega Drive low byte, followed by X, Y and Z.
    private static final Region[] BUTTONS = {
            new Region(12.5f, 11, 17.5f, 16.25f),    // Up
            new Region(12.5f, 21.125f, 17.5f, 27),   // Down
            new Region(7, 16.125f, 12.5f, 21.25f),   // Left
            new Region(17.5f, 16.125f, 23, 21.25f),  // Right
            new Region(43.5f, 16, 50.5f, 24),       // B
            new Region(50.5f, 17, 58, 25),          // C
            new Region(36, 17.5f, 43.5f, 26),       // A
            new Region(26, 18, 34, 21),             // Start
            new Region(37, 11, 43.5f, 17.5f),       // X
            new Region(43.5f, 9, 50.5f, 16),        // Y
            new Region(50.5f, 10, 57, 17),          // Z
    };

    /** Show held controls only. The combined jump bit must never light B. */
    public static void draw(MenuPixelFont font, int x, int y, PlayerInputState pad) {
        int held = (pad.heldMask() & 0x0f) | InputActionMasks.toSixButtonBits(pad.actionHeldMask())
                | (pad.startHeld() ? 0x80 : 0);
        SHELL.draw(font, x, y, 0);
        for (int bit = 0; bit < BUTTONS.length; bit++) {
            if ((held & (1 << bit)) != 0) BUTTONS[bit].draw(font, x, y, HEIGHT);
        }
    }
}
