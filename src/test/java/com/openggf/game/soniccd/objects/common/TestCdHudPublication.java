package com.openggf.game.soniccd.objects.common;

import com.openggf.game.GameServices;
import com.openggf.game.soniccd.CdDiscDataSource;
import com.openggf.game.soniccd.CdStagePayload;
import com.openggf.game.soniccd.CdTestMedia;
import com.openggf.game.soniccd.SonicCdGameModule;
import com.openggf.game.soniccd.SonicCdZoneRegistry;
import com.openggf.game.soniccd.objects.art.CdObjectArtProvider;
import com.openggf.graphics.SpritePresentation;
import com.openggf.tools.HeadlessGameBoot;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

class TestCdHudPublication {
    @Test
    void clockOnlyRolloverPublishesTheSameTilesAsFullRestoration() throws Exception {
        try (var disc = CdDiscDataSource.open(CdTestMedia.usaCue());
             var boot = new HeadlessGameBoot(320, 224)) {
            var payload = CdStagePayload.R61C;
            boot.boot(disc, new SonicCdGameModule(), SonicCdZoneRegistry.zoneIndex(payload),
                    SonicCdZoneRegistry.actIndex(payload));
            var level = GameServices.level();
            var hud = level.getObjectManager().getActiveObjects().stream()
                    .filter(CdHud.class::isInstance).map(CdHud.class::cast)
                    .filter(object -> object.kind() == CdHud.Kind.SCORE_TIME).findFirst().orElseThrow();
            var renderer = level.getObjectRenderManager().getRenderer(CdObjectArtProvider.HUD);
            var state = level.getLevelGamestate();
            state.setTimerFrames(3599);
            hud.publishCounters();
            var before = clock(renderer.getPatternBase());
            state.setTimerFrames(3600);
            hud.publishCounters();
            var rollover = clock(renderer.getPatternBase());
            assertNotEquals(before, rollover);
            var saved = hud.captureRewindState();
            state.setTimerFrames(3599);
            hud.publishCounters();
            assertEquals(before, clock(renderer.getPatternBase()));
            hud.restoreRewindState(saved);
            assertEquals(rollover, clock(renderer.getPatternBase()));
        }
    }

    private static List<SpritePresentation.PatternVersion> clock(int base) {
        int minute = base + 0xB220 / 32 - 0x568;
        return IntStream.range(minute, minute + 10)
                .mapToObj(id -> SpritePresentation.patternSample(GameServices.graphics(), id)).toList();
    }
}
