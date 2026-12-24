package com.openggf.editor.ground;

import com.openggf.editor.EditorCommand;
import com.openggf.editor.LevelEditorController;
import com.openggf.editor.ground.GroundSession.Mode;
import com.openggf.editor.ground.GroundSession.Reach;
import com.openggf.editor.ground.GroundSession.Refusal;
import com.openggf.editor.ground.GroundSession.Shaper;
import com.openggf.editor.project.EditorProjectDocument;
import com.openggf.editor.project.SpriteStudioProjects;
import com.openggf.editor.sprite.SpriteStudioSession.Tool;
import com.openggf.game.GameId;
import com.openggf.level.ChunkDesc;
import com.openggf.level.MutableLevel;
import com.openggf.level.SolidTile;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** Painting and shaping the ground of a real project's level, through the level editor's own undo history. */
class TestGroundSession {
    /** Colours that exist in every game: rows two and three of the level's palette. */
    private static final int SOIL = 2 * 16 + 3, GRASS = 3 * 16 + 7;

    private EditorProjectDocument document;
    private MutableLevel level;
    private final LevelEditorController controller = new LevelEditorController();
    private Set<Integer> heldChunks = Set.of();
    private GroundSession ground;

    private void open(GameId game) {
        document = SpriteStudioProjects.openWithRoom(game);
        level = document.level();
        controller.attachLevel(level);
        for (int color = 1; color < 16; color++) for (int line = 0; line < 4; line++) {
            var shown = level.getPalette(line).getColor(color);
            shown.r = (byte) (line * 60); shown.g = (byte) (color * 16); shown.b = (byte) 40;
        }
        ground = new GroundSession(level, game != GameId.S1, document.importedPatternSlots(), new GroundSession.Editor() {
            public void execute(EditorCommand command) { controller.executeCommand(command); }
            public void undo() { controller.undo(); }
            public void redo() { controller.redo(); }
            public Set<Integer> heldBlocks() { return Set.of(); }
            public Set<Integer> heldChunks() { return heldChunks; }
            public boolean usable(int line, int color) { return true; }
        });
        ground.open(160, 112, 0);
    }

    private void stroke(int... points) {
        ground.press(points[0], points[1], false, false);
        for (int i = 2; i < points.length; i += 2) ground.drag(points[i], points[i + 1], false, false);
        ground.release();
    }

    private ChunkDesc cell(int x, int y) {
        int side = level.getChunksPerBlockSide();
        return level.getBlock(Byte.toUnsignedInt(level.getMap().getValue(0, x / side, y / side))).getChunkDesc(x % side, y % side);
    }

    private SolidTile solid(int x, int y) { return level.getSolidTile(level.getChunk(cell(x, y).getChunkIndex()).getSolidTileIndex()); }

    private byte[] window() {
        byte[] pixels = new byte[ground.width() * ground.height()];
        ground.copyPixels(pixels);
        return pixels;
    }

    @ParameterizedTest
    @EnumSource(value = GameId.class, names = {"S1", "S2", "S3K"})
    void paintingOnePlaceLeavesEveryOtherPlaceAsItWas(GameId game) {
        open(game);
        byte[] before = window();
        ground.color(SOIL);
        stroke(20, 30, 40, 30);
        for (int x = 20; x <= 40; x++) assertEquals(SOIL, ground.pixel(x, 30), "pixel " + x);
        byte[] after = window();
        for (int i = 0; i < after.length; i++) if (i / ground.width() != 30 || i % ground.width() < 20 || i % ground.width() > 40) assertEquals(before[i], after[i]);

        // The stroke is one step of the level's own history, there and back again.
        assertTrue(ground.canUndo());
        ground.undo();
        assertArrayEquals(before, window());
        assertFalse(controller.hasUndoHistory());
        ground.redo();
        assertArrayEquals(after, window());
    }

    @Test
    void everywhereChangesEachPlaceThatLooksTheSame() {
        open(GameId.S2);
        ground.color(SOIL);
        ground.tool(Tool.RECTANGLE);
        ground.filled(true);
        // Two equal tiles in different blocks share one picture.
        stroke(16, 16, 23, 23);
        stroke(160, 16, 167, 23);
        assertEquals(ground.thing(16, 16), ground.thing(160, 16));
        assertEquals(2, ground.places(ground.thing(16, 16)));

        ground.reach(Reach.EVERYWHERE);
        ground.tool(Tool.PENCIL);
        ground.color(GRASS);
        stroke(18, 18);
        // The tile keeps its own row of colours, so the nearest one there is used.
        assertEquals(2 * 16 + 7, ground.pixel(18, 18));
        assertEquals(2 * 16 + 7, ground.pixel(162, 18));

        ground.reach(Reach.HERE);
        stroke(20, 20);
        assertEquals(2 * 16 + 7, ground.pixel(20, 20));
        assertEquals(SOIL, ground.pixel(164, 20));

        // A tile that is painted over entirely takes the new colour's row.
        ground.tool(Tool.RECTANGLE);
        stroke(160, 16, 167, 23);
        assertEquals(GRASS, ground.pixel(163, 19));

        // Empty places never change together, or the whole sky would.
        ground.reach(Reach.EVERYWHERE);
        stroke(200, 100, 203, 103);
        assertEquals(0, ground.pixel(216, 100));
    }

    @ParameterizedTest
    @EnumSource(value = GameId.class, names = {"S1", "S2", "S3K"})
    void aReadySlopeIsSolidWithTheAngleTheGamesUse(GameId game) {
        open(game);
        ground.mode(Mode.SHAPE);
        ground.piece(GroundShape.GENTLE);
        ground.color(SOIL);
        stroke(100, 100);
        int left = ground.pieceColumn(100), row = ground.pieceRow(100);
        for (int column = 0; column < 4; column++) {
            var tile = solid(left + column, row);
            assertEquals(column * 4 + 1, tile.heights[0], "starts where the last one ended");
            assertEquals(column * 4 + 4, tile.heights[15]);
            // Climbing one in four is ten steps of 256, counted down from a full turn.
            assertEquals(256 - 10, Byte.toUnsignedInt(tile.getAngle()), 2);
            var place = cell(left + column, row);
            assertTrue(place.hasPrimarySolidity() && place.hasSecondarySolidity());
            assertEquals(level.getChunk(place.getChunkIndex()).getSolidTileIndex(), level.getChunk(place.getChunkIndex()).getSolidTileAltIndex());
        }
        // The picture came with it, and only where it is solid.
        assertEquals(SOIL, ground.pixel(left * 16 + 63, row * 16 + 2));
        assertEquals(0, ground.pixel(left * 16 + 1, row * 16 + 2));
        ground.undo();
        assertEquals(0, cell(left, row).get() & 0xF000);

        // Turned over it falls to the right.
        ground.turnAcross();
        stroke(100, 100);
        assertEquals(10, ground.angle(left, row), 2);
    }

    @Test
    void aReadyPieceSitsFlushOnUnevenGround() {
        open(GameId.S2);
        ground.mode(Mode.SHAPE);
        ground.color(SOIL);
        ground.piece(GroundShape.FLAT);
        ground.passable(true);
        stroke(8, 120, 200, 120);
        ground.shaper(Shaper.LINE);
        stroke(40, 112, 60, 120, 100, 120);
        assertEquals(8, ground.profile(5, 7).column(8), "the ground has a dip");
        // The switch also changes the chosen cell, so one out of the way is chosen first.
        stroke(180, 112);
        ground.piece(GroundShape.GENTLE);
        ground.passable(false);
        stroke(100, 108);
        int left = ground.pieceColumn(100), row = ground.pieceRow(100);
        for (int column = 0; column < 4; column++) {
            assertEquals(GroundProfile.FULL, ground.profile(left + column, row + 1));
            assertTrue(ground.passable(left + column, row + 1), "ground that only rises stays the kind it was");
            assertFalse(ground.passable(left + column, row));
        }
        assertTrue(ground.pixel(left * 16 + 8, (row + 1) * 16 + 2) != 0, "the gap is painted too");
        ground.undo();
        assertEquals(8, ground.profile(5, 7).column(8), "one step brings the dip back");
    }

    @Test
    void grassGoesOnEvenlyUnderAHill() {
        open(GameId.S2);
        int stone = SOIL + 1;
        ground.mode(Mode.SHAPE);
        ground.piece(GroundShape.FLAT);
        ground.color(SOIL);
        for (int row = 7; row < 11; row++) stroke(8, row * 16 + 8, 200, row * 16 + 8);
        ground.mode(Mode.PICTURE);
        ground.tool(Tool.RECTANGLE);
        ground.filled(true);
        ground.color(stone);
        stroke(0, 138, 207, 175);
        ground.mode(Mode.SHAPE);
        ground.piece(GroundShape.HILL);
        stroke(100, 104);
        int top = 0;
        while (ground.pixel(100, top) == 0) top++;
        assertTrue(top < 96, "the hill is drawn at " + top);
        for (int y = top; y < 138; y++) assertEquals(SOIL, ground.pixel(100, y), "at " + y);
        assertEquals(stone, ground.pixel(100, 138), "the stone below stays where it was");
    }

    @Test
    void dragsTheSurfaceOfTheGroundByHand() {
        open(GameId.S2);
        ground.mode(Mode.SHAPE);
        ground.color(SOIL);
        ground.piece(GroundShape.FLAT);
        stroke(8, 100, 200, 100);
        ground.shaper(Shaper.LINE);
        // A click only chooses; a drag carries the surface along.
        stroke(40, 96);
        assertEquals(16, ground.profile(2, 6).column(8));
        stroke(40, 96, 56, 90, 72, 90);
        assertEquals(6, ground.profile(4, 5).column(0), "the ground rises into the cell above");
        assertEquals(16, ground.profile(4, 6).column(0));
        assertTrue(ground.pixel(66, 91) != 0 && ground.pixel(66, 88) == 0);
        stroke(100, 96, 120, 104);
        assertEquals(8, ground.profile(7, 6).column(7), "and sinks within its own");
        assertEquals(0, ground.pixel(119, 100), "what is not solid any more is not drawn either");
        ground.undo();
        ground.undo();
        assertEquals(16, ground.profile(7, 6).column(7));
        assertEquals(0, ground.profile(4, 5).column(0));
    }

    @Test
    void theChosenPieceCanBePassedFromBelowAndHaveItsOwnSlope() {
        open(GameId.S3K);
        ground.mode(Mode.SHAPE);
        ground.piece(GroundShape.STEEP);
        stroke(100, 100);
        ground.pick(ground.pieceColumn(100) * 16 + 8, 100);
        assertTrue(ground.chosen());
        int worked = ground.chosenAngle();
        assertFalse(ground.ownAngle());
        for (int i = 0; i < 8; i++) ground.turnAngle(1);
        assertTrue(ground.ownAngle());
        assertEquals(worked + 16 & 0xFF, ground.chosenAngle());
        ground.turnAngle(0);
        assertEquals(worked, ground.chosenAngle());

        ground.passable(true);
        assertTrue(ground.passable(ground.chosenColumn(), ground.chosenRow()));
        assertFalse(ground.passable(ground.chosenColumn() - 1, ground.chosenRow()), "the piece beside it stays as it was");
        // A track of its own leaves the other one alone.
        ground.tracks(2);
        ground.shaper(Shaper.REMOVE);
        stroke(ground.pieceColumn(100) * 16 + 8, 100);
        var place = cell(ground.pieceColumn(100), 100 >> 4);
        assertTrue(place.hasPrimarySolidity());
        assertFalse(place.hasSecondarySolidity());
    }

    @Test
    void theShapeCanFollowThePicture() {
        open(GameId.S2);
        ground.color(SOIL);
        ground.tool(Tool.LINE);
        ground.brush(8);
        stroke(20, 60, 90, 40);
        ground.mode(Mode.SHAPE);
        ground.shaper(Shaper.PICTURE);
        byte[] drawn = window();
        stroke(20, 60, 90, 60, 90, 40, 20, 40);
        for (int x = 24; x < 86; x++) {
            int top = 0;
            while (top < ground.height() - 1 && ground.pixel(x, top) == 0) top++;
            int column = x;
            assertTrue(ground.profile(x >> 4, top >> 4).solid(x & 15, top & 15), () -> "column " + column);
            if ((top & 15) != 0) assertFalse(ground.profile(x >> 4, top >> 4).solid(x & 15, (top & 15) - 1), () -> "column " + column);
        }
        assertArrayEquals(drawn, window());
    }

    @Test
    void aFullLevelRefusesAndStaysAsItWas() {
        open(GameId.S2);
        var every = new HashSet<Integer>();
        for (int chunk = 0; chunk < level.getChunkCount(); chunk++) every.add(chunk);
        heldChunks = every;
        byte[] before = window();
        ground.color(SOIL);
        stroke(20, 30, 40, 30);
        assertEquals(Refusal.NO_CHUNKS, ground.consumeRefusal());
        assertNull(ground.consumeRefusal());
        assertArrayEquals(before, window());
        assertFalse(controller.hasUndoHistory());
    }

    @Test
    void theBallRollsOverASmoothShapeAndTurnsBackAtAStep() {
        open(GameId.S2);
        ground.mode(Mode.SHAPE);
        ground.color(SOIL);
        ground.piece(GroundShape.FLAT);
        stroke(8, 136, 300, 136);
        ground.piece(GroundShape.GENTLE);
        stroke(150, 120);
        int left = ground.pieceColumn(150) * 16;
        var ball = new GroundBall(ground);
        ball.drop(left - 40, 60);
        double highest = ground.height();
        while (!ball.done() && ball.x() < left + 63) { ball.step(); if (ball.x() > left + 4) highest = Math.min(highest, ball.y()); }
        assertTrue(ball.x() >= left + 63, "it climbs the slope");
        assertEquals(112, highest, 1);
        ground.undo();
        ground.piece(GroundShape.FLAT);
        stroke(150, 120);
        ball.drop(100, 60);
        double furthest = 0;
        for (int i = 0; i < 400 && !ball.done(); i++) { ball.step(); furthest = Math.max(furthest, ball.x()); }
        assertTrue(furthest < 150 >> 4 << 4, "a step of a whole cell stops it");
    }

    @Test
    void aFrontEndWithMoreRoomSeesMoreOfTheLevelAroundTheSameSpot() {
        open(GameId.S2);
        ground.window(5000, 5000);
        int levelWidth = level.getMap().getWidth() * level.getBlockPixelSize(), levelHeight = level.getMap().getHeight() * level.getBlockPixelSize();
        assertEquals(levelWidth, ground.width());
        assertEquals(levelHeight, ground.height());
        ground.window(103, 70);
        assertEquals(96, ground.width(), "whole cells only");
        assertEquals(64, ground.height());
        assertTrue(ground.originX() <= 160 && 160 < ground.originX() + 96 && ground.originY() <= 112 && 112 < ground.originY() + 64);
        assertEquals(96 * 64, window().length);
    }
}
