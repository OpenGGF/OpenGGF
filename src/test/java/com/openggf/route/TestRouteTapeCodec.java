package com.openggf.route;

import com.openggf.control.InputActionMasks;
import com.openggf.control.LogicalInputSnapshot;
import com.openggf.debug.playback.Bk2FrameInput;
import com.openggf.debug.playback.Bk2MovieLoader;
import com.openggf.debug.playback.RecordedInputSnapshots;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.lang.management.ManagementFactory;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.*;

/** Route rows survive every conversion losslessly: engine input, script text and BizHawk movies. */
class TestRouteTapeCodec {
    /** Every 8-bit combination on each lane, the other lane complemented, plus neutral and release rows. */
    private static InputTape everyCombination() {
        var rows = new ArrayList<PadRow>();
        for (int mask = 0; mask < 256; mask++) {
            rows.add(new PadRow(mask, 255 - mask));
            rows.add(PadRow.NEUTRAL);
        }
        rows.add(PadRow.of(PlayerSlot.P1, PhysicalButton.LEFT, PhysicalButton.RIGHT, PhysicalButton.START));
        rows.add(PadRow.of(PlayerSlot.P2, PhysicalButton.UP, PhysicalButton.DOWN, PhysicalButton.C));
        return InputTape.of(rows);
    }

    @Test
    void everyPhysicalCombinationSurvivesTheEngineConversion() {
        InputTape tape = everyCombination();
        for (int i = 0; i < tape.size(); i++) {
            PadRow row = tape.row(i);
            assertEquals(row, PadRow.fromEngine(row.toEngine(i)), "row " + i);
        }
    }

    @Test
    void engineFormMatchesWhatTheMovieLoaderProducesForTheSameRow(@TempDir Path dir) throws Exception {
        InputTape tape = everyCombination();
        var route = RouteArtifact.of(launch(), tape, new Provenance("test", "", "", List.of()));
        Path movie = RouteFiles.exportBk2(route, dir.resolve("all.bk2"));
        var frames = new Bk2MovieLoader().load(movie).getFrames();
        for (int i = 0; i < tape.size(); i++) {
            Bk2FrameInput direct = tape.row(i).toEngine(i);
            Bk2FrameInput loaded = frames.get(i);
            // Gameplay reads the input/action masks and Start; the raw line is diagnostics only.
            assertEquals(loaded.p1InputMask(), direct.p1InputMask(), "P1 input row " + i);
            assertEquals(loaded.p1ActionMask(), direct.p1ActionMask(), "P1 action row " + i);
            assertEquals(loaded.p1StartPressed(), direct.p1StartPressed(), "P1 start row " + i);
            assertEquals(loaded.p2InputMask(), direct.p2InputMask(), "P2 input row " + i);
            assertEquals(loaded.p2ActionMask(), direct.p2ActionMask(), "P2 action row " + i);
            assertEquals(loaded.p2StartPressed(), direct.p2StartPressed(), "P2 start row " + i);
        }
    }

    @Test
    void scriptTextRoundTripsEveryRowWithExplicitLetters() {
        InputTape tape = everyCombination();
        String script = RouteFiles.scriptText(tape);
        assertEquals(tape, RouteFiles.tapeFromScript(script));
        assertFalse(script.toLowerCase().contains("jump"), "the writer names physical buttons, never the jump alias");
        assertTrue(script.contains("\n1 U+D+L+R+A+B+C+S\n"), "P2 neutral is omitted: " + script.substring(0, 200));
        assertTrue(script.startsWith("1 - / U+D+L+R+A+B+C+S\n"), script.substring(0, 200));
    }

    @Test
    void nestedScriptRepeatsPreserveBothPadsAndTheirHash() {
        String script = "1 S / C ; RePeAt ３ # 両方\r\n"
                + "repeat 2 { ٢ up+DOWN B / left+right+jump+C+start ; 0 A ; 1 / B }\r\n"
                + "1 none ; end ; 1 A / -";
        var mixed = new PadRow(0x43, 0xBC); // U+D+B / L+R+A+C+Start
        var expected = new InputTape.Builder().add(new PadRow(0x10, 0x80));
        for (int block = 0; block < 3; block++) {
            for (int pair = 0; pair < 2; pair++) {
                expected.add(mixed).add(mixed).add(new PadRow(0, 0x40));
            }
            expected.add(PadRow.NEUTRAL);
        }
        InputTape tape = expected.add(new PadRow(0x20, 0)).build();
        InputTape actual = RouteFiles.tapeFromScript(script);
        assertEquals(tape, actual);
        assertEquals(tape.hash(), actual.hash());
        assertEquals(InputScriptCompiler.compile(RouteFiles.scriptText(tape)), InputScriptCompiler.compile(script));
    }

    @Test
    void scriptLimitAppliesToTheExpandedTapeAndIgnoresDiscardedBlocks() {
        String exact = "repeat " + InputTape.MAX_ROWS / 2 + " { 1 R / B ; 1 L / C }";
        InputTape tape = RouteFiles.tapeFromScript(exact);
        assertEquals(InputTape.MAX_ROWS, tape.size());
        assertEquals(new PadRow(0x04, 0x80), tape.row(tape.size() - 1));
        for (String script : List.of(exact + "; 1 -", "2147483647 A",
                "repeat 2147483647\nrepeat 2147483647 { 2 B }\nend")) {
            assertEquals("tape exceeds " + InputTape.MAX_ROWS + " rows",
                    assertThrows(IllegalArgumentException.class, () -> RouteFiles.tapeFromScript(script)).getMessage());
        }
        assertEquals(RouteFiles.tapeFromScript("1 C ; 1 B"), RouteFiles.tapeFromScript(
                "1 C ; repeat 0 ; 2147483647 A ; end ; repeat 2147483647 { 0 R } ; 1 B"));
    }

    @Test
    void zeroRepeatsValidateWithoutAllocatingTheirRows() {
        String script = "repeat 0 { 2000000 A }; 1 S / C; repeat 0; repeat 999999 { 1 B; 1 C }; end; 1 R";
        InputTape expected = RouteFiles.tapeFromScript("1 S / C; 1 R");
        assertEquals(expected, RouteFiles.tapeFromScript(script));
        if (ManagementFactory.getThreadMXBean() instanceof com.sun.management.ThreadMXBean threads
                && threads.isThreadAllocatedMemorySupported() && threads.isThreadAllocatedMemoryEnabled()) {
            long before = threads.getCurrentThreadAllocatedBytes();
            InputTape tape = RouteFiles.tapeFromScript(script);
            long allocated = threads.getCurrentThreadAllocatedBytes() - before;
            assertEquals(expected, tape);
            assertTrue(allocated < InputTape.MAX_ROWS * Short.BYTES / 2,
                    "discarded repeats allocated a tape-sized buffer (" + allocated + " bytes)");
        }
        String invalid = "repeat 0\nrepeat 2 { 1 R; 1 / xyz }\nend";
        assertEquals("Line 2: unknown button token 'xyz'",
                assertThrows(IllegalArgumentException.class, () -> RouteFiles.tapeFromScript(invalid)).getMessage());
    }

    @Test
    void scriptSyntaxErrorsTakePrecedenceEvenInDiscardedOrOversizedBlocks() {
        for (String script : List.of("repeat 0 { 1 R ; 1 ✗ }", "2147483647 L\r\n1 U / wrong",
                "1 R\nend", "repeat 2\n1 S", "1 R\n-1 S", "1 R\r1 L")) {
            var error = assertThrows(IllegalArgumentException.class, () -> InputScriptCompiler.compile(script));
            assertEquals(error.getMessage(),
                    assertThrows(IllegalArgumentException.class, () -> RouteFiles.tapeFromScript(script)).getMessage());
        }
    }

    @Test
    void exportedMovieUsesTheBizHawkKeyHeaderAndSyncSettings(@TempDir Path dir) throws Exception {
        var tape = InputTape.of(List.of(PadRow.of(PlayerSlot.P1, PhysicalButton.A, PhysicalButton.START),
                PadRow.NEUTRAL, PadRow.of(PlayerSlot.P2, PhysicalButton.B)));
        var route = RouteArtifact.of(launch(), tape, new Provenance("test", "", "", List.of()));
        Path movie = RouteFiles.exportBk2(route, dir.resolve("route.bk2"));
        try (var zip = new ZipFile(movie.toFile())) {
            String log = new String(zip.getInputStream(zip.getEntry("Input Log.txt")).readAllBytes());
            assertTrue(log.contains("LogKey:#Power|Reset|#P1 Up|P1 Down|P1 Left|P1 Right|P1 A|P1 B|P1 C|P1 Start|"), log);
            assertTrue(log.contains("|..|....A..S|........|"), log);
            assertTrue(log.contains("|..|........|.....B..|"), log);
            assertNotNull(zip.getEntry("SyncSettings.json"));
            String header = new String(zip.getInputStream(zip.getEntry("Header.txt")).readAllBytes());
            assertTrue(header.contains("Core Genplus-gx\n") && header.contains("Platform GEN\n"), header);
        }
        var metadata = new Bk2MovieLoader().load(movie).getHeaderMetadata();
        assertEquals(RomIdentity.standard("s3k").sha1(), metadata.get("SHA1"), "BizHawk's space-delimited header parses");
        assertEquals("Genplus-gx", metadata.get("Core"));
        assertEquals("BizHawk v2.0.0", metadata.get("MovieVersion"));
        byte[] first = Files.readAllBytes(movie);
        RouteFiles.exportBk2(route, dir.resolve("again.bk2"));
        assertArrayEquals(first, Files.readAllBytes(dir.resolve("again.bk2")), "byte-deterministic export");
    }

    @Test
    void exportMatchesASingleWriteEvenWhenRowsAndTheFooterSpanBlocks(@TempDir Path dir) throws Exception {
        var rom = new RomIdentity("練習 – Málaga", 0, "12".repeat(20));
        var tape = new InputTape.Builder();
        // With 8,542 rows, the first byte of [/Input] ends the third 64 KiB block.
        for (int i = 0; i < 2847; i++) {
            tape.add(new PadRow(0xFF, 0)).add(new PadRow(0, 0xFF)).add(PadRow.NEUTRAL);
        }
        tape.add(new PadRow(PhysicalButton.START.bit(), PhysicalButton.A.bit()));
        String log = "[Input]\nLogKey:" + RouteBk2.LOG_KEY + "\n"
                + "|..|UDLRABCS|........|\n|..|........|UDLRABCS|\n|..|........|........|\n".repeat(2847)
                + "|..|.......S|....A...|\n[/Input]\n";
        Path movie = dir.resolve("blocks.bk2");
        RouteBk2.write(movie, rom, tape.build());
        // Recompress on this JDK and in this time zone. Equal decoded rows alone can hide ZIP drift.
        var expected = new ByteArrayOutputStream();
        try (var zip = new ZipFile(movie.toFile()); var reference = new ZipOutputStream(expected)) {
            for (String name : List.of("Header.txt", "Comments.txt", "Subtitles.txt", "SyncSettings.json", "Input Log.txt")) {
                var entry = new ZipEntry(name);
                entry.setTime(315532800000L);
                reference.putNextEntry(entry);
                reference.write(name.equals("Input Log.txt") ? log.getBytes(StandardCharsets.US_ASCII)
                        : zip.getInputStream(zip.getEntry(name)).readAllBytes());
                reference.closeEntry();
            }
        }
        assertArrayEquals(expected.toByteArray(), Files.readAllBytes(movie));
        assertEquals(rom.game(), new Bk2MovieLoader().load(movie).getHeaderMetadata().get("GameName"));
    }

    @Test
    void exportStillRequiresTheLoaderToAcceptTheWrittenMovie(@TempDir Path dir) {
        Path movie = dir.resolve("empty.bk2");
        IOException error = assertThrows(IOException.class,
                () -> RouteBk2.write(movie, launch().rom(), InputTape.empty()));
        assertEquals("BK2 Input Log contains no frame lines", error.getMessage());
    }

    @Test
    void pressEdgesComeFromThePreviousHeldRow() {
        PadRow a = PadRow.of(PlayerSlot.P1, PhysicalButton.A);
        LogicalInputSnapshot first = RecordedInputSnapshots.fromBk2(a.toEngine(1), PadRow.NEUTRAL.toEngine(0));
        LogicalInputSnapshot held = RecordedInputSnapshots.fromBk2(a.toEngine(2), a.toEngine(1));
        assertEquals(InputActionMasks.ACTION_A, first.player1().actionPressedMask());
        assertEquals(0, held.player1().actionPressedMask(), "a held A is not a fresh press");
        assertEquals(AbstractPlayableSprite.INPUT_JUMP, first.player1().pressedMask() & AbstractPlayableSprite.INPUT_JUMP);
    }

    @Test
    void tapesAreBoundsCheckedAndRejectNonControllerSignals(@TempDir Path dir) throws Exception {
        var tape = InputTape.of(List.of(PadRow.NEUTRAL, PadRow.NEUTRAL));
        assertThrows(IndexOutOfBoundsException.class, () -> tape.row(2));
        assertThrows(IndexOutOfBoundsException.class, () -> tape.row(-1));
        assertThrows(IllegalArgumentException.class, () -> new PadRow(0x100, 0));
        var debug = new Bk2FrameInput(0, 0, 0, false, 0, 0, false, true, false, false, false, false, "");
        assertThrows(IllegalArgumentException.class, () -> PadRow.fromEngine(debug));
        assertThrows(IllegalArgumentException.class, () -> PadRow.fromEngine(
                new Bk2FrameInput(0, 0, 0, false, 0, InputActionMasks.ACTION_XYZ, false, "")));
        // A jump bit with no action button is A, as the input-log writer emits it.
        assertEquals(PadRow.of(PlayerSlot.P1, PhysicalButton.A),
                PadRow.fromEngine(new Bk2FrameInput(0, AbstractPlayableSprite.INPUT_JUMP, 0, false, "")));
        Path movie = RouteFiles.exportBk2(RouteArtifact.of(launch(), tape, new Provenance("t", "", "", List.of())),
                dir.resolve("two.bk2"));
        assertEquals(2, RouteFiles.tapeFromMovie(movie, 2).size());
        assertThrows(IOException.class, () -> RouteFiles.tapeFromMovie(movie, 3), "no clamping past the end");
    }

    static LaunchContract launch() {
        return LaunchContract.coldLevel(RomIdentity.standard("s3k"), new LevelId("s3k", 10, 0),
                new Roster("sonic", "tails"), 320, 0);
    }
}
