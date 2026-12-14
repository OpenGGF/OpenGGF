package com.openggf.level.objects;

import com.openggf.camera.CameraPresentationAccess;
import com.openggf.game.GameServices;
import com.openggf.graphics.PatternAtlasRange;
import com.openggf.game.session.SessionManager;
import com.openggf.game.sonic3k.constants.Sonic3kZoneIds;
import com.openggf.graphics.SpriteSatInternalAccess;
import com.openggf.graphics.SpriteSatMaskPostProcessor;
import com.openggf.level.LevelFrameRuntimeAccess;
import com.openggf.level.LevelHudCoverAccess;
import com.openggf.level.render.SpritePresentationRenderer;
import com.openggf.tests.HeadlessTestFixture;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.HashSet;

import static org.junit.jupiter.api.Assertions.*;

@RequiresRom(SonicGame.SONIC_3K)
class TestS3kHostedClock {
    @AfterEach
    void close() {
        SessionManager.clear();
    }

    @Test
    void longHostedClocksKeepTheSinglePlayerDigitsThroughSatReplay() throws IOException {
        HeadlessTestFixture.builder().withZoneAndAct(Sonic3kZoneIds.ZONE_AIZ, 0).withSkippedZoneIntro().build();
        var level = GameServices.level();
        LevelFrameRuntimeAccess.armEncounterEntry(level);
        level.loadZoneAndAct(Sonic3kZoneIds.ZONE_AIZ, 0);
        LevelHudCoverAccess.setRunLives(level, 3);
        check(10 * 3600 + 23 * 60 + 57, "10:23.95", 56, 64, 72, 78, 86, 94, 100, 108);
        check(104 * 3600 + 56 * 60 + 47, "104:56.78", 56, 64, 72, 80, 86, 94, 102, 108, 116);
    }

    private record Tile(int x, int y, int pattern) { }

    private void check(int frames, String text, int... positions) {
        var level = GameServices.level();
        var hud = assertInstanceOf(HudRenderManager.class, LevelHudCoverAccess.hudIdentity(level));
        LevelHudCoverAccess.setRunTime(level, frames, true);
        var graphics = GameServices.graphics();
        hud.setScreenLeftAnchorEnabled(true);
        int cx = CameraPresentationAccess.leftWithShake(GameServices.camera());
        int cy = GameServices.camera().getYWithShake();
        var frame = SpritePresentationRenderer.prepare(graphics, cx, cy, () -> {
            SpriteSatInternalAccess.beginCollection(graphics, SpriteSatMaskPostProcessor.Raster.h40(cx, cy, 224));
            HudProfileAccess.drawVBlankCounters(hud, level.getLevelGamestate(), null, true);
            graphics.endSpriteSatCollectionAndReplay();
        });
        assertEquals(positions[positions.length - 1] + 8 - positions[0], hud.presentationReadouts().get(1).valueWidth());

        // ArtUnc_HUDDigits (sonic3k.asm:18241-18243) contains the colon
        // immediately after 9. The lower dot occupies one derived tile.
        int point = hud.timePointPatternIndex - PatternAtlasRange.HUD.base();
        assertTrue(point >= 24, "keep both colon tiles intact");
        var expected = new HashSet<Tile>();
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '.') {
                expected.add(new Tile(positions[i], 33, point));
            } else {
                int first = c == ':' ? 20 : 2 * (c - '0');
                expected.add(new Tile(positions[i], 24, first));
                expected.add(new Tile(positions[i], 32, first + 1));
            }
        }
        var actual = new HashSet<Tile>();
        for (var tile : frame.tiles()) {
            int index = tile.patternId() - PatternAtlasRange.HUD.base();
            if (index < 0 || (index >= 22 && index != point) || tile.y() < 24 || tile.y() >= 40) continue;
            assertEquals(1, tile.palette());
            actual.add(new Tile((int) tile.x(), (int) tile.y(), index));
        }
        assertEquals(expected, actual, text);
    }
}
