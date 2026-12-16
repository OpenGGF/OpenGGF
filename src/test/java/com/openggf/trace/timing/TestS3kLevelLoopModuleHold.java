package com.openggf.trace.timing;

import com.openggf.data.Rom;
import com.openggf.game.HardwareBoundaryDispatch;
import com.openggf.game.sonic3k.resources.S3kRuntimeArtCoordinator;
import com.openggf.game.timing.HardwareServiceBoundary;
import com.openggf.game.timing.HardwareTimingService;
import com.openggf.trace.TraceData;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.opentest4j.AssertionFailedError;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TestS3kLevelLoopModuleHold {
    @TempDir Path temporaryDirectory;

    @Test
    void preModuleInterruptHoldsTheProductionStepUntilTheLagRow() throws IOException {
        assertNativeQueueOrder(writeTrace(0x18B3E, 2, 1));
        assertNativeQueueOrder(writeTrace(0x1AB04, 2, 1));
        assertNativeQueueOrder(writeTrace(0x1AB0C, 2, 1));
        assertNativeQueueOrder(writeTrace(0x5502C, 2, 1));
        assertNativeQueueOrder(writeTrace(0x4EA5E, 2, 1));
    }

    @Test
    void removingTheWitnessFailsTheNativeQueueOrder() throws IOException {
        Path unflagged = writeTrace(null, 2, 1);
        var error = assertThrows(AssertionFailedError.class, () -> assertNativeQueueOrder(unflagged));
        assertTrue(error.getMessage().contains("module step has not submitted"), error::getMessage);
    }

    @Test
    void rejectsAPostModuleInterruptEvenWhenTheClockIsHeld() throws IOException {
        // AIZ's return in Render_Sprites' sub_1B070 follows the module call.
        Path wrongCut = writeTrace(0x1B092, 2, 1);
        var error = assertThrows(IOException.class, () -> TraceData.load(wrongCut));
        assertTrue(error.getMessage().contains("invalid LevelLoop module-hold evidence"), error::getMessage);
        Path unverifiedBlockRead = writeTrace(0x4EA60, 2, 1);
        assertThrows(IOException.class, () -> TraceData.load(unverifiedBlockRead));
        Path unverifiedScan = writeTrace(0x1AB0E, 2, 1);
        assertThrows(IOException.class, () -> TraceData.load(unverifiedScan));
        Path unverifiedDust = writeTrace(0x18B40, 2, 1);
        assertThrows(IOException.class, () -> TraceData.load(unverifiedDust));
    }

    @Test
    void rejectsModuleHoldWithoutASingleHeldInterrupt() throws IOException {
        Path advanced = writeTrace(0x1AB04, 3, 1);
        Path noLag = writeTrace(0x1AB04, 2, 0);
        for (Path path : new Path[]{advanced, noLag}) {
            var error = assertThrows(IOException.class, () -> TraceData.load(path));
            assertTrue(error.getMessage().contains("invalid LevelLoop module-hold clocks"), error::getMessage);
        }
    }

    private void assertNativeQueueOrder(Path fixture) throws IOException {
        HardwareTimingService timing = new HardwareTimingService();
        var port = new HardwareTimingReplayPort(timing.beginRecordedAdmission());
        port.install(TraceData.load(fixture).hardwareTimingSchedule());
        var observer = new TraceHardwareTimingBoundaryObserver(port);
        var art = new S3kRuntimeArtCoordinator(timing);
        Path archive = fixture.resolve("test-archive.gen");
        Files.write(archive, new byte[]{0, 3, 0x17, 0, 'A', 'B', 'C', 0, 0, 0});
        try (Rom rom = new Rom()) {
            assertTrue(rom.open(archive.toString()));
            art.moduleQueue().queue(rom, 0, 0x500);
            observer.beginRawFrame(1);
            HardwareBoundaryDispatch.serviceOrdinaryLevelPostObjects(art, timing, observer);
            assertFalse(art.directQueue().decompressionsPending(),
                    "The native module step has not submitted a direct child at this sample");
            assertEquals(HardwareServiceBoundary.POST_OBJECTS, timing.capture().lastServicedBoundary(),
                    "The recorded readiness boundary keeps its original row");

            observer.beginRawFrame(2);
            HardwareBoundaryDispatch.serviceBoundary(HardwareServiceBoundary.VINT_SERVICE, art, timing, observer);
            HardwareBoundaryDispatch.serviceBoundary(HardwareServiceBoundary.POST_OBJECTS, art, timing, observer);
            assertTrue(art.directQueue().decompressionsPending(),
                    "The same pending parent submits its child in the held iteration's tail");
        }
    }

    private Path writeTrace(Integer returnPc, int finalLevelClock, int finalLag) throws IOException {
        Path fixture = Files.createTempDirectory(temporaryDirectory, "level-pass-");
        Files.writeString(fixture.resolve("metadata.json"), """
                {"game":"s3k","zone":"test","zone_id":0,"act":1,"bk2_frame_offset":0,
                 "trace_frame_count":3,"start_x":"0x0000","start_y":"0x0000",
                 "trace_schema":5,"trace_profile":"complete_run"}
                """);
        Files.writeString(fixture.resolve("physics.csv"),
                levelRow(0, 1, 38, 0) + "\n" + levelRow(1, 2, 39, 0)
                        + "\n" + levelRow(2, finalLevelClock, 40, finalLag) + "\n");
        Files.writeString(fixture.resolve("hardware_timing.jsonl"), returnPc == null ? "" : """
                {"event":"s3k_level_loop_module_hold","raw_frame":2,"vint_return_pc":%d}
                """.formatted(returnPc));
        return fixture;
    }

    private static String levelRow(int frame, int levelClock, int vblank, int lag) {
        return "%04X,0000,0000,0000,0000,%04X,%04X,%04X,".formatted(frame, levelClock, vblank, lag)
                + "01,0050,03B0,0000,0000,0000,00,0,0,0,0000,0000,02,00,00,00,41,"
                + "01,0060,03C0,0000,0000,0000,00,0,0,0,0000,0000,02,00,00,00,42";
    }
}
