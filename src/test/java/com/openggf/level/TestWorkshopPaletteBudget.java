package com.openggf.level;

import com.openggf.control.CoopLocalInput;
import com.openggf.game.GameServices;
import com.openggf.game.coop.CoopInputFrame;
import com.openggf.game.coop.CoopRoster;
import com.openggf.game.workshop.CharacterRecipe;
import com.openggf.game.WorkshopParty;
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
                .wearing(CharacterRecipe.Slot.HEAD, "lynx")
                .painted(2, 10).painted(3, 37).painted(4, 118).painted(5, 247);
        var launch = new WorkshopParty(Collections.nCopies(4, design));
        var settings = new GameplayCaptureSession.Settings(400, "sonic", "sonic,sonic,sonic", "off", null, null, null);
        try (var session = new GameplayCaptureSession(settings)) {
            session.decorateModule(launch::decorate);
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
                for (int i = 0; i <= 77; i++) CoopLocalInput.withFrame(session.loop().getInputHandler(),
                        new CoopInputFrame(8, i >= 5 ? 8 : 0, i >= 10 ? 8 : 0, i >= 15 ? 8 : 0), session.loop()::step);
                var frame = session.render();
                String output = System.getProperty("openggf.workshop.worlds");
                if (output != null) {
                    var folder = java.nio.file.Files.createDirectories(java.nio.file.Path.of(output));
                    com.openggf.platform.image.PngCodec.writeFrame(folder.resolve("shortage.png"),
                            new com.openggf.platform.image.PixelImage(frame.width(), frame.height(), frame.pixels()));
                }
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
