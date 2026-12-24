package com.openggf.editor.project;

import com.openggf.game.GameId;

/** An open project without any ROM, for the Sprite Studio's tests. */
public final class SpriteStudioProjects {
    private SpriteStudioProjects() { }

    public static EditorProjectDocument open() { return open(GameId.S2); }

    public static EditorProjectDocument open(GameId game) {
        var level = new TestEditorProjects.Fixture(game);
        return EditorProjectDocument.create(TestEditorProjects.metadata(game, level), level);
    }
}
