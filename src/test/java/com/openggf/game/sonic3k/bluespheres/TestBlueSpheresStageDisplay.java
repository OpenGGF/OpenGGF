package com.openggf.game.sonic3k.bluespheres;

import com.openggf.game.StageVisit;
import com.openggf.audio.AudioManager;
import com.openggf.data.RomByteReader;
import com.openggf.game.GameMode;
import com.openggf.game.GameServices;
import com.openggf.game.nativemenu.NativeMenuScreen;
import com.openggf.game.sonic3k.specialstage.Sonic3kSpecialStageProvider;
import com.openggf.tests.TestEnvironment;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

@RequiresRom(SonicGame.SONIC_3K)
class TestBlueSpheresStageDisplay {
    private final Sonic3kSpecialStageProvider stages = new Sonic3kSpecialStageProvider();
    private S3kBlueSpheresScreen screen;

    @BeforeEach
    void openMenu() throws Exception {
        var rom = TestEnvironment.currentRom();
        screen = new S3kBlueSpheresScreen(rom, new S3kBlueSpheresAssets(RomByteReader.fromRom(rom)),
                stages, mock(AudioManager.class), GameServices.graphics(), false);
        screen.initialize();
        for (int i = 0; i < 2 * S3kBlueSpheresPalette.FADE_FRAMES; i++) screen.step(0, 0);
        press(S3kBlueSpheresTitle.START);
    }

    private void press(int button) {
        screen.step(button, button);
    }

    @Test
    void stageAndResultsFollowTheCharacterSelectedInTheBlueSpheresMenu() {
        press(S3kBlueSpheresTitle.A);
        assertNull(screen.stageDisplay());

        press(S3kBlueSpheresTitle.START);
        assertEquals(NativeMenuScreen.Destination.SPECIAL_STAGE, screen.consumeExit().destination());
        assertEquals(new NativeMenuScreen.StageDisplay(StageVisit.of(StageVisit.Kind.BLUE_SPHERES_LEVEL, "1", false), "Knuckles"), screen.stageDisplay());
        assertEquals(GameMode.BLUE_SPHERES, stages.finishNativeMenuStage(true));
        assertEquals(new NativeMenuScreen.StageDisplay(StageVisit.of(StageVisit.Kind.BLUE_SPHERES_LEVEL, "1", true), "Knuckles"),
                screen.stageDisplay());
    }

    @Test
    void clearingAStageAsSonicLoadsWithinAPhonesMemory() {
        press(S3kBlueSpheresTitle.START);
        assertEquals(NativeMenuScreen.Destination.SPECIAL_STAGE, screen.consumeExit().destination());
        assertEquals("Sonic", screen.stageDisplay().teamName());
        long largest = allocated(() -> stages.finishNativeMenuStage(true));
        // Through the results to the perfect screen, which loads Sonic again.
        for (int frame = 0; frame < 3000 && !screen.phaseName().equals("PERFECT"); frame++) {
            int button = frame % 2 == 0 ? S3kBlueSpheresTitle.START : 0;
            largest = Math.max(largest, allocated(() -> press(button)));
        }
        assertEquals("PERFECT", screen.phaseName());
        for (int frame = 0; frame < 120; frame++) largest = Math.max(largest, allocated(() -> press(0)));
        assertTrue(largest < 32L << 20, "one frame allocated " + (largest >> 20) + " MB");
    }

    private static long allocated(Runnable work) {
        var thread = (com.sun.management.ThreadMXBean) java.lang.management.ManagementFactory.getThreadMXBean();
        long before = thread.getCurrentThreadAllocatedBytes();
        work.run();
        return thread.getCurrentThreadAllocatedBytes() - before;
    }

    @Test
    void singleStageCodeShowsTheNineDigitStageNumberUntilExit() {
        press(S3kBlueSpheresTitle.DOWN);
        long code = S3kBlueSpheresLevels.encodeCode(0, true);
        for (int digit : S3kBlueSpheresLevels.codeDigits(code)) {
            for (int i = 0; i < digit; i++) press(S3kBlueSpheresTitle.DOWN);
            press(S3kBlueSpheresTitle.RIGHT);
        }
        press(S3kBlueSpheresTitle.START);
        press(S3kBlueSpheresTitle.START);
        assertEquals(new NativeMenuScreen.StageDisplay(StageVisit.of(StageVisit.Kind.BLUE_SPHERES_CODE, "000016643", false), "Sonic"),
                screen.stageDisplay());
        assertEquals(GameMode.BLUE_SPHERES, stages.finishNativeMenuStage(false));
        assertNull(screen.stageDisplay());
    }
}
