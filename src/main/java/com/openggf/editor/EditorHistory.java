package com.openggf.editor;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Objects;

public final class EditorHistory {
    private final Deque<EditorCommand> undoStack = new ArrayDeque<>();
    private final Deque<EditorCommand> redoStack = new ArrayDeque<>();
    private int revision;
    private boolean running;

    /** Goes up with every edit, undo and redo. */
    public int revision() { return revision; }

    public void execute(EditorCommand command) {
        EditorCommand nonNullCommand = Objects.requireNonNull(command, "command");
        run(nonNullCommand::apply);
        undoStack.push(nonNullCommand);
        redoStack.clear();
    }

    public boolean undo() {
        if (undoStack.isEmpty()) {
            return false;
        }

        EditorCommand command = undoStack.peek();
        run(command::undo);
        undoStack.pop();
        redoStack.push(command);
        return true;
    }

    public boolean redo() {
        if (redoStack.isEmpty()) {
            return false;
        }

        EditorCommand command = redoStack.peek();
        run(command::apply);
        redoStack.pop();
        undoStack.push(command);
        return true;
    }

    private void run(Runnable step) {
        running = true;
        try { step.run(); }
        finally { running = false; }
        revision++;
    }

    /**
     * Forgets every step, because another level is shown. A step that itself shows a rebuilt copy of the
     * level keeps them: undoing it brings back the very level the older steps were made on.
     */
    public void clear() {
        if (running) return;
        undoStack.clear();
        redoStack.clear();
    }

    public boolean hasUndoEntries() {
        return !undoStack.isEmpty();
    }

    public boolean hasRedoEntries() {
        return !redoStack.isEmpty();
    }
}
