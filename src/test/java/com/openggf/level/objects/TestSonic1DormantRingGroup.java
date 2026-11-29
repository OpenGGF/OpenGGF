package com.openggf.level.objects;

import com.openggf.audio.AudioManager;
import com.openggf.camera.Camera;
import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.game.rewind.RewindRegistry;
import com.openggf.game.sonic1.Sonic1RingPlacement;
import com.openggf.game.sonic1.objects.Sonic1RingInstance;
import com.openggf.graphics.GraphicsManager;
import com.openggf.graphics.SpritePresentation;
import com.openggf.level.LevelManager;
import com.openggf.level.Pattern;
import com.openggf.level.render.SpritePresentationRenderer;
import com.openggf.level.rings.RingFrame;
import com.openggf.level.rings.RingFramePiece;
import com.openggf.level.rings.RingManager;
import com.openggf.level.rings.RingSpriteSheet;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.tests.TestEnvironment;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class TestSonic1DormantRingGroup {
    private record Position(float x, float y) { }

    @Test
    void dormantGroupDrawsEveryRingAtRomSpacingAndSkipsCollectedMembers() {
        TestEnvironment.configureGameModuleFixture(SonicGame.SONIC_1);
        var config = SonicConfigurationService.createStandalone();
        config.resetToDefaults();
        config.setConfigValue(SonicConfiguration.DISPLAY_ASPECT, "SUPER_32_9");
        config.setConfigValue(SonicConfiguration.WIDESCREEN_DRAW_MODE, "NATIVE");
        config.setConfigValue(SonicConfiguration.WIDESCREEN_DORMANT_STYLE, "NORMAL");
        config.resolveDisplayAspect();
        var camera = new Camera(config);
        camera.setMaxX((short) 4096);
        var graphics = GraphicsManager.getInstance();
        graphics.initHeadless();

        // Ring_PosData $A: four rings, 24 pixels left and down per member.
        var spawn = new ObjectSpawn(768, 64, 0x25, 0xA3, 0, true, 64, 0);
        var placement = new Sonic1RingPlacement().extract(List.of(spawn));
        var art = new RingSpriteSheet(new Pattern[]{new Pattern(), new Pattern(), new Pattern()},
                List.of(frame(0), frame(1), frame(2)), 1, 8, 2, 1);
        var rings = new RingManager(placement.rings(), art, null, null, mock(AudioManager.class));
        rings.ensurePatternsCached(graphics, 200);
        var level = mock(LevelManager.class);
        var manager = new ObjectManager[1];
        var services = new StubObjectServices() {
            @Override public ObjectManager objectManager() { return manager[0]; }
            @Override public Camera camera() { return camera; }
            @Override public SonicConfigurationService configuration() { return config; }
            @Override public RingManager ringManager() { return rings; }
            @Override public LevelManager levelManager() { return level; }
        };
        ObjectRegistry factory = new ObjectRegistry() {
            @Override public ObjectInstance create(ObjectSpawn key) {
                return new Sonic1RingInstance(key, placement.ringSpawnMapping().get(key));
            }
            @Override public void reportCoverage(List<ObjectSpawn> spawns) { }
            @Override public String getPrimaryName(int objectId) { return "Ring"; }
        };
        var objects = new ObjectManager(List.of(spawn), factory, 0, null, null, null, camera, services) {
            @Override public int[] allocateChildSlots(ObjectSpawn key, int count) {
                assertFalse(ObjectConstructionContext.isProbeConstruction(), "baking must not reserve live slots");
                return super.allocateChildSlots(key, count);
            }
        };
        manager[0] = objects;
        camera.setX((short) 928);
        var rewind = new RewindRegistry();
        rewind.register(camera);
        var objectRewind = objects.rewindSnapshottable();
        rewind.register(objectRewind);
        rewind.register(rings);
        objects.prepareDormantPresentation(rewind);

        assertEquals(4, objects.dormantLayer.withDormantEmissions(2, graphics, List.of()).size());
        var allRings = tiles(objects, graphics);
        assertEquals(List.of(new Position(768, 64), new Position(744, 88),
                new Position(720, 112), new Position(696, 136)), positions(allRings));

        when(level.getFrameCounter()).thenReturn(8);
        var spun = tiles(objects, graphics);
        assertEquals(positions(allRings), positions(spun));
        assertNotEquals(allRings.getFirst().patternId(), spun.getFirst().patternId(), "live spin advances");

        // Pick up the anchor and third ring after baking. Even a still-active sparkle is omitted.
        var saved = rings.capture();
        var player = mock(AbstractPlayableSprite.class);
        var group = placement.ringSpawnMapping().get(spawn);
        assertTrue(rings.collectPlacedRing(group.getFirst(), player, 7));
        assertTrue(rings.collectPlacedRing(group.get(2), player, 7));
        assertEquals(List.of(new Position(744, 88), new Position(696, 136)), positions(tiles(objects, graphics)));
        assertEquals(2, objects.dormantLayer.withDormantEmissions(2, graphics, List.of()).size());

        // A native load with a collected anchor deletes the parent and leaves live children.
        var beforeLoad = objectRewind.capture();
        var parent = (Sonic1RingInstance) factory.create(spawn);
        parent.setServices(services);
        parent.update(8, null);
        assertTrue(parent.isDestroyed());
        assertEquals(2, objects.getActiveObjects().size());
        assertTrue(tiles(objects, graphics).isEmpty(), "live children suppress the dormant formation");

        objectRewind.restore(beforeLoad);
        rings.restore(saved);
        assertEquals(spun, tiles(objects, graphics), "restoring collection state restores the whole formation");
    }

    private static RingFrame frame(int tile) {
        return new RingFrame(List.of(new RingFramePiece(0, 0, 1, 1, tile, false, false, 0)));
    }

    private static List<SpritePresentation.Tile> tiles(ObjectManager objects, GraphicsManager graphics) {
        var emissions = objects.dormantLayer.withDormantEmissions(2, graphics, List.of());
        return SpritePresentationRenderer.prepare(graphics, 0, 0,
                () -> emissions.forEach(emission -> emission.draw().run())).tiles();
    }

    private static List<Position> positions(List<SpritePresentation.Tile> tiles) {
        return tiles.stream().map(tile -> new Position(tile.x(), tile.y())).toList();
    }
}
