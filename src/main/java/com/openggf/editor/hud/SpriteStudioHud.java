package com.openggf.editor.hud;

import com.openggf.control.InputHandler;
import com.openggf.control.MenuInput;
import com.openggf.editor.sprite.SpriteStudioWorkspace;
import com.openggf.i18n.UiMessages;

/** The Sprite Studio drawn by the engine's own editor HUD. */
final class SpriteStudioHud {
    private final SpriteStudioWorkspace workspace;
    private final EditorHudPad pad = new EditorHudPad();
    private double pointerScale = Double.NaN;

    SpriteStudioHud(SpriteStudioWorkspace workspace) { this.workspace = workspace; }

    void setPointerScale(double unitsPerWindowPixel) { pointerScale = unitsPerWindowPixel; }

    void reactivated() { pad.resync(); }

    void finishPendingEdits() {
        var session = workspace.session();
        if (session != null) session.release();
    }

    boolean update(InputHandler input) {
        pad.sample(input.capturePhysicalInput().gamepads());
        if (MenuInput.back(input) || pad.pressed(EditorHudPad.Button.EAST)) {
            finishPendingEdits();
            workspace.deactivate();
        }
        return true;
    }

    void draw(EditorHudCanvas canvas, EditorHudLayout layout) {
        canvas.rect(0, 0, layout.width(), layout.height(), EditorHudTheme.BACKDROP, 1);
        canvas.text(UiMessages.text("editor.sprite_studio.title"), 12, 12, EditorHudCanvas.Size.LARGE, EditorHudTheme.TEXT, 1);
    }

    void close() { }
}
