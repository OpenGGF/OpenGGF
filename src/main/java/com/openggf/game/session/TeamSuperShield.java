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
    /** The level whose line 0 the block was composed from; a level load composes it again. */
    private Level blockLevel;

    void draw(AbstractPlayableSprite body, GameModule module, Level level, GraphicsManager graphics,
              int frameCounter) {
        if (module == null || !(com.openggf.game.ObjectArtOverlayProvider.owner(module.getObjectArtProvider()) instanceof TeamSuperShieldArt art)) return;
        RenderContext context = context(art, level, graphics);
        if (context != null) art.drawTeamSuperShield(body, frameCounter, context);
    }

    /**
     * The shield's private rows: composed at the first draw of a Super spell and again after a
     * level load. A failed reservation (every bounded bank in use) is retried at the next draw.
     */
    private RenderContext context(TeamSuperShieldArt art, Level level, GraphicsManager graphics) {
        if (block != null && blockLevel != level) release();
        if (block == null) {
            TeamSuperShieldArt.Tint tint = art.teamSuperShieldTint();
            Palette line0 = level != null ? level.getPalette(0) : null;
            if (tint == null || line0 == null || graphics == null) return null;
            Palette gold = new Palette();
            int mask = 0;
            for (int i = 0; i < tint.indices().length; i++) {
                gold.getColor(tint.indices()[i]).fromSegaFormat(tint.segaWords()[i]);
                mask |= 1 << tint.indices()[i];
            }
            // Composed from the stock line, not the live one: the main's Super cycle writes the
            // same entries on line 0 and must not show through.
            block = AppearancePalettes.acquire(graphics, null, 0, line0.deepCopy(), false, gold, mask);
            blockLevel = block != null ? level : null;
        }
        return block != null ? block.context() : null;
    }

    /** Returns the private rows to the bank: the team's Super spell ended, or the session did. */
    void release() {
        if (block != null) block.release();
        block = null;
        blockLevel = null;
    }

    /** Whether the shield holds private palette rows now, for tests. */
    boolean holdsRows() {
        return block != null;
    }

    /** The composed palette row the shield draws with, for tests; null when no rows are held. */
    com.openggf.graphics.PaletteView composedLine() {
        return block != null ? block.composedLine(0) : null;
    }
}
