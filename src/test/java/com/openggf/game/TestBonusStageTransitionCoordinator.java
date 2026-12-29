package com.openggf.game;

import com.openggf.camera.Camera;
import com.openggf.level.LevelManager;
import com.openggf.level.WaterSystem;
import com.openggf.level.objects.ObjectManager;
import com.openggf.level.objects.PersistentRespawnState;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.ArgumentMatchers.anyShort;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class TestBonusStageTransitionCoordinator {
    private final BonusStageTransitionCoordinator coordinator =
            new BonusStageTransitionCoordinator();

    @Test
    void captureEntryKeepsTheSavedPostAndItsActivationMark() {
        LevelManager level = mock(LevelManager.class);
        LevelState levelState = mock(LevelState.class);
        RespawnState checkpoint = mock(RespawnState.class);
        Camera camera = mock(Camera.class);
        WaterSystem water = mock(WaterSystem.class);
        AbstractPlayableSprite playable = mock(AbstractPlayableSprite.class);
        AbstractLevelEventManager events = mock(AbstractLevelEventManager.class);

        when(level.getCurrentZone()).thenReturn(3);
        when(level.getCurrentAct()).thenReturn(1);
        when(level.getApparentAct()).thenReturn(0);
        when(level.getFeatureZoneId()).thenReturn(13);
        when(level.getFeatureActId()).thenReturn(2);
        when(level.getLevelGamestate()).thenReturn(levelState);
        when(levelState.getRings()).thenReturn(47);
        when(levelState.getTimerFrames()).thenReturn(12_345L);
        when(level.getCheckpointState()).thenReturn(checkpoint);
        when(checkpoint.isActive()).thenReturn(true);
        when(checkpoint.getSavedX()).thenReturn(0x4567);
        when(checkpoint.getSavedY()).thenReturn(0x678);
        when(checkpoint.getLastCheckpointIndex()).thenReturn(7);
        when(checkpoint.getStarPostActivationMark()).thenReturn(9);
        when(playable.getCentreX()).thenReturn((short) 0x1111);
        when(playable.getCentreY()).thenReturn((short) 0x2222);
        when(playable.getTopSolidBit()).thenReturn((byte) 0x0C);
        when(playable.getLrbSolidBit()).thenReturn((byte) 0x0D);
        when(camera.getX()).thenReturn((short) 0x3333);
        when(camera.getY()).thenReturn((short) 0x4444);
        when(camera.getMaxY()).thenReturn((short) 0x5555);
        when(events.getEventRoutineFg()).thenReturn(6);
        when(events.getEventRoutineBg()).thenReturn(10);
        when(water.hasWater(13, 2)).thenReturn(true);
        when(water.getWaterLevelY(13, 2)).thenReturn(0x06A0);

        var capture = coordinator.captureEntry(level, camera, water, playable, events, 0x20);
        BonusStageState state = capture.savedState();

        assertEquals(0x0301, state.savedZoneAndAct());
        assertEquals(0x0300, state.savedApparentZoneAndAct());
        assertEquals(47, state.savedRingCount());
        assertEquals(7, state.savedLastStarPostHit());
        assertEquals(0x20, state.savedStatusSecondary());
        assertEquals(6, state.dynamicResizeRoutineFg());
        assertEquals(10, state.dynamicResizeRoutineBg());
        assertEquals(0x4567, state.playerX());
        assertEquals(0x678, state.playerY());
        assertEquals(0x3333, state.cameraX());
        assertEquals(0x4444, state.cameraY());
        assertEquals((byte) 0x0C, state.topSolidBit());
        assertEquals((byte) 0x0D, state.lrbSolidBit());
        assertEquals(0x5555, state.cameraMaxY());
        assertEquals(12_345L, state.savedTimerFrames());
        assertEquals(0x06A0, state.meanWaterLevel());
        assertEquals(9, capture.pendingStarPostActivationMark());
    }

    @Test
    void postCameraBoundsSurviveScrollingBetweenActivationAndBonusEntry() {
        var level = mock(LevelManager.class);
        var post = new CheckpointState();
        post.restoreFromSaved(0x9C0, 0x368, 0x893, 0x2F0, 1);
        post.saveS3kRuntimeState(0x2F0, 0);
        when(level.getCheckpointState()).thenReturn(post);
        var camera = new Camera();
        camera.setMaxY((short) 0x320);
        camera.setY((short) 0x320);

        var state = coordinator.captureEntry(level, camera, null, null, null, 0).savedState();
        coordinator.prepareReturnLoad(level, state);

        assertEquals(0x893, post.getSavedCameraX());
        assertEquals(0x2F0, post.getSavedCameraY());
        assertEquals(0x2F0, post.getSavedCameraMaxY());
    }

    @Test
    void captureEntryWithoutCheckpointUsesLivePlayerPositionAndNoActivationMark() {
        LevelManager level = mock(LevelManager.class);
        Camera camera = mock(Camera.class);
        AbstractPlayableSprite playable = mock(AbstractPlayableSprite.class);
        when(playable.getCentreX()).thenReturn((short) 123);
        when(playable.getCentreY()).thenReturn((short) 456);

        var capture = coordinator.captureEntry(level, camera, null, playable, null, 0);

        assertEquals(123, capture.savedState().playerX());
        assertEquals(456, capture.savedState().playerY());
        assertEquals(-1, capture.pendingStarPostActivationMark());
    }

    @Test
    void restoreReturnStatePreservesLiveInteriorRingsCheckpointMarkAndRuntimeState() {
        LevelManager level = mock(LevelManager.class);
        LevelState levelState = mock(LevelState.class);
        RespawnState checkpoint = mock(RespawnState.class);
        Camera camera = mock(Camera.class);
        WaterSystem water = mock(WaterSystem.class);
        AbstractPlayableSprite playable = mock(AbstractPlayableSprite.class);
        AbstractLevelEventManager events = mock(AbstractLevelEventManager.class);
        when(level.getCheckpointState()).thenReturn(checkpoint);
        when(level.getLevelGamestate()).thenReturn(levelState);
        when(level.getFeatureZoneId()).thenReturn(1);
        when(level.getFeatureActId()).thenReturn(0);
        when(water.hasWater(1, 0)).thenReturn(true);
        AtomicInteger lives = new AtomicInteger();
        BonusStageState state = state(0x3456, 0x789, 8, 12, 0x111, 0x222,
                (byte) 0x0C, (byte) 0x0D, 0x333, 9_876L, 0x6A0);
        var rewards = new BonusStageProvider.BonusStageRewards(999, 2,
                false, false, false, false);

        coordinator.restoreReturnState(level, camera, water, playable, events,
                state, 7, 69, ShieldType.LIGHTNING, rewards, lives::incrementAndGet);

        // loc_6034: the saved apparent act (AIZ1 over loaded act 2) is restored.
        verify(level).setApparentAct(0);
        verify(checkpoint).restoreFromSaved(0x3456, 0x789, 0x111, 0x222, 0);
        verify(checkpoint).restoreStarPostActivationMark(7);
        verify(events).restoreEventRoutineState(8, 12);
        verify(playable, never()).setCentreX(anyShort());
        verify(playable, never()).setCentreY(anyShort());
        verify(playable).setTopSolidBit((byte) 0x0C);
        verify(playable).setLrbSolidBit((byte) 0x0D);
        verify(playable).setXSpeed((short) 0);
        verify(playable).setYSpeed((short) 0);
        verify(playable).setGSpeed((short) 0);
        verify(playable).giveShield(ShieldType.LIGHTNING);
        verify(playable).setHighPriority(false);
        verify(playable).setPriorityBucket(2);
        verify(camera, never()).setX(anyShort());
        verify(camera, never()).setY(anyShort());
        verify(camera, never()).setMaxY(anyShort());
        verify(camera, never()).updatePosition(anyBoolean());
        verify(water).setWaterLevelDirect(1, 0, 0x6A0);
        verify(water, never()).setWaterLevelTarget(anyInt(), anyInt(), anyInt());
        verify(levelState).setRings(69);
        verify(levelState).setTimerFrames(9_876L);
        verify(levelState).resumeTimer();
        assertEquals(2, lives.get());
    }

    @Test
    void prepareReturnLoadQueuesRespawnTableBeforeFreshManagerReset() {
        LevelManager level = mock(LevelManager.class);
        ObjectManager entryObjects = mock(ObjectManager.class);
        PersistentRespawnState respawnState = new PersistentRespawnState(
                new long[]{0x12L}, new long[]{0x04L}, new long[]{0x20L});
        when(level.getObjectManager()).thenReturn(entryObjects);
        when(entryObjects.capturePersistentRespawn()).thenReturn(respawnState);

        coordinator.captureEntry(level, mock(Camera.class), null, null, null, 0);
        var checkpoint = new CheckpointState();
        when(level.getCheckpointState()).thenReturn(checkpoint);
        var saved = new BonusStageState(0x1600, 0x1600, 47, 0, 0, 0, 12, 0,
                0x9C0, 0x368, 0x920, 0x2F0, (byte) 0x0C, (byte) 0x0D, 0x2F0, 100);
        coordinator.prepareReturnLoad(level, saved);
        assertEquals(0x9C0, checkpoint.getSavedX());
        assertEquals(0x368, checkpoint.getSavedY());
        assertEquals(0, checkpoint.getLastCheckpointIndex());

        verify(level).restorePersistentRespawnOnNextObjectReset(respawnState);
    }

    @Test
    void returnPreparationResamplesTheManagerAfterEachOriginalWrite() {
        var first = mock(LevelManager.class);
        var second = mock(LevelManager.class);
        var third = mock(LevelManager.class);
        var current = new java.util.concurrent.atomic.AtomicReference<>(first);
        var reads = new AtomicInteger();
        var saved = state(0, 0, 0, 0, 0, 0, (byte) 0, (byte) 0, 0, 0, 0);
        org.mockito.Mockito.doAnswer(invocation -> {
            current.set(second);
            return null;
        }).when(first).setBonusStageReturnCheckpointIndex(saved.savedLastStarPostHit());
        org.mockito.Mockito.doAnswer(invocation -> {
            current.set(third);
            return null;
        }).when(second).setSuppressNextMusicChange(true);

        coordinator.prepareReturnLoad(() -> {
            reads.incrementAndGet();
            return current.get();
        }, saved);

        var order = org.mockito.Mockito.inOrder(first, second, third);
        order.verify(first).setBonusStageReturnCheckpointIndex(saved.savedLastStarPostHit());
        order.verify(second).setSuppressNextMusicChange(true);
        order.verify(third).setApparentAct(saved.savedApparentZoneAndAct() & 0xFF);
        order.verify(third).getCheckpointState();
        order.verify(third).restorePersistentRespawnOnNextObjectReset(null);
        verify(first, never()).getCheckpointState();
        verify(second, never()).getCheckpointState();
        assertEquals(3, reads.get(), "Keep the three original field reads at their original write boundaries");
    }

    @Test
    void captureInteriorExitRingCountFallsBackToSavedEntryRingsWithoutLiveGameState() {
        LevelManager level = mock(LevelManager.class);
        BonusStageState saved = state(0, 0, 0, 0, 0, 0,
                (byte) 0, (byte) 0, 0, 0, 0);

        assertEquals(47, coordinator.captureInteriorExitRingCount(level,
                new BonusStageState(saved.savedZoneAndAct(), saved.savedApparentZoneAndAct(),
                        47, 0, 0, 0, 0, 0, 0, 0, 0, 0,
                        (byte) 0, (byte) 0, 0, 0, 0)));
    }

    @Test
    void captureInteriorExitRingCountUsesLiveInteriorHudTotal() {
        LevelManager level = mock(LevelManager.class);
        LevelState levelState = mock(LevelState.class);
        when(level.getLevelGamestate()).thenReturn(levelState);
        when(levelState.getRings()).thenReturn(69);

        assertEquals(69, coordinator.captureInteriorExitRingCount(level,
                new BonusStageState(0, 0, 47, 0, 0, 0, 0, 0,
                        0, 0, 0, 0, (byte) 0, (byte) 0, 0, 0, 0)));
    }

    @Test
    void captureInteriorExitRingCountReturnsZeroWithoutAnyState() {
        assertEquals(0, coordinator.captureInteriorExitRingCount(mock(LevelManager.class), null));
    }

    private static BonusStageState state(int playerX, int playerY, int fg, int bg,
                                         int cameraX, int cameraY, byte top, byte lrb,
                                         int cameraMaxY, long timer, int water) {
        return new BonusStageState(0x0301, 0x0300, 11, 0, 0, 0,
                fg, bg, playerX, playerY, cameraX, cameraY, top, lrb,
                cameraMaxY, timer, water);
    }
}
