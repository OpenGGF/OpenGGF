package com.openggf.android;

import org.junit.jupiter.api.Test;

import java.util.Properties;

import static org.junit.jupiter.api.Assertions.*;

class ProfileInstallTest {
    private static Properties saved(String... pairs) {
        var saved = new Properties();
        for (int i = 0; i < pairs.length; i += 2) saved.setProperty(pairs[i], pairs[i + 1]);
        return saved;
    }

    @Test void asksOnceAndANoStaysANoAfterUpdates() {
        assertTrue(ProfileInstall.shouldAsk(saved(), "1", false));
        assertFalse(ProfileInstall.shouldAsk(saved("answer", "no", "version", "1"), "1", true));
        assertFalse(ProfileInstall.shouldAsk(saved("answer", "no", "version", "1"), "2", true));
        assertFalse(ProfileInstall.shouldAsk(saved("answer", "damaged"), "1", true));
    }

    @Test void aYesAsksAgainOnlyAfterAnUpdateSoAKilledAttemptCannotLoop() {
        assertFalse(ProfileInstall.shouldAsk(saved("answer", "yes", "version", "1"), "1", true));
        assertTrue(ProfileInstall.shouldAsk(saved("answer", "yes", "version", "1"), "2", true));
    }

    @Test void picksUpAfterThePermissionClosedTheApp() {
        var waiting = saved("answer", "yes", "version", "1", "permission", "asked");
        assertTrue(ProfileInstall.shouldAsk(waiting, "1", true));
        assertFalse(ProfileInstall.shouldAsk(waiting, "1", false));
    }

    @Test void readsHowAndroidCompiledTheApp() {
        String header = "\177ELF....oat\n230\0classpath\0PCL[]\0compilation-reason\0install-dm\0compiler-filter\0speed-profile\0debuggable\0false\0";
        assertEquals("speed-profile", ProfileInstall.setting(header, "compiler-filter"));
        assertNull(ProfileInstall.setting(header, "missing"));
        assertNull(ProfileInstall.setting("compiler-filter\0speed", "compiler-filter"), "cut short");
    }

    @Test void onlyCodeCompiledFromAListCountsAsPrepared() {
        assertFalse(ProfileInstall.prepared(code("verify", "install"), 34));
        assertTrue(ProfileInstall.prepared(code("speed-profile", "install-dm"), 34));
        assertTrue(ProfileInstall.prepared(code("speed-profile", "bg-dexopt"), 29));
        assertTrue(ProfileInstall.prepared(code("speed", "cmdline"), 29));
        assertFalse(ProfileInstall.prepared(code("speed-profile", "install"), 29), "Android 10 says this without a list");
        assertTrue(ProfileInstall.prepared(code("speed-profile", "install"), 35));
        assertFalse(ProfileInstall.prepared(code("verify", "install"), 35));
        assertFalse(ProfileInstall.prepared("", 34));
        assertTrue(ProfileInstall.prepared("", 35));
    }

    private static String code(String filter, String reason) {
        return "compilation-reason\0" + reason + "\0compiler-filter\0" + filter + "\0";
    }
}
