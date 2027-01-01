package com.openggf.game.sonic3k.titlescreen;

import com.openggf.game.session.SessionManager;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.TestEnvironment;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import com.openggf.tools.GameplayCaptureSession;

import com.openggf.data.RomManager;
import com.openggf.game.TitleScreenProvider;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;

@Isolated
public class TestSonic3kTitleScreenBootstrap {

    @BeforeEach
    public void setUp() {
        TestEnvironment.resetAll();
    }

    @AfterEach
    public void tearDown() {
        SessionManager.clear();
    }

    @Test
    public void titleScreenManagerConstructsWithConfiguredEngineServices() {
        Sonic3kTitleScreenManager manager = new Sonic3kTitleScreenManager();
        assertNotNull(manager);

        manager.reset();

        // reset() returns the provider to its documented inactive start state.
        assertEquals(TitleScreenProvider.State.INACTIVE, manager.getState());
        assertFalse(manager.isActive());
        assertFalse(manager.isExiting());
    }

    @Test
    public void titleScreenDataLoaderReturnsFalseWithoutRom() {
        RomManager.getInstance().setRom(null);
        Sonic3kTitleScreenDataLoader loader = new Sonic3kTitleScreenDataLoader();
        assertFalse(loader.loadData());
    }

    /**
     * SonicFrameIndex holds TitleSonic_Frames indices 1 to 0xB, and that table counts from the logo at 0
     * (sonic3k.asm:5545-5577, 5843-5981), so the cartridge shows Sonic2 to SonicC. Each is up for the four
     * serviced VSyncs between two TitleAnim_FlipBuffer swaps; the table's end cuts SonicC to three.
     * A native capture of the locked-on ROM shows the same pictures in the same order.
     */
    @Test
    @RequiresRom(SonicGame.SONIC_3K)
    public void runningSonicShowsEveryPictureFromTheSecondToTheTwelfthThenWhite() throws Exception {
        var settings = new GameplayCaptureSession.Settings(320, "sonic", "", "off",
                null, null, null, null, false, false);
        try (var session = new GameplayCaptureSession(settings)) {
            session.startAtTitle();
            session.boot(RomTestUtils.ensureSonic3kRomAvailable().toPath(), 0, 0, settings);
            var title = (Sonic3kTitleScreenManager) session.loop().getTitleScreenProvider();
            // 22 + 22 fade steps, the 180-frame hold and the eight Pal_Title blocks.
            for (int step = 0; step < 232; step++) session.step(null);
            assertEquals(1, title.displayedAnimFrame(), "the logo is up until the first title-loop VSync");
            for (int picture = 2; picture <= 0xC; picture++) {
                for (int vsync = 0; vsync < (picture == 0xC ? 3 : 4); vsync++) {
                    int stalled;
                    do {
                        stalled = title.stalledFrames();
                        session.step(null);
                        assertEquals(picture, title.displayedAnimFrame(), "picture at serviced VSync " + vsync);
                    } while (title.stalledFrames() != stalled);
                }
            }
            assertEquals(0x000000, session.render().argb(0, 0) & 0xFFFFFF, "SonicC stays up for its last VSync");
            session.step(null);
            assertEquals(0xFFFFFF, session.render().argb(0, 0) & 0xFFFFFF, "then the palette is white");
        }
    }
}


