package com.openggf.editor.welcome;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

/**
 * Bounded, read-only trail of the last editor playtest (ground path, airborne/jump arcs, jumps,
 * hurt spots, death spots and goal touch), plus the editor's pre-playtest camera/cursor view so
 * returning restores the exact same framing. Never mutates gameplay state.
 */
public final class PlaytestTrail {
    public static final int MAX_SAMPLES = 3600;
    private static final int MIN_STEP_DIST_SQ = 4; // 2 px movement threshold

    public enum Event { NONE, JUMP, HURT, DEATH, GOAL }

    public record Sample(int worldX, int worldY, boolean airborne, Event event) { }

    public record SavedEditorView(int cameraX, int cameraY, int cursorX, int cursorY) { }

    private final ArrayDeque<Sample> samples = new ArrayDeque<>(512);
    private boolean visible = true;
    private boolean hadPrevious;
    private boolean prevAirborne;
    private boolean prevHurt;
    private boolean prevDead;
    private boolean prevGoal;
    private int lastX;
    private int lastY;
    private SavedEditorView savedView;

    public boolean isVisible() { return visible; }
    public void setVisible(boolean value) { visible = value; }
    public void toggleVisible() { visible = !visible; }

    public void rememberEditorView(int cameraX, int cameraY, int cursorX, int cursorY) {
        savedView = new SavedEditorView(cameraX, cameraY, cursorX, cursorY);
    }

    public SavedEditorView consumeSavedEditorView() {
        SavedEditorView view = savedView;
        savedView = null;
        return view;
    }

    /** Clears previous run samples at the start of a fresh playtest while keeping visibility preference. */
    public void beginRun() {
        samples.clear();
        hadPrevious = false;
        prevAirborne = false;
        prevHurt = false;
        prevDead = false;
        prevGoal = false;
    }

    /** Clears the trail completely (e.g. switching projects or user Clear command). */
    public void clear() {
        beginRun();
        savedView = null;
    }

    /** Records one passive observation from gameplay state; never modifies any game object. */
    public void record(int worldX, int worldY, boolean airborne, int ySpeed,
                       boolean hurt, boolean dead, boolean actComplete) {
        Event event = Event.NONE;
        if (!prevDead && dead) {
            event = Event.DEATH;
        } else if (!prevHurt && hurt) {
            event = Event.HURT;
        } else if (!prevGoal && actComplete) {
            event = Event.GOAL;
        } else if (hadPrevious && !prevAirborne && airborne && ySpeed < 0) {
            event = Event.JUMP;
        }

        boolean movedEnough = !hadPrevious
                || (long) (worldX - lastX) * (worldX - lastX) + (long) (worldY - lastY) * (worldY - lastY) >= MIN_STEP_DIST_SQ;

        if (event != Event.NONE || movedEnough) {
            if (samples.size() >= MAX_SAMPLES) samples.removeFirst();
            samples.addLast(new Sample(worldX, worldY, airborne, event));
            lastX = worldX;
            lastY = worldY;
        }

        hadPrevious = true;
        prevAirborne = airborne;
        prevHurt = hurt;
        prevDead = dead;
        prevGoal = actComplete;
    }

    public int size() { return samples.size(); }

    public boolean isEmpty() { return samples.isEmpty(); }

    public List<Sample> samples() {
        return samples.isEmpty() ? List.of() : List.copyOf(new ArrayList<>(samples));
    }
}
