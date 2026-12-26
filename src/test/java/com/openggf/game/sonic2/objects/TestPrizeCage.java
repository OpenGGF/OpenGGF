package com.openggf.game.sonic2.objects;

import com.openggf.audio.AudioManager;
import com.openggf.audio.GameSound;
import com.openggf.camera.Camera;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.game.GameStateManager;
import com.openggf.game.sonic2.Sonic2GameModule;
import com.openggf.game.sonic2.Sonic2ZoneFeatureProvider;
import com.openggf.game.sonic2.slotmachine.CNZSlotMachineManager;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectManager;
import com.openggf.level.objects.ObjectPlayerQuery;
import com.openggf.level.objects.ObjectRenderManager;
import com.openggf.level.objects.ObjectServices;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.SolidContact;
import com.openggf.level.objects.StubObjectServices;
import com.openggf.level.render.PatternSpriteRenderer;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class TestPrizeCage {
    private static final SolidContact TOP = new SolidContact(true, false, false, true, false);

    private final Camera camera = new Camera(SonicConfigurationService.createStandalone());
    private final ObjectPlayerQuery query = mock(ObjectPlayerQuery.class);
    private final CNZSlotMachineManager reels = mock(CNZSlotMachineManager.class);
    private final Sonic2ZoneFeatureProvider zone = mock(Sonic2ZoneFeatureProvider.class);
    private final GameStateManager scores = new GameStateManager();
    private final Sonic2GameModule game = new Sonic2GameModule();
    private final AudioManager audio = mock(AudioManager.class);
    private final ObjectRenderManager art = mock(ObjectRenderManager.class);
    private final AbstractPlayableSprite sonic = mock(AbstractPlayableSprite.class);
    private final AbstractPlayableSprite tails = mock(AbstractPlayableSprite.class);
    private ObjectManager objects;
    private final StubObjectServices services = spy(new StubObjectServices() {
        @Override public AudioManager audioManager() { return audio; }
        @Override public Camera camera() { return camera; }
        @Override public ObjectManager objectManager() { return objects; }
        @Override public Sonic2GameModule gameModule() { return game; }
        @Override public GameStateManager gameState() { return scores; }
        @Override public Sonic2ZoneFeatureProvider zoneFeatureProvider() { return zone; }
        @Override public ObjectRenderManager renderManager() { return art; }
    }.withPlayerQuery(query));

    private PointPokeyObjectInstance load(int mode) {
        when(zone.getSlotMachineManager()).thenReturn(reels);
        when(query.mainPlayerOrNull()).thenReturn(sonic);
        when(query.nativeP2OrNull()).thenReturn(tails);
        when(query.sidekicks()).thenReturn(List.of(tails));
        objects = new ObjectManager(List.of(), null, 0, null, null, null, camera, services);
        var cage = objects.createDynamicObject(() -> new PointPokeyObjectInstance(
                new ObjectSpawn(160, 112, 0xD6, mode, 0, false, 0), "cage"));
        objects.refreshPostCameraRenderState();
        return cage;
    }

    @AfterEach
    void resetBounds() {
        AbstractObjectInstance.resetCameraBoundsForTests();
    }

    @Test
    void busyReelsKeepTheRiderUntilPayoutAndScrollingAwayReleasesThem() {
        when(reels.isRunning()).thenReturn(true, false);
        when(reels.getReward()).thenReturn(3);
        var cage = load(1);
        cage.onSolidContact(sonic, TOP, 0);
        verify(services, never()).playSfx(GameSound.CASINO_BONUS);
        cage.update(16, sonic);
        verify(services).playSfx(GameSound.CASINO_BONUS);
        assertEquals(1, objects.getActiveObjects().size());
        cage.update(17, sonic);
        var prize = objects.getActiveObjects().stream().filter(RingPrizeObjectInstance.class::isInstance)
                .findFirst().orElseThrow();
        assertEquals(288, prize.getX());
        assertEquals(112, prize.getY());
        camera.setX((short) 185);
        objects.refreshPostCameraRenderState();
        cage.update(18, sonic);
        verify(sonic).setYSpeed((short) 0x400);
        verify(sonic).setOnObject(false);
    }

    @ParameterizedTest
    @ValueSource(ints = {1, -1})
    void restoredCampaignPayoutReleasesTheRiderAfterTheLastPrize(int reward) {
        when(reels.getReward()).thenReturn(reward);
        when(sonic.getRingCount()).thenReturn(100);
        var cage = load(1);
        cage.onSolidContact(sonic, TOP, 0);
        cage.update(1, sonic);
        var child = objects.getActiveObjects().stream().filter(o -> o != cage).findFirst().orElseThrow();
        var checkpoint = objects.rewindSnapshottable().capture();
        objects.removeDynamicObject(child);
        objects.removeDynamicObject(cage);
        objects.rewindSnapshottable().restore(checkpoint);
        var restored = objects.getActiveObjects().stream().filter(PointPokeyObjectInstance.class::isInstance)
                .map(PointPokeyObjectInstance.class::cast).findFirst().orElseThrow();
        assertNotSame(cage, restored);
        assertTrue(objects.getActiveObjects().stream().anyMatch(o -> o != child && o.getClass() == child.getClass()));
        // The first child is already live. Each later odd pass emits one more.
        int lastImpact = reward > 0 ? 26 : 198 + 30;
        for (int pass = 1; pass <= lastImpact; pass++) {
            if (pass > 1) restored.update(pass, sonic);
            for (var object : List.copyOf(objects.getActiveObjects())) {
                if (object == restored) continue;
                object.update(pass, sonic);
                if (object.isDestroyed()) objects.removeDynamicObject(object);
            }
        }
        verify(sonic, times(reward > 0 ? 1 : 100)).addRings(reward);
        verify(sonic, never()).setYSpeed((short) 0x400);
        restored.update(lastImpact + 1, sonic);
        verify(sonic).setYSpeed((short) 0x400);
    }

    @Test
    void tailsStaysAtTheLeftAndUpperEdgesUntilTheNextSpritePass() {
        var cage = load(0);
        cage.onSolidContact(tails, TOP, 0);
        camera.setX((short) 180);
        camera.setY((short) 144);
        objects.refreshPostCameraRenderState();
        cage.update(1, sonic);
        verify(tails, never()).setYSpeed((short) 0x400);
        camera.setX((short) 185);
        AbstractObjectInstance.updateCameraBounds(185, 144, 505, 368, 0);
        cage.update(2, sonic);
        verify(tails, never()).setYSpeed((short) 0x400);
        objects.refreshPostCameraRenderState();
        cage.update(3, sonic);
        verify(tails).setYSpeed((short) 0x400);
    }

    @Test
    void firstReleaseStopsTheSharedAnimationWhileTailsIsStillHeld() {
        var renderer = mock(PatternSpriteRenderer.class);
        when(art.getRenderer(anyString())).thenReturn(renderer);
        when(renderer.isReady()).thenReturn(true);
        var cage = load(0);
        cage.onSolidContact(sonic, TOP, 0);
        for (int tick = 1; tick <= 5; tick++) cage.update(tick, sonic);
        cage.onSolidContact(tails, TOP, 5);
        for (int tick = 6; tick <= 121; tick++) cage.update(tick, sonic);
        verify(sonic).setYSpeed((short) 0x400);
        verify(tails, never()).setYSpeed((short) 0x400);
        cage.appendRenderCommands(List.of());
        verify(renderer).drawFrameIndex(0, 160, 112, false, false);
    }

    @Test
    void prizesOutsideTheCameraSettleOnceAfterTheirDelay() {
        var services = mock(ObjectServices.class, RETURNS_DEEP_STUBS);
        when(services.worldSession()).thenReturn(null);
        var player = mock(AbstractPlayableSprite.class);
        when(player.getRingCount()).thenReturn(10);
        int[] pending = {2};
        var bomb = new BombPrizeObjectInstance(12000, 112, 11872, 112, 2, pending);
        var ring = new RingPrizeObjectInstance(12000, 112, 11872, 112, 2, pending);
        for (var prize : List.<AbstractObjectInstance>of(bomb, ring)) {
            prize.setServices(services);
            prize.update(1, player);
            assertFalse(prize.isDestroyed());
        }
        assertEquals(2, pending[0]);
        for (int pass = 2; pass <= 3; pass++) {
            bomb.update(pass, player);
            ring.update(pass, player);
            assertEquals(0, pending[0]);
        }
        verify(player).addRings(-1);
        verify(player).addRings(1);
    }

    @Test
    void simpleCageReleasesBothRidersAfterRewindWithoutPinningAnExtraFollower() {
        var extra = mock(AbstractPlayableSprite.class);
        var cage = load(0);
        when(query.sidekicks()).thenReturn(List.of(tails, extra));
        cage.onSolidContact(tails, TOP, 1);
        cage.onSolidContact(sonic, TOP, 1);
        cage.onSolidContact(extra, TOP, 1);
        verify(sonic).setRolling(true);
        verify(tails).setRolling(true);
        verify(extra, never()).setRolling(true);
        var occupied = cage.captureRewindState();
        cage.releasePlayersForVisualDirection();
        cage.restoreRewindState(occupied);
        camera.setX((short) 185);
        objects.refreshPostCameraRenderState();
        cage.update(2, sonic);
        for (var rider : List.of(sonic, tails)) {
            verify(rider, times(2)).setYSpeed((short) 0x400);
            verify(rider, times(2)).setOnObject(false);
        }
    }
}
