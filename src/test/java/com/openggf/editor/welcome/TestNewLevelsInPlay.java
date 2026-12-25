package com.openggf.editor.welcome;

import com.openggf.debug.playback.Bk2FrameInput;
import com.openggf.editor.project.EditorCampaignExportService;
import com.openggf.editor.project.EditorProjectDocument;
import com.openggf.editor.project.EditorProjectStore;
import com.openggf.editor.terrain.LevelPicture;
import com.openggf.editor.welcome.EditorStarterTemplates.Template;
import com.openggf.game.GameId;
import com.openggf.game.GameModuleRegistry;
import com.openggf.game.GameServices;
import com.openggf.game.LevelLoadMode;
import com.openggf.game.ZoneKey;
import com.openggf.tests.RomTestUtils;
import com.openggf.tools.GameplayCaptureSession;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.Isolated;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Font;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static com.openggf.sprites.playable.AbstractPlayableSprite.INPUT_JUMP;
import static com.openggf.sprites.playable.AbstractPlayableSprite.INPUT_RIGHT;
import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * New levels in the style of every act of the three games, shared as a mod and played from the start
 * to the goal. With {@code -Dopenggf.survey.dir=...} it draws sheets for a person to look at: the
 * act itself, then each level one second into play and further along, and the whole ground of every
 * starting point. They hold ROM art and are never committed.
 */
@Isolated
class TestNewLevelsInPlay {
    private static final GameplayCaptureSession.Settings SETTINGS = new GameplayCaptureSession.Settings(320, "sonic", "", "off", null, null, null);
    private static final int WIDTH = 320, HEIGHT = 224, LABEL = 16, ROWS = 4;
    /** The second picture is taken where the camera has gone this far. */
    private static final int FURTHER = 900;

    private record Made(String name, int goal) { }

    @TempDir Path directory;

    @ParameterizedTest @EnumSource(value = GameId.class, names = {"S1", "S2", "S3K"})
    void everyZoneMakesALevelThatLooksLikeItAndCanBeFinished(GameId game) throws Exception {
        File rom = switch (game) {
            case S1 -> RomTestUtils.ensureSonic1RomAvailable();
            case S2 -> RomTestUtils.ensureSonic2RomAvailable();
            default -> RomTestUtils.ensureSonic3kRomAvailable();
        };
        assumeTrue(rom != null, "Needs the " + game + " ROM");
        var made = new ArrayList<Made>();
        var plain = new ArrayList<String>();
        var files = new ArrayList<Path>();
        var pictures = new ArrayList<BufferedImage>();
        var acts = new ArrayList<BufferedImage>();
        var failures = new ArrayList<String>();
        boolean look = System.getProperty("openggf.survey.dir") != null;
        try (var session = new GameplayCaptureSession(SETTINGS)) {
            session.boot(rom.toPath(), 0, 0, SETTINGS);
            session.step(new Bk2FrameInput(0, 0, 0, false, ""));
            var levels = GameServices.level();
            var module = levels.getGameModule();
            var zones = module.getZoneRegistry();
            for (int zone = 0; zone < zones.getZoneCount(); zone++) for (int act = 0; act < zones.getActCount(zone); act++) {
                if (look) {
                    levels.loadZoneAndAct(zone, act, LevelLoadMode.FULL);
                    for (int i = 0; i < 60; i++) session.step(new Bk2FrameInput(0, 0, 0, false, ""));
                    acts.add(picture(session));
                }
                levels.loadZoneAndAct(zone, act, LevelLoadMode.PREVIEW_CAPTURE);
                if (look) save("background", "%s-%02d-%d".formatted(game.code(), zone, act), LevelPicture.of(levels.getCurrentLevel(), 1, 0, 0, 2048, 1024, 0x406080));
                if (look) for (var template : EditorStarterTemplates.availableFor(game)) if (template != Template.EMPTY && template != Template.STOCK_COPY)
                    ground(game, zone, act, template, EditorStarterTemplates.build(module, levels.getCurrentLevel(), zone, act, "test", template, "Made"));
                for (var template : List.of(Template.FLAT_GROUND, Template.HILLS)) {
                    var document = EditorStarterTemplates.build(module, levels.getCurrentLevel(), zone, act, "test", template, "Made");
                    String name = "%s %d-%d %s %s".formatted(game.code(), zone, act, zones.getZoneName(zone), template);
                    if (document.metadata().settings().background() == null) plain.add(name);
                    if (document.metadata().startY() > 600) { failures.add(name + " has no ground"); continue; }
                    var goal = document.level().getObjects().getLast();
                    made.add(new Made(name, goal.x()));
                    var file = directory.resolve("%d-%d-%s.ogfproject".formatted(zone, act, template));
                    new EditorProjectStore().save(file, document);
                    files.add(file);
                }
            }
        }
        var jar = directory.resolve("made.jar");
        new EditorCampaignExportService().export(files, new EditorCampaignExportService.Request(jar, "made-test", "Made", "1.0.0", "Test", "made"),
                GameModuleRegistry.createStockModule(game));
        try (var session = new GameplayCaptureSession(SETTINGS)) {
            session.applyMod(jar);
            session.boot(rom.toPath(), 0, 0, SETTINGS);
            session.step(new Bk2FrameInput(0, 0, 0, false, ""));
            int zone = GameServices.level().getGameModule().getZoneRegistry().resolveZoneKey(ZoneKey.mod("made-test", "made")).orElseThrow();
            for (int i = 0; i < made.size(); i++) {
                GameServices.level().loadZoneAndAct(zone, i, LevelLoadMode.FULL);
                String outcome = play(session, made.get(i).goal(), pictures);
                System.out.println("MADE " + made.get(i).name() + ": " + outcome);
                if (!outcome.startsWith("finished")) failures.add(made.get(i).name() + ": " + outcome);
            }
        }
        System.out.println("PLAIN " + plain);
        if (look) sheets(game, made, acts, pictures);
        assertEquals(List.of(), failures);
    }

    /** Waits a second, then runs right and jumps whenever nothing moves forward. */
    private static String play(GameplayCaptureSession session, int goal, List<BufferedImage> pictures) throws Exception {
        var sonic = session.player();
        for (int i = 0; i < 60; i++) session.step(new Bk2FrameInput(0, 0, 0, false, ""));
        pictures.add(picture(session));
        String outcome = "stuck";
        if (sonic.getDead() || sonic.getAir()) outcome = "has no ground at the start";
        else {
            int furthest = sonic.getCentreX(), still = 0, jump = 0, jumps = 0;
            boolean seen = false;
            for (int frame = 0; frame < 1500; frame++) {
                if (jump > 0) jump--;
                else if (still > 12 && !sonic.getAir()) { jump = 24; jumps++; still = 0; }
                session.step(new Bk2FrameInput(0, INPUT_RIGHT | (jump > 2 ? INPUT_JUMP : 0), jump > 2 ? 1 : 0, false, ""));
                int x = sonic.getCentreX();
                if (x > furthest) { furthest = x; still = 0; } else still++;
                if (!seen && GameServices.camera().getX() >= FURTHER) { pictures.add(picture(session)); seen = true; }
                if (sonic.getDead() || sonic.isHurt()) { outcome = "was hurt at " + x + "," + sonic.getCentreY(); break; }
                if (x >= goal) { outcome = "finished after " + frame + " frames with " + jumps + " jumps"; break; }
            }
            if (outcome.equals("stuck")) outcome = "stuck at " + sonic.getCentreX() + "," + sonic.getCentreY();
            if (seen) return outcome;
        }
        pictures.add(picture(session));
        return outcome;
    }

    private static BufferedImage picture(GameplayCaptureSession session) throws Exception {
        if (System.getProperty("openggf.survey.dir") == null) return null;
        var image = session.render();
        var picture = new BufferedImage(image.width(), image.height(), BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < image.height(); y++) for (int x = 0; x < image.width(); x++) picture.setRGB(x, y, image.pixels()[y * image.width() + x]);
        return picture;
    }

    private static void ground(GameId game, int zone, int act, Template template, EditorProjectDocument document) throws Exception {
        var level = document.level();
        save("ground", "%s-%02d-%d-%s".formatted(game.code(), zone, act, template), LevelPicture.of(level, 0, 0,
                level.getMap().getWidth() * level.getBlockPixelSize(), level.getMap().getHeight() * level.getBlockPixelSize(), 0x406080));
    }

    /** Keeps a picture at half size. */
    private static void save(String kind, String name, BufferedImage picture) throws Exception {
        var small = new BufferedImage(picture.getWidth() / 2, picture.getHeight() / 2, BufferedImage.TYPE_INT_RGB);
        var pen = small.createGraphics();
        pen.drawImage(picture, 0, 0, small.getWidth(), small.getHeight(), null);
        pen.dispose();
        ImageIO.write(small, "png", Files.createDirectories(Path.of(System.getProperty("openggf.survey.dir"), kind)).resolve(name + ".png").toFile());
    }

    /** Five pictures in a row for each act: the act, then flat ground and hills, each at the start and further along. */
    private static void sheets(GameId game, List<Made> made, List<BufferedImage> acts, List<BufferedImage> pictures) throws Exception {
        int perSheet = ROWS * 2;
        for (int from = 0; from < made.size(); from += perSheet) {
            int to = Math.min(made.size(), from + perSheet);
            var sheet = new BufferedImage(WIDTH * 5, (HEIGHT + LABEL) * ((to - from + 1) / 2), BufferedImage.TYPE_INT_RGB);
            var pen = sheet.createGraphics();
            pen.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 12));
            pen.setColor(Color.WHITE);
            for (int i = from; i < to; i++) {
                int y = (i - from) / 2 * (HEIGHT + LABEL), x = WIDTH * (1 + i % 2 * 2);
                if (i % 2 == 0) {
                    pen.drawString("the act itself", 4, y + 12);
                    pen.drawImage(acts.get(i / 2), 0, y + LABEL, null);
                }
                pen.drawString(made.get(i).name(), x + 4, y + 12);
                for (int part = 0; part < 2; part++) pen.drawImage(pictures.get(i * 2 + part), x + part * WIDTH, y + LABEL, null);
            }
            pen.dispose();
            ImageIO.write(sheet, "png", Files.createDirectories(Path.of(System.getProperty("openggf.survey.dir")))
                    .resolve("%s-%02d.png".formatted(game.code(), from / perSheet + 1)).toFile());
        }
    }
}
