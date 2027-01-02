// The display and each active pointer request the same layout until a fit input changes.
package com.openggf.android;

import com.openggf.control.GamepadStateSource;
import com.openggf.control.TouchControlContext;
import com.openggf.control.TouchControls;
import com.openggf.platform.HostWindow;
import com.openggf.platform.TouchPreferences;

public class LayoutProbe extends CostProbe {
    protected final TouchControls controls = new TouchControls(GamepadStateSource.noop());

    TouchControls.Layout fit(int x, int width, HostWindow.Insets safe, boolean rewind) {
        return TouchControls.Layout.fit(1600, 720, x, width, 720, safe, 10.2,
                TouchControlContext.GAMEPLAY, rewind, TouchPreferences.DEFAULT);
    }

    @Override protected final void exercise() {
        var safe = new HostWindow.Insets(48, 24, 48, 36);
        run("steady", 0, safe);
        run("occasional", 256, safe);
        run("every", 1, safe);
    }

    private void run(String name, int period, HostWindow.Insets safe) {
        measure("layout-" + name, 16384, 4, 7, count -> {
            long digest = 1;
            for (int k = 0; k < count; k++) {
                boolean change = period > 0 && (k & period) != 0;
                int x = change ? 286 : 157;
                int width = change ? 1028 : 1286;
                var layout = fit(x, width, safe, !change);
                digest = digest * 31 + layout.jump().x() + layout.pad().y() * 37L
                        + layout.rewind().radius() * 512L + layout.padRight();
            }
            return digest;
        });
    }
}
