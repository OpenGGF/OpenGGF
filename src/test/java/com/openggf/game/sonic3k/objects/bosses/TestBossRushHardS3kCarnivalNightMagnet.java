package com.openggf.game.sonic3k.objects.bosses;

import com.openggf.audio.AudioManager;
import com.openggf.camera.Camera;
import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.game.GameStateManager;
import com.openggf.game.LevelGamestate;
import com.openggf.game.LevelState;
import com.openggf.game.PlayableEntity;
import com.openggf.game.session.GameplayRunPolicy;
import com.openggf.game.sonic3k.Sonic3kGameModule;
import com.openggf.game.sonic3k.Sonic3kObjectArtProvider;
import com.openggf.game.sonic3k.audio.Sonic3kSfx;
import com.openggf.game.sonic3k.constants.Sonic3kObjectIds;
import com.openggf.game.sonic3k.objects.Sonic3kObjectRegistry;
import com.openggf.game.sonic3k.objects.bosses.CnzEndBossInstance.Routine;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectManager;
import com.openggf.level.objects.ObjectPlayerQuery;
import com.openggf.level.objects.ObjectRenderManager;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.TestObjectServices;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class TestBossRushHardS3kCarnivalNightMagnet {
    @AfterEach
    void resetBounds() {
        AbstractObjectInstance.resetCameraBoundsForTests();
    }

    @ParameterizedTest
    @CsvSource({"sonic,false,8", "sonic,true,10", "tails,true,10", "knuckles,true,10"})
    void magneticFieldRetainsItsDurationAndTheLastDropCommitsToOneSide(
            String character, boolean hard, int hits) {
        var config = SonicConfigurationService.createStandalone();
        config.setSessionOverride(SonicConfiguration.MAIN_CHARACTER_CODE, character);
        config.setSessionOverride(SonicConfiguration.SCREEN_WIDTH_PIXELS, 320);
        config.setSessionOverride(SonicConfiguration.SCREEN_HEIGHT_PIXELS, 224);
        var camera = new Camera(config);
        camera.setX((short) 0x4760);
        camera.setY((short) 0x240);
        var cues = new ArrayList<Integer>();
        var art = mock(ObjectRenderManager.class);
        var provider = mock(Sonic3kObjectArtProvider.class);
        when(art.getArtProvider()).thenReturn(provider);
        var services = new TestObjectServices() {
            final ObjectPlayerQuery players = new ObjectPlayerQuery(() -> null, List::of);
            final LevelState timer = new LevelGamestate();
            @Override public LevelState levelGamestate() { return timer; }
            @Override public ObjectPlayerQuery playerQuery() { return players; }
            @Override public ObjectRenderManager renderManager() { return art; }
            @Override public void playSfx(int id) { cues.add(id); }
        };
        var policy = GameplayRunPolicy.isolatedAct();
        services.withRunPolicy(hard ? policy.withHardBosses() : policy);
        services.withConfiguration(config).withCamera(camera).withAudioManager(AudioManager.createSilent())
                .withGameState(new GameStateManager()).withGameModule(new Sonic3kGameModule());
        var objects = new ObjectManager(List.of(), new Sonic3kObjectRegistry(), 0, null, null, null, camera, services);
        services.withDirectObjectManager(objects);
        objects.reset(camera.getX());
        var spawn = new ObjectSpawn(0x48C0, 0x26C, Sonic3kObjectIds.CNZ_END_BOSS, 0, 0, false, 0);
        var boss = objects.createDynamicObjectAtSlot(() -> new CnzEndBossInstance(spawn), 4);
        var lead = mock(PlayableEntity.class);
        when(lead.getCentreX()).thenReturn((short) 0x48F0);
        int tick = 0;
        while (boss.nativeRoutine() != Routine.ENTRY && tick < 130) boss.update(++tick, lead);
        assertEquals(Routine.ENTRY, boss.nativeRoutine());
        assertEquals(hits, boss.getCollisionProperty());
        var magnet = objects.activeObjectsOfType(CnzEndBossMagnetChild.class).getFirst();

        int tracking = 0;
        while (tick < 500 && !cues.contains(Sonic3kSfx.ALARM.id) && boss.nativeRoutine() != Routine.MAGNET_DROP) {
            if (boss.getCollisionFlags() != 0 && boss.getCollisionProperty() > 1) {
                int before = boss.getCollisionProperty();
                boss.onPlayerAttack(lead, null);
                boss.onPlayerAttack(lead, null);
                assertEquals(before - 1, boss.getCollisionProperty());
            }
            if (boss.nativeRoutine() == Routine.TRACK) tracking++;
            boss.update(++tick, lead);
            magnet.update(tick, lead);
            if (tracking == 100) assertEquals(0x4840 + (hard ? 110 : 100), boss.getCentreX());
        }
        assertEquals(1, boss.getCollisionProperty());
        assertEquals(hard ? 160 : 181, tracking);
        if (hard) {
            for (int i = 0; i < 16; i++) {
                boss.update(++tick, lead);
                magnet.update(tick, lead);
            }
            assertEquals(0x14 + 32, magnet.getCentreY() - boss.getCentreY());
            assertEquals(0, magnet.getCollisionFlags());
            assertFalse(boss.magneticFieldActive());
            while (boss.nativeRoutine() == Routine.TRACK && tick < 625) {
                boss.update(++tick, lead);
                magnet.update(tick, lead);
            }
            assertEquals(0x4840 - 72, magnet.getCentreX());
            assertEquals(0, magnet.xVelocityForTest());
        }
        assertEquals(Routine.MAGNET_DROP, boss.nativeRoutine());
        assertNotEquals(0, magnet.getCollisionFlags());

        // Give the real bounce solver a flat local floor; the owner runs
        // alignment, charge, field, wind-down and the complete low return.
        for (int i = 0; i < 200 && !magnet.isLanded(); i++) {
            magnet.advanceDropMotion();
            magnet.resolveFloorContact(0x300 - 0x10 - magnet.getCentreY());
            boss.update(++tick, lead);
        }
        assertTrue(magnet.isLanded());
        int activeTicks = 0;
        for (int i = 0; i < 1150 && boss.nativeRoutine() != Routine.ASCEND; i++) {
            boss.update(++tick, lead);
            if (boss.magneticFieldActive()) activeTicks++;
        }
        assertEquals(256, activeTicks);
        assertEquals(Routine.ASCEND, boss.nativeRoutine());
        int low = boss.getCentreY();
        assertEquals(0x300 - 0x10 - 0x14 - 1, low);
        for (int i = 0; i < 32; i++) boss.update(++tick, lead);
        assertEquals(hard ? low : low - 32, boss.getCentreY());
        boss.onPlayerAttack(lead, null);
        assertTrue(boss.defeatStarted());
        assertEquals(0, magnet.getCollisionFlags());
    }
}
