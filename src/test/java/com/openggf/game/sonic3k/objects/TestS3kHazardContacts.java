package com.openggf.game.sonic3k.objects;

import com.openggf.game.solid.ContactKind;
import com.openggf.game.solid.PlayerSolidContactResult;
import com.openggf.game.solid.PostContactState;
import com.openggf.game.solid.PreContactState;
import com.openggf.game.solid.SolidCheckpointBatch;
import com.openggf.game.sonic3k.Sonic3kObjectArtKeys;
import com.openggf.game.sonic3k.constants.Sonic3kZoneIds;
import com.openggf.level.objects.ObjectPlayerQuery;
import com.openggf.level.objects.ObjectServices;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.SolidContact;
import com.openggf.level.objects.TouchResponseProvider;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class TestS3kHazardContacts {
    private static final SolidContact UNDERSIDE = new SolidContact(false, false, true, false, false);
    private static final SolidContact SIDE = new SolidContact(false, true, false, false, false);
    private final AbstractPlayableSprite player = mock(AbstractPlayableSprite.class);
    private final ObjectServices services = mock(ObjectServices.class, RETURNS_DEEP_STUBS);

    TestS3kHazardContacts() {
        when(services.playerQuery()).thenReturn(new ObjectPlayerQuery(() -> player, List::of));
        when(player.getCentreX()).thenReturn((short) 127);
        when(player.getCentreY()).thenReturn((short) 128);
    }

    private static ObjectSpawn spawn(int subtype, int flags) {
        return new ObjectSpawn(128, 128, 0, subtype, flags, false, 128);
    }

    @Test
    void fastRollDoesNotBreakASwitchControlledWall() {
        var wall = new BreakableWallObjectInstance(spawn(0x80, 0), Sonic3kZoneIds.ZONE_AIZ);
        wall.setServices(services);
        var roll = new PreContactState((short) 0x600, (short) 0, true, 2);
        var hit = new PlayerSolidContactResult(ContactKind.SIDE, false, false, true, false,
                roll, PostContactState.ZERO, 1);
        when(services.solidExecution().resolveSolidNowAll()).thenReturn(new SolidCheckpointBatch(wall, Map.of(player, hit)));
        wall.update(1, player);
        verify(services.solidExecution()).resolveSolidNowAll();
        assertTrue(wall.isSolidFor(player));
        assertFalse(wall.isDestroyed());
    }

    @Test
    void hurtPlayerCannotBeBouncedByTriangle() {
        var bumper = new CnzTriangleBumperObjectInstance(spawn(32, 0));
        bumper.setServices(services);
        when(player.isHurt()).thenReturn(true);
        bumper.update(1, player);
        verify(player, never()).setXSpeed(anyShort());
    }

    @Test
    void vacuumOnlyBoostsAfterRecovery() {
        var tube = new CnzVacuumTubeInstance(spawn(0, 1));
        tube.setServices(services);
        when(player.isHurt()).thenReturn(true);
        tube.update(1, player);
        verify(player, never()).setXSpeed(anyShort());
        when(player.isHurt()).thenReturn(false);
        tube.update(2, player);
        verify(player).setXSpeed((short) 0x1000);
    }

    @Test
    void hurtPlayerCannotStartAVerticalLift() {
        var tube = new CnzVacuumTubeInstance(spawn(1, 0));
        tube.setServices(services);
        when(player.isHurt()).thenReturn(true);
        tube.update(1, player);
        verify(player, never()).setAir(true);
        when(player.isHurt()).thenReturn(false);
        tube.update(2, player);
        verify(player).setAir(true);
    }

    @Test
    void movingSpikesOnlyHurtOnTheSide() {
        var spikes = new MGZMovingSpikePlatformObjectInstance(spawn(0, 0));
        when(player.isCpuControlled()).thenReturn(true);
        when(player.getCentreY()).thenReturn((short) 160);
        spikes.onSolidContact(player, UNDERSIDE, 0);
        verify(player, never()).applyHurt(anyInt());
        spikes.onSolidContact(player, SIDE, 1);
        verify(player).applyHurt(anyInt());
    }

    @Test
    void pillarBacksOutTheEntireVelocityBeforeDamage() {
        var pillar = new MGZLBZSmashingPillarObjectInstance(spawn(0, 0));
        pillar.setServices(services);
        when(player.isCpuControlled()).thenReturn(true);
        when(player.getYSpeed()).thenReturn((short) 0x123);
        pillar.onSolidContact(player, UNDERSIDE, 1);
        verify(player).move((short) 0, (short) -0x123);
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 1, 2, 3})
    void onlyFlippedHiddenHazardsSkipFirstContact(int flags) {
        var s = spawn(0, flags);
        for (var block : List.of(new Sonic3kInvisibleHurtBlockHObjectInstance(s),
                new Sonic3kInvisibleHurtBlockVObjectInstance(s), new Sonic3kInvisibleLavaBlockObjectInstance(s),
                new Sonic3kInvisibleShockBlockObjectInstance(s))) {
            block.update(1, player);
            assertEquals(flags == 0, block.isSolidFor(player), block.getClass().getSimpleName());
            var firstPass = block.captureRewindState();
            block.update(2, player);
            assertTrue(block.isSolidFor(player));
            block.restoreRewindState(firstPass);
            assertEquals(flags == 0, block.isSolidFor(player));
            block.update(2, player);
            assertTrue(block.isSolidFor(player));
        }
    }

    @Test
    void carriedPlayerStillTriggersTheTrapDoor() {
        var door = new CnzTrapDoorInstance(spawn(0, 0));
        door.setServices(services);
        when(player.isObjectControlled()).thenReturn(true);
        when(player.getCentreY()).thenReturn((short) 129);
        door.update(1, player);
        assertEquals(1, door.getRenderFrameForTest());
    }

    private static MhzMinibossInstance mushroomHillBoss() {
        return new MhzMinibossInstance(new ObjectSpawn(128, 128, 0, 0, 0, false, 0));
    }

    @ParameterizedTest
    @ValueSource(ints = {3, 4})
    void fatalHitRetiresShardAndSplinterWhileTheBossIsStillPresent(int tick) {
        var boss = mushroomHillBoss();
        var shard = new MhzMinibossEscapeShardInstance(128, 128, boss);
        var splinter = new MhzMinibossEscapeShardSplinterInstance(shard);
        shard.setServices(services);
        splinter.setServices(services);
        shard.update(2, player);
        splinter.update(2, player);
        assertEquals(0x8B, shard.getCollisionFlags());
        assertEquals(0x9A, splinter.getCollisionFlags());

        boss.getState().defeated = true;
        assertFalse(boss.isDestroyed());
        shard.update(tick, player);
        splinter.update(tick, player);
        assertTrue(shard.isDestroyed());
        assertTrue(splinter.isDestroyed());
        assertEquals(0, shard.getCollisionFlags());
        assertFalse(splinter.publishesTouchResponseListEntryThisFrame());
    }

    @Test
    void escapeShardUsesBossArtAndPublishesTouch() {
        var shard = new MhzMinibossEscapeShardInstance(128, 128, mushroomHillBoss());
        var renderer = services.renderManager().getRenderer(Sonic3kObjectArtKeys.MHZ_MINIBOSS);
        when(renderer.isReady()).thenReturn(true);
        shard.setServices(services);
        shard.update(1, player);
        shard.appendRenderCommands(List.of());
        verify(renderer).drawFrameIndex(0x18, shard.getX(), shard.getY(), false, false);
        assertEquals(0x8B, assertInstanceOf(TouchResponseProvider.class, shard).getCollisionFlags());
    }

    @Test
    void splinterOnlyPublishesOnEvenInterrupts() {
        var shard = new MhzMinibossEscapeShardInstance(128, 128, mushroomHillBoss());
        var splinter = new MhzMinibossEscapeShardSplinterInstance(shard);
        splinter.setServices(services);
        var touch = assertInstanceOf(TouchResponseProvider.class, splinter);
        splinter.update(2, null);
        assertEquals(0x9A, touch.getCollisionFlags());
        assertTrue(splinter.publishesTouchResponseListEntryThisFrame());
        var even = splinter.captureRewindState();
        splinter.update(3, null);
        assertEquals(0, touch.getCollisionFlags());
        assertFalse(splinter.publishesTouchResponseListEntryThisFrame());
        splinter.restoreRewindState(even);
        assertEquals(0x9A, touch.getCollisionFlags());
        splinter.update(3, null);
        assertFalse(splinter.publishesTouchResponseListEntryThisFrame());
    }
}
