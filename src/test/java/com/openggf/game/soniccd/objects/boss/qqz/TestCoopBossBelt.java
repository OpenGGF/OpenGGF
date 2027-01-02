package com.openggf.game.soniccd.objects.boss.qqz;

import com.openggf.game.CharacterKey;
import com.openggf.game.GameServices;
import com.openggf.game.GameplayLaunchTeam;
import com.openggf.game.coop.CoopSession;
import com.openggf.game.coop.CoopRoster;
import com.openggf.game.soniccd.CdStagePayload;
import com.openggf.game.soniccd.SonicCdGameModule;
import com.openggf.game.soniccd.SonicCdZoneRegistry;
import com.openggf.game.soniccd.media.CdTestDisc;
import com.openggf.sprites.NativePositionOps;
import com.openggf.tools.GameplayCaptureSession;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.junit.jupiter.api.parallel.Isolated;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

@Isolated
class TestCoopBossBelt {
    @RegisterExtension
    static final CdTestDisc DISC = new CdTestDisc();

    @Test
    void oneBeltCarriesEveryoneAndRemembersEachTakeoffSeparately() throws Exception {
        var settings = new GameplayCaptureSession.Settings(320, "sonic", "sonic,sonic,sonic", "off", null, null, null);
        var sonic = CharacterKey.SONIC;
        var team = new GameplayLaunchTeam(sonic, List.of(sonic, sonic, sonic));
        try (var game = new GameplayCaptureSession(settings)) {
            game.decorateModule(module -> CoopSession.campaign(module.getGameId(), team, CoopSession.CameraRule.PACE).decorate(module));
            var stage = CdStagePayload.R53C;
            game.boot(DISC.borrow(), new SonicCdGameModule(), SonicCdZoneRegistry.zoneIndex(stage),
                    SonicCdZoneRegistry.actIndex(stage), settings);
            var level = GameServices.level();
            var players = CoopRoster.from(level.getWorldSession()).members();
            var belt = level.getObjectManager().createDynamicObject(() -> new QqzBossBelt(null));
            belt.setRoutine(4);
            int limit = QqzBossBelt.PLAYER_LIMIT_X;
            for (var player : players) {
                NativePositionOps.writeXPosResetSubpixel(player, limit + 3);
                player.setAir(false);
            }
            belt.update(1, game.player());
            for (var player : players) assertEquals(limit, player.getCentreX());
            belt.update(2, game.player());
            assertEquals(6, belt.routine());
            var fourth = players.getLast();
            fourth.setXSpeed((short) 768);
            fourth.setYSpeed((short) 32);
            belt.update(3, game.player());
            assertEquals(QqzBossBelt.MIN_SPEED + 8, belt.speed());
            assertEquals(belt.speed(), belt.travel());
            for (var player : players) assertEquals(limit - 1, player.getCentreX());
            fourth.setAir(true);
            fourth.setXSpeed((short) 800);
            fourth.setYSpeed((short) -512);
            belt.update(4, game.player());
            assertEquals(32, fourth.getXSpeed());
            assertEquals(-544, fourth.getYSpeed());
            belt.update(5, game.player());
            assertEquals(32, fourth.getXSpeed());
            assertEquals(-544, fourth.getYSpeed());
        }
    }
}
