package com.openggf.game.internal;

import com.openggf.game.CharacterPresentation;
import com.openggf.level.Pattern;
import com.openggf.level.objects.HudStaticArt;

import java.io.IOException;

/**
 * Heroes mode presentation: the HUD's static art with another character's life icon, so the lives
 * counter follows the controlled leader. Implemented by a game's object art provider from its own
 * ROM life-icon art or a supplied donor bank.
 */
public interface TeamLifeIconArt {
    /**
     * Static HUD art whose lives frame shows {@code characterCode}'s life icon, or {@code null}
     * when neither this ROM nor {@code donor} has one (the HUD then keeps its starting icon).
     *
     * @param donor     the full bank of the game this character is borrowed from, or {@code null}
     * @param donorGame that game's code, or {@code null}
     */
    HudStaticArt hudStaticArtForLifeIcon(String characterCode, Pattern[] donor, String donorGame);

    /** Static HUD art with a creator character's icon and name, composed as at a level load. */
    HudStaticArt hudStaticArtForCreator(CharacterPresentation presentation) throws IOException;
}
