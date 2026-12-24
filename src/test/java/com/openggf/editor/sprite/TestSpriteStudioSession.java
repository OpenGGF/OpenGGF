package com.openggf.editor.sprite;

import com.openggf.level.objects.creation.CreationBehaviour;
import com.openggf.level.objects.creation.CreationLibrary;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

class TestSpriteStudioSession {
    @Test
    void oneStrokeIsOnePublishedEditAndOneUndoStep() {
        List<CreationLibrary> published = new ArrayList<>();
        var studio = new SpriteStudioSession(CreationLibrary.EMPTY, published::add);
        studio.create("Block", 16, 16, 0, new CreationBehaviour.Solid(false));
        studio.color(5);
        studio.mirror(SpriteStudioSession.Mirror.HORIZONTAL);
        studio.press(0, 3, false);
        studio.drag(4, 3, false);
        assertEquals(1, published.size(), "a preview must not publish");
        studio.release();
        assertEquals(2, published.size());
        assertSame(studio.library(), published.getLast());
        assertEquals(5, studio.pixel(2, 3));
        assertEquals(5, studio.pixel(15, 3));
        studio.undo();
        assertEquals(0, studio.pixel(2, 3));
        studio.redo();
        assertEquals(5, studio.pixel(2, 3));
    }

    @Test
    void aRefusedPublishLeavesTheSessionUnchanged() {
        var studio = new SpriteStudioSession(CreationLibrary.EMPTY, library -> { throw new IllegalStateException("full"); });
        assertThrows(IllegalStateException.class,
                () -> studio.create("Block", 16, 16, 0, new CreationBehaviour.Solid(false)));
        assertSame(CreationLibrary.EMPTY, studio.library());
        assertFalse(studio.canUndo());
    }
}
