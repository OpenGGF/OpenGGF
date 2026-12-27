package sitarhero.controls;

import com.openggf.control.PhysicalInput;
import com.openggf.control.PhysicalInputEvent;

import static com.openggf.control.PhysicalGamepad.*;

/**
 * The Android overlay is a transient pad outside the bindable device range.
 * Never encode it in the player's saved bindings. The three discs labelled
 * A/B/C use the standard west/south/east physical codes.
 */
final class TouchPad {
    private static final int DEVICE = Integer.MAX_VALUE;
    private final int[] lanes = { BUTTON_X, BUTTON_A, BUTTON_B, BUTTON_DPAD_LEFT, BUTTON_DPAD_RIGHT };
    private int held;

    static boolean present(PhysicalInput input) {
        return input.gamepad(DEVICE) != null;
    }

    void reset(PhysicalInput input) {
        held = 0;
        for (int i = 0; i < lanes.length; i++) {
            if (input.buttonDown(DEVICE, lanes[i])) held |= 1 << i;
        }
    }

    static boolean button(PhysicalInputEvent event) {
        return event.deviceId() == DEVICE && event.kind() == PhysicalInputEvent.Kind.BUTTON;
    }

    int change(PhysicalInputEvent event) {
        for (int i = 0; i < lanes.length; i++) {
            if (event.code() == lanes[i]) {
                int bit = 1 << i;
                if (event.pressed()) held |= bit;
                else held &= ~bit;
                return event.pressed() ? bit : 0;
            }
        }
        return 0;
    }

    int held() { return held; }
}
