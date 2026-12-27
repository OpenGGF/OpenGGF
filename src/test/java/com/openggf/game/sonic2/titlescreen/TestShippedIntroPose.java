package com.openggf.game.sonic2.titlescreen;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class TestShippedIntroPose {
    @Test
    void retainsFrameEight() throws Exception {
        var preview = Sonic2TitlePreviewProvider.class;
        var start = preview.getDeclaredMethod("sonic2SonicAnimationStartTick");
        start.setAccessible(true);
        assertEquals(8,Sonic2TitlePreviewProvider.sonic2PreviewSonicFrameAt((int)start.invoke(null)+6));
    }
}
