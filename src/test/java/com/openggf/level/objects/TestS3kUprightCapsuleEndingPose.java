package com.openggf.level.objects;

import com.openggf.game.rules.GameRules;
import com.openggf.game.sonic3k.constants.Sonic3kAnimationIds;
import com.openggf.game.sonic3k.objects.bosses.MhzEndBossEggCapsuleInstance;
import com.openggf.tests.TestablePlayableSprite;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.sprites.playable.SidekickCpuController;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TestS3kUprightCapsuleEndingPose {
    @Test
    void bodyPushIsClearedBeforeItsSignedSolidTail() {
        var leader = new TestablePlayableSprite("sonic", (short) 0, (short) 0);
        leader.setGameRulesForTest(GameRules.SONIC_3K);
        leader.setAir(false);
        var sidekick = new TestablePlayableSprite("tails", (short) 0, (short) 0);
        sidekick.setGameRulesForTest(GameRules.SONIC_3K);
        var cpu = new SidekickCpuController(sidekick, leader);
        sidekick.setCpuController(cpu);
        sidekick.setCpuControlled(true);
        sidekick.setRenderFlagOnScreen(true);
        var services = new TestObjectServices().withSidekicks(List.of(sidekick)).withIsolatedObjectManager();
        var objects = services.objectManager();
        var capsule = new MhzEndBossEggCapsuleInstance(0x4640, 0x0320);
        capsule.setServices(services);
        objects.addDynamicObject(capsule);

        capsule.onPieceContact(1, leader, new SolidContact(true, false, false, true, false), 1);
        int dispatch = 1;
        while (!leader.isObjectControlled() && dispatch <= 0x45) {
            capsule.update(dispatch++, leader);
        }
        assertTrue(leader.isObjectControlled(), "P1 has started results");
        // The standing phase starts with a push bit on the capsule body.
        sidekick.setAir(false);
        sidekick.setPushing(true);
        objects.solidContacts().setPushLatch(sidekick, capsule);
        assertTrue(objects.hasObjectPushingBit(sidekick), "the capsule body owns the side push");

        cpu.recordDiagnosticPostPhysics();
        assertFalse(sidekick.isObjectControlled(), "Check_TailsEndPose belongs to the next capsule dispatch");
        capsule.update(dispatch, leader);
        assertTrue(sidekick.isObjectControlled());
        assertFalse(objects.hasObjectPushingBit(sidekick), "Set_PlayerEndingPose clears the body's bits");
        objects.processImmediateInlineSolidCheckpoint(capsule, leader, List.of(sidekick));
        assertEquals(Sonic3kAnimationIds.VICTORY.id(), sidekick.getAnimationId());
        assertFalse(sidekick.getPushing());
    }

    @Test
    void endingPoseKeepsTheLeaderPadLiveForFollowerHistory() {
        var leader = new TestablePlayableSprite("sonic", (short) 0, (short) 0);
        leader.setGameRulesForTest(GameRules.SONIC_3K);
        leader.setAir(false);
        var services = new TestObjectServices().withIsolatedObjectManager();
        var capsule = new MhzEndBossEggCapsuleInstance(0x4640, 0x0320);
        capsule.setServices(services);
        services.objectManager().addDynamicObject(capsule);

        capsule.onPieceContact(1, leader, new SolidContact(true, false, false, true, false), 1);
        for (int dispatch = 1; dispatch <= 0x45; dispatch++) {
            capsule.update(dispatch, leader);
        }
        assertTrue(leader.isObjectControlSuppressesMovement(), "Set_PlayerEndingPose still pins Sonic");

        leader.setLogicalInputState(false, false, false, true, true, true);
        leader.recordFollowerHistoryForTick();

        assertEquals(AbstractPlayableSprite.INPUT_RIGHT | AbstractPlayableSprite.INPUT_JUMP,
                leader.getInputHistory(0), "Sonic_RecordPos keeps Ctrl_1_logical live during the ending pose");
        assertTrue(leader.getJumpPressHistory(0), "the jump edge remains available to the delayed follower");
    }
}
