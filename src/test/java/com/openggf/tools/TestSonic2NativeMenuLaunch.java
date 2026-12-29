package com.openggf.tools;

import com.openggf.audio.NullAudioBackend;
import com.openggf.configuration.SonicConfiguration;
import com.openggf.data.RomByteReader;
import com.openggf.debug.playback.Bk2FrameInput;
import com.openggf.game.CrossGameFeatureProvider;
import com.openggf.game.GameMode;
import com.openggf.game.GameServices;
import com.openggf.game.NativeGameStateOps;
import com.openggf.game.TitleScreenProvider;
import com.openggf.game.competition.NativeCompetitionRoster;
import com.openggf.game.session.EngineTiming;
import com.openggf.game.session.SessionManager;
import com.openggf.game.sonic2.Sonic2PlayerArt;
import com.openggf.game.sonic2.levelselect.LevelSelectManager;
import com.openggf.game.sonic2.options.Sonic2NativeModeProvider;
import com.openggf.game.sonic2.scroll.Sonic2ZoneConstants;
import com.openggf.game.sonic2.scroll.SwScrlCpz;
import com.openggf.game.sonic2.titlecard.TitleCardManager;
import com.openggf.game.sonic2.titlecard.TitleCardState;
import com.openggf.game.sonic2.titlescreen.TitleScreenManager;
import com.openggf.graphics.RgbaImage;
import com.openggf.integration.presence.PresenceFormatter;
import com.openggf.integration.presence.RuntimePresenceSnapshotProvider;
import com.openggf.sprites.animation.SpriteAnimationSet;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.File;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import static com.openggf.control.InputActionMasks.ACTION_A;
import static com.openggf.control.InputActionMasks.ACTION_C;
import static com.openggf.sprites.playable.AbstractPlayableSprite.INPUT_DOWN;
import static com.openggf.sprites.playable.AbstractPlayableSprite.INPUT_LEFT;
import static com.openggf.sprites.playable.AbstractPlayableSprite.INPUT_RIGHT;
import static com.openggf.sprites.playable.AbstractPlayableSprite.INPUT_UP;
import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** Exercises the actual title, ROM menu, runtime replacement and production draw owner. */
@RequiresRom(SonicGame.SONIC_2)
class TestSonic2NativeMenuLaunch {
    @Test
    void batchedRippleAndCurvedEmblemMatchTheScissoredTitle() throws Exception {
        var settings = new GameplayCaptureSession.Settings(400, "sonic", "", "off", null, null, null);
        try (var session = new GameplayCaptureSession(settings)) {
            session.startAtTitle();
            session.boot(RomTestUtils.ensureSonic2RomAvailable().toPath(), 0, 0, settings);
            waitForTitle(session);
            var graphics = GameServices.graphics();
            assertTrue(graphics.isInstancedBatchingEnabled());
            var batched = session.render();
            graphics.setInstancedBatchingEnabled(false);
            try {
                assertArrayEquals(batched.pixels(), session.render().pixels());
            } finally {
                graphics.setInstancedBatchingEnabled(true);
            }
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void optionsOnePlayerStartsWithTheRetailContinueCount(boolean enterCheat) throws Exception {
        var settings = new GameplayCaptureSession.Settings(320, "sonic", "", "off", null, null, null);
        try (var session = new GameplayCaptureSession(settings)) {
            session.startAtTitle();
            session.boot(RomTestUtils.ensureSonic2RomAvailable().toPath(), 0, 0, settings);
            if (!enterCheat) {
                NativeGameStateOps.restoreContinues(GameServices.gameState(), 9);
            }
            enterOptions(session);
            assertEquals(0, GameServices.gameState().getContinues(), "title Start clears the old count");
            if (enterCheat) {
                press(session, INPUT_UP, false);
                playOptionsSounds(session, 1, 1, 2, 4);
                assertEquals(15, GameServices.gameState().getContinues(), "Options awarded the cheat");
                press(session, INPUT_DOWN, false);
            }
            press(session, 0, true);
            awaitLevel(session);
            for (int i = 0; i < 30; i++) session.step(null);
            assertEquals(enterCheat ? 15 : 0, GameServices.gameState().getContinues(),
                    "continue count after level setup");
        }
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 1, 2, 3, 4, 5, 6, 7})
    void chemicalPlantCarriesTheRippleAcrossTheReturnToTitleAndLevelSelect(int extraWaits) throws Exception {
        var settings = new GameplayCaptureSession.Settings(320, "sonic", "", "off", null, null, null);
        try (var session = new GameplayCaptureSession(settings)) {
            session.startAtTitle();
            session.boot(RomTestUtils.ensureSonic2RomAvailable().toPath(), 0, 0, settings);
            enterOptions(session);
            press(session, INPUT_RIGHT, false); // Sonic alone.
            press(session, INPUT_UP, false);
            playOptionsSounds(session, 0x19, 0x65, 9, 0x17);
            press(session, INPUT_DOWN, false);
            press(session, 0, true);
            awaitLevel(session);

            var clock = EngineTiming.vIntRunCounter();
            var plant = (SwScrlCpz) GameServices.parallax().getHandler(Sonic2ZoneConstants.ZONE_CPZ);
            assertEquals(0, plant.getRipplePhase(), "Emerald Hill cleared the first title's ripple");
            for (int i = 0; i < 37; i++) session.step(null);
            // Pause_Loop (s2.asm:1595-1608) can service an eighth wait
            // without ever scrolling. A returns to the title with the cheat on.
            press(session, 0, true);
            int held = GameServices.level().getFrameCounter();
            int phase = plant.getRipplePhase();
            long paused = clock.value();
            for (int i = 0; i < 10; i++) session.step(null);
            assertEquals(held, GameServices.level().getFrameCounter());
            assertEquals(paused + 10, clock.value());
            assertEquals(phase, plant.getRipplePhase());
            press(session, 0, ACTION_A, false);
            assertEquals(GameMode.TITLE_SCREEN, session.loop().getCurrentGameMode());
            var title = session.loop().getTitleScreenProvider();
            for (int i = 0; i < 1000 && title.getState() != TitleScreenProvider.State.ACTIVE; i++) {
                session.step(null);
            }
            assertEquals(TitleScreenProvider.State.ACTIVE, title.getState());
            assertEquals(-5, plant.getRipplePhase(), "The title prelude and fades hold the Emerald Hill ripple");
            long first = clock.value();
            press(session, 0, true); // Skip the intro.
            for (int i = 0; i < 13; i++) session.step(null);
            press(session, 0, ACTION_A, true);
            assertEquals(GameMode.LEVEL_SELECT, session.loop().getCurrentGameMode());
            assertEquals(first + 17, clock.value(), "A retained level must not freeze the menu clock");
            int expected = -7; // Sixteen active title services, then one level-select wait.
            assertEquals(expected, plant.getRipplePhase());

            var select = (LevelSelectManager) session.loop().getLevelSelectProvider();
            for (int i = 0; i < 60 && select.getState() != LevelSelectManager.State.ACTIVE; i++) session.step(null);
            assertEquals(LevelSelectManager.State.ACTIVE, select.getState());
            press(session, INPUT_DOWN, false);
            press(session, INPUT_DOWN, false);
            for (int i = 0; i < extraWaits; i++) session.step(null);
            assertEquals(expected, plant.getRipplePhase(), "Level Select holds the ripple");
            long beforeLaunch = clock.value();
            press(session, 0, true);
            var card = (TitleCardManager) session.loop().getTitleCardProvider();
            boolean sawUpload = false, sawBackgroundExit = false;
            for (int i = 0; i < 500 && session.loop().getCurrentGameMode() != GameMode.LEVEL; i++) {
                boolean load = !sawUpload && card.getState() == TitleCardState.ZONE_TILE_UPLOAD;
                boolean exit = card.isFirstBackgroundLeavePass();
                sawUpload |= load;
                sawBackgroundExit |= exit;
                session.step(null);
                assertEquals(beforeLaunch + 3 + i, clock.value(), "Each represented menu and title wait counts once");
                if ((load || exit) && (clock.value() & 7) == 0) expected--;
                assertEquals(expected, plant.getRipplePhase(), "Only the two pre-game scroll calls can advance");
            }
            assertTrue(sawUpload && sawBackgroundExit);
            assertEquals(GameMode.LEVEL, session.loop().getCurrentGameMode());
            assertEquals(Sonic2ZoneConstants.ZONE_CPZ, GameServices.level().getCurrentZone());
            for (int i = 0; i < 8; i++) session.step(null);
            assertEquals(expected - 1, plant.getRipplePhase());
        }
    }

    @Test
    void nativeLevelSelectStartClearsContinues() throws Exception {
        var settings = new GameplayCaptureSession.Settings(320, "sonic", "", "off", null, null, null);
        try (var session = new GameplayCaptureSession(settings)) {
            session.startAtTitle();
            session.boot(RomTestUtils.ensureSonic2RomAvailable().toPath(), 0, 0, settings);
            enterOptions(session);
            press(session, INPUT_UP, false);
            playOptionsSounds(session, 1, 1, 2, 4, 0x19, 0x65, 9, 0x17);
            assertEquals(15, GameServices.gameState().getContinues());
            press(session, 0, true); // Sound-row Start returns through SEGA.
            waitForTitle(session);
            press(session, 0, ACTION_A, true);
            assertEquals(GameMode.LEVEL_SELECT, session.loop().getCurrentGameMode());
            assertEquals(0, GameServices.gameState().getContinues(), "title Start clears the award");

            var levelSelect = (LevelSelectManager) session.loop().getLevelSelectProvider();
            for (int i = 0; i < 60 && levelSelect.getState() != LevelSelectManager.State.ACTIVE; i++) {
                session.step(null);
            }
            assertEquals(LevelSelectManager.State.ACTIVE, levelSelect.getState());
            // Isolate LevelSelect_StartZone's clear from the earlier title clear.
            NativeGameStateOps.restoreContinues(GameServices.gameState(), 15);
            press(session, 0, true);
            awaitLevel(session);
            assertEquals(0, GameServices.gameState().getContinues());
        }
    }

    @Test
    void optionsLaunchKeepsEmeraldsAndSelectedTeamWhileTitleLaunchClearsProgress() throws Exception {
        var settings = new GameplayCaptureSession.Settings(320, "sonic", "", "off", null, null, null);
        try (var session = new GameplayCaptureSession(settings)) {
            session.startAtTitle();
            session.boot(RomTestUtils.ensureSonic2RomAvailable().toPath(), 0, 0, settings);
            assertInstanceOf(NullAudioBackend.class, GameServices.audio().getBackend());
            var configuredMain = GameServices.configuration().getString(SonicConfiguration.MAIN_CHARACTER_CODE);
            var oldWorld = SessionManager.getCurrentWorldSession();
            var oldPlayer = session.player();
            GameServices.gameState().markEmeraldCollected(2);
            GameServices.gameState().consumeCurrentSpecialStageIndexAndAdvance();
            GameServices.gameState().addScore(1230);

            enterOptions(session);
            var modes = GameServices.module().getGameService(Sonic2NativeModeProvider.class);
            press(session, INPUT_RIGHT, false);
            press(session, INPUT_RIGHT, false);
            assertEquals(2, modes.optionsState().playerOption());
            assertNonblank(session.render());
            press(session, 0, true);
            assertEquals(GameMode.LEVEL, session.loop().getCurrentGameMode());
            assertNotSame(oldWorld, SessionManager.getCurrentWorldSession());
            assertNotSame(oldPlayer, session.player(), "capture follows the replacement participant");
            assertEquals("tails", session.player().getCode());
            assertSame(session.player(), GameServices.sprites().getMainPlayable());
            assertSame(session.player(), GameServices.camera().getFocusedSprite());
            assertTrue(GameServices.sprites().getSidekicks().isEmpty());
            assertTrue(GameServices.gameState().hasEmerald(2));
            assertEquals(1, GameServices.gameState().getCurrentSpecialStageIndex());
            assertEquals(0, GameServices.gameState().getScore());
            assertEquals(configuredMain, GameServices.configuration().getString(SonicConfiguration.MAIN_CHARACTER_CODE));
            for (int i = 0; i < 40; i++) session.step(null);
            assertVisiblePlayer(session);

            // Start on sound test follows the native SEGA path. The next title
            // ONE PLAYER retains Player_option but clears the emerald inventory.
            session.loop().initializeTitleScreenMode();
            enterOptions(session);
            assertSame(modes, GameServices.module().getGameService(Sonic2NativeModeProvider.class));
            assertEquals(2, modes.optionsState().playerOption());
            press(session, INPUT_DOWN, false);
            press(session, INPUT_DOWN, false);
            press(session, 0, true);
            assertEquals(GameMode.TITLE_SCREEN, session.loop().getCurrentGameMode());
            waitForTitle(session);
            press(session, 0, true);
            for (int i = 0; i < 500 && session.loop().getCurrentGameMode() != GameMode.LEVEL; i++) {
                session.step(null);
            }
            assertEquals(GameMode.LEVEL, session.loop().getCurrentGameMode());
            assertEquals("tails", session.player().getCode());
            assertEquals(0, GameServices.gameState().getEmeraldCount());
            assertEquals(0, GameServices.gameState().getCurrentSpecialStageIndex());
            assertEquals(configuredMain, GameServices.configuration().getString(SonicConfiguration.MAIN_CHARACTER_CODE));
        }
    }

    @Test
    void titleTwoPlayerOpensTheCompetitionMenuAndStartsATwoHumanAct() throws Exception {
        var settings = new GameplayCaptureSession.Settings(320, "sonic", "", "off", null, null, null);
        try (var session = new GameplayCaptureSession(settings)) {
            session.startAtTitle();
            session.boot(RomTestUtils.ensureSonic2RomAvailable().toPath(), 0, 0, settings);
            enterTwoPlayerMenu(session);
            // LevelSelect2P: Start on the default EHZ cell (s2.asm:11844-11849).
            press(session, 0, true);
            for (int i = 0; i < 600 && session.loop().getCurrentGameMode() != GameMode.COMPETITION; i++) {
                session.step(null);
            }
            assertEquals(GameMode.COMPETITION, session.loop().getCurrentGameMode());
            for (int i = 0; i < 240; i++) session.step(null);
            assertEquals(GameMode.COMPETITION, session.loop().getCurrentGameMode());
            assertNonblank(session.render());
        }
    }

    @Test
    void chemicalPlantDemoReturnsToTheOriginalSegaColours() throws Exception {
        var settings = new GameplayCaptureSession.Settings(320, "sonic", "", "off", null, null, null, null, true, false);
        try (var session = new GameplayCaptureSession(settings)) {
            session.startAtTitle();
            session.boot(RomTestUtils.ensureSonic2RomAvailable().toPath(), 0, 0, settings);
            var bootLogo = heldSegaLogo(session);

            // Let the two-player Emerald Hill demo finish and the next title time out.
            awaitCompetitionAct(session, 2500);
            for (int i = 0; i < 4000 && session.loop().getCurrentGameMode() != GameMode.LEVEL; i++) {
                session.step(null);
            }
            assertEquals(GameMode.LEVEL, session.loop().getCurrentGameMode());
            assertEquals(Sonic2ZoneConstants.ZONE_CPZ, GameServices.level().getCurrentZone());
            for (int i = 0; i < 3000 && session.loop().getCurrentGameMode() != GameMode.TITLE_SCREEN; i++) {
                session.step(null);
            }
            assertEquals(GameMode.TITLE_SCREEN, session.loop().getCurrentGameMode());
            // SegaScreen_Contin (s2.asm:4157-4164) loads PalID_SEGA directly into the active palette.
            assertArrayEquals(bootLogo.pixels(), heldSegaLogo(session).pixels(),
                    "PalLoad_Now replaces the demo's faded colours before the SEGA wipe");
        }
    }

    private static RgbaImage heldSegaLogo(GameplayCaptureSession session) {
        // The wipe has finished and the logo holds while the SEGA sample plays.
        for (int i = 0; i < 120; i++) session.step(null);
        assertEquals(TitleScreenProvider.State.SEGA_LOGO, session.loop().getTitleScreenProvider().getState());
        return session.render();
    }

    @ParameterizedTest
    @ValueSource(strings = {"s1", "s3k"})
    void borrowingLeavesTheTitleDemoAndTwoPlayerActsToTheCartridgesOwnPlayers(String donor) throws Exception {
        File donorRom = donor.equals("s1") ? RomTestUtils.ensureSonic1RomAvailable() : RomTestUtils.ensureSonic3kRomAvailable();
        assumeTrue(donorRom != null, "needs the " + donor + " ROM");
        assertEquals(titleDemoRoute("off", null), titleDemoRoute(donor, donorRom.toPath()), "the demo's route");
        var settings = new GameplayCaptureSession.Settings(320, "sonic", "", donor, donorRom.toPath(), null, null);
        try (var session = new GameplayCaptureSession(settings)) {
            session.startAtTitle();
            session.boot(RomTestUtils.ensureSonic2RomAvailable().toPath(), 0, 0, settings);
            assertTrue(CrossGameFeatureProvider.isActive(), "the visit starts with borrowing on");
            // Left alone, the title plays Emerald Hill's two-player demo first.
            awaitCompetitionAct(session, 2500);
            assertNativePair(session);
            for (int i = 0; i < 3000 && session.loop().getCurrentGameMode() == GameMode.COMPETITION; i++) {
                session.step(null);
            }
            assertEquals(GameMode.TITLE_SCREEN, session.loop().getCurrentGameMode(), "the demo ends at the title");
            assertTrue(CrossGameFeatureProvider.isActive(), "borrowing returns with the title");

            enterTwoPlayerMenu(session);
            press(session, 0, true);
            awaitCompetitionAct(session, 600);
            assertNativePair(session);
        }
    }

    /** Both players' positions for every frame of the title's first demo. */
    private static List<String> titleDemoRoute(String donor, Path donorRom) throws Exception {
        var settings = new GameplayCaptureSession.Settings(320, "sonic", "", donor, donorRom, null, null);
        try (var session = new GameplayCaptureSession(settings)) {
            session.startAtTitle();
            session.boot(RomTestUtils.ensureSonic2RomAvailable().toPath(), 0, 0, settings);
            awaitCompetitionAct(session, 2500);
            var roster = NativeCompetitionRoster.from(SessionManager.getCurrentWorldSession());
            var route = new ArrayList<String>();
            while (session.loop().getCurrentGameMode() == GameMode.COMPETITION && route.size() < 3000) {
                var sonic = roster.player(0);
                var tails = roster.player(1);
                route.add(route.size() + ": " + sonic.getCentreX() + "," + sonic.getCentreY() + " "
                        + tails.getCentreX() + "," + tails.getCentreY());
                session.step(null);
            }
            assertTrue(route.size() > 600, "the demo ran for " + route.size() + " frames");
            return route;
        }
    }

    private static void awaitCompetitionAct(GameplayCaptureSession session, int limit) {
        for (int i = 0; i < limit && session.loop().getCurrentGameMode() != GameMode.COMPETITION; i++) {
            session.step(null);
        }
        assertEquals(GameMode.COMPETITION, session.loop().getCurrentGameMode());
    }

    /** Steps past the title card so both players animate, then checks whose scripts and rules they use. */
    private static void assertNativePair(GameplayCaptureSession session) throws Exception {
        for (int i = 0; i < 240; i++) session.step(null);
        assertEquals(GameMode.COMPETITION, session.loop().getCurrentGameMode());
        assertFalse(CrossGameFeatureProvider.isActive());
        var roster = NativeCompetitionRoster.from(SessionManager.getCurrentWorldSession());
        var art = new Sonic2PlayerArt(RomByteReader.fromRom(GameServices.rom().getRom()));
        for (int slot = 0; slot < 2; slot++) {
            var player = roster.player(slot);
            assertEquals(frames(art.loadForCharacter(player.getCode()).animationSet()),
                    frames(player.getAnimationSet()), player.getCode() + " animations");
            assertSame(GameServices.module().getPolicies().rules(), player.getGameRules(), player.getCode() + " rules");
        }
        assertNonblank(session.render());
    }

    @Test
    void twoPlayerHalfpipeReportsTheStageThroughTheNativeVisitAndResults() throws Exception {
        var settings = new GameplayCaptureSession.Settings(320, "sonic", "", "off", null, null, null);
        try (var session = new GameplayCaptureSession(settings)) {
            session.startAtTitle();
            session.boot(RomTestUtils.ensureSonic2RomAvailable().toPath(), 0, 0, settings);
            enterTwoPlayerMenu(session);
            var presence = new RuntimePresenceSnapshotProvider(session.loop(), GameServices.configuration());
            var formatter = new PresenceFormatter();
            // The bottom-right cell starts the three-stage competition on layout 5.
            press(session, INPUT_DOWN | INPUT_RIGHT, true);
            for (int i = 0; i < 600 && session.loop().getCurrentGameMode() != GameMode.COMPETITION; i++) {
                session.step(null);
            }
            assertEquals(GameMode.COMPETITION, session.loop().getCurrentGameMode());
            assertEquals("2P Special Stage 5", formatter.format(presence.capture(), true, true).state());
            for (int i = 0; i < 11_000 && session.loop().getCurrentGameMode() == GameMode.COMPETITION; i++) {
                session.step(null);
            }
            assertEquals(GameMode.COMPETITION_RESULTS, session.loop().getCurrentGameMode());
            assertEquals("2P Special Stage 5 Results", formatter.format(presence.capture(), true, true).state());
        }
    }

    private static void enterTwoPlayerMenu(GameplayCaptureSession session) {
        var modes = GameServices.module().getGameService(Sonic2NativeModeProvider.class);
        assertTrue(modes.competitionAvailable(), "production qualification offers 2 PLAYER");
        waitForTitle(session);
        press(session, INPUT_DOWN, false);
        assertEquals(1, ((TitleScreenManager) session.loop().getTitleScreenProvider()).getNativeMenuSelection());
        assertNonblank(session.render());
        press(session, 0, true);
        for (int i = 0; i < 8; i++) session.step(null);
        assertEquals(GameMode.TITLE_SCREEN, session.loop().getCurrentGameMode(),
                "2P title stays visible during its 22 ROM fade waits");
        assertEquals(0, session.render().argb(0, 0) & 0xffffff,
                "a pure-blue backdrop fades by its own nonzero channel");
        for (int i = 0; i < 300 && session.loop().getCurrentGameMode() != GameMode.COMPETITION_MENU; i++) {
            session.step(null);
        }
        assertEquals(GameMode.COMPETITION_MENU, session.loop().getCurrentGameMode());
        for (int i = 0; i < 60; i++) session.step(null);
        assertNonblank(session.render());
    }

    @Test
    void japaneseGraphicsChangesOnlyTheMarksAndThePlayerText() throws Exception {
        var overseas = regionalScreens(false);
        var japan = regionalScreens(true);
        assertOnlyAreaChanged(overseas.sega(), japan.sega(), 236, 84, 16, 8, "SEGA trademark");
        assertOnlyAreaChanged(overseas.title(), japan.title(), 248, 112, 16, 8, "title trademark");
        assertOnlyAreaChanged(overseas.team(), japan.team(), 96, 56, 128, 8, "team name");
        assertOnlyAreaChanged(overseas.solo(), japan.solo(), 96, 56, 128, 8, "solo name");
    }

    private record RegionalScreens(RgbaImage sega, RgbaImage title, RgbaImage team, RgbaImage solo) { }

    private static RegionalScreens regionalScreens(boolean japanese) throws Exception {
        var settings = new GameplayCaptureSession.Settings(320, "sonic", "", "off", null, null, null);
        try (var session = new GameplayCaptureSession(settings)) {
            GameServices.configuration().setSessionOverride(SonicConfiguration.DISPLAY_JAPANESE_GRAPHICS, japanese);
            session.startAtTitle();
            session.boot(RomTestUtils.ensureSonic2RomAvailable().toPath(), 0, 0, settings);
            for (int i = 0; i < 120; i++) session.step(null);
            assertEquals(TitleScreenProvider.State.SEGA_LOGO, session.loop().getTitleScreenProvider().getState());
            var sega = session.render();
            waitForTitle(session);
            var title = session.render();
            selectOptions(session);
            var team = session.render();
            press(session, INPUT_RIGHT, false);
            press(session, INPUT_RIGHT, false);
            var modes = GameServices.module().getGameService(Sonic2NativeModeProvider.class);
            assertEquals(!japanese, modes.overseasGraphics());
            assertEquals(2, modes.optionsState().playerOption());
            return new RegionalScreens(sega, title, team, session.render());
        }
    }

    private static void assertOnlyAreaChanged(RgbaImage a, RgbaImage b, int x, int y, int w, int h, String name) {
        boolean changed = false;
        for (int row = 0; row < a.height(); row++) {
            for (int col = 0; col < a.width(); col++) {
                if (a.argb(col, row) == b.argb(col, row)) continue;
                if (col < x || col >= x + w || row < y || row >= y + h) {
                    fail(name + " changed a pixel outside its bounds at " + col + "," + row);
                }
                changed = true;
            }
        }
        assertTrue(changed, name);
    }

    private static Map<Integer, List<Integer>> frames(SpriteAnimationSet animations) {
        var frames = new TreeMap<Integer, List<Integer>>();
        animations.getAllScripts().forEach((id, script) -> frames.put(id, script.frames()));
        return frames;
    }

    private static void enterOptions(GameplayCaptureSession session) {
        waitForTitle(session);
        selectOptions(session);
    }

    private static void selectOptions(GameplayCaptureSession session) {
        // ONE PLAYER -> 2 PLAYER -> OPTIONS: the 2 PLAYER row is offered now that Competition is qualified.
        press(session, INPUT_DOWN, false);
        assertEquals(1, ((TitleScreenManager) session.loop().getTitleScreenProvider()).getNativeMenuSelection());
        press(session, INPUT_DOWN, false);
        assertEquals(2, ((TitleScreenManager) session.loop().getTitleScreenProvider()).getNativeMenuSelection());
        press(session, 0, true);
        assertEquals(GameMode.OPTIONS, session.loop().getCurrentGameMode());
        for (int i = 0; i < 30; i++) session.step(null);
    }

    private static void waitForTitle(GameplayCaptureSession session) {
        for (int i = 0; i < 1000
                && session.loop().getTitleScreenProvider().getState() != TitleScreenProvider.State.ACTIVE; i++) {
            session.step(null);
        }
        assertEquals(TitleScreenProvider.State.ACTIVE, session.loop().getTitleScreenProvider().getState());
        // One Start skips the remaining native character intro; it cannot also launch.
        press(session, 0, true);
        assertEquals(GameMode.TITLE_SCREEN, session.loop().getCurrentGameMode());
    }

    private static void press(GameplayCaptureSession session, int directions, boolean start) {
        press(session, directions, 0, start);
    }

    private static void press(GameplayCaptureSession session, int directions, int actions, boolean start) {
        session.step(new Bk2FrameInput(0, directions, actions, start, "native-menu-test"));
        session.step(null);
    }

    private static void playOptionsSounds(GameplayCaptureSession session, int... sounds) {
        var options = GameServices.module().getGameService(Sonic2NativeModeProvider.class).optionsState();
        for (int sound : sounds) {
            for (int i = 0; i < 64 && options.soundTestValue() != sound; i++) {
                int distance = (sound - options.soundTestValue()) & 0x7F;
                press(session, distance <= 0x40 ? INPUT_RIGHT : INPUT_LEFT, false);
            }
            assertEquals(sound, options.soundTestValue());
            press(session, 0, ACTION_C, false);
        }
    }

    private static void awaitLevel(GameplayCaptureSession session) {
        for (int i = 0; i < 500 && session.loop().getCurrentGameMode() != GameMode.LEVEL; i++) {
            session.step(null);
        }
        assertEquals(GameMode.LEVEL, session.loop().getCurrentGameMode());
    }

    private static void assertNonblank(RgbaImage frame) {
        int color = frame.argb(0, 0);
        int different = 0;
        for (int y = 0; y < frame.height(); y++) for (int x = 0; x < frame.width(); x++) {
            if (frame.argb(x, y) != color) different++;
        }
        assertTrue(different > 1000, "the native screen must draw ROM pixels");
    }

    private static void assertVisiblePlayer(GameplayCaptureSession session) {
        var tiles = session.render(false);
        var full = session.render(true);
        int sx = session.player().getRenderCentreX() - GameServices.camera().getX();
        int sy = session.player().getRenderCentreY() - GameServices.camera().getY();
        int changed = 0;
        for (int y = Math.max(0, sy - 24); y < Math.min(full.height(), sy + 24); y++) {
            for (int x = Math.max(0, sx - 24); x < Math.min(full.width(), sx + 24); x++) {
                if (full.argb(x, y) != tiles.argb(x, y)) changed++;
            }
        }
        assertTrue(changed > 50, "replacement playable pixels expected, changed=" + changed);
    }
}
