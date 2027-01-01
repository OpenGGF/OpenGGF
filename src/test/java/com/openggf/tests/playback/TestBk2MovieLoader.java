package com.openggf.tests.playback;

import com.openggf.control.InputActionMasks;
import com.openggf.tests.TestTempFiles;
import com.openggf.debug.playback.Bk2Movie;
import com.openggf.debug.playback.Bk2MovieLoader;
import com.openggf.debug.playback.Bk2SystemAction;
import com.openggf.debug.playback.Bk2SystemActions;
import com.openggf.game.recording.UserRecordingWriter;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

public class TestBk2MovieLoader {

    private final Bk2MovieLoader loader = new Bk2MovieLoader();

    @Test
    public void magicDetectedZipDoesNotRequireTheBk2Extension() throws Exception {
        Path source = createBk2("""
                [Input]
                LogKey:|UDLRSABC|
                |...R....|
                [/Input]
                """);
        Path extensionless = source.resolveSibling(source.getFileName() + "-movie");
        Files.move(source, extensionless);
        extensionless.toFile().deleteOnExit();

        Bk2Movie movie = loader.loadMovieOrInputLog(extensionless);

        assertEquals(extensionless, movie.getSourcePath());
        assertEquals(1, movie.getFrameCount());
        assertEquals(AbstractPlayableSprite.INPUT_RIGHT, movie.getFrame(0).p1InputMask());
    }

    @Test
    public void parsesNamedP1Columns() throws Exception {
        Path bk2 = createBk2("""
                [Input]
                LogKey:|P1 Up|P1 Down|P1 Left|P1 Right|P1 B|P1 C|P1 A|P1 Start|
                |.|.|.|R|.|.|.|.|
                |U|.|.|.|B|.|.|S|
                |.|D|L|.|.|C|.|.|
                [/Input]
                """);

        Bk2Movie movie = loader.load(bk2);
        assertEquals(3, movie.getFrameCount());

        int frame0 = movie.getFrame(0).p1InputMask();
        assertTrue((frame0 & AbstractPlayableSprite.INPUT_RIGHT) != 0);

        int frame1 = movie.getFrame(1).p1InputMask();
        assertTrue((frame1 & AbstractPlayableSprite.INPUT_UP) != 0);
        assertTrue((frame1 & AbstractPlayableSprite.INPUT_JUMP) != 0);
        assertTrue(movie.getFrame(1).p1StartPressed());

        int frame2 = movie.getFrame(2).p1InputMask();
        assertTrue((frame2 & AbstractPlayableSprite.INPUT_DOWN) != 0);
        assertTrue((frame2 & AbstractPlayableSprite.INPUT_LEFT) != 0);
        assertTrue((frame2 & AbstractPlayableSprite.INPUT_JUMP) != 0);
    }

    @Test
    public void heldRowsKeepTheirOwnFrameNumbersAndBothPadsAndResetBoundaries() throws Exception {
        String held = "|..|..L.....|...R....|";
        String p2Start = "|..|..L.....|...R...S|";
        String reset = "|.r|..L.....|...R...S|";
        String[] rows = {held, held, held, p2Start, reset, reset, p2Start, held, held};
        Bk2Movie movie = loader.load(createBk2("""
                [Input]
                LogKey:#Power|Reset|#P1 Up|P1 Down|P1 Left|P1 Right|P1 A|P1 B|P1 C|P1 Start|#P2 Up|P2 Down|P2 Left|P2 Right|P2 A|P2 B|P2 C|P2 Start|
                %s
                [/Input]
                """.formatted(String.join("\n", rows))));

        assertEquals(rows.length, movie.getFrameCount());
        assertSame(movie.getFrame(0).rawLine(), movie.getFrame(1).rawLine());
        for (int i = 0; i < rows.length; i++) {
            var frame = movie.getFrame(i);
            assertEquals(i, frame.frameIndex());
            assertEquals(rows[i], frame.rawLine());
            assertEquals(AbstractPlayableSprite.INPUT_LEFT, frame.p1InputMask());
            assertEquals(AbstractPlayableSprite.INPUT_RIGHT, frame.p2InputMask());
            assertEquals(i >= 3 && i <= 6, frame.p2StartPressed());
            assertEquals(i == 4 || i == 5 ? Bk2SystemAction.RESET : Bk2SystemAction.NONE,
                    Bk2SystemActions.at(movie, i));
        }
    }

    @Test
    public void heldRowsShareOnlyTheFirstRawLineOfTheirRun() throws Exception {
        String held = "|...R....|";
        String resumed = new String(held);
        var lines = new ArrayList<>(List.of("[Input]", held, "; still held"));
        for (int i = 0; i < 64; i++) lines.add(new String(held));
        lines.addAll(List.of("|........|", resumed, held, "[/Input]", "LogKey:|UDLRSABC|"));

        Bk2Movie movie = loader.parseInputLogText(Path.of("input.txt"), lines);

        assertEquals(68, movie.getFrameCount());
        assertSame(held, movie.getFrame(64).rawLine());
        assertEquals(0, movie.getFrame(65).p1InputMask());
        assertSame(resumed, movie.getFrame(66).rawLine());
        assertSame(resumed, movie.getFrame(67).rawLine());
        assertEquals(AbstractPlayableSprite.INPUT_RIGHT, movie.getFrame(67).p1InputMask());
    }

    @Test
    public void parsesGroupedGenesisColumns() throws Exception {
        Path bk2 = createBk2("""
                [Input]
                LogKey:|UDLRSABCXYZM|
                |...R..A.X.Z.|
                [/Input]
                """);

        Bk2Movie movie = loader.load(bk2);
        assertEquals(1, movie.getFrameCount());
        int mask = movie.getFrame(0).p1InputMask();
        assertEquals(InputActionMasks.ACTION_X | InputActionMasks.ACTION_Z,
                movie.getFrame(0).p1ActionMask() & InputActionMasks.ACTION_XYZ);
        assertTrue((mask & AbstractPlayableSprite.INPUT_RIGHT) != 0);
        assertTrue((mask & AbstractPlayableSprite.INPUT_JUMP) != 0);
    }

    @Test
    public void parsesHashGroupedGenesisLanes() throws Exception {
        Path bk2 = createBk2("""
                [Input]
                LogKey:#Power|Reset|#P1 Up|P1 Down|P1 Left|P1 Right|P1 A|P1 B|P1 C|P1 Start|P1 X|P1 Y|P1 Z|P1 Mode|#P2 Up|P2 Down|P2 Left|P2 Right|P2 A|P2 B|P2 C|P2 Start|P2 X|P2 Y|P2 Z|P2 Mode|
                |..|...R....X.Z.|.........Y.M|
                |..|.D....C.....|............|
                |..|U......S....|............|
                [/Input]
                """);

        Bk2Movie movie = loader.load(bk2);
        assertEquals(3, movie.getFrameCount());

        int frame0 = movie.getFrame(0).p1InputMask();
        assertTrue((frame0 & AbstractPlayableSprite.INPUT_RIGHT) != 0);
        assertTrue((frame0 & AbstractPlayableSprite.INPUT_UP) == 0);
        assertEquals(InputActionMasks.ACTION_X | InputActionMasks.ACTION_Z, movie.getFrame(0).p1ActionMask());
        assertEquals(InputActionMasks.ACTION_Y, movie.getFrame(0).p2ActionMask());
        assertEquals(0, movie.getFrame(0).p2InputMask());
        assertEquals(0, frame0 & AbstractPlayableSprite.INPUT_JUMP);

        int frame1 = movie.getFrame(1).p1InputMask();
        assertTrue((frame1 & AbstractPlayableSprite.INPUT_DOWN) != 0);
        assertTrue((frame1 & AbstractPlayableSprite.INPUT_JUMP) != 0);

        int frame2 = movie.getFrame(2).p1InputMask();
        assertTrue((frame2 & AbstractPlayableSprite.INPUT_UP) != 0);
        assertTrue(movie.getFrame(2).p1StartPressed());
    }

    @Test
    public void parsesP2HashGroupedGenesisLanes() throws Exception {
        // BizHawk Genplus-gx LogKey for two-controller setups (the format used by
        // S3K AIZ/CNZ trace recordings): hash-grouped lanes, P1 first then P2.
        Path bk2 = createBk2("""
                [Input]
                LogKey:#Power|Reset|#P1 Up|P1 Down|P1 Left|P1 Right|P1 A|P1 B|P1 C|P1 Start|#P2 Up|P2 Down|P2 Left|P2 Right|P2 A|P2 B|P2 C|P2 Start|
                |..|........|........|
                |..|..L.....|...R....|
                |..|........|....A...|
                |..|........|.......S|
                [/Input]
                """);

        Bk2Movie movie = loader.load(bk2);
        assertEquals(4, movie.getFrameCount());

        // Frame 0: nothing pressed on either lane.
        assertEquals(0, movie.getFrame(0).p1InputMask());
        assertEquals(0, movie.getFrame(0).p2InputMask());
        assertEquals(0, movie.getFrame(0).p2ActionMask());

        // Frame 1: P1 Left + P2 Right (independent lanes resolved separately).
        assertTrue((movie.getFrame(1).p1InputMask() & AbstractPlayableSprite.INPUT_LEFT) != 0);
        assertTrue((movie.getFrame(1).p2InputMask() & AbstractPlayableSprite.INPUT_RIGHT) != 0);
        assertTrue((movie.getFrame(1).p1InputMask() & AbstractPlayableSprite.INPUT_RIGHT) == 0);
        assertTrue((movie.getFrame(1).p2InputMask() & AbstractPlayableSprite.INPUT_LEFT) == 0);

        // Frame 2: P2 A → action mask bit 0 set, INPUT_JUMP composed into p2InputMask.
        assertEquals(0x01, movie.getFrame(2).p2ActionMask());
        assertTrue((movie.getFrame(2).p2InputMask() & AbstractPlayableSprite.INPUT_JUMP) != 0);
        assertEquals(0, movie.getFrame(2).p1ActionMask());

        // Frame 3: P2 Start.
        assertTrue(movie.getFrame(3).p2StartPressed());
        assertTrue(!movie.getFrame(3).p1StartPressed());
    }

    @Test
    public void parsesExactWriterLogKey() throws Exception {
        Path bk2 = createBk2("""
                [Input]
                LogKey:%s
                |.....A..|...R.A..|
                [/Input]
                """.formatted(UserRecordingWriter.LOG_KEY));

        Bk2Movie movie = loader.load(bk2);

        assertEquals(1, movie.getFrameCount());
        assertEquals(0x01, movie.getFrame(0).p1ActionMask());
        assertTrue((movie.getFrame(0).p1InputMask() & AbstractPlayableSprite.INPUT_JUMP) != 0);
        assertEquals(0, movie.getFrame(0).p1ActionMask() & 0x06);
        assertTrue((movie.getFrame(0).p2InputMask() & AbstractPlayableSprite.INPUT_RIGHT) != 0);
        assertEquals(0x01, movie.getFrame(0).p2ActionMask());
        assertTrue((movie.getFrame(0).p2InputMask() & AbstractPlayableSprite.INPUT_JUMP) != 0);
        assertTrue((movie.getFrame(0).p1InputMask() & AbstractPlayableSprite.INPUT_RIGHT) == 0);
    }

    @Test
    public void lastKeyCanReplaceInvalidSystemColumnsAndBindBothPads() throws Exception {
        String input = """
                [Input]
                LogKey:#Power|Reset|#P1 Up|#P2 Up|
                ; comment
                |.....A..|...R....|
                [/Input]
                LogKey:%s
                """.formatted(UserRecordingWriter.LOG_KEY);
        Path bk2 = createBk2(input);

        Bk2Movie movie = loader.load(bk2);
        Bk2Movie text = loader.parseInputLogText(bk2, input.lines().toList());
        assertEquals(movie.getFrames(), text.getFrames());
        assertEquals(movie.getLogKey(), text.getLogKey());
        assertEquals(movie.getFirstFrameLineNumber(), text.getFirstFrameLineNumber());
        assertTrue(text.getHeaderMetadata().isEmpty());
        assertEquals(1, loader.countFrames(bk2, Bk2MovieLoader.ReadLimits.unrestricted()));
        assertEquals(4, movie.getFirstFrameLineNumber());
        assertEquals("unit-test", movie.getHeaderMetadata().get("Author"));
        assertEquals(1, movie.getFrame(0).p1ActionMask());
        assertEquals(AbstractPlayableSprite.INPUT_RIGHT, movie.getFrame(0).p2InputMask());
    }

    @Test
    public void countAndPlaybackCheckSystemFieldsEvenWhenTheKeyFollowsTheRows() throws Exception {
        String key = "LogKey:#Power|Reset|#P1 Up|#P2 Up|\n";
        String rows = "[Input]\n|..|U|.|\n|P|.|U|\n[/Input]\n";
        for (String log : new String[]{key + rows, rows + key, "LogKey:|P1 Up|\n" + rows + key}) {
            Path bk2 = createBk2(log);
            var full = assertThrows(IllegalArgumentException.class, () -> loader.load(bk2));
            var count = assertThrows(IllegalArgumentException.class,
                    () -> loader.countFrames(bk2, Bk2MovieLoader.ReadLimits.unrestricted()));
            assertEquals("Truncated BK2 system-action field at row 1", full.getMessage());
            assertEquals(full.getMessage(), count.getMessage());
        }
    }

    @Test
    public void limitsStillTakePrecedenceOverMalformedSystemFields() throws Exception {
        Path bk2 = createBk2("[Input]\nLogKey:#Power|Reset|#P1 Up|\n|P|U|\n|P|U|\n[/Input]");
        var limits = new Bk2MovieLoader.ReadLimits(256, 256, 128, 1);
        var full = assertThrows(IOException.class, () -> loader.load(bk2, limits));
        var count = assertThrows(IOException.class, () -> loader.countFrames(bk2, limits));
        assertEquals("BK2 input exceeds frame limit", full.getMessage());
        assertEquals(full.getMessage(), count.getMessage());
    }

    @Test
    public void failsWhenInputLogMissing() throws Exception {
        Path file = TestTempFiles.createTempFile("missing-input-log", ".bk2");
        file.toFile().deleteOnExit();
        try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(file))) {
            writeEntry(zip, "Header.txt", "Author: test\n");
        }

        try {
            loader.load(file);
            fail("Expected IOException for missing input log");
        } catch (IOException expected) {
            assertTrue(expected.getMessage().contains("Input Log.txt"));
        }
    }

    private static Path createBk2(String inputLogContents) throws IOException {
        Path file = TestTempFiles.createTempFile("playback-test", ".bk2");
        file.toFile().deleteOnExit();
        try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(file))) {
            writeEntry(zip, "Header.txt", "Author: unit-test\n");
            writeEntry(zip, "Input Log.txt", inputLogContents);
        }
        return file;
    }

    private static void writeEntry(ZipOutputStream zip, String name, String content) throws IOException {
        zip.putNextEntry(new ZipEntry(name));
        zip.write(content.getBytes(StandardCharsets.UTF_8));
        zip.closeEntry();
    }
}

