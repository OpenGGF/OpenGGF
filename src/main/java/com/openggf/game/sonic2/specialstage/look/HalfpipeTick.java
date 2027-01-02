package com.openggf.game.sonic2.specialstage.look;

import com.openggf.game.specialstage.look.LookImage;
import com.openggf.game.specialstage.look.LookSprite;

import java.util.List;

/** One update of the stage, copied out so it can be drawn later without touching the stage. */
public record HalfpipeTick(
        /** The number of the update, one more than the last one's. Anything else means a rewind, or updates that nobody watched. */
        int update,
        /** Seconds since the stage was entered. */
        double time,
        int stage,
        HalfpipeTrack track,
        double s,
        List<Player> players,
        List<Item> items,
        List<LookSprite> spilledRings,
        List<LookSprite> overlay,
        List<LookSprite> shadows,
        int sonicRings, int tailsRings, int rings, int ringsToGo, boolean ringsToGoShown,
        int skyScrollX, int skyScrollY) {

    public record Player(LookSprite.Role role, boolean visible, LookImage body, LookImage tails,
                         int bodyPicture, int nativeX, int nativeY,
                         /** ss_x, ss_y (down) and ss_z, unrounded. */
                         double x, double y, double z,
                         boolean jumping, boolean hurt, boolean invulnerable, int priority,
                         /** The ROM's shadow under the runner, or null. */
                         LookSprite shadow) { }

    public record Item(long id, HalfpipeFrame.ItemKind kind, double s, int angle, boolean touched,
                       LookSprite sprite, LookSprite shadow) { }
}
