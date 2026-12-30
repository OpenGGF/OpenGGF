package com.openggf.tools;

import com.openggf.configuration.SonicConfiguration;
import com.openggf.debug.playback.Bk2FrameInput;
import com.openggf.game.CanonicalAnimation;
import com.openggf.game.GameServices;
import com.openggf.game.sonic2.scroll.Sonic2ZoneConstants;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.sprites.playable.SuperStateInternalAccess;
import com.openggf.game.sonic2.objects.CPZSpinTubeObjectInstance;
import com.openggf.level.objects.ObjectConstructionContext;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.sprites.playable.PlayableSpriteInternalAccess;
import org.junit.jupiter.api.Test;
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
    @CsvSource({"sonic,off,true", "sonic,off,false", "sonic,s3k,true", "tails,s3k,true"})
    void normalFormThroughBothJumpsAndRide(String leader, String donor, boolean startSuper) throws Exception {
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
            var form = player.getSuperStateController();
            if (startSuper) {
                SuperStateInternalAccess.toggleDebugForm(player);
                assertTrue(form.isSuper());
            }
            boolean triedEdge = false;
            boolean triedRide = false;
            boolean jumped = false;
            for (int i = 0; i < 3400 && GameServices.level().getCurrentZone() == Sonic2ZoneConstants.ZONE_WFZ; i++) {
                session.step(null);
                if (player.isControlLocked()) {
                    assertFalse(form.isSuper());
                    if (!jumped && !triedEdge && player.getCentreX() >= 0x2E30 && !player.getAir()) {
                        triedEdge = true;
                        SuperStateInternalAccess.toggleDebugForm(player);
                        assertFalse(form.isSuper());
                    }
                    if (jumped && !triedRide && !player.getAir()) {
                        triedRide = true;
                        SuperStateInternalAccess.toggleDebugForm(player);
                        assertFalse(form.isSuper());
                        assertFalse(form.activateFromMonitor());
                        assertFalse(PlayableSpriteInternalAccess.activateScriptedSuperForm(form));
                    }
                }
                jumped |= player.isJumping();
                assertFalse(player.getDead(), "Leader missed the Tornado");
            }
            assertTrue(triedEdge && jumped && triedRide);
            assertEquals(Sonic2ZoneConstants.ZONE_DEZ, GameServices.level().getCurrentZone());
        }
    }

    @Test
    void chemicalPlantSpinTubeKeepsSuper() throws Exception {
        var settings = new GameplayCaptureSession.Settings(320, "sonic", "", "off", null, null, null);
        try (var session = new GameplayCaptureSession(settings)) {
            session.boot(RomTestUtils.ensureSonic2RomAvailable().toPath(), Sonic2ZoneConstants.ZONE_CPZ, 0, settings);
            var player = session.player();
            player.getSuperStateController().debugActivate();
            for (int i = 0; i < 90; i++) session.step(null);
            assertTrue(player.isSuperSonic());
            assertFalse(player.isObjectControlled());
            var services = GameServices.level().getObjectManager().getObjectServices();
            var spawn = new ObjectSpawn(player.getCentreX(), player.getCentreY(), 0x1E, 0, 0, false, 0);
            var tube = ObjectConstructionContext.construct(services, () -> new CPZSpinTubeObjectInstance(spawn, "Tube"));
            tube.setServices(services);
            tube.update(1, player);
            assertTrue(player.isObjectControlled());
            assertTrue(player.isSuperSonic());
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
