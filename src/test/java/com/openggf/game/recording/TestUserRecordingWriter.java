package com.openggf.game.recording;

import com.openggf.control.InputActionMasks;
import com.openggf.debug.playback.Bk2Movie;
import com.openggf.debug.playback.Bk2MovieLoader;
import com.openggf.serialization.EngineMappers;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.version.BuildIdentity;
import com.sun.management.ThreadMXBean;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.lang.management.ManagementFactory;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.stream.IntStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TestUserRecordingWriter {
    @TempDir
    Path tempDir;

    @Test
    void writesBk2WithOpenGgfEntriesAndLoadsWithBk2MovieLoader() throws Exception {
        Path bk2Path = tempDir.resolve("s3k-aiz1-test.bk2");
        UserRecordingManifest manifest = sampleManifest(2);
        List<RecordedFrameInput> inputs = List.of(
                new RecordedFrameInput(
                        0,
                        AbstractPlayableSprite.INPUT_RIGHT | AbstractPlayableSprite.INPUT_JUMP,
                        InputActionMasks.ACTION_A,
                        false,
                        0,
                        0,
                        false),
                new RecordedFrameInput(
                        1,
                        0,
                        0,
                        true,
                        AbstractPlayableSprite.INPUT_LEFT | AbstractPlayableSprite.INPUT_JUMP,
                        InputActionMasks.ACTION_A,
                        true));

        List<DesyncLiteFrame> sidecar = List.of(sidecarFrame(0), new DesyncLiteFrame(
                1, 200, -40, Integer.MIN_VALUE, 18, -1, 7, 2, 13, 5, 1, 2, 3, 42, Integer.MAX_VALUE));
        UserRecordingWriter.write(bk2Path, manifest, inputs, sidecar);

        try (ZipFile zip = new ZipFile(bk2Path.toFile())) {
            assertEquals(List.of("Header.txt", "Input Log.txt", "OpenGGF/manifest.json", "OpenGGF/desync-lite.jsonl"),
                    zip.stream().map(ZipEntry::getName).toList());
            assertEntry(zip, "Header.txt", "Author: OpenGGF\nGameName: s3k\nFrames: 2\n");
            assertEntry(zip, "Input Log.txt", "[Input]\nLogKey:" + UserRecordingWriter.LOG_KEY
                    + "\n|...R.A..|........|\n|....S...|..L.SA..|\n[/Input]\n");
            assertEntry(zip, "OpenGGF/manifest.json", UserRecordingJson.writeManifest(manifest));
            var mapper = EngineMappers.json();
            assertEntry(zip, "OpenGGF/desync-lite.jsonl", mapper.writeValueAsString(sidecar.getFirst()) + "\n"
                    + mapper.writeValueAsString(sidecar.getLast()) + "\n");
        }

        Bk2Movie movie = new Bk2MovieLoader().load(bk2Path);

        assertEquals(2, movie.getFrameCount());
        assertEquals(UserRecordingWriter.LOG_KEY, movie.getLogKey());
        assertEquals("OpenGGF", movie.getHeaderMetadata().get("Author"));
        assertEquals("s3k", movie.getHeaderMetadata().get("GameName"));
        assertEquals("2", movie.getHeaderMetadata().get("Frames"));
        assertTrue((movie.getFrame(0).p1InputMask() & AbstractPlayableSprite.INPUT_RIGHT) != 0);
        assertEquals(InputActionMasks.ACTION_A, movie.getFrame(0).p1ActionMask());
        assertTrue(movie.getFrame(1).p1StartPressed());
        assertTrue((movie.getFrame(1).p2InputMask() & AbstractPlayableSprite.INPUT_LEFT) != 0);
        assertEquals(InputActionMasks.ACTION_A, movie.getFrame(1).p2ActionMask());
        assertTrue(movie.getFrame(1).p2StartPressed());
    }

    @Test
    void emptyRecordingHasAnEmptySidecarAndCompleteInputLog() throws IOException {
        Path path = tempDir.resolve("empty.bk2");
        UserRecordingWriter.write(path, sampleManifest(0), List.of(), List.of());

        try (ZipFile zip = new ZipFile(path.toFile())) {
            assertEntry(zip, "Input Log.txt", "[Input]\nLogKey:" + UserRecordingWriter.LOG_KEY + "\n[/Input]\n");
            assertEntry(zip, "OpenGGF/desync-lite.jsonl", "");
        }
    }

    @Test
    void replacesAnExistingRecordingWithoutAllocatingAWholeSidecar() throws IOException {
        Path path = tempDir.resolve("long.bk2");
        int count = 4_097;
        var manifest = sampleManifest(count);
        var inputs = IntStream.range(0, count).mapToObj(i -> i % 2 == 0
                ? new RecordedFrameInput(i, AbstractPlayableSprite.INPUT_JUMP, 0, true,
                        AbstractPlayableSprite.INPUT_JUMP, InputActionMasks.ACTION_B | InputActionMasks.ACTION_C, false)
                : new RecordedFrameInput(i, 0, 0, false, 0, 0, false)).toList();
        var sidecar = sidecarFrames(count);
        // Warm Jackson and the ZIP path before measuring just the replacement.
        UserRecordingWriter.write(path, sampleManifest(1), inputs.subList(0, 1), sidecar.subList(0, 1));
        var threads = ManagementFactory.getThreadMXBean();
        ThreadMXBean allocations = threads instanceof ThreadMXBean bean && bean.isThreadAllocatedMemoryEnabled()
                ? bean : null;
        long before = allocations == null ? 0 : allocations.getCurrentThreadAllocatedBytes();
        UserRecordingWriter.write(path, manifest, inputs, sidecar);
        long allocated = allocations == null ? 0 : allocations.getCurrentThreadAllocatedBytes() - before;

        try (ZipFile zip = new ZipFile(path.toFile())) {
            if (allocations != null) {
                long size = zip.getEntry("OpenGGF/desync-lite.jsonl").getSize();
                assertTrue(allocated < size, "Save allocated " + allocated + " bytes for a " + size + "-byte sidecar");
            }
            String pressed = "|....SA..|......BC|\n";
            String expected = "[Input]\nLogKey:" + UserRecordingWriter.LOG_KEY + "\n"
                    + (pressed + "|........|........|\n").repeat(count / 2) + pressed + "[/Input]\n";
            assertEquals(expected, UserRecordingWriter.inputLogText(inputs));
            assertEntry(zip, "Input Log.txt", expected);
            var mapper = EngineMappers.json();
            try (var in = zip.getInputStream(zip.getEntry("OpenGGF/desync-lite.jsonl"))) {
                for (DesyncLiteFrame frame : sidecar) {
                    byte[] line = (mapper.writeValueAsString(frame) + "\n").getBytes(StandardCharsets.UTF_8);
                    assertArrayEquals(line, in.readNBytes(line.length));
                }
                assertEquals(-1, in.read());
            }
        }
    }

    @Test
    void writesP1BAndRoundTripsWithBk2MovieLoader() throws Exception {
        Path bk2Path = tempDir.resolve("p1-b-action.bk2");
        List<RecordedFrameInput> inputs = List.of(new RecordedFrameInput(
                0,
                AbstractPlayableSprite.INPUT_JUMP,
                InputActionMasks.ACTION_B,
                false,
                0,
                0,
                false));

        UserRecordingWriter.write(bk2Path, sampleManifest(1), inputs, sidecarFrames(1));

        Bk2Movie movie = new Bk2MovieLoader().load(bk2Path);
        assertEquals(InputActionMasks.ACTION_B, movie.getFrame(0).p1ActionMask());
        assertEquals(0, movie.getFrame(0).p2ActionMask());
    }

    @Test
    void writesP2CAndRoundTripsWithBk2MovieLoader() throws Exception {
        Path bk2Path = tempDir.resolve("p2-c-action.bk2");
        List<RecordedFrameInput> inputs = List.of(new RecordedFrameInput(
                0,
                0,
                0,
                false,
                AbstractPlayableSprite.INPUT_JUMP,
                InputActionMasks.ACTION_C,
                false));

        UserRecordingWriter.write(bk2Path, sampleManifest(1), inputs, sidecarFrames(1));

        Bk2Movie movie = new Bk2MovieLoader().load(bk2Path);
        assertEquals(0, movie.getFrame(0).p1ActionMask());
        assertEquals(InputActionMasks.ACTION_C, movie.getFrame(0).p2ActionMask());
    }

    @Test
    void sixButtonRowsExtendBothLanesOnlyWhenNeededAndPreserveJumpFallback() throws Exception {
        var legacy = new RecordedFrameInput(0, 0, 0, false, 0, 0, false);
        assertFalse(UserRecordingWriter.inputLogText(List.of(legacy)).contains("P1 X"));
        var extra = new RecordedFrameInput(1, 0, InputActionMasks.ACTION_X | InputActionMasks.ACTION_Z, true,
                AbstractPlayableSprite.INPUT_JUMP, InputActionMasks.ACTION_Y, false);
        Path path = tempDir.resolve("six-buttons.bk2");
        UserRecordingWriter.write(path, sampleManifest(2), List.of(legacy, extra), sidecarFrames(2));
        var movie = new Bk2MovieLoader().load(path);
        assertTrue(movie.getLogKey().contains("P2 X|P2 Y|P2 Z"));
        var row = movie.getFrame(1);
        assertEquals(0, row.p1InputMask());
        assertTrue(row.p1StartPressed());
        assertEquals(InputActionMasks.ACTION_X | InputActionMasks.ACTION_Z, row.p1ActionMask());
        assertFalse(row.p2StartPressed());
        assertEquals(InputActionMasks.ACTION_A | InputActionMasks.ACTION_Y, row.p2ActionMask());
    }

    @Test
    void rejectsActionMasksWithBitsOutsideActionAllBeforeWriting() {
        Path bk2Path = tempDir.resolve("invalid-action-bit.bk2");
        List<RecordedFrameInput> inputs = List.of(new RecordedFrameInput(0, 0, 0x40, false, 0, 0, false));

        assertThrows(IllegalArgumentException.class,
                () -> UserRecordingWriter.write(bk2Path, sampleManifest(1), inputs, sidecarFrames(1)));
        assertFalse(Files.exists(bk2Path));
    }

    @Test
    void reportsIndexedNullsInValidationOrderBeforeCreatingDirectories() {
        Path path = tempDir.resolve("new/movie.bk2");
        var first = new RecordedFrameInput(0, 0, 0, false, 0, 0, false);
        var second = new RecordedFrameInput(1, 0, 0, false, 0, 0, false);
        assertEquals("inputs[1]", assertThrows(NullPointerException.class, () ->
                UserRecordingWriter.write(path, sampleManifest(2), Arrays.asList(first, null), List.of())).getMessage());
        assertEquals("sidecarFrames[1]", assertThrows(NullPointerException.class, () ->
                UserRecordingWriter.write(path, sampleManifest(2), List.of(first, second),
                        Arrays.asList(sidecarFrame(0), null))).getMessage());
        assertFalse(Files.exists(path.getParent()));
    }

    @Test
    void rejectsManifestFrameCountThatDoesNotMatchInputCountBeforeWriting() {
        Path bk2Path = tempDir.resolve("bad-frame-count.bk2");
        List<RecordedFrameInput> inputs = List.of(new RecordedFrameInput(0, 0, 0, false, 0, 0, false));

        assertThrows(IllegalArgumentException.class,
                () -> UserRecordingWriter.write(bk2Path, sampleManifest(2), inputs, sidecarFrames(1)));
        assertFalse(Files.exists(bk2Path));
    }

    @Test
    void rejectsRecordedFrameInputsThatDoNotMatchSequentialTimelineBeforeWriting() {
        Path bk2Path = tempDir.resolve("bad-input-timeline.bk2");
        List<RecordedFrameInput> inputs = List.of(
                new RecordedFrameInput(0, 0, 0, false, 0, 0, false),
                new RecordedFrameInput(2, 0, 0, false, 0, 0, false));

        assertThrows(IllegalArgumentException.class,
                () -> UserRecordingWriter.write(bk2Path, sampleManifest(2), inputs, sidecarFrames(2)));
        assertFalse(Files.exists(bk2Path));
    }

    @Test
    void rejectsEmptySidecarFramesForNonzeroInputsBeforeWriting() {
        Path bk2Path = tempDir.resolve("empty-sidecar-nonzero-input.bk2");
        List<RecordedFrameInput> inputs = List.of(new RecordedFrameInput(0, 0, 0, false, 0, 0, false));

        assertThrows(IllegalArgumentException.class,
                () -> UserRecordingWriter.write(bk2Path, sampleManifest(1), inputs, List.of()));
        assertFalse(Files.exists(bk2Path));
    }

    @Test
    void rejectsSidecarFrameCountThatDoesNotMatchInputCountBeforeWriting() {
        Path bk2Path = tempDir.resolve("bad-sidecar-count.bk2");
        List<RecordedFrameInput> inputs = List.of(
                new RecordedFrameInput(0, 0, 0, false, 0, 0, false),
                new RecordedFrameInput(1, 0, 0, false, 0, 0, false));
        List<DesyncLiteFrame> sidecarFrames = List.of(sidecarFrame(0));

        assertThrows(IllegalArgumentException.class,
                () -> UserRecordingWriter.write(bk2Path, sampleManifest(2), inputs, sidecarFrames));
        assertFalse(Files.exists(bk2Path));
    }

    @Test
    void rejectsSidecarFramesThatDoNotMatchInputTimelineBeforeWriting() {
        Path bk2Path = tempDir.resolve("bad-sidecar-timeline.bk2");
        List<RecordedFrameInput> inputs = List.of(
                new RecordedFrameInput(0, 0, 0, false, 0, 0, false),
                new RecordedFrameInput(1, 0, 0, false, 0, 0, false));
        List<DesyncLiteFrame> sidecarFrames = List.of(sidecarFrame(0), sidecarFrame(3));

        assertThrows(IllegalArgumentException.class,
                () -> UserRecordingWriter.write(bk2Path, sampleManifest(2), inputs, sidecarFrames));
        assertFalse(Files.exists(bk2Path));
    }

    @Test
    void preservesPreExistingDeterministicTmpSibling() throws Exception {
        Path bk2Path = tempDir.resolve("with-sentinel.bk2");
        Path deterministicTmp = tempDir.resolve("with-sentinel.bk2.tmp");
        Files.writeString(deterministicTmp, "sentinel", StandardCharsets.UTF_8);
        List<RecordedFrameInput> inputs = List.of(new RecordedFrameInput(0, 0, 0, false, 0, 0, false));

        UserRecordingWriter.write(bk2Path, sampleManifest(1), inputs, sidecarFrames(1));

        assertTrue(Files.exists(bk2Path));
        assertTrue(Files.exists(deterministicTmp));
        assertEquals("sentinel", Files.readString(deterministicTmp, StandardCharsets.UTF_8));
    }

    @Test
    void failedReplacementPreservesTargetAndRemovesTemporaryArchive() throws IOException {
        Path target = Files.createDirectory(tempDir.resolve("occupied.bk2"));
        Path sentinel = Files.writeString(target.resolve("keep"), "original");

        assertThrows(IOException.class, () -> UserRecordingWriter.write(target, sampleManifest(1),
                List.of(new RecordedFrameInput(0, 0, 0, false, 0, 0, false)), sidecarFrames(1)));

        assertEquals("original", Files.readString(sentinel));
        try (var files = Files.list(tempDir)) {
            assertEquals(List.of(target), files.toList());
        }
    }

    private static void assertEntry(ZipFile zip, String name, String expected) throws IOException {
        try (var in = zip.getInputStream(zip.getEntry(name))) {
            assertArrayEquals(expected.getBytes(StandardCharsets.UTF_8), in.readAllBytes(), name);
        }
    }

    private static List<DesyncLiteFrame> sidecarFrames(int count) {
        return IntStream.range(0, count)
                .mapToObj(TestUserRecordingWriter::sidecarFrame)
                .toList();
    }

    private static DesyncLiteFrame sidecarFrame(int frame) {
        return new DesyncLiteFrame(frame, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0);
    }

    private static UserRecordingManifest sampleManifest(int frameCount) {
        return new UserRecordingManifest(
                UserRecordingManifest.CURRENT_SCHEMA_VERSION,
                "s3k-aiz1-test",
                new BuildIdentity("0.6.prerelease", "abcdef123", false),
                new RecordingLaunchContext(
                        "s3k",
                        0,
                        1,
                        "sonic",
                        List.of("tails"),
                        true,
                        "current-act-fresh-start"),
                UserRecordingSidecarMetadata.everyFrame(),
                new RecordingDeterminismMetadata(0, null),
                "A",
                frameCount,
                UserRecordingStopReason.USER_STOPPED,
                Instant.parse("2026-06-29T14:30:22Z"));
    }
}
