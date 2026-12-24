package com.openggf.editor.sprite;

import com.openggf.level.objects.creation.CreationBehaviour;
import com.openggf.level.objects.creation.CreationDefinition;
import com.openggf.level.objects.creation.CreationLibrary;
import com.openggf.level.objects.creation.CreationPalette;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Objects;
import java.util.function.Consumer;

/**
 * Pixel editing for one open creation: tools, selection, frames, palettes and the studio's own
 * undo history. Pure state with no graphics or input dependency, so both front ends share it. Every
 * completed edit publishes a whole new {@link CreationLibrary}; previews never do.
 */
public final class SpriteStudioSession {
    public enum Tool { PENCIL, ERASER, FILL, LINE, RECTANGLE, ELLIPSE, SELECT, PICK, REPLACE }
    public enum Mirror { NONE, HORIZONTAL, VERTICAL, BOTH }

    private static final int HISTORY = 200;

    private record Step(CreationLibrary library, String creationId, int frame) { }

    private final Consumer<CreationLibrary> publisher;
    private final Deque<Step> undo = new ArrayDeque<>();
    private final Deque<Step> redo = new ArrayDeque<>();
    private CreationLibrary library;
    private String creationId;
    private int frame;
    private Tool tool = Tool.PENCIL;
    private Mirror mirror = Mirror.NONE;
    private int color = 1;
    /** Pixels of the stroke in progress; null when idle. */
    private byte[] stroke;
    private int lastX, lastY;

    public SpriteStudioSession(CreationLibrary library, Consumer<CreationLibrary> publisher) {
        this.library = Objects.requireNonNull(library, "library");
        this.publisher = Objects.requireNonNull(publisher, "publisher");
        if (!library.creations().isEmpty()) creationId = library.creations().getFirst().id();
    }

    public CreationLibrary library() { return library; }

    /** The open creation, or null when the library is empty. */
    public CreationDefinition creation() { return creationId == null ? null : library.find(creationId); }

    public void open(String id) {
        cancelStroke();
        if (library.find(id) == null) throw new IllegalArgumentException("Unknown creation: " + id);
        creationId = id;
        frame = 0;
    }

    public CreationDefinition create(String name, int width, int height, int palette, CreationBehaviour behaviour) {
        cancelStroke();
        var created = CreationDefinition.blank(library.freshId("sprite"), name, width, height, palette, behaviour);
        commit(library.with(created), created.id(), 0);
        return created;
    }

    /** Replaces the open creation with an edited copy, such as a new name, hitbox or behaviour. */
    public void replace(CreationDefinition next) {
        cancelStroke();
        if (!next.id().equals(creationId)) throw new IllegalArgumentException("Only the open creation can be replaced");
        if (!next.equals(creation())) commit(library.with(next), creationId, Math.min(frame, next.frames().size() - 1));
    }

    public Tool tool() { return tool; }
    public void tool(Tool value) { cancelStroke(); tool = Objects.requireNonNull(value); }
    public Mirror mirror() { return mirror; }
    public void mirror(Mirror value) { cancelStroke(); mirror = Objects.requireNonNull(value); }
    public int color() { return color; }
    public void color(int value) {
        if (value < 0 || value >= CreationPalette.SIZE) throw new IllegalArgumentException("Colour must be 0..15");
        color = value;
    }
    public int frame() { return frame; }
    public void frame(int value) {
        cancelStroke();
        if (creation() == null || value < 0 || value >= creation().frames().size()) throw new IllegalArgumentException("Unknown frame");
        frame = value;
    }

    /** What the canvas shows now, including a stroke in progress. */
    public int pixel(int x, int y) {
        int offset = y * creation().width() + x;
        return stroke != null ? stroke[offset] : creation().frames().get(frame).pixel(offset);
    }

    public boolean stroking() { return stroke != null; }

    /** Starts a stroke. {@code secondary} is the right button: it erases with drawing tools. */
    public void press(int x, int y, boolean secondary) {
        cancelStroke();
        if (creation() == null || !inside(x, y)) return;
        stroke = creation().frames().get(frame).pixels();
        lastX = x;
        lastY = y;
        put(x, y, secondary || tool == Tool.ERASER ? 0 : color);
    }

    public void drag(int x, int y, boolean secondary) {
        if (stroke == null) return;
        int value = secondary || tool == Tool.ERASER ? 0 : color;
        int steps = Math.max(Math.abs(x - lastX), Math.abs(y - lastY));
        for (int i = 1; i <= steps; i++)
            put(lastX + Math.round((x - lastX) * i / (float) steps), lastY + Math.round((y - lastY) * i / (float) steps), value);
        lastX = x;
        lastY = y;
    }

    public void release() {
        if (stroke == null) return;
        byte[] pixels = stroke;
        stroke = null;
        var open = creation();
        var next = new CreationDefinition.Frame(pixels);
        if (next.equals(open.frames().get(frame))) return;
        var frames = new java.util.ArrayList<>(open.frames());
        frames.set(frame, next);
        commit(library.with(new CreationDefinition(open.id(), open.name(), open.width(), open.height(), open.palette(),
                frames, open.animations(), open.hitbox(), open.behaviour())), creationId, frame);
    }

    public void cancelStroke() { stroke = null; }

    public boolean canUndo() { return !undo.isEmpty(); }
    public boolean canRedo() { return !redo.isEmpty(); }

    public void undo() { cancelStroke(); step(undo, redo); }
    public void redo() { cancelStroke(); step(redo, undo); }

    private void step(Deque<Step> from, Deque<Step> to) {
        if (from.isEmpty()) return;
        Step next = from.pop();
        publisher.accept(next.library());
        to.push(new Step(library, creationId, frame));
        show(next.library(), next.creationId(), next.frame());
    }

    /** Publishes first, so a host that refuses the library leaves the session and history unchanged. */
    private void commit(CreationLibrary next, String id, int nextFrame) {
        publisher.accept(next);
        undo.push(new Step(library, creationId, frame));
        while (undo.size() > HISTORY) undo.removeLast();
        redo.clear();
        show(next, id, nextFrame);
    }

    private void show(CreationLibrary next, String id, int nextFrame) {
        library = next;
        creationId = id;
        frame = nextFrame;
    }

    private void put(int x, int y, int value) {
        int width = creation().width(), height = creation().height();
        plot(x, y, value);
        if (mirror == Mirror.HORIZONTAL || mirror == Mirror.BOTH) plot(width - 1 - x, y, value);
        if (mirror == Mirror.VERTICAL || mirror == Mirror.BOTH) plot(x, height - 1 - y, value);
        if (mirror == Mirror.BOTH) plot(width - 1 - x, height - 1 - y, value);
    }

    private void plot(int x, int y, int value) {
        if (inside(x, y)) stroke[y * creation().width() + x] = (byte) value;
    }

    private boolean inside(int x, int y) {
        return x >= 0 && y >= 0 && x < creation().width() && y < creation().height();
    }
}
