package com.openggf.editor;

import com.openggf.camera.Camera;
import com.openggf.editor.EditorCanvasNavigation.Frame;
import com.openggf.game.session.EditorCursorState;
import com.openggf.level.MutableLevel;

import java.util.Objects;

/** Keeps the level in view: follows the cursor, applies pans and holds the picture still when its frame changes. */
public final class EditorCanvasCamera {
    private int nativeWidth = 320, nativeHeight = 224;
    /** Where the wide view was before the block workbench or a playtest took its place. */
    private WideView wideView;

    /** A place means nothing in another level, such as the one of a project made while the view was covered. */
    private record WideView(MutableLevel level, int x, int y) { }

    /** Size of the engine's own picture, which the level uses when the chrome gives it no frame. */
    public void setNativeSize(int width, int height) {
        nativeWidth = width;
        nativeHeight = height;
    }

    /** One editor tick. {@code authored}: a project, whose level is reachable beyond the game's camera limits. */
    public void follow(LevelEditorController controller, Camera camera, boolean authored, boolean clampToCamera) {
        boolean followCursor = controller.consumeCameraNavigationRequest();
        if (controller.depth() != EditorHierarchyDepth.WORLD || camera == null) return;
        var view = controller.canvasView();
        view.setViewportSize(nativeWidth, nativeHeight);
        var pan = view.consumePan();
        int slid = view.consumeSlide();
        if (slid > 0 && controller.projects() != null) controller.projects().tour().recordCameraPan(slid, 0);
        var cursor = controller.worldCursor();
        boolean level = controller.currentLevel() != null;
        if (followCursor && level && (view.frame() != null || view.zoom() != 1 || authored)) {
            centre(controller, camera, cursor);
        } else if (pan.moved() && level) {
            place(controller, camera, Short.toUnsignedInt(camera.getX()) + pan.dx(), camera.getY() + pan.dy());
        } else if (followCursor) {
            camera.setX(clampToCamera
                    ? (short) Math.clamp(cursor.x() - camera.getWidth() / 2, camera.getMinX() & 0xFFFF, camera.getMaxX() & 0xFFFF)
                    : clampWithWrap(cursor.x() - camera.getWidth() / 2, camera.getMinX(), camera.getMaxX()));
            camera.setY(clampWithWrap(cursor.y() - camera.getHeight() / 2, camera.getMinY(), camera.getMaxY()));
        }
    }

    /** Puts the view back where the creator left it. */
    public void restore(LevelEditorController controller, Camera camera, int x, int y) {
        place(controller, camera, x, y);
        wideView = new WideView(controller.currentLevel(), x, y);
    }

    /** The editor gave the screen to something else; its camera is not ours to move. */
    public void leave(LevelEditorController controller) {
        controller.canvasView().setFrame(null);
        wideView = null;
    }

    /** Gives the level a new place in the window without moving what the creator is looking at. */
    public void setFrame(LevelEditorController controller, Camera camera, Frame next) {
        var view = controller.canvasView();
        Frame previous = view.frame();
        if (Objects.equals(previous, next)) return;
        double x = Short.toUnsignedInt(camera.getX()), y = camera.getY();
        double middleX = x + view.worldOffset(view.viewWidth()) / 2, middleY = y + view.worldOffset(view.clearHeight()) / 2;
        view.setFrame(next);
        if (controller.currentLevel() == null) return;
        if (next == null) {
            wideView = new WideView(controller.currentLevel(), (int) x, (int) y);
            centre(controller, camera, controller.worldCursor());
        } else if (previous == null) {
            WideView back = wideView;
            wideView = null;
            if (back != null && back.level() == controller.currentLevel()) place(controller, camera, back.x(), back.y());
            else centre(controller, camera, controller.worldCursor());
        } else if (previous.scale() == next.scale()) {
            place(controller, camera, x + view.worldOffset((next.x() - previous.x()) / (double) next.scale()),
                    y + view.worldOffset((next.y() - previous.y()) / (double) next.scale()));
        } else {
            place(controller, camera, middleX - view.worldOffset(view.viewWidth()) / 2,
                    middleY - view.worldOffset(view.clearHeight()) / 2);
        }
    }

    private void centre(LevelEditorController controller, Camera camera, EditorCursorState cursor) {
        var view = controller.canvasView();
        place(controller, camera, cursor.x() - view.worldOffset(view.viewWidth()) / 2,
                cursor.y() - view.worldOffset(view.clearHeight()) / 2);
    }

    /** Authoring navigation reaches the whole map, independently of live arena locks. */
    private static void place(LevelEditorController controller, Camera camera, double x, double y) {
        var level = controller.currentLevel();
        var view = controller.canvasView();
        int width = (int) Math.ceil(view.worldOffset(view.viewWidth())), height = (int) Math.ceil(view.worldOffset(view.clearHeight()));
        int maxX = (int) Math.clamp((long) level.getMap().getWidth() * level.getBlockPixelSize() - width, 0, 0xFFFE);
        int maxY = (int) Math.clamp((long) level.getMap().getHeight() * level.getBlockPixelSize() - height, 0, 0x7FFF);
        camera.setX((short) Math.clamp(x, 0, maxX));
        camera.setY((short) Math.clamp(y, 0, maxY));
    }

    private static short clampWithWrap(int value, short min, short max) {
        if (max < min) return (short) Math.max(value, min);
        return (short) Math.clamp(value, min, max);
    }
}
