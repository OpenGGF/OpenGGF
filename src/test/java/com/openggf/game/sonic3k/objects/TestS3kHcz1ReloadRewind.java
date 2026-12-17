package com.openggf.game.sonic3k.objects;

import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@RequiresRom(SonicGame.SONIC_3K)
@Tag("slow-suite")
class TestS3kHcz1ReloadRewind {
    @Test
    void seamlessReloadIsolatesHistoryAndNewActReplays() throws Exception {
        Act1Route.hcz(320, Act1Route::checkReload);
    }
}
