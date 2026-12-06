package com.openggf.game.session;

import com.openggf.game.GameModule;
import com.openggf.game.internal.TeamSuperShieldArt;
import com.openggf.graphics.AppearancePalettes;
import com.openggf.graphics.GraphicsManager;
import com.openggf.graphics.RenderContext;
import com.openggf.level.Level;
import com.openggf.level.Palette;
import com.openggf.sprites.playable.AbstractPlayableSprite;

/**
 * Heroes mode's gold team shield: the game's own shield art, drawn with its blue entries replaced
 * by gold from the ROM's Super palette (see {@link TeamSuperShieldArt}), around each member that
 * shares the team's Super invincibility without a Super form of its own (Tails with only the
 * Chaos Emeralds, or a character with no Super art).
 *
 * <p>Presentation only: it reads and writes no shield state, and its palette rows are private
 * ({@link AppearancePalettes}), so line 0 and the member's real shield are untouched.
 */
final class TeamSuperShield {
    private AppearancePalettes.Block block;
    private TeamSuperShieldArt blockArt;

    void draw(AbstractPlayableSprite body, GameModule module, Level level, GraphicsManager graphics,
              int frameCounter) {
        if (module == null || !(module.getObjectArtProvider() instanceof TeamSuperShieldArt art)) return;
        RenderContext context = context(art, level, graphics);
        if (context != null) art.drawTeamSuperShield(body, frameCounter, context);
    }

    private RenderContext context(TeamSuperShieldArt art, Level level, GraphicsManager graphics) {
        if (blockArt != art) {
            if (block != null) block.release();
            block = null;
            blockArt = art;
            TeamSuperShieldArt.Tint tint = art.teamSuperShieldTint();
            Palette line0 = level != null ? level.getPalette(0) : null;
            if (tint != null && line0 != null && graphics != null) {
                Palette gold = new Palette();
                int mask = 0;
                for (int i = 0; i < tint.indices().length; i++) {
                    gold.getColor(tint.indices()[i]).fromSegaFormat(tint.segaWords()[i]);
                    mask |= 1 << tint.indices()[i];
                }
                // Composed from the stock line, not the live one: the main's Super cycle writes the
                // same entries on line 0 and must not show through.
                block = AppearancePalettes.acquire(graphics, null, 0, line0.deepCopy(), false, gold, mask);
            }
        }
        return block != null ? block.context() : null;
    }

    /** The composed palette row the shield draws with, for tests; null before the first draw. */
    com.openggf.graphics.PaletteView composedLine() {
        return block != null ? block.composedLine(0) : null;
    }
}
