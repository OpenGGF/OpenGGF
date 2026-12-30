package com.openggf.game;

import com.openggf.configuration.GlfwKeyNameResolver;
import com.openggf.control.InputHandler;
import com.openggf.control.InputHandlerInternalAccess;

import java.util.List;

/** Footer targets from the menu picture currently on screen. */
public final class TouchMenuFooter {
    private static final ThreadLocal<TouchMenuFooter> DRAWING = new ThreadLocal<>();

    private record Picture(int width, List<MenuChrome.FooterTarget> targets, List<String> keys) { }

    private Picture picture;
    private InputHandler input;

    public void draw(InputHandler input, Runnable draw) {
        this.input = input;
        picture = null;
        DRAWING.set(this);
        try {
            draw.run();
        } finally {
            DRAWING.remove();
            this.input = null;
        }
    }

    static boolean labelsOnly() {
        var footer = DRAWING.get();
        return footer != null && InputHandlerInternalAccess.touchPresentation(footer.input);
    }

    static void record(int width, List<MenuChrome.FooterTarget> targets) {
        var footer = DRAWING.get();
        if (footer != null) footer.picture = new Picture(width, targets, targets.stream()
                .map(target -> InputHandlerInternalAccess.keyboardMenuLabel(footer.input, target.hint().key()))
                .toList());
    }

    /** Menus with authored mouse actions already consume these same layout targets. */
    public static void pointerOwned() {
        var footer = DRAWING.get();
        if (footer != null) footer.picture = null;
    }

    public void clear() { picture = null; }

    public boolean tap(InputHandler input, int screenWidth, int x, int y) {
        if (picture == null || input.hasLogicalOverride()) return false;
        int localX = x - Math.max(0, (screenWidth - picture.width()) / 2);
        var point = new MasterTitlePointer(localX, y, false, true, false, 0);
        for (int i = 0; i < picture.targets().size(); i++) {
            var target = picture.targets().get(i);
            if (!target.contains(point)) continue;
            int key = keyFor(picture.keys().get(i), localX < target.directionSplit());
            if (key < 0) return false;
            InputHandlerInternalAccess.touchMenuPress(input, key);
            return true;
        }
        return false;
    }

    static int keyFor(String cap, boolean firstHalf) {
        String key = switch (cap) {
            case "←→", "Left/Right", "D-Pad L/R" -> firstHalf ? "LEFT" : "RIGHT";
            case "↑↓", "D-Pad U/D", "Arrows" -> firstHalf ? "UP" : "DOWN";
            case "Esc" -> "ESCAPE";
            case "Bksp" -> "BACKSPACE";
            case "/" -> "SLASH";
            default -> cap;
        };
        return GlfwKeyNameResolver.resolve(key).orElse(-1);
    }
}
