package com.openggf.game.soniccd.flow;

import com.openggf.control.NativeTouchMenu.Tap;
import com.openggf.game.GameMode;
import com.openggf.game.soniccd.media.CdTestDisc;
import com.openggf.game.soniccd.program.CdProgramFlow;
import com.openggf.game.soniccd.title.CdTitleScreen;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

import static org.junit.jupiter.api.Assertions.*;

/** The Sonic CD title's option carousel is reachable by touch alone. */
class TestCdTitleTouchMenu {
    @RegisterExtension
    static final CdTestDisc DISC = new CdTestDisc();

    /** Projection x of the 256-wide title's left edge at the 320-wide test projection. */
    private static final int LEFT = 32;

    @Test
    void arrowsAndOptionTextWorkByTouch() throws Exception {
        try (var flow = new CdFlowHarness(DISC.borrow(), null)) {
            var title = openMenu(flow);
            assertEquals(Tap.IGNORED, title.tapChoice(LEFT + 120, 60), "the picture is not a choice");
            assertEquals(Tap.CONFIRM_WITH_START, title.tapChoice(LEFT + 120, 187));
            assertEquals(Tap.SELECTED, title.tapChoice(LEFT + 176, 187));
            flow.idle(60);
            flow.step(0, 0, true);
            flow.until(() -> title.program() == null || title.program().exitFlag() != 0, 600, 0);
            assertEquals(CdProgramFlow.EXIT_BURAM_MANAGER, title.program().exitFlag(), "a new save offers RAM DATA next");
        }
    }

    private static CdTitleScreen openMenu(CdFlowHarness flow) {
        flow.until(() -> flow.loop.getCurrentGameMode() == GameMode.TITLE_SCREEN, 600, 0);
        var title = (CdTitleScreen) flow.loop.getTitleScreenProvider();
        flow.until(() -> title.program() != null && title.program().acceptsMenuInput(), 3000, 0);
        assertFalse(title.showsChoices(), "PRESS START takes a tap anywhere");
        assertEquals(Tap.IGNORED, title.tapChoice(LEFT + 120, 187));
        flow.step(0, 0, true);
        flow.idle(60);
        assertTrue(title.showsChoices(), "the carousel needs the touch pad");
        return title;
    }
}
