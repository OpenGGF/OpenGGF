package com.openggf;

import com.openggf.control.InputHandler;
import com.openggf.control.LogicalInputSnapshot;
import com.openggf.debug.playback.Bk2FrameInput;
import com.openggf.game.GameMode;
import com.openggf.game.TitleScreenProvider;
import com.openggf.game.nativemenu.*;
import com.openggf.game.patch.DelegatingGameModule;
import com.openggf.game.session.*;
import com.openggf.game.sonic2.Sonic2GameModule;
import com.openggf.game.sonic2.competition.Sonic2CompetitionVisit;
import com.openggf.graphics.RgbaImage;
import com.openggf.tests.FullReset;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.SingletonResetExtension;
import com.openggf.tests.TestEnvironment;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import com.openggf.tools.GameplayCaptureSession;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import static com.openggf.sprites.playable.AbstractPlayableSprite.INPUT_DOWN;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(SingletonResetExtension.class)
class TestGameLoopNativeMenus {
    @AfterEach
    void closeOwnedRuntime() {
        Engine.clearGlobalInstance();
        SessionManager.clear();
    }

    @Test
    @FullReset
    void touchBackFromBlueSpheresReturnsToTheShelfAndResumesTheSameExtra() throws Exception {
        var fixture = fixture(TitleScreenProvider.TitleScreenAction.OTHER, null);
        var loop = fixture.loop;
        var effects = SuspensionTestAccess.effects();
        when(effects.capture().captureViewportThumbnail()).thenReturn(new RgbaImage(1, 1, new int[]{0xFFFFFFFF}));
        when(effects.capture().thumbnailWidth()).thenReturn(1);
        when(effects.capture().thumbnailHeight()).thenReturn(1);
        loop.suspension.setEffects(effects.binding());
        var extra = mock(NativeExtra.class);
        var screen = mock(NativeMenuScreen.class);
        when(screen.mode()).thenReturn(GameMode.BLUE_SPHERES);
        when(extra.open(any())).thenReturn(screen);
        loop.openNativeExtra(extra);

        loop.touchMenus.backFromTouchScreen();
        loop.suspension.afterScene(effects.capture());
        loop.suspension.betweenFrames(effects.binding());

        assertEquals(GameMode.MASTER_TITLE_SCREEN, loop.getCurrentGameMode());
        assertFalse(loop.resolveFadeManager().isActive());
        when(effects.hub().currentScreen().consumeResumeRequest()).thenReturn(true);
        loop.suspension.betweenFrames(effects.binding());
        assertEquals(GameMode.BLUE_SPHERES, loop.getCurrentGameMode());
        assertSame(screen, loop.getNativeMenuScreen());
        assertFalse(loop.resolveFadeManager().isActive());
        verify(screen, never()).reset();
        verify(fixture.title, never()).initialize();
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.EnumSource(value = GameMode.class, names = {"OPTIONS", "COMPETITION_MENU"})
    void touchBackFromNativeTitleMenusRevealsTheCartridgeTitle(GameMode mode) throws Exception {
        var screen = mock(NativeMenuScreen.class);
        when(screen.mode()).thenReturn(mode);
        var provider = mock(NativeTitleModeProvider.class);
        when(provider.optionsScreen()).thenReturn(screen);
        when(provider.competitionScreen(any())).thenReturn(screen);
        var fixture = fixture(mode == GameMode.OPTIONS ? TitleScreenProvider.TitleScreenAction.OPTIONS
                : TitleScreenProvider.TitleScreenAction.TWO_PLAYER, provider);
        invoke(fixture.loop, "doExitTitleScreen");
        assertEquals(mode, fixture.loop.getCurrentGameMode());

        fixture.loop.touchMenus.backFromTouchScreen();
        var fade = fixture.loop.resolveFadeManager();
        for (int frame = 0; frame < 60 && fade.isActive(); frame++) fade.update();

        assertEquals(GameMode.TITLE_SCREEN, fixture.loop.getCurrentGameMode());
        verify(screen).reset();
        verify(fixture.title).initialize();
        assertFalse(fade.isActive(), () -> "Title hidden by " + fade.getState());
    }

    @Test
    @RequiresRom(SonicGame.SONIC_2)
    void backFromTwoPlayerSelectAfterGameOverRestoresTheCartridgeTitle() throws Exception {
        var settings = new GameplayCaptureSession.Settings(320, "sonic", "", "off", null, null, null);
        try (var session = new GameplayCaptureSession(settings)) {
            session.startAtTitle();
            session.boot(RomTestUtils.ensureSonic2RomAvailable().toPath(), 0, 0, settings);
            var loop = session.loop();
            var titleModule = SessionManager.getCurrentWorldSession().resolvedGameModule();
            var title = loop.getTitleScreenProvider();
            for (int i = 0; i < 1000 && title.getState() != TitleScreenProvider.State.ACTIVE; i++) session.step(null);
            assertEquals(TitleScreenProvider.State.ACTIVE, title.getState());
            var start = new Bk2FrameInput(0, 0, 0, true, "Start");
            session.step(start); // Skip the title intro.
            session.step(null);
            session.step(new Bk2FrameInput(0, INPUT_DOWN, 0, false, "2 Player"));
            session.step(null);
            session.step(start);
            for (int i = 0; i < 100; i++) session.step(null);
            assertEquals(GameMode.COMPETITION_MENU, loop.getCurrentGameMode());
            session.step(start); // Emerald Hill replaces the title world.
            for (int i = 0; i < 300; i++) session.step(null);
            assertEquals(GameMode.COMPETITION, loop.getCurrentGameMode());

            var visit = (Sonic2CompetitionVisit) loop.getNativeMenuScreen();
            // TwoPlayerResultsDone_ZoneOrSpecialStages (s2.asm:10907-10920)
            // sends a game over back to the 2P level select.
            visit.session().deathCardDismissed(0, false);
            session.step(null);
            for (int i = 0; i < 60 && !visit.session().resultsPlcReady(); i++) session.step(null);
            assertEquals(GameMode.COMPETITION_RESULTS, loop.getCurrentGameMode());
            session.step(start);
            session.step(null);
            assertEquals(GameMode.COMPETITION_MENU, loop.getCurrentGameMode());
            loop.touchMenus.backFromTouchScreen();
            for (int i = 0; i < 60 && loop.getCurrentGameMode() != GameMode.TITLE_SCREEN; i++) session.step(null);

            assertEquals(GameMode.TITLE_SCREEN, loop.getCurrentGameMode());
            assertNotNull(loop.touchMenus.touchControlContext(false));
            assertSame(titleModule, SessionManager.getCurrentWorldSession().resolvedGameModule());
            assertSame(SessionManager.getCurrentGameplayMode(), loop.resolveGameplayModeContext());
            session.step(null);
        }
    }

    @Test
    void touchBackFromDataSelectAndLevelSelectResetsProviderAndReturnsToTitle() {
        var input = mock(InputHandler.class);
        when(input.logical()).thenReturn(LogicalInputSnapshot.neutral());
        var title = mock(TitleScreenProvider.class);
        var dataSelect = mock(com.openggf.game.DataSelectProvider.class);
        var levelSelect = mock(com.openggf.game.LevelSelectProvider.class);
        var module = new DelegatingGameModule(new Sonic2GameModule(), "test:back-reset") {
            @Override public TitleScreenProvider getTitleScreenProvider() { return title; }
            @Override public com.openggf.game.DataSelectProvider getDataSelectProvider() { return dataSelect; }
            @Override public com.openggf.game.LevelSelectProvider getLevelSelectProvider() { return levelSelect; }
        };
        SessionManager.openGameplaySession(module);
        var loop = new GameLoop(input);
        loop.setGameplayMode(TestEnvironment.activeGameplayMode());

        loop.setGameMode(GameMode.DATA_SELECT);
        loop.touchMenus.backFromTouchScreen();
        var fade = loop.resolveFadeManager();
        for (int frame = 0; frame < 60 && fade.isActive(); frame++) fade.update();
        assertEquals(GameMode.TITLE_SCREEN, loop.getCurrentGameMode());
        verify(dataSelect).reset();

        loop.setGameMode(GameMode.LEVEL_SELECT);
        loop.touchMenus.backFromTouchScreen();
        for (int frame = 0; frame < 60 && fade.isActive(); frame++) fade.update();
        assertEquals(GameMode.TITLE_SCREEN, loop.getCurrentGameMode());
        verify(levelSelect).reset();
    }

    @Test
    void nativeSessionPublicationRebindsEngineDrawingAndLoopToTheSameNewManagers() throws Exception {
        var fixture = fixture(TitleScreenProvider.TitleScreenAction.OPTIONS,
                mock(NativeTitleModeProvider.class));
        var old = fixture.loop.resolveGameplayModeContext();
        var oldLevel = old.getLevelManager();
        var engine = new Engine(EngineServices.current());
        var bind = Engine.class.getDeclaredMethod("bindGameplayMode", GameplayModeContext.class);
        bind.setAccessible(true);
        bind.invoke(engine, old);
        var replacement = SessionManager.openGameplaySession(new Sonic2GameModule());
        GameplaySessionFactory.attachManagers(replacement, EngineServices.current());

        engine.getGameLoop().publishNativeGameplayMode(replacement);

        assertSame(replacement, field(engine, "gameplayMode"));
        assertSame(replacement.getLevelManager(), field(engine, "levelManager"));
        assertSame(replacement.getSpriteManager(), field(engine, "spriteManager"));
        assertSame(replacement.getCamera(), field(engine, "camera"));
        assertSame(replacement, engine.getGameLoop().resolveGameplayModeContext());
        assertNotSame(oldLevel, replacement.getLevelManager());
    }
    @Test
    void optionsActionEntersActualNativeProviderWithoutLoadingOnePlayerWorld() throws Exception {
        var options = mock(NativeMenuScreen.class);
        when(options.mode()).thenReturn(GameMode.OPTIONS);
        var modeProvider = mock(NativeTitleModeProvider.class);
        when(modeProvider.optionsScreen()).thenReturn(options);
        var fixture = fixture(TitleScreenProvider.TitleScreenAction.OPTIONS, modeProvider);

        var fade = mock(com.openggf.graphics.FadeManager.class);
        fixture.loop.fadeManager = fade;

        invoke(fixture.loop, "doExitTitleScreen");

        assertEquals(GameMode.OPTIONS, fixture.loop.getCurrentGameMode());
        assertSame(options, fixture.loop.getNativeMenuScreen());
        verify(options).initialize();
        verify(fixture.title).consumeExitAction();
        verify(fade, never()).startFadeToBlack(any());
        verify(fade, never()).startFadeFromBlack(any());
        assertNull(fixture.loop.resolveGameplayModeContext().getLevelManager().getCurrentLevel());
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(booleans = {false, true})
    void unavailableOptionsReturnsToTitleWithoutLoadingLevelOrGenericFade(boolean providerPresent)
            throws Exception {
        var fixture = fixture(TitleScreenProvider.TitleScreenAction.OPTIONS,
                providerPresent ? mock(NativeTitleModeProvider.class) : null);
        var fade = mock(com.openggf.graphics.FadeManager.class);
        fixture.loop.fadeManager = fade;

        invoke(fixture.loop, "doExitTitleScreen");

        assertEquals(GameMode.TITLE_SCREEN, fixture.loop.getCurrentGameMode());
        assertNull(fixture.loop.getNativeMenuScreen());
        verify(fixture.title).consumeExitAction();
        verify(fixture.title).initialize();
        assertNull(fixture.loop.resolveGameplayModeContext().getLevelManager().getCurrentLevel());
        verify(fade, never()).startFadeToBlack(any());
        verify(fade, never()).startFadeFromBlack(any());
    }

    @Test
    void competitionVisitReceivesExplicitRootInputAndPublicationCapabilities() throws Exception {
        var competition = mock(NativeMenuScreen.class);
        when(competition.mode()).thenReturn(GameMode.COMPETITION_MENU);
        var provider = mock(NativeTitleModeProvider.class);
        var supplied = new java.util.concurrent.atomic.AtomicReference<NativeMenuHostContext>();
        when(provider.competitionScreen(any(NativeMenuHostContext.class))).thenAnswer(call -> {
            supplied.set(call.getArgument(0));
            return competition;
        });
        var fixture = fixture(TitleScreenProvider.TitleScreenAction.TWO_PLAYER, provider);
        var expectedEngine = EngineServices.current();
        var expectedRoot = SessionManager.getCurrentWorldSession().rootGameModule();
        var oldContext = fixture.loop.resolveGameplayModeContext();
        var oldLevel = oldContext.getLevelManager();

        invoke(fixture.loop, "doExitTitleScreen");

        var context = supplied.get();
        assertNotNull(context);
        assertSame(expectedEngine, context.engine());
        assertSame(expectedRoot, context.rootModule());
        assertSame(fixture.input, context.input());
        verify(competition).initialize();
        var replacement = SessionManager.openGameplaySession(new Sonic2GameModule());
        GameplaySessionFactory.attachManagers(replacement, expectedEngine);
        context.publishMode().accept(replacement);
        assertSame(replacement, fixture.loop.resolveGameplayModeContext());
        assertNotSame(oldLevel, replacement.getLevelManager());
    }

    @Test
    void competitionTokenRequiresConnectedProviderAndCannotStartOrdinaryCoop() throws Exception {
        var fixture = fixture(TitleScreenProvider.TitleScreenAction.TWO_PLAYER,
                mock(NativeTitleModeProvider.class));

        invoke(fixture.loop, "doExitTitleScreen");

        assertEquals(GameMode.TITLE_SCREEN, fixture.loop.getCurrentGameMode());
        assertNull(fixture.loop.getNativeMenuScreen());
        verify(fixture.title).initialize();
        assertNull(fixture.loop.resolveGameplayModeContext().getLevelManager().getCurrentLevel());
    }

    @Test
    void nativeModeIsPublishedOnlyAfterSetupCompletesOutsideTheOutgoingToken() throws Exception {
        var mode = new java.util.concurrent.atomic.AtomicReference<>(GameMode.COMPETITION_RESULTS);
        var competition = mock(NativeMenuScreen.class);
        when(competition.mode()).thenAnswer(ignored -> mode.get());
        when(competition.consumeExit()).thenReturn(NativeMenuScreen.Exit.NONE);
        var provider = mock(NativeTitleModeProvider.class);
        when(provider.competitionScreen(any(NativeMenuHostContext.class))).thenReturn(competition);
        var fixture = fixture(TitleScreenProvider.TitleScreenAction.TWO_PLAYER, provider);
        invoke(fixture.loop, "doExitTitleScreen");
        var lifecycle = fixture.loop.resolveGameplayModeContext().plcFrameLifecycle();
        doAnswer(ignored -> {
            assertEquals(GameMode.COMPETITION_RESULTS, fixture.loop.getCurrentGameMode());
            lifecycle.runLogicalIteration(() -> { }, frame -> {
                GameLoopPlcLifecycle.runPhase(frame,
                        com.openggf.game.resources.PlcLifecyclePhase.LEVEL_TITLE_CARD, () -> { });
                return null;
            });
            mode.set(GameMode.COMPETITION);
            return null;
        }).when(competition).afterFrame();

        fixture.loop.step();

        assertEquals(GameMode.COMPETITION, fixture.loop.getCurrentGameMode());
        verify(competition).update(fixture.input);
        verify(competition).afterFrame();
        verify(fixture.input).update();
    }

    @Test
    void providerMayChangeNativeMenuToArenaAndResultsWithoutRunningTheOrdinaryLevelLoop() throws Exception {
        var competition = mock(NativeMenuScreen.class);
        when(competition.mode()).thenReturn(GameMode.COMPETITION_MENU);
        when(competition.consumeExit()).thenReturn(NativeMenuScreen.Exit.NONE);
        var provider = mock(NativeTitleModeProvider.class);
        when(provider.competitionScreen(any(NativeMenuHostContext.class))).thenReturn(competition);
        var fixture = fixture(TitleScreenProvider.TitleScreenAction.TWO_PLAYER, provider);
        invoke(fixture.loop, "doExitTitleScreen");
        when(competition.mode()).thenReturn(GameMode.COMPETITION);
        invoke(fixture.loop, "updateNativeMenuMode");
        assertEquals(GameMode.COMPETITION_MENU, fixture.loop.getCurrentGameMode());
        invoke(fixture.loop, "completeNativeMenuFrame");
        assertEquals(GameMode.COMPETITION, fixture.loop.getCurrentGameMode());
        when(competition.mode()).thenReturn(GameMode.COMPETITION_RESULTS);
        invoke(fixture.loop, "updateNativeMenuMode");
        assertEquals(GameMode.COMPETITION, fixture.loop.getCurrentGameMode());
        invoke(fixture.loop, "completeNativeMenuFrame");
        assertEquals(GameMode.COMPETITION_RESULTS, fixture.loop.getCurrentGameMode());
        verify(fixture.input, times(2)).update();
        verify(competition, times(2)).update(fixture.input);
    }

    @Test
    void actualMenuPassKeepsPadEdgesAcrossRereadsThenConsumesThemForTheNextTick() throws Exception {
        var config = com.openggf.configuration.SonicConfigurationService.createStandalone();
        config.setConfigValue(com.openggf.configuration.SonicConfiguration.CONTROLLER_ENABLED, true);
        config.setConfigValue(com.openggf.configuration.SonicConfiguration.CONTROLLER_PLAYER1, "auto");
        config.setConfigValue(com.openggf.configuration.SonicConfiguration.CONTROLLER_PLAYER2, "none");
        var held = new java.util.concurrent.atomic.AtomicBoolean(true);
        var input = new InputHandler(InputBindingFactory.supplier(config), () -> {
            var buttons = new boolean[org.lwjgl.glfw.GLFW.GLFW_GAMEPAD_BUTTON_LAST + 1];
            buttons[org.lwjgl.glfw.GLFW.GLFW_GAMEPAD_BUTTON_A] = held.get();
            return java.util.List.of(com.openggf.control.GamepadStateSource.DeviceState.connected(0, "pad", buttons, 0, 0));
        });
        var options = mock(NativeMenuScreen.class);
        when(options.mode()).thenReturn(GameMode.OPTIONS);
        when(options.consumeExit()).thenReturn(NativeMenuScreen.Exit.NONE);
        var provider = mock(NativeTitleModeProvider.class);
        when(provider.optionsScreen()).thenReturn(options);
        var fixture = fixture(TitleScreenProvider.TitleScreenAction.OPTIONS, provider, input);
        invoke(fixture.loop, "doExitTitleScreen");
        var samples = new java.util.ArrayList<LogicalInputSnapshot>();
        doAnswer(call -> {
            var before = input.logical();
            input.refreshLogicalSnapshot();
            assertEquals(before, input.logical(), "the menu must not consume its own pad edge by rereading");
            samples.add(input.logical());
            return null;
        }).when(options).update(input);

        fixture.loop.step();
        fixture.loop.step();

        assertEquals(2, samples.size());
        assertEquals(com.openggf.control.InputActionMasks.ACTION_B, samples.getFirst().player1().actionPressedMask());
        assertEquals(0, samples.getLast().player1().actionPressedMask());
        assertEquals(com.openggf.control.InputActionMasks.ACTION_B, samples.getLast().player1().actionHeldMask());
        assertFalse(input.isAnyKeyJustPressed());
    }

    @Test
    void failingMenuPassReleasesItsScopeAndPreservesTheControllersFinallyAcknowledgment() throws Exception {
        var options = mock(NativeMenuScreen.class);
        when(options.mode()).thenReturn(GameMode.OPTIONS);
        when(options.consumeExit()).thenReturn(NativeMenuScreen.Exit.NONE);
        var provider = mock(NativeTitleModeProvider.class);
        when(provider.optionsScreen()).thenReturn(options);
        var input = new InputHandler();
        var fixture = fixture(TitleScreenProvider.TitleScreenAction.OPTIONS, provider, input);
        invoke(fixture.loop, "doExitTitleScreen");
        input.handleKeyEvent(org.lwjgl.glfw.GLFW.GLFW_KEY_SPACE, org.lwjgl.glfw.GLFW.GLFW_PRESS);
        var failure = new IllegalStateException("menu abort");
        doThrow(failure).when(options).update(input);
        assertSame(failure, assertThrows(IllegalStateException.class, fixture.loop::step));
        assertFalse(input.isPhysicalKeyPressed(org.lwjgl.glfw.GLFW.GLFW_KEY_SPACE),
                "the native menu controller already acknowledged its failed pass in finally");
        doNothing().when(options).update(input);
        fixture.loop.step();
        assertFalse(input.isPhysicalKeyPressed(org.lwjgl.glfw.GLFW.GLFW_KEY_SPACE));
    }

    @Test
    @FullReset
    void aSuspendedLevelIsNotPlayedUntilItResumes() {
        var zones = mock(com.openggf.game.ZoneRegistry.class);
        when(zones.getZoneCount()).thenReturn(1);
        when(zones.zoneKey(0)).thenReturn(com.openggf.game.ZoneKey.mod("island", "bay"));
        SessionManager.openGameplaySession(new DelegatingGameModule(new Sonic2GameModule(), "test:own-zone") {
            @Override public com.openggf.game.ZoneRegistry getZoneRegistry() { return zones; }
        });
        var loop = new GameLoop(mock(InputHandler.class));
        loop.setGameplayMode(TestEnvironment.activeGameplayMode());
        SessionManager.getCurrentWorldSession().setCurrentZone(0);
        assertEquals("island", PlayedZone.owner());

        var left = loop.suspension.park();
        assertNull(PlayedZone.owner(), "the title belongs to the stock game");
        loop.suspension.unpark(left);
        assertEquals("island", PlayedZone.owner());
        loop.setGameMode(GameMode.TITLE_SCREEN);
        assertNull(PlayedZone.owner());
    }

    private static Fixture fixture(TitleScreenProvider.TitleScreenAction action,
                                    NativeTitleModeProvider provider) {
        var input = mock(InputHandler.class);
        when(input.logical()).thenReturn(LogicalInputSnapshot.neutral());
        return fixture(action, provider, input);
    }

    private static Fixture fixture(TitleScreenProvider.TitleScreenAction action,
                                    NativeTitleModeProvider provider, InputHandler input) {
        var title = mock(TitleScreenProvider.class);
        when(title.consumeExitAction()).thenReturn(action, TitleScreenProvider.TitleScreenAction.OTHER);
        var module = new DelegatingGameModule(new Sonic2GameModule(), "test:native-menu") {
            @Override public TitleScreenProvider getTitleScreenProvider() { return title; }
            @Override public <T> T getGameService(Class<T> type) {
                return type == NativeTitleModeProvider.class ? type.cast(provider) : super.getGameService(type);
            }
        };
        SessionManager.openGameplaySession(module);
        var gameplay = TestEnvironment.activeGameplayMode();
        var loop = new GameLoop(input);
        loop.setGameplayMode(gameplay);
        loop.setGameMode(GameMode.TITLE_SCREEN);
        return new Fixture(loop, title, input);
    }

    private static void invoke(GameLoop loop, String name) throws Exception {
        var method = GameLoop.class.getDeclaredMethod(name);
        method.setAccessible(true);
        method.invoke(loop);
    }

    private static Object field(Object owner, String name) throws Exception {
        var field = owner.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field.get(owner);
    }

    private record Fixture(GameLoop loop, TitleScreenProvider title, InputHandler input) { }
}
