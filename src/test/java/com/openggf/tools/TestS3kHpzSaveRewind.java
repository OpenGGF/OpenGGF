package com.openggf.tools;

import com.openggf.control.InputActionMasks;
import com.openggf.debug.playback.Bk2FrameInput;
import com.openggf.debug.playback.Bk2MovieLoader;
import com.openggf.game.CrossGameFeatureProvider;
import com.openggf.game.GameMode;
import com.openggf.game.GameServices;
import com.openggf.game.dataselect.AbstractDataSelectProvider;
import com.openggf.game.dataselect.DataSelectActionType;
import com.openggf.game.dataselect.DataSelectDestination;
import com.openggf.game.rewind.CompositeSnapshot;
import com.openggf.game.rewind.RewindSnapshotDiff;
import com.openggf.game.save.SaveManager;
import com.openggf.game.save.SavePaths;
import com.openggf.game.save.SelectedTeam;
import com.openggf.game.save.SessionSaveRequests;
import com.openggf.game.session.SessionManager;
import com.openggf.game.sonic3k.constants.Sonic3kZoneIds;
import com.openggf.game.sonic3k.dataselect.S3kDataSelectProfile;
import com.openggf.game.sonic3k.objects.LevelIntroPlayerRunInstance;
import com.openggf.game.sonic3k.objects.S3kFreshTitleCardOwnerObjectInstance;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.Isolated;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Rewind the first restorable HPZ slot frame and follow the native exits into saved Sky Sanctuary. */
@Isolated
@RequiresRom(SonicGame.SONIC_3K)
class TestS3kHpzSaveRewind {
    private static final int LIVES = 5;
    private static final List<Integer> EMERALDS = List.of(1, 1, 1, 0, 0, 0, 0);
    private static final DataSelectDestination HPZ = new DataSelectDestination(Sonic3kZoneIds.ZONE_HPZ, 1);
    private static final GameplayCaptureSession.Settings SETTINGS = new GameplayCaptureSession.Settings(
            320, "sonic", "", "off", null, null, null, null, false, false);
    private static final Bk2FrameInput NEUTRAL = new Bk2FrameInput(0, 0, 0, false, "neutral");
    private final String previousRoot = System.getProperty(SavePaths.ROOT_PROPERTY);
    @TempDir Path saves;

    // Zero-based controller cursors in the cold LRZ movies. Knuckles saves SSZ2 at
    // loc_45B94 (sonic3k.asm:91560-91572), the altar saves SSZ1 at loc_45D8A (sonic3k.asm:91758-91766).
    private record Exit(SelectedTeam team, String movie, int runRelease, int sszAct) {}

    static List<Exit> exits() {
        return List.of(
                new Exit(new SelectedTeam("knuckles", List.of()), "lrz-knuckles-cold-hpz-ssz2-320.bk2", 49380, 1),
                new Exit(new SelectedTeam("tails", List.of()), "lrz-tails-cold-hpz-ssz1-dez1-320.bk2", 62507, 0),
                new Exit(new SelectedTeam("sonic", List.of("tails")),
                        "lrz-sonic-tails-cold-hpz-ssz1-dez1-320.bk2", 53030, 0));
    }

    static List<SelectedTeam> teams() {
        return exits().stream().map(Exit::team).toList();
    }

    @AfterEach
    void restoreSaveRoot() {
        try {
            SessionSaveRequests.flushPendingSaves();
        } finally {
            if (previousRoot == null) System.clearProperty(SavePaths.ROOT_PROPERTY);
            else System.setProperty(SavePaths.ROOT_PROPERTY, previousRoot);
        }
    }

    @ParameterizedTest
    @MethodSource("teams")
    void savedSlotReplaysTheFirstGameplayPassAndOwnerRetirementTwice(SelectedTeam team) throws Exception {
        writeHpzSlot(team);
        try (var session = new GameplayCaptureSession(SETTINGS)) {
            loadFirstSlot(session, team, HPZ);
            replayFromRelease(session, team);
        }
        assertSlot(team, HPZ);
    }

    @Tag("slow-suite")
    @ParameterizedTest
    @MethodSource("exits")
    void hpzExitPersistsAndReloadsSkySanctuary(Exit exit) throws Exception {
        var team = exit.team();
        var ssz = new DataSelectDestination(Sonic3kZoneIds.ZONE_SSZ, exit.sszAct());
        writeHpzSlot(team);
        try (var session = new GameplayCaptureSession(SETTINGS)) {
            loadFirstSlot(session, team, HPZ);
            replayFromRelease(session, team);
            assertSlot(team, HPZ);
            followExit(session, exit, ssz);
        }
        assertSlot(team, ssz);
        CrossGameFeatureProvider.getInstance().resetState();
        SessionManager.clear();
        try (var session = new GameplayCaptureSession(SETTINGS)) {
            loadFirstSlot(session, team, ssz);
            for (int i = 0; i < 2400 && !released(session); i++) step(session, NEUTRAL);
            assertDestination(ssz);
            replayFromRelease(session, team);
        }
    }

    private static void followExit(GameplayCaptureSession session, Exit exit, DataSelectDestination ssz) throws Exception {
        var movie = new Bk2MovieLoader().loadMovieOrInputLog(Path.of("src/test/resources/routes/s3k", exit.movie()));
        var objects = GameServices.level().getObjectManager();
        session.enableLiveRewind();
        // loc_6468 (sonic3k.asm:7880-7892) unlocks the setup poll. All three pads hold Right
        // through the later intro release at loc_44A56 (sonic3k.asm:90008-90011).
        boolean sawLock = false;
        for (int i = 0; i < 180 && objects.activeObjectsOfType(LevelIntroPlayerRunInstance.class)
                .stream().anyMatch(intro -> !intro.isDestroyed()); i++) {
            step(session, movie.getFrame(exit.runRelease()));
            assertSame(objects, GameServices.level().getObjectManager());
            sawLock |= session.player().isControlLocked();
        }
        assertTrue(sawLock && released(session), "intro runner must lock and release P1");
        long history = 0;
        for (int i = exit.runRelease() + 1; i < movie.getFrameCount(); i++) {
            step(session, movie.getFrame(i));
            if (GameServices.level().getCurrentZone() != HPZ.zone()) break;
            var rewind = SessionManager.getCurrentGameplayMode().getRewindController();
            if (rewind != null) history = Math.max(history, rewind.currentFrame());
        }
        assertDestination(ssz);
        assertNotSame(objects, GameServices.level().getObjectManager());
        assertTrue(history > 10, "HPZ recorded live history");
        for (int i = 0; i < 30 && GameServices.level().hasPendingFreshLevelTransitionBoundary(); i++) {
            step(session, NEUTRAL);
        }
        assertFalse(GameServices.level().hasPendingFreshLevelTransitionBoundary());
        var rewind = SessionManager.getCurrentGameplayMode().getRewindController();
        assertTrue(rewind == null || rewind.currentFrame() < history, "SSZ retired HPZ history");
    }

    private static void step(GameplayCaptureSession session, Bk2FrameInput input) {
        session.step(input);
        session.renderFrame();
        assertFalse(session.player().getDead());
        assertEquals(LIVES, GameServices.gameState().getLives(), "no hidden restart");
    }

    private void writeHpzSlot(SelectedTeam team) throws Exception {
        System.setProperty(SavePaths.ROOT_PROPERTY, saves.toString());
        var payload = new LinkedHashMap<String, Object>();
        payload.put("zone", Sonic3kZoneIds.ZONE_HPZ);
        payload.put("act", 1);
        payload.put("mainCharacter", team.mainCharacter());
        payload.put("sidekicks", team.sidekicks());
        payload.put("lives", LIVES);
        payload.put("continues", 0);
        payload.put("chaosEmeralds", List.of(0, 1, 2));
        payload.put("superEmeralds", List.of());
        payload.put("emeraldsConverted", false);
        payload.put("emeraldStates", EMERALDS);
        payload.put("clear", false);
        payload.put("progressCode", 11);
        payload.put("clearState", 0);
        assertTrue(new S3kDataSelectProfile().isPayloadValid(payload));
        new SaveManager(saves).writeSlot("s3k", 1, payload);
    }

    private void assertSlot(SelectedTeam team, DataSelectDestination expected) throws Exception {
        SessionSaveRequests.flushPendingSaves();
        var slot = new SaveManager(saves).readSlotSummary("s3k", 1);
        assertTrue(slot.isLoadable());
        var payload = slot.payload();
        assertEquals(expected, new S3kDataSelectProfile().resolveLoadDestination(payload));
        assertEquals(team.mainCharacter(), payload.get("mainCharacter"));
        assertEquals(team.sidekicks(), payload.get("sidekicks"));
        assertEquals(LIVES, ((Number) payload.get("lives")).intValue());
        assertEquals(EMERALDS, ((List<?>) payload.get("emeraldStates")).stream()
                .map(value -> ((Number) value).intValue()).toList());
    }

    private static void loadFirstSlot(GameplayCaptureSession session, SelectedTeam team,
                                      DataSelectDestination expected) throws Exception {
        session.startAtTitle();
        session.boot(RomTestUtils.ensureSonic3kRomAvailable().toPath(), 0, 0, SETTINGS);
        var loop = session.loop();
        assertEquals(GameMode.TITLE_SCREEN, loop.getCurrentGameMode());
        try (var input = MutatorGameplayCaptureTool.PresentationInput.install(loop)) {
            var start = new Bk2FrameInput(0, 0, 0, true, "title Start");
            for (int i = 0; i < 1800 && loop.getCurrentGameMode() != GameMode.DATA_SELECT; i++) {
                session.stepPresentation(i % 20 == 10 ? start : null, input);
            }
            assertEquals(GameMode.DATA_SELECT, loop.getCurrentGameMode());
            for (int i = 0; i < 60; i++) session.stepPresentation(null, input);
            session.stepPresentation(new Bk2FrameInput(0, AbstractPlayableSprite.INPUT_RIGHT, 0, false, "slot 1"), input);
            session.stepPresentation(null, input);
            var menu = assertInstanceOf(AbstractDataSelectProvider.class, loop.getDataSelectProvider());
            var choice = menu.getSessionController().confirmSelection();
            assertEquals(DataSelectActionType.LOAD_SLOT, choice.type());
            assertEquals(1, choice.slot());
            assertEquals(team, choice.team());
            assertEquals(expected, new DataSelectDestination(choice.zone(), choice.act()));
            session.stepPresentation(new Bk2FrameInput(0, 0, InputActionMasks.ACTION_A, false, "load"), input);
            boolean sawTitle = false;
            for (int i = 0; i < 600 && loop.getCurrentGameMode() != GameMode.LEVEL; i++) {
                if (!sawTitle && loop.getCurrentGameMode() == GameMode.TITLE_CARD) {
                    // The wait for title art at loc_62CC (sonic3k.asm:7769-7780) precedes
                    // the first stage object pass at loc_6468 (sonic3k.asm:7880-7885).
                    assertTrue(GameServices.level().hasPendingInitialProcessSpritesPass());
                    assertFalse(GameServices.level().isTitleCardRequested());
                    assertTrue(hasTitleOwner());
                    sawTitle = true;
                }
                session.stepPresentation(null, input);
            }
            assertTrue(sawTitle, "a saved stage opens its title before gameplay");
        }
        assertEquals(GameMode.LEVEL, loop.getCurrentGameMode());
        var save = SessionManager.getCurrentWorldSession().getSaveSessionContext();
        assertEquals(1, save.activeSlot().orElseThrow());
        assertEquals(team, save.selectedTeam());
        assertDestination(expected);
        assertEquals(team.mainCharacter(), session.player().getCode());
        assertEquals(team.sidekicks(), GameServices.sprites().getRegisteredSidekicks().stream()
                .map(sidekick -> sidekick.characterKey().persisted()).toList());
        assertEquals(LIVES, GameServices.gameState().getLives());
        assertEquals(EMERALDS, GameServices.gameState().getS3kEmeraldStates());
    }

    private static void assertDestination(DataSelectDestination expected) {
        assertEquals(expected.zone(), GameServices.level().getCurrentZone());
        assertEquals(expected.act(), GameServices.level().getCurrentAct());
    }

    private static boolean released(GameplayCaptureSession session) {
        return session.loop().getCurrentGameMode() == GameMode.LEVEL && !session.player().isControlLocked()
                && !session.player().isObjectControlled() && !GameServices.level().hasPendingFreshLevelTransitionBoundary()
                && !GameServices.fade().isActive() && !GameServices.fade().hasPendingCompletion();
    }

    private static void replayFromRelease(GameplayCaptureSession session, SelectedTeam team) {
        var level = GameServices.level();
        var registry = SessionManager.getCurrentGameplayMode().getRewindRegistry();
        assertTrue(released(session));
        var saved = registry.capture();
        GameplayInputBranchTool.requireRestorableCheckpoint(saved, level.hasPendingFreshLevelTransitionBoundary());
        playThroughRetirement(session, team);
        var expected = registry.capture();
        for (int cycle = 1; cycle <= 2; cycle++) {
            registry.restore(saved);
            assertSameWorld(saved, registry.capture(), "restore " + cycle);
            playThroughRetirement(session, team);
            assertSameWorld(expected, registry.capture(), "replay " + cycle);
        }
        registry.restore(saved);
        assertSameWorld(saved, registry.capture(), "final restore");
        session.restoreInputHistory(NEUTRAL);
    }

    private static void playThroughRetirement(GameplayCaptureSession session, SelectedTeam team) {
        var level = GameServices.level();
        var world = level.getCurrentLevel();
        boolean hpz = level.getCurrentZone() == HPZ.zone();
        assertFalse(level.isTitleCardRequested());
        assertFalse(level.hasPendingInitialProcessSpritesPass());
        if (hpz) {
            assertTrue(hasTitleOwner());
            assertEquals(1, level.getObjectManager().activeObjectsOfType(LevelIntroPlayerRunInstance.class).size());
        }
        session.restoreInputHistory(NEUTRAL);
        for (int i = 0; i < 45; i++) {
            step(session, NEUTRAL);
            assertFalse(level.isTitleCardRequested());
            assertSame(world, level.getCurrentLevel());
        }
        if (!hpz) return;
        assertFalse(hasTitleOwner());
        if ("knuckles".equals(team.mainCharacter())) {
            // HPZ_ScreenInit and HPZ_BackgroundInit both run on the first event pass.
            assertEquals(0xAA0, GameServices.camera().getMaxX());
            assertEquals(0x8E, world.getMap().getValue(1, 3, 1) & 0xFF);
            assertEquals(0x8F, world.getMap().getValue(1, 4, 1) & 0xFF);
        }
    }

    private static boolean hasTitleOwner() {
        return GameServices.level().getObjectManager().activeObjectsOfType(S3kFreshTitleCardOwnerObjectInstance.class)
                .stream().anyMatch(owner -> !owner.isDestroyed() && owner.ownsRuntimeArtAdmission());
    }

    private static void assertSameWorld(CompositeSnapshot expected, CompositeSnapshot actual, String phase) {
        assertEquals(expected.entries().keySet(), actual.entries().keySet(), phase);
        for (String key : expected.entries().keySet()) {
            var differences = RewindSnapshotDiff.diffKey(key, expected.get(key), actual.get(key));
            assertTrue(differences.isEmpty(), phase + " " + key + " " + differences);
        }
    }
}
