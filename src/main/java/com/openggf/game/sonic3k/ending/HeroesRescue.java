package com.openggf.game.sonic3k.ending;

import com.openggf.game.CharacterKey;
import com.openggf.game.EndingSpriteSet;

import com.openggf.game.sonic3k.Sonic3kPlayerArt;
import com.openggf.game.sonic3k.constants.Sonic3kConstants;
import com.openggf.graphics.PatternAtlasRange;
import com.openggf.graphics.RenderContext;
import com.openggf.level.Palette;
import com.openggf.level.objects.ObjectServices;
import com.openggf.sprites.art.SpriteArtSet;
import com.openggf.sprites.render.PlayerSpriteRenderer;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.List;

/** Cast fixed at the DDZ to rescue handoff. The pilot child's clock owns the animation. */
public final class HeroesRescue {
    private final CharacterKey pilot;
    private final boolean tailsLands;
    // The private renderer lives only as long as this scene. Its pose and palette
    // are both derived from the pilot child's rewindable tick on every draw.
    private PilotArt art;

    public HeroesRescue(CharacterKey pilot, boolean tailsLands) {
        this.pilot = pilot;
        this.tailsLands = tailsLands;
    }

    public boolean tailsLands() { return tailsLands; }

    EndingSpriteSet cockpit(ObjectServices services, EndingSpriteSet.Surface surface) throws IOException {
        return com.openggf.game.presentation.EndingCharacterPresentation.sidekick(
                services.worldSession().getPlayableCharacterRegistry(), List.of(pilot.persisted()), surface);
    }

    static final int LANDING_TICKS = 32;

    /** False delegates to the original seated Tails mapping. */
    boolean drawPilot(ObjectServices services, int tick, int x, int y, boolean flip, boolean high, int bucket) {
        if (pilot.equals(CharacterKey.TAILS) && (!tailsLands || tick >= LANDING_TICKS)) return false;
        if (tailsLands && tick == 0) return true;
        try {
            if (!tailsLands) {
                var pose = cockpit(services, EndingSpriteSet.Surface.S3K_TORNADO_PILOT);
                if (pose != null && pose.sprites().frames().containsKey(12)) return false;
            }
            if (art == null) art = new PilotArt(services, this);
            int remaining = LANDING_TICKS - tick;
            // Catch the moving plane from behind, then settle vertically in its seat.
            if (tailsLands) {
                x -= remaining * remaining / 12;
                y -= remaining * (2 * LANDING_TICKS - remaining) / 16;
            }
            art.draw(services, tick, x, y, flip, high, bucket);
            return true;
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
    }

    private static final class PilotArt {
        private static final int CYCLE_TICKS = 12;
        private final PlayerSpriteRenderer[] poses;
        private final int frame;


        PilotArt(ObjectServices services, HeroesRescue cast) throws IOException {
            var key = cast.pilot;
            var registry = services.worldSession().getPlayableCharacterRegistry();
            var definition = registry.find(key).orElseThrow();
            // The full-size pilot owns the first ending atlas slot.
            int bank = PatternAtlasRange.CHARACTER_STAGE_PRESENTATION.base();
            var rom = services.romReader();
            var sheet = cast.tailsLands() ? new Sonic3kPlayerArt(rom).loadTails()
                    : definition.artSupplier().load(key.persisted());
            var context = RenderContext.createSidekickContext(services.levelManager().getGameModule().getGameId());
            var palette = definition.paletteSupplier() == null ? null : definition.paletteSupplier().load(key.persisted());
            if (palette == null) {
                palette = new Palette();
                palette.fromSegaFormat(rom.slice(Sonic3kConstants.PAL_SONIC_TAILS_ADDR, 32));
            }

            // AniTails1F (Anim - Tails.asm:79) alternates the two flight frames.
            // Characters without a cockpit pose stand behind the fuselage.
            var idle = sheet.animationSet() == null ? null : sheet.animationSet().getScript(5);
            frame = cast.tailsLands() ? 0xC3 : idle == null || idle.frames().isEmpty() ? 1 : idle.frames().getFirst();
            // Rewind can present a captured sprite table without another draw pass.
            // Keep the three Super Tails phases in separate rows of one private
            // context so a later shade never recolours an earlier picture.
            poses = new PlayerSpriteRenderer[cast.tailsLands() ? (LANDING_TICKS - 1) / CYCLE_TICKS + 1 : 1];
            for (int row = 0; row < poses.length; row++) {
                var colors = palette.deepCopy();
                if (cast.tailsLands()) {
                    var cycle = rom.slice(Sonic3kConstants.PAL_CYCLE_SUPER_TAILS_ADDR + (row + 1) * 6, 6);
                    colors.getColor(8).fromSegaFormat(cycle, 0);
                    colors.getColor(9).fromSegaFormat(cycle, 2);
                    colors.getColor(11).fromSegaFormat(cycle, 4);
                }
                context.setPalette(row, colors);
                var local = new SpriteArtSet(sheet.artTiles(), sheet.mappingFrames(), sheet.dplcFrames(),
                        row, bank + row * sheet.bankSize(), sheet.frameDelay(), sheet.bankSize(),
                        sheet.animationProfile(), sheet.animationSet());
                poses[row] = new PlayerSpriteRenderer(local, services.graphicsManager());
                poses[row].setRenderContext(context);
            }
        }

        void draw(ObjectServices services, int tick, int x, int y, boolean flip, boolean high, int bucket) {
            var graphics = services.graphicsManager();
            boolean flying = poses.length > 1;
            int row = flying ? tick / CYCLE_TICKS : 0;
            var renderer = poses[row];
            var context = renderer.getRenderContext();
            graphics.cachePaletteTexture(context.getPalette(row), context.getEffectivePaletteLine(row));
            renderer.ensureCached(graphics);
            graphics.setCurrentSpriteSatBucket(flying ? bucket : bucket + 1);
            graphics.setCurrentSpriteHighPriority(high);
            renderer.drawFrame(flying ? frame + ((tick >> 1) & 1) : frame, x, y, flip, false);
        }
    }
}
