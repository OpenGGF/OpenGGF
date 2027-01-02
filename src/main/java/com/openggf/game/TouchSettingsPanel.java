package com.openggf.game;

import com.openggf.control.GamepadStateSource;
import com.openggf.control.InputHandler;
import com.openggf.control.MenuInput;
import com.openggf.control.TouchControlContext;
import com.openggf.control.TouchControls;
import com.openggf.control.TouchControls.Disc;
import com.openggf.control.TouchControls.Layout;
import com.openggf.control.TouchLayout.Screen;
import com.openggf.control.TouchStageControls;
import com.openggf.game.TouchEditorTools.Visibility;
import com.openggf.graphics.OrthoMatrix;
import com.openggf.graphics.PixelFontTextRenderer;
import com.openggf.platform.HostWindow.TouchAction;
import com.openggf.platform.PlatformHost;
import com.openggf.platform.TouchPreferences;
import com.openggf.platform.TouchProfile;
import com.openggf.platform.TouchProfile.Button;
import com.openggf.platform.TouchProfile.Look;
import com.openggf.platform.TouchProfile.Preset;

import java.util.ArrayDeque;

import static com.openggf.control.TouchControlContext.*;
import static com.openggf.game.TouchSettingsPanel.Action.*;
import static com.openggf.platform.TouchProfile.Button.*;

/** Full-surface touch editor shared by the shelf and paused Settings. No preview input reaches the game. */
public final class TouchSettingsPanel {
    enum Action {
        TOOLS, TRY, MOVE, STYLE, PRESETS, BUTTONS, SINGLE, SIX, DEBUG, NEXT, SMALLER, BIGGER,
        LEFT, UP, DOWN, RIGHT, RESET, RESET_ALL, PAD, LOOK, OPACITY, VIBRATION,
        ORIGINAL, MIRROR, MOBILE, LARGE, CANCEL, UNDO, DONE
    }

    private static final Button[] CONTROLS = Button.values();
    private static final TouchControlContext[] MODES = {GAMEPLAY, SIX_BUTTON_GAMEPLAY, DEBUG_GAMEPLAY};
    private final TouchControls preview = new TouchControls(GamepadStateSource.noop());
    private final TouchControlsRenderer renderer = new TouchControlsRenderer();
    private final TouchEditorTools tools = new TouchEditorTools();
    private final float[] projection = new float[16];
    private final PlatformHost host;
    private final ArrayDeque<TouchPreferences> undo = new ArrayDeque<>();
    private TouchPreferences draft;
    private Screen screen;
    private Layout layout;
    private TouchControlContext mode = GAMEPLAY;
    private Button selected = MOVEMENT;
    private Action tab = MOVE;
    private Action focus = MOVE;
    private Action pressed;
    private boolean controllerFocus;
    private int captionTicks;
    private int owner = -1, pausePointer = -1;
    private double startX, startY;
    private Disc origin;
    private TouchPreferences beforeDrag;
    private Visibility visibility = Visibility.AUTO;
    private boolean trying, close, overlap, error;

    TouchSettingsPanel(PlatformHost host) {
        this.host = host;
        draft = host.touchPreferences();
    }

    public void surface(Screen next) {
        if (next.equals(screen)) return;
        cancelContacts();
        screen = next;
        refit();
    }

    private void refit() {
        layout = screen.fit(mode, true, draft);
        if (layout == null) return;
        preview.context(mode);
        if (!present(layout.button(selected))) selected = MOVEMENT;
        overlap = layout.overlaps();
        if (!draft.profile().equals(TouchProfile.AUTO)) {
            for (var other : MODES) {
                if (mode != other && screen.fit(other, true, draft).overlaps()) overlap = true;
            }
        }
        if (beforeDrag == null) arrangeTools();
    }

    private void arrangeTools() {
        tools.arrange(screen, layout, draft, tab, trying, visibility, mode);
        if (tools.hidden()) focus = TOOLS;
        else if (focus == TOOLS) focus = tab;
    }

    private static boolean present(Disc disc) {
        return disc != null && disc.radius() > 0;
    }

    public void cancelContacts() {
        if (beforeDrag != null) {
            draft = beforeDrag;
            beforeDrag = null;
            refit();
        }
        origin = null;
        pressed = null;
        owner = pausePointer = -1;
        preview.cancel();
    }

    public void touch(int pointer, TouchAction action, double x, double y) {
        if (action == TouchAction.CANCEL) { cancelContacts(); return; }
        if (layout == null || close) return;
        if (action == TouchAction.DOWN) {
            controllerFocus = false;
            captionTicks = 0;
            Action hit = tools.hit(x, y);
            if (owner < 0 && hit != null) {
                owner = pointer;
                pressed = hit;
                return;
            }
        }
        if (trying && pointer != owner) {
            if (action == TouchAction.DOWN && layout.secondaryAt(x, y) && pausePointer < 0) pausePointer = pointer;
            if (pointer == pausePointer) {
                preview.secondaryPressed(action != TouchAction.UP && layout.secondaryAt(x, y));
                if (action == TouchAction.UP) pausePointer = -1;
            } else {
                preview.touch(pointer, action, layout, x, y, mode.floating());
            }
            return;
        }
        if (action == TouchAction.DOWN && owner < 0) {
            if (!tools.hidden() && tools.inside(x, y)) return;
            Button nearest = null;
            double distance = Double.MAX_VALUE;
            for (Button button : CONTROLS) {
                Disc d = layout.button(button);
                if (!present(d)) continue;
                double delta = Math.hypot(x - d.x(), y - d.y());
                if (delta <= d.radius() + layout.hitPadding() && delta < distance) {
                    distance = delta;
                    nearest = button;
                }
            }
            if (nearest == null) {
                if (visibility == Visibility.OPEN) {
                    visibility = Visibility.AUTO;
                    arrangeTools();
                }
                return;
            }
            selected = nearest;
            owner = pointer;
            origin = layout.button(selected);
            startX = x;
            startY = y;
            tab = MOVE;
            focus = MOVE;
            arrangeTools();
        }
        if (pointer != owner) return;
        if (origin != null && (beforeDrag != null || Math.hypot(x - startX, y - startY) > screen.mm())) {
            if (beforeDrag == null) beforeDrag = draft;
            place(origin.x() + x - startX, origin.y() + y - startY, screen.percent(selected, origin));
            refit();
        }
        if (action == TouchAction.UP) {
            Action click = pressed;
            if (beforeDrag != null) {
                remember(beforeDrag);
                beforeDrag = null;
                if (visibility == Visibility.OPEN) visibility = Visibility.AUTO;
                arrangeTools();
            }
            owner = -1;
            origin = null;
            pressed = null;
            if (click != null && tools.hit(x, y) == click) {
                activate(click);
                captionTicks = 75;
            }
        }
    }

    boolean update(InputHandler input, MenuInput.Pointer pointer) {
        if (close) return true;
        if (captionTicks > 0) captionTicks--;
        if (MenuInput.back(input) || pointer.rightPressed()) {
            cancelContacts();
            if (trying) activate(TRY);
            else if (tools.hidden()) activate(TOOLS);
            else return true;
        } else if (layout != null && owner < 0) {
            if (MenuInput.accept(input)) activate(focus);
            else if (MenuInput.left(input)) focus = tools.navigate(focus, -1, 0);
            else if (MenuInput.right(input)) focus = tools.navigate(focus, 1, 0);
            else if (MenuInput.up(input)) focus = tools.navigate(focus, 0, -1);
            else if (MenuInput.down(input)) focus = tools.navigate(focus, 0, 1);
            else return false;
            controllerFocus = true;
        }
        return close;
    }

    private void remember(TouchPreferences old) {
        if (old.equals(draft)) return;
        if (undo.size() == 64) undo.removeLast();
        undo.push(old);
    }

    private void place(double x, double y, int size) {
        var placement = screen.anchor(selected, x, y, size);
        draft = draft.withProfile(draft.profile().place(selected, placement));
    }

    void activate(Action action) {
        var old = draft;
        var profile = draft.profile();
        var d = layout.button(selected);
        focus = action;
        error = false;
        switch (action) {
            case SINGLE, SIX, DEBUG -> {
                mode = action == SINGLE ? GAMEPLAY : action == SIX ? SIX_BUTTON_GAMEPLAY : DEBUG_GAMEPLAY;
                visibility = Visibility.AUTO;
            }
            case TOOLS -> visibility = Visibility.OPEN;
            case TRY -> {
                cancelContacts();
                trying = !trying;
            }
            case MOVE, STYLE, PRESETS, BUTTONS -> {
                if (action == tab) visibility = Visibility.AUTO;
                tab = action;
            }
            case NEXT -> {
                do {
                    selected = CONTROLS[(selected.ordinal() + 1) % CONTROLS.length];
                } while (!present(layout.button(selected)));
            }
            case SMALLER, BIGGER -> {
                int size = screen.percent(selected, d);
                place(d.x(), d.y(), size + (action == BIGGER ? 10 : -10));
                if (screen.fit(mode, true, draft).button(selected).radius() == d.radius()) draft = old;
            }
            case LEFT, RIGHT, UP, DOWN -> place(d.x() + (action == LEFT ? -3 : action == RIGHT ? 3 : 0),
                    d.y() + (action == UP ? -3 : action == DOWN ? 3 : 0), screen.percent(selected, d));
            case RESET -> draft = draft.withProfile(profile.place(selected, null));
            case RESET_ALL -> draft = TouchPreferences.DEFAULT;
            case PAD -> draft = draft.withProfile(new TouchProfile(!profile.fixed(), profile.look(), profile.positions()));
            case LOOK -> draft = draft.withProfile(new TouchProfile(profile.fixed(),
                    Look.values()[(profile.look().ordinal() + 1) % Look.values().length], profile.positions()));
            case OPACITY -> draft = draft.nextOpacity();
            case VIBRATION -> draft = draft.toggleVibration();
            case ORIGINAL, MIRROR, MOBILE, LARGE -> {
                draft = draft.preset(Preset.valueOf(action.name()));
                visibility = Visibility.AUTO;
            }
            case CANCEL -> close = true;
            case UNDO -> { if (!undo.isEmpty()) draft = undo.pop(); }
            case DONE -> {
                close = host.saveTouchPreferences(draft);
                error = !close;
                MenuFeedback.emit(close ? MenuFeedback.Cue.CONFIRM : MenuFeedback.Cue.ERROR);
            }
        }
        if (action != UNDO) remember(old);
        refit();
    }

    public void render(PixelFontTextRenderer text) {
        if (layout == null) return;
        var previous = text.swapProjectionMatrix(OrthoMatrix.ortho2D(projection, 0, layout.width(), 224 - layout.height(), 224));
        var font = text.font();
        try {
            TouchPreviewScene.draw(font, (int) Math.ceil(layout.width()), (int) Math.ceil(layout.height()));
            renderer.draw(layout, preview.appearance(layout, trying), text, mode, TouchStageControls.Directions.ALL,
                    draft.opacity() / 100f);
            preview.acknowledge();
            tools.draw(font, layout.button(selected), draft, mode, selected, tab,
                    controllerFocus || captionTicks > 0 ? focus : null, pressed,
                    beforeDrag != null, !undo.isEmpty(), overlap, error);
        } finally {
            text.swapProjectionMatrix(previous);
        }
    }
}
