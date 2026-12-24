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
        return UiMessages.text(switch (tool) {
            case ONE -> "editor.canvas.ring_tool.one";
            case LINE -> "editor.canvas.ring_tool.line";
            case ARC -> "editor.canvas.ring_tool.arc";
            case CIRCLE -> "editor.canvas.ring_tool.circle";
        });
    }

    public static String mark(CanvasHit hit) {
        return UiMessages.text(switch (hit.kind()) {
            case START -> "editor.canvas.mark.start";
            case WATER -> "editor.canvas.mark.water";
            default -> "editor.canvas.mark.camera_limit";
        });
    }

    public static String brushName(LevelEditorController controller) {
        var palette = controller.objectPalette();
        return palette.selectedIsKeyed() && com.openggf.level.objects.authored.AuthoredGizmos.handlesKey(palette.selectedObjectKey())
                ? EditorPlacementScene.gizmoLabel(palette.selectedObjectKey())
                : EditorStockObjectPalette.displayName(palette.selectedLabel());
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
