package com.openggf;

import com.openggf.data.Rom;
import com.openggf.data.RomManager;
import com.openggf.game.GameId;
import com.openggf.game.GameServices;
import com.openggf.game.session.GameplayRunPolicy;
import com.openggf.game.session.SessionManager;
import com.openggf.level.LevelFrameRuntimeAccess;
import com.openggf.level.PreparedLevelWorkerTestSync;
import com.openggf.mods.run.RunArea;
import com.openggf.mods.run.RunEndReason;
import com.openggf.mods.run.RunHandle;
import com.openggf.mods.run.RunSpec;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import com.openggf.tools.GameplayCaptureSession;
import com.openggf.tools.PresentationOffscreenTestContext;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.Isolated;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import static com.openggf.TestHostedCartridgeHandoff.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** The live Sonic 2 run owns the cartridge until the host accepts a prepared world. */
@Isolated
@RequiresRom(SonicGame.SONIC_2)
class TestPreparedCartridgeLifetime {
    private static final RunHandle.Destination TARGET = new RunHandle.Destination("s3k", AIZ, 0);
    enum Outcome { MISSING, WRONG_GAME, LEAVE, SHUTDOWN }

    @ParameterizedTest
    @EnumSource(Outcome.class)
    void unpublishedCartridgeNeverTakesOwnership(Outcome outcome, @TempDir Path dir) throws Exception {
        var source = RomTestUtils.ensureSonic2RomAvailable();
        var next = switch (outcome) {
            case MISSING -> dir.resolve("missing.gen").toFile();
            case WRONG_GAME -> source;
            case LEAVE, SHUTDOWN -> RomTestUtils.ensureSonic3kRomAvailable();
        };
        assumeTrue(PresentationOffscreenTestContext.requested() && source != null && next != null);
        var settings = new GameplayCaptureSession.Settings(320, "sonic", "", "off", null, null, null);
        var policy = GameplayRunPolicy.isolatedAct().withFastRestarts().withoutZoneIntros();
        var spec = new RunSpec("s2", EHZ.zone(), EHZ.act(), "sonic", policy,
                RunArea.entryAt(EHZ.centreX(), EHZ.centreY()));
        var ended = new ArrayList<RunEndReason>();
        var readers = GameServices.rom();
        var borrowed = readers.loadedRom();
        // The fixture owns its cached primary. Drop earlier secondary readers so that
        // a previous successful handoff cannot mask an unavailable destination.
        readers.setRom(null);
        readers.close();
        try (var session = new GameplayCaptureSession(settings)) {
            var handle = openSource(session, settings, source, spec, GameId.S3K, next, new ArrayList<>(), ended::add);
            var original = SessionManager.getCurrentGameplayMode();
            var level = GameServices.level().getCurrentLevel();
            var primary = readers.getRom();
            handle.startRunway(EHZ_STRIP);
            if (outcome == Outcome.MISSING || outcome == Outcome.WRONG_GAME) {
                assertTrue(handle.prepareEncounter(TARGET));
                dispatch(session, handle, 0, false);
                PreparedLevelWorkerTestSync.awaitSubmittedWork();
                step(session, 0);
                step(session, 0);
                assertEquals(List.of(RunEndReason.ABORTED), ended);
            } else {
                var cartridge = retireDuringAssembly(session, handle, outcome, readers);
                assertNotSame(primary, cartridge);
                assertSame(cartridge, readers.getSecondaryRom("s3k"), "the engine still owns the reader");
                if (outcome == Outcome.SHUTDOWN) {
                    assertNull(SessionManager.getCurrentGameplayMode());
                    assertFalse(primary.isOpen());
                    readers.close();
                    assertFalse(cartridge.isOpen(), "engine shutdown closes the unpublished cartridge");
                    return;
                }
                assertEquals(List.of(RunEndReason.LEFT), ended);
            }
            assertFalse(handle.encounterReady());
            assertSame(original, SessionManager.getCurrentGameplayMode());
            assertSame(level, GameServices.level().getCurrentLevel());
            assertSame(primary, readers.loadedRom());
        } finally {
            readers.close();
            readers.setRom(borrowed);
        }
    }

    private static Rom retireDuringAssembly(GameplayCaptureSession session, RunHandle handle,
                                            Outcome outcome, RomManager readers) throws Exception {
        // Pause in the hosted input callback after the detached managers and team have been attached.
        var attached = new CompletableFuture<RomManager>();
        var resume = new CompletableFuture<Void>();
        assertTrue(LevelFrameRuntimeAccess.prepareGame(GameServices.level(), GameId.S3K, "sonic",
                AIZ.zone(), AIZ.act(), TARGET.apparentAct(), AIZ.centreX(), AIZ.centreY(), AIZ.musicId(),
                TARGET.leadIn(), world -> {
                    attached.complete(GameServices.rom());
                    resume.orTimeout(10, TimeUnit.SECONDS).join();
                }));
        RomManager view;
        Rom cartridge;
        try {
            dispatch(session, handle, 0, false);
            view = attached.get(10, TimeUnit.SECONDS);
            assertNotSame(readers, view);
            cartridge = view.getRom();
            if (outcome == Outcome.SHUTDOWN) {
                session.close();
            } else {
                handle.leave();
                step(session, 0);
            }
            assertFalse(resume.isDone(), "retirement cannot wait for the blocked worker");
        } finally {
            resume.complete(null);
            PreparedLevelWorkerTestSync.awaitSubmittedWork();
        }
        assertThrows(IOException.class, view::getRom, "retirement must release the detached view permanently");
        assertTrue(cartridge.isOpen(), "releasing a view must not close the shared reader");
        return cartridge;
    }
}
