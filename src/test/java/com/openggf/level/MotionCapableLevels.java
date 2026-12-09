package com.openggf.level;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** A level whose renderer accepts motion capture, for host pacing tests. */
public final class MotionCapableLevels {
    private MotionCapableLevels() { }

    public static LevelManager create() {
        LevelManager level = mock(LevelManager.class);
        LevelRenderer renderer = mock(LevelRenderer.class);
        when(level.spritePresentationRenderer()).thenReturn(renderer);
        when(renderer.supportsMotion()).thenReturn(true);
        return level;
    }
}
