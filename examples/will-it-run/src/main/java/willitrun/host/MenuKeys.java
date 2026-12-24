// Copyright (C) 2026 OpenGGF contributors. GPL-2.0-or-later, see LICENSE.
package willitrun.host;

import com.openggf.control.ButtonPrompts;
import com.openggf.control.ButtonPrompts.Button;
import com.openggf.control.PhysicalInputEvent;
import com.openggf.mods.scene.SceneButtons;
import com.openggf.mods.scene.SceneContext;
import com.openggf.mods.scene.SceneKeys;

/** The mod's own pages before the game: OpenGGF's usual buttons, and what to call them on the player's device. */
final class MenuKeys {
    boolean accept, back;
    int down;
    /** The player last used a pad. */
    boolean pad;
    String acceptName = "Enter", backName = "Escape";

    void read(SceneContext ctx) {
        for (PhysicalInputEvent event : ctx.physicalInput().events())
            if (event.pressed()) pad = event.kind() == PhysicalInputEvent.Kind.BUTTON;
        // A player may have mapped these keys to the opposite button.
        boolean enter = !bound(ctx, Button.B, SceneKeys.ENTER);
        boolean escape = !bound(ctx, Button.A, SceneKeys.ESCAPE) && !bound(ctx, Button.C, SceneKeys.ESCAPE)
                && !bound(ctx, Button.START, SceneKeys.ESCAPE);
        accept = enter && ctx.keyPressed(SceneKeys.ENTER)
                || ctx.buttonPressed(SceneButtons.A | SceneButtons.C | SceneButtons.START);
        back = escape && ctx.keyPressed(SceneKeys.ESCAPE) || ctx.buttonPressed(SceneButtons.B);
        down = ctx.buttonRepeated(SceneButtons.UP) ? -1 : ctx.buttonRepeated(SceneButtons.DOWN) ? 1 : 0;
        acceptName = pad ? name(ctx, Button.A) : enter ? "Enter" : ctx.buttonLabel(Button.A, false).orElse("");
        backName = pad ? name(ctx, Button.B) : escape ? "Escape" : ctx.buttonLabel(Button.B, false).orElse("");
    }

    static String name(SceneContext ctx, Button button) { return ctx.buttonLabel(button, true).orElse(button.name()); }

    private static boolean bound(SceneContext ctx, Button button, int key) {
        return ctx.buttonLabel(button, false).equals(ButtonPrompts.keyName(key));
    }
}
