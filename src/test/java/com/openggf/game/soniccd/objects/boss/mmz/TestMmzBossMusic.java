package com.openggf.game.soniccd.objects.boss.mmz;

import com.openggf.audio.AudioRequestObserver;
import com.openggf.game.GameServices;
import com.openggf.game.soniccd.CdStagePayload;
import com.openggf.game.soniccd.SonicCdGameModule;
import com.openggf.game.soniccd.SonicCdZoneRegistry;
import com.openggf.game.soniccd.level.CdLevel;
import com.openggf.game.soniccd.media.CdTestDisc;
import com.openggf.sprites.NativePositionOps;
import com.openggf.tools.HeadlessGameBoot;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class TestMmzBossMusic {
    @RegisterExtension
    static final CdTestDisc DISC = new CdTestDisc();

    @Test
    void theFinalBossCommandDoesNotLatchTheOrdinaryBossMusicFlag() throws Exception {
        var stage = CdStagePayload.R83D;
        try (var boot = new HeadlessGameBoot(320, 224)) {
            var loop = boot.boot(DISC.borrow(), new SonicCdGameModule(), SonicCdZoneRegistry.zoneIndex(stage),
                    SonicCdZoneRegistry.actIndex(stage));
            var level = GameServices.level();
            var flags = ((CdLevel) level.getCurrentLevel()).flags();
            for (int tick = 0; tick < 240; tick++) loop.step();
            var player = GameServices.sprites().getMainPlayable();
            NativePositionOps.writeXPosResetSubpixel(player, 0xF00);
            NativePositionOps.writeYPosResetSubpixel(player, 0x1CC);
            GameServices.camera().updatePosition(true);
            // HotaruObject_0_RoutineC spawns Eggman here once both fireflies have gone.
            level.getObjectManager().addDynamicObject(new MmzBossEggman(0xF00, 0x13C));
            for (int tick = 0; tick < 280 && !flags.bossTrackPlaying; tick++) loop.step();
            assertTrue(flags.bossTrackPlaying);
            assertFalse(flags.bossMusic);

            // Disc commands go to the sub-CPU audio source, outside the SMPS timeline.
            List<Integer> music = new ArrayList<>();
            GameServices.audio().setRequestObserver((kind, id) -> {
                if (kind == AudioRequestObserver.RequestClass.MUSIC) music.add(id);
            });
            try {
                player.giveInvincibility(1);
                for (int tick = 0; tick < 8; tick++) loop.step();
                assertEquals(0, player.getInvincibleFrames());
                assertEquals(List.of(level.getCurrentLevelMusicId()), music);
            } finally {
                GameServices.audio().setRequestObserver(null);
            }
        }
    }
}
