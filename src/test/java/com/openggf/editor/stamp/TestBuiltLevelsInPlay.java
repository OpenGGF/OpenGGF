package com.openggf.editor.stamp;

import com.openggf.debug.playback.Bk2FrameInput;
import com.openggf.editor.LevelEditorController;
import com.openggf.editor.project.EditorCampaignExportService;
import com.openggf.editor.project.EditorProjectDocument;
import com.openggf.editor.project.EditorProjectStore;
import com.openggf.editor.terrain.ExampleAct;
import com.openggf.editor.terrain.GroundBrush;
import com.openggf.editor.terrain.GroundKit;
import com.openggf.editor.welcome.EditorStarterTemplates;
import com.openggf.game.GameId;
import com.openggf.game.GameModule;
import com.openggf.game.GameModuleRegistry;
import com.openggf.game.GameServices;
import com.openggf.game.LevelLoadMode;
import com.openggf.game.ZoneKey;
import com.openggf.game.internal.ReadyMadePieces;
import com.openggf.game.internal.ReadyMadePieces.Kind;
import com.openggf.game.internal.ReadyMadePieces.Place;
import com.openggf.game.modzone.ModZoneStockObjects;
import com.openggf.game.session.EditorCursorState;
import com.openggf.level.Level;
import com.openggf.level.LevelObjectArt;
import com.openggf.level.RecordedArt;
import com.openggf.level.metadata.ObjectPreview;
import com.openggf.level.metadata.ObjectPreviewProvider;
import com.openggf.level.objects.ObjectArtKeys;
import com.openggf.platform.image.PixelImage;
import com.openggf.platform.image.PngCodec;
import com.openggf.sprites.NativePositionOps;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.tests.RomTestUtils;
import com.openggf.tools.GameplayCaptureSession;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.Isolated;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** What the ground brush and the ready-made pieces build is shared as a mod and run through from left to right. */
@Isolated
class TestBuiltLevelsInPlay {
    private static final GameplayCaptureSession.Settings SETTINGS = new GameplayCaptureSession.Settings(320, "sonic", "", "off", null, null, null);
    private static final Bk2FrameInput IDLE = new Bk2FrameInput(0, 0, 0, false, "");
    private static final int RIGHT = AbstractPlayableSprite.INPUT_RIGHT, JUMP = AbstractPlayableSprite.INPUT_JUMP;
    /** Blocks left empty around a piece, the speed Sonic has after a short run on the flat, and the one a spin dash gives him. */
    private static final int MARGIN = 2, RUNNING = 0x600, DASHING = 0xA00;

    /** One level to run through: every place to stand at its left end, where the run ends, how far the ground is flat, and whether there is a loop. */
    private record Course(String name, List<int[]> starts, int left, int right, int flat, boolean loop) { }

    @TempDir Path directory;

    @ParameterizedTest @EnumSource(value = GameId.class, names = {"S1", "S2", "S3K"})
    void sonicRunsThroughEveryPiece(GameId game) throws Exception {
        var rom = rom(game);
        var courses = new ArrayList<Course>();
        var files = new ArrayList<Path>();
        try (var session = new GameplayCaptureSession(SETTINGS)) {
            session.boot(rom.toPath(), 0, 0, SETTINGS);
            session.step(IDLE);
            var levels = GameServices.level();
            var module = levels.getGameModule();
            var shelf = module.getGameService(ReadyMadePieces.class);
            var seen = new java.util.HashSet<List<Object>>();
            for (int zone = 0; zone < module.getZoneRegistry().getZoneCount(); zone++) for (int act = 0; act < module.getZoneRegistry().getActCount(zone); act++) {
                List<Place> places = shelf.places(zone, act);
                if (places.isEmpty()) continue;
                var collector = new ReadyPieces.Collector(module, zone, places);
                for (int source : places.stream().mapToInt(Place::act).distinct().toArray()) {
                    levels.loadZoneAndAct(zone, source, LevelLoadMode.PREVIEW_CAPTURE);
                    collector.read(source, LevelObjectArt.authoringLibrary(levels.getCurrentLevel(), module.getObjectArtProvider()));
                }
                levels.loadZoneAndAct(zone, act, LevelLoadMode.PREVIEW_CAPTURE);
                Level own = levels.getCurrentLevel();
                int number = 0;
                for (Place place : places) {
                    var document = EditorStarterTemplates.build(module, own, zone, act, "test", EditorStarterTemplates.Template.EMPTY, "Piece");
                    var controller = new LevelEditorController();
                    controller.attachLevel(document.level());
                    controller.configureSpawnEditing(module.createObjectRegistry(), module.getObjectPlacementEncoding());
                    String name = "%s-%d-%d-%02d-%s".formatted(game.code(), zone, act, number, place.kind());
                    var fitting = collector.pieces().fitting(document.level(), controller::createsObject);
                    assertEquals(places.size(), fitting.size(), name + " offers " + fitting.stream().map(Stamp::name).toList());
                    // The same piece offered in another act of the zone needs no second run.
                    if (!seen.add(List.of(zone, place))) { number++; continue; }
                    Stamp stamp = fitting.get(number++);
                    if (place.kind() == Kind.RINGS) {
                        assertFalse(stamp.rings().isEmpty(), name + " has no rings");
                        continue;
                    }
                    courses.add(put(module, document, controller, stamp, place, name));
                    var file = directory.resolve(name + ".ogfproject");
                    new EditorProjectStore().save(file, document);
                    files.add(file);
                }
            }
        }
        play(game, rom, courses, files);
    }

    /** A floor with a raised part, drawn with the brush in the art of every act that teaches it to. */
    @ParameterizedTest @EnumSource(value = GameId.class, names = {"S1", "S2", "S3K"})
    void sonicRunsOverDrawnGroundInEveryZone(GameId game) throws Exception {
        var rom = rom(game);
        var courses = new ArrayList<Course>();
        var files = new ArrayList<Path>();
        try (var session = new GameplayCaptureSession(SETTINGS)) {
            session.boot(rom.toPath(), 0, 0, SETTINGS);
            session.step(IDLE);
            var levels = GameServices.level();
            var module = levels.getGameModule();
            for (int zone = 0; zone < module.getZoneRegistry().getZoneCount(); zone++) for (int act = 0; act < module.getZoneRegistry().getActCount(zone); act++) {
                if (act > 0 && game != GameId.S3K) continue;
                levels.loadZoneAndAct(zone, act, LevelLoadMode.PREVIEW_CAPTURE);
                Level own = levels.getCurrentLevel();
                var kit = GroundKit.learn(new ExampleAct(LevelObjectArt.authoringLibrary(own, module.getObjectArtProvider()), ModZoneStockObjects.of(module)::groundMayUse), module, zone, act);
                if (kit.skill() == GroundKit.Skill.NONE) continue;
                var document = EditorStarterTemplates.build(module, own, zone, act, "test", EditorStarterTemplates.Template.EMPTY, "Drawn");
                var controller = new LevelEditorController();
                controller.attachLevel(document.level());
                // As in the editor, the cursor also goes where the camera does not.
                controller.setCanvasNavigationSupplier(() -> true);
                var brush = new GroundBrush(controller, () -> kit);
                brush.take();
                String name = "%s-%d-%d-drawn".formatted(game.code(), zone, act);
                int width = document.level().getMap().getWidth() * document.level().getBlockPixelSize(), raised = width / 2;
                draw(controller, brush, 0, 512, width, 640);
                int top = first(512, brush.startY(), brush.stepY()) - brush.stepY();
                // Higher than this is more than one jump.
                if (brush.stepY() <= 64) draw(controller, brush, raised, top, raised + 256, top + 1);
                int floor = floor(document.level(), 100, 300, 700);
                assertTrue(floor > 0, name + " drew no floor");
                document.setMetadata(document.metadata().withStart(100, floor - 20));
                courses.add(new Course(name, List.of(new int[] {100, floor}), 0, document.metadata().maxX() + 296, raised - 192, false));
                var file = directory.resolve(name + ".ogfproject");
                new EditorProjectStore().save(file, document);
                files.add(file);
                // Large enough to show what lies deep inside, and the same whichever part comes first.
                int[][] parts = {{256, 192, 1024, 832}, {1024, 576, 1408, 832}, {512, 64, 768, 192}};
                int[][] shown = new int[2][];
                for (int turn = 0; turn < 2; turn++) {
                    var level = EditorStarterTemplates.build(module, own, zone, act, "test", EditorStarterTemplates.Template.EMPTY, "Order").level();
                    controller.attachLevel(level);
                    brush.take();
                    for (int i = 0; i < parts.length; i++) { int[] at = parts[turn == 0 ? i : parts.length - 1 - i]; draw(controller, brush, at[0], at[1], at[2], at[3]); }
                    shown[turn] = shown(level);
                }
                assertArrayEquals(shown[0], shown[1], name);
            }
        }
        play(game, rom, courses, files);
    }

    /** The chunk each cell of the front layer shows and how it is turned; all empty ones are the same. */
    private static int[] shown(Level level) {
        int side = level.getChunksPerBlockSide(), width = level.getMap().getWidth() * side, height = level.getMap().getHeight() * side;
        int[] cells = new int[width * height];
        for (int y = 0; y < height; y++) for (int x = 0; x < width; x++) {
            var cell = level.getBlock(Byte.toUnsignedInt(level.getMap().getValue(0, x / side, y / side))).getChunkDesc(x % side, y % side);
            int[] chunk = level.getChunk(cell.getChunkIndex()).saveState();
            boolean plain = chunk[4] == 0 && chunk[5] == 0 && java.util.Arrays.stream(chunk, 0, 4).distinct().count() == 1;
            cells[y * width + x] = java.util.Arrays.hashCode(chunk) * 31 + (plain ? 0 : cell.get() & ~0x3FF);
        }
        return cells;
    }

    private static void draw(LevelEditorController controller, GroundBrush brush, int left, int top, int right, int bottom) {
        boolean pressed = false;
        for (int y = first(top, brush.startY(), brush.stepY()); y < bottom; y += brush.stepY()) for (int x = first(left, brush.startX(), brush.stepX()); x < right; x += brush.stepX()) {
            controller.setWorldCursor(new EditorCursorState(x, y));
            if (pressed) brush.follow(); else brush.press(false);
            pressed = true;
        }
        brush.release();
    }

    /** The middle of the first square of the brush whose middle is not before {@code from}. */
    private static int first(int from, int offset, int step) {
        int at = offset % step + step / 2;
        while (at < from) at += step;
        return at;
    }

    private static File rom(GameId game) {
        File rom = switch (game) {
            case S1 -> RomTestUtils.ensureSonic1RomAvailable();
            case S2 -> RomTestUtils.ensureSonic2RomAvailable();
            default -> RomTestUtils.ensureSonic3kRomAvailable();
        };
        assumeTrue(rom != null, "Needs the " + game + " ROM");
        return rom;
    }

    private void play(GameId game, File rom, List<Course> courses, List<Path> files) throws Exception {
        assertFalse(courses.isEmpty(), "nothing to try");
        var jar = directory.resolve("built.jar");
        new EditorCampaignExportService().export(files, new EditorCampaignExportService.Request(jar, "built-test", "Built", "1.0.0", "Test", "built"),
                GameModuleRegistry.createStockModule(game));
        var failures = new ArrayList<String>();
        try (var session = new GameplayCaptureSession(SETTINGS)) {
            session.applyMod(jar);
            session.boot(rom.toPath(), 0, 0, SETTINGS);
            session.step(IDLE);
            int zone = GameServices.level().getGameModule().getZoneRegistry().resolveZoneKey(ZoneKey.mod("built-test", "built")).orElseThrow();
            for (int i = 0; i < courses.size(); i++) {
                String outcome = run(session, courses.get(i), game, zone, i);
                System.out.println("PLAYED " + courses.get(i).name() + " " + outcome);
                if (!outcome.startsWith("through")) failures.add(courses.get(i).name() + ": " + outcome);
            }
        }
        assertEquals(List.of(), failures);
    }

    /** Places a piece the way a creator does and starts the player on the ground at its left edge. */
    private static Course put(GameModule module, EditorProjectDocument document, LevelEditorController controller, Stamp stamp, Place place, String name) {
        int size = document.level().getBlockPixelSize();
        document.resize(Math.max(document.level().getMap().getWidth(), place.width() + 2 * MARGIN), Math.max(document.level().getMap().getHeight(), place.height() + 2 * MARGIN), false);
        controller.attachLevel(document.level());
        controller.configureSpawnEditing(module.createObjectRegistry(), module.getObjectPlacementEncoding());
        controller.setWorldCursor(new EditorCursorState(MARGIN * size + size / 2, MARGIN * size + size / 2));
        controller.beginStamp(stamp);
        controller.commitPastePreview();
        var level = document.level();
        int left = MARGIN * size, top = MARGIN * size, right = left + place.width() * size, bottom = top + place.height() * size;
        int x = left + 20;
        var floors = floors(level, x, top, bottom);
        // Ground that hangs in the air may begin a little further in.
        while (floors.isEmpty() && x < left + size) floors = floors(level, x += 16, top, bottom);
        assertFalse(floors.isEmpty(), name + " has no way in on its left");
        document.setMetadata(document.metadata().withStart(x, floors.getFirst() - 20));
        int in = x;
        return new Course(name, floors.stream().map(floor -> new int[] {in, floor}).toList(), left, right, 0, place.kind() == Kind.LOOP);
    }

    private static int floor(Level level, int x, int top, int bottom) {
        var floors = floors(level, x, top, bottom);
        return floors.isEmpty() ? -1 : floors.getFirst();
    }

    /** Every place to stand with room above it, the lowest first: a way under a roof is the way in, not the roof. */
    private static List<Integer> floors(Level level, int x, int top, int bottom) {
        var floors = new ArrayList<Integer>();
        for (int y = bottom - 1; y >= top; y--) if (solid(level, x, y) && clear(level, x, y)) floors.add(y);
        return floors;
    }

    private static boolean clear(Level level, int x, int floor) {
        for (int y = floor - 1; y > floor - 40; y--) if (solid(level, x, y)) return false;
        return true;
    }

    private static boolean solid(Level level, int x, int y) {
        int size = level.getBlockPixelSize();
        var cell = level.getBlock(Byte.toUnsignedInt(level.getMap().getValue(0, x / size, y / size))).getChunkDesc(x % size / 16, y % size / 16);
        if (!cell.hasPrimarySolidity()) return false;
        int shape = level.getChunk(cell.getChunkIndex()).getSolidTileIndex();
        if (shape <= 0 || shape >= level.getSolidTileCount()) return false;
        int height = level.getSolidTile(shape).heights[cell.getHFlip() ? 15 - x % 16 : x % 16];
        if (cell.getVFlip()) height = -height;
        return height > 0 ? y % 16 >= 16 - height : height < 0 && y % 16 < -height;
    }

    /** Tries each way in at a run, then with a spin dash, until one leads through; says how it went. */
    private static String run(GameplayCaptureSession session, Course course, GameId game, int zone, int act) throws Exception {
        var tried = new ArrayList<String>();
        for (int speed : game == GameId.S1 || course.flat() > 0 ? new int[] {RUNNING} : new int[] {RUNNING, DASHING}) for (int[] start : course.starts()) {
            GameServices.level().loadZoneAndAct(zone, act, LevelLoadMode.FULL);
            var art = RecordedArt.install();
            String outcome = run(session, course, start, speed);
            var missing = art.take(own());
            // Sonic 3's shields look for the plain one of the other games before they take their own pictures.
            missing.remove(ObjectArtKeys.SHIELD);
            if (!missing.isEmpty()) return "has no picture for " + missing;
            if (outcome.startsWith("through")) return outcome + (speed == DASHING ? " after a spin dash" : "") + (tried.isEmpty() ? "" : ", not " + tried);
            tried.add(outcome);
        }
        return String.join("; ", tried);
    }

    /** The art that the level loads for the sake of what is placed in it. */
    private static java.util.Set<String> own() {
        var level = GameServices.level();
        if (!(level.getGameModule().createObjectRegistry() instanceof ObjectPreviewProvider previews)) return java.util.Set.of();
        return level.getCurrentLevel().getObjects().stream().flatMap(object -> previews.objectPreview(object).parts().stream())
                .map(ObjectPreview.Part::artKey).collect(java.util.stream.Collectors.toSet());
    }

    /** Runs right and jumps whenever nothing moves forward. */
    private static String run(GameplayCaptureSession session, Course course, int[] at, int speed) throws Exception {
        var sonic = session.player();
        NativePositionOps.writeXPosResetSubpixel(sonic, at[0]);
        NativePositionOps.writeYPosResetSubpixel(sonic, at[1] - 20);
        boolean over = false, looked = false;
        for (int i = 0; i < 40; i++) { session.step(IDLE); over |= upsideDown(sonic); }
        if (!over && sonic.getAir()) return "fell at the way in, at " + sonic.getCentreX() + "," + sonic.getCentreY();
        look(session, course, 0);
        sonic.setGSpeed((short) speed);
        sonic.setXSpeed((short) speed);
        int start = sonic.getCentreY(), furthest = sonic.getCentreX(), stuck = 0, jump = 0, jumps = 0, middle = (course.left() + course.right()) / 2;
        var way = new StringBuilder();
        for (int frame = 0; frame < 900; frame++) {
            if (jump > 0) jump--;
            else if (stuck > 20 && !sonic.getAir()) { jump = 24; jumps++; stuck = 0; }
            session.step(new Bk2FrameInput(0, RIGHT | (jump > 2 ? JUMP : 0), jump > 2 ? 1 : 0, false, ""));
            int x = sonic.getCentreX();
            if (frame % 10 == 0 && frame < 200) way.append(" %d,%d:%x".formatted(x, sonic.getCentreY(), sonic.getGSpeed()));
            if (x > furthest) { furthest = x; stuck = 0; } else stuck++;
            over |= upsideDown(sonic);
            if (x < course.flat() && (sonic.getAir() || Math.abs(sonic.getCentreY() - start) > 4 || sonic.getGSpeed() < RUNNING))
                return "caught on the flat at " + x + "," + sonic.getCentreY() + " from " + start + ", speed " + sonic.getGSpeed();
            if (!looked && x > middle) { looked = true; look(session, course, 1); }
            if (sonic.getDead()) return "died at " + x + "," + sonic.getCentreY() + " after " + frame + " frames, by" + way;
            if (sonic.isHurt()) return "was hurt at " + x + "," + sonic.getCentreY() + " after " + frame + " frames, by" + way;
            if (x >= course.right() - 12) {
                look(session, course, 2);
                return course.loop() && !over ? "went past the loop, not around it" : "through in " + frame + " frames with " + jumps + " jumps";
            }
        }
        look(session, course, 2);
        return "stuck at " + sonic.getCentreX() + "," + sonic.getCentreY() + " of " + course.left() + ".." + course.right() + ", by" + way;
    }

    private static boolean upsideDown(AbstractPlayableSprite sonic) {
        return (sonic.getAngle() & 0xFF) > 0x60 && (sonic.getAngle() & 0xFF) < 0xA0 && !sonic.getAir();
    }

    private static void look(GameplayCaptureSession session, Course course, int number) throws Exception {
        String target = System.getProperty("openggf.survey.dir");
        if (target == null) return;
        var image = session.render();
        Path pictures = Files.createDirectories(Path.of(target, "played"));
        PngCodec.write(pictures.resolve(course.name() + "-" + number + ".png"), new PixelImage(image.width(), image.height(), image.pixels()));
    }
}
