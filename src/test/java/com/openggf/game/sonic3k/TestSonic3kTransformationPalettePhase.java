package com.openggf.game.sonic3k;

import com.openggf.game.GameServices;
import com.openggf.game.sonic3k.constants.Sonic3kZoneIds;
import com.openggf.sprites.playable.SuperState;
import com.openggf.tests.HeadlessTestFixture;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@RequiresRom(SonicGame.SONIC_3K)
class TestSonic3kTransformationPalettePhase {
    @Test
    void sonicKeepsObjectControlUntilTheNextAnPalPass() {
        var fixture = HeadlessTestFixture.builder()
                .withSkippedZoneIntro()
                .withZoneAndAct(Sonic3kZoneIds.ZONE_LBZ, 0)
                .build();
        fixture.stepIdleFrames(0x16); // Complete the stock level-entry palette fade.
        var sonic = fixture.sprite();
        // A fresh LBZ1 start runs Obj_LevelIntro_PlayerLaunchFromGround, which holds
        // Sonic under object_control until loc_39AD2 clears it on landing
        // (sonic3k.asm:77253-77330). Transform only once that intro has released him.
        for (int frame = 0; frame < 0x200 && sonic.isObjectControlled(); frame++) {
            fixture.stepIdleFrames(1);
        }
        assertFalse(sonic.isObjectControlled(), "the LBZ1 ground-launch intro must release Sonic");
        var controller = sonic.getSuperStateController();
        var events = GameServices.level().getGameModule().getLevelEventProvider();
        for (int i = 0; i < 7; i++) {
            GameServices.gameState().markEmeraldCollected(i);
        }
        sonic.setRingCount(50);

        // Sonic_Transform runs during player dispatch, after this frame's AnPal pass.
        events.updatePrePhysics();
        assertTrue(controller.activateFromAirAbility());
        controller.update();

        // SuperHyper_PalCycle_FadeIn (sonic3k.asm:4647-4672): first expiry
        // on pass 16, then five more expiries on every second pass.
        fixture.stepIdleFrames(25);
        assertEquals(SuperState.TRANSFORMING, controller.getState());
        assertTrue(sonic.isObjectControlled(), "later object slots still see the freeze");

        events.updatePrePhysics();
        assertEquals(SuperState.SUPER, controller.getState());
        assertFalse(sonic.isObjectControlled(), "AnPal releases control before player dispatch");
    }
}
