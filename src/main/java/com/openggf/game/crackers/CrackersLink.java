package com.openggf.game.crackers;

import com.openggf.data.RomByteReader;
import com.openggf.game.common.LinkedCartridge;
import com.openggf.game.common.TetherAngle;

/** Tether update before either character moves (sub_CCCA). Coordinates are centre positions. */
record CrackersLink(CrackersMotion motion, RomByteReader tangents, LinkedCartridge.PullTable table) {
    CrackersLink(LinkedCartridge image, CrackersMotion motion) {
        this(motion, image.rom().window(0x4220, 64 * 2), image.pullTable());
    }

    int angle(int dx, int dy) {
        return TetherAngle.between(tangents, dx, dy);
    }

    int apply(CrackersPlayer first, CrackersPlayer second, boolean firstActive, boolean secondActive) {
        int dx = second.centreX() - first.centreX(), dy = second.centreY() - first.centreY();
        first.linkAngle = angle(dx, dy);
        second.linkAngle = first.linkAngle ^ 0x80;
        first.pull = second.pull = 0;
        // word_42A0 takes the integer square root. Keep this pre-correction
        // distance even when the cap puts the first player back on the circle.
        int distance = (int) Math.sqrt((long) dx * dx + (long) dy * dy);
        if (distance < table.start()) return distance;
        if (distance >= table.cap()) {
            first.x = second.x + (motion.cos(second.linkAngle) * table.cap() << 2);
            first.y = second.y + (motion.sin(second.linkAngle) * table.cap() << 2);
        }
        int strength = table.at(distance);
        tug(first, strength, firstActive);
        tug(second, strength, secondActive);
        return distance;
    }

    // loc_CD80 and loc_CE36 separate a held pad, an airborne player and a
    // planted player. A sufficiently steep upward tug lifts the latter off.
    private void tug(CrackersPlayer player, int strength, boolean active) {
        if (active) {
            player.pull = strength;
        } else if (!player.grounded) {
            player.vx += CrackersMotion.component(strength, motion.cos(player.linkAngle));
            player.vy += CrackersMotion.component(strength, motion.sin(player.linkAngle));
        } else {
            int relative = (player.linkAngle - player.angle) & 0xFF;
            if (relative >= 0xA0 && relative <= 0xE0) {
                player.state = CrackersPlayer.State.FALL;
                int travel = player.travelAngle();
                player.vx = (player.speed * motion.cos(travel) + strength * motion.cos(player.linkAngle)) >> 6;
                player.vy = (player.speed * motion.sin(travel) + strength * motion.sin(player.linkAngle)) >> 6;
            } else {
                int along = (motion.cos(relative) * strength) >> 14;
                player.speed = (short) (player.speed + (player.left ? -along : along));
            }
        }
    }
}
