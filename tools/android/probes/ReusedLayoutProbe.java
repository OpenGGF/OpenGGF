// Compiled only for the checkout that supplies TouchControls.layout.
package com.openggf.android;

import com.openggf.control.TouchControlContext;
import com.openggf.control.TouchControls;
import com.openggf.platform.HostWindow;
import com.openggf.platform.TouchPreferences;

public final class ReusedLayoutProbe extends LayoutProbe {
    @Override TouchControls.Layout fit(int x, int width, HostWindow.Insets safe, boolean rewind) {
        return controls.layout(1600, 720, x, width, 720, safe, 10.2,
                TouchControlContext.GAMEPLAY, rewind, TouchPreferences.DEFAULT);
    }
}
