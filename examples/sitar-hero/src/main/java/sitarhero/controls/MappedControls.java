package sitarhero.controls;

import com.openggf.control.ActionMap;
import com.openggf.control.ActionReducer;
import com.openggf.control.PhysicalInput;
import com.openggf.control.PhysicalInputEvent;
import java.util.ArrayList;
import java.util.List;

import static com.openggf.control.PhysicalGamepad.*;

/** Rhythm verbs over the framework's reusable timestamped reducer; scoring remains in RhythmSession. */
public final class MappedControls {
    public record Frame(long timestamp, int frets, int directPressed, boolean strum,
                        boolean power, boolean pause, float whammy) { }
    private final ControlSettings settings;
    private final ActionMap actions = new ActionMap();
    private final ActionReducer reducer = new ActionReducer(actions);
    private final TouchPad touch = new TouchPad();
    private boolean drums;
    private Boolean lastPad;
    public MappedControls(ControlSettings settings) { this.settings = settings; }
    public void reset(PhysicalInput input, boolean drums) {
        touch.reset(input);
        this.drums = drums; bindings(); reducer.reset(input);
    }
    private void bindings() {
        for (int action = 0; action < 10; action++) actions.bind(Integer.toString(action),
                settings.binding(drums, false, action).framework(), settings.binding(drums, true, action).framework());
    }
    public boolean touchActive(PhysicalInput input) {
        return settings.firstPlayer() && TouchPad.present(input);
    }

    public List<Frame> accept(PhysicalInput input) {
        return accept(input, 5);
    }

    public List<Frame> accept(PhysicalInput input, int melodicLanes) {
        // An angled strum can also press left or right. Only real frets
        // participate in highest-fret matching. Drums always include kick.
        int touchMask = (1 << (drums ? 5 : melodicLanes)) - 1;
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
            boolean strum = frame.pressed("5") || frame.pressed("6");
            boolean pause = frame.pressed("9");
            if (settings.firstPlayer()) {
                // A single pad poll timestamps all its changes together. Reduce those
                // as one chord so a strum never precedes a higher-numbered fret.
                var events = input.events();
                if (i == observations.size() - 1) touch.reset(input);
                else if (TouchPad.button(events.get(i))) {
                    while (true) {
                        var event = events.get(i);
                        presses |= touch.change(event) & touchMask;
                        if (event.pressed()) {
                            strum |= event.code() == BUTTON_DPAD_UP || event.code() == BUTTON_DPAD_DOWN;
                            pause |= event.code() == BUTTON_START;
                        }
                        if (i + 1 == events.size() || !TouchPad.button(events.get(i + 1))
                                || events.get(i + 1).timestampNanos() != frame.timestampNanos()) break;
                        i++;
                    }
                }
                frets |= touch.held() & touchMask;
            }
            var mapped = new Frame(frame.timestampNanos(), frets, presses,
                    strum, frame.pressed("8"), pause, frame.amount("7"));
            // The final baseline is edge-free. Only this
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
