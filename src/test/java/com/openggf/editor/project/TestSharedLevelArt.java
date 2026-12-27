package com.openggf.editor.project;

import com.openggf.debug.playback.Bk2FrameInput;
import com.openggf.editor.EditorStockObjectPalette;
import com.openggf.editor.render.EditorObjectPreviewCache;
import com.openggf.editor.welcome.EditorStarterTemplates;
import com.openggf.editor.welcome.EditorStarterTemplates.Template;
import com.openggf.game.GameId;
import com.openggf.game.GameModule;
import com.openggf.game.GameModuleRegistry;
import com.openggf.game.GameServices;
import com.openggf.game.LevelLoadMode;
import com.openggf.game.ZoneKey;
import com.openggf.game.sonic1.constants.Sonic1ObjectIds;
import com.openggf.game.sonic2.constants.Sonic2ObjectIds;
import com.openggf.game.sonic3k.constants.S3kZoneSet;
import com.openggf.game.sonic3k.constants.Sonic3kObjectIds;
import com.openggf.game.sonic3k.constants.Sonic3kZoneIds;
import com.openggf.graphics.RgbaImage;
import com.openggf.level.Level;
import com.openggf.level.RecordedArt;
import com.openggf.level.metadata.ObjectPreview;
import com.openggf.level.metadata.ObjectPreviewProvider;
import com.openggf.level.objects.ObjectInstance;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.PlaceholderObjectInstance;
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
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** Everything the editor's library offers in a level made from a stage of the game shows itself once that level is shared. */
@Isolated
class TestSharedLevelArt {
    private static final GameplayCaptureSession.Settings SETTINGS = new GameplayCaptureSession.Settings(320, "sonic", "", "off", null, null, null);
    private static final Bk2FrameInput IDLE = new Bk2FrameInput(0, 0, 0, false, "");
    private static final int GROUND = 512, FIRST = 768, APART = 1024, IN_ONE_LEVEL = 28;
    /** A thing gets this long, half of it with the player beside it and half with the player well past it. */
    private static final int PATIENCE = 240;

    @TempDir Path directory;

    /** {@code pictured} things are in the plain list; the others only in the list of everything. */
    private record Thing(int id, int subtype, String name, boolean pictured) { }
    private record Shared(String stage, List<Thing> things, Path jar) { }

    /** Sonic 3 & Knuckles gives the same numbers to other things in the stages of its second half. */
    private enum Library {
        /** Sounds, tags in lava, belts, walls, points at the goal; bubbles only rise under water. */
        SONIC_1(GameId.S1, 0x49, 0x54, 0x64, 0x68, 0x71, 0x7D),
        /** Layers, spirals, lava, walls, spins, colours, grabs; leaves come when the player runs by, and the pylon goes by the camera. */
        SONIC_2(GameId.S2, 0x03, 0x06, 0x2C, 0x31, 0x66, 0x72, 0x74, 0x7C, 0x84, 0x8B, 0xD9),
        /**
         * Layers, ramps, alarms, spins, walls, and what works a drum, wheel, tube, pole, cage, mud or loop that the ground shows;
         * the large fan and the water wall come when the player gets there, bubbles rise under water, and points hide at the goal.
         * The lift of Flying Battery goes nowhere until its number says how far.
         */
        SONIC_3(GameId.S3K, 0x02, 0x0E, 0x22, 0x26, 0x28, 0x31, 0x39, 0x3B, 0x48, 0x49, 0x4D, 0x4E, 0x4F, 0x50, 0x54, 0x6A, 0x6B, 0x6F, 0x70, 0x7B, 0x80, 0xE2),
        /** As before; and what works the quicksand, sand loops, teleporters and gravity tubes, lightning and lava, which the ground shows. */
        SONIC_AND_KNUCKLES(GameId.S3K, 0x02, 0x0E, 0x26, 0x28, 0x38, 0x3A, 0x3B, 0x50, 0x59, 0x5A, 0x5B, 0x5C, 0x5F, 0x6A, 0x6B, 0x6D, 0x6E, 0x80);
        private final GameId game;
        /** Things that show nothing by nature, such as invisible walls and what sends the player to another layer. */
        private final Set<Integer> unseen;
        Library(GameId game, Integer... unseen) { this.game = game; this.unseen = Set.of(unseen); }
        /** The colours of the Glowing Spheres bonus stage are in the way of the counters, so no level made from it can be shared. */
        private boolean has(int zone) {
            return game != GameId.S3K || zone != Sonic3kZoneIds.ZONE_GLOWING_SPHERE && (S3kZoneSet.forZone(zone) == S3kZoneSet.SKL) == (this == SONIC_AND_KNUCKLES);
        }
    }

    @ParameterizedTest @EnumSource
    void everythingTheLibraryOffersIsDrawnInASharedLevel(Library library) throws Exception {
        var game = library.game;
        var rom = switch (game) {
            case S1 -> RomTestUtils.ensureSonic1RomAvailable();
            case S2 -> RomTestUtils.ensureSonic2RomAvailable();
            default -> RomTestUtils.ensureSonic3kRomAvailable();
        };
        assumeTrue(rom != null, "Needs the " + game + " ROM");
        var levels = share(library, rom.toPath());
        var problems = new ArrayList<String>();
        // Some things show nothing by nature; one that shows itself in a level of another stage does not.
        var seen = new HashMap<String, String>();
        var unseen = new HashMap<String, List<String>>();
        for (var level : levels) {
            // A thing that throws leaves a session that cannot go on: the next one is looked at in a new one.
            for (int next = 0; next < level.things().size(); ) try (var session = new GameplayCaptureSession(SETTINGS)) {
                session.applyMod(level.jar());
                session.boot(rom.toPath(), 0, 0, SETTINGS);
                session.step(IDLE);
                var art = play(session, level);
                var previews = (ObjectPreviewProvider) GameServices.module().createObjectRegistry();
                while (next < level.things().size()) {
                    int n = next++;
                    var thing = level.things().get(n);
                    String kind = "%02X %s %02X".formatted(thing.id(), thing.name(), thing.subtype()), what = game + " " + level.stage() + " " + kind + ": ";
                    var played = GameServices.level().getCurrentLevel();
                    try {
                        // The things before this one leave with the picture they are in.
                        for (int i = 0; i < 4; i++) { hold(session, FIRST + APART * n, FIRST + APART * n + 24); session.step(IDLE); }
                        art.take(Set.of());
                        boolean shown = shows(session, FIRST + APART * n, game, level.stage(), thing);
                        if (shown) seen.putIfAbsent(kind, level.stage());
                        else if (thing.pictured()) problems.add(what + "draws nothing");
                        else unseen.computeIfAbsent(kind, key -> new ArrayList<>()).add(what);
                        if (GameServices.level().getObjectManager().getActiveObjects().stream().anyMatch(object ->
                                object instanceof PlaceholderObjectInstance && object.getSpawn().objectId() == thing.id())) problems.add(what + "is only a marker");
                        // Some things never leave, so what they need counts as well.
                        var own = GameServices.level().getObjectManager().getActiveObjects().stream().map(ObjectInstance::getSpawn).filter(Objects::nonNull)
                                .flatMap(spawn -> previews.objectPreview(spawn).parts().stream()).map(ObjectPreview.Part::artKey).collect(Collectors.toSet());
                        var missing = art.take(own);
                        if (!missing.isEmpty()) problems.add(what + "asks for " + missing);
                    } catch (RuntimeException thrown) {
                        problems.add(what + thrown);
                        break;
                    }
                    if (GameServices.level().getCurrentLevel() == played) continue;
                    problems.add(what + "leaves the level");
                    art = play(session, level);
                }
            }
        }
        unseen.forEach((kind, places) -> { if (seen.containsKey(kind)) places.forEach(what -> problems.add(what + "draws nothing, but does in " + seen.get(kind))); });
        var shown = seen.keySet().stream().map(kind -> kind.substring(0, 2)).collect(Collectors.toSet());
        // As the library places it, or in any other kind.
        unseen.keySet().stream().filter(kind -> (kind.endsWith(" 00") || !shown.contains(kind.substring(0, 2))) && !seen.containsKey(kind)
                        && !library.unseen.contains(Integer.parseInt(kind.substring(0, 2), 16)))
                .forEach(kind -> problems.add(kind + ": draws nothing anywhere"));
        assertEquals(List.of(), problems);
        assertTrue(seen.size() > 100, "only " + seen.size() + " things showed themselves");
    }

    /** One level for each act of the game, with everything its library offers in a row, exported as a creator's levels are. */
    private List<Shared> share(Library library, Path rom) throws Exception {
        var game = library.game;
        var levels = new ArrayList<Shared>();
        try (var session = new GameplayCaptureSession(SETTINGS)) {
            session.boot(rom, 0, 0, SETTINGS);
            session.step(IDLE);
            var manager = GameServices.level();
            var module = manager.getGameModule();
            var encoding = module.getObjectPlacementEncoding();
            for (int zone = 0; zone < module.getZoneRegistry().getZoneCount(); zone++)
                for (int act = 0; act < module.getZoneRegistry().getActCount(zone); act++) {
                    if (!library.has(zone)) continue;
                    manager.loadZoneAndAct(zone, act, LevelLoadMode.FULL);
                    var source = manager.getCurrentLevel();
                    String stage = "zone " + zone + " act " + act;
                    var things = things(game, zone, act);
                    assertEquals(List.of(), boundButMoved(module, source, zone, act), stage);
                    for (var some : rows(game, things)) {
                        var project = EditorStarterTemplates.build(module, source, zone, act, "test", Template.FLAT_GROUND, stage);
                        project.leaveOut(spawn -> true);
                        project.level().replaceRingSpawnsPersisted(List.of());
                        var map = project.level().getMap();
                        int width = map.getWidth();
                        project.resize((FIRST + APART * some.size() + 640) / project.level().getBlockPixelSize() + 1, map.getHeight(), true);
                        map = project.level().getMap();
                        for (int x = width; x < map.getWidth(); x++) for (int y = 0; y < map.getHeight(); y++)
                            project.level().setBlockInMap(0, x, y, map.getValue(0, width - 1, y) & 0xFF);
                        // Whatever is seen over the ground has to be the thing itself.
                        for (int x = 0; x < map.getWidth(); x++) for (int y = 0; y < map.getHeight(); y++) project.level().setBlockInMap(1, x, y, map.getValue(0, 0, 0) & 0xFF);
                        project.setMetadata(project.metadata().withSettings(project.metadata().settings().withBackground(null)));
                        for (int n = 0; n < some.size(); n++)
                            project.level().addObjectSpawn(encoding.create(FIRST + APART * n, GROUND - height(game, some.get(n).id()), some.get(n).id(), some.get(n).subtype(), 0, false, 1000 + n));
                        String name = "level" + levels.size();
                        var file = directory.resolve(name + ".ogfproject");
                        new EditorProjectStore().save(file, project);
                        var jar = directory.resolve(name + ".jar");
                        new EditorCampaignExportService().export(List.of(file),
                                new EditorCampaignExportService.Request(jar, "shared", "Shared", "1.0.0", "Test", "shared"), GameModuleRegistry.createStockModule(game));
                        levels.add(new Shared(stage, some, jar));
                    }
                }
        }
        return levels;
    }

    /** What stands in one level together. The pylon follows the camera, so it would be in the picture of everything else. */
    private static List<List<Thing>> rows(GameId game, List<Thing> things) {
        var apart = things.stream().collect(Collectors.partitioningBy(thing -> game == GameId.S1 && thing.id() == Sonic1ObjectIds.PYLON));
        var rows = new ArrayList<List<Thing>>();
        for (var kind : apart.values()) for (int from = 0; from < kind.size(); from += IN_ONE_LEVEL)
            rows.add(kind.subList(from, Math.min(kind.size(), from + IN_ONE_LEVEL)));
        return rows;
    }

    /** How far over the ground a thing is placed: some hang far below their place, some stand far above it, some move away from it. */
    private static int height(GameId game, int id) {
        return switch (game) {
            case S1 -> id == Sonic1ObjectIds.MZ_GLASS_BLOCK ? 64 - 0x90 : 64;
            case S2 -> id == Sonic2ObjectIds.MOVING_VINE ? 160 : 64;
            default -> id == Sonic3kObjectIds.FBZ_CHAIN_LINK ? 160 : id == Sonic3kObjectIds.HCZ_SNAKE_BLOCKS ? 0 : 64;
        };
    }

    /** What the library lists for the loaded stage, each as it is first placed and in some of the kinds the stage itself has. */
    private static List<Thing> things(GameId game, int zone, int act) throws Exception {
        var manager = GameServices.level();
        var module = manager.getGameModule();
        var source = manager.getCurrentLevel();
        var project = EditorStarterTemplates.build(module, source, zone, act, "test", Template.FLAT_GROUND, "Library");
        var palette = new EditorStockObjectPalette(module.createObjectRegistry());
        var encoding = module.getObjectPlacementEncoding();
        var things = new LinkedHashSet<Thing>();
        try (var pictures = new EditorObjectPreviewCache()) {
            pictures.refresh(project.level(), palette);
            for (var entry : palette.entries()) {
                if (entry.stockObjectId() == null) continue;
                int id = entry.stockObjectId();
                if (!encoding.supportsEditorObjectId(id) || encoding.isReservedForRingEditing(id)
                        || !SourceStages.worksAnywhere(module, project.metadata().objectZoneSet(), SourceStages.of(project), id)) continue;
                boolean pictured = pictures.available(entry);
                things.add(new Thing(id, 0, entry.label(), pictured));
                source.getObjects().stream().filter(spawn -> spawn.objectId() == id).map(ObjectSpawn::subtype).distinct().limit(6)
                        .forEach(subtype -> things.add(new Thing(id, subtype, entry.label(), pictured)));
            }
        }
        return List.copyOf(things);
    }

    /** The things of the stage that only work where the game has put them, but are not found there. */
    private static List<ObjectSpawn> boundButMoved(GameModule module, Level source, int zone, int act) throws Exception {
        var project = EditorStarterTemplates.build(module, source, zone, act, "test", Template.FLAT_GROUND, "Places");
        var family = project.metadata().objectZoneSet();
        var stage = SourceStages.of(project);
        return source.getObjects().stream().filter(spawn -> spawn.objectKey() == null && SourceStages.works(module, family, stage, spawn.objectId())
                && !SourceStages.worksAnywhere(module, family, stage, spawn.objectId()) && !SourceStages.atItsPlace(module, stage, spawn)).toList();
    }

    private static RecordedArt play(GameplayCaptureSession session, Shared level) throws Exception {
        var manager = GameServices.level();
        manager.loadZoneAndAct(manager.getGameModule().getZoneRegistry().resolveZoneKey(ZoneKey.mod("shared", "shared")).orElseThrow(), 0, LevelLoadMode.FULL);
        var art = RecordedArt.install();
        for (int i = 0; i < 60; i++) session.step(IDLE);
        // The title card leaves, and then nothing is left to see at a place where nothing is.
        int left = -1;
        for (int i = 0; i < 300 && left != 0; i++) {
            hold(session, 160, 160);
            session.step(IDLE);
            hold(session, 160, 160);
            if (i % 6 == 0) left = drawn(session.render());
        }
        assertEquals(0, left, level.stage() + " shows something where nothing is placed");
        // Sonic 1's giant ring only shows itself to a player with 50 rings.
        session.player().addRings(50);
        return art;
    }

    private static boolean shows(GameplayCaptureSession session, int x, GameId game, String stage, Thing thing) throws Exception {
        for (int frame = 0; frame < PATIENCE; frame++) {
            int player = frame < PATIENCE / 2 ? x + 24 : x + 280;
            hold(session, x, player);
            session.step(IDLE);
            hold(session, x, player);
            if (frame < 3 || frame % 6 != 0) continue;
            var image = session.render();
            if (drawn(image) == 0) continue;
            var pictures = System.getProperty("openggf.survey.dir");
            if (pictures != null) {
                var file = Path.of(pictures, "%s-%s-%02X-%02X.png".formatted(game.code(), stage.replace(' ', '-'), thing.id(), thing.subtype()));
                Files.createDirectories(file.getParent());
                PngCodec.write(file, new PixelImage(image.width(), image.height(), image.pixels()));
            }
            return true;
        }
        return false;
    }

    private static void hold(GameplayCaptureSession session, int x, int playerX) {
        var player = session.player();
        player.setDebugMode(true);
        player.setHidden(true);
        player.setCentreX((short) playerX);
        player.setCentreY((short) (GROUND - 100));
        GameServices.camera().setX((short) (x - 160));
        GameServices.camera().setY((short) (GROUND - 160));
    }

    /** Pixels in the middle of the picture, over the ground with its tufts and clear of the counters, that are not the sky. */
    private static int drawn(RgbaImage image) {
        var colors = new HashMap<Integer, Integer>();
        for (int y = 60; y < 150; y++) for (int x = 60; x < 260; x++) colors.merge(image.pixels()[y * image.width() + x], 1, Integer::sum);
        return 90 * 200 - java.util.Collections.max(colors.values());
    }
}
