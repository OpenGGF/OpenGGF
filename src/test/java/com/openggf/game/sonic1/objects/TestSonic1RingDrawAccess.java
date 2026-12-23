package com.openggf.game.sonic1.objects;

import com.openggf.game.session.SessionManager;
import com.openggf.graphics.GraphicsManager;
import com.openggf.graphics.SpritePresentation;
import com.openggf.level.Pattern;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.StubObjectServices;
import com.openggf.level.render.SpritePresentationRenderer;
import com.openggf.level.rings.RingDrawInternalAccess;
import com.openggf.level.rings.RingFrame;
import com.openggf.level.rings.RingFramePiece;
import com.openggf.level.rings.RingManager;
import com.openggf.level.rings.RingSpawn;
import com.openggf.level.rings.RingSpriteSheet;
import com.openggf.tests.TestEnvironment;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mockStatic;

class TestSonic1RingDrawAccess {
    private final RingSpawn ring = new RingSpawn(96, 80);
    private final ObjectSpawn spawn = new ObjectSpawn(96, 80, 0x25, 0, 0, false, 80, 3);

    @AfterEach void cleanup() {
        GraphicsManager.getInstance().resetState();
        SessionManager.clear();
    }

    @Test void bakedLiveAndFirstFrameChildDrawsShareOnlyTheirOwnManagersAdmission() {
        TestEnvironment.configureGameModuleFixture(SonicGame.SONIC_1);
        var graphics = GraphicsManager.getInstance();
        graphics.initHeadless();
        var sheet = new RingSpriteSheet(new Pattern[]{new Pattern()}, List.of(
                new RingFrame(List.of(new RingFramePiece(0, 0, 1, 1, 0, false, false, 0)))), 1, 8, 1, 0);
        var first = new RingManager(List.of(ring), sheet, null, null, null);
        var second = new RingManager(List.of(ring), sheet, null, null, null);
        first.ensurePatternsCached(graphics, 200);
        second.ensurePatternsCached(graphics, 300);
        var services = new StubObjectServices() {
            RingManager current = first;
            @Override public RingManager ringManager() { return current; }
        };
        var baked = new Sonic1RingInstance(spawn, List.of(ring));
        var parent = new Sonic1RingInstance(spawn, List.of(ring));
        var child = new Sonic1RingInstance(spawn, ring, 80);
        for (var object : List.of(baked, parent, child)) object.setServices(services);

        // Admit through the real caller check. Only observe the already-admitted
        // path, since a static spy would change the caller's defining loader.
        var dormant = baked.dormantParts().getFirst();
        var before = child.captureRewindState();
        try (var access = mockStatic(RingDrawInternalAccess.class)) {
            parent.update(1, null);
            var frame = SpritePresentationRenderer.prepare(graphics, 0, 0, () -> {
                child.appendRenderCommands(List.of()); // allocated after its turn
                parent.appendRenderCommands(List.of());
                dormant.draw().run();
            });
            assertEquals(List.of(200, 200, 200), frame.tiles().stream().map(SpritePresentation.Tile::patternId).toList());
            assertTrue(frame.tiles().stream().allMatch(t -> t.layer() == SpritePresentation.Layer.RINGS));
            child.update(2, null);
            access.verifyNoInteractions();
        }

        // Restoring the same object into a different world must not reuse its old admission.
        services.current = second;
        child.restoreRewindState(before);
        var other = baked.dormantParts().getFirst();
        try (var access = mockStatic(RingDrawInternalAccess.class)) {
            var rebound = SpritePresentationRenderer.prepare(graphics, 0, 0, () -> {
                child.appendRenderCommands(List.of());
                other.draw().run();
                dormant.draw().run();
            });
            assertEquals(List.of(300, 300, 200),
                    rebound.tiles().stream().map(SpritePresentation.Tile::patternId).toList());
            second.restoreRingStatusTable(new long[]{1});
            assertFalse(other.visible().getAsBoolean());
            assertTrue(dormant.visible().getAsBoolean());
            services.current = first;
            assertTrue(baked.dormantParts().getFirst().visible().getAsBoolean());

            access.verifyNoInteractions();
        }
    }
}
