package com.openggf.game.recording;

import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.databind.ObjectWriter;
import com.fasterxml.jackson.databind.SequenceWriter;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.openggf.control.InputActionMasks;
import com.openggf.serialization.EngineMappers;
import com.openggf.sprites.playable.AbstractPlayableSprite;

import java.io.BufferedOutputStream;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.io.StringWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.Objects;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

public final class UserRecordingWriter {
    public static final String LOG_KEY =
            "#P1 Up|P1 Down|P1 Left|P1 Right|P1 Start|P1 A|P1 B|P1 C|"
                    + "#P2 Up|P2 Down|P2 Left|P2 Right|P2 Start|P2 A|P2 B|P2 C|";

    private static final String SIX_BUTTON_LOG_KEY =
            "#P1 Up|P1 Down|P1 Left|P1 Right|P1 Start|P1 A|P1 B|P1 C|P1 X|P1 Y|P1 Z|"
                    + "#P2 Up|P2 Down|P2 Left|P2 Right|P2 Start|P2 A|P2 B|P2 C|P2 X|P2 Y|P2 Z|";

    private static final ObjectWriter SIDECAR_WRITER = EngineMappers.json().writerFor(DesyncLiteFrame.class)
            .without(JsonGenerator.Feature.AUTO_CLOSE_TARGET)
            .without(SerializationFeature.FLUSH_AFTER_WRITE_VALUE)
            .withRootValueSeparator("\n");

    private UserRecordingWriter() {
    }

    public static void write(Path bk2Path, UserRecordingManifest manifest, List<RecordedFrameInput> inputs,
            List<DesyncLiteFrame> sidecarFrames) throws IOException {
        Objects.requireNonNull(bk2Path, "bk2Path");
        Objects.requireNonNull(manifest, "manifest");
        Objects.requireNonNull(inputs, "inputs");
        Objects.requireNonNull(sidecarFrames, "sidecarFrames");
        validate(manifest, inputs, sidecarFrames);

        Path target = bk2Path.toAbsolutePath();
        Path parent = target.getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }

        Path tmp = temporaryPathFor(target);
        boolean moved = false;
        try {
            writeZip(tmp, manifest, inputs, sidecarFrames);
            moveIntoPlace(tmp, target);
            moved = true;
        } finally {
            if (!moved) {
                Files.deleteIfExists(tmp);
            }
        }
    }

    private static void validate(UserRecordingManifest manifest, List<RecordedFrameInput> inputs,
            List<DesyncLiteFrame> sidecarFrames) {
        if (manifest.frameCount() != inputs.size()) {
            throw new IllegalArgumentException(
                    "Manifest frameCount " + manifest.frameCount() + " does not match input count " + inputs.size());
        }
        for (int i = 0; i < inputs.size(); i++) {
            RecordedFrameInput input = inputs.get(i);
            if (input == null) {
                throw new NullPointerException("inputs[" + i + "]");
            }
            if (input.frame() != i) {
                throw new IllegalArgumentException(
                        "Input frame " + input.frame() + " at index " + i + " does not match timeline");
            }
            validateActionMask("p1ActionMask", i, input.p1ActionMask());
            validateActionMask("p2ActionMask", i, input.p2ActionMask());
        }
        if (sidecarFrames.size() != inputs.size()) {
            throw new IllegalArgumentException("Sidecar frame count " + sidecarFrames.size()
                    + " does not match input count " + inputs.size());
        }
        for (int i = 0; i < sidecarFrames.size(); i++) {
            DesyncLiteFrame sidecarFrame = sidecarFrames.get(i);
            if (sidecarFrame == null) {
                throw new NullPointerException("sidecarFrames[" + i + "]");
            }
            if (sidecarFrame.frame() != i) {
                throw new IllegalArgumentException(
                        "Sidecar frame " + sidecarFrame.frame() + " at index " + i + " does not match timeline");
            }
        }
    }

    private static void validateActionMask(String fieldName, int frame, int actionMask) {
        if ((actionMask & ~InputActionMasks.ACTION_ALL) != 0) {
            throw new IllegalArgumentException(fieldName + " at frame " + frame
                    + " has bits outside supported six-button action mask 0x"
                    + Integer.toHexString(InputActionMasks.ACTION_ALL));
        }
    }

    private static Path temporaryPathFor(Path target) throws IOException {
        Path fileName = target.getFileName();
        String prefix = fileName == null ? "recording-" : fileName.toString() + "-";
        if (prefix.length() < 3) {
            prefix = "bk2-" + prefix;
        }
        return Files.createTempFile(target.getParent(), prefix, ".tmp");
    }

    private static void writeZip(Path tmp, UserRecordingManifest manifest, List<RecordedFrameInput> inputs,
            List<DesyncLiteFrame> sidecarFrames) throws IOException {
        try (OutputStream out = new BufferedOutputStream(Files.newOutputStream(tmp));
                ZipOutputStream zip = new ZipOutputStream(out, StandardCharsets.UTF_8)) {
            writeEntry(zip, "Header.txt", header(manifest));
            writeInputLogEntry(zip, inputs);
            writeEntry(zip, "OpenGGF/manifest.json", UserRecordingJson.writeManifest(manifest));
            writeSidecarEntry(zip, sidecarFrames);
        }
    }

    private static String header(UserRecordingManifest manifest) {
        String gameId = manifest.launchContext() == null ? "" : manifest.launchContext().gameId();
        return "Author: OpenGGF\n"
                + "GameName: " + gameId + "\n"
                + "Frames: " + manifest.frameCount() + "\n";
    }

    /**
     * Formats frames as a BizHawk {@code Input Log.txt} body ({@code [Input]},
     * {@code LogKey:}, one {@code |P1|P2|} line per frame, {@code [/Input]}).
     * Shared with the input-log authoring tool so authored scripts and user
     * recordings produce byte-identical frame lines.
     */
    public static String inputLogText(List<RecordedFrameInput> inputs) {
        Objects.requireNonNull(inputs, "inputs");
        StringWriter text = new StringWriter();
        try {
            writeInputLog(text, inputs);
        } catch (IOException impossible) {
            throw new AssertionError("StringWriter failed", impossible);
        }
        return text.toString();
    }

    private static void writeInputLogEntry(ZipOutputStream zip, List<RecordedFrameInput> inputs) throws IOException {
        zip.putNextEntry(new ZipEntry("Input Log.txt"));
        Writer log = new BufferedWriter(new OutputStreamWriter(zip, StandardCharsets.UTF_8));
        writeInputLog(log, inputs);
        log.flush(); // Closing the writer would close the archive.
        zip.closeEntry();
    }

    private static void writeInputLog(Writer out, List<RecordedFrameInput> inputs) throws IOException {
        // Preserve the original log format unless a frame needs the extra columns.
        boolean six = inputs.stream().anyMatch(input ->
                ((input.p1ActionMask() | input.p2ActionMask()) & InputActionMasks.ACTION_XYZ) != 0);
        out.write("[Input]\nLogKey:" + (six ? SIX_BUTTON_LOG_KEY : LOG_KEY) + "\n");
        char[] row = (six ? "|...........|...........|\n" : "|........|........|\n").toCharArray();
        int p2 = six ? 13 : 10;
        for (RecordedFrameInput input : inputs) {
            controllerField(row, 1, input.p1InputMask(), input.p1ActionMask(), input.p1Start(), six);
            controllerField(row, p2, input.p2InputMask(), input.p2ActionMask(), input.p2Start(), six);
            out.write(row);
        }
        out.write("[/Input]\n");
    }

    private static void controllerField(char[] row, int offset, int inputMask, int actionMask,
                                        boolean start, boolean six) {
        row[offset] = (inputMask & AbstractPlayableSprite.INPUT_UP) != 0 ? 'U' : '.';
        row[offset + 1] = (inputMask & AbstractPlayableSprite.INPUT_DOWN) != 0 ? 'D' : '.';
        row[offset + 2] = (inputMask & AbstractPlayableSprite.INPUT_LEFT) != 0 ? 'L' : '.';
        row[offset + 3] = (inputMask & AbstractPlayableSprite.INPUT_RIGHT) != 0 ? 'R' : '.';
        row[offset + 4] = start ? 'S' : '.';
        boolean implicitA = !InputActionMasks.hasNativeAction(actionMask)
                && (inputMask & AbstractPlayableSprite.INPUT_JUMP) != 0;
        row[offset + 5] = (actionMask & InputActionMasks.ACTION_A) != 0 || implicitA ? 'A' : '.';
        row[offset + 6] = (actionMask & InputActionMasks.ACTION_B) != 0 ? 'B' : '.';
        row[offset + 7] = (actionMask & InputActionMasks.ACTION_C) != 0 ? 'C' : '.';
        if (six) {
            row[offset + 8] = (actionMask & InputActionMasks.ACTION_X) != 0 ? 'X' : '.';
            row[offset + 9] = (actionMask & InputActionMasks.ACTION_Y) != 0 ? 'Y' : '.';
            row[offset + 10] = (actionMask & InputActionMasks.ACTION_Z) != 0 ? 'Z' : '.';
        }
    }

    private static void writeSidecarEntry(ZipOutputStream zip, List<DesyncLiteFrame> frames) throws IOException {
        zip.putNextEntry(new ZipEntry("OpenGGF/desync-lite.jsonl"));
        try (SequenceWriter json = SIDECAR_WRITER.writeValues(zip)) {
            json.writeAll(frames);
        }
        // Jackson separates adjacent roots. JSONL also terminates the final row.
        if (!frames.isEmpty()) {
            zip.write('\n');
        }
        zip.closeEntry();
    }

    private static void writeEntry(ZipOutputStream zip, String name, String content) throws IOException {
        zip.putNextEntry(new ZipEntry(name));
        zip.write(content.getBytes(StandardCharsets.UTF_8));
        zip.closeEntry();
    }

    private static void moveIntoPlace(Path tmp, Path bk2Path) throws IOException {
        try {
            Files.move(tmp, bk2Path, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException ex) {
            Files.move(tmp, bk2Path, StandardCopyOption.REPLACE_EXISTING);
        }
    }
}
