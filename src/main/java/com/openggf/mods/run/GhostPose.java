package com.openggf.mods.run;

import com.openggf.game.ModApi;
import com.openggf.net.identity.PlayerAppearance;

import java.util.Objects;

/**
 * One translucent ghost the engine draws in the level this frame, using the stock art of
 * {@code characterCode} ({@code sonic}, {@code tails} or {@code knuckles}). The engine owns art
 * allocation and layer placement; the host only supplies poses.
 *
 * @param slotId        stable identity of the ghost across frames (art is cached per slot)
 * @param characterCode stock character whose art is drawn
 * @param pose          where and how to draw it
 * @param nameplate     optional label drawn above the ghost, or null
 * @param opacity       0 (invisible) to 1 (the engine's normal ghost translucency)
 * @param appearance    the player's colours; {@link PlayerAppearance#STOCK} draws the usual
 *                      desaturated ghost, any other look draws it in that palette
 * @param retiring      a held pose fading out, admitted in a separate set of up to eight poses
 */
@ModApi
public record GhostPose(String slotId, String characterCode, PlayerPose pose, String nameplate,
                        float opacity, PlayerAppearance appearance, boolean retiring) {
    public GhostPose {
        Objects.requireNonNull(slotId, "slotId");
        Objects.requireNonNull(characterCode, "characterCode");
        Objects.requireNonNull(pose, "pose");
        Objects.requireNonNull(appearance, "appearance");
        opacity = Math.clamp(opacity, 0f, 1f);
    }

    public GhostPose(String slotId, String characterCode, PlayerPose pose, String nameplate,
                     float opacity, PlayerAppearance appearance) {
        this(slotId, characterCode, pose, nameplate, opacity, appearance, false);
    }

    /** A stock-coloured ghost. */
    public GhostPose(String slotId, String characterCode, PlayerPose pose, String nameplate, float opacity) {
        this(slotId, characterCode, pose, nameplate, opacity, PlayerAppearance.STOCK);
    }
}
