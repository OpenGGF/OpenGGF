package com.openggf.editor.ground;

import com.openggf.debug.playback.Bk2FrameInput;
import com.openggf.editor.LevelEditorController;
import com.openggf.editor.project.EditorCampaignExportService;
import com.openggf.editor.project.EditorProjectDocument;
import com.openggf.editor.project.EditorProjectStore;
import com.openggf.editor.project.SourceStages;
import com.openggf.editor.project.SpriteStudioProjects;
import com.openggf.editor.welcome.EditorStarterTemplates;
import com.openggf.game.GameId;
import com.openggf.game.GameModuleRegistry;
import com.openggf.game.GameServices;
import com.openggf.game.LevelLoadMode;
import com.openggf.game.ZoneKey;
import com.openggf.level.Level;
import com.openggf.platform.image.PixelImage;
import com.openggf.platform.image.PngCodec;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.tests.RomTestUtils;
import com.openggf.tools.GameplayCaptureSession;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.Isolated;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** A hill put into a copy of a real level is saved, opened again, shared as a mod, and run over in the game. */
@Isolated
class TestPaintedGroundInPlay {
    private static final GameplayCaptureSession.Settings SETTINGS = new GameplayCaptureSession.Settings(320, "sonic", "", "off", null, null, null);
    private static final Bk2FrameInput IDLE = new Bk2FrameInput(0, 0, 0, false, ""), RIGHT = new Bk2FrameInput(0, AbstractPlayableSprite.INPUT_RIGHT, 0, false, "");

    @TempDir Path directory;

    @ParameterizedTest @EnumSource(value = GameId.class, names = {"S1", "S2", "S3K"})
    void sonicRunsOverAHillOfYourOwnInASharedLevel(GameId game) throws Exception {
        var rom = switch (game) {
            case S1 -> RomTestUtils.ensureSonic1RomAvailable();
            case S2 -> RomTestUtils.ensureSonic2RomAvailable();
            default -> RomTestUtils.ensureSonic3kRomAvailable();
        };
        assumeTrue(rom != null, "Needs the " + game + " ROM");
        var file = directory.resolve("hill.ogfproject");
        int hill;
        EditorProjectDocument painted;
        try (var session = new GameplayCaptureSession(SETTINGS)) {
            session.boot(rom.toPath(), 0, 0, SETTINGS);
            session.step(IDLE);
            // What "Make a project" gives in each first zone: only Emerald Hill can be copied as it is.
            var level = GameServices.level();
            var document = game == GameId.S2 ? SpriteStudioProjects.copy(game, level.getCurrentLevel()) : EditorStarterTemplates.build(level.getGameModule(),
                    level.getCurrentLevel(), 0, 0, "test", EditorStarterTemplates.Template.FLAT_GROUND, "Hill");
            hill = raise(document);
            var store = new EditorProjectStore();
            store.save(file, document);
            GroundWalk.same(document.level(), store.open(file).level());
            painted = document;
        }
        var jar = directory.resolve("hill.jar");
        new EditorCampaignExportService().export(List.of(file), new EditorCampaignExportService.Request(jar, "hill-test", "Hill", "1.0.0", "Test", "hill"),
                GameModuleRegistry.createStockModule(game));
        try (var session = new GameplayCaptureSession(SETTINGS)) {
            session.applyMod(jar);
            session.boot(rom.toPath(), 0, 0, SETTINGS);
            session.step(IDLE);
            GameServices.level().loadZoneAndAct(GameServices.level().getGameModule().getZoneRegistry().resolveZoneKey(ZoneKey.mod("hill-test", "hill")).orElseThrow(),
                    0, LevelLoadMode.FULL);
            for (int i = 0; i < 60; i++) session.step(IDLE);
            var sonic = session.player();
            var walk = new GroundWalk(hill);
            boolean seen = false;
            for (int i = 0; i < 400 && sonic.getCentreX() < hill + GroundShape.HILL.columns() * 16 + 12; i++) {
                session.step(RIGHT);
                walk.note(sonic);
                if (i % 40 == 0) still(painted, GameServices.level().getCurrentLevel());
                if (!seen && sonic.getCentreX() > hill + 60) { seen = true; look(session, game); }
            }
            walk.check(game + " shared level");
        }
    }

    /** Only the copied flowers and waterfalls move: no animation draws over what was painted. */
    private static void still(EditorProjectDocument project, Level live) {
        var painted = project.level();
        var stage = project.playSettings().source();
        var moving = stage.movingTiles() ? SourceStages.movingTiles(project.metadata().gameId(), stage) : new java.util.BitSet();
        for (int tile = 0; tile < painted.getPatternCount(); tile++) if (!moving.get(tile)) for (int i = 0; i < 64; i++)
            assertEquals(painted.getPattern(tile).getPixel(i % 8, i / 8) & 15, live.getPattern(tile).getPixel(i % 8, i / 8) & 15, "tile " + tile);
    }

    /** Puts the hill in front of the start, standing on the nearest cell line, and returns where it begins. */
    private static int raise(EditorProjectDocument document) {
        var controller = new LevelEditorController();
        controller.attachLevel(document.level());
        var ground = new GroundSession(document.level(), document.metadata().gameId() != GameId.S1, document.importedPatternSlots(), controller.ground());
        int startX = document.metadata().startX() + 100, startY = document.metadata().startY();
        ground.open(startX, startY, 0);
        ground.mode(GroundSession.Mode.SHAPE);
        ground.piece(GroundShape.HILL);
        int x = startX - ground.originX(), foot = startY - ground.originY();
        while (!ground.profile(x / 16, foot / 16).solid(x % 16, foot % 16)) foot++;
        int row = Math.round((ground.originY() + foot) / 16f) - 1;
        ground.press(x, row * 16 + 8 - ground.originY(), false, false);
        ground.release();
        assertNull(ground.consumeRefusal());
        assertTrue(ground.canUndo());
        return ground.originX() + ground.pieceColumn(x) * 16;
    }

    /** The hill is not only there to stand on: the ground under Sonic is drawn in its colours. */
    private static void look(GameplayCaptureSession session, GameId game) throws Exception {
        var image = session.render();
        var colors = new java.util.HashSet<Integer>();
        for (int y = image.height() * 3 / 4; y < image.height(); y++) colors.add(image.pixels()[y * image.width() + image.width() / 2] & 0xFFFFFF);
        assertTrue(colors.size() > 1, game + " draws the ground in " + colors);
        String target = System.getProperty("openggf.survey.dir");
        if (target == null) return;
        Files.createDirectories(Path.of(target));
        PngCodec.write(Path.of(target, game.code() + "-shared.png"), new PixelImage(image.width(), image.height(), image.pixels()));
    }
}
