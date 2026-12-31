package com.openggf.tools;

import com.openggf.audio.AudioRequestObserver;
import com.openggf.game.GameMode;
import com.openggf.game.GameServices;
import com.openggf.game.sonic1.audio.Sonic1Music;
import com.openggf.game.sonic1.objects.Sonic1EndingSonicObjectInstance;
import com.openggf.level.render.SpriteFrameCaptureInternalAccess;
import com.openggf.physics.Direction;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.parallel.Isolated;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

@Isolated
@RequiresRom(SonicGame.SONIC_1)
class TestSonic1Ending {
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void finalZoneThroughFirstCreditsDemo(boolean allEmeralds) throws Exception {
        var settings = new GameplayCaptureSession.Settings(320, "sonic", "", "off", null, null, null);
        try (var session = new GameplayCaptureSession(settings)) {
            session.boot(RomTestUtils.ensureSonic1RomAvailable().toPath(), 6, 0, settings);
            for (int i = 0; i < 120; i++) session.step(null);
            if (allEmeralds) {
                for (int i = 0; i < 6; i++) GameServices.gameState().markEmeraldCollected(i);
            }
            var music = new ArrayList<Integer>();
            var audio = GameServices.audio();
            audio.setRequestObserver((kind, id) -> {
                if (kind == AudioRequestObserver.RequestClass.MUSIC) music.add(id);
            });
            try {
                GameServices.level().requestZoneAndAct(7, allEmeralds ? 0 : 1, true);
                var player = session.player();
                for (int i = 0; i < 1200 && player.isNativeSlotPresent(); i++) session.step(null);
                assertEquals(7, GameServices.level().getCurrentZone());
                assertFalse(player.isNativeSlotPresent(), "End_MoveSon3 replaces the playable slot");
                var ending = GameServices.level().getObjectManager().getActiveObjects().stream()
                        .filter(Sonic1EndingSonicObjectInstance.class::isInstance)
                        .map(Sonic1EndingSonicObjectInstance.class::cast).findFirst().orElseThrow();
                session.step(null); // ESon_Main
                if (allEmeralds) {
                    assertTrue(player.isHidden());
                    assertEquals(0, ending.getCurrentFrame());
                } else {
                    for (int i = 0; i < 216; i++) {
                        assertFalse(player.isHidden(), "keep the player's waiting pose until the leap");
                        assertEquals(3, player.getMappingFrame());
                        assertEquals(Direction.RIGHT, player.getDirection());
                        assertFalse(player.getRenderHFlip());
                        var draw = SpriteFrameCaptureInternalAccess.capture(
                                () -> ending.appendRenderCommands(new ArrayList<>()));
                        assertTrue(draw.calls().isEmpty(), "only the playable sprite draws during the wait");
                        session.step(null);
                    }
                    assertTrue(player.isHidden());
                    assertEquals(5, ending.getCurrentFrame());
                }
                assertEquals(List.of(Sonic1Music.ENDING.id), music);
                for (int i = 0; i < 1500 && GameServices.level().getCurrentZone() != 0; i++) session.step(null);
                assertEquals(GameMode.CREDITS_DEMO, session.loop().getCurrentGameMode());
                assertEquals(0, GameServices.level().getCurrentZone());
                assertEquals(List.of(Sonic1Music.ENDING.id, Sonic1Music.CREDITS.id), music);
            } finally {
                audio.setRequestObserver(AudioRequestObserver.NONE);
            }
        }
    }
}
