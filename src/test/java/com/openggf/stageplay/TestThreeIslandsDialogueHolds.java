package com.openggf.stageplay;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Every line in the Three Islands Stageplay cutscenes stays fully revealed long enough to read:
 * at least 1.5 s + 1 s per 15 characters (90 + 4 frames per character at 60 fps), measured from
 * the frame the typewriter shows the last grapheme to the cue's end. The reveal schedule is the
 * production one ({@link StageplayDialogue#revealFrames}), so a typer or text change is covered.
 */
class TestThreeIslandsDialogueHolds {
    private static final Path SCENES = Path.of("examples/three-islands/src/main/resources/stageplay");

    @Test
    void everyLineStaysFullyRevealedForItsReadingTime() throws IOException {
        List<Path> scenes;
        try (Stream<Path> files = Files.list(SCENES)) {
            scenes = files.filter(p -> p.getFileName().toString().endsWith(".stageplay")).sorted().toList();
        }
        assertEquals(6, scenes.size(), "Three Islands ships six cutscenes: " + scenes);

        List<String> short_ = new ArrayList<>();
        int lines = 0;
        for (Path scene : scenes) {
            StageplayDocument document = StageplayStore.read(scene);
            for (StageplayDocument.DialogueCue cue : document.dialogue()) {
                List<Integer> reveal = StageplayDialogue.revealFrames(document, cue);
                int fullyRevealed = cue.endFrame() - cue.startFrame() - reveal.get(reveal.size() - 1);
                int needed = 90 + 4 * StageplayDialogue.graphemeCount(cue.text());
                lines++;
                if (fullyRevealed < needed) {
                    short_.add(scene.getFileName() + " \"" + cue.text() + "\": " + fullyRevealed
                            + " frames fully revealed, needs " + needed);
                }
            }
        }
        assertTrue(lines > 0, "no dialogue found");
        assertTrue(short_.isEmpty(), "Lines that leave too soon after the typewriter finishes:\n"
                + String.join("\n", short_));
    }
}
