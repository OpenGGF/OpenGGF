package com.openggf.sprites.render;

import com.openggf.game.CharacterPresentation.SignFrame;

/** An act's portrait override follows its player without editing any shared character or object sheet. */
public final class HostedSignpost {
    private PlayerSpriteRenderer owner;
    private SignFrame face;

    public void set(PlayerSpriteRenderer player, SignFrame face) {
        clear();
        if (player == null || face == null) return;
        this.face = face;
        owner = player;
        player.hostedSignpost = this;
    }

    public void clear() {
        if (owner != null && owner.hostedSignpost == this) owner.hostedSignpost = null;
        owner = null;
        face = null;
    }

    public static SignFrame faceOf(PlayerSpriteRenderer player) {
        return player == null || player.hostedSignpost == null ? null : player.hostedSignpost.face;
    }
}
