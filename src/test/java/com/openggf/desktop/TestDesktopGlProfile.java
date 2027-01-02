package com.openggf.desktop;

import org.junit.jupiter.api.Test;
import org.lwjgl.system.Platform;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class TestDesktopGlProfile {
    @Test
    void onlyTheLinuxGameCanRetryWithEsOrRequestItDirectly() {
        var core = DesktopGlProfile.requestOrder(Platform.LINUX);
        var automatic = DesktopGlProfile.gameProfiles(Platform.LINUX, false);
        assertEquals(core, automatic.subList(0, automatic.size() - 1));
        assertEquals(DesktopGlProfile.ES_30, automatic.getLast());
        assertEquals(List.of(DesktopGlProfile.ES_30), DesktopGlProfile.gameProfiles(Platform.LINUX, true));
        for (Platform platform : new Platform[]{Platform.WINDOWS, Platform.MACOSX}) {
            assertEquals(DesktopGlProfile.requestOrder(platform), DesktopGlProfile.gameProfiles(platform, true));
            assertEquals(DesktopGlProfile.requestOrder(platform), DesktopGlProfile.gameProfiles(platform, false));
        }
    }

    @Test
    void macRequestsOnly41WhileOtherDesktopsCanUse33() {
        assertEquals(List.of(DesktopGlProfile.GL_41), DesktopGlProfile.requestOrder(Platform.MACOSX));
        for (Platform platform : new Platform[]{Platform.WINDOWS, Platform.LINUX}) {
            assertEquals(List.of(DesktopGlProfile.GL_41, DesktopGlProfile.GL_40, DesktopGlProfile.GL_33),
                    DesktopGlProfile.requestOrder(platform));
        }
    }
}
