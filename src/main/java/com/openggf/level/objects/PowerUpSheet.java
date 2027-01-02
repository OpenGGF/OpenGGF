package com.openggf.level.objects;

import com.openggf.game.ObjectArtOverlayProvider;
import com.openggf.level.Pattern;
import com.openggf.level.render.SpriteMappingFrame;
import com.openggf.sprites.animation.SpriteAnimationScript;

import java.util.List;

/** Each shield or star layer loops its own script against the mappings on this sheet. */
public final class PowerUpSheet extends ObjectSpriteSheet {
    record Loop(int[] frames, int ticks) {
        Loop(SpriteAnimationScript script) {
            this(script.frames().stream().mapToInt(Integer::intValue).toArray(), script.delay() + 1);
        }
    }

    private final Loop[] loops;

    public PowerUpSheet(Pattern[] patterns, List<SpriteMappingFrame> frames, int palette,
                        SpriteAnimationScript... scripts) {
        super(patterns, frames, palette, 1);
        loops = new Loop[scripts.length];
        for (int i = 0; i < scripts.length; i++) loops[i] = new Loop(scripts[i]);
    }

    /** The hosted handoff remaps the palette on a private copy. */
    public PowerUpSheet(Pattern[] patterns, List<SpriteMappingFrame> frames, PowerUpSheet source) {
        super(patterns, frames, source.getPaletteIndex(), source.getFrameDelay());
        loops = source.loops;
    }

    /** 0.7 mod sheets stored just stars 4–7 at 0–3. Only the overlay indices change. */
    static boolean compactStarOverlay(ObjectRenderManager renderers) {
        String key = ObjectArtKeys.INVINCIBILITY_STARS;
        return ObjectArtOverlayProvider.overrides(renderers.getArtProvider(), key)
                && renderers.getSheet(key).getFrameCount() == 4;
    }

    static Loop[] find(ObjectRenderManager renderers, String key) {
        // A character donor or static art overlay keeps the host's power-up scripts.
        var provider = renderers != null ? renderers.getArtProvider() : null;
        var owner = ObjectArtOverlayProvider.owner(provider);
        return owner != null && owner.getSheet(key) instanceof PowerUpSheet sheet ? sheet.loops : null;
    }
}
