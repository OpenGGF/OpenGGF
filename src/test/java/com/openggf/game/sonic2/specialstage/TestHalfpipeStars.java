package com.openggf.game.sonic2.specialstage;

import com.openggf.game.GameServices;
import com.openggf.level.Palette;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

@RequiresRom(SonicGame.SONIC_2)
class TestHalfpipeStars {
    @Test
    void starColoursChangeEveryFourthTickInOppositePhases() throws Exception {
        var stage = new Sonic2SpecialStageManager();
        var line = new Palette();
        set(stage, "palettes", new Palette[]{line});
        set(stage, "dataLoader", new Sonic2SpecialStageDataLoader(GameServices.rom().getRom()));
        var cycle = Sonic2SpecialStageManager.class.getDeclaredMethod("updateStagePaletteCycles");
        cycle.setAccessible(true);
        int[] intensities = {255, 219, 182, 146, 146, 182, 219, 255};
        for (int tick = 4; tick < 40; tick++) {
            set(stage, "renderFrameCounter", tick);
            cycle.invoke(stage);
            int phase = tick / 4 - 1;
            assertEquals(intensities[phase & 7], line.getColor(14).r & 255);
            assertEquals(intensities[(phase + 4) & 7], line.getColor(15).r & 255);
        }
    }

    private static void set(Sonic2SpecialStageManager stage, String name, Object value) throws Exception {
        var field = Sonic2SpecialStageManager.class.getDeclaredField(name);
        field.setAccessible(true);
        field.set(stage, value);
    }
}
