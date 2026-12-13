package com.openggf.level.objects;

import com.openggf.camera.CameraPresentationAccess;
import com.openggf.game.GameServices;
import com.openggf.game.internal.HudSatLayoutSource;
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
class TestS3kCompetitionClock {
    @AfterEach
    void close() {
        SessionManager.clear();
    }

    @Test
    void longHostedClocksKeepEveryCompetitionCellThroughSatReplay() throws IOException {
        HeadlessTestFixture.builder().withZoneAndAct(Sonic3kZoneIds.ZONE_AIZ, 0).withSkippedZoneIntro().build();
        var level = GameServices.level();
        var ordinary = assertInstanceOf(HudSatLayoutSource.class, level.getObjectRenderManager().getArtProvider());
        assertNull(ordinary.getHudSatLayout().raceTime(), "ordinary starts need no competition art");
        LevelFrameRuntimeAccess.armEncounterEntry(level);
        level.loadZoneAndAct(Sonic3kZoneIds.ZONE_AIZ, 0);
        LevelHudCoverAccess.setRunLives(level, 3);
        // Between them these clocks use every digit, including the narrow 1 and full-width 4.
        check(10 * 3600 + 23 * 60 + 57, "10:23.95", 56, 68, 80, 88, 100, 112, 120, 132);
        check(104 * 3600 + 56 * 60 + 47, "104:56.78", 56, 68, 80, 92, 100, 112, 124, 132, 144);
    }

    @Test
    void unreadableCompetitionSheetLeavesTheOrdinaryHudAvailable() throws IOException {
        HeadlessTestFixture.builder().withZoneAndAct(Sonic3kZoneIds.ZONE_AIZ, 0).withSkippedZoneIntro().build();
        var roms = GameServices.rom();
        var original = roms.getRom();
        // The header is addressable but the optional ArtNem_2PTime read crosses the end.
        var shortView = com.openggf.data.RomByteReader.fromRom(original).window(0, 0x397570 + 1);
        try (var partial = com.openggf.data.Rom.fromReader(shortView, "short competition sheet")) {
            roms.setRom(partial);
            LevelFrameRuntimeAccess.armEncounterEntry(GameServices.level());
            var provider = new com.openggf.game.sonic3k.Sonic3kObjectArtProvider();
            provider.loadArtForZone(Sonic3kZoneIds.ZONE_AIZ);
            assertNull(provider.getHudSatLayout().raceTime());
            assertTrue(provider.getHudDigitPatterns().length >= 20);
            assertTrue(provider.getHudTextPatterns().length > 0);
            assertTrue(provider.getHudLivesNumbers().length >= 10);
        } finally {
            roms.setRom(original);
        }
    }

    private record Tile(int x, int y, int pattern) { }

    private void check(int frames, String text, int... positions) {
        var level = GameServices.level();
        var hud = assertInstanceOf(HudRenderManager.class, LevelHudCoverAccess.hudIdentity(level));
        var source = assertInstanceOf(HudSatLayoutSource.class, level.getObjectRenderManager().getArtProvider());
        var art = source.getHudSatLayout().raceTime();
        assertNotNull(art);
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
        int width = positions[positions.length - 1] + 16 - positions[0];
        assertEquals(width, hud.presentationReadouts().get(1).valueWidth());

        // word_37E2A and word_37E90 (sonic3k.asm:74895-74920). A raised
        // mark can also replay through the SCORE footprint. Count its ink once.
        int[] digits = {8, 12, 14, 18, 22, 26, 30, 34, 38, 42};
        var expected = new HashSet<Tile>();
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == ':' || c == '.') {
                expected.add(new Tile(positions[i], 16, c == ':' ? 46 : 47));
            } else {
                for (int j = 0; j < (c == '1' ? 2 : 4); j++) {
                    expected.add(new Tile(positions[i] + 8 * (j / 2), 24 + 8 * (j % 2), digits[c - '0'] + j));
                }
            }
        }
        var actual = new HashSet<Tile>();
        for (var tile : frame.tiles()) {
            int index = tile.patternId() - hud.raceTimePatternIndex;
            if (index < 0 || index >= art.patterns().length) continue;
            assertEquals(0, tile.palette());
            assertEquals(0, tile.rowStart());
            assertEquals(8, tile.rowEnd());
            actual.add(new Tile((int) tile.x(), (int) tile.y(), index));
        }
        assertEquals(expected, actual, text);

        // Adjacent 16px cells advance by 12px. Only transparent margins may overlap.
        var ink = new HashSet<Integer>();
        for (var tile : actual) {
            var pattern = art.patterns()[tile.pattern()];
            for (int y = 0; y < 8; y++) for (int x = 0; x < 8; x++) {
                if (pattern.getPixel(x, y) == 0) continue;
                int row = tile.y() + y;
                assertTrue(row > 19 && row < 40, "clear SCORE and RINGS");
                assertTrue(ink.add(row * 320 + tile.x() + x), () -> text + " overlapping ink at " + tile);
            }
        }
    }
}
