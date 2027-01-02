package com.openggf.tools;

import com.openggf.camera.CameraPresentationAccess;
import com.openggf.configuration.SonicConfiguration;
import com.openggf.control.InputActionMasks;
import com.openggf.debug.playback.Bk2FrameInput;
import com.openggf.game.GameMode;
import com.openggf.game.GameServices;
import com.openggf.game.LevelLoadMode;
import com.openggf.game.MasterTitleScreen;
import com.openggf.game.dataselect.AbstractDataSelectProvider;
import com.openggf.game.launch.LaunchProfile;
import com.openggf.game.launch.LaunchProfileApplier;
import com.openggf.game.rewind.CompositeSnapshot;
import com.openggf.game.rewind.RewindDeterminismAuditor;
import com.openggf.game.save.SavePaths;
import com.openggf.game.save.SessionSaveRequests;
import com.openggf.game.session.SessionManager;
import com.openggf.game.sonic3k.S3kPaletteWriteSupport;
import com.openggf.game.sonic3k.Sonic3kObjectArtKeys;
import com.openggf.game.sonic3k.objects.AizKnucklesIntroInstance;
import com.openggf.game.sonic3k.objects.badniks.RhinobotBadnikInstance;
import com.openggf.game.sonic3k.runtime.S3kRuntimeStates;
import com.openggf.level.BigRingReturnState;
import com.openggf.level.LevelDisplayWidth;
import com.openggf.level.LevelEntryInitialization;
import com.openggf.level.PictureSelection;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.Isolated;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.nio.file.Path;
import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.*;

/** The authored opening has no locked-on trace. Exercise the actual menu, picture and handoff. */
@Isolated
@RequiresRom(SonicGame.SONIC_3K)
class TestS3kAizKnucklesIntro {
    private static final int PALM_X = 0x1B1F, PALM_Y = 0x03DC;
    private static final int CAMERA_X = PALM_X - 160, CAMERA_Y = PALM_Y - 96;
    private static final int GROVE_TOP = 0x0355;
    private static final Bk2FrameInput RIGHT = new Bk2FrameInput(0, AbstractPlayableSprite.INPUT_RIGHT, 0, false, "");
    private static final Bk2FrameInput LEFT = new Bk2FrameInput(0, AbstractPlayableSprite.INPUT_LEFT, 0, false, "");
    private static final Bk2FrameInput JUMP_RIGHT = new Bk2FrameInput(0, AbstractPlayableSprite.INPUT_RIGHT,
            InputActionMasks.ACTION_A, false, "");
    private static final Bk2FrameInput JUMP_LEFT = new Bk2FrameInput(0, AbstractPlayableSprite.INPUT_LEFT,
            InputActionMasks.ACTION_A, false, "");
    private static final Bk2FrameInput UP = new Bk2FrameInput(0, AbstractPlayableSprite.INPUT_UP, 0, false, "");
    private static final Bk2FrameInput CONFIRM = new Bk2FrameInput(0, 0, InputActionMasks.ACTION_A, false, "");
    private static final Bk2FrameInput START = new Bk2FrameInput(0, 0, 0, true, "");
    private static final Bk2FrameInput P2_START = new Bk2FrameInput(0, 0, 0, false, 0, 0, true, "");
    private String previousRoot;

    @BeforeEach
    void isolateSlots(@TempDir Path root) {
        previousRoot = System.getProperty(SavePaths.ROOT_PROPERTY);
        System.setProperty(SavePaths.ROOT_PROPERTY, root.toString());
    }

    @AfterEach
    void restoreSlots() {
        SessionSaveRequests.flushPendingSaves();
        if (previousRoot == null) System.clearProperty(SavePaths.ROOT_PROPERTY);
        else System.setProperty(SavePaths.ROOT_PROPERTY, previousRoot);
    }

    @Test
    void noSavePlaysTheSceneAndRewindsThroughTheHandoff() throws Exception {
        var settings = settings(320);
        try (var session = new GameplayCaptureSession(settings)) {
            var config = GameServices.configuration();
            config.setSessionOverride(SonicConfiguration.LIVE_REWIND_TAPE_COAST_ENABLED, false);
            config.setSessionOverride(SonicConfiguration.LIVE_REWIND_VHS_EFFECT, false);
            config.setSessionOverride(SonicConfiguration.REWIND_BUDGET_SECONDS, "unlimited");
            session.enableLiveRewind();
            launch(session, settings, true, false, false, 3);
            var level = GameServices.level();
            var player = session.player();
            var camera = GameServices.camera();
            assertTrue(opening());
            assertTrue(GameServices.graphics().getPaletteFadePresentation().affects(0));
            var original = palette();
            for (int i = 0; i < 60; i++) session.step(RIGHT);
            assertTrue(player.isHidden());
            assertTrue(player.isControlLocked());
            assertFalse(camera.isLevelStarted());
            assertFalse(session.loop().getTitleCardProvider().isOverlayActive());
            assertEquals(0, level.getLevelGamestate().getTimerFrames());
            assertPalmStart(session);
            assertTrue(camera.getFrozen());
            assertEquals(GROVE_TOP, camera.getY());
            assertScenery(CAMERA_X, GROVE_TOP);
            assertPalmAndSleeper(session, 0);
            advanceTo(session, 80);
            assertSprite(session, 216, 71);
            int quills = session.render().argb(218, 130);
            var coconut = Picture.capture(session);
            // His head lifts four pixels, then comes forward as he props
            // himself up on the white glove. The foot tap resumes before the bomb.
            advanceTo(session, 94);
            assertEquals(quills, session.render().argb(221, 126));
            advanceTo(session, 130);
            var sitting = session.render();
            assertNotEquals(quills, sitting.argb(218, 130));
            assertEquals(quills, sitting.argb(226, 130));
            assertEquals(0xFFFFFF, sitting.argb(220, 147) & 0xFFFFFF);
            var falseAlarm = Picture.capture(session);
            advanceTo(session, 170);
            assertEquals(quills, session.render().argb(218, 130));
            advanceTo(session, 300);
            var bomb = palette();
            assertFalse(Arrays.equals(original, bomb));
            assertSprite(session, 280, 132);
            var fuse = Picture.capture(session);
            advanceTo(session, 395);
            assertFalse(Arrays.equals(bomb, palette()));
            var flash = Picture.capture(session);
            // The flash hides the palette swap. Nothing moves the camera to another site.
            advanceTo(session, 423);
            assertScenery(CAMERA_X, GROVE_TOP);
            assertWhite(session);
            advanceTo(session, 426);
            assertScenery(CAMERA_X, GROVE_TOP);
            assertWhite(session);
            advanceTo(session, 610);
            assertFalse(Arrays.equals(bomb, palette()));
            assertSprite(session, 264, 64);
            assertSprite(session, 160, 140);
            assertEquals(0, level.getLevelGamestate().getTimerFrames());
            advanceTo(session, 676);
            assertTrue(camera.getY() > GROVE_TOP && camera.getY() < CAMERA_Y);
            assertScenery(CAMERA_X, camera.getY());
            var pan = Picture.capture(session);

            advanceTo(session, 692);
            assertHandoff(session, original);
            int released = level.getFrameCounter();
            assertSprite(session, 160, 96);
            advanceTo(session, released + 40);
            assertTrue(session.loop().getTitleCardProvider().isOverlayActive());
            var card = Picture.capture(session);

            coconut.rewindAndReplay(session);
            session.step(P2_START);
            assertHandoff(session, original);
            coconut.rewindAndReplay(session);
            falseAlarm.assertReplay(session);
            fuse.assertReplay(session);
            flash.assertReplay(session);
            pan.assertReplay(session);
            card.assertReplay(session);

            // The spring, rings and original waterfall entrance remain reachable.
            hold(session, LEFT, 72);
            hold(session, JUMP_LEFT, 30);
            hold(session, LEFT, 310);
            assertFalse(player.getDead());
            assertTrue(level.getLevelGamestate().getRings() > 0);
            assertTrue(player.getCentreX() < 0x13A0);
            assertEquals(0x1308, camera.getX());

            for (int retry = 0; retry < 2; retry++) {
                level.restartCurrentLevelFromStartAfterDeath();
                assertFalse(opening());
                assertFalse(LevelEntryInitialization.isNewGame(level));
                assertPalmStart(session);
            }
            LevelEntryInitialization.loadAuthoredCheckpoint(level, 2);
            level.restartCurrentLevelAfterDeath();
            assertFalse(opening());
            assertEquals(0x2778, session.player().getCentreX());
            assertEquals(0x025C, session.player().getCentreY());
        }
    }

    @ParameterizedTest
    @CsvSource({"320, 0, true", "352, 60, false", "400, 300, true", "528, 376, false",
            "800, 90, true", "320, 424, false", "800, 640, true", "400, 676, false", "320, 130, true"})
    void startOnEitherPadReturnsControlDuringEveryPalettePhase(int width, int when, boolean secondPad)
            throws Exception {
        var settings = settings(width);
        try (var session = new GameplayCaptureSession(settings)) {
            launch(session, settings, true, false, false, 3);
            var original = palette();
            advanceTo(session, when);
            assertTrue(opening());
            assertEquals(width, CameraPresentationAccess.width(GameServices.camera()));
            assertEquals(width, session.render().width());
            var island = S3kRuntimeStates.currentAiz(GameServices.zoneRuntimeRegistry()).orElseThrow();
            if (when == 376) assertNotEquals(0, island.getScreenShakeOffsetY());
            assertScenery(CAMERA_X, GameServices.camera().getY() + island.getScreenShakeOffsetY());
            if (when == 60 || when == 90) assertPalmAndSleeper(session, (width - 320) / 2);
            session.step(secondPad ? P2_START : START);
            assertHandoff(session, original);
            assertEquals(0, island.getScreenShakeOffsetY());
            for (int i = 0; i < 30; i++) session.step(RIGHT);
            assertFalse(GameServices.graphics().getPaletteFadePresentation().isActive());
            assertTrue(session.player().getCentreX() > PALM_X);
        }
    }

    @ParameterizedTest
    @CsvSource({"528, true", "800, false"})
    void wideMarginsKeepThePalmSafeUntilKnucklesApproachesThePatrol(int width, boolean skip) throws Exception {
        var settings = settings(width, "EDGE");
        try (var session = new GameplayCaptureSession(settings)) {
            session.enableInterpolation();
            launch(session, settings, true, false, false, 3);
            var original = palette();
            advanceTo(session, 80);
            int margin = (width - 320) / 2;
            assertPalmAndSleeper(session, margin);
            assertScenery(CAMERA_X - margin, GROVE_TOP);
            var level = GameServices.level();
            var patrol = level.getObjectManager().objectQuery().activeObjectsOfType(RhinobotBadnikInstance.class)
                    .getFirst();
            advanceTo(session, 676);
            assertEquals(0, patrol.getCollisionFlags());
            if (skip) session.step(START);
            else advanceTo(session, 692);
            assertHandoff(session, original);
            session.step(null);
            session.render(PictureSelection.between(0.5));
            assertEquals(skip ? "SNAPPED" : "BLENDED", session.lastMotionOutcome());
            hold(session, null, 240);
            assertPalmStart(session);
            assertEquals(0x1C40, patrol.getX());
            assertEquals(0, patrol.getCollisionFlags());
            hold(session, RIGHT, 88);
            assertTrue(patrol.getX() < 0x1C40);
            assertNotEquals(0, patrol.getCollisionFlags());
            // One jump and a second press to glide over both sets of spikes.
            hold(session, JUMP_RIGHT, 19);
            hold(session, RIGHT, 2);
            hold(session, JUMP_RIGHT, 79);
            assertFalse(session.player().getDead());
            assertTrue(session.player().getCentreX() > 0x1D30);

            level.restartCurrentLevelFromStartAfterDeath();
            hold(session, null, 240);
            assertFalse(opening());
            assertPalmStart(session);
        }
    }

    @Test
    void wideningTheViewWhileIdleDoesNotStartThePatrol() throws Exception {
        var settings = settings(320, "EDGE");
        try (var session = new GameplayCaptureSession(settings)) {
            launch(session, settings, true, false, false, 3);
            session.step(START);
            hold(session, null, 120);
            // Resume applies the new width to the existing objects and keeps the old camera X.
            var config = GameServices.configuration();
            config.setSessionOverride(SonicConfiguration.DISPLAY_ASPECT, "SUPER_32_9");
            config.setSessionOverride(SonicConfiguration.SCREEN_WIDTH_PIXELS, 800);
            GameServices.camera().refreshViewportDimensions(config);
            LevelDisplayWidth.refresh(GameServices.level());
            assertEquals(800, GameServices.camera().getWidth());
            var patrol = GameServices.level().getObjectManager().objectQuery()
                    .activeObjectsOfType(RhinobotBadnikInstance.class).getFirst();
            hold(session, null, 240);
            assertFalse(session.player().getDead());
            assertEquals(0, patrol.getCollisionFlags());
            hold(session, RIGHT, 88);
            assertNotEquals(0, patrol.getCollisionFlags());
        }
    }

    @Test
    void bigRingRestoresItsPositionAndKeepsThePalmForTheNextDeath() throws Exception {
        var settings = settings(320);
        try (var session = new GameplayCaptureSession(settings)) {
            launch(session, settings, true, false, false, 3);
            session.step(START);
            var level = GameServices.level();
            // The first big ring sits below the opening shelf.
            var ring = new BigRingReturnState(0x1BC8, 0x4C0, 0x1B28, 0x430, 12, (byte) 0xC, (byte) 0xD,
                    0x430, 0, 0, 123L, 0, 0, 0, false, level.getCurrentZone(), level.getCurrentAct(),
                    -1, -1, 0, 0, 0, 0);
            level.saveBigRingReturn(ring);
            level.setLastStarPostHit();
            level.loadCurrentLevel(LevelLoadMode.FULL, true);
            assertFalse(opening());
            assertEquals(ring.playerX(), session.player().getCentreX());
            assertEquals(ring.playerY(), session.player().getCentreY());
            ring.restoreCheckpointState(level.getCheckpointState());
            level.clearBigRingReturn();
            level.restartCurrentLevelAfterDeath();
            assertFalse(opening());
            assertPalmStart(session);
        }
    }

    @Test
    void newSlotPlaysButLoadingThatSameAngelIslandSaveDoesNot() throws Exception {
        var settings = settings(320);
        try (var session = new GameplayCaptureSession(settings)) {
            launch(session, settings, true, false, true, 3);
            assertTrue(opening());
            session.step(START);
            hold(session, RIGHT, 80);
            assertFalse(session.loop().getTitleCardProvider().isOverlayActive(),
                    "clear the title before the run-up to the first jump");
            assertTrue(session.player().getCentreX() > 0x1BA0);
            SessionSaveRequests.flushPendingSaves();
        }
        try (var session = new GameplayCaptureSession(settings)) {
            launch(session, settings, true, false, true, 0);
            assertEquals("knuckles", GameServices.level().getWorldSession()
                    .getSaveSessionContext().selectedTeam().mainCharacter());
            assertFalse(LevelEntryInitialization.isNewGame(GameServices.level()));
            assertStockStart(session);
        }
    }

    @ParameterizedTest
    @CsvSource({"false, false, 3", "true, true, 3", "true, false, 4"})
    void defaultSkipAndCompanionKeepTheOrdinaryTitle(boolean option, boolean skipAll, int up) throws Exception {
        var settings = settings(320);
        try (var session = new GameplayCaptureSession(settings)) {
            GameServices.configuration().setSessionOverride(SonicConfiguration.DATA_SELECT_EXTRA_PLAYER_COMBOS,
                    "knuckles,tails");
            launch(session, settings, option, skipAll, false, up);
            var selected = GameServices.level().getWorldSession().getSaveSessionContext().selectedTeam();
            assertEquals("knuckles", selected.mainCharacter());
            assertEquals(up == 4 ? 1 : 0, selected.sidekicks().size());
            assertStockStart(session);
        }
    }

    private static void assertStockStart(GameplayCaptureSession session) {
        assertFalse(opening());
        assertNull(GameServices.module().getObjectArtProvider().getSheet(Sonic3kObjectArtKeys.AIZ_KNUCKLES_BLAST));
        // Data Select hands off after the card has entered. It slides out over live play.
        assertTrue(session.loop().getTitleCardProvider().isOverlayActive());
        assertTrue(GameServices.camera().isLevelStarted());
        assertFalse(session.player().isControlLocked());
        assertEquals(0x13A0, session.player().getCentreX());
        session.step(null);
        assertEquals(1, GameServices.level().getLevelGamestate().getTimerFrames());
    }

    private static void assertHandoff(GameplayCaptureSession session, byte[] original) {
        assertFalse(opening());
        assertTrue(GameServices.camera().isLevelStarted());
        assertFalse(GameServices.camera().getFrozen());
        assertPalmStart(session);
        assertEquals(CAMERA_Y, GameServices.camera().getY());
        assertScenery(GameServices.camera().getX(), CAMERA_Y);
        assertFalse(session.loop().isPaused());
        assertFalse(session.player().isHidden());
        assertFalse(session.player().isControlLocked());
        assertFalse(session.player().isObjectControlled());
        assertFalse(session.player().isObjectMappingFrameControl());
        var state = GameServices.level().getLevelGamestate();
        assertFalse(state.isTimerPaused());
        assertTrue(state.getTimerFrames() <= 1);
        assertArrayEquals(original, palette());
    }

    private static void assertPalmStart(GameplayCaptureSession session) {
        var camera = GameServices.camera();
        assertEquals(CAMERA_X - (camera.getWidth() - 320) / 2, camera.getX());
        assertEquals(PALM_X, session.player().getCentreX());
        assertEquals(PALM_Y, session.player().getCentreY());
        assertFalse(session.player().getAir());
        assertFalse(session.player().getDead());
    }

    private static boolean opening() {
        return !GameServices.level().getObjectManager().objectQuery()
                .activeObjectsOfType(AizKnucklesIntroInstance.class).isEmpty();
    }

    private static byte[] palette() {
        return S3kPaletteWriteSupport.paletteLineBytes(GameServices.level().getCurrentLevel().getPalette(1));
    }

    private static void assertScenery(int left, int top) {
        var scroll = GameServices.parallax();
        assertEquals(top, scroll.getVscrollFactorFG());
        int[] horizontal = scroll.getHScrollForShader();
        int height = GameServices.camera().getHeight();
        for (int y = 0; y < height; y++) {
            assertEquals(left, -(horizontal[y] >> 16), "foreground at line " + y);
        }
    }

    private static void assertPalmAndSleeper(GameplayCaptureSession session, int margin) {
        // The yellow stripe on the trunk proves that the tile pass used the
        // grove scroll. A correct scroll buffer alone cannot check that.
        assertEquals(0xDBDB00, session.render(false).argb(margin + 201, 91) & 0xFFFFFF);
        assertSprite(session, margin + 228, 142);
    }

    private static void assertWhite(GameplayCaptureSession session) {
        var frame = session.render();
        // Some displays mask the eight pixels at the left edge.
        for (int y = 0; y < frame.height(); y++) {
            for (int x = 8; x < frame.width(); x++) assertEquals(0xFFFFFF, frame.argb(x, y) & 0xFFFFFF);
        }
    }

    private static void assertSprite(GameplayCaptureSession session, int x, int y) {
        var frame = session.render();
        var terrain = session.render(false);
        int visible = 0;
        for (int py = y - 12; py < y + 12; py++) {
            for (int px = x - 12; px < x + 12; px++) {
                if (frame.argb(px, py) != terrain.argb(px, py)) visible++;
            }
        }
        assertTrue(visible > 100, "missing actor at " + x + ", " + y);
    }

    private record Picture(int frame, CompositeSnapshot world, int[] pixels) {
        static Picture capture(GameplayCaptureSession session) {
            int[] pixels = session.render().pixels();
            var registry = SessionManager.getCurrentGameplayMode().getRewindRegistry();
            return new Picture(GameServices.level().getFrameCounter(), registry.capture(), pixels);
        }

        void rewindAndReplay(GameplayCaptureSession session) {
            var level = GameServices.level();
            session.holdLiveRewind(true);
            for (int i = 0; i < 800 && level.getFrameCounter() > frame - 1; i++) session.step(null);
            session.holdLiveRewind(false);
            assertEquals(frame - 1, level.getFrameCounter());
            assertReplay(session);
        }

        void assertReplay(GameplayCaptureSession session) {
            var from = GameServices.level().getFrameCounter();
            advanceTo(session, frame);
            var actual = capture(session);
            assertArrayEquals(pixels, actual.pixels(), "picture after rewind to " + frame);
            new RewindDeterminismAuditor(message -> fail(message)).report(from, frame, world, actual.world());
        }
    }

    private static void hold(GameplayCaptureSession session, Bk2FrameInput input, int frames) {
        for (int i = 0; i < frames; i++) session.step(input);
    }

    private static void advanceTo(GameplayCaptureSession session, int frame) {
        var level = GameServices.level();
        for (int i = 0; i < 800 && level.getFrameCounter() < frame; i++) session.step(null);
        assertEquals(frame, level.getFrameCounter());
    }

    private static GameplayCaptureSession.Settings settings(int width) {
        return settings(width, "NATIVE");
    }

    private static GameplayCaptureSession.Settings settings(int width, String drawMode) {
        return new GameplayCaptureSession.Settings(width, "sonic", "tails", "off", null, null, null,
                null, true, false, null, null, false, null, false, false, drawMode, "NORMAL");
    }

    private static void launch(GameplayCaptureSession session, GameplayCaptureSession.Settings settings,
                               boolean enabled, boolean skipAll, boolean slot, int up) throws Exception {
        var config = GameServices.configuration();
        var game = MasterTitleScreen.GameEntry.SONIC_3K;
        new LaunchProfileApplier(config).apply(LaunchProfile.stockFor(game).withKnucklesIntro(enabled), game);
        config.setSessionOverride(SonicConfiguration.DISPLAY_COLOR_PROFILE, "RAW_RGB");
        config.setSessionOverride(SonicConfiguration.DISPLAY_COLOR_EXPANSION, "FULL");
        config.setSessionOverride(SonicConfiguration.S3K_SKIP_INTROS, skipAll);
        session.startAtTitle();
        session.boot(RomTestUtils.ensureSonic3kRomAvailable().toPath(), 0, 0, settings);
        var loop = session.loop();
        assertInstanceOf(AbstractDataSelectProvider.class, loop.getDataSelectProvider()).initialize();
        loop.setGameMode(GameMode.DATA_SELECT);
        try (var input = MutatorGameplayCaptureTool.PresentationInput.install(loop)) {
            for (int i = 0; i < 60; i++) session.stepPresentation(null, input);
            if (slot) choose(session, input, RIGHT);
            for (int i = 0; i < up; i++) choose(session, input, UP);
            session.stepPresentation(CONFIRM, input);
            for (int i = 0; i < 600 && loop.getCurrentGameMode() != GameMode.LEVEL; i++) {
                session.stepPresentation(null, input);
            }
        }
        assertEquals(GameMode.LEVEL, loop.getCurrentGameMode());
    }

    private static void choose(GameplayCaptureSession session, MutatorGameplayCaptureTool.PresentationInput input,
                               Bk2FrameInput key) {
        session.stepPresentation(key, input);
        for (int i = 0; i < 24; i++) session.stepPresentation(null, input);
    }
}
