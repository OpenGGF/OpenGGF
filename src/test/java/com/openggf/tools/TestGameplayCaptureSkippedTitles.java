package com.openggf.tools;

import com.openggf.debug.playback.Bk2MovieLoader;
import com.openggf.game.GameServices;
import com.openggf.game.sonic3k.objects.DdzFlightControllerObjectInstance;
import com.openggf.game.sonic3k.objects.DdzMusicTempoObjectInstance;
import com.openggf.game.sonic3k.objects.S3kFreshTitleCardElementObjectInstance;
import com.openggf.game.sonic3k.objects.S3kFreshTitleCardOwnerObjectInstance;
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
