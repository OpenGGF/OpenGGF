package com.openggf;

import com.openggf.control.CoopLocalInput;
import com.openggf.game.CharacterKey;
import com.openggf.game.GameServices;
import com.openggf.game.GameplayLaunchTeam;
import com.openggf.game.coop.CoopEvent;
import com.openggf.control.CoopInputFrame;
import com.openggf.game.coop.CoopSession;
import com.openggf.game.coop.CoopPause;
import com.openggf.game.coop.CoopRoster;
import com.openggf.game.internal.HostedGameMedia;
import com.openggf.game.soniccd.CdStagePayload;
import com.openggf.game.soniccd.SonicCdGameModule;
import com.openggf.game.soniccd.SonicCdZoneRegistry;
import com.openggf.game.soniccd.level.CdLevel;
import com.openggf.game.soniccd.media.CdTestDisc;
import com.openggf.game.soniccd.timetravel.CdTimeTravel;
import com.openggf.game.soniccd.zones.CdPaletteCycle;
import com.openggf.game.soniccd.objects.common.CdTimePost;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.TouchCategory;
import com.openggf.level.objects.TouchResponseResult;
import com.openggf.tools.GameplayCaptureSession;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.junit.jupiter.api.parallel.Isolated;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.Collections;

import static org.junit.jupiter.api.Assertions.*;

@Isolated
class TestCoopCdCampaign {
    @RegisterExtension static final CdTestDisc DISC = new CdTestDisc();

    private GameplayCaptureSession.Settings settings(int count) {
        return new GameplayCaptureSession.Settings(320, "sonic",
                String.join(",", Collections.nCopies(count - 1, "sonic")), "off", null, null, null);
    }

    private CoopRoster start(GameplayCaptureSession game, int count) throws Exception {
        var team = new GameplayLaunchTeam(CharacterKey.SONIC, Collections.nCopies(count - 1, CharacterKey.SONIC));
        game.decorateModule(module -> CoopSession.campaign(module.getGameId(), team, CoopSession.CameraRule.PACE).decorate(module));
        int zone = SonicCdZoneRegistry.zoneIndex(CdStagePayload.R41A);
        int act = SonicCdZoneRegistry.actIndex(CdStagePayload.R41A);
        game.boot(DISC.borrow(), new SonicCdGameModule(), zone, act, settings(count));
        HostedGameMedia.of(GameServices.module()).prepareDirectCampaign(GameServices.module(), zone, act);
        game.loop().setReturnToMasterTitleHandler(() -> fail("Unexpected campaign exit"));
        for (int i = 0; i < 160; i++) step(game, CoopInputFrame.NEUTRAL);
        return CoopRoster.from(GameServices.level().getWorldSession());
    }

    private void step(GameplayCaptureSession game, CoopInputFrame frame) {
        CoopLocalInput.withFrame(game.loop().getInputHandler(), frame, game.loop()::step);
    }

    @ParameterizedTest @ValueSource(booleans = {false, true})
    void pastPostTakesThePartyThroughTheProgramAndKeepsBalances(boolean leave) throws Exception {
        int count = leave ? 3 : 2;
        try (var game = new GameplayCaptureSession(settings(count))) {
            var party = start(game, count);
            if (leave) {
                new CoopPause(party, () -> 0).apply(new CoopEvent(0, CoopEvent.Kind.LEAVE, 0, 1));
                step(game, CoopInputFrame.NEUTRAL);
            }
            var first = party.members().get(count - 2);
            var second = party.members().getLast();
            first.setRingCount(3);
            second.setRingCount(7);
            var time = CdTimeTravel.of(GameServices.module());
            var driver = leave ? second : first;
            var other = leave ? first : second;
            var post = GameServices.level().getObjectManager().createDynamicObject(() ->
                    new CdTimePost(new ObjectSpawn(80, driver.getCentreY(), 0x19, CdTimePost.PAST_SUBTYPE, 0, false, 0)));
            post.update(0, first);
            var touch = new TouchResponseResult(0x1F, 14, 32, TouchCategory.SPECIAL);
            post.onTouchResponse(driver, touch, 0);
            post.onTouchResponse(other, touch, 0);
            post.update(1, first);
            assertSame(driver, time.driver(first));
            for (int i = 0; i < 220 && time.warpTimer() < 210; i++) {
                first.setCentreX((short) 80);
                second.setCentreX((short) 56);
                driver.setGSpeed((short) 0x700);
                other.setGSpeed((short) 0);
                step(game, CoopInputFrame.NEUTRAL);
            }
            assertTrue(time.warpTimer() >= 210, "Idle partner must not cancel a charge");
            for (int i = 0; i < 1200 && ((CdLevel) GameServices.level().getCurrentLevel()).payload() != CdStagePayload.R41B; i++) {
                step(game, CoopInputFrame.NEUTRAL);
            }
            assertEquals(CdStagePayload.R41B, ((CdLevel) GameServices.level().getCurrentLevel()).payload());
            assertSame(party, CoopRoster.from(GameServices.level().getWorldSession()));
            assertEquals(leave, party.vacant(0));
            assertEquals(3, first.getRingCount());
            assertEquals(7, second.getRingCount());
            assertEquals(10, GameServices.level().getLevelGamestate().getRings());
            assertFalse(((CdLevel) GameServices.level().getCurrentLevel()).flags().scrollLock);
            for (int i = 0; i < 150; i++) step(game, new CoopInputFrame(8, 8, 8, 0));
            assertFalse(first.isControlLocked() || second.isControlLocked());
            assertEquals(8, CoopInputFrame.encode(party.input(count - 1)));
        }
    }

    @ParameterizedTest @ValueSource(ints = {0, 3})
    void fourSeatsKeepSeparateAirBubblesAndSinkThroughRewind(int swimmer) throws Exception {
        try (var game = new GameplayCaptureSession(settings(4))) {
            game.enableLiveRewind();
            var party = start(game, 4);
            var first = party.members().get(swimmer);
            var other = party.members().get(3 - swimmer);
            var stage = com.openggf.game.soniccd.player.CdPlayerStage.of(first);
            first.setInWater(true);
            stage.onWaterEntry(first);
            for (int i = 0; i < 241; i++) stage.afterPlayerSlot(first);
            assertEquals(25, stage.water(first).drownTimer());
            other.setInWater(true);
            stage.onWaterEntry(other);
            assertEquals(25, stage.water(first).drownTimer());
            for (int i = 0; i < 60; i++) {
                stage.afterPlayerSlot(first);
                stage.afterPlayerSlot(other);
            }
            assertEquals(24, stage.water(first).drownTimer());
            assertEquals(29, stage.water(other).drownTimer());
            assertTrue(com.openggf.game.soniccd.player.CdPlayerWater.breatheAtBubble(
                    other, other.getCentreX(), other.getCentreY() - 4,
                    ((CdLevel) GameServices.level().getCurrentLevel()).variant()));
            assertEquals(24, stage.water(first).drownTimer());
            assertEquals(30, stage.water(other).drownTimer());
            other.setInWater(false);
            for (int i = 0; i < 1600 && !stage.water(first).sinking(); i++) stage.afterPlayerSlot(first);
            assertTrue(first.isDrowningPreDeath());
            var registry = com.openggf.game.session.SessionManager.getCurrentGameplayMode().getRewindRegistry();
            var cycle = assertInstanceOf(CdPaletteCycle.class, GameServices.level().getAnimatedPaletteManager());
            var colours = cycle.captureState();
            var before = registry.capture();
            // The palette can complete a whole cycle during the sink. Restore once
            // while both the colour phase and the swimmer's countdown differ.
            for (int i = 0; i < 17; i++) step(game, CoopInputFrame.NEUTRAL);
            assertNotEquals(colours, cycle.captureState());
            assertEquals(103, stage.water(first).capture().sink());
            for (int attempt = 0; attempt < 2; attempt++) {
                registry.restore(before);
                assertEquals(colours, cycle.captureState());
                assertEquals(120, stage.water(first).capture().sink());
                for (int i = 1; i <= 120; i++) {
                    step(game, CoopInputFrame.NEUTRAL);
                    assertEquals(120 - i, stage.water(first).capture().sink());
                    for (var dry : party.members()) {
                        if (dry == first) continue;
                        assertFalse(dry.getDead() || dry.isDrowningPreDeath() || party.returning(dry));
                    }
                }
                assertTrue(first.getDead());
                assertFalse(party.wipe());
            }
        }
    }
}
