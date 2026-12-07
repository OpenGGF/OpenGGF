package com.openggf.game.internal;

import com.openggf.graphics.RenderContext;
import com.openggf.sprites.playable.AbstractPlayableSprite;

/**
 * Heroes mode presentation: a game's own shield art, drawn gold around a team member that shares
 * the team's Super invincibility without a Super form of its own. Implemented by a game's object
 * art provider; the art and the gold colours both come from the ROM.
 *
 * <p>Presentation only. Drawing it reads no shield state and writes none: the member's real
 * shield (if any) keeps its own object, flag and animation.
 */
public interface TeamSuperShieldArt {
    /**
     * Gold tint for the shield art: palette line 0 entries the art draws with, the Mega Drive
     * colour words that replace them (read from the ROM's Super palette data), and that data's
     * source label for diagnostics.
     */
    record Tint(int[] indices, int[] segaWords, String source) { }

    /** The tint, or {@code null} when the game has no shield art or Super palette to draw it. */
    Tint teamSuperShieldTint();

    /**
     * Draws one frame of the shield around {@code body} through {@code context} (palette line 0
     * of which holds the tinted colours). {@code frameCounter} selects the animation frame.
     */
    void drawTeamSuperShield(AbstractPlayableSprite body, int frameCounter, RenderContext context);
}
