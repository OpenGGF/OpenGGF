package tractor;

import com.openggf.control.ButtonPrompts;
import com.openggf.control.ButtonPrompts.Button;
import com.openggf.control.PhysicalInputEvent;
import com.openggf.mods.scene.SceneButtons;
import com.openggf.mods.scene.SceneContext;
import com.openggf.mods.scene.SceneKeys;
import com.openggf.mods.ui.SceneMenuChrome;

import java.util.ArrayList;
import java.util.List;

import static com.openggf.mods.scene.SceneButtons.*;
import static com.openggf.mods.ui.MenuTheme.ARROWS_LR;
import static com.openggf.mods.ui.SceneMenuChrome.hint;

/** Keep all three jump buttons free while driving. Only menus use A/C to accept and B to back out. */
final class Controls {
    private boolean pad;
    String yes = "ENTER";
    private String no = "ESC";
    boolean accept, back, pause, held;
    int dx, dy;

    void read(SceneContext ctx) {
        for (var e : ctx.physicalInput().events()) {
            if (!e.pressed()) continue;
            if (e.kind() == PhysicalInputEvent.Kind.BUTTON) pad = true;
            if (e.kind() == PhysicalInputEvent.Kind.KEY) pad = false;
        }
        boolean enterBacks = bound(ctx, Button.B, SceneKeys.ENTER);
        boolean escapeConfirms = bound(ctx, Button.A, SceneKeys.ESCAPE)
                || bound(ctx, Button.C, SceneKeys.ESCAPE) || bound(ctx, Button.START, SceneKeys.ESCAPE);
        boolean escape = ctx.keyPressed(SceneKeys.ESCAPE) && !escapeConfirms;
        boolean enter = ctx.keyPressed(SceneKeys.ENTER) && !enterBacks
                || ctx.keyPressed(SceneKeys.KP_ENTER) && !bound(ctx, Button.B, SceneKeys.KP_ENTER);
        accept = enter || ctx.buttonPressed(START | A | C);
        back = escape || ctx.buttonPressed(B);
        pause = escape || ctx.buttonPressed(START) || ctx.keyPressed(SceneKeys.P)
                && !bound(ctx, Button.A, SceneKeys.P) && !bound(ctx, Button.B, SceneKeys.P)
                && !bound(ctx, Button.C, SceneKeys.P);
        held = ctx.buttonDown(SceneButtons.ACTIONS);
        dx = ctx.buttonRepeated(LEFT) ? -1 : ctx.buttonRepeated(RIGHT) ? 1 : 0;
        dy = ctx.buttonRepeated(UP) ? -1 : ctx.buttonRepeated(DOWN) ? 1 : 0;
        yes = pad ? ctx.buttonLabel(Button.A, true).orElse("A")
                : enterBacks ? ctx.buttonLabel(Button.A, false).orElse("") : "ENTER";
        no = pad ? ctx.buttonLabel(Button.B, true).orElse("B")
                : escapeConfirms ? ctx.buttonLabel(Button.B, false).orElse("") : "ESC";
    }

    private static boolean bound(SceneContext ctx, Button b, int key) {
        var name = ButtonPrompts.keyName(key);
        return name.isPresent() && ctx.buttonLabel(b, false).equals(name);
    }

    List<SceneMenuChrome.Hint> hints(boolean arrows, String confirm, String cancel) {
        var hints = new ArrayList<SceneMenuChrome.Hint>();
        if (arrows) hints.add(hint(ARROWS_LR, "Change"));
        if (confirm != null && !yes.isEmpty()) hints.add(hint(yes, confirm));
        if (cancel != null && !no.isEmpty()) hints.add(hint(no, cancel));
        return hints;
    }
}
