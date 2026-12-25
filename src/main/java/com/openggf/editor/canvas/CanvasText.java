package com.openggf.editor.canvas;

import com.openggf.editor.EditorStockObjectPalette;
import com.openggf.editor.LevelEditorController;
import com.openggf.editor.properties.ObjectPropertyText;
import com.openggf.editor.render.EditorPlacementScene;
import com.openggf.editor.selection.EditorPlacements;
import com.openggf.i18n.UiMessages;
import com.openggf.level.metadata.ObjectPropertySchema;
import com.openggf.level.objects.ObjectSpawn;

import java.util.Map;

/** Names and one-line descriptions of what the level view shows. */
public final class CanvasText {
    private CanvasText() { }

    /** Pixel positions and sizes read like the coordinates in the top bar: plain digits, never grouped. */
    public static String number(int pixels) { return Integer.toString(pixels); }

    public static String ringTool(RingTool tool) {
        return switch (tool) {
            case ONE -> UiMessages.text("editor.canvas.ring_tool.one");
            case LINE -> UiMessages.text("editor.canvas.ring_tool.line");
            case ARC -> UiMessages.text("editor.canvas.ring_tool.arc");
            case CIRCLE -> UiMessages.text("editor.canvas.ring_tool.circle");
        };
    }

    public static String mark(CanvasHit hit) {
        return switch (hit.kind()) {
            case START -> UiMessages.text("editor.canvas.mark.start");
            case WATER -> UiMessages.text("editor.canvas.mark.water");
            default -> UiMessages.text("editor.canvas.mark.camera_limit");
        };
    }

    public static String brushName(LevelEditorController controller) {
        var palette = controller.objectPalette();
        return objectName(palette.entries().get(palette.selectedIndex()));
    }

    /** What a player would call an object, without its number. */
    public static String objectName(EditorStockObjectPalette.Entry entry) {
        if (entry.creationId() != null) return entry.label();
        String own = ownName(entry.objectKey());
        return own != null ? own : EditorStockObjectPalette.displayName(entry.label());
    }

    /** Names for the objects OpenGGF adds to every game; null for any other. */
    public static String ownName(String key) {
        if (com.openggf.level.objects.authored.AuthoredGizmos.handlesKey(key)) return EditorPlacementScene.gizmoLabel(key);
        return "openggf:authored-goal".equals(key) ? UiMessages.text("editor.canvas.library.goal") : null;
    }

    /** One line saying what a thing is and, for marks, what dragging it does. */
    public static String describe(LevelEditorController controller, CanvasHit hit) {
        return switch (hit.kind()) {
            case START -> UiMessages.text("editor.canvas.about.start");
            case WATER -> UiMessages.text("editor.canvas.about.water");
            case LEVEL_EDGE -> UiMessages.text("editor.canvas.about.camera_limit");
            case REGION_HANDLE -> UiMessages.text("editor.canvas.about.handle");
            case RING -> {
                int together = controller.canvas().selectionOf(hit).size();
                yield UiMessages.text("editor.canvas.about.ring", Map.of("count", together));
            }
            case OBJECT -> {
                for (ObjectSpawn object : controller.currentLevel().getObjects())
                    if (object.layoutIndex() == hit.id()) yield describe(controller, object);
                yield "";
            }
        };
    }

    /** A locked thing by name; how to unlock it depends on the device and is said by the help line. */
    public static String locked(LevelEditorController controller, CanvasHit hit) {
        return UiMessages.text("editor.canvas.about.locked", Map.of("name", name(controller, hit)));
    }

    /** What a placed thing is called. */
    static String name(LevelEditorController controller, CanvasHit hit) {
        int index = hit.kind() == CanvasHit.Kind.OBJECT ? controller.currentLevel().objectPlacementIndex(hit.id()) : -1;
        return index < 0 ? describe(controller, hit) : controller.objectName(controller.currentLevel().getObjects().get(index));
    }

    private static String describe(LevelEditorController controller, ObjectSpawn object) {
        String name = controller.objectName(object);
        if (EditorPlacements.isRegion(object)) return UiMessages.text("editor.canvas.about.region", Map.of("name", name,
                "width", number(object.authoredProperties().width()), "height", number(object.authoredProperties().height())));
        var schema = controller.objectProperties(object);
        if (schema == ObjectPropertySchema.FALLBACK || object.objectKey() != null)
            return object.subtype() == 0 ? name : UiMessages.text("editor.canvas.about.object_type",
                    Map.of("name", name, "type", "%02X".formatted(object.subtype())));
        var field = schema.editableFields().getFirst();
        return UiMessages.text("editor.canvas.about.object", Map.of("name", name, "setting", ObjectPropertyText.label(schema, field),
                "value", ObjectPropertyText.display(schema, field, object.subtype())));
    }
}
