package com.openggf.game.soniccd.audio;

import com.openggf.game.GameServices;
import com.openggf.game.soniccd.CdStagePayload;
import com.openggf.game.soniccd.SonicCdGameModule;
import com.openggf.game.soniccd.SonicCdZoneRegistry;
import com.openggf.game.soniccd.level.CdLevel;
import com.openggf.game.soniccd.media.CdTestDisc;
import com.openggf.tools.HeadlessGameBoot;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class TestCdPowerUpMusic {
    @RegisterExtension static final CdTestDisc DISC = new CdTestDisc();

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
