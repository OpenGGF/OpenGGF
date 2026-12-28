package com.openggf.game.sonic2.objects;

import com.openggf.game.PlayableEntity;
import com.openggf.level.objects.ObjectPlayerQuery;

import java.util.ArrayList;
import java.util.List;

/** Contact slots and update order for objects that extend the two native player slots. */
final class Sonic2PlayerParticipants {
    private Sonic2PlayerParticipants() {}

    // Touch_Special's loc_3FA00 (s2.asm:85758-85765) records the actor by slot,
    // independent of CPU control. Extend the two native bits in team order.
    static int contactBit(ObjectPlayerQuery players, PlayableEntity actor) {
        if (actor == null) return 0;
        if (actor == players.mainPlayerOrNull()) return 1;
        var partners = players.sidekicks();
        for (int i = 0; i < partners.size() && i < Integer.SIZE - 1; i++) {
            if (partners.get(i) == actor) return 2 << i;
        }
        return 0;
    }

    static List<PlayableEntity> prependIfAbsent(List<PlayableEntity> participants,
                                               PlayableEntity updatePlayer) {
        if (updatePlayer == null || participants.contains(updatePlayer)) {
            return participants;
        }
        ArrayList<PlayableEntity> result = new ArrayList<>(participants.size() + 1);
        result.add(updatePlayer);
        result.addAll(participants);
        return result;
    }
}
