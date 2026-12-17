package com.openggf.game.save;

import com.openggf.game.GameModule;
import com.openggf.game.dataselect.DataSelectAction;
import com.openggf.game.dataselect.DataSelectActionType;
import com.openggf.game.dataselect.NativeDataSelectLaunchFlow;
import com.openggf.game.session.SessionManager;
import com.openggf.game.session.WorldSession;
import com.openggf.game.sonic2.dataselect.S2DataSelectProfile;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class TestSessionSaveRequests {
    @TempDir
    Path root;

    @Test
    void rootChangeDrainsOldWritesAndShutdownFlushDrainsCurrentWrites() throws Exception {
        String previousRoot = System.getProperty(SavePaths.ROOT_PROPERTY);
        SessionSaveRequests.flushPendingSaves();
        Path first = root.resolve("first");
        Path second = root.resolve("second");
        WorldSession world = mock(WorldSession.class);
        GameModule module = mock(GameModule.class);
        AtomicInteger progress = new AtomicInteger();
        when(world.getGameModule()).thenReturn(module);
        when(world.getSaveSessionContext()).thenReturn(SaveSessionContext.forSlot(
                "s3k", 1, new SelectedTeam("sonic", List.of("tails")), 0, 0));
        when(module.getSaveSnapshotProvider()).thenReturn(
                (reason, runtime) -> Map.of("progress", progress.get()));

        try (MockedStatic<SessionManager> sessions = mockStatic(SessionManager.class)) {
            sessions.when(SessionManager::getCurrentWorldSession).thenReturn(world);
            System.setProperty(SavePaths.ROOT_PROPERTY, first.toString());
            for (int value = 1; value <= 20; value++) {
                progress.set(value);
                SessionSaveRequests.requestCurrentSessionSave(SaveReason.PROGRESSION_SAVE);
            }
            System.setProperty(SavePaths.ROOT_PROPERTY, second.toString());
            progress.set(21);
            SessionSaveRequests.requestCurrentSessionSave(SaveReason.PROGRESSION_SAVE);

            // Read through another manager: it cannot implicitly flush the old
            // owner's futures. Switching roots must already have drained them.
            assertTrue(Files.exists(first.resolve("s3k/slot1.json")));
            assertEquals(20, new SaveManager(first).readSlotSummary("s3k", 1)
                    .payload().get("progress"));

            progress.set(22);
            SessionSaveRequests.requestCurrentSessionSave(SaveReason.PROGRESSION_SAVE);
            SessionSaveRequests.flushPendingSaves();

            assertEquals(22, new SaveManager(second).readSlotSummary("s3k", 1)
                    .payload().get("progress"));
            assertEquals(20, new SaveManager(first).readSlotSummary("s3k", 1)
                    .payload().get("progress"));
        } finally {
            SessionSaveRequests.flushPendingSaves();
            restoreRoot(previousRoot);
        }
    }

    @ParameterizedTest
    @EnumSource(value = SaveReason.class, names = {
            "NEW_SLOT_START", "EXISTING_SLOT_LOAD", "CLEAR_RESTART_COMMIT"})
    void menuCommitIsImmediatelyDurableAndCannotBeOverwrittenByQueuedProgression(
            SaveReason reason) throws Exception {
        String previousRoot = System.getProperty(SavePaths.ROOT_PROPERTY);
        SessionSaveRequests.flushPendingSaves();
        WorldSession world = mock(WorldSession.class);
        GameModule module = mock(GameModule.class);
        AtomicInteger progress = new AtomicInteger();
        when(world.getGameModule()).thenReturn(module);
        when(world.getSaveSessionContext()).thenReturn(SaveSessionContext.forSlot(
                "s3k", 1, new SelectedTeam("sonic", List.of()), 0, 0));
        when(module.getSaveSnapshotProvider()).thenReturn(
                (requested, runtime) -> Map.of("progress", progress.get()));

        try (MockedStatic<SessionManager> sessions = mockStatic(SessionManager.class)) {
            sessions.when(SessionManager::getCurrentWorldSession).thenReturn(world);
            System.setProperty(SavePaths.ROOT_PROPERTY, root.toString());
            for (int value = 1; value <= 20; value++) {
                progress.set(value);
                SessionSaveRequests.requestCurrentSessionSave(SaveReason.PROGRESSION_SAVE);
            }
            progress.set(21);

            SessionSaveRequests.requestCurrentSessionSave(reason);

            // A fresh reader cannot flush the session writer's queue: the
            // menu commit itself must have made the latest state durable.
            assertEquals(21, new SaveManager(root).readSlotSummary("s3k", 1)
                    .payload().get("progress"));
            SessionSaveRequests.flushPendingSaves();
            assertEquals(21, new SaveManager(root).readSlotSummary("s3k", 1)
                    .payload().get("progress"));
        } finally {
            SessionSaveRequests.flushPendingSaves();
            restoreRoot(previousRoot);
        }
    }

    @Test
    void absentSessionDoesNotCreateFilesInChangedRoot() {
        String previousRoot = System.getProperty(SavePaths.ROOT_PROPERTY);
        Path unused = root.resolve("unused");
        try (MockedStatic<SessionManager> sessions = mockStatic(SessionManager.class)) {
            System.setProperty(SavePaths.ROOT_PROPERTY, unused.toString());
            SessionSaveRequests.requestCurrentSessionSave(SaveReason.PROGRESSION_SAVE);
            SessionSaveRequests.flushPendingSaves();
            assertFalse(Files.exists(unused));
        } finally {
            restoreRoot(previousRoot);
        }
    }

    @ParameterizedTest
    @EnumSource(value = DataSelectActionType.class, names = {"LOAD_SLOT", "CLEAR_RESTART"})
    void inaccessibleSlotStopsLaunchBeforeItCanAcquireWriteAccess(DataSelectActionType type)
            throws Exception {
        var saves = new SaveManager(root);
        saves.writeSlot("s2", 1, Map.of("lives", 9, "clear", type == DataSelectActionType.CLEAR_RESTART));
        assertTrue(saves.readSlotSummary("s2", 1).isLoadable());

        // The menu could read this slot. At launch, opening the same path
        // fails. A directory makes that deterministic even when run as root.
        Path file = root.resolve("s2/slot1.json");
        Path held = Files.move(file, file.resolveSibling("held.json"));
        Files.createDirectory(file);
        assertEquals(SaveSlotState.UNAVAILABLE, saves.readSlotSummary("s2", 1).state());
        assertLaunchRejected(type);
        Files.delete(file);
        Files.move(held, file);
        assertEquals(9, saves.readSlotSummary("s2", 1).payload().get("lives"));
    }

    @ParameterizedTest
    @EnumSource(value = DataSelectActionType.class, names = {"LOAD_SLOT", "CLEAR_RESTART"})
    void hashWarningOrMissingSlotStopsLaunch(DataSelectActionType type) throws Exception {
        var saves = new SaveManager(root);
        saves.writeSlot("s2", 1, Map.of("lives", 9, "clear", type == DataSelectActionType.CLEAR_RESTART));
        Path file = root.resolve("s2/slot1.json");
        Files.writeString(file, Files.readString(file).replace("\"lives\":9", "\"lives\":8"));
        assertEquals(SaveSlotState.HASH_WARNING, saves.readSlotSummary("s2", 1).state());
        byte[] tampered = Files.readAllBytes(file);
        assertLaunchRejected(type);
        assertTrue(java.util.Arrays.equals(tampered, Files.readAllBytes(file)));

        Files.delete(file);
        assertLaunchRejected(type);
        assertFalse(Files.exists(file));
    }

    @Test
    void newGameCannotReplaceASlotThatWasFilledAfterMenuSelection() throws Exception {
        var saves = new SaveManager(root);
        assertEquals(SaveSlotState.EMPTY, saves.readSlotSummary("s2", 1).state());
        saves.writeSlot("s2", 1, Map.of("lives", 9));
        assertLaunchRejected(DataSelectActionType.NEW_SLOT_START);
        assertEquals(9, saves.readSlotSummary("s2", 1).payload().get("lives"));
    }

    @Test
    void newerProgressCannotBeOverwrittenByThePreviousContinueDestination() throws Exception {
        var saves = new SaveManager(root);
        // Continue was offered for zone 0, act 0. A second writer advanced
        // the same team while the menu was open. Both saves have valid hashes.
        Map<String, Object> newer = Map.of("zone", 1, "act", 1, "mainCharacter", "sonic",
                "sidekicks", List.of(), "lives", 13, "clear", false);
        assertTrue(new S2DataSelectProfile().isPayloadValid(newer));
        saves.writeSlot("s2", 1, newer);
        assertTrue(saves.readSlotSummary("s2", 1).isLoadable());
        assertLaunchRejected(DataSelectActionType.LOAD_SLOT);
        assertLaunchRejected(DataSelectActionType.CLEAR_RESTART);
        assertEquals(newer, saves.readSlotSummary("s2", 1).payload());
    }

    private void assertLaunchRejected(DataSelectActionType type) {
        String previousRoot = System.getProperty(SavePaths.ROOT_PROPERTY);
        var module = mock(GameModule.class);
        when(module.getGameCode()).thenReturn("s2");
        when(module.getDataSelectHostProfile()).thenReturn(new S2DataSelectProfile());
        var host = mock(NativeDataSelectLaunchFlow.Host.class);
        var action = new DataSelectAction(type, 1, 0, 0, new SelectedTeam("sonic", List.of()));
        try (MockedStatic<SessionManager> sessions = mockStatic(SessionManager.class)) {
            sessions.when(SessionManager::requireCurrentGameModule).thenReturn(module);
            System.setProperty(SavePaths.ROOT_PROPERTY, root.toString());
            assertThrows(IllegalStateException.class,
                    () -> NativeDataSelectLaunchFlow.launch(action, null, null, host));
            verifyNoInteractions(host);
        } finally {
            restoreRoot(previousRoot);
        }
    }

    private static void restoreRoot(String previous) {
        if (previous == null) {
            System.clearProperty(SavePaths.ROOT_PROPERTY);
        } else {
            System.setProperty(SavePaths.ROOT_PROPERTY, previous);
        }
    }
}
