package com.openggf.editor.project;

import com.openggf.debug.playback.Bk2FrameInput;
import com.openggf.editor.EditorStockObjectPalette;
import com.openggf.editor.sprite.SpriteStudioStarters;
import com.openggf.editor.welcome.EditorStarterTemplates;
import com.openggf.game.GameId;
import com.openggf.game.GameModule;
import com.openggf.game.GameModuleRegistry;
import com.openggf.game.GameServices;
import com.openggf.game.LevelLoadMode;
import com.openggf.game.ZoneKey;
import com.openggf.game.palette.PaletteWriteSupport;
import com.openggf.game.sonic1.constants.Sonic1ObjectIds;
import com.openggf.game.sonic2.constants.Sonic2ObjectIds;
import com.openggf.game.sonic3k.Sonic3kEditorPalettePolicy;
import com.openggf.game.sonic3k.constants.Sonic3kObjectIds;
import com.openggf.graphics.RgbaImage;
import com.openggf.level.LevelObjectArt;
import com.openggf.level.Palette;
import com.openggf.level.objects.CreationProgress;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.authored.AuthoredObjectProperties.Creation;
import com.openggf.level.objects.creation.CreationBehaviour;
import com.openggf.level.objects.creation.CreationBehaviour.*;
import com.openggf.level.objects.creation.CreationDefinition;
import com.openggf.level.objects.creation.CreationInstance;
import com.openggf.level.objects.creation.CreationPalette;
import com.openggf.level.objects.creation.LookSet;
import com.openggf.level.render.SpriteSheet;
import com.openggf.platform.image.PixelImage;
import com.openggf.platform.image.PngCodec;
import com.openggf.tests.RomTestUtils;
import com.openggf.tools.GameplayCaptureSession;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.Isolated;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static com.openggf.level.objects.creation.CreationBehaviour.Option.GATE;
import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** A new level with things of the game beside a creator's own, shared as a mod: everything has its colours and keeps out of walls. */
@Isolated
class TestFreshLevelInPlay {
    private static final GameplayCaptureSession.Settings SETTINGS = new GameplayCaptureSession.Settings(320, "sonic", "", "off", null, null, null);
    private static final Bk2FrameInput IDLE = new Bk2FrameInput(0, 0, 0, false, "");
    /** Ground level of a new flat level, and where things stand on it. The template's rings begin at 320. */
    private static final int GROUND = 512, CRATE = 84, SWITCHED = 196, START = 226, SPIKES = 262, MONITOR = 296, SPRING = 336;

    @TempDir Path directory;

    @ParameterizedTest @EnumSource(value = GameId.class, names = {"S1", "S2", "S3K"})
    void stockThingsKeepTheirColoursAndAWalkerTurnsAtBlocks(GameId game) throws Exception {
        var rom = switch (game) {
            case S1 -> RomTestUtils.ensureSonic1RomAvailable();
            case S2 -> RomTestUtils.ensureSonic2RomAvailable();
            default -> RomTestUtils.ensureSonic3kRomAvailable();
        };
        assumeTrue(rom != null, "Needs the " + game + " ROM");
        var host = GameModuleRegistry.createStockModule(game);
        EditorProjectDocument level;
        var files = List.of(directory.resolve("fresh.ogfproject"), directory.resolve("green.ogfproject"));
        try (var session = new GameplayCaptureSession(SETTINGS)) {
            session.boot(rom.toPath(), 0, 0, SETTINGS);
            session.step(IDLE);
            var manager = GameServices.level();
            level = EditorStarterTemplates.build(manager.getGameModule(), manager.getCurrentLevel(), 0, 0, "test",
                    EditorStarterTemplates.Template.FLAT_GROUND, "Fresh");
            level = level.duplicate(level.metadata().withStart(START, GROUND - 32));
            furnish(level);
            var findings = EditorLevelCheck.check(level, host).findings();
            assertTrue(findings.stream().noneMatch(f -> f.code() == EditorLevelCheck.Code.STOCK_COLORS_CHANGED), findings.toString());
            var store = new EditorProjectStore();
            store.save(files.getFirst(), level);
            var green = level.duplicate(level.metadata());
            green.setLooks(LookSet.EMPTY.with("playable:sonic", new LookSet.Look(Map.of(), green(manager.getCurrentLevel().getPalette(0)))));
            store.save(files.getLast(), green);
        }
        var shared = share(files.getFirst(), "fresh", host);
        try (var session = new GameplayCaptureSession(SETTINGS)) {
            play(session, rom.toPath(), shared, "fresh");
            hasArt(level);
            sameColours(game, level);
            walk(session, game);
            int blue = bluePixels(session.render());
            assertTrue(blue > 20, "Sonic's face shows his blue: " + blue);
        }
        shared = share(files.getLast(), "green", host);
        try (var session = new GameplayCaptureSession(SETTINGS)) {
            play(session, rom.toPath(), shared, "green");
            var image = session.render();
            assertEquals(0, bluePixels(image), "The life icon follows the look");
            picture(image, game.code() + "-look");
        }
    }

    private Path share(Path project, String name, GameModule host) throws Exception {
        var jar = directory.resolve(name + ".jar");
        new EditorCampaignExportService().export(List.of(project),
                new EditorCampaignExportService.Request(jar, name + "-test", "Fresh", "1.0.0", "Test", name), host);
        return jar;
    }

    private static void play(GameplayCaptureSession session, Path rom, Path jar, String name) throws Exception {
        session.applyMod(jar);
        session.boot(rom, 0, 0, SETTINGS);
        session.step(IDLE);
        var manager = GameServices.level();
        manager.loadZoneAndAct(manager.getGameModule().getZoneRegistry().resolveZoneKey(ZoneKey.mod(name + "-test", name)).orElseThrow(), 0, LevelLoadMode.FULL);
        for (int i = 0; i < 90; i++) session.step(IDLE);
    }

    private static void furnish(EditorProjectDocument project) {
        var library = SpriteStudioStarters.library();
        library = library.with(copy(library.find("snail"), "snail", new Enemy(Movement.WALK, 192, 200, true, 1)));
        library = library.with(copy(library.find("crate"), "gate", new Solid(false, Actions.NONE.set(GATE, 6))));
        project.setCreations(library);
        for (var thing : Map.of("crate", CRATE, "gate", SWITCHED, "snail", 140).entrySet()) {
            CreationDefinition sprite = library.find(thing.getKey());
            var box = sprite.hitbox();
            add(project, new ObjectSpawn(thing.getValue(), GROUND - (box.y() + box.height() - sprite.height() / 2), 0, 0, 0, false, 0, next(project),
                    "openggf", "openggf:creation", new Creation(sprite.width(), sprite.height(), sprite.id())));
        }
        boolean s3k = project.metadata().gameId() == GameId.S3K;
        add(project, new ObjectSpawn(SPIKES, GROUND - 16, s3k ? 0x08 : 0x36, 0, 0, false, GROUND - 16, next(project)));
        add(project, new ObjectSpawn(MONITOR, GROUND - 16, s3k ? 0x01 : 0x26, 3, 0, false, GROUND - 16, next(project)));
        add(project, new ObjectSpawn(SPRING, GROUND - 8, s3k ? 0x07 : 0x41, 0, 0, false, GROUND - 16, next(project)));
        // An enemy of one zone, too far away to join in.
        int enemy = switch (project.metadata().gameId()) { case S1 -> Sonic1ObjectIds.CRABMEAT; case S2 -> Sonic2ObjectIds.BUZZER; default -> Sonic3kObjectIds.BLOOMINATOR; };
        add(project, new ObjectSpawn(1000, GROUND - 32, enemy, 0, 0, false, GROUND - 32, next(project)));
    }

    private static CreationDefinition copy(CreationDefinition from, String id, CreationBehaviour behaviour) {
        return new CreationDefinition(id, from.name(), from.width(), from.height(), from.palette(), from.frames(), from.animations(), from.hitbox(), behaviour);
    }

    private static void add(EditorProjectDocument project, ObjectSpawn spawn) { project.level().addObjectSpawn(spawn.withPosition(spawn.x(), spawn.y())); }
    private static int next(EditorProjectDocument project) {
        return project.level().getObjects().stream().mapToInt(ObjectSpawn::layoutIndex).max().orElse(-1) + 1;
    }

    /** The game has the pictures of everything of its own that stands in the shared level. */
    private static void hasArt(EditorProjectDocument project) {
        var palette = new EditorStockObjectPalette(GameServices.level().getGameModule().createObjectRegistry());
        for (var spawn : project.level().getObjects()) for (var part : palette.preview(spawn).parts()) {
            var sheet = GameServices.level().getObjectRenderManager().getSheet(part.artKey());
            assertNotNull(sheet, part.artKey());
            assertTrue(part.frame() < sheet.getFrameCount() && !sheet.getFrame(part.frame()).pieces().isEmpty(), part.artKey());
        }
    }

    /** Every colour the monitor, the spring, the spikes, the rings and the explosions are drawn with is there in the shared level. */
    private static void sameColours(GameId game, EditorProjectDocument project) {
        var sheets = new ArrayList<SpriteSheet<?>>();
        sheets.add(project.level().getRingSpriteSheet());
        var palette = new EditorStockObjectPalette(GameModuleRegistry.createStockModule(game).createObjectRegistry());
        boolean s3k = game == GameId.S3K;
        for (var spawn : project.level().getObjects()) for (var part : palette.preview(spawn).parts())
            sheets.add(LevelObjectArt.sheets(project.level()).get(part.artKey()));
        assertTrue(sheets.size() >= 5 && !sheets.contains(null), "Rings, spikes, a monitor, a spring and an enemy have their pictures");
        var live = GameServices.level().getCurrentLevel();
        for (var sheet : sheets) for (int f = 0; f < sheet.getFrameCount(); f++) for (var piece : sheet.getFrame(f).pieces()) {
            int line = Math.max(0, sheet.getPaletteIndex()) + piece.paletteIndex() & 3;
            if (line == 0) continue;
            for (int tile = piece.tileIndex(); tile < piece.tileIndex() + piece.widthTiles() * piece.heightTiles(); tile++) {
                if (tile < 0 || tile >= sheet.getPatterns().length || sheet.getPatterns()[tile] == null) continue;
                for (int i = 0; i < 64; i++) {
                    int color = sheet.getPatterns()[tile].getPixel(i % 8, i / 8) & 15;
                    // Sonic 3's labels keep five colours for themselves, close to what every zone has there.
                    if (color == 0 || s3k && !Sonic3kEditorPalettePolicy.isEditable(line, color)) continue;
                    assertEquals(PaletteWriteSupport.segaWordFromColor(project.level().getPalette(line).getColor(color)),
                            PaletteWriteSupport.segaWordFromColor(live.getPalette(line).getColor(color)), game + " line " + line + " colour " + color);
                }
            }
        }
    }

    /** The snail goes to and fro between a crate and a block that a switch controls. */
    private static void walk(GameplayCaptureSession session, GameId game) throws Exception {
        var sprites = GameServices.level().getObjectManager().activeObjectsOfType(CreationInstance.class);
        var snail = sprites.stream().filter(s -> s.getSpawn().authoredProperties() instanceof Creation c && c.creationId().equals("snail")).findFirst().orElseThrow();
        int least = snail.getX(), most = least, height = snail.getY(), turns = 0, way = 0;
        boolean seen = false;
        for (int i = 0; i < 360; i++) {
            int before = snail.getX();
            session.step(IDLE);
            assertEquals(height, snail.getY(), 1);
            least = Math.min(least, snail.getX());
            most = Math.max(most, snail.getX());
            int step = Integer.signum(snail.getX() - before);
            if (step == 0 || step == way) continue;
            if (way != 0) turns++;
            if (way > 0 && !seen) {
                seen = true;
                for (int n = 0; n < 6; n++) session.step(IDLE);
                picture(session.render(), game.code() + "-fresh");
            }
            way = step;
        }
        assertTrue(turns >= 3, "turned " + turns + " times");
        // The mark of the second switch has a colour of its own in every level, and goes with the block.
        assertTrue(markPixels(session) > 12, "the switch mark is drawn in its own blue");
        var objects = GameServices.level().getObjectManager();
        CreationProgress.get(objects).activate(1, objects.getFrameCounter(), 0, 0).install(objects);
        for (int i = 0; i < 3; i++) session.step(IDLE);
        assertEquals(0, markPixels(session));
        assertTrue(least - CRATE >= 24 && SWITCHED - most >= 24 && most - least > 20, least + " to " + most + " between the blocks");
    }

    private static int markPixels(GameplayCaptureSession session) {
        var image = session.render();
        var own = new Palette.Color();
        own.fromSegaFormat(0xea4);
        int x = SWITCHED - (GameServices.camera().getX() & 0xFFFF), y = GROUND - 32 - 7 - (GameServices.camera().getY() & 0xFFFF), found = 0;
        for (int dy = -5; dy <= 5; dy++) for (int dx = -5; dx <= 5; dx++)
            if ((image.pixels()[(y + dy) * image.width() + x + dx] & 0xFFFFFF) == ((own.r & 255) << 16 | (own.g & 255) << 8 | own.b & 255)) found++;
        return found;
    }

    /** Where the game shows Sonic's face: the small icon at the bottom left. */
    private static int bluePixels(RgbaImage image) {
        int blue = 0;
        for (int y = 200; y < 216; y++) for (int x = 16; x < 32; x++) {
            int color = image.pixels()[y * image.width() + x], r = color >> 16 & 255, g = color >> 8 & 255, b = color & 255;
            if (b > r + 60 && b > g + 60) blue++;
        }
        return blue;
    }

    private static CreationPalette green(Palette sonic) {
        int[] words = new int[16];
        for (int i = 1; i < 16; i++) {
            int word = PaletteWriteSupport.segaWordFromColor(sonic.getColor(i)), blue = word >> 9 & 7, red = word >> 1 & 7;
            words[i] = blue > red + 1 ? blue << 5 | red << 1 : word & CreationPalette.COLOR_MASK;
        }
        return new CreationPalette("Green", words);
    }

    private static void picture(RgbaImage image, String name) throws Exception {
        String target = System.getProperty("openggf.survey.dir");
        if (target == null) return;
        Files.createDirectories(Path.of(target));
        PngCodec.write(Path.of(target, name + ".png"), new PixelImage(image.width(), image.height(), image.pixels()));
    }
}
