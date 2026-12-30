package com.openggf.editor.hud;

import com.openggf.InputBindingFactory;
import com.openggf.control.GamepadStateSource;
import com.openggf.control.InputHandler;
import com.openggf.control.InputHandlerInternalAccess;
import com.openggf.control.MenuInput;
import com.openggf.control.MouseWheel;
import com.openggf.editor.EditorCommand;
import com.openggf.editor.LevelEditorController;
import com.openggf.editor.project.EditorProjectDocument;
import com.openggf.editor.project.EditorProjectWorkspace.Adoption;
import com.openggf.editor.sprite.SpriteStudioSession;
import com.openggf.editor.sprite.SpriteStudioText;
import com.openggf.editor.sprite.SpriteStudioWorkspace;
import com.openggf.level.objects.creation.CreationBehaviour;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.lwjgl.glfw.GLFW.*;

/** The Sprite Studio with a real project, input handler and pad, driven tick by tick like the engine drives it. */
final class SpriteStudioBench {
    final boolean[] buttons = new boolean[15];
    final float[] axes = {0, 0, 0, 0, -1, -1};
    EditorProjectDocument document;
    String brush;
    boolean askedForProject;
    /** What the level on screen becomes when the studio asks for a project. */
    EditorProjectDocument offered;
    Adoption made = Adoption.COPIED;
    int saves;
    /** The sounds the studio played, by name. */
    final List<String> heard = new java.util.ArrayList<>();
    /** The game's own objects, and the one chosen in the level. */
    com.openggf.editor.EditorStockObjectPalette stockObjects;
    com.openggf.level.objects.ObjectSpawn chosen;
    /** The level editor behind the studio, with its own undo history. */
    final LevelEditorController level = new LevelEditorController();
    final SpriteStudioWorkspace workspace;
    final SpriteStudioHud hud;
    final InputHandler input;
    final EditorHudLayout layout;

    SpriteStudioBench(EditorProjectDocument open, int width, int height) { this(open, width, height, key -> null); }

    /** {@code keyboard} says what a key types, as a window would for the layout in use. */
    SpriteStudioBench(EditorProjectDocument open, int width, int height, java.util.function.IntFunction<String> keyboard) {
        this(open, width, height, keyboard, com.openggf.game.GamePoses.NONE);
    }

    SpriteStudioBench(EditorProjectDocument open, int width, int height, java.util.function.IntFunction<String> keyboard,
                      com.openggf.game.GamePoses poses) {
        document = open;
        if (open != null) level.attachLevel(open.level());
        workspace = new SpriteStudioWorkspace(new SpriteStudioWorkspace.Host() {
            public EditorProjectDocument document() { return document; }
            public com.openggf.game.GamePoses gamePoses() { return poses; }
            public void finishPendingEdits() { }
            public void selectBrush(String creationId) { brush = creationId; }
            public void status(String message) { }
            public void execute(EditorCommand command) { level.executeCommand(command); }
            public void saveProject() { saves++; }
            public void hear(CreationBehaviour behaviour, CreationBehaviour.Option moment) { heard.add(SpriteStudioText.sound(behaviour, moment)); }
            public String keyName(int key) { return keyboard.apply(key); }
            public com.openggf.editor.ground.GroundSession.Editor ground() { return level.ground(); }
            public com.openggf.editor.EditorStockObjectPalette stockObjects() { return stockObjects; }
            public com.openggf.level.objects.ObjectSpawn chosen() { return chosen; }
            public void makeProject(java.util.function.Consumer<Adoption> told) {
                askedForProject = true;
                document = offered;
                if (document != null) level.attachLevel(document.level());
                told.accept(document == null ? Adoption.NONE : made);
            }
        });
        hud = new SpriteStudioHud(workspace);
        GamepadStateSource source = () -> List.of(GamepadStateSource.DeviceState.connected(0, "Xbox Controller", buttons, axes));
        input = new InputHandler(InputBindingFactory.standaloneSupplier(), source);
        InputHandlerInternalAccess.suppressGamepad(input, true);
        layout = EditorHudLayout.of(width, height, 320, 224, false);
        hud.setLayout(layout, 1.0 / layout.uiScale());
        workspace.activate();
        tick();
    }

    SpriteStudioSession session() { return workspace.session(); }

    void tick() {
        input.refreshLogicalSnapshot();
        if (workspace.active()) hud.update(input);
        input.update();
    }

    void ticks(int count) { for (int i = 0; i < count; i++) tick(); }

    void key(int key, int... held) {
        for (int modifier : held) input.handleKeyEvent(modifier, GLFW_PRESS);
        input.handleKeyEvent(key, GLFW_PRESS);
        tick();
        input.handleKeyEvent(key, GLFW_RELEASE);
        for (int modifier : held) input.handleKeyEvent(modifier, GLFW_RELEASE);
        tick();
    }

    void type(String text) {
        text.codePoints().forEach(point -> MenuInput.handleCharEvent(input, point));
        tick();
    }

    void pad(int button) {
        buttons[button] = true;
        tick();
        buttons[button] = false;
        tick();
    }

    /** Moves the mouse to a point in UI units. */
    void point(double x, double y) {
        input.handleMouseMove(x * layout.uiScale(), y * layout.uiScale());
        tick();
    }

    void mouse(int button, boolean down) {
        input.handleMouseButton(button, down ? GLFW_PRESS : GLFW_RELEASE);
        tick();
    }

    void wheel(int notches) { MouseWheel.of(input).scroll(notches); tick(); }

    /** Points at the middle of a sprite pixel. */
    void pointAt(int x, int y) { point(hud.view.x(x + .5), hud.view.y(y + .5)); }

    void stroke(int button, int... points) {
        pointAt(points[0], points[1]);
        mouse(button, true);
        for (int i = 2; i < points.length; i += 2) pointAt(points[i], points[i + 1]);
        mouse(button, false);
    }

    /** Clicks a control that is really on the page, where it is really drawn. */
    void click(String id) {
        tick();
        var widget = hud.ui().find(id);
        assertNotNull(widget, () -> id + " is not on the page; it has " + hud.ui().widgets.stream().map(each -> each.id).toList());
        assertTrue(widget.rect.w() > 0 && widget.rect.h() > 0, () -> id + " is out of view");
        point(widget.rect.x() + widget.rect.w() / 2, widget.rect.y() + widget.rect.h() / 2);
        mouse(GLFW_MOUSE_BUTTON_LEFT, true);
        mouse(GLFW_MOUSE_BUTTON_LEFT, false);
    }
}
