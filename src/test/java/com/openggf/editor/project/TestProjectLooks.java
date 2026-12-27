package com.openggf.editor.project;

import com.openggf.debug.playback.Bk2FrameInput;
import com.openggf.editor.EditorStockObjectPalette;
import com.openggf.editor.sprite.EditorLooks;
import com.openggf.game.*;
import com.openggf.level.AbstractLevel;
import com.openggf.level.LevelCreations;
import com.openggf.level.LevelObjectArt;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.creation.*;
import com.openggf.platform.image.PixelImage;
import com.openggf.platform.image.PngCodec;
import com.openggf.tests.RomTestUtils;
import com.openggf.tools.GameplayCaptureSession;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.Isolated;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.nio.file.*;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

@Isolated
class TestProjectLooks {
    private static final GameplayCaptureSession.Settings SETTINGS =
            new GameplayCaptureSession.Settings(320, "sonic", "none", "off", null, null, null);
    private static final Bk2FrameInput IDLE = new Bk2FrameInput(0, 0, 0, false, "");
    @TempDir Path directory;

    @ParameterizedTest @EnumSource(value = GameId.class, names = {"S1", "S2", "S3K"})
    void changesTravelWithTheLevel(GameId game) throws Exception {
        var rom = switch (game) {
            case S1 -> RomTestUtils.ensureSonic1RomAvailable();
            case S2 -> RomTestUtils.ensureSonic2RomAvailable();
            case S3K -> RomTestUtils.ensureSonic3kRomAvailable();
            default -> throw new AssertionError();
        };
        assumeTrue(rom != null);
        var badnik = switch (game) { case S1 -> "motobug"; case S2 -> "buzzer"; default -> "hcz_blastoid"; };
        int enemy = switch (game) { case S1 -> 0x40; case S2 -> 0x4b; default -> 0x94; };
        int zone = game == GameId.S3K ? 1 : 0;
        var host = GameModuleRegistry.createStockModule(game);
        var file = directory.resolve("look.ogfproject");
        var jar = directory.resolve("looks.jar");
        var store = new EditorProjectStore();
        var source = new TestEditorProjects.Fixture(game);
        source.getChunk(1).setSolidTileAltIndex(1);
        source.getPalette(1).getColor(8).fromSegaFormat(0xc00);
        var doc = EditorProjectDocument.blank(TestEditorProjects.metadata(game, source), source, 6, 4);
        try (var session = new GameplayCaptureSession(SETTINGS)) {
            session.enableLiveRewind();
            session.boot(rom.toPath(), zone, 0, SETTINGS);
            for (int n = 0; n < 96; n++) session.step(IDLE);
            session.renderFrame();
            var manager = GameServices.level();
            var level = (AbstractLevel) manager.getCurrentLevel();
            LevelObjectArt.inherit(doc.level(), level);
            var registry = manager.getGameModule().createObjectRegistry();
            var palette = new EditorStockObjectPalette(registry);
            var subjects = EditorLooks.subjects(doc, palette);
            for (var character : host.getStockRunCharacters())
                assertTrue(subjects.stream().anyMatch(s -> s.key().equals("playable:" + character)));
            for (var key : List.of("playable:sonic", "monitor", badnik)) {
                var subject = subjects.stream().filter(s -> s.key().equals(key)).findFirst().orElseThrow(() -> new AssertionError(key));
                var chapter = EditorLooks.open(doc, subject);
                var original = chapter.original();
                var edited = paint(original, subject.character(), false);
                chapter.publish(edited);
                if (key.equals("playable:sonic")) verifySparseShare(doc, host);
                var look = doc.looks().find(key);
                assertEquals(3, look.poses().values().stream().mapToInt(p -> p.changes().size()).sum());
                assertEquals(edited.creations().getFirst().frames(), chapter.library().creations().getFirst().frames());
                chapter.publish(chapter.restore(edited, null, 0));
                assertNull(doc.looks().find(key));
                chapter.publish(edited);
                assertEquals(look, doc.looks().find(key));
                chapter.publish(original);
                assertNull(doc.looks().find(key));
                chapter.publish(paint(original, subject.character(), true));
                if (subject.character()) {
                    var playerArt = ((com.openggf.sprites.art.PlayerSpriteArtProvider) manager.getGame()).loadPlayerSpriteArt("sonic");
                    assertSame(playerArt, LookArt.overlay("sonic", playerArt, null).apply("sonic", playerArt));
                    var project = LookArt.overlay("sonic", playerArt, doc.looks().find(key));
                    var later = LookArt.overlay("sonic", playerArt, look);
                    var stacked = LookArt.stack(project, later);
                    int index = look.poses().keySet().iterator().next();
                    assertSame(later.overridesFor("sonic").get(index), stacked.overridesFor("sonic").get(index));
                    assertTrue(stacked.overridesFor("sonic").size() > 1);
                    assertNotNull(EditorLooks.preview(doc, key));
                } else {
                    var provider = manager.getGameModule().getObjectArtProvider();
                    var sheet = provider.getSheet(key);
                    assertSame(sheet, LookArt.sheet(sheet, null, 0));
                    var mod = new ObjectArtOverlayProvider(provider, Map.of(key, LookArt.sheet(sheet, look, 0)));
                    assertTrue(ObjectArtOverlayProvider.overrides(mod, key));
                }
            }
            store.saveSnapshot(file, EditorProjectStore.captureSnapshot(doc));
            var reopened = store.open(file);
            assertEquals(doc.looks(), reopened.looks());
            var preview = EditorProjectRuntimeModule.prepare(manager.getGameModule(), reopened, 64, 64);
            assertEquals(doc.looks(), LevelCreations.looks(preview.loadLevelOverride(EditorProjectRuntimeModule.LEVEL_INDEX)));
            LevelCreations.installLooks(level, reopened.looks());
            manager.initArt();
            manager.reloadLevelPalettes();
            var objects = manager.getObjectManager();
            int x = GameServices.camera().getX(), y = GameServices.camera().getY();
            objects.addDynamicObject(registry.create(new ObjectSpawn(x+144, y+100, game == GameId.S3K ? 1 : 0x26, 4, 0, false, y+100, -1)));
            objects.addDynamicObject(registry.create(new ObjectSpawn(x+212, y+96, enemy, 0, 0, false, y+96, -1)));
            for (int n = 0; n < 4; n++) session.step(IDLE);
            assertNotNull(session.player().getSpriteRenderer().getRenderContext());
            assertTrue(doc.looks().find("playable:sonic").poses().containsKey(session.player().getMappingFrame()));
            var picture = session.render();
            try (var previews = new com.openggf.editor.render.EditorObjectPreviewCache()) {
                var spawn = new ObjectSpawn(64, 64, game == GameId.S3K ? 1 : 0x26, 4, 0, false, 64, 0);
                previews.refresh(doc.level(), palette);
                var changed = previews.sprite(spawn);
                assertNotNull(changed);
                doc.setLooks(LookSet.EMPTY);
                previews.refresh(doc.level(), palette);
                assertNotSame(changed, previews.sprite(spawn));
                doc.setLooks(reopened.looks());
            }
            var output = System.getProperty("look.pictures");
            if (output != null) PngCodec.write(Files.createDirectories(Path.of(output)).resolve(game.code()+".png"),
                    new PixelImage(picture.width(), picture.height(), picture.pixels()));
            LevelCreations.installLooks(level, LookSet.EMPTY);
            manager.initArt();
            manager.reloadLevelPalettes();
            assertNull(session.player().getSpriteRenderer().getRenderContext());
            assertSame(manager.getGameModule().getObjectArtProvider().getSheet("monitor"),
                    manager.getObjectRenderManager().getMonitorSheet());
        }
        var second = directory.resolve("second.ogfproject");
        var plain = store.open(file);
        plain.setLooks(LookSet.EMPTY);
        store.saveSnapshot(second, EditorProjectStore.captureSnapshot(plain));
        new EditorCampaignExportService().export(List.of(file, second),
                new EditorCampaignExportService.Request(jar, "look-test", "Looks", "1.0.0", "Test", "looks"), host);
        try (var session = new GameplayCaptureSession(SETTINGS)) {
            session.applyMod(jar);
            session.enableLiveRewind();
            session.boot(rom.toPath(), zone, 0, SETTINGS);
            session.renderFrame();
            var manager = GameServices.level();
            int act = manager.getGameModule().getZoneRegistry().resolveZoneKey(ZoneKey.mod("look-test", "looks")).orElseThrow();
            var zones = manager.getGameModule().getZoneRegistry();
            var acts = zones.getLevelDataForZone(act);
            assertEquals(2, acts.size());
            var data = zones.modZoneRuntimeContribution(acts.getLast().levelIndex()).levelData();
            assertEquals(doc.looks(), com.openggf.game.modzone.ModZoneCreations.looks(data));
            var stock = manager.getGameModule().getObjectArtProvider();
            manager.loadZoneAndAct(act, 0, LevelLoadMode.PREVIEW_CAPTURE);
            assertEquals(doc.looks(), LevelCreations.looks(manager.getCurrentLevel()));
            for (String key : List.of(badnik, "monitor")) {
                var sheet = manager.getObjectRenderManager().getSheet(key);
                assertNotNull(sheet, key);
                assertNotSame(stock.getSheet(key), sheet);
                assertTrue(sheet.getPatterns().length > LevelObjectArt.sheets(doc.level()).get(key).getPatterns().length, key);
            }
            for (int n = 0; n < 12; n++) session.step(IDLE);
            int before = manager.getFrameCounter();
            session.holdLiveRewind(true);
            session.step(IDLE);
            session.holdLiveRewind(false);
            assertTrue(manager.getFrameCounter() < before);
            session.renderFrame();
            assertNotNull(session.player().getSpriteRenderer().getRenderContext());
        }
    }

    private void verifySparseShare(EditorProjectDocument doc, GameModule host) throws Exception {
        var share = new com.openggf.editor.share.LevelShareService();
        var output = directory.resolve("sparse.jar");
        share.shareLevel(doc, new com.openggf.editor.share.LevelShareService.ShareRequest(
                "Three pixels", "Test", "Three changed pixels", true, output), host);
        try (var zip = new java.util.zip.ZipFile(output.toFile())) {
            var entry = zip.stream().filter(e -> e.getName().endsWith("/level.json")).findFirst().orElseThrow();
            var looks = com.openggf.serialization.EngineMappers.json().readTree(zip.getInputStream(entry)).get("looks");
            assertEquals(1, looks.size());
            var poses = looks.get("playable:sonic").get("poses");
            assertEquals(1, poses.size());
            assertEquals(7, poses.get(0).size());
            assertEquals(9, poses.get(0).get("changes").binaryValue().length);
            assertEquals(doc.looks(), LookJson.parse(looks));
            ((com.fasterxml.jackson.databind.node.ObjectNode) poses.get(0)).put("changes", "AAAAAAAB");
            assertThrows(java.io.IOException.class, () -> LookJson.parse(looks));
        }
        assertEquals(doc.looks(), share.openRemix(output, directory.resolve("remix")).document().looks());
    }

    private static CreationLibrary paint(CreationLibrary original, boolean character, boolean all) {
        var result = new ArrayList<CreationDefinition>();
        for (var sprite : original.creations()) {
            var frames = new ArrayList<CreationDefinition.Frame>();
            for (var frame : sprite.frames()) {
                var pixels = frame.pixels();
                if (all || result.isEmpty() && frames.isEmpty()) {
                    int count = 0;
                    for (int i = 0; i < pixels.length; i++) if (pixels[i] != 0) {
                        if (!all && count++ >= 3) break;
                        if (!all || !character && ((i % sprite.width() + i / sprite.width()) & 7) < 3)
                            pixels[i] = (byte)(1 + pixels[i] % 15);
                        else if (character && pixels[i] >= 2 && pixels[i] <= 5) pixels[i] = 6;
                    }
                }
                frames.add(new CreationDefinition.Frame(pixels));
            }
            result.add(new CreationDefinition(sprite.id(), sprite.name(), sprite.width(), sprite.height(),
                    character ? 4 : sprite.palette(), frames, sprite.animations(), sprite.hitbox(), sprite.behaviour()));
        }
        var colors = new CreationPalette("Rose", new int[]{0,0,0x228,0x42a,0x64c,0x86e,0x84e,0xcce,0xeee,0,0x024,0x04a,0x08e,0x0ce,0xccc,0xeee});
        return new CreationLibrary(character ? List.of(colors) : List.of(), result);
    }
}
