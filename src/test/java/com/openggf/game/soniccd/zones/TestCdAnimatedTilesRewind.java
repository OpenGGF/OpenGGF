package com.openggf.game.soniccd.zones;

import com.openggf.game.GameServices;
import com.openggf.game.session.SessionManager;
import com.openggf.game.soniccd.CdStagePayload;
import com.openggf.game.soniccd.SonicCdGameModule;
import com.openggf.game.soniccd.SonicCdZoneRegistry;
import com.openggf.game.soniccd.media.CdTestDisc;
import com.openggf.level.Pattern;
import com.openggf.tools.HeadlessGameBoot;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.*;

class TestCdAnimatedTilesRewind {
    @RegisterExtension
    static final CdTestDisc DISC = new CdTestDisc();

    // AnimateStageGfx destinations in the TTZ and MMZ presentation catalogues.
    @ParameterizedTest
    @CsvSource({"R41A, 0x4500, 48", "R81A, 0x3DA0, 52", "R83D, 0x3A60, 40"})
    void restoreRepaintsTheTilesAndResumesTheirClocks(CdStagePayload stage, int address, int count) throws Exception {
        try (var boot = new HeadlessGameBoot(320, 224)) {
            boot.boot(DISC.borrow(), new SonicCdGameModule(), SonicCdZoneRegistry.zoneIndex(stage),
                    SonicCdZoneRegistry.actIndex(stage));
            var tiles = GameServices.level().getAnimatedPatternManager();
            var rewind = SessionManager.getCurrentGameplayMode().getRewindRegistry();
            var checkpoint = rewind.capture();
            var before = pixels(address, count);
            int ticks = 0;
            while (ticks < 60 && Arrays.equals(before, pixels(address, count))) {
                tiles.update();
                ticks++;
            }
            var changed = pixels(address, count);
            assertFalse(Arrays.equals(before, changed));
            rewind.restore(checkpoint);
            assertArrayEquals(before, pixels(address, count));
            for (int i = 0; i < ticks; i++) tiles.update();
            assertArrayEquals(changed, pixels(address, count));
        }
    }

    private static byte[] pixels(int address, int count) {
        var level = GameServices.level().getCurrentLevel();
        var data = new byte[count * Pattern.PATTERN_SIZE_IN_MEM];
        for (int i = 0; i < count; i++) {
            level.getPattern(address / Pattern.PATTERN_SIZE_IN_ROM + i).copyInto(data, i * Pattern.PATTERN_SIZE_IN_MEM);
        }
        return data;
    }
}
