package sitarhero.controls;

import com.openggf.control.ButtonPrompts;
import com.openggf.control.PhysicalGamepad;
import com.openggf.control.PhysicalInput;
import com.openggf.control.PhysicalInputEvent;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import static com.openggf.control.PhysicalGamepad.*;

/** Existing settings encoding retained; framework owns physical binding behavior. */
public record PhysicalBinding(char kind, int device, int code, int direction) {
    public PhysicalBinding { new com.openggf.control.PhysicalBinding(kind, device, code, direction); }
    public com.openggf.control.PhysicalBinding framework() {
        return new com.openggf.control.PhysicalBinding(kind, device, code, direction);
    }
    public float amount(Set<Integer> keys, Map<String, Float> pads) { return framework().amount(keys, pads); }
    public String encode() { return framework().encode(); }
    /** Match the hub's player-facing numbering. The file and the reducer still use zero-based IDs. */
    public String label(PhysicalInput input) {
        String name = controlName(input);
        return kind == 'K' || code < 0 ? name : "PAD " + (device + 1) + " " + name;
    }

    /** The player's HUD already identifies the player, so keep each lane's keycap short. */
    public String controlName(PhysicalInput input) {
        if (code < 0) return framework().label();
        if (kind == 'K' && code > 32 && code <= 96) return Character.toString((char) code);
        if (kind == 'K') return ButtonPrompts.keyName(code).orElseGet(() -> framework().label()).toUpperCase(Locale.ROOT);
        var pad = input.gamepad(device);
        return kind == 'B' ? buttonName(pad, code) : switch (code) {
            case AXIS_LEFT_TRIGGER -> playStation(pad) ? "L2" : "LT";
            case AXIS_RIGHT_TRIGGER -> playStation(pad) ? "R2" : "RT";
            case AXIS_LEFT_X -> direction < 0 ? "LS LEFT" : "LS RIGHT";
            case AXIS_LEFT_Y -> direction < 0 ? "LS UP" : "LS DOWN";
            case AXIS_RIGHT_X -> direction < 0 ? "RS LEFT" : "RS RIGHT";
            case AXIS_RIGHT_Y -> direction < 0 ? "RS UP" : "RS DOWN";
            default -> "AXIS " + code;
        };
    }

    private static boolean playStation(PhysicalGamepad pad) {
        String name = pad == null ? "" : pad.name().toLowerCase(Locale.ROOT);
        return name.contains("playstation") || name.contains("dualshock") || name.contains("dualsense")
                || name.contains("ps4") || name.contains("ps5");
    }

    public static String buttonName(PhysicalGamepad pad, int button) {
        boolean ps = playStation(pad);
        return switch (button) {
            case BUTTON_A -> ps ? "CROSS" : "A";
            case BUTTON_B -> ps ? "CIRCLE" : "B";
            case BUTTON_X -> ps ? "SQUARE" : "X";
            case BUTTON_Y -> ps ? "TRIANGLE" : "Y";
            case BUTTON_LEFT_BUMPER -> ps ? "L1" : "LB";
            case BUTTON_RIGHT_BUMPER -> ps ? "R1" : "RB";
            case BUTTON_BACK -> ps ? "SHARE" : "VIEW";
            case BUTTON_START -> ps ? "OPTIONS" : "START";
            case BUTTON_GUIDE -> ps ? "PS" : "GUIDE";
            case BUTTON_LEFT_THUMB -> "L3";
            case BUTTON_RIGHT_THUMB -> "R3";
            case BUTTON_DPAD_UP -> "UP";
            case BUTTON_DPAD_DOWN -> "DOWN";
            case BUTTON_DPAD_LEFT -> "LEFT";
            case BUTTON_DPAD_RIGHT -> "RIGHT";
            default -> "BUTTON " + button;
        };
    }

    public static PhysicalBinding decode(String text) {
        var value = com.openggf.control.PhysicalBinding.decode(text);
        return new PhysicalBinding(value.kind(), value.device(), value.code(), value.direction());
    }
    public static PhysicalBinding capture(PhysicalInputEvent event) {
        var value = com.openggf.control.PhysicalBinding.capture(event, event.kind() != PhysicalInputEvent.Kind.KEY, .7f);
        return value == null ? null : new PhysicalBinding(value.kind(), value.device(), value.code(), value.direction());
    }
}
