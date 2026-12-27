package com.openggf.game.sonic3k.objects;

import com.openggf.level.objects.ObjectServices;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import org.junit.jupiter.api.Test;

import static com.openggf.game.sonic3k.objects.RiderTestAccess.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class TestS3kRiderRelease {
    private static ObjectSpawn spawn(int subtype, int flags) {
        return new ObjectSpawn(128, 128, 0, subtype, flags, false, 0);
    }

    @Test
    void bumperUsesTheCurrentLevelClock() {
        var svc = mock(ObjectServices.class, RETURNS_DEEP_STUBS);
        when(svc.objectManager()).thenReturn(null);
        var bumper = new CnzBumperObjectInstance(spawn(0x40, 0));
        bumper.setServices(svc);
        when(svc.levelManager().getFrameCounter()).thenReturn(0x1ff);
        var player = mock(AbstractPlayableSprite.class);
        bumper.update(0, player);
        var position = bumper.getMultiTouchRegions()[0];
        when(player.getCentreX()).thenReturn((short) (position.x() - 1));
        when(player.getCentreY()).thenReturn((short) position.y());
        bumper.onTouchResponse(player, null, 0);
        bumper.update(0, player);
        // Level_frame_counter high byte = 1. GetSineCosine(1) gives sine 6.
        verify(player).setYSpeed((short) -42);
    }

    @Test
    void loopSkipsDebugAndRetainsAdditionalRiders() throws Exception {
        var loop = new HCZTwistingLoopObjectInstance(spawn(0, 0));
        var player = mock(AbstractPlayableSprite.class);
        when(player.isDebugMode()).thenReturn(true);
        when(player.getCentreX()).thenReturn((short) 128);
        when(player.getCentreY()).thenReturn((short) 128);
        call(loop, "phaseDetect", player, get(loop, "p1State"));
        assertFalse(loop.isPersistent());
        var ctor = get(loop, "p1State").getClass().getDeclaredConstructor();
        ctor.setAccessible(true);
        var extension = ctor.newInstance();
        set(extension, "phase", 2);
        attachExtraRider(loop, player, extension);
        assertTrue(loop.isPersistent());
        set(extension, "phase", 0);
        assertFalse(loop.isPersistent());
    }

    @Test
    void freezerStopsAndItsOldCloudStaysSpent() throws Exception {
        var freezer = new IczFreezerObjectInstance(spawn(0, 0));
        var svc = mock(ObjectServices.class, RETURNS_DEEP_STUBS);
        freezer.setServices(svc);
        call(freezer, "stopFrostCycle");
        verify(svc).playSfx(com.openggf.game.sonic3k.audio.Sonic3kSmpsConstants.CMD_STOP_SFX);
        var cloud = freezer.createCaptureCloudForTesting(100, 100, false);
        cloud.update(1, null);
        set(freezer, "freezeJetActive", true);
        set(cloud, "offPhaseDelay", -1);
        cloud.update(2, null);
        assertTrue(cloud.isDestroyed());
    }

    @Test
    void frozenKnucklesUsesHisFacingAndCentreOffset() throws Exception {
        var player = new com.openggf.sprites.playable.Knuckles("knuckles", (short) 0, (short) 0);
        player.setRenderFlips(true, false);
        var ice = new IczFreezerObjectInstance.FrozenPlayerBlock(player, 100, 100, 80, true);
        var svc = mock(ObjectServices.class, RETURNS_DEEP_STUBS);
        ice.setServices(svc);
        var renderer = mock(com.openggf.level.render.PatternSpriteRenderer.class);
        when(svc.renderManager().getRenderer(anyString())).thenReturn(renderer);
        when(renderer.isReady()).thenReturn(true);
        call(ice, "syncCapturedPlayer");
        assertEquals(104, player.getCentreX());
        assertEquals(102, player.getCentreY());
        player.setRenderFlips(false, false);
        call(ice, "syncCapturedPlayer");
        assertEquals(96, player.getCentreX());
        assertEquals(102, player.getCentreY());
        ice.appendRenderCommands(new java.util.ArrayList<>());
        verify(renderer).drawFrameIndex(anyInt(), eq(100), eq(100), eq(true), eq(false), anyInt());
    }

    @Test
    void additionalCupRiderKeepsAnIndependentCooldown() throws Exception {
        var cup = new LbzCupElevatorInstance(spawn(0, 0));
        var player = mock(AbstractPlayableSprite.class);
        var ctor = get(cup, "p1").getClass().getDeclaredConstructor();
        ctor.setAccessible(true);
        var extra = ctor.newInstance();
        set(extra, "cooldown", 7);
        attachExtraRider(cup, player, extra);
        set(cup, "angleWord", 0);
        assertFalse(cup.isSolidFor(player));
        set(extra, "cooldown", 0);
        assertTrue(cup.isSolidFor(player));
    }

    @Test
    void grabbedPlayerLeavesTheTopAfterScrollingOffscreen() throws Exception {
        var top = new MGZTopPlatformObjectInstance(spawn(0, 0));
        top.setServices(mock(ObjectServices.class, RETURNS_DEEP_STUBS));
        var rider = mock(AbstractPlayableSprite.class);
        call(top, "runPlayerStateMachine", rider, false);
        var state = ((java.util.Map<?, ?>) get(top, "playerStates")).get(rider);
        set(state, "routine", 4);
        when(rider.hasRenderFlagOnScreenState()).thenReturn(true);
        call(top, "runPlayerStateMachine", rider, false);
        assertNotEquals(4, get(state, "routine"));
    }

    @SuppressWarnings("unchecked")
    private static void attachExtraRider(Object owner, AbstractPlayableSprite player, Object state) throws Exception {
        var riders = (java.util.Map<AbstractPlayableSprite, Object>) get(owner, "extensionStates");
        riders.put(player, state);
    }
}
