package sitarhero.controls;

import com.openggf.control.PhysicalGamepad;
import com.openggf.control.PhysicalInput;
import com.openggf.control.PhysicalInputEvent;
import org.junit.jupiter.api.Test;
import sitarhero.model.Chart;
import sitarhero.model.ChartNote;
import sitarhero.model.RhythmSession;

import java.util.List;

import static com.openggf.control.PhysicalGamepad.*;
import static org.junit.jupiter.api.Assertions.*;

class TouchPerformanceTest {
    private static final int TOUCH = Integer.MAX_VALUE;

    private static PhysicalInputEvent press(int sequence, int code) {
        return new PhysicalInputEvent(sequence, 1000, PhysicalInputEvent.Kind.BUTTON, TOUCH, code, 1);
    }

    private static PhysicalInput sample(PhysicalInputEvent... presses) {
        var buttons = new boolean[BUTTON_DPAD_LEFT + 1];
        for (var press : presses) buttons[press.code()] = true;
        var pad = new PhysicalGamepad(TOUCH, "Touch controls", buttons, null);
        return new PhysicalInput(1000, List.of(), List.of(pad), List.of(presses), 0);
    }

    private static RhythmSession play(boolean drums, int lanes, PhysicalInput input) {
        var controls = new MappedControls(new ControlSettings());
        controls.reset(sample(), drums);
        var chart = new Chart(List.of(new ChartNote(1000, 1000, lanes, false, -1, 0)), 10000, 500);
        var session = new RhythmSession(chart, drums, 1000);
        for (var f : controls.accept(input))
            session.input(f.timestamp(), f.frets(), f.directPressed(), f.strum(), f.power(), false);
        assertEquals(1, session.hits());
        assertEquals(1, session.streak());
        return session;
    }

    @Test void strumIncludesAllFretsFromOnePollEvenWhenTheDirectionArrivesLast() {
        play(false, 9, sample(press(1, BUTTON_X), press(2, BUTTON_DPAD_UP), press(3, BUTTON_DPAD_LEFT)));
    }

    @Test void bongosAndKickStrikeOncePerPress() {
        play(true, 22, sample(press(1, BUTTON_A), press(2, BUTTON_B), press(3, BUTTON_DPAD_RIGHT)));
    }

    @Test void pauseAndResetDoNotLeakIntoPlayerTwoOrTheNextSong() {
        var first = new MappedControls(new ControlSettings());
        var second = new MappedControls(new ControlSettings(1));
        first.reset(sample(), false);
        second.reset(sample(), false);
        var start = sample(press(1, BUTTON_START));
        assertEquals(1, first.accept(start).stream().filter(MappedControls.Frame::pause).count());
        assertTrue(second.accept(start).stream().noneMatch(MappedControls.Frame::pause));
        first.reset(start, false);
        assertTrue(first.accept(sample()).stream().noneMatch(MappedControls.Frame::pause));
    }
}
