package mansion;

import com.openggf.control.ButtonPrompts;
import com.openggf.control.PhysicalInputEvent;
import com.openggf.mods.scene.SceneContext;
import com.openggf.mods.scene.SceneKeys;

import static com.openggf.control.ButtonPrompts.Button;
import static com.openggf.mods.scene.SceneButtons.*;

/** The shutter and the heave share one thumb on every device. */
final class Controls {
    String action, back;
    boolean pad, touch, escape;
    private boolean live;
    int held, pressed, repeated;

    private void labels(SceneContext ctx) {
        var button = ctx.buttonLabel(Button.A, pad).or(() -> ctx.buttonLabel(Button.C, pad));
        action = touch ? "A" : button.orElse("A");
        var esc = ButtonPrompts.keyName(SceneKeys.ESCAPE);
        escape = esc.isPresent() && !ctx.buttonLabel(Button.A, false).equals(esc)
                && !ctx.buttonLabel(Button.C, false).equals(esc) && !ctx.buttonLabel(Button.START, false).equals(esc);
        back = touch ? "B" : ctx.buttonLabel(Button.B, pad).orElse(button.isPresent() && !pad && escape ? "Esc" : "B");
    }

    boolean sample(SceneContext ctx, boolean menu) {
        boolean previous = pad, wasTouch = touch;
        var physical = ctx.physicalInput();
        var events = physical.events();
        // API 0.8 presents the Android overlay as a virtual pad. Its artwork
        // names the Genesis buttons, independent of the generic pad family.
        var pads = physical.gamepads();
        if (pads.size() == 1 && "Touch controls".equals(pads.get(0).name()) && !pad && ctx.ticks() <= 1)
            touch = true;
        for (int i = 0; i < events.size(); i++) {
            var event = events.get(i);
            if (!event.pressed()) continue;
            pad = event.kind() == PhysicalInputEvent.Kind.BUTTON;
            touch = false;
            if (pad) {
                var device = physical.gamepad(event.deviceId());
                touch = device != null && "Touch controls".equals(device.name());
            }
        }
        boolean changed = !live || previous != pad || wasTouch != touch || menu && !events.isEmpty();
        if (changed) {
            String lastKey = action, lastBack = back;
            labels(ctx);
            live = true;
            changed = !action.equals(lastKey) || !back.equals(lastBack);
        }
        held = pressed = repeated = 0;
        for (int button = UP; button <= START; button <<= 1) {
            if (ctx.buttonDown(button)) held |= button;
            if (ctx.buttonPressed(button)) pressed |= button;
            if (button <= RIGHT && ctx.buttonRepeated(button)) repeated |= button;
        }
        if (escape && ctx.keyPressed(SceneKeys.ESCAPE)) pressed |= B;
        return changed;
    }
}
