package com.openggf.game.soniccd.audio;

import com.openggf.debug.playback.Bk2FrameInput;
import com.openggf.game.GameServices;
import com.openggf.game.soniccd.CdStagePayload;
import com.openggf.game.soniccd.SonicCdGameModule;
import com.openggf.game.soniccd.SonicCdZoneRegistry;
import com.openggf.game.soniccd.level.CdLevel;
import com.openggf.game.soniccd.media.CdTestDisc;
import com.openggf.tools.GameplayCaptureSession;
import com.openggf.tools.HeadlessGameBoot;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class TestCdPowerUpMusic {
    @RegisterExtension static final CdTestDisc DISC = new CdTestDisc();

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void stockChargeRingsThroughHurtOrStopsOnCurledLanding(boolean hurt) throws Exception {
        var settings = new GameplayCaptureSession.Settings(320, "sonic", "", "off", null, null, null);
        try (var game = new GameplayCaptureSession(settings)) {
            game.enableAudio();
            game.boot(DISC.borrow(), new SonicCdGameModule(), 0, 0, settings);
            for (int i = 0; i < 180; i++) game.step(null);
            int direction = hurt ? 1 : 2;
            var held = new Bk2FrameInput(0, direction, 0, false, "");
            for (int i = 0; i < 8; i++) game.step(held);
            game.step(new Bk2FrameInput(0, direction | 16, 1, false, ""));
            for (int i = 0; i < 12; i++) game.step(held);
            var player = game.player();
            assertTrue(com.openggf.sprites.managers.SpinDashState.chargeUnderWay(player));
            var effects = new ArrayList<Integer>();
            var audio = GameServices.audio();
            audio.setRequestObserver((kind, id) -> effects.add(id));
            try {
                if (hurt) {
                    player.addRings(3);
                    assertTrue(player.applyHurt(player.getCentreX() + 10));
                } else {
                    player.setCentreY((short) (player.getCentreY() - 40));
                    player.setAir(true);
                }
                for (int i = 0; i < 90 && player.getAir(); i++) game.step(hurt ? null : held);
                assertFalse(player.getAir());
                assertEquals(hurt ? 0 : 1, effects.stream().filter(id -> id == 0xAB).count());
                if (hurt) {
                    game.step(null);
                    assertTrue(effects.contains(0xAB));
                }
            } finally {
                audio.setRequestObserver(null);
            }
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void nativeJumpLandingAndRollStopEachRequestOneStop(boolean jump) throws Exception {
        var settings = new GameplayCaptureSession.Settings(320, "sonic", "", "off", null, null, null);
        try (var game = new GameplayCaptureSession(settings)) {
            game.enableAudio();
            game.boot(DISC.borrow(), new SonicCdGameModule(), 0, 0, settings);
            for (int i = 0; i < 180; i++) game.step(null);
            var right = new Bk2FrameInput(0, 8, 0, false, "");
            for (int i = 0; i < 40; i++) game.step(right);
            game.step(new Bk2FrameInput(0, jump ? 24 : 2, jump ? 1 : 0, false, ""));
            var player = game.player();
            assertTrue(player.getRolling());
            assertEquals(jump, player.getAir());
            var effects = new ArrayList<Integer>();
            var audio = GameServices.audio();
            audio.setRequestObserver((kind, id) -> effects.add(id));
            try {
                for (int i = 0; i < 360 && player.getRolling(); i++) game.step(jump ? right : null);
                assertFalse(player.getRolling());
                assertEquals(1, effects.stream().filter(id -> id == 0xAB).count());
            } finally {
                audio.setRequestObserver(null);
            }
        }
    }

    @ParameterizedTest
    @EnumSource(value = CdStagePayload.class, names = {"R11A", "R11B", "R11C", "R11D"})
    void lastPowerUpRestoresTheStageUnlessTheBossOwnsMusic(CdStagePayload stage) throws Exception {
        try (var boot = new HeadlessGameBoot(320, 224)) {
            var loop = boot.boot(DISC.borrow(), new SonicCdGameModule(), SonicCdZoneRegistry.zoneIndex(stage),
                    SonicCdZoneRegistry.actIndex(stage));
            for (int i = 0; i < 240; i++) loop.step();
            var player = GameServices.sprites().getMainPlayable();
            var requests = new ArrayList<Integer>();
            var audio = GameServices.audio();
            audio.setRequestObserver((kind, id) -> {
                if (kind == com.openggf.audio.AudioRequestObserver.RequestClass.MUSIC) requests.add(id);
            });
            try {
                int music = SonicCdAudioProfile.stageMusicCommand(stage);
                var expected = stage == CdStagePayload.R11B ? List.of(0x0E, music) : List.of(music);
                for (int invincibility : new int[]{0, 4, 12}) {
                    player.giveSpeedShoes(8);
                    if (invincibility > 0) player.giveInvincibility(invincibility);
                    requests.clear();
                    int duration = Math.max(8, invincibility);
                    for (int i = 1; i < duration; i++) loop.step();
                    assertTrue(requests.isEmpty());
                    loop.step();
                    assertFalse(player.hasSpeedShoes());
                    assertEquals(expected, requests);
                }
                ((CdLevel) GameServices.level().getCurrentLevel()).flags().bossMusic = true;
                player.giveSpeedShoes(8);
                requests.clear();
                for (int i = 0; i < 8; i++) loop.step();
                assertFalse(player.hasSpeedShoes());
                assertTrue(requests.isEmpty());
            } finally {
                audio.setRequestObserver(null);
            }
        }
    }
}
