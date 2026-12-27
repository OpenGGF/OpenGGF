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

    /** A project copied from the level of the running game, with its moving tiles. */
    public static EditorProjectDocument copy(GameId game, Level level) {
        var manager = com.openggf.game.GameServices.level();
        return EditorProjectDocument.cloneLevel(TestEditorProjects.metadata(game, level).withSettings(
                SourceStages.settings(manager.getGameModule(), level, manager.getCurrentZone(), manager.getCurrentAct(), true)), level);
    }

    /** A place of the level where the game redraws a tile in play, the nearest to the left edge, or null. */
    public static int[] movingPlace(EditorProjectDocument document) {
        var moving = SourceStages.movingTiles(document.metadata().gameId(), document.metadata().settings().source());
        var level = document.level();
        int side = level.getChunksPerBlockSide();
        for (int x = 0; x < level.getMap().getWidth() * side; x++) for (int y = 0; y < level.getMap().getHeight() * side; y++) {
            int block = Byte.toUnsignedInt(level.getMap().getValue(0, x / side, y / side));
            if (block >= level.getBlockCount()) continue;
            var chunk = level.getChunk(level.getBlock(block).getChunkDesc(x % side, y % side).getChunkIndex());
            for (int i = 0; i < 4; i++) if (moving.get(chunk.getPatternDesc(i & 1, i >> 1).getPatternIndex())) return new int[] {x * 16 + (i & 1) * 8 + 4, y * 16 + (i >> 1) * 8 + 4};
        }
        return null;
    }

    /** What the project is once its level has another size. */
    public static EditorProjectDocument resized(EditorProjectDocument document, int width, int height) {
        var next = document.copyForReplacement();
        next.resize(width, height, true);
        return next;
    }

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
