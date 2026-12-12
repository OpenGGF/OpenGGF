package com.openggf.level.objects.mod;

import com.openggf.level.objects.TouchCategory;
import com.openggf.level.objects.TouchResponseResult;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class TestModTouchPolicy {

    @Test
    void playerHitEditValidatesBoundsAndFactories() {
        PlayerHitEdit survive = PlayerHitEdit.survive(12, ShieldChange.REMOVE, 60);
        assertEquals(HitDisposition.SURVIVE, survive.disposition());
        assertEquals(12, survive.ringsAfter());
        assertEquals(ShieldChange.REMOVE, survive.shield());
        assertEquals(60, survive.recoveryFrames());
        assertEquals(HitKnockback.NONE, survive.knockback());

        PlayerHitEdit lethal = PlayerHitEdit.lethal();
        assertEquals(HitDisposition.DIE, lethal.disposition());
        assertEquals(0, lethal.ringsAfter());
        assertEquals(ShieldChange.REMOVE, lethal.shield());

        assertThrows(IllegalArgumentException.class,
                () -> PlayerHitEdit.survive(-1, ShieldChange.KEEP, 0));
        assertThrows(IllegalArgumentException.class,
                () -> PlayerHitEdit.survive(1000, ShieldChange.KEEP, 0));
        assertThrows(IllegalArgumentException.class,
                () -> PlayerHitEdit.survive(10, ShieldChange.KEEP, -1));
        assertThrows(IllegalArgumentException.class,
                () -> PlayerHitEdit.survive(10, ShieldChange.KEEP, 4000));
    }

    @Test
    void pickupRewardValidatesBoundsAndFactories() {
        PickupReward rings = PickupReward.rings(10);
        assertEquals(10, rings.addRings());
        assertEquals(ShieldChange.KEEP, rings.shield());

        PickupReward shield = PickupReward.standardShield();
        assertEquals(0, shield.addRings());
        assertEquals(ShieldChange.GRANT_STANDARD, shield.shield());

        assertThrows(IllegalArgumentException.class, () -> PickupReward.rings(-1));
        assertThrows(IllegalArgumentException.class, () -> PickupReward.rings(1000));
    }

    @Test
    void touchResolutionFactoriesAndContactContracts() {
        TouchPlayerFacts facts = new TouchPlayerFacts(
                0, 100, 200, 25, 0, true, false, false, false, false, false, false, true, false);
        TouchResponseResult result = new TouchResponseResult(0x0B, 8, 8, TouchCategory.HURT, 0);
        TouchContact contact = new TouchContact(facts, result, 42);

        assertEquals(TouchResolution.nativeDispatch(), TouchResolution.nativeDispatch());

        TouchResolution replaced = TouchResolution.replaceHit(
                PlayerHitEdit.survive(25, ShieldChange.REMOVE, 60), true);
        assertInstanceOf(TouchResolution.ReplacedHit.class, replaced);
        assertTrue(((TouchResolution.ReplacedHit) replaced).consumeObject());

        TouchResolution pickup = TouchResolution.pickup(PickupReward.rings(1), true);
        assertInstanceOf(TouchResolution.SpecialPickup.class, pickup);
        assertEquals(1, ((TouchResolution.SpecialPickup) pickup).reward().addRings());

        TouchOutcome outcome = new TouchOutcome(contact, TouchEffect.REPLACED_HIT, facts, true);
        assertEquals(TouchEffect.REPLACED_HIT, outcome.effect());
        assertTrue(outcome.objectConsumed());
    }
}
