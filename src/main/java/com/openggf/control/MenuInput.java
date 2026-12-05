package com.openggf.control;

import com.openggf.sprites.playable.AbstractPlayableSprite;

import static org.lwjgl.glfw.GLFW.*;

/** Shared menu controls and hints, selected by the last intentional physical input. */
@com.openggf.game.ModApi
public final class MenuInput {
    private MenuInput() {
    }

    /**
     * Logical-screen pointer, button edges and this pass's wheel notches (positive = away from
     * the user) for module menus. No window means no pointer.
     */
    @com.openggf.game.ModApi
    public record Pointer(int x, int y, boolean inside, boolean leftPressed, boolean rightPressed, int wheel) {
        public static Pointer none() { return new Pointer(-1, -1, false, false, false, 0); }
        public boolean over(int left, int top, int width, int height) {
            return inside && width > 0 && height > 0 && x >= left && y >= top
                    && (long) x < (long) left + width && (long) y < (long) top + height;
        }
    }

    /**
     * Maps physical mouse input through the same letterboxed viewport as mod scenes.
     * Logical movie/trace overrides suppress the pointer, preserving replay authority.
     * Hover, click and wheel policy remain with the menu; calling this does not consume input.
     */
    public static Pointer pointer(InputHandler input, int width, int height) {
        return com.openggf.MenuPointerRuntime.pointer(input, width, height);
    }

    /** GLFW text input is consumed only by an active editor, never gameplay bindings. */
    public static void handleCharEvent(InputHandler input, int codepoint) {
        input.appendMenuCodepoint(codepoint);
    }

    public static String consumeText(InputHandler input) { return input.consumeMenuText(); }
    public static boolean textKeyRepeated(InputHandler input, int key) {
        return key >= 0 && key < input.keys.length
                && input.menuRepeat.pulse(key + 1024, input.menuFrame, input.keys[key] && !input.textInput.hidesKey(key), input.isRawKeyPressed(key));
    }
    public static boolean details(InputHandler input) {
        return input.touchMenuKeyPressed(GLFW_KEY_F1) || input.isRawKeyPressed(GLFW_KEY_F1) || input.menuDetailsPressed();
    }
    public static boolean textDetails(InputHandler input) { return details(input); }
    public static boolean textKeyPressed(InputHandler input, int key) { return input.isRawKeyPressed(key); }
    public static boolean textBack(InputHandler input) {
        return input.hostBackPressed() || input.touchMenuKeyPressed(GLFW_KEY_ESCAPE) || input.isRawKeyPressed(GLFW_KEY_ESCAPE) || input.physicalMenuGamepad().menuBack();
    }
    public static boolean textAccept(InputHandler input) {
        PlayerInputState pad = input.physicalMenuGamepad().player1();
        return !textBack(input) && (input.touchMenuKeyPressed(GLFW_KEY_ENTER) || input.isRawKeyPressed(GLFW_KEY_ENTER)
                || input.isRawKeyPressed(GLFW_KEY_KP_ENTER) || pad.startPressed()
                || (pad.actionPressedMask() & (InputActionMasks.ACTION_A | InputActionMasks.ACTION_B)) != 0);
    }
    public static boolean textLeft(InputHandler input) {
        return direction(input, GLFW_KEY_LEFT, AbstractPlayableSprite.INPUT_LEFT, input.physicalMenuGamepad(), true);
    }
    public static boolean textRight(InputHandler input) {
        return direction(input, GLFW_KEY_RIGHT, AbstractPlayableSprite.INPUT_RIGHT, input.physicalMenuGamepad(), true);
    }
    public static boolean textUp(InputHandler input) {
        return direction(input, GLFW_KEY_UP, AbstractPlayableSprite.INPUT_UP, input.physicalMenuGamepad(), true);
    }
    public static boolean textDown(InputHandler input) {
        return direction(input, GLFW_KEY_DOWN, AbstractPlayableSprite.INPUT_DOWN, input.physicalMenuGamepad(), true);
    }

    public static boolean controller(InputHandler input) {
        return input.usesControllerPresentation();
    }

    public static String confirmLabel(InputHandler input) {
        return controller(input) ? input.menuControllerStyle().confirm() : "Enter";
    }

    public static String backLabel(InputHandler input) {
        return controller(input) ? input.menuControllerStyle().back() : "Esc";
    }

    public static String directionLabel(InputHandler input) {
        return controller(input) ? "D-Pad" : "Arrows";
    }

    public static String horizontalLabel(InputHandler input) {
        return controller(input) ? "D-Pad L/R" : "Left/Right";
    }

    /** Back takes precedence if the same frame also contains a confirm edge. */
    public static boolean accept(InputHandler input) {
        return !back(input) && (input.menuKeyPressed(GLFW_KEY_ENTER)
                || input.menuKeyPressed(GLFW_KEY_KP_ENTER)
                || mappedAccept(input));
    }

    public static boolean back(InputHandler input) {
        return input.hostBackPressed() || input.menuKeyPressed(GLFW_KEY_ESCAPE) || mapped(input).menuBack();
    }

    public static boolean up(InputHandler input) {
        return direction(input, GLFW_KEY_UP, AbstractPlayableSprite.INPUT_UP, mapped(input), false);
    }

    public static boolean down(InputHandler input) {
        return direction(input, GLFW_KEY_DOWN, AbstractPlayableSprite.INPUT_DOWN, mapped(input), false);
    }

    public static boolean left(InputHandler input) {
        return direction(input, GLFW_KEY_LEFT, AbstractPlayableSprite.INPUT_LEFT, mapped(input), false);
    }

    public static boolean right(InputHandler input) {
        return direction(input, GLFW_KEY_RIGHT, AbstractPlayableSprite.INPUT_RIGHT, mapped(input), false);
    }

    public static String detailsLabel(InputHandler input) {
        return controller(input) ? input.menuControllerStyle().details() : "F1";
    }

    private static boolean direction(InputHandler input, int key, int mask, LogicalInputSnapshot snapshot, boolean text) {
        boolean held = text ? input.keys[key] && !input.textInput.hidesKey(key) : input.menuKeyDown(key);
        boolean pressed = text ? input.isRawKeyPressed(key) : input.menuKeyPressed(key);
        return input.menuRepeat.pulse(text ? key + 1024 : key, input.menuFrame,
                held || (snapshot.player1().heldMask() & mask) != 0,
                pressed || (snapshot.player1().pressedMask() & mask) != 0);
    }

    private static boolean mappedAccept(InputHandler input) {
        PlayerInputState player = mapped(input).player1();
        return (player.actionPressedMask() & (InputActionMasks.ACTION_A | InputActionMasks.ACTION_B)) != 0
                || player.startPressed();
    }

    private static boolean rawHeld(InputHandler input, int key) { return input.menuKeyDown(key); }

    private static LogicalInputSnapshot mapped(InputHandler input) {
        // Fixed menu keys own this frame's keyboard intent. Their gameplay bindings
        // may point elsewhere (Enter -> C, Left -> Right), so retain only the pad
        // contribution alongside them. In particular a simultaneous physical B still
        // takes precedence over keyboard Enter. Replay overrides remain authoritative.
        boolean fixed = rawHeld(input, GLFW_KEY_ENTER) || rawHeld(input, GLFW_KEY_KP_ENTER)
                || rawHeld(input, GLFW_KEY_ESCAPE) || rawHeld(input, GLFW_KEY_UP)
                || rawHeld(input, GLFW_KEY_DOWN) || rawHeld(input, GLFW_KEY_LEFT)
                || rawHeld(input, GLFW_KEY_RIGHT);
        return fixed ? input.menuWithoutMappedKeyboard() : input.logical();
    }

}
