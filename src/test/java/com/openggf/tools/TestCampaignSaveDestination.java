package com.openggf.tools;

import com.openggf.control.InputActionMasks;
import com.openggf.debug.playback.Bk2FrameInput;
import com.openggf.game.CrossGameFeatureProvider;
import com.openggf.game.GameMode;
import com.openggf.game.GameServices;
import com.openggf.game.dataselect.AbstractDataSelectProvider;
import com.openggf.game.dataselect.DataSelectActionType;
import com.openggf.game.dataselect.DataSelectDestination;
import com.openggf.game.save.SaveManager;
import com.openggf.game.save.SavePaths;
import com.openggf.game.save.SaveReason;
import com.openggf.game.save.SessionSaveRequests;
import com.openggf.game.session.SessionManager;
import com.openggf.game.sonic1.objects.Sonic1ResultsScreenObjectInstance;
import com.openggf.game.sonic1.objects.bosses.Sonic1FZBossInstance;
import com.openggf.game.sonic2.objects.bosses.Sonic2DeathEggRobotInstance;
import com.openggf.game.sonic2.objects.ResultsScreenObjectInstance;
import com.openggf.game.sonic2.objects.TornadoObjectInstance;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.sprites.NativePositionOps;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.Isolated;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.io.File;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * A Sonic 1 or Sonic 2 slot must reopen the level its last finished act led to. Each case continues
 * a slot from the donated Data Select, leaves the act through the act's own exit, and continues the
 * slot again in a new session, so the writer, the file, the menu and the launch are all production.
 */
@Isolated
class TestCampaignSaveDestination {
    private static final int LIVES = 5;
    private final String previousRoot = System.getProperty(SavePaths.ROOT_PROPERTY);
    @TempDir Path saves;

    @AfterEach
    void restoreRoot() {
        SessionSaveRequests.flushPendingSaves();
        GameServices.crossGameFeatures().resetState();
        if (previousRoot == null) System.clearProperty(SavePaths.ROOT_PROPERTY);
        else System.setProperty(SavePaths.ROOT_PROPERTY, previousRoot);
    }

    // Zones are the engine's play-order indices: SBZ3 is the ROM's LZ4, and SBZ2's tally hands over to
    // the fall instead of loading a level.
    @ParameterizedTest
    @RequiresRom(SonicGame.SONIC_1)
    @CsvSource({"0,0, 0,1", "0,2, 1,0", "3,2, 4,0", "4,2, 5,0", "5,0, 5,1"})
    void sonic1SlotReopensTheLevelAfterTheTally(int zone, int act, int nextZone, int nextAct) throws Exception {
        assertSlotFollows("s1", at(zone, act), at(nextZone, nextAct),
                session -> add(new Sonic1ResultsScreenObjectInstance(30, 0, act + 1)));
    }

    @ParameterizedTest
    @RequiresRom(SonicGame.SONIC_2)
    @CsvSource({"0,0, 0,1", "0,1, 1,0", "7,1, 7,2", "7,2, 8,0"})
    void sonic2SlotReopensTheLevelAfterTheTally(int zone, int act, int nextZone, int nextAct) throws Exception {
        assertSlotFollows("s2", at(zone, act), at(nextZone, nextAct),
                session -> add(new ResultsScreenObjectInstance(30, 0, act + 1, false)));
    }

    // DLE_SBZ3 and Sonic_LevelBound restart into the next level without a tally of their own.
    @Test
    @RequiresRom(SonicGame.SONIC_1)
    void sonic1ScrapBrainFallAndClimbMoveTheSlot() throws Exception {
        assertSlotFollows("s1", at(5, 1), at(5, 2), session -> place(session, 0x2050, 0x1000, 0x1FB0, 0x2100));
        assertSlotFollows("s1", at(5, 2), at(6, 0), session -> place(session, 0xDA0, 0x10, 0xD00, 0xD00));
    }

    /** The ring's stage follows the finished act, so quitting inside the stage must not lose that act. */
    @Test
    @RequiresRom(SonicGame.SONIC_1)
    void sonic1GiantRingKeepsTheNextActBeforeAndAfterItsStage() throws Exception {
        assertSlotFollows("s1", at(0, 1), at(0, 2), session -> {
            var results = new Sonic1ResultsScreenObjectInstance(30, 50, 2);
            results.setSpecialStageAfter(true);
            add(results);
            awaitMode(session, GameMode.SPECIAL_STAGE);
            assertEquals(at(0, 2), saved("s1"), "slot while the stage runs");
            finishSpecialStage(session);
        });
        assertEquals(List.of(0), payload("s1").get("chaosEmeralds"));
    }

    // ObjB2_SCZ_Finished and ObjB2_Start_DEZ select their levels themselves.
    @Test
    @RequiresRom(SonicGame.SONIC_2)
    void sonic2SkyChaseExitMovesTheSlot() throws Exception {
        assertSlotFollows("s2", at(8, 0), at(9, 0), session -> place(session, 0x1568, session.player().getCentreY(), 0x1400, 0x1400));
    }

    @Test
    @RequiresRom(SonicGame.SONIC_2)
    void sonic2WingFortressExitMovesTheSlot() throws Exception {
        assertSlotFollows("s2", at(9, 0), at(10, 0), session -> {
            var tornado = new TornadoObjectInstance(new ObjectSpawn(0x2E58, 0x66C, 0xB2, 0x54, 0, false, 0x66C));
            set(tornado, "routineSecondary", 0x10);
            set(tornado, "scriptTimer", 0x9C0);
            add(tornado);
        });
    }

    @Test
    @RequiresRom(SonicGame.SONIC_2)
    void sonic2MidActStageContinueSaveDeathAndEndingStayAtTheirAct() throws Exception {
        System.setProperty(SavePaths.ROOT_PROPERTY, saves.toString());
        writeSlot("s2", at(1, 1));
        try (var session = open("s2")) {
            continueSlot(session, "s2", at(1, 1));
            session.loop().enterSpecialStage();
            awaitMode(session, GameMode.SPECIAL_STAGE);
            finishSpecialStage(session);
            assertEquals(at(1, 1), here());
            assertEquals(at(1, 1), saved("s2"));
            assertEquals(List.of(0), payload("s2").get("chaosEmeralds"));

            int lives = GameServices.gameState().getLives();
            place(session, 0x300, 0x2000, 0x280, 0x2000);
            for (int i = 0; i < 1200 && GameServices.gameState().getLives() == lives; i++) session.step(null);
            assertEquals(lives - 1, GameServices.gameState().getLives());
            session.loop().requestSaveForCurrentSession(SaveReason.LIVES_CONTINUES_SAVE);
            assertEquals(at(1, 1), saved("s2"));
        }
        writeSlot("s2", at(10, 0));
        try (var session = open("s2")) {
            continueSlot(session, "s2", at(10, 0));
            GameServices.level().requestCreditsTransition();
            awaitMode(session, GameMode.ENDING_CUTSCENE);
        }
        assertEquals(at(10, 0), saved("s2"));
        assertEquals(false, payload("s2").get("clear"));
    }

    @Test
    @RequiresRom(SonicGame.SONIC_1)
    void finalZoneEscapeClearsTheSlotBeforeTheEndingLevelLoads() throws Exception {
        assertClearRestart("s1", 6, session -> {
            var boss = GameServices.level().getObjectManager().createDynamicObject(
                    () -> new Sonic1FZBossInstance(new ObjectSpawn(0x2700, 0x590, 0x85, 0, 0, false, 0)));
            boss.getState().routineSecondary = 14;
            boss.getState().xFixed = 0x2900 << 16;
            boss.update(1, session.player());
            for (int i = 0; i < 600 && here().zone() != 7; i++) session.step(null);
            assertEquals(7, here().zone());
        });
    }

    @Test
    @RequiresRom(SonicGame.SONIC_2)
    void deathEggRobotFadeClearsTheSlot() throws Exception {
        assertClearRestart("s2", 10, session -> {
            var boss = GameServices.level().getObjectManager().createDynamicObjectWithReservedSlot(
                    () -> new Sonic2DeathEggRobotInstance(new ObjectSpawn(0x800, 0x14C, 0xC7, 0, 0, false, 0)));
            boss.getState().defeated = true;
            set(boss, "bodyRoutine", 0xE);
            set(boss, "defeatPhase", 8);
            set(boss, "fadeTimer", 1);
            boss.update(1, session.player());
            awaitMode(session, GameMode.ENDING_CUTSCENE);
        });
    }

    private void assertClearRestart(String game, int zone, Exit exit) throws Exception {
        System.setProperty(SavePaths.ROOT_PROPERTY, saves.toString());
        writeSlot(game, at(zone, 0));
        try (var session = open(game)) {
            continueSlot(session, game, at(zone, 0));
            assertEquals(false, payload(game).get("clear"));
            GameServices.gameState().markEmeraldCollected(0);
            exit.leave(session);
        }
        assertEquals(at(zone, 0), saved(game));
        assertEquals(true, payload(game).get("clear"));
        assertEquals(List.of(0), payload(game).get("chaosEmeralds"));
        try (var session = open(game)) {
            launchSlot(session, game, at(0, 0), DataSelectActionType.CLEAR_RESTART);
            assertTrue(GameServices.gameState().hasEmerald(0));
        }
        assertEquals(true, payload(game).get("clear"));
    }

    private static void place(GameplayCaptureSession session, int x, int y, int cameraX, int cameraMaxX) {
        var player = session.player();
        player.setAir(true);
        NativePositionOps.writeXPosPreserveSubpixel(player, x);
        NativePositionOps.writeYPosPreserveSubpixel(player, y);
        GameServices.camera().setMaxX((short) cameraMaxX);
        GameServices.camera().setX((short) cameraX);
    }

    private static void set(Object target, String field, int value) throws Exception {
        var member = target.getClass().getDeclaredField(field);
        member.setAccessible(true);
        member.setInt(target, value);
    }

    private static void finishSpecialStage(GameplayCaptureSession session) {
        for (int i = 0; i < 60; i++) session.step(null);
        session.loop().debugCompleteSpecialStageWithEmerald();
        awaitMode(session, GameMode.SPECIAL_STAGE_RESULTS);
        awaitMode(session, GameMode.LEVEL);
    }

    private static void awaitMode(GameplayCaptureSession session, GameMode mode) {
        for (int i = 0; i < 2400 && session.loop().getCurrentGameMode() != mode; i++) session.step(null);
        assertEquals(mode, session.loop().getCurrentGameMode());
    }

    private interface Exit { void leave(GameplayCaptureSession session) throws Exception; }

    private void assertSlotFollows(String game, DataSelectDestination from, DataSelectDestination to, Exit exit)
            throws Exception {
        System.setProperty(SavePaths.ROOT_PROPERTY, saves.toString());
        writeSlot(game, from);
        try (var session = open(game)) {
            continueSlot(session, game, from);
            exit.leave(session);
            for (int i = 0; i < 2400 && !here().equals(to); i++) session.step(null);
            assertEquals(to, here(), "the exit itself");
            for (int i = 0; i < 60; i++) session.step(null);
        }
        assertEquals(to, saved(game), "slot after the exit");
        try (var session = open(game)) {
            continueSlot(session, game, to);
        }
    }

    private static DataSelectDestination at(int zone, int act) { return new DataSelectDestination(zone, act); }

    private static DataSelectDestination here() {
        return at(GameServices.level().getCurrentZone(), GameServices.level().getCurrentAct());
    }

    private static void add(AbstractObjectInstance object) {
        GameServices.level().getObjectManager().createDynamicObject(() -> object);
    }

    private void writeSlot(String game, DataSelectDestination destination) throws Exception {
        var payload = new LinkedHashMap<String, Object>(Map.of("zone", destination.zone(), "act", destination.act(),
                "mainCharacter", "sonic", "sidekicks", List.of(), "lives", LIVES, "chaosEmeralds", List.of(),
                "clear", false, "progressCode", destination.zone() + 1, "clearState", 0));
        new SaveManager(saves).writeSlot(game, 1, payload);
    }

    private Map<String, Object> payload(String game) throws Exception {
        SessionSaveRequests.flushPendingSaves();
        var slot = new SaveManager(saves).readSlotSummary(game, 1);
        assertTrue(slot.isLoadable());
        return slot.payload();
    }

    private DataSelectDestination saved(String game) throws Exception {
        var payload = payload(game);
        return at(((Number) payload.get("zone")).intValue(), ((Number) payload.get("act")).intValue());
    }

    private static GameplayCaptureSession.Settings settings() {
        File donor = RomTestUtils.ensureSonic3kRomAvailable();
        assumeTrue(donor != null, "S3K donor ROM required for Data Select");
        return new GameplayCaptureSession.Settings(320, "sonic", "", "s3k", donor.toPath(), null, null);
    }

    private static GameplayCaptureSession open(String game) throws Exception {
        CrossGameFeatureProvider.getInstance().resetState();
        SessionManager.clear();
        var settings = settings();
        var session = new GameplayCaptureSession(settings);
        session.startAtTitle();
        var rom = game.equals("s1") ? RomTestUtils.ensureSonic1RomAvailable() : RomTestUtils.ensureSonic2RomAvailable();
        session.boot(rom.toPath(), 0, 0, settings);
        return session;
    }

    /** Chooses Continue on slot 1 in the donated menu and plays into the level it opens. */
    private static void continueSlot(GameplayCaptureSession session, String game, DataSelectDestination expected)
            throws Exception {
        launchSlot(session, game, expected, DataSelectActionType.LOAD_SLOT);
    }

    private static void launchSlot(GameplayCaptureSession session, String game, DataSelectDestination expected,
                                   DataSelectActionType action) throws Exception {
        var loop = session.loop();
        var menu = assertInstanceOf(AbstractDataSelectProvider.class, loop.getDataSelectProvider());
        menu.initialize();
        loop.setGameMode(GameMode.DATA_SELECT);
        try (var input = MutatorGameplayCaptureTool.PresentationInput.install(loop)) {
            for (int i = 0; i < 60; i++) session.stepPresentation(null, input);
            session.stepPresentation(new Bk2FrameInput(0, AbstractPlayableSprite.INPUT_RIGHT, 0, false, "slot 1"), input);
            session.stepPresentation(null, input);
            var choice = menu.getSessionController().confirmSelection();
            assertEquals(action, choice.type());
            assertEquals(expected, at(choice.zone(), choice.act()), "Continue destination");
            session.stepPresentation(new Bk2FrameInput(0, 0, InputActionMasks.ACTION_A, false, "load"), input);
            for (int i = 0; i < 600 && loop.getCurrentGameMode() != GameMode.LEVEL; i++) {
                session.stepPresentation(null, input);
            }
        }
        assertEquals(GameMode.LEVEL, loop.getCurrentGameMode());
        var save = SessionManager.getCurrentWorldSession().getSaveSessionContext();
        assertEquals(1, save.activeSlot().orElseThrow());
        assertEquals(game, save.gameCode());
        assertEquals(expected, here(), "launched level");
        assertEquals(LIVES, GameServices.gameState().getLives());
        for (int i = 0; i < 30; i++) session.step(null);
        assertEquals(expected, here());
    }
}
