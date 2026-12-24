package com.openggf.editor.project;

import com.openggf.game.GameId;

/** An open project without any ROM, for the Sprite Studio's tests. */
public final class SpriteStudioProjects {
    private SpriteStudioProjects() { }

    public static EditorProjectDocument open() {
        var level = new TestEditorProjects.Fixture(GameId.S2);
        return EditorProjectDocument.create(TestEditorProjects.metadata(GameId.S2, level), level);
    }
}
