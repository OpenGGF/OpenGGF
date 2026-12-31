package com.openggf.tools;

import com.openggf.configuration.SonicConfiguration;
import com.openggf.debug.playback.Bk2FrameInput;
import com.openggf.game.CanonicalAnimation;
import com.openggf.game.GameServices;
import com.openggf.game.sonic2.scroll.Sonic2ZoneConstants;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.parallel.Isolated;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

@Isolated
@RequiresRom(SonicGame.SONIC_2)
class TestWfzScriptedJump {
    @ParameterizedTest
    @CsvSource({"sonic,off", "sonic,s3k", "tails,s3k"})
    void superLeaderLandsOnTheTornadoAndReachesDeathEgg(String leader, String donor) throws Exception {
        var art = donor.equals("off") ? null : RomTestUtils.ensureSonic3kRomAvailable();
        assumeTrue(donor.equals("off") || art != null);
        var settings = new GameplayCaptureSession.Settings(320, leader, "", donor,
                art == null ? null : art.toPath(), 0x2D20, 0x584);
        try (var session = new GameplayCaptureSession(settings)) {
            session.boot(RomTestUtils.ensureSonic2RomAvailable().toPath(), Sonic2ZoneConstants.ZONE_WFZ, 0, settings);
            GameServices.camera().setMaxY((short) 0x720);
            var player = session.player();
            player.addRings(120);
            for (int i = 0; i < 7; i++) GameServices.gameState().markEmeraldCollected(i);
            player.getSuperStateController().debugActivate();
            boolean jumped = false;
            for (int i = 0; i < 3400 && GameServices.level().getCurrentZone() == Sonic2ZoneConstants.ZONE_WFZ; i++) {
                session.step(null);
                if (player.isJumping() && player.isSuperSonic()) jumped = true;
                assertFalse(player.getDead(), "Super leader missed the Tornado");
            }
            assertTrue(jumped);
            assertEquals(Sonic2ZoneConstants.ZONE_DEZ, GameServices.level().getCurrentZone());
        }
    }

    /** The deck writes Sonic 2's standing frame. In another game's sheet that number is a running pose. */
    @ParameterizedTest
    @CsvSource({"sonic,off", "tails,off", "sonic,s3k", "tails,s3k", "knuckles,s3k"})
    void leaderStandsOnThePlaneInTheirOwnArt(String leader, String donor) throws Exception {
        var art = donor.equals("off") ? null : RomTestUtils.ensureSonic3kRomAvailable();
        assumeTrue(donor.equals("off") || art != null);
        var settings = new GameplayCaptureSession.Settings(320, leader, "", donor,
                art == null ? null : art.toPath(), 0x2D20, 0x584);
        try (var session = new GameplayCaptureSession(settings)) {
            session.boot(RomTestUtils.ensureSonic2RomAvailable().toPath(), Sonic2ZoneConstants.ZONE_WFZ, 0, settings);
            GameServices.camera().setMaxY((short) 0x720);
            var player = session.player();
            boolean jumped = false;
            for (int i = 0; i < 1000 && !(jumped && !player.getAir()); i++) {
                session.step(null);
                jumped |= player.isJumping();
            }
            assertTrue(jumped && !player.getAir(), "never landed on the plane");
            for (int i = 0; i < 60; i++) session.step(null);
            int wait = player.resolveAnimationId(CanonicalAnimation.WAIT);
            int standing = donor.equals("off") ? 1 : player.getAnimationSet().getScript(wait).frames().getFirst();
            assertEquals(standing, player.getMappingFrame());
        }
    }

    @ParameterizedTest
    @ValueSource(ints = {320, 400})
    void borrowedTailsRidesThePlaneAndGrabsTheShip(int width) throws Exception {
        var donor = RomTestUtils.ensureSonic3kRomAvailable();
        assumeTrue(donor != null, "S3K moves require the donor cartridge");
        // Drop onto the gantry after the boss. Both jumps, the ride and the exit are live.
        var settings = new GameplayCaptureSession.Settings(width, "tails", "", "s3k",
                donor.toPath(), 0x2D20, 0x584);
        try (var session = new GameplayCaptureSession(settings)) {
            GameServices.configuration().setSessionOverride(SonicConfiguration.HEROES_MODE, false);
            session.boot(RomTestUtils.ensureSonic2RomAvailable().toPath(), Sonic2ZoneConstants.ZONE_WFZ, 0, settings);
            GameServices.camera().setMaxY((short) 0x720); // Sonic2WFZBossInstance defeat boundary
            var tails = session.player();
            tails.addRings(82);
            assertNotNull(tails.getTailsFlightController());
            var press = new Bk2FrameInput(0, AbstractPlayableSprite.INPUT_JUMP | AbstractPlayableSprite.INPUT_LEFT,
                    1, false, "");
            int jumps = 0;
            for (int i = 0; i < 3400 && GameServices.level().getCurrentZone() == Sonic2ZoneConstants.ZONE_WFZ; i++) {
                boolean jumping = tails.isJumping();
                // Neutral at native width. Try to interrupt both jumps on widescreen.
                session.step(width == 400 && tails.isControlLocked() && i % 2 == 0 ? press : null);
                if (!jumping && tails.isJumping()) jumps++;
                assertFalse(tails.getTailsFlightController().isActive(), "Scripted jump started flight");
                assertFalse(tails.getDead());
            }
            assertEquals(2, jumps);
            assertEquals(Sonic2ZoneConstants.ZONE_DEZ, GameServices.level().getCurrentZone());
        }
    }
}
