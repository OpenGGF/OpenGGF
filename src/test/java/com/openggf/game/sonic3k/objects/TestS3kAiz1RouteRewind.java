package com.openggf.game.sonic3k.objects;

import com.openggf.game.GameServices;
import com.openggf.tests.HeadlessTestFixture;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import static org.junit.jupiter.api.Assertions.*;

/** Reach every milestone independently with ordinary pad inputs before saving the world. */
@RequiresRom(SonicGame.SONIC_3K)
@Tag("slow-suite")
class TestS3kAiz1RouteRewind {
    enum Spot {
        INTRO_HANDOFF, KNUCKLES_WAIT, KNUCKLES_ACTIVE, INTRO_COMPLETE,
        TREE_APPROACH, TREE_LOCK, TREE_RELEASE
    }

    @ParameterizedTest(name = "AIZ1 native 320 Sonic+Tails rewind: {0}")
    @EnumSource(Spot.class)
    void liveSpotRestoresAndReplaysTwice(Spot spot) throws Exception {
        Act1Route.aiz(route -> {
            boolean treeLockSeen = false;
            while (true) {
                treeLockSeen |= treeLocked();
                if (atSpot(spot, route.fixture, treeLockSeen)) break;
                route.step();
            }
            route.replayTwice(90, spot.name());
        });
    }

    private static boolean atSpot(Spot spot, HeadlessTestFixture fixture, boolean treeLockSeen) {
        int knucklesRoutine = GameServices.level().getObjectManager().getActiveObjects().stream()
                .filter(CutsceneKnucklesAiz1Instance.class::isInstance)
                .map(CutsceneKnucklesAiz1Instance.class::cast)
                .mapToInt(CutsceneKnucklesAiz1Instance::getRoutine).findFirst().orElse(-1);
        int x = fixture.sprite().getCentreX() & 0xFFFF;
        return switch (spot) {
            case INTRO_HANDOFF -> AizPlaneIntroInstance.getActiveIntroInstance() != null
                    && AizPlaneIntroInstance.getActiveIntroInstance().getRoutine() == 10;
            // CutsceneKnucklesAiz1: routines 2 (wait trigger) and 6 (stand timer).
            case KNUCKLES_WAIT -> knucklesRoutine == 2;
            case KNUCKLES_ACTIVE -> knucklesRoutine == 6;
            case INTRO_COMPLETE -> fixture.camera().isLevelStarted();
            // Obj_AIZHollowTree captures at $2C99; approach from within 32 pixels.
            case TREE_APPROACH -> x >= 0x2C79 && x < 0x2C99 && !treeLockSeen;
            case TREE_LOCK -> treeLocked();
            case TREE_RELEASE -> treeLockSeen && !fixture.sprite().isObjectMappingFrameControl()
                    && fixture.camera().getMinX() == 0x1300 && fixture.camera().getMaxX() == 0x4000;
        };
    }

    private static boolean treeLocked() {
        // Obj_AIZHollowTree's Player_1 capture writes both camera bounds to $2C60.
        return GameServices.camera().getMinX() == 0x2C60 && GameServices.camera().getMaxX() == 0x2C60;
    }
}
