package com.openggf.editor.sprite;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.openggf.data.Rom;
import com.openggf.editor.project.EditorProjectDocument;
import com.openggf.editor.project.EditorProjectStore;
import com.openggf.editor.project.SpriteStudioProjects;
import com.openggf.editor.share.LevelCoverGenerator;
import com.openggf.editor.share.LevelShareService;
import com.openggf.editor.share.SpriteFile;
import com.openggf.editor.share.SpritePictures;
import com.openggf.editor.stamp.Stamp;
import com.openggf.editor.welcome.ProjectThumbnailRenderer;
import com.openggf.game.GameId;
import com.openggf.game.GamePoses;
import com.openggf.game.RomDataSource;
import com.openggf.game.internal.GamePoseSource;
import com.openggf.game.modzone.ModLevelSettings;
import com.openggf.game.sonic1.Sonic1GameModule;
import com.openggf.level.LevelCreations;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.authored.AuthoredObjectProperties.Creation;
import com.openggf.level.objects.creation.CreationBehaviour;
import com.openggf.level.objects.creation.CreationDefinition.Frame;
import com.openggf.level.objects.creation.CreationLibrary;
import com.openggf.level.objects.creation.CreationLibraryJson;
import com.openggf.level.objects.creation.CreationPalette;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipFile;

import static org.junit.jupiter.api.Assertions.*;

/** Synthetic source pictures only. Every read starts with an independent game and an empty editor. */
class TestSpriteGamePoses {
    @TempDir Path temp;

    private static final String SHEET = "signals";

    private static class Source extends Sonic1GameModule {
        final RomDataSource media = new RomDataSource(new Rom(), "synthetic");
        private final byte shade;
        int reads;

        Source(int shade) { this.shade = (byte) shade; }

        private GamePoseSource.Pictures pictures() {
            reads++;
            byte[] a = new byte[64];
            a[0] = shade;
            a[1] = 2;
            a[9] = 3;
            a[10] = 9; // A colour that Green Hill cycles on this palette line.
            var first = new Frame(a);
            a[1] = 5;
            return new GamePoseSource.Pictures(8, 8, 2, List.of(first, new Frame(a)));
        }

        @Override public <T> T getGameService(Class<T> type) {
            if (type != GamePoseSource.class) return super.getGameService(type);
            return type.cast((GamePoseSource) () -> List.of(
                    new GamePoseSource.Sheet(SHEET, () -> "Semaphore", ignored -> pictures())));
        }

        GamePoses open() { return GamePoses.open(this, media); }
    }

    private static SpriteStudioSession studio() {
        return new SpriteStudioSession(CreationLibrary.EMPTY, ignored -> { },
                line -> SpriteStudioPalettes.Preset.TOYBOX.words());
    }

    private static SpriteStudioSession edited() throws IOException {
        var s = studio();
        var source = new Source(1);
        var first = s.startFromGame("Semaphore", source.open(), SHEET);
        assertEquals(1, source.reads);
        assertEquals(2, first.frames().size());
        assertEquals(5, first.frames().get(1).pixel(1));
        s.tool(SpriteStudioSession.Tool.PENCIL);
        s.color(7);
        s.press(0, 0, false);
        s.release();
        s.press(1, 0, true);
        s.release();
        s.behaviour(new CreationBehaviour.Hazard());
        return s;
    }

    @Test void onlyEditsCrossTheProjectSpriteAndLevelBoundaries() throws Exception {
        var studio = edited();
        var sprite = studio.creation();
        var library = studio.library();
        var expected = CreationLibraryJson.toJson(library);
        var frames = expected.at("/creations/0/frames");
        assertEquals(5, frames.get(0).size());
        assertEquals("[7,16]", frames.at("/0/changes").toString(), "one change and one erasure");
        assertTrue(frames.at("/1/changes").isEmpty());
        assertTrue(expected.get("palettes").isEmpty());

        var example = SpriteStudioProjects.open(GameId.S1);
        // The general project fixture deliberately has a non-Mega Drive colour and an extra collision index.
        var level = example.level();
        level.getPalette(1).getColor(8).fromSegaFormat(0xc00);
        level.getChunk(1).setSolidTileAltIndex(level.getChunk(1).getSolidTileIndex());
        // The exporter snapshots cycling lines for drawings. Linked poses must keep the reference.
        var settings = ModLevelSettings.DEFAULT.withSource(new ModLevelSettings.SourceStage(0, 0, true));
        var project = EditorProjectDocument.blank(example.metadata().withSettings(settings), level, 4, 4);
        project.setCreations(library);
        project.level().addObjectSpawn(new ObjectSpawn(80, 64, 0, 0, 0, false, 64,
                project.level().getObjects().size(), "openggf", "openggf:creation",
                new Creation(8, 8, sprite.id())));
        var stamp = new Stamp("Signals", null, List.of(), Map.of(), Map.of(), Map.of(),
                project.level().getObjects(), List.of(), Map.of(), library);
        project.setShelf(project.shelf().withStamp(stamp));
        var store = new EditorProjectStore();
        var path = temp.resolve("game.ogfproject");
        store.save(path, project);
        var reopened = store.open(path);
        var saved = reopened.creations().find(sprite.id()).frames().getFirst();
        assertFalse(saved.ready());
        assertEquals(0, saved.pixel(9), "the unedited source pixel must not be on disk");
        var thumb = SpriteFile.renderThumbnailSheet(reopened.creations()).pixels();
        var tile = ProjectThumbnailRenderer.render(reopened.metadata(), reopened.level(), reopened.creations()).pixels();
        var cover = LevelCoverGenerator.render(reopened.level(), 64, 64).pixels();
        var player = new Source(1);
        reopened.bindGamePoses(player, player.media);
        assertArrayEquals(thumb, SpriteFile.renderThumbnailSheet(reopened.creations()).pixels());
        assertArrayEquals(tile, ProjectThumbnailRenderer.render(
                reopened.metadata(), reopened.level(), reopened.creations()).pixels());
        assertArrayEquals(cover, LevelCoverGenerator.render(reopened.level(), 64, 64).pixels());
        assertEquals(expected, CreationLibraryJson.toJson(reopened.creations()));
        assertEquals(1, player.reads, "stamps share this open's verified source");
        assertEquals(3, reopened.shelf().stamps().getFirst().sprites().find(sprite.id()).frames().getFirst().pixel(9));
        var local = LevelCreations.find(reopened.level(), sprite.id());
        assertEquals(sprite.behaviour(), local.behaviour());
        assertArrayEquals(sprite.frames().getFirst().pixels(), local.frames().getFirst().pixels());

        var file = SpriteStudioFiles.save(studio, SpriteStudioFiles.Kind.SPRITE, temp.resolve("signals"));
        var incoming = SpriteFile.read(file);
        assertEquals(expected, CreationLibraryJson.toJson(incoming.library()));
        var second = studio();
        assertFalse(SpriteStudioFiles.add(second, incoming), "unresolved pictures cannot be accepted as blank");
        assertTrue(second.library().isEmpty());
        var loaded = new Source(1).open().bind(incoming.library());
        assertTrue(SpriteStudioFiles.add(second, new SpriteFile(incoming.author(), incoming.description(), loaded)));
        assertEquals(7, second.pixel(0, 0));
        assertEquals(0, second.pixel(1, 0));
        assertEquals(3, second.pixel(1, 1));
        second.frame(1);
        assertEquals(5, second.pixel(1, 0));

        var jar = temp.resolve("signals.jar");
        var share = new LevelShareService();
        share.shareLevel(reopened, new LevelShareService.ShareRequest("Signals", "Tester", "", false, jar), player);
        assertTrue(share.isReplaceableSharedEditorJar(jar));
        try (var zip = new ZipFile(jar.toFile())) {
            var entry = zip.stream().filter(e -> e.getName().endsWith("/level.json")).findFirst().orElseThrow();
            var json = new ObjectMapper().readTree(zip.getInputStream(entry)).required("creations");
            assertEquals(expected, json);
            var shared = new Source(1).open().bind(CreationLibraryJson.parse(json));
            assertArrayEquals(local.frames().getFirst().pixels(), shared.find(sprite.id()).frames().getFirst().pixels());
        }
    }

    @Test void repaintUndoDuplicateAndClipboardCannotFlattenGameArt() throws Exception {
        var s = edited();
        assertTrue(s.addFrame(true));
        assertEquals(List.of(7, 16), s.picture().reference().changes());
        s.tool(SpriteStudioSession.Tool.PENCIL);
        s.color(1);
        s.press(0, 0, false);
        s.release();
        assertEquals(List.of(16), s.picture().reference().changes(), "restoring original ink removes the edit");
        s.undo();
        assertEquals(List.of(7, 16), s.picture().reference().changes());
        assertTrue(s.changedPose(false));
        s.replace(s.restoredPoses(false));
        assertFalse(s.changedPose(false));
        assertTrue(s.changedPose(true), "the edited frame it was copied from is independent");
        assertEquals(1, s.pixel(0, 0));
        assertEquals(2, s.pixel(1, 0));
        s.undo();
        s.flip(true);
        s.rotate();
        s.nudge(1, 2);
        assertFalse(s.resize(16, 16, 0, 0));
        assertEquals(List.of(7, 16), s.picture().reference().changes());
        assertThrows(IOException.class, () -> SpriteStudioFiles.save(s, SpriteStudioFiles.Kind.SHEET, temp.resolve("sheet")));
        var palette = new CreationPalette("Test", s.colors());
        assertThrows(IllegalArgumentException.class, () -> SpritePictures.encodeFramePng(s.picture(), 8, 8, palette));
        assertTrue(s.copy());
        s.create("Blank", 8, 8, 2, new CreationBehaviour.Hazard());
        assertTrue(s.paste());
        s.drop();
        assertEquals(7, s.pixel(0, 0));
        assertEquals(0, s.pixel(1, 1), "the source does not reach a drawing");
        assertNull(s.picture().reference());
        var normal = CreationLibraryJson.toJson(s.library());
        assertTrue(normal.at("/creations/1/frames/0").isTextual());
        assertEquals(normal, CreationLibraryJson.toJson(CreationLibraryJson.parse(normal)));
    }

    @Test void refusingAMoveLeavesTheNextPasteFreeToMoveUntilDropped() throws Exception {
        var s = edited();
        assertTrue(s.copy());
        s.tool(SpriteStudioSession.Tool.MOVE);
        s.press(0, 0, false);
        s.drag(1, 1, false);
        s.release();
        assertEquals(SpriteStudioSession.Refusal.POSE_FIXED, s.consumeRefusal());
        var selection = s.carriedArea();
        assertTrue(s.paste());
        s.press(0, 0, false);
        s.drag(1, 0, false);
        s.release();
        assertAll(() -> assertNull(selection), () -> assertTrue(s.floating()));
        s.press(1, 0, false);
        s.drag(2, 0, false);
        s.cancel();
        assertTrue(s.floating());
        assertEquals(1, s.carriedArea().x());
        s.press(1, 0, false);
        s.drag(3, 0, false);
        s.release();
        s.drop();
        assertEquals(7, s.pixel(3, 0));
        assertEquals(3, s.pixel(1, 1));
    }

    @Test void aSharedSwapCannotRecolourAnUnopenedGamePose() throws Exception {
        var s = edited();
        String enemy = s.creation().id();
        var set = new CreationPalette("Shared", s.colors());
        assertTrue(s.usePalette(set, false));
        assertNotEquals(s.colors()[3], s.colors()[7]);
        var drawing = s.create("Drawing", 8, 8, List.of(new Frame(new byte[64])), set, new CreationBehaviour.Hazard());
        assertEquals(2, s.paletteUsers());
        var before = s.library();
        assertFalse(s.swapColors(3, 7, "Swap"));
        assertSame(before, s.library());
        s.open(enemy);
        assertFalse(s.swapColors(3, 7, "Swap"));
        assertSame(before, s.library());
        s.open(drawing.id());
        assertTrue(s.separatePalette("Separate"));
        assertTrue(s.swapColors(3, 7, "Swap"));
        s.open(enemy);
        assertArrayEquals(set.colors(), s.colors());
    }

    @Test void swappingADrawingOnALevelLineLeavesItsGamePoseAlone() throws Exception {
        var s = edited();
        var enemy = s.creation();
        var colors = s.colors();
        assertFalse(s.canSwapColors());
        s.create("Drawing", 8, 8, enemy.palette(), new CreationBehaviour.Hazard());
        assertTrue(s.swapColors(3, 7, "Own"));
        assertTrue(s.creation().usesCustomPalette());
        s.open(enemy.id());
        assertArrayEquals(colors, s.colors());
        assertEquals(enemy, s.creation());
    }

    @Test void aFullProjectCannotSubstituteApproximateColoursForAGamePose() throws Exception {
        var s = edited();
        var pose = s.creation();
        for (int i = 0; i < CreationLibrary.MAX_PALETTES; i++)
            SpriteStudioStarters.create(s, SpriteStudioStarters.Kind.BLOCK, 16, 16);
        var before = s.library();
        assertNull(s.create(pose, new CreationPalette("Dark", new int[16]), "Night", pose.behaviour()));
        assertEquals(SpriteStudioSession.Refusal.PALETTES_FULL, s.consumeRefusal());
        assertSame(before, s.library());
        assertNotNull(s.create(pose, before.palettes().getFirst(), "Day", pose.behaviour()));
        assertEquals(pose.frames(), s.creation().frames());
    }

    @Test void changingPalettesKeepsLinkedAndDrawnFramesOnTheSameSlots() throws Exception {
        var s = edited();
        var linked = s.picture();
        assertTrue(s.insertFrame(new Frame(linked.pixels())));
        int[] changed = s.colors();
        int hold = changed[7];
        changed[7] = changed[3];
        changed[3] = hold;
        assertTrue(s.usePalette(new CreationPalette("Shuffled", changed), true));
        assertArrayEquals(linked.pixels(), s.picture().pixels());
        s.usePalette(2, true);
        assertArrayEquals(linked.pixels(), s.picture().pixels());
        assertEquals(linked.reference(), s.creation().frames().getFirst().reference());
    }

    @Test void missingForeignAndChangedSourcesRefuseTheWholeImport() throws Exception {
        var lib = edited().library();
        var missing = assertThrows(GamePoses.Unavailable.class, () -> GamePoses.NONE.bind(lib));
        assertEquals(GameId.S1, missing.expected());
        assertEquals(GamePoses.Unavailable.Reason.GAME, missing.reason());
        var message = com.openggf.editor.share.ShareUserMessages.poseMessage(new IOException(missing), "generic");
        assertTrue(message.contains("Sonic 1"), message);
        assertThrows(IOException.class, () -> new Source(4).open().bind(lib), "reject a different original even behind ink");
        for (String field : List.of("game", "sheet", "pose", "hash", "changes", "extra")) {
            var node = CreationLibraryJson.toJson(lib);
            var frame = (ObjectNode) node.at("/creations/0/frames/1");
            switch (field) {
                case "pose" -> frame.put("pose", 2);
                case "hash" -> frame.put("hash", "0".repeat(64));
                case "changes" -> frame.putArray("changes").add(1);
                default -> frame.put(field, "other");
            }
            assertThrows(IOException.class, () -> new Source(1).open().bind(CreationLibraryJson.parse(node)), field);
        }
        for (int bad : new int[] {-1, 7, 9, 1024}) {
            var node = CreationLibraryJson.toJson(lib);
            var frame = (ObjectNode) node.at("/creations/0/frames/0");
            frame.putArray("changes").add(7).add(bad);
            assertThrows(IOException.class, () -> CreationLibraryJson.parse(node));
        }
        var local = CreationLibraryJson.parse(CreationLibraryJson.toJson(lib));
        assertEquals(lib, local, "binding never changes file identity");
        assertThrows(IllegalArgumentException.class, () -> local.find(SHEET).frames().getFirst().edited(new byte[64]));
        assertSame(CreationLibrary.EMPTY, GamePoses.NONE.bind(CreationLibrary.EMPTY));
    }
}
