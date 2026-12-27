package com.openggf.game.save;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

class TestSaveManager {

    @TempDir
    Path root;

    @Test
    void writeSlot_roundTripsPermittedBigDecimalFieldsWithoutHashWarning() throws Exception {
        SaveManager manager = new SaveManager(root);
        // The provider snapshot contract explicitly accepts immutable JSON decimal values.
        Map<String, Object> payload = RuntimeSaveFields.freeze(
                Map.of("ratio", new java.math.BigDecimal("12.3400")));

        manager.writeSlot("standalone-test", 1, payload);
        SaveSlotSummary summary = manager.readSlotSummary("standalone-test", 1);

        assertEquals(SaveSlotState.VALID, summary.state(),
                "an untouched save written by this manager must pass its own checksum");
        assertEquals(12.34, ((Number) summary.payload().get("ratio")).doubleValue());
    }

    @Test
    void malformedFile_isRenamedToCorrupt() throws Exception {
        Path slot = root.resolve("s3k").resolve("slot1.json");
        Files.createDirectories(slot.getParent());
        Files.writeString(slot, "{ not-json");
        SaveManager manager = new SaveManager(root);
        SaveSlotSummary summary = manager.readSlotSummary("s3k", 1);
        assertEquals(SaveSlotState.EMPTY, summary.state());
        assertTrue(Files.exists(slot.resolveSibling("slot1.json.corrupt")));
    }

    @Test
    void malformedFile_preservesExistingCorruptArtifacts() throws Exception {
        Path slot = root.resolve("s3k").resolve("slot1.json");
        Path corrupt = slot.resolveSibling("slot1.json.corrupt");
        Path nextCorrupt = slot.resolveSibling("slot1.json.corrupt.1");
        Files.createDirectories(slot.getParent());
        Files.writeString(slot, "{ not-json");
        Files.writeString(corrupt, "old");
        SaveManager manager = new SaveManager(root);

        SaveSlotSummary summary = manager.readSlotSummary("s3k", 1);

        assertEquals(SaveSlotState.EMPTY, summary.state());
        assertEquals("old", Files.readString(corrupt));
        assertEquals("{ not-json", Files.readString(nextCorrupt));
    }

    @Test
    void failedReaderDoesNotQuarantineAValidSave() throws Exception {
        SaveManager manager = new SaveManager(root);
        manager.writeSlot("s3k", 1, Map.of("lives", 3));
        var failure = new IllegalStateException("reader unavailable");
        var unavailable = new SaveManager(root, file -> { throw failure; });

        assertSame(failure, assertThrows(IllegalStateException.class,
                () -> unavailable.readSlotSummary("s3k", 1)));
        assertEquals(SaveSlotState.VALID, manager.readSlotSummary("s3k", 1).state());
    }

    @Test
    void nullDocumentAndNonObjectPayloadAreCorrupt() throws Exception {
        Path slot = root.resolve("s3k").resolve("slot1.json");
        Files.createDirectories(slot.getParent());
        SaveManager manager = new SaveManager(root);
        for (String invalid : new String[]{"null", "{\"game\":\"s3k\",\"payload\":[]}"}) {
            Files.writeString(slot, invalid);
            assertEquals(SaveSlotState.EMPTY, manager.readSlotSummary("s3k", 1).state());
            assertFalse(Files.exists(slot));
        }
    }

    @Test
    void transientReadIOException_leavesSaveInPlace() throws Exception {
        Path slot = root.resolve("s3k").resolve("slot1.json");
        Files.createDirectories(slot.getParent());
        Files.writeString(slot, "valid bytes temporarily locked by another process");
        SaveManager manager = new SaveManager(root, file -> {
            throw new java.io.IOException("sharing violation");
        });

        SaveSlotSummary summary = manager.readSlotSummary("s3k", 1);

        assertEquals(SaveSlotState.UNAVAILABLE, summary.state());
        assertTrue(Files.exists(slot), "transient I/O must not quarantine the original save");
        assertFalse(Files.exists(slot.resolveSibling("slot1.json.corrupt")));
        assertFalse(summary.isLoadable());
        assertFalse(summary.hasRecoverablePayload());
    }

    @Test
    void undeterminableExistence_isUnavailableNotEmpty() throws Exception {
        // A self-referential link cannot be resolved: the slot neither
        // provably exists nor provably is absent, even when run as root.
        Path slot = root.resolve("s3k").resolve("slot1.json");
        Files.createDirectories(slot.getParent());
        Files.createSymbolicLink(slot, slot.getFileName());
        SaveManager manager = new SaveManager(root);

        assertEquals(SaveSlotState.UNAVAILABLE, manager.readSlotSummary("s3k", 1).state());
        assertTrue(Files.isSymbolicLink(slot), "an unreadable slot must stay where it is");
    }

    @Test
    void linkedSave_remainsOccupiedUntilItsTargetReturns() throws Exception {
        SaveManager manager = new SaveManager(root);
        manager.writeSlot("s3k", 1, Map.of("lives", 9));
        Path slot = root.resolve("s3k").resolve("slot1.json");
        Path backup = Files.move(slot, root.resolve("backup.json"));
        Files.createSymbolicLink(slot, Path.of("mounted.json"));

        assertEquals(SaveSlotState.UNAVAILABLE, manager.readSlotSummary("s3k", 1).state());
        assertTrue(Files.isSymbolicLink(slot));
        Files.move(backup, slot.resolveSibling("mounted.json"));
        assertEquals(9, manager.readSlotSummary("s3k", 1).payload().get("lives"));
    }

    @Test
    void failedQuarantine_leavesTheSlotUnavailableNotEmpty() throws Exception {
        SaveManager manager = new SaveManager(root);
        manager.writeSlot("s1", 1, Map.of("lives", 9));
        Path slot = root.resolve("s3k").resolve("slot1.json");
        Files.createDirectories(slot.getParent());
        Files.move(root.resolve("s1").resolve("slot1.json"), slot);
        // A dangling link occupies the quarantine name, so the move fails.
        Files.createSymbolicLink(slot.resolveSibling("slot1.json.corrupt"), Path.of("missing-target"));

        assertEquals(SaveSlotState.UNAVAILABLE, manager.readSlotSummary("s3k", 1).state());
        assertTrue(Files.isRegularFile(slot), "the unquarantined file must stay in its slot");
    }

    @Test
    void hashMismatch_keepsPayloadForRecoveryButIsNotLoadable() throws Exception {
        SaveManager manager = new SaveManager(root);
        manager.writeSlot("s3k", 1, Map.of("zone", 0, "act", 0));
        Path slot = root.resolve("s3k").resolve("slot1.json");
        Files.writeString(slot, Files.readString(slot).replace("\"hash\":\"", "\"hash\":\"broken"));
        SaveSlotSummary summary = manager.readSlotSummary("s3k", 1);
        assertEquals(SaveSlotState.HASH_WARNING, summary.state());
        assertFalse(summary.payload().isEmpty());
        assertFalse(summary.isLoadable());
        assertTrue(summary.hasRecoverablePayload());
    }

    @Test
    void writeAndRead_roundTrips() throws Exception {
        SaveManager manager = new SaveManager(root);
        Map<String, Object> payload = Map.of("zone", 2, "act", 1, "emeralds", 3);
        manager.writeSlot("s3k", 1, payload);
        SaveSlotSummary summary = manager.readSlotSummary("s3k", 1);
        assertEquals(SaveSlotState.VALID, summary.state());
        assertEquals(1, summary.slot());
        assertEquals(2, summary.payload().get("zone"));
        assertEquals(1, summary.payload().get("act"));
        assertEquals(3, summary.payload().get("emeralds"));
    }

    @Test
    void readMissingSlot_returnsEmpty() throws Exception {
        SaveManager manager = new SaveManager(root);
        SaveSlotSummary summary = manager.readSlotSummary("s3k", 5);
        assertEquals(SaveSlotState.EMPTY, summary.state());
        assertEquals(5, summary.slot());
        assertTrue(summary.payload().isEmpty());
    }

    @Test
    void wrongGame_quarantinesFile() throws Exception {
        SaveManager manager = new SaveManager(root);
        manager.writeSlot("s2", 1, Map.of("zone", 0));
        Path s2File = root.resolve("s2").resolve("slot1.json");
        Path s3kDir = root.resolve("s3k");
        Files.createDirectories(s3kDir);
        Files.copy(s2File, s3kDir.resolve("slot1.json"));
        SaveSlotSummary summary = manager.readSlotSummary("s3k", 1);
        assertEquals(SaveSlotState.EMPTY, summary.state());
        assertTrue(Files.exists(s3kDir.resolve("slot1.json.corrupt")));
    }

    @Test
    void structurallyInvalidPayload_quarantinesFile() throws Exception {
        SaveManager manager = new SaveManager(root);
        manager.writeSlot("s3k", 1, Map.of(
                "zone", 99,
                "act", 0,
                "mainCharacter", "sonic",
                "sidekicks", java.util.List.of(),
                "lives", 3,
                "chaosEmeralds", java.util.List.of(),
                "superEmeralds", java.util.List.of(),
                "clear", false
        ));
        SaveSlotSummary summary = manager.readSlotSummary("s3k", 1, new com.openggf.game.sonic3k.dataselect.S3kDataSelectProfile());
        assertEquals(SaveSlotState.EMPTY, summary.state());
        assertTrue(Files.exists(root.resolve("s3k").resolve("slot1.json.corrupt")));
    }

    @Test
    void noSaveSession_requestSaveDoesNotWriteFile() throws Exception {
        SaveManager manager = new SaveManager(root);
        SaveSessionContext ctx = SaveSessionContext.noSave("s3k",
                new SelectedTeam("sonic", java.util.List.of()), 0, 0);
        ctx.requestSave(SaveReason.PROGRESSION_SAVE,
                com.openggf.game.save.RuntimeSaveCapture.capture(null, ctx),
                (reason, runtime) -> java.util.Map.of("zone", 0, "act", 1),
                manager);
        assertTrue(Files.notExists(root.resolve("s3k").resolve("slot1.json")));
    }

    @Test
    void selectedTeamReplacementIsDurableButLaunchTeamOverrideIsNot() throws Exception {
        SaveManager manager = new SaveManager(root);
        SelectedTeam original = new SelectedTeam("sonic", java.util.List.of("tails"));
        SaveSnapshotProvider teamSnapshot = (reason, runtime) -> java.util.Map.of(
                "mainCharacter", runtime.selectedTeam().mainCharacter(),
                "sidekicks", runtime.selectedTeam().sidekicks());

        SaveSessionContext sanitized = SaveSessionContext.forSlot("s2", 1, original, 0, 0)
                .withSelectedTeam(new SelectedTeam("knuckles", java.util.List.of()));
        sanitized.requestSave(SaveReason.NEW_SLOT_START,
                com.openggf.game.save.RuntimeSaveCapture.capture(null, sanitized), teamSnapshot, manager);

        SaveSessionContext forcedLaunch = SaveSessionLaunchTeamAccess.withLaunchTeam(
                SaveSessionContext.forSlot("s2", 2, original, 0, 0),
                new com.openggf.game.GameplayLaunchTeam(
                        com.openggf.game.CharacterKey.TAILS, java.util.List.of()));
        forcedLaunch.requestSave(SaveReason.NEW_SLOT_START,
                com.openggf.game.save.RuntimeSaveCapture.capture(null, forcedLaunch), teamSnapshot, manager);

        assertEquals("knuckles", manager.readSlotSummary("s2", 1).payload()
                .get("mainCharacter"));
        assertEquals("sonic", manager.readSlotSummary("s2", 2).payload()
                .get("mainCharacter"));
        assertEquals(java.util.List.of("tails"), manager.readSlotSummary("s2", 2).payload()
                .get("sidekicks"));
    }

    @Test
    void asyncProgressionSavePreservesDurableTeamAndClearFlag() throws Exception {
        SaveManager manager = new SaveManager(root);
        SelectedTeam selected = new SelectedTeam("sonic", java.util.List.of("tails"));
        SaveSessionContext launch = SaveSessionLaunchTeamAccess.withLaunchTeam(
                SaveSessionContext.forSlot("s3k", 1, selected, 0, 0),
                new com.openggf.game.GameplayLaunchTeam(
                        com.openggf.game.CharacterKey.KNUCKLES, java.util.List.of()));
        launch.markClear();

        launch.requestSaveAsync(SaveReason.PROGRESSION_SAVE,
                com.openggf.game.save.RuntimeSaveCapture.capture(null, launch),
                (reason, runtime) -> Map.of(
                        "mainCharacter", runtime.selectedTeam().mainCharacter(),
                        "sidekicks", runtime.selectedTeam().sidekicks(),
                        "clear", runtime.isClear()), manager);
        manager.flushPendingWrites();

        Map<String, Object> payload = new SaveManager(root).readSlotSummary("s3k", 1).payload();
        assertEquals("sonic", payload.get("mainCharacter"));
        assertEquals(java.util.List.of("tails"), payload.get("sidekicks"));
        assertEquals(true, payload.get("clear"));
    }

    @Test
    void multipleSlots_independentReadWrite() throws Exception {
        SaveManager manager = new SaveManager(root);
        manager.writeSlot("s3k", 1, Map.of("zone", 0));
        manager.writeSlot("s3k", 2, Map.of("zone", 3));
        SaveSlotSummary s1 = manager.readSlotSummary("s3k", 1);
        SaveSlotSummary s2 = manager.readSlotSummary("s3k", 2);
        assertEquals(0, s1.payload().get("zone"));
        assertEquals(3, s2.payload().get("zone"));
    }

    @Test
    void writeSlot_publishesAtomicallyAndLeavesNoTempArtifact() throws Exception {
        SaveManager manager = new SaveManager(root);

        manager.writeSlot("s3k", 1, Map.of("zone", 4, "act", 1));

        Path slotDir = root.resolve("s3k");
        Path slot = slotDir.resolve("slot1.json");
        // A successful write must leave a valid, loadable slot...
        assertTrue(Files.exists(slot), "slot file must exist after a successful write");
        SaveSlotSummary summary = manager.readSlotSummary("s3k", 1);
        assertEquals(SaveSlotState.VALID, summary.state());
        assertEquals(4, summary.payload().get("zone"));
        // ...and never leave a half-written sibling temp file behind.
        assertNoTempArtifacts(slotDir);
    }

    @Test
    void writeSlot_failedWriteLeavesPriorSlotIntactAndNoPartialFile() throws Exception {
        SaveManager manager = new SaveManager(root);
        manager.writeSlot("s3k", 1, Map.of("zone", 4, "act", 1));
        Path slotDir = root.resolve("s3k");
        Path slot = slotDir.resolve("slot1.json");
        String before = Files.readString(slot);

        // A self-referential structure cannot be serialized by Jackson, so the
        // write fails before the atomic publish. The prior slot must survive
        // untouched and no partial/temp file may be left in its place.
        java.util.List<Object> cyclic = new java.util.ArrayList<>();
        cyclic.add(cyclic);
        Map<String, Object> poison = Map.of("zone", 9, "bad", cyclic);

        assertThrows(Exception.class, () -> manager.writeSlot("s3k", 1, poison),
                "an unserializable payload must fail the write");

        assertTrue(Files.exists(slot), "prior valid slot must remain after a failed write");
        assertEquals(before, Files.readString(slot),
                "failed write must not mutate the previously published slot");
        assertNoTempArtifacts(slotDir);
    }

    private static void assertNoTempArtifacts(Path slotDir) throws Exception {
        try (var stream = Files.list(slotDir)) {
            var leftovers = stream
                    .filter(p -> p.getFileName().toString().contains(".tmp"))
                    .toList();
            assertTrue(leftovers.isEmpty(),
                    "no temp publish artifacts may remain, found: " + leftovers);
        }
    }

    @Test
    void writeSlotAsync_landsBeforeTheNextReadAndAfterFlush() throws Exception {
        SaveManager manager = new SaveManager(root);
        Path slot = root.resolve("s3k").resolve("slot2.json");

        manager.writeSlotAsync("s3k", 2, Map.of("zone", 0, "act", 1, "lives", 3));
        // readSlotSummary flushes the writer first, so a read never observes a
        // save that was issued but not yet on disk.
        SaveSlotSummary summary = manager.readSlotSummary("s3k", 2);
        assertEquals(SaveSlotState.VALID, summary.state());
        assertEquals(1, summary.payload().get("act"));
        assertTrue(Files.exists(slot));

        manager.writeSlotAsync("s3k", 2, Map.of("zone", 1, "act", 0, "lives", 3));
        manager.flushPendingWrites();
        assertEquals(1, manager.readSlotSummary("s3k", 2).payload().get("zone"),
                "writes for one slot must complete in submission order");
        assertFalse(Files.list(slot.getParent()).anyMatch(p -> p.toString().endsWith(".tmp")),
                "no temp file left behind");
    }

    @Test
    void partialWritesUseThePrecedingQueuedRecordAndFrozenGameplayValues() throws Exception {
        var game = new SaveManager(root);
        var menu = new SaveManager(root);
        game.writeSlot("s3k", 1, Map.of("lives", 3, "continues", 1));
        var writer = writerExecutor();
        var release = new CountDownLatch(1);
        var entered = new CountDownLatch(1);
        var blocker = writer.submit(() -> {
            entered.countDown();
            return release.await(5, TimeUnit.SECONDS);
        });
        try {
            assertTrue(entered.await(5, TimeUnit.SECONDS));
            game.writeSlotAsync("s3k", 1, Map.of("lives", 5, "continues", 1));
            var progress = new java.util.ArrayList<>(java.util.List.of(1, 0));
            game.writeSnapshot("s3k", 1, Map.of("lives", 6, "continues", 2, "emeralds", progress),
                    Set.of("continues", "emeralds"), true);
            progress.set(1, 1);
            assertTrue(writer.getQueue().size() >= 2, "capture must not wait on the writer");
        } finally {
            release.countDown();
        }
        assertTrue(blocker.get(5, TimeUnit.SECONDS));
        assertEquals(Map.of("lives", 5, "continues", 2, "emeralds", java.util.List.of(1, 0)),
                menu.readSlotSummary("s3k", 1).payload());

        game.writeSnapshot("s3k", 1, Map.of("lives", 6, "continues", 3), Set.of("continues"), true);
        menu.deleteSlot("s3k", 1);
        game.flushPendingWrites();
        assertEquals(SaveSlotState.EMPTY, menu.readSlotSummary("s3k", 1).state());
    }

    @Test
    void partialWriteCannotRecreateAnErasedSlotOrOverwriteAnUnreadableRecord() throws Exception {
        var manager = new SaveManager(root);
        var slot = root.resolve("s3k/slot1.json");
        var payload = Map.<String, Object>of("lives", 5, "continues", 2);
        var fields = Set.of("continues");
        assertThrows(IOException.class, () -> manager.writeSnapshot("s3k", 1, payload, fields, false));
        assertFalse(Files.exists(slot));

        manager.writeSlot("s3k", 1, Map.of("lives", 3, "continues", 1));
        var original = Files.readString(slot);
        var unavailable = new SaveManager(root, file -> { throw new IOException("transient read error"); });
        assertThrows(IOException.class, () -> unavailable.writeSnapshot("s3k", 1, payload, fields, false));
        assertEquals(original, Files.readString(slot));
        var tampered = original.replace("\"lives\":3", "\"lives\":9");
        assertNotEquals(original, tampered);
        Files.writeString(slot, tampered);
        assertThrows(IOException.class, () -> manager.writeSnapshot("s3k", 1, payload, fields, false));
        assertEquals(tampered, Files.readString(slot));
    }

    @Test
    void pauseWaitsForIndependentSaveBeforeFirstCampaign() throws Exception {
        Field cache = SessionSaveRequests.class.getDeclaredField("saveManager");
        cache.setAccessible(true);
        Object previous = cache.get(null);
        var writer = writerExecutor();
        var entered = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        ExecutorService caller = Executors.newSingleThreadExecutor();
        Thread observer = null;
        try {
            cache.set(null, null);
            writer.submit(() -> {
                entered.countDown();
                release.await();
                return null;
            });
            assertTrue(entered.await(5, TimeUnit.SECONDS));
            new SaveManager(root).writeSlotAsync("s3k-competition", 0, Map.of("nativeRecords", "00".repeat(80)));
            Future<Boolean> visible = caller.submit(() -> {
                SessionSaveRequests.flushPendingSaves();
                return Files.isRegularFile(root.resolve("s3k-competition/slot0.json"));
            });
            observer = releaseWhenOperationReachesWriter(visible, writer, release);
            assertTrue(visible.get(5, TimeUnit.SECONDS));
        } finally {
            release.countDown();
            cache.set(null, previous);
            caller.shutdownNow();
            if (observer != null) observer.join(5_000);
        }
    }

    @Test
    void independentManagerRead_waitsForEarlierAsyncWrite() throws Exception {
        SaveManager gameplay = new SaveManager(root);
        SaveManager menu = new SaveManager(root);
        gameplay.writeSlot("s1", 1, Map.of("lives", 3));

        ThreadPoolExecutor writer = writerExecutor();
        CountDownLatch entered = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        Future<?> blocker = writer.submit(() -> {
            entered.countDown();
            release.await();
            return null;
        });
        assertTrue(entered.await(5, TimeUnit.SECONDS));

        ExecutorService caller = Executors.newSingleThreadExecutor();
        Thread observer = null;
        try {
            gameplay.writeSlotAsync("s1", 1, Map.of("lives", 9));
            Future<SaveSlotSummary> read = caller.submit(() -> menu.readSlotSummary("s1", 1));
            observer = releaseWhenOperationReachesWriter(read, writer, release);

            SaveSlotSummary summary = read.get(5, TimeUnit.SECONDS);
            assertEquals(SaveSlotState.VALID, summary.state());
            assertEquals(9, summary.payload().get("lives"));
            blocker.get(5, TimeUnit.SECONDS);
        } finally {
            release.countDown();
            if (observer != null) {
                observer.join(5_000);
                assertFalse(observer.isAlive(), "save-ordering observer must terminate");
            }
            caller.shutdownNow();
        }
    }

    @Test
    void independentManagerDelete_remainsAfterEarlierAsyncWrite() throws Exception {
        SaveManager gameplay = new SaveManager(root);
        SaveManager menu = new SaveManager(root);
        gameplay.writeSlot("s1", 1, Map.of("lives", 3));
        Path slot = root.resolve("s1").resolve("slot1.json");

        ThreadPoolExecutor writer = writerExecutor();
        CountDownLatch entered = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        Future<?> blocker = writer.submit(() -> {
            entered.countDown();
            release.await();
            return null;
        });
        assertTrue(entered.await(5, TimeUnit.SECONDS));

        ExecutorService caller = Executors.newSingleThreadExecutor();
        Thread observer = null;
        try {
            gameplay.writeSlotAsync("s1", 1, Map.of("lives", 9));
            Future<?> delete = caller.submit(() -> menu.deleteSlot("s1", 1));
            observer = releaseWhenOperationReachesWriter(delete, writer, release);

            delete.get(5, TimeUnit.SECONDS);
            blocker.get(5, TimeUnit.SECONDS);
            gameplay.flushPendingWrites();
            assertFalse(Files.exists(slot), "a delete boundary must not be crossed by a stale async write");
        } finally {
            release.countDown();
            if (observer != null) {
                observer.join(5_000);
                assertFalse(observer.isAlive(), "save-ordering observer must terminate");
            }
            caller.shutdownNow();
        }
    }

    @Test
    void independentManagerSynchronousWrite_cannotBeOverwrittenByEarlierAsyncWrite() throws Exception {
        SaveManager gameplay = new SaveManager(root);
        SaveManager menu = new SaveManager(root);
        gameplay.writeSlot("s1", 1, Map.of("lives", 3));

        ThreadPoolExecutor writer = writerExecutor();
        CountDownLatch entered = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        Future<?> blocker = writer.submit(() -> {
            entered.countDown();
            release.await();
            return null;
        });
        assertTrue(entered.await(5, TimeUnit.SECONDS));

        ExecutorService caller = Executors.newSingleThreadExecutor();
        Thread observer = null;
        try {
            gameplay.writeSlotAsync("s1", 1, Map.of("lives", 9));
            Future<?> newerWrite = caller.submit(
                    (java.util.concurrent.Callable<Void>) () -> {
                        menu.writeSlot("s1", 1, Map.of("lives", 11));
                        return null;
                    });
            observer = releaseWhenOperationReachesWriter(newerWrite, writer, release);

            newerWrite.get(5, TimeUnit.SECONDS);
            blocker.get(5, TimeUnit.SECONDS);
            gameplay.flushPendingWrites();
            assertEquals(11, menu.readSlotSummary("s1", 1).payload().get("lives"));
        } finally {
            release.countDown();
            if (observer != null) {
                observer.join(5_000);
                assertFalse(observer.isAlive(), "save-ordering observer must terminate");
            }
            caller.shutdownNow();
        }
    }

    @Test
    void interruptedIndependentManagerRead_cancelsQueuedReadAndRetainsInterrupt() throws Exception {
        SaveManager gameplay = new SaveManager(root);
        SaveManager menu = new SaveManager(root);
        gameplay.writeSlot("s1", 1, Map.of("lives", 3));

        ThreadPoolExecutor writer = writerExecutor();
        CountDownLatch entered = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        Future<?> blocker = writer.submit(() -> {
            entered.countDown();
            release.await();
            return null;
        });
        assertTrue(entered.await(5, TimeUnit.SECONDS));

        gameplay.writeSlotAsync("s1", 1, Map.of("lives", 9));
        AtomicBoolean interrupted = new AtomicBoolean();
        AtomicReference<Throwable> failure = new AtomicReference<>();
        Thread reader = new Thread(() -> {
            try {
                menu.readSlotSummary("s1", 1);
                failure.set(new AssertionError("read should not return while its writer wait is interrupted"));
            } catch (Throwable t) {
                failure.set(t);
                interrupted.set(Thread.currentThread().isInterrupted());
            }
        }, "save-ordering-interrupted-read");
        reader.start();

        try {
            awaitWriterQueueSizeAtLeast(writer, 2);
            reader.interrupt();
            reader.join(5_000);
            assertFalse(reader.isAlive(), "interrupted read must terminate");
            assertTrue(interrupted.get(), "the interrupted status must survive the failed wait");
            assertInstanceOf(java.io.IOException.class, failure.get());
        } finally {
            release.countDown();
            blocker.get(5, TimeUnit.SECONDS);
            gameplay.flushPendingWrites();
            reader.join(5_000);
        }
    }

    @Test
    void interruptedIndependentManagerDelete_doesNotRunAheadOfQueuedWrite() throws Exception {
        SaveManager gameplay = new SaveManager(root);
        SaveManager menu = new SaveManager(root);
        gameplay.writeSlot("s1", 1, Map.of("lives", 3));
        Path slot = root.resolve("s1").resolve("slot1.json");

        ThreadPoolExecutor writer = writerExecutor();
        CountDownLatch entered = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        Future<?> blocker = writer.submit(() -> {
            entered.countDown();
            release.await();
            return null;
        });
        assertTrue(entered.await(5, TimeUnit.SECONDS));

        gameplay.writeSlotAsync("s1", 1, Map.of("lives", 9));
        AtomicBoolean interrupted = new AtomicBoolean();
        Thread deleter = new Thread(() -> {
            menu.deleteSlot("s1", 1);
            interrupted.set(Thread.currentThread().isInterrupted());
        }, "save-ordering-interrupted-delete");
        deleter.start();

        try {
            awaitWriterQueueSizeAtLeast(writer, 2);
            deleter.interrupt();
            deleter.join(5_000);
            assertFalse(deleter.isAlive(), "interrupted delete must terminate");
            assertTrue(interrupted.get(), "delete must retain its interrupt after the failed wait");
            assertTrue(Files.exists(slot), "an interrupted delete must not run before the queued write");
        } finally {
            release.countDown();
            blocker.get(5, TimeUnit.SECONDS);
            gameplay.flushPendingWrites();
            deleter.join(5_000);
        }
        assertEquals(9, menu.readSlotSummary("s1", 1).payload().get("lives"));
    }

    private static ThreadPoolExecutor writerExecutor() throws ReflectiveOperationException {
        Field field = SaveManager.class.getDeclaredField("WRITER");
        field.setAccessible(true);
        return (ThreadPoolExecutor) field.get(null);
    }

    private static Thread releaseWhenOperationReachesWriter(Future<?> operation,
                                                            ThreadPoolExecutor writer,
                                                            CountDownLatch release) {
        Thread observer = new Thread(() -> {
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
            while (!operation.isDone()
                    && writer.getQueue().size() < 2
                    && System.nanoTime() < deadline) {
                Thread.onSpinWait();
            }
            release.countDown();
        }, "save-ordering-test-observer");
        observer.setDaemon(true);
        observer.start();
        return observer;
    }

    private static void awaitWriterQueueSizeAtLeast(ThreadPoolExecutor writer, int expected) {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (writer.getQueue().size() < expected && System.nanoTime() < deadline) {
            Thread.onSpinWait();
        }
        assertTrue(writer.getQueue().size() >= expected,
                "operation must be queued before the interruption is delivered");
    }
}
