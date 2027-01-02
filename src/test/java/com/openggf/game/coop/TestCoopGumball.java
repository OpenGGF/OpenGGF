package com.openggf.game.coop;

import com.openggf.game.CharacterKey;
import com.openggf.game.GameServices;
import com.openggf.game.GameplayLaunchTeam;
import com.openggf.game.ShieldType;
import com.openggf.game.sonic3k.objects.GumballItemObjectInstance;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import com.openggf.tools.GameplayCaptureSession;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

@Isolated
@RequiresRom(SonicGame.SONIC_3K)
class TestCoopGumball {
    @Test
    void stockShieldStillBelongsToPlayerOneWithCameraOnSidekick() throws Exception {
        var settings = new GameplayCaptureSession.Settings(320, "sonic", "tails", "off", null, null, null);
        try (var game = new GameplayCaptureSession(settings)) {
            game.boot(RomTestUtils.ensureSonic3kRomAvailable().toPath(), 3, 0, settings);
            game.loop().step();
            var friend = GameServices.sprites().getRegisteredSidekicks().getFirst();
            GameServices.camera().setFocusedSprite(friend);
            var spawn = new ObjectSpawn(friend.getCentreX(), friend.getCentreY(), 0, 6, 0, false, 0);
            var item = GameServices.level().getObjectManager().createDynamicObject(() -> new GumballItemObjectInstance(spawn));
            item.onTouchResponse(friend, null, 1);
            assertEquals(ShieldType.BUBBLE, game.player().getShieldType());
            assertNotEquals(ShieldType.BUBBLE, friend.getShieldType());
        }
    }

    @Test
    void fourthSeatCanCollectAnEjectedShieldWhileCameraFollowsAnotherPlayer() throws Exception {
        var settings = new GameplayCaptureSession.Settings(320, "sonic", "sonic,sonic,sonic", "off", null, null, null);
        var sonic = CharacterKey.SONIC;
        var team = new GameplayLaunchTeam(sonic, List.of(sonic, sonic, sonic));
        try (var game = new GameplayCaptureSession(settings)) {
            game.decorateModule(module -> CoopSession.campaign(module.getGameId(), team, CoopSession.CameraRule.P1).decorate(module));
            game.boot(RomTestUtils.ensureSonic3kRomAvailable().toPath(), 3, 0, settings);
            var level = GameServices.level();
            var players = CoopRoster.from(level.getWorldSession()).members();
            var collector = players.getLast();
            collector.setCentreX((short) (game.player().getCentreX() + 96));
            var spawn = new ObjectSpawn(collector.getCentreX(), collector.getCentreY(), 0, 5, 0, false, 0);
            var item = level.getObjectManager().createDynamicObject(() -> new GumballItemObjectInstance(spawn, 0, true));
            item.update(1, game.player());
            assertEquals(ShieldType.FIRE, collector.getShieldType());
            assertNotEquals(ShieldType.FIRE, game.player().getShieldType());
        }
    }
}
