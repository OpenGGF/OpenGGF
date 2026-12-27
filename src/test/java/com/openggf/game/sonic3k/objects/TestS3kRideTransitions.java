package com.openggf.game.sonic3k.objects;

import com.openggf.game.sonic3k.constants.Sonic3kZoneIds;
import com.openggf.level.objects.ObjectServices;
import com.openggf.level.objects.SolidContact;
import com.openggf.tests.TestablePlayableSprite;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import org.junit.jupiter.api.Test;

import static com.openggf.game.sonic3k.objects.RiderTestAccess.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class TestS3kRideTransitions {
    private static ObjectSpawn spawn(int subtype, int flags) {
        return new ObjectSpawn(128, 128, 0, subtype, flags, false, 0);
    }

    @Test
    void ordinaryIceCapBridgeAnimatesUnderTheMovingLeaderAlone() throws Exception {
        var bridge = new TensionBridgeObjectInstance(new ObjectSpawn(0x1768, 128, 0, 8, 0, false, 0));
        var services = mock(ObjectServices.class, RETURNS_DEEP_STUBS);
        bridge.setServices(services);
        var leader = mock(AbstractPlayableSprite.class);
        when(services.romZoneId()).thenReturn(Sonic3kZoneIds.ZONE_ICZ);
        when(services.playerQuery().nativeP2OrNull()).thenReturn(null);
        when(services.objectManager().isAnyPlayerRiding(bridge)).thenReturn(true);
        when(services.objectManager().isRidingObject(leader, bridge)).thenReturn(true);
        when(leader.getCentreX()).thenReturn((short) 0x1768, (short) 0x1778);
        bridge.update(1, leader);
        int[] frames = (int[]) get(bridge, "segmentFrames");
        assertEquals(0, frames[4]);
        when(leader.getXSpeed()).thenReturn((short) 0x100);
        bridge.update(2, leader);
        assertEquals(2, frames[5]);
        assertEquals(0, frames[4]);
    }

    @Test
    void cannonWaitsForAllPuffsBeforeTurningBack() throws Exception {
        var cannon = new CnzCannonInstance(spawn(0, 0));
        set(cannon, "state", 3);
        set(cannon, "spinAngle", 64);
        set(cannon, "chamberFrame", 8);
        set(cannon, "stateTimer", 15);
        var svc = mock(ObjectServices.class, RETURNS_DEEP_STUBS);
        when(svc.levelManager().getFrameCounter()).thenReturn(1);
        cannon.setServices(svc);
        for (int i = 0; i < 16; i++) {
            cannon.update(1, null);
        }
        assertEquals(64, cannon.getSpinAngle());
        assertEquals(8, cannon.getRenderFrameForTest());
        assertFalse(cannon.isSolidFor(null));
        cannon.update(1, null);
        assertEquals(66, cannon.getSpinAngle());
        for (int tick = 0; tick < 128 && !cannon.isSolidFor(null); tick++) {
            cannon.update(1, null);
        }
        assertTrue(cannon.isSolidFor(null));
        assertEquals(4, cannon.getRenderFrameForTest());
        int returnedAngle = cannon.getSpinAngle();
        assertNotEquals(0, returnedAngle);
        var leader = new TestablePlayableSprite("sonic", (short) 128, (short) 80);
        cannon.onSolidContact(leader, new SolidContact(true, false, false, true, false), 0);
        assertFalse(cannon.isSolidFor(null));
        assertEquals(returnedAngle, cannon.getSpinAngle());
    }

    @Test
    void heldJumpDoesNotReleaseTheHand() throws Exception {
        var hand = new HCZHandLauncherObjectInstance(spawn(0, 0));
        hand.setServices(mock(ObjectServices.class, RETURNS_DEEP_STUBS));
        var state = ((Object[]) get(hand, "nativeStates"))[0];
        set(state, "grabbed", true);
        var p = mock(AbstractPlayableSprite.class);
        when(p.isJumpPressed()).thenReturn(true);
        call(hand, "processButtonCheckForPlayer", p, state);
        assertEquals(true, get(state, "grabbed"));
        verify(p, never()).setYSpeed(anyShort());
        when(p.isLogicalJumpPressActive()).thenReturn(true);
        call(hand, "processButtonCheckForPlayer", p, state);
        assertEquals(false, get(state, "grabbed"));
        verify(p).setYSpeed(anyShort());
    }

    @Test
    void vortexIncludesTheCentreAtItsBoundary() throws Exception {
        var boss = new HczMinibossInstance(spawn(0, 0));
        var p = mock(AbstractPlayableSprite.class);
        int edge = (int) call(boss, "getWaterEffectY") - 32;
        when(p.getY()).thenReturn((short) (edge - 16));
        when(p.getCentreY()).thenReturn((short) edge);
        when(p.getCentreX()).thenReturn((short) 128);
        call(boss, "applyVortexPullTo", p);
        verify(p).setAir(true);
    }

    @Test
    void upCountsAsDirectionalGrappleRelease() throws Exception {
        var hook = new LbzLoweringGrappleObjectInstance(spawn(0, 0));
        var p = mock(AbstractPlayableSprite.class);
        call(hook, "releaseJumpingPlayer", p, 0, 1, AbstractPlayableSprite.INPUT_UP);
        assertEquals(60, ((int[]) get(hook, "cooldown"))[0]);
    }

    @Test
    void rideGrappleCanGrabAsTheCooldownReachesZero() throws Exception {
        var p = mock(AbstractPlayableSprite.class);
        var ride = new LbzRideGrappleInstance(new ObjectSpawn(128, 128, 0, 0, 0, false, 0));
        var state = get(ride, "p1");
        set(state, "releaseCooldown", 1);
        when(p.getCentreX()).thenReturn((short) 128);
        when(p.getCentreY()).thenReturn((short) 152);
        call(ride, "updateHeldOrCapture", state, p);
        assertEquals(true, get(state, "grabbed"));
    }

    @Test
    void loopMovesOneLastTimeOnRelease() throws Exception {
        var loop = new MGZTwistingLoopObjectInstance(spawn(0, 0));
        var state = get(loop, "player1");
        set(state, "releaseFrames", 1);
        var p = mock(AbstractPlayableSprite.class);
        when(p.getYSpeed()).thenReturn((short) -0x138);
        call(loop, "updateReleasedPlayer", 9, p, state);
        verify(p).releaseFromObjectControl(9);
        verify(p).move((short) 0, (short) -0x138);
        verify(p).setYSpeed((short) -0x100);
    }

    @Test
    void barJumpKeepsTheStandingCentre() throws Exception {
        var bar = new MhzSwingBarVerticalObjectInstance(spawn(0, 0));
        var ctor = Class.forName(MhzSwingBarVerticalObjectInstance.class.getName() + "$BarState").getDeclaredConstructor();
        ctor.setAccessible(true);
        var player = new com.openggf.sprites.playable.Sonic("sonic", (short) 128,(short) 128);
        short centre = player.getCentreY();
        call(bar, "releaseWithJump", player, ctor.newInstance());
        assertEquals(centre, player.getCentreY());
        assertTrue(player.getRolling());
    }

    @Test
    void walkingPartnerAloneMovesTheRope() throws Exception {
        var rope = new TensionBridgeObjectInstance(spawn(0x88, 0));
        var svc = mock(ObjectServices.class, RETURNS_DEEP_STUBS);
        rope.setServices(svc);
        var p1 = mock(com.openggf.game.PlayableEntity.class);
        var p2 = mock(com.openggf.game.PlayableEntity.class);
        when(svc.romZoneId()).thenReturn(5);
        when(svc.playerQuery().nativeP2OrNull()).thenReturn(p2);
        when(svc.objectManager().isAnyPlayerRiding(rope)).thenReturn(true);
        when(svc.objectManager().isRidingObject(p2, rope)).thenReturn(true);
        when(p1.getCentreX()).thenReturn((short) 200);
        when(p2.getCentreX()).thenReturn((short) 128);
        when(p2.getXSpeed()).thenReturn((short) 256);
        rope.update(1, p1);
        assertEquals(1, get(rope, "playerSegmentIndex"));
        int index = (int) get(rope, "sidekickSegmentIndex");
        assertTrue(java.lang.reflect.Array.getInt(get(rope, "segmentFrames"), index) > 0);
    }

    @Test
    void cylinderTransfersAndClearsPendingRelease() throws Exception {
        var cylinder = new CnzCylinderInstance(spawn(0, 0));
        var one = get(cylinder, "playerOneSlot");
        var two = get(cylinder, "playerTwoSlot");
        set(two, "externalAirRetirePending", true);
        call(cylinder, "copySlot", one, two);
        assertEquals(false, get(two, "externalAirRetirePending"));
        set(two, "externalAirRetirePending", true);
        call(cylinder, "resetSlot", two);
        assertEquals(false, get(two, "externalAirRetirePending"));
    }

    @Test
    void partnerCannotShatterBridgeWhenLeaderIsStanding() throws Exception {
        var svc = mock(ObjectServices.class, RETURNS_DEEP_STUBS);
        when(svc.romZoneId()).thenReturn(com.openggf.game.sonic3k.constants.Sonic3kZoneIds.ZONE_MGZ);
        when(svc.objectManager()).thenReturn(null);
        var bridge = new CollapsingBridgeObjectInstance(spawn(0x20, 0));
        bridge.setServices(svc);
        assertTrue(bridge.isMgzStompMode());
        var lead = mock(AbstractPlayableSprite.class);
        var partner = mock(AbstractPlayableSprite.class);
        when(partner.isWallCling()).thenReturn(true);
        when(svc.playerQuery()).thenReturn(new com.openggf.level.objects.ObjectPlayerQuery(
                () -> lead, () -> java.util.List.of(partner)));
        var top = mock(com.openggf.game.solid.PlayerSolidContactResult.class);
        when(top.standingNow()).thenReturn(true);
        when(svc.solidExecution().resolveSolidNowAll()).thenReturn(new com.openggf.game.solid.SolidCheckpointBatch(
                bridge, java.util.Map.of(lead, top, partner, top)));
        bridge.update(1, lead);
        verify(lead, never()).setOnObject(false);
        verify(partner, never()).setOnObject(false);
    }
}
