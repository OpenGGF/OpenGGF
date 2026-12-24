package com.openggf.editor;

import com.openggf.game.MenuFeedback;
import com.openggf.game.MenuFeedback.Cue;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class TestEditorSounds {
    private final List<String> played = new ArrayList<>();
    private final EditorSounds sounds = new EditorSounds(played::add);

    private void update(Cue... cues) { sounds.during(() -> { for (Cue cue : cues) MenuFeedback.emit(cue); }); }

    @Test
    void oneActionMakesOneSoundAndAHeldKeyStaysQuiet() {
        update(Cue.NAVIGATE, Cue.START, Cue.CONFIRM);
        assertEquals(List.of("UI_START"), played, "the most telling one");
        played.clear();
        for (int i = 0; i < 12; i++) update(Cue.NAVIGATE);
        assertEquals(2, played.size(), "a run of the same thing rests in between");
        played.clear();
        update(Cue.UNDO);
        update(Cue.ERROR);
        update();
        assertEquals(List.of("UI_UNDO", "UI_ERROR"), played, "something else is heard at once");
    }
}
