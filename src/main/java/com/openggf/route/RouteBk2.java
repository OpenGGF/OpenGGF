package com.openggf.route;

import com.openggf.debug.playback.Bk2Movie;
import com.openggf.debug.playback.Bk2MovieLoader;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * Derives BizHawk movies from tapes. The key is BizHawk's Genesis three-button key
 * ({@code #Power|Reset|#P1 Up|...|P1 A|P1 B|P1 C|P1 Start|#P2 ...}), the header uses BizHawk's
 * {@code Key value} lines, and entry timestamps are fixed so output is byte-deterministic.
 */
final class RouteBk2 {
    static final String LOG_KEY = "#Power|Reset|#P1 Up|P1 Down|P1 Left|P1 Right|P1 A|P1 B|P1 C|P1 Start|"
            + "#P2 Up|P2 Down|P2 Left|P2 Right|P2 A|P2 B|P2 C|P2 Start|";
    /** gpgx three-button pads on both ports, as the committed BizHawk 2.11 trace movies use. */
    static final String SYNC_SETTINGS = "{\"o\":{\"$type\":\"BizHawk.Emulation.Cores.Consoles.Sega.gpgx.GPGX+GPGXSyncSettings, "
            + "BizHawk.Emulation.Cores\",\"UseSixButton\":false,\"ControlTypeLeft\":1,\"ControlTypeRight\":1,\"Region\":0,"
            + "\"ForceVDP\":0,\"LoadBIOS\":false,\"Overscan\":3,\"GGExtra\":false,\"SMSFMSoundChip\":1,\"GenesisFMSoundChip\":0,"
            + "\"Filter\":0,\"LowPassRange\":26214,\"LowFreq\":880,\"HighFreq\":5000,\"LowGain\":1.0,\"MidGain\":1.0,"
            + "\"HighGain\":1.0,\"BackdropColor\":4294902015,\"SpritesAlwaysOnTop\":false}}";
    private static final long FIXED_TIME = 315532800000L; // 1980-01-01, the zip epoch
    private static final byte[] LOG_START = ("[Input]\nLogKey:" + LOG_KEY + "\n").getBytes(StandardCharsets.US_ASCII);
    private static final byte[] LOG_END = "[/Input]\n".getBytes(StandardCharsets.US_ASCII);
    private static final String EMPTY_ROW = "|..|........|........|\n";
    // zlib-ng can produce different DEFLATE bytes at arbitrary write boundaries. Match the
    // original single write by feeding full 64 KiB windows from the first byte of the entry.
    private static final int LOG_BLOCK_BYTES = 64 * 1024;
    private static final byte[][] PAD_FIELDS = padFields();

    private RouteBk2() {
    }

    private static byte[][] padFields() {
        // BizHawk's LogKey puts Start last, unlike the tape's packed bit order.
        PhysicalButton[] order = {PhysicalButton.UP, PhysicalButton.DOWN, PhysicalButton.LEFT, PhysicalButton.RIGHT,
                PhysicalButton.A, PhysicalButton.B, PhysicalButton.C, PhysicalButton.START};
        byte[][] fields = new byte[256][order.length];
        for (int mask = 0; mask < fields.length; mask++) {
            for (int i = 0; i < order.length; i++) {
                PhysicalButton button = order[i];
                fields[mask][i] = (byte) ((mask & button.bit()) == 0 ? '.' : button.letter());
            }
        }
        return fields;
    }

    /** Writes a standalone movie of {@code tape} for {@code rom} and proves the loader reads every row back. */
    static void write(Path out, RomIdentity rom, InputTape tape) throws IOException {
        String header = "MovieVersion BizHawk v2.0.0\n"
                + "Author OpenGGF RouteFiles\n"
                + "emuVersion Version 2.11\n"
                + "OriginalEmuVersion Version 2.11\n"
                + "Platform GEN\n"
                + "GameName " + rom.game() + "\n"
                + "SHA1 " + rom.sha1() + "\n"
                + "Core Genplus-gx\n";
        int logBytes = LOG_START.length + tape.size() * EMPTY_ROW.length() + LOG_END.length;
        ByteBuffer block = ByteBuffer.allocate(Math.min(logBytes, LOG_BLOCK_BYTES));
        Path parent = out.toAbsolutePath().getParent();
        if (parent != null) Files.createDirectories(parent);
        try (OutputStream stream = Files.newOutputStream(out); var zip = new ZipOutputStream(stream)) {
            entry(zip, "Header.txt", header);
            entry(zip, "Comments.txt", "");
            entry(zip, "Subtitles.txt", "");
            entry(zip, "SyncSettings.json", SYNC_SETTINGS);
            inputLog(zip, tape, block);
        }
        Bk2Movie loaded = new Bk2MovieLoader().load(out);
        if (loaded.getFrameCount() != tape.size()) {
            throw new IOException("exported " + tape.size() + " rows but the loader read " + loaded.getFrameCount());
        }
        for (int i = 0; i < tape.size(); i++) {
            if (!PadRow.fromEngine(loaded.getFrames().get(i)).equals(tape.row(i))) {
                throw new IOException("export round trip differs at row " + i + ": " + loaded.getFrames().get(i).rawLine());
            }
        }
        if (!rom.sha1().equals(loaded.getHeaderMetadata().get("SHA1"))) {
            throw new IOException("exported header does not carry the ROM SHA1");
        }
    }

    private static void inputLog(ZipOutputStream zip, InputTape tape, ByteBuffer block) throws IOException {
        startEntry(zip, "Input Log.txt");
        block.put(LOG_START);
        // Overwrite both pad fields, leaving the system buttons, separators and LF in place.
        byte[] line = EMPTY_ROW.getBytes(StandardCharsets.US_ASCII);
        for (int i = 0; i < tape.size(); i++) {
            PadRow row = tape.row(i);
            System.arraycopy(PAD_FIELDS[row.p1()], 0, line, 4, 8);
            System.arraycopy(PAD_FIELDS[row.p2()], 0, line, 13, 8);
            append(zip, block, line);
        }
        append(zip, block, LOG_END);
        zip.write(block.array(), 0, block.position());
        zip.closeEntry();
    }

    private static void append(ZipOutputStream zip, ByteBuffer block, byte[] part) throws IOException {
        int offset = 0;
        if (part.length > block.remaining()) {
            offset = block.remaining();
            block.put(part, 0, offset);
            zip.write(block.array());
            block.clear();
        }
        block.put(part, offset, part.length - offset);
    }

    private static void startEntry(ZipOutputStream zip, String name) throws IOException {
        var entry = new ZipEntry(name);
        entry.setTime(FIXED_TIME);
        zip.putNextEntry(entry);
    }

    private static void entry(ZipOutputStream zip, String name, String content) throws IOException {
        startEntry(zip, name);
        zip.write(content.getBytes(StandardCharsets.UTF_8));
        zip.closeEntry();
    }
}
