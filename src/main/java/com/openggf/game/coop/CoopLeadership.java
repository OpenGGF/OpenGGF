package com.openggf.game.coop;

import com.openggf.game.GameServices;
import com.openggf.game.internal.ScriptedTeamFlight;
import com.openggf.game.session.GameplayModeContext;
import com.openggf.game.session.HeroesModeRuntime;
import com.openggf.level.objects.ObjectManagerInternalAccess;
import com.openggf.sprites.managers.SpriteManagerInternalAccess;

/** A departure changes the pilot immediately. The native leader changes only at a safe boundary. */
final class CoopLeadership {
    private CoopLeadership() { }

    static boolean inFlight() {
        return GameServices.hasRuntime() && GameServices.zoneRuntimeState() instanceof ScriptedTeamFlight flight
                && flight.teamInFlight();
    }

    static void advance(GameplayModeContext gameplay, CoopRoster roster, boolean loading) {
        if (roster.members().isEmpty()) return;
        var old = roster.leader();
        var next = roster.members().get(roster.pilot());
        if (old == next) return;

        if (!loading && !roster.wipe()) {
            if (inFlight()) {
                var flight = (ScriptedTeamFlight) GameServices.zoneRuntimeState();
                if (!flight.canTransferControl(old, next)) return;
                flight.transferControl(old, next);
                roster.returns().retire(roster.slotOf(old));
            } else if (!HeroesModeRuntime.canLeadParty(gameplay.getGameStateManager(), next)) {
                return;
            }
        }
        // A wipe must dispatch the remaining player's death even during a boss lock.
        SpriteManagerInternalAccess.commitPartyLeader(gameplay.getSpriteManager(), next);
        ObjectManagerInternalAccess.handOverTouchResponseMainRole(
                gameplay.getLevelManager().getObjectManager(), old, next);
        var camera = gameplay.getCamera();
        camera.restore(camera.capture(), next);
    }
}
