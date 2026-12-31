package com.openggf.game.sonic2.objects.bosses;

import com.openggf.level.objects.ObjectPlayerParticipationPolicy;
import com.openggf.level.objects.ObjectServices;
import com.openggf.sprites.playable.AbstractPlayableSprite;

/** AnimateBoss (s2.asm:61427-61530). The boss owns both packed bytes and the displayed mapping. */
final class Sonic2BossAnimation {
    private Sonic2BossAnimation() {}

    static boolean anyPlayerHurt(ObjectServices services, AbstractPlayableSprite lead) {
        if (lead != null && lead.isHurt()) return true;
        for (var actor : services.playerQuery().playersFor(
                ObjectPlayerParticipationPolicy.MAIN_PLUS_ENGINE_SIDEKICKS_AS_NATIVE_P2_EXTENDED)) {
            if (actor instanceof AbstractPlayableSprite sprite && sprite.isHurt()) return true;
        }
        return false;
    }

    static void select(int[] entries, int offset, int id) {
        entries[offset] = (entries[offset] & 0xF0) | id;
    }

    /** Play one mapping entry. These scripts use $FF (loop) and $FD (switch). */
    static int advance(int[] entries, int offset, int[][] scripts, int mapping) {
        int ids = entries[offset];
        int id = ids & 15;
        int cursor = (ids >> 4) == id ? entries[offset + 1] : 0;
        if ((cursor & 15) != 0) {
            entries[offset + 1] = cursor - 1;
            return mapping;
        }

        int[] script = scripts[id];
        int index = cursor >> 4;
        int picture = script[1 + index];
        entries[offset] = (id << 4) | id;
        if (picture == 0xFD) {
            // Only the requested ID changes. The next call reads its first frame.
            select(entries, offset, script[2 + index]);
            entries[offset + 1] = (index << 4) | script[0];
            return mapping;
        }
        if (picture == 0xFF) {
            index = 0;
            picture = script[1];
        }
        // The four-bit frame index wraps even inside a longer subanimation.
        entries[offset + 1] = (((index + 1) & 15) << 4) | script[0];
        return picture;
    }
}
