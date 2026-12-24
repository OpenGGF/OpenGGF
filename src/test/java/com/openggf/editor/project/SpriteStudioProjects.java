package com.openggf.editor.project;

import com.openggf.game.GameId;
import com.openggf.level.Level;
import com.openggf.level.SolidTile;

/** An open project without any ROM, for the Sprite Studio's tests. */
public final class SpriteStudioProjects {
    private SpriteStudioProjects() { }

    public static EditorProjectDocument open() { return open(GameId.S2); }

    public static EditorProjectDocument open(GameId game) {
        var level = new TestEditorProjects.Fixture(game);
        return EditorProjectDocument.create(TestEditorProjects.metadata(game, level), level);
    }

    /** A project copied from a level, with the spare pieces and the full table of shapes a real one has. */
    public static EditorProjectDocument openWithRoom(GameId game) {
        var level = new Roomy(game);
        return EditorProjectDocument.cloneLevel(TestEditorProjects.metadata(game, level), level);
    }

    /** A project copied from a level of a running game. */
    public static EditorProjectDocument copy(GameId game, Level level) { return EditorProjectDocument.cloneLevel(TestEditorProjects.metadata(game, level), level); }

    private static final class Roomy extends TestEditorProjects.Fixture {
        Roomy(GameId game) {
            super(game);
            var table = java.util.Arrays.copyOf(solidTiles, 256);
            for (int i = solidTileCount; i < table.length; i++) table[i] = new SolidTile(i, new byte[16], new byte[16], (byte) 0);
            solidTiles = table;
            solidTileCount = table.length;
        }
    }
}
