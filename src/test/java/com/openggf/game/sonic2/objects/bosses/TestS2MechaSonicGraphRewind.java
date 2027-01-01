package com.openggf.game.sonic2.objects.bosses;

import com.openggf.audio.AudioRequestObserver;
import com.openggf.game.GameServices;
import com.openggf.game.session.GameplayRunPolicy;
import com.openggf.game.sonic2.audio.Sonic2Music;
import com.openggf.game.sonic2.objects.bosses.Sonic2MechaSonicInstance.MechaSonicDEZWindow;
import com.openggf.game.sonic2.scroll.Sonic2ZoneConstants;
import com.openggf.tests.HeadlessTestFixture;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

@RequiresRom(SonicGame.SONIC_2)
class TestS2MechaSonicGraphRewind {
    @Test
    void defeatAndReturnToTheFight() {
        var game = HeadlessTestFixture.builder().withZoneAndAct(Sonic2ZoneConstants.ZONE_DEZ, 0)
                .startPosition((short) 0x2F0, (short) 0x12C).startPositionIsCentre().build();
        var mode = game.gameplayMode();
        game.sprite().setInvulnerableFrames(1500);
        for (int i = 0; i < 600; i++) {
            game.stepIdleFrames(1);
            var bosses = active(Sonic2MechaSonicInstance.class);
            if (!bosses.isEmpty() && bosses.getFirst().acceptsPlayerAttack()) break;
        }
        game.stepIdleFrames(30); // allow the shutters to finish opening
        var rewind = mode.getRewindRegistry();
        var fight = rewind.capture();
        int slot = onlyWindow().getSlotIndex();
        var music = new ArrayList<Integer>();
        GameServices.audio().setRequestObserver((kind, id) -> {
            if (kind == AudioRequestObserver.RequestClass.MUSIC) music.add(id);
        });
        try {
            defeat(game);
            assertTrue(music.isEmpty(), "the boss track continues after the explosions");
            assertEquals(slot, onlyWindow().getSlotIndex());
            var corridor = rewind.capture();
            for (int i = 0; i < 360 && game.camera().getX() < 0x400; i++) {
                game.stepFrame(false, false, false, true, false);
            }
            assertTrue(game.camera().getX() >= 0x400, () -> "camera X " + game.camera().getX());
            assertTrue(active(MechaSonicDEZWindow.class).isEmpty(), "scroll past the shutters");

            rewind.restore(corridor);
            game.stepIdleFrames(1);
            assertTrue(active(Sonic2MechaSonicInstance.class).isEmpty());
            assertEquals(slot, onlyWindow().getSlotIndex());

            rewind.restore(fight);
            assertEquals(slot, onlyWindow().getSlotIndex());
            assertTrue(onlyWindow().isPersistent(), "the window is watching the fight again");
            defeat(game);
            assertEquals(slot, onlyWindow().getSlotIndex());
            assertFalse(onlyWindow().isPersistent(), "the restored boss closed the same window");

            // The published solo Death Egg track must still release the slot and restart the level music.
            rewind.restore(fight);
            mode.beginSceneRun(GameplayRunPolicy.isolatedAct().withFastRestarts(),
                    Sonic2ZoneConstants.ZONE_DEZ, 0, true);
            music.clear();
            defeat(game);
            assertEquals(List.of(Sonic2Music.DEATH_EGG.id), music);
            assertTrue(active(MechaSonicDEZWindow.class).isEmpty());
        } finally {
            GameServices.audio().setRequestObserver(AudioRequestObserver.NONE);
            mode.endGameplayRun();
        }
    }

    private static void defeat(HeadlessTestFixture game) {
        var boss = active(Sonic2MechaSonicInstance.class).getFirst();
        assertTrue(boss.acceptsPlayerAttack());
        boss.collapseToFinalHit();
        boss.onPlayerAttack(game.sprite(), null);
        game.stepIdleFrames(300);
        assertTrue(active(Sonic2MechaSonicInstance.class).isEmpty());
    }

    private static MechaSonicDEZWindow onlyWindow() {
        var windows = active(MechaSonicDEZWindow.class);
        assertEquals(1, windows.size());
        assertFalse(windows.getFirst().isDestroyed());
        return windows.getFirst();
    }

    private static <T> List<T> active(Class<T> type) {
        return GameServices.level().getObjectManager().getActiveObjects().stream()
                .filter(type::isInstance).map(type::cast).toList();
    }
}
