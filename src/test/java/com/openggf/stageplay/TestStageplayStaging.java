package com.openggf.stageplay;

import com.fasterxml.jackson.databind.json.JsonMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.openggf.stageplay.StageplayStaging.Hold;
import com.openggf.stageplay.StageplayStaging.HoldLayer;
import com.openggf.stageplay.StageplayStaging.Prop;
import com.openggf.stageplay.StageplayStaging.PropKey;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;

import static com.openggf.stageplay.StageplayDocument.*;
import static com.openggf.stageplay.TestStageplayDocument.*;
import static org.junit.jupiter.api.Assertions.*;

/** Props and holds travel beside the public document without changing it or its bytes. */
class TestStageplayStaging {
    @TempDir Path directory;

    static Prop sitar(List<PropKey> keys) {
        return new Prop("sitar", "Sitar", "props/sitar.png", 48, 32, 24, 9, 8, 3, false, keys);
    }

    static PropKey at(int frame, double x) {
        return new PropKey(frame, x, 200, Facing.RIGHT, true, -1, Interpolation.LINEAR);
    }

    static StageplayScene staged() {
        var document = scene().withActors(List.of(actor(List.of(key(0, 100, 0, -1, Interpolation.HOLD)))));
        var staging = new StageplayStaging(List.of(sitar(List.of(at(0, 90), at(30, 120)))), List.of(
                new Hold("take", 10, "sitar", "hero", 7, 4, HoldLayer.FRONT),
                Hold.drop("put-down", 40, "sitar")));
        return new StageplayScene(document, staging);
    }

    @Test
    void scenesWithoutPropsKeepTheirBytesAndScenesWithPropsRoundTrip() throws IOException {
        var plain = scene().withActors(List.of(actor(List.of(key(0, 100, 0, -1, Interpolation.HOLD)))));
        byte[] bytes = StageplayStore.encode(plain);
        assertArrayEquals(bytes, StageplayStore.encode(StageplayScene.of(plain)));
        assertFalse(new String(bytes, StandardCharsets.UTF_8).contains("\"props\""));
        assertEquals(StageplayScene.of(plain), StageplayStore.decodeScene(bytes));

        var scene = staged();
        byte[] encoded = StageplayStore.encode(scene);
        assertEquals(scene, StageplayStore.decodeScene(encoded));
        assertArrayEquals(encoded, StageplayStore.encode(StageplayStore.decodeScene(encoded)));
        var file = directory.resolve("film.stageplay");
        StageplayStore.write(file, scene);
        assertEquals(scene, StageplayStore.readScene(file));
    }

    @Test
    void documentOnlyCopiesCannotSilentlyDropProps() throws IOException {
        var scene = staged();
        byte[] encoded = StageplayStore.encode(scene);
        var document = StageplayStore.decode(encoded);
        assertEquals(scene.document(), document);
        assertTrue(StageplayStore.leftStagingBehind(document));
        var error = assertThrows(IOException.class,
                () -> StageplayStore.write(directory.resolve("lost.stageplay"), document));
        assertTrue(error.getMessage().contains("props"), error.getMessage());
        assertThrows(IllegalArgumentException.class, () -> new StageplayController(scene()).replace(document));
        assertFalse(StageplayStore.leftStagingBehind(StageplayStore.decode(StageplayStore.encode(scene.document()))));
    }

    @Test
    void documentEditsKeepTheStaging() {
        var scene = staged();
        var document = scene.document();
        for (var edited : List.of(document.withName("Renamed"), document.withDurationFrames(400),
                document.withCaptions(List.of(new Caption("line", 1, 20, "Hi", 10, 180, 0xffffffff))))) {
            assertEquals(scene.staging(), scene.withDocument(edited).staging());
        }
        assertThrows(IllegalArgumentException.class, () -> scene.withDocument(document.withDurationFrames(35)),
                "a shortened scene that strands a hold is refused, not trimmed");
        assertThrows(IllegalArgumentException.class, () -> scene.withDocument(document.withActors(List.of())),
                "removing the holder is refused while a hold names it");
        var withoutHero = scene.staging().withoutReferencesTo("hero");
        assertEquals(List.of(Hold.drop("put-down", 40, "sitar")), withoutHero.holds());
        assertEquals(scene.staging().props(), withoutHero.props());
        assertDoesNotThrow(() -> scene.withStaging(withoutHero).withDocument(document.withActors(List.of())));

    }

    @Test
    void validationRejectsUnknownOrCyclicParticipantsAndBadKeys() {
        var document = staged().document();
        var prop = sitar(List.of(at(0, 0)));
        assertThrows(IllegalArgumentException.class, () -> new StageplayScene(document,
                new StageplayStaging(List.of(prop), List.of(new Hold("h", 0, "missing", "hero", 0, 0, HoldLayer.FRONT)))));
        assertThrows(IllegalArgumentException.class, () -> new StageplayScene(document,
                new StageplayStaging(List.of(prop), List.of(new Hold("h", 0, "sitar", "nobody", 0, 0, HoldLayer.FRONT)))));
        assertThrows(IllegalArgumentException.class, () -> new StageplayScene(document,
                new StageplayStaging(List.of(prop.withKeys(List.of(at(0, 0))), new Prop("hero", "Clash",
                        "props/a.png", 8, 8, 0, 0, 8, 3, false, List.of(at(0, 0)))), List.of())));
        assertThrows(IllegalArgumentException.class, () -> sitar(List.of(at(5, 0))), "keys start at frame zero");
        assertThrows(IllegalArgumentException.class, () -> sitar(List.of(at(0, 0), at(0, 1))), "keys ascend");
        assertThrows(IllegalArgumentException.class, () -> new Hold("h", 0, "sitar", "", 3, 0, HoldLayer.FRONT),
                "a drop has no offset");
        assertThrows(IllegalArgumentException.class, () -> new Hold("h", 0, "sitar", "sitar", 0, 0, HoldLayer.FRONT));
        assertThrows(IllegalArgumentException.class, () -> new StageplayStaging(List.of(prop), List.of(
                new Hold("a", 0, "sitar", "hero", 0, 0, HoldLayer.FRONT),
                new Hold("b", 0, "sitar", "hero", 0, 0, HoldLayer.BEHIND))), "one hold per item and frame");
        assertThrows(IllegalArgumentException.class,
                () -> new Prop("p", "P", "../escape.png", 8, 8, 0, 0, 8, 3, false, List.of(at(0, 0))));
    }

    @Test
    void jsonIsStrictAboutUnknownFieldsAndTypes() throws IOException {
        var mapper = new JsonMapper();
        byte[] valid = StageplayStore.encode(staged());
        for (var damage : List.<java.util.function.Consumer<ObjectNode>>of(
                tree -> ((ObjectNode) tree.path("props").get(0)).put("tint", 1),
                tree -> ((ObjectNode) tree.path("holds").get(0)).put("offsetX", "7"),
                tree -> ((ObjectNode) tree.path("holds").get(0)).put("layer", "MIDDLE"),
                tree -> ((ObjectNode) tree.path("props").get(0)).remove("picture"),
                tree -> tree.put("props", "sitar"))) {
            var tree = (ObjectNode) mapper.readTree(valid);
            damage.accept(tree);
            assertThrows(IOException.class, () -> StageplayStore.decodeScene(mapper.writeValueAsBytes(tree)));
        }
    }

    @Test
    void playingOnlyTheDocumentOfAPropsSceneWarns() throws IOException {
        var logger = java.util.logging.Logger.getLogger(StageplayPlayback.class.getName());
        var warnings = new java.util.ArrayList<String>();
        var handler = new java.util.logging.Handler() {
            @Override public void publish(java.util.logging.LogRecord record) {
                if (record.getLevel() == java.util.logging.Level.WARNING) warnings.add(record.getMessage());
            }
            @Override public void flush() { }
            @Override public void close() { }
        };
        logger.addHandler(handler);
        try {
            new StageplayPlayback(StageplayStore.decode(StageplayStore.encode(staged().document())));
            assertEquals(List.of(), warnings, "a scene without props plays quietly");
            new StageplayPlayback(StageplayStore.decode(StageplayStore.encode(staged())));
            assertEquals(1, warnings.size());
            assertTrue(warnings.getFirst().contains("asset path"), warnings.getFirst());
        } finally {
            logger.removeHandler(handler);
        }
    }

    @Test
    void theEditorControllerKeepsPropsThroughEditsUndoRedoAndDirtyState() {
        var scene = staged();
        var controller = new StageplayController(scene);
        assertFalse(controller.dirty());
        assertTrue(controller.edit(doc -> doc.withName("Renamed")));
        assertEquals(scene.staging(), controller.staging(), "document edits keep props and holds");
        controller.markSaved();
        // A props-only edit is an undo step and makes the scene dirty, though the document is unchanged.
        var moved = scene.staging().withHolds(List.of(new Hold("take", 10, "sitar", "hero", 9, 2, HoldLayer.BEHIND)));
        var document = controller.document();
        assertTrue(controller.editScene(value -> value.withStaging(moved)));
        assertSame(document, controller.document());
        assertTrue(controller.dirty());
        assertTrue(controller.undo());
        assertEquals(scene.staging(), controller.staging());
        assertFalse(controller.dirty());
        assertTrue(controller.redo());
        assertEquals(moved, controller.staging());
        // Removing the holder takes its holds with it, and undo brings both back.
        assertTrue(controller.edit(doc -> doc.withActors(List.of())));
        assertEquals(List.of(), controller.staging().holds());
        assertEquals(scene.staging().props(), controller.staging().props());
        assertTrue(controller.undo());
        assertEquals(moved, controller.staging());
        // Shortening the scene trims keys and holds past the new end.
        assertTrue(controller.edit(doc -> doc.withDurationFrames(20)));
        assertEquals(1, controller.staging().prop("sitar").keys().size());
        assertEquals(1, controller.staging().holds().size());
    }

    /** A mod registers a scene by asset path; its prop pictures load, decode and travel in the same transaction. */
    @Test
    void modRegistrationLoadsPropPicturesAndNamesThePropWhenOneFails() throws Exception {
        var mod = directory.resolve("mod");
        java.nio.file.Files.createDirectories(mod.resolve("scenes/props"));
        var scene = staged();
        StageplayStore.write(mod.resolve("scenes/walk.stageplay"), scene);
        java.util.function.Function<int[], Void> picture = argb -> {
            try { com.openggf.platform.image.PngCodec.write(mod.resolve("scenes/props/sitar.png"), new com.openggf.platform.image.PixelImage(48, 32, argb)); }
            catch (IOException failure) { throw new java.io.UncheckedIOException(failure); }
            return null;
        };
        int[] valid = new int[48 * 32];
        for (int i = 0; i < valid.length; i++) valid[i] = i % 48 < 24 ? 0xFFE0A040 : 0;
        picture.apply(valid);

        var prepared = prepare(mod);
        assertEquals(scene.staging(), prepared.staging());
        assertArrayEquals(java.nio.file.Files.readAllBytes(mod.resolve("scenes/props/sitar.png")),
                prepared.assets().get("props/sitar.png"), "the picture is in the transaction's assets, by its scene path");
        assertEquals(scene, prepared.scene());

        int[] crowded = new int[48 * 32];
        for (int i = 0; i < crowded.length; i++) crowded[i] = 0xFF000000 | (i % 16) * 0x101010 + 0x0F;
        picture.apply(crowded);
        var tooMany = assertThrows(IOException.class, () -> prepare(mod));
        assertTrue(tooMany.getMessage().contains("prop 'sitar'"), tooMany.getMessage());

        java.nio.file.Files.delete(mod.resolve("scenes/props/sitar.png"));
        var missing = assertThrows(IOException.class, () -> prepare(mod));
        assertTrue(missing.getMessage().contains("prop 'sitar'") && missing.getMessage().contains("props/sitar.png"),
                missing.getMessage());
    }

    private StageplayPlayback.Prepared prepare(Path mod) throws IOException {
        try (var root = com.openggf.io.ModAssetRoot.directory(directory, mod, com.openggf.io.ModInputLimits.production(),
                com.openggf.io.DirectoryAccess.TEST)) {
            var context = com.openggf.mods.code.ModContextTestAccess.openContext("props", "s3k", root);
            return StageplayPlayback.prepare(context, "scenes/walk.stageplay", "");
        }
    }
}
