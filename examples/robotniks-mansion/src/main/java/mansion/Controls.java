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
    boolean pad, escape;
    int held, pressed, repeated;

    void labels(SceneContext ctx) {
        action = ctx.buttonLabel(Button.A, pad).orElseGet(() -> ctx.buttonLabel(Button.C, pad).orElse("A"));
        var esc = ButtonPrompts.keyName(SceneKeys.ESCAPE);
        escape = esc.isPresent() && !ctx.buttonLabel(Button.A, false).equals(esc)
                && !ctx.buttonLabel(Button.C, false).equals(esc) && !ctx.buttonLabel(Button.START, false).equals(esc);
        back = ctx.buttonLabel(Button.B, pad).orElse(!pad && escape ? "Esc" : "B");
    }

    boolean sample(SceneContext ctx) {
        boolean previous = pad;
        var events = ctx.physicalInput().events();
        for (int i = 0; i < events.size(); i++) {
            var event = events.get(i);
            if (event.pressed()) pad = event.kind() == PhysicalInputEvent.Kind.BUTTON;
        }
        if (previous != pad) labels(ctx);
        held = pressed = repeated = 0;
        for (int button = UP; button <= START; button <<= 1) {
            if (ctx.buttonDown(button)) held |= button;
            if (ctx.buttonPressed(button)) pressed |= button;
            if (button <= RIGHT && ctx.buttonRepeated(button)) repeated |= button;
        }
        if (escape && ctx.keyPressed(SceneKeys.ESCAPE)) pressed |= B;
        return previous != pad;
    }
}
