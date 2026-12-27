package com.openggf.game.sonic2.objects;

import com.openggf.game.sonic2.ButtonVineTriggerManager;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.TestObjectServices;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class TestMovingVine {
    private final AbstractPlayableSprite rider = mock(AbstractPlayableSprite.class);
    private final MovingVineObjectInstance vine = new MovingVineObjectInstance(
            new ObjectSpawn(160, 112, 0x80, 0x83, 0, false, 0), "vine");
    private final ButtonVineTriggerManager.Snapshot original = ButtonVineTriggerManager.snapshot();

    @BeforeEach
    void enterGrabRange() {
        ButtonVineTriggerManager.setTrigger(3, false);
        vine.setServices(new TestObjectServices());
        when(rider.getCentreX()).thenReturn((short) 160);
        when(rider.getCentreY()).thenAnswer(call -> (short) (vine.getY() + 0x94));
    }

    @AfterEach
    void restoreSwitches() {
        ButtonVineTriggerManager.restore(original);
    }

    @Test
    void jumpReleaseAllowsARegrabOnTheEighteenthTick() {
        vine.update(0, rider);
        assertTrue(ButtonVineTriggerManager.getTrigger(3));
        when(rider.isRawControllerJumpJustPressed()).thenReturn(true, false);
        vine.update(1, rider);
        for (int tick = 2; tick < 19; tick++) vine.update(tick, rider);
        assertFalse(ButtonVineTriggerManager.getTrigger(3));
        vine.update(19, rider);
        assertTrue(ButtonVineTriggerManager.getTrigger(3));
    }

    @Test
    void deadOrFullyControlledPlayersCannotGrabTheVine() {
        when(rider.getDead()).thenReturn(true, false);
        vine.update(0, rider);
        assertFalse(ButtonVineTriggerManager.getTrigger(3));
        when(rider.isObjectControlled()).thenReturn(true);
        when(rider.isTouchResponseSuppressedByObjectControl()).thenReturn(true);
        vine.update(1, rider);
        assertFalse(ButtonVineTriggerManager.getTrigger(3));
    }

    @Test
    void forcedReleaseLeavesTheButtonAsserted() {
        vine.update(0, rider);
        assertTrue(ButtonVineTriggerManager.getTrigger(3));
        when(rider.getDead()).thenReturn(true);
        vine.update(1, rider);
        assertTrue(ButtonVineTriggerManager.getTrigger(3));
    }
}
