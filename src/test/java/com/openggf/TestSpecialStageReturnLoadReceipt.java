package com.openggf;

import com.openggf.game.EmeraldRewardKind;
import com.openggf.game.GameServices;
import com.openggf.game.SpecialStageReturnSpawn;
import com.openggf.game.session.SessionManager;
import com.openggf.sprites.playable.Sonic;
import com.openggf.sprites.playable.Tails;
import com.openggf.tests.HeadlessTestFixture;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import com.openggf.trace.replay.runs.RunLevelLoadCause;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

@RequiresRom(SonicGame.SONIC_2)
class TestSpecialStageReturnLoadReceipt {
    @Test
    void synchronousReturnPublishesItsProductionLoadBeforePlaybackActivation() {
        HeadlessTestFixture.builder().withZoneAndAct(0, 0).build();
        var level = GameServices.level();
        var tracker = SessionManager.getCurrentGameplayMode().runLevelLoads();
        tracker.prime(level);
        long generation = level.getCompletedProductionLoadGeneration();

        assertFalse(SpecialStageTransitionSupport.loadSpecialStageReturnLevel(
                level, EmeraldRewardKind.CHAOS_EMERALD, 0));

        var receipt = tracker.latest().orElseThrow();
        assertEquals(RunLevelLoadCause.INTERIOR_RETURN, receipt.cause());
        assertEquals(generation + 1, receipt.identity().loadGeneration());
        assertEquals(level.getCurrentZone(), receipt.identity().progressionZone());
        assertEquals(level.getRomZoneId(), receipt.identity().romZone());
        assertEquals(level.getCurrentAct(), receipt.identity().act());
    }

    @Test
    void returnPlacesFreshSidekickAtNativeCenterOffset() {
        HeadlessTestFixture.builder().withZoneAndAct(0, 0).build();
        var sonic = new Sonic("sonic", (short) 0, (short) 0);
        var tails = new Tails("tails", (short) 0, (short) 0);
        sonic.setCentreX((short) 0x0DF0);
        sonic.setCentreY((short) 0x00AA);
        tails.setSubpixelRaw(0x1200, 0x3400);

        SpecialStageReturnSpawn.respawnSidekicks(sonic, List.of(tails), GameServices.level());

        assertEquals(sonic.getCentreX() - 0x20, tails.getCentreX());
        assertEquals(sonic.getCentreY() + 4, tails.getCentreY());
        assertEquals(0, tails.getXSubpixelRaw());
        assertEquals(0, tails.getYSubpixelRaw());
    }

    /**
     * The return restores the leader's saved solid bits (S3K loc_2D2C2,
     * sonic3k.asm:61847) before the sidekick's init copies that word
     * (Tails_Init loc_1375E, sonic3k.asm:26175-26176). A sidekick left on the
     * primary path probes walls the native one never meets.
     */
    @Test
    void returnedSidekickCopiesTheRestoredLeaderSolidBits() {
        HeadlessTestFixture.builder().withZoneAndAct(0, 0).build();
        var sonic = new Sonic("sonic", (short) 0, (short) 0);
        var tails = new Tails("tails", (short) 0, (short) 0);
        sonic.setTopSolidBit((byte) 0x0E);
        sonic.setLrbSolidBit((byte) 0x0F);
        tails.setTopSolidBit((byte) 0x0C);
        tails.setLrbSolidBit((byte) 0x0D);

        SpecialStageReturnSpawn.respawnSidekicks(sonic, List.of(tails), GameServices.level());

        assertEquals(0x0E, tails.getTopSolidBit());
        assertEquals(0x0F, tails.getLrbSolidBit());
    }
}
