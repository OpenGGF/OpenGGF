package com.openggf.tools;

import com.openggf.control.InputActionMasks;
import com.openggf.debug.playback.Bk2FrameInput;
import com.openggf.game.GameMode;
import com.openggf.game.GameServices;
import com.openggf.game.dataselect.AbstractDataSelectProvider;
import com.openggf.game.dataselect.DataSelectActionType;
import com.openggf.game.save.SaveManager;
import com.openggf.game.save.SavePaths;
import com.openggf.game.save.SaveReason;
import com.openggf.game.save.SaveSlotState;
import com.openggf.game.save.SaveSlotSummary;
import com.openggf.configuration.SonicConfiguration;
import com.openggf.game.save.SessionSaveRequests;
import com.openggf.game.session.SessionManager;
import com.openggf.game.sonic3k.S3kEmeraldProgression;
import com.openggf.game.sonic3k.S3kFullSaveGame;
import com.openggf.game.sonic3k.constants.Sonic3kObjectIds;
import com.openggf.game.sonic3k.constants.Sonic3kZoneIds;
import com.openggf.game.sonic3k.objects.Sonic3kSSEntryRingObjectInstance;
import com.openggf.game.sonic3k.specialstage.Sonic3kSpecialStageGrid;
import com.openggf.game.sonic3k.specialstage.Sonic3kSpecialStageProvider;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.Isolated;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.nio.file.Path;
import java.util.List;

import static com.openggf.game.dataselect.DataSelectActionType.*;
import static com.openggf.game.sonic3k.specialstage.Sonic3kSpecialStageConstants.*;
import static org.junit.jupiter.api.Assertions.*;

@Isolated
@RequiresRom(SonicGame.SONIC_3K)
class TestS3kSpecialStageSave {
    private static final GameplayCaptureSession.Settings SETTINGS = new GameplayCaptureSession.Settings(
            320, "sonic", "", "off", null, null, null);
    private static final Bk2FrameInput UP = new Bk2FrameInput(0, AbstractPlayableSprite.INPUT_UP, 0, false, "up");
    private final String previousRoot = System.getProperty(SavePaths.ROOT_PROPERTY);
    @TempDir Path saves;

    @AfterEach
    void restoreRoot() {
        SessionSaveRequests.flushPendingSaves();
        if (previousRoot == null) System.clearProperty(SavePaths.ROOT_PROPERTY);
        else System.setProperty(SavePaths.ROOT_PROPERTY, previousRoot);
    }

    @ParameterizedTest
    @CsvSource({"true, true, 99, 99", "true, false, 1, 2", "false, true, 99, 100"})
    void specialStageSavesAtResultsEntryAndLeavesTheSlotLifeByteAlone(
            boolean saving, boolean clear, int startingContinues, int expectedContinues) throws Exception {
        System.setProperty(SavePaths.ROOT_PROPERTY, saves.toString());
        var slots = new SaveManager(saves);
        SaveSlotSummary entry;
        try (var session = new GameplayCaptureSession(SETTINGS)) {
            launch(session, saving ? NEW_SLOT_START : NO_SAVE_START);
            var state = GameServices.gameState();
            state.addLife();
            state.addLife();
            state.addContinue();
            session.loop().requestSaveForCurrentSession(SaveReason.LIVES_CONTINUES_SAVE);
            var before = slots.readSlotSummary("s3k", 1);
            assertEquals(5, state.getLives());
            assertEquals(1, state.getContinues());
            if (saving) {
                assertEquals(5, before.payload().get("lives"));
                assertEquals(1, before.payload().get("continues"));
            } else assertEquals(SaveSlotState.EMPTY, before.state());

            for (int i = 1; i < startingContinues; i++) state.addContinue();
            playSpecialStage(session, clear);
            assertEquals(6, state.getLives());
            assertEquals(startingContinues + 1, state.getContinues());
            assertEquals(clear, state.hasEmerald(0));
            assertEquals(before, slots.readSlotSummary("s3k", 1));
            awaitMode(session, GameMode.SPECIAL_STAGE_RESULTS);
            entry = slots.readSlotSummary("s3k", 1);
            assertEquals(6, state.getLives());
            assertEquals(expectedContinues, state.getContinues());

            // Make a second write on the return load observable.
            state.addLife();
            state.addContinue();
            awaitMode(session, GameMode.LEVEL);
            for (int i = 0; i < 120; i++) session.step(null);
        }
        var returned = slots.readSlotSummary("s3k", 1);
        if (!saving) {
            assertEquals(SaveSlotState.EMPTY, entry.state());
            assertEquals(entry, returned);
            return;
        }
        try (var session = new GameplayCaptureSession(SETTINGS)) {
            launch(session, LOAD_SLOT);
            var restored = GameServices.gameState();
            assertAll(
                    () -> assertEquals(5, entry.payload().get("lives")),
                    () -> assertEquals(expectedContinues, entry.payload().get("continues")),
                    () -> assertEquals(1, entry.payload().get("currentSpecialStageIndex")),
                    () -> assertEquals(entry, returned, "return must not write later awards"),
                    () -> assertEquals(5, restored.getLives()),
                    () -> assertEquals(expectedContinues, restored.getContinues()),
                    () -> assertEquals(1, restored.getCurrentSpecialStageIndex()),
                    () -> assertEquals(clear, restored.hasEmerald(0)));
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void fallingCrystalUsesTheSameSaveGatesAsResults(boolean saving) throws Exception {
        System.setProperty(SavePaths.ROOT_PROPERTY, saves.toString());
        var slots = new SaveManager(saves);
        try (var session = new GameplayCaptureSession(SETTINGS)) {
            launch(session, saving ? NEW_SLOT_START : NO_SAVE_START);
            var state = GameServices.gameState();
            state.addLife();
            // Keep the last full save distinct from the current act. The crystal
            // writes emerald progress while the saved destination remains HCZ.
            S3kFullSaveGame.complete(GameServices.level().getObjectManager().getObjectServices());
            var before = slots.readSlotSummary("s3k", 1);
            if (saving) {
                assertEquals(4, before.payload().get("lives"));
                assertEquals(Sonic3kZoneIds.ZONE_HCZ, before.payload().get("zone"));
            }
            state.addLife();
            for (int i = 0; i < 100; i++) state.addContinue();
            S3kEmeraldProgression.restore(state, List.of(1, 0, 0, 0, 0, 0, 0), false);

            // The high subtype bit sends the giant ring's ordinary flash to $1701.
            var player = GameServices.sprites().getMainPlayable();
            var ring = new ObjectSpawn(player.getCentreX(), player.getCentreY(),
                    Sonic3kObjectIds.SS_ENTRY_RING, 0x81, 0, false, player.getCentreY(), -1);
            GameServices.level().getObjectManager().createDynamicObject(() -> new Sonic3kSSEntryRingObjectInstance(ring));
            for (int i = 0; i < 1800 && state.getS3kEmeraldStates().getFirst() == 1; i++) session.step(null);
            assertEquals(Sonic3kZoneIds.ZONE_DEZ_BOSS_SS_ARENA, GameServices.level().getCurrentZone());
            assertEquals(1, GameServices.level().getCurrentAct());
            assertEquals(2, state.getS3kEmeraldStates().getFirst(), "the first falling crystal converted");
            SessionSaveRequests.flushPendingSaves();
            var after = slots.readSlotSummary("s3k", 1);
            if (!saving) {
                assertEquals(100, state.getContinues());
                assertEquals(SaveSlotState.EMPTY, after.state());
                return;
            }
            var prior = before.payload();
            var saved = after.payload();
            assertAll(
                    () -> assertEquals(prior.get("zone"), saved.get("zone")),
                    () -> assertEquals(prior.get("act"), saved.get("act")),
                    () -> assertEquals(prior.get("progressCode"), saved.get("progressCode")),
                    () -> assertEquals(4, saved.get("lives")),
                    () -> assertEquals(5, state.getLives()),
                    () -> assertEquals(99, state.getContinues()),
                    () -> assertEquals(99, saved.get("continues")),
                    () -> assertEquals(2, saved.get("collectedSpecialRings")),
                    () -> assertEquals(state.getS3kEmeraldStates(), saved.get("emeraldStates")));

            // Game Over and Continue update both counters without replacing the last destination.
            state.addLife();
            session.loop().requestSaveForCurrentSession(SaveReason.LIVES_CONTINUES_SAVE);
            var counters = new java.util.LinkedHashMap<>(saved);
            counters.put("lives", 6);
            assertEquals(counters, slots.readSlotSummary("s3k", 1).payload());
        }
    }

    @ParameterizedTest
    @CsvSource({"23,0,1", "23,1,0", "12,1,2", "12,3,3"})
    void sonicEndingSaveUsesTheSourceActAndEmeraldTier(int zone, int emerald, int grade) throws Exception {
        System.setProperty(SavePaths.ROOT_PROPERTY, saves.toString());
        var slots = new SaveManager(saves);
        try (var session = new GameplayCaptureSession(SETTINGS)) {
            launch(session, NEW_SLOT_START);
            GameServices.level().loadZoneAndAct(zone, 0);
            S3kEmeraldProgression.restore(GameServices.gameState(),
                    java.util.Collections.nCopies(7, emerald), emerald == 3);
            S3kFullSaveGame.complete(GameServices.level().getObjectManager().getObjectServices());
            SessionSaveRequests.flushPendingSaves();
            var payload = slots.readSlotSummary("s3k", 1).payload();
            assertEquals(grade > 0, payload.get("clear"));
            assertEquals(grade, payload.get("clearState"));
            if (grade > 0) assertEquals(zone == Sonic3kZoneIds.ZONE_DEZ_BOSS_SS_ARENA ? 13 : 14, payload.get("progressCode"));
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"tails", "knuckles"})
    void heroesSaveWithSonicAsCompanionResumesFlightBeforeAwardingTheClear(String main) throws Exception {
        System.setProperty(SavePaths.ROOT_PROPERTY, saves.toString());
        var slots = new SaveManager(saves);
        try (var session = new GameplayCaptureSession(SETTINGS)) {
            launch(session, NEW_SLOT_START);
        }
        var team = new java.util.LinkedHashMap<>(slots.readSlotSummary("s3k", 1).payload());
        team.put("mainCharacter", main);
        team.put("sidekicks", List.of("sonic"));
        team.put("zone", Sonic3kZoneIds.ZONE_MGZ);
        team.put("progressCode", 3);
        slots.writeSlot("s3k", 1, team);
        try (var session = new GameplayCaptureSession(SETTINGS)) {
            GameServices.configuration().setSessionOverride(SonicConfiguration.HEROES_MODE, true);
            launch(session, LOAD_SLOT);
            GameServices.level().loadZoneAndAct(Sonic3kZoneIds.ZONE_DEZ_BOSS_SS_ARENA, 0);
            S3kEmeraldProgression.restore(GameServices.gameState(), java.util.Collections.nCopies(7, 3), true);
            assertTrue(S3kFullSaveGame.completeDeathEgg(GameServices.level().getObjectManager().getObjectServices()));
            SessionSaveRequests.flushPendingSaves();
            var saved = slots.readSlotSummary("s3k", 1).payload();
            assertEquals(main, saved.get("mainCharacter"));
            assertEquals(List.of("sonic"), saved.get("sidekicks"));
            assertEquals(0, saved.get("clearState"));
            assertEquals(false, saved.get("clear"));
        }
        try (var session = new GameplayCaptureSession(SETTINGS)) {
            GameServices.configuration().setSessionOverride(SonicConfiguration.HEROES_MODE, true);
            launch(session, LOAD_SLOT);
            assertEquals(Sonic3kZoneIds.ZONE_DDZ, GameServices.level().getCurrentZone());
            assertEquals(main, session.player().characterKey().persisted());
            assertEquals(2, SessionManager.getCurrentGameplayMode().getHeroesMode().team().size());
            S3kFullSaveGame.complete(GameServices.level().getObjectManager().getObjectServices());
            SessionSaveRequests.flushPendingSaves();
            assertEquals(3, slots.readSlotSummary("s3k", 1).payload().get("clearState"));
        }
    }

    // SaveGame (sonic3k.asm:15899-15905) protects a higher completion code.
    // Equal codes must still let a replay with seven emeralds unlock Doomsday.
    @ParameterizedTest
    @CsvSource({"14,2,2", "13,1,0"})
    void replayAtDeathEggComparesTheSavedEndingBeforeWriting(int code, int grade, int expectedGrade) throws Exception {
        System.setProperty(SavePaths.ROOT_PROPERTY, saves.toString());
        var slots = new SaveManager(saves);
        try (var session = new GameplayCaptureSession(SETTINGS)) {
            launch(session, NEW_SLOT_START);
        }
        var completed = new java.util.LinkedHashMap<>(slots.readSlotSummary("s3k", 1).payload());
        completed.put("clear", true);
        completed.put("clearState", grade);
        completed.put("progressCode", code);
        completed.put("zone", Sonic3kZoneIds.ZONE_DDZ);
        completed.put("chaosEmeralds", List.of(0, 1, 2, 3, 4, 5, 6));
        completed.put("emeraldStates", java.util.Collections.nCopies(7, 1));
        slots.writeSlot("s3k", 1, completed);
        try (var session = new GameplayCaptureSession(SETTINGS)) {
            launch(session, CLEAR_RESTART);
            var loaded = slots.readSlotSummary("s3k", 1).payload();
            GameServices.level().loadZoneAndAct(Sonic3kZoneIds.ZONE_DEZ_BOSS_SS_ARENA, 0);
            GameServices.gameState().addLife();
            S3kFullSaveGame.complete(GameServices.level().getObjectManager().getObjectServices());
            SessionSaveRequests.flushPendingSaves();
            var replayed = slots.readSlotSummary("s3k", 1).payload();
            assertAll(
                    () -> assertEquals(code, loaded.get("progressCode")),
                    () -> assertEquals(grade, loaded.get("clearState")),
                    () -> assertEquals(14, replayed.get("progressCode")),
                    () -> assertEquals(expectedGrade, replayed.get("clearState")),
                    () -> assertEquals(expectedGrade != 0, replayed.get("clear")),
                    () -> assertEquals(4, replayed.get("lives")));
        }
    }

    private static void playSpecialStage(GameplayCaptureSession session, boolean clear) {
        session.loop().enterSpecialStage();
        awaitMode(session, GameMode.SPECIAL_STAGE);
        var stage = assertInstanceOf(Sonic3kSpecialStageProvider.class, session.loop().getActiveSpecialStageProvider())
                .getManager();
        for (int i = 0; i < 180 && !stage.pacingState().interactive(); i++) session.step(UP);
        assertTrue(stage.pacingState().interactive());
        // Exercise both award thresholds and the actual emerald or failure collision.
        int lastCell = clear ? CELL_CHAOS_EMERALD : CELL_RED;
        for (int cell = 0; cell <= 100; cell++) {
            int x = (cell & 31) << 8, y = (cell >>> 5) << 8;
            stage.getPlayer().initialize(0x8000, x, y, false); // Advance into the cell's aligned edge.
            stage.getGrid().setCellByIndex(Sonic3kSpecialStageGrid.positionToIndex(x, y),
                    cell == 100 ? lastCell : CELL_RING);
            session.step(UP);
        }
        assertEquals(100, stage.getRingsCollected());
        assertEquals(clear, stage.hasEmeraldCollected());
        assertEquals(GameMode.SPECIAL_STAGE, session.loop().getCurrentGameMode());
    }

    private static void launch(GameplayCaptureSession session, DataSelectActionType action) throws Exception {
        session.startAtTitle();
        session.boot(RomTestUtils.ensureSonic3kRomAvailable().toPath(), 0, 0, SETTINGS);
        var loop = session.loop();
        var menu = assertInstanceOf(AbstractDataSelectProvider.class, loop.getDataSelectProvider());
        menu.initialize();
        loop.setGameMode(GameMode.DATA_SELECT);
        try (var input = MutatorGameplayCaptureTool.PresentationInput.install(loop)) {
            for (int i = 0; i < 60; i++) session.stepPresentation(null, input);
            if (action != NO_SAVE_START) {
                session.stepPresentation(new Bk2FrameInput(0, AbstractPlayableSprite.INPUT_RIGHT, 0, false, "slot 1"), input);
                session.stepPresentation(null, input);
            }
            if (action == CLEAR_RESTART) {
                for (int i = 0; i < 40; i++) session.stepPresentation(null, input);
                session.stepPresentation(UP, input);
                session.stepPresentation(null, input);
            }
            assertEquals(action, menu.getSessionController().confirmSelection().type());
            session.stepPresentation(new Bk2FrameInput(0, 0, InputActionMasks.ACTION_A, false, "start"), input);
            for (int i = 0; i < 600 && loop.getCurrentGameMode() != GameMode.LEVEL; i++)
                session.stepPresentation(null, input);
        }
        assertEquals(GameMode.LEVEL, loop.getCurrentGameMode());
        var slot = SessionManager.getCurrentWorldSession().getSaveSessionContext().activeSlot();
        assertEquals(action == NO_SAVE_START ? 0 : 1, slot.orElse(0));
        for (int i = 0; i < 180; i++) session.step(null);
        assertEquals(GameMode.LEVEL, loop.getCurrentGameMode());
    }

    private static void awaitMode(GameplayCaptureSession session, GameMode mode) {
        for (int i = 0; i < 2400 && session.loop().getCurrentGameMode() != mode; i++) session.step(null);
        assertEquals(mode, session.loop().getCurrentGameMode());
    }
}
