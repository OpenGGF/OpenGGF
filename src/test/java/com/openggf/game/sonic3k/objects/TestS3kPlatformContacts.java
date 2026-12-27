package com.openggf.game.sonic3k.objects;

import com.openggf.game.solid.ContactKind;
import com.openggf.game.solid.PlayerSolidContactResult;
import com.openggf.game.solid.PostContactState;
import com.openggf.game.solid.PreContactState;
import com.openggf.game.solid.SolidCheckpointBatch;
import com.openggf.game.sonic3k.Sonic3kObjectArtKeys;
import com.openggf.level.objects.ObjectPlayerQuery;
import com.openggf.level.objects.ObjectServices;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.SolidContact;
import com.openggf.level.objects.SolidObjectParams;
import com.openggf.physics.ObjectTerrainUtils;
import com.openggf.physics.TerrainCheckResult;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class TestS3kPlatformContacts {
    private final AbstractPlayableSprite lead = mock(AbstractPlayableSprite.class);
    private final AbstractPlayableSprite partner = mock(AbstractPlayableSprite.class);
    private final ObjectServices services = mock(ObjectServices.class, RETURNS_DEEP_STUBS);

    TestS3kPlatformContacts() {
        when(services.playerQuery()).thenReturn(new ObjectPlayerQuery(() -> lead, () -> List.of(partner)));
    }

    private static ObjectSpawn spawn(int subtype, int flags) {
        return new ObjectSpawn(128, 128, 0, subtype, flags, false, 0);
    }

    @Test
    void onlyTheRiderCanBeCrushedByTheCeiling() {
        var lift = new FloatingPlatformObjectInstance(spawn(7, 0));
        lift.setServices(services);
        when(services.objectManager().isAnyPlayerRiding(lift)).thenReturn(true);
        when(services.objectManager().hasObjectStandingBit(partner, lift)).thenReturn(true);
        when(lead.getCentreX()).thenReturn((short) 120);
        when(partner.getCentreX()).thenReturn((short) 132);
        try (var terrain = mockStatic(ObjectTerrainUtils.class)) {
            terrain.when(() -> ObjectTerrainUtils.checkCeilingDist(anyInt(), anyInt(), anyInt()))
                    .thenAnswer(call -> (int) call.getArgument(0) == 128
                            ? TerrainCheckResult.noCollision() : new TerrainCheckResult(-1, (byte) 0, 0));
            lift.update(1, lead);
            lift.update(2, lead);
        }
        verify(partner).applyCrushDeath();
        verify(lead, never()).applyCrushDeath();
    }

    @Test
    void rockBouncesOnlyTheStandingRoller() {
        var rock = new AizLrzRockObjectInstance(spawn(1, 0));
        rock.setServices(services);
        var roller = new PreContactState((short) 0, (short) 0, true, 2);
        when(services.solidExecution().resolveSolidNowAll()).thenReturn(new SolidCheckpointBatch(rock, Map.of(
                lead, standing(PreContactState.ZERO), partner, standing(roller))));
        rock.update(1, lead);
        verify(partner).setYSpeed((short) -0x300);
        verify(lead, never()).setYSpeed(anyShort());
        verify(lead).setAir(true);
        verify(partner).setAir(true);
    }

    private static PlayerSolidContactResult standing(PreContactState before) {
        return new PlayerSolidContactResult(ContactKind.TOP, true, false, false, false,
                before, PostContactState.ZERO, 0);
    }

    @Test
    void tubeWaitsForTheLeadEvenWithThePartnerInside() {
        var lift = new LbzTubeElevatorInstance(spawn(0, 0));
        lift.setServices(services);
        var open = lift.getSolidParams();
        var platform = new SolidContact(true, false, false, false, false, 0, false);
        when(partner.getCentreX()).thenReturn((short) 128);
        when(partner.getCentreY()).thenReturn((short) 128);
        lift.onSolidContact(partner, platform, 0);
        verify(partner).setObjectMappingFrameControl(true);
        lift.update(1, lead);
        assertEquals(open, lift.getSolidParams());
        when(lead.getCentreX()).thenReturn((short) 128);
        when(lead.getCentreY()).thenReturn((short) 128);
        lift.onSolidContact(lead, platform, 1);
        lift.update(2, lead);
        assertNotEquals(open, lift.getSolidParams());
    }

    @Test
    void uprightBridgeUsesTheTallSolidBox() {
        var bridge = new AizDrawBridgeObjectInstance(spawn(0, 1));
        assertTrue(bridge.isSolidFor(lead));
        assertEquals(SolidObjectParams.of(0x13, 0x60, 0x61), bridge.getSolidParams());
    }

    @Test
    void leftBridgeTurnsThroughThirtyTwoStepsAndTruncatesLogOffsets() {
        var bridge = new AizDrawBridgeObjectInstance(spawn(0, 1));
        bridge.setServices(services);
        when(services.solidExecution().resolveSolidNowAll()).thenReturn(new SolidCheckpointBatch(bridge, Map.of()));
        var renderer = services.renderManager().getRenderer(Sonic3kObjectArtKeys.AIZ_DRAW_BRIDGE);
        when(renderer.isReady()).thenReturn(true);
        Aiz2BossEndSequenceState.reset();
        try {
            Aiz2BossEndSequenceState.triggerBridgeDrop();
            bridge.update(1, lead);
            bridge.appendRenderCommands(List.of());
            // Angle $BE. The second log is floor(-12 * 32 / 256) pixels left of the pivot.
            verify(renderer).drawFrameIndex(1, 126, 96, false, false);
            assertEquals(SolidObjectParams.of(0x6B, 8, 8), bridge.getSolidParams());
            for (int i = 2; i <= 32; i++) bridge.update(i, lead);
            bridge.appendRenderCommands(List.of());
            verify(renderer).drawFrameIndex(1, 96, 128, false, false);
        } finally {
            Aiz2BossEndSequenceState.reset();
        }
    }
}
