package com.openggf;

import com.openggf.game.GameModule;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/** Host admission for a module's fractional step remainder. The saved interpolation flag is not involved. */
class TestModulePresentationPhase {
    @Test void remainderInRangeIsTheOnlyPhase() {
        GameModule module = module(true, 55, Double.POSITIVE_INFINITY);
        assertEquals(55, GameLoopGameplayPacing.admitModuleRemainder(true, false, module));
        // Audio rate is not a phase: 1× audio with a fractional remainder still blends,
        // and a non-finite rate cannot be rounded into a percent.
        assertEquals(0, GameLoopGameplayPacing.admitModuleRemainder(true, false, module(true, 0, 1.0)));
        assertEquals(99, GameLoopGameplayPacing.admitModuleRemainder(true, false, module(true, 99, -1.25)));
    }

    @Test void outOfRangeRewindAndGameSpeedPresentTheExactTick() {
        assertNull(GameLoopGameplayPacing.admitModuleRemainder(true, false, module(true, 100, 1.25)));
        assertNull(GameLoopGameplayPacing.admitModuleRemainder(true, false, module(true, -1, 1.25)));
        assertNull(GameLoopGameplayPacing.admitModuleRemainder(true, false, module(false, 55, 1.25)));
        assertNull(GameLoopGameplayPacing.admitModuleRemainder(true, true, module(true, 55, 1.55)),
                "rewind playback stays exact");
        assertNull(GameLoopGameplayPacing.admitModuleRemainder(false, false, module(true, 55, 1.55)),
                "only forward level steps admit a remainder");
        assertNull(GameLoopGameplayPacing.admitModuleRemainder(true, false, null));
    }

    @Test void savedInterpolationFlagDoesNotConsultAModule() throws Exception {
        String engine = Files.readString(Path.of("src/main/java/com/openggf/Engine.java"));
        int host = engine.indexOf("public LiveFrameRuntime.HostState hostState()");
        int tick = engine.indexOf("public boolean tick(", host);
        String hostState = engine.substring(host, tick);
        assertFalse(hostState.contains("requestsPresentationInterpolation"),
                "hostState runs outside the mod fault boundary and must not call the module");
        assertTrue(hostState.contains("DISPLAY_INTERPOLATION"));
        String begin = engine.substring(engine.indexOf("void prepareLiveMotion("), engine.indexOf("void observeLiveMotion("));
        assertFalse(begin.contains("requestsPresentationInterpolation"),
                "beginService is the saved preference, so a module request cannot blend Game Speed");
        String pacing = Files.readString(Path.of("src/main/java/com/openggf/GameLoopGameplayPacing.java"));
        assertTrue(pacing.contains("admitModuleRemainder("));
        String admission = pacing.substring(pacing.indexOf("static Integer admitModuleRemainder"));
        assertFalse(admission.contains("gameplayAudioPlaybackRate"),
                "the remainder method is the phase; audio rate is not");
    }

    private static GameModule module(boolean request, int remainder, double audioRate) {
        GameModule module = mock(GameModule.class);
        when(module.requestsPresentationInterpolation()).thenReturn(request);
        when(module.presentationRemainderHundredths()).thenReturn(remainder);
        when(module.gameplayAudioPlaybackRate()).thenReturn(audioRate);
        return module;
    }
}
