package com.openggf.game.crackers;

import com.openggf.data.RomByteReader;

/** Tether update before either character moves (sub_CCCA). Coordinates are centre positions. */
record CrackersLink(CrackersMotion motion, RomByteReader tangents, LinkedCartridge.PullTable table) {
    CrackersLink(LinkedCartridge image, CrackersMotion motion) {
        this(motion, image.rom().window(0x4220, 64 * 2), image.pullTable());
    }

    // sub_41AA chooses the upper end of the last interval, including on an
    // exact table match. The two axis cases bypass the tangent table.
    int angle(int dx, int dy) {
        if (dx == 0) return dy < 0 ? 0xC0 : 0x40;
        int base = dx < 0 ? 0x80 : 0;
        if (dy == 0) return base;
        // When the slope does not fit a word the tangent search sees the
        // original numerator's low word (sub_41AA, loc_41C2). This matters
        // when a stretched pair passes within one pixel of vertical.
        int rise = Math.abs(dy) << 8;
        int slope = rise / Math.abs(dx);
        if (slope > 0xFFFF) slope = rise & 0xFFFF;
        int low = 0, high = 63;
        while (low + 1 < high) {
            int middle = (low + high) >>> 1;
            if (slope < tangents.readU16BE(middle * 2)) high = middle;
            else low = middle;
        }
        return (base + ((dx ^ dy) < 0 ? -high : high)) & 0xFF;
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
