package com.openggf.game.soniccd.objects.common;

import com.openggf.game.session.SessionManager;
import com.openggf.game.soniccd.SonicCdGameModule;
import com.openggf.graphics.GraphicsManager;
import com.openggf.graphics.SpritePresentation;
import com.openggf.level.Pattern;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.StubObjectServices;
import com.openggf.level.render.SpritePresentationRenderer;
import com.openggf.level.rings.RingFrame;
import com.openggf.level.rings.RingFramePiece;
import com.openggf.level.rings.RingManager;
import com.openggf.level.rings.RingSpawn;
import com.openggf.level.rings.RingSpriteSheet;
import com.openggf.tests.TestEnvironment;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class TestCdRingDrawAccess {
    @AfterEach
    void cleanup() {
        GraphicsManager.getInstance().resetState();
        SessionManager.clear();
    }

    @Test
    void restoredRingDrawsFromItsCurrentManagerBeforeAnotherUpdate() {
        TestEnvironment.configureGameModuleFixture(new SonicCdGameModule());
        var graphics = GraphicsManager.getInstance();
        graphics.initHeadless();
        var spawn = new RingSpawn(96, 80);
        var sheet = new RingSpriteSheet(new Pattern[]{new Pattern()}, List.of(
                new RingFrame(List.of(new RingFramePiece(0, 0, 1, 1, 0, false, false, 0)))), 1, 8, 1, 0);
        var first = new RingManager(List.of(spawn), sheet, null, null, null);
        var second = new RingManager(List.of(spawn), sheet, null, null, null);
        first.ensurePatternsCached(graphics, 200);
        second.ensurePatternsCached(graphics, 300);
        var services = new StubObjectServices() {
            RingManager current = first;
            @Override public RingManager ringManager() { return current; }
        };
        var ring = new CdRing(new ObjectSpawn(96, 80, 0x10, 0, 0, false, 80));
        ring.setServices(services);
        ring.update(1, null);
        var saved = ring.captureRewindState();
        assertEquals(List.of(200), draw(graphics, ring));
        services.current = second;
        ring.restoreRewindState(saved);
        assertEquals(List.of(300), draw(graphics, ring));
        ring.update(2, null);
        assertEquals(List.of(300), draw(graphics, ring));
    }

    private static List<Integer> draw(GraphicsManager graphics, CdRing ring) {
        return SpritePresentationRenderer.prepare(graphics, 0, 0, () -> ring.appendRenderCommands(List.of()))
                .tiles().stream().map(SpritePresentation.Tile::patternId).toList();
    }
}
