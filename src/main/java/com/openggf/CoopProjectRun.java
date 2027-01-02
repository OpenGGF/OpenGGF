package com.openggf;

import com.openggf.editor.project.EditorProjectRuntimeModule;
import com.openggf.game.GameId;
import com.openggf.game.coop.CoopSession;
import com.openggf.game.session.GameplayModeContext;
import com.openggf.mods.run.RunHost;
import com.openggf.mods.run.RunSpec;

/** An editor project owns one act. Use the editor's completion boundary and
 * the local campaign's party, controls, deaths and return to the hub. */
final class CoopProjectRun {
    private CoopProjectRun() {}

    static void start(GameLoop loop, GameplayModeContext mode, EditorProjectRuntimeModule level, CoopSession party) {
        int zone = level.launchZone(), act = level.launchAct();
        // A native project has a pack-local address of 0/0 but must retry its actual source stage.
        mode.beginGameplayRun(party.rules(), zone, act);
        var run = new RunSpec(party.game().code(), zone, act, party.seats().getFirst().character(), party.rules());
        loop.beginHostedRun(run, new RunHost() {}, reason -> loop.returnToMasterTitle());
        loop.startLevelDirectly(zone, act);
        loop.announceHostedRunLevelReady(false);
    }

    static GameId returnGame(GameplayModeContext mode) {
        if (mode == null) return null;
        var party = mode.getWorldSession().resolvedGameModule().getGameService(CoopSession.class);
        return party != null && party.start().contentDigest() != null ? party.game() : null;
    }
}
