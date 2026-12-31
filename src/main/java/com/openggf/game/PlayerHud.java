package com.openggf.game;

import com.openggf.control.PlayerInputState;
import com.openggf.game.internal.LevelControlLock;
import com.openggf.game.presentation.ControllerGlyph;
import com.openggf.game.recording.UserRecordingHud;
import com.openggf.game.recording.UserRecordingHudState;
import com.openggf.graphics.GraphicsManager;
import com.openggf.graphics.MenuPixelFont;
import com.openggf.graphics.PixelFontTextRenderer;
import com.openggf.level.LevelManager;

import static com.openggf.platform.gl.GL.*;

/** Player overlays sharing the bottom of the picture. The optional pad always follows port one. */
public final class PlayerHud {
    private PlayerHud() { }

    public static void render(PixelFontTextRenderer text, GraphicsManager graphics, UserRecordingHudState recording,
                              GameMode mode, boolean titleVisible, LevelManager level, PlayerInputState pad) {
        UserRecordingHud.render(text, graphics, recording);
        if (pad == null || !playing(mode, titleVisible, level)) return;

        // The centre gap between the touch controls stays clear with either widescreen HUD anchor.
        // Leave room for the two-line replay plate even on a 320-pixel display.
        int x = (graphics.getProjectionWidth() - ControllerGlyph.WIDTH) / 2;
        int bottom = recording.visible() ? 184 : 220;
        if (!(text.font() instanceof MenuPixelFont menu)) return;

        // A scene pass can leave blending off. Both a fresh draw and a replay of the
        // resident batch need the antialiased rim and the overlaid caps to composite.
        boolean blending = glIsEnabled(GL_BLEND), depth = glIsEnabled(GL_DEPTH_TEST);
        int src = glGetInteger(GL_BLEND_SRC_RGB), dst = glGetInteger(GL_BLEND_DST_RGB);
        int srcAlpha = glGetInteger(GL_BLEND_SRC_ALPHA), dstAlpha = glGetInteger(GL_BLEND_DST_ALPHA);
        int rgbEquation = glGetInteger(GL_BLEND_EQUATION_RGB), alphaEquation = glGetInteger(GL_BLEND_EQUATION_ALPHA);
        try {
            glDisable(GL_DEPTH_TEST);
            glEnable(GL_BLEND);
            glBlendEquation(GL_FUNC_ADD);
            glBlendFuncSeparate(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA, GL_ONE, GL_ONE_MINUS_SRC_ALPHA);
            menu.drawReusableBatch(pad, x, bottom - ControllerGlyph.HEIGHT, pad, PlayerHud::drawPad);
        } finally {
            glBlendFuncSeparate(src, dst, srcAlpha, dstAlpha);
            glBlendEquationSeparate(rgbEquation, alphaEquation);
            if (!blending) glDisable(GL_BLEND);
            if (depth) glEnable(GL_DEPTH_TEST);
        }
    }

    private static void drawPad(MenuPixelFont font, int x, int y, PlayerInputState pad) {
        font.beginMegaBatch();
        try {
            ControllerGlyph.draw(font, x, y, pad);
        } finally {
            font.endMegaBatch();
        }
    }

    private static boolean playing(GameMode mode, boolean titleVisible, LevelManager level) {
        return switch (mode) {
            case LEVEL, BONUS_STAGE -> !titleVisible
                    && !(level != null && level.getCurrentLevel() instanceof LevelControlLock lock && lock.controlsLocked());
            case SPECIAL_STAGE, COMPETITION -> true;
            default -> false;
        };
    }
}
