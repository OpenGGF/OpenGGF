package com.openggf.editor.project;

import com.openggf.debug.playback.Bk2FrameInput;
import com.openggf.editor.LevelEditorController;
import com.openggf.game.*;
import com.openggf.game.session.EditorCursorState;
import com.openggf.level.AbstractLevel;
import com.openggf.level.LevelCreations;
import com.openggf.level.objects.RewindRecreateContext;
import com.openggf.level.objects.creation.*;
import com.openggf.level.objects.creation.CreationBehaviour.*;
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

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

@Isolated
class TestCreationRuntime {
    @TempDir Path directory;
    private static final Bk2FrameInput IDLE = new Bk2FrameInput(0, 0, 0, false, "");
    private static final GameplayCaptureSession.Settings SETTINGS =
            new GameplayCaptureSession.Settings(320, "sonic", "none", "off", null, null, null);

    @ParameterizedTest @EnumSource(value = GameId.class, names = {"S1", "S2", "S3K"})
    void projectToPlayableCampaign(GameId game) throws Exception {
        var rom = switch (game) {
            case S1 -> RomTestUtils.ensureSonic1RomAvailable();
            case S2 -> RomTestUtils.ensureSonic2RomAvailable();
            case S3K -> RomTestUtils.ensureSonic3kRomAvailable();
            default -> throw new AssertionError();
        };
        assumeTrue(rom != null, "Configured host ROM required");
        var host = GameModuleRegistry.createStockModule(game);
        var source = new TestEditorProjects.Fixture(game);
        source.getChunk(1).setSolidTileAltIndex(source.getChunk(1).getSolidTileIndex());
        source.getPalette(1).getColor(8).fromSegaFormat(0xc00);
        var project = EditorProjectDocument.blank(TestEditorProjects.metadata(game, source), source, 6, 4);
        var library = library();
        project.setCreations(library);
        var controller = new LevelEditorController();
        controller.attachLevel(project.level());
        controller.configureSpawnEditing(host.createObjectRegistry(), host.getObjectPlacementEncoding());
        int n = 0;
        for (var sprite : library.creations()) {
            controller.selectCreationBrush(sprite.id());
            controller.setWorldCursor(new EditorCursorState(32 + 36*n++, 136));
            controller.placeObjectSpawnAtCursor();
        }
        controller.eyedropSpawnAtCursor();
        assertNotNull(controller.selectedObjectSpawn());
        controller.moveSelectedSpawn(304, 136);
        controller.undo();
        controller.deleteSpawnAtCursor();
        controller.undo();
        var store = new EditorProjectStore();
        var file = directory.resolve("sprites.ogfproject");
        store.save(file, project);
        var reopened = store.open(file);
        assertEquals(library, reopened.creations());
        assertEquals(project.level().getObjects(), reopened.level().getObjects());
        assertEquals(8, reopened.level().getObjects().size());
        var second = reopened.duplicate(reopened.metadata());
        var alternate = library.withPalettes(List.of(library.palettes().getFirst().with(3, 0xe00)));
        second.setCreations(alternate);
        var other = directory.resolve("second.ogfproject");
        store.save(other, second);
        var jar = directory.resolve("sprites.jar");
        new EditorCampaignExportService().export(List.of(file, other),
                new EditorCampaignExportService.Request(jar, "sprite-test", "Sprites", "1.0.0", "Test", "sprites"), host);
        try (var session = new GameplayCaptureSession(SETTINGS)) {
            session.applyMod(jar);
            session.boot(rom.toPath(), game == GameId.S3K ? 2 : 0, 0, SETTINGS);
            for (int i=0; i<96; i++) session.step(IDLE);
            assertTrue(session.usesNullAudioBackend());
            var baseline = session.render();
            String output = System.getProperty("creation.pictures");
            var manager = GameServices.level();
            var module = manager.getGameModule();
            var zones = module.getZoneRegistry();
            int zone = zones.resolveZoneKey(ZoneKey.mod("sprite-test", "sprites")).orElseThrow();
            var data = zones.modZoneRuntimeContribution(zones.getLevelDataForZone(zone).getFirst().levelIndex()).levelData();
            var secondAct = zones.modZoneRuntimeContribution(zones.getLevelDataForZone(zone).getLast().levelIndex());
            assertEquals(alternate, com.openggf.game.modzone.ModZoneCreations.library(secondAct.levelData()));
            var live = assertInstanceOf(AbstractLevel.class, manager.getCurrentLevel());
            LevelCreations.install(live, com.openggf.game.modzone.ModZoneCreations.library(data));
            assertArrayEquals(baseline.pixels(), session.render().pixels(), "Private banks must preserve the entire scene");
            var managerObjects = manager.getObjectManager();
            var registry = module.createObjectRegistry();
            var actors = new ArrayList<CreationInstance>();
            int left = GameServices.camera().getX() & 0xffff, top = GameServices.camera().getY() & 0xffff;
            for (var placement : data.objects()) {
                if (!"openggf:creation".equals(placement.objectKey())) continue;
                var actor = assertInstanceOf(CreationInstance.class, registry.create(
                        placement.withPosition(left + placement.x(), top + 80)));
                managerObjects.addDynamicObject(actor);
                actors.add(actor);
            }
            assertEquals(8, actors.size());
            try (var previews = new com.openggf.editor.render.EditorObjectPreviewCache()) {
                var placed = project.level().getObjects().getFirst();
                previews.refresh(project.level(), controller.objectPalette());
                assertNotNull(previews.sprite(placed));
                project.setCreations(library.without("light-0"));
                previews.refresh(project.level(), controller.objectPalette());
                assertNull(previews.sprite(placed));
                assertThrows(IllegalArgumentException.class, () -> EditorProjectSpawnValidator.validate(project.level(), 64, 64));
                project.setCreations(library);
            }
            var player = session.player();
            place(player, actors.get(7), 0);
            actors.get(7).update(0, player);
            assertNotNull(actors.get(7).message());
            for (int frame = 0; frame < 4; frame++) {
                session.step(IDLE);
                session.renderFrame();
            }
            var picture = session.render();
            if (output != null) PngCodec.write(Path.of(output, game.code()+".png"),
                    new PixelImage(picture.width(), picture.height(), picture.pixels()));
            var preview = EditorProjectRuntimeModule.prepare(module, reopened, 64, 64);
            assertEquals(library, LevelCreations.library(preview.loadLevelOverride(EditorProjectRuntimeModule.LEVEL_INDEX)));
            manager.loadZoneAndAct(zone, 0, LevelLoadMode.PREVIEW_CAPTURE);
            assertEquals(library, LevelCreations.library(manager.getCurrentLevel()));
            assertFalse(manager.getObjectManager().activeObjectsOfType(CreationInstance.class).isEmpty());
            managerObjects = manager.getObjectManager();
            actors.clear();
            actors.addAll(managerObjects.activeObjectsOfType(CreationInstance.class));
            actors.sort(java.util.Comparator.comparingInt(a -> a.getSpawn().x()));
            assertEquals(8, actors.size());
            player = session.player();
            var platform = actors.get(2);
            var before = platform.captureRewindState();
            for (int i=0; i<16; i++) platform.update(i, player);
            assertNotEquals(platform.getSpawn().x(), platform.getX());
            var restored = platform.recreateForRewind(new RewindRecreateContext(platform.getSpawn(), before,
                    managerObjects.getObjectServices()));
            restored.setServices(managerObjects.getObjectServices());
            restored.restoreRewindState(before);
            assertEquals(platform.getSpawn().x(), restored.getX());
            assertTrue(actors.get(0).isHighPriority());
            for (int i : new int[]{1,2}) {
                var floor = actors.get(i);
                place(player, floor, -26);
                for (int frame=0; frame<4 && !player.isOnObject(); frame++) session.step(IDLE);
                assertTrue(player.isOnObject(), "Landing on " + i);
                managerObjects.clearRidingObject(player);
            }
            place(player, actors.get(6), 0);
            int rings = player.getRingCount();
            session.step(IDLE);
            assertEquals(rings + 7, player.getRingCount());
            place(player, actors.get(5), 0);
            session.step(IDLE);
            assertTrue(player.getYSpeed() < -0x700);
            place(player, actors.get(4), 0);
            player.setRolling(true);
            session.step(IDLE);
            assertTrue(actors.get(4).isDestroyed());
            player.setRolling(false);
            place(player, actors.get(3), 0);
            session.step(IDLE);
            assertTrue(player.isHurt());
        }
    }

    private static void place(AbstractPlayableSprite player, CreationInstance actor, int offset) {
        NativePositionOps.writeXPosResetSubpixel(player, actor.getX());
        NativePositionOps.writeYPosResetSubpixel(player, actor.getY()+offset);
        player.setAir(true);
        player.setOnObject(false);
        player.setXSpeed((short)0);
        player.setYSpeed((short)0x100);
    }

    private static CreationLibrary library() {
        int[] colors = {0, 0x224, 0xeee, 0x0ce, 0xea0, 0x46e, 0x84e, 0x6e6, 0xee4, 0x88e, 0xe8a, 0, 0, 0, 0, 0};
        var library = new CreationLibrary(List.of(new CreationPalette("Glow", colors)), List.of());
        int i = 0;
        for (var behaviour : List.<CreationBehaviour>of(new Scenery(true), new Solid(false),
                new Platform(12, 0, 64, true, false), new Hazard(), new Enemy(Movement.STILL, 0, 0, false, 1),
                new Spring(Direction.UP, 0x900), new Pickup(Reward.RINGS, 7),
                new Talker("Hello! Follow the glowing lights across the valley to find the hidden garden.", false))) {
            byte[] pixels = new byte[256];
            for (int y=1; y<15; y++) for (int x=1; x<15; x++) {
                int d = Math.abs(2*x-15) + Math.abs(2*y-15);
                if (d > 20) continue;
                pixels[y*16+x] = (byte)(d >= 18 || x==1 || y==1 || x==14 || y==14 ? 1
                        : y<5 && x<8 ? 2 : (x==6 || x==10) && y>=6 && y<=9 ? 1 : 3+i);
            }
            var s = CreationDefinition.blank("light-"+i, "Light "+i, 16, 16, 4, behaviour);
            library = library.with(new CreationDefinition(s.id(), s.name(), 16, 16, 4,
                    List.of(new CreationDefinition.Frame(pixels)), s.animations(), s.hitbox(), behaviour));
            i++;
        }
        return library;
    }
}
