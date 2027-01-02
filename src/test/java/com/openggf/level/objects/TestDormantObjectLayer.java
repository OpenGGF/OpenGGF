package com.openggf.level.objects;

import com.openggf.camera.Camera;
import com.openggf.camera.CameraPresentationAccess;
import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.game.PlayableEntity;
import com.openggf.game.rewind.RewindRegistry;
import com.openggf.game.session.SessionManager;
import com.openggf.game.sonic1.Sonic1RingPlacement;
import com.openggf.game.sonic1.objects.Sonic1ObjectRegistry;
import com.openggf.game.sonic1.objects.Sonic1RingInstance;
import com.openggf.graphics.GLCommand;
import com.openggf.graphics.GraphicsManager;
import com.openggf.graphics.SpritePresentation;
import com.openggf.level.PatternDesc;
import com.openggf.level.render.SpriteSlotEmission;
import com.openggf.level.rings.RingManager;
import com.openggf.tests.TestEnvironment;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.*;

class TestDormantObjectLayer {
    private final SonicConfigurationService config = SonicConfigurationService.createStandalone();
    private final GraphicsManager graphics = new GraphicsManager();
    private final RewindRegistry rewind = new RewindRegistry();
    private Camera camera;
    private RingManager rings;
    private ObjectManager objects;

    @BeforeEach void setup() {
        config.resetToDefaults();
        config.setConfigValue(SonicConfiguration.DISPLAY_ASPECT, "WIDE_16_9");
        config.setConfigValue(SonicConfiguration.WIDESCREEN_DRAW_MODE, "NATIVE");
        config.resolveDisplayAspect();
        camera = new Camera(config);
        camera.resetState();
        camera.setMaxX((short) 0x4000);
        camera.setX((short) 1024);
        graphics.setHeadlessMode(true);
        rewind.register(camera);
    }

    @AfterEach void teardown() {
        AbstractObjectInstance.updateCameraBounds(0, 0, 320, 224, 0);
        SessionManager.clear();
    }

    @Test void ringChildrenAtBothViewportEdgesUseLiveCollectionAndSurvivingChildState() {
        TestEnvironment.resetEngineOnly();
        int left = CameraPresentationAccess.leftWithShake(camera) - DormantObjectLayer.MARGIN;
        int right = left + CameraPresentationAccess.width(camera) + 2 * DormantObjectLayer.MARGIN;
        // Each group starts outside the window. Four children step into it from
        // either side, starting at the first visible wrapped row.
        var leftGroup = new ObjectSpawn(left - 16, 1968, 0x25, 0x64, 0, false, 1968, 12);
        var rightGroup = new ObjectSpawn(right, 1968, 0x25, 0x94, 0, false, 1968, 13);
        var layout = new Sonic1RingPlacement().extract(List.of(leftGroup, rightGroup));
        var registry = new Sonic1ObjectRegistry();
        registry.setRingSpawnMapping(layout.ringSpawnMapping());
        rings = new RingManager(layout.rings(), null, null, null, null);
        bake(layout.remainingObjects(), registry);
        assertTrue(emissions(2).isEmpty());
        camera.setVerticalWrapEnabled(true, 2048);
        int base = DormantObjectLayer.SLOT_BASE;
        assertEquals(List.of(base, base, base, base, base + 1, base + 1, base + 1, base + 1), slots(2));
        var saved = rings.capture();
        rings.restoreRingStatusTable(new long[]{1L << 2});
        assertEquals(7, emissions(2).size());
        var child = new Sonic1RingInstance(leftGroup.withPosition(left, 1984), List.of(layout.rings().get(1)));
        objects.addDynamicObject(child);
        assertEquals(List.of(base + 1, base + 1, base + 1, base + 1), slots(2));
        objects.removeDynamicObject(child);
        assertEquals(7, emissions(2).size());
        rings.restore(saved);
        assertEquals(8, emissions(2).size(), "collection rewinds without rebaking");
    }

    @Test void anUnavailablePoseCannotChangeTheLiveWorldOrBlockTheNextPose() {
        var live = TestEnvironment.objectServices();
        var state = live.gameState();
        state.setHostedBossArena(true);
        var inputs = List.of(spawn(980, 0), spawn(990, 1));
        var registry = registry(entry -> new Still(entry, 2) {
            @Override public void update(int tick, PlayableEntity player) {
                if (entry.layoutIndex() != 0) return;
                services().camera().setX((short) 123);
                services().gameState().setHostedBossArena(false);
                services().requestBonusStageEntry(com.openggf.game.BonusStageType.GUMBALL);
                // Observe the live state during the callback, before any rewind restore.
                assertEquals(1024, camera.getX());
                assertTrue(state.hostedBossArenaActive());
                assertNull(live.levelManager().consumeBonusStageRequest());
                services().kosinskiModuleQueue();
                fail("a margin object obtained the live queue");
            }
        });
        objects = new ObjectManager(inputs, registry, 0, null, null, graphics, camera, live);
        objects.prepareDormantPresentation(rewind);
        var poses = objects.dormantLayer.poses();
        assertEquals(1, poses.size());
        assertEquals(inputs.getLast(), poses.getFirst().spawn());
        assertFalse(ObjectConstructionContext.isProbeConstruction());
        assertNotNull(live.kosinskiModuleQueue());
    }

    @Test void mixedBucketsKeepOriginalSlotsPartOrderMasksAndGreyscaleScope() {
        var first = spawn(980, 0);
        var group = spawn(990, 1);
        var last = spawn(1000, 2);
        var drawn = new ArrayList<Integer>();
        var parts = List.of(part(990, 40, 3, 1, drawn), part(990, 40, 6, 2, drawn),
                part(990, 288, 3, 3, drawn), part(1024, 40, 3, 4, drawn), part(998, 48, 3, 5, drawn));
        bake(List.of(first, group, last), registry(s -> s == group ? new Formation(s, parts) : new Still(s, 3)));
        config.setConfigValue(SonicConfiguration.WIDESCREEN_DORMANT_STYLE, "GREYSCALE");
        var external = List.of(new SpriteSlotEmission(42, 3, 0, () -> {}));
        var layer = objects.dormantLayer;
        int base = DormantObjectLayer.SLOT_BASE;
        var merged = layer.withDormantEmissions(3, graphics, external);
        assertSame(external.getFirst(), merged.getFirst());
        assertEquals(List.of(42, base, base + 1, base + 1, base + 2),
                merged.stream().map(SpriteSlotEmission::slot).toList());
        assertEquals(List.of(0, 15, 1, 5, 15), merged.stream().map(SpriteSlotEmission::tileOcclusionPaletteMask).toList());
        merged.forEach(e -> e.draw().run());
        assertEquals(List.of(1, 5), drawn);
        assertFalse(graphics.isGhostRenderEffectActive());
        assertEquals(List.of(base + 1), slots(6));
        assertSame(external, layer.withDormantEmissions(1, graphics, external));
        config.setConfigValue(SonicConfiguration.WIDESCREEN_DORMANT_STYLE, "HIDDEN");
        assertSame(external, layer.withDormantEmissions(3, graphics, external));
    }

    @Test void loopAndLastStateCanMoveBetweenBucketsWithoutChangingSlots() {
        var still = spawn(980, 0);
        var loop = spawn(990, 1);
        bake(List.of(still, loop), registry(s -> s == still ? new Still(s, 1) : new Still(s, 4) {
            @Override public void update(int tick, PlayableEntity player) { bucket = bucket == 4 ? 5 : 4; }
        }));
        int base = DormantObjectLayer.SLOT_BASE;
        assertEquals(List.of(base), slots(1));
        assertEquals(List.of(base + 1), slots(4));
        assertTrue(emissions(5).isEmpty());
        objects.dormantLayer.recordUnloaded(still, new Still(still, 5));
        objects.prepareDormantPresentation(rewind);
        assertTrue(emissions(1).isEmpty());
        assertTrue(emissions(4).isEmpty());
        assertEquals(List.of(base, base + 1), slots(5));
        objects.dormantLayer.forgetLastStates();
        assertEquals(List.of(base), slots(1));
        assertEquals(List.of(base + 1), slots(5));
        objects.dormantLayer.reset();
        assertTrue(emissions(5).isEmpty());
    }

    @Test void alternatingPatternIdsAloneKeepTheirLoop() {
        bake(List.of(spawn(980, 0)), registry(s -> new Still(s, 3) {
            private final PatternDesc desc = new PatternDesc();
            private int pattern = 8;
            @Override public void update(int tick, PlayableEntity player) { pattern = pattern == 7 ? 8 : 7; }
            @Override public void appendRenderCommands(List<GLCommand> commands) {
                graphics.renderPatternWithId(pattern, desc, 980, 40);
            }
        }));
        assertEquals(1, objects.dormantLayer.loopedPoseCount());
    }

    @Test void aHeldPoseCanChangePaletteOrPatternContentsWithoutMoving() {
        var entry = spawn(980, 0);
        for (boolean changeArt : List.of(false, true)) {
            bake(List.of(entry), registry(s -> new Still(s, 3) {
                private final PatternDesc desc = new PatternDesc();
                private int step;
                @Override public void update(int tick, PlayableEntity player) { step++; }
                @Override public void appendRenderCommands(List<GLCommand> commands) {
                    int phase = ((step - 1) / 3) & 1;
                    if (changeArt) SpritePresentation.bindPatternVersion(graphics, 7, phase, 0, 0, 0);
                    else desc.setPaletteIndex(phase);
                    graphics.renderPatternWithId(7, desc, 980, 40);
                }
            }));
            assertEquals(1, objects.dormantLayer.loopedPoseCount(), changeArt ? "art" : "palette");
        }
    }

    @Test void singleBucketPriorityChangesAloneKeepTheirLoopAndSlot() {
        var spawn = spawn(980, 0);
        bake(List.of(spawn), registry(s -> new Still(s, 3) {
            private boolean high;
            @Override public void update(int tick, PlayableEntity player) { high = !high; }
            @Override public boolean isHighPriority() { return high; }
        }));
        assertEquals(1, objects.dormantLayer.loopedPoseCount());
        assertEquals(List.of(DormantObjectLayer.SLOT_BASE), slots(3));
        assertEquals(15, emissions(3).getFirst().tileOcclusionPaletteMask());
        objects.prepareDormantPresentation(rewind);
        assertEquals(List.of(DormantObjectLayer.SLOT_BASE), slots(3));
        assertEquals(0, emissions(3).getFirst().tileOcclusionPaletteMask());
    }

    @Test void nestedBucketDoesNotForgetSurvivingChildrenInTheOuterPass() {
        var first = spawn(980, 0);
        var occupied = spawn(990, 1);
        var other = spawn(1000, 2);
        var part = new DormantObjectFormation.Part(980, 40, 2, 15, () -> {
            assertEquals(List.of(DormantObjectLayer.SLOT_BASE + 2), slots(6));
            return true;
        }, () -> {});
        var hidden = new DormantObjectFormation.Part(990, 40, 2, 15, () -> true, () -> {});
        bake(List.of(first, occupied, other), registry(s -> s == other ? new Still(s, 6)
                : new Formation(s, List.of(s == first ? part : hidden))));
        objects.addDynamicObject(new Formation(occupied.withPosition(999, 40), List.of()));
        assertEquals(List.of(DormantObjectLayer.SLOT_BASE), slots(2));
    }

    private DormantObjectFormation.Part part(int x, int y, int bucket, int mask, List<Integer> drawn) {
        return new DormantObjectFormation.Part(x, y, bucket, mask, () -> true, () -> {
            assertTrue(graphics.isGhostRenderEffectActive());
            assertFalse(graphics.isGhostRenderColourPreserved());
            drawn.add(mask);
        });
    }

    private List<SpriteSlotEmission> emissions(int bucket) {
        return objects.dormantLayer.withDormantEmissions(bucket, graphics, List.of());
    }

    private List<Integer> slots(int bucket) {
        return emissions(bucket).stream().map(SpriteSlotEmission::slot).toList();
    }

    private void bake(List<ObjectSpawn> spawns, ObjectRegistry registry) {
        var services = new StubObjectServices() {
            @Override public Camera camera() { return camera; }
            @Override public SonicConfigurationService configuration() { return config; }
            @Override public RingManager ringManager() { return rings; }
            @Override public GraphicsManager graphicsManager() { return graphics; }
        };
        objects = new ObjectManager(spawns, registry, 0, null, null, graphics, camera, services);
        objects.prepareDormantPresentation(rewind);
        assertTrue(objects.dormantLayer.bakeComplete());
    }

    private static ObjectSpawn spawn(int x, int index) {
        return new ObjectSpawn(x, 40, 1, 0, 0, false, 40, index);
    }

    private static ObjectRegistry registry(Function<ObjectSpawn, ObjectInstance> factory) {
        return new ObjectRegistry() {
            @Override public ObjectInstance create(ObjectSpawn spawn) { return factory.apply(spawn); }
            @Override public void reportCoverage(List<ObjectSpawn> spawns) { }
            @Override public String getPrimaryName(int objectId) { return "dormant"; }
        };
    }

    private static class Still extends AbstractObjectInstance {
        int bucket;
        Still(ObjectSpawn spawn, int bucket) { super(spawn, "still"); this.bucket = bucket; }
        @Override public int getPriorityBucket() { return bucket; }
        @Override public void update(int tick, PlayableEntity player) { }
        @Override public void appendRenderCommands(List<GLCommand> commands) { }
    }

    private static class Formation extends Still implements DormantObjectFormation {
        private final List<Part> parts;
        Formation(ObjectSpawn spawn, List<Part> parts) { super(spawn, 3); this.parts = parts; }
        @Override public List<Part> dormantParts() { return parts; }
    }
}
