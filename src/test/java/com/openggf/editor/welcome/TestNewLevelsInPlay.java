package com.openggf.editor.welcome;

import com.openggf.debug.playback.Bk2FrameInput;
import com.openggf.editor.project.EditorCampaignExportService;
import com.openggf.editor.project.EditorProjectDocument;
import com.openggf.editor.project.EditorProjectSpawnValidator;
import com.openggf.editor.project.EditorProjectStore;
import com.openggf.editor.project.SourceStages;
import com.openggf.editor.terrain.LevelPicture;
import com.openggf.editor.welcome.EditorStarterTemplates.Template;
import com.openggf.game.GameId;
import com.openggf.game.GameModule;
import com.openggf.game.GameModuleRegistry;
import com.openggf.game.GameServices;
import com.openggf.game.LevelLoadMode;
import com.openggf.game.ZoneKey;
import com.openggf.game.internal.StockActs;
import com.openggf.game.modzone.StockModLevelSettingsProvider;
import com.openggf.level.Level;
import com.openggf.level.Pattern;
import com.openggf.level.objects.AbstractResultsScreen;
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
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.List;

import static com.openggf.sprites.playable.AbstractPlayableSprite.INPUT_JUMP;
import static com.openggf.sprites.playable.AbstractPlayableSprite.INPUT_RIGHT;
import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * New levels in the style of every act of the three games, made from the act as the New project page
 * reads it, shared as a mod and played from the start to the goal. With {@code -Dopenggf.survey.dir=...}
 * it draws sheets for a person to look at: the act itself, then each level one second into play and
 * further along, the copy of every act beside the act, and the whole ground of every starting point.
 * They hold ROM art and are never committed.
 */
@Isolated
class TestNewLevelsInPlay {
    private static final GameplayCaptureSession.Settings SETTINGS = new GameplayCaptureSession.Settings(320, "sonic", "", "off", null, null, null);
    private static final int WIDTH = 320, HEIGHT = 224, LABEL = 16, ROWS = 4;
    /** The second picture is taken where the camera has gone this far. */
    private static final int FURTHER = 900;

    /** @param goal where the level ends, or -1 for one that is only looked at */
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
        var files = new ArrayList<Path>();
        var pictures = new ArrayList<BufferedImage>();
        var acts = new ArrayList<BufferedImage>();
        var failures = new ArrayList<String>();
        var more = new ArrayList<Made>();
        var moreFiles = new ArrayList<Path>();
        boolean look = System.getProperty("openggf.survey.dir") != null;
        try (var session = new GameplayCaptureSession(SETTINGS)) {
            session.boot(rom.toPath(), 0, 0, SETTINGS);
            session.step(new Bk2FrameInput(0, 0, 0, false, ""));
            var levels = GameServices.level();
            var module = levels.getGameModule();
            var zones = module.getZoneRegistry();
            var stock = module.getGameService(StockActs.class);
            for (int zone = 0; zone < zones.getZoneCount(); zone++) for (int act = 0; act < zones.getActCount(zone); act++) {
                if (look) {
                    levels.loadZoneAndAct(zone, act, LevelLoadMode.FULL);
                    for (int i = 0; i < 60; i++) session.step(new Bk2FrameInput(0, 0, 0, false, ""));
                    acts.add(picture(session));
                }
                levels.loadZoneAndAct(zone, act, LevelLoadMode.PREVIEW_CAPTURE);
                var library = stock.read(GameServices.rom().getRom(), zone, act);
                if (look) save("background", "%s-%02d-%d".formatted(game.code(), zone, act), LevelPicture.of(library, 1, 0, 0, 2048, 1024, 0x406080));
                String at = "%s %d-%d %s ".formatted(game.code(), zone, act, zones.getZoneName(zone));
                for (var template : EditorStarterTemplates.availableFor(game)) {
                    if (template == Template.STOCK_COPY && !look) continue;
                    EditorStarterTemplates.Start start;
                    try { start = EditorStarterTemplates.start(module, library, zone, act, "test", template, "Made"); }
                    catch (IOException | RuntimeException impossible) { failures.add(at + template + " can't be made: " + impossible.getMessage()); continue; }
                    var document = start.document();
                    var file = directory.resolve("%d-%d-%s.ogfproject".formatted(zone, act, template));
                    if (template == Template.STOCK_COPY) {
                        if (start.outcome() == EditorStarterTemplates.Outcome.FRESH) continue;
                        new EditorProjectStore().save(file, document);
                        more.add(new Made(at + template + " picture " + (acts.size() - 1), -1));
                        moreFiles.add(file);
                        continue;
                    }
                    if (look && template != Template.EMPTY) ground(game, zone, act, template, document);
                    if (template != Template.EMPTY) {
                        assertEquals("openggf:authored-goal", document.level().getObjects().getLast().objectKey(),
                                at + template + " must work in any campaign slot before sharing");
                    }
                    if (!saysWhatItIs(start, template)) failures.add(at + template + " is not " + start.outcome());
                    if (template == Template.FLAT_GROUND) {
                        var fromPlay = EditorStarterTemplates.build(module, levels.getCurrentLevel(), zone, act, "test", template, "Made");
                        var different = difference(document.level(), fromPlay.level(), SourceStages.movingTiles(game, SourceStages.of(document)));
                        if (!different.isEmpty()) failures.add(at + "looks different on the New project page: " + different);
                        int lost = lostBackground(module, document, library);
                        if (lost > 0) failures.add(at + "lost " + lost + " pixels of its background");
                    }
                    if (template != Template.LOOP_RUN || start.outcome() != EditorStarterTemplates.Outcome.AS_NAMED) continue;
                    new EditorProjectStore().save(file, document);
                    more.add(new Made(at + template, document.level().getObjects().getLast().x()));
                    moreFiles.add(file);
                }
                for (var template : List.of(Template.FLAT_GROUND, Template.HILLS)) {
                    var document = EditorStarterTemplates.build(module, library, zone, act, "test", template, "Made");
                    String name = "%s %d-%d %s %s".formatted(game.code(), zone, act, zones.getZoneName(zone), template);
                    if (document.metadata().startY() > 600) { failures.add(name + " has no ground"); continue; }
                    var goal = document.level().getObjects().getLast();
                    made.add(new Made(name, goal.x()));
                    var file = directory.resolve("%d-%d-%s.ogfproject".formatted(zone, act, template));
                    new EditorProjectStore().save(file, document);
                    files.add(file);
                }
            }
        }
        int sheeted = made.size();
        made.addAll(more);
        files.addAll(moreFiles);
        var copies = new ArrayList<BufferedImage>();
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
                if (made.get(i).goal() < 0) {
                    for (int frame = 0; frame < 60; frame++) session.step(new Bk2FrameInput(0, 0, 0, false, ""));
                    copies.add(acts.get(Integer.parseInt(made.get(i).name().substring(made.get(i).name().lastIndexOf(' ') + 1))));
                    copies.add(picture(session));
                    continue;
                }
                String outcome = play(session, made.get(i).goal(), i < sheeted ? pictures : new ArrayList<>());
                if (!outcome.startsWith("finished")) failures.add(made.get(i).name() + ": " + outcome);
            }
        }
        if (look) {
            sheets(game, made.subList(0, sheeted), acts, pictures);
            copies(game, made.stream().filter(level -> level.goal() < 0).map(Made::name).toList(), copies);
        }
        assertEquals(List.of(), failures);
    }

    /** What of the picture differs between two levels, apart from tiles that move, as they may be caught at another moment. */
    private static List<String> difference(Level first, Level second, BitSet moving) {
        var different = new ArrayList<String>();
        if (!Arrays.equals(first.getMap().getData(), second.getMap().getData())) different.add("map");
        for (int i = 0; i < Math.max(first.getBlockCount(), second.getBlockCount()); i++)
            if (i >= first.getBlockCount() || i >= second.getBlockCount() || !Arrays.equals(first.getBlock(i).saveState(), second.getBlock(i).saveState())) different.add("block " + i);
        for (int i = 0; i < Math.max(first.getChunkCount(), second.getChunkCount()); i++)
            if (i >= first.getChunkCount() || i >= second.getChunkCount() || !Arrays.equals(first.getChunk(i).saveState(), second.getChunk(i).saveState())) different.add("chunk " + i);
        byte[] one = new byte[Pattern.PATTERN_SIZE_IN_MEM], other = new byte[Pattern.PATTERN_SIZE_IN_MEM];
        for (int i = 0; i < Math.min(first.getPatternCount(), second.getPatternCount()); i++) {
            if (moving.get(i)) continue;
            first.getPattern(i).copyInto(one, 0);
            second.getPattern(i).copyInto(other, 0);
            if (!Arrays.equals(one, other)) different.add("tile " + i);
        }
        if (first.getPatternCount() != second.getPatternCount()) different.add("tiles " + first.getPatternCount() + " and " + second.getPatternCount());
        for (int line = 0; line < 4; line++) for (int color = 0; color < 16; color++) {
            var is = first.getPalette(line).getColor(color);
            var was = second.getPalette(line).getColor(color);
            if (is.r != was.r || is.g != was.g || is.b != was.b) different.add("colour " + line + "/" + color);
        }
        return different.size() > 20 ? List.copyOf(different.subList(0, 20)) : different;
    }

    /** Pixels of the background as it is at the start of the act that the level does not show. */
    private static int lostBackground(GameModule module, EditorProjectDocument document, Level act) {
        var source = document.metadata().settings().background();
        if (source == null) return 0;
        int x = ((StockModLevelSettingsProvider) module.getModLevelSettingsProvider()).windowX(source), lost = 0;
        var stock = LevelPicture.of(act, 1, x, 0, 512, 256, 0);
        // The layer goes round where the level ends.
        int width = document.level().getMap().getWidth() * document.level().getBlockPixelSize();
        var made = LevelPicture.of(document.level(), 1, x % width, 0, 512, 256, 0);
        for (int y = 0; y < 256; y++) for (int i = 0; i < 512; i++) if (stock.getRGB(i, y) != made.getRGB(i, y)) lost++;
        return lost;
    }

    /** Whether the ground is what its card says: hills to run over, steps to hop up, a loop. */
    private static boolean saysWhatItIs(EditorStarterTemplates.Start start, Template template) {
        if (template == Template.EMPTY || template == Template.SKY_PLATFORMS) return start.outcome() == EditorStarterTemplates.Outcome.AS_NAMED;
        var level = start.document().level();
        int width = level.getMap().getWidth() * level.getBlockPixelSize(), height = level.getMap().getHeight() * level.getBlockPixelSize();
        int hops = 0, lowest = 0, highest = height;
        var tops = new int[width / 4];
        boolean under = false, hop = false;
        for (int x = 0; x < width; x += 4) {
            int y = 0;
            while (y < height && !EditorProjectSpawnValidator.insideTerrain(level, x, y)) y++;
            tops[x / 4] = y;
            // No slope rises that much within a cell.
            boolean steep = x >= 16 && Math.abs(y - tops[x / 4 - 4]) >= 24;
            if (steep && !hop) hops++;
            hop = steep;
            lowest = Math.max(lowest, y);
            highest = Math.min(highest, y);
            for (int clear = 0; y < height && !under; y++) {
                clear = EditorProjectSpawnValidator.insideTerrain(level, x, y) ? 0 : clear + 1;
                under = clear > 100;
            }
        }
        return switch (start.outcome()) {
            case AS_NAMED -> switch (template) {
                case FLAT_GROUND -> lowest - highest < 8;
                case HILLS -> hops < 8 && lowest - highest >= 16;
                default -> under;
            };
            case HILLS_NO_LOOP -> hops < 8 && lowest - highest >= 16;
            // Two steps up and two down for each of the two hills.
            case STEPS, STEPS_NO_LOOP -> hops == 8;
            default -> false;
        };
    }

    /** Waits a second, then runs right and jumps whenever something holds the player up. */
    private static String play(GameplayCaptureSession session, int goal, List<BufferedImage> pictures) throws Exception {
        var sonic = session.player();
        for (int i = 0; i < 60; i++) session.step(new Bk2FrameInput(0, 0, 0, false, ""));
        pictures.add(picture(session));
        String outcome = "stuck";
        if (sonic.getDead() || sonic.getAir()) outcome = "has no ground at the start";
        else {
            int before = sonic.getCentreX(), still = 0, jump = 0, jumps = 0;
            boolean seen = false;
            for (int frame = 0; frame < 1500; frame++) {
                if (jump > 0) jump--;
                else if (still > 12 && !sonic.getAir()) { jump = 24; jumps++; still = 0; }
                session.step(new Bk2FrameInput(0, INPUT_RIGHT | (jump > 2 ? INPUT_JUMP : 0), jump > 2 ? 1 : 0, false, ""));
                int x = sonic.getCentreX();
                still = x == before ? still + 1 : 0;
                before = x;
                if (!seen && GameServices.camera().getX() >= FURTHER) { pictures.add(picture(session)); seen = true; }
                if (sonic.getDead() || sonic.isHurt()) { outcome = "was hurt at " + x + "," + sonic.getCentreY(); break; }
                if (x >= goal) {
                    // A stock signpost can retire in a later campaign slot. Reaching
                    // its coordinates still leaves the player stranded at the edge.
                    outcome = reachesResults(session)
                            ? "finished after " + frame + " frames with " + jumps + " jumps"
                            : "crossed the goal at " + goal + " without reaching results";
                    break;
                }
            }
            if (outcome.equals("stuck")) outcome = "stuck at " + sonic.getCentreX() + "," + sonic.getCentreY();
            if (seen) return outcome;
        }
        pictures.add(picture(session));
        return outcome;
    }

    private static boolean reachesResults(GameplayCaptureSession session) throws Exception {
        var objects = GameServices.level().getObjectManager();
        var right = new Bk2FrameInput(0, INPUT_RIGHT, 0, false, "");
        for (int frame = 0; frame < 600; frame++) {
            session.step(right);
            for (var object : objects.getActiveObjects()) {
                if (object instanceof AbstractResultsScreen && !object.isDestroyed()) return true;
            }
        }
        return false;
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

    /** Every act beside its copy, two pairs in a row. */
    private static void copies(GameId game, List<String> names, List<BufferedImage> pictures) throws Exception {
        int perSheet = ROWS * 2;
        for (int from = 0; from < names.size(); from += perSheet) {
            int to = Math.min(names.size(), from + perSheet);
            var sheet = new BufferedImage(WIDTH * 4, (HEIGHT + LABEL) * ((to - from + 1) / 2), BufferedImage.TYPE_INT_RGB);
            var pen = sheet.createGraphics();
            pen.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 12));
            for (int i = from; i < to; i++) {
                int y = (i - from) / 2 * (HEIGHT + LABEL), x = i % 2 * WIDTH * 2;
                pen.drawString(names.get(i), x + 4, y + 12);
                for (int part = 0; part < 2; part++) pen.drawImage(pictures.get(i * 2 + part), x + part * WIDTH, y + LABEL, null);
            }
            pen.dispose();
            ImageIO.write(sheet, "png", Path.of(System.getProperty("openggf.survey.dir")).resolve("copy-%s-%02d.png".formatted(game.code(), from / perSheet + 1)).toFile());
        }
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
