// #1750. Keep the actual recording cursor across a held level loop. Only trace clocks
// reach the phase classifier. The production driver services its own VBlank work.
import com.openggf.GameLoop;
import com.openggf.debug.playback.Bk2FrameInput;
import com.openggf.debug.playback.Bk2Movie;
import com.openggf.game.coop.CoopInputFrame;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.tools.RecordingFrameDriver;
import com.openggf.trace.TraceExecutionModel;
import com.openggf.trace.TraceExecutionPhase;
import com.openggf.trace.TraceFrame;

import java.io.*;
import java.nio.file.*;
import java.util.*;

final class PollSchedule {
    private final BitSet held = new BitSet();
    private final Bk2Movie movie;

    PollSchedule(Path directory, String id, String game, byte[] buttons) throws IOException {
        Path clock = directory.resolve(id + ".clock");
        var model = TraceExecutionModel.forGame(game);
        if (Files.exists(clock)) {
            try (var timing = new DataInputStream(new BufferedInputStream(Files.newInputStream(clock)))) {
                TraceFrame last = null;
                for (int i = 0; i < buttons.length; i++) {
                    var current = TraceFrame.executionTestFrame(i, timing.readInt(), timing.readInt(), timing.readInt());
                    if (model.phaseFor(last, current) == TraceExecutionPhase.VBLANK_ONLY) held.set(i);
                    last = current;
                }
                if (timing.read() != -1) throw new IOException("Extra clock rows for " + id);
            }
        }
        var rows = new ArrayList<Bk2FrameInput>();
        for (int i = 0; i < buttons.length; i++) {
            var input = new CoopInputFrame(buttons[i] & 127, 0, 0, 0).input(0, CoopInputFrame.NEUTRAL);
            rows.add(new Bk2FrameInput(i, input.heldMask(), input.actionHeldMask(), false, ""));
        }
        movie = new Bk2Movie(directory.resolve(id + ".pad"), "", Map.of(), rows, 0);
    }

    RecordingFrameDriver driver(AbstractPlayableSprite player, GameLoop loop) {
        var result = new RecordingFrameDriver(player, () -> loop);
        result.setBk2Movie(movie, 0);
        return result;
    }

    boolean serviceHold(RecordingFrameDriver driver, int index) {
        if (index >= movie.getFrameCount()) return false;
        if (!held.get(index)) {
            driver.advanceRecordingCursor(1);
            return false;
        }
        driver.skipFrameFromRecording();
        return true;
    }
}
