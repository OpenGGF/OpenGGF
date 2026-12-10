package com.openggf.sprites;

import com.openggf.game.PlayableEntity;
import com.openggf.sprites.playable.AbstractPlayableSprite;

/**
 * Central helpers for ROM native x_pos/y_pos writes on playable sprites.
 */
@com.openggf.game.ModApi
public final class NativePositionOps {
    private NativePositionOps() {
    }

    public static void writeXPosPreserveSubpixel(AbstractPlayableSprite player, int x) {
        player.setCentreXPreserveSubpixel((short) x);
    }

    public static void writeXPosPreserveSubpixel(PlayableEntity player, int x) {
        int nativeDelta = (short) x - player.getCentreX();
        player.shiftX(nativeDelta);
    }

    public static void writeYPosPreserveSubpixel(AbstractPlayableSprite player, int y) {
        player.setCentreYPreserveSubpixel((short) y);
    }

    public static void writeYPosPreserveSubpixel(PlayableEntity player, int y) {
        player.setCentreYPreserveSubpixel((short) y);
    }

    public static void addXPosPreserveSubpixel(AbstractPlayableSprite player, int dx) {
        player.shiftX(dx);
    }

    /** Rebase world positions used by the player, camera delay and follower AI. */
    @com.openggf.game.EngineOnly
    public static void rebaseWorldX(AbstractPlayableSprite player, int delta) {
        addXPosPreserveSubpixel(player, delta);
        player.shiftPrePhysicsX(delta);
        short[] history = player.getXHistory();
        for (int i = 0; i < history.length; i++) history[i] += (short) delta;
    }

    /**
     * Adds a native 16:16 fixed-point delta to {@code x_pos}.
     *
     * <p>This mirrors a 68000 {@code add.l} against the pixel/subpixel pair and
     * is used by object routines whose motion table contains sub-pixel forces.
     */
    public static void addXPos16_16(AbstractPlayableSprite player, int delta16_16) {
        int nativePosition = (player.getCentreX() << 16) | player.getXSubpixelRaw();
        nativePosition += delta16_16;
        player.setCentreXPreserveSubpixel((short) (nativePosition >> 16));
        player.setSubpixelRaw(nativePosition & 0xFFFF, player.getYSubpixelRaw());
    }

    public static void addYPosPreserveSubpixel(AbstractPlayableSprite player, int dy) {
        player.shiftY(dy);
    }

    /**
     * Adds a native 16:16 fixed-point delta to {@code y_pos}, the Y twin of
     * {@link #addXPos16_16}.
     *
     * <p>Object routines that move a captured player vertically do this rather than
     * calling the shared motion code, so the whole {@code y_vel} accumulates in the
     * subpixel half instead of being truncated each frame. {@code Obj_DEZTeleporter}'s
     * ride (sonic3k.asm:95141-95147) is the pattern: {@code move.l y_pos(a1),d3},
     * {@code move.w y_vel(a1),d0}, {@code ext.l d0}, {@code asl.l #8,d0},
     * {@code add.l d0,d3}, {@code move.l d3,y_pos(a1)}.
     */
    public static void addYPos16_16(AbstractPlayableSprite player, int delta16_16) {
        int nativePosition = (player.getCentreY() << 16) | player.getYSubpixelRaw();
        nativePosition += delta16_16;
        player.setCentreYPreserveSubpixel((short) (nativePosition >> 16));
        player.setSubpixelRaw(player.getXSubpixelRaw(), nativePosition & 0xFFFF);
    }

    public static void writeXPosResetSubpixel(AbstractPlayableSprite player, int x) {
        player.setCentreX((short) x);
    }

    public static void writeYPosResetSubpixel(AbstractPlayableSprite player, int y) {
        player.setCentreY((short) y);
    }
}
