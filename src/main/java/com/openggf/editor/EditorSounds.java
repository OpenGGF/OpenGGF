package com.openggf.editor;

import com.openggf.control.InputHandler;
import com.openggf.game.MenuFeedback;
import com.openggf.game.MenuFeedback.Cue;

import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.Predicate;

/**
 * Gives the editor and its menus the engine's small menu tones. One update makes at most one sound,
 * the most telling one, and a held key or a long run of the same thing stays quiet in between.
 */
public final class EditorSounds {
    /** Updates before the same tone may sound again. */
    private static final int REST = 6;

    private final Consumer<String> play;
    private Cue heard, last;
    private long update, quietUntil;

    /** {@code play} receives the name of one of the engine's menu tones. */
    public EditorSounds(Consumer<String> play) { this.play = Objects.requireNonNull(play, "play"); }

    /** Runs one update of the editor and then sounds what happened in it. */
    public boolean during(Predicate<InputHandler> work, InputHandler input) {
        boolean[] owned = new boolean[1];
        during(() -> owned[0] = work.test(input));
        return owned[0];
    }

    public void during(Runnable work) {
        update++;
        heard = null;
        MenuFeedback.withSink(cue -> { if (heard == null || cue.compareTo(heard) > 0) heard = cue; }, work);
        if (heard == null || heard == last && update < quietUntil) return;
        last = heard;
        quietUntil = update + REST;
        play.accept("UI_" + heard);
    }
}
