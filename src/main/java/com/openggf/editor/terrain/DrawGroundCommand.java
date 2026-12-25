package com.openggf.editor.terrain;

import com.openggf.editor.EditorCommand;
import com.openggf.editor.commands.EditGroundCommand;

import java.util.HashMap;
import java.util.Map;

/** One stroke of the ground brush: what it changes in the level, and what the brush remembers of it. */
final class DrawGroundCommand implements EditorCommand {
    private final EditGroundCommand edit;
    private final boolean changes;
    private final DrawnGround drawn;
    private final Map<Integer, DrawnGround.Mark> before = new HashMap<>(), after;

    /** {@code marks} holds null for cells the brush has nothing to do with any more. */
    DrawGroundCommand(EditGroundCommand edit, boolean changes, DrawnGround drawn, Map<Integer, DrawnGround.Mark> marks) {
        this.edit = edit;
        this.changes = changes;
        this.drawn = drawn;
        after = marks;
        for (int cell : marks.keySet()) before.put(cell, drawn.at(cell));
    }

    boolean changesAnything() { return changes || !before.equals(after); }

    @Override public void apply() { edit.apply(); after.forEach(drawn::set); }
    @Override public void undo() { edit.undo(); before.forEach(drawn::set); }
}
