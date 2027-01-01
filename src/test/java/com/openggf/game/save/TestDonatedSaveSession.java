package com.openggf.game.save;

import com.openggf.game.EmeraldRewardKind;
import com.openggf.game.GameModule;
import com.openggf.game.GameStateManager;
import com.openggf.game.ZoneKey;
import com.openggf.game.dataselect.NativeDataSelectLaunchFlow;
import com.openggf.game.session.GameplayModeContext;
import com.openggf.game.session.WorldSession;
import com.openggf.game.sonic1.Sonic1GameModule;
import com.openggf.game.sonic1.dataselect.S1SaveSnapshotProvider;
import com.openggf.game.sonic2.Sonic2GameModule;
import com.openggf.game.sonic2.dataselect.S2DataSelectProfile;
import com.openggf.game.sonic2.dataselect.S2SaveSnapshotProvider;
import com.openggf.game.sonic2.dataselect.S2SavedZone;
import com.openggf.level.LevelManager;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Verifies that donated S1 and S2 saves on the S3K data select screen
 * write into their own game save roots, round-trip correctly, and that
 * no-save sessions produce no slot files.
 */
class TestDonatedSaveSession {

    @TempDir
    Path root;

    @Test
    void sonic1SkipsWinsAcrossWrapButRevisitsLossesAndAdvancesEvenWithAllSix() {
        var stages = new Sonic1GameModule().getSpecialStageProvider();
        var state = new GameStateManager();
        state.configureSpecialStageProgress(6, 6);
        for (int i = 0; i < 6; i++) {
            assertEquals(i, stages.consumeStageIndexForEntry(state));
            if (i != 1) state.markEmeraldCollected(i);
        }
        var beforeEntry = state.capture();
        assertEquals(1, stages.consumeStageIndexForEntry(state));
        assertEquals(2, state.getCurrentSpecialStageIndex());
        state.markEmeraldCollected(1);
        assertEquals(2, stages.consumeStageIndexForEntry(state));
        assertEquals(3, state.getCurrentSpecialStageIndex());
        state.restore(beforeEntry);
        assertEquals(1, stages.consumeStageIndexForEntry(state));
    }

    @Test
    void sonic1ResumesAfterTheLostStage() throws Exception {
        checkStageAfterLoad(new Sonic1GameModule(), 2, 0);
    }

    @Test
    void sonic2RetriesTheUnwonStageAfterLoad() throws Exception {
        checkStageAfterLoad(new Sonic2GameModule(), 1, 1);
    }

    private void checkStageAfterLoad(GameModule module, int expected, int legacyExpected) throws Exception {
        var profile = module.getDataSelectHostProfile();
        String game = profile.gameCode();
        var slot = SaveSessionContext.forSlot(game, 1, new SelectedTeam("sonic", List.of()), 0, 0);
        var mode = mock(GameplayModeContext.class);
        var state = new GameStateManager();
        state.configureSpecialStageProgress(module.getSpecialStageCycleCount(), module.getChaosEmeraldCount());
        when(mode.getGameStateManager()).thenReturn(state);
        when(mode.getWorldSession()).thenReturn(new WorldSession(module, slot));
        when(mode.getLevelManager()).thenReturn(mock(LevelManager.class));
        var stages = module.getSpecialStageProvider();
        int won = stages.consumeStageIndexForEntry(state);
        stages.publishEmeraldReward(state, won, EmeraldRewardKind.CHAOS_EMERALD);
        stages.consumeStageIndexForEntry(state); // lose stage 2

        var manager = new SaveManager(root);
        slot.requestSave(SaveReason.PROGRESSION_SAVE, RuntimeSaveCapture.capture(mode, slot),
                module.getSaveSnapshotProvider(), manager);
        var summary = manager.readSlotSummary(game, 1);
        assertEquals(SaveSlotState.VALID, summary.state());
        assertTrue(profile.isPayloadValid(summary.payload()));
        assertEquals(expected, summary.payload().get("currentSpecialStageIndex"));
        state.resetSession();
        NativeDataSelectLaunchFlow.restoreProgress(mode, summary.payload());
        assertEquals(List.of(0), state.getCollectedChaosEmeraldIndices());
        assertEquals(expected, stages.consumeStageIndexForEntry(state));

        // Earlier slots stored the emeralds but no cursor. A gap matters more than the count.
        var legacy = new LinkedHashMap<>(summary.payload());
        legacy.remove("currentSpecialStageIndex");
        legacy.put("chaosEmeralds", List.of(0, 2));
        legacy.put("lives", 5);
        manager.writeSlot(game, 2, legacy);
        state.resetSession();
        NativeDataSelectLaunchFlow.restoreProgress(mode, manager.readSlotSummary(game, 2).payload());
        assertEquals(5, state.getLives());
        assertEquals(List.of(0, 2), state.getCollectedChaosEmeraldIndices());
        assertEquals(legacyExpected, state.getCurrentSpecialStageIndex());
        assertEquals(1, stages.consumeStageIndexForEntry(state));
    }

    @Test
    void donatedS1NewSlotWritesIntoS1SaveRoot() throws Exception {
        SaveManager manager = new SaveManager(root);
        SelectedTeam team = new SelectedTeam("sonic", List.of());
        SaveSessionContext session = SaveSessionContext.forSlot("s1", 1, team, 0, 0);

        S1SaveSnapshotProvider snapshot = new S1SaveSnapshotProvider();
        RuntimeSaveContext ctx = com.openggf.game.save.RuntimeSaveCapture.capture(null, session);
        session.requestSave(SaveReason.NEW_SLOT_START, ctx, snapshot, manager);

        assertTrue(Files.exists(root.resolve("s1").resolve("slot1.json")),
                "S1 save should appear under saves/s1/");
        SaveSlotSummary summary = manager.readSlotSummary("s1", 1);
        assertEquals(SaveSlotState.VALID, summary.state());
        assertEquals(0, summary.payload().get("zone"));
        assertEquals("sonic", summary.payload().get("mainCharacter"));
    }

    @Test
    void donatedS2NewSlotWritesIntoS2SaveRoot() throws Exception {
        SaveManager manager = new SaveManager(root);
        SelectedTeam team = new SelectedTeam("sonic", List.of("tails"));
        SaveSessionContext session = SaveSessionContext.forSlot("s2", 3, team, 0, 0);

        S2SaveSnapshotProvider snapshot = new S2SaveSnapshotProvider();
        RuntimeSaveContext ctx = com.openggf.game.save.RuntimeSaveCapture.capture(null, session);
        session.requestSave(SaveReason.NEW_SLOT_START, ctx, snapshot, manager);

        assertTrue(Files.exists(root.resolve("s2").resolve("slot3.json")),
                "S2 save should appear under saves/s2/");
        SaveSlotSummary summary = manager.readSlotSummary("s2", 3);
        assertEquals(SaveSlotState.VALID, summary.state());
        assertEquals(0, summary.payload().get("zone"));
        assertEquals("sonic", summary.payload().get("mainCharacter"));
        assertEquals(List.of("tails"), summary.payload().get("sidekicks"));
    }

    @Test
    void donatedS1NoSaveDoesNotWriteAnySlotFile() throws Exception {
        SaveManager manager = new SaveManager(root);
        SelectedTeam team = new SelectedTeam("sonic", List.of());
        SaveSessionContext session = SaveSessionContext.noSave("s1", team, 0, 0);

        S1SaveSnapshotProvider snapshot = new S1SaveSnapshotProvider();
        RuntimeSaveContext ctx = com.openggf.game.save.RuntimeSaveCapture.capture(null, session);
        session.requestSave(SaveReason.NEW_SLOT_START, ctx, snapshot, manager);

        assertFalse(Files.exists(root.resolve("s1")),
                "No-save session should not create any save directory");
    }

    @Test
    void donatedS2NoSaveDoesNotWriteAnySlotFile() throws Exception {
        SaveManager manager = new SaveManager(root);
        SelectedTeam team = new SelectedTeam("sonic", List.of("tails"));
        SaveSessionContext session = SaveSessionContext.noSave("s2", team, 0, 0);

        S2SaveSnapshotProvider snapshot = new S2SaveSnapshotProvider();
        RuntimeSaveContext ctx = com.openggf.game.save.RuntimeSaveCapture.capture(null, session);
        session.requestSave(SaveReason.NEW_SLOT_START, ctx, snapshot, manager);

        assertFalse(Files.exists(root.resolve("s2")),
                "No-save session should not create any save directory");
    }

    @Test
    void donatedS1LoadSlotPreservesHostPayload() throws Exception {
        SaveManager manager = new SaveManager(root);
        SelectedTeam team = new SelectedTeam("sonic", List.of());

        // Write an initial save
        Map<String, Object> initialPayload = Map.of(
                "zone", 3, "act", 0,
                "mainCharacter", "sonic", "sidekicks", List.of(),
                "lives", 5, "chaosEmeralds", List.of(0, 1, 2, 3), "clear", false,
                "progressCode", 4, "clearState", 0);
        manager.writeSlot("s1", 2, initialPayload);

        // Read it back and verify the payload survived
        SaveSlotSummary summary = manager.readSlotSummary("s1", 2);
        assertEquals(SaveSlotState.VALID, summary.state());
        assertEquals(3, summary.payload().get("zone"));
        assertEquals(5, summary.payload().get("lives"));
        assertEquals(List.of(0, 1, 2, 3), summary.payload().get("chaosEmeralds"));
    }

    @Test
    void donatedS2ClearRestartPreservesHostPayload() throws Exception {
        SaveManager manager = new SaveManager(root);

        // Write a clear save
        Map<String, Object> clearPayload = Map.of(
                "zone", 10, "act", 0,
                "mainCharacter", "sonic", "sidekicks", List.of("tails"),
                "lives", 7, "chaosEmeralds", List.of(0, 1, 2, 3, 4, 5, 6), "clear", true,
                "progressCode", 11, "clearState", 1);
        manager.writeSlot("s2", 1, clearPayload);

        SaveSlotSummary summary = manager.readSlotSummary("s2", 1);
        assertEquals(SaveSlotState.VALID, summary.state());
        assertEquals(true, summary.payload().get("clear"));
        assertEquals(1, summary.payload().get("clearState"));
        assertEquals(List.of(0, 1, 2, 3, 4, 5, 6), summary.payload().get("chaosEmeralds"));
    }

    @Test
    void s1SnapshotProvider_capturesExpectedFields() {
        SelectedTeam team = new SelectedTeam("knuckles", List.of());
        SaveSessionContext session = SaveSessionContext.forSlot("s1", 1, team, 2, 0);
        RuntimeSaveContext ctx = com.openggf.game.save.RuntimeSaveCapture.capture(null, session);

        Map<String, Object> payload = new S1SaveSnapshotProvider().capture(
                SaveReason.NEW_SLOT_START, ctx);

        assertEquals(2, payload.get("zone"));
        assertEquals(0, payload.get("act"));
        assertEquals("knuckles", payload.get("mainCharacter"));
        assertEquals(3, payload.get("lives")); // default
        assertEquals(List.of(), payload.get("chaosEmeralds")); // default
        assertFalse(payload.containsKey("emeraldCount"));
        assertEquals(false, payload.get("clear"));
        assertEquals(3, payload.get("progressCode")); // zone + 1
    }

    @Test
    void s2SnapshotProvider_capturesExpectedFields() {
        SelectedTeam team = new SelectedTeam("sonic", List.of("tails"));
        SaveSessionContext session = SaveSessionContext.forSlot("s2", 5, team, 4, 1);
        RuntimeSaveContext ctx = com.openggf.game.save.RuntimeSaveCapture.capture(null, session);

        Map<String, Object> payload = new S2SaveSnapshotProvider().capture(
                SaveReason.NEW_SLOT_START, ctx);

        assertEquals(4, payload.get("zone"));
        assertEquals(1, payload.get("act"));
        assertEquals("sonic", payload.get("mainCharacter"));
        assertEquals(List.of("tails"), payload.get("sidekicks"));
        assertEquals(3, payload.get("lives")); // default
        assertEquals(List.of(), payload.get("chaosEmeralds")); // default
        assertFalse(payload.containsKey("emeraldCount"));
        assertEquals(5, payload.get("progressCode")); // zone + 1
        assertFalse(payload.containsKey(S2SavedZone.FIELD),
                "stock snapshot shape remains byte-compatible with historical payloads");
    }

    @Test
    void taggedModZoneRoundTripsThroughSaveEnvelopeWithoutSyntheticNumericZone() throws Exception {
        SaveManager manager = new SaveManager(root);
        Map<String, Object> payload = new java.util.LinkedHashMap<>();
        S2SavedZone.write(payload, ZoneKey.mod("owner-b", "zone"));
        payload.put("act", 0);
        payload.put("mainCharacter", "sonic");
        payload.put("sidekicks", List.of());
        payload.put("lives", 3);
        payload.put("chaosEmeralds", List.of());
        payload.put("clear", false);
        payload.put("progressCode", 1);
        payload.put("clearState", 0);
        manager.writeSlot("s2", 6, payload);

        SaveSlotSummary summary = manager.readSlotSummary("s2", 6, new S2DataSelectProfile());
        assertEquals(SaveSlotState.VALID, summary.state());
        assertFalse(summary.payload().containsKey("zone"));
        assertEquals(ZoneKey.mod("owner-b", "zone"),
                S2SavedZone.read(summary.payload()).zoneKey());
    }

    @Test
    void missingModAndLegacySyntheticSlotsRemainValidOnDiskButControllerFallsBackToZoneZero()
            throws Exception {
        SaveManager manager = new SaveManager(root);
        java.util.LinkedHashMap<String, Object> missing = baseS2Payload();
        S2SavedZone.write(missing, ZoneKey.mod("disabled-owner", "zone"));
        manager.writeSlot("s2", 1, missing);
        java.util.LinkedHashMap<String, Object> numeric = baseS2Payload();
        numeric.put("zone", 11);
        manager.writeSlot("s2", 2, numeric);

        List<com.openggf.game.sonic2.dataselect.S2SaveFinding> findings = new java.util.ArrayList<>();
        S2DataSelectProfile profile = new S2DataSelectProfile(
                com.openggf.game.sonic2.Sonic2ZoneRegistry::new, findings::add);
        SaveSlotSummary missingSummary = manager.readSlotSummary("s2", 1, profile);
        SaveSlotSummary numericSummary = manager.readSlotSummary("s2", 2, profile);
        assertEquals(SaveSlotState.VALID, missingSummary.state());
        assertEquals(SaveSlotState.VALID, numericSummary.state());
        assertTrue(Files.exists(root.resolve("s2/slot1.json")));
        assertTrue(Files.exists(root.resolve("s2/slot2.json")));

        var controller = new com.openggf.game.dataselect.DataSelectSessionController(profile);
        controller.loadAvailableTeams(null);
        controller.loadSlotSummaries(List.of(missingSummary, numericSummary));
        controller.menuModel().setSelectedRow(1);
        assertEquals(0, controller.confirmSelection().zone());
        controller.menuModel().setSelectedRow(2);
        assertEquals(0, controller.confirmSelection().zone());
        assertEquals(List.of("S2_MOD_ZONE_MISSING", "S2_LEGACY_ZONE_OUT_OF_RANGE"),
                findings.stream().map(com.openggf.game.sonic2.dataselect.S2SaveFinding::code).toList());
    }

    @Test
    void missingZoneFallbackCannotOverwriteTheOriginalSlot() throws Exception {
        var manager = new SaveManager(root);
        for (var module : List.<com.openggf.game.GameModule>of(
                new com.openggf.game.sonic2.Sonic2GameModule(),
                new com.openggf.game.sonic3k.Sonic3kGameModule())) {
            var profile = module.getDataSelectHostProfile();
            var payload = baseS2Payload();
            S2SavedZone.write(payload, ZoneKey.mod("disabled-owner", "zone"));
            manager.writeSlot(profile.gameCode(), 1, payload);
            var controller = new com.openggf.game.dataselect.DataSelectSessionController(profile);
            controller.loadAvailableTeams(null);
            controller.loadSlotSummaries(List.of(manager.readSlotSummary(profile.gameCode(), 1)));
            controller.menuModel().setSelectedRow(1);
            var action = controller.confirmSelection();
            assertEquals(com.openggf.game.dataselect.DataSelectActionType.LOAD_SLOT, action.type());
            assertEquals(0, action.zone());
            var context = com.openggf.game.dataselect.NativeDataSelectLaunchFlow.saveContext(module, action, payload);
            assertTrue(context.activeSlot().isEmpty());
            context.requestSave(SaveReason.EXISTING_SLOT_LOAD, RuntimeSaveContext.forNewGame(context),
                    module.getSaveSnapshotProvider(), manager);
            assertEquals(payload, manager.readSlotSummary(profile.gameCode(), 1).payload());
        }
    }

    private static java.util.LinkedHashMap<String, Object> baseS2Payload() {
        java.util.LinkedHashMap<String, Object> payload = new java.util.LinkedHashMap<>();
        payload.put("act", 0);
        payload.put("mainCharacter", "sonic");
        payload.put("sidekicks", List.of());
        payload.put("lives", 3);
        payload.put("chaosEmeralds", List.of());
        payload.put("clear", false);
        payload.put("progressCode", 1);
        payload.put("clearState", 0);
        return payload;
    }
}
