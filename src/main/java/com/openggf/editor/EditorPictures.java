package com.openggf.editor;

import com.openggf.editor.project.EditorProjectDocument;
import com.openggf.editor.sprite.EditorLooks;
import com.openggf.i18n.UiMessages;
import com.openggf.level.LevelCreations;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.authored.AuthoredObjectProperties;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;

/**
 * The way from a thing in the level to the drawing behind it: the creator's own sprites open in the
 * Sprite Studio, the game's own objects on the screen that changes how they look, and terrain on the
 * page that paints it pixel by pixel. The host joins up those screens; without one, nothing here is offered.
 */
public final class EditorPictures {
    /** What can be changed about an object's picture: nothing, all of it, or how the game's own looks. */
    public enum Kind { NONE, SPRITE, LOOK }

    /** The page that paints the level's own ground, opened at a point of the level or where a block stands nearest to it. */
    public interface GroundPainter {
        void at(int worldX, int worldY, int layer);
        void block(int block, int worldX, int worldY, int layer);
    }

    private final LevelEditorController controller;
    private GroundPainter ground;
    private Consumer<String> spriteEditor;
    private Runnable newSprite, lookEditor;
    private final Map<String, Boolean> lookable = new HashMap<>();
    private EditorProjectDocument lookableIn;
    private ObjectSpawn last;
    private Kind lastKind = Kind.NONE;

    EditorPictures(LevelEditorController controller) { this.controller = controller; }

    /** Joins up the Sprite Studio: {@code edit} opens it on one sprite, {@code draw} on the start of a new one. */
    public void joinSpriteStudio(Consumer<String> edit, Runnable draw) {
        spriteEditor = Objects.requireNonNull(edit, "edit");
        newSprite = Objects.requireNonNull(draw, "draw");
    }

    /** Joins up the screen that changes a game object's look. The object is the selected one when it is called. */
    public void joinLooks(Runnable change) {
        lookEditor = Objects.requireNonNull(change, "change");
        last = null;
    }

    public void joinGround(GroundPainter painter) { ground = Objects.requireNonNull(painter, "painter"); }

    /** Whether the terrain on screen can be painted. Sonic CD stages are edited in their own form, which cannot. */
    public boolean paintsGround() {
        var document = controller.projects() == null ? null : controller.projects().document();
        return ground != null && (document == null || document.nativeSource() == null);
    }

    /** Opens the ground at the cursor, or the chosen piece of the block that is being edited. */
    public void paintGround() {
        if (ground == null) return;
        controller.finishPendingEdits();
        int x = controller.worldCursor().x(), y = controller.worldCursor().y();
        if (controller.depth() == EditorHierarchyDepth.WORLD) { ground.at(x, y, controller.activeLayer()); return; }
        Integer block = controller.selection().selectedBlock();
        var level = controller.currentLevel();
        int size = level.getBlockPixelSize(), cell = size / controller.blockGridSide(), column = Math.floorDiv(x, size), row = Math.floorDiv(y, size);
        boolean here = block == null || column >= 0 && row >= 0 && column < level.getMap().getWidth() && row < level.getMap().getHeight()
                && Byte.toUnsignedInt(level.getMap().getValue(controller.activeLayer(), column, row)) == block;
        if (here) ground.at(column * size + controller.selectedBlockCellX() * cell + cell / 2,
                row * size + controller.selectedBlockCellY() * cell + cell / 2, controller.activeLayer());
        else ground.block(block, x, y, controller.activeLayer());
    }

    /** Opens the ground where {@code block} stands nearest to the cursor. */
    public void paintBlock(int block) {
        if (ground == null) return;
        controller.finishPendingEdits();
        ground.block(block, controller.worldCursor().x(), controller.worldCursor().y(), controller.activeLayer());
    }

    public boolean drawsSprites() { return newSprite != null; }

    /** What {@link #edit()} would open for this object; asked while drawing, so an answer is remembered. */
    public Kind kind(ObjectSpawn object) {
        if (object == null) return Kind.NONE;
        if (object.authoredProperties() instanceof AuthoredObjectProperties.Creation placed)
            return spriteEditor != null && LevelCreations.library(controller.currentLevel()).find(placed.creationId()) != null ? Kind.SPRITE : Kind.NONE;
        var document = controller.projects() == null ? null : controller.projects().document();
        if (lookEditor == null || object.objectKey() != null || document == null || controller.objectPaletteOrNull() == null) return Kind.NONE;
        if (document != lookableIn) {
            lookableIn = document;
            lookable.clear();
            last = null;
        }
        if (object != last) {
            last = object;
            lastKind = controller.objectPalette().preview(object).parts().stream()
                    .anyMatch(part -> lookable.computeIfAbsent(part.artKey(), key -> EditorLooks.changes(document, key))) ? Kind.LOOK : Kind.NONE;
        }
        return lastKind;
    }

    /** Opens the drawing of the object in question. */
    public void edit() {
        controller.finishPendingEdits();
        ObjectSpawn object = controller.objectInQuestion();
        if (object == null) { controller.setStatus(UiMessages.text("editor.canvas.error.choose_object")); return; }
        switch (kind(object)) {
            case SPRITE -> editSprite(((AuthoredObjectProperties.Creation) object.authoredProperties()).creationId());
            case LOOK -> {
                controller.selectObject(object);
                lookEditor.run();
            }
            case NONE -> controller.setStatus(UiMessages.text("editor.canvas.error.picture_fixed", Map.of("name", controller.objectName(object))));
        }
    }

    public void editSprite(String id) { if (spriteEditor != null) spriteEditor.accept(id); }

    public void drawNewSprite() { if (newSprite != null) newSprite.run(); }
}
