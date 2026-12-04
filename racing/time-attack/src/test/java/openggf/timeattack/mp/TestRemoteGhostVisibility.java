package openggf.timeattack.mp;

import com.openggf.mods.run.GhostPose;
import com.openggf.mods.run.PlayerPose;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class TestRemoteGhostVisibility {
    private static final GhostPose SONIC = new GhostPose("net:1", "sonic",
            new PlayerPose(100, 120, 0, false, false, 0, false, false), "SONIC", 0.5f);
    private final RemoteGhostVisibility visibility = new RemoteGhostVisibility();

    @Test
    void fadesInAndOutOverTheHeldPoseAndScalesPlaybackOpacity() {
        int duration = RemoteGhostVisibility.FADE_FRAMES;
        for (int elapsed = 1; elapsed <= duration; elapsed++) {
            GhostPose pose = visibility.advance(List.of(SONIC)).getFirst();
            assertEquals(0.5f * elapsed / duration, pose.opacity());
            assertFalse(pose.retiring());
        }
        for (int remaining = duration - 1; remaining > 0; remaining--) {
            GhostPose pose = visibility.advance(List.of()).getFirst();
            assertEquals(0.5f * remaining / duration, pose.opacity());
            assertEquals(SONIC.pose(), pose.pose());
            assertEquals("SONIC", pose.nameplate());
            assertTrue(pose.retiring());
        }
        assertTrue(visibility.advance(List.of()).isEmpty());
    }

    @Test
    void reentryReversesTheFadeAndClearingTheRoomDropsItsPoses() {
        for (int i = 0; i < 4; i++) visibility.advance(List.of(SONIC));
        GhostPose retiring = visibility.advance(List.of()).getFirst();
        GhostPose resumed = visibility.advance(List.of(SONIC)).getFirst();
        assertTrue(resumed.opacity() > retiring.opacity());
        assertFalse(resumed.retiring());
        visibility.clear();
        assertTrue(visibility.advance(List.of()).isEmpty());
    }
}
