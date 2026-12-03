package com.openggf.mods.code;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.openggf.control.InputActionMasks;
import com.openggf.control.PlayerInputState;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** {@code --input-csv} rows become player 1's pad exactly, and malformed rows are refused. */
class TestExampleModCapturePadInput {
    @TempDir
    Path dir;

    private Path write(String body) throws IOException {
        Path file = dir.resolve("input.csv");
        Files.writeString(file, body);
        return file;
    }

    @Test
    void aOnlyRowsBecomeTheActionAButton() throws IOException {
        ExampleModCapture.PadInput pad = ExampleModCapture.PadInput.read(
                write("frame,held,pressed\n0,0,0\n1,64,64\n2,64,0\n3,0,0\n"));
        PlayerInputState pressed = pad.snapshot(1).player1();
        assertEquals(InputActionMasks.ACTION_A, pressed.actionPressedMask());
        assertEquals(InputActionMasks.ACTION_A, pressed.actionHeldMask());
        PlayerInputState held = pad.snapshot(2).player1();
        assertEquals(InputActionMasks.ACTION_A, held.actionHeldMask());
        assertEquals(0, held.actionPressedMask(), "a held button is not a new press");
        assertEquals(0, pad.snapshot(3).player1().actionHeldMask());
        assertEquals(0, pad.snapshot(99).player1().actionHeldMask(), "a tick with no row is neutral");
        assertTrue(!pressed.startHeld());
    }

    @Test
    void pressedMustBeTheNewlyHeldButtons() throws IOException {
        Path wrong = write("frame,held,pressed\n0,64,64\n1,64,64\n");
        assertThrows(IllegalArgumentException.class, () -> ExampleModCapture.PadInput.read(wrong));
        Path header = write("tick,held,pressed\n0,0,0\n");
        assertThrows(IllegalArgumentException.class, () -> ExampleModCapture.PadInput.read(header));
    }
}
