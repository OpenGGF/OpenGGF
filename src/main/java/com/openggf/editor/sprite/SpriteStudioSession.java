package com.openggf.editor.sprite;

import com.openggf.level.objects.creation.CreationBehaviour;
import com.openggf.level.objects.creation.CreationDefinition;
import com.openggf.level.objects.creation.CreationDefinition.Animation;
import com.openggf.level.objects.creation.CreationDefinition.Frame;
import com.openggf.level.objects.creation.CreationDefinition.Hitbox;
import com.openggf.level.objects.creation.CreationDefinition.Loop;
import com.openggf.level.objects.creation.CreationDefinition.Role;
import com.openggf.level.objects.creation.CreationDefinition.Step;
import com.openggf.level.objects.creation.CreationLibrary;
import com.openggf.level.objects.creation.CreationPalette;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.IntFunction;
import java.util.stream.Collectors;

/**
 * Pixel editing for one open creation: tools, selection, frames, palettes and the studio's own
 * undo history. Pure state with no graphics or input dependency, so both front ends share it. Every
 * completed edit publishes a whole new {@link CreationLibrary}; previews never do.
 *
 * <p>Three things are previews: a stroke between {@link #press} and {@link #release}, a floating
 * piece until {@link #drop}, and everything between {@link #beginChange} and {@link #endChange}.
 */
public final class SpriteStudioSession implements SpriteStudioCanvas {
    public enum Tool { PENCIL, ERASER, FILL, LINE, RECTANGLE, ELLIPSE, SELECT, MOVE, PICK, REPLACE, HITBOX }
    public enum Mirror { NONE, HORIZONTAL, VERTICAL, BOTH }
    /** Why the last command did nothing, or not quite what was asked, for the front end to say in words. */
    public enum Refusal {
        FRAMES_FULL, LAST_FRAME, SPRITES_FULL, PIXELS_FULL, PALETTES_FULL, NOTHING_COPIED, GAME_ART, POSE_FIXED, POSE_MISSING, STEPS_FULL, LAST_STEP, NOT_POSSIBLE,
        /** The edit was made, but a new sprite had to share colours, or a picture took the closest ones there are. */
        COLORS_SHARED, COLORS_MATCHED,
        /** The piece came from a look, and the game's own part of it stayed there. */
        ONLY_DRAWN;

        /** Whether the edit was made all the same. */
        public boolean done() { return this == COLORS_SHARED || this == COLORS_MATCHED || this == ONLY_DRAWN; }
    }
    /** A rectangle of canvas pixels. A floating piece may hang over the edge. */
    public record Area(int x, int y, int width, int height) {
        public boolean contains(int px, int py) { return px >= x && py >= y && px < x + width && py < y + height; }
    }
    /** A copied or imported picture with the colours it was drawn in: one set of sixteen, or a level's four. The first of each set is clear. */
    public record Clip(int x, int y, int width, int height, byte[] pixels, int[] colors) {
        public Clip {
            if (width < 1 || height < 1 || pixels.length != width * height || colors.length < CreationPalette.SIZE || colors.length % CreationPalette.SIZE != 0)
                throw new IllegalArgumentException("A picture needs one pixel per cell and sets of sixteen colours");
            pixels = pixels.clone();
            colors = colors.clone();
        }
        @Override public byte[] pixels() { return pixels.clone(); }
        @Override public int[] colors() { return colors.clone(); }
        /** One pixel's colour as its number among {@link #colors}; 0 is clear. */
        public int pixel(int px, int py) { return pixels[py * width + px]; }
        public int color(int number) { return colors[number]; }
        public int sets() { return colors.length / CreationPalette.SIZE; }
    }

    public static final int MAX_BRUSH = 4;
    private static final int HISTORY = 200;

    private record Entry(CreationLibrary library, String creationId, int frame) { }
    private enum Gesture { NONE, DRAW, SHAPE, MARQUEE, CARRY, HITBOX }

    private final Consumer<CreationLibrary> publisher;
    /** The look being edited, or null. All its poses share one set of colours, and they may fill several libraries. */
    private final SpriteStudioLook look;
    private final IntFunction<int[]> levelColors;
    private final Deque<Entry> undo = new ArrayDeque<>();
    private final Deque<Entry> redo = new ArrayDeque<>();
    /** What the host has. */
    private CreationLibrary library;
    /** What the studio shows: the same, or the draft of a change in progress. */
    private CreationLibrary shown;
    private Entry changeStart;
    private String creationId;
    private int frame;
    private long revision;
    private Refusal refusal;

    private Tool tool = Tool.PENCIL;
    private Mirror mirror = Mirror.NONE;
    private int color = 1;
    private int brush = 1;
    private boolean filled;
    private boolean onionBefore, onionAfter;
    private Role role = Role.IDLE;

    private Gesture gesture = Gesture.NONE;
    /** Pixels of the stroke in progress; null when idle. */
    private byte[] stroke;
    private int startX, startY, lastX, lastY;
    /** The button is still down, but its edit is already made. */
    private boolean atOnce;
    private Hitbox hitboxPreview;
    private int hitboxEdges;

    private Area selection;
    /** The piece being carried, and the picture without it; {@code under} is null for a pasted piece. */
    private Clip floating;
    private int floatX, floatY, carryX, carryY;
    private byte[] under;
    private boolean dropOnRelease;
    /** Whether the piece in hand was picked up by this very press. */
    private boolean freshLift;
    private final SpriteStudioClipboard clipboard;
    /** The sprites that were sharing colours when the creator chose to change them all. */
    private Set<String> agreed = Set.of();

    public SpriteStudioSession(CreationLibrary library, Consumer<CreationLibrary> publisher) {
        this(library, publisher, line -> SpriteStudioPalettes.Preset.TOYBOX.words());
    }

    /** {@code levelColors} gives the sixteen Genesis colours of a level palette line 0..3. */
    public SpriteStudioSession(CreationLibrary library, Consumer<CreationLibrary> publisher, IntFunction<int[]> levelColors) {
        this(library, publisher, levelColors, null, new SpriteStudioClipboard());
    }

    /** Edits what the studio has open. */
    SpriteStudioSession(SpriteStudioSubject subject, IntFunction<int[]> levelColors, SpriteStudioClipboard clipboard) {
        this(subject.library(), subject::publish, levelColors, subject instanceof SpriteStudioLook look ? look : null, clipboard);
    }

    private SpriteStudioSession(CreationLibrary library, Consumer<CreationLibrary> publisher, IntFunction<int[]> levelColors, SpriteStudioLook look,
                                SpriteStudioClipboard clipboard) {
        this.clipboard = Objects.requireNonNull(clipboard, "clipboard");
        this.library = this.shown = Objects.requireNonNull(library, "library");
        this.publisher = Objects.requireNonNull(publisher, "publisher");
        this.levelColors = Objects.requireNonNull(levelColors, "levelColors");
        this.look = look;
        if (!library.creations().isEmpty()) creationId = library.creations().getFirst().id();
    }

    // ------------------------------------------------------------------ creations

    /** The library the host has now. */
    public CreationLibrary library() { return library; }

    /** The library on show, which includes a change still in progress. */
    public CreationLibrary shown() { return shown; }

    /** The open creation, or null when the library is empty. */
    public CreationDefinition creation() { return creationId == null ? null : shown.find(creationId); }

    /** Counts every visible change, so a front end knows when to redraw its pictures. */
    public long revision() { return revision; }

    /** The reason the last command was refused, once; null when it was not. */
    public Refusal consumeRefusal() {
        Refusal reason = refusal;
        refusal = null;
        return reason;
    }

    private boolean refuse(Refusal reason) { refusal = reason; return false; }

    boolean missingPose() { return refuse(Refusal.POSE_MISSING); }

    public void open(String id) {
        settle();
        if (shown.find(id) == null) throw new IllegalArgumentException("Unknown creation: " + id);
        creationId = id;
        frame = 0;
        role = Role.IDLE;
        clearSelection();
        touch();
    }

    public CreationDefinition create(String name, int width, int height, int palette, CreationBehaviour behaviour) {
        settle();
        return add(shown, CreationDefinition.blank(shown.freshId("sprite"), name, width, height, palette, behaviour));
    }

    /** A new sprite with its own colours, such as a ready-made set or an imported picture's. */
    public CreationDefinition create(String name, int width, int height, List<Frame> frames, CreationPalette colors,
                                     CreationBehaviour behaviour) {
        settle();
        var steps = new ArrayList<Step>();
        for (int i = 0; i < frames.size(); i++) steps.add(new Step(i, SpriteStudioAnimations.DEFAULT_DURATION));
        var drawn = new CreationDefinition(shown.freshId("sprite"), name, width, height, 0, frames,
                List.of(new Animation(Role.IDLE, Loop.LOOP, steps)), new Hitbox(0, 0, width, height), behaviour);
        return adopt(fitted(drawn), colors);
    }

    /** A local enemy, with an independently editable frame for each pose of the chosen source. */
    public CreationDefinition startFromGame(String name, com.openggf.game.GamePoses source, String sheet)
            throws java.io.IOException {
        var set = source.pictures(sheet);
        var steps = new ArrayList<Step>();
        var frames = new ArrayList<Frame>();
        for (int i = 0; i < set.frames().size(); i++) {
            frames.add(source.link(sheet, i));
            steps.add(new Step(i, SpriteStudioAnimations.DEFAULT_DURATION));
        }
        settle();
        var sprite = new CreationDefinition(shown.freshId(sheet), name, set.width(), set.height(), set.palette(),
                frames, List.of(new Animation(Role.IDLE, Loop.PING_PONG, steps)),
                new Hitbox(0, 0, set.width(), set.height()),
                SpriteStudioBehaviours.start(SpriteStudioBehaviours.Choice.FLY));
        return add(shown, fitted(sprite));
    }

    /** A new sprite copied from a template that uses {@code colors}. */
    public CreationDefinition create(CreationDefinition template, CreationPalette colors, String name,
                                     CreationBehaviour behaviour) {
        settle();
        return adopt(new CreationDefinition(shown.freshId(template.id()), name, template.width(), template.height(), 0,
                template.frames(), template.animations(), template.hitbox(), behaviour), colors);
    }

    /** A new sprite with a set of colours of its own while there is room for one; otherwise it shares one. */
    public CreationDefinition createWithOwnColors(CreationDefinition template, CreationPalette colors, String name) {
        settle();
        var created = new CreationDefinition(shown.freshId(template.id()), name, template.width(), template.height(), 0,
                template.frames(), template.animations(), template.hitbox(), template.behaviour());
        var library = withRoom(shown);
        if (library == null) {
            var shared = adopt(created, colors);
            if (shared != null && refusal == null) refuse(Refusal.COLORS_SHARED);
            return shared;
        }
        var palettes = new ArrayList<>(library.palettes());
        palettes.add(colors);
        return add(library.withPalettes(palettes), painted(created, CreationDefinition.CUSTOM_PALETTE + palettes.size() - 1, null));
    }

    private CreationDefinition adopt(CreationDefinition creation, CreationPalette colors) {
        Slot slot = slot(shown, colors);
        if (slot != null) return add(slot.library(), painted(creation, slot.palette(), null));
        if (creation.usesGameArt()) { refuse(Refusal.PALETTES_FULL); return null; }
        // With every palette in use, the picture keeps its look as closely as an existing one allows.
        int best = 0;
        long closest = Long.MAX_VALUE;
        for (int i = 0; i < shown.palettes().size(); i++) {
            long off = SpriteStudioPalettes.difference(creation, colors.colors(), shown.palettes().get(i).colors());
            if (off < closest) { closest = off; best = i; }
        }
        var added = add(shown, painted(creation, CreationDefinition.CUSTOM_PALETTE + best,
                SpriteStudioPalettes.closest(colors.colors(), shown.palettes().get(best).colors())));
        if (added != null) refuse(closest == 0 ? Refusal.COLORS_SHARED : Refusal.COLORS_MATCHED);
        return added;
    }

    private CreationDefinition add(CreationLibrary base, CreationDefinition created) {
        if (base.creations().size() >= CreationLibrary.MAX_CREATIONS) { refuse(Refusal.SPRITES_FULL); return null; }
        if (tiles(base) + tiles(created) > CreationLibrary.MAX_TILES) { refuse(Refusal.PIXELS_FULL); return null; }
        role = Role.IDLE;
        clearSelection();
        commit(base.with(created), created.id(), 0);
        return created;
    }

    /** Adds finished sprites, such as those in a shared file, as one step and opens {@code id}. */
    public void add(CreationLibrary merged, String id) {
        settle();
        role = Role.IDLE;
        clearSelection();
        commit(merged, Objects.requireNonNull(id), 0);
    }

    /** Says why these sprites cannot join the project's. */
    public void refuseRoomFor(CreationLibrary incoming) {
        refuse(shown.creations().size() + incoming.creations().size() > CreationLibrary.MAX_CREATIONS ? Refusal.SPRITES_FULL
                : tiles(shown) + tiles(incoming) > CreationLibrary.MAX_TILES ? Refusal.PIXELS_FULL : Refusal.PALETTES_FULL);
    }

    /**
     * Carries on from a library that changed outside the studio, such as sprites dropped on the window.
     * Undo goes back to how it was before; {@code sameStep} is for a host that completed the last edit.
     */
    public void follow(CreationLibrary changed, boolean sameStep) {
        if (changed == library) return;
        var before = new Entry(library, creationId, frame);
        boolean different = !changed.equals(library);
        gesture = Gesture.NONE;
        stroke = null;
        hitboxPreview = null;
        changeStart = null;
        if (different) clearSelection();
        library = changed;
        if (different && !sameStep) push(before);
        var open = creationId == null ? null : changed.find(creationId);
        String id = open != null ? creationId : changed.creations().isEmpty() ? null : changed.creations().getLast().id();
        show(changed, id, open == null ? 0 : Math.min(frame, open.frames().size() - 1));
    }

    public boolean duplicate(String name) {
        settle();
        var open = creation();
        if (open == null) return false;
        return add(shown, new CreationDefinition(shown.freshId(open.id()), name, open.width(), open.height(), open.palette(),
                open.frames(), open.animations(), open.hitbox(), open.behaviour())) != null;
    }

    /** Deletes the open creation and opens its neighbour. Sprites that threw, made or left it go on without it. */
    public void delete() {
        settle();
        if (creation() == null) return;
        int index = shown.creations().indexOf(creation());
        var next = shown.released(creationId).without(creationId);
        clearSelection();
        role = Role.IDLE;
        commit(next, next.isEmpty() || next.creations().isEmpty() ? null
                : next.creations().get(Math.min(index, next.creations().size() - 1)).id(), 0);
    }

    /** Carries on with a library made from this one, such as with a pose put back, as one step. */
    public void change(CreationLibrary next) {
        settle();
        clearSelection();
        commit(next, creationId, frame);
    }

    /** Replaces the open creation with an edited copy, such as a new name, hitbox or behaviour. */
    public void replace(CreationDefinition next) {
        settle();
        if (!next.id().equals(creationId)) throw new IllegalArgumentException("Only the open creation can be replaced");
        update(next, Math.min(frame, next.frames().size() - 1));
    }

    private void update(CreationDefinition next, int nextFrame) {
        if (!next.equals(creation())) commit(shown.with(next), creationId, nextFrame);
        else if (frame != nextFrame) { frame = nextFrame; touch(); }
    }

    public void rename(String name) {
        var open = creation();
        replace(new CreationDefinition(open.id(), name, open.width(), open.height(), open.palette(), open.frames(),
                open.animations(), open.hitbox(), open.behaviour()));
    }

    public void behaviour(CreationBehaviour behaviour) {
        var open = creation();
        if (behaviour instanceof CreationBehaviour.Talker next && open.behaviour() instanceof CreationBehaviour.Talker old
                && !next.message().equals(old.message())) behaviour = next.withActions(old.actions());
        replace(new CreationDefinition(open.id(), open.name(), open.width(), open.height(), open.palette(), open.frames(),
                open.animations(), open.hitbox(), behaviour));
    }

    // ------------------------------------------------------------------ settings

    @Override public int width() { return creation() == null ? 1 : creation().width(); }
    @Override public int height() { return creation() == null ? 1 : creation().height(); }
    @Override public Tool tool() { return tool; }

    /** Chooses a tool. Drawing tools put a carried piece down first, so nothing is lost or in the way. */
    @Override public void tool(Tool value) {
        Objects.requireNonNull(value);
        release();
        if (value != Tool.SELECT && value != Tool.MOVE && value != Tool.PICK) deselect();
        tool = value;
        touch();
    }

    public Mirror mirror() { return mirror; }
    public void mirror(Mirror value) { release(); mirror = Objects.requireNonNull(value); touch(); }
    public int color() { return color; }
    public void color(int value) {
        if (value < 0 || value >= CreationPalette.SIZE) throw new IllegalArgumentException("Colour must be 0..15");
        color = value;
    }
    @Override public int brush() { return brush; }
    @Override public void brush(int size) { brush = Math.clamp(size, 1, MAX_BRUSH); }
    /** Whether rectangles and ellipses are solid. */
    @Override public boolean filled() { return filled; }
    @Override public void filled(boolean value) { filled = value; }
    public boolean onionBefore() { return onionBefore; }
    public boolean onionAfter() { return onionAfter; }
    /** Shows the frames before and after faintly behind the picture. */
    public void onion(boolean before, boolean after) { onionBefore = before; onionAfter = after; touch(); }

    // ------------------------------------------------------------------ picture

    public int frame() { return frame; }
    public void frame(int value) {
        if (creation() == null || value < 0 || value >= creation().frames().size()) throw new IllegalArgumentException("Unknown frame");
        if (value == frame) return;
        settle();
        clearSelection();
        frame = value;
        touch();
    }

    /** What the canvas shows now, including a stroke or carried piece in progress. */
    public int pixel(int x, int y) {
        if (floating != null && x >= floatX && y >= floatY && x < floatX + floating.width() && y < floatY + floating.height()) {
            int value = floating.pixels[(y - floatY) * floating.width() + x - floatX];
            if (value != 0) return value;
        }
        int offset = y * creation().width() + x;
        return stroke != null ? stroke[offset] : under != null ? under[offset] : creation().frames().get(frame).pixel(offset);
    }

    /** As {@link #pixel} for the whole canvas; {@code target} holds at least width x height entries. */
    public void copyPixels(byte[] target) {
        var open = creation();
        byte[] base = stroke != null ? stroke : under;
        int length = open.width() * open.height();
        if (base != null) System.arraycopy(base, 0, target, 0, length);
        else {
            Frame shownFrame = open.frames().get(frame);
            for (int i = 0; i < length; i++) target[i] = (byte) shownFrame.pixel(i);
        }
        if (floating != null)
            SpritePixels.blit(floating.pixels, floating.width(), floating.height(), target, open.width(), open.height(), floatX, floatY, false);
    }

    /** The open picture as the front end shows it, for thumbnails and previews of an edit in progress. */
    public Frame picture() {
        if (stroke == null && floating == null) return creation().frames().get(frame);
        byte[] pixels = new byte[creation().width() * creation().height()];
        copyPixels(pixels);
        return creation().frames().get(frame).edited(pixels);
    }

    // ------------------------------------------------------------------ strokes

    @Override public boolean stroking() { return gesture != Gesture.NONE; }

    /** Starts a stroke. {@code secondary} is the right button: it erases with drawing tools and picks with the rest. */
    public void press(int x, int y, boolean secondary) { press(x, y, secondary, false); }

    /** {@code wide} is Shift: fill every matching pixel, or keep a replacement to this frame. */
    @Override public void press(int x, int y, boolean secondary, boolean wide) {
        release();
        if (creation() == null) return;
        startX = lastX = x;
        startY = lastY = y;
        var before = library;
        start(x, y, secondary, wide);
        atOnce = gesture == Gesture.NONE && library != before;
        touch();
    }

    private void start(int x, int y, boolean secondary, boolean wide) {
        switch (tool) {
            case PENCIL, ERASER -> {
                if (tool == Tool.ERASER && secondary) { pick(x, y); return; }
                begin(Gesture.DRAW);
                stamp(x, y, value(secondary));
            }
            case LINE, RECTANGLE, ELLIPSE -> { begin(Gesture.SHAPE); shape(x, y, secondary, false); }
            case FILL -> {
                if (secondary || !inside(x, y)) { pick(x, y); return; }
                begin(Gesture.DRAW);
                if (wide) recolour(stroke, pixel(x, y));
                else mirrored(x, y, (px, py) -> SpritePixels.fill(stroke, creation().width(), creation().height(), px, py, color));
                release();
            }
            case REPLACE -> {
                if (secondary || !inside(x, y)) { pick(x, y); return; }
                replaceColor(pixel(x, y), color, !wide);
            }
            case PICK -> { pick(x, y); gesture = Gesture.DRAW; }
            case SELECT -> {
                if (secondary) { pick(x, y); return; }
                if (carriedArea() != null && carriedArea().contains(x, y)) carry();
                else { deselect(); gesture = Gesture.MARQUEE; }
            }
            case MOVE -> {
                if (secondary) { pick(x, y); return; }
                carry();
            }
            case HITBOX -> { if (!secondary) pressHitbox(x, y); }
        }
    }

    public void drag(int x, int y, boolean secondary) { drag(x, y, secondary, false); }

    /** {@code constrain} is Shift: straight lines, even boxes and movement along one axis. */
    @Override public void drag(int x, int y, boolean secondary, boolean constrain) {
        if (gesture == Gesture.NONE) return;
        switch (gesture) {
            case DRAW -> {
                if (stroke == null) pick(x, y);
                else SpritePixels.line(lastX, lastY, x, y, (px, py) -> stamp(px, py, value(secondary)));
            }
            case SHAPE -> shape(x, y, secondary, constrain);
            case MARQUEE -> {
                int left = Math.clamp(Math.min(startX, x), 0, creation().width() - 1), right = Math.clamp(Math.max(startX, x), 0, creation().width() - 1);
                int top = Math.clamp(Math.min(startY, y), 0, creation().height() - 1), bottom = Math.clamp(Math.max(startY, y), 0, creation().height() - 1);
                selection = new Area(left, top, right - left + 1, bottom - top + 1);
            }
            case CARRY -> {
                int dx = x - startX, dy = y - startY;
                if (constrain) { if (Math.abs(dx) >= Math.abs(dy)) dy = 0; else dx = 0; }
                floatX = carryX + dx;
                floatY = carryY + dy;
            }
            case HITBOX -> dragHitbox(x, y);
            case NONE -> { }
        }
        lastX = x;
        lastY = y;
        touch();
    }

    /** Finishes the stroke in progress as one edit. */
    @Override public void release() {
        atOnce = false;
        Gesture finished = gesture;
        gesture = Gesture.NONE;
        switch (finished) {
            case DRAW, SHAPE -> {
                if (stroke == null) return;
                byte[] pixels = stroke;
                stroke = null;
                paint(pixels);
            }
            case MARQUEE -> { if (startX == lastX && startY == lastY) selection = null; touch(); }
            case CARRY -> {
                // A click that moves nothing leaves the picture and the selection as they were.
                if (dropOnRelease || freshLift && floatX == carryX && floatY == carryY) {
                    drop();
                    if (dropOnRelease) selection = null;
                }
                dropOnRelease = false;
                touch();
            }
            case HITBOX -> {
                Hitbox next = hitboxPreview;
                hitboxPreview = null;
                if (next != null) hitbox(next);
                touch();
            }
            case NONE -> { }
        }
    }

    @Override public void cancel() { if (atOnce) undo(); else if (stroking()) cancelStroke(); }

    /** Abandons the stroke in progress and shows the picture as it was. */
    public void cancelStroke() {
        if (gesture == Gesture.CARRY) {
            floatX = carryX;
            floatY = carryY;
            Area picked = dropOnRelease || !freshLift ? null : carriedArea();
            if (dropOnRelease || freshLift) { discard(); selection = picked; }
            dropOnRelease = false;
        }
        if (gesture == Gesture.MARQUEE) selection = null;
        gesture = Gesture.NONE;
        stroke = null;
        hitboxPreview = null;
        touch();
    }

    private void begin(Gesture kind) {
        drop();
        gesture = kind;
        stroke = creation().frames().get(frame).pixels();
    }

    /** A linked image stays anchored. Pasted drawings can move freely above it. */
    private boolean fixedPose() {
        if (floating != null || creation().frames().get(frame).reference() == null) return false;
        refuse(Refusal.POSE_FIXED);
        return true;
    }

    private void carry() {
        if (fixedPose()) return;
        dropOnRelease = tool == Tool.MOVE && carriedArea() == null;
        if (dropOnRelease) selection = whole();
        freshLift = floating == null;
        lift();
        gesture = Gesture.CARRY;
        carryX = floatX;
        carryY = floatY;
    }

    private int value(boolean secondary) { return secondary || tool == Tool.ERASER ? 0 : color; }

    private void shape(int x, int y, boolean secondary, boolean constrain) {
        int dx = x - startX, dy = y - startY;
        if (constrain) {
            int size = Math.max(Math.abs(dx), Math.abs(dy));
            if (tool == Tool.LINE) {
                // Snap to the nearest of eight directions.
                if (Math.abs(dx) > 2 * Math.abs(dy)) dy = 0;
                else if (Math.abs(dy) > 2 * Math.abs(dx)) dx = 0;
                else { dx = dx < 0 ? -size : size; dy = dy < 0 ? -size : size; }
            } else { dx = dx < 0 ? -size : size; dy = dy < 0 ? -size : size; }
        }
        stroke = creation().frames().get(frame).pixels();
        int value = value(secondary), toX = startX + dx, toY = startY + dy;
        SpritePixels.Plot plot = (px, py) -> stamp(px, py, value);
        switch (tool) {
            case LINE -> SpritePixels.line(startX, startY, toX, toY, plot);
            case RECTANGLE -> SpritePixels.rectangle(startX, startY, toX, toY, filled, filled ? (px, py) -> dot(px, py, value) : plot);
            default -> SpritePixels.ellipse(startX, startY, toX, toY, filled, filled ? (px, py) -> dot(px, py, value) : plot);
        }
    }

    private void stamp(int x, int y, int value) {
        int from = -(brush - 1) / 2;
        for (int dy = 0; dy < brush; dy++) for (int dx = 0; dx < brush; dx++) dot(x + from + dx, y + from + dy, value);
    }

    private void dot(int x, int y, int value) {
        mirrored(x, y, (px, py) -> { if (inside(px, py)) stroke[py * creation().width() + px] = (byte) value; });
    }

    private void mirrored(int x, int y, SpritePixels.Plot plot) {
        int right = creation().width() - 1 - x, below = creation().height() - 1 - y;
        plot.at(x, y);
        if (mirror == Mirror.HORIZONTAL || mirror == Mirror.BOTH) plot.at(right, y);
        if (mirror == Mirror.VERTICAL || mirror == Mirror.BOTH) plot.at(x, below);
        if (mirror == Mirror.BOTH) plot.at(right, below);
    }

    /** Takes the colour under a pixel. */
    @Override public void pick(int x, int y) { if (creation() != null && inside(x, y)) color = pixel(x, y); }

    /** Changes one colour into another in this frame, or in every frame of the sprite. */
    public void replaceColor(int from, int to, boolean everyFrame) {
        settle();
        if (from == to) return;
        int[] table = new int[CreationPalette.SIZE];
        for (int i = 0; i < table.length; i++) table[i] = i == from ? to : i;
        var frames = new ArrayList<>(creation().frames());
        for (int i = 0; i < frames.size(); i++)
            if (everyFrame || i == frame) frames.set(i, frames.get(i).edited(SpritePixels.mapped(frames.get(i).pixels(), table)));
        replace(SpriteStudioAnimations.with(creation(), frames, creation().animations()));
    }

    private void recolour(byte[] pixels, int from) {
        for (int i = 0; i < pixels.length; i++) if (pixels[i] == from) pixels[i] = (byte) color;
    }

    /** Publishes new pixels for the open frame. */
    private void paint(byte[] pixels) {
        var frames = new ArrayList<>(creation().frames());
        frames.set(frame, frames.get(frame).edited(pixels));
        update(SpriteStudioAnimations.with(creation(), frames, creation().animations()), frame);
        touch();
    }

    // ------------------------------------------------------------------ selection

    /** The marked area, or the carried piece's; null when nothing is selected. */
    @Override public Area carriedArea() {
        return floating != null ? new Area(floatX, floatY, floating.width(), floating.height()) : selection;
    }

    /** Whether a piece is being carried above the picture. */
    @Override public boolean floating() { return floating != null; }

    private Area whole() { return new Area(0, 0, creation().width(), creation().height()); }

    public boolean linkedFrame() {
        return creation() != null && creation().frames().get(frame).reference() != null;
    }

    /** Keep the creator's animation order, hitbox, behaviour, palette and independent drawings. */
    public CreationDefinition restoredPoses(boolean all) {
        var open = creation();
        var frames = new ArrayList<>(open.frames());
        for (int i = 0; i < frames.size(); i++) {
            if (all || frame == i) frames.set(i, frames.get(i).restored());
        }
        return SpriteStudioAnimations.with(open, frames, open.animations());
    }

    public boolean changedPose(boolean all) {
        if (creation() == null) return false;
        var frames = creation().frames();
        for (int i = 0; i < frames.size(); i++) {
            var link = frames.get(i).reference();
            if ((all || frame == i) && link != null && !link.changes().isEmpty()) return true;
        }
        return false;
    }

    public void selectAll() {
        settle();
        if (creation() == null) return;
        selection = whole();
        if (tool != Tool.SELECT && tool != Tool.MOVE) tool = Tool.SELECT;
        touch();
    }

    private void clearSelection() { selection = null; floating = null; under = null; }

    /** Puts a carried piece down and clears the selection. */
    @Override public void deselect() { drop(); selection = null; touch(); }

    private void lift() {
        if (floating != null || selection == null) return;
        byte[] pixels = creation().frames().get(frame).pixels();
        floating = new Clip(selection.x(), selection.y(), selection.width(), selection.height(),
                SpritePixels.crop(pixels, creation().width(), selection.x(), selection.y(), selection.width(), selection.height()), colors());
        clear(pixels, selection);
        under = pixels;
        floatX = selection.x();
        floatY = selection.y();
        selection = null;
    }

    private void clear(byte[] pixels, Area area) {
        for (int y = area.y(); y < area.y() + area.height(); y++)
            Arrays.fill(pixels, y * creation().width() + area.x(), y * creation().width() + area.x() + area.width(), (byte) 0);
    }

    /** Puts the carried piece down where it is, as one edit; the area stays selected. */
    public void drop() {
        if (floating == null) return;
        var open = creation();
        byte[] pixels = new byte[open.width() * open.height()];
        copyPixels(pixels);
        Area area = carriedArea();
        clearSelection();
        int left = Math.max(0, area.x()), top = Math.max(0, area.y());
        int right = Math.min(open.width(), area.x() + area.width()), bottom = Math.min(open.height(), area.y() + area.height());
        if (right > left && bottom > top) selection = new Area(left, top, right - left, bottom - top);
        paint(pixels);
    }

    private void discard() { clearSelection(); touch(); }

    /** Copies the selection, or the whole picture. */
    @Override public boolean copy() {
        if (creation() == null) return false;
        release();
        // Only a pose that is whole can be told from the game's own.
        if (look != null) drop();
        if (floating != null) { clipboard.clip(new Clip(floatX, floatY, floating.width(), floating.height(), floating.pixels, colors())); return true; }
        Area area = selection == null ? whole() : selection;
        if (look == null && linkedFrame()) {
            var picture = creation().frames().get(frame).authored();
            byte[] ink = SpritePixels.crop(picture.pixels(), creation().width(), area.x(), area.y(), area.width(), area.height());
            boolean empty = true;
            for (byte value : ink) if (value != 0) { empty = false; break; }
            if (empty) return refuse(Refusal.GAME_ART);
            clipboard.clip(new Clip(area.x(), area.y(), area.width(), area.height(), ink, colors()));
            refuse(Refusal.ONLY_DRAWN);
            return true;
        }
        var clip = new Clip(area.x(), area.y(), area.width(), area.height(), crop(creation(), area), colors());
        if (look != null) clipboard.clip(clip, crop(look.original(creationId), area), look.key());
        else clipboard.clip(clip);
        return true;
    }

    private byte[] crop(CreationDefinition from, Area area) {
        return SpritePixels.crop(from.frames().get(frame).pixels(), from.width(), area.x(), area.y(), area.width(), area.height());
    }

    @Override public boolean cut() { if (!copy()) return false; erase(); return true; }

    public boolean canPaste() { return clipboard.clip(lookKey()) != null; }

    public boolean paste() {
        Clip clip = clipboard.clip(lookKey());
        if (clip == null) return refuse(clipboard.empty() ? Refusal.NOTHING_COPIED : Refusal.GAME_ART);
        if (!paste(clip)) return false;
        if (clipboard.trimmed(lookKey())) refuse(Refusal.ONLY_DRAWN);
        return true;
    }

    private String lookKey() { return look == null ? null : look.key(); }

    /** Floats a picture above the canvas, in this sprite's closest colours, until it is dropped; says so when some are not the same. */
    public boolean paste(Clip clip) {
        if (creation() == null) return false;
        settle();
        int[] mine = colors();
        byte[] pixels = clip.pixels();
        if (!Arrays.equals(clip.colors, mine)) {
            pixels = SpritePixels.mapped(clip.pixels, SpriteStudioPalettes.closest(clip.colors, mine));
            for (int i = 0; i < pixels.length; i++) if (pixels[i] != 0 && mine[pixels[i]] != clip.colors[clip.pixels[i]]) { refuse(Refusal.COLORS_MATCHED); break; }
        }
        clearSelection();
        tool = Tool.SELECT;
        floating = new Clip(clip.x(), clip.y(), clip.width(), clip.height(), pixels, mine);
        boolean fits = clip.x() >= 0 && clip.y() >= 0 && clip.x() + clip.width() <= creation().width()
                && clip.y() + clip.height() <= creation().height();
        floatX = fits ? clip.x() : (creation().width() - clip.width()) / 2;
        floatY = fits ? clip.y() : (creation().height() - clip.height()) / 2;
        touch();
        return true;
    }

    /** Clears the carried piece, the selected pixels, or the whole picture. */
    @Override public void erase() {
        if (creation() == null) return;
        release();
        byte[] pixels = under != null ? under : creation().frames().get(frame).pixels();
        if (floating == null) clear(pixels, selection == null ? whole() : selection);
        Area kept = floating == null ? selection : null;
        clearSelection();
        selection = kept;
        paint(pixels);
    }

    /** Mirrors the carried piece, the selected pixels or the whole picture. */
    public void flip(boolean horizontal) {
        if (creation() == null || fixedPose()) return;
        release();
        if (floating != null) {
            floating = new Clip(floating.x(), floating.y(), floating.width(), floating.height(),
                    SpritePixels.flip(floating.pixels, floating.width(), floating.height(), horizontal), floating.colors);
            touch();
            return;
        }
        Area area = selection == null ? whole() : selection;
        turned(area, SpritePixels.flip(SpritePixels.crop(creation().frames().get(frame).pixels(), creation().width(),
                area.x(), area.y(), area.width(), area.height()), area.width(), area.height(), horizontal));
    }

    /** Turns the carried piece, the selected pixels or the whole picture a quarter clockwise. */
    public void rotate() {
        if (creation() == null || fixedPose()) return;
        release();
        Area area = floating != null ? carriedArea() : selection == null ? whole() : selection;
        if (floating == null && area.width() == area.height()) {
            turned(area, SpritePixels.rotate(SpritePixels.crop(creation().frames().get(frame).pixels(), creation().width(),
                    area.x(), area.y(), area.width(), area.height()), area.width(), area.height()));
            return;
        }
        // A turned oblong may not fit, so it stays in hand until the creator puts it down.
        if (floating == null) { selection = area; lift(); }
        int width = floating.width(), height = floating.height();
        floating = new Clip(floating.x(), floating.y(), height, width, SpritePixels.rotate(floating.pixels, width, height), floating.colors);
        floatX += Math.floorDiv(width - height, 2);
        floatY += Math.floorDiv(height - width, 2);
        if (tool != Tool.MOVE) tool = Tool.SELECT;
        touch();
    }

    private void turned(Area area, byte[] piece) {
        byte[] pixels = creation().frames().get(frame).pixels();
        SpritePixels.blit(piece, area.width(), area.height(), pixels, creation().width(), creation().height(), area.x(), area.y(), true);
        paint(pixels);
    }

    /** Moves the carried piece or selection, or the whole picture when nothing is selected. */
    @Override public void nudge(int dx, int dy) {
        if (creation() == null || fixedPose()) return;
        release();
        boolean everything = carriedArea() == null;
        if (everything) selection = whole();
        lift();
        floatX += dx;
        floatY += dy;
        if (everything) { drop(); selection = null; }
        touch();
    }

    // ------------------------------------------------------------------ canvas size

    /** Resizes every frame. Anchors are -1, 0 or 1: which edge of the picture stays where it is. */
    public boolean resize(int width, int height, int anchorX, int anchorY) {
        settle();
        if (creation().usesGameArt()) return refuse(Refusal.POSE_FIXED);
        clearSelection();
        var open = creation();
        long tiles = tiles(shown) - tiles(open) + (long) open.frames().size() * (width / 8) * (height / 8);
        if (tiles > CreationLibrary.MAX_TILES) return refuse(Refusal.PIXELS_FULL);
        int dx = shift(width - open.width(), anchorX), dy = shift(height - open.height(), anchorY);
        var frames = new ArrayList<Frame>();
        for (Frame old : open.frames()) {
            byte[] pixels = new byte[width * height];
            SpritePixels.blit(old.pixels(), open.width(), open.height(), pixels, width, height, dx, dy, true);
            frames.add(new Frame(pixels));
        }
        Hitbox box = open.hitbox();
        boolean full = box.equals(new Hitbox(0, 0, open.width(), open.height()));
        replace(new CreationDefinition(open.id(), open.name(), width, height, open.palette(), frames, open.animations(),
                full ? new Hitbox(0, 0, width, height) : clipped(box.x() + dx, box.y() + dy, box.x() + dx + box.width() - 1,
                        box.y() + dy + box.height() - 1, width, height), open.behaviour()));
        return true;
    }

    private static int shift(int growth, int anchor) {
        return anchor < 0 ? 0 : anchor > 0 ? growth : Math.floorDiv(growth, 2);
    }

    // ------------------------------------------------------------------ hitbox

    /** The touch area, including one being dragged. */
    public Hitbox hitbox() { return hitboxPreview != null ? hitboxPreview : creation().hitbox(); }

    public void hitbox(Hitbox box) {
        var open = creation();
        update(new CreationDefinition(open.id(), open.name(), open.width(), open.height(), open.palette(), open.frames(),
                open.animations(), box, open.behaviour()), frame);
    }

    /** Wraps the touch area around what is drawn in any frame. */
    public void fitHitbox() {
        settle();
        replace(fitted(creation()));
    }

    private static CreationDefinition fitted(CreationDefinition open) {
        int left = Integer.MAX_VALUE, top = Integer.MAX_VALUE, right = -1, bottom = -1;
        for (Frame picture : open.frames()) {
            int[] bounds = SpritePixels.bounds(picture.pixels(), open.width());
            if (bounds == null) continue;
            left = Math.min(left, bounds[0]);
            top = Math.min(top, bounds[1]);
            right = Math.max(right, bounds[2]);
            bottom = Math.max(bottom, bounds[3]);
        }
        Hitbox box = right < 0 ? new Hitbox(0, 0, open.width(), open.height())
                : new Hitbox(left, top, right - left + 1, bottom - top + 1);
        return new CreationDefinition(open.id(), open.name(), open.width(), open.height(), open.palette(), open.frames(),
                open.animations(), box, open.behaviour());
    }

    private static Hitbox clipped(int left, int top, int right, int bottom, int width, int height) {
        int x0 = Math.clamp(Math.min(left, right), 0, width - 1), x1 = Math.clamp(Math.max(left, right), 0, width - 1);
        int y0 = Math.clamp(Math.min(top, bottom), 0, height - 1), y1 = Math.clamp(Math.max(top, bottom), 0, height - 1);
        return new Hitbox(x0, y0, x1 - x0 + 1, y1 - y0 + 1);
    }

    /** An edge drags that edge, the inside moves the box and anywhere else starts a new one. */
    private void pressHitbox(int x, int y) {
        Hitbox box = creation().hitbox();
        int right = box.x() + box.width() - 1, bottom = box.y() + box.height() - 1;
        gesture = Gesture.HITBOX;
        hitboxEdges = 0;
        if (x >= box.x() && x <= right && y >= box.y() && y <= bottom) {
            if (box.width() > 2) hitboxEdges |= x == box.x() ? 1 : x == right ? 2 : 0;
            if (box.height() > 2) hitboxEdges |= y == box.y() ? 4 : y == bottom ? 8 : 0;
            if (hitboxEdges == 0) hitboxEdges = 16;
        }
        hitboxPreview = hitboxEdges == 0 ? clipped(x, y, x, y, creation().width(), creation().height()) : box;
    }

    private void dragHitbox(int x, int y) {
        Hitbox box = creation().hitbox();
        int width = creation().width(), height = creation().height();
        int left = box.x(), top = box.y(), right = left + box.width() - 1, bottom = top + box.height() - 1;
        if (hitboxEdges == 16) {
            int dx = Math.clamp(x - startX, -left, width - 1 - right), dy = Math.clamp(y - startY, -top, height - 1 - bottom);
            hitboxPreview = new Hitbox(left + dx, top + dy, box.width(), box.height());
        } else if (hitboxEdges == 0) hitboxPreview = clipped(startX, startY, x, y, width, height);
        else {
            if ((hitboxEdges & 1) != 0) left = Math.min(x, right);
            if ((hitboxEdges & 2) != 0) right = Math.max(x, left);
            if ((hitboxEdges & 4) != 0) top = Math.min(y, bottom);
            if ((hitboxEdges & 8) != 0) bottom = Math.max(y, top);
            hitboxPreview = clipped(left, top, right, bottom, width, height);
        }
    }

    // ------------------------------------------------------------------ frames and animation

    /** Adds a frame after the open one, blank or a copy of it, and opens it. */
    public boolean addFrame(boolean copy) {
        settle();
        var open = creation();
        return insertFrame(copy ? open.frames().get(frame) : new Frame(new byte[open.width() * open.height()]));
    }

    /** Adds a finished picture after the open frame, such as one from an imported sheet. */
    public boolean insertFrame(Frame picture) {
        settle();
        var open = creation();
        if (open.frames().size() >= CreationDefinition.MAX_FRAMES) return refuse(Refusal.FRAMES_FULL);
        if (tiles(shown) + (open.width() / 8) * (open.height() / 8) > CreationLibrary.MAX_TILES) return refuse(Refusal.PIXELS_FULL);
        clearSelection();
        update(SpriteStudioAnimations.insert(open, frame + 1, picture, role), frame + 1);
        return true;
    }

    public boolean deleteFrame() {
        settle();
        var open = creation();
        if (open.frames().size() == 1) return refuse(Refusal.LAST_FRAME);
        clearSelection();
        update(SpriteStudioAnimations.remove(open, frame), Math.min(frame, open.frames().size() - 2));
        return true;
    }

    /** Moves a frame along the filmstrip and keeps it open. */
    public void moveFrame(int from, int to) {
        settle();
        int count = creation().frames().size();
        if (from < 0 || from >= count) throw new IllegalArgumentException("Unknown frame");
        to = Math.clamp(to, 0, count - 1);
        if (from == to) return;
        clearSelection();
        update(SpriteStudioAnimations.move(creation(), from, to), to);
    }

    /** The animation the creator is looking at. */
    public Role role() { return role; }
    public void role(Role value) { role = Objects.requireNonNull(value); touch(); }

    /** What plays for the chosen role; a role without its own animation shows idle. */
    public Animation animation() { return creation().animation(role); }

    public boolean hasAnimation(Role value) { return SpriteStudioAnimations.own(creation(), value) != null; }

    /** Gives the chosen role its own animation, starting from the open frame. */
    public void addAnimation() {
        if (hasAnimation(role)) return;
        replace(SpriteStudioAnimations.withAnimation(creation(), new Animation(role,
                role == Role.IDLE || role == Role.MOVE ? Loop.LOOP : Loop.ONCE,
                List.of(new Step(frame, animation().steps().getFirst().duration())))));
    }

    /** Goes back to showing idle for the chosen role. */
    public void removeAnimation() {
        if (role == Role.IDLE || !hasAnimation(role)) return;
        replace(SpriteStudioAnimations.with(creation(), creation().frames(),
                creation().animations().stream().filter(animation -> animation.role() != role).toList()));
    }

    public void loop(Loop loop) {
        replace(SpriteStudioAnimations.withAnimation(creation(), new Animation(animation().role(), loop, animation().steps())));
    }

    /** Shows the open frame again at the end of the animation. */
    public boolean addStep() {
        if (animation().steps().size() >= CreationDefinition.MAX_STEPS) return refuse(Refusal.STEPS_FULL);
        steps(steps -> { steps.add(new Step(frame, steps.getLast().duration())); return steps; });
        return true;
    }

    public boolean removeStep(int index) {
        if (animation().steps().size() == 1) return refuse(Refusal.LAST_STEP);
        steps(steps -> { steps.remove(index); return steps; });
        return true;
    }

    public void moveStep(int from, int to) {
        steps(steps -> { steps.add(Math.clamp(to, 0, steps.size() - 1), steps.remove(from)); return steps; });
    }

    /** How long one step shows, in sixtieths of a second. */
    public void duration(int index, int duration) {
        steps(steps -> { steps.set(index, new Step(steps.get(index).frame(), Math.clamp(duration, 1, 600))); return steps; });
    }

    /** Gives every step of the animation the same time. */
    public void speed(int duration) {
        steps(steps -> { steps.replaceAll(step -> new Step(step.frame(), Math.clamp(duration, 1, 600))); return steps; });
    }

    private void steps(java.util.function.UnaryOperator<List<Step>> edit) {
        replace(SpriteStudioAnimations.withAnimation(creation(), SpriteStudioAnimations.steps(animation(), edit)));
    }

    // ------------------------------------------------------------------ colours

    private record Slot(CreationLibrary library, int palette) { }

    /** The sixteen Genesis colours this sprite is drawn in; entry 0 is clear. */
    public int[] colors() { return colors(creation().palette()); }

    public int[] colors(int palette) {
        if (palette >= CreationDefinition.CUSTOM_PALETTE)
            return shown.palettes().get(palette - CreationDefinition.CUSTOM_PALETTE).colors();
        int[] words = levelColors.apply(palette).clone();
        words[0] = 0;
        return words;
    }

    /** The sprite's own palette, or null while it uses a level line. */
    public CreationPalette ownPalette() {
        return creation().usesCustomPalette() ? shown.palettes().get(creation().palette() - CreationDefinition.CUSTOM_PALETTE) : null;
    }

    /**
     * The other sprites that would change with the open one's colours, for a front end to ask about first; empty when there
     * are none or the creator has agreed to change them all. The poses of a look always share theirs.
     */
    public List<CreationDefinition> sharers() {
        if (look != null || !creation().usesCustomPalette()) return List.of();
        var users = shown.creations().stream().filter(user -> user.palette() == creation().palette()).toList();
        return users.stream().allMatch(user -> agreed.contains(user.id())) ? List.of() : users.stream().filter(user -> user != creation()).toList();
    }

    /** The creator wants the sprites that share these colours to change together from now on. */
    public void changeTogether() {
        int palette = creation().palette();
        agreed = shown.creations().stream().filter(user -> user.palette() == palette).map(CreationDefinition::id).collect(Collectors.toUnmodifiableSet());
    }

    /** Whether the sprite could take a set of colours of its own. */
    public boolean canSeparate() { return withRoom(shown) != null; }

    /** Gives the sprite its own copy of its colours, called {@code name}, and changes that one, all as one step. */
    public void changeSeparately(String name, Runnable edit) {
        beginChange();
        if (separatePalette(name)) edit.run();
        endChange();
    }

    /** The library with a free palette, for which unused ones may have to go; null when every one is in use. */
    private static CreationLibrary withRoom(CreationLibrary library) {
        if (library.palettes().size() >= CreationLibrary.MAX_PALETTES) library = pruned(library);
        return library.palettes().size() >= CreationLibrary.MAX_PALETTES ? null : library;
    }

    /** How many sprites share the open sprite's own palette. */
    public int paletteUsers() {
        return (int) shown.creations().stream().filter(creation -> creation.palette() == creation().palette()).count();
    }

    /** Draws the sprite in another palette, optionally moving each pixel to its closest colour there. */
    public void usePalette(int palette, boolean keepClose) {
        settle();
        if (palette == creation().palette()) return;
        replace(painted(creation(), palette, keepClose ? SpriteStudioPalettes.closest(colors(), colors(palette)) : null));
    }

    /** Draws the sprite in a colour set, which becomes one of the project's palettes. */
    public boolean usePalette(CreationPalette colors, boolean keepClose) {
        settle();
        Slot slot = slot(shown, colors);
        if (slot == null) return refuse(Refusal.PALETTES_FULL);
        var next = painted(creation(), slot.palette(), keepClose ? SpriteStudioPalettes.closest(colors(), colors.colors()) : null);
        if (slot.library() != shown || !next.equals(creation())) commit(slot.library().with(next), creationId, frame);
        return true;
    }

    /** Gives the sprite its own copy of its colours, so changing them affects no other sprite. */
    public boolean separatePalette(String name) {
        settle();
        var library = withRoom(shown);
        if (library == null) return refuse(Refusal.PALETTES_FULL);
        var palettes = new ArrayList<>(library.palettes());
        palettes.add(new CreationPalette(name, colors()));
        int own = CreationDefinition.CUSTOM_PALETTE + palettes.size() - 1;
        commit(look != null ? new CreationLibrary(palettes, library.creations().stream().map(each -> painted(each, own, null)).toList())
                : library.withPalettes(palettes).with(painted(library.find(creationId), own, null)), creationId, frame);
        return true;
    }

    /**
     * Changes one colour. A level line belongs to the level, so the sprite first takes its own copy
     * called {@code name}.
     */
    public boolean editColor(int index, int word, String name) {
        int[] words = colors();
        words[index] = word;
        return editColors(words, name);
    }

    public boolean copyColor(int from, int to, String name) { return editColor(to, colors()[from], name); }

    /** Swapping needs to renumber every user. A drawing on a level line gets its own copy first. */
    public boolean canSwapColors() {
        var open = creation();
        if (look != null || open == null || open.usesGameArt()) return false;
        return !open.usesCustomPalette() || shown.creations().stream()
                .noneMatch(other -> other.palette() == open.palette() && other.usesGameArt());
    }

    /** Exchanges two colours' places and keeps every picture looking the same. */
    public boolean swapColors(int a, int b, String name) {
        if (a == b || a == 0 || b == 0 || !canSwapColors()) return false;
        int[] words = colors();
        int held = words[a];
        words[a] = words[b];
        words[b] = held;
        int[] table = new int[CreationPalette.SIZE];
        for (int i = 0; i < table.length; i++) table[i] = i == a ? b : i == b ? a : i;
        beginChange();
        if (!editColors(words, name)) { cancelChange(); return false; }
        int palette = creation().palette();
        var next = shown;
        for (CreationDefinition user : shown.creations()) if (user.palette() == palette) next = next.with(painted(user, palette, table));
        commit(next, creationId, frame);
        endChange();
        return true;
    }

    /** Blends evenly from one colour of the palette to another. */
    public boolean ramp(int from, int to, String name) {
        return from != 0 && to != 0 && editColors(SpriteStudioPalettes.ramp(colors(), from, to), name);
    }

    private boolean editColors(int[] words, String name) {
        words[0] = 0;
        if (Arrays.equals(words, colors())) return true;
        settle();
        boolean outer = changeStart != null;
        if (!outer) beginChange();
        if (!creation().usesCustomPalette() && !separatePalette(name)) { if (!outer) cancelChange(); return false; }
        int index = creation().palette() - CreationDefinition.CUSTOM_PALETTE;
        var palettes = new ArrayList<>(shown.palettes());
        palettes.set(index, new CreationPalette(palettes.get(index).name(), words));
        commit(shown.withPalettes(palettes), creationId, frame);
        if (!outer) endChange();
        return true;
    }

    public void renamePalette(String name) {
        int index = creation().palette() - CreationDefinition.CUSTOM_PALETTE;
        if (index < 0) return;
        settle();
        var palettes = new ArrayList<>(shown.palettes());
        palettes.set(index, new CreationPalette(name, palettes.get(index).colors()));
        commit(shown.withPalettes(palettes), creationId, frame);
    }

    /** Finds these colours among the project's palettes or adds them, dropping unused ones to make room. */
    private static Slot slot(CreationLibrary library, CreationPalette colors) {
        int existing = -1;
        for (int i = library.palettes().size() - 1; i >= 0; i--)
            if (Arrays.equals(library.palettes().get(i).colors(), colors.colors())) existing = i;
        if (existing < 0) {
            library = withRoom(library);
            if (library == null) return null;
            var palettes = new ArrayList<>(library.palettes());
            palettes.add(colors);
            library = library.withPalettes(palettes);
            existing = palettes.size() - 1;
        }
        return new Slot(library, CreationDefinition.CUSTOM_PALETTE + existing);
    }

    /** Removes palettes no sprite uses and renumbers the rest. */
    private static CreationLibrary pruned(CreationLibrary library) {
        var palettes = new ArrayList<CreationPalette>();
        int[] moved = new int[library.palettes().size()];
        for (int i = 0; i < moved.length; i++) {
            int palette = CreationDefinition.CUSTOM_PALETTE + i;
            if (library.creations().stream().noneMatch(creation -> creation.palette() == palette)) continue;
            moved[i] = CreationDefinition.CUSTOM_PALETTE + palettes.size();
            palettes.add(library.palettes().get(i));
        }
        return new CreationLibrary(palettes, library.creations().stream().map(creation -> creation.usesCustomPalette()
                ? painted(creation, moved[creation.palette() - CreationDefinition.CUSTOM_PALETTE], null) : creation).toList());
    }

    private static CreationDefinition painted(CreationDefinition creation, int palette, int[] table) {
        // A game pose fixes the colour numbers for the entire animation, including hand-drawn frames.
        var frames = table == null || creation.usesGameArt() ? creation.frames()
                : creation.frames().stream().map(picture -> new Frame(SpritePixels.mapped(picture.pixels(), table))).toList();
        return new CreationDefinition(creation.id(), creation.name(), creation.width(), creation.height(), palette, frames,
                creation.animations(), creation.hitbox(), creation.behaviour());
    }

    // ------------------------------------------------------------------ history

    /** Collects edits, such as a slider being dragged, into one published edit and one undo step. */
    public void beginChange() {
        settle();
        if (changeStart == null) changeStart = new Entry(library, creationId, frame);
    }

    public boolean changing() { return changeStart != null; }

    public void endChange() {
        if (changeStart == null) return;
        Entry start = changeStart;
        CreationLibrary draft = shown;
        changeStart = null;
        if (draft.equals(start.library())) { shown = library; return; }
        if (!publish(draft)) { show(start.library(), start.creationId(), start.frame()); return; }
        library = draft;
        push(start);
        touch();
    }

    public void cancelChange() {
        if (changeStart == null) return;
        Entry start = changeStart;
        changeStart = null;
        show(start.library(), start.creationId(), start.frame());
    }

    /** Finishes whatever is in progress without losing it. */
    public void settle() { release(); drop(); }

    public boolean canUndo() { return !undo.isEmpty() || gesture != Gesture.NONE || floating != null; }
    public boolean canRedo() { return !redo.isEmpty(); }

    /** The library the next undo goes back to; null when it only drops something still in hand. */
    public CreationLibrary undoTarget() {
        return changeStart != null || gesture != Gesture.NONE || floating != null || undo.isEmpty() ? null : undo.peek().library();
    }

    public CreationLibrary redoTarget() { return redo.isEmpty() ? null : redo.peek().library(); }

    /** Takes back the stroke or carried piece in progress, or else the last edit. */
    public void undo() {
        endChange();
        if (gesture != Gesture.NONE) { cancelStroke(); return; }
        if (floating != null) { discard(); return; }
        step(undo, redo);
    }

    public void redo() { endChange(); settle(); step(redo, undo); }

    private void step(Deque<Entry> from, Deque<Entry> to) {
        if (from.isEmpty()) return;
        Entry next = from.peek();
        // The poses a step replaces may be others than the ones on show.
        CreationLibrary replaced = look == null ? library : look.present(next.library());
        if (!publish(next.library())) return;
        from.pop();
        to.push(replaced == library ? new Entry(library, creationId, frame) : new Entry(replaced, next.creationId(), next.frame()));
        library = next.library();
        clearSelection();
        show(next.library(), next.creationId(), next.frame());
    }

    private void push(Entry entry) {
        undo.push(entry);
        while (undo.size() > HISTORY) undo.removeLast();
        redo.clear();
    }

    /** An edit the host cannot take leaves the picture, the project and the history as they were. */
    private boolean publish(CreationLibrary next) {
        try {
            publisher.accept(next);
            return true;
        } catch (IllegalArgumentException refused) {
            return refuse(Refusal.NOT_POSSIBLE);
        }
    }

    private void commit(CreationLibrary next, String id, int nextFrame) {
        if (changeStart == null) {
            if (!publish(next)) { touch(); return; }
            push(new Entry(library, creationId, frame));
            library = next;
        }
        show(next, id, nextFrame);
    }

    private void show(CreationLibrary next, String id, int nextFrame) {
        shown = next;
        creationId = id;
        frame = nextFrame;
        touch();
    }

    private void touch() { revision++; }

    private static int tiles(CreationDefinition creation) {
        return creation.frames().size() * (creation.width() / 8) * (creation.height() / 8);
    }

    private static int tiles(CreationLibrary library) {
        return library.creations().stream().mapToInt(SpriteStudioSession::tiles).sum();
    }

    private boolean inside(int x, int y) {
        return x >= 0 && y >= 0 && x < creation().width() && y < creation().height();
    }
}
