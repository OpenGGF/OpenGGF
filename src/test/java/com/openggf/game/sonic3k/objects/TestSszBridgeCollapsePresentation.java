package com.openggf.game.sonic3k.objects;

import com.openggf.game.GameServices;
import com.openggf.game.rewind.RewindSnapshotDiff;
import com.openggf.graphics.SpritePresentation;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.render.SpritePresentationRenderer;
import com.openggf.sprites.NativePositionOps;
import com.openggf.tests.HeadlessTestFixture;
import com.openggf.tests.TestEnvironment;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.ArrayList;
import java.util.HashSet;

import static org.junit.jupiter.api.Assertions.*;

@RequiresRom(SonicGame.SONIC_3K)
class TestSszBridgeCollapsePresentation {
    @ParameterizedTest
    @CsvSource({"0,-1", "0,1", "1,-1", "1,1"})
    void fragmentsReplaceTheSlopeExactlyThenFallInNativeOrderAndReplay(int flags, int side) {
        var fixture = HeadlessTestFixture.builder().withZoneAndAct(10, 0).build();
        // Complete lazy player ability registration before component snapshots.
        fixture.sprite().tickStatus();
        var services = TestEnvironment.objectServices();
        var manager = services.objectManager();
        AbstractObjectInstance.updateCameraBounds(0x100, 0xB80, 0x240, 0xC60, 0x1000);
        var bridge = new SszCollapsingBridgeDiagonalObjectInstance(
                new ObjectSpawn(0x200, 0xC00, 0x7B, 0, flags, false, 0));
        bridge.setServices(services); manager.addDynamicObject(bridge);
        NativePositionOps.writeXPosPreserveSubpixel(fixture.sprite(), 0x200 + side * 0x20);
        NativePositionOps.writeYPosPreserveSubpixel(fixture.sprite(), 0xC00);
        // Component start before any gameplay steps: establish the title-card standing latch.
        manager.forceRidingObjectForBootstrap(fixture.sprite(), bridge);
        var intact = draw(bridge);
        assertEquals(64, intact.tiles().size(), "four native 4x4 mapping pieces");
        bridge.update(0, fixture.sprite());
        assertTrue(bridge.collapsedForTest());
        assertTrue(draw(bridge).tiles().isEmpty(), "loc_44EBA retains collision, without drawing the main image");
        var pieces = manager.activeObjectsOfType(SszBridgeDebrisObjectInstance.class);
        assertEquals(8, pieces.size());
        var fragmentTiles = new ArrayList<SpritePresentation.Tile>();
        for (int index = 0; index < pieces.size(); index++) {
            var piece = pieces.get(index);
            assertEquals((index + 1) * 6, piece.hangDelayForTest(), "native word delays survive ObjectSpawn normalization");
            assertTrue(piece.isHighPriority());
            fragmentTiles.addAll(draw(piece).tiles());
        }
        assertEquals(new HashSet<>(intact.tiles()), new HashSet<>(fragmentTiles),
                "splitting must preserve every ROM tile, position and flip without a duplicate intact bridge");
        int firstY = pieces.getFirst().getY(), lastY = pieces.getLast().getY();
        for (int pass = 1; pass <= 10; pass++) for (var piece : pieces) piece.update(pass, null);
        assertTrue(pieces.getFirst().getY() > firstY, "first fragment falls after six delayed passes");
        assertEquals(lastY, pieces.getLast().getY(), "last fragment still waits for its48-frame delay");
        assertEquals(38, pieces.getLast().hangDelayForTest());
        var registry = fixture.gameplayMode().getRewindRegistry();
        var saved = registry.capture();
        for (int pass = 11; pass <= 20; pass++) {
            bridge.update(pass, fixture.sprite());
            for (var piece : pieces) piece.update(pass, null);
        }
        var forward = registry.capture();
        for (var piece : pieces) piece.setDestroyed(true);
        registry.restore(saved);
        bridge = manager.activeObjectsOfType(SszCollapsingBridgeDiagonalObjectInstance.class).getFirst();
        pieces = manager.activeObjectsOfType(SszBridgeDebrisObjectInstance.class);
        for (int pass = 11; pass <= 20; pass++) {
            bridge.update(pass, fixture.sprite());
            for (var piece : pieces) piece.update(pass, null);
        }
        var replay = registry.capture();
        for (String key : forward.entries().keySet()) {
            var diff = RewindSnapshotDiff.diffKey(key, forward.get(key), replay.get(key));
            assertTrue(diff.isEmpty(), key + ": " + diff);
        }
    }

    @Test
    void shrinkingDiagonalBridgeDoesNotCarryTheStandingRiderHorizontally() {
        var fixture = HeadlessTestFixture.builder().withZoneAndAct(10, 0).build();
        var player = fixture.sprite();
        var services = TestEnvironment.objectServices();
        var manager = services.objectManager();
        var camera = fixture.camera();
        camera.setX((short) 0x100);
        camera.setY((short) 0xA80);
        var bridge = new SszCollapsingBridgeDiagonalObjectInstance(
                new ObjectSpawn(512, 2816, 0x7B, 0, 0, false, 0));
        manager.addDynamicObject(bridge);
        NativePositionOps.writeXPosResetSubpixel(player, 496);
        NativePositionOps.writeYPosResetSubpixel(player, 2791);
        player.setAir(false);
        manager.forceRidingObjectForBootstrap(player, bridge);

        manager.update(0x100, player, java.util.List.of(), 0, false, true, true);
        assertTrue(bridge.collapsedForTest());
        for (int tick = 1; tick <= 6; tick++) {
            manager.update(0x100, player, java.util.List.of(), tick, false, true, true);
        }

        assertEquals(520, bridge.getX());
        assertTrue(manager.hasObjectStandingBit(player, bridge));
        assertEquals(496, player.getCentreX(), "loc_44EF6 supplies post-shrink x_pos in d4");
    }

    @Test
    void shrinkingFlatBridgeDoesNotCarryTheStandingRiderHorizontally() {
        var fixture = HeadlessTestFixture.builder().withZoneAndAct(10, 0).build();
        var player = fixture.sprite();
        var manager = TestEnvironment.objectServices().objectManager();
        var camera = fixture.camera();
        camera.setX((short) 0x100);
        camera.setY((short) 0xA80);
        var bridge = new SszCollapsingBridgeObjectInstance(
                new ObjectSpawn(512, 2816, 0x7C, 0, 0, false, 0));
        manager.addDynamicObject(bridge);
        NativePositionOps.writeXPosResetSubpixel(player, 496);
        NativePositionOps.writeYPosResetSubpixel(player, 2788);
        player.setAir(false);
        manager.forceRidingObjectForBootstrap(player, bridge);

        for (int tick = 0; tick <= 6; tick++) {
            manager.update(0x100, player, java.util.List.of(), tick, false, true, true);
        }

        assertTrue(bridge.collapsedForTest());
        assertEquals(520, bridge.getX());
        assertEquals(24, bridge.halfWidthForTest());
        assertTrue(manager.hasObjectStandingBit(player, bridge));
        assertEquals(496, player.getCentreX(), "loc_44D48 passes post-shrink x_pos as d4");
    }

    @Test
    void shrinkingDiagonalBridgeClearsTheStandingBitOnWalkOff() {
        var fixture = HeadlessTestFixture.builder().withZoneAndAct(10, 0).build();
        var player = fixture.sprite();
        var manager = TestEnvironment.objectServices().objectManager();
        fixture.camera().setX((short) 0x100);
        fixture.camera().setY((short) 0xA80);
        var bridge = new SszCollapsingBridgeDiagonalObjectInstance(
                new ObjectSpawn(512, 2816, 0x7B, 0, 0, false, 0));
        manager.addDynamicObject(bridge);
        NativePositionOps.writeXPosResetSubpixel(player, 496);
        NativePositionOps.writeYPosResetSubpixel(player, 2791);
        manager.forceRidingObjectForBootstrap(player, bridge);

        for (int tick = 0; tick < 6; tick++) {
            manager.update(0x100, player, java.util.List.of(), tick, false, true, true);
        }
        assertTrue(manager.hasObjectStandingBit(player, bridge));
        NativePositionOps.writeXPosResetSubpixel(player, 448);
        manager.update(0x100, player, java.util.List.of(), 6, false, true, true);
        assertEquals(520, bridge.getX());
        assertFalse(manager.hasObjectStandingBit(player, bridge), "loc_1E338 clears d6 on exit");
    }

    private static SpritePresentation.Frame draw(AbstractObjectInstance object) {
        var graphics = GameServices.graphics();
        return SpritePresentationRenderer.prepare(graphics, 0, 0, () -> {
            graphics.setCurrentSpriteHighPriority(object.isHighPriority());
            object.appendRenderCommands(new ArrayList<>());
        });
    }
}
