package com.openggf.editor;

import com.openggf.control.InputHandler;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** File windows that a test answers itself. */
public final class FileWindowsForTests implements FileDialogs {
    public final List<Request> asked = new ArrayList<>();
    /** Whether windows can open here at all. */
    public boolean available = true;
    private Answer answer;

    @Override public boolean open(Request request, Answer answer) {
        if (!available || this.answer != null) return false;
        asked.add(request);
        this.answer = answer;
        return true;
    }

    public Request last() { return asked.getLast(); }
    public void choose(Path path) { var waiting = answer; answer = null; waiting.chosen(path); }
    public void none(None why) { var waiting = answer; answer = null; waiting.none(why); }

    @Override public boolean waiting() { return answer != null; }
    @Override public void leave() { if (answer != null) none(None.LEFT); }
    @Override public boolean tick(InputHandler input) { return waiting(); }
}
