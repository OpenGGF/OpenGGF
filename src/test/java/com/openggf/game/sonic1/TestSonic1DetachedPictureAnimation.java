package com.openggf.game.sonic1;

import com.openggf.data.Rom;
import com.openggf.data.RomByteReader;
import com.openggf.game.OscillationManager;
import com.openggf.game.session.SessionManager;
import com.openggf.game.sonic1.constants.Sonic1Constants;
import com.openggf.level.Level;
import com.openggf.level.LevelData;
import com.openggf.level.Pattern;
import com.openggf.tests.TestEnvironment;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Zone pictures and scene level kits show the first AnimateLevelGfx frame, as a normal load
 * does before the first frame (_inc/AnimateLevelGfx.asm). Marble Zone's lava surface and magma
 * exist only as animation writes, so without priming its lava pools drew as empty art.
 */
@RequiresRom(SonicGame.SONIC_1)
class TestSonic1DetachedPictureAnimation {

    @AfterEach
    void tearDown() {
        SessionManager.clear();
    }

    @Test
    void marbleZonePictureMatchesTheLivePrimedLevelAndCarriesItsLava() throws IOException {
        Rom rom = TestEnvironment.currentRom();
        int levelIndex = LevelData.S1_MARBLE_1.levelIndex();
        Level unprimed = new Sonic1(rom).buildDetachedLevel(levelIndex);
        Level picture = new Sonic1(rom).buildDetachedPictureLevel(levelIndex);

        // A normal load primes through the animator against OscillateNumInit's values.
        OscillationManager.resetForSonic1();
        Level live = new Sonic1(rom).buildDetachedLevel(levelIndex);
        new Sonic1PatternAnimator(RomByteReader.fromRom(rom), live, picture.getZoneIndex());

        assertEquals(live.getPatternCount(), picture.getPatternCount());
        for (int i = 0; i < picture.getPatternCount(); i++) {
            assertTrue(samePixels(live.getPattern(i), picture.getPattern(i)), "tile " + i);
        }
        boolean lavaChanged = false;
        for (int i = Sonic1Constants.ARTTILE_MZ_ANIMATED_LAVA; i < Sonic1Constants.ARTTILE_MZ_ANIMATED_LAVA + 8; i++) {
            lavaChanged |= i >= unprimed.getPatternCount() || !samePixels(unprimed.getPattern(i), picture.getPattern(i));
        }
        assertTrue(lavaChanged, "the unprimed build must lack the lava surface the picture now carries");
    }

    private static boolean samePixels(Pattern a, Pattern b) {
        for (int y = 0; y < Pattern.PATTERN_HEIGHT; y++) {
            for (int x = 0; x < Pattern.PATTERN_WIDTH; x++) {
                if (a.getPixel(x, y) != b.getPixel(x, y)) {
                    return false;
                }
            }
        }
        return true;
    }
}
