package com.openggf.game.sonic3k.objects;

import com.openggf.audio.rewind.AudioCommand;
import com.openggf.game.GameServices;
import com.openggf.game.sonic3k.audio.Sonic3kMusic;
import com.openggf.game.sonic3k.constants.Sonic3kObjectIds;
import com.openggf.game.sonic3k.constants.Sonic3kZoneIds;
import com.openggf.level.objects.ObjectConstructionContext;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import com.openggf.tools.GameplayCaptureSession;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

@RequiresRom(SonicGame.SONIC_3K)
class TestS3kBossPowerUpMusic {
    @ParameterizedTest
    @CsvSource({"0x200, 0x820", "0x1700, 0x420"})
    void sanctuaryRematchesStartTheBossTrackAfterTheFade(int x, int y) throws Exception {
        var settings = new GameplayCaptureSession.Settings(320, "sonic", "", "off",
                null, x, y, null, false, false, null, null, true, null, false, false, "NATIVE", "NORMAL");
        try (var session = new GameplayCaptureSession(settings)) {
            session.boot(RomTestUtils.ensureSonic3kRomAvailable().toPath(), Sonic3kZoneIds.ZONE_SSZ, 0, settings);
            var timeline = GameServices.audio().commandTimeline();
            timeline.clear();
            for (int tick = 0; tick < 240; tick++) session.step(null);
            collectInvincibility(session.player());
            assertEquals(List.of(Sonic3kMusic.BOSS.id), musicRequests(),
                    "The boss flag also prevents a new monitor from interrupting the rematch");
        }
    }

    @ParameterizedTest
    @CsvSource({"320, false", "352, false", "320, true", "352, true"})
    void expiryDuringGolemWakeupRestartsTheMinibossTrack(int width, boolean superForm) throws Exception {
        var settings = new GameplayCaptureSession.Settings(width, "sonic", "knuckles", "off",
                null, 0x43B8, 0x9C0, null, false, false, null, null, false, null, false, false, "NATIVE", "NORMAL");
        try (var session = new GameplayCaptureSession(settings)) {
            session.boot(RomTestUtils.ensureSonic3kRomAvailable().toPath(), Sonic3kZoneIds.ZONE_SOZ, 0, settings);
            var player = session.player();
            var timeline = GameServices.audio().commandTimeline();
            timeline.clear();
            if (superForm) {
                player.setRingCount(20);
                assertTrue(player.getSuperStateController().activateFromMonitor());
            } else {
                collectInvincibility(player);
                assertEquals(150, player.getInvincibleFrames());
            }
            // Let the camera admit the arena, the sand rise and the golem wake up.
            // Neither the boss flag nor the music is supplied by the test.
            for (int frame = 0; frame < 1330; frame++) session.step(null);
            assertEquals(0, player.getInvincibleFrames());
            assertEquals(0, player.getRingCount());
            assertFalse(player.isSuperSonic());
            assertEquals(List.of(Sonic3kMusic.INVINCIBILITY.id,
                            Sonic3kMusic.MINIBOSS_S3.id, Sonic3kMusic.MINIBOSS_S3.id),
                    musicRequests());
        }
    }

    private static void collectInvincibility(AbstractPlayableSprite player) {
        var services = GameServices.level().getObjectManager().getObjectServices();
        var monitor = ObjectConstructionContext.construct(services, () -> new Sonic3kMonitorObjectInstance(
                new ObjectSpawn(player.getCentreX(), player.getCentreY(), Sonic3kObjectIds.MONITOR,
                        8, 0, false, 0)));
        monitor.setServices(services);
        monitor.applyPowerup(player);
    }

    private static List<Integer> musicRequests() {
        return GameServices.audio().commandTimeline().entries().stream().map(entry -> entry.command())
                .filter(AudioCommand.PlayMusic.class::isInstance)
                .map(AudioCommand.PlayMusic.class::cast)
                .map(AudioCommand.PlayMusic::musicId).toList();
    }
}
