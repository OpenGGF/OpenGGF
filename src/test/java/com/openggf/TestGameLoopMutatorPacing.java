package com.openggf;

import com.openggf.audio.AudioManager;
import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.control.InputActionMasks;
import com.openggf.control.InputHandler;
import com.openggf.control.LogicalInputSnapshot;
import com.openggf.game.GameMode;
import com.openggf.game.GameModule;
import com.openggf.game.LevelInputOverlay;
import java.util.concurrent.atomic.AtomicBoolean;
import com.openggf.game.mutators.GameplayMutatorPacing;
import com.openggf.game.mutators.GameplayMutatorPolicy;
import com.openggf.game.session.EngineContext;
import com.openggf.game.session.EngineServices;
import com.openggf.game.session.GameplayModeContext;
import com.openggf.game.session.SessionManager;
import com.openggf.game.session.WorldSessionPolicyAccess;
import com.openggf.game.session.WorldSessionPolicyProvider;
import com.openggf.game.sonic1.Sonic1GameModule;
import com.openggf.game.sonic2.Sonic2GameModule;
import com.openggf.game.sonic3k.Sonic3kGameModule;
import com.openggf.graphics.FadeManager;
import com.openggf.tests.MutatorPhysicsWorld;
import com.openggf.tests.TestEnvironment;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.parallel.Isolated;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.lwjgl.glfw.GLFW.*;

@Isolated
class TestGameLoopMutatorPacing {
    @AfterEach void clear() { SessionManager.clear(); SonicConfigurationService.getInstance().clearSessionOverrides(); }

    @ParameterizedTest @ValueSource(strings = {"s1", "s2", "s3k"})
    void quarterRateSkipsCanonicalBodyAndDeliversReleasedTapExactlyOnce(String game) throws Exception {
        Fixture f = fixture(game, 25, true);
        int jump = SonicConfigurationService.getInstance().getInt(SonicConfiguration.P1_A);
        f.input.handleKeyEvent(jump, GLFW_PRESS);
        f.loop.stepPresentationFrame();
        assertEquals(0, f.loop.admitted.size());
        assertTrue(f.pacing.hasPendingInput());
        f.input.handleKeyEvent(jump, GLFW_RELEASE);
        f.loop.stepPresentationFrame(); f.loop.stepPresentationFrame();
        assertEquals(0, f.loop.admitted.size(), "three host presentations enter no simulation/PLC/VInt body");
        f.loop.stepPresentationFrame();
        assertEquals(1, f.loop.admitted.size());
        assertEquals(0, f.loop.admitted.getFirst().player1().actionHeldMask());
        assertNotEquals(0, f.loop.admitted.getFirst().player1().actionPressedMask());
        assertFalse(f.loop.admitted.getFirst().menuAccept(), "retained gameplay press never repeats a host menu edge");
        for (int i = 0; i < 4; i++) f.loop.stepPresentationFrame();
        assertEquals(0, f.loop.admitted.getLast().player1().actionPressedMask());
        verify(f.audio, atLeastOnce()).setForwardPlaybackRate(0.25);
    }

    @ParameterizedTest @ValueSource(strings = {"s1", "s2", "s3k"})
    void heldRewindBypassesQuarterBudgetAndReleaseResumesWithoutPriorPlayerEdges(String game) throws Exception {
        Fixture f = fixture(game, 25, true);
        var config = SonicConfigurationService.getInstance();
        config.setSessionOverride(SonicConfiguration.LIVE_REWIND_ENABLED, true);
        config.setSessionOverride(SonicConfiguration.LIVE_REWIND_KEY, GLFW_KEY_R);
        int jump = config.getInt(SonicConfiguration.P1_A);
        int rewind = config.getInt(SonicConfiguration.LIVE_REWIND_KEY);
        f.input.handleKeyEvent(jump, GLFW_PRESS);
        f.loop.stepPresentationFrame();
        assertEquals(25, f.pacing.capture().remainder());
        assertTrue(f.pacing.hasPendingInput());
        f.input.handleKeyEvent(jump, GLFW_RELEASE);
        f.input.handleKeyEvent(rewind, GLFW_PRESS);
        f.loop.stepPresentationFrame();
        assertEquals(1, f.loop.admitted.size(), "held rewind reaches the canonical entry immediately");
        assertEquals(25, f.pacing.capture().remainder(), "rewind dispatch does not spend fractional forward time");
        assertFalse(f.pacing.hasPendingInput());
        assertEquals(0, f.loop.admitted.getLast().player1().actionPressedMask());
        verify(f.audio).setForwardPlaybackRate(1.0);
        f.loop.stepPresentationFrame();
        assertEquals(2, f.loop.admitted.size());
        assertEquals(25, f.pacing.capture().remainder());
        f.input.handleKeyEvent(rewind, GLFW_RELEASE);
        f.loop.stepPresentationFrame();
        assertEquals(2, f.loop.admitted.size(), "release resumes the remaining fractional budget");
        assertEquals(50, f.pacing.capture().remainder());
        assertEquals(0, f.pacing.pendingPlayer1().actionPressedMask());
        config.setSessionOverride(SonicConfiguration.LIVE_REWIND_ENABLED, false);
        f.input.handleKeyEvent(rewind, GLFW_PRESS);
        f.loop.stepPresentationFrame();
        assertEquals(2, f.loop.admitted.size(), "a disabled rewind key leaves normal fractional pacing active");
        assertEquals(75, f.pacing.capture().remainder());
        f.input.handleKeyEvent(rewind, GLFW_RELEASE);
        f.loop.stepPresentationFrame();
        assertEquals(3, f.loop.admitted.size());
        assertEquals(0, f.pacing.capture().remainder());
        assertEquals(0, f.loop.admitted.getLast().player1().actionPressedMask());
    }

    @Test void pauseOnSkippedPresentationConsumesHostEdgeAndDoesNotAdvanceRemainderAgain() throws Exception {
        Fixture f = fixture("s2", 25, true);
        int pause = SonicConfigurationService.getInstance().getInt(SonicConfiguration.PAUSE_KEY);
        f.input.handleKeyEvent(pause, GLFW_PRESS);
        f.loop.stepPresentationFrame();
        assertTrue(f.loop.isPaused());
        assertEquals(0, f.loop.admitted.size());
        assertEquals(25, f.pacing.capture().remainder());
        assertFalse(f.pacing.hasPendingInput());
        verify(f.audio).pause();
        verify(f.audio).setForwardPlaybackRate(1.0);
        f.input.handleKeyEvent(pause, GLFW_RELEASE);
        f.loop.stepPresentationFrame();
        assertEquals(25, f.pacing.capture().remainder(), "paused presentation does not consume fractional game time");
    }

    @Test void livePolicyEditAndRestoreKeepFractionAndEdgesWhileModeFadeAndExternalInputStopThePump() throws Exception {
        Fixture f = fixture("s3k", 25, false);
        int jump = SonicConfigurationService.getInstance().getInt(SonicConfiguration.P1_A);
        f.input.handleKeyEvent(jump, GLFW_PRESS);
        f.loop.stepPresentationFrame();
        var snapshot = f.pacing.capture();
        f.input.handleKeyEvent(jump, GLFW_RELEASE);
        f.policy.set(policy(400, false));
        f.loop.stopAfterOne = true;
        f.loop.stepPresentationFrame();
        assertEquals(1, f.loop.admitted.size(), "a mode boundary stops even a four-step presentation");
        assertFalse(f.pacing.hasPendingInput());
        f.loop.stopAfterOne = false; f.loop.setGameMode(GameMode.LEVEL);
        f.pacing.restore(snapshot); f.policy.set(policy(75, false));
        f.loop.stepPresentationFrame();
        assertEquals(2, f.loop.admitted.size());
        assertNotEquals(0, f.loop.admitted.getLast().player1().actionPressedMask());
        assertEquals(0, f.pacing.capture().remainder());
        f.pacing.restore(snapshot); when(f.fade.isActive()).thenReturn(true);
        f.policy.set(policy(400, true)); f.loop.stepPresentationFrame();
        assertEquals(3, f.loop.admitted.size());
        assertEquals(0, f.loop.admitted.getLast().player1().actionPressedMask(), "fade discards pre-fade player edges");
        assertFalse(f.pacing.hasPendingInput());
        when(f.fade.isActive()).thenReturn(false);
        f.input.setLogicalOverride(LogicalInputSnapshot.neutral());
        f.pacing.restore(snapshot);
        int before = f.loop.admitted.size();
        f.loop.stepPresentationFrame();
        assertEquals(before + 1, f.loop.admitted.size(), "explicit tool input admits exactly one canonical tick");
        assertEquals(LogicalInputSnapshot.neutral(), f.loop.admitted.getLast(), "externally supplied input stays exact");
        assertEquals(25, f.pacing.capture().remainder(), "canonical tools/trace do not spend the presentation budget");
        verify(f.audio, never()).setForwardPlaybackRate(0.75);
    }

    @Test void configurationOverlayOpensOnZeroStepAndConsumesPauseWithoutRetainingGameplayInput() throws Exception {
        var modal = new AtomicBoolean();
        var overlay = mock(LevelInputOverlay.class);
        when(overlay.pausesGameplay()).thenAnswer(i -> modal.get());
        when(overlay.handleInput(any())).thenAnswer(i -> { modal.set(true); return true; });
        Fixture f = fixture("s2", 25, true, overlay);
        f.input.handleKeyEvent(SonicConfigurationService.getInstance().getInt(SonicConfiguration.PAUSE_KEY), GLFW_PRESS);
        f.loop.stepPresentationFrame();
        verify(overlay).handleInput(f.input);
        assertEquals(0, f.loop.admitted.size());
        assertTrue(f.loop.isPaused());
        assertFalse(f.pacing.hasPendingInput());
        verify(f.audio).setForwardPlaybackRate(1.0);
    }

    private static GameplayMutatorPolicy policy(int speed, boolean audio) {
        return new GameplayMutatorPolicy(100, 0, 100, 0xC00, speed, audio);
    }

    private static Fixture fixture(String game, int speed, boolean follows) throws Exception {
        return fixture(game, speed, follows, null);
    }

    private static Fixture fixture(String game, int speed, boolean follows, LevelInputOverlay overlay) throws Exception {
        return fixture(game,speed,follows,overlay,null);
    }
    private static Fixture fixture(String game,int speed,boolean follows,LevelInputOverlay overlay,
            com.openggf.game.session.WorldSessionPolicyState child) throws Exception {
        EngineServices.configure(EngineContext.fromLegacySingletonsForBootstrap());
        SonicConfigurationService.getInstance().clearSessionOverrides();
        GameModule nativeModule = switch (game) {
            case "s1" -> new Sonic1GameModule(); case "s3k" -> new Sonic3kGameModule(); default -> new Sonic2GameModule();
        };
        GameModule module = overlay == null ? nativeModule : new com.openggf.game.patch.DelegatingGameModule(nativeModule, "test:overlay-pacing") {
            @Override public <T> T getGameService(Class<T> type) {
                return type == LevelInputOverlay.class ? type.cast(overlay) : super.getGameService(type);
            }
        };
        TestEnvironment.configureGameModuleFixture(module);
        // This pacing-only mock has no level/snapshot installation. Rewind
        // cases explicitly enable their held-key interception below.
        SonicConfigurationService.getInstance().setSessionOverride(SonicConfiguration.LIVE_REWIND_ENABLED, false);
        var policy = new AtomicReference<>(policy(speed, follows));
        var world = MutatorPhysicsWorld.create(policy::get,com.openggf.game.mutators.LevelMutatorPolicy.STOCK,child);
        var context = mock(GameplayModeContext.class);
        when(context.getWorldSession()).thenReturn(world);
        when(context.isGameplayRuntimeReady()).thenReturn(true);
        var pacing = WorldSessionPolicyAccess.getService(world, GameplayMutatorPacing.class);
        InputHandler input = new InputHandler(InputBindingFactory.supplier(SonicConfigurationService.getInstance()));
        PumpLoop loop = new PumpLoop(input);
        var audio = mock(AudioManager.class); var fade = mock(FadeManager.class);
        set(loop, "gameplayMode", context); set(loop, "audioManager", audio); set(loop, "fadeManager", fade);
        if(child!=null) {
            var level=mock(com.openggf.level.LevelManager.class);
            when(context.getLevelManager()).thenReturn(level);when(level.getWorldSession()).thenReturn(world);
            set(loop,"levelManager",level);
        }
        loop.setGameMode(GameMode.LEVEL);
        return new Fixture(loop, input, pacing, policy, audio, fade);
    }

    @Test void observerMenusStayOutsideTheHostedHudFade() throws Exception {
        var probe = new PresentationProbe();
        var f = fixture("s2", 100, false, null, probe);
        Engine.renderOverlayAndFade(f.loop, null);
        assertEquals(0, probe.draws);
        f.loop.renderWorldPolicyOverlay();
        assertEquals(1, probe.draws);
    }

    @Test void observerGetsOneEligiblePresentationAcrossZeroAndMultipleNativeTicks() throws Exception {
        var probe=new PresentationProbe();
        Fixture f=fixture("s3k",25,false,null,probe);
        f.loop.stepPresentationFrame();
        assertEquals(0,f.loop.admitted.size());
        assertEquals(List.of(com.openggf.game.GameplayObservation.Phase.ACTIVE),probe.phases);
        f.policy.set(policy(400,false));f.loop.stepPresentationFrame();
        assertEquals(4,f.loop.admitted.size());
        assertEquals(2,probe.phases.size(),"multiple native ticks share one presentation observation");
    }
    @Test void modalHoldStopsNativeTicksAndPauseAdmissionFreezesItsPresentationClock() throws Exception {
        var probe=new PresentationProbe();probe.held=true;
        Fixture f=fixture("s3k",25,false,null,probe);
        f.loop.stepPresentationFrame();
        assertTrue(f.loop.admitted.isEmpty());assertEquals(0,f.pacing.capture().remainder());
        assertEquals(List.of(com.openggf.game.GameplayObservation.Phase.HELD),probe.phases);
        int pause=SonicConfigurationService.getInstance().getInt(SonicConfiguration.PAUSE_KEY);
        f.input.handleKeyEvent(pause,GLFW_PRESS);f.loop.stepPresentationFrame();
        assertTrue(f.loop.isPaused());assertTrue(f.loop.admitted.isEmpty());
        assertEquals(com.openggf.game.GameplayObservation.Phase.PAUSED,probe.phases.getLast());
        assertEquals(0,f.pacing.capture().remainder());
    }

    @Test void parkedWorldDoesNotDrawOverTheHubAndResumesItsOverlay() {
        EngineServices.configure(EngineContext.fromLegacySingletonsForBootstrap());
        var probe = new PresentationProbe();
        var module = new com.openggf.game.patch.DelegatingGameModule(new Sonic2GameModule(), "test:overlay") {
            @Override public <T> T getGameService(Class<T> type) {
                if (type == WorldSessionPolicyProvider.class) {
                    return type.cast((WorldSessionPolicyProvider) world -> probe);
                }
                return super.getGameService(type);
            }
        };
        TestEnvironment.configureGameModuleFixture(module);
        GameLoop loop = new GameLoop(new InputHandler());
        loop.setGameMode(GameMode.LEVEL);
        loop.renderWorldPolicyOverlay();
        assertEquals(1, probe.draws);

        var oldMode = loop.suspension.park();
        assertEquals(GameMode.MASTER_TITLE_SCREEN, loop.getCurrentGameMode());
        loop.renderWorldPolicyOverlay();
        assertEquals(1, probe.draws, "the suspended world still exists but its overlay belongs to the game");

        loop.suspension.unpark(oldMode);
        loop.renderWorldPolicyOverlay();
        assertEquals(2, probe.draws);
    }

    private static final class PresentationProbe implements com.openggf.game.session.WorldSessionPolicyState,
            com.openggf.game.rewind.RewindSnapshottable<Boolean> {
        boolean held;final List<com.openggf.game.GameplayObservation.Phase> phases=new ArrayList<>();
        int draws;
        @Override public void drawOverlay(com.openggf.mods.ui.PixelCanvas canvas) { draws++; }
        public <T>T getService(Class<T>type){return null;}
        public com.openggf.game.rewind.RewindSnapshottable<?> rewindAdapter(){return this;}
        public String key(){return "presentation-probe";}
        public Boolean capture(){return held;}
        public void restore(Boolean value){held=value;}
        public void onPresentation(GameplayModeContext context,LogicalInputSnapshot input,com.openggf.game.GameplayObservation.Phase phase){phases.add(phase);}
        public boolean holdsGameplay(){return held;}
        public void beforeAssembly(com.openggf.game.LevelLoadCause cause){}
        public void bindRoster(com.openggf.sprites.managers.SpriteManager sprites){}
        public void failedAssembly(com.openggf.game.LevelLoadCause cause){}
        public void closeScreens(){}
        public void retire(){}
    }

    private static void set(GameLoop loop, String name, Object value) throws Exception {
        Field field = GameLoop.class.getDeclaredField(name); field.setAccessible(true); field.set(loop, value);
    }

    private static final class PumpLoop extends GameLoop {
        final InputHandler input; final List<LogicalInputSnapshot> admitted = new ArrayList<>(); boolean stopAfterOne;
        PumpLoop(InputHandler input) { super(input); this.input = input; }
        @Override public void step() {
            input.refreshLogicalSnapshot();
            if (!isPaused()) admitted.add(input.logical());
            input.update();
            if (stopAfterOne) setGameMode(GameMode.TITLE_SCREEN);
        }
    }
    private record Fixture(PumpLoop loop, InputHandler input, GameplayMutatorPacing pacing,
                           AtomicReference<GameplayMutatorPolicy> policy, AudioManager audio, FadeManager fade) { }
}
