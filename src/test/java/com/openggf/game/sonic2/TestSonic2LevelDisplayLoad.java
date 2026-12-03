package com.openggf.game.sonic2;

import com.openggf.game.GameServices;
import com.openggf.game.internal.NativeLevelLoadPhaseAdmission.Decision;
import com.openggf.game.internal.NativeLevelLoadPhaseAdmission.Phase;
import com.openggf.game.session.SessionManager;
import com.openggf.game.sonic2.scroll.Sonic2ZoneConstants;
import com.openggf.level.NativeLevelLoadAccess;
import com.openggf.level.render.SpriteDplcFrame;
import com.openggf.level.render.TileLoadRequest;
import com.openggf.tests.HeadlessTestFixture;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import java.util.ArrayDeque;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

@RequiresRom(SonicGame.SONIC_2)
class TestSonic2LevelDisplayLoad {
    @Test
    void heldDisplayLoadRetainsPendingPlayerDmaUntilTheProductionClear() throws Exception {
        HeadlessTestFixture.builder().withZoneAndAct(0, 0).build();
        var level = GameServices.level();
        var source = level.getObjectManager();
        int clock = source.getVblaCounter();
        var art = GameServices.dynamicArtLifecycle();
        SessionManager.getCurrentGameplayMode().restartDynamicArtRunForFreshSession();
        var submission = art.observePlayerDplc("sonic", 4,
                new SpriteDplcFrame(List.of(new TileLoadRequest(2, 1))));
        assertTrue(submission.submitted());
        var decisions = new ArrayDeque<>(List.of(Decision.HOLD, Decision.VINT_0, Decision.HOLD, Decision.RESUME));
        NativeLevelLoadAccess.beginRepresentedTimingRun(level, phase -> {
            assertEquals(1, phase.loadOrdinal());
            assertEquals(1, phase.phaseOrdinal());
            assertEquals(Phase.DISPLAY_CLEAR, phase.phase());
            assertEquals("sha256:1a1afec580eebe97ca59c1b818c2b2febdb5aed91e5ed4106ccfc4f308bd91a4",
                    phase.fingerprint());
            return decisions.removeFirst();
        });

        level.loadZoneAndActWithTitleCard(Sonic2ZoneConstants.ZONE_OOZ, 0);
        assertTrue(NativeLevelLoadAccess.isPending(level));
        assertEquals("submitted", art.gapTransitions().getLast().edge().phase());
        assertSame(source, level.getObjectManager());
        assertTrue(NativeLevelLoadAccess.resumeBeforeGameplay(level));
        assertEquals(clock + 1, source.getVblaCounter());
        assertEquals("submitted", art.gapTransitions().getLast().edge().phase());

        NativeLevelLoadAccess.resumeBeforeGameplay(level);
        NativeLevelLoadAccess.requireComplete(level);
        assertNotSame(source, level.getObjectManager());
        assertEquals(clock + 1, level.getObjectManager().getVblaCounter());
        var terminal = art.gapTransitions().stream()
                .map(transition -> transition.edge())
                .filter(edge -> edge.transferId() == submission.transferId())
                .toList();
        assertEquals(List.of("submitted", "discarded"), terminal.stream().map(edge -> edge.phase()).toList());
        assertTrue(decisions.isEmpty());
    }
}
