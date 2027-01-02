package com.openggf;

import com.openggf.game.GameId;
import com.openggf.game.GameServices;
import com.openggf.game.ShieldType;
import com.openggf.game.session.GameplayRunPolicy;
import com.openggf.game.session.SessionManager;
import com.openggf.level.PreparedLevelWorkerTestSync;
import com.openggf.mods.run.RunArea;
import com.openggf.mods.run.RunHandle;
import com.openggf.mods.run.RunSpec;
import com.openggf.sprites.NativePositionOps;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.sprites.playable.CrossingMoves;
import com.openggf.sprites.playable.SidekickCpuController;
import com.openggf.sprites.playable.Tails;
import com.openggf.tests.RomTestUtils;
import com.openggf.tools.GameplayCaptureSession;
import com.openggf.tools.PresentationOffscreenTestContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.io.File;
import java.util.ArrayList;

import static com.openggf.TestHostedCartridgeHandoff.*;
import static com.openggf.sprites.playable.AbstractPlayableSprite.INPUT_DOWN;
import static com.openggf.sprites.playable.AbstractPlayableSprite.INPUT_JUMP;
import static com.openggf.sprites.playable.AbstractPlayableSprite.INPUT_LEFT;
import static com.openggf.sprites.playable.AbstractPlayableSprite.INPUT_RIGHT;
import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** Each character uses the moves of the game it stands in, on both sides of the bar between two cartridges. */
class TestHostedCrossingMoves {
    private static final RunHandle.Runway AIZ_STRIP = new RunHandle.Runway(0x1100, 128, 0xD00, 0x1500, 0x1250);
    private static final RunHandle.Encounter AIZ_2 = new RunHandle.Encounter(0, 1, 0x4830, 0x1F9, 2);
    private GameplayCaptureSession session;
    private AbstractPlayableSprite player;
    private Tails departedPartner;
    private int bar;

    @AfterEach void close() {
        if (session != null) session.close();
    }

    @Test void spinDashStartsAtTheBarAndStopsBehindIt() throws Exception {
        enter(GameId.S1, RomTestUtils.ensureSonic1RomAvailable(), GHZ, GHZ_STRIP,
                GameId.S2, RomTestUtils.ensureSonic2RomAvailable(), EHZ_APPROACH, "sonic", null);
        assertFalse(charges(), "Sonic 1 has no Spin Dash");
        var before = player.captureRewindState();
        walkTo(bar + 24);
        assertTrue(charges(), "the next game's move starts at the bar");
        var after = player.captureRewindState();
        player.restoreRewindState(before);
        assertFalse(charges(), "a rewind restores the game behind the bar");
        player.restoreRewindState(after);
        assertTrue(charges());
        walkTo(bar - 24);
        assertFalse(charges(), "going back returns to the old game");
    }

    @Test void chargeUnderWayAtTheBarFinishes() throws Exception {
        enter(GameId.S2, RomTestUtils.ensureSonic2RomAvailable(), EHZ, EHZ_STRIP,
                GameId.S1, RomTestUtils.ensureSonic1RomAvailable(), GHZ, "sonic", null);
        assertTrue(charges(), "the old game keeps its Spin Dash up to the bar");
        walkTo(bar - 8);
        crouch();
        step(session, INPUT_DOWN | INPUT_JUMP);
        NativePositionOps.writeXPosPreserveSubpixel(player, bar + 4);
        for (int i = 0; i < 4; i++) step(session, INPUT_DOWN);
        assertTrue(player.getSpindash(), "crossing keeps the charge");
        step(session, 0);
        assertTrue(player.getRolling() && Math.abs(player.getGSpeed()) >= 0x700,
                "the charge releases at its own speed: %x".formatted(player.getGSpeed()));
        settle();
        walkTo(bar + 24);
        assertFalse(charges(), "Sonic 1 owns the character after the move");
    }

    @Test void flightContinuesOverTheBarUntilTheLanding() throws Exception {
        enter(GameId.S3K, RomTestUtils.ensureSonic3kRomAvailable(), AIZ, AIZ_STRIP,
                GameId.S2, RomTestUtils.ensureSonic2RomAvailable(), EHZ_APPROACH, "tails", null);
        walkTo(bar - 60);
        fly();
        assertNotEquals(0, player.getDoubleJumpFlag(), "Sonic 3 Tails flies up to the bar");
        for (int i = 0; i < 240 && player.getCentreX() < bar + 8; i++) step(session, INPUT_RIGHT);
        assertTrue(player.getAir() && player.getDoubleJumpFlag() != 0, "the flight goes on over the bar");
        int time = player.getDoubleJumpProperty() & 0xff;
        for (int i = 0; i < 4; i++) step(session, 0);
        assertTrue((player.getDoubleJumpProperty() & 0xff) < time, "and keeps its own timer");
        settle();
        fly();
        assertEquals(0, player.getDoubleJumpFlag(), "Sonic 2 Tails cannot fly");
    }

    @Test void partnerChangesAtItsOwnCrossing() throws Exception {
        enter(GameId.S3K, RomTestUtils.ensureSonic3kRomAvailable(), AIZ, AIZ_STRIP,
                GameId.S2, RomTestUtils.ensureSonic2RomAvailable(), EHZ_APPROACH, "sonic", null);
        // Boss Rush runs alone today. Add a follower the way the handoff adds its own team.
        var partner = new Tails("partner", (short) 0, (short) 0);
        partner.setCpuControlled(true);
        partner.setCpuController(new SidekickCpuController(partner, player));
        NativePositionOps.writeXPosResetSubpixel(partner, player.getCentreX() - 24);
        NativePositionOps.writeYPosResetSubpixel(partner, player.getCentreY());
        GameServices.sprites().addSprite(partner, "tails");
        CrossingMoves.of(departedPartner, java.util.Map.of()).give(partner, bar);
        boolean apart = false;
        for (int i = 0; i < 400 && partner.getCentreX() < bar + 8; i++) {
            step(session, INPUT_RIGHT);
            assertEquals(player.getCentreX() < bar, player.getGameRules().playerCapability().instaShieldEnabled());
            assertEquals(partner.getCentreX() < bar, partner.getGameRules().playerCapability().tailsFlightEnabled());
            apart |= player.getCentreX() >= bar && partner.getCentreX() < bar;
        }
        assertTrue(apart, "the partner crossed later than the leader");
        assertTrue(partner.getCentreX() >= bar);
    }

    @Test void elementalShieldKeepsItsMoveUpToTheBar() throws Exception {
        enter(GameId.S3K, RomTestUtils.ensureSonic3kRomAvailable(), AIZ, AIZ_STRIP,
                GameId.S2, RomTestUtils.ensureSonic2RomAvailable(), EHZ_APPROACH, "sonic", ShieldType.FIRE);
        assertEquals(ShieldType.BASIC, player.getShieldType());
        assertTrue(fireDash(), "the picture behind the bar still shows the fire shield");
        walkTo(bar + 24);
        assertFalse(fireDash());
    }

    /** Angel Island 2's surface cell is 3 pixels deep. The ground before the bar needs the solid cells below it too. */
    @Test void jumpsLandOnTheShallowGroundBeforeTheBar() throws Exception {
        var rom = RomTestUtils.ensureSonic3kRomAvailable();
        enter(GameId.S3K, rom, AIZ, AIZ_STRIP, GameId.S3K, rom, AIZ_2, "sonic", null);
        walkTo(bar - 60);
        int standing = player.getCentreY();
        var rewind = SessionManager.getCurrentGameplayMode().getRewindRegistry();
        for (int hold = 2; hold <= 20; hold += 2) {
            for (int i = 0; i < hold; i++) step(session, INPUT_JUMP);
            assertTrue(player.getAir());
            for (int i = 0; i < 120 && player.getYSpeed() <= 0; i++) step(session, 0);
            assertTrue(player.getYSpeed() > 0, "never started falling, jump held for " + hold);
            var falling = rewind.capture();
            int frames = land(standing, hold);
            rewind.restore(falling);
            assertEquals(frames, land(standing, hold), "a rewind lands on the same frame");
        }
    }

    private int land(int standing, int hold) {
        int frames = 0;
        for (; frames < 120 && player.getAir(); frames++) {
            step(session, 0);
            assertTrue(player.getCentreY() <= standing + 8, "fell through the floor, jump held for " + hold);
        }
        assertFalse(player.getAir(), "never landed, jump held for " + hold);
        assertEquals(standing, player.getCentreY());
        return frames;
    }

    private void fly() {
        for (int i = 0; i < 12; i++) step(session, INPUT_JUMP);
        step(session, 0);
        for (int i = 0; i < 40 && player.getAir() && player.getDoubleJumpFlag() == 0; i++) {
            step(session, (i & 1) == 0 ? INPUT_JUMP : 0);
        }
    }

    private boolean fireDash() {
        for (int i = 0; i < 12; i++) step(session, INPUT_JUMP);
        step(session, 0);
        boolean dashed = false;
        for (int i = 0; i < 60 && player.getAir(); i++) {
            step(session, (i & 1) == 0 ? INPUT_JUMP : 0);
            dashed |= Math.abs(player.getXSpeed()) >= 0x700;
        }
        settle();
        return dashed;
    }

    /** Crouch and press jump. A game without the move jumps instead. */
    private boolean charges() {
        crouch();
        step(session, INPUT_DOWN | INPUT_JUMP);
        boolean charging = player.getSpindash();
        com.openggf.sprites.managers.SpinDashState.cancelCharge(player);
        settle();
        return charging;
    }

    private void crouch() {
        settle();
        for (int i = 0; i < 4; i++) step(session, INPUT_DOWN);
    }

    private void settle() {
        for (int i = 0; i < 200 && (player.getAir() || player.getGSpeed() != 0 || player.getRolling()); i++) {
            int speed = player.getGSpeed();
            step(session, player.getAir() || Math.abs(speed) < 0x80 ? 0 : speed > 0 ? INPUT_LEFT : INPUT_RIGHT);
        }
        assertFalse(player.getAir());
    }

    /** Use the controller both ways; stop close to the target. */
    private void walkTo(int x) {
        for (int i = 0; i < 400; i++) {
            int distance = x - player.getCentreX();
            int stop = (player.getGSpeed() / 256) * (player.getGSpeed() / 256) * 2;
            if (Math.abs(distance) < 6 && Math.abs(player.getGSpeed()) < 0x100) break;
            boolean moving = Integer.signum(player.getGSpeed()) == Integer.signum(distance);
            step(session, moving && Math.abs(distance) <= stop ? 0 : distance > 0 ? INPUT_RIGHT : INPUT_LEFT);
        }
        settle();
        assertEquals(x < bar, player.getCentreX() < bar, "stopped at %x near bar %x".formatted((int) player.getCentreX(), bar));
    }

    private void enter(GameId from, File rom, RunHandle.Encounter start, RunHandle.Runway runway,
                       GameId to, File next, RunHandle.Encounter arrival, String character, ShieldType shield)
            throws Exception {
        assumeTrue(PresentationOffscreenTestContext.requested() && rom != null && next != null);
        var settings = new GameplayCaptureSession.Settings(320, character, "", "off", null, null, null);
        var policy = GameplayRunPolicy.isolatedAct().withFastRestarts().withoutZoneIntros();
        int x = from == GameId.S3K ? 0x1100 : start.centreX();
        var spec = new RunSpec(from.code(), start.zone(), start.act(), character, policy, RunArea.entryAt(x, start.centreY()));
        session = new GameplayCaptureSession(settings);
        var handle = openSource(session, settings, rom, spec, to, next, new ArrayList<>());
        handle.setPlayerLoadout(7, shield);
        departedPartner = new Tails("partner", (short) 0, (short) 0);
        handle.startRunway(runway);
        var target = new RunHandle.Destination(to.code(), arrival, arrival.act());
        assertTrue(handle.prepareEncounter(target));
        for (int i = 0; i < 480 && !handle.encounterReady(); i++) {
            step(session, INPUT_RIGHT);
            session.renderFrame();
            if (i == 3) PreparedLevelWorkerTestSync.awaitSubmittedWork();
        }
        assertTrue(handle.advanceEncounter(target));
        step(session, INPUT_RIGHT);
        assertEquals(to, GameServices.module().getGameId());
        player = session.player();
        session.renderFrame();
        settle();
        for (int i = 0; i < 2; i++) {
            step(session, 0);
            session.renderFrame();
        }
        bar = GameServices.camera().getX() + handle.runwayJoin().x();
        assertTrue(player.getCentreX() < bar - 24, "room to act before the bar: %x, %x".formatted((int) player.getCentreX(), bar));
    }
}
