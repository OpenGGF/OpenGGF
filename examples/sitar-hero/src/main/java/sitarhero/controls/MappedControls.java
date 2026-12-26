package sitarhero.controls;

import com.openggf.control.ActionMap;
import com.openggf.control.ActionReducer;
import com.openggf.control.PhysicalInput;
import com.openggf.control.PhysicalInputEvent;
import java.util.ArrayList;
import java.util.List;

/** Rhythm verbs over the framework's reusable timestamped reducer; scoring remains in RhythmSession. */
public final class MappedControls {
    public record Frame(long timestamp, int frets, int directPressed, boolean strum,
                        boolean power, boolean pause, float whammy) { }
    private final ControlSettings settings;
    private final ActionMap actions = new ActionMap();
    private final ActionReducer reducer = new ActionReducer(actions);
    private boolean drums;
    private Boolean lastPad;
    public MappedControls(ControlSettings settings) { this.settings = settings; }
    public void reset(PhysicalInput input, boolean drums) {
        this.drums = drums; bindings(); reducer.reset(input);
    }
    private void bindings() {
        for (int action = 0; action < 10; action++) actions.bind(Integer.toString(action),
                settings.binding(drums, false, action).framework(), settings.binding(drums, true, action).framework());
    }
    public List<Frame> accept(PhysicalInput input) {
        bindings();
        var observations = reducer.accept(input);
        List<Frame> frames = new ArrayList<>(observations.size());
        for (int i = 0; i < observations.size(); i++) {
            var frame = observations.get(i);
            int frets = 0, presses = 0;
            for (int action = 0; action < 5; action++) {
                if (frame.held(Integer.toString(action))) frets |= 1 << action;
                if (frame.pressed(Integer.toString(action))) presses |= 1 << action;
            }
            var mapped = new Frame(frame.timestampNanos(), frets, presses,
                    frame.pressed("5") || frame.pressed("6"), frame.pressed("8"), frame.pressed("9"), frame.amount("7"));
            // Each event has one observation, followed by an edge-free baseline. Only this
            // player's new presses count, so a held stick can't take the HUD back from a key.
            if (presses != 0 || mapped.power() || mapped.pause() || !drums && (mapped.strum() || frame.pressed("7"))) {
                lastPad = input.events().get(i).deviceId() != PhysicalInputEvent.KEYBOARD_DEVICE;
            }
            frames.add(mapped);
        }
        return frames;
    }

    public String hint(PhysicalInput input, boolean menuPad, int action) {
        boolean pad = lastPad == null ? menuPad : lastPad;
        var binding = settings.binding(drums, pad, action);
        if (binding.code() < 0 || pad && input.gamepad(binding.device()) == null)
            binding = settings.binding(drums, !pad, action);
        return binding.controlName(input);
    }

    public String laneHints(PhysicalInput input, boolean menuPad) {
        StringBuilder text = new StringBuilder();
        for (int action = 0; action < 5; action++) {
            String name = hint(input, menuPad, action);
            if (action > 0) text.append(action == 4 && drums ? " + " : " ");
            text.append(name);
        }
        return text.toString();
    }
}
