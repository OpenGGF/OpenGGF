package com.openggf.game.sonic2.kis2;

import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.Test;

@RequiresRom(SonicGame.SONIC_2)
class TestKis2LevelSelect {
    @Test
    void chipCodeAwardsTheEmeraldsOnTheLastSoundAndStockCodeDoesNot() throws Exception {
        TestRetailMenuCheats.assertEmeraldCode(
                true, new int[] {4, 1, 2, 6}, new int[] {1, 6, 7, 7, 7, 2, 1, 6});
    }
}
