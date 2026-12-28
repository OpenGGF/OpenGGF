package com.openggf;

import com.openggf.game.GameId;
import com.openggf.game.GameModule;
import com.openggf.game.RuntimeArtCoordinator;
import com.openggf.game.session.EngineContext;
import com.openggf.game.GameMode;
import com.openggf.game.GameStateManager;
import com.openggf.game.MasterTitleScreen;
import com.openggf.game.TitleCardProvider;
import com.openggf.game.TitleScreenProvider;
import com.openggf.game.CrossGameFeatureProvider;
import com.openggf.audio.AudioManager;
import com.openggf.audio.AudioManagerInternalAccess;
import com.openggf.data.Rom;
import com.openggf.data.RomManager;
import com.openggf.debug.DebugOverlayManager;
import com.openggf.debug.PerformanceProfiler;
import com.openggf.debug.playback.PlaybackDebugManager;
import com.openggf.game.dataselect.DataSelectAction;
import com.openggf.game.dataselect.DataSelectActionType;
import com.openggf.game.save.SaveManager;
import com.openggf.game.save.SaveReason;
import com.openggf.game.save.SaveSessionContext;
import com.openggf.game.save.SelectedTeam;
import com.openggf.game.sonic1.Sonic1GameModule;
import com.openggf.game.sonic1.dataselect.S1DataSelectImageCacheManager;
import com.openggf.game.sonic2.Sonic2GameModule;
import com.openggf.game.sonic2.dataselect.S2DataSelectImageCacheManager;
import com.openggf.game.sonic3k.Sonic3kGameModule;
import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.control.GamepadStateSource;
import com.openggf.control.InputActionMasks;
import com.openggf.control.InputHandler;
import com.openggf.control.InputHandlerInternalAccess;
import com.openggf.control.TouchControlContext;
import com.openggf.control.TouchControls;
import com.openggf.game.nativemenu.NativeExtra;
import com.openggf.game.nativemenu.NativeMenuScreen;
import com.openggf.game.EngineSettingsScreen;
import com.openggf.game.save.SessionSaveRequests;
import com.openggf.game.session.EngineServices;
import com.openggf.game.session.GameplaySessionFactory;
import com.openggf.game.session.GameplayRunPolicy;
import com.openggf.game.session.SessionManager;
import com.openggf.game.session.GameplayModeContext;
import com.openggf.game.session.WorldSession;
import com.openggf.game.timing.HardwareReadinessAdmissionPolicy;
import com.openggf.graphics.GraphicsManager;
import com.openggf.tools.PresentationOffscreenTestContext;
import static com.openggf.platform.gl.GL.*;
import com.openggf.camera.Camera;
import com.openggf.level.LevelManager;
import com.openggf.mods.run.RunEndReason;
import com.openggf.mods.run.RunHost;
import com.openggf.mods.run.RunSpec;
import com.openggf.mods.run.TrackKind;
import com.openggf.sprites.playable.Knuckles;
import com.openggf.sprites.managers.SpriteManager;
import com.openggf.game.RomDetectionService;
import com.openggf.graphics.TilemapGpuRenderer;
import com.openggf.graphics.FadeManager;
import com.openggf.platform.HostCapabilities;
import com.openggf.platform.HostWindow;
import com.openggf.platform.PlatformHost;
import com.openggf.platform.PlatformRuntime;
import com.openggf.platform.gl.GL;
import com.openggf.platform.gl.GlDriver;
import com.openggf.tests.TestEnvironment;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.MockedStatic;

import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.LongConsumer;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.clearInvocations;
import static org.lwjgl.glfw.GLFW.GLFW_GAMEPAD_BUTTON_A;
import static org.lwjgl.glfw.GLFW.GLFW_GAMEPAD_BUTTON_BACK;
import static org.lwjgl.glfw.GLFW.GLFW_GAMEPAD_BUTTON_START;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_SPACE;
import static org.lwjgl.glfw.GLFW.GLFW_PRESS;
import static org.lwjgl.glfw.GLFW.GLFW_RELEASE;

@Isolated
class TestEngine {
    @TempDir
    Path tempDir;

    @Test
    void screenshotRequestIsConsumedWhileTheViewportIsEmpty() throws Exception {
        var engine = newTestEngine(SonicConfigurationService.createStandalone(tempDir), new GraphicsManager());
        try (var ignored = PresentationOffscreenTestContext.openConfigured(
                160, 112, PresentationOffscreenTestContext.LegacyProfile.ENGINE_CORE)) {
            for (int[] size : new int[][] {{0, 0}, {160, 0}, {0, 112}}) {
                setPrivateField(engine, "viewportWidth", size[0]);
                setPrivateField(engine, "viewportHeight", size[1]);
                setPrivateField(engine, "screenshotRequested", true);
                invokePrivateMethod(engine, "captureScreenshotIfRequested", new Class<?>[]{});
                assertEquals(false, getPrivateField(engine, "screenshotRequested"));
            }
        }
    }

    @Test
    void screenshotExcludesBothBarsAndIncludesTheFarCorner() throws Exception {
        var engine = newTestEngine(SonicConfigurationService.createStandalone(tempDir), new GraphicsManager());
        setPrivateField(engine, "viewportX", 40);
        setPrivateField(engine, "viewportY", 24);
        setPrivateField(engine, "viewportWidth", 160);
        setPrivateField(engine, "viewportHeight", 112);
        try (var ignored = PresentationOffscreenTestContext.openConfigured(
                240, 160, PresentationOffscreenTestContext.LegacyProfile.ENGINE_CORE)) {
            glClearColor(0, 0, 0, 1);
            glClear(GL_COLOR_BUFFER_BIT);
            glEnable(GL_SCISSOR_TEST);
            glScissor(40, 24, 160, 112);
            glClearColor(0, 0, 1, 1);
            glClear(GL_COLOR_BUFFER_BIT);
            glScissor(176, 112, 24, 24);
            glClearColor(1, 1, 0, 1);
            glClear(GL_COLOR_BUFFER_BIT);
            glDisable(GL_SCISSOR_TEST);

            var image = engine.captureGameViewport();
            assertEquals(160, image.width());
            assertEquals(112, image.height());
            assertEquals(0x0000FF, image.argb(0, 111) & 0xFFFFFF);
            assertEquals(0xFFFF00, image.argb(159, 0) & 0xFFFFFF);
        }
    }

    @Test
    void tappingBlueSpheresBackRevealsTheShelfWhenTheVisitCannotBeParked() throws Exception {
        var config = SonicConfigurationService.createStandalone(tempDir);
        config.setConfigValue(SonicConfiguration.TEST_MODE_ENABLED, true);
        var engine = newTestEngine(config, new GraphicsManager());
        var loop = engine.getGameLoop();
        loop.setGameMode(GameMode.MASTER_TITLE_SCREEN);
        var title = mock(TitleScreenProvider.class);
        var gameplay = SessionManager.openGameplaySession(new Sonic3kGameModule() {
            @Override public TitleScreenProvider getTitleScreenProvider() { return title; }
        });
        GameplaySessionFactory.attachManagers(gameplay, EngineServices.current());
        loop.setGameplayMode(gameplay);
        engine.setInputHandler(new InputHandler());
        var extra = mock(NativeExtra.class);
        var screen = mock(NativeMenuScreen.class);
        when(screen.mode()).thenReturn(GameMode.BLUE_SPHERES);
        when(extra.open(any())).thenReturn(screen);
        loop.openNativeExtra(extra);
        assertEquals(GameMode.BLUE_SPHERES, engine.getCurrentGameMode());

        var window = mock(HostWindow.class);
        when(window.safeArea()).thenReturn(HostWindow.Insets.NONE);
        var size = new HostWindow.Size(640, 448);
        when(window.size()).thenReturn(size);
        when(window.framebufferSize()).thenReturn(size);
        setPrivateField(engine, "window", window);
        setPrivateField(engine, "touchControls", new TouchControls(GamepadStateSource.noop()));
        GlDriver previous = GL.driver();
        try {
            GL.install(mock(GlDriver.class));
            engine.applyResolvedDisplayDimensions();
            var events = (HostWindow.Events) invokePrivateMethod(engine, "windowEvents", new Class<?>[]{});
            var layout = (TouchControls.Layout) invokePrivateMethod(engine, "touchLayout",
                    new Class<?>[]{TouchControlContext.class}, TouchControlContext.MENU);
            double x = layout.pause().x() * layout.scale();
            double y = layout.pause().y() * layout.scale();
            events.touch(1, HostWindow.TouchAction.DOWN, x, y);
            events.touch(1, HostWindow.TouchAction.UP, x, y);
            for (int frame = 0; frame < 60 && loop.resolveFadeManager().isActive(); frame++) {
                loop.resolveFadeManager().update();
            }
        } finally {
            GL.install(previous);
        }

        assertEquals(GameMode.MASTER_TITLE_SCREEN, engine.getCurrentGameMode());
        assertFalse(loop.resolveFadeManager().isActive());
        assertNull(loop.getNativeMenuScreen());
        verify(screen).reset();
        verify(title, never()).initialize();
    }

    private static HostWindow.Events attachWindow(Engine engine, HostWindow.EventWaiter window) throws Exception {
        when(window.textInput(any())).thenReturn(mock(HostWindow.TextInput.class));
        setPrivateField(engine, "window", window);
        invokePrivateMethod(engine, "installEditorTextInputCallback", new Class<?>[]{});
        return (HostWindow.Events) invokePrivateMethod(engine, "windowEvents", new Class<?>[]{});
    }

    @Test
    void competitionAndArenasKeepActivePollingWhenTheWindowLosesFocus() throws Exception {
        var engine = newTestEngine(SonicConfigurationService.createStandalone(tempDir), mock(GraphicsManager.class));
        engine.setInputHandler(new InputHandler());
        var events = attachWindow(engine, mock(HostWindow.EventWaiter.class));
        var runtime = engine.createLiveFrameRuntime(new Engine.LiveEndpoints(picture -> { }, () -> { },
                interval -> { }, () -> DisplayOutput.UNKNOWN, () -> false, () -> 0));
        var runs = engine.getGameLoop().hostedRuns;
        for (var spec : List.of(new RunSpec("s2", 0, 0, "sonic", GameplayRunPolicy.competition()),
                new RunSpec("s2", 0, 0, "sonic", GameplayRunPolicy.isolatedAct(), null, TrackKind.ARENA))) {
            runs.begin(spec, new RunHost() { });
            try {
                events.focused(false);
                assertFalse(runtime.iterate().waitingForFocus());
                events.iconified(true);
                assertFalse(runtime.iterate().waitingForFocus());
                events.iconified(false);
                events.focused(true);
            } finally {
                runs.end(RunEndReason.LEFT);
            }
        }
        events.focused(false);
        assertTrue(runtime.iterate().waitingForFocus(), "the same window can pause after leaving multiplayer");
    }

    @Test
    void inactiveWaitDispatchesTheRegainBatchWithoutPollingPadsOnUnrelatedEvents() throws Exception {
        var config = SonicConfigurationService.createStandalone(tempDir);
        var engine = newTestEngine(config, mock(GraphicsManager.class));
        var polls = new AtomicInteger();
        var input = new InputHandler(InputBindingFactory.supplier(config), () -> {
            polls.incrementAndGet();
            return List.of();
        });
        engine.setInputHandler(input);
        var window = mock(HostWindow.EventWaiter.class);
        var events = attachWindow(engine, window);
        events.focused(false);
        events.iconified(true);
        var waits = new AtomicInteger();
        doAnswer(call -> {
            switch (waits.incrementAndGet()) {
                case 1 -> events.pointerMoved(12, 15);
                case 2 -> {
                    assertEquals(0, polls.get(), "pointer motion must not trigger a controller scan");
                    events.iconified(false);
                    events.focused(true);
                    events.key(GLFW_KEY_SPACE, GLFW_PRESS, 0);
                    events.key(GLFW_KEY_SPACE, GLFW_RELEASE, 0);
                }
                default -> throw new AssertionError("Focus must end the wait immediately");
            }
            return null;
        }).when(window).waitEvents(anyLong());

        // A distant deadline keeps this callback-driven test independent of host scheduling.
        var idle = new LiveFrameRuntime.Iteration(0, false, System.nanoTime() + 5_000_000_000L, true);
        invokePrivateMethod(engine, "waitForFrameDeadline", new Class<?>[]{LiveFrameRuntime.Iteration.class}, idle);
        assertEquals(2, waits.get());
        assertEquals(1, polls.get(), "sample the controllers once on activation");
        assertFalse(engine.getGameLoop().isPaused());
        var tap = input.capturePhysicalInput().events();
        assertEquals(2, tap.size());
        assertTrue(tap.getFirst().pressed());
        assertTrue(tap.getLast().released());
        assertTrue(input.capturePhysicalInput().events().isEmpty());
        try (var pass = InputHandlerInternalAccess.openInputPass(input)) {
            input.refreshLogicalSnapshot();
            assertEquals(InputActionMasks.ACTION_A, input.logical().player1().actionPressedMask());
        }
    }

    @ParameterizedTest(name = "Start down on return = {0}, down at first frame = {1}")
    @CsvSource({"true, false", "true, true", "false, false", "false, true"})
    void titleCardPausesOnlyForANewStartPressAfterFocusReturns(boolean downAtRegain, boolean downAtFrame)
            throws Exception {
        var config = SonicConfigurationService.createStandalone(tempDir);
        var audio = AudioManagerInternalAccess.createDeviceFreePresentation();
        var engine = newTestEngine(config, new GraphicsManager(), audio);
        var loop = engine.getGameLoop();
        try {
            var gameplay = SessionManager.openGameplaySession(new Sonic2GameModule());
            GameplaySessionFactory.attachManagers(gameplay, EngineServices.current());
            loop.setGameplayMode(gameplay);
            loop.setGameMode(GameMode.TITLE_CARD);
            var title = mock(TitleCardProvider.class);
            when(title.shouldAdvanceVblankClockDuringLockedPhase()).thenReturn(true);
            TitleCardLifecycleTestAccess.provider(loop, title);

            boolean[] buttons = new boolean[GLFW_GAMEPAD_BUTTON_START + 1];
            var input = new InputHandler(InputBindingFactory.supplier(config),
                    () -> List.of(GamepadStateSource.DeviceState.connected(0, "Pad", buttons, 0, 0)));
            engine.setInputHandler(input);
            var window = mock(HostWindow.EventWaiter.class);
            var events = attachWindow(engine, window);
            events.focused(false);
            input.pollPhysicalGamepads();
            doAnswer(call -> {
                buttons[GLFW_GAMEPAD_BUTTON_START] = downAtRegain;
                events.focused(true);
                return null;
            }).when(window).waitEvents(anyLong());

            var idle = new LiveFrameRuntime.Iteration(0, false, System.nanoTime() + 5_000_000_000L, true);
            invokePrivateMethod(engine, "waitForFrameDeadline", new Class<?>[]{LiveFrameRuntime.Iteration.class}, idle);
            // Start is down at the first outer poll. It may be released before the next tick.
            buttons[GLFW_GAMEPAD_BUTTON_START] = true;
            input.pollPhysicalGamepads();
            buttons[GLFW_GAMEPAD_BUTTON_START] = downAtFrame;
            input.pollPhysicalGamepads();
            engine.advanceFrame();

            assertEquals(!downAtRegain, loop.isUserPaused());
        } finally {
            loop.closePresence();
            audio.destroy();
        }
    }

    private enum ViewInterruption { CHORD, RELEASE, OTHER_PAD }

    @ParameterizedTest
    @EnumSource(ViewInterruption.class)
    void pendingViewHoldObservesBriefInterruptionsWhileWaitingForFocus(ViewInterruption interruption) throws Exception {
        var config = SonicConfigurationService.createStandalone(tempDir);
        var engine = newTestEngine(config, new GraphicsManager());
        var loop = engine.getGameLoop();
        var nanos = new AtomicLong();
        boolean[] first = new boolean[GLFW_GAMEPAD_BUTTON_BACK + 1];
        boolean[] second = new boolean[first.length];
        var input = new InputHandler(InputBindingFactory.supplier(config), () -> List.of(
                GamepadStateSource.DeviceState.connected(0, "Xbox", first, 0, 0),
                GamepadStateSource.DeviceState.connected(1, "DualSense", second, 0, 0)), nanos::get);
        engine.setInputHandler(input);
        var window = mock(HostWindow.EventWaiter.class);
        var events = attachWindow(engine, window);
        second[GLFW_GAMEPAD_BUTTON_BACK] = true;
        tickView(loop, nanos, 59);
        var controller = loop.getEscapeToMasterTitleController();
        assertEquals(59 / 60.0, controller.progress());
        events.focused(false);
        assertTrue(loop.isPaused());
        input.pollPhysicalGamepads();

        // The pad changes at 4 and 12 ms without waking the window. Focus returns at 20 ms.
        // Only the engine's polls can observe the interruption before the activation sample.
        long start = nanos.get();
        LongConsumer advance = delay -> {
            long elapsed = Math.min(20_000_000L, nanos.get() - start + delay);
            nanos.set(start + elapsed);
            boolean during = elapsed >= 4_000_000L && elapsed < 12_000_000L;
            first[GLFW_GAMEPAD_BUTTON_A] = during && interruption == ViewInterruption.OTHER_PAD;
            second[GLFW_GAMEPAD_BUTTON_A] = during && interruption == ViewInterruption.CHORD;
            second[GLFW_GAMEPAD_BUTTON_BACK] = !during || interruption != ViewInterruption.RELEASE;
            if (elapsed == 20_000_000L) events.focused(true);
        };
        doAnswer(call -> { advance.accept(2_000_000L); return null; }).when(window).pollEvents();
        doAnswer(call -> { advance.accept(call.getArgument(0)); return null; }).when(window).waitEvents(anyLong());
        var idle = new LiveFrameRuntime.Iteration(0, false, System.nanoTime() + 5_000_000_000L, true);
        invokePrivateMethod(engine, "waitForFrameDeadline", new Class<?>[]{LiveFrameRuntime.Iteration.class}, idle);

        assertFalse(loop.isPaused());
        var changes = input.capturePhysicalInput().events();
        tickView(loop, nanos, 1);
        assertEquals(interruption == ViewInterruption.OTHER_PAD, controller.transitionStarted(),
                "return to the shelf on the first resumed tick");
        assertEquals(2, changes.size(), "the scene still sees both physical edges");
        if (interruption == ViewInterruption.OTHER_PAD) return;

        verify(window).waitEvents(anyLong()); // Back to idle as soon as the original hold ends.
        if (interruption == ViewInterruption.CHORD) {
            tickView(loop, nanos, 60);
            assertFalse(controller.transitionStarted(), "a chord cancels until release");
            second[GLFW_GAMEPAD_BUTTON_BACK] = false;
            tickView(loop, nanos, 1);
            second[GLFW_GAMEPAD_BUTTON_BACK] = true;
            tickView(loop, nanos, 1);
        }
        tickView(loop, nanos, 58);
        assertFalse(controller.transitionStarted());
        tickView(loop, nanos, 1);
        assertTrue(controller.transitionStarted(), "a fresh hold can still return to the shelf");
    }

    private static void tickView(GameLoop loop, AtomicLong nanos, int frames) {
        var input = loop.getInputHandler();
        input.pollPhysicalGamepads();
        for (int i = 0; i < frames; i++) {
            nanos.addAndGet(16_666_667L);
            input.refreshLogicalSnapshot();
            loop.getEscapeToMasterTitleController().update(loop.getCurrentGameMode(), input);
            input.update();
        }
    }

    @Test
    void inactiveWaitStopsOnInterruptionExpiryCloseOrSuspension() throws Exception {
        var engine = newTestEngine(SonicConfigurationService.createStandalone(tempDir), mock(GraphicsManager.class));
        engine.setInputHandler(new InputHandler());
        var window = mock(HostWindow.EventWaiter.class);
        var events = attachWindow(engine, window);
        events.focused(false);
        var signature = new Class<?>[]{LiveFrameRuntime.Iteration.class};
        var expired = new LiveFrameRuntime.Iteration(0, false, System.nanoTime() - 1, true);
        invokePrivateMethod(engine, "waitForFrameDeadline", signature, expired);
        var idle = new LiveFrameRuntime.Iteration(0, false, System.nanoTime() + 5_000_000_000L, true);
        try {
            Thread.currentThread().interrupt();
            invokePrivateMethod(engine, "waitForFrameDeadline", signature, idle);
            assertTrue(Thread.currentThread().isInterrupted());
        } finally {
            Thread.interrupted();
        }
        when(window.shouldClose()).thenReturn(true, false);
        invokePrivateMethod(engine, "waitForFrameDeadline", signature, idle);
        verify(window, never()).waitEvents(anyLong());

        doAnswer(call -> {
            events.lifecycle(HostWindow.Lifecycle.SURFACE_LOST);
            return null;
        }).doThrow(new AssertionError("Suspension must return to the lifecycle owner"))
                .when(window).waitEvents(anyLong());
        invokePrivateMethod(engine, "waitForFrameDeadline", signature, idle);
        verify(window).waitEvents(anyLong());
    }

    @Test
    void touchPauseOpensEvenWhenSurfaceLossPausedGameplayFirst() throws Exception {
        GraphicsManager graphics = mock(GraphicsManager.class);
        when(graphics.getFadeManager()).thenReturn(mock(FadeManager.class));
        Engine engine = newTestEngine(SonicConfigurationService.createStandalone(tempDir), graphics);
        engine.setInputHandler(new InputHandler());
        engine.getGameLoop().setGameMode(GameMode.LEVEL);
        setPrivateField(engine, "touchControls", new TouchControls(GamepadStateSource.noop()));
        HostWindow window = mock(HostWindow.class);
        when(window.focused()).thenReturn(true);
        when(window.framebufferSize()).thenReturn(new HostWindow.Size(640, 448));
        setPrivateField(engine, "window", window);
        var events = (HostWindow.Events) invokePrivateMethod(engine, "windowEvents", new Class<?>[]{});

        events.lifecycle(HostWindow.Lifecycle.SURFACE_LOST);
        assertTrue(engine.getGameLoop().isUserPaused());
        assertNull(getPrivateField(engine, "touchPause"));
        events.lifecycle(HostWindow.Lifecycle.PAUSE);
        Object pauseMenu = getPrivateField(engine, "touchPause");
        assertNotNull(pauseMenu);

        // A pre-GL surface can be regained without trying to reshape it.
        events.lifecycle(HostWindow.Lifecycle.SURFACE_REGAINED);
        events.lifecycle(HostWindow.Lifecycle.RESUME);
        assertTrue(engine.getGameLoop().isUserPaused());
        assertSame(pauseMenu, getPrivateField(engine, "touchPause"));

        setPrivateField(engine, "touchPauseSettings", mock(EngineSettingsScreen.class));
        invokePrivateMethod(engine, "discardAbortedLiveFrame", new Class<?>[]{});
        assertNull(getPrivateField(engine, "touchPause"));
        assertNull(getPrivateField(engine, "touchPauseSettings"));

        events.lifecycle(HostWindow.Lifecycle.PAUSE);
        assertNotNull(getPrivateField(engine, "touchPause"));
        setPrivateField(engine, "touchPauseSettings", mock(EngineSettingsScreen.class));
        events.lifecycle(HostWindow.Lifecycle.SURFACE_LOST);
        engine.returnToMasterTitleScreen();
        assertEquals(GameMode.MASTER_TITLE_SCREEN, engine.getCurrentGameMode());
        assertNull(getPrivateField(engine, "touchPause"));
        assertNull(getPrivateField(engine, "touchPauseSettings"));
    }

    @Test
    void contextLossWhileSuspendedFlushesSavesAndReleasesOwnersWithoutCallingNativeGl() throws Exception {
        GraphicsManager graphics = mock(GraphicsManager.class);
        Engine engine = newTestEngine(SonicConfigurationService.createStandalone(tempDir), graphics);
        engine.getGameLoop().setGameMode(GameMode.MASTER_TITLE_SCREEN);
        HostWindow window = mock(HostWindow.class);
        setPrivateField(engine, "window", window);
        var events = (HostWindow.Events) invokePrivateMethod(engine, "windowEvents", new Class<?>[]{});
        doAnswer(call -> {
            GL.glDeleteTextures(1);
            return null;
        }).when(graphics).cleanup();
        GlDriver previous = GL.driver();
        GlDriver nativeDriver = mock(GlDriver.class);
        GL.install(nativeDriver);
        try (var saves = mockStatic(SessionSaveRequests.class)) {
            events.lifecycle(HostWindow.Lifecycle.PAUSE);
            events.lifecycle(HostWindow.Lifecycle.CONTEXT_LOST);
            saves.verify(SessionSaveRequests::flushPendingSaves, times(2));

            invokePrivateMethod(engine, "cleanup", new Class<?>[]{});
            saves.verify(SessionSaveRequests::flushPendingSaves, times(3));
            verify(graphics).cleanup();
            verify((AudioManager) getPrivateField(engine, "audioManager")).destroy();
            verify(window).close();
            verifyNoInteractions(nativeDriver);
            assertSame(nativeDriver, GL.driver());
        } finally {
            GL.install(previous);
        }
    }

    @Test
    void shaderDownloadCapabilityPreventsStartingDownload() throws Exception {
        Engine engine = newTestEngine(SonicConfigurationService.createStandalone(tempDir), mock(GraphicsManager.class));
        PlatformHost host = mock(PlatformHost.class);
        when(host.capabilities()).thenReturn(HostCapabilities.BASIC);
        PlatformRuntime.install(host);
        try {
            invokePrivateMethod(engine, "startDisplayShaderPackDownload", new Class<?>[]{});
            verify(host, never()).storage();
            assertEquals(false, getPrivateField(engine, "displayShaderPackDownloadInProgress"));
            assertNull(getPrivateField(engine, "displayShaderPackStatus"));
        } finally {
            PlatformRuntime.clear();
        }
    }

    @Test
    void titleAudioBackendReinstallHonorsAudioEnabledLifecycle() throws Exception {
        SonicConfigurationService config = SonicConfigurationService.createStandalone();
        config.setConfigValue(SonicConfiguration.AUDIO_ENABLED, false);
        AudioManager audio = mock(AudioManager.class);
        Engine engine = new Engine(new EngineContext(
                config,
                new GraphicsManager(),
                audio,
                mock(RomManager.class),
                mock(PerformanceProfiler.class),
                mock(DebugOverlayManager.class),
                mock(PlaybackDebugManager.class),
                mock(RomDetectionService.class),
                mock(CrossGameFeatureProvider.class)));
        clearInvocations(audio);

        invokePrivateMethod(engine, "ensureMasterTitleAudioBackend", new Class<?>[]{});
        verify(audio, never()).setBackend(any());

        config.setConfigValue(SonicConfiguration.AUDIO_ENABLED, true);
        invokePrivateMethod(engine, "ensureMasterTitleAudioBackend", new Class<?>[]{});
        verify(audio).setBackend(any());

        clearInvocations(audio);
        invokePrivateMethod(engine, "resetForGameplayFromMasterTitle", new Class<?>[]{});
        GameModule module = mock(GameModule.class);
        invokePrivateMethod(engine, "preparePresentationForLaunch",
                new Class<?>[]{GameModule.class}, module);
        verify(audio).resetState();
        verify(audio).setBackendForLaunch(any());

        clearInvocations(audio);
        invokePrivateMethod(engine, "resetForGameplayFromMasterTitle", new Class<?>[]{});
        invokePrivateMethod(engine, "showStartupRomError", new Class<?>[]{String.class},
                "title reconstruction test");
        verify(audio).ensurePresentationSink();
    }

    @AfterEach
    void tearDown() {
        // Constructing an Engine publishes it into a process-global static.
        // Surefire reuses forks, so leaving it set lets an unrelated later test
        // reach Engine.currentGameLoop() and drive a GL shader compile with no
        // context, which aborts the JVM rather than failing a test.
        Engine.clearGlobalInstance();
        SessionManager.clear();
        EngineServices.configure(EngineContext.fromLegacySingletonsForBootstrap());
    }

    @Test
    void visualTraceReplayActivationKeepsPreparedRenderManagers() throws Exception {
        EngineServices.configure(EngineContext.fromLegacySingletonsForBootstrap());
        TestEnvironment.configureGameModuleFixture(new Sonic2GameModule());
        GameplayModeContext presentation = SessionManager.getCurrentGameplayMode();
        Engine engine = new Engine(EngineServices.current());

        GameplayModeContext replay = presentation;
        replay.activateRecordedHardwareAdmission();

        assertSame(presentation, replay);
        assertTrue(presentation.isGameplayRuntimeReady());
        assertSame(replay, SessionManager.getCurrentGameplayMode());
        assertEquals(HardwareReadinessAdmissionPolicy.RECORDED,
                replay.hardwareTiming().admissionPolicy());
    }

    @Test
    void restoreS3kSaveProgressPreservesExplicitConvertedStateWithoutSuperEmeralds() {
        GameplayModeContext gameplayMode = mock(GameplayModeContext.class);
        GameStateManager gameState = new GameStateManager();
        when(gameplayMode.getGameStateManager()).thenReturn(gameState);

        Engine.restoreGameplayModeFromDataSelectPayload(gameplayMode, Map.of(
                "lives", 3,
                "continues", 0,
                "chaosEmeralds", List.of(0, 1, 2, 3, 4, 5, 6),
                "superEmeralds", List.of(),
                "emeraldsConverted", true));

        assertTrue(gameState.isEmeraldsConverted());
        assertTrue(gameState.getCollectedSuperEmeraldIndices().isEmpty());
    }

    /** docs/skdisasm/sonic3k.asm:17033-17048: zero lives on load costs a continue and gives three lives. */
    @Test
    void restoreSlotAfterGameOverSpendsAContinueAndRestoresThreeLives() {
        GameplayModeContext gameplayMode = mock(GameplayModeContext.class);
        GameStateManager gameState = new GameStateManager();
        when(gameplayMode.getGameStateManager()).thenReturn(gameState);
        WorldSession world = mock(WorldSession.class);
        GameModule module = mock(GameModule.class);
        when(gameplayMode.getWorldSession()).thenReturn(world);
        when(world.getGameModule()).thenReturn(module);
        when(module.getSaveSnapshotProvider()).thenReturn(
                new com.openggf.game.sonic3k.dataselect.S3kSaveSnapshotProvider());

        Engine.restoreGameplayModeFromDataSelectPayload(gameplayMode, Map.of(
                "lives", 0, "continues", 2, "chaosEmeralds", List.of(), "superEmeralds", List.of()));
        assertEquals(3, gameState.getLives());
        assertEquals(1, gameState.getContinues());

        Engine.restoreGameplayModeFromDataSelectPayload(gameplayMode, Map.of(
                "lives", 0, "continues", 0, "chaosEmeralds", List.of(), "superEmeralds", List.of()));
        assertEquals(3, gameState.getLives());
        assertEquals(0, gameState.getContinues(), "subq.b then bcc/clr.b clamps at zero");

        Engine.restoreGameplayModeFromDataSelectPayload(gameplayMode, Map.of(
                "lives", 2, "continues", 0, "chaosEmeralds", List.of(), "superEmeralds", List.of()));
        assertEquals(3, gameState.getLives(), "fewer than three lives with no continues is topped up");

        Engine.restoreGameplayModeFromDataSelectPayload(gameplayMode, Map.of(
                "lives", 2, "continues", 1, "chaosEmeralds", List.of(), "superEmeralds", List.of()));
        assertEquals(2, gameState.getLives(), "lives below three with a continue in hand are kept");
        assertEquals(1, gameState.getContinues());
    }

    @Test
    void restoreS3kSaveProgressPreservesExactMixedRomStates() {
        GameStateManager sourceState = new GameStateManager();
        com.openggf.game.sonic3k.S3kEmeraldProgression.restore(
                sourceState, List.of(0, 2, 1, 3, 0, 1, 2), true);
        GameplayModeContext sourceGameplay = mock(GameplayModeContext.class);
        LevelManager sourceLevel = mock(LevelManager.class);
        GameModule sourceModule = mock(GameModule.class);
        when(sourceGameplay.getGameStateManager()).thenReturn(sourceState);
        when(sourceGameplay.getLevelManager()).thenReturn(sourceLevel);
        when(sourceLevel.getCurrentZone()).thenReturn(7);
        when(sourceLevel.getCurrentAct()).thenReturn(0);
        when(sourceLevel.getGameModule()).thenReturn(sourceModule);
        when(sourceModule.getZoneRegistry()).thenReturn(new com.openggf.game.sonic3k.Sonic3kZoneRegistry());
        SaveSessionContext save = SaveSessionContext.forSlot(
                "s3k", 1, new SelectedTeam("sonic", List.of("tails")), 7, 0);
        Map<String, Object> payload =
                new com.openggf.game.sonic3k.dataselect.S3kSaveSnapshotProvider().capture(
                        SaveReason.PROGRESSION_SAVE,
                        com.openggf.game.save.RuntimeSaveCapture.capture(sourceGameplay, save));

        GameplayModeContext targetGameplay = mock(GameplayModeContext.class);
        GameStateManager gameState = new GameStateManager();
        when(targetGameplay.getGameStateManager()).thenReturn(gameState);
        com.openggf.game.session.WorldSession targetWorld =
                mock(com.openggf.game.session.WorldSession.class);
        GameModule targetModule = mock(GameModule.class);
        when(targetGameplay.getWorldSession()).thenReturn(targetWorld);
        when(targetWorld.getGameModule()).thenReturn(targetModule);
        when(targetModule.getSaveSnapshotProvider()).thenReturn(
                new com.openggf.game.sonic3k.dataselect.S3kSaveSnapshotProvider());
        Engine.restoreGameplayModeFromDataSelectPayload(targetGameplay, payload);

        assertEquals(List.of(0, 2, 1, 3, 0, 1, 2),
                com.openggf.game.sonic3k.S3kEmeraldProgression.from(gameState).states());
        assertEquals(List.of(1, 2, 3, 5, 6), gameState.getCollectedChaosEmeraldIndices());
        assertEquals(List.of(3), gameState.getCollectedSuperEmeraldIndices());
    }

    @Test
    void restoreS3kSaveProgressFallsBackWhenExactStatePayloadIsInvalid() {
        GameplayModeContext gameplayMode = mock(GameplayModeContext.class);
        GameStateManager gameState = new GameStateManager();
        when(gameplayMode.getGameStateManager()).thenReturn(gameState);
        com.openggf.game.session.WorldSession world =
                mock(com.openggf.game.session.WorldSession.class);
        GameModule module = mock(GameModule.class);
        when(gameplayMode.getWorldSession()).thenReturn(world);
        when(world.getGameModule()).thenReturn(module);
        when(module.getSaveSnapshotProvider()).thenReturn(
                new com.openggf.game.sonic3k.dataselect.S3kSaveSnapshotProvider());

        Engine.restoreGameplayModeFromDataSelectPayload(gameplayMode, Map.of(
                "emeraldStates", List.of(0, 4),
                "chaosEmeralds", List.of(1, 4),
                "superEmeralds", List.of(4),
                "emeraldsConverted", true));

        assertEquals(List.of(0, 2, 0, 0, 3, 0, 0),
                com.openggf.game.sonic3k.S3kEmeraldProgression.from(gameState).states());
    }

    @Test
    void drawMasterTitleScreenDoesNotRequireGameplayCamera() throws Exception {
        EngineServices.configure(EngineContext.fromLegacySingletonsForBootstrap());
        Engine engine = new Engine();
        MasterTitleScreen masterTitleScreen = mock(MasterTitleScreen.class);

        setPrivateField(engine, "masterTitleScreen", masterTitleScreen);
        engine.getGameLoop().setGameMode(GameMode.MASTER_TITLE_SCREEN);

        assertDoesNotThrow(engine::draw);
        verify(masterTitleScreen).setProjectionMatrix(engine.getProjectionMatrixBuffer());
        verify(masterTitleScreen).draw();
    }

    @Test
    void renderThreadTasksRunWhenPumped() throws Exception {
        GraphicsManager graphics = new GraphicsManager();
        CompletableFuture<Integer> future = graphics.submitRenderThreadTask(() -> 42);

        assertFalse(future.isDone());

        graphics.runPendingRenderThreadTasks();

        assertTrue(future.isDone());
        assertEquals(42, future.join());
    }

    @Test
    void resetState_discardsPendingRenderThreadTasks() throws Exception {
        GraphicsManager graphics = new GraphicsManager();
        AtomicInteger runs = new AtomicInteger();
        CompletableFuture<Integer> future = graphics.submitRenderThreadTask(() -> runs.incrementAndGet());

        graphics.resetState();
        graphics.runPendingRenderThreadTasks();

        assertEquals(0, runs.get());
        assertTrue(future.isCancelled());
    }

    @Test
    void cleanup_discardsPendingRenderThreadTasks() throws Exception {
        GraphicsManager graphics = new GraphicsManager();
        graphics.initHeadless();
        AtomicInteger runs = new AtomicInteger();
        CompletableFuture<Integer> future = graphics.submitRenderThreadTask(() -> runs.incrementAndGet());

        graphics.cleanup();
        graphics.runPendingRenderThreadTasks();

        assertEquals(0, runs.get());
        assertTrue(future.isCancelled());
    }

    @Test
    void computeIntegerScaleUpperBound_ignoresUnavailableVideoMode() {
        assertNull(Engine.computeIntegerScaleUpperBound(320, 224, null));
        assertNull(Engine.computeIntegerScaleUpperBound(0, 224, 1920, 1080));
        assertEquals(4, Engine.computeIntegerScaleUpperBound(320, 224, 1920, 1080));
        assertEquals(1, Engine.computeIntegerScaleUpperBound(320, 224, 160, 112));
    }

    /**
     * Front-end screens centre their own 320 composition; the end-of-scene flush would add
     * the NATIVE widescreen picture inset on top, so each flushes with the screen-space camera.
     */
    @Test
    void frontEndScreensFlushWithTheScreenSpaceCamera() throws Exception {
        EngineServices.configure(EngineContext.fromLegacySingletonsForBootstrap());
        TestEnvironment.configureGameModuleFixture(new Sonic2GameModule() {
            @Override public com.openggf.game.TitleScreenProvider getTitleScreenProvider() { return null; }
            @Override public com.openggf.game.LevelSelectProvider getLevelSelectProvider() { return null; }
            @Override public com.openggf.game.DataSelectProvider getDataSelectProvider() { return null; }
            @Override public com.openggf.game.SpecialStageProvider getSpecialStageProvider() {
                return mock(com.openggf.game.SpecialStageProvider.class);
            }
        });
        SonicConfigurationService config = SonicConfigurationService.createStandalone(tempDir);
        AtomicInteger screenSpaceFlushes = new AtomicInteger();
        GraphicsManager graphics = new GraphicsManager() {
            @Override
            public void flushScreenSpace() {
                screenSpaceFlushes.incrementAndGet();
            }
        };
        Engine engine = newTestEngine(config, graphics);
        setPrivateField(engine, "camera", mock(Camera.class));
        for (String draw : List.of("drawTitleScreen", "drawLevelSelect", "drawDataSelect", "drawSpecialStage")) {
            int before = screenSpaceFlushes.get();
            invokePrivateMethod(engine, draw, new Class<?>[]{});
            assertEquals(before + 1, screenSpaceFlushes.get(), draw + " flushes in screen space");
        }
    }

    @Test
    void refreshLaunchSessionCachedConfig_updatesDebugViewCacheFromSessionOverride() throws Exception {
        SonicConfigurationService config = SonicConfigurationService.createStandalone(tempDir);
        config.setConfigValue(SonicConfiguration.DEBUG_VIEW_ENABLED, false);
        Engine engine = newTestEngine(config, new GraphicsManager());

        assertFalse((boolean) getPrivateField(engine, "debugViewEnabled"));

        config.setSessionOverride(SonicConfiguration.DEBUG_VIEW_ENABLED, true);
        engine.refreshLaunchSessionCachedConfig();

        assertTrue((boolean) getPrivateField(engine, "debugViewEnabled"));

        config.clearSessionOverrides();
        engine.refreshLaunchSessionCachedConfig();

        assertFalse((boolean) getPrivateField(engine, "debugViewEnabled"));
    }

    @Test
    void readResolvedDisplayDimensionsForLaunch_readsNativeGlobalDimensions() {
        SonicConfigurationService config = SonicConfigurationService.createStandalone(tempDir);
        config.setConfigValue(SonicConfiguration.DISPLAY_ASPECT, "NATIVE_4_3");
        config.resolveDisplayAspect();
        Engine engine = newTestEngine(config, new GraphicsManager());

        Engine.ResolvedDisplayDimensions resolved = engine.readResolvedDisplayDimensionsForLaunch();

        assertEquals(320, resolved.pixelWidth());
        assertEquals(224, resolved.pixelHeight());
        assertEquals(640, resolved.windowWidth());
        assertEquals(448, resolved.windowHeight());
    }

    @Test
    void readResolvedDisplayDimensionsForLaunch_readsPinnedWide169SessionDimensions() {
        SonicConfigurationService config = SonicConfigurationService.createStandalone(tempDir);
        config.setConfigValue(SonicConfiguration.DISPLAY_ASPECT, "NATIVE_4_3");
        config.setSessionOverride(SonicConfiguration.DISPLAY_ASPECT, "WIDE_16_9");
        config.resolveDisplayAspect();
        Engine engine = newTestEngine(config, new GraphicsManager());

        Engine.ResolvedDisplayDimensions resolved = engine.readResolvedDisplayDimensionsForLaunch();

        assertEquals(400, resolved.pixelWidth());
        assertEquals(224, resolved.pixelHeight());
        assertEquals(800, resolved.windowWidth());
        assertEquals(448, resolved.windowHeight());
    }

    @Test
    void readResolvedDisplayDimensionsForLaunch_forcesPinnedUltra219ToNativeInTestMode() {
        SonicConfigurationService config = SonicConfigurationService.createStandalone(tempDir);
        config.setConfigValue(SonicConfiguration.TEST_MODE_ENABLED, true);
        config.setSessionOverride(SonicConfiguration.DISPLAY_ASPECT, "ULTRA_21_9");
        config.resolveDisplayAspect();
        Engine engine = newTestEngine(config, new GraphicsManager());

        Engine.ResolvedDisplayDimensions resolved = engine.readResolvedDisplayDimensionsForLaunch();

        assertEquals(320, resolved.pixelWidth());
    }

    @Test
    void performanceProfilerEligibilityFollowsPerformanceToggleInNativeImages() {
        assertTrue(Engine.shouldEnablePerformanceProfiler(true, false));
        assertFalse(Engine.shouldEnablePerformanceProfiler(false, false));
        assertTrue(Engine.shouldEnablePerformanceProfiler(true, true));
    }

    @Test
    void performanceOverlayCanRenderInSpecialStagesWithoutDebugOverlayGate() {
        assertTrue(Engine.shouldRenderPerformanceOverlay(GameMode.SPECIAL_STAGE, true, false));
        assertTrue(Engine.shouldRenderPerformanceOverlay(GameMode.LEVEL, true, false));
        assertFalse(Engine.shouldRenderPerformanceOverlay(GameMode.SPECIAL_STAGE, false, false));
        assertFalse(Engine.shouldRenderPerformanceOverlay(GameMode.SPECIAL_STAGE, true, true));
    }

    @Test
    void firstMusicFadeAfterResumeContinuesTheGameAudioHistory() {
        var audio = AudioManagerInternalAccess.createDeviceFreePresentation();
        try {
            var engine = newTestEngine(SonicConfigurationService.createStandalone(tempDir), new GraphicsManager(), audio);
            audio.stopMusic();
            var saved = audio.captureLogicalSnapshot();
            var commands = audio.commandTimeline().entries();
            audio.fadeOutMusic(); // Parking starts on the same frame as the snapshot.
            audio.update();
            audio.stopMusic();
            assertTrue(audio.commandTimeline().entries().getLast().frame() > saved.commandTimelineFrame());

            SuspensionTestAccess.binding(engine).capture().restoreAudio(saved);
            audio.fadeOutMusic(); // Leave the resumed screen immediately.

            var resumed = audio.commandTimeline().entries();
            assertEquals(commands, resumed.subList(0, commands.size()));
            assertEquals(commands.size() + 1, resumed.size());
            assertEquals(saved.commandTimelineFrame(), resumed.getLast().frame());
            assertEquals(saved.commandTimelineNextOrder(), resumed.getLast().order());
        } finally {
            audio.destroy();
        }
    }

    @Test
    void firstResumeUsesTheSavedAspectWithoutAnotherMenuVisit() throws Exception {
        var config = SonicConfigurationService.createStandalone(tempDir);
        config.setConfigValue(SonicConfiguration.TEST_MODE_ENABLED, false);
        config.resolveDisplayAspect();
        var graphics = new GraphicsManager();
        var engine = newTestEngine(config, graphics);
        var pausedSettings = com.openggf.game.launch.SuspendedSettings.suspend(config);
        engine.getGameLoop().suspension.park();
        var draft = new com.openggf.configuration.EngineSettingsDraft(config);
        draft.set(SonicConfiguration.DISPLAY_ASPECT, "WIDE_16_9");
        draft.apply();
        var card = new com.openggf.game.MasterTitleEntry.Suspended(
                new com.openggf.game.MasterTitleEntry.Stock(
                        com.openggf.game.MasterTitleScreen.GameEntry.SONIC_2), "Emerald Hill", true);
        SuspensionTestAccess.set(SuspensionTestAccess.visit(engine), "suspendedGame", new SuspendedGame(GameMode.LEVEL,
                new SuspendedGame.Pending(null, card), null, pausedSettings, null));
        SuspensionTestAccess.resumeSuspendedGame(engine);
        assertEquals(400, config.getInt(SonicConfiguration.SCREEN_WIDTH_PIXELS));
        assertEquals(400.0, getPrivateField(engine, "projectionWidth"));
        assertEquals(400, graphics.getProjectionWidth());
        assertEquals(GameMode.LEVEL, engine.getCurrentGameMode());
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(booleans = {false, true})
    void pausedGameSetupAspectReachesTheFirstResumeThroughTheMenu(boolean launchedFromMod) throws Exception {
        var config = SonicConfigurationService.createStandalone(tempDir);
        config.setConfigValue(SonicConfiguration.TEST_MODE_ENABLED, false);
        var entry = com.openggf.game.MasterTitleScreen.GameEntry.SONIC_2;
        var store = new com.openggf.game.launch.LaunchProfileStore(config);
        var nativeProfile = com.openggf.game.launch.LaunchProfile.stockFor(entry)
                .withNext(com.openggf.game.launch.LaunchProfile.Row.WIDESCREEN, entry);
        store.save(entry, nativeProfile);
        new com.openggf.game.launch.LaunchProfileApplier(config).apply(nativeProfile, entry);
        config.resolveDisplayAspect();
        var graphics = new GraphicsManager();
        var engine = newTestEngine(config, graphics);
        var settings = com.openggf.game.launch.SuspendedSettings.suspend(config);
        engine.getGameLoop().suspension.park();
        var mod = launchedFromMod ? new com.openggf.game.MasterTitleEntry.ModGame(
                "sonic-survivors", "Sonic Survivors", "s2", false, java.util.Set.of("sonic", "tails")) : null;
        var card = SuspendedGame.card("s2", GameMode.LEVEL, "Emerald Hill", mod);
        var screen = new com.openggf.game.MasterTitleScreen(config);
        screen.setStateForTest(com.openggf.game.MasterTitleScreen.State.ACTIVE);
        screen.setSuspendedGame(card, 320, 224, new byte[320 * 224 * 4]);
        setPrivateField(engine, "masterTitleScreen", screen);
        SuspensionTestAccess.set(SuspensionTestAccess.visit(engine), "suspendedGame", new SuspendedGame(GameMode.LEVEL,
                new SuspendedGame.Pending(null, card), null, settings, null));
        var input = new com.openggf.control.InputHandler();
        // Game Setup opens on Borrow from. Move past Team to Aspect ratio.
        for (int key : new int[] {org.lwjgl.glfw.GLFW.GLFW_KEY_TAB,
                org.lwjgl.glfw.GLFW.GLFW_KEY_DOWN, org.lwjgl.glfw.GLFW.GLFW_KEY_DOWN,
                org.lwjgl.glfw.GLFW.GLFW_KEY_RIGHT, org.lwjgl.glfw.GLFW.GLFW_KEY_TAB,
                org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER}) {
            input.handleKeyEvent(key, org.lwjgl.glfw.GLFW.GLFW_PRESS);
            screen.update(input);
            input.handleKeyEvent(key, org.lwjgl.glfw.GLFW.GLFW_RELEASE);
            input.update();
            screen.update(input);
        }
        assertEquals("WIDE_16_10", store.load(entry).aspect(), "Game Setup saved the new aspect");
        for (int i = 0; i < 40; i++) screen.update(input);
        engine.getGameLoop().suspension.routeResume(screen);
        assertEquals(GameMode.LEVEL, engine.getCurrentGameMode());
        assertEquals(launchedFromMod ? mod.owner() : null, getPrivateField(engine, "playingCard"));
        assertEquals("WIDE_16_10", store.load(entry).aspect(), "resume must not mask the saved Game Setup profile");
        assertEquals("WIDE_16_10", config.getString(SonicConfiguration.DISPLAY_ASPECT));
        assertEquals((double) com.openggf.configuration.WidescreenAspect.WIDE_16_10.pixelWidth(),
                getPrivateField(engine, "projectionWidth"));
    }

    @Test
    void applyResolvedDisplayDimensionsPreservesCurrentWindowDuringModeTransitions() throws Exception {
        SonicConfigurationService config = SonicConfigurationService.createStandalone(tempDir);
        GraphicsManager graphics = new GraphicsManager();
        TilemapGpuRenderer tilemapRenderer = new TilemapGpuRenderer(320);
        setPrivateField(graphics, "tilemapGpuRenderer", tilemapRenderer);
        Engine engine = newTestEngine(config, graphics);
        setPrivateField(engine, "windowWidth", 640);
        setPrivateField(engine, "windowHeight", 448);

        config.setSessionOverride(SonicConfiguration.DISPLAY_ASPECT, "WIDE_16_9");
        config.resolveDisplayAspect();
        engine.applyResolvedDisplayDimensions();

        assertEquals(400.0, (double) getPrivateField(engine, "realWidth"));
        assertEquals(224.0, (double) getPrivateField(engine, "realHeight"));
        assertEquals(400.0, (double) getPrivateField(engine, "projectionWidth"));
        assertEquals(640, getPrivateField(engine, "windowWidth"));
        assertEquals(448, getPrivateField(engine, "windowHeight"));
        assertEquals(400, graphics.getProjectionWidth());
        assertEquals(25, tilemapRenderer.getVScrollColumnCapacity());
    }

    @Test
    void requiredModuleAspectPinsTheSessionUntilOverridesClear() throws Exception {
        SonicConfigurationService config = SonicConfigurationService.createStandalone(tempDir);
        config.setConfigValue(SonicConfiguration.DISPLAY_ASPECT, "NATIVE_4_3");
        config.resolveDisplayAspect();
        GraphicsManager graphics = new GraphicsManager();
        setPrivateField(graphics, "tilemapGpuRenderer", new TilemapGpuRenderer(320));
        Engine engine = newTestEngine(config, graphics);
        GameModule wide = new com.openggf.game.patch.DelegatingGameModule(new Sonic1GameModule(), "test:wide") {
            @Override public String requiredDisplayAspect() { return "WIDE_16_9"; }
        };

        engine.applyRequiredDisplayAspect(new Sonic1GameModule());
        assertEquals(320, config.getInt(SonicConfiguration.SCREEN_WIDTH_PIXELS), "no requirement keeps the setting");

        engine.applyRequiredDisplayAspect(wide);
        assertEquals(400, config.getInt(SonicConfiguration.SCREEN_WIDTH_PIXELS));
        assertEquals(400.0, (double) getPrivateField(engine, "projectionWidth"));

        config.clearSessionOverrides();
        config.resolveDisplayAspect();
        assertEquals("NATIVE_4_3", config.getString(SonicConfiguration.DISPLAY_ASPECT),
                "only a session override pinned the aspect");
        assertEquals(320, config.getInt(SonicConfiguration.SCREEN_WIDTH_PIXELS), "the master title restores it");

        config.setConfigValue(SonicConfiguration.TEST_MODE_ENABLED, true);
        engine.applyRequiredDisplayAspect(wide);
        assertEquals(320, config.getInt(SonicConfiguration.SCREEN_WIDTH_PIXELS), "trace test mode stays native");
    }

    @Test
    void requiredWideCameraOverridesNativeDrawingOnlyForThatVisit() {
        var stock = new Sonic2GameModule();
        TestEnvironment.configureGameModuleFixture(stock);
        var config = SonicConfigurationService.createStandalone(tempDir);
        config.setConfigValue(SonicConfiguration.DISPLAY_ASPECT, "WIDE_16_9");
        config.setConfigValue(SonicConfiguration.WIDESCREEN_DRAW_MODE, "NATIVE");
        config.resolveDisplayAspect();
        GraphicsManager graphics = mock(GraphicsManager.class);
        when(graphics.getFadeManager()).thenReturn(mock(FadeManager.class));
        Engine engine = newTestEngine(config, graphics);
        Camera camera = SessionManager.getCurrentGameplayMode().getCamera();
        engine.applyResolvedDisplayDimensions();

        engine.applyRequiredDisplayAspect(stock);
        assertEquals(400, config.getInt(SonicConfiguration.SCREEN_WIDTH_PIXELS));
        assertEquals(320, camera.getWidth(), "stock games keep the player's native simulation");

        var wide = new com.openggf.game.patch.DelegatingGameModule(stock, "test:wide") {
            @Override public String requiredDisplayAspect() { return "WIDE_16_9"; }
        };
        engine.applyRequiredDisplayAspect(wide);
        assertEquals(400, camera.getWidth(), "matching display aspect still needs a wide camera");
        assertEquals("EDGE", config.getString(SonicConfiguration.WIDESCREEN_DRAW_MODE));

        engine.getGameLoop().returnToMasterTitle();
        assertEquals(GameMode.MASTER_TITLE_SCREEN, engine.getCurrentGameMode());
        assertEquals("NATIVE", config.getString(SonicConfiguration.WIDESCREEN_DRAW_MODE));
        assertEquals("WIDE_16_9", config.getString(SonicConfiguration.DISPLAY_ASPECT));
    }

    @Test
    void aModuleRequiringSkippedIntrosPinsTheSkipUntilOverridesClear() throws Exception {
        SonicConfigurationService config = SonicConfigurationService.createStandalone(tempDir);
        config.setConfigValue(SonicConfiguration.S3K_SKIP_INTROS, false);
        GraphicsManager graphics = new GraphicsManager();
        setPrivateField(graphics, "tilemapGpuRenderer", new TilemapGpuRenderer(320));
        Engine engine = newTestEngine(config, graphics);
        GameModule railed = new com.openggf.game.patch.DelegatingGameModule(new Sonic1GameModule(), "test:railed") {
            @Override public boolean requiresSkippedActIntros() { return true; }
        };

        engine.applyRequiredDisplayAspect(new Sonic1GameModule());
        assertFalse(config.getBoolean(SonicConfiguration.S3K_SKIP_INTROS), "no requirement keeps the player's setting");

        engine.applyRequiredDisplayAspect(railed);
        assertTrue(config.getBoolean(SonicConfiguration.S3K_SKIP_INTROS), "the module's acts start without intros");

        config.clearSessionOverrides();
        assertFalse(config.getBoolean(SonicConfiguration.S3K_SKIP_INTROS), "the master title restores the setting");
    }

    @Test
    void resolveFramebufferDimensionsAfterWindowResizePrefersActualFramebufferPixels() {
        Engine.FramebufferDimensions dimensions =
                Engine.resolveFramebufferDimensionsAfterWindowResize(800, 448, 1600, 896);

        assertEquals(1600, dimensions.width());
        assertEquals(896, dimensions.height());
    }

    @Test
    void resolveFramebufferDimensionsAfterWindowResizeFallsBackWhenFramebufferUnavailable() {
        Engine.FramebufferDimensions dimensions =
                Engine.resolveFramebufferDimensionsAfterWindowResize(800, 448, 0, 0);

        assertEquals(800, dimensions.width());
        assertEquals(448, dimensions.height());
    }

    @Test
    void failedMasterTitleLaunchRollsBackHostLaunchCachesAfterSessionOverridesClear() throws Exception {
        SonicConfigurationService config = SonicConfigurationService.createStandalone(tempDir);
        config.setConfigValue(SonicConfiguration.TEST_MODE_ENABLED, false);
        config.setConfigValue(SonicConfiguration.DEBUG_VIEW_ENABLED, false);
        config.setConfigValue(SonicConfiguration.DISPLAY_ASPECT, "NATIVE_4_3");
        config.setConfigValue(SonicConfiguration.SCREEN_WIDTH, 640);
        config.setConfigValue(SonicConfiguration.SCREEN_HEIGHT, 448);
        config.setConfigValue(SonicConfiguration.LAUNCH_S2_DEBUG_TOOLS, true);
        config.setConfigValue(SonicConfiguration.LAUNCH_S2_ASPECT, "WIDE_16_9");
        config.resolveDisplayAspect();

        GraphicsManager graphics = new GraphicsManager();
        TilemapGpuRenderer tilemapRenderer = new TilemapGpuRenderer(320);
        setPrivateField(graphics, "tilemapGpuRenderer", tilemapRenderer);
        RomManager romManager = mock(RomManager.class);
        Rom rom = mock(Rom.class);
        when(romManager.getRom()).thenReturn(rom);
        when(rom.readAllBytes()).thenReturn(new byte[] { 0 });
        RomDetectionService romDetection = mock(RomDetectionService.class);
        when(romDetection.detectAndCreateModule(rom)).thenReturn(Optional.empty());
        Engine engine = new Engine(new EngineContext(
                config,
                graphics,
                mock(AudioManager.class),
                romManager,
                mock(PerformanceProfiler.class),
                mock(DebugOverlayManager.class),
                mock(PlaybackDebugManager.class),
                romDetection,
                mock(CrossGameFeatureProvider.class)));

        invokePrivateMethod(engine.getGameLoop(), "doExitMasterTitleScreen",
                new Class<?>[] {String.class, boolean.class}, "s2", false);

        assertFalse(config.hasSessionOverride(SonicConfiguration.DEBUG_VIEW_ENABLED));
        assertFalse(config.hasSessionOverride(SonicConfiguration.DISPLAY_ASPECT));
        assertFalse((boolean) getPrivateField(engine, "debugViewEnabled"));
        assertEquals(320, config.getInt(SonicConfiguration.SCREEN_WIDTH_PIXELS));
        assertEquals(320.0, (double) getPrivateField(engine, "realWidth"));
        assertEquals(224.0, (double) getPrivateField(engine, "realHeight"));
        assertEquals(320.0, (double) getPrivateField(engine, "projectionWidth"));
        assertEquals(640, getPrivateField(engine, "windowWidth"));
        assertEquals(448, getPrivateField(engine, "windowHeight"));
        assertEquals(320, graphics.getProjectionWidth());
        assertEquals(20, tilemapRenderer.getVScrollColumnCapacity());
    }

    @Test
    void sonic1GameModule_exposesWarmupCapableImageCacheManager() {
        EngineServices.configure(EngineContext.fromLegacySingletonsForBootstrap());
        Sonic1GameModule module = new Sonic1GameModule();

        S1DataSelectImageCacheManager manager = module.getGameService(S1DataSelectImageCacheManager.class);
        S1DataSelectImageCacheManager secondLookup = module.getGameService(S1DataSelectImageCacheManager.class);
        Optional<com.openggf.game.startup.DonatedDataSelectWarmupTask> warmup =
                module.getDonatedDataSelectWarmupTask();

        assertNotNull(manager);
        assertTrue(manager instanceof Sonic1GameModule.S1DataSelectImageWarmup);
        assertSame(manager, secondLookup);
        assertTrue(warmup.isPresent());
        assertSame(manager, warmup.orElseThrow());
    }

    @Test
    void sonic2GameModule_exposesWarmupCapableImageCacheManager() {
        EngineServices.configure(EngineContext.fromLegacySingletonsForBootstrap());
        Sonic2GameModule module = new Sonic2GameModule();

        S2DataSelectImageCacheManager manager = module.getGameService(S2DataSelectImageCacheManager.class);
        S2DataSelectImageCacheManager secondLookup = module.getGameService(S2DataSelectImageCacheManager.class);
        Optional<com.openggf.game.startup.DonatedDataSelectWarmupTask> warmup =
                module.getDonatedDataSelectWarmupTask();

        assertNotNull(manager);
        assertTrue(manager instanceof Sonic2GameModule.S2DataSelectImageWarmup);
        assertSame(manager, secondLookup);
        assertTrue(warmup.isPresent());
        assertSame(manager, warmup.orElseThrow());
    }

    @Test
    void initializeGame_runsS1WarmupBeforeStartupModeEntry() throws Exception {
        try (BootstrapHarness harness = createBootstrapHarness(true)) {
            harness.engine.initializeGame();

            assertEquals(1, harness.cacheManager.ensureStartedCalls);
            assertEquals(1, harness.cacheManager.renderTaskRuns.get());
            var order = inOrder(harness.graphics, harness.levelManager);
            order.verify(harness.graphics).runPendingRenderThreadTasks();
            order.verify(harness.levelManager).loadZoneAndActForFreshRuntime(0, 0);
            order.verifyNoMoreInteractions();
        }
    }

    @Test
    void initializeGame_skipsS1WarmupWhenDonationIsInactive() throws Exception {
        try (BootstrapHarness harness = createBootstrapHarness(false)) {
            harness.engine.initializeGame();

            assertEquals(0, harness.cacheManager.ensureStartedCalls);
            assertEquals(0, harness.cacheManager.renderTaskRuns.get());
            var order = inOrder(harness.graphics, harness.levelManager);
            order.verify(harness.graphics).runPendingRenderThreadTasks();
            order.verify(harness.levelManager).loadZoneAndActForFreshRuntime(0, 0);
            order.verifyNoMoreInteractions();
        }
    }

    @Test
    void initializeGame_surfacesUnrecognizedOrCorruptRomOnMasterTitleScreen() throws Exception {
        try (BootstrapHarness harness = createBootstrapHarness(false, Optional.empty())) {
            assertDoesNotThrow(harness.engine::initializeGame);

            assertEquals(GameMode.MASTER_TITLE_SCREEN, harness.engine.getCurrentGameMode());
            assertNotNull(harness.engine.getMasterTitleScreen());
            verify(harness.levelManager, never()).loadZoneAndActForFreshRuntime(0, 0);
        }
    }

    @Test
    void exitMasterTitleScreenFromBootstrapDoesNotRequireActiveWorldSession() throws Exception {
        SessionManager.clear();
        try (BootstrapHarness harness = createBootstrapHarness(false)) {
            MasterTitleScreen masterTitleScreen = mock(MasterTitleScreen.class);
            setPrivateField(harness.engine, "masterTitleScreen", masterTitleScreen);

            assertDoesNotThrow(() -> harness.engine.exitMasterTitleScreen("s2"));

            verify(masterTitleScreen).cleanup();
            verify(harness.graphics).clearPaletteTextures();
            assertEquals("s2", SonicConfigurationService.getInstance()
                    .getConfigValue(SonicConfiguration.DEFAULT_ROM));
        }
    }

    @Test
    void createDataSelectSaveContext_preservesClearSaveStateFromPayload(@TempDir Path saveRoot) throws Exception {
        SaveManager saveManager = new SaveManager(saveRoot);
        saveManager.writeSlot("s3k", 1, Map.of(
                "zone", 6,
                "act", 1,
                "mainCharacter", "sonic",
                "sidekicks", List.of("tails"),
                "lives", 9,
                "continues", 3,
                "chaosEmeralds", List.of(0, 1, 2, 3, 4, 5, 6),
                "superEmeralds", List.of(0, 2),
                "clear", true
        ));

        GameModule module = mock(GameModule.class);
        when(module.getGameId()).thenReturn(GameId.S3K);
        when(module.getGameCode()).thenReturn("s3k");

        DataSelectAction action = new DataSelectAction(
                DataSelectActionType.CLEAR_RESTART,
                1,
                10,
                0,
                new SelectedTeam("sonic", List.of("tails")));

        SaveSessionContext context = Engine.createDataSelectSaveContext(
                module, action, saveManager.readSlotSummary("s3k", 1).payload());

        assertEquals(1, context.activeSlot().orElseThrow());
        assertTrue(context.isClear(), "Clear-save launch context should preserve the clear flag");
        assertEquals("sonic", context.selectedTeam().mainCharacter());
        assertEquals(List.of("tails"), context.selectedTeam().sidekicks());
        assertEquals(10, context.startZone());
        assertEquals(0, context.startAct());
    }

    @Test
    void createDataSelectSaveContext_ignoresNonLoadableSavePayload(@TempDir Path saveRoot) throws Exception {
        SaveManager saveManager = new SaveManager(saveRoot);
        saveManager.writeSlot("s3k", 1, Map.of(
                "zone", 6,
                "act", 1,
                "mainCharacter", "knuckles",
                "sidekicks", List.of("tails"),
                "lives", 9,
                "clear", true
        ));
        Path slot = saveRoot.resolve("s3k").resolve("slot1.json");
        Files.writeString(slot, Files.readString(slot).replace("\"hash\":\"", "\"hash\":\"broken"));

        GameModule module = mock(GameModule.class);
        when(module.getGameId()).thenReturn(GameId.S3K);
        when(module.getGameCode()).thenReturn("s3k");
        DataSelectAction action = new DataSelectAction(
                DataSelectActionType.LOAD_SLOT,
                1,
                0,
                0,
                new SelectedTeam("sonic", List.of()));

        Map<String, Object> loadedPayload = Engine.loadDataSelectPayload(module, action, saveManager);
        assertNull(loadedPayload);
        SaveSessionContext context = Engine.createDataSelectSaveContext(module, action, loadedPayload);

        assertEquals(1, context.activeSlot().orElseThrow());
        assertEquals("sonic", context.selectedTeam().mainCharacter(),
                "non-loadable save payloads must not override the selected launch team");
        assertEquals(0, context.startZone(),
                "non-loadable save payloads must not override the action destination");
        assertFalse(context.isClear(),
                "non-loadable save payloads must not preserve clear-state metadata");
    }

    @Test
    void createDataSelectSaveContext_usesStandaloneModuleNamespace() throws Exception {
        SaveManager saveManager = new SaveManager(com.openggf.tests.TestTempFiles.createTempDirectory("standalone-save"));
        GameModule module = mock(GameModule.class);
        when(module.getGameId()).thenReturn(GameId.STANDALONE);
        when(module.getGameCode()).thenReturn("owner-game");
        DataSelectAction action = new DataSelectAction(
                DataSelectActionType.NO_SAVE_START, 0, 2, 1,
                new SelectedTeam("hero", List.of()));

        SaveSessionContext context = Engine.createDataSelectSaveContext(module, action, saveManager);

        assertEquals("owner-game", context.gameCode());
        assertTrue(context.activeSlot().isEmpty());
    }

    @Test
    void dataSelectLaunchSaveReason_mapsExistingSlotLoad() {
        assertEquals(Optional.of(SaveReason.EXISTING_SLOT_LOAD),
                Engine.dataSelectLaunchSaveReason(DataSelectActionType.LOAD_SLOT));
        assertEquals(Optional.of(SaveReason.NEW_SLOT_START),
                Engine.dataSelectLaunchSaveReason(DataSelectActionType.NEW_SLOT_START));
        assertEquals(Optional.of(SaveReason.CLEAR_RESTART_COMMIT),
                Engine.dataSelectLaunchSaveReason(DataSelectActionType.CLEAR_RESTART));
        assertEquals(Optional.empty(),
                Engine.dataSelectLaunchSaveReason(DataSelectActionType.NO_SAVE_START));
    }

    @Test
    void resolveMainPlayableSprite_prefersSelectedTeamOverConfigDuringGameplay() throws Exception {
        EngineServices.configure(EngineContext.fromLegacySingletonsForBootstrap());
        SonicConfigurationService config = SonicConfigurationService.getInstance();
        config.resetToDefaults();
        config.setConfigValue(SonicConfiguration.MAIN_CHARACTER_CODE, "sonic");

        Engine engine = new Engine();
        SpriteManager spriteManager = mock(SpriteManager.class,
                org.mockito.Mockito.withSettings().useConstructor());
        Camera camera = mock(Camera.class);
        LevelManager levelManager = mock(LevelManager.class);

        Knuckles knuckles = new Knuckles("knuckles", (short) 100, (short) 624);
        when(spriteManager.getSprite("knuckles")).thenReturn(knuckles);

        GameplayModeContext gameplayMode = SessionManager.openGameplaySession(neutralGameModule(),
                SaveSessionContext.noSave("s1", new SelectedTeam("knuckles", List.of()), 0, 0));
        setPrivateField(engine, "gameplayMode", gameplayMode);
        setPrivateField(engine, "spriteManager", spriteManager);
        setPrivateField(engine, "camera", camera);
        setPrivateField(engine, "levelManager", levelManager);

        var method = Engine.class.getDeclaredMethod("resolveMainPlayableSprite");
        method.setAccessible(true);
        Object resolved = method.invoke(engine);

        assertSame(knuckles, resolved);
    }

    private static GameModule neutralGameModule() {
        GameModule module = mock(GameModule.class);
        when(module.createRuntimeArtCoordinator(any())).thenReturn(RuntimeArtCoordinator.NONE);
        return module;
    }

    private static final class TrackingS1ImageCacheManager extends S1DataSelectImageCacheManager
            implements Sonic1GameModule.S1DataSelectImageWarmup,
            com.openggf.game.startup.DonatedDataSelectWarmupTask {
        int ensureStartedCalls;
        final AtomicInteger renderTaskRuns = new AtomicInteger();
        private final GraphicsManager graphics;

        TrackingS1ImageCacheManager(Path cacheRoot, GraphicsManager graphics) {
            super(cacheRoot,
                    SonicConfigurationService.getInstance(),
                    () -> "test-rom-sha",
                    new com.fasterxml.jackson.databind.ObjectMapper());
            this.graphics = graphics;
        }

        @Override
        public synchronized void ensureGenerationStarted() {
            ensureStartedCalls++;
            graphics.submitRenderThreadTask(() -> {
                renderTaskRuns.incrementAndGet();
                return 42;
            });
        }

        @Override
        public void start() {
            ensureGenerationStarted();
        }

        @Override
        public boolean isRunning() {
            return false;
        }
    }

    private static com.openggf.physics.CollisionSystem rewindableCollisionSystemMock() {
        com.openggf.physics.CollisionSystem collisionSystem =
                mock(com.openggf.physics.CollisionSystem.class);
        // The gameplay context registers it for rewind, so it needs the same
        // stable key and a non-null snapshot the real one provides.
        when(collisionSystem.key()).thenReturn("collision-system");
        when(collisionSystem.capture()).thenReturn(
                new com.openggf.game.rewind.snapshot.CollisionSystemSnapshot(0, 0));
        return collisionSystem;
    }

    private BootstrapHarness createBootstrapHarness(boolean donorActive) throws Exception {
        TrackingS1ImageCacheManager cacheManager = new TrackingS1ImageCacheManager(tempDir, spy(new GraphicsManager()));
        Sonic1GameModule module = newSonic1WarmupModule(cacheManager);
        return createBootstrapHarness(donorActive, Optional.of(module), cacheManager);
    }

    private BootstrapHarness createBootstrapHarness(boolean donorActive, Optional<GameModule> detectedModule) throws Exception {
        TrackingS1ImageCacheManager cacheManager = new TrackingS1ImageCacheManager(tempDir, spy(new GraphicsManager()));
        return createBootstrapHarness(donorActive, detectedModule, cacheManager);
    }

    private BootstrapHarness createBootstrapHarness(
            boolean donorActive,
            Optional<GameModule> detectedModule,
            TrackingS1ImageCacheManager suppliedCacheManager) throws Exception {
        SonicConfigurationService config = SonicConfigurationService.getInstance();
        config.resetToDefaults();
        // Bootstrap mocks do not provide gameplay rewind snapshots.
        config.setConfigValue(SonicConfiguration.LIVE_REWIND_ENABLED, false);
        config.setConfigValue(SonicConfiguration.AUDIO_ENABLED, false);
        config.setConfigValue(SonicConfiguration.CROSS_GAME_FEATURES_ENABLED, false);
        config.setConfigValue(SonicConfiguration.CROSS_GAME_SOURCE, donorActive ? "s3k" : "s2");
        if (donorActive) {
            config.setConfigValue(SonicConfiguration.CROSS_GAME_FEATURES_ENABLED, true);
        }
        config.setConfigValue(SonicConfiguration.TITLE_SCREEN_ON_STARTUP, false);
        config.setConfigValue(SonicConfiguration.LEVEL_SELECT_ON_STARTUP, false);
        config.setConfigValue(SonicConfiguration.MAIN_CHARACTER_CODE, "sonic");
        config.setConfigValue(SonicConfiguration.SIDEKICK_CHARACTER_CODE, "");

        GraphicsManager graphics = suppliedCacheManager.graphics;
        RomManager romManager = mock(RomManager.class);
        Rom rom = mock(Rom.class);
        when(romManager.getRom()).thenReturn(rom);
        when(romManager.isRomAvailable()).thenReturn(true);
        when(rom.readAllBytes()).thenReturn(new byte[] { 0 });
        AudioManager audioManager = mock(AudioManager.class);
        PerformanceProfiler profiler = mock(PerformanceProfiler.class);
        DebugOverlayManager debugOverlayManager = mock(DebugOverlayManager.class);
        PlaybackDebugManager playbackDebugManager = mock(PlaybackDebugManager.class);
        RomDetectionService romDetectionService = mock(RomDetectionService.class);
        CrossGameFeatureProvider crossGameFeatureProvider = mock(CrossGameFeatureProvider.class);
        EngineContext services = new EngineContext(config, graphics, audioManager, romManager, profiler,
                debugOverlayManager, playbackDebugManager, romDetectionService, crossGameFeatureProvider);

        TrackingS1ImageCacheManager cacheManager = suppliedCacheManager;

        Camera camera = new Camera();
        SpriteManager spriteManager = mock(SpriteManager.class,
                org.mockito.Mockito.withSettings().useConstructor());
        LevelManager levelManager = mock(LevelManager.class);
        GameStateManager gameState = new GameStateManager();
        doReturn(false).when(spriteManager).addSprite(any());
        doAnswer(invocation -> {
            assertEquals(donorActive ? 1 : 0, cacheManager.renderTaskRuns.get());
            return null;
        }).when(levelManager).loadZoneAndActForFreshRuntime(0, 0);
        when(romDetectionService.detectAndCreateModule(rom)).thenReturn(detectedModule);

        MockedStatic<GameplaySessionFactory> gameplayFactory =
                mockStatic(GameplaySessionFactory.class, CALLS_REAL_METHODS);
        gameplayFactory.when(() -> GameplaySessionFactory.attachManagers(
                        any(GameplayModeContext.class), any(EngineContext.class)))
                .thenAnswer(invocation -> {
                    GameplayModeContext gameplayMode = invocation.getArgument(0);
                    gameplayMode.tearDownManagers();
                    when(spriteManager.rewindSnapshottable()).thenReturn(
                            new com.openggf.game.rewind.RewindSnapshottable<com.openggf.game.rewind.snapshot.SpriteManagerSnapshot>() {
                        @Override
                        public String key() {
                            return "sprites";
                        }

                        @Override
                        public com.openggf.game.rewind.snapshot.SpriteManagerSnapshot capture() {
                            return null;
                        }

                        @Override
                        public void restore(com.openggf.game.rewind.snapshot.SpriteManagerSnapshot snapshot) {
                        }
                    });
                    gameplayMode.attachGameplayManagers(
                            camera,
                            new com.openggf.timer.TimerManager(),
                            gameState,
                            new com.openggf.graphics.FadeManager(),
                            new com.openggf.game.GameRng(com.openggf.game.GameRng.Flavour.S1_S2),
                            new com.openggf.game.solid.DefaultSolidExecutionRegistry());
                    gameplayMode.attachLevelManagers(
                            new com.openggf.level.WaterSystem(),
                            new com.openggf.level.ParallaxManager(),
                            mock(com.openggf.physics.TerrainCollisionManager.class),
                            rewindableCollisionSystemMock(),
                            spriteManager,
                            levelManager);
                    gameplayMode.attachSharedRegistries(
                            new com.openggf.game.zone.ZoneRuntimeRegistry(),
                            new com.openggf.game.palette.PaletteOwnershipRegistry(),
                            new com.openggf.game.animation.AnimatedTileChannelGraph(),
                            new com.openggf.game.render.SpecialRenderEffectRegistry(),
                            new com.openggf.game.render.AdvancedRenderModeController(),
                            new com.openggf.game.mutation.ZoneLayoutMutationPipeline());
                    return null;
                });

        MockedStatic<CrossGameFeatureProvider> donor = mockStatic(CrossGameFeatureProvider.class);
        donor.when(CrossGameFeatureProvider::isS3kDonorActive).thenReturn(donorActive);
        donor.when(CrossGameFeatureProvider::isActive).thenReturn(false);

        return new BootstrapHarness(
                new Engine(services),
                graphics,
                levelManager,
                cacheManager,
                donor,
                gameplayFactory);
    }

    private static Sonic1GameModule newSonic1WarmupModule(TrackingS1ImageCacheManager cacheManager) {
        return new Sonic1GameModule() {
            @Override
            public <T> T getGameService(Class<T> type) {
                if (type == S1DataSelectImageCacheManager.class) {
                    return type.cast(cacheManager);
                }
                return super.getGameService(type);
            }

            @Override
            public Optional<com.openggf.game.startup.DonatedDataSelectWarmupTask> getDonatedDataSelectWarmupTask() {
                return Optional.of(cacheManager);
            }
        };
    }

    private static final class BootstrapHarness implements AutoCloseable {
        final Engine engine;
        final GraphicsManager graphics;
        final LevelManager levelManager;
        final TrackingS1ImageCacheManager cacheManager;
        final MockedStatic<CrossGameFeatureProvider> donor;
        final MockedStatic<GameplaySessionFactory> gameplayFactory;

        BootstrapHarness(Engine engine,
                         GraphicsManager graphics,
                         LevelManager levelManager,
                         TrackingS1ImageCacheManager cacheManager,
                         MockedStatic<CrossGameFeatureProvider> donor,
                         MockedStatic<GameplaySessionFactory> gameplayFactory) {
            this.engine = engine;
            this.graphics = graphics;
            this.levelManager = levelManager;
            this.cacheManager = cacheManager;
            this.donor = donor;
            this.gameplayFactory = gameplayFactory;
        }

        @Override
        public void close() {
            donor.close();
            gameplayFactory.close();
        }
    }

    private static GraphicsManager replaceGraphicsManagerSingleton(GraphicsManager replacement) throws Exception {
        Field field = GraphicsManager.class.getDeclaredField("graphicsManager");
        field.setAccessible(true);
        GraphicsManager previous = (GraphicsManager) field.get(null);
        field.set(null, replacement);
        return previous;
    }

    private static Engine newTestEngine(SonicConfigurationService config, GraphicsManager graphics) {
        return newTestEngine(config, graphics, mock(AudioManager.class));
    }

    private static Engine newTestEngine(SonicConfigurationService config, GraphicsManager graphics, AudioManager audio) {
        return new Engine(new EngineContext(
                config,
                graphics,
                audio,
                mock(RomManager.class),
                mock(PerformanceProfiler.class),
                mock(DebugOverlayManager.class),
                mock(PlaybackDebugManager.class),
                mock(RomDetectionService.class),
                mock(CrossGameFeatureProvider.class)));
    }

    private static Object getPrivateField(Object target, String fieldName) throws Exception {
        Field field = target.getClass().getDeclaredField(fieldName);
        field.setAccessible(true);
        return field.get(target);
    }

    private static Object invokePrivateMethod(
            Object target, String methodName, Class<?>[] parameterTypes, Object... args) throws Exception {
        var method = target.getClass().getDeclaredMethod(methodName, parameterTypes);
        method.setAccessible(true);
        return method.invoke(target, args);
    }

    private static void setPrivateField(Object target, String fieldName, Object value) throws Exception {
        Field field = target.getClass().getDeclaredField(fieldName);
        field.setAccessible(true);
        field.set(target, value);
    }
}
