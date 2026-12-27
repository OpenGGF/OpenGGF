package com.openggf.editor.terrain;

import com.openggf.audio.AudioManager;
import com.openggf.audio.NullAudioBackend;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.data.Rom;
import com.openggf.data.RomManager;
import com.openggf.editor.LevelEditorController;
import com.openggf.editor.welcome.EditorStarterTemplates;
import com.openggf.game.GameId;
import com.openggf.game.GameModule;
import com.openggf.game.GameModuleRegistry;
import com.openggf.game.LevelLoadMode;
import com.openggf.game.StockGameDataSources;
import com.openggf.game.internal.ReadyMadePieces;
import com.openggf.game.session.EditorCursorState;
import com.openggf.game.session.EngineServices;
import com.openggf.game.session.GameplaySessionFactory;
import com.openggf.game.session.SessionManager;
import com.openggf.graphics.GraphicsManager;
import com.openggf.game.modzone.ModZoneStockObjects;
import com.openggf.level.Level;
import com.openggf.level.LevelManager;
import com.openggf.level.LevelObjectArt;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.TestEnvironment;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Pictures for judging the ground brush and choosing ready-made pieces, made when run by name into
 * {@code -Dopenggf.survey.dir}. They show art from the ROM and are never committed.
 * {@code -Dopenggf.survey.zones=0,3} limits them to some zones.
 */
final class GroundSurvey {
    private static final int CELL = 16, WIDTH = 64, HEIGHT = 40, BACKDROP = 0x3A4A6A;
    /** Ground in cells as left, top, right, bottom: a floor with a low and a high step, a pit, a hill, and islands, one with an arm. */
    private static final int[][] SHAPE = {{0, 32, 28, 40}, {32, 32, 64, 40}, {8, 28, 20, 32}, {44, 24, 64, 32}, {4, 12, 20, 20}, {28, 8, 36, 24}, {36, 8, 48, 12}};

    private Rom rom;
    private GameModule module;
    private LevelManager levels;

    @AfterEach
    void tearDown() throws Exception {
        SessionManager.clear();
        if (rom != null) rom.close();
        RomManager.getInstance().setRom(null);
        TestEnvironment.resetAll();
        SonicConfigurationService.getInstance().resetToDefaults();
        GameModuleRegistry.reset();
    }

    private void start(GameId game) throws Exception {
        File file = switch (game) {
            case S1 -> RomTestUtils.ensureSonic1RomAvailable();
            case S2 -> RomTestUtils.ensureSonic2RomAvailable();
            default -> RomTestUtils.ensureSonic3kRomAvailable();
        };
        assumeTrue(file != null, "needs the " + game.code() + " ROM");
        rom = new Rom();
        assertTrue(rom.open(file.getAbsolutePath()));
        TestEnvironment.configureRomFixture(rom);
        AudioManager.getInstance().setBackend(new NullAudioBackend());
        GraphicsManager.getInstance().initHeadless();
        module = GameModuleRegistry.getCurrent();
        var session = SessionManager.openGameplaySession(module, module, StockGameDataSources.pinned(rom, module), null);
        GameplaySessionFactory.attachManagers(session, EngineServices.current());
        levels = session.getLevelManager();
    }

    private interface Visit { void at(int zone, int act, Level level) throws Exception; }

    private void visit(GameId game, Visit visit) throws Exception {
        start(game);
        String only = System.getProperty("openggf.survey.zones", "");
        var zones = module.getZoneRegistry();
        for (int zone = 0; zone < zones.getZoneCount(); zone++) {
            if (!only.isEmpty() && !List.of(only.split(",")).contains(String.valueOf(zone))) continue;
            for (int act = 0; act < zones.getActCount(zone); act++) {
                // The acts of a zone share its art outside Sonic 3 & Knuckles.
                if (act > 0 && game != GameId.S3K && !Boolean.getBoolean("openggf.survey.everyAct")) continue;
                levels.loadZoneAndAct(zone, act, LevelLoadMode.PREVIEW_CAPTURE);
                visit.at(zone, act, LevelObjectArt.authoringLibrary(levels.getCurrentLevel(), module.getObjectArtProvider()));
            }
        }
    }

    private Path directory(String name) throws Exception {
        return Files.createDirectories(Path.of(System.getProperty("openggf.survey.dir", "target/ground-survey"), name).toAbsolutePath());
    }

    @ParameterizedTest
    @EnumSource(value = GameId.class, names = {"S1", "S2", "S3K"})
    void ground(GameId game) throws Exception {
        Path directory = directory("ground");
        visit(game, (zone, act, level) -> {
            String name = module.getZoneRegistry().getZoneName(zone) + " " + (act + 1);
            long began = System.nanoTime();
            var example = new ExampleAct(level, ModZoneStockObjects.of(module)::groundMayUse);
            long read = System.nanoTime();
            var kit = GroundKit.learn(example, module, zone, act);
            long learned = System.nanoTime();
            var document = EditorStarterTemplates.build(module, level, zone, act, "survey", EditorStarterTemplates.Template.EMPTY, "Survey");
            var controller = new LevelEditorController();
            controller.attachLevel(document.level());
            var brush = new GroundBrush(controller, () -> kit);
            long worst = 0, step = 0, usual = 0;
            String said = "";
            if (kit.skill() != GroundKit.Skill.NONE) {
                brush.take();
                while (brush.size() > 1) brush.resize(-1);
                for (int[] area : SHAPE) draw(controller, brush, area, true);
                // How long a move takes once the brush has been in use for a moment.
                while (controller.hasUndoHistory()) controller.undo();
                TIMES.clear();
                for (int[] area : SHAPE) step = Math.max(step, draw(controller, brush, area, false));
                usual = TIMES.stream().sorted().toList().get(TIMES.size() * 95 / 100);
                while (controller.hasUndoHistory()) controller.undo();
                for (int[] area : SHAPE) worst = Math.max(worst, draw(controller, brush, area, true));
                said = controller.statusText();
            }
            var picture = LevelPicture.of(document.level(), 0, 0, WIDTH * CELL, HEIGHT * CELL, BACKDROP);
            if (Boolean.getBoolean("openggf.survey.solids")) LevelPicture.solids(picture, document.level(), 0, 0);
            String about = "%s: %s, read %d ms, learned %d ms, steps %.1f ms, slowest %.1f ms, slowest leap %.1f ms".formatted(name, kit, (read - began) / 1_000_000, (learned - read) / 1_000_000, usual / 1e6, step / 1e6, worst / 1e6);
            LevelPicture.label(picture, about, 0, 0);
            System.out.println("GROUND " + game + " " + zone + "/" + act + " " + about + " | " + said);
            ImageIO.write(picture, "png", directory.resolve("%s-%02d-%d.png".formatted(game.code(), zone, act)).toFile());
        });
    }

    private static final List<Long> TIMES = new java.util.ArrayList<>();

    /** Covers an area row by row, one row to the right and the next to the left, as one stroke; returns the slowest move, square by square or a row at a time. */
    static long draw(LevelEditorController controller, GroundBrush brush, int[] area, boolean leap) {
        long worst = 0;
        boolean pressed = false, back = false;
        int stepX = brush.stepX(), stepY = brush.stepY();
        for (int y = first(area[1], brush.startY(), stepY); y < area[3] * CELL; y += stepY, back = !back) {
            int left = first(area[0], brush.startX(), stepX), right = left;
            while (right + stepX < area[2] * CELL) right += stepX;
            for (int i = 0, pitch = leap ? Math.max(1, right - left) : stepX; i <= right - left; i += pitch) {
                controller.setWorldCursor(new EditorCursorState(back ? right - i : left + i, y));
                long began = System.nanoTime();
                if (pressed) brush.follow(); else brush.press(false);
                TIMES.add(System.nanoTime() - began);
                worst = Math.max(worst, TIMES.getLast());
                pressed = true;
            }
        }
        brush.release();
        return worst;
    }

    /** The middle of the first square whose middle lies in an area that begins at {@code cell}. */
    private static int first(int cell, int offset, int step) {
        int at = offset % step + step / 2;
        while (at < cell * CELL) at += step;
        return at;
    }

    /** Every act at half size with numbered blocks, objects and rings. */
    @ParameterizedTest
    @EnumSource(value = GameId.class, names = {"S1", "S2", "S3K"})
    void acts(GameId game) throws Exception {
        Path directory = directory("acts");
        visit(game, (zone, act, level) -> {
            int size = level.getBlockPixelSize(), columns = 2048 / size, wide = level.getMap().getWidth(), high = level.getMap().getHeight();
            // The pictures take far longer than the acts.
            IntStream.range(0, (wide + columns - 1) / columns).map(part -> part * columns).parallel().forEach(from -> {
                var picture = LevelPicture.scaled(LevelPicture.of(level, from * size, 0, columns * size, high * size, BACKDROP), 2);
                for (var ring : level.getRings()) dot(picture, ring.x() / 2 - from * size / 2, ring.y() / 2, 0xFFE040);
                for (var object : level.getObjects()) {
                    int x = object.x() / 2 - from * size / 2, y = object.y() / 2;
                    if (x < 0 || x >= picture.getWidth()) continue;
                    dot(picture, x, y, 0xFF40FF);
                    LevelPicture.label(picture, "%02X:%02X".formatted(object.objectId(), object.subtype()), x + 3, y);
                }
                for (int y = 0; y < high; y++) for (int x = 0; x < columns; x++) {
                    for (int i = 0; i < size / 2; i += 4) { dot1(picture, x * size / 2 + i, y * size / 2); dot1(picture, x * size / 2, y * size / 2 + i); }
                    LevelPicture.label(picture, (from + x) + "," + y, x * size / 2 + 1, y * size / 2 + 1);
                }
                try { ImageIO.write(picture, "png", directory.resolve("%s-%02d-%d-%03d.png".formatted(game.code(), zone, act, from)).toFile()); }
                catch (IOException unwritten) { throw new UncheckedIOException(unwritten); }
            });
        });
    }

    private static void dot(BufferedImage image, int x, int y, int colour) {
        for (int i = 0; i < 9; i++) { int px = x + i % 3 - 1, py = y + i / 3 - 1; if (px >= 0 && py >= 0 && px < image.getWidth() && py < image.getHeight()) image.setRGB(px, py, colour); }
    }
    private static void dot1(BufferedImage image, int x, int y) { if (x < image.getWidth() && y < image.getHeight()) image.setRGB(x, y, 0xFFFFFF); }

    /** Every ready-made piece at life size, with the shapes a player touches beside it. */
    @ParameterizedTest
    @EnumSource(value = GameId.class, names = {"S1", "S2", "S3K"})
    void pieces(GameId game) throws Exception {
        Path directory = directory("pieces");
        start(game);
        var shelf = module.getGameService(ReadyMadePieces.class);
        for (int zone = 0; zone < module.getZoneRegistry().getZoneCount(); zone++) for (int act = 0; act < module.getZoneRegistry().getActCount(zone); act++) {
            int number = 0;
            for (var place : shelf.places(zone, act)) {
                if (place.act() != act) continue;
                levels.loadZoneAndAct(zone, act, LevelLoadMode.PREVIEW_CAPTURE);
                Level level = LevelObjectArt.authoringLibrary(levels.getCurrentLevel(), module.getObjectArtProvider());
                int size = level.getBlockPixelSize(), width = place.width() * size, height = place.height() * size;
                var picture = new BufferedImage(width * 2 + 8, height, BufferedImage.TYPE_INT_RGB);
                for (int side = 0; side < 2; side++) {
                    var part = LevelPicture.of(level, place.x() * size, place.y() * size, width, height, BACKDROP);
                    if (side == 1) LevelPicture.solids(part, level, place.x() * size, place.y() * size);
                    for (var object : level.getObjects()) dot(part, object.x() - place.x() * size, object.y() - place.y() * size, 0xFF40FF);
                    for (var ring : level.getRings()) dot(part, ring.x() - place.x() * size, ring.y() - place.y() * size, 0xFFE040);
                    picture.getGraphics().drawImage(part, side * (width + 8), 0, null);
                }
                ImageIO.write(picture, "png", directory.resolve("%s-%02d-%d-%02d-%s.png".formatted(game.code(), zone, act, number++, place.kind())).toFile());
            }
        }
    }
}
