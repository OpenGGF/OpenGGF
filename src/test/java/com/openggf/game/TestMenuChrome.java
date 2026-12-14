package com.openggf.game;

import com.openggf.graphics.MenuPixelFont;
import org.junit.jupiter.api.Test;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

class TestMenuChrome {
    @Test
    void outlinedIconDrawsItsKeylineAndFaceAtTheRequestedOpacity() {
        MenuPixelFont font = mock(MenuPixelFont.class);
        float[] ink = MenuChrome.INK;
        float[] gold = MenuChrome.GOLD;

        MenuChrome.outlinedIcon(font, MenuChrome.Icon.PAUSE, 40, 50, gold, .4f, 1);

        // The first bar starts in column 1, with an outside keyline directly above.
        verify(font).fillRect(41, 49, 1, 1, ink[0], ink[1], ink[2], .4f);
        verify(font).fillRect(41, 50, 2, 1, gold[0], gold[1], gold[2], .4f);
    }
}
