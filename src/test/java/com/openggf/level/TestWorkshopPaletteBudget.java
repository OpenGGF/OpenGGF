package com.openggf.level;

import com.openggf.control.CoopLocalInput;
import com.openggf.game.GameServices;
import com.openggf.game.coop.CoopInputFrame;
import com.openggf.game.coop.CoopLaunch;
import com.openggf.game.coop.CoopRoster;
import com.openggf.game.workshop.CharacterRecipe;
import com.openggf.game.workshop.WorkshopLaunch;
import com.openggf.graphics.AppearancePalettes;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import com.openggf.tools.GameplayCaptureSession;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;

import java.util.ArrayList;
import java.util.Collections;

import static org.junit.jupiter.api.Assertions.*;

@Isolated
@RequiresRom(SonicGame.SONIC_2)
class TestWorkshopPaletteBudget {
    @Test void aShortageOnlyChangesThePictureAndNamesTheAffectedSeats() throws Exception {
        var design = CharacterRecipe.create("Sky", CharacterRecipe.Moves.SONIC)
                .wearing(CharacterRecipe.Slot.HEAD, "lynx").painted(3, 62);
        var launch = new WorkshopLaunch(Collections.nCopies(4, design));
        var settings = new GameplayCaptureSession.Settings(400, "sonic", "sonic,sonic,sonic", "off", null, null, null);
        try (var session = new GameplayCaptureSession(settings)) {
            session.decorateModule(m -> launch.decorate(new CoopLaunch(launch.team(), CoopLaunch.CameraRule.PACE).decorate(m)));
            session.boot(RomTestUtils.ensureSonic2RomAvailable().toPath(), 3, 0, settings);
            var manager = GameServices.level();
            var level = (AbstractLevel) manager.getCurrentLevel();
            var graphics = GameServices.graphics();
            var roster = CoopRoster.from(manager.getWorldSession());
            var players = roster.members();
            assertEquals(4, players.size());
            assertEquals("", LevelArtInternalAccess.stockLookSeats(manager));
            level.lookResources().release();
            var leases = new ArrayList<AppearancePalettes.Block>();
            var line = level.getPalette(0);
            try {
                for (int i = 0; i < 16; i++) {
                    var lease = AppearancePalettes.acquire(graphics, null, 0, line, true, line, 0);
                    if (lease == null) break;
                    leases.add(lease);
                }
                leases.removeLast().release(); // exactly one private bank remains
                LevelLooks.bindWorkshop(manager, GameServices.sprites(), session.player(), graphics);
                assertEquals("P2 P3 P4", LevelArtInternalAccess.stockLookSeats(manager));
                int start = manager.getFrameCounter();
                for (int i = 0; i < 8; i++) CoopLocalInput.withFrame(session.loop().getInputHandler(),
                        new CoopInputFrame(8, 8, 8, 8), session.loop()::step);
                session.render();
                assertTrue(manager.getFrameCounter() > start);
                assertEquals(players, roster.members());
            } finally {
                leases.forEach(AppearancePalettes.Block::release);
            }
            LevelLooks.bindWorkshop(manager, GameServices.sprites(), session.player(), graphics);
            assertEquals("", LevelArtInternalAccess.stockLookSeats(manager));
            session.render();
        }
    }
}
