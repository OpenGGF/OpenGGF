package com.openggf.level.objects;

import com.openggf.camera.Camera;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.game.GameStateManager;
import com.openggf.game.sonic2.Sonic2GameModule;
import com.openggf.game.sonic2.objects.BonusBlockObjectInstance;
import com.openggf.game.sonic2.objects.BumperObjectInstance;
import com.openggf.game.sonic2.objects.S2ObjectWindowing;
import com.openggf.level.render.PatternSpriteRenderer;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class TestBumperRewards {
    private final Camera camera = new Camera(SonicConfigurationService.createStandalone());
    private final GameStateManager score = new GameStateManager();
    private final AbstractPlayableSprite player = mock(AbstractPlayableSprite.class);
    private final ObjectRenderManager art = mock(ObjectRenderManager.class);
    private final StubObjectServices services = new StubObjectServices() {
        @Override public Camera camera() { return camera; }
        @Override public GameStateManager gameState() { return score; }
        @Override public ObjectManager objectManager() { return manager; }
        @Override public ObjectRenderManager renderManager() { return art; }
    }.withPlayerQuery(mock(ObjectPlayerQuery.class));
    private ObjectManager manager;

    private BumperObjectInstance load(boolean tracked) {
        camera.resetState();
        var entry = new ObjectSpawn(160, 112, 0x44, 0, 0, tracked, tracked ? 0x8070 : 112, 0);
        var target = new ObjectSpawn(144, 112, 0xD8, 0, 0, false, 112, 1);
        var registry = new ObjectRegistry() {
            @Override public ObjectSlotLayout objectSlotLayout() { return ObjectSlotLayout.SONIC_2; }
            @Override public ObjectWindowingStrategy objectWindowingStrategy() { return S2ObjectWindowing.INSTANCE; }
            @Override public ObjectInstance create(ObjectSpawn spawn) {
                return spawn.objectId() == 0x44 ? new BumperObjectInstance(spawn, "Bumper")
                        : new BonusBlockObjectInstance(spawn, "Block");
            }
            @Override public String getPrimaryName(int id) { return "Bumper"; }
            @Override public void reportCoverage(List<ObjectSpawn> spawns) {}
        };
        manager = new ObjectManager(List.of(target, entry), registry, 0, null, null, null, camera, services);
        ObjectManagerInternalAccess.configureStoredLayoutOrder(manager, new Sonic2GameModule(), null, 0);
        manager.enableExecThenLoadPlacement();
        manager.reset(0);
        return bumper();
    }

    private BumperObjectInstance bumper() {
        return manager.getActiveObjects().stream().filter(BumperObjectInstance.class::isInstance)
                .map(BumperObjectInstance.class::cast).findFirst().orElseThrow();
    }

    private BonusBlockObjectInstance block() {
        return manager.getActiveObjects().stream().filter(BonusBlockObjectInstance.class::isInstance)
                .map(BonusBlockObjectInstance.class::cast).findFirst().orElseThrow();
    }

    private void moveCamera(int x) {
        camera.setX((short) x);
        manager.postCameraPlacementUpdate(x);
        manager.update(x, player, List.of(), 10, false);
    }

    @Test
    void longOneAxisLayoutsDoNotWrapAtTheCounterLimit() {
        load(true);
        var entries = java.util.stream.IntStream.rangeClosed(0, 256)
                .mapToObj(i -> new ObjectSpawn(i * 16, 112, 0x44, 0, 0, true, 0x8070, i))
                .toList();
        manager.resyncSpawnList(entries);
        ObjectManagerInternalAccess.writeSpawnLowBits(manager, entries.getLast(), 0x7F, 9);
        assertEquals(9, ObjectManagerInternalAccess.readSpawnLowBits(manager, entries.getLast()));
        assertEquals(0, ObjectManagerInternalAccess.readSpawnLowBits(manager, entries.getFirst()));
    }

    @Test
    void tenthRewardSurvivesCameraReturnAndAnUnloadedRewind() {
        var first = load(true);
        for (int pass = 0; pass < 9; pass++) {
            first.onTouchResponse(player, null, pass);
            first.update(pass, player);
        }
        assertEquals(90, score.getScore());
        for (int x = 0x80; x <= 0x400; x += 0x80) moveCamera(x);
        assertFalse(manager.getActiveObjects().contains(first));
        var away = manager.rewindSnapshottable().capture();
        for (int cycle = 0; cycle < 2; cycle++) {
            if (cycle == 1) {
                camera.setX((short) 0x400);
                manager.rewindSnapshottable().restore(away);
            }
            for (int x = 0x380; x >= 0; x -= 0x80) moveCamera(x);
            var returned = bumper();
            assertNotSame(first, returned);
            int before = score.getScore();
            returned.onTouchResponse(player, null, 11);
            returned.update(11, player);
            assertEquals(before + 10, score.getScore());
            clearInvocations(player);
            returned.onTouchResponse(player, null, 12);
            returned.update(12, player);
            verify(player).setAir(true);
            assertEquals(before + 10, score.getScore());
        }
    }

    @Test
    void untrackedBumperPaysEveryTimeAndBothHitAnimationsFlashTwice() {
        var renderer = mock(PatternSpriteRenderer.class);
        when(art.getRenderer(anyString())).thenReturn(renderer);
        when(renderer.isReady()).thenReturn(true);
        var item = load(false);
        var block = block();
        block.onTouchResponse(player, null, 0);
        var order = inOrder(renderer);
        for (int pass = 0; pass < 14; pass++) {
            if (pass < 11) item.onTouchResponse(player, null, pass);
            item.update(pass, player);
            block.update(pass, player);
            item.appendRenderCommands(List.of());
            block.appendRenderCommands(List.of());
            boolean hit = pass < 4 || (pass >= 8 && pass <= 12);
            order.verify(renderer).drawFrameIndex(hit ? 1 : 0, 160, 112, false, false);
            order.verify(renderer).drawFrameIndex(hit ? 3 : 0, 144, 112, false, false, 1);
        }
        assertEquals(120, score.getScore());
    }

    @Test
    void thirdHitDuringTheSecondFlashDoesNotRestartTheSpentBlock() {
        load(false);
        var block = block();
        try {
            for (int pass = 0; pass < 12; pass++) {
                if (pass % 5 == 0) block.onTouchResponse(player, null, pass);
                block.update(pass, player);
                assertFalse(block.isDestroyed());
            }
            assertEquals(30, score.getScore());
            block.update(12, player);
            assertTrue(block.isDestroyed());
        } finally {
            BonusBlockObjectInstance.resetGroupCounters();
        }
    }
}
