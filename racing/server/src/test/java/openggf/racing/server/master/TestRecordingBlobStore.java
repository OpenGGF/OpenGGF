package openggf.racing.server.master;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class TestRecordingBlobStore {
    private static final String HASH = "a".repeat(64);
    private static final String OTHER_HASH = "b".repeat(64);

    @Test
    void equalPrefixDoesNotHideDamageBeyondTheFirstBuffer(@TempDir Path dir) throws Exception {
        byte[] upload = new byte[8193];
        byte[] damage = upload.clone();
        damage[8192] = 9;
        Files.write(dir.resolve(HASH), damage);
        var store = new RecordingBlobStore(dir);
        assertTrue(store.putIfWithinLimit(HASH, upload, upload.length));
        assertEquals(0, upload[8192]);
        assertEquals(0, Files.readAllBytes(dir.resolve(HASH))[8192]);
        assertEquals(upload.length, store.totalBytes());
    }

    @Test
    void accountsForExistingWritesOverwritesAndRetentionWithoutRescanning(@TempDir Path dir) throws Exception {
        Files.write(dir.resolve(HASH), new byte[]{1, 2, 3});
        RecordingBlobStore store = new RecordingBlobStore(dir);
        assertEquals(3, store.totalBytes());

        assertTrue(store.putIfWithinLimit(OTHER_HASH, new byte[]{4, 5}, 5));
        assertEquals(5, store.totalBytes());
        store.put(HASH, new byte[]{6});
        assertEquals(3, store.totalBytes());
        assertTrue(store.putIfWithinLimit(HASH, new byte[]{6}, 3),
                "an identical content-addressed upload only refreshes retention");
        assertEquals(3, store.totalBytes());

        long cutoff = System.currentTimeMillis() - 1_000;
        Files.setLastModifiedTime(dir.resolve(OTHER_HASH), FileTime.fromMillis(cutoff - 1));
        assertEquals(1, store.deleteOlderThan(cutoff));
        assertEquals(1, store.totalBytes());
    }

    @Test
    void validatedUploadRepairsCorruptExistingBlob(@TempDir Path dir) throws Exception {
        byte[] corrupt = {9, 9};
        byte[] validatedUpload = {1, 2};
        Files.write(dir.resolve(HASH), corrupt);
        RecordingBlobStore store = new RecordingBlobStore(dir);

        byte[] original = validatedUpload.clone();
        assertTrue(store.putIfWithinLimit(HASH, validatedUpload, corrupt.length));
        assertArrayEquals(original, validatedUpload);
        assertArrayEquals(original, Files.readAllBytes(dir.resolve(HASH)));

        assertArrayEquals(validatedUpload, store.get(HASH).orElseThrow());
        assertEquals(validatedUpload.length, store.totalBytes());
    }

    @Test
    void repairReconcilesExternallyChangedBlobSize(@TempDir Path dir) throws Exception {
        byte[] validatedUpload = {1, 2};
        Files.write(dir.resolve(HASH), validatedUpload);
        RecordingBlobStore store = new RecordingBlobStore(dir);
        Files.write(dir.resolve(HASH), new byte[]{9, 9, 9, 9});

        assertTrue(store.putIfWithinLimit(HASH, validatedUpload, validatedUpload.length));

        assertArrayEquals(validatedUpload, store.get(HASH).orElseThrow());
        assertEquals(validatedUpload.length, store.totalBytes());
    }

    @Test
    void rejectsNewBlobWhenCachedQuotaWouldBeExceeded(@TempDir Path dir) throws Exception {
        Files.write(dir.resolve(HASH), new byte[]{1, 2, 3});
        RecordingBlobStore store = new RecordingBlobStore(dir);

        assertTrue(!store.putIfWithinLimit(OTHER_HASH, new byte[]{4}, 3));
        assertEquals(3, store.totalBytes());
        assertTrue(Files.notExists(dir.resolve(OTHER_HASH)));
    }

    @Test
    void reusedRecordingSurvivesRetentionForFreshJob(@TempDir Path dir) throws Exception {
        RecordingBlobStore store = new RecordingBlobStore(dir);
        byte[] recording = {1, 2, 3};
        store.put(HASH, recording);
        long cutoff = System.currentTimeMillis() - 3L * 24 * 3_600_000;
        Files.setLastModifiedTime(dir.resolve(HASH), FileTime.fromMillis(cutoff - 1_000));

        assertTrue(store.putIfWithinLimit(HASH, recording, recording.length));

        assertEquals(0, store.deleteOlderThan(cutoff));
        assertArrayEquals(recording, store.get(HASH).orElseThrow());
    }

    @Test
    void reviewWindowSharesTheQuotaAndOnlyExtendsOpenOrConfirmedRecordings(@TempDir Path dir)
            throws Exception {
        long day = java.time.Duration.ofDays(1).toMillis();
        Path yaml = dir.resolve("master.yaml");
        Files.writeString(yaml, "moderationReplayDays: 10\nrecordingRetentionDays: 3\n");
        MasterConfig config = MasterConfig.load(yaml).withOfficialRooms(java.util.List.of());
        assertEquals(0, MasterConfig.defaults().moderationReplayDays());
        var blobs = new RecordingBlobStore(dir.resolve("uploads"));
        try (var store = new SqliteIdentityStore(dir.resolve("ids.db"))) {
            for (String hash : java.util.List.of(HASH, OTHER_HASH, "c".repeat(64), "d".repeat(64))) {
                blobs.put(hash, new byte[]{1, 2});
                Files.setLastModifiedTime(dir.resolve("uploads").resolve(hash), FileTime.fromMillis(day));
                if (hash.startsWith("d")) continue;
                var item = new IdentityStore.ModerationItemRecord(0, "id", "room", "s1:0:0",
                        hash, hash, hash, "FAIL_DIVERGENT", "worker", day, 0, null, null, null);
                store.openModerationItem(item, null);
            }
            assertTrue(store.decideModerationItem(2, "CONFIRM", "mod", "evidence", 4 * day));
            assertTrue(store.decideModerationItem(3, "CLEAR", "mod", "mistake", 4 * day));
            MasterServer.collectRecordings(config, store, blobs, 5 * day);
            assertEquals(4, blobs.totalBytes());
            assertTrue(blobs.present(HASH));
            assertTrue(blobs.present(OTHER_HASH));
            assertFalse(blobs.putIfWithinLimit("e".repeat(64), new byte[]{1}, 4));
            MasterServer.collectRecordings(config, store, blobs, 12 * day);
            assertEquals(2, blobs.totalBytes());
            assertTrue(blobs.present(OTHER_HASH), "a confirmation starts its own appeal window");
            MasterServer.collectRecordings(config, store, blobs, 15 * day);
            assertEquals(0, blobs.totalBytes());
            assertEquals(3, store.moderationItems().size(), "decisions survive recording expiry");
        }
        Files.writeString(yaml, "moderationReplayDays: -1\n");
        assertThrows(java.io.IOException.class, () -> MasterConfig.load(yaml));
    }

    @Test
    void existingSymlinkIsNotAcceptedAsStoredRecording(@TempDir Path dir) throws Exception {
        assumeTrue(Files.getFileStore(dir).supportsFileAttributeView("posix"));
        Path external = dir.resolve("external");
        Files.write(external, new byte[]{1, 2, 3});
        Path storeDir = dir.resolve("recordings");
        RecordingBlobStore store = new RecordingBlobStore(storeDir);
        Files.createSymbolicLink(storeDir.resolve(HASH), external);
        assertTrue(store.readForReview(HASH).isEmpty());
        assertTrue(store.readForReview("../external").isEmpty());

        assertThrows(IllegalStateException.class,
                () -> store.putIfWithinLimit(HASH, new byte[]{1, 2, 3}, 100));
    }

    @Test
    void startupRemovesInterruptedPublicationArtifactsFromQuota(@TempDir Path dir) throws Exception {
        Path staging = dir.resolve(".recording-interrupted.tmp");
        Files.write(staging, new byte[]{1, 2, 3});

        RecordingBlobStore store = new RecordingBlobStore(dir);

        assertEquals(0, store.totalBytes());
        assertTrue(Files.notExists(staging));
    }
}
