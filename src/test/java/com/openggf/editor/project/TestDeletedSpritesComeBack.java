package com.openggf.editor.project;

import com.openggf.editor.EditorHistory;
import com.openggf.editor.commands.DeleteObjectSpawnCommand;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.authored.AuthoredObjectProperties.Creation;
import com.openggf.level.objects.creation.CreationBehaviour;
import com.openggf.level.objects.creation.CreationBehaviour.Actions;
import com.openggf.level.objects.creation.CreationDefinition;
import com.openggf.level.objects.creation.CreationLibrary;
import com.openggf.level.objects.creation.CreationPalette;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** The level and the studio undo separately, so the level can need sprites that the studio has deleted since. */
class TestDeletedSpritesComeBack {
    private final EditorProjectDocument document = SpriteStudioProjects.open();
    private final EditorHistory history = new EditorHistory();
    private final CreationDefinition spark = sprite("spark", 4, new CreationBehaviour.Hazard());
    private final CreationDefinition shot = sprite("shot", 5, new CreationBehaviour.Hazard(new Actions(Map.of(), "", "spark")));
    private final CreationDefinition thrower = sprite("thrower", 4,
            new CreationBehaviour.Enemy(CreationBehaviour.Movement.WALK, 64, 64, true, 1, new Actions(Map.of(), "shot", "")));

    private static CreationDefinition sprite(String id, int palette, CreationBehaviour behaviour) {
        return CreationDefinition.blank(id, id, 16, 16, palette, behaviour);
    }

    private static CreationPalette colors(int first) {
        int[] words = new int[CreationPalette.SIZE];
        words[1] = first;
        return new CreationPalette("Set " + first, words);
    }

    @BeforeEach
    void threeSpritesOfWhichOneStandsInTheLevel() {
        document.setCreations(new CreationLibrary(List.of(colors(0x00E), colors(0x0E0)), List.of(spark, shot, thrower)));
        for (int id = 1; id <= 2; id++) document.level().addObjectSpawn(new ObjectSpawn(40 * id, 64, 0, 0, 0, false, 64, id,
                "openggf", "openggf:creation", new Creation(16, 16, "thrower")));
    }

    private void deleteInTheStudio(String... ids) {
        for (String id : ids) document.setCreations(document.creations().released(id).without(id));
    }

    private void assertAllBack() throws IOException {
        assertEquals(2, document.placedCreations("thrower"));
        for (var sprite : List.of(spark, shot, thrower)) assertEquals(sprite, document.creations().find(sprite.id()));
        new EditorProjectStore().encode(document);
    }

    @Test
    void undoingADeletionBringsBackWhatTheSpriteThrowsAndLeaves() throws IOException {
        history.execute(document.removePlacedCreations("thrower"));
        deleteInTheStudio("thrower", "shot", "spark");
        history.undo();
        assertAllBack();

        history.redo();
        assertEquals(0, document.placedCreations("thrower"));
        assertTrue(document.creations().creations().isEmpty(), "they came back only for the level");
        history.undo();
        assertAllBack();
        var kept = sprite("kept", 4, new CreationBehaviour.Hazard(new Actions(Map.of(), "", "spark")));
        document.setCreations(document.creations().with(kept));
        history.redo();
        assertEquals(List.of(spark, kept), document.creations().creations(), "a sprite that something else leaves behind stays");
    }

    @Test
    void undoingADeletedObjectBringsThemBackToo() throws IOException {
        for (int left = 2; left > 0; left--) history.execute(new DeleteObjectSpawnCommand(document.level(),
                document.creationPlacements("thrower").getFirst()));
        deleteInTheStudio("thrower", "shot", "spark");
        history.undo();
        assertEquals(1, document.placedCreations("thrower"));
        history.undo();
        assertAllBack();
    }

    @Test
    void aSpriteThatHadGoneOnWithoutItsShotComesBackWithoutIt() throws IOException {
        history.execute(document.removePlacedCreations("thrower"));
        deleteInTheStudio("spark", "shot", "thrower");
        history.undo();
        assertEquals("", document.creations().find("thrower").behaviour().actions().target());
        assertEquals(1, document.creations().creations().size());
        new EditorProjectStore().encode(document);
    }

    @Test
    void aFullProjectRefusesToUndoWithoutChangingTheLevel() throws IOException {
        history.execute(new DeleteObjectSpawnCommand(document.level(), document.level().getObjects().getLast()));
        history.execute(document.removePlacedCreations("thrower"));
        var many = new ArrayList<CreationDefinition>();
        for (int i = 0; i < CreationLibrary.MAX_CREATIONS; i++) many.add(sprite("other-" + i, 0, new CreationBehaviour.Hazard()));
        document.setCreations(new CreationLibrary(List.of(), many));
        assertRefused();

        // 128 x 128 pixels are 256 tiles, and 32 pictures of them fill the project.
        var big = new CreationDefinition("big", "big", 128, 128, 0,
                java.util.Collections.nCopies(32, new CreationDefinition.Frame(new byte[128 * 128])), CreationDefinition.blank("x", "x", 128, 128, 0,
                new CreationBehaviour.Hazard()).animations(), new CreationDefinition.Hitbox(0, 0, 128, 128), new CreationBehaviour.Hazard());
        document.setCreations(new CreationLibrary(List.of(), List.of(big)));
        assertRefused();

        var palettes = new ArrayList<CreationPalette>();
        for (int i = 0; i < CreationLibrary.MAX_PALETTES; i++) palettes.add(colors(0x200 + 2 * i));
        many.clear();
        for (int i = 0; i < CreationLibrary.MAX_PALETTES; i++) many.add(sprite("other-" + i, 4 + i, new CreationBehaviour.Hazard()));
        document.setCreations(new CreationLibrary(palettes, many));
        assertRefused();

        deleteInTheStudio("other-3", "other-6");
        history.undo();
        assertEquals(1, document.placedCreations("thrower"), "there is room again");
        history.undo();
        assertEquals(2, document.placedCreations("thrower"));
        var library = document.creations();
        for (var sprite : List.of(spark, shot, thrower)) {
            var back = library.find(sprite.id());
            assertArrayEquals(colors(sprite.palette() == 4 ? 0x00E : 0x0E0).colors(), library.palettes().get(back.palette() - 4).colors());
        }
        for (int i = 0; i < 8; i++) if (i != 3 && i != 6)
            assertEquals(palettes.get(i), library.palettes().get(library.find("other-" + i).palette() - 4), "nobody else's colours change");
        new EditorProjectStore().encode(document);
    }

    private void assertRefused() throws IOException {
        var level = List.copyOf(document.level().getObjects());
        var library = document.creations();
        var refusal = assertThrows(IllegalStateException.class, history::undo);
        assertTrue(refusal.getMessage().contains("thrower"), refusal.getMessage());
        assertEquals(level, document.level().getObjects());
        assertSame(library, document.creations());
        new EditorProjectStore().encode(document);
    }
}
