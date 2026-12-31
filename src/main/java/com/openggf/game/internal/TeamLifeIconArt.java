package com.openggf.game.internal;

import com.openggf.level.objects.HudStaticArt;

/**
 * Heroes mode presentation: the HUD's static art with another character's life icon, so the lives
 * counter follows the controlled leader. Implemented by a game's object art provider from its own
 * ROM life-icon art or a supplied donor bank.
 */
public interface TeamLifeIconArt {
    /**
     * Static HUD art whose lives frame shows {@code characterCode}'s life icon, or {@code null}
     * when this ROM has no life icon for that character (the HUD then keeps its current icon).
     */
    HudStaticArt hudStaticArtForLifeIcon(String characterCode);

    /** Use the full donor bank when the host lacks the character's name. */
    default HudStaticArt hudStaticArtForLifeIcon(String characterCode, com.openggf.level.Pattern[] donor) {
        return hudStaticArtForLifeIcon(characterCode);
    }
}
