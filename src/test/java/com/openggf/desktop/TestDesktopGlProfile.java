package com.openggf.desktop;

import org.junit.jupiter.api.Test;
import org.lwjgl.system.Platform;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class TestDesktopGlProfile {
    @Test
    void macRequestsOnly41WhileOtherDesktopsCanUse33() {
        assertEquals(List.of(DesktopGlProfile.GL_41), DesktopGlProfile.requestOrder(Platform.MACOSX));
        for (Platform platform : new Platform[]{Platform.WINDOWS, Platform.LINUX}) {
            assertEquals(List.of(DesktopGlProfile.GL_41, DesktopGlProfile.GL_40, DesktopGlProfile.GL_33),
                    DesktopGlProfile.requestOrder(platform));
        }
    }
}
