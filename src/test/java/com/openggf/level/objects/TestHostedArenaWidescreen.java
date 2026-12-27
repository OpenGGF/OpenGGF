package com.openggf.level.objects;

import com.openggf.audio.NullAudioBackend;
import com.openggf.camera.CameraPresentationAccess;
import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.WidescreenAspect;
import com.openggf.control.InputHandler;
import com.openggf.control.PlayerInputState;
import com.openggf.game.GameServices;
import com.openggf.game.arena.ArenaMode;
import com.openggf.game.arena.ArenaOptions;
import com.openggf.game.arena.HostedArenaProvider;
import com.openggf.game.arena.HostedArenaRequest;
import com.openggf.game.competition.NativeCompetitionIterationAccess;
import com.openggf.game.nativemenu.NativeMenuHostContext;
import com.openggf.game.session.EngineServices;
import com.openggf.game.session.SessionManager;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.stream.IntStream;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

@RequiresRom(SonicGame.SONIC_3K)
class TestHostedArenaWidescreen {
    static Stream<Arguments> arenas() {
        return Stream.of(WidescreenAspect.WIDE_16_9, WidescreenAspect.ULTRA_21_9)
                .flatMap(aspect -> IntStream.range(0, 5).mapToObj(index -> Arguments.of(aspect, index)));
    }

    @ParameterizedTest
    @MethodSource("arenas")
    void nativeArenaStepsWithoutBakingDetachedObjects(WidescreenAspect aspect, int index) {
        var engine = EngineServices.current();
        var module = GameServices.module();
        SessionManager.clear();
        var config = engine.configuration();
        config.setSessionOverride(SonicConfiguration.DISPLAY_ASPECT, aspect.name());
        config.setSessionOverride(SonicConfiguration.WIDESCREEN_DRAW_MODE, "NATIVE");
        config.resolveDisplayAspect();
        engine.audio().setBackend(new NullAudioBackend());
        engine.graphics().initHeadless();
        var context = new NativeMenuHostContext(engine, module, new InputHandler(), ignored -> {});
        var request = new HostedArenaRequest(index, "sonic", false, new ArenaOptions(ArenaMode.TIME_ATTACK, 1));
        try (var arena = module.getGameService(HostedArenaProvider.class).open(request, context)) {
            var mode = SessionManager.getCurrentGameplayMode();
            assertEquals(320, mode.getCamera().getWidth());
            assertEquals(aspect.pixelWidth(), CameraPresentationAccess.width(mode.getCamera()));
            var objects = mode.getObjectManager();
            assertFalse(objects.getAllSpawns().isEmpty());
            mode.plcFrameLifecycle().runLogicalIteration(() -> {}, frame -> {
                NativeCompetitionIterationAccess.runAdmitted(frame, () -> arena.step(PlayerInputState.neutral()));
                return null;
            });
            assertEquals(0, objects.dormantLayer.poseCount());
        } finally {
            SessionManager.clear();
            config.resetToDefaults();
        }
    }
}
