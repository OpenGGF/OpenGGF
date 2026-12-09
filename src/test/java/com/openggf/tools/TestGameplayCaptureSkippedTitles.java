package com.openggf.tools;

import com.openggf.debug.playback.Bk2MovieLoader;
import com.openggf.game.GameServices;
import com.openggf.game.sonic3k.constants.Sonic3kZoneIds;
import com.openggf.game.sonic3k.objects.DdzFlightControllerObjectInstance;
import com.openggf.game.sonic3k.objects.DdzMusicTempoObjectInstance;
import com.openggf.game.sonic3k.objects.S3kFreshTitleCardElementObjectInstance;
import com.openggf.game.sonic3k.objects.S3kFreshTitleCardOwnerObjectInstance;
import com.openggf.game.sonic3k.objects.MhzPollenParticleInstance;
import com.openggf.game.sonic3k.objects.PachinkoEnergyTrapObjectInstance;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.route.PadRow;
import com.openggf.route.PhysicalButton;
import com.openggf.route.PlayerSlot;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.TestSessionOutputPaths;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import java.nio.file.Path;
import java.util.Map;
import java.util.stream.Collectors;
import static org.junit.jupiter.api.Assertions.*;

/** Cross-game regression for the shared capture tool's native skipped-title boundary. */
class TestGameplayCaptureSkippedTitles {
    @Test @RequiresRom(SonicGame.SONIC_1)
    void sonic1CaptureStillExecutesOrdinaryGameplayAfterOmittedTitle() throws Exception {
        movingCapture(RomTestUtils.ensureSonic1RomAvailable().toPath(),"s1");
    }
    @Test @RequiresRom(SonicGame.SONIC_2)
    void sonic2CaptureStillExecutesOrdinaryGameplayAfterOmittedTitle() throws Exception {
        movingCapture(RomTestUtils.ensureSonic2RomAvailable().toPath(),"s2");
    }
    @Test @RequiresRom(SonicGame.SONIC_3K)
    void positionedS3kCaptureAdmitsFirstRowAfterInitialObjectPass() throws Exception {
        var settings = new GameplayCaptureSession.Settings(320, "sonic", "", "off", null, 0x34B0, 0x300);
        try (var session = new GameplayCaptureSession(settings)) {
            session.boot(RomTestUtils.ensureSonic3kRomAvailable().toPath(), 11, 1, settings);
            assertEquals(0, GameServices.level().getFrameCounter());
            assertEquals(0, GameServices.level().getObjectManager().getVblaCounter());
            assertFalse(GameServices.level().hasPendingInitialProcessSpritesPass());
            session.step(new PadRow(0, 0).toEngine(0));
            assertEquals(1, GameServices.level().getFrameCounter());
            assertEquals(1, GameServices.level().getObjectManager().getVblaCounter());
            assertTrue(session.player().getAir());
        }
    }

    @ParameterizedTest
    @CsvSource({"11, 1, 13488, 768", "7, 0, 1536, 640"})
    @RequiresRom(SonicGame.SONIC_3K)
    void positionedCaptureInstallsTitleGraphBeforeInput(int zone, int act, int x, int y) throws Exception {
        var settings = new GameplayCaptureSession.Settings(320, "sonic", "", "off", null, x, y);
        try (var session = new GameplayCaptureSession(settings)) {
            session.boot(RomTestUtils.ensureSonic3kRomAvailable().toPath(), zone, act, settings);
            var objects = GameServices.level().getObjectManager();
            var owners = objects.activeObjectsOfType(S3kFreshTitleCardOwnerObjectInstance.class);
            assertEquals(1, owners.size());
            assertEquals(8, owners.getFirst().getSlotIndex());
            assertEquals(java.util.List.of(9, 10, 11, 12),
                    objects.activeObjectsOfType(S3kFreshTitleCardElementObjectInstance.class).stream()
                            .map(S3kFreshTitleCardElementObjectInstance::getSlotIndex).sorted().toList());
            assertEquals(0, GameServices.level().getFrameCounter());

            var jump = PadRow.of(PlayerSlot.P1, PhysicalButton.A);
            session.step(jump.toEngine(0));
            assertTrue(session.player().isJumpPressed(), "the first poll still publishes held input");
            assertFalse(session.player().isJumpJustPressed(), "loc_64DC masks the first A press edge");
            session.step(PadRow.NEUTRAL.toEngine(1));
            session.step(jump.toEngine(2));
            assertTrue(session.player().isJumpJustPressed(), "release permits a later press edge");
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    @RequiresRom(SonicGame.SONIC_3K)
    void positionedDoomsdayKeepsOnlyTheDestinationFlightController(boolean starPost) throws Exception {
        var settings = new GameplayCaptureSession.Settings(320, "sonic", "", "off", null,
                0x200, 0x100, "3333333", false, false, null, null, starPost, 50, false);
        try (var session = new GameplayCaptureSession(settings)) {
            session.boot(RomTestUtils.ensureSonic3kRomAvailable().toPath(), 12, 0, settings);
            var objects = GameServices.level().getObjectManager();
            // DDZ_ScreenInit (sonic3k.asm:118859-118862) writes one loc_81492.
            assertEquals(1, objects.activeObjectsOfType(DdzFlightControllerObjectInstance.class).size());
            assertEquals(1, objects.activeObjectsOfType(DdzMusicTempoObjectInstance.class).size());
            assertEquals(1, objects.activeObjectsOfType(S3kFreshTitleCardOwnerObjectInstance.class).size());
        }
    }

    @ParameterizedTest
    @CsvSource({
            "1, 0, 2560, 1792, 5, HCZWaterSkimSlotObjectInstance",
            "1, 1, 1536, 1792, 5, HCZWaterSkimSlotObjectInstance",
            "7, 1, 1536, 1024, 4, MhzPollenSpawnerInstance"
    })
    @RequiresRom(SonicGame.SONIC_3K)
    void positionedCaptureKeepsOrdinaryFixedSlotRoster(int zone, int act, int x, int y,
                                                        int slot, String type) throws Exception {
        var settings = new GameplayCaptureSession.Settings(320, "sonic", "", "off", null, x, y);
        try (var session = new GameplayCaptureSession(settings)) {
            session.boot(RomTestUtils.ensureSonic3kRomAvailable().toPath(), zone, act, settings);
            // The fixed-slot subset of ordinary reset at these coordinates.
            // loc_638E..63A4 writes it before the first Load_Sprites call.
            Map<Integer, String> ordinaryFixedRoster = Map.of(slot, type);
            assertEquals(ordinaryFixedRoster, rosterAt(slot), "fixed roster before the first input");
            for (int row = 0; row < 60; row++) {
                session.step(PadRow.NEUTRAL.toEngine(row));
            }
            assertEquals(ordinaryFixedRoster, rosterAt(slot), "fixed roster after 60 inputs");
            if (zone == Sonic3kZoneIds.ZONE_MHZ) {
                var objects = GameServices.level().getObjectManager();
                assertEquals(6, objects.activeObjectsOfType(MhzPollenParticleInstance.class).size(),
                        "the pollen spawner runs in its native early slot");
            }
        }
    }

    @Test @RequiresRom(SonicGame.SONIC_3K)
    void positionedGlowingSphereKeepsItsFixedTrap() throws Exception {
        var settings = new GameplayCaptureSession.Settings(320, "sonic", "", "off", null, 0x78, 0x0F30);
        try (var session = new GameplayCaptureSession(settings)) {
            session.boot(RomTestUtils.ensureSonic3kRomAvailable().toPath(),
                    Sonic3kZoneIds.ZONE_GLOWING_SPHERE, 0, settings);
            // loc_6A8A (sonic3k.asm:8374-8379) claims absolute slot 5.
            var objects = GameServices.level().getObjectManager();
            var traps = objects.activeObjectsOfType(PachinkoEnergyTrapObjectInstance.class);
            assertEquals(1, traps.size());
            assertEquals(5, traps.getFirst().getSlotIndex());
        }
    }

    private static Map<Integer, String> rosterAt(int slot) {
        return GameServices.level().getObjectManager().getActiveObjects().stream()
                .filter(AbstractObjectInstance.class::isInstance)
                .map(AbstractObjectInstance.class::cast)
                .filter(object -> object.getSlotIndex() == slot)
                .collect(Collectors.toMap(AbstractObjectInstance::getSlotIndex,
                        object -> object.getClass().getSimpleName()));
    }

    private void movingCapture(Path rom,String game) throws Exception {
        var input=TestSessionOutputPaths.diagnostics("capture-skipped-title-"+game).resolve("input.txt");
        InputLogAuthorTool.author("80 R",input,game);
        var movie=new Bk2MovieLoader().loadMovieOrInputLog(input);
        var settings=new GameplayCaptureSession.Settings(320,"sonic","","off",null,null,null);
        try(var session=new GameplayCaptureSession(settings)){
            session.boot(rom,0,0,settings);int start=session.player().getCentreX();
            for(int i=0;i<movie.getFrameCount();i++)session.step(movie.getFrame(i));
            assertTrue(session.player().getCentreX()>start+32,"ordinary right input must move the native player");
            assertFalse(session.player().getDead());assertEquals(320,session.render().width());
        }
    }
}
