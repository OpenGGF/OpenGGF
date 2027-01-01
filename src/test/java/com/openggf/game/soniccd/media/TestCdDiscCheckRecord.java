package com.openggf.game.soniccd.media;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.openggf.data.cd.SyntheticChd;
import com.openggf.game.internal.MediaCheckProgress;
import com.openggf.game.soniccd.CdReleaseVariant;
import com.openggf.game.soniccd.CdTestMedia;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * The record of a passed disc check is reused only for the unchanged, hunk-checksummed CHD it names;
 * anything else means a full check, and a damaged hunk is still refused when it is read.
 */
class TestCdDiscCheckRecord {
    private static final ObjectMapper JSON = new ObjectMapper();
    @TempDir Path dir;

    private byte[] cooked() throws IOException {
        Path cue = SyntheticProgramDisc.write(dir.resolve("source"), CdReleaseVariant.USA);
        return Files.readAllBytes(cue.resolveSibling("data.bin"));
    }

    /** Opens with the record, the way a player's open does, and says whether it was recalled. */
    private CdProgramAssets openWithRecord(Path chd, Path record, MediaCheckProgress progress) throws IOException {
        return CdProgramAssets.open(chd, Optional.empty(), Optional.empty(), progress, image ->
                CdDiscCheckRecord.stampOf(image).flatMap(stamp -> CdDiscCheckRecord.recall(record, stamp)));
    }

    private CdObservedMediaIdentity checkAndRemember(Path chd, Path record) throws IOException {
        try (var assets = CdProgramAssets.open(chd)) {
            var stamp = CdDiscCheckRecord.stampOf(assets.discImage()).orElseThrow();
            CdDiscCheckRecord.remember(record, stamp, assets.identity());
            return assets.identity();
        }
    }

    @Test
    void anUnchangedChecksummedChdReusesTheRecordedIdentityWithoutHashing() throws Exception {
        Path chd = SyntheticChd.write(dir.resolve("disc.chd"), cooked());
        Path record = dir.resolve("state/check.json");
        CdObservedMediaIdentity full = checkAndRemember(chd, record);
        List<Double> heard = new ArrayList<>();
        try (var assets = openWithRecord(chd, record, heard::add)) {
            assertTrue(assets.identityRecalled());
            assertEquals(full, assets.identity());
        }
        assertTrue(heard.isEmpty(), "no hashing pass ran: " + heard);
    }

    @Test
    void aChangedFileOrRecordFieldMeansAFullCheck() throws Exception {
        Path chd = SyntheticChd.write(dir.resolve("disc.chd"), cooked());
        Path record = dir.resolve("check.json");
        checkAndRemember(chd, record);
        ObjectNode good = (ObjectNode) JSON.readTree(record.toFile());
        List<Consumer<ObjectNode>> edits = List.of(
                node -> node.put("size", node.get("size").asLong() + 1),
                node -> node.put("modified", "2001-01-01T00:00:00Z"),
                node -> node.put("path", node.get("path").asText() + ".old"),
                node -> node.put("rawSha1", "00000000000000000000000000000000000000ff"),
                node -> node.put("overallSha1", "00000000000000000000000000000000000000ff"),
                node -> node.put("fileKey", "(dev=0,ino=0)"),
                node -> node.put("version", CdDiscCheckRecord.VERSION + 1),
                node -> node.put("definition", "scd-cue-layout-content-v0"),
                node -> node.put("format", "something-else"));
        for (var edit : edits) {
            ObjectNode changed = good.deepCopy();
            edit.accept(changed);
            JSON.writeValue(record.toFile(), changed);
            try (var assets = openWithRecord(chd, record, MediaCheckProgress.NONE)) {
                assertFalse(assets.identityRecalled(), "edited record: " + changed);
            }
        }
        JSON.writeValue(record.toFile(), good);
        Files.setLastModifiedTime(chd, FileTime.fromMillis(Files.getLastModifiedTime(chd).toMillis() - 5_000));
        try (var assets = openWithRecord(chd, record, MediaCheckProgress.NONE)) {
            assertFalse(assets.identityRecalled(), "a touched file is checked again");
        }
    }

    @Test
    void aTruncatedOrGarbageRecordMeansAFullCheck() throws Exception {
        Path chd = SyntheticChd.write(dir.resolve("disc.chd"), cooked());
        Path record = dir.resolve("check.json");
        checkAndRemember(chd, record);
        byte[] good = Files.readAllBytes(record);
        String text = new String(good, java.nio.charset.StandardCharsets.UTF_8);
        assertTrue(text.contains("\"mode\" : \""), text);
        byte[] unknownMode = text.replace("\"mode\" : \"", "\"mode\" : \"NO_SUCH_").getBytes();
        for (byte[] bad : List.of(unknownMode, java.util.Arrays.copyOf(good, good.length / 2), "\u0000\u00ffnot json".getBytes(),
                new byte[0], "{\"format\":\"openggf-soniccd-disc-check\",\"version\":1}".getBytes(), "[]".getBytes())) {
            Files.write(record, bad);
            try (var assets = openWithRecord(chd, record, MediaCheckProgress.NONE)) {
                assertFalse(assets.identityRecalled());
            }
        }
        Files.delete(record);
        try (var assets = openWithRecord(chd, record, MediaCheckProgress.NONE)) {
            assertFalse(assets.identityRecalled(), "no record");
        }
    }

    @Test
    void aDamagedHunkWithTheSameStampIsStillRefusedWhenRead() throws Exception {
        byte[] cooked = cooked();
        Path chd = SyntheticChd.write(dir.resolve("disc.chd"), cooked);
        Path record = dir.resolve("check.json");
        checkAndRemember(chd, record);
        FileTime stamp = Files.getLastModifiedTime(chd);
        int lastHunk = cooked.length / 2048 / SyntheticChd.HUNK_FRAMES - 1;
        try (var file = new RandomAccessFile(chd.toFile(), "rw")) {
            long at = SyntheticChd.hunkOffset(cooked, lastHunk) + 100;
            file.seek(at);
            int value = file.read();
            file.seek(at);
            file.write(value ^ 0x5A);
        }
        Files.setLastModifiedTime(chd, stamp);
        try (var assets = openWithRecord(chd, record, MediaCheckProgress.NONE)) {
            assertTrue(assets.identityRecalled(), "same size, time and file: the record is used");
            long frame = (long) lastHunk * SyntheticChd.HUNK_FRAMES;
            IOException damaged = assertThrows(IOException.class,
                    () -> assets.discImage().readRawFrames(1, frame, 1));
            assertTrue(damaged.getMessage().contains("CRC mismatch"), damaged.getMessage());
        }
    }

    @Test
    void cueSetsAreNeverRecorded() throws Exception {
        Path cue = SyntheticProgramDisc.write(dir.resolve("cue"), CdReleaseVariant.USA);
        try (var assets = CdProgramAssets.open(cue)) {
            assertTrue(CdDiscCheckRecord.stampOf(assets.discImage()).isEmpty());
        }
    }

    @Test
    void aRefusedDiscIsNeverRecordedAndARecordThatNoLongerPassesIsDropped() throws Exception {
        Path chd = SyntheticChd.write(dir.resolve("disc.chd"), cooked());
        Path record = dir.resolve("check.json");
        assertThrows(IOException.class, () -> CdPlayerDiscCheck.open(chd, record, MediaCheckProgress.NONE));
        assertFalse(Files.exists(record), "a refused disc is never recorded");
        checkAndRemember(chd, record); // a record naming an unrecognised identity
        assertThrows(IOException.class, () -> CdPlayerDiscCheck.open(chd, record, MediaCheckProgress.NONE));
        assertFalse(Files.exists(record), "a recalled identity that is refused is forgotten");
    }

    /** The second player open reads almost nothing and keeps the verified identity and release. */
    @Test
    void theVerifiedChdKeepsItsReleaseOnASecondOpen() throws Exception {
        Optional<Path> disc = CdTestMedia.optionalUsaDisc();
        assumeTrue(disc.isPresent() && disc.get().toString().endsWith(".chd"), "no Sonic CD CHD configured");
        assumeTrue(Files.isReadable(Path.of("/proc/self/io")), "byte counts come from /proc/self/io");
        Path record = dir.resolve("check.json");
        String full;
        CdReleaseVariant variant;
        long fullRead;
        long before = bytesRead();
        try (var source = CdPlayerDiscCheck.open(disc.get(), record, MediaCheckProgress.NONE)) {
            full = source.identity();
            variant = source.variant();
            assertFalse(source.assets().identityRecalled());
        }
        fullRead = bytesRead() - before;
        assertTrue(Files.exists(record), "the accepted disc is recorded");
        before = bytesRead();
        try (var source = CdPlayerDiscCheck.open(disc.get(), record, MediaCheckProgress.NONE)) {
            assertTrue(source.assets().identityRecalled());
            assertEquals(full, source.identity());
            assertEquals(variant, source.variant());
        }
        long recalledRead = bytesRead() - before;
        System.out.printf("full check read %d bytes, recalled open read %d bytes%n", fullRead, recalledRead);
        assertTrue(fullRead > Files.size(disc.get()), "the full check reads the whole disc");
        assertTrue(recalledRead < 8L << 20, "the recalled open read " + recalledRead + " bytes");
    }

    private static long bytesRead() throws IOException {
        for (String line : Files.readAllLines(Path.of("/proc/self/io"))) {
            if (line.startsWith("rchar:")) return Long.parseLong(line.substring(6).trim());
        }
        throw new IOException("no rchar in /proc/self/io");
    }
}
