package com.openggf.stageplay.runtime;

import com.openggf.game.session.EngineServices;
import com.openggf.game.session.SessionManager;
import com.openggf.game.sonic3k.constants.Sonic3kObjectIds;
import com.openggf.game.sonic3k.constants.Sonic3kZoneIds;
import com.openggf.level.Palette;
import com.openggf.mods.scene.host.SceneRomLibrary;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.TreeSet;

import static com.openggf.stageplay.StageplayDocument.*;
import static org.junit.jupiter.api.Assertions.*;

/**
 * A Posed object borrowed from another zone keeps the colours its own on-screen routine writes.
 * The HPZ Master Emerald's green is not in Pal_HPZ: loc_90700 (sonic3k.asm:197617-197623) writes
 * {@code $06A0,$0660} into Normal_palette_line_4 colours 1-2 every frame it is on screen.
 */
@RequiresRom(SonicGame.SONIC_3K)
class TestStageplayForeignObjectPaletteRom {
    @BeforeEach void isolate() {
        // Picture preparation needs its own unoccupied offline world.
        SessionManager.clear();
        EngineServices.current().graphics().initHeadless();
    }

    @AfterEach void release() { SessionManager.clear(); }

    @Test void masterEmeraldPictureCarriesItsOwnGreenOutsideHiddenPalace() throws Exception {
        try (var library = SceneRomLibrary.open(Map.of("s3k", RomTestUtils.ensureSonic3kRomAvailable().toPath()))) {
            var anchor = new ObjectKey(0, 1712, 1962, 0, -1, Facing.LEFT, true, Interpolation.HOLD, ObjectMode.POSE);
            var emerald = new ObjectActor("emerald", "Master Emerald", "s3k", Sonic3kZoneIds.ZONE_HPZ, 1,
                    Sonic3kObjectIds.HPZ_MASTER_EMERALD, 0, -1, List.of(anchor), List.of());
            var template = StageplayObjectTemplateBake.prepare(library, emerald, anchor);

            var used = new TreeSet<Integer>();
            for (var part : template.parts())
                for (var pose : part.poses())
                    for (var tile : pose.tiles()) used.add(tile.palette());
            assertFalse(used.isEmpty(), "The emerald picture must draw tiles");

            int light = argb(0x06A0), dark = argb(0x0660);
            for (int index : used) {
                var colors = template.palettes().get(index).argb();
                assertEquals(light, colors.get(1), "colour 1 of the emerald's palette line must be loc_90700's $06A0");
                assertEquals(dark, colors.get(2), "colour 2 of the emerald's palette line must be loc_90700's $0660");
            }
        }
    }

    private static int argb(int segaWord) {
        var color = new Palette.Color();
        color.fromSegaFormat(segaWord);
        return 0xff000000 | (color.r & 255) << 16 | (color.g & 255) << 8 | (color.b & 255);
    }
}
