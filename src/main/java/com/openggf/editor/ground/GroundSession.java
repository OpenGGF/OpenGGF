package com.openggf.editor.ground;

import com.openggf.editor.EditorCommand;
import com.openggf.editor.commands.EditGroundCommand;
import com.openggf.editor.commands.EditGroundCommand.Cell;
import com.openggf.editor.sprite.SpritePixels;
import com.openggf.editor.sprite.SpriteStudioCanvas;
import com.openggf.editor.sprite.SpriteStudioClipboard;
import com.openggf.editor.sprite.SpriteStudioPalettes;
import com.openggf.editor.sprite.SpriteStudioSession;
import com.openggf.editor.sprite.SpriteStudioSession.Area;
import com.openggf.editor.sprite.SpriteStudioSession.Clip;
import com.openggf.editor.sprite.SpriteStudioSession.Tool;
import com.openggf.level.Chunk;
import com.openggf.level.MutableLevel;
import com.openggf.level.Palette;
import com.openggf.level.Pattern;
import com.openggf.level.objects.creation.CreationPalette;

import java.util.BitSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;

/**
 * Painting the ground of a level: its picture and its solid shape, seen through a window that moves
 * over the level. Every finished stroke is one step of the level's own undo history. This class
 * holds state only; it knows nothing of input, graphics or files.
 */
public final class GroundSession implements SpriteStudioCanvas {
    /** What the ground needs from the level editor behind it. */
    public interface Editor {
        /** Runs a change as a step of the level's undo history. */
        void execute(EditorCommand command);
        void undo();
        void redo();
        /** Pieces the clipboard still points at, which must keep their slots. */
        Set<Integer> heldBlocks();
        Set<Integer> heldChunks();
        /** Blocks the library names, such as favourites: their pictures may change, their slots are not free. */
        default Set<Integer> keptBlocks() { return Set.of(); }
        /** Whether a creator may paint with this colour of the level. */
        boolean usable(int line, int color);
    }

    public enum Mode { PICTURE, SHAPE }
    /** What an edit reaches: the place that was painted, or every place that looks the same. */
    public enum Reach { HERE, EVERYWHERE }
    /** Ways to give the ground its shape. */
    public enum Shaper { LINE, PIECE, PICTURE, REMOVE }
    /** Why the last edit did nothing, for the front end to say in words. */
    public enum Refusal {
        NO_TILES, NO_CHUNKS, NO_BLOCKS, NO_SHAPES, COLORS, NOTHING_THERE, NOTHING_COPIED, GAME_ART, NOTHING_MARKED,
        /** The game redraws this tile in play, so it can be painted in one place but not everywhere. */
        MOVING,
        /** The edit was made, in the closest colours the level has, or without the game's own part of a look. */
        COLORS_MATCHED, ONLY_DRAWN;

        /** Whether the edit was made all the same. */
        public boolean done() { return this == COLORS_MATCHED || this == ONLY_DRAWN; }
    }

    /** The largest window to begin with; see {@link #window}. A small level makes it smaller. */
    public static final int MAX_WIDTH = 448, MAX_HEIGHT = 288;
    public static final int CELL = GroundProfile.SIZE, TILE = Pattern.PATTERN_WIDTH;
    private static final int COLORS = 16, LINES = 4, NONE = Integer.MIN_VALUE;
    /** How far from the pointer a surface may be and still be the one that is dragged. */
    private static final int GRAB = 12;

    private final MutableLevel level;
    private final Editor editor;
    private BitSet importedPictures;
    /** Pictures the game may redraw, which are never free, and those of them it does redraw in this level. */
    private BitSet stage = new BitSet(), moving = new BitSet();
    private final boolean twoTracks;
    private final int blockCells;

    private int layer, originX, originY, focusX, focusY, mostWidth = MAX_WIDTH, mostHeight = MAX_HEIGHT;
    private Mode mode = Mode.PICTURE;
    private Reach reach = Reach.HERE;
    private Tool tool = Tool.PENCIL;
    private int brush = 1, color;
    private boolean filled;
    private Shaper shaper = Shaper.PIECE;
    private GroundShape piece = GroundShape.GENTLE;
    private boolean across, down, passable, drawsToo = true, guide = true, ball = true;
    /** Whether the stroke puts down a ready piece. */
    private boolean whole;
    /** Which tracks a shape is for: bit 0 the first, bit 1 the second. */
    private int tracks = 3;

    private enum Gesture { NONE, DRAW, SHAPE, LINE, PIECE, CELLS, MARQUEE, CARRY }
    private Gesture gesture = Gesture.NONE;
    private int startX, startY, lastX, lastY;
    private boolean erasing;
    /** The button is still down, but its edit is already made. */
    private boolean atOnce;
    /** The stroke under way: tiles changed where they stand, in the way they show, and pictures changed for every place. */
    private final Map<Integer, Painted> own = new TreeMap<>();
    private final Map<Integer, byte[]> shared = new TreeMap<>();
    /** Shapes changed where they stand, by cell, and for every place, by chunk and as the chunk stores them. */
    private final Map<Integer, GroundProfile> ownShapes = new TreeMap<>(), sharedShapes = new TreeMap<>();
    /** Columns the hand-drawn line went through. */
    private final Map<Integer, Column> columns = new TreeMap<>();
    /** Cells of the stroke that only rise to the piece above them and stay the kind of ground they are. */
    private final Set<Integer> met = new HashSet<>();
    private boolean floor;
    private int reference;
    /** Whether the picture follows this stroke, and how the ground nearby is drawn, when there is any. */
    private boolean drawing;
    private GroundLook look;

    /** The cell whose shape the panel talks about, in cells of the level. */
    private int chosenX = -1, chosenY = -1;
    private int steps, undone;
    /** Shapes read from the level since it last changed. */
    private final Map<Integer, GroundProfile> known = new HashMap<>();
    private long revision;
    private Refusal refusal;
    private final SpriteStudioClipboard clipboard;
    /** The marked pixels, in pixels of the level like everything about the piece in hand. */
    private Area marked;
    private Clip floating;
    private Suits suits;
    private int floatX, floatY, carryX, carryY;
    /** Where the piece in hand was cut out; null for a pasted one. */
    private Area hole;
    /** Whether the piece in hand was cut out by this very press, whether some of its colours are not the level's, and whether that was said. */
    private boolean freshLift, matched, told;
    /** What stands on every tile of the window, worked out as it is asked for; see {@link #thing}. */
    private int[] things = NOTHING_KNOWN;
    private static final int UNKNOWN = -2;
    private long counted = -1;
    private final int[] pictureUses = new int[2048], chunkUses = new int[1024];
    private float room;

    private static final class Painted {
        final byte[] pixels;
        int line;
        final boolean blank;
        /** The pixels this stroke touched. */
        long mask;
        Painted(byte[] pixels, int line) { this.pixels = pixels; this.line = line; blank = GroundPlan.blank(pixels); }
    }

    /** A column's surface before the stroke, or {@link #NONE} in the air, and where the stroke puts it. */
    private record Column(int before, int after) { }

    /** One 8x8 tile as it stands in the level. */
    private record Tile(int picture, int line, boolean across, boolean down) { }

    /** One 16x16 cell of the level: its place in a block and the word that is there. */
    private record Spot(Cell cell, int at, int word) {
        int chunk() { return word & GroundPlan.CHUNK; }
        boolean across() { return (word & GroundPlan.ACROSS) != 0; }
        boolean down() { return (word & GroundPlan.DOWN) != 0; }
    }

    public GroundSession(MutableLevel level, boolean twoTracks, BitSet importedPictures, Editor editor) {
        this(level, twoTracks, importedPictures, editor, new SpriteStudioClipboard());
    }

    /** {@code clipboard} is where pieces are copied to and pasted from, together with whoever else has it. */
    public GroundSession(MutableLevel level, boolean twoTracks, BitSet importedPictures, Editor editor, SpriteStudioClipboard clipboard) {
        this.clipboard = Objects.requireNonNull(clipboard);
        this.level = Objects.requireNonNull(level);
        this.editor = Objects.requireNonNull(editor);
        this.twoTracks = twoTracks;
        this.importedPictures = importedPictures;
        blockCells = level.getChunksPerBlockSide();
        color = firstColor();
    }

    /** Pictures that were brought in from files keep their slots, even while nothing shows them. */
    public void imported(BitSet pictures) {
        importedPictures = pictures;
        touch();
    }

    /** Pictures that the game redraws, over whatever the level has there, in a level that keeps the moving tiles of its stage. */
    public void moving(BitSet pictures, boolean kept) {
        stage = (BitSet) pictures.clone();
        moving = kept ? stage : new BitSet();
        touch();
    }

    // ------------------------------------------------------------------ where the window is

    /** Opens the window around a point of the level. Undo reaches back to this moment. */
    public void open(int worldX, int worldY, int layer) {
        putAway();
        cancelStroke();
        this.layer = Math.clamp(layer, 0, level.getMap().getLayerCount() - 1);
        around(worldX, worldY);
        steps = undone = 0;
        chosenX = chosenY = -1;
        if (!shaped()) mode = Mode.PICTURE;
        changed();
    }

    private void around(int worldX, int worldY) {
        originX = held(worldX - width() / 2, levelWidth() - width());
        originY = held(worldY - height() / 2, levelHeight() - height());
        focusX = Math.clamp(worldX - originX, 0, width() - 1);
        focusY = Math.clamp(worldY - originY, 0, height() - 1);
    }

    /** Lets a front end with more room see more of the level at once, in whole cells, around the spot it was opened on. */
    public void window(int width, int height) {
        width = Math.max(1, width / CELL) * CELL;
        height = Math.max(1, height / CELL) * CELL;
        if (width == mostWidth && height == mostHeight) return;
        cancelStroke();
        int worldX = originX + focusX, worldY = originY + focusY;
        mostWidth = width;
        mostHeight = height;
        around(worldX, worldY);
        changed();
    }
    /** The largest window this front end asked for. */
    public int mostWidth() { return mostWidth; }
    public int mostHeight() { return mostHeight; }

    private static int held(int origin, int most) { return Math.clamp(Math.floorDiv(origin + CELL / 2, CELL) * CELL, 0, Math.max(0, most)); }

    /** Moves the window by whole cells, even during a stroke; returns how many pixels it really moved. */
    public int scrollX(int pixels) {
        int moved = held(originX + pixels, levelWidth() - width()) - originX;
        if (moved == 0) return 0;
        originX += moved;
        startX -= moved;
        lastX -= moved;
        things = NOTHING_KNOWN;
        touch();
        return moved;
    }

    public int scrollY(int pixels) {
        int moved = held(originY + pixels, levelHeight() - height()) - originY;
        if (moved == 0) return 0;
        originY += moved;
        startY -= moved;
        lastY -= moved;
        things = NOTHING_KNOWN;
        touch();
        return moved;
    }

    private int levelWidth() { return level.getMap().getWidth() * blockCells * CELL; }
    private int levelHeight() { return level.getMap().getHeight() * blockCells * CELL; }
    @Override public int width() { return Math.min(mostWidth, levelWidth()); }
    @Override public int height() { return Math.min(mostHeight, levelHeight()); }
    /** The level position of the window's top left pixel. */
    public int originX() { return originX; }
    public int originY() { return originY; }
    /** The pixel of the window that it was opened on. */
    public int focusX() { return focusX; }
    public int focusY() { return focusY; }
    /** The side of the large squares a level is laid out with. */
    public int blockSize() { return blockCells * CELL; }
    /** Changes whenever what the window shows does. */
    public long revision() { return revision; }
    private void touch() { revision++; }
    private void changed() { known.clear(); things = NOTHING_KNOWN; touch(); }
    private static final int[] NOTHING_KNOWN = {};

    /** The reason the last edit was refused, once; null when it was not. */
    public Refusal consumeRefusal() { Refusal reason = refusal; refusal = null; return reason; }

    // ------------------------------------------------------------------ what is in hand

    public Mode mode() { return mode; }
    public void mode(Mode value) { settle(); marked = null; if (value == Mode.PICTURE || shaped()) mode = value; things = NOTHING_KNOWN; }
    /** Only the front layer is solid. */
    public boolean shaped() { return layer == 0; }
    public Reach reach() { return reach; }
    public void reach(Reach value) { release(); reach = value; if (floating != null) preview(); touch(); }
    @Override public Tool tool() { return tool; }
    /** Chooses a tool. Drawing puts a piece in hand down first. */
    @Override public void tool(Tool value) { release(); if (value != Tool.SELECT && value != Tool.PICK) deselect(); tool = value; }
    @Override public int brush() { return brush; }
    @Override public void brush(int size) { brush = Math.clamp(size, 1, SpriteStudioSession.MAX_BRUSH); }
    @Override public boolean filled() { return filled; }
    @Override public void filled(boolean value) { filled = value; }
    /** The colour in hand as sixteen times its row in the level's palette, plus its number in the row; 0 is clear. */
    public int color() { return color; }
    public void color(int value) { if (value == 0 || usable(value)) color = value; }

    /** The next colour a creator may use, in either direction; the clear one is among them. */
    public void stepColor(int by) {
        int next = color;
        do next = Math.floorMod(next + by, COLORS * LINES); while (next != 0 && !usable(next));
        color = next;
    }

    public boolean usable(int value) { return value % COLORS != 0 && value / COLORS < level.getPaletteCount() && editor.usable(value / COLORS, value % COLORS); }
    private int firstColor() { for (int value = 1; value < COLORS * LINES; value++) if (usable(value)) return value; return 0; }
    public int rgb(int value) {
        Palette.Color shown = level.getPalette(value / COLORS).getColor(value % COLORS);
        return (shown.r & 255) << 16 | (shown.g & 255) << 8 | shown.b & 255;
    }

    public Shaper shaper() { return shaper; }
    public void shaper(Shaper value) { release(); shaper = value; }
    public GroundShape piece() { return piece; }
    public void piece(GroundShape value) { release(); piece = value; shaper = Shaper.PIECE; }
    /** Takes the next ready piece in hand, or the last one again when something else was. */
    public void stepPiece(int by) {
        var all = GroundShape.values();
        piece(all[Math.floorMod(piece.ordinal() + (shaper == Shaper.PIECE ? by : 0), all.length)]);
    }
    /** Whether ready pieces are turned over sideways or upside down. */
    public boolean across() { return across; }
    public boolean down() { return down; }
    public void turnAcross() { across = !across; touch(); }
    public void turnDown() { down = !down; touch(); }
    /** Whether the picture follows when the shape changes. It never does so for other places. */
    public boolean drawsToo() { return drawsToo && reach == Reach.HERE; }
    public void drawsToo(boolean value) { drawsToo = value; }
    public boolean twoTracks() { return twoTracks; }
    /** Whether the solid shape is outlined while its picture is painted. */
    public boolean guide() { return guide; }
    public void guide(boolean value) { guide = value; }
    /** Whether a ball rolls over the shape. */
    public boolean ball() { return ball; }
    public void ball(boolean value) { ball = value; }
    /** Bit 0 is the first track, bit 1 the second. */
    public int tracks() { return twoTracks ? tracks : 3; }
    public void tracks(int value) { release(); tracks = value; changed(); }

    // ------------------------------------------------------------------ reading the level

    private Spot spot(int cellX, int cellY) {
        if (cellX < 0 || cellY < 0 || cellX * CELL >= levelWidth() || cellY * CELL >= levelHeight()) return null;
        var cell = new Cell(layer, cellX / blockCells, cellY / blockCells);
        int block = Byte.toUnsignedInt(level.getMap().getValue(layer, cell.x(), cell.y()));
        if (block >= level.getBlockCount()) return null;
        int at = cellY % blockCells * blockCells + cellX % blockCells;
        int word = level.getBlock(block).getChunkDesc(cellX % blockCells, cellY % blockCells).get();
        return (word & GroundPlan.CHUNK) >= level.getChunkCount() ? null : new Spot(cell, at, word);
    }

    /** Which of a chunk's four tiles shows at a tile of the level. */
    private static int quarter(Spot spot, int tileX, int tileY) { return (tileY & 1 ^ (spot.down() ? 1 : 0)) * 2 + (tileX & 1 ^ (spot.across() ? 1 : 0)); }

    private Tile tile(int tileX, int tileY) {
        Spot spot = spot(tileX >> 1, tileY >> 1);
        if (spot == null || tileX < 0 || tileY < 0) return null;
        int quarter = quarter(spot, tileX, tileY), word = level.getChunk(spot.chunk()).getPatternDesc(quarter & 1, quarter >> 1).get(), picture = word & GroundPlan.PICTURE;
        if (picture >= level.getPatternCount()) return null;
        return new Tile(picture, (word & GroundPlan.LINE) >> 13, spot.across() != ((word & GroundPlan.ACROSS_TILE) != 0), spot.down() != ((word & GroundPlan.DOWN_TILE) != 0));
    }

    private byte[] picture(int index) {
        byte[] pixels = new byte[Pattern.PATTERN_SIZE_IN_MEM];
        level.getPattern(index).copyInto(pixels, 0);
        return pixels;
    }

    private static int at(Tile tile, int x, int y) { return (tile.down() ? 7 - (y & 7) : y & 7) * TILE + (tile.across() ? 7 - (x & 7) : x & 7); }

    /** The colour at a level position with the stroke under way, 0 where it is clear. */
    private int value(int worldX, int worldY) {
        int tileX = worldX >> 3, tileY = worldY >> 3;
        Painted painted = own.get(key(tileX, tileY));
        if (painted != null) return ref(painted.line, painted.pixels[(worldY & 7) * TILE + (worldX & 7)]);
        Tile tile = tile(tileX, tileY);
        if (tile == null) return 0;
        byte[] pixels = shared.get(tile.picture());
        int at = at(tile, worldX, worldY);
        return ref(tile.line(), pixels != null ? pixels[at] : level.getPattern(tile.picture()).getPixel(at & 7, at >> 3));
    }

    private static int ref(int line, int index) { return index == 0 ? 0 : line * COLORS + index; }
    private int key(int x, int y) { return y * 65536 + x; }

    /** The picture in the window, one colour per pixel; see {@link #color()}. */
    public void copyPixels(byte[] target) {
        int width = width(), height = height();
        for (int top = 0; top < height; top += TILE) for (int left = 0; left < width; left += TILE) {
            int tileX = originX + left >> 3, tileY = originY + top >> 3;
            Painted painted = own.get(key(tileX, tileY));
            Tile tile = painted != null ? null : tile(tileX, tileY);
            byte[] pixels = painted != null ? painted.pixels : tile == null ? null : shared.get(tile.picture());
            Pattern pattern = tile == null || pixels != null ? null : level.getPattern(tile.picture());
            for (int y = 0; y < TILE; y++) for (int x = 0; x < TILE; x++) {
                int at = tile == null ? y * TILE + x : at(tile, x, y), index = pixels != null ? pixels[at] : pattern == null ? 0 : pattern.getPixel(at & 7, at >> 3);
                target[(top + y) * width + left + x] = (byte) ref(painted != null ? painted.line : tile == null ? 0 : tile.line(), index);
            }
        }
    }

    /** The colour under a pixel of the window. */
    public int pixel(int x, int y) { return inside(x, y) ? value(originX + x, originY + y) : 0; }
    private boolean inside(int x, int y) { return x >= 0 && y >= 0 && x < width() && y < height(); }

    /** The row of colours a tile of the window is drawn with, or -1 for one with nothing on it, which takes any. */
    public int line(int x, int y) {
        if (!inside(x, y)) return -1;
        Tile tile = tile(originX + x >> 3, originY + y >> 3);
        return tile == null || GroundPlan.blank(picture(tile.picture())) ? -1 : tile.line();
    }

    /** What stands at a pixel, for finding its other places: a tile's picture, or a cell's piece in the shape view; -1 for nothing. */
    public int thing(int x, int y) {
        if (!inside(x, y)) return -1;
        int columns = width() / TILE, at = y / TILE * columns + x / TILE;
        if (things.length == 0) { things = new int[columns * (height() / TILE)]; java.util.Arrays.fill(things, UNKNOWN); }
        if (things[at] == UNKNOWN) things[at] = standing(x, y);
        return things[at];
    }

    private int standing(int x, int y) {
        if (mode == Mode.SHAPE) { Spot spot = spot(originX + x >> 4, originY + y >> 4); return spot == null || emptyChunk(spot.chunk()) ? -1 : spot.chunk(); }
        Tile tile = tile(originX + x >> 3, originY + y >> 3);
        return tile == null || GroundPlan.blank(picture(tile.picture())) ? -1 : tile.picture();
    }

    /** Whether the game redraws the tile at a pixel of the window in play. */
    public boolean moves(int x, int y) {
        if (moving.isEmpty() || mode == Mode.SHAPE) return false;
        int picture = thing(x, y);
        return picture >= 0 && moving.get(picture);
    }
    /** Whether the game redraws any tile of this level in play. */
    public boolean anyMoves() { return !moving.isEmpty(); }

    /** In how many places of the level a {@link #thing} stands. */
    public int places(int thing) { count(); return thing < 0 ? 0 : mode == Mode.SHAPE ? chunkUses[thing] : pictureUses[thing]; }

    /** How much room is left for pieces that differ from every other, from 0 to 1. */
    public float room() { count(); return room; }

    private void count() {
        if (counted == revision || stroking()) return;
        counted = revision;
        java.util.Arrays.fill(pictureUses, 0);
        java.util.Arrays.fill(chunkUses, 0);
        int[] blocks = new int[256], listed = new int[chunkUses.length];
        var map = level.getMap();
        for (int each = 0; each < map.getLayerCount(); each++) for (int y = 0; y < map.getHeight(); y++) for (int x = 0; x < map.getWidth(); x++)
            blocks[Byte.toUnsignedInt(map.getValue(each, x, y))]++;
        int freeBlocks = 0, freeChunks = 0, freePictures = 0;
        for (int block = 0; block < Math.min(blocks.length, level.getBlockCount()); block++) {
            if (block > 0 && blocks[block] == 0) freeBlocks++;
            for (int word : level.getBlock(block).saveState()) { chunkUses[word & GroundPlan.CHUNK] += blocks[block]; listed[word & GroundPlan.CHUNK]++; }
        }
        var drawn = new BitSet();
        for (int chunk = 0; chunk < Math.min(chunkUses.length, level.getChunkCount()); chunk++) {
            if (chunk > 0 && listed[chunk] == 0) freeChunks++;
            int[] state = level.getChunk(chunk).saveState();
            for (int i = 0; i < Chunk.PATTERNS_PER_CHUNK; i++) { pictureUses[state[i] & GroundPlan.PICTURE] += chunkUses[chunk]; drawn.set(state[i] & GroundPlan.PICTURE); }
        }
        for (int index = 1; index < Math.min(pictureUses.length, level.getPatternCount()); index++)
            if (!drawn.get(index) && !importedPictures.get(index) && !stage.get(index) && GroundPlan.blank(picture(index))) freePictures++;
        room = Math.min(1, Math.min(freePictures / 256f, Math.min(freeChunks / 64f, freeBlocks / 16f)));
    }

    private boolean emptyChunk(int chunk) {
        int[] state = level.getChunk(chunk).saveState();
        for (int i = 0; i < Chunk.PATTERNS_PER_CHUNK; i++) {
            int picture = state[i] & GroundPlan.PICTURE;
            if (picture < level.getPatternCount() && !GroundPlan.blank(picture(picture))) return false;
        }
        return state[Chunk.PATTERNS_PER_CHUNK] == 0 && state[Chunk.PATTERNS_PER_CHUNK + 1] == 0;
    }

    // ------------------------------------------------------------------ reading the shape

    /** The track the shape view shows. */
    private int track() { return tracks() == 2 ? 1 : 0; }
    private int solidity(Spot spot) { return spot.word() >> 12 + 2 * track() & 3; }

    private int shapeIndex(Spot spot) {
        var chunk = level.getChunk(spot.chunk());
        int index = track() == 0 ? chunk.getSolidTileIndex() : chunk.getSolidTileAltIndex();
        return solidity(spot) == 0 || index >= level.getSolidTileCount() ? 0 : index;
    }

    /** The shape as the level has it, without the stroke under way. */
    private GroundProfile before(int cellX, int cellY) { return known.computeIfAbsent(key(cellX, cellY), key -> read(cellX, cellY)); }

    private GroundProfile read(int cellX, int cellY) {
        Spot spot = spot(cellX, cellY);
        int index = spot == null ? 0 : shapeIndex(spot);
        return index == 0 ? GroundProfile.EMPTY : GroundProfile.of(level.getSolidTile(index), spot.across(), spot.down());
    }

    private GroundProfile shape(int cellX, int cellY) {
        GroundProfile changed = ownShapes.get(key(cellX, cellY));
        if (changed != null) return changed;
        if (!sharedShapes.isEmpty()) {
            Spot spot = spot(cellX, cellY);
            GroundProfile everywhere = spot == null ? null : sharedShapes.get(spot.chunk());
            if (everywhere != null) return everywhere.turned(spot.across(), spot.down());
        }
        return before(cellX, cellY);
    }

    /** The solid part of a cell of the window. */
    public GroundProfile profile(int column, int row) { return layer != 0 ? GroundProfile.EMPTY : shape((originX >> 4) + column, (originY >> 4) + row); }

    /** Whether the player can jump up through a cell of the window and land on it. */
    public boolean passable(int column, int row) {
        Spot spot = spot((originX >> 4) + column, (originY >> 4) + row);
        int key = key((originX >> 4) + column, (originY >> 4) + row);
        if (stroking() && whole && ownShapes.containsKey(key) && !met.contains(key)) return passable;
        return spot != null && solidity(spot) == 1;
    }

    /** Which way a cell of the window runs, in 256 steps to a full turn, or 255 for one that runs straight. */
    public int angle(int column, int row) {
        int cellX = (originX >> 4) + column, cellY = (originY >> 4) + row;
        if (stroking()) return shape(cellX, cellY).angle();
        Spot spot = spot(cellX, cellY);
        int index = spot == null ? 0 : shapeIndex(spot), angle = index == 0 ? GroundProfile.STRAIGHT : Byte.toUnsignedInt(level.getSolidTile(index).getAngle());
        return (angle & 1) != 0 ? GroundProfile.STRAIGHT : GroundProfile.turned(angle, spot.across(), spot.down());
    }

    // ------------------------------------------------------------------ the chosen cell

    /** Whether a solid cell is chosen, so its slope and side can be set. */
    public boolean chosen() { return mode == Mode.SHAPE && chosenX >= 0 && !before(chosenX, chosenY).empty(); }
    /** The chosen cell's column and row in the window. */
    public int chosenColumn() { return chosenX - (originX >> 4); }
    public int chosenRow() { return chosenY - (originY >> 4); }

    /** Whether the player passes through from below, for the chosen cell and for the next pieces. */
    public boolean passable() { return chosen() ? solidity(spot(chosenX, chosenY)) == 1 : passable; }

    public void passable(boolean value) {
        release();
        passable = value;
        if (!chosen()) return;
        Spot spot = spot(chosenX, chosenY);
        surface(spot, plan -> new GroundPlan.Surface(-1, value ? 1 : 3, tracks()));
    }

    /** The chosen cell's own slope, when it differs from what its shape says; the way it runs is worked out otherwise. */
    public boolean ownAngle() {
        if (!chosen()) return false;
        int angle = chosenAngle(), worked = before(chosenX, chosenY).angle();
        return angle != worked && angle != GroundProfile.STRAIGHT && (worked == GroundProfile.STRAIGHT || Math.abs((byte) (angle - worked)) > GroundPlan.CLOSE);
    }

    public int chosenAngle() { return angle(chosenColumn(), chosenRow()); }

    /** Turns the chosen cell's slope a little, or with 0 has it worked out from the shape again. */
    public void turnAngle(int steps) {
        release();
        if (!chosen()) return;
        Spot spot = spot(chosenX, chosenY);
        int now = chosenAngle(), next = steps == 0 ? -1 : (now == GroundProfile.STRAIGHT ? 0 : now) + 2 * steps & 0xFE;
        var profile = before(chosenX, chosenY).turned(spot.across(), spot.down());
        surface(spot, plan -> new GroundPlan.Surface(plan.shapeLike(profile, next < 0 ? -1 : GroundProfile.turned(next, spot.across(), spot.down())), Math.max(1, solidity(spot)), tracks()));
    }

    private interface Surfaces { GroundPlan.Surface from(GroundPlan plan); }

    private void surface(Spot spot, Surfaces surfaces) {
        run(plan -> {
            var surface = surfaces.from(plan);
            if (reach == Reach.EVERYWHERE) { plan.surface(spot.chunk(), surface); return; }
            var piece = new GroundPlan.Piece();
            piece.surface = surface;
            plan.here(spot.cell(), Map.of(spot.at(), piece));
        });
    }

    // ------------------------------------------------------------------ drawing

    @Override public boolean stroking() { return gesture != Gesture.NONE; }

    @Override public void press(int x, int y, boolean secondary, boolean shift) {
        release();
        startX = lastX = x;
        startY = lastY = y;
        erasing = secondary;
        if (mode == Mode.SHAPE) { pressShape(x, y, shift); return; }
        if (tool != Tool.ERASER && !secondary && color % COLORS == 0) erasing = true;
        switch (tool) {
            case PENCIL, ERASER -> {
                if (tool == Tool.ERASER && secondary) { pick(x, y); return; }
                gesture = Gesture.DRAW;
                stamp(x, y);
            }
            case LINE, RECTANGLE, ELLIPSE -> { gesture = Gesture.SHAPE; draw(x, y, shift); }
            case FILL -> {
                if (secondary || !inside(x, y)) { pick(x, y); return; }
                gesture = Gesture.DRAW;
                fill(x, y, shift);
                int before = steps;
                release();
                atOnce = steps != before;
            }
            case SELECT -> {
                if (secondary) { pick(x, y); return; }
                Area area = marked();
                if (area != null && area.contains(originX + x, originY + y)) { carry(); return; }
                deselect();
                gesture = Gesture.MARQUEE;
                touch();
            }
            default -> pick(x, y);
        }
    }

    @Override public void drag(int x, int y, boolean secondary, boolean shift) {
        switch (gesture) {
            case NONE -> { return; }
            case DRAW -> SpritePixels.line(lastX, lastY, x, y, this::stamp);
            case SHAPE -> draw(x, y, shift);
            case LINE -> line(x, y, shift);
            case PIECE -> { clear(); pieces(x, y); }
            case CELLS -> SpritePixels.line(lastX, lastY, x, y, this::cell);
            case MARQUEE -> mark(startX, startY, x, y);
            case CARRY -> {
                int dx = x - startX, dy = y - startY;
                if (shift) { if (Math.abs(dx) >= Math.abs(dy)) dy = 0; else dx = 0; }
                floatX = carryX + dx;
                floatY = carryY + dy;
                preview();
            }
        }
        lastX = x;
        lastY = y;
        touch();
    }

    @Override public void release() {
        atOnce = false;
        Gesture finished = gesture;
        gesture = Gesture.NONE;
        switch (finished) {
            case NONE -> { }
            // A click marks nothing.
            case MARQUEE -> { if (startX == lastX && startY == lastY) marked = null; touch(); }
            // A click that moves nothing leaves the ground as it was; a piece that moved stays in hand.
            case CARRY -> { if (freshLift && floatX == carryX && floatY == carryY) back(); touch(); }
            default -> commit();
        }
    }

    @Override public void cancel() { if (atOnce) undo(); else if (stroking()) cancelStroke(); }

    public void cancelStroke() {
        Gesture dropped = gesture;
        gesture = Gesture.NONE;
        atOnce = false;
        if (dropped == Gesture.MARQUEE) marked = null;
        if (dropped == Gesture.CARRY) { if (freshLift) back(); else { floatX = carryX; floatY = carryY; } }
        clear();
        if (floating != null) preview();
        touch();
    }

    /** Finishes a stroke and puts a piece in hand down, so that nothing is left under way. */
    public void settle() { release(); drop(); }

    private void clear() {
        own.clear();
        shared.clear();
        ownShapes.clear();
        sharedShapes.clear();
        met.clear();
        columns.clear();
    }

    @Override public void pick(int x, int y) {
        if (!inside(x, y)) return;
        if (mode == Mode.SHAPE) choose(x, y);
        else color(pixel(x, y));
    }

    private void choose(int x, int y) {
        chosenX = originX + Math.clamp(x, 0, width() - 1) >> 4;
        chosenY = originY + Math.clamp(y, 0, height() - 1) >> 4;
    }

    // ------------------------------------------------------------------ marking, copying and pasting

    /** The marked area or that of the piece in hand, in pixels of the level. */
    private Area marked() { return floating == null ? marked : new Area(floatX, floatY, floating.width(), floating.height()); }

    @Override public Area carriedArea() {
        Area area = marked();
        return area == null ? null : new Area(area.x() - originX, area.y() - originY, area.width(), area.height());
    }

    @Override public boolean floating() { return floating != null; }

    private void mark(int fromX, int fromY, int toX, int toY) {
        // The window may have moved on since the first corner, but no piece is larger than it.
        toX = Math.clamp(toX, fromX - width() + 1, fromX + width() - 1);
        toY = Math.clamp(toY, fromY - height() + 1, fromY + height() - 1);
        int left = Math.clamp(originX + Math.min(fromX, toX), 0, levelWidth() - 1), right = Math.clamp(originX + Math.max(fromX, toX), 0, levelWidth() - 1);
        int top = Math.clamp(originY + Math.min(fromY, toY), 0, levelHeight() - 1), bottom = Math.clamp(originY + Math.max(fromY, toY), 0, levelHeight() - 1);
        marked = new Area(left, top, right - left + 1, bottom - top + 1);
    }

    /** Lets go of a piece in hand without putting it down. */
    private void putAway() { floating = null; suits = null; hole = marked = null; matched = told = false; }

    private void take(Clip clip) { floating = clip; suits = suits(clip); }

    /** A piece that was just cut out is where it came from, and still marked. */
    private void back() { Area area = hole; putAway(); marked = area; clear(); }

    private void lift() {
        if (floating != null || marked == null) return;
        take(clip(marked));
        hole = marked;
        floatX = marked.x();
        floatY = marked.y();
        marked = null;
        preview();
    }

    private void carry() {
        freshLift = floating == null;
        lift();
        gesture = Gesture.CARRY;
        carryX = floatX;
        carryY = floatY;
        touch();
    }

    /** A piece of the level as it is, in the level's own colours. */
    private Clip clip(Area area) {
        byte[] pixels = new byte[area.width() * area.height()];
        for (int i = 0; i < pixels.length; i++) pixels[i] = (byte) value(area.x() + i % area.width(), area.y() + i / area.width());
        // Its place means nothing on another canvas, so it is none.
        return new Clip(-1, -1, area.width(), area.height(), pixels, words());
    }

    /** The level's colours as a sprite would have them. */
    private int[] words() {
        int[] words = new int[COLORS * LINES];
        for (int value = 0; value < words.length; value++) if (value % COLORS != 0 && value / COLORS < level.getPaletteCount()) words[value] = CreationPalette.nearest(rgb(value));
        return words;
    }

    @Override public boolean copy() {
        release();
        if (floating == null && marked == null) { refusal = Refusal.NOTHING_MARKED; return false; }
        clipboard.clip(floating != null ? floating : clip(marked));
        return true;
    }

    @Override public boolean cut() { if (!copy()) return false; erase(); return true; }

    @Override public void erase() {
        release();
        if (floating == null && marked == null) { refusal = Refusal.NOTHING_MARKED; return; }
        Area area = marked, emptied = floating == null ? marked : hole;
        putAway();
        marked = area;
        clear();
        if (emptied != null) empty(emptied);
        commit();
        touch();
    }

    /** Hangs what was copied, in the closest colours the level has, around a pixel of the window until it is put down. */
    public boolean paste(int x, int y) {
        Clip clip = clipboard.clip();
        if (clip == null) { refusal = clipboard.empty() ? Refusal.NOTHING_COPIED : Refusal.GAME_ART; return false; }
        if (mode != Mode.PICTURE) return false;
        settle();
        putAway();
        tool = Tool.SELECT;
        take(clip);
        floatX = originX + x - clip.width() / 2;
        floatY = originY + y - clip.height() / 2;
        preview();
        tell();
        if (clipboard.trimmed(null)) refusal = Refusal.ONLY_DRAWN;
        return true;
    }

    private void tell() { if (matched && !told) { refusal = Refusal.COLORS_MATCHED; told = true; } }

    @Override public void nudge(int dx, int dy) {
        release();
        lift();
        if (floating == null) return;
        floatX += dx;
        floatY += dy;
        preview();
    }

    /** Puts the piece in hand down as one edit; its place stays marked. */
    private void drop() {
        if (floating == null) return;
        Area area = marked();
        tell();
        putAway();
        int left = Math.max(0, area.x()), top = Math.max(0, area.y());
        int right = Math.min(levelWidth(), area.x() + area.width()), bottom = Math.min(levelHeight(), area.y() + area.height());
        if (right > left && bottom > top) marked = new Area(left, top, right - left, bottom - top);
        commit();
        touch();
    }

    @Override public void deselect() { settle(); marked = null; touch(); }

    /** Shows the piece in hand where it hangs, and nothing where it was cut out. */
    private void preview() {
        clear();
        matched = false;
        if (hole != null) empty(hole);
        lay(marked(), (x, y) -> { int value = floating.pixel(x - floatX, y - floatY); return value == 0 ? KEEP : value; });
        touch();
    }

    private void empty(Area area) { lay(area, (x, y) -> 0); }

    private static final int KEEP = -1;
    /** What a pixel of the level becomes: a colour of the piece in hand, 0 for clear or {@link #KEEP}. */
    private interface Laid { int at(int worldX, int worldY); }

    private void lay(Area area, Laid laid) {
        int right = area.x() + area.width(), bottom = area.y() + area.height();
        int[] wanted = new int[TILE * TILE];
        for (int tileY = area.y() >> 3; tileY <= bottom - 1 >> 3; tileY++) for (int tileX = area.x() >> 3; tileX <= right - 1 >> 3; tileX++) {
            Tile tile = tile(tileX, tileY);
            if (tile == null) continue;
            boolean any = false;
            for (int i = 0; i < wanted.length; i++) {
                int x = tileX * TILE + i % TILE, y = tileY * TILE + i / TILE;
                wanted[i] = x < area.x() || y < area.y() || x >= right || y >= bottom ? KEEP : laid.at(x, y);
                any |= wanted[i] != KEEP;
            }
            if (any) lay(tileX, tileY, tile, wanted);
        }
    }

    /** Lays pixels over one tile, in the row of colours that suits them best when nothing else is left on it. */
    private void lay(int tileX, int tileY, Tile tile, int[] wanted) {
        if (reach == Reach.EVERYWHERE) {
            if (moving.get(tile.picture())) { refusal = Refusal.MOVING; return; }
            byte[] everywhere = shared.get(tile.picture());
            if (everywhere == null && !GroundPlan.blank(picture(tile.picture()))) shared.put(tile.picture(), everywhere = picture(tile.picture()));
            if (everywhere != null) {
                for (int i = 0; i < wanted.length; i++) {
                    int index = wanted[i] == KEEP ? -1 : like(wanted[i], tile.line());
                    if (index >= 0) everywhere[at(tile, i % TILE, i / TILE)] = (byte) index;
                }
                return;
            }
        }
        Painted painted = own.computeIfAbsent(key(tileX, tileY), key -> new Painted(GroundPlan.turned(picture(tile.picture()), tile.across(), tile.down()), tile.line()));
        boolean alone = false;
        for (int i = 0; i < wanted.length; i++) alone |= wanted[i] > 0;
        for (int i = 0; i < wanted.length; i++) alone &= wanted[i] != KEEP || painted.pixels[i] == 0;
        if (alone) painted.line = bestLine(wanted, painted.line);
        for (int i = 0; i < wanted.length; i++) {
            int index = wanted[i] == KEEP ? -1 : like(wanted[i], painted.line);
            if (index >= 0) painted.pixels[i] = (byte) index;
        }
    }

    /** The row of the level's colours in which a tile's worth of the piece in hand looks most like itself; of equal ones its own. */
    private int bestLine(int[] wanted, int now) {
        int first = now, best = now;
        if (floating.sets() > 1) for (int value : wanted) if (value > 0) { first = value / COLORS; break; }
        long closest = Long.MAX_VALUE;
        for (int offset = 0; offset < LINES; offset++) {
            int line = (first + offset) % LINES;
            long off = 0;
            for (int value : wanted) if (value > 0) off += suits.off(line, value);
            if (off < closest) { closest = off; best = line; }
        }
        return best;
    }

    /** The number in a row for a colour of the piece in hand; remembers when it is not quite the same colour. */
    private int like(int value, int line) {
        if (value == 0) return 0;
        int index = suits.index(line, value);
        if (index < 0) refusal = Refusal.COLORS;
        else matched |= suits.off(line, value) != 0;
        return index;
    }

    /** For every row of the level and every colour of a piece, the number of the closest colour a creator may use there and how far off it is. */
    private record Suits(int[][] indexes, long[][] offs) {
        int index(int line, int value) { return indexes[line][value]; }
        long off(int line, int value) { return offs[line][value]; }
    }

    private Suits suits(Clip clip) {
        int count = clip.sets() * COLORS;
        int[] words = words();
        var suits = new Suits(new int[LINES][count], new long[LINES][count]);
        for (int line = 0; line < LINES; line++) for (int value = 1; value < count; value++) if (value % COLORS != 0) {
            // A piece of the level keeps its numbers, so that colours that move go on moving.
            boolean same = clip.sets() > 1 && value / COLORS == line && words[value] == clip.color(value);
            int best = same ? value % COLORS : -1, closest = same ? 0 : Integer.MAX_VALUE;
            for (int index = 1; !same && index < COLORS; index++) if (usable(line * COLORS + index)) {
                int off = SpriteStudioPalettes.distance(clip.color(value), words[line * COLORS + index]);
                if (off < closest) { closest = off; best = index; }
            }
            suits.indexes[line][value] = best;
            suits.offs[line][value] = closest;
        }
        return suits;
    }

    private void stamp(int x, int y) {
        int from = -(brush - 1) / 2;
        for (int dy = 0; dy < brush; dy++) for (int dx = 0; dx < brush; dx++) dot(x + from + dx, y + from + dy);
        touch();
    }

    private void dot(int x, int y) { if (inside(x, y)) paint(originX + x, originY + y, erasing || tool == Tool.ERASER ? 0 : color); }

    private void draw(int x, int y, boolean even) {
        int dx = x - startX, dy = y - startY, size = Math.max(Math.abs(dx), Math.abs(dy));
        if (even) {
            // A line snaps to the nearest of eight directions, a box to a square.
            if (tool == Tool.LINE && Math.abs(dx) > 2 * Math.abs(dy)) dy = 0;
            else if (tool == Tool.LINE && Math.abs(dy) > 2 * Math.abs(dx)) dx = 0;
            else { dx = dx < 0 ? -size : size; dy = dy < 0 ? -size : size; }
        }
        clear();
        switch (tool) {
            case LINE -> SpritePixels.line(startX, startY, startX + dx, startY + dy, this::stamp);
            case RECTANGLE -> SpritePixels.rectangle(startX, startY, startX + dx, startY + dy, filled, filled ? this::dot : this::stamp);
            default -> SpritePixels.ellipse(startX, startY, startX + dx, startY + dy, filled, filled ? this::dot : this::stamp);
        }
        touch();
    }

    /** Recolours the area that touches a pixel; {@code all} recolours every pixel of that colour in the window. */
    private void fill(int x, int y, boolean all) {
        int width = width(), height = height();
        byte[] before = new byte[width * height];
        copyPixels(before);
        int from = before[y * width + x], to = color;
        if (from == to) return;
        byte[] after = before.clone();
        if (all) { for (int i = 0; i < after.length; i++) if (after[i] == from) after[i] = (byte) to; }
        else SpritePixels.fill(after, width, height, x, y, to);
        for (int i = 0; i < after.length; i++) if (after[i] != before[i]) paint(originX + i % width, originY + i / width, to);
    }

    /**
     * Colours one pixel of the level. A tile has one row of colours: an empty one takes the row of
     * the first colour on it, and one that is painted over entirely changes to the new colour's row.
     * Any other tile gets the nearest colour of its own.
     */
    private void paint(int worldX, int worldY, int value) { paint(worldX, worldY, value, true); }

    private void paint(int worldX, int worldY, int value, boolean mayChangeRow) {
        int tileX = worldX >> 3, tileY = worldY >> 3, key = key(tileX, tileY);
        Painted painted = own.get(key);
        if (painted == null) {
            Tile tile = tile(tileX, tileY);
            if (tile == null) { refusal = Refusal.NOTHING_THERE; return; }
            if (reach == Reach.EVERYWHERE && moving.get(tile.picture())) { refusal = Refusal.MOVING; return; }
            byte[] pixels = shared.get(tile.picture());
            boolean blank = pixels == null && GroundPlan.blank(pixels = picture(tile.picture()));
            if (reach == Reach.EVERYWHERE && !blank) {
                int index = nearest(value, tile.line());
                if (index >= 0) { shared.put(tile.picture(), pixels); pixels[at(tile, worldX, worldY)] = (byte) index; }
                return;
            }
            painted = new Painted(GroundPlan.turned(pixels, tile.across(), tile.down()), tile.line());
            own.put(key, painted);
        }
        if (painted.blank && painted.mask == 0 && value != 0) painted.line = value / COLORS;
        int at = (worldY & 7) * TILE + (worldX & 7), index = nearest(value, painted.line);
        painted.mask |= 1L << at;
        if (index >= 0) painted.pixels[at] = (byte) index;
        if (!mayChangeRow || value == 0 || value / COLORS == painted.line) return;
        for (int i = 0; i < painted.pixels.length; i++) if (painted.pixels[i] != 0 && (painted.mask >> i & 1) == 0) return;
        painted.line = value / COLORS;
        for (int i = 0; i < painted.pixels.length; i++) if (painted.pixels[i] != 0) painted.pixels[i] = (byte) (value % COLORS);
        painted.pixels[at] = (byte) (value % COLORS);
    }

    /** The colour of a row that looks most like {@code value}; -1 when a creator may use none of them. */
    private int nearest(int value, int line) {
        if (value % COLORS == 0) return 0;
        if (value / COLORS == line) return value % COLORS;
        int best = closest(value, line);
        if (best < 0) refusal = Refusal.COLORS;
        return best;
    }

    private int closest(int value, int line) {
        int wanted = rgb(value), best = -1, closest = Integer.MAX_VALUE;
        for (int index = 1; index < COLORS; index++) if (usable(line * COLORS + index)) {
            int off = distance(wanted, rgb(line * COLORS + index));
            if (off < closest) { closest = off; best = index; }
        }
        return best;
    }

    private static int distance(int a, int b) {
        int red = (a >> 16 & 255) - (b >> 16 & 255), green = (a >> 8 & 255) - (b >> 8 & 255), blue = (a & 255) - (b & 255);
        return 3 * red * red + 4 * green * green + 2 * blue * blue;
    }

    // ------------------------------------------------------------------ shaping

    private void pressShape(int x, int y, boolean shift) {
        boolean asShown = passable();
        choose(x, y);
        whole = !erasing && shaper == Shaper.PIECE;
        // A ready piece is of one kind, the one the switch shows; ground that is pulled keeps its own.
        passable = whole ? asShown : passable();
        drawing = drawsToo() && (erasing || shaper != Shaper.PICTURE);
        look = drawing ? GroundLook.near(this::value, this::solidBefore, originX + x, originY + y, levelHeight()) : null;
        if (erasing || shaper == Shaper.REMOVE || shaper == Shaper.PICTURE) { gesture = Gesture.CELLS; cell(x, y); }
        else if (shaper == Shaper.PIECE) { gesture = piece.brush() ? Gesture.CELLS : Gesture.PIECE; if (piece.brush()) cell(x, y); else pieces(x, y); }
        else { gesture = Gesture.LINE; grab(originX + x, originY + y); }
        touch();
    }

    /** One cell under a brush that goes cell by cell. */
    private void cell(int x, int y) {
        if (!inside(x, y)) return;
        int cellX = originX + x >> 4, cellY = originY + y >> 4;
        if (erasing || shaper == Shaper.REMOVE) shape(cellX, cellY, GroundProfile.EMPTY);
        else if (shaper == Shaper.PICTURE) shape(cellX, cellY, GroundProfile.around((px, py) -> value(cellX * CELL + px, cellY * CELL + py) != 0));
        else {
            shape(cellX, cellY, piece.cell(0, 0, across, down));
            met.remove(key(cellX, cellY));
            meet(cellX, cellY + 1, piece.cell(0, 0, across, down));
        }
        chosenX = cellX;
        chosenY = cellY;
        drawGround();
    }

    /** The top left cell of the ready piece for a pointer: it stands on the pointer's row, in the middle. */
    public int pieceColumn(int x) { return Math.floorDiv(x - piece.columns() * CELL / 2 + CELL / 2, CELL); }
    public int pieceRow(int y) { return Math.floorDiv(y, CELL) - piece.rows() + 1; }

    private void pieces(int x, int y) {
        int left = (originX >> 4) + pieceColumn(x), top = (originY >> 4) + pieceRow(y);
        for (int row = 0; row < piece.rows(); row++) for (int column = 0; column < piece.columns(); column++)
            shape(left + column, top + row, piece.cell(column, row, across, down));
        for (int column = 0; column < piece.columns(); column++) meet(left + column, top + piece.rows(), piece.cell(column, piece.rows() - 1, across, down));
        drawGround();
        choose(x, y);
    }

    /** Ground right below a ready piece rises to it, so that no gap and no old edge is left between them. */
    private void meet(int cellX, int cellY, GroundProfile above) {
        if (reach != Reach.HERE || spot(cellX, cellY) == null) return;
        var ground = shape(cellX, cellY);
        var risen = ground.risenTo(above);
        if (risen.equals(ground)) return;
        shape(cellX, cellY, risen);
        met.add(key(cellX, cellY));
    }

    private boolean solidBefore(int worldX, int worldY) { return worldX >= 0 && worldY >= 0 && before(worldX >> 4, worldY >> 4).solid(worldX & 15, worldY & 15); }

    /** Finds the surface to drag: the nearest one, solid below or above, or new ground in the air. */
    private void grab(int worldX, int worldY) {
        floor = true;
        reference = worldY;
        for (int off = 0; off <= GRAB; off++) for (int y : new int[] {worldY - off, worldY + off}) for (boolean below : new boolean[] {true, false})
            if (edge(worldX, y, below)) { floor = below; reference = y; return; }
    }

    /** Whether something solid begins, or with {@code below} false ends, exactly at a height. */
    private boolean edge(int worldX, int y, boolean below) {
        return y > 0 && y < levelHeight() && solidBefore(worldX, y) == below && solidBefore(worldX, y - 1) != below;
    }

    private void line(int x, int y, boolean straight) {
        if (straight) { columns.clear(); reference = originY + startY; grab(originX + startX, originY + startY); }
        SpritePixels.line(straight ? startX : lastX, straight ? startY : lastY, x, y, (px, py) -> {
            if (!inside(px, py)) return;
            int worldX = originX + px;
            Column column = columns.get(worldX);
            if (column == null) {
                int found = NONE;
                for (int off = 0; off <= 2 * GRAB && found == NONE; off++) {
                    if (edge(worldX, reference - off, floor)) found = reference - off;
                    else if (edge(worldX, reference + off, floor)) found = reference + off;
                }
                if (found != NONE) reference = found;
                column = new Column(found, 0);
            }
            columns.put(worldX, new Column(column.before(), originY + py));
        });
        ownShapes.clear();
        sharedShapes.clear();
        var cells = new HashMap<Integer, boolean[]>();
        columns.forEach((worldX, column) -> {
            int from = column.before(), to = column.after();
            if (from == NONE) from = floor ? (to >> 4) + 1 << 4 : to >> 4 << 4;
            // Between where the surface was and where it goes everything becomes solid, or everything clear.
            boolean solid = floor == to < from;
            for (int at = Math.min(from, to); at < Math.max(from, to); at++)
                cells.computeIfAbsent(key(worldX >> 4, at >> 4), cell -> mask(cell)) [(at & 15) * CELL + (worldX & 15)] = solid;
        });
        cells.forEach((cell, mask) -> shape(cell % 65536, cell / 65536, GroundShape.cell((px, py) -> mask[py * CELL + px])));
        drawGround();
        choose(x, y);
    }

    private boolean[] mask(int cell) {
        var now = before(cell % 65536, cell / 65536);
        boolean[] mask = new boolean[CELL * CELL];
        for (int i = 0; i < mask.length; i++) mask[i] = now.solid(i % CELL, i / CELL);
        return mask;
    }

    /** Gives one cell of the level its shape in the stroke under way. */
    private void shape(int cellX, int cellY, GroundProfile next) {
        Spot spot = spot(cellX, cellY);
        if (spot == null) return;
        if (reach == Reach.EVERYWHERE && !emptyChunk(spot.chunk())) sharedShapes.put(spot.chunk(), next.turned(spot.across(), spot.down()));
        else ownShapes.put(key(cellX, cellY), next);
    }

    /** Has the picture follow every shape of the stroke: what is no longer solid is cleared, and new ground looks like the ground nearby. */
    private void drawGround() {
        if (!drawing) return;
        own.clear();
        ownShapes.forEach((cell, next) -> eachChanged(cell, next, (worldX, top, before) -> {
            int lost = -1;
            for (int y = 0; y < CELL; y++) if (before.solid(worldX & 15, y) && !next.solid(worldX & 15, y)) {
                if (lost < 0) lost = top + y;
                clear(worldX, top + y);
            }
            // Blades of grass over a surface that is gone go with it; anything taller stands on its own.
            if (lost < 0 || solidBefore(worldX, lost - 1)) return;
            int blades = 0;
            while (blades <= GroundLook.ABOVE && blade(value(worldX, lost - 1 - blades))) blades++;
            if (blades <= GroundLook.ABOVE) for (int i = 1; i <= blades; i++) clear(worldX, lost - i);
        }));
        ownShapes.forEach((cell, next) -> eachChanged(cell, next, (worldX, top, before) -> {
            int x = worldX & 15, first = 0;
            while (first < CELL && !next.solid(x, first)) first++;
            if (first == CELL) return;
            // How far below the surface the column's first solid pixel is.
            int depth = 0;
            while (depth < GroundLook.DEEP && solid(worldX, top + first - 1 - depth)) depth++;
            int surface = top + first - depth, old = surface;
            while (old - surface <= RISE && !solidBefore(worldX, old)) old++;
            int band = look == null || old == surface || old - surface > RISE ? -1 : look.band();
            // The old surface disappears under the new ground, together with the grass on it.
            int until = band < 0 ? first + BLEND : old + band - top;
            if (band < 0) for (int y = 0; y <= CELL; y++) if (solidBefore(worldX, top + y) && !solidBefore(worldX, top + y - 1)) until = Math.max(until, y + BLEND);
            for (int y = first; (band < 0 && y < CELL || y < until) && solid(worldX, top + y); y++) {
                int below = depth + y - first;
                ground(worldX, top + y, band < 0 || below < band ? look == null ? color : look.at(worldX, below) : look.filling(worldX, top + y - old));
            }
            if (depth == 0 && look != null) for (int above = 1; above <= GroundLook.ABOVE; above++)
                if (value(worldX, top + first - above) == 0) ground(worldX, top + first - above, look.at(worldX, -above));
        }));
    }

    /** How far the drawing of new ground reaches into old, and how much higher than the old it can be and still run into it. */
    private static final int BLEND = 16, RISE = 128;

    private boolean blade(int value) { return look == null ? value != 0 : look.grass(value); }

    private interface EachColumn { void at(int worldX, int top, GroundProfile before); }

    private void eachChanged(int cell, GroundProfile next, EachColumn work) {
        int cellX = cell % 65536, cellY = cell / 65536;
        var before = before(cellX, cellY);
        for (int x = 0; x < CELL; x++) if (before.column(x) != next.column(x)) work.at(cellX * CELL + x, cellY * CELL, before);
    }

    private boolean solid(int worldX, int worldY) { return worldY >= 0 && worldY < levelHeight() && shape(worldX >> 4, worldY >> 4).solid(worldX & 15, worldY & 15); }

    private void clear(int worldX, int worldY) { if (value(worldX, worldY) != 0) paint(worldX, worldY, 0, false); }

    private void ground(int worldX, int worldY, int value) {
        // The games' own art may use colours that a creator's may not.
        if (value != 0 && !usable(value)) value = Math.max(0, value / COLORS * COLORS + closest(value, value / COLORS));
        if (value % COLORS != 0) paint(worldX, worldY, value, false);
    }

    // ------------------------------------------------------------------ finishing an edit

    private interface Work { void plan(GroundPlan plan); }

    private void commit() {
        if (own.isEmpty() && shared.isEmpty() && ownShapes.isEmpty() && sharedShapes.isEmpty()) return;
        run(plan -> {
            shared.forEach((index, pixels) -> { if (!java.util.Arrays.equals(plan.picture(index), pixels)) plan.picture(index, pixels); });
            sharedShapes.forEach((chunk, profile) -> plan.surface(chunk, surface(plan, profile, solidityOf(chunk), whole)));
            var places = new TreeMap<Cell, Map<Integer, GroundPlan.Piece>>();
            own.forEach((key, painted) -> {
                int tileX = key % 65536, tileY = key / 65536;
                Tile tile = tile(tileX, tileY);
                Spot spot = spot(tileX >> 1, tileY >> 1);
                byte[] pixels = GroundPlan.turned(painted.pixels, tile.across(), tile.down());
                if (tile.line() == painted.line && java.util.Arrays.equals(pixels, picture(tile.picture()))) return;
                var piece = places.computeIfAbsent(spot.cell(), cell -> new TreeMap<>()).computeIfAbsent(spot.at(), at -> new GroundPlan.Piece());
                piece.pictures[quarter(spot, tileX, tileY)] = pixels;
                piece.lines[quarter(spot, tileX, tileY)] = painted.line;
            });
            ownShapes.forEach((key, profile) -> {
                if (profile.equals(before(key % 65536, key / 65536))) return;
                Spot spot = spot(key % 65536, key / 65536);
                places.computeIfAbsent(spot.cell(), cell -> new TreeMap<>()).computeIfAbsent(spot.at(), at -> new GroundPlan.Piece())
                        .surface = surface(plan, profile.turned(spot.across(), spot.down()), solidity(spot), whole && !met.contains(key));
            });
            places.forEach(plan::here);
        });
    }

    private GroundPlan.Surface surface(GroundPlan plan, GroundProfile stored, int solidity, boolean anew) {
        return new GroundPlan.Surface(plan.shapeLike(stored, -1), stored.empty() ? 0 : solidity != 0 && !anew ? solidity : passable ? 1 : 3, tracks());
    }

    /** How solid the first solid place of a chunk is. */
    private int solidityOf(int chunk) {
        for (int block = 0; block < Math.min(256, level.getBlockCount()); block++) for (int word : level.getBlock(block).saveState())
            if ((word & GroundPlan.CHUNK) == chunk && (word >> 12 + 2 * track() & 3) != 0) return word >> 12 + 2 * track() & 3;
        return 0;
    }

    private void run(Work work) {
        var plan = new GroundPlan(level, new GroundPlan.Held(editor.heldBlocks(), editor.heldChunks(), editor.keptBlocks(), importedPictures, stage));
        try {
            work.plan(plan);
        } catch (GroundPlan.Full full) {
            refusal = full.refusal;
            clear();
            touch();
            return;
        }
        clear();
        touch();
        var change = plan.change();
        if (change.isEmpty()) return;
        editor.execute(new EditGroundCommand(level, change));
        changed();
        steps++;
        undone = 0;
    }

    /** Whether the tool in hand works on whole cells, so a cursor may step over the pixels between them. */
    public boolean byCell() { return mode == Mode.SHAPE && shaper != Shaper.LINE; }

    public boolean canUndo() { return steps > 0 || floating != null; }
    public boolean canRedo() { return undone > 0; }
    /** Takes back one edit made here; older ones belong to the level editor. */
    public void undo() {
        release();
        if (floating != null) { if (hole != null) back(); else { putAway(); clear(); } touch(); return; }
        if (steps > 0) { editor.undo(); steps--; undone++; changed(); }
    }
    public void redo() { settle(); if (undone > 0) { editor.redo(); undone--; steps++; changed(); } }
}
