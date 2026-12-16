package com.openggf.game.sonic3k.objects;

import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@RequiresRom(SonicGame.SONIC_3K)
@Tag("slow-suite")
class TestS3kAiz1RoutePilot {
    @Test
    void act1RouteReachesTheAct2Reload() throws Exception {
        Act1Route.aiz(Act1Route::complete);
    }
}
